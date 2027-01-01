package app.meinplayer.wuerfelwelt

import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.meinplayer.spiel.Allowance
import app.meinplayer.spiel.Evening
import app.meinplayer.spiel.Key
import app.meinplayer.spiel.Playing
import app.meinplayer.spiel.Spot
import app.meinplayer.spiel.Turn
import app.meinplayer.spiel.atRadio
import app.meinplayer.spiel.next
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/** CELL ist die Welt selbst: Dort steht der Rahmen auf einem Würfel und nicht auf einem Knopf. */
enum class Btn { START, MOON, UNDO, TURN, ZOOM, PLANS, SHOP, SHOVEL, DRAWER, MAT, LEAVE, MODEL, PLACES, MUMPEL, BUNDLE, HOME, SAW, OVEN, POT, DROP, STUFF, CARD, PREV, NEXT, NEW, LAND, ISLE, AWAY, CELL, GO_ON, ISLES, NIGHT, SOUND, FINISH, WAKE, CLOSE }
/** Ein Knopf; [n] zählt die gleichen durch. */
data class Id(val key: Btn, val n: Int = 0) { /** Eine Kachel im Regal. */ val shelved get() = key == Btn.SHOVEL || key == Btn.DRAWER || key == Btn.MAT }

interface Ears { fun play(tone: Tone); /** [after] wartet, bis der letzte Satz fertig ist. */ fun say(text: String, after: Boolean = false); fun quiet() }

const val SOON_WORDS = "Bald ist Feierabend in der Würfelwelt. Magst du noch etwas fertig bauen?"
const val NIGHT_WORDS = "Jetzt gehen in der Würfelwelt alle schlafen. Was du gebaut hast, bleibt stehen. Gute Nacht."
const val ASLEEP_WORDS = "In der Würfelwelt schlafen schon alle. Morgen geht es weiter. Gute Nacht."
private const val UNKNOWN_WORDS = "Das kennen wir noch nicht. In der Werkstatt kannst du es machen."
private const val SHOVEL_WORDS = "Die Schaufel. Tipp an, was weg soll."
/** So lange dauert es, bis es dunkel ist. */
const val FADE = 60 * 40
/** So viele Schritte gehen zurück. */
const val UNDO = 40
/** So viele neue Würfel kommen auf einmal, vom Karren wie aus der Werkstatt. */
const val LOAD = 5
/** So lange schaut man in der Werkstatt zu. */
const val WORK = 90
/** So lange steht am Anfang der ganze Plan da. */
const val INTRO = 130
private const val PONDER = 60 * 12

/** Eine Handlung, die im Bild noch nicht angekommen ist. */
class Change(val world: Cubes, val edit: Edit, val fly: Boolean)
/** Das Rechenblatt. [got] Plätze sind schon belegt; [offer] sind die drei Bündel. */
data class Sheet(val ask: Ask, val got: Int = ask.have) { val left get() = ask.need - got; val full get() = left == 0; val offer = bundles(left) }
/** Was in der Werkstatt gerade entsteht. [first] heisst: zum ersten Mal. */
class Work(val at: Btn, val from: List<Block>, val to: Block, val since: Int, val first: Boolean)
/** Wie man etwas macht: an welcher Station, und woraus. */
class Recipe(val at: Btn, val from: List<Block>)
val DROPS = listOf(Block.RED, Block.YELLOW, Block.BLUE)
private val STUFF = listOf(Block.EARTH, Block.SAND, Block.STONE, Block.TRUNK, Block.LEAF, Block.WATER, Block.PLANK, Block.BRICK, Block.GLASS)

/** In diesen Bauten kann ein Wolli wirklich schlafen. */
private val HOUSES = setOf("haus", "baumhaus", "leuchtturm", "burg")

/** Der allererste Auftrag: eine Treppe aus drei Würfeln vom Fels hinunter. */
internal val STAIRS = listOf(at(7, 5, 3), at(7, 5, 4), at(8, 5, 3))
private val PEAK = at(6, 5, 6)
private val STAIR_VIEW = View(0, Zoom.NEAR, 6.5f, 4f)

/** Das ganze Spiel ohne Bild und Ton. Freies Bauen ist der Grundzustand; Werkstatt und Pläne sind nur zwei Knöpfe. */
class Play(private val shelf: Shelf, private val ears: Ears, val calm: Boolean, resume: String? = null, private val tv: Boolean = false, allowance: Allowance? = null, over: Boolean = false) : Playing {
    /** Alles, was bleibt. Jede Handlung ergibt einen neuen Stand. */
    var s by mutableStateOf(shelf.load() ?: State()); private set
    var page by mutableStateOf(Page.HELLO); private set
    var view by mutableStateOf(s.view); private set
    var menu by mutableStateOf(false); private set
    var focus by mutableStateOf(Id(Btn.START)); private set
    /** Der Leuchtrahmen erscheint nur, wenn mit Tasten gespielt wird. */
    var keys by mutableStateOf(tv); private set
    var sound by mutableStateOf(shelf.flag("ton", true)); private set
    override var closed by mutableStateOf(false); private set
    /** Wo auf diesem Bildschirm alles steht. Die Seite trägt hier ihre wirkliche Grösse ein. */
    var layout by mutableStateOf(Layout(960f, 600f, tv)); private set
    var port = layout.port(1f); private set
    fun screen(l: Layout, density: Float) {
        // Hochkant passen mehr Karten auf ein Blatt: Aufgeschlagen bleibt das mit denselben Plänen.
        if (l.perPage != layout.perPage) leaf = (leaf * layout.perPage / l.perPage).coerceIn(0, (PLANS.size - 1) / l.perPage)
        layout = l; port = l.port(density); if (keys && page == Page.WORLD) follow(cursor)
    }

    private val evening = Evening(allowance, over, FADE)
    val over get() = evening.over
    val words get() = evening.words
    override val ending get() = evening.ending
    override val place get() = page.name
    override val greeting get() = page == Page.HELLO
    /** Fast überall, auch beim Bauen: Wo genau, rechnet [Layout.holds]. Es ändert sich selten, darum wird nur dann neu gezeichnet. */
    override val quiet get() = page == Page.HELLO || menu || beside
    private val beside by derivedStateOf { layout.holds(this) }
    override val slim get() = layout.slim
    /** Beim Bauen gehören alle Pfeile dem Rahmen auf den Würfeln. Zum Radio geht es vom Regal aus nach unten, und vom untersten Knopf links, denn dort steht es. */
    override fun edge(k: Key): Boolean {
        if (!outside) return spots().next(focus, k) == focus
        return keys && k == Key.DOWN && (focus.shelved || focus.key != Btn.CELL && spots().filter { !it.id.shelved }.let { all -> all.next(focus, k) == focus && all.first { it.id == focus }.x * 80 < layout.w / 2 })
    }
    /** Vom Radio führt Zurück beim Bauen gleich wieder zu den Würfeln und nicht erst ins Menü. */
    override fun backFromRadio() { if (outside) { touched(); cancel(); focus = Id(Btn.CELL); tone(Tone.POP) } else back() }

    val isle get() = s.isle
    val world get() = s.isle.world
    /** In der Hand; null ist die Schaufel. */
    val hand get() = s.hand
    val undoable get() = !s.undo[s.open].isNullOrEmpty()
    fun knows(b: Block) = b in s.stock

    var drawer by mutableStateOf(s.hand?.drawer ?: Drawer.NATURE); private set
    /** Wer gerade auf der Insel lebt. */
    var folk = Folk(isle.land, 2 + s.done.size, isle.id * 7, calm); private set

    // --- Der offene Plan ---
    val plan: Plan? get() = if (s.busy) isle.site?.let { plan(it.plan) } else null
    /** Die Schicht, die gerade dran ist. */
    var layer by mutableIntStateOf(0); private set
    /** Die Plätze dieser Schicht, am Anfang des Spiels die der Treppe. */
    private val plot = Scene()
    /** Was als Nächstes leuchtet. */
    private var ahead = -1
    /** Wer lange überlegt oder das Vorbild anschaut, sieht auch bei den schweren Plänen die Umrisse. */
    private var reveal = false
    /** Bis dahin steht der ganze Plan da. */
    private var intro = -1
    /** Welche Schicht schon angesagt ist. */
    private var storeyOf = -1; private var storeySaid = false
    private var asked = false
    /** Beim allerersten Plan wird noch gesagt, wie es geht, sobald es wirklich etwas zu setzen gibt. */
    private var tapSoon = false
    private var dueAt = -1
    var sheet by mutableStateOf<Sheet?>(null); private set
    private var sheetEnd = -1
    /** Seit wann die Plätze gezählt werden. */
    var counting = -9999; private set
    /** Das Vorbild steht gross da. */
    var large by mutableStateOf(false); private set
    /** Die Materialien dieser Schicht. Bei einem Muster stehen immer beide Farben zur Wahl. */
    private var palette by mutableStateOf<List<Block>>(emptyList())
    val mats: List<Block> get() = if (plan != null) palette else drawer.list

    // --- Werkstatt, Pläne, Inseln ---
    /** Dafür kam das Kind in die Werkstatt. */
    var errand by mutableStateOf<Block?>(null); private set
    var picked by mutableStateOf<Block?>(null); private set
    var work by mutableStateOf<Work?>(null); private set
    private var homeAt = -1
    val stuff: List<Block> get() = STUFF.filter { knows(it) && !(work?.first == true && work?.to == it) }
    /** Welches Blatt mit Plänen aufgeschlagen ist. */
    var leaf by mutableIntStateOf(0); private set
    /** Es wird gerade eine Landschaft für die neue Insel gewählt. */
    var lands by mutableStateOf(false); private set
    /** Für einen Plan fehlte der Platz, darum steht das Kind jetzt vor den Inseln. */
    private var full by mutableStateOf(false)
    val canPutAway get() = s.isles.size > 1 && s.away.size < CRATE
    val canFetch get() = s.away.isNotEmpty() && s.isles.size < SPACE

    // --- Was sich bewegt ---
    var tick = 0; private set
    /** 0 ist Tag, 1 ist Nacht. */
    var dark = if (s.night || over) 1f else 0f; private set
    var joy = 0; private set
    var joyAt = 0; private set
    private var nightFrom = 0
    private var opened = -9999
    private var idle = 0
    /** Was die Bühne noch nachmalen muss. */
    val changes = ArrayDeque<Change>()
    private val tunes = ArrayDeque<Pair<Int, Tone>>()
    private var brought = false
    private var mumpelAt by mutableIntStateOf(-1)
    private var free = 0
    private var freeTicks = 0
    private var glowPlans by mutableStateOf(false)
    private var glowEnd = 0
    /** Den Weg zum Regal kann mit der Fernbedienung niemand erraten. Gesagt wird er, bis ihn das Kind einmal gegangen ist, höchstens dreimal, solange es spielt. */
    private var shelfSaid = 0; private var shelfAt = -1
    /** Bis dahin wippt das Zeichen der Zurück-Taste neben dem Regal. */
    var signEnd = -1; private set

    // --- Finger und Rahmen ---
    /** Wohin der Finger gerade zeigt, oder -1. */
    private var aimed = -1
    private var down = false; private var sliding = false; private var wet = false
    private var x0 = 0f; private var y0 = 0f; private var fx = 0f; private var fy = 0f; private var ax = 0f; private var ay = 0f
    private var before = -1; private var changed = 0
    private var lastCell = -1; private var lastTick = -9999; private var lastX = 0f; private var lastY = 0f
    /** Was die Schaufel zuletzt weggenommen hat, wann, und ob es etwas Selbstgebautes war. Im Plan leuchtet dieser Platz gleich wieder, aber wer eben gegraben hat, will dort nichts bauen. */
    private var dugCell = -1; private var dugAt = -9999; private var dugOwn = false
    /** Seit wann der Rahmen vom Regal zurück bei den Würfeln ist. */
    private var outAt = -9999
    private var followAt = -1
    private var glide: View? = null
    /** Der Rahmen beim freien Bauen und bei der Schaufel, und der Platz im Plan. */
    private var walk = Step(7, 8, 3, 3)
    /** Der Finger kam, bevor nach dem Drehen das neue Bild da war: Schieben geht, gebaut wird nichts. */
    private var early = false
    private var turned = -9999; private var lastRot = view.rot; private var lastZoom = view.zoom
    private var mark = -1
    /** So hoch ist hier gebaut. */
    private val peak: Int get() { val w = world; var n = 0; for (y in 0 until SIDE) for (x in 0 until SIDE) n = maxOf(n, w.top(x, y)); return n }
    private var wide = view; private var wideOf: View? = null
    private val scene = Scene(); private var fresh = true

    /** Ein neuer Ort ist erst nach einem Augenblick berührbar: Wer schnell zweimal tippt, meint nicht den Knopf, der gerade erst unter dem Finger erschienen ist. */
    val settled get() = tick - opened >= 15
    /** Steht die Welt schon so im Bild, wie [look] sie meint? Das weiss nur die Bühne. */
    var shown: () -> Boolean = { true }
    private fun watch() { val v = look; if (v.rot != lastRot || v.zoom != lastZoom) { lastRot = v.rot; lastZoom = v.zoom; turned = tick } }
    /** Nach dem Drehen steht noch einen Augenblick das alte Bild da, und getroffen würde ein ganz anderer Würfel. Länger als drei Sekunden hält das niemanden auf. */
    private val blind: Boolean get() { watch(); return tick - turned < 180 && !shown() }

    init {
        folk.step(world, false)
        when {
            over -> { page = Page.NIGHT; evening.asleep(ASLEEP_WORDS); folk.sleep(world, view.rot) }
            resume != null -> Page.entries.firstOrNull { it.name == resume }?.let { open(if (it == Page.HELLO) Page.WORLD else it); if (it == Page.NIGHT) folk.sleep(world, view.rot); if (it == Page.SHOP && plan != null) { refresh(); errand = stranger(); prepare() } }
        }
        focus = entry()
    }

    override fun greet() = when {
        over -> say(words ?: ASLEEP_WORDS)
        page == Page.HELLO -> say(if (s.lead == Lead.STAIR) "Hallo. Schön, dass du da bist." else "Willkommen zurück in der Würfelwelt.")
        else -> Unit
    }

    fun step() {
        tick++; idle++; watch()
        val want = if (page == Page.NIGHT || s.night) 1f else if (ending) .8f else 0f
        dark = if (want > dark) (dark + if (page == Page.NIGHT || s.night) 1f / 240 else .8f / FADE).coerceAtMost(want) else (dark - 1f / 240).coerceAtLeast(want)
        if (page == Page.WORLD || page == Page.HELLO || page == Page.NIGHT) folk.step(world, page == Page.NIGHT || s.night)
        if (joy > 0 && !menu) joy--
        while (tunes.isNotEmpty() && tunes.first().first <= tick) tone(tunes.removeFirst().second)
        if (glowPlans && tick > glowEnd) glowPlans = false
        if (page == Page.WORLD && !menu) live()
        work?.let { if (tick - it.since >= WORK) made(it) }
        if (homeAt in 0..tick && page == Page.SHOP) { homeAt = -1; open(Page.WORLD) }
        slide()
        when (evening.step(page != Page.HELLO && page != Page.NIGHT, page != Page.HELLO && page != Page.NIGHT && !menu && sheet == null, down, work != null, SOON_WORDS)) {
            Turn.NONE, Turn.DUSK -> Unit
            Turn.SOON -> say(SOON_WORDS)
            Turn.NIGHT -> night()
        }
    }
    /** Alles, was auf der Insel von selbst geschieht. */
    private fun live() {
        if (intro in 0..tick) { intro = -1; fresh = true }
        // Fehlt das Material noch, geht es zuerst in die Werkstatt: Dann kommt dieser Satz erst danach.
        if (tapSoon && plan != null && intro < 0 && dueAt < 0 && sheet == null && !large && stranger() == null) { tapSoon = false; say(if (keys) "Drück auf die runde Taste in der Mitte." else "Tipp auf die leuchtenden Plätze.", true) }
        if (keys && sound && !s.way && shelfSaid < 3 && s.lead >= Lead.FREE && focus.key == Btn.CELL && outside && intro < 0 && !tapSoon) { if (shelfAt < 0) shelfAt = tick + 60 else if (tick >= shelfAt && idle > 40) { shelfSaid++; shelfAt = tick + 60 * 180; signEnd = tick + 60 * 8; say("Mit der Zurück-Taste kommst du zum Regal.", true) } }
        if (dueAt in 0..tick && !down && !large) { dueAt = -1; openSheet() }
        if (sheetEnd in 0..tick) closeSheet()
        if (plan?.help == Help.FRAME && !reveal && idle > PONDER) { reveal = true; fresh = true }
        if (followAt in 0..tick && !down) { followAt = -1; if (lastCell >= 0) follow(lastCell) }
        if (mumpelAt in 0..tick) { mumpelAt = -1; if (s.lead == Lead.SPARK) mumpelComes() }
        if (s.lead == Lead.FREE && plan == null && sheet == null) { freeTicks++; if ((free >= 12 || freeTicks > 60 * 120) && !down && idle > 30) { lead(Lead.DONE); glow(); say("Mumpel hat auch Baupläne. Wenn du magst, schau hinein.") } }
    }
    private fun glow() { glowPlans = true; glowEnd = tick + 60 * 8 }

    // --- Von Ort zu Ort ---

    /** Alles liegt schon auf dem Gerät, bevor jemand weitergeht. */
    private fun save() = shelf.save(s.copy(page = page.takeIf { it != Page.HELLO && it != Page.NIGHT } ?: s.page, view = view).also { s = it })

    private fun open(to: Page) {
        page = to; menu = false; large = false; opened = tick; cancel(); dugCell = -1; picked = null; homeAt = -1; lands = false; full = false; if (sheet != null) closeSheet()
        work?.let { work = null }
        if (to == Page.WORLD) arrive() else { errand = null; intro = -1; dueAt = -1 }
        if (to == Page.PLANS) leaf = card() / layout.perPage
        focus = entry(); if (to != Page.HELLO && to != Page.NIGHT) save()
    }
    /** Auf der Insel angekommen: Rahmen, Plan und Anfang stehen bereit. */
    private fun arrive() {
        errand = null; if (view.zoom == Zoom.FAR && (keys || plan != null)) view = view.copy(zoom = Zoom.NEAR)
        if (s.lead == Lead.STAIR && (isle.land != Land.MEADOW || STAIRS.any { world[it] != Block.AIR && world[it] != Block.RED })) s = s.copy(lead = Lead.FREE)
        if (s.lead == Lead.STAIR) { folk.put(0, PEAK); view = STAIR_VIEW.let { v -> val high = port.screenY(v, PEAK) - port.cube(v) - layout.free.y * port.density.coerceAtMost(1f); if (high < 0) port.moved(v, 0f, -high) else v }; if (hand == null) hold(Block.RED) }
        if (s.lead == Lead.SPARK) { if (world[treasure] == Block.SPARK && isle.land == Land.MEADOW) mumpelAt = tick + 30 else s = s.copy(lead = Lead.FREE) }
        refresh(); if (plan != null) storey(); walk = world.settle(centre(), hand == null, view.rot)
    }
    private val treasure get() = Land.MEADOW.treasure[0]
    /** Was in der Mitte des Bildes liegt. */
    private fun centre() = at(view.x.toInt().coerceIn(0, 15), view.y.toInt().coerceIn(0, 15), 3)

    /** Die Karte, an der es am ehesten weitergeht: ein angefangener Plan, sonst der nächste neue. */
    private fun card(): Int { val q = isle.site ?: isle.waiting.firstOrNull(); return PLANS.indexOfFirst { if (q != null) it.id == q.plan else it.id !in s.done }.coerceAtLeast(0) }

    /** Wo der Rahmen steht, wenn man an einen Ort kommt: auf dem, was man dort als Nächstes tut. */
    private fun entry(): Id = when {
        menu -> Id(Btn.GO_ON)
        sheet != null -> Id(Btn.BUNDLE)
        large -> Id(Btn.MODEL)
        else -> when (page) { Page.HELLO -> Id(Btn.START); Page.NIGHT -> Id(Btn.CLOSE); Page.WORLD -> stranger()?.let { Id(Btn.MAT, mats.indexOf(it)) } ?: Id(Btn.CELL); Page.SHOP -> Id(Btn.STUFF)
            Page.PLANS -> Id(Btn.CARD, card()); Page.ISLES -> if (lands) Id(Btn.LAND) else Id(Btn.ISLE, s.isles.indexOf(isle)) }
    }

    // --- Tasten ---

    fun spots(): List<Spot<Id>> = layout.boxes(this).map { (id, r) -> Spot(id, (r.x + r.w / 2) / 80, (r.y + r.h / 2) / 80) }
    /** Die Kachel, die zu dem gehört, was in der Hand liegt. */
    private fun held() = hand?.let { b -> mats.indexOf(b).takeIf { it >= 0 }?.let { Id(Btn.MAT, it) } ?: if (plan == null) Id(Btn.DRAWER) else null } ?: Id(Btn.SHOVEL)
    private val outside get() = page == Page.WORLD && !menu && !large && sheet == null

    override fun key(k: Key) {
        touched(); evening.heard()
        // Die erste Taste zeigt nur, wo der Rahmen steht, wenn bisher mit dem Finger gespielt wurde.
        if (!keys) { keys = true; cancel(); if (outside) { focus = Id(Btn.CELL); if (view.zoom == Zoom.FAR) view = view.copy(zoom = Zoom.NEAR); walk = world.settle(if (lastCell >= 0) lastCell else centre(), hand == null, view.rot); follow(cursor); return }; settle(); if (k != Key.OK) return }
        settle()
        when {
            focus.key == Btn.CELL -> outdoors(k)
            k == Key.OK -> if (settled) { val f = focus; if (outside && (f.key == Btn.SHOVEL || f.key == Btn.MAT && mats.getOrNull(f.n)?.let(::knows) == true)) { press(f); focus = Id(Btn.CELL); outAt = tick } else press(f) }
            outside && focus.shelved -> along(k)
            outside -> { val n = spots().filter { k != Key.LEFT && k != Key.RIGHT || !it.id.shelved }.next(focus, k); focus = if (n.shelved) held() else n }
            // Hochkant liegt das Menü in zwei Reihen; Links und Rechts gehen der Reihe nach durch alle.
            menu && (k == Key.LEFT || k == Key.RIGHT) -> { val all = spots(); focus = all[(all.indexOfFirst { it.id == focus } + if (k == Key.RIGHT) 1 else -1).coerceIn(0, all.lastIndex)].id }
            else -> focus = spots().next(focus, k)
        }
    }
    private fun settle() { if (focus.key == Btn.CELL && outside) return; val all = spots(); if (all.isNotEmpty() && all.none { it.id == focus }) focus = entry().takeIf { e -> e.key == Btn.CELL || all.any { it.id == e } } ?: all[0].id }
    /** Im Regal wählen Links und Rechts sofort. */
    private fun along(k: Key) {
        if (k == Key.UP) { focus = Id(Btn.TURN); return }
        if (k != Key.LEFT && k != Key.RIGHT) return
        val all = layout.boxes(this).filterKeys { it.shelved }.entries.sortedWith(compareBy({ it.value.y }, { it.value.x })).map { it.key }
        val n = all[(all.indexOf(focus) + if (k == Key.RIGHT) 1 else -1).coerceIn(0, all.lastIndex)]; if (n == focus) return; focus = n; if (!s.way) { s = s.copy(way = true); signEnd = -1; save() }
        if (n.key == Btn.SHOVEL) take(null) else if (n.key == Btn.MAT) mats[n.n].let { if (knows(it)) take(it) else tone(Tone.POP) } else tone(Tone.POP)
    }
    /** Im Plan springt der Rahmen von Platz zu Platz. */
    private val jumping get() = hand != null && plot.wants > 0
    val cursor: Int get() = if (jumping) (if (mark >= 0) mark else ahead) else walk.cell(view.rot)
    private fun outdoors(k: Key) {
        if (k == Key.OK) {
            // Ein doppelter Druck im Regal nimmt nur etwas in die Hand und tut hier noch nichts.
            if (!settled || blind || tick - outAt <= TWICE) return
            if (view.zoom == Zoom.FAR) { view = port.around(view, cursor); return tone(Tone.POP) }
            val c = cursor; if (c < 0) return
            when {
                hand == null -> spade(c)
                jumping -> { put(c); if (plan != null || s.lead != Lead.DONE) walk = world.settle(c, false, view.rot) }
                walk.z >= SIDE -> high()
                else -> { put(c); walk = world.built(walk, view.rot) }
            }
            if (page == Page.WORLD && sheet == null) follow(cursor); return
        }
        dugCell = -1
        if (jumping) { val u = port.cube(view); val all = ArrayList<Spot<Int>>(); for (i in 0 until plot.wants) { val e = plot.want[i]; if (e and Scene.DONE == 0) all += Spot(e and 4095, port.screenX(view, e and 4095) / u, port.screenY(view, e and 4095) / u) }; mark = all.next(cursor, k) }
        else walk = if (hand == null) world.dig(walk, k, view.rot) else world.build(walk, k, view.rot)
        follow(cursor)
    }
    /** Die Schaufel unter dem Rahmen. */
    private fun spade(c: Int) {
        if (plan != null && c + 256 < CELLS && empty(c + 256) && wild(c)) {
            // Was hier leuchtet, hat das Kind eben selbst weggegraben. Erst nach einem Pfeil meint es den Platz.
            if (dugCell >= 0) return tone(Tone.HMM)
            offer(c + 256); if (hand != null) walk = world.settle(c, false, view.rot)
        }
        // Ein doppelter Druck nimmt den eigenen Würfel weg und nicht auch noch die Wiese darunter.
        else if (dugOwn && wild(c) && tick - dugAt <= TWICE) return
        else if (dig(c)) walk = world.dug(walk, view.rot)
    }
    private fun touched() { evening.touch(); idle = 0 }

    // --- Knöpfe ---

    /** Mit dem Finger angetippt. */
    fun tap(id: Id) { keys = false; if (id.key == Btn.POT && page == Page.SHOP || layout.boxes(this).containsKey(id)) { focus = id; press(id) } }

    fun press(id: Id) {
        touched()
        when (id.key) {
            Btn.START -> begin()
            Btn.MOON -> openMenu()
            Btn.GO_ON -> { menu = false; opened = tick; focus = entry(); tone(Tone.POP) }
            Btn.ISLES -> { open(Page.ISLES); tone(Tone.PAGE); say("Welche Insel magst du besuchen?") }
            Btn.NIGHT -> { s = s.copy(night = !s.night); menu = false; opened = tick; focus = entry(); tone(Tone.POP); say(if (s.night) "Jetzt ist es Nacht. Schau, was alles leuchtet." else "Jetzt ist es wieder Tag."); save() }
            Btn.SOUND -> { sound = !sound; shelf.flag("ton", true, sound); if (sound) { tone(Tone.POP); say("Der Ton ist an.") } else ears.quiet() }
            Btn.FINISH -> night()
            Btn.WAKE -> { s = s.copy(night = false); folk.mumpel(MumpelAct.AWAY, 0); say("Guten Morgen."); open(Page.WORLD); if (s.lead == Lead.STAIR) say("Der kleine Wolli möchte herunter. Bau ihm eine Treppe.", true) }
            // Wer mehrmals schnell drückt, soll die Gutenacht noch sehen.
            Btn.CLOSE -> if (tick - nightFrom > 90) closed = true
            Btn.UNDO -> if (page == Page.ISLES) fetch() else undo()
            Btn.TURN -> turn()
            Btn.ZOOM -> if (view.zoom == Zoom.FAR) near(centre()) else far()
            Btn.PLANS -> { glowPlans = false; if (s.lead != Lead.DONE) lead(Lead.DONE); open(Page.PLANS); tone(Tone.PAGE); say("Welchen Plan magst du bauen?") }
            Btn.SHOP -> shop(null)
            Btn.SHOVEL -> take(null)
            Btn.DRAWER -> { drawer = Drawer.entries[(drawer.ordinal + 1) % 3]; tone(Tone.PAGE) }
            Btn.MAT -> mats.getOrNull(id.n)?.let { if (knows(it)) take(it) else if (it == Block.SPARK) take(null) else shop(it) }
            Btn.LEAVE -> { tapSoon = false; s = s.copy(busy = false); drawer = hand?.drawer ?: drawer; opened = tick; intro = -1; dueAt = -1; refresh(); walk = world.settle(centre(), hand == null, view.rot); focus = Id(Btn.CELL); tone(Tone.POP); say("Der Plan wartet auf dich."); save() }
            Btn.MODEL -> { large = !large; opened = tick; reveal = true; fresh = true; focus = if (large) Id(Btn.MODEL) else Id(Btn.CELL); tone(Tone.PAGE); if (large) say("Schau, so soll es aussehen.") }
            Btn.PLACES -> sheet?.let { counting = tick; say(it.ask.count()) }
            Btn.MUMPEL -> { ears.quiet(); tone(Tone.WHISTLE); closeSheet() }
            Btn.BUNDLE -> bundle(id.n)
            Btn.HOME -> { tone(Tone.POP); home() }
            Btn.SAW, Btn.OVEN, Btn.POT, Btn.DROP, Btn.STUFF -> workshop(id)
            Btn.CARD -> choose(PLANS[id.n])
            Btn.PREV, Btn.NEXT -> { val n = (PLANS.size + layout.perPage - 1) / layout.perPage; leaf = (leaf + if (id.key == Btn.NEXT) 1 else n - 1) % n; tone(Tone.PAGE) }
            Btn.NEW -> { lands = true; opened = tick; focus = entry(); tone(Tone.PAGE) }
            Btn.LAND -> { val i = Isle((s.isles + s.away).maxOf { it.id } + 1, Land.entries[id.n]); if (s.isles.size < SPACE) { s = s.copy(isles = s.isles + i); visit(i); say(i.land.spoken) } }
            Btn.ISLE -> s.isles.getOrNull(id.n)?.let { visit(it); say(it.land.spoken) }
            Btn.AWAY -> if (canPutAway) { val gone = isle; val left = s.isles - gone; s = s.copy(isles = left, away = s.away + gone, undo = s.undo - gone.id, busy = false); land(left.first()); opened = tick; focus = Id(Btn.UNDO); tone(Tone.PAGE); say("Die Insel liegt jetzt in der Kiste."); save() }
            Btn.CELL -> Unit
        }
    }
    private fun begin() {
        tone(Tone.WHISTLE); if (plan != null) say("Hier bauen wir weiter."); open(Page.WORLD)
        if (s.lead == Lead.STAIR) { say("Der kleine Wolli möchte herunter. Bau ihm eine Treppe."); say(if (keys) "Drück auf die runde Taste in der Mitte." else "Tipp auf den leuchtenden Würfel.", true) }
        else if (plan == null && s.lead == Lead.FREE) say("Jetzt bist du dran. Bau, was du magst.")
    }
    private fun home() { if (lands) { lands = false; opened = tick; focus = entry() } else open(Page.WORLD) }
    private fun openMenu() { cancel(); menu = true; opened = tick; focus = entry(); tone(Tone.POP); say("Weiterbauen, oder fertig für heute?") }
    private fun night() { cancel(); menu = false; large = false; if (sheet != null) closeSheet(); save(); page = Page.NIGHT; nightFrom = tick; opened = tick; evening.night(NIGHT_WORDS); folk.sleep(world, view.rot); focus = entry(); say(words ?: if (s.done.none { it in HOUSES }) "Fertig für heute. Was du gebaut hast, bleibt stehen. Gute Nacht." else "Fertig für heute. Die Wollis kuscheln sich in deine Häuser. Gute Nacht.") }
    fun heard() = evening.heard()
    override fun hidden() { cancel(); if (page != Page.HELLO && page != Page.NIGHT) save() }
    override fun morning() { evening.morning(); if (page == Page.NIGHT) focus = Id(Btn.WAKE) }

    /** Zurück geht genau einen Schritt hinauf, und hinaus führt es immer nur über die Nacht. */
    override fun back() {
        touched(); cancel()
        when {
            menu -> press(Id(Btn.GO_ON))
            page == Page.HELLO -> night()
            page == Page.NIGHT -> press(Id(Btn.CLOSE))
            sheet != null -> press(Id(Btn.MUMPEL))
            large -> press(Id(Btn.MODEL))
            page != Page.WORLD -> press(Id(Btn.HOME))
            !keys -> openMenu()
            focus.key == Btn.CELL -> { focus = held(); tone(Tone.POP) }
            focus.shelved -> openMenu()
            else -> { focus = Id(Btn.CELL); tone(Tone.POP) }
        }
    }

    // --- Schauen ---

    /** Gedreht wird um die Mitte des Bildes, mit Tasten um den Rahmen, und wer hoch hinaufschaut, dreht um das, was er dort sieht. Sonst läge nach einem Blick auf eine Turmspitze die ganze Insel neben dem Bild. */
    private fun turn() {
        val mid = if (port.lifted(view)) middle() else -1; val c = cursor.coerceAtLeast(0); view = view.copy(rot = view.rot + 1 and 3); glide = null; walk = world.settle(c, hand == null, view.rot)
        if (view.zoom == Zoom.NEAR) if (keys && cursor >= 0) view = port.around(view, cursor) else if (mid >= 0) view = port.around(view, mid); tone(Tone.TURN); save()
    }
    /** Der Würfel, den man am nächsten bei der Mitte des Bildes sieht. */
    private fun middle(): Int {
        val f = layout.free; val x = (f.x + f.w / 2) * port.density; val y = (f.y + f.h / 2) * port.density; var best = centre(); var least = Float.MAX_VALUE
        for (c in 256 until CELLS) { if (!world.digs(c)) continue; val d = hypot(port.screenX(view, c) - x, port.screenY(view, c) - y); if (d < least && !world.hidden(port.sight(view), c)) { least = d; best = c } }
        return best
    }
    private fun far() { glide = null; if (view.zoom != Zoom.FAR) { view = view.copy(zoom = Zoom.FAR); tone(Tone.PAGE) } }
    private fun near(c: Int) { glide = null; if (view.zoom != Zoom.NEAR) { view = port.around(view, c); tone(Tone.PAGE) } }
    /** Zwei Finger verschieben oder wechseln zwischen nah und fern. */
    fun pan(dx: Float, dy: Float) { if (outside && settled) { touched(); glide = null; view = port.moved(view, dx, dy, peak) } }
    fun pinch(near: Boolean) { if (outside && settled) { touched(); if (near) near(centre()) else far() } }
    /** Holt diese Zelle weich herein, wenn sie zu weit am Rand liegt. */
    private fun follow(c: Int) {
        if (c < 0 || view.zoom == Zoom.FAR) return
        val f = layout.free; val d = port.density; val from = glide ?: view; val x = port.screenX(from, c); val y = port.screenY(from, c); val l = (f.x + f.w * .24f) * d; val r = (f.x + f.w * .76f) * d; val t = (f.y + f.h * .26f) * d; val b = (f.y + f.h * .80f) * d
        val dx = if (x < l) l - x else if (x > r) r - x else 0f; val dy = if (y < t) t - y else if (y > b) b - y else 0f
        if (dx != 0f || dy != 0f) { val n = port.moved(from, dx, dy, maxOf(peak, c.cz)); if (calm) view = n else glide = n }
    }
    private fun slide() { val g = glide ?: return; if (g.rot != view.rot || g.zoom != view.zoom || abs(g.x - view.x) + abs(g.y - view.y) < .03f) { if (g.rot == view.rot && g.zoom == view.zoom) view = g; glide = null } else view = view.copy(x = view.x + (g.x - view.x) * .13f, y = view.y + (g.y - view.y) * .13f) }
    /** So schaut die Bühne hin: beim Begrüssen und in der Nacht auf die ganze Insel. */
    val look: View get() { if (page != Page.HELLO && page != Page.NIGHT) return view; if (wideOf !== view) { wideOf = view; wide = view.copy(zoom = Zoom.FAR) }; return wide }

    // --- Der Finger ---

    /** Alle Punkte sind Bildpunkte des Bildschirms. Der Finger zeigt zuerst nur, was geschähe; erst das Loslassen gilt. */
    fun down(x: Float, y: Float) {
        cancel(); if (!outside || !settled) return
        touched(); keys = false; focus = Id(Btn.CELL); down = true; early = blind; x0 = x; y0 = y; fx = x; fy = y; ax = x; ay = y; before = -1; changed = tick
        val h = port.hit(world, view, x, y); wet = h == MISS || world[h.cell] == Block.SEA; if (view.zoom == Zoom.NEAR && !early) aimed = target(x, y)
    }
    fun move(x: Float, y: Float) {
        if (!down || !outside) return
        touched(); val u = port.cube(view)
        if (sliding) { view = port.moved(view, x - fx, y - fy, peak); fx = x; fy = y; return }
        fx = x; fy = y
        // Auf dem Meer rückt das Bild sofort mit, auf dem Land erst, wenn der Finger weit gezogen wird: Dann will niemand mehr einen einzelnen Würfel treffen.
        val far = hypot(x - x0, y - y0) / port.cube(NEARLY); val drag = wet && far > .35f || far > PULL
        if (drag || view.zoom == Zoom.FAR) { if (drag) { sliding = true; glide = null; aimed = -1; before = -1 }; return }
        if (early) return
        // Die Wahl wechselt erst, wenn der Finger deutlich weitergerückt ist: Ein zittriger Finger baut trotzdem dort, wo er wollte.
        if (hypot(x - ax, y - ay) < .35f * u) return
        val n = target(x, y); if (n != aimed) { before = aimed; changed = tick; aimed = n; ax = x; ay = y }
    }
    fun lift() {
        if (!down) return
        val slid = sliding; val c = if (tick - changed < 5 && before >= 0) before else aimed; val x = fx; val y = fy; cancel(); if (slid || early || !outside) return
        if (view.zoom == Zoom.FAR) { val h = port.hit(world, view, x, y); if (h != MISS && hypot(x - x0, y - y0) < 24 * port.density) near(h.cell); return }
        if (hand == null) { if (poke(x, y)) return; if (c >= 0) { if (plan != null && empty(c)) offer(c) else if (dig(c)) { lastX = x; lastY = y } } else if (wet) tone(Tone.SPLASH) }
        else if (c == HIGH) high() else if (c >= 0) { put(c); lastTick = tick; lastX = x; lastY = y }
        // Wer ganz am Rand baut, dem rückt das Bild nach, aber erst, wenn er kurz nichts tut.
        if (x < port.w / 6f || x > port.w * 5 / 6f || y < port.h / 6f || y > port.h * 5 / 6f) followAt = tick + 36
    }
    /** Ein zweiter Finger, ein Anruf, eine andere Seite: Nichts geschieht. */
    fun cancel() { down = false; sliding = false; aimed = -1; before = -1 }

    /** Wohin der Würfel käme, oder was die Schaufel meint. -1 heisst: hier nichts. */
    private fun target(x: Float, y: Float): Int {
        if (hand == null) return under(x, y)
        val near = snap(x, y); if (near >= 0) return near
        // Gleich nochmals an derselben Stelle: Der nächste Würfel kommt obenauf, so wächst ein Turm.
        if (tick - lastTick <= TWICE && lastCell >= 0 && hypot(x - lastX, y - lastY) < .5f * port.cube(view) && lastCell + 256 < CELLS && world[lastCell] != Block.AIR && world[lastCell + 256] == Block.AIR) return lastCell + 256
        val h = port.hit(world, view, x, y)
        if (h == MISS) return -1
        val c = h.cell; val up = if (c.cz == SIDE - 1) HIGH else if (world[c + 256] == Block.AIR) c + 256 else -1
        if (h.face == Face.TOP || h.rim && up >= 0) return up
        val v = port.sight(view).turn(c); val vx = v.cx + if (h.face == Face.RIGHT) 1 else 0; val vy = v.cy + if (h.face == Face.FRONT) 1 else 0
        return if (vx > 15 || vy > 15) up else port.sight(view).world(vx, vy, v.cz).let { if (world[it] == Block.AIR) it else -1 }
    }
    /** Was die Schaufel meint. */
    private fun under(x: Float, y: Float): Int {
        // Gleich nochmals an derselben Stelle: Der zweite Tipp eines Doppeltipps nimmt nicht noch etwas weg.
        if (tick - dugAt <= TWICE && hypot(x - lastX, y - lastY) < .6f * port.cube(view)) return -1
        val h = port.hit(world, view, x, y)
        if (h == MISS || wild(h.cell)) {
            // Ein Tipp auf einen leuchtenden Platz gräbt nicht die Wiese darunter weg. Nur was eben erst weggegraben wurde, kommt so nicht zurück.
            val p = if (plan == null) -1 else snap(x, y, .8f).let { if (it >= 0 && world[it] == Block.AIR) it else -1 }
            if (p >= 0 && (p == dugCell || hypot(port.screenX(view, p) - x, port.screenY(view, p) - y) < .35f * port.cube(view))) return if (p == dugCell) -1 else p
            // Der Funkelstein ist klein und begehrt: Wer ihn trifft, meint ihn.
            if (h == MISS || world[h.cell] != Block.SPARK) { val own = grip(x, y); if (own >= 0) return own }
            if (p >= 0) return p
        }
        return if (h == MISS || world[h.cell] == Block.SEA) -1 else h.cell
    }
    /** Knapp neben etwas Selbstgebautem meint die Schaufel das Gebaute und nicht die Insel daneben. */
    private fun grip(x: Float, y: Float): Int {
        val u = port.cube(view); for (k in 1..3) { val r = GRIP * u * k / 3; for (i in 0 until 12) { val h = port.hit(world, view, x + r * cos(i * .5236f), y + r * sin(i * .5236f)); if (h != MISS && world.digs(h.cell) && !wild(h.cell)) return h.cell } }
        return -1
    }
    /** Im Plan rastet der Finger auf dem nächsten fehlenden Platz ein. */
    private fun snap(x: Float, y: Float, reach: Float = 1.2f): Int { var best = -1; var least = reach * port.cube(view); for (i in 0 until plot.wants) { val e = plot.want[i]; if (e and Scene.DONE != 0) continue; val c = e and 4095; val d = hypot(port.screenX(view, c) - x, port.screenY(view, c) - y); if (d < least) { least = d; best = c } }; return best }
    /** Mit der Schaufel einen Wolli angetippt: Er hüpft und quiekt. */
    private fun poke(x: Float, y: Float): Boolean { val g = port.sight(view); val k = port.scale; val r = .40f * port.cube(view)
        for (f in folk.all) { val px = (port.originX(view) + g.midX(f.x, f.y)) / k; val py = (port.originY(view) + g.midY(f.x, f.y, f.z + .42f)) / k; if (hypot(px - x, py - y) < r && !world.hidden(g, f.at)) { folk.hop(f.at); tone(Tone.SQUEAK); return true } }; return false }

    // --- Bauen und graben ---

    private fun apply(e: Edit, fly: Boolean = true, keep: Boolean = true) {
        val w = world.with(e); val id = isle.id
        s = s.copy(isles = s.isles.map { if (it.id == id) it.copy(world = w) else it }, undo = if (keep) s.undo + (id to (s.undo[id].orEmpty() + e).takeLast(UNDO)) else s.undo)
        // Ist gerade kein Bild zu sehen, malt die Bühne danach lieber alles neu.
        changes.addLast(Change(w, e, fly)); if (changes.size > 60) changes.clear()
        // Wird ein Turm wieder kleiner, kommt das Bild mit herunter.
        if (e.new == Block.AIR) view = port.moved(view, 0f, 0f, peak + 1)
    }
    /** Hier fehlt im Plan noch etwas, und es steht auch nichts da. */
    private fun empty(cell: Int) = world[cell] == Block.AIR && wanted(cell) >= 0
    /** Hier ist die Insel noch, wie sie war. */
    private fun wild(cell: Int) = world[cell] == isle.land.fresh[cell]
    /** Mit der Schaufel auf einen leuchtenden Platz getippt: Zu graben gibt es dort nichts, das Kind will bauen. */
    private fun offer(cell: Int) {
        val e = wanted(cell); val b = Block.ALL[e shr 12 and 255]; if (e and Scene.OPEN == 0) { if (!knows(b)) return shop(b); if (plan?.help == Help.COLOR) { hold(b); refresh(false); return put(cell) } }
        tone(Tone.HMM); say(SHOVEL_WORDS)
    }
    private fun wanted(cell: Int): Int { for (i in 0 until plot.wants) if (plot.want[i] and 4095 == cell) return plot.want[i]; return -1 }

    private fun put(cell: Int) {
        var b = hand ?: return; val e = wanted(cell); val should = if (e >= 0) Block.ALL[e shr 12 and 255] else null; val open = e >= 0 && e and Scene.OPEN != 0; val p = plan
        if (should != null && !open) { if (!knows(should)) return shop(should); if (p == null || p.help == Help.COLOR) { b = should; if (hand != b) hold(b) } }
        val old = world[cell]; if (old == b || old != Block.AIR && should == null) return
        apply(Edit(cell, old, b, p == null)); lastCell = cell; tapSoon = false; if (p == null) pay(b, cell)
        tone(b.tone); tone(Tone.entries[Tone.N1.ordinal + cell.cz % 5]); folk.covered(cell, world)
        acted(cell, true); refresh()
        if (p != null && should != null && b != should) { tone(Tone.HMM); say(if (open) p.question!! else "Schau noch einmal auf das Bild. Hier gehört etwas anderes hin.") }
        else if (p != null) progress()
        save()
    }
    /** Wird der letzte gesetzt, sind sofort neue da. Es gibt also nie einen Augenblick, in dem Bauen am Vorrat scheitert. */
    private fun pay(b: Block, cell: Int) {
        val n = (s.stock[b] ?: 1) - 1; if (n > 0) { s = s.copy(stock = s.stock + (b to n)); return }
        s = s.copy(stock = s.stock + (b to LOAD)); beside(cell)?.let { folk.mumpel(MumpelAct.BRING, it) }; tone(Tone.WHISTLE); if (!brought) { brought = true; say("Mumpel bringt Nachschub.") }
    }
    /** Hier in der Nähe kann jemand stehen. */
    private fun beside(cell: Int): Int? { var best: Int? = null; var least = 99; for (y in cell.cy - 2..cell.cy + 2) for (x in cell.cx - 2..cell.cx + 2) { if (x !in 0..15 || y !in 0..15) continue; val z = world.top(x, y); if (z >= SIDE) continue; val c = at(x, y, z); val d = abs(x - cell.cx) + abs(y - cell.cy) + 2 * abs(z - cell.cz); if (d in 1 until least && c != cell && world.stands(c)) { least = d; best = c } }; return best }
    private fun high() { tone(Tone.HMM); say("Höher geht es nicht. Bis hier reicht der Himmel.") }

    /** @return ob wirklich etwas weggegraben wurde */
    private fun dig(cell: Int): Boolean {
        val b = world[cell]; if (b == Block.SEA) { tone(Tone.SPLASH); return false }
        if (b == Block.BED) { tone(Tone.HMM); say("Hier ist der Boden zu Ende."); return false }
        if (!world.digs(cell)) return false
        dugCell = cell; dugAt = tick; dugOwn = !wild(cell)
        apply(Edit(cell, b, Block.AIR)); lastCell = -1; tone(Tone.DIG); val new = !knows(b); s = s.copy(stock = s.stock + (b to if (new) LOAD else (s.stock[b]!! + 1).coerceAtMost(SHELF)))
        if (new && b == Block.SPARK) { tone(Tone.JOY); cheer(cell); say("Ein Funkelstein! Der gehört jetzt dir.") }
        acted(cell, false); refresh(); if (plan != null) progress(); save(); return true
    }
    private fun undo() {
        val e = s.undo[isle.id]?.lastOrNull() ?: return
        apply(e.back(), keep = false); s = s.copy(undo = s.undo + (isle.id to s.undo[isle.id]!!.dropLast(1)))
        if (e.new == Block.AIR) s.stock[e.old]?.let { n -> s = s.copy(stock = s.stock + (e.old to (n - 1).coerceAtLeast(1))) } else if (e.paid) s.stock[e.new]?.let { n -> s = s.copy(stock = s.stock + (e.new to (n + 1).coerceAtMost(SHELF))) }
        lastCell = -1; dugCell = -1; tone(Tone.POP); folk.covered(e.cell, world); walk = world.settle(walk.cell(view.rot), hand == null, view.rot); refresh(); if (plan != null) progress(); save()
    }

    /** Nimmt etwas in die Hand, ohne ein Wort. */
    private fun hold(b: Block?) { s = s.copy(hand = b); dugCell = -1; if (b != null) drawer = b.drawer }
    private fun take(b: Block?) {
        val was = hand; if (was != b) { val c = cursor; hold(b); refresh(false); walk = world.settle(c.coerceAtLeast(0), b == null, view.rot); if (b != null) tone(b.tone); say(b?.spoken ?: SHOVEL_WORDS); save() }
        if (b == null || was == b) tone(Tone.POP)
    }

    // --- Der Anfang ---

    private fun lead(l: Lead) { s = s.copy(lead = l); if (l == Lead.FREE || l == Lead.DONE) { mumpelAt = -1; if (folk.act == MumpelAct.POINT) folk.mumpel(MumpelAct.AWAY, 0) } }
    private fun acted(cell: Int, built: Boolean) {
        if (built) free++
        when (s.lead) {
            Lead.STAIR -> if (built && cell in STAIRS) { if (STAIRS.all { world[it] != Block.AIR }) { lead(Lead.SPARK); free = 0; folk.lead(at(7, 5, 5), at(8, 5, 4), at(9, 5, 3)); cheer(at(8, 5, 5)); tone(Tone.JOY); say("Juhu, der Wolli ist unten."); mumpelAt = tick + 200 } } else { lead(Lead.FREE); folk.lead() }
            Lead.SPARK -> if (world[treasure] != Block.SPARK) { lead(Lead.FREE); free = 0; say("Jetzt bist du dran. Bau, was du magst.", true) } else if (free >= 4 || !built) lead(Lead.FREE)
            else -> Unit
        }
    }
    private fun mumpelComes() {
        folk.mumpel(MumpelAct.POINT, at(3, 6, world.top(3, 6).coerceAtMost(SIDE - 1))); tone(Tone.WHISTLE); say("Das ist Mumpel. Er gräbt gerne. Nimm die Schaufel. Da glitzert etwas im Berg."); if (view.rot != 0) view = view.copy(rot = 0); refresh()
        // Mit der Fernbedienung ist der Weg ins Regal noch unbekannt: Darum liegt die Schaufel schon in der Hand und zeigt auf den Stein.
        if (keys) { hold(null); focus = Id(Btn.CELL); walk = Step(treasure.cx, treasure.cy, 3, 3, 4) }
        // Auf dem schmalen Bild steht er sonst halb daneben.
        follow(treasure); follow(folk.place)
    }
    private fun cheer(cell: Int) { joy = 200; joyAt = cell }
    val spark get() = s.lead == Lead.SPARK && mumpelAt < 0

    // --- Der Plan ---

    /** Rechnet neu, was leuchtet. Bei den leichten Plänen springt dabei das richtige Material von selbst in die Hand. */
    private fun refresh(lend: Boolean = true) {
        val p = plan; val site = isle.site; plot.wants = 0
        if (p != null && site != null) {
            layer = world.layer(p, site).coerceAtMost(p.steps.lastIndex); world.wants(p, site, layer, plot)
            val l = p.steps[layer]; val all = l.map { Block.ALL[it shr 12 and 255] }.toMutableSet(); if (l.any { it and Scene.OPEN != 0 }) { all += Block.RED; all += Block.WHITE }; palette = all.sortedBy { it.ordinal }
        } else if (s.lead == Lead.STAIR && page != Page.HELLO) { plot.help = Help.COLOR; for (c in STAIRS) plot.want[plot.wants++] = Scene.want(c, Block.RED, done = world[c] != Block.AIR) }
        ahead = -1; var there = false; var shut = false
        for (i in 0 until plot.wants) { val e = plot.want[i]; if (e and Scene.DONE != 0) continue; if (e and 4095 == mark) there = true; if (ahead < 0 || !shut && e and Scene.OPEN == 0) { ahead = e and 4095; shut = e and Scene.OPEN == 0 } }
        if (!there) mark = ahead
        if (lend && p != null && hand != null && p.help == Help.COLOR && shut) Block.ALL[wanted(ahead) shr 12 and 255].let { if (knows(it) && it != hand) hold(it) }
        fresh = true
    }
    private fun stranger() = if (plan == null) null else palette.firstOrNull { !knows(it) }

    private fun choose(p: Plan) {
        // Was auf dem alten Bauplatz schon steht, wartet dort.
        val old = isle.site?.takeIf(::begun); val back = isle.waiting.firstOrNull { it.plan == p.id }
        if (back != null) site(back, isle.waiting - back + listOfNotNull(old))
        if (isle.site?.plan == p.id) { say("Hier bauen wir weiter."); s = s.copy(busy = true); open(Page.WORLD); near(); return tone(Tone.PAGE) }
        val waiting = isle.waiting + listOfNotNull(old); val site = world.site(p, isle.land, view.rot, centre(), waiting)
        if (site == null) { open(Page.ISLES); full = true; tone(Tone.HMM); return say("Hier ist kein Platz mehr dafür. Magst du auf eine neue Insel gehen?") }
        site(site, waiting); s = s.copy(busy = true); if (view.rot != site.rot) view = view.copy(rot = site.rot)
        say(p.start); intro = tick + INTRO; storeySaid = false; tapSoon = s.done.isEmpty(); open(Page.WORLD); near(); tone(Tone.PAGE)
    }
    private fun site(q: Site?, waiting: List<Site> = isle.waiting) { val id = isle.id; s = s.copy(isles = s.isles.map { if (it.id == id) it.copy(site = q, waiting = waiting) else it }) }
    /** Hier hat das Kind schon etwas gesetzt oder ausgerechnet. */
    private fun begun(q: Site): Boolean { val p = plan(q.plan) ?: return false; return q.asked != 0 || p.cells.any { val c = q.world(p, it and 4095); world[c].ordinal == it shr 12 and 255 && !wild(c) } }
    /** Holt den Bauplatz in die Mitte und legt etwas in die Hand: Wer einen Plan aufschlägt, will bauen und nicht graben. */
    private fun near() { val p = plan ?: return; if (hand == null) palette.firstOrNull(::knows)?.let { hold(it); refresh() }; val q = isle.site!!; glide = null; view = port.around(view, q.world(p, at(p.wide / 2, p.deep / 2, (p.high / 2).coerceAtMost(2)))); above(); atPlace() }
    /** Auf niedrigen Handys rückt ein tiefer Bauplatz hinauf, bis auch seine vorderste Reihe über dem Regal steht. */
    private fun above() { var low = 0f; for (i in 0 until plot.wants) low = maxOf(low, port.screenY(view, plot.want[i] and 4095) + .775f * port.cube(view)); val over = low - layout.free.bottom * port.density; if (over > 0) view = port.moved(view, 0f, -over, peak) }

    /** Kennt das Kind noch nichts davon und hält die Schaufel, steht der Rahmen trotzdem dort, wo es losgeht. */
    private fun atPlace() { if (hand == null && ahead >= 0) walk = world.settle(ahead, true, view.rot) }

    /** Eine Schicht beginnt. */
    private fun storey() {
        val p = plan ?: return; storeyOf = layer; asked = false; reveal = false; idle = 0; dueAt = -1
        // Beim freien Bauen kann ein Plan auch nebenbei fertig geworden sein.
        if (world.layer(p, isle.site!!) == p.steps.size) return finish(p)
        if (hand != null && hand !in palette) palette.firstOrNull(::knows)?.let(::hold)
        gift()
        if (stranger() != null) { if (tick > 0) say(UNKNOWN_WORDS, true); if (keys) focus = Id(Btn.MAT, palette.indexOf(stranger())) }
        if (p.steps[layer].any { it and Scene.OPEN != 0 }) question()
        refresh(); due()
        atPlace()
    }
    /** Für die Burg braucht es einen Funkelstein. Wer noch keinen gefunden hat, bekommt einen geschenkt. */
    private fun gift() { if (stranger() == Block.SPARK) { s = s.copy(stock = s.stock + (Block.SPARK to LOAD)); tone(Tone.WHISTLE); if (ahead >= 0) beside(ahead)?.let { folk.mumpel(MumpelAct.BRING, it) }; say("Ein Funkelstein! Der gehört jetzt dir.", true) } }
    private fun ask() = plan?.asks?.firstOrNull { it.layer == layer && isle.site!!.asked shr layer and 1 == 0 }
    /** Fehlt nur noch, was das Kind selbst herausfinden soll, kommt die Frage dazu, einmal je Schicht. */
    private fun question() { val q = plan?.question ?: return; if (asked || sheet != null) return; var n = 0; for (i in 0 until plot.wants) { val e = plot.want[i]; if (e and Scene.DONE == 0) { if (e and Scene.OPEN == 0) return; n++ } }; if (n > 0) { asked = true; say(q, true) } }

    /** Nach jeder Handlung im Plan: Ist die Schicht fertig, kommt die nächste. */
    private fun progress() {
        val p = plan ?: return; if (sheet != null) return; val l = world.layer(p, isle.site!!)
        if (l == p.steps.size) return finish(p)
        if (l == storeyOf) { due(); return question() }
        val up = l > storeyOf
        if (up) { tone(Tone.PAGE); storeySaid = if (stranger() == null) { if (l == p.steps.lastIndex) say("Jetzt kommt das oberste Stockwerk.") else if (!storeySaid) say("Jetzt kommt das nächste Stockwerk."); true } else storeySaid }
        storey(); if (up && plan != null) follow(ahead)
    }
    private fun finish(p: Plan) {
        val q = isle.site!!; val best = p.cells.map { q.world(p, it and 4095) + 256 }.filter { world.stands(it) }.maxByOrNull { it.cz } ?: beside(q.world(p, 0)) ?: centre()
        site(null); s = s.copy(done = s.done + p.id, busy = false); storeyOf = -1; storeySaid = false; intro = -1; dueAt = -1; tapSoon = false
        folk.movesIn(best); cheer(q.world(p, at(p.wide / 2, p.deep / 2, (p.high / 2).coerceAtMost(15)))); tone(Tone.JOY); say(p.done + " Ein Wolli zieht ein."); glow()
        refresh(); drawer = hand?.drawer ?: drawer; walk = world.settle(best, hand == null, view.rot); if (focus.key != Btn.CELL) focus = Id(Btn.CELL); save()
    }

    // --- Das Rechenblatt ---

    /** Gefragt wird mitten im Bauen, genau dann, wenn das Kind selbst so viele gesetzt hat: Darum stimmt „Vier hast du schon“ wirklich. */
    private fun due() { val a = ask() ?: return; dueAt = if (right(a) == a.have) tick + 12 else -1 }
    /** So viele Plätze hat das Kind schon richtig besetzt. */
    private fun right(a: Ask): Int { var n = a.need; for (i in 0 until plot.wants) { val e = plot.want[i]; if (e and Scene.DONE == 0 && e shr 12 and 255 == a.block.ordinal) n-- }; return n }
    /** Das Blatt rechnet nur. Gesetzt wird jeder Würfel vom Kind, und was es an einen Platz gestellt hat, bleibt dort. Wer schneller war, wird nicht mehr gefragt. */
    private fun openSheet() {
        val a = ask() ?: return; if (right(a) != a.have || !knows(a.block)) return; isle.site!!.let { site(it.copy(asked = it.asked or (1 shl layer))) }
        cancel(); sheet = Sheet(a); opened = tick; focus = entry(); counting = -9999; sheetEnd = -1; tone(Tone.PAGE); say(a.wants(), true); save()
    }
    private fun bundle(i: Int) {
        val q = sheet ?: return; if (q.full) return; val n = q.offer.getOrNull(i) ?: return; val take = minOf(n, q.left); val a = q.ask; val rest = n - take
        if (rest > 0) s = s.copy(stock = s.stock + (a.block to ((s.stock[a.block] ?: 0) + rest).coerceAtMost(SHELF)))
        for (k in 0 until take) tunes.addLast(tick + k * 9 to Tone.entries[Tone.N1.ordinal + (q.got + k) % 5]); sheet = q.copy(got = q.got + take); opened = tick; counting = -9999
        if (n < q.left) { say("Da fehlt noch etwas."); focus = Id(Btn.BUNDLE) } else { say(if (rest > 0) "Das reicht. Der Rest kommt ins Regal." else a.sum()); sheetEnd = tick + 150; focus = Id(Btn.MUMPEL) }
        save()
    }
    private fun closeSheet() { sheet = null; sheetEnd = -1; tunes.clear(); opened = tick; focus = Id(Btn.CELL); if (page == Page.WORLD) { refresh(); progress() } }

    // --- Die Werkstatt ---

    /** Wie man [b] macht. Fehlt auch die Zutat noch, geht es zuerst um die. */
    private fun recipe(b: Block): Recipe? {
        for (a in Block.ALL) if (a.mine) { val at = if (Mix.saw(a) == b) Btn.SAW else if (Mix.oven(a) == b) Btn.OVEN else continue; return if (knows(a)) Recipe(at, listOf(a)) else recipe(a) }
        return drops(b).takeIf { it.isNotEmpty() }?.let { Recipe(Btn.DROP, it) }
    }
    /** Die Zutat, aus der eine unbekannte Kachel wird; sie steht klein auf ihr. */
    fun source(b: Block): Block? = Block.ALL.firstOrNull { it.mine && (Mix.saw(it) == b || Mix.oven(it) == b) }
    /** Aus welchen beiden Tropfen eine Mischfarbe wird. */
    fun drops(b: Block): List<Block> { for (a in DROPS) for (c in DROPS) if (Mix.pot(a, c) == b) return listOf(a, c); return emptyList() }
    private fun shop(b: Block?) { open(Page.SHOP); errand = b; prepare(); tone(Tone.PAGE); say(if (b == null) "Das ist die Werkstatt. Such etwas aus und probier es aus." else UNKNOWN_WORDS) }
    /** Die Zutat hebt sich schon, das Kind muss nur noch die Station finden. */
    private fun prepare() { val r = errand?.let(::recipe) ?: return; picked = r.from[0]; focus = if (r.at == Btn.DROP) Id(Btn.DROP, DROPS.indexOf(r.from[1])) else Id(r.at) }
    private fun workshop(id: Id) {
        if (work != null || homeAt >= 0) return; val p = picked
        when (id.key) {
            Btn.STUFF -> stuff.getOrNull(id.n)?.let { picked = it; tone(it.tone); say(it.spoken) }
            Btn.SAW -> if (p == null || p in DROPS) { picked = null; say("Mumpel hat eine Säge.") } else make(Btn.SAW, listOf(p), Mix.saw(p), "Das lässt sich nicht sägen. Probier etwas anderes.")
            Btn.OVEN -> if (p == null || p in DROPS) { picked = null; say("Das ist Glimma. Sie passt auf den heissen Ofen auf.") } else make(Btn.OVEN, listOf(p), Mix.oven(p), "Das wird nur warm. Probier etwas anderes.")
            Btn.DROP -> { val d = DROPS[id.n]; tone(Tone.DROP); if (p == null || p !in DROPS) { picked = d; say("Und noch ein Tropfen.") } else make(Btn.DROP, listOf(p, d), Mix.pot(p, d), "Die Farbe bleibt gleich. Nimm zwei verschiedene.") }
            else -> say("Hier mischst du Farben. Nimm zwei Tropfen.")
        }
    }
    /** Der Vorrat ist sofort da, auch wenn jemand vor dem Ende weggeht. Zu sehen ist es erst, wenn es fertig ist. */
    private fun make(at: Btn, from: List<Block>, to: Block?, no: String) {
        if (to == null) { picked = null; tone(Tone.HMM); return say(no) }
        val new = !knows(to); work = Work(at, from, to, tick, new); s = s.copy(stock = s.stock + (to to ((s.stock[to] ?: 0) + LOAD).coerceAtMost(SHELF))); hold(to); tone(when (at) { Btn.SAW -> Tone.SAW; Btn.OVEN -> Tone.OVEN; else -> Tone.DROP }); say(to.born); save()
    }
    private fun made(w: Work) {
        work = null; picked = null; tone(if (w.first) Tone.JOY else Tone.POP); val e = errand ?: return settle()
        if (!knows(e)) prepare() else homeAt = tick + 50
    }

    // --- Inseln ---

    private fun visit(i: Isle) { land(i); open(Page.WORLD); tone(Tone.PAGE) }
    /** Diese Insel ist jetzt die offene. */
    private fun land(i: Isle) { val same = i.id == s.open; if (same) return; s = s.copy(open = i.id, busy = false); view = View(view.rot, Zoom.NEAR); glide = null; changes.clear(); lastCell = -1; if (s.lead != Lead.DONE) lead(Lead.FREE); folk = Folk(i.land, 2 + s.done.size, i.id * 7, calm); folk.step(world, s.night) }
    private fun fetch() { val i = s.away.lastOrNull() ?: return; if (!canFetch) return; s = s.copy(isles = s.isles + i, away = s.away.dropLast(1)); focus = Id(Btn.ISLE, s.isles.lastIndex); tone(Tone.PAGE); say("Die Insel ist wieder da."); save() }

    /** Worauf das Spiel leise hinweist. */
    val hint: Id? get() = when {
        menu || large || sheet != null -> null
        page == Page.WORLD -> stranger()?.let { Id(Btn.MAT, mats.indexOf(it)) } ?: if (spark && hand != null) Id(Btn.SHOVEL) else if (glowPlans && plan == null) Id(Btn.PLANS) else null
        page == Page.SHOP -> errand?.takeIf { work == null && homeAt < 0 }?.let(::recipe)?.let { r -> if (r.at == Btn.DROP) Id(Btn.DROP, DROPS.indexOf(r.from[if (picked == r.from[0]) 1 else 0])) else if (picked == r.from[0]) Id(r.at) else Id(Btn.STUFF, stuff.indexOf(r.from[0])) }
        // Alle Plätze sind besetzt: Erst wenn eine Insel in die Kiste geht, gibt es eine neue.
        page == Page.ISLES -> Id(Btn.AWAY).takeIf { full && !lands && s.isles.size == SPACE && canPutAway }
        else -> null
    }

    // --- Für die Bühne ---

    /** Was ausser der Welt zu sehen ist. Wird vor jedem Bild gerufen und legt nichts an. */
    fun scene(part: Float): Scene {
        val e = scene; e.t = tick + part; e.dark = dark; e.sleep = page != Page.WORLD; e.ghost = -1; e.lift = -1; e.cursor = -1; e.hand = hand ?: Block.AIR
        if (fresh) { fresh = false; val p = plan
            if (p != null) { world.wants(p, isle.site!!, layer, e, all = intro >= 0); if (e.help == Help.FRAME && reveal) { e.help = Help.OUTLINE; e.showOdd() } }
            else { e.wants = plot.wants; e.help = plot.help; for (i in 0 until plot.wants) e.want[i] = plot.want[i]; if (spark && world[treasure] == Block.SPARK) { e.want[0] = Scene.want(treasure, Block.SPARK); e.wants = 1; e.help = Help.OUTLINE } } }
        e.next = if (intro >= 0) -1 else if (plot.wants > 0) ahead else if (spark) treasure else -1
        if (outside) {
            val c = if (down) aimed else if (keys && !atRadio && focus.key == Btn.CELL) cursor else -1
            // Mit der Schaufel auf einen leuchtenden Platz: Auch dann ist zu sehen, was geschähe.
            if (c >= 0) if (hand == null && !(down && world[c] == Block.AIR)) { if (world.digs(c)) e.lift = c; if (!down) e.cursor = c } else if (down || jumping || walk.z < SIDE) { e.ghost = c; wanted(c).let { w -> if (w >= 0 && w and Scene.OPEN == 0 && (plan == null || plan?.help == Help.COLOR)) e.hand = Block.ALL[w shr 12 and 255] } } else { e.cursor = c; e.hand = Block.AIR }
        }
        return e
    }
    /** Hier zeigt am Anfang die Hand hin. */
    val pointing: Int get() = if (outside && !down && s.lead == Lead.STAIR) ahead else if (outside && !down && spark && hand == null && world[treasure] == Block.SPARK) treasure else -1

    // --- Ton ---

    private fun tone(t: Tone) { if (sound) ears.play(t) }
    private fun say(text: String, after: Boolean = false) { if (sound) ears.say(text, after) }
    override fun loop() = Unit

    private companion object { const val HIGH = -2; /** So viele Würfelbreiten zieht der Finger auf dem Land, bis das Bild mitkommt. */ const val PULL = 1.75f; /** So viele Schritte lang gilt ein zweiter Tipp oder Druck als derselbe. */ const val TWICE = 21; /** So viele Würfelbreiten darf die Schaufel danebentreffen. */ const val GRIP = .2f; val NEARLY = View() }
}
