package app.meinplayer.ui

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.foundation.LocalIndication
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.dp
import app.meinplayer.ON_FOLD
import app.meinplayer.core.Names

internal val Colors = darkColorScheme(
    primary = Color(0xFFF5B84B),
    onPrimary = Color(0xFF2A1C00),
    primaryContainer = Color(0xFF4A3510),
    onPrimaryContainer = Color(0xFFFFE0A8),
    secondary = Color(0xFF9DB2D6),
    onSecondary = Color(0xFF0F1B30),
    secondaryContainer = Color(0xFF26344D),
    onSecondaryContainer = Color(0xFFDCE6FA),
    tertiary = Color(0xFFFF6B5E),
    background = Color(0xFF0B0F17),
    onBackground = Color(0xFFEDF1F8),
    surface = Color(0xFF0B0F17),
    onSurface = Color(0xFFEDF1F8),
    surfaceVariant = Color(0xFF1A2231),
    onSurfaceVariant = Color(0xFFA6B1C4),
    surfaceContainerLowest = Color(0xFF070A10),
    surfaceContainerLow = Color(0xFF111723),
    surfaceContainer = Color(0xFF141B28),
    surfaceContainerHigh = Color(0xFF1A2231),
    surfaceContainerHighest = Color(0xFF222C3E),
    outline = Color(0xFF55617A),
    outlineVariant = Color(0xFF29344A),
    error = Color(0xFFFF8A80),
    onError = Color(0xFF3B0A06),
)

private val Type = Typography().run {
    copy(
        headlineMedium = headlineMedium.copy(fontSize = 28.sp, lineHeight = 34.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.5).sp),
        headlineSmall = headlineSmall.copy(fontWeight = FontWeight.Bold, letterSpacing = (-0.3).sp),
        titleLarge = titleLarge.copy(fontSize = 20.sp, lineHeight = 26.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.2).sp),
        titleMedium = titleMedium.copy(fontWeight = FontWeight.SemiBold),
        // Gleich breite Ziffern, damit Uhrzeiten und Positionen nicht zappeln.
        labelMedium = labelMedium.copy(fontFeatureSettings = "tnum"),
        labelLarge = labelLarge.copy(fontFeatureSettings = "tnum"),
    )
}

/** Immer dunkel: Zum Fernsehen am Abend das Angenehmste, und Poster kommen besser zur Geltung. */
@Composable
fun MeinPlayerTheme(content: @Composable () -> Unit) = MaterialTheme(colorScheme = Colors, typography = Type) {
    CompositionLocalProvider(LocalIndication provides TouchIndication(), content = content)
}

val LiveRed = Color(0xFFFF6B5E)

/**
 * Jeder Titel und jeder Sender wirft sein eigenes Licht in den Raum. So sieht die App auch dann nach etwas aus,
 * wenn der Anbieter kein einziges Bild liefert. Amber bleibt allein den Knöpfen vorbehalten.
 */
class Ambience(val top: Color, val bottom: Color)

internal val ambiences = listOf(
    0xFF3B2A6B to 0xFF1A1533, 0xFF1F4E79 to 0xFF10243A, 0xFF0F5C5C to 0xFF0A2A2E, 0xFF2E5E3A to 0xFF14291C, 0xFF6B4A16 to 0xFF2C1F0D,
    0xFF7A3420 to 0xFF30160F, 0xFF7A2745 to 0xFF311020, 0xFF5B2A6E to 0xFF26122F, 0xFF34495E to 0xFF18212B, 0xFF4A4F1E to 0xFF20230E,
).map { (a, b) -> Ambience(Color(a), Color(b)) }

/** Derselbe Name bekommt immer dieselbe Farbe – daran erkennt man Dinge wieder. */
fun ambienceOf(name: String): Ambience = ambiences[Math.floorMod(Names.searchable(name).hashCode(), ambiences.size)]

fun Modifier.ambience(a: Ambience, alpha: Float = 1f): Modifier = drawWithCache {
    val base = Brush.linearGradient(listOf(a.top, a.bottom), Offset.Zero, Offset(size.width, size.height))
    val glow = Brush.radialGradient(listOf(Color.White.copy(alpha = 0.13f), Color.Transparent), Offset(size.width * 0.12f, 0f), size.maxDimension.coerceAtLeast(1f) * 0.8f)
    onDrawBehind { drawRect(base, alpha = alpha); drawRect(glow, alpha = alpha) }
}

val Hairline = Color.White.copy(alpha = 0.08f)

// ---- Ruhige Bühne: nur auf dem Fold ----

/** Drei Rundungen genügen: für Bilder, für Karten, für grosse Flächen. Mehr davon wirkt unruhig. */
val RoundSmall = 12.dp
val RoundCard = 18.dp
val RoundStage = 28.dp

/** Was früher Amber war, aber nicht die Hauptsache ist. Auf dem Fold bleibt Amber dem einen Knopf, dem Fortschritt und dem aktiven Reiter vorbehalten. */
val quietAccent @Composable get() = if (ON_FOLD) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.primary
/** Dasselbe auf farbigem Grund. Dort wäre Graublau zu schwach. */
internal val OnStage = Color.White.copy(alpha = 0.82f)

/** Der Grund eines Plakats ohne Bild. Nachbarn haben oft dieselbe Grundfarbe; Nuance, Licht und Bogen hängen am ganzen Namen und machen jeden eigen. */
fun coverOf(name: String): Ambience {
    val h = seed(name)
    val a = ambienceOf(name)
    val b = ambiences[(h ushr 8) % ambiences.size]
    val t = (h ushr 16) % 5 * 0.09f
    return Ambience(lerp(a.top, b.top, t), lerp(a.bottom, b.bottom, t))
}

private fun seed(name: String) = (name.hashCode() * -0x61c88647) ushr 1

fun Modifier.cover(name: String, a: Ambience = coverOf(name)): Modifier = drawWithCache {
    val h = seed(name)
    val right = h and 1 == 1
    val base = Brush.verticalGradient(listOf(a.top, a.bottom))
    val from = Offset(size.width * if (right) 0.9f else 0.1f, size.height * (0.05f + (h ushr 2) % 4 * 0.08f))
    val glow = Brush.radialGradient(listOf(Color.White.copy(alpha = 0.10f), Color.Transparent), from, size.maxDimension.coerceAtLeast(1f) * 0.7f)
    val round = size.width * (0.55f + (h ushr 5) % 4 * 0.09f)
    val at = Offset(if (right) size.width * 1.02f else size.width * -0.02f, size.height * (0.12f + (h ushr 9) % 4 * 0.07f))
    onDrawBehind {
        drawRect(base); drawRect(glow)
        clipRect { drawCircle(Color.White.copy(alpha = 0.05f), round, at); drawCircle(Color.White.copy(alpha = 0.05f), round * 0.62f, at) }
    }
}

/** Farben der Profile. */
val profileColors = listOf(0xFFF5B84B, 0xFF7FB2FF, 0xFF7ED6A5, 0xFFF29BB2, 0xFFB79CF5, 0xFFFF9A6B).map(::Color)
fun profileColor(index: Int): Color = profileColors[Math.floorMod(index, profileColors.size)]
val OnProfile = Color(0xFF101622)
