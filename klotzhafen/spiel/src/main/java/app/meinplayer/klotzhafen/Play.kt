package app.meinplayer.klotzhafen

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

enum class Phase { HELLO, BUILD, MENU, NIGHT }
enum class Zone { FIELD, TOP, TRAY, POTS }
enum class Top { MOON, SOUND, WISH, SKIP, UNDO, IDEA, KIRO }
enum class Tile { START, GO_ON, DONE, WAVES, NEW, WAKE, CLOSE }
enum class Key { LEFT, RIGHT, UP, DOWN, OK }
enum class Tone { TOCK, DEEP, SPLASH, LIFT, CLICK, JOY }

/** Wie es um die Spielzeit steht. */
enum class Time { ENOUGH, SOON, OVER }
/** Das Spiel meldet, was gespielt wurde, und erfährt nie eine Zahl: Im Hafen gibt es keine Uhr. */
fun interface Allowance { fun spend(ms: Long): Time }

const val SOON_WORDS = "Bald ist Feierabend im Hafen. Magst du noch etwas fertig bauen?"
const val NIGHT_WORDS = "Jetzt schlafen alle im Hafen. Deine Stadt ist gut aufgehoben. Gute Nacht."
const val ASLEEP_WORDS = "Der Hafen schläft schon. Morgen geht es weiter. Gute Nacht."
/** So lange nach der letzten Berührung gilt noch als gespielt. */
const val IDLE = 60 * 90

interface Ears { fun play(tone: Tone); fun waves(on: Boolean); fun say(text: String); fun quiet() }

/** Reihenfolge im Regal: Farbtopf, Bausteine, Greifhaken. */
const val POT = 0
val TAKE = Kind.entries.size + 1

/** Das ganze Spiel ohne Bild und Ton. Die Fernbedienung lenkt hier hinein, darum kann keine Taste ins Leere gehen. */
class Play(private val shelf: Shelf, private val ears: Ears, calm: Boolean, resume: Phase? = null, tv: Boolean = false, private val allowance: Allowance? = null, over: Boolean = false) {
    private var states: List<Town> = shelf.load() ?: listOf(Town.EMPTY)
    var town by mutableStateOf(states.last()); private set
    val life = Life(town, calm) { ears(if (it == Kind.BOAT) Tone.SPLASH else if (it == Kind.LONG || it == Kind.BRIDGE) Tone.DEEP else Tone.TOCK) }
    private var nextId = (states.flatMap { it.pieces }.maxOfOrNull { it.id } ?: 0) + 1

    var phase by mutableStateOf(resume ?: Phase.HELLO); private set
    var zone by mutableStateOf(Zone.FIELD); private set
    /** Der Leuchtrahmen erscheint nur, wenn mit Tasten gespielt wird. */
    var keys by mutableStateOf(tv); private set
    var kind by mutableStateOf(Kind.STONE); private set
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
    /** Für heute ist genug gespielt. Dann schläft die Stadt, bis wieder Zeit ist. */
    var over by mutableStateOf(over); private set
    /** Was gerade zu lesen und zu sehen ist, für alle, die nichts hören. */
    var words by mutableStateOf<String?>(null); private set
    private var wordsLeft = 0
    private var herald = false
    /** Bilder seit dem Beginn des letzten Abends; davor -1. */
    private var dusk = -1
    val ending get() = over || dusk >= 0
    private var idle = 0
    private var spent = 0
    private var nightFrom = 0

    /** Solange der Satz vom Feierabend dasteht, ist der Wunsch dahinter nicht zu sehen und darum auch nicht anzuwählen. */
    val tops get() = Top.entries.filter { idea != null && words == null || it != Top.WISH && it != Top.SKIP }
    val tiles get() = when (phase) {
        Phase.HELLO -> listOf(Tile.START)
        Phase.MENU -> listOf(Tile.GO_ON, Tile.DONE, Tile.WAVES, Tile.NEW)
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

    init { if (phase == Phase.MENU) phase = Phase.BUILD; if (over) { phase = Phase.NIGHT; life.rest(); words = ASLEEP_WORDS } else if (phase == Phase.NIGHT) life.sleep(); aim() }

    fun greet() = when {
        over -> say(words ?: ASLEEP_WORDS)
        phase == Phase.HELLO -> say(if (town.pieces.isEmpty()) "Hallo. Schön, dass du da bist." else "Hallo. Schön, dass du da bist. Dein Hafen ist noch da.")
        else -> waves()
    }

    fun step() {
        life.step()
        if (thanks && life.joy == 0) dropIdea()
        if (allowance != null) pass(allowance)
    }

    // --- Feierabend ---

    private fun pass(time: Allowance) {
        idle++
        if (phase == Phase.BUILD && words != null && --wordsLeft <= 0) words = null
        if (phase != Phase.BUILD && phase != Phase.MENU) return
        // Liegt das Gerät nur offen da, spielt niemand.
        if (dusk < 0 && idle < IDLE && ++spent >= 60) { spent = 0; when (time.spend(1000)) { Time.ENOUGH -> Unit; Time.SOON -> herald = true; Time.OVER -> { dusk = 0; life.evening() } } }
        if (herald && phase == Phase.BUILD && dusk < 0) { herald = false; words = SOON_WORDS; wordsLeft = 60 * 16; if (topAt !in tops) topAt = Top.IDEA; say(SOON_WORDS) }
        if (dusk >= 0 && ++dusk > FADE && settled()) night()
    }

    /** Niemand wird mitten in etwas unterbrochen: kein Finger auf dem Bild, kein Stein in der Luft. Nur wer ewig weitertippt oder den Finger liegen lässt, hält den Abend nicht auf. */
    private fun settled() = if (hover) idle > 60 * 20 else !life.moving() && idle > 60 * 4 || dusk > FADE + 60 * 45

    /** Ein neuer Tag, oder die Eltern haben noch etwas Zeit gegeben: Wer mag, weckt den Hafen wieder. */
    fun morning() { if (dusk >= 0 && !over) life.wake(); dusk = -1; over = false; words = null; herald = false; if (phase == Phase.NIGHT) tileAt = 0 }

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
        idle = 0
        keys = false; zone = Zone.FIELD; hover = true; col = at
        deep = if (taking) town.column(at).indexOf(under(at, row)).coerceAtLeast(0) else 0
        aim()
    }
    private fun under(at: Int, row: Int) = if (row < 0) town.boatAt(at) else town.at(at, row) ?: town.column(at).firstOrNull()
    fun leave() { idle = 0; hover = false }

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

    private fun take(p: Piece?) { if (p == null) return; ears(Tone.LIFT); change(town.remove(p.id)) }

    private fun change(next: Town) {
        states = (states + next).takeLast(UNDO + 1)
        show()
        val i = idea
        if (i != null && !thanks && i.met(town)) {
            thanks = true; life.rejoice(col + .5f); ears(Tone.JOY); say("Oh, wie schön. Danke.")
        }
    }

    private fun show() { full = false; town = states.last(); undoable = states.size > 1; life.show(town); shelf.save(states); aim() }

    fun undo() { if (states.size > 1) { ears(Tone.LIFT); states = states.dropLast(1); show() } }

    fun choose(slot: Int) {
        idle = 0
        trayAt = slot; full = false
        when (slot) {
            POT -> { zone = if (zone == Zone.POTS) Zone.TRAY else Zone.POTS; ears(Tone.CLICK) }
            TAKE -> { if (!taking) say("Wegnehmen."); taking = true; closePots() }
            else -> { val k = Kind.entries[slot - 1]; if (k != kind || taking) say(k.spoken); kind = k; taking = false; closePots() }
        }
        deep = 0; aim()
    }
    private fun closePots() { if (zone == Zone.POTS) zone = Zone.TRAY }

    fun paint(c: Int) { idle = 0; color = c; ears(Tone.CLICK); say(COLOR_NAMES[c]); zone = Zone.TRAY; if (taking) { taking = false; trayAt = kind.ordinal + 1 }; aim() }

    // --- Knöpfe ---

    fun press(b: Top) {
        idle = 0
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
        idle = 0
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
                phase = Phase.BUILD; zone = Zone.FIELD
                if (town.pieces.isNotEmpty()) { change(Town.EMPTY); topAt = Top.UNDO; say("Jetzt ist wieder Platz. Der Pfeil holt deine Stadt zurück.") }
            }
            Tile.WAKE -> { life.wake(); phase = Phase.BUILD; zone = Zone.FIELD; say("Guten Morgen."); waves() }
            // Wer mehrmals schnell drückt, soll die Gutenacht noch sehen.
            Tile.CLOSE -> if (life.tick - nightFrom > 90) close()
        }
    }

    private fun night() {
        over = ending
        phase = Phase.NIGHT; tileAt = tiles.lastIndex; hover = false; closePots(); dropIdea(); life.sleep(); nightFrom = life.tick
        words = NIGHT_WORDS.takeIf { over }
        say(words ?: "Fertig für heute. Der Hafen geht schlafen. Gute Nacht.")
    }

    var closed by mutableStateOf(false); private set
    private fun close() { ears.waves(false); closed = true }

    /** Zurück führt immer zuerst an einen ruhigen Ort und erst von dort hinaus. */
    fun back() { idle = 0; when (phase) {
        Phase.BUILD -> if (zone == Zone.POTS) zone = Zone.TRAY else openMenu()
        Phase.MENU -> press(Tile.GO_ON)
        Phase.HELLO -> night()
        Phase.NIGHT -> press(Tile.CLOSE)
    } }

    // --- Fernbedienung ---

    fun key(k: Key) {
        idle = 0
        if (!keys) { keys = true; if (phase == Phase.BUILD && zone == Zone.FIELD && k != Key.OK) { aim(); return } }
        hover = false
        if (phase != Phase.BUILD) return when (k) {
            Key.LEFT -> tileAt = (tileAt - 1).coerceAtLeast(0)
            Key.RIGHT -> tileAt = (tileAt + 1).coerceAtMost(tiles.lastIndex)
            Key.OK -> press(tiles[tileAt.coerceIn(tiles.indices)])
            else -> Unit
        }
        when (zone) {
            Zone.FIELD -> when (k) {
                Key.LEFT -> aimAt(col - 1)
                Key.RIGHT -> aimAt(col + 1)
                Key.UP -> if (taking && deep > 0) deep-- else zone = Zone.TOP
                Key.DOWN -> if (taking && deep < town.column(col).lastIndex) deep++ else { zone = Zone.TRAY; shelfFound = true }
                Key.OK -> if (taking) take(target) else put()
            }
            Zone.TOP -> when (k) {
                Key.LEFT, Key.RIGHT -> { val all = tops; topAt = all[(all.indexOf(topAt) + if (k == Key.LEFT) -1 else 1).coerceIn(all.indices)] }
                Key.UP -> Unit
                Key.DOWN -> zone = Zone.FIELD
                Key.OK -> press(topAt)
            }
            Zone.TRAY -> when (k) {
                Key.LEFT -> walk(trayAt - 1)
                Key.RIGHT -> walk(trayAt + 1)
                Key.UP -> if (trayAt == POT) zone = Zone.POTS else zone = Zone.FIELD
                Key.DOWN -> Unit
                Key.OK -> if (trayAt == POT) choose(POT) else zone = Zone.FIELD
            }
            Zone.POTS -> when (k) {
                Key.LEFT -> color = (color - 1).coerceAtLeast(0)
                Key.RIGHT -> color = (color + 1).coerceAtMost(COLORS - 1)
                // Nach der Farbe geht es gleich zum Bauen, mit dem Stein von vorher.
                Key.OK, Key.UP -> { paint(color); trayAt = if (taking) TAKE else kind.ordinal + 1; zone = Zone.FIELD }
                Key.DOWN -> zone = Zone.TRAY
            }
        }
        if (zone == Zone.POTS || zone == Zone.FIELD) aim()
    }

    private fun aimAt(c: Int) { col = c.coerceIn(0, COLS - 1); deep = 0; aim() }

    /** Im Regal gilt sofort, was den Rahmen hat: ein Tastendruck weniger. */
    private fun walk(to: Int) { val t = to.coerceIn(POT, TAKE); if (t == trayAt) return; if (t == POT) trayAt = POT else choose(t) }

    // --- Ton ---

    private fun ears(tone: Tone) { if (sound) ears.play(tone) }
    private fun say(text: String) { if (sound) ears.say(text) }
    fun waves() = ears.waves(sound && waves && phase != Phase.HELLO)
}

val COLOR_NAMES = listOf("Rot.", "Gelb.", "Grün.", "Türkis.", "Blau.", "Lila.", "Rosa.", "Weiss.")
