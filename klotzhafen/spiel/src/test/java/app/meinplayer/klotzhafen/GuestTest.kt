package app.meinplayer.klotzhafen

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

/** Besuch im Hafen: Er geht mit Kiro spazieren, steht ihm nie im Weg und ändert am Hafen nichts. */
class GuestTest {
    @Test fun theVisitorNeverSitsOnKiro() {
        for (town in listOf(Town.EMPTY, VILLAGE, build(Kind.STONE at (0 to 3), Kind.ROOF at (0 to 3)), build(Kind.STONE at (0 to 7)))) {
            val life = Life(town, false).also { it.welcome() }; val g = life.guest!!
            fun apart(when_: String) = assertTrue("$when_: ${g.x} und ${life.kiro.x}", abs(g.x - life.kiro.x) > 1f)
            apart("am Anfang"); life.tour(); var n = 0; while ((life.kiro.running || g.running || n < 60) && n++ < 9000) life.step(); assertTrue("Beide kommen an", n < 9000); apart("nach der Runde")
        }
    }
    @Test fun withoutAVisitorNothingChanges() {
        val ears = FakeEars(); val shelf = FakeShelf(listOf(VILLAGE)); val p = Play(shelf, ears, false); assertNull(p.life.guest); p.greet(); assertEquals("Hallo. Schön, dass du da bist. Dein Hafen ist noch da.", ears.said.last())
        Play(shelf, ears, false, guest = "Sonnenflitz").greet(); assertEquals("Hallo. Schön, dass du da bist. Schau, Sonnenflitz ist zu Besuch.", ears.said.last()); assertEquals("Der Besuch baut nichts", VILLAGE.pieces, shelf.states!!.single().pieces)
    }
}
