package app.meinplayer.wuerfelwelt

import app.meinplayer.spiel.Key
import org.junit.Assert.*
import org.junit.Test
import kotlin.random.Random

class WalkTest {
    private fun land(high: (Int, Int) -> Int): Cubes { val a = ByteArray(CELLS); for (y in 0..15) for (x in 0..15) for (z in 0 until high(x, y)) a[at(x, y, z)] = (if (z == 0) Block.BED else Block.STONE).ordinal.toByte(); return Cubes(a) }
    private fun Cubes.plus(s: Step) = with(Edit(s.cell(0), Block.AIR, Block.RED)); private fun Cubes.minus(s: Step) = with(Edit(s.cell(0), Block.STONE, Block.AIR))
    private fun Cubes.also(vararg c: Int): Cubes { var w = this; for (k in c) w = w.with(Edit(k, Block.AIR, Block.STONE)); return w }

    @Test fun bridge() { var w = land { x, _ -> if (x < 4 || x > 7) 3 else 2 }.also(at(3, 0, 3), at(8, 0, 3)); var s = Step(3, 0, 4, 4)
        repeat(4) { s = w.build(s, Key.RIGHT, 0); assertEquals(3, s.z); w = w.plus(s); s = w.built(s, 0) }; assertEquals(4, w.build(s, Key.RIGHT, 0).z) }
    @Test fun downAndUpTheTower() { val w = land { _, _ -> 3 }.also(*IntArray(5) { at(3, 0, 3 + it) }); var s = w.settle(at(3, 0, 0), false, 0); assertEquals(8, s.z); s = w.build(s, Key.RIGHT, 0); assertEquals(7, s.z); s = w.build(s, Key.RIGHT, 0); assertEquals(3, s.z); s = w.build(w.build(s, Key.LEFT, 0), Key.LEFT, 0); assertEquals(3 to 8, s.x to s.z) }
    @Test fun cave() { var w = land { x, _ -> if (x < 5) 3 else 7 }; var s = Step(3, 0, 3, 2, 1); s = w.dig(s, Key.RIGHT, 0); assertEquals(Step(4, 0, 3, 2, 1), s); s = w.dig(s, Key.RIGHT, 0); assertEquals(Step(5, 0, 3, 3, 1), s)
        for (x in 5..7) { assertEquals(x to 3, s.x to s.z); w = w.minus(s); s = w.dug(s, 0) }; for (x in 5..7) { assertEquals(Block.AIR, w[at(x, 0, 3)]); assertNotEquals(Block.AIR, w[at(x, 0, 4)]) }
        var up = w.dig(Step(4, 1, 3, 2, 1), Key.RIGHT, 0); assertEquals(3, up.z); for (z in 4..5) { up = w.dig(up, Key.RIGHT, 0); assertEquals("Dieselbe Taste steigt Würfel um Würfel", Step(5, 1, 3, z, 1), up) }; up = w.dig(up, Key.RIGHT, 0); assertEquals(Step(5, 1, 7, 6, 1), up); assertEquals("Und oben geht es weiter", 6, w.dig(up, Key.RIGHT, 0).x); assertEquals(Step(7, 0, 3, 2, 3), w.dig(Step(8, 0, 3, 3, 1), Key.LEFT, 0)) }
    @Test fun hole() { var w = land { _, _ -> 3 }; var s = Step(3, 0, 3, 2, 1); w = w.minus(s); s = w.dug(s, 0); assertEquals(1, s.z); w = w.minus(s); s = w.dug(s, 0); assertEquals(0, s.z) }
    /** Ein Turm, den man unten anfängt: OK um OK ist er weg, und die Insel darunter bleibt ganz. */
    @Test fun aTowerFromItsFoot() { for (r in 0..3) for (k in Key.entries - Key.OK) for (high in 2..8) { var w = Land.MEADOW.fresh; val c = at(8, 9, 3); for (z in 0 until high) w = w.with(Edit(c + 256 * z, Block.AIR, Block.RED))
        var s = w.settle(c, true, r); repeat(2) { s = w.dig(s, when (k) { Key.LEFT -> Key.RIGHT; Key.RIGHT -> Key.LEFT; Key.UP -> Key.DOWN; else -> Key.UP }, r) }; while (s.cell(r) and 255 != c and 255) s = w.dig(s, k, r); assertEquals("$r $k $high", c, s.cell(r))
        repeat(high) { val at = s.cell(r); assertEquals("$r $k $high nach $it", Block.RED, w[at]); w = w.with(Edit(at, Block.RED, Block.AIR)); s = w.dug(s, r) }; assertEquals(Land.MEADOW.fresh, w); assertEquals("Danach liegt er auf der Wiese", c - 256, s.cell(r)) } }

    /** Alles, was der Rahmen der Schaufel mit den Pfeilen allein erreicht. */
    private fun Cubes.aims(rot: Int): Set<Int> { val seen = hashSetOf(settle(MID, true, rot)); val open = ArrayDeque(seen); while (open.isNotEmpty()) { val s = open.removeFirst(); for (k in Key.entries) dig(s, k, rot).let { if (seen.add(it)) open += it } }; return seen.mapTo(hashSetOf()) { it.cell(rot) } }
    private fun Cubes.sees(c: Int, rot: Int): Boolean { val g = Sight(rot, 8); val v = g.turn(c); return c + 256 >= CELLS || this[c + 256] == Block.AIR || v.cx == 15 || this[g.world(v.cx + 1, v.cy, v.cz)] == Block.AIR || v.cy == 15 || this[g.world(v.cx, v.cy + 1, v.cz)] == Block.AIR }
    /** Jeder Würfel, den das Kind gebaut hat und sehen kann, lässt sich auch anwählen: im Dorf, im alten Stand und in Türmen und Mauern, wie sie gerade kommen. */
    @Test fun everyCubeCanBeChosen() {
        val dice = Random(3); val worlds = ArrayList<Pair<Cubes, Land>>(); worlds += TOWN to Land.MEADOW; for (i in read(javaClass.getResource("/stand-4.7.txt")!!.readText())!!.isles) worlds += i.world to i.land
        for (q in PLANS) for (l in Land.entries) if (l.fresh.site(q, l, 0, MID) != null) worlds += l.fresh.finish(q.id, l, 0, MID) to l
        repeat(40) { var w = Land.MEADOW.fresh; repeat(12) { var x = dice.nextInt(4, 12); var y = dice.nextInt(4, 12); val across = dice.nextBoolean(); val high = dice.nextInt(1, 6); repeat(dice.nextInt(1, 5)) { if (x < 13 && y < 13) for (z in 0 until high) { val t = w.top(x, y); if (t < 12) w = w.with(Edit(at(x, y, t), Block.AIR, Block.RED)) }; if (across) x++ else y++ } }; worlds += w to Land.MEADOW }
        var all = 0; for ((i, e) in worlds.withIndex()) { val (w, l) = e; for (r in 0..3) { val aims = w.aims(r); for (c in 256 until CELLS) if (w.digs(c) && w[c] != l.fresh[c] && w.sees(c, r)) { all++; assertTrue("Welt $i, Ansicht $r: ${Child.xyz(c)} ${w[c]}", c in aims || w.hangs(c)) } } }
        assertTrue("$all", all > 5000)
    }
    /** Hängt er über Luft, kommt man erst von der Seite oder von oben an ihn heran. */
    private fun Cubes.hangs(c: Int) = (1 until c.cz).any { at(c.cx, c.cy, it) == Block.AIR }

    /** In jeder Drehung gilt dieselbe Regel: rechts auf dem Bild ist rechts. */
    @Test fun rotations() { for (r in 0..3) { val w = Land.PEAKS.fresh; val s = w.settle(at(8, 8, 0), false, r); val n = w.build(s, Key.RIGHT, r); val g = Sight(r, 40); val a = s.cell(r); val b = n.cell(r); assertTrue(g.sx(b.cx, b.cy, 3) > g.sx(a.cx, a.cy, 3)); assertEquals(a and 255, at(8, 8, 0)); assertEquals(n.z, w.top(b.cx, b.cy)) } }
    @Test fun wandering() { val dice = Random(5); for (r in 0..3) { var w = Land.BAY.fresh; var s = w.settle(at(8, 8, 0), false, r); var dig = false; var made = 0
        repeat(5000) { if (dice.nextInt(12) == 0) { dig = !dig; s = w.settle(s.cell(r) and 255, dig, r) }; val k = Key.entries[dice.nextInt(5)]
            if (k != Key.OK) s = if (dig) w.dig(s, k, r) else w.build(s, k, r) else { val c = s.cell(r); if (dig && w.digs(c)) { w = w.with(Edit(c, w[c], Block.AIR)); s = w.dug(s, r); made++ } else if (!dig && s.z < SIDE) { assertTrue("$s", w.holds(c)); w = w.with(Edit(c, Block.AIR, Block.RED)); s = w.built(s, r); made++ } }
            assertTrue("$s", s.x in 0..15 && s.y in 0..15 && s.z in 0..16 && s.s in 0..16) }; assertTrue(made > 300) } }
}
