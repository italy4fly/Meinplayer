package app.meinplayer.ui

import kotlinx.coroutines.launch
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Licht von links oben auf einer Glaskante, ein schwächerer Widerschein rechts unten. */
val Rim = Brush.linearGradient(0f to Color.White.copy(alpha = 0.38f), 0.35f to Color.White.copy(alpha = 0.10f), 0.7f to Color.White.copy(alpha = 0.05f), 1f to Color.White.copy(alpha = 0.22f))

/** Ein Tropfen zwischen zwei Kanten. Die vordere eilt voraus, die hintere kommt nach: So zieht er sich beim Gleiten in die Länge. */
class Drop internal constructor(at: Pair<Float, Float>?) {
    internal val start = Animatable(at?.first ?: 0f)
    internal val end = Animatable(at?.second ?: 0f)
    internal val alpha = Animatable(if (at == null) 0f else 1f)
}

/** @param at Anfang und Ende, null blendet ihn aus */
@Composable
fun rememberDrop(at: Pair<Float, Float>?, quick: Float = 900f, slow: Float = 320f): Drop {
    val drop = remember { Drop(at) }
    // Überdauert den einzelnen Schritt: Nur so behält der Tropfen seinen Schwung, während das Ziel mit dem Finger wandert.
    val scope = rememberCoroutineScope()
    LaunchedEffect(at) {
        if (at == null) { drop.alpha.animateTo(0f, tween(120)); return@LaunchedEffect }
        // Taucht er neu auf, dann gleich am richtigen Ort und nicht von irgendwoher.
        if (drop.alpha.value == 0f) { drop.start.snapTo(at.first); drop.end.snapTo(at.second) }
        val onwards = at.first >= drop.start.value
        if (drop.alpha.targetValue != 1f) scope.launch { drop.alpha.animateTo(1f, tween(120)) }
        scope.launch { drop.start.animateTo(at.first, spring(0.78f, if (onwards) slow else quick)) }
        scope.launch { drop.end.animateTo(at.second, spring(0.78f, if (onwards) quick else slow)) }
    }
    return drop
}

/** Dasselbe für eine senkrechte Leiste: Der Tropfen fällt von oben nach unten. */
fun Modifier.dropBehindColumn(drop: Drop, inset: Dp) = drawBehind {
    val gap = inset.toPx()
    val top = drop.start.value * size.height + gap
    val height = (drop.end.value - drop.start.value) * size.height - 2 * gap
    if (height <= 0f || drop.alpha.value == 0f) return@drawBehind
    val width = (size.width - 2 * gap) * (1f - 0.16f * drop.stretch())
    val at = Offset((size.width - width) / 2, top)
    val round = CornerRadius(minOf(width, height, 48.dp.toPx()) / 2)
    drawRoundRect(Color.White.copy(alpha = 0.17f), at, Size(width, height), round, alpha = drop.alpha.value)
    val line = 1.dp.toPx()
    drawRoundRect(
        Brush.linearGradient(0f to Color.White.copy(alpha = 0.42f), 0.5f to Color.White.copy(alpha = 0.06f), 1f to Color.White.copy(alpha = 0.24f), start = at, end = Offset(at.x + width, top + height)),
        at + Offset(line / 2, line / 2), Size(width - line, (height - line).coerceAtLeast(0f)), round, drop.alpha.value, Stroke(line),
    )
}

/** Zeichnet den Tropfen hinter eine Reihe. Seine Kanten sind Anteile der Breite. */
fun Modifier.dropBehind(drop: Drop, inset: Dp) = drawBehind {
    val gap = inset.toPx()
    val left = drop.start.value * size.width + gap
    val width = (drop.end.value - drop.start.value) * size.width - 2 * gap
    if (width <= 0f || drop.alpha.value == 0f) return@drawBehind
    // Gestreckt wird er flacher, wie Wasser.
    val stretch = drop.stretch()
    val height = (size.height - 2 * gap) * (1f - 0.16f * stretch)
    val at = Offset(left, (size.height - height) / 2)
    val round = CornerRadius(minOf(width, height) / 2)
    drawRoundRect(Color.White.copy(alpha = 0.17f), at, Size(width, height), round, alpha = drop.alpha.value)
    val line = 1.dp.toPx()
    drawRoundRect(
        Brush.linearGradient(0f to Color.White.copy(alpha = 0.42f), 0.5f to Color.White.copy(alpha = 0.06f), 1f to Color.White.copy(alpha = 0.24f), start = at, end = Offset(left + width, at.y + height)),
        at + Offset(line / 2, line / 2), Size((width - line).coerceAtLeast(0f), height - line), round, drop.alpha.value, Stroke(line),
    )
}

private fun Drop.stretch(): Float {
    val goal = end.targetValue - start.targetValue
    return if (goal <= 0f) 0f else ((end.value - start.value) / goal - 1f).coerceIn(0f, 1f)
}
