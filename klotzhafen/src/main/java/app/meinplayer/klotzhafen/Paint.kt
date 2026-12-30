package app.meinplayer.klotzhafen

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.CornerPathEffect
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import androidx.core.graphics.ColorUtils
import androidx.core.graphics.createBitmap
import androidx.core.graphics.withClip
import kotlin.math.ceil

const val NAVY = 0xFF1B2A47.toInt()
const val AMBER = 0xFFF5B84B.toInt()
const val CREAM = 0xFFFFF3DC.toInt()
const val WOOD = 0xFFB07B4A.toInt()
const val WHITE = 0xFFFFFFFF.toInt()
val PALETTE = intArrayOf(0xFFE8604C.toInt(), 0xFFF7BE4F.toInt(), 0xFF6FBF62.toInt(), 0xFF37B8B0.toInt(), 0xFF4C8BE0.toInt(), 0xFF9474D4.toInt(), 0xFFF193B4.toInt(), 0xFFFBEBD0.toInt())

fun mix(a: Int, b: Int, t: Float) = ColorUtils.blendARGB(a, b, t)
fun light(c: Int, t: Float) = mix(c, WHITE, t)
/** Schatten werden bläulich statt grau, sonst wirken die Farben schmutzig. */
fun shade(c: Int, t: Float) = mix(c, 0xFF2A2350.toInt(), t)
fun alpha(c: Int, a: Float) = ColorUtils.setAlphaComponent(c, (a * 255).toInt().coerceIn(0, 255))

/** Ein fertig gemaltes Teil. [x] und [y] sind der Abstand vom linken unteren Eck seines Feldes. */
class Sprite(val bitmap: Bitmap, val x: Float, val y: Float)

/** Malt alle Steine einmal in Bilder. Danach muss die Bühne nur noch fertige Bilder hinstellen, das schafft auch ein schwaches Tablet. */
class Painter(val cw: Float, val ch: Float) {
    val d = cw * .17f
    val dy = ch * .17f
    private val r = ch * .15f
    private val round = CornerPathEffect(r)
    private val tight = CornerPathEffect(r * .7f)
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()
    private val cache = HashMap<Int, Sprite>()
    private lateinit var c: Canvas

    /** [variant]: je nach Nachbarn sieht derselbe Stein anders aus. */
    fun piece(kind: Kind, color: Int, variant: Int = 0) = cache.getOrPut(kind.ordinal * 1000 + color * 50 + variant) {
        val left = cw * if (kind == Kind.CRANE) 1.3f else .35f
        val right = cw * if (kind == Kind.CRANE) 1.3f else .45f
        val up = ch * if (kind == Kind.TOWER || kind == Kind.BOAT) 1.1f else .6f
        sprite(kind.w * cw + left + right, kind.h * ch + up + ch * .2f, left, kind.h * ch + up) { paint(kind, PALETTE[color], variant) }
    }

    fun sprite(w: Float, h: Float, ox: Float, oy: Float, scale: Float = 1f, draw: Painter.(Canvas) -> Unit): Sprite {
        val ox = ceil(ox); val oy = ceil(oy); val w = w + 1; val h = h + 1
        val b = createBitmap(ceil(w * scale).toInt().coerceAtLeast(1), ceil(h * scale).toInt().coerceAtLeast(1))
        c = Canvas(b); c.scale(scale, scale); c.translate(ox, oy); draw(c)
        return Sprite(b, ox, oy)
    }

    // --- Werkzeug ---

    private fun fill(color: Int): Paint { p.reset(); p.isAntiAlias = true; p.color = color; return p }
    private fun fade(y0: Float, y1: Float, a: Int, b: Int): Paint { fill(WHITE); p.shader = LinearGradient(0f, y0, 0f, y1, a, b, Shader.TileMode.CLAMP); return p }
    private fun line(color: Int, w: Float): Paint { fill(color); p.style = Paint.Style.STROKE; p.strokeWidth = w; p.strokeCap = Paint.Cap.ROUND; p.strokeJoin = Paint.Join.ROUND; return p }
    private fun poly(paint: Paint, soft: CornerPathEffect?, vararg xy: Float) {
        path.rewind(); path.moveTo(xy[0], xy[1])
        for (i in 2 until xy.size step 2) path.lineTo(xy[i], xy[i + 1])
        path.close(); if (soft != null) paint.pathEffect = soft
        c.drawPath(path, paint)
    }
    private fun rect(paint: Paint, l: Float, t: Float, rr: Float, b: Float, rad: Float) = c.drawRoundRect(l, t, rr, b, rad, rad, paint)

    /** Der Klotz: vorne, oben und rechts, mit weichen Kanten und einem Lichtstreifen wie auf bemaltem Holz. */
    fun box(l: Float, t: Float, rr: Float, b: Float, col: Int, grain: Boolean = true) {
        // Kleine Klötze bekommen kleinere Rundungen, sonst werden Schornstein und Sockel zu Kissen.
        val r = minOf(r, (b - t) * .22f, (rr - l) * .3f); val round = if (r < this.r) CornerPathEffect(r) else tight; val d = minOf(d, (rr - l) * .5f); val dy = minOf(dy, d * .8f)
        poly(fade(t, b, shade(col, .26f), shade(col, .40f)), round, l, t, l + d, t - dy, rr + d, t - dy, rr + d, b - dy, rr, b, l, b)
        poly(fill(light(col, .40f)), round, l + r * .1f, t + r * .9f, l + d, t - dy + 1, rr + d - r * .25f, t - dy + 1, rr - r * .1f, t + r * .9f)
        rect(fade(t, b, light(col, .10f), shade(col, .10f)), l, t, rr, b, r)
        if (grain) for (i in 1..2) { val y = t + (b - t) * (.3f * i + .08f); c.drawLine(l + (rr - l) * .16f, y, rr - (rr - l) * (.12f + .13f * i), y, line(alpha(shade(col, .4f), .13f), ch * .022f)) }
        val e = ch * .055f
        c.drawLine(l + r, t + e, rr - r, t + e, line(alpha(WHITE, .55f), ch * .035f))
        c.drawLine(l + e, t + r, l + e, b - r * 1.4f, line(alpha(WHITE, .28f), ch * .03f))
    }

    private fun paint(kind: Kind, col: Int, v: Int) {
        val g = cw * .012f
        when (kind) {
            Kind.STONE -> { box(g, -ch, cw - g, 0f, col); if (v == 1) door(col) }
            Kind.LONG -> box(g, -ch, 2 * cw - g, 0f, col)
            Kind.WINDOW -> { box(g, -ch, cw - g, 0f, col, false); window(col) }
            Kind.ROOF -> roof(col, v and 1 != 0, v and 2 != 0, v and 4 != 0)
            Kind.TOWER -> tower(col, v and 1 != 0, v and 2 != 0, v and 4 != 0)
            Kind.BRIDGE -> bridge(col)
            Kind.TREE -> tree(col, v)
            Kind.LAMP -> lamp(col)
            Kind.CRANE -> crane(col)
            Kind.BOAT -> boat(col)
        }
    }

    private fun door(col: Int) {
        val l = cw * .29f; val rr = cw * .71f; val t = -ch * .76f
        path.rewind(); path.addRoundRect(RectF(l - cw * .05f, t - ch * .05f, rr + cw * .05f, 0f), floatArrayOf(cw * .24f, cw * .24f, cw * .24f, cw * .24f, 0f, 0f, 0f, 0f), Path.Direction.CW)
        c.drawPath(path, fill(light(col, .72f)))
        path.rewind(); path.addRoundRect(RectF(l, t, rr, 0f), floatArrayOf(cw * .2f, cw * .2f, cw * .2f, cw * .2f, 0f, 0f, 0f, 0f), Path.Direction.CW)
        c.drawPath(path, fade(t, 0f, WOOD, shade(WOOD, .22f)))
        for (i in 1..2) { val x = l + (rr - l) * i / 3; c.drawLine(x, t + ch * .12f, x, -ch * .04f, line(alpha(shade(WOOD, .5f), .3f), ch * .02f)) }
        c.drawCircle(rr - cw * .09f, -ch * .32f, ch * .045f, fill(AMBER))
    }

    private fun window(col: Int) {
        val w = glass()
        rect(fill(alpha(shade(col, .5f), .35f)), w.left - cw * .06f, w.top - ch * .05f, w.right + cw * .07f, w.bottom + ch * .11f, r)
        rect(fill(CREAM), w.left - cw * .06f, w.top - ch * .07f, w.right + cw * .06f, w.bottom + ch * .07f, r)
        rect(fade(w.top, w.bottom, 0xFF8FD3F2.toInt(), 0xFFCDEEFA.toInt()), w.left, w.top, w.right, w.bottom, r * .6f)
        c.withClip(w) { poly(fill(alpha(WHITE, .5f)), null, w.left, w.bottom, w.left, w.bottom - ch * .2f, w.left + cw * .3f, w.top, w.left + cw * .46f, w.top) }
        bars()
        rect(fill(shade(CREAM, .12f)), w.left - cw * .1f, w.bottom + ch * .05f, w.right + cw * .1f, w.bottom + ch * .13f, ch * .04f)
    }
    fun glass() = RectF(cw * .24f, -ch * .78f, cw * .76f, -ch * .26f)
    private fun bars() { val w = glass(); c.drawLine(w.centerX(), w.top, w.centerX(), w.bottom, line(CREAM, cw * .05f)); c.drawLine(w.left, w.centerY(), w.right, w.centerY(), line(CREAM, cw * .05f)) }

    /** Das Licht für den Abend liegt als eigenes Bild über der Scheibe. */
    fun lit() = sprite(cw, ch * 1.1f, 0f, ch) {
        val w = glass()
        rect(fade(w.top, w.bottom, 0xFFFFE9A8.toInt(), 0xFFFFC65A.toInt()), w.left, w.top, w.right, w.bottom, r * .6f)
        c.drawLine(w.centerX(), w.top, w.centerX(), w.bottom, line(0xFFC98F3E.toInt(), cw * .05f)); c.drawLine(w.left, w.centerY(), w.right, w.centerY(), line(0xFFC98F3E.toInt(), cw * .05f))
    }

    fun glow(size: Float, col: Int, strong: Float) = sprite(size * 2, size * 2, size, size) {
        fill(WHITE); p.shader = RadialGradient(0f, 0f, size, intArrayOf(alpha(col, strong), alpha(col, strong * .35f), alpha(col, 0f)), floatArrayOf(0f, .4f, 1f), Shader.TileMode.CLAMP)
        c.drawCircle(0f, 0f, size, p)
    }

    /** Nebeneinander wachsen Dächer zu einem breiten Dach zusammen. */
    private fun roof(col: Int, joinL: Boolean, joinR: Boolean, chimney: Boolean) {
        val o = cw * .09f; val inn = cw * .2f; val t = -ch * .93f
        val bl = if (joinL) 0f else -o; val br = if (joinR) cw else cw + o
        val tl = if (joinL) 0f else inn; val tr = if (joinR) cw else cw - inn
        if (chimney) { box(cw * .52f, -ch * 1.28f, cw * .74f, -ch * .6f, 0xFFC98A6B.toInt(), false); rect(fill(CREAM), cw * .48f, -ch * 1.34f, cw * .78f, -ch * 1.24f, ch * .04f) }
        val end = if (joinR) 0f else 1f
        poly(fill(shade(col, .42f)), null, br - ch * .2f, 0f, tr - ch * .1f, t, tr + d * .8f * end, t - dy * .55f, br + d * end, -dy * .7f, br, 0f)
        poly(fill(light(col, .42f)), null, tl, t + 1, tl + d * .8f, t - dy * .55f, tr + d * .8f, t - dy * .55f, tr, t + 1)
        path.rewind(); path.moveTo(bl, 0f); path.lineTo(tl, t); path.lineTo(tr, t); path.lineTo(br, 0f); path.close()
        c.drawPath(path, fade(t, 0f, light(col, .12f), shade(col, .14f)))
        c.withClip(path) {
            // Runde Schindeln in versetzten Reihen.
            val rows = 4; val rh = -t / rows; val sw = cw / 4
            for (i in 0 until rows) {
                val y = t + rh * i
                for (k in -2..5) { val x = k * sw + if (i % 2 == 0) 0f else sw / 2; c.drawArc(x, y - rh * .1f, x + sw, y + rh * 1.0f, 15f, 150f, false, line(alpha(shade(col, .5f), .32f), ch * .026f)) }
            }
            if (!joinL) c.drawLine(bl + ch * .05f, 0f, tl + ch * .05f, t, line(alpha(WHITE, .3f), ch * .05f))
        }
        rect(fill(shade(col, .28f)), bl, -ch * .07f, br, ch * .02f, ch * .04f)
        rect(fill(light(col, .3f)), tl - if (joinL) 0f else ch * .05f, t - ch * .03f, tr + if (joinR) 0f else ch * .05f, t + ch * .07f, if (joinL || joinR) 0f else ch * .05f)
    }

    private fun tower(col: Int, lantern: Boolean, second: Boolean, covered: Boolean) {
        val l = cw * .07f; val rr = cw * .93f
        poly(fill(shade(col, .4f)), round, l, -ch, l + d, -ch - dy, rr + d, -ch - dy, rr + d, -dy, rr, 0f, l, 0f)
        // Zwischen zwei Turmstücken ist keine Oberseite zu sehen, sonst stehen rechts kleine Zacken heraus.
        if (!lantern && !covered) poly(fill(light(col, .4f)), round, l, -ch + r, l + d, -ch - dy, rr + d, -ch - dy, rr, -ch + r)
        val white = CREAM
        rect(fill(white), l, -ch, rr, 0f, r * .7f)
        path.rewind(); path.addRoundRect(RectF(l, -ch, rr, 0f), r * .7f, r * .7f, Path.Direction.CW)
        c.withClip(path) { if (second) { c.drawRect(l, -ch * .5f, rr, 0f, fill(col)) } else c.drawRect(l, -ch, rr, -ch * .5f, fill(col)) }
        fill(WHITE); p.shader = LinearGradient(l, 0f, rr, 0f, intArrayOf(alpha(0xFF2A2350.toInt(), .10f), alpha(WHITE, .30f), alpha(WHITE, 0f), alpha(0xFF2A2350.toInt(), .26f)), floatArrayOf(0f, .25f, .5f, 1f), Shader.TileMode.CLAMP)
        c.drawRoundRect(l, -ch, rr, 0f, r * .7f, r * .7f, p)
        c.drawCircle(cw * .5f, -ch * .5f, ch * .15f, fill(shade(CREAM, .15f))); c.drawCircle(cw * .5f, -ch * .5f, ch * .105f, fill(0xFF5B7FA6.toInt()))
        if (!lantern) return
        rect(fill(shade(col, .45f)), cw * .02f, -ch * 1.1f, cw * 1.08f, -ch * .98f, ch * .05f)
        rect(fade(-ch * 1.5f, -ch * 1.1f, 0xFFFFF0BF.toInt(), 0xFFFFD271.toInt()), cw * .27f, -ch * 1.52f, cw * .8f, -ch * 1.08f, ch * .06f)
        for (i in 0..3) { val x = cw * (.29f + i * .163f); c.drawLine(x, -ch * 1.5f, x, -ch * 1.1f, line(shade(col, .45f), cw * .035f)) }
        for (i in 0..5) { val x = cw * (.06f + i * .195f); c.drawLine(x, -ch * 1.28f, x, -ch * 1.08f, line(alpha(CREAM, .95f), cw * .028f)) }
        c.drawLine(cw * .06f, -ch * 1.28f, cw * 1.035f, -ch * 1.28f, line(CREAM, cw * .035f))
        path.rewind(); path.moveTo(cw * .2f, -ch * 1.5f); path.quadTo(cw * .25f, -ch * 1.8f, cw * .535f, -ch * 1.86f); path.quadTo(cw * .82f, -ch * 1.8f, cw * .87f, -ch * 1.5f); path.close()
        c.drawPath(path, fade(-ch * 1.86f, -ch * 1.5f, light(col, .2f), shade(col, .15f)))
        c.drawCircle(cw * .535f, -ch * 1.88f, ch * .06f, fill(AMBER))
    }

    private fun bridge(col: Int) {
        val w = 4 * cw; val t = -ch; val leg = cw * .56f
        fun arch(dx: Float, up: Float) { path.rewind(); path.moveTo(0f + dx, 0f - up); path.lineTo(dx, t - up); path.lineTo(w + dx, t - up); path.lineTo(w + dx, -up); path.lineTo(w - leg + dx, -up)
            path.cubicTo(w - leg * 1.5f + dx, -ch * .98f - up, leg * 1.5f + dx, -ch * .98f - up, leg + dx, -up); path.close() }
        arch(d, dy); c.drawPath(path, fill(shade(col, .45f)))
        poly(fill(shade(col, .34f)), null, w, t, w + d, t - dy, w + d, -dy, w, 0f)
        poly(fill(0xFFE9C795.toInt()), null, 0f, t, d, t - dy, w + d, t - dy, w, t)
        for (i in 1 until 16) { val x = w * i / 16; c.drawLine(x, t, x + d, t - dy, line(alpha(shade(WOOD, .3f), .4f), ch * .022f)) }
        arch(0f, 0f); c.drawPath(path, fade(t, 0f, light(col, .1f), shade(col, .12f)))
        c.withClip(path) {
            for (i in 0..14) { val a = Math.PI * (i + .5) / 15; val x = w / 2 - Math.cos(a).toFloat() * (w / 2 - leg * .75f); val y = -Math.sin(a).toFloat() * ch * .66f; c.drawLine(x, y, x + (x - w / 2) * .12f, y - ch * .3f, line(alpha(shade(col, .5f), .22f), ch * .028f)) }
        }
        rect(fill(light(col, .45f)), -cw * .04f, t - ch * .02f, w + cw * .04f, t + ch * .13f, ch * .05f)
    }

    private fun tree(col: Int, v: Int) {
        val leaf = light(col, .06f)
        val m = cw * .54f
        rect(fade(-ch * .4f, 0f, WOOD, shade(WOOD, .3f)), m - cw * .075f, -ch * .45f, m + cw * .075f, 0f, ch * .05f)
        if (v == 1) for (i in 0..2) { // Tanne
            val b = -ch * (.2f + i * .24f); val h = cw * (.42f - i * .09f)
            poly(fade(b - ch * .45f, b, light(leaf, .15f), shade(leaf, .2f)), round, m - h, b, m, b - ch * .5f, m + h, b)
        } else {
            val k = floatArrayOf(-.2f, -.48f, .25f, .2f, -.45f, .26f, 0f, -.72f, .31f, .04f, -.46f, .27f)
            for (i in 0..3) c.drawCircle(m + cw * k[i * 3] + cw * .02f, ch * k[i * 3 + 1] + ch * .03f, ch * k[i * 3 + 2] * 1.05f, fill(shade(leaf, .30f)))
            for (i in 0..3) c.drawCircle(m + cw * k[i * 3], ch * k[i * 3 + 1], ch * k[i * 3 + 2], fill(leaf))
            c.drawCircle(m - cw * .07f, -ch * .8f, ch * .17f, fill(light(leaf, .22f)))
            c.drawCircle(m - cw * .22f, -ch * .54f, ch * .11f, fill(light(leaf, .16f)))
            if (v == 2) for (i in 0..4) c.drawCircle(m + cw * (-.26f + i * .13f), -ch * (.45f + (i * 7 % 5) * .1f), ch * .05f, fill(CREAM))
        }
    }

    private fun lamp(col: Int) {
        val m = cw * .5f; val dark = 0xFF3A4A6B.toInt()
        rect(fill(shade(dark, .3f)), m - cw * .17f, -ch * .1f, m + cw * .17f, 0f, ch * .05f)
        rect(fill(dark), m - cw * .045f, -ch * .6f, m + cw * .045f, -ch * .04f, ch * .03f)
        rect(fade(-ch * .85f, -ch * .55f, 0xFFFFF3CF.toInt(), 0xFFFFDC8A.toInt()), m - cw * .13f, -ch * .86f, m + cw * .13f, -ch * .56f, ch * .08f)
        rect(fill(dark), m - cw * .16f, -ch * .6f, m + cw * .16f, -ch * .53f, ch * .03f)
        poly(fade(-ch, -ch * .82f, light(col, .15f), shade(col, .15f)), null, m - cw * .2f, -ch * .82f, m - cw * .07f, -ch * .98f, m + cw * .07f, -ch * .98f, m + cw * .2f, -ch * .82f)
    }

    private fun crane(col: Int) {
        val m = cw * .5f; val iron = shade(col, .1f)
        box(cw * .14f, -ch * .3f, cw * .86f, 0f, 0xFF6C7A96.toInt(), false)
        val a = m - cw * .14f; val b = m + cw * .14f
        for (i in 0..5) { val y = -ch * (.3f + i * .2f); c.drawLine(a, y, b, y - ch * .2f, line(shade(col, .3f), cw * .035f)); c.drawLine(b, y, a, y - ch * .2f, line(shade(col, .3f), cw * .035f)) }
        c.drawLine(a, -ch * .3f, a, -ch * 1.6f, line(iron, cw * .06f)); c.drawLine(b, -ch * .3f, b, -ch * 1.6f, line(iron, cw * .06f))
        box(m - cw * .24f, -ch * 1.9f, m + cw * .24f, -ch * 1.45f, col, false)
        rect(fill(0xFFBFE6F5.toInt()), m - cw * .15f, -ch * 1.8f, m + cw * .13f, -ch * 1.6f, ch * .05f)
        rect(fade(-ch * 2f, -ch * 1.86f, light(col, .2f), shade(col, .15f)), -cw * .95f, -ch * 2f, cw * 1.35f, -ch * 1.87f, ch * .05f)
        for (i in 0..8) { val x = -cw * .85f + i * cw * .25f; c.drawLine(x, -ch * 1.89f, x + cw * .12f, -ch * 1.98f, line(alpha(shade(col, .5f), .35f), cw * .025f)) }
        box(cw * 1.02f, -ch * 1.88f, cw * 1.3f, -ch * 1.6f, 0xFF6C7A96.toInt(), false)
    }

    private fun boat(col: Int) {
        val w = 2 * cw
        rect(fill(WOOD), cw * .56f, -ch * 1.5f, cw * .62f, -ch * .4f, ch * .03f)
        // Ein Wimpel statt eines Segels: So bleibt die Stadt dahinter gut zu sehen.
        poly(fill(light(col, .1f)), null, cw * .62f, -ch * 1.48f, cw * .98f, -ch * 1.36f, cw * .62f, -ch * 1.22f)
        box(cw * .78f, -ch * .98f, cw * 1.42f, -ch * .4f, CREAM, false)
        for (i in 0..1) { c.drawCircle(cw * (.97f + i * .27f), -ch * .7f, ch * .11f, fill(shade(col, .2f))); c.drawCircle(cw * (.97f + i * .27f), -ch * .7f, ch * .075f, fill(0xFFBFE6F5.toInt())) }
        rect(fill(light(col, .25f)), cw * .72f, -ch * 1.06f, cw * 1.52f, -ch * .95f, ch * .05f)
        path.rewind(); path.moveTo(cw * .02f, -ch * .56f); path.lineTo(w - cw * .04f, -ch * .56f); path.quadTo(w - cw * .12f, ch * .06f, w - cw * .42f, ch * .1f); path.lineTo(cw * .4f, ch * .1f); path.quadTo(cw * .1f, ch * .04f, cw * .02f, -ch * .56f); path.close()
        c.drawPath(path, fade(-ch * .56f, ch * .1f, light(col, .08f), shade(col, .22f)))
        rect(fill(CREAM), -cw * .02f, -ch * .62f, w, -ch * .5f, ch * .06f)
        c.drawLine(cw * .2f, -ch * .24f, w - cw * .24f, -ch * .24f, line(alpha(WHITE, .35f), ch * .05f))
    }

    // --- Kleines Leben ---

    /** Kleine Hafenleute: runde Holzfiguren mit Tierohren. */
    fun resident(look: Int) = sprite(cw * .6f, ch * .8f, cw * .3f, ch * .74f) {
        val body = intArrayOf(0xFFE9A15B.toInt(), 0xFFBFC8D6.toInt(), 0xFF9C6B4A.toInt(), 0xFFF3D9C0.toInt(), 0xFF7E93C9.toInt(), 0xFFE58F8F.toInt())[look]
        val coat = PALETTE[intArrayOf(4, 0, 3, 5, 1, 2)[look]]
        val s = minOf(cw * .8f, ch); val dark = shade(body, .3f)
        when (look % 3) {
            0 -> { poly(fill(dark), null, -s * .17f, -s * .5f, -s * .15f, -s * .7f, -s * .03f, -s * .58f); poly(fill(dark), null, s * .17f, -s * .5f, s * .15f, -s * .7f, s * .03f, -s * .58f) }
            1 -> for (k in intArrayOf(-1, 1)) c.drawOval(k * s * .09f - s * .045f, -s * .74f, k * s * .09f + s * .045f, -s * .46f, fill(dark))
            else -> for (k in intArrayOf(-1, 1)) c.drawCircle(k * s * .14f, -s * .57f, s * .065f, fill(dark))
        }
        for (k in intArrayOf(-1, 1)) rect(fill(dark), k * s * .08f - s * .05f, -s * .08f, k * s * .08f + s * .05f, 0f, s * .03f)
        rect(fade(-s * .32f, -s * .03f, light(coat, .1f), shade(coat, .15f)), -s * .17f, -s * .34f, s * .17f, -s * .03f, s * .1f)
        rect(fade(-s * .6f, -s * .26f, light(body, .15f), body), -s * .2f, -s * .6f, s * .2f, -s * .24f, s * .16f)
        for (k in floatArrayOf(-.05f, .12f)) c.drawCircle(s * k, -s * .44f, s * .027f, fill(NAVY))
        c.drawOval(-s * .01f, -s * .39f, s * .07f, -s * .345f, fill(dark))
        for (k in floatArrayOf(-.115f, .165f)) c.drawCircle(s * k, -s * .37f, s * .028f, fill(alpha(0xFFFF8E8E.toInt(), .6f)))
    }

    fun heart(s: Float) = sprite(s * 2, s * 2, s, s) { heartPath(path, s * .9f); c.drawPath(path, fade(-s, s, 0xFFFF9FA8.toInt(), 0xFFE8604C.toInt())) }
    fun puff(s: Float) = sprite(s * 2, s * 2, s, s) { c.drawCircle(0f, 0f, s * .95f, fill(alpha(WHITE, .7f))); c.drawCircle(-s * .2f, -s * .2f, s * .6f, fill(alpha(WHITE, .6f))) }
    fun cloud(w: Float) = sprite(w, w * .5f, w / 2, w * .45f) {
        for (pass in 0..1) { val q = fill(if (pass == 0) alpha(0xFFBBD9EC.toInt(), .9f) else WHITE); val o = if (pass == 0) w * .015f else 0f
            c.drawCircle(-w * .24f, -w * .1f + o, w * .1f, q); c.drawCircle(-w * .08f, -w * .19f + o, w * .15f, q); c.drawCircle(w * .11f, -w * .15f + o, w * .12f, q); c.drawCircle(w * .27f, -w * .09f + o, w * .085f, q)
            rect(q, -w * .33f, -w * .1f + o, w * .355f, o, w * .05f) }
    }
}

fun heartPath(path: Path, s: Float) {
    path.rewind(); path.moveTo(0f, s * .9f)
    path.cubicTo(-s * 1.5f, -s * .1f, -s * .75f, -s * 1.15f, 0f, -s * .4f); path.cubicTo(s * .75f, -s * 1.15f, s * 1.5f, -s * .1f, 0f, s * .9f); path.close()
}
