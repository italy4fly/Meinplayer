package app.meinplayer.tv

import android.view.KeyEvent
import app.meinplayer.playback.Playable
import app.meinplayer.showCovers
import app.meinplayer.ui.NavViewModel
import app.meinplayer.ui.Screen
import androidx.lifecycle.ViewModelProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.robolectric.shadows.ShadowDialog
import java.util.concurrent.CountDownLatch

/** „Mehr wie dieser“ auf den Seiten der Filme und Serien, nur mit Tasten. */
class TvAlikeTest : TvRobot() {
    private val nav get() = ViewModelProvider(ui.activity)[NavViewModel::class.java]
    private fun open(screen: Screen) { ui.runOnUiThread { nav.open(screen) }; ui.waitForIdle() }
    /** Ohne Plakat steht der Titel auch noch auf der Kachel. */
    private fun aimed() = focus().substringBefore("  ")
    private fun name() = graph.repository.library.value!!.movieById.getValue((nav.stack.last() as Screen.MovieDetail).id).name

    @Test fun fromOneFilmToTheNextAndBack() {
        server.showCovers(ui.activity)
        login(); until("Fokus") { focus().isNotEmpty() }
        open(Screen.MovieDetail(1)); focusOn("Abspielen"); see("Mehr wie dieser"); shot("90-film")
        down(); until("in der Reihe") { focus().let { it.isNotEmpty() && "Abspielen" !in it } }
        right(2); val third = aimed()
        pause(); shot("91-film-reihe")
        // Hoch und wieder runter führt an dieselbe Stelle.
        up(); focusOn("Abspielen"); down(); focusOn(third)
        ok(); until("der andere Film") { nav.stack.size == 2 && name() == third }; focusOn("Abspielen"); shot("92-naechster")
        down(); until("auch dort eine Reihe") { "Abspielen" !in focus() }
        until("nicht der Manitu") { if ("Manitu" !in focus()) true else { right(); false } }
        val second = aimed(); ok(); until("noch einer") { nav.stack.size == 3 }; focusOn("Abspielen")
        back(); assertEquals(third, name()); focusOn(second)
        back(); assertEquals("Der Schuh des Manitu", name()); focusOn(third)
        // Von jedem Plakat aus führt hoch zur Hauptsache, auch nach dem Zurück.
        up(); focusOn("Abspielen"); down(); focusOn(third)
        back(); until("wieder auf der Startseite") { nav.stack.isEmpty() && focus().isNotEmpty() }
        // Neu geöffnet geht es wieder oben los und nicht unten bei der alten Stelle.
        open(Screen.MovieDetail(1)); focusOn("Abspielen")
    }

    /** Im Player war man, danach steht man wieder auf dem Knopf, und die Reihe ist noch da. */
    @Test fun theWayThroughThePlayer() {
        login(); until("Fokus") { focus().isNotEmpty() }
        open(Screen.MovieDetail(1)); focusOn("Abspielen"); see("Mehr wie dieser"); down(); right(); val one = aimed(); ok()
        until("offen") { nav.stack.size == 2 }; focusOn("Abspielen"); ok()
        until("Player") { graph.player.expanded.value }; assertEquals(one, (graph.player.state.value.item as Playable.Film).movie.name)
        until("Player zu") { back(); !graph.player.expanded.value }; focusOn("Abspielen")
        back(); focusOn(one)
    }

    /** Die Angaben lassen auf sich warten: Man kann schon abspielen, und nichts springt, wenn die Reihe kommt. */
    @Test fun lateDetailsMoveNothing() {
        val gate = CountDownLatch(1); server.details = gate
        login(); until("Fokus") { focus().isNotEmpty() }
        try {
            open(Screen.MovieDetail(1)); focusOn("Abspielen"); assertTrue(!sees("Mehr wie dieser")); val before = top("Abspielen")
            down(); focusOn("Abspielen")
            gate.countDown(); see("Mehr wie dieser"); focusOn("Abspielen"); assertEquals(before, top("Abspielen"))
        } finally { gate.countDown() }
    }

    @Test fun seriesHaveItToo() {
        login(); until("Fokus") { focus().isNotEmpty() }
        open(Screen.SeriesDetail(1)); focusOn("Staffel 1, Folge 1"); see("Mehr wie diese"); shot("93-serie")
        down(); focusOn("Staffel 1"); down(); focusOn("Folge 1"); right(); focusOn("Folge 2")
        down(); until("in der Reihe") { focus().let { it.isNotEmpty() && "Folge" !in it } }; val other = aimed(); pause(); shot("94-serie-reihe")
        up(); focusOn("Folge 2"); down(); focusOn(other); ok()
        until("offen") { nav.stack.size == 2 }; focusOn("abspielen"); back(); focusOn(other)
    }

    /** Eins nach dem andern wegräumen: Der Nachbar rückt nach, und nach dem letzten geht es hinauf zu „Abspielen“. */
    @Test fun dismissingAllOfThem() {
        login(); until("Fokus") { focus().isNotEmpty() }
        open(Screen.SeriesDetail(1)); focusOn("Staffel 1, Folge 1"); see("Mehr wie diese"); down(3)
        val names = setOf("Babylon Berlin", "Tatortreiniger", "Stromberg", "Der Pass", "4 Blocks")
        until("in der Reihe") { aimed() in names }
        repeat(5) { n ->
            val was = aimed()
            hold(); until("Menü") { ShadowDialog.getLatestDialog()?.isShowing == true }
            until("Eintrag") { if ("Nicht mehr" in focus()) true else { press(KeyEvent.KEYCODE_DPAD_DOWN); false } }; if (n == 0) shot("95-menue"); ok()
            until("weg") { graph.user.data.value.dismissed.size == n + 1 }
            until("Fokus auf dem Nachbarn statt $was") { if (n < 4) aimed() in names - was else "abspielen" in focus() }
        }
    }

    /** Ein Kind sieht auch hier nur, was freigegeben ist, und eine einsame Handvoll gibt es nicht. */
    @Test fun childrenSeeOnlyTheirs() {
        login(); until("Fokus") { focus().isNotEmpty() }
        ui.runOnUiThread {
            val id = graph.user.addProfile("Mia", 2, true); val catalog = graph.repository.catalog.value!!
            graph.user.editProfile(id) { it.copy(access = app.meinplayer.core.KidsPolicy.suggestion(catalog).copy(confirmed = true)) }; graph.switchProfile(id)
        }
        until("Kinderbibliothek") { graph.repository.library.value?.let { it.profileId == graph.user.active.id && !it.isEmpty } == true }
        val allowed = graph.repository.library.value!!.movies
        open(Screen.MovieDetail(allowed.first().id)); focusOn("Abspielen"); pause()
        if (allowed.size > 3) see("Mehr wie dieser") else assertTrue(!sees("Mehr wie dieser"))
        assertTrue(!sees("Der Untergang")); down(); until("Fokus") { focus().isNotEmpty() }
    }
}
