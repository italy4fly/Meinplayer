package app.meinplayer.inselretter

import app.meinplayer.spiel.NOTHING_YET
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Was für MeinPlayer als „gebaut“ zählt: eigene Inseln, geholfene Tiere und Wagenfarben. */
class SavesTest {
    private val shelf = FakeShelf()
    private fun play() = Play(shelf, FakeEars(), false)
    private fun Play.go(k: Btn, n: Int = 0) { assertTrue("$k $n fehlt auf $page $mode", spots().any { it.id == Id(k, n) }); tap(Id(k, n)) }
    private fun Play.home() { while (page != Page.HOME) go(Btn.HOME) }
    private fun core() = RescueSaves.core(write(shelf.state!!))

    @Test fun lookingAroundAndPlanningIsNoChange() {
        shelf.state = FULL; val before = core(); val p = play(); p.go(Btn.START); p.go(Btn.SEA); p.go(Btn.NEXT); p.go(Btn.PREV); p.go(Btn.MISSION, p.onChart.first); p.go(Btn.CHECK); p.go(Btn.ARROW, Go.RIGHT.ordinal); assertTrue(shelf.state!!.trip != null); p.home(); p.go(Btn.SHELF); p.go(Btn.ISLE, 0); p.home()
        p.go(Btn.MOON); p.go(Btn.FINISH); p.go(Btn.WAKE); play().go(Btn.START); assertEquals(before, core())
    }
    @Test fun helpingAndBuildingIsAChange() {
        shelf.state = FULL; val before = core(); val p = play(); p.go(Btn.START); p.go(Btn.SHELF); p.go(Btn.ISLE, 0); p.go(Btn.EDIT); p.go(Btn.DICE); assertNotEquals(before, core()); p.go(Btn.UNDO); assertEquals(before, core())
        assertNotEquals(before, RescueSaves.core(write(FULL.copy(world = FULL.world.helped(20))))); assertNotEquals(before, RescueSaves.core(write(FULL.copy(world = FULL.world.without(OWN[0])))))
        assertEquals("Die Reihenfolge ist gleich", before, RescueSaves.core(write(FULL.copy(world = FULL.world.copy(done = FULL.world.done.reversed())))))
    }
    @Test fun anUntouchedStartIsNothing() {
        val p = play(); p.go(Btn.START); p.go(Btn.CHECK); p.go(Btn.ARROW, Go.RIGHT.ordinal); assertEquals("", core()); assertEquals(NOTHING_YET, RescueSaves.line(write(shelf.state!!))); assertNull(RescueSaves.core("Unsinn")); assertNull(RescueSaves.core("")); assertEquals(NOTHING_YET, RescueSaves.line("Unsinn"))
    }
    @Test fun aSaveOf47IsStillWhole() {
        val old = javaClass.getResource("/stand-4.7.txt")!!.readText(); val s = read(old)!!; assertEquals(FULL.world.copy(away = listOf(OWN[0].copy(id = 9))), s.world); assertEquals(old, write(s)); assertEquals("3 eigene Inseln, 14 Tieren geholfen", RescueSaves.line(old))
    }
    @Test fun parentsReadWhatIsInside() { assertEquals("1 eigene Insel, 1 Tier geholfen", RescueSaves.line(write(State(World(OWN.take(1), done = listOf(4)))))); assertEquals("1 weggelegte Insel", RescueSaves.line(write(State(World(away = OWN.take(1)))))) }
}
