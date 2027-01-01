package app.meinplayer.fern

import android.app.ActivityManager
import android.app.KeyguardManager
import android.app.Notification
import android.app.NotificationManager
import android.app.Service
import android.app.job.JobScheduler
import android.content.ComponentName
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.os.BatteryManager
import android.os.PowerManager
import android.provider.Settings
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.lifecycle.ViewModelProvider
import app.meinplayer.AppRobot
import app.meinplayer.Graph
import app.meinplayer.Reach
import app.meinplayer.Vermittler
import app.meinplayer.VermittlerStart
import app.meinplayer.VermittlerWache
import app.meinplayer.core.HomeLink
import app.meinplayer.data.Tv
import app.meinplayer.playback.RelayService
import app.meinplayer.ui.NavViewModel
import app.meinplayer.ui.REACH_LOCKED
import app.meinplayer.ui.REACH_TITLE
import app.meinplayer.ui.Screen
import app.meinplayer.ui.words
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ServiceController
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowPowerManager
import java.util.Base64
import java.util.concurrent.atomic.AtomicInteger

/** Die Fernbedienung gibt weiter, was Tablet und Fernseher einander verpassen, auch wenn sie mit dunklem Bildschirm daliegt. */
@Config(sdk = [33], qualifiers = "w393dp-h781dp-440dpi")
class VermittlerTest : AppRobot() {
    override val remote = true
    private val port = ports.incrementAndGet()
    init { Graph.syncPort = port }
    private val key = ByteArray(32) { it.toByte() }
    private val app get() = ui.activity.applicationContext as android.app.Application
    private val job get() = app.getSystemService(JobScheduler::class.java).getPendingJob(4731)
    private var service: ServiceController<Vermittler>? = null

    @After fun off() { if (Vermittler.on.value) main { service?.destroy() } }

    private fun main(work: () -> Unit) { ui.runOnUiThread(work); ui.waitForIdle() }
    private fun link() = main { graph.user.lead(Base64.getEncoder().encodeToString(key)) }
    /** Was Android täte: den verlangten Start ausführen. @return false, wenn niemand etwas verlangt hat */
    private fun begins(again: Boolean = false): Boolean {
        val wish = shadowOf(app).nextStartedService ?: return false
        assertEquals(Vermittler::class.java.name, wish.component!!.className)
        main { service = (if (again) service!! else Robolectric.buildService(Vermittler::class.java).create()).withIntent(wish).startCommand(0, 1) }
        return true
    }
    private fun power(on: Boolean) {
        @Suppress("DEPRECATION") app.sendStickyBroadcast(Intent(Intent.ACTION_BATTERY_CHANGED).putExtra(BatteryManager.EXTRA_PLUGGED, if (on) BatteryManager.BATTERY_PLUGGED_AC else 0))
        main { app.sendBroadcast(Intent(if (on) Intent.ACTION_POWER_CONNECTED else Intent.ACTION_POWER_DISCONNECTED)) }
    }
    /** Hält der Dienst das Gerät gerade wach? */
    private val awake get() = ShadowPowerManager.getLatestWakeLock()?.let { it.isHeld && shadowOf(it).tag == "MeinPlayer:vermittler" } == true
    private val note: Notification? get() = shadowOf(service!!.get()).lastForegroundNotification

    @Test fun runsExactlyWhileDevicesAreLinked() {
        waitFor("Willkommen"); assertNull("Ohne Kopplung kein Dienst", shadowOf(app).nextStartedService); assertNull(job); assertFalse(Vermittler.on.value)
        power(false); link(); assertTrue(begins()); assertTrue(Vermittler.on.value)
        assertEquals("Gibt Spielstände und Profile weiter", note!!.extras.getCharSequence(Notification.EXTRA_TITLE).toString())
        val channel = app.getSystemService(NotificationManager::class.java).getNotificationChannel(note!!.channelId); assertEquals(NotificationManager.IMPORTANCE_LOW, channel.importance); assertFalse(channel.canShowBadge())
        assertTrue("Die Wache übersteht einen Neustart", job!!.isPersisted && job!!.isPeriodic)
        main { graph.sync.start(); Vermittler.tend(app) }; assertNull("Läuft schon", shadowOf(app).nextStartedService)
        main { graph.sync.leave() }; assertTrue(shadowOf(service!!.get()).isStoppedBySelf); assertFalse(Vermittler.on.value); assertNull(job)
        // Neu verbunden geht es wieder los.
        main { service!!.destroy() }; link(); assertTrue(begins()); assertNotNull(job)
    }

    @Test fun awakeOnTheChargerAndAsleepOnBattery() {
        power(false); link(); begins(); assertFalse("Im Akkubetrieb darf es schlafen", awake)
        power(true); assertTrue(awake); power(true); power(false); assertFalse(awake)
        power(true); main { service!!.destroy() }; assertFalse("Mit dem Dienst endet auch das", awake)
        main { Vermittler.tend(app) }; begins(); assertTrue("Hängt beim Start schon am Kabel", awake)
    }

    /** Der Schirm ist dunkel, niemand hat die App geöffnet: Ein Anruf bekommt trotzdem eine Antwort, und solange bleibt das Gerät wach. */
    @Test fun answersWithoutBeingSeen() {
        power(false); link(); begins(); main { graph.sync.stop() }
        until { runCatching { HomeLink.call("127.0.0.1", port, key) { } }.isSuccess }
        until { ShadowPowerManager.getLatestWakeLock()?.let { shadowOf(it).tag == "MeinPlayer:abgleich" && !it.isHeld } == true }
    }

    @Test fun comesBackAfterRebootUpdateAndWhenKilled() {
        fun hears(action: String) = main { VermittlerStart().onReceive(app, Intent(action)) }
        hears(Intent.ACTION_BOOT_COMPLETED); main { Robolectric.buildService(VermittlerWache::class.java).create().get().onStartJob(org.robolectric.shadow.api.Shadow.newInstanceOf(android.app.job.JobParameters::class.java)) }
        assertNull("Nicht gekoppelt, nichts zu tun", shadowOf(app).nextStartedService)
        link(); begins()
        for (again in listOf<() -> Unit>({ hears(Intent.ACTION_BOOT_COMPLETED) }, { hears(Intent.ACTION_MY_PACKAGE_REPLACED) }, { main { Robolectric.buildService(VermittlerWache::class.java).create().get().onStartJob(org.robolectric.shadow.api.Shadow.newInstanceOf(android.app.job.JobParameters::class.java)) } })) {
            main { service!!.destroy() }; assertFalse(Vermittler.on.value); hears(Intent.ACTION_SCREEN_ON); assertNull(shadowOf(app).nextStartedService)
            again(); assertTrue(begins()); assertTrue(Vermittler.on.value)
        }
        // Android startet ihn nach einem Abbruch selbst neu, dann ohne Auftrag.
        main { service!!.destroy(); service = Robolectric.buildService(Vermittler::class.java).create(); assertEquals(Service.START_STICKY, service!!.get().onStartCommand(null, 0, 3)) }; assertTrue(Vermittler.on.value)
        val wants = listOf(Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED).map { a -> app.packageManager.queryBroadcastReceivers(Intent(a).setPackage(app.packageName), 0).map { it.activityInfo.name } }
        assertTrue("$wants", wants.all { VermittlerStart::class.java.name in it })
    }

    @Test fun aRefusalNeverEndsTheApp() {
        link(); shadowOf(app).clearStartedServices()
        for (e in listOf(android.app.ForegroundServiceStartNotAllowedException("aus dem Hintergrund"), SecurityException("fehlt"))) {
            val asked = AtomicInteger(); val strict = object : ContextWrapper(app) { override fun startForegroundService(service: Intent): ComponentName? { asked.incrementAndGet(); throw e } }
            main { VermittlerStart().onReceive(strict, Intent(Intent.ACTION_BOOT_COMPLETED)) }; assertEquals(1, asked.get()); assertFalse(Vermittler.on.value)
        }
        // Auch wenn erst die Meldung abgelehnt wird.
        main { service = Robolectric.buildService(Vermittler::class.java).create(); val s = service!!.get(); shadowOf(s).setThrowInStartForeground(android.app.ForegroundServiceStartNotAllowedException("nein")); assertEquals(Service.START_NOT_STICKY, s.onStartCommand(null, 0, 1)); assertTrue(shadowOf(s).isStoppedBySelf) }
        assertFalse(Vermittler.on.value); main { service!!.destroy() }
        main { Vermittler.tend(app) }; assertTrue("Beim nächsten Öffnen klappt es", begins()); assertTrue(Vermittler.on.value)
    }

    @Test fun startedAfterTheEndItLeavesAtOnce() {
        link(); main { graph.sync.leave() }
        assertTrue("Angefordert war er schon", begins()); assertNotNull("Android will trotzdem eine Meldung sehen", note); assertTrue(shadowOf(service!!.get()).isStoppedBySelf); assertFalse(Vermittler.on.value)
    }

    @Test fun getsAlongWithTheServiceForTheTv() {
        power(false); link(); begins()
        main { RelayService.start(app, "Wohnzimmer TV", RelayService.Hold.AWAKE) }; val wish = shadowOf(app).nextStartedService; assertEquals(RelayService::class.java.name, wish.component!!.className)
        val relay = Robolectric.buildService(RelayService::class.java, wish); main { relay.create().startCommand(0, 1) }
        assertTrue(shadowOf(relay.get()).lastForegroundNotificationId != shadowOf(service!!.get()).lastForegroundNotificationId)
        main { RelayService.stop(app); relay.destroy() }; assertTrue(Vermittler.on.value); assertFalse(shadowOf(service!!.get()).isStoppedBySelf); assertNull(shadowOf(app).nextStartedService)
    }

    // ---- Was die Leute davon sehen ----

    private val ask = "Auch im Akkubetrieb weitergeben?"
    private fun count(text: String) = ui.onAllNodesWithText(text, substring = true).fetchSemanticsNodes(false).size
    private fun setUp() {
        enterCredentials(); waitFor("Welcher Fernseher?"); ui.runOnUiThread { cast.found.value = listOf(Tv("id-1", "Stube", "Chromecast")) }; waitFor("Chromecast"); tap("Stube"); waitFor("Kein Samsung-Fernseher gefunden")
        ui.onNodeWithText("Später").performScrollTo().performClick(); waitFor("Immer gleich da"); ui.onNodeWithText("Später").performScrollTo().performClick(); waitFor("schaltet Das Erste ein")
    }
    private fun open(s: Screen) = main { ViewModelProvider(ui.activity)[NavViewModel::class.java].open(s) }

    @Test fun asksOnceAndTakesNoForAnAnswer() {
        setUp(); assertEquals("Ohne verbundene Geräte keine Frage", 0, count(ask)); open(Screen.Settings); waitFor("Geräte abgleichen"); assertEquals(0, count(REACH_TITLE))
        link(); begins(); waitFor(REACH_TITLE); assertEquals("Nicht mitten in den Einstellungen", 0, count(ask))
        ui.onNodeWithText(REACH_TITLE).performScrollTo(); waitFor("Im Akkubetrieb kann Android es unterbrechen"); shot("v1-einstellungen")
        main { ViewModelProvider(ui.activity)[NavViewModel::class.java].home(graph) }; waitFor(ask); sheetShot("v2-frage"); shadowOf(app).clearNextStartedActivities(); tap("Nein"); ui.waitUntil(5_000) { count(ask) == 0 }
        assertTrue(graph.user.family.value.reachAsked); assertNull("Nein heisst nein", shadowOf(app).nextStartedActivity); open(Screen.Settings); main { ViewModelProvider(ui.activity)[NavViewModel::class.java].home(graph) }; assertEquals(0, count(ask))
        // In den Einstellungen geht es jederzeit doch noch.
        open(Screen.Settings); waitFor(REACH_TITLE); ui.onNodeWithText(REACH_TITLE).performScrollTo().performClick(); ui.waitForIdle()
        shadowOf(ui.activity).nextStartedActivity.let { assertEquals(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, it.action); assertEquals("package:" + app.packageName, it.dataString) }
    }

    @Test fun withPermissionThereIsNothingToAsk() {
        shadowOf(app.getSystemService(PowerManager::class.java)).setIgnoringBatteryOptimizations(app.packageName, true)
        setUp(); link(); begins(); ui.waitForIdle(); assertEquals(0, count(ask)); open(Screen.Settings); waitFor(Reach.ALWAYS.words())
        main { service!!.destroy() }; waitFor("Unterbrochen"); ui.onNodeWithText(REACH_TITLE).performScrollTo().performClick(); assertTrue(begins()); waitFor(Reach.ALWAYS.words())
    }

    /** Mit PIN startet Android die App nach einem Neustart erst, wenn jemand entsperrt hat. */
    @Test fun saysThatALockedDeviceNeedsUnlockingFirst() {
        setUp(); link(); begins(); open(Screen.Settings); waitFor(REACH_TITLE); assertEquals(0, count(REACH_LOCKED)); open(Screen.Devices); waitFor("Jetzt abgleichen"); waitFor("Die Fernbedienung gibt auch weiter, wenn ihr Bildschirm dunkel ist.")
        shadowOf(app.getSystemService(KeyguardManager::class.java)).setIsDeviceSecure(true); main { ViewModelProvider(ui.activity)[NavViewModel::class.java].run { home(graph); open(Screen.Settings) } }; waitFor(REACH_LOCKED)
    }

    @Test fun saysHonestlyHowFarItReaches() {
        assertEquals(Reach.FORBIDDEN, Reach.of(forbidden = true, on = true, unlimited = true)); assertEquals(Reach.STOPPED, Reach.of(false, on = false, unlimited = true)); assertEquals(Reach.CHARGING, Reach.of(false, on = true, unlimited = false)); assertEquals(Reach.ALWAYS, Reach.of(false, on = true, unlimited = true))
        assertFalse(Vermittler.forbidden(app)); shadowOf(app.getSystemService(ActivityManager::class.java)).setBackgroundRestricted(true); assertTrue(Vermittler.forbidden(app))
        val asked = app.packageManager.getPackageInfo(app.packageName, PackageManager.GET_PERMISSIONS).requestedPermissions!!.toSet(); assertTrue(android.Manifest.permission.FOREGROUND_SERVICE_CONNECTED_DEVICE in asked)
    }

    private companion object { val ports = AtomicInteger(19_600) }
}
