package app.abyssal.ui

import android.util.Log
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.material3.adaptive.currentWindowAdaptiveInfoV2
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.window.layout.WindowLayoutInfo
import app.abyssal.GameViewModel
import app.abyssal.fold.DeckLayout
import app.abyssal.fold.isCompactWindow
import app.abyssal.fold.resolveDeckLayout
import app.abyssal.game.Phase
import kotlinx.coroutines.flow.Flow

/** Wurzel der Oberfläche: Spieltakt, Wahl des Layouts, Zurück-Geste. */
@Composable
fun AbyssalApp(vm: GameViewModel, layoutInfo: Flow<WindowLayoutInfo>) = AbyssalTheme {
    // Nur als State weitergereicht und erst beim Zeichnen gelesen.
    val state = vm.state.collectAsStateWithLifecycle()
    val hud by vm.hud.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val window = LocalWindowInfo.current.containerSize
    val fold by layoutInfo.collectAsStateWithLifecycle(null)

    // Uhr für Schwebstoffe, Lichter und Propeller. Läuft auch in der Einsatzbesprechung.
    val clock = remember { mutableDoubleStateOf(0.0) }
    val animated = hud.phase != Phase.PAUSED && hud.phase != Phase.FAILED
    LaunchedEffect(animated) {
        // In Pause steht das Bild still und der Bildschirm muss nicht neu gezeichnet werden.
        if (!animated) { vm.onFrame(0f); return@LaunchedEffect }
        var last = withFrameNanos { it }
        while (true) withFrameNanos { now ->
            val seconds = (now - last) / 1e9f
            last = now
            clock.doubleValue += seconds.coerceIn(0f, 0.05f)
            vm.onFrame(seconds)
        }
    }

    val layout = resolveDeckLayout(
        window = window,
        compact = currentWindowAdaptiveInfoV2().windowSizeClass.isCompactWindow,
        info = fold,
        override = settings.layoutOverride,
    )
    val cover = layout is DeckLayout.Cover
    LaunchedEffect(cover) { vm.onLayout(cover) }
    LaunchedEffect(layout, window, fold) { Log.d("AbyssalDeck", "$layout, Fenster $window, $fold") } // liest falttest.sh

    BackHandler(hud.phase == Phase.RUNNING) { vm.setPaused(true) }

    val view = LocalView.current
    DisposableEffect(hud.phase) {
        view.keepScreenOn = hud.phase == Phase.RUNNING
        onDispose { view.keepScreenOn = false }
    }

    CompositionLocalProvider(LocalDensity provides testDensity(cover)) {
        // Ausgeblendete Leisten zählen null; in geteilten Fenstern bleiben sie sichtbar und brauchen Platz.
        val safe = WindowInsets.systemBars.union(WindowInsets.displayCutout).asPaddingValues()
        val deck = DeckScope(state, clock, hud, settings, vm, safe, layout)
        when (layout) {
            is DeckLayout.Tabletop -> TabletopLayout(deck, layout.hinge)
            is DeckLayout.Expanded -> ExpandedLayout(deck, layout.hinge)
            DeckLayout.Cover -> CoverLayout(deck)
        }
    }
}

/** Verkleinert die grossen Layouts, wenn der Test-Schalter sie in einem zu kleinen Fenster erzwingt. */
@Composable
private fun testDensity(cover: Boolean): Density {
    val density = LocalDensity.current
    val window = LocalWindowInfo.current.containerSize
    if (cover || currentWindowAdaptiveInfoV2().windowSizeClass.isCompactWindow.not()) return density
    val scale = minOf(1f, window.width / density.density / 840f, window.height / density.density / 800f)
    return Density(density.density * scale, density.fontScale)
}

/**
 * Verhindert, dass Berührungen durch ein Menü hindurch die Instrumente treffen. Ein Empfänger genügt
 * dafür; konsumieren dürfte er nichts, sonst brächen die Knöpfe im Menü ihre Klicks ab.
 */
internal fun Modifier.blockTouches() = pointerInput(Unit) {
    awaitPointerEventScope { while (true) awaitPointerEvent() }
}

// Ausschnitte der sicheren Abstände für die Bereiche, die nur manche Ränder berühren.

@Composable
internal fun PaddingValues.topAndSides() = only(top = true, start = true, end = true)

@Composable
internal fun PaddingValues.bottomAndSides() = only(bottom = true, start = true, end = true)

@Composable
internal fun PaddingValues.topAndStart() = only(top = true, start = true)

@Composable
internal fun PaddingValues.bottomAndStart() = only(bottom = true, start = true)

@Composable
internal fun PaddingValues.endAndVertical() = only(top = true, bottom = true, end = true)

@Composable
private fun PaddingValues.only(top: Boolean = false, bottom: Boolean = false, start: Boolean = false, end: Boolean = false): PaddingValues {
    val direction: LayoutDirection = LocalLayoutDirection.current
    return PaddingValues(
        start = if (start) calculateStartPadding(direction) else 0.dp,
        top = if (top) calculateTopPadding() else 0.dp,
        end = if (end) calculateEndPadding(direction) else 0.dp,
        bottom = if (bottom) calculateBottomPadding() else 0.dp,
    )
}
