package app.meinplayer.ui

import coil3.compose.LocalPlatformContext
import coil3.SingletonImageLoader
import coil3.PlatformContext
import app.meinplayer.readable
import app.meinplayer.pixels
import coil3.request.CachePolicy
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.dp
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

// ---- Farben aus dem Cover ----

/** Zieht die Stimmung aus einem Bild. Gemerkt je Adresse, denn dieselben Cover begegnen einem auf vielen Seiten. */
object Moods {
    private val known = object : LinkedHashMap<String, Ambience>(64, 0.75f, true) { override fun removeEldestEntry(eldest: Map.Entry<String, Ambience>?) = size > 200 }
    fun known(url: String): Ambience? = synchronized(known) { known[url] }

    suspend fun of(context: PlatformContext, url: String): Ambience? {
        known(url)?.let { return it }
        // Winzig genügt: Es geht um die Farben, nicht um das Motiv. Coil darf sich das nicht merken, sonst verdrängte es das große Bild unter derselben Adresse.
        val result = SingletonImageLoader.get(context).execute(ImageRequest.Builder(context).data(url).size(48, 48).readable().memoryCachePolicy(CachePolicy.DISABLED).build()) as? SuccessResult ?: return null
        return withContext(Dispatchers.Default) {
            runCatching { result.image.pixels() }.getOrNull()?.let(::moodOf)
        }?.also { synchronized(known) { known[url] = it } }
    }
}

private const val HUES = 12

/**
 * Die kräftigste Farbe des Bildes gibt das Licht, die zweitkräftigste den Schatten. Beide so weit abgedunkelt, dass weiße Schrift
 * darauf immer gut lesbar bleibt. Ein farbloses Logo sagt nichts aus (null), ein Schwarz-Weiß-Film bekommt ruhiges Graublau.
 */
internal fun moodOf(pixels: IntArray): Ambience? {
    val weight = FloatArray(HUES); val x = FloatArray(HUES); val y = FloatArray(HUES); val sat = FloatArray(HUES)
    var solid = 0
    for (p in pixels) {
        if (p ushr 24 < 128) continue
        solid++
        val r = p shr 16 and 255; val g = p shr 8 and 255; val b = p and 255
        val max = maxOf(r, g, b); val range = max - minOf(r, g, b)
        val v = max / 255f
        val s = if (max == 0) 0f else range.toFloat() / max
        // Fast Schwarz und fast Grau haben zwar einen Farbton, aber keine Farbe.
        if (v < 0.15f || s < 0.15f) continue
        val w = s * v
        val h = 60f * when (max) { r -> ((g - b).toFloat() / range).mod(6f); g -> (b - r).toFloat() / range + 2; else -> (r - g).toFloat() / range + 4 }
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
    val context = LocalPlatformContext.current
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
val Glass = Color(0xFFB4C8E0).copy(alpha = 0.13f)
val GlassStrong = Color(0xFFD3E0F0).copy(alpha = 0.22f)

/** So viel verdeckt die Leiste unten. Listen laufen darunter durch und enden erst darüber. */
val LocalBelow = staticCompositionLocalOf { 0.dp }
