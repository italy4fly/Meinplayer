package app.meinplayer.wuerfelwelt

import org.junit.Assert.*
import org.junit.Test
import kotlin.random.Random

class SaveTest {
    private val site = Land.MEADOW.fresh.site(plan("burg")!!, Land.MEADOW, 1, at(8, 9, 3))!!.copy(asked = 5)
    private val last = listOf(Edit(at(8, 9, 3), Block.AIR, Block.RED, true), Edit(at(8, 9, 4), Block.AIR, Block.GLASS), Edit(at(8, 9, 4), Block.GLASS, Block.AIR))
    private fun built(e: List<Edit>) = e.fold(Land.PEAKS.fresh) { w, x -> w.with(x) }
    private val full = State(listOf(Isle(1, Land.MEADOW, TOWN, site), Isle(3, Land.PEAKS, built(last))), listOf(Isle(2, Land.BAY)), 3, Page.WORLD, View(2, Zoom.FAR, 3.25f, 11.5f), Block.GLASS, true, Lead.FREE, LinkedHashMap(Mix.START.associateWith { 7 } + (Block.GLASS to 20)), linkedSetOf("turm", "burg"), mapOf(3 to last), way = true)

    @Test fun thereAndBack() { assertEquals(full, read(write(full))); assertEquals(State(), read(write(State()))); println("Spielstand mit 3 Inseln: ${write(full).length} Zeichen") }
    @Test fun foreign() { assertNull(read("")); assertNull(read("inselretter 1\nseite:HOME")); assertNotNull(read("wuerfelwelt 7")) }
    @Test fun newerKeepsForm() { val s = read(write(full).replace("wuerfelwelt 1", "wuerfelwelt 9\nneu:etwas").replace("R", "ä"))!!; assertEquals(2, s.isles.size); val w = s.isles[0].world; for (c in 0 until CELLS) assertEquals(TOWN[c] == Block.AIR, w[c] == Block.AIR) }
    @Test fun brokenLayerCostsOnlyItself() { val lines = write(full).split('\n'); val i = lines.indexOfFirst { it.startsWith("lage:1|4|") }; val s = read(lines.mapIndexed { k, l -> if (k == i) "lage:1|4|.12" else l }.joinToString("\n"))!!; val w = s.isles[0].world
        for (c in 0 until CELLS) assertEquals(if (c.cz == 4) Land.MEADOW.fresh[c] else TOWN[c], w[c]); assertEquals(full.copy(isles = listOf(s.isles[0], full.isles[1])), s) }
    @Test fun undoOnlyWhatFits() { val text = write(full); val s = read(text.replace("zurueck:3|", "zurueck:3|999RR0 "))!!; assertEquals(last, s.undo[3]); var w = s.isles[1].world; for (e in s.undo[3]!!.reversed()) { assertEquals(e.new, w[e.cell]); w = w.with(e.back()) }; assertEquals(Land.PEAKS.fresh, w) }
    private val more = listOf(Site("turm", 2, 9, 3, 0, 0), Site("haus", 8, 9, 3, 2, 1))
    /** Alle wartenden Pläne bleiben, auch auf weggelegten Inseln, und der Abgleich sieht sie. Welcher davon gerade offen ist, ändert nichts. */
    @Test fun waitingPlansAreKept() { val s = full.copy(isles = listOf(full.isles[0].copy(waiting = more), full.isles[1]), away = listOf(full.away[0].copy(waiting = more.take(1)))); assertEquals(s, read(write(s)))
        val core = CubeSaves.core(write(s)); assertNotEquals(CubeSaves.core(write(full)), core); assertTrue("warte:2|turm" in core!!); val other = s.copy(isles = listOf(s.isles[0].copy(site = more[0], waiting = listOf(more[1], site)), s.isles[1])); assertEquals(core, CubeSaves.core(write(other))) }
    /** Eine kaputte Zeile kostet nur diesen einen Plan. */
    @Test fun aBrokenWaitingLineCostsOnlyItself() { val s = full.copy(isles = listOf(full.isles[0].copy(waiting = more), full.isles[1])); val text = write(s); assertTrue("warte:1|turm,2,9,3,0,0" in text)
        for (bad in listOf("warte:1|turm,2,99,3,0,0", "warte:1|", "warte:x|turm,2,9,3,0,0", "warte", "warte:1|gibtesnicht,2,9,3,0,0", "warte:77|turm,2,9,3,0,0")) assertEquals(bad, s.copy(isles = listOf(s.isles[0].copy(waiting = more.drop(1)), s.isles[1])), read(text.replace("warte:1|turm,2,9,3,0,0", bad)))
        assertEquals("Doppelt zählt einmal", s, read(text + "\nwarte:1|turm,3,9,3,0,0\nwarte:1|burg,3,9,3,0,0")) }
    /** Acht Inseln und eine volle Kiste, jede ganz verbaut, so bunt es nur geht: Auch das passt weit unter die Grenze des Abgleichs von einem Megabyte. */
    @Test fun theLargestSaveIsSmallEnough() { val a = ByteArray(CELLS) { (3 + it % 2 * 7 + it / 256 % 2).toByte() }; val w = Cubes(a)
        fun i(n: Int) = Isle(n, Land.MEADOW, w, site, more)
        val s = State((1..SPACE).map(::i), (SPACE + 1..SPACE + CRATE).map(::i), stock = Block.ALL.filter { it.mine }.associateWith { SHELF }); val text = write(s); println("Grösster Spielstand mit ${SPACE + CRATE} Inseln: ${text.toByteArray().size} Bytes"); assertEquals(60, CRATE); assertTrue("${text.length}", text.toByteArray().size < 700_000); assertEquals(s, read(text)) }
    @Test fun damage() { val dice = Random(8); val text = write(full); repeat(3000) { val b = StringBuilder(text); repeat(1 + dice.nextInt(6)) { val i = dice.nextInt(b.length); when (dice.nextInt(4)) { 0 -> b.setCharAt(i, "0123456789|:,.-\n~RxN".random(dice)); 1 -> b.deleteCharAt(i); 2 -> b.insert(i, "|9,\n"[dice.nextInt(4)]); else -> b.setLength(maxOf(i, 20)) } }
        val s = read(b.toString()) ?: return@repeat; assertTrue(s.isles.isNotEmpty() && s.isles.any { it.id == s.open } && s.isles.size <= SPACE); for (i in s.isles) { i.site?.let { q -> val p = plan(q.plan)!!; i.world.layer(p, q) }; for (y in 0..15) for (x in 0..15) i.world.top(x, y) }; assertEquals(s, read(write(s))) } }
}
