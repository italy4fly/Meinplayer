package app.meinplayer.inselretter

import android.graphics.LinearGradient
import android.graphics.Shader
import androidx.core.graphics.withClip
import app.meinplayer.spiel.AMBER
import app.meinplayer.spiel.Brush
import app.meinplayer.spiel.CREAM
import app.meinplayer.spiel.PALETTE
import app.meinplayer.spiel.Sprite
import app.meinplayer.spiel.WHITE
import app.meinplayer.spiel.alpha
import app.meinplayer.spiel.light
import app.meinplayer.spiel.shade
import kotlin.math.cos
import kotlin.math.sin

/** Die Heimatinsel: Hier wohnen der Leuchtturm, das Inselboot und alle, denen schon geholfen wurde. */
val HOME_ISLE = Isle.draw(Land.MEADOW, """
    .T#B##T.
    .#H#####
    ########
    .######.
    ........""")
/** Wo die Tiere auf der Heimatinsel wohnen, das erste zuerst. */
val YARD = listOf(3.35f to 1.62f, 5.05f to 1.85f, 2.3f to 1.98f, 6.85f to 2.32f, 4.35f to 1.02f, .5f to 1.95f, 5.2f to .92f, 4.2f to 1.80f, 7.4f to 1.72f, 1.4f to 1.90f, 5.9f to 2.08f, 1.35f to 1.22f)

class HomeArt(val u: Float) : Brush() {
    private fun unit(w: Float, h: Float, ox: Float, oy: Float, draw: () -> Unit) = sprite(w * u, h * u, ox * u, oy * u) { c.scale(u, u); draw() }

    /** Der Leuchtturm, rot und weiss geringelt, mit einem Fenster, hinter dem jemand liest. */
    fun tower(): Sprite = unit(1.5f, 2.9f, .75f, 2.7f) {
        oval(fill(alpha(0xFF2A4A3A.toInt(), .20f)), .06f, .02f, .52f, .15f)
        oval(fill(0xFFB9B3BE.toInt()), 0f, .0f, .44f, .14f); oval(fill(0xFFD7D2DA.toInt()), 0f, -.05f, .42f, .13f)
        path.rewind(); path.moveTo(-.33f, -.05f); path.lineTo(-.22f, -1.75f); path.lineTo(.22f, -1.75f); path.lineTo(.33f, -.05f); path.quadTo(0f, .06f, -.33f, -.05f); val body = android.graphics.Path(path); c.drawPath(body, fill(CREAM))
        c.withClip(body) { for (i in 0..2) rect(fill(PALETTE[0]), -.5f, -1.62f + i * .60f, .5f, -1.32f + i * .60f, 0f); fill(WHITE); p.shader = LinearGradient(-.33f, 0f, .33f, 0f, intArrayOf(alpha(WHITE, .35f), alpha(WHITE, 0f), alpha(0xFF2A2350.toInt(), .26f)), floatArrayOf(0f, .45f, 1f), Shader.TileMode.CLAMP); drawRect(-.4f, -1.8f, .4f, .1f, p) }
        rect(fill(0xFF7F5636.toInt()), -.12f, -.40f, .12f, -.0f, .12f); rect(fill(0xFFB07B4A.toInt()), -.095f, -.375f, .095f, -.0f, .095f); dot(fill(AMBER), .05f, -.17f, .018f)
        for (y in floatArrayOf(-.82f, -1.20f)) { rect(fill(0xFF7F5636.toInt()), -.075f, y - .11f, .075f, y + .09f, .07f); rect(fill(0xFFFFE08A.toInt()), -.052f, y - .088f, .052f, y + .068f, .05f) }
        // Oben die Laterne mit ihrem Umgang.
        rect(fill(0xFF5C5070.toInt()), -.33f, -1.82f, .33f, -1.74f, .03f); for (i in 0..6) { val x = -.30f + i * .10f; c.drawLine(x, -1.80f, x, -1.93f, line(0xFF5C5070.toInt(), .016f)) }; c.drawLine(-.31f, -1.94f, .31f, -1.94f, line(0xFF5C5070.toInt(), .024f))
        rect(fade(-2.18f, -1.82f, 0xFFFFF7CF.toInt(), 0xFFFFCB5E.toInt()), -.17f, -2.18f, .17f, -1.82f, .03f); for (i in -1..1) c.drawLine(i * .085f, -2.18f, i * .085f, -1.82f, line(alpha(0xFF5C5070.toInt(), .7f), .014f))
        path.rewind(); path.moveTo(-.26f, -2.17f); path.quadTo(-.20f, -2.42f, 0f, -2.48f); path.quadTo(.20f, -2.42f, .26f, -2.17f); path.close(); c.drawPath(path, fade(-2.48f, -2.17f, light(PALETTE[0], .2f), shade(PALETTE[0], .1f))); dot(fill(AMBER), 0f, -2.51f, .045f)
    }
    /** Der warme Schein der Laterne, tagsüber kaum, nachts weit. */
    fun beam(): Sprite = glow(u * 1.7f, 0xFFFFE39A.toInt(), .85f)

    /** Das Inselboot am Steg. */
    fun boat(): Sprite = unit(3.2f, 2.3f, 1.6f, 1.9f) {
        val red = PALETTE[3]
        oval(fill(alpha(0xFF1E5C78.toInt(), .25f)), .03f, .18f, 1.42f, .16f)
        // Kajüte mit Bullaugen und Schornstein
        rect(fill(shade(PALETTE[1], .2f)), .32f, -1.42f, .56f, -.95f, .04f); rect(fade(-1.45f, -.95f, light(PALETTE[1], .2f), PALETTE[1]), .30f, -1.42f, .54f, -.95f, .04f); rect(fill(PALETTE[0]), .28f, -1.46f, .56f, -1.34f, .03f)
        rect(fill(0xFFD9C9B4.toInt()), -.48f, -1.02f, .82f, -.36f, .10f); rect(fade(-1.02f, -.36f, 0xFFFFFBF2.toInt(), 0xFFF2E3CC.toInt()), -.50f, -1.04f, .80f, -.38f, .10f); rect(fade(-1.12f, -.98f, light(PALETTE[0], .15f), PALETTE[0]), -.60f, -1.12f, .90f, -.98f, .06f)
        for (i in 0..2) { val x = -.24f + i * .40f; dot(fill(0xFF7F6A8A.toInt()), x, -.70f, .145f); dot(fade(-.84f, -.56f, 0xFFDDF6FF.toInt(), 0xFF8FD3EA.toInt()), x, -.70f, .115f); c.drawArc(x - .08f, -.78f, x + .08f, -.62f, 190f, 70f, false, line(alpha(WHITE, .9f), .022f)) }
        // Rumpf
        path.rewind(); path.moveTo(-1.42f, -.46f); path.quadTo(-.5f, -.30f, .3f, -.34f); path.quadTo(1.0f, -.38f, 1.40f, -.56f); path.cubicTo(1.36f, -.12f, 1.16f, .16f, .86f, .18f); path.lineTo(-.92f, .18f); path.cubicTo(-1.22f, .14f, -1.38f, -.10f, -1.42f, -.46f); path.close(); val hull = android.graphics.Path(path)
        c.drawPath(hull, fade(-.5f, .2f, light(red, .16f), shade(red, .10f))); c.withClip(hull) { path.rewind(); path.moveTo(-1.5f, -.20f); path.quadTo(-.3f, -.06f, .5f, -.10f); path.quadTo(1.1f, -.14f, 1.5f, -.26f); drawPath(path, line(CREAM, .09f)); rect(fill(alpha(0xFF1E5C78.toInt(), .28f)), -1.5f, .06f, 1.5f, .3f, 0f) }
        path.rewind(); path.moveTo(-1.42f, -.46f); path.quadTo(-.5f, -.30f, .3f, -.34f); path.quadTo(1.0f, -.38f, 1.40f, -.56f); c.drawPath(path, line(0xFFD9A066.toInt(), .075f)); c.drawPath(path, line(0xFFF0C48E.toInt(), .035f))
        for (i in 0..1) { val x = -.80f + i * 1.72f; c.drawCircle(x, -.14f, .105f, line(PALETTE[0], .060f)); for (k in 0..3) c.drawArc(x - .105f, -.245f, x + .105f, -.035f, k * 90f + 30, 30f, false, line(CREAM, .060f)) }
        // Mast mit bunten Wimpeln
        c.drawLine(-.98f, -.40f, -.98f, -1.72f, line(0xFFB07B4A.toInt(), .05f)); path.rewind(); path.moveTo(-.98f, -1.68f); path.quadTo(-.1f, -1.30f, .30f, -1.42f); c.drawPath(path, line(CREAM, .018f)); for (i in 0..4) { val f = (i + .6f) / 5.4f; val x = (1 - f) * (1 - f) * -.98f + 2 * f * (1 - f) * -.1f + f * f * .30f; val y = (1 - f) * (1 - f) * -1.68f + 2 * f * (1 - f) * -1.30f + f * f * -1.42f; poly(fill(PALETTE[(i * 2 + 1) % 7]), soft(.012f), x - .065f, y - .005f, x + .065f, y + .005f, x, y + .14f) }
        path.rewind(); path.moveTo(-.96f, -1.70f); path.quadTo(-.82f, -1.80f, -.62f, -1.66f); path.quadTo(-.80f, -1.62f, -.96f, -1.50f); path.close(); c.drawPath(path, fill(PALETTE[0]))
        for (i in 0..7) { val x = -1.35f + i * .39f; path.rewind(); path.moveTo(x - .13f, .19f); path.quadTo(x, .10f, x + .13f, .19f); c.drawPath(path, line(alpha(WHITE, .8f), .035f)) }
    }
    /** Der Steg, an dem das Boot liegt. */
    fun jetty(): Sprite = unit(1.2f, 1.6f, .6f, .2f) {
        val col = 0xFFD6A46C.toInt(); for (k in intArrayOf(-1, 1)) for (i in 0..2) { rect(fill(shade(col, .4f)), k * .34f - .04f, .15f + i * .42f, k * .34f + .04f, .40f + i * .42f, .03f) }
        rect(fill(shade(col, .34f)), -.40f, -.1f, .40f, 1.12f, .04f); for (i in 0..6) rect(fade(-.1f + i * .17f, .07f + i * .17f, light(col, .25f + i % 2 * .06f), light(col, i % 2 * .08f)), -.41f, -.14f + i * .172f, .41f, .02f + i * .172f, .025f)
    }
    fun star(r: Float): Sprite = sprite(r * 2, r * 2, r, r) { path.rewind(); for (i in 0..7) { val a = i * PI2 / 8 - PI2 / 4; val q = if (i % 2 == 0) r else r * .34f; if (i == 0) path.moveTo(cos(a) * q, sin(a) * q) else path.lineTo(cos(a) * q, sin(a) * q) }; path.close(); c.drawPath(path, fill(0xFFFFF3C4.toInt())) }
    fun moon(): Sprite = unit(1.5f, 1.5f, .75f, .75f) { fill(WHITE); p.shader = android.graphics.RadialGradient(0f, 0f, .74f, intArrayOf(alpha(0xFFFFF3C4.toInt(), .55f), alpha(0xFFFFF3C4.toInt(), 0f)), null, Shader.TileMode.CLAMP); c.drawCircle(0f, 0f, .74f, p); dot(fill(0xFFFFF3CF.toInt()), 0f, 0f, .34f); for ((x, y, r) in listOf(Triple(-.1f, -.08f, .07f), Triple(.12f, .06f, .05f), Triple(-.02f, .16f, .04f))) dot(fill(0xFFF2E0AE.toInt()), x, y, r) }
}
