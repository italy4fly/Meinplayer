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

/** Nur für die Probe im Ablauf: was gerade nicht gemalt werden soll. Kommt danach wieder heraus. */
internal val without: List<String> by lazy { try { Runtime.getRuntime().exec(arrayOf("getprop", "debug.mp.probe")).inputStream.bufferedReader().readLine().orEmpty().split("+") } catch (_: java.io.IOException) { emptyList() } }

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
    if ("kante" in without) return {}
    val outline = shape.createOutline(size, layoutDirection, this); val line = 1.dp.toPx(); val pen = Stroke(line)
    val round = (outline as? Outline.Rounded)?.roundRect?.takeIf { it.isSimple }?.topLeftCornerRadius ?: CornerRadius.Zero.takeIf { outline is Outline.Rectangle }
    // Andere Formen werden auf der Kante nachgezogen; die äussere Hälfte schneidet die Form selbst ab.
    if (round == null) return { drawOutline(outline, brush, style = pen) }
    val area = Size((size.width - line).coerceAtLeast(0f), (size.height - line).coerceAtLeast(0f)); val corner = CornerRadius((round.x - line / 2).coerceAtLeast(0f))
    return { drawRoundRect(brush, Offset(line / 2, line / 2), area, corner, style = pen) }
}

internal fun CacheDrawScope.streakOf(): DrawScope.() -> Unit {
    if ("streif" in without) return {}
    if ("streifkurz" in without) { val w = size.width.coerceAtLeast(1f); val l = Size(size.width, 1.dp.toPx()); val s = Brush.horizontalGradient(0f to Color.Transparent, 0.38f to Color.White.copy(alpha = 0.5f), 1f to Color.Transparent, startX = 0f, endX = w); return { drawRect(s, size = l) } }
    val wide = size.width.coerceAtLeast(1f); val line = Size(size.width, 1.dp.toPx())
    val shine = Brush.horizontalGradient(0.03f to Color.Transparent, 0.18f to Color.White.copy(alpha = 0.20f), 0.38f to Color.White.copy(alpha = 0.50f), 0.62f to Color.White.copy(alpha = 0.20f), 0.92f to Color.Transparent, startX = 0f, endX = wide)
    return { drawRect(shine, size = line) }
}
