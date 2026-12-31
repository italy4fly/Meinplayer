package app.meinplayer.wuerfelwelt

import app.meinplayer.spiel.Rect4
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

enum class Zoom { NEAR, FAR }
enum class Face { TOP, FRONT, RIGHT }

/** Wohin das Kind gerade schaut. [x] und [y] sind das Weltfeld in der Mitte. */
data class View(val rot: Int = 0, val zoom: Zoom = Zoom.NEAR, val x: Float = 7.5f, val y: Float = 7.5f)

/** Dreht in Vierteln. Gilt auch für Stellen zwischen zwei Feldern, darum mit Komma. */
fun turnX(rot: Int, x: Float, y: Float) = when (rot and 3) { 0 -> x; 1 -> 15 - y; 2 -> 15 - x; else -> y }
fun turnY(rot: Int, x: Float, y: Float) = when (rot and 3) { 0 -> y; 1 -> x; 2 -> 15 - y; else -> 15 - x }

/**
 * Schräg von oben: Aus Feldern werden Bildpunkte. [u] ist die Breite eines Würfels, alle Schritte sind ganze Bildpunkte, damit nirgends eine Fuge klafft.
 * Sichtbar sind immer genau oben, vorn (+y) und rechts (+x). Gedreht wird die Welt, nicht das Bild.
 */
class Sight(val rot: Int, val u: Int) {
    val ax = (.90f * u).roundToInt(); val ay = (.25f * u).roundToInt()
    val bx = (.45f * u).roundToInt(); val by = (.50f * u).roundToInt()
    val h = (.80f * u).roundToInt()
    val det = (ax * by + ay * bx).toFloat()

    fun turn(cell: Int): Int { val x = cell.cx; val y = cell.cy; return at(when (rot) { 0 -> x; 1 -> 15 - y; 2 -> 15 - x; else -> y }, when (rot) { 0 -> y; 1 -> x; 2 -> 15 - y; else -> 15 - x }, cell.cz) }
    fun world(cell: Int): Int { val x = cell.cx; val y = cell.cy; return at(when (rot) { 0 -> x; 1 -> y; 2 -> 15 - x; else -> 15 - y }, when (rot) { 0 -> y; 1 -> 15 - x; 2 -> 15 - y; else -> x }, cell.cz) }

    /** Die Weltzelle zu einem Feld dieser Ansicht. */
    fun world(x: Int, y: Int, z: Int): Int = world(at(x, y, z))

    /** Eine Stelle im gedrehten Kasten. */
    fun px(x: Int, y: Int) = x * ax - y * bx
    fun py(x: Int, y: Int, z: Int) = x * ay + y * by - z * h
    /** Eine Weltzelle; gemeint ist ihre hintere linke untere Ecke in dieser Ansicht. */
    fun sx(x: Int, y: Int, z: Int): Int { val t = turn(at(x, y, z)); return px(t.cx, t.cy) }
    fun sy(x: Int, y: Int, z: Int): Int { val t = turn(at(x, y, z)); return py(t.cx, t.cy, z) }
    /** Die Mitte des Bodens einer Stelle zwischen den Feldern, für alles, was sich bewegt. */
    fun midX(x: Float, y: Float) = (turnX(rot, x, y) + .5f) * ax - (turnY(rot, x, y) + .5f) * bx
    fun midY(x: Float, y: Float, z: Float) = (turnX(rot, x, y) + .5f) * ay + (turnY(rot, x, y) + .5f) * by - z * h

    /** Was neu zu malen ist, wenn sich diese Zelle ändert: links, oben, rechts, unten. Dazu gehören alle Nachbarn und der Schatten auf dem Boden darunter. */
    fun dirty(cell: Int, w: Cubes, out: IntArray) {
        val t = turn(cell); val x = px(t.cx, t.cy); val y = py(t.cx, t.cy, t.cz)
        out[0] = x - ax - 2 * bx - 2; out[1] = y - ay - by - 2 * h - 2; out[2] = x + 2 * ax + bx + 2; out[3] = y + 2 * (ay + by) + h + 2
        val m = w.mask[cell and 255]; var z = cell.cz - 1; while (z > 0 && m shr z and 1 == 0) z--
        out[3] = max(out[3], py(t.cx, t.cy, z + 1) + ay + by + 2)
    }
}

/** Nichts getroffen: neben der Welt. */
const val MISS = -1
val Int.cell get() = this and 4095
val Int.face get() = Face.entries[this shr 12 and 3]
/** Ganz oben auf einer Seitenfläche. Dort meint der Finger meistens die Oberseite. */
val Int.rim get() = this shr 14 and 1 == 1

/**
 * Welchen Würfel der Bildpunkt trifft. Der Blick wandert von oben in den Kasten hinein, Zelle um Zelle, bis er auf etwas stösst; es wird nichts angelegt.
 * Ein Treffer ist eine Zahl: Weltzelle, Fläche ab Bit 12, oberer Rand in Bit 14.
 */
fun Cubes.pick(s: Sight, px: Float, py: Float): Int {
    val q = py + SIDE * s.h; val fx = (px * s.by + q * s.bx) / s.det; val fy = (s.ax * q - s.ay * px) / s.det
    val kx = s.h * s.bx / s.det; val ky = s.h * s.ax / s.det
    var x = floor(fx).toInt(); var y = floor(fy).toInt(); var z = SIDE - 1; var face = 0
    var tx = (fx - x) / kx; var ty = (fy - y) / ky; var tz = 1f; var t = 0f
    while (x >= 0 && y >= 0 && z >= 0) {
        if (x < SIDE && y < SIDE) { val c = s.world(x, y, z); if (this[c] != Block.AIR) return c or (face shl 12) or if (face != 0 && tz - t > .8f) 1 shl 14 else 0 }
        // Ausserhalb des Kastens ist hier die Oberfläche des offenen Meers.
        else if (z <= 1) return MISS
        if (tz <= tx && tz <= ty) { t = tz; z--; tz += 1; face = 0 } else if (tx <= ty) { t = tx; x--; tx += 1 / kx; face = 2 } else { t = ty; y--; ty += 1 / ky; face = 1 }
    }
    return MISS
}

/** Ist dieser Platz von hier aus verdeckt? Gefragt wird in der Mitte jeder der drei sichtbaren Flächen. */
fun Cubes.hidden(s: Sight, cell: Int): Boolean {
    val v = s.turn(cell); val x = s.px(v.cx, v.cy); val y = s.py(v.cx, v.cy, v.cz)
    return nearer(s, v, x + (s.ax - s.bx) / 2f, y - s.h + (s.ay + s.by) / 2f) && nearer(s, v, x + s.ax / 2f - s.bx, y + s.ay / 2f + s.by - s.h / 2f) && nearer(s, v, x + s.ax - s.bx / 2f, y + s.ay + s.by / 2f - s.h / 2f)
}
/** Wie viele der drei sichtbaren Flächen dieses Platzes etwas verdeckt. */
fun Cubes.veiled(s: Sight, cell: Int): Int {
    val v = s.turn(cell); val x = s.px(v.cx, v.cy); val y = s.py(v.cx, v.cy, v.cz); var n = 0
    if (nearer(s, v, x + (s.ax - s.bx) / 2f, y - s.h + (s.ay + s.by) / 2f)) n++; if (nearer(s, v, x + s.ax / 2f - s.bx, y + s.ay / 2f + s.by - s.h / 2f)) n++; if (nearer(s, v, x + s.ax - s.bx / 2f, y + s.ay + s.by / 2f - s.h / 2f)) n++; return n
}
private fun Cubes.nearer(s: Sight, v: Int, px: Float, py: Float): Boolean { val p = pick(s, px, py); if (p == MISS) return false; val t = s.turn(p.cell); return t != v && t.cx >= v.cx && t.cy >= v.cy && t.cz >= v.cz }

/** Was auf den Bildschirm passt. [free] ist der Teil in dp, den kein Knopf verdeckt. Alle Punkte, die hinein- oder hinausgehen, sind Bildpunkte des Bildschirms. */
class Port(val w: Int, val h: Int, val density: Float, val free: Rect4, val tv: Boolean) {
    /** Auf sehr grossen Bildschirmen wird etwas kleiner gemalt und beim Zeigen vergrössert, damit der Speicher reicht. */
    val scale = Budget.of(w, h, density).scale
    private val k = density * scale
    private val near = nearU(h / density, k)
    /** Weil alle Schritte ganze Bildpunkte sind, wird nachgemessen, ob die Insel wirklich hineinpasst. */
    private val far = min(near, floor(min(free.w / 21.6f, free.h / 16.8f) * k).toInt() + 1).let { u -> var n = u; while (n > 6 && Sight(0, n).run { SIDE * (ax + bx) > free.w * k || SIDE * (ay + by) + 6 * h > free.h * k }) n--; n }
    private val sights = Array(8) { Sight(it and 3, if (it < 4) near else far) }

    /** Die Ansicht in gemalten Bildpunkten; der Bildschirm ist um 1 / [scale] grösser. */
    fun sight(v: View): Sight = sights[(v.rot and 3) + if (v.zoom == Zoom.FAR) 4 else 0]
    /** Wo der Nullpunkt der Ansicht liegt, in gemalten Bildpunkten. */
    fun originX(v: View): Float { val s = sight(v); val m = (free.x + free.w / 2) * k; return (m - if (v.zoom == Zoom.FAR) 8f * (s.ax - s.bx) else s.midX(v.x, v.y)).roundToInt().toFloat() }
    fun originY(v: View): Float { val s = sight(v); val m = (free.y + free.h / 2) * k; return (m - if (v.zoom == Zoom.FAR) 8f * (s.ay + s.by) - 5f * s.h else s.midY(v.x, v.y, GROUND)).roundToInt().toFloat() }
    /** Wo die Mitte einer Zelle auf dem Bildschirm steht. */
    fun screenX(v: View, cell: Int) = (originX(v) + sight(v).midX(cell.cx.toFloat(), cell.cy.toFloat())) / scale
    fun screenY(v: View, cell: Int) = (originY(v) + sight(v).midY(cell.cx.toFloat(), cell.cy.toFloat(), cell.cz + .5f)) / scale
    /** So breit ist ein Würfel auf dem Bildschirm. */
    fun cube(v: View) = sight(v).u / scale

    fun hit(world: Cubes, v: View, x: Float, y: Float): Int = world.pick(sight(v), x * scale - originX(v), y * scale - originY(v))
    /** Das Bild rückt um so viele Bildpunkte. Die Mitte bleibt über der Insel, sie kann also nie verlorengehen; nur wo bis [top] hinauf gebaut ist, darf sie weiter nach hinten, damit man auch die Spitze sieht. */
    fun moved(v: View, dx: Float, dy: Float, top: Int = 0): View {
        if (v.zoom == Zoom.FAR) return v
        val s = sight(v); val x = -dx * scale; val y = -dy * scale
        val tx = turnX(v.rot, v.x, v.y) + (x * s.by + y * s.bx) / s.det; val ty = turnY(v.rot, v.x, v.y) + (s.ax * y - s.ay * x) / s.det
        val up = max(0f, top - GROUND - 1) * s.h / s.det; val cx = tx.coerceIn(EDGE - up * s.bx, 15 - EDGE); val cy = ty.coerceIn(EDGE - up * s.ax, 15 - EDGE)
        return v.copy(x = turnX(4 - v.rot, cx, cy), y = turnY(4 - v.rot, cx, cy))
    }
    /** Schaut das Kind gerade hoch hinauf? Dann liegt die Mitte des Bildes nicht mehr über der Insel. */
    fun lifted(v: View) = turnX(v.rot, v.x, v.y) !in EDGE..15 - EDGE || turnY(v.rot, v.x, v.y) !in EDGE..15 - EDGE
    /** Holt diese Zelle nah in die Mitte. */
    fun around(v: View, cell: Int): View { val n = v.copy(zoom = Zoom.NEAR, x = cell.cx.toFloat(), y = cell.cy.toFloat()); val up = (cell.cz - GROUND) * sight(n).h / scale; return moved(n, 0f, max(0f, up), cell.cz) }

    companion object {
        /** Auf dieser Höhe wird meistens gebaut. */
        const val GROUND = 3f
        private const val EDGE = 2f
        internal fun nearU(dp: Float, k: Float) = ((if (dp < 480) 56 else 64) * k).roundToInt()
    }
}

/** Wie viele Kacheln gleichzeitig bereitliegen dürfen und wie fein gemalt wird. Alles zusammen bleibt unter 48 MB. */
class Budget(val tiles: Int, val scale: Float, val bytes: Long) {
    companion object {
        const val TILE = 256
        const val MOST = 48L * 1024 * 1024
        fun of(w: Int, h: Int, density: Float): Budget { var b: Budget; var i = 0; do b = at(w, h, density, 1f - .1f * i) while (b.bytes > MOST && ++i < 6); return b }
        private fun at(w: Int, h: Int, density: Float, scale: Float): Budget {
            val sw = w * scale; val sh = h * scale; val seen = (ceil(sw / TILE).toInt() + 1) * (ceil(sh / TILE).toInt() + 1); val tiles = (seen * 1.33f).roundToInt()
            val u = Port.nearU(h / density, density * scale).toLong()
            // Kacheln und ihre halb so feinen Leuchtkacheln, selbst wenn jede eine hat, dazu Flächenbilder nah und fern, Meer und altes Bild in halber Auflösung, Figuren, Karten für die Pläne.
            val bytes = (tiles + tiles / 4L) * TILE * TILE * 4 + u * u * 10 * 34 * 5 / 4 + 2 * (sw * sh).toLong() + u * u * 4 * 30 + 9L * 1024 * 1024
            return Budget(tiles, scale, bytes)
        }
    }
}
