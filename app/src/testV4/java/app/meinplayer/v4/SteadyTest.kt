package app.meinplayer.v4

import android.net.ConnectivityManager
import android.os.PowerManager
import androidx.lifecycle.Lifecycle
import app.meinplayer.AppRobot
import app.meinplayer.playback.Playable
import app.meinplayer.playback.PlaybackController
import app.meinplayer.playback.Status
import app.meinplayer.ui.FoldGlass
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Das Bild soll durchhalten: beim Klappen, beim Umschalten und wenn das Netz kurz weg ist. */
@Config(sdk = [35], qualifiers = INSIDE)
class SteadyTest : AppRobot() {
    private val library get() = graph.repository.library.value!!
    private val state get() = graph.player.state.value
    private fun lives() = server.requests.count { it.startsWith("/live/") }
    private fun watch(n: Int = 0) = ui.runOnUiThread { graph.player.playLive(library.channels[n], library.channels) }
    private val net get() = ui.activity.applicationContext.getSystemService(ConnectivityManager::class.java)

    private fun network(on: Boolean) = ui.runOnUiThread {
        server.cut = !on
        val shadow = shadowOf(net)
        if (!on) shadow.setActiveNetworkInfo(null)
        val any = org.robolectric.shadows.ShadowNetwork.newInstance(77)
        assertTrue(shadow.networkCallbacks.isNotEmpty())
        shadow.networkCallbacks.toList().forEach { if (on) it.onAvailable(any) else it.onLost(any) }
    }

    @Test fun waitsForTheNetworkAndGoesOnByItself() {
        login(); network(false)
        watch()
        until { state.notice == PlaybackController.OFFLINE }
        assertEquals(Status.LOADING, state.status)
        val before = lives()
        repeat(100) { shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(100)) }
        assertEquals("Ohne Netz wird nichts versucht", before, lives())
        network(true)
        until { lives() > before }
        assertEquals("daserste", (state.item as Playable.Live).channel.key)
    }

    @Test fun saysSoWhenTheNetworkStaysAway() {
        login(); network(false); watch()
        until { state.notice == PlaybackController.OFFLINE }
        shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofMinutes(6))
        assertEquals(Status.ERROR, state.status)
        val before = lives()
        network(true)
        until { lives() > before }
    }

    /** Der Sender verstummt, weil das Netz weg ist, und Android nennt noch einen Moment lang das alte. Dann steht sofort da, dass es von selbst weitergeht. */
    @Test fun saysAtOnceThatTheNetworkIsGone() {
        login(); server.mute = true; watch(); until { lives() == 1 }
        val lost = org.robolectric.shadows.ShadowNetwork.newInstance(1)
        ui.runOnUiThread { shadowOf(net).networkCallbacks.toList().forEach { it.onLost(lost) } }
        shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(3_000))
        assertEquals(PlaybackController.OFFLINE, state.notice)
        server.mute = false; network(true); until { lives() == 2 }
    }

    /** Vor der Haustür: Das WLAN ist weg, das Mobilnetz da, und die alte Verbindung bleibt stumm. Dann nicht 12 oder 18 Sekunden warten. */
    @Test fun aNewNetworkGetsANewConnection() {
        fun pass(ms: Long) = shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(ms))
        fun into(id: Int) { val to = org.robolectric.shadows.ShadowNetwork.newInstance(id); ui.runOnUiThread { shadowOf(net).networkCallbacks.toList().forEach { it.onAvailable(to) } } }
        login(); into(1); server.mute = true
        watch(); until { lives() == 1 }
        val quality = (state.item as Playable.Live).variant
        into(1); pass(3_000); Thread.sleep(300)
        assertEquals("Dasselbe Netz ist kein Wechsel", 1, lives())
        into(2); pass(3_000); Thread.sleep(300)
        assertEquals("Erst kurz abwarten: Vielleicht kommt das Bild noch", 1, lives())
        pass(3_800); Thread.sleep(600)
        assertEquals("Neues Netz, neue Verbindung", 2, lives())
        assertEquals("Das Netz war schuld, nicht die Qualität", quality, (state.item as Playable.Live).variant)
        pass(7_000); Thread.sleep(300)
        assertEquals("Je Wechsel nur ein eiliger Versuch", 2, lives())
    }

    /** Im Hintergrund darf nichts von selbst loslegen, auch wenn das Netz dort wiederkommt. */
    @Test fun staysQuietInTheBackground() {
        login(); network(false); watch()
        until { state.notice == PlaybackController.OFFLINE }
        shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofMinutes(6))
        ui.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
        val before = lives()
        network(true)
        shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(20))
        assertEquals(before, lives())
    }

    @Test fun zappingKeepsThePlayer() {
        login(); watch()
        until { lives() > 0 }
        val player = graph.player.local.value
        assertNotNull(player)
        ui.runOnUiThread { graph.player.step(1) }
        assertSame("Der Player wird weiterverwendet", player, graph.player.local.value)
        assertEquals("Der alte Stream ist zu, bevor der neue kommt", 0, player!!.mediaItemCount)
        val ids = library.channels[1].variants.map { it.streamId }
        until { server.requests.any { r -> r.startsWith("/live/") && ids.any { "/$it." in r } } }
        assertSame(player, graph.player.local.value)
    }

    private fun fold(screenOn: Boolean = true) {
        ui.runOnUiThread {
            shadowOf(ui.activity.getSystemService(PowerManager::class.java)).turnScreenOn(screenOn)
            FoldGlass.rest(); FoldGlass.turn(180f); FoldGlass.turn(60f)
            assertTrue(FoldGlass.active)
        }
        ui.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
    }

    @Test fun foldingDoesNotReloadTheChannel() {
        needsHinge()
        login(); server.http.close(); watch()
        fold()
        assertEquals("Noch offen", Status.LOADING, state.status)
        val player = graph.player.local.value
        ui.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        assertNotNull(player); assertSame(player, graph.player.local.value)
        assertEquals(Status.LOADING, state.status)
    }

    @Test fun closedForGoodEndsTheStream() {
        needsHinge()
        login(); watch(); fold()
        shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(4))
        assertEquals(Status.PAUSED, state.status)
        assertEquals(null, graph.player.local.value)
    }

    @Test fun screenOffEndsTheStreamAtOnce() {
        login(); watch(); fold(screenOn = false)
        assertEquals(Status.PAUSED, state.status)
        assertEquals(null, graph.player.local.value)
    }
}
