package app.meinplayer.core

import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.RandomAccessFile
import kotlin.coroutines.coroutineContext

/** Woran ein Download hängt. */
enum class Snag {
    /** Der Anbieter lehnt ab, meist weil der Zugang gerade anderswo benutzt wird. */
    BUSY,
    /** Statt des Videos kam ein kurzer Hinweisfilm, etwa „zu viele Verbindungen“. */
    STUB,
    /** Statt des Videos kam eine Textseite. */
    NOT_VIDEO,
    GONE, SERVER, NETWORK,
    /** Der Speicher ist voll. */
    FULL,
    /** Der Speicher ist nicht da, oder die angefangene Datei ist verschwunden. */
    STORAGE,
    /** Der Anbieter kann nicht an der Stelle weitermachen, und von vorn klappte es auch mehrmals nicht. */
    NO_RESUME,
}

sealed interface Fetched {
    /** @param sure falsch, wenn der Anbieter die Grösse nie genannt hat und sich nicht prüfen lässt, ob wirklich alles da ist */
    data class Done(val bytes: Long, val sure: Boolean) : Fetched
    /** @param code Antwort des Servers  @param waitSecs so lange bittet er zu warten */
    data class Stuck(val why: Snag, val code: Int? = null, val waitSecs: Long? = null) : Fetched
}

/** Darf es losgehen, und wohin? Wird vor jeder Verbindung neu gefragt, auch vor einer Wiederholung. */
sealed interface Way {
    /** Enthält den Zugang und steht darum in keinem Text. */
    class Open(val url: String) : Way
    data object Shut : Way
}

/** Warum es nochmals bei null beginnt. */
enum class Restart { CHANGED, NO_RESUME }

/**
 * Lädt eine grosse Datei und macht nach jedem Unterbruch dort weiter, wo sie war. Immer nur eine Verbindung.
 * Adressen und Fehlertexte verlassen diese Klasse nie: Darin steht der Zugang.
 */
class Downloader(
    private val http: OkHttpClient,
    private val space: (File) -> Long = { it.usableSpace },
    /** So viel bleibt immer frei, sonst wird das ganze Gerät langsam. */
    private val reserve: Long = 500L * MB,
    /** Pausen nach einem Abriss. Danach entscheidet, wer den Download bestellt hat. */
    private val pauses: List<Long> = listOf(2_000, 5_000, 15_000, 40_000),
    /** So viel wird beim Fortsetzen doppelt geladen und verglichen: Nur so ist sicher, dass es noch dieselbe Datei ist. */
    private val overlap: Int = 64 * 1024,
    /** So oft kommt alles sicher auf den Speicher. */
    private val sync: Long = 32L * MB,
    private val wait: suspend (Long) -> Unit = { delay(it) },
) {
    /** Was über die angefangene Datei bekannt ist. Liegt daneben. @param safe so viel ist bestimmt geschrieben  @param ended der Anbieter hörte auf, ohne je eine Grösse genannt zu haben */
    @Serializable
    private data class Mark(val total: Long? = null, val etag: String? = null, val modified: String? = null, val safe: Long = 0, val restarts: Int = 0, val ended: Boolean = false)

    private sealed interface End {
        data class Whole(val sure: Boolean) : End
        /** Unterwegs abgerissen oder nur ein Stück bekommen. */
        data class Cut(val polite: Boolean) : End
        data class Stop(val stuck: Fetched.Stuck) : End
        data object Again : End
    }

    private class DiskException(val why: Snag) : Exception()

    /**
     * @param part hierhin wird geschrieben  @param done so heisst die Datei, wenn sie ganz da ist
     * @param atLeast kleiner kann das Video nicht sein
     * @param tell bisher geladen und Grösse, höchstens zweimal pro Sekunde
     */
    suspend fun fetch(part: File, done: File, atLeast: Long = 0, tell: (Long, Long?) -> Unit = { _, _ -> }, restarted: (Restart) -> Unit = { }, way: suspend () -> Way): Fetched = withContext(Dispatchers.IO) {
        // Zwischen dem Umbenennen und dem Merken ging das Gerät aus: Dann ist sie schon fertig.
        if (done.exists() && !part.exists()) return@withContext Fetched.Done(done.length(), true)
        val file = Part(part, atLeast, tell, restarted)
        var tries = 0
        var anchor = -1L
        while (true) {
            val end = try {
                file.open()
                if (anchor < 0) anchor = file.have
                if (file.whole) End.Whole(true) else file.attempt((way() as? Way.Open ?: return@withContext Fetched.Stuck(Snag.BUSY)).url)
            } catch (e: DiskException) { End.Stop(Fetched.Stuck(e.why)) }
            coroutineContext.ensureActive()
            when (end) {
                is End.Stop -> return@withContext end.stuck
                is End.Whole -> return@withContext try { file.finish(done); Fetched.Done(done.length(), end.sure) } catch (e: DiskException) { Fetched.Stuck(e.why) }
                End.Again -> wait(pauses.first())
                is End.Cut -> {
                    // Erst ein ordentliches Stück zählt als Fortschritt. Sonst käme von einem Server, der dauernd auflegt, alle zwei Sekunden dasselbe.
                    if (file.have < anchor || file.have - anchor >= STEP || end.polite && file.have > anchor) { tries = 0; anchor = file.have }
                    if (tries >= pauses.size) return@withContext Fetched.Stuck(Snag.NETWORK)
                    wait(pauses[tries++])
                }
            }
        }
        @Suppress("UNREACHABLE_CODE") error("")
    }

    /** Alles, was angefangen herumliegt. */
    fun discard(part: File) { part.delete(); mark(part).delete(); fresh(mark(part)).delete() }

    private fun mark(part: File) = File(part.path + ".stand")
    private fun fresh(mark: File) = File(mark.path + ".tmp")

    private inner class Part(private val part: File, private val atLeast: Long, private val tell: (Long, Long?) -> Unit, private val restarted: (Restart) -> Unit) {
        private val markFile = mark(part)
        private var mark = Mark()
        /** Ohne If-Range fragen: Hinter einer Adresse stehen oft mehrere Rechner, und jeder nennt dieselbe Datei anders. */
        private var loose = false
        /** Dieser Server versteht „ab hier“ falsch. */
        private var fromZero = false
        private var toldAt = 0L
        var have = 0L
            private set
        /** Alles da, es fehlt nur noch der richtige Name. */
        val whole get() = have > 0 && have == mark.total
        /** Es liegt so viel da, dass es sich lohnt, dort weiterzumachen. */
        private val begun get() = have > overlap

        fun open() {
            val folder = part.parentFile!!
            if (!folder.isDirectory && !folder.mkdirs() && !folder.isDirectory) throw DiskException(Snag.STORAGE)
            // Lässt sich der Stand nur gerade nicht lesen, ist das kein Grund, Gigabytes wegzuwerfen.
            mark = try { json.decodeFromString<Mark>(markFile.readText()) } catch (_: IOException) { if (markFile.exists()) throw DiskException(Snag.STORAGE); Mark() } catch (_: IllegalArgumentException) { Mark() }
            if (!part.exists()) { mark = Mark(restarts = mark.restarts); have = 0; return }
            // Was nach dem letzten sicheren Stand kam, kann nach einem Stromausfall aus Nullen bestehen.
            if (part.length() > mark.safe) disk { RandomAccessFile(part, "rw").use { it.setLength(mark.safe) } }
            have = part.length()
        }

        /** Der alte Stand bleibt, bis der neue sicher liegt. Mit einem halben, etwa bei vollem Speicher oder leerem Akku, begänne alles von vorn. */
        private fun note(m: Mark) {
            mark = m
            disk { val new = fresh(markFile); try { new.outputStream().use { it.write(json.encodeToString(m).toByteArray()); it.fd.sync() }; new.replace(markFile) } catch (e: IOException) { new.delete(); throw e } }
        }

        /** Schreibfehler sind etwas ganz anderes als ein Abriss der Verbindung, sehen aber gleich aus. */
        private fun <T> disk(work: () -> T): T = try { work() } catch (e: IOException) {
            val full = space(part.parentFile!!) < 16 * MB || generateSequence<Throwable>(e) { it.cause }.any { "ENOSPC" in it.message.orEmpty() || "No space" in it.message.orEmpty() }
            throw DiskException(if (full) Snag.FULL else Snag.STORAGE)
        }

        private fun stop(why: Snag, code: Int? = null, waitSecs: Long? = null) = End.Stop(Fetched.Stuck(why, code, waitSecs))

        suspend fun attempt(url: String): End = coroutineScope {
            val from = if (begun && !fromZero) have - overlap else 0
            // Ohne Komprimierung: Sonst stimmen weder Länge noch Stelle. „close“, damit der Anbieter danach keine offene Verbindung mehr zählt.
            val request = try { Request.Builder().url(url) } catch (_: IllegalArgumentException) { return@coroutineScope stop(Snag.SERVER) }
            request.header("Accept-Encoding", "identity").header("Connection", "close")
            var bound = false
            if (from > 0) {
                request.header("Range", "bytes=$from-")
                val same = mark.etag?.takeIf { !it.startsWith("W/") } ?: mark.modified
                if (same != null && !loose && same.all { it in ' '..'~' }) { request.header("If-Range", same); bound = true }
            }
            val call = http.newCall(request.build())
            // Ein Abbruch soll sofort wirken, auch mitten im Lesen: Das andere Bild wartet auf den Zugang. Nicht vom Hauptfaden aus, dort verbietet Android das Schliessen.
            val guard = launch(Dispatchers.IO, CoroutineStart.UNDISPATCHED) { try { awaitCancellation() } finally { call.cancel() } }
            try {
                call.execute().use { r ->
                    try { read(r, from, bound) } finally { call.cancel() } // sonst liest OkHttp beim Schliessen noch weiter
                }
            } catch (_: IOException) {
                ensureActive()
                End.Cut(false)
            } finally { guard.cancel() }
        }

        private suspend fun read(r: Response, from: Long, bound: Boolean): End {
            val probing = mark.ended && from > 0
            when (r.code) {
                200, 206 -> Unit
                416 -> {
                    val total = r.header("Content-Range")?.substringAfter('/')?.toLongOrNull() ?: mark.total
                    if (total == have || probing) return End.Whole(total == have)
                    return afresh(Restart.CHANGED)
                }
                404, 410 -> return stop(Snag.GONE, r.code)
                401, 402, 403, 405, 409, 423, 429, 456, 458, 509 -> return stop(Snag.BUSY, r.code, r.header("Retry-After")?.toLongOrNull())
                else -> return stop(Snag.SERVER, r.code, r.header("Retry-After")?.toLongOrNull())
            }
            if (r.header("Content-Encoding").let { it != null && !it.equals("identity", true) }) return stop(Snag.NOT_VIDEO, r.code)
            val input = r.body.byteStream()
            return if (r.code == 206) goOn(r, input, from) else fromTheTop(r, input, bound, probing)
        }

        /** Der Server schickt den Rest. Zuerst kommt ein Stück, das schon da ist: Es muss genau passen. */
        private suspend fun goOn(r: Response, input: InputStream, from: Long): End {
            val range = Regex("""bytes\s+(\d+)-\d*/(\d+|\*)""").find(r.header("Content-Range").orEmpty())
            // Manche antworten mit einem Stück, obwohl niemand danach gefragt hat. Von vorn ist es trotzdem ein Anfang, und nochmals fragen brächte nur dasselbe.
            if (from == 0L) return if (range == null || range.groupValues[1].toLongOrNull() == 0L) fromTheTop(r, input, false, false, range?.groupValues?.get(2)?.toLongOrNull()) else stop(Snag.SERVER, r.code)
            if (range == null || range.groupValues[1].toLongOrNull() != from) { fromZero = true; return End.Again }
            val total = range.groupValues[2].toLongOrNull()
            if (total != null && tiny(total)) return stop(Snag.STUB, r.code)
            val again = head(input, overlap)
            if (again.size < overlap) return if (texty(again)) stop(Snag.NOT_VIDEO, r.code) else End.Cut(false)
            val mine = ByteArray(overlap)
            disk { RandomAccessFile(part, "r").use { it.seek(from); it.readFully(mine) } }
            // Mitten im Film kann auch einmal Text stehen, etwa Untertitel. Darum zählt zuerst, ob es dasselbe ist.
            if (!again.contentEquals(mine) && texty(again)) return stop(Snag.NOT_VIDEO, r.code)
            if (!again.contentEquals(mine) || total != null && (mark.total != null && total != mark.total || total < have)) return afresh(Restart.CHANGED)
            if (total != null && mark.total == null) note(mark.copy(total = total))
            return write(input, r, ByteArray(0))
        }

        /** Der Server schickt alles von Anfang an. */
        private suspend fun fromTheTop(r: Response, input: InputStream, bound: Boolean, probing: Boolean, total: Long? = null): End {
            val length = total ?: r.body.contentLength().takeIf { it >= 0 }
            // Erst schauen, was kommt. Bis dahin bleibt, was schon da ist.
            val first = head(input, HEAD)
            if (first.isEmpty()) return if (length ?: 0 > 0) End.Cut(false) else stop(Snag.SERVER, r.code)
            if (texty(first)) return stop(Snag.NOT_VIDEO, r.code)
            if (length != null && (length < atLeast || begun && tiny(length))) return stop(Snag.STUB, r.code)
            if (begun) {
                val same = length == null || length == mark.total || mark.total == null
                if (probing && same) return End.Whole(length == have)
                // Vielleicht störte nur die Bedingung. Einmal ohne sie, bevor Gigabytes verloren gehen.
                if (bound && same) { loose = true; return End.Again }
                if (!same || length != null && length < have) restarted(Restart.CHANGED) else restarted(Restart.NO_RESUME)
                if (mark.restarts >= RESTARTS) return stop(Snag.NO_RESUME, r.code)
            }
            if ((length ?: 0) + reserve > space(part.parentFile!!) + have) return stop(Snag.FULL)
            val again = if (begun) 1 else 0
            disk { RandomAccessFile(part, "rw").use { it.setLength(0) } }
            have = 0
            note(Mark(length, r.header("ETag"), r.header("Last-Modified"), restarts = mark.restarts + again))
            return write(input, r, first)
        }

        private fun afresh(why: Restart): End {
            restarted(why)
            if (mark.restarts >= RESTARTS) return stop(Snag.NO_RESUME)
            val n = mark.restarts + 1
            disk { RandomAccessFile(part, "rw").use { it.setLength(0) } }
            have = 0
            note(Mark(restarts = n))
            return End.Again
        }

        private fun tiny(total: Long) = total < atLeast || total * 4 < (mark.total ?: 0)

        private suspend fun write(input: InputStream, r: Response, first: ByteArray): End {
            val folder = part.parentFile!!
            val total = mark.total
            if ((total ?: have) - have + reserve > space(folder)) return stop(Snag.FULL)
            val out = disk { RandomAccessFile(part, "rw") }
            val before = have
            var synced = have
            fun safe() { disk { out.fd.sync() }; note(mark.copy(safe = have)); synced = have }
            try {
                disk { out.seek(have); out.write(first) }
                have += first.size
                val buffer = ByteArray(128 * 1024)
                report(true)
                while (true) {
                    coroutineContext.ensureActive()
                    val n = input.read(buffer)
                    if (n < 0) break
                    disk { out.write(buffer, 0, n) }
                    have += n
                    report(false)
                    if (have - synced < sync) continue
                    safe()
                    // Jemand räumt auf, während geladen wird: Geschrieben würde sonst ins Leere.
                    if (!part.exists()) return stop(Snag.STORAGE)
                    if (space(folder) < reserve) return stop(Snag.FULL)
                }
                report(true)
                // Hier und nicht erst beim Aufräumen: Lässt es sich nicht sichern, ist es auch nicht fertig.
                safe()
                if (total != null) return if (have == total) End.Whole(true) else if (have > total) afresh(Restart.CHANGED) else End.Cut(true)
                if (have < atLeast) return stop(Snag.STUB, r.code).also { have = 0 }
                // Ohne Länge sagt nur diese Übertragungsart, ob das wirklich das Ende war.
                if (r.header("Transfer-Encoding").equals("chunked", true) || r.protocol == Protocol.HTTP_2) return End.Whole(true)
                // Klein genug, um nichts zu fragen, oder schon gefragt, und es kam nichts mehr.
                if (!begun || mark.ended && have == before) return End.Whole(false)
                note(mark.copy(ended = true))
                return End.Again
            } finally {
                // Auch beim Abbruch: Beim nächsten Mal geht es genau hier weiter.
                try { if (part.exists() && (have != synced || out.length() != have)) { disk { out.setLength(have) }; safe() } } catch (_: DiskException) { } finally { runCatching { out.close() } }
            }
        }

        private fun report(now: Boolean) {
            val t = System.nanoTime()
            if (now || t - toldAt > 500_000_000) { toldAt = t; tell(have, mark.total) }
        }

        fun finish(done: File) {
            // Sie könnte in der Zwischenzeit gelöscht worden sein.
            if (!part.exists() || part.length() != have) throw DiskException(Snag.STORAGE)
            disk { part.replace(done) }
            markFile.delete()
        }

        private fun head(input: InputStream, size: Int): ByteArray {
            val b = ByteArray(size)
            var n = 0
            while (n < size) { val k = input.read(b, n, size - n); if (k < 0) break; n += k }
            return if (n == size) b else b.copyOf(n)
        }
    }

    companion object {
        private const val MB = 1024L * 1024
        private const val STEP = 16 * MB
        private const val HEAD = 512
        const val RESTARTS = 3
        private val json = Json { ignoreUnknownKeys = true }

        /** Webseite, JSON oder Abspielliste? Der angegebene Typ stimmt oft nicht. Jedes Videoformat hat aber schon in den ersten Bytes welche, die in keinem Text vorkommen. */
        internal fun texty(head: ByteArray): Boolean = head.isNotEmpty() && head.take(HEAD).none { it in 0..8 || it in 14..26 || it in 28..31 }
    }
}
