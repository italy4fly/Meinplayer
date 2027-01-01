package app.meinplayer.spiel

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Was alle Spiele gemeinsam haben: der Weg des Rahmens und der Feierabend. */
class FrameTest {
    private val spots = listOf(Spot("a", 0f, 0f), Spot("b", 1f, 0f), Spot("c", 0f, 1f), Spot("d", 1.4f, 1f))
    @Test fun arrowsGoToTheNearestNeighbour() {
        assertEquals("b", spots.next("a", Key.RIGHT)); assertEquals("c", spots.next("a", Key.DOWN)); assertEquals("d", spots.next("b", Key.DOWN)); assertEquals("b", spots.next("d", Key.UP))
        assertEquals("OK bewegt nichts", "a", spots.next("a", Key.OK)); assertEquals("Am Rand bleibt der Rahmen stehen", "a", spots.next("a", Key.LEFT)); assertEquals("a", spots.next("a", Key.UP))
        assertEquals("Ein verschwundener Knopf führt zum ersten", "a", spots.next("weg", Key.DOWN)); assertEquals("x", emptyList<Spot<String>>().next("x", Key.DOWN))
    }

    /** Ein Spiel hält genau den Platz frei, den Radio und Senderknopf wirklich brauchen. */
    @Test fun theRadioStaysInItsCorner() {
        for (tv in listOf(false, true)) for (two in listOf(false, true)) for (slim in listOf(false, true)) RadioCorner(tv, two).let { r -> val b = r.box(540f, slim)
            assertEquals(r.edge, b.x); assertEquals(540f - r.edge, b.bottom); assertEquals(r.wide(slim), b.right); assertEquals(540f - r.high(slim), b.y); assertEquals(if (two) 2 * r.size + RadioCorner.GAP else r.size, maxOf(b.w, b.h)); assertEquals(r.size, minOf(b.w, b.h)) }
    }

    private var time = Time.ENOUGH; private var spent = 0L
    private fun evening(over: Boolean = false) = Evening({ spent += it; time }, over, 100)
    private fun Evening.go(n: Int, held: Boolean = false, busy: Boolean = false, touch: Boolean = false): List<Turn> = (1..n).map { if (touch) touch(); step(true, true, held, busy, "bald") }.filter { it != Turn.NONE }

    @Test fun announcedDuskAndNight() {
        val e = evening(); assertTrue(e.go(600).isEmpty()); assertEquals(10_000, spent)
        time = Time.SOON; assertEquals(listOf(Turn.SOON), e.go(60)); assertEquals("bald", e.words); assertFalse(e.ending)
        time = Time.OVER; e.touch(); assertEquals(listOf(Turn.DUSK), e.go(60)); assertTrue(e.ending)
        assertEquals("Wer nichts mehr tut, für den wird es bald Nacht", Turn.NIGHT, e.go(60 * 5).first()); e.night("gute Nacht"); assertTrue(e.over); assertEquals("gute Nacht", e.words)
        e.morning(); assertFalse(e.over); assertNull(e.words)
    }
    /** Mitten im Tun wird niemand unterbrochen, aber endlos hinausschieben lässt sich der Abend auch nicht. */
    @Test fun aBusyChildFinishesFirst() {
        time = Time.OVER; val e = evening(); e.go(60); assertTrue(e.go(60 * 30, touch = true).isEmpty()); assertEquals(Turn.NIGHT, e.go(60 * 30, touch = true).first())
    }
    /** Der Knopf vom Radio hängt daran: Er muss von selbst verschwinden, auch wenn sich sonst nichts ändert. */
    @Test fun thePictureLearnsOfTheDusk() {
        val e = evening(); var told = 0; val watch = androidx.compose.runtime.snapshots.SnapshotStateObserver { it() }; watch.start()
        watch.observeReads(Unit, { told++ }) { e.ending }; time = Time.OVER; e.go(60); androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications(); watch.stop(); assertTrue(e.ending); assertEquals(1, told)
    }
    /** Liegt etwas vor dem Satz, kommt er danach. Geht das Kind vorher weg, hört es ihn im nächsten Spiel: Die Spielzeit gilt erst als angesagt, wenn er dasteht. */
    @Test fun theAnnouncementWaitsAndIsNotLost() {
        var said = false; val home = object : Allowance { override fun spend(ms: Long) = if (said) Time.ENOUGH else { said = true; Time.SOON }; override fun later(): Boolean { said = false; return true } }
        fun Evening.run(free: Boolean) = (1..600).map { step(true, free, false, false, "bald") }.count { it == Turn.SOON }
        val a = Evening(home, false, 100); assertEquals(0, a.run(false)); assertNull(a.words); assertFalse("Noch hat es niemand gehört", said)
        val b = Evening(home, false, 100); assertEquals("Im nächsten Spiel", 1, b.run(true)); assertEquals("bald", b.words); assertTrue(said); assertEquals("Und nur dort", 0, a.run(true))
        said = false; val c = Evening(home, false, 100); assertEquals(0, c.run(false)); assertEquals("Auch hier, sobald Platz ist", 1, c.run(true)); assertEquals(0, c.run(true))
    }
    /** Wer nur einmal meldet und sich nicht darum kümmert, für den merkt es sich weiterhin das Spiel. */
    @Test fun withoutLaterTheGameRemembersIt() {
        var n = 0; val e = Evening({ if (++n == 3) Time.SOON else Time.ENOUGH }, false, 100); repeat(600) { assertEquals(Turn.NONE, e.step(true, false, false, false, "bald")) }; assertNull(e.words)
        assertEquals(Turn.SOON, e.step(true, true, false, false, "bald")); assertEquals("bald", e.words); e.morning(); assertNull(e.words)
    }
    @Test fun anIdleDeviceSpendsNothing() { val e = evening(); e.go(IDLE * 3); assertTrue(spent <= IDLE / 60 * 1000L) }
    @Test fun withoutALimitThereIsNoEvening() { val e = Evening(null, false, 1); repeat(9999) { assertEquals(Turn.NONE, e.step(true, true, false, false, "")) } }
}
