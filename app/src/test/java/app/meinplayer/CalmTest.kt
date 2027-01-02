package app.meinplayer

import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollToIndex
import app.meinplayer.core.ChannelView
import app.meinplayer.data.Progress
import app.meinplayer.playback.CastState
import app.meinplayer.playback.PlayState
import app.meinplayer.playback.Playable
import app.meinplayer.playback.PlaybackController
import app.meinplayer.playback.Status
import app.meinplayer.ui.LoadingLine
import app.meinplayer.ui.LocalCovered
import app.meinplayer.ui.Rebuilds
import app.meinplayer.ui.Spinner
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Während etwas läuft, darf darunter nichts arbeiten. Gezählt wird, was sich neu aufbaut. */
class CalmTest : AppRobot() {
    private val built = mutableMapOf<String, Int>()
    private val library get() = graph.repository.library.value!!

    /** Hier gibt es kein echtes Video. Darum schreibt der Test selbst, was sonst der Player alle halbe Sekunde meldet. */
    @Suppress("UNCHECKED_CAST")
    private val state get() = PlaybackController::class.java.getDeclaredField("_state").apply { isAccessible = true }.get(graph.player) as MutableStateFlow<PlayState>

    private fun tick(times: Int = 10) {
        // Alle zehn Sekunden merkt sich die App die Stelle, und darauf dürfen die Seiten antworten. Hier geht es nur um die laufende Zeit: Das Merken wartet so lange.
        ui.runOnUiThread { PlaybackController::class.java.getDeclaredField("lastSaved").apply { isAccessible = true }.setLong(graph.player, android.os.SystemClock.elapsedRealtime() + 3_600_000) }
        ui.mainClock.autoAdvance = false
        repeat(3) { ui.mainClock.advanceTimeByFrame() }
        built.clear(); Rebuilds.heard = { built.merge(it, 1, Int::plus) }
        repeat(times) {
            val before = built.values.sum()
            ui.runOnUiThread { state.value = state.value.let { it.copy(positionMs = it.positionMs + 500) } }; repeat(2) { ui.mainClock.advanceTimeByFrame() }
            // Auf einem vollen Rechner kommt ein Schritt später an und fiele sonst mit dem nächsten zusammen.
            var more = 0; while (built.values.sum() == before && more++ < 10) { Thread.sleep(20); ui.mainClock.advanceTimeByFrame() }
        }
        Rebuilds.heard = null
        ui.mainClock.autoAdvance = true
    }
    /** Wartet, bis die Seiten von selbst zur Ruhe kommen. Vorschläge rechnen auf einem echten Faden: Die gestellte Uhr allein liess ihnen keine Zeit, und ihr Ergebnis fiel mitten in die Messung. */
    private fun settle() = until {
        built.clear(); Rebuilds.heard = { built.merge(it, 1, Int::plus) }
        repeat(5) { android.os.SystemClock.sleep(100); Thread.sleep(100); ui.waitForIdle() }
        built.isEmpty()
    }
    @After fun quiet() { Rebuilds.heard = null }

    @Test fun filmMovesOnlyItsTime() {
        login()
        ui.runOnUiThread { graph.player.expanded.value = true; state.value = PlayState(Playable.Film(library.movieById.getValue(1)), Status.PLAYING, positionMs = 60_000, durationMs = 600_000) }
        waitFor("1:00")
        tick()
        assertEquals("Neu aufgebaut: $built", setOf("Zeit"), built.keys)
        assertEquals(10, built["Zeit"])
        waitFor("1:05"); waitFor("−8:55")
    }

    @Test fun liveTvIsQuiet() {
        login(); tap("Live-TV"); ui.waitForIdle()
        fun live(n: Int) = PlayState(library.channels[n].let { Playable.Live(it, it.variants[0], library.channels) }, Status.PLAYING)
        ui.runOnUiThread { graph.player.expanded.value = true; state.value = live(0) }
        // Wie unten: Die Senderzeilen holen ihr Programm erst nach einer Viertelsekunde.
        settle()
        tick()
        assertEquals(emptyMap<String, Int>(), built)
        // Ein anderer Sender ist mehr als ein Takt.
        built.clear(); Rebuilds.heard = { built.merge(it, 1, Int::plus) }
        ui.runOnUiThread { state.value = live(1) }
        ui.waitForIdle()
        assertTrue("$built", "Player" in built)
    }

    /** Alle zehn Sekunden merkt sich der Player die Stelle und was geschaut wird. Auch das weckt darunter niemanden, bei der Rückkehr stimmt trotzdem alles. */
    @Test fun rememberingTheSpotIsQuietToo() {
        login()
        fun saved(minute: Long) = graph.user.saveProgress("movie:1", Progress(minute * 60_000, 6_000_000, System.currentTimeMillis()))
        fun quietly(save: () -> Unit) {
            ui.waitForIdle()
            built.clear(); Rebuilds.heard = { built.merge(it, 1, Int::plus) }
            ui.runOnUiThread(save); ui.waitForIdle()
            Rebuilds.heard = null
            assertEquals(emptyMap<String, Int>(), built)
        }
        ui.runOnUiThread { graph.player.expanded.value = true; state.value = PlayState(Playable.Film(library.movieById.getValue(1)), Status.PLAYING, positionMs = 720_000, durationMs = 6_000_000) }
        waitFor("12:00")
        for (minute in 10L..12L) quietly { saved(minute) }
        ui.runOnUiThread { graph.player.collapse() }
        waitFor("noch 1 Std. 28 Min.")

        tap("Live-TV"); ui.waitForIdle()
        ui.runOnUiThread { graph.player.expanded.value = true; state.value = library.channels[0].let { PlayState(Playable.Live(it, it.variants[0], library.channels), Status.PLAYING) } }
        // Die Senderzeilen holen ihr Programm erst nach einer Viertelsekunde. Kommt es während der Messung, hat das nichts mit dem Merken zu tun.
        settle()
        for (seconds in 180..200 step 10) quietly { graph.user.addView(ChannelView(library.channels[0].key, 1_000, seconds)) }
    }

    @Test fun castingMovesOnlyTheBar() {
        login()
        ui.runOnUiThread { cast.connect(); graph.player.playMovie(library.movieById.getValue(1)); cast.state.value = CastState(Status.PLAYING, 60_000, 600_000) }
        waitFor("Läuft auf"); waitFor("1:00")
        tick()
        assertEquals("$built", setOf("Zeit"), built.keys)
        ui.runOnUiThread { graph.player.collapse() }
        waitFor("Auf Wohnzimmer TV")
        // Nach der Rückkehr rechnet die Startseite ihre Vorschläge einmal neu.
        settle()
        tick()
        assertEquals("Die kleine Leiste geht weiter: $built", mapOf("Zeit" to 10), built)
    }

    @Test fun listStaysWhereItWasUnderThePlayer() {
        login()
        val list = ui.onAllNodes(hasScrollToIndexAction()).onFirst()
        list.performScrollToIndex(2); ui.waitForIdle()
        fun top() = ui.onAllNodesWithText("Neue Filme").onFirst().getUnclippedBoundsInRoot().top
        val before = top()
        ui.runOnUiThread { cast.connect(); graph.player.playMovie(library.movieById.getValue(1)); cast.state.value = CastState(Status.PLAYING, 60_000, 600_000) }
        waitFor("Läuft auf")
        // Weder gezeichnet noch vorgelesen, solange der Player darüber liegt
        for (text in listOf("Neue Filme", "Suche", "Auf Wohnzimmer TV")) ui.onAllNodesWithText(text).fetchSemanticsNodes().let { all ->
            assertTrue(text, all.isNotEmpty() && all.none { it.layoutInfo.isPlaced && it.touchBoundsInRoot.height > 0 && it.boundsInWindow.height > 0 })
        }
        ui.runOnUiThread { graph.player.collapse() }
        waitFor("Auf Wohnzimmer TV")
        assertEquals(before, top())
        ui.onAllNodes(hasContentDescription("Beenden")).assertCountEquals(1)
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class SpinnerTest {
    @get:Rule val ui = createComposeRule(UiThread())

    @Test fun restsWhileCovered() {
        ui.mainClock.autoAdvance = false
        ui.setContent { Column {
            Spinner(Modifier.testTag("frei"))
            CompositionLocalProvider(LocalCovered provides true) { Spinner(Modifier.testTag("verdeckt")); LoadingLine() }
        } }
        ui.mainClock.advanceTimeByFrame()
        ui.onAllNodes(SemanticsMatcher.expectValue(SemanticsProperties.ProgressBarRangeInfo, ProgressBarRangeInfo.Indeterminate)).assertCountEquals(1)
        val free = ui.onNodeWithTag("frei").getUnclippedBoundsInRoot(); val covered = ui.onNodeWithTag("verdeckt").getUnclippedBoundsInRoot()
        assertEquals(free.bottom - free.top, covered.bottom - covered.top); assertEquals(free.right - free.left, covered.right - covered.left)
    }
}
