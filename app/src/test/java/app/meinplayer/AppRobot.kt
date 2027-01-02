package app.meinplayer

import android.os.Looper
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import org.junit.Assert.assertTrue
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.After
import org.junit.Rule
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
abstract class AppRobot {
    protected val server = DemoServer()
    protected val cast = FakeCast()
    protected val links = FakeLinks()
    protected open val remote = false
    protected open val intro = false
    /** Woher das Programm unabhängig vom Anbieter kommt; normalerweise hier von nirgends, nie aus dem echten Netz. */
    protected open val guides: List<app.meinplayer.core.ProgramGuide.Feed> = emptyList()
    @get:Rule(order = 0) val fakes = object : ExternalResource() {
        override fun before() { app.meinplayer.ui.Intro.enabled = intro; Graph.castFactory = { _, _, _ -> cast }; Graph.asRemote = remote; Graph.guideSources = guides; Graph.linksFactory = { _, _ -> links } }
    }
    @get:Rule(order = 1) val ui = createAndroidComposeRule<MainActivity>(UiThread())
    protected val graph get() = ui.activity.graph

    @After fun tearDown() {
        ui.runOnUiThread { graph.player.stop() }
        server.http.close()
    }

    protected fun shot(name: String) = ui.onRoot().captureRoboImage("${System.getProperty("bilder")}/$name.png")
    protected fun waitFor(text: String) = ui.waitUntil(10_000) { ui.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty() }

    /** Robolectric hält die Uhr an; hier läuft sie weiter, damit auch Wartezeiten der App vergehen. */
    protected fun until(condition: () -> Boolean) = ui.waitUntil(20_000) {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(100))
        condition()
    }

    /** Auch zu Dingen, die auf der Startseite noch unter dem Rand liegen. */
    protected fun scrollTo(text: String) = ui.onAllNodes(hasScrollToNodeAction()).onFirst().performScrollToNode(hasText(text))

    protected fun tap(text: String) = ui.onAllNodesWithText(text).onFirst().performClick()

    /** Fenster von unten liegen in einer eigenen Ebene. */
    protected fun sheetShot(name: String) = ui.onAllNodes(androidx.compose.ui.test.isRoot()).onLast().captureRoboImage("${System.getProperty("bilder")}/$name.png")

    /** Ob sich eine Schrift in ihrer wirklichen Farbe auf diesem Grund lesen lässt: mindestens 4,5 zu 1. */
    protected fun legible(text: SemanticsMatcher, ground: Color) {
        val found = mutableListOf<TextLayoutResult>()
        ui.onAllNodes(text and SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult), useUnmergedTree = true).onLast().performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(found) }
        val color = found.single().layoutInput.style.color; val a = color.luminance(); val b = ground.luminance()
        assertTrue("${text.description}: $color auf $ground", (maxOf(a, b) + 0.05f) / (minOf(a, b) + 0.05f) >= 4.5f)
    }
    /** So hell wird Glas auf Glas an seiner hellsten Stelle. */
    protected val brightGlass = Color(0xFF2F3741)

    protected fun typePin(pin: String) = pin.forEach { ui.onAllNodesWithText(it.toString()).onLast().performClick() }

    protected fun login() {
        enterCredentials()
        waitFor("Live-TV")
        ui.waitUntil(10_000) { graph.repository.library.value?.isEmpty == false }
    }

    protected fun enterCredentials() {
        waitFor("Willkommen")
        // Der komplette Text des Anbieters, in ein einziges Feld eingefügt
        ui.onAllNodes(hasSetTextAction()).onFirst()
            .performTextInput("Xtream Codes Zugriff\n\nBenutzername: anna\nPasswort: geheim\nServer: ${server.address}")
        ui.onNodeWithText("Anmelden").performScrollTo().performClick()
    }
}
