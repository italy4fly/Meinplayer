package app.meinplayer.inselretter

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import app.meinplayer.spiel.Baker
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Beim Drehen, Teilen und Klappen misst Android ein Fenster manchmal einen Augenblick lang ganz ohne Breite oder Höhe. Kein Spiel darf daran abstürzen, und danach ist alles wie vorher. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w960dp-h600dp-land-213dpi")
class TinyWindowTest {
    @get:Rule val ui = createComposeRule()
    private var play by mutableStateOf<Play?>(null); private var size by mutableStateOf(FULL_SIZE); private lateinit var view: android.view.View
    @Before fun sync() { Baker.direct = true }
    @After fun back() { Baker.direct = false }

    private fun tick(ms: Long = 48) { ui.mainClock.advanceTimeBy(ms); shadowOf(android.os.Looper.getMainLooper()).idle(); ui.waitForIdle() }
    /** Ein wirklich gezeichnetes Bild, denn manches rechnet erst beim Zeichnen. */
    private fun frame() = ui.runOnUiThread { view.draw(Canvas(Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888))) }
    private fun to(w: Int, h: Int) { size = w to h; tick(); frame(); tick() }

    private fun every(tv: Boolean) {
        ui.mainClock.autoAdvance = false; ui.setContent { view = LocalView.current; Box(Modifier.size(960.dp, 600.dp)) { Box(Modifier.size(size.first.dp, size.second.dp)) { play?.let { key(it) { Islands(it, tv) } } } } }
        for (page in Page.entries) {
            val p = Play(FakeShelf(FULL.run { copy(desk = desk.copy(page = page)) }), FakeEars(), false, tv = tv, resume = page.name); ui.runOnUiThread { play = p }; to(960, 600); val at = p.place
            for ((w, h) in TINY) { try { to(w, h) } catch (e: Throwable) { throw AssertionError("$page im Fenster $w x $h: $e", e) }; if ((w + h) % 2 == 0) to(960, 600) }
            to(960, 600); tick(400); frame(); tick(); assertEquals("$page", at, p.place); ui.onNode(isRoot()).captureRoboImage("${System.getProperty("bilder")}/winzig-${if (tv) "tv" else "tablet"}-${page.name.lowercase()}.png")
        }
    }
    @Test fun finger() = every(false)
    @Test fun remote() = every(true)

    private companion object {
        val FULL_SIZE = 960 to 600
        /** Breite und Höhe in dp: nichts, ein Strich, wenige Punkte, und was gerade noch kein Fenster ist. */
        val TINY = listOf(0 to 0, 960 to 0, 0 to 600, 1 to 1, 960 to 1, 1 to 600, 3 to 2, 960 to 20, 20 to 600, 60 to 60, 960 to 96, 960 to 117, 960 to 124, 960 to 150, 120 to 600, 200 to 160, 220 to 220)
    }
}
