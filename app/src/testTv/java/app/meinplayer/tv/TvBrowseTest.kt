package app.meinplayer.tv

import app.meinplayer.showCovers
import app.meinplayer.graph
import app.meinplayer.playback.Playable
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.performScrollToIndex
import org.junit.Test
import org.robolectric.Shadows.shadowOf
import app.meinplayer.data.Progress
import app.meinplayer.ui.Screen
import app.meinplayer.ui.NavViewModel
import androidx.lifecycle.ViewModelProvider
import app.meinplayer.data.Keys
import org.robolectric.shadows.ShadowDialog
import android.view.KeyEvent
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-land-television-xhdpi-notouch-dpad")
class TvBrowseTest : TvRobot() {
    private fun settle() { val end = System.nanoTime() + 1_500_000_000; until("Bilder da") { System.nanoTime() > end } }

    @Test fun colorsFollowTheCover() {
        server.showCovers(ui.activity)
        login { history() }
        see("Weiterschauen"); until("Fokus") { focus().isNotEmpty() }
        focusOn("Das Boot"); settle(); shot("70-farbe-start")
        left(8); down(2); focusOn("Filme"); ok(); focusOn("Manitu"); ok(); see("Blutsbrüder")
        settle(); shot("71-farbe-film")
    }

    @Test fun homeAndMovie() {
        login { history() }
        see("Weiterschauen")
        until("Fokus auf der Startseite") { focus().isNotEmpty() && "Start" !in focus() }
        see("Tatort")
        shot("10-start")
        down()
        shot("11-start-reihe")
        down(); down()
        shot("12-start-reihe")
        up(6)
        val start = focus()
        left(8)
        focusOn("Start")
        shot("13-leiste")
        right()
        until("zurück an derselben Stelle") { focus() == start }
        left(8); down(2); focusOn("Filme"); ok()
        see("Lola rennt")
        until("Fokus im Raster") { "Filme" !in focus() }
        shot("14-filme")
        until("Fokus auf Manitu") { if ("Schuh des Manitu" in focus()) true else { right(); false } }
        ok()
        see("Blutsbrüder")
        focusOn("Abspielen")
        shot("15-film")
        ok()
        until("Player offen") { graph.player.expanded.value }
        assertEquals("Der Schuh des Manitu", graph.player.state.value.item?.title)
        shot("16-player-film")
        until("Fehler oder Bild") { graph.player.state.value.status.name != "LOADING" }
        shot("17-player-fehler")
        back()
        until("Player zu") { !graph.player.expanded.value }
        focusOn("Abspielen")
        back()
        focusOn("Schuh des Manitu")
    }

    @Test fun seriesPage() {
        login { history() }
        until("Fokus") { focus().isNotEmpty() }
        left(8); down(3); focusOn("Serien"); ok()
        see("Babylon Berlin")
        until("Fokus auf Dark") { if ("Dark" in focus()) true else { right(); false } }
        ok()
        see("Staffel 2")
        focusOn("S1 F2")
        shot("20-serie")
        down(); focusOn("Staffel 1")
        down(); focusOn("Folge 2")
        shot("21-folge")
        up(); right(); focusOn("Staffel 2"); down(); focusOn("Folge 1")
        ok()
        until("Folge läuft") { (graph.player.state.value.item as? Playable.Show)?.episode?.id == 201 }
        back()
        focusOn("Folge 1")
    }

    @Test fun searchFindsEverything() {
        login()
        until("Fokus") { focus().isNotEmpty() }
        left(8); down(4); focusOn("Suche"); ok()
        focusOn("A")
        shot("40-suche-leer")
        type("da")
        see("Das Boot")
        shot("41-suche")
        right(6)
        focusOn("Das Erste")
        down(); focusOn("Das ")
        ok()
        focusOn("Abspielen")
        back()
        focusOn("Das ")
    }

    /** Verschwindet, worauf man steht, rückt der Nachbar nach. */
    @Test fun focusSurvivesRemoval() {
        login { listOf(3, 4, 5).forEach { graph.user.toggleFavorite(Keys.movie(it)) } }
        until("Fokus") { focus().isNotEmpty() }
        until("Meine Liste") { if ("Lenin" in focus() || "Lola" in focus() || "Leben der" in focus()) true else { down(); false } }
        repeat(3) { n ->
            val was = focus()
            hold(); until("Menü") { ShadowDialog.getLatestDialog()?.isShowing == true }
            until("Entfernen") { if ("entfernen" in focus()) true else { down(); false } }
            ok()
            until("entfernt") { graph.user.data.value.favorites.size == 2 - n }
            until("Fokus auf dem Nachbarn statt $was") { focus().isNotEmpty() && focus() != was && "Start" !in focus() }
        }
    }

    /** Runter und sofort rechts: Die Kategorie wechselt noch, der Fokus darf dabei nicht verloren gehen. */
    @Test fun quickCategoryChange() {
        login()
        until("Fokus") { focus().isNotEmpty() }
        left(8); down(2); focusOn("Filme"); ok()
        focusOn("Manitu")
        left(); focusOn("Alle Filme")
        send(KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.ACTION_DOWN); send(KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.ACTION_UP)
        send(KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.ACTION_DOWN); send(KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.ACTION_UP)
        send(KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.ACTION_DOWN); send(KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.ACTION_UP)
        until("Drama gewählt") { !sees("Manitu") }
        focusOn("Das Boot")
        // OK auf dem schon offenen Punkt der Leiste führt zurück in den Inhalt.
        left(3); focusOn("Filme"); ok(); focusOn("Drama")
    }

    /** Ungeduldig durch Hunderte Filme: Die Markierung darf nirgends hängen bleiben oder verschwinden. */
    @Test fun impatientScrolling() {
        server.moreMovies = 600
        login()
        until("Fokus") { focus().isNotEmpty() }
        left(8); down(2); focusOn("Filme"); ok(); focusOn("Manitu")
        val random = java.util.Random(7)
        fun passes(ms: Long) = shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(ms))
        repeat(60) { round ->
            val way = if (round % 10 < 7) KeyEvent.KEYCODE_DPAD_DOWN else KeyEvent.KEYCODE_DPAD_UP
            repeat(15) {
                send(way, KeyEvent.ACTION_DOWN); send(way, KeyEvent.ACTION_UP)
                if (random.nextInt(3) == 0) { val ms = random.nextInt(40).toLong(); ui.mainClock.advanceTimeBy(ms); passes(ms) }
            }
            until("Fokus nach Runde $round") { focus().isNotEmpty() }
            println("RUNDE $round ${focus().take(40)}")
        }
    }

    /** Bleibt die Liste stehen, während die Auswahl schon weiter ist, rückt sie von selbst nach. */
    @Test fun selectionComesBackIntoView() {
        server.moreMovies = 200
        login()
        until("Fokus") { focus().isNotEmpty() }
        left(8); down(2); focusOn("Filme"); ok(); focusOn("Manitu"); down(8); focusOn("Heimatfilm")
        val was = focus()
        fun visible() = ui.onAllNodes(isFocused(), useUnmergedTree = true).fetchSemanticsNodes(false).lastOrNull()?.let { it.positionInRoot.y >= 0f && it.positionInRoot.y + it.size.height / 2 < 1080f } == true
        assertTrue(visible())
        ui.onAllNodes(hasScrollToIndexAction()).onLast().performScrollToIndex(120)
        assertFalse(visible())
        until("wieder im Bild") { visible() }
        assertEquals(was, focus())
    }

    /** Mitten in Staffel 12: Der Weg über die Staffeln darf nicht auf Staffel 1 zurückwerfen. */
    @Test fun manySeasons() {
        login { graph.user.saveProgress(Keys.episode(1202), Progress(600_000, 3_060_000, 1, 6, 12, 2, "Lügen", "mkv")) }
        ui.runOnUiThread { ViewModelProvider(ui.activity)[NavViewModel::class.java].open(Screen.SeriesDetail(6)) }
        focusOn("S12 F2")
        down(); focusOn("Staffel 12")
        shot("22-viele-staffeln")
        down(); focusOn("Folge 2")
        up(); focusOn("Staffel 12"); right(); focusOn("Staffel 13")
    }
}
