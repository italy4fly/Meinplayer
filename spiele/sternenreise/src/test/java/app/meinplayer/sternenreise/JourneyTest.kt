package app.meinplayer.sternenreise

import app.meinplayer.spiel.Allowance
import app.meinplayer.spiel.Time
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Spielzeit, Abend und der Weg hinaus, ohne Bild und Ton. */
class JourneyTest {
    private var time = Time.ENOUGH; private var spent = 0L; private var now = 0L
    private val stage = object : Stage { val ran = mutableListOf<String>(); val said = mutableListOf<String>(); override var speaking = false; override fun run(script: String) { ran += script }; override fun say(text: String, after: Boolean) { said += text } }
    private fun journey(over: Boolean = false, counts: Boolean = true, round: String = "") = Journey(stage, if (counts) Allowance { spent += it; time } else null, over, round) { now }
    private fun Journey.wait(seconds: Int) = repeat(seconds) { now += 1000; second() }

    @Test fun timeCountsOnlyWhilePlaying() {
        val j = journey(); j.wait(10); assertEquals(10_000, spent)
        j.at("parents"); j.wait(10); assertEquals("Die Eltern verbrauchen nichts", 10_000, spent); j.at("home")
        j.askParents(); j.wait(5); assertEquals(10_000, spent); j.parents(false)
        j.wait(200); assertTrue("Liegt das Gerät nur da, spielt niemand", spent in 60_000..90_000); j.touch(); val before = spent; j.wait(5); assertEquals(before + 5000, spent)
    }

    @Test fun theTaskMayBeFinishedAndThenItIsEvening() {
        val j = journey(); j.at("aufgabe"); time = Time.SOON; j.wait(1); time = Time.ENOUGH; assertEquals(listOf(SOON_WORDS), stage.said); assertEquals(SOON_WORDS, j.words); assertTrue(j.more)
        time = Time.OVER; j.wait(1); assertTrue(j.ending); assertTrue("Noch darf etwas anfangen", j.more); j.wait(20); assertTrue(j.dark in .4f..0.6f); j.wait(25); assertFalse(j.night); assertFalse("Jetzt fängt nichts Neues mehr an", j.more); assertEquals(1f, j.dark, 0f)
        j.at("abend"); assertTrue(j.night); assertTrue(j.over); assertEquals(NIGHT_WORDS, stage.said.last()); assertTrue(stage.ran.last().contains("__pause"))
        // Hinaus erst nach einem Augenblick, damit man die Gutenacht sieht.
        j.back(); assertFalse(j.closed); now += 2000; j.back(); assertTrue(j.closed)
    }

    @Test fun atTheStartPageTheEveningComesByItself() { val j = journey(); time = Time.OVER; j.wait(39); assertFalse(j.night); j.wait(3); assertTrue(j.night) }
    @Test fun nobodyHoldsTheEveningBackForever() { val j = journey(); j.at("aufgabe"); time = Time.OVER; repeat(90) { j.touch(); j.wait(1) }; assertTrue(j.night) }
    @Test fun aSentenceIsHeardToItsEnd() { val j = journey(); time = Time.OVER; stage.speaking = true; j.wait(60); assertFalse(j.night); stage.speaking = false; j.wait(1); assertTrue(j.night) }

    @Test fun moreTimeWakesTheRocket() {
        val j = journey(over = true); assertTrue(j.night); assertEquals(ASLEEP_WORDS, j.words); assertFalse(j.more); j.wake(); assertTrue("Ohne Zeit bleibt sie im Bett", j.night)
        j.morning(); assertTrue(j.night); assertFalse(j.over); j.wake(); assertFalse(j.night); assertTrue(j.more); assertEquals(RESUME, stage.ran.last()); assertNull(j.words)
    }
    @Test fun withoutCountingItNeverGetsDark() { val j = journey(counts = false); time = Time.OVER; j.wait(4000); assertEquals(0, spent); assertFalse(j.ending); assertTrue(j.more); j.at("abend"); assertFalse(j.night) }

    @Test fun backGoesHomeFirst() {
        val j = journey(); j.at("aufgabe"); assertFalse(j.greeting); j.back(); assertFalse(j.closed); assertTrue(stage.ran.last().contains("__back")); j.at("home"); j.askParents(); j.back(); assertFalse(j.closed); assertFalse(j.asking); j.back(); assertTrue(j.closed)
    }
    /** Hängt die Seite, darf „Zurück“ nicht ins Leere gehen. */
    @Test fun aPageThatHangsLetsTheChildOut() {
        val j = journey(); j.at("aufgabe"); j.back(); now += 500; j.back(); assertFalse("Schnell hintereinander zählt nicht", j.closed); now += 1500; j.back(); assertTrue(j.closed)
        val k = journey(); k.at("aufgabe"); k.back(); k.at("home"); k.at("intro"); now += 60_000; k.back(); assertFalse("Sie hatte geantwortet", k.closed)
    }
    @Test fun theRoundIsRemembered() {
        val j = journey(); assertEquals("", j.place); j.at("aufgabe", "{r}"); assertEquals("{r}", j.place); j.restarts(); assertEquals("home", j.where); assertEquals("{r}", j.round); j.at("home"); assertEquals("", j.place)
        journey(round = "{r}").let { assertEquals("{r}", it.round); assertFalse("Wer weiterspielt, wird nicht noch einmal begrüsst", it.greeting) }
    }
    @Test fun parentsOnlyWithTheRightPin() { val j = journey(); j.askParents(); assertTrue(j.asking); j.parents(false); assertTrue(stage.ran.isEmpty()); j.askParents(); j.parents(true); assertTrue(stage.ran.last().contains("__parents")) }
    @Test fun troubleNeverLocksAnyoneIn() { val j = journey(); j.at("aufgabe"); j.fails(Trouble.FAILED); j.wait(5); assertEquals(0, spent); j.back(); assertTrue(j.closed) }
}
