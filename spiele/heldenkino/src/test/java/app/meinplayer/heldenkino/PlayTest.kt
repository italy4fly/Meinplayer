package app.meinplayer.heldenkino

import app.meinplayer.spiel.Key
import app.meinplayer.spiel.Time
import app.meinplayer.spiel.next
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Das Spiel selbst, ohne Bildschirm: wie Kinder es bedienen, mit dem Finger und mit den Tasten. */
class PlayTest {
    private val shelf = FakeShelf(); private val ears = FakeEars()
    private fun play(state: State? = null, tv: Boolean = false, resume: String? = null, calm: Boolean = false) = Play(shelf.also { if (state != null) it.state = state }, ears, calm, resume, tv)
    private fun Play.go(k: Btn, n: Int = 0) { assertTrue("$k $n fehlt auf $page", spots().any { it.id == Id(k, n) }); tap(Id(k, n)) }
    /** Blättert, bis die Auswahl da ist, und nimmt sie. */
    private fun Play.pick(n: Int) { repeat(sheets) { if (spots().none { it.id == Id(Btn.OPTION, n) }) go(Btn.MORE) }; go(Btn.OPTION, n) }
    private fun Play.wait(n: Int) = repeat(n) { step() }

    @Test fun theVeryFirstHeroAndFilm() {
        val p = play(); assertEquals(Page.HELLO, p.page); p.greet(); assertEquals("Willkommen im Heldenkino.", ears.said.last())
        p.go(Btn.START); assertEquals("Der erste Schritt führt geradewegs zum Helden", Page.WORKSHOP, p.page); assertTrue(p.world.heroes.isEmpty())
        p.go(Btn.OPTION, 1); assertEquals(1, p.world.heroes.size); assertEquals(Id(Btn.AREA, Area.HAIR.ordinal), p.hint)
        for (a in Area.entries) { p.go(Btn.AREA, a.ordinal); p.pick(1) }; assertEquals(Id(Btn.DONE), p.hint); p.go(Btn.DONE)
        assertEquals(Page.CARD, p.page); assertTrue(p.hero.called in ears.said.last()); assertEquals(Id(Btn.STAR), p.hint); p.go(Btn.STAR)
        assertEquals(Page.COMIC, p.page); assertEquals(FEWEST, p.film!!.panels.size); assertEquals("Das erste Bild ist schon da", 1, p.film!!.told.size); assertEquals(Id(Btn.PANEL, 1), p.hint)
        p.go(Btn.PANEL, 1); assertEquals(Id(Btn.TAB, Tab.DEED.ordinal), p.hint); p.go(Btn.TAB, Tab.DEED.ordinal); p.go(Btn.OPTION, Deed.MEET.ordinal); p.go(Btn.PANEL, 2); p.go(Btn.DICE); assertEquals(Id(Btn.ACTION), p.hint)
        p.go(Btn.ACTION); assertEquals(Page.SHOW, p.page); assertTrue(ears.music >= 0); var n = 0; while (p.page == Page.SHOW && n++ < 9000) p.step()
        assertEquals("Danach hängt das Plakat", Page.POSTER, p.page); assertTrue(p.film!!.shown); assertEquals(-1, ears.music); assertTrue(p.world.films.single().shown)
    }

    /** Was gemacht ist, liegt sofort im Regal, und das nächste Mal geht es genau dort weiter. */
    @Test fun nextTimeItIsExactlyAsItWas() {
        val p = play(FULL); p.go(Btn.START); p.go(Btn.SHELF); p.go(Btn.REEL, 0); p.go(Btn.EDIT); p.go(Btn.PANEL, 2); p.go(Btn.TAB, Tab.GUEST.ordinal); p.pick(3)
        val q = play(); assertEquals(Page.HELLO, q.page); q.go(Btn.START); assertEquals(Page.COMIC, q.page); assertEquals(p.film, q.film); assertEquals(2, q.panel); assertEquals(Tab.GUEST, q.tab); assertEquals(p.world, q.world)
    }
    @Test fun afterARestartEveryPageIsThereWithoutAGreeting() {
        for (page in Page.entries) { val p = play(State(World(HEROES, FILMS), Desk(page, 2, 1)), resume = page.name); assertEquals(if (page == Page.SHOW) Page.COMIC else page, p.page); assertTrue(p.spots().any { it.id == p.focus }) }
        for (page in Page.entries) { val p = play(State(World(), Desk(page, 2, 1, 9)), resume = page.name); assertTrue("$page", p.spots().any { it.id == p.focus }) }
        assertEquals(Page.FOYER, play(FULL, resume = "gibt es nicht mehr").page)
    }

    @Test fun undoTakesBackEverything() {
        val p = play(FULL); p.go(Btn.START); p.go(Btn.WORKSHOP); p.go(Btn.HERO, 3); val before = p.hero; p.go(Btn.EDIT); assertFalse(p.undoable)
        p.go(Btn.OPTION, 2); p.go(Btn.COLOR, 5); p.go(Btn.DICE); assertTrue(p.hero != before); repeat(3) { p.go(Btn.UNDO) }; assertEquals(before, p.hero); assertFalse(p.undoable); assertEquals(HEROES, p.world.heroes)
        // Auch wer weggelegt wurde, kommt zurück, samt seinem Platz im Regal.
        p.go(Btn.DONE); p.go(Btn.AWAY); assertEquals(3, p.world.heroes.size); assertEquals(Page.HEROES, p.page); p.go(Btn.UNDO); assertEquals(HEROES, p.world.heroes)
        p.go(Btn.HOME); p.go(Btn.SHELF); p.go(Btn.REEL, 1); p.go(Btn.AWAY); assertEquals(1, p.world.films.size); p.go(Btn.UNDO); assertEquals(FILMS, p.world.films)
    }
    @Test fun undoOfTheFirstTouchLeavesAFreshPuppet() { val p = play(); p.go(Btn.START); p.go(Btn.OPTION, 3); p.go(Btn.UNDO); assertTrue(p.world.heroes.isEmpty()); assertEquals(Hero.blank(1), p.hero); p.go(Btn.DONE); assertEquals("Auch die schlichte Puppe ist ein Held", 1, p.world.heroes.size) }

    @Test fun aStrokeIsOneStep() {
        val p = play(FULL); p.go(Btn.START); p.go(Btn.WORKSHOP); p.go(Btn.HERO, 3); p.go(Btn.EDIT); p.go(Btn.AREA, Area.EMBLEM.ordinal); p.pick(Emblem.OWN.ordinal); assertEquals(Page.PAINT, p.page); p.stroke(1, 1, true); p.stroke(2, 1, false); p.stroke(3, 1, false); p.lift(); assertEquals(3, java.lang.Long.bitCount(p.hero.drawing))
        p.stroke(9, 0, true); p.lift(); assertTrue("Rechts malt links mit", p.hero.drawing.painted(0, 0)); p.go(Btn.UNDO); p.go(Btn.UNDO); assertEquals(0L, p.hero.drawing)
        p.stroke(1, 1, true); p.lift(); p.stroke(1, 1, true); p.lift(); assertEquals("Auf Gemaltem beginnt der Radierer", 0L, p.hero.drawing); p.stroke(-5, 99, true); p.lift()
        p.back(); assertEquals(Page.WORKSHOP, p.page)
    }

    @Test fun oldFilmsKeepTheirHeroes() {
        val p = play(FULL); p.go(Btn.START); p.go(Btn.WORKSHOP); p.go(Btn.HERO, 3); p.go(Btn.EDIT); p.go(Btn.OPTION, 4); assertEquals("Der alte Film bleibt, wie er war", HEROES[0], p.world.films[0].cast[0])
        p.go(Btn.HOME); p.go(Btn.SHELF); p.go(Btn.REEL, 1); p.go(Btn.EDIT); assertEquals("Beim Weiterdrehen trägt er das Neue", p.world.heroes[0], p.film!!.cast[0])
        p.go(Btn.HOME); p.go(Btn.WORKSHOP); p.go(Btn.HERO, 3); p.go(Btn.AWAY); p.go(Btn.HOME); p.go(Btn.SHELF); p.go(Btn.REEL, 1); p.go(Btn.WATCH); assertEquals(Page.SHOW, p.page)
    }

    @Test fun theComicCanBeRearranged() {
        val p = play(FULL); p.go(Btn.START); p.go(Btn.SHELF); p.go(Btn.REEL, 0); p.go(Btn.EDIT); val a = p.film!!.panels
        p.go(Btn.SWAP); assertTrue(p.swapping); p.go(Btn.PANEL, 3); assertFalse(p.swapping); assertEquals(listOf(a[3], a[1], a[2], a[0]), p.film!!.panels); assertEquals(3, p.panel)
        p.go(Btn.CUT); assertEquals(3, p.film!!.panels.size); assertTrue(p.spots().none { it.id.key == Btn.CUT }); p.go(Btn.NEW); assertEquals(4, p.film!!.panels.size); assertNull(p.shown.deed)
        p.go(Btn.SWAP); p.back(); assertFalse("Zurück lässt nur das Tauschen los", p.swapping); assertEquals(Page.COMIC, p.page)
        p.go(Btn.TAB, Tab.CAST.ordinal); p.go(Btn.OPTION, 0); assertEquals(listOf(3, 4), p.film!!.cast.map { it.id }); p.go(Btn.OPTION, 0); p.go(Btn.OPTION, 1); assertEquals("Einer bleibt immer", listOf(3), p.film!!.cast.map { it.id })
    }
    @Test fun aFilmNeedsAtLeastOneDeed() { val empty = Film(9, listOf(HEROES[0]), List(3) { Panel() }); val p = play(State(World(HEROES, listOf(empty)), Desk(Page.COMIC, 1, 9))); p.go(Btn.START); p.go(Btn.ACTION); assertEquals(Page.COMIC, p.page); assertEquals(Tab.DEED, p.tab) }

    @Test fun aFullShelfStaysFriendly() {
        val many = State(World(List(SPACE) { random(Hero.blank(it + 1), 1) }, List(SPACE) { FILMS[0].copy(id = it + 1) }), Desk()); val p = play(many); p.go(Btn.START); p.go(Btn.WORKSHOP); assertTrue(p.sheets > 1)
        p.go(Btn.NEW); assertEquals(Page.HEROES, p.page); assertEquals(SPACE, p.world.heroes.size); assertTrue("besetzt" in ears.said.last()); p.go(Btn.HOME); p.go(Btn.SHELF); p.go(Btn.NEW); assertEquals(Page.FILMS, p.page); assertEquals(SPACE, p.world.films.size)
        repeat(p.sheets) { p.go(Btn.MORE) }; assertEquals("Der Pfeil führt im Kreis", 0, p.sheet)
    }

    // --- Tasten ---

    /** Auf jeder Seite kommt man mit den vier Pfeilen überallhin, und der Rahmen steht nie im Leeren. */
    @Test fun everythingIsWithinReachOfTheRemote() {
        fun check(p: Play, what: String) { val all = p.spots(); val seen = HashSet<Id>(); val open = ArrayDeque(listOf(p.focus)); assertTrue(what, all.any { it.id == p.focus })
            while (open.isNotEmpty()) { val at = open.removeFirst(); if (seen.add(at)) for (k in listOf(Key.LEFT, Key.RIGHT, Key.UP, Key.DOWN)) open += all.next(at, k) }; assertEquals(what, emptySet<Id>(), all.map { it.id }.toSet() - seen); p.hint?.let { h -> assertTrue("$what: $h", all.any { it.id == h }) } }
        for (low in listOf(false, true)) for (page in Page.entries) for (area in Area.entries) for (tab in Tab.entries) for (state in listOf(State(World(HEROES, FILMS), Desk(page, 4, 2, 1, area, tab)), State(World(HEROES, FILMS), Desk(page, 1, 1, 0, area, tab)))) {
            val p = play(state, true, page.name); p.low = low; check(p, "$page $area $tab"); if (p.page == Page.FOYER) { p.press(Id(Btn.MOON)); check(p, "Menü") }; if (p.page == Page.COMIC && p.sheets > 1) { p.press(Id(Btn.MORE)); p.key(Key.UP); check(p, "$tab zweites Blatt") }
        }
        val p = play(FULL, true); p.press(Id(Btn.START)); p.press(Id(Btn.SHELF)); p.press(Id(Btn.REEL)); p.press(Id(Btn.WATCH)); p.key(Key.OK); assertTrue(p.paused); check(p, "Pause"); p.key(Key.OK); assertFalse(p.paused)
    }
    @Test fun theFirstKeyOnlyShowsTheFrame() { val p = play(FULL); assertFalse(p.keys); p.key(Key.LEFT); assertTrue(p.keys); assertEquals(Page.HELLO, p.page); p.key(Key.OK); assertEquals(Page.FOYER, p.page) }
    /** Wild gedrückt wie von ungeduldigen Kindern: Es gibt immer einen Rahmen, und nie geht etwas kaputt. */
    @Test fun wildKeysNeverBreakAnything() {
        val r = kotlin.random.Random(11); repeat(12) { round -> val p = play(if (round % 2 == 0) FULL else State(World(), Desk()), true)
            repeat(4000) { when (r.nextInt(12)) { 0 -> p.back(); in 1..4 -> p.key(Key.OK); else -> p.key(Key.entries[r.nextInt(4)]) }; if (r.nextInt(3) == 0) p.wait(1 + r.nextInt(40)); if (p.closed) return@repeat
                assertTrue("${p.page} ${p.focus}", p.page == Page.SHOW && !p.paused || p.spots().any { it.id == p.focus }); assertEquals(p.world, read(write(State(p.world, Desk())))!!.world) } }
    }

    // --- Zurück und Feierabend ---

    @Test fun backAlwaysTakesOneCalmStep() {
        val p = play(FULL); p.go(Btn.START); p.go(Btn.SHELF); p.go(Btn.REEL); p.go(Btn.WATCH); p.back(); assertTrue(p.paused); assertEquals(-1, ears.music); p.back(); assertEquals(Page.POSTER, p.page); p.back(); assertEquals(Page.FILMS, p.page); p.back(); assertEquals(Page.FOYER, p.page)
        p.back(); assertTrue(p.menu); p.back(); assertFalse("Zweimal schnell zurück führt nicht hinaus", p.menu || p.closed); p.go(Btn.MOON); p.go(Btn.FINISH); assertEquals(Page.NIGHT, p.page); p.back(); assertFalse(p.closed); p.wait(100); p.back(); assertTrue(p.closed)
    }
    private var time = Time.ENOUGH
    private fun evening(state: State = FULL) = Play(shelf.also { it.state = state }, ears, false, allowance = { time })
    @Test fun theLastEveningComesSoftly() {
        val p = evening(); p.go(Btn.START); p.go(Btn.WORKSHOP); p.wait(120); time = Time.SOON; p.wait(70); assertEquals(SOON_WORDS, p.words); assertTrue(SOON_WORDS in ears.said)
        time = Time.OVER; p.press(Id(Btn.SOUND)); p.press(Id(Btn.SOUND)); p.wait(70); assertTrue(p.ending); assertTrue("Es wird langsam dunkel", p.dark < .1f); var last = p.dark; repeat(FADE) { p.step(); assertTrue(p.dark - last < .02f); last = p.dark }
        p.wait(60 * 6); assertEquals(Page.NIGHT, p.page); assertTrue(p.over); assertEquals(NIGHT_WORDS, p.words); assertEquals(listOf(Btn.CLOSE), p.spots().map { it.id.key })
        time = Time.ENOUGH; p.morning(); assertFalse(p.over); p.go(Btn.WAKE); assertEquals(Page.FOYER, p.page); assertEquals(FULL.world, p.world)
    }
    /** Ein Film läuft immer zu Ende, auch wenn die Spielzeit dabei ausgeht. */
    @Test fun aFilmIsNeverCutOff() {
        val p = evening(); p.go(Btn.START); p.go(Btn.SHELF); p.go(Btn.REEL); time = Time.OVER; p.go(Btn.WATCH); var n = 0; while (p.page == Page.SHOW && n++ < 9000) p.step(); assertEquals(Page.POSTER, p.page); assertTrue(n > 1500); p.wait(200); assertEquals("Das Plakat darf man noch sehen", Page.POSTER, p.page); p.wait(FADE + 60 * 10); assertEquals(Page.NIGHT, p.page)
    }
    @Test fun enoughForToday() { val p = Play(shelf.also { it.state = FULL }, ears, false, over = true, allowance = { Time.OVER }); assertEquals(Page.NIGHT, p.page); p.greet(); assertEquals(ASLEEP_WORDS, ears.said.last()); p.key(Key.OK); p.wait(100); p.key(Key.OK); assertTrue(p.closed) }

    @Test fun silenceIsSilent() { val p = play(FULL); p.go(Btn.START); p.go(Btn.SOUND); ears.tones.clear(); ears.said.clear(); p.go(Btn.SHELF); p.go(Btn.REEL); p.go(Btn.WATCH); p.wait(900); assertTrue(ears.tones.isEmpty() && ears.said.isEmpty()); assertEquals(-1, ears.music); assertFalse(play().sound) }
    @Test fun reducedMotionTurnsNobodyRound() { val p = play(FULL, calm = true); p.go(Btn.START); p.go(Btn.WORKSHOP); p.go(Btn.HERO); p.go(Btn.EDIT); p.go(Btn.DICE); assertEquals(Mime.HOP, p.mime); p.go(Btn.DONE); p.go(Btn.STAR); assertFalse("Die Vorschau steht still", p.previewing) }
}
