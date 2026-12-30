package app.meinplayer.heldenkino

import android.graphics.Canvas
import android.graphics.CornerPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import androidx.core.graphics.withRotation
import app.meinplayer.spiel.AMBER
import app.meinplayer.spiel.CREAM
import app.meinplayer.spiel.PALETTE
import app.meinplayer.spiel.Sprite
import app.meinplayer.spiel.WHITE
import app.meinplayer.spiel.alpha
import app.meinplayer.spiel.light
import app.meinplayer.spiel.shade
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

private const val PI2 = (2 * PI).toFloat()
val BOW = intArrayOf(0xFFE8604C.toInt(), 0xFFF5A04B.toInt(), 0xFFF7D35A.toInt(), 0xFF6FBF62.toInt(), 0xFF4C9BE0.toInt(), 0xFF9474D4.toInt())
private fun wave(t: Float) = sin(t * PI2)
private fun grow(k: Float): Float { val q = k.coerceIn(0f, 1f); return if (q <= 0f) 0f else 1 + 1.7f * (q - 1) * (q - 1) * (q - 1) + .7f * (q - 1) * (q - 1) }

/** Alles, was schwebt, funkelt und wächst. Nichts davon blitzt: Es kommt weich, bleibt eine Weile und geht weich. */
class FxArt(private val u: Float) : FaceBrush() {
    private val pic = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
    private val ink = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
    private val way = Path(); private val box = RectF()
    private fun unit(w: Float, h: Float, ox: Float, oy: Float, draw: () -> Unit) = lazy(LazyThreadSafetyMode.NONE) { sprite(w * u, h * u, ox * u, oy * u) { c.scale(u, u); draw() } }

    // --- Kleine Teile ---
    private val glow by lazy(LazyThreadSafetyMode.NONE) { glow(.9f * u, 0xFFFFE7A0.toInt(), .85f) }
    private val spark by unit(.5f, .5f, .25f, .25f) { path.rewind(); for (i in 0..7) { val a = i * PI2 / 8; val r = if (i % 2 == 0) .23f else .07f; if (i == 0) path.moveTo(r, 0f) else path.lineTo(cos(a) * r, sin(a) * r) }; path.close(); c.drawPath(path, fill(0xFFFFF3C0.toInt()).apply { pathEffect = CornerPathEffect(.03f) }) }
    private val star by unit(.9f, .9f, .45f, .45f) { path.rewind(); for (i in 0..9) { val a = i * PI2 / 10 - PI2 / 4; val r = if (i % 2 == 0) .4f else .22f; if (i == 0) path.moveTo(cos(a) * r, sin(a) * r) else path.lineTo(cos(a) * r, sin(a) * r) }; path.close(); c.drawPath(path, fade(-.4f, .4f, 0xFFFFE27A.toInt(), 0xFFF7B63F.toInt()).apply { pathEffect = CornerPathEffect(.08f) }) }
    private val leaves by lazy(LazyThreadSafetyMode.NONE) { intArrayOf(0xFF7CC36A.toInt(), 0xFFF2A65A.toInt(), 0xFFE0785E.toInt()).map { col -> sprite(.6f * u, .4f * u, .3f * u, .2f * u) { c.scale(u, u); shape(fill(col), -.26f, 0f, -.12f, -.2f, .14f, -.18f, .27f, 0f, .14f, .16f, -.12f, .18f, -.26f, 0f); c.drawLine(-.26f, 0f, .14f, 0f, line(light(col, .4f), .025f)) } } }
    private val drop by unit(.4f, .5f, .2f, .25f) { shape(fade(-.2f, .2f, 0xFFBFE6FA.toInt(), 0xFF5BB2EA.toInt()), 0f, -.22f, .1f, -.06f, .15f, .02f, .15f, .08f, .15f, .2f, -.15f, .2f, -.15f, .08f, -.15f, .02f, -.1f, -.06f, 0f, -.22f); dot(fill(alpha(WHITE, .8f)), -.05f, .07f, .035f) }
    private val bubble by unit(.7f, .7f, .35f, .35f) { dot(fill(alpha(0xFFD9F4FF.toInt(), .35f)), 0f, 0f, .31f); dot(line(alpha(WHITE, .85f), .03f), 0f, 0f, .30f); c.drawArc(-.21f, -.21f, .21f, .21f, 195f, 65f, false, line(WHITE, .05f)) }
    private val notes by lazy(LazyThreadSafetyMode.NONE) { intArrayOf(0, 3, 5).map { i -> sprite(.7f * u, .8f * u, .35f * u, .45f * u) { c.scale(u, u); val q = fill(BOW[i]); oval(q, -.1f, .2f, .14f, .1f); c.drawLine(.02f, .18f, .02f, -.28f, line(BOW[i], .055f)); path.rewind(); path.moveTo(.02f, -.28f); path.quadTo(.1f, -.14f, .24f, -.1f); c.drawPath(path, line(BOW[i], .07f)) } } }
    private val heart by lazy(LazyThreadSafetyMode.NONE) { heart(.26f * u) }
    private val steam by lazy(LazyThreadSafetyMode.NONE) { puff(.24f * u) }
    private val flake by unit(.3f, .3f, .15f, .15f) { dot(fill(alpha(WHITE, .5f)), 0f, 0f, .12f); dot(fill(WHITE), 0f, 0f, .075f) }
    private val petals by lazy(LazyThreadSafetyMode.NONE) { (0..4).map { i -> bloomSprite(PALETTE[intArrayOf(0, 1, 5, 6, 7)[i]]) } }
    private val shadow by unit(2.4f, .7f, 1.2f, .35f) { oval(fill(alpha(0xFF1F1840.toInt(), .13f)), 0f, 0f, 1.1f, .24f); oval(fill(alpha(0xFF1F1840.toInt(), .13f)), 0f, 0f, .8f, .16f) }
    private val cushion by unit(3f, 1.5f, 1.5f, .75f) { for ((x, r) in listOf(-.85f to .36f, -.35f to .48f, .3f to .5f, .85f to .36f)) dot(ball(x, 0f, r, 0xFFE6F4FC.toInt()), x, 0f, r); rect(fill(0xFFF3FAFE.toInt()), -1.15f, .02f, 1.15f, .42f, .2f) }
    private val spill by unit(3f, 1.3f, 1.5f, .65f) { oval(fade(-.4f, .5f, alpha(0xFFBFE6FA.toInt(), .95f), alpha(0xFF4FA6E2.toInt(), .95f)), 0f, .05f, 1.2f, .42f); c.drawArc(-1.0f, -.3f, .7f, .3f, 195f, 80f, false, line(alpha(WHITE, .8f), .06f)) }
    private val blanket by unit(3.6f, 1.9f, 1.8f, 1.5f) {
        path.rewind(); path.moveTo(-1.6f, .06f); path.cubicTo(-1.75f, -.9f, -1.1f, -1.2f, 0f, -1.2f); path.cubicTo(1.1f, -1.2f, 1.75f, -.9f, 1.6f, .06f); for (i in 0..6) path.quadTo(1.6f - (i + .5f) * .457f, .24f, 1.6f - (i + 1) * .457f, .06f); path.close(); val q = Path(path); c.drawPath(q, fill(0xFF6B79C9.toInt())); c.save(); c.clipPath(q)
        for (i in 0..7) for (j in 0..3) if ((i + j) % 2 == 0) rect(fill(BOW[(i * 2 + j) % 6].let { light(it, .25f) }), -1.7f + i * .44f, -1.25f + j * .40f, -1.26f + i * .44f, -.85f + j * .40f, .07f); c.restore(); path.rewind(); path.moveTo(-1.52f, -.62f); path.cubicTo(-1.3f, -1.16f, 1.3f, -1.16f, 1.52f, -.62f); c.drawPath(path, line(CREAM, .17f)) }
    private val letters by unit(.8f, .8f, .4f, .4f) { val q = line(WHITE, .1f); path.rewind(); path.moveTo(-.2f, -.22f); path.lineTo(.2f, -.22f); path.lineTo(-.2f, .22f); path.lineTo(.2f, .22f); c.drawPath(path, q) }
    private val bubbleOf by unit(3f, 2.6f, 1.5f, 1.3f) { val q = fill(alpha(WHITE, .95f)); for ((x, y, r) in listOf(Triple(-.6f, -.1f, .5f), Triple(0f, -.4f, .6f), Triple(.62f, -.1f, .5f), Triple(-.3f, .3f, .46f), Triple(.35f, .3f, .46f))) dot(q, x, y, r); dot(q, .95f, .75f, .15f); dot(q, 1.18f, 1.0f, .09f) }
    private val wheels by lazy(LazyThreadSafetyMode.NONE) { (0..2).map { n -> sprite(2f * u, 2f * u, u, u) { c.scale(u, u); for (i in 0..5) c.withRotation(i * 60f) { shape(fill(BOW[(i + n) % 6]), 0f, 0f, -.12f, -.5f, .1f, -.95f, .5f, -.78f, .42f, -.5f, .2f, -.3f, 0f, 0f) }; dot(fill(CREAM), 0f, 0f, .12f) } } }
    private val snowman by unit(2.6f, 3.4f, 1.3f, 3.2f) { val s = 0xFFF7FBFF.toInt(); dot(ball(0f, -.75f, .85f, s), 0f, -.72f, .8f); dot(ball(0f, -1.75f, .6f, s), 0f, -1.75f, .58f); for (kk in intArrayOf(-1, 1)) { c.drawLine(kk * .65f, -1.1f, kk * 1.15f, -1.6f, line(0xFF7A5232.toInt(), .07f)); dot(fill(0xFF2F2440.toInt()), kk * .18f, -1.88f, .06f) }; poly(fill(0xFFF2A03D.toInt()), CornerPathEffect(.03f), -.03f, -1.76f, .42f, -1.64f, -.03f, -1.62f); c.drawArc(-.2f, -1.7f, .2f, -1.44f, 30f, 120f, false, line(0xFF2F2440.toInt(), .045f)); rect(fill(PALETTE[0]), -.5f, -1.36f, .5f, -1.18f, .09f); rect(fill(PALETTE[0]), .18f, -1.3f, .38f, -.8f, .06f); rect(fill(0xFF5B6FC4.toInt()), -.55f, -2.34f, .55f, -2.2f, .06f); rect(fill(0xFF5B6FC4.toInt()), -.36f, -2.85f, .36f, -2.25f, .08f); rect(fill(AMBER), -.36f, -2.45f, .36f, -2.33f, 0f); for (i in 0..1) dot(fill(0xFF2F2440.toInt()), 0f, -.95f + i * .32f, .06f) }
    private val basin by unit(4.4f, 2.4f, 2.2f, 2.1f) { rect(fade(-1.4f, -.4f, 0xFFF1E8F4.toInt(), 0xFFC5B8D2.toInt()), -.2f, -1.4f, .2f, -.3f, .08f); oval(fill(0xFFDCD0E4.toInt()), 0f, -1.4f, .9f, .2f); oval(fill(0xFF8CD0F0.toInt()), 0f, -1.44f, .74f, .12f); rect(fade(-.62f, .1f, 0xFFF1E8F4.toInt(), 0xFFB9ABC8.toInt()), -1.9f, -.55f, 1.9f, .12f, .2f); oval(fill(0xFFE9DFF0.toInt()), 0f, -.55f, 1.9f, .3f); oval(fill(0xFF6FC0EA.toInt()), 0f, -.55f, 1.68f, .21f); c.drawArc(-1.3f, -.68f, .2f, -.44f, 190f, 120f, false, line(alpha(WHITE, .7f), .04f)) }
    private val pond by unit(6f, 1.3f, 3f, .6f) { oval(fill(alpha(WHITE, .55f)), 0f, 0f, 2.85f, .5f); oval(fade(-.45f, .45f, 0xFF9ADCF6.toInt(), 0xFF4FA6E2.toInt()), 0f, 0f, 2.7f, .42f); for ((x, y) in listOf(-1.4f to -.1f, .6f to .12f, 1.5f to -.12f)) c.drawLine(x - .3f, y, x + .3f, y, line(alpha(WHITE, .7f), .045f)) }
    private val boat by unit(2f, 2f, 1f, 1.7f) { poly(fade(-1.5f, -.3f, WHITE, 0xFFDDE7F2.toInt()), CornerPathEffect(.05f), 0f, -1.5f, .62f, -.42f, -.62f, -.42f); poly(fill(0xFFC7D5E6.toInt()), CornerPathEffect(.04f), 0f, -1.5f, .62f, -.42f, 0f, -.42f); poly(fade(-.5f, .1f, 0xFFFDFEFF.toInt(), 0xFFD3DFEC.toInt()), CornerPathEffect(.05f), -.9f, -.52f, .9f, -.52f, .52f, .08f, -.52f, .08f); poly(fill(PALETTE[0]), null, 0f, -1.62f, .34f, -1.5f, 0f, -1.38f) }
    private val tree by unit(5f, 5.4f, 2.5f, 5.1f) { shape(fade(-3f, 0f, 0xFF9A6A45.toInt(), 0xFF7A5232.toInt()), -.45f, .05f, -.2f, -.5f, -.25f, -1.5f, -.3f, -2.6f, 0f, -2.7f, 0f, -2.7f, .3f, -2.6f, .25f, -1.5f, .2f, -.5f, .45f, .05f, .2f, .1f, -.2f, .1f, -.45f, .05f); for ((x, y, r) in listOf(Triple(-1.15f, -2.8f, .95f), Triple(1.15f, -2.8f, .95f), Triple(-.6f, -3.7f, 1.05f), Triple(.65f, -3.7f, 1.05f), Triple(0f, -2.9f, 1.15f))) dot(ball(x, y, r, 0xFF6FBF62.toInt()), x, y, r); for ((x, y) in listOf(-1.4f to -2.5f, -.5f to -3.0f, .5f to -2.4f, 1.3f to -3.0f, -.8f to -3.9f, .5f to -4.0f, 0f to -3.4f)) { dot(ball(x, y, .2f, PALETTE[0]), x, y, .19f); c.drawLine(x, y - .17f, x + .05f, y - .28f, line(0xFF7A5232.toInt(), .04f)) } }
    private val lantern by lazy(LazyThreadSafetyMode.NONE) { (0..2).map { n -> sprite(.9f * u, 1.1f * u, .45f * u, .1f * u) { c.scale(u, u); val col = BOW[n * 2]; oval(ball(-.02f, .45f, .4f, light(col, .25f)), 0f, .45f, .34f, .36f); for (i in -1..1) c.drawArc(-.34f * abs(i) * .55f - .001f, .1f, .34f * abs(i) * .55f + .001f, .8f, if (i < 0) 90f else 270f, 180f, false, line(alpha(shade(col, .2f), .5f), .02f)); rect(fill(0xFF6B4A6E.toInt()), -.14f, .03f, .14f, .13f, .03f); rect(fill(0xFF6B4A6E.toInt()), -.14f, .78f, .14f, .86f, .03f) } } }
    private val pennants by lazy(LazyThreadSafetyMode.NONE) { BOW.map { col -> sprite(.8f * u, .9f * u, .4f * u, .06f * u) { c.scale(u, u); poly(fade(0f, .75f, light(col, .12f), col), CornerPathEffect(.06f), -.33f, 0f, .33f, 0f, 0f, .75f) } } }
    private val shrooms by lazy(LazyThreadSafetyMode.NONE) { val a = PlaceArt(u, Light.DAY); listOf(a.mushroom(1.3f, 1.4f, PALETTE[3]), a.mushroom(1f, 1f, PALETTE[5]), a.mushroom(1.1f, 1.7f, PALETTE[6])) }
    private val gems by lazy(LazyThreadSafetyMode.NONE) { val a = PlaceArt(u, Light.DAY); (0..4).map { a.gem(1.5f + (it % 3) * .5f, BOW[(it * 2 + 4) % 6]) } }
    private fun bloomSprite(col: Int) = sprite(1.2f * u, 1.9f * u, .6f * u, 1.7f * u) { c.scale(u, u); path.rewind(); path.moveTo(0f, .1f); path.quadTo(.1f, -.6f, 0f, -1.1f); c.drawPath(path, line(0xFF4E9A4E.toInt(), .09f)); for (kk in intArrayOf(-1, 1)) c.withRotation(kk * 32f, 0f, -.3f) { oval(fill(0xFF6FBF62.toInt()), kk * .24f, -.36f, .24f, .1f) }; for (i in 0..5) dot(fill(if (i % 2 == 0) col else light(col, .22f)), cos(i * PI2 / 6) * .27f, -1.15f + sin(i * PI2 / 6) * .27f, .22f); dot(ball(0f, -1.15f, .18f, AMBER), 0f, -1.15f, .18f) }

    // --- Hinstellen ---
    private lateinit var to: Canvas
    fun on(canvas: Canvas) = apply { to = canvas }
    private fun px(x: Float) = x * u
    private fun py(y: Float) = (HIGH - GROUND - y) * u
    fun put(q: Sprite, x: Float, y: Float, size: Float = 1f, turn: Float = 0f, a: Float = 1f, wide: Float = 1f) {
        if (a <= .01f || size <= .01f) return
        pic.alpha = (a.coerceAtMost(1f) * 255).toInt(); to.save(); to.translate(px(x), py(y)); if (turn != 0f) to.rotate(turn); if (size != 1f || wide != 1f) to.scale(size * wide, size); to.drawBitmap(q.bitmap, -q.x, -q.y, pic); to.restore()
    }
    private fun stroke(col: Int, w: Float, a: Float = 1f): Paint { ink.style = Paint.Style.STROKE; ink.color = col; ink.alpha = (a * 255).toInt().coerceIn(0, 255); ink.strokeWidth = w * u; return ink }

    fun ground(x: Float, y: Float, wide: Float) = put(shadow, x, -.02f, wide * (1 - y * .09f).coerceAtLeast(.4f), a = (1 - y * .16f).coerceIn(.25f, 1f))

    /** Die Heldenkraft, wie sie von der Hand zu ihrem Ziel fliesst. */
    fun flow(power: Power, f: Frame, t: Float) {
        val k = f.flow; if (k <= .01f) return
        val mx = (f.fromX + f.toX) / 2; val my = maxOf(f.fromY, f.toY) + 1.15f
        fun x(q: Float) = (1 - q) * (1 - q) * f.fromX + 2 * q * (1 - q) * mx + q * q * f.toX
        fun y(q: Float) = (1 - q) * (1 - q) * f.fromY + 2 * q * (1 - q) * my + q * q * f.toY
        put(glow, f.fromX, f.fromY, .7f + .06f * sin(t * .1f), a = .8f * k)
        when (power) {
            Power.WIND -> { for (j in 0..2) { way.rewind(); for (i in 0..18) { val q = i / 18f * k; val yy = y(q) + (j - 1) * .34f + .16f * sin(q * 9 - t * .10f + j); if (i == 0) way.moveTo(px(x(q)), py(yy)) else way.lineTo(px(x(q)), py(yy)) }; to.drawPath(way, stroke(WHITE, .1f - j * .015f, .75f * k)) }; for (i in 0..6) { val q = (i / 7f + t * .006f) % 1f; put(leaves[i % 3], x(q), y(q) + .35f * sin(i * 2f + t * .05f), .85f, t * 2.4f + i * 70, sin(q * PI.toFloat()) * k) } }
            Power.LIGHT -> for (i in 0..15) { val q = (i / 16f + t * .005f) % 1f; val a = sin(q * PI.toFloat()) * k; val yy = y(q) + .18f * sin(i * 2.4f + t * .05f); put(glow, x(q), yy, .62f, a = a * .9f); put(spark, x(q), yy, .8f + .3f * (i % 3), t * .8f + i * 20, a) }
            Power.WATER -> { way.rewind(); for (i in 0..18) { val q = i / 18f * k; if (i == 0) way.moveTo(px(x(q)), py(y(q))) else way.lineTo(px(x(q)), py(y(q))) }; to.drawPath(way, stroke(0xFF9ADCF6.toInt(), .34f, .55f * k)); to.drawPath(way, stroke(WHITE, .09f, .6f * k)); for (i in 0..13) { val q = (i / 14f + t * .007f) % 1f; put(if (i % 3 == 0) bubble else drop, x(q), y(q) + .3f * sin(i * 1.9f), .75f + .2f * (i % 2), -40 + 80 * q, sin(q * PI.toFloat()) * k) } }
            Power.PLANTS -> { way.rewind(); for (i in 0..20) { val q = i / 20f * k; val yy = y(q) + .14f * sin(q * 14); if (i == 0) way.moveTo(px(x(q)), py(yy)) else way.lineTo(px(x(q)), py(yy)) }; to.drawPath(way, stroke(0xFF3F8A45.toInt(), .2f)); to.drawPath(way, stroke(0xFF7CC36A.toInt(), .11f)); for (i in 1..9) { val q = i / 9.5f; val g = grow((k - q) * 5); val yy = y(q) + .14f * sin(q * 14); if (i % 3 == 0) put(petals[i / 3 % 5], x(q), yy - .1f, .55f * g, 20f * sin(i + t * .03f)) else put(leaves[0], x(q), yy + if (i % 2 == 0) .16f else -.16f, .95f * g, if (i % 2 == 0) -50f else 45f) } }
            Power.MUSIC -> for (i in 0..10) { val q = (i / 11f + t * .0045f) % 1f; put(notes[i % 3], x(q), y(q) + .32f * sin(i * 2f + t * .06f), 1.15f, 12 * sin(t * .06f + i), sin(q * PI.toFloat()) * k) }
            Power.RAINBOW -> { for (j in 0..5) { way.rewind(); for (i in 0..18) { val q = i / 18f * k; val yy = y(q) + (2.5f - j) * .13f; if (i == 0) way.moveTo(px(x(q)), py(yy)) else way.lineTo(px(x(q)), py(yy)) }; to.drawPath(way, stroke(BOW[j], .15f, .95f * k)) }; for (i in 0..5) { val q = (i / 6f + t * .005f) % 1f; put(spark, x(q), y(q) + .5f, 1f, t + i * 30, sin(q * PI.toFloat()) * k) } }
        }
    }

    /** Der Weg vom hohen Platz hinunter: eine Ranke, ein Regenbogen, oder eine Treppe aus Licht oder Tönen. */
    fun slide(power: Power, k: Float, t: Float) {
        if (k <= .01f) return; val x0 = 10.9f; val x1 = 8.1f; val y0 = PERCH_Y - .08f
        fun x(q: Float) = x0 + (x1 - x0) * q
        fun y(q: Float) = y0 * (1 - q) - .05f + .14f * sin(q * PI.toFloat())
        when (power) {
            Power.LIGHT, Power.MUSIC -> for (i in 0..5) { val q = (i + .5f) / 6; val g = grow(k * 2.2f - q * 1.2f); if (g <= 0) continue; val cx = px(x(q)); val cy = py(y(q)); box.set(cx - .62f * u * g, cy - .02f * u, cx + .62f * u * g, cy + .28f * u); ink.style = Paint.Style.FILL; ink.color = if (power == Power.LIGHT) 0xFFFFE28A.toInt() else BOW[i]; ink.alpha = 240; if (power == Power.LIGHT) put(glow, x(q), y(q), 1.1f, a = .6f * g); to.drawRoundRect(box, .1f * u, .1f * u, ink); box.bottom = box.top + .08f * u; ink.color = alpha(WHITE, .7f); to.drawRoundRect(box, .04f * u, .04f * u, ink) }
            else -> { fun curve(lift: Float) { way.rewind(); for (i in 0..16) { val q = i / 16f * k; if (i == 0) way.moveTo(px(x(q)), py(y(q) + lift)) else way.lineTo(px(x(q)), py(y(q) + lift)) } }
                if (power == Power.RAINBOW) for (j in 0..5) { curve(-j * .13f); to.drawPath(way, stroke(BOW[j], .16f)) } else { curve(-.1f); to.drawPath(way, stroke(0xFF3F8A45.toInt(), .42f)); to.drawPath(way, stroke(0xFF7CC36A.toInt(), .27f)); for (i in 1..7) { val q = i / 7.5f; val g = grow((k - q) * 5); if (i % 3 == 0) put(petals[i / 3], x(q), y(q) - .75f, .6f * g) else put(leaves[0], x(q), y(q) - .42f, 1.15f * g, 60f + i * 12) } } }
        }
    }
    fun pillow(power: Power, x: Float, y: Float, k: Float) = put(if (power == Power.WATER) spill else cushion, x, y, k, a = k)

    /** Was an diesem Ort aus der Kraft entsteht. [k] wächst von 0 bis 1. */
    fun wonder(w: Wonder, power: Power, k: Float, t: Float) {
        if (k <= .01f) return; val mid = 11.8f
        fun late(i: Int, n: Int) = grow(k * 1.9f - .9f * i / n)
        when (w) {
            Wonder.PINWHEELS -> for (i in 0..2) { val g = late(i, 3); val x = mid - 2f + i * 1.95f; val h = floatArrayOf(1.7f, 2.7f, 1.4f)[i]; to.drawLine(px(x), py(-.1f), px(x), py(h * g), stroke(CREAM, .12f)); put(wheels[i], x, h * g, g * floatArrayOf(.8f, 1.05f, .75f)[i], t * (1.1f + i * .2f)) }
            Wonder.LEAVES -> for (i in 0..17) { val a = i * .7f + t * .025f; val r = 1.0f + (i % 5) * .35f; put(leaves[i % 3], mid + cos(a) * r * 1.2f, 1.9f + sin(a) * r * .75f, 1.15f, t * 1.5f + i * 40, k) }
            Wonder.SNOWMAN -> { put(shadow, mid, 0f, 1.1f); put(snowman, mid, 0f, late(0, 1), 3.5f * sin(t * .06f)) ; for (i in 0..5) put(flake, mid - 1.8f + i * .75f, 1f + ((i * .47f + t * .004f) % 1f) * 2.2f, 1.1f, a = k * .9f) }
            Wonder.BUBBLES -> for (i in 0..13) { val q = (i / 14f + t * .0028f) % 1f; put(bubble, mid - 2.2f + (i * 1.7f % 4.4f) + .22f * sin(t * .03f + i), .2f + q * 5f, .6f + (i % 4) * .28f, a = k * (1 - q * q)) }
            Wonder.STARS -> for (i in 0..11) { val g = late(i, 12); val x = mid - 2.3f + (i * 1.37f % 4.7f); val y = .7f + (i * .83f % 3.4f) + .12f * sin(t * .04f + i); put(glow, x, y, .55f * g, a = .55f); put(star, x, y, (.55f + (i % 3) * .2f) * g, 8 * sin(t * .03f + i)) }
            Wonder.FLAGS, Wonder.LANTERNS -> { to.drawLine(px(9.2f), py(0f), px(9.2f), py(3.4f * k), stroke(0xFF8A5E44.toInt(), .13f)); to.drawLine(px(14.6f), py(0f), px(14.6f), py(3.6f * k), stroke(0xFF8A5E44.toInt(), .13f)); fun yy(q: Float) = (3.35f + .2f * q) * k - .75f * sin(q * PI.toFloat())
                way.rewind(); for (i in 0..14) { val q = i / 14f; if (i == 0) way.moveTo(px(9.2f), py(yy(0f))) else way.lineTo(px(9.2f + 5.4f * q), py(yy(q))) }; to.drawPath(way, stroke(CREAM, .05f))
                val n = if (w == Wonder.FLAGS) 8 else 6; for (i in 0 until n) { val q = (i + .5f) / n; val g = late(i, n); val turn = 7 * sin(t * .06f + i * .8f); val x = 9.2f + 5.4f * q; if (w == Wonder.FLAGS) put(pennants[if (power == Power.RAINBOW) i % 6 else i * 2 % 6], x, yy(q), g, turn) else { put(glow, x, yy(q) - .45f, 1.15f * g, a = .8f); put(lantern[i % 3], x, yy(q), g, turn) } } }
            Wonder.CRYSTALS -> for (i in 0..4) { val x = mid - 2.1f + i * 1.05f; val g = late(i, 5); put(glow, x, .8f, 1.3f * g, a = .45f + .15f * sin(t * .05f + i)); put(gems[i], x, 0f, g, (i - 2) * 8f + 1.5f * sin(t * .05f + i)); put(spark, x + .1f, 1.5f + (i % 3) * .4f, (.6f + .4f * sin(t * .06f + i * 2)).coerceAtLeast(0f) * g) }
            Wonder.MUSHROOMS -> for (i in 0..5) { val g = late(i, 6); val x = mid - 2.3f + i * .92f; put(glow, x, .9f, 1.2f * g, a = .7f); put(shrooms[i % 3], x, 0f, g * (.75f + (i * 2 % 3) * .16f), 4 * sin(t * .06f + i), wide = 1 + .04f * sin(t * .12f + i)) }
            Wonder.RAINBOW -> { box.set(px(8.6f), py(4.6f), px(15.4f), py(-4.6f)); for (j in 0..5) { to.drawArc(box, 180f, 180f * k, false, stroke(BOW[j], .24f, .92f)); box.inset(.22f * u, .22f * u) }; for (i in 0..5) put(spark, 9.2f + i * 1.12f, 3.2f + 1.4f * sin((i + .5f) / 6 * PI.toFloat()) + .1f * sin(t * .05f + i), .9f, t * .5f, a = k * (.6f + .4f * sin(t * .05f + i * 2))) }
            Wonder.FLOWERS -> for (i in 0..10) { val g = late(i, 11); val back = i < 5; put(petals[i % 5], if (back) mid - 1.9f + i * .95f else mid - 2.4f + (i - 5) * .96f, if (back) .1f else -.35f, g * (.8f + (i * 3 % 4) * .12f), 5 * sin(t * .045f + i)) }
            Wonder.FOUNTAIN -> { put(basin, mid, 0f, grow(k * 1.5f)); if (k > .4f) for (i in 0..15) { val q = (i / 16f + t * .009f) % 1f; val side = if (i % 2 == 0) 1 else -1; val wide = .35f + (i % 4) * .22f; put(drop, mid + side * wide * q * 1.5f, 1.55f + 1.5f * (4 * q * (1 - q)) - q * .9f, .6f + .1f * (i % 3), side * (180 * q), (k - .4f) / .6f * (1 - q * .4f)) } }
            Wonder.BOAT -> { put(pond, mid, -.05f, grow(k * 1.5f)); put(boat, mid + 1.3f * sin(t * .012f), .02f + .05f * sin(t * .07f), late(1, 2), 3 * sin(t * .05f)) }
            Wonder.SLIDE -> { val g = k; to.drawLine(px(14.3f), py(0f), px(14.3f), py(3.3f * g), stroke(0xFF8A5E44.toInt(), .14f)); to.drawLine(px(13.7f), py(0f), px(13.7f), py(3.3f * g), stroke(0xFF8A5E44.toInt(), .14f)); for (i in 1..5) if (i * .55f < 3.1f * g) to.drawLine(px(13.7f), py(i * .55f), px(14.3f), py(i * .55f), stroke(0xFFC08A54.toInt(), .1f))
                for (j in 0..5) { way.rewind(); val yy = -j * .11f; way.moveTo(px(13.9f), py(3.35f * g + yy)); way.cubicTo(px(12.6f), py(3.1f * g + yy), px(12.1f), py(.55f + yy), px(9.4f), py(.35f + yy)); to.drawPath(way, stroke(if (power == Power.RAINBOW) BOW[j] else light(0xFF8CCBF0.toInt(), .15f * (j % 3)), .15f)) }
                val q = (t * .006f) % 1f; val z = 1 - q; put(star, z * z * z * 13.9f + 3 * z * z * q * 12.6f + 3 * z * q * q * 12.1f + q * q * q * 9.4f, z * z * z * 3.35f + 3 * z * z * q * 3.1f + 3 * z * q * q * .55f + q * q * q * .35f + .3f, .85f, -t * 3, k * sin(q * PI.toFloat())) }
            Wonder.TREE -> put(tree, mid, 0f, .15f + .85f * grow(k * 1.2f).coerceAtLeast(0f), 1.2f * sin(t * .03f), k * 4)
        }
    }

    fun hearts(x: Float, y: Float, k: Float) { if (k <= 0f || k >= 1f) return; for (i in 0..4) { val q = (k * 1.5f - i * .12f).coerceIn(0f, 1f); put(heart, x - .7f + i * .35f + .16f * sin(q * 6 + i), y + q * 1.5f, .75f + (i % 2) * .35f, 10f * sin(q * 5 + i), sin(q * PI.toFloat())) } }
    fun glitter(x: Float, y: Float, k: Float, t: Float) { if (k <= .01f) return; for (i in 0..7) { val a = i * PI2 / 8 + t * .02f; val r = .7f + .3f * sin(t * .05f + i * 2); put(spark, x + cos(a) * r, y + sin(a) * r * .9f, .5f + .3f * sin(t * .08f + i * 1.7f).coerceAtLeast(0f), t + i * 20, k * .9f) } }
    /** Wut raucht wie ein Teekessel, sie blitzt nicht. */
    fun steam(x: Float, y: Float, k: Float, t: Float) { if (k <= .01f) return; for (i in 0..5) { val q = (i / 6f + t * .012f) % 1f; val s = if (i % 2 == 0) -1 else 1; put(steam, x + s * (.4f + q * .7f), y + q * .7f, .5f + q * .6f, a = k * (1 - q) * .9f) } }
    fun wish(q: Sprite, x: Float, y: Float, k: Float) { put(bubbleOf, x, y, k, a = k); put(q, x, y - .42f, .78f * k, a = k) }
    fun blanket(x: Float, k: Float, size: Float) = put(blanket, x, -.12f, size * (.6f + .4f * k), a = k)
    fun dreams(x: Float, y: Float, k: Float, t: Float) { if (k <= .01f) return; for (i in 0..2) { val q = (i / 3f + t * .0035f) % 1f; put(letters, x + q * .9f, y + q * 1.5f, .45f + q * .55f, -10 + 14 * sin(q * 5), k * sin(q * PI.toFloat())) } }
    fun night(k: Float, t: Float) { if (k <= .01f) return; for (i in 0..12) { val x = .8f + i * 1.2f; val y = 4.6f + (i * 1.31f % 2.6f); val g = grow(k * 1.8f - .8f * i / 13); put(glow, x, y, .5f * g, a = .5f); put(star, x, y, (.5f + (i % 3) * .2f) * g, 8 * sin(t * .02f + i), .75f + .25f * sin(t * .035f + i)) } }
    fun garland(k: Float, t: Float) { if (k <= .01f) return; for (row in 0..1) { fun yy(q: Float) = 7.2f - row * .25f + (1 - k) * 2 - .9f * abs(sin((q * 2 + row * .5f) * PI.toFloat()))
        way.rewind(); for (i in 0..40) { val q = i / 40f; if (i == 0) way.moveTo(px(0f), py(yy(0f))) else way.lineTo(px(q * WIDE), py(yy(q))) }; to.drawPath(way, stroke(CREAM, .05f)); for (i in 0..13) { val q = (i + .5f) / 14; put(pennants[(i + row * 3) % 6], q * WIDE, yy(q), .85f, 5 * sin(t * .05f + i)) } } }
    fun confetti(k: Float, t: Float) { if (k <= .01f) return; ink.style = Paint.Style.FILL; for (i in 0..31) { val q = (i / 32f + t * .0022f) % 1f; val x = (i * 2.71f % WIDE) + .3f * sin(t * .03f + i); val y = 7.6f - q * 7.8f; ink.color = BOW[i % 6]; ink.alpha = (k * 235 * (1 - q * q * q)).toInt(); to.save(); to.translate(px(x), py(y)); to.rotate(t * 1.6f + i * 40); to.drawRect(-.09f * u, -.055f * u, .09f * u, .055f * u, ink); to.restore() } }
    /** Der Wirbel um den Kuddelmuddel. */
    fun spin(x: Float, y: Float, k: Float, t: Float) { if (k <= .01f) return; for (i in 0..3) { val w = (1.1f + i * .24f) * u; val cy = py(y + .4f + i * .55f); box.set(px(x) - w, cy - .26f * u, px(x) + w, cy + .26f * u); to.drawArc(box, t * 5 + i * 80, 210f, false, stroke(if (i % 2 == 0) 0xFFBDB6EE.toInt() else 0xFFFFD9A8.toInt(), .1f, .8f * k)) } }

    /** Das Wetter vor der Kulisse, an jedem Ort sein eigenes. */
    fun weather(place: Place, light: Light, t: Float) {
        val wet = light == Light.RAIN
        when (place) {
            Place.SEA -> for (i in 0 until if (wet) 16 else 5) { val q = (i / 16f * 3.1f + t * .0018f) % 1f; put(bubble, (i * 3.17f % WIDE) + .2f * sin(t * .03f + i), -1f + q * 9f, .35f + (i % 3) * .16f, a = .75f * (1 - q * .5f)) }
            Place.SNOW -> for (i in 0 until if (wet) 34 else 8) { val q = (i * .379f + t * .0016f) % 1f; put(flake, (i * 2.13f + .5f * sin(t * .015f + i)) % WIDE, 7.8f - q * 9f, .8f + (i % 3) * .3f, a = .95f) }
            Place.MOON -> if (wet) for (i in 0..3) { val q = (i * .27f + t * .0022f) % 1f; val x = 3f + i * 4.2f - q * 3f; val y = 7.4f - q * 3.4f; to.drawLine(px(x), py(y), px(x + .9f), py(y + 1f), stroke(0xFFFFE9A0.toInt(), .07f, .6f * sin(q * PI.toFloat()))); put(spark, x, y, 1.1f, t, sin(q * PI.toFloat())) }
            Place.CAVE -> if (wet) for (i in 0..7) { val q = (i * .39f + t * .004f) % 1f; put(drop, 2.4f + i * 1.6f, 6f - q * q * 7f, .7f, a = 1 - q * q * q) }
            else -> if (wet) for (i in 0..33) { val q = (i * .379f + t * .011f) % 1f; val x = (i * 2.37f % (WIDE + 1)) - q * .8f; val y = 7.7f - q * 9.2f; to.drawLine(px(x), py(y), px(x - .05f), py(y - .42f), stroke(0xFFD8EEFA.toInt(), .05f, .62f)) }
        }
    }
}
