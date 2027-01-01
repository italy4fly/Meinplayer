package app.meinplayer.klotzhafen

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.meinplayer.spiel.Allowance
import app.meinplayer.spiel.Evening
import app.meinplayer.spiel.Key
import app.meinplayer.spiel.Playing
import app.meinplayer.spiel.Turn

enum class Phase { HELLO, BUILD, MENU, NIGHT }
enum class Zone { FIELD, TOP, TRAY, POTS }
enum class Top { MOON, SOUND, WISH, SKIP, UNDO, IDEA, KIRO }
enum class Tile { START, GO_ON, DONE, WAVES, NEW, OLD, WAKE, CLOSE }
enum class Tone { TOCK, DEEP, SPLASH, LIFT, CLICK, JOY }

const val SOON_WORDS = "Bald ist Feierabend im Hafen. Magst du noch etwas fertig bauen?"
const val NIGHT_WORDS = "Jetzt schlafen alle im Hafen. Deine Stadt ist gut aufgehoben. Gute Nacht."
const val ASLEEP_WORDS = "Der Hafen schläft schon. Morgen geht es weiter. Gute Nacht."

interface Ears { fun play(tone: Tone); fun waves(on: Boolean); fun say(text: String); fun quiet() }

/** Reihenfolge im Regal: Farbtopf, Bausteine, Greifhaken. */
const val POT = 0
val TAKE = Kind.entries.size + 1
/** So viele Schritte nach der Wahl im Regal zählt OK noch nicht: Wer doppelt drückt, will wählen und nicht gleich bauen oder wegnehmen. */
const val SETTLE = 21

/** Das ganze Spiel ohne Bild und Ton. Die Fernbedienung lenkt hier hinein, darum kann keine Taste ins Leere gehen. */
class Play(private val shelf: Shelf, private val ears: Ears, calm: Boolean, resume: Phase? = null, tv: Boolean = false, allowance: Allowance? = null, over: Boolean = false, private val guest: String? = null) : Playing {
    private val saved = shelf.load() ?: State(listOf(Town.EMPTY))
    private var states = saved.states
    /** Die weggeräumten Städte, die letzte zuletzt. */
    var away by mutableStateOf(saved.away); private set
    /** Alle Städte der Reihe nach, solange nur geblättert wird, und welche davon gerade dasteht. */
    private var row: List<Town>? = null
    private var rowAt = 0
    var town by mutableStateOf(states.last()); private set
    val life = Life(town, calm) { ears(if (it == Kind.BOAT) Tone.SPLASH else if (it == Kind.LONG || it == Kind.BRIDGE) Tone.DEEP else Tone.TOCK) }.also { if (guest != null) it.welcome() }
    private var nextId = ((states + saved.away).flatMap { it.pieces }.maxOfOrNull { it.id } ?: 0) + 1

    var phase by mutableStateOf(resume ?: Phase.HELLO); private set
    var zone by mutableStateOf(Zone.FIELD); private set
    /** Der Leuchtrahmen erscheint nur, wenn mit Tasten gespielt wird. */
    var keys by mutableStateOf(tv); private set
    var kind by mutableStateOf(Kind.STONE); private set
    /** Mit den Pfeiltasten geht es zum Farbtopf an allen Bausteinen vorbei; das ist der Stein, mit dem man loslief. */
    private var before = kind
    var color by mutableIntStateOf(0); private set
    var taking by mutableStateOf(false); private set
    var col by mutableIntStateOf(5); private set
    var deep by mutableIntStateOf(0); private set
    var trayAt by mutableIntStateOf(1); private set
    var topAt by mutableStateOf(Top.KIRO); private set
    var tileAt by mutableIntStateOf(0); private set
    var hover by mutableStateOf(false); private set
    /** Wo der Stein landen würde. */
    var ghost by mutableStateOf<Piece?>(null); private set
    var idea by mutableStateOf<Idea?>(null); private set
    var thanks by mutableStateOf(false); private set
    var sound by mutableStateOf(shelf.flag("ton", true)); private set
    var waves by mutableStateOf(shelf.flag("wellen", false)); private set
    var undoable by mutableStateOf(states.size > 1); private set
    private var ideaAt = -1
    private var placed = 0
    private var offered = false
    private var greetedKiro = false
    private val evening = Evening(allowance, over, FADE)
    /** Für heute ist genug gespielt. Dann schläft die Stadt, bis wieder Zeit ist. */
    val over get() = evening.over
    val words get() = evening.words
    override val ending get() = evening.ending
    override val place get() = phase.name
    override val greeting get() = phase == Phase.HELLO
    override val quiet get() = phase == Phase.HELLO || phase == Phase.MENU
    private var nightFrom = 0
    /** Wann OK aus dem Regal in den Hafen geführt hat, mit dem Greifhaken auch aus dem Menü. */
    private var arrived = -SETTLE
    /** Eben ging es von einem Ende des Regals zum anderen. Wer die Taste weiter hält, bleibt dort. */
    private var leapt = false

    /** Solange der Satz vom Feierabend dasteht, ist der Wunsch dahinter nicht zu sehen und darum auch nicht anzuwählen. Beim Dank fehlt das Kreuz. */
    val tops get() = Top.entries.filter { idea != null && words == null || it != Top.WISH && it != Top.SKIP }.let { if (thanks) it - Top.SKIP else it }
    val tiles get() = when (phase) {
        Phase.HELLO -> listOf(Tile.START)
        Phase.MENU -> listOfNotNull(Tile.GO_ON, Tile.DONE, Tile.WAVES, Tile.NEW, Tile.OLD.takeIf { away.isNotEmpty() })
        Phase.NIGHT -> if (over) listOf(Tile.CLOSE) else listOf(Tile.WAKE, Tile.CLOSE)
        Phase.BUILD -> emptyList()
    }
    /** Der Stein, den der Greifhaken gerade meint. Einmal ausgerechnet statt bei jedem Bild. */
    var target by mutableStateOf<Piece?>(null); private set
    /** Alles voll: Im Regal leuchtet der Greifhaken, damit es auch ohne Stimme klar ist. */
    var full by mutableStateOf(false); private set
    /** Mit der Fernbedienung zeigt ein Pfeil nach unten zum Regal, bis es einmal gefunden ist. */
    var shelfFound = false; private set
    /** Vor dem ersten Stein zeigt eine Hand, wohin man tippt. */
    val inviting get() = phase == Phase.BUILD && !keys && !hover && !taking && town.pieces.isEmpty()

    init { if (phase == Phase.MENU) phase = Phase.BUILD; if (over) { phase = Phase.NIGHT; life.rest(); evening.asleep(ASLEEP_WORDS) } else if (phase == Phase.NIGHT) life.sleep(); aim() }

    override fun greet() = when {
        over -> say(words ?: ASLEEP_WORDS)
        phase == Phase.HELLO -> say(if (town.pieces.isEmpty()) "Hallo. Schön, dass du da bist." else if (guest != null) "Hallo. Schön, dass du da bist. $guest ist zu Besuch." else "Hallo. Schön, dass du da bist. Dein Hafen ist noch da.")
        else -> waves()
    }

    fun step() {
        life.step()
        if (thanks && life.joy == 0) dropIdea()
        when (evening.step(phase == Phase.BUILD || phase == Phase.MENU, phase == Phase.BUILD, hover, life.moving(), SOON_WORDS)) {
            Turn.NONE -> Unit
            Turn.SOON -> { if (topAt !in tops) topAt = Top.IDEA; say(SOON_WORDS) }
            Turn.DUSK -> life.evening()
            Turn.NIGHT -> night()
        }
    }

    /** Ein neuer Tag, oder die Eltern haben noch etwas Zeit gegeben: Wer mag, weckt den Hafen wieder. */
    override fun morning() { if (ending && !over) life.wake(); evening.morning(); if (phase == Phase.NIGHT) tileAt = 0 }

    /** Verschwindet der Wunsch, muss auch der Rahmen auf einen Knopf wechseln, den es noch gibt. */
    private fun dropIdea() { thanks = false; idea = null; if (topAt == Top.WISH || topAt == Top.SKIP) topAt = Top.IDEA }

    // --- Bauen ---

    private fun aim() {
        ghost = if (taking) null else town.place(-1, kind, color, col)?.pieces?.first { it.id == -1 }
        val here = town.column(col)
        deep = deep.coerceIn(0, (here.size - 1).coerceAtLeast(0))
        target = if (taking) here.getOrNull(deep) else null
    }

    fun hover(at: Int, row: Int = ROWS) {
        evening.touch()
        keys = false; zone = Zone.FIELD; hover = true; col = at
        deep = if (taking) town.column(at).indexOf(under(at, row)).coerceAtLeast(0) else 0
        aim()
        // Gemeint ist genau, was beim Loslassen auch weggenommen wird: am Wasser also nur ein Schiff.
        if (taking) target = under(at, row)
    }
    private fun under(at: Int, row: Int) = if (row < 0) life.boatAt(at) ?: town.boatAt(at) else town.at(at, row) ?: town.column(at).firstOrNull()
    fun leave() { evening.touch(); hover = false }

    /** [row] ist die Etage unter dem Finger, -1 das Wasser davor. */
    fun touch(at: Int, row: Int) {
        hover(at, row); hover = false
        if (taking) take(under(at, row)) else put()
    }

    private fun put() {
        val next = town.place(nextId, kind, color, col) ?: run { full = true; return say("Dafür ist kein Platz mehr. Magst du etwas wegnehmen?") }
        nextId++; placed++
        val people = life.people.size
        change(next)
        // Das Schiff braucht einen Moment bis zum Hafen; der Klick sagt gleich, dass es kommt.
        if (kind == Kind.BOAT) ears(Tone.CLICK)
        when {
            thanks -> Unit
            life.people.size > people -> say("Schau, da zieht jemand ein.")
            !offered && idea == null && placed >= 10 && life.people.isNotEmpty() -> suggest()
        }
    }

    /** Ist da nichts, antwortet wenigstens ein leiser Klick. */
    private fun take(p: Piece?) { if (p == null) return ears(Tone.CLICK); ears(Tone.LIFT); change(town.remove(p.id)) }

    private fun change(next: Town) {
        row = null; states = (states + next).takeLast(UNDO + 1)
        show()
        val i = idea
        if (i != null && !thanks && i.met(town)) {
            thanks = true; if (topAt == Top.SKIP) topAt = Top.WISH; life.rejoice(col + .5f); ears(Tone.JOY); say("Oh, wie schön. Danke.")
        }
    }

    private fun show() { full = false; town = states.last(); undoable = states.size > 1; life.show(town); shelf.save(State(states, away)); aim() }

    /** Holt der Pfeil die eben weggeräumte Stadt zurück, liegt sie nicht auch noch in der Kiste. */
    fun undo() { if (states.size > 1) { ears(Tone.LIFT); row = null; states = states.dropLast(1); away = away.filter { it.pieces != states.last().pieces }; show() } }

    private fun towns() = row ?: if (town.pieces.isEmpty()) away else away + town
    /** Wo in [towns] die Stadt liegt, die als Nächstes kommt: zuerst die zuletzt weggeräumte, dann immer eine ältere, bis alle an der Reihe waren. */
    private fun nextAt(all: List<Town>) = (if (row != null) rowAt else if (town.pieces.isEmpty()) all.size else all.lastIndex).let { if (it == 0) all.lastIndex else it - 1 }
    /** Die Stadt auf der Kachel im Menü. */
    val old get() = if (away.isEmpty()) null else towns().let { it[nextAt(it)] }
    /** Tauscht die Stadt von jetzt gegen [old]. */
    private fun fetch() {
        val all = towns(); val at = nextAt(all); row = all; rowAt = at
        away = all.filterIndexed { i, _ -> i != at }; states = listOf(all[at]); ears(Tone.LIFT)
        // Was in der alten Stadt schon steht, wünscht sich niemand mehr.
        if (idea?.met(all[at]) == true) dropIdea()
        show()
    }

    fun choose(slot: Int) {
        evening.touch()
        trayAt = slot; full = false
        when (slot) {
            POT -> { zone = if (zone == Zone.POTS) Zone.TRAY else Zone.POTS; ears(Tone.CLICK) }
            TAKE -> { if (!taking) say("Wegnehmen."); taking = true; closePots() }
            else -> { val k = Kind.entries[slot - 1]; if (k != kind || taking) say(k.spoken); kind = k; before = k; taking = false; closePots() }
        }
        deep = 0; aim()
    }
    private fun closePots() { if (zone == Zone.POTS) zone = Zone.TRAY }

    fun paint(c: Int) { evening.touch(); color = c; ears(Tone.CLICK); say(COLOR_NAMES[c]); zone = Zone.TRAY; build(); aim() }
    /** Den Greifhaken weglegen: Jetzt gilt wieder der Stein von vorher. */
    private fun build() { if (taking) { taking = false; trayAt = kind.ordinal + 1 } }

    // --- Knöpfe ---

    fun press(b: Top) {
        evening.touch()
        topAt = b
        when (b) {
            Top.MOON -> openMenu()
            Top.SOUND -> { sound = !sound; shelf.flag("ton", true, sound); if (sound) { ears(Tone.CLICK); say("Der Ton ist an.") } else ears.quiet(); waves() }
            Top.WISH -> idea?.let { say(it.say) }
            Top.SKIP -> { dropIdea(); ears(Tone.CLICK) }
            Top.UNDO -> undo()
            Top.IDEA -> suggest()
            Top.KIRO -> { life.tour(); if (!greetedKiro) say("Kiro läuft los."); greetedKiro = true }
        }
    }

    private fun suggest() {
        offered = true; thanks = false; val next = nextIdea(town, ideaAt)
        if (next != null) { ideaAt = next; idea = IDEAS[next]; say(IDEAS[next].say) }
        // Auch wenn kein Wunsch mehr offen ist, antwortet der Knopf.
        else { dropIdea(); life.rejoice(COLS / 2f); say("Im Hafen sind gerade alle glücklich.") }
    }

    private fun openMenu() { phase = Phase.MENU; tileAt = 0; hover = false; closePots(); say("Weiterbauen, oder fertig für heute?") }

    fun press(t: Tile) {
        evening.touch()
        if (t !in tiles) return
        when (t) {
            Tile.START -> { phase = Phase.BUILD; zone = Zone.FIELD; ears(Tone.CLICK); say(if (keys && town.pieces.isEmpty()) "Was möchtest du heute bauen? Pfeil nach unten: Da liegen die Steine." else "Was möchtest du heute bauen?"); waves() }
            Tile.GO_ON -> { phase = Phase.BUILD; zone = Zone.FIELD; ears(Tone.CLICK) }
            Tile.DONE -> night()
            Tile.WAVES -> {
                // Wer die Wellen antippt, während der Ton aus ist, möchte sie hören.
                if (!sound) { sound = true; waves = false; shelf.flag("ton", true, true) }
                waves = !waves; shelf.flag("wellen", false, waves); waves()
            }
            Tile.NEW -> {
                // Am leeren Ufer gibt es nichts wegzunehmen, also wird wieder gebaut.
                phase = Phase.BUILD; zone = Zone.FIELD; build(); aim()
                if (town.pieces.isNotEmpty()) { away = away.stow(town); change(Town.EMPTY); topAt = Top.UNDO; say("Jetzt ist wieder Platz. Der Pfeil holt deine Stadt zurück.") }
            }
            Tile.OLD -> { phase = Phase.BUILD; zone = Zone.FIELD; fetch() }
            Tile.WAKE -> { life.wake(); phase = Phase.BUILD; zone = Zone.FIELD; say("Guten Morgen."); waves() }
            // Wer mehrmals schnell drückt, soll die Gutenacht noch sehen.
            Tile.CLOSE -> if (life.tick - nightFrom > 90) close()
        }
    }

    private fun night() {
        evening.night(NIGHT_WORDS)
        phase = Phase.NIGHT; tileAt = tiles.lastIndex; hover = false; closePots(); dropIdea(); life.sleep(); nightFrom = life.tick
        say(words ?: "Fertig für heute. Der Hafen geht schlafen. Gute Nacht.")
    }

    override var closed by mutableStateOf(false); private set
    private fun close() { ears.waves(false); closed = true }

    /** Zurück führt immer zuerst an einen ruhigen Ort und erst von dort hinaus. */
    override fun back() { evening.touch(); when (phase) {
        Phase.BUILD -> if (zone == Zone.POTS) zone = Zone.TRAY else openMenu()
        Phase.MENU -> press(Tile.GO_ON)
        Phase.HELLO -> night()
        Phase.NIGHT -> press(Tile.CLOSE)
    } }

    // --- Fernbedienung ---

    override fun key(k: Key) = key(k, false)
    override fun pressed(k: Key) = key(k, true)
    private fun key(k: Key, fresh: Boolean) {
        evening.touch()
        // Nach dem Finger zeigt die erste Taste nur den Rahmen, auch OK: Sonst ginge etwas weg, das niemand gewählt sah.
        if (!keys) { keys = true; if (phase == Phase.BUILD && zone == Zone.FIELD) { aim(); return } }
        hover = false
        if (phase != Phase.BUILD) return when (k) {
            Key.LEFT -> tileAt = (tileAt - 1).coerceAtLeast(0)
            Key.RIGHT -> tileAt = (tileAt + 1).coerceAtMost(tiles.lastIndex)
            // Wer das Menü mit einem doppelten Druck verlässt, nimmt mit dem Greifhaken nicht gleich etwas weg.
            Key.OK -> { if (taking) arrived = life.tick; press(tiles[tileAt.coerceIn(tiles.indices)]) }
            else -> Unit
        }
        when (zone) {
            Zone.FIELD -> when (k) {
                Key.LEFT -> aimAt(col - 1)
                Key.RIGHT -> aimAt(col + 1)
                Key.UP -> if (taking && deep > 0) deep-- else zone = Zone.TOP
                Key.DOWN -> if (taking && deep < town.column(col).lastIndex) deep++ else { zone = Zone.TRAY; before = kind; shelfFound = true }
                Key.OK -> if (life.tick - arrived < SETTLE) Unit else if (taking) take(target) else put()
            }
            Zone.TOP -> when (k) {
                Key.LEFT, Key.RIGHT -> { val all = tops; topAt = all[(all.indexOf(topAt) + if (k == Key.LEFT) -1 else 1).coerceIn(all.indices)] }
                Key.UP -> Unit
                Key.DOWN -> zone = Zone.FIELD
                Key.OK -> press(topAt)
            }
            Zone.TRAY -> when (k) {
                Key.LEFT, Key.RIGHT -> {
                    val to = trayAt + if (k == Key.LEFT) -1 else 1
                    if (fresh) { leapt = to !in POT..TAKE; if (leapt) leap() else walk(to) } else if (!leapt) walk(to)
                }
                Key.UP -> if (trayAt == POT) zone = Zone.POTS else zone = Zone.FIELD
                Key.DOWN -> Unit
                Key.OK -> if (trayAt == POT) choose(POT) else enter()
            }
            Zone.POTS -> when (k) {
                Key.LEFT -> color = (color - 1).coerceAtLeast(0)
                Key.RIGHT -> color = (color + 1).coerceAtMost(COLORS - 1)
                // Nach der Farbe geht es gleich zum Bauen, mit dem Stein von vorher.
                Key.OK, Key.UP -> { paint(color); trayAt = if (taking) TAKE else kind.ordinal + 1; if (k == Key.OK) enter() else zone = Zone.FIELD }
                Key.DOWN -> zone = Zone.TRAY
            }
        }
        if (zone == Zone.POTS || zone == Zone.FIELD) aim()
    }

    private fun enter() { zone = Zone.FIELD; arrived = life.tick }
    private fun aimAt(c: Int) { col = c.coerceIn(0, COLS - 1); deep = 0; aim() }

    /** Vom Farbtopf nach links liegt der Greifhaken und vom Greifhaken nach rechts der Farbtopf: So ist beides nah. */
    private fun leap() { if (trayAt == POT) choose(TAKE) else { taking = false; trayAt = POT; aim() } }

    /** Im Regal gilt sofort, was den Rahmen hat: ein Tastendruck weniger. */
    private fun walk(to: Int) { val t = to.coerceIn(POT, TAKE); if (t == trayAt) return; val from = before; val left = t < trayAt; if (t == POT) { trayAt = POT; kind = from } else { choose(t); if (left) before = from } }

    // --- Ton ---

    private fun ears(tone: Tone) { if (sound) ears.play(tone) }
    private fun say(text: String) { if (sound) ears.say(text) }
    override fun loop() = waves()
    fun waves() = ears.waves(sound && waves && phase != Phase.HELLO)
}

val COLOR_NAMES = listOf("Rot.", "Gelb.", "Grün.", "Türkis.", "Blau.", "Lila.", "Rosa.", "Weiss.")
