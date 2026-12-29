package app.meinplayer.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.times
import kotlinx.coroutines.delay

/**
 * Logo und Klang von Mascaro Intelligence, einmal beim Öffnen der App. Tippen oder eine Taste überspringt sie.
 * @param short nur der Schluss mit dem fertigen Logo, gut eine Sekunde
 * @param beneath die App baut sich schon unter dem laufenden Film auf, damit sie dasteht, wenn er geht
 * @param onSeen der Film war zu sehen, oder jemand wollte ihn nicht sehen
 */
class Intro(due: Boolean, val short: Boolean = false, val beneath: Boolean = false, private val onSeen: () -> Unit = {}) {
    enum class Phase { PLAYING, LEAVING, OVER }

    var phase by mutableStateOf(if (due) Phase.PLAYING else Phase.OVER); internal set
    private var running by mutableStateOf(false)
    /** Der Film läuft. */
    var started: Boolean
        get() = running
        // Kommt das Bild erst, wenn schon niemand mehr darauf wartet, war er nicht zu sehen.
        set(value) { if (value && !running && phase == Phase.PLAYING) onSeen(); running = value }
    /** Das erste Bild ist wirklich auf dem Bildschirm; nur mit [beneath] gebraucht. */
    var pictured by mutableStateOf(false)
    /** 1 = voll, 0 = weg; gilt für Bild und Ton. */
    val strength = Animatable(1f)

    fun skip() { if (phase == Phase.PLAYING) phase = Phase.LEAVING }
    /** Jemand will ihn nicht sehen. Das zählt wie gesehen. */
    fun wave() { if (phase == Phase.PLAYING) { onSeen(); skip() } }

    internal val shown get() = if (short) SHORT - LEAVE else SHOWN
    internal val patience get() = if (short) SHORT_PATIENCE else PATIENCE

    companion object {
        /** Nur Tests schalten das ab. */
        var enabled = true
        private const val LENGTH = 4_600L
        const val LEAVE = 450
        const val SHOWN = LENGTH - LEAVE
        /** Kommt bis dahin kein Bild, geht es ohne weiter. */
        const val PATIENCE = 3_000L
        /** Die kurze Fassung, das Ausblenden eingerechnet. */
        const val SHORT = 1_200L
        /** Für eine gute Sekunde Logo wartet niemand drei. */
        const val SHORT_PATIENCE = 1_200L
    }
}

/** Darüber läuft noch der Vorspann: Nichts von hier darf ein Fenster öffnen oder Zurück bekommen. */
val LocalBehindFilm = compositionLocalOf { false }

private val Ground = Color(0xFF070D11)

/** @param film zeichnet das Bild und spielt den Ton, setzt [Intro.started] und ruft bei Fehlern [Intro.skip] */
@Composable
fun WithIntro(intro: Intro, film: @Composable (Modifier) -> Unit, content: @Composable () -> Unit) {
    Box(Modifier.fillMaxSize()) {
        // Erst danach aufbauen: So ruckelt nichts, und keine Taste trifft etwas, das noch niemand sieht.
        if (!intro.beneath) { if (intro.phase != Intro.Phase.PLAYING) content() }
        else if (intro.phase != Intro.Phase.PLAYING || intro.pictured) {
            val hidden = intro.phase == Intro.Phase.PLAYING
            // Nicht vorlesen, was noch unter dem Film liegt, und den Fokus behält er auch.
            Box(if (hidden) Modifier.fillMaxSize().clearAndSetSemantics { }.focusProperties { onEnter = { cancelFocusChange() } }.focusGroup() else Modifier.fillMaxSize()) {
                CompositionLocalProvider(LocalBehindFilm provides hidden) { content() }
            }
        }
        if (intro.phase == Intro.Phase.OVER) return@Box
        LaunchedEffect(intro.started) {
            // Langsame Geräte brauchen lange, bis überhaupt etwas zu sehen ist. Das zählt nicht mit.
            if (!intro.started) repeat(2) { withFrameNanos { } }
            delay(if (intro.started) intro.shown else intro.patience); intro.skip()
        }
        LaunchedEffect(intro.phase) { if (intro.phase == Intro.Phase.LEAVING) { intro.strength.animateTo(0f, tween(Intro.LEAVE)); intro.phase = Intro.Phase.OVER } }
        val focus = remember { FocusRequester() }
        val playing = intro.phase == Intro.Phase.PLAYING
        val input = if (!playing) Modifier else Modifier.focusRequester(focus)
            .onPreviewKeyEvent { e -> if (e.key in loud) false else { if (e.type == KeyEventType.KeyDown) intro.wave(); true } }
            .focusable().clickable(remember { MutableInteractionSource() }, null) { intro.wave() }
        if (playing) LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
        BoxWithConstraints(Modifier.fillMaxSize().graphicsLayer { alpha = intro.strength.value }.background(Ground).then(input), Alignment.Center) {
            // Hochkant ist das Bild breiter als der Bildschirm, aber nur so weit, dass der Schriftzug ganz bleibt.
            val width = maxOf(maxWidth, minOf(maxHeight * (16f / 9f), maxWidth * (1 / 0.56f)))
            val height = width * (9f / 16f)
            val edges = height < maxHeight
            // Kurz erscheint das Logo mitten aus dem Film: weich statt schlagartig, und erst mit dem ersten Bild. Ein Schleier davor, denn unsichtbar bekäme der Film gar kein Bild.
            val veil by animateFloatAsState(if (intro.short && !intro.pictured) 1f else 0f, tween(150), label = "Logo")
            Box(Modifier.requiredSize(width, height).drawWithContent {
                drawContent()
                if (veil > 0f) drawRect(Ground, alpha = veil)
                if (edges) drawRect(Brush.verticalGradient(0f to Ground, 0.2f to Color.Transparent, 0.8f to Color.Transparent, 1f to Ground))
            }) { film(Modifier.fillMaxSize()) }
        }
    }
}

private val loud = setOf(Key.VolumeUp, Key.VolumeDown, Key.VolumeMute)
