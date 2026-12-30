package app.meinplayer.heldenkino

import android.graphics.Canvas
import android.graphics.CornerPathEffect
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import androidx.core.graphics.withClip
import androidx.core.graphics.withRotation
import app.meinplayer.spiel.AMBER
import app.meinplayer.spiel.Brush
import app.meinplayer.spiel.CREAM
import app.meinplayer.spiel.PALETTE
import app.meinplayer.spiel.Sprite
import app.meinplayer.spiel.WHITE
import app.meinplayer.spiel.alpha
import app.meinplayer.spiel.heartPath
import app.meinplayer.spiel.light
import app.meinplayer.spiel.mix
import app.meinplayer.spiel.shade
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

val SKIN = intArrayOf(0xFFFFE0C4.toInt(), 0xFFF5C79C.toInt(), 0xFFDDA374.toInt(), 0xFFB87A50.toInt(), 0xFF8C593A.toInt(), 0xFF65402C.toInt(), 0xFFA6DCC2.toInt(), 0xFFBDB6EE.toInt())
val HAIR = intArrayOf(0xFF3A2C33.toInt(), 0xFF6E452B.toInt(), 0xFFB0703A.toInt(), 0xFFEBC062.toInt(), 0xFFDB6A42.toInt(), 0xFFEDE6DC.toInt(), 0xFF5A95E3.toInt(), 0xFFE58BBB.toInt())
private const val PLUM = 0xFF2F2440.toInt()
fun dye(i: Int, second: Boolean = false) = PALETTE.getOrNull(i) ?: if (second) 0xFFB9B4C2.toInt() else 0xFFD6D2DB.toInt()

/** Gesichter für alle Figuren: Ein Gefühl sieht bei jedem gleich aus, damit man es überall wiedererkennt. */
open class FaceBrush : Brush() {
    protected fun oval(q: Paint, x: Float, y: Float, rx: Float, ry: Float) = c.drawOval(x - rx, y - ry, x + rx, y + ry, q)
    protected fun dot(q: Paint, x: Float, y: Float, r: Float) = c.drawCircle(x, y, r, q)
    /** Kugelig: links oben fällt Licht darauf. */
    protected fun ball(x: Float, y: Float, r: Float, col: Int): Paint { fill(WHITE); p.shader = RadialGradient(x - r * .35f, y - r * .45f, r * 1.7f, intArrayOf(light(col, .24f), col, shade(col, .22f)), floatArrayOf(0f, .5f, 1f), Shader.TileMode.CLAMP); return p }
    protected fun shape(q: Paint, vararg xy: Float) { path.rewind(); path.moveTo(xy[0], xy[1]); var i = 2; while (i < xy.size) { path.cubicTo(xy[i], xy[i + 1], xy[i + 2], xy[i + 3], xy[i + 4], xy[i + 5]); i += 6 }; path.close(); c.drawPath(path, q) }
    protected fun soft(r: Float) = CornerPathEffect(r)

    /** [gap] ist der halbe Abstand der Augen, [e] ihre Grösse. */
    protected fun face(x: Float, y: Float, gap: Float, e: Float, mood: Mood, lids: Boolean, mouth: Float = e * 2.3f, blush: Int = 0xFFFF8E8E.toInt(), ink: Int = PLUM, brows: Int = ink) {
        dot(fill(alpha(blush, .42f)), x - gap * 1.65f, y + e * 1.35f, e * .78f); dot(fill(alpha(blush, .42f)), x + gap * 1.65f, y + e * 1.35f, e * .78f)
        for (k in intArrayOf(-1, 1)) {
            val ex = x + k * gap; val w = line(ink, e * .34f)
            if (lids) { c.drawArc(ex - e * .8f, y - e * .75f, ex + e * .8f, y + e * .55f, 20f, 140f, false, w); continue }
            val big = if (mood == Mood.AMAZED || mood == Mood.AFRAID) 1.22f else 1f
            if (big > 1) oval(fill(WHITE), ex, y, e * .98f, e * 1.16f)
            oval(fill(ink), ex, y, e * (if (big > 1) .62f else .74f), e * if (big > 1) .74f else 1.02f)
            dot(fill(WHITE), ex + e * .24f, y - e * .36f, e * .28f); dot(fill(alpha(WHITE, .7f)), ex - e * .22f, y + e * .4f, e * .13f)
            if (mood == Mood.TIRED) { c.withClip(ex - e, y - e * 1.4f, ex + e, y - e * .1f) { oval(fill(mix(blush, CREAM, .55f)), ex, y, e * .92f, e * 1.2f) }; c.drawLine(ex - k * e * .85f, y - e * .22f, ex + k * e * .9f, y + e * .12f, line(ink, e * .26f)) }
            val b = line(brows, e * .3f); val by = y - e * 1.75f
            when (mood) {
                Mood.HAPPY -> c.drawArc(ex - e * .8f, by - e * .1f, ex + e * .8f, by + e * 1.1f, 215f, 110f, false, b)
                Mood.SAD -> c.drawLine(ex - k * e * .7f, by - e * .25f, ex + k * e * .75f, by + e * .45f, b)
                Mood.AFRAID -> c.drawLine(ex - k * e * .6f, by - e * .55f, ex + k * e * .75f, by + e * .05f, b)
                Mood.ANGRY -> c.drawLine(ex - k * e * .85f, by + e * .75f, ex + k * e * .75f, by + e * .0f, line(brows, e * .4f))
                Mood.AMAZED -> c.drawArc(ex - e * .8f, by - e * .7f, ex + e * .8f, by + e * .6f, 205f, 130f, false, b)
                Mood.TIRED -> c.drawLine(ex - k * e * .7f, by - e * .1f, ex + k * e * .75f, by + e * .4f, b)
            }
        }
        val my = y + mouth; val m = line(ink, e * .34f)
        when {
            lids && mood != Mood.AMAZED -> c.drawArc(x - e * .55f, my - e * .5f, x + e * .55f, my + e * .2f, 20f, 140f, false, m)
            mood == Mood.HAPPY -> { path.rewind(); path.moveTo(x - e * 1.05f, my - e * .35f); path.quadTo(x, my - e * .05f, x + e * 1.05f, my - e * .35f); path.quadTo(x + e * .75f, my + e * .85f, x, my + e * .85f); path.quadTo(x - e * .75f, my + e * .85f, x - e * 1.05f, my - e * .35f); path.close(); val mouthPath = Path(path); c.drawPath(mouthPath, fill(mix(ink, 0xFF9B3B4B.toInt(), .55f))); c.withClip(mouthPath) { oval(fill(0xFFF08A8A.toInt()), x, my + e * .85f, e * .62f, e * .42f) } }
            mood == Mood.SAD -> { c.drawArc(x - e * .7f, my, x + e * .7f, my + e * .9f, 205f, 130f, false, m); val tx = x + gap + e * .75f; shape(fill(0xFF8CCBF2.toInt()), tx, y + e * .9f, tx + e * .5f, y + e * 1.7f, tx + e * .35f, y + e * 2.1f, tx, y + e * 2.1f, tx - e * .35f, y + e * 2.1f, tx - e * .5f, y + e * 1.7f, tx, y + e * .9f) }
            mood == Mood.AFRAID -> { path.rewind(); path.moveTo(x - e * .85f, my + e * .2f); for (i in 0..3) path.quadTo(x - e * .85f + (i + .5f) * e * .425f, my + (if (i % 2 == 0) -.3f else .55f) * e, x - e * .85f + (i + 1) * e * .425f, my + e * .15f); c.drawPath(path, m) }
            mood == Mood.ANGRY -> { c.drawArc(x - e * .75f, my + e * .05f, x + e * .75f, my + e * .85f, 200f, 140f, false, line(ink, e * .4f)) }
            mood == Mood.AMAZED -> { oval(fill(mix(ink, 0xFF9B3B4B.toInt(), .5f)), x, my + e * .2f, e * .46f, e * .6f) }
            else -> c.drawLine(x - e * .45f, my + e * .1f, x + e * .45f, my + e * .1f, m)
        }
    }
}

/** Die Masse einer Gestalt, als Anteil der Heldengrösse: Schulter- und Hüftbreite, Rumpf, Bein, Kopf. */
private class Build(val shoulder: Float, val hip: Float, val body: Float, val leg: Float, val head: Float, val arm: Float = .215f)
private fun build(s: Shape) = when (s) {
    Shape.NORMAL -> Build(.132f, .125f, .265f, .175f, .228f); Shape.TALL -> Build(.125f, .108f, .30f, .255f, .194f, .25f); Shape.ROUND -> Build(.155f, .205f, .30f, .135f, .222f, .20f)
    Shape.STRONG -> Build(.205f, .13f, .295f, .165f, .204f, .235f); Shape.SMALL -> Build(.112f, .118f, .20f, .115f, .238f, .165f); Shape.WHEELS -> Build(.132f, .122f, .245f, .20f, .222f)
}

/**
 * Ein Held als bewegliche Puppe. Jedes Teil wird einmal gemalt und danach nur noch bewegt; der Umhang weht als weiches Gitter.
 * @param s die Grösse in Bildpunkten
 */
class Puppet(val hero: Hero, val s: Float) : FaceBrush() {
    private val b = build(hero.shape)
    private val main = dye(hero.color); private val second = dye(hero.second, true)
    private val skin = SKIN[hero.skin]; private val hair = HAIR[hero.hairColor]
    private val hw = b.head * s; private val hh = b.head * s * .93f
    /** Wo Hüfte, Schultern und Kopfmitte liegen. */
    private val hipY = -b.leg * s; private val topY = hipY - b.body * s; private val headY = topY - hh + s * .042f
    private val wheels = hero.shape == Shape.WHEELS
    private val r = s * .012f

    private val cape by lazy { if (hero.cape == Cape.NONE || hero.cape == Cape.SCARF) null else sprite(s * 1.1f, s * .9f, s * .55f, s * .12f) { cape() } }
    private val behind by lazy { sprite(hw * 4, hh * 4.4f, hw * 2, hh * 1.8f) { hairBack() } }
    private val arm by lazy { sprite(s * .16f, s * .34f, s * .08f, s * .05f) { arm() } }
    private val leg by lazy { sprite(s * .2f, s * .36f, s * .08f, s * .04f) { leg() } }
    private val torso by lazy { sprite(s * .62f, s * .56f, s * .31f, s * .36f) { torso() } }
    private val heads = arrayOfNulls<Sprite>(Mood.entries.size * 2)
    private val chair by lazy { sprite(s * .6f, s * .5f, s * .3f, s * .42f) { chair() } }
    private val wheel by lazy { sprite(s * .36f, s * .36f, s * .18f, s * .18f) { wheel() } }
    private fun head(mood: Mood, lids: Boolean) = (mood.ordinal * 2 + if (lids) 1 else 0).let { i -> heads[i] ?: sprite(hw * 3.6f, hh * 4f, hw * 1.8f, hh * 2.4f) { paintHead(mood, lids) }.also { heads[i] = it } }

    private val pic = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
    /** Färbt die ganze Figur, etwa am Abend. */
    fun tint(filter: android.graphics.ColorFilter?) { pic.colorFilter = filter }
    private val mesh = FloatArray((MW + 1) * (MH + 1) * 2)

    /** Zeichnet den Helden mit den Füssen im Nullpunkt. [time] lässt ihn atmen, blinzeln und den Umhang wehen. */
    fun draw(to: Canvas, o: Actor, time: Float, calm: Boolean) {
        val t = if (calm) 0f else time
        pic.alpha = (o.alpha * 255).toInt().coerceIn(0, 255)
        to.save(); if (!o.right) to.scale(-1f, 1f)
        if (o.tilt != 0f) to.rotate(o.tilt, 0f, topY * .6f)
        val breathe = sin(t * .05f) * .006f
        to.scale(1f + o.squash * .8f, 1f - o.squash)
        val sit = if (wheels) 0f else o.sit; to.translate(0f, sit * b.leg * s * .72f)
        val lift = breathe * s
        cape?.let { fly(to, it, o, t, lift) }
        val nod = sin(t * .021f) * 1.4f + if (o.lids) 5f else 0f
        to.save(); to.rotate(nod, 0f, topY); put(to, behind, 0f, headY - lift); to.restore()
        if (hero.cape == Cape.SCARF) scarf(to, o, t, lift)
        if (wheels) { put(to, chair, 0f, 0f); to.save(); to.translate(s * .045f, -s * .155f); to.rotate(o.x * 120f); put(to, wheel, 0f, 0f); to.restore() }
        if (sit < .5f) legs(to, o, sit)
        arm(to, -1, o.armL, lift); arm(to, 1, o.armR, lift)
        put(to, torso, 0f, hipY)
        if (sit >= .5f) legs(to, o, sit)
        if (wheels) { to.save(); to.translate(-s * .03f, -s * .165f); to.rotate(o.x * 120f); put(to, wheel, 0f, 0f); to.restore() }
        to.save(); to.rotate(nod, 0f, topY); put(to, head(o.mood, o.lids || !calm && (time + hero.id * 57) % 290 < 7), 0f, headY - lift); to.restore()
        to.restore()
    }
    private fun put(to: Canvas, q: Sprite, x: Float, y: Float) = to.drawBitmap(q.bitmap, x - q.x, y - q.y, pic)

    private fun legs(to: Canvas, o: Actor, sit: Float) {
        if (wheels) { for (k in 0..1) { to.save(); to.translate(s * (.05f + k * .045f), hipY + s * .04f); to.rotate(-28f); put(to, leg, 0f, 0f); to.restore() }; return }
        val w = b.hip * s * .52f; val scale = b.leg / .175f
        for (k in intArrayOf(-1, 1)) { to.save(); to.translate(k * w, hipY); to.rotate(-k * 62f * sit + k * o.stride * 26f + if (o.y > .3f) (if (k < 0) 10f else -6f) else 0f); to.scale(1f, scale); put(to, leg, 0f, 0f); to.restore() }
    }
    private fun arm(to: Canvas, k: Int, angle: Float, lift: Float) { to.save(); to.translate(k * (b.shoulder * s - s * .022f), topY + s * .05f - lift * .6f); if (k > 0) to.scale(-1f, 1f); to.rotate(angle); to.scale(1f, b.arm / .215f); put(to, arm, 0f, 0f); to.restore() }

    /** Der Umhang hängt oben fest und schwingt nach unten hin immer mehr. */
    private fun fly(to: Canvas, q: Sprite, o: Actor, t: Float, lift: Float) {
        if (hero.cape == Cape.WINGS) { val f = 1f - (.10f + .22f * o.wind) * (.5f + .5f * sin(t * (.06f + .16f * o.wind))); to.save(); to.translate(0f, topY + s * .02f - lift); to.scale(f, 1f); put(to, q, 0f, 0f); to.restore(); return }
        val w = q.bitmap.width.toFloat(); val h = q.bitmap.height.toFloat(); var i = 0
        for (y in 0..MH) for (x in 0..MW) {
            val down = y.toFloat() / MH; val side = x.toFloat() / MW
            val sway = sin(t * (.045f + .05f * o.wind) - down * 2.6f + side * 1.2f) * s * (.012f + .035f * o.wind) * down - o.wind * o.wind * s * .16f * down * down
            mesh[i++] = side * w - q.x + sway; mesh[i++] = topY - lift + down * h * (1 - .10f * o.wind * down) - q.y
        }
        to.drawBitmapMesh(q.bitmap, MW, MH, mesh, 0, null, 0, pic)
    }

    private val scarfPath = Path()
    private val scarfPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
    private fun scarf(to: Canvas, o: Actor, t: Float, lift: Float) {
        val y = topY + s * .02f - lift; val a = sin(t * .05f) * s * .02f; val up = o.wind * s * .16f
        for (k in 1 downTo 0) {
            scarfPath.rewind(); scarfPath.moveTo(-s * .06f, y); scarfPath.cubicTo(-s * .2f, y + s * .02f + a, -s * .25f, y + s * (.17f + k * .05f) - up, -s * (.36f - k * .06f), y + s * (.20f + k * .07f) - up * 1.7f - a)
            scarfPaint.color = if (k == 1) shade(second, .22f) else second; scarfPaint.alpha = pic.alpha; scarfPaint.strokeWidth = s * .07f; to.drawPath(scarfPath, scarfPaint)
        }
    }

    // --- Teile ---

    private fun cape() {
        val sh = (b.shoulder + .01f) * s; val kind = hero.cape
        if (kind == Cape.WINGS) {
            for (k in intArrayOf(-1, 1)) for (n in 1 downTo 0) {
                val col = if (n == 0) light(second, .30f) else light(second, .08f); val x = k * s * .3f; val y = if (n == 0) -s * .02f else s * .24f; val rx = s * (if (n == 0) .20f else .14f); val ry = s * (if (n == 0) .125f else .10f)
                c.withRotation(k * (if (n == 0) -24f else 24f), 0f, s * .08f) {
                    shape(fade(y - ry, y + ry, light(col, .25f), col), k * s * .04f, s * .08f, k * s * .12f, y - ry * 1.5f, x + k * rx * .9f, y - ry * 1.4f, x + k * rx * .8f, y, x + k * rx * .7f, y + ry * 1.3f, k * s * .14f, y + ry * 1.1f, k * s * .04f, s * .08f)
                    dot(fill(alpha(WHITE, .55f)), x + k * rx * .35f, y - ry * .25f, ry * .28f); dot(fill(alpha(WHITE, .4f)), x - k * rx * .15f, y + ry * .1f, ry * .18f)
                    c.drawLine(k * s * .07f, s * .075f, x + k * rx * .3f, y + ry * .1f, line(alpha(WHITE, .5f), s * .008f))
                }
            }
            return
        }
        val long = if (kind == Cape.SHORT) b.body * s * 1.05f else (b.body + b.leg) * s * if (wheels) .8f else .97f
        val half = sh * 1.12f + long * if (kind == Cape.SHORT) .24f else .30f
        val lobes = if (kind == Cape.LEAF) 5 else 4
        path.rewind(); path.moveTo(-sh * .85f, s * .015f); path.cubicTo(-sh * 1.25f, long * .3f, -half * .95f, long * .55f, -half, long)
        for (i in 0 until lobes) { val x0 = -half + 2 * half * i / lobes; val x1 = -half + 2 * half * (i + 1) / lobes; if (kind == Cape.LEAF) { path.lineTo((x0 + x1) / 2, long + s * .055f); path.lineTo(x1, long - s * .01f) } else path.quadTo((x0 + x1) / 2, long + s * .038f, x1, long) }
        path.cubicTo(half * .95f, long * .55f, sh * 1.25f, long * .3f, sh * .85f, s * .015f); path.close()
        val outline = Path(path); val col = if (kind == Cape.LEAF) mix(second, PALETTE[2], .35f) else second
        c.drawPath(outline, fade(0f, long, shade(col, .16f), shade(col, .02f)).apply { if (kind == Cape.LEAF) pathEffect = soft(s * .02f) })
        c.withClip(outline) {
            // Falten: aussen hell, innen im Schatten des Körpers.
            for (i in -2..2) { val x = i * half * .42f; path.rewind(); path.moveTo(i * sh * .3f, 0f); path.quadTo(x * .8f, long * .5f, x, long * 1.1f); c.drawPath(path, line(alpha(if (i % 2 == 0) shade(col, .5f) else light(col, .5f), .20f), s * .028f)) }
            if (kind == Cape.LEAF) for (i in 1..3) for (k in intArrayOf(-1, 1)) c.drawLine(k * s * .02f, long * i * .26f, k * half * (.3f + i * .2f), long * (i * .26f + .16f), line(alpha(light(col, .6f), .5f), s * .008f))
            else for (i in 0 until lobes) { val x0 = -half + 2 * half * i / lobes; val x1 = -half + 2 * half * (i + 1) / lobes; path.rewind(); path.moveTo(x0, long - s * .022f); path.quadTo((x0 + x1) / 2, long + s * .016f, x1, long - s * .022f); c.drawPath(path, line(light(col, .45f), s * .012f)) }
        }
    }

    private fun arm() {
        val w = s * .042f; val l = s * .215f
        rect(fade(0f, l, light(main, .06f), shade(main, .16f)), -w, -w * .9f, w, l * .72f, w)
        if (hero.suit == Suit.STRIPES) for (i in 0..2) c.drawLine(-w * .8f, l * (.12f + i * .2f), w * .8f, l * (.12f + i * .2f), line(light(second, .1f), s * .017f))
        if (hero.suit == Suit.OVERALL) rect(fade(0f, l, light(second, .3f), light(second, .1f)), -w, -w * .9f, w, l * .72f, w)
        rect(fill(light(second, .25f)), -w * 1.2f, l * .60f, w * 1.2f, l * .72f, w * .5f)
        dot(ball(0f, l * .84f, w * 1.16f, second), 0f, l * .84f, w * 1.16f); dot(ball(w * .8f, l * .76f, w * .5f, second), w * .85f, l * .77f, w * .5f)
    }

    private fun leg() {
        val w = s * .048f; val l = s * .175f; val pants = if (hero.suit == Suit.OVERALL || hero.suit == Suit.PLAIN) main else shade(main, .12f)
        rect(fade(0f, l, shade(pants, .10f), shade(pants, .22f)), -w, -s * .03f, w, l * .8f, w)
        rect(fade(l * .5f, l, light(second, .08f), shade(second, .12f)), -w * 1.1f, l * .52f, w * 1.1f, l * .96f, w * .6f)
        rect(fade(l * .7f, l, light(second, .08f), shade(second, .15f)), -w * 1.1f, l * .72f, w * 1.75f, l, w * .7f)
        rect(fill(light(second, .35f)), -w * 1.2f, l * .5f, w * 1.2f, l * .6f, w * .4f); rect(fill(shade(second, .5f)), -w * 1.1f, l * .95f, w * 1.75f, l * 1.01f, w * .2f)
    }

    private fun torso() {
        val sh = b.shoulder * s; val hip = b.hip * s; val t = -b.body * s; val round = hero.shape == Shape.ROUND; val m = t * .45f
        // Der Hals gehört zum Rumpf, sonst klafft beim Nicken eine Lücke.
        rect(fill(shade(skin, .14f)), -s * .042f, t - s * .035f, s * .042f, t + s * .04f, s * .02f)
        fun outline(low: Float, wide: Float) { path.rewind(); path.moveTo(-sh * .62f, t); path.cubicTo(-sh * 1.08f, t, -sh * 1.05f, t * .72f, -(if (round) hip * 1.05f else (sh + hip) * .5f), m); path.cubicTo(-hip * 1.05f, t * .2f, -wide, low * .5f, -wide, low * .55f); path.quadTo(-wide, low, -wide * .7f, low); path.lineTo(wide * .7f, low); path.quadTo(wide, low, wide, low * .55f)
            path.cubicTo(wide, low * .5f, hip * 1.05f, t * .2f, (if (round) hip * 1.05f else (sh + hip) * .5f), m); path.cubicTo(sh * 1.05f, t * .72f, sh * 1.08f, t, sh * .62f, t); path.close() }
        val coat = hero.suit == Suit.COAT
        outline(if (coat) s * .11f else s * .035f, if (coat) hip * 1.28f else hip); val body = Path(path); val shirt = if (hero.suit == Suit.OVERALL) light(second, .28f) else main
        fill(WHITE); p.shader = LinearGradient(-sh, 0f, sh * 1.1f, 0f, intArrayOf(light(shirt, .16f), shirt, shade(shirt, .20f)), floatArrayOf(0f, .5f, 1f), Shader.TileMode.CLAMP); c.drawPath(body, p)
        c.withClip(body) {
            when (hero.suit) {
                Suit.PLAIN -> { rect(fill(second), -s, -s * .035f, s, s * .008f, 0f); rect(fill(AMBER), -s * .03f, -s * .044f, s * .03f, s * .016f, s * .012f); rect(fill(shade(AMBER, .3f)), -s * .014f, -s * .028f, s * .014f, s * .0f, s * .006f) }
                Suit.STRIPES -> for (i in 0..5) c.drawRect(-s, t + s * (.05f + i * .062f), s, t + s * (.08f + i * .062f), fill(light(second, .12f)))
                Suit.YOKE -> { path.rewind(); path.moveTo(-sh * 1.3f, t - s * .02f); path.lineTo(-sh * 1.3f, t + s * .06f); path.quadTo(-sh * .6f, t + s * .10f, 0f, t + s * .165f); path.quadTo(sh * .6f, t + s * .10f, sh * 1.3f, t + s * .06f); path.lineTo(sh * 1.3f, t - s * .02f); path.close(); c.drawPath(path, fill(second)); c.drawPath(path, line(light(second, .45f), s * .009f)); rect(fill(second), -s, -s * .02f, s, s * .012f, 0f) }
                Suit.DOTS -> for (i in 0..17) dot(fill(light(second, .15f)), sh * (-1.1f + (i % 5) * .55f + (i / 5 % 2) * .27f), t + s * (.045f + (i / 5) * .075f), s * .018f)
                Suit.OVERALL -> { rect(fade(t, 0f, light(main, .10f), shade(main, .08f)), -sh * .62f, t + s * .085f, sh * .62f, s * .06f, s * .025f); c.drawRect(-s, m * .75f, s, s * .1f, fade(m, 0f, main, shade(main, .10f)))
                    for (k in intArrayOf(-1, 1)) { c.drawLine(k * sh * .72f, t, k * sh * .45f, t + s * .12f, line(shade(main, .10f), s * .03f)); dot(fill(AMBER), k * sh * .46f, t + s * .115f, s * .013f) }; rect(fill(alpha(shade(main, .4f), .22f)), -sh * .4f, -s * .055f, sh * .4f, -s * .005f, s * .015f) }
                Suit.COAT -> { path.rewind(); path.moveTo(-sh * .42f, t); path.lineTo(0f, t + s * .12f); path.lineTo(sh * .42f, t); path.close(); c.drawPath(path, fill(CREAM)); c.drawLine(0f, t + s * .11f, 0f, s * .12f, line(shade(main, .35f), s * .009f)); for (k in intArrayOf(-1, 1)) poly(fill(second), soft(s * .008f), k * sh * .42f, t, k * sh * .02f, t + s * .13f, k * sh * .66f, t + s * .09f, k * sh * .62f, t)
                    for (i in 0..1) for (k in intArrayOf(-1, 1)) dot(fill(AMBER), k * s * .035f, -s * (.045f - i * .06f), s * .012f) }
            }
            // Unten wird es dunkler, dadurch wirkt der Rumpf rund.
            c.drawRect(-s, t, s, s * .12f, fade(t * .3f, s * .09f, alpha(PLUM, 0f), alpha(PLUM, .16f)))
        }
        if (hero.emblem != Emblem.NONE) { val y = t + s * (if (hero.suit == Suit.OVERALL) .13f else if (hero.suit == Suit.COAT) .145f else .098f); val e = s * .062f; dot(fill(alpha(PLUM, .22f)), 0f, y + e * .1f, e * 1.02f); dot(fill(CREAM), 0f, y, e); dot(line(AMBER, e * .13f), 0f, y, e * .95f); emblem(hero.emblem, hero.drawing, 0f, y, e * .72f, if (hero.color == BLANK) 0xFF8D86A0.toInt() else if (hero.color == 7) second else main) }
        when (hero.cape) {
            Cape.LONG, Cape.SHORT, Cape.LEAF -> { for (k in intArrayOf(-1, 1)) shape(fade(t - s * .02f, t + s * .05f, light(second, .16f), second), k * sh * .95f, t + s * .045f, k * sh * .9f, t - s * .01f, k * sh * .4f, t - s * .03f, 0f, t + s * .012f, k * s * .01f, t + s * .05f, k * sh * .5f, t + s * .06f, k * sh * .95f, t + s * .045f); dot(ball(0f, t + s * .028f, s * .02f, AMBER), 0f, t + s * .028f, s * .021f) }
            Cape.SCARF -> { rect(fade(t - s * .03f, t + s * .05f, light(second, .14f), shade(second, .08f)), -sh * .82f, t - s * .028f, sh * .82f, t + s * .045f, s * .035f); c.drawLine(-sh * .5f, t + s * .008f, sh * .4f, t + s * .014f, line(alpha(shade(second, .5f), .25f), s * .008f)) }
            else -> Unit
        }
    }

    private fun chair() {
        val far = shade(second, .25f)
        c.drawLine(-s * .15f, -s * .40f, -s * .14f, -s * .12f, line(shade(second, .35f), s * .022f)); c.drawLine(-s * .19f, -s * .40f, -s * .14f, -s * .39f, line(PLUM, s * .024f))
        rect(fade(-s * .38f, -s * .15f, light(far, .1f), far), -s * .15f, -s * .37f, s * .15f, -s * .13f, s * .035f)
        c.drawLine(s * .08f, -s * .14f, s * .2f, -s * .035f, line(shade(second, .3f), s * .02f)); c.drawLine(s * .15f, -s * .02f, s * .27f, -s * .02f, line(PLUM, s * .02f)); dot(fill(PLUM), s * .15f, -s * .035f, s * .034f); dot(fill(0xFFCBC5D8.toInt()), s * .15f, -s * .035f, s * .015f)
    }
    private fun wheel() {
        val w = s * .15f; dot(line(PLUM, s * .026f), 0f, 0f, w); dot(line(light(second, .15f), s * .018f), 0f, 0f, w * .86f)
        for (i in 0..5) { val a = i * PI / 3; c.drawLine(0f, 0f, (cos(a) * w * .8f).toFloat(), (sin(a) * w * .8f).toFloat(), line(0xFFE4DFEE.toInt(), s * .009f)) }
        dot(ball(0f, 0f, w * .3f, AMBER), 0f, 0f, w * .26f)
    }

    // --- Kopf ---

    private fun hairBack() {
        val h = hair; val dark = shade(h, .28f)
        when (hero.hair) {
            Hair.LONG -> shape(fade(-hh, hh * 1.6f, h, dark), -hw * .7f, -hh * .9f, -hw * 1.6f, -hh * .4f, -hw * 1.25f, hh * .9f, -hw * 1.32f, hh * 1.45f, -hw * .7f, hh * 1.75f, hw * .7f, hh * 1.75f, hw * 1.32f, hh * 1.45f, hw * 1.25f, hh * .9f, hw * 1.6f, -hh * .4f, hw * .7f, -hh * .9f, 0f, -hh * 1.5f, 0f, -hh * 1.5f, -hw * .7f, -hh * .9f)
            Hair.CURLS -> for (i in 0..12) { val a = PI + (i - 1.2) * PI / 9.6; val x = (cos(a) * hw * 1.06).toFloat(); val y = (sin(a) * hh * 1.05).toFloat() - hh * .05f; dot(ball(x, y, hw * .38f, if (i % 2 == 0) h else shade(h, .08f)), x, y, hw * .37f) }
            Hair.TAIL -> { c.withRotation(18f, -hw * .8f, -hh * .5f) { shape(fade(-hh * .7f, hh * 1.3f, h, dark), -hw * .75f, -hh * .8f, -hw * 1.9f, -hh * 1.1f, -hw * 1.75f, hh * .5f, -hw * 1.25f, hh * 1.25f, -hw * 1.2f, hh * .5f, -hw * .9f, hh * .1f, -hw * .6f, -hh * .3f) }; dot(fill(second), -hw * .88f, -hh * .56f, hw * .15f) }
            Hair.BUNS -> for (k in intArrayOf(-1, 1)) { dot(ball(k * hw * .82f, -hh * .98f, hw * .42f, h), k * hw * .82f, -hh * .98f, hw * .42f); c.drawArc(k * hw * .82f - hw * .24f, -hh * 1.22f, k * hw * .82f + hw * .24f, -hh * .75f, 200f, 200f, false, line(alpha(dark, .55f), hw * .05f)); }
            Hair.BRAIDS -> for (k in intArrayOf(-1, 1)) { for (i in 0..3) { val x = k * hw * (1.02f + i * .05f); val y = hh * (.18f + i * .34f); oval(ball(x, y, hw * .24f, if (i % 2 == 0) h else shade(h, .07f)), x, y, hw * (.22f - i * .015f), hh * .22f) }; dot(fill(second), k * hw * 1.18f, hh * 1.4f, hw * .11f); oval(fill(dark), k * hw * 1.2f, hh * 1.62f, hw * .11f, hh * .18f) }
            Hair.HOOD -> shape(fade(-hh * 1.7f, hh * 1.2f, light(main, .12f), shade(main, .22f)), 0f, -hh * 1.62f, hw * .5f, -hh * 1.45f, hw * 1.42f, -hh * .8f, hw * 1.2f, hh * .5f, hw * 1.1f, hh * 1.15f, -hw * 1.1f, hh * 1.15f, -hw * 1.2f, hh * .5f, -hw * 1.42f, -hh * .8f, -hw * .5f, -hh * 1.45f, 0f, -hh * 1.62f)
            Hair.CREST -> for (i in 0..5) { val a = -PI / 2 + (i - 3.1) * .30; val x = (cos(a) * hw * 1.02).toFloat(); val y = (sin(a) * hh * 1.05).toFloat(); c.withRotation((i - 3) * 17f, x, y) { shape(fade(y - hh * .6f, y + hh * .2f, light(h, .14f), h), x - hw * .2f, y + hh * .2f, x - hw * .22f, y - hh * .3f, x - hw * .08f, y - hh * .52f, x, y - hh * .55f, x + hw * .12f, y - hh * .5f, x + hw * .24f, y - hh * .2f, x + hw * .2f, y + hh * .2f) } }
            else -> Unit
        }
    }

    private fun skull() { path.rewind(); path.addRoundRect(RectF(-hw, -hh, hw, hh), floatArrayOf(hw * .92f, hh * .95f, hw * .92f, hh * .95f, hw * .80f, hh * .86f, hw * .80f, hh * .86f), Path.Direction.CW) }

    private fun paintHead(mood: Mood, lids: Boolean) {
        val ears = hero.hair != Hair.HOOD && hero.hair != Hair.HELMET && hero.hair != Hair.CAP && hero.hair != Hair.LONG
        if (ears) for (k in intArrayOf(-1, 1)) { oval(fill(shade(skin, .06f)), k * hw * .99f, hh * .12f, hw * .15f, hh * .19f); oval(fill(shade(skin, .20f)), k * hw * 1.0f, hh * .13f, hw * .08f, hh * .11f) }
        skull(); val sk = Path(path); fill(WHITE); p.shader = RadialGradient(-hw * .25f, -hh * .35f, hw * 1.9f, intArrayOf(light(skin, .16f), skin, shade(skin, .18f)), floatArrayOf(0f, .55f, 1f), Shader.TileMode.CLAMP); c.drawPath(sk, p)
        val fx = hw * .07f; val fy = hh * .20f; val gap = hw * .37f; val e = hw * .150f
        val brow = if (hero.hair == Hair.NONE || hero.hair == Hair.HOOD || hero.hair == Hair.HELMET || hero.hair == Hair.CAP) mix(skin, PLUM, .72f) else mix(hair, PLUM, .35f)
        c.withClip(sk) { mask(fx, fy, gap, e, true) }
        if (hero.face == Face.BEARD) { val bh = if (hero.hair == Hair.NONE) HAIR[hero.hairColor] else hair; c.withClip(sk) { shape(fade(fy + hh * .2f, hh, bh, shade(bh, .2f)), -hw * 1.05f, hh * .15f, -hw * .85f, hh * .35f, -hw * .6f, fy + hh * .34f, fx - hw * .28f, fy + hh * .36f, fx, fy + hh * .20f, fx, fy + hh * .20f, fx + hw * .28f, fy + hh * .36f, hw * .6f, fy + hh * .34f, hw * .85f, hh * .35f, hw * 1.05f, hh * .15f, hw * 1.1f, hh * 1.3f, -hw * 1.1f, hh * 1.3f, -hw * 1.05f, hh * .15f) } }
        val inkMouth = PLUM
        if (hero.face == Face.BEARD) oval(fill(mix(skin, WHITE, .12f)), fx, fy + e * 2.75f, e * 1.5f, e * 1.05f)
        face(fx, fy, gap, e, mood, lids, e * 2.65f, 0xFFFF7F86.toInt(), inkMouth, brow)
        dot(fill(shade(skin, .16f)), fx + hw * .015f, fy + e * 1.15f, e * .34f)
        when (hero.face) {
            Face.FRECKLES -> for (k in intArrayOf(-1, 1)) for (i in 0..2) dot(fill(alpha(shade(skin, .45f), .75f)), fx + k * (gap * 1.45f + (i - 1) * e * .55f), fy + e * (1.25f + (i % 2) * .5f), e * .13f)
            Face.GLASSES -> { for (k in intArrayOf(-1, 1)) { dot(fill(alpha(WHITE, .22f)), fx + k * gap, fy, e * 1.72f); dot(line(0xFF4A3B66.toInt(), e * .30f), fx + k * gap, fy, e * 1.72f) }; c.drawLine(fx - gap + e * 1.72f, fy - e * .1f, fx + gap - e * 1.72f, fy - e * .1f, line(0xFF4A3B66.toInt(), e * .3f)) }
            Face.LASHES -> for (k in intArrayOf(-1, 1)) for (i in 0..2) { val a = (if (k > 0) -.95 else PI + .95) + k * i * .42; val x0 = fx + k * gap; val r0 = e * .95f; c.drawLine(x0 + (cos(a) * r0).toFloat(), fy + (sin(a) * r0 * 1.1).toFloat(), x0 + (cos(a) * r0 * 1.55).toFloat(), fy + (sin(a) * r0 * 1.6).toFloat(), line(PLUM, e * .2f)) }
            Face.GAP -> if (mood == Mood.HAPPY && !lids) { for (k in intArrayOf(-1, 1)) rect(fill(WHITE), fx + k * e * .34f - e * .22f, fy + e * 2.38f, fx + k * e * .34f + e * .22f, fy + e * 2.85f, e * .09f) }
            else -> Unit
        }
        c.withClip(sk) { mask(fx, fy, gap, e, false) }
        hairFront(sk)
        if (hero.mask == Mask.GOGGLES) goggles(fx, fy, gap, e)
        if (hero.mask == Mask.VISOR) visor(fx, fy, e)
    }

    /** Masken liegen hinter den Augen, damit man das Gefühl immer sieht. */
    private fun mask(x: Float, y: Float, gap: Float, e: Float, under: Boolean) {
        when (hero.mask) {
            Mask.BAND -> if (under) { shape(fade(y - e * 2.4f, y + e * 2.2f, light(second, .12f), shade(second, .10f)), -hw * 1.1f, y - e * 1.5f, -hw * .6f, y - e * 2.5f, x - gap * .4f, y - e * 2.3f, x, y - e * 1.55f, x + gap * .4f, y - e * 2.3f, hw * .6f, y - e * 2.5f, hw * 1.1f, y - e * 1.5f, hw * 1.1f, y + e * 1.0f, x + gap * 1.5f, y + e * 2.3f, x, y + e * .75f, x - gap * 1.5f, y + e * 2.3f, -hw * 1.1f, y + e * 1.0f, -hw * 1.1f, y - e * 1.5f); for (k in intArrayOf(-1, 1)) oval(fill(light(skin, .55f)), x + k * gap, y, e * 1.28f, e * 1.42f) }
            Mask.PETAL -> if (under) for (k in intArrayOf(-1, 1)) { for (i in 0..6) { val a = i * 2 * PI / 7 - PI / 2; val px = x + k * gap + (cos(a) * e * 1.65).toFloat(); val py = y + (sin(a) * e * 1.65).toFloat(); dot(fill(if (i % 2 == 0) light(second, .15f) else light(second, .34f)), px, py, e * .86f) }; dot(fill(light(skin, .6f)), x + k * gap, y, e * 1.45f) }
            Mask.PAINT -> if (under) for (k in intArrayOf(-1, 1)) { val w = line(second, e * .5f); for (i in 0..1) c.drawArc(x + k * gap * 1.75f - e * (1.1f + i * .85f), y + e * (.5f - i * .5f), x + k * gap * 1.75f + e * (1.1f + i * .85f), y + e * (2.7f + i * .7f), if (k > 0) -60f else 120f, 120f, false, w); dot(fill(light(second, .3f)), x + k * gap * 1.2f, y - e * 2.6f, e * .34f) }
            else -> Unit
        }
    }
    private fun goggles(x: Float, y: Float, gap: Float, e: Float) {
        c.drawLine(-hw * .98f, y - e * .1f, hw * .98f, y - e * .1f, line(0xFF6D4B3A.toInt(), e * 1.0f))
        // Die Gläser sind durchsichtig gedacht: Darunter liegen dieselben Augen noch einmal gross.
        for (k in intArrayOf(-1, 1)) { val gx = x + k * gap * 1.04f; dot(fill(0xFFC98F3E.toInt()), gx, y, e * 2.25f); dot(fill(0xFFF2C466.toInt()), gx - e * .08f, y - e * .1f, e * 2.05f); dot(fade(y - e * 1.7f, y + e * 1.7f, 0xFFD6F2FB.toInt(), 0xFF9AD7EE.toInt()), gx, y, e * 1.66f); oval(fill(PLUM), gx, y + e * .05f, e * .72f, e * .98f); dot(fill(WHITE), gx + e * .24f, y - e * .32f, e * .28f); c.drawArc(gx - e * 1.35f, y - e * 1.35f, gx + e * 1.35f, y + e * 1.35f, 190f, 60f, false, line(alpha(WHITE, .85f), e * .22f)) }
    }
    private fun visor(x: Float, y: Float, e: Float) {
        val q = RectF(-hw * 1.02f, y - e * 1.75f, hw * 1.02f, y + e * 1.55f)
        c.drawRoundRect(q, e * 1.5f, e * 1.5f, fill(alpha(light(second, .2f), .46f))); c.drawRoundRect(q, e * 1.5f, e * 1.5f, line(light(second, .15f), e * .34f)); c.drawLine(q.left + e * 1.4f, q.top + e * .7f, q.left + e * 4f, q.top + e * .7f, line(alpha(WHITE, .85f), e * .3f))
    }

    /** Der Ansatz über der Stirn, von Schläfe zu Schläfe. [low] ist die Stirnhöhe in der Mitte. */
    private fun crown(col: Int, swell: Float, vararg fringe: Float) {
        path.rewind(); path.moveTo(-hw * 1.02f, hh * .02f); path.cubicTo(-hw * (1.08f + swell), -hh * .75f, -hw * .62f, -hh * (1.05f + swell), 0f, -hh * (1.06f + swell)); path.cubicTo(hw * .62f, -hh * (1.05f + swell), hw * (1.08f + swell), -hh * .75f, hw * 1.02f, hh * .02f)
        var i = 0; while (i < fringe.size) { path.quadTo(hw * fringe[i], hh * fringe[i + 1], hw * fringe[i + 2], hh * fringe[i + 3]); i += 4 }
        path.close(); val q = Path(path); fill(WHITE); p.shader = LinearGradient(-hw * .4f, -hh * 1.2f, hw * .4f, hh * .1f, intArrayOf(light(col, .20f), col, shade(col, .16f)), null, Shader.TileMode.CLAMP); c.drawPath(q, p)
        c.withClip(q) { c.drawArc(-hw * .72f, -hh * .92f, hw * .5f, hh * .3f, 215f, 62f, false, line(alpha(WHITE, .26f), hw * .10f)) }
    }

    private fun hairFront(sk: Path) {
        val h = hair
        when (hero.hair) {
            Hair.NONE -> c.withClip(sk) { oval(fill(alpha(WHITE, .22f)), -hw * .3f, -hh * .68f, hw * .34f, hh * .14f) }
            Hair.SHORT -> crown(h, .05f, .92f, -.28f, .72f, -.42f, .2f, -.30f, -.38f, -.50f, -.55f, -.30f, -.88f, -.32f, -.94f, -.12f, -1.02f, .02f)
            Hair.TOUSLED -> { for (i in 0..7) { val a = PI * (1.02 + i * .137); val x = (cos(a) * hw * .98).toFloat(); val y = (sin(a) * hh * .98).toFloat() - hh * .04f; c.withRotation((i - 3.5f) * 26f + 8f * (i % 2), x, y) { shape(fill(if (i % 2 == 0) h else light(h, .08f)), x - hw * .25f, y + hh * .15f, x - hw * .24f, y - hh * .22f, x - hw * .1f, y - hh * .36f, x + hw * .05f, y - hh * .40f, x + hw * .12f, y - hh * .2f, x + hw * .26f, y - hh * .05f, x + hw * .25f, y + hh * .15f) } }
                crown(h, .02f, .95f, -.35f, .66f, -.28f, .52f, -.60f, .26f, -.24f, .08f, -.60f, -.2f, -.22f, -.36f, -.58f, -.64f, -.24f, -.9f, -.4f, -1.02f, .02f) }
            Hair.BRAIDS -> { crown(h, .05f, .9f, -.5f, .3f, -.66f, .1f, -.72f, 0f, -.86f, -.1f, -.72f, -.3f, -.66f, -.9f, -.5f, -1.02f, .02f); c.drawLine(0f, -hh * 1.08f, 0f, -hh * .8f, line(alpha(shade(h, .5f), .5f), hw * .035f)); for (k in intArrayOf(-1, 1)) dot(ball(k * hw * 1.0f, -hh * .02f, hw * .12f, second), k * hw * 1.0f, -hh * .02f, hw * .12f) }
            Hair.LONG -> { crown(h, .07f, 1.0f, .5f, .96f, .62f, .74f, -.1f, .34f, -.46f, -.1f, -.62f, -.34f, -.74f, -.5f, -.34f, -.86f, -.2f, -.8f, .3f, -.96f, .62f, -1.0f, .5f, -1.02f, .02f); rect(fill(second), -hw * .80f, -hh * .80f, -hw * .52f, -hh * .68f, hw * .05f) }
            Hair.CURLS -> for (i in 0..6) { val x = hw * (-.84f + i * .28f); val y = -hh * (.62f + .24f * (1 - abs(i - 3) / 3f)) + (i % 2) * hh * .06f; dot(ball(x, y, hw * .29f, if (i % 2 == 0) light(h, .05f) else h), x, y, hw * .29f) }
            Hair.TAIL -> { crown(h, .04f, .88f, -.3f, .8f, -.44f, .1f, -.52f, -.62f, -.62f, -.86f, -.4f, -1.02f, .02f); c.drawArc(-hw * .85f, -hh * 1.0f, hw * .9f, hh * .2f, 190f, 90f, false, line(alpha(shade(h, .5f), .35f), hw * .03f)) }
            Hair.BUNS -> { crown(h, .04f, .92f, -.32f, .82f, -.36f, .52f, -.18f, .3f, -.5f, .04f, -.24f, -.12f, -.52f, -.42f, -.2f, -.6f, -.46f, -.82f, -.28f, -1.02f, .02f); for (k in intArrayOf(-1, 1)) dot(line(second, hw * .07f), k * hw * .70f, -hh * .78f, hw * .1f) }
            Hair.CREST -> crown(h, -.02f, .98f, -.35f, .92f, -.5f, .6f, -.78f, .34f, -.7f, .1f, -.34f, -.12f, -.74f, -.5f, -.8f, -.92f, -.5f, -.98f, -.3f, -1.02f, .02f)
            Hair.HOOD -> { val open = Path().apply { addRoundRect(RectF(-hw * .92f, -hh * .74f, hw * .92f, hh * 1.02f), hw * .84f, hh * .84f, Path.Direction.CW) }; val whole = Path().apply { addRoundRect(RectF(-hw * 1.14f, -hh * 1.16f, hw * 1.14f, hh * 1.08f), hw * 1.02f, hh * 1.02f, Path.Direction.CW) }; whole.op(open, Path.Op.DIFFERENCE)
                c.drawPath(whole, fade(-hh * 1.2f, hh, light(main, .14f), shade(main, .10f))); c.drawPath(open, line(light(second, .10f), hw * .085f)) }
            Hair.HELMET -> { val dome = Path().apply { addRoundRect(RectF(-hw * 1.12f, -hh * 1.24f, hw * 1.12f, hh * .62f), hw * 1.05f, hh * .95f, Path.Direction.CW) }; val open = Path().apply { addRoundRect(RectF(-hw * .84f, -hh * .42f, hw * .92f, hh * 1.4f), hw * .5f, hh * .5f, Path.Direction.CW) }; dome.op(open, Path.Op.DIFFERENCE)
                fill(WHITE); p.shader = RadialGradient(-hw * .4f, -hh * .8f, hw * 2.2f, intArrayOf(light(main, .42f), main, shade(main, .28f)), floatArrayOf(0f, .4f, 1f), Shader.TileMode.CLAMP); c.drawPath(dome, p)
                c.withClip(dome) { shape(fill(second), -hw * .16f, -hh * 1.3f, -hw * .2f, -hh * .9f, -hw * .2f, -hh * .6f, -hw * .16f, -hh * .3f, hw * .24f, -hh * .3f, hw * .24f, -hh * .3f, hw * .24f, -hh * .3f, hw * .24f, -hh * .8f, hw * .2f, -hh * 1.3f, hw * .16f, -hh * 1.3f, 0f, -hh * 1.3f, 0f, -hh * 1.3f, -hw * .16f, -hh * 1.3f); c.drawArc(-hw * .95f, -hh * 1.08f, hw * .4f, hh * .3f, 195f, 50f, false, line(alpha(WHITE, .7f), hw * .09f)) }
                c.drawLine(-hw * .84f, -hh * .42f + hh * .5f, -hw * .84f, hh * .42f, line(light(main, .35f), hw * .06f))
                for (k in intArrayOf(-1, 1)) dot(ball(k * hw * 1.08f, hh * .06f, hw * .2f, second), k * hw * 1.08f, hh * .06f, hw * .2f); c.drawLine(hw * .05f, -hh * 1.22f, hw * .12f, -hh * 1.46f, line(0xFFCBC5D8.toInt(), hw * .05f)); dot(ball(hw * .14f, -hh * 1.52f, hw * .11f, AMBER), hw * .14f, -hh * 1.52f, hw * .11f) }
            Hair.CAP -> { val hide = 0xFF9A6A45.toInt(); for (k in intArrayOf(-1, 1)) rect(fade(-hh * .3f, hh * .75f, hide, shade(hide, .2f)), k * hw * .98f - hw * .2f, -hh * .4f, k * hw * .98f + hw * .2f, hh * .70f, hw * .19f); crown(hide, .08f, .95f, -.42f, .6f, -.52f, 0f, -.60f, -.6f, -.52f, -.95f, -.42f, -1.02f, .02f)
                c.drawArc(-hw * 1.0f, -hh * .78f, hw * 1.0f, hh * .3f, 200f, 140f, false, line(0xFFF1DFC2.toInt(), hw * .13f)); for (k in intArrayOf(-1, 1)) { dot(fill(0xFFC98F3E.toInt()), k * hw * .3f, -hh * .88f, hw * .25f); dot(fade(-hh * 1.1f, -hh * .6f, 0xFFD6F2FB.toInt(), 0xFF8CCBE6.toInt()), k * hw * .3f, -hh * .88f, hw * .18f); dot(fill(alpha(WHITE, .8f)), k * hw * .3f - hw * .06f, -hh * .95f, hw * .05f) } }
        }
    }

    // --- Zeichen auf der Brust ---

    fun emblem(e: Emblem, drawing: Long, x: Float, y: Float, r: Float, col: Int) {
        val q = fill(col)
        when (e) {
            Emblem.NONE -> Unit
            Emblem.SUN -> { for (i in 0..7) { val a = i * PI / 4; c.drawLine(x + (cos(a) * r * .66).toFloat(), y + (sin(a) * r * .66).toFloat(), x + (cos(a) * r * .98).toFloat(), y + (sin(a) * r * .98).toFloat(), line(col, r * .2f)) }; dot(fill(col), x, y, r * .5f) }
            Emblem.MOON -> { val full = Path().apply { addCircle(x - r * .1f, y, r * .85f, Path.Direction.CW) }; full.op(Path().apply { addCircle(x + r * .32f, y - r * .22f, r * .7f, Path.Direction.CW) }, Path.Op.DIFFERENCE); c.drawPath(full, q) }
            Emblem.CLOUD -> { dot(q, x - r * .45f, y + r * .12f, r * .36f); dot(q, x - r * .02f, y - r * .14f, r * .48f); dot(q, x + r * .48f, y + r * .14f, r * .34f); c.drawRoundRect(x - r * .8f, y + r * .05f, x + r * .82f, y + r * .5f, r * .22f, r * .22f, q) }
            Emblem.LEAF -> { shape(q, x - r * .75f, y + r * .7f, x - r * .95f, y - r * .5f, x + r * .1f, y - r * .95f, x + r * .85f, y - r * .8f, x + r * .95f, y + r * .1f, x + r * .4f, y + r * .9f, x - r * .75f, y + r * .7f); c.drawLine(x - r * .75f, y + r * .72f, x + r * .45f, y - r * .42f, line(CREAM, r * .13f)) }
            Emblem.WAVE -> for (i in 0..1) { path.rewind(); path.moveTo(x - r * .85f, y - r * .15f + i * r * .5f); path.cubicTo(x - r * .4f, y - r * .75f + i * r * .5f, x - r * .1f, y + r * .35f + i * r * .5f, x + r * .85f, y - r * .3f + i * r * .5f); c.drawPath(path, line(col, r * .28f)) }
            Emblem.HEART -> { c.save(); c.translate(x, y + r * .05f); heartPath(path, r * .85f); c.drawPath(path, q); c.restore() }
            Emblem.FISH -> { oval(q, x + r * .15f, y, r * .66f, r * .46f); poly(fill(col), soft(r * .1f), x - r * .3f, y, x - r * .95f, y - r * .5f, x - r * .95f, y + r * .5f); dot(fill(CREAM), x + r * .45f, y - r * .1f, r * .12f) }
            Emblem.CROWN -> { poly(q, soft(r * .08f), x - r * .75f, y + r * .5f, x - r * .85f, y - r * .4f, x - r * .38f, y, x, y - r * .7f, x + r * .38f, y, x + r * .85f, y - r * .4f, x + r * .75f, y + r * .5f); for (i in -1..1) dot(fill(CREAM), x + i * r * .4f, y + r * .25f, r * .1f) }
            Emblem.SNAIL -> { path.rewind(); for (i in 0..40) { val a = i * .32; val rr = r * (.08 + i * .0195); val px = x + (cos(a) * rr).toFloat(); val py = y + (sin(a) * rr).toFloat(); if (i == 0) path.moveTo(px, py) else path.lineTo(px, py) }; c.drawPath(path, line(col, r * .23f)) }
            Emblem.MUSHROOM -> { rect(fill(mix(col, CREAM, .55f)), x - r * .24f, y, x + r * .24f, y + r * .85f, r * .2f); path.rewind(); path.moveTo(x - r * .92f, y + r * .15f); path.cubicTo(x - r * .9f, y - r * 1.05f, x + r * .9f, y - r * 1.05f, x + r * .92f, y + r * .15f); path.close(); c.drawPath(path, fill(col)); for (i in -1..1) dot(fill(CREAM), x + i * r * .45f, y - r * (.3f - abs(i) * .15f), r * .13f) }
            Emblem.OWN -> { val d = 2 * r * .96f / (2 * HALF); for (l in 0 until LINES) for (k in 0 until 2 * HALF) if (drawing.painted(k, l)) { val l0 = x + (k - HALF) * d; val t0 = y + (l - LINES / 2) * d; rect(fill(col), l0 - d * .04f, t0 - d * .04f, l0 + d * 1.04f, t0 + d * 1.04f, d * .22f) } }
        }
    }

    /** Ein Zeichen für sich, etwa auf einer Kachel. */
    fun badge(e: Emblem, drawing: Long, r: Float, col: Int) = sprite(r * 2.2f, r * 2.2f, r * 1.1f, r * 1.1f) { dot(fill(CREAM), 0f, 0f, r); dot(line(AMBER, r * .12f), 0f, 0f, r * .94f); emblem(e, drawing, 0f, 0f, r * .7f, col) }

    private companion object { const val MW = 4; const val MH = 5 }
}
