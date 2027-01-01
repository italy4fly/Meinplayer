package app.meinplayer.inselretter

import app.meinplayer.spiel.Key
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

/** Was ungeduldige Kinder gefunden hätten. */
class ReviewTest {
    private val shelf = FakeShelf(); private val ears = FakeEars()
    private fun play(state: State? = FULL, tv: Boolean = false) = Play(shelf.also { it.state = state }, ears, false, tv = tv)
    private fun Play.go(k: Btn, n: Int = 0) { assertTrue("$k $n fehlt auf $page $mode", spots().any { it.id == Id(k, n) }); tap(Id(k, n)) }
    private fun Play.lay(vararg g: Go) = g.forEach { if (it == Go.TAKE) go(Btn.TAKE) else go(Btn.ARROW, it.ordinal) }
    private fun Play.wait(n: Int) = repeat(n) { step() }
    private fun Play.finish() { var n = 0; while (mode == Mode.DRIVE && n++ < 20000) step(); assertTrue(mode != Mode.DRIVE) }
    private fun Play.mission(m: Int) { while (page != Page.HOME) { if (page == Page.HELLO) go(Btn.START) else go(Btn.HOME) }; go(Btn.SEA); while (m !in onChart) go(Btn.NEXT); go(Btn.MISSION, m) }
    private val R = Go.RIGHT

    /** Eine angefangene Insel ohne Tier oder ohne Weg liegt schon im Regal. Von dort führte „Spielen“ auf eine Karte, auf der nichts mehr ging. */
    @Test fun anUnfinishedIsleLeadsToTheBuilder() {
        val shut = Isle.draw(Land.MEADOW, "S#.R#T..\nTTTTTTTT", Friend(Beast.LAMB, cell(4, 0))).let { it.copy(cells = it.cells.padEnd(CELLS, '.')) }
        for ((isle, next) in listOf(FRESH to Btn.CELL, shut to Btn.MEND)) for (tv in listOf(false, true)) {
            val p = play(State(World(listOf(Own(1, isle)))), tv); p.press(Id(Btn.START)); p.press(Id(Btn.SHELF)); p.press(Id(Btn.ISLE)); assertEquals(Page.CARD, p.page); p.press(Id(Btn.PLAY)); assertEquals(Page.BUILD, p.page)
            if (next == Btn.MEND) { assertEquals(Id(Btn.MEND), p.hint); p.press(Id(Btn.MEND)) } else { assertEquals(Paint.BEAST, p.brush); if (tv) { assertEquals(Btn.CELL, p.focus.key); p.wait(20); p.key(Key.OK) } else { p.stroke(cell(5, 2), true); p.lift() } }
            p.press(Id(Btn.PLAY)); assertEquals(Page.MAP, p.page)
        }
        // Und ein alter Spielstand, dessen Tier nicht mehr lesbar ist, landet zu Hause statt auf einer leeren Karte.
        val q = play(State(World(listOf(Own(1, FRESH))), Desk(Page.MAP, 0, 1), Trip(-1, listOf(Helper.OWL), listOf(listOf(Tile(R)))))); q.go(Btn.START); assertEquals(Page.HOME, q.page)
    }
    /** Der Strich beginnt oft auf einem Feld, das schon so aussieht. */
    @Test fun everyStrokeCanBeTakenBack() {
        val p = play(); p.go(Btn.START); p.go(Btn.SHELF); p.go(Btn.NEW); val before = p.own.isle; p.stroke(cell(5, 2), true); p.stroke(cell(6, 2), false); p.stroke(cell(7, 2), false); p.lift(); assertEquals(Ground.LAND, p.own.isle.grounds[cell(7, 2)]); assertTrue(p.undoable); p.go(Btn.UNDO); assertEquals(before, p.own.isle)
    }
    /** Ein Hügel oder Nebel darf den Hinweis nie zum Rechnen ohne Ende bringen: Er rechnet, während das Kind wartet. */
    @Test(timeout = 60_000) fun hintsAreQuickOnTheWildestIsle() {
        for ((g, h) in listOf('E' to Helper.BADGER, 'F' to Helper.OWL, 'R' to Helper.IBEX)) {
            val c = CharArray(CELLS) { g }; c[0] = 'S'; c[cell(3, 0)] = 'A'; c[cell(0, 4)] = 'H'; for (x in listOf(cell(7, 4), cell(7, 0), cell(2, 4))) c[x] = '#'
            val i = Isle(String(c), listOf(Friend(Beast.LAMB, cell(7, 4), Wish.APPLE, 3), Friend(Beast.PIG, cell(7, 0), Wish.APPLE, 3), Friend(Beast.MOUSE, cell(2, 4), Wish.HOME, 1, cell(0, 4)))).tidy(); assertEquals(3, i.friends.size)
            i.solve(listOf(h), true); val t = System.nanoTime(); val way = i.solve(listOf(h), true); val ms = (System.nanoTime() - t) / 1_000_000; println("Hinweis für $h: $ms ms"); assertNotNull(way); assertEquals(End.DONE, i.drive(listOf(h), listOf(way!!.map { it.second })).end); assertTrue("$ms ms", ms < 1500)
        }
    }
    /** Auch wenn zwei Helfer gewählt sind, mit denen es nicht geht, steht das schnell fest. */
    @Test(timeout = 60_000) fun hintsAreQuickForEveryPair() {
        var worst = 0L; var which = ""
        for (m in MISSIONS.filter { it.best.size == 2 }) for (a in Helper.entries) for (b in Helper.entries) if (a != b) { val t = System.nanoTime(); m.isle.solve(listOf(a, b), true); val ms = (System.nanoTime() - t) / 1_000_000; if (ms > worst) { worst = ms; which = "$a $b ${m.say}" } }
        println("Hinweis zu zweit: $worst ms $which"); assertTrue("$worst ms $which", worst < 1500)
    }
    /** Egal, was vorher lag und wer gewählt war: Wer dem folgt, was leuchtet, kommt an, auch ohne Stimme. */
    @Test fun theLightAloneAlwaysArrives() {
        for (m in listOf(0, 5, 11, 14, 20, 23, 25, 26, 27, 28, 29)) for (seed in 1..12) {
            val r = Random(seed * 100 + m); val p = play(); p.mission(m); val all = Helper.entries.shuffled(r); if (p.trip!!.crew.size == 2) { p.go(Btn.HELPER, p.trip!!.crew[r.nextInt(2)].ordinal) }; p.go(Btn.HELPER, all[0].ordinal); if (r.nextBoolean()) p.go(Btn.HELPER, all[1].ordinal); p.go(Btn.CHECK)
            for (f in p.trip!!.crew.indices.shuffled(r)) { if (p.trip!!.crew.size > 1) p.go(Btn.FACE, f); if (r.nextInt(3) > 0) repeat(r.nextInt(7)) { p.lay(Go.entries[r.nextInt(4)]) } }; if (r.nextBoolean()) { p.go(Btn.GO); p.finish() }
            var n = 0; while (p.mode != Mode.JOY && n++ < 260) { if (p.mode == Mode.PLAN) { if (p.band.isNotEmpty() && r.nextInt(3) == 0) p.go(Btn.SLOT, r.nextInt(p.band.size)); p.go(Btn.HINT) }; val t = p.hint!!; p.go(t.key, t.n); if (p.mode == Mode.DRIVE) p.finish() }
            assertEquals("Einsatz ${m + 1}, Kind $seed, ${p.trip}", Mode.JOY, p.mode)
        }
    }
    /** Der Pfeil zurück und das Anhalten werfen den Wagen nicht bis zum Hafen zurück. */
    @Test fun theCarStaysWhereItGot() {
        val p = play(); p.mission(4); p.go(Btn.CHECK); p.lay(R, Go.UP); p.go(Btn.GO); p.finish(); val here = p.scene!!.at[0]; assertEquals(cell(2, 1), here)
        p.lay(Go.LEFT); p.go(Btn.UNDO); assertEquals("Nur die Kachel ist weg", here, p.scene!!.at[0]); assertEquals(2, p.trip!!.plans[0].size)
        p.lay(R, R); p.go(Btn.GO); p.wait(60); p.go(Btn.STOP); assertEquals("Angehalten wird, wo die Fahrt begann", here, p.scene!!.at[0]); p.go(Btn.UNDO); p.go(Btn.UNDO); p.go(Btn.UNDO); assertEquals(cell(1, 2), p.scene!!.at[0])
    }
    @Test fun anotherHelperIsOneStepBack() {
        val p = play(); p.mission(3); p.go(Btn.HELPER, Helper.OWL.ordinal); p.go(Btn.CHECK); p.lay(R, R); p.go(Btn.CREW); for (h in listOf(Helper.OTTER, Helper.IBEX)) p.go(Btn.HELPER, h.ordinal); p.go(Btn.CHECK)
        p.go(Btn.UNDO); assertEquals(listOf(Helper.OWL), p.trip!!.crew); assertEquals("Die Kacheln bleiben liegen", 2, p.trip!!.plans[0].size); p.go(Btn.UNDO); assertEquals(listOf(Tile(R)), p.trip!!.plans[0])
    }
    /** Auf dem Fernseher drückt manches Kind ununterbrochen auf OK. Die Freude sieht es trotzdem. */
    @Test fun hammeringOkDoesNotSkipTheJoy() {
        val p = play(null, tv = true); p.key(Key.OK); assertEquals(Mode.CREW, p.mode); p.press(Id(Btn.CHECK)); p.key(Key.OK); assertTrue("Das zweite OK galt noch der Wahl", p.trip!!.plans[0].isEmpty()); p.wait(20); p.key(Key.OK); p.key(Key.OK); p.press(Id(Btn.GO)); p.finish()
        assertEquals(Mode.JOY, p.mode); repeat(5) { p.key(Key.OK); p.wait(5) }; assertEquals(0, p.trip!!.from); assertEquals(Mode.JOY, p.mode); p.wait(30); p.key(Key.OK); assertEquals(1, p.trip!!.from)
    }
    @Test fun theFirstRescueIsShownStepByStep() { val p = play(null); p.go(Btn.START); p.go(Btn.CHECK); var n = 0; while (p.mode != Mode.JOY && n++ < 9) { val h = p.hint!!; p.go(h.key, h.n); if (p.mode == Mode.DRIVE) p.finish() }; assertEquals("Zwei Pfeile und los", 3, n) }
    @Test fun afterTheLastIsleTheChartIsFresh() {
        val p = play(); p.mission(29); p.go(Btn.CHECK); for ((w, t) in p.isle!!.solve(p.trip!!.crew, true)!!) { if (p.trip!!.active != w) p.go(Btn.FACE, w); p.lay(t.go); repeat(t.n - 1) { p.go(Btn.TIMES) } }; p.go(Btn.GO); p.finish(); assertEquals(Mode.JOY, p.mode); p.go(Btn.ONWARD)
        assertEquals("Weiter geht es dort, wo noch niemand war", p.upNext!! / PER_CHART, p.chart); assertNull(p.trip)
    }
    @Test fun theShelfOpensWhereTheIsleStands() { val p = play(State(World(List(14) { Own(it + 1, FRESH) }))); p.go(Btn.START); p.go(Btn.SHELF); p.go(Btn.MORE); p.go(Btn.ISLE, 7); p.go(Btn.HOME); assertEquals(1, p.sheet); assertEquals(Id(Btn.ISLE, 7), p.focus) }

    /** Alle Sätze, die sich auf eigenen Inseln ergeben können. */
    @Test fun sentencesForEveryIsle() {
        fun i(vararg f: Friend) = Isle(FRESH.cells, f.toList())
        val lamb = Friend(Beast.LAMB, 20)
        assertEquals("Das Lamm möchte Besuch.", i(lamb, lamb.copy(cell = 21)).story()); assertEquals("Alle freuen sich. Danke, Tamo.", i(lamb, lamb.copy(cell = 21)).thanks(listOf(Helper.OTTER)))
        assertEquals("Das Lamm freut sich. Auch die Maus freut sich. Auch der kleine Fuchs freut sich. Danke, Tamo.", i(lamb, Friend(Beast.MOUSE, 21), Friend(Beast.FOX, 22)).thanks(listOf(Helper.OTTER)))
    }

    /** Eine Kachel ist angetippt, und dann hilft der Hinweis: Er meint immer den ganzen Weg und nie diese eine Kachel. */
    private fun picked(tv: Boolean) {
        for ((m, tiles) in listOf(0 to listOf(R), 4 to listOf(Go.UP, R))) {
            val p = play(tv = tv)
            fun act(k: Btn, n: Int = 0) = if (tv) p.press(Id(k, n)) else p.go(k, n)
            p.press(Id(Btn.START)); p.press(Id(Btn.SEA)); p.press(Id(Btn.MISSION, m)); act(Btn.CHECK); for (g in tiles) act(Btn.ARROW, g.ordinal); act(Btn.SLOT, 0); assertEquals(0, p.picked)
            var n = 0; while (p.mode != Mode.JOY && n++ < 5 + 8 * m) { val before = p.trip!!.plans[0].sumOf { it.n }; act(Btn.HINT); val t = p.hint!!; act(t.key, t.n); if (p.mode == Mode.DRIVE) p.finish() else assertTrue("Einsatz ${m + 1}: der Weg wächst mit jedem Schritt", p.trip!!.plans[0].sumOf { it.n } == before + 1) }
            assertEquals("Einsatz ${m + 1}, ${p.trip}", Mode.JOY, p.mode)
        }
    }
    @Test fun aPickedTileNeverBlocksTheHint() = picked(false)
    @Test fun aPickedTileNeverBlocksTheHintOnTelevision() = picked(true)
    /** Wer die Fahrt mit der OK-Taste beginnt und weiterdrückt, will nicht anhalten. */
    @Test fun hammeringOkStillArrives() {
        for (every in listOf(5, 20, 30, 45)) for (m in listOf(0, 18)) {
            val p = play(tv = true); p.press(Id(Btn.START)); p.press(Id(Btn.SEA)); while (m !in p.onChart) p.press(Id(Btn.NEXT)); p.press(Id(Btn.MISSION, m)); p.press(Id(Btn.CHECK)); repeat(if (m == 0) 2 else 7) { p.press(Id(Btn.ARROW, R.ordinal)) }; p.press(Id(Btn.GO)); assertEquals(Mode.DRIVE, p.mode)
            var glad = false; for (n in 0 until 3600) { p.step(); if (p.mode == Mode.JOY) glad = true; if (glad) break; if (n % every == 0) p.key(Key.OK) }; assertTrue("OK alle $every Schritte in Einsatz ${m + 1}", glad)
        }
    }
    @Test fun oneSingleOkStops() {
        val p = play(tv = true); p.press(Id(Btn.START)); p.press(Id(Btn.SEA)); while (18 !in p.onChart) p.press(Id(Btn.NEXT)); p.press(Id(Btn.MISSION, 18)); p.press(Id(Btn.CHECK)); repeat(7) { p.press(Id(Btn.ARROW, R.ordinal)) }; var n = 0; while (p.focus.key != Btn.GO && n++ < 5) p.key(Key.DOWN); assertEquals(Btn.GO, p.focus.key); p.wait(20)
        p.key(Key.OK); assertEquals(Mode.DRIVE, p.mode); assertEquals(Btn.STOP, p.focus.key); p.wait(61); p.key(Key.OK); assertEquals(Mode.PLAN, p.mode); p.wait(61); p.key(Key.OK); assertEquals(Mode.DRIVE, p.mode); p.wait(45); p.back(); assertEquals("Die Zurück-Taste hält immer an", Mode.PLAN, p.mode)
    }
}
