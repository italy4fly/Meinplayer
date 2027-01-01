package app.meinplayer.ui

import androidx.compose.runtime.State
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.foundation.LocalIndication
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.dp
import app.meinplayer.V4
import app.meinplayer.core.Names

/** Tiefer Grund, helles Glas, Weiss für die Hauptsache. */
val Deep = Color(0xFF0F1115)
val HighlightWhite = Color(0xFFE6E8EC)
private val Gold = Color(0xFFF5B84B)
private val OnGold = Color(0xFF2A1C00)

private fun scheme(accent: Color, on: Color, tint: Color, light: Color, surfaces: List<Long>, quiet: Color) = darkColorScheme(
    primary = accent,
    onPrimary = on,
    primaryContainer = tint,
    // Der Akzent für Schrift und kleine Zeichen: heller, damit er auch auf Glas gut zu lesen ist.
    onPrimaryContainer = light,
    secondary = Color(0xFFA9BCD6),
    onSecondary = Color(0xFF0F1B30),
    secondaryContainer = Color(0xFF2A3442),
    onSecondaryContainer = HighlightWhite,
    tertiary = Color(0xFFFF6B5E),
    background = Deep,
    onBackground = HighlightWhite,
    surface = Deep,
    onSurface = HighlightWhite,
    surfaceVariant = Color(surfaces[3]),
    onSurfaceVariant = quiet,
    surfaceContainerLowest = Color(surfaces[0]),
    surfaceContainerLow = Color(surfaces[1]),
    surfaceContainer = Color(surfaces[2]),
    surfaceContainerHigh = Color(surfaces[3]),
    surfaceContainerHighest = Color(surfaces[4]),
    outline = Color(0xFF637083),
    outlineVariant = Color(0xFF303845),
    error = Color(0xFFFF8A80),
    onError = Color(0xFF3B0A06),
)
/** Gold ist allein den Kindern vorbehalten. Auch Karten und Fenster sind hier warm, gleich hell wie die blauen. */
internal val Warm = scheme(Gold, OnGold, Color(0xFF4A3510), Color(0xFFFFD58A), listOf(0xFF0E0B08, 0xFF1A1511, 0xFF241E18, 0xFF2D261F, 0xFF3A3128), Color(0xFFCFC2B2))
/** Blau für alle Seiten der Erwachsenen. */
internal val Colors = scheme(Color(0xFF4A8FE7), Color(0xFF06121F), Color(0xFF1B3A63), Color(0xFFA3CBFF), listOf(0xFF0A0C10, 0xFF13161C, 0xFF1A1F28, 0xFF222832, 0xFF2C343F), Color(0xFFB9C2CF))

/** Im Bereich der Kinder ist alles warm. */
val LocalChild = staticCompositionLocalOf { false }

@Composable
fun ForChild(child: Boolean, content: @Composable () -> Unit) = MaterialTheme(if (child) Warm else Colors, typography = MaterialTheme.typography) {
    CompositionLocalProvider(LocalChild provides child, content = content)
}

/** Akzent für Schrift und kleine Zeichen. */
val accentText @Composable get() = MaterialTheme.colorScheme.onPrimaryContainer
/** Der eine grosse Knopf: hell wie in der Vorlage, bei Kindern golden. */
val mainFill @Composable get() = if (LocalChild.current) MaterialTheme.colorScheme.primary else HighlightWhite
@Composable
fun mainButton() = ButtonDefaults.buttonColors(mainFill, onMain, Glass, MaterialTheme.colorScheme.onSurfaceVariant)
val onMain @Composable get() = if (LocalChild.current) MaterialTheme.colorScheme.onPrimary else Deep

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
 * wenn der Anbieter kein einziges Bild liefert. Der Akzent bleibt Knöpfen und Fortschritt vorbehalten.
 */
class Ambience(val top: Color, val bottom: Color)

internal val ambiences = listOf(
    0xFF3B2A6B to 0xFF1A1533, 0xFF1F4E79 to 0xFF10243A, 0xFF0F5C5C to 0xFF0A2A2E, 0xFF2E5E3A to 0xFF14291C, 0xFF6B4A16 to 0xFF2C1F0D,
    0xFF7A3420 to 0xFF30160F, 0xFF7A2745 to 0xFF311020, 0xFF5B2A6E to 0xFF26122F, 0xFF34495E to 0xFF18212B, 0xFF4A4F1E to 0xFF20230E,
).map { (a, b) -> Ambience(Color(a), Color(b)) }

/** Derselbe Name bekommt immer dieselbe Farbe – daran erkennt man Dinge wieder. */
fun ambienceOf(name: String): Ambience = ambiences[Math.floorMod(Names.searchable(name).hashCode(), ambiences.size)]

fun Modifier.ambience(a: Ambience, alpha: Float = 1f): Modifier = painted(Triple(a.top, a.bottom, alpha)) { (top, bottom, alpha) ->
    val base = Brush.linearGradient(listOf(top, bottom), Offset.Zero, Offset(size.width, size.height))
    val glow = Brush.radialGradient(listOf(Color.White.copy(alpha = 0.13f), Color.Transparent), Offset(size.width * 0.12f, 0f), size.maxDimension.coerceAtLeast(1f) * 0.8f)
    onDrawBehind { drawRect(base, alpha = alpha); drawRect(glow, alpha = alpha) }
}

/** Zwölf Prozent Weiss: die feine Kante jeder Fläche. */
val Hairline = Color.White.copy(alpha = 0.12f)

private val NearLight = Color(0xFF1D3E59)
private val FarLight = Color(0xFF17293C)
private val WarmNear = Color(0xFF52381A)
private val WarmFar = Color(0xFF33261A)

/** Der Raum hinter allem: fast schwarz, mit zwei weiten, blauen Lichtern, bei Kindern warmen. Das erste ist mit dem Grund schon verrechnet, das zweite nur dort gemalt, wo es scheint: So wird kein Bildpunkt öfter bemalt als nötig. */
@Composable
fun Modifier.ground(): Modifier = ground(LocalChild.current)
private fun Modifier.ground(warm: Boolean): Modifier = painted(warm) {
    val glow = if (it) WarmNear else NearLight; val dim = if (it) WarmFar else FarLight; val far = size.maxDimension.coerceAtLeast(1f)
    val near = Brush.radialGradient(0f to lerp(Deep, glow, 0.85f), 0.5f to lerp(Deep, glow, 0.32f), 1f to Deep, center = Offset(size.width, size.height * 0.12f), radius = far * 0.62f)
    val r = far * 0.5f; val y = size.height * 0.86f
    val low = Brush.radialGradient(0f to dim.copy(alpha = 0.9f), 0.5f to dim.copy(alpha = 0.36f), 1f to dim.copy(alpha = 0f), center = Offset(0f, y), radius = r)
    val top = (y - r).coerceAtLeast(0f); val area = Size(minOf(r, size.width), size.height - top)
    onDrawBehind { if ("grund" in without) { drawRect(Deep); return@onDrawBehind }; drawRect(near); drawRect(low, Offset(0f, top), area) }
}

/**
 * Das Licht eines Covers über dem Grund: nur im oberen Drittel, und mit dem Licht des Raums gemischt. So bleibt jede Seite in derselben Farbe, auch wenn das Plakat grün oder rot ist, und bei Kindern warm.
 * @param color gilt schon mit Deckkraft; erst beim Malen gelesen, damit beim Überblenden nichts neu aufgebaut wird
 */
fun Modifier.coverLight(color: State<Color>): Modifier = painted(color) {
    val c = it.value; val high = size.height * COVER_REACH
    val brush = Brush.verticalGradient(0f to c, 0.45f to c.copy(alpha = c.alpha * 0.48f), 1f to c.copy(alpha = 0f), startY = 0f, endY = high.coerceAtLeast(1f))
    onDrawBehind { if (c.alpha > 0f && "licht" !in without) drawRect(brush, size = Size(size.width, high)) }
}
/** So weit reicht das Licht nach unten. */
internal const val COVER_REACH = 0.38f
/** Die Farbe des Lichts im Raum. */
val roomLight @Composable get() = if (LocalChild.current) WarmNear else NearLight
/** Die Farbe eines Covers, dem Raum angeglichen. */
@Composable
fun inRoom(c: Color): Color = lerp(c, roomLight, 0.35f)

// ---- Ruhige Bühne: nur mit V4 ----

/** Drei Rundungen genügen: für Bilder, für Karten, für grosse Flächen. Mehr davon wirkt unruhig. */
val RoundSmall = 12.dp
val RoundCard = 18.dp
val RoundStage = 28.dp

/** Was früher Amber war, aber nicht die Hauptsache ist. Seit 4.0 bleibt Amber dem einen Knopf, dem Fortschritt und dem aktiven Reiter vorbehalten. */
val quietAccent @Composable get() = if (V4) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.primary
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

fun Modifier.cover(name: String, a: Ambience = coverOf(name)): Modifier = painted(Triple(name, a.top, a.bottom)) { (name, top, bottom) ->
    val h = seed(name)
    val right = h and 1 == 1
    val base = Brush.verticalGradient(listOf(top, bottom))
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
/** Wer noch keinen Namen und keine Farbe gewählt hat, trägt Glas: Gold gehört den Kindern. */
val NamelessFill = Brush.verticalGradient(listOf(Color(0xFF3C5675), Color(0xFF263A54)))
