package app.meinplayer.klotzhafen

import android.graphics.Paint
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.coerceIn
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import androidx.compose.ui.unit.sp
import app.meinplayer.spiel.*
import app.meinplayer.spiel.LocalRadio
import kotlin.math.abs

private val Navy = Color(NAVY)
private val Amber = Color(AMBER)
private val Cream = Color(CREAM)

@Composable
fun Harbour(play: Play, tv: Boolean, hint: String? = null, buttons: Boolean = true, guest: Guest? = null) = BoxWithConstraints(Modifier.fillMaxSize().background(Navy).roomy(tv)) {
    val density = LocalDensity.current
    val edge = if (tv) 36.dp else 10.dp
    val low = maxHeight < 420.dp
    val narrow = maxWidth < 800.dp
    // Neben der Kamera bleibt ein Streifen frei: Dort passt auch kein Fach hin.
    val cutout = WindowInsets.displayCutout; val way = LocalLayoutDirection.current
    val left = with(density) { cutout.getLeft(this, way).toDp() }; val right = with(density) { cutout.getRight(this, way).toDp() }; val shelf = maxWidth - left - right
    val fits = (shelf - (if (low) 0.dp else edge * 2) - 2.dp * 12) / 12 - 2.dp
    // Passen zwölf Fächer auch dicht an dicht nicht hinein, steht der Greifhaken fest am Ende, und das letzte Fach vor ihm ist halb zu sehen: So merkt man, dass es dort weitergeht.
    val slides = shelf < 64.dp * 12 + 2.dp * 11
    val slot = if (slides) ((shelf - 114.dp) / 66.dp).toInt().let { (shelf - 18.dp - 2.dp * it) / (it + 1.5f) }.coerceAtLeast(64.dp) else fits.coerceIn(64.dp, 88.dp)
    val round = min(if (low) 64.dp else 70.dp, (shelf - edge * 2 - 50.dp) / 5)
    val tray = (if (low) 72.dp else 92.dp) + if (tv) 12.dp else 0.dp
    val w = with(density) { maxWidth.toPx() }; val h = with(density) { maxHeight.toPx() }
    val stage = remember(w, h) { Stage(Layout(w, h, with(density) { tray.toPx() }, density.density, with(density) { (if (tv) 24.dp else 6.dp).toPx() }), guest) }
    val sky = with(density) { Sky(NEAR_TOP.toPx(), (left + edge + round * 2 + 10.dp + FAR).toPx(), (maxWidth - right - edge - round * 3 - 20.dp - FAR).toPx(), stage.at.base - ROWS * stage.at.ch) }
    val took = remember { Took() }; val icons = remember(slot) { with(density) { Painter(slot.toPx() * .62f, slot.toPx() * .52f) } }

    val clock = rememberClock(play::step)
    // Die eigene Ebene sorgt dafür, dass nur die Bühne neu gezeichnet wird und nicht jedes Mal alle Knöpfe.
    Canvas(Modifier.fillMaxSize().graphicsLayer().field(play, stage, sky, took)) {
        val ahead = clock.value
        drawIntoCanvas {
            stage.draw(it.nativeCanvas, play.life, ahead)
            if (play.phase == Phase.BUILD && (play.hover || play.keys && play.zone == Zone.FIELD)) {
                val goal = if (play.taking) play.target else play.ghost
                if (goal != null) stage.aim(it.nativeCanvas, play.life, goal, play.taking, ahead)
                // Auch wo gerade nichts geht, bleibt der Rahmen sichtbar, und zwar oben auf der Spalte.
                else stage.aim(it.nativeCanvas, play.life, EMPTY_SPOT[play.town.heights[play.col].coerceAtMost(ROWS - 1) * COLS + play.col], true, ahead, claw = false)
                if (play.keys && !play.shelfFound) stage.down(it.nativeCanvas, play.life, play.col, ahead)
            } else if (play.inviting) play.ghost?.let { g -> stage.invite(it.nativeCanvas, play.life, g, ahead) }
        }
    }
    val safe = Modifier.windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal))
    if (play.phase == Phase.BUILD || play.phase == Phase.MENU) {
        TopBar(play, stage, safe.padding(horizontal = edge, vertical = if (tv) 20.dp else 8.dp), round, low, narrow)
        // Auf kleinen Handys passt der Satz nicht mehr zwischen die Knöpfe.
        if (narrow) play.words?.let { Box(safe.align(Alignment.TopCenter).padding(top = 80.dp)) { Words(stage, it, false, true) } }
        // Auch der Streifen neben der Kamera gehört zum Regal: Wer den Greifhaken knapp verfehlt, baut dort nichts.
        Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(tray).shield())
        Column(safe.align(Alignment.BottomCenter), horizontalAlignment = Alignment.CenterHorizontally) {
            if (play.zone == Zone.POTS) Pots(play)
            Tray(play, icons, slot, if (fits < 64.dp) 2.dp else 4.dp, if (slides) 8.dp else 0.dp, tray, if (tv) 12.dp else 0.dp, stage, sky, took)
        }
    }
    when (play.phase) {
        Phase.HELLO -> Hello(play, hint, low, buttons)
        Phase.MENU -> Menu(play, low, icons)
        Phase.NIGHT -> {
            Night(play, edge)
            play.words?.let { Box(safe.align(Alignment.BottomCenter).padding(bottom = edge + 10.dp)) { Words(stage, it, true, low) } }
        }
        Phase.BUILD -> Unit
    }
}

private val EMPTY_SPOT = List(COLS * ROWS) { Piece(-1, Kind.STONE, 0, it % COLS, it / COLS) }

/** Der Finger eines Kindes rollt und rutscht ein wenig: Bis hierher meint er noch dieselbe Stelle. */
private val FAR = 24.dp
/** So weit darf er neben einem Fach im Regal loslassen. */
private val BESIDE = 16.dp
/** So weit muss der Greifhaken gezogen werden, bis er nicht mehr nur angetippt ist. Gleich über dem Regal liegen die Schiffe. */
private val PULLED = 64.dp
/** So weit reicht der Streifen mit den Knöpfen oben hinunter. */
private val NEAR_TOP = 102.dp
/** Zwei Tipps in so vielen Millisekunden sind ein einziger. */
private const val TWICE = 300

/**
 * Oben neben den Knöpfen ist meistens nur Himmel. Wer dort landet, wollte einen Knopf treffen, oft den Pfeil nach einem Versehen, und soll nicht noch einen Stein verlieren.
 * Mit dem Greifhaken gilt das im ganzen Streifen von der Höhe [deep], beim Bauen nur dicht bei den Knöpfen: links bis [left], rechts ab [right]. Über [roofs] steht nie ein Stein.
 * Auf kleinen Bildschirmen reicht ein hoher Turm bis in den Streifen: Wer gleich über ihm aufsetzt, will dort weiterbauen.
 */
private data class Sky(val deep: Float, val left: Float, val right: Float, val roofs: Float) {
    fun missed(play: Play, at: Offset, col: Int, row: Int) = at.y < deep && (play.taking || at.x < left || at.x > right) && (at.y < roofs || if (play.taking) play.town.at(col, row) == null else row > play.town.heights[col] + 1)
}

/** Wann und wo der Finger zuletzt einen Stein weggenommen hat, auch mit dem gezogenen Greifhaken. */
private class Took { var at = -1L; var spot = Offset.Zero }

/**
 * Tippen setzt den Stein, Ziehen zeigt vorher, wo er landet. Es zählt der zuletzt aufgesetzte Finger: Ein ruhender Daumen am Rand stört nicht.
 * Der Greifhaken meint, wo der Finger aufsetzt; erst wer weiter schiebt als [FAR], meint etwas anderes. Ein Doppeltipp nimmt nur einen Stein.
 * Wird der Greifhaken gewählt oder weggelegt, während noch ein Finger daliegt, tut dieser beim Loslassen nichts.
 */
private fun Modifier.field(play: Play, stage: Stage, sky: Sky, took: Took) = semantics { contentDescription = "Hafen" }.pointerInput(play, stage, sky, took) {
    // Ändert sich das Fenster unter dem Finger, bleibt kein Rahmen stehen.
    try { awaitPointerEventScope {
        var active: PointerId? = null; val far = FAR.toPx()
        var start = Offset.Zero; var slid = false; var twice = false; var hook = false
        while (true) for (p in awaitPointerEvent().changes) {
            if (p.pressed && !p.previousPressed) { active = p.id; start = p.position; slid = false; hook = play.taking; twice = hook && took.at >= 0 && p.uptimeMillis - took.at < TWICE && (p.position - took.spot).getDistance() < far }
            if (p.id != active || play.phase != Phase.BUILD) continue
            if ((p.position - start).getDistance() > far) slid = true
            val at = if (play.taking && !slid) start else p.position; val col = stage.at.col(at.x); val row = stage.at.row(at.y)
            val nothing = p.isConsumed && !p.pressed || play.taking != hook || twice && !slid || sky.missed(play, at, col, row)
            if (!p.pressed) active = null
            if (nothing) play.leave()
            else if (p.pressed) { if (col != play.col || !play.hover || play.taking) play.hover(col, row) }
            else { val before = play.town; play.touch(col, row); if (play.taking && play.town !== before) { took.at = p.uptimeMillis; took.spot = p.position } }
        }
    } } finally { play.leave() }
}

// --- Oben ---

@Composable
private fun BoxScope.TopBar(play: Play, stage: Stage, modifier: Modifier, size: Dp, low: Boolean, narrow: Boolean) = BoxWithConstraints(modifier.fillMaxWidth()) {
    // Zwischen den Knöpfen wird die Karte höchstens etwas kleiner; ist es noch enger, hängt sie darunter.
    val beside = maxWidth - size * 5 - 50.dp - size - 8.dp; val below = beside < 176.dp; val card = min(if (low) 200.dp else 236.dp, if (below) maxWidth - size - 8.dp else beside)
    fun ringed(b: Top) = play.keys && play.phase == Phase.BUILD && play.zone == Zone.TOP && play.topAt == b
    @Composable fun Round(b: Top, name: String, on: Boolean = true, draw: DrawScope.() -> Unit) = RoundButton(name, size, ringed(b), on, { play.press(b) }, draw)
    @Composable fun Wish() = play.idea?.takeIf { play.words == null }?.let { idea ->
        Row(Modifier.shield(), verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val shape = RoundedCornerShape(28.dp)
            Canvas(Modifier.size(card, card * if (low) .44f else .475f).shadow(5.dp, shape).background(Color.White, shape).ring(ringed(Top.WISH), shape).tap("Wunsch: ${idea.say}") { play.press(Top.WISH) }) { wish(stage, idea, play.thanks) }
            if (!play.thanks) Round(Top.SKIP, "Wunsch weglegen") { cross() }
        }
    }
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp), Alignment.Top) {
        Row(Modifier.shield(), Arrangement.spacedBy(10.dp)) {
            Round(Top.MOON, "Pause") { moon() }
            Round(Top.SOUND, if (play.sound) "Ton aus" else "Ton an") { speaker(play.sound) }
        }
        Box(Modifier.weight(1f), Alignment.TopCenter) {
            play.words?.takeIf { !narrow }?.let { Words(stage, it, false, low) }; if (!below) Wish()
        }
        Row(Modifier.shield(), Arrangement.spacedBy(10.dp)) {
            Round(Top.UNDO, "Rückgängig", play.undoable) { arrow() }
            Round(Top.IDEA, "Idee") { bubble() }
            Round(Top.KIRO, "Kiro läuft") { drawIntoCanvas { c -> c.nativeCanvas.save(); c.nativeCanvas.translate(this.size.width / 2, this.size.height * 1.06f); stage.kiro(c.nativeCanvas, this.size.height * 1.12f, null, 0f, 100f, true, false, true); c.nativeCanvas.restore() } }
        }
    }
    if (below) Box(Modifier.align(Alignment.TopCenter).padding(top = size + 10.dp)) { Wish() }
}

/** Am Abend sinkt die Sonne ins Wasser, in der Nacht steht der Mond da. */
@Composable
private fun Words(stage: Stage, text: String, night: Boolean, low: Boolean) = Spoken(text, night, low) { if (night) asleep() else sunset(stage) }
private fun DrawScope.sunset(stage: Stage) {
    drawRect(Brush.verticalGradient(listOf(Color(0xFF8A7CC0), Color(0xFFF6A56B), Color(0xFFFFD58A)), 0f, size.height * .66f))
    drawCircle(Amber, size.width * .22f, at(.66f, .62f))
    drawRect(Color(0xFF3E6FA6), at(0f, .66f), Size(size.width, size.height * .34f))
    for ((y, w) in listOf(.73f to .3f, .81f to .2f, .89f to .1f)) drawLine(Color(0xCCFFD58A), at(.66f - w / 2, y), at(.66f + w / 2, y), size.height * .03f, StrokeCap.Round)
    drawIntoCanvas { val c = it.nativeCanvas; val f = stage.face; val s = size.height * .62f / f.bitmap.height; c.save(); c.translate(size.width * .24f, size.height * .97f); c.scale(s, s); c.drawBitmap(f.bitmap, -f.x, -f.y, Paint(Paint.FILTER_BITMAP_FLAG)); c.restore() }
}

/** Der Wunsch als Bild: links, wer ihn hat, rechts, was er sich wünscht. */
private fun DrawScope.wish(stage: Stage, idea: Idea, thanks: Boolean) = drawIntoCanvas { canvas ->
    val c = canvas.nativeCanvas; val t = idea.sample; val paint = Paint(Paint.FILTER_BITMAP_FLAG)
    val p = stage.painter
    val face = stage.face; val fs = size.height * .82f / face.bitmap.height
    c.save(); c.translate(size.width * .17f, size.height * .86f); c.scale(fs, fs); c.drawBitmap(face.bitmap, -face.x, -face.y, paint); c.restore()
    if (thanks) { for (i in 0..2) { c.save(); c.translate(size.width * (.45f + i * .18f), size.height * (.55f - (i % 2) * .12f)); val h = p.heart(size.height * .2f); c.drawBitmap(h.bitmap, -h.x, -h.y, paint); c.restore() }; return@drawIntoCanvas }
    drawRoundRect(Color(0xFFDDF1FA), Offset(size.width * .33f, size.height * .1f), Size(size.width * .62f, size.height * .8f), CornerRadius(size.height * .16f))
    small(p, t, size.width * .64f, size.height * .82f, size.width * .54f, size.height * .68f)
}

/** Steine als kleines Bild, unten in der Mitte auf [x] und [y], höchstens [wide] breit und [high] hoch. */
private fun DrawScope.small(p: Painter, t: Town, x: Float, y: Float, wide: Float, high: Float) = drawIntoCanvas {
    val c = it.nativeCanvas; val paint = Paint(Paint.FILTER_BITMAP_FLAG)
    val l = t.pieces.minOf { it.x }; val r = t.pieces.maxOf { it.x + it.kind.w }
    val tall = t.pieces.maxOf { it.top + if (it.kind == Kind.TOWER) 1f else if (it.kind == Kind.BOAT) .7f else .25f }
    val s = minOf(wide / ((r - l + .2f) * p.cw), high / (tall * p.ch))
    c.save(); c.translate(x - (r - l + .17f) * p.cw * s / 2, y); c.scale(s, s)
    if (t.boats.isNotEmpty() || t.pieces.any { it.kind == Kind.BRIDGE && it.y == 0 }) { paint.color = 0xFF48B2D8.toInt(); c.drawRoundRect(-p.cw * .3f, -p.ch * .14f, (r - l + .3f) * p.cw, p.ch * .16f, p.ch * .1f, p.ch * .1f, paint) }
    for (q in t.pieces.sortedWith(compareBy({ it.y }, { it.x }))) { val b = p.piece(q.kind, q.color, variant(t, q, false)); c.drawBitmap(b.bitmap, (q.x - l) * p.cw - b.x, -q.y * p.ch - b.y, paint) }
    c.restore()
}

// --- Regal ---

@Composable
private fun Tray(play: Play, icons: Painter, slot: Dp, gap: Dp, side: Dp, height: Dp, bottom: Dp, stage: Stage, sky: Sky, took: Took) = Box(
    // Ist der Greifhaken gewählt, schimmert das Regal im Rot seines Rahmens.
    Modifier.fillMaxWidth().height(height).shield().background(Brush.verticalGradient(if (play.taking) listOf(Color(0xFF8A4A5C), Color(0xFF55293F)) else listOf(Color(0xFF263A63), Color(0xFF18243F))), RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp)).padding(bottom = bottom), Alignment.Center) {
    val scroll = rememberScrollState(); val step = with(LocalDensity.current) { (slot + gap).toPx() }
    // Was den Rahmen hat, rückt ins Bild.
    val shown = if (play.keys && !play.full && (play.zone == Zone.TRAY || play.zone == Zone.POTS)) play.trayAt else -1
    LaunchedEffect(shown, step) { if (shown in POT until TAKE) scroll.animateScrollTo((step * (shown + .5f) - scroll.viewportSize / 2).toInt().coerceIn(0, scroll.maxValue)) }
    @Composable fun Slots(part: IntRange) {
        for (i in part) {
            val kind = Kind.entries.getOrNull(i - 1)
            val chosen = if (i == TAKE) play.taking else kind != null && kind == play.kind && !play.taking
            val name = when (i) { POT -> "Farbe"; TAKE -> "Wegnehmen"; else -> kind!!.spoken.removeSuffix(".") }
            val shape = RoundedCornerShape(18.dp)
            Canvas(Modifier.size(slot, min(slot, height - bottom - 8.dp)).clip(shape).background(if (chosen) Color(0xFFFFDF94) else Color(0xFFD3E4F4))
                .ring(play.keys && play.phase == Phase.BUILD && play.zone == Zone.TRAY && play.trayAt == i || play.full && i == TAKE, shape).pull(play, stage, sky, took, i, name, chosen)) {
                when {
                    i == POT -> pot(Color(PALETTE[play.color]))
                    kind == null -> hook()
                    else -> brick(icons, kind, play.color)
                }
            }
        }
    }
    // Der Greifhaken steht immer da, auch wenn das übrige Regal geschoben wird.
    Row(Modifier.padding(end = side), Arrangement.spacedBy(gap), Alignment.CenterVertically) {
        Row(Modifier.weight(1f, false).horizontalScroll(scroll).padding(start = side), Arrangement.spacedBy(gap), Alignment.CenterVertically) { Slots(POT until TAKE) }
        Slots(TAKE..TAKE)
    }
}

/** Antippen wählt aus. Wer den Stein oder den Greifhaken lieber aus dem Regal zieht, darf das auch. */
@Composable
private fun Modifier.pull(play: Play, stage: Stage, sky: Sky, took: Took, slot: Int, name: String, chosen: Boolean): Modifier {
    var origin by remember { mutableStateOf(Offset.Zero) }
    val from by rememberUpdatedState(origin)
    return onGloballyPositioned { origin = it.positionInRoot() }
        .semantics { contentDescription = name; role = Role.Button; selected = chosen; onClick { play.choose(slot); true } }
        .pointerInput(play, stage, sky, took, slot) {
            awaitPointerEventScope {
                var active: PointerId? = null; var out = false; var start = 0f; var first = Offset.Zero
                while (true) for (p in awaitPointerEvent(PointerEventPass.Main).changes) {
                    if (p.pressed && !p.previousPressed && active == null) { active = p.id; out = false; start = from.x; first = p.position }
                    if (p.id != active) continue
                    // Zurück ins Menü, während der Finger noch zieht: Dahinter wird nichts gebaut.
                    if (play.phase != Phase.BUILD) { active = null; continue }
                    val at = from + p.position; val above = at.y < stage.at.h - stage.at.tray - 6
                    // Ein Stein fällt in seine Spalte; der Greifhaken meint genau, was unter dem Finger ist.
                    val col = stage.at.col(at.x); val row = if (slot == TAKE) stage.at.row(at.y) else 0; val missed = slot == TAKE && sky.missed(play, at, col, row)
                    if (p.pressed) {
                        if (above && (out || slot in 1 until TAKE || slot == TAKE && (p.position - first).getDistance() > PULLED.toPx())) { if (!out) { out = true; play.choose(slot) }; if (missed) play.leave() else play.hover(col, row); p.consume() } else if (out) play.leave()
                    } else {
                        active = null
                        val near = BESIDE.toPx(); val top = if (slot == TAKE) PULLED.toPx() else near
                        val inside = p.position.x in -near..size.width + near && p.position.y in -top..size.height + near
                        if (p.isConsumed) { if (out) play.leave() } else if (out && above && !missed) { play.touch(col, row); if (slot == TAKE) { took.at = p.uptimeMillis; took.spot = at } } else if (out) play.leave()
                        // Ist das Regal unter dem Finger mitgegangen, wurde geschoben und nicht gewählt.
                        else if (inside && abs(from.x - start) < 1) play.choose(slot)
                    }
                }
            }
        }
}

@Composable
private fun Pots(play: Play) = BoxWithConstraints(contentAlignment = Alignment.Center) {
    val row = if (maxWidth < 68.dp * COLORS + 6.dp * (COLORS - 1) + 16.dp) COLORS / 2 else COLORS
    Column(Modifier.shield().padding(bottom = 8.dp).shadow(6.dp, RoundedCornerShape(44.dp)).background(Cream, RoundedCornerShape(44.dp)).padding(8.dp), Arrangement.spacedBy(6.dp)) { for (part in (0 until COLORS).chunked(row)) Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { for (i in part) Pot(play, i) } }
}

@Composable
private fun Pot(play: Play, i: Int) {
    Canvas(Modifier.size(68.dp).clip(CircleShape).ring(play.keys && play.color == i, CircleShape).tap("Farbe " + COLOR_NAMES[i].removeSuffix(".")) { play.paint(i) }) {
        val c = Color(PALETTE[i])
        drawCircle(Color(shade(PALETTE[i], .25f)), size.minDimension * .36f); drawCircle(c, size.minDimension * .33f, center - Offset(0f, size.height * .025f)); drawCircle(Color.White.copy(alpha = .5f), size.minDimension * .07f, center - Offset(size.width * .12f, size.height * .15f))
        if (!play.keys && play.color == i) drawCircle(Navy, size.minDimension * .44f, style = Stroke(size.width * .06f))
    }
}

private fun DrawScope.brick(icons: Painter, kind: Kind, color: Int) = drawIntoCanvas {
    val c = it.nativeCanvas; val cw = icons.cw; val ch = icons.ch
    val v = if (kind == Kind.TOWER) 1 else if (kind == Kind.TREE) 0 else 0
    val s = icons.piece(kind, color, v)
    // Breite und Höhe des sichtbaren Teils, damit jeder Stein gleich gross im Fach liegt.
    val left = if (kind == Kind.CRANE) .95f else 0f
    val wide = (if (kind == Kind.CRANE) 2.4f else kind.w + .17f) * cw
    val tall = when (kind) { Kind.TOWER -> 1.95f; Kind.CRANE -> 2.1f; Kind.BOAT -> 1.6f; else -> 1.17f } * ch
    val z = minOf(size.width * .8f / wide, size.height * .76f / tall, 1.05f)
    c.save(); c.translate(size.width / 2 - wide * z / 2 + left * cw * z, size.height / 2 + tall * z / 2); c.scale(z, z)
    c.drawBitmap(s.bitmap, -s.x, -s.y, Paint(Paint.FILTER_BITMAP_FLAG)); c.restore()
}

// --- Ruhige Seiten ---

@Composable
private fun Tiles(play: Play, size: Dp, modifier: Modifier, icons: Painter? = null, row: IntRange = play.tiles.indices) = Row(modifier, Arrangement.spacedBy(if (size > 130.dp) 18.dp else 12.dp), Alignment.CenterVertically) {
    for (i in row) {
        val tile = play.tiles[i]
        val name = when (tile) { Tile.START -> "Los"; Tile.GO_ON -> "Weiterbauen"; Tile.DONE -> "Fertig für heute"; Tile.WAVES -> if (play.waves && play.sound) "Wellen aus" else "Wellen an"; Tile.NEW -> "Neu anfangen"; Tile.OLD -> "Alte Stadt"; Tile.WAKE -> "Weiterbauen"; Tile.CLOSE -> "Tschüss" }
        BigTile(name, size, play.keys && play.tileAt == i, tile == Tile.START, { play.press(tile) }) {
            when (tile) { Tile.START -> start(); Tile.GO_ON -> blocks(); Tile.DONE -> moon(); Tile.WAVES -> waves(play.waves && play.sound); Tile.NEW -> broom(); Tile.OLD -> if (icons != null) play.old?.let { small(icons, it, this.size.width * .5f, this.size.height * .92f, this.size.width * 1.6f, this.size.height * .8f) }; Tile.WAKE -> sun(); Tile.CLOSE -> exit() }
        }
    }
}

@Composable
private fun Menu(play: Play, low: Boolean, icons: Painter) = BoxWithConstraints(Modifier.fillMaxSize().background(Color(0x990F1A33)).pointerInput(Unit) { awaitPointerEventScope { while (true) awaitPointerEvent().changes.forEach { it.consume() } } }, Alignment.Center) {
    val most = if (low) 140.dp else 168.dp; val n = play.tiles.size; val room = maxWidth - 24.dp
    val size = min(most, (room - 18.dp * (n - 1)) / n)
    // Nebeneinander, solange die Wörter noch hineinpassen, sonst in zwei Reihen.
    if (size >= 128.dp) Tiles(play, size, Modifier, icons)
    else {
        // In einem geteilten Bildschirm reichte die untere Reihe bis unter das Radio: Dann rücken beide darüber.
        val rows = play.tiles.indices.chunked((n + 1) / 2); val wanted = min(most, (room - 36.dp) / 3); val radio = LocalRadio.current; val under = radio?.high(false)?.dp ?: 0.dp; val across = wanted * rows[0].size + 18.dp * (rows[0].size - 1)
        val free = radio == null || (maxWidth - across) / 2 >= radio.wide(false).dp + 6.dp || (maxHeight - wanted * 2 - 12.dp) / 2 >= under + 6.dp; val tight = min(wanted, (maxHeight - under - 26.dp) / 2); val lift = !free && tight >= 100.dp
        Column(Modifier.padding(bottom = if (lift) under else 0.dp), verticalArrangement = Arrangement.spacedBy(12.dp), horizontalAlignment = Alignment.CenterHorizontally) { for (part in rows) Tiles(play, if (lift) tight else wanted, Modifier, icons, part.first()..part.last()) }
    }
}

@Composable
private fun Hello(play: Play, hint: String?, low: Boolean, buttons: Boolean) = BoxWithConstraints(Modifier.fillMaxSize()) {
    // Der Name steht auf Klötzen, leicht versetzt wie von Hand hingestellt.
    val s = min(if (low) 52.dp else 66.dp, (maxWidth - 47.dp) / 10); val letters = with(LocalDensity.current) { (s * .6f).toSp() }
    Column(Modifier.align(Alignment.TopCenter).padding(top = if (low) 22.dp else 44.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            "Klotzhafen".forEachIndexed { i, letter ->
                Box(Modifier.offset(y = (if (i % 2 == 0) 0 else 5).dp).size(s).shadow(4.dp, RoundedCornerShape(14.dp)).background(Brush.verticalGradient(listOf(Color(light(PALETTE[TITLE[i]], .18f)), Color(PALETTE[TITLE[i]]))), RoundedCornerShape(14.dp)), Alignment.Center) {
                    Text(letter.toString(), color = if (TITLE[i] == 7 || TITLE[i] == 1) Navy else Color.White, fontSize = letters, fontWeight = FontWeight.Black)
                }
            }
        }
        if (buttons) Box(Modifier.padding(top = if (low) 24.dp else 48.dp)) { Tiles(play, if (low) 116.dp else 150.dp, Modifier) }
    }
    if (hint != null) ParentHint(hint)
}
private val TITLE = intArrayOf(0, 1, 3, 4, 2, 6, 5, 1, 0, 3)

@Composable
private fun BoxScope.Night(play: Play, edge: Dp) = Tiles(play, 128.dp, Modifier.align(Alignment.TopEnd).padding(edge + 6.dp))

// --- Zeichen statt Wörter ---

private fun DrawScope.toy(x: Float, y: Float, w: Float, h: Float, c: Int) { drawRoundRect(Color(shade(PALETTE[c], .3f)), at(x, y), Size(size.width * w, size.height * h), CornerRadius(size.width * .07f)); drawRoundRect(Color(PALETTE[c]), at(x, y), Size(size.width * w, size.height * (h - .05f)), CornerRadius(size.width * .07f)) }
private fun DrawScope.blocks() { toy(.04f, .62f, .44f, .34f, 4); toy(.52f, .62f, .44f, .34f, 1); toy(.28f, .24f, .44f, .34f, 0) }
private fun DrawScope.waves(on: Boolean) { for (i in 0..2) { val p = Path(); val y = .3f + i * .22f; p.moveTo(size.width * .04f, size.height * y); for (k in 0..1) { val x = .04f + k * .46f; p.cubicTo(size.width * (x + .12f), size.height * (y - .16f), size.width * (x + .3f), size.height * (y + .16f), size.width * (x + .46f), size.height * y) }; drawPath(p, if (on) Color(PALETTE[4]) else Color(0xFFB9B4A8), style = ink(.1f)) } }
private fun DrawScope.broom() = rotate(35f) {
    drawLine(Color(WOOD), at(.5f, .02f), at(.5f, .56f), size.width * .1f, StrokeCap.Round); drawPath(way(.34f, .56f, .66f, .56f, .8f, .96f, .2f, .96f, close = true), Amber); drawPath(way(.34f, .56f, .66f, .56f, .8f, .96f, .2f, .96f, close = true), Amber, style = ink(.05f))
    drawLine(Color(PALETTE[0]), at(.32f, .62f), at(.68f, .62f), size.width * .09f, StrokeCap.Round)
}
private fun DrawScope.pot(c: Color) {
    drawRoundRect(Color(0xFFD9DFEA), at(.2f, .4f), Size(size.width * .6f, size.height * .44f), CornerRadius(size.width * .1f)); drawRoundRect(Color(0xFFAEB9CC), at(.62f, .4f), Size(size.width * .18f, size.height * .44f), CornerRadius(size.width * .1f))
    drawOval(Color(0xFFF2F5FA), at(.17f, .28f), Size(size.width * .66f, size.height * .26f)); drawOval(c, at(.22f, .31f), Size(size.width * .56f, size.height * .2f))
    drawRoundRect(c, at(.3f, .42f), Size(size.width * .12f, size.height * .26f), CornerRadius(size.width * .06f)); drawRoundRect(c, at(.4f, .42f), Size(size.width * .1f, size.height * .16f), CornerRadius(size.width * .05f))
    rotate(28f, at(.6f, .3f)) { drawLine(Color(WOOD), at(.62f, .02f), at(.62f, .3f), size.width * .07f, StrokeCap.Round) }
}
private fun DrawScope.hook() {
    val c = Navy
    drawLine(c, at(.5f, .06f), at(.5f, .28f), size.width * .06f); drawPath(way(.26f, .58f, .22f, .42f, .5f, .26f, .78f, .42f, .74f, .58f), c, style = ink(.08f))
    toy(.34f, .56f, .32f, .3f, 0)
}
