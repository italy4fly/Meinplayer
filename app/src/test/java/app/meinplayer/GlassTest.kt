package app.meinplayer

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.graphicsLayer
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
import app.meinplayer.ui.STREAK
import app.meinplayer.ui.Warm
import app.meinplayer.ui.coverLight
import app.meinplayer.ui.ground
import app.meinplayer.ui.Fade
import app.meinplayer.ui.kept
import app.meinplayer.ui.painted
import app.meinplayer.ui.pane
import app.meinplayer.ui.pieces
import app.meinplayer.ui.brightLight
import app.meinplayer.ui.rimLight
import app.meinplayer.ui.streakOf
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
    @get:Rule val ui = createComposeRule(UiThread())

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

    /** So malt auch das Gerät: Der Grund entsteht einmal, danach wird er nur noch kopiert. Ein Foto ohne Grafik malt ihn selbst und sieht gleich aus. */
    @Test fun groundIsPaintedOnce() {
        var painted = 0; var moved by mutableIntStateOf(0); var wide by mutableStateOf(300.dp)
        ui.setContent { Box(Modifier.size(wide, 400.dp).painted(Unit) { val picture = kept { painted++; drawRect(Color.Red) }; onDrawBehind { moved; picture() } }) }
        val view = (ui.onRoot().fetchSemanticsNode().root as androidx.compose.ui.node.RootForTest).let { it as android.view.View }
        fun frames(n: Int): Int { painted = 0; repeat(n) { ui.runOnIdle { moved++ }; ui.runOnIdle { val node = android.graphics.RenderNode("Bild"); node.setPosition(0, 0, view.width, view.height); view.draw(node.beginRecording()); node.endRecording() } }; return painted }
        frames(1); assertEquals("In jedem Bild neu gemalt", 0, frames(5))
        // In neuer Grösse einmal neu, und dann bleibt es wieder liegen.
        wide = 200.dp; ui.waitForIdle(); frames(1); assertEquals(0, frames(5))
        val photo = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888); ui.runOnIdle { painted = 0; view.draw(android.graphics.Canvas(photo)) }; assertEquals(1, painted); assertEquals(Color.Red, Color(photo.getPixel(5, 5)))
    }

    /** Die Kante des Glases gehört zur Form, auch wenn jemand sie mit anderem Grund verwendet. */
    @Test fun ownBaseIsDense() {
        val image = render("glas-deckend") { Box(Modifier.fillMaxSize().background(Color.White)) { Box(Modifier.fillMaxSize().pane(RoundedCornerShape(1.dp), base = Color(0xFF181B23))) } }
        assertTrue(contrast(Color.White, image[0.5f, 0.5f]) > 10f); assertTrue(Color(0x1AA9C1DC).compositeOver(Color(0xFF181B23)).luminance() > image[0.5f, 0.5f].luminance())
    }

    /** Der Lichtstreif kommt in Stücken mit höchstens drei Farben, an mehr stirbt der Emulator. Jedes Stück hat eine brauchbare Grösse, bei jeder Breite, und zusammen sind sie lückenlos. */
    @Test fun streakIsMadeOfSimplePieces() {
        for (w in listOf(0f, 0.4f, 1f, 2f, 7.3f, 40f, 411.5f) + (100..4000 step 37).map { it / 1f }) {
            val pieces = pieces(STREAK.map { (at, a) -> at to Color.White.copy(alpha = a) }, 0f, w)
            for (p in pieces) {
                assertTrue("$w", p.stops.size <= 3); for (v in listOf(p.from, p.to, p.start, p.end) + p.stops.flatMap { listOf(it.first, it.second.alpha) }) assertTrue("$w: $v", v.isFinite() && v >= 0f)
                assertTrue("$w: ${p.from} bis ${p.to}", p.from < p.to && p.to <= w + 0.5f && p.start < p.end); assertEquals(0f, p.stops.first().first); assertEquals(1f, p.stops.last().first)
                assertTrue("$w", p.stops.zipWithNext().all { (a, b) -> a.first < b.first })
            }
            for ((a, b) in pieces.zipWithNext()) { assertEquals("$w", a.to, b.from); assertEquals("$w", a.to, kotlin.math.round(a.to)); assertEquals(a.stops.last().second, b.stops.first().second) }
            if (w >= 40f) assertEquals(2, pieces.size)
        }
    }

    /** Und er sieht aus wie in der Vorlage: ein einziger Verlauf mit fünf Farben. */
    @Test fun streakLooksLikeOneGradient() {
        val one = Brush.horizontalGradient(*STREAK.map { (at, a) -> at to Color.White.copy(alpha = a) }.toTypedArray())
        for (wide in listOf(393.dp, 224.dp, 371.3.dp, 57.dp)) {
            val (now, before) = listOf(true, false).map { pieces ->
                render("streif-$pieces") { Box(Modifier.fillMaxSize().background(Color.Black)) { Box(Modifier.size(wide, 20.dp).painted(pieces) { p -> val streak = streakOf(); onDrawBehind { if (p) streak() else drawRect(one, size = Size(size.width, 1.dp.toPx())) } }) } }
            }
            var bright = 0f
            for (y in 0 until 6) for (x in 0 until now.width) {
                val a = Color(now.getPixel(x, y)); val b = Color(before.getPixel(x, y)); bright = maxOf(bright, a.red)
                assertTrue("$wide $x $y: $a statt $b", abs(a.red - b.red) <= 2.5f / 255 && abs(a.alpha - b.alpha) <= 2.5f / 255)
            }
            assertTrue("$wide: $bright", bright in 0.48f..0.52f)
        }
    }

    /** Auch jeder andere Verlauf sieht in Stücken aus wie ein einziger: längs und quer, als Schatten und als Blende, mit Stücken von oben ausserhalb der Fläche, und in krummen Grössen. */
    @Test fun fadesLookLikeOneGradient() {
        fun black(vararg stops: Pair<Float, Float>) = stops.map { (at, a) -> at to Color.Black.copy(alpha = a) }
        val sets = listOf(
            black(0f to 0.78f, 0.3f to 0.25f, 0.6f to 0.2f, 1f to 0.6f), black(0f to 0.7f, 0.24f to 0f, 0.52f to 0f, 1f to 0.6f), black(0f to 1f, 0.2f to 0f, 0.8f to 0f, 1f to 1f),
            black(0f to 0f, 0.13f to 0.10f, 0.26f to 0.38f, 0.37f to 0.66f, 0.69f to 0.75f, 1f to 0.86f), black(0f to 0f, 0.15f to 0.26f, 0.3f to 0.6f, 0.6f to 0.66f, 1f to 0.94f),
            black(0f to 0f, 0.2f to 0f, 0.35f to 0.12f, 0.49f to 0.34f, 0.66f to 0.7f, 0.8f to 0.93f, 0.95f to 1f, 1f to 1f), black(0f to 0f, 0.2f to 1f, 0.29f to 1f, 0.58f to 0.14f, 0.74f to 0f, 1f to 0f),
        )
        for (stops in sets) for (across in listOf(false, true)) for (blend in listOf(BlendMode.SrcOver, BlendMode.DstIn)) for (up in listOf(0f, 77.3f)) {
            val (now, before) = listOf(true, false).map { pieces ->
                render("verlauf-$pieces") {
                    Box(Modifier.fillMaxSize().background(Color(0xFF808080))) { Box(Modifier.size(211.3.dp, 187.7.dp).graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen; clip = true }.background(Color.White).painted(Triple(stops, blend, pieces)) { (stops, blend, pieces) ->
                        val end = if (across) size.width else size.height; val fade = Fade(stops, -up, end, across); val from = Offset(if (across) -up else 0f, if (across) 0f else -up)
                        val one = if (across) Brush.horizontalGradient(*stops.toTypedArray(), startX = -up, endX = end) else Brush.verticalGradient(*stops.toTypedArray(), startY = -up, endY = end)
                        onDrawWithContent { drawContent(); if (pieces) fade.draw(this, blendMode = blend) else drawRect(one, from, Size(size.width - from.x, size.height - from.y), blendMode = blend) }
                    }) }
                }
            }
            alike("$stops $across $blend $up", now, before, 2)
        }
    }

    /** Das Licht auf der Kante ist die Summe zweier Verläufe und sieht aus wie der eine mit vier Farben, auf jeder Form. */
    @Test fun edgeLooksLikeOneGradient() {
        fun one(a: Float, b: Float, c: Float, d: Float) = Brush.linearGradient(0f to Color.White.copy(alpha = a), 0.35f to Color.White.copy(alpha = b), 0.7f to Color.White.copy(alpha = c), 1f to Color.White.copy(alpha = d))
        for ((light, old) in listOf(rimLight() to one(0.34f, 0.15f, 0.11f, 0.20f), brightLight() to one(0.44f, 0.17f, 0.11f, 0.24f))) for (shape in listOf(CircleShape, RoundedCornerShape(22.dp))) for (wide in listOf(48.dp, 331.dp)) {
            val (now, before) = listOf(light, old).map { brush ->
                // Breiter als in Wirklichkeit, damit auch die Mitte verglichen wird.
                render("kante") { Box(Modifier.fillMaxSize().background(Color(0xFF101620))) { Box(Modifier.padding(3.dp).size(wide, 48.dp).border(9.dp, brush, shape)) } }
            }
            alike("$shape $wide", now, before, 2)
        }
    }

    private fun alike(what: String, now: Bitmap, before: Bitmap, most: Int) {
        assertEquals(before.width, now.width); assertEquals(before.height, now.height); val a = IntArray(now.width * now.height); val b = IntArray(a.size)
        now.getPixels(a, 0, now.width, 0, 0, now.width, now.height); before.getPixels(b, 0, now.width, 0, 0, now.width, now.height)
        assertTrue("$what: kaum etwas gemalt", b.toSet().size > 20)
        for (i in a.indices) if (a[i] != b[i]) for (s in listOf(0, 8, 16)) assertTrue("$what, ${i % now.width} ${i / now.width}: ${Integer.toHexString(a[i])} statt ${Integer.toHexString(b[i])}", abs((a[i] shr s and 255) - (b[i] shr s and 255)) <= most)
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
