package app.meinplayer.wuerfelwelt

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.TouchInjectionScope
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.performTouchInput
import app.meinplayer.spiel.Baker
import app.meinplayer.spiel.LocalRadio
import app.meinplayer.spiel.RadioCorner
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Ein Kind hält das Gerät mit dem Daumen am Rand und tippt mit dem Zeigefinger, und manchmal trifft es knapp neben die Schaufel: auf der echten Seite. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w960dp-h600dp-land-213dpi")
class ThumbTest {
    @get:Rule val ui = createComposeRule()
    private lateinit var play: Play; private lateinit var view: android.view.View
    @Before fun sync() { Baker.direct = true }
    @After fun back() { Baker.direct = false }

    private val block = at(7, 9, 3); private val world = Land.MEADOW.fresh.with(Edit(block, Block.AIR, Block.RED))
    private fun go(ms: Long) = ui.mainClock.advanceTimeBy(ms)
    private fun act(what: TouchInjectionScope.() -> Unit) { ui.onNode(isRoot()).performTouchInput(what) }
    private fun show(hand: Block? = null) {
        ui.mainClock.autoAdvance = false; play = Play(FakeShelf(FULL.copy(isles = listOf(Isle(1, Land.MEADOW, world)), hand = hand)), FakeEars(), false)
        ui.setContent { view = LocalView.current; CompositionLocalProvider(LocalRadio provides RadioCorner(false, true)) { Blocks(play, false) } }; go(64); play.press(Id(Btn.START)); go(600)
        ui.runOnUiThread { view.draw(Canvas(Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888))) }; go(300); play.folk.all.clear()
    }
    private val d get() = play.port.density; private val w get() = play.layout.w * d; private val h get() = play.layout.h * d
    private fun on(c: Int) = Offset(play.port.screenX(play.view, c), play.port.screenY(play.view, c))
    /** Lauter Stellen am Rand, an denen kein Knopf liegt. */
    private val edges get() = play.layout.boxes(play).values.let { all -> listOf(Offset(w - 2 * d, h * .5f), Offset(w - 2 * d, h * .62f), Offset(2 * d, h * .45f), Offset(w / 2, 2 * d), Offset(w * .3f, 3 * d)).filter { p -> all.none { p.x / d in it.x - 1..it.right + 1 && p.y / d in it.y - 1..it.bottom + 1 } } }.also { assertTrue("${it.size}", it.size >= 3) }
    private fun again() { while (play.world != world && play.undoable) play.press(Id(Btn.UNDO)); go(600); play.folk.all.clear(); assertEquals(world, play.world) }

    /** Daumen, Finger, Finger weg, nochmals, Daumen weg: Nur der Finger gräbt. */
    private fun tapping() { show(); for (o in edges) {
        act { down(0, o) }; go(500); act { down(1, on(block)) }; go(160); assertEquals("$o: Der Würfel leuchtet", block, play.scene(0f).lift); act { up(1) }; go(160); val once = play.world; assertEquals("$o", Block.AIR, once[block]); go(500)
        act { down(1, on(block - 256)) }; go(160); act { up(1) }; go(160); val twice = play.world; assertNotEquals("$o: und gleich noch einer", once, twice); go(500); act { up(0) }; go(160); assertEquals("$o: Der Daumen gräbt nicht", twice, play.world); again() } }
    @Test fun aThumbAtTheEdgeIsNoFinger() = tapping()
    @Test @Config(qualifiers = "w851dp-h393dp-land-420dpi") fun aThumbAtTheEdgeOfAPhone() = tapping()

    /** Hebt zuerst der Daumen ab und dann erst der Finger, gilt der Finger trotzdem. */
    @Test fun theThumbMayLeaveFirst() { show(); val o = edges[0]; act { down(0, o) }; go(500); act { down(1, on(block)) }; go(100); act { up(0) }; go(100); assertEquals(world, play.world); act { up(1) }; go(100); assertEquals(Block.AIR, play.world[block]) }
    /** Der Daumen sucht sich zwischendurch einen neuen Halt. */
    @Test fun aThumbMayShift() { show(); val o = edges[0]; act { down(0, o) }; go(500); act { down(1, on(block)) }; go(160); act { up(1) }; go(600); act { moveTo(0, o + Offset(0f, 20 * d)) }; go(100); val once = play.world; act { down(1, on(block - 256)) }; go(160); act { up(1) }; go(160); assertNotEquals(once, play.world); act { up(0) } }
    /** Hier trifft ein Finger Land und keinen Knopf. */
    private fun hits(o: Offset) = play.port.hit(play.world, play.view, o.x, o.y).let { it != MISS && play.world.digs(it.cell) } && play.layout.boxes(play).values.none { o.x / d in it.x - 1..it.right + 1 && o.y / d in it.y - 1..it.bottom + 1 }
    /** Schiebt das Bild, bis an einer dieser Stellen Land liegt. */
    private fun ashore(all: List<Offset>): Offset { var n = 0; while (all.none(::hits) && n++ < 20) { play.pan(-60 * d, 0f); go(100) }; return all.first(::hits) }
    /** Beide Hände halten das Gerät: Hebt ein Daumen ab und dann der andere, ist nichts weg, auch wenn unter ihnen Land liegt. Tippt der zweite nur kurz, gilt es. */
    @Test fun bothHandsHold() { show(); val right = ashore((20..75).map { Offset(w - 4 * d, h * it / 100f) }); val left = Offset(4 * d, h * .45f)
        for (one in 0..1) { act { down(0, left) }; go(500); act { down(1, right) }; go(2500); act { up(one) }; go(100); act { up(1 - one) }; go(200); assertEquals("$one", world, play.world) }
        act { down(0, left) }; go(500); act { down(1, right) }; go(150); act { up(1) }; go(100); act { up(0) }; go(200); assertNotEquals("kurz getippt", world, play.world) }
    /** Ein Wisch vom Rand, mit dem das System zurückgeht, oder ein Anruf nimmt dem Spiel den Finger weg. Das war kein Tipp. */
    @Test fun whatTheSystemTakesAwayDoesNothing() { show(); val o = ashore((20..75).map { Offset(w - 4 * d, h * it / 100f) }); val left = Offset(4 * d, h * .45f)
        for (p in listOf(on(block), o)) { act { down(0, p) }; go(100); act { cancel() }; go(200); assertEquals("$p", world, play.world) }
        act { down(0, left) }; go(500); act { down(1, o) }; go(100); act { cancel() }; go(200); assertEquals(world, play.world)
        act { down(0, o) }; go(100); act { up(0) }; go(200); assertNotEquals("Ein Tipp gilt danach wieder", world, play.world) }
    /** Liegt er lange allein dort und hebt dann ab, geschieht nichts, weder mit der Schaufel noch mit einer Farbe. Ein kurzer Tipp am Rand gilt wie immer. */
    @Test fun aThumbAloneDoesNothing() { show(); val land = (4..90).map { Offset(w - 4 * d, h * it / 100f) }
        val o = ashore(land)
        for (hand in listOf(Btn.SHOVEL, Btn.MAT)) { play.press(Id(hand)); go(600); act { down(0, o) }; go(1700); act { up(0) }; go(200); assertEquals("$hand", world, play.world); act { down(0, o) }; go(120); act { up(0) }; go(200); assertNotEquals("$hand: kurz getippt", world, play.world); again() } }

    /** Zwei Finger, von denen einer am Rand beginnt, schieben und zoomen weiterhin, ob der zweite gleich kommt oder spät. */
    @Test fun aPinchFromTheEdge() { show(); for (late in listOf(60L, 900L)) for (near in listOf(false, true)) { val o = Offset(w - 6 * d, h * .5f); val a = if (near) Offset(w - 90 * d, h * .5f) else Offset(w * .35f, h * .5f); if (play.view.zoom != if (near) Zoom.FAR else Zoom.NEAR) { play.pinch(near.not()); go(300) }
        act { down(0, o) }; go(late); act { down(1, a) }; go(60)
        for (i in 1..12) { act { if (near) moveTo(1, a - Offset(i * 30 * d, 0f)) else { updatePointerTo(0, o - Offset(i * 15 * d, 0f)); updatePointerTo(1, a + Offset(i * 15 * d, 0f)); move() }; if (near) moveTo(0, o - Offset(0f, i * 2 * d)) }; go(16) }
        act { up(1) }; go(30); act { up(0) }; go(300); assertEquals("nach $late ms, näher $near", if (near) Zoom.NEAR else Zoom.FAR, play.view.zoom); assertEquals("$late $near: gegraben wird dabei nichts", world, play.world) } }

    /** Knapp neben die Schaufel getippt, ist sie in der Hand, und dahinter ist nichts gebaut. */
    private fun missing() { show(Block.RED); val r = play.layout.boxes(play)[Id(Btn.SHOVEL)]!!
        for ((x, y) in listOf(r.x + r.w / 2 to r.y - 8, r.right + 2 to r.y + r.h / 2, r.right - 6 to r.y - 5)) { play.press(Id(Btn.MAT)); go(600); act { down(Offset(x * d, y * d)) }; go(100); act { up() }; go(200); assertEquals("$x/$y", world, play.world); assertNull("$x/$y", play.hand); play.press(Id(Btn.MAT)); go(400) }
        // Ein Stück darüber ist wieder Insel.
        act { down(Offset((r.x + r.w / 2) * d, (r.y - 16) * d)) }; go(100); act { up() }; go(200); assertEquals(play.mats[0], play.hand) }
    @Test @Config(qualifiers = "w851dp-h393dp-land-420dpi") fun besideTheShovelOnAPhone() = missing()
    @Test @Config(qualifiers = "w393dp-h851dp-port-420dpi") fun besideTheShovelUpright() = missing()
    @Test @Config(qualifiers = "w969dp-h443dp-land-390dpi") fun besideTheShovelOnAFold() = missing()
}
