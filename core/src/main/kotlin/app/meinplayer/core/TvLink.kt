package app.meinplayer.core

import java.io.IOException
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.Socket
import java.security.SecureRandom
import java.security.cert.X509Certificate
import javax.net.ssl.KeyManager
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLEngine
import javax.net.ssl.X509ExtendedTrustManager

/** Tasten, die Google Cast nicht kennt oder die über HDMI nicht ankommen. */
enum class TvKey { VOLUME_UP, VOLUME_DOWN, MUTE }

/** Direkter Draht zum Fernseher, an Google Cast vorbei. Alle Aufrufe werfen [TvProblem], wenn es nicht klappt. */
interface TvLink {
    suspend fun press(key: TvKey)
    /** @param off nur ausschalten; sonst wechselt die Taste zwischen An und Aus. */
    suspend fun power(off: Boolean)
    fun close()
}

class TvProblem(val reason: Reason, cause: Throwable? = null) : IOException(reason.name, cause) {
    enum class Reason { UNREACHABLE, NOT_ALLOWED, WRONG_CODE }
}

/**
 * Fernseher weisen sich im Heimnetz mit selbst ausgestellten Zertifikaten aus, die niemand beglaubigt.
 * Nur für diese Verbindungen: Es gehen Tastendrücke darüber, keine Zugangsdaten.
 */
internal object LocalTls {
    val trust = object : X509ExtendedTrustManager() {
        override fun getAcceptedIssuers() = emptyArray<X509Certificate>()
        override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) = Unit
        override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?, socket: Socket?) = Unit
        override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?, engine: SSLEngine?) = Unit
        override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) = Unit
        override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?, socket: Socket?) = Unit
        override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?, engine: SSLEngine?) = Unit
    }

    fun context(key: KeyManager? = null): SSLContext =
        SSLContext.getInstance("TLS").apply { init(key?.let { arrayOf(it) }, arrayOf(trust), SecureRandom()) }
}

/** Weckt ein Gerät, das nur noch auf seine Netzwerkadresse hört. */
internal fun wakeOnLan(mac: String, broadcast: List<String>) {
    val address = mac.split(':', '-').mapNotNull { it.toIntOrNull(16)?.toByte() }.toByteArray()
    if (address.size != 6) return
    val packet = ByteArray(6) { -1 } + (1..16).flatMap { address.asList() }
    DatagramSocket().use { socket ->
        socket.broadcast = true
        repeat(3) { broadcast.forEach { to -> runCatching { socket.send(DatagramPacket(packet, packet.size, InetAddress.getByName(to), 9)) } } }
    }
}
