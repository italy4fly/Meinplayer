package app.meinplayer.inselretter

import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Shader
import androidx.core.graphics.withClip
import androidx.core.graphics.withRotation
import androidx.core.graphics.withTranslation
import app.meinplayer.spiel.AMBER
import app.meinplayer.spiel.Brush
import app.meinplayer.spiel.CREAM
import app.meinplayer.spiel.PALETTE
import app.meinplayer.spiel.Sprite
import app.meinplayer.spiel.WHITE
import app.meinplayer.spiel.alpha
import app.meinplayer.spiel.light
import app.meinplayer.spiel.shade
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/** Wie jemand gerade schaut. */
enum class Mood { WAIT, HAPPY, SLEEP, THINK }
/** Von wo man den Wagen sieht. Nach links ist er das gespiegelte Bild von rechts. */
enum class View { SIDE, FRONT, BACK }

/** Malt die Tiere und die vier vom Inselboot mit ihren Wagen. Ein Mass ist eine Feldbreite, der Nullpunkt liegt am Boden. */
class CrewArt(val u: Float) : Brush() {
    private fun unit(w: Float, h: Float, ox: Float, oy: Float, draw: () -> Unit) = sprite(w * u, h * u, ox * u, oy * u) { c.scale(u, u); draw() }
    private fun gloss(x: Float, y: Float, rx: Float, ry: Float) = oval(fill(alpha(WHITE, .35f)), x, y, rx, ry)
    private fun arc(x: Float, y: Float, r: Float, from: Float, sweep: Float, col: Int, w: Float) = c.drawArc(x - r, y - r, x + r, y + r, from, sweep, false, line(col, w))
    private fun fur(col: Int) = shade(col, .22f)

    /** Augen, Backen und Mund. Alle Tiere haben dieselben freundlichen Augen, darum gehören sie zusammen. */
    private fun face(x: Float, y: Float, wide: Float, r: Float, mood: Mood, mouth: Float, cheeks: Int = 0xFFF39A93.toInt(), look: Float = 0f) {
        for (k in intArrayOf(-1, 1)) { val e = x + k * wide * (1 - .18f * abs(look)) + look * wide * .5f
            when (mood) {
                Mood.HAPPY -> arc(e, y + r * .4f, r * .85f, 200f, 140f, PLUM, r * .42f); Mood.SLEEP -> arc(e, y - r * .3f, r * .85f, 25f, 130f, PLUM, r * .38f)
                else -> { val up = if (mood == Mood.THINK) -r * .22f else 0f; oval(fill(PLUM), e, y, r * .84f, r); dot(fill(WHITE), e + r * (.28f + look * .15f), y - r * .36f + up, r * .36f); dot(fill(alpha(WHITE, .75f)), e - r * .28f, y + r * .42f, r * .16f) }
            }
            if (cheeks != 0) oval(fill(alpha(cheeks, .55f)), x + k * wide * 1.62f + look * wide * .3f, y + r * 1.5f, r * .85f, r * .55f) }
        if (mouth <= 0f) return
        val m = y + mouth; val mx = x + look * wide * .7f
        if (mood == Mood.HAPPY) { path.rewind(); path.moveTo(mx - r * .85f, m - r * .1f); path.quadTo(mx, m + r * .1f, mx + r * .85f, m - r * .1f); path.quadTo(mx + r * .6f, m + r * 1.25f, mx, m + r * 1.25f); path.quadTo(mx - r * .6f, m + r * 1.25f, mx - r * .85f, m - r * .1f); c.drawPath(path, fill(0xFF8A3A4A.toInt())); oval(fill(0xFFF48A8E.toInt()), mx, m + r * .92f, r * .42f, r * .28f) }
        else if (mood == Mood.THINK) dot(fill(PLUM), mx + r * .1f, m + r * .25f, r * .22f)
        else { arc(mx - r * .38f, m, r * .38f, 10f, 160f, PLUM, r * .24f); arc(mx + r * .38f, m, r * .38f, 10f, 160f, PLUM, r * .24f) }
    }

    // --- Wer Hilfe braucht ---

    fun beast(b: Beast, mood: Mood): Sprite = unit(1.2f, 1.25f, .6f, 1.1f) { oval(fill(alpha(0xFF2A4A3A.toInt(), .20f)), .02f, .0f, .27f, .075f); when (b) { Beast.LAMB -> lamb(mood); Beast.DUCK -> duck(mood); Beast.RABBIT -> rabbit(mood); Beast.TURTLE -> turtle(mood); Beast.PIG -> pig(mood); Beast.HEDGEHOG -> hedgehog(mood); Beast.FROG -> frog(mood); Beast.KITTEN -> kitten(mood); Beast.FOX -> fox(mood); Beast.MOUSE -> mouse(mood); Beast.CALF -> calf(mood); Beast.SEAL -> seal(mood) } }
    /** Der sitzende Körper mit Bauch und Pfoten. */
    private fun body(col: Int, belly: Int, w: Float = .20f, paw: Int = light(col, .12f)) {
        oval(fill(fur(col)), 0f, -.155f, w + .015f, .185f); oval(fade(-.35f, .02f, light(col, .10f), shade(col, .06f)), 0f, -.16f, w, .175f); oval(fill(belly), 0f, -.12f, w * .62f, .12f)
        for (k in intArrayOf(-1, 1)) { oval(fill(fur(col)), k * w * .58f, -.018f, .085f, .048f); oval(fill(paw), k * w * .58f, -.024f, .078f, .042f); oval(fill(shade(col, .10f)), k * w * .74f, -.19f, .048f, .085f) }
    }
    private fun head(col: Int, x: Float, y: Float, rx: Float, ry: Float) { oval(fill(fur(col)), x, y + .012f, rx + .012f, ry + .010f); fill(WHITE); p.shader = RadialGradient(x - rx * .35f, y - ry * .5f, rx * 1.9f, intArrayOf(light(col, .22f), col, shade(col, .14f)), floatArrayOf(0f, .5f, 1f), Shader.TileMode.CLAMP); c.drawOval(x - rx, y - ry, x + rx, y + ry, p) }
    private fun nose(y: Float, col: Int = 0xFF5A3A48.toInt(), w: Float = .030f, x: Float = 0f) { path.rewind(); path.moveTo(x - w, y - w * .55f); path.quadTo(x, y - w * .95f, x + w, y - w * .55f); path.quadTo(x + w * .55f, y + w * .7f, x, y + w * .75f); path.quadTo(x - w * .55f, y + w * .7f, x - w, y - w * .55f); c.drawPath(path, fill(col)); oval(fill(alpha(WHITE, .55f)), x - w * .25f, y - w * .4f, w * .3f, w * .16f) }
    private fun whiskers(y: Float, w: Float, col: Int = alpha(PLUM, .45f)) { for (k in intArrayOf(-1, 1)) for (i in 0..1) c.drawLine(k * .10f, y + i * .022f, k * w, y - .012f + i * .045f, line(col, .009f)) }

    private fun lamb(m: Mood) {
        val wool = 0xFFFFFBF2.toInt(); val skin = 0xFFF2D3B8.toInt()
        for (k in intArrayOf(-1, 1)) { rect(fill(shade(skin, .25f)), k * .10f - .042f, -.10f, k * .10f + .042f, .012f, .03f); rect(fill(0xFF7A5F62.toInt()), k * .10f - .042f, -.025f, k * .10f + .042f, .014f, .02f) }
        for (pass in 0..1) for (i in 0..8) { val a = i * PI2 / 9; dot(fill(if (pass == 0) 0xFFD9CFD8.toInt() else wool), cos(a) * .15f, -.20f + sin(a) * .09f + if (pass == 0) .018f else 0f, .095f) }; oval(fill(wool), 0f, -.20f, .17f, .12f)
        for (k in intArrayOf(-1, 1)) c.withRotation(k * 24f, k * .21f, -.46f) { oval(fill(fur(skin)), k * .245f, -.45f, .088f, .046f); oval(fill(skin), k * .245f, -.458f, .082f, .040f); oval(fill(0xFFF3AFA0.toInt()), k * .25f, -.455f, .05f, .02f) }
        head(skin, 0f, -.44f, .175f, .168f); for (i in -2..2) { dot(fill(0xFFE4DAE2.toInt()), i * .070f, -.585f + i * i * .014f, .068f) }; for (i in -2..2) dot(fill(wool), i * .070f, -.597f + i * i * .014f, .064f); gloss(-.05f, -.63f, .035f, .015f)
        face(0f, -.44f, .078f, .028f, m, .078f); nose(-.385f, 0xFFD98C82.toInt(), .023f)
        dot(fill(AMBER), 0f, -.265f, .032f); arc(0f, -.33f, .085f, 35f, 110f, PALETTE[0], .024f); dot(fill(shade(AMBER, .35f)), 0f, -.258f, .010f)
    }
    private fun duck(m: Mood) {
        val col = 0xFFFFD75E.toInt(); for (k in intArrayOf(-1, 1)) oval(fill(0xFFF08A3C.toInt()), k * .085f, .0f, .07f, .032f)
        oval(fill(fur(col)), 0f, -.165f, .215f, .175f); oval(fade(-.34f, .02f, light(col, .2f), shade(col, .05f)), 0f, -.17f, .205f, .165f); oval(fill(light(col, .45f)), 0f, -.12f, .12f, .10f)
        for (k in intArrayOf(-1, 1)) c.withRotation(k * -16f, k * .19f, -.2f) { oval(fill(fur(col)), k * .195f, -.185f, .058f, .105f); oval(fill(shade(col, .06f)), k * .195f, -.195f, .052f, .098f) }
        for (i in -1..1) c.withRotation(i * 26f, 0f, -.56f) { oval(fill(col), 0f, -.635f, .022f, .055f) }
        head(col, 0f, -.44f, .17f, .165f); face(0f, -.46f, .08f, .028f, m, 0f)
        if (m == Mood.HAPPY) { oval(fill(0xFFC9542F.toInt()), 0f, -.375f, .058f, .042f); oval(fill(0xFFF48A8E.toInt()), 0f, -.36f, .032f, .018f) }
        oval(fill(0xFFD9702F.toInt()), 0f, -.395f, .084f, .036f); oval(fade(-.44f, -.38f, 0xFFFFA94F.toInt(), 0xFFF08A3C.toInt()), 0f, -.402f, .080f, .032f); for (k in intArrayOf(-1, 1)) dot(fill(alpha(PLUM, .5f)), k * .018f, -.412f, .006f)
    }
    private fun rabbit(m: Mood) {
        val col = 0xFFC9B1A0.toInt(); for (k in intArrayOf(-1, 1)) c.withRotation(k * 9f + if (k == 1) 6f else 0f, k * .07f, -.58f) { oval(fill(fur(col)), k * .075f, -.745f, .058f, .175f); oval(fill(light(col, .08f)), k * .075f, -.75f, .051f, .167f); oval(fill(0xFFF3B9B4.toInt()), k * .075f, -.735f, .026f, .120f) }
        dot(fill(WHITE), .19f, -.10f, .06f); body(col, 0xFFFBF1E4.toInt(), .185f); head(col, 0f, -.44f, .178f, .165f); oval(fill(0xFFFBF1E4.toInt()), 0f, -.375f, .092f, .068f); face(0f, -.455f, .085f, .029f, m, .098f); nose(-.40f, 0xFFE58F92.toInt(), .024f); whiskers(-.385f, .22f)
        if (m != Mood.HAPPY) rect(fill(WHITE), -.020f, -.342f, .020f, -.312f, .008f)
        carrot(.20f, -.02f)
    }
    private fun carrot(x: Float, y: Float) = c.withRotation(24f, x, y) { for (i in -1..1) c.drawLine(x, y - .10f, x + i * .03f, y - .17f, line(PALETTE[2], .016f)); poly(fade(y - .1f, y + .05f, 0xFFFF9D45.toInt(), 0xFFE9782E.toInt()), soft(.02f), x - .038f, y - .11f, x + .038f, y - .11f, x, y + .05f) }
    private fun turtle(m: Mood) {
        val col = 0xFF8CCB7A.toInt(); val sh = 0xFFB9834E.toInt()
        for (k in intArrayOf(-1, 1)) { oval(fill(fur(col)), k * .20f, -.03f, .085f, .052f); oval(fill(col), k * .20f, -.038f, .078f, .046f); c.withRotation(k * 30f, k * .21f, -.2f) { oval(fill(shade(col, .08f)), k * .23f, -.19f, .042f, .078f) } }
        val r = Path(); r.addOval(-.255f, -.36f, .255f, .0f, Path.Direction.CW); oval(fill(shade(sh, .3f)), 0f, -.165f, .265f, .185f); c.drawPath(r, fade(-.36f, 0f, light(sh, .28f), sh))
        c.withClip(r) { for ((x, y) in listOf(-.17f to -.24f, .17f to -.24f, -.2f to -.08f, .2f to -.08f)) { oval(fill(shade(sh, .16f)), x, y, .062f, .055f); oval(fill(light(sh, .16f)), x - .005f, y - .008f, .048f, .042f) } }; oval(fill(light(col, .35f)), 0f, -.12f, .13f, .115f); for (i in 0..1) c.drawLine(-.09f, -.13f + i * .06f, .09f, -.13f + i * .06f, line(alpha(shade(col, .3f), .4f), .010f))
        head(col, 0f, -.46f, .165f, .155f); face(0f, -.47f, .080f, .029f, m, .070f); for (k in intArrayOf(-1, 1)) dot(fill(alpha(PLUM, .4f)), k * .014f, -.425f, .006f); bloomHat(.09f, -.60f, PALETTE[6])
    }
    private fun bloomHat(x: Float, y: Float, col: Int) { for (i in 0..4) dot(fill(col), x + cos(i * PI2 / 5) * .036f, y + sin(i * PI2 / 5) * .034f, .027f); dot(fill(AMBER), x, y, .021f) }
    private fun pig(m: Mood) {
        val col = 0xFFF7B3B3.toInt(); arc(.23f, -.17f, .038f, 0f, 300f, shade(col, .1f), .022f); body(col, light(col, .32f), .205f, 0xFFDB8A92.toInt())
        for (k in intArrayOf(-1, 1)) { poly(fill(fur(col)), soft(.03f), k * .07f, -.59f, k * .19f, -.69f, k * .20f, -.53f); poly(fill(0xFFEE9AA0.toInt()), soft(.025f), k * .09f, -.585f, k * .175f, -.66f, k * .18f, -.545f) }
        head(col, 0f, -.44f, .188f, .170f); face(0f, -.47f, .092f, .027f, m, .135f); oval(fill(0xFFD98790.toInt()), 0f, -.40f, .075f, .053f); oval(fade(-.45f, -.35f, 0xFFFFC9C6.toInt(), 0xFFF09EA4.toInt()), 0f, -.405f, .070f, .048f); for (k in intArrayOf(-1, 1)) oval(fill(0xFFB9606E.toInt()), k * .024f, -.404f, .011f, .017f)
    }
    private fun hedgehog(m: Mood) {
        val col = 0xFF8D6A55.toInt(); val skin = 0xFFF3D6B4.toInt()
        for (pass in 0..1) for (i in 0..16) { val a = -200f + i * 13.75f; val r = a * PI2 / 360; val q = if (pass == 0) 1f else .86f; poly(fill(if (pass == 0) shade(col, .2f) else if (i % 2 == 0) light(col, .12f) else col), soft(.012f), cos(r - .13f) * .22f * q, -.29f + sin(r - .13f) * .26f * q, cos(r) * .305f * q, -.29f + sin(r) * .345f * q, cos(r + .13f) * .22f * q, -.29f + sin(r + .13f) * .26f * q) }
        oval(fill(col), 0f, -.28f, .23f, .26f); oval(fill(light(skin, .12f)), 0f, -.14f, .155f, .14f); for (k in intArrayOf(-1, 1)) { oval(fill(shade(skin, .1f)), k * .09f, -.012f, .062f, .036f); oval(fill(shade(skin, .06f)), k * .15f, -.17f, .036f, .055f); dot(fill(shade(skin, .16f)), k * .15f, -.50f, .046f); dot(fill(0xFFE9AE9C.toInt()), k * .15f, -.495f, .027f) }
        head(skin, 0f, -.38f, .160f, .145f); path.rewind(); path.moveTo(-.155f, -.41f); for (i in 0..5) { path.lineTo(-.135f + i * .054f, -.44f - if (i in 1..4) .025f else 0f); path.lineTo(-.108f + i * .054f, -.485f) }; path.lineTo(.155f, -.41f); path.quadTo(.16f, -.6f, 0f, -.6f); path.quadTo(-.16f, -.6f, -.155f, -.41f); c.drawPath(path, fill(col))
        face(0f, -.385f, .072f, .026f, m, .080f); dot(fill(PLUM), 0f, -.335f, .026f); dot(fill(alpha(WHITE, .6f)), -.008f, -.343f, .008f)
        // Ein Blatt ist hängen geblieben.
        c.withRotation(-28f, .16f, -.60f) { oval(fill(PALETTE[2]), .16f, -.60f, .058f, .030f); c.drawLine(.11f, -.60f, .20f, -.60f, line(shade(PALETTE[2], .3f), .010f)) }
    }
    private fun frog(m: Mood) {
        val col = 0xFF7DCB62.toInt(); for (k in intArrayOf(-1, 1)) { oval(fill(fur(col)), k * .20f, -.085f, .10f, .085f); oval(fill(shade(col, .05f)), k * .20f, -.095f, .092f, .078f); for (i in -1..1) dot(fill(col), k * .20f + i * .045f, -.004f, .026f) }
        body(col, 0xFFE9F6C4.toInt(), .185f); for (k in intArrayOf(-1, 1)) { dot(fill(fur(col)), k * .10f, -.545f, .082f); dot(fill(light(col, .08f)), k * .10f, -.55f, .076f) }
        head(col, 0f, -.42f, .205f, .150f); for (k in intArrayOf(-1, 1)) { if (m == Mood.HAPPY) arc(k * .10f, -.545f, .036f, 200f, 140f, PLUM, .016f) else if (m == Mood.SLEEP) arc(k * .10f, -.565f, .036f, 25f, 130f, PLUM, .015f) else { dot(fill(WHITE), k * .10f, -.555f, .052f); dot(fill(PLUM), k * .096f, -.553f, .035f); dot(fill(WHITE), k * .096f + .012f, -.567f, .013f) }; oval(fill(alpha(0xFFF39A93.toInt(), .6f)), k * .145f, -.40f, .030f, .019f); dot(fill(alpha(PLUM, .4f)), k * .016f, -.455f, .006f) }
        if (m == Mood.HAPPY) { path.rewind(); path.moveTo(-.10f, -.405f); path.quadTo(0f, -.385f, .10f, -.405f); path.quadTo(.05f, -.30f, 0f, -.30f); path.quadTo(-.05f, -.30f, -.10f, -.405f); c.drawPath(path, fill(0xFF8A3A4A.toInt())); oval(fill(0xFFF48A8E.toInt()), 0f, -.325f, .04f, .018f) } else arc(0f, -.46f, .105f, 40f, 100f, PLUM, .014f)
        for ((x, y) in listOf(-.03f to -.52f, .03f to -.535f, .0f to -.50f)) oval(fill(shade(col, .14f)), x, y, .014f, .010f)
    }
    private fun kitten(m: Mood) {
        val col = 0xFFF2A65A.toInt(); path.rewind(); path.moveTo(.15f, -.06f); path.cubicTo(.34f, -.04f, .34f, -.26f, .25f, -.34f); c.drawPath(path, line(fur(col), .080f)); c.drawPath(path, line(col, .062f)); dot(fill(CREAM), .25f, -.34f, .031f)
        body(col, CREAM, .18f, CREAM); for (k in intArrayOf(-1, 1)) { poly(fill(fur(col)), soft(.025f), k * .045f, -.58f, k * .155f, -.73f, k * .195f, -.50f); poly(fill(col), soft(.022f), k * .055f, -.575f, k * .15f, -.705f, k * .183f, -.51f); poly(fill(0xFFF7B9A8.toInt()), soft(.015f), k * .09f, -.585f, k * .145f, -.665f, k * .165f, -.545f) }
        head(col, 0f, -.44f, .185f, .160f); for (i in -1..1) c.drawLine(i * .045f, -.592f + abs(i) * .008f, i * .038f, -.535f, line(shade(col, .28f), .022f)); for (k in intArrayOf(-1, 1)) for (i in 0..1) c.drawLine(k * .178f, -.45f + i * .045f, k * .140f, -.445f + i * .038f, line(shade(col, .28f), .018f))
        for (k in intArrayOf(-1, 1)) oval(fill(CREAM), k * .038f, -.372f, .052f, .042f); face(0f, -.45f, .088f, .030f, m, .085f); nose(-.395f, 0xFFE58F92.toInt(), .020f); whiskers(-.375f, .235f)
        arc(0f, -.36f, .105f, 40f, 100f, PALETTE[3], .026f); dot(fill(AMBER), 0f, -.252f, .026f)
    }
    private fun fox(m: Mood) {
        val col = 0xFFE9814A.toInt(); path.rewind(); path.moveTo(.12f, -.02f); path.cubicTo(.36f, .02f, .44f, -.22f, .30f, -.42f); path.cubicTo(.30f, -.28f, .20f, -.24f, .12f, -.02f); c.drawPath(path, fill(fur(col))); c.drawPath(path, fade(-.4f, 0f, col, shade(col, .08f))); path.rewind(); path.moveTo(.30f, -.42f); path.cubicTo(.385f, -.31f, .385f, -.27f, .37f, -.23f); path.cubicTo(.32f, -.27f, .30f, -.27f, .285f, -.265f); path.close(); c.drawPath(path, fill(CREAM))
        body(col, CREAM, .175f, 0xFF6B4A4A.toInt()); for (k in intArrayOf(-1, 1)) { poly(fill(fur(col)), soft(.025f), k * .035f, -.57f, k * .160f, -.77f, k * .205f, -.49f); poly(fill(col), soft(.022f), k * .05f, -.57f, k * .155f, -.745f, k * .19f, -.50f); poly(fill(0xFF6B4A4A.toInt()), soft(.012f), k * .125f, -.68f, k * .156f, -.74f, k * .167f, -.665f); poly(fill(0xFFFBE4CE.toInt()), soft(.015f), k * .095f, -.59f, k * .14f, -.665f, k * .162f, -.55f) }
        head(col, 0f, -.44f, .188f, .158f); path.rewind(); path.moveTo(-.183f, -.41f); path.quadTo(-.10f, -.47f, -.03f, -.415f); path.lineTo(0f, -.44f); path.lineTo(.03f, -.415f); path.quadTo(.10f, -.47f, .183f, -.41f); path.quadTo(.14f, -.275f, 0f, -.272f); path.quadTo(-.14f, -.275f, -.183f, -.41f); c.drawPath(path, fill(CREAM)); face(0f, -.45f, .088f, .029f, m, .092f); nose(-.385f, PLUM, .025f)
    }
    private fun mouse(m: Mood) {
        val col = 0xFFB4AFC0.toInt(); path.rewind(); path.moveTo(.14f, -.04f); path.cubicTo(.32f, .02f, .30f, -.16f, .37f, -.18f); c.drawPath(path, line(0xFFEBA6A8.toInt(), .024f)); body(col, 0xFFF4F0F4.toInt(), .16f, 0xFFF3B9B4.toInt())
        for (k in intArrayOf(-1, 1)) { dot(fill(fur(col)), k * .165f, -.565f, .116f); dot(fill(col), k * .165f, -.57f, .108f); dot(fill(0xFFF3B9B4.toInt()), k * .165f, -.562f, .072f) }
        head(col, 0f, -.42f, .160f, .152f); oval(fill(0xFFF4F0F4.toInt()), 0f, -.355f, .078f, .058f); face(0f, -.435f, .074f, .027f, m, .092f); dot(fill(0xFFE58F92.toInt()), 0f, -.383f, .024f); dot(fill(alpha(WHITE, .6f)), -.007f, -.39f, .007f); whiskers(-.365f, .20f)
        rect(fill(PALETTE[4]), -.10f, -.285f, .10f, -.250f, .017f); poly(fill(PALETTE[4]), soft(.012f), .05f, -.27f, .12f, -.17f, .04f, -.18f)
    }
    private fun calf(m: Mood) {
        val col = 0xFFFDF6EC.toInt(); val spot = 0xFFA9714B.toInt(); path.rewind(); path.moveTo(-.16f, -.2f); path.quadTo(-.30f, -.18f, -.27f, -.05f); c.drawPath(path, line(shade(col, .16f), .024f)); oval(fill(spot), -.268f, -.035f, .028f, .042f); body(col, light(0xFFF7C9BE.toInt(), .35f), .20f, 0xFF7A5F62.toInt()); oval(fill(spot), .13f, -.24f, .065f, .055f)
        for (k in intArrayOf(-1, 1)) { c.withRotation(k * 14f, k * .19f, -.52f) { oval(fill(fur(col)), k * .235f, -.52f, .086f, .048f); oval(fill(if (k == 1) spot else col), k * .235f, -.526f, .080f, .042f); oval(fill(0xFFF7C0B4.toInt()), k * .24f, -.522f, .048f, .020f) }; oval(fill(0xFFE9CFA4.toInt()), k * .085f, -.625f, .026f, .045f) }
        head(col, 0f, -.44f, .172f, .178f); val r = Path(); r.addOval(-.172f, -.618f, .172f, -.262f, Path.Direction.CW); c.withClip(r) { oval(fill(spot), .115f, -.50f, .095f, .110f) }; dot(fill(spot), 0f, -.62f, .04f)
        face(0f, -.475f, .080f, .027f, m, .165f); oval(fill(0xFFE59C94.toInt()), 0f, -.352f, .112f, .076f); oval(fade(-.42f, -.29f, 0xFFFFCFC4.toInt(), 0xFFF5B2A6.toInt()), 0f, -.357f, .106f, .070f); for (k in intArrayOf(-1, 1)) oval(fill(0xFFB9707A.toInt()), k * .042f, -.375f, .012f, .016f); if (m == Mood.HAPPY) { oval(fill(0xFF8A3A4A.toInt()), 0f, -.328f, .035f, .022f) } else arc(0f, -.365f, .045f, 35f, 110f, 0xFFB9606E.toInt(), .012f)
    }
    private fun seal(m: Mood) {
        val col = 0xFF9DB4CF.toInt(); path.rewind(); path.moveTo(.14f, -.05f); path.cubicTo(.30f, .02f, .32f, -.12f, .42f, -.14f); path.cubicTo(.44f, -.04f, .38f, .0f, .44f, .06f); path.cubicTo(.30f, .06f, .24f, .05f, .10f, .02f); path.close(); c.drawPath(path, fill(fur(col)))
        oval(fill(fur(col)), 0f, -.165f, .225f, .195f); oval(fade(-.36f, .02f, light(col, .14f), shade(col, .04f)), 0f, -.17f, .215f, .185f); oval(fill(0xFFE9F0F7.toInt()), 0f, -.13f, .14f, .135f); for (k in intArrayOf(-1, 1)) c.withRotation(k * -38f, k * .18f, -.12f) { oval(fill(fur(col)), k * .20f, -.055f, .052f, .105f); oval(fill(shade(col, .05f)), k * .20f, -.062f, .046f, .098f) }
        head(col, 0f, -.44f, .185f, .165f); for ((x, y) in listOf(-.06f to -.565f, .0f to -.58f, .06f to -.56f)) oval(fill(shade(col, .14f)), x, y, .016f, .012f)
        for (k in intArrayOf(-1, 1)) oval(fill(0xFFE9F0F7.toInt()), k * .042f, -.38f, .056f, .044f); face(0f, -.455f, .088f, .032f, m, .080f); oval(fill(PLUM), 0f, -.408f, .030f, .021f); dot(fill(alpha(WHITE, .6f)), -.009f, -.414f, .007f); whiskers(-.38f, .24f)
    }

    // --- Die vier vom Inselboot ---

    /** Nur der Kopf. [look] dreht das Gesicht zur Seite, [back] zeigt den Hinterkopf. */
    private fun mug(h: Helper, mood: Mood, look: Float, back: Boolean) { when (h) {
        Helper.OTTER -> { val col = 0xFF8F5F40.toInt(); val pale = 0xFFF6E4CB.toInt()
            for (k in intArrayOf(-1, 1)) { dot(fill(fur(col)), k * .180f, -.060f, .038f); dot(fill(col), k * .180f, -.063f, .032f); if (!back) dot(fill(0xFFD9A88C.toInt()), k * .182f, -.060f, .017f) }
            head(col, 0f, 0f, .200f, .150f)
            if (!back) { val x = look * .055f; val r = Path(); r.addOval(-.200f, -.150f, .200f, .150f, Path.Direction.CW); c.withClip(r) { oval(fill(light(col, .30f)), x, .115f, .185f, .110f); oval(fill(pale), x, .125f, .155f, .090f) }
                for (k in intArrayOf(-1, 1)) oval(fill(pale), k * .044f + x, .058f, .062f, .048f); face(0f, -.030f, .088f, .028f, mood, .118f, look = look); oval(fill(PLUM), x, .018f, .042f, .028f); dot(fill(alpha(WHITE, .6f)), x - .012f, .010f, .009f)
                for (k in intArrayOf(-1, 1)) for (i in 0..1) dot(fill(alpha(PLUM, .35f)), x + k * (.045f + i * .024f), .062f + i * .010f, .005f); c.withTranslation(x, .055f) { whiskers(0f, .22f) } }
            // Die Taucherbrille sitzt immer auf der Stirn.
            arc(0f, .19f, .300f, 228f, 84f, 0xFF3F6E8C.toInt(), .032f); if (!back) for (k in intArrayOf(-1, 1)) { val x = k * .058f + look * .05f; oval(fill(PALETTE[1]), x, -.112f, .055f, .042f); oval(fade(-.15f, -.08f, 0xFFD6F4FF.toInt(), 0xFF6EC3E2.toInt()), x, -.112f, .040f, .028f); gloss(x - .012f, -.122f, .012f, .007f) } }
        Helper.BADGER -> { val col = 0xFFFBF6F0.toInt(); val dark = 0xFF4C4458.toInt()
            for (k in intArrayOf(-1, 1)) { dot(fill(dark), k * .135f, -.130f, .053f); dot(fill(WHITE), k * .140f, -.140f, .028f) }
            head(if (back) 0xFF8D879B.toInt() else col, 0f, 0f, .180f, .165f)
            if (back) { rect(fill(CREAM), -.03f, -.16f, .03f, .10f, .03f) } else { val x = look * .055f; val r = Path(); r.addOval(-.18f, -.165f, .18f, .165f, Path.Direction.CW); c.withClip(r) { for (k in intArrayOf(-1, 1)) { path.rewind(); path.moveTo(k * .045f + x * .5f, -.18f); path.quadTo(k * .040f + x, -.02f, k * .035f + x * 1.2f, .09f); path.quadTo(k * .095f + x, .10f, k * .125f + x, .02f); path.quadTo(k * .150f + x * .6f, -.08f, k * .125f, -.18f); path.close(); drawPath(path, fill(dark)) } }
                for (k in intArrayOf(-1, 1)) if (mood == Mood.WAIT || mood == Mood.THINK) dot(fill(WHITE), k * .080f * (1 - .18f * abs(look)) + look * .04f, -.012f, .035f)
                if (mood == Mood.WAIT || mood == Mood.THINK) face(0f, -.012f, .080f, .027f, mood, .105f, look = look) else { for (k in intArrayOf(-1, 1)) { val e = k * .080f * (1 - .18f * abs(look)) + look * .04f; if (mood == Mood.HAPPY) arc(e, .0f, .025f, 200f, 140f, WHITE, .013f) else arc(e, -.02f, .025f, 25f, 130f, WHITE, .012f) }; if (mood == Mood.HAPPY) { oval(fill(0xFF8A3A4A.toInt()), x, .112f, .030f, .024f) } else arc(x, .09f, .022f, 20f, 140f, PLUM, .010f) }
                oval(fill(PLUM), x * 1.2f, .062f, .036f, .025f); dot(fill(alpha(WHITE, .6f)), x * 1.2f - .01f, .055f, .008f) }
            bloomHat(if (back) .13f else -.125f, -.115f, PALETTE[1].let { 0xFFFFB3C4.toInt() }) }
        Helper.IBEX -> { val col = 0xFFC79F78.toInt(); val horn = 0xFF8E7A6B.toInt()
            for (k in intArrayOf(-1, 1)) { path.rewind(); path.moveTo(k * .062f, -.10f); path.cubicTo(k * .075f, -.30f, k * .15f, -.40f, k * .255f, -.375f); path.cubicTo(k * .19f, -.33f, k * .155f, -.24f, k * .128f, -.09f); path.close(); c.drawPath(path, fill(shade(horn, .25f))); c.withTranslation(-.004f * k, -.008f) { drawPath(path, fade(-.4f, -.1f, light(horn, .22f), horn)) }; for (i in 0..3) c.drawLine(k * (.068f + i * .012f), -.155f - i * .050f, k * (.126f + i * .017f), -.150f - i * .042f, line(shade(horn, .28f), .012f)) }
            for (k in intArrayOf(-1, 1)) c.withRotation(k * 18f, k * .16f, -.05f) { oval(fill(fur(col)), k * .205f, -.045f, .076f, .038f); oval(fill(col), k * .205f, -.050f, .070f, .033f); oval(fill(0xFFF0C0A8.toInt()), k * .21f, -.048f, .042f, .016f) }
            head(col, 0f, -.005f, .158f, .165f); if (!back) { val x = look * .06f; oval(fill(0xFFF3E0C8.toInt()), x, .085f, .092f, .080f); poly(fill(0xFFF3E0C8.toInt()), soft(.02f), x - .045f, .145f, x + .045f, .145f, x + .008f, .235f); face(0f, -.025f, .080f, .027f, mood, .138f, look = look); nose(.055f, 0xFF6B4A4A.toInt(), .030f, x); for (i in -1..1) oval(fill(shade(col, .16f)), i * .04f + x * .5f, -.145f + abs(i) * .012f, .028f, .034f) } }
        Helper.OWL -> { val col = 0xFF8A78C4.toInt()
            for (k in intArrayOf(-1, 1)) { poly(fill(fur(col)), soft(.02f), k * .055f, -.13f, k * .185f, -.215f, k * .188f, -.05f); poly(fill(light(col, .08f)), soft(.02f), k * .065f, -.13f, k * .178f, -.196f, k * .178f, -.06f) }
            head(col, 0f, 0f, .185f, .165f); if (back) for (i in 0..5) arc(-.09f + i % 3 * .09f, -.06f + i / 3 * .08f, .035f, 20f, 140f, shade(col, .2f), .014f) else { val x = look * .05f
                for (k in intArrayOf(-1, 1)) { dot(fill(light(col, .52f)), k * .078f + x, .005f, .092f); dot(fill(0xFFFFF3DC.toInt()), k * .078f + x, .005f, .066f) }; face(x * .4f, .002f, .076f, .040f, mood, 0f, 0, look * .5f); oval(fill(0xFFD9883A.toInt()), x, .070f, .028f, .034f); oval(fill(AMBER), x, .064f, .025f, .030f); for (i in -1..1) oval(fill(light(col, .3f)), x + i * .038f, -.115f + abs(i) * .012f, .015f, .022f)
                if (mood == Mood.HAPPY) for (k in intArrayOf(-1, 1)) oval(fill(alpha(0xFFF39A93.toInt(), .6f)), k * .14f + x, .085f, .028f, .017f) } }
    } }
    private fun hide(h: Helper) = when (h) { Helper.OTTER -> 0xFF8F5F40.toInt(); Helper.BADGER -> 0xFF8D879B.toInt(); Helper.IBEX -> 0xFFC79F78.toInt(); Helper.OWL -> 0xFF8A78C4.toInt() }
    private fun scarf(h: Helper) = when (h) { Helper.OTTER -> PALETTE[1]; Helper.BADGER -> PALETTE[3]; Helper.IBEX -> PALETTE[0]; Helper.OWL -> PALETTE[6] }
    /** Oberkörper am Steuer, bis dahin, wo der Wagen ihn verdeckt. */
    private fun driver(h: Helper, mood: Mood, look: Float, back: Boolean, x: Float, y: Float) = c.withTranslation(x, y) {
        val col = hide(h); oval(fill(fur(col)), 0f, .18f, .135f, .16f); oval(fill(col), 0f, .18f, .125f, .15f); if (!back) oval(fill(light(col, .45f)), look * .03f, .21f, .075f, .11f)
        oval(fill(shade(scarf(h), .2f)), 0f, .145f, .120f, .046f); oval(fill(scarf(h)), 0f, .136f, .118f, .040f); if (look != 0f) { path.rewind(); path.moveTo(-.09f, .13f); path.quadTo(-.19f, .10f, -.25f, .16f); path.quadTo(-.19f, .17f, -.09f, .17f); drawPath(path, fill(scarf(h))) }
        mug(h, mood, look, back)
    }
    /** Nur das Gesicht, für Kacheln und Knöpfe. [r] ist der halbe Platz. */
    fun head(h: Helper, mood: Mood = Mood.WAIT): Sprite = unit(.62f, .72f, .31f, .43f) { mug(h, mood, 0f, false) }

    /** Ein Rad von der Seite, es dreht sich beim Fahren. */
    fun wheel(h: Helper): Sprite { val r = radius(h); return unit(r * 2.5f, r * 2.5f, r * 1.25f, r * 1.25f) {
        if (h == Helper.IBEX) for (i in 0..9) c.withRotation(i * 36f, 0f, 0f) { rect(fill(0xFF3E3A4C.toInt()), -.030f, -r * 1.13f, .030f, -r * .7f, .012f) }
        dot(fill(0xFF3E3A4C.toInt()), 0f, 0f, r); dot(fill(0xFF57526A.toInt()), 0f, 0f, r * .84f); dot(fill(CREAM), 0f, 0f, r * .56f); for (i in 0..4) c.withRotation(i * 72f, 0f, 0f) { rect(fill(0xFFD9C4A0.toInt()), -r * .07f, -r * .5f, r * .07f, 0f, r * .05f) }; dot(fill(AMBER), 0f, 0f, r * .2f) } }
    fun radius(h: Helper) = if (h == Helper.IBEX) .135f else if (h == Helper.OWL) .118f else .108f
    /** Wo die Achsen von der Seite gesehen sitzen. */
    fun axle(h: Helper) = if (h == Helper.IBEX) .245f else .225f

    /** Der Wagen mit Fahrer, ohne Räder von der Seite. [col] ist seine Farbe. */
    fun car(h: Helper, view: View, col: Int, mood: Mood = Mood.WAIT): Sprite = unit(1.5f, 1.5f, .75f, 1.2f) { when (view) { View.SIDE -> side(h, col, mood); View.FRONT -> front(h, col, mood); View.BACK -> rear(h, col, mood) } }

    private fun hull(col: Int, l: Float, t: Float, r: Float, b: Float, rad: Float) { rect(fill(shade(col, .32f)), l - .008f, t, r + .008f, b + .018f, rad); rect(fade(t, b, light(col, .26f), shade(col, .06f)), l, t, r, b, rad); rect(fill(alpha(WHITE, .35f)), l + rad * .7f, t + .020f, r - rad * .7f, t + .042f, .011f) }
    private fun lamp(x: Float, y: Float, r: Float) { dot(fill(shade(AMBER, .3f)), x, y, r * 1.2f); dot(ball(x, y, r, 0xFFFFF0B0.toInt()), x, y, r) }
    private fun gear(h: Helper, x: Float, y: Float) = when (h) {
        // Rettungsring, Schaufel, Seilrolle, Laterne: Was jeder dabeihat, zeigt, was er kann.
        Helper.OTTER -> { c.drawCircle(x, y, .088f, line(0xFFD9503F.toInt(), .060f)); c.drawCircle(x, y, .088f, line(PALETTE[0], .050f)); for (i in 0..3) arc(x, y, .088f, i * 90f + 30, 30f, CREAM, .050f) }
        Helper.BADGER -> { c.withRotation(-20f, x, y) { rect(fill(WOOD_), x - .014f, y - .20f, x + .014f, y + .05f, .012f); c.drawArc(x - .035f, y - .25f, x + .035f, y - .18f, 180f, 180f, false, line(WOOD_, .020f)); poly(fade(y + .02f, y + .15f, 0xFFDDE3EC.toInt(), 0xFF9AA5B8.toInt()), soft(.025f), x - .055f, y + .03f, x + .055f, y + .03f, x + .045f, y + .12f, x, y + .165f, x - .045f, y + .12f) } }
        Helper.IBEX -> { for (i in 0..2) c.drawOval(x - .080f + i * .012f, y - .080f + i * .012f, x + .080f - i * .012f, y + .080f - i * .012f, line(if (i % 2 == 0) 0xFFE9C07A.toInt() else 0xFFC99650.toInt(), .020f)); rect(fill(PALETTE[0]), x - .022f, y - .095f, x + .022f, y - .045f, .010f) }
        Helper.OWL -> { fill(WHITE); p.shader = RadialGradient(x, y, .30f, intArrayOf(alpha(0xFFFFE39A.toInt(), .85f), alpha(0xFFFFE39A.toInt(), .28f), alpha(0xFFFFE39A.toInt(), 0f)), floatArrayOf(0f, .45f, 1f), Shader.TileMode.CLAMP); c.drawCircle(x, y, .30f, p); rect(fill(0xFF6B5A7E.toInt()), x - .070f, y + .065f, x + .070f, y + .095f, .014f); rect(fade(y - .08f, y + .07f, 0xFFFFF6C8.toInt(), 0xFFFFC54F.toInt()), x - .056f, y - .070f, x + .056f, y + .068f, .025f); c.drawLine(x, y - .06f, x, y + .06f, line(alpha(0xFF6B5A7E.toInt(), .5f), .011f)); poly(fill(0xFF6B5A7E.toInt()), soft(.012f), x - .080f, y - .066f, x, y - .135f, x + .080f, y - .066f) }
    }
    private fun side(h: Helper, col: Int, m: Mood) {
        val r = radius(h); val b = -r * 1.02f
        if (h == Helper.OWL) { c.drawLine(-.30f, b - .1f, -.30f, -.62f, line(WOOD_, .034f)); gear(h, -.30f, -.68f) }
        driver(h, m, .9f, false, if (h == Helper.OTTER) .02f else -.02f, if (h == Helper.IBEX) -.60f else -.56f)
        when (h) {
            Helper.OTTER -> { // Ein rundes Boot auf Rädern, hinten eine kleine Schraube.
                for (k in intArrayOf(-1, 1)) oval(fill(0xFF9AA5B8.toInt()), -.47f, b - .06f + k * .045f, .020f, .048f); rect(fill(0xFF6E7890.toInt()), -.48f, b - .075f, -.38f, b - .045f, .01f)
                path.rewind(); path.moveTo(-.42f, -.36f); path.lineTo(.40f, -.36f); path.cubicTo(.48f, -.36f, .50f, -.28f, .44f, -.20f); path.cubicTo(.38f, -.11f, .30f, -.065f, .18f, -.065f); path.lineTo(-.28f, -.065f); path.cubicTo(-.40f, -.065f, -.46f, -.20f, -.42f, -.36f); c.withTranslation(0f, .018f) { drawPath(path, fill(shade(col, .32f))) }; c.drawPath(path, fade(-.36f, -.06f, light(col, .22f), shade(col, .08f))); val q = Path(path); c.withClip(q) { rect(fill(CREAM), -.5f, -.20f, .5f, -.150f, 0f); oval(fill(alpha(WHITE, .30f)), .0f, -.34f, .34f, .025f) }
                rect(fill(light(col, .4f)), -.45f, -.385f, .43f, -.335f, .025f); lamp(.40f, -.29f, .032f); gear(h, -.23f, -.235f) }
            Helper.BADGER -> { // Vorn der grosse Bohrer, hinten die Schaufel.
                c.drawLine(.26f, -.22f, .34f, -.22f, line(0xFF6E7890.toInt(), .09f)); path.rewind(); path.moveTo(.33f, -.37f); path.quadTo(.48f, -.30f, .60f, -.185f); path.quadTo(.48f, -.12f, .33f, -.065f); path.close(); c.withTranslation(0f, .012f) { drawPath(path, fill(0xFF6E7890.toInt())) }; c.drawPath(path, fade(-.37f, -.06f, 0xFFF0F4FA.toInt(), 0xFF9AA5B8.toInt())); val q = Path(path); c.withClip(q) { for (i in 0..3) c.drawLine(.33f + i * .075f, -.42f, .39f + i * .075f, .0f, line(0xFF7C88A0.toInt(), .020f)) }
                gear(h, -.35f, -.44f); hull(col, -.40f, -.36f, .30f, -.085f, .10f); rect(fill(CREAM), -.40f, -.185f, .30f, -.150f, 0f); lamp(.23f, -.28f, .032f); for (i in 0..1) rect(fill(alpha(PLUM, .35f)), -.30f + i * .06f, -.29f, -.27f + i * .06f, -.21f, .012f) }
            Helper.IBEX -> { // Hoch auf dicken Rädern, mit Seil und Haken.
                rect(fill(0xFF6E7890.toInt()), -.30f, -.22f, .30f, -.16f, .03f); hull(col, -.38f, -.42f, .36f, -.20f, .075f); poly(fill(light(col, .18f)), soft(.04f), .10f, -.41f, .20f, -.50f, .23f, -.50f, .30f, -.41f); c.drawLine(-.34f, -.40f, -.34f, -.66f, line(0xFF6E7890.toInt(), .028f)); c.drawLine(-.34f, -.66f, -.20f, -.66f, line(0xFF6E7890.toInt(), .028f)); arc(-.20f, -.62f, .034f, 270f, 250f, 0xFF9AA5B8.toInt(), .018f); lamp(.33f, -.33f, .034f); gear(h, -.19f, -.305f); rect(fill(CREAM), .02f, -.33f, .24f, -.295f, .015f) }
            Helper.OWL -> { // Eine kleine runde Kutsche mit der grossen Laterne.
                path.rewind(); path.moveTo(-.42f, -.38f); path.quadTo(0f, -.31f, .38f, -.38f); path.cubicTo(.44f, -.20f, .30f, -.085f, .14f, -.085f); path.lineTo(-.20f, -.085f); path.cubicTo(-.36f, -.085f, -.46f, -.22f, -.42f, -.38f); c.withTranslation(0f, .018f) { drawPath(path, fill(shade(col, .32f))) }; c.drawPath(path, fade(-.38f, -.08f, light(col, .24f), shade(col, .06f))); path.rewind(); path.moveTo(-.42f, -.38f); path.quadTo(0f, -.31f, .38f, -.38f); c.drawPath(path, line(light(col, .45f), .030f)); lamp(.36f, -.27f, .032f); for (i in 0..2) star(-.18f + i * .15f, -.235f + (i % 2) * .035f, .030f) }
        }
        // Eine Ladekante hinter dem Fahrer, dort liegt, was mitfährt.
        rect(fill(shade(col, .2f)), -r - axle(h) - .02f, b - .045f, -axle(h) + r + .02f, b - .015f, .015f); rect(fill(shade(col, .2f)), axle(h) - r - .02f, b - .045f, axle(h) + r + .02f, b - .015f, .015f)
    }
    private fun star(x: Float, y: Float, r: Float) { path.rewind(); for (i in 0..9) { val a = i * PI2 / 10 - PI2 / 4; val q = if (i % 2 == 0) r else r * .5f; if (i == 0) path.moveTo(x + cos(a) * q, y + sin(a) * q) else path.lineTo(x + cos(a) * q, y + sin(a) * q) }; path.close(); c.drawPath(path, fill(0xFFFFF0B0.toInt())) }
    private fun tyres(h: Helper, w: Float) { val r = radius(h); for (k in intArrayOf(-1, 1)) { rect(fill(0xFF3E3A4C.toInt()), k * w - .062f, -r * 1.9f, k * w + .062f, .01f, .045f); for (i in 0..2) c.drawLine(k * w - .04f, -r * 1.5f + i * r * .55f, k * w + .04f, -r * 1.5f + i * r * .55f, line(0xFF625D76.toInt(), .014f)) } }
    private fun front(h: Helper, col: Int, m: Mood) {
        tyres(h, .235f); if (h == Helper.OWL) { c.drawLine(.27f, -.2f, .27f, -.66f, line(WOOD_, .034f)); gear(h, .27f, -.72f) }; if (h == Helper.BADGER) gear(h, -.27f, -.46f)
        driver(h, m, 0f, false, 0f, if (h == Helper.IBEX) -.60f else -.56f)
        val t = if (h == Helper.IBEX) -.42f else -.37f; val b = if (h == Helper.IBEX) -.15f else -.065f
        hull(col, -.27f, t, .27f, b, if (h == Helper.OTTER || h == Helper.OWL) .13f else .075f); if (h == Helper.OTTER) rect(fill(CREAM), -.262f, -.20f, .262f, -.155f, .02f)
        for (k in intArrayOf(-1, 1)) lamp(k * .185f, t + .105f, .036f)
        when (h) { Helper.OTTER -> gear(h, 0f, -.225f)
            Helper.BADGER -> { dot(fill(0xFF6E7890.toInt()), 0f, -.195f, .135f); dot(ball(0f, -.2f, .125f, 0xFFC4CDDC.toInt()), 0f, -.2f, .125f); path.rewind(); for (i in 0..40) { val a = i * .42f; val q = .118f * (1 - i / 42f); if (i == 0) path.moveTo(cos(a) * q, -.2f + sin(a) * q) else path.lineTo(cos(a) * q, -.2f + sin(a) * q) }; c.drawPath(path, line(0xFF7C88A0.toInt(), .016f)) }
            Helper.IBEX -> { gear(h, 0f, -.285f); rect(fill(0xFF6E7890.toInt()), -.24f, -.175f, .24f, -.125f, .025f) }
            Helper.OWL -> { star(0f, -.225f, .062f); for (k in intArrayOf(-1, 1)) star(k * .095f, -.15f, .026f) } }
    }
    private fun rear(h: Helper, col: Int, m: Mood) {
        tyres(h, .235f); if (h == Helper.OWL) { c.drawLine(-.27f, -.2f, -.27f, -.66f, line(WOOD_, .034f)); gear(h, -.27f, -.72f) }; if (h == Helper.BADGER) gear(h, .27f, -.46f)
        driver(h, m, 0f, true, 0f, if (h == Helper.IBEX) -.60f else -.56f)
        val t = if (h == Helper.IBEX) -.42f else -.37f; val b = if (h == Helper.IBEX) -.15f else -.065f
        hull(col, -.27f, t, .27f, b, if (h == Helper.OTTER || h == Helper.OWL) .13f else .075f); rect(fill(shade(col, .22f)), -.17f, t + .075f, .17f, b - .045f, .035f); rect(fill(light(col, .10f)), -.155f, t + .09f, .155f, b - .058f, .028f); for (k in intArrayOf(-1, 1)) dot(ball(k * .215f, t + .12f, .026f, PALETTE[0]), k * .215f, t + .12f, .026f)
        when (h) { Helper.OTTER -> for (i in 0..2) c.withRotation(i * 120f, 0f, -.09f) { oval(fill(0xFF9AA5B8.toInt()), 0f, -.125f, .024f, .046f) }; Helper.IBEX -> gear(h, 0f, -.29f); Helper.OWL -> star(0f, t + .15f, .045f); else -> dot(fill(CREAM), 0f, t + .15f, .035f) }
    }

    private companion object { const val WOOD_ = 0xFFB07B4A.toInt() }
}
