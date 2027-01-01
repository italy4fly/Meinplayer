package app.meinplayer.klotzhafen

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.unit.dp
import app.meinplayer.spiel.Baker
import app.meinplayer.spiel.LocalRadio
import app.meinplayer.spiel.RadioCorner
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Im geteilten Bildschirm stehen die Tafeln des Menüs in zwei Reihen. Das Radio unten links verdeckt keine davon. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w960dp-h600dp-land-mdpi")
class SplitMenuTest {
    @get:Rule val ui = createComposeRule()
    @Before fun sync() { Baker.direct = true }
    @After fun back() { Baker.direct = false }

    @Test fun theRadioCoversNoTile() {
        var size by mutableStateOf(470 to 368); ui.mainClock.autoAdvance = false; val radio = RadioCorner(tv = false, two = true)
        val play = Play(FakeShelf(listOf(VILLAGE)), FakeEars(), calm = false, resume = Phase.BUILD); play.back()
        ui.setContent { CompositionLocalProvider(LocalRadio provides radio) { Box(Modifier.size(size.first.dp, size.second.dp)) { Harbour(play, false) } } }
        for ((w, h) in listOf(470 to 368, 470 to 360, 420 to 400, 520 to 380, 470 to 588, 600 to 400, 393 to 700, 851 to 393)) {
            ui.runOnUiThread { size = w to h }; ui.mainClock.advanceTimeBy(200); ui.onNode(isRoot()).captureRoboImage("${System.getProperty("bilder")}/geteilt-$w-$h.png"); val corner = radio.box(h.toFloat(), false)
            val tiles = listOf("Weiterbauen", "Fertig für heute", "Wellen an", "Neu anfangen").map { it to ui.onNodeWithContentDescription(it).getBoundsInRoot() }
            for ((name, b) in tiles) { assertTrue("$w x $h: „$name“ ragt hinaus: $b", b.left >= 0.dp && b.top >= 0.dp && b.right <= w.dp && b.bottom <= h.dp)
                assertTrue("$w x $h: Das Radio verdeckt „$name“: $b", b.left.value >= corner.right || b.bottom.value <= corner.y) }
            for ((a, one) in tiles) for ((b, two) in tiles) if (a < b) assertTrue("$w x $h: $a liegt auf $b", one.right <= two.left || two.right <= one.left || one.bottom <= two.top || two.bottom <= one.top)
        }
    }
}
