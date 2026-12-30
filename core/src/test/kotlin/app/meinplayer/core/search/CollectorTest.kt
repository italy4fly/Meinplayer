package app.meinplayer.core.search

import app.meinplayer.core.MovieDetails
import app.meinplayer.core.XtreamException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.RandomAccessFile

@OptIn(ExperimentalCoroutinesApi::class)
class CollectorTest {
    @get:Rule val tmp = TemporaryFolder()
    private val file get() = File(tmp.root, "suche/x.gz")
    private val ready = MutableStateFlow(false)
    private val asked = ArrayList<Pair<Int, Long>>()
    private val details = MovieDetails("Eine wahre Geschichte.", "Drama", "Michael Herbig, Christian Tramitz", "Sky du Mont", 5400, null, null, 2001, null)
    private val hour = 3_600_000L; private val day = 24 * hour; private val start = 20_000 * day + 8 * hour

    private fun TestScope.collector(store: FactStore, perDay: Int = 5, films: Int = 1000, answer: suspend (Int) -> MovieDetails? = { details }) =
        Collector(store, { s -> (1..films).firstOrNull { s.of("movie:$it", "Film $it") == null }?.let { Collector.Wanted(it, "Film $it") } }, { asked += it to currentTime; answer(it) }, { start + currentTime }, { 0 }, { 0.5 }, perDay)

    @Test fun `eine Anfrage aufs Mal, lange Pausen, am Tag nur so viele`() = runTest {
        val store = FactStore(file).open(); backgroundScope.launch { collector(store).run(ready) }
        advanceTimeBy(5 * hour); assertTrue("Ohne Erlaubnis geschieht nichts", asked.isEmpty())
        ready.value = true; advanceTimeBy(Collector.CALM - 1); runCurrent(); assertTrue(asked.isEmpty()); advanceTimeBy(2); assertEquals(1, asked.size)
        advanceTimeBy(6 * hour); assertEquals(5, asked.size); assertTrue(asked.zipWithNext().all { (a, b) -> b.second - a.second >= Collector.PAUSE })
        assertEquals(listOf("Michael Herbig", "Christian Tramitz"), store.of("movie:1", "Film 1")!!.cast); assertEquals(listOf(Cues.TRUE), store.of("movie:1", "Film 1")!!.cues)
        advanceTimeBy(7 * hour); assertEquals("Nach Mitternacht geht es weiter", 10, asked.size)
    }

    @Test fun `Neustarts und kurzes Öffnen umgehen die Tagesmenge nicht`() = runTest {
        repeat(4) { val store = FactStore(file).open(); val job = launch { collector(store).run(ready) }; ready.value = true; advanceTimeBy(10 * 60_000); ready.value = false; runCurrent(); job.cancel() }
        assertEquals(5, asked.size)
        val store = FactStore(file).open(); backgroundScope.launch { collector(store, perDay = 999).run(ready) }
        repeat(50) { ready.value = true; advanceTimeBy(60_000); ready.value = false; advanceTimeBy(1_000) }; assertEquals("Wer nur kurz hineinschaut, löst nichts aus", 5, asked.size)
    }

    @Test fun `schaut jemand, bricht auch die laufende Anfrage ab`() = runTest {
        var cut = false; val store = FactStore(file).open()
        backgroundScope.launch { collector(store) { try { awaitCancellation() } finally { cut = true } }.run(ready) }
        ready.value = true; advanceTimeBy(Collector.CALM + 1); assertEquals(1, asked.size); assertFalse(cut)
        ready.value = false; runCurrent(); assertTrue(cut); assertEquals(0, store.size); assertEquals("Sie zählt trotzdem", 1, store.diary.asked); advanceTimeBy(hour); assertEquals(1, asked.size)
        assertEquals("Und ist gesichert", 1, FactStore(file).open().diary.asked)
    }

    @Test fun `eine Ablehnung beendet es bis morgen, auch über einen Neustart`() = runTest {
        for (kind in listOf(XtreamException.Kind.AUTH, XtreamException.Kind.SERVER, XtreamException.Kind.EXPIRED, XtreamException.Kind.FORMAT)) {
            file.delete(); asked.clear(); ready.value = true
            val job = launch { collector(FactStore(file).open(), 50) { throw XtreamException(kind, "x") }.run(ready) }
            advanceTimeBy(3 * hour); assertEquals("$kind", 1, asked.size); job.cancel(); runCurrent()
            val again = launch { collector(FactStore(file).open(), 50).run(ready) }; advanceTimeBy(20 * hour); assertEquals("$kind", 1, asked.size); advanceTimeBy(4 * hour); assertTrue("$kind", asked.size > 1); again.cancel(); runCurrent()
        }
    }

    @Test fun `fehlt das Netz, eine Stunde Ruhe, beim zweiten Mal bis morgen`() = runTest {
        backgroundScope.launch { collector(FactStore(file).open(), 50) { throw XtreamException(XtreamException.Kind.NETWORK, "x") }.run(ready) }; ready.value = true
        advanceTimeBy(50 * 60_000); assertEquals(1, asked.size); advanceTimeBy(30 * 60_000); assertEquals(2, asked.size); advanceTimeBy(12 * hour); assertEquals(2, asked.size)
    }

    @Test fun `weiss der Anbieter nichts, fragt niemand weiter`() = runTest {
        backgroundScope.launch { collector(FactStore(file).open(), 50) { null }.run(ready) }; ready.value = true
        advanceTimeBy(8 * hour); assertEquals(Collector.POINTLESS, asked.size); assertEquals("Und nie zweimal dasselbe", asked.size, asked.map { it.first }.toSet().size)
    }

    @Test fun `ist alles bekannt oder der Platz voll, ist Schluss`() = runTest {
        val store = FactStore(file, most = 3).open(); backgroundScope.launch { collector(store, 50).run(ready) }; ready.value = true
        advanceTimeBy(5 * hour); assertEquals(3, asked.size)
    }

    @Test fun `derselbe Film unter mehreren Nummern kostet nur eine Frage`() = runTest {
        val store = FactStore(file).open(); var given = false
        backgroundScope.launch { Collector(store, { if (given) null else Collector.Wanted(1, "Film 1", listOf(2 to "Film 1 4K")).also { given = true } }, { asked += it to 0L; details }, { start + currentTime }, { 0 }).run(ready) }; ready.value = true
        advanceTimeBy(hour); assertEquals(1, asked.size); assertEquals(2, store.size); assertEquals("Drama", store.of("movie:2", "Film 1 4K")!!.genre)
    }

    // ---- Das Gemerkte ----

    private fun fact(i: Int, own: Boolean = false) = Fact.of(i, "Film $i", details, start, own)

    @Test fun `übersteht Neustart, kaputte Datei und volle Ablage`() {
        FactStore(file).open().let { s -> repeat(500) { s.put(fact(it)) }; s.note { it.copy(day = 7, asked = 3) }; s.save() }
        FactStore(file).open().let { assertEquals(500, it.size); assertEquals(3, it.diary.asked); assertEquals(fact(4), it.of("movie:4", "Film 4")); assertEquals("Neue Nummer, anderer Film", null, it.of("movie:4", "Anderer Film")) }
        assertFalse(File(file.path + ".tmp").exists())
        val whole = file.length(); RandomAccessFile(file, "rw").use { it.setLength(whole * 3 / 4) }
        FactStore(file).open().let { assertTrue("Der Anfang ist noch zu brauchen", it.size in 50..499); it.put(fact(900)); it.save() }
        assertTrue(FactStore(file).open().of("movie:900", "Film 900") != null)
        file.writeBytes(ByteArray(300) { 7 }); assertEquals(0, FactStore(file).open().size)
        file.writeBytes(ByteArray(0)); assertEquals(0, FactStore(file).open().size)
        val small = FactStore(File(tmp.root, "klein.gz"), most = 10).open(); small.put(fact(1, own = true)); for (i in 2..30) small.put(fact(i))
        assertEquals(10, small.size); assertTrue("Selbst Geöffnetes bleibt am längsten", small.of("movie:1", "Film 1") != null); assertTrue(small.of("movie:2", "Film 2") == null)
    }

    @Test fun `weniger zu wissen überschreibt nichts, und nach dem Abmelden bleibt nichts liegen`() {
        val s = FactStore(file).open(); s.put(fact(1)); val v = s.version
        s.put(Fact.of(1, "Film 1", MovieDetails(null, null, null, null, null, null, null, null, null), start, true)); assertEquals(v, s.version); assertEquals("Drama", s.of("movie:1", "Film 1")!!.genre)
        s.save(); assertTrue(file.exists()); s.clear(); assertFalse(file.exists()); s.put(fact(2)); s.save(); assertFalse("Auch wer noch arbeitet, schreibt nichts mehr", file.exists()); assertEquals(0, s.size)
        assertFalse(fact(1).toString().contains("Film"))
    }

    @Test fun `Namen aus dem Durcheinander der Anbieter`() {
        assertEquals(listOf("Michael Herbig", "Christian Tramitz", "Sky du Mont"), Fact.people(" Michael Herbig (Abahachi), Christian Tramitz / Sky du Mont, N/A, , michael  herbig, 12"))
        assertEquals(emptyList<String>(), Fact.people("Unbekannt")); assertEquals(8, Fact.people(('a'..'z').joinToString { "Name $it$it" }).size)
    }

    @Test fun `ein einzelner Film, an dem der Anbieter scheitert, hält das Sammeln nicht für immer auf`() = runTest {
        // Jeden Tag ein Neustart: Auch dann weiss es noch, woran es zuletzt lag.
        ready.value = true
        repeat(4) { val job = launch { collector(FactStore(file).open()) { if (it == 1) throw XtreamException(XtreamException.Kind.SERVER, "x") else details }.run(ready) }; advanceTimeBy(day); job.cancel(); runCurrent() }
        assertEquals("Zweimal gefragt, dann nie wieder", 2, asked.count { it.first == 1 }); assertTrue(asked.any { it.first == 2 })
    }
}
