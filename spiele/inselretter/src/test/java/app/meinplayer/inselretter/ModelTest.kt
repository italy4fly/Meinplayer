package app.meinplayer.inselretter

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

/** Fahren, bauen und merken, ohne Bild und ohne Gerät. */
class ModelTest {
    private fun way(text: String) = text.map { Tile(when (it) { '>' -> Go.RIGHT; '<' -> Go.LEFT; '^' -> Go.UP; 'v' -> Go.DOWN; else -> Go.TAKE }) }
    private fun isle(picture: String, vararg f: Friend) = Isle.draw(Land.MEADOW, picture, *f)
    private fun Isle.go(h: Helper, text: String) = drive(listOf(h), listOf(way(text)))

    @Test fun aWallStopsKindlyAndSaysWhere() {
        val i = isle("""
            ........
            .S#R#...
            ........
            ........
            ........""", Friend(Beast.LAMB, cell(4, 1)))
        val t = i.go(Helper.OTTER, ">>>"); assertEquals(End.WALL, t.end); assertEquals(1, t.slot); assertEquals(Ground.ROCK, t.wall); assertEquals(cell(2, 1), t.last.at[0]); assertEquals(Act.WALL, t.beats.last().act)
        assertEquals(End.DONE, i.go(Helper.IBEX, ">>>").end); assertNull("Nur der Steinbock kommt hinüber", i.solve(listOf(Helper.OWL), false)); val edge = i.go(Helper.OTTER, "<<"); assertEquals(End.WALL, edge.end); assertNull("Am Rand hört die Karte auf", edge.wall)
    }
    @Test fun theFerryComesAndGoes() {
        val i = isle("""
            ........
            .S#ff#..
            ........
            ........
            ........""", Friend(Beast.LAMB, cell(5, 1)))
        val t = i.go(Helper.OWL, ">>"); assertEquals(End.DONE, t.end); assertEquals(cell(4, 1), t.last.raft)
        val back = isle("""
            ........
            .S#ff##.
            ........
            ........
            ........""", Friend(Beast.LAMB, cell(6, 1))).go(Helper.OWL, ">><>"); assertTrue("Auch zurück ist die Fähre da", back.beats.count { it.act == Act.SAIL } == 3)
    }
    @Test fun countingNeedsExactlyEnough() {
        val i = isle("""
            ........
            .SA#....
            ........
            ........
            ........""", Friend(Beast.PIG, cell(3, 1), Wish.APPLE, 3))
        val two = i.go(Helper.OWL, ">oo>"); assertEquals(End.SHORT, two.end); assertEquals(1, two.last.need[0]); assertEquals("Das Ferkel wünscht sich etwas. Noch einen Apfel, bitte.", i.waits(two.last, 0))
        assertEquals("Wer noch einmal holt, wird fertig", End.DONE, i.go(Helper.OWL, ">oo><o>").end); assertEquals("Zu viel schadet nicht", End.DONE, i.go(Helper.OWL, ">oooo>").end)
        assertEquals(End.DONE, i.drive(listOf(Helper.OWL), listOf(listOf(Tile(Go.RIGHT), Tile(Go.TAKE, 3), Tile(Go.RIGHT)))).end)
    }
    @Test fun someoneIsTakenHome() {
        val i = isle("""
            ........
            .S##H...
            ........
            ........
            ........""", Friend(Beast.CALF, cell(2, 1), Wish.HOME, 1, cell(4, 1)))
        val t = i.go(Helper.OWL, ">>>"); assertEquals(End.DONE, t.end); assertEquals(listOf(Act.MOVE, Act.BOARD, Act.MOVE, Act.MOVE, Act.HOME), t.beats.map { it.act })
    }

    /** Jede selbst gebaute Insel ist spielbar, oder der Vorschlag macht sie spielbar. Tausend zufällige Kritzeleien. */
    @Test fun everyOwnIsleCanBePlayedOrMended() {
        val r = Random(5); var mended = 0; var hopeless = 0
        repeat(1000) {
            var i = FRESH; repeat(4 + r.nextInt(30)) { i = i.paint(r.nextInt(CELLS), Paint.entries[r.nextInt(Paint.entries.size)], Beast.entries[r.nextInt(Beast.entries.size)]) }
            assertEquals("Es gibt immer genau einen Hafen", 1, i.starts.size); assertEquals(i, Isle.read(i.write()))
            if (i.friends.isEmpty()) return@repeat
            val who = i.reach(); if (who.isEmpty()) { val m = i.mend(); if (m == null) hopeless++ else { mended++; assertTrue(m.cells.isNotEmpty()); val h = m.isle.reach().first(); assertNotNull(m.isle.write(), m.isle.solve(listOf(h), true)) } } else assertNotNull("${who.first()} ${i.write()}", i.solve(listOf(who.first()), true))
        }
        // Und absichtlich verbaut: rundherum Bäume, Häuser und Wasser.
        repeat(600) { var i = FRESH.paint(r.nextInt(CELLS), Paint.BEAST, Beast.entries.random(r)); repeat(45) { i = i.paint(r.nextInt(CELLS), listOf(Paint.TREE, Paint.HOUSE, Paint.WATER, Paint.TREE).random(r)) }; if (i.friends.isNotEmpty() && i.reach().isEmpty()) { val m = i.mend(); if (m == null) hopeless++ else { mended++; assertNotNull(m.isle.write(), m.isle.solve(listOf(m.isle.reach().first()), true)) } } }
        assertEquals(0, hopeless); assertTrue("$mended", mended > 30)
    }
    @Test fun surprisesAreAlwaysPlayable() { for (n in 0..300) { val i = surprise(n); assertTrue(i.friends.isNotEmpty()); val h = i.reach().firstOrNull(); assertNotNull("$n", h); assertNotNull("$n", i.solve(listOf(h!!), true)) } }
    @Test fun theBridgeIsSuggestedFirst() {
        val m = isle("""
            ........
            .S#.##..
            ........
            ........
            ........""", Friend(Beast.LAMB, cell(5, 1)))
        // Der Otter kommt schon hin; mit einem Felsen dahinter kommt niemand mehr allein durch.
        assertEquals(listOf(Helper.OTTER), m.reach()); val shut = isle("""
            ........
            .S#.R#..
            ........
            ........
            ........""", Friend(Beast.LAMB, cell(5, 1))); val far = shut.with(cell(4, 0), Ground.TREE).with(cell(5, 0), Ground.TREE).with(cell(6, 0), Ground.TREE).with(cell(6, 1), Ground.TREE).with(cell(4, 2), Ground.TREE).with(cell(5, 2), Ground.TREE).with(cell(6, 2), Ground.TREE)
        assertTrue(far.reach().isEmpty()); val fix = far.mend()!!; assertTrue(fix.bridge); assertEquals(listOf(cell(3, 1)), fix.cells); assertTrue(fix.isle.reach().isNotEmpty())
    }

    @Test fun theSaveComesBackTheSame() {
        val trip = Trip(20, listOf(Helper.IBEX), listOf(listOf(Tile(Go.UP), Tile(Go.TAKE, 3))), listOf(Tile(Go.LEFT, 2)), 0, true, listOf(way("><o")))
        val s = State(World(OWN, listOf(Own(9, FRESH)), listOf(0, 4, 29), listOf(0, 1, 2, 3)), Desk(Page.BUILD, 3, 2), trip); assertEquals(s, read(write(s)))
    }
    /** Ein halber, alter oder verdrehter Spielstand nimmt mit, was noch zu lesen ist, und bringt das Spiel nie zu Fall. */
    @Test fun brokenSaves() {
        assertNull(read("")); assertNull(read("Unsinn")); assertEquals(State(), read("inselretter 1"))
        val good = write(State(World(OWN, listOf(Own(9, FRESH)), listOf(1), START_PAINTS), Desk(Page.MAP, 1, 1), Trip(-1, listOf(Helper.OWL), listOf(way(">>")), emptyList(), 0, true))); val r = Random(3)
        assertEquals(2, read(good.replace(OWN[0].isle.cells, "kaputt"))!!.world.own.size)
        repeat(3000) { val cut = StringBuilder(good); repeat(1 + r.nextInt(6)) { val at = 14 + r.nextInt(cut.length - 14); when (r.nextInt(3)) { 0 -> if (at > 20) cut.setLength(at); 1 -> cut[at] = "|;,/-:9Zx\n".random(r); else -> cut.insert(at, "99") }; if (cut.length < 20) return@repeat }
            val s = read(cut.toString()) ?: return@repeat; val p = Play(FakeShelf(s), FakeEars(), false, s.desk.page.name); for (k in 0..3) { p.step(); p.spots(); p.key(app.meinplayer.spiel.Key.entries.random(r)) } }
    }
    @Test fun everySentenceIsReadyMade() { for (m in MISSIONS) { assertTrue(m.say.length < 110); assertFalse("ß" in m.say); assertTrue("null" !in m.isle.story()) }; for (g in Ground.entries) assertTrue(wall(g, Helper.OWL).endsWith("?")) }
}
