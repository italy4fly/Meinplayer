package app.meinplayer.klotzhafen

import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createComposeRule
import app.meinplayer.spiel.Allowance
import app.meinplayer.spiel.Key
import app.meinplayer.spiel.Time
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.math.abs

/** Ist die Spielzeit um, wird es im Hafen Abend. Niemand wird unterbrochen, und niemand sieht eine Uhr. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w960dp-h600dp-land-213dpi")
class EveningTest {
    @get:Rule val ui = createComposeRule()
    private val shelf = FakeShelf(listOf(VILLAGE)); private val ears = FakeEars()
    private var played = 0L; private var soon = 30_000L; private var end = 60_000L
    private val allowance = Allowance { played += it; if (played >= end) Time.OVER else if (played == soon) Time.SOON else Time.ENOUGH }
    private fun play(tv: Boolean = false, over: Boolean = false) = Play(shelf, ears, false, tv = tv, allowance = allowance, over = over).also { it.press(Tile.START) }
    private fun Play.run(seconds: Int) = repeat(seconds * 60) { step() }
    /** Spielt und tippt dabei alle zehn Sekunden etwas an. */
    private fun Play.busy(seconds: Int) = repeat(seconds / 10) { run(10); hover(4); leave() }

    @Test fun announcesOnceInWordsAndPicture() {
        val p = play(); p.busy(20); assertNull(p.words); p.busy(10)
        assertEquals(SOON_WORDS, p.words); assertEquals(1, ears.said.count { it == SOON_WORDS }); assertEquals(Phase.BUILD, p.phase)
        p.touch(4, 0); assertTrue("Es wird weitergebaut", p.undoable); p.busy(20); assertNull("Und dann verschwindet der Satz wieder", p.words)
        assertEquals(1, ears.said.count { it == SOON_WORDS })
    }

    @Test fun theEveningFallsSlowlyAndTheTownSleeps() {
        val p = play(); p.busy(60); assertTrue(p.ending); assertFalse(p.over); assertTrue(p.life.dark < .1f)
        var before = p.life.dark; var most = 0f
        repeat(60 * 30) { p.step(); most = maxOf(most, abs(p.life.dark - before)); before = p.life.dark }
        assertTrue("Kein Sprung: $most", most <= 1f / 1000); assertTrue(p.life.dark > .5f); assertEquals("Noch lässt sich bauen", Phase.BUILD, p.phase)
        val n = p.town.pieces.size; p.choose(1); p.touch(10, 0); assertEquals(n + 1, p.town.pieces.size); assertEquals("Alles ist gespeichert", n + 1, shelf.states!!.last().pieces.size)
        p.run(20); assertEquals(Phase.NIGHT, p.phase); assertEquals(NIGHT_WORDS, p.words); assertEquals(NIGHT_WORDS, ears.said.last())
        assertEquals("Heute weckt niemand mehr den Hafen", listOf(Tile.CLOSE), p.tiles); p.press(Tile.WAKE); assertEquals(Phase.NIGHT, p.phase)
        p.run(2); p.back(); assertTrue(p.closed)
    }

    @Test fun aFingerOnThePictureIsNeverCutOff() {
        val p = play(); p.busy(60); p.run(39)
        repeat(12) { p.hover(3 + it % 5); p.run(3); assertEquals("Der Finger zieht noch", Phase.BUILD, p.phase) }
        val n = p.town.pieces.size; p.choose(1); p.hover(10); p.touch(10, 0); assertEquals(n + 1, p.town.pieces.size)
        assertEquals(Phase.BUILD, p.phase); p.run(6); assertEquals(Phase.NIGHT, p.phase)
    }

    /** Ein vergessener Daumen oder endloses Tippen hält den Abend trotzdem nicht ewig auf. */
    @Test fun theEveningCannotBeHeldOff() {
        val a = play(); a.busy(60); a.hover(4); a.run(75); assertEquals(Phase.NIGHT, a.phase)
        played = 0; val b = play(); b.busy(60); repeat(100) { b.hover(it % COLS); b.leave(); b.run(1) }; assertEquals(Phase.NIGHT, b.phase)
    }

    @Test fun onlyPlayingCounts() {
        val p = Play(shelf, ears, false, allowance = allowance); p.run(120); assertEquals("Die Begrüssung zählt nicht", 0, played)
        p.press(Tile.START); p.run(300); assertTrue("Liegt nur offen da: $played", played in 85_000L..91_000L || p.ending)
        end = 1_000_000; played = 0; val q = play(); q.run(300); assertTrue("$played", played in 88_000L..91_000L); q.touch(4, 0); q.run(10); assertTrue("$played", played in 98_000L..101_000L)
        q.back(); q.press(Tile.DONE); val at = played; q.run(60); assertEquals("In der Nacht läuft nichts", at, played); assertFalse(q.over); assertEquals(listOf(Tile.WAKE, Tile.CLOSE), q.tiles)
    }

    @Test fun laterTheTownIsAlreadyAsleep() {
        val p = Play(shelf, ears, false, allowance = allowance, over = true); p.greet()
        assertEquals(Phase.NIGHT, p.phase); assertEquals(1f, p.life.dark, 0f); assertEquals(ASLEEP_WORDS, p.words); assertEquals(ASLEEP_WORDS, ears.said.single())
        p.press(Tile.START); p.key(Key.LEFT); p.key(Key.OK); p.press(Tile.GO_ON); assertEquals(Phase.NIGHT, p.phase); assertFalse("Schnelles Drücken schliesst nicht sofort", p.closed)
        p.run(60); assertEquals(0, played); p.key(Key.OK); assertTrue(p.closed)
    }

    @Test fun aNewMorningWakesTheTown() {
        val p = Play(shelf, ears, false, allowance = allowance, over = true); p.morning(); assertNull(p.words); assertEquals(listOf(Tile.WAKE, Tile.CLOSE), p.tiles); p.press(Tile.WAKE); assertEquals(Phase.BUILD, p.phase)
        end = 30_000; val q = play(); q.busy(30); q.run(20); val dark = q.life.dark; played = 0; q.morning(); assertFalse(q.ending); q.busy(20); assertTrue(q.life.dark < dark); assertEquals(Phase.BUILD, q.phase)
    }

    /** Der Satz verdeckt den Wunsch: Mit der Fernbedienung darf der Rahmen nie auf etwas stehen, das niemand sieht. */
    @Test fun theFrameNeverHidesBehindTheWords() {
        val p = play(tv = true); p.press(Top.IDEA); assertTrue(p.idea != null)
        p.key(Key.UP); repeat(9) { p.key(Key.LEFT) }; while (p.topAt != Top.WISH) p.key(Key.RIGHT)
        p.busy(20); p.run(10); assertEquals(SOON_WORDS, p.words); assertTrue("${p.topAt}", p.topAt in setOf(Top.MOON, Top.SOUND, Top.UNDO, Top.IDEA, Top.KIRO))
        repeat(9) { p.key(Key.LEFT); assertFalse(p.topAt == Top.WISH || p.topAt == Top.SKIP) }
        soon = -1; end = 1_000_000; p.run(17); assertNull(p.words); assertTrue("Danach ist der Wunsch wieder da", Top.WISH in p.tops)
    }

    /** Ohne Spielzeit bleibt alles, wie es in der Probe-App ist. */
    @Test fun withoutAllowanceNothingEnds() { val p = Play(shelf, ears, false); p.press(Tile.START); p.busy(600); assertEquals(Phase.BUILD, p.phase); assertNull(p.words); assertFalse(p.ending) }

    private fun shot(name: String) { ui.mainClock.advanceTimeBy(48); ui.onNode(isRoot()).captureRoboImage("${System.getProperty("bilder")}/$name.png") }
    private fun pages(name: String, tv: Boolean) {
        ui.mainClock.autoAdvance = false
        val p = play(tv); ui.setContent { Harbour(p, tv) }
        p.busy(30); p.run(1); shot("$name-1-bald"); p.busy(30); p.run(25); shot("$name-2-daemmert"); p.run(25); shot("$name-3-schlaeft")
    }
    @Test fun tablet() = pages("feierabend-tablet", false)
    @Test @Config(qualifiers = "w960dp-h540dp-land-television-xhdpi") fun television() = pages("feierabend-tv", true)
    @Test @Config(qualifiers = "w780dp-h360dp-land-xhdpi") fun phone() = pages("feierabend-handy", false)
    @Test @Config(qualifiers = "w640dp-h360dp-land-xhdpi", fontScale = 1.5f) fun smallPhoneBigLetters() = pages("feierabend-klein", false)
    @Test @Config(qualifiers = "w883dp-h852dp-land-390dpi") fun unfolded() = pages("feierabend-fold", false)
    @Test @Config(qualifiers = "w600dp-h960dp-port-213dpi") fun tabletUpright() = pages("feierabend-hochkant", false)
    @Test fun asleep() { ui.mainClock.autoAdvance = false; val p = Play(shelf, ears, false, allowance = allowance, over = true); ui.setContent { Harbour(p, false) }; shot("feierabend-tablet-4-schon") }
}
