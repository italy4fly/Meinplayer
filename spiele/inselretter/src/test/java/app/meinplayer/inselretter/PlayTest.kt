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

    // --- Volle Bänder und zwei Helfer ---

    @Test fun aFullBeltRollsOnAfterAnObstacleToo() {
        val L = Go.LEFT; val p = play(FULL); p.mission(18); p.go(Btn.CHECK); p.lay(R, L, R, L, R, L, R, L, R, Go.UP); repeat(2) { p.go(Btn.TIMES) }; p.go(Btn.GO); p.finish()
        assertEquals(End.WALL, p.stopped!!.end); assertEquals(SLOTS, p.trip!!.plans[0].size); val here = p.scene!!.at[0]; assertEquals(cell(1, 0), here); ears.said.clear()
        p.lay(R); assertEquals("Das Band ist weitergerollt", listOf(Tile(R)), p.trip!!.plans[0]); assertEquals(SLOTS, p.trip!!.past[0].size); assertEquals("Der Wagen bleibt stehen", here, p.scene!!.at[0]); assertTrue(ears.said.none { "voll" in it })
        p.go(Btn.GO); p.finish(); assertEquals(cell(2, 0), p.scene!!.at[0])
    }
    @Test fun aFullBeltRollsOnForTwo() {
        val L = Go.LEFT; val p = play(FULL); p.mission(26); p.go(Btn.CHECK); p.lay(R, L, R, L, R, L, Go.DOWN, R); repeat(4) { p.go(Btn.TIMES) }; assertEquals(SLOTS_TWO, p.trip!!.plans[0].size); p.go(Btn.GO); p.finish()
        assertEquals(End.WALL, p.stopped!!.end); assertEquals(0, p.trip!!.active); val here = p.scene!!.at[0]; assertEquals(cell(5, 2), here); p.lay(L); assertEquals(listOf(Tile(L)), p.trip!!.plans[0]); assertEquals(here, p.scene!!.at[0]); assertTrue(p.trip!!.plans[1].isEmpty())
    }
    /** Auch wenn für den zweiten schon ein Weg liegt, den noch niemand gefahren ist. */
    @Test fun aFullBeltRollsOnWithAPlanForTheSecond() {
        val L = Go.LEFT; val p = play(FULL); p.mission(26); p.go(Btn.CHECK); p.go(Btn.FACE, 1); p.lay(R); p.go(Btn.FACE, 0); p.lay(R, L, R, L, R, L, Go.DOWN, R); repeat(4) { p.go(Btn.TIMES) }; p.go(Btn.GO); p.finish()
        assertEquals(End.WALL, p.stopped!!.end); assertEquals(0, p.trip!!.active); assertEquals(SLOTS_TWO, p.trip!!.plans[0].size); val here = p.scene!!.at; assertEquals(cell(5, 2), here[0])
        p.go(Btn.HINT); assertTrue("Der Hinweis schickt nicht den zweiten los, ${p.hint}", p.hint!!.key != Btn.GO); ears.said.clear()
        p.lay(L); assertEquals("Das Band ist weitergerollt", listOf(Tile(L)), p.trip!!.plans[0]); assertEquals("Der Weg für den zweiten bleibt liegen", listOf(Tile(R)), p.trip!!.plans[1]); assertEquals(here, p.scene!!.at); assertTrue(ears.said.none { "voll" in it })
        p.go(Btn.GO); assertEquals("Gefahren wird nur das neue Stück", here, p.scene!!.at); assertEquals(0, p.tour!!.beats[p.beat].who); while (p.tour!!.beats[p.beat].who == 0) p.step(); assertEquals(cell(4, 2), p.scene!!.at[0]); assertEquals("Danach fährt der zweite", 1, p.tour!!.beats[p.beat].who)
    }
    /** Solange der erste Helfer noch gebraucht wird, bleibt er dran. */
    @Test fun theFirstHelperStaysUntilDone() {
        val p = play(FULL); p.mission(26); p.go(Btn.CHECK); ears.said.clear(); p.lay(Go.DOWN); p.go(Btn.GO); p.finish(); assertEquals("Runa hat noch nichts gegraben", 0, p.trip!!.active); assertFalse("Jetzt ist Jorin dran." in ears.said); assertEquals("Bis hierher reicht der Weg. Das Lamm wartet auf dich.", ears.said.last())
        p.go(Btn.HINT); assertTrue("Der Hinweis bleibt bei Runa", p.hint!!.key in setOf(Btn.ARROW, Btn.TIMES)); assertEquals("Vielleicht so?", ears.said.last())
    }

    // --- Das Regal ---

    @Test fun theLastIslePutAwayComesBack() {
        val p = play(State(World(OWN.take(1)))); p.go(Btn.START); p.go(Btn.SHELF); p.go(Btn.ISLE); p.go(Btn.AWAY); assertTrue(p.world.own.isEmpty()); p.go(Btn.HOME); p.go(Btn.SHELF); assertEquals("Das Regal mit dem Pfeil und nicht eine neue Insel", Page.ISLES, p.page); assertTrue(p.undoable); p.go(Btn.UNDO); assertEquals(OWN.take(1), p.world.own); assertEquals("Die Insel ist wieder da.", ears.said.last())
    }
    @Test fun twelveIslesComeBackTheLatestFirst() {
        val all = List(13) { Own(it + 1, OWN[it % 3].isle) }; val p = play(State(World(all))); p.go(Btn.START); p.go(Btn.SHELF); val order = ArrayList<Int>(); while (p.world.own.isNotEmpty()) { p.go(Btn.ISLE, 0.coerceAtLeast(p.sheet * PER_PAGE - 1)); order += p.own.id; p.go(Btn.AWAY) }
        assertEquals((13 downTo 1).toList(), order); assertEquals(CRATE, p.world.away.size); p.go(Btn.HOME); p.go(Btn.SHELF)
        for (id in order.asReversed().take(CRATE)) { val before = p.world.own.map { it.id }; p.go(Btn.UNDO); assertEquals(setOf(id), p.world.own.map { it.id }.toSet() - before.toSet()) }
        assertFalse(p.undoable); assertEquals("Nur die älteste ist weg", all.take(12), p.world.own)
    }

    // --- Zurück, Ton, Begrüssung ---

    @Test fun backGoesUpExactlyOneLevel() {
        val a = play(FULL); a.back(); assertEquals(Page.NIGHT, a.page); assertFalse(a.closed)
        val p = play(FULL)
        fun back(to: Page) { p.back(); assertEquals(to, p.page); assertFalse(p.closed) }
        p.go(Btn.START); back(Page.HOME); assertTrue(p.menu); back(Page.HOME); assertFalse(p.menu); p.go(Btn.SEA); back(Page.HOME); p.mission(0); assertEquals(Mode.CREW, p.mode); back(Page.CHART); p.mission(0); p.go(Btn.CHECK); p.lay(R, R); p.go(Btn.SLOT, 0); back(Page.MAP); assertEquals("Zuerst nur die Kachel", -1, p.picked); assertEquals(2, p.trip!!.plans[0].size)
        p.go(Btn.GO); p.wait(50); back(Page.MAP); assertEquals("Zurück hält an", Mode.PLAN, p.mode); p.go(Btn.GO); p.finish(); assertEquals(Mode.JOY, p.mode); back(Page.CHART); back(Page.HOME)
        p.go(Btn.SHELF); back(Page.HOME); p.go(Btn.SHELF); p.go(Btn.ISLE, 1); back(Page.ISLES); p.go(Btn.ISLE, 1); p.go(Btn.EDIT); back(Page.CARD); p.go(Btn.PLAY); back(Page.CARD); back(Page.ISLES)
    }
    @Test fun theMoonAsksAndGoesOn() { val p = play(FULL); p.go(Btn.START); p.go(Btn.MOON); assertTrue(p.menu); assertEquals("Weiterspielen, oder fertig für heute?", ears.said.last()); assertEquals(setOf(Btn.GO_ON, Btn.FINISH), p.spots().map { it.id.key }.toSet()); p.go(Btn.GO_ON); assertFalse(p.menu); assertEquals(Page.HOME, p.page); p.go(Btn.MOON); p.go(Btn.FINISH); assertEquals(Page.NIGHT, p.page); assertFalse(p.closed) }
    /** Eine neue Insel, an der noch nichts gemalt ist, führt zurück ins Regal, aus dem man kam. */
    @Test fun anUnpaintedIsleLeadsBackToTheShelf() {
        val p = play(FULL); p.go(Btn.START); p.go(Btn.SHELF); p.go(Btn.NEW); assertEquals(Page.BUILD, p.page); p.go(Btn.HOME); assertEquals(Page.ISLES, p.page); assertEquals("Und liegt nicht darin", 3, p.world.own.size)
        val q = play(State(World(emptyList(), OWN.take(1), listOf(0)))); q.go(Btn.START); q.go(Btn.SHELF); q.go(Btn.NEW); q.go(Btn.HOME); assertEquals(Page.ISLES, q.page)
    }
    @Test fun soundOffIsSilentEvenWhileDriving() {
        val p = play(FULL); p.go(Btn.START); p.go(Btn.SOUND); assertFalse(p.sound); ears.said.clear(); ears.tones.clear(); p.mission(0); p.go(Btn.CHECK); p.lay(R, R); p.go(Btn.GO); assertEquals(Mode.DRIVE, p.mode); assertEquals("Auch der Wagen tuckert nicht", -1, ears.motor); p.wait(20); assertEquals(-1, ears.motor); p.finish(); assertTrue(ears.said.isEmpty() && ears.tones.isEmpty())
        val q = Play(shelf, ears, false); assertFalse("Auch nach dem Neustart", q.sound); q.go(Btn.START); while (q.page != Page.HOME) q.back(); q.go(Btn.SEA); ears.tones.clear(); q.go(Btn.SOUND); assertEquals(listOf(Tone.POP), ears.tones); assertEquals("Der Ton ist an.", ears.said.last())
        q.go(Btn.MISSION, 14); q.go(Btn.CHECK); q.lay(R); q.go(Btn.GO); assertEquals("Mit Ton tuckert er", 0, ears.motor); q.finish(); assertEquals(-1, ears.motor)
    }
    @Test fun theGreetingKnowsWhoComes() {
        fun hello(state: State?, guest: String? = null): String { ears.said.clear(); Play(shelf.also { it.state = state }, ears, false, guest = guest).greet(); return ears.said.single() }
        assertEquals("Hallo. Schön, dass du da bist. Das Inselboot wartet.", hello(null)); assertEquals("Willkommen zurück auf den Inseln.", hello(FULL)); assertEquals("Willkommen zurück auf den Inseln. Mia ist zu Besuch.", hello(FULL, "Mia"))
    }
    @Test fun everyLastPageOpensAgain() { for (page in listOf(Page.HOME, Page.CHART, Page.ISLES, Page.CARD, Page.BUILD)) { val p = play(FULL.copy(desk = Desk(page, 2, 2))); assertEquals(Page.HELLO, p.page); p.go(Btn.START); assertEquals(page, p.page); assertEquals(2, p.chart); assertEquals(2, p.own.id) } }

    // --- Seekarten und Helfer ---

    @Test fun fiveChartsBothWays() {
        val done = State(World(done = (0..6).toList())); val p = play(done); p.go(Btn.START); p.go(Btn.SEA); assertEquals("Dort, wo es weitergeht", 1, p.chart)
        for ((step, way) in listOf(Btn.NEXT to listOf(2, 3, 4, 0, 1), Btn.PREV to listOf(0, 4, 3, 2, 1))) for (n in way) { p.go(step); assertEquals(n, p.chart); assertEquals(Land.entries[n].spoken, ears.said.last()); assertEquals("Es leuchtet nur, was als Nächstes dran ist", Id(Btn.MISSION, 7).takeIf { n == 1 }, p.hint); assertEquals(6, p.spots().count { it.id.key == Btn.MISSION }) }
    }
    @Test fun sevenColoursForEveryCar() {
        val p = play(FULL); p.mission(0); p.go(Btn.HELPER, Helper.BADGER.ordinal); val before = p.world.paints; val seen = HashSet<Int>(); repeat(CAR_PAINTS) { p.go(Btn.COLOR); seen += p.world.paints[Helper.BADGER.ordinal] }; assertEquals(CAR_PAINTS, seen.size); assertEquals("Einmal im Kreis", before, p.world.paints)
        p.go(Btn.HELPER, Helper.OTTER.ordinal); p.go(Btn.COLOR); assertEquals(before.toMutableList().also { it[0] = (it[0] + 1) % CAR_PAINTS }, p.world.paints); assertEquals(p.world.paints, shelf.state!!.world.paints)
    }
    @Test fun everyPairOfTapsGivesACrewOfTwo() {
        val best = MISSIONS[26].best
        for (a in Helper.entries) for (b in Helper.entries) {
            val p = play(FULL); p.mission(26); assertEquals(best, p.trip!!.crew); for (h in listOf(a, b)) { p.go(Btn.HELPER, h.ordinal); assertTrue("$a $b", h in p.trip!!.crew); assertEquals(h.spoken, ears.said.last()) }
            val crew = p.trip!!.crew; assertEquals("$a $b", 2, crew.distinct().size); assertTrue("Wer gebraucht wird, bleibt: $a $b $crew", crew.any { it in best }); p.go(Btn.CHECK); assertEquals(crew.toSet(), p.trip!!.crew.toSet()); if (crew.toSet() == best.toSet()) assertEquals("Wer zuerst fährt, weiss der Einsatz", best, p.trip!!.crew)
        }
    }

    // --- Kacheln ---

    @Test fun onlyThePickedTileIsTakenAway() { val p = play(FULL); p.mission(0); p.go(Btn.CHECK); p.lay(R, Go.UP, Go.DOWN); p.go(Btn.SLOT, 1); p.go(Btn.ERASE); assertEquals(listOf(R, Go.DOWN), p.trip!!.plans[0].map { it.go }); assertEquals(-1, p.picked) }
    private fun atTheRock() = play(FULL).also { p -> p.mission(12); p.go(Btn.HELPER, 0); p.go(Btn.CHECK); p.lay(R, R, R); p.go(Btn.GO); p.finish(); assertEquals(2, p.trip!!.rest.size) }
    @Test fun thePaleRestIsTakenAwayAtOnce() { val p = atTheRock(); p.go(Btn.ERASE); assertTrue(p.trip!!.rest.isEmpty()); assertEquals(listOf(Tile(R)), p.trip!!.plans[0]); assertEquals(cell(2, 2), p.scene!!.at[0]) }
    @Test fun aPaleTileIsPickedUpAgain() { val p = atTheRock(); p.go(Btn.SLOT, 1); assertTrue(p.trip!!.rest.isEmpty()); assertEquals(3, p.trip!!.plans[0].size); assertEquals(1, p.picked); assertEquals("Der Wagen bleibt, wo er ist", cell(2, 2), p.scene!!.at[0]); p.lay(Go.UP); assertEquals(listOf(R, Go.UP, R), p.trip!!.plans[0].map { it.go }) }
    @Test fun fortyStepsBack() { val p = play(FULL); p.mission(0); p.go(Btn.CHECK); repeat(45) { p.lay(Go.UP); p.go(Btn.ERASE) }; var n = 0; while (p.undoable) { p.go(Btn.UNDO); n++; assertTrue(n <= UNDO) }; assertEquals(UNDO, n); val left = p.trip; p.press(Id(Btn.UNDO)); assertEquals(left, p.trip) }

    // --- Der Finger auf der Karte ---

    @Test fun theFingerDrawsOverTheFerryAndCounts() {
        val p = play(FULL); p.mission(8); p.go(Btn.HELPER, Helper.OWL.ordinal); p.go(Btn.CHECK); p.trail(cell(2, 2), true); for (x in 3..6) p.trail(cell(x, 2), false); assertEquals("Die Fähre ist ein einziger Pfeil", listOf(Tile(R), Tile(R)), p.trip!!.plans[0]); assertEquals(cell(6, 2), p.way.last())
        p.mission(18); p.go(Btn.CHECK); p.trail(cell(1, 2), true); for (x in 2..3) p.trail(cell(x, 2), false); assertEquals("Dreimal in dieselbe Richtung", listOf(Tile(R, 3)), p.trip!!.plans[0]); p.trail(cell(2, 2), false); assertEquals(listOf(Tile(R, 2)), p.trip!!.plans[0])
        p.mission(26); p.go(Btn.CHECK); p.go(Btn.FACE, 1); p.trail(cell(2, 2), true); assertEquals(listOf(emptyList(), listOf(Tile(R))), p.trip!!.plans)
    }
    @Test fun theFingerGoesOnAfterARock() { val p = atTheRock(); p.trail(cell(2, 1), true); assertTrue(p.trip!!.rest.isEmpty()); assertEquals(listOf(R, Go.UP), p.trip!!.plans[0].map { it.go }); assertEquals(cell(2, 2), p.scene!!.at[0]) }
    @Test fun anAnimalSaysWhatIsStillMissing() {
        val p = play(FULL); p.mission(20); p.go(Btn.CHECK); p.trail(cell(6, 2), true); assertEquals("Das Lamm wünscht sich etwas. Drei Äpfel, bitte.", ears.said.last()); assertTrue(p.trip!!.plans[0].isEmpty())
        p.lay(Go.UP, R, Go.TAKE, R); repeat(3) { p.go(Btn.TIMES) }; p.lay(Go.DOWN); p.go(Btn.GO); p.finish(); assertEquals(Mode.PLAN, p.mode); ears.said.clear(); p.trail(cell(6, 2), true); assertEquals(listOf("Das Lamm wünscht sich etwas. Noch zwei Äpfel, bitte."), ears.said)
    }
    private fun Play.solve() { for ((w, t) in isle!!.solve(trip!!.crew, times)!!) { if (trip!!.active != w) go(Btn.FACE, w); lay(t.go); repeat(t.n - 1) { go(Btn.TIMES) } }; go(Btn.GO); finish(); assertEquals(Mode.JOY, mode) }
    @Test fun onceMoreStartsFresh() {
        val p = play(State(World(OWN))); p.mission(5); p.go(Btn.CHECK); p.solve(); assertEquals(listOf(5), p.world.done)
        fun again() { p.wait(45); p.go(Btn.AGAIN); assertEquals(Mode.CREW, p.mode); assertTrue(p.trip!!.run { plans.all { it.isEmpty() } && past.all { it.isEmpty() } && rest.isEmpty() }); p.go(Btn.CHECK); p.solve() }
        again(); assertEquals("Die Rettung zählt weiter, aber nicht doppelt", listOf(5), p.world.done)
        p.go(Btn.HOME); p.go(Btn.HOME); p.go(Btn.SHELF); p.go(Btn.ISLE, 0); p.go(Btn.PLAY); if (p.mode == Mode.CREW) { p.go(Btn.HELPER, p.isle!!.reach().first().ordinal); p.go(Btn.CHECK) }; p.solve(); val id = p.trip!!.from; assertTrue(id < 0); again(); assertEquals(id, p.trip!!.from); assertEquals(listOf(5), p.world.done)
    }

    // --- Hilfe, die von selbst kommt ---

    @Test fun theHintOffersItselfQuietly() {
        val p = play(FULL); p.mission(12); p.go(Btn.HELPER, 0); p.go(Btn.CHECK); p.wait(PONDER - 5); assertNull(p.hint); p.wait(10); assertEquals("Nach langem Überlegen", Id(Btn.HINT), p.hint); val said = ears.said.size; p.wait(600); assertEquals("Ohne ein Wort", said, ears.said.size); p.lay(R); assertNull(p.hint)
        repeat(2) { p.lay(R); p.go(Btn.GO); p.finish() }; p.wait(340); assertNull(p.hint); p.wait(30); assertEquals("Nach zwei Hindernissen schon früher", Id(Btn.HINT), p.hint)
    }
    @Test fun withoutATileTheArrowGlows() {
        for (k in listOf(Btn.GO, Btn.TIMES)) { val p = play(FULL); p.mission(18); p.go(Btn.CHECK); p.go(k); assertEquals("Leg zuerst einen Pfeil.", ears.said.last()); assertEquals(Id(Btn.ARROW, R.ordinal), p.hint); assertEquals(Mode.PLAN, p.mode); assertTrue(p.trip!!.plans[0].isEmpty()) }
    }
    @Test fun afterTheLastRideItIsNight() {
        for (next in listOf(Btn.ONWARD, Btn.AGAIN)) {
            time = Time.ENOUGH; val p = play(FULL); p.mission(15); p.go(Btn.CHECK); time = Time.OVER; p.wait(70); p.wait(FADE - 200); assertEquals(Page.MAP, p.page); p.solve(); assertTrue(15 in p.world.done); p.wait(45); p.go(next)
            if (next == Btn.AGAIN) { assertEquals(Mode.CREW, p.mode); p.go(Btn.CHECK); p.lay(Go.UP); p.go(Btn.GO); assertEquals("Der Plan bleibt liegen", listOf(listOf(Tile(Go.UP))), shelf.state!!.trip!!.plans) }
            assertEquals("Eine neue Fahrt beginnt nicht mehr", Page.NIGHT, p.page); assertTrue(p.over); assertTrue(15 in shelf.state!!.world.done)
        }
    }
    @Test fun theEveningSentenceCanBePutAway() {
        val p = play(FULL); p.go(Btn.START); time = Time.SOON; p.wait(70); time = Time.ENOUGH; assertEquals(SOON_WORDS, p.words); p.heard(); assertEquals("Kurz bleibt er stehen", SOON_WORDS, p.words); p.wait(125); val page = p.page; p.heard(); assertNull(p.words); assertEquals(page, p.page); assertFalse(p.menu); p.wait(600); assertNull(p.words)
    }

    @Test fun theYardOnlyHintsBeforeTheFirstRescue() {
        val p = play(); p.go(Btn.START); p.go(Btn.HOME); p.go(Btn.HOME); assertEquals(Page.HOME, p.page); assertEquals(Id(Btn.SEA), p.hint); p.mission(0); if (p.mode == Mode.CREW) p.go(Btn.CHECK); p.solve(); p.go(Btn.HOME); p.go(Btn.HOME); assertEquals(Page.HOME, p.page); assertNull(p.hint)
    }
    @Test fun calmArrivesLikeAlways() {
        val rides = listOf(false, true).map { calm -> ears.tones.clear(); val p = Play(shelf.also { it.state = FULL }, ears, calm, tv = false); p.mission(19); p.go(Btn.CHECK); val from = p.tick; p.solve(); Triple(p.tick - from, p.scene, ears.tones.toList()) }; assertEquals(rides[0], rides[1]); assertTrue(rides[0].first > 200)
    }
    /** Nach einem Neustart durch das System in der Nacht: Ist die Zeit um, bleibt nur der Abschied. */
    @Test fun aRestartAtNight() {
        val p = Play(shelf.also { it.state = FULL }, ears, false, Page.NIGHT.name); assertEquals(Page.NIGHT, p.page); assertEquals(setOf(Btn.WAKE, Btn.CLOSE), p.spots().map { it.id.key }.toSet()); p.go(Btn.WAKE); assertEquals(Page.HOME, p.page)
        val q = Play(shelf, ears, false, Page.NIGHT.name, over = true, allowance = { Time.OVER }); assertEquals(setOf(Btn.CLOSE), q.spots().map { it.id.key }.toSet()); assertEquals(ASLEEP_WORDS, q.words); q.wait(100); q.go(Btn.CLOSE); assertTrue(q.closed)
    }
}
