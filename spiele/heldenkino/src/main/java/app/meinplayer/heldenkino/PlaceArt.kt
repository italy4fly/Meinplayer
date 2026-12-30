package app.meinplayer.heldenkino

import android.graphics.CornerPathEffect
import android.graphics.LinearGradient
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Shader
import androidx.core.graphics.withClip
import androidx.core.graphics.withRotation
import app.meinplayer.spiel.AMBER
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

private const val PI2 = (2 * PI).toFloat()

/** Die acht Orte in vier Stimmungen. Gemalt wird auf der Bühne von 16 mal 9, y zeigt nach unten und der Boden liegt bei 0: Darum stimmt jede Kulisse mit der Schauspielkunst zusammen. */
class PlaceArt(private val u: Float, private val light: Light) : FaceBrush() {
    private val top = GROUND - HIGH
    private val night = light == Light.NIGHT; private val evening = light == Light.EVENING; private val rain = light == Light.RAIN

    /** Alles in der Kulisse bekommt dieselbe Stimmung. [far]: Weit Entferntes wird blasser. */
    private fun k(col: Int, far: Float = 0f): Int {
        val air = if (night) 0xFF2B3566.toInt() else if (evening) 0xFFF0A283.toInt() else if (rain) 0xFFA9BAC9.toInt() else 0xFFBFE3F5.toInt()
        val a = mix(col, air, far)
        return if (night) mix(a, 0xFF1F2A66.toInt(), .44f) else if (evening) mix(a, 0xFFB4527A.toInt(), .20f) else if (rain) mix(a, 0xFF6F86A0.toInt(), .24f) else a
    }
    /** Fenster und Lampen leuchten, sobald es dunkler wird. */
    private fun lamp(day: Int) = if (night || evening) 0xFFFFD98A.toInt() else if (rain) 0xFFFFE4A8.toInt() else k(day)
    private fun shine(x: Float, y: Float, r: Float, col: Int, a: Float) { fill(WHITE); p.shader = RadialGradient(x, y, r, intArrayOf(alpha(col, a), alpha(col, a * .3f), alpha(col, 0f)), floatArrayOf(0f, .45f, 1f), Shader.TileMode.CLAMP); c.drawCircle(x, y, r, p) }
    private fun back(vararg cols: Int) { fill(WHITE); p.shader = LinearGradient(0f, top, 0f, 0f, cols, null, Shader.TileMode.CLAMP); c.drawRect(0f, top, WIDE, GROUND, p) }
    /** Eine weiche Hügellinie von links nach rechts; die Punkte sind Höhen über dem Boden. */
    private fun hills(col0: Int, col1: Int, vararg h: Float) { path.rewind(); val d = WIDE / (h.size - 1); path.moveTo(0f, -h[0]); for (i in 1 until h.size) path.cubicTo((i - .5f) * d, -h[i - 1], (i - .5f) * d, -h[i], i * d, -h[i]); path.lineTo(WIDE, GROUND); path.lineTo(0f, GROUND); path.close(); c.drawPath(path, fade(-h.max(), GROUND * .4f, col0, col1)) }
    private fun rnd(i: Int) = ((i * 1103515245L + 12345 and 0x7fffffff) ushr 11) % 997 / 997f

    private fun stars(n: Int) { for (i in 0 until n) { val x = rnd(i * 3 + 1) * WIDE; val y = top + rnd(i * 5 + 2) * 5.6f; dot(fill(alpha(0xFFFFF4D0.toInt(), .45f + .5f * rnd(i + 9))), x, y, .025f + .035f * rnd(i * 7)) } }
    private fun sky() {
        when { night -> { back(0xFF1B2150.toInt(), 0xFF2E3A78.toInt(), 0xFF53599A.toInt()); stars(46); shine(12.9f, -6.1f, 2.6f, 0xFFFFF1C4.toInt(), .45f); dot(fill(0xFFFFF1C9.toInt()), 12.9f, -6.1f, .72f); dot(fill(alpha(0xFFE4CF98.toInt(), .6f)), 12.7f, -6.3f, .15f); dot(fill(alpha(0xFFE4CF98.toInt(), .5f)), 13.15f, -5.9f, .1f) }
            evening -> { back(0xFF7A6BB5.toInt(), 0xFFE58FA0.toInt(), 0xFFFFC98C.toInt()); shine(12.6f, -2.9f, 4.2f, 0xFFFFE0A0.toInt(), .8f); dot(fill(0xFFFFE3A6.toInt()), 12.6f, -2.9f, .85f); for (i in 0..3) cloud(1.5f + i * 4.1f, -5.4f - (i % 2) * .8f, 1.0f, 0xFFFFC2B0.toInt()) }
            rain -> { back(0xFF8FA5BC.toInt(), 0xFFB4C6D5.toInt(), 0xFFD3DEE4.toInt()); for (i in 0..5) cloud(.8f + i * 3f, -6.3f - (i % 2) * .45f, 1.6f, if (i % 2 == 0) 0xFFDCE4EA.toInt() else 0xFFC6D2DC.toInt()) }
            else -> { back(0xFF7CC8F2.toInt(), 0xFFB5E2F7.toInt(), 0xFFEAF7F6.toInt()); shine(13.2f, -6.1f, 2.4f, 0xFFFFF3B8.toInt(), .9f); dot(fill(0xFFFFE684.toInt()), 13.2f, -6.1f, .62f); cloud(2.6f, -5.7f, 1.2f, WHITE); cloud(8.6f, -6.3f, .85f, WHITE) } }
    }
    private fun cloud(x: Float, y: Float, s: Float, col: Int) { for (pass in 0..1) { val q = fill(if (pass == 0) shade(col, .10f) else col); val o = if (pass == 0) s * .10f else 0f; dot(q, x - s * .75f, y + o, s * .36f); dot(q, x - s * .2f, y - s * .28f + o, s * .5f); dot(q, x + s * .45f, y - s * .12f + o, s * .42f); dot(q, x + s * .95f, y + s * .06f + o, s * .28f); c.drawRoundRect(x - s * 1.1f, y - s * .05f + o, x + s * 1.2f, y + s * .36f + o, s * .2f, s * .2f, q) } }
    private fun tuft(x: Float, y: Float, s: Float, col: Int) { for (i in -1..1) { path.rewind(); path.moveTo(x + i * .05f * s, y); path.quadTo(x + i * .08f * s, y - .2f * s, x + i * .2f * s, y - .34f * s); c.drawPath(path, line(col, .06f * s)) } }
    private fun bloom(x: Float, y: Float, s: Float, col: Int) { c.drawLine(x, y, x, y - .28f * s, line(k(0xFF4E9A4E.toInt()), .045f * s)); for (i in 0..4) dot(fill(k(col)), x + cos(i * PI2 / 5) * .085f * s, y - .32f * s + sin(i * PI2 / 5) * .085f * s, .072f * s); dot(fill(k(AMBER)), x, y - .32f * s, .055f * s) }
    private fun shroom(x: Float, y: Float, w: Float, h: Float, cap: Int, far: Float = 0f) {
        val stem = k(0xFFF6E4C6.toInt(), far); shape(fade(y - h, y, shade(stem, .12f), stem), x - w * .16f, y - h * .8f, x - w * .12f, y - h * .4f, x - w * .24f, y - h * .1f, x - w * .24f, y, x, y + h * .03f, x, y + h * .03f, x + w * .24f, y, x + w * .24f, y - h * .1f, x + w * .12f, y - h * .4f, x + w * .16f, y - h * .8f)
        oval(fill(shade(stem, .16f)), x, y - h * .78f, w * .46f, w * .10f); path.rewind(); path.moveTo(x - w * .52f, y - h * .77f); path.cubicTo(x - w * .52f, y - h * .77f - w * .72f, x + w * .52f, y - h * .77f - w * .72f, x + w * .52f, y - h * .77f); path.quadTo(x, y - h * .77f + w * .14f, x - w * .52f, y - h * .77f); path.close(); val hat = Path(path); val col = k(cap, far)
        c.drawPath(hat, fade(y - h * .77f - w * .55f, y - h * .7f, light(col, .18f), shade(col, .08f))); c.withClip(hat) { for ((a, b, r) in listOf(Triple(-.28f, .16f, .07f), Triple(-.02f, .34f, .095f), Triple(.27f, .2f, .075f), Triple(.08f, .08f, .045f))) oval(fill(alpha(light(stem, .3f), .85f)), x + a * w, y - h * .77f - b * w, r * w, r * w * .8f) }
    }
    private fun fir(x: Float, y: Float, h: Float, col: Int, snow: Boolean) { rect(fill(k(0xFF7A5232.toInt())), x - h * .05f, y - h * .2f, x + h * .05f, y, .02f); for (i in 0..2) { val b = y - h * (.12f + i * .25f); val w = h * (.36f - i * .08f); poly(fill(if (i == 1) shade(col, .06f) else col), CornerPathEffect(h * .06f), x - w, b, x, b - h * .42f, x + w, b); if (snow) poly(fill(k(0xFFF6FBFF.toInt())), CornerPathEffect(h * .05f), x - w * .46f, b - h * .22f, x, b - h * .43f, x + w * .46f, b - h * .22f, x + w * .16f, b - h * .19f, x, b - h * .25f, x - w * .16f, b - h * .19f) } }
    private fun crystal(x: Float, y: Float, s: Float, col: Int, tilt: Float) = c.withRotation(tilt, x, y) { val q = k(col); poly(fade(y - s, y, light(q, .4f), q), null, x - s * .2f, y, x - s * .24f, y - s * .7f, x, y - s, x + s * .24f, y - s * .7f, x + s * .2f, y); poly(fill(alpha(WHITE, .35f)), null, x - s * .2f, y, x - s * .24f, y - s * .7f, x, y - s, x - s * .05f, y - s * .6f, x - s * .05f, y) }

    fun scene(place: Place) = sprite(WIDE * u, HIGH * u, 0f, 0f) {
        c.scale(u, u); c.translate(0f, HIGH - GROUND)
        when (place) { Place.ROOFS -> roofs(); Place.WOOD -> wood(); Place.SNOW -> snow(); Place.SEA -> sea(); Place.MOON -> moon(); Place.MEADOW -> meadow(); Place.CASTLE -> castle(); Place.CAVE -> cave() }
    }

    private fun house(x: Float, w: Float, h: Float, wall: Int, roof: Int, far: Float, seed: Int) {
        rect(fade(-h, 0f, k(light(wall, .1f), far), k(wall, far)), x, -h, x + w, GROUND, 0f)
        if (seed % 3 == 0) poly(fill(k(roof, far)), CornerPathEffect(.06f), x - .15f, -h + .04f, x + w / 2, -h - w * .55f, x + w + .15f, -h + .04f) else { rect(fill(k(roof, far)), x - .1f, -h - .22f, x + w + .1f, -h + .05f, .06f); if (seed % 3 == 1) { rect(fill(k(shade(wall, .2f), far)), x + w * .62f, -h - .75f, x + w * .82f, -h - .2f, .03f) } else { dot(fill(k(roof, far)), x + w / 2, -h - .15f, w * .3f) } }
        val cols = (w / .55f).toInt().coerceAtLeast(1); val rows = (h / .75f).toInt()
        for (i in 0 until cols) for (j in 0 until rows) { val lit = rnd(seed * 31 + i * 7 + j * 13) > .42f; val wx = x + w * (i + .5f) / cols; rect(fill(if (lit) mix(lamp(0xFFEAF6FA.toInt()), k(wall, far), far * .6f) else k(shade(wall, .28f), far)), wx - .13f, -h + .3f + j * .72f, wx + .13f, -h + .68f + j * .72f, .05f) }
    }
    private fun roofs() {
        sky(); val c0 = intArrayOf(0xFFE9B7A0.toInt(), 0xFFB9C7DE.toInt(), 0xFFE8D29A.toInt(), 0xFFC7B4DB.toInt(), 0xFFA9D2C3.toInt()); val r0 = intArrayOf(0xFFB4574B.toInt(), 0xFF5D6E9E.toInt(), 0xFFC4785A.toInt(), 0xFF7A5F9C.toInt())
        for (i in 0..8) house(i * 1.85f - .3f, 1.5f + rnd(i) * .3f, 2.6f + rnd(i * 3 + 2) * 2.2f, c0[(i * 2) % 5], r0[i % 4], .58f, i + 1); for (i in 0..6) house(i * 2.45f - .5f, 1.9f + rnd(i + 5) * .4f, 1.2f + rnd(i * 5 + 4) * 1.7f, c0[(i + 1) % 5], r0[(i * 3 + 1) % 4], .25f, i + 11)
        // Wäsche zwischen den Häusern.
        path.rewind(); path.moveTo(-.2f, -3.2f); path.quadTo(2.4f, -2.5f, 5f, -3.4f); c.drawPath(path, line(k(0xFFF7F1E6.toInt()), .035f)); for (i in 0..4) { val x = .7f + i * .85f; val y = -2.98f + abs(i - 2) * -.06f; rect(fill(k(PALETTE[(i * 2 + 1) % 7])), x - .2f, y, x + .22f, y + .5f - (i % 2) * .14f, .06f) }
        // Das Dach, auf dem gespielt wird.
        val tile = 0xFFCB6A55.toInt(); c.drawRect(0f, -.04f, WIDE, GROUND, fade(0f, GROUND, k(tile), k(shade(tile, .2f)))); for (r in 0..2) for (i in 0..21) { val x = i * .78f - (r % 2) * .39f; c.drawArc(x, .12f + r * .42f, x + .78f, .72f + r * .42f, 0f, 180f, false, line(k(shade(tile, .26f)), .05f)) }
        rect(fade(-.14f, .14f, k(0xFFF3E3CB.toInt()), k(0xFFD9C0A2.toInt())), -.2f, -.10f, WIDE + .2f, .16f, .06f)
        for (i in 0..2) { val x = 1.1f + i * 6.9f; rect(fill(k(0xFFA5543F.toInt())), x - .32f, .72f, x + .32f, 1.12f, .06f); for (j in -1..1) bloom(x + j * .2f, .76f, .95f, PALETTE[(i + j + 7) % 7]) }
    }
    private fun wood() {
        if (night || evening || rain) sky() else { back(0xFFBFE6D4.toInt(), 0xFFDDF2C8.toInt(), 0xFFF4F6CF.toInt()); shine(9f, -6.6f, 5f, 0xFFFFFBD0.toInt(), .9f) }
        for (i in 0..8) { val x = i * 2.05f + .1f; rect(fill(k(0xFF8E7A66.toInt(), .55f)), x - .22f - rnd(i) * .12f, top, x + .26f, 0f, .1f) }; for (i in 0..7) { val x = i * 2.3f; for (j in 0..2) oval(fill(k(0xFF6FA66A.toInt(), .5f - j * .08f)), x + (j - 1) * .6f, top + .5f + (i % 2) * .4f + j * .25f, 1.3f, .8f) }
        shroom(1.6f, 0f, 3.0f, 3.3f, 0xFFE0785E.toInt(), .28f); shroom(5.6f, 0f, 2.2f, 2.3f, 0xFF9E7FCB.toInt(), .36f); shroom(8.6f, 0f, 3.4f, 4.1f, 0xFFE9A74E.toInt(), .34f); shroom(14.7f, 0f, 2.6f, 2.9f, 0xFFDD7FA0.toInt(), .28f)
        // Im grossen Pilz wohnt jemand.
        rect(fill(k(0xFF8A5E44.toInt(), .1f)), 1.36f, -.82f, 1.84f, 0f, .24f); dot(fill(k(AMBER)), 1.74f, -.4f, .04f); dot(fill(lamp(0xFFEAF6FA.toInt())), 1.6f, -1.42f, .2f); dot(line(k(0xFF8A5E44.toInt()), .05f), 1.6f, -1.42f, .2f); if (night || evening) shine(1.6f, -1.42f, 1f, 0xFFFFD98A.toInt(), .5f)
        hills(k(0xFF8CC56A.toInt()), k(0xFF4F8A4C.toInt()), .12f, .04f, .16f, .02f, .10f, .05f); path.rewind(); path.moveTo(0f, .55f); path.cubicTo(5f, .15f, 10f, .95f, 16f, .45f); path.lineTo(16f, .95f); path.cubicTo(10f, 1.4f, 5f, .6f, 0f, 1.05f); path.close(); c.drawPath(path, fill(k(0xFFDCC394.toInt())))
        for (i in 0..13) tuft(rnd(i * 11) * WIDE, .1f + rnd(i * 3) * 1.2f, .9f, k(0xFF3F7D45.toInt())); for (i in 0..4) shroom(.6f + i * 3.6f, 1.25f - (i % 2) * .1f, .5f, .42f, if (i % 2 == 0) PALETTE[0] else PALETTE[5])
    }
    private fun snow() {
        sky(); for (j in 0..1) for (i in 0..3) { val x = i * 4.6f + j * 2.2f - 1f; val h = 4.9f - j * 1.3f + rnd(i + j * 4) * .9f; val col = k(if (j == 0) 0xFFA9C3E6.toInt() else 0xFF8FB0DC.toInt(), .35f - j * .15f); poly(fill(col), CornerPathEffect(.3f), x - 2.9f, 0f, x, -h, x + 2.9f, 0f); poly(fill(k(0xFFFAFDFF.toInt(), .1f)), CornerPathEffect(.2f), x - 1.05f, -h * .64f, x, -h, x + 1.05f, -h * .64f, x + .45f, -h * .54f, x + .1f, -h * .66f, x - .35f, -h * .52f) }
        for (i in 0..7) fir(.4f + i * 2.25f, -.02f, 1.5f + rnd(i * 3) * .9f, k(0xFF4E8F7E.toInt(), .3f), true)
        // Die Hütte, aus der es gut riecht.
        rect(fade(-1.35f, 0f, k(0xFFB07B4A.toInt()), k(0xFF8A5B36.toInt())), .7f, -1.3f, 3.1f, .1f, .05f); for (i in 0..3) c.drawLine(.7f, -1.05f + i * .3f, 3.1f, -1.05f + i * .3f, line(k(0xFF774B2B.toInt()), .035f)); rect(fill(k(0xFF774B2B.toInt())), 2.3f, -2.6f, 2.6f, -1.6f, .03f); poly(fill(k(0xFFF6FBFF.toInt())), CornerPathEffect(.16f), .35f, -1.2f, 1.9f, -2.5f, 3.45f, -1.2f); rect(fill(lamp(0xFFFFE9B8.toInt())), 1.05f, -.95f, 1.6f, -.45f, .06f); c.drawLine(1.325f, -.95f, 1.325f, -.45f, line(k(0xFF774B2B.toInt()), .04f)); rect(fill(k(0xFF774B2B.toInt())), 2.15f, -.98f, 2.65f, .05f, .08f); shine(1.32f, -.7f, 1.2f, 0xFFFFD98A.toInt(), if (night) .6f else .3f)
        hills(k(0xFFFFFFFF.toInt()), k(0xFFC9DDF2.toInt()), .10f, .2f, .02f, .14f, .03f, .18f); for (i in 0..11) { val x = rnd(i * 5) * WIDE; val y = .3f + rnd(i * 9) * .95f; c.drawArc(x, y, x + .7f, y + .2f, 190f, 150f, false, line(k(0xFFB4CDE8.toInt()), .04f)) }
    }
    private fun sea() {
        val up = if (night) 0xFF23407E.toInt() else if (evening) 0xFF7A6FB8.toInt() else 0xFF5CC3DB.toInt(); back(up, k(0xFF3A97C4.toInt()), k(0xFF2B6FA6.toInt()))
        for (i in 0..4) poly(fill(alpha(if (night) 0xFFBFD4FF.toInt() else WHITE, .09f)), null, 1.6f + i * 3.1f, top, 2.5f + i * 3.1f, top, 1.4f + i * 3.4f, .2f, -.6f + i * 3.4f, .2f)
        for (i in 0..5) { val x = i * 3.1f - .2f; val h = 1.7f + rnd(i) * 2f; shape(fill(k(0xFF2F7FAE.toInt(), .1f)), x - 1.5f, .2f, x - 1.2f, -h * .8f, x - .4f, -h, x, -h, x + .5f, -h, x + 1.1f, -h * .7f, x + 1.6f, .2f) }
        // Ein versunkenes Schneckenhaus als Wohnung, mit Licht.
        blob(2.6f, -1.05f, 1.35f, 1.15f, 0xFFE9A08A.toInt()); for (i in 0..3) c.drawArc(1.4f + i * .3f, -2.1f + i * .24f, 3.8f - i * .3f, 0f - i * .1f, 170f, 230f, false, line(k(0xFFFBD9C0.toInt()), .08f)); rect(fill(k(0xFF7A4A5C.toInt())), 2.3f, -.8f, 2.9f, .1f, .3f); dot(fill(lamp(0xFFFFE9B8.toInt())), 3.4f, -1.1f, .18f); shine(3.4f, -1.1f, .9f, 0xFFFFD98A.toInt(), .4f)
        for (i in 0..8) { val x = 5.2f + i * 1.25f; val h = 1.1f + rnd(i * 7) * 2.1f; path.rewind(); path.moveTo(x, .1f); path.cubicTo(x - .4f, -h * .3f, x + .45f, -h * .6f, x + .05f, -h); c.drawPath(path, line(k(if (i % 2 == 0) 0xFF3FAE86.toInt() else 0xFF57C39B.toInt(), .22f), .2f)) }
        for (i in 0..3) { val x = 4.4f + i * 3.6f; coral(x, .1f, .9f + rnd(i) * .4f, k(PALETTE[intArrayOf(6, 0, 1, 5)[i]], .12f)) }
        hills(k(0xFFF7E3B4.toInt()), k(0xFFD9B987.toInt()), .06f, .16f, .02f, .12f, .04f, .14f); for (i in 0..9) dot(fill(k(0xFFE3C696.toInt())), rnd(i * 13) * WIDE, .3f + rnd(i * 3) * 1f, .05f + rnd(i) * .06f)
        for (i in 0..2) { val x = 1.3f + i * 6.3f; path.rewind(); for (j in 0..9) { val a = j * PI2 / 10 - PI2 / 4; val r = if (j % 2 == 0) .26f else .12f; if (j == 0) path.moveTo(x + cos(a) * r, .8f + sin(a) * r) else path.lineTo(x + cos(a) * r, .8f + sin(a) * r) }; path.close(); c.drawPath(path, fill(k(0xFFF28C5B.toInt())).apply { pathEffect = CornerPathEffect(.1f) }) }
    }
    private fun blob(x: Float, y: Float, rx: Float, ry: Float, col: Int) = oval(ball(x, y, maxOf(rx, ry), k(col)), x, y, rx, ry)
    private fun coral(x: Float, y: Float, s: Float, col: Int) { for ((a, b, h) in listOf(Triple(0f, 0f, 1f), Triple(-.3f, -.32f, .8f), Triple(.32f, -.28f, .86f), Triple(-.12f, -.5f, .6f), Triple(.14f, -.6f, .5f))) { path.rewind(); path.moveTo(x, y + b * s * .4f); path.quadTo(x + a * s, y - s * .3f + b * s * .3f, x + a * 1.3f * s, y - h * s); c.drawPath(path, line(col, .14f * s)); dot(fill(light(col, .25f)), x + a * 1.3f * s, y - h * s, .09f * s) } }
    private fun moon() {
        if (light == Light.DAY) back(0xFF3A3F86.toInt(), 0xFF6468B4.toInt(), 0xFFA79AD6.toInt()) else if (evening) back(0xFF3B2F6E.toInt(), 0xFF8A5C9E.toInt(), 0xFFE59A9A.toInt()) else back(0xFF11163C.toInt(), 0xFF262C66.toInt(), 0xFF454A8C.toInt()); stars(70)
        // Die Erde: Von hier oben sieht man, dass zu Hause alles gut ist.
        shine(3.1f, -5.5f, 2.6f, 0xFF9AD7F0.toInt(), .5f); val e = Path().apply { addCircle(3.1f, -5.5f, 1.25f, Path.Direction.CW) }; c.drawPath(e, ball(3.1f, -5.5f, 1.25f, 0xFF4C9FE0.toInt())); c.withClip(e) { blobAt(2.6f, -5.9f, .6f, .4f); blobAt(3.6f, -5.2f, .5f, .55f); blobAt(2.5f, -4.8f, .4f, .25f); for (i in 0..2) c.drawLine(2.2f + i * .5f, -6.2f + i * .55f, 3.1f + i * .5f, -6.15f + i * .55f, line(alpha(WHITE, .75f), .1f)) }
        // Ein Ringplanet weit weg.
        c.withRotation(-18f, 9.3f, -6.2f) { oval(line(0xFFF3C98A.toInt(), .07f), 9.3f, -6.2f, .85f, .2f); dot(ball(9.3f, -6.2f, .45f, 0xFFE58FA8.toInt()), 9.3f, -6.2f, .42f); c.drawArc(8.45f, -6.4f, 10.15f, -6.0f, 0f, 180f, false, line(0xFFF3C98A.toInt(), .07f)) }
        val g = 0xFFD6D0E6.toInt(); hills(mix(k(g), 0xFF7C78B0.toInt(), .45f), k(g), 1.1f, .5f, 1.5f, .6f, 1.2f, .7f)
        // Eine kleine Rakete ist hier gelandet. Sie wartet einfach.
        c.withRotation(7f, 6.4f, -.3f) { for (kk in intArrayOf(-1, 1)) shape(fill(k(PALETTE[0])), 6.4f + kk * .3f, -1.2f, 6.4f + kk * .8f, -.9f, 6.4f + kk * .8f, -.4f, 6.4f + kk * .72f, -.1f, 6.4f + kk * .5f, -.4f, 6.4f + kk * .4f, -.5f, 6.4f + kk * .25f, -.5f); shape(fade(-2.9f, -.3f, k(WHITE), k(0xFFCAD3E4.toInt())), 6.4f, -2.95f, 7.05f, -2.3f, 7.0f, -1f, 6.75f, -.4f, 6.4f, -.35f, 6.4f, -.35f, 6.05f, -.4f, 5.8f, -1f, 5.75f, -2.3f, 6.4f, -2.95f); c.withClip(5.6f, -3f, 7.2f, -2.35f) { shape(fill(k(PALETTE[0])), 6.4f, -2.95f, 7.05f, -2.3f, 7.0f, -1f, 6.75f, -.4f, 6.4f, -.35f, 6.4f, -.35f, 6.05f, -.4f, 5.8f, -1f, 5.75f, -2.3f, 6.4f, -2.95f) }; dot(fill(k(0xFF6E7B9E.toInt())), 6.4f, -1.75f, .28f); dot(fill(0xFFFFE3A0.toInt()), 6.4f, -1.75f, .2f) }
        hills(k(light(g, .3f)), k(shade(g, .22f)), .08f, .16f, .03f, .12f, .05f, .1f); for (i in 0..9) { val x = .6f + i * 1.7f; val y = .35f + rnd(i * 3) * .85f; val r = .2f + rnd(i * 5) * .3f; oval(fill(k(shade(g, .18f))), x, y, r, r * .32f); c.drawArc(x - r, y - r * .3f, x + r, y + r * .36f, 10f, 160f, false, line(k(light(g, .55f)), .045f)) }
    }
    private fun blobAt(x: Float, y: Float, rx: Float, ry: Float) = oval(fill(0xFF7CC38A.toInt()), x, y, rx, ry)
    private fun meadow() {
        sky(); hills(k(0xFFA9D88A.toInt(), .45f), k(0xFF8CC56A.toInt(), .3f), 1.9f, 2.7f, 1.7f, 2.4f, 1.6f, 2.1f); for (i in 0..5) dot(fill(k(0xFF6FA66A.toInt(), .35f)), 6.2f + i * 1.9f, -1.75f - (i % 3) * .22f, .32f + (i % 2) * .1f); hills(k(0xFF9BD077.toInt(), .2f), k(0xFF79BC5C.toInt(), .1f), 1.5f, .9f, 1.4f, .6f, 1.2f, .8f)
        // Die Mühle ohne Flügel: Die drehen sich und werden extra gemalt.
        shape(fade(-3.9f, -.6f, k(0xFFFFF6E6.toInt()), k(0xFFE6CFAF.toInt())), 2.1f, -.7f, 2.25f, -2f, 2.45f, -3f, 2.55f, -3.55f, 2.9f, -3.75f, 3.4f, -3.75f, 3.75f, -3.55f, 3.85f, -3f, 4.05f, -2f, 4.2f, -.7f, 3.5f, -.55f, 2.8f, -.55f, 2.1f, -.7f); shape(fill(k(0xFFC4604E.toInt())), 2.35f, -3.5f, 2.5f, -4.4f, 3.8f, -4.4f, 3.95f, -3.5f, 3.4f, -3.4f, 2.9f, -3.4f, 2.35f, -3.5f); rect(fill(k(0xFF8A5E44.toInt())), 2.9f, -1.5f, 3.4f, -.62f, .25f); rect(fill(lamp(0xFFEAF6FA.toInt())), 2.95f, -2.6f, 3.35f, -2.15f, .1f)
        for (i in 0..5) { val x = 6.6f + i * 1.75f; rect(fade(-.95f, 0f, k(0xFFF3E3CB.toInt()), k(0xFFD2B48C.toInt())), x - .08f, -.95f, x + .08f, .02f, .06f) }; for (j in 0..1) c.drawLine(6.3f, -.75f + j * .35f, 16.4f, -.72f + j * .35f, line(k(0xFFE6D0AE.toInt()), .1f))
        hills(k(0xFF8FD068.toInt()), k(0xFF57A04E.toInt()), .06f, .14f, .03f, .12f, .02f, .1f); for (i in 0..15) tuft(rnd(i * 17) * WIDE, .15f + rnd(i * 3) * 1.2f, .8f, k(0xFF4E9A4E.toInt())); for (i in 0..12) bloom(.4f + rnd(i * 7 + 3) * 15.4f, .5f + rnd(i * 5) * .85f, .9f + rnd(i) * .4f, PALETTE[intArrayOf(0, 1, 5, 6, 7)[i % 5]])
    }
    private fun castle() {
        sky(); val s = 0xFFCDBFCB.toInt(); for ((x, w, h) in listOf(Triple(.2f, 2.0f, 4.6f), Triple(7.4f, 1.7f, 5.2f), Triple(14f, 2.2f, 4.2f))) { rect(fade(-h, 0f, k(light(s, .12f), .25f), k(s, .2f)), x, -h, x + w, 0f, .05f); for (i in 0..2) rect(fill(k(light(s, .1f), .25f)), x - .1f + i * (w + .2f) * .36f, -h - .3f, x - .1f + i * (w + .2f) * .36f + w * .27f, -h + .05f, .04f); poly(fill(k(0xFF6E63A8.toInt(), .15f)), CornerPathEffect(.1f), x - .2f, -h - .22f, x + w / 2, -h - 1.7f, x + w + .2f, -h - .22f); val wx = x + w / 2; rect(fill(lamp(0xFF8C7F98.toInt())), wx - .2f, -h + .6f, wx + .2f, -h + 1.35f, .2f); c.drawLine(wx, -h - 1.65f, wx, -h - 2.1f, line(k(0xFF6B4A6E.toInt()), .05f)); if (-h - 2f > top) poly(fill(k(PALETTE[0])), CornerPathEffect(.05f), wx, -h - 2.1f, wx + .75f, -h - 1.92f, wx, -h - 1.72f) }
        rect(fade(-2.7f, 0f, k(light(s, .05f)), k(shade(s, .1f))), -.2f, -2.6f, WIDE + .2f, .1f, 0f); for (i in 0..12) rect(fill(k(light(s, .05f))), i * 1.3f - .1f, -3.0f, i * 1.3f + .65f, -2.55f, .05f); for (r in 0..5) for (i in 0..11) if (rnd(r * 17 + i) > .45f) rect(fill(k(shade(s, .06f + rnd(i + r) * .08f))), i * 1.42f + (r % 2) * .6f, -2.4f + r * .4f, i * 1.42f + (r % 2) * .6f + .72f, -2.12f + r * .4f, .06f)
        // Das Tor steht offen; dahinter brennt Licht.
        rect(fill(k(0xFF6B5566.toInt())), 5.0f, -2.2f, 7.2f, .1f, 1.1f); rect(fade(-2f, 0f, lamp(0xFFB79C8C.toInt()), k(0xFF8A6A6A.toInt())), 5.22f, -1.98f, 6.98f, .1f, .9f); shine(6.1f, -.8f, 1.8f, 0xFFFFD98A.toInt(), if (night) .55f else .25f)
        for (i in 0..1) { val x = 3.6f + i * 6.4f; rect(fade(-2.3f, -.8f, k(PALETTE[4 + i]), k(shade(PALETTE[4 + i], .15f))), x - .36f, -2.3f, x + .36f, -.95f, .03f); poly(fill(k(shade(PALETTE[4 + i], .15f))), null, x - .36f, -.98f, x, -.62f, x + .36f, -.98f); dot(fill(k(AMBER)), x, -1.6f, .17f) }
        for (i in 0..5) oval(fill(k(0xFF6FA66A.toInt())), .2f + i * .34f, -.12f - (i % 2) * .22f, .42f, .4f)
        c.drawRect(0f, 0f, WIDE, GROUND, fade(0f, GROUND, k(0xFFE3D3C2.toInt()), k(0xFFB9A2A0.toInt()))); for (r in 0..3) for (i in 0..13) oval(fill(k(if ((i + r) % 3 == 0) 0xFFD3BFB2.toInt() else 0xFFEBDDCC.toInt())), i * 1.24f + (r % 2) * .62f, .2f + r * .38f, .54f, .15f)
    }
    private fun cave() {
        val far = if (night) 0xFF2A2458.toInt() else if (evening) 0xFF6E4A86.toInt() else 0xFF5A5FA8.toInt(); back(mix(far, 0xFF241C48.toInt(), .5f), far, mix(far, 0xFF9AC7E0.toInt(), .35f)); shine(8f, -2.6f, 6f, if (evening) 0xFFFFC2A0.toInt() else 0xFFB6ECF4.toInt(), .55f)
        val r1 = mix(far, 0xFF3A2C66.toInt(), .45f); for (i in 0..9) { val x = i * 1.8f; val h = 1.1f + rnd(i * 3) * 1.8f; shape(fill(r1), x - .9f, top, x - .3f, top + h * .3f, x - .1f, top + h, x, top + h, x + .1f, top + h, x + .3f, top + h * .3f, x + .9f, top) }
        for (kk in 0..1) { val x = if (kk == 0) 0f else WIDE; val d = if (kk == 0) 1 else -1; shape(fill(mix(r1, 0xFF241C48.toInt(), .35f)), x, top, x + d * 2.6f, top + 1f, x + d * 1.2f, top + 3f, x + d * 1.7f, top + 4.4f, x + d * 2.1f, top + 5.8f, x + d * 1.2f, -.9f, x + d * 2.8f, .2f, x + d * 1f, .4f, x, .4f, x, .2f, x, -2f, x, -5f, x, top) }
        for ((i, q) in listOf(4.2f to 1.5f, 5.0f to 1.0f, 9.0f to 1.2f, 9.6f to .8f, 14.6f to 1.5f, 2.2f to 1.2f).withIndex()) { shine(q.first, -.6f, 1.5f, PALETTE[(i * 2 + 3) % 7], .30f); crystal(q.first, .1f, q.second, PALETTE[(i * 2 + 3) % 7], -14f + i * 7); crystal(q.first + .3f, .1f, q.second * .65f, light(PALETTE[(i * 2 + 3) % 7], .15f), 16f + i * 3) }
        for (i in 0..20) { val x = 1.8f + rnd(i * 7) * 12.4f; val y = -1.2f - rnd(i * 3) * 4.6f; dot(fill(alpha(0xFFDDF6FF.toInt(), .35f + .4f * rnd(i))), x, y, .03f + .03f * rnd(i * 5)) }
        val g = mix(far, 0xFFB7A6D8.toInt(), .55f); hills(light(g, .12f), shade(g, .35f), .14f, .04f, .16f, .02f, .1f, .12f); path.rewind(); path.addOval(5.4f, .5f, 9.4f, 1.0f, Path.Direction.CW); c.drawPath(path, fill(alpha(0xFF9FE3F2.toInt(), .75f))); c.drawLine(6.2f, .7f, 7.6f, .7f, line(alpha(WHITE, .7f), .04f)); for (i in 0..8) oval(fill(shade(g, .16f)), rnd(i * 11) * WIDE, .35f + rnd(i * 5) * .9f, .28f, .08f)
    }

    /** Der hohe Platz, auf dem der Gast festsitzt: oben flach, damit man darauf stehen kann. Nullpunkt ist sein Fuss. */
    fun perch(place: Place) = sprite(4f * u, 5.6f * u, 2f * u, 4.6f * u) {
        c.scale(u, u); val h = PERCH_Y
        when (place) {
            Place.ROOFS -> { val b = 0xFFB9604B.toInt(); rect(fade(-h, 0f, k(light(b, .08f)), k(shade(b, .12f))), -.85f, -h + .3f, .85f, .2f, .04f); for (r in 0..7) for (i in 0..2) rect(line(k(shade(b, .25f)), .03f), (-.8f + i * .62f - (r % 2) * .3f).coerceAtLeast(-.8f), -h + .45f + r * .4f, (-.25f + i * .62f - (r % 2) * .3f).coerceAtMost(.8f), -h + .8f + r * .4f, .04f); rect(fill(k(0xFFF3E3CB.toInt())), -1.1f, -h, 1.1f, -h + .38f, .08f) }
            Place.WOOD -> { shroom(0f, .1f, 3.0f, h * .98f - .3f, PALETTE[0]); rect(fill(k(light(PALETTE[0], .1f))), -.9f, -h, .9f, -h + .4f, .2f) }
            Place.SNOW -> { shape(fade(-h, 0f, k(0xFFD3ECFB.toInt()), k(0xFF8DBCE6.toInt())), -1.2f, .2f, -1.1f, -1.2f, -.8f, -2.4f, -.9f, -h + .1f, -.4f, -h - .02f, .4f, -h - .02f, .9f, -h + .1f, .8f, -2.4f, 1.15f, -1.2f, 1.25f, .2f, .5f, .3f, -.5f, .3f, -1.2f, .2f); for ((x, y) in listOf(-.4f to -2.8f, .3f to -1.8f, -.5f to -1.0f)) c.drawLine(x, y, x + .3f, y + .7f, line(alpha(WHITE, .6f), .06f)); shape(fill(k(WHITE)), -1.05f, -h + .1f, -.9f, -h - .1f, .9f, -h - .1f, 1.05f, -h + .1f, 1.1f, -h + .5f, .7f, -h + .35f, .5f, -h + .4f, .2f, -h + .8f, -.1f, -h + .4f, -.4f, -h + .4f, -.7f, -h + .75f, -1.1f, -h + .5f, -1.05f, -h + .1f) }
            Place.SEA -> { val r = 0xFF7F93B8.toInt(); shape(fade(-h, 0f, k(light(r, .1f)), k(shade(r, .15f))), -1.35f, .2f, -1.3f, -1f, -.7f, -2f, -1.0f, -h + .15f, -.6f, -h, .6f, -h, 1.0f, -h + .15f, .75f, -2f, 1.2f, -1f, 1.35f, .2f, .5f, .3f, -.5f, .3f, -1.35f, .2f); coral(-.75f, -.1f, .8f, k(PALETTE[6])); coral(.85f, -.1f, .6f, k(PALETTE[1])); for ((x, y) in listOf(-.3f to -2.6f, .3f to -1.7f, -.1f to -1f)) dot(fill(alpha(k(light(r, .5f)), .6f)), x, y, .13f); rect(fill(k(0xFF57C39B.toInt())), -1.05f, -h - .01f, 1.05f, -h + .28f, .14f) }
            Place.MOON -> { val r = 0xFFBDB4D4.toInt(); shape(fade(-h, 0f, k(light(r, .2f)), k(shade(r, .15f))), -1.35f, .2f, -.9f, -.9f, -.55f, -2f, -1.0f, -h + .12f, -.5f, -h, .5f, -h, 1.0f, -h + .12f, .6f, -2f, .9f, -.9f, 1.35f, .2f, .5f, .3f, -.5f, .3f, -1.35f, .2f); for ((x, y, q) in listOf(Triple(-.2f, -2.7f, .2f), Triple(.25f, -1.4f, .15f), Triple(-.35f, -.6f, .2f))) oval(fill(k(shade(r, .2f))), x, y, q, q * .7f) }
            Place.MEADOW -> { rect(fade(-h, 0f, k(0xFFA8744A.toInt()), k(0xFF7A5232.toInt())), -.42f, -h + .2f, .42f, .2f, .16f); for (i in 0..4) c.drawLine(-.7f, -.5f - i * .6f, .1f, -.5f - i * .6f, line(k(0xFFE6D0AE.toInt()), .1f)); for (kk in 0..1) c.drawLine(-.7f + kk * .8f, .1f, -.7f + kk * .8f, -h + .4f, line(k(0xFFE6D0AE.toInt()), .09f)); for ((x, y) in listOf(-1.25f to -h + .75f, 1.25f to -h + .7f, -1.0f to -h + 1.05f, 1.05f to -h + 1.05f)) dot(ball(x, y, .62f, k(0xFF6FBF62.toInt())), x, y, .58f); rect(fade(-h, -h + .4f, k(0xFFD9A56A.toInt()), k(0xFFB07B4A.toInt())), -1.25f, -h, 1.25f, -h + .3f, .08f); for (i in 0..3) dot(fill(k(PALETTE[0])), -1.35f + i * .9f, -h + .85f + (i % 2) * .2f, .12f) }
            Place.CASTLE -> { val s = 0xFFD9CBD2.toInt(); rect(fade(-h, 0f, k(light(s, .1f)), k(shade(s, .12f))), -.85f, -h + .4f, .85f, .2f, .04f); for (r in 0..6) for (i in 0..1) if ((r + i) % 2 == 0) rect(fill(k(shade(s, .12f))), -.7f + i * .75f, -h + .85f + r * .42f, -.15f + i * .75f, -h + 1.1f + r * .42f, .05f); rect(fill(k(s)), -1.1f, -h + .1f, 1.1f, -h + .6f, .06f); for (i in 0..3) rect(fill(k(light(s, .12f))), -1.1f + i * .62f, -h, -.76f + i * .62f, -h + .3f, .04f); rect(fill(k(light(s, .05f))), -1.0f, -h, 1.0f, -h + .16f, .02f); rect(fill(lamp(0xFF8C7F98.toInt())), -.2f, -2.1f, .2f, -1.4f, .2f) }
            Place.CAVE -> { val r = 0xFF8F7FC0.toInt(); shape(fade(-h, 0f, k(light(r, .16f)), k(shade(r, .25f))), -1.3f, .2f, -1.2f, -1.2f, -.8f, -2f, -1.1f, -h + .12f, -.6f, -h, .6f, -h, 1.1f, -h + .12f, .7f, -2f, 1.2f, -1.1f, 1.35f, .2f, .5f, .3f, -.5f, .3f, -1.3f, .2f); crystal(-.8f, -.0f, 1.1f, PALETTE[3], -12f); crystal(.85f, .05f, .9f, PALETTE[6], 14f); crystal(1.0f, -h + .25f, .5f, PALETTE[1], 22f) }
        }
    }

    /** Dahinter versteckt sich, was gesucht wird. */
    fun cover(place: Place) = sprite(3f * u, 2.8f * u, 1.5f * u, 2.3f * u) {
        c.scale(u, u)
        when (place) {
            Place.ROOFS -> { rect(fade(-1.2f, .1f, k(0xFFE0A15E.toInt()), k(0xFFB4713A.toInt())), -.95f, -1.15f, .95f, .12f, .1f); rect(fill(k(0xFF8E552B.toInt())), -1.05f, -1.3f, 1.05f, -1.0f, .1f); for (i in 0..8) dot(ball(-.8f + i * .2f, -1.38f - (i % 2) * .1f, .22f, k(0xFF6FBF62.toInt())), -.8f + i * .2f, -1.38f - (i % 2) * .1f, .21f); for (i in 0..2) bloom(-.55f + i * .55f, -1.42f, 1.1f, PALETTE[i * 3 % 7]) }
            Place.WOOD, Place.MEADOW -> if (place == Place.WOOD) { for ((x, y, r) in listOf(Triple(-.7f, -.5f, .62f), Triple(.7f, -.5f, .62f), Triple(-.25f, -1.0f, .66f), Triple(.35f, -.95f, .62f), Triple(0f, -.4f, .7f))) dot(ball(x, y, r, k(0xFF5FA65C.toInt())), x, y, r); for (i in 0..7) dot(fill(k(PALETTE[0])), -.95f + i * .27f, -.45f - (i % 3) * .38f, .075f) } else { shape(fade(-1.6f, .1f, k(0xFFF9DB86.toInt()), k(0xFFDFA94A.toInt())), -1.2f, .1f, -1.3f, -.9f, -.6f, -1.65f, 0f, -1.65f, .6f, -1.65f, 1.3f, -.9f, 1.2f, .1f, .4f, .2f, -.4f, .2f, -1.2f, .1f); for (i in 0..13) { val x = -1f + rnd(i * 5) * 2f; val y = -.1f - rnd(i * 3) * 1.1f * (1 - abs(x) * .6f); c.drawLine(x, y, x + .16f, y - .2f, line(k(if (i % 2 == 0) 0xFFC98F3E.toInt() else 0xFFFFEDB0.toInt()), .035f)) } }
            Place.SNOW -> { shape(fade(-1.6f, .1f, k(WHITE), k(0xFFBCD6EF.toInt())), -1.35f, .1f, -1.2f, -.8f, -.7f, -1.0f, -.45f, -1.35f, -.1f, -1.75f, .6f, -1.5f, .75f, -1.0f, 1.3f, -.9f, 1.4f, -.2f, 1.35f, .1f, .5f, .2f, -.5f, .2f, -1.35f, .1f); c.drawArc(-.9f, -1.0f, .3f, -.2f, 200f, 90f, false, line(k(0xFFA9C9E8.toInt()), .05f)); c.drawArc(.2f, -.8f, 1.1f, -.1f, 210f, 90f, false, line(k(0xFFA9C9E8.toInt()), .05f)) }
            Place.SEA -> { shape(fade(-1.7f, .1f, k(0xFFFBD0C0.toInt()), k(0xFFE58FA0.toInt())), -.4f, .1f, -1.4f, -.3f, -1.5f, -1.2f, -.9f, -1.45f, -.4f, -1.75f, .4f, -1.75f, .9f, -1.45f, 1.5f, -1.2f, 1.4f, -.3f, .4f, .1f, .2f, .16f, -.2f, .16f, -.4f, .1f); for (i in -3..3) { path.rewind(); path.moveTo(i * .08f, 0f); path.quadTo(i * .3f, -.7f, i * .36f, -1.45f + abs(i) * .1f); c.drawPath(path, line(k(0xFFD77A92.toInt()), .05f)) } }
            Place.MOON -> { shape(fade(-1.4f, .1f, k(0xFFE9E3F5.toInt()), k(0xFFA99FC6.toInt())), -1.3f, .1f, -1.3f, -.7f, -.8f, -1.45f, -.1f, -1.4f, .5f, -1.4f, 1.3f, -1.0f, 1.3f, .1f, .4f, .2f, -.4f, .2f, -1.3f, .1f); oval(fill(k(0xFFA99FC6.toInt())), -.3f, -.8f, .26f, .2f); oval(fill(k(0xFFA99FC6.toInt())), .5f, -.5f, .18f, .13f) }
            Place.CASTLE -> { shape(fade(-1.6f, .1f, k(0xFFC08A54.toInt()), k(0xFF8A5B36.toInt())), -.8f, .1f, -1.1f, -.4f, -1.1f, -1.1f, -.8f, -1.6f, -.3f, -1.7f, .3f, -1.7f, .8f, -1.6f, 1.1f, -1.1f, 1.1f, -.4f, .8f, .1f, .3f, .2f, -.3f, .2f, -.8f, .1f); for (i in -1..1) c.drawArc(i * .55f - .1f - abs(i) * .02f, -1.6f, i * .55f + .1f, .1f, if (i < 0) 90f else 270f, 180f, false, line(k(0xFF774B2B.toInt()), .035f)); for (y in floatArrayOf(-1.32f, -.22f)) rect(fill(k(0xFF6E6A84.toInt())), -1.03f, y - .08f, 1.03f, y + .08f, .05f) }
            Place.CAVE -> { crystal(-.65f, .1f, 1.25f, PALETTE[5], -18f); crystal(.7f, .1f, 1.15f, PALETTE[3], 18f); crystal(-.15f, .1f, 1.75f, PALETTE[4], -3f); crystal(.4f, .12f, 1.0f, PALETTE[6], 8f); crystal(-.4f, .14f, .8f, PALETTE[1], -8f) }
        }
    }

    /** Einzelne Pilze und Kristalle für das, was die Heldenkraft wachsen lässt. */
    fun mushroom(w: Float, h: Float, cap: Int) = sprite(w * 1.2f * u, h * 1.5f * u, w * .6f * u, h * 1.4f * u) { c.scale(u, u); shroom(0f, 0f, w, h, cap) }
    fun gem(s: Float, col: Int) = sprite(s * u, s * 1.2f * u, s * .5f * u, s * 1.1f * u) { c.scale(u, u); crystal(0f, 0f, s, col, 0f) }

    /** Die Mühlenflügel, die sich immer ruhig drehen. */
    fun sails() = sprite(4.4f * u, 4.4f * u, 2.2f * u, 2.2f * u) { c.scale(u, u); for (i in 0..3) c.withRotation(i * 90f + 12f) { c.drawLine(0f, 0f, 0f, -2f, line(k(0xFF8A5E44.toInt()), .09f)); rect(fill(k(0xFFFFFAF0.toInt())), .04f, -2.0f, .56f, -.5f, .06f); for (j in 0..3) c.drawLine(.04f, -1.8f + j * .36f, .56f, -1.8f + j * .36f, line(k(0xFFC9A67C.toInt()), .03f)) }; dot(fill(k(PALETTE[0])), 0f, 0f, .17f) }
}
