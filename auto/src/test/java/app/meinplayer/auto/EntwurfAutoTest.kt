package app.meinplayer.auto

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Shader
import android.os.ParcelFileDescriptor
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.core.app.ApplicationProvider
import app.meinplayer.draht.FakeHost
import app.meinplayer.draht.Host
import app.meinplayer.draht.Item
import com.github.takahirom.roborazzi.captureRoboImage
import kotlinx.coroutines.Dispatchers
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import kotlin.math.sin

/** Bilder für den Entwurf des neuen Aussehens im Auto. Läuft nur mit -Pentwurf=jetzt|blau|gold. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35])
class EntwurfAutoTest {
    @get:Rule val ui = createComposeRule()
    private val look = System.getProperty("entwurf")
    private val app = ApplicationProvider.getApplicationContext<CarApp>()
    private val fake = FakeHost()
    private val reel = FakeFilm()
    private val info = mutableStateOf(Info())
    private lateinit var session: Session

    private fun scenery(w: Int, h: Int, a: Long, b: Long): Bitmap {
        val image = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888); val p = Paint(Paint.ANTI_ALIAS_FLAG); val c = Canvas(image); val seed = ((a xor b) ushr 4 and 0xFF).toInt()
        fun mix(x: Int, y: Int, t: Float) = androidx.core.graphics.ColorUtils.blendARGB(x, y, t)
        p.shader = LinearGradient(0f, 0f, 0f, h * .8f, a.toInt(), b.toInt(), Shader.TileMode.CLAMP); c.drawPaint(p); p.shader = null
        p.color = mix(b.toInt(), -1, .7f); c.drawCircle(w * (.3f + seed % 5 * .11f), h * .3f, minOf(w, h) * .13f, p)
        for (i in 0..3) { p.color = mix(mix(b.toInt(), a.toInt(), .35f + i * .2f), 0xFF0B1018.toInt(), .25f + i * .2f); val way = Path(); way.moveTo(0f, h + 0f); for (s in 0..60) { val t = s / 60f; way.lineTo(w * t, h * (.52f + i * .11f) + h * .05f * sin(t * (5 + i * 2) + seed + i * 1.7f)) }; way.lineTo(w + 0f, h + 0f); way.close(); c.drawPath(way, p) }
        return image
    }
    private val skies = listOf(0xFF173A5EL to 0xFFF0A35EL, 0xFF1F5B57L to 0xFFE9C46AL, 0xFF4A2A5CL to 0xFFF08A8AL, 0xFF20486BL to 0xFFBFE3F2L, 0xFF6B2F2AL to 0xFFF6C177L, 0xFF2F5D3AL to 0xFFE8E3A0L)
    private val far = object : Host by fake {
        override fun picture(key: String, width: Int): ParcelFileDescriptor? {
            if (key.startsWith("live")) return null
            val (a, b) = skies[key.hashCode().mod(skies.size)]; val f = File.createTempFile("bild", ".png"); f.outputStream().use { scenery(300, 450, a, b).compress(Bitmap.CompressFormat.PNG, 100, it) }
            return ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY).also { f.delete() }
        }
    }
    private fun act(what: Session.() -> Unit) { ui.runOnIdle { session.what() }; ui.waitForIdle() }
    private fun picture(name: String) { ui.waitForIdle(); ui.onNode(isRoot()).captureRoboImage("${System.getProperty("bilder")}/entwurf/$name-$look.png") }
    private fun tour(tail: String) {
        assumeTrue(look != null); val link = FakeLink(far); val still = scenery(1600, 900, 0xFF173A5E, 0xFFF0A35E).asImageBitmap()
        session = Session(reel, SpeedLock { 1_000_000L }, app.store, link, app.scope, Dispatchers.Unconfined); link.hold(session); session.front = true
        ui.setContent { CarScreen(session, info.value) { Image(still, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) } }
        picture("auto-start$tail"); act { openLive() }; picture("auto-live$tail"); act { home(); open(Item("series:7", "Dunkle Wasser")) }; picture("auto-serie$tail"); act { home(); open(Item("movie:55", "Der lange Weg nach Hause")) }; picture("auto-film$tail"); act { home(); openWho() }; picture("auto-profile$tail"); act { home() }
        act { start(Item("movie:55", "Der lange Weg nach Hause")) }; act { reel.durationMs = 6_720_000; reel.positionMs = 2_530_000 }; idle(600); picture("auto-player$tail")
    }
    // Die Anzeige im Karoq und eine breite.
    @Test @Config(qualifiers = "w847dp-h481dp-land-148dpi") fun karoq() = tour("")
    @Test @Config(qualifiers = "w1548dp-h583dp-land-mdpi") fun wide() = tour("-breit")
}
