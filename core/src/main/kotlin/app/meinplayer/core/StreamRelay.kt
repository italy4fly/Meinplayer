package app.meinplayer.core

import okhttp3.Call
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.BufferedOutputStream
import java.io.Closeable
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.security.SecureRandom
import java.util.Base64
import java.util.concurrent.SynchronousQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.thread
import kotlin.concurrent.withLock

/**
 * Kleiner HTTP-Server auf dem Handy: holt den Stream beim Anbieter ab und reicht ihn im WLAN an den Chromecast weiter.
 *
 * Nötig, weil Chromecasts HLS nur mit CORS-Freigabe laden (die viele Anbieter nicht senden) und rohes MPEG-TS
 * überhaupt nicht abspielen. Alle Adressen enthalten ein zufälliges Geheimnis; ohne dieses gibt es nur 404.
 */
class StreamRelay(private val client: OkHttpClient, private val cacheDir: File, private val socket: () -> ServerSocket = ::ServerSocket) : Closeable {

    private fun fresh() = ByteArray(16).also { SecureRandom().nextBytes(it) }.joinToString("") { "%02x".format(it) }
    @Volatile private var secret = fresh()
    private val pool = ThreadPoolExecutor(0, 32, 30, TimeUnit.SECONDS, SynchronousQueue()) { r ->
        Thread(r, "relay").apply { isDaemon = true }
    }
    private var server: ServerSocket? = null
    @Volatile private var live: LiveSession? = null

    /** Was gerade durchgereicht wird: hier die Verbindung zum Anbieter, dort die zum Fernseher. */
    private class Pull(val call: Call, private val socket: Socket, val file: Boolean) {
        /** Beide zu: Ein Fernseher, der nicht mehr liest, hielte den Faden sonst minutenlang beim Schreiben fest. */
        fun stop() { call.cancel(); runCatching { socket.close() } }
    }
    private val pulls = HashSet<Pull>()

    /** Mit welchem Fehler der Anbieter zuletzt geantwortet hat; 0 = seit dem Zurücksetzen mit keinem. */
    @Volatile var upstreamError = 0
    /** Der Anbieter hat den Stream herausgegeben; scheitert es trotzdem, liegt es nicht an ihm. */
    @Volatile var served = false
    /** Der Anbieter war zuletzt gar nicht zu erreichen, oder die Verbindung zu ihm brach ab. */
    @Volatile var lost = false

    val port: Int get() = server?.localPort ?: -1

    /** @throws IOException wenn das System keinen Anschluss hergibt */
    @Synchronized
    @Throws(IOException::class)
    fun start(bind: InetAddress? = null) {
        if (server?.isClosed == false) return
        val s = socket()
        try {
            s.reuseAddress = true
            s.bind(InetSocketAddress(bind, 0), 50)
        } catch (e: IOException) { runCatching { s.close() }; throw e }
        server = s
        thread(isDaemon = true, name = "relay-accept") {
            while (!s.isClosed) {
                val socket = try { s.accept() } catch (_: IOException) { break }
                try {
                    pool.execute { socket.use(::handle) }
                } catch (_: java.util.concurrent.RejectedExecutionException) {
                    runCatching { socket.close() }
                }
            }
        }
    }

    /** Adresse, unter der [url] über dieses Handy erreichbar ist. */
    fun relayUrl(host: String, url: String): String = "http://${bracket(host)}:$port${relayPath(url)}"

    /** Startet das Zerlegen eines .ts-Live-Streams. Es läuft immer nur einer – mehr Verbindungen erlaubt kaum ein Anbieter. */
    @Synchronized
    fun startLive(host: String, tsUrl: String): LiveSession {
        stopAll()
        val session = LiveSession(tsUrl)
        live = session
        session.start()
        session.url = "http://${bracket(host)}:$port/$secret/live/${session.id}/index.m3u8"
        return session
    }

    /**
     * Schliesst alles, was zum Anbieter offen ist. Auch die bisherigen Adressen gelten nicht mehr: Meldet sich ein verschwundener Fernseher später wieder,
     * belegt er nicht heimlich den Platz.
     * @return true, wenn tatsächlich eine Verbindung zum Anbieter offen war
     */
    @Synchronized
    fun stopAll(): Boolean {
        val open = live != null || pulls.isNotEmpty()
        secret = fresh()
        live?.close()
        live = null
        pulls.forEach { it.stop() }
        pulls.clear()
        return open
    }

    /** @param secret galt, als die Anfrage kam  @return null, wenn inzwischen Schluss ist */
    @Synchronized
    private fun pull(request: Request, socket: Socket, secret: String): Pull? {
        if (secret != this.secret) return null
        val p = Pull(client.newCall(request), socket, file = request.method == "GET" && !request.url.encodedPath.endsWith(".m3u8", true))
        // Beim Spulen fragt der Fernseher neu, bevor er die alte Verbindung schliesst. Der Anbieter soll nie zwei sehen.
        if (p.file) pulls.filter { it.file && it.call.request().url == request.url }.forEach { it.stop(); pulls -= it }
        pulls += p
        return p
    }

    @Synchronized
    override fun close() {
        stopAll()
        runCatching { server?.close() }
        server = null
    }

    private fun bracket(host: String) = if (host.contains(':')) "[$host]" else host

    private fun relayPath(url: String): String {
        val name = url.toHttpUrlOrNull()?.pathSegments?.lastOrNull()?.takeIf { it.matches(Regex("""[\w.-]{1,80}""")) } ?: "stream"
        return "/$secret/r/${Base64.getUrlEncoder().withoutPadding().encodeToString(url.toByteArray())}/$name"
    }

    // ---- HTTP ----

    private fun handle(socket: Socket) {
        try {
            socket.soTimeout = 15_000
            socket.tcpNoDelay = true
            val input = socket.getInputStream().buffered()
            val (method, path) = (readLine(input) ?: return).split(' ').let { if (it.size < 2) return else it[0] to it[1] }
            val headers = HashMap<String, String>()
            while (true) {
                val line = readLine(input) ?: return
                if (line.isEmpty()) break
                val colon = line.indexOf(':')
                if (colon > 0) headers[line.substring(0, colon).trim().lowercase()] = line.substring(colon + 1).trim()
                if (headers.size > 100) return
            }
            val out = BufferedOutputStream(socket.getOutputStream(), 1 shl 16)
            val parts = path.substringBefore('?').trim('/').split('/')
            val secret = secret
            when {
                method == "OPTIONS" -> respond(out, 204, "No Content", emptyMap(), null)
                method != "GET" && method != "HEAD" -> respond(out, 405, "Method Not Allowed", emptyMap(), null)
                parts.size < 3 || parts[0] != secret -> notFound(out)
                parts[1] == "r" -> relay(socket, out, method, parts[2], headers["range"], secret)
                parts[1] == "live" && parts.size == 4 -> serveLive(out, method, parts[2], parts[3])
                else -> notFound(out)
            }
            out.flush()
        } catch (_: IOException) {
            // Der Chromecast bricht Verbindungen beim Spulen und Umschalten ständig ab – normal.
        } catch (_: RuntimeException) {
            // Was immer da jemand geschickt hat: Es darf die App nicht beenden.
        }
    }

    private fun relay(socket: Socket, out: OutputStream, method: String, encoded: String, range: String?, secret: String) {
        val target = try {
            String(Base64.getUrlDecoder().decode(encoded)).toHttpUrlOrNull()
        } catch (_: IllegalArgumentException) { null } ?: return notFound(out)

        val request = Request.Builder().url(target).header("Accept-Encoding", "identity")
            .apply { range?.let { header("Range", it) }; if (method == "HEAD") head() }.build()
        val pull = pull(request, socket, secret) ?: return notFound(out)
        try { pass(out, method, target, pull.call) } finally { synchronized(this) { pulls -= pull } }
    }

    private fun pass(out: OutputStream, method: String, target: HttpUrl, call: Call) {
        val response = try {
            call.execute()
        } catch (_: IOException) {
            if (!call.isCanceled()) lost = true
            return respond(out, 502, "Bad Gateway", emptyMap(), null)
        }
        response.use { r ->
            val type = r.header("Content-Type").orEmpty()
            val finalUrl = r.request.url
            if (r.code >= 400) upstreamError = r.code else { served = true; lost = false }
            val isPlaylist = r.isSuccessful && (type.contains("mpegurl", true) ||
                target.encodedPath.endsWith(".m3u8", true) || finalUrl.encodedPath.endsWith(".m3u8", true))
            if (isPlaylist) {
                if (method != "HEAD") {
                    // Manche Panels liefern unter .m3u8 einen endlosen TS-Strom – den darf man nicht komplett einlesen.
                    val start = r.peekBody(1024).string().trimStart('\uFEFF', ' ', '\r', '\n')
                    if (!start.startsWith("#EXTM3U") || r.body.source().request(MAX_PLAYLIST + 1)) return respond(out, 502, "Bad Gateway", emptyMap(), null)
                }
                val body = if (method == "HEAD") null else rewritePlaylist(r.body.string(), finalUrl).toByteArray()
                return respond(out, 200, "OK", mapOf("Content-Type" to HLS, "Cache-Control" to "no-store"), body)
            }
            val headers = LinkedHashMap<String, String>()
            headers["Content-Type"] = mediaType(finalUrl, target, type)
            for (h in listOf("Content-Length", "Content-Range", "Accept-Ranges")) r.header(h)?.let { headers[h] = it }
            head(out, r.code, r.message.ifEmpty { "OK" }, headers)
            if (method == "HEAD") return
            val input = r.body.byteStream()
            val buffer = ByteArray(1 shl 16)
            while (true) {
                // Nur wenn der Anbieter abreisst, ist er weg. Legt der Fernseher auf, scheitert das Schreiben.
                val n = try { input.read(buffer) } catch (e: IOException) { if (!call.isCanceled()) lost = true; throw e }
                if (n < 0) return
                out.write(buffer, 0, n)
            }
        }
    }

    private fun mediaType(finalUrl: HttpUrl, target: HttpUrl, upstream: String): String {
        val ext = listOf(target, finalUrl).firstNotNullOfOrNull { u ->
            u.pathSegments.last().substringAfterLast('.', "").lowercase().takeIf { it in MIME }
        }
        return ext?.let(MIME::get) ?: upstream.ifEmpty { "application/octet-stream" }
    }

    /** Biegt alle Adressen in der Playlist auf dieses Handy um. */
    internal fun rewritePlaylist(text: String, base: HttpUrl): String = text.lineSequence().joinToString("\n") { line ->
        val t = line.trim()
        when {
            t.isEmpty() -> t
            t.startsWith("#") -> URI_ATTRIBUTE.replace(t) { m ->
                base.resolve(m.groupValues[1])?.let { "URI=\"${relayPath(it.toString())}\"" } ?: m.value
            }
            else -> base.resolve(t)?.let { relayPath(it.toString()) } ?: t
        }
    }

    private fun serveLive(out: OutputStream, method: String, id: String, file: String) {
        val session = live?.takeIf { it.id == id } ?: return notFound(out)
        if (file == "index.m3u8") {
            session.awaitReady(15_000)
            // 404 statt einer eingefrorenen Playlist: Dann merkt der Fernseher den Ausfall und die App lädt neu.
            if (session.failed) return notFound(out)
            val playlist = session.playlist() ?: return respond(out, 503, "Not Ready", emptyMap(), null)
            return respond(out, 200, "OK", mapOf("Content-Type" to HLS, "Cache-Control" to "no-store"), playlist.toByteArray(), method == "HEAD")
        }
        val segment = file.removeSuffix(".ts").toLongOrNull()?.let(session::file) ?: return notFound(out)
        val data = try { segment.readBytes() } catch (_: IOException) { return notFound(out) }
        respond(out, 200, "OK", mapOf("Content-Type" to "video/mp2t"), data, method == "HEAD")
    }

    private fun notFound(out: OutputStream) = respond(out, 404, "Not Found", emptyMap(), null)

    private fun respond(out: OutputStream, code: Int, reason: String, headers: Map<String, String>, body: ByteArray?, headOnly: Boolean = false) {
        head(out, code, reason, headers + ("Content-Length" to (body?.size ?: 0).toString()))
        if (body != null && !headOnly) out.write(body)
    }

    private fun head(out: OutputStream, code: Int, reason: String, headers: Map<String, String>) {
        val text = buildString {
            append("HTTP/1.1 $code $reason\r\n")
            headers.forEach { (k, v) -> append("$k: $v\r\n") }
            append("Access-Control-Allow-Origin: *\r\n")
            append("Access-Control-Allow-Methods: GET, HEAD, OPTIONS\r\n")
            append("Access-Control-Allow-Headers: Range, Content-Type, Accept-Encoding\r\n")
            append("Access-Control-Expose-Headers: Content-Length, Content-Range, Accept-Ranges\r\n")
            append("Access-Control-Allow-Private-Network: true\r\n")
            append("Connection: close\r\n\r\n")
        }
        out.write(text.toByteArray(Charsets.ISO_8859_1))
    }

    private fun readLine(input: InputStream): String? {
        val sb = StringBuilder()
        while (true) {
            val c = input.read()
            if (c < 0) return if (sb.isEmpty()) null else sb.toString()
            if (c == '\n'.code) return sb.toString().trimEnd('\r')
            sb.append(c.toChar())
            if (sb.length > 16_384) return null
        }
    }

    // ---- Live-Zerlegung ----

    inner class LiveSession internal constructor(private val tsUrl: String) : Closeable {
        val id = ByteArray(6).also { SecureRandom().nextBytes(it) }.joinToString("") { "%02x".format(it) }
        var url: String = ""
            internal set

        private inner class Entry(val sequence: Long, val seconds: Double, val discontinuity: Boolean, val file: File)

        private val lock = ReentrantLock()
        private val changed = lock.newCondition()
        private val entries = ArrayDeque<Entry>()
        private val dir = File(cacheDir, "relay-$id")
        private var sequence = 0L
        private var droppedDiscontinuities = 0
        private var targetDuration = 5
        @Volatile private var closed = false
        @Volatile internal var failed = false
            private set
        @Volatile private var call: Call? = null

        internal fun start() {
            cacheDir.listFiles { f -> f.name.startsWith("relay-") }?.forEach { it.deleteRecursively() }
            dir.mkdirs()
            thread(isDaemon = true, name = "relay-live") { run() }
        }

        private fun run() {
            val segmenter = TsSegmenter(onSegment = ::add)
            val buffer = ByteArray(1 shl 16)
            var failures = 0
            var lastData = System.nanoTime()
            // Vor dem ersten Bild schnell aufgeben (anderer Weg klappt vielleicht), danach Ausfälle geduldig überbrücken.
            while (!closed && if (sequence == 0L) failures < 5 else System.nanoTime() - lastData < GIVE_UP_NANOS) {
                try {
                    val c = client.newCall(Request.Builder().url(tsUrl).build())
                    call = c
                    if (closed) break
                    val answer = try { c.execute() } catch (e: IOException) { if (!closed) lost = true; throw e }
                    answer.use { r ->
                        if (!r.isSuccessful) { upstreamError = r.code; throw IOException("HTTP ${r.code}") }
                        served = true; lost = false
                        val stream = r.body.byteStream()
                        while (!closed) {
                            val n = stream.read(buffer)
                            if (n < 0) break
                            if (n > 0) { failures = 0; lastData = System.nanoTime(); segmenter.feed(buffer, 0, n) }
                        }
                    }
                } catch (_: IOException) {
                    // unten neu verbinden
                } catch (_: RuntimeException) {
                    // Unbrauchbare Daten sind hier dasselbe wie ein Abriss und kein Grund, die App zu beenden.
                }
                failures++
                segmenter.reset()
                if (!closed) runCatching { Thread.sleep(minOf(4_000L, 400L * failures)) }
            }
            failed = true
            lock.withLock { changed.signalAll() }
        }

        private fun add(segment: TsSegmenter.Segment) {
            if (closed) return
            val n = sequence++
            val file = File(dir, "$n.ts")
            try { file.writeBytes(segment.data) } catch (_: IOException) { return }
            lock.withLock {
                entries.addLast(Entry(n, segment.seconds, segment.discontinuity, file))
                targetDuration = maxOf(targetDuration, Math.ceil(segment.seconds).toInt())
                while (entries.size > KEEP) entries.removeFirst().file.delete()
                // Zählt, was aus dem sichtbaren Fenster herausgefallen ist.
                if (entries.size > WINDOW && entries[entries.size - WINDOW - 1].discontinuity) droppedDiscontinuities++
                changed.signalAll()
            }
        }

        /** Wartet, bis genug Material für einen ruckelfreien Start da ist. */
        fun awaitReady(timeoutMs: Long): Boolean = lock.withLock {
            var left = TimeUnit.MILLISECONDS.toNanos(timeoutMs)
            while (entries.size < READY && !closed && !failed && left > 0) left = changed.awaitNanos(left)
            entries.size >= READY
        }

        internal fun playlist(): String? = lock.withLock {
            if (entries.isEmpty()) return null
            val visible = entries.takeLast(WINDOW)
            buildString {
                append("#EXTM3U\n#EXT-X-VERSION:3\n#EXT-X-TARGETDURATION:$targetDuration\n")
                append("#EXT-X-MEDIA-SEQUENCE:${visible.first().sequence}\n")
                append("#EXT-X-DISCONTINUITY-SEQUENCE:$droppedDiscontinuities\n")
                for (e in visible) {
                    if (e.discontinuity) append("#EXT-X-DISCONTINUITY\n")
                    append("#EXTINF:${"%.3f".format(java.util.Locale.ROOT, e.seconds)},\n${e.sequence}.ts\n")
                }
            }
        }

        internal fun file(sequence: Long): File? = lock.withLock { entries.firstOrNull { it.sequence == sequence }?.file }

        override fun close() {
            closed = true
            call?.cancel()
            lock.withLock { changed.signalAll() }
            dir.deleteRecursively()
        }
    }

    private companion object {
        const val HLS = "application/vnd.apple.mpegurl"
        const val WINDOW = 6
        const val KEEP = 12
        const val READY = 3
        const val MAX_PLAYLIST = 2L shl 20
        const val GIVE_UP_NANOS = 5 * 60 * 1_000_000_000L
        val URI_ATTRIBUTE = Regex("URI=\"([^\"]+)\"")
        val MIME = mapOf(
            "ts" to "video/mp2t", "mp4" to "video/mp4", "m4v" to "video/mp4", "mkv" to "video/x-matroska", "webm" to "video/webm",
            "m4s" to "video/iso.segment", "aac" to "audio/aac", "mp3" to "audio/mpeg", "avi" to "video/x-msvideo", "mov" to "video/quicktime",
        )
    }
}
