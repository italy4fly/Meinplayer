package app.meinplayer.wuerfelwelt

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import app.meinplayer.spiel.AMBER
import app.meinplayer.spiel.Brush
import app.meinplayer.spiel.CREAM
import app.meinplayer.spiel.NAVY
import app.meinplayer.spiel.PALETTE
import app.meinplayer.spiel.Sprite
import app.meinplayer.spiel.WHITE
import app.meinplayer.spiel.alpha
import app.meinplayer.spiel.light
import app.meinplayer.spiel.shade
import kotlin.math.cos
import kotlin.math.sin

/** Die Bilder auf den Kacheln und in der Werkstatt, in Bildpunkten. */
class Tiles(private val w: Int, private val h: Int, private val model: Model = Model()) : Brush() {
    private fun make(draw: () -> Unit): Bitmap = sprite(w - 1f, h - 1f, 0f, 0f) { draw() }.bitmap
    private fun put(s: Sprite, x: Float, y: Float) = c.drawBitmap(s.bitmap, x - s.x, y - s.y, null)

    /** Ein Material, das noch niemand kennt: ein blasser Umriss, und klein daneben, woraus es wird: ein Würfel oder zwei Farbtropfen. */
    fun locked(b: Block, from: Block?, drops: List<Block> = emptyList()): Bitmap = make { val q = Paint(); q.colorFilter = ColorMatrixColorFilter(ColorMatrix().apply { setSaturation(0f) }); q.alpha = 105; c.drawBitmap(model.cube(b, w), 0f, 0f, q); if (from != null) { val s = (w * .50f).toInt(); val x = w - s.toFloat(); dot(fill(CREAM), x + s / 2, x + s / 2, s * .56f); c.drawBitmap(model.cube(from, s), x, x, null) }
        if (drops.size == 2) { dot(fill(CREAM), w * .74f, w * .74f, w * .27f); for (i in 0..1) { val x = w * (.645f + i * .19f); val y = w * .78f; val r = w * .078f; val k = fill(tint(drops[i])); path.rewind(); path.moveTo(x - r * .94f, y - r * .35f); path.lineTo(x, y - r * 2.1f); path.lineTo(x + r * .94f, y - r * .35f); path.close(); c.drawPath(path, k); dot(k, x, y, r) } } }

    /** Eine Insel in ihrem Stück Meer. */
    fun isle(world: Cubes): Bitmap = make { val r = minOf(w, h) * .12f; val p = fill(WHITE); p.shader = LinearGradient(0f, 0f, 0f, h.toFloat(), 0xFF83D6E2.toInt(), 0xFF58B4D6.toInt(), Shader.TileMode.CLAMP); rect(p, 0f, 0f, w.toFloat(), h.toFloat(), r); c.drawBitmap(model.isle(world, w, h), 0f, 0f, null) }
    /** Ein fertiger Plan: Oben sitzt schon jemand. */
    fun plan(p: Plan, done: Boolean): Bitmap = make { c.drawBitmap(model.plan(p.cells, 0, w, h, ground = p.ground), 0f, 0f, null); if (done) { val u = minOf(w, h) * .40f; put(FolkArt(u).wolli(PLANS.indexOf(p) * 7 % Folk.LOOKS, Pose.GLAD), w - u * .46f, h - u * .06f) } }

    // --- Die Werkstatt. Alle drei Bilder teilen sich ein Mass: ein Feld ist so breit wie die Station. ---

    private val u get() = minOf(w / 1f, h / 1.15f)
    private val floor get() = h * .90f
    private fun bench(col: Int) { val x = w / 2f; val y = floor; rect(fill(shade(col, .38f)), x - u * .36f, y - u * .26f, x - u * .27f, y, u * .02f); rect(fill(shade(col, .38f)), x + u * .27f, y - u * .26f, x + u * .36f, y, u * .02f); rect(fill(shade(col, .22f)), x - u * .42f, y - u * .33f, x + u * .42f, y - u * .22f, u * .035f); rect(fill(col), x - u * .43f, y - u * .37f, x + u * .43f, y - u * .27f, u * .04f); rect(fill(light(col, .25f)), x - u * .40f, y - u * .36f, x + u * .40f, y - u * .335f, u * .012f) }
    /** Mumpels Säge: ein rundes Blatt im Tisch, über dem sein Kopf hervorschaut. */
    fun saw(busy: Boolean): Bitmap = make { val x = w / 2f; put(FolkArt(u * .50f).mumpel(if (busy) MumpelAct.PEEK else MumpelAct.POINT), x - u * .20f, floor - u * .30f)
        val cy = floor - u * .36f; val cx = x + u * .20f; val r = u * .19f; path.rewind(); for (i in 0..48) { val a = i * 6.2832f / 48; val q = if (i % 4 < 2) r else r * .86f; val px = cx + cos(a) * q; val py = cy + sin(a) * q; if (i == 0) path.moveTo(px, py) else path.lineTo(px, py) }; path.close(); val blade = fill(0xFFB9C4D6.toInt()); blade.pathEffect = soft(r * .10f); c.drawPath(path, blade); dot(fill(0xFFDCE4F0.toInt()), cx, cy, r * .66f); dot(fill(0xFF7E8AA6.toInt()), cx, cy, r * .16f)
        bench(tint(Block.PLANK)); for (i in 0..8) oval(fill(alpha(light(tint(Block.PLANK), .3f), .9f)), x + u * (-.05f + i * .055f), floor + u * (.005f + i % 3 * .012f), u * .028f, u * .012f) }
    /** Glimmas Ofen: rund aus Lehm, mit einem Bogen, in dem es glüht. */
    fun oven(busy: Boolean): Bitmap = make { val u = u * HEARTH; val x = w * .5f - u * .15f; val y = floor; val clay = 0xFFD98F6E.toInt()
        rect(fill(shade(clay, .30f)), x + u * .02f, y - u * .86f, x + u * .16f, y - u * .55f, u * .03f); rect(fill(shade(clay, .16f)), x - u * .01f, y - u * .90f, x + u * .19f, y - u * .82f, u * .03f)
        shape(ball(x, y - u * .35f, u * .46f, clay), x - u * .40f, y, x - u * .44f, y - u * .42f, x - u * .26f, y - u * .68f, x, y - u * .68f, x + u * .26f, y - u * .68f, x + u * .44f, y - u * .42f, x + u * .40f, y, x, y + u * .015f, x, y + u * .015f, x - u * .40f, y)
        for ((px, py) in listOf(-.29f to .42f, -.10f to .60f, .14f to .58f, .29f to .40f, -.35f to .18f, .34f to .16f)) oval(fill(alpha(shade(clay, .22f), .55f)), x + u * px, y - u * py, u * .050f, u * .026f)
        val a = u * .225f; path.rewind(); path.moveTo(x - a, y); path.lineTo(x - a, y - u * .22f); path.cubicTo(x - a, y - u * .50f, x + a, y - u * .50f, x + a, y - u * .22f); path.lineTo(x + a, y); path.close(); c.drawPath(path, line(shade(clay, .34f), u * .06f)); c.drawPath(path, fill(0xFF4A2A3C.toInt()))
        val glow = fill(alpha(0xFFFF9A3C.toInt(), if (busy) .85f else .45f)); oval(glow, x, y - u * .05f, a * .85f, u * .07f); put(FolkArt(u * .46f).glimma(if (busy) Pose.GLAD else Pose.SIT), x + u * .41f, y + u * .02f) }
    /** Der Farbtopf: ein bauchiger Kessel, noch leer. Die Farben kommen erst beim Zeichnen hinein, siehe [stir]: Sonst läge jede Mischung als grosses Bild im Speicher. */
    fun pot(): Bitmap = make { val x = w / 2f; val s = minOf(w / 1f, h / 1.25f); val y = h * .66f; val iron = 0xFF6D7BA6.toInt()
        for (k in intArrayOf(-1, 1)) oval(fill(shade(iron, .4f)), x + k * s * .19f, y - s * .01f, s * .055f, s * .035f)
        shape(ball(x, y - s * .22f, s * .42f, iron), x - s * .30f, y - s * .38f, x - s * .44f, y - s * .20f, x - s * .30f, y, x, y, x + s * .30f, y, x + s * .44f, y - s * .20f, x + s * .30f, y - s * .38f, x, y - s * .30f, x, y - s * .30f, x - s * .30f, y - s * .38f)
        oval(fill(shade(iron, .25f)), x, y - s * .38f, s * .335f, s * .095f)
        // Ein paar Kleckse aussen herum erzählen, was hier geschieht.
        for ((px, py, i) in listOf(Triple(-.30f, .62f, 0), Triple(-.08f, .70f, 1), Triple(.16f, .64f, 4), Triple(.33f, .72f, 5))) { dot(fill(alpha(PALETTE[i], .85f)), x + s * px, y - s * py, s * .032f); dot(fill(alpha(WHITE, .6f)), x + s * (px - .010f), y - s * (py + .010f), s * .010f) } }

    /** Die Farben im Topf: eine, oder zwei, die umeinander kreisen. */
    fun stir(to: Canvas, a: Block?, b: Block?) { c = to; val x = w / 2f; val s = minOf(w / 1f, h / 1.25f); val y = h * .66f; oval(fill(tint(a ?: Block.WHITE)), x, y - s * .375f, s * .29f, s * .070f)
        if (b != null) { path.rewind(); path.moveTo(x - s * .22f, y - s * .39f); path.quadTo(x - s * .02f, y - s * .47f, x + s * .10f, y - s * .39f); path.quadTo(x + s * .02f, y - s * .31f, x - s * .14f, y - s * .36f); c.drawPath(path, line(tint(b), s * .045f)) } else c.drawArc(x - s * .16f, y - s * .41f, x + s * .16f, y - s * .345f, 200f, 220f, false, line(alpha(WHITE, .6f), s * .014f)) }

    /** Zeigt am Anfang, wohin der Finger tippen soll; auf dem Fernseher die runde Taste in der Mitte. */
    fun finger(tv: Boolean): Bitmap = make { val s = w.toFloat()
        if (tv) { dot(fill(alpha(NAVY, .30f)), s * .5f, s * .54f, s * .44f); dot(fill(NAVY), s * .5f, s * .5f, s * .44f); dot(line(CREAM, s * .03f), s * .5f, s * .5f, s * .36f); dot(fill(AMBER), s * .5f, s * .5f, s * .24f); dot(fill(alpha(WHITE, .5f)), s * .43f, s * .42f, s * .06f) }
        else { val skin = 0xFFFFE3C4.toInt(); c.save(); c.rotate(-24f, s * .5f, s * .5f); for (pass in 0..1) { val q = if (pass == 0) line(NAVY, s * .10f) else fill(skin); rect(q, s * .38f, s * .10f, s * .56f, s * .66f, s * .09f); if (pass == 0) rect(fill(NAVY), s * .38f, s * .10f, s * .56f, s * .66f, s * .09f); rect(if (pass == 0) line(NAVY, s * .10f) else fill(skin), s * .30f, s * .46f, s * .82f, s * .88f, s * .17f) }
            for (i in 0..1) c.drawLine(s * (.60f + i * .11f), s * .50f, s * (.60f + i * .11f), s * .62f, line(alpha(NAVY, .55f), s * .025f)); rect(fill(alpha(WHITE, .6f)), s * .42f, s * .13f, s * .52f, s * .24f, s * .05f); c.restore() } }

    companion object {
        /** Der Ofen ist etwas kleiner als sein Feld, damit Glimma daneben Platz hat. */
        const val HEARTH = .84f
        /** Ein Funkeln, wenn etwas fertig ist. */
        fun star(size: Float): Bitmap = Brush().sprite(size, size, size / 2, size / 2) { val q = fill(0xFFFFF3B8.toInt()); val r = size * .46f; val p = android.graphics.Path(); p.moveTo(0f, -r); p.quadTo(r * .12f, -r * .12f, r, 0f); p.quadTo(r * .12f, r * .12f, 0f, r); p.quadTo(-r * .12f, r * .12f, -r, 0f); p.quadTo(-r * .12f, -r * .12f, 0f, -r); it.drawPath(p, q); it.drawCircle(0f, 0f, r * .22f, fill(WHITE)) }.bitmap
        fun canvas(b: Bitmap, c: Canvas, x: Float, y: Float, k: Float, turn: Float, q: Paint) { c.save(); c.translate(x, y); c.rotate(turn); c.scale(k, k); c.drawBitmap(b, -b.width / 2f, -b.height / 2f, q); c.restore() }
    }
}
