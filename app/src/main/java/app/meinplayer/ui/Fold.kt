package app.meinplayer.ui

import android.app.Activity
import android.graphics.Rect
import androidx.activity.compose.LocalActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.State
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.window.layout.FoldingFeature
import androidx.window.layout.WindowInfoTracker
import app.meinplayer.BuildConfig
import app.meinplayer.PLAYS_HERE

/** Das Scharnier, soweit es durch unser Fenster läuft. @param half das Gerät steht halb offen */
internal data class Hinge(val at: Rect, val upright: Boolean, val half: Boolean)

/** Wie viel Platz das Fenster hat und wie ein faltbares Handy gerade daliegt. Fernbedienung und Fernseher haben immer dieselbe Haltung: [USUAL]. */
data class Posture(
    val size: DpSize = DpSize.Zero,
    /** Aufgeklappt oder auf einem Tablet, mit genug Platz für zwei Spalten. */
    val wide: Boolean = false,
    /** Wo das Scharnier von oben nach unten läuft, gemessen vom linken Rand: Dort gehört die Lücke zwischen den Spalten hin. */
    val seam: Dp? = null,
    /** Aufgestellt wie ein kleiner Laptop: bis hier geht die obere Hälfte, ab da die untere. */
    val table: Pair<Dp, Dp>? = null,
) {
    /** Breit genug, dass die Bedienung im Player unter beide Daumen passt. In einem halben Fenster ist es dafür zu eng. */
    val thumbs get() = wide && size.width >= 720.dp
    companion object { val USUAL = Posture() }
}

/** Eine Quelle für die ganze App: Wer erst später dazukommt, weiss sofort, wie das Handy daliegt, und muss sich nicht noch einmal neu anordnen. */
internal val LocalHinge = compositionLocalOf<State<Hinge?>?> { null }

@Composable
internal fun WithHinge(content: @Composable () -> Unit) {
    val activity = LocalActivity.current
    if (!BuildConfig.HINGE || activity == null) return content()
    CompositionLocalProvider(LocalHinge provides rememberHinge(activity), content = content)
}

@Composable
private fun rememberHinge(activity: Activity): State<Hinge?> = produceState<Hinge?>(null, activity) {
    WindowInfoTracker.getOrCreate(activity).windowLayoutInfo(activity).collect { info ->
        value = info.displayFeatures.filterIsInstance<FoldingFeature>().firstOrNull()?.let {
            Hinge(it.bounds, it.orientation == FoldingFeature.Orientation.VERTICAL, it.state == FoldingFeature.State.HALF_OPENED)
        }
    }
}

@Composable
fun rememberPosture(): Posture {
    if (!PLAYS_HERE) return Posture.USUAL
    val activity = LocalActivity.current ?: return Posture.USUAL
    // Ohne Scharnier zählt nur die Grösse: Ein Tablet teilt sich genau in der Mitte.
    val hinge = if (BuildConfig.HINGE) (LocalHinge.current ?: rememberHinge(activity)).value else null
    val window = LocalWindowInfo.current.containerSize
    return with(LocalDensity.current) {
        val size = DpSize(window.width.toDp(), window.height.toDp())
        val h = hinge
        Posture(
            size, wide = size.width >= 600.dp && size.height >= 440.dp,
            seam = h?.takeIf { it.upright }?.let { ((it.at.left + it.at.right) / 2).toDp() }?.takeIf { it > 0.dp && it < size.width },
            // Während des Drehens stimmen Fenster und Scharnier kurz nicht überein.
            table = h?.takeIf { !it.upright && it.half }?.let { it.at.top.toDp() to it.at.bottom.toDp() }?.takeIf { (top, bottom) -> top >= 200.dp && size.height - bottom >= 200.dp },
        )
    }
}
