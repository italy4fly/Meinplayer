package app.meinplayer.wuerfelwelt

import org.junit.Assert.*
import org.junit.Test
import kotlin.random.Random

class CubesTest {
    @Test fun setAndBack() { val dice = Random(1); val first = Land.BAY.fresh; var w = first; val steps = ArrayList<Edit>()
        repeat(2500) { val c = dice.nextInt(CELLS); val b = if (w.holds(c)) Block.ALL[3 + dice.nextInt(21)] else if (w.digs(c)) Block.AIR else return@repeat; val e = Edit(c, w[c], b); steps += e; w = w.with(e); assertEquals(b, w[c]) }
        assertNotEquals(first, w); for (e in steps.reversed()) w = w.with(e.back()); assertEquals(first, w); assertTrue(steps.size > 100) }
    @Test fun touch() { val w = Land.MEADOW.fresh
        assertTrue(w.holds(at(8, 9, 3))); assertFalse(w.holds(at(8, 9, 4))); assertFalse(w.holds(at(8, 9, 2))); assertTrue(w.with(Edit(at(8, 9, 3), Block.AIR, Block.RED)).holds(at(8, 9, 4)))
        // Auch das Meer trägt.
        assertEquals(Block.SEA, w[at(0, 0, 1)]); assertTrue(w.holds(at(0, 0, 2))) }
    @Test fun bottomAndSeaStay() { for (l in Land.entries) for (c in 0 until CELLS) if (l.fresh[c] == Block.SEA || l.fresh[c] == Block.BED || l.fresh[c] == Block.AIR) assertFalse(l.fresh.digs(c)) }
    @Test fun lands() { for (l in Land.entries) { assertEquals(l.name, SIDE, l.rows.size); assertTrue(l.rows.all { it.length == SIDE }); val w = l.fresh
        for (y in 0 until SIDE) for (x in 0 until SIDE) { val k = l.rows[y][x]; val h = when (k) { '.', '1' -> 2; '2' -> 3; 'T' -> 7; else -> k - 'a' + 4 }; if (k != 'T' && w[at(x, y, 5)] != Block.LEAF) assertEquals("$l $x,$y", h, w.top(x, y)) }
        for (s in l.treasure) assertEquals(Block.SPARK, w[s]); assertEquals(l.treasure.size, (0 until CELLS).count { w[it] == Block.SPARK })
        // Ringsum im Stein, und der erste schaut nach vorn oder rechts heraus.
        for (s in l.treasure) assertTrue(w.at(s.cx, s.cy, s.cz - 1) != Block.AIR); val s = l.treasure[0]; assertTrue(w.at(s.cx + 1, s.cy, s.cz) == Block.AIR || w.at(s.cx, s.cy + 1, s.cz) == Block.AIR) }
        val m = Land.MEADOW.fresh; assertEquals(listOf(6, 3, 3), listOf(m.top(6, 5), m.top(7, 5), m.top(8, 5))) }
    @Test fun floors() { val w = Land.MEADOW.fresh.with(Edit(at(8, 9, 6), Block.AIR, Block.RED)); assertEquals(7, w.top(8, 9)); assertEquals(3, w.floor(8, 9, 6)); assertEquals(7, w.floor(8, 9, 12)) }
    @Test fun layers() { val w = TOWN; val again = Cubes.of((0 until SIDE).associateWith { w.layer(it) }, Land.MEADOW); assertEquals(w, again); assertTrue(w.layer(15) == ".256") }
    @Test fun mixing() { assertEquals(Block.LAMP, Mix.oven(Mix.oven(Block.SAND)!!)); assertEquals(Block.ROOF, Mix.saw(Mix.oven(Block.EARTH)!!)); assertEquals(Mix.pot(Block.BLUE, Block.RED), Mix.pot(Block.RED, Block.BLUE)); assertNull(Mix.pot(Block.RED, Block.RED)); assertNull(Mix.saw(Block.STONE)) }
}
