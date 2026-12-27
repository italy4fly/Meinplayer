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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import app.meinplayer.core.Names

private val Colors = darkColorScheme(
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

private val ambiences = listOf(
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

/** Farben der Profile. */
val profileColors = listOf(0xFFF5B84B, 0xFF7FB2FF, 0xFF7ED6A5, 0xFFF29BB2, 0xFFB79CF5, 0xFFFF9A6B).map(::Color)
fun profileColor(index: Int): Color = profileColors[Math.floorMod(index, profileColors.size)]
val OnProfile = Color(0xFF101622)
