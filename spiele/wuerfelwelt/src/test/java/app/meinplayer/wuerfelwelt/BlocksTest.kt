package app.meinplayer.wuerfelwelt

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import app.meinplayer.spiel.Baker
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Echte Finger auf der echten Oberfläche: Was gedrückt wird, geschieht, und zwar einmal. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class BlocksTest {
    @get:Rule val ui = createComposeRule()
    @After fun back() { Baker.direct = false }
    private var play by mutableStateOf<Play?>(null); private val p get() = play!!
    private lateinit var view: android.view.View; private var d = 1f
    private var ears = FakeEars()
    private fun show(tv: Boolean = false, font: Float = 1f) { ui.mainClock.autoAdvance = false; ui.setContent { view = androidx.compose.ui.platform.LocalView.current; d = LocalDensity.current.density; CompositionLocalProvider(LocalDensity provides Density(d, font)) { play?.let { key(it) { Blocks(it, tv) } } } } }
    private fun tick(ms: Long = 64) { ui.mainClock.advanceTimeBy(ms); shadowOf(android.os.Looper.getMainLooper()).idle() }
    /** Ein wirklich gezeichnetes Bild. */
    private fun frame() = ui.runOnUiThread { view.draw(Canvas(Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888))) }
    private fun fresh(state: State? = FULL, tv: Boolean = false, ears: FakeEars = FakeEars()) = Play(FakeShelf(state), ears, false, tv = tv)
    private fun open(state: State? = FULL, tv: Boolean = false) { ears = FakeEars(); ui.runOnUiThread { play = fresh(state, tv, ears) }; tick() }
    private fun go(p: Play, vararg way: Id) { repeat(20) { p.step() }; for (id in way) { p.press(id); repeat(20) { p.step() } } }
    private fun click(id: Id, times: Int = 1, gap: Long = 60) { val r = p.layout.boxes(p)[id] ?: error("$id fehlt auf ${p.page}"); val at = Offset((r.x + r.w / 2) * d, (r.y + r.h / 2) * d); repeat(times) { i -> if (i > 0) ui.mainClock.advanceTimeBy(gap); ui.onNode(isRoot()).performTouchInput { down(at); up() } } }

    private fun id(k: Btn, n: Int = 0) = Id(k, n)
    private val burg = PLANS.indexOfFirst { it.id == "burg" }
    /** Ein Rechenblatt: Eine Treppe, an der zwei Steine schon liegen. */
    private val asking: State get() { val q = plan("treppe")!!; val site = Land.BAY.fresh.site(q, Land.BAY, 0, MID)!!; var w = Land.BAY.fresh; for (e in q.steps[0].take(2)) { val c = site.world(q, e and 4095); w = w.with(Edit(c, w[c], Block.STONE)) }; return FULL.copy(isles = listOf(Isle(1, Land.BAY, w, site)), busy = true, page = Page.WORLD) }
    /** Jede Seite, und wie man dorthin kommt. */
    private val ways: Map<String, Pair<State, List<Id>>> get() { val s = id(Btn.START); val undo = FULL.copy(undo = mapOf(1 to listOf(Edit(at(1, 1, 5), Block.AIR, TOWN[at(1, 1, 5)]))), away = listOf(Isle(9, Land.BAY))); return linkedMapOf("Hallo" to (undo to emptyList()), "Insel" to (undo to listOf(s)), "Ferne" to (undo to listOf(s, id(Btn.ZOOM))), "Pause" to (undo to listOf(s, id(Btn.MOON))), "Werkstatt" to (undo to listOf(s, id(Btn.SHOP))), "mit Tropfen" to (undo to listOf(s, id(Btn.SHOP), id(Btn.DROP))),
        "Pläne" to (undo to listOf(s, id(Btn.PLANS))), "Inseln" to (undo to listOf(s, id(Btn.MOON), id(Btn.ISLES))), "Länder" to (undo to listOf(s, id(Btn.MOON), id(Btn.ISLES), id(Btn.NEW))), "Plan" to (undo.copy(isles = listOf(Isle(1, Land.BAY))) to listOf(s, id(Btn.PLANS), id(Btn.CARD, 1))), "Vorbild" to (undo.copy(isles = listOf(Isle(1, Land.BAY))) to listOf(s, id(Btn.PLANS), id(Btn.CARD, 1), id(Btn.MODEL))), "Blatt" to (asking to listOf(s)), "Nacht" to (undo to listOf(s, id(Btn.MOON), id(Btn.FINISH)))) }
    private fun Play.all(e: FakeEars) = listOf(s, page, menu, view.rot, view.zoom, sheet, large, picked, work?.to, leaf, lands, focus, drawer, sound, closed, world, hand, e.said.toList(), e.tones.toList())
    /** Jeder Knopf jeder Seite, mit dem Finger auf dem Bildschirm: Danach steht das Spiel genau dort, wo es nach einem einzigen Drücken stehen muss. */
    private fun everyButton(tv: Boolean) { show(tv); var n = 0
        for ((name, way) in ways) { open(way.first, tv); val pause = if (name == "Nacht") 100 else 40; go(p, *way.second.toTypedArray()); repeat(pause) { p.step() }; tick(); val ids = p.layout.boxes(p).keys.toList(); assertTrue(name, ids.isNotEmpty()); val screen = p.layout
            for (id in ids) { open(way.first, tv); val e = FakeEars(); val twin = fresh(way.first, tv, e); twin.screen(screen, d); go(p, *way.second.toTypedArray()); repeat(pause) { p.step() }; tick(); go(twin, *way.second.toTypedArray()); while (twin.tick < p.tick) twin.step(); assertEquals("$name vor $id", twin.all(e), p.all(ears))
                val before = twin.all(e); val t = p.tick; click(id); twin.tap(id); repeat(p.tick - t) { twin.step() }; assertEquals("$name $id", twin.all(e), p.all(ears)); assertNotEquals("$name $id bewirkt etwas", before, p.all(ears)); n++ } }
        println("Knöpfe gedrückt: $n"); assertTrue("$n", n > 90) }
    @Test @Config(sdk = [34], qualifiers = "w960dp-h600dp-land-213dpi") fun everyButtonOnTheTablet() = everyButton(false)
    @Test @Config(sdk = [34], qualifiers = "w800dp-h360dp-land-xhdpi") fun everyButtonOnThePhone() = everyButton(false)
    @Test @Config(sdk = [34], qualifiers = "w960dp-h540dp-land-television-xhdpi") fun everyButtonOnTheTelevision() = everyButton(true)
    @Test @Config(sdk = [34], qualifiers = "w960dp-h600dp-land-213dpi") fun thePaleArrowDoesNothing() { show(); open(State(lead = Lead.DONE)); go(p, id(Btn.START)); tick(); assertFalse(p.undoable); val e = ears.tones.size + ears.said.size; val s = p.s; click(id(Btn.UNDO)); tick(); assertEquals(s, p.s); assertEquals(e, ears.tones.size + ears.said.size) }

    @Test @Config(sdk = [34], qualifiers = "w960dp-h600dp-land-213dpi") fun aDoubleTapKeepsTheModelOpen() { show(); open(FULL.copy(isles = listOf(Isle(1, Land.BAY)))); go(p, id(Btn.START), id(Btn.PLANS), id(Btn.CARD, burg)); tick(); val r = p.layout.boxes(p)[id(Btn.MODEL)]!!; val at = Offset((r.x + r.w - 12) * d, (r.y + r.h / 2) * d); val tap = { ui.onNode(isRoot()).performTouchInput { down(at); up() } }
        tap(); ui.mainClock.advanceTimeBy(60); assertTrue(p.large); assertTrue("Der zweite Tipp trifft daneben", p.layout.boxes(p)[id(Btn.MODEL)]!!.right * d < at.x); tap(); tick(); assertTrue("Es bleibt offen", p.large); tick(500); tap(); tick(); assertFalse("Später schliesst ein Tipp daneben", p.large) }

    private fun isle() { show(); open(State(lead = Lead.DONE, view = View(0, Zoom.NEAR, 8f, 8f))); go(p, id(Btn.START)); tick(); frame(); tick(500); frame() }
    private fun fingers(what: androidx.compose.ui.test.TouchInjectionScope.() -> Unit) { ui.onNode(isRoot()).performTouchInput(what); tick(32) }
    /** Zu zwei Fingern kommt ein dritter, ohne dass sich einer bewegt: Das Bild bleibt, wo es ist. */
    @Test @Config(sdk = [34], qualifiers = "w960dp-h600dp-land-213dpi") fun aThirdFingerMovesNothing() { Baker.direct = true; isle(); val w = p.world; fingers { down(0, Offset(500f, 300f)) }; fingers { down(1, Offset(700f, 300f)) }; val v = p.view; fingers { down(2, Offset(600f, 560f)) }; assertEquals(v, p.view); fingers { up(2) }; assertEquals(v, p.view)
        fingers { moveBy(0, Offset(60f, 0f)); moveBy(1, Offset(60f, 0f)) }; assertNotEquals("Danach schieben die beiden weiter", v, p.view); fingers { up(1); up(0) }; assertEquals(w, p.world) }
    @Test @Config(sdk = [34], qualifiers = "w960dp-h600dp-land-213dpi") fun aFingerPutDownAgainMovesNothing() { Baker.direct = true; isle(); val w = p.world; fingers { down(0, Offset(500f, 300f)) }; fingers { down(1, Offset(560f, 300f)) }; val v = p.view; fingers { up(1) }; fingers { down(1, Offset(780f, 520f)) }; fingers { moveBy(1, Offset(1f, 0f)) }; assertEquals(v.zoom, p.view.zoom); assertTrue("$v ${p.view}", kotlin.math.abs(v.x - p.view.x) < .05f && kotlin.math.abs(v.y - p.view.y) < .05f); fingers { up(1); up(0) }; assertEquals(w, p.world)
        p.pinch(false); tick(); frame(); tick(); fingers { down(0, Offset(500f, 300f)) }; fingers { down(1, Offset(560f, 300f)) }; fingers { up(1) }; fingers { down(1, Offset(780f, 520f)) }; fingers { moveBy(1, Offset(1f, 0f)) }; assertEquals("Aus der Ferne springt es nicht heran", Zoom.FAR, p.view.zoom); fingers { up(1); up(0) } }
    /** Solange nach dem Drehen noch das alte Bild dasteht, baut ein Tipp nichts; mit dem neuen Bild schon. */
    @Test @Config(sdk = [34], qualifiers = "w960dp-h600dp-land-213dpi") fun thePageWaitsForThePicture() { Baker.direct = true; isle(); val w = p.world; p.tap(id(Btn.TURN)); fun touch() { val c = (0 until CELLS).first { w[it] == Block.EARTH && w.top(it.cx, it.cy) == 3 && !w.hidden(p.port.sight(p.view), it) && p.port.screenX(p.view, it) in 400f..800f && p.port.screenY(p.view, it) in 250f..450f }; val at = Offset(p.port.screenX(p.view, c), p.port.screenY(p.view, c) - p.port.cube(p.view) * .4f); ui.onNode(isRoot()).performTouchInput { down(at) }; ui.mainClock.advanceTimeBy(100); ui.onNode(isRoot()).performTouchInput { up() } }
        touch(); assertEquals(w, p.world); frame(); tick(); touch(); assertNotEquals(w, p.world) }

    /** Ein schwebendes Fenster, fast quadratisch. Was im Hintergrund beim Malen schiefgeht, fängt sonst niemand. */
    @Test @Config(sdk = [34], qualifiers = "w300dp-h290dp-land-xhdpi") fun theWorkshopInATinyWindow() { val errors = java.util.Collections.synchronizedList(ArrayList<Throwable>()); val old = Thread.getDefaultUncaughtExceptionHandler(); Thread.setDefaultUncaughtExceptionHandler { _, e -> errors += e }
        try { Baker.direct = false; show(); for ((name, way) in ways) { open(way.first); go(p, *way.second.toTypedArray()); repeat(20) { tick(); frame(); Thread.sleep(20) }; if (name == "mit Tropfen") { click(id(Btn.STUFF, 1)); tick(400); click(id(Btn.OVEN)); repeat(20) { tick(); frame(); Thread.sleep(10) }; assertEquals(Block.GLASS, p.work?.to) } }; assertEquals(emptyList<Throwable>(), errors.toList()) } finally { Thread.setDefaultUncaughtExceptionHandler(old) } }
    /** Auf dem Handy mit grosser Schrift: Kein Wort auf einem Knopf ist abgeschnitten. */
    private fun words(font: Float) { Baker.direct = true; show(font = font); var n = 0; for (name in listOf("Pause", "Nacht", "Blatt")) { val way = ways[name]!!; open(way.first); go(p, *way.second.toTypedArray()); tick(); fun look(node: androidx.compose.ui.semantics.SemanticsNode) { if (SemanticsProperties.Text in node.config) { val l = ArrayList<TextLayoutResult>(); node.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(l); for (t in l) { n++; assertFalse("$name „${t.layoutInput.text}“ bei $font", t.multiParagraph.didExceedMaxLines || (0 until t.lineCount).any { t.isLineEllipsized(it) || t.getLineRight(it) > t.size.width + 1 || t.getLineBottom(it) > t.size.height + 1 }) } }; node.children.forEach(::look) }
            look(ui.onNode(isRoot(), useUnmergedTree = true).fetchSemanticsNode()); frame(); tick(); ui.onNode(isRoot()).captureRoboImage("${System.getProperty("bilder")}/schrift-$font-${name.lowercase()}.png") }; assertTrue("$n", n >= 9) }
    @Test @Config(sdk = [34], qualifiers = "w800dp-h360dp-land-xhdpi") fun largeLettersFitOnTheButtons() = words(1.3f)
    @Test @Config(sdk = [34], qualifiers = "w800dp-h360dp-land-xhdpi") fun hugeLettersFitOnTheButtons() = words(2f)

    /** Bilder der kleinen Fenster zum Anschauen. */
    private fun small(name: String) { Baker.direct = true; show(); for ((page, way) in ways) { open(way.first); go(p, *way.second.toTypedArray()); repeat(160) { p.step() }; tick(); frame(); tick(400); ui.onNode(isRoot()).captureRoboImage("${System.getProperty("bilder")}/klein-$name-${page.lowercase().replace(' ', '-')}.png"); assertNull(p.words) } }
    @Test @Config(sdk = [34], qualifiers = "w395dp-h360dp-land-xhdpi") fun halbesHandy() = small("395x360")
    @Test @Config(sdk = [34], qualifiers = "w266dp-h360dp-port-xhdpi") fun schmalesFenster() = small("266x360")
    @Test @Config(sdk = [34], qualifiers = "w300dp-h290dp-land-xhdpi") fun schwebendesFenster() = small("300x290")
    @Test @Config(sdk = [34], qualifiers = "w640dp-h300dp-land-xhdpi") fun flachesFenster() = small("640x300")
}
