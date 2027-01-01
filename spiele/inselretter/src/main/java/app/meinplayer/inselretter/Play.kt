package app.meinplayer.inselretter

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
import app.meinplayer.spiel.next

/** HOME ist die Heimatinsel, CHART die Seekarte mit den Einsätzen, MAP die Insel, auf der geplant und gefahren wird, ISLES das Regal der eigenen Inseln, CARD eine davon, BUILD der Inselbau. */
enum class Page { HELLO, HOME, CHART, MAP, ISLES, CARD, BUILD, NIGHT }
/** Was auf der Insel gerade dran ist: Helfer wählen, planen, zuschauen, sich freuen. */
enum class Mode { CREW, PLAN, DRIVE, JOY }
enum class Btn { START, MOON, HOME, SOUND, UNDO, SEA, SHELF, PREV, NEXT, MISSION, HELPER, COLOR, CHECK, CREW, ARROW, TAKE, TIMES, ERASE, HINT, GO, STOP, FACE, SLOT, ONWARD, AGAIN, NEW, ISLE, MORE, PLAY, EDIT, AWAY, CELL, BRUSH, DICE, MEND, GO_ON, FINISH, WAKE, CLOSE }
/** Ein Knopf; [n] zählt die gleichen durch. */
data class Id(val key: Btn, val n: Int = 0)
/** Jeder Pfeil hat seinen eigenen Ton: So wird aus einem Weg eine kleine Melodie, beim Legen und beim Fahren dieselbe. */
enum class Tone { UP, DOWN, LEFT, RIGHT, POP, PAGE, LOAD, DIG, SPLASH, LIGHT, CRANK, BELL, JOY, HMM, BOING }

interface Ears { fun play(tone: Tone); fun loop(which: Int); fun say(text: String); fun quiet() }

const val SOON_WORDS = "Bald ist Feierabend auf den Inseln. Magst du noch etwas fertig machen?"
const val NIGHT_WORDS = "Jetzt fahren alle nach Hause und gehen schlafen. Deine Inseln sind gut aufgehoben. Gute Nacht."
const val ASLEEP_WORDS = "Auf den Inseln schlafen schon alle. Morgen geht es weiter. Gute Nacht."
/** So lange dauert es, bis es dunkel ist. */
const val FADE = 60 * 40
const val UNDO = 40
/** So viele Inseln stehen auf einer Seite im Regal. */
const val PER_PAGE = 6
const val CAR_PAINTS = 7
/** So lange freuen sich alle, bevor es ruhiger wird. */
const val JOY_TICKS = 300
/** Nach so langem Überlegen leuchtet leise der Hinweis. */
const val PONDER = 60 * 40
/** So lange nach dem Loslassen gehört ein zweiter Tipp auf dasselbe Feld noch zum ersten: Kinder tippen gern doppelt. */
const val TWICE = 45
/** So lange hört eine eben gewählte Kachel auf dem Band nicht noch einmal, und nach ihrem Wegnehmen auch der Radierer nicht. */
const val TWICE_BELT = 50
private const val NEVER = -9999

/** Das ganze Spiel ohne Bild und Ton. */
class Play(private val shelf: Shelf, private val ears: Ears, val calm: Boolean, resume: String? = null, tv: Boolean = false, allowance: Allowance? = null, over: Boolean = false, val guest: String? = null) : Playing {
    private val start = shelf.load() ?: State()
    var world by mutableStateOf(start.world); private set
    var page by mutableStateOf(Page.HELLO); private set
    /** Die ruhige Frage „Weiter oder fertig?“ liegt über der Seite. */
    var menu by mutableStateOf(false); private set
    var focus by mutableStateOf(Id(Btn.START)); private set
    /** Der Leuchtrahmen erscheint nur, wenn mit Tasten gespielt wird. */
    var keys by mutableStateOf(tv); private set
    var sound by mutableStateOf(shelf.flag("ton", true)); private set
    override var closed by mutableStateOf(false); private set
    var chart by mutableIntStateOf(start.desk.chart); private set
    var sheet by mutableIntStateOf(0); private set
    /** Wo auf diesem Bildschirm alles steht. Die Seite trägt hier ihre wirkliche Grösse ein. */
    var layout = Layout(960f, 600f, tv)

    private val evening = Evening(allowance, over, FADE)
    val over get() = evening.over
    val words get() = evening.words
    override val ending get() = evening.ending
    override val place get() = page.name
    override val greeting get() = page == Page.HELLO
    /** Beim Planen ist kein Platz frei, beim Malen auf vielen Handys auch nicht; dort ist es ein Tipp auf das Haus. */
    override val quiet get() = menu || when (page) { Page.MAP, Page.NIGHT -> false; Page.BUILD -> free; else -> true }
    /** Beim Malen ist unten links Platz, siehe [Layout.free]. */
    var free by mutableStateOf(false)
    override var slim by mutableStateOf(false)
    /** Unter der Insel liegt links gleich das Radio und nicht erst der Knopf ganz rechts. */
    override fun edge(k: Key) = !menu && page == Page.BUILD && k == Key.DOWN && focus.key == Btn.CELL && focus.n.row == ROWS - 1 && focus.n.col < COLS / 2 || spots().next(focus, k) == focus

    // --- Die Insel, auf der gerade geplant wird ---
    var trip by mutableStateOf(start.trip); private set
    var mode by mutableStateOf(Mode.PLAN); private set
    /** Die Kachel auf dem Band, die als Nächstes ausgetauscht wird, oder -1. */
    var picked by mutableIntStateOf(-1); private set
    /** So steht es auf der Insel gerade, solange niemand fährt. */
    var scene by mutableStateOf<Scene?>(null); private set
    var tour by mutableStateOf<Tour?>(null); private set
    /** Das laufende Stück der Fahrt und wie lange es schon dauert. */
    var beat by mutableIntStateOf(0); private set
    var beatTick = 0; private set
    /** Was den Helfer eben aufgehalten hat. Er überlegt, bis das Kind weiterplant. */
    var stopped by mutableStateOf<Tour?>(null); private set
    /** Was sich der Hinweis gerade wünscht. */
    private var tip by mutableStateOf<Id?>(null)
    /** Wen der Hinweis vorschlägt. Bei der Wahl leuchtet er, denn den Namen hört nicht jeder. */
    private var wanted by mutableStateOf<Helper?>(null)
    /** Was schon gefahren ist: Solange der Plan damit anfängt, geht es von dort weiter und nicht wieder von vorne. */
    private var ridden: List<List<Tile>>? = null
    private var stumbles = 0
    /** Wer zuletzt gefahren ist, wartet schon am Hafen. */
    private var last = start.trip?.crew?.firstOrNull() ?: Helper.OTTER
    /** Wer lange überlegt oder schon zweimal angehalten hat, dem zeigt sich der Hinweis. Drängen tut er nie. */
    private var waited by mutableStateOf(false)
    private var patience = 0
    /** Wann und wo zuletzt eine Kachel gewählt oder abgewählt und wann zuletzt eine gewählte weggenommen wurde. */
    private var pickedAt = NEVER
    private var pickedSlot = -1
    private var rubbedAt = NEVER

    // --- Der Inselbau ---
    /** Die eigene Insel, die gerade offen ist. Ins Regal kommt sie erst, wenn etwas an ihr gemacht wurde. */
    var own by mutableStateOf(world.own(start.desk.own) ?: Own(fresh(), FRESH)); private set
    var brush by mutableStateOf(Paint.LAND); private set
    var beast by mutableStateOf(Beast.LAMB); private set
    /** Der Vorschlag, wo eine Brücke fehlt. */
    var mend by mutableStateOf<Mend?>(null); private set
    private var painting = false
    /** Der laufende Strich hat schon etwas verändert. */
    private var touchedUp = false
    private var turns = 0
    /** Wo, womit und bis wann der Finger zuletzt gemalt hat. */
    private var lastCell = -1
    private var lastBrush = Paint.LAND
    private var lifted = NEVER
    /** Die Wiese hat in diesem Strich etwas weggenommen oder gehört noch zu so einem, und wann das zuletzt so war. Wer immer weitertippt, räumt so nicht die Nachbarn ab. */
    private var swept = false
    private var sweptAt = NEVER

    private var past = ArrayDeque<Any>()
    private var steps by mutableStateOf(false)
    private var justAway by mutableStateOf(false)
    val undoable get() = if (page == Page.ISLES) world.away.isNotEmpty() else steps

    // --- Was sich bewegt ---
    var tick = 0; private set
    /** 0 hell, 1 Nacht. */
    var dark = 0f; private set
    var joy = 0; private set
    private var nightFrom = 0
    private var opened = -9999
    private var lastOk = -9999
    private var rideEnd = -9999
    /** Am allerletzten Abend darf eine Fahrt noch zu Ende gehen, aber keine neue mehr beginnen. */
    private var lastRide = false
    /** Ein neuer Raum ist erst nach einem Augenblick berührbar: Wer schnell zweimal tippt, meint nicht den Knopf, der gerade erst unter dem Finger erschienen ist. */
    val settled get() = tick - opened >= 15
    /** Weiter geht es erst, wenn die Freude zu sehen war. */
    fun ready(id: Id) = tick - opened >= if (id.key == Btn.ONWARD || id.key == Btn.AGAIN) 45 else 15

    init {
        when {
            over -> { page = Page.NIGHT; dark = 1f; evening.asleep(ASLEEP_WORDS) }
            resume != null -> open(Page.entries.firstOrNull { it.name == resume } ?: Page.HOME)
        }
        if (page == Page.HELLO && trip != null) lookAt()
        focus = entry()
    }

    private fun fresh() = ((world.own + world.away).maxOfOrNull { it.id } ?: 0) + 1

    override fun greet() = when {
        over -> say(words ?: ASLEEP_WORDS)
        page == Page.HELLO -> say(if (world.done.isEmpty()) "Hallo. Schön, dass du da bist. Das Inselboot wartet." else if (guest != null) "Willkommen zurück auf den Inseln. $guest ist zu Besuch." else "Willkommen zurück auf den Inseln.")
        else -> Unit
    }

    fun step() {
        tick++; patience++
        val want = if (page == Page.NIGHT || ending) 1f else 0f
        // Es wird immer nur langsam dunkel oder hell, nie auf einen Schlag.
        dark = if (page == Page.NIGHT) (dark + 1f / 300).coerceAtMost(1f) else if (want > dark) (dark + .8f / FADE).coerceAtMost(.8f) else (dark - 1f / 240).coerceAtLeast(0f)
        if (joy > 0 && !menu) joy--
        ponder()
        if (page == Page.MAP && mode == Mode.DRIVE && !menu) ride()
        when (evening.step(page != Page.HELLO && page != Page.NIGHT, page != Page.HELLO && page != Page.NIGHT && mode != Mode.DRIVE && !menu, painting, mode == Mode.DRIVE, SOON_WORDS)) {
            Turn.NONE, Turn.DUSK -> Unit
            Turn.SOON -> say(SOON_WORDS)
            // Eine Fahrt geht immer zu Ende, und danach darf sich das Kind noch einen Augenblick mitfreuen.
            Turn.NIGHT -> if (!(page == Page.MAP && mode == Mode.DRIVE && !menu) && tick - rideEnd > 60 * 6) night()
        }
    }

    // --- Von Ort zu Ort ---

    /** Alles liegt schon auf dem Gerät, bevor jemand weitergeht. */
    private fun save() = shelf.save(State(world, Desk(page.takeIf { it != Page.HELLO && it != Page.NIGHT } ?: Page.HOME, chart, own.id), trip))

    private fun open(to: Page) {
        val from = page; page = if (to == Page.MAP && isle?.friends.isNullOrEmpty() || to == Page.CARD && world.own(own.id) == null) Page.HOME else to
        menu = false; painting = false; opened = tick; justAway = false; mend = null; past.clear(); steps = false; tip = null; wanted = null; patience = 0
        // Wer eine Insel angeschaut hat, findet sie im Regal wieder vor sich.
        val shown = if (page == Page.ISLES && from == Page.CARD) gallery.indexOfFirst { it.id == own.id } else -1; sheet = (shown + 1) / PER_PAGE
        if (page == Page.MAP) { mode = if (trip!!.chosen) Mode.PLAN else Mode.CREW; lookAt() }
        focus = if (shown >= 0) Id(Btn.ISLE, shown) else entry(); if (page != Page.HELLO) save(); loop()
    }
    /** Alles steht wieder am Hafen, der Plan bleibt liegen. */
    private fun lookAt() { val t = trip!!; ridden = null; tour = null; stopped = null; picked = -1; stumbles = 0; scene = base(t) }

    /** Wo der Rahmen steht, wenn man an einen Ort kommt: auf dem, was man dort als Nächstes tut. */
    private fun entry(): Id = when {
        menu -> Id(Btn.GO_ON)
        else -> when (page) {
            Page.HELLO -> Id(Btn.START); Page.HOME -> Id(Btn.SEA); Page.CHART -> Id(Btn.MISSION, onChart.firstOrNull { it !in world.done } ?: onChart.first); Page.ISLES -> Id(Btn.NEW); Page.CARD -> Id(Btn.PLAY); Page.BUILD -> Id(Btn.CELL, cell(5, 2)); Page.NIGHT -> Id(Btn.CLOSE)
            Page.MAP -> when (mode) { Mode.CREW -> Id(Btn.HELPER, trip!!.crew[trip!!.active].ordinal); Mode.PLAN -> Id(Btn.ARROW, Go.RIGHT.ordinal); Mode.DRIVE -> Id(Btn.STOP); Mode.JOY -> Id(Btn.ONWARD) }
        }
    }

    /** Eigene Inseln, die neueste zuerst. */
    val gallery get() = world.own.asReversed()
    val sheets get() = (gallery.size + PER_PAGE) / PER_PAGE
    val onSheet get() = sheet * PER_PAGE until minOf(gallery.size + 1, sheet * PER_PAGE + PER_PAGE)
    val charts get() = MISSIONS.size / PER_CHART
    val onChart get() = chart * PER_CHART until chart * PER_CHART + PER_CHART
    /** Der erste Einsatz, bei dem noch niemand war. */
    val upNext get() = MISSIONS.indices.firstOrNull { it !in world.done }

    val mission get() = trip?.let { MISSIONS.getOrNull(it.from) }
    val isle: Isle? get() = trip?.let { MISSIONS.getOrNull(it.from)?.isle ?: world.own(-it.from)?.isle }
    val times get() = mission?.times != false
    val loads get() = isle?.grounds?.any { it.goods != null } == true
    /** Alles, was auf dem Band liegt; ab [Trip.plans] kommt blass der Rest der letzten Fahrt. */
    val band get() = trip?.let { it.plans[it.active] + it.rest }.orEmpty()

    // --- Wohin die Tasten führen ---

    /** Die Tasten führen genau dorthin, wo man es sieht: Gerechnet wird mit den echten Plätzen auf dem Bildschirm. */
    fun spots(): List<Spot<Id>> = buildList {
        for ((id, r) in layout.boxes(this@Play)) add(Spot(id, (r.x + r.w / 2) / 80, (r.y + r.h / 2) / 80))
        if (page == Page.BUILD && !menu) { val f = layout.field(page); for (c in 0 until CELLS) add(Spot(Id(Btn.CELL, c), (f.x + (c.col + .5f) * f.u) / 80, (f.y + (c.row + .5f) * f.u * DEEP) / 80)) }
    }

    override fun key(k: Key) {
        touched(); evening.heard()
        // Die erste Taste zeigt nur, wo der Rahmen steht, wenn bisher mit dem Finger gespielt wurde.
        if (!keys) { keys = true; settle(); if (k != Key.OK) return }
        settle()
        // Auch mit Tasten drückt niemand etwas, das eben erst erschienen ist, und die Freude übersieht keiner.
        if (k == Key.OK) {
            // Wer mit OK losfährt und einfach weiterdrückt, will nicht anhalten.
            val again = tick - lastOk < 60; lastOk = tick
            if (ready(focus) && !(again && focus.key == Btn.STOP)) press(focus)
        } else focus = spots().next(focus, k)
    }
    /** Verschwindet ein Knopf unter dem Rahmen, steht er sofort auf einem, den es gibt. */
    private fun settle() { val all = spots(); if (all.isNotEmpty() && all.none { it.id == focus }) focus = if (focus.key == Btn.SLOT && band.isNotEmpty()) Id(Btn.SLOT, band.lastIndex) else entry().takeIf { e -> all.any { it.id == e } } ?: all[0].id }
    private fun touched() { evening.touch(); patience = 0 }

    /** Mit dem Finger angetippt. */
    fun tap(id: Id) { keys = false; if (spots().any { it.id == id }) { focus = id; press(id) } }

    /** Worauf das Spiel leise hinweist: der nächste Schritt, ohne ein Wort und ohne Drängen. */
    val hint: Id? get() = when {
        menu -> null
        justAway && undoable -> Id(Btn.UNDO)
        page == Page.HOME -> Id(Btn.SEA).takeIf { world.done.isEmpty() }
        page == Page.CHART -> upNext?.takeIf { it in onChart }?.let { Id(Btn.MISSION, it) }
        page == Page.CARD -> Id(Btn.PLAY)
        page == Page.BUILD -> if (mend != null) Id(Btn.MEND) else if (own.isle.friends.isEmpty()) Id(Btn.BRUSH, Paint.BEAST.ordinal).takeIf { brush != Paint.BEAST && steps } else Id(Btn.PLAY)
        page == Page.MAP -> when (mode) {
            Mode.CREW -> wanted?.takeIf { it !in trip!!.crew }?.let { Id(Btn.HELPER, it.ordinal) } ?: Id(Btn.CHECK); Mode.JOY -> Id(Btn.ONWARD); Mode.DRIVE -> null
            Mode.PLAN -> tip ?: Id(Btn.HINT).takeIf { waited }
        }
        else -> null
    }
    private fun ponder() { val w = page == Page.MAP && mode == Mode.PLAN && (patience > PONDER || stumbles >= 2 && patience > 60 * 6); if (w != waited) waited = w }

    // --- Knöpfe ---

    fun press(id: Id) {
        touched(); waited = false
        // Wer dazwischen etwas anderes drückt, tippt nicht doppelt.
        if (id.key != Btn.ERASE) rubbedAt = NEVER
        if (id.key != Btn.SLOT) pickedAt = NEVER
        if (id.key != Btn.CELL) { lifted = NEVER; sweptAt = NEVER }
        when (id.key) {
            Btn.START -> begin()
            Btn.MOON -> openMenu()
            Btn.HOME -> { tone(Tone.POP); up() }
            Btn.SOUND -> { sound = !sound; shelf.flag("ton", true, sound); if (sound) { tone(Tone.POP); say("Der Ton ist an.") } else ears.quiet(); loop() }
            Btn.UNDO -> undo()
            Btn.GO_ON -> { menu = false; focus = entry(); tone(Tone.POP); loop() }
            Btn.FINISH -> night()
            Btn.WAKE -> { open(Page.HOME); say("Guten Morgen.") }
            // Wer mehrmals schnell drückt, soll die Gutenacht noch sehen.
            Btn.CLOSE -> if (tick - nightFrom > 90) { ears.loop(-1); closed = true }
            Btn.SEA -> { chart = (upNext ?: (chart * PER_CHART)) / PER_CHART; open(Page.CHART); tone(Tone.PAGE); say("Wem möchtest du helfen?") }
            Btn.SHELF -> if (world.own.isEmpty() && world.away.isEmpty()) newIsle() else { open(Page.ISLES); tone(Tone.PAGE); say("Das sind deine Inseln.") }
            Btn.PREV, Btn.NEXT -> { chart = (chart + if (id.key == Btn.NEXT) 1 else charts - 1) % charts; tone(Tone.PAGE); say(MISSIONS[chart * PER_CHART].isle.land.spoken); save() }
            Btn.MISSION -> visit(id.n)
            Btn.NEW -> newIsle()
            Btn.ISLE -> gallery.getOrNull(id.n)?.let { own = it; open(Page.CARD); tone(Tone.PAGE) }
            Btn.MORE -> { sheet = (sheet + 1) % sheets; tone(Tone.PAGE) }
            Btn.EDIT -> { open(Page.BUILD); tone(Tone.PAGE); say("Was möchtest du ändern?") }
            Btn.AWAY -> { world = world.without(own); open(Page.ISLES); justAway = true; tone(Tone.PAGE); say("Die Insel ist weggelegt. Der Pfeil bringt sie zurück."); save() }
            else -> if (page == Page.BUILD) build(id) else if (page == Page.CARD) playOwn() else if (page == Page.MAP) plan(id)
        }
    }

    private fun begin() {
        tone(Tone.BELL)
        // Beim allerersten Mal geht es ohne Umweg zum ersten Tier.
        if (world.done.isEmpty() && trip == null && world.own.isEmpty()) return visit(0)
        open(start.desk.page); if (page == Page.HOME) say("Was machen wir heute?") else if (page == Page.MAP) say(mission?.say ?: isle!!.story()) else if (page == Page.CHART) say("Wem möchtest du helfen?")
    }
    /** Genau eine Ebene hinauf. */
    private fun up() { val to = when (page) { Page.MAP -> if (trip!!.from >= 0) { chart = trip!!.from / PER_CHART; Page.CHART } else { own = world.own(-trip!!.from) ?: own; Page.CARD }; Page.CARD -> Page.ISLES; Page.BUILD -> if (world.own(own.id) != null) Page.CARD else if (world.own.isEmpty() && world.away.isEmpty()) Page.HOME else Page.ISLES; else -> Page.HOME }; if (mode == Mode.JOY) used(); open(to) }
    /** Der Plan hat ausgedient. Wer wiederkommt, fängt frisch an. */
    private fun used() { trip = null; mode = Mode.PLAN }

    /** Ein Einsatz. War dort zuletzt schon ein Plan angefangen, liegt er noch da. */
    private fun visit(n: Int) { if (n !in MISSIONS.indices) return open(Page.HOME); chart = n / PER_CHART; sail(n) }
    private fun sail(from: Int) {
        if (lastRide && evening.late) return night()
        if (trip?.from != from || isle == null || (trip?.crew?.size ?: 0) != isle!!.starts.size) { trip = null; val i = MISSIONS.getOrNull(from)?.isle ?: world.own(-from)?.isle ?: return; val two = i.starts.size > 1
            trip = Trip(from, if (two) MISSIONS[from].best else listOf(last), List(i.starts.size) { emptyList() }) }
        open(Page.MAP); tone(Tone.PAGE); say((mission?.say ?: isle!!.story()) + if (mode == Mode.CREW && from == 0) " Wer fährt hin?" else "")
    }

    /** Fehlt auf der Insel noch ein Tier oder ein Weg, geht es zuerst zum Bauen: Eine Fahrt ohne Ziel gibt es nicht. */
    private fun playOwn() { if (own.isle.friends.isNotEmpty() && own.isle.reach().isNotEmpty()) sail(-own.id) else { open(Page.BUILD); build(Id(Btn.PLAY)) } }

    // --- Planen ---

    /** Der Stand am Anfang des Bandes: am Hafen, oder dort, wo ein volles Band abgerollt wurde. */
    private fun base(t: Trip) = isle!!.drive(t.crew, t.past).last
    private fun whole(t: Trip) = t.plans.indices.map { t.past[it] + t.plans[it] }
    /** Ist [ridden] der Anfang vom neuen Plan? Gefahren wird der Reihe nach, darum darf nach der offenen Stelle noch nichts gefahren sein. */
    private fun goesOn(plans: List<List<Tile>>): Boolean { val r = ridden ?: return false; val k = r.indices.firstOrNull { r[it] != plans[it] } ?: return true; return plans[k].size >= r[k].size && plans[k].subList(0, r[k].size) == r[k] && r.drop(k + 1).all { it.isEmpty() } }

    /** Ist das Band von dem, der dran ist, ganz gefahren, darf es weiterrollen und wird wieder leer: Kein Weg ist zu lang. Was für den anderen schon liegt, stört nicht. */
    private fun rolls(t: Trip) = ridden?.get(t.active) == whole(t)[t.active]

    private fun change(next: Trip, keep: Boolean = true) {
        val t = trip!!; if (next == t) return
        if (keep) remember(t)
        trip = next; tip = null; stopped = null; picked = -1
        if (!goesOn(whole(next))) { ridden = null; scene = base(next) }
        guide(); save()
    }
    /** Beim allerersten Tier leuchtet immer gleich der nächste Schritt. */
    private fun guide() { if (trip?.from == 0 && world.done.isEmpty()) advise(false) }
    private fun remember(x: Any) { past.addLast(x); while (past.size > UNDO) past.removeFirst(); steps = true }
    private fun Trip.put(tiles: List<Tile>, rest: List<Tile> = emptyList()) = copy(plans = plans.toMutableList().also { it[active] = tiles }, rest = rest)
    private val room get() = slots(trip!!.crew.size)

    private fun plan(id: Id) { val t = trip!!; when (id.key) {
        Btn.HELPER -> { val h = Helper.entries[id.n]
            if (h !in t.crew) {
                // Ein neuer Helfer ist für den Pfeil zurück eine Handlung, auch wenn man mehrere anschaut.
                val before = past.lastOrNull() as? Trip; if (t.chosen && before?.copy(crew = t.crew, past = t.past, active = t.active) != t) remember(t)
                // Fahren zwei, macht der Platz, den es hier nicht braucht.
                val at = t.crew.indices.firstOrNull { t.crew.size > 1 && mission?.best?.contains(t.crew[it]) == false } ?: t.active
                change(t.copy(crew = t.crew.toMutableList().also { it[at] = h }, past = t.past.map { emptyList() }, active = at), keep = false); ridden = null; scene = base(trip!!) } else if (t.crew.size > 1) trip = t.copy(active = t.crew.indexOf(h)).also { save() }
            last = h; tone(Tone.BOING); say(h.spoken) }
        Btn.COLOR -> { val h = t.crew[t.active].ordinal; world = world.copy(paints = world.paints.toMutableList().also { it[h] = (it[h] + 1) % CAR_PAINTS }); tone(Tone.POP); save() }
        // Wer zuerst fährt, weiss der Einsatz: Die Reihenfolge ist kein Rätsel, das jemand lösen soll.
        Btn.CHECK -> { val best = mission?.best.orEmpty(); val sorted = if (t.crew.size > 1 && t.crew != best && t.crew.toSet() == best.toSet()) best else t.crew; if (sorted != t.crew) { ridden = null; stopped = null }; val t = t.copy(crew = sorted, chosen = true, active = 0); trip = t; wanted = null; if (ridden == null) scene = base(t); mode = Mode.PLAN; opened = tick; focus = entry(); tone(Tone.BELL); say(if (t.crew.size > 1) "Zuerst fährt ${t.crew[0].called}. Leg den Weg." else "Leg den Weg für ${t.crew[0].called}."); guide(); save() }
        Btn.CREW -> { mode = Mode.CREW; opened = tick; focus = entry(); tone(Tone.POP); say("Wer soll fahren?") }
        Btn.ARROW -> lay(Go.entries[id.n])
        Btn.TAKE -> lay(Go.TAKE)
        Btn.TIMES -> times()
        Btn.ERASE -> if (tick - rubbedAt < TWICE_BELT) Unit else if (t.rest.isNotEmpty()) { change(t.copy(rest = emptyList())); tone(Tone.POP) } else if (t.plans[t.active].isNotEmpty()) { val at = if (picked >= 0) picked.also { rubbedAt = tick } else t.plans[t.active].lastIndex; change(t.put(t.plans[t.active].filterIndexed { i, _ -> i != at })); tone(Tone.POP) } else tone(Tone.HMM)
        Btn.SLOT -> if (id.n in band.indices && !(pickedSlot == id.n && tick - pickedAt < TWICE_BELT)) { val was = picked; pickedAt = tick; pickedSlot = id.n
            if (t.rest.isNotEmpty()) change(t.put(band.take(room)))
            picked = if (was == id.n) -1 else id.n; tone(Tone.POP); if (picked >= 0) tip = null else guide(); if (picked >= 0 && keys) focus = Id(Btn.ARROW, trip!!.plans[t.active][id.n].go.let { if (it == Go.TAKE) Go.RIGHT else it }.ordinal) }
        Btn.FACE -> if (id.n in t.crew.indices) { val next = (if (t.rest.isNotEmpty()) t.put(band.take(room)) else t).copy(active = id.n); change(next, keep = false); tone(Tone.POP); say("Der Weg für ${t.crew[id.n].called}.") }
        Btn.HINT -> advise(true)
        Btn.GO -> go()
        Btn.STOP -> if (tick - opened > 40) {
            // Zurück geht es dorthin, wo diese Fahrt begann, und nicht bis zum Hafen.
            val r = ridden?.takeIf { goesOn(whole(t)) }; ridden = r; scene = if (r != null) isle!!.drive(t.crew, r).last else base(t); mode = Mode.PLAN; tour = null; focus = Id(Btn.GO); opened = tick; tone(Tone.POP); loop() }
        Btn.ONWARD -> if (evening.late) night() else if (t.from < 0) up() else if (t.from + 1 in MISSIONS.indices) { used(); visit(t.from + 1) } else { used(); chart = (upNext ?: 0) / PER_CHART; open(Page.CHART) }
        Btn.AGAIN -> { trip = t.copy(plans = t.plans.map { emptyList() }, past = t.past.map { emptyList() }, rest = emptyList(), active = 0, chosen = false); open(Page.MAP); tone(Tone.POP); say(mission?.say ?: isle!!.story()) }
        else -> Unit
    } }

    private fun lay(go: Go) {
        val t = trip!!; val plan = t.plans[t.active]; tone(go.tone)
        when {
            picked in plan.indices && plan[picked].go != go -> change(t.put(plan.mapIndexed { i, q -> if (i == picked) Tile(go, if (go == Go.TAKE == (q.go == Go.TAKE)) q.n else 1) else q }))
            plan.size < room -> change(t.put(plan + Tile(go)))
            rolls(t) -> change(t.copy(past = t.past.toMutableList().also { it[t.active] = it[t.active] + plan }).put(listOf(Tile(go))))
            else -> { tip = Id(if (times) Btn.TIMES else Btn.GO); say(if (times) "Das Band ist voll. Mit den drei Punkten gilt eine Kachel mehrmals." else "Das Band ist voll. Fahr los, von dort geht es weiter.") }
        }
    }
    private fun times() { val t = trip!!; val plan = t.plans[t.active]; val at = if (picked >= 0) picked else plan.lastIndex; if (at < 0) { tip = Id(Btn.ARROW, Go.RIGHT.ordinal); return say("Leg zuerst einen Pfeil.") }
        val n = plan[at].n % MOST_TIMES + 1; val was = picked; change(t.put(plan.mapIndexed { i, q -> if (i == at) q.copy(n = n) else q })); picked = was; if (was >= 0) tip = null; tone(plan[at].go.tone); say(COUNTS[n - 1]) }

    /** Der Weg, wie ihn die Pfeile zeigen: ab dem Anfang des Bandes. */
    val way: List<Int> get() = trip?.let { t -> isle?.trace(base(t).at[t.active], t.plans[t.active], t.crew[t.active]) }.orEmpty()

    /** Der Finger auf der Karte: Er zieht den Weg Feld um Feld weiter, zurück nimmt er ihn wieder weg. Ein Tipp auf ein Tier fragt, was es möchte. */
    fun trail(c: Int, first: Boolean) {
        if (page != Page.MAP || mode != Mode.PLAN || c !in 0 until CELLS) return
        touched(); keys = false; val t = trip!!; val isle = isle!!; val w = way; val at = w.last()
        val f = isle.friends.indexOfFirst { it.cell == c }
        if (first && f >= 0 && (scene?.need?.get(f) ?: 0) > 0) { tone(Tone.BOING); say(isle.friends[f].asks(scene!!.need[f])) }
        if (c == at) return
        if (!first && w.size > 1 && c == w[w.size - 2]) { val plan = t.plans[t.active]; val l = plan.last(); if (l.go != Go.TAKE) { tone(l.go.tone); change(t.put(if (l.n > 1) plan.dropLast(1) + l.copy(n = l.n - 1) else plan.dropLast(1))) }; return }
        val go = Go.entries.firstOrNull { it.dir != null && isle.trace(at, listOf(Tile(it)), t.crew[t.active]).last() == c } ?: return
        picked = -1; val plan = t.plans[t.active]; val l = plan.lastOrNull()
        if (times && l != null && l.go == go && l.n < MOST_TIMES && t.rest.isEmpty()) { tone(go.tone); change(t.put(plan.dropLast(1) + l.copy(n = l.n + 1))) } else lay(go)
    }

    /** Der Hinweis zeigt genau die nächste Kachel. Legen muss sie das Kind. */
    private fun advise(aloud: Boolean) {
        val t = trip!!; val isle = isle!!; if (aloud) tone(Tone.LIGHT)
        // Der Hinweis meint den ganzen Weg und nicht die eine Kachel, die gerade angetippt ist.
        picked = -1
        val s = isle.drive(t.crew, whole(t)); val now = s.last
        if (s.end == End.DONE) { tip = Id(Btn.GO); if (aloud) say("Dein Weg ist fertig. Fahr los."); return }
        // Hat der zweite schon einen Weg, der erste aber noch etwas zu tun, kommt zuerst der erste dran.
        val both = t.crew.size > 1 && t.plans[1].isNotEmpty(); val alone = if (both) isle.drive(t.crew, listOf(whole(t)[0], emptyList())) else s
        val early = if (both && alone.end != End.WALL) isle.solve(t.crew, times, alone.last)?.firstOrNull()?.takeIf { it.first == 0 } else null
        val next = early ?: if (s.end == End.WALL) null else isle.solve(t.crew, times, now, if (both) 1 else 0)?.firstOrNull()
        val wrong = (if (s.end == End.WALL) s.who else if (both) 1 else 0).let { w -> if (t.plans[w].isEmpty()) t.plans.indices.firstOrNull { t.plans[it].isNotEmpty() } ?: w else w }
        when {
            next != null && next.first != t.active -> { tip = Id(Btn.FACE, next.first); if (aloud) say("Jetzt ist ${t.crew[next.first].called} dran.") }
            next != null && t.plans[t.active].size >= room && !rolls(t) -> { tip = Id(Btn.GO); if (aloud) say("Fahr los, von dort geht es weiter.") }
            next != null -> { val l = t.plans[t.active].lastOrNull(); tip = if (times && l?.go == next.second.go && l.n < MOST_TIMES) Id(Btn.TIMES) else if (next.second.go == Go.TAKE) Id(Btn.TAKE) else Id(Btn.ARROW, next.second.go.ordinal); if (aloud) say("Vielleicht so?") }
            isle.solve(t.crew, times) != null && wrong != t.active -> { tip = Id(Btn.FACE, wrong); if (aloud) say("Schau den Weg für ${t.crew[wrong].called} an.") }
            isle.solve(t.crew, times) != null -> { tip = Id(Btn.ERASE); if (aloud) say("Nimm die letzte Kachel weg.") }
            else -> { val h = (mission?.best ?: isle.reach()).firstOrNull { it !in t.crew }; tip = Id(Btn.CREW); wanted = h; if (aloud) say(h?.let { "Vielleicht hilft ${it.called}. ${it.spoken.substringAfter(". ")}" } ?: "Vielleicht kann jemand anderes helfen.") }
        }
    }

    // --- Fahren ---

    private fun go() {
        val was = trip!!; if (was.rest.isNotEmpty()) { change(was.put(band.take(room))); ridden = null }
        val t = trip!!; val isle = isle!!
        if (t.plans.all { it.isEmpty() }) { tip = Id(Btn.ARROW, Go.RIGHT.ordinal); return say("Leg zuerst einen Pfeil.") }
        if (lastRide && evening.late) return night()
        val plans = whole(t); val all = isle.drive(t.crew, plans)
        // Was schon gefahren ist, wird nicht noch einmal gezeigt; gibt es nichts Neues, fährt er gerne nochmals von vorne.
        val old = ridden?.takeIf { goesOn(plans) }?.let { isle.drive(t.crew, it).beats.size }?.takeIf { it < all.beats.size } ?: isle.drive(t.crew, t.past).beats.size.takeIf { it < all.beats.size } ?: 0
        if (all.beats.isEmpty()) return
        tour = all; beat = old; beatTick = 0; scene = all.beats[old].before; stopped = null; tip = null; picked = -1; mode = Mode.DRIVE; opened = tick; focus = Id(Btn.STOP); ears.quiet(); loop(); sing(all.beats[old])
    }
    private fun sing(b: Beat) = when (b.act) {
        Act.MOVE -> { tone(b.dir!!.tone); if (isle!!.grounds[b.cell] == Ground.WATER && isle!!.grounds[b.before.at[b.who]] != Ground.WATER) tone(Tone.SPLASH) else Unit }
        Act.DIG -> tone(Tone.DIG); Act.LIGHT -> tone(Tone.LIGHT); Act.CALL -> tone(Tone.BELL); Act.SAIL -> tone(Tone.SPLASH); Act.CRANK -> tone(Tone.CRANK); Act.TAKE, Act.GIVE -> tone(Tone.LOAD); Act.LOOK, Act.WALL -> tone(Tone.HMM); Act.HELP, Act.HOME -> tone(Tone.JOY); Act.BOARD -> tone(Tone.BOING)
    }
    private fun ride() {
        val t = tour ?: return; val b = t.beats[beat]
        if (++beatTick < b.ticks) return
        scene = b.after; beatTick = 0
        if (beat < t.beats.lastIndex) { beat++; sing(t.beats[beat]) } else arrive(t)
    }
    private fun arrive(done: Tour) {
        val t = trip!!; val isle = isle!!; tour = null; opened = tick; rideEnd = tick; evening.touch(); patience = 0; if (evening.late) lastRide = true
        if (done.end == End.DONE) {
            mode = Mode.JOY; joy = JOY_TICKS; if (t.from >= 0) world = world.helped(t.from); say(isle.thanks(t.crew)); focus = entry()
            shelf.save(State(world, Desk(Page.CHART.takeIf { t.from >= 0 } ?: Page.ISLES, (t.from.coerceAtLeast(0)) / PER_CHART, own.id), null)); loop(); return
        }
        mode = Mode.PLAN; stumbles++; stopped = done
        if (done.end == End.WALL) {
            // Der gute Teil bleibt liegen, der Rest wartet blass, und weiter geht es genau hier.
            val rolled = t.past[done.who].size; val all = t.past[done.who] + t.plans[done.who]; val hit = all[done.slot]; val good = all.take(done.slot) + if (done.turn > 0) listOf(hit.copy(n = done.turn)) else emptyList()
            val rest = listOf(hit.copy(n = hit.n - done.turn)) + all.drop(done.slot + 1)
            remember(t); trip = t.copy(active = done.who).let { x -> x.put(good.drop(rolled), rest) }
            ridden = t.past.indices.map { if (it < done.who) t.past[it] + t.plans[it] else if (it == done.who) good else emptyList() }
            say(wall(done.wall, t.crew[done.who]))
        } else {
            ridden = whole(t)
            // Ist der erste Helfer fertig, ist gleich der zweite an der Reihe. Wird der erste noch gebraucht, bleibt er dran.
            if (t.active == 0 && t.crew.size > 1 && t.plans[1].isEmpty() && isle.solve(t.crew, times, done.last)?.firstOrNull()?.first == 1) { trip = t.copy(active = 1); say("Jetzt ist ${t.crew[1].called} dran.") } else say(isle.waits(done.last, done.who))
        }
        focus = Id(Btn.ARROW, Go.RIGHT.ordinal); guide(); loop(); save()
    }

    // --- Bauen ---

    private fun newIsle() { if (world.own.size >= SPACE) { open(Page.ISLES); return say("Alle Plätze sind besetzt. Magst du eine Insel ändern oder weglegen?") }
        own = Own(fresh(), FRESH); brush = Paint.LAND; open(Page.BUILD); tone(Tone.PAGE); say("Deine eigene Insel. Male Wiese und Wasser.") }
    private fun build(id: Id) { when (id.key) {
        Btn.BRUSH -> { val p = Paint.entries[id.n]; if (p == Paint.BEAST && brush == p) beast = Beast.entries[(beast.ordinal + 1) % Beast.entries.size]; brush = p; mend = null; tone(Tone.POP); say(if (p == Paint.BEAST) beast.word.who.replaceFirstChar(Char::uppercase) + "." else p.spoken); if (keys && focus.key != Btn.BRUSH) settle() }
        Btn.CELL -> { harbour(id.n); val full = own.isle.friends.size == MOST_FRIENDS && own.isle.friend(id.n) == null; painted(own.isle.paint(id.n, brush, beast), true); if (brush == Paint.BEAST) own.isle.friend(id.n)?.let { say(it.asks() + if (full) " Drei Tiere haben hier Platz, das erste ist heimgegangen." else "") } }
        Btn.DICE -> { turns++; painted(surprise(own.id * 31 + turns), true); tone(Tone.JOY); say("Überraschung!") }
        Btn.PLAY -> { val isle = own.isle
            if (isle.friends.isEmpty()) { brush = Paint.BEAST; if (keys) focus = Id(Btn.CELL, vacant); say("Wer braucht hier Hilfe? Setz ein Tier auf deine Insel.") }
            else if (isle.reach().isEmpty()) isle.mend()?.let { mend = it; focus = Id(Btn.MEND); tone(Tone.HMM); say(if (it.bridge) "Da kommt noch niemand hin. Soll hier eine Brücke stehen?" else "Da kommt noch niemand hin. Soll hier ein Weg sein?") }
            else { if (world.own(own.id) == null) painted(isle, false); if (trip?.from == -own.id) trip = null; sail(-own.id) } }
        Btn.MEND -> mend?.let { painted(it.isle, true); tone(Tone.JOY); say("So geht es."); focus = Id(Btn.PLAY) }
        else -> Unit
    } }
    /** Hier könnte ein Tier stehen: möglichst weit weg vom Hafen, damit es etwas zu fahren gibt. */
    val vacant get() = own.isle.let { i -> val s = i.starts[0]; (0 until CELLS).filter { i.grounds[it] == Ground.LAND }.maxByOrNull { kotlin.math.abs(it.col - s.col) + kotlin.math.abs(it.row - s.row) } ?: (0 until CELLS).first { it != s } }
    /** Wo das erste Tier hinkäme, solange noch keines da ist und sein Pinsel schon gewählt ist. */
    val calling get() = if (page == Page.BUILD && !menu && brush == Paint.BEAST && own.isle.friends.isEmpty()) vacant else -1
    private fun painted(next: Isle, keep: Boolean) {
        mend = null; if (next == own.isle && world.own(own.id) != null) return
        if (next != own.isle) { if (keep || painting && !touchedUp) remember(own); touchedUp = true; tone(if (brush == Paint.WATER) Tone.SPLASH else Tone.LOAD) }
        own = own.copy(isle = next); world = world.with(own); if (trip?.from == -own.id) trip = null; save()
    }

    /** Der Finger malt. Das erste Feld entscheidet, ob etwas hinkommt oder wegkommt, und ein ganzer Strich ist für den Pfeil zurück eine einzige Handlung. */
    fun stroke(c: Int, first: Boolean) {
        if (page != Page.BUILD || c !in 0 until CELLS) return
        touched(); keys = false; val isle = own.isle
        if (first) {
            // Der zweite Tipp eines Doppeltipps nähme gleich wieder weg, was der erste gebracht hat. Er setzt ihn nur fort. Auch die Wiese nähme sonst nach dem Wasser gleich noch das Tier, das darin schwamm. Nur beim Tier zählt er, dort wechselt er den Wunsch.
            val twice = c == lastCell && brush == lastBrush && brush != Paint.BEAST && tick - lifted < TWICE
            painting = true; touchedUp = false; lastCell = c; lastBrush = brush; swept = brush == Paint.LAND && tick - sweptAt < TWICE; if (twice) return
            erase = isle.grounds[c] == brush.ground && brush.ground != Ground.LAND && brush.ground != Ground.WATER; if (brush == Paint.BEAST || brush == Paint.START) return press(Id(Btn.CELL, c))
            harbour(c); val next = isle.paint(c, brush); if (brush == Paint.LAND && next != isle) swept = true; return painted(next, true)
        }
        if (brush == Paint.BEAST || brush == Paint.START || !painting) return
        val same = isle.grounds[c] == brush.ground; if (same != erase) return
        painted(isle.paint(c, brush, tap = false), false)
    }
    private var erase = false
    fun lift() { painting = false; lifted = tick; if (swept) sweptAt = tick; swept = false }
    /** Der Hafen bleibt, aber stumm ist er nicht. */
    private fun harbour(c: Int) { if (own.isle.grounds[c] == Ground.START) tone(Tone.HMM) }
    /** Welches Feld ein Tipp auf [c] meint. Mit der Wiese auf leerer Wiese ist es das Ding, dessen Bild der Finger berührt oder knapp verfehlt, siehe [beside]. Gleich nach dem Wegnehmen gilt das nicht, sonst nähme ein Doppeltipp den Nachbarn mit. */
    fun meant(c: Int, x: Float, y: Float, near: Float): Int {
        val isle = own.isle; if (page != Page.BUILD || brush != Paint.LAND || isle.grounds[c] != Ground.LAND || isle.friend(c) != null || tick - sweptAt < TWICE) return c
        return isle.beside(x, y, near).takeIf { it >= 0 } ?: c
    }

    private fun undo() {
        if (page == Page.ISLES) { if (world.away.isEmpty()) return; if (world.own.size >= SPACE) return say("Alle Plätze sind besetzt."); world = world.back(); sheet = 0; justAway = false; tone(Tone.JOY); say("Die Insel ist wieder da."); save(); return settle() }
        val before = past.removeLastOrNull() ?: return; steps = past.isNotEmpty(); tone(Tone.POP)
        when (before) {
            // Steht der Wagen schon unterwegs und passt der alte Plan noch dazu, bleibt er dort stehen.
            is Trip -> { val t = before.copy(chosen = true); val stays = t.crew == trip?.crew && goesOn(whole(t)); trip = t; if (stays) { stopped = null; picked = -1 } else lookAt(); tip = null; guide() }
            is Own -> { own = before; world = world.with(before); mend = null }
        }
        save(); settle()
    }

    // --- Ruhige Seiten ---

    /** Der Hinweis auf den Feierabend ist gelesen und macht Platz. */
    fun heard() { touched(); evening.heard() }
    private fun openMenu() { menu = true; opened = tick; focus = entry(); say("Weiterspielen, oder fertig für heute?") }
    private fun night() {
        evening.night(NIGHT_WORDS); opened = tick; tour = null; if (mode == Mode.JOY) used() else if (mode == Mode.DRIVE) mode = Mode.PLAN
        page = Page.NIGHT; menu = false; painting = false; focus = entry(); nightFrom = tick; loop(); save()
        say(words ?: "Fertig für heute. Alle fahren nach Hause. Gute Nacht.")
    }
    /** Kommt etwas dazwischen, hebt auch niemand mehr den Finger. */
    override fun hidden() { painting = false }
    override fun morning() { evening.morning(); lastRide = false; if (page == Page.NIGHT) focus = Id(Btn.WAKE) }

    /** Zurück geht genau einen Schritt hinauf, und hinaus führt es immer nur über die Nacht. */
    override fun back() {
        touched()
        when {
            menu -> press(Id(Btn.GO_ON))
            page == Page.HELLO -> night()
            page == Page.NIGHT -> press(Id(Btn.CLOSE))
            page == Page.HOME -> openMenu()
            page == Page.MAP && mode == Mode.DRIVE -> press(Id(Btn.STOP))
            page == Page.MAP && picked >= 0 -> picked = -1
            page == Page.BUILD && mend != null -> { mend = null; focus = Id(Btn.PLAY) }
            else -> press(Id(Btn.HOME))
        }
    }

    // --- Ton ---

    private fun tone(t: Tone) { if (sound) ears.play(t) }
    private fun say(text: String) { if (sound) ears.say(text) }
    /** Der Wagen tuckert leise, solange er fährt. Sonst ist es still. */
    override fun loop() = ears.loop(if (sound && page == Page.MAP && mode == Mode.DRIVE && !menu) 0 else -1)
}

/** Wo die Pfeile auf dem Steuerkreuz liegen. */
internal val PAD = listOf(Triple(Go.UP, 1, 0), Triple(Go.LEFT, 0, 1), Triple(Go.RIGHT, 2, 1), Triple(Go.DOWN, 1, 2))
val Go.tone get() = when (this) { Go.UP -> Tone.UP; Go.DOWN -> Tone.DOWN; Go.LEFT -> Tone.LEFT; Go.RIGHT -> Tone.RIGHT; Go.TAKE -> Tone.LOAD }
val Dir.tone get() = Go.entries[ordinal].tone
