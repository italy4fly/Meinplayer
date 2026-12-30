package app.meinplayer.tv

import android.net.ConnectivityManager
import android.view.KeyEvent
import app.meinplayer.playback.PlayState
import app.meinplayer.playback.Playable
import app.meinplayer.playback.PlaybackController
import app.meinplayer.playback.Status
import app.meinplayer.ui.Rebuilds
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowNetwork
import java.time.Duration

/** Das Bild am Fernseher hält durch: ohne Netz, beim Umschalten, und darunter ruht die App. */
class TvSteadyTest : TvRobot() {
    private val library get() = graph.repository.library.value!!
    private val state get() = graph.player.state.value
    private fun lives() = server.requests.count { it.startsWith("/live/") }
    private fun watch(n: Int = 0) = ui.runOnUiThread { graph.player.playLive(library.channels[n], library.channels) }
    private fun pass(d: Duration) = shadowOf(android.os.Looper.getMainLooper()).idleFor(d)
    private fun network(on: Boolean) = ui.runOnUiThread {
        server.cut = !on
        val shadow = shadowOf(ui.activity.applicationContext.getSystemService(ConnectivityManager::class.java)); val any = ShadowNetwork.newInstance(77)
        if (!on) shadow.setActiveNetworkInfo(null)
        assertTrue(shadow.networkCallbacks.isNotEmpty())
        shadow.networkCallbacks.toList().forEach { if (on) it.onAvailable(any) else it.onLost(any) }
    }
    @Suppress("UNCHECKED_CAST")
    private fun set(s: PlayState) { ui.runOnUiThread { (PlaybackController::class.java.getDeclaredField("_state").apply { isAccessible = true }.get(graph.player) as MutableStateFlow<PlayState>).value = s; graph.player.expanded.value = true }; ui.waitForIdle() }

    /** Das Netz ist lange weg, der Hinweis steht da, und niemand drückt etwas: Danach geht es von selbst weiter, und die Tasten schalten wieder um. */
    @Test fun comesBackByItself() {
        login(); network(false); watch()
        see(PlaybackController.OFFLINE.take(12)); val before = lives()
        pass(Duration.ofSeconds(20)); assertEquals("Ohne Netz wird nichts versucht", before, lives()); shot("85-kein-netz")
        pass(Duration.ofMinutes(6)); see("Kein Internet"); focusOn("Nochmal versuchen")
        server.mute = true; network(true); until("neu verbunden") { lives() > before }
        until("Hinweis weg") { !sees("Kein Internet") }
        // Der Fokus gehört wieder dem Bild: Hoch schaltet um, statt auf einem Knopf zu landen, den es nicht mehr gibt.
        pause(); up(); until("ZDF") { (state.item as? Playable.Live)?.title == "ZDF" }
    }

    @Test fun zappingKeepsThePlayer() {
        login(); server.mute = true; watch(); until("erster Sender") { lives() > 0 }
        val player = graph.player.local.value; assertNotNull(player)
        pause() // der Fokus muss erst beim Bild ankommen
        press(KeyEvent.KEYCODE_DPAD_UP); assertEquals("ZDF", state.item?.title)
        assertEquals("Der alte Stream ist zu, bevor der neue kommt", 0, player!!.mediaItemCount)
        val ids = library.channels[1].variants.map { it.streamId }
        until("zweiter Sender") { server.requests.any { r -> r.startsWith("/live/") && ids.any { "/$it." in r } } }
        assertSame("Der Player wird weiterverwendet", player, graph.player.local.value)
    }

    /** Der letzte Zugang verschwindet, etwa durch den Abgleich: Dann läuft nichts unsichtbar weiter. */
    @Test fun loggedOutEndsTheStream() {
        login(); server.mute = true; watch(); until("läuft an") { lives() > 0 }
        ui.runOnUiThread { graph.repository.logout() }
        see("Willkommen"); until("aus") { state.item == null }; assertNull(graph.player.local.value)
    }

    /** Die laufende Stelle ändert sich zweimal je Sekunde. Davon darf nur der Balken etwas merken. */
    @Test fun theTimeAloneRebuildsNothing() {
        login(); val film = Playable.Film(library.movieById.getValue(4)); val s = PlayState(film, Status.PAUSED, positionMs = 600_000, durationMs = 4_800_000)
        set(s); down(); until("Bedienung") { sees("10:00") }; pause()
        val heard = java.util.Collections.synchronizedList(mutableListOf<String>())
        try {
            Rebuilds.heard = { heard += it }
            for (n in 1..5) { set(s.copy(positionMs = 600_000 + n * 1_000L)); until("Zeit") { sees("10:0$n") } }
        } finally { Rebuilds.heard = null }
        assertEquals(emptyList<String>(), heard.filter { it == "Fernseher" })
        // Gespult wird von der wirklichen Stelle aus.
        press(KeyEvent.KEYCODE_MEDIA_FAST_FORWARD); see("10:35")
    }
}
