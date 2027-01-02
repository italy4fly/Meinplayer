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
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.LinearGradientShader
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.node.DelegatingNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.layer.CompositingStrategy
import androidx.compose.ui.graphics.layer.drawLayer
import app.meinplayer.ADDS_LIGHT
import app.meinplayer.KEEPS_LAYERS
import app.meinplayer.onGpu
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

/**
 * Für ruhige Flächen so gross wie der Bildschirm: Die Grafik malt sie einmal in eine eigene Ebene und kopiert danach nur noch. Beim Blättern entsteht sonst jeder Verlauf in jedem Bild für jeden Bildpunkt neu.
 * Kostet einmal den Speicher der Fläche, darum nur für den Grund.
 */
internal fun CacheDrawScope.kept(paint: DrawScope.() -> Unit): DrawScope.() -> Unit {
    if (!KEEPS_LAYERS || size.width < 1f || size.height < 1f) return paint
    val layer = obtainGraphicsLayer().apply { compositingStrategy = CompositingStrategy.Offscreen; record { paint() } }
    return { if (drawContext.canvas.onGpu()) drawLayer(layer) else paint() }
}

// ---- Licht auf den Kanten, in drei Stufen ----
// Fein (Hairline): Plakate, Zeilen, Tasten, Filter.  Mittel (Rim): Knöpfe.  Hell (brightRim, dazu ein Lichtstreif oben): grosse Flächen, Leisten, Suchfeld.

/**
 * Licht von links oben, ein schwächerer Widerschein rechts unten: ein Verlauf mit vier Farben, als Summe aus zweien mit dreien, siehe [Fade].
 * Der erste läuft nach der dritten Farbe gerade weiter, der zweite legt von dort an dazu, was noch fehlt.
 */
private fun light(a: Float, b: Float, c: Float, d: Float): Brush {
    fun of(vararg stops: Pair<Float, Float>) = Brush.linearGradient(*stops.map { (at, alpha) -> at to Color.White.copy(alpha = alpha) }.toTypedArray())
    if (!ADDS_LIGHT) return of(0f to a, 0.35f to b, 0.7f to c, 1f to d)
    val on = c + (c - b) * 0.3f / 0.35f
    return Brush.composite(of(0f to a, 0.35f to b, 1f to on), of(0f to 0f, 0.7f to 0f, 1f to d - on), BlendMode.Plus)
}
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

internal fun CacheDrawScope.streakOf(): DrawScope.() -> Unit {
    val high = 1.dp.toPx(); val light = Fade(STREAK.map { (at, a) -> at to Color.White.copy(alpha = a) }, 0f, size.width, across = true, smooth = true)
    return { light.draw(this, high) }
}

// ---- Verläufe mit mehr als drei Farben ----

/** Ein Stück eines Verlaufs, von [from] bis [to] gemalt. Sein eigener Verlauf reicht von [start] bis [end], [stops] zählt darin von 0 bis 1. */
internal class Piece(val from: Float, val to: Float, val start: Float, val end: Float, val stops: List<Pair<Float, Color>>)

/** Zerlegt einen Verlauf in Stücke mit höchstens drei Farben. Sie treffen sich bei jeder zweiten Farbe, an einer ganzen Pixelgrenze. */
internal fun pieces(stops: List<Pair<Float, Color>>, start: Float, end: Float): List<Piece> {
    fun at(i: Int) = start + stops[i].first * (end - start)
    fun edge(i: Int) = if (i == 0 || i == stops.lastIndex) at(i) else at(i).roundToInt().toFloat()
    return (0 until stops.lastIndex step 2).map { i ->
        val part = stops.subList(i, minOf(i + 3, stops.size)); val a = part.first().first; val b = part.last().first
        Piece(edge(i), edge(i + part.lastIndex), at(i), at(i + part.lastIndex), part.map { (at, color) -> (if (b > a) (at - a) / (b - a) else 0f) to color })
    }.filter { it.to > it.from }
}

/**
 * Ein Verlauf mit beliebig vielen Farben, von [start] bis [end], von oben nach unten oder quer ([across]). Gemalt wird nur zwischen der ersten und der letzten Farbe.
 *
 * Ein Brush mit mehr als drei Farben ist für Android erlaubt, doch ab vier sucht Skia die Stufe mit einem Index, und das tut es auch bei dreien, wenn sie nicht bei 0 beginnen und bei 1 enden.
 * Daran kann der Emulator abstürzen: mit fünf Farben auf ihm bewiesen, mit vier nur beim Nachspielen seiner Shader. Vermutlich liest sein Grafikteil den Index auch für Bildpunkte neben der Fläche, wo er nie gesetzt wurde; auf echten Geräten ist nichts davon bekannt.
 * Ohne Kantenglättung gehört jeder Bildpunkt zu genau einem Stück. So bleibt die Naht auch dann unsichtbar, wenn die Seite gerade wächst oder gleitet. Nur der Lichtstreif braucht sie ([smooth]), denn ein dp ist selten eine ganze Zahl von Pixeln.
 */
internal class Fade(stops: List<Pair<Float, Color>>, start: Float, end: Float, private val across: Boolean = false, smooth: Boolean = false) {
    constructor(vararg stops: Pair<Float, Color>, start: Float = 0f, end: Float, across: Boolean = false) : this(stops.toList(), start, end, across)

    private fun at(v: Float) = if (across) Offset(v, 0f) else Offset(0f, v)
    private val parts = pieces(stops, start, end).map { p ->
        p to Paint().apply { isAntiAlias = smooth; shader = LinearGradientShader(at(p.start), at(p.end), p.stops.map { it.second }, p.stops.map { it.first }) }
    }
    /** @param side wie weit es quer zum Verlauf reicht */
    fun draw(scope: DrawScope, side: Float = if (across) scope.size.height else scope.size.width, blendMode: BlendMode = BlendMode.SrcOver) = scope.drawIntoCanvas { canvas ->
        for ((p, paint) in parts) { paint.blendMode = blendMode; if (across) canvas.drawRect(p.from, 0f, p.to, side, paint) else canvas.drawRect(0f, p.from, side, p.to, paint) }
    }
}
