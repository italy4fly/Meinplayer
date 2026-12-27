package app.meinplayer.core

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.EOFException
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.math.BigInteger
import java.net.InetSocketAddress
import java.net.Socket
import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.Principal
import java.security.PrivateKey
import java.security.PublicKey
import java.security.Signature
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.security.interfaces.RSAPublicKey
import java.security.spec.PKCS8EncodedKeySpec
import javax.net.ssl.SSLEngine
import javax.net.ssl.SSLException
import javax.net.ssl.SSLSocket
import javax.net.ssl.X509ExtendedKeyManager
import kotlin.concurrent.thread

/** Womit sich die Fernbedienung bei Google TV ausweist. Muss gleich bleiben, sonst ist neu zu koppeln. */
class TvIdentity private constructor(internal val key: PrivateKey, internal val certificate: X509Certificate) {
    internal val manager = object : X509ExtendedKeyManager() {
        override fun getClientAliases(keyType: String?, issuers: Array<out Principal>?) = arrayOf("tv")
        override fun chooseClientAlias(keyType: Array<out String>?, issuers: Array<out Principal>?, socket: Socket?) = "tv"
        override fun chooseEngineClientAlias(keyType: Array<out String>?, issuers: Array<out Principal>?, engine: SSLEngine?) = "tv"
        override fun getServerAliases(keyType: String?, issuers: Array<out Principal>?): Array<String>? = null
        override fun chooseServerAlias(keyType: String?, issuers: Array<out Principal>?, socket: Socket?): String? = null
        override fun getCertificateChain(alias: String?) = arrayOf(certificate)
        override fun getPrivateKey(alias: String?) = key
    }

    companion object {
        /** @param file liegt im privaten Bereich der App */
        fun load(file: File): TvIdentity {
            runCatching {
                DataInputStream(file.inputStream()).use { input ->
                    val key = ByteArray(input.readInt()).also(input::readFully)
                    return TvIdentity(KeyFactory.getInstance("RSA").generatePrivate(PKCS8EncodedKeySpec(key)), certificate(input.readBytes()))
                }
            }
            val pair = KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }.generateKeyPair()
            val der = Der.selfSigned(pair.public, pair.private)
            val key = pair.private.encoded
            val fresh = File(file.path + ".neu")
            fresh.writeBytes(BigInteger.valueOf(key.size.toLong()).toByteArray().let { ByteArray(4 - it.size) + it } + key + der)
            if (!fresh.renameTo(file)) throw IOException("Schlüssel nicht gespeichert")
            return TvIdentity(pair.private, certificate(der))
        }

        private fun certificate(der: ByteArray) = CertificateFactory.getInstance("X.509").generateCertificate(der.inputStream()) as X509Certificate
    }
}

/** Google TV (Streamer, Chromecast mit Google TV) über dieselbe Fernsteuerung wie die Google-TV-App. */
class AndroidTv(private val host: String, private val identity: TvIdentity, private val port: Int = 6466) : TvLink {
    private var link: Link? = null

    /** Prüft, ob die Kopplung gilt. */
    suspend fun check() { connect() }

    override suspend fun press(key: TvKey) = send(when (key) { TvKey.VOLUME_UP -> 24; TvKey.VOLUME_DOWN -> 25; TvKey.MUTE -> 164 })

    override suspend fun power(off: Boolean) {
        if (off && !connect().on) return
        send(26)
    }

    override fun close() { link?.close(); link = null }

    private suspend fun send(code: Long) {
        val message = Proto().message(10) { number(1, code); number(2, 3) }
        try {
            connect().let { withContext(Dispatchers.IO) { it.write(message) } }
        } catch (e: IOException) {
            if (e is TvProblem) throw e
            close()
            throw TvProblem(TvProblem.Reason.UNREACHABLE, e)
        }
    }

    private suspend fun connect(): Link {
        link?.takeIf { it.open }?.let { return it }
        close()
        val fresh = Link(socket(host, port, identity))
        val ready = withTimeoutOrNull(8_000) { runCatching { fresh.ready.await() } }
        if (ready?.isSuccess != true) {
            fresh.close()
            throw ready?.exceptionOrNull() as? TvProblem ?: TvProblem(TvProblem.Reason.UNREACHABLE, ready?.exceptionOrNull())
        }
        link = fresh
        return fresh
    }

    /** Hält die Verbindung wach: Der Fernseher fragt alle paar Sekunden nach und legt sonst auf. */
    private class Link(private val socket: SSLSocket) {
        val ready = CompletableDeferred<Unit>()
        @Volatile var on = false
        @Volatile var open = true
        private var features = 1L or 2 or 32 or 64 or 512

        init {
            socket.soTimeout = 20_000
            thread(name = "google-tv", isDaemon = true) {
                try {
                    while (true) answer(Proto.read(socket.inputStream))
                } catch (e: Exception) {
                    // Unbekannte Fernbedienungen weist Google TV schon beim Verbindungsaufbau ab.
                    ready.completeExceptionally(TvProblem(if (e is SSLException) TvProblem.Reason.NOT_ALLOWED else TvProblem.Reason.UNREACHABLE, e))
                } finally {
                    close()
                }
            }
        }

        private fun answer(message: Map<Int, Any>) {
            message.child(1)?.let { configure ->
                features = features and configure.number(1)
                write(Proto().message(1) {
                    number(1, features)
                    message(2) { number(3, 1); text(4, "1"); text(5, "atvremote"); text(6, "1.0.0") }
                })
            }
            if (message.child(2) != null) write(Proto().message(2) { number(1, features) })
            message.child(8)?.let { ping -> write(Proto().message(9) { number(1, ping.number(1)) }) }
            message.child(40)?.let { on = it.number(1) == 1L; ready.complete(Unit) }
        }

        @Synchronized fun write(message: Proto) = message.writeTo(socket)
        fun close() { open = false; socket.hangUp() }
    }

    /** Einmaliges Koppeln: Der Fernseher zeigt einen Code, den man hier eintippt. */
    class Pairing private constructor(private val socket: SSLSocket, private val identity: TvIdentity) {
        /** Danach ist diese Kopplung verbraucht, auch bei falschem Code. */
        suspend fun finish(code: String): Unit = withContext(Dispatchers.IO) {
            try {
                val bytes = code.trim().takeIf { it.length == 6 }?.chunked(2)?.map { it.toIntOrNull(16)?.toByte() ?: throw TvProblem(TvProblem.Reason.WRONG_CODE) }
                    ?: throw TvProblem(TvProblem.Reason.WRONG_CODE)
                val hash = MessageDigest.getInstance("SHA-256").run {
                    for (key in listOf(identity.certificate.publicKey, socket.session.peerCertificates[0].publicKey)) {
                        key as RSAPublicKey
                        update(key.modulus.unsigned()); update(key.publicExponent.unsigned())
                    }
                    update(bytes[1]); update(bytes[2])
                    digest()
                }
                // Das erste Zeichenpaar ist eine Prüfsumme: Tippfehler fallen schon hier auf.
                if (hash[0] != bytes[0]) throw TvProblem(TvProblem.Reason.WRONG_CODE)
                step(41) { message(40) { bytes(1, hash) } }
            } catch (e: IOException) {
                throw e as? TvProblem ?: TvProblem(TvProblem.Reason.UNREACHABLE, e)
            } finally {
                close()
            }
        }

        fun close() = socket.hangUp()

        private fun step(answer: Int, body: Proto.() -> Unit) {
            Proto().number(1, 2).number(2, 200).apply(body).writeTo(socket)
            val reply = Proto.read(socket.inputStream)
            if (reply.number(2) != 200L) throw TvProblem(if (answer == 41) TvProblem.Reason.WRONG_CODE else TvProblem.Reason.NOT_ALLOWED)
            if (answer !in reply) throw IOException("Unerwartete Antwort ${reply.keys}")
        }

        companion object {
            /** Danach steht der Code auf dem Fernseher. */
            suspend fun start(host: String, identity: TvIdentity, port: Int = 6467): Pairing {
                val socket = socket(host, port, identity)
                val pairing = Pairing(socket, identity)
                try {
                    withContext(Dispatchers.IO) {
                        socket.soTimeout = 10_000
                        pairing.step(11) { message(10) { text(1, "atvremote"); text(2, "Fernbedienung") } }
                        pairing.step(20) { message(20) { message(1) { number(1, 3); number(2, 6) }; number(3, 1) } }
                        pairing.step(31) { message(30) { message(1) { number(1, 3); number(2, 6) }; number(2, 1) } }
                    }
                    return pairing
                } catch (e: Throwable) {
                    pairing.close()
                    throw if (e is IOException && e !is TvProblem) TvProblem(TvProblem.Reason.UNREACHABLE, e) else e
                }
            }
        }
    }

    private companion object {
        /** Eine verschlüsselte Verbindung verabschiedet sich beim Schließen über das Netz. Auf dem Hauptthread verbietet Android das, und sie bliebe offen. */
        private fun java.net.Socket.hangUp() { kotlin.concurrent.thread(isDaemon = true) { runCatching { close() } } }

        suspend fun socket(host: String, port: Int, identity: TvIdentity): SSLSocket = withContext(Dispatchers.IO) {
            val plain = Socket()
            try {
                plain.connect(InetSocketAddress(host, port), 4_000)
                plain.tcpNoDelay = true
                plain.soTimeout = 8_000
                (LocalTls.context(identity.manager).socketFactory.createSocket(plain, host, port, true) as SSLSocket).apply { startHandshake() }
            } catch (e: IOException) {
                runCatching { plain.close() }
                throw TvProblem(if (e is SSLException) TvProblem.Reason.NOT_ALLOWED else TvProblem.Reason.UNREACHABLE, e)
            }
        }

        fun BigInteger.unsigned() = toByteArray().let { if (it[0] == 0.toByte()) it.copyOfRange(1, it.size) else it }
    }
}

/** Das Wenige von Protocol Buffers, das die Fernsteuerung braucht. */
internal class Proto {
    private val out = ByteArrayOutputStream()

    fun number(field: Int, value: Long) = apply { varint(field.toLong() shl 3); varint(value) }
    fun bytes(field: Int, value: ByteArray) = apply { varint(field.toLong() shl 3 or 2); varint(value.size.toLong()); out.write(value) }
    fun text(field: Int, value: String) = bytes(field, value.toByteArray())
    fun message(field: Int, body: Proto.() -> Unit) = bytes(field, Proto().apply(body).toBytes())
    fun toBytes(): ByteArray = out.toByteArray()

    /** Mit vorangestellter Länge, in einem Stück. */
    fun writeTo(socket: Socket) {
        val body = toBytes()
        socket.outputStream.run { write(Proto().apply { varint(body.size.toLong()) }.toBytes() + body); flush() }
    }

    private fun varint(value: Long) {
        var rest = value
        while (rest and 0x7F.inv() != 0L) { out.write((rest and 0x7F or 0x80).toInt()); rest = rest ushr 7 }
        out.write(rest.toInt())
    }

    companion object {
        fun read(input: InputStream): Map<Int, Any> {
            val size = varint(input)
            if (size !in 0..1_000_000) throw IOException("Ungültige Länge $size")
            return parse(ByteArray(size.toInt()).also { DataInputStream(input).readFully(it) })
        }

        fun parse(data: ByteArray): Map<Int, Any> {
            val input = data.inputStream()
            val fields = mutableMapOf<Int, Any>()
            while (input.available() > 0) {
                val tag = varint(input)
                val field = (tag ushr 3).toInt()
                when ((tag and 7).toInt()) {
                    0 -> fields[field] = varint(input)
                    1 -> input.skip(8)
                    2 -> {
                        val size = varint(input)
                        if (size !in 0..input.available()) throw IOException("Abgeschnitten")
                        fields[field] = ByteArray(size.toInt()).also { input.read(it) }
                    }
                    5 -> input.skip(4)
                    else -> throw IOException("Unbekanntes Feld")
                }
            }
            return fields
        }

        private fun varint(input: InputStream): Long {
            var value = 0L
            for (shift in 0..63 step 7) {
                val b = input.read()
                if (b < 0) throw EOFException()
                value = value or ((b and 0x7F).toLong() shl shift)
                if (b and 0x80 == 0) return value
            }
            throw IOException("Ungültige Zahl")
        }
    }
}

internal fun Map<Int, Any>.number(field: Int) = this[field] as? Long ?: 0L
internal fun Map<Int, Any>.child(field: Int) = (this[field] as? ByteArray)?.let { Proto.parse(it) }

/** Android bringt nichts mit, um ein Zertifikat für einen eigenen Schlüssel auszustellen. Mehr als das hier braucht es nicht. */
private object Der {
    private fun tag(tag: Int, vararg parts: ByteArray): ByteArray {
        val body = parts.fold(ByteArray(0)) { all, part -> all + part }
        val size = when {
            body.size < 128 -> byteArrayOf(body.size.toByte())
            body.size < 256 -> byteArrayOf(0x81.toByte(), body.size.toByte())
            else -> byteArrayOf(0x82.toByte(), (body.size shr 8).toByte(), body.size.toByte())
        }
        return byteArrayOf(tag.toByte()) + size + body
    }
    private fun sequence(vararg parts: ByteArray) = tag(0x30, *parts)
    private fun integer(value: Long) = tag(0x02, BigInteger.valueOf(value).toByteArray())
    private fun hex(text: String) = text.chunked(2).map { it.toInt(16).toByte() }.toByteArray()

    fun selfSigned(public: PublicKey, private: PrivateKey): ByteArray {
        val sha256WithRsa = sequence(tag(0x06, hex("2a864886f70d01010b")), tag(0x05))
        val name = sequence(tag(0x31, sequence(tag(0x06, hex("550403")), tag(0x0C, "Fernbedienung".toByteArray()))))
        // Feste Daten: Die Uhr eines frisch zurückgesetzten Geräts kann falsch gehen.
        val validity = sequence(tag(0x17, "200101000000Z".toByteArray()), tag(0x17, "491231235959Z".toByteArray()))
        val authority = sequence(tag(0x06, hex("551d13")), tag(0x04, sequence(tag(0x01, byteArrayOf(-1)))))
        val body = sequence(
            tag(0xA0, integer(2)), integer(System.currentTimeMillis()), sha256WithRsa, name, validity, name, public.encoded, tag(0xA3, sequence(authority)),
        )
        val signature = Signature.getInstance("SHA256withRSA").run { initSign(private); update(body); sign() }
        return sequence(body, sha256WithRsa, tag(0x03, byteArrayOf(0), signature))
    }
}
