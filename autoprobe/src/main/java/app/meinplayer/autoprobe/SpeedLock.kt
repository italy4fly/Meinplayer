package app.meinplayer.autoprobe

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * Zweite Sperre zusätzlich zu der von Android Auto: Rollt das Auto laut GPS, ist Schluss.
 * Sie kann nur sperren, nie etwas erlauben, was Android Auto verbietet. [now] ist eine Uhr, die nur vorwärts läuft (ms).
 */
class SpeedLock(private val now: () -> Long) {
    var locked by mutableStateOf(false); private set
    private var last: Long? = null
    private var stillSince: Long? = null

    private fun age() = last?.let { now() - it } ?: Long.MAX_VALUE
    /** Kommt gerade etwas vom GPS? */
    val signal get() = age() < SIGNAL_MS
    /** Steht das Auto nachweislich lange genug? Ohne frische Messung ist nichts nachgewiesen, dann bleibt es gesperrt. */
    val mayRelease get() = locked && age() <= GAP_MS && stillSince?.let { now() - it >= STILL_MS } == true

    fun speed(kmh: Float) {
        if (!kmh.isFinite() || kmh < 0) return
        // Nach einer Lücke zählt der Stillstand von vorn, denn dazwischen kann das Auto gefahren sein.
        if (age() > GAP_MS) stillSince = null
        last = now()
        if (kmh > MOVING_KMH) locked = true
        if (kmh > STILL_KMH) stillSince = null else if (stillSince == null) stillSince = now()
    }

    fun release(): Boolean = mayRelease.also { if (it) { locked = false; stillSince = null } }

    /** Beim neuen Öffnen: Eine alte Sperre gilt weiter, ausser sie ist so alt, dass man sonst in der Tiefgarage ohne GPS nie mehr herauskäme. */
    fun reopened() { stillSince = null; if (age() > FORGET_MS) locked = false }

    companion object {
        const val MOVING_KMH = 5f; const val STILL_KMH = 3f
        const val STILL_MS = 5_000L; const val GAP_MS = 3_000L; const val SIGNAL_MS = 10_000L
        const val FORGET_MS = 15 * 60_000L // länger als jeder Strassentunnel
    }
}
