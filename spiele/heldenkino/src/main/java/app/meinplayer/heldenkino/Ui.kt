package app.meinplayer.heldenkino

import android.graphics.Bitmap
import android.graphics.Paint
import android.graphics.RectF
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.platform.ViewConfiguration
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.meinplayer.spiel.AMBER
import app.meinplayer.spiel.Baker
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
import app.meinplayer.spiel.more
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
import app.meinplayer.spiel.up
import kotlin.math.sin

private val Navy = Color(NAVY)
private val Amber = Color(AMBER)
private val Cream = Color(CREAM)

@Composable
fun Cinema(play: Play, tv: Boolean, hint: String? = null, buttons: Boolean = true) = BoxWithConstraints(Modifier.fillMaxSize().background(Color(0xFF2B1E40)).windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal)).roomy(tv)) {
    val density = LocalDensity.current; val d = density.density; val w = maxWidth.value; val h = maxHeight.value
    val baker = remember { Baker() }; DisposableEffect(Unit) { onDispose { baker.close() } }
    val radio = LocalRadio.current; val plan = remember(w, h, tv, radio) { Plan(w, h, tv, radio) }
    play.low = plan.flat; play.slim = plan.slim(play); val boxes = plan.boxes(play); val v = plan.view; val view = RectF(v.x * d, v.y * d, v.right * d, v.bottom * d)
    val clock = rememberClock(play::step)

    val room = if (play.menu) Page.HELLO else when (play.page) { Page.HELLO, Page.NIGHT, Page.SHOW -> Page.HELLO; Page.FOYER, Page.HEROES, Page.FILMS -> Page.FOYER; else -> play.page }
    // Unter einer offenen Frage bleibt der Raum, wie er war.
    val still = remember(room, w, h) { RectF() }; if (!play.menu) still.set(view)
    val back = baker.get(listOf("raum", room, w, h, still.toString())) { RoomArt(w * d, h * d, d).paint(room, RectF(still)) }
    Canvas(Modifier.fillMaxSize()) { back?.let { b -> drawIntoCanvas { it.nativeCanvas.drawBitmap(b, 0f, 0f, null) } } }

    when (play.page) {
        Page.HELLO, Page.NIGHT -> Front(play, w * d, h * d, d, baker, clock, if (buttons) 1f else 1.5f)
        // Bei der Frage „Weiter oder fertig?“ fällt der Vorhang, und alle warten davor.
        Page.FOYER -> if (play.menu) Front(play, w * d, h * d, d, baker, clock, if (buttons) 1f else 1.5f)
        Page.WORKSHOP, Page.CARD -> Podium(play, RectF(still), d, w * d, h * d, baker, clock)
        Page.COMIC -> if (!play.menu) Live(play, view, baker, clock)
        Page.POSTER -> Poster(play, RectF(still), d, baker)
        Page.SHOW -> Showing(play, w * d, h * d, d, baker, clock)
        Page.PAINT -> Paper(play, v, d)
        else -> Unit
    }
    if (play.page == Page.SHOW && play.paused) Box(Modifier.fillMaxSize().shield().background(Color(0xAA1D1430)))
    // Im Comic stehen kleine Bilder und runde Knöpfe nahe beieinander: Ein Tipp in die Lücke gilt dem nächsten davon. Am Maltisch bleibt es, wie es war, dort zählt jedes Kästchen.
    val usual = LocalViewConfiguration.current; val wide = remember(usual) { Generous(usual) }
    CompositionLocalProvider(LocalViewConfiguration provides if (play.page == Page.COMIC) wide else usual) { if (buttons) for ((id, box) in boxes) if (id.key != Btn.CELL && !(id.key == Btn.PREVIEW && play.page == Page.COMIC)) key(play.page, id) { Item(play, id, box, d, baker, clock) } }
    // Es wird langsam dunkel, über allem und ohne je einen Knopf zu verdecken.
    Canvas(Modifier.fillMaxSize().graphicsLayer()) { if (play.page != Page.NIGHT && play.ending) { clock.value; drawRect(Color(0xFF141034).copy(alpha = play.dark * .5f)) } }
    // Ein Tipp auf den Satz macht darunter wieder Platz. Vor der Leinwand steht er nie; beim Plakat ist er wieder da.
    play.words?.takeIf { play.page != Page.SHOW }?.let { Box(Modifier.align(if (play.page == Page.NIGHT) Alignment.BottomCenter else Alignment.TopCenter).padding(if (tv) 32.dp else 12.dp).then(if (play.page == Page.NIGHT) Modifier else Modifier.tap("Verstanden") { play.heard() })) { Spoken(it, play.page == Page.NIGHT, plan.low) { if (play.page == Page.NIGHT) asleep() else dusk() } } }
    if (hint != null) ParentHint(hint)
}

/** Neben dem Knopf zählt nur ein Tipp. Ein Daumen, der dort ruht, drückt beim Hochheben nichts. */
private fun Modifier.brief() = pointerInput(Unit) { awaitEachGesture {
    val p = awaitFirstDown(false, PointerEventPass.Initial); if (p.position.x in 0f..size.width.toFloat() && p.position.y in 0f..size.height.toFloat()) return@awaitEachGesture
    do { val e = awaitPointerEvent(PointerEventPass.Initial); val q = e.changes.firstOrNull { it.id == p.id } ?: break; if (q.uptimeMillis - p.uptimeMillis > RESTING) q.consume() } while (q.pressed)
} }
private const val RESTING = 800L

private class Generous(usual: ViewConfiguration) : ViewConfiguration by usual { override val minimumTouchTargetSize = DpSize(100.dp, 100.dp) }

private fun DrawScope.native(paint: (android.graphics.Canvas) -> Unit) = drawIntoCanvas { paint(it.nativeCanvas) }
/** Der Projektor geht bald aus, der Mond kommt. */
private fun DrawScope.dusk() { drawRect(Color(0xFF55407A)); drawCircle(Color(0x44FFE7B0), size.width * .4f); val s = size.width * .15f; drawContext.transform.inset(s, s, s, s); moon(); drawContext.transform.inset(-s, -s, -s, -s) }

// --- Was sich bewegt ---

@Composable
private fun Front(play: Play, w: Float, h: Float, d: Float, baker: Baker, clock: State<Float>, big: Float) {
    val heroes = remember { play.world.heroes.takeLast(3) }
    val theatre = baker.get(listOf("theater", w, h)) { Theatre(w, h, d) }
    val company = baker.get(listOf("truppe", heroes, w, h)) { Company(heroes, if (heroes.isEmpty()) listOf(Guest.HEDGEHOG, Guest.PENGUIN, Guest.MUDDLE, Guest.HEN, Guest.SNAIL, Guest.ROBOT) else (heroes.map { it.pet }.filter { it != Pet.NONE } + listOf(Guest.HEDGEHOG, Guest.PENGUIN, Guest.STAR)).distinct().take(4), minOf(h * .062f, w * .046f) * big) }
    // Unten links steht vielleicht das Radio. Ist es eng, rücken alle gerade so weit nach rechts, dass es niemanden verdeckt.
    val left = (LocalRadio.current?.wide(false) ?: 0f) * d
    Canvas(Modifier.fillMaxSize().graphicsLayer()) { val t = play.tick + clock.value; native { c ->
        val night = play.page == Page.NIGHT; val from = if (night) 0f else left; val wide = if (from == 0f) w * .92f else w * .98f - from; theatre?.curtain(c, 0f); if (night) theatre?.moon(c, play.dark, if (play.calm) 0f else t) else theatre?.sign(c, if (play.calm) 0f else t); val floor = h * .95f
        company?.let { q -> if (q.count > 0) { val x = if (from == 0f) w / 2 else maxOf(w / 2, from + q.wide(wide) / 2); if (heroes.isEmpty()) q.draw(c, x, floor, wide, t, play.calm, night) { i -> if (i % 3 == 1 && !night) armL = 120f + if (play.calm) 0f else 12 * sin(t * .07f) } else q.draw(c, x, floor, wide, t, play.calm, night) { i -> if (i == 0 && !night) armR = 140f + if (play.calm) 0f else 14 * sin(t * .07f) } } }
        if (night) c.drawColor(((play.dark * 105).toInt() shl 24) or 0x120E30)
    } }
}

/** Der Held auf dem Podest. Er schaut das Kind an und freut sich über alles Neue. */
@Composable
private fun Podium(play: Play, v: RectF, d: Float, w: Float, h: Float, baker: Baker, clock: State<Float>) {
    val s = minOf(v.height() * .74f, v.width() * if (play.hero.pet == Pet.NONE) .92f else .80f)
    val stand = remember { Stand() }
    LaunchedEffect(play.hero, s) { val q = play.hero; stand.want(q, s, baker) }
    val foot = remember(v.toString()) { RoomArt(w, h, d).foot(v) }
    Canvas(Modifier.fillMaxSize().graphicsLayer()) { val t = play.tick + clock.value; native { c -> stand.draw(c, play, v.centerX() + if (play.hero.pet == Pet.NONE) 0f else s * .14f, foot, t, clock.value) } }
}
private class Stand {
    private var troupe: Troupe? = null; private var spare: Troupe? = null; private var now: Hero? = null
    private var want: Pair<Hero, Float>? = null; private var busy = false
    private val o = Actor(); private val a = Actor(); private val f = Frame()
    fun want(h: Hero, s: Float, baker: Baker) { want = h to s; next(baker) }
    private fun next(baker: Baker) { val (h, s) = want ?: return; if (busy || h == now && troupe?.u == s / TALL) return; busy = true; val old = spare?.takeIf { it.u == s / TALL }
        baker.bake({ (old ?: Troupe(s / TALL)).also { q -> val c = android.graphics.Canvas(Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888)); q.puppet(h).draw(c, Actor(), 0f, true); if (h.pet != Pet.NONE) q.critter(h.pet).draw(c, Actor(), 0f, true) } }) { spare = troupe; troupe = it; now = h; busy = false; next(baker) } }
    fun draw(c: android.graphics.Canvas, play: Play, x: Float, foot: Float, t: Float, ahead: Float) {
        val q = troupe ?: return; val h = now ?: return; val u = q.u; val m = play.mimeTick + ahead; val fx = q.fx.on(c); val high = (HIGH - GROUND) * u
        o.reset(0f, true); o.armL = 14f; o.armR = 14f; var wide = 1f
        when (play.mime) {
            Mime.IDLE -> if (!play.calm && t % 420 > 300) { val k = ramp(t % 420, 300f, 330f) * (1 - ramp(t % 420, 385f, 418f)); o.armR = 14 + 122 * k + 12 * sin(t * .13f) * k }
            Mime.HOP -> if (!play.calm) { val k = (m / Mime.HOP.ticks).coerceAtMost(1f); o.y = .5f * sin(k * Math.PI.toFloat()); o.squash = if (k > .85f) .06f else 0f; o.armL = 14 + 60 * sin(k * Math.PI.toFloat()); o.armR = o.armL; o.wind = .2f + .5f * sin(k * Math.PI.toFloat()) }
            // Einmal ruhig im Kreis: Dabei sieht man den Umhang von allen Seiten.
            Mime.TWIRL -> { val k = ramp(m, 0f, Mime.TWIRL.ticks.toFloat()); wide = kotlin.math.cos(k * 2 * Math.PI.toFloat()); o.wind = .2f + .7f * sin(k * Math.PI.toFloat()); o.armL = 14 + 40 * sin(k * Math.PI.toFloat()); o.armR = o.armL }
            Mime.POWER -> { val k = ramp(m, 0f, 40f) * (1 - ramp(m, 250f, 300f)); o.armR = 14 + 110 * k; o.armL = 14 + 60 * k; o.wind = .2f + .8f * k; o.y = if (play.calm) 0f else .25f * k; f.flow = k; f.fromX = 1.2f; f.fromY = o.y + 2f; f.toX = 1.9f; f.toY = 3.7f }
            Mime.CHEER -> { val k = ramp(m, 0f, 30f) * (1 - ramp(m, 200f, 240f)); o.armR = 14 + 130 * k; o.armL = 14 + 120 * k; if (!play.calm) o.y = .35f * kotlin.math.abs(sin(m * .08f)) * k }
        }
        c.save(); c.translate(x, foot - high)
        if (h.pet != Pet.NONE) { c.save(); c.translate(-1.68f * u, high); a.reset(0f, true); q.critter(h.pet).draw(c, a, t, play.calm); c.restore() }
        fx.ground(0f, o.y, .75f); c.save(); c.translate(0f, high - o.y * u); c.scale(if (kotlin.math.abs(wide) < .06f) .06f else wide, 1f); q.puppet(h).draw(c, o, t, play.calm); c.restore()
        if (play.mime == Mime.POWER) { // Über dem Kopf ein kleiner Bogen aus der eigenen Kraft, von einer Hand zur anderen.
            f.fromX = 1.35f; f.fromY = o.y + 2.3f; f.toX = -1.35f; f.toY = 2.9f; fx.flow(h.power, f, t); fx.glitter(0f, 3.4f, f.flow * .8f, t) }
        c.restore()
    }
}

/** Das Bild auf dem Tisch, das schon ein bisschen lebt. */
@Composable
private fun Live(play: Play, v: RectF, baker: Baker, clock: State<Float>) {
    if (v.width() < WIDE || v.height() < 9) return
    val film = play.film ?: return; val p = play.shown; val preview = remember(v.width()) { Preview(v.width() / WIDE, baker) }
    LaunchedEffect(film, p, preview) { preview.want(film, p) }
    val sheet = remember(v.width()) { Paint(Paint.FILTER_BITMAP_FLAG) }
    val paper = if (p.deed == null) baker.get(listOf("blatt", p, v.width())) { Tiles(v.width().toInt(), v.height().toInt()).panel(film, p) } else null
    val shape = RoundedCornerShape(14.dp); val d = LocalDensity.current
    Canvas(with(d) { Modifier.offset(v.left.toDp(), v.top.toDp()).size(v.width().toDp(), v.height().toDp()) }.graphicsLayer { clip = true; this.shape = shape }.ring(play.keys && play.focus.key == Btn.PREVIEW, shape).tap("Bild abspielen") { play.tap(Id(Btn.PREVIEW)) }) {
        val now = clock.value
        if (p.deed == null) paper?.let { b -> native { it.drawBitmap(b, 0f, 0f, sheet) } }
        else preview.shown?.let { (f, q) -> if (q.deed != null) native { c -> val t = play.tick + now; val at = play.previewTick + now
            fun rest() = preview.stage.draw(c, f, q, PREVIEW_ACT + still(q.deed, q.mood), PREVIEW_ACT, play.calm, t)
            if (!play.previewing || q != p) rest() else if (at < PREVIEW_END) preview.stage.draw(c, f, q, at, PREVIEW_ACT, play.calm)
            else { rest(); val layer = c.saveLayerAlpha(0f, 0f, size.width, size.height, (255 * (1 - ramp(at, PREVIEW_END, PREVIEW_END + PREVIEW_FADE))).toInt()); preview.stage.draw(c, f, q, at, PREVIEW_ACT, play.calm); c.restoreToCount(layer) } } }
    }
}

@Composable
private fun Poster(play: Play, v: RectF, d: Float, baker: Baker) {
    val f = play.film ?: return; val pw = minOf(v.width() * .74f, v.height() * .66f * 4 / 3); val ph = pw * .75f
    val b = baker.get(listOf("plakat", f, pw)) { Tiles(pw.toInt(), ph.toInt()).reel(f) }
    Canvas(Modifier.fillMaxSize()) { b?.let { q -> val x = v.centerX() - pw / 2; val y = v.centerY() - ph / 2 + v.height() * .04f; drawRoundRect(Color(0x55180F28), Offset(x - 6 * d, y - 2 * d), Size(pw + 24 * d, ph + 24 * d), CornerRadius(20 * d)); drawRoundRect(Cream, Offset(x - 14 * d, y - 14 * d), Size(pw + 28 * d, ph + 28 * d), CornerRadius(20 * d)); drawRoundRect(Amber, Offset(x - 14 * d, y - 14 * d), Size(pw + 28 * d, ph + 28 * d), CornerRadius(20 * d), style = Stroke(5 * d)); native { it.drawBitmap(q, x, y, null) } } }
}

@Composable
private fun Showing(play: Play, w: Float, h: Float, d: Float, baker: Baker, clock: State<Float>) {
    val show = play.show ?: return; val cine = remember(show, w, h) { Cine(show, w, h, d, play.calm, baker) }
    // Beim Zuschauen berührt niemand das Bild; der Bildschirm darf trotzdem nicht ausgehen.
    val screen = LocalView.current; DisposableEffect(play.paused) { screen.keepScreenOn = !play.paused; onDispose { screen.keepScreenOn = false } }
    // Beim Hineinfahren ist das Blatt grösser als die Seite. Neben der Kamera eines Handys bliebe sonst ein Rest davon stehen.
    Canvas(Modifier.fillMaxSize().graphicsLayer(clip = true).tap("Pause") { if (play.rolling) play.pause() }) { val now = clock.value; native { cine.draw(it, show, if (play.paused) 0f else now) } }
}

/** Der Maltisch: Ein Finger malt in einem Zug, die andere Hälfte macht alles spiegelverkehrt mit. */
@Composable
private fun Paper(play: Play, v: Rect4, d: Float) {
    val col = if (play.hero.color >= 7) Color(PALETTE[4]) else Color(PALETTE[play.hero.color])
    Canvas(Modifier.offset(v.x.dp, v.y.dp).size(v.w.dp, v.h.dp).semantics { contentDescription = "Maltisch" }.pointerInput(play) {
        awaitEachGesture {
            fun at(o: Offset) = (o.x / size.width * 2 * HALF).toInt() to (o.y / size.height * LINES).toInt()
            var p = awaitFirstDown()
            // Wer „Dein eigenes Zeichen“ zweimal antippt, malt mit dem zweiten Tipp noch nichts.
            if (!play.settled) return@awaitEachGesture
            var (c, l) = at(p.position); play.stroke(c, l, true)
            while (p.pressed) { p = awaitPointerEvent().changes.firstOrNull { it.id == p.id } ?: break; val from = p.position - p.positionChange()
                // Bei schnellen Zügen fehlen Punkte dazwischen; sie werden aufgefüllt, sonst reisst der Strich.
                for (i in 1..6) { val (c1, l1) = at(from + (p.position - from) * (i / 6f)); if (c1 != c || l1 != l) { c = c1; l = l1; play.stroke(c, l, false) } }; p.consume() }
            play.lift()
        }
    }) {
        val q = size.width / (2 * HALF); drawRoundRect(Color.White, cornerRadius = CornerRadius(12 * d))
        for (l in 0 until LINES) for (c in 0 until 2 * HALF) { val on = play.hero.drawing.painted(c, l); drawRoundRect(if (on) col else if ((c + l) % 2 == 0) Color(0xFFF6F0E6) else Color(0xFFFCF8F0), Offset(c * q + 1.5f * d, l * q + 1.5f * d), Size(q - 3 * d, q - 3 * d), CornerRadius(q * .2f)) }
        for (i in 0..LINES * 2) drawCircle(Color(0xFFD9BFA0), 2 * d, Offset(size.width / 2, size.height * i / (LINES * 2)))
        if (play.keys && play.focus.key == Btn.CELL && !atRadio) { val c = play.focus.n % (2 * HALF); val l = play.focus.n / (2 * HALF); drawRoundRect(Navy, Offset(c * q - d, l * q - d), Size(q + 2 * d, q + 2 * d), CornerRadius(q * .24f), style = Stroke(8 * d)); drawRoundRect(Color(0xFFFFC93C), Offset(c * q - d, l * q - d), Size(q + 2 * d, q + 2 * d), CornerRadius(q * .24f), style = Stroke(5 * d)) }
    }
}

// --- Knöpfe ---

private fun name(play: Play, id: Id) = when (id.key) {
    Btn.START -> "Los"; Btn.MOON -> "Pause"; Btn.HOME -> "Ins Foyer"; Btn.SOUND -> if (play.sound) "Ton aus" else "Ton an"; Btn.UNDO -> "Rückgängig"; Btn.DICE -> "Überraschung"; Btn.DONE -> "Fertig"; Btn.MORE -> "Mehr zeigen"
    Btn.WORKSHOP -> "Heldenwerkstatt"; Btn.FILM -> "Film machen"; Btn.SHELF -> "Meine Filme"; Btn.NEW -> if (play.page == Page.HEROES) "Neuer Held" else if (play.page == Page.FILMS) "Neuer Film" else "Neues Bild"
    Btn.HERO -> play.gallery.getOrNull(id.n)?.called ?: ""; Btn.REEL -> play.reels.getOrNull(id.n)?.title?.up() ?: ""; Btn.EDIT -> "Ändern"; Btn.STAR -> "Film machen"; Btn.AWAY -> "Weglegen"; Btn.WATCH -> "Film anschauen"
    Btn.AREA -> Area.entries[id.n].spoken.removeSuffix("."); Btn.OPTION -> if (play.page == Page.WORKSHOP) play.area.spoken(id.n).removeSuffix(".") else if (play.tab == Tab.CAST) play.gallery.getOrNull(id.n)?.called ?: "" else play.tab.spoken(id.n).removeSuffix(".")
    Btn.COLOR -> "Farbe ${id.n + 1}"; Btn.BRUSH -> "Zeichen malen"; Btn.CELL -> "Feld"; Btn.CLEAR -> "Leeres Blatt"; Btn.PANEL -> "Bild ${id.n + 1}"; Btn.SWAP -> "Bilder tauschen"; Btn.CUT -> "Bild wegnehmen"; Btn.PREVIEW -> "Kraft zeigen"
    Btn.TAB -> Tab.entries[id.n].spoken; Btn.ACTION -> "Film ab"; Btn.GO_ON -> "Weiter"; Btn.STOP -> "Aufhören"; Btn.FINISH -> "Fertig für heute"; Btn.WAKE -> "Weiterspielen"; Btn.CLOSE -> "Tschüss"
}
private fun DrawScope.icon(play: Play, id: Id) = when (id.key) {
    Btn.START, Btn.GO_ON -> start(); Btn.MOON, Btn.FINISH -> moon(); Btn.HOME -> cinema(); Btn.SOUND -> speaker(play.sound); Btn.UNDO -> arrow(); Btn.DICE -> die(); Btn.DONE -> check(); Btn.MORE -> more(); Btn.NEW -> plus()
    Btn.EDIT -> if (play.page == Page.POSTER) comic() else pen(); Btn.STAR, Btn.ACTION, Btn.WATCH -> clapper(); Btn.AWAY -> if (play.page == Page.CARD) suitcase() else crate(); Btn.BRUSH -> pen(); Btn.CLEAR -> sheet(); Btn.SWAP -> trade(); Btn.CUT -> scissors(); Btn.STOP, Btn.CLOSE -> exit(); Btn.WAKE -> sun(); else -> Unit
}
private val ROUND = setOf(Btn.MOON, Btn.HOME, Btn.SOUND, Btn.UNDO, Btn.DONE, Btn.SWAP, Btn.CUT, Btn.CLEAR)
private val WORDED = setOf(Btn.FINISH, Btn.WAKE, Btn.CLOSE, Btn.STOP, Btn.EDIT, Btn.AWAY, Btn.PREVIEW)

@Composable
private fun Item(play: Play, id: Id, r: Rect4, d: Float, baker: Baker, clock: State<Float>) {
    val ringed = play.keys && play.focus == id; val name = name(play, id); val act = { if (play.settled) play.tap(id) }; val place = Modifier.offset(r.x.dp, r.y.dp).size(r.w.dp, r.h.dp).then(if (play.page == Page.COMIC) Modifier.brief() else Modifier)
    val hinted = play.hint == id; val radius = minOf(r.w, r.h, 100f) * .24f
    if (hinted) Glow(r, if (id.key == Btn.DONE) r.w / 2 + 8 else radius + 8, play.calm) { play.tick + clock.value }
    if (id.key in ROUND || id.key == Btn.DICE && play.page == Page.WORKSHOP) return Box(place) { val on = id.key != Btn.UNDO || play.undoable; RoundButton(name, r.w.dp, ringed, on, act) { if (id.key == Btn.SWAP && play.swapping) drawCircle(Amber, size.width * .78f); icon(play, id) } }
    val shape = RoundedCornerShape(radius.dp); val w = (r.w * d).toInt(); val h = (r.h * d).toInt(); val film = play.film
    val main = id.key == Btn.START || id.key == Btn.GO_ON || id.key == Btn.STAR || id.key == Btn.WATCH || id.key == Btn.ACTION
    val chosen = when (id.key) {
        Btn.OPTION -> if (play.page == Page.WORKSHOP) play.area.of(play.hero) == id.n else if (play.tab == Tab.CAST) film?.cast?.any { it.id == play.gallery.getOrNull(id.n)?.id } == true else play.tab.of(play.shown) == id.n
        Btn.AREA -> play.area.ordinal == id.n; Btn.TAB -> play.tab.ordinal == id.n; Btn.PANEL -> play.panel == id.n; Btn.COLOR -> play.area.color(play.hero) == id.n; else -> false
    }
    if (id.key == Btn.COLOR) { val col = when (play.area) { Area.BODY -> SKIN[id.n]; Area.HAIR -> HAIR[id.n]; else -> PALETTE[id.n] }
        return Box(place.semantics { selected = chosen }.tap(name, act), Alignment.Center) { Canvas(Modifier.size(minOf(r.w, r.h).dp).ring(ringed, androidx.compose.foundation.shape.CircleShape)) { val q = size.minDimension; if (chosen) drawCircle(Color.White, q * .49f); drawCircle(Color(shade(col, .3f)), q * .40f); drawCircle(Color(col), q * .37f, center - Offset(0f, q * .03f)); drawCircle(Color.White.copy(alpha = .5f), q * .07f, center - Offset(q * .13f, q * .17f)) } } }
    val bleed = id.key in setOf(Btn.WORKSHOP, Btn.FILM, Btn.SHELF, Btn.REEL, Btn.PANEL) || id.key == Btn.OPTION && play.page == Page.COMIC && play.tab in SCENES
    val picture: Bitmap? = when (id.key) {
        Btn.WORKSHOP, Btn.FILM, Btn.SHELF -> { val last = play.world.hero(play.hero.id) ?: play.world.heroes.lastOrNull(); val f = play.world.films.lastOrNull(); val u = if (id.key == Btn.WORKSHOP) last to null else if (id.key == Btn.FILM) last to f else null; baker.get(listOf(id, u, w, h)) { Tiles(w, h).foyer(id.key, last, f) } }
        Btn.HERO -> play.gallery.getOrNull(id.n)?.let { q -> val hh = h - (30 * d).toInt(); baker.get(listOf("held", q, w, hh)) { Tiles(w, hh).gallery(q) } }
        Btn.REEL -> play.reels.getOrNull(id.n)?.let { q -> baker.get(listOf("film", q, w, h)) { Tiles(w, h).reel(q) } }
        Btn.AREA -> { val s = minOf(w, h); baker.get(listOf(id, s)) { Tiles(s, s).tab(Area.entries[id.n]) } }
        Btn.TAB -> film?.let { f -> val s = minOf(w, h); val t = Tab.entries[id.n]; val p = play.shown; baker.get(listOf(id, s, when (t) { Tab.CAST -> f.lead; Tab.GUEST -> p.guest; Tab.PROP -> p.prop; else -> 0 })) { Tiles(s, s).tab(t, f, p) } }
        Btn.PREVIEW -> { val s = (minOf(w, h) * .56f).toInt(); baker.get(listOf("kraft", play.hero.power, s)) { Tiles(s, s).power(play.hero.power, .95f) } }
        Btn.PANEL -> film?.panels?.getOrNull(id.n)?.let { p -> baker.get(listOf("bild", film.cast, p, w, h)) { Tiles(w, h).panel(film, p) } }
        Btn.OPTION -> if (play.page == Page.WORKSHOP) { val a = play.area; val q = play.hero.let { if (a == Area.NAME) Hero(1) else it.copy(name = 0) }; baker.get(listOf(a, id.n, a.put(q, id.n).let { if (a == Area.PET) it.pet else if (a == Area.POWER) it.power else it }, w, h)) { Tiles(w, h).choice(a, id.n, q) } }
            else if (play.tab == Tab.CAST) play.gallery.getOrNull(id.n)?.let { q -> baker.get(listOf("held", q, w, h)) { Tiles(w, h).gallery(q) } }
            else film?.let { f -> val t = play.tab; val p = play.shown; baker.get(listOf(t, id.n, w, h, when (t) { Tab.PLACE -> p.light; Tab.LIGHT -> p.place; Tab.MOOD -> p.guest; Tab.DEED -> listOf(f.cast, p.copy(deed = null)); else -> 0 })) { Tiles(w, h).choice(t, id.n, f, p) } }
        else -> null
    }
    val ground = if (main) Amber else if (chosen && !bleed) Color(0xFFFFD98A) else if (id.key == Btn.AREA || id.key == Btn.TAB) Color(0xFFEFE3F6) else if (ringed) Color.White else Cream
    Box(place.shadow(if (ringed) 10.dp else 4.dp, shape).background(ground, shape).clip(shape).semantics { selected = chosen }.tap(name, act), Alignment.Center) {
        if (picture != null) {
            if (id.key == Btn.HERO || id.key == Btn.PREVIEW) Column(horizontalAlignment = Alignment.CenterHorizontally) { Canvas(Modifier.size((picture.width / d).dp, (picture.height / d).dp)) { native { it.drawBitmap(picture, 0f, 0f, null) } }; if (id.key == Btn.HERO || r.h >= 90) Label(name, r.w, if (id.key == Btn.HERO) 19f else r.h * .2f) }
            else Canvas(Modifier.fillMaxSize()) { native { it.drawBitmap(picture, (size.width - picture.width) / 2, (size.height - picture.height) / 2, null) } }
        } else if (id.key == Btn.ACTION) Row { val gap = minOf(9f, r.w * .04f); for (k in 0..1) Canvas(Modifier.padding(horizontal = gap.dp).size(minOf(r.h * .62f, r.w * .5f - 2 * gap - 4).coerceAtLeast(0f).dp)) { if (k == 0) clapper() else start() } }
        else if (id.key !in setOf(Btn.HERO, Btn.REEL, Btn.AREA, Btn.TAB, Btn.PANEL, Btn.OPTION, Btn.WORKSHOP, Btn.FILM, Btn.SHELF)) Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Canvas(Modifier.size((minOf(r.w, r.h) * if (id.key in WORDED) .48f else if (id.key == Btn.DICE || id.key == Btn.MORE) .66f else .54f).dp)) { icon(play, id) }
            if (id.key in WORDED && r.h >= 90) Label(name, r.w, r.h * .25f)
        }
        if (id.key == Btn.WORKSHOP || id.key == Btn.FILM || id.key == Btn.SHELF) Text(name, Modifier.align(Alignment.BottomCenter).padding(bottom = 8.dp).background(Cream, RoundedCornerShape(14.dp)).padding(12.dp, 5.dp), Navy, fontSize = letters(name, 15f, r.w - 26, r.h * .2f), fontWeight = FontWeight.Bold, maxLines = 1)
        // Der Rahmen liegt über dem Bild, sonst verschwände er dahinter.
        Box(Modifier.fillMaxSize().then(if (chosen && bleed || id.key == Btn.OPTION && play.page == Page.COMIC && play.tab == Tab.CAST && chosen) Modifier.border(5.dp, Amber, shape) else Modifier).ring(ringed || id.key == Btn.PANEL && play.swapping && play.panel != id.n && !play.keys, shape))
    }
}
/** Auch mit der grössten Schrift bleibt jedes Wort auf seinem Knopf: [wide] und [high] sagen, wie viel Platz es dort hat. */
@Composable private fun letters(text: String, size: Float, wide: Float, high: Float): TextUnit { val ruler = rememberTextMeasurer(); val style = LocalTextStyle.current
    return with(LocalDensity.current) { var it = minOf(size.sp.toPx(), high.dp.toPx()).toSp()
        // Der Abstand zwischen den Buchstaben schrumpft nicht mit, darum wird nachgemessen.
        repeat(3) { _ -> val long = ruler.measure(text, style.merge(TextStyle(fontSize = it, fontWeight = FontWeight.Bold)), softWrap = false, maxLines = 1).size.width; it *= minOf(1f, wide.dp.toPx() * .97f / long.coerceAtLeast(1)) }; it } }
@Composable private fun Label(text: String, wide: Float, high: Float) = Text(text, Modifier.padding(top = 4.dp), Navy, fontSize = letters(text, 14f, wide - 4, high), fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
