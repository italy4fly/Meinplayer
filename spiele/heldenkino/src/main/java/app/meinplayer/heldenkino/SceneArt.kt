package app.meinplayer.heldenkino

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.core.graphics.createBitmap
import app.meinplayer.spiel.Sprite
import kotlin.math.sin

/** Die Truppe: Jede Figur wird in dieser Grösse einmal gemalt und dann in allen Bildern wieder eingesetzt. [u]: Bildpunkte je Bühnenmass. */
class Troupe(val u: Float) {
    private val puppets = object : LinkedHashMap<Hero, Puppet>(8, .75f, true) { override fun removeEldestEntry(e: Map.Entry<Hero, Puppet>) = size > 3 }
    private val critters = object : LinkedHashMap<Enum<*>, Critter>(8, .75f, true) { override fun removeEldestEntry(e: Map.Entry<Enum<*>, Critter>) = size > 8 }
    private val props = HashMap<Int, Sprite>()
    private val propArt = PropArt(u)
    /** Riesige Dinge werden auch gross gemalt, sonst wären ihre Ränder verschwommen. */
    private val bigArt by lazy(LazyThreadSafetyMode.NONE) { PropArt(u * BIG) }
    val fx = FxArt(u)
    // Name, Zeichen auf dem Blatt und Kraft ändern nichts am Aussehen der Puppe, darum wird sie dafür nicht neu gemalt.
    fun puppet(h: Hero): Puppet { val key = h.copy(name = 0, power = Power.WIND, pet = Pet.NONE); return puppets.getOrPut(key) { Puppet(key, TALL * u) } }
    fun critter(who: Enum<*>) = critters.getOrPut(who) { Critter(who, u) }
    fun prop(q: Prop, wear: Wear, big: Boolean = false) = props.getOrPut((q.ordinal * 3 + wear.ordinal) * 2 + if (big) 1 else 0) { (if (big) bigArt else propArt).prop(q, wear) }
}

private const val BIG = 2.4f

/** Die Kulisse eines Bildes. */
class Backdrop(val place: Place, val light: Light, u: Float) {
    private val art = PlaceArt(u, light)
    val scene = art.scene(place)
    val perch by lazy(LazyThreadSafetyMode.NONE) { art.perch(place) }
    val cover by lazy(LazyThreadSafetyMode.NONE) { art.cover(place) }
    val sails by lazy(LazyThreadSafetyMode.NONE) { art.sails() }
}

/** Setzt einen Augenblick aus [Frame] ins Bild. Die Leinwand hat ihren Nullpunkt oben links in der Bühne. */
class Stage(private val troupe: Troupe) {
    private val u = troupe.u; private val fx = troupe.fx
    private val frame = Frame()
    private var backdrop: Backdrop? = null
    // Ohne weiches Vergrössern bekämen die Berge Treppenstufen, sobald die Kamera näher kommt.
    private val soft = android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG)
    fun backdrop(p: Panel) = backdrop?.takeIf { it.place == p.place && it.light == p.light } ?: Backdrop(p.place, p.light, u).also { backdrop = it }

    /** @param t Schritte seit das Bild lebt, [act] ab wann die Handlung beginnt, [life] die Uhr für Atem, Wind und Wetter: Sie läuft weiter, auch wenn die Handlung stillsteht. */
    fun draw(c: Canvas, film: Film, p: Panel, t: Float, act: Float, calm: Boolean, life: Float = t) { play(p, film.lead.power, film.cast.size > 1, film.lead.pet != Pet.NONE, t, act, calm, frame); draw(c, film, p, frame, t, life, calm) }
    /** Malt alles, was in diesem Bild vorkommen wird, schon einmal im Verborgenen: Danach ruckelt nichts mehr. */
    fun warm(film: Film, p: Panel, act: Float) { val c = Canvas(createBitmap((WIDE * u).toInt(), (HIGH * u).toInt(), Bitmap.Config.RGB_565)); for (i in 0..8) draw(c, film, p, act - 100 + i * 56, act, false) }

    private fun draw(c: Canvas, film: Film, p: Panel, f: Frame, at: Float, time: Float, calm: Boolean) {
        val b = backdrop(p); val t = if (calm) 60f else time; val power = film.lead.power; fx.on(c)
        // Die Kamera kommt langsam näher, damit man die Gesichter sieht; wer hoch hinaus will, braucht den ganzen Himmel.
        val near = zoom(p.deed, at, calm); c.save(); c.scale(near, near, 8.2f * u, HIGH * u)
        c.drawBitmap(b.scene.bitmap, 0f, 0f, soft)
        if (p.place == Place.MEADOW) fx.put(b.sails, 3.15f, 3.55f, turn = t * .25f)
        if (p.deed == null) { fx.weather(p.place, p.light, t); c.restore(); return }
        fx.night(f.stars, t); fx.garland(f.garland, t)
        if (f.perch) fx.put(b.perch, 11.75f, 0f)
        fx.slide(power, f.slide, t); fx.wonder(reaction(power, p.place).wonder, power, f.wonder, t)
        val early = p.deed == Deed.SEARCH || p.deed == Deed.CARRY || p.deed == Deed.SLEEP || p.deed == Deed.RESCUE
        if (early) things(f, p)
        if (f.cover) fx.put(b.cover, 12.9f, 0f, turn = if (f.shaking > 0) 2.4f * f.shaking * sin(t * .4f) else 0f)
        if (f.friend.on) hero(c, film.cast[1], f.friend, t, calm)
        if (f.pet.on) critter(c, film.lead.pet, f.pet, t, calm, .5f)
        if (f.cushion > 0) fx.pillow(power, f.guest.x, f.guest.y + .02f, f.cushion)
        if (f.guest.on) critter(c, p.guest, f.guest, t, calm, .95f)
        if (f.muddle.on) { critter(c, Guest.MUDDLE, f.muddle, t, calm, .95f); fx.spin(f.muddle.x, f.muddle.y, f.spin, t) }
        hero(c, film.lead, f.hero, t, calm)
        if (!early) things(f, p)
        fx.flow(power, f, t); fx.glitter(f.glitterX, f.glitterY, f.glitter, t)
        // Beim Schlafen liegt eine Decke über allen, beim Ausruhen nur über dem Gast.
        if (f.blanket > 0) { if (p.deed == Deed.SLEEP) { fx.blanket(f.hero.x, f.blanket, .95f); if (f.friend.on) fx.blanket(f.friend.x, f.blanket, .95f) }; fx.blanket(f.guest.x, f.blanket, .3f + tall(p.guest) * .24f) }
        val head = f.guest.y + tall(p.guest)
        if (f.wish > 0) fx.wish(troupe.prop(p.prop, Wear.WHOLE), f.guest.x - .3f, head + 1.35f, f.wish)
        fx.steam(f.guest.x, head - .25f, f.steam, t)
        fx.hearts((f.hero.x + f.guest.x) / 2 + .3f, maxOf(head, 2.6f), f.hearts)
        if (f.dreams > 0) fx.dreams(f.guest.x + .5f, head + .1f, f.dreams, t)
        if (f.muddle.on && f.guest.on) fx.hearts(f.muddle.x, 2.8f, f.hearts)
        fx.confetti(f.confetti, t); fx.weather(p.place, p.light, t)
        if (p.light == Light.NIGHT) c.drawColor(0x24202A66); if (f.dim > 0) c.drawColor(((f.dim * 165).toInt() shl 24) or 0x1A1740)
        c.restore()
    }

    private fun things(f: Frame, p: Panel) { for (q in f.things) if (q.on) {
        if (q.y < .6f && q.size > .3f) fx.ground(q.x, q.y, .42f * q.size)
        val big = p.deed == Deed.CARRY || p.deed == Deed.MEND; val size = if (big) q.size / BIG else q.size
        fx.put(troupe.prop(q.prop, if (p.deed == Deed.MEND) Wear.MENDED else Wear.WHOLE, big), q.x, q.y, size, q.tilt, q.alpha)
        if (q.broken > 0) fx.put(troupe.prop(q.prop, Wear.TORN, big), q.x, q.y, size, q.tilt, q.broken)
    } }
    private fun hero(c: Canvas, h: Hero, o: Actor, t: Float, calm: Boolean) { fx.ground(o.x, o.y, .8f); c.save(); c.translate(o.x * u, (HIGH - GROUND - o.y) * u); troupe.puppet(h).draw(c, o, t, calm); c.restore() }
    private fun critter(c: Canvas, who: Enum<*>, o: Actor, t: Float, calm: Boolean, wide: Float) { fx.ground(o.x, o.y, wide); c.save(); c.translate(o.x * u, (HIGH - GROUND - o.y) * u); troupe.critter(who).draw(c, o, t, calm); c.restore() }
}

fun zoom(d: Deed?, at: Float, calm: Boolean) = 1 + (near(d) - 1) * if (calm) 1f else ramp(at, 60f, 260f)
private fun near(d: Deed?) = when (d) { null, Deed.FLY, Deed.PARTY -> 1f; Deed.MUDDLE, Deed.SEARCH, Deed.POWER -> 1.08f; Deed.RESCUE, Deed.CARRY -> 1.12f; Deed.MEET -> 1.2f; else -> 1.32f }

/** So hoch reicht ein Gast. Darüber schweben Herzen, Wünsche und Träume. */
fun tall(g: Guest) = when (g) { Guest.SNAIL, Guest.CLOUD, Guest.HEDGEHOG -> 1.5f; Guest.ROBOT, Guest.DRAGON -> 2.6f; Guest.TROLL -> 3.4f; Guest.MUDDLE -> 2.7f; else -> 1.9f }

/** Ein Bild aus dem Comic, fertig zum Aufkleben. [w]: Breite in Bildpunkten. */
fun still(film: Film, p: Panel, w: Int, troupe: Troupe = Troupe(w / WIDE)): Bitmap {
    val b = createBitmap(w, (w * HIGH / WIDE).toInt()); val act = 130f
    Stage(troupe).draw(Canvas(b), film, p, act + still(p.deed, p.mood), act, false); return b
}
