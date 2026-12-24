package app.meinplayer.data

import android.os.SystemClock
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Die Eltern-PIN: prüfen, bremsen, vergessen. */
class PinLock(private val user: UserStore, private val clock: () -> Long = SystemClock::elapsedRealtime) {
    // Neustart der App hilft nicht: Die Wartezeit beginnt dann von vorn.
    private var blockedUntil = clock() + pause(user.family.value.pinFails)
    private var unlockedUntil = 0L

    val exists get() = user.family.value.pin != null
    val waitMs: Long get() = (blockedUntil - clock()).coerceAtLeast(0)

    /** Nach richtiger PIN lässt sich die Familie einige Minuten ohne erneutes Fragen verwalten. */
    val managing: Boolean get() = !user.active.child && (!exists || clock() < unlockedUntil)
    fun lock() { unlockedUntil = 0 }

    suspend fun set(pin: String) {
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        user.setPin(PinHash(encode(salt), encode(hash(pin, salt))))
        unlocked()
    }

    suspend fun check(pin: String): Boolean {
        val saved = user.family.value.pin ?: return false
        return attempt { MessageDigest.isEqual(hash(pin, decode(saved.salt)), decode(saved.hash)) }
    }

    /** Auch für das TV-Passwort bei "PIN vergessen": Raten wird überall gleich gebremst. */
    suspend fun attempt(test: suspend () -> Boolean): Boolean {
        if (waitMs > 0) return false
        val right = test()
        val fails = if (right) 0 else user.family.value.pinFails + 1
        if (fails != user.family.value.pinFails) user.setPinFails(fails)
        blockedUntil = clock() + pause(fails)
        if (right) unlocked()
        return right
    }

    private fun unlocked() { unlockedUntil = clock() + 5 * 60_000 }

    private suspend fun hash(pin: String, salt: ByteArray) = withContext(Dispatchers.Default) {
        SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(PBEKeySpec(pin.toCharArray(), salt, 120_000, 256)).encoded
    }

    private fun encode(b: ByteArray) = Base64.getEncoder().encodeToString(b)
    private fun decode(s: String) = Base64.getDecoder().decode(s)

    companion object {
        /** Fünf Versuche frei, danach 30 Sekunden, jedes Mal doppelt so lang, höchstens eine Viertelstunde. */
        fun pause(fails: Int): Long = if (fails < 5) 0 else (30_000L shl (fails - 5).coerceAtMost(5)).coerceAtMost(15 * 60_000)
    }
}
