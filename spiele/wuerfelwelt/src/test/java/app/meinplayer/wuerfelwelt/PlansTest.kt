package app.meinplayer.wuerfelwelt

import org.junit.Assert.*
import org.junit.Test

class PlansTest {
    private val counts = listOf(listOf(1, 1, 1, 1), listOf(3, 2, 1), listOf(7), listOf(2, 2, 4, 2), listOf(7, 7, 9, 3), listOf(9, 2, 2, 3), listOf(6, 8, 10, 5), List(7) { 4 }, listOf(4, 14, 1, 3, 2, 1), listOf(1, 1, 1, 9, 8, 1, 9, 1), listOf(7, 8, 7, 6, 2), listOf(10, 7, 7, 5), listOf(5, 9, 5, 5, 5, 1, 1), listOf(16, 16, 17, 8, 4, 4))
    private fun block(e: Int) = Block.ALL[e shr 12 and 255]

    @Test fun shapes() { assertEquals(14, PLANS.size); PLANS.forEachIndexed { i, p -> assertEquals(p.id, counts[i], p.steps.map { it.size }); for (l in p.layers) { val r = l.removePrefix("_").split('/'); assertEquals(p.id, p.deep, r.size); assertTrue(p.id, r.all { it.length == p.wide }) } }; assertEquals(337, PLANS.sumOf { it.cells.size }) }
    /** Jede fertige Schicht hängt an der darunter: Nichts schwebt. */
    @Test fun nothingFloats() { for (p in PLANS) { val all = HashSet<Int>(); for (y in 0..15) for (x in 0..15) all += at(x, y, if (p.ground == 1) 1 else 0)
        for ((z, l) in p.steps.withIndex()) { if (z < p.ground) continue; val left = l.map { (it and 4095) + if (p.ground == 1) 256 else 256 }.toMutableSet(); while (left.isNotEmpty()) { val ok = left.filter { c -> listOf(1, -1, 16, -16, -256).any { c + it in all } }; assertTrue("${p.id} Schicht $z", ok.isNotEmpty()); all += ok; left -= ok.toSet() } } } }
    @Test fun asks() { assertEquals(15, PLANS.sumOf { it.asks.size }); for (p in PLANS) { assertTrue(p.asks.size <= 2); for (a in p.asks) { assertEquals("${p.id} ${a.layer}", a.need, p.steps[a.layer].count { block(it) == a.block }); assertTrue(a.have >= 2 && a.need - a.have in 1..6) } } }
    @Test fun palette() { for (p in PLANS) { for (l in p.steps) assertTrue(p.id, l.map(::block).toSet().size <= 4); assertEquals(p.id, p.open.size, p.cells.count { it and Scene.OPEN != 0 }); assertEquals(p.open.isEmpty(), p.question == null) } }
    /** Höchstens zwei neue Entdeckungen je Plan, und alles lässt sich herstellen. */
    @Test fun discoveries() { val known = Mix.START.toMutableSet(); known += Block.SPARK; for (p in PLANS) { val need = p.cells.map(::block).toSet() - known; val made = HashSet<Block>(); fun make(): Set<Block> { val k = known + made; return (k.mapNotNull { Mix.saw(it) } + k.mapNotNull { Mix.oven(it) } + k.flatMap { a -> k.mapNotNull { Mix.pot(a, it) } }).toSet() }
        repeat(3) { made += make() }; assertTrue("${p.id} braucht $need", made.containsAll(need)); assertTrue("${p.id} $need", need.size <= 2); known += need } }
    @Test fun placesEverywhere() { for (l in Land.entries) for (p in PLANS) for (r in 0..3) { val s = l.fresh.site(p, l, r, at(8, 8, 3)); assertNotNull("$l ${p.id} $r", s); var w = l.fresh; s!!
        for (i in p.steps.indices) { assertEquals(i, w.layer(p, s)); val e = Scene(); w.wants(p, s, i, e); assertEquals(p.steps[i].size, e.wants); for (k in 0 until e.wants) { val c = e.want[k] and 4095; assertEquals(0, e.want[k] and Scene.DONE); assertTrue(w[c] == Block.AIR || p.ground > 0 && i == 0); w = w.with(Edit(c, w[c], block(e.want[k]))) }; assertEquals(0, w.missing(p, s, i)) }
        assertEquals(p.steps.size, w.layer(p, s)) } }
    /** Von allen Plätzen, die passen, gewinnt einer, den kein Baum und kein Fels verdeckt. */
    @Test fun inTheOpen() { for (l in Land.entries) for (r in 0..3) for (p in PLANS) { val s = l.fresh.site(p, l, r, at(8, 8, 3))!!; val eye = Sight(s.rot, 40); val n = p.cells.filter { it.cz >= p.ground }.sumOf { l.fresh.veiled(eye, s.world(p, it and 4095)) }; assertTrue("$l $r ${p.id}: $n von ${3 * p.cells.size} Flächen verdeckt", n * 10 <= 3 * p.cells.size); assertTrue("$l $r ${p.id} $s", p.steps[p.ground].count { l.fresh.hidden(eye, s.world(p, it and 4095)) } == 0) } }
    @Test fun keepsWhatTheChildBuilt() { val p = plan("bruecke")!!; val l = Land.MEADOW; var w = l.fresh; for (y in 0..15) for (x in 0..15) if (w[at(x, y, 2)] == Block.EARTH && w.top(x, y) == 3) w = w.with(Edit(at(x, y, 2), Block.EARTH, Block.RED)); assertNull(w.site(p, l, 0, at(8, 8, 3))); assertNotNull(w.site(plan("haus")!!, l, 0, at(8, 8, 3)))
        val s = l.fresh.site(plan("turm")!!, l, 0, at(8, 9, 3))!!; assertEquals(at(8, 9, 3), s.world(plan("turm")!!, 0)) }
}
