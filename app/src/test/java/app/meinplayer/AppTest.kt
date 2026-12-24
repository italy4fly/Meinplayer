package app.meinplayer

import android.os.Looper
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import app.meinplayer.data.Keys
import app.meinplayer.data.Progress
import app.meinplayer.playback.CastState
import app.meinplayer.playback.Playable
import app.meinplayer.playback.RemoteMedia
import app.meinplayer.playback.Route
import app.meinplayer.playback.Status
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.Duration

/** Bedient die echte App gegen einen simulierten Anbieter. Bilder: app/build/outputs/roborazzi */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w393dp-h852dp-420dpi")
class AppTest {
    private val server = DemoServer()
    private val cast = FakeCast()
    @get:Rule(order = 0) val fakes = object : ExternalResource() {
        override fun before() { Graph.castFactory = { _, _, _ -> cast } }
    }
    @get:Rule(order = 1) val ui = createAndroidComposeRule<MainActivity>()
    private val graph get() = ui.activity.graph

    @After fun tearDown() {
        ui.runOnUiThread { graph.player.stop() }
        server.http.close()
    }

    private fun shot(name: String) = ui.onRoot().captureRoboImage("build/outputs/roborazzi/$name.png")
    private fun waitFor(text: String) = ui.waitUntil(10_000) { ui.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty() }

    /** Robolectric hält die Uhr an; hier läuft sie weiter, damit auch Wartezeiten der App vergehen. */
    private fun until(condition: () -> Boolean) = ui.waitUntil(20_000) {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(100))
        condition()
    }

    private fun tap(text: String) = ui.onAllNodesWithText(text).onFirst().performClick()

    private fun login() {
        waitFor("Willkommen")
        // Der komplette Text des Anbieters, in ein einziges Feld eingefügt
        ui.onAllNodes(hasSetTextAction()).onFirst()
            .performTextInput("Xtream Codes Zugriff\n\nBenutzername: anna\nPasswort: geheim\nServer: ${server.address}")
        ui.onNodeWithText("Anmelden").performScrollTo().performClick()
        waitFor("Live-TV")
        ui.waitUntil(10_000) { graph.repository.library.value?.isEmpty == false }
    }

    @Test fun wrongPasswordExplainsItself() {
        waitFor("Willkommen")
        ui.onAllNodes(hasSetTextAction()).onFirst().performTextInput("Benutzername: anna Passwort: falsch Server: ${server.address}")
        ui.onNodeWithText("Anmelden").performScrollTo().performClick()
        waitFor("Benutzername oder Passwort ist falsch.")
        shot("01-login")
    }

    @Test fun linkTypedByHandLogsIn() {
        waitFor("Willkommen")
        "${server.address}/get.php?username=anna&password=geheim".forEach { ui.onAllNodes(hasSetTextAction()).onFirst().performTextInput(it.toString()) }
        ui.onNodeWithText("Anmelden").performScrollTo().performClick()
        ui.waitUntil(10_000) { graph.repository.library.value?.isEmpty == false }
    }

    @Test fun browse() {
        login()
        ui.runOnUiThread {
            graph.user.toggleFavorite(Keys.live("zdf")); graph.user.toggleFavorite(Keys.live("daserste")); graph.user.addRecent("rtl")
            graph.user.saveProgress(Keys.movie(2), Progress(3_000_000, 8_000_000, 2))
            graph.user.saveProgress(Keys.episode(101), Progress(3_000_000, 3_060_000, 1, 1, 1, 1, "Geheimnisse", "mkv"))
        }
        waitFor("Weiterschauen")
        waitFor("Tatort")
        shot("02-start")

        tap("Live-TV")
        waitFor("Tatort")
        assertTrue(ui.onAllNodesWithText("BBC", substring = true).fetchSemanticsNodes().isEmpty())
        assertTrue(ui.onAllNodesWithText("Nachtprogramm", substring = true).fetchSemanticsNodes().isEmpty())
        shot("03-live")

        tap("Filme")
        waitFor("Lola rennt")
        ui.onAllNodesWithText("Noël", substring = true).assertCountEquals(0)
        shot("04-filme")
        tap("Der Schuh des Manitu")
        waitFor("Blutsbrüder")
        shot("05-film")

        tap("Serien")
        tap("Dark")
        waitFor("Geheimnisse")
        // Folge 1 ist gesehen → Folge 2 ist dran
        ui.onNodeWithText("S1 F2 abspielen").assertIsDisplayed()
        shot("06-serie")

        tap("Suche")
        ui.onNode(hasSetTextAction()).performTextInput("da")
        waitFor("Das Boot")
        shot("07-suche")

        ui.onNodeWithContentDescription("Einstellungen").performClick()
        waitFor("Aktiv")
        shot("08-einstellungen")
        tap("Kategorien")
        waitFor("UK | SPORTS")
        shot("09-kategorien")
        // Kategorie freigeben → beim Verlassen wird neu geladen
        tap("UK | SPORTS")
        waitFor("Alles zeigen")
        tap("Alles zeigen")
        ui.onNodeWithContentDescription("Zurück").performClick()
        ui.waitUntil(10_000) { graph.repository.library.value!!.channels.any { it.name.contains("BBC") } }
    }

    @Test fun guide() {
        login()
        val channel = graph.repository.library.value!!.channelByKey.getValue("daserste")
        assertEquals(3, channel.variants.size)
        ui.onAllNodesWithText("Live-TV").onLast().performClick()
        waitFor("Tatort")
        ui.onAllNodes(hasText("Das Erste") and hasClickAction()).onFirst().performTouchInput { longClick() }
        waitFor("Live ansehen")
        waitFor("Tagesthemen")
        shot("10-programm")
    }

    @Test @Config(qualifiers = "w852dp-h393dp-land-420dpi")
    fun player() {
        login()
        tap("Das Erste")
        ui.waitUntil(5_000) { ui.onAllNodesWithContentDescription("Schließen").fetchSemanticsNodes().isNotEmpty() }
        waitFor("Danach")
        shot("11-player")
        assertEquals("daserste", (graph.player.state.value.item as Playable.Live).channel.key)
    }

    @Test fun castingMovesPlaybackAndKeepsProgress() {
        login()
        val library = graph.repository.library.value!!
        ui.runOnUiThread {
            graph.player.playMovie(library.movieById.getValue(1))
            cast.connect()
        }
        // Lokaler Player muss zu sein, bevor der Fernseher lädt (nur ein Stream erlaubt)
        until { cast.loads.size == 1 }
        assertNull(graph.player.local.value)
        val load = cast.loads.single()
        assertEquals(listOf(Route.DIRECT, Route.RELAY), load.sources.map { it.route })
        assertEquals("video/x-matroska", load.sources[0].mime)

        ui.runOnUiThread { cast.state.value = CastState(Status.PLAYING, 1_200_000, 5_220_000) }
        waitFor("Läuft auf Wohnzimmer TV")
        waitFor("20:00")
        shot("12-fernbedienung")

        // Verkleinern: läuft auf dem Fernseher weiter, Leiste bleibt sichtbar
        ui.onNodeWithContentDescription("Verkleinern").performClick()
        waitFor("Auf Wohnzimmer TV")
        assertEquals(0, cast.stopped)
        shot("13-minileiste")

        // Verbindung weg: Position ist gemerkt, nichts plärrt von selbst los
        ui.runOnUiThread { cast.drop(1_260_000) }
        waitFor("Auf dem Handy weiterschauen")
        assertEquals(Status.PAUSED, graph.player.state.value.status)
        assertEquals(1_260_000L, graph.user.data.value.progress[Keys.movie(1)]?.positionMs)
        assertEquals(1_257_000L, graph.player.resumePosition(Playable.Film(library.movieById.getValue(1))))
    }

    @Test fun castZappingUsesCompatibleQualitiesAndNextEpisodeFollows() {
        login()
        val library = graph.repository.library.value!!
        ui.runOnUiThread {
            cast.connect()
            val c = library.channelByKey.getValue("daserste")
            // Ausdrücklich 4K/HEVC gewählt: probieren, dann auf eine verträgliche Qualität ausweichen
            graph.player.playLive(c, library.channels, c.variants.first { it.hevc })
        }
        until { cast.loads.isNotEmpty() }
        val ids = cast.loads.last().sources.map { it.streamId }.distinct()
        assertEquals(listOf(3, 2), ids)
        assertEquals(listOf(Route.DIRECT, Route.RELAY, Route.SEGMENT), cast.loads.last().sources.take(3).map { it.route })

        cast.workedRoute = Route.RELAY
        ui.runOnUiThread { graph.player.step(1) }
        until { cast.loads.size == 2 }
        assertEquals("ZDF", cast.loads.last().item.title)
        assertEquals("Was zuletzt klappte, kommt zuerst", Route.RELAY, cast.loads.last().sources.first().route)

        val episodes = kotlinx.coroutines.runBlocking { graph.repository.seriesDetails(1)!!.episodes }
        ui.runOnUiThread {
            graph.player.playEpisode(Playable.Show(library.seriesById.getValue(1), episodes[0], episodes))
            cast.state.value = CastState(Status.PLAYING, 3_000_000, 3_060_000)
            cast.state.value = CastState(Status.ENDED, 3_060_000, 3_060_000)
            cast.listener!!.onFinished()
        }
        until { cast.loads.size == 4 }
        assertEquals(episodes[1].id, (cast.loads.last().item as Playable.Show).episode.id)
        assertEquals(0L, cast.loads.last().startMs)
        assertTrue(graph.user.data.value.progress.getValue(Keys.episode(episodes[0].id)).finished)
    }

    @Test @Config(qualifiers = "w852dp-h393dp-land-420dpi")
    fun offlineChannelTriesEverythingThenExplains() {
        login()
        val channel = graph.repository.library.value!!.channelByKey.getValue("daserste")
        ui.runOnUiThread { graph.player.playLive(channel, listOf(channel)) }
        until { graph.player.state.value.status == Status.ERROR }
        waitFor("Dieser Sender ist beim Anbieter gerade offline.")
        shot("14-offline")
        val tried = server.requests.filter { it.startsWith("/live/") }.map { it.substringAfterLast('/').substringBefore('?') }
        assertEquals(setOf("1.ts", "1.m3u8", "2.ts", "2.m3u8", "3.ts", "3.m3u8"), tried.toSet())
    }

    @Test fun pauseDuringAnOutageStaysPaused() {
        login()
        val movie = graph.repository.library.value!!.movieById.getValue(1)
        server.http.close() // Internet weg
        ui.runOnUiThread { graph.player.playMovie(movie) }
        until { graph.player.state.value.notice != null }
        ui.runOnUiThread { graph.player.pause() }
        repeat(60) {
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(200))
            assertEquals(Status.PAUSED, graph.player.state.value.status)
        }
        assertNull(graph.player.local.value)
    }

    @Test fun runningTvIsAdoptedAndStoppingThereEndsTheSleepTimer() {
        login()
        ui.runOnUiThread {
            cast.connect()
            cast.listener!!.onRemoteMedia(RemoteMedia("live:zdf", "ZDF", null, true))
        }
        assertEquals("zdf", (graph.player.state.value.item as Playable.Live).channel.key)
        assertEquals(0, cast.loads.size)
        ui.runOnUiThread { graph.player.setSleepTimer(15); cast.listener!!.onStoppedOnDevice() }
        assertNull(graph.player.state.value.item)
        assertNull(graph.player.sleepAt.value)
    }

    @Test fun removedSeriesStaysAwayUntilWatchedAgain() {
        login()
        fun watched(at: Long) = graph.user.saveProgress(Keys.episode(101), Progress(3_000_000, 3_060_000, at, 1, 1, 1, "Geheimnisse", "mkv"))
        ui.runOnUiThread { watched(1) }
        waitFor("Weiterschauen")
        ui.runOnUiThread { graph.user.hideSeries(1) }
        ui.waitUntil(5_000) { ui.onAllNodesWithText("Weiterschauen").fetchSemanticsNodes().isEmpty() }
        ui.runOnUiThread { watched(System.currentTimeMillis() + 1) }
        waitFor("Weiterschauen")
    }
}
