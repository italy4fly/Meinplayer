package app.meinplayer.inselretter

import android.graphics.Canvas
import app.meinplayer.spiel.Brush
import app.meinplayer.spiel.PALETTE
import app.meinplayer.spiel.Sprite
import app.meinplayer.spiel.WHITE
import app.meinplayer.spiel.alpha

/** Wer im Heldenkino einen Helden hat, bekommt ihn auch auf den Inseln zu Besuch. Hier steht nur, was die Inseln von ihm wissen müssen. */
interface Guest {
    val name: String
    /** Der Nullpunkt liegt zwischen den Füssen, [size] ist die Höhe. */
    fun draw(c: Canvas, size: Float, time: Float, waves: Boolean, sleeps: Boolean, calm: Boolean)
}

/** Ein Wagen in allen Ansichten. [side] und [front] stehen in der Reihenfolge von [LOOKS]. */
class Car(val who: Helper, val paint: Int, val side: List<Sprite>, val front: List<Sprite>, val back: Sprite, val wheel: Sprite, val radius: Float, val axle: Float)
private val LOOKS = listOf(Mood.WAIT, Mood.HAPPY, Mood.THINK, Mood.SLEEP)

/** Eine Insel, fertig gemalt: das Land und alles, was darauf steht oder wartet. */
class Cast(val isle: Isle, val land: Sprite, val stand: List<Sprite?>, val beasts: List<List<Sprite>>, val wishes: List<List<Sprite>>, val signs: List<Sprite?>)

private class BubbleArt(val u: Float) : Brush() {
    fun make(w: Float, h: Float, tail: Boolean = true, draw: BubbleArt.(Canvas) -> Unit) = sprite((w + .16f) * u, (h + .30f) * u, (w / 2 + .08f) * u, (h + .20f) * u) { c.scale(u, u)
        for (pass in 0..1) { val q = fill(if (pass == 0) alpha(0xFF2A4A5A.toInt(), .28f) else WHITE); val o = if (pass == 0) .022f else 0f; rect(q, -w / 2, -h - .12f + o, w / 2, -.12f + o, minOf(.17f, h * .45f)); if (tail) { path.rewind(); path.moveTo(-.09f, -.15f + o); path.lineTo(.09f, -.15f + o); path.quadTo(.03f, -.06f + o, .0f, .0f + o); path.quadTo(-.03f, -.06f + o, -.09f, -.15f + o); c.drawPath(path, q) } else { dot(q, -.06f, -.075f + o, .045f); dot(q, -.11f, .0f + o, .028f) } }
        this@BubbleArt.draw(c) }
    fun put(s: Sprite, x: Float, y: Float, k: Float = 1f) { c.save(); c.translate(x, y); c.scale(k / u, k / u); c.drawBitmap(s.bitmap, -s.x, -s.y, null); c.restore() }
    fun heart(x: Float, y: Float, r: Float) { c.save(); c.translate(x, y); app.meinplayer.spiel.heartPath(path, r); c.drawPath(path, fade(-r, r, 0xFFFF9FA8.toInt(), PALETTE[0])); c.restore() }
    fun dots() { for (i in -1..1) dot(fill(0xFF9A8FB4.toInt()), i * .13f, -.34f, .045f) }
}

/** Der Malkasten für eine Gegend und eine Grösse. Er malt nur im Hintergrund und merkt sich jedes Teil, darum ist beim Bauen nach jedem Strich nur das Land neu zu malen. */
class Kit(val u: Float, val land: Land) {
    val art = IsleArt(u, land); val crew = CrewArt(u); private val bubbles = BubbleArt(u)
    /** Der Hintergrund legt hinein, während die Bühne herausnimmt. */
    private val made = java.util.concurrent.ConcurrentHashMap<Any, Sprite>()
    private fun part(key: Any, make: () -> Sprite) = made[key] ?: make().also { made[key] = it }

    fun cast(isle: Isle) = Cast(isle, art.land(isle, true), List(CELLS) { i -> val g = isle.grounds[i]; art.run { if (g in TALL) part(g to if (g == Ground.TREE || g == Ground.EARTH || g == Ground.HOUSE) i % 12 else if (g == Ground.ROCK) i % 2 else 0) { stand(g, i)!! } else null } },
        isle.friends.map { f -> LOOKS.map { m -> beast(f.beast, m) } }, isle.friends.map { f -> List(f.n) { wish(f, it + 1, isle) } },
        List(CELLS) { i -> isle.friends.firstOrNull { it.home == i }?.let { f -> part("schild" to f.beast) { bubbles.make(.36f, .36f) { put(crew.beast(f.beast, Mood.HAPPY), 0f, -.155f, .40f) } } } })
    fun beast(b: Beast, m: Mood) = part(b to m) { crew.beast(b, m) }
    fun car(h: Helper, paint: Int) = Car(h, paint, LOOKS.map { part(listOf(h, paint, it)) { crew.car(h, View.SIDE, PALETTE[paint], it) } }, LOOKS.map { part(listOf(h, paint, it, 1)) { crew.car(h, View.FRONT, PALETTE[paint], it) } }, part(listOf(h, paint)) { crew.car(h, View.BACK, PALETTE[paint]) }, part("rad" to h) { crew.wheel(h) }, crew.radius(h) * u, crew.axle(h) * u)

    /** Die Blase über dem Tier zeigt, was es möchte: ein Herz für Besuch, sein Haus oder genau so viele Dinge, wie noch fehlen. */
    private fun wish(f: Friend, n: Int, isle: Isle) = part(Triple(f.wish, n, f.home.coerceAtLeast(0) % 3)) { val g = f.wish.goods
        if (g == null) bubbles.make(.44f, .42f) { if (f.wish == Wish.HOME) put(art.house(f.home), 0f, -.17f, .36f) else heart(0f, -.32f, .13f) }
        else { val top = minOf(n, 3); val rows = if (n > 3) 2 else 1; val s = art.goods(g, .105f); bubbles.make(.16f + .27f * top, .14f + .27f * rows) { for (i in 0 until n) { val row = i / 3; val here = if (row == 0) top else n - 3; put(s, (i % 3 - (here - 1) / 2f) * .27f, -.12f - .07f - .135f - (rows - 1 - row) * .27f) } } } }
    /** Was dem Helfer durch den Kopf geht, wenn es nicht weitergeht: wer hier helfen könnte, die Kurbel, oder einfach hm. */
    fun thought(g: Ground?) = part("hm" to g) { val h = Helper.entries.firstOrNull { it.skill == g || g == Ground.FERRY && it == Helper.OTTER }; bubbles.make(if (h == Helper.IBEX) .62f else .54f, if (h == Helper.IBEX) .62f else .48f, false) { if (h != null) put(crew.head(h), 0f, if (h == Helper.IBEX) -.34f else -.34f, .86f) else if (g == Ground.DRAW) put(art.crank(), .19f, -.17f, .72f) else dots() } }
    fun goods(g: Goods) = part(g) { art.goods(g, .10f) }
    fun open() = part("offen") { art.mound(true) }; fun lamp() = part("licht") { art.lamp() }; fun fog(i: Int) = part("nebel" to i) { art.fog(i) }; fun raft() = part("floss") { art.raft() }
    fun raised(left: Boolean) = part("hoch" to left) { art.raised(left) }; fun lowered() = part("unten") { art.lowered(true) }; fun plank(across: Boolean) = part("steg" to across) { art.bridge(across) }; fun meadow() = part("wiese") { art.patch() }
    fun heart() = part("herz") { art.heart(u * .11f) }; fun puff() = part("staub") { art.puff(u * .10f) }; fun foam() = part("schaum") { art.foam() }; fun shine() = part("schein") { art.glow(u * .8f, 0xFFFFE9A8.toInt(), .8f) }; fun shadow() = part("wolke") { art.shadow() }; fun petal(i: Int) = part("blatt" to i) { art.petal(i) }
    fun gull() = part("moewe") { art.gull() }
    /** Alles, was plötzlich gebraucht wird, liegt schon bereit: Während der Fahrt wird nie gemalt. */
    fun warm(isle: Isle): Kit { heart(); puff(); foam(); shine(); shadow(); gull(); for (i in 0..5) petal(i); for (g in Goods.entries) goods(g); for (g in listOf(null, Ground.WATER, Ground.TREE, Ground.ROCK, Ground.EARTH, Ground.FOG, Ground.DRAW, Ground.FERRY, Ground.LAND)) thought(g)
        val all = isle.grounds; if (Ground.EARTH in all) open(); if (Ground.FOG in all) { lamp(); fog(0); fog(1) }; if (Ground.FERRY in all) raft(); if (Ground.DRAW in all) { raised(true); raised(false); lowered() }; plank(true); plank(false); meadow(); return this }
    private companion object { val TALL = setOf(Ground.TREE, Ground.ROCK, Ground.EARTH, Ground.HOUSE, Ground.APPLES, Ground.BLANKETS, Ground.BALL, Ground.LANTERNS, Ground.CRANK) }
}
