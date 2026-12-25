package app.meinplayer.tv

import android.view.KeyEvent
import app.meinplayer.graph
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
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
        send(KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.ACTION_DOWN)
        ui.mainClock.advanceTimeBy(700)
        repeat(5) { send(KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.ACTION_DOWN, it + 1) }
        send(KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.ACTION_UP)
        until("Menü") { ShadowDialog.getLatestDialog()?.isShowing == true }
        shot("35-menue")
        assertFalse(graph.player.expanded.value)
        until("Programm") { if ("Programm" in focus()) true else { down(); false } }
        ok()
        see("Live ansehen")
        until("Fokus im Programm") { focus().isNotEmpty() }
        shot("36-programm")
    }
}
