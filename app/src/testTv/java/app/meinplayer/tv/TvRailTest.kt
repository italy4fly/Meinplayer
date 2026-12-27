package app.meinplayer.tv

import android.view.KeyEvent
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Die Leiste links geht nur auf, wenn man sie will, und man kommt immer wieder heraus. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-land-television-xhdpi-notouch-dpad")
class TvRailTest : TvRobot() {
    private val rail = setOf("Start", "Live-TV", "Filme", "Serien", "Suche", "Einstellungen", "Ich", "")
    private fun content(after: String) = focus().let { assertTrue("Nach $after steht der Fokus auf „$it“", it !in rail) }
    private fun films() { left(8); down(2); focusOn("Filme"); ok(); focusOn("Manitu") }
    private fun reload(titles: Int, edition: Int) {
        server.moreMovies = titles; server.movieEdition = edition
        val before = graph.repository.library.value
        ui.runOnUiThread { graph.repository.refresh() }
        until("neu geladen") { graph.repository.library.value !== before && !graph.repository.load.value.loading }
    }

    /** Über den Rand hinaus gedrückt passiert nichts. */
    @Test fun edges() {
        login { }
        until("Fokus") { focus().isNotEmpty() }
        repeat(12) { down(); content("runter auf der Startseite") }
        repeat(12) { up(); content("hoch auf der Startseite") }
        films()
        repeat(4) { col -> repeat(6) { down(); content("runter in Spalte $col") }; repeat(6) { up(); content("hoch in Spalte $col") }; right() }
        left(8); focusOn("Filme"); right(); focusOn("Alle Filme")
        repeat(6) { down(); content("runter bei den Kategorien") }
        repeat(6) { up(); content("hoch bei den Kategorien") }
    }

    /** Taste gedrückt halten in einer langen Liste. */
    @Test fun holding() {
        server.moreMovies = 400
        login { }
        until("Fokus") { focus().isNotEmpty() }
        films(); right(2)
        for (code in listOf(KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_UP)) {
            repeat(130) { send(code, KeyEvent.ACTION_DOWN, it); if (it % 3 == 0) { ui.mainClock.advanceTimeBy(16); content("gehalten $code, $it") } }
            send(code, KeyEvent.ACTION_UP); ui.waitForIdle(); content("losgelassen")
        }
        // Links gehalten geht es an den Anfang und nicht weiter ins Menü. Erst ein neuer Druck führt dorthin.
        val left = KeyEvent.KEYCODE_DPAD_LEFT
        repeat(30) { send(left, KeyEvent.ACTION_DOWN, it); ui.waitForIdle(); content("links gehalten, $it") }
        send(left, KeyEvent.ACTION_UP); ui.waitForIdle()
        left(2)
        until("in der Leiste") { focus().split(" ").all { it in rail } }
    }

    /** Weit unten in der Liste, dann in die Leiste, und inzwischen hat der Anbieter alles ausgetauscht. */
    @Test fun reloadedWhileOnRail() {
        server.moreMovies = 200
        login { }
        until("Fokus") { focus().isNotEmpty() }
        films(); down(25)
        back(); focusOn("Filme")
        reload(200, 1)
        right()
        until("zurück in den Filmen") { focus() !in rail }
        down(20); content("runter")
    }

    @Test fun reloadedElsewhere() {
        server.moreMovies = 200
        login { }
        until("Fokus") { focus().isNotEmpty() }
        films(); down(25)
        back(); focusOn("Filme"); down(); ok(); focusOn("Dark")
        reload(200, 1)
        back(); focusOn("Serien"); up(); focusOn("Filme"); ok()
        until("in den Filmen") { focus() !in rail }
        down(5); content("runter")
    }

    @Test fun reloadedWhileBrowsing() {
        server.moreMovies = 200
        login { }
        until("Fokus") { focus().isNotEmpty() }
        films(); down(25)
        reload(200, 1)
        down()
        until("noch in den Filmen") { focus() !in rail }
        down(5); content("runter")
    }

    private fun compose(v: android.view.View): android.view.View? =
        if ("AndroidComposeView" in v.javaClass.name) v else (v as? android.view.ViewGroup)?.let { g -> (0 until g.childCount).firstNotNullOfOrNull { compose(g.getChildAt(it)) } }

    /** Android setzt den Fokus nach einem Seitenwechsel manchmal selbst, und zwar auf das Erste oben links. Das ist die Leiste. */
    @Test fun androidMovesFocus() {
        login { }
        until("Fokus") { focus().isNotEmpty() }
        films(); down()
        val was = focus()
        repeat(3) {
            ui.runOnUiThread { compose(ui.activity.window.decorView)!!.run { clearFocus(); requestFocus(android.view.View.FOCUS_DOWN) } }
            until("wieder bei $was") { focus() == was }
            down(); content("runter"); up(); until("zurück") { focus() == was }
        }
    }

    @Test fun homeWithoutChannels() {
        server.noChannels = true
        login { }
        until("Fokus auf der Startseite") { focus() !in rail }
        down(); content("runter")
    }
}
