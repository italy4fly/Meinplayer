package app.meinplayer.auto

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// Dieselben Farben wie in der Haupt-App.
internal val Night = Color(0xFF0B0F17)
internal val Raised = Color(0xFF1A2231)
internal val Edge = Color(0xFF29344A)
internal val Gold = Color(0xFFF5B84B)
internal val OnGold = Color(0xFF2A1C00)
internal val Bright = Color(0xFFEDF1F8)
internal val Soft = Color(0xFFA6B1C4)
private val Faces = listOf(0xFFF5B84B, 0xFF7FB2FF, 0xFF7ED6A5, 0xFFF29BB2, 0xFFB79CF5, 0xFFFF9A6B).map(::Color)
private val Lights = listOf(
    0xFF3B2A6B to 0xFF1A1533, 0xFF1F4E79 to 0xFF10243A, 0xFF0F5C5C to 0xFF0A2A2E, 0xFF2E5E3A to 0xFF14291C, 0xFF6B4A16 to 0xFF2C1F0D,
    0xFF7A3420 to 0xFF30160F, 0xFF7A2745 to 0xFF311020, 0xFF5B2A6E to 0xFF26122F, 0xFF34495E to 0xFF18212B, 0xFF4A4F1E to 0xFF20230E,
).map { (a, b) -> Color(a) to Color(b) }
/** Derselbe Name bekommt immer dasselbe Licht. */
internal fun light(name: String) = Lights[name.hashCode().mod(Lights.size)]

/** So gross ist im Auto alles zum Antippen mindestens. */
internal val Touch = 80.dp
internal val Main = 96.dp
internal val Gap = 24.dp
private val Corner = RoundedCornerShape(20.dp)

@Composable
internal fun CarTheme(content: @Composable () -> Unit) =
    MaterialTheme(darkColorScheme(primary = Gold, onPrimary = OnGold, background = Night, surface = Night, onSurface = Bright), content = content)

/** „S2 F5“ ist kurz genug für die Anzeige, vorgelesen wären es Buchstaben. */
internal fun spoken(text: String) = Episode.replace(text) { "Staffel ${it.groupValues[1]}, Folge ${it.groupValues[2]}" }.takeIf { it != text }
private val Episode = Regex("\\bS(\\d+) F(\\d+)\\b")

@Composable
internal fun Words(text: String, modifier: Modifier = Modifier, color: Color = Bright, size: TextUnit = 24.sp, bold: Boolean = false, lines: Int = 1, center: Boolean = false) =
    Text(text, spoken(text)?.let { say -> modifier.semantics { contentDescription = say } } ?: modifier, color, fontSize = size, lineHeight = size * 1.25f, fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal, maxLines = lines, overflow = TextOverflow.Ellipsis, textAlign = if (center) TextAlign.Center else null)

@Composable
internal fun CarButton(text: String, modifier: Modifier = Modifier, main: Boolean = false, big: Boolean = false, enabled: Boolean = true, onClick: () -> Unit) = Button(
    onClick, modifier.heightIn(min = if (big) Main else Touch), enabled, Corner,
    ButtonDefaults.buttonColors(if (main) Gold else Raised, if (main) OnGold else Bright, Raised, Soft),
    contentPadding = PaddingValues(if (big) 28.dp else 8.dp, 8.dp),
) { Text(text, fontSize = if (big) 28.sp else 24.sp, lineHeight = if (big) 32.sp else 28.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis) }

/** Ein Knopf nur mit einem Zeichen; [name] liest die Sprachausgabe vor. */
@Composable
internal fun SignButton(sign: Sign, name: String, modifier: Modifier = Modifier, enabled: Boolean = true, onClick: () -> Unit) = Box(
    modifier.size(Touch).clip(Corner).background(Raised).clickable(enabled, name, Role.Button, onClick = onClick).semantics { contentDescription = name }, Alignment.Center,
) { Glyph(sign, if (enabled) Bright else Edge, 32.dp) }

internal enum class Sign { BACK, MINUS, PLUS, PLAY, SEEN }

@Composable
internal fun Glyph(sign: Sign, color: Color, size: Dp) = Canvas(Modifier.size(size)) {
    val s = this.size.width; val pen = Stroke(s * .13f, cap = StrokeCap.Round, join = StrokeJoin.Round)
    fun way(vararg p: Pair<Float, Float>) = Path().apply { p.forEachIndexed { i, (x, y) -> if (i == 0) moveTo(x * s, y * s) else lineTo(x * s, y * s) } }
    when (sign) {
        Sign.BACK -> drawPath(way(.64f to .14f, .28f to .5f, .64f to .86f), color, style = pen)
        Sign.SEEN -> drawPath(way(.14f to .54f, .4f to .78f, .86f to .24f), color, style = pen)
        Sign.PLAY -> drawPath(way(.24f to .1f, .9f to .5f, .24f to .9f).apply { close() }, color)
        else -> { drawLine(color, Offset(s * .12f, s / 2), Offset(s * .88f, s / 2), pen.width, StrokeCap.Round); if (sign == Sign.PLUS) drawLine(color, Offset(s / 2, s * .12f), Offset(s / 2, s * .88f), pen.width, StrokeCap.Round) }
    }
}

@Composable
internal fun Meter(fraction: Float, modifier: Modifier = Modifier, height: Dp = 6.dp) = Box(modifier.height(height).clip(CircleShape).background(Bright.copy(alpha = .22f))) {
    Box(Modifier.fillMaxHeight().fillMaxWidth(fraction.coerceIn(0f, 1f)).background(Gold))
}

@Composable
internal fun Turning(modifier: Modifier = Modifier, size: Dp = 64.dp) = CircularProgressIndicator(modifier.size(size).semantics { contentDescription = "Lädt" }, Gold, 6.dp, Edge)

/** Das Bild der Haupt-App; bis es da ist oder wenn es keines gibt, [instead]. */
@Composable
internal fun Picture(lists: Lists, key: String, exists: Boolean, modifier: Modifier = Modifier, scale: ContentScale = ContentScale.Crop, instead: @Composable BoxScope.() -> Unit) = BoxWithConstraints(modifier, Alignment.Center) {
    val px = with(LocalDensity.current) { maxWidth.roundToPx() }
    var image by remember(key, px) { mutableStateOf(lists.picture(key, px)) }
    if (exists) LaunchedEffect(key, px) { if (image == null) image = lists.loadPicture(key, px) }
    image?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = scale) } ?: instead()
}

/** Ein Plakat; ohne Bild steht der Titel darauf. */
@Composable
internal fun Cover(lists: Lists, key: String, title: String, exists: Boolean, modifier: Modifier = Modifier, fraction: Float? = null) {
    val (top, bottom) = light(title)
    Box(modifier.clip(RoundedCornerShape(16.dp)).background(Brush.verticalGradient(listOf(top, bottom)))) {
        Picture(lists, key, exists, Modifier.fillMaxSize()) { Words(title, Modifier.padding(10.dp), bold = true, lines = 5, center = true) }
        if (fraction != null) Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(Brush.verticalGradient(listOf(Color.Transparent, Night.copy(alpha = .8f)))).padding(12.dp, 14.dp)) { Meter(fraction, Modifier.fillMaxWidth()) }
    }
}

@Composable
internal fun Face(name: String, color: Int, size: Dp = 48.dp) = Box(Modifier.size(size).clip(CircleShape).background(Faces[color.mod(Faces.size)]), Alignment.Center) {
    Text(name.trim().take(1).uppercase(), color = Night, fontSize = (size.value / 2).sp, fontWeight = FontWeight.Bold)
}

/** Kopfzeile jeder Unterseite. */
@Composable
internal fun Header(title: String, onBack: () -> Unit, modifier: Modifier = Modifier, end: @Composable () -> Unit = { }) = Row(modifier.fillMaxWidth(), Arrangement.spacedBy(Gap), Alignment.CenterVertically) {
    SignButton(Sign.BACK, "Zurück", onClick = onBack)
    Words(title, Modifier.weight(1f), size = 32.sp, bold = true, lines = 2)
    end()
}

internal fun Modifier.tile(chosen: Boolean = false) = clip(Corner).background(if (chosen) Edge else Raised).then(if (chosen) Modifier.border(2.dp, Gold, Corner) else Modifier)

/** Was auf einer Seite steht, solange sie leer ist: unterwegs, nicht geklappt oder ein Satz. */
@Composable
internal fun Empty(slot: Slot<*>, text: String?, modifier: Modifier = Modifier, onAgain: () -> Unit) = Box(modifier.fillMaxSize(), Alignment.Center) {
    when {
        slot.failed && slot.value == null -> Row(Modifier.padding(Gap), Arrangement.spacedBy(Gap), Alignment.CenterVertically) {
            Words(Tie.RESTARTING.text, Modifier.weight(1f, false), Soft, lines = 4); CarButton(Tie.RESTARTING.again!!, Modifier.widthIn(min = 160.dp), onClick = onAgain)
        }
        slot.value == null -> Turning()
        else -> Words(text ?: "Hier ist gerade nichts.", Modifier.padding(Gap).widthIn(max = 640.dp), Soft, 28.sp, lines = 6, center = true)
    }
}
