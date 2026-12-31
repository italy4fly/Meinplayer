package app.meinplayer.wuerfelwelt

import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import kotlin.math.max

/**
 * Malt aus einer Welt ein Bild, von hinten nach vorn und nur, was man sieht. Bei gleicher Welt kommt immer dasselbe Bild heraus, darum darf jedes Stück für sich nachgemalt werden.
 * Alle Punkte zählen vom Nullpunkt der Ansicht. Ein Maler gehört immer nur einem Faden.
 */
class Painter(val f: Faces, val s: Sight = f.s) {
    private val flat = Paint()
    private val erase = PorterDuffXfermode(PorterDuff.Mode.DST_OUT)
    private var glow = false; private var cut = false
    /** Nur diese Lage bleibt kräftig, der Rest wird blass. */
    private var mark = -1; private var pale: ColorFilter? = null
    /** Auf Bildern von Plänen: Diese Zellen bleiben offene Felder. */
    var open: BooleanArray? = null

    // Die gedrehte Welt mit einem Feld Meer ringsum. So braucht beim Malen niemand nach dem Rand zu fragen.
    private var of: Cubes? = null; private lateinit var w: Cubes
    private val solid = IntArray(WIDE * WIDE); private val full = IntArray(WIDE * WIDE); private val col = IntArray(SIDE * SIDE) { s.world(it) }
    private fun look(world: Cubes) { w = world; if (of === world) return; of = world; solid.fill(3); full.fill(3); val m = world.mask
        for (y in 0 until SIDE) for (x in 0 until SIDE) { val k = col[y shl 4 or x]; val i = (y + 1) * WIDE + x + 1; solid[i] = m[k]; var bits = 0; for (z in 0 until SIDE) if (world[z shl 8 or k] != Block.AIR) bits = bits or (1 shl z); full[i] = bits } }
    private fun solid(x: Int, y: Int, z: Int) = solid[(y + 1) * WIDE + x + 1] shr z and 1 == 1

    /** Geht alle Zellen durch, deren Bild den Ausschnitt berührt, von hinten nach vorn. Ist [c] null, wird nur nachgeschaut, ob es etwas gibt. */
    private fun walk(c: Canvas?, l: Int, t: Int, r: Int, b: Int, from: Int = 0, low: Int = 0, only: Boolean = false): Boolean {
        if (from == 0 && !glow && !only && shore(c, l, t, r, b)) return true
        for (y in from shr 4 until SIDE) for (x in (if (y == from shr 4) from and 15 else 0) until SIDE) {
            val px = s.px(x, y); if (px + s.ax + 2 <= l || px - s.bx - 2 >= r) continue
            val base = s.py(x, y, 0); val bits = full[(y + 1) * WIDE + x + 1]
            // Eine Zelle reicht von base − (z + 1)·h bis base + ay + by − z·h.
            val z0 = max(low, Math.floorDiv(base - b, s.h) - 1); val z1 = minOf(SIDE - 1, Math.floorDiv(base + s.ay + s.by - t, s.h) + 1)
            for (z in max(0, z0)..z1) { if (bits shr z and 1 == 0) continue; val k = z shl 8 or col[y shl 4 or x]; val block = w[k]
                if (c == null) { if (!only || block.glows) return true } else cell(c, block, k, x, y, z, px, base - z * s.h) }
        }
        return false
    }

    /** Reicht das Land bis an den Rand des Kastens, liegt der Schaum schon im offenen Meer. */
    private fun shore(c: Canvas?, l: Int, t: Int, r: Int, b: Int): Boolean {
        for (i in 0 until SIDE) for (d in 0..3) { val x = when (d) { 1 -> SIDE; 2 -> -1; else -> i }; val y = when (d) { 0 -> SIDE; 3 -> -1; else -> i }
            if (!land(when (d) { 1 -> SIDE - 1; 2 -> 0; else -> i }, when (d) { 0 -> SIDE - 1; 3 -> 0; else -> i })) continue
            val px = s.px(x, y); val py = s.py(x, y, 1); if (px + s.ax + 2 <= l || px - s.bx - 2 >= r || py - s.h - 2 >= b || py + s.ay + s.by + 2 <= t) continue
            if (c == null) return true; put(c, f.foam(d), px, py) }
        return false
    }

    fun paint(c: Canvas, world: Cubes, l: Int, t: Int, r: Int, b: Int) { look(world); flat.xfermode = null; glow = false; walk(c, l, t, r, b) }
    /** Nur was nachts leuchtet, und davon nur, was man sieht. */
    fun lights(c: Canvas, world: Cubes, l: Int, t: Int, r: Int, b: Int) { look(world); glow = true; walk(c, l, t, r, b); glow = false; flat.xfermode = null }
    fun any(world: Cubes, l: Int, t: Int, r: Int, b: Int): Boolean { look(world); return walk(null, l, t, r, b) }
    fun glows(world: Cubes, l: Int, t: Int, r: Int, b: Int): Boolean { look(world); return walk(null, l, t, r, b, only = true) }
    /** Eine Lage kräftig, der Rest blass. */
    fun marked(c: Canvas, world: Cubes, layer: Int, l: Int, t: Int, r: Int, b: Int, filter: ColorFilter) { mark = layer; pale = filter; paint(c, world, l, t, r, b); mark = -1; pale = null; tone(null) }

    /** Steht vor dieser Stelle der Ansicht etwas, das den Kasten berührt? */
    fun covered(world: Cubes, x: Int, y: Int, z: Int, l: Int, t: Int, r: Int, b: Int): Boolean { look(world); return z < SIDE && walk(null, l, t, r, b, next(x, y), z) || above(null, x, y, z, l, t, r, b) }
    /** Nimmt von einer Figur weg, was hinter Würfeln steckt; hinter Glas bleibt ein Schimmer. Die Figur muss dafür in einer eigenen Ebene des Bildes liegen. */
    fun front(c: Canvas, world: Cubes, x: Int, y: Int, z: Int, l: Int, t: Int, r: Int, b: Int) { look(world); glow = true; cut = true; above(c, x, y, z, l, t, r, b); if (z < SIDE) walk(c, l, t, r, b, next(x, y), z); glow = false; cut = false; flat.xfermode = null }
    private fun next(x: Int, y: Int) = if (y !in 0 until SIDE || x !in 0 until SIDE) 256 else (y shl 4 or x) + 1
    private fun above(c: Canvas?, x: Int, y: Int, z: Int, l: Int, t: Int, r: Int, b: Int): Boolean { if (x !in 0 until SIDE || y !in 0 until SIDE) return false; val px = s.px(x, y); if (px + s.ax + 2 <= l || px - s.bx - 2 >= r) return false; val bits = full[(y + 1) * WIDE + x + 1]
        for (i in z + 1 until SIDE) if (bits shr i and 1 == 1) { val py = s.py(x, y, i); if (py + s.ay + s.by < t || py - s.h > b) continue; if (c == null) return true; val k = i shl 8 or col[y shl 4 or x]; cell(c, w[k], k, x, y, i, px, py) }; return false }
    private fun tone(q: ColorFilter?) { flat.colorFilter = q }

    private fun put(c: Canvas, i: Img, x: Int, y: Int) = c.drawBitmap(i.bitmap, (x + i.x).toFloat(), (y + i.y).toFloat(), flat)
    private fun put(c: Canvas, i: Img, face: Int, mask: Int, x: Int, y: Int) = put(c, f.round(i, face, mask), x, y)

    private fun cell(c: Canvas, b: Block, k: Int, x: Int, y: Int, z: Int, px: Int, py: Int) {
        if (b == Block.SEA) { if (!glow) sea(c, x, y, z, px, py); return }
        if (pale != null) tone(if (z == mark) null else pale)
        if (glow) { val m = if (b.glows && !cut) null else erase; flat.xfermode = m }
        if (b == Block.ROOF) return put(c, f.roof(), px, py)
        if (b == Block.FENCE) return put(c, f.fence((if (rail(x - 1, y, z)) 1 else 0) or (if (rail(x + 1, y, z)) 2 else 0) or (if (rail(x, y - 1, z)) 4 else 0) or if (rail(x, y + 1, z)) 8 else 0), px, py)
        if (open?.get(k) == true) return put(c, f.open, px, py)
        val clear = b.shape == Shape.CLEAR
        val up = !solid(x, y, z + 1) && !(clear && glass(x, y, z + 1)); val fore = !solid(x, y + 1, z) && !(clear && glass(x, y + 1, z)); val side = !solid(x + 1, y, z) && !(clear && glass(x + 1, y, z))
        if (!up && !fore && !side) return
        val left = solid(x - 1, y, z); val back = solid(x, y - 1, z); val free = z > 0 && !solid(x, y, z - 1)
        // Rund wird eine Ecke nur, wo wirklich der Rand des Würfels ist.
        val c0 = if (up && !left && !back) 1 else 0; val c1 = if (up && side && !back) 1 else 0; val c3 = if (up && fore && !left) 1 else 0
        val c4 = if (fore && !left && free) 1 else 0; val c5 = if (fore && side && free) 1 else 0; val c6 = if (side && !back && free) 1 else 0
        val moss = b == Block.EARTH && !solid(x, y, z + 1); val lit = glow && b.glows && !cut
        if (up) { put(c, if (lit) f.lit(b, Face.TOP) else f.face(b, Face.TOP, moss, if (moss) LOOKS[(k * 73 xor (k shr 4) * 31) and 15] else 0), 0, c0 or (c1 shl 1) or (c3 shl 2), px, py)
            if (!glow && !clear) { if (solid(x, y - 1, z + 1)) put(c, f.contact(0), px, py); if (solid(x - 1, y, z + 1)) put(c, f.contact(1), px, py); if (solid(x + 1, y, z + 1)) put(c, f.contact(2), px, py); if (solid(x, y + 1, z + 1)) put(c, f.contact(3), px, py)
                if (solid[(y + 1) * WIDE + x + 1] shr z + 2 != 0) put(c, f.under, px, py) } }
        if (fore) { put(c, if (lit) f.lit(b, Face.FRONT) else f.face(b, Face.FRONT, moss), 1, c3 or (c4 shl 1) or (c5 shl 2), px, py); if (!glow && !clear && z > 0 && solid(x, y + 1, z - 1)) put(c, f.foot(Face.FRONT), px, py) }
        if (side) { put(c, if (lit) f.lit(b, Face.RIGHT) else f.face(b, Face.RIGHT, moss), 2, c1 or (c6 shl 1) or (c5 shl 2), px, py); if (!glow && !clear && z > 0 && solid(x + 1, y, z - 1)) put(c, f.foot(Face.RIGHT), px, py) }
        if (glow && !lit) return
        if (up && fore) put(c, f.edge(0), px, py); if (up && side) put(c, f.edge(1), px, py); if (fore && side) put(c, f.edge(2), px, py)
    }
    private fun rail(x: Int, y: Int, z: Int) = inside(x, y, z) && w[z shl 8 or col[y shl 4 or x]] == Block.FENCE
    private fun glass(x: Int, y: Int, z: Int) = inside(x, y, z) && w[z shl 8 or col[y shl 4 or x]] == Block.GLASS

    /** Das Meer im Kasten ist seicht und hell, so sieht man, wie weit man bauen kann. Wo Land anstösst, liegt Schaum. */
    private fun sea(c: Canvas, x: Int, y: Int, z: Int, px: Int, py: Int) {
        if (z == 1 && !solid(x, y, 2)) {
            var near = false; for (j in -1..1) for (i in -1..1) if (land(x + i, y + j)) near = true
            put(c, f.shallow(near), px, py)
            if (land(x, y - 1)) put(c, f.foam(0), px, py); if (land(x - 1, y)) put(c, f.foam(1), px, py); if (land(x + 1, y)) put(c, f.foam(2), px, py); if (land(x, y + 1)) put(c, f.foam(3), px, py)
        }
        // Neben einem trockenen Loch sieht man das Wasser von der Seite.
        if (!solid(x, y + 1, z)) put(c, f.face(Block.SEA, Face.FRONT), px, py); if (!solid(x + 1, y, z)) put(c, f.face(Block.SEA, Face.RIGHT), px, py)
    }
    private fun land(x: Int, y: Int) = inside(x, y, 0) && full[(y + 1) * WIDE + x + 1].let { it shr 2 and 1 == 1 || it shr 1 and 1 == 1 && w[1 shl 8 or col[y shl 4 or x]] != Block.SEA }

    /** Ein einzelner Würfel an einem Punkt, für alles, was gerade fliegt oder schwebt. Grenzt ein anderer an, fällt diese Fläche weg. */
    fun single(c: Canvas, b: Block, x: Float, y: Float, q: Paint, lit: Boolean = false, up: Boolean = true, fore: Boolean = true, side: Boolean = true, moss: Boolean = b == Block.EARTH) {
        fun put(i: Img) = c.drawBitmap(i.bitmap, x + i.x, y + i.y, q)
        if (b.shape == Shape.SMALL) return put(if (b == Block.ROOF) f.roof() else f.fence(3))
        if (up) put(if (lit) f.lit(b, Face.TOP) else f.face(b, Face.TOP, moss)); if (fore) put(if (lit) f.lit(b, Face.FRONT) else f.face(b, Face.FRONT, moss)); if (side) put(if (lit) f.lit(b, Face.RIGHT) else f.face(b, Face.RIGHT, moss)); if (up && fore) put(f.edge(0)); if (up && side) put(f.edge(1)); if (fore && side) put(f.edge(2))
    }

    private companion object { const val WIDE = SIDE + 2; /** Was auf der Wiese wächst: meistens nichts Besonderes, ab und zu ein Blümchen. */ val LOOKS = intArrayOf(3, 0, 1, 3, 1, 0, 3, 2, 1, 3, 0, 1, 3, 1, 0, 3) }
}
