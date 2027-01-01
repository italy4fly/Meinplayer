package app.meinplayer.wuerfelwelt

import app.meinplayer.spiel.Key
import org.junit.Assert.*
import org.junit.Test

/** Die Schaufel nimmt genau das weg, was das Kind meint: mit einem ungenauen Finger, doppelt getippt und mit der Fernbedienung. */
class DigTest {
    private val fresh = Land.MEADOW.fresh
    private fun land(vararg c: Int): Cubes { var w = fresh; for (x in c) w = w.with(Edit(x, w[x], Block.RED)); return w }
    private fun child(w: Cubes, tv: Boolean = false, hand: Block? = null, wide: Float = 960f, high: Float = 600f) = Child(FakeShelf(State(listOf(Isle(1, Land.MEADOW, w)), lead = Lead.DONE, hand = hand, view = View(0, Zoom.NEAR, 8f, 8f), stock = Block.ALL.filter { it.mine }.associateWith { 9 })), tv, wide, high).apply { wait(30); p.press(Id(Btn.START)); p.folk.all.clear(); wait(30) }
    private val screens = listOf(960f to 600f, 851f to 393f, 393f to 851f)
    private fun Child.quick(x: Float, y: Float, gap: Int) { p.down(x, y); wait(4); p.lift(); wait(gap) }
    private fun Child.gone(w: Cubes) = (0 until CELLS).filter { w[it] != p.world[it] }
    private val block = at(8, 9, 3)

    // --- Mit dem Finger ---

    /** In den bunten Plänen leuchtet der Platz gleich wieder. Nochmals dorthin getippt, kommt der Würfel trotzdem nicht zurück, und die Schaufel bleibt in der Hand, ob gleich danach oder erst nach drei Sekunden. */
    @Test fun whatIsDugInAPlanStaysAway() { var n = 0
        for ((w, h) in screens) for (id in listOf("turm", "haus", "tor")) for (gap in listOf(6, 15, 30, 60, 180)) with(child(fresh, hand = Block.STONE, wide = w, high = h)) {
            plan(id, { p.sheet != null || gone(fresh).size >= 3 }); p.folk.all.clear(); if (p.sheet != null) tap(Btn.MUMPEL); val built = gone(fresh); tap(Btn.SHOVEL); wait(10)
            for (c in built) { val (x, y) = spot(c) ?: continue; val was = p.world; quick(x, y, gap); if (p.world[c] != Block.AIR) continue; n++; val dug = p.world
                quick(x, y, 30); assertNull("$id $gap: Die Schaufel bleibt", p.hand); assertEquals("$id $gap: Er bleibt weg", Block.AIR, p.world[c]); if (gap < 20) assertEquals("$id $gap: und sonst fehlt nichts", dug, p.world)
                while (p.world != was) tap(Btn.UNDO); wait(30) } }
        assertTrue("$n", n > 60) }
    /** Wer danach wieder Farbe nimmt, baut dort weiter, und ein anderer leuchtender Platz holt sie wie bisher selbst. */
    @Test fun thePlaceIsStillThere() = with(child(fresh, hand = Block.STONE)) { choose("turm"); wait(INTRO + 20); val c = cellOf(wants().first { it and Scene.DONE == 0 }); val b = blockOf(wants().first { cellOf(it) == c }); touch(c); wait(40); tap(Btn.SHOVEL); wait(10); touch(c); assertEquals(Block.AIR, p.world[c]); wait(40); touch(c); assertEquals(Block.AIR, p.world[c])
        tap(Btn.MAT, p.mats.indexOf(b)); touch(c); assertEquals(b, p.world[c]); wait(40); tap(Btn.SHOVEL); val other = cellOf(wants().first { it and Scene.DONE == 0 }); touch(other); assertNotEquals(Block.AIR, p.world[other]); assertNotNull(p.hand) }

    /** Ein Doppeltipp nimmt einen Würfel weg und nicht zwei, und Rückgängig bringt genau ihn zurück. */
    @Test fun aDoubleTapDigsOne() { for ((w, h) in screens) for ((name, world) in listOf("allein" to land(block), "Turm" to land(block, block + 256, block + 512), "Reihe" to land(block, block - 1, block + 1, block - 16), "Wiese" to fresh)) for (gap in listOf(1, 6, 16)) with(child(world, wide = w, high = h)) {
        val c = if (name == "Turm") block + 512 else if (name == "Wiese") block - 256 else block; val (x, y) = spot(c)!!; quick(x, y, gap); assertEquals("$name $gap", listOf(c), gone(world)); quick(x + 2, y + 2, 5); assertEquals("$name $gap", listOf(c), gone(world)); wait(30); tap(Btn.UNDO); assertEquals(world, p.world) } }
    @Test fun withALittleTimeTheTowerComesDown() = with(child(land(block, block + 256, block + 512))) { repeat(3) { val (x, y) = spot(block + 256 * (2 - it))!!; quick(x, y, 25) }; assertEquals(fresh, p.world) }

    /** Die Ränder eines Würfels: Punkte so viele Würfelbreiten daneben, an denen der Finger die Insel trifft. */
    private fun Child.beside(c: Int, far: Float): List<Pair<Float, Float>> { val u = p.port.cube(p.view); val cx = p.port.screenX(p.view, c); val cy = p.port.screenY(p.view, c); val own = ArrayList<Pair<Float, Float>>(); val out = ArrayList<Pair<Float, Float>>()
        for (j in -32..32) for (i in -32..32) { val x = cx + i * u / 20; val y = cy + j * u / 20; if (p.port.hit(p.world, p.view, x, y).let { it != MISS && it.cell == c }) own += x to y else out += x to y }
        return out.filter { (x, y) -> val d = own.minOf { (a, b) -> kotlin.math.hypot(a - x, b - y) } / u; d in far - .03f..far } }
    /** Knapp daneben gilt noch der gebaute Würfel. Deutlich daneben gräbt die Schaufel die Insel. */
    @Test fun aNearMissStillHits() { for ((w, h) in screens) with(child(land(block), wide = w, high = h)) { val u = p.port.cube(p.view); val world = p.world
        fun dug(far: Float) = beside(block, far).filterIndexed { i, _ -> i % 5 == 0 }.map { (x, y) -> p.down(x, y); val lift = p.scene(0f).lift; quick(x, y, 30); val g = gone(world); assertEquals("Was leuchtet, kommt weg", lift, g.firstOrNull() ?: -1); while (p.world != world) tap(Btn.UNDO); wait(30); g }
        val near = dug(.16f); assertTrue("${near.size}", near.size > 8); assertTrue("$w x $h, $u: $near", near.all { it == listOf(block) }); val far = dug(.34f); assertTrue("${far.size}", far.size > 8); assertTrue("$w x $h: $far", far.none { block in it }) } }
    /** Wer den Funkelstein trifft, bekommt ihn, auch wenn dicht davor etwas Gebautes steht. */
    @Test fun theSparkStoneGoesFirst() { val s = Land.MEADOW.treasure[0]; for (c in listOf(s - 1, s + 1, s + 16).filter { fresh[it] == Block.AIR }) with(child(land(c))) { val u = p.port.cube(p.view); val cx = p.port.screenX(p.view, s); val cy = p.port.screenY(p.view, s); val world = p.world; var n = 0
        for (j in -18..18 step 2) for (i in -18..18 step 2) { val x = cx + i * u / 20; val y = cy + j * u / 20; if (p.port.hit(p.world, p.view, x, y).let { it == MISS || it.cell != s }) continue; n++; quick(x, y, 30); assertEquals(listOf(s), gone(world)); tap(Btn.UNDO); wait(30) }; assertTrue("${Child.xyz(c)} $n", n > 5) } }
    /** Der Streifen um die Schaufel nimmt auf kleinen Bildschirmen nichts von der Insel weg: Jedes Stück Land, auch der vorderste Rand, lässt sich daneben holen und antippen, in jeder Drehung. */
    @Test fun everyPieceOfLandStaysInReach() { for ((w, h) in screens.drop(1) + listOf(969f to 443f, 640f to 360f, 360f to 740f)) with(child(fresh, hand = null, wide = w, high = h)) { assertNotNull(p.layout.brim(p.layout.boxes(p)))
        repeat(4) { for (y in 0..15) for (x in 0..15) { val c = at(x, y, fresh.top(x, y) - 1); if (!fresh.digs(c)) continue; val f = p.layout.free; p.pan(f.x + f.w / 2 - p.port.screenX(p.view, c), f.y + f.h / 2 - p.port.screenY(p.view, c)); assertTrue("$w x $h Drehung ${p.view.rot} ${Child.xyz(c)}", open(p.port.screenX(p.view, c), p.port.screenY(p.view, c))) }; tap(Btn.TURN) } } }
    /** Die Mitte von dem, was von diesem Würfel zu sehen ist. */
    private fun Child.spot(c: Int): Pair<Float, Float>? { val u = p.port.cube(p.view); val cx = p.port.screenX(p.view, c); val cy = p.port.screenY(p.view, c); val all = ArrayList<Pair<Float, Float>>()
        for (j in -20..20) for (i in -20..20) { val x = cx + i * u / 20; val y = cy + j * u / 20; if (p.port.hit(p.world, p.view, x, y).let { it != MISS && it.cell == c }) all += x to y }; if (all.size < 40) return null
        val mx = all.map { it.first }.average(); val my = all.map { it.second }.average(); return all.minBy { kotlin.math.hypot(it.first - mx, it.second - my) }.takeIf { open(it.first, it.second) } }

    // --- Mit der Fernbedienung ---

    private fun Child.ok(gap: Int) { p.key(Key.OK); repeat(gap) { p.step() } }
    /** Geht dem Rahmen nach bis zu dieser Säule, von links. */
    private fun Child.walkTo(c: Int) { var n = 0; while (p.cursor.cy != c.cy && n++ < 40) key(if (p.cursor.cy < c.cy) Key.DOWN else Key.UP); while (p.cursor.cx >= c.cx - 1 && n++ < 40) key(Key.LEFT); while (p.cursor.cx < c.cx && n++ < 40) key(Key.RIGHT); assertEquals(c and 255, p.cursor and 255) }

    /** Vor dem Turm steht der Rahmen auf seinem Fuss. So viele OK, wie er hoch ist, und er ist weg, auch ganz schnell. Die Wiese bleibt, und eines zu viel gleich danach zählt nicht. */
    @Test fun aTowerGoesCubeByCube() { for (high in 1..6) for (gap in listOf(3, 12, 20, 40)) { val world = land(*IntArray(high) { block + 256 * it }); with(child(world, true)) { walkTo(block); assertEquals(block, p.cursor)
        repeat(high) { ok(gap) }; assertEquals("$high $gap", fresh, p.world); if (gap <= 20) { ok(1); assertEquals("$high $gap: die Wiese bleibt", fresh, p.world) }; wait(30); ok(1); assertEquals("Wer wartet, gräbt weiter", 1, gone(fresh).size); repeat(high + 1) { p.press(Id(Btn.UNDO)) }; assertEquals(world, p.world) } } }
    /** Zweimal schnell OK auf der Schaufel oder auf einer Farbe nimmt sie nur in die Hand. */
    @Test fun aDoublePressOnTheShelfOnlyTakes() { for (hand in listOf(null, Block.RED)) for (gap in listOf(1, 8, 15, 21)) with(child(land(block), true, hand)) { val w = p.world; back(); assertTrue(p.focus.shelved); ok(gap); assertEquals(Btn.CELL, p.focus.key); ok(25); assertEquals("$hand $gap", w, p.world); ok(1); assertNotEquals("Danach schon", w, p.world) } }
    /** In den bunten Plänen: Was OK weggenommen hat, stellt das nächste OK nicht wieder hin, sooft es auch kommt. Wer den Rahmen bewegt und zurückkehrt, baut dort wieder. */
    @Test fun inAPlanOkDoesNotPutItBack() { var n = 0; for (id in listOf("zaun", "turm", "tor")) with(child(fresh, true, Block.STONE)) {
        plan(id, { p.sheet != null || gone(fresh).size >= 4 }); if (p.sheet != null) back(); wait(30); val world = p.world
        for (c in gone(fresh)) { if (world[c + 256] != Block.AIR) continue; press(Btn.SHOVEL); wait(5); for (side in listOf(Key.RIGHT, Key.LEFT)) { repeat(20) { if (p.cursor and 255 != c and 255) { val a = p.cursor; key(if (a.cy < c.cy) Key.DOWN else if (a.cy > c.cy) Key.UP else if (a.cx < c.cx) Key.RIGHT else Key.LEFT) } } }; if (p.cursor and 255 != c and 255) continue
            var high = 0; while (c - 256 * high in gone(fresh)) high++; repeat(high) { ok(40) }; val dug = p.world; if (p.plan == null || p.cursor != c - 256 * high) continue; val said = ears.said.size; ears.tones.clear(); n++
            for (i in 1..3) { ok(60); assertNull("$id: Die Schaufel bleibt", p.hand); assertEquals("$id: Es bleibt weg", dug, p.world) }; assertEquals("$id: nur ein leiser Ton", List(3) { Tone.HMM }, ears.tones); assertEquals(said, ears.said.size)
            key(Key.LEFT); key(Key.RIGHT); if (p.cursor and 255 == c and 255) { key(Key.OK); assertNotNull("Jetzt meint es den Platz", p.hand); assertNotEquals(dug, p.world) }
            while (p.world != world && p.undoable) { p.press(Id(Btn.UNDO)); wait(1) }; wait(30) } }; assertTrue("$n", n > 3) }
}
