package app.meinplayer.inselretter

import android.graphics.CornerPathEffect
import android.graphics.LinearGradient
import android.graphics.Paint as Pen
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Shader
import androidx.core.graphics.withClip
import androidx.core.graphics.withRotation
import androidx.core.graphics.withSave
import androidx.core.graphics.withTranslation
import app.meinplayer.spiel.AMBER
import app.meinplayer.spiel.Brush
import app.meinplayer.spiel.CREAM
import app.meinplayer.spiel.PALETTE
import app.meinplayer.spiel.Sprite
import app.meinplayer.spiel.WHITE
import app.meinplayer.spiel.alpha
import app.meinplayer.spiel.light
import app.meinplayer.spiel.mix
import app.meinplayer.spiel.shade
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

internal const val PLUM = 0xFF2F2440.toInt()
internal const val PI2 = (2 * PI).toFloat()
/** Schräg von oben gesehen ist ein Feld weniger tief als breit. */
const val DEEP = .80f
/** Platz über der obersten Reihe für Bäume und unter der untersten für das Ufer. */
const val ABOVE = .52f
const val BELOW = .34f

/** Die Farben einer Gegend. */
class Tint(val grass: Int, val sand: Int, val cliff: Int, val sea: Int, val leaf: Int)
fun tint(l: Land) = when (l) {
    Land.MEADOW -> Tint(0xFF9BD46F.toInt(), 0xFFF6E3AE.toInt(), 0xFFC79A6B.toInt(), 0xFF4FB9D3.toInt(), 0xFF5DAE58.toInt())
    Land.LAGOON -> Tint(0xFFC9DE86.toInt(), 0xFFFBE9BB.toInt(), 0xFFDDB67C.toInt(), 0xFF38BFC9.toInt(), 0xFF4DB07A.toInt())
    Land.CLIFFS -> Tint(0xFF93C48C.toInt(), 0xFFDAD5CF.toInt(), 0xFF978FA3.toInt(), 0xFF4A9FCB.toInt(), 0xFF3F8F78.toInt())
    Land.ORCHARD -> Tint(0xFFC7D36A.toInt(), 0xFFF5DDA4.toInt(), 0xFFBD845A.toInt(), 0xFF4FB0C6.toInt(), 0xFFE59A47.toInt())
    Land.MIST -> Tint(0xFF9CC3A8.toInt(), 0xFFE2D6DA.toInt(), 0xFF8C7FA6.toInt(), 0xFF6A93C8.toInt(), 0xFF4F8F93.toInt())
}
internal fun rnd(i: Int) = ((i * 1103515245L + 12345 and 0x7fffffff) ushr 11) % 997 / 997f

/** Malt eine Insel von schräg oben. Ein Mass ist eine Feldbreite, y zeigt nach unten. @param u Bildpunkte je Mass */
class IsleArt(val u: Float, val land: Land) : Brush() {
    private val t = tint(land)
    private fun unit(w: Float, h: Float, ox: Float, oy: Float, draw: () -> Unit) = sprite(w * u, h * u, ox * u, oy * u) { c.scale(u, u); draw() }
    private fun thing(draw: () -> Unit) = unit(1.7f, 2.2f, .85f, 1.55f, draw)
    private fun shine(x: Float, y: Float, r: Float, col: Int, a: Float) { fill(WHITE); p.shader = RadialGradient(x, y, r, intArrayOf(alpha(col, a), alpha(col, a * .3f), alpha(col, 0f)), floatArrayOf(0f, .45f, 1f), Shader.TileMode.CLAMP); c.drawCircle(x, y, r, p) }
    private fun shadow(x: Float, y: Float, rx: Float, ry: Float) = oval(fill(alpha(0xFF2A4A3A.toInt(), .20f)), x, y, rx, ry)
    /** Eine weiche Linie, die sich wie Wasser schlängelt. */
    private fun wave(x: Float, y: Float, w: Float, col: Int, a: Float, wide: Float = .025f) { path.rewind(); path.moveTo(x - w, y); path.quadTo(x - w * .5f, y - w * .22f, x, y); path.quadTo(x + w * .5f, y + w * .22f, x + w, y); c.drawPath(path, line(alpha(col, a), wide)) }

    // --- Das Meer und das Land ---

    /** Nur das Meer. Es ist überall weich, darum genügt es halb so gross. */
    fun sea(w: Float, h: Float, half: Boolean): android.graphics.Bitmap = sprite(w, h, 0f, 0f, if (half) .5f else 1f) { sea(w, h) }.bitmap
    /** Das Land mit seinem Ufer und allem Flachen darauf. Der Nullpunkt ist das linke obere Eck von Feld 0. */
    fun land(isle: Isle, grid: Boolean): Sprite = unit(COLS + 1.6f, ROWS * DEEP + 1.6f, .8f, .7f) { ground(isle, grid); flat(isle) }
    /** Eine kleine Ansicht der ganzen Insel für Seekarte und Regal, ohne Meer. [w] und [h] in Bildpunkten. */
    fun card(isle: Isle, w: Float, h: Float, crew: CrewArt, happy: Boolean = false): android.graphics.Bitmap = sprite(w, h, 0f, 0f) {
        val x = (w - COLS * u) / 2; val y = (h - (ROWS * DEEP + ABOVE + BELOW) * u) / 2 + ABOVE * u
        c.withTranslation(x, y) { c.withSave { scale(u, u); ground(isle, false); flat(isle) }; val to = c
            for (i in 0 until CELLS) { val px = (i.col + .5f) * u; val py = (i.row + .5f) * DEEP * u; val g = isle.grounds[i]
                fun put(s: Sprite) = to.drawBitmap(s.bitmap, px - s.x, py - s.y, null)
                stand(g, i)?.let { put(it) }; if (g == Ground.FOG) { put(fog(0)); put(fog(1)) }; if (g == Ground.DRAW) isle.grounds.getOrNull(i - 1)?.let { put(raised(it != Ground.DRAW)) }; if (g == Ground.FERRY && isle.grounds.indexOf(Ground.FERRY) == i) put(raft())
            }
            // Die Tiere zuletzt und grösser, als sie dort wären: Um sie geht es.
            for (f in isle.friends) { val s = crew.beast(f.beast, if (happy) Mood.HAPPY else Mood.WAIT); to.drawBitmap(s.bitmap, (f.cell.col + .5f) * u - s.x, (f.cell.row + .72f) * DEEP * u - s.y, null) } }
    }.bitmap
    /** Was auf einem Feld aufrecht steht und sich nicht bewegt. */
    fun stand(g: Ground, i: Int): Sprite? = when (g) { Ground.TREE -> tree(i); Ground.ROCK -> rock(i); Ground.EARTH -> mound(false, i); Ground.HOUSE -> house(i); Ground.APPLES -> apples(); Ground.BLANKETS -> blankets(); Ground.BALL -> toy(1.1f); Ground.LANTERNS -> lanterns(); Ground.CRANK -> crank(); else -> null }
    /** Brücken, Häfen und Fährseile liegen flach da und gehören zum Boden. */
    private fun flat(isle: Isle) { val to = c; for (i in 0 until CELLS) { val g = isle.grounds[i]; val x = i.col + .5f; val y = (i.row + .5f) * DEEP; val across = isle.across(i)
        fun put(s: Sprite, x: Float, y: Float) { to.withSave { translate(x, y); scale(1 / u, 1 / u); drawBitmap(s.bitmap, -s.x, -s.y, null) } }
        when (g) { Ground.BRIDGE -> put(bridge(across), x, y); Ground.START -> put(harbour(false), x, y); Ground.SECOND -> put(harbour(true), x, y)
            Ground.FERRY -> { val d = if (across) Dir.LEFT else Dir.UP; if (d.from(i)?.let { isle.grounds[it] } != Ground.FERRY) { var n = 1; while (true) { val q = i + n * if (across) 1 else COLS; if (q >= CELLS || across && q.row != i.row || isle.grounds[q] != Ground.FERRY) break; n++ }; put(rope(n, across), if (across) i.col.toFloat() else x, if (across) y else i.row * DEEP) } }
            else -> Unit }; c = to } }

    fun sea(w: Float, h: Float) {
        fill(WHITE); p.shader = LinearGradient(0f, 0f, 0f, h, intArrayOf(light(t.sea, .16f), t.sea, shade(t.sea, .10f)), null, Shader.TileMode.CLAMP); c.drawRect(0f, 0f, w + 2, h + 2, p)
        // Licht auf dem Wasser: grosse weiche Flecken, darüber kleine Wellen.
        for (i in 0..8) { val r = h * (.18f + .2f * rnd(i * 3)); val x = rnd(i * 7 + 1) * w; val y = rnd(i * 5 + 2) * h; fill(WHITE); p.shader = RadialGradient(x, y, r, alpha(light(t.sea, .55f), .22f), alpha(t.sea, 0f), Shader.TileMode.CLAMP); c.drawCircle(x, y, r, p) }
        c.withSave { scale(u, u); for (i in 0..58) wave(rnd(i * 11 + 3) * w / u, rnd(i * 13 + 5) * h / u, .09f + .10f * rnd(i), if (i % 3 == 0) shade(t.sea, .3f) else WHITE, if (i % 3 == 0) .16f else .26f) }
    }

    /** Die Küste: rundherum um alle Landfelder, mit kleinen Buchten statt Ecken. */
    private fun coast(isle: Isle): Path {
        fun firm(x: Int, y: Int) = x in 0 until COLS && y in 0 until ROWS && !isle.grounds[cell(x, y)].wet
        // Jede Kante zwischen Land und Wasser einmal, das Land immer rechts davon.
        val edges = LinkedHashMap<Pair<Int, Int>, ArrayList<Dir>>(); fun edge(x: Int, y: Int, d: Dir) { edges.getOrPut(x to y) { ArrayList() } += d }
        for (y in 0 until ROWS) for (x in 0 until COLS) if (firm(x, y)) { if (!firm(x, y - 1)) edge(x, y, Dir.RIGHT); if (!firm(x + 1, y)) edge(x + 1, y, Dir.DOWN); if (!firm(x, y + 1)) edge(x + 1, y + 1, Dir.LEFT); if (!firm(x - 1, y)) edge(x, y + 1, Dir.UP) }
        val out = Path(); val turn = listOf(Dir.UP, Dir.RIGHT, Dir.DOWN, Dir.LEFT)
        while (edges.isNotEmpty()) {
            val pts = ArrayList<Float>(); val first = edges.keys.first(); var at = first; var d = edges[at]!!.first(); var was: Dir? = null
            do {
                // Berühren sich zwei Inseln nur an einer Ecke, bleiben sie zwei Inseln.
                val open = edges[at]!!; was?.let { w -> d = (1 downTo -1).map { turn[(turn.indexOf(w) + it + 4) % 4] }.first { it in open } }; open -= d; if (open.isEmpty()) edges -= at
                val nx = d.dy.toFloat(); val ny = -d.dx.toFloat(); val px = was?.dy?.toFloat() ?: 0f; val py = -(was?.dx?.toFloat() ?: 0f)
                pts += at.first + (nx + if (px == nx) 0f else px) * .10f; pts += at.second + (ny + if (py == ny) 0f else py) * .10f
                // Jede Kante wölbt sich ein wenig anders hinaus, darum sieht keine Küste nach Kästchen aus.
                for ((i, f) in floatArrayOf(.33f, .67f).withIndex()) { val q = .05f + .11f * rnd(at.first * 31 + at.second * 7 + d.ordinal * 3 + i * 5); pts += at.first + d.dx * f + nx * q; pts += at.second + d.dy * f + ny * q }
                at = at.first + d.dx to at.second + d.dy; was = d
            } while (at != first || edges[at]?.let { o -> was?.let { w -> (1 downTo -1).any { turn[(turn.indexOf(w) + it + 4) % 4] in o } } } == true)
            val n = pts.size / 2
            fun x(i: Int) = pts[i % n * 2]
            fun y(i: Int) = pts[i % n * 2 + 1] * DEEP
            out.moveTo((x(0) + x(1)) / 2, (y(0) + y(1)) / 2); for (i in 1..n) out.quadTo(x(i), y(i), (x(i) + x(i + 1)) / 2, (y(i) + y(i + 1)) / 2); out.close()
        }
        // Teiche laufen andersherum; so bleibt in ihnen Wasser.
        out.fillType = Path.FillType.EVEN_ODD; return out
    }

    fun ground(isle: Isle, grid: Boolean) {
        val r = coast(isle)
        // Im Wasser sieht man die Felder nur ganz zart, damit man sie beim Schwimmen zählen kann.
        if (grid) for (i in 0 until CELLS) if (isle.grounds[i].wet) rect(fill(alpha(WHITE, if ((i.col + i.row) % 2 == 0) .13f else .06f)), i.col + .05f, i.row * DEEP + .04f, i.col + .95f, (i.row + 1) * DEEP - .04f, .2f)
        for ((wide, a) in listOf(1.05f to .16f, .72f to .20f, .44f to .28f)) { c.withTranslation(0f, .10f) { drawPath(r, line(alpha(light(t.sea, .62f), a), wide)) } }
        c.withTranslation(0f, .27f) { drawPath(r, line(alpha(WHITE, .75f), .10f)) }
        c.withTranslation(.03f, .30f) { drawPath(r, fill(alpha(shade(t.sea, .5f), .30f))) }
        for (i in 6 downTo 1) c.withTranslation(0f, i * .038f) { drawPath(r, fill(if (i == 6) shade(t.cliff, .24f) else if (i == 3) shade(t.cliff, .02f) else shade(t.cliff, .11f))) }
        c.drawPath(r, fill(t.sand))
        c.withClip(r) {
            drawPath(r, fade(0f, ROWS * DEEP, light(t.grass, .10f), shade(t.grass, .03f)))
            if (grid) for (i in 0 until CELLS) if (!isle.grounds[i].wet && (i.col + i.row) % 2 == 0) rect(fill(alpha(WHITE, .17f)), i.col + .03f, i.row * DEEP + .02f, i.col + .97f, (i.row + 1) * DEEP - .02f, .16f)
            drawPath(r, line(alpha(shade(t.grass, .3f), .28f), .27f)); drawPath(r, line(t.sand, .20f)); drawPath(r, line(light(t.sand, .5f), .07f))
        }
        for (i in 0 until CELLS) { val g = isle.grounds[i]; val x = i.col.toFloat(); val y = i.row * DEEP
            if (g == Ground.LAND && isle.friend(i) == null) meadow(i, x, y) else if (!g.wet && g != Ground.START && g != Ground.SECOND) for (k in 0..1) tuft(x + .16f + k * .66f, y + .68f, .8f) }
    }

    private fun tuft(x: Float, y: Float, s: Float) { val col = shade(t.grass, .24f); for (i in -1..1) { path.rewind(); path.moveTo(x + i * .025f * s, y); path.quadTo(x + i * .035f * s, y - .07f * s, x + i * .075f * s, y - .13f * s); c.drawPath(path, line(col, .022f * s)) } }
    private fun bloom(x: Float, y: Float, s: Float, col: Int) { for (i in 0..4) dot(fill(col), x + cos(i * PI2 / 5) * .036f * s, y + sin(i * PI2 / 5) * .030f * s, .026f * s); dot(fill(if (col == PALETTE[1]) WHITE else AMBER), x, y, .021f * s) }
    /** Kleinigkeiten auf der Wiese. Die Mitte bleibt frei, dort fährt jemand. */
    private fun meadow(i: Int, x: Float, y: Float) {
        val n = (rnd(i * 17 + land.ordinal * 5) * 7).toInt(); val a = x + .2f + rnd(i) * .1f; val b = y + .20f + rnd(i * 3) * .06f
        tuft(x + .78f, y + .30f + rnd(i * 9) * .3f, .9f)
        when (n) {
            0, 1 -> { bloom(a, b, 1f, PALETTE[(i * 3) % 7]); bloom(a + .10f, b + .07f, .8f, light(PALETTE[(i * 3) % 7], .3f)); tuft(a - .05f, b + .13f, .8f) }
            2 -> { oval(fill(alpha(PLUM, .12f)), a + .01f, b + .035f, .085f, .035f); oval(ball(a, b, .08f, 0xFFCFC9C6.toInt()), a, b, .08f, .055f); oval(ball(a + .10f, b + .03f, .05f, 0xFFDCD7D2.toInt()), a + .10f, b + .03f, .05f, .035f) }
            3 -> if (land == Land.LAGOON) shell(a, b) else { tuft(a, b + .05f, 1.1f); tuft(a + .12f, b, .8f) }
            4 -> { bloom(x + .8f, y + .62f, 1f, if (land == Land.MIST) 0xFFC9B8F2.toInt() else WHITE); bloom(x + .88f, y + .55f, .7f, if (land == Land.MIST) 0xFFC9B8F2.toInt() else WHITE) }
            5 -> if (land == Land.ORCHARD) for (k in 0..2) c.withRotation(k * 50f, a + k * .07f, b + k % 2 * .06f) { oval(fill(if (k == 1) 0xFFE0703F.toInt() else 0xFFEDA83F.toInt()), a + k * .07f, b + k % 2 * .06f, .035f, .02f) } else shroom(a, b + .08f, if (land == Land.MIST) 0xFF9E7FCB.toInt() else PALETTE[0])
            else -> tuft(a, b + .08f, 1f)
        }
    }
    private fun shell(x: Float, y: Float) { path.rewind(); path.moveTo(x, y + .05f); path.cubicTo(x - .11f, y + .01f, x - .07f, y - .08f, x, y - .075f); path.cubicTo(x + .07f, y - .08f, x + .11f, y + .01f, x, y + .05f); c.drawPath(path, fill(0xFFF7B5A6.toInt())); for (k in -1..1) c.drawLine(x, y + .04f, x + k * .035f, y - .05f, line(0xFFE48E84.toInt(), .010f)) }
    private fun shroom(x: Float, y: Float, col: Int) { rect(fill(CREAM), x - .02f, y - .08f, x + .02f, y, .015f); path.rewind(); path.moveTo(x - .065f, y - .065f); path.cubicTo(x - .06f, y - .16f, x + .06f, y - .16f, x + .065f, y - .065f); path.close(); c.drawPath(path, fill(col)); dot(fill(alpha(WHITE, .85f)), x - .02f, y - .1f, .011f); dot(fill(alpha(WHITE, .85f)), x + .025f, y - .085f, .009f) }

    // --- Was auf den Feldern steht. Der Nullpunkt ist die Mitte des Feldes am Boden. ---

    /** Hohe Dinge stehen unten im Feld und nicht zu gross da, sonst verdeckten sie, was dahinter wartet. */
    private fun low(down: Float, size: Float) { c.translate(0f, down); c.scale(size, size) }
    fun tree(n: Int) = thing { low(.17f, .84f); when (land) { Land.LAGOON -> palm(n); Land.CLIFFS -> fir(n); else -> leafy(n) } }
    private fun crown(cx: Float, cy: Float, s: Float, col: Int) {
        val blobs = listOf(Triple(-.24f, .06f, .21f), Triple(.24f, .05f, .21f), Triple(-.12f, -.16f, .23f), Triple(.14f, -.17f, .22f), Triple(0f, .08f, .27f), Triple(0f, -.02f, .26f))
        for ((x, y, r) in blobs) dot(fill(shade(col, .20f)), cx + x * s, cy + y * s + .035f * s, r * s)
        for ((x, y, r) in blobs) dot(fade(cy - .4f * s, cy + .32f * s, light(col, .16f), col), cx + x * s, cy + y * s, r * s)
        for ((x, y) in listOf(-.2f to -.18f, .06f to -.26f, -.05f to 0f, .22f to -.04f, -.3f to .08f)) c.drawArc(cx + x * s - .07f * s, cy + y * s - .05f * s, cx + x * s + .07f * s, cy + y * s + .07f * s, 195f, 130f, false, line(alpha(light(col, .5f), .7f), .022f * s))
    }
    private fun leafy(n: Int) {
        val s = .92f + n % 3 * .05f; shadow(.05f, .04f, .36f, .13f)
        path.rewind(); path.moveTo(-.07f, .03f); path.quadTo(-.05f, -.2f, -.06f, -.42f); path.lineTo(.06f, -.42f); path.quadTo(.05f, -.2f, .09f, .03f); path.quadTo(0f, .07f, -.07f, .03f); c.drawPath(path, fade(-.4f, .05f, 0xFF8A5C3B.toInt(), 0xFFA97448.toInt()))
        crown(0f, -.58f, s, if (land == Land.ORCHARD) listOf(0xFFE8963F.toInt(), 0xFFDE7344.toInt(), 0xFFEBB44A.toInt())[n % 3] else if (n % 3 == 1) light(t.leaf, .10f) else t.leaf)
        // Ein Vogelhäuschen oder ein Nest, damit jeder zweite Baum bewohnt aussieht.
        if (n % 4 == 0) { rect(fill(0xFFEFC27A.toInt()), -.07f, -.42f, .07f, -.27f, .02f); poly(fill(PALETTE[0]), soft(.01f), -.10f, -.41f, 0f, -.51f, .10f, -.41f); dot(fill(PLUM), 0f, -.35f, .026f) }
    }
    private fun palm(n: Int) {
        val k = if (n % 2 == 0) 1 else -1; shadow(.04f * k, .03f, .30f, .10f); val tx = .16f * k; val ty = -.78f
        path.rewind(); path.moveTo(-.02f * k, .02f); path.quadTo(-.05f * k, -.42f, tx, ty); c.drawPath(path, line(0xFFB98553.toInt(), .11f)); c.drawPath(path, line(0xFFD0A06B.toInt(), .06f))
        for (i in 0..5) { val f = i / 6f; val x = (1 - f) * (1 - f) * -.02f * k + 2 * f * (1 - f) * -.05f * k + f * f * tx; val y = (1 - f) * (1 - f) * .02f + 2 * f * (1 - f) * -.42f + f * f * ty; c.drawLine(x - .05f, y, x + .05f, y - .012f, line(alpha(0xFF8A5C3B.toInt(), .5f), .014f)) }
        for (pass in 0..1) for (a in intArrayOf(-168, -132, -92, -48, -12, 22, 196)) { val r = a * PI.toFloat() / 180; val ex = tx + cos(r) * .44f; val ey = ty + sin(r) * .30f + .14f; val dy = if (pass == 0) .025f else 0f
            path.rewind(); path.moveTo(tx, ty + dy); path.quadTo(tx + cos(r) * .26f, ty + sin(r) * .34f - .06f + dy, ex, ey + dy); path.quadTo(tx + cos(r) * .20f, ty + sin(r) * .20f + .09f + dy, tx, ty + .03f + dy); path.close(); c.drawPath(path, if (pass == 0) fill(shade(t.leaf, .22f)) else fade(ty - .3f, ty + .3f, light(t.leaf, .22f), t.leaf)) }
        for (i in 0..1) dot(ball(tx - .05f + i * .10f, ty + .06f, .055f, 0xFF9A6438.toInt()), tx - .05f + i * .10f, ty + .06f, .055f)
    }
    private fun fir(n: Int) {
        shadow(.05f, .04f, .33f, .12f); rect(fill(0xFF8A5C3B.toInt()), -.05f, -.2f, .05f, .03f, .02f); val h = 1.02f + n % 3 * .07f
        for (i in 0..2) { val b = -.10f - i * .25f; val w = .36f - i * .08f; poly(fill(shade(t.leaf, .2f)), soft(.06f), -w, b + .03f, 0f, b - h * .42f + .03f, w, b + .03f); poly(fade(b - h * .42f, b, light(t.leaf, .18f), t.leaf), soft(.06f), -w, b, 0f, b - h * .42f, w, b); poly(fill(alpha(WHITE, .75f)), soft(.03f), -w * .32f, b - h * .27f, 0f, b - h * .42f, w * .32f, b - h * .27f, w * .1f, b - h * .24f, 0f, b - h * .28f, -w * .12f, b - h * .24f) }
    }

    fun rock(n: Int) = thing {
        low(.10f, .94f)
        val col = if (land == Land.LAGOON) 0xFFC7B29A.toInt() else if (land == Land.MIST) 0xFF9A93B4.toInt() else 0xFFABA6B4.toInt(); val m = if (n % 2 == 0) 1f else -1f
        shadow(.04f, .06f, .47f, .16f); c.scale(m, 1f)
        fun peak(x: Float, w: Float, h: Float, b: Float) { poly(fade(b - h, b, light(col, .22f), shade(col, .12f)), soft(.09f), x - w, b, x - w * .62f, b - h * .62f, x - w * .1f, b - h, x + w * .46f, b - h * .70f, x + w, b); poly(fill(alpha(shade(col, .34f), .38f)), soft(.06f), x + w * .1f, b - .01f, x + w * .02f, b - h * .94f, x + w * .46f, b - h * .70f, x + w * .98f, b - .01f)
            poly(fill(alpha(WHITE, .5f)), soft(.05f), x - w * .52f, b - h * .62f, x - w * .1f, b - h * .97f, x + w * .02f, b - h * .92f, x - w * .3f, b - h * .55f) }
        peak(.20f, .26f, .56f, .02f); peak(-.13f, .31f, .84f, .05f); peak(.10f, .22f, .30f, .13f)
        // Tritte im Stein: Hier kann man hinaufklettern.
        for (i in 0..2) c.drawArc(-.26f + i * .05f, -.22f - i * .17f, -.10f + i * .05f, -.13f - i * .17f, 200f, 140f, false, line(alpha(shade(col, .5f), .55f), .020f)); oval(fill(shade(t.grass, .12f)), -.3f, .06f, .10f, .035f); oval(fill(shade(t.grass, .05f)), .30f, .07f, .09f, .03f)
    }

    /** Ein Erdhügel. [open]: Ein Tunnel führt schon hindurch. */
    fun mound(open: Boolean, n: Int = 0) = thing {
        low(.10f, .96f); if (n % 2 == 1) c.scale(-1f, 1f); val col = 0xFFB07C50.toInt(); if (!open) shadow(.03f, .08f, .47f, .16f)
        if (open) { for (k in intArrayOf(-1, 1)) { oval(ball(k * .38f, .02f - .06f * k, .16f, col), k * .38f, .02f - .06f * k, .13f, .11f); oval(fill(light(col, .2f)), k * .36f, -.04f - .06f * k, .05f, .03f) }; oval(fill(alpha(col, .45f)), 0f, .03f, .30f, .15f); for (i in 0..5) dot(fill(shade(col, .14f)), -.22f + i * .09f, .05f + (i % 2) * .06f - .04f, .022f); return@thing }
        path.rewind(); path.moveTo(-.48f, .10f); path.cubicTo(-.42f, -.44f, -.18f, -.60f, .02f, -.60f); path.cubicTo(.24f, -.60f, .42f, -.40f, .48f, .10f); path.quadTo(0f, .20f, -.48f, .10f); val dome = Path(path); c.drawPath(dome, fade(-.6f, .15f, light(col, .20f), shade(col, .14f)))
        c.withClip(dome) { for (i in 0..12) { val x = -.42f + rnd(i * 5) * .84f; val y = -.42f + rnd(i * 7 + 1) * .5f; oval(fill(if (i % 3 == 0) light(col, .32f) else shade(col, .20f)), x, y, .035f, .025f) }; oval(fill(t.grass), 0f, -.60f, .26f, .12f); for (i in -2..2) dot(fill(t.grass), i * .10f, -.51f + abs(i) * .012f, .05f) }
        for (i in -1..1) tuft(i * .10f, -.60f + abs(i) * .03f, 1f); c.drawLine(.05f, -.62f, .07f, -.80f, line(shade(t.grass, .35f), .018f)); bloom(.07f, -.82f, 1.3f, PALETTE[(n * 3 + 6) % 7])
        // Ab und zu schaut ein Regenwurm heraus, er wartet auf nichts Bestimmtes.
        if (n % 3 != 0) return@thing
        path.rewind(); path.moveTo(-.24f, -.12f); path.quadTo(-.28f, -.24f, -.18f, -.25f); c.drawPath(path, line(0xFFF2A79B.toInt(), .05f)); dot(fill(PLUM), -.175f, -.262f, .010f)
    }

    /** Eine Nebelbank. Sie wird in zwei Lagen gemalt, die sich langsam gegeneinander bewegen. */
    fun fog(layer: Int) = thing {
        val col = if (land == Land.MIST) 0xFFE4E0F4.toInt() else 0xFFEFF4F8.toInt()
        val q = if (layer == 0) listOf(floatArrayOf(-.30f, -.04f, .26f), floatArrayOf(.28f, -.02f, .27f), floatArrayOf(0f, -.10f, .30f), floatArrayOf(0f, .10f, .26f)) else listOf(floatArrayOf(-.18f, -.30f, .22f), floatArrayOf(.16f, -.34f, .20f), floatArrayOf(-.36f, .10f, .15f), floatArrayOf(.38f, .12f, .14f), floatArrayOf(.02f, .02f, .24f))
        for (b in q) { fill(WHITE); p.shader = RadialGradient(b[0], b[1], b[2] * 1.45f, intArrayOf(alpha(col, .92f), alpha(col, .72f), alpha(col, 0f)), floatArrayOf(0f, .55f, 1f), Shader.TileMode.CLAMP); c.drawOval(b[0] - b[2] * 1.45f, b[1] - b[2] * 1.1f, b[0] + b[2] * 1.45f, b[1] + b[2] * 1.1f, p) }
        if (layer == 1) for ((x, y, w) in listOf(Triple(-.12f, -.20f, .16f), Triple(.14f, .02f, .2f))) wave(x, y, w, 0xFFB9B2DA.toInt(), .55f, .03f)
    }
    /** Wo der Nebel weg ist, bleibt ein kleines Licht stehen. */
    fun lamp() = thing { shine(-.36f, -.26f, .34f, 0xFFFFE39A.toInt(), .7f); lantern(-.36f, -.05f, .9f) }
    fun lantern(x: Float, y: Float, s: Float) {
        rect(fill(0xFF6B5A7E.toInt()), x - .075f * s, y - .03f * s, x + .075f * s, y + .01f * s, .015f * s); rect(fade(y - .2f * s, y, 0xFFFFF3B8.toInt(), 0xFFFFC54F.toInt()), x - .058f * s, y - .18f * s, x + .058f * s, y - .03f * s, .03f * s)
        c.drawLine(x, y - .18f * s, x, y - .03f * s, line(alpha(0xFF6B5A7E.toInt(), .6f), .012f * s)); poly(fill(0xFF6B5A7E.toInt()), soft(.01f), x - .08f * s, y - .175f * s, x, y - .25f * s, x + .08f * s, y - .175f * s); c.drawArc(x - .03f * s, y - .30f * s, x + .03f * s, y - .23f * s, 180f, 180f, false, line(0xFF6B5A7E.toInt(), .014f * s))
    }

    fun bridge(across: Boolean, col: Int = 0xFFC68F5C.toInt()) = thing {
        if (across) {
            for (k in intArrayOf(-1, 1)) for (i in 0..1) { val x = -.28f + i * .56f; val y = k * .24f; rect(fill(shade(col, .35f)), x - .035f, y - .02f, x + .035f, y + .26f, .03f); oval(fill(alpha(WHITE, .5f)), x, y + .26f, .08f, .025f) }
            rect(fill(alpha(0xFF1E5C78.toInt(), .25f)), -.52f, .04f, .52f, .42f, .04f); rect(fill(shade(col, .34f)), -.53f, -.22f, .53f, .33f, .03f)
            for (i in 0..5) { val x = -.53f + i * .1768f; rect(fade(-.25f, .27f, light(col, .20f + (i % 2) * .08f), light(col, (i % 2) * .06f)), x + .006f, -.26f, x + .171f, .27f, .025f); for (k in intArrayOf(-1, 1)) dot(fill(shade(col, .4f)), x + .088f, k * .20f + .01f, .011f) }
            for (k in intArrayOf(0, 1)) { val y = if (k == 0) -.24f else .28f; for (i in 0..2) { val x = -.5f + i * .5f; rect(fade(y - .18f, y, light(col, .1f), shade(col, .2f)), x - .028f, y - .17f, x + .028f, y + .02f, .02f) }; path.rewind(); path.moveTo(-.5f, y - .14f); path.quadTo(-.25f, y - .08f, 0f, y - .14f); path.quadTo(.25f, y - .08f, .5f, y - .14f); c.drawPath(path, line(0xFFF3E2C0.toInt(), .030f)) }
        } else {
            for (k in intArrayOf(-1, 1)) { rect(fill(shade(col, .35f)), k * .30f - .035f, .1f, k * .30f + .035f, .52f, .03f) }
            rect(fill(shade(col, .34f)), -.31f, -.42f, .31f, .48f, .03f)
            for (i in 0..4) { val y = -.43f + i * .172f; rect(fade(y, y + .17f, light(col, .22f + (i % 2) * .08f), light(col, (i % 2) * .08f)), -.32f, y + .006f, .32f, y + .165f, .025f); for (k in intArrayOf(-1, 1)) dot(fill(shade(col, .4f)), k * .25f, y + .085f, .011f) }
            for (k in intArrayOf(-1, 1)) { for (i in 0..1) { val y = -.36f + i * .74f; rect(fade(y - .18f, y, light(col, .1f), shade(col, .2f)), k * .32f - .028f, y - .16f, k * .32f + .028f, y + .02f, .02f) }; path.rewind(); path.moveTo(k * .32f, -.50f); path.quadTo(k * .34f, -.08f, k * .32f, .24f); c.drawPath(path, line(0xFFF3E2C0.toInt(), .030f)) }
        }
    }
    /** Die Hälfte der Zugbrücke, die noch hochgeklappt am Ufer steht. Sie zeigt zur Seite, auf der das Land liegt. */
    fun raised(left: Boolean) = thing {
        val k = if (left) 1f else -1f; c.scale(k, 1f)
        for (y in floatArrayOf(-.22f, .22f)) { rect(fade(y - .62f, y, light(BLUE, .12f), shade(BLUE, .2f)), -.50f, y - .62f, -.42f, y + .10f, .03f); dot(ball(-.46f, y - .64f, .06f, AMBER), -.46f, y - .64f, .055f) }
        poly(fade(-.95f, .1f, light(BLUE, .3f), BLUE), soft(.03f), -.40f, .20f, -.24f, -.62f, -.24f, -.98f, -.40f, -.20f); for (i in 1..4) { val f = i / 5f; c.drawLine(-.40f + .16f * f, .20f - .82f * f, -.40f + .16f * f, -.20f - .78f * f, line(shade(BLUE, .25f), .02f)) }
        for (y in floatArrayOf(-.22f, .22f)) c.drawLine(-.46f, y - .58f, -.25f, y * .82f - .80f, line(0xFFF3E2C0.toInt(), .024f))
        for (i in 0..2) wave(-.05f + i * .20f, .12f - i * .12f, .08f, WHITE, .4f)
    }
    fun lowered(across: Boolean) = bridge(across, BLUE)
    /** Die Kurbel hat dieselbe Farbe wie die Zugbrücke, so gehört beides sichtbar zusammen. */
    fun crank() = thing {
        shadow(-.26f, -.05f, .16f, .06f); rect(fade(-.55f, -.05f, light(BLUE, .1f), shade(BLUE, .2f)), -.33f, -.52f, -.21f, -.05f, .04f); rect(fill(0xFFC68F5C.toInt()), -.40f, -.10f, -.14f, -.02f, .03f)
        dot(fill(shade(AMBER, .2f)), -.27f, -.50f, .17f); dot(ball(-.27f, -.51f, .16f, AMBER), -.27f, -.51f, .16f); dot(fill(t.grass), -.27f, -.51f, .10f); dot(fill(light(t.sea, .3f)), -.27f, -.51f, .0f); for (i in 0..2) { val a = i * PI2 / 3 - .5f; c.drawLine(-.27f, -.51f, -.27f + cos(a) * .13f, -.51f + sin(a) * .13f, line(AMBER, .04f)) }; dot(fill(shade(AMBER, .35f)), -.27f, -.51f, .035f)
    }

    /** Das Seil der Fähre von Pfosten zu Pfosten, über [n] Felder. */
    fun rope(n: Int, across: Boolean) = unit(n + 1.2f, n * DEEP + 1.6f, .6f, .8f) {
        val ex = if (across) n.toFloat() else 0f; val ey = if (across) 0f else n * DEEP
        for ((x, y) in listOf(0f to 0f, ex to ey)) { rect(fade(-.4f + y, .2f + y, 0xFFC68F5C.toInt(), 0xFF7F5636.toInt()), x - .045f, y - .52f, x + .045f, y + .04f, .03f); oval(fill(alpha(WHITE, .5f)), x, y + .04f, .1f, .03f); dot(ball(x, y - .53f, .06f, PALETTE[0]), x, y - .53f, .055f) }
        path.rewind(); path.moveTo(0f, -.44f); path.quadTo(ex / 2, ey / 2 - .30f, ex, ey - .44f); c.drawPath(path, line(0xFFF3E2C0.toInt(), .026f))
    }
    fun raft() = thing {
        val col = 0xFFD79A5B.toInt(); oval(fill(alpha(0xFF1E5C78.toInt(), .28f)), .02f, .16f, .52f, .26f); for (k in intArrayOf(-1, 1)) for (i in 0..1) { val x = -.27f + i * .54f; oval(fade(.0f, .3f, 0xFFE8604C.toInt(), 0xFFB5432F.toInt()), x, k * .17f + .10f, .14f, .09f) }
        rect(fill(shade(col, .32f)), -.47f, -.22f, .47f, .24f, .06f); for (i in 0..5) rect(fade(-.26f, .18f, light(col, .22f + (i % 2) * .08f), light(col, (i % 2) * .06f)), -.47f + i * .157f, -.27f, -.32f + i * .157f, .17f, .03f); c.drawLine(-.44f, .12f, .44f, .12f, line(shade(col, .3f), .03f)); c.drawLine(-.44f, -.22f, .44f, -.22f, line(shade(col, .3f), .03f))
        c.drawLine(-.42f, -.2f, -.42f, -.92f, line(0xFFB07B4A.toInt(), .045f)); poly(fade(-.95f, -.65f, light(AMBER, .2f), AMBER), soft(.03f), -.40f, -.92f, -.10f, -.82f, -.40f, -.70f); dot(ball(-.42f, -.58f, .07f, 0xFFF3C54E.toInt()), -.36f, -.56f, .06f); dot(fill(shade(AMBER, .4f)), -.36f, -.50f, .02f)
    }

    fun house(n: Int) = thing {
        low(.14f, .88f)
        val wall = listOf(0xFFFFF0D6.toInt(), 0xFFFBE0D2.toInt(), 0xFFE3EEF4.toInt())[n % 3]; val roof = listOf(PALETTE[0], PALETTE[4], PALETTE[5])[n % 3]
        shadow(.06f, .0f, .50f, .14f); rect(fade(-.62f, -.02f, wall, shade(wall, .10f)), -.36f, -.62f, .36f, -.02f, .05f); rect(fill(alpha(0xFFB08B6A.toInt(), .5f)), -.36f, -.10f, .36f, -.02f, .03f)
        rect(fill(0xFFB5654A.toInt()), .16f, -1.18f, .27f, -.82f, .02f); rect(fill(light(0xFFB5654A.toInt(), .2f)), .14f, -1.20f, .29f, -1.13f, .02f)
        poly(fill(shade(roof, .28f)), soft(.06f), -.48f, -.52f, -.28f, -1.04f, .28f, -1.04f, .48f, -.52f); val r = Path(); r.moveTo(-.48f, -.56f); r.lineTo(-.28f, -1.08f); r.lineTo(.28f, -1.08f); r.lineTo(.48f, -.56f); r.close(); poly(fade(-1.1f, -.55f, light(roof, .22f), roof), soft(.06f), -.48f, -.56f, -.28f, -1.08f, .28f, -1.08f, .48f, -.56f)
        r.rewind(); r.moveTo(-.42f, -.585f); r.lineTo(-.26f, -1.06f); r.lineTo(.26f, -1.06f); r.lineTo(.42f, -.585f); r.close(); c.withClip(r) { for (j in 0..2) for (i in 0..5) { val x = -.52f + i * .19f + (j % 2) * .095f; val y = -1.02f + j * .16f; c.drawArc(x, y, x + .19f, y + .15f, 10f, 160f, false, line(alpha(shade(roof, .3f), .7f), .018f)) } }
        // Die Tür steht offen, drinnen ist es warm.
        rect(fill(0xFF9A6540.toInt()), -.15f, -.42f, .09f, -.02f, .11f); rect(fade(-.4f, 0f, 0xFFFFD98A.toInt(), 0xFFF2B45E.toInt()), -.115f, -.385f, .055f, -.02f, .085f)
        rect(fill(0xFF9A6540.toInt()), .16f, -.44f, .31f, -.26f, .03f); rect(fill(0xFFFFE9A8.toInt()), .18f, -.42f, .29f, -.28f, .02f); c.drawLine(.235f, -.42f, .235f, -.28f, line(0xFF9A6540.toInt(), .014f)); rect(fill(0xFFB07B4A.toInt()), .14f, -.25f, .33f, -.20f, .02f); for (i in 0..2) bloom(.17f + i * .065f, -.27f, .9f, PALETTE[(n + i * 2) % 7])
        rect(fill(light(t.sand, .3f)), -.16f, -.02f, .10f, .05f, .02f)
    }

    fun apples() = thing {
        low(.14f, .88f)
        shadow(.05f, -.08f, .42f, .12f); rect(fade(-.5f, -.05f, 0xFF8A5C3B.toInt(), 0xFFA97448.toInt()), -.07f, -.5f, .07f, -.05f, .04f); crown(0f, -.70f, 1.04f, 0xFF6DB85A.toInt())
        for ((x, y) in listOf(-.30f to -.62f, -.14f to -.86f, .10f to -.68f, .28f to -.78f, -.04f to -.52f, .32f to -.56f, .12f to -.98f)) apple(x, y, .066f)
        crate(.29f, .04f); for (i in 0..2) apple(.20f + i * .09f, -.11f - (i % 2) * .03f, .055f); crateFront(.29f, .04f)
    }
    fun apple(x: Float, y: Float, r: Float) { dot(ball(x, y, r, PALETTE[0]), x, y, r); dot(fill(alpha(WHITE, .7f)), x - r * .35f, y - r * .4f, r * .2f); c.drawLine(x, y - r * .8f, x + r * .2f, y - r * 1.35f, line(0xFF7A5232.toInt(), r * .22f)); oval(fill(PALETTE[2]), x + r * .55f, y - r * 1.15f, r * .42f, r * .22f) }
    private fun crate(x: Float, y: Float) { rect(fill(0xFF7F5636.toInt()), x - .19f, y - .17f, x + .19f, y + .02f, .02f) }
    private fun crateFront(x: Float, y: Float) { for (i in 0..1) rect(fade(y - .12f, y, 0xFFDDAE74.toInt(), 0xFFC08A55.toInt()), x - .20f, y - .12f + i * .07f, x + .20f, y - .055f + i * .07f, .015f); for (k in intArrayOf(-1, 1)) rect(fill(0xFFB07B4A.toInt()), x + k * .17f - .022f, y - .14f, x + k * .17f + .022f, y + .02f, .012f) }
    /** Decken auf der Wäscheleine. */
    fun blankets() = thing {
        shadow(0f, -.06f, .44f, .08f); for (k in intArrayOf(-1, 1)) { rect(fade(-.9f, 0f, 0xFFC68F5C.toInt(), 0xFF8A5C3B.toInt()), k * .42f - .03f, -.86f, k * .42f + .03f, -.04f, .02f); dot(fill(0xFFC68F5C.toInt()), k * .42f, -.87f, .045f) }
        path.rewind(); path.moveTo(-.42f, -.80f); path.quadTo(0f, -.70f, .42f, -.80f); c.drawPath(path, line(CREAM, .022f))
        for (i in 0..1) { val x = -.35f + i * .36f; val col = if (i == 0) PALETTE[4] else PALETTE[6]; c.withRotation(if (i == 0) 2f else -2f, x + .17f, -.76f) { rect(fade(-.76f, -.3f, light(col, .2f), col), x, -.76f, x + .33f, -.30f, .03f); for (j in 0..2) c.drawLine(x + .02f, -.64f + j * .13f, x + .31f, -.64f + j * .13f, line(alpha(CREAM, .8f), .028f)); for (j in 0..5) c.drawLine(x + .03f + j * .054f, -.30f, x + .03f + j * .054f, -.265f, line(light(col, .3f), .016f)) } }
        crate(.02f, .10f); for (i in 0..2) blanket(-.12f + i * .02f, -.11f - i * .055f, .28f, PALETTE[(i * 2 + 1) % 7]); crateFront(.02f, .10f)
    }
    fun blanket(x: Float, y: Float, w: Float, col: Int) { rect(fade(y, y + w * .30f, light(col, .22f), col), x, y, x + w, y + w * .30f, w * .10f); c.drawLine(x + w * .12f, y + w * .15f, x + w * .88f, y + w * .15f, line(alpha(CREAM, .85f), w * .07f)) }
    fun toy(s: Float = 1f) = thing { shadow(.02f, .03f, .17f * s, .06f * s); toy(0f, -.13f * s, .16f * s) }
    fun toy(x: Float, y: Float, r: Float) { val b = Path(); b.addCircle(x, y, r, Path.Direction.CW); dot(fill(CREAM), x, y, r); c.withClip(b) { for (i in 0..2) { val a = i * PI2 / 3 + .3f; path.rewind(); path.moveTo(x, y - r * .1f); path.lineTo(x + cos(a) * r * 1.4f, y + sin(a) * r * 1.4f); path.lineTo(x + cos(a + PI2 / 6) * r * 1.4f, y + sin(a + PI2 / 6) * r * 1.4f); path.close(); drawPath(path, fill(listOf(PALETTE[0], PALETTE[4], AMBER)[i])) } }; dot(fill(CREAM), x, y - r * .1f, r * .22f); fill(WHITE); p.shader = RadialGradient(x - r * .35f, y - r * .45f, r * 1.7f, intArrayOf(alpha(WHITE, .5f), alpha(WHITE, 0f), alpha(PLUM, .22f)), floatArrayOf(0f, .5f, 1f), Shader.TileMode.CLAMP); c.drawCircle(x, y, r, p) }
    fun lanterns() = thing { shadow(0f, 0f, .40f, .12f); shine(0f, -.34f, .62f, 0xFFFFE39A.toInt(), .55f); c.drawLine(-.36f, .02f, -.36f, -.72f, line(0xFF8A5C3B.toInt(), .05f)); path.rewind(); path.moveTo(-.36f, -.72f); path.quadTo(-.32f, -.86f, -.08f, -.82f); c.drawPath(path, line(0xFF8A5C3B.toInt(), .045f)); lantern(-.08f, -.52f, 1.25f); crate(.12f, .06f); for (i in 0..2) lantern(-.0f + i * .125f, -.06f, .95f); crateFront(.12f, .06f) }

    /** Der Hafen: ein runder Steg mit Wimpel. [second] ist der Platz für den zweiten Helfer. */
    fun harbour(second: Boolean) = thing {
        val col = 0xFFD6A46C.toInt(); oval(fill(shade(col, .34f)), 0f, .05f, .45f, .33f); oval(fade(-.3f, .3f, light(col, .30f), col), 0f, 0f, .45f, .33f); for (i in -2..2) { val y = i * .115f; val w = .45f * kotlin.math.sqrt((1 - (y / .33f) * (y / .33f)).coerceAtLeast(0f)); c.drawLine(-w + .02f, y, w - .02f, y, line(alpha(shade(col, .4f), .5f), .014f)) }
        c.drawOval(-.33f, -.235f, .33f, .235f, line(if (second) PALETTE[3] else PALETTE[0], .045f)); c.drawOval(-.33f, -.235f, .33f, .235f, Pen(line(CREAM, .045f)).apply { pathEffect = android.graphics.DashPathEffect(floatArrayOf(.13f, .15f), 0f); strokeCap = Pen.Cap.BUTT })
        c.drawLine(-.40f, -.06f, -.40f, -.98f, line(CREAM, .05f)); dot(ball(-.40f, -1.0f, .05f, AMBER), -.40f, -1.0f, .045f); val f = if (second) PALETTE[3] else PALETTE[0]
        path.rewind(); path.moveTo(-.38f, -.96f); path.quadTo(-.22f, -1.02f, -.06f, -.88f); path.quadTo(-.22f, -.84f, -.38f, -.74f); path.close(); c.drawPath(path, fade(-1f, -.74f, light(f, .2f), f)); dot(fill(CREAM), -.29f, -.88f, .04f)
    }
    /** Was auf dem Wagen liegt oder in der Wunschblase steht, einzeln und gross genug zum Zählen. */
    fun goods(g: Goods, r: Float) = unit(r * 2.6f, r * 2.6f, r * 1.3f, r * 1.3f) { when (g) { Goods.APPLE -> apple(0f, r * .12f, r * .82f); Goods.BLANKET -> { blanket(-r * .95f, r * .1f, r * 1.9f, PALETTE[4]); blanket(-r * .85f, -r * .45f, r * 1.7f, light(PALETTE[4], .25f)) }; Goods.BALL -> toy(0f, 0f, r * .92f); Goods.LANTERN -> { shine(0f, 0f, r * 1.3f, 0xFFFFE39A.toInt(), .6f); lantern(0f, r * .85f, r * 6.6f) } } }

    /** Schaum rund um einen Wagen, der schwimmt. */
    fun foam() = thing { oval(fill(alpha(t.sea, .55f)), 0f, -.02f, .47f, .13f); c.drawArc(-.50f, -.15f, .50f, .13f, 0f, 360f, false, line(alpha(WHITE, .85f), .035f)); for (k in intArrayOf(-1, 1)) wave(k * .52f, .08f, .10f, WHITE, .8f, .03f) }
    /** Der Schatten einer Wolke, der ganz langsam über die Insel zieht. */
    fun shadow() = unit(3.2f, 1.8f, 1.6f, .9f) { for ((x, y, r) in listOf(Triple(-.7f, .1f, .62f), Triple(.0f, -.1f, .75f), Triple(.75f, .1f, .60f))) { fill(WHITE); p.shader = RadialGradient(x, y, r, intArrayOf(alpha(0xFF1D3A5A.toInt(), .13f), alpha(0xFF1D3A5A.toInt(), .09f), alpha(0xFF1D3A5A.toInt(), 0f)), floatArrayOf(0f, .5f, 1f), Shader.TileMode.CLAMP); c.drawOval(x - r, y - r * .8f, x + r, y + r * .8f, p) } }
    fun petal(i: Int) = unit(.16f, .16f, .08f, .08f) { c.withRotation(35f, 0f, 0f) { oval(fill(light(PALETTE[i], .15f)), 0f, 0f, .065f, .038f) } }
    fun gull() = unit(.6f, .4f, .3f, .2f) { path.rewind(); path.moveTo(-.24f, -.06f); path.quadTo(-.12f, -.15f, 0f, .02f); path.quadTo(.12f, -.15f, .24f, -.06f); c.drawPath(path, line(alpha(0xFF1D3A5A.toInt(), .12f), .075f)); c.translate(0f, -.03f); c.drawPath(path, line(WHITE, .055f)) }
    /** Ein Stück Wiese, als Vorschlag für einen Weg. */
    fun patch() = thing { rect(fill(t.sand), -.46f, -.36f, .46f, .36f, .16f); rect(fill(light(t.grass, .1f)), -.40f, -.31f, .40f, .30f, .14f); tuft(-.18f, .05f, 1f); tuft(.16f, -.06f, 1f) }

    companion object { const val BLUE = 0xFF5B8FD6.toInt() }
}
