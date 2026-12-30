package app.meinplayer.heldenkino

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

/** Die Bühne jedes Bildes ist 16 breit und 9 hoch; [GROUND] ist die Höhe des Bodens von unten. */
const val WIDE = 16f
const val HIGH = 9f
const val GROUND = 1.45f
/** So gross ist ein Held auf der Bühne. */
const val TALL = 3.5f

/** Wie eine Figur in diesem Augenblick dasteht. [y] ist die Höhe über dem Boden. Arme: 0 hängt, 90 zeigt zur Seite, 180 nach oben. */
class Actor {
    var on = false; var x = 0f; var y = 0f; var size = 1f; var tilt = 0f; var squash = 0f; var right = true
    var armL = 8f; var armR = 8f; var stride = 0f; var sit = 0f; var mood = Mood.HAPPY; var lids = false; var wind = .2f; var alpha = 1f
    fun reset(at: Float, looksRight: Boolean) { on = true; x = at; y = 0f; size = 1f; tilt = 0f; squash = 0f; right = looksRight; armL = 8f; armR = 8f; stride = 0f; sit = 0f; mood = Mood.HAPPY; lids = false; wind = .2f; alpha = 1f }
}

class Thing { var on = false; var prop = Prop.KEY; var x = 0f; var y = 0f; var size = 1f; var tilt = 0f; var broken = 0f; var alpha = 1f
    fun put(p: Prop, x: Float, y: Float, size: Float = 1f, tilt: Float = 0f) { on = true; prop = p; this.x = x; this.y = y; this.size = size; this.tilt = tilt; broken = 0f; alpha = 1f }
}

/** Alles, was in einem Augenblick auf der Bühne zu sehen ist. Wird jedes Bild neu gefüllt und nie neu angelegt. */
class Frame {
    val hero = Actor(); val friend = Actor(); val pet = Actor(); val guest = Actor(); val muddle = Actor()
    val things = Array(3) { Thing() }
    /** Die Kraft fliesst von ([fromX], [fromY]) nach ([toX], [toY]). */
    var flow = 0f; var fromX = 0f; var fromY = 0f; var toX = 0f; var toY = 0f
    /** Die Rutsche oder Treppe vom hohen Platz hinunter. */
    var slide = 0f
    /** Das weiche Kissen unter dem Gast. */
    var cushion = 0f
    var perch = false; var cover = false; var shaking = 0f
    var wish = 0f; var hearts = 0f; var wonder = 0f; var spin = 0f; var garland = 0f; var confetti = 0f; var steam = 0f; var blanket = 0f; var dreams = 0f; var dim = 0f; var stars = 0f; var glitter = 0f; var glitterX = 0f; var glitterY = 0f
    fun reset() {
        hero.on = false; friend.on = false; pet.on = false; guest.on = false; muddle.on = false; for (t in things) t.on = false
        flow = 0f; slide = 0f; cushion = 0f; perch = false; cover = false; shaking = 0f; wish = 0f; hearts = 0f; wonder = 0f; spin = 0f; garland = 0f; confetti = 0f; steam = 0f; blanket = 0f; dreams = 0f; dim = 0f; stars = 0f; glitter = 0f
    }
}

/** Weich von 0 nach 1, während [t] von [a] nach [b] läuft. */
fun ramp(t: Float, a: Float, b: Float): Float { val k = ((t - a) / (b - a)).coerceIn(0f, 1f); return k * k * (3 - 2 * k) }
/** Kommt, bleibt und geht wieder. */
private fun bump(t: Float, a: Float, b: Float, soft: Float = 30f) = ramp(t, a, a + soft) * (1 - ramp(t, b - soft, b))
private fun lerp(a: Float, b: Float, k: Float) = a + (b - a) * k
private const val PERCH_X = 11.6f
const val PERCH_Y = 3.7f
private const val COVER_X = 12.9f
/** Was der Kuddelmuddel ausser dem ausgesuchten Ding noch durcheinanderwirbelt, je Ding zwei andere. */
private val MESS = Prop.entries.map { p -> listOf(Prop.TEDDY, Prop.BALL, Prop.BOOK).filter { it != p }.take(2) }

/** Der Augenblick, der im Comic steht: In ihm versteht man die Geschichte am besten. Gezählt ab dem Beginn der Handlung. */
fun still(deed: Deed?, mood: Mood): Float = when (deed) {
    null -> 0f; Deed.MEET -> 60f; Deed.SEARCH -> 178f; Deed.RESCUE -> 160f; Deed.COMFORT -> if (mood == Mood.ANGRY) 90f else 175f; Deed.MEND -> 120f; Deed.CARRY -> 190f; Deed.GIVE -> 100f
    Deed.POWER -> 215f; Deed.FLY -> 175f; Deed.MUDDLE -> 95f; Deed.PARTY -> 128f; Deed.SLEEP -> 260f
}

/**
 * Die Schauspielkunst: Wer steht wann wo und macht was. Nur Zahlen, kein Bild, und zum selben Zeitpunkt immer dasselbe.
 * @param t Schritte seit das Bild lebt
 * @param act ab wann die Handlung beginnt
 */
fun play(p: Panel, power: Power, friend: Boolean, pet: Boolean, t: Float, act: Float, calm: Boolean, f: Frame) {
    f.reset()
    val a = t - act
    lead(p, t, a, calm, f.hero)
    if (friend) { lead(p, t - 16, a - 16, calm, f.friend); beside(p, t, a, f.friend) }
    if (pet) follow(p, t, a, calm, f)
    guest(p, power, t, a, calm, f)
    if (p.guest == Guest.MUDDLE && p.deed == Deed.MUDDLE) { copy(f.guest, f.muddle); f.guest.on = false }
    things(p, power, t, a, calm, f)
}

private fun copy(a: Actor, b: Actor) { b.on = a.on; b.x = a.x; b.y = a.y; b.size = a.size; b.tilt = a.tilt; b.squash = a.squash; b.right = a.right; b.mood = a.mood; b.lids = a.lids; b.alpha = a.alpha }

/** Wo der Held nach dem Hereinfliegen landet. */
private fun home(p: Panel) = when (p.deed) { Deed.MUDDLE -> 4.8f; Deed.CARRY -> 5.2f; Deed.PARTY -> 5.4f; Deed.SLEEP -> 5.6f; Deed.SEARCH -> 4.8f; Deed.MEND -> 5.4f; null -> 5.6f; else -> 5f }
private fun walk(o: Actor, to: Float, t: Float, a: Float, b: Float) {
    // Die Arme schwingen beim Gehen mit und lösen sich weich aus dem, was sie gerade taten.
    val k = ramp(t, a, b); if (t in a..b) { val w = bump(t, a, b, 14f); o.stride = sin((t - a) * .24f) * w; o.armL = lerp(o.armL, 10 + 26 * abs(o.stride), w); o.armR = lerp(o.armR, 10 + 20 * abs(o.stride), w); o.y += abs(sin((t - a) * .24f)) * .09f * w }
    o.x = lerp(o.x, to, k)
}
private fun hop(o: Actor, t: Float, from: Float, to: Float, high: Float, shift: Float = 0f) { if (t in from..to) { val s = sin((t - from) * .115f + shift).coerceAtLeast(0f); o.y += s * high * bump(t, from, to, 20f); o.squash += (if (s == 0f) .05f else -.03f) * bump(t, from, to, 20f) } }

private fun lead(p: Panel, t: Float, a: Float, calm: Boolean, o: Actor) {
    o.reset(home(p), true)
    // Mit einem weiten, ruhigen Bogen herein; ohne Bewegung steht er einfach schon da.
    if (!calm && t < 110) {
        val k = ramp(t, 0f, 100f); o.x = lerp(-2.6f, home(p), k); o.y = 3.1f * (1 - k) * (1 - k * .2f) + sin(k * PI.toFloat()) * .5f
        o.tilt = 26f * (1 - ramp(t, 40f, 98f)); o.armR = lerp(120f, 8f, ramp(t, 55f, 105f)); o.armL = lerp(40f, 8f, ramp(t, 55f, 105f)); o.wind = lerp(1f, .2f, ramp(t, 60f, 110f)); o.squash = .1f * bump(t, 94f, 110f, 8f)
    }
    o.mood = if (a < 20 && p.mood in SAD && p.deed in FEELS) Mood.SAD else Mood.HAPPY
    if (a < 0 || p.deed == null) return
    when (p.deed) {
        Deed.MEET -> { val w = bump(a, 0f, 130f); o.armR = lerp(o.armR, 150f + sin(a * .16f) * 18f, w); walk(o, 7.3f, a, 120f, 195f); hop(o, a, 205f, 300f, .5f) }
        Deed.SEARCH -> { val w = bump(a, 10f, 175f); o.armR = lerp(o.armR, 102f, w); o.armL = lerp(o.armL, 40f, w); o.wind = .2f + .5f * w; hop(o, a, 235f, 330f, .4f) }
        Deed.RESCUE -> { val w = bump(a, 10f, 250f); o.armR = lerp(o.armR, 128f, w); o.armL = lerp(o.armL, 50f, w); o.wind = .2f + .5f * w; hop(o, a, 265f, 350f, .4f) }
        Deed.COMFORT -> {
            walk(o, if (p.mood == Mood.AMAZED || p.mood == Mood.HAPPY) 7.6f else 8.5f, a, 0f, 80f)
            when (p.mood) {
                Mood.HAPPY -> hop(o, a, 90f, 330f, .8f); Mood.SAD -> { val w = ramp(a, 85f, 130f); o.armR = lerp(o.armR, 84f, w); o.tilt = 7f * w }
                Mood.AFRAID -> { val w = ramp(a, 85f, 130f); o.armR = lerp(o.armR, 62f, w); o.tilt = 3f * w }
                Mood.ANGRY -> { val w = bump(a, 110f, 330f); val b = .5f - .5f * cos((a - 110) * 2 * PI.toFloat() / 110); o.armL = lerp(o.armL, 20 + 75 * b, w); o.armR = lerp(o.armR, 20 + 75 * b, w); o.squash = -.05f * b * w }
                Mood.AMAZED -> { val w = ramp(a, 85f, 130f); o.armR = lerp(o.armR, 140f, w); o.mood = Mood.AMAZED }
                Mood.TIRED -> { val w = bump(a, 85f, 170f); o.armR = lerp(o.armR, 80f, w); o.armL = lerp(o.armL, 60f, w); o.tilt = 6f * w }
            }
        }
        Deed.MEND -> { walk(o, 6.3f, a, 0f, 45f); val w = bump(a, 45f, 205f); o.armR = lerp(o.armR, 74f + 16f * sin(a * .22f), w); o.armL = lerp(o.armL, 30f, w); hop(o, a, 235f, 330f, .5f) }
        Deed.CARRY -> { val w = bump(a, 45f, 330f); val go = ramp(a, 105f, 285f); o.armR = lerp(o.armR, 150f, w); o.armL = lerp(o.armL, 135f, w); if (a in 105f..285f) { o.stride = sin(a * .13f); o.y = abs(sin(a * .13f)) * .1f }; o.x += 2f * go; o.squash = .07f * bump(a, 35f, 75f, 14f) }
        Deed.GIVE -> { walk(o, 7.8f, a, 40f, 110f); val w = bump(a, 8f, 185f, 24f); o.armR = lerp(o.armR, 82f, w); hop(o, a, 230f, 320f, .4f) }
        Deed.POWER -> { val w = bump(a, 5f, 215f); o.armR = lerp(o.armR, 118f, w); o.armL = lerp(o.armL, 120f, w); o.y = .35f * w; o.wind = .2f + .8f * w; hop(o, a, 250f, 340f, .4f) }
        Deed.FLY -> { walk(o, 7.7f, a, 0f, 55f); round(o, a, 0f); val w = bump(a, 48f, 325f, 24f); o.armR = lerp(o.armR, 100f, w); o.armL = lerp(o.armL, 128f, w); o.wind = .2f + .8f * w }
        Deed.MUDDLE -> { val w = bump(a, 25f, 170f); o.armR = lerp(o.armR, 118f, w); o.armL = lerp(o.armL, 100f, w); if (a in 40f..150f) o.mood = Mood.AMAZED; walk(o, 6f, a, 175f, 235f); hop(o, a, 260f, 360f, .4f) }
        Deed.PARTY -> { val w = ramp(a, 0f, 30f); hop(o, a, 0f, 9999f, if (calm) 0f else .75f); o.armL = lerp(o.armL, 150f + 14f * sin(a * .1f), w); o.armR = lerp(o.armR, 150f - 14f * sin(a * .1f), w); o.wind = .2f + .2f * w }
        Deed.SLEEP -> { walk(o, 6.4f, a, 0f, 50f); o.sit = ramp(a, 60f, 110f); if (a > 60) o.mood = Mood.TIRED; o.lids = a > 170; o.tilt = 5f * ramp(a, 150f, 210f); o.armR = lerp(o.armR, 30f, o.sit); o.armL = lerp(o.armL, 24f, o.sit) }
    }
}
private val SAD = setOf(Mood.SAD, Mood.AFRAID, Mood.ANGRY)
/** Nur bei diesen Taten schaut der Held zuerst besorgt: Er merkt, wie es dem Gast geht. */
private val FEELS = setOf(Deed.COMFORT, Deed.MEET, Deed.GIVE)

/** Die grosse Runde beim Fliegen, für beide dieselbe, damit die Hände zusammenbleiben. */
private fun round(o: Actor, a: Float, shift: Float) {
    if (a < 60) return
    val k = ramp(a, 60f, 320f); val w = 2 * PI.toFloat() * k
    o.x += -4.4f * sin(w) ; o.y += 1.9f * (1 - cos(w)) + shift; o.tilt = -9f * cos(w) * bump(a, 60f, 320f)
}

/** Der zweite Held macht dasselbe, einen Atemzug später und mit etwas Abstand. */
private fun beside(p: Panel, t: Float, a: Float, o: Actor) {
    o.x -= if (p.deed == Deed.COMFORT) 2.1f else 1.9f
    if (p.deed == Deed.COMFORT && p.mood != Mood.ANGRY && p.mood != Mood.HAPPY) o.armR = o.armR.coerceAtMost(30f)
    if (p.deed == Deed.CARRY) { o.armL = 8f; o.armR = lerp(8f, 120f, bump(a, 45f, 330f)) }
}

private fun follow(p: Panel, t: Float, a: Float, calm: Boolean, f: Frame) {
    val o = f.pet; val h = f.hero; o.reset(home(p) - if (f.friend.on) 3.3f else 1.75f, true)
    if (!calm && t < 150) { val k = ramp(t, 45f, 145f); o.x = lerp(-1.5f, o.x, k); o.y = abs(sin(t * .16f)) * .42f * (1 - ramp(t, 130f, 150f)) }
    if (p.deed == null || a < 0) return
    if (p.deed == Deed.FLY) { o.right = h.x > o.x; if (a in 80f..300f) o.mood = Mood.AMAZED; hop(o, a, 300f, 360f, .5f); return }
    // Wo der Held hingeht, geht auch das Tier hin, etwas später.
    val gone = h.x - home(p); if (gone > .05f && p.deed != Deed.SLEEP) { val k = ramp(a, 50f, 210f); o.x += gone * k; if (a in 50f..210f) o.y = abs(sin(a * .13f)) * .22f * bump(a, 50f, 210f) }
    if (p.deed == Deed.PARTY) hop(o, a, 0f, 9999f, if (calm) 0f else .6f, 1.7f) else if (p.deed == Deed.SLEEP) { o.lids = a > 150; o.x += .5f * ramp(a, 0f, 60f) } else hop(o, a, 250f, 340f, .5f, .8f)
}

private fun guest(p: Panel, power: Power, t: Float, a: Float, calm: Boolean, f: Frame) {
    val o = f.guest
    o.reset(when (p.deed) { Deed.SEARCH -> 8.9f; Deed.RESCUE -> PERCH_X; Deed.POWER -> 7.9f; Deed.CARRY -> 9.6f; Deed.MUDDLE -> 7.2f; Deed.SLEEP -> 8.7f; Deed.PARTY -> 9.6f; null -> 10.4f; else -> 10.4f }, false)
    o.mood = if (p.deed == Deed.SEARCH) Mood.SAD else if (p.deed == Deed.RESCUE) Mood.AFRAID else if (p.deed == Deed.PARTY) Mood.HAPPY else if (p.deed == Deed.SLEEP) Mood.TIRED else p.mood
    // Jedes Gefühl hat auch seine eigene Haltung, damit man es nicht nur am Gesicht sieht.
    if (a < 60 && !calm) when (o.mood) {
        Mood.AFRAID -> o.x += sin(t * .55f) * .025f; Mood.ANGRY -> { f.steam = 1 - ramp(a, 30f, 60f); o.squash = .03f * sin(t * .1f) }; Mood.SAD -> { o.squash = .05f; o.tilt = 3f }; Mood.HAPPY -> hop(o, t, 0f, 9999f, .18f); else -> Unit
    }
    // Der Kuddelmuddel als Gast ist erst da, wenn er hereinwirbelt.
    if (p.deed == Deed.MUDDLE && p.guest == Guest.MUDDLE) { muddler(o, a, f); f.hearts = ramp(a, 260f, 380f); return }
    // Wer oben festsitzt, sitzt dort schon, bevor der Held kommt.
    if (a < 0 && p.deed != Deed.RESCUE || p.deed == null) return
    when (p.deed) {
        Deed.MEET -> { if (a > 70) o.mood = Mood.HAPPY; o.armL = 10 + 120 * bump(a, 60f, 190f); walk(o, 9.7f, a, 120f, 195f); o.armL = max(o.armL, 80 * ramp(a, 200f, 230f)); hop(o, a, 205f, 330f, .5f, .9f); f.hearts = ramp(a, 200f, 340f) }
        Deed.SEARCH -> { if (a > 125) { o.mood = if (a < 235) Mood.AMAZED else Mood.HAPPY; o.right = a < 215 }; hop(o, a, 240f, 345f, .55f) }
        Deed.RESCUE -> {
            f.perch = true; val k = ramp(a, 85f, 240f); o.x = lerp(PERCH_X, 8.6f, k)
            // Rutschen und Treppen führen schräg hinunter; auf einem Kissen schwebt man in einem Bogen.
            val soft = power == Power.WIND || power == Power.WATER
            o.y = PERCH_Y * (1 - k) + if (soft) sin(k * PI.toFloat()) * .5f else if (power == Power.LIGHT || power == Power.MUSIC) abs(sin(k * PI.toFloat() * 5)) * .32f else sin(k * PI.toFloat()) * .12f
            if (soft) f.cushion = bump(a, 40f, 262f, 40f) else f.slide = ramp(a, 25f, 85f) * (1 - ramp(a, 285f, 340f))
            if (a > 45) o.mood = if (a < 205) Mood.AMAZED else Mood.HAPPY; hop(o, a, 262f, 350f, .5f); f.hearts = ramp(a, 262f, 380f)
        }
        Deed.COMFORT -> when (p.mood) {
            Mood.HAPPY -> { o.x = lerp(o.x, 10f, ramp(a, 0f, 60f)); hop(o, a, 90f, 330f, .8f, PI.toFloat()); f.hearts = ramp(a, 120f, 330f) }
            Mood.SAD -> { val w = ramp(a, 95f, 140f); o.tilt = lerp(o.tilt, -7f, w); o.armL = 60f * w; if (a > 190) o.mood = Mood.HAPPY; f.hearts = ramp(a, 150f, 340f) }
            Mood.AFRAID -> { o.armL = 62f * ramp(a, 85f, 130f); if (a in 0f..150f && !calm) o.x += sin(t * .55f) * .025f * (1 - ramp(a, 90f, 150f)); if (a > 180) o.mood = Mood.HAPPY; f.hearts = ramp(a, 200f, 340f) }
            Mood.ANGRY -> { f.steam = 1 - ramp(a, 80f, 130f); val w = bump(a, 110f, 330f); val b = .5f - .5f * cos((a - 110) * 2 * PI.toFloat() / 110); o.squash = -.09f * b * w; o.armL = 60 * b * w; if (a > 215) o.mood = Mood.HAPPY }
            Mood.AMAZED -> { f.stars = ramp(a, 40f, 140f); if (a > 240) o.mood = Mood.HAPPY }
            Mood.TIRED -> { o.sit = ramp(a, 60f, 110f); f.blanket = ramp(a, 95f, 150f); o.lids = a > 170; f.dreams = ramp(a, 190f, 230f) }
        }
        Deed.MEND -> { if (a > 190) o.mood = Mood.HAPPY; hop(o, a, 215f, 330f, .55f); f.hearts = ramp(a, 230f, 340f) }
        Deed.CARRY -> { o.mood = Mood.HAPPY; val go = ramp(a, 105f, 285f); o.x += 2f * go; o.armL = 140 * bump(a, 45f, 330f); if (a in 105f..285f) o.y = abs(sin(a * .13f + 1)) * .1f; o.squash = .07f * bump(a, 35f, 75f, 14f) }
        Deed.GIVE -> { if (a > 125) o.mood = if (a < 170) Mood.AMAZED else Mood.HAPPY; hop(o, a, 200f, 320f, .55f); f.hearts = ramp(a, 180f, 340f) }
        Deed.POWER -> { o.right = true; o.mood = if (a < 60) p.mood else if (a < 235) Mood.AMAZED else Mood.HAPPY; hop(o, a, 245f, 345f, .5f) }
        Deed.FLY -> { walk(o, 9.9f, a, 0f, 55f); round(o, a, -.15f); o.armL = 96 * bump(a, 48f, 325f, 24f); o.mood = if (a < 60) p.mood else if (a < 150) Mood.AMAZED else Mood.HAPPY; f.hearts = ramp(a, 300f, 380f) }
        Deed.MUDDLE -> {
            o.right = true; if (a in 20f..170f) o.mood = Mood.AMAZED else if (a > 170) o.mood = Mood.HAPPY; hop(o, a, 260f, 350f, .4f); muddler(f.muddle, a, f)
            f.hearts = ramp(a, 260f, 380f)
        }
        Deed.PARTY -> { hop(o, a, 0f, 9999f, if (calm) 0f else .75f, PI.toFloat()); o.armL = lerp(o.armL, 130f, ramp(a, 0f, 30f)); f.hearts = 0f }
        Deed.SLEEP -> { o.sit = ramp(a, 60f, 110f); o.lids = a > 140; o.tilt = -5f * ramp(a, 150f, 210f); f.blanket = ramp(a, 110f, 170f); f.dreams = ramp(a, 190f, 240f) }
    }
}

/** Er dreht sich herein, wird langsamer, schämt sich ein bisschen und gehört dann dazu. */
private fun muddler(o: Actor, a: Float, f: Frame) {
    o.reset(lerp(18f, 11.8f, ramp(a, 0f, 80f)), false); f.spin = bump(a, -40f, 190f, 50f); o.y = .35f * f.spin
    o.mood = if (a < 150) Mood.HAPPY else if (a < 235) Mood.AMAZED else Mood.HAPPY; o.x -= .3f * ramp(a, 200f, 260f); hop(o, a, 275f, 370f, .5f)
}

private fun things(p: Panel, power: Power, t: Float, a: Float, calm: Boolean, f: Frame) {
    val q = f.things[0]; val h = f.hero; val g = f.guest
    // Die Kraft kommt aus der erhobenen Hand.
    f.fromX = h.x + 1.25f; f.fromY = h.y + 2f
    when (p.deed) {
        null -> Unit
        Deed.MEET -> q.put(p.prop, 13.1f, 0f, .95f)
        Deed.SEARCH -> {
            f.cover = true; f.wish = bump(t, 20f, max(a, 0f) + 9999f) * (1 - ramp(a, 110f, 140f))
            f.flow = bump(a, 25f, 165f); f.toX = COVER_X; f.toY = 1.1f; f.shaking = if (calm) 0f else bump(a, 95f, 165f, 20f)
            val up = ramp(a, 135f, 190f); val over = ramp(a, 200f, 262f)
            if (a > 130) q.put(p.prop, lerp(COVER_X, g.x + .95f, over), lerp(lerp(.3f, 2.6f, up), 1f + g.y, over) + sin(over * PI.toFloat()) * .5f, lerp(.5f, 1f, up), if (calm) 0f else sin(a * .1f) * 6 * (1 - over))
            f.glitter = bump(a, 140f, 260f); f.glitterX = q.x; f.glitterY = q.y + .5f
        }
        Deed.RESCUE -> { q.put(p.prop, 14.1f, 0f, .9f); f.flow = bump(a, 15f, 245f); f.toX = g.x; f.toY = g.y + if (f.cushion > 0) .1f else 1f }
        Deed.COMFORT -> { q.put(p.prop, 13f, 0f, .9f); if (p.mood == Mood.TIRED) q.x = 12.7f }
        Deed.MEND -> { val fix = ramp(a, 170f, 205f); q.put(p.prop, 8.25f, .06f + .25f * bump(a, 200f, 245f, 20f), 1.75f, if (calm) 0f else sin(a * .22f) * 1.5f * bump(a, 50f, 190f)); q.broken = 1 - fix; f.glitter = bump(a, 50f, 260f); f.glitterX = 8.25f; f.glitterY = 1.1f }
        Deed.CARRY -> {
            val up = ramp(a, 45f, 95f) * (1 - ramp(a, 300f, 335f)); val x = 7.5f + 2f * ramp(a, 105f, 285f)
            q.put(p.prop, x, 2.35f * up, 2.7f, if (calm) 0f else sin(a * .065f) * 4f * up)
        }
        Deed.GIVE -> { val over = ramp(a, 125f, 175f); val s = if (a < 0) 0f else ramp(a, 5f, 40f); if (s > 0) q.put(p.prop, lerp(h.x + 1.15f, g.x - .85f, over), lerp(h.y + .95f, g.y + .7f, over) + sin(over * PI.toFloat()) * .3f, 1.05f * s); f.glitter = bump(a, 5f, 80f); f.glitterX = q.x; f.glitterY = q.y + .5f }
        Deed.POWER -> { q.put(p.prop, 14.4f, 0f, .8f); f.flow = bump(a, 10f, 205f); f.toX = 11.6f; f.toY = 1.3f; f.wonder = ramp(a, 65f, 215f); f.glitter = bump(a, 60f, 320f, 50f); f.glitterX = 11.6f; f.glitterY = 1.6f }
        Deed.FLY -> { q.put(p.prop, 13.1f, 0f, .95f); f.glitter = bump(a, 70f, 310f, 40f); f.glitterX = h.x - .8f; f.glitterY = h.y + .8f }
        Deed.MUDDLE -> for (i in 0..2) {
            // Zuerst steht alles in einer Reihe, dann fliegt es im Kreis, und zum Schluss steht es wieder da.
            val thing = f.things[i]; val rest = 8.7f + i * 1.15f; val w = bump(a, 50f + i * 8, 205f + i * 12, 45f); val turn = a * .055f + i * 2.1f
            thing.put(if (i == 0) p.prop else MESS[p.prop.ordinal][i - 1], lerp(rest, 9.6f + cos(turn) * 2.6f, w), lerp(0f, 2.9f + sin(turn) * 1.25f, w), .85f, if (calm) 0f else 40 * sin(turn) * w)
        }
        Deed.PARTY -> { q.put(p.prop, 7.5f, 0f, 1.35f); f.garland = ramp(a, -110f, -20f); f.confetti = ramp(a, -20f, 40f); if (power == Power.MUSIC) f.flow = 0f }
        Deed.SLEEP -> { q.put(p.prop, 10.6f, 0f, .85f); f.dim = .42f * ramp(a, 60f, 260f) }
    }
}
