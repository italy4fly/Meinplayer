package app.meinplayer.ui

import app.meinplayer.V4
import app.meinplayer.Sideways
import app.meinplayer.onRightClick
import app.meinplayer.Hint
import app.meinplayer.picture
import app.meinplayer.appGraph
import kotlin.math.roundToInt
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.material3.ripple
import androidx.compose.material3.FilterChipDefaults
import androidx.annotation.DrawableRes
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Slider
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.progressSemantics
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.em
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.text.modifiers.TextAutoSizeLayoutScope
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.Hyphens
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.TextUnit
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.State
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.meinplayer.R
import app.meinplayer.core.Category
import app.meinplayer.core.LiveChannel
import app.meinplayer.core.Program
import coil3.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

@Composable
fun AppIcon(@DrawableRes id: Int, description: String?, modifier: Modifier = Modifier, tint: Color = LocalContentColor.current) =
    Icon(picture(id), description, modifier, tint)

@Composable
fun ActionIcon(@DrawableRes id: Int, description: String, modifier: Modifier = Modifier, tint: Color = LocalContentColor.current, enabled: Boolean = true, feel: Feel = Feel.SOFT, onClick: () -> Unit) =
    Hint(description, modifier) { IconButton(onClick, Modifier, enabled, feel) { AppIcon(id, description, tint = if (enabled) tint else tint.copy(alpha = 0.3f)) } }

/** Das Zeichen von Mascaro Intelligence in seinen eigenen Farben. */
@Composable
fun BrandMark(modifier: Modifier = Modifier) = Image(picture(R.drawable.brand_mark), null, modifier)

@Composable
fun PoweredBy(modifier: Modifier = Modifier) = Image(picture(R.drawable.brand_powered), "Powered by Mascaro Intelligence", modifier.height(56.dp).aspectRatio(1940f / 680f))

/** Wo der Name steht, solange oder falls es kein Bild gibt. */
enum class Label { NONE, CENTER, POSTER }

/** Bild mit schönem Ersatz: Viele Anbieter-Logos sind tote Links. Laden und Fehlen sehen gleich aus, darum springt nichts. */
@Composable
fun Artwork(
    url: String?, name: String, modifier: Modifier = Modifier, scale: ContentScale = ContentScale.Crop, padding: Dp = 0.dp,
    label: Label = Label.NONE, onLoaded: (Boolean) -> Unit = {},
) {
    var loaded by remember(url) { mutableStateOf(false) }
    val ambience = remember(name) { ambienceOf(name) }
    // Logos sind oft dunkel mit durchsichtigem Rand: ruhiger Grund statt Farbe.
    Box(if (loaded && padding > 0.dp) modifier.background(MaterialTheme.colorScheme.surfaceContainerHighest) else if (V4 && label != Label.CENTER) modifier.cover(name) else modifier.ambience(ambience)) {
        if (!loaded) when (label) {
            // Wo der Titel ohnehin danebensteht, reicht ein leiser Anfangsbuchstabe.
            Label.NONE -> BoxWithConstraints(Modifier.fillMaxSize().clearAndSetSemantics { }, Alignment.Center) {
                val size = with(LocalDensity.current) { (minOf(maxWidth, maxHeight) * 0.62f).toSp() }
                Text(name.take(1).uppercase(), color = Color.White.copy(alpha = if (V4) 0.10f else 0.16f), fontSize = size, lineHeight = size, fontWeight = FontWeight.Black)
            }
            Label.CENTER -> BasicText(
                name, Modifier.align(Alignment.Center).padding(6.dp), maxLines = if (' ' in name) 2 else 1, overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.labelLarge.copy(color = Color.White, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center),
                // Seit 4.0 ersetzt die Schrift ein Logo und bleibt darum so gross wie das Feld, statt bei grosser Schrift abgeschnitten zu werden.
                autoSize = (if (V4) LocalDensity.current.fontScale.coerceAtLeast(1f) else 1f).let { TextAutoSize.StepBased(9.sp / it, 14.sp / it, 1.sp) },
            )
            // Der Titel steht seit 4.0 immer auch darunter: Vorlesen soll ihn nur einmal.
            Label.POSTER -> if (V4) BasicText(
                name, Modifier.align(Alignment.BottomStart).padding(12.dp, 12.dp, 12.dp, 20.dp).clearAndSetSemantics { }, maxLines = 5, overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.titleLarge.copy(color = Color.White, lineHeight = 1.16.em, letterSpacing = (-0.2).sp, hyphens = Hyphens.Auto), autoSize = WholeWords,
            ) else Text(
                name, Modifier.align(Alignment.BottomStart).padding(12.dp).padding(bottom = 6.dp), color = Color.White, maxLines = 4, overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.titleMedium.copy(lineHeight = 20.sp), fontWeight = FontWeight.Bold,
            )
        }
        if (url != null) AsyncImage(
            model = url, contentDescription = null, contentScale = scale, modifier = Modifier.fillMaxSize().padding(padding),
            onSuccess = { loaded = true; onLoaded(true) }, onError = { loaded = false; onLoaded(false) },
        )
    }
}

/** So gross wie möglich, aber kein Wort wird zerrissen: „Systemspreng/er“ sähe nach Fehler aus. Erst wenn auch die kleinste Schrift nicht reicht, wird getrennt. */
internal object WholeWords : TextAutoSize {
    private val sizes = listOf(22f, 20f, 18f, 16f, 14.5f, 13f, 12f, 11f)
    override fun TextAutoSizeLayoutScope.getFontSize(constraints: Constraints, text: AnnotatedString): TextUnit =
        sizes.map { it.sp }.firstOrNull { size ->
            val t = performLayout(constraints, text, size)
            !t.hasVisualOverflow && (0 until t.lineCount - 1).all { line -> t.getLineEnd(line).let { it >= text.length || !text[it - 1].isLetterOrDigit() || !text[it].isLetterOrDigit() } }
        } ?: 13.sp
    override fun equals(other: Any?) = other === this
    override fun hashCode() = 1
}

/** Karten geben unter dem Finger leicht nach. */
@Composable
fun Modifier.pressable(shape: Shape, onLongClick: (() -> Unit)? = null, longLabel: String? = null, onClick: () -> Unit): Modifier {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.96f else 1f, spring(0.55f, 600f), label = "Druck")
    return graphicsLayer { scaleX = scale; scaleY = scale }.clip(shape).onRightClick(onLongClick)
        .combinedClickable(source, TouchIndication(onLongClick != null), onClick = onClick, onLongClick = onLongClick, onLongClickLabel = longLabel)
}

/** Reihen verlieren sich am Rand ihrer Spalte, statt abgeschnitten zu werden. Nur dort, wo noch etwas kommt, und nur dann kostet es eine eigene Ebene. */
@Composable
fun Modifier.softEdges(state: ScrollableState): Modifier {
    val room = LocalRoom.current
    if (!V4 || room == Room.USUAL) return this
    // Rechts endet nur die linke Hälfte mitten im Bild. Über die ganze Breite ist dort der Bildschirmrand.
    fun after() = room == Room.HALF && state.canScrollForward
    return graphicsLayer { compositingStrategy = if (state.canScrollBackward || after()) CompositingStrategy.Offscreen else CompositingStrategy.Auto }.drawWithContent {
        drawContent()
        val wide = 28.dp.toPx()
        if (state.canScrollBackward) drawRect(Brush.horizontalGradient(listOf(Color.Transparent, Color.Black), 0f, wide), size = size.copy(width = wide), blendMode = BlendMode.DstIn)
        if (after()) drawRect(Brush.horizontalGradient(listOf(Color.Black, Color.Transparent), size.width - wide, size.width), androidx.compose.ui.geometry.Offset(size.width - wide, 0f), size.copy(width = wide), blendMode = BlendMode.DstIn)
    }
}

/** Fortschritt ohne Lücke und Endpunkt. */
@Composable
fun Bar(fraction: Float, modifier: Modifier = Modifier, track: Color = Color.Black.copy(alpha = 0.55f), color: Color = MaterialTheme.colorScheme.primary, tip: Color = lerp(color, Color.White, 0.45f)) {
    Box(modifier.fillMaxWidth().height(4.dp).progressSemantics(fraction.coerceIn(0f, 1f)).painted(BarLook(fraction, color, tip, track)) { b ->
        val done = size.width * b.fraction.coerceIn(0f, 1f); val round = CornerRadius(size.height / 2); val long = Size(done.coerceAtLeast(size.height).coerceAtMost(size.width), size.height)
        val fill = Brush.horizontalGradient(0f to b.color, 0.55f to b.color, 1f to b.tip, endX = done.coerceAtLeast(1f))
        onDrawBehind { drawRoundRect(b.track, cornerRadius = round); if (done > 0f) drawRoundRect(fill, size = long, cornerRadius = round) }
    })
}

private data class BarLook(val fraction: Float, val color: Color, val tip: Color, val track: Color)

/** Eine Schiene mit dem Stück, das schon zurückgelegt ist. Zur Spitze hin wird es heller. */
internal fun DrawScope.rail(fraction: Float, top: Float, thick: Float, color: Color, tip: Color, track: Color) {
    val round = CornerRadius(thick / 2); val done = size.width * fraction.coerceIn(0f, 1f)
    drawRoundRect(track, Offset(0f, top), Size(size.width, thick), round)
    if (done > 0f) drawRoundRect(Brush.horizontalGradient(0f to color, 0.55f to color, 1f to tip, endX = done.coerceAtLeast(1f)), Offset(0f, top), Size(done.coerceAtLeast(thick).coerceAtMost(size.width), thick), round)
}

/** Schalter aus Glas. Ein und Aus unterscheiden sich auch ohne Farbe: Ein ist gefüllt, steht rechts und trägt einen Haken, Aus ist klar und steht links. Kante und Griff heben sich auch ausgeschaltet mindestens 3 zu 1 ab. @param onChange null, wenn die ganze Zeile schaltet  @param light auf hellem Grund, wie ihn am Fernseher die angewählte Zeile hat */
@Composable
fun GlassSwitch(on: Boolean, onChange: ((Boolean) -> Unit)?, modifier: Modifier = Modifier, enabled: Boolean = true, light: Boolean = false) {
    val at = animateFloatAsState(if (on) 1f else 0f, spring(0.8f, 700f), label = "Schalter")
    Spacer((if (onChange != null) Modifier.minimumInteractiveComponentSize() else Modifier).then(modifier)
        .then(if (onChange != null) Modifier.toggleable(on, remember { MutableInteractionSource() }, null, enabled, Role.Switch, onChange) else Modifier)
        .graphicsLayer { alpha = if (enabled) 1f else 0.4f }.size(54.dp, 32.dp).painted(SwitchLook(at, MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.onPrimary, light)) { (place, accent, ink, light) ->
            val h = size.height; val line = 1.dp.toPx(); val round = CornerRadius(h / 2); val r = h / 2 - 4.dp.toPx(); val pen = Stroke(line); val inner = Size(size.width - line, h - line); val half = Offset(line / 2, line / 2)
            val rail = Brush.verticalGradient(listOf(Color(0xFFB4C8E0).copy(alpha = 0.14f), Color(0xFFB4C8E0).copy(alpha = 0.20f)))
            val shine = Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.55f), Color.White.copy(alpha = 0.12f)), h / 2 - r, h / 2 + r)
            val m = Offset(h * 0.52f, h / 2); val u = h * 0.15f; val tick = Stroke(2.2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
            val check = Path().apply { moveTo(m.x - u, m.y); lineTo(m.x - u * 0.2f, m.y + u * 0.8f); lineTo(m.x + u * 1.2f, m.y - u * 0.8f) }
            val off = if (light) Color(0xFFDFE4EA) else Color(0xFF9AA5B3)
            onDrawBehind {
                val at = place.value
                // Der Schein um den eingeschalteten Schalter, in drei Ringen gemalt.
                if (!light && at > 0f) for (i in 3 downTo 1) { val o = i * 2.2.dp.toPx(); drawRoundRect(accent, Offset(-o, -o), Size(size.width + 2 * o, h + 2 * o), CornerRadius(h / 2 + o), alpha = 0.10f * at) }
                if (light) drawRoundRect(Color(0xFF59636F), cornerRadius = round)
                drawRoundRect(rail, cornerRadius = round)
                drawRoundRect(accent, cornerRadius = round, alpha = at)
                drawRoundRect(Color.White, half, inner, round, pen, 0.34f + 0.22f * (1f - at))
                val c = Offset(h / 2 + (size.width - h) * at, h / 2)
                drawCircle(lerp(off, Color(0xFFF2F4F8), at), r, c)
                drawCircle(shine, r - line / 2, c, style = pen)
                if (at > 0.01f) drawPath(check, ink, at, tick)
            }
        })
}
private data class SwitchLook(val place: State<Float>, val accent: Color, val ink: Color, val light: Boolean)

/** Schmaler Regler mit rundem Griff, für Position und Lautstärke. @param reach so hoch reicht er für den Finger. Über dem Fernsehbild fängt sonst schon knapp daneben die Wischfläche an. @param ticks feine Striche für jede Stufe  @param marks längere für die beschrifteten */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SlimSlider(value: Float, onChange: (Float) -> Unit, description: String, modifier: Modifier = Modifier, enabled: Boolean = true, color: Color = MaterialTheme.colorScheme.primary, reach: Dp = 20.dp, ticks: List<Float> = emptyList(), marks: List<Float> = emptyList(), onDone: () -> Unit = {}) {
    val touch = rememberTouch()
    val source = remember { MutableInteractionSource() }
    val held = source.collectIsPressedAsState().value or source.collectIsDraggedAsState().value
    val ring by animateFloatAsState(if (held) 1f else 0f, label = "Ring")
    val shown = if (enabled) color else Color.Gray; val tip = lerp(shown, Color.White, 0.5f)
    var notch by remember { mutableIntStateOf(-1) }
    Slider(
        value, {
            // Unter dem Finger liegt eine feine Rasterung, an den Enden ein Anschlag.
            val next = (it * 20).roundToInt()
            if (notch >= 0 && next != notch) touch(if (next == 0 || next == 20) Feel.KEY else Feel.STEP)
            notch = next
            onChange(it)
        }, modifier.semantics { contentDescription = description }, enabled, interactionSource = source, onValueChangeFinished = { notch = -1; onDone() },
        thumb = { Box(Modifier.size(20.dp, reach).drawBehind {
            // Gläserner Griff: durch ihn schimmert die Spitze der Schiene.
            val r = 11.dp.toPx(); val line = 1.5.dp.toPx()
            if (ring > 0f) { drawCircle(shown, r + 7.dp.toPx(), alpha = 0.18f * ring); drawCircle(tip, r + 5.dp.toPx(), alpha = ring, style = Stroke(line)) }
            else if (enabled) drawCircle(shown, r + 4.dp.toPx(), alpha = 0.16f)
            drawCircle(Color(0xFF59677A), r); drawCircle(Brush.radialGradient(listOf(tip, tip.copy(alpha = 0f)), center, r), r, alpha = if (enabled) 0.95f else 0.3f)
            drawCircle(Color.White.copy(alpha = 0.92f), r - line / 2, style = Stroke(line))
        }) },
        track = { state ->
            Box(Modifier.fillMaxWidth().height(if (marks.isEmpty()) 6.dp else 18.dp).drawBehind {
                val thick = 6.dp.toPx(); val wide = 1.5.dp.toPx()
                fun mark(at: Float, h: Float) = (size.width * at).let { x -> drawLine(Color.White.copy(alpha = if (at <= state.value) 0.55f else 0.34f), Offset(x, size.height / 2 - h / 2), Offset(x, size.height / 2 + h / 2), wide, StrokeCap.Round) }
                ticks.forEach { mark(it, 10.dp.toPx()) }; marks.forEach { mark(it, 18.dp.toPx()) }
                rail(state.value, (size.height - thick) / 2, thick, shown, tip, Color(0xFF59636F))
            })
        },
    )
}

class SheetAction(@param:DrawableRes val icon: Int, val label: String, val onClick: () -> Unit)

/** Kleines Menü von unten, in Reichweite des Daumens. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ActionSheet(title: String, actions: List<SheetAction>, onClose: () -> Unit) {
    GlassSheet(onClose) {
        Text(title, Modifier.padding(horizontal = 24.dp, vertical = 4.dp), style = MaterialTheme.typography.titleLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
        actions.forEach { a ->
            Row(
                Modifier.fillMaxWidth().clickable { onClose(); a.onClick() }.padding(horizontal = 24.dp, vertical = 16.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) { AppIcon(a.icon, null); Text(a.label, style = MaterialTheme.typography.bodyLarge) }
        }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier, action: String? = null, onAction: () -> Unit = {}) {
    Row(modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = if (V4) 16.dp else 24.dp, bottom = if (V4) 4.dp else 8.dp).then(if (V4) Modifier.heightIn(min = 48.dp) else Modifier), verticalAlignment = Alignment.CenterVertically) {
        Text(text, Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.titleLarge)
        if (action != null) Row(
            Modifier.clip(CircleShape).clickable(onClick = onAction).then(if (V4) Modifier.heightIn(min = 48.dp) else Modifier).padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(action, style = MaterialTheme.typography.labelLarge, color = quietAccent)
            AppIcon(R.drawable.ic_chevron, null, Modifier.size(18.dp), quietAccent)
        }
    }
}

@Composable
fun CategoryChips(categories: List<Category>, selected: String?, extra: List<Pair<String, String>> = emptyList(), onSelect: (String?) -> Unit) {
    if (categories.isEmpty() && extra.isEmpty()) return
    val state = rememberLazyListState()
    val entries = remember(categories, extra) { listOf<Pair<String?, String>>(null to "Alle") + extra + categories.map { it.id to it.name } }
    LaunchedEffect(Unit) {
        val i = entries.indexOfFirst { it.first == selected }
        if (i > 2) state.scrollToItem(i - 1)
    }
    Sideways(state) { LazyRow(Modifier.softEdges(state), state = state, contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(entries, key = { it.first ?: "" }) { (id, label) ->
            FilterChip(selected = id == selected, onClick = { onSelect(id) }, label = { Text(label, maxLines = 1) }, shape = CircleShape, colors = glassChip())
        }
    } }
}

/** Eingabefelder: Seit 4.0 wird der Rand beim Tippen nur heller. Amber bleibt der Hauptsache vorbehalten. */
@Composable
fun fieldColors() = if (!V4) OutlinedTextFieldDefaults.colors() else MaterialTheme.colorScheme.onSurfaceVariant.let { OutlinedTextFieldDefaults.colors(focusedBorderColor = it, focusedLabelColor = it, unfocusedBorderColor = Color.White.copy(alpha = 0.38f), unfocusedContainerColor = Glass, focusedContainerColor = Glass) }

/** Gewähltes ist ganz in der Akzentfarbe gefüllt. */
@Composable
fun glassChip() = FilterChipDefaults.filterChipColors(containerColor = Glass, selectedContainerColor = MaterialTheme.colorScheme.primary, selectedLabelColor = MaterialTheme.colorScheme.onPrimary, selectedLeadingIconColor = MaterialTheme.colorScheme.onPrimary, selectedTrailingIconColor = MaterialTheme.colorScheme.onPrimary)

val cardShape = RoundedCornerShape(if (V4) RoundSmall else 14.dp)

/** Wer grosse Schrift braucht, bekommt seit 4.0 weniger, dafür breitere Plakate und den Titel in zwei Zeilen statt „Der Schu…“. */
internal val bigLetters @Composable get() = V4 && LocalDensity.current.fontScale >= 1.3f

/**
 * Ohne Bild steht der Titel auf der Kachel statt noch einmal darunter; die Höhe bleibt in beiden Fällen gleich. Seit 4.0 steht er immer darunter, damit beim Laden der Bilder keine Zeile springt.
 * @param spoken so wird die zweite Zeile vorgelesen, wenn dort nur eine Abkürzung Platz hat
 */
@Composable
fun PosterCard(
    title: String, poster: String?, subtitle: String?, progress: Float?, modifier: Modifier = Modifier, subtitleLines: Int = 1,
    onLongClick: (() -> Unit)? = null, spoken: String? = null, onClick: () -> Unit,
) {
    var loaded by remember(poster) { mutableStateOf(false) }
    Column(modifier.pressable(cardShape, onLongClick, "Optionen", onClick).semantics(mergeDescendants = true) {}) {
        Box {
            Artwork(poster, title, Modifier.fillMaxWidth().aspectRatio(2f / 3f).clip(cardShape).border(1.dp, Hairline, cardShape), label = Label.POSTER) { loaded = it }
            if (progress != null && progress > 0.01f) Bar(progress, Modifier.align(Alignment.BottomCenter).padding(8.dp).clip(CircleShape))
        }
        val big = bigLetters
        val caption: @Composable (String, Boolean, Int) -> Unit = { text, strong, lines ->
            Text(
                text, Modifier.padding(horizontal = 2.dp).then(if (spoken != null && !strong) Modifier.semantics { contentDescription = spoken } else Modifier), maxLines = lines, minLines = if (big && text.isNotEmpty()) 1 else lines, overflow = TextOverflow.Ellipsis,
                style = if (strong) MaterialTheme.typography.labelLarge else MaterialTheme.typography.bodySmall,
                color = if (strong) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.height(6.dp))
        if (big) Box {
            // Unsichtbar der ganze Platz: Alle Karten bleiben gleich hoch, und nach einem kurzen Titel folgt trotzdem gleich das Jahr.
            Column(Modifier.clearAndSetSemantics { }) { caption("", true, 2); caption("", false, subtitleLines) }
            Column { caption(title, true, 2); if (!subtitle.isNullOrEmpty()) caption(subtitle, false, subtitleLines) }
            return@Column
        }
        if (loaded || V4) caption(title, true, 1)
        caption(subtitle.orEmpty(), false, subtitleLines)
        if (!loaded && !V4) caption("", true, 1)
    }
}

/** Für die Einstellungen: Für wie viele Sender gibt es ein Programm, und wie frisch ist es? */
@Composable
fun rememberGuideInfo(library: app.meinplayer.data.Library?): String? {
    val guide = appGraph().repository.programGuide
    val state by guide.state.collectAsStateWithLifecycle()
    // Nur zählen, wenn sich etwas geändert hat; das sind je nach Anbieter Hunderte Sender.
    val known by produceState<Int?>(null, library, state.version) { value = withContext(Dispatchers.Default) { library?.channels?.count(guide::knows) } }
    return when {
        state.loading -> "Wird geladen …"
        state.loadedAt == 0L -> if (state.failed) "Gerade nicht erreichbar, die App versucht es später wieder." else null
        else -> "Für ${known ?: "…"} von ${library?.channels?.size ?: 0} Sendern · Stand: ${day(state.loadedAt)}, ${clock(state.loadedAt)} Uhr"
    }
}

/** Laufende und nächste Sendung; lädt erst, wenn der Eintrag kurz sichtbar bleibt. */
@Composable
fun rememberPrograms(channel: LiveChannel): List<Program> = rememberKnownPrograms(channel).orEmpty()

/** Wie [rememberPrograms], aber null, solange noch geladen wird. Bekanntes steht sofort da, damit beim Zurückscrollen nichts flackert. */
@Composable
fun rememberKnownPrograms(channel: LiveChannel): List<Program>? {
    val repository = appGraph().repository
    val now = rememberNow()
    // key: Beim Umschalten darf nicht kurz das Programm des vorigen Senders stehen bleiben.
    return key(channel.key) {
        val guide by repository.programGuide.state.collectAsStateWithLifecycle()
        val programs by produceState(repository.knownPrograms(channel), now / 60, guide.version) {
            if (value.isNullOrEmpty() && !repository.hasGuide(channel)) delay(250)
            value = repository.nowNext(channel)
        }
        programs
    }
}

/** Die Sendung um 20:15 und die danach; null, solange geladen wird. */
@Composable
fun rememberEvening(channel: LiveChannel, at: Long): List<Program>? {
    val repository = appGraph().repository
    val now = rememberNow()
    return key(channel.key, at) {
        val guide by repository.programGuide.state.collectAsStateWithLifecycle()
        val programs by produceState(repository.knownEvening(channel, at), now / 60, guide.version) {
            if (value.isNullOrEmpty() && !repository.hasGuide(channel)) delay(250)
            value = repository.evening(channel, at)
        }
        programs
    }
}

/** Zwei, drei Ansichten derselben Sache nebeneinander. */
@Composable
fun <T> Segments(entries: List<Pair<T, String>>, selected: T, modifier: Modifier = Modifier, weight: (T) -> Float = { 1f }, height: Dp = if (V4) 48.dp else 38.dp, onSelect: (T) -> Unit) = Row(
    modifier.fillMaxWidth().height(height).pane(CircleShape, small = true).dropBehind(
        rememberDrop(entries.map { weight(it.first) }.let { w ->
            val i = entries.indexOfFirst { it.first == selected }
            if (i < 0) null else w.take(i).sum() / w.sum() to w.take(i + 1).sum() / w.sum()
        }), 3.dp,
    ), verticalAlignment = Alignment.CenterVertically,
) {
    val touch = rememberTouch()
    entries.forEach { (id, label) ->
        val on = id == selected
        Box(
            Modifier.weight(weight(id)).fillMaxHeight().clip(CircleShape)
                .clickable(null, ripple(), role = Role.Tab) { touch(Feel.SNAP); onSelect(id) }.semantics { this.selected = on }, Alignment.Center,
        ) { Text(label, style = MaterialTheme.typography.labelLarge, color = if (on) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1) }
    }
}

/** Eine Uhr für eine ganze Liste, damit nicht jede Zeile ihre eigene laufen lässt. */
val LocalNow = compositionLocalOf<State<Long>?> { null }

/** Aktuelle Zeit in Epochensekunden, halbminütlich aktualisiert. */
@Composable
fun rememberNow(): Long {
    LocalNow.current?.let { return it.value }
    var now by remember { mutableLongStateOf(System.currentTimeMillis() / 1000) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(30_000)
            now = System.currentTimeMillis() / 1000
        }
    }
    return now
}

@Composable
fun ChannelRow(channel: LiveChannel, favorite: Boolean, playing: Boolean, onFavorite: () -> Unit, onGuide: (() -> Unit)?, number: Int? = null, onClick: () -> Unit) {
    val programs = rememberPrograms(channel)
    val now = rememberNow()
    val current = programs.firstOrNull { now in it.start until it.end }
    Row(
        Modifier.fillMaxWidth()
            .background(if (playing) MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.6f) else Color.Transparent)
            .onRightClick(onGuide).combinedClickable(null, TouchIndication(true), onClick = onClick, onLongClick = onGuide, onLongClickLabel = "Programm anzeigen")
            .padding(start = 16.dp, top = 8.dp, bottom = 8.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ChannelLogo(channel, Modifier.size(width = 76.dp, height = 50.dp))
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Row {
                if (number != null) Text("$number", Modifier.padding(end = 8.dp), style = MaterialTheme.typography.titleMedium, color = quietAccent)
                Text(channel.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            val upcoming = programs.firstOrNull { it.start > now }
            when {
                current != null -> {
                    Text(current.title, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Bar(current.progress(now), Modifier.padding(top = 5.dp).height(3.dp).clip(CircleShape), MaterialTheme.colorScheme.surfaceContainerHighest)
                }
                upcoming != null -> Text(
                    "${clock(upcoming.start)} ${upcoming.title}", style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (onGuide != null) ActionIcon(
            if (channel.archive != null) R.drawable.ic_replay else R.drawable.ic_schedule,
            if (channel.archive != null) "Programm und Rückblick" else "Programm", tint = MaterialTheme.colorScheme.onSurfaceVariant, onClick = onGuide,
        )
        FavoriteButton(favorite, onClick = onFavorite)
    }
}

@Composable
fun ChannelLogo(channel: LiveChannel, modifier: Modifier = Modifier) =
    Artwork(channel.logo, channel.name, modifier.clip(RoundedCornerShape(10.dp)), ContentScale.Fit, padding = 6.dp, label = Label.CENTER)

@Composable
fun FavoriteButton(favorite: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    ActionIcon(
        if (favorite) R.drawable.ic_favorite else R.drawable.ic_favorite_border,
        if (favorite) "Aus Favoriten entfernen" else "Zu Favoriten hinzufügen", modifier,
        tint = if (favorite) LiveRed else MaterialTheme.colorScheme.onSurfaceVariant, feel = if (favorite) Feel.OFF else Feel.ON, onClick = onClick,
    )
}

@Composable
fun Message(@DrawableRes icon: Int, title: String, text: String?, modifier: Modifier = Modifier, action: String? = null, onAction: () -> Unit = {}) {
    Column(modifier.fillMaxWidth().padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        AppIcon(icon, null, Modifier.size(48.dp), MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(16.dp))
        Text(title, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
        if (text != null) Text(
            text, Modifier.padding(top = 8.dp), style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center,
        )
        if (action != null) Button(onAction, Modifier.padding(top = 20.dp)) { Text(action) }
    }
}

@Composable
fun LiveBadge(modifier: Modifier = Modifier) = Row(
    modifier.clip(RoundedCornerShape(7.dp)).background(BadgeRed).padding(horizontal = 8.dp, vertical = 3.dp).semantics { contentDescription = "Live" }, Arrangement.spacedBy(5.dp), Alignment.CenterVertically,
) { Box(Modifier.size(6.dp).background(Color.White, CircleShape)); Text("LIVE", color = Color.White, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold) }
/** Dunkel genug für weisse Schrift. */
private val BadgeRed = Color(0xFFC9363E)

@Composable
fun MetaLine(vararg parts: String?) = Text(
    parts.filterNot { it.isNullOrBlank() }.joinToString("  ·  "), style = MaterialTheme.typography.bodyMedium,
    color = MaterialTheme.colorScheme.onSurfaceVariant,
)

@Composable
fun Rating(value: Double) = Row(verticalAlignment = Alignment.CenterVertically) {
    AppIcon(R.drawable.ic_star, "Bewertung", Modifier.size(16.dp), MaterialTheme.colorScheme.secondary)
    Spacer(Modifier.width(4.dp))
    Text(String.format(Locale.GERMANY, "%.1f", value), style = MaterialTheme.typography.bodyMedium)
}

private val clockFormat = DateTimeFormatter.ofPattern("HH:mm", Locale.GERMANY)
private val dayFormat = DateTimeFormatter.ofPattern("EEEE, d. MMMM", Locale.GERMANY)
private val dateFormat = DateTimeFormatter.ofPattern("d. MMMM yyyy", Locale.GERMANY)
private fun at(epochSecs: Long) = Instant.ofEpochSecond(epochSecs).atZone(ZoneId.systemDefault())

fun clock(epochSecs: Long): String = clockFormat.format(at(epochSecs))
fun isToday(epochSecs: Long) = at(epochSecs).toLocalDate() == java.time.LocalDate.now()
fun date(epochSecs: Long): String = dateFormat.format(at(epochSecs))
fun day(epochSecs: Long): String {
    val d = at(epochSecs).toLocalDate()
    val today = java.time.LocalDate.now()
    return when (d) {
        today -> "Heute"
        today.minusDays(1) -> "Gestern"
        today.plusDays(1) -> "Morgen"
        else -> dayFormat.format(d)
    }
}

fun duration(ms: Long): String {
    val s = ms.coerceAtLeast(0) / 1000
    return if (s >= 3600) String.format(Locale.ROOT, "%d:%02d:%02d", s / 3600, s / 60 % 60, s % 60) else String.format(Locale.ROOT, "%d:%02d", s / 60, s % 60)
}

fun minutes(secs: Int): String = (secs / 60).let { if (it >= 60) "${it / 60} Std. ${it % 60} Min." else "$it Min." }
