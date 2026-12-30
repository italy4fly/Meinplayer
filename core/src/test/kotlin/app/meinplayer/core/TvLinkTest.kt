package app.meinplayer.core

import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import okhttp3.OkHttpClient
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.security.KeyStore
import java.security.MessageDigest
import java.security.interfaces.RSAPublicKey
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import javax.net.ssl.KeyManagerFactory
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLServerSocket
import javax.net.ssl.SSLSocket
import kotlin.concurrent.thread

class TvLinkTest {
    @get:Rule val folder = TemporaryFolder()
    private val http = OkHttpClient()

    private fun reason(block: suspend () -> Unit): TvProblem.Reason = try { runBlocking { block() }; fail("Sollte scheitern"); error("") } catch (e: TvProblem) { e.reason }

    private fun server(identity: TvIdentity): SSLContext {
        val store = KeyStore.getInstance("PKCS12").apply { load(null); setKeyEntry("tv", identity.key, CharArray(0), arrayOf(identity.certificate)) }
        val keys = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm()).apply { init(store, CharArray(0)) }
        return SSLContext.getInstance("TLS").apply { init(keys.keyManagers, arrayOf(LocalTls.trust), null) }
    }

    // ---- Samsung ----

    private inner class Samsung(secure: Boolean, power: String = "on", frame: Boolean = false, answer: String) : AutoCloseable {
        val names = LinkedBlockingQueue<RecordedRequest>()
        val keys = LinkedBlockingQueue<String>()
        private val listener = object : WebSocketListener() {
            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) { webSocket.close(code, null) }
            override fun onOpen(webSocket: WebSocket, response: Response) { webSocket.send(answer) }
            override fun onMessage(webSocket: WebSocket, text: String) {
                val params = Json.parseToJsonElement(text).jsonObject.getValue("params").jsonObject
                keys += params.getValue("Cmd").jsonPrimitive.content + " " + params.getValue("DataOfCmd").jsonPrimitive.content
            }
        }
        private val remote = object : Dispatcher() { override fun dispatch(request: RecordedRequest): MockResponse { names += request; return MockResponse.Builder().webSocketUpgrade(listener).build() } }
        private val tls = MockWebServer().apply { useHttps(server(TvIdentity.load(File(folder.root, "samsung"))).socketFactory); dispatcher = remote; start() }
        private val plain = MockWebServer().apply {
            dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest) = if (request.url.encodedPath == "/api/v2/") MockResponse(body =
                    """{"device":{"FrameTVSupport":"$frame","TokenAuthSupport":"$secure","PowerState":"$power","type":"Samsung SmartTV","name":"[TV] Stube","modelName":"QE55","id":"uuid:1","wifiMac":"aa:bb:cc:dd:ee:ff"}}""")
                else remote.dispatch(request)
            }
            start()
        }
        val tokens = mutableListOf<String>()
        fun tv(token: String? = null) = SamsungTv(http, plain.hostName, null, token, plain.port, tls.port) { tokens += it }
        fun key(): String? = keys.poll(5, TimeUnit.SECONDS)
        override fun close() { plain.close(); tls.close() }
    }
    private val welcome = """{"event":"ms.channel.connect","data":{"id":"x","token":"12345"}}"""

    @Test fun samsungAsksOnceAndRemembersTheToken() = runBlocking {
        Samsung(true, answer = welcome).use { samsung ->
            samsung.tv().run { allow(); press(TvKey.VOLUME_UP); press(TvKey.VOLUME_DOWN); press(TvKey.MUTE); close() }
            assertEquals(listOf("Click KEY_VOLUP", "Click KEY_VOLDOWN", "Click KEY_MUTE"), List(3) { samsung.key() })
            assertEquals(listOf("12345"), samsung.tokens)
            val first = samsung.names.take().url
            assertEquals("RmVybmJlZGllbnVuZw==", first.queryParameter("name"))
            assertNull(first.queryParameter("token"))
            samsung.tv("12345").run { press(TvKey.MUTE); close() }
            assertEquals("12345", samsung.names.take().url.queryParameter("token"))
        }
    }

    @Test fun olderSamsungWithoutEncryption() = runBlocking {
        Samsung(false, answer = """{"event":"ms.channel.connect","data":{}}""").use { samsung ->
            samsung.tv().press(TvKey.VOLUME_UP)
            assertEquals("Click KEY_VOLUP", samsung.key())
            assertTrue(samsung.tokens.isEmpty())
        }
    }

    @Test fun samsungPower() = runBlocking {
        Samsung(true, answer = welcome).use { it.tv().power(true); assertEquals("Click KEY_POWER", it.key()) }
        // Schon aus: Die Taste würde ihn wieder einschalten.
        Samsung(true, "standby", answer = welcome).use { samsung ->
            samsung.tv().run { power(true); power(false) }
            assertEquals("Click KEY_POWER", samsung.key())
            assertNull(samsung.keys.poll(300, TimeUnit.MILLISECONDS))
        }
        Samsung(true, frame = true, answer = welcome).use { samsung ->
            samsung.tv().power(true)
            assertEquals(listOf("Press KEY_POWER", "Release KEY_POWER"), List(2) { samsung.key() })
        }
    }

    @Test fun samsungRefusesOrIsGone() {
        Samsung(true, answer = """{"event":"ms.channel.unauthorized"}""").use { samsung -> assertEquals(TvProblem.Reason.NOT_ALLOWED, reason { samsung.tv().allow() }) }
        assertEquals(TvProblem.Reason.UNREACHABLE, reason { SamsungTv(http, "127.0.0.1", null, null, 1, 1) {}.press(TvKey.MUTE) })
    }

    @Test fun otherSamsungDevicesAreNotTvs() = assertNull(SamsungTv.parse("""{"device":{"type":"Samsung Speaker","name":"Box"}}""", "h"))

    // ---- Google TV ----

    @Test fun messagesMatchGooglesDefinition() {
        // Erzeugt mit der offiziellen Protobuf-Bibliothek aus remotemessage.proto und polo.proto.
        fun hex(p: Proto) = p.toBytes().joinToString("") { "%02x".format(it) }
        assertEquals("5204081810" + "03", hex(Proto().message(10) { number(1, 24); number(2, 3) }))
        assertEquals("520508a4011003", hex(Proto().message(10) { number(1, 164); number(2, 3) }))
        assertEquals("080210c801521a0a096174767265" + "6d6f7465120d4665726e62656469656e756e67", hex(Proto().number(1, 2).number(2, 200).message(10) { text(1, "atvremote"); text(2, "Fernbedienung") }))
        assertEquals("080210c801a201080a04080310061801", hex(Proto().number(1, 2).number(2, 200).message(20) { message(1) { number(1, 3); number(2, 6) }; number(3, 1) }))
    }

    @Test fun identityStaysTheSame() {
        val file = File(folder.root, "id")
        val first = TvIdentity.load(file)
        assertArrayEquals(first.certificate.encoded, TvIdentity.load(file).certificate.encoded)
        first.certificate.verify(first.certificate.publicKey)
        first.certificate.checkValidity()
        file.writeText("kaputt")
        assertFalse(first.certificate == TvIdentity.load(file).certificate)
    }

    private fun googleTv(handle: (SSLSocket) -> Unit): SSLServerSocket {
        val server = server(TvIdentity.load(File(folder.root, "google"))).serverSocketFactory.createServerSocket(0) as SSLServerSocket
        server.needClientAuth = true
        thread(isDaemon = true) { runCatching { while (true) (server.accept() as SSLSocket).let { thread(isDaemon = true) { runCatching { handle(it) } } } } }
        return server
    }

    @Test fun googleTvPairsWithTheCodeOnTheScreen() {
        val me = TvIdentity.load(File(folder.root, "me"))
        val code = LinkedBlockingQueue<String>(); val wrong = LinkedBlockingQueue<String>()
        googleTv { s ->
            fun ok(field: Int) = Proto().number(1, 2).number(2, 200).message(field) {}.writeTo(s)
            assertEquals("Fernbedienung", String(Proto.read(s.inputStream).child(10)!![2] as ByteArray)); ok(11)
            assertTrue(20 in Proto.read(s.inputStream)); ok(20)
            assertTrue(30 in Proto.read(s.inputStream))
            fun hash(end: Int) = MessageDigest.getInstance("SHA-256").run {
                listOf(s.session.peerCertificates[0].publicKey, TvIdentity.load(File(folder.root, "google")).certificate.publicKey).forEach {
                    it as RSAPublicKey
                    update(it.modulus.toByteArray().dropWhile { b -> b == 0.toByte() }.toByteArray()); update(byteArrayOf(1, 0, 1))
                }
                update(byteArrayOf(0x4F, end.toByte())); digest()
            }
            val hash = hash(0x21)
            // Die Prüfsumme ist nur ein Byte: Von 256 vertippten Codes geht einer trotzdem auf. Hier soll es sicher ein falscher sein.
            wrong += "%02X4F%02X".format(hash[0], (0x22..0x2F).first { hash(it)[0] != hash[0] })
            code += "%02X4F21".format(hash[0])
            ok(31)
            assertArrayEquals(hash, Proto.read(s.inputStream).child(40)!![1] as ByteArray); ok(41)
        }.use { server ->
            runBlocking { AndroidTv.Pairing.start("127.0.0.1", me, server.localPort).finish(code.take().lowercase()) }
            assertEquals(TvProblem.Reason.WRONG_CODE, reason { AndroidTv.Pairing.start("127.0.0.1", me, server.localPort).finish(wrong.apply { poll() }.take()) })
        }
    }

    @Test fun googleTvTakesKeysAndStaysAwake() {
        val seen = LinkedBlockingQueue<Any>()
        googleTv { s ->
            Proto().message(1) { number(1, 639) }.writeTo(s)
            seen += Proto.read(s.inputStream).child(1)!!.number(1)
            Proto().message(2) {}.writeTo(s)
            seen += Proto.read(s.inputStream).child(2)!!.number(1)
            Proto().message(40) { number(1, 1) }.writeTo(s)
            Proto().message(8) { number(1, 77) }.writeTo(s)
            while (true) Proto.read(s.inputStream).let { m -> m.child(9)?.let { seen += "pong " + it.number(1) }; m.child(10)?.let { seen += "key " + it.number(1) } }
        }.use { server ->
            val tv = AndroidTv("127.0.0.1", TvIdentity.load(File(folder.root, "me")), server.localPort)
            runBlocking { tv.press(TvKey.VOLUME_UP); tv.power(true) }
            val all = List(5) { seen.poll(5, TimeUnit.SECONDS) }
            assertEquals(listOf<Any>(611L, 611L), all.take(2))
            assertEquals(setOf("pong 77", "key 24", "key 26"), all.drop(2).toSet())
            tv.close()
        }
    }
}
