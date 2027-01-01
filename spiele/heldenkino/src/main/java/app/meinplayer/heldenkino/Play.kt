package app.meinplayer.heldenkino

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
import kotlin.math.abs

/** Die Räume im Heldenkino. CARD ist ein Held im Rampenlicht, POSTER ein Film im Schaukasten, PAINT der Tisch für das eigene Zeichen. */
enum class Page { HELLO, FOYER, HEROES, CARD, WORKSHOP, PAINT, COMIC, SHOW, FILMS, POSTER, NIGHT }
enum class Btn { START, MOON, HOME, SOUND, UNDO, DICE, DONE, MORE, WORKSHOP, FILM, SHELF, NEW, HERO, REEL, EDIT, STAR, AWAY, WATCH, AREA, OPTION, COLOR, BRUSH, CELL, CLEAR, PANEL, SWAP, CUT, PREVIEW, TAB, ACTION, GO_ON, STOP, FINISH, WAKE, CLOSE }
/** Ein Knopf; [n] zählt die gleichen durch. */
data class Id(val key: Btn, val n: Int = 0)
enum class Tone { POP, CLOTH, PAGE, CURTAIN, JOY, WIND, LIGHT, WATER, PLANTS, MUSIC, RAINBOW }
/** Was der Held in der Werkstatt gerade vormacht. */
enum class Mime(val ticks: Int) { IDLE(0), HOP(70), TWIRL(110), POWER(300), CHEER(240) }

interface Ears { fun play(tone: Tone); fun loop(which: Int); fun say(text: String); fun quiet()
    /** Im Film folgt ein Satz auf den anderen, keiner schneidet den vorigen ab. */
    fun tell(text: String) = say(text)
    val speaking get() = false
    /** Wie viele Millisekunden ein Text dauert; null, wenn es vorher niemand weiss. */
    fun millis(text: String): Int? = null
}

const val SOON_WORDS = "Bald ist Feierabend im Heldenkino. Magst du noch etwas fertig machen?"
const val NIGHT_WORDS = "Jetzt gehen im Heldenkino die Lichter aus. Deine Helden und Filme sind gut aufgehoben. Gute Nacht."
const val ASLEEP_WORDS = "Im Heldenkino schlafen schon alle. Morgen geht es weiter. Gute Nacht."
/** So lange dauert es, bis es im Kino dunkel ist. */
const val FADE = 60 * 40
/** Reiter, deren Bilder ganze Szenen sind. */
val SCENES = setOf(Tab.PLACE, Tab.DEED, Tab.LIGHT)
/** Nie mehr als sechs Bilder auf einmal, das lässt sich überblicken. */
const val PER_PAGE = 6
const val UNDO = 30
/** So lange braucht der Held in der Vorschau, bis er da ist. */
const val PREVIEW_ACT = 118f
/** Hier ist die Vorschau zu Ende; danach geht sie weich in das Standbild über. */
const val PREVIEW_END = PREVIEW_ACT + ACTION + 40
const val PREVIEW_FADE = 40f
/** So viele Schritte lang gilt ein zweiter Druck auf denselben Umschalter als Doppeltipp. */
const val DOUBLE = 50
/** Dasselbe für ein Kästchen am Maltisch. Dort geht es schneller weiter. */
const val DAB = 30

/** Das ganze Spiel ohne Bild und Ton. */
class Play(private val shelf: Shelf, private val ears: Ears, val calm: Boolean, resume: String? = null, tv: Boolean = false, allowance: Allowance? = null, over: Boolean = false) : Playing {
    private val start = shelf.load() ?: State(World(), Desk())
    var world by mutableStateOf(start.world); private set
    private var past = ArrayDeque<World>()
    private var steps by mutableStateOf(false)
    /** So viele Schritte sind älter als das Blatt auf dem Maltisch. Dort sieht man sie nicht, also bleiben sie. */
    private var floor = 0
    /** Gibt es etwas zurückzuholen? In den Regalen sind das die Weggelegten, sonst die letzten Schritte. */
    val undoable get() = when (page) { Page.HEROES -> world.away.isNotEmpty(); Page.FILMS -> world.stored.isNotEmpty(); else -> steps }

    var page by mutableStateOf(Page.HELLO); private set
    /** Die ruhige Frage „Weiter oder fertig?“ liegt über der Seite. */
    var menu by mutableStateOf(false); private set
    var focus by mutableStateOf(Id(Btn.START)); private set
    /** Der Leuchtrahmen erscheint nur, wenn mit Tasten gespielt wird. */
    var keys by mutableStateOf(tv); private set

    /** Der Held auf dem Podest und der Film auf dem Tisch. Beide kommen erst ins Regal, wenn etwas an ihnen gemacht wurde. */
    var hero by mutableStateOf(world.hero(start.desk.hero) ?: Hero.blank(freshHero())); private set
    var film by mutableStateOf<Film?>(world.film(start.desk.film)); private set
    var panel by mutableIntStateOf(start.desk.panel.coerceIn(0, (film?.panels?.lastIndex ?: 0))); private set
    var area by mutableStateOf(start.desk.area); private set
    var tab by mutableStateOf(start.desk.tab); private set
    /** Welches Blatt mit sechs Bildern gerade offen ist. */
    var sheet by mutableIntStateOf(0); private set
    var swapping by mutableStateOf(false); private set
    var show by mutableStateOf<Show?>(null); private set
    var paused by mutableStateOf(false); private set
    var sound by mutableStateOf(shelf.flag("ton", true)); private set
    override var closed by mutableStateOf(false); private set

    private val evening = Evening(allowance, over, FADE)
    val over get() = evening.over
    val words get() = evening.words
    override val ending get() = evening.ending
    override val place get() = page.name
    override val greeting get() = page == Page.HELLO
    /** Vom Foyer trennt jede andere Seite nur der Knopf mit dem Haus. */
    override val quiet get() = page == Page.HELLO || menu || page == Page.SHOW && paused || page == Page.FOYER || page == Page.PAINT
    override var slim by mutableStateOf(false)
    override fun edge(k: Key) = spots().next(focus, k) == focus

    // --- Was sich bewegt ---
    var tick = 0; private set
    /** 0 hell, 1 Nacht. */
    var dark = 0f; private set
    var mime = Mime.IDLE; private set
    var mimeTick = 0; private set
    /** Die Vorschau spielt das Bild einmal vor und bleibt dann stehen. */
    var previewTick = 0f; private set
    private var nightFrom = 0
    private var filmEnd = -9999
    private var pausedAt = 0
    private var opened = -9999
    /** Eben erst weggelegt: Dann leuchtet der Pfeil, der es zurückholt. */
    private var justAway by mutableStateOf(false)
    /** Nur am allerletzten Abend: Der Film, der noch fertig laufen durfte, ist vorbei. */
    private var lastFilm = false
    /** Ein neuer Raum ist erst nach einem Augenblick berührbar: Wer schnell zweimal tippt, meint nicht den Knopf, der gerade erst unter dem Finger erschienen ist. */
    val settled get() = tick - opened >= 15
    /** Der Film ist ein einziger grosser Knopf: Wer auf „Film ab“ zweimal tippt, auch gemütlich, hält ihn nicht gleich wieder an. */
    val rolling get() = tick - opened >= 35
    private var tried = setOf<Area>()
    private var turns = 0
    private var painting = false
    private var brushOn = true
    /** Das Kästchen, auf dem der letzte Strich begann, und wann der Finger es zuletzt berührte. */
    private var dabbed = 0L
    private var dabbedAt = 0
    private var deaf = false
    /** Wo der Strich begann, was der Finger berührte, während er noch als Doppeltipp galt, und ob der Strich schon etwas änderte. */
    private var startCol = 0
    private var startLine = 0
    private var touched = 0L
    private var marked = false
    /** Der letzte Druck auf einen Knopf, und wann er war. */
    private var pressed: Id? = null
    private var pressedAt = 0

    init {
        when {
            over -> { page = Page.NIGHT; dark = 1f; evening.asleep(ASLEEP_WORDS) }
            resume != null -> open(when (val p = Page.entries.firstOrNull { it.name == resume } ?: Page.FOYER) { Page.SHOW -> if (film == null) Page.FOYER else Page.COMIC; Page.NIGHT -> Page.NIGHT; Page.HELLO -> Page.HELLO; else -> p })
        }
        rest()
        focus = entry()
    }

    private fun freshHero() = ((world.heroes + world.away).maxOfOrNull { it.id } ?: 0) + 1
    private fun freshFilm() = ((world.films + world.stored).maxOfOrNull { it.id } ?: 0) + 1

    override fun greet() = when {
        over -> say(words ?: ASLEEP_WORDS)
        page == Page.HELLO -> say(if (world.heroes.isEmpty()) "Willkommen im Heldenkino." else "Willkommen zurück im Heldenkino. ${(world.hero(hero.id) ?: world.heroes.last()).called} wartet schon auf dich.")
        else -> Unit
    }

    fun step() {
        tick++
        if (mime != Mime.IDLE && ++mimeTick >= mime.ticks) mime = Mime.IDLE
        if (page == Page.COMIC && !menu && previewTick < PREVIEW_END + PREVIEW_FADE) previewTick++
        val want = if (page == Page.NIGHT || ending) 1f else 0f
        // Es wird immer nur langsam dunkel oder hell, nie auf einen Schlag.
        dark = if (page == Page.NIGHT) (dark + 1f / 300).coerceAtMost(1f) else if (want > dark) (dark + .85f / FADE).coerceAtMost(.85f) else (dark - 1f / 240).coerceAtLeast(0f)
        val s = show
        if (s != null && page == Page.SHOW && !paused && !menu) { s.step(); if (s.act == Act.DONE) finished() }
        when (evening.step(page != Page.HELLO && page != Page.NIGHT, page != Page.SHOW && page != Page.HELLO && page != Page.NIGHT && !menu, painting, mime != Mime.IDLE && mime != Mime.HOP, SOON_WORDS)) {
            Turn.NONE, Turn.DUSK -> Unit
            Turn.SOON -> say(SOON_WORDS)
            // Ein Film wird immer zu Ende geschaut, und danach darf man noch einen Augenblick sein Plakat sehen.
            Turn.NIGHT -> if (if (page == Page.SHOW) paused && tick - pausedAt > 60 * 60 else tick - filmEnd > 60 * 5) night()
        }
    }

    // --- Von Raum zu Raum ---

    /** Alles liegt schon auf dem Gerät, bevor jemand den Raum wechselt. */
    private fun save() = shelf.save(State(world, Desk(page.takeIf { it != Page.HELLO && it != Page.NIGHT && it != Page.SHOW } ?: Page.FOYER, hero.id, film?.id ?: 0, panel, area, tab)))

    private fun open(to: Page) {
        page = when {
            // Eine Vorstellung beginnt nur mit „Film ab“; sonst wäre die Leinwand leer.
            to == Page.SHOW && film != null -> Page.COMIC
            to in setOf(Page.COMIC, Page.POSTER, Page.SHOW) && film == null || to == Page.CARD && world.hero(hero.id) == null -> Page.FOYER
            else -> to
        }
        sheet = 0; menu = false; swapping = false; painting = false; mime = Mime.IDLE; mimeTick = 0; opened = tick; justAway = false
        forget()
        if (page == Page.WORKSHOP) sheetTo(area.of(hero)) else if (page == Page.COMIC) { sheetTo(tab.of(shown)); rest() }
        focus = entry(); save()
    }
    private fun forget() { past.clear(); steps = false; floor = 0 }
    private fun sheetTo(i: Int) { sheet = i.coerceAtLeast(0) / PER_PAGE }
    /** Das Bild auf dem Tisch. */
    val shown get() = film!!.panels[panel.coerceIn(0, film!!.panels.lastIndex)]

    /** Wo der Rahmen steht, wenn man in einen Raum kommt: auf dem, was man dort als Nächstes tut. */
    private fun entry(): Id = when {
        menu -> Id(Btn.GO_ON)
        else -> when (page) {
            Page.HELLO -> Id(Btn.START); Page.FOYER -> if (world.heroes.isEmpty()) Id(Btn.WORKSHOP) else Id(Btn.FILM); Page.HEROES, Page.FILMS -> Id(Btn.NEW); Page.CARD -> Id(Btn.STAR)
            Page.WORKSHOP -> Id(Btn.OPTION, area.of(hero)); Page.PAINT -> Id(Btn.CELL, 3 * 2 * HALF + HALF - 1); Page.COMIC -> Id(Btn.TAB, tab.ordinal); Page.SHOW -> Id(Btn.GO_ON); Page.POSTER -> Id(Btn.WATCH); Page.NIGHT -> Id(Btn.CLOSE)
        }
    }

    /** Helden, die auf der Seite stehen, die neuesten zuerst. */
    val gallery get() = world.heroes.asReversed()
    val reels get() = world.films.asReversed()
    /** So viele Bilder gibt es im offenen Bereich insgesamt. */
    val choices get() = when (page) { Page.WORKSHOP -> area.size; Page.COMIC -> if (tab == Tab.CAST) world.heroes.size else tab.size; Page.HEROES -> gallery.size + 1; Page.FILMS -> reels.size + 1; else -> 0 }
    val sheets get() = (choices + PER_PAGE - 1) / PER_PAGE
    val onSheet get() = (sheet * PER_PAGE until minOf(choices, sheet * PER_PAGE + PER_PAGE))

    /** Auf niedrigen Bildschirmen haben keine drei Reihen Platz. */
    var low = false
    /** Ganze Szenen sind breit und stehen zu zweit nebeneinander, alles andere zu dritt. */
    val cols get() = if (!low && page == Page.COMIC && tab in SCENES) 2 else 3

    // --- Wohin die Tasten führen ---

    fun spots(): List<Spot<Id>> = buildList {
        fun put(key: Btn, x: Float, y: Float, n: Int = 0) { add(Spot(Id(key, n), x, y)) }
        fun sheet(x: Float, y: Float, wide: Float) { onSheet.forEachIndexed { i, n -> put(Btn.OPTION, x + (i % cols + .5f) * wide / cols, y + i / cols, n) }; if (sheets > 1) put(Btn.MORE, x + wide + 1, y + (PER_PAGE / cols - 1) / 2f) }
        if (menu) { put(Btn.GO_ON, 0f, 0f); put(Btn.FINISH, 1f, 0f); return@buildList }
        when (page) {
            Page.HELLO -> put(Btn.START, 0f, 0f)
            Page.FOYER -> { put(Btn.MOON, 0f, 0f); put(Btn.SOUND, 1f, 0f); put(Btn.WORKSHOP, 0f, 2f); put(Btn.FILM, 2f, 2f); put(Btn.SHELF, 4f, 2f) }
            Page.HEROES, Page.FILMS -> {
                put(Btn.HOME, 0f, 0f); put(Btn.SOUND, 1f, 0f); if (undoable) put(Btn.UNDO, 2f, 0f)
                onSheet.forEachIndexed { i, n -> put(if (n == 0) Btn.NEW else if (page == Page.HEROES) Btn.HERO else Btn.REEL, (i % 3) * 2f, 1f + i / 3, (n - 1).coerceAtLeast(0)) }; if (sheets > 1) put(Btn.MORE, 6f, 1.5f)
            }
            Page.CARD -> { put(Btn.HOME, 0f, 0f); put(Btn.SOUND, 1f, 0f); put(Btn.STAR, 4f, 1f); put(Btn.EDIT, 3f, 2f); put(Btn.PREVIEW, 4f, 2f); put(Btn.AWAY, 5f, 2f) }
            Page.POSTER -> { put(Btn.HOME, 0f, 0f); put(Btn.SOUND, 1f, 0f); put(Btn.WATCH, 4f, 1f); put(Btn.EDIT, 3.5f, 2f); put(Btn.AWAY, 4.5f, 2f) }
            Page.WORKSHOP -> {
                put(Btn.HOME, 0f, 0f); put(Btn.SOUND, 0f, 1f); put(Btn.UNDO, 2f, 0f); put(Btn.DICE, 2f, 1f); put(Btn.DONE, 2f, 4f)
                Area.entries.forEach { put(Btn.AREA, 4f + it.ordinal % 5, it.ordinal / 5 * 1f, it.ordinal) }
                sheet(4f - .4f, 2f, 5f - .2f)
                for (i in 0 until area.colors) put(Btn.COLOR, 4f + i * 4f / 7, 4f, i)
                if (area == Area.EMBLEM && hero.emblem == Emblem.OWN) put(Btn.BRUSH, 6f, 4f)
            }
            Page.PAINT -> {
                for (l in 0 until LINES) for (c in 0 until 2 * HALF) put(Btn.CELL, c.toFloat(), l.toFloat(), l * 2 * HALF + c)
                put(Btn.UNDO, 12f, 0f); put(Btn.CLEAR, 12f, 2.5f); put(Btn.SOUND, 12f, 5f); put(Btn.DONE, 12f, 7f)
            }
            Page.COMIC -> {
                put(Btn.HOME, 0f, 0f); put(Btn.SOUND, 1f, 0f); put(Btn.UNDO, 2f, 0f); put(Btn.SWAP, 3f, 0f); if (film!!.panels.size > FEWEST) put(Btn.CUT, 4f, 0f); put(Btn.ACTION, 8f, 0f)
                put(Btn.PREVIEW, 1.5f, 2f)
                for (i in film!!.panels.indices) put(Btn.PANEL, i.toFloat(), 4f, i); if (film!!.panels.size < MOST) put(Btn.NEW, 3f, 4f)
                for (i in 0..Tab.entries.size) put(if (i == Tab.entries.size) Btn.DICE else Btn.TAB, 5f + i % 4, 1f + i / 4, if (i == Tab.entries.size) 0 else i)
                sheet(4.6f, 3f, 3.9f)
            }
            Page.SHOW -> if (paused) { put(Btn.GO_ON, 0f, 0f); put(Btn.STOP, 1f, 0f) }
            Page.NIGHT -> { if (!over) put(Btn.WAKE, 0f, 0f); put(Btn.CLOSE, 1f, 0f) }
        }
    }

    override fun key(k: Key) {
        evening.touch(); evening.heard()
        // Die erste Taste zeigt nur, wo der Rahmen steht, wenn bisher mit dem Finger gespielt wurde.
        if (!keys) { keys = true; settle(); if (k != Key.OK) return }
        if (page == Page.SHOW && !paused && !menu) { if (k == Key.OK && rolling) pause(); return }
        settle()
        if (k == Key.OK) press(focus) else { pressed = null; focus = spots().next(focus, k) }
    }
    /** Verschwindet ein Knopf unter dem Rahmen, steht er sofort auf einem, den es gibt. */
    private fun settle() { val all = spots(); if (all.isNotEmpty() && all.none { it.id == focus }) focus = entry().takeIf { e -> all.any { it.id == e } } ?: (all.firstOrNull { it.id.key == Btn.OPTION } ?: all[0]).id }

    /** Mit dem Finger angetippt. */
    fun tap(id: Id) { keys = false; if (spots().any { it.id == id }) { focus = id; press(id) } }

    /** Worauf das Spiel leise hinweist: der nächste Schritt, ohne ein Wort und ohne Drängen. */
    val hint: Id? get() = when {
        menu || swapping -> null
        justAway && undoable -> Id(Btn.UNDO)
        page == Page.FOYER -> if (world.heroes.isEmpty()) Id(Btn.WORKSHOP) else if (world.films.isEmpty()) Id(Btn.FILM) else null
        page == Page.WORKSHOP -> if (area !in tried) null else Area.entries.firstOrNull { it !in tried }?.let { Id(Btn.AREA, it.ordinal) } ?: Id(Btn.DONE)
        page == Page.CARD -> Id(Btn.STAR)
        page == Page.COMIC -> { val f = film!!; if (shown.deed == null) Id(Btn.TAB, Tab.DEED.ordinal).takeIf { tab != Tab.DEED } else f.panels.indexOfFirst { it.deed == null }.takeIf { it >= 0 }?.let { Id(Btn.PANEL, it) } ?: Id(Btn.ACTION) }
        else -> null
    }

    // --- Knöpfe ---

    /** Manche Knöpfe schalten um: Ein Doppeltipp nähme gleich wieder zurück, was der erste Tipp tat. Mit den Tasten steht der Rahmen nach „Tauschen“ schon auf einem Bild und nach dem Reiter der Helden auf einem Helden, und der zweite Druck träfe diese. Die Schere verschwindet unter dem Finger, und der zweite Tipp gälte dem Knopf daneben. */
    private fun twice(id: Id) = tick - pressedAt < DOUBLE && when (id.key) {
        Btn.SWAP -> id == pressed || !keys && pressed?.key == Btn.CUT
        Btn.OPTION -> page == Page.COMIC && tab == Tab.CAST && (id == pressed || keys && pressed?.key == Btn.TAB)
        Btn.PANEL -> keys && swapping && pressed?.key == Btn.SWAP
        else -> false
    }

    fun press(id: Id) {
        evening.touch()
        if (twice(id)) return
        // Jeder andere Knopf dazwischen, auch der Pfeil zurück, macht aus dem nächsten Tipp wieder einen ersten.
        pressed = id; pressedAt = tick; dabbed = 0L
        when (id.key) {
            Btn.START -> begin()
            Btn.MOON -> openMenu()
            Btn.HOME -> { tone(Tone.POP); open(Page.FOYER) }
            Btn.SOUND -> { sound = !sound; shelf.flag("ton", true, sound); if (sound) { tone(Tone.POP); say("Der Ton ist an.") } else ears.quiet(); loop() }
            Btn.UNDO -> undo()
            Btn.GO_ON -> { tone(Tone.POP); opened = tick; if (menu) { menu = false; focus = entry() } else { paused = false; show?.again() }; loop() }
            Btn.FINISH -> night()
            Btn.STOP -> { show = null; paused = false; open(if (film?.shown == true) Page.POSTER else Page.COMIC); loop() }
            Btn.WAKE -> { open(Page.FOYER); say("Guten Morgen.") }
            // Wer mehrmals schnell drückt, soll die Gutenacht noch sehen.
            Btn.CLOSE -> if (tick - nightFrom > 90) { ears.loop(-1); closed = true }
            Btn.WORKSHOP -> if (world.heroes.isEmpty()) newHero() else { tone(Tone.POP); open(Page.HEROES); say("Wen möchtest du sehen?") }
            Btn.SHELF -> { tone(Tone.POP); open(Page.FILMS); say(if (world.films.isEmpty()) "Hier stehen bald deine Filme." else "Das sind deine Filme.") }
            Btn.FILM -> if (world.heroes.isEmpty()) { newHero(); say("Zuerst braucht es einen Helden.") } else (world.films.lastOrNull { !it.shown })?.let { edit(it) } ?: newFilm(world.hero(hero.id) ?: world.heroes.last())
            Btn.NEW -> when (page) { Page.HEROES -> newHero(); Page.FILMS -> if (world.heroes.isEmpty()) newHero() else newFilm(world.hero(hero.id) ?: world.heroes.last()); else -> addPanel() }
            Btn.HERO -> gallery.getOrNull(id.n)?.let { hero = it; open(Page.CARD); mime(Mime.CHEER); tone(Tone.POP); say("${it.called}.") }
            Btn.REEL -> reels.getOrNull(id.n)?.let { film = it; panel = 0; open(Page.POSTER); tone(Tone.PAGE); say(it.intro) }
            Btn.MORE -> { sheet = (sheet + 1) % sheets; tone(Tone.PAGE) }
            Btn.EDIT -> if (page == Page.CARD) { tried = Area.entries.toSet(); open(Page.WORKSHOP); tone(Tone.CLOTH) } else film?.let(::edit)
            Btn.STAR -> newFilm(hero)
            Btn.AWAY -> away()
            Btn.WATCH -> watch()
            else -> if (page == Page.WORKSHOP) workshop(id) else if (page == Page.PAINT) table(id) else if (page == Page.COMIC) comic(id) else if (id.key == Btn.PREVIEW) powerShow()
        }
    }

    private fun begin() {
        tone(Tone.CURTAIN)
        if (world.heroes.isEmpty()) return newHero()
        open(start.desk.page); if (page == Page.FOYER) say("Was machen wir heute?")
    }

    private fun newHero() {
        if (world.heroes.size >= SPACE) return say("Alle Plätze sind besetzt. Magst du einen Helden ändern?")
        hero = Hero.blank(freshHero()); tried = emptySet(); area = Area.BODY; open(Page.WORKSHOP); tone(Tone.CLOTH); say("Hallo. Wie soll dein Held aussehen?")
    }
    private fun newFilm(lead: Hero) {
        if (world.films.size >= SPACE) { open(Page.FILMS); return say("Das Regal ist voll. Magst du einen Film ändern oder weglegen?") }
        val id = freshFilm(); hero = lead; film = fresh(id, lead)
        panel = 0; tab = Tab.PLACE; open(Page.COMIC); replay(); tone(Tone.PAGE); say("Eine neue Geschichte. Was passiert in deinem Film?")
    }
    /** Das erste Bild ist schon da, zwei leere Blätter warten am selben Ort. */
    private fun fresh(id: Int, lead: Hero) = OPENINGS[(id - 1) % OPENINGS.size].let { Film(id, listOf(lead), listOf(it) + List(FEWEST - 1) { _ -> Panel(place = it.place) }) }
    /** Beim Weiterdrehen tragen die Helden, was sie heute tragen. */
    private fun today(f: Film) = f.copy(cast = f.cast.map { world.hero(it.id) ?: it })
    private fun edit(f: Film) { film = today(f); panel = panel.coerceIn(0, f.panels.lastIndex); open(Page.COMIC); tone(Tone.PAGE); say("Hier geht dein Film weiter.") }

    private fun away() {
        if (page == Page.CARD) { world = world.without(hero); open(Page.HEROES); say("${hero.called} macht Ferien. Der Pfeil macht es rückgängig.") }
        else { world = world.without(film!!); film = null; open(Page.FILMS); say("Der Film ist weggelegt. Der Pfeil bringt ihn zurück.") }
        justAway = true; focus = Id(Btn.NEW); tone(Tone.PAGE)
    }

    private fun change(next: World) { if (next == world) return; past.addLast(world); while (past.size > UNDO) { past.removeFirst(); if (floor > 0) floor-- }; steps = true; world = next; save() }
    private fun change(h: Hero) { hero = h; change(world.with(h)) }
    private fun change(f: Film) { film = f; change(world.with(f)) }

    private fun undo() {
        if (page == Page.HEROES || page == Page.FILMS) return back(page == Page.HEROES)
        val end = if (page == Page.PAINT) floor else 0; if (past.size <= end) return
        world = past.removeLast(); steps = past.size > end; tone(Tone.POP)
        when (page) {
            Page.WORKSHOP, Page.PAINT -> { hero = world.hero(hero.id) ?: Hero.blank(hero.id); mime(Mime.HOP) }
            // Vor der ersten Änderung stand der Film noch nicht im Regal; auf dem Tisch bleibt er so, wie er anfing.
            Page.COMIC -> { film = today(world.film(film!!.id) ?: fresh(film!!.id, film!!.lead)); panel = panel.coerceIn(0, film!!.panels.lastIndex); rest() }
            else -> Unit
        }
        save(); settle()
    }

    /** Holt den zuletzt Weggelegten zurück ins Regal. */
    private fun back(heroes: Boolean) {
        val next = if (heroes) world.heroBack() else world.filmBack(); if (next == world) return
        if (next.heroes.size > SPACE || next.films.size > SPACE) return say("Alle Plätze sind besetzt.")
        val old = world; world = next; sheet = 0; justAway = false; tone(Tone.JOY)
        say(if (heroes) "${old.away.last().called} ist wieder da." else "Der Film ist wieder da."); save(); settle()
    }

    // --- Werkstatt ---

    private fun mime(m: Mime) { mime = if (calm && m == Mime.TWIRL) Mime.HOP else m; mimeTick = 0 }
    private fun powerShow() { mime(Mime.POWER); tone(power(hero.power)); say(hero.power.spoken) }

    private fun workshop(id: Id) { when (id.key) {
        Btn.AREA -> { area = Area.entries[id.n]; sheetTo(area.of(hero)); tone(Tone.POP); say(area.spoken); if (keys) focus = Id(Btn.OPTION, area.of(hero)); save() }
        Btn.OPTION -> {
            tried = tried + area
            // Wer ein Zeichen wählt, wofür schon Farbe da ist, sieht es sofort; das eigene führt an den Maltisch.
            val own = area == Area.EMBLEM && Emblem.entries[id.n] == Emblem.OWN
            change(area.put(hero, id.n))
            if (area == Area.POWER) return powerShow()
            tone(if (area == Area.HAIR || area == Area.SUIT || area == Area.CAPE) Tone.CLOTH else Tone.POP); mime(if (area == Area.CAPE || area == Area.SUIT) Mime.TWIRL else Mime.HOP); say(area.spoken(id.n))
            if (own && hero.drawing == 0L) toPaint()
        }
        Btn.COLOR -> { tried = tried + area; change(area.paint(hero, id.n)); tone(Tone.POP); mime(Mime.HOP) }
        Btn.BRUSH -> toPaint()
        Btn.DICE -> { tried = Area.entries.toSet(); change(another(hero) { random(hero, it) }); tone(Tone.CLOTH); mime(Mime.TWIRL); say("Überraschung!"); sheetTo(area.of(hero)) }
        Btn.DONE -> { if (world.hero(hero.id) == null) change(hero); val h = hero; open(Page.CARD); mime(Mime.POWER); tone(power(h.power)); say("Das ist ${h.called}! Bereit für einen Film?") }
        else -> Unit
    } }

    /** Der Würfel fängt nach jedem Öffnen von vorn an. Kommt heraus, was schon daliegt, rollt er noch einmal. */
    private fun <T> another(old: T, roll: (Int) -> T): T { repeat(9) { val new = roll(++turns); if (new != old) return new }; return roll(++turns) }

    private fun toPaint() { page = Page.PAINT; opened = tick; floor = past.size; steps = false; focus = entry(); say("Male dein Zeichen. Die andere Seite malt sich von selbst.") }

    private fun table(id: Id) { when (id.key) {
        Btn.CELL -> { val at = cell(id.n % (2 * HALF), id.n / (2 * HALF)); paint(hero.drawing xor at) }
        Btn.CLEAR -> { paint(0); tone(Tone.PAGE) }
        Btn.DONE -> { page = Page.WORKSHOP; opened = tick; steps = past.isNotEmpty(); focus = Id(Btn.OPTION, Emblem.OWN.ordinal); sheetTo(Emblem.OWN.ordinal); mime(Mime.CHEER); tone(Tone.JOY); save() }
        else -> Unit
    } }
    private fun paint(to: Long) { if (to != hero.drawing) { change(hero.copy(emblem = Emblem.OWN, drawing = to)); tone(Tone.POP) } }

    /** Der Finger malt. Das erste Feld entscheidet, ob er malt oder radiert, und ein ganzer Strich ist für den Pfeil zurück eine einzige Handlung. */
    fun stroke(col: Int, line: Int, first: Boolean) {
        if (page != Page.PAINT) return
        evening.touch(); keys = false; painting = true
        val c = col.coerceIn(0, 2 * HALF - 1); val l = line.coerceIn(0, LINES - 1); var at = cell(c, l)
        // Ein Doppeltipp auf dasselbe Kästchen ist einer: Der zweite malte sonst gleich wieder an, was der erste radierte.
        if (first) { deaf = at == dabbed && tick - dabbedAt < DAB; dabbed = at; startCol = c; startLine = l; touched = 0L; marked = false; if (!deaf) brushOn = hero.drawing and at == 0L }
        dabbedAt = tick
        // Zieht der Finger aber weiter, ist es ein neuer Strich aus derselben Ecke: Er malt weiter wie der letzte. Weiter radiert wird so nicht.
        if (deaf) { touched = touched or at; if (!brushOn || maxOf(abs(c - startCol), abs(l - startLine)) < 2) return; deaf = false; at = touched }
        val to = if (brushOn) hero.drawing or at else hero.drawing and at.inv()
        if (to == hero.drawing) return
        if (!marked) { marked = true; return paint(to) }
        hero = hero.copy(emblem = Emblem.OWN, drawing = to); world = world.with(hero)
    }
    fun lift() { if (painting) { painting = false; dabbedAt = tick; save() } }

    // --- Comic ---

    private fun rest() { previewTick = PREVIEW_END + PREVIEW_FADE }
    private fun replay() { if (!calm) previewTick = 0f }
    /** Welcher Augenblick in der Vorschau zu sehen ist. */
    val previewing get() = previewTick < PREVIEW_END + PREVIEW_FADE

    private fun comic(id: Id) {
        val f = film ?: return
        when (id.key) {
            Btn.TAB -> { tab = Tab.entries[id.n]; sheetTo(if (tab == Tab.CAST) 0 else tab.of(shown)); tone(Tone.POP); say(tab.spoken); if (keys) focus = Id(Btn.OPTION, tab.of(shown).coerceAtLeast(0)); save() }
            Btn.OPTION -> if (tab == Tab.CAST) cast(id.n) else { change(f.copy(panels = f.panels.replaced(panel, tab.put(shown, id.n)))); tone(Tone.POP); replay(); say(tab.spoken(id.n)) }
            Btn.DICE -> { change(f.copy(panels = f.panels.replaced(panel, another(shown) { surprise(f, panel, it) }))); tone(Tone.PAGE); replay(); say(shown.deed!!.spoken); if (tab != Tab.CAST) sheetTo(tab.of(shown)) }
            Btn.PREVIEW -> { replay(); tone(Tone.POP) }
            Btn.PANEL -> if (swapping) swapWith(id.n) else { panel = id.n; tone(Tone.PAGE); if (tab != Tab.CAST) sheetTo(tab.of(shown)); if (shown.deed == null) say("Und was passiert hier?"); rest(); save() }
            Btn.SWAP -> { swapping = !swapping; tone(Tone.POP); if (swapping) { say("Mit welchem Bild möchtest du tauschen?"); if (keys) focus = Id(Btn.PANEL, if (panel == 0) 1 else panel - 1) } }
            Btn.CUT -> if (f.panels.size > FEWEST) { change(f.copy(panels = f.panels.filterIndexed { i, _ -> i != panel })); panel = panel.coerceAtMost(film!!.panels.lastIndex); tone(Tone.PAGE); rest()
                // Mit der Schere verschwände auch der Rahmen; er bleibt beim Bild, das jetzt offen ist.
                focus = Id(Btn.PANEL, panel); settle() }
            Btn.ACTION -> if (f.told.isEmpty()) { tab = Tab.DEED; sheet = 0; if (keys) focus = Id(Btn.OPTION, 0); say("Such zuerst aus, was passiert.") } else { change(f); watch() }
            else -> Unit
        }
    }
    private fun List<Panel>.replaced(i: Int, p: Panel) = mapIndexed { k, old -> if (k == i) p else old }

    /** Ein Held geht immer, zwei höchstens. Der dritte löst den zweiten ab. */
    private fun cast(n: Int) {
        val f = film!!; val h = gallery.getOrNull(n) ?: return
        val on = f.cast.any { it.id == h.id }
        val next = if (on) (if (f.cast.size > 1) f.cast.filter { it.id != h.id } else f.cast) else listOf(f.cast[0], h)
        change(f.copy(cast = next)); tone(Tone.POP); replay(); say(if (on && next.size == f.cast.size) "Hier spielt ${h.called} mit." else if (on) "${h.called} macht Pause." else "Auch ${h.called} ist dabei.")
    }
    private fun addPanel() { val f = film ?: return; if (f.panels.size >= MOST) return; change(f.copy(panels = f.panels + Panel(place = f.panels.last().place, light = f.panels.last().light))); panel = film!!.panels.lastIndex; tab = Tab.DEED; sheet = 0; tone(Tone.PAGE); rest(); if (keys) focus = Id(Btn.OPTION, 0); say("Und was passiert dann?") }
    private fun swapWith(n: Int) {
        val f = film!!; swapping = false; if (n == panel) return
        change(f.copy(panels = f.panels.toMutableList().also { val a = it[panel]; it[panel] = it[n]; it[n] = a })); panel = n; tone(Tone.PAGE); rest(); save()
    }

    // --- Vorstellung ---

    private fun watch() { val f = film ?: return; if (f.told.isEmpty()) return edit(f)
        if (lastFilm && evening.late) return night()
        show = Show(f, ::tell, ::tone, { t -> ears.millis(t)?.let { it * 60 / 1000 + 12 } ?: spokenTicks(t) }) { sound && ears.speaking }; ears.quiet(); opened = tick; paused = false; page = Page.SHOW; focus = Id(Btn.GO_ON); loop() }
    fun pause() { if (page == Page.SHOW && !paused) { evening.touch(); paused = true; pausedAt = tick; opened = tick; focus = Id(Btn.GO_ON); ears.quiet(); loop() } }
    /** Wer die App wechselt, verpasst nichts: Der Film wartet. */
    override fun hidden() { lift(); pause() }
    private fun finished() {
        lastFilm = evening.late
        val f = film!!.copy(shown = true); film = f; world = world.with(f); show = null; filmEnd = tick
        open(Page.POSTER); loop(); evening.touch()
    }

    // --- Ruhige Seiten ---

    /** Der Hinweis auf den Feierabend ist gelesen und macht Platz. */
    fun heard() { evening.touch(); evening.heard() }
    private fun openMenu() { menu = true; opened = tick; focus = entry(); say("Weiterspielen, oder fertig für heute?") }
    private fun night() {
        evening.night(NIGHT_WORDS); show = null; opened = tick; paused = false
        page = Page.NIGHT; menu = false; painting = false; mime = Mime.IDLE; focus = entry(); nightFrom = tick; loop(); save()
        say(words ?: "Fertig für heute. Der Vorhang geht zu. Gute Nacht.")
    }
    override fun morning() { evening.morning(); lastFilm = false; if (page == Page.NIGHT) focus = Id(Btn.WAKE) }

    /** Zurück geht genau einen Schritt hinauf, und hinaus führt es immer nur über die Nacht. */
    override fun back() {
        evening.touch(); pressed = null
        when {
            menu -> press(Id(Btn.GO_ON))
            swapping -> swapping = false
            else -> when (page) {
                Page.HELLO -> night(); Page.NIGHT -> press(Id(Btn.CLOSE)); Page.FOYER -> openMenu()
                Page.SHOW -> if (paused) press(Id(Btn.STOP)) else pause()
                Page.PAINT -> press(Id(Btn.DONE)); Page.CARD -> open(Page.HEROES); Page.POSTER -> open(Page.FILMS); else -> open(Page.FOYER)
            }
        }
    }

    // --- Ton ---

    private fun tone(t: Tone) { if (sound) ears.play(t) }
    private fun say(text: String) { if (sound) ears.say(text) }
    private fun tell(text: String) { if (sound) ears.tell(text) }
    /** Musik gibt es nur im Film: am Tag eine helle, am Abend eine ruhige. */
    override fun loop() { val s = show; ears.loop(if (!sound || s == null || paused || page != Page.SHOW) -1 else if (s.panels[0].light == Light.NIGHT || s.panels[0].light == Light.EVENING) 1 else 0) }
}

/** Würfelt einen ganzen Helden. Dieselbe Zahl ergibt immer denselben. */
fun random(h: Hero, turn: Int): Hero {
    var s = h.id * 7919 + turn * 104729 + 13
    fun n(size: Int): Int { s += -0x61c88647; var z = s; z = (z xor (z ushr 16)) * -0x7a143589; z = (z xor (z ushr 13)) * -0x3d4d51cb; return ((z xor (z ushr 16)) and 0x7fffffff) % size }
    val color = n(COLORS)
    return h.copy(shape = Shape.entries[n(Shape.entries.size)], skin = n(SKINS), face = Face.entries[n(Face.entries.size)], hair = Hair.entries[1 + n(Hair.entries.size - 1)], hairColor = n(HAIRS), mask = Mask.entries[n(Mask.entries.size)], suit = Suit.entries[n(Suit.entries.size)], color = color,
        cape = Cape.entries[1 + n(Cape.entries.size - 1)], second = (color + 1 + n(COLORS - 1)) % COLORS, emblem = Emblem.entries[1 + n(Emblem.entries.size - 2)], pet = Pet.entries[1 + n(Pet.entries.size - 1)], power = Power.entries[n(Power.entries.size)], name = n(NAMES.size))
}
