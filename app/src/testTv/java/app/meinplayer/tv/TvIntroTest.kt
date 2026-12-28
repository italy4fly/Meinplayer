package app.meinplayer.tv

import androidx.compose.ui.test.onAllNodesWithText
import org.junit.Assert.assertFalse
import org.junit.Test

class TvIntroTest : TvRobot() {
    override val intro = true

    /** Eine beliebige Taste überspringt das Logo, und erst danach gibt es etwas zu bedienen. */
    @Test fun anyKeySkips() {
        fun there() = ui.onAllNodesWithText("Willkommen", substring = true).fetchSemanticsNodes().isNotEmpty()
        assertFalse(there())
        ok()
        // Von allein ginge es erst nach drei Sekunden weiter.
        ui.waitUntil(2_000) { there() }
    }
}
