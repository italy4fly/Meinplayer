package app.meinplayer.ui

import coil3.request.CachePolicy
import android.content.Context
import android.os.Build
import android.util.LruCache
import android.view.WindowManager
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogWindowProvider
import coil3.imageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

// ---- Farben aus dem Cover ----

/** Zieht die Stimmung aus einem Bild. Gemerkt je Adresse, denn dieselben Cover begegnen einem auf vielen Seiten. */
object Moods {
    private val known = LruCache<String, Ambience>(200)
    fun known(url: String): Ambience? = known[url]

    suspend fun of(context: Context, url: String): Ambience? {
        known[url]?.let { return it }
        // Winzig genügt: Es geht um die Farben, nicht um das Motiv. Coil darf sich das nicht merken, sonst verdrängte es das große Bild unter derselben Adresse.
        val result = context.imageLoader.execute(ImageRequest.Builder(context).data(url).size(48, 48).allowHardware(false).memoryCachePolicy(CachePolicy.DISABLED).build()) as? SuccessResult ?: return null
        return withContext(Dispatchers.Default) {
            runCatching { result.image.toBitmap().let { b -> IntArray(b.width * b.height).also { b.getPixels(it, 0, b.width, 0, 0, b.width, b.height) } } }.getOrNull()?.let(::moodOf)
        }?.also { known.put(url, it) }
    }
}

private const val HUES = 12

/**
 * Die kräftigste Farbe des Bildes gibt das Licht, die zweitkräftigste den Schatten. Beide so weit abgedunkelt, dass weiße Schrift
 * darauf immer gut lesbar bleibt. Ein farbloses Logo sagt nichts aus (null), ein Schwarz-Weiß-Film bekommt ruhiges Graublau.
 */
internal fun moodOf(pixels: IntArray): Ambience? {
    val weight = FloatArray(HUES); val x = FloatArray(HUES); val y = FloatArray(HUES); val sat = FloatArray(HUES)
    val hsv = FloatArray(3)
    var solid = 0
    for (p in pixels) {
        if (p ushr 24 < 128) continue
        solid++
        android.graphics.Color.colorToHSV(p, hsv)
        val (h, s, v) = hsv
        // Fast Schwarz und fast Grau haben zwar einen Farbton, aber keine Farbe.
        if (v < 0.15f || s < 0.15f) continue
        val w = s * v
        val i = (h / 360f * HUES).toInt().coerceIn(0, HUES - 1)
        val a = Math.toRadians(h.toDouble())
        weight[i] += w; x[i] += (Math.cos(a) * w).toFloat(); y[i] += (Math.sin(a) * w).toFloat(); sat[i] += s * w
    }
    if (solid == 0) return null
    if (weight.sum() / solid < 0.02f) return if (solid >= pixels.size * 9 / 10) Ambience(Color(0xFF3A4350), Color(0xFF161A21)) else null
    fun shade(i: Int, target: Float): Color {
        val hue = ((Math.toDegrees(Math.atan2(y[i].toDouble(), x[i].toDouble())) + 360) % 360).toFloat()
        val s = (sat[i] / weight[i]).coerceIn(0.28f, 0.68f)
        // Gelb wirkt bei gleichem Wert viel heller als Blau: Auf die gesehene Helligkeit kommt es an.
        var v = 0.55f
        while (v > 0.05f && Color.hsv(hue, s, v).luminance() > target) v -= 0.01f
        return Color.hsv(hue, s, v)
    }
    val first = weight.indices.maxBy { weight[it] }
    // Nachbartöne sind dieselbe Farbe; erst mit Abstand entsteht ein zweites Licht.
    val second = weight.indices.filter { val d = Math.floorMod(it - first, HUES); d in 2..HUES - 2 }.maxBy { weight[it] }.takeIf { weight[it] > weight[first] * 0.25f } ?: first
    return Ambience(shade(first, 0.075f), shade(second, 0.014f))
}

/** Die Stimmung des Covers. Bis es geladen ist, und ohne Bild, die feste Farbe des Namens. */
@Composable
fun rememberMood(name: String, art: String?): Ambience {
    val own = remember(name) { ambienceOf(name) }
    var cover by remember(art) { mutableStateOf(art?.let(Moods::known)) }
    val context = LocalContext.current
    LaunchedEffect(art) { if (art != null && cover == null) cover = Moods.of(context, art) }
    return cover ?: own
}

/** Farben springen nicht, sie gehen ineinander über. */
@Composable
fun Ambience.softly(): Ambience {
    val a by animateColorAsState(top, tween(600), label = "Licht")
    val b by animateColorAsState(bottom, tween(600), label = "Schatten")
    return if (a == top && b == bottom) this else Ambience(a, b)
}

// ---- Milchglas ----

/** Durchscheinende Flächen auf farbigem Grund: so nehmen Karten und Tasten das Licht der Seite an. */
val Glass = Color.White.copy(alpha = 0.07f)
val GlassStrong = Color.White.copy(alpha = 0.16f)

/** So viel verdeckt die Leiste unten. Listen laufen darunter durch und enden erst darüber. */
val LocalBelow = staticCompositionLocalOf { 0.dp }

private val canBlur = Build.VERSION.SDK_INT >= 31

class Backdrop internal constructor(internal val layer: GraphicsLayer, internal val blurred: GraphicsLayer) {
    internal var at by mutableStateOf(Offset.Zero)
}

@Composable
fun rememberBackdrop(): Backdrop { val a = rememberGraphicsLayer(); val b = rememberGraphicsLayer(); return remember(a, b) { Backdrop(a, b) } }

/** Was hierin gezeichnet wird, schimmert durch das Glas. */
fun Modifier.behindGlass(b: Backdrop): Modifier = if (!canBlur) this else onGloballyPositioned { b.at = it.positionInRoot() }.drawWithContent {
    b.layer.record { this@drawWithContent.drawContent() }
    drawLayer(b.layer)
}

/** Vor Android 12 gibt es keinen Weichzeichner, dort ist das Glas fast deckend: Text hinter Text könnte niemand lesen. */
@Composable
fun Modifier.glass(b: Backdrop, light: Color): Modifier {
    val base = light.compositeOver(MaterialTheme.colorScheme.background)
    val tint = light.compositeOver(MaterialTheme.colorScheme.surfaceContainerLow)
    val radius = with(LocalDensity.current) { 28.dp.toPx() }
    var here by remember { mutableStateOf(Offset.Zero) }
    if (!canBlur) return drawWithCache { onDrawBehind { drawRect(tint.copy(alpha = 0.97f)) } }
    return onGloballyPositioned { here = it.positionInRoot() }.drawWithCache {
        b.blurred.renderEffect = BlurEffect(radius, radius, TileMode.Clamp)
        onDrawBehind {
            b.blurred.record { drawRect(base); translate(b.at.x - here.x, b.at.y - here.y) { drawLayer(b.layer) } }
            clipRect { drawLayer(b.blurred) }
            drawRect(tint.copy(alpha = 0.74f))
        }
    }
}

/** Von unten kommende Fenster aus demselben Glas: Die Seite dahinter bleibt als Farbe spürbar, lenkt aber nicht ab. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GlassSheet(onClose: () -> Unit, sheetState: SheetState = rememberModalBottomSheetState(), content: @Composable ColumnScope.() -> Unit) {
    val context = LocalContext.current
    // Im Energiesparmodus und auf schwachen Geräten schaltet Android den Weichzeichner ab.
    val blur = remember { canBlur && context.getSystemService(WindowManager::class.java).isCrossWindowBlurEnabled }
    ModalBottomSheet(
        onClose, sheetState = sheetState, contentColor = MaterialTheme.colorScheme.onSurface,
        containerColor = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = if (blur) 0.8f else 0.97f),
    ) {
        val view = LocalView.current
        val radius = with(LocalDensity.current) { 20.dp.roundToPx() }
        if (blur) SideEffect {
            val window = generateSequence(view.parent) { it.parent }.filterIsInstance<DialogWindowProvider>().firstOrNull()?.window
            if (Build.VERSION.SDK_INT >= 31 && window != null && window.attributes.blurBehindRadius != radius) {
                window.addFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
                window.attributes = window.attributes.apply { blurBehindRadius = radius }
            }
        }
        content()
    }
}
