package app.meinplayer.tv

import app.meinplayer.graph
import app.meinplayer.playback.Playable
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-land-television-xhdpi-notouch-dpad")
class TvBrowseTest : TvRobot() {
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
}
