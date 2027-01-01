package app.meinplayer.spiel

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.CornerPathEffect
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Shader
import androidx.core.graphics.ColorUtils
import androidx.core.graphics.createBitmap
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

/** Ein fertig gemaltes Teil. [x] und [y] sind der Abstand seines Nullpunkts vom linken oberen Eck. */
class Sprite(val bitmap: Bitmap, val x: Float, val y: Float)

/** Das Malwerkzeug aller Spiele: malt Teile einmal in Bilder. Danach muss die Bühne nur noch fertige Bilder hinstellen, das schafft auch ein schwaches Tablet. */
open class Brush {
    /** Einen Farbverlauf ohne Ausdehnung lehnt Android mit einem Absturz ab. */
    private companion object { const val LEAST = .01f }
    protected val p = Paint(Paint.ANTI_ALIAS_FLAG)
    protected val path = Path()
    protected lateinit var c: Canvas

    fun sprite(w: Float, h: Float, ox: Float, oy: Float, scale: Float = 1f, draw: Brush.(Canvas) -> Unit): Sprite {
        val ox = ceil(ox); val oy = ceil(oy); val w = w + 1; val h = h + 1
        val b = createBitmap(ceil(w * scale).toInt().coerceAtLeast(1), ceil(h * scale).toInt().coerceAtLeast(1))
        c = Canvas(b); c.scale(scale, scale); c.translate(ox, oy); draw(c)
        return Sprite(b, ox, oy)
    }

    fun fill(color: Int): Paint { p.reset(); p.isAntiAlias = true; p.color = color; return p }
    fun fade(y0: Float, y1: Float, a: Int, b: Int): Paint { fill(WHITE); p.shader = LinearGradient(0f, y0, 0f, y1, a, b, Shader.TileMode.CLAMP); return p }
    fun line(color: Int, w: Float): Paint { fill(color); p.style = Paint.Style.STROKE; p.strokeWidth = w; p.strokeCap = Paint.Cap.ROUND; p.strokeJoin = Paint.Join.ROUND; return p }
    fun poly(paint: Paint, soft: CornerPathEffect?, vararg xy: Float) {
        path.rewind(); path.moveTo(xy[0], xy[1])
        for (i in 2 until xy.size step 2) path.lineTo(xy[i], xy[i + 1])
        path.close(); if (soft != null) paint.pathEffect = soft
        c.drawPath(path, paint)
    }
    fun rect(paint: Paint, l: Float, t: Float, rr: Float, b: Float, rad: Float) = c.drawRoundRect(l, t, rr, b, rad, rad, paint)

    fun oval(q: Paint, x: Float, y: Float, rx: Float, ry: Float) = c.drawOval(x - rx, y - ry, x + rx, y + ry, q)
    fun dot(q: Paint, x: Float, y: Float, r: Float) = c.drawCircle(x, y, r, q)
    /** Kugelig: links oben fällt Licht darauf. */
    fun ball(x: Float, y: Float, r: Float, col: Int): Paint { fill(WHITE); p.shader = RadialGradient(x - r * .35f, y - r * .45f, (r * 1.7f).coerceAtLeast(LEAST), intArrayOf(light(col, .24f), col, shade(col, .22f)), floatArrayOf(0f, .5f, 1f), Shader.TileMode.CLAMP); return p }
    fun shape(q: Paint, vararg xy: Float) { path.rewind(); path.moveTo(xy[0], xy[1]); var i = 2; while (i < xy.size) { path.cubicTo(xy[i], xy[i + 1], xy[i + 2], xy[i + 3], xy[i + 4], xy[i + 5]); i += 6 }; path.close(); c.drawPath(path, q) }
    fun soft(r: Float) = CornerPathEffect(r)

    fun glow(size: Float, col: Int, strong: Float) = sprite(size * 2, size * 2, size, size) {
        fill(WHITE); p.shader = RadialGradient(0f, 0f, size.coerceAtLeast(LEAST), intArrayOf(alpha(col, strong), alpha(col, strong * .35f), alpha(col, 0f)), floatArrayOf(0f, .4f, 1f), Shader.TileMode.CLAMP)
        c.drawCircle(0f, 0f, size, p)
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
