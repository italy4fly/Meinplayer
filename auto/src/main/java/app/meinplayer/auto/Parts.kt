package app.meinplayer.auto

import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.ui.graphics.BlendMode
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

// Dieselben Farben wie in der Haupt-App, siehe Theme.kt dort. Hier deckend gerechnet: Das spart der Anzeige Arbeit, und jede Schrift bleibt gut lesbar.
internal val Night = Color(0xFF0F1115)
internal val Raised = Color(0xFF252C36)
internal val Edge = Color(0xFF3A4453)
internal val White = Color(0xFFE6E8EC)
internal val Bright = Color(0xFFEDF1F8)
internal val Soft = Color(0xFFB9C2CF)
private val Gold = Color(0xFFF5B84B)
private val Blue = Color(0xFF4A8FE7)
/** Für Flächen und Balken. Bei Kindern bleibt es warm. */
internal val accent @Composable get() = MaterialTheme.colorScheme.primary
/** Dasselbe für Schrift und Zeichen: heller, damit es auch auf Glas gut zu lesen ist. */
internal val accentText @Composable get() = MaterialTheme.colorScheme.onPrimaryContainer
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
private val Corner = RoundedCornerShape(24.dp)

/** Glas, nur gemalt: oben etwas heller als unten. Der [brush] ist je Stelle ein eigener, so baut ihn Android nur bei neuer Grösse neu. */
internal class Glass(val top: Color, val bottom: Color) { fun brush() = Brush.verticalGradient(listOf(top, bottom)) }
/** Die Flächen einer Familie. [row] liegt ruhiger als [button], [chosen] ist heller. */
internal class Glasses(val button: Glass, val row: Glass, val chosen: Glass, val card: Color)
internal val Cool = Glasses(Glass(Color(0xFF38424F), Color(0xFF272E38)), Glass(Color(0xFF2C343F), Color(0xFF1E242C)), Glass(Color(0xFF435062), Color(0xFF374252)), Raised)
/** Ist ein Kinderprofil aktiv, ist auch das Glas warm und nicht nur der Grund. */
internal val Warm = Glasses(Glass(Color(0xFF4E4030), Color(0xFF36291C)), Glass(Color(0xFF3B3024), Color(0xFF281F16)), Glass(Color(0xFF5F4B30), Color(0xFF4F3D26)), Color(0xFF36291C))
/** Die Kachel eines Kindes leuchtet kräftiger, auch bei den Grossen. */
internal val ChildTile = Glass(Color(0xFF7A5524), Color(0xFF543A1A))
internal val glasses @Composable get() = if (accent == Gold) Warm else Cool
/** Für Plakate und Zeilen genügt eine feine Linie. */
internal val Fine = Color.White.copy(alpha = .13f)
/** Licht auf der Kante: .40, .14 bei .35, .10 bei .7, am Ende .22. Als Summe zweier Verläufe mit je drei Farben, denn an vieren kann der Emulator abstürzen, siehe Fade in gemeinsam/.../Paint.kt. */
internal val Rim get() = Brush.composite(
    Brush.linearGradient(0f to Color.White.copy(alpha = .40f), .35f to Color.White.copy(alpha = .14f), 1f to Color.White.copy(alpha = .066f)),
    Brush.linearGradient(0f to Color.White.copy(alpha = 0f), .7f to Color.White.copy(alpha = 0f), 1f to Color.White.copy(alpha = .154f)), BlendMode.Plus,
)

/** Der Grund jeder Seite: fast schwarz, mit zwei weiten, blauen Lichtern, bei Kindern warmen. */
@Composable
internal fun Modifier.ground() = ground(accent == Gold)
private fun Modifier.ground(warm: Boolean) = drawWithCache {
    val far = maxOf(size.width, size.height, 1f)
    fun glow(c: Color, at: Offset, r: Float) = Brush.radialGradient(0f to c.copy(alpha = .85f), .5f to c.copy(alpha = .32f), 1f to c.copy(alpha = 0f), center = at, radius = far * r)
    val near = glow(Color(if (warm) 0xFF52381A else 0xFF1D3E59), Offset(size.width, size.height * .12f), .62f); val low = glow(Color(if (warm) 0xFF33261A else 0xFF17293C), Offset(0f, size.height * .86f), .5f)
    onDrawBehind { drawRect(Night); drawRect(near); drawRect(low) }
}

@Composable
internal fun CarTheme(child: Boolean = false, content: @Composable () -> Unit) {
    MaterialTheme(darkColorScheme(primary = if (child) Gold else Blue, onPrimary = if (child) Color(0xFF2A1C00) else Color(0xFF06121F), onPrimaryContainer = if (child) Color(0xFFFFD58A) else Color(0xFFA3CBFF), background = Night, surface = Night, onSurface = Bright), content = content)
}

/** „S2 F5“ ist kurz genug für die Anzeige, vorgelesen wären es Buchstaben. */
internal fun spoken(text: String) = Episode.replace(text) { "Staffel ${it.groupValues[1]}, Folge ${it.groupValues[2]}" }.takeIf { it != text }
private val Episode = Regex("\\bS(\\d+) F(\\d+)\\b")

@Composable
internal fun Words(text: String, modifier: Modifier = Modifier, color: Color = Bright, size: TextUnit = 24.sp, bold: Boolean = false, lines: Int = 1, center: Boolean = false) =
    Text(text, spoken(text)?.let { say -> modifier.semantics { contentDescription = say } } ?: modifier, color, fontSize = size, lineHeight = size * 1.25f, fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal, maxLines = lines, overflow = TextOverflow.Ellipsis, textAlign = if (center) TextAlign.Center else null)

/** @param main die Hauptsache der Seite, im Akzent  @param light die eine Hauptsache bei einem Film: weiss, bei Kindern golden */
@Composable
internal fun CarButton(text: String, modifier: Modifier = Modifier, main: Boolean = false, big: Boolean = false, enabled: Boolean = true, light: Boolean = false, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme; val fill = if (light && scheme.primary != Gold) White else scheme.primary; val bold = (main || light) && enabled
    Button(
        onClick, modifier.heightIn(min = if (big) Main else Touch).then(if (bold) Modifier else Modifier.background(if (enabled) glasses.button.brush() else Off, CircleShape)), enabled, CircleShape,
        ButtonDefaults.buttonColors(if (bold) fill else Color.Transparent, if (bold) (if (fill == White) Night else scheme.onPrimary) else Bright, Color.Transparent, Soft.copy(alpha = .85f)),
        border = if (enabled) BorderStroke(1.dp, Rim) else null, contentPadding = PaddingValues(if (big) 28.dp else 14.dp, 8.dp),
    ) { Text(text, fontSize = if (big) 28.sp else 24.sp, lineHeight = if (big) 32.sp else 28.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis) }
}

/** Ein Knopf nur mit einem Zeichen; [name] liest die Sprachausgabe vor. */
@Composable
internal fun SignButton(sign: Sign, name: String, modifier: Modifier = Modifier, enabled: Boolean = true, onClick: () -> Unit) = Box(
    modifier.size(Touch).clip(CircleShape).then(if (enabled) Modifier.background(glasses.button.brush()).border(1.dp, Rim, CircleShape) else Modifier.background(Off)).clickable(enabled, name, Role.Button, onClick = onClick).semantics { contentDescription = name }, Alignment.Center,
) { Glyph(sign, if (enabled) Bright else Color(0xFF5A6678), 32.dp) }

/** Ausgeschaltet: kaum mehr als der Grund, ohne Kante. */
private val Off = SolidColor(Color(0x12FFFFFF))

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

/** @param knob mit hellem Griff, wo man antippen und schieben kann */
@Composable
internal fun Meter(fraction: Float, modifier: Modifier = Modifier, height: Dp = 6.dp, knob: Boolean = false) {
    val color = accent; val tip = lerp(color, Color.White, .5f)
    Canvas(modifier.height(height)) {
        val done = size.width * fraction.coerceIn(0f, 1f); val round = CornerRadius(size.height / 2)
        drawRoundRect(Color(0xFF59636F), cornerRadius = round)
        if (done > 0f) drawRoundRect(Brush.horizontalGradient(0f to color, .55f to color, 1f to tip, endX = done), Offset.Zero, Size(maxOf(done, size.height), size.height), round)
        if (knob) { val at = Offset(done.coerceIn(size.height, maxOf(size.height, size.width - size.height)), size.height / 2); drawCircle(color, size.height * 1.35f, at, .30f); drawCircle(White, size.height, at) }
    }
}

@Composable
internal fun Turning(modifier: Modifier = Modifier, size: Dp = 64.dp) = CircularProgressIndicator(modifier.size(size).semantics { contentDescription = "Lädt" }, accent, 6.dp, Edge)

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
    Box(modifier.clip(RoundedCornerShape(18.dp)).background(Brush.verticalGradient(listOf(top, bottom))).border(1.dp, Fine, RoundedCornerShape(18.dp))) {
        Picture(lists, key, exists, Modifier.fillMaxSize()) { Words(title, Modifier.padding(10.dp), bold = true, lines = 5, center = true) }
        if (fraction != null) Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(Brush.verticalGradient(0f to Color.Transparent, .5f to Night.copy(alpha = .82f), 1f to Night.copy(alpha = .9f))).padding(start = 12.dp, top = 28.dp, end = 12.dp, bottom = 14.dp)) { Meter(fraction, Modifier.fillMaxWidth()) }
    }
}

@Composable
internal fun Face(name: String, color: Int, size: Dp = 48.dp, child: Boolean = false) = Box(Modifier.size(size).clip(CircleShape).then(if (!child && color == 0 && name == "Ich") Modifier.background(Brush.verticalGradient(listOf(Color(0xFF3C5675), Color(0xFF263A54)))).border(1.dp, Rim, CircleShape) else Modifier.background(Faces[color.mod(Faces.size)])), Alignment.Center) {
    Text(name.trim().take(1).uppercase(), color = if (!child && color == 0 && name == "Ich") White else Night, fontSize = (size.value / 2).sp, fontWeight = FontWeight.Bold)
}

/** Kopfzeile jeder Unterseite. */
@Composable
internal fun Header(title: String, onBack: () -> Unit, modifier: Modifier = Modifier, end: @Composable () -> Unit = { }) = Row(modifier.fillMaxWidth(), Arrangement.spacedBy(Gap), Alignment.CenterVertically) {
    SignButton(Sign.BACK, "Zurück", onClick = onBack)
    Words(title, Modifier.weight(1f), size = 32.sp, bold = true, lines = 2)
    end()
}

private val ChosenRim = SolidColor(Color.White.copy(alpha = .42f))
/** Gewählt heisst wie überall: helleres Glas, dazu die Schrift im Akzent. */
@Composable
internal fun Modifier.tile(chosen: Boolean = false, child: Boolean = false, shape: Shape = Corner) =
    clip(shape).background((if (chosen) glasses.chosen else if (child) ChildTile else glasses.row).brush()).border(1.dp, if (chosen) ChosenRim else if (child) Rim else SolidColor(Fine), shape)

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
