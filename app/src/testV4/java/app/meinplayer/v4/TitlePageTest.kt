package app.meinplayer.v4

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModelProvider
import androidx.window.layout.FoldingFeature
import androidx.window.layout.WindowLayoutInfo
import androidx.window.testing.layout.FoldingFeature
import androidx.window.testing.layout.WindowLayoutInfoPublisherRule
import app.meinplayer.AppRobot
import app.meinplayer.core.KidsPolicy
import app.meinplayer.data.Keys
import app.meinplayer.data.Progress
import app.meinplayer.playback.Playable
import app.meinplayer.showCovers
import app.meinplayer.ui.NavViewModel
import app.meinplayer.ui.Screen
import app.meinplayer.ui.Tab
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.util.concurrent.CountDownLatch


/** Die Seite eines Films oder einer Serie: ein Bild, ein Titel, ein grosser Knopf, und darunter Ähnliches aus der eigenen Bibliothek. */
@Config(sdk = [35], qualifiers = INSIDE)
class TitlePageTest : AppRobot() {
    @get:Rule(order = -1) val hinge = WindowLayoutInfoPublisherRule()
    private val nav get() = ViewModelProvider(ui.activity)[NavViewModel::class.java]
    private val library get() = graph.repository.library.value!!
    private fun bend(state: FoldingFeature.State, way: FoldingFeature.Orientation) {
        hinge.overrideWindowLayoutInfo(WindowLayoutInfo(listOf(FoldingFeature(ui.activity, state = state, orientation = way)))); ui.waitForIdle()
    }
    private fun flat() = bend(FoldingFeature.State.FLAT, FoldingFeature.Orientation.VERTICAL)
    private fun table() { needsHinge(); bend(FoldingFeature.State.HALF_OPENED, FoldingFeature.Orientation.HORIZONTAL) }
    private fun switchTo(screen: String) {
        if (screen == OUTSIDE) hinge.overrideWindowLayoutInfo(WindowLayoutInfo(emptyList()))
        ui.runOnUiThread {
            RuntimeEnvironment.setQualifiers(screen)
            val now = android.content.res.Configuration(RuntimeEnvironment.getApplication().resources.configuration)
            @Suppress("DEPRECATION") ui.activity.resources.updateConfiguration(now, RuntimeEnvironment.getApplication().resources.displayMetrics)
            ui.activity.onConfigurationChanged(now); ui.activity.window.decorView.dispatchConfigurationChanged(now)
        }
        ui.waitForIdle()
    }
    private fun settle(ms: Long = 1_200) { val end = System.nanoTime() + ms * 1_000_000; until { System.nanoTime() > end } }
    private fun film(name: String) = library.movies.first { it.name == name }.id
    private fun open(screen: Screen) { ui.runOnUiThread { nav.open(screen) }; ui.waitForIdle() }
    private fun bounds(text: String) = ui.onNodeWithText(text).getBoundsInRoot()
    /** Die Überschrift der Titelseite; derselbe Name steht oft auch in der Liste daneben. */
    private fun title(name: String) = ui.onAllNodes(hasText(name) and isHeading()).onLast()
    private fun page() = ui.onAllNodes(hasScrollToNodeAction() and SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange)).onLast()
    /** „Mehr wie dieser“ wird im Hintergrund gesucht und kommt einen Augenblick nach der Beschreibung. */
    private fun down(text: String) { until { runCatching { page().performScrollToNode(hasText(text)) }.isSuccess }; ui.waitForIdle() }
    private fun count(text: String) = ui.onAllNodesWithText(text).fetchSemanticsNodes().size
    private fun back() { ui.runOnUiThread { ui.activity.onBackPressedDispatcher.onBackPressed() }; ui.waitForIdle() }

    /** Bild, Titel und Knöpfe stehen fest, bevor der Anbieter antwortet. */
    private fun staysPut(screen: Screen, name: String, before: String, after: String, picture: String) {
        val gate = CountDownLatch(1); server.details = gate
        open(screen); ui.onNodeWithText("Merken").assertIsDisplayed(); settle(400); shot("$picture-laedt")
        fun places() = listOf(title(name).getBoundsInRoot(), bounds("Merken")).map { listOf(it.left, it.top, it.bottom) }
        val first = places()
        gate.countDown(); server.details = null
        waitFor(before); waitFor(after); settle(); shot(picture)
        assertEquals("Nichts springt", first, places())
    }

    @Test fun filmBesideTheList() {
        server.showCovers(ui.activity); server.scenes = true
        login(); flat(); tap("Filme"); waitFor("Lola rennt")
        staysPut(Screen.MovieDetail(film("Lola rennt")), "Lola rennt", "Blutsbrüder", "1 Std. 27 Min.", "120-film")
        for (text in listOf("Abspielen", "Merken", "Mit", "Regie")) ui.onNodeWithText(text).assertIsDisplayed()
        ui.onNode(hasText("1998  ·  1 Std. 27 Min.  ·  Komödie, Western")).assertIsDisplayed()
        ui.onNodeWithText("Abspielen").getBoundsInRoot().let { assertTrue("$it", it.left >= SEAM.dp && it.bottom - it.top >= 48.dp) }
        ui.onAllNodesWithText("Von vorn").assertCountEquals(0)
    }

    @Test @Config(qualifiers = OUTSIDE) fun filmOutside() {
        server.showCovers(ui.activity); login()
        ui.runOnUiThread { graph.user.saveProgress(Keys.movie(2), Progress(3_000_000, 5_040_000, System.currentTimeMillis())) }
        staysPut(Screen.MovieDetail(2), "Das Boot", "Blutsbrüder", "1 Std. 27 Min.", "121-film-aussen")
        ui.onNodeWithText("Weiterschauen, noch 34 Min.").assertIsDisplayed()
        val a = bounds("Von vorn"); val b = bounds("Merken")
        assertTrue("Beide nebeneinander unter dem grossen Knopf", a.top == b.top && a.right <= b.left && a.top > bounds("Weiterschauen, noch 34 Min.").bottom)
        down("Mehr wie dieser"); settle(400); shot("121-film-aussen-unten")
        ui.runOnUiThread { graph.user.saveProgress(Keys.movie(2), Progress(5_000_000, 5_040_000, System.currentTimeMillis())) }
        page().performScrollToNode(hasText("Nochmal ansehen")); ui.onNodeWithText("Nochmal ansehen").assertIsDisplayed()
    }

    @Test fun seriesBesideTheList() {
        server.showCovers(ui.activity); server.scenes = true
        login(); flat(); tap("Serien"); waitFor("Dark")
        ui.runOnUiThread { graph.user.saveProgress(Keys.episode(102), Progress(3_000_000, 3_060_000, 5, 1, 1, 2, "Lügen", "mkv")) }
        staysPut(Screen.SeriesDetail(1), "Dark", "Staffel 1, Folge 3", "2 Staffeln", "122-serie")
        ui.onNodeWithText("Folge 3 ansehen").assertIsDisplayed()
        // Die nächste Folge ist hervorgehoben und ohne Blättern zu sehen, obwohl sie die dritte ist.
        val next = ui.onAllNodes(hasText("3. Gestern und heute")).onLast()
        next.assertIsDisplayed(); assertTrue(next.getBoundsInRoot().left < 480.dp)
        ui.onNodeWithText("Als Nächstes", useUnmergedTree = true).assertIsDisplayed()
        // Der Finger auf einer anderen Staffel
        tap("Staffel 2"); settle(400); ui.onNodeWithText("Staffel 2").assertIsSelected(); assertEquals(0, count("Als Nächstes")); shot("122b-serie-staffel")
        tap("Staffel 1"); settle(400)
        ui.onNode(hasScrollToNodeAction() and SemanticsMatcher.keyIsDefined(SemanticsProperties.HorizontalScrollAxisRange) and androidx.compose.ui.test.hasAnyDescendant(hasText("3. Gestern und heute"))).performScrollToNode(hasText("2. Lügen"))
        ui.onNodeWithText("Gesehen", useUnmergedTree = true).assertIsDisplayed()
        ui.onNodeWithText("Folge 3 ansehen").performClick()
        assertEquals(103, (graph.player.state.value.item as Playable.Show).episode.id)
    }

    /** Mitten in Staffel 9 von 14. */
    @Test @Config(qualifiers = OUTSIDE) fun longSeriesStartsWhereYouAre() {
        login()
        ui.runOnUiThread { graph.user.saveProgress(Keys.episode(904), Progress(1_020_000, 3_060_000, 5, 6, 9, 4, "Doppelleben", "mkv")) }
        staysPut(Screen.SeriesDetail(6), "4 Blocks", "Staffel 9, Folge 4", "14 Staffeln", "123-serie-lang")
        ui.onNodeWithText("Weiterschauen, noch 34 Min.").assertIsDisplayed(); ui.onNodeWithText("Von vorn").assertIsDisplayed()
        down("Staffel 9"); ui.onNodeWithText("Staffel 9").assertIsSelected()
        ui.onNodeWithText("4. Doppelleben").assertIsDisplayed(); settle(400); shot("123b-serie-lang-folgen")
        // Zu Ende geschaut geht es in der nächsten Staffel weiter, ohne dass jemand sucht.
        ui.runOnUiThread { graph.user.saveProgress(Keys.episode(904), Progress(3_050_000, 3_060_000, 6, 6, 9, 4, "Doppelleben", "mkv")) }
        ui.waitForIdle(); ui.onNodeWithText("Staffel 10").assertIsSelected()
        page().performScrollToNode(hasText("Folge 1 ansehen")); ui.onNodeWithText("Staffel 10, Folge 1", substring = true).assertIsDisplayed()
    }

    @Test fun moreLikeThisHasAWayBack() {
        login(); flat(); tap("Filme"); waitFor("Lola rennt")
        val start = film("Lola rennt")
        ui.onAllNodesWithText("Lola rennt").onFirst().performClick(); waitFor("Blutsbrüder")
        down("Mehr wie dieser"); settle(400); shot("124-aehnliche")
        val row = nav.alike(library, Keys.movie(start))!!
        assertTrue("${row.size}", row.size in 5..12 && row.none { it.key == Keys.movie(start) })
        val second = row.first().movie!!
        ui.onAllNodes(hasText(second.name) and hasClickAction()).onLast().performClick(); ui.waitForIdle()
        assertEquals(listOf(Screen.MovieDetail(start), Screen.MovieDetail(second.id)), nav.stack.toList())
        // Er steht im selben Blatt, und die Liste links bleibt.
        assertTrue(title(second.name).getBoundsInRoot().left >= SEAM.dp); ui.onNodeWithText("Alle").assertIsDisplayed()
        // Im Kreis entsteht kein Turm.
        ui.runOnUiThread { nav.follow(Screen.MovieDetail(start)) }; assertEquals(1, nav.stack.size)
        ui.runOnUiThread { nav.follow(Screen.MovieDetail(second.id)) }; ui.waitForIdle()
        back(); settle(400)
        assertEquals(listOf<Screen>(Screen.MovieDetail(start)), nav.stack.toList())
        ui.onAllNodes(hasText("Mehr wie dieser") and isHeading()).onLast().assertIsDisplayed()
        ui.onNodeWithContentDescription("Zurück").performClick(); ui.waitForIdle()
        assertTrue(nav.stack.isEmpty()); assertEquals(Tab.MOVIES, nav.tab)
        // Aus der Liste ersetzt der nächste den ganzen Weg.
        open(Screen.MovieDetail(start)); ui.runOnUiThread { nav.follow(Screen.MovieDetail(second.id)) }; ui.waitForIdle()
        open(Screen.MovieDetail(3)); assertEquals(listOf<Screen>(Screen.MovieDetail(3)), nav.stack.toList())
        ui.runOnUiThread { (4..12).forEach { nav.follow(Screen.MovieDetail(it)) } }
        assertEquals("Der Weg bleibt kurz", 6, nav.stack.size)
    }

    @Test fun foldingKeepsThePlaceAndTheWay() {
        login(); flat(); open(Screen.MovieDetail(1)); waitFor("Blutsbrüder")
        ui.runOnUiThread { nav.follow(Screen.MovieDetail(3)) }; ui.waitForIdle(); waitFor("Good Bye, Lenin!"); waitFor("Blutsbrüder")
        down("Mehr wie dieser")
        switchTo(OUTSIDE); settle(400); shot("125-zugeklappt")
        assertEquals(2, nav.stack.size)
        // Mit der neuen Suche sind die Namen Knöpfe und etwas höher: Aussen steht die Reihe dann knapp unter dem Rand.
        if (app.meinplayer.BuildConfig.SEARCH) down("Mehr wie dieser")
        ui.onNodeWithText("Mehr wie dieser").assertIsDisplayed()
        back(); title("Der Schuh des Manitu").assertIsDisplayed()
        ui.runOnUiThread { nav.follow(Screen.MovieDetail(3)) }
        switchTo(INSIDE); flat()
        assertTrue(title("Good Bye, Lenin!").getBoundsInRoot().left >= SEAM.dp)
        back(); assertTrue(title("Der Schuh des Manitu").getBoundsInRoot().left >= SEAM.dp)
    }

    @Test fun kidsSeeOnlyWhatIsAllowed() {
        login()
        ui.runOnUiThread {
            val mia = graph.user.addProfile("Mia", 1, child = true)
            graph.user.editProfile(mia) { it.copy(access = KidsPolicy.suggestion(graph.repository.catalog.value!!).copy(confirmed = true)) }
            graph.switchProfile(mia)
        }
        until { library.profileId == graph.user.active.id }; flat()
        open(Screen.MovieDetail(52)); waitFor("Blutsbrüder"); until { nav.alike(library, Keys.movie(52)) != null }
        val allowed = library.movies.map { Keys.movie(it.id) }.toSet()
        nav.alike(library, Keys.movie(52))!!.let { assertTrue("${it.map { t -> t.name }}", it.isNotEmpty() && allowed.containsAll(it.map { t -> t.key })) }
        // Zwei Plakate allein sind noch keine Reihe.
        assertEquals(0, count("Mehr wie dieser")); settle(400); shot("126-kind")
        ui.onAllNodesWithText("Für Mia", substring = true).assertCountEquals(0)
    }

    @Test fun dismissedTitlesLeaveTheRow() {
        login(); flat(); open(Screen.MovieDetail(1)); waitFor("Blutsbrüder"); until { nav.alike(library, Keys.movie(1)) != null }
        val gone = nav.alike(library, Keys.movie(1))!!.first()
        ui.runOnUiThread { graph.user.dismiss(gone.key) }; ui.waitForIdle()
        down("Mehr wie dieser")
        ui.onAllNodes(hasText(gone.name) and hasClickAction()).fetchSemanticsNodes().let { assertTrue(it.none { n -> n.boundsInRoot.left > 426 * ui.density.density && n.boundsInRoot.top > 0 }) }
    }

    /** Ohne Bild, ohne Antwort: Der Film lässt sich trotzdem abspielen, und bei der Serie sagt der grosse Knopf, was hilft. */
    @Test fun missingDetails() {
        login(); flat(); server.detailsDown = true
        open(Screen.MovieDetail(4)); settle(); shot("127-film-ohne-angaben")
        ui.onNodeWithText("Abspielen").assertIsDisplayed(); ui.onAllNodesWithText("Mit").assertCountEquals(0)
        open(Screen.SeriesDetail(2)); waitFor("Nochmal laden"); settle(); shot("127b-serie-ohne-angaben")
        waitFor("Die Folgen konnten nicht geladen werden.")
        server.detailsDown = false
        ui.onNodeWithText("Nochmal laden").performClick(); waitFor("Folge 1 ansehen")
        ui.onAllNodesWithText("Nochmal laden").assertCountEquals(0)
    }

    /** Aufgestellt bleibt der grosse Knopf über dem Knick. */
    private fun onTheTable(name: String) {
        server.showCovers(ui.activity); login()
        ui.runOnUiThread { graph.user.saveProgress(Keys.movie(6), Progress(3_000_000, 5_040_000, System.currentTimeMillis())) }
        table(); open(Screen.MovieDetail(6)); waitFor("Blutsbrüder"); settle(); shot(name)
        assertTrue("${bounds("Weiterschauen, noch 34 Min.")}", bounds("Weiterschauen, noch 34 Min.").bottom <= 441.dp)
    }
    @Test fun filmOnTheTable() = onTheTable("128-aufgestellt")
    @Test @Config(fontScale = 1.5f) fun filmOnTheTableBig() = onTheTable("128-aufgestellt-gross")

    @Test @Config(fontScale = 1.5f) fun bigLetters() {
        login(); flat(); tap("Serien"); waitFor("Dark")
        ui.runOnUiThread { graph.user.saveProgress(Keys.episode(102), Progress(1_020_000, 3_060_000, 5, 1, 1, 2, "Lügen", "mkv")) }
        staysPut(Screen.SeriesDetail(1), "Dark", "Staffel 1, Folge 2", "2 Staffeln", "129-serie-gross")
        down("2. Lügen"); settle(400); shot("129b-serie-gross-folgen")
    }
    @Test @Config(qualifiers = OUTSIDE, fontScale = 1.5f) fun bigLettersOutside() {
        server.showCovers(ui.activity); login()
        staysPut(Screen.MovieDetail(film("Das Leben der Anderen")), "Das Leben der Anderen", "Blutsbrüder", "1 Std. 27 Min.", "130-film-gross-aussen")
        down("Mehr wie dieser"); settle(400); shot("130b-film-gross-aussen-unten")
    }

    /** Ein sehr langer Name und eine lange Beschreibung: Alles bleibt erreichbar, und „Mehr“ steht nur da, wenn es mehr gibt. */
    private fun longTexts(picture: String) {
        val name = "Die wunderbare und ganz und gar ungewöhnliche Reise des Kapitäns Blaubär durch dreizehneinhalb Leben"
        server.extraMovie = "$name (1999)"; server.plot = List(9) { "Kapitel ${it + 1} erzählt von Zwergpiraten, Klabautergeistern und einer Insel, die Hunger hat." }.joinToString(" ")
        login(); ui.runOnUiThread { graph.user.saveProgress(Keys.movie(60), Progress(3_000_000, 5_040_000, System.currentTimeMillis())) }
        onHinge { table() }; open(Screen.MovieDetail(60)); waitFor("Kapitel 1"); settle(); shot(picture)
        title(name).assertIsDisplayed(); ui.onNodeWithText("Weiterschauen, noch 34 Min.").assertIsDisplayed()
        val before = ui.onNodeWithText("Mehr", useUnmergedTree = true).getBoundsInRoot().top
        ui.onNodeWithText("Mehr", useUnmergedTree = true).performClick(); ui.waitForIdle()
        page().performScrollToNode(hasText("Regie"))
        ui.onNodeWithText("Weniger", useUnmergedTree = true).performClick(); ui.waitForIdle()
        assertEquals(1, ui.onAllNodesWithText("Mehr", useUnmergedTree = true).fetchSemanticsNodes().size); assertTrue(before > 0.dp)
    }
    @Test fun longTitleAndPlot() = longTexts("132-langer-titel")
    @Test @Config(fontScale = 1.5f) fun longTitleAndPlotBig() = longTexts("132-langer-titel-gross")
    @Test fun shortPlotHasNoMore() {
        login(); flat(); open(Screen.MovieDetail(1)); waitFor("Blutsbrüder"); settle(400)
        ui.onAllNodesWithText("Mehr", useUnmergedTree = true).assertCountEquals(0)
        switchTo(OUTSIDE); settle(400); ui.onAllNodesWithText("Mehr", useUnmergedTree = true).assertCountEquals(0)
    }

    /** Die ganze Breite: Bild und Angaben stehen nebeneinander. */
    @Test fun acrossTheWholeWidth() {
        server.showCovers(ui.activity); login(); flat()
        ui.runOnUiThread { nav.stack.addAll(listOf(Screen.Settings, Screen.SeriesDetail(1))) }; waitFor("Folge 1 ansehen"); settle(); shot("131-ganze-breite")
        assertTrue(title("Dark").getBoundsInRoot().left > 380.dp); ui.onNodeWithText("Folge 1 ansehen").assertIsDisplayed(); ui.onNodeWithText("Als Nächstes", useUnmergedTree = true).assertIsDisplayed()
    }

    /** Zurück führt an die alte Stelle. Wer einen Titel neu antippt, sieht ihn von oben, auch wenn er schon einmal offen war. */
    @Test @Config(qualifiers = OUTSIDE) fun openedAgainStartsAtTheTop() {
        fun end() { page().performTouchInput { swipeUp(startY = height * 0.6f, endY = height * 0.35f) }; settle(800) }
        fun top() = title("Der Schuh des Manitu").getBoundsInRoot().top
        login(); open(Screen.MovieDetail(1)); waitFor("Blutsbrüder"); settle(400); val first = top()
        end(); val scrolled = top(); assertTrue("Wirklich geblättert: $first $scrolled", scrolled < first - 40.dp)
        ui.runOnUiThread { nav.follow(Screen.MovieDetail(3)) }; ui.waitForIdle(); settle(400)
        back(); settle(400); assertEquals("Zurück an die alte Stelle", scrolled, top())
        ui.runOnUiThread { nav.follow(Screen.MovieDetail(3)) }; ui.waitForIdle()
        ui.runOnUiThread { nav.follow(Screen.MovieDetail(1)) }; ui.waitForIdle(); settle(400)
        assertEquals("Im Kreis angetippt beginnt er oben", first, top())
        end(); back(); open(Screen.MovieDetail(1)); settle(400)
        assertEquals("Aus der Liste ebenso", first, top())
    }

    private fun episodes() = ui.onNode(hasScrollToNodeAction() and SemanticsMatcher.keyIsDefined(SemanticsProperties.HorizontalScrollAxisRange) and androidx.compose.ui.test.hasAnyDescendant(hasText("51 Min.")))

    /** Wer in den Folgen zurückblättert und weiter unten etwas ansieht, findet die Folgen wieder so vor. */
    @Test @Config(qualifiers = OUTSIDE) fun episodesStayWhereYouLeftThem() {
        login()
        ui.runOnUiThread { graph.user.saveProgress(Keys.episode(103), Progress(3_050_000, 3_060_000, 5, 1, 1, 3, "Gestern und heute", "mkv")) }
        open(Screen.SeriesDetail(1)); waitFor("Folge 4 ansehen"); down("4. Doppelleben"); settle(400)
        ui.onNodeWithText("4. Doppelleben").assertIsDisplayed()
        episodes().performScrollToNode(hasText("1. Geheimnisse")); ui.waitForIdle()
        // Zu einem ähnlichen Titel und zurück: Dabei wird die Reihe neu aufgebaut.
        ui.runOnUiThread { nav.follow(Screen.SeriesDetail(2)) }; ui.waitForIdle(); settle(400); back(); settle(1_000)
        ui.onNodeWithText("1. Geheimnisse").assertIsDisplayed()
    }

    /** Ein langer Gerätename verdrängt nicht, was der Knopf tut. */
    private fun casting(picture: String) {
        server.showCovers(ui.activity); login()
        ui.runOnUiThread { graph.user.saveProgress(Keys.movie(2), Progress(3_000_000, 5_040_000, System.currentTimeMillis())); cast.device.value = "Fernseher im grossen Wohnzimmer" }
        open(Screen.MovieDetail(2)); waitFor("Blutsbrüder"); settle(); shot(picture)
        val whole = ui.onNodeWithText("Weiterschauen, noch 34 Min.", useUnmergedTree = true).getBoundsInRoot(); val name = ui.onNodeWithText("auf Fernseher im grossen Wohnzimmer", useUnmergedTree = true).getBoundsInRoot()
        assertTrue("$whole $name", whole.bottom <= name.top + 1.dp && name.bottom <= bounds("Von vorn").top)
        ui.runOnUiThread { cast.device.value = null }; ui.waitForIdle(); ui.onAllNodesWithText("auf Fernseher", substring = true, useUnmergedTree = true).assertCountEquals(0)
    }
    @Test @Config(qualifiers = OUTSIDE) fun castingOutside() = casting("133-uebertragen")
    @Test @Config(qualifiers = OUTSIDE, fontScale = 1.5f) fun castingOutsideBig() = casting("133-uebertragen-gross")

    /** Mitten in einer Folge und der Anbieter antwortet nicht: Neben „Merken“ bleibt kein Loch. */
    @Test fun failedSeriesLeavesNoGap() {
        login(); server.detailsDown = true
        ui.runOnUiThread { graph.user.saveProgress(Keys.episode(102), Progress(1_020_000, 3_060_000, 5, 1, 1, 2, "Lügen", "mkv")) }
        flat(); open(Screen.SeriesDetail(1)); waitFor("Nochmal laden"); settle(); shot("134-serie-ohne-antwort")
        assertEquals(bounds("Nochmal laden").left, bounds("Merken").left)
        ui.onNodeWithText("Staffel 1, Folge 2  ·  Lügen").assertIsDisplayed()
    }

    /** Ein einziges Wort, länger als die Zeile, wird getrennt statt abgeschnitten. */
    @Test @Config(qualifiers = OUTSIDE, fontScale = 1.5f) fun veryLongWord() {
        server.extraMovie = "Donaudampfschifffahrtsgesellschaftskapitän (1999)"
        login(); open(Screen.MovieDetail(60)); waitFor("Blutsbrüder"); settle(); shot("135-langes-wort")
        title("Donaudampfschifffahrtsgesellschaftskapitän").getBoundsInRoot().let { assertTrue("$it", it.right <= NARROW.dp && it.bottom - it.top > 60.dp) }
    }
}
