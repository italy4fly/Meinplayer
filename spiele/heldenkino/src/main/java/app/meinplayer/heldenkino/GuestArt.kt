package app.meinplayer.heldenkino

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import androidx.core.graphics.withClip
import androidx.core.graphics.withRotation
import app.meinplayer.spiel.AMBER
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

private const val PLUM = 0xFF2F2440.toInt()
private const val PI2 = (2 * PI).toFloat()

/** Gäste und Tierfreunde. Alle schauen im Original nach rechts; gemalt wird in Bühnenmassen, darum stimmen die Grössen untereinander immer. @param u Bildpunkte je Bühnenmass */
class Critter(private val who: Enum<*>, val u: Float) : FaceBrush() {
    /** Schulter vorne, Farbe und Länge der Arme; null: Diese Figur hat keine. */
    private class Arm(val x: Float, val y: Float, val col: Int, val long: Float = .55f, val wide: Float = .11f, val wing: Boolean = false)
    private val arm = when (who) {
        Guest.ROBOT -> Arm(.62f, 1.15f, 0xFF8FA6BD.toInt()); Guest.CLOUD -> Arm(.72f, .75f, 0xFFE9F3FB.toInt(), .42f, .13f); Guest.DRAGON -> Arm(.42f, .95f, 0xFF4FB59A.toInt(), .5f)
        Guest.PENGUIN -> Arm(.55f, 1.2f, 0xFF35466E.toInt(), .72f, .15f, true); Guest.TROLL -> Arm(.85f, 1.75f, 0xFF7E9A5B.toInt(), 1.05f, .19f); Guest.HEN -> Arm(.45f, .95f, 0xFFF4E7D2.toInt(), .55f, .18f, true)
        Guest.OCTOPUS -> Arm(.5f, .6f, 0xFFE08AA6.toInt(), .62f, .12f); Guest.SHEEP -> Arm(.55f, .75f, 0xFF4B4058.toInt(), .42f, .09f); Guest.HEDGEHOG -> Arm(.45f, .62f, 0xFFE9C39A.toInt(), .36f, .09f); Guest.MUDDLE -> Arm(.72f, 1.1f, 0xFF6F63C9.toInt(), .68f, .12f)
        Guest.STAR -> null; Pet.FROG -> Arm(.3f, .3f, 0xFF7CC36A.toInt(), .3f, .06f); else -> null
    }
    private val bodies = arrayOfNulls<Sprite>(Mood.entries.size * 2)
    private val limb by lazy { arm?.let { a -> unit(.8f, a.long + .5f, .4f, .2f) { limb(a) } } }
    private val pic = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
    private val floats = who == Guest.CLOUD || who == Guest.STAR || who == Pet.BEETLE || who == Pet.BIRD
    private var lids = false

    private fun unit(w: Float, h: Float, ox: Float, oy: Float, draw: () -> Unit) = sprite(w * u, h * u, ox * u, oy * u) { c.scale(u, u); draw() }
    private fun body(mood: Mood, shut: Boolean) = (mood.ordinal * 2 + if (shut) 1 else 0).let { i -> bodies[i] ?: (if (who is Pet) unit(2f, 1.9f, 1f, 1.7f) { pet(who, mood, shut) } else unit(4.2f, 4.2f, 2.1f, 3.9f) { lids = shut; guest(who as Guest, mood) }).also { bodies[i] = it } }

    fun draw(to: Canvas, o: Actor, time: Float, calm: Boolean) {
        val t = if (calm) 0f else time; pic.alpha = (o.alpha * 255).toInt().coerceIn(0, 255)
        to.save(); if (!o.right) to.scale(-1f, 1f); if (o.tilt != 0f) to.rotate(-o.tilt)
        if (floats) to.translate(0f, (sin(t * .05f) * .06f - .12f) * u)
        val breathe = sin(t * .06f + 1) * .012f
        // Wer sich setzt, wird etwas breiter und kleiner.
        to.scale(1f + o.squash * .8f - breathe + .06f * o.sit, 1f - o.squash + breathe - .12f * o.sit)
        arm?.let { a -> hand(to, -a.x * .92f, a, -o.armR) }
        val b = body(o.mood, o.lids || !calm && (time + who.ordinal * 73) % 270 < 7); to.drawBitmap(b.bitmap, -b.x, -b.y, pic)
        arm?.let { a -> hand(to, a.x, a, o.armL) }
        to.restore()
    }
    private fun hand(to: Canvas, x: Float, a: Arm, angle: Float) { val q = limb ?: return; to.save(); to.translate(x * u, -a.y * u); to.rotate(-angle); to.drawBitmap(q.bitmap, -q.x, -q.y, pic); to.restore() }
    private fun limb(a: Arm) {
        if (a.wing) return shape(fade(0f, a.long, light(a.col, .08f), shade(a.col, .12f)), -a.wide, 0f, -a.wide * 1.1f, -a.wide, a.wide * 1.1f, -a.wide, a.wide, 0f, a.wide * 1.6f, a.long * .5f, a.wide * .8f, a.long, 0f, a.long, -a.wide * .9f, a.long, -a.wide * 1.3f, a.long * .5f, -a.wide, 0f)
        rect(fade(0f, a.long, a.col, shade(a.col, .12f)), -a.wide, -a.wide, a.wide, a.long, a.wide)
        when (who) {
            Guest.ROBOT -> { for (i in 1..3) c.drawLine(-a.wide, a.long * i / 4, a.wide, a.long * i / 4, line(shade(a.col, .3f), .025f)); dot(ball(0f, a.long, .15f, PALETTE[0]), 0f, a.long, .15f) }
            Guest.OCTOPUS -> for (i in 1..3) dot(fill(light(a.col, .45f)), .05f, a.long * i / 3.6f, .035f)
            Guest.TROLL -> { dot(ball(0f, a.long, .24f, a.col), 0f, a.long, .24f); for (i in 0..2) dot(fill(shade(a.col, .14f)), -.12f + i * .12f, a.long + .16f, .05f) }
            Guest.MUDDLE -> dot(ball(0f, a.long, .16f, AMBER), 0f, a.long, .16f)
            else -> dot(ball(0f, a.long, a.wide * 1.35f, light(a.col, .06f)), 0f, a.long, a.wide * 1.35f)
        }
    }
    private fun look(x: Float, y: Float, gap: Float, e: Float, m: Mood, blush: Int = 0xFFFF8E8E.toInt()) = face(x, y, gap, e, m, lids, blush = blush)
    private fun blob(x: Float, y: Float, rx: Float, ry: Float, col: Int) = oval(ball(x, y, maxOf(rx, ry), col), x, y, rx, ry)
    private fun feet(col: Int, gap: Float, r: Float) { for (k in intArrayOf(-1, 1)) oval(fade(-r, 0f, light(col, .1f), shade(col, .1f)), k * gap + r * .3f, -r * .55f, r * 1.25f, r * .6f) }

    private fun guest(g: Guest, m: Mood) { when (g) {
        Guest.SNAIL -> {
            val skin = 0xFFF2CE9B.toInt(); val house = 0xFFE07A5F.toInt()
            shape(fade(-.7f, 0f, skin, shade(skin, .1f)), -1.25f, 0f, -1.0f, -.32f, -.4f, -.3f, .25f, -.32f, .3f, -.5f, .26f, -.8f, .35f, -1.0f, .9f, -1.1f, 1.12f, -.6f, .98f, -.2f, .95f, -.05f, .85f, 0f, .7f, 0f)
            blob(-.32f, -.78f, .74f, .72f, house); path.rewind(); for (i in 0..46) { val a = i * .30f + .5f; val r = .04f + i * .0125f; val x = -.32f + cos(a) * r; val y = -.76f + sin(a) * r; if (i == 0) path.moveTo(x, y) else path.lineTo(x, y) }; c.drawPath(path, line(light(house, .5f), .085f))
            for (k in 0..1) { c.drawLine(.52f + k * .26f, -.92f, .48f + k * .40f, -1.36f, line(skin, .075f)); dot(ball(.48f + k * .40f, -1.4f, .09f, PALETTE[1]), .48f + k * .40f, -1.4f, .085f) }
            blob(.66f, -.68f, .40f, .38f, skin); look(.70f, -.70f, .155f, .075f, m)
            // Ein Fensterchen: Im Schneckenhaus wohnt es sich gemütlich.
            dot(fill(CREAM), -.62f, -1.08f, .09f); dot(line(shade(house, .3f), .03f), -.62f, -1.08f, .09f)
        }
        Guest.ROBOT -> {
            val tin = 0xFFA9BED2.toInt()
            for (k in intArrayOf(-1, 1)) { rect(fill(shade(tin, .25f)), k * .28f - .1f, -.4f, k * .28f + .1f, -.1f, .05f); rect(fade(-.2f, 0f, PALETTE[0], shade(PALETTE[0], .2f)), k * .28f - .2f, -.17f, k * .28f + .24f, 0f, .09f) }
            rect(fade(-1.4f, -.3f, light(tin, .15f), shade(tin, .12f)), -.62f, -1.36f, .62f, -.32f, .22f); rect(fill(CREAM), -.38f, -1.08f, .38f, -.55f, .1f)
            c.save(); c.translate(-.14f, -.83f); heartPath(path, .13f); c.drawPath(path, fill(PALETTE[0])); c.restore(); for (i in 0..1) dot(fill(PALETTE[1 + i]), .2f, -.93f + i * .2f, .065f)
            rect(fill(shade(tin, .3f)), -.14f, -1.5f, .14f, -1.3f, .04f); c.drawLine(0f, -2.3f, 0f, -2.52f, line(shade(tin, .3f), .05f)); dot(ball(0f, -2.6f, .11f, AMBER), 0f, -2.6f, .11f)
            for (k in intArrayOf(-1, 1)) dot(ball(k * .72f, -1.88f, .14f, PALETTE[1]), k * .72f, -1.88f, .14f)
            rect(fade(-2.35f, -1.42f, light(tin, .3f), tin), -.72f, -2.35f, .72f, -1.42f, .26f); rect(fill(0xFFEFF7FB.toInt()), -.56f, -2.2f, .60f, -1.56f, .2f); look(.05f, -1.95f, .24f, .10f, m)
            for (k in intArrayOf(-1, 1)) dot(fill(shade(tin, .3f)), k * .5f, -.44f, .035f)
        }
        Guest.CLOUD -> {
            for ((i, q) in listOf(-.62f to .36f, -.22f to .56f, .30f to .52f, .70f to .34f).withIndex()) blob(q.first, -.72f - (i % 3) * .06f, q.second, q.second, 0xFFE3EFF9.toInt())
            rect(fade(-.9f, -.25f, 0xFFF4FAFF.toInt(), 0xFFC6DCEF.toInt()), -.98f, -.78f, 1.02f, -.26f, .26f); blob(.05f, -.82f, .60f, .54f, 0xFFF4FAFF.toInt()); look(.12f, -.78f, .22f, .098f, m)
            // Drei Tröpfchen wie Füsse.
            for (i in -1..1) { val x = i * .34f; shape(fill(0xFF8CC6EE.toInt()), x, -.2f, x + .08f, -.08f, x + .07f, 0f, x, 0f, x - .07f, 0f, x - .08f, -.08f, x, -.2f) }
        }
        Guest.DRAGON -> {
            val s = 0xFF5CC2A6.toInt(); val belly = 0xFFFBE3A6.toInt(); val spike = PALETTE[0]
            shape(fade(-.8f, 0f, s, shade(s, .15f)), -.3f, -.12f, -.8f, -.05f, -1.35f, -.1f, -1.5f, -.62f, -1.25f, -.42f, -.9f, -.55f, -.3f, -.75f); poly(fill(spike), soft(.05f), -1.42f, -.5f, -1.78f, -.72f, -1.42f, -.92f)
            for (k in intArrayOf(-1, 1)) c.withRotation(k * 8f) { shape(fade(-1.5f, -.8f, light(spike, .35f), light(spike, .15f)), k * .3f, -1.05f, k * .7f, -1.75f, k * 1.15f, -1.6f, k * 1.2f, -1.25f, k * 1.0f, -1.2f, k * .95f, -1.05f, k * .95f, -.92f, k * .8f, -1.0f, k * .6f, -.9f, k * .3f, -.8f) }
            feet(s, .28f, .2f); blob(0f, -.62f, .56f, .62f, s); oval(fade(-1f, -.1f, belly, shade(belly, .06f)), .08f, -.52f, .36f, .44f); for (i in 0..2) c.drawArc(-.18f, -.82f + i * .2f, .34f, -.62f + i * .2f, 25f, 130f, false, line(shade(belly, .14f), .025f))
            for (i in 0..2) poly(fill(spike), soft(.05f), -.42f + i * .22f, -2.05f - (i % 2) * .08f, -.30f + i * .22f, -2.42f - (i % 2) * .1f, -.16f + i * .22f, -2.08f)
            blob(.02f, -1.58f, .66f, .56f, s); blob(.30f, -1.36f, .46f, .30f, light(s, .16f)); look(.16f, -1.68f, .27f, .105f, m); for (k in 0..1) oval(fill(shade(s, .4f)), .28f + k * .2f, -1.46f, .025f, .035f)
        }
        Guest.PENGUIN -> {
            val s = 0xFF3D5080.toInt(); feet(0xFFF2A03D.toInt(), .26f, .2f); blob(0f, -.95f, .68f, .92f, s); oval(fade(-1.4f, -.1f, WHITE, 0xFFE7EDF6.toInt()), .08f, -.72f, .50f, .64f)
            for (k in intArrayOf(-1, 1)) oval(fill(WHITE), .10f + k * .20f, -1.34f, .27f, .30f); look(.10f, -1.38f, .22f, .098f, m)
            poly(fade(-1.32f, -1.12f, 0xFFFFC25C.toInt(), 0xFFF2A03D.toInt()), soft(.05f), -.02f, -1.28f, .22f, -1.28f, .10f, -1.12f)
            // Der Schal ist selbst gestrickt und viel zu lang.
            rect(fade(-1.05f, -.86f, PALETTE[0], shade(PALETTE[0], .1f)), -.58f, -1.04f, .62f, -.86f, .09f); c.withRotation(8f, -.4f, -.9f) { rect(fill(PALETTE[0]), -.52f, -.95f, -.32f, -.42f, .06f); for (i in 0..1) c.drawLine(-.52f, -.72f + i * .16f, -.32f, -.72f + i * .16f, line(CREAM, .05f)) }
        }
        Guest.TROLL -> {
            val s = 0xFF8FAE68.toInt(); val moss = 0xFF55803F.toInt(); feet(shade(s, .1f), .45f, .34f)
            shape(ball(0f, -1.6f, 1.6f, s), -.95f, -.2f, -1.25f, -1.1f, -1.0f, -2.2f, -.72f, -2.7f, -.45f, -3.2f, .5f, -3.2f, .76f, -2.7f, 1.05f, -2.2f, 1.25f, -1.1f, .95f, -.2f, .6f, -.02f, -.6f, -.02f, -.95f, -.2f)
            oval(fill(alpha(light(s, .35f), .7f)), .08f, -.95f, .62f, .62f); for (k in intArrayOf(-1, 1)) { oval(fill(s), k * .82f, -2.35f, .2f, .27f); oval(fill(shade(s, .16f)), k * .84f, -2.33f, .1f, .16f) }
            // Moos auf Kopf und Schultern, und oben wohnt ein Blümchen.
            for (i in 0..8) { val a = PI.toFloat() * (1.12f + i * .095f); blob(cos(a) * .74f, -2.52f + sin(a) * .5f, .2f, .17f, if (i % 2 == 0) moss else light(moss, .12f)) }; for (k in intArrayOf(-1, 1)) for (i in 0..2) blob(k * (.78f + i * .1f), -1.92f + i * .16f, .17f, .13f, if (i == 1) light(moss, .12f) else moss)
            c.drawLine(.28f, -3.02f, .36f, -3.36f, line(moss, .05f)); for (i in 0..4) dot(fill(PALETTE[6]), .36f + cos(i * PI2 / 5) * .11f, -3.42f + sin(i * PI2 / 5) * .11f, .085f); dot(fill(AMBER), .36f, -3.42f, .07f)
            blob(.14f, -2.12f, .2f, .15f, light(s, .16f)); look(.10f, -2.34f, .28f, .105f, m); for (i in 0..3) c.drawLine(-.4f + i * .3f, -.55f - (i % 2) * .2f, -.32f + i * .3f, -.62f - (i % 2) * .2f, line(alpha(moss, .5f), .04f))
        }
        Guest.HEN -> {
            val s = 0xFFFFF6E6.toInt(); val red = PALETTE[0]
            for (k in 0..1) { c.drawLine(-.14f + k * .3f, -.4f, -.14f + k * .3f, -.05f, line(0xFFF2A03D.toInt(), .07f)); for (i in -1..1) c.drawLine(-.14f + k * .3f, -.05f, -.12f + k * .3f + i * .11f, -.01f, line(0xFFF2A03D.toInt(), .055f)) }
            for (i in 0..2) c.withRotation(-38f + i * 22f, -.5f, -.8f) { shape(fade(-1.4f, -.8f, light(red, .25f + i * .1f), shade(s, .08f)), -.55f, -.75f, -.75f, -1.1f, -.68f, -1.45f, -.5f, -1.48f, -.32f, -1.4f, -.3f, -1f, -.4f, -.75f) }
            shape(ball(-.05f, -.75f, 1f, s), -.72f, -.85f, -.7f, -.25f, -.3f, -.2f, 0f, -.2f, .5f, -.2f, .68f, -.5f, .62f, -.95f, .6f, -1.25f, .66f, -1.72f, .22f, -1.72f, -.25f, -1.72f, -.1f, -1.2f, -.3f, -1.05f, -.45f, -.95f, -.6f, -1f, -.72f, -.85f)
            for (i in 0..2) dot(fill(red), .06f + i * .17f, -1.72f - (i % 2) * .08f, .115f); for (i in 0..2) c.drawArc(-.32f + i * .2f, -.62f, -.12f + i * .2f, -.46f, 10f, 160f, false, line(shade(s, .16f), .03f))
            look(.28f, -1.40f, .185f, .088f, m); poly(fill(0xFFF7B23F.toInt()), soft(.04f), .2f, -1.33f, .42f, -1.33f, .31f, -1.18f); for (k in 0..1) oval(fill(red), .26f + k * .11f, -1.02f, .06f, .09f)
        }
        Guest.STAR -> {
            path.rewind(); for (i in 0..9) { val a = i * PI2 / 10 - PI2 / 4; val r = if (i % 2 == 0) .92f else .56f; val x = cos(a) * r; val y = -.82f + sin(a) * r; if (i == 0) path.moveTo(x, y) else path.lineTo(x, y) }; path.close(); val star = Path(path)
            c.drawPath(star, fill(alpha(0xFFFFE9A0.toInt(), .35f)).apply { style = Paint.Style.FILL_AND_STROKE; strokeWidth = .22f; strokeJoin = Paint.Join.ROUND }); c.drawPath(star, fade(-1.7f, 0f, 0xFFFFE27A.toInt(), 0xFFF7B63F.toInt()).apply { pathEffect = soft(.22f) }); dot(fill(alpha(WHITE, .5f)), -.24f, -1.18f, .09f)
            look(.06f, -.84f, .2f, .092f, m)
        }
        Guest.OCTOPUS -> {
            val s = 0xFFEE9AB4.toInt()
            for (i in 0..5) { val x = -.62f + i * .25f; val k = if (i < 3) -1 else 1; path.rewind(); path.moveTo(x * .7f, -.6f); path.cubicTo(x * 1.1f, -.35f, x * 1.25f, -.05f, x * 1.3f + k * .16f, -.1f); c.drawPath(path, line(shade(s, .06f + (i % 2) * .08f), .2f)); dot(fill(light(s, .4f)), x * 1.16f, -.16f, .035f) }
            blob(0f, -1.12f, .74f, .74f, s); rect(fade(-1f, -.4f, s, shade(s, .1f)), -.56f, -.95f, .56f, -.38f, .28f); for ((x, y) in listOf(-.38f to -1.55f, -.14f to -1.7f, -.5f to -1.3f)) dot(fill(light(s, .35f)), x, y, .07f)
            look(.10f, -1.02f, .26f, .115f, m)
        }
        Guest.SHEEP -> {
            val wool = 0xFFFFF7EA.toInt(); val f = 0xFF5A4C68.toInt(); for (k in intArrayOf(-1, 1)) for (i in 0..1) rect(fill(shade(f, .1f)), k * .3f - .08f + i * .16f - .08f, -.4f, k * .3f + .08f + i * .16f - .08f, 0f, .06f)
            for (i in 0..10) { val a = i * PI2 / 11; blob(cos(a) * .56f, -.80f + sin(a) * .42f, .28f, .27f, if (i % 2 == 0) wool else shade(wool, .04f)) }; oval(fill(wool), 0f, -.8f, .6f, .46f)
            for (k in intArrayOf(-1, 1)) c.withRotation(k * 24f, .16f + k * .42f, -1.4f) { oval(fill(f), .16f + k * .52f, -1.4f, .2f, .10f); oval(fill(light(f, .3f)), .16f + k * .52f, -1.39f, .11f, .05f) }
            blob(.16f, -1.32f, .44f, .46f, mix(f, CREAM, .80f)); for (i in 0..4) blob(-.18f + i * .17f, -1.74f - (1 - abs(i - 2) / 2f) * .08f, .16f, .15f, wool); look(.2f, -1.36f, .19f, .09f, m)
        }
        Guest.HEDGEHOG -> {
            val spine = 0xFF8A5E44.toInt(); val f = 0xFFF5D6B0.toInt(); feet(f, .24f, .15f)
            for (r in 0..1) for (i in 0..9) { val a = PI.toFloat() * (.80f + i * .105f); val x = -.1f + cos(a) * (.66f - r * .14f); val y = -.72f + sin(a) * (.66f - r * .14f); c.withRotation(Math.toDegrees(a.toDouble()).toFloat() + 90, x, y) { poly(fill(if (r == 0) shade(spine, .1f) else light(spine, .12f)), soft(.05f), x - .13f, y + .16f, x, y - .2f, x + .13f, y + .16f) } }
            blob(-.08f, -.66f, .62f, .62f, spine); blob(.14f, -.6f, .5f, .5f, f); for (k in intArrayOf(-1, 1)) dot(fill(shade(f, .1f)), .16f + k * .36f, -1.0f, .1f)
            look(.2f, -.68f, .185f, .088f, m); dot(ball(.24f, -.56f, .08f, PLUM), .24f, -.55f, .075f)
            // Ein Apfel, den er immer dabeihat.
            dot(ball(-.52f, -1.2f, .15f, PALETTE[0]), -.52f, -1.22f, .15f); c.drawLine(-.52f, -1.36f, -.49f, -1.44f, line(spine, .035f)); oval(fill(PALETTE[2]), -.43f, -1.42f, .07f, .035f)
        }
        Guest.MUDDLE -> muddle(m)
    } }

    /** Der Kuddelmuddel ist ein Knäuel aus lauter Resten: drei Sorten Wolle, zwei verschiedene Socken, ein Knopf und eine Feder im Schopf. */
    private fun muddle(m: Mood) {
        val col = intArrayOf(0xFF7C6FD6.toInt(), 0xFF46B6B0.toInt(), 0xFFF3A65A.toInt())
        for (k in 0..1) { val x = if (k == 0) -.32f else .36f; val s = if (k == 0) PALETTE[0] else PALETTE[2]; rect(fill(CREAM), x - .11f, -.5f, x + .11f, -.1f, .06f); for (i in 0..1) c.drawLine(x - .1f, -.38f + i * .12f, x + .1f, -.38f + i * .12f, line(s, .06f)); oval(fade(-.2f, 0f, light(s, .1f), shade(s, .1f)), x + .06f, -.1f, .23f, .12f) }
        for (i in 0..12) { val a = i * PI2 / 13; blob(cos(a) * .74f, -1.22f + sin(a) * .70f, .27f, .26f, col[i % 3]) }
        blob(0f, -1.22f, .84f, .78f, col[0]); val ball = Path().apply { addOval(-.86f, -2.0f, .86f, -.44f, Path.Direction.CW) }
        c.withClip(ball) { for (i in 0..6) { val q = line(alpha(if (i % 3 == 0) light(col[0], .35f) else col[i % 3], .85f), .075f); c.drawArc(-1.0f + i * .1f, -2.3f + i * .22f, 1.1f - i * .06f, -1.0f + i * .24f, 20f + i * 9, 140f, false, q) } }
        for (i in 0..4) { path.rewind(); val x = -.4f + i * .2f; path.moveTo(x, -1.92f); path.cubicTo(x - .22f, -2.2f, x + .22f, -2.35f, x + (i - 2) * .14f, -2.55f - (i % 2) * .14f); c.drawPath(path, line(col[i % 3], .09f)) }
        c.withRotation(24f, .3f, -2.1f) { shape(fade(-2.75f, -2.1f, PALETTE[6], light(PALETTE[6], .4f)), .3f, -2.05f, .12f, -2.4f, .2f, -2.75f, .34f, -2.85f, .5f, -2.65f, .46f, -2.3f, .3f, -2.05f); c.drawLine(.3f, -2.05f, .33f, -2.7f, line(CREAM, .025f)) }
        oval(fill(mix(col[0], CREAM, .92f)), .08f, -1.24f, .56f, .46f); look(.10f, -1.34f, .25f, .118f, m)
        dot(ball(-.62f, -.92f, .14f, AMBER), -.62f, -.92f, .14f); for (i in 0..1) dot(fill(shade(AMBER, .5f)), -.66f + i * .08f, -.92f, .022f)
    }

    private fun pet(q: Pet, m: Mood, shut: Boolean) {
        lids = shut
        when (q) {
            Pet.NONE -> Unit
            Pet.CAT -> { val s = 0xFFF0A85C.toInt(); path.rewind(); path.moveTo(-.3f, -.12f); path.cubicTo(-.85f, -.1f, -.62f, -.6f, -.78f, -.8f); c.drawPath(path, line(s, .13f)); dot(fill(CREAM), -.78f, -.8f, .075f); blob(-.04f, -.32f, .36f, .34f, s); oval(fill(light(s, .55f)), .04f, -.24f, .2f, .22f); for (k in intArrayOf(-1, 1)) oval(fill(CREAM), .02f + k * .16f, -.045f, .12f, .06f)
                for (k in intArrayOf(-1, 1)) { poly(fill(s), soft(.05f), .06f + k * .12f, -1.02f, .06f + k * .42f, -1.34f, .06f + k * .44f, -.86f); poly(fill(0xFFF6B7B0.toInt()), soft(.03f), .06f + k * .2f, -1.04f, .06f + k * .37f, -1.22f, .06f + k * .38f, -.94f) }
                blob(.06f, -.80f, .46f, .38f, s); for (i in -1..1) c.drawLine(.06f + i * .11f, -1.13f, .06f + i * .09f, -1.0f, line(shade(s, .22f), .05f)); oval(fill(light(s, .6f)), .1f, -.66f, .2f, .13f); look(.1f, -.82f, .19f, .078f, m); for (k in intArrayOf(-1, 1)) for (i in 0..1) c.drawLine(.1f + k * .3f, -.68f + i * .06f, .1f + k * .5f, -.71f + i * .12f, line(alpha(PLUM, .5f), .016f)) }
            Pet.FROG -> { val s = 0xFF7CC36A.toInt(); for (k in intArrayOf(-1, 1)) { oval(fill(shade(s, .1f)), k * .36f, -.16f, .2f, .16f); oval(fill(s), k * .4f, -.04f, .2f, .05f) }; blob(0f, -.36f, .44f, .36f, s); oval(fill(light(s, .6f)), .03f, -.24f, .28f, .22f); for (k in intArrayOf(-1, 1)) blob(.04f + k * .22f, -.78f, .19f, .19f, s); blob(.04f, -.62f, .44f, .25f, s)
                for (k in intArrayOf(-1, 1)) dot(fill(WHITE), .06f + k * .22f, -.79f, .135f); face(.06f, -.78f, .22f, .092f, m, lids, .25f) }
            Pet.TURTLE -> { val s = 0xFFA9CF74.toInt(); val sh = 0xFF4E9A86.toInt(); for (k in 0..1) rect(fill(shade(s, .08f)), -.52f + k * .55f, -.22f, -.28f + k * .55f, 0f, .09f); poly(fill(s), soft(.05f), -.7f, -.2f, -.92f, -.1f, -.7f, -.08f)
                path.rewind(); path.moveTo(-.76f, -.18f); path.cubicTo(-.74f, -1.0f, .36f, -1.0f, .38f, -.18f); path.close(); val dome = Path(path); c.drawPath(dome, fade(-.8f, -.1f, light(sh, .22f), shade(sh, .12f))); c.withClip(dome) { for (i in 0..2) { dot(fill(light(sh, .35f)), -.52f + i * .33f, -.42f - (i % 2) * .16f, .125f) }; for (i in 0..3) dot(fill(alpha(light(sh, .5f), .6f)), -.66f + i * .3f, -.2f, .06f) }; rect(fill(light(sh, .5f)), -.8f, -.22f, .42f, -.12f, .05f); blob(.6f, -.56f, .30f, .30f, s); look(.65f, -.57f, .125f, .062f, m) }
            Pet.BIRD -> { val s = 0xFF6BB6EC.toInt(); for (i in 0..1) c.withRotation(-14f + i * 20f, -.3f, -.5f) { shape(fill(shade(s, .12f + i * .08f)), -.25f, -.55f, -.5f, -.65f, -.8f, -.6f, -.88f, -.5f, -.75f, -.4f, -.5f, -.35f, -.25f, -.42f) }; for (k in 0..1) c.drawLine(-.02f + k * .16f, -.2f, k * .16f, -.02f, line(0xFFF2A03D.toInt(), .045f)); blob(.04f, -.58f, .44f, .43f, s); oval(fill(CREAM), .14f, -.46f, .28f, .27f); for (i in 0..2) c.drawLine(.0f + i * .06f, -.98f, -.08f + i * .1f, -1.16f - (i % 2) * .05f, line(shade(s, .1f), .06f))
                look(.18f, -.68f, .16f, .07f, m); poly(fill(0xFFF7B23F.toInt()), soft(.03f), .14f, -.62f, .32f, -.62f, .23f, -.50f); shape(fill(shade(s, .2f)), -.2f, -.66f, -.42f, -.6f, -.4f, -.3f, -.18f, -.28f, -.04f, -.34f, -.04f, -.56f, -.2f, -.66f) }
            Pet.RABBIT -> { val s = 0xFFD9C3B4.toInt(); dot(fill(WHITE), -.4f, -.22f, .13f); for (k in intArrayOf(-1, 1)) c.withRotation(k * 9f, .06f + k * .16f, -.95f) { oval(fill(s), .06f + k * .16f, -1.26f, .12f, .38f); oval(fill(0xFFF4BDB8.toInt()), .07f + k * .16f, -1.24f, .06f, .27f) }; blob(0f, -.3f, .33f, .32f, s); oval(fill(CREAM), .05f, -.24f, .19f, .2f); for (k in intArrayOf(-1, 1)) oval(fill(light(s, .2f)), .04f + k * .17f, -.045f, .15f, .06f); blob(.06f, -.74f, .39f, .35f, s); oval(fill(CREAM), .1f, -.62f, .17f, .12f); look(.1f, -.77f, .165f, .074f, m); dot(fill(0xFFE88F8F.toInt()), .1f, -.68f, .035f) }
            Pet.BEETLE -> { val s = PALETTE[0]; for (i in 0..2) c.drawLine(-.3f + i * .22f, -.15f, -.36f + i * .24f, -.01f, line(PLUM, .05f)); for (k in 0..1) { path.rewind(); path.moveTo(.42f + k * .12f, -.72f); path.quadTo(.46f + k * .16f, -.95f, .54f + k * .2f, -1.0f); c.drawPath(path, line(PLUM, .035f)); dot(fill(PLUM), .54f + k * .2f, -1.0f, .045f) }; blob(.42f, -.46f, .32f, .31f, 0xFF5A4C68.toInt()); path.rewind(); path.moveTo(-.68f, -.14f); path.cubicTo(-.72f, -.98f, .3f, -1.0f, .28f, -.14f); path.close(); val dome = Path(path); c.drawPath(dome, fade(-.8f, -.1f, light(s, .2f), shade(s, .1f))); c.withClip(dome) { for ((x, y) in listOf(-.44f to -.34f, -.14f to -.56f, .06f to -.28f, -.3f to -.7f)) dot(fill(PLUM), x, y, .085f); c.drawLine(-.18f, -.9f, -.24f, -.1f, line(alpha(PLUM, .5f), .025f)) }; oval(fill(0xFFF7DDC0.toInt()), .48f, -.45f, .24f, .22f); look(.5f, -.49f, .115f, .06f, m) }
            Pet.SQUIRREL -> { val s = 0xFFC9724A.toInt(); shape(fade(-1.35f, 0f, light(s, .22f), s), -.2f, -.08f, -.75f, -.02f, -.95f, -.5f, -.8f, -.85f, -.98f, -1.3f, -.4f, -1.5f, -.28f, -1.12f, -.25f, -.9f, -.55f, -.95f, -.5f, -.72f, -.45f, -.5f, -.2f, -.5f, -.12f, -.3f); blob(.04f, -.32f, .32f, .33f, s); oval(fill(CREAM), .1f, -.26f, .19f, .23f); for (k in intArrayOf(-1, 1)) { oval(fill(shade(s, .1f)), .06f + k * .16f, -.04f, .14f, .055f); poly(fill(s), soft(.04f), .1f + k * .14f, -1.0f, .1f + k * .32f, -1.28f, .1f + k * .36f, -.92f) }
                blob(.1f, -.78f, .37f, .33f, s); oval(fill(CREAM), .15f, -.68f, .2f, .14f); look(.14f, -.81f, .155f, .072f, m); dot(ball(.36f, -.32f, .11f, 0xFFB98A4E.toInt()), .36f, -.32f, .11f); rect(fill(0xFF7A5232.toInt()), .26f, -.46f, .46f, -.38f, .04f) }
            Pet.MOUSE -> { val s = 0xFFB9B6CC.toInt(); path.rewind(); path.moveTo(-.25f, -.1f); path.cubicTo(-.7f, 0f, -.6f, -.4f, -.9f, -.35f); c.drawPath(path, line(0xFFF0AFAF.toInt(), .05f)); for (k in intArrayOf(-1, 1)) { dot(ball(.06f + k * .32f, -.92f, .24f, s), .06f + k * .32f, -.92f, .23f); dot(fill(0xFFF4BDB8.toInt()), .06f + k * .32f, -.91f, .14f) }; blob(-.02f, -.26f, .28f, .27f, s); oval(fill(CREAM), .04f, -.2f, .16f, .17f); for (k in intArrayOf(-1, 1)) oval(fill(0xFFF0AFAF.toInt()), .02f + k * .13f, -.03f, .1f, .04f); blob(.06f, -.62f, .35f, .31f, s); look(.1f, -.65f, .15f, .072f, m); dot(fill(0xFFE88F8F.toInt()), .11f, -.555f, .042f) }
        }
    }
}
