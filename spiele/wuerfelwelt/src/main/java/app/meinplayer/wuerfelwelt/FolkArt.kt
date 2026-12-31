package app.meinplayer.wuerfelwelt

import android.graphics.Path
import androidx.core.graphics.withRotation
import app.meinplayer.spiel.AMBER
import app.meinplayer.spiel.Brush
import app.meinplayer.spiel.Sprite
import app.meinplayer.spiel.WHITE
import app.meinplayer.spiel.alpha
import app.meinplayer.spiel.light
import app.meinplayer.spiel.shade
import kotlin.math.cos
import kotlin.math.sin

/** Malt alle, die auf der Insel leben: rund, weich und nie eckig, damit man sie sofort von Gebautem unterscheidet. Ein Mass ist eine Würfelbreite, der Nullpunkt liegt zwischen den Füssen. */
class FolkArt(val u: Float) : Brush() {
    private fun unit(w: Float, h: Float, ox: Float, oy: Float, draw: () -> Unit) = sprite(w * u, h * u, ox * u, oy * u) { c.scale(u, u); draw() }
    private fun arc(x: Float, y: Float, r: Float, from: Float, sweep: Float, col: Int, w: Float) = c.drawArc(x - r, y - r, x + r, y + r, from, sweep, false, line(col, w))
    private fun eyes(y: Float, wide: Float, r: Float, pose: Pose, x: Float = 0f, cheeks: Int = 0xFFF08C8C.toInt()) { for (k in intArrayOf(-1, 1)) { val e = x + k * wide
        when (pose) { Pose.SIT -> { oval(fill(PLUM), e, y, r * .86f, r); dot(fill(WHITE), e + r * .26f, y - r * .36f, r * .38f); dot(fill(alpha(WHITE, .7f)), e - r * .28f, y + r * .42f, r * .16f) }; Pose.GLAD -> arc(e, y + r * .35f, r * .85f, 200f, 140f, PLUM, r * .42f); else -> arc(e, y - r * .3f, r * .85f, 25f, 130f, PLUM, r * .38f) }
        oval(fill(alpha(cheeks, .55f)), x + k * wide * 1.75f, y + r * 1.35f, r * .8f, r * .5f) } }
    private fun smile(x: Float, y: Float, r: Float, pose: Pose) { if (pose == Pose.GLAD) { path.rewind(); path.moveTo(x - r, y); path.quadTo(x, y + r * .3f, x + r, y); path.quadTo(x + r * .7f, y + r * 1.5f, x, y + r * 1.5f); path.quadTo(x - r * .7f, y + r * 1.5f, x - r, y); path.close(); c.drawPath(path, fill(0xFF8A3A4A.toInt())); oval(fill(0xFFF48A8E.toInt()), x, y + r * 1.12f, r * .48f, r * .30f) } else arc(x, y - r * .4f, r * .85f, 35f, 110f, PLUM, r * .34f) }

    /** Ein Wolli: eine Fellkugel mit Ohren. [look] zählt vier Ohrformen mal sechs Farben. */
    fun wolli(look: Int, pose: Pose): Sprite { val col = FUR[look % 6]; val ears = look / 6 % 4; val flat = if (pose == Pose.SLEEP) .84f else 1f
        return unit(1.0f, 1.12f, .50f, 1.02f) { val r = .30f; val y = -.05f - r * flat
            for (k in intArrayOf(-1, 1)) { oval(fill(shade(col, .34f)), k * .13f, -.040f, .095f, .055f); oval(fill(shade(col, .14f)), k * .13f, -.050f, .085f, .048f) }
            when (ears) {
                0 -> for (k in intArrayOf(-1, 1)) { dot(fill(shade(col, .16f)), k * .20f, y - .25f * flat, .115f); dot(fill(light(0xFFF4A9A4.toInt(), .15f)), k * .20f, y - .245f * flat, .065f) }
                1 -> for (k in intArrayOf(-1, 1)) c.withRotation(k * 12f, k * .11f, y - .2f * flat) { oval(fill(shade(col, .16f)), k * .13f, y - .39f * flat, .075f, .20f); oval(fill(light(0xFFF4A9A4.toInt(), .15f)), k * .13f, y - .37f * flat, .038f, .14f) }
                2 -> for (k in intArrayOf(-1, 1)) c.withRotation(k * -28f, k * .25f, y - .14f) { oval(fill(shade(col, .24f)), k * .31f, y + .02f, .085f, .185f) }
                else -> { c.drawPath(Path().apply { moveTo(-.015f, y - .27f * flat); cubicTo(-.04f, y - .40f, -.13f, y - .42f, -.10f, y - .50f * flat) }, line(shade(col, .28f), .035f)); dot(ball(-.10f, y - .50f * flat, .070f, light(col, .25f)), -.10f, y - .50f * flat, .070f) }
            }
            // Das Fell: ein Kranz aus Bäuschchen, darüber die weiche Kugel.
            for (i in 0 until 18) { val a = i * 6.2832f / 18; dot(fill(shade(col, .10f + .10f * maxOf(0f, sin(a)))), cos(a) * r * .97f, y + sin(a) * r * .97f * flat, .066f) }
            oval(ball(0f, y, r * 1.02f, col), 0f, y, r * 1.02f, r * 1.02f * flat); oval(fill(alpha(light(col, .55f), .70f)), 0f, y + .11f * flat, .185f, .145f * flat)
            for ((a, l) in listOf(-2.4f to .045f, -1.9f to .05f, -.7f to .045f)) { val x0 = cos(a) * r * .72f; val y0 = y + sin(a) * r * .72f; c.drawLine(x0, y0, x0 + cos(a + .5f) * l, y0 + sin(a + .5f) * l, line(alpha(WHITE, .55f), .020f)) }
            eyes(y - .015f, .115f, .062f, pose); smile(0f, y + .085f, .038f, pose) } }

    /** Mumpel, das Murmeltier. Es schaut aus seinem Loch, bringt Würfel mit dem Karren, zeigt auf etwas oder schläft. */
    fun mumpel(act: MumpelAct): Sprite = unit(1.7f, 1.45f, .85f, 1.30f) { val fur = 0xFFB98A62.toInt(); val dark = shade(fur, .20f); val pose = if (act == MumpelAct.SLEEP) Pose.SLEEP else if (act == MumpelAct.BRING) Pose.GLAD else Pose.SIT; val dug = act == MumpelAct.PEEK; val low = if (dug) .20f else 0f
        if (act == MumpelAct.BRING) cart()
        if (dug) oval(fill(shade(0xFFBE8B67.toInt(), .45f)), 0f, -.05f, .42f, .13f)
        val body = { if (!dug) { oval(fill(dark), .30f, -.12f, .16f, .075f); for (k in intArrayOf(-1, 1)) { oval(fill(shade(fur, .34f)), k * .17f, -.045f, .125f, .060f); oval(fill(dark), k * .17f, -.055f, .115f, .052f) } }
            shape(ball(0f, -.42f + low, .46f, fur), 0f, -.88f + low, .30f, -.88f + low, .38f, -.52f + low, .36f, -.30f + low, .34f, -.06f + low, .18f, -.03f + low, 0f, -.03f + low, -.18f, -.03f + low, -.34f, -.06f + low, -.36f, -.30f + low, -.38f, -.52f + low, -.30f, -.88f + low, 0f, -.88f + low)
            oval(fill(light(fur, .48f)), 0f, -.24f + low, .215f, .20f) }
        c.save(); if (dug) c.clipRect(-1f, -2f, 1f, -.04f); body()
        for (k in intArrayOf(-1, 1)) { dot(fill(dark), k * .25f, -.84f + low, .085f); dot(fill(light(0xFFF4A9A4.toInt(), .10f)), k * .25f, -.835f + low, .046f) }
        // Halstuch
        path.rewind(); path.moveTo(-.31f, -.50f + low); path.quadTo(0f, -.36f + low, .31f, -.50f + low); path.quadTo(.33f, -.42f + low, .29f, -.40f + low); path.quadTo(0f, -.27f + low, -.29f, -.40f + low); path.quadTo(-.33f, -.42f + low, -.31f, -.50f + low); path.close(); c.drawPath(path, fill(AMBER)); poly(fill(shade(AMBER, .10f)), soft(.03f), -.07f, -.38f + low, .11f, -.38f + low, .05f, -.20f + low)
        oval(fill(light(fur, .52f)), 0f, -.60f + low, .155f, .105f); eyes(-.71f + low, .145f, .062f, pose)
        rect(fill(WHITE), -.034f, -.575f + low, -.002f, -.515f + low, .012f); rect(fill(WHITE), .002f, -.575f + low, .034f, -.515f + low, .012f); arc(-.042f, -.60f + low, .042f, 20f, 140f, PLUM, .018f); arc(.042f, -.60f + low, .042f, 20f, 140f, PLUM, .018f); oval(fill(PLUM), 0f, -.655f + low, .046f, .032f)
        val hand = fill(dark); when (act) { MumpelAct.POINT -> { c.drawLine(.27f, -.36f, .56f, -.58f, line(dark, .105f)); c.drawLine(-.27f, -.34f, -.20f, -.20f, line(dark, .105f)) }; MumpelAct.BRING -> { c.drawLine(-.27f, -.36f, -.42f, -.30f, line(dark, .105f)); c.drawLine(.27f, -.36f, .22f, -.20f, line(dark, .105f)) }; MumpelAct.PEEK -> for (k in intArrayOf(-1, 1)) oval(hand, k * .24f, -.09f, .075f, .055f); else -> for (k in intArrayOf(-1, 1)) c.drawLine(k * .28f, -.35f, k * .17f, -.22f, line(dark, .105f)) }
        c.restore()
        if (dug) for ((x, r) in listOf(-.40f to .085f, -.27f to .11f, -.09f to .10f, .10f to .115f, .28f to .10f, .42f to .075f)) { dot(fill(shade(0xFFBE8B67.toInt(), .22f)), x, -.005f, r); dot(fill(light(0xFFBE8B67.toInt(), .08f)), x, -.020f, r * .92f) }
        if (act == MumpelAct.SLEEP) { path.rewind(); path.moveTo(-.44f, -.02f); path.quadTo(-.46f, -.38f, -.30f, -.42f); path.quadTo(0f, -.33f, .30f, -.42f); path.quadTo(.46f, -.38f, .44f, -.02f); path.quadTo(0f, .06f, -.44f, -.02f); path.close(); c.drawPath(path, fade(-.42f, .03f, 0xFF9474D4.toInt(), shade(0xFF9474D4.toInt(), .2f))); for ((x, y) in listOf(-.24f to -.24f, .02f to -.14f, .25f to -.26f)) dot(fill(alpha(0xFFFFE9A8.toInt(), .9f)), x, y, .035f) } }
    private fun cart() { val w = 0xFFD89B5C.toInt(); c.drawLine(-.42f, -.30f, -.52f, -.28f, line(shade(w, .35f), .05f)); for ((x, y, col) in listOf(Triple(-.72f, -.40f, 0xFFB4B3C8.toInt()), Triple(-.56f, -.42f, 0xFFEB6352.toInt()), Triple(-.64f, -.52f, 0xFFFBCB55.toInt()))) rect(fill(col), x - .075f, y - .075f, x + .075f, y + .075f, .030f); rect(fill(shade(w, .22f)), -.83f, -.36f, -.47f, -.12f, .05f); rect(fill(w), -.82f, -.37f, -.48f, -.15f, .05f); dot(fill(PLUM), -.65f, -.09f, .085f); dot(fill(AMBER), -.65f, -.09f, .045f) }

    /** Glimma, die Feuersalamanderin mit den Ofenhandschuhen. [pose] GLAD heisst: Sie holt etwas aus dem Ofen. */
    fun glimma(pose: Pose): Sprite = unit(1.6f, 1.45f, .80f, 1.30f) { val skin = 0xFF4A4468.toInt(); val spot = 0xFFFFC83E.toInt(); val up = pose == Pose.GLAD
        c.drawPath(Path().apply { moveTo(.20f, -.12f); cubicTo(.52f, -.02f, .74f, -.16f, .64f, -.38f); cubicTo(.60f, -.47f, .50f, -.42f, .54f, -.34f) }, line(skin, .13f)); dot(fill(spot), .60f, -.20f, .040f)
        for (k in intArrayOf(-1, 1)) { oval(fill(shade(skin, .25f)), k * .16f, -.045f, .12f, .056f); oval(fill(light(skin, .10f)), k * .16f, -.055f, .11f, .048f) }
        shape(ball(0f, -.36f, .44f, skin), 0f, -.62f, .24f, -.60f, .33f, -.40f, .33f, -.24f, .33f, -.06f, .18f, -.03f, 0f, -.03f, -.18f, -.03f, -.33f, -.06f, -.33f, -.24f, -.33f, -.40f, -.24f, -.60f, 0f, -.62f); oval(fill(0xFFFFE2A0.toInt()), 0f, -.24f, .18f, .175f)
        shape(ball(0f, -.80f, .42f, skin), 0f, -1.12f, .30f, -1.12f, .42f, -.92f, .42f, -.76f, .42f, -.58f, .24f, -.50f, 0f, -.50f, -.24f, -.50f, -.42f, -.58f, -.42f, -.76f, -.42f, -.92f, -.30f, -1.12f, 0f, -1.12f)
        for ((x, y, r) in listOf(Triple(-.24f, -.98f, .070f), Triple(-.10f, -1.05f, .045f), Triple(.22f, -1.00f, .080f), Triple(.05f, -.99f, .034f), Triple(-.27f, -.32f, .045f), Triple(.28f, -.36f, .050f))) oval(fill(spot), x, y, r * 1.1f, r * .85f)
        oval(fill(alpha(0xFFFFE2A0.toInt(), .95f)), 0f, -.63f, .25f, .10f); for (k in intArrayOf(-1, 1)) dot(fill(WHITE), k * .17f, -.80f, .092f); eyes(-.80f, .17f, .068f, pose); smile(0f, -.645f, .055f, if (pose == Pose.SLEEP) Pose.SIT else Pose.GLAD)
        for (k in intArrayOf(-1, 1)) { val x = k * if (up) .42f else .40f; val y = if (up) -.62f else -.26f; c.drawLine(k * .28f, -.42f, x, y, line(skin, .10f)); rect(fill(shade(0xFFEB6352.toInt(), .20f)), x - .095f, y - .085f, x + .095f, y + .125f, .085f); rect(fill(0xFFEB6352.toInt()), x - .09f, y - .10f, x + .09f, y + .10f, .085f); rect(fill(WHITE), x - .095f, y + .07f, x + .095f, y + .125f, .025f) } }

    fun shadow() = unit(.9f, .5f, .45f, .25f) { oval(fill(alpha(0xFF2A2350.toInt(), .12f)), 0f, 0f, .36f, .17f); oval(fill(alpha(0xFF2A2350.toInt(), .16f)), 0f, 0f, .28f, .12f) }
    fun snooze() = unit(.5f, .4f, .25f, .2f) { for ((x, y, r) in listOf(Triple(-.12f, .08f, .06f), Triple(.08f, -.06f, .09f))) { path.rewind(); path.moveTo(x - r, y - r); path.lineTo(x + r, y - r); path.lineTo(x - r, y + r); path.lineTo(x + r, y + r); c.drawPath(path, line(alpha(WHITE, .9f), .035f)) } }

    private companion object { const val PLUM = 0xFF3A2742.toInt(); val FUR = intArrayOf(0xFFFFE7C7.toInt(), 0xFFFFB9A0.toInt(), 0xFFA9E3CF.toInt(), 0xFFB5CEF7.toInt(), 0xFFD9BDF2.toInt(), 0xFFFFDB82.toInt()) }
}
