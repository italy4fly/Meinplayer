package app.meinplayer.heldenkino

import app.meinplayer.spiel.Baker
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import app.meinplayer.spiel.alpha
import kotlin.math.sin

/** Die Vorstellung im Bild: Der Comic liegt auf der Bühne, die Kamera fährt in ein Bild hinein, und dort lebt es. */
class Cine(show: Show, private val w: Float, private val h: Float, private val d: Float, private val calm: Boolean, private val baker: Baker) {
    private val film = show.film; private val told = show.panels; private val beats = show.beats
    private val page = minOf(w * .80f, h * .68f * WIDE / HIGH).let { pw -> val ph = pw * HIGH / WIDE; RectF((w - pw) / 2, h * .50f - ph / 2, (w + pw) / 2, h * .50f + ph / 2) }
    /** So gross ist ein Bild, wenn die Kamera ganz nah ist. */
    private val full = minOf(w, h * WIDE / HIGH)
    // Mehr als 1600 Bildpunkte sieht niemand, sie kosten nur Speicher.
    private val u = minOf(full, 1600f) / WIDE
    private val stages = Array(2) { Stage(Troupe(u)) }
    private val stills = arrayOfNulls<Bitmap>(MOST)
    private var ready = -1; private var asked = -1
    private var theatre: Theatre? = null; private var company: Company? = null
    private val pic = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG); private val flat = Paint(Paint.ANTI_ALIAS_FLAG)
    private val hole = Path(); private val box = RectF(); private val r = RectF()

    init {
        baker.bake({ Theatre(w, h, d) }) { theatre = it }
        val small = Troupe(page.width() * .47f / WIDE)
        for (i in told.indices) baker.bake({ still(film, told[i], (page.width() * .47f).toInt(), small) }) { stills[i] = it }
        // Nach dem Aufklappen oder Drehen geht es mit dem Bild weiter, das gerade läuft.
        prepare(show.at.coerceAtMost(told.lastIndex))
        baker.bake({ Company(film.cast, listOfNotNull<Enum<*>>(film.lead.pet.takeIf { it != Pet.NONE }) + told.flatMap { if (it.deed == Deed.MUDDLE) listOf(it.guest, Guest.MUDDLE) else listOf(it.guest) }.distinct().take(5), minOf(h * .085f, w * .055f)) }) { company = it }
    }
    private fun prepare(i: Int) { if (i <= asked || i > told.lastIndex) return; asked = i; val s = stages[i % 2]; baker.bake({ s.warm(film, told[i], beats[i].act.toFloat()) }) { ready = i } }

    /** Wo das Bild [i] im Comic klebt. Drei Bilder: zwei oben, eines in der Mitte darunter. */
    private fun panel(i: Int, out: RectF) { val gap = page.width() * .02f; val pw = page.width() * .47f; val ph = pw * HIGH / WIDE; val n = told.size
        val row = if (n <= 2) 0 else i / 2; val rows = if (n <= 2) 1 else 2; val inRow = if (n == 1 || n == 3 && row == 1) 1 else 2; val col = i % 2
        val x = page.centerX() + (if (inRow == 1) -pw / 2 else if (col == 0) -pw - gap / 2 else gap / 2); val y = page.centerY() + (if (rows == 1) -ph / 2 else if (row == 0) -ph - gap / 2 else gap / 2); out.set(x, y, x + pw, y + ph) }

    fun draw(c: Canvas, show: Show, ahead: Float) {
        show.hold = ready < show.at; if (show.act == Act.PLAY || show.act == Act.FAR) prepare(show.at + 1)
        val tick = show.tick + ahead; val act = show.act
        val near = if (act == Act.NEAR) ramp(tick, 0f, 75f) else if (act == Act.PLAY) 1f else if (act == Act.FAR) 1 - ramp(tick, 0f, 70f) else 0f
        val open = when (act) { Act.OPEN -> ramp(tick, 14f, 110f); Act.CLOSE -> 1 - ramp(tick, 6f, 110f); Act.DONE -> 0f; else -> 1f }
        val bow = if (act == Act.BOW) ramp(tick, 0f, 45f) else if (act == Act.CLOSE || act == Act.DONE) 1f else 0f
        panel(show.at.coerceAtMost(told.lastIndex), box)
        c.save()
        if (near > 0) { // Die Kamera fährt so, dass das Bild zum Schluss den Bildschirm füllt.
            val z = 1 + (full / box.width() - 1) * near; c.translate(w / 2 + (box.centerX() - w / 2) * (1 - near), h / 2 + (box.centerY() - h / 2) * (1 - near)); c.scale(z, z); c.translate(-box.centerX(), -box.centerY())
        }
        if (bow < 1) sheet(c, show, near, 1 - bow, tick, ahead)
        c.restore()
        if (bow > 0) company?.let { q -> val t = tick; if (act == Act.BOW) q.party(c, w / 2, h * .865f, ramp(tick, 40f, 100f), if (calm) 60f else t)
            q.draw(c, w / 2, h * .865f + (1 - bow) * h * .1f, w * .84f, t, calm) { i -> alpha = bow
                // Nacheinander verbeugen, dann winken alle.
                val k = ramp(t, 70f + i * 12, 100f + i * 12) * (1 - ramp(t, 125f + i * 12, 160f + i * 12)); if (act == Act.BOW) { squash = .13f * k; lids = k > .5f; val wave = ramp(t, 220f, 260f); armR = 8 + (142 + 14 * sin(t * .1f + i)) * wave; armL = armR.coerceAtMost(8 + 122 * wave) } else { armR = 150f; armL = 120f } } }
        theatre?.curtain(c, if (near >= 1f) 1f else open.coerceAtMost(1f)) ?: c.drawColor(0xFF8E3440.toInt())
        // Aus der Nähe verschwindet das Theater, dann ist man mitten in der Geschichte.
        if (near > 0) { flat.color = alpha(0xFF1D1430.toInt(), ramp(near, .55f, 1f)); if (near > .55f) { c.drawRect(0f, 0f, w, h, flat); c.save(); val z = 1 + (full / box.width() - 1) * near; c.translate(w / 2 + (box.centerX() - w / 2) * (1 - near), h / 2 + (box.centerY() - h / 2) * (1 - near)); c.scale(z, z); c.translate(-box.centerX(), -box.centerY()); live(c, show, near, tick, ahead); c.restore() } }
    }

    private fun sheet(c: Canvas, show: Show, near: Float, a: Float, tick: Float, ahead: Float) {
        flat.color = alpha(0xFF180F28.toInt(), .30f * a); c.drawRoundRect(page.left - 6 * d, page.top - 2 * d, page.right + 18 * d, page.bottom + 20 * d, 18 * d, 18 * d, flat)
        flat.color = alpha(0xFFFFFBF0.toInt(), a); c.drawRoundRect(page.left - 12 * d, page.top - 12 * d, page.right + 12 * d, page.bottom + 12 * d, 16 * d, 16 * d, flat)
        for (i in told.indices) { panel(i, r); if (i == show.at && near > 0) continue; val b = stills[i]; flat.color = alpha(0xFFE9DFCF.toInt(), a); c.drawRoundRect(r, 8 * d, 8 * d, flat); if (b != null) { pic.alpha = (a * 255).toInt(); rounded(c, r) { c.drawBitmap(b, null, r, pic) } } }
        if (near > 0) live(c, show, near, tick, ahead)
    }
    private inline fun rounded(c: Canvas, q: RectF, paint: () -> Unit) { hole.rewind(); hole.addRoundRect(q, 8 * d, 8 * d, Path.Direction.CW); c.save(); c.clipPath(hole); paint(); c.restore() }

    /** Das lebende Bild, und beim Hineinfahren löst es sich weich aus der Zeichnung. */
    private fun live(c: Canvas, show: Show, near: Float, tick: Float, ahead: Float) {
        if (ready < show.at) { stills[show.at]?.let { pic.alpha = 255; c.drawBitmap(it, null, box, pic) }; return }
        val b = beats[show.at]; val t = when (show.act) { Act.NEAR -> 0f; Act.FAR -> b.end + tick; else -> tick }
        rounded(c, box) {
            c.save(); c.translate(box.left, box.top); val z = box.width() / (WIDE * u); c.scale(z, z); stages[show.at % 2].draw(c, film, told[show.at], t, b.act.toFloat(), calm); c.restore()
            val old = if (show.act == Act.NEAR) 1 - ramp(near, .45f, .95f) else if (show.act == Act.FAR) 1 - ramp(near, .0f, .5f) else 0f
            if (old > 0) stills[show.at]?.let { pic.alpha = (old * 255).toInt(); c.drawBitmap(it, null, box, pic) }
        }
    }
}
