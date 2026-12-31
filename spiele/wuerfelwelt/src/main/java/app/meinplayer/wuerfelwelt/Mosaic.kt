package app.meinplayer.wuerfelwelt

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import android.graphics.RectF
import app.meinplayer.spiel.Baker
import kotlin.math.abs

/** Das Bild der Welt, zerlegt in Kacheln. Ändert sich ein Würfel, wird nur sein Umkreis nachgemalt; neue Kacheln entstehen im Hintergrund. */
class Mosaic(private val baker: Baker) {
    /** [day] ist null, wo nichts ist. [night] gibt es nur, wo etwas leuchtet, und liegt nachts obenauf. Es ist halb so fein und braucht nur ein Viertel: So passt auch eine Insel voller Laternen in den Speicher. */
    class Tile(val x: Int, val y: Int) { var day: Bitmap? = null; var night: Bitmap? = null; var ready = false }

    private val tiles = ArrayList<Tile>(); private var most = 40
    private var fine: Painter? = null; private var far: Painter? = null
    var world: Cubes? = null; private set
    /** Jede neue Ansicht bekommt eine Nummer. Ein Auftrag mit einer alten Nummer hört sofort auf. */
    @Volatile private var number = 0
    private var waiting = 0
    /** Was sich geändert hat, seit der älteste Auftrag unterwegs ist. */
    private var log = IntArray(64); private var logged = 0
    private val d = IntArray(4); private val box = RectF()
    /** Hier entsteht das Leuchten in voller Grösse, bevor es verkleinert wird. Jeder Faden hat sein eigenes Blatt. */
    private var bench: Bitmap? = null; private var farBench: Bitmap? = null
    private val from = Rect(); private val to = Rect(); private val swap = Paint(Paint.FILTER_BITMAP_FLAG).apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC) }; private val swapFar = Paint(swap)
    val painter get() = fine
    val count get() = tiles.size
    val bytes: Int get() { var n = (bench?.allocationByteCount ?: 0) + (farBench?.allocationByteCount ?: 0); for (t in tiles) n += (t.day?.allocationByteCount ?: 0) + (t.night?.allocationByteCount ?: 0); return n }

    /** Alles neu: andere Drehung, andere Grösse, andere Insel. */
    fun begin(faces: Faces, s: Sight, w: Cubes, budget: Int) { number++; tiles.clear(); waiting = 0; logged = 0; most = budget; fine = Painter(faces, s); far = Painter(faces, s); world = w }
    fun clear() { number++; tiles.clear(); waiting = 0; logged = 0; world = null; fine = null; far = null }

    private fun find(x: Int, y: Int): Tile? { for (i in tiles.indices) { val t = tiles[i]; if (t.x == x && t.y == y) return t }; return null }

    /** Fordert an, was im Ausschnitt noch fehlt, die Mitte zuerst. Ergibt, ob schon alles da ist. */
    fun need(l: Int, t: Int, r: Int, b: Int): Boolean {
        val w = world ?: return false; val p = far ?: return false; var all = true
        val x0 = Math.floorDiv(l, T); val x1 = Math.floorDiv(r - 1, T); val y0 = Math.floorDiv(t, T); val y1 = Math.floorDiv(b - 1, T); val mx = (x0 + x1) / 2; val my = (y0 + y1) / 2
        for (ring in 0..maxOf(x1 - x0, y1 - y0) + 1) for (y in y0..y1) for (x in x0..x1) { if (maxOf(abs(x - mx), abs(y - my)) != ring) continue; val old = find(x, y); if (old != null) { if (!old.ready) all = false; continue }
            if (tiles.size >= most) drop(x0, y0, x1, y1); all = ask(p, w, x, y) && all }
        return all
    }
    private fun drop(x0: Int, y0: Int, x1: Int, y1: Int) { var worst = -1; var most = 0; for (i in tiles.indices) { val t = tiles[i]; val far = maxOf(x0 - t.x, t.x - x1, y0 - t.y, t.y - y1); if (far > most) { most = far; worst = i } }; if (worst >= 0) tiles.removeAt(worst) }

    private fun ask(p: Painter, w: Cubes, x: Int, y: Int): Boolean {
        val t = Tile(x, y); tiles += t; val mine = number; val from = logged; waiting++
        baker.bake({ if (mine == number) paint(p, w, x, y) else null }) { made ->
            if (mine != number) return@bake
            if (made != null) { t.day = made.first; t.night = made.second; for (i in from until logged) repair(t, log[i]) }
            t.ready = true; if (--waiting == 0) logged = 0
        }
        return t.ready
    }
    private fun paint(p: Painter, w: Cubes, x: Int, y: Int): Pair<Bitmap?, Bitmap?> {
        val l = x * T; val t = y * T; if (!p.any(w, l, t, l + T, t + T)) return null to null
        return sheet(l, t) { p.paint(it, w, l, t, l + T, t + T) } to if (p.glows(w, l, t, l + T, t + T)) { val b = farBench ?: blank(T).also { farBench = it }; b.eraseColor(0); val c = Canvas(b); c.translate(-l.toFloat(), -t.toFloat()); p.lights(c, w, l, t, l + T, t + T); blank(T / 2).also { Canvas(it).drawBitmap(b, null, Rect(0, 0, T / 2, T / 2), swapFar) } } else null
    }
    private inline fun sheet(l: Int, t: Int, draw: (Canvas) -> Unit): Bitmap { val b = Bitmap.createBitmap(T, T, Bitmap.Config.ARGB_8888); val c = Canvas(b); c.translate(-l.toFloat(), -t.toFloat()); draw(c); return b }

    /** Eine Zelle ist jetzt anders. Das geschieht sofort und nur in ihrem Umkreis. */
    fun change(w: Cubes, cell: Int) {
        world = w; if (waiting > 0) { if (logged == log.size) log = log.copyOf(logged * 2); log[logged++] = cell }
        for (i in tiles.indices) if (tiles[i].ready) repair(tiles[i], cell)
    }
    private fun repair(t: Tile, cell: Int) {
        val w = world ?: return; val p = fine ?: return; p.s.dirty(cell, w, d); val l = maxOf(d[0], t.x * T); val o = maxOf(d[1], t.y * T); val r = minOf(d[2], t.x * T + T); val b = minOf(d[3], t.y * T + T); if (l >= r || o >= b) return
        if (t.day == null) { if (!p.any(w, l, o, r, b)) return; t.day = Bitmap.createBitmap(T, T, Bitmap.Config.ARGB_8888) }
        patch(t, t.day!!, l, o, r, b) { p.paint(it, w, l, o, r, b) }
        // Das Leuchten: Ist die letzte Laterne weg, geht auch ihr Bild.
        if (t.night != null && !p.glows(w, t.x * T, t.y * T, t.x * T + T, t.y * T + T)) t.night = null
        if (t.night == null) { if (!p.glows(w, l, o, r, b)) return; t.night = blank(T / 2) }
        // Auf gerade Punkte ausgeweitet, damit beim Verkleinern dieselben vier zusammenkommen wie beim ersten Malen.
        val x0 = l and 1.inv(); val y0 = o and 1.inv(); val x1 = r + 1 and 1.inv(); val y1 = b + 1 and 1.inv(); val full = bench ?: blank(T).also { bench = it }
        patch(t, full, x0, y0, x1, y1) { p.lights(it, w, x0, y0, x1, y1) }
        from.set(x0 - t.x * T, y0 - t.y * T, x1 - t.x * T, y1 - t.y * T); to.set(from.left / 2, from.top / 2, from.right / 2, from.bottom / 2); Canvas(t.night!!).drawBitmap(full, from, to, swap)
    }
    private inline fun patch(t: Tile, b: Bitmap, l: Int, o: Int, r: Int, u: Int, draw: (Canvas) -> Unit) { val c = Canvas(b); c.translate(-t.x * T.toFloat(), -t.y * T.toFloat()); c.clipRect(l, o, r, u); c.drawColor(Color.TRANSPARENT, PorterDuff.Mode.CLEAR); draw(c) }

    /** Ist das Bild um 1 / [k] gestreckt, rückt jede Kachel auf ganze Bildpunkte des Schirms. Sonst schimmert zwischen zweien das Meer durch. */
    fun draw(c: Canvas, ox: Float, oy: Float, wide: Float, high: Float, day: Paint, night: Paint?, k: Float) {
        for (i in tiles.indices) { val t = tiles[i]; val x = ox + t.x * T; val y = oy + t.y * T; if (x >= wide || y >= high || x + T <= 0 || y + T <= 0) continue; val b = t.day ?: continue
            if (k == 1f) { c.drawBitmap(b, x, y, day); if (night != null) t.night?.let { box.set(x, y, x + T, y + T); c.drawBitmap(it, null, box, night) } }
            else { box.set(snap(x, k), snap(y, k), snap(x + T, k), snap(y + T, k)); c.drawBitmap(b, null, box, day); if (night != null) t.night?.let { c.drawBitmap(it, null, box, night) } } }
    }
    private fun snap(v: Float, k: Float) = Math.round(v / k) * k
    private fun blank(size: Int) = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
    private companion object { const val T = Budget.TILE }
}
