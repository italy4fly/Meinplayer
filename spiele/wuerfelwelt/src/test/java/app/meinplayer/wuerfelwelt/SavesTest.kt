package app.meinplayer.wuerfelwelt

import app.meinplayer.spiel.NOTHING_YET
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Was für MeinPlayer als „gebaut“ zählt: Inseln, Pläne und Vorrat, nicht der Blick darauf. */
class SavesTest {
    private fun Child.core() = CubeSaves.core(write(shelf.state!!))
    private fun town() = Child(FakeShelf(FULL)).apply { wait(30); press(Btn.START); wait(30) }

    @Test fun lookingAroundIsNoChange() {
        val c = town(); val before = CubeSaves.core(write(FULL)); with(c) { tap(Btn.TURN); tap(Btn.ZOOM); tap(Btn.PLANS); back(); tap(Btn.MOON); tap(Btn.ISLES); tap(Btn.ISLE, 1); wait(60); tap(Btn.SHOVEL); tap(Btn.MOON); tap(Btn.FINISH); wait(200); p.back(); restart() }
        assertEquals(2, c.shelf.state!!.open); assertNotEquals(write(FULL), write(c.shelf.state!!)); assertEquals(before, c.core())
        val s = c.shelf.state!!; assertEquals(before, CubeSaves.core(write(s.copy(night = !s.night, lead = Lead.FREE, way = true, view = View(3, Zoom.FAR, 2f, 3f), hand = null, undo = mapOf(1 to listOf(Edit(at(1, 1, 5), Block.AIR, TOWN[at(1, 1, 5)])))))))
    }
    @Test fun oneCubeIsAChange() { val c = town(); val before = c.core(); c.tap(Btn.SHOVEL); c.top(Land.MEADOW.treasure[0]); assertNotEquals(before, c.core()) }
    @Test fun anUntouchedStartIsNothing() {
        val c = Child(); c.wait(30); c.press(Btn.START); c.wait(600); c.tap(Btn.MOON); c.tap(Btn.GO_ON); c.p.hidden(); c.restart(); assertEquals("", CubeSaves.core(write(c.p.s))); assertEquals("", CubeSaves.core(write(State()))); assertEquals(NOTHING_YET, CubeSaves.line(write(State()))); assertNull(CubeSaves.core("Unsinn")); assertNull(CubeSaves.core("")); assertEquals(NOTHING_YET, CubeSaves.line("Unsinn"))
    }
    /** Auf zwei Geräten in anderer Reihenfolge entdeckt ist dasselbe. */
    private fun <T> Collection<T>.back() = reversed().toCollection(LinkedHashSet())
    @Test fun theOrderDoesNotMatter() { assertEquals(CubeSaves.core(write(FULL)), CubeSaves.core(write(FULL.copy(stock = FULL.stock.keys.back().associateWith { FULL.stock[it]!! }, done = FULL.done.back())))) }
    @Test fun aSaveOf47IsStillWhole() {
        val old = javaClass.getResource("/stand-4.7.txt")!!.readText(); val s = read(old)!!; assertEquals(FULL.isles, s.isles); assertEquals(FULL.done, s.done); assertEquals(1, s.away.size); assertTrue("Damals gab es noch keine wartenden Pläne", (s.isles + s.away).all { it.waiting.isEmpty() }); assertEquals(FULL.stock, s.stock); assertEquals(CubeSaves.core(old), CubeSaves.core(write(s))); assertTrue(CubeSaves.line(old), Regex("3 Inseln, \\d+ Würfel verändert, 5 Pläne fertig").matches(CubeSaves.line(old)))
    }
    @Test fun parentsReadWhatIsInside() { assertEquals("1 Insel, 1 Würfel verändert", CubeSaves.line(write(State(listOf(Isle(1, Land.MEADOW, Land.MEADOW.fresh.with(Edit(at(1, 1, 9), Block.AIR, Block.RED)))))))) }
}
