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
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.WindowState
import app.meinplayer.data.Sync
import app.meinplayer.data.UserStore
import app.meinplayer.playback.Status
import app.meinplayer.ui.MeinPlayerTheme
import app.meinplayer.ui.NavViewModel
import app.meinplayer.ui.Root
import app.meinplayer.ui.Shell
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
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
        server.others["bert"] = "bertgeheim"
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
        press("Einstellungen"); waitFor("Dieses Gerät abmelden"); shot("9_einstellungen")
        ui.onAllNodesWithText("Anbieterzugänge").onFirst().performScrollTo().performClick(); waitFor("Zugang hinzufügen"); shot("9a_zugaenge")
        tap("Zugang hinzufügen"); waitFor("Vor dem Speichern"); shot("9b_neu")
        ui.onAllNodes(hasSetTextAction()).onFirst().performTextInput("Benutzername: bert\nPasswort: bertgeheim\nServer: ${server.address}")
        ui.onNodeWithText("Hinzufügen").performClick()
        waitFor("Zugang 2"); waitFor("Frei"); shot("9c_zwei")
        assertEquals(0, ui.onAllNodesWithText("geheim", substring = true).fetchSemanticsNodes().size)
        press("Beenden")
        ui.waitUntil(5_000) { graph.player.state.value.item == null }
        press("Profil wechseln"); ui.waitForIdle()
        assertEquals(null, engine.url)
    }

    @Test fun `mit dem Handy verbinden`() {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val phone = UserStore(folder.newFolder("handy"), scope)
        phone.editProfile(phone.active.id) { it.copy(name = "Stefan") }
        phone.addProfile("Alex", 1, child = false)
        phone.toggleFavorite("movie:1")
        val there = Sync(folder.newFolder("handy2"), phone, scope, "Handy (Pixel 9)", canHost = true, port = 18_950)
        there.start(); there.host()
        ui.runOnUiThread { graph = Graph(folder.newFolder("pc"), engine, emptyList(), syncPort = 18_950) }
        ui.setContent { CompositionLocalProvider(LocalGraph provides graph) { MeinPlayerTheme { Root(Shell(WindowState(size = DpSize(1280.dp, 800.dp))), nav) } } }
        waitFor("Willkommen")
        ui.onAllNodes(hasSetTextAction()).onFirst().performTextInput("Benutzername: anna\nPasswort: geheim\nServer: ${server.address}")
        ui.onNodeWithText("Anmelden").performClick()
        ui.waitUntil(15_000) { graph.repository.library.value?.isEmpty == false }
        press("Einstellungen"); waitFor("Geräte abgleichen"); tap("Geräte abgleichen")
        waitFor("Ein Profil, alle Geräte"); shot("10_abgleich")
        assertEquals("Der PC zeigt keinen Code", 0, ui.onAllNodesWithText("Code auf diesem Gerät zeigen").fetchSemanticsNodes().size)
        tap("Code eingeben"); waitFor("Sechs Ziffern")
        ui.onAllNodes(hasSetTextAction()).onLast().performTextInput(if (there.code.value == "111111") "222222" else "111111")
        tap("Verbinden"); waitFor("stimmt nicht")
        ui.onAllNodes(hasSetTextAction()).onLast().performTextReplacement(there.code.value!!); shotLast("11_code")
        tap("Verbinden"); waitFor("Wer ist „Ich“?"); shotLast("12_wer")
        tap("Stefan"); waitFor("Ab jetzt geht das von selbst"); shotLast("13_verbunden")
        tap("Fertig"); waitFor("Handy (Pixel 9)"); shot("14_geraete")
        ui.waitUntil(5_000) { "movie:1" in graph.user.data.value.favorites }
        assertEquals(setOf("Stefan", "Alex"), graph.user.family.value.profiles.map { it.name }.toSet())
        tap("Jetzt abgleichen"); waitFor("Abgeglichen mit Handy")
        tap("Abgleich beenden"); tap("Beenden"); waitFor("Ein Profil, alle Geräte")
        assertEquals(false, graph.sync.linked)
        there.stop()
    }

    private fun shotLast(name: String) = File("build/bilder").run {
        mkdirs()
        resolve("$name.png").writeBytes(Image.makeFromBitmap(ui.onAllNodes(isRoot()).onLast().captureToImage().asSkiaBitmap()).encodeToData(EncodedImageFormat.PNG)!!.bytes)
    }
}
