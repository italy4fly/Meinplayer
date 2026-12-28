package app.meinplayer

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.WindowState
import app.meinplayer.playback.Status
import app.meinplayer.ui.MeinPlayerTheme
import app.meinplayer.ui.NavViewModel
import app.meinplayer.ui.Root
import app.meinplayer.ui.Shell
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/** Bedient die echten Seiten. Bilder: pc/build/bilder */
@OptIn(ExperimentalTestApi::class)
class UiTest {
    @get:Rule(order = 0) val folder = TemporaryFolder()
    @get:Rule(order = 1) val ui = createComposeRule()
    private val server = DemoServer()
    private val engine = FakeEngine()
    private lateinit var graph: Graph
    private val nav = NavViewModel()

    @After fun close() { ui.runOnUiThread { graph.player.stop() }; server.http.close() }

    private fun shot(name: String) = File("build/bilder").run {
        mkdirs()
        resolve("$name.png").writeBytes(Image.makeFromBitmap(ui.onAllNodes(isRoot()).onFirst().captureToImage().asSkiaBitmap()).encodeToData(EncodedImageFormat.PNG)!!.bytes)
    }
    private fun waitFor(text: String) = ui.waitUntil(10_000) { ui.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty() }
    private fun tap(text: String) = ui.onAllNodesWithText(text).onFirst().performClick()
    private fun press(label: String) = ui.onAllNodesWithContentDescription(label).onFirst().performClick()

    @Test fun `anmelden, stoebern, schauen`() {
        ui.runOnUiThread { graph = Graph(folder.root, engine, emptyList()) }
        val shell = Shell(WindowState(size = DpSize(1280.dp, 800.dp)))
        ui.setContent { CompositionLocalProvider(LocalGraph provides graph) { MeinPlayerTheme { Root(shell, nav) } } }
        waitFor("Willkommen")
        ui.onAllNodes(hasSetTextAction()).onFirst().performTextInput("Xtream Codes Zugriff\n\nBenutzername: anna\nPasswort: geheim\nServer: ${server.address}")
        ui.onNodeWithText("Anmelden").performClick()
        ui.waitUntil(15_000) { graph.repository.library.value?.isEmpty == false }
        waitFor("Jetzt im Fernsehen"); shot("1_start")
        press("Live-TV"); waitFor("Tatort"); shot("2_live")
        press("ZDF einschalten")
        ui.waitUntil(5_000) { graph.player.state.value.status == Status.PLAYING }
        shot("3_player")
        ui.runOnUiThread { shell.channels = true }
        waitFor("Sender"); shot("4_senderliste")
        ui.runOnUiThread { shell.channels = false; graph.player.expanded.value = false }
        press("Filme"); waitFor("Das Boot"); shot("5_filme")
        tap("Das Boot"); waitFor("Abspielen"); shot("6_film")
        press("Serien"); waitFor("Dark"); tap("Dark"); waitFor("Staffel 2"); shot("7_serie")
        press("Suche"); ui.waitForIdle(); ui.onNode(hasSetTextAction()).performTextInput("lenin"); waitFor("Good Bye"); shot("8_suche")
        press("Einstellungen"); waitFor("Abmelden"); shot("9_einstellungen")
        press("Beenden")
        ui.waitUntil(5_000) { graph.player.state.value.item == null }
        press("Profil wechseln"); ui.waitForIdle()
        assertEquals(null, engine.url)
    }
}
