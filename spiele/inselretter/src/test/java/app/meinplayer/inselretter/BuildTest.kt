package app.meinplayer.inselretter

import app.meinplayer.spiel.Key
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Der Inselbau: jeder Pinsel, jedes Tier, und wohin eine Insel kommt, wenn das Regal voll ist. */
class BuildTest {
    private val shelf = FakeShelf(); private val ears = FakeEars()
    private fun play(state: State? = FULL) = Play(shelf.also { it.state = state }, ears, false)
    private fun Play.go(k: Btn, n: Int = 0) { assertTrue("$k $n fehlt auf $page $mode", spots().any { it.id == Id(k, n) }); tap(Id(k, n)) }
    private fun Play.brush(b: Paint) = go(Btn.BRUSH, b.ordinal)
    /** Ein Strich mit dem Finger, vom Aufsetzen bis zum Loslassen. */
    private fun Play.draw(vararg c: Int) { for ((i, x) in c.withIndex()) stroke(x, i == 0); lift() }
    private fun Play.wait(n: Int = 60) = repeat(n) { step() }
    private fun fresh() = play().apply { go(Btn.START); go(Btn.SHELF); go(Btn.NEW); assertEquals(Page.BUILD, page) }
    private val ROW = listOf(cell(3, 1), cell(4, 1), cell(5, 1))
    private val Play.isle1 get() = own.isle
    private val ONE = Paint.entries.filter { it.ground != null && it != Paint.START }

    @Test fun everyBrushPaintsItsGround() {
        assertEquals(11, Paint.entries.size)
        for (b in ONE) { val p = fresh(); p.brush(b); assertEquals(b, p.brush); assertEquals(b.spoken, ears.said.last()); val c = if (b == Paint.LAND) cell(0, 0) else cell(4, 1); p.draw(c); assertEquals("$b", b.ground, p.isle1.grounds[c]); assertEquals("$b liegt schon auf dem Gerät", b.ground, shelf.state!!.world.own(p.own.id)!!.isle.grounds[c]) }
        val q = fresh(); q.brush(Paint.BEAST); assertEquals("Das Lamm.".removePrefix("Das "), ears.said.last().removePrefix("Das ")); q.draw(cell(4, 1)); assertEquals(Beast.LAMB, q.isle1.friend(cell(4, 1))!!.beast)
    }
    @Test fun theSameStrokeAgainGivesAMeadow() {
        for (b in ONE) { val p = fresh(); p.brush(b); val cells = if (b == Paint.LAND) listOf(cell(0, 0), cell(1, 0), cell(2, 0)) else ROW
            p.draw(*cells.toIntArray()); assertEquals("$b", List(3) { b.ground }, cells.map { p.isle1.grounds[it] }); val full = p.isle1; p.wait()
            p.draw(*cells.toIntArray()); assertEquals("$b nochmals", List(3) { if (b == Paint.WATER) Ground.WATER else Ground.LAND }, cells.map { p.isle1.grounds[it] })
            if (b != Paint.WATER && b != Paint.LAND) { p.go(Btn.UNDO); assertEquals("Auch dieser Strich ist eine Handlung", full, p.isle1) } }
    }
    @Test fun theHarbourMovesEvenOntoAnAnimal() {
        val p = fresh(); val old = p.isle1.starts[0]; val c = cell(5, 2); p.brush(Paint.BEAST); p.draw(c); assertEquals(1, p.isle1.friends.size); p.brush(Paint.START); assertEquals(Paint.START.spoken, ears.said.last()); p.draw(c)
        assertEquals(listOf(c), p.isle1.starts); assertEquals(Ground.LAND, p.isle1.grounds[old]); assertTrue("Das Tier hat Platz gemacht", p.isle1.friends.isEmpty()); p.go(Btn.UNDO); assertEquals(listOf(old), p.isle1.starts); assertEquals(1, p.isle1.friends.size)
        // Auf den Hafen selbst lässt sich nichts anderes malen.
        p.brush(Paint.TREE); p.draw(old); assertEquals(listOf(old), p.isle1.starts)
    }
    @Test fun theDiceAreOneStepBack() {
        val p = fresh(); p.brush(Paint.TREE); p.draw(cell(4, 1)); val before = p.isle1; p.go(Btn.DICE); val one = p.isle1; assertNotEquals(before, one); assertEquals("Überraschung!", ears.said.last()); assertTrue(one.friends.isNotEmpty() && one.reach().isNotEmpty())
        p.go(Btn.DICE); assertNotEquals("Jedes Mal eine andere", one, p.isle1); p.go(Btn.UNDO); assertEquals(one, p.isle1); p.go(Btn.UNDO); assertEquals(before, p.isle1)
    }

    // --- Tiere und ihre Wünsche ---

    @Test fun theBrushShowsEveryAnimal() {
        val p = fresh(); p.brush(Paint.BEAST); val seen = ArrayList<Beast>(); repeat(Beast.entries.size) { seen += p.beast; assertEquals(p.beast.word.named + ".", ears.said.last()); p.brush(Paint.BEAST) }; assertEquals(Beast.entries.toList(), seen); assertEquals("Und wieder von vorne", Beast.LAMB, p.beast)
    }
    @Test fun animalsOnlyWishWhatIsThere() {
        fun wishes(p: Play, c: Int) = List(5) { val f = p.isle1.friend(c)!!; assertTrue(ears.said.last().startsWith(f.asks())); p.draw(c); f.wish to f.n }
        val c = cell(5, 2); val p = fresh(); p.brush(Paint.BEAST); p.draw(c); assertEquals("Ohne Baum und Haus gibt es nur Besuch", List(5) { Wish.VISIT to 1 }, wishes(p, c))
        p.brush(Paint.HOUSE); p.draw(cell(4, 1)); p.brush(Paint.APPLES); p.draw(cell(4, 3)); p.brush(Paint.BEAST); val q = p.isle1.friend(c)!!; assertEquals(Wish.VISIT, q.wish); p.draw(c)
        assertEquals(listOf(Wish.APPLE to 1, Wish.APPLE to 2, Wish.APPLE to 3, Wish.HOME to 1, Wish.VISIT to 1), wishes(p, c)); assertEquals(1, p.isle1.friends.size)
    }
    @Test fun swimmersWaitInTheWaterAndAFourthSendsTheFirstHome() {
        val p = fresh(); p.brush(Paint.BEAST); val wet = cell(0, 0); p.draw(wet); assertEquals("Das Lamm bekommt eine Wiese", Ground.LAND, p.isle1.grounds[wet]); p.brush(Paint.BEAST); assertEquals(Beast.DUCK, p.beast); val sea = cell(7, 0); p.draw(sea); assertEquals("Die Ente schwimmt", Ground.WATER, p.isle1.grounds[sea]); assertEquals(Beast.DUCK, p.isle1.friend(sea)!!.beast)
        p.draw(cell(4, 1)); assertEquals(3, p.isle1.friends.size); assertFalse("Drei Tiere" in ears.said.last()); p.draw(cell(5, 1)); assertEquals(3, p.isle1.friends.size); assertNull("Das erste ist heimgegangen", p.isle1.friend(wet)); assertTrue(ears.said.last().endsWith("Drei Tiere haben hier Platz, das erste ist heimgegangen."))
    }
    @Test fun theProposedWayCanBeRefused() {
        val shut = Isle.draw(Land.MEADOW, "S#.R#T..\nTTTTTTTT", Friend(Beast.LAMB, cell(4, 0))).let { it.copy(cells = it.cells.padEnd(CELLS, '.')) }
        val p = play(State(World(listOf(Own(1, shut))), Desk(Page.BUILD, 0, 1))); p.go(Btn.START); p.go(Btn.PLAY); assertTrue(p.mend != null); p.back(); assertNull(p.mend); assertEquals(Page.BUILD, p.page); assertEquals("Die Insel bleibt, wie sie ist", shut, p.isle1); assertEquals(Btn.PLAY, p.focus.key)
        p.go(Btn.PLAY); assertTrue(p.mend != null); p.brush(Paint.TREE); assertNull("Wer weitermalt, sagt auch nein", p.mend); p.draw(cell(1, 0)); assertNull(p.mend); assertEquals(Ground.TREE, p.isle1.grounds[cell(1, 0)]); assertEquals(Ground.WATER, p.isle1.grounds[cell(2, 0)])
    }

    // --- Wieder wegnehmen ---

    private fun build(isle: Isle, tv: Boolean = false) = Play(shelf.also { it.state = State(World(listOf(Own(1, isle))), Desk(Page.BUILD, 0, 1)) }, ears, false, Page.BUILD.name, tv).apply { wait(); assertEquals(Page.BUILD, page) }
    private val MEADOW = Isle(FRESH.cells, emptyList())
    private val HERE = cell(5, 2)

    @Test fun theMeadowTakesAnAnimalAway() {
        for (b in Beast.entries) { val isle = MEADOW.copy(friends = listOf(Friend(b, HERE), Friend(Beast.PIG, cell(3, 2)))); val p = build(isle); ears.tones.clear(); p.draw(HERE); assertEquals("$b", listOf(cell(3, 2)), p.isle1.friends.map { it.cell }); assertEquals("Der Boden bleibt", isle.cells, p.isle1.cells); assertEquals(listOf(Tone.LOAD), ears.tones); assertNull(shelf.state!!.world.own(1)!!.isle.friend(HERE)); p.go(Btn.UNDO); assertEquals("Ein Schritt zurück bringt es wieder", isle, p.isle1) }
    }
    @Test fun theMeadowTakesAnAnimalAwayByRemote() {
        val isle = MEADOW.copy(friends = listOf(Friend(Beast.LAMB, HERE))); val p = build(isle, tv = true); assertEquals(Id(Btn.CELL, HERE), p.focus); p.key(Key.OK); assertTrue(p.isle1.friends.isEmpty()); p.press(Id(Btn.UNDO)); assertEquals(isle, p.isle1)
    }
    /** Nur der Tipp meint das Tier. Wer über die Insel malt, verliert keines. */
    @Test fun aMeadowStrokeLeavesTheAnimalsAlone() {
        val isle = MEADOW.copy(friends = listOf(Friend(Beast.LAMB, HERE), Friend(Beast.PIG, cell(3, 2)))); val p = build(isle); p.draw(cell(2, 2), cell(3, 2), cell(4, 2), HERE, cell(6, 2), cell(7, 2)); assertEquals(isle.friends, p.isle1.friends); assertEquals(Ground.LAND, p.isle1.grounds[cell(7, 2)])
    }
    /** Kinder tippen gern doppelt. Hinstellen und Wegnehmen heben sich dann nicht auf. */
    @Test fun aDoubleTapCountsOnce() {
        for (b in ONE - Paint.LAND) { val p = build(MEADOW); p.brush(b); p.draw(HERE); p.wait(8); p.draw(HERE); assertEquals("$b steht", b.ground, p.isle1.grounds[HERE]); if (b == Paint.WATER) continue
            p.wait(TWICE); p.draw(HERE); p.wait(8); p.draw(HERE); assertEquals("$b ist weg", Ground.LAND, p.isle1.grounds[HERE]); p.go(Btn.UNDO); assertEquals("Der Doppeltipp ist eine einzige Handlung", b.ground, p.isle1.grounds[HERE])
            p.draw(HERE); assertEquals("Nach dem Pfeil zurück zählt jeder Tipp", Ground.LAND, p.isle1.grounds[HERE]) }
        // Ein anderes Feld oder ein anderer Pinsel ist kein Doppeltipp, und ein Tier wechselt dabei seinen Wunsch.
        val p = build(MEADOW); p.brush(Paint.TREE); p.draw(HERE); p.draw(cell(4, 2)); assertEquals(Ground.TREE, p.isle1.grounds[cell(4, 2)]); p.brush(Paint.ROCK); p.draw(cell(4, 2)); assertEquals(Ground.ROCK, p.isle1.grounds[cell(4, 2)])
        val q = build(OWN[0].isle); q.brush(Paint.BEAST); q.draw(HERE); val wish = q.isle1.friend(HERE)!!.wish; q.draw(HERE); assertNotEquals(wish, q.isle1.friend(HERE)!!.wish)
    }
    /** Wer das erste Feld antippt und dann gleich den Strich zieht, malt weiter und nimmt nichts weg. */
    @Test fun aStrokeRightAfterATapGoesOn() { val p = build(MEADOW); p.brush(Paint.TREE); p.draw(ROW[0]); p.wait(8); p.draw(*ROW.toIntArray()); assertEquals(List(3) { Ground.TREE }, ROW.map { p.isle1.grounds[it] }) }

    @Test fun theMeadowMeansWhatIsJustBeside() {
        val isle = MEADOW.with(HERE, Ground.HOUSE).copy(friends = listOf(Friend(Beast.LAMB, cell(2, 3)))); val p = build(isle); val up = cell(5, 1)
        assertEquals("Das Dach ragt ins Feld darüber", HERE, p.meant(up, 5.5f, 1.6f, 0f)); assertEquals("Weiter oben ist leere Wiese", up, p.meant(up, 5.5f, 1.2f, .1f)); assertEquals("Knapp daneben", HERE, p.meant(cell(4, 2), 4.8f, 2.5f, .3f)); assertEquals("Weit daneben", cell(4, 2), p.meant(cell(4, 2), 4.5f, 2.5f, .3f)); assertEquals("Auch ein Tier", cell(2, 3), p.meant(cell(3, 3), 3.1f, 3.5f, .3f))
        assertEquals("Was getroffen ist, bleibt gemeint", HERE, p.meant(HERE, 5.5f, 2.5f, .3f)); assertEquals("Ins Wasser getippt wird Wiese", cell(7, 2), p.meant(cell(7, 2), 7.1f, 2.5f, 3f))
        p.brush(Paint.TREE); assertEquals("Nur die Wiese nimmt weg", cell(4, 2), p.meant(cell(4, 2), 4.8f, 2.5f, .3f))
        // Hafen und schwimmende Tiere nimmt die Wiese nicht weg, also meint sie auch niemand.
        val q = build(MEADOW.copy(friends = listOf(Friend(Beast.SEAL, cell(6, 2))))); val s = q.isle1.starts[0]; val by = s + 1; assertEquals(Ground.LAND, q.isle1.grounds[by]); assertEquals(by, q.meant(by, by.col + .05f, by.row + .5f, .3f)); assertEquals(HERE, q.meant(HERE, 5.95f, 2.5f, .3f))
    }
    /** Der zweite Tipp eines Doppeltipps nimmt nicht auch noch den Nachbarn mit, egal, wie lange der Finger beim ersten lag. */
    @Test fun afterSweepingTheNeighbourIsSafe() {
        val p = build(MEADOW.with(HERE, Ground.TREE).with(cell(4, 2), Ground.HOUSE)); p.stroke(HERE, true); p.wait(90); p.lift(); p.wait(8); assertEquals(HERE, p.meant(HERE, 5.1f, 2.5f, .3f)); p.draw(HERE); assertEquals(Ground.HOUSE, p.isle1.grounds[cell(4, 2)]); p.wait(TWICE); assertEquals(cell(4, 2), p.meant(HERE, 5.1f, 2.5f, .3f))
    }
    /** Wer an derselben Stelle immer weitertippt, räumt nicht einen Nachbarn nach dem anderen ab. */
    @Test fun tappingOnAndOnTakesOnlyOne() {
        val p = build(MEADOW.with(HERE, Ground.TREE).with(cell(3, 2), Ground.HOUSE)); val c = cell(4, 2); repeat(8) { val aim = p.meant(c, 4.6f, 2.5f, .6f); p.stroke(aim, true); p.wait(8); p.lift(); p.wait(12) }
        assertEquals(Ground.LAND, p.isle1.grounds[HERE]); assertEquals(Ground.HOUSE, p.isle1.grounds[cell(3, 2)]); p.wait(TWICE); assertEquals("Nach einer Pause zählt es wieder", cell(3, 2), p.meant(c, 4.6f, 2.5f, .6f))
    }
    /** Aus dem Wasser wird Wiese, und der zweite Tipp eines Doppeltipps nimmt nicht auch noch den Seehund. */
    @Test fun aDoubleTapOnTheWaterKeepsTheSeal() {
        val p = build(MEADOW.with(HERE, Ground.WATER).copy(friends = listOf(Friend(Beast.SEAL, HERE)))); p.draw(HERE); p.wait(8); p.draw(HERE); assertEquals(Ground.LAND, p.isle1.grounds[HERE]); assertTrue(p.isle1.friend(HERE) != null); p.wait(TWICE); p.draw(HERE); assertNull(p.isle1.friend(HERE))
    }
    /** Der Hafen bleibt, aber er antwortet, mit dem Finger und mit der Fernbedienung. */
    @Test fun theHarbourAnswers() {
        for (b in Paint.entries) for (tv in listOf(false, true)) { val p = build(MEADOW, tv); val s = p.isle1.starts[0]; p.press(Id(Btn.BRUSH, b.ordinal)); ears.tones.clear(); ears.said.clear(); if (tv) p.press(Id(Btn.CELL, s)) else p.draw(s); assertEquals("$b, Fernseher $tv", listOf(Tone.HMM), ears.tones); assertTrue(ears.said.isEmpty()); assertEquals(MEADOW, p.isle1); assertFalse(p.undoable) }
    }

    // --- Das Band ---

    private fun belt(tv: Boolean = false): Play = Play(shelf.also { it.state = FULL.copy(trip = Trip(0, listOf(Helper.OTTER), listOf(listOf(Go.RIGHT, Go.DOWN, Go.UP, Go.LEFT).map { Tile(it) }), chosen = true)) }, ears, false, Page.MAP.name, tv).apply { wait(); assertEquals(Mode.PLAN, mode) }
    private val Play.tiles get() = trip!!.plans[0].map { it.go }

    @Test fun aDoubleTapOnATileKeepsItPicked() {
        val p = belt(); p.go(Btn.SLOT, 1); p.wait(8); p.go(Btn.SLOT, 1); assertEquals(1, p.picked); p.wait(8); p.go(Btn.ERASE); assertEquals("Weg ist die gewählte und nicht die letzte", listOf(Go.RIGHT, Go.UP, Go.LEFT), p.tiles)
        p.wait(8); p.go(Btn.ERASE); assertEquals("Ein Doppeltipp nimmt nur eine", 3, p.tiles.size); p.wait(TWICE_BELT); p.go(Btn.ERASE); assertEquals(listOf(Go.RIGHT, Go.UP), p.tiles)
        p.go(Btn.SLOT, 0); p.go(Btn.SLOT, 1); assertEquals("Eine andere Kachel zählt sofort", 1, p.picked); p.wait(TWICE_BELT); p.go(Btn.SLOT, 1); assertEquals("Später gewählt heisst wieder abgewählt", -1, p.picked)
    }
    /** Auch das Abwählen hebt sich nicht gleich wieder auf. Ist die Kachel weg, zählt die nächste auf demselben Platz sofort. */
    @Test fun aDoubleTapPutsATileDown() {
        val p = belt(); p.go(Btn.SLOT, 1); p.wait(TWICE_BELT); p.go(Btn.SLOT, 1); p.wait(8); p.go(Btn.SLOT, 1); assertEquals(-1, p.picked); val q = belt(); q.go(Btn.SLOT, 1); q.go(Btn.ERASE); q.go(Btn.SLOT, 1); assertEquals(1, q.picked)
    }
    /** Ohne Wahl leert schnelles Drücken das Band wie bisher, und wer dazwischen etwas legt, wird nicht überhört. */
    @Test fun quickErasingStillEmptiesTheBelt() {
        val p = belt(); repeat(4) { p.go(Btn.ERASE); p.wait(5) }; assertTrue(p.tiles.isEmpty()); val q = belt(); q.go(Btn.SLOT, 0); q.go(Btn.ERASE); q.go(Btn.ARROW, Go.UP.ordinal); q.go(Btn.ERASE); assertEquals(listOf(Go.DOWN, Go.UP, Go.LEFT), q.tiles)
    }
    @Test fun anEmptyBeltAnswers() {
        for (tv in listOf(false, true)) { val p = belt(tv); repeat(4) { p.press(Id(Btn.ERASE)) }; ears.tones.clear(); ears.said.clear(); if (tv) p.press(Id(Btn.ERASE)) else p.go(Btn.ERASE); assertEquals(listOf(Tone.HMM), ears.tones); assertTrue(ears.said.isEmpty()) }
    }

    // --- Ein volles Regal ---

    @Test fun thirtyIslesAreTheMost() {
        val away = listOf(Own(40, FRESH)); val full = State(World(List(SPACE) { Own(it + 1, FRESH) }, away)); val p = play(full); p.go(Btn.START); p.go(Btn.SHELF); p.go(Btn.NEW)
        assertEquals(Page.ISLES, p.page); assertEquals("Alle Plätze sind besetzt. Magst du eine Insel ändern oder weglegen?", ears.said.last()); assertEquals(SPACE, p.world.own.size)
        p.go(Btn.UNDO); assertEquals("Alle Plätze sind besetzt.", ears.said.last()); assertEquals("Nichts geht verloren", full.world, p.world)
        // Eine weggelegt, dann ist Platz: Der Pfeil holt sie zurück, oder es kommt eine neue dazu.
        p.go(Btn.ISLE, 0); p.go(Btn.AWAY); assertEquals(SPACE - 1, p.world.own.size); p.go(Btn.NEW); p.draw(cell(0, 0)); assertEquals(SPACE, p.world.own.size); assertEquals(listOf(40, SPACE), p.world.away.map { it.id }); assertEquals("Jede Insel hat ihre eigene Nummer", SPACE + 2, (p.world.own + p.world.away).map { it.id }.distinct().size)
        p.go(Btn.HOME); p.go(Btn.HOME); p.go(Btn.UNDO); assertEquals(SPACE, p.world.own.size); assertEquals(2, p.world.away.size)
    }
    @Test fun changingAnIsleIsKeptAndClearsItsOldPlan() {
        val p = play(); p.go(Btn.START); p.go(Btn.SHELF); p.go(Btn.ISLE, 0); val id = p.own.id; p.go(Btn.PLAY); p.go(Btn.CHECK); p.go(Btn.ARROW, Go.UP.ordinal); assertEquals(-id, shelf.state!!.trip!!.from)
        p.go(Btn.HOME); p.go(Btn.EDIT); p.brush(Paint.ROCK); p.draw(cell(0, 4)); assertNull("Der Plan galt der alten Insel", shelf.state!!.trip)
        val q = Play(shelf, ears, false); q.go(Btn.START); assertEquals(Page.BUILD, q.page); assertEquals(id, q.own.id); assertEquals(Ground.ROCK, q.isle1.grounds[cell(0, 4)]); assertEquals(3, q.world.own.size); q.go(Btn.PLAY); assertTrue(q.trip!!.plans.all { it.isEmpty() })
    }
}
