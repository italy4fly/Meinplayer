package app.meinplayer.wuerfelwelt

import org.junit.Assert.*
import org.junit.Test
import kotlin.random.Random

class FolkTest {
    /** Was das Kind auch baut: Niemand steckt fest, niemand geht baden. */
    @Test fun neverStuck() { for (l in Land.entries) { val dice = Random(l.ordinal); var w = l.fresh; val f = Folk(l, 12, 3, false); var moved = 0; assertEquals(12, f.all.size)
        repeat(20_000) { n -> if (n % 9 == 0) { val c = if (n % 27 == 0) f.all[dice.nextInt(12)].at + if (n % 54 == 0) 0 else -256 else at(dice.nextInt(16), dice.nextInt(16), 1 + dice.nextInt(8)); if (w.holds(c)) { w = w.with(Edit(c, Block.AIR, Block.ALL[3 + dice.nextInt(21)])); f.covered(c, w) } else if (w.digs(c)) w = w.with(Edit(c, w[c], Block.AIR)) }
            f.step(w, n / 3000 % 2 == 1); for (o in f.all) { assertTrue("$l $n ${o.at}", w.stands(o.at) && w.stands(o.to)); if (o.walk > 0) moved++ } }
        assertTrue("$moved", moved > 5000) } }
    @Test fun sameSeedSameWalk() { val a = Folk(Land.BAY, 5, 9, false); val b = Folk(Land.BAY, 5, 9, false); repeat(3000) { a.step(TOWN, false); b.step(TOWN, false) }; assertEquals(a.all.map { it.at to it.walk }, b.all.map { it.at to it.walk }) }
    @Test fun roofAtNight() { val f = Folk(Land.MEADOW, 4, 2, false); val w = Land.MEADOW.fresh.finish("haus", Land.MEADOW, 0, at(8, 9, 3)); repeat(8000) { f.step(w, true) }; assertTrue(f.all.any { it.asleep }); for (o in f.all) if (o.asleep) assertTrue(w.mask[o.at and 255] shr o.at.cz != 0); repeat(300) { f.step(w, false) }; assertTrue(f.all.none { it.asleep }) }
    @Test fun downTheStairs() { val f = Folk(Land.MEADOW, 2, 1, false); f.put(0, at(6, 5, 6)); var w = Land.MEADOW.fresh; repeat(500) { f.step(w, false) }; assertEquals(at(6, 5, 6), f.all[0].at)
        for (c in listOf(at(7, 5, 3), at(7, 5, 4), at(8, 5, 3))) w = w.with(Edit(c, Block.AIR, Block.RED)); f.lead(at(7, 5, 5), at(8, 5, 4), at(9, 5, 3)); repeat(100) { f.step(w, false) }; assertEquals(at(9, 5, 3), f.all[0].at) }
    /** Mumpel schläft auf dem Trockenen und so, dass man ihn sieht, auch wenn er an diesem Tag noch gar nicht da war. */
    @Test fun mumpelSleepsAshore() { for ((l, w) in Land.entries.map { it to it.fresh } + (Land.MEADOW to TOWN)) for (r in 0..3) { val f = Folk(l, 12, 3, false); repeat(300) { f.step(w, false) }; f.sleep(w, r); assertEquals(MumpelAct.SLEEP, f.act); assertTrue("$l $r ${f.place}", w.stands(f.place)); assertTrue(f.all.none { it.at == f.place }); assertFalse(w.hidden(Sight(r, 40), f.place)) }
        val f = Folk(Land.MEADOW, 2, 1, false); f.mumpel(MumpelAct.POINT, at(3, 6, 3)); f.sleep(Land.MEADOW.fresh, 0); assertEquals("Wer schon da ist, bleibt", at(3, 6, 3), f.place) }
    @Test fun hopAndMumpel() { val f = Folk(Land.MEADOW, 2, 1, false); assertTrue(f.hop(f.all[0].at)); assertEquals(Pose.GLAD, f.all[0].pose); assertFalse(f.hop(0)); f.movesIn(at(8, 9, 3)); assertEquals(3, f.all.size); f.mumpel(MumpelAct.BRING, at(8, 9, 3)); repeat(Folk.BRING + 2) { f.step(TOWN, false) }; assertEquals(MumpelAct.AWAY, f.act); repeat(30) { f.movesIn(at(8, 9, 3)) }; assertEquals(Folk.MOST, f.all.size) }
}
