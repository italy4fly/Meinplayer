package app.meinplayer.wuerfelwelt

import app.meinplayer.spiel.Allowance
import app.meinplayer.spiel.Key
import app.meinplayer.spiel.RadioCorner
import app.meinplayer.spiel.Rect4
import app.meinplayer.spiel.Spot
import app.meinplayer.spiel.next
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue

/** Ein Kind, das spielt: mit dem Finger oder mit den fünf Tasten. Es tut nur, was man auf dem Bildschirm auch wirklich tun kann. */
class Child(val shelf: FakeShelf = FakeShelf(), val tv: Boolean = false, w: Float = 960f, h: Float = 600f, allowance: Allowance? = null, over: Boolean = false, val radio: RadioCorner? = null) {
    val ears = FakeEars(); var p = Play(shelf, ears, false, tv = tv, allowance = allowance, over = over); val screen = Layout(w, h, tv, radio)
    init { p.screen(screen, 1f) }
    var sheets = 0; var pans = 0; var keysUsed = 0
    fun wait(ticks: Int = 20) = repeat(ticks) { p.step() }
    /** Das System hat die App beendet; danach geht es auf derselben Seite weiter. */
    fun restart() { val at = p.place; p.hidden(); p = Play(shelf, ears, false, resume = at, tv = tv); p.screen(screen, 1f); wait() }
    fun tap(k: Btn, n: Int = 0) { val id = Id(k, n); assertTrue("$id fehlt auf ${p.page}, da ist ${p.layout.boxes(p).keys}", id in p.layout.boxes(p)); p.tap(id); wait() }
    fun key(k: Key) { p.key(k); keysUsed++; wait() }
    fun back() { p.back(); keysUsed++; wait() }

    /** Tippt genau auf diesen Bildpunkt. */
    fun touch(x: Float, y: Float) { p.down(x, y); wait(9); p.lift(); wait(3) }
    /** Wo das Radio steht, baut ein Tipp nichts, und knapp neben der Schaufel auch nicht. */
    private fun corner() = listOfNotNull(p.layout.brim(p.layout.boxes(p)), radio?.takeIf { p.quiet }?.box(screen.h, p.slim)?.let { Rect4(0f, it.y - 6, it.right + 6, screen.h - it.y + 6) })
    fun open(x: Float, y: Float) = x in 0f..screen.w && y in 0f..screen.h && (p.layout.boxes(p).values + corner()).none { x in it.x - 2..it.right + 2 && y in it.y - 2..it.bottom + 2 }
    /** Tippt auf die Mitte der Zelle; liegt sie unter einem Knopf, schiebt das Kind zuerst mit zwei Fingern. */
    fun touch(cell: Int) {
        // Gerade eben ist das Rechenblatt aufgegangen: Dann schaut das Kind zuerst dorthin.
        if (!p.settled) return
        var x = p.port.screenX(p.view, cell); var y = p.port.screenY(p.view, cell)
        if (!open(x, y)) { pans++; val f = p.layout.free; p.pan(f.x + f.w / 2 - x, f.y + f.h / 2 - y); x = p.port.screenX(p.view, cell); y = p.port.screenY(p.view, cell); assertTrue("${xyz(cell)} ist nicht zu erreichen: $x $y ${p.view} ${p.plan?.id} ${p.settled} ${p.sheet}", open(x, y)) }
        touch(x, y)
    }
    /** Ein Punkt, an dem der Finger wirklich diese Fläche trifft. */
    fun point(cell: Int, face: Face): Pair<Float, Float> { val u = p.port.cube(p.view).toInt(); val cx = p.port.screenX(p.view, cell).toInt(); val cy = p.port.screenY(p.view, cell).toInt()
        var sx = 0f; var sy = 0f; var n = 0; for (y in cy - u..cy + u step 2) for (x in cx - u..cx + u step 2) { val h = p.port.hit(p.world, p.view, x.toFloat(), y.toFloat()); if (h != MISS && h.cell == cell && h.face == face && !h.rim) { sx += x; sy += y; n++ } }
        assertTrue("${xyz(cell)} $face ist nicht zu sehen", n > 0); return sx / n to sy / n }
    fun top(cell: Int) = point(cell, Face.TOP).let { (x, y) -> touch(x, y) }

    /** Der Weg des Rahmens zu diesem Knopf, nur mit den Pfeilen. */
    private fun go(to: Id) {
        val all = p.spots().let { s -> if (p.page == Page.WORLD && !p.menu && p.sheet == null && !p.large) s.filter { it.id.key !in setOf(Btn.SHOVEL, Btn.DRAWER, Btn.MAT) } else s }
        val from = hashMapOf<Id, Pair<Id, Key>>(); val open = ArrayDeque(listOf(p.focus)); while (open.isNotEmpty() && to !in from) { val o = open.removeFirst(); for (k in Key.entries) if (k != Key.OK) { val n = all.next(o, k); if (n != p.focus && n !in from) { from[n] = o to k; open += n } } }
        val path = ArrayDeque<Key>(); var at = to; while (at != p.focus) { val (o, k) = from[at] ?: error("$to ist von ${p.focus} aus nicht zu erreichen"); path.addFirst(k); at = o }
        for (k in path) key(k); assertEquals(to, p.focus)
    }
    /** Drückt diesen Knopf mit der Fernbedienung. */
    fun remote(k: Btn, n: Int = 0) {
        val to = Id(k, n); if (p.page == Page.WORLD && !p.menu && p.sheet == null && !p.large) {
            if (p.focus.key == Btn.CELL) back()
            if (k == Btn.MAT || k == Btn.SHOVEL || k == Btn.DRAWER) { if (p.focus.key !in setOf(Btn.MAT, Btn.SHOVEL, Btn.DRAWER)) { back(); back() }
                val order = p.layout.boxes(p).keys.filter { it.key in setOf(Btn.SHOVEL, Btn.DRAWER, Btn.MAT) }.let { l -> val b = p.layout.boxes(p); l.sortedWith(compareBy({ b[it]!!.y }, { b[it]!!.x })) }
                while (p.focus != to) key(if (order.indexOf(p.focus) < order.indexOf(to)) Key.RIGHT else Key.LEFT); key(Key.OK); return wait(3) }
            if (p.focus.key in setOf(Btn.MAT, Btn.SHOVEL, Btn.DRAWER)) key(Key.UP)
        }
        go(to); key(Key.OK)
    }
    fun press(k: Btn, n: Int = 0) = if (tv) remote(k, n) else tap(k, n)

    fun wants() = p.scene(0f).let { s -> (0 until s.wants).map { s.want[it] } }
    fun cellOf(e: Int) = e and 4095
    fun blockOf(e: Int) = Block.ALL[e shr 12 and 255]
    /** In der Werkstatt folgt das Kind dem, was leuchtet, bis es zurück auf der Insel ist. */
    fun discover() { var n = 0; while (p.page == Page.SHOP) { assertTrue(n++ < 40); val h = p.hint; if (h != null) press(h.key, h.n); wait(60) } }
    /** Schlägt die Pläne auf und tippt auf diesen. */
    fun choose(id: String) { val i = PLANS.indexOfFirst { it.id == id }; press(Btn.PLANS); while (Id(Btn.CARD, i) !in p.layout.boxes(p)) press(Btn.NEXT); press(Btn.CARD, i) }
    /** Vom Bauplan bis zum Einzug, oder bis [enough]. */
    fun plan(id: String, enough: () -> Boolean = { false }, hooks: (Int) -> Unit = {}) {
        choose(id); assertEquals(id, p.plan?.id); var n = 0
        while (p.plan != null && !enough()) {
            assertTrue("$id kommt nicht voran, Schicht ${p.layer}", n++ < 400); hooks(n)
            if (p.page == Page.SHOP) { discover(); continue }
            val q = p.sheet; if (q != null) { if (q.full) wait(160) else press(Btn.BUNDLE, q.offer.indexOfLast { it <= q.left }); sheets++; continue }
            wait(); if (p.sheet != null || p.scene(0f).next < 0) { wait(60); continue }
            val open = wants().filter { it and Scene.DONE == 0 }; val e = if (tv) open.first { cellOf(it) == (if (p.cursor >= 0 && open.any { o -> cellOf(o) == p.cursor }) p.cursor else p.scene(0f).next) } else open.firstOrNull { it and Scene.OPEN == 0 } ?: open[0]
            val b = blockOf(e); if (!p.knows(b)) { press(Btn.MAT, p.mats.indexOf(b)); continue }
            if (p.hand != b && (p.plan!!.help != Help.COLOR || e and Scene.OPEN != 0 || p.hand == null)) press(Btn.MAT, p.mats.indexOf(b))
            if (tv) key(Key.OK) else { touch(cellOf(e)); if (p.page == Page.WORLD && p.plan != null && p.sheet == null && p.settled) assertEquals("$id ${xyz(cellOf(e))}", b, p.world[cellOf(e)]) }
        }
    }
    companion object { fun xyz(c: Int) = "(${c.cx},${c.cy},${c.cz})" }
}
fun Collection<Spot<Int>>.reach(from: Int): Set<Int> { val l = toList(); val seen = hashSetOf(from); val open = ArrayDeque(seen); while (open.isNotEmpty()) { val o = open.removeFirst(); for (k in Key.entries) if (k != Key.OK) l.next(o, k).let { if (seen.add(it)) open += it } }; return seen }
val MID = at(8, 8, 3)
