package app.meinplayer.ui

import androidx.compose.runtime.compositionLocalOf

/** Wie viel Platz eine Seite auf einem faltbaren Handy hat. Überall sonst gilt [USUAL]. */
enum class Room {
    USUAL,
    /** Eine von zwei Spalten nebeneinander: so breit wie ein schmales Handy. */
    HALF,
    /** Der ganze aufgeklappte Bildschirm. */
    WIDE,
}

val LocalRoom = compositionLocalOf { Room.USUAL }

/** Was in der Spalte daneben offen ist, damit die Liste es hervorheben kann. */
val LocalBeside = compositionLocalOf<Screen?> { null }
