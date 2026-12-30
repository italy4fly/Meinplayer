package app.meinplayer.ui

import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.unit.Dp

/** Wie viel Platz eine Seite auf einem faltbaren Handy oder Tablet hat. Überall sonst gilt [USUAL]. */
enum class Room {
    USUAL,
    /** Eine von zwei Spalten nebeneinander: so breit wie ein schmales Handy. */
    HALF,
    /** Der ganze aufgeklappte Bildschirm. */
    WIDE,
}

val LocalRoom = compositionLocalOf { Room.USUAL }

/**
 * Die Bühne der aufgeklappten Startseite. Sie teilt sich am Scharnier, damit nichts Wichtiges im Knick liegt.
 * @param left so breit ist die Seite links vom Scharnier
 */
data class Stage(val left: Dp, val height: Dp)

val LocalStage = compositionLocalOf<Stage?> { null }

/** Was in der Spalte daneben offen ist, damit die Liste es hervorheben kann. */
val LocalBeside = compositionLocalOf<Screen?> { null }
