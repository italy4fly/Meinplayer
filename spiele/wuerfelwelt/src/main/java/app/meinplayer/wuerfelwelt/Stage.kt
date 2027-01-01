package app.meinplayer.wuerfelwelt

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LightingColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import app.meinplayer.spiel.Baker
import app.meinplayer.spiel.Brush
import app.meinplayer.spiel.Sprite
import app.meinplayer.spiel.WHITE
import app.meinplayer.spiel.alpha
import app.meinplayer.spiel.light
import app.meinplayer.spiel.mix
import app.meinplayer.spiel.shade
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt

/** Wie viel ein Plan zeigt: farbige Geister, nur Umrisse, oder nur den Rahmen der Schicht. */
enum class Help { COLOR, OUTLINE, FRAME }

/** Was ausser der Welt zu sehen ist. Es gibt ein Exemplar, das vor jedem Bild neu gefüllt wird. */
class Scene {
    /** Läuft immer weiter, 60 je Sekunde. */
    var t = 0f
    /** 0 ist Tag, 1 ist Nacht. */
    var dark = 0f
    /** Hierhin käme der Würfel aus [hand]; steht dort schon einer, wird er getauscht. */
    var ghost = -1; var hand = Block.AIR
    /** Diesen Würfel meint die Schaufel. */
    var lift = -1
    /** Der Rahmen der Fernbedienung. */
    var cursor = -1
    var sleep = false
    /** Die Plätze der Schicht: Zelle, Material ab Bit 12, offenes Feld in Bit 20, schon richtig besetzt in Bit 21 (zählt nur noch für den Rahmen der Schicht), trotz Umriss mit Farbe in Bit 22. */
    val want = IntArray(256); var wants = 0; var help = Help.COLOR
    /** Zeigt bei allem, was in dieser Schicht aus der Reihe fällt, auch das Material: Den Schatz in der Burg fände sonst niemand heraus. */
    fun showOdd() { val n = IntArray(Block.ALL.size); for (i in 0 until wants) n[want[i] shr 12 and 255]++; var most = 0; for (i in n.indices) if (n[i] > n[most]) most = i; for (i in 0 until wants) if (want[i] and OPEN == 0 && want[i] shr 12 and 255 != most) want[i] = want[i] or SHOWN }
    /** Dieser Platz leuchtet stärker. */
    var next = -1
    /** Das Kind zeigt selbst irgendwohin: Dann gibt es nur seinen Rahmen, zwei gleiche verwirren. */
    val aimed get() = ghost >= 0 || lift >= 0 || cursor >= 0
    companion object { const val OPEN = 1 shl 20; const val DONE = 1 shl 21; const val SHOWN = 1 shl 22; fun want(cell: Int, b: Block, open: Boolean = false, done: Boolean = false) = cell or (b.ordinal shl 12) or (if (open) OPEN else 0) or if (done) DONE else 0 }
}

/** Das ganze Bild: Meer, Insel, wer darauf lebt, was gerade fliegt und wohin das Kind zeigt. Beim Zeichnen wird nur Fertiges hingestellt und nichts angelegt. */
class Stage(private val baker: Baker, private val calm: Boolean) {
    private var port: Port? = null; private var view = View(); private var sight: Sight? = null
    private val mosaic = Mosaic(baker); private val kits = ArrayList<Faces>(2); private var live: Painter? = null
    /** Was das Kind gebaut hat, und was davon schon im Bild ist: Ein Würfel, der noch fällt, liegt noch nicht dort. */
    private var truth: Cubes? = null; private var shown: Cubes? = null
    private var sea: Bitmap? = null; private var old: Bitmap? = null; private var fade = -1f; private var whole = false
    /** Was zu sehen war, als die Bühne schlafen ging. */
    private var rested: Cubes? = null; private var restedView = View()
    private var ox = 0f; private var oy = 0f; private var wide = 0f; private var high = 0f
    private var art: Art? = null

    private val day = Paint(Paint.FILTER_BITMAP_FLAG); private val water = Paint(Paint.FILTER_BITMAP_FLAG); private val top = Paint(Paint.FILTER_BITMAP_FLAG); private val q = Paint(Paint.FILTER_BITMAP_FLAG); private val pen = Paint(Paint.ANTI_ALIAS_FLAG); private val shine = Paint(Paint.FILTER_BITMAP_FLAG).apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.ADD) }
    private val box = RectF(); private var level = -1
    private val lamps = IntArray(HALOS); private var lamp = 0; private var lampsOf: Cubes? = null; private var lampsRot = -1
    private val order = IntArray(Folk.MOST + 1); private val near = IntArray(CELLS); private var round = 0

    /** Was gerade fliegt, in festen Feldern: Zelle, Material, seit wann, und ob es gebaut oder gegraben wurde. */
    private val cell = IntArray(FLIGHTS); private val what = arrayOfNulls<Block>(FLIGHTS); private val since = FloatArray(FLIGHTS); private val kind = IntArray(FLIGHTS); private var now = 0f

    /** So viele Würfel sind bis jetzt gelandet. */
    internal var landed = 0; private set
    /** Steht die Insel ganz im Bild? */
    val ready get() = whole
    /** Steht noch ein Bild von vorher da, aus einer anderen Richtung oder Nähe als [v]? Wird nur verschoben, stimmt das Bild immer. */
    fun stale(v: View) = sight != null && (late || v.rot != view.rot || v.zoom != view.zoom)
    private var late = false
    /** So viel belegen die gemalten Kacheln der Insel, ohne Figuren und Meer. */
    internal val painted get() = mosaic.bytes
    val memory: Int get() { var n = mosaic.bytes + (sea?.allocationByteCount ?: 0) + (old?.allocationByteCount ?: 0) + (art?.bytes ?: 0); for (k in kits) n += k.bytes; return n }

    fun size(p: Port) {
        val o = port; port = p; if (o != null && o.w == p.w && o.h == p.h && o.density == p.density && o.free == p.free) return
        wide = p.w * p.scale; high = p.h * p.scale; kits.clear(); mosaic.clear(); old = null; sight = null; sea = null; whole = false; live = null; art = null
        val w = (wide / 2).toInt().coerceAtLeast(1); val h = (high / 2).toInt().coerceAtLeast(1); val u = p.sight(View()).u.toFloat()
        baker.bake({ SeaArt().paint(w, h) }) { if (port === p) sea = it }
        baker.bake({ Art(u) }) { if (port === p) art = it }
    }
    private fun kit(s: Sight): Faces { for (k in kits) if (k.s.u == s.u) return k; if (kits.size == 2) kits.removeAt(0); return Faces(s).also { kits += it } }

    /** Zeigt diese Welt aus dieser Richtung. Wird nur verschoben, kommen bloss die Kacheln am Rand dazu. */
    fun show(world: Cubes, v: View) {
        val p = port ?: return; val s = p.sight(v); val turned = s !== sight
        if (turned || world !== truth) { settleAll(); val woke = sight == null
            // Wer nochmals dreht, bevor alles gemalt ist, sieht weiter das letzte ganze Bild und nicht das leere Meer.
            if (calm) old = null else if (whole) old = picture() else if (woke && (rested !== world || restedView != v)) old = null; rested = null; truth = world; shown = world; sight = s; val f = kit(s); mosaic.begin(f, s, world, Budget.of(p.w, p.h, p.density).tiles); live = Painter(f, s); whole = false; fade = -1f; if (v.rot != view.rot || v.zoom != view.zoom) late = true }
        view = v; ox = p.originX(v); oy = p.originY(v); need()
    }
    private fun need() { whole = mosaic.need((-ox).toInt() - EDGE, (-oy).toInt() - EDGE, (wide - ox).toInt() + EDGE, (high - oy).toInt() + EDGE); if (whole) late = false }
    /** Das jetzige Bild in halber Auflösung. Es bleibt stehen, bis das neue fertig ist. */
    private fun picture(): Bitmap { val b = Bitmap.createBitmap((wide / 2).toInt(), (high / 2).toInt(), Bitmap.Config.ARGB_8888); val c = Canvas(b); c.scale(.5f, .5f); q.colorFilter = null; q.alpha = 255; mosaic.draw(c, ox, oy, wide, high, q, null, 2f); return b }

    /** Eine Handlung des Kindes. Mit [fly] fällt der Würfel ein kleines Stück oder fliegt ins Regal; das Spiel wartet nie darauf. */
    fun edit(world: Cubes, e: Edit, fly: Boolean) {
        truth = world; if (shown == null) return
        for (i in 0 until FLIGHTS) if (kind[i] == FALL && cell[i] == e.cell) land(i)
        val slot = if (fly && !calm) free() else -1
        if (slot >= 0 && e.new != Block.AIR && e.old == Block.AIR) { cell[slot] = e.cell; what[slot] = e.new; since[slot] = now; kind[slot] = FALL; return }
        put(e.cell, e.new); if (slot >= 0 && e.new == Block.AIR) { cell[slot] = e.cell; what[slot] = e.old; since[slot] = now; kind[slot] = HOME }
    }
    private fun free(): Int { for (i in 0 until FLIGHTS) if (kind[i] == 0) return i; return -1 }
    private fun put(cell: Int, b: Block) { val s = shown ?: return; var n = s.with(Edit(cell, s[cell], b)); shown = n; var busy = false; for (i in 0 until FLIGHTS) if (kind[i] == FALL) busy = true; if (!busy) truth?.let { if (it == n) { n = it; shown = n } }; mosaic.change(n, cell) }
    private fun land(i: Int) { kind[i] = DUST; since[i] = now; put(cell[i], what[i]!!) }
    private fun settleAll() { for (i in 0 until FLIGHTS) kind[i] = 0 }

    fun draw(c: Canvas, folk: Folk, s: Scene) {
        val p = port ?: return; val look = sight; now = s.t
        // Landen mehrere zugleich, wird in jedem Bild nur einer eingemalt. So stockt nichts.
        var full = false; for (i in 0 until FLIGHTS) if (kind[i] == FALL && now - since[i] >= 10) { if (!full || now - since[i] >= 40) { full = true; land(i); landed++ } } else if (kind[i] == HOME && now - since[i] >= 18 || kind[i] == DUST && now - since[i] >= 14) kind[i] = 0
        night(s.dark); if (look != null && !whole) need()
        c.save(); if (p.scale != 1f) c.scale(1 / p.scale, 1 / p.scale)
        ocean(c, s)
        val o = old
        if (o != null && !whole) { q.colorFilter = day.colorFilter; q.alpha = 255; box.set(0f, 0f, wide, high); c.drawBitmap(o, null, box, q); q.colorFilter = null }
        else if (look != null) {
            top.alpha = (s.dark * 255).toInt(); mosaic.draw(c, ox, oy, wide, high, day, if (s.dark > .02f) top else null, p.scale)
            val u = look.u.toFloat(); if (s.dark > .02f) halos(c, look, u, s)
            art?.let { crowd(c, it, folk, look, u, s) }; flights(c, look, u)
            if (!s.sleep) { wishes(c, look, u, s); aim(c, look, u, s) }
            if (o != null) { if (fade < 0) fade = now; val gone = now - fade; if (gone >= FADE || gone < 0 || calm) old = null else { q.colorFilter = day.colorFilter; q.alpha = (255 - 255 * gone / FADE).toInt(); box.set(0f, 0f, wide, high); c.drawBitmap(o, null, box, q); q.colorFilter = null; q.alpha = 255 } }
        }
        c.restore()
    }

    private fun night(dark: Float) { val n = (dark.coerceIn(0f, 1f) * 32).toInt(); if (n == level) return; level = n; day.colorFilter = NIGHTS[n]; water.colorFilter = SEAS[n] }

    private fun ocean(c: Canvas, s: Scene) {
        val b = sea ?: return c.drawColor(mix(SEA_LOW, 0xFF27406F.toInt(), s.dark)); box.set(0f, 0f, wide, high); c.drawBitmap(b, null, box, water)
        val u = port!!.sight(view).u.toFloat(); val gw = wide + 4 * u; val gh = high + 2 * u; val drift = if (calm) 0f else s.t * u * .0022f
        // Kleine Wellen, die mit der Insel mitgehen.
        pen.style = Paint.Style.STROKE; pen.strokeCap = Paint.Cap.ROUND; pen.strokeWidth = u * .045f; pen.color = WHITE; pen.alpha = (58 - 26 * s.dark).toInt()
        for (i in 0 until 22) { val x = (ox + drift + i * 7919 % 1000 / 1000f * gw * 1.7f).mod(gw) - 2 * u; val y = (oy + i * 104729 % 1000 / 1000f * gh * 1.3f).mod(gh) - u; val r = u * (.22f + i % 3 * .10f); c.drawLine(x - r, y - r * .28f, x + r, y + r * .28f, pen); if (i % 2 == 0) c.drawLine(x - r * .1f, y + u * .16f, x + r * .9f, y + u * .16f + r * .28f, pen) }
        // Nachts spiegeln sich Mond und Sterne im Meer.
        if (s.dark > .05f) { pen.style = Paint.Style.FILL; val m = minOf(wide, high) / 11
            for (i in 1..46) { val x = i * 6101 % 997 / 997f * wide; val y = i * 3571 % 991 / 991f * high; val k = if (calm) .8f else .62f + .38f * sin(s.t * .03f + i * 1.7f); pen.color = 0xFFFFF4CE.toInt(); pen.alpha = (190 * s.dark * k).toInt(); c.drawCircle(x, y, m * (.016f + i % 4 * .010f), pen) }
            val x = wide * .80f; val y = high * .17f; art?.let { q.alpha = (150 * s.dark).toInt(); box.set(x - m * 2.2f, y - m * 2.2f, x + m * 2.2f, y + m * 2.2f); c.drawBitmap(it.moon, null, box, q); q.alpha = 255 }
            // Der Mond: eine runde Scheibe, unten ziehen ein paar Wellen darüber, und darunter glitzert es.
            pen.color = 0xFFFFF1C4.toInt(); pen.alpha = (240 * s.dark).toInt(); c.drawCircle(x, y, m * .62f, pen); pen.color = 0xFFF3DFA6.toInt(); pen.alpha = (150 * s.dark).toInt(); c.drawCircle(x - m * .20f, y - m * .16f, m * .13f, pen); c.drawCircle(x + m * .20f, y - m * .30f, m * .08f, pen); c.drawCircle(x + m * .08f, y + m * .06f, m * .06f, pen)
            for (i in 0..5) { val cut = i < 3; val o = if (calm) 0f else m * .05f * sin(s.t * .028f + i * 2f); val cy = y + m * WAVE[i]; val w = m * WIDE[i]; val z = m * if (cut) .024f + i * .010f else .034f; pen.color = if (cut) 0xFF2C4E86.toInt() else 0xFFFFF1C4.toInt(); pen.alpha = ((if (cut) 235 else 215 - i * 25) * s.dark).toInt(); val mid = x + o + m * if (i % 2 == 0) .10f else -.12f; c.drawRoundRect(mid - w, cy - z, mid + w, cy + z, z, z, pen) } }
    }

    /** Die ersten Laternen, die man wirklich sieht. Neu gesucht wird nur, wenn sich die Welt ändert. */
    private fun find(w: Cubes, s: Sight) { if (w === lampsOf && s.rot == lampsRot) return; lampsOf = w; lampsRot = s.rot; lamp = 0; for (pass in 0..1) for (i in 256 until CELLS) { val b = w[i]; if (!b.glows || (b == Block.GLASS) != (pass == 1) || lamp == HALOS || beside(i) || w.hidden(s, i)) continue; lamps[lamp++] = i } }
    /** Lichter dicht beieinander teilen sich einen Schein, sonst wird es grell. */
    private fun beside(c: Int): Boolean { for (i in 0 until lamp) { val o = lamps[i]; if (abs(o.cx - c.cx) <= 1 && abs(o.cy - c.cy) <= 1 && abs(o.cz - c.cz) <= 1) return true }; return false }
    private fun halos(c: Canvas, s: Sight, u: Float, scene: Scene) {
        val w = shown ?: return; val a = art ?: return; find(w, s)
        // Eine nach der anderen geht an.
        for (i in 0 until lamp) { val b = w[lamps[i]]; val v = s.turn(lamps[i]); val x = ox + s.px(v.cx, v.cy) + (s.ax - s.bx) / 2f; val y = oy + s.py(v.cx, v.cy, v.cz) + (s.ay + s.by - s.h) / 2f
            val on = ((scene.dark * 1.8f - .8f * i / lamp)).coerceIn(0f, 1f) * if (calm) 1f else 1 + .05f * sin(scene.t * .05f + i * 2.3f); val r = u * if (b == Block.LAMP) 2.5f else if (b == Block.SPARK) 1.5f else 1.15f
            shine.alpha = ((if (b == Block.LAMP) 200 else if (b == Block.SPARK) 170 else 95) * on).toInt().coerceIn(0, 255); box.set(x - r, y - r, x + r, y + r); c.drawBitmap(if (b == Block.SPARK) a.violet else a.warm, null, box, shine) }
    }

    /** Alle, die auf der Insel leben, von hinten nach vorn. Was hinter Würfeln steckt, wird wieder weggenommen. */
    private fun crowd(c: Canvas, a: Art, folk: Folk, s: Sight, u: Float, scene: Scene) {
        var n = 0; for (i in folk.all.indices) order[n++] = key(s, folk.all[i].x, folk.all[i].y, folk.all[i].z) * 16 + i
        if (folk.act != MumpelAct.AWAY && inside(folk.place.cx, folk.place.cy, folk.place.cz)) order[n++] = key(s, folk.place.cx.toFloat(), folk.place.cy.toFloat(), folk.place.cz.toFloat()) * 16 + 15
        java.util.Arrays.sort(order, 0, n); val size = u / a.u
        for (k in 0 until n) { val i = order[k] and 15
            if (i == 15) { val grow = if (calm) 1f else (folk.since / 14f).coerceAtMost(1f).let { 1 - (1 - it) * (1 - it) } * if (folk.act == MumpelAct.BRING) ((Folk.BRING - folk.since) / 12f).coerceIn(0f, 1f) else if (folk.act == MumpelAct.PEEK) ((Folk.PEEK - folk.since) / 12f).coerceIn(0f, 1f) else 1f
                val breath = if (calm) 0f else .012f * sin(scene.t * .05f); figure(c, a, a.mumpel[folk.act.ordinal]!!, s, folk.place.cx.toFloat(), folk.place.cy.toFloat(), folk.place.cz, folk.place.cz.toFloat(), 0f, size * (1 - breath), size * (.25f + .75f * grow) * (1 + breath), scene, folk.act != MumpelAct.PEEK) }
            else { val f = folk.all[i]; val breath = if (calm) 0f else .016f * sin(scene.t * (if (f.asleep) .03f else .05f) + i * 2.1f); val sprite = a.wolli(f.look, f.pose) ?: continue; val hop = if (calm) 0f else f.hop
                figure(c, a, sprite, s, f.x, f.y, max(f.at.cz, f.to.cz), f.z, hop, size * (1 - breath - hop * .15f), size * (1 + breath + hop * .15f), scene, true)
                if (f.asleep && !calm) { val z = (scene.t * .012f + i * .3f) % 1f; q.alpha = (200 * (1 - z)).toInt(); val x = ox + s.midX(f.x, f.y) + u * (.26f + z * .12f); val y = oy + s.midY(f.x, f.y, f.z) - u * (.62f + z * .35f); c.save(); c.translate(x, y); c.scale(size, size); c.drawBitmap(a.snooze.bitmap, -a.snooze.x, -a.snooze.y, q); c.restore(); q.alpha = 255 } } }
    }
    private fun key(s: Sight, x: Float, y: Float, z: Float) = (ceil(turnY(s.rot, x, y) - .01f).toInt() * 256 + (turnX(s.rot, x, y) * 15).toInt()) * 16 + z.toInt()
    private fun figure(c: Canvas, a: Art, p: Sprite, s: Sight, x: Float, y: Float, zc: Int, z: Float, hop: Float, sx: Float, sy: Float, scene: Scene, shadow: Boolean) {
        val px = ox + s.midX(x, y); val py = oy + s.midY(x, y, z); val l = px - p.x * sx - 2; val t = py - p.y * sy - hop * s.u - 2; val r = l + p.bitmap.width * sx + 4; val b = py + s.u * .25f
        if (r < 0 || l > wide || b < 0 || t > high) return
        val w = shown ?: return; val g = live ?: return; val vx = ceil(turnX(s.rot, x, y) - .01f).toInt(); val vy = ceil(turnY(s.rot, x, y) - .01f).toInt()
        val bl = (l - ox).toInt(); val bt = (t - oy).toInt(); val br = (r - ox).toInt() + 1; val bb = (b - oy).toInt() + 1; val over = g.covered(w, vx, vy, zc, bl, bt, br, bb)
        if (over) c.saveLayer(l, t, r, b, null)
        q.colorFilter = PEOPLE[level]; if (shadow) { c.save(); c.translate(px, py); c.scale(sx, sx); q.alpha = (255 * (1 - hop)).toInt(); c.drawBitmap(a.shadow.bitmap, -a.shadow.x, -a.shadow.y, q); q.alpha = 255; c.restore() }
        c.save(); c.translate(px, py - hop * s.u); c.scale(sx, sy); c.drawBitmap(p.bitmap, -p.x, -p.y, q); c.restore(); q.colorFilter = null
        if (over) { c.translate(ox, oy); g.front(c, w, vx, vy, zc, bl, bt, br, bb); c.restore() }
    }

    private fun flights(c: Canvas, s: Sight, u: Float) {
        val g = live ?: return; q.colorFilter = NIGHTS[level]
        for (i in 0 until FLIGHTS) { if (kind[i] == 0) continue; val v = s.turn(cell[i]); val x = ox + s.px(v.cx, v.cy); val y = oy + s.py(v.cx, v.cy, v.cz); val k = now - since[i]
            when (kind[i]) {
                FALL -> { val f = (k / 10).coerceIn(0f, 1f); q.alpha = 255; g.single(c, what[i]!!, x, y - s.h * .4f * (1 - f * f), q) }
                // Zuerst ein kleiner Hüpfer, dann hinunter ins Regal.
                HOME -> { val f = (k / 18).coerceIn(0f, 1f); val e = f * f; val z = 1 - .55f * e; q.alpha = if (f > .8f) (255 * (1 - f) * 5).toInt() else 255; c.save(); c.translate(x + (wide / 2 - x) * e, y + (high - u * .6f - y) * e - sin(f * 3.14f) * u * .55f); c.scale(z, z); g.single(c, what[i]!!, 0f, 0f, q); c.restore() }
                else -> { val f = k / 14; pen.style = Paint.Style.FILL; pen.color = WHITE; pen.alpha = (110 * (1 - f)).toInt(); val r = u * (.05f + .05f * f); val cx = x + (s.ax - s.bx) / 2f; val cy = y + (s.ay + s.by) / 2f; for (d in 0..5) { val a = d * 1.047f; c.drawCircle(cx + cos(a) * u * (.62f + .22f * f), cy + sin(a) * u * (.36f + .12f * f), r, pen) } }
            } }
        q.alpha = 255; q.colorFilter = null
    }

    private fun wishes(c: Canvas, s: Sight, u: Float, scene: Scene) {
        val g = live ?: return; val w = shown ?: return; val breath = if (calm) .5f else .5f + .5f * sin(scene.t * .055f)
        if (scene.wants > 0 && scene.help == Help.FRAME) return frame(c, s, u, scene, breath)
        // Zwischen zwei Geistern nebeneinander braucht es keine Flächen.
        round++; for (i in 0 until scene.wants) if (scene.want[i] and Scene.DONE == 0) near[s.turn(scene.want[i] and 4095)] = round
        for (i in 0 until scene.wants) { val e = scene.want[i]; val k = e and 4095; if (e and Scene.DONE != 0 || k == scene.lift) continue; val b = Block.ALL[e shr 12 and 255]; val v = s.turn(k); val x = ox + s.px(v.cx, v.cy); val y = oy + s.py(v.cx, v.cy, v.cz); val far = w.hidden(s, k); val dim = if (far) .45f else 1f
            if (e and Scene.OPEN != 0) { q.alpha = ((200 + 50 * breath) * dim).toInt(); put(c, g.f.open, x, y) }
            else { if (e and Scene.SHOWN != 0) { q.alpha = (175 * dim).toInt(); g.single(c, b, x, y, q); q.alpha = (240 * dim).toInt(); put(c, g.f.ring(Ring.PLACE), x, y) } else if (scene.help == Help.COLOR) { q.alpha = ((150 + 45 * breath) * dim).toInt(); g.single(c, b, x, y, q, up = !(v.cz < 15 && near[v + 256] == round), fore = !(v.cy < 15 && near[v + 16] == round), side = !(v.cx < 15 && near[v + 1] == round)) } else { q.alpha = (240 * dim).toInt(); put(c, g.f.ring(Ring.PLACE), x, y) } }
            if (k == scene.next && !scene.aimed) { q.alpha = ((150 + 105 * breath) * dim).toInt(); put(c, g.f.ring(Ring.PUT), x, y) } }
        q.alpha = 255
    }
    /** Der Rahmen der ganzen Schicht. Was hineingehört, zeigt nur das Vorbild. */
    private fun frame(c: Canvas, s: Sight, u: Float, scene: Scene, breath: Float) {
        var x0 = 16; var x1 = -1; var y0 = 16; var y1 = -1; var z = 0; for (i in 0 until scene.wants) { val v = s.turn(scene.want[i] and 4095); x0 = minOf(x0, v.cx); x1 = maxOf(x1, v.cx); y0 = minOf(y0, v.cy); y1 = maxOf(y1, v.cy); z = v.cz }
        pen.style = Paint.Style.STROKE; pen.strokeCap = Paint.Cap.ROUND
        for (pass in 0..1) { pen.color = if (pass == 0) 0xFF24365C.toInt() else 0xFFFFE08A.toInt(); pen.alpha = if (pass == 0) 150 else (190 + 60 * breath).toInt(); pen.strokeWidth = u * if (pass == 0) .13f else .075f
            for (e in 0..3) { val ax = if (e == 0 || e == 3) x0 else x1 + 1; val ay = if (e < 2) y0 else y1 + 1; val bx = if (e < 2) x1 + 1 else x0; val by = if (e == 0 || e == 3) y0 else y1 + 1; c.drawLine(ox + s.px(ax, ay), oy + s.py(ax, ay, z), ox + s.px(bx, by), oy + s.py(bx, by, z), pen) } }
    }

    private fun put(c: Canvas, i: Img, x: Float, y: Float) = c.drawBitmap(i.bitmap, x + i.x, y + i.y, q)
    /** Wohin das Kind gerade zeigt, immer zuoberst. Ist der Platz verdeckt, wird der Rahmen gestrichelt und blass. */
    private fun aim(c: Canvas, s: Sight, u: Float, scene: Scene) {
        val g = live ?: return; val w = shown ?: return
        if (scene.lift >= 0) { val v = s.turn(scene.lift); val far = w.hidden(s, scene.lift); val x = ox + s.px(v.cx, v.cy); val y = oy + s.py(v.cx, v.cy, v.cz) - if (far) 0f else s.h * .10f; val b = w[scene.lift]; if (!far && b.mine) { q.colorFilter = NIGHTS[level]; g.single(c, b, x, y, q); q.colorFilter = null }; q.alpha = if (far) 115 else 255; put(c, g.f.ring(if (far) Ring.DIG_HIDDEN else Ring.DIG), x, y); q.alpha = 255 }
        val at = if (scene.ghost >= 0) scene.ghost else if (scene.lift < 0) scene.cursor else -1; if (at < 0) return
        val v = s.turn(at); val far = w.hidden(s, at); val x = ox + s.px(v.cx, v.cy); val y = oy + s.py(v.cx, v.cy, v.cz)
        // Eine Lichtlinie bis zum Boden: So sieht man, worüber der Würfel schwebt.
        var f = at.cz; while (f > 0 && w[at - (at.cz - f + 1) * 256] == Block.AIR) f--
        if (f < at.cz) { val mx = x + (s.ax - s.bx) / 2f; val my = y + (s.ay + s.by) / 2f; val by = my + (at.cz - f) * s.h; pen.style = Paint.Style.STROKE; pen.strokeWidth = u * .05f; pen.color = WHITE; pen.alpha = 190; c.drawLine(mx, my, mx, by, pen); c.drawOval(mx - u * .22f, by - u * .11f, mx + u * .22f, by + u * .11f, pen) }
        if (scene.hand != Block.AIR) { q.alpha = if (far) 115 else 153; g.single(c, scene.hand, x, y, q) }
        q.alpha = if (far) 115 else 255; put(c, g.f.ring(if (far) Ring.PUT_HIDDEN else Ring.PUT), x, y); q.alpha = 255
    }

    /** Auf Seiten ohne Welt gibt die Bühne ihre Bilder her. Nur eines in halber Auflösung bleibt, damit beim Zurückkommen gleich etwas dasteht. */
    fun sleep() { val b = if (whole && !calm) picture() else null; rested = truth; restedView = view; clear(); old = b }
    private fun clear() { settleAll(); mosaic.clear(); old = null; sight = null; truth = null; shown = null; whole = false; live = null; kits.clear() }
    fun close() { clear(); rested = null }

    /** Alle Figuren und Lichter in einer Grösse. Gemalt wird jede erst, wenn sie auftritt. */
    private inner class Art(val u: Float) {
        private val brush = FolkArt(u); private val wollis = arrayOfNulls<Sprite>(Folk.LOOKS * 4); private val asked = BooleanArray(Folk.LOOKS * 4)
        val mumpel = arrayOfNulls<Sprite>(5).also { for (a in MumpelAct.entries) it[a.ordinal] = brush.mumpel(a) }
        val shadow = brush.shadow(); val snooze = brush.snooze()
        val warm = brush.glow(64f, 0xFFFFB648.toInt(), .62f).bitmap; val violet = brush.glow(48f, 0xFFC77BFF.toInt(), .60f).bitmap; val moon = brush.glow(64f, 0xFFFFF0C0.toInt(), .60f).bitmap
        val bytes: Int get() { var n = 0; for (s in wollis) n += s?.bitmap?.allocationByteCount ?: 0; for (s in mumpel) n += s!!.bitmap.allocationByteCount; return n }
        fun wolli(look: Int, pose: Pose): Sprite? { val i = look * 4 + pose.ordinal; wollis[i]?.let { return it }; if (!asked[i]) { asked[i] = true; baker.bake({ brush.wolli(look, pose) }) { wollis[i] = it } }; return wollis[i] ?: wollis[look * 4] }
    }
    private class SeaArt : Brush() {
        fun paint(w: Int, h: Int): Bitmap = sprite(w - 1f, h - 1f, 0f, 0f) { val p = fill(WHITE); p.shader = LinearGradient(0f, 0f, w * .25f, h.toFloat(), 0xFF7CD3DE.toInt(), SEA_LOW, Shader.TileMode.CLAMP); it.drawRect(0f, 0f, w.toFloat(), h.toFloat(), p)
            val r = max(w, h) * .55f; p.shader = RadialGradient(w * .5f, h * .48f, r, intArrayOf(alpha(0xFFA9EDE4.toInt(), .60f), alpha(0xFFA9EDE4.toInt(), .28f), alpha(0xFFA9EDE4.toInt(), 0f)), floatArrayOf(0f, .55f, 1f), Shader.TileMode.CLAMP); it.drawRect(0f, 0f, w.toFloat(), h.toFloat(), p) }.bitmap
    }

    internal companion object {
        private const val HALOS = 24; private const val FLIGHTS = 24; private const val FALL = 1; private const val HOME = 2; private const val DUST = 3; private const val FADE = 12; private const val EDGE = 96
        private val WAVE = floatArrayOf(.24f, .37f, .50f, .74f, .88f, 1.02f); private val WIDE = floatArrayOf(.30f, .42f, .52f, .40f, .27f, .15f)
        private const val SEA_LOW = 0xFF4FAFD3.toInt()
        /** Dreiunddreissig Stufen von Tag bis Nacht. Es färbt nur beim Hinstellen, neu gemalt wird dafür nichts. */
        val NIGHTS = steps(0xFF5F6CA2.toInt(), 0x080C1C); private val SEAS = steps(0xFF34487A.toInt(), 0x080A18); private val PEOPLE = steps(0xFF8C98CC.toInt(), 0x101020)
        private fun steps(mul: Int, add: Int) = Array(33) { i -> if (i == 0) null else LightingColorFilter(mix(WHITE, mul, i / 32f), mix(0xFF000000.toInt(), add or 0xFF000000.toInt(), i / 32f)) }
    }
}
