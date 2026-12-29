package app.meinplayer.fold

import android.content.pm.ActivityInfo
import android.view.Surface
import app.meinplayer.ui.FoldGlass
import app.meinplayer.ui.Look
import app.meinplayer.ui.Panes
import app.meinplayer.ui.pane
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelProvider
import androidx.window.layout.FoldingFeature
import androidx.window.layout.WindowLayoutInfo
import androidx.window.testing.layout.FoldingFeature
import androidx.window.testing.layout.WindowLayoutInfoPublisherRule
import app.meinplayer.AppRobot
import app.meinplayer.BuildConfig
import app.meinplayer.playback.CastState
import app.meinplayer.playback.Playable
import app.meinplayer.playback.Status
import app.meinplayer.ui.NavViewModel
import app.meinplayer.ui.Screen
import app.meinplayer.ui.Tab
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Innenbildschirm 2076 × 2152, Aussenbildschirm 1080 × 2342 Pixel, wie beim Pixel Pro Fold. */
private const val INSIDE = "w852dp-h883dp-390dpi"
private const val OUTSIDE = "w411dp-h892dp-420dpi"

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = INSIDE)
class FoldTest : AppRobot() {
    // Vor der App: Sie fragt gleich beim Start nach dem Scharnier und danach nie wieder.
    @get:Rule(order = -1) val hinge = WindowLayoutInfoPublisherRule()
    private val nav get() = ViewModelProvider(ui.activity)[NavViewModel::class.java]
    private val library get() = graph.repository.library.value!!

    private fun bend(state: FoldingFeature.State, way: FoldingFeature.Orientation) {
        hinge.overrideWindowLayoutInfo(WindowLayoutInfo(listOf(FoldingFeature(ui.activity, state = state, orientation = way))))
        ui.waitForIdle()
    }
    private fun flat() = bend(FoldingFeature.State.FLAT, FoldingFeature.Orientation.VERTICAL)
    private fun table() = bend(FoldingFeature.State.HALF_OPENED, FoldingFeature.Orientation.HORIZONTAL)

    /** Auf- oder zuklappen, ohne dass die App neu startet. */
    private fun switchTo(screen: String) {
        if (screen == OUTSIDE) hinge.overrideWindowLayoutInfo(WindowLayoutInfo(emptyList()))
        ui.runOnUiThread {
            RuntimeEnvironment.setQualifiers(screen)
            val now = android.content.res.Configuration(RuntimeEnvironment.getApplication().resources.configuration)
            @Suppress("DEPRECATION") ui.activity.resources.updateConfiguration(now, RuntimeEnvironment.getApplication().resources.displayMetrics)
            ui.activity.onConfigurationChanged(now)
            ui.activity.window.decorView.dispatchConfigurationChanged(now)
        }
        ui.waitForIdle()
    }
    private fun left(text: String) = ui.onAllNodesWithText(text).onFirst().getBoundsInRoot()
    private fun shown(description: String) = ui.onAllNodesWithContentDescription(description).fetchSemanticsNodes().isNotEmpty()

    @Test fun name() = assertEquals("4.0 Fold", BuildConfig.VERSION_NAME)

    @Test fun insideShowsListAndTitleSideBySide() {
        login(); flat()
        shot("60-start")
        // Seitliche Leiste statt der unteren
        assertTrue(left("Live-TV").right < 96.dp)
        tap("Live-TV")
        waitFor("Live ansehen")
        shot("61-live")
        // Die Lücke liegt auf dem Scharnier: links Sender, rechts das Programm
        assertTrue(left("Live ansehen").left >= 426.dp)
        ui.onAllNodes(hasContentDescription("Programm") or hasContentDescription("Programm und Rückblick"))[1].performClick()
        waitFor("ZDF")
        assertEquals(1, nav.stack.size)
        ui.onAllNodes(hasContentDescription("Programm") or hasContentDescription("Programm und Rückblick"))[2].performClick()
        ui.waitForIdle()
        assertEquals("Der nächste ersetzt den vorigen", 1, nav.stack.size)

        tap("Filme"); waitFor("Lola rennt")
        shot("62-filme")
        tap("Lola rennt"); waitFor("Abspielen")
        ui.onNodeWithText("Der Schuh des Manitu").assertIsDisplayed()
        assertTrue(left("Abspielen").left >= 426.dp)
        shot("63-film")
        tap("Der Schuh des Manitu"); waitFor("Blutsbrüder")
        assertEquals(listOf(Screen.MovieDetail(1)), nav.stack.toList())
        ui.onNodeWithContentDescription("Zurück").performClick()
        ui.waitForIdle()
        assertTrue(nav.stack.isEmpty()); assertEquals(Tab.MOVIES, nav.tab)

        tap("Serien"); tap("Dark"); waitFor("Geheimnisse")
        shot("64-serie")
        tap("Suche"); ui.onNode(hasSetTextAction()).performTextInput("da"); waitFor("Das Boot")
        shot("65-suche")
        tap("Das Boot"); waitFor("Abspielen"); shot("66-suche-film")
        ui.onNode(hasSetTextAction()).assertIsDisplayed()

        ui.onNodeWithContentDescription("Zurück").performClick()
        ui.onNodeWithContentDescription("Profil wechseln").performClick(); waitFor("Wer schaut?")
        tap("Einstellungen"); waitFor("Aktiv"); shot("67-einstellungen")
    }

    @Test fun railCanBeDragged() {
        login(); flat()
        ui.onAllNodesWithText("Start").onFirst().performTouchInput { swipe(center, center + androidx.compose.ui.geometry.Offset(0f, height * 3f), 400) }
        until { nav.tab == Tab.SERIES }
    }

    @Test fun homeStaysBesideATitle() {
        login(); flat()
        // Treffen die Vorschläge erst jetzt ein, ordnet sich die Seite unter dem Finger noch einmal neu.
        until {
            runCatching { scrollTo("Neue Filme"); ui.onAllNodesWithText("Der Schuh des Manitu").onLast().performClick(); ui.waitForIdle() }
            nav.stack.isNotEmpty()
        }
        waitFor("Abspielen"); shot("68-start-film")
        assertEquals(Tab.HOME, nav.tab)
        assertTrue(left("Abspielen").left >= 426.dp)
    }

    @Test fun openTitleSurvivesFoldingAndUnfolding() {
        login(); flat()
        tap("Serien"); tap("Dark"); waitFor("Geheimnisse")
        switchTo(OUTSIDE)
        waitFor("Geheimnisse"); shot("69-aussen-serie")
        assertEquals(1, nav.stack.size)
        assertEquals(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT, ui.activity.requestedOrientation)
        switchTo(INSIDE); flat()
        waitFor("Geheimnisse")
        assertTrue(left("Live-TV").right < 96.dp)
        assertEquals(ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED, ui.activity.requestedOrientation)
    }

    @Test fun playerUsesTheWholeSquare() {
        login(); flat()
        ui.runOnUiThread { graph.player.playLive(library.channels[0], library.channels) }
        waitFor("Danach")
        until { shown("Ganzer Bildschirm") }
        shot("70-player")
        assertEquals("Nichts muss gedreht werden", ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED, ui.activity.requestedOrientation)
        ui.onAllNodesWithContentDescription("Drehen").assertCountEquals(0)
        // Unter dem Bild umschalten
        ui.onAllNodesWithText("ZDF").onLast().performClick()
        until { (graph.player.state.value.item as? Playable.Live)?.channel?.key == "zdf" }
        ui.onNodeWithContentDescription("Video").performClick()
        if (!shown("Ganzer Bildschirm")) ui.onNodeWithContentDescription("Video").performClick()
        ui.onNodeWithContentDescription("Ganzer Bildschirm").performClick()
        ui.waitForIdle(); shot("71-player-ganz")
        ui.onNodeWithContentDescription("Senderliste").performClick()
        ui.waitForIdle()
        ui.onNodeWithContentDescription("Ganzer Bildschirm").assertIsDisplayed()
    }

    @Test fun halfOpenedLikeALaptop() {
        login()
        ui.runOnUiThread { graph.player.playLive(library.channels[0], library.channels) }
        waitFor("Danach")
        table()
        shot("72-aufgestellt")
        val half = 441.dp
        assertTrue(ui.onNodeWithContentDescription("Video").getBoundsInRoot().bottom <= half + 1.dp)
        for (name in listOf("Schließen", "Voriger Sender", "Nächster Sender", "Ton und Untertitel", "Qualität", "Bildformat", "Schlummer-Timer")) {
            ui.onNodeWithContentDescription(name).assertIsDisplayed()
            assertTrue(name, ui.onNodeWithContentDescription(name).getBoundsInRoot().top >= half - 1.dp)
        }
        val episodes = kotlinx.coroutines.runBlocking { graph.repository.seriesDetails(1)!!.episodes }
        ui.runOnUiThread { graph.player.playEpisode(Playable.Show(library.seriesById.getValue(1), episodes[0], episodes)) }
        waitFor("Geheimnisse")
        kotlinx.coroutines.runBlocking { graph.repository.movieDetails(1) }
        server.http.close() // Ohne Netz versucht es der Player weiter, statt gleich aufzugeben
        shot("73-aufgestellt-serie")
        ui.runOnUiThread { graph.player.playMovie(library.movieById.getValue(1)) }
        ui.waitForIdle(); shot("74-aufgestellt-film")
        // Wieder flach: Ein Film füllt den Bildschirm, bis jemand mehr sehen will.
        flat()
        ui.onNodeWithContentDescription("Video").getBoundsInRoot().let { assertTrue(it.bottom > 800.dp) }
        if (!shown("Mehr darunter zeigen")) ui.onNodeWithContentDescription("Video").performClick()
        shot("75-film-flach")
        ui.onNodeWithContentDescription("Mehr darunter zeigen").performClick()
        ui.waitForIdle(); shot("76-film-mehr")
    }

    @Test fun closingWhileWatchingKeepsPlaying() {
        login(); flat()
        ui.runOnUiThread { graph.player.playLive(library.channels[0], library.channels) }
        waitFor("Danach")
        switchTo(OUTSIDE)
        assertEquals("daserste", (graph.player.state.value.item as Playable.Live).channel.key)
        assertEquals(ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED, ui.activity.requestedOrientation)
        waitFor("ZDF"); shot("77-aussen-player")
    }

    @Test fun glassGivesWayOnASlowDevice() {
        login(); flat()
        ui.runOnUiThread {
            FoldGlass.fresh(); FoldGlass.turn(180f); FoldGlass.turn(120f)
            // Ein Stocker beim Wechsel des Bildschirms ist noch kein Grund.
            FoldGlass.step(0.6f); FoldGlass.step(0.016f); FoldGlass.step(0.2f); FoldGlass.step(0.2f)
            assertTrue(FoldGlass.active)
            FoldGlass.step(0.2f)
            assertTrue(!FoldGlass.active); assertEquals(0f, FoldGlass.strength, 0f)
            FoldGlass.turn(60f); assertTrue("Er kommt nicht gleich wieder", !FoldGlass.active)
            FoldGlass.rest()
        }
    }

    private fun fold(ms: Float, frames: Int = 12, beat: Float = 1f / 120) = repeat(frames) { FoldGlass.step(ms / 1000, { beat }) }

    @Test fun glassGetsSimplerStepByStep() {
        login(); flat()
        ui.runOnUiThread {
            FoldGlass.fresh(); FoldGlass.turn(180f); FoldGlass.turn(120f)
            fold(8.3f, 60); assertEquals("Ein schnelles Gerät behält alles", Look.FULL, FoldGlass.look)
            // Der Wechsel des Bildschirms und ein paar Stocker ändern nichts.
            fold(600f, 1); fold(60f, 4); fold(8.3f, 20); assertEquals(Look.FULL, FoldGlass.look)
            fold(16.7f, 40, beat = 1f / 60); assertEquals("Sechzig Bilder sind hier schon alles", Look.FULL, FoldGlass.look)
            fold(20f, 11); fold(20f, 5); assertEquals(Look.LIGHT, FoldGlass.look)
            fold(20f, 40); assertEquals("Leicht genügt", Look.LIGHT, FoldGlass.look)
            // Beim nächsten Klappen und nach einer Pause geht es nicht wieder von vorn los.
            FoldGlass.rest(); FoldGlass.turn(180f); FoldGlass.turn(120f)
            assertEquals(Look.LIGHT, FoldGlass.look)
            fold(35f, 11); assertEquals(Look.LIGHT, FoldGlass.look)
            fold(35f, 1); assertEquals(Look.CLEAR, FoldGlass.look)
            assertTrue("Auch das einfachste ist noch zu sehen", FoldGlass.active)
            fold(200f, 3); assertTrue("Und ganz am Ende ruht es", !FoldGlass.active)
            FoldGlass.fresh()
        }
    }

    /** Alle drei Fassungen müssen sich übersetzen lassen und das Bild wirklich verändern. */
    @Test fun everyGlassCanBeDrawn() {
        val panes = Panes()
        val size = androidx.compose.ui.geometry.Size(400f, 400f)
        val bent = pane(size, true, Surface.ROTATION_0, 90f, 1f)
        for (look in Look.entries) panes.effect(size, bent, 1f, look)
        login(); flat(); tap("Filme"); waitFor("Lola rennt")
        ui.mainClock.autoAdvance = false
        fun picture(name: String): IntArray {
            shot("81-glas-$name")
            val i = android.graphics.BitmapFactory.decodeFile("${System.getProperty("bilder")}/81-glas-$name.png")
            return IntArray(i.width * i.height).also { i.getPixels(it, 0, i.width, 0, 0, i.width, i.height) }
        }
        ui.runOnUiThread { FoldGlass.fresh(); FoldGlass.turn(180f) }; repeat(3) { ui.mainClock.advanceTimeByFrame() }
        val seen = mutableListOf(picture("keines"))
        for (look in Look.entries) {
            ui.runOnUiThread {
                FoldGlass.fresh(); FoldGlass.turn(180f); FoldGlass.turn(100f)
                if (look != Look.FULL) fold(20f, 12)
                if (look == Look.CLEAR) fold(40f, 12)
                assertEquals(look, FoldGlass.look)
            }
            ui.waitForIdle(); repeat(12) { ui.mainClock.advanceTimeByFrame() }
            assertEquals(look, FoldGlass.look)
            seen += picture(look.name.lowercase())
        }
        for (a in seen.indices) for (b in 0 until a) assertTrue("$a und $b sehen gleich aus", !seen[a].contentEquals(seen[b]))
        ui.mainClock.autoAdvance = true
        ui.runOnUiThread { FoldGlass.fresh() }
    }

    /** Was erst später aufgeht, muss beim ersten Anordnen schon wissen, dass das Handy aufgestellt ist. */
    @Test fun laterScreensKnowTheHingeAtOnce() {
        val late = androidx.compose.runtime.mutableStateOf(false)
        val seen = mutableListOf<app.meinplayer.ui.Posture>()
        ui.runOnUiThread { ui.activity.setContentView(androidx.compose.ui.platform.ComposeView(ui.activity).apply { setContent {
            app.meinplayer.ui.BehindFoldGlass(false) { if (late.value) seen += app.meinplayer.ui.rememberPosture() }
        } }) }
        table()
        ui.runOnUiThread { late.value = true }; ui.waitForIdle()
        assertTrue("$seen", seen.isNotEmpty() && seen.all { it.table != null })
    }

    /** Android hält die App beim Wechsel des Bildschirms an, und der neue Bildschirm kommt mal davor, mal danach. */
    @Test fun filmGoesOnAfterFolding() {
        login(); flat()
        val film = library.movieById.getValue(1)
        server.http.close()
        ui.runOnUiThread { graph.player.playMovie(film) }
        val scene = ui.activityRule.scenario
        fun running() = graph.player.state.value.status == Status.LOADING
        until { running() }
        scene.moveToState(Lifecycle.State.CREATED)
        assertEquals(Status.PAUSED, graph.player.state.value.status)
        switchTo(OUTSIDE)
        scene.moveToState(Lifecycle.State.RESUMED); assertTrue("Während des Anhaltens geklappt", running())
        switchTo(INSIDE)
        scene.moveToState(Lifecycle.State.CREATED); scene.moveToState(Lifecycle.State.RESUMED)
        assertTrue("Vor dem Anhalten geklappt", running())
        // Bloss den Bildschirm gesperrt: Dann bleibt der Film stehen, wie auf jedem Handy.
        android.os.SystemClock.sleep(5_000)
        scene.moveToState(Lifecycle.State.CREATED); scene.moveToState(Lifecycle.State.RESUMED)
        assertEquals(Status.PAUSED, graph.player.state.value.status)
    }

    @Test fun listFollowsWhenZapping() {
        login(); flat()
        ui.runOnUiThread { graph.player.playLive(library.channels[0], library.channels) }
        waitFor("Danach")
        ui.runOnUiThread { graph.player.playLive(library.channels.last(), library.channels) }
        ui.waitForIdle()
        until { ui.onAllNodesWithText(library.channels.last().name).fetchSemanticsNodes().size >= 3 }
    }

    @Test fun anotherCategoryStartsAtItsTop() {
        login(); flat()
        tap("Filme"); tap("Lola rennt"); waitFor("Abspielen")
        tap("Klassiker"); ui.waitForIdle(); tap("Alle"); ui.waitForIdle()
        ui.onNodeWithText("Der Schuh des Manitu").assertIsDisplayed()
    }

    @Test fun castingShowsChannelsBeside() {
        login(); flat()
        ui.runOnUiThread {
            cast.connect()
            graph.player.playLive(library.channels[0], library.channels)
            cast.state.value = CastState(Status.PLAYING, 0, 0)
        }
        waitFor("Läuft auf"); waitFor("ZDF")
        shot("78-uebertragen")
        assertTrue(ui.onAllNodesWithText("SAT.1").let { all -> all.fetchSemanticsNodes().indices.any { all[it].getBoundsInRoot().left >= 424.dp } })
        ui.onNodeWithContentDescription("Verkleinern").performClick()
        ui.waitForIdle(); tap("Live-TV"); waitFor("Live ansehen"); shot("79-minileiste")
    }

    @Test fun glassFollowsTheHinge() {
        val inside = androidx.compose.ui.geometry.Size(2076f, 2152f)
        // Ganz offen und ganz zu ist nichts zu sehen, dazwischen kippt das Glas mit.
        assertEquals(0f, pane(inside, true, Surface.ROTATION_0, 180f, 1f).tilt, 0f)
        assertEquals(0f, pane(inside, false, Surface.ROTATION_0, 0f, 1f).tilt, 0f)
        assertTrue(pane(inside, true, Surface.ROTATION_0, 90f, 1f).tilt > pane(inside, true, Surface.ROTATION_0, 150f, 1f).tilt)
        pane(inside, true, Surface.ROTATION_0, 90f, 1f).let { assertEquals(1038f, it.at, 0f); assertTrue(it.sideways) }
        pane(inside, true, Surface.ROTATION_90, 90f, 1f).let { assertEquals(1076f, it.at, 0f); assertTrue(!it.sideways) }
        assertEquals("Aussen liegt das Scharnier links", 0f, pane(inside, false, Surface.ROTATION_0, 40f, 1f).at, 0f)

        login(); flat(); tap("Filme"); waitFor("Lola rennt")
        ui.mainClock.autoAdvance = false
        ui.runOnUiThread { FoldGlass.fresh(); FoldGlass.turn(180f) }
        assertTrue("Der erste Wert ist noch keine Bewegung", !FoldGlass.active)
        ui.runOnUiThread { FoldGlass.turn(177f) }
        assertTrue("Zittern auch nicht", !FoldGlass.active)
        ui.runOnUiThread { FoldGlass.turn(90f) }
        ui.waitForIdle()
        repeat(20) { ui.mainClock.advanceTimeByFrame() }
        assertTrue(FoldGlass.active); assertEquals(90f, FoldGlass.shown, 1f); assertTrue(FoldGlass.strength > 0.9f)
        shot("80-glas")
        // Halb offen stehen gelassen klärt es sich.
        android.os.SystemClock.sleep(600)
        repeat(120) { ui.mainClock.advanceTimeByFrame() }
        assertTrue(!FoldGlass.active); assertEquals(0f, FoldGlass.strength, 0f)
        ui.mainClock.autoAdvance = true
        ui.runOnUiThread { FoldGlass.rest() }
    }

    /** Zwei Apps nebeneinander: Dann hat jede nur ein halbes Handy, und die gewohnte Ansicht passt. */
    @Test @Config(qualifiers = "w420dp-h883dp-390dpi") fun splitScreenIsThePhoneView() {
        login()
        ui.onAllNodes(hasScrollToIndexAction()).onFirst().assertIsDisplayed()
        assertTrue(left("Filme").top > 700.dp)
    }
}
