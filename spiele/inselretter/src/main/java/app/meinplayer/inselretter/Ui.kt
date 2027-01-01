package app.meinplayer.inselretter

import android.graphics.Bitmap
import android.graphics.Paint as Pen
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.inset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.changedToDown
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.meinplayer.spiel.AMBER
import app.meinplayer.spiel.Baker
import app.meinplayer.spiel.Beside
import app.meinplayer.spiel.CREAM
import app.meinplayer.spiel.Glow
import app.meinplayer.spiel.LocalRadio
import app.meinplayer.spiel.NAVY
import app.meinplayer.spiel.PALETTE
import app.meinplayer.spiel.ParentHint
import app.meinplayer.spiel.Rect4
import app.meinplayer.spiel.RoundButton
import app.meinplayer.spiel.Spoken
import app.meinplayer.spiel.arrow
import app.meinplayer.spiel.asleep
import app.meinplayer.spiel.atRadio
import app.meinplayer.spiel.check
import app.meinplayer.spiel.crate
import app.meinplayer.spiel.die
import app.meinplayer.spiel.exit
import app.meinplayer.spiel.moon
import app.meinplayer.spiel.pen
import app.meinplayer.spiel.plus
import app.meinplayer.spiel.rememberClock
import app.meinplayer.spiel.ring
import app.meinplayer.spiel.roomy
import app.meinplayer.spiel.shade
import app.meinplayer.spiel.shield
import app.meinplayer.spiel.speaker
import app.meinplayer.spiel.start
import app.meinplayer.spiel.sun
import app.meinplayer.spiel.tap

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
/** Alles hinter den Knöpfen: die Insel, die Heimatinsel und die vier Wagen. Der Malkasten bleibt liegen, solange Gegend und Grösse gleich sind. */
private class Scenery(baker: Baker) {
    val stage = Slot<Stage>(baker); val home = Slot<HomeStage>(baker); val cars = Slot<Array<Car?>>(baker)
    @Volatile private var kit: Kit? = null; @Volatile private var yard: Kit? = null
    private fun kit(u: Float, land: Land, isle: Isle) = (kit?.takeIf { it.u == u && it.land == land } ?: Kit(u, land).also { kit = it }).warm(isle)
    fun isle(isle: Isle, f: Field, d: Float, calm: Boolean) = stage.want(isle to f) { val k = kit(f.u * d, isle.land, isle); Stage(k, k.cast(isle), f.x * d, f.y * d, calm) }
    fun crew(land: Land, isle: Isle, f: Field, d: Float, paints: List<Int>) = cars.want(Triple(land, f.u, paints)) { val k = kit(f.u * d, land, isle); Array(Helper.entries.size) { k.car(Helper.entries[it], paints[it]) } }
    fun home(play: Play, l: Layout, d: Float) { val f = l.home; val beasts = play.world.done.sorted().flatMap { MISSIONS[it].isle.friends }.map { it.beast }.distinct(); val paints = play.world.paints
        home.want(listOf(f, beasts, paints)) { val k = yard?.takeIf { it.u == f.u * d } ?: Kit(f.u * d, Land.MEADOW).also { yard = it }; HomeStage(k, l.w * d, l.h * d, f.x * d, f.y * d, play.calm, beasts, Helper.entries.map { k.car(it, paints[it.ordinal]) }, k.art.sea(l.w * d, l.h * d, true)) } }
}

@Composable
fun Islands(play: Play, tv: Boolean, hint: String? = null, buttons: Boolean = true, guest: Guest? = null) = BoxWithConstraints(Modifier.fillMaxSize().background(Color(tint(Land.MEADOW).sea)).windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal)).roomy(tv)) {
    val d = LocalDensity.current.density; val w = maxWidth.value; val h = maxHeight.value
    val baker = remember { Baker() }; DisposableEffect(Unit) { onDispose { baker.close() } }
    val radio = LocalRadio.current; val layout = remember(w, h, tv, radio) { Layout(w, h, tv, radio) }; play.layout = layout; play.slim = layout.slim(play); play.free = play.page == Page.BUILD && layout.free(play)
    val scenery = remember { Scenery(baker) }; val clock = rememberClock(play::step); val boxes = layout.boxes(play)

    val isle = when (play.page) { Page.MAP -> play.isle; Page.CARD, Page.BUILD -> play.own.isle; else -> null }
    val land = isle?.land ?: if (play.page == Page.CHART) MISSIONS[play.onChart.first].isle.land else Land.MEADOW
    val sea = baker.get(listOf("meer", land, w, h)) { IsleArt(minOf(w, h * 1.6f) * d / 10, land).sea(w * d, h * d, true) }
    val smooth = remember { Pen(Pen.FILTER_BITMAP_FLAG) }
    Beside { Color(tint(land).sea) }
    Canvas(Modifier.fillMaxSize()) { sea?.let { b -> native { c -> c.save(); c.scale(2f, 2f); c.drawBitmap(b, 0f, 0f, smooth); c.restore() } } }

    if (play.page == Page.CHART) Route(play, layout, d, baker, clock)
    when (play.page) {
        Page.HELLO, Page.HOME, Page.NIGHT -> { val beasts = play.world.done.size; LaunchedEffect(layout, d, beasts, play.world.paints) { scenery.home(play, layout, d) }
            Canvas(Modifier.fillMaxSize().graphicsLayer()) { val t = play.tick + clock.value; scenery.home.now?.let { s -> native { s.draw(it, t, if (play.page == Page.NIGHT) play.dark else 0f, play.page == Page.NIGHT, guest) } } } }
        Page.MAP, Page.CARD, Page.BUILD -> isle?.let { Island(play, it, layout, d, scenery, clock, guest) }
        else -> Unit
    }
    if (buttons) {
        layout.tray(play)?.let { r -> Box(Modifier.offset(r.x.dp, r.y.dp).size(r.w.dp, r.h.dp).background(Color(0x5510304A), RoundedCornerShape(if (layout.low) 18.dp else 28.dp)).shield()) }
        if (play.page == Page.MAP) Belt(play, layout.strip(play))
        if (play.menu) { Beside { Color(0x99142A4A) }; Box(Modifier.fillMaxSize().shield().background(Color(0x99142A4A))) }
        for ((id, box) in boxes) key(play.page, play.mode, id) { Item(play, id, box, d, baker, clock) }
    }
    // Es wird langsam dunkel, über allem und ohne je einen Knopf zu verdecken.
    Canvas(Modifier.fillMaxSize().graphicsLayer()) { if (play.page != Page.NIGHT && play.ending) { clock.value; drawRect(Color(0xFF141034).copy(alpha = play.dark * .5f)) } }
    if (play.page != Page.NIGHT && play.ending) Beside { clock.value; Color(0xFF141034).copy(alpha = play.dark * .5f) }
    // Ein Tipp auf den Satz macht darunter wieder Platz.
    play.words?.let { Box(Modifier.align(if (play.page == Page.NIGHT) Alignment.BottomCenter else Alignment.TopCenter).padding(if (tv) 32.dp else 12.dp).then(if (play.page == Page.NIGHT) Modifier else Modifier.tap("Verstanden") { play.heard() })) { Spoken(it, play.page == Page.NIGHT, layout.low) { if (play.page == Page.NIGHT) asleep() else dusk() } } }
    if (hint != null) ParentHint(hint)
}

private fun DrawScope.native(paint: (android.graphics.Canvas) -> Unit) = drawIntoCanvas { paint(it.nativeCanvas) }
/** Bald kommt der Mond. */
private fun DrawScope.dusk() { drawRect(Color(0xFF55407A)); drawCircle(Color(0x44FFE7B0), size.width * .4f); val s = size.width * .15f; drawContext.transform.inset(s, s, s, s); moon(); drawContext.transform.inset(-s, -s, -s, -s) }

/** Der Seeweg auf der Karte, und das Inselboot bei der Insel, die als Nächstes dran wäre. Hin darf man überall. */
@Composable
private fun Route(play: Play, layout: Layout, d: Float, baker: Baker, clock: State<Float>) {
    val spots = layout.route(); val s = spots[0].h * .42f; val boat = baker.get(listOf("boot", s)) { Tiles((s * 1.5f * d).toInt(), (s * d).toInt()).boat() }; val at = play.upNext?.minus(play.onChart.first)?.let(spots::getOrNull)
    Canvas(Modifier.fillMaxSize()) { val way = androidx.compose.ui.graphics.Path(); spots.forEachIndexed { i, r -> val x = (r.x + r.w / 2) * d; val y = (r.y + r.h * .55f) * d; if (i == 0) way.moveTo(x, y) else { val b = spots[i - 1]; val bx = (b.x + b.w / 2) * d; val by = (b.y + b.h * .55f) * d; if (r.y > b.y + 1) way.cubicTo(bx + r.w * .1f * d, by + r.h * .75f * d, x, y - r.h * .75f * d, x, y) else way.quadraticTo((bx + x) / 2, by + r.h * (if (i % 2 == 0) .3f else -.3f) * d, x, y) } }
        drawPath(way, Color(0xAAFFFFFF), style = Stroke(5 * d, cap = androidx.compose.ui.graphics.StrokeCap.Round, pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(.1f, 14 * d)))) }
    if (at != null) Canvas(Modifier.offset((at.x - s * .35f).coerceAtLeast(4f).dp, (at.y + at.h - s * .80f).dp).size((s * 1.5f).dp, s.dp).graphicsLayer { translationY = if (play.calm) 0f else kotlin.math.sin((play.tick + clock.value) * .04f) * 2.5f * d }) { boat?.let { b -> native { it.drawBitmap(b, 0f, 0f, null) } } }
}

// --- Die Insel ---

/** So knapp daneben (in dp) gilt beim Wegnehmen noch als getroffen, und so weit darf der Finger dabei rutschen. In einem winzigen Fenster ist es weniger, sonst träfe ein Tipp über ein ganzes Feld hinweg. */
private const val NEAR = 24f

@Composable
private fun Island(play: Play, isle: Isle, layout: Layout, d: Float, scenery: Scenery, clock: State<Float>, guest: Guest?) {
    val f = layout.field(play.page); val paints = play.world.paints
    LaunchedEffect(isle, f, d) { scenery.isle(isle, f, d, play.calm) }
    LaunchedEffect(isle.land, f, d, paints) { scenery.crew(isle.land, isle, f, d, paints) }
    // Während der Fahrt berührt niemand das Bild, der Bildschirm soll trotzdem anbleiben.
    val screen = LocalView.current; val drives = play.page == Page.MAP && play.mode == Mode.DRIVE && !play.menu; DisposableEffect(drives) { screen.keepScreenOn = drives; onDispose { screen.keepScreenOn = false } }
    val trip = play.trip; val crew = if (play.page == Page.MAP && trip != null) trip.crew else remember { listOf(trip?.crew?.firstOrNull() ?: Helper.OTTER) }
    val way = if (play.page == Page.MAP && play.mode == Mode.PLAN) play.way else null; val steps = remember(way) { way?.toIntArray() }
    Canvas(Modifier.fillMaxSize().graphicsLayer().semantics { contentDescription = "Insel" }.pointerInput(play.page, f) {
        // Der Finger zieht den Weg oder malt die Insel; bei schnellen Zügen werden die Felder dazwischen aufgefüllt.
        awaitPointerEventScope { while (true) {
            fun spot(o: Offset) = Offset((o.x / d - f.x) / f.u, (o.y / d - f.y) / (f.u * DEEP))
            fun at(o: Offset): Int { val s = spot(o); val x = kotlin.math.floor(s.x).toInt(); val y = kotlin.math.floor(s.y).toInt(); return if (f.u > 0 && x in 0 until COLS && y in 0 until ROWS) cell(x, y) else -1 }
            fun act(c: Int, first: Boolean) { if (c >= 0 && play.settled) if (play.page == Page.BUILD) play.stroke(c, first) else play.trail(c, first) }
            // Ein Daumen, der neben den Feldern ruht, hält den anderen Finger nicht auf.
            val build = play.page == Page.BUILD; val near = minOf(NEAR, f.u * .75f)
            // Ein Weg darf auch von draussen hereinkommen: Der Wagen steht oft ganz am Rand.
            var p = awaitPointerEvent().changes.firstOrNull { at(it.position) >= 0 && (it.changedToDown() || !build && it.pressed && it.previousPressed && at(it.previousPosition) < 0) } ?: continue
            // Was schon beim Aufsetzen zu früh kam, zählt auch beim Loslassen nicht.
            val live = !build || play.settled; val start = p.position; val outside = p.previousPressed; var last = if (outside) -1 else at(start)
            fun draw(from: Offset) { for (i in 1..6) { val c = at(from + (p.position - from) * (i / 6f)); if (c != last && c >= 0) { last = c; if (live) act(c, false) } } }
            fun meant() = if (build) spot(start).let { play.meant(at(start), it.x, it.y, near / f.u) } else at(start)
            // Was nur knapp verfehlt ist, geht erst beim Loslassen weg: Wer von hier aus malt, verliert nichts.
            val aim = meant(); var begun = outside || aim == last; if (outside) draw(p.previousPosition) else if (begun && live) act(last, true)
            // Beim Bauen ist ein kleines Rutschen noch kein Strich. Wird einer daraus, zählt er ab dem Anfang.
            var drawn = !build; var cut = false
            try {
                while (p.pressed) { p = awaitPointerEvent().changes.firstOrNull { it.id == p.id } ?: break; cut = !p.pressed && p.isConsumed
                    var from = p.position - p.positionChange(); if (!drawn && (p.position - start).getDistance() >= near * d) { drawn = true; from = start; if (!begun) { begun = true; if (live) act(last, true) } }
                    if (drawn) draw(from); p.consume(); if (outside && at(p.position) < 0) break }
                // Nimmt das System den Finger weg oder ist inzwischen ein anderer Pinsel gewählt, geschieht nichts.
                if (live && !begun && !p.pressed && !cut && meant() == aim) act(aim, true)
            } finally { play.lift() }
        } }
    }) {
        val now = clock.value; val t = play.tick + now
        scenery.stage.now?.takeIf { play.page == Page.BUILD || it.cast.isle == isle }?.let { s -> val cars = scenery.cars.now; native { c ->
            if (play.page == Page.MAP) { val beat = play.tour?.beats?.getOrNull(play.beat); val scene = play.scene ?: s.start; val k = if (beat == null) 0f else ((play.beatTick + if (play.menu) 0f else now) / beat.ticks).coerceIn(0f, 1f); val glad = if (play.mode == Mode.JOY) (play.joy / 60f).coerceIn(.25f, 1f) else 0f
                s.crew(crew); s.ground(c, scene, beat, k, t); if (steps != null && steps.size > 1) s.trail(c, steps, Stage.TRAIL[play.trip?.active ?: 0], t)
                if (glad > 0 && guest != null) s.guest(c, guest, scene, t)
                if (cars != null) s.actors(c, scene, crew, cars, beat, k, t, play.mode, play.stopped, glad, play.trip?.active ?: 0); s.gulls(c, size.width, t) }
            else { s.crew(crew); s.ground(c, s.start, null, 0f, t); if (cars != null) s.actors(c, s.start, crew, cars, null, 0f, t, Mode.CREW, null, 0f, 0); play.mend?.let { s.ghost(c, it, t) }; play.calling.let { if (it >= 0 && !play.keys) s.call(c, it, t) }; if (play.page == Page.BUILD && play.keys && !atRadio && play.focus.key == Btn.CELL) s.cursor(c, play.focus.n) }
        } }
    }
}

/** Das Band mit dem Plan. Während der Fahrt hebt sich die Kachel, die gerade gilt. */
@Composable
private fun Belt(play: Play, slots: List<Rect4>) {
    val t = play.trip ?: return; val beat = play.tour?.beats?.getOrNull(play.beat); val who = beat?.who ?: t.active; val plan = t.plans[who]; val past = t.past[who].size; val drives = play.mode == Mode.DRIVE; if (play.mode == Mode.CREW || play.mode == Mode.JOY) return
    val a = slots.first(); val b = slots.last(); val q = 7f; val left = slots.minOf { it.x }; val right = slots.maxOf { it.right }
    Box(Modifier.offset((left - q).dp, (a.y - q).dp).size((right - left + 2 * q).dp, (b.bottom - a.y + 2 * q).dp).background(Color(0x7710304A), RoundedCornerShape(22.dp)))
    for ((i, r) in slots.withIndex()) {
        if (i < plan.size && drives) { val on = beat?.slot == i + past; val lift = if (on) 7 else 0; Canvas(Modifier.offset(r.x.dp, (r.y - lift).dp).size(r.w.dp, r.h.dp)) { if (on) drawRoundRect(Color(0xFFFFE08A), Offset(-5.dp.toPx(), -5.dp.toPx()), Size(size.width + 10.dp.toPx(), size.height + 10.dp.toPx()), CornerRadius(size.width * .26f)); tile(plan[i]) } }
        else if (drives || i >= play.band.size) Canvas(Modifier.offset(r.x.dp, r.y.dp).size(r.w.dp, r.h.dp)) { val s = size.width * .08f; drawRoundRect(Color(0x44FFFFFF), Offset(s, s), Size(size.width - 2 * s, size.height - 2 * s), CornerRadius(size.width * .2f)); if (i == play.band.size && !drives) drawRoundRect(Color(0xBBFFFFFF), Offset(s, s), Size(size.width - 2 * s, size.height - 2 * s), CornerRadius(size.width * .2f), style = Stroke(2.5.dp.toPx())) }
    }
}

// --- Knöpfe ---

private fun name(play: Play, id: Id) = when (id.key) {
    Btn.START -> "Los"; Btn.MOON -> "Pause"; Btn.HOME -> "Zur Heimatinsel"; Btn.SOUND -> if (play.sound) "Ton aus" else "Ton an"; Btn.UNDO -> "Rückgängig"; Btn.SEA -> "Einsätze"; Btn.SHELF -> "Meine Inseln"; Btn.PREV -> "Vorige Seekarte"; Btn.NEXT -> "Nächste Seekarte"
    Btn.MISSION -> "Einsatz ${id.n + 1}: " + MISSIONS[id.n].isle.friends.joinToString(" und ") { it.beast.word.who }; Btn.HELPER -> Helper.entries[id.n].called; Btn.COLOR -> "Andere Farbe"; Btn.CHECK -> "Fertig gewählt"; Btn.CREW -> "Helfer wechseln"
    Btn.ARROW -> listOf("Nach oben", "Nach unten", "Nach links", "Nach rechts")[id.n]; Btn.TAKE -> "Aufladen"; Btn.TIMES -> "Mehrmals"; Btn.ERASE -> "Kachel wegnehmen"; Btn.HINT -> "Hinweis"; Btn.GO -> "Losfahren"; Btn.STOP -> "Anhalten"; Btn.FACE -> "Weg von ${play.trip?.crew?.getOrNull(id.n)?.called}"; Btn.SLOT -> "Kachel ${id.n + 1}"
    Btn.ONWARD -> "Weiter"; Btn.AGAIN -> "Nochmals"; Btn.NEW -> "Neue Insel"; Btn.ISLE -> "Eigene Insel ${id.n + 1}"; Btn.MORE -> "Mehr zeigen"; Btn.PLAY -> "Spielen"; Btn.EDIT -> "Ändern"; Btn.AWAY -> "Weglegen"; Btn.CELL -> "Feld"; Btn.BRUSH -> Paint.entries[id.n].spoken.removeSuffix("."); Btn.DICE -> "Überraschung"; Btn.MEND -> "Weg bauen"
    Btn.GO_ON -> "Weiter"; Btn.FINISH -> "Fertig für heute"; Btn.WAKE -> "Weiterspielen"; Btn.CLOSE -> "Tschüss"
}
private fun DrawScope.icon(play: Play, id: Id) = when (id.key) {
    Btn.START, Btn.GO_ON, Btn.GO, Btn.PLAY -> start(); Btn.MOON, Btn.FINISH -> moon(); Btn.HOME -> tower(); Btn.SOUND -> speaker(play.sound); Btn.UNDO -> arrow(); Btn.PREV -> side(true); Btn.NEXT, Btn.MORE -> side(false)
    Btn.ONWARD -> arrow(Go.RIGHT, Navy); Btn.CHECK, Btn.MEND -> check(); Btn.TAKE -> take(); Btn.TIMES -> times(); Btn.ERASE -> rubber(); Btn.HINT -> bulb(); Btn.STOP -> halt(); Btn.AGAIN -> again(); Btn.NEW -> plus(); Btn.EDIT -> pen(); Btn.AWAY -> crate(); Btn.DICE -> die(); Btn.WAKE -> sun(); Btn.CLOSE -> exit(); else -> Unit
}
private val ROUND = setOf(Btn.MOON, Btn.HOME, Btn.SOUND, Btn.UNDO)
private val WORDED = setOf(Btn.FINISH, Btn.WAKE, Btn.CLOSE, Btn.EDIT, Btn.AWAY, Btn.AGAIN)
private val MAIN = setOf(Btn.START, Btn.GO_ON, Btn.GO, Btn.PLAY, Btn.ONWARD, Btn.CHECK, Btn.MEND)
private val FLOATING = setOf(Btn.MISSION, Btn.ISLE, Btn.NEW)

@Composable
private fun Item(play: Play, id: Id, r: Rect4, d: Float, baker: Baker, clock: State<Float>) {
    val ringed = play.keys && play.focus == id; val name = name(play, id); val act = { if (play.ready(id) || id.key == Btn.ARROW) play.tap(id) }; val place = Modifier.offset(r.x.dp, r.y.dp).size(r.w.dp, r.h.dp)
    val radius = minOf(r.w, r.h, 100f) * .24f; val floats = id.key in FLOATING
    if (play.hint == id && !floats) Glow(r, radius + 8, play.calm) { play.tick + clock.value }
    if (id.key in ROUND) return Box(place) { RoundButton(name, r.w.dp, ringed, id.key != Btn.UNDO || play.undoable, act) { icon(play, id) } }
    val shape = RoundedCornerShape(radius.dp); val w = (r.w * d).toInt(); val h = (r.h * d).toInt(); val trip = play.trip
    if (id.key == Btn.ARROW || id.key == Btn.SLOT || id.key == Btn.TAKE) { val t = if (id.key == Btn.SLOT) play.band.getOrNull(id.n) ?: return else if (id.key == Btn.TAKE) Tile(Go.TAKE) else Tile(Go.entries[id.n]); val pale = id.key == Btn.SLOT && trip != null && id.n >= trip.plans[trip.active].size; val chosen = id.key == Btn.SLOT && play.picked == id.n
        return Box(place.semantics { selected = chosen }.tap(name, act)) { Canvas(Modifier.fillMaxSize()) { tile(t, pale) }; Box(Modifier.fillMaxSize().ring(ringed || chosen, RoundedCornerShape((r.w * .22f).dp))) } }
    if (id.key == Btn.COLOR) { val col = PALETTE[play.world.paints[trip!!.crew[trip.active].ordinal]]; return Box(place.shadow(4.dp, CircleShape).background(Cream, CircleShape).ring(ringed, CircleShape).tap(name, act)) { Canvas(Modifier.fillMaxSize()) { drawCircle(Color(shade(col, .3f)), size.width * .36f); drawCircle(Color(col), size.width * .33f, center - Offset(0f, size.width * .03f)); drawCircle(Color.White.copy(alpha = .5f), size.width * .06f, center - Offset(size.width * .12f, size.width * .15f)) } } }
    val chosen = when (id.key) { Btn.HELPER -> Helper.entries[id.n] in trip!!.crew; Btn.FACE -> trip!!.active == id.n; Btn.BRUSH -> play.brush.ordinal == id.n; else -> false }
    val paints = play.world.paints; val inset = (3 * d).toInt()
    val picture: Bitmap? = when (id.key) {
        Btn.SEA -> baker.get(listOf(id, w, h)) { Tiles(w, h).chart() }
        Btn.SHELF -> { val last = play.gallery.firstOrNull()?.isle ?: SAMPLE; baker.get(listOf(id, last, w, h)) { Tiles(w, h).build(last) } }
        Btn.MISSION -> MISSIONS[id.n].isle.let { q -> val glad = id.n in play.world.done; baker.get(listOf(q, w, h, glad)) { Tiles(w, h).isle(q, glad) } }
        Btn.NEW -> baker.get(listOf(id, w, h)) { Tiles(w, h).isle(FRESH) }
        Btn.ISLE -> play.gallery.getOrNull(id.n)?.isle?.let { q -> baker.get(listOf(q, w, h)) { Tiles(w, h).isle(q) } }
        Btn.HELPER -> { val hh = if (r.h > 104) h - (29 * d).toInt() else h - inset; baker.get(listOf(id, paints[id.n], w, hh)) { Tiles(w, hh).helper(Helper.entries[id.n], paints[id.n]) } }
        Btn.FACE, Btn.CREW -> { val q = trip!!.crew[if (id.key == Btn.FACE) id.n else trip.active]; val s = minOf(w, h) - 2 * inset; baker.get(listOf("kopf", q, s)) { Tiles(s, s).head(q) } }
        Btn.BRUSH -> { val b = Paint.entries[id.n]; baker.get(listOf(id, w, h, play.beast.takeIf { b == Paint.BEAST }, play.own.isle.land)) { Tiles(w, h).brush(b, play.beast, play.own.isle.land) } }
        else -> null
    }
    if (floats) { val done = id.key == Btn.MISSION && id.n in play.world.done; val next = play.hint == id
        return Box(place.tap(name, act)) {
            if (next) Canvas(Modifier.fillMaxSize().graphicsLayer { alpha = if (play.calm) .9f else .8f + .18f * kotlin.math.sin((play.tick + clock.value) * .05f) }) { val b = 5.dp.toPx(); val r = CornerRadius(size.minDimension * .26f); drawRoundRect(Color(0x44FFFFFF), cornerRadius = r); drawRoundRect(Color(0xFFFFE08A), Offset(b / 2, b / 2), Size(size.width - b, size.height - b), r, Stroke(b)) }
            if (ringed) Box(Modifier.fillMaxSize().background(Color(0x55FFFFFF), RoundedCornerShape((r.h * .2f).dp)).ring(true, RoundedCornerShape((r.h * .2f).dp)))
            Canvas(Modifier.fillMaxSize()) { picture?.let { b -> native { it.drawBitmap(b, (size.width - b.width) / 2, (size.height - b.height) / 2, null) } } }
            if (id.key == Btn.NEW) Canvas(Modifier.align(Alignment.Center).size((r.h * .34f).dp)) { drawCircle(Color(0x33203A4A), size.width * .5f, center + Offset(0f, size.width * .05f)); drawCircle(Amber); inset(size.width * .24f) { plus() } }
            if (done) Canvas(Modifier.align(Alignment.TopEnd).padding(end = (r.w * .07f).dp, top = (r.h * .02f).dp).size((r.h * .22f).dp)) { pennant() } } }
    val main = id.key in MAIN; val ground = if (main) Amber else if (chosen) Color(0xFFFFD98A) else if (ringed) Color.White else Cream
    Box(place.shadow(if (ringed) 10.dp else 4.dp, shape).background(ground, shape).clip(shape).semantics { selected = chosen }.tap(name, act), Alignment.Center) {
        if (picture != null) Canvas(Modifier.fillMaxSize()) { native { it.drawBitmap(picture, (size.width - picture.width) / 2, if (id.key == Btn.HELPER) 0f else (size.height - picture.height) / 2, null) } }
        else if (id.key !in setOf(Btn.HELPER, Btn.FACE, Btn.CREW, Btn.BRUSH, Btn.SEA, Btn.SHELF)) Column(horizontalAlignment = Alignment.CenterHorizontally) { Canvas(Modifier.size((minOf(r.w, r.h) * if (id.key in WORDED) .48f else .58f).dp)) { icon(play, id) }; if (id.key in WORDED && r.h >= 90) Label(name) }
        if (id.key == Btn.HELPER && r.h > 104) Box(Modifier.align(Alignment.BottomCenter).padding(bottom = 10.dp)) { Label(name) }
        if (id.key == Btn.SEA || id.key == Btn.SHELF) Text(name, Modifier.align(Alignment.BottomCenter).padding(bottom = 7.dp).background(Cream, RoundedCornerShape(14.dp)).padding(12.dp, 4.dp), Navy, fontSize = 15.sp, fontWeight = FontWeight.Bold, maxLines = 1)
        // Der Rahmen liegt über dem Bild, sonst verschwände er dahinter.
        Box(Modifier.fillMaxSize().then(if (chosen) Modifier.border(5.dp, Amber, shape) else Modifier).ring(ringed, shape))
    }
}
/** Diese Insel steht auf dem Bild, solange es noch keine eigene gibt. */
private val SAMPLE = Isle.draw(Land.LAGOON, """
    ..##....
    .S##.##.
    .###==#.
    ..T#.#H.
    ........""", Friend(Beast.SEAL, cell(5, 1)))
@Composable private fun Label(text: String) = Text(text, Modifier, Navy, fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
