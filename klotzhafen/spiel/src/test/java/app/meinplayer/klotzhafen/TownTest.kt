package app.meinplayer.klotzhafen

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.random.Random

class TownTest {
    private fun Town.sound() {
        for (p in pieces) if (p.kind != Kind.BOAT) assertTrue("$p hängt in der Luft", p.y == 0 || p.cols.any { at(it, p.y - 1) != null })
        for (a in pieces) for (b in pieces) if (a.id < b.id && (a.kind == Kind.BOAT) == (b.kind == Kind.BOAT)) assertFalse("$a steckt in $b", a.cols.any { it in b.cols } && a.y < b.top && b.y < a.top)
        assertTrue(heights.all { it <= ROWS })
    }

    private fun wild(seed: Int, steps: Int = 70): Town {
        val r = Random(seed); var t = Town.EMPTY
        repeat(steps) { i -> t = if (t.pieces.isNotEmpty() && r.nextInt(5) == 0) t.remove(t.pieces.random(r).id) else t.place(i + 1, Kind.entries.random(r), r.nextInt(COLORS), r.nextInt(COLS)) ?: t }
        return t
    }

    @Test fun anyOrderGivesASoundTown() = repeat(400) { wild(it).sound() }

    @Test fun piecesFallOnTop() {
        val t = build(Kind.STONE at (0 to 4), Kind.STONE at (1 to 4), Kind.LONG at (2 to 4))
        assertEquals(listOf(0, 1, 2), t.pieces.map { it.y })
        assertEquals(3, t.heights[5]) // Der lange Stein ragt nach rechts hinaus.
    }

    @Test fun theRoofStaysOnTop() {
        val t = build(Kind.STONE at (0 to 4), Kind.ROOF at (0 to 4), Kind.WINDOW at (0 to 4))
        assertEquals(Kind.ROOF, t.at(4, 2)!!.kind); assertEquals(Kind.WINDOW, t.at(4, 1)!!.kind)
    }

    @Test fun aBridgeLeadsOverTrees() {
        val t = build(Kind.TREE at (2 to 6), Kind.STONE at (0 to 5), Kind.BRIDGE at (1 to 6))
        assertEquals(Kind.TREE, t.at(6, 0)!!.kind); assertEquals(1, t.pieces.first { it.kind == Kind.BRIDGE }.y)
    }

    @Test fun takingAwayLetsTheRestSink() {
        val t = build(Kind.STONE at (0 to 4), Kind.WINDOW at (1 to 4), Kind.ROOF at (2 to 4))
        assertEquals(listOf(Kind.WINDOW, Kind.ROOF), t.remove(1).column(4).reversed().map { it.kind })
        assertEquals(2, t.remove(1).heights[4])
    }

    @Test fun aFullColumnMovesToTheNearestFreeOne() {
        var t = Town.EMPTY
        repeat(ROWS) { t = t.place(it + 1, Kind.STONE, 0, 0)!! }
        assertEquals(1, t.place(99, Kind.STONE, 0, 0)!!.pieces.first { it.id == 99 }.x)
    }

    @Test fun boatsFindRoomUntilTheWaterIsFull() {
        var t = Town.EMPTY
        repeat(COLS / 2) { t = t.place(it + 1, Kind.BOAT, 0, 0)!! }
        assertNull(t.place(99, Kind.BOAT, 0, 0)); t.sound()
    }

    @Test fun edgesNeverStickOut() = Kind.entries.forEach { k -> for (c in 0 until COLS) assertTrue(Town.EMPTY.place(1, k, 0, c)!!.pieces[0].cols.all { it in 0 until COLS }) }

    @Test fun saveAndLoad() = repeat(60) {
        val states = listOf(Town.EMPTY, wild(it, 20), wild(it))
        assertEquals(states.map { t -> t.pieces }, read(write(State(states)))!!.states.map { t -> t.pieces })
    }

    @Test fun brokenFilesNeverHurt() {
        assertNull(read("")); assertNull(read("irgendwas")); assertNull(read("klotzhafen 1")); assertNull(read("\u0000\u0000"))
        val good = write(State(listOf(VILLAGE))); val r = Random(3)
        for (cut in 14 until good.length) assertNotNull(read(good.take(cut))!!.town.also { it.sound() })
        repeat(500) {
            val chars = good.toCharArray(); repeat(12) { chars[13 + r.nextInt(chars.size - 13)] = "0123456789,;x-\n"[r.nextInt(15)] }
            read(String(chars))!!.states.forEach { t -> t.sound() }
        }
        assertEquals(listOf(5), read("klotzhafen 1\n1,s,0,99;2,s,77,3;3,z,0,3;4;5,s,1,3;5,s,1,4;,,,")!!.town.pieces.map { it.id })
    }

    @Test fun kiroNeverGetsStuck() = repeat(300) { seed ->
        val r = Random(seed); var t = wild(seed); val k = Kiro(tops(t), r.nextInt(COLS)); k.run()
        var steps = 0; var changes = 0
        while (k.running) {
            k.step(); assertTrue("Stadt $seed: Kiro kommt nicht an", steps++ < 60 * 90)
            assertTrue(k.x in 0f..COLS.toFloat() && k.y >= 0f)
            assertTrue("Sprung", abs(k.x - k.px) < .25f && abs(k.y - k.py) < .45f)
            if (steps % 90 == 0 && changes++ < 6) { t = if (r.nextBoolean() && t.pieces.isNotEmpty()) t.remove(t.pieces.random(r).id) else t.place(1000 + steps, Kind.entries.random(r), 0, r.nextInt(COLS)) ?: t; k.changed(tops(t)) }
        }
        val c = k.x.toInt()
        assertEquals("Er sitzt oben auf", tops(t)[c], k.y, .02f); assertEquals(c + .5f, k.x, .02f)
    }

    @Test fun routesJoinUp() = repeat(200) { seed ->
        val h = tops(wild(seed)); val legs = route(h, 0, COLS - 1) + route(h, COLS - 1, 0)
        legs.zipWithNext { a, b -> assertEquals(a.x1, b.x0, 0f); assertEquals(a.y1, b.y0, 0f) }
        assertTrue(legs.all { it.ticks > 0 })
    }

    @Test fun everyIdeaIsShownCorrectlyAndStartsUnsolved() = IDEAS.forEach { i ->
        assertFalse(i.say, i.met(Town.EMPTY)); assertTrue(i.say, i.met(i.sample)); i.sample.sound()
        assertFalse(i.say, i.sample.pieces.all { i.met(i.sample.remove(it.id)) })
    }

    @Test fun ideasAreNotFooled() {
        fun idea(word: String) = IDEAS.first { word in it.say }
        assertFalse(idea("drei Fenstern").met(build(Kind.WINDOW at (0 to 4), Kind.WINDOW at (0 to 4), Kind.WINDOW at (0 to 4))))
        assertTrue(idea("drei Fenstern").met(build(Kind.WINDOW at (0 to 4), Kind.WINDOW at (3 to 4), Kind.WINDOW at (0 to 4), Kind.ROOF at (0 to 4))))
        assertFalse(idea("abwechselnd").met(build(Kind.STONE at (1 to 4), Kind.STONE at (1 to 5), Kind.STONE at (1 to 6), Kind.STONE at (1 to 7))))
        assertFalse(idea("über das Wasser").met(build(Kind.BRIDGE at (0 to 4))))
        assertTrue(idea("Treppe").met(build(Kind.STONE at (0 to 5), Kind.STONE at (0 to 5), Kind.STONE at (0 to 5), Kind.STONE at (0 to 6), Kind.STONE at (0 to 6), Kind.STONE at (0 to 7))))
        assertFalse(idea("gleich hohe").met(build(Kind.STONE at (0 to 3), Kind.ROOF at (0 to 3), Kind.STONE at (0 to 6), Kind.STONE at (0 to 6), Kind.ROOF at (0 to 6))))
    }

    @Test fun solvedIdeasAreNotOfferedAgain() {
        assertEquals(1, nextIdea(Town.EMPTY, 0)); assertEquals(0, nextIdea(Town.EMPTY, IDEAS.lastIndex))
        val tower = IDEAS.indexOfFirst { "Leuchtturm" in it.say }
        assertEquals(tower + 1, nextIdea(IDEAS[tower].sample, tower - 1))
    }

    // --- Die Wünsche, gespielt wie von einem Kind ---

    private fun wish(at: Int, ears: FakeEars) = Play(FakeShelf(), ears, false).also { p -> p.press(Tile.START); repeat(at + 1) { p.press(Top.IDEA) }; assertEquals(IDEAS[at], p.idea) }
    @Test fun allElevenWishesCanBePlayed() {
        assertEquals(11, IDEAS.size)
        for ((n, idea) in IDEAS.withIndex()) {
            val ears = FakeEars(); val p = wish(n, ears); for (q in idea.sample.pieces) { p.choose(q.kind.ordinal + 1); p.paint(q.color); p.touch(q.x + (q.kind.w - 1) / 2, 0) }
            assertTrue(idea.say, p.thanks); repeat(300) { p.step() }; assertEquals(idea.say, 1, ears.tones.count { it == Tone.JOY }); assertEquals(idea.say, 1, ears.said.count { it == "Oh, wie schön. Danke." }); assertNull(p.idea)
        }
    }
    /** Eine Brücke über den Kanal ist eine Brücke über das Wasser, auch wenn ein Ende noch über dem Wasser hängt. */
    @Test fun theBridgeWishFromThreeColumns() {
        val n = IDEAS.indexOfFirst { "über das Wasser" in it.say }
        for (c in 0 until COLS) { val p = wish(n, FakeEars()); p.choose(Kind.BRIDGE.ordinal + 1); p.touch(c, 0); assertEquals("Tipp auf Spalte $c", c in 8..10, p.thanks) }
    }
}
