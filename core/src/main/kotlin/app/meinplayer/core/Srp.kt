package app.meinplayer.core

import java.math.BigInteger
import java.security.MessageDigest
import java.security.SecureRandom

/**
 * SRP-6a (RFC 5054, 2048 Bit): Zwei Geräte einigen sich über einen kurzen Code auf einen langen Schlüssel.
 * Wer im WLAN mithört, erfährt weder Code noch Schlüssel; wer sich dazwischensetzt, hat je Verbindung genau einen Rateversuch.
 */
object Srp {
    private val N = BigInteger(
        "AC6BDB41324A9A9BF166DE5E1389582FAF72B6651987EE07FC3192943DB56050A37329CBB4A099ED8193E0757767A13DD52312AB4B03310DCD7F48A9DA04FD50" +
            "E8083969EDB767B0CF6095179A163AB3661A05FBD5FAAAE82918A9962F0B93B855F97993EC975EEAA80D740ADBF4FF747359D041D5C33EA71D281E446B14773B" +
            "CA97B43A23FB801676BD207A436C6481F1D2B9078717461A5B9D32E688F87748544523B524B0D57D5EA77A2775D2ECFA032CFBDBF52FB3786160279004E57AE6" +
            "AF874E7303CE53299CCC041C7BC308D82A5698F3A8D0C38271AE35F8E9DBFBB694B5C803D89F7AE435DE236D525F54759B65E372FCD68EF20FA7111F9E4AFF73", 16,
    )
    private val g = BigInteger.valueOf(2)
    const val SIZE = 256
    private val k = number(hash(pad(N), pad(g)))
    private val random = SecureRandom()

    /** Das Gerät, auf dem der Code eingetippt wird. */
    class Client(private val code: String) {
        private val a = secret()
        val public: ByteArray = pad(g.modPow(a, N))
        private lateinit var expected: ByteArray
        lateinit var key: ByteArray private set

        /** @return Beweis, den Code zu kennen; null, wenn die Gegenseite Unsinn schickt */
        fun proof(salt: ByteArray, server: ByteArray): ByteArray? {
            val B = number(server)
            if (B.mod(N).signum() == 0) return null
            val u = number(hash(public, server))
            if (u.signum() == 0) return null
            val x = x(salt, code)
            key = hash(pad((B - k * g.modPow(x, N)).mod(N).modPow(a + u * x, N)))
            return proof(public, server, key).also { expected = hash(public, it, key) }
        }

        fun confirms(answer: ByteArray) = MessageDigest.isEqual(expected, answer)
    }

    /** Das Gerät, das den Code zeigt. */
    class Server(code: String, private val client: ByteArray) {
        val salt = ByteArray(16).also(random::nextBytes)
        private val v = g.modPow(x(salt, code), N)
        private val b = secret()
        val public: ByteArray = pad((k * v + g.modPow(b, N)).mod(N))
        lateinit var key: ByteArray private set

        /** @return Gegenbeweis; null, wenn der Code nicht stimmt */
        fun confirm(proof: ByteArray): ByteArray? {
            val A = number(client)
            if (A.mod(N).signum() == 0) return null
            key = hash(pad((A * v.modPow(number(hash(client, public)), N)).mod(N).modPow(b, N)))
            return if (MessageDigest.isEqual(proof(client, public, key), proof)) hash(client, proof, key) else null
        }
    }

    private fun secret() = BigInteger(256, random).setBit(255)
    private fun x(salt: ByteArray, code: String) = number(hash(salt, hash("MeinPlayer:$code".toByteArray())))
    private fun proof(a: ByteArray, b: ByteArray, key: ByteArray) = hash("Beweis".toByteArray(), a, b, key)
    private fun number(bytes: ByteArray) = BigInteger(1, bytes)
    private fun pad(n: BigInteger): ByteArray = n.toByteArray().let { b -> if (b.size > SIZE) b.copyOfRange(b.size - SIZE, b.size) else ByteArray(SIZE - b.size) + b }
    private fun hash(vararg parts: ByteArray): ByteArray = MessageDigest.getInstance("SHA-256").run { parts.forEach(::update); digest() }
}
