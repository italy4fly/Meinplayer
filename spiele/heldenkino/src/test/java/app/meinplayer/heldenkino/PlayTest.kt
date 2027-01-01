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
        p.stroke(1, 1, true); p.lift(); p.wait(DAB); p.stroke(1, 1, true); p.lift(); assertEquals("Auf Gemaltem beginnt der Radierer", 0L, p.hero.drawing); p.stroke(-5, 99, true); p.lift()
        p.back(); assertEquals(Page.WORKSHOP, p.page)
    }

    private fun painter(drawing: Long) = play(State(World(listOf(HEROES[0].copy(emblem = Emblem.OWN, drawing = drawing))), Desk(Page.PAINT, 1)), resume = Page.PAINT.name)
    private fun Play.dab(col: Int, line: Int) { stroke(col, line, true); wait(5); lift() }
    /** Kinder tippen zum Radieren gern doppelt. Das Kästchen ist danach leer, und der Pfeil bringt es mit einem Schritt zurück. */
    @Test fun aDoubleDabIsOne() {
        for (start in listOf(cell(2, 3) or cell(1, 3), 0L)) for (gap in listOf(1, 8, DAB - 1)) { val p = painter(start); p.dab(2, 3); p.wait(gap); p.dab(2, 3); assertEquals("Nach $gap Schritten", start xor cell(2, 3), p.hero.drawing); p.go(Btn.UNDO); assertEquals(start, p.hero.drawing); assertFalse(p.undoable) }
        // Auch wenn der zweite Tipp ins Nachbarkästchen rutscht, malt er nicht weiter.
        val q = painter(cell(2, 3)); q.dab(2, 3); q.wait(8); q.stroke(2, 3, true); q.stroke(3, 3, false); q.lift(); assertEquals(0L, q.hero.drawing)
    }
    @Test fun theNextDabCountsAgain() {
        val one = cell(2, 3); val p = painter(one); p.dab(2, 3); p.wait(DAB); p.dab(2, 3); assertEquals("Später malt ein Tipp es wieder an", one, p.hero.drawing)
        p.wait(DAB); p.dab(2, 3); p.wait(3); p.dab(3, 3); assertEquals("Ein anderes Kästchen zählt sofort", cell(3, 3), p.hero.drawing)
        // Gleich nach dem Zurücknehmen und nach einem leeren Blatt ist jeder Tipp ein neuer.
        val q = painter(one); q.dab(2, 3); q.wait(3); q.go(Btn.UNDO); assertEquals(one, q.hero.drawing); q.wait(3); q.dab(2, 3); assertEquals(0L, q.hero.drawing); q.dab(1, 1); q.go(Btn.CLEAR); q.dab(1, 1); assertEquals(cell(1, 1), q.hero.drawing)
    }

    /** Mehrere Striche schnell hintereinander aus derselben Ecke malen alle, und jeder ist ein Schritt. Beim Radieren bleibt stehen, was nicht gemeint war. */
    @Test fun aFanFromOneCornerPaintsEveryStroke() {
        fun Play.line(vararg at: Pair<Int, Int>) { at.forEachIndexed { i, (c, l) -> stroke(c, l, i == 0) }; wait(3); lift(); wait(10) }
        val across = cell(0, 0) or cell(1, 0) or cell(2, 0) or cell(3, 0); val down = cell(0, 0) or cell(0, 1) or cell(0, 2) or cell(0, 3)
        val p = painter(0L); p.line(0 to 0, 1 to 0, 2 to 0, 3 to 0); assertEquals(across, p.hero.drawing); p.line(0 to 0, 0 to 1, 0 to 2, 0 to 3); assertEquals(across or down, p.hero.drawing)
        // Erst über Gemaltes, dann ins Freie: Auch das ist ein eigener Schritt.
        p.line(0 to 0, 1 to 0, 2 to 0, 3 to 0, 3 to 1); assertEquals(across or down or cell(3, 1), p.hero.drawing)
        p.go(Btn.UNDO); assertEquals(across or down, p.hero.drawing); p.go(Btn.UNDO); assertEquals(across, p.hero.drawing); p.go(Btn.UNDO); assertEquals(0L, p.hero.drawing); assertFalse(p.undoable)
        val q = painter(across or down); q.line(0 to 0); q.line(0 to 0, 1 to 0, 2 to 0, 3 to 0); assertEquals((across or down) and cell(0, 0).inv(), q.hero.drawing)
    }

    /** Ein Doppeltipp auf „Tauschen“ fragt einmal, und der nächste Tipp auf ein Bild tauscht. Das gilt mit dem Finger und mit der Fernbedienung. */
    @Test fun aDoublePressOnSwapAsksOnce() {
        for (gap in listOf(1, 10, DOUBLE - 1)) {
            val p = play(FULL, resume = Page.COMIC.name); val a = p.film!!.panels; ears.said.clear(); p.go(Btn.SWAP); p.wait(gap); p.go(Btn.SWAP); assertTrue("Nach $gap Schritten", p.swapping); assertEquals(listOf("Mit welchem Bild möchtest du tauschen?"), ears.said); p.go(Btn.PANEL, 2); assertEquals(listOf(a[2], a[1], a[0]), p.film!!.panels)
            val q = play(FULL, true, Page.COMIC.name); q.press(Id(Btn.SWAP)); q.wait(gap); q.key(Key.OK); assertTrue(q.swapping); assertEquals("Noch ist nichts getauscht", a, q.film!!.panels); q.key(Key.RIGHT); q.key(Key.OK); assertFalse(q.swapping); assertEquals("Nach einem Pfeil zählt OK sofort", listOf(a[2], a[1], a[0]), q.film!!.panels)
        }
        val p = play(FULL, resume = Page.COMIC.name); p.go(Btn.SWAP); p.wait(DOUBLE); p.go(Btn.SWAP); assertFalse("Später lässt ein Tipp das Tauschen wieder los", p.swapping); p.back(); assertEquals(Page.FOYER, p.page)
        val q = play(FULL, resume = Page.COMIC.name); q.go(Btn.SWAP); q.back(); q.go(Btn.SWAP); assertTrue("Nach Zurück zählt der Knopf sofort", q.swapping)
        val r = play(FULL, true, Page.COMIC.name); val a = r.film!!.panels; r.press(Id(Btn.SWAP)); r.wait(DOUBLE); r.key(Key.OK); assertEquals(listOf(a[1], a[0], a[2]), r.film!!.panels)
    }
    /** Wer einen Helden doppelt antippt, hat ihn danach dabei und nicht gleich wieder draussen. */
    @Test fun aDoublePressOnAHeroChoosesOnce() {
        for (tv in listOf(false, true)) { val p = play(State(World(HEROES, FILMS), Desk(Page.COMIC, 1, 1, tab = Tab.CAST)), tv, Page.COMIC.name)
            fun hit(n: Int) { if (tv) p.press(Id(Btn.OPTION, n)) else p.go(Btn.OPTION, n) }
            fun cast() = p.film!!.cast.map { it.id }
            val first = cast(); ears.said.clear()
            hit(0); p.wait(10); hit(0); assertEquals(first + 4, cast()); assertEquals(listOf("Auch ${HEROES[3].called} ist dabei."), ears.said); p.go(Btn.UNDO); assertEquals(first, cast()); hit(0); assertEquals("Gleich nach dem Zurücknehmen zählt er wieder", first + 4, cast())
            p.wait(DOUBLE); hit(0); assertEquals("Später nimmt ein Tipp ihn heraus", first, cast()); hit(1); assertEquals("Ein anderer zählt sofort", first + 3, cast()) }
    }
    /** Mit der Fernbedienung steht der Rahmen nach dem Reiter schon auf dem ersten Helden. Ein zweites OK schickt ihn nicht in die Pause. */
    @Test fun aDoublePressOnTheCastTabKeepsTheCast() {
        val p = play(State(World(HEROES, FILMS), Desk(Page.COMIC, 1, 1, tab = Tab.PLACE)), true, Page.COMIC.name); p.go(Btn.TAB, Tab.CAST.ordinal); p.go(Btn.OPTION, 0); val cast = p.film!!.cast; p.wait(DOUBLE); assertTrue(HEROES[3] in cast)
        p.press(Id(Btn.TAB, Tab.CAST.ordinal)); p.key(Key.OK); assertEquals("Auch gleich nach dem Finger", cast, p.film!!.cast)
        p.press(Id(Btn.TAB, Tab.CAST.ordinal)); assertEquals(Id(Btn.OPTION, 0), p.focus); p.wait(10); p.key(Key.OK); assertEquals(cast, p.film!!.cast); p.wait(DOUBLE); p.key(Key.OK); assertFalse("Später zählt es", HEROES[3] in p.film!!.cast)
    }
    /** Die Schere verschwindet beim dritten Bild. Der Rahmen steht danach auf dem offenen Bild, und ein zweites OK ändert nichts. */
    @Test fun afterTheScissorsTheFrameIsOnThePicture() {
        for (at in 0 until MOST) for (tab in Tab.entries) { val p = play(State(World(HEROES, FILMS), Desk(Page.COMIC, 1, 2, at, tab = tab)), true, Page.COMIC.name); p.press(Id(Btn.CUT)); assertEquals(Id(Btn.PANEL, p.panel), p.focus); assertEquals(minOf(at, 2), p.panel); val film = p.film; p.key(Key.OK); assertEquals(film, p.film); assertEquals(tab, p.tab); assertEquals(minOf(at, 2), p.panel); p.go(Btn.UNDO); assertEquals(FILMS[1].panels, p.film!!.panels) }
        val p = play(FULL.copy(desk = Desk(Page.COMIC, 1, 2)), resume = Page.COMIC.name); p.go(Btn.CUT); p.key(Key.LEFT); assertEquals("Auch wer danach zu den Tasten greift, findet ihn dort", Id(Btn.PANEL, 0), p.focus)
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
        p.go(Btn.TAB, Tab.CAST.ordinal); p.go(Btn.OPTION, 0); assertEquals(listOf(3, 4), p.film!!.cast.map { it.id }); p.wait(DOUBLE); p.go(Btn.OPTION, 0); p.go(Btn.OPTION, 1); assertEquals("Einer bleibt immer", listOf(3), p.film!!.cast.map { it.id })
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
        val p = play(FULL, true); p.press(Id(Btn.START)); p.press(Id(Btn.SHELF)); p.press(Id(Btn.REEL)); p.press(Id(Btn.WATCH)); p.wait(40); p.key(Key.OK); assertTrue(p.paused); check(p, "Pause"); p.key(Key.OK); assertFalse(p.paused)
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

    // --- Rückgängig ---

    /** Am Maltisch nimmt der Pfeil nur Striche zurück. Was vorher gewählt wurde, sieht man dort nicht, also bleibt es. */
    @Test fun undoAtTheTableOnlyTakesStrokes() {
        val p = play(); p.go(Btn.START); p.go(Btn.AREA, Area.CAPE.ordinal); p.pick(1); p.go(Btn.AREA, Area.HAIR.ordinal); p.pick(3); p.go(Btn.AREA, Area.EMBLEM.ordinal); p.pick(Emblem.OWN.ordinal); assertEquals(Page.PAINT, p.page); assertFalse("Noch ist nichts gemalt", p.undoable); val before = p.hero
        p.stroke(1, 1, true); p.lift(); assertTrue(p.undoable); repeat(6) { p.go(Btn.UNDO) }; assertEquals(before, p.hero); assertEquals(listOf(before), p.world.heroes); assertEquals(Page.PAINT, p.page); assertFalse(p.undoable)
        // Auch wer länger malt, als sich der Pfeil merkt, verliert nichts anderes.
        repeat(UNDO + 5) { p.stroke(it % HALF, it / HALF, true); p.lift() }; repeat(UNDO + 5) { p.go(Btn.UNDO) }; assertEquals(5, java.lang.Long.bitCount(p.hero.drawing)); assertEquals(before, p.hero.copy(drawing = 0)); assertFalse(p.undoable)
        p.go(Btn.CLEAR); p.go(Btn.UNDO); assertEquals(5, java.lang.Long.bitCount(p.hero.drawing)); p.go(Btn.DONE); assertFalse(p.undoable)
        // Zurück in der Werkstatt gelten die früheren Schritte wieder.
        val q = play(State(World(), Desk())); q.go(Btn.START); q.go(Btn.AREA, Area.CAPE.ordinal); q.pick(1); q.go(Btn.AREA, Area.EMBLEM.ordinal); q.pick(Emblem.OWN.ordinal); q.go(Btn.DONE); assertTrue(q.undoable); q.go(Btn.UNDO); assertEquals(Emblem.NONE, q.hero.emblem); assertEquals(Cape.entries[1], q.hero.cape); q.go(Btn.UNDO); assertTrue(q.world.heroes.isEmpty())
    }
    /** Jeder Griff im Comic lässt sich einzeln zurücknehmen, bis der Film wieder so daliegt, wie er anfing. */
    @Test fun undoInTheComicStepByStep() {
        val p = play(FULL); p.go(Btn.START); p.go(Btn.FILM); val seen = ArrayList<Film>()
        fun act(what: String, how: () -> Unit) { val old = p.film!!; how(); assertTrue("$what ändert den Film", old != p.film); seen += old }
        act("Ort") { p.go(Btn.TAB, Tab.PLACE.ordinal); p.pick(0) }; act("Tat") { p.go(Btn.TAB, Tab.DEED.ordinal); p.pick(Deed.PARTY.ordinal) }; act("Zweites Bild") { p.go(Btn.PANEL, 1); p.pick(0) }; act("Neues Bild") { p.go(Btn.NEW) }
        act("Tauschen") { p.go(Btn.SWAP); p.go(Btn.PANEL, 0) }; act("Wegnehmen") { p.go(Btn.CUT) }; act("Würfel") { p.go(Btn.DICE) }; act("Zweiter Held") { p.go(Btn.TAB, Tab.CAST.ordinal); p.go(Btn.OPTION, 0) }
        for (old in seen.reversed()) { assertTrue(p.undoable); p.go(Btn.UNDO); assertEquals(old, p.film) }
        assertFalse(p.undoable); assertEquals("Er steht noch nicht im Regal", FILMS, p.world.films); assertEquals(Page.COMIC, p.page)
    }
    /** Der Pfeil im Comic macht den Griff rückgängig, nicht das neue Kostüm. */
    @Test fun undoKeepsTodaysClothes() {
        val p = play(FULL); p.go(Btn.START); p.go(Btn.WORKSHOP); p.go(Btn.HERO, 1); assertEquals(3, p.hero.id); p.go(Btn.EDIT); p.go(Btn.OPTION, 4); val today = p.world.hero(3)!!; assertTrue(today != HEROES[2])
        p.go(Btn.HOME); p.go(Btn.SHELF); p.go(Btn.REEL, 0); p.go(Btn.EDIT); val before = p.film!!; assertEquals(today, before.lead); p.go(Btn.TAB, Tab.PLACE.ordinal); p.pick(0); p.go(Btn.UNDO); assertEquals(before, p.film); assertEquals("Im Regal bleibt der alte Film, wie er war", FILMS, p.world.films)
    }
    @Test fun fortyChangesThirtyStepsBack() {
        val p = play(FULL); p.go(Btn.START); p.go(Btn.WORKSHOP); p.go(Btn.HERO, 3); p.go(Btn.EDIT); val all = arrayListOf(p.hero); repeat(40) { p.go(Btn.COLOR, it % SKINS); assertTrue(p.hero != all.last()); all += p.hero }
        for (n in 1..UNDO) { assertTrue(p.undoable); p.go(Btn.UNDO); assertEquals(all[40 - n], p.hero) }; assertFalse("Dann ist der Pfeil grau", p.undoable); repeat(10) { p.go(Btn.UNDO) }; assertEquals(all[10], p.hero); assertEquals(all[10], p.world.heroes[0]); assertEquals(4, p.world.heroes.size)
    }
    @Test fun aFullShelfTakesNobodyBack() {
        val s = State(World(List(SPACE) { random(Hero.blank(it + 1), 1) }, List(SPACE) { FILMS[0].copy(id = it + 1) }, listOf(Hero.blank(SPACE + 1)), listOf(FILMS[1].copy(id = SPACE + 1))), Desk())
        for (page in listOf(Page.HEROES, Page.FILMS)) { val p = play(s, resume = page.name); p.go(Btn.UNDO); assertEquals("Alle Plätze sind besetzt.", ears.said.last()); assertEquals(s.world, p.world); assertTrue(p.undoable)
            // Sobald ein Platz frei ist, geht es.
            p.go(if (page == Page.HEROES) Btn.HERO else Btn.REEL); p.go(Btn.AWAY); p.go(Btn.UNDO); assertEquals("Zuerst kommt der letzte zurück", s.world, p.world) }
    }
    /** Eben weggelegt: Der Pfeil leuchtet, bis er gebraucht wurde oder das Kind weitergeht. */
    @Test fun theArrowGlowsAfterPuttingAway() {
        for (page in listOf(Page.HEROES, Page.FILMS)) { val p = play(FULL, resume = page.name); assertNull(p.hint); val one = if (page == Page.HEROES) Btn.HERO else Btn.REEL; p.go(one); p.go(Btn.AWAY); assertEquals(page, p.page); assertEquals(Id(Btn.UNDO), p.hint); p.go(Btn.UNDO); assertNull(p.hint)
            p.go(one); p.go(Btn.AWAY); p.go(Btn.HOME); p.go(if (page == Page.HEROES) Btn.WORKSHOP else Btn.SHELF); assertNull("Beim nächsten Besuch leuchtet nichts mehr", p.hint); assertTrue(p.undoable) }
    }

    // --- Foyer, Würfel, Kräfte ---

    private val unfinished = FILMS[0].copy(id = 3, shown = false)
    /** Je Stand: Was leuchtet, und wohin die drei Türen führen. */
    @Test fun theFoyerInFiveStates() {
        fun foyer(w: World) = play(State(w, Desk(Page.FOYER, 2)), resume = Page.FOYER.name).also { ears.said.clear() }
        val none = World(); val hero = World(HEROES); val open = World(HEROES, FILMS + unfinished); val shown = World(HEROES, FILMS); val alone = World(films = FILMS)
        for ((w, glow) in listOf(none to Id(Btn.WORKSHOP), hero to Id(Btn.FILM), open to null, shown to null, alone to Id(Btn.WORKSHOP))) assertEquals(glow, foyer(w).hint)
        for (w in listOf(none, alone)) { val p = foyer(w); p.go(Btn.WORKSHOP); assertEquals(Page.WORKSHOP, p.page); assertEquals("Hallo. Wie soll dein Held aussehen?", ears.said.last()); val q = foyer(w); q.go(Btn.FILM); assertEquals("Ohne Held kein Film", Page.WORKSHOP, q.page); assertEquals("Zuerst braucht es einen Helden.", ears.said.last()); assertEquals(w, q.world) }
        for (w in listOf(hero, open, shown)) { val p = foyer(w); p.go(Btn.WORKSHOP); assertEquals(Page.HEROES, p.page); assertEquals(listOf("Wen möchtest du sehen?"), ears.said) }
        for ((w, id) in listOf(hero to 1, open to 3, shown to 3)) { val p = foyer(w); p.go(Btn.FILM); assertEquals(Page.COMIC, p.page); assertEquals(id, p.film!!.id); assertEquals(if (w == open) unfinished else p.film!!.copy(cast = listOf(HEROES[1])), p.film); assertEquals(if (w == open) "Hier geht dein Film weiter." else "Eine neue Geschichte. Was passiert in deinem Film?", ears.said.last()) }
    }
    @Test fun theShelfInFiveStates() {
        for ((w, id) in listOf(World() to 0, World(HEROES) to 1, World(HEROES, FILMS + unfinished) to 4, World(HEROES, FILMS) to 3, World(films = FILMS) to 0)) {
            val p = play(State(w, Desk(Page.FOYER, 2)), resume = Page.FOYER.name); p.go(Btn.SHELF); assertEquals(Page.FILMS, p.page); assertEquals(if (w.films.isEmpty()) "Hier stehen bald deine Filme." else "Das sind deine Filme.", ears.said.last()); assertEquals(w.films.size, p.reels.size)
            p.go(Btn.NEW); if (id == 0) assertEquals(Page.WORKSHOP, p.page) else { assertEquals(Page.COMIC, p.page); assertEquals(id, p.film!!.id); assertEquals(listOf(HEROES[1]), p.film!!.cast) }; assertEquals("Erst ein Griff legt ihn ins Regal", w, p.world)
        }
    }
    /** Wer „Überraschung!“ hört, sieht auch eine, auch gleich nach dem Öffnen. */
    @Test fun theDiceAlwaysSurprises() {
        for (page in listOf(Page.WORKSHOP, Page.COMIC)) { shelf.state = State(World(HEROES, FILMS), Desk(page, 1, 1)); repeat(20) { n -> val p = play(resume = page.name); val before = if (page == Page.COMIC) p.shown else p.hero; p.go(Btn.DICE); assertTrue("$page, Öffnen $n", before != if (page == Page.COMIC) p.shown else p.hero); assertTrue(p.undoable) } }
        for (page in listOf(Page.WORKSHOP, Page.COMIC)) { val p = play(FULL, resume = page.name); repeat(300) { n -> val before = if (page == Page.COMIC) p.shown else p.hero; p.go(Btn.DICE); assertTrue("$page, Wurf $n", before != if (page == Page.COMIC) p.shown else p.hero) } }
    }
    @Test fun theMusicFitsTheLight() { for ((light, music) in listOf(Light.DAY to 0, Light.EVENING to 1, Light.NIGHT to 1, Light.RAIN to 0)) { val f = FILMS[0].let { it.copy(panels = listOf(it.panels[0].copy(light = light)) + it.panels.drop(1)) }; val p = play(State(World(HEROES, listOf(f)), Desk(Page.POSTER, 1, 1)), resume = Page.POSTER.name); assertEquals(-1, ears.music); p.go(Btn.WATCH); assertEquals("$light", music, ears.music); p.pause(); assertEquals(-1, ears.music); p.go(Btn.GO_ON); assertEquals(music, ears.music); p.pause(); p.go(Btn.STOP); assertEquals(-1, ears.music) } }

    @Test fun everyPowerShowsItself() {
        for (w in Power.entries) { val p = play(State(World(HEROES, FILMS), Desk(Page.WORKSHOP, 1, 1, area = Area.POWER)), resume = Page.WORKSHOP.name)
            fun once(what: String, how: () -> Unit) { ears.tones.clear(); ears.said.clear(); how(); assertEquals("$w $what", Mime.POWER, p.mime); p.wait(Mime.POWER.ticks - 1); assertEquals(Mime.POWER, p.mime); p.wait(5); assertEquals(Mime.IDLE, p.mime); assertEquals("$w $what", listOf(power(w)), ears.tones); assertEquals("$w $what", listOf(w.spoken), ears.said) }
            once("gewählt") { p.go(Btn.OPTION, w.ordinal) }; p.go(Btn.DONE); assertEquals(Page.CARD, p.page); assertEquals("Das ist ${p.hero.called}! Bereit für einen Film?", ears.said.last()); p.wait(400); once("auf der Karte") { p.go(Btn.PREVIEW) } }
        assertEquals(6, Power.entries.map(::power).toSet().size)
    }
    @Test fun thePowerSoundsOnceInTheFilm() {
        for (w in Power.entries) for (d in Deed.entries) { val tones = ArrayList<Tone>(); val s = Show(Film(1, listOf(HEROES[0].copy(power = w)), listOf(Panel(deed = d), Panel(), Panel())), { }, { tones += it }); var n = 0; while (s.act != Act.DONE && n++ < 9000) s.step(); assertEquals(Act.DONE, s.act)
            // Wind weht auch beim Fliegen und wenn der Kuddelmuddel kommt.
            if (w != Power.WIND || d != Deed.FLY && d != Deed.MUDDLE) assertEquals("$w $d", if (d in setOf(Deed.SEARCH, Deed.RESCUE, Deed.POWER)) 1 else 0, tones.count { it == power(w) }) }
    }

    // --- Kommen, gehen, Ton ---

    @Test fun theGreetingNamesTheLastHero() {
        val p = play(FULL); p.go(Btn.START); p.go(Btn.WORKSHOP); p.go(Btn.HERO, 2); assertEquals(2, p.hero.id); p.go(Btn.EDIT); p.go(Btn.OPTION, 0); p.go(Btn.HOME); p.go(Btn.MOON); assertEquals("Weiterspielen, oder fertig für heute?", ears.said.last()); p.go(Btn.FINISH); assertEquals("Fertig für heute. Der Vorhang geht zu. Gute Nacht.", ears.said.last())
        val q = play(); q.greet(); assertEquals("Willkommen zurück im Heldenkino. ${HEROES[1].called} wartet schon auf dich.", ears.said.last()); q.go(Btn.START); assertEquals(Page.FOYER, q.page); assertEquals(p.hero, q.hero); assertEquals("Was machen wir heute?", ears.said.last())
    }
    @Test fun goodNightAndBackAgain() {
        val p = play(FULL); p.back(); assertEquals(Page.NIGHT, p.page); p.back(); assertFalse("Zweimal schnell zurück führt nicht hinaus", p.closed); p.wait(100); p.go(Btn.WAKE); assertEquals(Page.FOYER, p.page); assertEquals("Guten Morgen.", ears.said.last()); assertEquals(FULL.world, p.world)
        p.go(Btn.MOON); p.go(Btn.FINISH); p.go(Btn.CLOSE); assertFalse(p.closed); p.wait(100); p.go(Btn.CLOSE); assertTrue(p.closed)
    }
    @Test fun theSoundComesBackOnEveryPage() {
        val all = HashSet<Page>()
        for (page in Page.entries) { val p = play(FULL, resume = page.name); if (p.spots().none { it.id.key == Btn.SOUND }) continue; all += p.page; assertTrue(p.sound); p.go(Btn.SOUND); ears.tones.clear(); ears.said.clear(); p.press(p.spots().first { it.id.key != Btn.SOUND }.id); assertTrue("$page ist still", ears.tones.isEmpty() && ears.said.isEmpty())
            val q = play(FULL, resume = page.name); assertFalse("$page: Es bleibt still", q.sound); q.go(Btn.SOUND); assertEquals("$page", listOf(Tone.POP), ears.tones); assertEquals("$page", listOf("Der Ton ist an."), ears.said); assertTrue(play(FULL).sound) }
        assertEquals(8, all.size)
    }
    /** Wer am Feierabend noch malt, malt fertig: Dunkel wird es erst, wenn der Finger zwanzig Sekunden stillliegt. */
    @Test fun theEveningWaitsForThePainter() {
        val p = evening(); p.go(Btn.START); p.go(Btn.WORKSHOP); p.go(Btn.HERO, 3); p.go(Btn.EDIT); p.go(Btn.AREA, Area.EMBLEM.ordinal); p.pick(Emblem.OWN.ordinal); time = Time.OVER; p.wait(70); p.stroke(0, 0, true)
        for (n in 1..FADE / 60 + 20) { p.wait(60); p.stroke(n % HALF, n / HALF % LINES, false); assertEquals(Page.PAINT, p.page) }; assertTrue(p.ending); val drawn = p.hero.drawing; assertTrue(java.lang.Long.bitCount(drawn) > 20)
        p.wait(60 * 19); assertEquals(Page.PAINT, p.page); p.wait(60 * 2); assertEquals(Page.NIGHT, p.page); assertEquals(drawn, shelf.state!!.world.hero(1)!!.drawing)
    }
    /** Ein Anruf mitten im Strich: Was gemalt ist, ist schon im Regal. */
    @Test fun aStrokeCutShortIsKept() {
        val p = play(FULL); p.go(Btn.START); p.go(Btn.WORKSHOP); p.go(Btn.HERO, 3); p.go(Btn.EDIT); p.go(Btn.AREA, Area.EMBLEM.ordinal); p.pick(Emblem.OWN.ordinal); p.stroke(1, 1, true); p.stroke(2, 1, false); p.stroke(3, 1, false); p.hidden()
        val q = play(resume = Page.PAINT.name); assertEquals(Page.PAINT, q.page); assertEquals(p.hero, q.hero); assertEquals(3, java.lang.Long.bitCount(q.hero.drawing)); p.stroke(4, 1, false); p.lift(); assertEquals(4, java.lang.Long.bitCount(shelf.state!!.world.hero(1)!!.drawing))
    }

    // --- Vorschau und Tauschen ---

    @Test fun thePreviewPlaysOnce() {
        for (calm in listOf(false, true)) { val p = play(FULL, resume = Page.COMIC.name, calm = calm); assertFalse("Beim Öffnen steht das Bild", p.previewing); p.go(Btn.PREVIEW); assertEquals(!calm, p.previewing); p.wait(400); assertEquals(!calm, p.previewing); p.wait(150); assertFalse(p.previewing); p.wait(2000); assertFalse("Es fängt nicht von selbst wieder an", p.previewing)
            p.go(Btn.TAB, Tab.PLACE.ordinal); p.pick(4); assertEquals(!calm, p.previewing); p.go(Btn.PANEL, 1); assertFalse(p.previewing) }
    }
    /** „Tauschen“ und dann doch etwas anderes: Der Tausch wartet, und kein Bild geht verloren. */
    @Test fun aSwapLeftOpenLosesNoPicture() {
        val p = play(FULL, resume = Page.COMIC.name); p.go(Btn.SWAP); p.go(Btn.TAB, Tab.DEED.ordinal); p.go(Btn.OPTION, Deed.MEET.ordinal); val a = p.film!!.panels; assertEquals(Deed.MEET, a[0].deed); assertTrue(p.swapping); p.go(Btn.PANEL, 2); assertFalse(p.swapping); assertEquals(listOf(a[2], a[1], a[0]), p.film!!.panels); assertEquals(2, p.panel); p.go(Btn.UNDO); assertEquals(a, p.film!!.panels)
        for (k in listOf(Btn.CUT, Btn.NEW, Btn.DICE, Btn.HOME)) { val q = play(State(World(HEROES, FILMS), Desk(Page.COMIC, 1, 2)), resume = Page.COMIC.name); q.go(Btn.SWAP); if (k == Btn.NEW) q.go(Btn.CUT); if (q.spots().any { it.id.key == k }) q.go(k); val size = q.film!!.panels.size; assertTrue(size in FEWEST..MOST); if (q.page == Page.COMIC) { q.go(Btn.PANEL, 1); assertEquals("$k", size, q.film!!.panels.size) } else { q.go(Btn.SHELF); q.go(Btn.REEL); q.go(Btn.EDIT); assertFalse("Nach dem Foyer ist nichts mehr offen", q.swapping) } }
    }
}
