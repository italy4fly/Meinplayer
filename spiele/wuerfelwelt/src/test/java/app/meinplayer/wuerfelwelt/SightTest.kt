package app.meinplayer.wuerfelwelt

import app.meinplayer.spiel.Rect4
import org.junit.Assert.*
import org.junit.Test
import kotlin.random.Random

class SightTest {
    @Test fun turning() { for (r in 0..3) { val s = Sight(r, 40); for (c in 0 until 256) { assertEquals(c, s.world(s.turn(c))); assertEquals(s.turn(c).cx.toFloat(), turnX(r, c.cx.toFloat(), c.cy.toFloat()), 0f); assertEquals(s.turn(c).cy.toFloat(), turnY(r, c.cx.toFloat(), c.cy.toFloat()), 0f) } } }

    private fun quads(s: Sight, v: Int): List<List<Pair<Int, Int>>> { val x = v.cx; val y = v.cy; val z = v.cz; fun q(a: Int, b: Int, c: Int) = s.px(a, b) to s.py(a, b, c)
        return listOf(listOf(q(x, y, z + 1), q(x + 1, y, z + 1), q(x + 1, y + 1, z + 1), q(x, y + 1, z + 1)), listOf(q(x, y + 1, z + 1), q(x + 1, y + 1, z + 1), q(x + 1, y + 1, z), q(x, y + 1, z)), listOf(q(x + 1, y, z + 1), q(x + 1, y + 1, z + 1), q(x + 1, y + 1, z), q(x + 1, y, z))) }
    private fun inside(q: List<Pair<Int, Int>>, x: Float, y: Float): Boolean { var sign = 0; for (i in 0..3) { val (x0, y0) = q[i]; val (x1, y1) = q[(i + 1) % 4]; val c = (x1 - x0) * (y - y0) - (y1 - y0) * (x - x0); val t = if (c > 0) 1 else -1; if (sign != 0 && t != sign) return false; sign = t }; return true }

    /** Gegenprobe mit dem einfachsten Maler der Welt: alles von hinten nach vorn, der letzte Treffer gilt. */
    @Test fun pickMatchesPainting() { val dice = Random(4); var hits = 0
        repeat(40) { n -> val s = Sight(n % 4, listOf(14, 31, 56, 85, 168)[n % 5]); val dense = listOf(.03f, .15f, .4f)[n % 3]; val a = ByteArray(CELLS); for (i in 0 until CELLS) if (dice.nextFloat() < dense) a[i] = Block.RED.ordinal.toByte(); val w = Cubes(a)
            repeat(500) { val x = -16 * s.bx + dice.nextFloat() * 16 * (s.ax + s.bx); val y = -14 * s.h + dice.nextFloat() * (14 * s.h + 16 * (s.ay + s.by)); var want = MISS
                for (vy in 0..15) for (vx in 0..15) { val px = s.px(vx, vy); if (x < px - s.bx || x > px + s.ax) continue; for (z in 0..15) { val c = s.world(at(vx, vy, z)); if (w[c] == Block.AIR) continue; quads(s, at(vx, vy, z)).forEachIndexed { f, q -> if (inside(q, x, y)) want = c or (f shl 12) } } }
                val got = w.pick(s, x, y).let { if (it == MISS) it else it and 0x3FFF }
                // Vor dem Kasten liegt offenes Meer. Was darunter noch zu sehen wäre, zählt nicht.
                if (got == MISS && want != MISS) assertTrue("tief unten, aber ${want.cell.cz}", want.cell.cz <= 1) else assertEquals("n=$n $x,$y", want, got); if (got != MISS) hits++ } }
        assertTrue(hits > 5000) }
    @Test fun seaOutsideIsNothing() { val s = Sight(0, 60); assertEquals(MISS, Land.MEADOW.fresh.pick(s, s.px(18, 10).toFloat(), s.py(18, 10, 2).toFloat())); assertEquals(Block.SEA, Land.MEADOW.fresh[Land.MEADOW.fresh.pick(s, s.px(0, 0) + 10f, s.py(0, 0, 2) + 20f).cell]) }
    @Test fun rim() { val s = Sight(0, 100); val w = Land.MEADOW.fresh.with(Edit(at(8, 9, 3), Block.AIR, Block.RED)); val x = s.px(8, 10) + s.ax / 2f; val y = s.py(8, 10, 4) + s.ay / 2f
        val hi = w.pick(s, x, y + s.h * .1f); val lo = w.pick(s, x, y + s.h * .5f); assertEquals(Face.FRONT, hi.face); assertTrue(hi.rim); assertFalse(lo.rim); assertEquals(at(8, 9, 3), lo.cell) }

    @Test fun dirtyCoversNeighbours() { val dice = Random(2); val d = IntArray(4); repeat(300) { val s = Sight(it % 4, listOf(14, 31, 85, 168)[it % 4]); val c = at(1 + dice.nextInt(14), 1 + dice.nextInt(14), 1 + dice.nextInt(14)); s.dirty(c, Land.MEADOW.fresh, d); val v = s.turn(c)
        for (x in -1..1) for (y in -1..1) for (z in -1..1) for (q in quads(s, at(v.cx + x, v.cy + y, v.cz + z).takeIf { v.cx + x < 16 && v.cy + y < 16 && v.cz + z < 16 } ?: continue)) for ((px, py) in q) assertTrue(px >= d[0] && px <= d[2] && py >= d[1] && py <= d[3]) } }

    private val screens = listOf(Triple(1280, 800, 1.33f), Triple(1920, 1080, 2f), Triple(2400, 1080, 3f), Triple(2208, 1840, 2.625f), Triple(2560, 1600, 2f), Triple(3840, 2160, 4f), Triple(720, 1600, 2f))
    @Test fun memory() { for ((w, h, d) in screens) { val b = Budget.of(w, h, d); println("Budget $w x $h @$d: ${b.tiles} Kacheln, Mass ${b.scale}, ${b.bytes / 1024 / 1024} MB"); assertTrue("$w x $h: ${b.bytes}", b.bytes <= Budget.MOST) }; assertEquals(1f, Budget.of(1280, 800, 1.33f).scale, 0f) }

    @Test fun fingerFindsCell() { val dice = Random(3); for ((w, h, d) in screens) { val p = Port(w, h, d, Rect4(80f, 10f, w / d - 160, h / d - 110), false)
        repeat(60) { val v = View(it % 4, if (it % 3 == 0) Zoom.FAR else Zoom.NEAR, 4 + dice.nextFloat() * 7, 4 + dice.nextFloat() * 7); val c = at(7 + dice.nextInt(3), 9 + dice.nextInt(3), 3); val m = Land.MEADOW.fresh.with(Edit(c, Block.AIR, Block.RED)); if (m.hidden(p.sight(v), c)) return@repeat
            val s = p.sight(v); val y = p.screenY(v, c) - s.h * .5f / p.scale; assertEquals(c, m.hit(p, v, p.screenX(v, c), y)) } } }
    private fun Cubes.hit(p: Port, v: View, x: Float, y: Float) = p.hit(this, v, x, y).cell
    @Test fun wholeIslandFits() { for ((w, h, d) in screens) { val p = Port(w, h, d, Rect4(80f, 10f, w / d - 160, h / d - 110), false); for (r in 0..3) { val v = View(r, Zoom.FAR); val s = p.sight(v); val f = p.free
        assertTrue((p.originX(v) + s.px(0, 16)) / p.scale >= f.x * d - 2 && (p.originX(v) + s.px(16, 0)) / p.scale <= (f.x + f.w) * d + 2); assertTrue((p.originY(v) + s.py(16, 16, 2)) / p.scale <= (f.y + f.h) * d + 4 && (p.originY(v) + s.py(0, 0, 8)) / p.scale >= f.y * d - 4) } } }
    @Test fun movingAndCalling() { val p = Port(1280, 800, 1.33f, Rect4(96f, 14f, 768f, 480f), false)
        for (r in 0..3) { val v = View(r); val n = p.moved(v, 60f, -40f); assertEquals(60f, p.screenX(n, at(7, 7, 3)) - p.screenX(v, at(7, 7, 3)), 2f); assertEquals(-40f, p.screenY(n, at(7, 7, 3)) - p.screenY(v, at(7, 7, 3)), 2f); val far = p.moved(v, 99999f, 99999f); assertTrue(far.x in 2f..13f && far.y in 2f..13f)
            for (c in listOf(at(8, 9, 3), at(6, 6, 9))) { val a = p.around(View(r, Zoom.FAR), c); assertEquals(Zoom.NEAR, a.zoom); assertTrue(kotlin.math.abs(p.screenX(a, c) - (96 + 384) * 1.33f) < 260 && p.screenY(a, c) in 0f..640f) } } }
}
