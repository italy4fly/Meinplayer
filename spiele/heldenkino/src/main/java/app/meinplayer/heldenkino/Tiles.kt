package app.meinplayer.heldenkino

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.CornerPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import androidx.core.graphics.createBitmap
import androidx.core.graphics.withClip
import androidx.core.graphics.withRotation
import app.meinplayer.spiel.AMBER
import app.meinplayer.spiel.CREAM
import app.meinplayer.spiel.NAVY
import app.meinplayer.spiel.PALETTE
import app.meinplayer.spiel.WHITE
import app.meinplayer.spiel.alpha
import app.meinplayer.spiel.heartPath
import app.meinplayer.spiel.light
import app.meinplayer.spiel.mix
import app.meinplayer.spiel.shade
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

private const val PLUM = 0xFF2F2440.toInt()
private const val PI2 = (2 * PI).toFloat()

/** Alle Bilder auf Kacheln und Knöpfen. Jede Kachel zeigt den Helden oder das Bild des Kindes, so wie es damit aussähe. */
class Tiles(private val w: Int, private val h: Int) : FaceBrush() {
    private val out = createBitmap(w.coerceAtLeast(1), h.coerceAtLeast(1))
    private val u = minOf(w, h).toFloat()
    private fun canvas() = Canvas(out).also { c = it }
    private inline fun done(paint: () -> Unit): Bitmap { canvas(); paint(); return out }
    /** Malt in einem Quadrat von -1 bis 1 in der Mitte der Kachel. */
    private inline fun mark(size: Float = 1f, x: Float = 0f, y: Float = 0f, paint: () -> Unit) { c.save(); c.translate(w / 2f + x * u, h / 2f + y * u); c.scale(u / 2 * size, u / 2 * size); paint(); c.restore() }

    private fun hero(h0: Hero, s: Float, foot: Float, mood: Mood = Mood.HAPPY, o: Actor.() -> Unit = { }) { c.save(); c.translate(w / 2f, foot); Puppet(h0, s).draw(c, Actor().apply { reset(0f, true); this.mood = mood; o() }, 40f, true); c.restore() }

    /** Eine Auswahl in der Werkstatt. */
    fun choice(area: Area, i: Int, now: Hero): Bitmap = done {
        val q = area.put(now, i); val plain = q.copy(shape = Shape.NORMAL)
        when (area) {
            Area.BODY -> hero(q.copy(pet = Pet.NONE), h * .93f, h * .96f)
            Area.HAIR -> hero(plain, u * 1.38f, h * .56f + u * 1.38f * .61f); Area.FACE, Area.MASK -> hero(plain, u * 1.62f, h * .53f + u * 1.62f * .61f)
            Area.SUIT -> hero(plain, u * 1.5f, h * .48f + u * 1.5f * .31f); Area.CAPE -> hero(plain, u * .98f, h * .97f) { wind = .5f; armL = 40f; armR = 40f }
            Area.EMBLEM -> if (q.emblem == Emblem.NONE) none() else if (q.emblem == Emblem.OWN && q.drawing == 0L) { val b = Puppet(q, 10f).badge(Emblem.NONE, 0, u * .4f, NAVY); c.drawBitmap(b.bitmap, w / 2f - b.x, h / 2f - b.y, null); mark(.8f) { pencil() } } else { val b = Puppet(q, 10f).badge(q.emblem, q.drawing, u * .42f, if (q.color == BLANK) 0xFF8D86A0.toInt() else if (q.color == 7) dye(q.second) else dye(q.color)); c.drawBitmap(b.bitmap, w / 2f - b.x, h / 2f - b.y, null) }
            Area.PET -> if (q.pet == Pet.NONE) none() else critter(q.pet, u * .60f, h * .94f, Mood.HAPPY)
            Area.POWER -> mark(.92f) { power(q.power) }
            Area.NAME -> name(i)
        }
    }
    private fun critter(who: Enum<*>, scale: Float, foot: Float, mood: Mood) { c.save(); c.translate(w / 2f, foot); Critter(who, scale).draw(c, Actor().apply { reset(0f, true); this.mood = mood }, 40f, true); c.restore() }

    /** Eine Auswahl im Comic. */
    fun choice(tab: Tab, i: Int, film: Film, p: Panel): Bitmap = when (tab) {
        Tab.CAST -> out
        Tab.PLACE -> scene(Panel(Place.entries[i], p.light)); Tab.LIGHT -> scene(p.copy(light = Light.entries[i], deed = null))
        Tab.GUEST -> done { val g = Guest.entries[i]; critter(g, u * .80f / (tall(g) + if (g == Guest.TROLL) .3f else 0f).coerceAtLeast(1.9f), h * .92f, Mood.HAPPY) }
        // Das Gefühl zeigt der Gast, der gerade mitspielt.
        Tab.MOOD -> done { c.withClip(0, 0, w, h) { critter(p.guest, u * 1.02f / tall(p.guest).coerceAtLeast(1.7f), h * .98f, Mood.entries[i]) } }
        Tab.PROP -> done { val q = PropArt(u * .66f).prop(Prop.entries[i]); c.drawBitmap(q.bitmap, w / 2f - q.x, h * .5f + u * (if (Prop.entries[i] in setOf(Prop.BALLOON, Prop.UMBRELLA, Prop.LANTERN, Prop.FLOWER, Prop.CAKE)) .43f else .33f) - q.y, null) }
        Tab.DEED -> done { moment(film, p.copy(deed = Deed.entries[i], mood = if (p.mood == Mood.TIRED && i == Deed.COMFORT.ordinal) Mood.SAD else p.mood), w.toFloat(), h.toFloat()) }
    }
    /** Ein Ort, der die ganze Kachel füllt. */
    private fun scene(p: Panel): Bitmap = done { val b = PlaceArt(maxOf(w / WIDE, h / HIGH), p.light).scene(p.place).bitmap; c.drawBitmap(b, (w - b.width) * .5f, h - b.height.toFloat(), null) }
    /** Ein Augenblick aus der Geschichte, so nah wie möglich und ohne jemandem den Kopf abzuschneiden: Auch auf einer kleinen, flachen Kachel sieht man, was da passiert. */
    private fun moment(film: Film, p: Panel, w: Float, h: Float, x: Float = 0f, y: Float = 0f) {
        val (l, r, low, top) = closeUp(p.deed!!); val s = maxOf(minOf(w / (r - l), h / (top - low)), w / WIDE, h / HIGH); val b = still(film, p, kotlin.math.ceil(s * WIDE).toInt())
        val high = (top - low) * s; val foot = (if (high > h) top * s else h + low * s - (h - high) / 2).coerceIn(h, maxOf(h, s * HIGH))
        c.drawBitmap(b, x + (w / 2 - s * (l + r) / 2).coerceIn(w - b.width, 0f), y + foot - b.height, null)
    }
    /** Welcher Ausschnitt der Bühne dazugehört: links, rechts, unten, oben, von unten links gezählt. */
    private fun closeUp(d: Deed) = when (d) {
        Deed.MEET -> floatArrayOf(2.6f, 12f, 1.1f, 6.7f); Deed.SEARCH -> floatArrayOf(3.2f, 14.6f, 1f, 6.1f); Deed.RESCUE -> floatArrayOf(3f, 13f, 1.2f, 8.1f); Deed.CARRY -> floatArrayOf(3f, 12.2f, 1.2f, 7.8f); Deed.FLY -> floatArrayOf(2.8f, 11f, 2.4f, 9f)
        Deed.POWER -> floatArrayOf(3.2f, 15f, 1f, 6.4f); Deed.MUDDLE -> floatArrayOf(3f, 14.2f, 1f, 6.6f); Deed.PARTY -> floatArrayOf(3f, 11.6f, .9f, 6.7f); Deed.SLEEP -> floatArrayOf(3.4f, 12.6f, 1.2f, 6.4f); else -> floatArrayOf(3f, 12.8f, 1.2f, 7.4f)
    }

    fun gallery(q: Hero): Bitmap = done { val s = minOf(h * .86f, w * .72f); if (q.pet != Pet.NONE) { c.save(); c.translate(w / 2f - s * .42f, h * .95f); Critter(q.pet, s / TALL).draw(c, Actor().apply { reset(0f, true) }, 40f, true); c.restore() }; hero(q, s, h * .95f) { armR = 130f } }
    /** Ein Film im Regal ist ein Streifen mit Löchern am Rand, darin das Bild, mit dem die Geschichte anfängt. */
    fun reel(f: Film): Bitmap = done { val edge = h * .10f; rect(fill(PLUM), 0f, 0f, w.toFloat(), h.toFloat(), u * .1f); val iw = w - edge * .8f; val ih = h - 2 * edge; c.save(); c.clipPath(Path().apply { addRoundRect(RectF(edge * .4f, edge, edge * .4f + iw, edge + ih), u * .05f, u * .05f, Path.Direction.CW) }); f.told.firstOrNull()?.let { moment(f, it, iw, ih, edge * .4f, edge) } ?: c.drawColor(CREAM); c.restore(); val n = (w / (edge * 1.15f)).toInt(); for (i in 0 until n) for (y in floatArrayOf(edge * .5f, h - edge * .5f)) { val x = w * (i + .5f) / n; rect(fill(if (f.shown) AMBER else 0xFF8D86A0.toInt()), x - edge * .26f, y - edge * .2f, x + edge * .26f, y + edge * .2f, edge * .08f) } }
    fun panel(f: Film, p: Panel): Bitmap = if (p.deed == null) done { paper(p) } else done { moment(f, p, w.toFloat(), h.toFloat()) }
    /** Ein leeres Blatt: Bleistiftstriche und ein Fragezeichen aus Punkten laden ein, hier etwas passieren zu lassen. */
    private fun paper(p: Panel) { c.drawColor(0xFFFFFBF0.toInt()); val b = PlaceArt(maxOf(w / WIDE, h / HIGH), p.light).scene(p.place).bitmap; c.drawBitmap(b, (w - b.width) / 2f, h - b.height.toFloat(), Paint().apply { alpha = 46 }); mark(.62f) { val q = line(0xFFB9A98F.toInt(), .13f); q.pathEffect = android.graphics.DashPathEffect(floatArrayOf(.01f, .24f), 0f); c.drawArc(-.42f, -.82f, .42f, .02f, 180f, 235f, false, q); c.drawLine(.0f, .12f, .0f, .3f, q); dot(fill(0xFFB9A98F.toInt()), 0f, .66f, .1f) } }

    // --- Zeichen ---

    private fun none() = mark(.6f) { dot(line(0xFFC9C2D6.toInt(), .16f), 0f, 0f, .8f); c.drawLine(-.55f, .55f, .55f, -.55f, line(0xFFC9C2D6.toInt(), .16f)) }
    private fun pencil() = c.withRotation(38f) { rect(fill(PALETTE[1]), -.17f, -.8f, .17f, .42f, .03f); rect(fill(PALETTE[6]), -.17f, -.98f, .17f, -.74f, .08f); poly(fill(0xFFF5D6B0.toInt()), null, -.17f, .4f, .17f, .4f, 0f, .85f); poly(fill(NAVY), null, -.065f, .68f, .065f, .68f, 0f, .87f); c.drawLine(0f, -.7f, 0f, .38f, line(shade(PALETTE[1], .18f), .05f)) }
    private fun spark(x: Float, y: Float, r: Float, col: Int = AMBER) { path.rewind(); for (i in 0..7) { val a = i * PI2 / 8; val q = if (i % 2 == 0) r else r * .34f; if (i == 0) path.moveTo(x + q, y) else path.lineTo(x + cos(a) * q, y + sin(a) * q) }; path.close(); c.drawPath(path, fill(col).apply { pathEffect = CornerPathEffect(r * .12f) }) }
    private fun note(x: Float, y: Float, s: Float, col: Int) { oval(fill(col), x - .16f * s, y + .42f * s, .26f * s, .19f * s); c.drawLine(x + .07f * s, y + .38f * s, x + .07f * s, y - .55f * s, line(col, .1f * s)); path.rewind(); path.moveTo(x + .07f * s, y - .55f * s); path.quadTo(x + .2f * s, y - .25f * s, x + .48f * s, y - .2f * s); c.drawPath(path, line(col, .13f * s)) }
    private fun flower(x: Float, y: Float, r: Float, col: Int) { for (i in 0..5) dot(fill(if (i % 2 == 0) col else light(col, .2f)), x + cos(i * PI2 / 6) * r * .55f, y + sin(i * PI2 / 6) * r * .55f, r * .44f); dot(fill(AMBER), x, y, r * .34f) }
    private fun drop(x: Float, y: Float, s: Float) { shape(fade(y - s, y + s, 0xFFBFE6FA.toInt(), 0xFF4FA6E2.toInt()), x, y - s, x + s * .45f, y - s * .2f, x + s * .68f, y, x + s * .68f, y + s * .3f, x + s * .68f, y + s, x - s * .68f, y + s, x - s * .68f, y + s * .3f, x - s * .68f, y, x - s * .45f, y - s * .2f, x, y - s); dot(fill(alpha(WHITE, .8f)), x - s * .24f, y + s * .3f, s * .15f) }

    private fun power(q: Power) { when (q) {
        Power.WIND -> { for ((y, x, r) in listOf(Triple(-.36f, .42f, .26f), Triple(.02f, .62f, .22f), Triple(.36f, .22f, .2f))) { val l = line(0xFF7FB8DD.toInt(), .15f); c.drawLine(-.85f, y, x, y, l); c.drawArc(x - r, if (y > .2f) y else y - 2 * r, x + r, if (y > .2f) y + 2 * r else y, if (y > .2f) -90f else 90f, if (y > .2f) 230f else -230f, false, l) }; c.withRotation(-20f, -.5f, -.62f) { shape(fill(0xFF7CC36A.toInt()), -.75f, -.62f, -.55f, -.85f, -.35f, -.82f, -.22f, -.62f, -.35f, -.45f, -.55f, -.42f, -.75f, -.62f) } }
        Power.LIGHT -> { for (i in 0..7) { val a = i * PI2 / 8; c.drawLine(cos(a) * .6f, sin(a) * .6f, cos(a) * .84f, sin(a) * .84f, line(AMBER, .13f)) }; dot(ball(0f, 0f, .46f, 0xFFFFD35C.toInt()), 0f, 0f, .45f); spark(-.12f, -.14f, .2f, 0xFFFFF7DA.toInt()) }
        Power.WATER -> { drop(-.02f, .12f, .72f); drop(-.62f, -.3f, .28f); drop(.62f, -.42f, .32f) }
        Power.PLANTS -> { path.rewind(); path.moveTo(-.1f, .92f); path.quadTo(.18f, .4f, 0f, -.05f); c.drawPath(path, line(0xFF4E9A4E.toInt(), .13f)); for (k in intArrayOf(-1, 1)) c.withRotation(k * 28f, 0f, .5f) { oval(fill(0xFF6FBF62.toInt()), k * .4f, .42f, .34f, .15f) }; flower(0f, -.32f, .6f, PALETTE[6]) }
        Power.MUSIC -> { note(-.32f, .1f, 1.05f, PALETTE[5]); note(.5f, -.12f, .8f, PALETTE[0]) }
        Power.RAINBOW -> { for (j in 0..5) { val r = .92f - j * .125f; c.drawArc(-r, -r + .45f, r, r + .45f, 180f, 180f, false, line(BOW[j], .135f).apply { strokeCap = Paint.Cap.BUTT }) }; for (k in intArrayOf(-1, 1)) for ((x, r) in listOf(-.16f to .17f, .06f to .22f, .24f to .15f)) dot(fill(WHITE), k * .62f + x, .5f, r) }
    } }
    fun power(q: Power, size: Float): Bitmap = done { mark(size) { power(q) } }

    /** Ein Name besteht aus zwei Bildern: vorne Sonne, Mond oder Wolke, hinten was er gern macht. So findet man ihn auch ohne Lesen wieder. */
    private fun name(i: Int) {
        val text = NAMES[i]; val high = h * .28f; val q = fill(NAVY).apply { typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD); textAlign = Paint.Align.CENTER; textSize = high * .72f }
        while (q.measureText(text) > w * .84f) q.textSize *= .94f
        c.drawText(text, w / 2f, h * .90f, q); val s = u * .60f; c.save(); c.translate(w / 2f - s * .16f, h * .36f); c.scale(s / 2, s / 2)
        when (i / NAME_ENDS) { 0 -> power(Power.LIGHT); 1 -> { val full = Path().apply { addCircle(-.08f, 0f, .8f, Path.Direction.CW) }; full.op(Path().apply { addCircle(.36f, -.22f, .66f, Path.Direction.CW) }, Path.Op.DIFFERENCE); c.drawPath(full, fade(-.8f, .8f, 0xFFFFE27A.toInt(), 0xFFF0A93C.toInt())) }; 2 -> { val b = fill(0xFF9CC8EA.toInt()); dot(b, -.42f, .12f, .36f); dot(b, 0f, -.14f, .48f); dot(b, .46f, .14f, .34f); rect(b, -.78f, .05f, .8f, .48f, .21f) }
            3 -> for (k in 0..1) { path.rewind(); path.moveTo(-.85f, -.12f + k * .5f); path.cubicTo(-.4f, -.75f + k * .5f, -.1f, .35f + k * .5f, .85f, -.3f + k * .5f); c.drawPath(path, line(if (k == 0) 0xFF4FA6E2.toInt() else 0xFF37B8B0.toInt(), .24f)) }; 4 -> star(.86f); 5 -> flower(0f, 0f, .85f, PALETTE[6]); 6 -> { spark(0f, 0f, .8f); spark(.62f, -.6f, .32f, 0xFFFFD98A.toInt()); spark(-.6f, .6f, .26f, 0xFFFFD98A.toInt()) }
            else -> { path.rewind(); for (k in 0..44) { val a = k * .33f; val r = .06f + k * .0185f; val x = cos(a) * r; val y = sin(a) * r; if (k == 0) path.moveTo(x, y) else path.lineTo(x, y) }; c.drawPath(path, line(PALETTE[5], .17f)) } }
        c.restore(); val b = u * .17f; c.save(); c.translate(w / 2f + s * .42f, h * .46f); dot(fill(WHITE), 0f, 0f, b * 1.1f); dot(line(AMBER, b * .14f), 0f, 0f, b * 1.08f); c.scale(b * .72f, b * .72f)
        when (i % NAME_ENDS) { 0 -> for (k in -1..1) c.drawLine(-.8f + (if (k == 0) 0f else .3f), k * .5f, .75f - (if (k == 0) 0f else .15f), k * .5f, line(PALETTE[4], .24f)); 1 -> { c.drawArc(-.75f, -.7f, .55f, .9f, 180f, 170f, false, line(PALETTE[2], .24f)); poly(fill(PALETTE[2]), null, .2f, -.02f, .92f, -.02f, .56f, .55f) }; 2 -> { heartPath(path, .85f); c.drawPath(path, fill(PALETTE[0])) }; 3 -> note(-.05f, .05f, 1.35f, PALETTE[5]); 4 -> { oval(fill(PALETTE[3]), -.1f, .1f, .6f, .5f); rect(fill(PALETTE[3]), .1f, -.4f, .9f, -.02f, .1f); dot(fill(WHITE), -.1f, .1f, .2f) }; else -> { dot(fill(PALETTE[1]), 0f, 0f, .8f); for (x in 0..1) for (y in 0..1) dot(fill(NAVY), -.25f + x * .5f, -.25f + y * .5f, .13f) } }
        c.restore()
    }
    private fun star(r: Float) { path.rewind(); for (i in 0..9) { val a = i * PI2 / 10 - PI2 / 4; val q = if (i % 2 == 0) r else r * .56f; if (i == 0) path.moveTo(cos(a) * q, sin(a) * q) else path.lineTo(cos(a) * q, sin(a) * q) }; path.close(); c.drawPath(path, fade(-r, r, 0xFFFFE27A.toInt(), 0xFFF7B63F.toInt()).apply { pathEffect = CornerPathEffect(r * .2f) }) }

    /** Die Zeichen auf den Reitern. */
    fun tab(a: Area): Bitmap = done { mark(.74f) { when (a) {
        Area.BODY -> { val b = fill(0xFFB9B4C8.toInt()); dot(b, 0f, -.52f, .36f); rect(b, -.3f, -.18f, .3f, .55f, .2f); for (k in intArrayOf(-1, 1)) { c.drawLine(k * .26f, -.02f, k * .62f, .3f, line(0xFFB9B4C8.toInt(), .2f)); c.drawLine(k * .16f, .5f, k * .2f, .85f, line(0xFFB9B4C8.toInt(), .24f)) }; for (k in intArrayOf(-1, 1)) dot(fill(PLUM), k * .13f, -.52f, .05f) }
        Area.HAIR -> { dot(fill(0xFFF5C79C.toInt()), 0f, .18f, .62f); for (i in 0..6) { val an = PI.toFloat() * (1.02f + i * .16f); dot(fill(if (i % 2 == 0) 0xFF6E452B.toInt() else 0xFF84563A.toInt()), cos(an) * .6f, .08f + sin(an) * .6f, .3f) }; for (k in intArrayOf(-1, 1)) dot(fill(PLUM), k * .22f, .26f, .07f) }
        Area.FACE -> { dot(ball(0f, 0f, .85f, 0xFFF5C79C.toInt()), 0f, 0f, .84f); face(0f, -.02f, .34f, .16f, Mood.HAPPY, false) }
        Area.SUIT -> { poly(fade(-.8f, .8f, light(PALETTE[4], .1f), PALETTE[4]), CornerPathEffect(.12f), -.34f, -.75f, .34f, -.75f, .95f, -.35f, .68f, .06f, .46f, -.08f, .46f, .8f, -.46f, .8f, -.46f, -.08f, -.68f, .06f, -.95f, -.35f); c.drawArc(-.24f, -.95f, .24f, -.55f, 20f, 140f, false, line(CREAM, .1f)); dot(fill(AMBER), 0f, .05f, .2f) }
        Area.CAPE -> { shape(fade(-.8f, .9f, light(PALETTE[0], .08f), shade(PALETTE[0], .12f)), -.3f, -.72f, -.5f, -.1f, -.8f, .4f, -.85f, .78f, -.5f, .95f, -.3f, .7f, 0f, .86f, .3f, .7f, .5f, .95f, .85f, .78f, .8f, .4f, .5f, -.1f, .3f, -.72f); for (k in intArrayOf(-1, 1)) c.drawLine(k * .12f, -.55f, k * .32f, .6f, line(alpha(shade(PALETTE[0], .5f), .3f), .07f)); rect(fill(AMBER), -.34f, -.86f, .34f, -.6f, .13f) }
        Area.MASK -> { shape(fade(-.5f, .5f, light(PALETTE[5], .12f), PALETTE[5]), -.95f, -.32f, -.5f, -.62f, -.2f, -.5f, 0f, -.24f, .2f, -.5f, .5f, -.62f, .95f, -.32f, .95f, .2f, .5f, .62f, 0f, .18f, -.5f, .62f, -.95f, .2f, -.95f, -.32f); for (k in intArrayOf(-1, 1)) { oval(fill(WHITE), k * .44f, -.02f, .24f, .22f); dot(fill(PLUM), k * .42f, 0f, .11f) } }
        Area.EMBLEM -> { dot(fill(CREAM), 0f, 0f, .85f); dot(line(AMBER, .15f), 0f, 0f, .8f); for (i in 0..7) { val an = i * PI2 / 8; c.drawLine(cos(an) * .38f, sin(an) * .38f, cos(an) * .55f, sin(an) * .55f, line(PALETTE[0], .1f)) }; dot(fill(PALETTE[0]), 0f, 0f, .28f) }
        Area.PET -> { c.save(); c.translate(-.06f, .92f); Critter(Pet.CAT, 1.35f * u / 2 * .74f).let { q -> c.scale(2 / u / .74f, 2 / u / .74f); q.draw(c, Actor().apply { reset(0f, true) }, 40f, true) }; c.restore() }
        Area.POWER -> { spark(0f, 0f, .85f); spark(.66f, -.62f, .34f, PALETTE[3]); spark(-.64f, .62f, .3f, PALETTE[6]) }
        Area.NAME -> { poly(fill(PALETTE[3]), CornerPathEffect(.05f), -.4f, .3f, -.55f, .9f, .1f, .4f); rect(fill(PALETTE[3]), -.92f, -.68f, .92f, .48f, .3f); c.save(); c.translate(0f, -.1f); heartPath(path, .32f); c.drawPath(path, fill(WHITE)); c.restore() }
    } } }
    fun tab(t: Tab, film: Film, p: Panel): Bitmap = done { when (t) {
        Tab.CAST -> hero(film.lead, u * 1.02f, h * .5f + u * .62f)
        Tab.GUEST -> { val s = u * .74f / tall(p.guest); critter(p.guest, s, h * .5f + u * .38f, Mood.HAPPY) }
        Tab.PLACE -> mark(.8f) { c.withClip(Path().apply { addRoundRect(RectF(-.95f, -.75f, .95f, .8f), .22f, .22f, Path.Direction.CW) }) { rect(fade(-.8f, .3f, 0xFF7CC8F2.toInt(), 0xFFDDF3FA.toInt()), -1f, -1f, 1f, 1f, 0f); dot(fill(0xFFFFE684.toInt()), .5f, -.38f, .2f); poly(fill(0xFF8FB0DC.toInt()), CornerPathEffect(.1f), -1.1f, .5f, -.4f, -.5f, .3f, .5f); poly(fill(WHITE), CornerPathEffect(.05f), -.6f, -.2f, -.4f, -.5f, -.2f, -.2f, -.4f, -.12f); oval(fill(0xFF6FBF62.toInt()), .3f, .85f, 1.4f, .5f) } }
        Tab.DEED -> mark(.82f) { c.withRotation(-16f, -.7f, -.3f) { rect(fill(NAVY), -.85f, -.62f, .85f, -.34f, .06f); for (i in 0..3) poly(fill(CREAM), null, -.7f + i * .42f, -.62f, -.5f + i * .42f, -.62f, -.62f + i * .42f, -.34f, -.82f + i * .42f, -.34f) }; rect(fill(NAVY), -.85f, -.26f, .85f, .82f, .12f); c.save(); c.translate(0f, .3f); star(.40f); c.restore() }
        Tab.MOOD -> mark(.84f) { dot(ball(.34f, -.24f, .6f, 0xFF9CC8EA.toInt()), .36f, -.26f, .56f); face(.36f, -.26f, .22f, .1f, Mood.SAD, false); dot(line(CREAM, .1f), -.3f, .24f, .64f); dot(ball(-.3f, .24f, .64f, PALETTE[1]), -.3f, .24f, .62f); face(-.3f, .22f, .25f, .115f, Mood.HAPPY, false) }
        Tab.PROP -> { val q = PropArt(u * .56f).prop(p.prop); c.drawBitmap(q.bitmap, w / 2f - q.x, h * .5f + u * (if (p.prop in setOf(Prop.BALLOON, Prop.UMBRELLA, Prop.LANTERN, Prop.FLOWER, Prop.CAKE)) .37f else .28f) - q.y, null) }
        Tab.LIGHT -> mark(.84f) { for (i in 0..7) { val a = i * PI2 / 8; c.drawLine(.28f + cos(a) * .46f, -.28f + sin(a) * .46f, .28f + cos(a) * .62f, -.28f + sin(a) * .62f, line(AMBER, .1f)) }; dot(fill(0xFFFFD35C.toInt()), .28f, -.28f, .36f); val q = fill(0xFFB9D3EA.toInt()); dot(q, -.5f, .28f, .3f); dot(q, -.12f, .1f, .38f); dot(q, .3f, .3f, .28f); rect(q, -.8f, .22f, .58f, .58f, .18f); for (i in 0..2) c.drawLine(-.5f + i * .38f, .72f, -.56f + i * .38f, .9f, line(0xFF4FA6E2.toInt(), .09f)) }
    } }

    /** Die drei grossen Karten im Foyer. */
    fun foyer(which: Btn, hero: Hero?, film: Film?): Bitmap = done {
        val s = minOf(w / if (which == Btn.WORKSHOP) 1.36f else 1.2f, h.toFloat()); val by = h * .9f; val floor = h * .72f
        rect(fade(0f, h.toFloat(), 0xFF7A5E9E.toInt(), 0xFF4E3B70.toInt()), 0f, 0f, w.toFloat(), h.toFloat(), 0f); c.drawRect(0f, floor, w.toFloat(), h.toFloat(), fade(floor, h.toFloat(), 0xFFC98F5E.toInt(), 0xFF9A6540.toInt())); for (i in 0..6) c.drawLine(w * i / 6f, h.toFloat(), w * (.5f + (i / 6f - .5f) * .75f), floor, line(alpha(0xFF6B4429.toInt(), .35f), s * .008f))
        val light = fill(WHITE); light.shader = android.graphics.RadialGradient(w / 2f, h * .42f, s * .75f, intArrayOf(alpha(0xFFFFE7B0.toInt(), .62f), alpha(0xFFFFE7B0.toInt(), 0f)), null, android.graphics.Shader.TileMode.CLAMP); c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), light)
        when (which) {
            Btn.WORKSHOP -> { // Kleiderstange, Farbtöpfe und auf dem Podest der Held, an dem man zuletzt gearbeitet hat.
                c.drawLine(w * .5f - s * .56f, h * .2f, w * .5f + s * .56f, h * .2f, line(0xFF8A5E44.toInt(), s * .03f)); for ((i, x) in floatArrayOf(-.48f, -.32f, .34f, .5f).withIndex()) { c.save(); c.translate(w / 2f + x * s, h * .2f); c.scale(s * .15f, s * .15f); c.drawArc(-.2f, -.4f, .2f, .1f, 180f, 200f, false, line(0xFFD9CFE4.toInt(), .1f)); val col = PALETTE[intArrayOf(0, 3, 1, 6)[i]]; if (i % 2 == 0) shape(fade(0f, 2.2f, col, shade(col, .15f)), -.3f, .1f, -.5f, .9f, -.9f, 1.6f, -.95f, 2.2f, -.4f, 2.4f, .4f, 2.4f, .95f, 2.2f, .9f, 1.6f, .5f, .9f, .3f, .1f) else { poly(fade(0f, 2f, col, shade(col, .12f)), CornerPathEffect(.12f), -.4f, .1f, .4f, .1f, 1f, .6f, .7f, 1f, .5f, .9f, .5f, 2f, -.5f, 2f, -.5f, .9f, -.7f, 1f, -1f, .6f); dot(fill(CREAM), 0f, .9f, .22f) }; c.restore() }
                oval(fill(0xFF6B4429.toInt()), w / 2f, by, s * .34f, s * .075f); oval(fill(0xFFF3D9B0.toInt()), w / 2f, by - s * .03f, s * .34f, s * .075f); hero(hero ?: Hero.blank(1), s * .72f, by - s * .03f) { armR = 128f; armL = 40f }
                for (i in 0..2) { val x = w / 2f + s * (.44f + (i % 2) * .1f - (i / 2) * 1.0f); val y = by - (i % 2) * s * .05f; rect(fill(0xFFE4DFEE.toInt()), x - s * .06f, y - s * .1f, x + s * .06f, y, s * .015f); oval(fill(PALETTE[intArrayOf(4, 2, 0)[i]]), x, y - s * .1f, s * .06f, s * .02f) }
            }
            Btn.FILM -> { // Leinwand und Kamera.
                val sw = s * .92f; val sh = sw * 9 / 16; val x = (w - sw) / 2; val y = h * .12f; rect(fill(0xFF3A2C50.toInt()), x - s * .035f, y - s * .035f, x + sw + s * .035f, y + sh + s * .035f, s * .05f); c.withClip(Path().apply { addRoundRect(RectF(x, y, x + sw, y + sh), s * .03f, s * .03f, Path.Direction.CW) }) { val f = film?.takeIf { it.told.isNotEmpty() } ?: Film(1, listOf(hero ?: random(Hero.blank(1), 3)), OPENINGS); c.drawBitmap(still(f, f.told[0], sw.toInt() + 1), x, y, null) }
                c.save(); c.translate(w * .5f + s * .3f, by - s * .2f); c.scale(s * .2f, s * .2f); for (k in -1..1) c.drawLine(0f, .3f, k * .55f, 1.15f, line(0xFF4A3B66.toInt(), .13f)); rect(fade(-.5f, .4f, light(PALETTE[0], .1f), shade(PALETTE[0], .15f)), -.6f, -.42f, .62f, .42f, .16f); poly(fill(PLUM), CornerPathEffect(.05f), -.55f, -.12f, -1.05f, -.34f, -1.05f, .34f, -.55f, .12f); for (k in 0..1) { dot(fill(PLUM), -.25f + k * .62f, -.72f, .34f); dot(fill(AMBER), -.25f + k * .62f, -.72f, .2f); dot(fill(PLUM), -.25f + k * .62f, -.72f, .07f) }; dot(fill(CREAM), .3f, 0f, .15f); c.restore()
                c.save(); c.translate(w * .5f - s * .3f, by + s * .01f); val g = Critter(Guest.HEDGEHOG, s * .17f); g.draw(c, Actor().apply { reset(0f, true) }, 40f, true); c.restore()
            }
            else -> { // Das Regal mit Filmdosen und Plakaten.
                for (r in 0..1) { val y = h * (.44f + r * .37f); for (i in 0..2) { val x = w / 2f + (i - 1) * s * .33f; val col = PALETTE[(i * 2 + r * 3) % 7]; if ((i + r) % 2 == 0) { rect(fill(CREAM), x - s * .13f, y - s * .30f, x + s * .13f, y, s * .02f); rect(fade(y - s * .28f, y, light(col, .25f), col), x - s * .11f, y - s * .28f, x + s * .11f, y - s * .06f, s * .015f); c.save(); c.translate(x, y - s * .165f); c.scale(s * .07f, s * .07f); star(.9f); c.restore() } else { dot(ball(x, y - s * .125f, s * .13f, col), x, y - s * .125f, s * .125f); for (k in 0..4) dot(fill(alpha(PLUM, .45f)), x + cos(k * PI2 / 5) * s * .072f, y - s * .125f + sin(k * PI2 / 5) * s * .072f, s * .026f); dot(fill(CREAM), x, y - s * .125f, s * .022f) } }
                    rect(fade(y, y + s * .06f, 0xFFD9A56A.toInt(), 0xFF9A6540.toInt()), w / 2f - s * .56f, y, w / 2f + s * .56f, y + s * .05f, s * .015f) }
                c.save(); c.translate(w * .5f + s * .42f, by + s * .04f); Critter(Pet.MOUSE, s * .2f).draw(c, Actor().apply { reset(0f, false) }, 40f, true); c.restore()
            }
        }
    }
}
