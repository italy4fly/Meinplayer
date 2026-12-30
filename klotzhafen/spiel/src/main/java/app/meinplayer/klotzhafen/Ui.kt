package app.meinplayer.klotzhafen

import android.graphics.Paint
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asComposePath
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
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.coerceIn
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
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

@Composable
fun Harbour(play: Play, tv: Boolean, hint: String? = null, buttons: Boolean = true) = BoxWithConstraints(Modifier.fillMaxSize().background(Navy)) {
    val density = LocalDensity.current
    val edge = if (tv) 36.dp else 10.dp
    val low = maxHeight < 420.dp
    val narrow = maxWidth < 700.dp
    val slot = ((maxWidth - (if (low) 0.dp else edge * 2) - 2.dp * 12) / 12 - 2.dp).coerceIn(64.dp, 88.dp)
    val tray = (if (low) 72.dp else 92.dp) + if (tv) 12.dp else 0.dp
    val w = with(density) { maxWidth.toPx() }; val h = with(density) { maxHeight.toPx() }
    val stage = remember(w, h) { Stage(Layout(w, h, with(density) { tray.toPx() }, density.density, with(density) { (if (tv) 24.dp else 6.dp).toPx() })) }
    val icons = remember(slot) { with(density) { Painter(slot.toPx() * .62f, slot.toPx() * .52f) } }

    // Die Uhr des Spiels: feste Schritte, und nur solange das Bild wirklich zu sehen ist.
    var ahead by remember { mutableFloatStateOf(0f) }
    var frame by remember { mutableIntStateOf(0) }
    val owner = LocalLifecycleOwner.current
    LaunchedEffect(play) {
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            var last = 0L; var rest = 0L
            while (true) withFrameNanos { now ->
                if (last != 0L) rest += (now - last).coerceIn(0, 100_000_000)
                last = now
                while (rest >= STEP) { play.step(); rest -= STEP }
                ahead = rest.toFloat() / STEP; frame++
            }
        }
    }
    // Die eigene Ebene sorgt dafür, dass nur die Bühne neu gezeichnet wird und nicht jedes Mal alle Knöpfe.
    Canvas(Modifier.fillMaxSize().graphicsLayer().field(play, stage)) {
        if (frame < 0) return@Canvas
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
        TopBar(play, stage, safe.padding(horizontal = edge, vertical = if (tv) 20.dp else 8.dp), low, narrow)
        // Auf kleinen Handys passt der Satz nicht mehr zwischen die Knöpfe.
        if (narrow) play.words?.let { Box(safe.align(Alignment.TopCenter).padding(top = 80.dp)) { Words(stage, it, false, true) } }
        Column(safe.align(Alignment.BottomCenter), horizontalAlignment = Alignment.CenterHorizontally) {
            if (play.zone == Zone.POTS) Pots(play)
            Tray(play, icons, slot, tray, if (tv) 12.dp else 0.dp, stage)
        }
    }
    when (play.phase) {
        Phase.HELLO -> Hello(play, hint, low, buttons)
        Phase.MENU -> Menu(play, low)
        Phase.NIGHT -> {
            Night(play, edge)
            play.words?.let { Box(safe.align(Alignment.BottomCenter).padding(bottom = edge + 10.dp)) { Words(stage, it, true, low) } }
        }
        Phase.BUILD -> Unit
    }
}

private val EMPTY_SPOT = List(COLS * ROWS) { Piece(-1, Kind.STONE, 0, it % COLS, it / COLS) }

/** Tippen setzt den Stein, Ziehen zeigt vorher, wo er landet. Es zählt der zuletzt aufgesetzte Finger: Ein ruhender Daumen am Rand stört nicht. */
private fun Modifier.field(play: Play, stage: Stage) = semantics { contentDescription = "Hafen" }.pointerInput(play, stage) {
    awaitPointerEventScope {
        var active: PointerId? = null
        while (true) for (p in awaitPointerEvent().changes) {
            val col = stage.at.col(p.position.x); val row = stage.at.row(p.position.y)
            if (p.pressed && !p.previousPressed) active = p.id
            if (p.id != active || play.phase != Phase.BUILD) continue
            if (p.pressed) { if (col != play.col || !play.hover || play.taking) play.hover(col, row) }
            else { active = null; if (p.isConsumed) play.leave() else play.touch(col, row) }
        }
    }
}

/** Ein Tipp knapp daneben, zwischen zwei Knöpfe, darf dahinter nichts bauen. */
private fun Modifier.shield() = pointerInput(Unit) { awaitPointerEventScope { while (true) awaitPointerEvent() } }
private fun Modifier.ring(on: Boolean, shape: androidx.compose.ui.graphics.Shape) = if (on) border(6.dp, Color(0xFFFFC93C), shape).border(9.dp, Navy, shape) else this
private fun Modifier.tap(name: String, act: () -> Unit) = focusProperties { canFocus = false }.clickable(null, null, role = Role.Button, onClick = act).semantics { contentDescription = name }

// --- Oben ---

@Composable
private fun BoxScope.TopBar(play: Play, stage: Stage, modifier: Modifier, low: Boolean, narrow: Boolean) = Row(modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp), Alignment.Top) {
    val size = if (low) 64.dp else 70.dp
    fun ringed(b: Top) = play.keys && play.phase == Phase.BUILD && play.zone == Zone.TOP && play.topAt == b
    @Composable fun Round(b: Top, name: String, on: Boolean = true, draw: DrawScope.() -> Unit) = Box(Modifier.size(size).shadow(5.dp, CircleShape).background(if (ringed(b)) Color.White else Cream, CircleShape).ring(ringed(b), CircleShape).tap(name) { play.press(b) }, Alignment.Center) {
        Canvas(Modifier.size(size * .56f).graphicsLayer { alpha = if (on) 1f else .32f }) { draw() }
    }
    Row(Modifier.shield(), Arrangement.spacedBy(10.dp)) {
        Round(Top.MOON, "Pause") { moon() }
        Round(Top.SOUND, if (play.sound) "Ton aus" else "Ton an") { speaker(play.sound) }
    }
    Box(Modifier.weight(1f), Alignment.TopCenter) {
        play.words?.takeIf { !narrow }?.let { Words(stage, it, false, low) } ?: play.idea?.let { idea ->
            Row(Modifier.shield(), verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val shape = RoundedCornerShape(28.dp)
                Canvas(Modifier.size(if (low) 200.dp else 236.dp, if (low) 88.dp else 112.dp).shadow(5.dp, shape).background(Color.White, shape).ring(ringed(Top.WISH), shape).tap("Wunsch: ${idea.say}") { play.press(Top.WISH) }) { wish(stage, idea, play.thanks) }
                if (!play.thanks) Round(Top.SKIP, "Wunsch weglegen") { cross() }
            }
        }
    }
    Row(Modifier.shield(), Arrangement.spacedBy(10.dp)) {
        Round(Top.UNDO, "Rückgängig", play.undoable) { arrow() }
        Round(Top.IDEA, "Idee") { bubble() }
        Round(Top.KIRO, "Kiro läuft") { drawIntoCanvas { c -> c.nativeCanvas.save(); c.nativeCanvas.translate(this.size.width / 2, this.size.height * 1.06f); stage.kiro(c.nativeCanvas, this.size.height * 1.12f, null, 0f, 100f, true, false, true); c.nativeCanvas.restore() } }
    }
}

/** Ein Satz mit Bild, für alle, die ihn nicht hören: am Abend die Sonne, die ins Wasser sinkt, in der Nacht der Mond. */
@Composable
private fun Words(stage: Stage, text: String, night: Boolean, low: Boolean) {
    val shape = RoundedCornerShape(28.dp)
    // Sehr grosse Schrift machte aus dem Satz sonst eine Wand vor der Stadt.
    val size = with(LocalDensity.current) { (if (low) 17.sp else 20.sp) * minOf(1f, 1.3f / fontScale) }
    Row(Modifier.widthIn(max = 560.dp).shield().shadow(5.dp, shape).background(if (night) Color(0xFF22335C) else Color.White, shape).padding(8.dp).semantics(true) { liveRegion = LiveRegionMode.Polite }, Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
        Canvas(Modifier.size(if (low) 76.dp else 96.dp).clip(RoundedCornerShape(20.dp))) { if (night) asleep() else sunset(stage) }
        Text(text, Modifier.weight(1f, false).padding(end = 14.dp), if (night) Cream else Navy, fontSize = size, lineHeight = size * 1.25f, fontWeight = FontWeight.Bold)
    }
}
private fun DrawScope.asleep() {
    drawRect(Color(0xFF141F3D))
    for ((x, y, r) in listOf(Triple(.2f, .26f, .025f), Triple(.8f, .7f, .03f), Triple(.24f, .74f, .02f), Triple(.52f, .13f, .02f))) drawCircle(Cream, size.width * r, at(x, y))
    val full = Path().apply { addOval(androidx.compose.ui.geometry.Rect(at(.5f, .5f), size.width * .27f)) }
    val cut = Path().apply { addOval(androidx.compose.ui.geometry.Rect(at(.65f, .42f), size.width * .23f)) }
    drawPath(Path.combine(androidx.compose.ui.graphics.PathOperation.Difference, full, cut), Color(0xFFFFE7A8))
}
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
    val l = t.pieces.minOf { it.x }; val r = t.pieces.maxOf { it.x + it.kind.w }
    val tall = t.pieces.maxOf { it.top + if (it.kind == Kind.TOWER) 1f else if (it.kind == Kind.BOAT) .7f else .25f }
    val s = minOf(size.width * .54f / ((r - l + .2f) * p.cw), size.height * .68f / (tall * p.ch))
    c.save(); c.translate(size.width * .64f - (r - l + .17f) * p.cw * s / 2, size.height * .82f); c.scale(s, s)
    if (t.boats.isNotEmpty() || t.pieces.any { it.kind == Kind.BRIDGE && it.y == 0 }) { paint.color = 0xFF48B2D8.toInt(); c.drawRoundRect(-p.cw * .3f, -p.ch * .14f, (r - l + .3f) * p.cw, p.ch * .16f, p.ch * .1f, p.ch * .1f, paint) }
    for (q in t.pieces.sortedWith(compareBy({ it.y }, { it.x }))) { val b = p.piece(q.kind, q.color, variant(t, q, false)); c.drawBitmap(b.bitmap, (q.x - l) * p.cw - b.x, -q.y * p.ch - b.y, paint) }
    c.restore()
}

// --- Regal ---

@Composable
private fun Tray(play: Play, icons: Painter, slot: Dp, height: Dp, bottom: Dp, stage: Stage) = Box(
    Modifier.fillMaxWidth().height(height).shield().background(Brush.verticalGradient(listOf(Color(0xFF263A63), Color(0xFF18243F))), RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp)).padding(bottom = bottom), Alignment.Center) {
    Row(Modifier.horizontalScroll(rememberScrollState()), Arrangement.spacedBy(if (slot == 64.dp) 2.dp else 4.dp), Alignment.CenterVertically) {
        for (i in POT..TAKE) {
            val kind = Kind.entries.getOrNull(i - 1)
            val chosen = if (i == TAKE) play.taking else kind != null && kind == play.kind && !play.taking
            val name = when (i) { POT -> "Farbe"; TAKE -> "Wegnehmen"; else -> kind!!.spoken.removeSuffix(".") }
            val shape = RoundedCornerShape(18.dp)
            Canvas(Modifier.size(slot, min(slot, height - bottom - 8.dp)).clip(shape).background(if (chosen) Color(0xFFFFDF94) else Color(0xFFD3E4F4))
                .ring(play.keys && play.phase == Phase.BUILD && play.zone == Zone.TRAY && play.trayAt == i || play.full && i == TAKE, shape).pull(play, stage, i, name, chosen)) {
                when {
                    i == POT -> pot(Color(PALETTE[play.color]))
                    kind == null -> hook()
                    else -> brick(icons, kind, play.color)
                }
            }
        }
    }
}

/** Antippen wählt aus. Wer den Stein lieber aus dem Regal zieht, darf das auch. */
@Composable
private fun Modifier.pull(play: Play, stage: Stage, slot: Int, name: String, chosen: Boolean): Modifier {
    var origin by remember { mutableStateOf(Offset.Zero) }
    val from by rememberUpdatedState(origin)
    return onGloballyPositioned { origin = it.positionInRoot() }
        .semantics { contentDescription = name; role = Role.Button; selected = chosen; onClick { play.choose(slot); true } }
        .pointerInput(play, stage, slot) {
            awaitPointerEventScope {
                var active: PointerId? = null; var out = false
                while (true) for (p in awaitPointerEvent(PointerEventPass.Main).changes) {
                    if (p.pressed && !p.previousPressed && active == null) { active = p.id; out = false }
                    if (p.id != active) continue
                    val at = from + p.position; val above = at.y < stage.at.h - stage.at.tray - 6
                    if (p.pressed) {
                        if (slot in 1 until TAKE && above) { if (!out) { out = true; play.choose(slot) }; play.hover(stage.at.col(at.x)); p.consume() } else if (out) play.leave()
                    } else {
                        active = null
                        val inside = p.position.x in 0f..size.width.toFloat() && p.position.y in 0f..size.height.toFloat()
                        if (p.isConsumed) { if (out) play.leave() } else if (out && above) play.touch(stage.at.col(at.x), 0) else if (out) play.leave() else if (inside) play.choose(slot)
                    }
                }
            }
        }
}

@Composable
private fun Pots(play: Play) = Row(Modifier.shield().padding(bottom = 8.dp).shadow(6.dp, RoundedCornerShape(44.dp)).background(Cream, RoundedCornerShape(44.dp)).padding(8.dp), Arrangement.spacedBy(6.dp)) {
    for (i in 0 until COLORS) Canvas(Modifier.size(68.dp).clip(CircleShape).ring(play.keys && play.color == i, CircleShape).tap("Farbe " + COLOR_NAMES[i].removeSuffix(".")) { play.paint(i) }) {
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
private fun Tiles(play: Play, size: Dp, modifier: Modifier) = Row(modifier, Arrangement.spacedBy(if (size > 130.dp) 18.dp else 12.dp), Alignment.CenterVertically) {
    play.tiles.forEachIndexed { i, tile ->
        val name = when (tile) { Tile.START -> "Los"; Tile.GO_ON -> "Weiterbauen"; Tile.DONE -> "Fertig für heute"; Tile.WAVES -> if (play.waves) "Wellen aus" else "Wellen an"; Tile.NEW -> "Neu anfangen"; Tile.WAKE -> "Weiterbauen"; Tile.CLOSE -> "Tschüss" }
        val on = play.keys && play.tileAt == i
        val shape = RoundedCornerShape(size * .26f)
        Column(Modifier.width(size).shadow(if (on) 12.dp else 5.dp, shape).background(if (tile == Tile.START) Amber else Cream, shape).ring(on, shape).tap(name) { play.press(tile) }.padding(vertical = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Canvas(Modifier.size(size * .5f)) { when (tile) { Tile.START -> start(); Tile.GO_ON -> blocks(); Tile.DONE -> moon(); Tile.WAVES -> waves(play.waves && play.sound); Tile.NEW -> broom(); Tile.WAKE -> sun(); Tile.CLOSE -> exit() } }
            if (tile != Tile.START) Text(name, Modifier.padding(top = 6.dp), Navy, fontSize = 15.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, maxLines = 1)
        }
    }
}

@Composable
private fun Menu(play: Play, low: Boolean) = Box(Modifier.fillMaxSize().background(Color(0x990F1A33)).pointerInput(Unit) { awaitPointerEventScope { while (true) awaitPointerEvent().changes.forEach { it.consume() } } }, Alignment.Center) {
    Tiles(play, if (low) 140.dp else 168.dp, Modifier)
}

@Composable
private fun Hello(play: Play, hint: String?, low: Boolean, buttons: Boolean) = Box(Modifier.fillMaxSize()) {
    // Der Name steht auf Klötzen, leicht versetzt wie von Hand hingestellt.
    val s = if (low) 52.dp else 66.dp
    Column(Modifier.align(Alignment.TopCenter).padding(top = if (low) 22.dp else 44.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            "Klotzhafen".forEachIndexed { i, letter ->
                Box(Modifier.offset(y = (if (i % 2 == 0) 0 else 5).dp).size(s).shadow(4.dp, RoundedCornerShape(14.dp)).background(Brush.verticalGradient(listOf(Color(light(PALETTE[TITLE[i]], .18f)), Color(PALETTE[TITLE[i]]))), RoundedCornerShape(14.dp)), Alignment.Center) {
                    Text(letter.toString(), color = if (TITLE[i] == 7 || TITLE[i] == 1) Navy else Color.White, fontSize = if (low) 30.sp else 40.sp, fontWeight = FontWeight.Black)
                }
            }
        }
        if (buttons) Box(Modifier.padding(top = if (low) 24.dp else 48.dp)) { Tiles(play, if (low) 116.dp else 150.dp, Modifier) }
    }
    if (hint != null) Text(hint, Modifier.align(Alignment.BottomCenter).padding(16.dp).background(Color(0xDD18243F), RoundedCornerShape(16.dp)).padding(16.dp, 10.dp), Color.White, fontSize = 15.sp, textAlign = TextAlign.Center)
}
private val TITLE = intArrayOf(0, 1, 3, 4, 2, 6, 5, 1, 0, 3)

@Composable
private fun BoxScope.Night(play: Play, edge: Dp) = Tiles(play, 128.dp, Modifier.align(Alignment.TopEnd).padding(edge + 6.dp))

// --- Zeichen statt Wörter ---

private fun DrawScope.ink(w: Float = .09f) = Stroke(size.width * w, cap = StrokeCap.Round, join = StrokeJoin.Round)
private fun DrawScope.at(x: Float, y: Float) = Offset(size.width * x, size.height * y)
private fun DrawScope.way(vararg xy: Float, close: Boolean = false) = Path().apply { moveTo(size.width * xy[0], size.height * xy[1]); for (i in 2 until xy.size step 2) lineTo(size.width * xy[i], size.height * xy[i + 1]); if (close) close() }

private fun DrawScope.moon() {
    val full = Path().apply { addOval(androidx.compose.ui.geometry.Rect(at(.46f, .5f), size.width * .42f)) }
    val cut = Path().apply { addOval(androidx.compose.ui.geometry.Rect(at(.68f, .38f), size.width * .36f)) }
    drawPath(Path.combine(androidx.compose.ui.graphics.PathOperation.Difference, full, cut), Color(0xFF4C5FA8))
    drawCircle(Amber, size.width * .06f, at(.76f, .3f)); drawCircle(Amber, size.width * .04f, at(.92f, .52f))
}
private fun DrawScope.speaker(on: Boolean) {
    drawPath(way(.04f, .36f, .24f, .36f, .5f, .12f, .5f, .88f, .24f, .64f, .04f, .64f, close = true), Navy); drawPath(way(.04f, .36f, .24f, .36f, .5f, .12f, .5f, .88f, .24f, .64f, .04f, .64f, close = true), Navy, style = ink(.06f))
    if (on) for (i in 0..1) drawArc(Navy, -48f, 96f, false, at(.42f - i * .12f, .3f - i * .15f), Size(size.width * (.34f + i * .24f), size.height * (.4f + i * .3f)), style = ink())
    else { drawLine(Color(PALETTE[0]), at(.66f, .36f), at(.94f, .64f), size.width * .1f, StrokeCap.Round); drawLine(Color(PALETTE[0]), at(.94f, .36f), at(.66f, .64f), size.width * .1f, StrokeCap.Round) }
}
private fun DrawScope.cross() { drawLine(Navy, at(.22f, .22f), at(.78f, .78f), size.width * .13f, StrokeCap.Round); drawLine(Navy, at(.78f, .22f), at(.22f, .78f), size.width * .13f, StrokeCap.Round) }
private fun DrawScope.arrow() {
    drawArc(Navy, 180f, 200f, false, at(.2f, .24f), Size(size.width * .66f, size.height * .66f), style = ink(.13f))
    drawPath(way(.0f, .46f, .4f, .46f, .2f, .76f, close = true), Navy); drawPath(way(.0f, .46f, .4f, .46f, .2f, .76f, close = true), Navy, style = ink(.05f))
}
private fun DrawScope.bubble() {
    drawPath(way(.2f, .6f, .16f, .96f, .48f, .72f, close = true), Color(PALETTE[3])); drawRoundRect(Color(PALETTE[3]), at(0f, .06f), Size(size.width, size.height * .7f), CornerRadius(size.width * .26f))
    drawPath(way(.24f, .44f, .5f, .2f, .76f, .44f, close = true), Color.White); drawRect(Color.White, at(.32f, .42f), Size(size.width * .36f, size.height * .22f))
}
private fun DrawScope.start() { val p = way(.26f, .16f, .84f, .5f, .26f, .84f, close = true); drawPath(p, Navy); drawPath(p, Navy, style = ink(.14f)) }
private fun DrawScope.toy(x: Float, y: Float, w: Float, h: Float, c: Int) { drawRoundRect(Color(shade(PALETTE[c], .3f)), at(x, y), Size(size.width * w, size.height * h), CornerRadius(size.width * .07f)); drawRoundRect(Color(PALETTE[c]), at(x, y), Size(size.width * w, size.height * (h - .05f)), CornerRadius(size.width * .07f)) }
private fun DrawScope.blocks() { toy(.04f, .62f, .44f, .34f, 4); toy(.52f, .62f, .44f, .34f, 1); toy(.28f, .24f, .44f, .34f, 0) }
private fun DrawScope.waves(on: Boolean) { for (i in 0..2) { val p = Path(); val y = .3f + i * .22f; p.moveTo(size.width * .04f, size.height * y); for (k in 0..1) { val x = .04f + k * .46f; p.cubicTo(size.width * (x + .12f), size.height * (y - .16f), size.width * (x + .3f), size.height * (y + .16f), size.width * (x + .46f), size.height * y) }; drawPath(p, if (on) Color(PALETTE[4]) else Color(0xFFB9B4A8), style = ink(.1f)) } }
private fun DrawScope.broom() = rotate(35f) {
    drawLine(Color(WOOD), at(.5f, .02f), at(.5f, .56f), size.width * .1f, StrokeCap.Round); drawPath(way(.34f, .56f, .66f, .56f, .8f, .96f, .2f, .96f, close = true), Amber); drawPath(way(.34f, .56f, .66f, .56f, .8f, .96f, .2f, .96f, close = true), Amber, style = ink(.05f))
    drawLine(Color(PALETTE[0]), at(.32f, .62f), at(.68f, .62f), size.width * .09f, StrokeCap.Round)
}
private fun DrawScope.sun() { drawCircle(Amber, size.width * .25f); for (i in 0..7) { val a = i * Math.PI / 4; val v = Offset(cos(a).toFloat(), sin(a).toFloat()); drawLine(Amber, center + v * (size.width * .34f), center + v * (size.width * .46f), size.width * .09f, StrokeCap.Round) } }
private fun DrawScope.exit() {
    drawRoundRect(Color(0xFF4C5FA8), at(.18f, .04f), Size(size.width * .52f, size.height * .92f), CornerRadius(size.width * .1f)); drawCircle(Amber, size.width * .05f, at(.58f, .52f))
    drawLine(Navy, at(.66f, .5f), at(.98f, .5f), size.width * .09f, StrokeCap.Round); drawPath(way(.84f, .34f, 1f, .5f, .84f, .66f), Navy, style = ink(.09f))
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
