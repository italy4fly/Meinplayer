package app.meinplayer.spiel

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.neverEqualPolicy
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.coerceIn
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlin.math.cos
import kotlin.math.sin

private val Navy = Color(NAVY)
private val Amber = Color(AMBER)
private val Cream = Color(CREAM)
private const val STEP = 1_000_000_000L / 60

/** Die Uhr eines Spiels: feste Schritte, und nur solange das Bild wirklich zu sehen ist. Der Wert ist der angebrochene Schritt; wer ihn beim Zeichnen liest, wird bei jedem Bild neu gezeichnet. */
@Composable
fun rememberClock(step: () -> Unit): State<Float> {
    val ahead = remember { mutableStateOf(0f, neverEqualPolicy()) }
    val now by rememberUpdatedState(step)
    val owner = LocalLifecycleOwner.current
    LaunchedEffect(Unit) {
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            var last = 0L; var rest = 0L
            while (true) withFrameNanos { time ->
                if (last != 0L) rest += (time - last).coerceIn(0, 100_000_000)
                last = time
                while (rest >= STEP) { now(); rest -= STEP }
                ahead.value = rest.toFloat() / STEP
            }
        }
    }
    return ahead
}

/** Ein Tipp knapp daneben, zwischen zwei Knöpfe, darf dahinter nichts bauen. */
fun Modifier.shield() = pointerInput(Unit) { awaitPointerEventScope { while (true) awaitPointerEvent() } }
fun Modifier.ring(on: Boolean, shape: androidx.compose.ui.graphics.Shape) = if (on && !atRadio) frame(shape) else this
internal fun Modifier.frame(shape: androidx.compose.ui.graphics.Shape) = border(6.dp, Color(0xFFFFC93C), shape).border(9.dp, Navy, shape)
fun Modifier.tap(name: String, act: () -> Unit) = focusProperties { canFocus = false }.clickable(null, null, role = Role.Button, onClick = act).semantics { contentDescription = name }

/** Ein runder Knopf mit einem Zeichen. [on] ist aus, wenn er gerade nichts zu tun hätte. */
@Composable
fun RoundButton(name: String, size: Dp, ringed: Boolean, on: Boolean, act: () -> Unit, draw: DrawScope.() -> Unit) = Box(Modifier.size(size).shadow(5.dp, CircleShape).background(if (ringed) Color.White else Cream, CircleShape).ring(ringed, CircleShape).tap(name, act), Alignment.Center) {
    Canvas(Modifier.size(size * .56f).graphicsLayer { alpha = if (on) 1f else .32f }) { draw() }
}

/** Ein warmer Schein um den Knopf, der als Nächstes dran ist. Er atmet, er blinkt nicht. Steht der Rahmen auf dem Radio, ist er weg, sonst sähe er aus wie ein zweiter. [time] wird erst beim Zeichnen gelesen. */
@Composable
fun Glow(r: Rect4, radius: Float, calm: Boolean, time: () -> Float) { if (!atRadio) Box(Modifier.offset((r.x - 8).dp, (r.y - 8).dp).size((r.w + 16).dp, (r.h + 16).dp).graphicsLayer { alpha = if (calm) .85f else .55f + .4f * sin(time() * .05f) }.border(8.dp, Color(0xFFFFE08A), RoundedCornerShape(radius.dp))) }

/** Eine grosse Kachel auf den ruhigen Seiten. [main] ist der eine Knopf, mit dem es losgeht; er braucht kein Wort. */
@Composable
fun BigTile(name: String, size: Dp, ringed: Boolean, main: Boolean, act: () -> Unit, draw: DrawScope.() -> Unit) {
    val shape = RoundedCornerShape(size * .26f)
    Column(Modifier.width(size).shadow(if (ringed) 12.dp else 5.dp, shape).background(if (main) Amber else Cream, shape).ring(ringed, shape).tap(name, act).padding(vertical = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Canvas(Modifier.size(size * .5f)) { draw() }
        // Bei sehr grosser Schrift bleibt das Wort nur so gross, wie es ganz auf die Kachel passt.
        if (!main) Text(name, Modifier.padding(top = 6.dp), Navy, fontSize = 15.sp * minOf(1f, maxOf(1f, size / 124.dp) / LocalDensity.current.fontScale), fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, maxLines = 1)
    }
}

/** Ein Satz mit Bild, für alle, die ihn nicht hören. */
@Composable
fun Spoken(text: String, night: Boolean, low: Boolean, picture: DrawScope.() -> Unit) {
    val shape = RoundedCornerShape(28.dp)
    // Sehr grosse Schrift machte aus dem Satz sonst eine Wand vor dem Spiel.
    val size = with(LocalDensity.current) { (if (low) 17.sp else 20.sp) * minOf(1f, 1.3f / fontScale) }
    Row(Modifier.widthIn(max = 560.dp).shield().shadow(5.dp, shape).background(if (night) Color(0xFF22335C) else Color.White, shape).padding(8.dp).semantics(true) { liveRegion = LiveRegionMode.Polite }, Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
        Canvas(Modifier.size(if (low) 76.dp else 96.dp).clip(RoundedCornerShape(20.dp)), picture)
        Text(text, Modifier.weight(1f, false).padding(end = 14.dp), if (night) Cream else Navy, fontSize = size, lineHeight = size * 1.25f, fontWeight = FontWeight.Bold)
    }
}

/** Unten links steht vielleicht das Radio. Ist neben ihm zu wenig Platz, steht der Hinweis darüber. */
@Composable
private fun clear(): Modifier { val r = LocalRadio.current ?: return Modifier; return if (LocalConfiguration.current.screenWidthDp < 600) Modifier.padding(bottom = r.high(false).dp) else Modifier.padding(horizontal = r.wide(false).dp) }

/** [top] stellt ihn nach oben, wo unten der grosse Knopf steht. */
@Composable
fun BoxScope.ParentHint(text: String, top: Boolean = false) = Text(text, (if (top) Modifier.align(Alignment.TopCenter).windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Top)).padding(16.dp) else Modifier.align(Alignment.BottomCenter).padding(16.dp).then(clear())).background(Color(0xDD18243F), RoundedCornerShape(16.dp)).padding(16.dp, 10.dp), Color.White, fontSize = 15.sp, textAlign = TextAlign.Center)

// --- Zeichen statt Wörter ---

fun DrawScope.ink(w: Float = .09f) = Stroke(size.width * w, cap = StrokeCap.Round, join = StrokeJoin.Round)
fun DrawScope.at(x: Float, y: Float) = Offset(size.width * x, size.height * y)
fun DrawScope.way(vararg xy: Float, close: Boolean = false) = Path().apply { moveTo(size.width * xy[0], size.height * xy[1]); for (i in 2 until xy.size step 2) lineTo(size.width * xy[i], size.height * xy[i + 1]); if (close) close() }

fun DrawScope.moon() {
    val full = Path().apply { addOval(androidx.compose.ui.geometry.Rect(at(.46f, .5f), size.width * .42f)) }
    val cut = Path().apply { addOval(androidx.compose.ui.geometry.Rect(at(.68f, .38f), size.width * .36f)) }
    drawPath(Path.combine(androidx.compose.ui.graphics.PathOperation.Difference, full, cut), Color(0xFF4C5FA8))
    drawCircle(Amber, size.width * .06f, at(.76f, .3f)); drawCircle(Amber, size.width * .04f, at(.92f, .52f))
}
fun DrawScope.speaker(on: Boolean) {
    drawPath(way(.04f, .36f, .24f, .36f, .5f, .12f, .5f, .88f, .24f, .64f, .04f, .64f, close = true), Navy); drawPath(way(.04f, .36f, .24f, .36f, .5f, .12f, .5f, .88f, .24f, .64f, .04f, .64f, close = true), Navy, style = ink(.06f))
    if (on) for (i in 0..1) drawArc(Navy, -48f, 96f, false, at(.42f - i * .12f, .3f - i * .15f), Size(size.width * (.34f + i * .24f), size.height * (.4f + i * .3f)), style = ink())
    else { drawLine(Color(PALETTE[0]), at(.66f, .36f), at(.94f, .64f), size.width * .1f, StrokeCap.Round); drawLine(Color(PALETTE[0]), at(.94f, .36f), at(.66f, .64f), size.width * .1f, StrokeCap.Round) }
}
fun DrawScope.cross() { drawLine(Navy, at(.22f, .22f), at(.78f, .78f), size.width * .13f, StrokeCap.Round); drawLine(Navy, at(.78f, .22f), at(.22f, .78f), size.width * .13f, StrokeCap.Round) }
fun DrawScope.arrow() {
    drawArc(Navy, 180f, 200f, false, at(.2f, .24f), Size(size.width * .66f, size.height * .66f), style = ink(.13f))
    drawPath(way(.0f, .46f, .4f, .46f, .2f, .76f, close = true), Navy); drawPath(way(.0f, .46f, .4f, .46f, .2f, .76f, close = true), Navy, style = ink(.05f))
}
fun DrawScope.bubble() {
    drawPath(way(.2f, .6f, .16f, .96f, .48f, .72f, close = true), Color(PALETTE[3])); drawRoundRect(Color(PALETTE[3]), at(0f, .06f), Size(size.width, size.height * .7f), CornerRadius(size.width * .26f))
    drawPath(way(.24f, .44f, .5f, .2f, .76f, .44f, close = true), Color.White); drawRect(Color.White, at(.32f, .42f), Size(size.width * .36f, size.height * .22f))
}
fun DrawScope.start() { val p = way(.26f, .16f, .84f, .5f, .26f, .84f, close = true); drawPath(p, Navy); drawPath(p, Navy, style = ink(.14f)) }
fun DrawScope.sun() { drawCircle(Amber, size.width * .25f); for (i in 0..7) { val a = i * Math.PI / 4; val v = Offset(cos(a).toFloat(), sin(a).toFloat()); drawLine(Amber, center + v * (size.width * .34f), center + v * (size.width * .46f), size.width * .09f, StrokeCap.Round) } }
fun DrawScope.exit() {
    drawRoundRect(Color(0xFF4C5FA8), at(.18f, .04f), Size(size.width * .52f, size.height * .92f), CornerRadius(size.width * .1f)); drawCircle(Amber, size.width * .05f, at(.58f, .52f))
    drawLine(Navy, at(.66f, .5f), at(.98f, .5f), size.width * .09f, StrokeCap.Round); drawPath(way(.84f, .34f, 1f, .5f, .84f, .66f), Navy, style = ink(.09f))
}
fun DrawScope.asleep() {
    drawRect(Color(0xFF141F3D))
    for ((x, y, r) in listOf(Triple(.2f, .26f, .025f), Triple(.8f, .7f, .03f), Triple(.24f, .74f, .02f), Triple(.52f, .13f, .02f))) drawCircle(Cream, size.width * r, at(x, y))
    val full = Path().apply { addOval(androidx.compose.ui.geometry.Rect(at(.5f, .5f), size.width * .27f)) }
    val cut = Path().apply { addOval(androidx.compose.ui.geometry.Rect(at(.65f, .42f), size.width * .23f)) }
    drawPath(Path.combine(androidx.compose.ui.graphics.PathOperation.Difference, full, cut), Color(0xFFFFE7A8))
}

/**
 * Kleiner macht Android kein Fenster, in dem jemand spielt, und ein Fernseher zeigt Spiele immer ganz. Beim Drehen, Teilen und Klappen misst Android es aber manchmal einen Augenblick lang ganz ohne Breite oder Höhe.
 * Dann rechnet das Spiel mit dieser Grösse weiter, und was übersteht, schneidet das Fenster selbst ab: So gibt es nie eine Bühne aus lauter Nullen, und sobald das Fenster steht, passt wieder alles genau.
 */
fun Modifier.roomy(tv: Boolean) = layout { it, limits ->
    val w = limits.maxWidth; val h = limits.maxHeight; val inside = it.measure(Constraints.fixed(maxOf(w, (if (tv) 640 else 220).dp.roundToPx()), maxOf(h, (if (tv) 360 else 220).dp.roundToPx())))
    layout(w, h) { inside.place(0, 0) }
}

/** Neben der Kamera eines Handys bleibt ein Streifen frei. Er gehört zum Bild daneben: Wird es dort dunkel oder ein anderes Meer, dann auch hier. Liegt als eigene Schicht unter oder über dem Spiel, und weiter innen ist von ihr nichts zu sehen. */
@Composable
fun Beside(color: () -> Color) = Canvas(Modifier.fillMaxSize()) { val c = color(); val far = BESIDE.dp.toPx(); drawRect(c, Offset(-far, 0f), Size(far, size.height)); drawRect(c, Offset(size.width, 0f), Size(far, size.height)) }
/** So breit ist keine Kamera. */
const val BESIDE = 160
