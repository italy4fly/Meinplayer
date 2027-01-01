package app.meinplayer.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.CacheDrawModifierNode
import androidx.compose.ui.draw.CacheDrawScope
import androidx.compose.ui.draw.DrawResult
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.isSimple
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.node.DelegatingNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

// Gemalt wird einmal je Grösse. Ein Verlauf, den sich verschieden grosse Flächen teilen, entstünde bei jeder Fläche neu, und drawWithCache vergisst alles, sobald die Seite neu zusammengestellt wird.

/** Wie drawWithCache, behält das Gemalte aber, solange [key] und Grösse gleich bleiben. @param paint ohne eigene Werte aus der Umgebung, alles steht in [key] */
internal fun <K> Modifier.painted(key: K, paint: CacheDrawScope.(K) -> DrawResult): Modifier = this then Painted(key, paint)

private class Painted<K>(private val key: K, private val paint: CacheDrawScope.(K) -> DrawResult) : ModifierNodeElement<PaintedNode<K>>() {
    override fun create() = PaintedNode(key, paint)
    override fun update(node: PaintedNode<K>) = node.set(key, paint)
    override fun InspectorInfo.inspectableProperties() { name = "painted"; value = key }
    override fun equals(other: Any?) = other is Painted<*> && other.key == key && other.paint === paint
    override fun hashCode() = key.hashCode()
}

private class PaintedNode<K>(private var key: K, private var paint: CacheDrawScope.(K) -> DrawResult) : DelegatingNode() {
    private val cache = delegate(CacheDrawModifierNode { paint(key) })
    fun set(key: K, paint: CacheDrawScope.(K) -> DrawResult) { this.key = key; this.paint = paint; cache.invalidateDrawCache() }
}

// ---- Licht auf den Kanten, in drei Stufen ----
// Fein (Hairline): Plakate, Zeilen, Tasten, Filter.  Mittel (Rim): Knöpfe.  Hell (brightRim, dazu ein Lichtstreif oben): grosse Flächen, Leisten, Suchfeld.

/** Licht von links oben, ein schwächerer Widerschein rechts unten. */
private fun light(a: Float, b: Float, c: Float, d: Float) = Brush.linearGradient(0f to Color.White.copy(alpha = a), 0.35f to Color.White.copy(alpha = b), 0.7f to Color.White.copy(alpha = c), 1f to Color.White.copy(alpha = d))
internal fun rimLight() = light(0.34f, 0.15f, 0.11f, 0.20f)
internal fun brightLight() = light(0.44f, 0.17f, 0.11f, 0.24f)

/** Die Kante eines Knopfes. */
fun Modifier.rim(shape: Shape): Modifier = painted(shape) { s -> val edge = edgeOf(s, rimLight()); onDrawWithContent { drawContent(); edge() } }

/** Die Kante einer Leiste oder grossen Fläche, oben mit einem weichen Lichtstreif. */
fun Modifier.brightRim(shape: Shape): Modifier = painted(shape) { s -> val edge = edgeOf(s, brightLight()); val streak = streakOf(); onDrawWithContent { drawContent(); edge(); streak() } }

/** [rim] für die Knöpfe von Material. */
@Composable
fun rimStroke(): BorderStroke = remember { BorderStroke(1.dp, rimLight()) }

internal fun CacheDrawScope.edgeOf(shape: Shape, brush: Brush): DrawScope.() -> Unit {
    val outline = shape.createOutline(size, layoutDirection, this); val line = 1.dp.toPx(); val pen = Stroke(line)
    val round = (outline as? Outline.Rounded)?.roundRect?.takeIf { it.isSimple }?.topLeftCornerRadius ?: CornerRadius.Zero.takeIf { outline is Outline.Rectangle }
    // Andere Formen werden auf der Kante nachgezogen; die äussere Hälfte schneidet die Form selbst ab.
    if (round == null) return { drawOutline(outline, brush, style = pen) }
    val area = Size((size.width - line).coerceAtLeast(0f), (size.height - line).coerceAtLeast(0f)); val corner = CornerRadius((round.x - line / 2).coerceAtLeast(0f))
    return { drawRoundRect(brush, Offset(line / 2, line / 2), area, corner, style = pen) }
}

/** Der Lichtstreif: wo auf der Breite, und wie deckend das Weiss dort ist. */
internal val STREAK = listOf(0.03f to 0f, 0.18f to 0.20f, 0.38f to 0.50f, 0.62f to 0.20f, 0.92f to 0f)
/** Ein Stück davon, von [from] bis [to] gemalt. Sein Verlauf reicht von [start] bis [end], [stops] zählt darin von 0 bis 1. */
internal class StreakPiece(val from: Float, val to: Float, val start: Float, val end: Float, val stops: List<Pair<Float, Float>>)

/**
 * In zwei Stücken mit je drei Farben, die sich an einer ganzen Pixelgrenze treffen: Das sieht aus wie ein einziger Verlauf mit fünf.
 * Den zu malen ist für Android erlaubt, doch ab vier Farben sucht Skia die Stufe mit einem Index, und mit fünf an dieser Stelle stürzte der Emulator jedes Mal ab. Der Index bleibt für jeden gemalten Bildpunkt im Rahmen, der Fehler liegt beim Emulator.
 * Vermutlich liest er ihn auch für Bildpunkte neben der Fläche, wo er nie gesetzt wurde.
 */
internal fun streakPieces(width: Float): List<StreakPiece> = listOf(0, 2).map { i ->
    val (a, b, c) = STREAK.subList(i, i + 3); val start = a.first * width; val end = c.first * width; val middle = (STREAK[2].first * width).roundToInt().toFloat()
    StreakPiece(if (i == 0) start else middle, if (i == 0) middle else end, start, end, listOf(0f to a.second, (b.first - a.first) / (c.first - a.first) to b.second, 1f to c.second))
}.filter { it.to > it.from }

internal fun CacheDrawScope.streakOf(): DrawScope.() -> Unit {
    val high = 1.dp.toPx()
    val parts = streakPieces(size.width).map { p -> p to Brush.horizontalGradient(*p.stops.map { (at, a) -> at to Color.White.copy(alpha = a) }.toTypedArray(), startX = p.start, endX = p.end) }
    return { for ((p, shine) in parts) drawRect(shine, Offset(p.from, 0f), Size(p.to - p.from, high)) }
}
