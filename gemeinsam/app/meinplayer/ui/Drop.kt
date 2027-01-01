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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

private val SheetTint = Color(0xFFA9C1DC)
/** Der dunkle Grund im Glas grosser Flächen. */
private val DeepGlass = Color(0xFF161920).copy(alpha = 0.60f)

private data class PaneLook(val shape: Shape, val warm: Boolean, val small: Boolean, val base: Color)

/**
 * Eine Fläche aus Glas. Grosse sind dunkler als das Licht dahinter und leben von ihrer Kante samt Lichtstreif oben. Gemalt statt weichgezeichnet, darum überall gleich schnell, und in einem Zug.
 * @param warm für die Kinder  @param small für Felder und Zeilen: heller, damit man sie auf einer grossen Fläche noch sieht  @param base der Grund im Glas, dunkler oder deckend, wo etwas durchschiene
 */
fun Modifier.pane(shape: Shape, warm: Boolean = false, small: Boolean = false, base: Color = DeepGlass): Modifier = clip(shape).painted(PaneLook(shape, warm, small, base)) { p ->
    val (from, to) = when {
        p.warm -> Color(0xFFF0A33C).copy(alpha = 0.44f) to Color(0xFFC07A26).copy(alpha = 0.34f)
        p.small -> SheetTint.copy(alpha = 0.16f) to SheetTint.copy(alpha = 0.09f)
        else -> SheetTint.copy(alpha = 0.11f).compositeOver(p.base) to SheetTint.copy(alpha = 0.05f).compositeOver(p.base)
    }
    val fill = Brush.verticalGradient(listOf(from, to))
    val edge = edgeOf(p.shape, if (p.warm) Brush.verticalGradient(listOf(Color(0xFFFFD58A), Color(0xFFF0A33C).copy(alpha = 0.75f))) else if (p.small) rimLight() else brightLight())
    val streak = if (p.small) null else streakOf()
    onDrawWithContent { drawRect(fill); drawContent(); edge(); streak?.invoke(this) }
}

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

/** Das Licht auf seiner Kante. Es hängt an der Leiste und nicht am Tropfen: Beim Gleiten entsteht nichts neu. */
private val DropLight = listOf(Color.White.copy(alpha = 0.42f), Color.White.copy(alpha = 0.08f), Color.White.copy(alpha = 0.24f))

/** Dasselbe für eine senkrechte Leiste: Der Tropfen fällt von oben nach unten. */
fun Modifier.dropBehindColumn(drop: Drop, inset: Dp) = painted(drop to inset) { (drop, inset) -> val edge = Brush.horizontalGradient(DropLight); onDrawBehind {
    val gap = inset.toPx()
    val top = drop.start.value * size.height + gap
    val height = (drop.end.value - drop.start.value) * size.height - 2 * gap
    if (height <= 0f || drop.alpha.value == 0f || "tropfen" in without) return@onDrawBehind
    val width = (size.width - 2 * gap) * (1f - 0.16f * drop.stretch())
    val at = Offset((size.width - width) / 2, top)
    val round = CornerRadius(minOf(width, height, 48.dp.toPx()) / 2)
    drawRoundRect(Color.White.copy(alpha = 0.20f), at, Size(width, height), round, alpha = drop.alpha.value)
    val line = 1.dp.toPx()
    drawRoundRect(edge, at + Offset(line / 2, line / 2), Size(width - line, (height - line).coerceAtLeast(0f)), round, drop.alpha.value, Stroke(line))
} }

/** Zeichnet den Tropfen hinter eine Reihe. Seine Kanten sind Anteile der Breite. */
fun Modifier.dropBehind(drop: Drop, inset: Dp) = painted(drop to inset) { (drop, inset) -> val edge = Brush.verticalGradient(DropLight); onDrawBehind {
    val gap = inset.toPx()
    val left = drop.start.value * size.width + gap
    val width = (drop.end.value - drop.start.value) * size.width - 2 * gap
    if (width <= 0f || drop.alpha.value == 0f || "tropfen" in without) return@onDrawBehind
    // Gestreckt wird er flacher, wie Wasser.
    val stretch = drop.stretch()
    val height = (size.height - 2 * gap) * (1f - 0.16f * stretch)
    val at = Offset(left, (size.height - height) / 2)
    val round = CornerRadius(minOf(width, height) / 2)
    drawRoundRect(Color.White.copy(alpha = 0.20f), at, Size(width, height), round, alpha = drop.alpha.value)
    val line = 1.dp.toPx()
    drawRoundRect(edge, at + Offset(line / 2, line / 2), Size((width - line).coerceAtLeast(0f), height - line), round, drop.alpha.value, Stroke(line))
} }

private fun Drop.stretch(): Float {
    val goal = end.targetValue - start.targetValue
    return if (goal <= 0f) 0f else ((end.value - start.value) / goal - 1f).coerceIn(0f, 1f)
}
