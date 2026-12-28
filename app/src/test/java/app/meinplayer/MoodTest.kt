package app.meinplayer

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import app.meinplayer.ui.behindGlass
import app.meinplayer.ui.glass
import app.meinplayer.ui.MeinPlayerTheme
import app.meinplayer.ui.rememberBackdrop
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.dp
import app.meinplayer.data.Look
import app.meinplayer.ui.Face
import app.meinplayer.ui.moodOf
import app.meinplayer.ui.profileColor
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w600dp-h700dp-320dpi", application = android.app.Application::class)
class MoodTest {
    private fun picture(vararg parts: Pair<Long, Int>) = parts.flatMap { (c, n) -> List(n) { c.toInt() } }.toIntArray()

    @Test fun whiteTextStaysReadableOnEveryColor() {
        for (hue in 0 until 360 step 5) for (v in listOf(0.3f, 0.6f, 1f)) {
            val c = android.graphics.Color.HSVToColor(floatArrayOf(hue.toFloat(), 0.9f, v))
            val mood = moodOf(IntArray(100) { c })!!
            assertTrue("$hue", 1.05f / (mood.top.luminance() + 0.05f) > 7f)
            assertTrue(mood.bottom.luminance() < mood.top.luminance())
        }
    }

    @Test fun strongestColorWinsOverBlackWhiteAndGrey() {
        val mood = moodOf(picture(0xFF050505 to 500, 0xFFFFFFFF to 200, 0xFF808080 to 100, 0xFFCC2233 to 80, 0xFF2244CC to 60))!!
        assertTrue(mood.top.red > mood.top.blue * 1.5f)
        assertTrue("Der Schatten nimmt die zweite Farbe", mood.bottom.blue > mood.bottom.red)
    }

    @Test fun colorlessPictures() {
        assertNull("Ein weißes Logo auf durchsichtigem Grund sagt nichts aus", moodOf(picture(0x00000000L to 700, 0xFFFFFFFF to 300)))
        assertNull(moodOf(picture(0x00000000L to 700)))
        val film = moodOf(picture(0xFF303030 to 500, 0xFFC0C0C0 to 500))!!
        assertTrue("Schwarz-Weiß bleibt ruhig", film.top.blue - film.top.red < 0.12f)
    }

    /** Unter der Leiste läuft alles durch, auch weiße Plakate. Die Beschriftung darauf ist weiß. */
    @Test fun whiteTextStaysReadableOnGlass() {
        val path = "${System.getProperty("bilder")}/36-glas.png"
        for (light in listOf(Color.Transparent, Color(0xFF803010))) {
            captureRoboImage(path) { MeinPlayerTheme {
                val behind = rememberBackdrop()
                Box(Modifier.size(300.dp, 120.dp)) {
                    Row(Modifier.fillMaxSize().behindGlass(behind)) { for (c in listOf(Color.White, Color.Yellow, Color.Cyan)) Box(Modifier.weight(1f).fillMaxHeight().background(c)) }
                    Box(Modifier.padding(20.dp).fillMaxWidth().height(64.dp).glass(behind, light, 32.dp))
                }
            } }
            val picture = android.graphics.BitmapFactory.decodeFile(path)
            for (x in listOf(0.2f, 0.5f, 0.8f)) {
                val c = Color(picture.getPixel((picture.width * x).toInt(), picture.height * 52 / 120))
                assertTrue("$x $c", 1.05f / (c.luminance() + 0.05f) > 4.5f)
            }
        }
    }

    @Test fun faces() = captureRoboImage("${System.getProperty("bilder")}/35-gesichter.png") {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            val looks = List(8) { Look(hair = it, skin = it % 6, hairColor = it % 7, face = it % 4) } + List(5) { Look(hair = it + 1, skin = (it + 3) % 6, hairColor = it + 1, extra = it + 1, face = it % 4) } +
                listOf(Look(hair = 6, hairColor = 3, extra = 4), Look(hair = 7, extra = 2, skin = 5), Look(hair = 2, extra = 3, hairColor = 4)) + List(5) { Look(figure = it + 1) } + List(5) { Look(figure = it + 1, extra = it % 4 + 1, face = it % 3 + 1) } + List(6) { Look(figure = it, extra = 4, face = 1) }
            looks.chunked(6).forEachIndexed { r, row -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { row.forEachIndexed { i, l -> Face(l, profileColor(r + i), Modifier.size(90.dp)) } } }
        }
    }
}
