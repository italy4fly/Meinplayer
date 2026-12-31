package app.meinplayer.wuerfelwelt

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Shader
import androidx.core.graphics.createBitmap
import androidx.core.graphics.withSave
import app.meinplayer.spiel.Brush
import app.meinplayer.spiel.WHITE
import app.meinplayer.spiel.alpha
import app.meinplayer.spiel.light
import app.meinplayer.spiel.mix
import app.meinplayer.spiel.shade
import java.util.concurrent.atomic.AtomicReferenceArray
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

/** Ein fertiges Teil eines Würfels. [x] und [y] sagen, wo seine linke obere Ecke liegt, gemessen von der hinteren linken unteren Ecke der Zelle. */
class Img(val bitmap: Bitmap, val x: Int, val y: Int) { internal var key = 0 }

/** Die Rahmen um eine Zelle: ein Platz, wohin etwas kommt; ein Würfel, den die Schaufel meint; dasselbe, wenn etwas davorsteht. */
enum class Ring { PUT, DIG, PUT_HIDDEN, DIG_HIDDEN, PLACE }

/** Die Grundfarbe jedes Materials. */
internal fun tint(b: Block): Int = when (b) {
    Block.AIR -> 0; Block.SEA -> 0xFF7FD6DE.toInt(); Block.BED -> 0xFF7D86AE.toInt()
    Block.EARTH -> 0xFFC2917A.toInt(); Block.SAND -> 0xFFF4DEA9.toInt(); Block.STONE -> 0xFFB4B3C8.toInt(); Block.TRUNK -> 0xFFB9826A.toInt(); Block.LEAF -> 0xFF58AE74.toInt(); Block.WATER -> 0xFF62BDEB.toInt(); Block.SPARK -> 0xFFA97BDD.toInt()
    Block.PLANK -> 0xFFE8BD82.toInt(); Block.FENCE -> 0xFFDDA869.toInt(); Block.ROOF -> 0xFFC4545C.toInt(); Block.GLASS -> 0xFFBFE9F5.toInt(); Block.BRICK -> 0xFFD07F66.toInt(); Block.LAMP -> 0xFFF6C660.toInt(); Block.CLOUD -> 0xFFF1F6FF.toInt()
    Block.RED -> 0xFFEB6352.toInt(); Block.YELLOW -> 0xFFFBCB55.toInt(); Block.BLUE -> 0xFF4F8FE6.toInt(); Block.WHITE -> 0xFFFCF7EC.toInt(); Block.ORANGE -> 0xFFF79A4E.toInt(); Block.GREEN -> 0xFF7CC548.toInt(); Block.LILAC -> 0xFFA184E0.toInt()
}
internal const val MOSS = 0xFF9AD57C.toInt()

/**
 * Alle Würfelbilder in einer Grösse. Alles sieht aus wie aus Filz genäht: gepolsterte Flächen, runde Ecken, weiche Fugen, damit man Würfel zählen kann, und eine Wiese aus runden Moospolstern.
 * Jede Fläche wird einmal gemalt und dann nur noch hingestellt. Gemalt wird erst, was gebraucht wird; mehrere Fäden dürfen gleichzeitig fragen.
 */
class Faces(val s: Sight) : Brush() {
    private val u = s.u.toFloat(); private val ax = s.ax.toFloat(); private val ay = s.ay.toFloat(); private val bx = s.bx.toFloat(); private val by = s.by.toFloat(); private val h = s.h.toFloat()
    /** Zu jedem Teil acht Plätze: ohne runde Ecken und mit jeder Auswahl davon. */
    private val made = AtomicReferenceArray<Img>(SIZE * 8)
    private fun part(key: Int, make: () -> Img): Img = made[key * 8] ?: synchronized(this) { made[key * 8] ?: make().also { it.key = key * 8; made[key * 8] = it } }
    /** Dieselbe Fläche mit runden Ecken. Auch das wird einmal gemalt: Ein Umriss am Rand eines Ausschnitts käme sonst nicht immer gleich heraus. */
    fun round(i: Img, face: Int, mask: Int): Img = if (mask == 0) i else made[i.key + mask] ?: synchronized(this) { made[i.key + mask] ?: Img(createBitmap(i.bitmap.width, i.bitmap.height), i.x, i.y).also { n -> val q = Paint(Paint.ANTI_ALIAS_FLAG); q.shader = BitmapShader(i.bitmap, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply { setLocalMatrix(Matrix().apply { setTranslate(i.x.toFloat(), i.y.toFloat()) }) }
        Canvas(n.bitmap).run { translate(-i.x.toFloat(), -i.y.toFloat()); drawPath(shapes[face][mask], q) }; made[i.key + mask] = n } }
    /** So viele Bytes belegen die Bilder bis jetzt. */
    val bytes: Int get() { var n = 0; for (i in 0 until SIZE * 8) n += made[i]?.bitmap?.allocationByteCount ?: 0; return n }

    /** Eine Fläche. [look] gibt es nur bei der Wiese: Büschel, Blümchen oder nichts. */
    fun face(b: Block, f: Face, moss: Boolean = false, look: Int = 0): Img = if (moss) part(MOSSY + if (f == Face.TOP) look else 4 + f.ordinal) { if (f == Face.TOP) moss(look) else cushion(f) } else part(b.ordinal * 3 + f.ordinal) { side(b, f, false) }
    /** Dasselbe, aber von innen beleuchtet. Nur für das, was nachts leuchtet. */
    fun lit(b: Block, f: Face): Img = part(LIT + (when (b) { Block.LAMP -> 0; Block.SPARK -> 1; else -> 2 }) * 3 + f.ordinal) { side(b, f, true) }
    fun roof(): Img = part(SMALL) { peak() }
    /** Ein Zaun reicht seinen Nachbarn die Latten. [to]: 1 links, 2 rechts, 4 hinten, 8 vorn. */
    fun fence(to: Int): Img = part(FENCE + to) { fence(to and 1 != 0, to and 2 != 0, to and 4 != 0, to and 8 != 0) }
    /** Der Schatten am Fuss eines höheren Nachbarn: 0 hinten, 1 links, 2 rechts, 3 vorn. */
    fun contact(i: Int): Img = part(CONTACT + i) { plain(Face.TOP) { val (x, y) = when (i) { 0 -> 0f to 1f; 1 -> 1f to 0f; 2 -> -1f to 0f; else -> 0f to -1f }; val x0 = if (i == 2) 1f else 0f; val y0 = if (i == 3) 1f else 0f
        fill(WHITE); p.shader = LinearGradient(x0, y0, x0 + x * .46f, y0 + y * .46f, intArrayOf(alpha(DUSK, .36f), alpha(DUSK, .13f), 0x002A2350), floatArrayOf(0f, .45f, 1f), Shader.TileMode.CLAMP); c.drawRect(-.02f, -.02f, 1.02f, 1.02f, p) } }
    /** Der Schatten am Fuss einer Wand, die auf etwas steht. */
    fun foot(f: Face): Img = part(CONTACT + 3 + f.ordinal) { plain(f) { c.drawRect(-.02f, .55f, 1.02f, 1.02f, fade(.55f, 1f, 0x002A2350, alpha(DUSK, .20f))) } }
    /** Schatten von etwas, das darüber schwebt. */
    val under: Img get() = part(CONTACT + 6) { plain(Face.TOP) { c.drawRect(-.02f, -.02f, 1.02f, 1.02f, fill(alpha(DUSK, .18f))) } }
    /** Das Licht auf der runden Kante zwischen zwei Flächen desselben Würfels: 0 oben-vorn, 1 oben-rechts, 2 vorn-rechts. */
    fun edge(i: Int): Img = part(EDGE + i) { val x0 = if (i == 0) -bx else ax - bx; val y0 = if (i == 0) by - h else ay + by - h; val x1 = when (i) { 0 -> ax - bx; 1 -> ax; else -> ax - bx }; val y1 = when (i) { 0 -> ay + by - h; 1 -> ay - h; else -> ay + by }
        // In der Mitte treffen sich alle drei, zum Rand hin hören sie auf, bevor die Ecke rund wird.
        val a = if (i == 0) .24f else .03f; val b = if (i == 0) .97f else .76f
        image(-bx - 3, -h - 3, ax + 3, ay + by + 3) { for ((w, k) in listOf(.15f to .12f, .10f to .14f, .045f to .20f)) c.drawLine(x0 + (x1 - x0) * a, y0 + (y1 - y0) * a, x0 + (x1 - x0) * b, y0 + (y1 - y0) * b, line(alpha(WHITE, if (i == 2) k * .7f else k), w * u)) } }
    /** Schaum am Ufer, Reihenfolge wie bei [contact]. */
    fun foam(i: Int): Img = part(EDGE + 3 + i) { plain(Face.TOP) { c.withSave { when (i) { 1 -> { rotate(-90f, .5f, .5f); scale(-1f, 1f, .5f, .5f) }; 2 -> rotate(90f, .5f, .5f); 3 -> rotate(180f, .5f, .5f) }
        for ((a, d) in listOf(.30f to .17f, .85f to .075f)) { path.rewind(); path.moveTo(-.03f, -.03f); path.lineTo(-.03f, d); for (k in 0..3) path.quadTo(k * .25f + .125f, d + .08f + .03f * (k % 2), (k + 1) * .25f + if (k == 3) .03f else 0f, d); path.lineTo(1.03f, -.03f); path.close(); c.drawPath(path, fill(alpha(WHITE, a))) } } } }
    /** Das seichte Wasser rund um die Insel. Nah am Ufer ist es heller. */
    fun shallow(near: Boolean): Img = part(EDGE + if (near) 7 else 8) { plain(Face.TOP) { c.drawRect(-.008f, -.008f, 1.008f, 1.008f, fill(alpha(if (near) 0xFFC4F5E6.toInt() else 0xFFB9F0EA.toInt(), if (near) .42f else .27f))); rect(fill(alpha(WHITE, .07f)), .05f, .05f, .95f, .95f, .2f); for ((x, y) in listOf(.26f to .36f, .60f to .70f)) { path.rewind(); path.moveTo(x - .10f, y); path.quadTo(x, y - .07f, x + .10f, y); c.drawPath(path, line(alpha(WHITE, .32f), .028f)) } } }

    fun ring(r: Ring): Img = part(RING + r.ordinal) { val dig = r == Ring.DIG || r == Ring.DIG_HIDDEN; val dash = if (r == Ring.PUT_HIDDEN || r == Ring.DIG_HIDDEN) DashPathEffect(floatArrayOf(u * .17f, u * .13f), 0f) else null; val thin = r == Ring.PLACE
        whole { if (thin) c.drawPath(outline, fill(alpha(0xFFFFFBEA.toInt(), .26f)))
            for ((w, col) in listOf((if (thin) .095f else .13f) to alpha(0xFF24365C.toInt(), if (thin) .55f else .85f), (if (thin) .055f else .072f) to if (dig) 0xFFFFC04D.toInt() else WHITE)) { val q = line(col, w * u); q.pathEffect = dash; c.drawPath(outline, q); q.alpha = q.alpha * (if (thin) 4 else 3) / 5; q.strokeWidth = w * u * .6f; c.drawPath(inner, q) } } }
    /** Ein leeres Feld im Muster: ein helles Kissen mit drei Punkten. Was hierher gehört, findet das Kind selbst heraus. */
    val open: Img get() = part(RING + 5) { whole { c.drawPath(outline, fill(0xFFFFF6E4.toInt())); val q = line(0xFF8F7FB8.toInt(), u * .055f); q.pathEffect = DashPathEffect(floatArrayOf(u * .13f, u * .11f), 0f); c.drawPath(outline, q); c.drawPath(inner, line(alpha(0xFF8F7FB8.toInt(), .35f), u * .035f)); for (i in -1..1) { val k = .5f + i * .24f; dot(fill(0xFF8F7FB8.toInt()), -bx + k * ax, by - h / 2 + k * ay, u * .062f) } } }
    private fun whole(draw: () -> Unit) = image(-bx - u * .1f, -h - u * .1f, ax + u * .1f, ay + by + u * .1f, draw)

    // --- Umrisse ---

    private val corner = floatArrayOf(0f, -h, ax, ay - h, ax - bx, ay + by - h, -bx, by - h, -bx, by, ax - bx, ay + by, ax, ay)
    /** Die Ecken jeder Fläche, als Nummern in [corner], im Uhrzeigersinn. */
    private val around = arrayOf(intArrayOf(0, 1, 2, 3), intArrayOf(3, 2, 5, 4), intArrayOf(2, 1, 6, 5))
    /** Welche Ecken am Rand des Würfels liegen können, je mit ihren zwei Nachbarn am Rand. */
    private val round = arrayOf(intArrayOf(0, 1, 3), intArrayOf(3, 4, 5), intArrayOf(1, 6, 5)); private val rims = arrayOf(3 to 1, 0 to 6, -1 to -1, 0 to 4, 3 to 5, 4 to 6, 1 to 5)
    private fun fx(i: Int) = corner[i * 2]; private fun fy(i: Int) = corner[i * 2 + 1]
    private fun poly(vararg i: Int) = Path().apply { moveTo(fx(i[0]), fy(i[0])); for (k in 1 until i.size) lineTo(fx(i[k]), fy(i[k])); close() }
    /** Was an einer runden Ecke wegfällt. */
    private fun cut(i: Int) = Path().apply { val (a, b) = rims[i]; val r = .20f * u; val mx = (ax - bx) / 2; val my = (ay + by) / 2 - h / 2; val x = fx(i); val y = fy(i); val ox = (x - mx) * .3f; val oy = (y - my) * .3f
        val da = hypot(fx(a) - x, fy(a) - y); val db = hypot(fx(b) - x, fy(b) - y); val x0 = x + (fx(a) - x) * r / da; val y0 = y + (fy(a) - y) * r / da; val x1 = x + (fx(b) - x) * r / db; val y1 = y + (fy(b) - y) * r / db
        // Bis über den Rand hinaus, der Überstand soll auch weg.
        val ex = (x0 - x) * .05f; val ey = (y0 - y) * .05f; val gx = (x1 - x) * .05f; val gy = (y1 - y) * .05f
        moveTo(x0 + ex + ox * .12f, y0 + ey + oy * .12f); lineTo(x0, y0); quadTo(x, y, x1, y1); lineTo(x1 + gx + ox * .12f, y1 + gy + oy * .12f); lineTo(x + ox, y + oy); close() }
    /** Je Fläche und je Auswahl runder Ecken der Umriss, bezogen auf die Zelle. Auswahl 7 heisst: alle rund. */
    private val shapes: Array<Array<Path>> = Array(3) { f -> val whole = Path(); val q = poly(*around[f]); fill(0); p.style = Paint.Style.FILL_AND_STROKE; p.strokeWidth = LAP * 2; p.strokeJoin = Paint.Join.MITER; p.getFillPath(q, whole); whole.op(q, Path.Op.UNION)
        Array(8) { m -> Path(whole).apply { for (k in 0..2) if (m shr k and 1 == 1) op(cut(round[f][k]), Path.Op.DIFFERENCE) } } }
    /** Der ganze Würfel als Umriss, mit runden Ecken, für Geister und Rahmen. */
    val outline = Path().apply { for (f in 0..2) op(shapes[f][7], Path.Op.UNION) }
    /** Derselbe Umriss für ein spitzes Dach. */
    val tent = Path().apply { moveTo((ax - bx) / 2, (ay + by) / 2 - h); lineTo(fx(6), fy(6)); lineTo(fx(5), fy(5)); lineTo(fx(4), fy(4)); close() }
    /** Die drei Kanten in der Mitte. */
    val inner = Path().apply { moveTo(fx(3), fy(3)); lineTo(fx(2), fy(2)); lineTo(fx(1), fy(1)); moveTo(fx(2), fy(2)); lineTo(fx(5), fy(5)) }

    // --- Malen ---

    private fun image(l: Float, t: Float, r: Float, b: Float, draw: () -> Unit): Img { val x = kotlin.math.floor(l).toInt(); val y = kotlin.math.floor(t).toInt(); val bmp = createBitmap(kotlin.math.ceil(r).toInt() - x, kotlin.math.ceil(b).toInt() - y); c = Canvas(bmp); c.translate(-x.toFloat(), -y.toFloat()); draw(); return Img(bmp, x, y) }
    private fun frame(f: Face, draw: () -> Unit) = when (f) { Face.TOP -> image(-bx - 2, -h - 2, ax + 2, ay + by - h + 2, draw); Face.FRONT -> image(-bx - 2, by - h - 2, ax - bx + 2, ay + by + 2, draw); Face.RIGHT -> image(ax - bx - 2, ay - h - 2, ax + 2, ay + by + 2, draw) }
    /** Ab hier ist die Fläche ein Quadrat von 0 bis 1, Zeichnen ist dann überall gleich einfach. Auf den Seiten ist 0 oben. */
    private fun unit(f: Face) = c.concat(Matrix().apply { setValues(when (f) { Face.TOP -> floatArrayOf(ax, -bx, 0f, ay, by, -h, 0f, 0f, 1f); Face.FRONT -> floatArrayOf(ax, 0f, -bx, ay, h, by - h, 0f, 0f, 1f); Face.RIGHT -> floatArrayOf(bx, 0f, ax - bx, -by, h, ay + by - h, 0f, 0f, 1f) }) })
    private val atop = Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_ATOP) }
    private inline fun layer(body: () -> Unit) { val n = c.saveLayer(null, atop); body(); c.restoreToCount(n) }
    /** Eine gepolsterte Fläche mit weicher Fuge ringsum, darauf das Muster. */
    private fun paint(f: Face, col: Int, seam: Float = .20f, pattern: (Int) -> Unit): Img = frame(f) { val k = tone(f, col)
        c.drawPath(shapes[f.ordinal][0], fill(shade(k, seam)))
        layer { unit(f); rect(fill(shade(k, seam * .45f)), .014f, .014f, .986f, .986f, .17f); rect(fade(.03f, .97f, light(k, if (f == Face.TOP) .10f else .05f), if (f == Face.TOP) k else shade(k, .05f)), .036f, .036f, .964f, .964f, .17f)
            pattern(k); c.drawLine(.17f, .085f, .83f, .085f, line(alpha(WHITE, if (f == Face.TOP) .26f else .16f), .035f)) } }
    /** Ohne Grund, nur ein Hauch: Schatten, Schaum, seichtes Wasser. */
    private fun plain(f: Face, draw: () -> Unit): Img = frame(f) { unit(f); draw() }

    private fun side(b: Block, f: Face, lit: Boolean): Img = when (b) { Block.GLASS -> glass(f, lit); Block.SEA -> paint(f, 0xFF6CC9DC.toInt(), .08f) { for (i in 0..1) wave(.32f + i * .34f, .3f + i * .28f, .16f, alpha(WHITE, .4f)) }; else -> paint(f, if (lit) light(tint(b), .22f) else tint(b), if (b == Block.CLOUD) .10f else .20f) { k -> stuff(b, f, k, lit) } }

    private fun wave(x: Float, y: Float, w: Float, col: Int) { path.rewind(); path.moveTo(x - w, y); path.quadTo(x - w / 2, y - w * .55f, x, y); path.quadTo(x + w / 2, y + w * .55f, x + w, y); c.drawPath(path, line(col, .035f)) }
    private fun fluff(k: Int, seed: Int, n: Int = 16) { val r = Random(seed); repeat(n) { val x = .1f + r.nextFloat() * .8f; val y = .12f + r.nextFloat() * .76f; val a = r.nextFloat() * 6.28f; val l = .035f + r.nextFloat() * .035f; path.rewind(); path.moveTo(x, y); path.quadTo(x + cos(a) * l, y + sin(a) * l, x + cos(a + .9f) * l * 1.6f, y + sin(a + .9f) * l * 1.6f); c.drawPath(path, line(alpha(if (it % 2 == 0) WHITE else shade(k, .5f), .13f), .014f)) } }

    /** Das Muster jedes Materials. */
    private fun stuff(b: Block, f: Face, k: Int, lit: Boolean = false) { val top = f == Face.TOP; val turn = if (f == Face.RIGHT) 1 else 0
        when (b) {
            // Drei Lagen Filz übereinander, mit hellem Faden zusammengenäht.
            Block.EARTH -> { for ((y, q) in listOf(.36f to mix(k, 0xFFF3D3A6.toInt(), .38f), .67f to mix(k, 0xFF7E5566.toInt(), .34f))) { path.rewind(); path.moveTo(.04f, y); path.cubicTo(.32f, y - .10f, .66f, y + .10f, .96f, y); path.lineTo(.96f, .80f); path.quadTo(.96f, .96f, .80f, .96f); path.lineTo(.20f, .96f); path.quadTo(.04f, .96f, .04f, .80f); path.close(); c.drawPath(path, fill(q)) }
                for (y in listOf(.36f, .67f)) { path.rewind(); path.moveTo(.07f, y); path.cubicTo(.32f, y - .10f, .66f, y + .10f, .93f, y); c.drawPath(path, thread(alpha(0xFFFFF1DA.toInt(), .75f))) }; fluff(k, 3 + turn, 10) }
            Block.SAND -> { for (i in 0..2) wave(.40f + (i + turn) % 2 * .18f, .27f + i * .23f, .21f, alpha(shade(k, .34f), .30f)); for ((x, y) in listOf(.2f to .42f, .78f to .30f, .30f to .78f, .84f to .68f)) dot(fill(alpha(shade(k, .30f), .40f)), x, y, .020f) }
            Block.STONE -> { val q = light(k, .20f); val d = shade(k, .13f)
                fun slab(x: Float, y: Float, w: Float, t: Float) { rect(fill(d), x, y + .018f, x + w, y + t + .018f, .085f); rect(fill(q), x, y, x + w, y + t, .085f) }
                if (turn == 0) { slab(.15f, .19f, .36f, .24f); slab(.60f, .36f, .25f, .22f); slab(.24f, .60f, .30f, .20f) } else { slab(.18f, .32f, .30f, .24f); slab(.56f, .20f, .28f, .20f); slab(.50f, .62f, .32f, .20f) } }
            Block.TRUNK -> if (top) { val w = light(k, .42f); dot(fill(w), .5f, .5f, .40f); for (r in listOf(.31f, .21f, .11f)) c.drawCircle(.5f, .5f, r, line(alpha(shade(k, .10f), .75f), .032f)) }
                // Der Stamm ist mit dicker Wolle umwickelt.
                else for (i in 0..5) { val y = .14f + i * .145f; path.rewind(); path.moveTo(.09f, y + .025f); path.quadTo(.5f, y + .075f, .91f, y - .025f); c.drawPath(path, line(shade(k, .20f), .125f)); path.offset(0f, -.012f); c.drawPath(path, line(if ((i + turn) % 2 == 0) light(k, .20f) else light(k, .06f), .098f)); path.offset(0f, -.022f); c.drawPath(path, line(alpha(WHITE, .20f), .018f)) }
            Block.LEAF -> { rect(fill(shade(k, .10f)), .03f, .03f, .97f, .97f, .17f); for ((i, q) in listOf(.20f to .22f, .52f to .18f, .82f to .25f, .34f to .47f, .68f to .50f, .16f to .74f, .47f to .77f, .81f to .78f).withIndex()) { val (x, y) = q; val r = .185f; dot(fill(shade(k, .08f)), x, y + .035f, r); dot(fill(light(k, if (i % 3 == 0) .17f else .06f)), x, y, r); if (i % 3 == 0) c.drawArc(x - r * .6f, y - r * .6f, x + r * .6f, y + r * .6f, 200f, 95f, false, line(alpha(WHITE, .30f), .028f)) }; for ((x, y) in if (top) listOf(.30f to .34f, .70f to .66f) else if (turn == 0) listOf(.66f to .32f) else listOf(.36f to .64f)) bloom(x, y, .062f, k, 0xFFFFC9D2.toInt(), 0xFFFFF3C4.toInt()) }
            Block.WATER -> { rect(fade(.05f, .95f, light(k, .28f), k), .06f, .06f, .94f, .94f, .16f); wave(.36f, .34f, .17f, alpha(WHITE, .75f)); wave(.66f, .56f, .15f, alpha(WHITE, .55f)); wave(.34f, .76f, .13f, alpha(WHITE, .40f)) }
            Block.SPARK -> { fluff(k, 9); val g = if (lit) 1f else .82f; for ((x, y, r) in listOf(Triple(.48f, .52f, .33f), Triple(.80f, .24f, .13f), Triple(.20f, .80f, .12f))) { star(x, y + .02f, r * 1.12f, shade(k, .24f)); star(x, y, r, mix(k, 0xFFFFE3FA.toInt(), g)); star(x, y, r * .5f, WHITE) } }
            Block.PLANK -> { for (i in 0..2) { val y = .05f + i * .305f; rect(fill(if (i == 1) light(k, .16f) else light(k, .05f)), .045f, y, .955f, y + .275f, .06f); val o = if ((i + turn) % 2 == 0) .30f else .56f; path.rewind(); path.moveTo(o - .13f, y + .15f); path.quadTo(o, y + .07f, o + .17f, y + .15f); c.drawPath(path, line(alpha(shade(k, .30f), .40f), .020f)); for (x in listOf(.11f, .89f)) dot(fill(alpha(shade(k, .42f), .60f)), x, y + .14f, .021f) }; for (i in 1..2) c.drawLine(.05f, .02f + i * .305f + .012f, .95f, .02f + i * .305f + .012f, line(alpha(shade(k, .40f), .50f), .022f)) }
            Block.BRICK -> { rect(fill(mix(k, 0xFFF6DCC2.toInt(), .60f)), .02f, .02f, .98f, .98f, .16f); for (row in 0..2) { val y = .055f + row * .305f; val o = if (row % 2 == turn) 0f else -.24f; for (i in 0..2) { val l = (.05f + o + i * .475f).coerceAtLeast(.05f); val r = min(.05f + o + i * .475f + .43f, .95f); if (r - l > .1f) { rect(fill(shade(k, .10f)), l, y + .012f, r, y + .275f, .07f); rect(fill(if ((row + i) % 2 == 0) light(k, .10f) else k), l, y, r, y + .255f, .07f) } } } }
            Block.LAMP -> { val wood = tone(f, 0xFFB4764A.toInt()); rect(fill(wood), .03f, .03f, .97f, .97f, .17f); if (top) { rect(fill(light(wood, .16f)), .12f, .12f, .88f, .88f, .24f); dot(fill(shade(wood, .24f)), .5f, .5f, .17f); dot(fill(0xFFF8C961.toInt()), .5f, .5f, .11f) }
                else { val a = if (lit) 0xFFFFFBE2.toInt() else 0xFFFFEFB4.toInt(); val z = if (lit) 0xFFFFD766.toInt() else 0xFFF6C258.toInt(); rect(fade(.1f, .95f, a, z), .14f, .12f, .86f, .88f, .28f); oval(fill(0xFFF5933F.toInt()), .5f, .60f, .13f, .165f); oval(fill(0xFFFFF6CF.toInt()), .5f, .65f, .068f, .095f); c.drawArc(.21f, .19f, .56f, .60f, 185f, 80f, false, line(alpha(WHITE, .8f), .04f)) } }
            Block.CLOUD -> { val lo = mix(k, 0xFFB6CBEE.toInt(), .55f); for ((x, y, r) in listOf(Triple(.24f, .30f, .21f), Triple(.62f, .26f, .24f), Triple(.80f, .60f, .20f), Triple(.38f, .66f, .25f), Triple(.70f, .84f, .15f))) { dot(fill(lo), x + .012f, y + .045f, r); dot(fill(if (top) WHITE else light(k, .45f)), x, y, r) } }
            Block.BED -> for ((x, y, r) in listOf(Triple(.30f, .34f, .13f), Triple(.68f, .62f, .16f), Triple(.26f, .76f, .08f))) dot(fill(light(k, .10f)), x, y, r)
            // Farbwürfel sind mit hellem Faden genäht.
            else -> { fluff(k, b.ordinal); val d = b == Block.WHITE; val q = line(if (d) alpha(0xFFC9B79A.toInt(), .75f) else alpha(light(k, .55f), .80f), .028f); q.pathEffect = DashPathEffect(floatArrayOf(.085f, .068f), 0f); c.drawRoundRect(.15f, .16f, .85f, .85f, .13f, .13f, q) }
        } }
    private fun star(x: Float, y: Float, r: Float, col: Int) { path.rewind(); for (i in 0..3) { val a = i * PI.toFloat() / 2 - PI.toFloat() / 2; val z = a + PI.toFloat() / 4; if (i == 0) path.moveTo(x + cos(a) * r, y + sin(a) * r); path.quadTo(x + cos(z) * r * .22f, y + sin(z) * r * .22f, x + cos(a + PI.toFloat() / 2) * r, y + sin(a + PI.toFloat() / 2) * r) }; path.close(); val q = fill(col); q.style = Paint.Style.FILL_AND_STROKE; q.strokeWidth = r * .10f; q.strokeJoin = Paint.Join.ROUND; c.drawPath(path, q) }

    private fun moss(look: Int) = paint(Face.TOP, MOSS, .085f) { k -> fluff(k, 21 + look, 22)
        fun tuft(x: Float, y: Float) { for (d in -1..1) { path.rewind(); path.moveTo(x + d * .02f, y); path.quadTo(x + d * .05f, y - .07f, x + d * .10f, y - .11f + (if (d == 0) -.03f else 0f)); c.drawPath(path, line(shade(k, .20f), .030f)) } }
        when (look) { 0 -> { tuft(.30f, .46f); tuft(.70f, .78f) }; 1 -> tuft(.62f, .44f); 2 -> { tuft(.28f, .74f); bloom(.60f, .42f, .085f, k, WHITE, 0xFFF7BE4F.toInt()) } } }
    /** Von der Seite ist die Wiese ein ganzes Kissen aus Moos, rundum gefüllt und einmal quer abgenäht. Erde sieht man erst, wo etwas daraufsteht. */
    private fun cushion(f: Face) = paint(f, mix(MOSS, 0xFF4FA98C.toInt(), .30f), .13f) { k -> val o = if (f == Face.RIGHT) 1 else 0
        rect(fade(.10f, .55f, alpha(light(k, .26f), .85f), alpha(k, 0f)), .10f, .09f, .90f, .55f, .16f); rect(fade(.58f, .97f, alpha(shade(k, .22f), 0f), alpha(shade(k, .22f), .60f)), .036f, .56f, .964f, .964f, .17f); fluff(k, 31 + o, 14)
        path.rewind(); path.moveTo(.09f, .56f); path.cubicTo(.32f, .50f, .66f, .64f, .91f, .56f); c.drawPath(path, line(alpha(shade(k, .32f), .30f), .060f)); path.offset(0f, -.012f); c.drawPath(path, thread(alpha(0xFFFFFBE0.toInt(), .80f))) }
    private fun thread(col: Int): Paint { val q = line(col, .026f); q.pathEffect = DashPathEffect(floatArrayOf(.075f, .062f), 0f); return q }
    private fun bloom(x: Float, y: Float, r: Float, k: Int, petal: Int, heart: Int) { oval(fill(alpha(shade(k, .4f), .35f)), x + .01f, y + r * .7f, r * 1.3f, r * .7f); for (i in 0..5) dot(fill(petal), x + cos(i * 1.047f) * r, y + sin(i * 1.047f) * r, r * .62f); dot(fill(heart), x, y, r * .55f) }

    private fun glass(f: Face, lit: Boolean) = frame(f) { val k = tone(f, tint(Block.GLASS)); c.drawPath(shapes[f.ordinal][0], fill(alpha(if (lit) 0xFFFFD983.toInt() else mix(k, 0xFF6FC6EC.toInt(), .45f), if (lit) .74f else .56f)))
        layer { unit(f); val q = line(if (lit) 0xFFFFEDBE.toInt() else light(k, .45f), .10f); c.drawRoundRect(.045f, .045f, .955f, .955f, .16f, .16f, q) }
        unit(f); for ((x, w) in listOf(.30f to .075f, .47f to .035f)) c.drawLine(x, .70f, x + .26f, .26f, line(alpha(WHITE, if (f == Face.TOP) .55f else .70f), w)) }

    /** Ein spitzes Dach mit runden Schindeln, von allen Seiten gleich. */
    private fun peak() = image(-bx - u * .06f - 1, -h - u * .12f, ax + u * .06f + 1, ay + by + u * .06f + 1) { val k = tint(Block.ROOF); val mx = (ax - bx) / 2; val my = (ay + by) / 2 - h * .98f
        for (f in 1..2) { val a = if (f == 1) 4 else 5; val b = if (f == 1) 5 else 6; val col = if (f == 1) light(k, .10f) else shade(k, .20f); val x0 = fx(a); val y0 = fy(a); val x1 = fx(b); val y1 = fy(b)
            val tri = Path().apply { moveTo(x0, y0); lineTo(x1, y1); lineTo(mx, my); close() }; val q = fill(col); q.style = Paint.Style.FILL_AND_STROKE; q.strokeWidth = u * .07f; q.strokeJoin = Paint.Join.ROUND; c.drawPath(tri, q)
            layer { for (row in 2 downTo 0) { val lo = (row + 1) / 3f; val n = row + 2; for (i in 0 until n) { val s = (i + .5f) / n * 1f; val cx = mx + (x0 + (x1 - x0) * s - mx) * lo; val cy = my + (y0 + (y1 - y0) * s - my) * lo; val r = hypot(x1 - x0, y1 - y0) * lo / n * .56f; dot(fill(shade(col, .16f)), cx, cy - r * .62f, r); dot(fill(if ((i + row) % 2 == 0) light(col, .12f) else col), cx, cy - r * .80f, r) } } }
            c.drawLine(mx, my, fx(5), fy(5), line(alpha(WHITE, .22f), u * .035f)) }
        dot(ball(mx, my + u * .01f, u * .085f, 0xFFF7BE4F.toInt()), mx, my + u * .01f, u * .085f) }

    /** Ein Stück Zaun: ein runder Pfosten, und zu jedem Nachbarn zwei Latten. */
    private fun fence(left: Boolean, right: Boolean, back: Boolean, front: Boolean) = image(-bx - 2, -h - u * .1f, ax + 2, ay + by + 2) { val k = tint(Block.FENCE)
        fun rails(x0: Float, y0: Float, x1: Float, y1: Float) { for (z in 0..1) { val lo = .18f + z * .33f; box(x0, y0, lo, x1, y1, lo + .17f, k) } }
        if (back) rails(.42f, 0f, .58f, .36f); if (left) rails(0f, .42f, .36f, .58f)
        box(.33f, .33f, 0f, .67f, .67f, .80f, light(k, .10f)); val x = (ax - bx) / 2; val y = (ay + by) / 2 - h * .86f; dot(ball(x, y, u * .15f, light(k, .22f)), x, y, u * .15f)
        if (right) rails(.67f, .42f, 1f, .58f); if (front) rails(.42f, .67f, .58f, 1f) }
    private fun box(x0: Float, y0: Float, z0: Float, x1: Float, y1: Float, z1: Float, col: Int) {
        fun x(a: Float, b: Float): Float { return a * ax - b * bx }
        fun y(a: Float, b: Float, z: Float): Float { return a * ay + b * by - z * h }
        fun quad(k: Int, vararg v: Float) { val q = fill(k); q.style = Paint.Style.FILL_AND_STROKE; q.strokeWidth = u * .035f; q.strokeJoin = Paint.Join.ROUND; poly(q, null, *v) }
        quad(shade(col, .28f), x(x1, y1), y(x1, y1, z1), x(x1, y0), y(x1, y0, z1), x(x1, y0), y(x1, y0, z0), x(x1, y1), y(x1, y1, z0)); quad(shade(col, .10f), x(x0, y1), y(x0, y1, z1), x(x1, y1), y(x1, y1, z1), x(x1, y1), y(x1, y1, z0), x(x0, y1), y(x0, y1, z0)); quad(light(col, .20f), x(x0, y0), y(x0, y0, z1), x(x1, y0), y(x1, y0, z1), x(x1, y1), y(x1, y1, z1), x(x0, y1), y(x0, y1, z1))
    }

    internal companion object {
        /** So weit ragt jede Fläche über ihren Rand, damit zwischen zwei Würfeln nichts durchscheint. */
        const val LAP = .6f
        const val DUSK = 0xFF2A2350.toInt()
        private const val MOSSY = 72; private const val LIT = 80; private const val SMALL = 90; private const val CONTACT = 94; private const val EDGE = 104; private const val RING = 114; private const val FENCE = 120; private const val SIZE = 136
        /** Das Licht kommt von oben: Vorn ist es etwas dunkler, rechts am dunkelsten. */
        fun tone(f: Face, c: Int) = when (f) { Face.TOP -> light(c, .06f); Face.FRONT -> dim(c, .92f, .905f, .92f); Face.RIGHT -> dim(c, .79f, .755f, .82f) }
        private fun dim(c: Int, r: Float, g: Float, b: Float) = Color.rgb((Color.red(c) * r).toInt(), (Color.green(c) * g).toInt(), (Color.blue(c) * b).toInt())
    }
}
