package app.meinplayer.heldenkino

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import app.meinplayer.spiel.Baker
import app.meinplayer.spiel.Time
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Die echte Oberfläche in kleinen Fenstern, mit grosser Schrift, beim Aufklappen und am Feierabend. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w960dp-h600dp-land-213dpi")
class SmallWindowTest {
    @get:Rule val ui = createComposeRule()
    private var play by mutableStateOf<Play?>(null); private val p get() = play!!
    private var font by mutableStateOf(1f); private var size by mutableStateOf<Pair<Int, Int>?>(null)
    private lateinit var view: android.view.View; private var d = 1f
    private val shelf = FakeShelf(); private val ears = FakeEars(); private var time = Time.ENOUGH
    @Before fun sync() { Baker.direct = true }
    @After fun back() { Baker.direct = false }

    private fun show() { ui.mainClock.autoAdvance = false; ui.setContent { view = LocalView.current; d = LocalDensity.current.density; CompositionLocalProvider(LocalDensity provides Density(d, font)) { Box(size?.let { Modifier.size(it.first.dp, it.second.dp) } ?: Modifier.fillMaxSize()) { play?.let { key(it) { Cinema(it, false) } } } } } }
    private fun tick(ms: Long = 300) { ui.mainClock.advanceTimeBy(ms); shadowOf(android.os.Looper.getMainLooper()).idle(); ui.waitForIdle() }
    /** Ein wirklich gezeichnetes Bild. */
    private fun frame(): Bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888).also { b -> ui.runOnUiThread { view.draw(Canvas(b)) } }
    private fun open(page: Page, desk: Desk = Desk(page, 1, 1), world: World = World(HEROES, FILMS)) { shelf.state = State(world, desk); ears.said.clear(); ui.runOnUiThread { play = Play(shelf, ears, false, page.name, allowance = { time }) }; tick(32); frame(); tick() }
    private fun shot(name: String) { frame(); tick(48); ui.onNode(isRoot()).captureRoboImage("${System.getProperty("bilder")}/$name.png") }
    private fun tap(name: String) { ui.onNodeWithContentDescription(name).performClick(); tick() }

    /** Alle Seiten, und auf jeder alles, was sich dort aufschlagen lässt. */
    private fun everyPage(look: (String) -> Unit) {
        for (page in Page.entries - Page.SHOW) for (n in when (page) { Page.WORKSHOP -> Area.entries.indices; Page.COMIC -> Tab.entries.indices; else -> 0..0 }) { open(page, Desk(page, 4, 2, 1, Area.entries[n.coerceAtMost(Area.entries.lastIndex)], Tab.entries[n.coerceAtMost(Tab.entries.lastIndex)])); look("${page.name.lowercase()}-$n") }
        open(Page.FOYER); p.press(Id(Btn.MOON)); tick(); look("frage"); open(Page.POSTER); p.press(Id(Btn.WATCH)); tick(3000); look("film"); p.pause(); tick(); look("filmpause")
    }
    private fun SemanticsNode.words(what: String): Int {
        var n = 0
        if (SemanticsProperties.Text in config) { val l = ArrayList<TextLayoutResult>(); config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(l); for (t in l) { n++; assertFalse("$what: „${t.layoutInput.text}“ ist abgeschnitten, ${t.size}, ${t.lineCount} Zeilen, bis ${t.getLineRight(0)}, ${t.getLineBottom(0)}", t.multiParagraph.didExceedMaxLines || (0 until t.lineCount).any { t.isLineEllipsized(it) || t.getLineRight(it) > t.size.width + 1 || t.getLineBottom(it) > t.size.height + 1 }) }
            // Der Knopf darum herum schneidet ab, was übersteht.
            var q = parent; while (q != null) { if (SemanticsProperties.ContentDescription in q.config) { val a = positionInRoot; val b = q.positionInRoot; assertTrue("$what: „${config[SemanticsProperties.Text]}“ steht über den Knopf hinaus", a.x >= b.x - 1 && a.y >= b.y - 1 && a.x + this.size.width <= b.x + q.size.width + 1 && a.y + this.size.height <= b.y + q.size.height + 1); break }; q = q.parent } }
        return n + children.sumOf { it.words(what) }
    }
    /** So wie auf dem Gerät: Gemalt wird im Hintergrund, und was dort schiefgeht, fängt sonst niemand. */
    private fun window(name: String) {
        val errors = java.util.Collections.synchronizedList(ArrayList<Throwable>()); val old = Thread.getDefaultUncaughtExceptionHandler(); Thread.setDefaultUncaughtExceptionHandler { _, e -> errors += e }
        show(); var previews = 0
        try { Baker.direct = false
            everyPage { what -> repeat(6) { frame(); Thread.sleep(15); tick(48) }; assertEquals("$name $what", emptyList<Throwable>(), errors.toList())
                if (p.page == Page.COMIC) { val r = ui.onNodeWithContentDescription("Bild abspielen").fetchSemanticsNode().boundsInRoot; assertTrue("$name $what: Vorschau $r", r.width >= 100 * d && r.height >= 48 * d)
                    var colors = 0; var n = 0; while (colors < 12 && n++ < 100) { Thread.sleep(20); tick(48); val b = frame(); colors = (0 until 400).map { b.getPixel((r.left + r.width * (it % 20 + .5f) / 20).toInt(), (r.top + r.height * (it / 20 + .5f) / 20).toInt()) }.toSet().size }; assertTrue("$name $what: Die Vorschau bleibt leer", colors >= 12); previews++ } }
        } finally { Baker.direct = true; Thread.setDefaultUncaughtExceptionHandler(old) }
        assertEquals(Tab.entries.size, previews); everyPage { shot("klein-$name-$it") }
        // Mit der grössten Schrift bleibt jedes Wort auf seinem Knopf.
        font = 2f; var n = 0; everyPage { what -> n += ui.onNode(isRoot(), useUnmergedTree = true).fetchSemanticsNode().words("$name $what"); if (what.endsWith("-0") || "frage" == what || "pause" in what) shot("klein-$name-schrift-$what") }; assertTrue("$n Wörter", n >= 8)
    }
    @Test @Config(qualifiers = "w480dp-h600dp-port-hdpi") fun theComicInASmallWindow() = window("480x600")
    @Test @Config(qualifiers = "w600dp-h640dp-port-hdpi") fun theComicInAWiderWindow() = window("600x640")
    @Test @Config(qualifiers = "w480dp-h360dp-land-hdpi") fun theComicInALowWindow() = window("480x360")
    @Test @Config(qualifiers = "w360dp-h700dp-port-hdpi") fun theComicOnANarrowPhone() = window("360x700")
    @Test @Config(qualifiers = "w360dp-h500dp-port-hdpi") fun theComicOnHalfAPhone() = window("360x500")

    /** Noch kleiner ist es nicht mehr bequem, aber abstürzen darf nichts. */
    @Test @Config(qualifiers = "w480dp-h480dp-hdpi") fun nothingBreaksInATinyWindow() {
        val errors = java.util.Collections.synchronizedList(ArrayList<Throwable>()); val old = Thread.getDefaultUncaughtExceptionHandler(); Thread.setDefaultUncaughtExceptionHandler { _, e -> errors += e }
        show(); var n = 0
        try { Baker.direct = false; for (s in listOf(411 to 400, 360 to 360, 300 to 420, 220 to 220, 150 to 150)) { size = s; everyPage { what -> repeat(3) { frame(); Thread.sleep(8); tick(48) }; assertEquals("$s $what", emptyList<Throwable>(), errors.toList()); n++; if (s.first > 350 && (what.endsWith("-0") || what == "film")) shot("winzig-${s.first}-$what") } } } finally { Baker.direct = true; Thread.setDefaultUncaughtExceptionHandler(old) }
        assertTrue("$n Seiten", n > 100)
    }

    // --- Aufklappen ---

    /** Zu, auf, hochkant und wieder zurück: Überall liegt danach dasselbe auf dem Tisch. */
    @Test @Config(qualifiers = "w960dp-h960dp-hdpi") fun unfoldingKeepsThePage() {
        show(); val sizes = listOf(841 to 701, 480 to 600, 701 to 841, 800 to 360, 960 to 600)
        fun all() = listOf(p.page, p.hero, p.film, p.panel, p.tab, p.area, p.sheet, p.world, p.undoable, p.menu)
        for ((page, way) in listOf(Page.WORKSHOP to listOf(Id(Btn.AREA, Area.HAIR.ordinal), Id(Btn.OPTION, 1), Id(Btn.MORE)), Page.COMIC to listOf(Id(Btn.TAB, Tab.GUEST.ordinal), Id(Btn.OPTION, 4), Id(Btn.PANEL, 2), Id(Btn.MORE)), Page.PAINT to emptyList())) {
            size = 960 to 600; open(page, Desk(page, 4, 2)); for (id in way) { p.tap(id); tick() }; if (page == Page.PAINT) { p.stroke(0, 0, true); p.lift() }; val before = all()
            for (s in sizes) { size = s; tick(); frame(); assertEquals("$page in $s", before, all()); val boxes = Plan(s.first.toFloat(), s.second.toFloat(), false).boxes(p); val (id, r) = boxes.entries.first { it.key.key == Btn.DONE || it.key.key == Btn.PANEL && it.key.n == p.panel }; val node = ui.onNodeWithContentDescription(if (id.key == Btn.DONE) "Fertig" else "Bild ${id.n + 1}").fetchSemanticsNode().boundsInRoot; assertEquals("Die Seite ist neu geordnet", r.x * d, node.left, 1.5f) }
            tap("Rückgängig"); assertTrue("Danach geht es weiter wie immer", before != all())
        }
    }
    @Test @Config(qualifiers = "w960dp-h960dp-hdpi") fun unfoldingGoesOnWithTheFilm() {
        show(); size = 960 to 600; open(Page.POSTER, Desk(Page.POSTER, 1, 2)); tap("Film anschauen"); assertEquals(Page.SHOW, p.page); val s = p.show!!; val sizes = listOf(701 to 841, 841 to 701, 480 to 600, 960 to 600); var turns = 0
        val done = HashSet<Pair<Act, Int>>(); var n = 0
        while (p.page == Page.SHOW && n++ < 4000) { tick(160); if (n % 3 == 0) frame(); if (s.act != Act.DONE && s.tick > 15 && done.add(s.act to s.at)) { val at = s.at; size = sizes[turns++ % sizes.size]; tick(32); frame(); assertEquals(Page.SHOW, p.page); assertTrue("Es ist derselbe Film, dieselbe Stelle", p.show === s && s.at == at) } }
        assertEquals("Der Film geht zu Ende", Page.POSTER, p.page); assertEquals(4 * 3 + 3, turns)
    }

    // --- Feierabend ---

    private fun note() = ui.onAllNodesWithText(SOON_WORDS).fetchSemanticsNodes().size
    private fun soon() { show(); time = Time.ENOUGH; open(Page.COMIC); time = Time.SOON; tick(1500); time = Time.ENOUGH; assertEquals(SOON_WORDS, p.words); assertEquals(1, note()) }
    @Test fun theEveningNoteIsNotOverTheFilm() {
        soon(); p.tap(Id(Btn.ACTION)); tick(); assertEquals(Page.SHOW, p.page); assertEquals("Vor der Leinwand steht nichts", 0, note()); shot("feierabend-film"); p.pause(); tick(); assertEquals(0, note()); p.tap(Id(Btn.GO_ON)); tick(4000); assertEquals(0, note())
        ui.runOnUiThread { var n = 0; while (p.page == Page.SHOW && n++ < 20_000) { p.show!!.hold = false; p.step() } }; tick(); assertEquals(Page.POSTER, p.page); assertEquals("Beim Plakat ist er wieder zu lesen", 1, note()); shot("feierabend-plakat"); ui.runOnUiThread { repeat(60 * 17) { p.step() } }; tick(); assertEquals(0, note())
    }
    @Test fun understoodMakesRoom() {
        soon(); val r = Plan(960f, 600f, false).boxes(p)[Id(Btn.ACTION)]!!; val at = Offset((r.x + 60) * d, (r.y + r.h / 2) * d); val touch = { ui.onNode(isRoot()).performTouchInput { down(at); up() }; tick() }; assertTrue("Der Satz liegt über „Film ab“", ui.onNodeWithContentDescription("Verstanden").fetchSemanticsNode().boundsInRoot.contains(at))
        touch(); assertEquals("Einen Augenblick sieht man ihn immer", 1, note()); tick(2500); touch(); assertEquals(0, note()); assertEquals(Page.COMIC, p.page); touch(); assertEquals("Darunter reagiert der Knopf wieder", Page.SHOW, p.page)
    }

    // --- Jede Kachel ---

    /** Jeder Reiter und jede Kachel, gefunden über ihren Namen: Es ändert sich genau das eine am offenen Bild. */
    @Test fun everyTileByItsName() {
        show(); open(Page.COMIC, Desk(Page.COMIC, 1, 2, 1)); p.tap(Id(Btn.PANEL, 1)); tick(); var n = 0
        for (t in Tab.entries) { tap(t.spoken); assertEquals(t, p.tab); assertEquals(t.spoken, ears.said.last()); ui.onNodeWithContentDescription(t.spoken).assertIsSelected(); if (t == Tab.CAST) continue
            for (i in 0 until t.size) { val name = t.spoken(i).removeSuffix("."); var m = 0; while (Id(Btn.OPTION, i) !in p.spots().map { it.id }) { tap("Mehr zeigen"); assertTrue(m++ < 3) }; val before = p.film!!; tap(name)
                assertEquals("$t $name", before.copy(panels = before.panels.mapIndexed { k, q -> if (k == 1) t.put(q, i) else q }), p.film); assertEquals(t.spoken(i), ears.said.last()); assertEquals(1, p.panel); ui.onNodeWithContentDescription(name).assertIsSelected(); n++ } }
        assertEquals(Tab.entries.sumOf { it.size }, n); tap(Tab.CAST.spoken)
        val f = p.film!!; assertEquals(listOf(3, 2), f.cast.map { it.id }); tap(HEROES[3].called); assertEquals(listOf(3, 4), p.film!!.cast.map { it.id }); assertEquals("Auch ${HEROES[3].called} ist dabei.", ears.said.last()); tick(1000); tap(HEROES[3].called); assertEquals("${HEROES[3].called} macht Pause.", ears.said.last()); assertEquals(listOf(3), p.film!!.cast.map { it.id }); assertEquals(f.panels, p.film!!.panels)
    }
}
