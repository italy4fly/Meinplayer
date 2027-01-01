package app.meinplayer.wuerfelwelt

import android.graphics.Bitmap
import android.graphics.Paint
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.meinplayer.spiel.AMBER
import app.meinplayer.spiel.BESIDE
import app.meinplayer.spiel.Baker
import app.meinplayer.spiel.Beside
import app.meinplayer.spiel.CREAM
import app.meinplayer.spiel.Glow
import app.meinplayer.spiel.LocalRadio
import app.meinplayer.spiel.NAVY
import app.meinplayer.spiel.ParentHint
import app.meinplayer.spiel.Rect4
import app.meinplayer.spiel.RoundButton
import app.meinplayer.spiel.Spoken
import app.meinplayer.spiel.arrow
import app.meinplayer.spiel.asleep
import app.meinplayer.spiel.atRadio
import app.meinplayer.spiel.crate
import app.meinplayer.spiel.cross
import app.meinplayer.spiel.exit
import app.meinplayer.spiel.moon
import app.meinplayer.spiel.pen
import app.meinplayer.spiel.rememberClock
import app.meinplayer.spiel.ring
import app.meinplayer.spiel.roomy
import app.meinplayer.spiel.shield
import app.meinplayer.spiel.speaker
import app.meinplayer.spiel.start
import app.meinplayer.spiel.sun
import app.meinplayer.spiel.tap
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

private val Navy = Color(NAVY)
private val Amber = Color(AMBER)
private val Cream = Color(CREAM)

/** Ein Platz für etwas Grosses, das im Hintergrund entsteht. Es gibt davon immer nur eines, und während gemalt wird, zählt nur der neueste Wunsch. */
private class Slot<T : Any>(private val baker: Baker) {
    var now by mutableStateOf<T?>(null); private set
    private var have: Any? = null; private var want: Pair<Any, () -> T>? = null; private var busy = false
    fun want(key: Any, make: () -> T) { want = key to make; next() }
    private fun next() { val (k, make) = want ?: return; if (busy || k == have) return; busy = true; baker.bake(make) { now = it; have = k; busy = false; next() } }
}

@Composable
fun Blocks(play: Play, tv: Boolean, hint: String? = null, buttons: Boolean = true) = BoxWithConstraints(Modifier.fillMaxSize().background(Color(0xFF6CC6DA)).windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal)).roomy(tv)) {
    val d = LocalDensity.current.density; val w = maxWidth.value; val h = maxHeight.value
    val paint = remember { Baker() }; val stage = remember { Stage(paint, play.calm) }; DisposableEffect(Unit) { onDispose { paint.close(); stage.close() } }
    // Die kleinen Bilder im Regal. Bekommt der Bildschirm eine andere Grösse, gehen die alten mit.
    val baker = remember(w, h, d) { Baker() }; val model = remember(w, h, d) { Model() }; DisposableEffect(baker) { onDispose { baker.close() } }
    val radio = LocalRadio.current; val layout = remember(w, h, tv, d, radio) { Layout(w, h, tv, radio).also { play.screen(it, d) } }
    val clock = rememberClock(play::step); val boxes = layout.boxes(play)

    val sea = play.page == Page.HELLO || play.page == Page.WORLD || play.page == Page.NIGHT
    Beside { if (sea) { clock.value; lerp(Color(0xFF6CC6DA), Color(0xFF1E4280), play.dark) } else Color(0xFF74C9DE) }
    when (play.page) {
        Page.HELLO, Page.WORLD, Page.NIGHT -> World(play, stage, layout, tv, d, clock, baker)
        Page.SHOP -> Workshop(play, layout, d, clock)
        else -> Canvas(Modifier.fillMaxSize()) { drawRect(Brush.verticalGradient(listOf(Color(0xFF8FDCE6), Color(0xFF5AB4D8)))) }
    }
    // Knapp neben der Schaufel. Die Kacheln selbst liegen darüber.
    layout.brim(boxes)?.let { r -> Box(Modifier.offset(r.x.dp, r.y.dp).size(r.w.dp, r.h.dp).pointerInput(Unit) { detectTapGestures { if (play.settled) play.tap(Id(Btn.SHOVEL)) } }) }
    // Ein Tipp knapp neben das Radio oder zwischen seine Knöpfe baut darunter nichts.
    if (radio != null && play.page == Page.WORLD && play.quiet && !play.ending) radio.box(h, layout.slim).let { r -> Box(Modifier.offset(0.dp, (r.y - 6).dp).size((r.right + 6).dp, (h - r.y + 6).dp).shield()) }
    if (buttons) key(play.page) {
        // Die Karten einer Seite gehören nur ihr: Wer weitergeht, gibt ihren Speicher wieder frei.
        val cards = remember(w, h, d) { Baker() }; val cardModel = remember(w, h, d) { Model() }; DisposableEffect(cards) { onDispose { cards.close() } }
        if (play.menu || play.large || play.sheet != null) Color(if (play.menu) 0x99142A4A else 0xB3183452).let { veil -> Beside { veil }; Box(Modifier.fillMaxSize().shield().background(veil).then(if (play.large) Modifier.tap("Schliessen") { if (play.settled) play.tap(Id(Btn.MODEL)) } else Modifier)) }
        play.sheet?.let { q -> val r = layout.sheet(q.ask.need); Box(Modifier.offset(r.x.dp, r.y.dp).size(r.w.dp, r.h.dp).shadow(8.dp, RoundedCornerShape(28.dp)).background(Cream, RoundedCornerShape(28.dp))) }
        if (play.keys) layout.sign(play)?.let { r -> Canvas(Modifier.offset(r.x.dp, r.y.dp).size(r.w.dp, r.h.dp).graphicsLayer { clock.value; val k = if (play.tick < play.signEnd && !play.calm) 1.12f + .12f * sin(play.tick * .10f) else 1f; scaleX = k; scaleY = k }.semantics { contentDescription = "Mit der Zurück-Taste zum Regal" }) { backKey() } }
        for ((id, box) in boxes) key(play.menu, id) { Item(play, id, box, d, baker, model, cards, cardModel, clock) }
    }
    // Es wird langsam dunkel, über allem und ohne je einen Knopf zu verdecken.
    Canvas(Modifier.fillMaxSize().graphicsLayer()) { if (play.page != Page.NIGHT && play.page != Page.WORLD && play.ending) { clock.value; drawRect(Color(0xFF141034).copy(alpha = play.dark * .5f)) } }
    if (!sea && play.ending) Beside { clock.value; Color(0xFF141034).copy(alpha = play.dark * .5f) }
    // Ein Tipp auf den Satz macht darunter wieder Platz.
    play.words?.let { Box(Modifier.align(if (play.page == Page.NIGHT) Alignment.BottomCenter else Alignment.TopCenter).padding(if (tv) 32.dp else 12.dp).then(if (play.page == Page.NIGHT) Modifier else Modifier.tap("Verstanden") { play.heard() })) { Spoken(it, play.page == Page.NIGHT, layout.low) { if (play.page == Page.NIGHT) asleep() else dusk() } } }
    if (hint != null) ParentHint(hint, top = true)
}

private fun DrawScope.native(paint: (android.graphics.Canvas) -> Unit) = drawIntoCanvas { paint(it.nativeCanvas) }
/** Bald kommt der Mond. */
private fun DrawScope.dusk() { drawRect(Color(0xFF55407A)); drawCircle(Color(0x44FFE7B0), size.width * .4f); val s = size.width * .15f; drawContext.transform.inset(s, s, s, s); moon(); drawContext.transform.inset(-s, -s, -s, -s) }

// --- Die Welt ---

/** So nah am Rand hält ein Daumen das Gerät, so wenig rückt er dabei, und so lange ruht er, bis er keiner der Finger mehr ist; alles in dp und Millisekunden. Wer nach [ALONE] dort wieder abhebt, ohne sich gerührt zu haben, hat nur gehalten. */
private const val RIM = 24; private const val SLIP = 8; private const val REST = 300L; private const val ALONE = 1500L

@Composable
private fun World(play: Play, stage: Stage, layout: Layout, tv: Boolean, d: Float, clock: State<Float>, baker: Baker) {
    val star = baker.get(listOf("stern", d)) { Tiles.star(26 * d) }; val finger = baker.get(listOf("finger", d, tv)) { Tiles((72 * d).toInt(), (72 * d).toInt()).finger(tv) }
    // Wer die Insel verlässt, braucht ihre Kacheln nicht: Der Speicher gehört dann der Werkstatt und den Karten.
    DisposableEffect(stage) { play.shown = { !stage.stale(play.look) }; onDispose { play.shown = { true }; stage.sleep() } }
    val pen = remember { Paint(Paint.FILTER_BITMAP_FLAG) }
    Canvas(Modifier.fillMaxSize().graphicsLayer().semantics { contentDescription = "Insel" }.pointerInput(Unit) {
        // Ein Finger baut oder schiebt, zwei Finger verschieben und wechseln zwischen nah und fern. War einmal ein zweiter dabei, baut dieser Griff nichts mehr.
        // Ein Daumen, der das Gerät am Rand hält, ist kein Finger: Neben ihm geht alles wie sonst, und wenn er loslässt, geschieht nichts.
        awaitEachGesture {
            val first = awaitFirstDown(); play.down(first.position.x, first.position.y); var many = false; var count = 1; var span = 0f; var cx = 0f; var cy = 0f; var ended = false
            val rim = RIM * d; fun edge(p: Offset) = p.x < rim || p.y < rim || p.x > size.width - rim || p.y > size.height - rim
            // Wo der Daumen ruht, ob er noch ruht, und wer er ist, sobald ein Finger dazukommt. [busy] ist an, solange neben ihm ein Finger aufliegt.
            var rest = first.position; var still = edge(first.position); var thumb: PointerId? = null; var busy = true
            // Seit wann und wo der einzelne Finger aufliegt, der jetzt gilt. Liegt er selbst nur ruhig am Rand, ist er der andere Daumen.
            var from = first.position; var at = first.uptimeMillis; var calm = still
            fun held(now: Long) = calm && now - at > ALONE
            try { while (true) {
                val e = awaitPointerEvent(); var n = 0; var all = 0; var sx = 0f; var sy = 0f; var since = 0L; for (c in e.changes) if (c.pressed) all++
                for (c in e.changes) if (c.id == first.id) {
                    since = c.uptimeMillis - first.uptimeMillis; val slid = hypot(c.position.x - rest.x, c.position.y - rest.y) > SLIP * d
                    // Rückt er weg, während ein Finger aufliegt, gehören beide zusammen und verschieben. Allein sucht er sich nur einen neuen Halt.
                    if (slid) if (thumb != null && !busy) rest = c.position else { still = false; thumb = null }
                    if (still && !many && thumb == null && all == 2 && c.pressed && since > REST) { thumb = c.id; play.cancel(); busy = false }
                }
                for (c in e.changes) if (c.pressed && c.id != thumb) { n++; sx += c.position.x; sy += c.position.y }
                if (thumb != null && n == 0 && all == 1) { if (busy) { if (many || held(e.changes[0].uptimeMillis)) play.cancel() else play.lift() }; busy = false; for (c in e.changes) c.consume(); continue }
                // Hat er lange allein geruht, war auch das kein Tipp. Und nimmt das System den Griff weg, etwa weil jemand vom Rand her zurückwischt, kommt das Abheben schon verbraucht an.
                if (n == 0) { ended = busy && !held(e.changes[0].uptimeMillis) && e.changes.none { it.isConsumed }; break }
                if (!busy) { busy = true; many = false; count = 1; val c = e.changes.first { it.pressed && it.id != thumb }; from = c.position; at = c.uptimeMillis; calm = edge(from); play.down(from.x, from.y) }
                if (n > 1) { sx /= n; sy /= n; var r = 0f; for (c in e.changes) if (c.pressed && c.id != thumb) r += hypot(c.position.x - sx, c.position.y - sy) / n
                    // Kommt ein Finger dazu oder geht einer, springt die Mitte: Dann wird nur neu gemessen.
                    if (n != count) { if (!many) { many = true; play.cancel() }; span = r } else { play.pan(sx - cx, sy - cy); if (r > span * 1.3f + 8 * d) { play.pinch(true); span = r } else if (r < span / 1.3f - 8 * d) { play.pinch(false); span = r } }; cx = sx; cy = sy }
                else if (!many) { val c = e.changes.first { it.pressed && it.id != thumb }; if (hypot(c.position.x - from.x, c.position.y - from.y) > SLIP * d) calm = false; play.move(c.position.x, c.position.y) }
                count = n
                for (c in e.changes) c.consume()
            } } finally { if (ended && !many) play.lift() else play.cancel() }
        }
    }) {
        val part = clock.value; val s = play.scene(part); stage.size(play.port)
        while (play.changes.isNotEmpty()) { val c = play.changes.removeFirst(); stage.edit(c.world, c.edit, c.fly) }
        stage.show(play.world, play.look)
        native { c -> stage.draw(c, play.folk, s); val v = play.look; val t = play.tick + part
            if (play.joy > 0 && star != null) { val k = play.joy / 200f; val x = play.port.screenX(v, play.joyAt); val y = play.port.screenY(v, play.joyAt); val u = play.port.cube(v)
                for (i in 0 until 14) { val a = i * 2.4f; val r = u * (.9f + i % 4 * .45f) * if (play.calm) 1f else 1.35f - k * .5f; val tw = if (play.calm) .7f else .55f + .45f * sin(t * .16f + i * 1.9f); pen.alpha = (255 * tw * (k * 3).coerceAtMost(1f)).toInt(); Tiles.canvas(star, c, x + cos(a) * r, y + sin(a) * r * .8f - u * .2f, .6f + .6f * tw, i * 20f, pen) }; pen.alpha = 255 }
            val at = if (atRadio) -1 else play.pointing; if (at >= 0 && finger != null) { val u = play.port.cube(v); val bob = if (play.calm) 0f else (.5f + .5f * sin(t * .09f)) * u * .22f; val x = play.port.screenX(v, at); val y = play.port.screenY(v, at)
                // Der Finger zeigt von schräg unten auf den Würfel, die Taste steht daneben.
                c.drawBitmap(finger, x + u * .12f + bob * .4f, y + if (play.keys) -u * 1.5f - bob else u * .10f + bob, pen) } }
    }
}

// --- Die Werkstatt ---

@Composable
private fun Workshop(play: Play, l: Layout, d: Float, clock: State<Float>) {
    val baker = remember(l, d) { Baker() }; val model = remember(l, d) { Model() }; DisposableEffect(baker) { onDispose { baker.close() } }
    Canvas(Modifier.fillMaxSize()) { val foot = l.pot.bottom.coerceAtMost(size.height / d) * d - 26 * d; val far = BESIDE * d; val wide = size.width + 2 * far
        drawRect(Brush.verticalGradient(listOf(Color(0xFFFBE6C2), Color(0xFFF2CC98)), 0f, size.height), Offset(-far, 0f), Size(wide, size.height)); val b = 74 * d; var x = -2 * b; while (x < size.width + far) { drawLine(Color(0x22A8703A), Offset(x, 0f), Offset(x, foot), 2 * d); x += b }; drawRect(Brush.verticalGradient(listOf(Color(0xFFB57F50), Color(0xFF8E5F3E)), foot, size.height), Offset(-far, foot), Size(wide, (size.height - foot).coerceAtLeast(0f))); drawRect(Color(0xFFD9A46C), Offset(-far, foot), Size(wide, 8 * d)) }
    val work = play.work; val pick = play.picked; val drops = if (work?.at == Btn.DROP) work.from else listOfNotNull(pick?.takeIf { it in DROPS })
    val busy = work != null
    fun size(r: Rect4) = (r.w * d).toInt().coerceAtLeast(8) to (r.h * d).toInt().coerceAtLeast(8)
    val (w, h) = size(l.saw); val (pw, ph) = size(l.pot)
    val saw = baker.get(listOf("saege", w, h, work?.at == Btn.SAW)) { Tiles(w, h).saw(work?.at == Btn.SAW) }
    val oven = baker.get(listOf("ofen", w, h, work?.at == Btn.OVEN)) { Tiles(w, h).oven(work?.at == Btn.OVEN) }
    val pot = baker.get(listOf("topf", pw, ph)) { Tiles(pw, ph).pot() }; val spoon = remember(pw, ph) { Tiles(pw, ph) }
    val cs = (minOf(l.saw.w, l.saw.h / 1.15f) * .24f * d).toInt().coerceAtLeast(4); val from = work?.from?.firstOrNull()?.takeIf { work.at != Btn.DROP }; val cube = from?.let { baker.get(listOf(it, cs)) { model.cube(it, cs) } }; val out = work?.to?.let { baker.get(listOf(it, cs)) { model.cube(it, cs) } }
    for ((i, r) in listOf(l.saw, l.oven, l.pot).withIndex()) { val b = listOf(saw, oven, pot)[i]
        Box(Modifier.offset(r.x.dp, r.y.dp).size(r.w.dp, r.h.dp).background(Color(0x66FFFFFF), RoundedCornerShape(26.dp)).then(if (i == 2) Modifier.tap("Farbtopf") { play.tap(Id(Btn.POT)) } else Modifier)) { Canvas(Modifier.fillMaxSize().clip(RoundedCornerShape(26.dp))) { b?.let { m -> native { it.drawBitmap(m, 0f, 0f, null); if (i == 2) spoon.stir(it, drops.getOrNull(0), drops.getOrNull(1)) } } } } }
    val pen = remember { Paint(Paint.FILTER_BITMAP_FLAG) }
    Canvas(Modifier.fillMaxSize().graphicsLayer()) {
        val t = play.tick + clock.value; val u = minOf(l.oven.w, l.oven.h / 1.15f) * d * Tiles.HEARTH; val ox = (l.oven.x + l.oven.w / 2) * d - u * .15f; val floor = (l.oven.y + l.oven.h * .90f) * d
        // Im Ofen brennt immer ein kleines Feuer, und ein grosses, solange er arbeitet.
        val big = if (work?.at == Btn.OVEN) 1.45f else .85f; for (i in -1..1) { val k = big * (1f - abs(i) * .25f) * if (play.calm) 1f else 1 + .12f * sin(t * .21f + i * 2f); val r = u * .062f * k; val fx = ox + i * u * .085f; val fy = floor - r; for ((q, c) in FIRE) { drawCircle(c, r * q, Offset(fx, fy)); drawPath(androidx.compose.ui.graphics.Path().apply { moveTo(fx - r * q * .84f, fy - r * q * .5f); lineTo(fx + (if (play.calm) 0f else sin(t * .17f + i) * r * .3f), fy - r * q * 2.3f); lineTo(fx + r * q * .84f, fy - r * q * .5f); close() }, c) } }
        if (busy) { val r = if (work.at == Btn.SAW) l.saw else if (work.at == Btn.OVEN) l.oven else l.pot; val s = minOf(r.w, r.h / 1.15f) * d; val x = (r.x + r.w / 2) * d; val y = r.y * d + r.h * d * if (work.at == Btn.DROP) .40f else if (work.at == Btn.OVEN) .80f else .52f; val k = ((t - work.since) / WORK).coerceIn(0f, 1f)
            native { c ->
                if (cube != null && k < .68f) { val g = (k / .22f).coerceAtMost(1f); val rush = if (play.calm || k < .22f) 0f else sin(t * .9f) * s * .008f; val px = when (work.at) { Btn.SAW -> x - s * .30f + s * .42f * ((k - .2f) / .5f).coerceIn(0f, 1f); else -> x - s * .10f }; pen.alpha = 255; Tiles.canvas(cube, c, px + rush, y - s * .5f * (1 - g) * (1 - g) + if (work.at == Btn.OVEN) s * .02f else 0f, if (work.at == Btn.OVEN) .8f else 1f, 0f, pen) }
                // Fünf Würfel hüpfen heraus.
                if (out != null && k > .62f) for (i in 0 until LOAD) { val f = ((k - .62f - i * .035f) / .24f).coerceIn(0f, 1f); if (f <= 0) continue; val px = x + (i - 2) * s * .19f * f; val py = y + s * .10f * f - sin(f * 3.1416f) * s * .42f; pen.alpha = 255; Tiles.canvas(out, c, px, py, .55f + .35f * f, (1 - f) * (i - 2) * 30f, pen) }
            } }
    }
}
private val FIRE = listOf(1f to Color(0xFFF2803C), .62f to Color(0xFFFFD35A))

// --- Knöpfe ---

private val PLAN_NAMES = mapOf("turm" to "Kleiner Turm", "treppe" to "Treppe", "zaun" to "Bunter Zaun", "tor" to "Tor", "haus" to "Haus", "brunnen" to "Brunnen", "bruecke" to "Brücke", "leuchtturm" to "Leuchtturm", "schiff" to "Schiff", "baumhaus" to "Baumhaus", "katze" to "Katze", "regenbogen" to "Regenbogen", "rakete" to "Rakete", "burg" to "Burg")
private fun named(b: Block?) = b?.spoken?.removeSuffix(".").orEmpty()
private fun name(play: Play, id: Id) = when (id.key) {
    Btn.START -> "Los"; Btn.MOON -> "Pause"; Btn.UNDO -> if (play.page == Page.ISLES) "Insel zurückholen" else "Rückgängig"; Btn.TURN -> "Drehen"; Btn.ZOOM -> if (play.view.zoom == Zoom.FAR) "Näher" else "Ganze Insel"; Btn.PLANS -> "Baupläne"; Btn.SHOP -> "Werkstatt"; Btn.SHOVEL -> "Schaufel"; Btn.DRAWER -> "Andere Schublade"
    Btn.MAT -> named(play.mats.getOrNull(id.n)); Btn.LEAVE -> "Plan verlassen"; Btn.MODEL -> "Vorbild"; Btn.PLACES -> "Zählen"; Btn.MUMPEL -> "Mumpel, überspringen"; Btn.BUNDLE -> "Bündel mit ${play.sheet?.offer?.getOrNull(id.n)}"; Btn.HOME -> "Zurück zur Insel"
    Btn.SAW -> "Säge"; Btn.OVEN -> "Ofen"; Btn.POT -> "Farbtopf"; Btn.DROP -> listOf("Roter Tropfen", "Gelber Tropfen", "Blauer Tropfen")[id.n]; Btn.STUFF -> named(play.stuff.getOrNull(id.n)); Btn.CARD -> "Bauplan " + PLAN_NAMES[PLANS[id.n].id]; Btn.PREV -> "Vorige Pläne"; Btn.NEXT -> "Nächste Pläne"
    Btn.NEW -> "Neue Insel"; Btn.LAND -> listOf("Wieseninsel", "Stille Bucht", "Berginsel")[id.n]; Btn.ISLE -> "Insel ${id.n + 1}"; Btn.AWAY -> "Insel weglegen"; Btn.CELL -> ""
    Btn.GO_ON -> "Weiter"; Btn.ISLES -> "Meine Inseln"; Btn.NIGHT -> if (play.s.night) "Tag" else "Nacht"; Btn.SOUND -> if (play.sound) "Ton aus" else "Ton an"; Btn.FINISH -> "Fertig"; Btn.WAKE -> "Weiterspielen"; Btn.CLOSE -> "Tschüss"
}
private fun DrawScope.icon(play: Play, id: Id) = when (id.key) {
    Btn.START, Btn.GO_ON -> start(); Btn.MOON, Btn.FINISH -> moon(); Btn.UNDO -> arrow(); Btn.TURN -> spin(); Btn.ZOOM -> lens(play.view.zoom != Zoom.FAR); Btn.PLANS -> roll(); Btn.SHOP -> shed(); Btn.SHOVEL -> shovel(); Btn.DRAWER -> drawer(play.drawer); Btn.LEAVE -> cross()
    Btn.HOME -> side(true); Btn.PREV -> side(true); Btn.NEXT -> side(false); Btn.AWAY -> crate(); Btn.ISLES -> isles(); Btn.NIGHT -> if (play.s.night) sun() else lantern(); Btn.SOUND -> speaker(play.sound); Btn.WAKE -> sun(); Btn.CLOSE -> exit(); Btn.DROP -> drop(DROPS[id.n]); else -> Unit
}
private val ROUND = setOf(Btn.MOON, Btn.TURN, Btn.ZOOM, Btn.PLANS, Btn.SHOP, Btn.LEAVE, Btn.HOME, Btn.PREV, Btn.NEXT, Btn.AWAY, Btn.UNDO)
private val WORDED = setOf(Btn.GO_ON, Btn.ISLES, Btn.NIGHT, Btn.SOUND, Btn.FINISH, Btn.WAKE, Btn.CLOSE)

@Composable
private fun Item(play: Play, id: Id, r: Rect4, d: Float, baker: Baker, model: Model, cards: Baker, cardModel: Model, clock: State<Float>) {
    val ringed = play.keys && !atRadio && play.focus == id; val name = name(play, id); val act = { if (play.settled) play.tap(id) }; val place = Modifier.offset(r.x.dp, r.y.dp).size(r.w.dp, r.h.dp)
    val round = id.key in ROUND; val radius = if (round) r.w / 2 else minOf(r.w, r.h, 100f) * .24f; val shape = RoundedCornerShape(radius.dp); val w = (r.w * d).toInt(); val h = (r.h * d).toInt()
    if (play.hint == id) Glow(r, radius + 8, play.calm) { play.tick + clock.value }
    if (round) return Box(place) { RoundButton(name, r.w.dp, ringed, id.key != Btn.UNDO || play.page == Page.ISLES || play.undoable, act) { icon(play, id) } }
    when (id.key) {
        Btn.SHOVEL, Btn.MAT, Btn.DRAWER, Btn.STUFF -> return Tile(play, id, r, name, act, ringed, d, baker, model)
        // Die Station selbst ist schon gemalt; hier liegen nur der Finger und der Rahmen darüber.
        Btn.SAW, Btn.OVEN -> return Box(place.clip(RoundedCornerShape(26.dp)).tap(name, act).ring(ringed, RoundedCornerShape(26.dp)))
        Btn.MUMPEL -> { val s = w; val b = baker.get(listOf("mumpel", s)) { FolkArt(s / 1.35f).mumpel(MumpelAct.POINT).bitmap }; return Box(place.tap(name, act).ring(ringed, RoundedCornerShape(26.dp))) { Canvas(Modifier.fillMaxSize()) { b?.let { m -> native { it.drawBitmap(m, null, android.graphics.RectF((size.width - m.width * size.height / m.height) / 2, 0f, (size.width + m.width * size.height / m.height) / 2, size.height), null) } } } } }
        Btn.PLACES -> { val q = play.sheet ?: return; val rows = (q.ask.need + 4) / 5; val s = ((r.h - 24 - (rows - 1) * 6) / rows); val px = (s * d).toInt(); val b = baker.get(listOf(q.ask.block, px)) { model.cube(q.ask.block, px) }
            return Box(place.tap(name, act).ring(ringed, RoundedCornerShape(20.dp))) { Canvas(Modifier.fillMaxSize().graphicsLayer()) { clock.value; val now = (play.tick - play.counting) / 26
                for (i in 0 until q.ask.need) { val x = (12 + i % 5 * (s + 6)) * d; val y = (12 + i / 5 * (s + 6)) * d; val on = now == i
                    if (on) drawRoundRect(Color(0xFFFFD25E), Offset(x - 3 * d, y - 3 * d), Size((s + 6) * d, (s + 6) * d), CornerRadius(s * .28f * d))
                    if (i < q.got) b?.let { m -> native { c -> c.drawBitmap(m, x, y, null) } } else drawRoundRect(Color(0xFF8D9BC0), Offset(x + 3 * d, y + 3 * d), Size((s - 6) * d, (s - 6) * d), CornerRadius(s * .22f * d), style = Stroke(2.5f * d, pathEffect = PathEffect.dashPathEffect(floatArrayOf(6 * d, 6 * d)))) } } } }
        Btn.MODEL -> { val p = play.plan ?: return; val rot by remember { derivedStateOf { play.view.rot } }; val turn = rot - (play.isle.site?.rot ?: 0) and 3; val slot = remember(cards) { Slot<Bitmap>(cards) }; val layer = play.layer
            LaunchedEffect(slot, p, turn, layer, w, h) { slot.want(listOf(p.id, turn, layer, w, h)) { val q = (w * .06f).toInt(); cardModel.plan(IntArray(p.cells.size) { i -> p.cells[i].let { if ((it and 4095).cz < layer) it and Scene.OPEN.inv() else it } }, turn, w - 2 * q, h - 2 * q, layer) } }
            return Box(place.shadow(if (ringed) 10.dp else 5.dp, shape).background(if (play.large) Cream else Color(0xEEFFF3DC), shape).tap(name, act)) { Canvas(Modifier.fillMaxSize()) { slot.now?.let { m -> val q = w * .06f; native { it.drawBitmap(m, null, android.graphics.RectF(q, q, size.width - q, size.height - q), PICTURE) } } }; Box(Modifier.fillMaxSize().ring(ringed, shape)) } }
        Btn.BUNDLE -> { val q = play.sheet ?: return; val n = q.offer[id.n]; val s = r.w * .29f; val px = (s * d).toInt(); val b = baker.get(listOf(q.ask.block, px)) { model.cube(q.ask.block, px) }
            return Box(place.shadow(if (ringed) 10.dp else 5.dp, shape).background(Cream, shape).ring(ringed, shape).tap(name, act)) { Canvas(Modifier.fillMaxSize()) { b?.let { m -> native { c -> val rows = (n + 2) / 3; for (i in 0 until n) { val count = minOf(3, n - i / 3 * 3); c.drawBitmap(m, size.width / 2 + (i % 3 - count / 2f) * s * d, size.height * .35f + (i / 3 - rows / 2f) * s * d, null) } } } }
                Text("$n", Modifier.align(Alignment.BottomCenter).padding(bottom = (r.h * .06f).dp), Navy, fontSize = with(LocalDensity.current) { (r.h * .24f).dp.toSp() }, lineHeight = with(LocalDensity.current) { (r.h * .28f).dp.toSp() }, fontWeight = FontWeight.Black) } }
        else -> Unit
    }
    // Feiner als so sieht man eine Karte auch auf dem schärfsten Bildschirm nicht.
    val inset = (6 * d).toInt(); val fine = (640f / maxOf(w, h)).coerceAtMost(1f); val pw = ((w - 2 * inset) * fine).toInt(); val ph = ((h - 2 * inset) * fine).toInt()
    val picture: Bitmap? = when (id.key) {
        Btn.CARD -> { val p = PLANS[id.n]; val done = p.id in play.s.done; cards.get(listOf(id, done, w, h)) { Tiles(pw, ph, cardModel).plan(p, done) } }
        Btn.ISLE -> play.s.isles.getOrNull(id.n)?.let { q -> cards.get(listOf(id, q.id, w, h)) { Tiles(pw, ph, cardModel).isle(q.world) } }
        Btn.LAND -> cards.get(listOf(id, w, h)) { Tiles(pw, ph, cardModel).isle(Land.entries[id.n].fresh) }
        else -> null
    }
    val chosen = id.key == Btn.ISLE && play.s.isles.getOrNull(id.n)?.id == play.isle.id || id.key == Btn.DROP && DROPS[id.n].let { it == play.picked || play.work?.at == Btn.DROP && it in play.work!!.from }
    val main = id.key == Btn.START || id.key == Btn.GO_ON
    Box(place.shadow(if (ringed) 10.dp else 4.dp, shape).background(if (main) Amber else if (chosen) Color(0xFFFFD98A) else if (ringed) Color.White else Cream, shape).clip(shape).semantics { selected = chosen }.tap(name, act), Alignment.Center) {
        if (picture != null) Canvas(Modifier.fillMaxSize()) { native { val x = (size.width - picture.width / fine) / 2; val y = (size.height - picture.height / fine) / 2; if (fine == 1f) it.drawBitmap(picture, x, y, null) else it.drawBitmap(picture, null, android.graphics.RectF(x, y, size.width - x, size.height - y), PICTURE) } }
        else if (id.key == Btn.NEW) Canvas(Modifier.size((minOf(r.w, r.h) * .46f).dp)) { fresh() }
        else if (id.key !in setOf(Btn.CARD, Btn.ISLE, Btn.LAND)) Column(horizontalAlignment = Alignment.CenterHorizontally) { Canvas(Modifier.size((minOf(r.w, r.h) * if (id.key in WORDED) .50f else if (id.key == Btn.DROP) .84f else .56f).dp)) { icon(play, id) }; if (id.key in WORDED && r.h >= 90) Text(name, Modifier.padding(top = 4.dp), Navy, fontSize = letters(name, r.w - 8, r.h * .25f), fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis) }
        // Ein Bleistift steckt auf jedem Plan, an dem hier schon gebaut wird.
        if (id.key == Btn.CARD && play.isle.run { listOfNotNull(site) + waiting }.any { it.plan == PLANS[id.n].id }) Canvas(Modifier.align(Alignment.TopEnd).padding(6.dp).size((r.h * .30f).dp)) { pen() }
        Box(Modifier.fillMaxSize().then(if (chosen) Modifier.border(5.dp, Amber, shape) else Modifier).ring(ringed, shape))
    }
}
/** Auch mit der grössten Schrift bleibt jedes Wort auf seinem Knopf: [wide] und [high] sagen, wie viel Platz es dort hat. */
@Composable private fun letters(text: String, wide: Float, high: Float): TextUnit { val ruler = rememberTextMeasurer(); val style = LocalTextStyle.current
    return with(LocalDensity.current) { var it = minOf(14.sp.toPx(), high.dp.toPx()).toSp()
        // Der Abstand zwischen den Buchstaben schrumpft nicht mit, darum wird nachgemessen.
        repeat(3) { _ -> val long = ruler.measure(text, style.merge(TextStyle(fontSize = it, fontWeight = FontWeight.Bold)), softWrap = false, maxLines = 1).size.width; it *= minOf(1f, wide.dp.toPx() * .97f / long.coerceAtLeast(1)) }; it } }
private val PICTURE = Paint(Paint.FILTER_BITMAP_FLAG)

/** Eine Kachel im Regal: Was in der Hand liegt, hebt sich. */
@Composable
private fun Tile(play: Play, id: Id, r: Rect4, name: String, act: () -> Unit, ringed: Boolean, d: Float, baker: Baker, model: Model) {
    val b = if (id.key == Btn.MAT) play.mats.getOrNull(id.n) ?: return else if (id.key == Btn.STUFF) play.stuff.getOrNull(id.n) ?: return else null
    val held = when (id.key) { Btn.SHOVEL -> play.hand == null; Btn.MAT -> play.hand == b; Btn.STUFF -> play.picked == b || play.work?.from?.contains(b) == true; else -> false }
    val shape = RoundedCornerShape((r.w * .24f).dp); val up = if (held) 5f else 0f; val s = (r.w * .80f * d).toInt(); val known = b == null || play.knows(b)
    val picture = b?.let { if (known) baker.get(listOf(it, s)) { model.cube(it, s) } else baker.get(listOf("zu", it, s)) { Tiles(s, s).locked(it, play.source(it), play.drops(it)) } }
    Box(Modifier.offset(r.x.dp, (r.y - up).dp).size(r.w.dp, r.h.dp).shadow(if (ringed || held) 9.dp else 4.dp, shape, clip = false).background(if (held) Color(0xFFFFD98A) else if (!known) Color(0xFFE9E4DC) else Cream, shape).semantics { selected = held }.tap(name, act), Alignment.Center) {
        if (b == null) Canvas(Modifier.size((r.w * .64f).dp)) { if (id.key == Btn.SHOVEL) shovel() else drawer(play.drawer) }
        else Canvas(Modifier.fillMaxSize()) { picture?.let { m -> native { it.drawBitmap(m, (size.width - m.width) / 2, if (id.key == Btn.MAT && play.plan == null && known) 0f else (size.height - m.height) / 2, null) } }; if (!known && b == Block.SPARK) drawContext.run { val q = size * .46f; val o = Offset(size.width * .50f, size.height * .50f); transform.translate(o.x, o.y); val old = this.size; this.size = q; this@Canvas.shovel(); this.size = old; transform.translate(-o.x, -o.y) }
            // Der Vorrat als Striche, je angefangene Fünf einer: Auch wer noch keine Zahlen kennt, sieht, ob es viel ist.
            if (id.key == Btn.MAT && play.plan == null && known) { val n = ((play.s.stock[b] ?: 0) + 4) / 5; for (i in 0 until n) drawRoundRect(Color(0xFFE0A23A), Offset(size.width * (.11f + i * .095f), size.height * .80f), Size(size.width * .055f, size.height * .12f), CornerRadius(size.width * .03f)) } }
        if (id.key == Btn.MAT && play.plan == null && known) Text("${play.s.stock[b]}", Modifier.align(Alignment.BottomEnd).padding(end = (r.w * .13f).dp, bottom = 1.dp), Navy, fontSize = with(LocalDensity.current) { (r.w * .22f).dp.toSp() }, lineHeight = with(LocalDensity.current) { (r.w * .27f).dp.toSp() }, fontWeight = FontWeight.Black)
        if (held) Box(Modifier.fillMaxSize().border(4.dp, Amber, shape))
        // Der Rahmen liegt halb neben der Kachel: Zahl und Striche bleiben lesbar, gerade dort, wo das Kind hinschaut.
        Box(Modifier.requiredSize((r.w + 10).dp, (r.h + 10).dp).ring(ringed, RoundedCornerShape((r.w * .24f + 5).dp)))
    }
}
