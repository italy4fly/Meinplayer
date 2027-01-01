package app.meinplayer.auto

import android.content.Context
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.core.view.WindowCompat
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

internal fun contrast(a: Color, b: Color): Float { val x = a.luminance(); val y = b.luminance(); return (maxOf(x, y) + .05f) / (minOf(x, y) + .05f) }

/** Die Farben im Auto: lesbar auf jedem Glas, bei Grossen blau und bei Kindern warm. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class GlassTest {
    @Test fun textOnEveryGlass() {
        for ((all, marked) in listOf(Cool to Color(0xFFA3CBFF), Warm to Color(0xFFFFD58A))) for (glass in listOf(all.button, all.row, all.chosen)) for (text in listOf(Bright, Soft, marked)) for (ground in listOf(glass.top, glass.bottom))
            assertTrue("$text auf $ground: ${contrast(text, ground)}", contrast(text, ground) >= 4.5f)
        for (ground in listOf(ChildTile.top, ChildTile.bottom)) assertTrue(contrast(Bright, ground) >= 4.5f)
    }

    /** Gewählt ist heller als jede andere Fläche, das Glas der Kinder ist warm, das andere kühl. */
    @Test fun chosenIsLighterAndChildrenAreWarm() {
        for (all in listOf(Cool, Warm)) { assertTrue(all.chosen.top.luminance() > all.button.top.luminance()); assertTrue(all.chosen.bottom.luminance() > 1.5f * all.row.bottom.luminance()) }
        for (g in listOf(Warm.button, Warm.row, Warm.chosen, ChildTile)) assertTrue(g.top.red > g.top.blue && g.bottom.red > g.bottom.blue)
        for (g in listOf(Cool.button, Cool.row, Cool.chosen)) assertTrue(g.top.blue > g.top.red && g.bottom.blue > g.bottom.red)
    }

    /** Beim Öffnen steht schon der Grund der Seiten da, nicht kurz eine andere Farbe. */
    @Test fun windowHasTheSameGround() {
        val app = ApplicationProvider.getApplicationContext<Context>(); assertEquals(Night, Color(app.getColor(R.color.seite)))
    }

    /** Auch am Tag bleiben Uhr und Akku über der dunklen Seite hell. */
    @Test @Config(qualifiers = "w393dp-h852dp-notnight-xhdpi") fun lightSignsAboveTheDarkPage() {
        Robolectric.buildActivity(PhoneActivity::class.java).setup().use { val w = it.get().window; assertFalse(WindowCompat.getInsetsController(w, w.decorView).isAppearanceLightStatusBars) }
    }
}
