package app.meinplayer.core

import kotlin.math.abs
import kotlin.math.roundToInt

/** Deutsches Fernsehen sendet 50 Bilder je Sekunde, Boxen zeigen meist 60: Ohne Anpassung ruckelt jeder Schwenk. */
object FrameRate {
    data class Mode(val id: Int, val width: Int, val height: Int, val hz: Float)

    /** Bilder je Sekunde aus den Zeitstempeln (µs) aufeinanderfolgender Bilder; null, solange sie nicht gleichmäßig sind. */
    fun measure(timesUs: List<Long>): Float? {
        val gaps = timesUs.zipWithNext { a, b -> b - a }
        if (gaps.size < 24) return null
        val typical = gaps.sorted()[gaps.size / 2]
        if (typical !in 5_000..100_000) return null
        // Ein verlorenes Bild oder ein Sprung im Stream darf den Schnitt nicht verfälschen.
        val steady = gaps.filter { abs(it - typical) <= typical / 8 + 1_000 }
        if (steady.size < gaps.size * 0.8) return null
        return (1_000_000 / steady.average()).toFloat()
    }

    /** @return der Bildmodus, in dem jedes Bild gleich lang steht – oder null, wenn der jetzige passt oder keiner besser ist. */
    fun choose(fps: Float, current: Mode, modes: List<Mode>): Mode? {
        fun error(m: Mode): Float { val n = m.hz / fps; val whole = n.roundToInt(); return if (whole < 1) 1f else abs(n - whole) / whole }
        if (fps < 10 || error(current) < TOLERANCE) return null
        // Die Auflösung bleibt immer gleich; mehr als 60 Hz bringt beim Fernsehen nichts.
        return modes.filter { it.width == current.width && it.height == current.height && it.hz < 61 && error(it) < TOLERANCE }.maxByOrNull { it.hz }
    }

    /** 23,976 statt 24 fällt niemandem auf, 50 statt 60 sofort. */
    private const val TOLERANCE = 0.004f
}
