package app.meinplayer.klotzhafen

import app.meinplayer.spiel.Key
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.random.Random

class PlayTest {
    private val shelf = FakeShelf(); private val ears = FakeEars()
    private fun play(tv: Boolean = false, calm: Boolean = false) = Play(shelf, ears, calm, tv = tv).also { it.press(Tile.START) }
    private fun Play.run(n: Int) = repeat(n) { step() }
    private fun Play.keys(vararg k: Key) = k.forEach { key(it) }

    @Test fun everyActionIsSavedAndUndoWorksAfterARestart() {
        val a = play(); a.touch(4, 0); a.touch(4, 0); a.touch(6, 0)
        assertEquals(a.town.pieces, shelf.states!!.last().pieces)
        val b = play(); assertEquals(a.town.pieces, b.town.pieces)
        b.undo(); assertEquals(2, b.town.pieces.size); b.undo(); b.undo(); assertFalse(b.undoable); b.undo(); assertTrue(b.town.pieces.isEmpty())
    }

    @Test fun startingAfreshCanBeTakenBack() {
        val p = play(); p.touch(4, 0); val before = p.town.pieces
        p.back(); p.press(Tile.NEW); assertTrue(p.town.pieces.isEmpty()); assertEquals(Top.UNDO, p.topAt); p.undo(); assertEquals(before, p.town.pieces)
    }

    @Test fun takingAwayHitsTheTouchedPiece() {
        val p = play(); repeat(3) { p.touch(4, 0) }; val low = p.town.at(4, 0)!!.id
        p.choose(TAKE); p.touch(4, 0); assertTrue(p.town.pieces.none { it.id == low }); assertEquals(2, p.town.heights[4])
        p.hover(4, 0); assertEquals("Der Rahmen zeigt denselben Stein", p.town.at(4, 0), p.target)
        p.touch(9, 0); assertEquals("Danebentippen ändert nichts", 2, p.town.pieces.size)
    }

    @Test fun remoteAloneCanDoEverything() {
        val p = play(tv = true)
        assertEquals(Zone.FIELD, p.zone); p.key(Key.OK); assertEquals(1, p.town.pieces.size)
        p.keys(Key.DOWN); assertEquals(Zone.TRAY, p.zone); repeat(2) { p.key(Key.RIGHT) }; assertEquals(Kind.WINDOW, p.kind)
        p.keys(Key.OK, Key.OK); assertEquals(Kind.WINDOW, p.town.at(p.col, 1)!!.kind)
        p.key(Key.DOWN); repeat(20) { p.key(Key.LEFT) }; assertEquals(POT, p.trayAt); p.key(Key.OK); assertEquals(Zone.POTS, p.zone)
        p.keys(Key.RIGHT, Key.RIGHT, Key.OK); assertEquals(2, p.color); assertEquals(Zone.FIELD, p.zone); p.key(Key.OK); assertEquals(2, p.town.at(p.col, 2)!!.color)
        // Mit dem Greifhaken wandert der Rahmen in der Spalte nach unten bis zum untersten Stein.
        p.key(Key.DOWN); repeat(20) { p.key(Key.RIGHT) }; assertTrue(p.taking); p.keys(Key.UP, Key.DOWN, Key.DOWN); val low = p.target!!; assertEquals(0, low.y)
        p.key(Key.OK); assertTrue(p.town.pieces.none { it.id == low.id })
        repeat(5) { p.key(Key.UP) }; assertEquals(Zone.TOP, p.zone); repeat(9) { p.key(Key.LEFT) }; assertEquals(Top.MOON, p.topAt); p.key(Key.OK); assertEquals(Phase.MENU, p.phase)
        p.keys(Key.RIGHT, Key.OK); assertEquals(Phase.NIGHT, p.phase); p.run(100); p.key(Key.OK); assertTrue(p.closed)
    }

    /** Zehntausend wilde Tastendrücke: Es gibt immer einen gültigen Platz für den Rahmen und nie einen Absturz. */
    @Test fun wildKeysNeverLoseTheFrame() = repeat(20) { seed ->
        val r = Random(seed); val p = Play(FakeShelf(), FakeEars(), false, tv = true)
        repeat(1500) {
            if (r.nextInt(25) == 0 && p.phase != Phase.NIGHT) p.back() else if (r.nextInt(12) == 0 && p.phase == Phase.BUILD) p.touch(r.nextInt(COLS), r.nextInt(-1, ROWS)) else p.key(Key.entries.random(r))
            p.run(r.nextInt(8))
            when { p.phase != Phase.BUILD -> assertTrue(p.tileAt in p.tiles.indices); p.zone == Zone.TOP -> assertTrue(p.topAt in p.tops); p.zone == Zone.FIELD -> assertTrue(p.col in 0 until COLS && p.deep in 0..ROWS); else -> assertTrue(p.trayAt in POT..TAKE) }
        }
    }

    @Test fun backAlwaysPassesACalmPage() {
        val p = play(); p.back(); assertEquals(Phase.MENU, p.phase); p.back(); assertEquals(Phase.BUILD, p.phase)
        p.choose(POT); p.back(); assertEquals(Phase.BUILD, p.phase); assertFalse(p.zone == Zone.POTS)
        val q = Play(shelf, ears, false); q.back(); assertEquals(Phase.NIGHT, q.phase); q.back(); assertFalse("Doppelt gedrückt", q.closed); q.run(100); q.back(); assertTrue(q.closed)
    }

    @Test fun aWishIsThankedOnceAndGoesAway() {
        val p = play(); p.press(Top.IDEA); val first = p.idea!!; assertEquals(first.say, ears.said.last())
        p.touch(5, 0); p.choose(Kind.WINDOW.ordinal + 1); p.touch(5, 0); assertFalse(p.thanks); p.choose(Kind.ROOF.ordinal + 1); p.touch(5, 0)
        assertTrue(p.thanks); assertEquals(1, ears.tones.count { it == Tone.JOY }); p.touch(7, 0); assertEquals(1, ears.tones.count { it == Tone.JOY })
        p.run(260); assertNull(p.idea); assertFalse(p.thanks)
        p.press(Top.IDEA); p.press(Top.SKIP); assertNull(p.idea)
        p.press(Top.IDEA); p.press(Top.WISH); p.back(); p.press(Tile.DONE); p.press(Tile.WAKE); assertTrue(p.topAt in p.tops)
    }

    @Test fun soundOffIsReallySilent() {
        val p = play(); p.back(); p.press(Tile.WAVES); assertTrue(ears.sea); p.press(Tile.GO_ON); p.press(Top.SOUND); assertFalse(ears.sea); ears.said.clear(); ears.tones.clear()
        p.touch(4, 0); p.choose(3); p.press(Top.IDEA); p.press(Top.KIRO); p.run(200); assertTrue(ears.said.isEmpty() && ears.tones.isEmpty()); assertFalse(play().sound)
    }

    @Test fun wavesAreOffAtFirst() { play(); assertFalse(ears.sea) }

    /** Dämmerung und Stein: Nichts ändert sich auf einen Schlag. */
    @Test fun nothingJumps() {
        shelf.states = listOf(VILLAGE); val p = play(); var before = p.life.dark; var most = 0f
        repeat(DAY + 2 * FADE + EVENING) { if (it == 5000) p.press(Top.KIRO); p.step(); most = maxOf(most, abs(p.life.dark - before)); before = p.life.dark }
        assertTrue(most <= 1f / 400); p.back(); p.press(Tile.DONE); p.run(600); assertEquals(1f, p.life.dark, 0f); before = 1f; p.press(Tile.WAKE); p.step(); assertTrue(before - p.life.dark < .01f)
    }

    @Test fun theTownComesAlive() {
        val p = play(); assertEquals(0, p.life.people.size)
        p.touch(4, 0); p.choose(Kind.ROOF.ordinal + 1); p.touch(4, 0); assertEquals(1, p.life.people.size); assertTrue("zieht jemand ein" in ears.said.last())
        p.choose(TAKE); p.touch(4, 1); assertEquals(0, p.life.people.size)
        shelf.states = listOf(VILLAGE); val q = play(); val window = q.town.pieces.first { it.kind == Kind.WINDOW }.id
        assertEquals(0f, q.life.light(window), 0f); q.back(); q.press(Tile.DONE); q.run(420); assertTrue(q.life.light(window) > .9f); q.run(900); assertEquals(0f, q.life.light(window), 0f); assertTrue(q.life.people.all { it.out == 0f })
    }

    @Test fun reducedMotionStandsStill() {
        shelf.states = listOf(VILLAGE); val p = play(calm = true); p.run(60); val x = p.life.people.map { it.x }; p.run(600); assertEquals(x, p.life.people.map { it.x })
        assertEquals(0f, p.life.sway(.1f, 1f, 0f), 0f); p.touch(5, 0); p.step(); assertTrue(p.life.blocks.all { it.left == 0 })
    }

    /** Im laufenden Spiel darf kein Müll entstehen, sonst ruckelt es auf schwachen Geräten beim Aufräumen. */
    @Test fun runningCreatesNoGarbage() {
        shelf.states = listOf(VILLAGE); val p = play(); p.run(20_000)
        // Der Zähler gehört zum Rechner und nicht zu Android, darum der Umweg über den Namen.
        val bean = Class.forName("java.lang.management.ManagementFactory").getMethod("getThreadMXBean").invoke(null)
        val count = Class.forName("com.sun.management.ThreadMXBean").getMethod("getThreadAllocatedBytes", Long::class.java)
        fun bytes() = count.invoke(bean, Thread.currentThread().id) as Long
        bytes(); val before = bytes(); repeat(6000) { p.step() }; val used = bytes() - before
        assertTrue("$used Bytes in 6000 Schritten", used < 6000)
    }

    /** Ein Kind baut weiter, während Kiro läuft: Er kommt trotzdem an beide Enden der Stadt. */
    @Test fun buildingDoesNotCutKirosTourShort() {
        val p = play(); p.touch(6, 0); p.run(120); p.press(Top.KIRO); val seen = HashSet<Int>()
        for (n in 0 until 9000) { if (n % 200 == 50 && n < 1000) p.touch(3 + n / 200, 0); p.step(); seen += p.life.kiro.x.toInt(); if (n > 1000 && !p.life.kiro.running) break }
        assertTrue("$seen", 0 in seen && COLS - 1 in seen)
    }

    /** Gleich nach einem Stein, der Kiro anhebt, zählt sein Knopf auch. */
    @Test fun kirosButtonAlwaysAnswers() {
        val p = play(); p.touch(SHORES[0].first, 0); p.press(Top.KIRO); p.run(120); assertTrue(p.life.kiro.running); assertTrue(p.life.kiro.x < 3f)
    }

    @Test fun whenEverythingIsFullThePictureShowsTheWayOut() {
        val p = play(); repeat(COLS * ROWS) { p.touch(it % COLS, 0) }; assertFalse(p.full); p.touch(3, 0); assertTrue(p.full); assertTrue("wegnehmen" in ears.said.last())
        p.choose(TAKE); assertFalse(p.full); p.touch(3, 0); p.choose(1); p.touch(3, 0); assertEquals(COLS * ROWS, p.town.pieces.size)
    }

    @Test fun theIdeaButtonAnswersEvenWithoutAnOpenWish() {
        val rich = build(*(List(3) { Kind.WINDOW at (0 to 3) } + (Kind.ROOF at (0 to 3)) + (Kind.LAMP at (0 to 3)) + List(3) { Kind.STONE at (1 to 5) } + (Kind.ROOF at (0 to 5)) +
            List(3) { Kind.TREE at (2 to it) } + List(3) { Kind.TOWER at (0 to 6) } + List(4) { Kind.STONE at (it % 2 to 7 + it) } + (Kind.TREE at (2 to 9)) + (Kind.BRIDGE at (1 to 9)) +
            List(4) { Kind.STONE at (0 to 12) } + List(5) { Kind.STONE at (0 to 13) } + (Kind.BOAT at (0 to 3)) + (Kind.BOAT at (0 to 7))).toTypedArray())
        assertNull(IDEAS.firstOrNull { !it.met(rich) }?.say); shelf.states = listOf(rich); val p = play(); ears.said.clear()
        p.press(Top.IDEA); assertEquals(listOf("Im Hafen sind gerade alle glücklich."), ears.said); assertNull(p.idea); assertTrue(p.life.joy > 0)
    }

    @Test fun mashingOkStillShowsTheGoodNight() {
        val p = play(tv = true); p.back(); p.keys(Key.RIGHT, Key.OK, Key.OK, Key.OK); assertEquals(Phase.NIGHT, p.phase); assertFalse(p.closed); p.run(100); p.key(Key.OK); assertTrue(p.closed)
    }

    @Test fun wavesAreHeardEvenIfTheSoundWasOff() { val p = play(); p.press(Top.SOUND); p.back(); p.press(Tile.WAVES); assertTrue(p.sound && p.waves && ears.sea) }

    /** Eine beschädigte Datei mit unmöglichen Nummern: Das Vorbild unter dem Finger darf sie nicht mit einem Stein verwechseln. */
    @Test fun impossibleNumbersInAFileDoNotConfuseTheGame() {
        shelf.states = read("klotzhafen 1\n-1,r,3,9;2147483647,s,0,4;5,s,1,4")!!.states; val p = play(); p.hover(6); assertEquals(6, p.ghost!!.x); p.touch(6, 0); p.touch(6, 0)
        assertEquals(p.town.pieces.size, p.town.pieces.map { it.id }.toSet().size); assertTrue(p.town.pieces.all { it.id > 0 })
    }
}
