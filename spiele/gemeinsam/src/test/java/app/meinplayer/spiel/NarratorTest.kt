package app.meinplayer.spiel

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Die Erzählerin ohne Gerät: was sie wann abspielt, mit einer Uhr zum Vorstellen. */
class NarratorTest {
    private var now = 0L; private val due = ArrayList<Pair<Long, () -> Unit>>(); private val log = ArrayList<String>(); private var ended = 0
    private var slow = 50L; private val broken = HashSet<String>(); private val open = HashSet<Int>(); private val lost = ArrayList<String>()
    private fun later(ms: Long, act: () -> Unit) { due += now + ms to act }
    private fun pass(ms: Long) { val end = now + ms; while (true) { val next = due.filter { it.first <= end }.minByOrNull { it.first } ?: break; due -= next; now = next.first; next.second() }; now = end }
    private val clips = object : Clips {
        val names = ArrayList<String>()
        override fun load(key: String, ready: (Int?) -> Unit) { names += key; val id = names.lastIndex; later(slow) { if (key in broken) ready(null) else { open += id; ready(id) } } }
        override fun play(clip: Int) { assertTrue(clip in open); log += "$now ${names[clip]}" }
        override fun stop() { log += "$now still" }
        override fun drop(clip: Int) { assertTrue("Zweimal weggeräumt", open.remove(clip)) }
        override fun close() { log += "zu" }
    }
    private val n = Narrator(clips, ::later, lost::add) { ended++ }
    private fun takes(vararg s: String) = s.map { Take(it, 1000) }

    @Test fun oneAfterTheOtherWithABreath() {
        n.say(takes("a", "b", "c"), false); pass(20); assertEquals(listOf("0 still"), log); pass(6000)
        assertEquals(listOf("0 still", "50 a", "${50 + 1000 + PAUSE} b", "${50 + 2 * (1000 + PAUSE)} c"), log); assertEquals(1, ended); assertTrue("Alles aufgeräumt", open.isEmpty())
    }
    @Test fun theLastOneWins() {
        n.say(takes("a", "b"), false); pass(300); n.say(takes("c"), false); pass(5000)
        assertEquals(listOf("0 still", "50 a", "300 still", "350 c"), log); assertEquals("Der abgebrochene Text meldet kein Ende", 1, ended); assertTrue(open.isEmpty())
    }
    @Test fun quickFingersLeaveNothingBehind() { repeat(20) { n.say(takes("x$it", "y"), false); pass(10) }; pass(9000); assertEquals(listOf("x19", "y"), log.filter { "still" !in it }.map { it.substringAfter(' ') }); assertTrue(open.isEmpty()); assertEquals(1, ended) }
    @Test fun politeSentencesWaitTheirTurn() { n.say(takes("a"), false); pass(100); n.say(takes("b"), true); pass(5000); assertEquals(listOf("a", "b"), log.drop(1).map { it.substringAfter(' ') }); assertEquals(1, ended) }
    @Test fun aBrokenRecordingBlocksNobody() { broken += listOf("a", "c"); n.say(takes("a", "b", "c"), false); pass(5000); assertEquals(listOf("b"), log.drop(1).map { it.substringAfter(' ') }); assertEquals(listOf("a", "c"), lost); assertEquals(1, ended); n.say(takes("a"), false); pass(100); assertEquals("Auch wenn gar nichts klingt, hört das Sprechen auf", 2, ended) }
    @Test fun silenceIsImmediate() { n.say(takes("a", "b"), false); pass(200); n.stop(); pass(9000); assertEquals("200 still", log.last()); assertEquals(0, ended); assertTrue(open.isEmpty()); n.close(); assertEquals("zu", log.last()) }

    // --- Stücke und Verzeichnis ---

    @Test fun textsFallApartTheSameWayEverywhere() {
        assertEquals(listOf("Hallo. Schön, dass du da bist.", "Dein Hafen ist noch da."), units("Hallo. Schön, dass du da bist. Dein Hafen ist noch da."))
        assertEquals(listOf("Magst du eine Treppe für Kiro bauen?", "Eins, zwei, drei."), units("Magst du eine Treppe für Kiro bauen? Eins, zwei, drei."))
        assertEquals(listOf("Oh, wie schön. Danke."), units("Oh, wie schön. Danke.")); assertEquals(listOf("Zusammen geht es. Hau ruck!"), units("Zusammen geht es. Hau ruck!")); assertEquals(listOf("Rot."), units("Rot.")); assertTrue(units("  ").isEmpty())
        // Derselbe Schlüssel wie in werkzeug/stimme.
        assertEquals("sf9e140bd0247", key("Hallo."))
    }
    @Test fun aTextIsReadWholeOrNotAtAll() {
        val t = Takes.read(listOf("${key("Guten Morgen.")} 900", "${key("Es ist hell und schön.")} 1500", "Unsinn", "s1 zwei", "${key("Rot.")} 0"))
        assertEquals(900 + PAUSE + 1500, t.of("Guten Morgen. Es ist hell und schön.")!!.millis()); assertNull(t.of("Guten Morgen. Und jetzt fehlt etwas.")); assertNull(t.of("Rot.")); assertNull(t.of("")); t.lost(key("Guten Morgen.")); assertNull(t.of("Guten Morgen."))
    }
}
