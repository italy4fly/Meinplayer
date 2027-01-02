package app.meinplayer.tv

import android.os.Looper
import android.os.SystemClock
import android.view.KeyEvent
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import app.meinplayer.DemoServer
import app.meinplayer.core.Credentials
import app.meinplayer.data.Keys
import app.meinplayer.data.Progress
import app.meinplayer.graph
import com.github.takahirom.roborazzi.captureRoboImage
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Rule
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowDialog
import java.time.Duration

/** Bedient die TV-App ausschliesslich mit Tasten, so wie es die Fernbedienung der Box tut. */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-land-television-xhdpi-notouch-dpad")
abstract class TvRobot {
    protected val server = DemoServer()
    protected open val intro = false
    protected open val guides: List<app.meinplayer.core.ProgramGuide.Feed> get() = emptyList()
    @get:Rule(order = 0) val noNetwork = object : org.junit.rules.ExternalResource() {
        override fun before() { app.meinplayer.ui.Intro.enabled = intro; app.meinplayer.ui.seen = false; app.meinplayer.Graph.guideSources = guides }
    }
    @get:Rule(order = 1) val ui = createAndroidComposeRule<TvActivity>(app.meinplayer.UiThread())
    protected val graph get() = ui.activity.graph

    @After fun tearDown() { ui.runOnUiThread { graph.player.stop() }; server.http.close() }

    // ---- Handgriffe ----

    protected fun send(code: Int, action: Int, repeat: Int = 0) = ui.runOnUiThread {
        val now = SystemClock.uptimeMillis()
        val e = KeyEvent(now, now, action, code, repeat)
        val dialog = ShadowDialog.getLatestDialog()?.takeIf { it.isShowing }
        if (dialog != null) dialog.dispatchKeyEvent(e) else ui.activity.dispatchKeyEvent(e)
    }

    protected fun press(vararg codes: Int) = codes.forEach { send(it, KeyEvent.ACTION_DOWN); send(it, KeyEvent.ACTION_UP); ui.waitForIdle() }
    protected fun up(n: Int = 1) = repeat(n) { press(KeyEvent.KEYCODE_DPAD_UP) }
    protected fun down(n: Int = 1) = repeat(n) { press(KeyEvent.KEYCODE_DPAD_DOWN) }
    protected fun left(n: Int = 1) = repeat(n) { press(KeyEvent.KEYCODE_DPAD_LEFT) }
    protected fun right(n: Int = 1) = repeat(n) { press(KeyEvent.KEYCODE_DPAD_RIGHT) }
    protected fun ok() = press(KeyEvent.KEYCODE_DPAD_CENTER)
    protected fun back() = press(KeyEvent.KEYCODE_BACK)
    protected fun hold(code: Int = KeyEvent.KEYCODE_DPAD_CENTER) {
        send(code, KeyEvent.ACTION_DOWN)
        ui.mainClock.advanceTimeBy(700)
        repeat(5) { send(code, KeyEvent.ACTION_DOWN, it + 1) }
        send(code, KeyEvent.ACTION_UP)
    }
    protected fun type(text: String) = text.forEach { c ->
        press(when (c) { in 'a'..'z' -> KeyEvent.KEYCODE_A + (c - 'a'); in '0'..'9' -> KeyEvent.KEYCODE_0 + (c - '0'); '.' -> KeyEvent.KEYCODE_PERIOD; '/' -> KeyEvent.KEYCODE_SLASH; ' ' -> KeyEvent.KEYCODE_SPACE; else -> error("Taste für $c") })
    }

    /** Robolectric hält die Uhr an; hier läuft sie weiter, damit auch Wartezeiten der App vergehen. */
    protected fun until(what: String, condition: () -> Boolean) = try {
        ui.waitUntil(12_000) { shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(60)); condition() }
    } catch (e: Throwable) { shot("fehler"); throw AssertionError("Nicht eingetreten: $what. Fokus auf: ${focus()}", e) }

    protected fun texts(n: SemanticsNode): String = (n.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty() + n.config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text }).joinToString(" ") + " " + n.children.joinToString(" ") { texts(it) }
    protected fun focus(): String = ui.onAllNodes(isFocused(), useUnmergedTree = true).fetchSemanticsNodes(false).lastOrNull()?.let(::texts)?.trim().orEmpty()
    protected fun focusOn(text: String) = until("Fokus auf „$text“") { text in focus() }
    protected fun see(text: String) = until("„$text“ sichtbar") { ui.onAllNodesWithText(text, substring = true).fetchSemanticsNodes(false).isNotEmpty() }
    protected fun sees(text: String) = ui.onAllNodesWithText(text, substring = true).fetchSemanticsNodes(false).isNotEmpty()
    /** Lässt Bewegungen und Bilder zur Ruhe kommen. */
    protected fun pause(ms: Long = 1_000) { val end = System.nanoTime() + ms * 1_000_000; until("Ruhe") { System.nanoTime() > end } }
    protected fun top(text: String) = ui.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().first().positionInRoot.y
    protected fun shot(name: String) = ui.onAllNodes(isRoot()).onLast().captureRoboImage("build/outputs/roborazzi/tv-$name.png")

    protected fun login(prepare: () -> Unit = {}) {
        see("Willkommen")
        ui.runOnUiThread(prepare)
        runBlocking { graph.repository.login(Credentials(server.address.trimEnd('/'), "anna", "geheim")) }
        until("Katalog geladen") { graph.repository.library.value?.isEmpty == false }
    }

    protected fun history() {
        graph.user.toggleFavorite(Keys.live("zdf")); graph.user.toggleFavorite(Keys.live("daserste")); graph.user.addRecent("rtl")
        graph.user.toggleFavorite(Keys.movie(3))
        graph.user.saveProgress(Keys.movie(2), Progress(3_000_000, 8_000_000, 2))
        graph.user.saveProgress(Keys.episode(101), Progress(3_000_000, 3_060_000, 1, 1, 1, 1, "Geheimnisse", "mkv"))
    }
}
