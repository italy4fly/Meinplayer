package app.meinplayer.heldenkino

import app.meinplayer.spiel.NOTHING_YET
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Was für MeinPlayer als „gebaut“ zählt: nur Helden und Filme. */
class SavesTest {
    private val shelf = FakeShelf()
    private fun play() = Play(shelf, FakeEars(), false)
    private fun Play.go(k: Btn, n: Int = 0) { assertTrue("$k $n fehlt auf $page", spots().any { it.id == Id(k, n) }); tap(Id(k, n)) }
    private fun core() = CinemaSaves.core(write(shelf.state!!))

    @Test fun lookingAroundIsNoChange() {
        shelf.state = FULL; val before = core(); val p = play(); p.go(Btn.START); p.go(Btn.SHELF); p.go(Btn.REEL, 1); p.go(Btn.EDIT); p.go(Btn.PANEL, 1); p.go(Btn.TAB, Tab.GUEST.ordinal); p.go(Btn.MORE); p.go(Btn.HOME); p.go(Btn.WORKSHOP); p.go(Btn.HERO, 0); p.go(Btn.EDIT); p.go(Btn.AREA, Area.HAIR.ordinal); p.go(Btn.HOME)
        p.go(Btn.MOON); p.go(Btn.FINISH); p.go(Btn.WAKE); play().go(Btn.START); assertNotEquals(write(FULL), write(shelf.state!!.copy(desk = shelf.state!!.desk.copy(area = Area.HAIR)))); assertEquals(before, core())
        // Ein fertiger Film darf auch laufen.
        val q = play(); q.go(Btn.START); q.go(Btn.SHELF); q.go(Btn.REEL, 0); q.go(Btn.WATCH); var n = 0; while (q.page == Page.SHOW && n++ < 9000) q.step(); assertEquals(before, core())
    }
    @Test fun oneTouchIsAChange() {
        shelf.state = FULL; val before = core(); val p = play(); p.go(Btn.START); p.go(Btn.WORKSHOP); p.go(Btn.HERO, 3); p.go(Btn.EDIT); p.go(Btn.OPTION, 2); assertNotEquals(before, core()); p.go(Btn.UNDO); assertEquals(before, core())
        p.go(Btn.DONE); p.go(Btn.AWAY); assertNotEquals(before, core())
    }
    @Test fun anUntouchedStartIsNothing() {
        val p = play(); p.go(Btn.START); p.go(Btn.AREA, 2); p.go(Btn.HOME); p.go(Btn.SHELF); assertEquals("", core()); assertEquals(NOTHING_YET, CinemaSaves.line(write(shelf.state!!))); assertNull(CinemaSaves.core("Unsinn")); assertNull(CinemaSaves.core("")); assertEquals(NOTHING_YET, CinemaSaves.line("Unsinn"))
    }
    @Test fun aSaveOf47IsStillWhole() {
        val old = javaClass.getResource("/stand-4.7.txt")!!.readText(); val s = read(old)!!; assertEquals(FULL.world.copy(away = listOf(HEROES[0].copy(id = 9)), stored = listOf(FILMS[0].copy(id = 9))), s.world); assertEquals(old, write(s)); assertEquals("4 Helden, 2 Filme", CinemaSaves.line(old))
    }
    @Test fun parentsReadWhatIsInside() { assertEquals("1 Held", CinemaSaves.line(write(State(World(HEROES.take(1)), Desk())))); assertEquals("2 Weggelegte", CinemaSaves.line(write(State(World(away = HEROES.take(2)), Desk())))) }
}
