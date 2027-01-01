package app.meinplayer.inselretter

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import app.meinplayer.spiel.Baker
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Der Finger eines Kindes auf der Insel: Er trifft knapp daneben, rutscht beim Tippen ein wenig, und daneben ruht oft noch ein Daumen. */
@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34])
class FingerTest(private val name: String, private val window: String) {
    @get:Rule(order = 0) val size = object : ExternalResource() { override fun before() = RuntimeEnvironment.setQualifiers(window) }
    @get:Rule(order = 1) val ui = createComposeRule()
    private val ears = FakeEars(); private lateinit var play: Play; private var d = 1f
    @Before fun sync() { Baker.direct = true }
    @After fun back() { Baker.direct = false }

    private fun passes(ms: Long = 100) { ui.mainClock.advanceTimeBy(ms); ui.waitForIdle() }
    private fun show(page: Page, isle: Isle, trip: Trip? = null, room: Modifier = Modifier) {
        ui.mainClock.autoAdvance = false; play = Play(FakeShelf(State(World(listOf(Own(1, isle))), Desk(page, 0, 1), trip)), ears, true, resume = page.name); ui.setContent { Box(room) { Islands(play, false) } }; passes(1000); d = ui.density.density; assertEquals(page, play.page)
    }
    private fun brush(b: Paint) { ui.runOnUiThread { play.tap(Id(Btn.BRUSH, b.ordinal)) }; passes(1000) }
    /** Ein Punkt auf dem Bildschirm, gezählt in Feldern. */
    private fun at(x: Float, y: Float): Offset { val f = play.layout.field(play.page); return Offset((f.x + x * f.u) * d, (f.y + y * f.u * DEEP) * d) }
    private val field get() = play.layout.field(play.page)
    private fun down(o: Offset, id: Int = 0) { ui.onNodeWithContentDescription("Insel").performTouchInput { down(id, o) }; passes(60) }
    private fun move(from: Offset, to: Offset, id: Int = 0, steps: Int = 6) { for (i in 1..steps) { ui.onNodeWithContentDescription("Insel").performTouchInput { moveTo(id, from + (to - from) * (i / steps.toFloat())) }; passes(32) } }
    private fun up(id: Int = 0) { ui.onNodeWithContentDescription("Insel").performTouchInput { up(id) }; passes(60) }
    private fun ground(c: Int) = play.own.isle.grounds[c]
    /** Ganz neben den Feldern, dort, wo kein Knopf ist. */
    private fun outside(): Offset { val f = field; val b = play.layout.boxes(play).values; val l = play.layout
        for (y in 1..99) for (x in listOf(1, 99, 30, 50, 70)) { val px = x * l.w / 100; val py = y * l.h / 100; if (b.none { px in it.x - 8..it.right + 8 && py in it.y - 8..it.bottom + 8 } && !(px in f.x - 2..f.x + COLS * f.u + 2 && py in f.y - 2..f.y + ROWS * f.u * DEEP + 2)) return Offset(px * d, py * d) }
        error("kein freier Rand auf $name") }

    private val tree = cell(4, 2)
    /** Knapp links vom Baum, auf leerer Wiese. */
    private fun near() = at(4f, 2.5f) - Offset(10 * d, 0f)

    @Test fun aNearMissTakesTheThingWhenTheFingerLifts() {
        show(Page.BUILD, ALL.with(tree, Ground.TREE)); brush(Paint.LAND); val from = near(); down(from); move(from, from + Offset(0f, 18 * d)); assertEquals("Solange der Finger liegt, geschieht nichts", Ground.TREE, ground(tree)); up(); assertEquals(Ground.LAND, ground(tree)); assertEquals("Hörbar", Tone.LOAD, ears.tones.last())
        ui.runOnUiThread { play.tap(Id(Btn.UNDO)) }; assertEquals("Ein Schritt zurück", Ground.TREE, ground(tree))
    }
    /** Die Spitze ragt ins Feld darüber. */
    @Test fun theTopOfAThingIsTheThing() { show(Page.BUILD, ALL.with(tree, Ground.TREE)); brush(Paint.LAND); down(at(4.5f, 1.8f)); up(); assertEquals(Ground.LAND, ground(tree)) }
    /** Wer neben einem Haus zu malen beginnt, verliert es nicht, und der Strich zählt ab seinem ersten Feld. */
    @Test fun paintingBesideAHouseKeepsIt() {
        val isle = Isle("........" + "..####.." + "..S###.." + "..####.." + "........", emptyList()).with(tree, Ground.HOUSE); show(Page.BUILD, isle); brush(Paint.LAND); val from = at(5f, 2.5f) + Offset(8 * d, 0f); down(from); move(from, at(7.5f, 2.5f)); up()
        assertEquals(Ground.HOUSE, ground(tree)); assertEquals(listOf(Ground.LAND, Ground.LAND), listOf(ground(cell(6, 2)), ground(cell(7, 2)))); ui.runOnUiThread { play.tap(Id(Btn.UNDO)) }; assertEquals("Ein Strich ist eine Handlung", isle, play.own.isle)
    }
    /** Auch ein einziger schneller Ruck vom Anfang bis zum Ende hat keine Löcher. */
    @Test fun aQuickStrokeStartsAtItsBeginning() { show(Page.BUILD, ALL); brush(Paint.TREE); val from = at(2.5f, 1.5f); down(from); move(from, at(6.5f, 1.5f), steps = 1); up(); assertEquals(List(5) { Ground.TREE }, (2..6).map { ground(cell(it, 1)) }) }
    /** Ein kleines Rutschen über die Grenze ist noch kein Strich. */
    @Test fun aSlippingFingerPaintsOneField() { show(Page.BUILD, ALL); brush(Paint.TREE); val from = at(5f, 2.5f) - Offset(5 * d, 0f); down(from); move(from, from + Offset(18 * d, 0f)); up(); assertEquals(listOf(tree), (0 until CELLS).filter { ground(it) == Ground.TREE }) }
    @Test fun aDoubleTapPlantsATree() { show(Page.BUILD, ALL); brush(Paint.TREE); repeat(2) { down(at(4.5f, 2.5f)); up() }; assertEquals(Ground.TREE, ground(tree)) }
    /** Nimmt das System den Finger weg, war es kein Tipp. */
    @Test fun aCancelledTouchTakesNothing() { show(Page.BUILD, ALL.with(tree, Ground.TREE)); brush(Paint.LAND); down(near()); ui.onNodeWithContentDescription("Insel").performTouchInput { cancel() }; passes(); assertEquals(Ground.TREE, ground(tree)); down(at(4.5f, 2.5f)); up(); assertEquals("Danach geht alles weiter", Ground.LAND, ground(tree)) }

    @Test fun aRestingThumbDoesNotLockTheIsle() {
        show(Page.BUILD, ALL.with(tree, Ground.TREE)); brush(Paint.LAND); down(outside(), 0); down(at(4.5f, 2.5f), 1); up(1); assertEquals(Ground.LAND, ground(tree)); val from = at(.5f, 4.5f); brush(Paint.WATER); down(from, 1); move(from, at(3.5f, 4.5f), 1); up(1); assertEquals("Auch malen geht", List(4) { Ground.WATER }, (0..3).map { ground(cell(it, 4)) })
        val now = play.own.isle; up(0); assertEquals("Der Daumen selbst macht nichts", now, play.own.isle)
    }
    @Test fun aRestingThumbDoesNotLockTheWay() {
        show(Page.MAP, MISSIONS[0].isle, Trip(0, listOf(Helper.OTTER), listOf(emptyList()), chosen = true)); assertEquals(Mode.PLAN, play.mode); val c = play.way.last(); down(outside(), 0); val from = at(c.col + .5f, c.row + .5f); down(from, 1); move(from, from + (at(1f, 0f) - at(0f, 0f)), 1); up(1); assertEquals(listOf(Go.RIGHT), play.trip!!.plans[0].map { it.go }); up(0); assertTrue(play.trip!!.plans[0].size == 1)
    }
    /** Der Wagen steht oft ganz am Rand. Wer knapp neben den Feldern ansetzt und hineinzieht, legt den Weg auch. */
    @Test fun aWayMayStartOutside() {
        show(Page.MAP, EDGE, Trip(-1, listOf(Helper.OTTER), listOf(emptyList()), chosen = true)); assertEquals(Mode.PLAN, play.mode); val from = at(0f, 1.5f) - Offset(4 * d, 0f); down(from); move(from, at(2.5f, 1.5f), steps = 12); up(); assertEquals(listOf(Tile(Go.RIGHT, 2)), play.trip!!.plans[0])
    }
    /** Ein Doppeltipp auf „Ändern“ trifft mit dem zweiten Tipp die eben erst erschienene Insel. Er nimmt nichts weg, auch nicht, wenn der Finger erst später geht. */
    @Test fun aTouchOnAPageJustOpenedTakesNothing() {
        show(Page.CARD, ALL.with(tree, Ground.TREE)); ui.runOnUiThread { play.tap(Id(Btn.EDIT)) }; passes(64); assertEquals(Page.BUILD, play.page); assertTrue(!play.settled); down(near()); passes(600); assertTrue(play.settled); up(); assertEquals(Ground.TREE, ground(tree)); passes(1000); down(near()); up(); assertEquals(Ground.LAND, ground(tree))
    }
    /** In einem winzigen Fenster sind die Felder kleiner als ein Finger. Was fast ein ganzes Feld weiter steht, ist trotzdem nicht gemeint. */
    @Test fun inATinyWindowNothingFarAwayGoes() {
        show(Page.BUILD, ALL.with(tree, Ground.TREE), room = Modifier.size(400.dp, 220.dp)); assertTrue("${field.u}", field.u in 10f..30f); brush(Paint.LAND); down(at(3.1f, 2.5f)); up(); assertEquals(Ground.TREE, ground(tree)); passes(1000); down(at(3.7f, 2.5f)); up(); assertEquals(Ground.LAND, ground(tree))
    }

    companion object {
        @JvmStatic @ParameterizedRobolectricTestRunner.Parameters(name = "{0}") fun windows() = listOf(
            arrayOf("handy-hoch", "w393dp-h851dp-port-420dpi"), arrayOf("handy-quer", "w851dp-h393dp-land-420dpi"), arrayOf("fold-innen", "w852dp-h883dp-port-390dpi"), arrayOf("tablet-quer", "w960dp-h600dp-land-213dpi"), arrayOf("tablet-halb", "w476dp-h600dp-port-213dpi"))
        private val EDGE = Isle("########" + "S#######" + "########" + "########" + "########", listOf(Friend(Beast.LAMB, cell(6, 3))))
        private val ALL = Isle("########" + "S#######" + "########" + "########" + "########", emptyList())
    }
}
