package app.meinplayer.core

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ProgramSearchTest {
    private fun channel(name: String) = LiveChannel(name.lowercase(), name, null, 1, emptyList(), listOf(LiveVariant(name.hashCode(), name, Quality.HD, false, 0, false, null)), false)
    private fun show(title: String, start: Long, length: Long = 60) = Program(title, "Text", start, start + length, null, false)
    private val a = channel("Das Erste"); private val b = channel("ZDF")
    private val all = listOf(a, b)
    private var reads = 0
    private val guide = mutableMapOf(
        a to listOf(show("Tatort: Böse Stadt", 100), show("Tagesschau", 200), show("Tatort", 5000)),
        b to listOf(show("Der Tatort-Reiniger", 120), show("Kommissarin Lucas", 130), show("Tatort: Alt", 10, 20)),
    )
    private val search = ProgramSearch { reads++; guide.getValue(it) }
    private fun find(q: String, now: Long = 110, of: Any = 1) = runBlocking { search.find(q, all, of, now) }.map { it.program.title }

    @Test fun findsWhatRunsNowFirstAndForgetsThePast() = assertEquals(listOf("Tatort: Böse Stadt", "Tatort", "Der Tatort-Reiniger"), find("tatort"))
    @Test fun umlautsAndSeveralWords() { assertEquals(listOf("Tatort: Böse Stadt"), find("bose tatort")); assertEquals(listOf("Kommissarin Lucas"), find("Luca")) }
    @Test fun oneLetterIsNoQuestion() = assertTrue(find("t").isEmpty())
    @Test fun readsTheGuideOnlyOnceUntilThereIsANewOne() {
        find("tatort"); find("tages"); assertEquals(2, reads)
        guide[b] = listOf(show("Neu im Programm", 300)); assertTrue(find("neu").isEmpty())
        assertEquals(listOf("Neu im Programm"), find("neu", of = 2)); assertEquals(4, reads)
    }
    @Test fun preparedInAdvanceItIsReadyForEveryLetter() { runBlocking { search.prepare(all, 1) }; find("ta"); find("tat"); assertEquals(2, reads) }
    @Test fun forgettingItMeansReadingAgain() { find("ta"); search.forget(); assertEquals(3, find("tatort").size); assertEquals(4, reads) }
    @Test fun regionalEditionsDoNotFillTheList() {
        val many = (1..9).map { channel("WDR $it") }
        val hits = runBlocking { ProgramSearch { listOf(show("Lokalzeit", 500)) }.find("lokal", many, 1, 0) }
        assertEquals(listOf("WDR 1", "WDR 2", "WDR 3"), hits.map { it.channel.name })
    }
}
