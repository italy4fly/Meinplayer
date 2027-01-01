package app.meinplayer.inselretter

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import app.meinplayer.spiel.Baker
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import kotlin.math.abs

/** Neben der Kamera eines Handys bleibt ein Streifen frei. Er sieht aus wie das Bild daneben, auch im Menü und in der Nacht. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w851dp-h393dp-land-mdpi")
class NotchTest {
    @get:Rule val ui = createComposeRule()
    private lateinit var view: android.view.View
    @Before fun sync() { Baker.direct = true }
    @After fun back() { Baker.direct = false }

    private fun show(page: Page): Play {
        ui.mainClock.autoAdvance = false; val play = Play(FakeShelf(FULL), FakeEars(), false, resume = page.name)
        ui.setContent { view = LocalView.current; Box(Modifier.fillMaxSize().background(Color.Magenta).padding(start = 48.dp, end = 48.dp)) { Islands(play, false) } }; go(play, 30); return play
    }
    private fun go(play: Play, ticks: Int) { ui.runOnUiThread { repeat(ticks) { play.step() } }; ui.mainClock.advanceTimeBy(96) }
    /** Oben und unten am linken Rand, dort steht nie ein Knopf. */
    private fun same(what: String) {
        val b = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888); ui.runOnUiThread { view.draw(Canvas(b)) }
        File(System.getProperty("bilder")!!).mkdirs(); File(System.getProperty("bilder"), "kamera-$what.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
        for (y in listOf(3, b.height - 4)) { val out = b.getPixel(24, y); val inside = b.getPixel(49, y); val far = (0..16 step 8).maxOf { abs((out shr it and 255) - (inside shr it and 255)) }
            assertTrue("$what, Höhe $y: neben der Kamera ${Integer.toHexString(out)}, daneben im Bild ${Integer.toHexString(inside)}", far <= 30) }
        for (x in listOf(2, 46, b.width - 46, b.width - 2)) for (y in 0 until b.height step 9) assertTrue("$what: Punkt $x/$y gehört zu nichts", b.getPixel(x, y) != 0xFFFF00FF.toInt())
    }

    @Test fun hello() { val p = show(Page.HELLO); same("hallo"); ui.runOnUiThread { p.back() }; go(p, 600); same("nacht") }
    @Test fun menu() { val p = show(Page.HOME); same("daheim"); ui.runOnUiThread { p.back() }; go(p, 30); assertTrue(p.menu); same("menue") }
    /** Jede Gegend hat ihr eigenes Meer. */
    @Test fun everySea() { val p = show(Page.CHART); repeat(5) { same("karte-$it"); ui.runOnUiThread { p.tap(Id(Btn.NEXT)) }; go(p, 60) } }
}
