package app.meinplayer.spiel

import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Das Malwerkzeug verträgt jede Grösse, auch nichts und weniger als nichts: Ist ein Fenster einen Augenblick lang leer, darf kein Spiel daran abstürzen. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34])
class BrushTest {
    @Test fun nothingIsAlsoASize() {
        val b = Brush()
        for (s in listOf(0f, -0f, -7f, .001f, .4f, 1f, 30f)) {
            for (q in listOf(b.glow(s, AMBER, .5f), b.heart(s), b.puff(s), b.cloud(s), b.sprite(s, s, s / 2, s / 2, if (s < 0) 0f else 1f) { it.drawCircle(0f, 0f, s, ball(0f, 0f, s, AMBER)); it.drawCircle(0f, 0f, s, fade(s, s, AMBER, NAVY)) })) assertTrue("$s", q.bitmap.width > 0 && q.bitmap.height > 0)
            assertNotNull(b.ball(0f, 0f, s, AMBER).shader)
        }
    }
}
