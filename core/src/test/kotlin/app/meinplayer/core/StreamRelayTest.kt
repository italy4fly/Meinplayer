package app.meinplayer.core

import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.net.InetAddress

class StreamRelayTest {
    @get:Rule val tmp = TemporaryFolder()
    private val client = OkHttpClient()
    private val upstream = MockWebServer()
    private lateinit var relay: StreamRelay
    private val sample = javaClass.getResourceAsStream("/sample.ts")!!.readBytes()

    @Before fun setUp() {
        upstream.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when (request.url.encodedPath) {
                "/live/u/p/1.m3u8" -> MockResponse.Builder().code(302).addHeader("Location", "/edge/x/index.m3u8?token=1").build()
                "/edge/x/index.m3u8" -> MockResponse.Builder().addHeader("Content-Type", "application/x-mpegURL")
                    .body("#EXTM3U\n#EXT-X-KEY:METHOD=AES-128,URI=\"key.bin\"\n#EXTINF:4,\nseg1.ts\n#EXTINF:4,\n/abs/seg2.ts\n").build()
                "/edge/x/seg1.ts" -> MockResponse.Builder().addHeader("Content-Type", "text/plain").body("SEGMENT").build()
                "/movie/u/p/1.mkv" -> MockResponse.Builder().code(206).addHeader("Content-Range", "bytes 5-9/100")
                    .body(request.headers["Range"].orEmpty()).build()
                "/live/u/p/1.ts" -> MockResponse.Builder().body(Buffer().write(sample)).build()
                "/live/u/p/2.m3u8" -> MockResponse.Builder().body(Buffer().write(sample)).build()
                else -> MockResponse(code = 404)
            }
        }
        upstream.start()
        relay = StreamRelay(client, tmp.root).apply { start(InetAddress.getLoopbackAddress()) }
    }

    @After fun tearDown() { relay.close(); upstream.close() }

    private fun get(url: String, range: String? = null) =
        client.newCall(Request.Builder().url(url).apply { range?.let { header("Range", it) } }.build()).execute()

    @Test fun playlistIsRewrittenAgainstTheRedirectTarget() {
        val text = get(relay.relayUrl("127.0.0.1", upstream.url("/live/u/p/1.m3u8").toString())).use {
            assertEquals("*", it.header("Access-Control-Allow-Origin"))
            assertEquals("application/vnd.apple.mpegurl", it.header("Content-Type"))
            it.body.string()
        }
        val lines = text.lines()
        assertTrue(lines[1], lines[1].contains("URI=\"/"))
        get("http://127.0.0.1:${relay.port}${lines[3]}").use {
            assertEquals("video/mp2t", it.header("Content-Type"))
            assertEquals("SEGMENT", it.body.string())
        }
        assertEquals(502, get(relay.relayUrl("127.0.0.1", "http://127.0.0.1:1/x.ts")).use { it.code })
    }

    @Test fun tsDisguisedAsPlaylistIsRejected() =
        assertEquals(502, get(relay.relayUrl("127.0.0.1", upstream.url("/live/u/p/2.m3u8").toString())).use { it.code })

    @Test fun deadChannelFailsFast() {
        val session = relay.startLive("127.0.0.1", upstream.url("/live/u/p/404.ts").toString())
        val t = System.nanoTime()
        assertEquals(false, session.awaitReady(20_000))
        assertTrue((System.nanoTime() - t) / 1_000_000 < 10_000)
        assertEquals(404, get(session.url).use { it.code })
    }

    @Test fun nonsenseDoesNotEndTheApp() {
        val before = Thread.getDefaultUncaughtExceptionHandler()
        val crashes = java.util.concurrent.CopyOnWriteArrayList<Throwable>()
        Thread.setDefaultUncaughtExceptionHandler { _, e -> crashes += e }
        try {
            val path = relay.relayUrl("127.0.0.1", upstream.url("/movie/u/p/1.mkv").toString()).substringAfter("${relay.port}")
            java.net.Socket("127.0.0.1", relay.port).use { s ->
                // Ein Steuerzeichen in der Kopfzeile: OkHttp weigert sich mit einem Programmfehler.
                s.getOutputStream().write("GET $path HTTP/1.1\r\nRange: bytes=\u0001\r\n\r\n".toByteArray()); s.getOutputStream().flush()
                s.soTimeout = 5_000
                assertEquals("Aufgelegt, ohne Antwort", -1, s.getInputStream().read())
            }
            assertEquals(false, relay.startLive("127.0.0.1", "keine Adresse").awaitReady(20_000))
            Thread.sleep(100)
            assertEquals(emptyList<Throwable>(), crashes.toList())
        } finally { Thread.setDefaultUncaughtExceptionHandler(before) }
        assertEquals("Der Nächste wird bedient", 206, get(relay.relayUrl("127.0.0.1", upstream.url("/movie/u/p/1.mkv").toString())).use { it.code })
    }

    @Test fun openGopStreamsAreNotShredded() {
        val out = mutableListOf<TsSegmenter.Segment>()
        val ts = javaClass.getResourceAsStream("/opengop.ts")!!.readBytes()
        TsSegmenter(onSegment = out::add).feed(ts, 0, ts.size)
        assertTrue(out.size >= 3)
        out.forEach { assertEquals(false, it.discontinuity); assertEquals(4.0, it.seconds, 0.6) }
    }

    @Test fun rangesPassThrough() {
        get(relay.relayUrl("127.0.0.1", upstream.url("/movie/u/p/1.mkv").toString()), "bytes=5-9").use {
            assertEquals(206, it.code)
            assertEquals("bytes 5-9/100", it.header("Content-Range"))
            assertEquals("video/x-matroska", it.header("Content-Type"))
            assertEquals("bytes=5-9", it.body.string())
        }
    }

    @Test fun strangersGetNothing() {
        val good = relay.relayUrl("127.0.0.1", "http://x/").toHttpUrl()
        assertEquals(404, get(good.newBuilder().setPathSegment(0, "0".repeat(32)).build().toString()).use { it.code })
        assertEquals(404, get("http://127.0.0.1:${relay.port}/").use { it.code })
    }

    @Test fun liveTsBecomesPlayableHls() {
        val session = relay.startLive("127.0.0.1", upstream.url("/live/u/p/1.ts").toString())
        assertTrue(session.awaitReady(5_000))
        val playlist = get(session.url).use { it.body.string() }
        assertTrue(playlist, playlist.contains("#EXTINF:4.000,"))
        val first = playlist.lines().first { it.endsWith(".ts") }
        val data = get(session.url.toHttpUrl().resolve(first)!!.toString()).use { it.body.bytes() }
        assertEquals(0, data.size % 188)
        assertEquals("beginnt mit der PAT", 0, ((data[1].toInt() and 0x1F) shl 8) or data[2].toInt())
        relay.stopAll()
        assertEquals(404, get(session.url).use { it.code })
    }

    // ---- Nie zwei Verbindungen beim Anbieter ----

    private val open = java.util.concurrent.atomic.AtomicInteger()
    private val most = java.util.concurrent.atomic.AtomicInteger()

    /** Ein Film ohne Ende, bei einem Anbieter, der seine offenen Verbindungen zählt. Dass eine zu ist, merkt er erst beim nächsten Schreiben. */
    private fun endless() {
        upstream.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val until = System.currentTimeMillis() + 1_000
                while (open.get() > 0 && System.currentTimeMillis() < until) Thread.sleep(5)
                most.accumulateAndGet(open.incrementAndGet(), ::maxOf)
                return MockResponse.Builder().body(object : mockwebserver3.MockResponseBody {
                    override val contentLength = 5_000_000_000
                    override fun writeTo(sink: okio.BufferedSink) = try { val piece = ByteArray(16_384); while (true) { sink.write(piece); sink.flush() } } finally { open.decrementAndGet() }
                }).build()
            }
        }
    }
    private fun until(what: String, test: () -> Boolean) { val end = System.currentTimeMillis() + 5_000; while (!test()) { assertTrue(what, System.currentTimeMillis() < end); Thread.sleep(10) } }

    /** Ein Fernseher, der die Leitung hält, aber nur liest, wenn man es sagt. */
    private fun tv(url: String, range: String? = null) = java.net.Socket("127.0.0.1", relay.port).apply {
        soTimeout = 5_000
        getOutputStream().write("GET ${url.substringAfter("${relay.port}")} HTTP/1.1\r\n${range?.let { "Range: $it\r\n" }.orEmpty()}\r\n".toByteArray()); getOutputStream().flush()
        assertTrue("Es kommt etwas", getInputStream().read(ByteArray(1_000)) > 0)
    }

    @Test fun aTvThatStopsReadingDoesNotHoldTheLogin() {
        endless(); val url = relay.relayUrl("127.0.0.1", upstream.url("/movie/u/p/1.mkv").toString())
        tv(url).use {
            // Bis alle Puffer voll sind und das Weiterreichen beim Schreiben hängt.
            Thread.sleep(1_500); assertEquals(1, open.get())
            val t = System.nanoTime(); assertTrue(relay.stopAll()); until("Beim Anbieter ist zu") { open.get() == 0 }
            assertTrue("sofort", (System.nanoTime() - t) / 1_000_000 < 1_000)
        }
        assertEquals("Danach ist nichts mehr offen", false, relay.stopAll())
        assertEquals("Wer später wiederkommt, belegt keinen Platz", 404, get(url).use { it.code }); assertEquals(0, open.get())
        assertEquals("Selbst aufgelegt ist kein Ausfall", false, relay.lost)
    }

    @Test fun jumpingReplacesTheOldConnection() {
        endless(); val url = relay.relayUrl("127.0.0.1", upstream.url("/movie/u/p/1.mkv").toString())
        tv(url).use { tv(url, "bytes=5000000-").use { tv(url, "bytes=9000000-").use { assertEquals("höchstens eine zugleich", 1, most.get()); assertEquals(1, open.get()) } } }
        assertTrue(relay.stopAll()); until("zu") { open.get() == 0 }
    }

    @Test fun knowsWhetherTheProviderIsGone() {
        fun ask(path: String) = runCatching { get(relay.relayUrl("127.0.0.1", path)).use { it.code to it.body.bytes() } }
        ask(upstream.url("/movie/u/p/1.mkv").toString()); assertEquals(true to false, relay.served to relay.lost)
        ask(upstream.url("/gibtsnicht.mkv").toString()); assertEquals(404 to false, relay.upstreamError to relay.lost)
        ask("http://127.0.0.1:1/x.mkv"); assertTrue("nicht erreichbar", relay.lost)
        ask(upstream.url("/movie/u/p/1.mkv").toString()); assertEquals("wieder da", false, relay.lost)
        upstream.dispatcher = object : Dispatcher() { override fun dispatch(request: RecordedRequest) = MockResponse.Builder().body(Buffer().write(ByteArray(900_000))).onResponseBody(mockwebserver3.SocketEffect.CloseSocket()).build() }
        ask(upstream.url("/movie/u/p/1.mkv").toString()); assertTrue("mitten im Film abgerissen", relay.lost)
        relay.lost = false; relay.startLive("127.0.0.1", "http://127.0.0.1:1/x.ts").awaitReady(20_000); assertTrue("auch beim Sender", relay.lost)
    }

    @Test fun segmenterIsIndependentOfChunkingAndGarbage() {
        fun cut(chunk: Int, prefix: ByteArray = ByteArray(0)): List<TsSegmenter.Segment> {
            val out = mutableListOf<TsSegmenter.Segment>()
            val s = TsSegmenter(onSegment = out::add)
            val input = prefix + sample
            for (i in input.indices step chunk) s.feed(input, i, minOf(chunk, input.size - i))
            return out
        }
        val a = cut(65_536)
        assertTrue(a.size >= 4)
        a.forEach { assertEquals(4.0, it.seconds, 0.05) }
        val b = cut(101, prefix = byteArrayOf(1, 2, 3))
        assertEquals(a.size, b.size)
        a.zip(b).forEach { (x, y) -> assertArrayEquals(x.data, y.data) }
        assertNull(a.firstOrNull { it.discontinuity })
        assertNotNull(a)
    }
}
