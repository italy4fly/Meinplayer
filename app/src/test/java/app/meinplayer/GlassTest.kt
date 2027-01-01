package app.meinplayer

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import app.meinplayer.ui.COVER_REACH
import app.meinplayer.ui.Colors
import app.meinplayer.ui.ForChild
import app.meinplayer.ui.GlassSwitch
import app.meinplayer.ui.HighlightWhite
import app.meinplayer.ui.MeinPlayerTheme
import app.meinplayer.ui.Warm
import app.meinplayer.ui.coverLight
import app.meinplayer.ui.ground
import app.meinplayer.ui.painted
import app.meinplayer.ui.pane
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.math.abs

/** Grund, Glas und Schalter: genug Kontrast, eine Farbe für alle Seiten, und gemalt wird nur, wenn es nötig ist. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w393dp-h852dp-420dpi")
class GlassTest {
    @get:Rule val ui = createComposeRule()

    private var page by mutableStateOf<(@Composable () -> Unit)?>(null)
    private fun render(name: String, child: Boolean = false, content: @Composable () -> Unit): Bitmap {
        val first = page == null; page = { MeinPlayerTheme { ForChild(child, content) } }
        if (first) ui.setContent { page?.invoke() }
        ui.waitForIdle(); val path = "${System.getProperty("bilder")}/37-$name.png"; ui.onRoot().captureRoboImage(path)
        return BitmapFactory.decodeFile(path)
    }
    private operator fun Bitmap.get(x: Float, y: Float) = Color(getPixel((x * (width - 1)).toInt(), (y * (height - 1)).toInt()))
    private fun contrast(a: Color, b: Color): Float { val x = a.luminance(); val y = b.luminance(); return (maxOf(x, y) + 0.05f) / (minOf(x, y) + 0.05f) }

    /** Ausgeschaltet heisst nicht unsichtbar: Die Kante zeigt die Form, der Griff die Stellung. */
    @Test fun switchedOffStaysVisible() {
        for (child in listOf(false, true)) for (light in listOf(false, true)) {
            val image = render("schalter-aus", child) {
                // Oben rechts ist das Glas am hellsten.
                Box(Modifier.fillMaxSize().ground(), Alignment.TopEnd) { Box(Modifier.size(200.dp, 100.dp).then(if (light) Modifier.background(HighlightWhite) else Modifier.pane(RoundedCornerShape(22.dp))), Alignment.Center) { GlassSwitch(false, null, light = light) } }
            }
            val dp = image.width / 393f; val cx = image.width - 100 * dp; val y = (50 * dp).toInt(); val left = (cx - 27 * dp).toInt()
            val outside = Color(image.getPixel(left - (6 * dp).toInt(), y)); val edge = (left - 2..left + 4).map { Color(image.getPixel(it, y)) }.maxBy { contrast(it, outside) }
            assertTrue("Kante $edge auf $outside", contrast(edge, outside) >= 3f)
            val thumb = Color(image.getPixel((cx - 11 * dp).toInt(), y)); val rail = Color(image.getPixel((cx + 12 * dp).toInt(), y))
            assertTrue("Griff $thumb auf $rail", contrast(thumb, rail) >= 3f)
        }
    }

    /** Auf dem hellsten Stück Glas und mit dem hellsten Cover dahinter. */
    @Test fun wordsOnGlassStayReadable() {
        val cover = mutableStateOf(Color(0xFF4A5A4A).copy(alpha = 0.34f))
        for (child in listOf(false, true)) for (small in listOf(false, true)) {
            val image = render("glas", child) { Box(Modifier.fillMaxSize().ground().coverLight(cover), Alignment.TopEnd) { Box(Modifier.padding(12.dp).size(320.dp, 400.dp).pane(RoundedCornerShape(22.dp), small = small)) } }
            val brightest = (1..9).flatMap { x -> (1..9).map { y -> image[0.2f + x * 0.07f, 0.02f + y * 0.045f] } }.maxBy { it.luminance() }
            for (text in listOf(Colors.onSurface, Colors.onSurfaceVariant, Colors.onPrimaryContainer)) assertTrue("$text auf $brightest", contrast(text, brightest) >= 4.5f)
        }
    }

    /** Im Kinderbereich sind auch Karten und Dialoge warm, und jede Schrift bleibt darauf lesbar. */
    @Test fun surfacesForChildrenAreWarm() {
        for (c in listOf(Colors, Warm)) for (ground in listOf(c.surfaceContainerLow, c.surfaceContainer, c.surfaceContainerHigh, c.surfaceContainerHighest)) {
            assertTrue("$ground", if (c === Warm) ground.red > ground.blue else ground.blue > ground.red)
            for (text in listOf(c.onSurface, c.onSurfaceVariant, c.primary)) assertTrue("$text auf $ground", contrast(text, ground) >= 4.5f || c === Colors && text == c.primary && contrast(text, ground) >= 3f)
        }
    }

    /** Ein grünes oder rotes Cover färbt nur den oberen Teil. Darunter ist jede Seite gleich. */
    @Test fun everyPageStandsOnTheSameGround() {
        val plain = render("grund") { Box(Modifier.fillMaxSize().ground()) }
        val green = mutableStateOf(Color(0xFF2E5E3A).copy(alpha = 0.34f))
        val film = render("grund-film") { Box(Modifier.fillMaxSize().ground().coverLight(green)) }
        assertTrue(plain[0.5f, 0.02f] != film[0.5f, 0.02f])
        for (x in listOf(0f, 0.5f, 1f)) for (y in listOf(COVER_REACH + 0.01f, 0.6f, 0.9f)) assertEquals("$x $y", plain[x, y], film[x, y])
        // Blau bei den Grossen, warm bei den Kindern, und nirgends eine harte Stelle.
        for (at in listOf(1f to 0.12f, 0f to 0.86f)) plain[at.first, at.second].let { assertTrue("$it", it.blue > it.red) }
        val kid = render("grund-kind", child = true) { Box(Modifier.fillMaxSize().ground()) }
        for (at in listOf(1f to 0.12f, 0f to 0.86f)) kid[at.first, at.second].let { assertTrue("$it", it.red > it.blue) }
        for (image in listOf(plain, kid)) for (x in listOf(0, image.width / 2, image.width - 1)) for (y in 1 until image.height) {
            val a = Color(image.getPixel(x, y - 1)); val b = Color(image.getPixel(x, y))
            assertTrue("$x $y", abs(a.red - b.red) + abs(a.green - b.green) + abs(a.blue - b.blue) < 0.03f)
        }
    }

    /** Die Kante des Glases gehört zur Form, auch wenn jemand sie mit anderem Grund verwendet. */
    @Test fun ownBaseIsDense() {
        val image = render("glas-deckend") { Box(Modifier.fillMaxSize().background(Color.White)) { Box(Modifier.fillMaxSize().pane(RoundedCornerShape(1.dp), base = Color(0xFF181B23))) } }
        assertTrue(contrast(Color.White, image[0.5f, 0.5f]) > 10f); assertTrue(Color(0x1AA9C1DC).compositeOver(Color(0xFF181B23)).luminance() > image[0.5f, 0.5f].luminance())
    }

    @Test fun paintsOncePerSize() {
        var turn by mutableIntStateOf(0); var size by mutableStateOf(40.dp)
        built = 0
        ui.setContent { Box(Modifier.padding(turn.dp).size(size).painted("Probe") { built++; onDrawBehind { } }) }
        ui.waitForIdle(); ui.onRoot().captureRoboImage("${System.getProperty("bilder")}/37-einmal.png"); assertEquals(1, built)
        repeat(5) { ui.runOnIdle { turn++ }; ui.waitForIdle() }
        ui.onRoot().captureRoboImage("${System.getProperty("bilder")}/37-einmal.png"); assertEquals("Neu zusammengestellt heisst nicht neu gemalt", 1, built)
        ui.runOnIdle { size = 60.dp }; ui.waitForIdle(); ui.onRoot().captureRoboImage("${System.getProperty("bilder")}/37-einmal.png"); assertEquals(2, built)
    }
    private companion object { var built = 0 }
}
