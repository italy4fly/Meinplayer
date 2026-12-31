package app.meinplayer.wuerfelwelt

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LightingColorFilter
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

/** Kleine Bilder aus Würfeln: Karten der Pläne und Inseln, das Vorbild und die Würfel im Regal. Gehört immer nur einem Faden, am besten dem im Hintergrund. */
class Model {
    private val kits = ArrayList<Faces>()
    private fun kit(u: Int): Faces { kits.firstOrNull { it.s.u == u }?.let { return it }; if (kits.size == 4) kits.removeAt(0); return Faces(Sight(0, u)).also { kits += it } }

    /**
     * Ein Plan, mittig in [w] × [h]. In [cells] steht je Würfel: Zelle, Material ab Bit 12, offenes Feld in Bit 20; der Kasten beginnt bei 0, was in den Boden gehört, liegt in der Lage [ground] − 1.
     * @param mark nur diese Lage kräftig, was darunter liegt blass, und von allem darüber nur der Umriss: Es verdeckte sonst, was jetzt dran ist. Sonst steht alles auf einem Stück Wiese
     */
    fun plan(cells: IntArray, rot: Int, w: Int, h: Int, mark: Int = -1, ground: Int = 0): Bitmap {
        val base = mark < 0; val turn = Sight(rot, 8); var x0 = 15; var x1 = 0; var y0 = 15; var y1 = 0; var z1 = 0
        for (e in cells) { val v = turn.turn(e and 4095); x0 = min(x0, v.cx); x1 = max(x1, v.cx); y0 = min(y0, v.cy); y1 = max(y1, v.cy); z1 = max(z1, v.cz) }
        val a = ByteArray(CELLS); val rim = 1; val up = if (base && ground == 0) 1 else 0; val open = BooleanArray(CELLS)
        if (base) for (y in 0..y1 - y0 + 2 * rim) for (x in 0..x1 - x0 + 2 * rim) a[at(x, y, 0)] = Block.EARTH.ordinal.toByte()
        val above = ArrayList<Int>()
        for (e in cells) { val v = turn.turn(e and 4095); val c = at(v.cx - x0 + rim, v.cy - y0 + rim, v.cz + up); if (!base && (e and 4095).cz > mark) { above += c or (e and 0xFF000); continue }; if (e shr 20 and 1 == 1) { open[c] = true; a[c] = Block.WHITE.ordinal.toByte() } else a[c] = (e shr 12 and 255).toByte() }
        val m = if (base) 0 else rim; val fx = m; val fy = m; val tx = x1 - x0 + 1 + if (base) 2 * rim else rim; val ty = y1 - y0 + 1 + if (base) 2 * rim else rim; val tz = z1 + up + 1
        val u = floor(min(w * .96f / (.9f * (tx - fx) + .45f * (ty - fy)), h * .96f / (.25f * (tx - fx) + .5f * (ty - fy) + .8f * tz))).toInt().coerceAtLeast(6)
        val f = kit(u); val s = f.s; val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888); val c = Canvas(b); val ox = (w - s.px(tx, fy) - s.px(fx, ty)) / 2; val oy = (h - s.py(tx, ty, 0) - s.py(fx, fy, tz)) / 2
        c.translate(ox.toFloat(), oy.toFloat()); val p = Painter(f); p.open = open; val world = Cubes(a)
        // Ausserhalb des Kastens rechnet der Maler mit Meer; hier liegt nichts am Rand, darum stört es nicht.
        if (mark < 0) p.paint(c, world, -ox, -oy, w - ox, h - oy) else p.marked(c, world, mark, -ox, -oy, w - ox, h - oy, PALE)
        if (above.isNotEmpty()) { val n = c.saveLayer(null, null); val pen = Paint(Paint.ANTI_ALIAS_FLAG); pen.style = Paint.Style.STROKE; pen.strokeWidth = max(2f, u * .07f); pen.strokeJoin = Paint.Join.ROUND; pen.color = 0x8C5F6A94.toInt()
            // Zuerst alle Linien, dann alle Flächen wieder heraus: Übrig bleibt nur der Rand des Ganzen.
            for (pass in 0..1) { if (pass == 1) { pen.style = Paint.Style.FILL; pen.xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR) }; for (e in above) { val k = e and 4095; val x = s.px(k.cx, k.cy).toFloat(); val y = s.py(k.cx, k.cy, k.cz).toFloat(); c.translate(x, y); c.drawPath(if (e shr 12 and 255 == Block.ROOF.ordinal) f.tent else f.outline, pen); c.translate(-x, -y) } }
            c.restoreToCount(n) }
        return b
    }
    /** Eine ganze Insel mit ihrem seichten Wasser. */
    fun isle(world: Cubes, w: Int, h: Int, rot: Int = 0): Bitmap {
        val u = floor(min(w / 21.8f, h / 17f)).toInt().coerceAtLeast(5); val f = kit(u); val s = Sight(rot, u); val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888); val c = Canvas(b); val ox = w / 2 - 8 * (s.ax - s.bx); val oy = h / 2 - 8 * (s.ay + s.by) + 5 * s.h
        c.translate(ox.toFloat(), oy.toFloat()); Painter(f, s).paint(c, world, -ox, -oy, w - ox, h - oy); return b
    }
    /** Ein einzelner Würfel, füllt ein Quadrat aus. */
    fun cube(b: Block, size: Int): Bitmap { val u = floor(size * .96f / 1.55f).toInt().coerceAtLeast(6); val f = kit(u); val s = f.s; val out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888); val c = Canvas(out); val a = ByteArray(CELLS); a[at(2, 2, 2)] = b.ordinal.toByte()
        val ox = size / 2 - s.px(2, 2) - (s.ax - s.bx) / 2; val oy = size / 2 - s.py(2, 2, 2) - (s.ay + s.by - s.h) / 2; c.translate(ox.toFloat(), oy.toFloat()); // Im Regal sieht man die Lagen der Erde. Erst draussen an der Sonne wächst Moos darauf.
        if (b == Block.EARTH) Painter(f).single(c, b, s.px(2, 2).toFloat(), s.py(2, 2, 2).toFloat(), android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG), moss = false) else if (!c.withFence(b, f, s)) Painter(f).paint(c, Cubes(a), -ox, -oy, size - ox, size - oy); return out }

    /** Ein einzelner Zaun wäre nur ein Pfosten; im Regal zeigt er seine Latten. */
    private fun Canvas.withFence(b: Block, f: Faces, s: Sight): Boolean { if (b != Block.FENCE) return false; val i = f.fence(3); drawBitmap(i.bitmap, (s.px(2, 2) + i.x).toFloat(), (s.py(2, 2, 2) + i.y).toFloat(), null); return true }

    private companion object { val PALE = LightingColorFilter(0xFF707070.toInt(), 0xFF7E8288.toInt()) }
}
