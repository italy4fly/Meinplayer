package app.meinplayer.core

import kotlinx.serialization.Serializable
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.Closeable
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.IOException
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketTimeoutException
import java.security.GeneralSecurityException
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.SynchronousQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/** Wer am anderen Ende ist. @param port wo dieses Gerät selbst erreichbar ist; 0, wenn es nur anruft */
@Serializable
data class Device(val id: String, val name: String, val port: Int = 0, val version: String = "")

class WrongCodeException : IOException("Falscher Code")

/**
 * Der Draht zwischen den eigenen Geräten im Heimnetz. Er weiss nichts über Profile, er bringt nur Bytes sicher hinüber:
 * gefunden wird per Rundruf, gesprochen wird verschlüsselt mit einem Schlüssel, den nur die gekoppelten Geräte kennen.
 */
object HomeLink {
    const val PORT = 8898
    private const val MAGIC = "MeinPlayer1"
    private const val MAX = 16 * 1024 * 1024
    private val random = SecureRandom()

    fun newKey() = ByteArray(32).also(random::nextBytes)
    /** Ohne format(): Das schriebe die Ziffern je nach Sprache des Geräts in anderer Schrift. */
    fun newCode() = random.nextInt(1_000_000).toString().padStart(6, '0')

    /** Daran erkennen sich gekoppelte Geräte beim Rundruf, ohne den Schlüssel zu verraten. */
    fun tag(key: ByteArray) = mac(key, "Erkennung".toByteArray()).take(8).joinToString("") { "%02x".format(it) }
    const val PAIRING = "koppeln"

    // ---- Finden ----

    data class Found(val host: String, val port: Int, val id: String)

    /** Eigene Adressen im Heimnetz mit der Adresse für Rundrufe. */
    private fun lans() = try {
        NetworkInterface.getNetworkInterfaces()?.toList().orEmpty().filter { runCatching { it.isUp && !it.isLoopback && !it.isPointToPoint }.getOrDefault(false) }
            .flatMap { it.interfaceAddresses }.filter { it.address is Inet4Address && it.address.isSiteLocalAddress }
    } catch (_: IOException) { emptyList() }

    fun online() = lans().isNotEmpty()

    /**
     * Ruft ins Heimnetz und sammelt die Antworten. Ein Gerät mit mehreren Adressen kommt mehrmals vor. Manche Router lassen Rundrufe nicht zu den WLAN-Geräten durch.
     * @param knock dann der Reihe nach bei jeder Adresse einzeln anklopfen
     * @param hurry kurz nach der ersten Antwort aufhören, statt auf alle zu warten
     */
    fun find(tag: String, own: String, waitMs: Long = 900, knock: Boolean = false, hurry: Boolean = false, port: Int = PORT): List<Found> {
        val found = LinkedHashMap<String, Found>()
        try {
            DatagramSocket().use { socket ->
                socket.broadcast = true
                socket.soTimeout = 100
                val call = "$MAGIC? $tag $own".toByteArray()
                fun send(to: InetAddress) = try { socket.send(DatagramPacket(call, call.size, to, port)) } catch (_: IOException) { }
                val lans = lans()
                val everyone = (lans.mapNotNull { it.broadcast } + InetAddress.getByName("255.255.255.255")).distinct()
                val second = System.nanoTime() + waitMs * 300_000
                var end = System.nanoTime() + waitMs * 1_000_000
                everyone.forEach(::send)
                var again = false
                val buffer = DatagramPacket(ByteArray(200), 200)
                while (System.nanoTime() < end) {
                    // Funk verschluckt gern einmal ein Paket.
                    if (!again && System.nanoTime() > second) {
                        again = true
                        everyone.forEach(::send)
                        if (knock && (!hurry || found.isEmpty())) lans.filter { it.networkPrefixLength >= 16 }.forEach { lan ->
                            val a = lan.address.address
                            for (i in 1..254) { a[3] = i.toByte(); send(InetAddress.getByAddress(a)); if (i % 32 == 0) Thread.sleep(8) }
                        }
                    }
                    buffer.length = 200
                    try { socket.receive(buffer) } catch (_: SocketTimeoutException) { continue } catch (_: IOException) { continue }
                    // Manche Netze antworten unter der Rundruf-Adresse selbst. Dort lässt sich niemand anrufen.
                    if (buffer.address in everyone) continue
                    val p = String(buffer.data, 0, buffer.length).split(' ')
                    if (p.size == 4 && p[0] == "$MAGIC!" && p[1] == tag && p[3] != own) {
                        val host = buffer.address.hostAddress!!
                        // Zeigt schon jemand einen Code, muss niemand die volle Zeit warten.
                        if (found.put("${p[3]} $host", Found(host, p[2].toIntOrNull() ?: continue, p[3])) == null && hurry) end = minOf(end, System.nanoTime() + 400_000_000)
                    }
                }
            }
        } catch (_: IOException) { }
        return found.values.toList()
    }

    // ---- Sprechen ----

    /** Verschlüsselte Leitung. Jede Nachricht hat eine Nummer: Wiederholte oder vertauschte fallen auf. */
    class Line internal constructor(private val input: DataInputStream, private val output: DataOutputStream, private val send: ByteArray, private val receive: ByteArray) {
        private var sent = 0L
        private var received = 0L

        fun write(bytes: ByteArray) {
            val packed = ByteArrayOutputStream().also { o -> GZIPOutputStream(o).use { it.write(bytes) } }.toByteArray()
            frame(output, cipher(Cipher.ENCRYPT_MODE, send, sent++).doFinal(packed))
        }

        /** @return null, wenn die Gegenseite fertig ist */
        fun read(): ByteArray? {
            // Solange nicht feststeht, dass die Gegenseite den Schlüssel kennt, nur Kleines annehmen.
            val sealed = frame(input, if (received == 0L) 16_384 else MAX) ?: return null
            val packed = try { cipher(Cipher.DECRYPT_MODE, receive, received++).doFinal(sealed) } catch (_: GeneralSecurityException) { throw IOException("Nachricht nicht echt") }
            val out = ByteArrayOutputStream()
            GZIPInputStream(ByteArrayInputStream(packed)).use { zip ->
                val part = ByteArray(16_384)
                while (true) { val n = zip.read(part); if (n < 0) break; out.write(part, 0, n); if (out.size() > MAX) throw IOException("Nachricht zu gross") }
            }
            return out.toByteArray()
        }

        private fun cipher(mode: Int, key: ByteArray, number: Long) = Cipher.getInstance("AES/GCM/NoPadding").apply {
            init(mode, SecretKeySpec(key, "AES"), GCMParameterSpec(128, ByteArray(12) { i -> if (i < 4) 0 else (number shr (8 * (11 - i))).toByte() }))
        }
    }

    private fun <T> connect(host: String, port: Int, timeoutMs: Int, readMs: Int = 6_000, talk: (DataInputStream, DataOutputStream) -> T): T = Socket().use { s ->
        s.connect(InetSocketAddress(host, port), timeoutMs)
        s.soTimeout = readMs
        s.tcpNoDelay = true
        talk(DataInputStream(s.getInputStream().buffered()), DataOutputStream(s.getOutputStream().buffered()))
    }

    /** Ruft ein gekoppeltes Gerät an. */
    fun call(host: String, port: Int, key: ByteArray, timeoutMs: Int = 1_500, readMs: Int = 6_000, talk: (Line) -> Unit) = connect(host, port, timeoutMs, readMs) { input, output ->
        val mine = ByteArray(16).also(random::nextBytes)
        output.writeUTF(MAGIC); output.writeByte('S'.code); output.write(mine); output.flush()
        val theirs = ByteArray(16).also(input::readFully)
        talk(Line(input, output, session(key, "hin", mine, theirs), session(key, "her", mine, theirs)))
    }

    /** Koppelt mit dem Code vom anderen Bildschirm. */
    fun <T> pair(host: String, port: Int, code: String, talk: (Line) -> T): T = connect(host, port, 3_000) { input, output ->
        val srp = Srp.Client(code)
        output.writeUTF(MAGIC); output.writeByte('K'.code); output.write(srp.public); output.flush()
        val salt = ByteArray(16).also(input::readFully)
        val server = ByteArray(Srp.SIZE).also(input::readFully)
        output.write(srp.proof(salt, server) ?: throw IOException("Unverständliche Antwort")); output.flush()
        if (input.read() != 1) throw WrongCodeException()
        if (!srp.confirms(ByteArray(32).also(input::readFully))) throw WrongCodeException()
        talk(Line(input, output, session(srp.key, "hin", salt, salt), session(srp.key, "her", salt, salt)))
    }

    /**
     * Nimmt Anrufe an.
     * @param key Schlüssel der gekoppelten Geräte, null ohne Kopplung
     * @param code der gerade gezeigte Code, null wenn nicht gekoppelt wird
     * @param onWrong ein falscher Code; wer den Code zeigt, soll ihn nach einigen davon wechseln
     * @param hold hält das Gerät wach, bis das Gespräch zu Ende ist: Ein Anruf weckt es nur für einen Augenblick
     */
    class Server(
        private val own: String, private val key: () -> ByteArray?, private val code: () -> String?, private val onWrong: () -> Unit,
        private val onCall: (Line, String) -> Unit, private val onPair: (Line, String) -> Unit, private val udpPort: Int = PORT,
        private val hold: () -> AutoCloseable? = { null },
    ) : Closeable {
        private val calls = try { ServerSocket(udpPort) } catch (_: IOException) { ServerSocket(0) }
        val port: Int = calls.localPort
        private val ear = try {
            DatagramSocket(null).apply { reuseAddress = true; broadcast = true; bind(InetSocketAddress(udpPort)) }
        } catch (_: IOException) { null }
        private val workers = ThreadPoolExecutor(0, 6, 20, TimeUnit.SECONDS, SynchronousQueue()) { Thread(it, "Abgleich").apply { isDaemon = true } }
        private val pairing = Any()

        init {
            thread {
                while (!calls.isClosed) {
                    val client = try { calls.accept() } catch (_: IOException) { if (!calls.isClosed) Thread.sleep(200); continue }
                    val held = hold()
                    try { workers.execute { held.use { client.use(::serve) } } } catch (_: RejectedExecutionException) { client.close(); held?.close() }
                }
            }
            if (ear != null) thread {
                val buffer = DatagramPacket(ByteArray(200), 200)
                while (!ear.isClosed) {
                    buffer.length = 200
                    try {
                        ear.receive(buffer)
                        val p = String(buffer.data, 0, buffer.length).split(' ')
                        if (p.size != 3 || p[0] != "$MAGIC?" || p[2] == own) continue
                        if (if (p[1] == PAIRING) code() != null else key()?.let(::tag) == p[1]) {
                            val answer = "$MAGIC! ${p[1]} $port $own".toByteArray()
                            ear.send(DatagramPacket(answer, answer.size, buffer.socketAddress))
                        }
                    } catch (_: IOException) { if (!ear.isClosed) Thread.sleep(200) }
                }
            }
        }

        private fun thread(work: () -> Unit) = Thread(work, "Abgleich").apply { isDaemon = true }.start()

        private fun serve(client: Socket) {
            try {
                client.soTimeout = 10_000
                client.tcpNoDelay = true
                val input = DataInputStream(client.getInputStream().buffered())
                val output = DataOutputStream(client.getOutputStream().buffered())
                val host = client.inetAddress.hostAddress!!
                if (input.readUTF() != MAGIC) return
                when (input.read().toChar()) {
                    'S' -> {
                        val theirs = ByteArray(16).also(input::readFully)
                        val mine = ByteArray(16).also(random::nextBytes)
                        output.write(mine); output.flush()
                        val key = key() ?: return
                        onCall(Line(input, output, session(key, "her", theirs, mine), session(key, "hin", theirs, mine)), host)
                    }
                    // Einer nach dem anderen, sonst liesse sich gleichzeitig öfter raten als erlaubt.
                    'K' -> synchronized(pairing) {
                        val a = ByteArray(Srp.SIZE).also(input::readFully)
                        val srp = Srp.Server(code() ?: return, a)
                        output.write(srp.salt); output.write(srp.public); output.flush()
                        // Wer hier auflegt, hat auch geraten.
                        val proof = ByteArray(32).also { try { input.readFully(it) } catch (e: IOException) { onWrong(); throw e } }
                        val answer = srp.confirm(proof)
                        if (answer == null) {
                            onWrong()
                            output.writeByte(0); output.flush()
                            // Bremst jemanden, der alle Codes durchprobiert.
                            Thread.sleep(800)
                            return
                        }
                        output.writeByte(1); output.write(answer); output.flush()
                        onPair(Line(input, output, session(srp.key, "her", srp.salt, srp.salt), session(srp.key, "hin", srp.salt, srp.salt)), host)
                    }
                }
            } catch (_: IOException) {
                // Gerät weg oder Verbindung abgebrochen: Beim nächsten Mal klappt es wieder.
            } catch (_: RuntimeException) {
                // Was immer da jemand geschickt hat: Es darf die App nicht beenden.
            }
        }

        override fun close() {
            try { calls.close() } catch (_: IOException) { }
            ear?.close()
            workers.shutdown() // ein laufender Abgleich darf fertig werden
        }
    }

    private fun session(key: ByteArray, way: String, a: ByteArray, b: ByteArray) = mac(key, way.toByteArray() + a + b)
    private fun mac(key: ByteArray, text: ByteArray): ByteArray = Mac.getInstance("HmacSHA256").run { init(SecretKeySpec(key, "HmacSHA256")); doFinal(text) }
    fun digest(bytes: ByteArray): String = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    private fun frame(out: DataOutputStream, bytes: ByteArray) { out.writeInt(bytes.size); out.write(bytes); out.flush() }
    private fun frame(input: DataInputStream, max: Int): ByteArray? {
        val size = try { input.readInt() } catch (_: java.io.EOFException) { return null }
        if (size !in 0..max) throw IOException("Nachricht zu gross")
        // Nicht auf Zuruf Speicher belegen: erst wachsen, wenn wirklich etwas ankommt.
        val out = ByteArrayOutputStream(minOf(size, 65_536))
        val part = ByteArray(16_384)
        var left = size
        while (left > 0) { val n = input.read(part, 0, minOf(left, part.size)); if (n < 0) throw IOException("abgebrochen"); out.write(part, 0, n); left -= n }
        return out.toByteArray()
    }
}
