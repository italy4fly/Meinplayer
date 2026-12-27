package app.meinplayer.tv

import app.meinplayer.playback.Playable
import app.meinplayer.data.Progress
import android.view.KeyEvent
import app.meinplayer.graph
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import app.meinplayer.data.Keys
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowDialog

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-land-television-xhdpi-notouch-dpad")
class TvLiveTest : TvRobot() {
    @Test fun liveAndZapping() {
        login { history() }
        until("Fokus") { focus().isNotEmpty() }
        left(8); down(); focusOn("Live-TV"); ok()
        see("Tatort")
        until("Fokus auf Sender") { "Live-TV" !in focus() && focus().isNotEmpty() }
        shot("30-live")
        until("Fokus auf Das Erste") { if ("Das Erste" in focus()) true else { up(); right(); false } }
        ok()
        fun title() = graph.player.state.value.item?.title
        until("Das Erste läuft") { title() == "Das Erste" }
        shot("31-player-live")
        press(KeyEvent.KEYCODE_CHANNEL_UP)
        until("ZDF") { title() == "ZDF" }
        press(KeyEvent.KEYCODE_CHANNEL_DOWN)
        until("Das Erste") { title() == "Das Erste" }
        press(KeyEvent.KEYCODE_5)
        shot("32-nummer")
        until("Sender 5") { title() == graph.repository.library.value!!.channels[4].name }
        press(KeyEvent.KEYCODE_GUIDE)
        focusOn("ProSieben")
        shot("33-senderliste")
        up(); ok()
        until("SAT.1") { title() == graph.repository.library.value!!.channels[3].name }
        assertTrue(graph.player.expanded.value)
        press(KeyEvent.KEYCODE_MENU)
        shot("34-bedienung")
        until("Player ohne Fehler zu") { back(); !graph.player.expanded.value }
        until("Fokus wieder in der Liste") { focus().isNotEmpty() && "Live-TV" !in focus() }
        // Lange drücken öffnet das Menü, und der erste Eintrag löst nicht gleich aus.
        hold()
        until("Menü") { ShadowDialog.getLatestDialog()?.isShowing == true }
        shot("35-menue")
        assertFalse(graph.player.expanded.value)
        until("Programm") { if ("Programm" in focus()) true else { down(); false } }
        ok()
        see("Live ansehen")
        until("Fokus im Programm") { focus().isNotEmpty() }
        shot("36-programm")
    }

    /** Den letzten Favoriten in der Senderliste über dem Bild entfernen: Die Tasten gehören weiter dem Player. */
    @Test fun favouritesInsidePlayer() {
        login { graph.user.toggleFavorite(Keys.live("zdf")); graph.user.toggleFavorite(Keys.live("rtl")) }
        ui.runOnUiThread { graph.repository.library.value!!.let { graph.player.playLive(it.channels[0], it.channels) } }
        until("Player") { graph.player.expanded.value }
        until("Fokus im Player") { focus().isNotEmpty() }
        press(KeyEvent.KEYCODE_GUIDE); focusOn("Das Erste")
        left(); down(); focusOn("Favoriten"); until("Favoriten") { !sees("ProSieben") }
        right(); focusOn("RTL")
        hold(); until("RTL weg") { graph.user.data.value.favorites.size == 1 }; focusOn("ZDF")
        hold(); until("ZDF weg") { graph.user.data.value.favorites.isEmpty() }; focusOn("Favoriten")
        press(KeyEvent.KEYCODE_CHANNEL_UP)
        until("Umschalten geht noch") { graph.player.state.value.item?.title == "ZDF" }
    }

    /** Der Demo-Server liefert keine Bilder: Jeder Sender ist tot. Hoch und runter führen trotzdem weiter. */
    @Test fun deadChannelIsNoDeadEnd() {
        login { }
        val lib = graph.repository.library.value!!
        ui.runOnUiThread { lib.channelByKey.getValue("zdf").let { graph.player.playLive(it, listOf(it)) } }
        see("nächster Sender"); focusOn("Nochmal versuchen")
        shot("67-sender-tot")
        up()
        until("weiter") { graph.player.state.value.item?.title.let { it != null && it != "ZDF" } }
        ui.runOnUiThread { graph.player.stop() }
    }

    /** Nach einer fertigen Folge führt Weiterschauen zur nächsten. */
    @Test fun resumeGoesOnWithTheNextEpisode() {
        login { graph.user.saveProgress(Keys.episode(101), Progress(3_060_000, 3_060_000, 1, 1, 1, 1, "Geheimnisse", "mkv")) }
        focusOn("Dark"); ok()
        until("Folge 2") { (graph.player.state.value.item as? Playable.Show)?.episode?.id == 102 }
        ui.runOnUiThread { graph.player.stop() }
    }

    @Test fun titlesCanBeRememberedFromTheGrid() {
        login { }
        until("Fokus") { focus().isNotEmpty() }
        left(8); focusOn("Start"); down(2); focusOn("Filme"); ok()
        until("in den Filmen") { focus() !in setOf("Filme", "") }
        hold(); see("Auf „Meine Liste“ setzen"); shot("68-merken"); ok()
        until("gemerkt") { graph.user.data.value.favorites.any { it.startsWith("movie:") } }
    }
}
