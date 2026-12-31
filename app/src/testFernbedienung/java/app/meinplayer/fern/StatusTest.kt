package app.meinplayer.fern

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.text.TextLayoutResult
import androidx.lifecycle.ViewModelProvider
import app.meinplayer.AppRobot
import app.meinplayer.data.Tv
import app.meinplayer.playback.CastState
import app.meinplayer.playback.PlayState
import app.meinplayer.playback.Playable
import app.meinplayer.playback.PlaybackController
import app.meinplayer.playback.Status
import app.meinplayer.ui.ASK_TITLE
import app.meinplayer.ui.NavViewModel
import app.meinplayer.ui.Screen
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.robolectric.annotation.Config

/** Die Zeile oben in der Anzeige der Fernbedienung: Was zu tun ist, muss immer ganz zu lesen sein. */
@Config(sdk = [33], qualifiers = "w393dp-h781dp-440dpi")
class StatusTest : AppRobot() {
    override val remote = true
    private val tv = Tv("id-1", "Der grosse Fernseher im Wohnzimmer", "Chromecast")
    private val library get() = graph.repository.library.value!!

    private fun begin() {
        enterCredentials(); waitFor("Welcher Fernseher?")
        ui.runOnUiThread { cast.found.value = listOf(tv) }; waitFor("Chromecast"); tap(tv.name); waitFor("Kein Samsung-Fernseher gefunden")
        ui.onNodeWithText("Später").performScrollTo().performClick(); waitFor("Immer gleich da")
        ui.onNodeWithText("Später").performScrollTo().performClick(); waitFor("schaltet Das Erste ein")
    }
    private fun live(): Playable.Live { val c = library.channels.first { it.variants.size > 1 }; return Playable.Live(c, c.variants.first(), library.channels) }
    @Suppress("UNCHECKED_CAST")
    private fun set(s: PlayState) { ui.runOnUiThread { (PlaybackController::class.java.getDeclaredField("_state").apply { isAccessible = true }.get(graph.player) as MutableStateFlow<PlayState>).value = s }; ui.waitForIdle() }

    /** Nichts davon ist mit Punkten abgekürzt oder ragt aus der Anzeige. */
    private fun whole(text: String) {
        waitFor(text); ui.waitForIdle(); val node = ui.onAllNodes(hasText(text)).onFirst()
        val out = ArrayList<TextLayoutResult>(); ui.runOnUiThread { node.fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action!!(out) }
        val t = out.single(); assertFalse("$text ist abgeschnitten", (0 until t.lineCount).any(t::isLineEllipsized) || t.hasVisualOverflow); assertTrue("${t.lineCount} Zeilen", t.lineCount <= 2)
    }
    private fun quiet(name: String) {
        cast.volume = 0.02f; ui.runOnUiThread { cast.connect(name = tv.name) }; set(PlayState(live(), Status.PLAYING, device = tv.name)); ui.runOnUiThread { cast.state.value = CastState(Status.PLAYING) }
        ui.mainClock.advanceTimeBy(5_000); whole("Fast stumm: Drück „Lauter“"); shot("G-$name-stumm")
        ui.runOnUiThread { cast.device.value = null }; set(PlayState(live(), Status.PAUSED)); whole("▶ macht weiter. Nicht verbunden."); shot("G-$name-getrennt")
    }

    @Test fun whatToDoComesFirst() { begin(); quiet("fern") }
    @Test @Config(sdk = [33], qualifiers = "w360dp-h560dp-420dpi", fontScale = 1.3f) fun alsoOnASmallScreenWithLargeText() { begin(); quiet("fern-klein") }
    @Test @Config(sdk = [33], qualifiers = "w360dp-h740dp-420dpi", fontScale = 2f) fun alsoWithTheLargestText() { begin(); quiet("fern-gross") }

    @Test fun hintsAndErrorsAreReadOut() {
        begin(); set(PlayState(live(), Status.ERROR, error = "Der Fernseher antwortet nicht.")); waitFor("antwortet nicht")
        assertNotNull(ui.onNodeWithText("Der Fernseher antwortet nicht.").fetchSemanticsNode().config.getOrNull(SemanticsProperties.LiveRegion))
        ui.onAllNodes(androidx.compose.ui.test.hasContentDescription("Lauter")).onFirst().performClick(); waitFor("Die Lautstärke geht")
        assertNotNull(ui.onNodeWithText("Die Lautstärke geht", substring = true).fetchSemanticsNode().config.getOrNull(SemanticsProperties.LiveRegion))
    }

    /** Die Fernbedienung soll sofort da sein, und Filmgenres kennt sie keine. */
    @Test fun neverAsksWhoIsThere() {
        begin(); ui.runOnUiThread { graph.user.addProfile("Alex", 2, false); ViewModelProvider(ui.activity)[NavViewModel::class.java].open(Screen.Settings) }; waitFor("Geräte abgleichen")
        assertEquals(0, ui.onAllNodesWithText(ASK_TITLE).fetchSemanticsNodes(false).size); assertEquals(0, ui.onAllNodesWithText("Filmgenres").fetchSemanticsNodes(false).size)
        val asks = app.meinplayer.ui.WhoAsks(); ui.runOnUiThread { graph.user.askWho(true); asks.opened(graph) }; assertFalse(asks.open)
    }
}
