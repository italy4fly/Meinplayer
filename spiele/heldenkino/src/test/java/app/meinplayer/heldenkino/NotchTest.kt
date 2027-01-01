package app.meinplayer.heldenkino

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

/** Neben der Kamera eines Handys bleibt ein Streifen frei. Fährt der Film in ein Bild hinein, darf dort kein Rest vom Blatt und vom Nachbarbild stehen bleiben. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class NotchTest {
    @get:Rule val ui = createComposeRule()
    @Before fun sync() { Baker.direct = true }
    @After fun back() { Baker.direct = false }

    @Test @Config(sdk = [34], qualifiers = "w851dp-h393dp-land-mdpi") fun theFilmStaysInItsPlace() {
        ui.mainClock.autoAdvance = false; val play = Play(FakeShelf(FULL.run { copy(desk = desk.copy(page = Page.POSTER)) }), FakeEars(), false, resume = Page.POSTER.name); lateinit var view: android.view.View
        ui.setContent { view = LocalView.current; Box(Modifier.fillMaxSize().background(Color.Magenta).padding(start = 48.dp, end = 48.dp)) { Cinema(play, false) } }
        ui.runOnUiThread { play.tap(Id(Btn.WATCH)) }; var seen = 0
        while (seen < 200 && (play.page == Page.SHOW || seen == 0)) {
            ui.runOnUiThread { repeat(15) { play.step() } }; ui.mainClock.advanceTimeBy(48); seen++
            val b = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888); ui.runOnUiThread { view.draw(Canvas(b)) }
            for (y in 0 until b.height step 9) for (x in listOf(3, 20, 40, 46, b.width - 46, b.width - 20, b.width - 3)) assertTrue("Blick $seen, Punkt $x/$y: ${Integer.toHexString(b.getPixel(x, y))}", b.getPixel(x, y) == 0xFFFF00FF.toInt())
        }
        assertTrue("Der Film lief $seen Blicke lang", seen > 20)
    }
}
