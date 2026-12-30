package app.meinplayer.core

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.SocketEffect
import okhttp3.OkHttpClient
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.net.InetAddress
import java.net.ServerSocket
import java.util.Collections
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import kotlin.random.Random

/** Gegen Server mit all den Unarten, die Anbieter haben. Kein Test wartet wirklich: Die Pausen werden nur mitgeschrieben. */
class DownloaderTest {
    @get:Rule val tmp = TemporaryFolder()
    private val waits = Collections.synchronizedList(mutableListOf<Long>())
    private val restarts = Collections.synchronizedList(mutableListOf<Restart>())
    private val told = Collections.synchronizedList(mutableListOf<Pair<Long, Long?>>())
    private var room = Long.MAX_VALUE / 2
    private val web = MockWebServer().also { it.start() }
    private val raws = mutableListOf<Raw>()
    private val client = OkHttpClient.Builder().readTimeout(3, TimeUnit.SECONDS).build()
    private val loader = Downloader(client, { room }, reserve = 1000, overlap = 1000, sync = 20_000, wait = { waits += it })
    private val film = Random(1).nextBytes(100_000).also { it[0] = 0x1A }
    private val part get() = File(tmp.root, "a/film.part")
    private val done get() = File(tmp.root, "a/film.mkv")
    private val stand get() = File(tmp.root, "a/film.part.stand")

    @After fun tearDown() { web.close(); raws.forEach { it.close() } }

    /** Schreibt genau das, was es soll, und legt dann auf: So verhalten sich auch Server, die kein richtiges HTTP können. */
    private inner class Raw(private val talk: Raw.(n: Int, range: Long?, head: String, out: java.io.OutputStream) -> Unit) : AutoCloseable {
        private val socket = ServerSocket(0, 50, InetAddress.getLoopbackAddress())
        val heads = Collections.synchronizedList(mutableListOf<String>())
        val url = "http://127.0.0.1:${socket.localPort}/movie/anna/geheim/1.mkv"
        init {
            raws += this
            thread(isDaemon = true) { try { while (true) { val s = socket.accept(); thread(isDaemon = true) { s.use {
                val head = StringBuilder(); val i = s.getInputStream()
                while (!head.endsWith("\r\n\r\n")) { val c = i.read(); if (c < 0) return@use; head.append(c.toChar()) }
                val n = synchronized(heads) { heads += head.toString(); heads.size }
                val range = Regex("(?i)range: bytes=(\\d+)-").find(head)?.groupValues?.get(1)?.toLong()
                runCatching { talk(n, range, head.toString(), s.getOutputStream()); s.getOutputStream().flush() }
            } } } } catch (_: java.io.IOException) { } }
        }
        override fun close() = socket.close()
    }

    private fun full(body: ByteArray, vararg more: String) = ("HTTP/1.1 200 OK\r\nContent-Length: ${body.size}\r\n" + more.joinToString("") { "$it\r\n" } + "\r\n").toByteArray()
    private fun rest(from: Long, body: ByteArray, vararg more: String) = ("HTTP/1.1 206 Partial Content\r\nContent-Length: ${body.size - from}\r\nContent-Range: bytes $from-${body.size - 1}/${body.size}\r\n" + more.joinToString("") { "$it\r\n" } + "\r\n").toByteArray()

    private fun load(url: String, atLeast: Long = 0, by: Downloader = loader): Fetched = runBlocking { withTimeout(20_000) { by.fetch(part, done, atLeast, { a, b -> told += a to b }, { restarts += it }) { Way.Open(url) } } }
    private fun stuck(f: Fetched) = (f as Fetched.Stuck).why
    private fun good(sure: Boolean = true, f: Fetched) { assertEquals(Fetched.Done(film.size.toLong(), sure), f); assertArrayEquals(film, done.readBytes()); assertFalse(part.exists()); assertFalse(stand.exists()) }

    @Test fun loadsInOneGo() {
        web.enqueue(MockResponse.Builder().addHeader("ETag", "\"x\"").body(Buffer().write(film)).build())
        good(f = load(web.url("/movie/anna/geheim/1.mkv").toString()))
        val asked = web.takeRequest()
        assertEquals("identity", asked.headers["Accept-Encoding"]); assertNull("Am Anfang wird nichts verlangt, was manche Server ablehnen", asked.headers["Range"])
        assertEquals(film.size.toLong() to film.size.toLong(), told.last())
    }

    /** Ständig abgerissen: Es geht an der Stelle weiter, prüft dabei, ob es noch dieselbe Datei ist, und fragt nicht pausenlos. */
    @Test fun carriesOnAfterEveryCut() {
        val raw = Raw { n, range, _, out ->
            if (range == null) { out.write(full(film, "ETag: \"x\"")); out.write(film, 0, 40_000) }
            else { out.write(rest(range, film, "ETag: \"x\"")); out.write(film, range.toInt(), minOf(30_000, film.size - range.toInt())) }
        }
        good(f = load(raw.url))
        assertTrue(raw.heads[1], "Range: bytes=39000-" in raw.heads[1] && "If-Range: \"x\"" in raw.heads[1])
        assertEquals(raw.heads.size - 1, waits.size); assertTrue(restarts.isEmpty()); assertTrue("Jede Pause ist länger als die vorige: $waits", waits.zipWithNext().all { (a, b) -> b > a })
    }

    @Test fun givesUpPolitelyAndContinuesLater() {
        var dead = true
        val raw = Raw { _, range, _, out -> if (range == null) { out.write(full(film)); out.write(film, 0, 40_000) } else if (!dead) { out.write(rest(range, film)); out.write(film, range.toInt(), film.size - range.toInt()) } }
        assertEquals(Snag.NETWORK, stuck(load(raw.url)))
        assertEquals("Fünf Versuche, dann ist Ruhe", listOf(2_000L, 5_000L, 15_000L, 40_000L), waits); assertEquals(5, raw.heads.size)
        assertEquals(40_000L, part.length())
        // Danach, vielleicht nach einem Neustart, mit einem neuen Lader.
        dead = false
        good(f = load(raw.url, by = Downloader(client, { room }, 1000, overlap = 1000, wait = { waits += it })))
        assertTrue("Range: bytes=39000-" in raw.heads.last())
    }

    /** Was nach dem letzten sicheren Stand auf dem Speicher liegt, kann nach einem Stromausfall aus Nullen bestehen. */
    @Test fun distrustsWhatWasNotSafe() {
        val raw = Raw { _, range, _, out -> if (range == null) { out.write(full(film)); out.write(film, 0, 40_000) } else { out.write(rest(range, film)); out.write(film, range.toInt(), film.size - range.toInt()) } }
        part.parentFile.mkdirs(); part.writeBytes(film.copyOf(50_000).also { it.fill(0, 30_000) }); stand.writeText("""{"total":100000,"safe":30000}""")
        good(f = load(raw.url)); assertTrue("Range: bytes=29000-" in raw.heads.first())
    }

    @Test fun serverWithoutRangeStartsOverAndSaysWhy() {
        val raw = Raw { n, _, _, out -> out.write(full(film)); out.write(film, 0, if (n == 1) 40_000 else film.size) }
        good(f = load(raw.url)); assertEquals(listOf(Restart.NO_RESUME), restarts); assertEquals("Die zweite Antwort wird gleich genommen", 2, raw.heads.size)
    }

    @Test fun serverWithoutRangeDoesNotStartOverForever() {
        val raw = Raw { _, _, _, out -> out.write(full(film)); out.write(film, 0, 40_000) }
        assertEquals(Snag.NO_RESUME, stuck(load(raw.url))); assertEquals(1 + Downloader.RESTARTS + 1, raw.heads.size)
        assertEquals("Was da ist, bleibt bis zum Entscheid", 40_000L, part.length())
    }

    /** Hinter einer Adresse stehen zwei Rechner, die dieselbe Datei verschieden nennen: Das kostet nichts, was schon da ist. */
    @Test fun otherNameForTheSameFile() {
        val raw = Raw { n, range, head, out ->
            if (range == null || "If-Range" in head) { out.write(full(film, "ETag: \"rechner$n\"")); out.write(film, 0, if (n == 1) 40_000 else 5_000) }
            else { out.write(rest(range, film, "ETag: \"anders\"")); out.write(film, range.toInt(), film.size - range.toInt()) }
        }
        good(f = load(raw.url)); assertTrue(restarts.isEmpty()); assertEquals(3, raw.heads.size)
    }

    /** Gleich gross, aber ein anderer Film: Aneinandergehängt wäre er kaputt. */
    @Test fun noticesAnotherFileOfTheSameSize() {
        val old = Random(2).nextBytes(film.size).also { it[0] = 0x1A }
        val raw = Raw { n, range, _, out -> if (n == 1) { out.write(full(old)); out.write(old, 0, 40_000) } else if (range != null) { out.write(rest(range, film)); out.write(film, range.toInt(), film.size - range.toInt()) } else { out.write(full(film)); out.write(film) } }
        good(f = load(raw.url)); assertEquals(listOf(Restart.CHANGED), restarts)
    }

    @Test fun noticesANewSize() {
        val raw = Raw { n, range, _, out -> val old = film.copyOf(90_000); if (n == 1) { out.write(full(old)); out.write(old, 0, 40_000) } else if (range != null) { out.write(rest(range, film)); out.write(film, range.toInt(), film.size - range.toInt()) } else { out.write(full(film)); out.write(film) } }
        good(f = load(raw.url)); assertEquals(listOf(Restart.CHANGED), restarts)
    }

    /** Ein „206“, das doch von vorn beginnt, darf nicht mitten in die Datei geschrieben werden. */
    @Test fun wrongRangeIsNotTrusted() {
        val raw = Raw { n, range, _, out -> if (range != null) { out.write(rest(0, film)); out.write(film) } else { out.write(full(film)); out.write(film, 0, if (n == 1) 40_000 else film.size) } }
        good(f = load(raw.url)); assertEquals(3, raw.heads.size)
    }

    @Test fun piecewiseServer() {
        val raw = Raw { _, range, _, out -> if (range == null) { out.write(full(film)); out.write(film, 0, 20_000) } else { val to = minOf(range.toInt() + 11_000, film.size)
            out.write("HTTP/1.1 206 X\r\nContent-Length: ${to - range}\r\nContent-Range: bytes $range-${to - 1}/${film.size}\r\n\r\n".toByteArray()); out.write(film, range.toInt(), to - range.toInt()) } }
        good(f = load(raw.url)); assertEquals("Jedes Stück ist ein Fortschritt", setOf(2_000L), waits.toSet())
    }

    // ---- Etwas anderes statt des Videos ----

    @Test fun pagesInsteadOfVideo() {
        for (body in listOf("<!DOCTYPE html><html>Zu viele Verbindungen</html>", "  {\"error\":\"max connections\"}", "#EXTM3U\nhttp://x/1.ts", "Zugang gesperrt: überall")) {
            web.enqueue(MockResponse.Builder().addHeader("Content-Type", "video/x-matroska").body(body).build())
            assertEquals(body, Snag.NOT_VIDEO, stuck(load(web.url("/1.mkv").toString()))); assertFalse(done.exists())
        }
        // Umgekehrt nennen manche Server ein Video „text/html“.
        web.enqueue(MockResponse.Builder().addHeader("Content-Type", "text/html").body(Buffer().write(film)).build())
        good(f = load(web.url("/1.mkv").toString()))
    }

    /** Mitten im Download belegt jemand den Zugang: Seite, Hinweisfilm oder Absage kosten nichts, was schon da ist. */
    @Test fun nothingIsLostWhenTheLoginIsBusy() {
        val hint = film.copyOf(3_000)
        val answers = listOf<Pair<Snag, (java.io.OutputStream) -> Unit>>(
            Snag.NOT_VIDEO to { it.write(full("<html>besetzt</html>".toByteArray())); it.write("<html>besetzt</html>".toByteArray()) },
            Snag.NOT_VIDEO to { it.write("HTTP/1.1 206 X\r\nContent-Length: 20\r\nContent-Range: bytes 39000-39019/100000\r\n\r\n<html>besetzt</html>".toByteArray()) },
            Snag.STUB to { it.write(full(hint)); it.write(hint) },
            Snag.BUSY to { it.write("HTTP/1.1 458 X\r\nContent-Length: 0\r\nRetry-After: 90\r\n\r\n".toByteArray()) },
            Snag.BUSY to { it.write("HTTP/1.1 403 X\r\nContent-Length: 0\r\n\r\n".toByteArray()) },
            Snag.BUSY to { it.write("HTTP/1.1 405 X\r\nContent-Length: 0\r\n\r\n".toByteArray()) },
            Snag.SERVER to { it.write("HTTP/1.1 503 X\r\nContent-Length: 0\r\n\r\n".toByteArray()) },
            Snag.GONE to { it.write("HTTP/1.1 404 X\r\nContent-Length: 0\r\n\r\n".toByteArray()) },
        )
        var now = -1
        val raw = Raw { n, range, _, out -> if (n == 1) { out.write(full(film)); out.write(film, 0, 40_000) } else if (now in answers.indices) answers[now].second(out) else { out.write(rest(range!!, film)); out.write(film, range.toInt(), film.size - range.toInt()) } }
        for ((i, a) in answers.withIndex()) { now = i; val before = raw.heads.size; assertEquals("$i", a.first, stuck(load(raw.url, atLeast = 10_000))); assertEquals("$i", 40_000L, part.length()); assertTrue("Nicht gleich nochmals", raw.heads.size - before <= if (i == 0) 2 else 1) }
        now = 3; assertEquals(Fetched.Stuck(Snag.BUSY, 458, 90), load(raw.url))
        now = 99; good(f = load(raw.url)); assertTrue(restarts.isEmpty())
    }

    @Test fun hintClipIsNotAFilm() {
        web.enqueue(MockResponse.Builder().body(Buffer().write(film)).build())
        assertEquals(Snag.STUB, stuck(load(web.url("/1.mp4").toString(), atLeast = 1_000_000))); assertFalse(done.exists())
    }

    // ---- Ohne Länge ----

    @Test fun chunkedEndsProperly() {
        web.enqueue(MockResponse.Builder().chunkedBody(Buffer().write(film), 7_000).build())
        good(f = load(web.url("/1.mkv").toString())); assertEquals(1, web.requestCount); assertNull(told.last().second)
    }

    /** Ohne Länge sieht ein Abriss aus wie das Ende. Darum wird nachgefragt. */
    @Test fun silentEndIsChecked() {
        val raw = Raw { _, range, _, out -> if (range == null) { out.write("HTTP/1.0 200 OK\r\n\r\n".toByteArray()); out.write(film, 0, 40_000) } else { out.write(rest(range, film)); out.write(film, range.toInt(), film.size - range.toInt()) } }
        good(f = load(raw.url)); assertEquals(2, raw.heads.size)
    }

    @Test fun unknownLengthThatCannotBeChecked() {
        val raw = Raw { _, _, _, out -> out.write("HTTP/1.0 200 OK\r\n\r\n".toByteArray()); out.write(film) }
        good(sure = false, load(raw.url)); assertEquals(2, raw.heads.size); assertTrue(restarts.isEmpty())
    }

    // ---- Umleitungen ----

    /** Der Ausweis in der umgeleiteten Adresse gilt nur kurz: Darum beginnt jeder Versuch bei der ursprünglichen. */
    @Test fun redirectsWithShortLivedTokens() {
        val used = Collections.synchronizedSet(HashSet<String>())
        val edge = Raw { _, range, head, out ->
            val token = head.substringAfter("token=").substringBefore(' ')
            if (!used.add(token)) out.write("HTTP/1.1 403 X\r\nContent-Length: 0\r\n\r\n".toByteArray())
            else if (range == null) { out.write(full(film)); out.write(film, 0, 40_000) } else { out.write(rest(range, film)); out.write(film, range.toInt(), film.size - range.toInt()) }
        }
        val panel = Raw { n, _, _, out -> out.write("HTTP/1.1 302 X\r\nContent-Length: 0\r\nLocation: ${edge.url}?token=$n\r\n\r\n".toByteArray()) }
        good(f = load(panel.url)); assertEquals(2, panel.heads.size); assertEquals(setOf("1", "2"), used)
    }

    // ---- Speicher ----

    @Test fun fullDiskIsNoticedBeforeAndDuring() {
        room = 50_000
        web.enqueue(MockResponse.Builder().body(Buffer().write(film)).build())
        assertEquals(Snag.FULL, stuck(load(web.url("/1.mkv").toString()))); assertTrue("Gar nicht erst angefangen", part.length() == 0L)
        val raw = Raw { _, range, _, out -> val from = range ?: 0; out.write(if (range == null) full(film) else rest(from, film)); out.write(film, from.toInt(), film.size - from.toInt()) }
        room = 200_000
        var asked = 0
        val shrinking = Downloader(client, { if (++asked > 3) 500 else room }, reserve = 1000, overlap = 1000, sync = 20_000, wait = { })
        assertEquals(Snag.FULL, stuck(load(raw.url, by = shrinking)))
        val kept = part.length(); assertTrue("$kept", kept in 20_000L..99_999L)
        good(f = load(raw.url)); assertTrue("Range: bytes=${kept - 1000}-" in raw.heads.last())
    }

    @Test fun vanishedFileAndFolder() {
        val raw = Raw { _, range, _, out -> val from = range ?: 0; out.write(if (range == null) full(film) else rest(from, film)); out.write(film, from.toInt(), film.size - from.toInt()) }
        val broom = Downloader(client, { part.delete(); room }, reserve = 1000, overlap = 1000, sync = 20_000, wait = { })
        assertEquals(Snag.STORAGE, stuck(load(raw.url, by = broom)))
        good(f = load(raw.url)); assertNull("Und dann ganz von vorn", Regex("Range").find(raw.heads.last()))
        done.delete(); File(tmp.root, "a").deleteRecursively(); File(tmp.root, "a").writeText("kein Ordner")
        assertEquals(Snag.STORAGE, stuck(load(raw.url)))
    }

    @Test fun finishedButNotYetRenamed() {
        part.parentFile.mkdirs(); part.writeBytes(film); stand.writeText("""{"total":100000,"safe":100000}""")
        good(f = runBlocking { loader.fetch(part, done) { error("Dafür braucht es weder Netz noch Zugang") } })
        assertEquals(Fetched.Done(film.size.toLong(), true), runBlocking { loader.fetch(part, done) { error("Schon da") } })
    }

    @Test fun brokenNoteOnlyCostsTime() {
        web.enqueue(MockResponse.Builder().body(Buffer().write(film)).build())
        part.parentFile.mkdirs(); part.writeBytes(film.copyOf(40_000)); stand.writeText("{kaputt")
        good(f = load(web.url("/1.mkv").toString()))
    }

    /** Geht mitten im Schreiben der Strom aus oder der Platz, muss der alte Stand noch da sein. Darum entsteht der neue daneben. */
    @Test fun noteIsNeverHalfWritten() {
        val raw = Raw { _, range, _, out -> if (range == null) { out.write(full(film)); out.write(film, 0, 40_000) } else { out.write(rest(range, film)); out.write(film, range.toInt(), 30_000); } }
        var asked = 0
        fun some() = runBlocking { loader.fetch(part, done) { if (asked++ % 2 == 1) Way.Shut else Way.Open(raw.url) } }
        some(); val old = File(tmp.root, "alt"); java.nio.file.Files.createLink(old.toPath(), stand.toPath()); val was = old.readText(); assertTrue(was, "40000" in was)
        some(); assertTrue(stand.readText(), "69000" in stand.readText()); assertEquals("Der alte wurde nicht überschrieben", was, old.readText())
    }

    @Test fun unreadableNoteThrowsNothingAway() {
        part.parentFile.mkdirs(); part.writeBytes(film.copyOf(40_000)); stand.mkdirs()
        assertEquals(Snag.STORAGE, stuck(load("http://127.0.0.1:1/1.mkv"))); assertEquals(40_000L, part.length())
    }

    // ---- Noch mehr Unarten ----

    /** Antwortet auch auf die einfachste Frage mit einem Stück: Früher fragte die App dann ohne Ende alle zwei Sekunden. */
    @Test fun pieceWithoutBeingAsked() {
        val raw = Raw { _, range, _, out -> val from = range ?: 0; out.write(rest(from, film)); out.write(film, from.toInt(), minOf(60_000, film.size - from.toInt())) }
        good(f = load(raw.url)); assertEquals(2, raw.heads.size); assertTrue(restarts.isEmpty())
        val odd = Raw { _, _, _, out -> out.write(rest(500, film)) }
        done.delete(); assertEquals(Snag.SERVER, stuck(load(odd.url))); assertEquals(1, odd.heads.size)
    }

    /** Untertitel oder Füllzeichen genau dort, wo es weitergeht: Das ist keine Webseite. */
    @Test fun textInTheMiddleOfAFilm() {
        val film = film.copyOf().also { it.fill('a'.code.toByte(), 38_000, 41_000) }
        val raw = Raw { _, range, _, out -> if (range == null) { out.write(full(film)); out.write(film, 0, 40_000) } else { out.write(rest(range, film)); out.write(film, range.toInt(), film.size - range.toInt()) } }
        assertEquals(Fetched.Done(film.size.toLong(), true), load(raw.url)); assertArrayEquals(film, done.readBytes())
    }

    // ---- Abbrechen ----

    /** Jemand schaltet einen Film ein: Die Leitung muss sofort frei sein, auch wenn der Server gerade nichts schickt. */
    @Test fun cancelClosesTheConnectionAtOnce() {
        val open = CompletableDeferred<Unit>(); val closed = CompletableDeferred<Unit>()
        val slow = OkHttpClient.Builder().readTimeout(60, TimeUnit.SECONDS).build()
        val raw = Raw { _, range, _, out ->
            if (range != null) { out.write(rest(range, film)); out.write(film, range.toInt(), film.size - range.toInt()); return@Raw }
            out.write(full(film)); out.write(film, 0, 40_000); out.flush(); open.complete(Unit)
            try { while (true) { Thread.sleep(20); out.write(ByteArray(0)); if (closed.isCompleted) break } } catch (_: Exception) { }
        }
        runBlocking {
            val job = async(Dispatchers.Default) { Downloader(slow, { room }, 1000, overlap = 1000).fetch(part, done, tell = { n, _ -> told += n to null }) { Way.Open(raw.url) } }
            withTimeout(5_000) { open.await(); while (part.length() < 40_000) kotlinx.coroutines.delay(10) }
            val t = System.nanoTime(); job.cancel(); job.join()
            assertTrue("Nicht erst nach einer Minute", System.nanoTime() - t < 2_000_000_000); closed.complete(Unit)
        }
        assertEquals("Was kam, ist gesichert", 40_000L, part.length()); good(f = load(raw.url)); assertTrue("Range: bytes=39000-" in raw.heads.last())
    }

    /** Vor jeder Verbindung wird neu gefragt, auch vor einer Wiederholung: Inzwischen kann jemand anderes schauen wollen. */
    @Test fun asksBeforeEveryConnection() {
        val raw = Raw { _, _, _, out -> out.write(full(film)); out.write(film, 0, 40_000) }
        var asked = 0
        val f = runBlocking { loader.fetch(part, done) { if (++asked == 2) Way.Shut else Way.Open(raw.url) } }
        assertEquals(Snag.BUSY, stuck(f)); assertEquals(1, raw.heads.size)
    }

    @Test fun silentServerTimesOut() {
        web.enqueue(MockResponse.Builder().onResponseStart(SocketEffect.Stall).build())
        web.enqueue(MockResponse.Builder().body(Buffer().write(film)).build())
        good(f = load(web.url("/1.mkv").toString())); assertEquals(listOf(2_000L), waits)
    }
}
