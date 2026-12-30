package app.meinplayer.inselretter

import android.graphics.Bitmap
import android.graphics.Path
import app.meinplayer.spiel.AMBER
import app.meinplayer.spiel.Brush
import app.meinplayer.spiel.CREAM
import app.meinplayer.spiel.NAVY
import app.meinplayer.spiel.PALETTE
import app.meinplayer.spiel.Sprite
import app.meinplayer.spiel.WHITE
import app.meinplayer.spiel.alpha
import app.meinplayer.spiel.shade
import kotlin.math.cos
import kotlin.math.sin

/** Die Bilder auf den Knöpfen, in Bildpunkten. */
class Tiles(private val w: Int, private val h: Int) : Brush() {
    private fun make(draw: () -> Unit): Bitmap = sprite(w - 1f, h - 1f, 0f, 0f) { draw() }.bitmap
    private fun put(s: Sprite, x: Float, y: Float) = c.drawBitmap(s.bitmap, x - s.x, y - s.y, null)

    fun isle(isle: Isle, happy: Boolean = false): Bitmap { val u = minOf(w / (COLS + 1.1f), h / (ROWS * DEEP + ABOVE + BELOW)); return IsleArt(u, isle.land).card(isle, w - 1f, h - 1f, CrewArt(u * 1.7f), happy) }

    /** Das Inselboot fährt schon vor. */
    fun boat(): Bitmap = make { put(HomeArt(minOf(w / 3.2f, h / 2.1f)).boat(), w / 2f, h * .84f) }

    /** Die Seekarte: kleine Inseln, verbunden durch einen gestrichelten Weg, und eine Windrose. */
    fun chart(): Bitmap = make { val sea = IsleArt(h / 5f, Land.MEADOW); c.drawBitmap(sea.sea(w.toFloat(), h.toFloat(), false), 0f, 0f, null)
        val u = minOf(w / 15f, h / 7f); val spots = listOf(Triple(.20f, .36f, 0), Triple(.52f, .24f, 6), Triple(.82f, .42f, 21))
        path.rewind(); path.moveTo(w * .20f, h * .42f); path.quadTo(w * .36f, h * .60f, w * .52f, h * .34f); path.quadTo(w * .68f, h * .14f, w * .82f, h * .46f); val q = line(alpha(WHITE, .9f), h * .022f); q.pathEffect = android.graphics.DashPathEffect(floatArrayOf(h * .001f, h * .055f), 0f); c.drawPath(path, q)
        for ((x, y, n) in spots) { val m = MISSIONS[n].isle; val s = Tiles((u * 5.2f).toInt(), (u * 3.6f).toInt()).isle(m); c.drawBitmap(s, w * x - s.width / 2, h * y - s.height * .42f, null) }
        val r = h * .10f; val cx = w * .93f; val cy = h * .14f; dot(fill(alpha(CREAM, .92f)), cx - r * .4f, cy + r * .5f, r); for (i in 0..3) { val a = i * PI2 / 4; path.rewind(); path.moveTo(cx - r * .4f + sin(a) * r * .8f, cy + r * .5f - cos(a) * r * .8f); path.lineTo(cx - r * .4f + cos(a) * r * .2f, cy + r * .5f + sin(a) * r * .2f); path.lineTo(cx - r * .4f - cos(a) * r * .2f, cy + r * .5f - sin(a) * r * .2f); path.close(); c.drawPath(path, fill(if (i == 0) PALETTE[0] else NAVY)) }
        val k = CrewArt(h * .30f); put(k.beast(Beast.LAMB, Mood.WAIT), w * .16f, h * .70f); val b = HomeArt(h * .20f).boat(); put(b, w * .60f, h * .70f)
    }
    /** Die eigene Insel, an der gerade gebaut wird. */
    fun build(isle: Isle): Bitmap = make { c.drawBitmap(IsleArt(h / 5f, Land.LAGOON).sea(w.toFloat(), h.toFloat(), false), 0f, 0f, null); val s = Tiles((w * .84f).toInt(), (h * .80f).toInt()).isle(isle); c.drawBitmap(s, w * .04f, h * .02f, null)
        // Ein grosser Pinsel, der gerade Wiese malt.
        val r = h * .5f; c.save(); c.translate(w * .80f, h * .56f); c.rotate(32f); rect(fill(shade(0xFFB07B4A.toInt(), .1f)), -r * .075f, -r * .95f, r * .075f, -r * .10f, r * .07f); rect(fill(AMBER), -r * .13f, -r * .20f, r * .13f, r * .10f, r * .03f); shape(fill(PALETTE[2]), -r * .13f, r * .08f, -r * .22f, r * .30f, -r * .12f, r * .42f, 0f, r * .58f, r * .12f, r * .42f, r * .22f, r * .30f, r * .13f, r * .08f); c.restore() }

    /** Ein Helfer mit seinem Wagen und dem, was er kann. */
    fun helper(q: Helper, paint: Int): Bitmap = make { val room = h * 1f; val u = minOf(w / .98f, room / 1.10f); val k = CrewArt(u); val y = h - u * .10f; put(k.car(q, View.FRONT, PALETTE[paint], Mood.HAPPY), w * .45f, y)
        val r = minOf(w, h) * .19f; val x = w - r * 1.2f; val z = r * 1.2f; dot(fill(alpha(NAVY, .22f)), x, z + r * .1f, r); dot(fill(if (q == Helper.OTTER) tint(Land.LAGOON).sea else if (q == Helper.OWL) 0xFF8FA6C9.toInt() else tint(Land.MEADOW).grass), x, z, r)
        val clip = Path().apply { addCircle(x, z, r, Path.Direction.CW) }; val a = IsleArt(r * if (q == Helper.OTTER) 1f else 1.55f, Land.CLIFFS); c.save(); c.clipPath(clip); when (q) { Helper.OTTER -> for (i in 0..2) { path.rewind(); path.moveTo(x - r, z - r * .4f + i * r * .45f); for (j in 0..3) path.quadTo(x - r + (j + .5f) * r * .55f, z - r * (if (j % 2 == 0) .65f else .15f) + i * r * .45f, x - r + (j + 1) * r * .55f, z - r * .4f + i * r * .45f); c.drawPath(path, line(WHITE, r * .13f)) }; Helper.BADGER -> put(a.mound(false), x, z + r * .55f); Helper.IBEX -> put(a.rock(0), x, z + r * .60f); Helper.OWL -> { put(a.fog(0), x, z + r * .1f); put(a.fog(1), x, z + r * .3f) } }; c.restore(); c.drawCircle(x, z, r, line(WHITE, r * .14f)) }
    fun head(q: Helper): Bitmap = make { val u = h / if (q == Helper.IBEX) .66f else .46f; put(CrewArt(u).head(q), w / 2f, h * if (q == Helper.IBEX) .63f else .53f) }

    fun brush(b: Paint, beast: Beast, land: Land): Bitmap = make { val u = minOf(w / 1.12f, h / 1.16f); val a = IsleArt(u, land); val x = w / 2f; val y = h * .5f; val t = tint(land)
        val soft = u * .16f; val wet = b == Paint.WATER || b == Paint.BRIDGE; c.save(); c.clipPath(Path().apply { addRoundRect(w * .07f, h * .07f, w * .93f, h * .93f, soft, soft, Path.Direction.CW) })
        if (wet) c.drawBitmap(a.sea(w.toFloat(), h.toFloat(), false), 0f, 0f, null) else c.drawPaint(fade(0f, h.toFloat(), app.meinplayer.spiel.light(t.grass, .12f), t.grass))
        when (b) { Paint.LAND -> { put(a.patch(), x, y) }; Paint.WATER -> for (i in 0..2) { path.rewind(); path.moveTo(w * .2f, h * (.32f + i * .18f)); path.quadTo(w * .35f, h * (.24f + i * .18f), w * .5f, h * (.32f + i * .18f)); path.quadTo(w * .65f, h * (.40f + i * .18f), w * .8f, h * (.32f + i * .18f)); c.drawPath(path, line(alpha(WHITE, .85f), u * .05f)) }
            Paint.BRIDGE -> put(a.bridge(true), x, y); Paint.TREE -> put(IsleArt(u * .92f, land).tree(1), x, h * .72f); Paint.ROCK -> put(a.rock(0), x, h * .76f); Paint.EARTH -> put(a.mound(false), x, h * .72f); Paint.FOG -> { put(a.fog(0), x, y); put(a.fog(1), x, y + u * .1f) }; Paint.HOUSE -> put(IsleArt(u * .80f, land).house(0), x, h * .80f); Paint.APPLES -> put(IsleArt(u * .86f, land).apples(), x, h * .78f); Paint.BEAST -> put(CrewArt(u * 1.02f).beast(beast, Mood.HAPPY), x, h * .86f); Paint.START -> put(IsleArt(u * .84f, land).harbour(false), x, h * .72f) }
        c.restore() }
}
