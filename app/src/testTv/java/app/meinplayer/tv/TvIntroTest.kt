package app.meinplayer.tv

import androidx.compose.ui.test.onAllNodesWithText
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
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

    /** Einmal am Tag der ganze Film, danach nur kurz das Logo. Die App entsteht weiterhin erst danach: Unter dem Film kämpfte sie mit ihm um den Fokus. */
    @Test fun inFullOnlyOncePerDay() {
        val graph = graph
        fun start() = app.meinplayer.ui.introFor(graph.also { app.meinplayer.ui.seen = false; app.meinplayer.ui.Intro.enabled = true }, null)
        start().let { assertFalse("Der erste heute", it.short); assertFalse(it.beneath); it.wave() }
        start().let { assertTrue(it.short); assertFalse(it.beneath); assertTrue(it.patience < app.meinplayer.ui.Intro.PATIENCE) }
        graph.introDay.seen(java.time.LocalDate.now().minusDays(1))
        assertFalse("Am nächsten Tag wieder ganz", start().short)
    }
}
