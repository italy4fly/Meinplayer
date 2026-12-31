package app.meinplayer.car

import android.os.ParcelFileDescriptor
import app.meinplayer.draht.Source
import app.meinplayer.draht.Why
import app.meinplayer.playback.refuses
import okhttp3.Call
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.IOException
import java.io.InputStream
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

/**
 * Die eine Verbindung zum Anbieter. Was er schickt, geht durch eine Leitung hinüber; Adresse und Fehlertext bleiben hier.
 * Ein neues Stück schliesst zuerst das alte. Nur die Stücke einer Playlist warten aufeinander: Der Player holt sie nebeneinander.
 * @param pipe zuerst das Ende zum Lesen, dann das zum Schreiben  @param online gibt es gerade ein Netz?  @param silence so lange darf ein Stück stumm sein, wenn schon das nächste wartet
 */
internal class Pump(private val http: OkHttpClient, private val clock: () -> Long, private val online: () -> Boolean, private val pipe: () -> Array<ParcelFileDescriptor> = ParcelFileDescriptor::createReliablePipe, private val silence: Long = WAIT) {
    /** Was beim Öffnen herauskam. @param http Antwort des Anbieters, wenn sie ein Nein war */
    class Opened(val source: Source, val http: Int? = null)

    private inner class Line(private val call: Call? = null) {
        /** Zu ist zu: Danach zählt der Anbieter sie nicht mehr, auch wenn drüben noch jemand liest. */
        private val over = CountDownLatch(1)
        @Volatile var cut = false; private set
        /** Es kam etwas: Nur dann zählt der Anbieter diese Verbindung vielleicht noch mit. */
        @Volatile var ran = false
        fun cut() { cut = true; close() }
        fun close() { call?.cancel(); if (ran && over.count > 0) closedAt = clock(); over.countDown() }
        fun await(ms: Long) = over.await(ms, TimeUnit.MILLISECONDS)
        @Volatile private var movedAt = System.nanoTime()
        fun moved() { movedAt = System.nanoTime() }
        /** Wartet auf das Ende, solange noch etwas kommt, und gibt erst nach [ms] Stille auf. */
        fun awaitQuiet(ms: Long) { while (true) { val left = ms - (System.nanoTime() - movedAt) / 1_000_000; if (left <= 0 || await(left)) return } }
    }

    private val turn = Any()
    @Volatile private var line: Line? = null
    /** Viele Anbieter merken erst nach ein paar Sekunden, dass eine Verbindung zu ist. */
    @Volatile private var closedAt = -GHOST

    /** Eben lief hier noch etwas anderes über denselben Zugang. */
    fun warm() { closedAt = clock() }
    val warm get() = clock() - closedAt < GHOST
    /** Sofort zu. Wartet niemanden ab, denn die Verbindung selbst ist danach weg. */
    fun cut() { line?.cut() }

    /**
     * @param valid gilt das Ticket noch? Wird gefragt, sobald dieses Stück an der Reihe ist
     * @param list macht aus einer Playlist eine ohne Adressen; null = hier darf keine kommen
     * @param strict es muss eine Playlist sein
     */
    fun open(url: HttpUrl, position: Long, length: Long, live: Boolean, list: ((String, HttpUrl) -> String?)?, strict: Boolean, valid: () -> Boolean): Opened {
        if (list == null) cut()
        return synchronized(turn) {
            line?.let { if (list != null) it.awaitQuiet(silence); it.cut() }
            if (position < 0) return no(Why.OTHER)
            var first = true
            while (true) {
                val call = http.newCall(Request.Builder().url(url).header("Accept-Encoding", "identity").apply { range(position, length)?.let { header("Range", it) } }.build())
                val l = Line(call).also { line = it }
                // Erst danach fragen: Wer dazwischen aufhörte, hat noch die alte Leitung geschlossen.
                if (!valid()) { l.cut(); return no(Why.STOPPED) }
                val r = try { call.execute() } catch (_: IOException) { l.close(); return no(if (l.cut) Why.STOPPED else lost()) }
                if (refuses(r.code) && first && warm) {
                    r.close(); l.close(); first = false
                    // Wahrscheinlich zählt er noch die eigene alte Verbindung: einmal kurz warten.
                    val pause = Line().also { line = it }
                    if (pause.await(PAUSE) || !valid()) return no(Why.STOPPED)
                    continue
                }
                return pass(r, l, position, length, live, list, strict)
            }
            @Suppress("UNREACHABLE_CODE") no(Why.OTHER)
        }
    }

    private fun no(why: Why, http: Int? = null) = Opened(Source(null, why = why), http)
    private fun lost() = if (online()) Why.SERVER else Why.NO_NET
    private fun range(position: Long, length: Long) = if (position == 0L && length < 0) null else "bytes=$position-" + if (length >= 0) "${position + length - 1}" else ""

    private fun pass(r: Response, l: Line, position: Long, length: Long, live: Boolean, list: ((String, HttpUrl) -> String?)?, strict: Boolean): Opened {
        fun fail(why: Why, code: Int? = null): Opened { r.close(); l.close(); return no(if (l.cut) Why.STOPPED else why, code) }
        try {
            if (r.code == 416) { fail(Why.OTHER); return hand(ByteArray(0)) }
            if (!r.isSuccessful) return fail(if (refuses(r.code)) Why.BUSY else if (r.code == 404 || r.code == 410) Why.GONE else Why.SERVER, r.code)
            l.ran = true
            val head = r.peekBody(256).bytes()
            val start = head.decodeToString().trimStart('\uFEFF', ' ', '\r', '\n', '\t')
            val type = r.header("Content-Type").orEmpty().lowercase()
            if (start.startsWith(Playlist.START) || strict || "mpegurl" in type && list != null) {
                if (list == null || !start.startsWith(Playlist.START) || r.body.source().request(MOST_LIST + 1)) return fail(Why.FORMAT)
                val text = list(r.body.string(), r.request.url)
                r.close(); l.close()
                val all = text?.toByteArray() ?: return no(Why.FORMAT)
                val from = position.coerceAtMost(all.size.toLong()).toInt()
                return hand(all.copyOfRange(from, if (length < 0) all.size else (from + length).coerceAtMost(all.size.toLong()).toInt()))
            }
            if ("mpegurl" in type || page(r, type, head, piece = list != null)) return fail(Why.FORMAT)
            val skip = if (r.code == 206) 0 else position
            if (r.code == 206 && position > 0 && r.header("Content-Range")?.substringAfter(' ')?.substringBefore('-')?.trim()?.toLongOrNull().let { it != null && it != position }) return fail(Why.SERVER)
            // Ohne Sprungmarken alles davor zu laden, dauerte ewig.
            if (skip > MOST_SKIP) return fail(Why.FORMAT)
            val left = r.body.contentLength().let { if (it < 0) -1 else it - skip }
            if (left < 0 && r.body.contentLength() >= 0) { fail(Why.OTHER); return hand(ByteArray(0)) }
            val give = if (live) -1 else if (length < 0) left else if (left < 0) length else minOf(left, length)
            val (read, write) = pipe()
            thread(isDaemon = true, name = "Auto") { r.use { flow(it.body.byteStream(), write, l, skip, give) } }
            return Opened(Source(read, give))
        } catch (e: IOException) { return fail(lost()) }
    }

    /** Eine Textseite ist kein Video, und darin könnte alles stehen. Der Typ allein genügt nicht: Manche Anbieter nennen auch ihre Sender so. Ein Video hat immer Steuerzeichen, ein Text nie. */
    private fun page(r: Response, type: String, head: ByteArray, piece: Boolean): Boolean {
        // Verlangt war es unverpackt. Verpackt sähe auch eine Seite wie ein Video aus.
        if (r.header("Content-Encoding")?.equals("identity", true) == false) return true
        val wide = head.size > 1 && (head[0].toInt() and 0xFF) + (head[1].toInt() and 0xFF) == 0xFE + 0xFF
        val text = head.isNotEmpty() && head.none { it in 0..8 || it in 14..31 }
        if (TEXT.any { it in type }) return text || wide
        // Ein Schlüssel hat 16 Byte und das Ende einer Datei manchmal noch weniger: Beides kann zufällig wie Text aussehen.
        return text && !(head.size < 32 && (r.code == 206 || piece && head.size == 16))
    }

    private fun flow(from: InputStream, to: ParcelFileDescriptor, l: Line, skip: Long, give: Long) {
        // Schliesst drüben jemand, ist das kein Fehler: Dann will dort niemand mehr etwas.
        val out = java.io.FileOutputStream(to.fileDescriptor)
        val b = ByteArray(64 * 1024)
        var drop = skip; var left = give; var why: Why? = null
        try {
            while (left != 0L) {
                val most = if (drop > 0) minOf(b.size.toLong(), drop) else if (left > 0) minOf(b.size.toLong(), left) else b.size.toLong()
                val n = try { from.read(b, 0, most.toInt()) } catch (_: IOException) { why = lost(); break }
                if (n < 0) { if (left > 0) why = lost(); break }
                l.moved()
                if (drop > 0) { drop -= n; continue }
                out.write(b, 0, n)
                if (left > 0) left -= n
            }
        } catch (_: IOException) { }
        if (l.cut) why = Why.STOPPED
        l.close()
        try { if (why == null) to.close() else to.closeWithError(why.name) } catch (_: IOException) { }
    }

    /** Was schon ganz da ist. */
    fun hand(all: ByteArray): Opened {
        val (read, write) = pipe()
        thread(isDaemon = true, name = "Auto") { try { ParcelFileDescriptor.AutoCloseOutputStream(write).use { it.write(all) } } catch (_: IOException) { } }
        return Opened(Source(read, all.size.toLong()))
    }

    companion object {
        /** So lange zählt ein geschlossener Stream beim Anbieter oft noch mit. */
        const val GHOST = 12_000L
        private const val PAUSE = 2_000L
        private const val WAIT = 10_000L
        private val TEXT = listOf("text/", "json", "xml")
        const val MOST_SKIP = 8L shl 20
        private const val MOST_LIST = 2L shl 20
    }
}
