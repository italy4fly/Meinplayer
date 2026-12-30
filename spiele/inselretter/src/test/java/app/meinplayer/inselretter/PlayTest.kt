package app.meinplayer.inselretter

import app.meinplayer.spiel.Key
import app.meinplayer.spiel.Time
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

/** Das ganze Spiel ohne Bild: so, wie Kinder es benutzen, und so, wie sie es sonst noch benutzen. */
class PlayTest {
    private val shelf = FakeShelf(); private val ears = FakeEars(); private var time = Time.ENOUGH
    private fun play(state: State? = null, tv: Boolean = false, resume: String? = null) = Play(shelf.also { it.state = state }, ears, false, resume, tv, { time })
    private fun Play.go(k: Btn, n: Int = 0) { assertTrue("$k $n fehlt auf $page $mode", spots().any { it.id == Id(k, n) }); tap(Id(k, n)) }
    private fun Play.wait(n: Int) = repeat(n) { step() }
    private fun Play.lay(vararg g: Go) = g.forEach { if (it == Go.TAKE) go(Btn.TAKE) else go(Btn.ARROW, it.ordinal) }
    private fun Play.finish() { var n = 0; while (mode == Mode.DRIVE && n++ < 20000) step(); assertTrue(mode != Mode.DRIVE) }
    private fun Play.mission(m: Int) { while (page != Page.HOME) { if (page == Page.HELLO) go(Btn.START) else go(Btn.HOME) }; go(Btn.SEA); while (m !in onChart) go(Btn.NEXT); go(Btn.MISSION, m) }
    private val R = Go.RIGHT

    @Test fun theVeryFirstRescue() {
        val p = play(); p.go(Btn.START); assertEquals(Page.MAP, p.page); assertEquals(Mode.CREW, p.mode); assertEquals(0, p.trip!!.from); p.go(Btn.HELPER, Helper.OWL.ordinal); p.go(Btn.CHECK)
        assertEquals("Beim ersten Mal zeigt das Spiel den ersten Pfeil", Id(Btn.ARROW, R.ordinal), p.hint); p.lay(R); p.go(Btn.GO); p.finish(); assertEquals(Mode.PLAN, p.mode); assertEquals("Der Helfer bleibt, wo der Weg aufhört", cell(3, 2), p.scene!!.at[0])
        p.lay(R); p.go(Btn.GO); assertEquals("Gefahren wird nur das neue Stück", cell(3, 2), p.scene!!.at[0]); p.finish(); assertEquals(Mode.JOY, p.mode); assertEquals(listOf(0), p.world.done); assertEquals("Das Lamm freut sich. Danke, Nelja.", ears.said.last())
        p.go(Btn.ONWARD); assertEquals(1, p.trip!!.from); assertEquals(listOf(Helper.OWL), p.trip!!.crew)
    }
    @Test fun aRockIsNoMistake() {
        val p = play(FULL); p.mission(12); p.go(Btn.HELPER, 0); p.go(Btn.CHECK); p.lay(R, R, R); p.go(Btn.GO); p.finish()
        assertEquals(End.WALL, p.stopped!!.end); assertEquals(listOf(Tile(R)), p.trip!!.plans[0]); assertEquals("Der Rest liegt blass daneben", 2, p.trip!!.rest.size); assertEquals(cell(2, 2), p.scene!!.at[0]); assertTrue("Felsen" in ears.said.last())
        p.lay(Go.UP); assertTrue(p.trip!!.rest.isEmpty()); assertEquals("Weiter geht es genau hier", cell(2, 2), p.scene!!.at[0]); p.go(Btn.UNDO); p.go(Btn.HINT); assertEquals("Der Otter kommt hier nicht hinüber, also zeigt der Hinweis die Helfer", Btn.CREW, p.hint!!.key); assertTrue("Jorin" in ears.said.last())
        p.go(Btn.CREW); p.go(Btn.HELPER, Helper.IBEX.ordinal); p.go(Btn.CHECK); assertEquals("Mit einem neuen Helfer geht es am Hafen los", cell(1, 2), p.scene!!.at[0])
    }
    /** Jeder Einsatz ist allein mit dem Hinweis zu schaffen: Wer immer drückt, was leuchtet, kommt an. */
    @Test fun followingTheHintsAlwaysArrives() {
        for (m in MISSIONS.indices) for (h in listOf(Helper.OTTER, Helper.OWL)) {
            val p = play(FULL); p.mission(m); if (p.trip!!.crew.size == 1) p.go(Btn.HELPER, h.ordinal); p.go(Btn.CHECK); var n = 0
            while (p.mode != Mode.JOY && n++ < 160) { p.go(Btn.HINT); val t = p.hint!!; p.go(t.key, t.n); if (p.mode == Mode.CREW) { p.go(Btn.HELPER, MISSIONS[m].best.first { it !in p.trip!!.crew }.ordinal); p.go(Btn.CHECK) }; if (p.mode == Mode.DRIVE) p.finish() }
            assertEquals("Einsatz ${m + 1} mit $h nach $n Schritten", Mode.JOY, p.mode)
        }
    }
    @Test fun tilesCanBeSwappedTakenAwayAndCounted() {
        val p = play(FULL); p.mission(18); p.go(Btn.CHECK); p.lay(R, Go.UP); p.go(Btn.SLOT, 0); assertEquals(0, p.picked); p.lay(Go.DOWN); assertEquals(listOf(Go.DOWN, Go.UP), p.trip!!.plans[0].map { it.go }); p.go(Btn.TIMES); assertEquals(2, p.trip!!.plans[0][1].n); assertEquals("Zweimal.", ears.said.last())
        repeat(4) { p.go(Btn.TIMES) }; assertEquals("Nach fünf kommt wieder eins", 1, p.trip!!.plans[0][1].n); p.go(Btn.ERASE); assertEquals(1, p.trip!!.plans[0].size); repeat(9) { p.go(Btn.UNDO) }; assertTrue(p.trip!!.plans[0].isEmpty())
    }
    /** Kein Weg ist zu lang: Ist das Band voll und gefahren, rollt es weiter. */
    @Test fun aFullBeltRollsOn() {
        val p = play(FULL); p.mission(0); p.go(Btn.CHECK); repeat(5) { p.lay(Go.UP, Go.DOWN) }; p.lay(R); assertEquals(SLOTS, p.trip!!.plans[0].size); assertEquals(Btn.GO, p.hint!!.key); p.go(Btn.GO); p.finish(); p.lay(R, R); assertEquals(2, p.trip!!.plans[0].size); assertEquals(SLOTS, p.trip!!.past[0].size); p.go(Btn.GO); assertTrue(p.tour!!.beats.size - p.beat <= 4); p.finish(); assertEquals(Mode.JOY, p.mode)
    }
    @Test fun aFingerDrawsTheWay() {
        val p = play(FULL); p.mission(0); p.go(Btn.CHECK); p.trail(cell(2, 2), true); p.trail(cell(3, 2), false); p.trail(cell(3, 1), false); assertEquals(listOf(R, Go.UP), p.trip!!.plans[0].map { it.go }); p.trail(cell(3, 2), false); assertEquals("Zurück nimmt ihn wieder weg", listOf(R), p.trip!!.plans[0].map { it.go }); p.trail(cell(4, 2), false); p.go(Btn.GO); p.finish(); assertEquals(Mode.JOY, p.mode)
    }
    @Test fun twoTakeTurns() {
        val p = play(FULL); p.mission(26); p.go(Btn.CHECK); val all = p.isle!!.solve(p.trip!!.crew, true)!!; for ((w, t) in all.filter { it.first == 0 }) { p.lay(t.go); repeat(t.n - 1) { p.go(Btn.TIMES) } }; p.go(Btn.GO); p.finish(); assertEquals("Jetzt ist der andere dran", 1, p.trip!!.active); assertEquals("Jetzt ist Jorin dran.", ears.said.last())
        for ((w, t) in all.filter { it.first == 1 }) { p.lay(t.go); repeat(t.n - 1) { p.go(Btn.TIMES) } }; p.go(Btn.GO); assertEquals("Der erste fährt nicht noch einmal", 1, p.tour!!.beats[p.beat].who); p.finish(); assertEquals(Mode.JOY, p.mode)
    }

    @Test fun nextTimeExactlyHere() {
        val p = play(FULL); p.mission(20); p.go(Btn.CHECK); p.lay(Go.UP, R, Go.TAKE); p.go(Btn.TIMES); val q = Play(shelf, ears, false); assertEquals(Page.HELLO, q.page); q.go(Btn.START); assertEquals(Page.MAP, q.page); assertEquals(Mode.PLAN, q.mode); assertEquals(p.trip, q.trip)
        q.go(Btn.HOME); q.go(Btn.HOME); q.go(Btn.SEA); while (20 !in q.onChart) q.go(Btn.NEXT); q.go(Btn.MISSION, 20); assertEquals("Auch wer weggeht, findet den Plan wieder", p.trip, q.trip)
    }
    @Test fun buildPlayAndKeep() {
        val p = play(); p.go(Btn.START); p.go(Btn.HOME); p.go(Btn.HOME); p.go(Btn.SHELF); assertEquals(Page.BUILD, p.page); p.go(Btn.PLAY); assertEquals("Ohne Tier leuchtet der Tierpinsel und ist schon gewählt", Paint.BEAST, p.brush); p.stroke(cell(4, 2), true); p.lift(); assertEquals(1, p.world.own.size)
        p.go(Btn.BRUSH, Paint.TREE.ordinal); for (c in listOf(cell(3, 1), cell(3, 2), cell(3, 3))) p.stroke(c, c == cell(3, 1)); p.lift(); assertEquals(3, p.own.isle.grounds.count { it == Ground.TREE }); p.go(Btn.UNDO); assertEquals("Ein Strich ist eine Handlung", 0, p.own.isle.grounds.count { it == Ground.TREE })
        p.go(Btn.PLAY); assertEquals(Page.MAP, p.page); p.go(Btn.CHECK); p.lay(R, R); p.go(Btn.GO); p.finish(); assertEquals(Mode.JOY, p.mode); p.go(Btn.ONWARD); assertEquals(Page.CARD, p.page); p.go(Btn.AWAY); assertEquals(Page.ISLES, p.page); assertEquals(Btn.UNDO, p.hint!!.key); p.go(Btn.UNDO); assertEquals(1, p.world.own.size)
    }
    @Test fun aMissingWayIsSuggested() {
        val p = play(); p.go(Btn.START); p.go(Btn.HOME); p.go(Btn.HOME); p.go(Btn.SHELF); for (c in listOf(cell(7, 2))) { p.stroke(c, true); p.lift() }; p.go(Btn.BRUSH, Paint.BEAST.ordinal); p.stroke(cell(7, 2), true); p.lift(); p.go(Btn.BRUSH, Paint.ROCK.ordinal); p.stroke(cell(7, 1), true); p.lift(); p.go(Btn.PLAY)
        assertEquals("Der Otter kann schwimmen", Page.MAP, p.page)
        val shut = Isle.draw(Land.MEADOW, "S#.R#...\n########\n........\n........\n........".replace("########", "TTTTTTTT"), Friend(Beast.LAMB, cell(4, 0))).with(cell(5, 0), Ground.TREE); val q = play(State(World(listOf(Own(1, shut))), Desk(Page.BUILD, 0, 1))); q.go(Btn.START); q.go(Btn.PLAY); assertEquals(Page.BUILD, q.page); assertEquals(Id(Btn.MEND), q.hint); assertTrue("Brücke" in ears.said.last()); q.go(Btn.MEND); q.go(Btn.PLAY); assertEquals(Page.MAP, q.page)
    }

    // --- Der Abend ---

    @Test fun theLastEveningComesSoftly() {
        val p = play(FULL); p.go(Btn.START); p.wait(120); time = Time.SOON; p.wait(70); assertEquals(SOON_WORDS, p.words); assertTrue(SOON_WORDS in ears.said); time = Time.OVER; p.wait(70); assertTrue(p.ending); assertEquals(Page.HOME, p.page); p.wait(FADE + 60 * 10); assertEquals(Page.NIGHT, p.page); assertTrue(p.over); assertTrue(p.spots().none { it.id.key == Btn.WAKE }); p.wait(100); p.go(Btn.CLOSE); assertTrue(p.closed)
    }
    @Test fun aRideIsNeverCutShort() {
        val p = play(FULL); p.mission(19); p.go(Btn.CHECK); for ((_, t) in p.isle!!.solve(p.trip!!.crew, true)!!) { p.lay(t.go); repeat(t.n - 1) { p.go(Btn.TIMES) } }; time = Time.OVER; p.wait(70); p.wait(FADE - 100); p.go(Btn.GO); var n = 0; while (p.mode == Mode.DRIVE && n++ < 9000) { p.step(); assertTrue(p.page == Page.MAP) }; assertEquals(Mode.JOY, p.mode); p.wait(200); assertEquals("Die Freude darf man noch sehen", Page.MAP, p.page); p.wait(60 * 10); assertEquals(Page.NIGHT, p.page); assertTrue(19 in p.world.done)
    }
    @Test fun ridingDoesNotKeepTheEveningAwake() {
        val p = play(FULL); p.mission(0); p.go(Btn.CHECK); time = Time.OVER; p.wait(70); p.wait(FADE); var n = 0; val r = Random(1); while (p.page != Page.NIGHT && n++ < 60 * 60 * 8) { p.step(); if (n % 25 == 0 && p.mode != Mode.DRIVE) p.spots().random(r).let { p.tap(it.id) } }; assertEquals(Page.NIGHT, p.page); assertTrue("Nach ${n / 60} Sekunden", n < 60 * 60 * 2)
    }
    @Test fun enoughForToday() { val p = Play(shelf.also { it.state = FULL }, ears, false, over = true, allowance = { Time.OVER }); assertEquals(Page.NIGHT, p.page); p.greet(); assertEquals(ASLEEP_WORDS, ears.said.last()); p.key(Key.OK); p.wait(100); p.key(Key.OK); assertTrue(p.closed) }

    // --- Nie eine Sackgasse ---

    /** Zufällig alles gedrückt, was es gibt, mit Finger, Tasten, Zurück und Neustart: Es stürzt nie ab, der Rahmen ist immer auf einem Knopf, und es gibt immer einen nächsten Schritt. */
    @Test fun monkeys() {
        for (seed in 1..25) { val r = Random(seed); time = Time.ENOUGH; var p = play(if (seed % 2 == 0) FULL else null, tv = seed % 3 == 0)
            repeat(1500) {
                when (r.nextInt(14)) {
                    0 -> { val page = p.page; val mode = p.mode; val menu = p.menu; p.back(); assertFalse("Zurück wirft nie hinaus: $page $mode $menu", p.closed && page != Page.NIGHT) }
                    in 1..4 -> p.key(Key.entries.random(r)); 5 -> { p.stroke(r.nextInt(CELLS), true); repeat(5) { p.stroke(r.nextInt(CELLS), false) }; p.lift() }; 6 -> { p.trail(r.nextInt(CELLS), true); repeat(5) { p.trail(r.nextInt(CELLS), false) } }
                    7 -> if (r.nextInt(12) == 0) p = Play(shelf, ears, false, p.place, seed % 3 == 0, { time }) else p.wait(r.nextInt(500))
                    else -> p.tap(p.spots().random(r).id)
                }
                p.wait(r.nextInt(30)); if (p.closed) p = Play(shelf, ears, false, null, seed % 3 == 0, { time })
                val all = p.spots(); assertTrue(all.isNotEmpty()); assertTrue(all.map { it.id }.distinct().size == all.size); assertTrue(p.world.own.size <= SPACE); p.hint?.let { h -> if (h.key != Btn.HINT) assertTrue("$h leuchtet, ist aber nicht da: ${p.page} ${p.mode}", all.any { it.id == h }) }
                if (p.keys) { p.key(Key.LEFT); assertTrue("${p.focus} auf ${p.page} ${p.mode}", p.spots().any { it.id == p.focus }) }
                shelf.state?.let { assertEquals(it, read(write(it))) }
            } }
    }
}
