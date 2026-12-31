package app.meinplayer.car

import app.meinplayer.draht.TestPipe
import app.meinplayer.draht.Why
import app.meinplayer.draht.stream
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

/** Die Verbindung zum Anbieter für sich: was sie durchlässt und wie lange ein Stück auf das andere wartet. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class PumpTest {
    private val web = MockWebServer()
    private val pump = Pump(OkHttpClient(), { 100_000 }, { true }, TestPipe::create, silence = 600)
    @Before fun begin() = web.start()
    @After fun end() { pump.cut(); web.close() }

    private fun answer(body: ByteArray, type: String? = null, code: Int = 200, vararg more: Pair<String, String>) =
        web.enqueue(MockResponse.Builder().code(code).body(Buffer().write(body)).apply { type?.let { addHeader("Content-Type", it) }; more.forEach { (k, v) -> addHeader(k, v) } }.build())
    private fun open(path: String = "/a", hls: Boolean = false, at: Long = 0) = pump.open(web.url(path), at, -1, false, if (hls) { t, _ -> t } else null, false) { true }.source
    private val login = "Der Zugang anna auf http://panel.beispiel.test ist gesperrt."

    @Test fun pagesNeverPass() {
        val umlaut = "Für den Zugang anna gibt es hier nichts."
        val cut = ByteArray(255) { 'a'.code.toByte() } + "ü und anna".toByteArray()
        for ((name, body) in listOf("latin1" to umlaut.toByteArray(Charsets.ISO_8859_1), "zerschnitten" to cut, "kurz" to "anna: nein".toByteArray(), "html" to "<html>$login".toByteArray(), "json" to "{\"user\":\"anna\"}".toByteArray(), "lang" to login.repeat(20).toByteArray()))
            for (type in listOf(null, "video/mp2t", "text/html; charset=utf-8")) for (hls in listOf(false, true)) { answer(body, type); assertEquals("$name $type $hls", Why.FORMAT, open(hls = hls).why) }
        answer(login.toByteArray(Charsets.UTF_16), "text/html"); assertEquals(Why.FORMAT, open().why)
        answer("1234567890anna!?".toByteArray(), "text/plain"); assertEquals("16 Zeichen, aber als Text", Why.FORMAT, open(hls = true).why)
        answer(ByteArray(300) { it.toByte() }, "video/mp2t", 200, "Content-Encoding" to "gzip"); assertEquals("verpackt", Why.FORMAT, open().why)
    }

    @Test fun mediaPassWhateverTheProviderCallsThem() {
        fun passes(body: ByteArray, type: String?, hls: Boolean = false, code: Int = 200, at: Long = 0) { answer(body, type, code); val s = open(hls = hls, at = at); assertNull("$type", s.why); assertEquals(body.toList(), s.stream().use { it.readBytes() }.toList()) }
        val ts = ByteArray(188 * 3) { if (it % 188 == 0) 0x47 else (it % 251).toByte() }
        for (type in listOf(null, "video/mp2t", "text/html", "text/plain")) passes(ts, type)
        passes("0123456789abcdef".toByteArray(), "application/octet-stream", hls = true); passes("Lavf60.3.100".toByteArray(), "video/mp4", code = 206, at = 5_000); passes(ByteArray(0), null)
    }

    /** Der Player will schon das nächste Stück, während dieses noch gemächlich kommt. */
    @Test fun aSlowPieceIsNotCutWhileItMoves() {
        val slow = ByteArray(40_000) { (it % 7).toByte() }
        web.enqueue(MockResponse.Builder().body(Buffer().write(slow)).throttleBody(4_000, 200, TimeUnit.MILLISECONDS).build()); answer(ByteArray(500) { 1 })
        val first = open("/1", hls = true).stream(); var got = 0; val reader = thread { got = first.use { it.readBytes().size } }
        val t = System.nanoTime(); assertNull(open("/2", hls = true).why); assertEquals(true, (System.nanoTime() - t) / 1_000_000 > 1_000); reader.join(5_000); assertEquals(slow.size, got)
    }

    @Test fun aSilentPieceIsGivenUp() {
        web.enqueue(MockResponse.Builder().body(Buffer().write(ByteArray(40_000) { (it % 7).toByte() })).throttleBody(4_000, 20, TimeUnit.SECONDS).build()); answer(ByteArray(500) { 1 })
        val first = open("/1", hls = true).stream(); var why: String? = null; val reader = thread { why = try { first.use { it.readBytes() }; null } catch (e: IOException) { e.message } }
        assertNull(open("/2", hls = true).why); reader.join(5_000); assertEquals("STOPPED", why)
    }
}
