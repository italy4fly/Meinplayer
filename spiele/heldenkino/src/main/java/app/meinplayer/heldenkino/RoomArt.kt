package app.meinplayer.heldenkino

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.CornerPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import androidx.core.graphics.createBitmap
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
import kotlin.math.abs
import kotlin.math.sin

private const val RED = 0xFFC8433F.toInt()
private const val GOLD = 0xFFE9B04C.toInt()

/** Die Räume. [d] ist ein dp in Bildpunkten. */
class RoomArt(private val w: Float, private val h: Float, private val d: Float) : FaceBrush() {
    private inline fun room(paint: () -> Unit): Bitmap { val b = createBitmap(w.toInt().coerceAtLeast(1), h.toInt().coerceAtLeast(1)); c = Canvas(b); paint(); return b }
    private fun shine(x: Float, y: Float, r: Float, a: Float) { fill(WHITE); p.shader = RadialGradient(x, y, r, intArrayOf(alpha(0xFFFFE2A6.toInt(), a), alpha(0xFFFFE2A6.toInt(), a * .35f), alpha(0xFFFFE2A6.toInt(), 0f)), floatArrayOf(0f, .45f, 1f), Shader.TileMode.CLAMP); c.drawCircle(x, y, r, p) }

    /** @param view der Teil des Raumes, in dem der Held steht oder das Bild liegt */
    fun paint(page: Page, view: RectF) = room { when (page) {
        Page.HELLO, Page.NIGHT, Page.SHOW -> stage()
        Page.COMIC, Page.PAINT -> desk(view, page == Page.PAINT)
        else -> { hall(); if (page == Page.WORKSHOP || page == Page.CARD || page == Page.POSTER) podium(view, page) }
    } }

    /** Der Saal: Tapete mit kleinen Sternen, Wandlampen und ein Holzboden. */
    private fun hall() {
        c.drawRect(0f, 0f, w, h, fade(0f, h, 0xFF6B5190.toInt(), 0xFF46336A.toInt())); val s = 58 * d
        for (r in 0..(h / s).toInt()) for (i in 0..(w / s).toInt() + 1) { val x = i * s + (r % 2) * s / 2; val y = r * s + 14 * d; c.save(); c.translate(x, y); if ((r + i) % 3 == 0) dot(fill(0x16FFE7B0), 0f, 0f, 7 * d) else poly(fill(0x14FFFFFF), CornerPathEffect(2 * d), 0f, -9 * d, 3 * d, -3 * d, 9 * d, 0f, 3 * d, 3 * d, 0f, 9 * d, -3 * d, 3 * d, -9 * d, 0f, -3 * d, -3 * d); c.restore() }
        val floor = h - minOf(h * .15f, 86 * d); c.drawRect(0f, floor, w, h, fade(floor, h, 0xFFB87F52.toInt(), 0xFF8A5B3A.toInt())); for (i in -8..18) c.drawLine(w * (.5f + (i / 10f - .5f) * .8f), floor, w * (.5f + (i / 10f - .5f) * 1.25f), h, line(0x33502C18, 2 * d)); rect(fade(floor - 12 * d, floor, 0xFFF1D8AE.toInt(), 0xFFC99E6B.toInt()), 0f, floor - 12 * d, w, floor, 0f)
        for (k in 0..1) { val x = if (k == 0) w * .03f + 20 * d else w * .97f - 20 * d; val y = h * .46f; shine(x, y - 10 * d, 130 * d, .34f); rect(fill(GOLD), x - 3 * d, y, x + 3 * d, y + 26 * d, 2 * d); shape(fade(y - 34 * d, y + 4 * d, 0xFFFFF3CF.toInt(), 0xFFFFCE73.toInt()), x - 11 * d, y - 30 * d, x - 4 * d, y - 34 * d, x + 4 * d, y - 34 * d, x + 11 * d, y - 30 * d, x + 20 * d, y - 10 * d, x + 18 * d, y + 2 * d, x + 14 * d, y + 4 * d, x + 5 * d, y + 7 * d, x - 5 * d, y + 7 * d, x - 14 * d, y + 4 * d, x - 18 * d, y + 2 * d, x - 20 * d, y - 10 * d, x - 11 * d, y - 30 * d) }
    }

    /** Eine kleine Bühne mit Licht von oben und einem runden Podest. */
    private fun podium(v: RectF, page: Page) {
        val cx = v.centerX(); val by = v.bottom - v.height() * .06f; val pw = minOf(v.width() * .40f, v.height() * .34f)
        val mirror = Path().apply { addRoundRect(RectF(v.left + 4 * d, v.top + 4 * d, v.right - 4 * d, v.bottom - 2 * d), 34 * d, 34 * d, Path.Direction.CW) }
        c.drawPath(mirror, fill(0xFF3A2A58.toInt())); c.withClip(mirror) {
            c.drawRect(v.left, v.top, v.right, v.bottom, fade(v.top, v.bottom, 0xFF55407A.toInt(), 0xFF8A6AA6.toInt())); c.drawRect(v.left, by - pw * .1f, v.right, v.bottom, fade(by, v.bottom, 0xFFC58C5C.toInt(), 0xFF9A6540.toInt()))
            fill(WHITE); p.shader = android.graphics.LinearGradient(0f, v.top, 0f, by, 0x66FFEBC0, 0x14FFEBC0, Shader.TileMode.CLAMP); path.rewind(); path.moveTo(cx - pw * .25f, v.top); path.lineTo(cx + pw * .25f, v.top); path.lineTo(cx + pw * 1.25f, by); path.lineTo(cx - pw * 1.25f, by); path.close(); c.drawPath(path, p); shine(cx, v.centerY(), pw * 1.9f, .42f)
            // Zwei geraffte Vorhänge rahmen den Auftritt.
            for (k in intArrayOf(-1, 1)) { val x = if (k < 0) v.left else v.right; val q = v.width() * .17f; path.rewind(); path.moveTo(x, v.top); path.lineTo(x - k * q * 1.6f, v.top); path.cubicTo(x - k * q * 1.3f, v.top + v.height() * .25f, x - k * q * .5f, v.top + v.height() * .34f, x - k * q * .28f, v.top + v.height() * .44f); path.cubicTo(x - k * q * .6f, v.top + v.height() * .6f, x - k * q * .7f, v.top + v.height() * .8f, x - k * q * .6f, by + pw * .1f); path.lineTo(x, by + pw * .1f); path.close(); val cloth = Path(path); c.drawPath(cloth, fill(RED)); c.withClip(cloth) { for (i in 0..4) { path.rewind(); path.moveTo(x - k * q * (.2f + i * .34f), v.top); path.cubicTo(x - k * q * (.2f + i * .25f), v.top + v.height() * .25f, x - k * q * .16f, v.top + v.height() * .36f, x - k * q * .12f, v.top + v.height() * .44f); path.cubicTo(x - k * q * (.1f + i * .1f), v.top + v.height() * .6f, x - k * q * (.06f + i * .15f), v.top + v.height() * .8f, x - k * q * (.06f + i * .15f), by); c.drawPath(path, line(alpha(shade(RED, .5f), .34f), q * .07f)) } }; rect(fill(GOLD), x - q * .36f, v.top + v.height() * .425f, x + q * .36f, v.top + v.height() * .455f, 4 * d) }
        }
        c.drawPath(mirror, line(GOLD, 5 * d)); c.drawPath(mirror, line(alpha(WHITE, .35f), 1.5f * d))
        if (page != Page.POSTER) { oval(fill(0x44201430), cx, by + pw * .2f, pw * 1.12f, pw * .2f); rect(fade(by, by + pw * .2f, 0xFFD9A56A.toInt(), 0xFF8A5B3A.toInt()), cx - pw, by, cx + pw, by + pw * .2f, pw * .08f); oval(fade(by + pw * .1f, by + pw * .3f, 0xFFB87F52.toInt(), 0xFF8A5B3A.toInt()), cx, by + pw * .2f, pw, pw * .13f); oval(fill(0xFFF6E2BD.toInt()), cx, by, pw, pw * .17f); oval(line(GOLD, 3 * d), cx, by, pw * .9f, pw * .14f); for (i in -4..4) { val x = cx + i * pw * .22f; dot(fill(0xFFFFE9A8.toInt()), x, by + pw * .2f + (1 - (i * i) / 16f) * pw * .08f, pw * .035f) } }
    }
    /** Wo der Held auf dem Podest steht. */
    fun foot(v: RectF) = v.bottom - v.height() * .06f + minOf(v.width() * .40f, v.height() * .34f) * .05f

    /** Der Zeichentisch, auf dem der Comic liegt. */
    private fun desk(v: RectF, paint: Boolean) {
        c.drawRect(0f, 0f, w, h, fade(0f, h, 0xFFB98458.toInt(), 0xFF93623F.toInt())); for (i in 0..((h / (74 * d)).toInt())) { val y = i * 74 * d; c.drawRect(0f, y, w, y + 2.5f * d, fill(0x40512E1A)); for (k in 0..5) { val x = ((i * 137 + k * 251) % 997) / 997f * w; path.rewind(); path.moveTo(x, y + 24 * d); path.quadTo(x + 60 * d, y + (14 + k * 7) * d, x + 150 * d, y + (26 + k * 4) * d); c.drawPath(path, line(0x1C3E2010, 2 * d)) } }
        shine(w * .3f, 0f, maxOf(w, h) * .7f, .30f)
        val pad = 7 * d; rect(fill(0x38301A10), v.left - pad + 4 * d, v.top - pad + 6 * d, v.right + pad + 4 * d, v.bottom + pad + 6 * d, 18 * d); rect(fill(if (paint) 0xFFF1D8AE.toInt() else 0xFFFFFBF0.toInt()), v.left - pad, v.top - pad, v.right + pad, v.bottom + pad, 18 * d)
        if (paint && v.left > 90 * d) for ((i, x) in floatArrayOf(.045f, .085f).withIndex()) c.withRotation(-8f + i * 14, w * x, h * .6f) { val col = PALETTE[i * 4]; rect(fill(col), w * x - 7 * d, h * .35f, w * x + 7 * d, h * .72f, 3 * d); poly(fill(0xFFF5D6B0.toInt()), null, w * x - 7 * d, h * .35f, w * x + 7 * d, h * .35f, w * x, h * .35f - 22 * d); poly(fill(col), null, w * x - 2.6f * d, h * .35f - 14 * d, w * x + 2.6f * d, h * .35f - 14 * d, w * x, h * .35f - 22 * d) }
    }

    /** Die grosse Bühne hinter dem Vorhang. */
    private fun stage() {
        c.drawRect(0f, 0f, w, h, fade(0f, h, 0xFF2B1E40.toInt(), 0xFF4B3568.toInt())); val floor = h * .80f; shine(w / 2, h * .45f, w * .5f, .30f); c.drawRect(0f, floor, w, h, fade(floor, h, 0xFFB87F52.toInt(), 0xFF7C5034.toInt())); for (i in -6..16) c.drawLine(w * (.5f + (i / 10f - .5f) * .8f), floor, w * (.5f + (i / 10f - .5f) * 1.3f), h, line(0x33502C18, 2 * d))
    }

    /** Eine Vorhanghälfte, geschlossen gemalt. Beim Öffnen wird sie schmaler, dann rücken die Falten zusammen. */
    fun curtain() = sprite(w * .56f, h * .9f, 0f, 0f) { val cw = w * .56f; val ch = h * .87f; val n = 9; path.rewind(); path.moveTo(0f, 0f); path.lineTo(cw, 0f); path.lineTo(cw, ch); for (i in 0 until n) path.quadTo(cw - (i + .5f) * cw / n, ch + 12 * d, cw - (i + 1) * cw / n, ch); path.close(); val cloth = Path(path); c.drawPath(cloth, fade(0f, ch, shade(RED, .22f), RED)); c.withClip(cloth) {
        for (i in 0 until n) { val x = i * cw / n; val q = cw / n; fill(WHITE); p.shader = android.graphics.LinearGradient(x, 0f, x + q, 0f, intArrayOf(alpha(shade(RED, .7f), .55f), alpha(light(RED, .3f), .30f), alpha(shade(RED, .7f), .10f), alpha(shade(RED, .7f), .55f)), floatArrayOf(0f, .38f, .7f, 1f), Shader.TileMode.CLAMP); c.drawRect(x, 0f, x + q, ch + 12 * d, p) }
        rect(fill(GOLD), 0f, ch - 22 * d, cw, ch - 14 * d, 0f); for (i in 0..(cw / (9 * d)).toInt()) c.drawLine(i * 9 * d, ch - 14 * d, i * 9 * d, ch + 2 * d, line(alpha(GOLD, .9f), 2.4f * d)) } }
    /** Der Querbehang oben mit seinen Bögen. */
    fun valance() = sprite(w, h * .22f, 0f, 0f) { val y = h * .11f; val n = if (w > h) 7 else 4; rect(fade(0f, y, shade(RED, .35f), shade(RED, .06f)), 0f, 0f, w, y, 0f); for (i in 0 until n) { val x = i * w / n; val q = w / n; path.rewind(); path.moveTo(x, y * .5f); path.lineTo(x, y); path.quadTo(x + q / 2, y + h * .13f, x + q, y); path.lineTo(x + q, y * .5f); path.close(); c.drawPath(path, fade(y * .5f, y + h * .08f, shade(RED, .10f), light(RED, .06f))); path.rewind(); path.moveTo(x, y); path.quadTo(x + q / 2, y + h * .13f, x + q, y); c.drawPath(path, line(GOLD, 5 * d)); for (k in 1..2) { path.rewind(); path.moveTo(x + q * .06f, y * .55f); path.quadTo(x + q / 2, y * .6f + h * .035f * k, x + q * .94f, y * .55f); c.drawPath(path, line(alpha(shade(RED, .6f), .25f), 3 * d)) } }; rect(fade(0f, 12 * d, light(GOLD, .3f), GOLD), 0f, 0f, w, 11 * d, 0f); for (i in 0..n) dot(ball(i * w / n, y, 9 * d, GOLD), i * w / n, y, 9 * d) }

    fun crescent(r: Float) = sprite(2.4f * r, 2.4f * r, 1.2f * r, 1.2f * r) { val full = Path().apply { addCircle(0f, 0f, r, Path.Direction.CW) }; full.op(Path().apply { addCircle(r * .52f, -r * .26f, r * .8f, Path.Direction.CW) }, Path.Op.DIFFERENCE); c.drawPath(full, fade(-r, r, 0xFFFFF0B4.toInt(), 0xFFF3B950.toInt())); c.drawArc(-r * .62f, -r * .02f, -r * .38f, r * .16f, 20f, 140f, false, line(0xFF9A6A2C.toInt(), r * .05f)); c.drawArc(-r * .48f, r * .24f, -r * .18f, r * .48f, 30f, 110f, false, line(0xFF9A6A2C.toInt(), r * .05f)); dot(fill(0x55F08A6A), -r * .62f, r * .3f, r * .1f) }
    fun star(r: Float) = sprite(2.6f * r, 2.6f * r, 1.3f * r, 1.3f * r) { path.rewind(); for (i in 0..9) { val a = (i / 5f - .5f) * Math.PI.toFloat(); val q = if (i % 2 == 0) r else r * .56f; if (i == 0) path.moveTo(kotlin.math.cos(a) * q, sin(a) * q) else path.lineTo(kotlin.math.cos(a) * q, sin(a) * q) }; path.close(); c.drawPath(path, fade(-r, r, 0xFFFFF0B4.toInt(), 0xFFF3B950.toInt()).apply { pathEffect = CornerPathEffect(r * .2f) }) }

    /** Das Schild über dem Eingang. Die Lämpchen malt die Bühne selbst, damit sie sanft wandern können. */
    fun sign(sw: Float) = sprite(sw, sw * .30f, sw / 2, sw * .15f) { val r = RectF(-sw * .48f, -sw * .115f, sw * .48f, sw * .115f); rect(fill(0x44180F28), r.left + 4 * d, r.top + 7 * d, r.right + 4 * d, r.bottom + 7 * d, sw * .06f); rect(fade(r.top, r.bottom, light(GOLD, .15f), shade(GOLD, .12f)), r.left, r.top, r.right, r.bottom, sw * .06f); rect(fade(r.top, r.bottom, 0xFFFFF9EA.toInt(), 0xFFFBE6BF.toInt()), r.left + sw * .035f, r.top + sw * .035f, r.right - sw * .035f, r.bottom - sw * .035f, sw * .035f)
        val q = fill(0xFF4A3B66.toInt()).apply { typeface = Typeface.create("sans-serif-black", Typeface.BOLD); textAlign = Paint.Align.LEFT; textSize = sw * .125f }; val text = "Heldenkino"; val wide = text.sumOf { q.measureText(it.toString()).toDouble() }.toFloat() + sw * .006f * 9; if (wide > sw * .84f) q.textSize *= sw * .84f / wide; var x = -minOf(wide, sw * .84f) / 2; text.forEachIndexed { i, l -> q.color = shade(PALETTE[intArrayOf(0, 4, 2, 5, 3)[i % 5]], .08f); c.drawText(l.toString(), x, sw * .045f + (if (i % 2 == 0) -1 else 1) * sw * .005f, q); x += q.measureText(l.toString()) + sw * .006f } }
}

/** Vorhang, Schild und wer davor steht. */
class Theatre(private val w: Float, private val h: Float, private val d: Float) {
    private val art = RoomArt(w, h, d)
    private val curtain = art.curtain(); private val valance = art.valance()
    private val signWide = minOf(w * if (h > w) .84f else .62f, h * .95f, 720 * d); private val sign = art.sign(signWide)
    private val pic = Paint(Paint.FILTER_BITMAP_FLAG); private val lamp = Paint(Paint.ANTI_ALIAS_FLAG)
    val signY = h * .25f

    /** [open]: 0 ist zu, 1 ist offen. */
    fun curtain(c: Canvas, open: Float) {
        val k = 1 - open * .84f; for (side in 0..1) { c.save(); if (side == 1) { c.translate(w, 0f); c.scale(-1f, 1f) }; c.scale(k * .902f, 1f); c.drawBitmap(curtain.bitmap, 0f, 0f, pic); c.restore() }
        c.drawBitmap(valance.bitmap, 0f, 0f, pic)
    }
    /** In der Nacht ist das Schild dunkel, und an Fäden hängen ein Papiermond und ein paar Sterne. */
    fun moon(c: Canvas, k: Float, t: Float) {
        val r = minOf(w * .085f, h * .12f); hang(c, w * .36f, h * .31f - (1 - k) * h * .5f, t, 0f, r * .96f) { lamp.color = alpha(0xFFFFE9A8.toInt(), .16f); c.drawCircle(0f, 0f, r * 1.5f, lamp); c.drawBitmap(crescent.bitmap, -crescent.x, -crescent.y, pic) }
        for (i in 0..3) hang(c, w * (.16f + i * .115f + if (i > 1) .02f else 0f), h * (if (i % 2 == 0) .24f else .37f) - (1 - k) * h * .5f, t, i * 1.7f + 1) { c.drawBitmap(star.bitmap, -star.x, -star.y, pic) }
    }
    private inline fun hang(c: Canvas, x: Float, y: Float, t: Float, off: Float, gap: Float = 0f, paint: () -> Unit) { c.save(); c.rotate(1.6f * sin(t * .012f + off), x, 0f); lamp.color = 0x99FFE9A8.toInt(); c.drawRect(x - d, 0f, x + d, y - gap, lamp); c.translate(x, y); paint(); c.restore() }
    private val crescent = art.crescent(minOf(w * .085f, h * .12f)); private val star = art.star(minOf(w * .02f, h * .032f))
    /** Die Lämpchen werden der Reihe nach etwas heller, ganz langsam. */
    fun sign(c: Canvas, t: Float) {
        c.drawBitmap(sign.bitmap, w / 2 - sign.x, signY - sign.y, pic); val n = 16
        for (row in 0..1) for (i in 0 until n) { val x = w / 2 + (i / (n - 1f) - .5f) * signWide * .88f; val y = signY + (if (row == 0) -1 else 1) * signWide * .098f; val a = .55f + .45f * (.5f + .5f * sin(t * .03f - (if (row == 0) i else 2 * n - i) * .55f)); lamp.color = alpha(0xFFFFF3C4.toInt(), a * .4f); c.drawCircle(x, y, signWide * .016f, lamp); lamp.color = mix(0xFFE0A440.toInt(), 0xFFFFFBE8.toInt(), a); c.drawCircle(x, y, signWide * .0085f, lamp) }
    }
}

/** Alle, die vor dem Vorhang oder nach dem Film auf der Bühne stehen. */
class Company(private val heroes: List<Hero>, private val guests: List<Enum<*>>, private val u: Float) {
    private val troupe = Troupe(u); private val o = Actor()
    val count get() = heroes.size + guests.size
    private fun step(wide: Float) = minOf(wide / count, 3.0f * u)
    /** So breit stehen alle da, wenn [room] Platz ist. */
    fun wide(room: Float) = count * step(room)
    fun draw(c: Canvas, x: Float, floor: Float, wide: Float, t: Float, calm: Boolean, sleep: Boolean = false, set: Actor.(Int) -> Unit = { }) {
        // Die Helden in die Mitte, die anderen abwechselnd links und rechts davon.
        val n = count; val step = step(wide); var left = 0; var right = 0; troupe.fx.on(c)
        for (i in guests.indices.reversed() + (guests.size until n)) {
            val hero = i - guests.size; val at = if (hero >= 0) (hero - (heroes.size - 1) / 2f) else if (i % 2 == 0) -(heroes.size + 1) / 2f - left++ else (heroes.size + 1) / 2f + right++
            o.reset(0f, if (hero >= 0) at <= 0 else at < 0); if (sleep) { o.sit = 1f; o.lids = true; o.mood = Mood.TIRED; o.tilt = if (at < 0) 4f else -4f }; o.set(if (hero >= 0) hero else heroes.size + i)
            c.save(); c.translate(x + at * step, floor - (HIGH - GROUND) * u); troupe.fx.ground(0f, o.y, .8f); c.translate(0f, (HIGH - GROUND - o.y) * u); if (hero >= 0) troupe.puppet(heroes[hero]).draw(c, o, t + i * 31, calm) else troupe.critter(guests[i]).draw(c, o, t + i * 47, calm); c.restore()
            if (sleep) { c.save(); c.translate(x + at * step, floor - (HIGH - GROUND) * u); troupe.fx.blanket(0f, 1f, if (hero >= 0) .92f else .3f + tall(guests[i] as? Guest ?: Guest.SNAIL) * .22f); c.restore() }
        }
        if (sleep) { c.save(); c.translate(x, floor - (HIGH - GROUND) * u); troupe.fx.dreams(1.2f, 3.4f, 1f, t); c.restore() }
    }
    fun party(c: Canvas, x: Float, floor: Float, k: Float, t: Float) { c.save(); c.translate(x - WIDE / 2 * u, floor - (HIGH - GROUND) * u); troupe.fx.on(c); troupe.fx.confetti(k, t); troupe.fx.hearts(WIDE / 2, 3.4f, (t % 240) / 240 * k); c.restore() }
}
