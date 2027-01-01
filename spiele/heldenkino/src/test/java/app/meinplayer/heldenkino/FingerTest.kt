package app.meinplayer.heldenkino

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.performTouchInput
import app.meinplayer.spiel.Baker
import app.meinplayer.spiel.Rect4
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Ein Kinderfinger trifft oft knapp daneben, tippt doppelt, oder ein Daumen ruht schon am Rand. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w960dp-h600dp-land-213dpi")
class FingerTest {
    @get:Rule val ui = createComposeRule()
    private var play by mutableStateOf<Play?>(null); private val p get() = play!!
    private val ears = FakeEars(); private val d get() = ui.density.density; private var w = 0f; private var h = 0f
    @Before fun sync() { Baker.direct = true }
    @After fun back() { Baker.direct = false }

    private fun tick(ms: Long = 300) { ui.mainClock.advanceTimeBy(ms); ui.waitForIdle() }
    private fun show() { ui.mainClock.autoAdvance = false; ui.setContent { Box(Modifier.fillMaxSize()) { play?.let { key(it) { Cinema(it, false) } } } } }
    private fun open(desk: Desk, heroes: List<Hero> = HEROES) { ui.runOnUiThread { play = Play(FakeShelf(State(World(heroes, FILMS), desk)), ears, true, desk.page.name) }; repeat(2) { tick(400) }; assertTrue(p.settled); ears.tones.clear(); ears.said.clear(); ui.onNode(isRoot()).fetchSemanticsNode().size.let { w = it.width / d; h = it.height / d } }
    private fun boxes() = Plan(w, h, false).boxes(p)
    private fun touch(x: Float, y: Float) { ui.onNode(isRoot()).performTouchInput { down(Offset(x * d, y * d)); advanceEventTime(90); up() }; ui.waitForIdle() }
    /** Welcher Knopf gedrückt wurde. Wer den Raum oder das Bild wechselt, nimmt den Rahmen mit. */
    private fun hit() = when { p.page == Page.FOYER -> Id(Btn.HOME); p.page == Page.SHOW -> Id(Btn.ACTION); p.film!!.panels.size < MOST -> Id(Btn.CUT); else -> p.focus }
    private fun Rect4.away(px: Float, py: Float): Float { val dx = maxOf(x - px, px - right, 0f); val dy = maxOf(y - py, py - bottom, 0f); return dx * dx + dy * dy }

    /** Was breit genug ist, braucht daneben keinen Platz mehr. */
    private fun Rect4.reaches(px: Float, py: Float) = maxOf(x - px, px - right) < (100 - w) / 2 && maxOf(y - py, py - bottom) < (100 - h) / 2

    /** Rund um jeden runden Knopf und jedes kleine Bild: Ein Tipp knapp daneben gilt dem, was am nächsten liegt. Ein Tipp darauf gilt immer ihm selbst, auch dicht an seinem Rand. */
    private fun nearMisses() {
        show(); val desk = Desk(Page.COMIC, 1, 2, 1, tab = Tab.PLACE); open(desk); var near = 0; val small = setOf(Btn.HOME, Btn.SOUND, Btn.UNDO, Btn.SWAP, Btn.CUT, Btn.PANEL)
        val all = boxes(); val whole = all.values.toList()
        for ((id, r) in all) for (out in listOf(-3f, 5f)) for ((x, y) in listOf(r.x + r.w / 2 to r.y - out, r.x + r.w / 2 to r.bottom + out, r.x - out to r.y + r.h / 2, r.right + out to r.y + r.h / 2)) {
            if (out > 0 && (id.key !in small || !r.reaches(x, y)) || x < 1 || y < 1 || x > w - 1 || y > h - 1 || out > 0 && whole.any { it.away(x, y) == 0f }) continue
            // Genau zwischen zweien ist beides recht.
            val want = all.entries.filter { out < 0 || it.key.key != Btn.PREVIEW && it.value.reaches(x, y) }.sortedBy { it.value.away(x, y) }.let { e -> e.filter { it.value.away(x, y) < e[0].value.away(x, y) + 1 } }.map { it.key }
            open(desk); touch(x, y); assertTrue("Neben $id bei $x/$y: ${hit()} statt $want", hit() in want && !p.keys); assertTrue("Neben $id bleibt es still", ears.tones.isNotEmpty() || hit().key in setOf(Btn.UNDO, Btn.SOUND, Btn.ACTION)); if (out > 0) near++
        }
        assertTrue("$near Tipps daneben", near >= 11)
    }
    @Test fun aNearMissCountsOnTheTablet() = nearMisses()
    @Test @Config(qualifiers = "w851dp-h393dp-land-420dpi") fun aNearMissCountsOnThePhone() = nearMisses()
    @Test @Config(qualifiers = "w393dp-h851dp-port-420dpi") fun aNearMissCountsOnTheUprightPhone() = nearMisses()

    /** Ein Daumen, der lange am Rand ruht, drückt beim Hochheben nichts, was er nicht berührt. Auf dem Knopf selbst zählt auch ein langer Druck. */
    private fun restingThumb() {
        show(); val desk = Desk(Page.COMIC, 1, 2, 1, tab = Tab.PLACE); open(desk); val all = boxes().values.toList(); val cut = boxes().getValue(Id(Btn.CUT)); var n = 0
        fun hold(x: Float, y: Float) { open(desk); ui.onNode(isRoot()).performTouchInput { down(Offset(x * d, y * d)) }; tick(1500); ui.onNode(isRoot()).performTouchInput { up() }; tick(50) }
        for (i in 0..9) { val t = (i + .5f) / 10; for ((x, y) in listOf(w * t to 5f, w * t to h - 5, 5f to h * t, w - 5 to h * t) + if (i == 0) listOf(cut.right + 4 to cut.y + cut.h / 2, cut.x + cut.w / 2 to cut.bottom + 4) else emptyList()) if (all.none { it.away(x, y) == 0f }) { hold(x, y); n++
            assertEquals("Daumen bei $x/$y", listOf(Page.COMIC, FILMS[1].panels, 1, false, true), listOf(p.page, p.film!!.panels, p.panel, p.swapping, p.sound)); assertTrue("Daumen bei $x/$y", ears.tones.isEmpty() && ears.said.isEmpty()) } }
        assertTrue("$n Stellen", n > 15); hold(cut.x + cut.w / 2, cut.y + cut.h / 2); assertEquals(FEWEST, p.film!!.panels.size)
    }
    @Test fun aRestingThumbPressesNothingOnTheTablet() = restingThumb()
    @Test @Config(qualifiers = "w393dp-h851dp-port-420dpi") fun aRestingThumbPressesNothingOnTheUprightPhone() = restingThumb()

    /** Nach dem Schnitt ist die Schere weg. Der zweite Tipp eines Doppeltipps trifft dann nicht den Knopf daneben, der Pfeil zurück aber zählt sofort. */
    @Test @Config(qualifiers = "w476dp-h600dp-port-213dpi") fun aDoubleTapOnTheScissorsOnlyCuts() {
        show(); val desk = Desk(Page.COMIC, 1, 2, 1, tab = Tab.PLACE); open(desk); val all = boxes(); val r = all.getValue(Id(Btn.CUT)); val back = all.getValue(Id(Btn.UNDO)); val y = r.y + r.h / 2
        for (x in listOf(r.x + 4, r.x + r.w / 2, r.right - 4)) { open(desk); val old = p.film!!; touch(x, y); tick(130); touch(x, y); assertEquals(FEWEST, p.film!!.panels.size); assertEquals(Page.COMIC, p.page); assertTrue("Bei $x", !p.swapping); touch(back.x + back.w / 2, back.y + back.h / 2); assertEquals(old, p.film) }
        open(desk); val x = r.x + 4; touch(x, y); tick(1000); touch(x, y); assertTrue("Später gilt der Tipp dem Nachbarn", p.swapping)
    }

    /** Der zweite Tipp auf „Dein eigenes Zeichen“ landet schon auf dem Blatt. Gemalt wird damit noch nichts, auch nicht, wenn er weiterrutscht. */
    private fun ownSign() {
        show(); open(Desk(Page.WORKSHOP, 1, 1, area = Area.EMBLEM), listOf(HEROES[0])); while (Emblem.OWN.ordinal !in p.onSheet) { p.tap(Id(Btn.MORE)); tick() }
        val r = boxes().getValue(Id(Btn.OPTION, Emblem.OWN.ordinal)); val at = Offset((r.x + r.w / 2) * d, (r.y + r.h / 2) * d); touch(at.x / d, at.y / d); assertEquals(Page.PAINT, p.page); tick(130)
        ui.onNode(isRoot()).performTouchInput { down(at); moveBy(Offset(-30 * d, 0f)) }; tick(400); ui.onNode(isRoot()).performTouchInput { moveBy(Offset(-60 * d, 0f)); up() }; tick(50); assertEquals(0L, p.hero.drawing); tick(400)
        val c = boxes().getValue(Id(Btn.CELL, 3 * 2 * HALF + 2)); touch(c.x + c.w / 2, c.y + c.h / 2); assertEquals("Danach malt der Finger", cell(2, 3), p.hero.drawing)
    }
    @Test fun aDoubleTapOnTheOwnSignPaintsNothing() = ownSign()
    @Test @Config(qualifiers = "w851dp-h393dp-land-420dpi") fun aDoubleTapOnTheOwnSignPaintsNothingOnThePhone() = ownSign()

    /** Ein Doppeltipp mit echtem Finger radiert, und ein Daumen neben dem Blatt hält den anderen Finger nicht auf. */
    private fun paper() {
        show(); val one = cell(2, 3)
        fun sheet() = open(Desk(Page.PAINT, 1, 1), listOf(HEROES[0].copy(emblem = Emblem.OWN, drawing = one)))
        sheet(); val c = boxes().getValue(Id(Btn.CELL, 3 * 2 * HALF + 2)); val x = c.x + c.w / 2; val y = c.y + c.h / 2
        touch(x, y); tick(130); touch(x, y); tick(50); assertEquals("Nach dem Doppeltipp ist es leer", 0L, p.hero.drawing); tick(600); touch(x, y); assertEquals(one, p.hero.drawing)
        sheet(); val v = Plan(w, h, false).view; val thumb = if (v.x > 12) Offset(v.x / 2 * d, y * d) else Offset(x * d, minOf(v.bottom + 6, h - 2) * d)
        ui.onNode(isRoot()).performTouchInput { down(0, thumb); advanceEventTime(300); down(1, Offset(x * d, y * d)); advanceEventTime(90); up(1); advanceEventTime(90); up(0) }; tick(50); assertEquals("Ein Daumen daneben stört nicht", 0L, p.hero.drawing)
    }
    @Test fun theBrushOnTheTablet() = paper()
    @Test @Config(qualifiers = "w393dp-h851dp-port-420dpi") fun theBrushOnTheUprightPhone() = paper()
}
