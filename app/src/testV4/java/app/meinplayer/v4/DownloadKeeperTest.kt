package app.meinplayer.v4

import android.Manifest
import android.app.Notification
import android.app.NotificationManager
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.content.Intent
import android.net.NetworkCapabilities
import android.os.Build
import androidx.lifecycle.Lifecycle
import app.meinplayer.downloads.DownloadButtons
import app.meinplayer.downloads.DownloadJob
import app.meinplayer.downloads.DownloadKeeper
import app.meinplayer.downloads.DownloadService
import app.meinplayer.downloads.Downloads.State
import app.meinplayer.downloads.Hold
import app.meinplayer.downloads.Need
import kotlinx.coroutines.launch
import app.meinplayer.downloads.Net
import app.meinplayer.downloads.Stage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.util.ReflectionHelpers
import org.robolectric.util.ReflectionHelpers.ClassParameter

/** Was Android zum Laden im Hintergrund bekommt, je nach Version. */
class DownloadKeeperTest : DownloadRobot() {
    private val jobs get() = app.getSystemService(JobScheduler::class.java)
    private val long get() = jobs.getPendingJob(DownloadKeeper.LONG)
    private val spare get() = jobs.getPendingJob(DownloadKeeper.SPARE)
    private val notes get() = app.getSystemService(NotificationManager::class.java)
    private fun note(id: Int): Notification? = shadowOf(notes).getNotification(id)
    private fun Notification.text(key: String) = extras.getCharSequence(key)?.toString()
    private fun parameters(id: Int, stop: Int = 0): JobParameters = org.robolectric.shadow.api.Shadow.newInstanceOf(JobParameters::class.java).also { ReflectionHelpers.setField(it, "jobId", id); if (stop != 0) ReflectionHelpers.setField(it, "mStopReason", stop) }

    @Test fun orderedJobFrom14On() {
        begin(); slow = true; add("Das Boot"); flowing("Das Boot"); until("angemeldet") { long != null && spare != null }
        val job = long!!
        assertTrue(job.isUserInitiated); assertTrue("Auch nach dem Einschalten", job.isPersisted); assertTrue(job.requiredNetwork!!.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)); assertTrue(job.requiredNetwork!!.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)); assertFalse("Auch mit VPN", job.requiredNetwork!!.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN))
        assertTrue(spare!!.isPersisted); assertFalse(spare!!.isUserInitiated); assertNull("Der Dienst hätte ab 15 ein Zeitlimit", shadowOf(app).nextStartedService)
        main { d.wifiOnly(false) }; until("anderes Netz") { long!!.requiredNetwork!!.let { !it.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED) && it.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_ROAMING) } }
        slow = false; main { d.pause(entry("Das Boot").item.id); d.resume(entry("Das Boot").item.id) }; done("Das Boot"); until("aufgeräumt") { spare == null }
    }

    /** Unterwegs bestellt: Der Auftrag steht schon bereit und beginnt zu Hause, ohne dass jemand die App öffnet. */
    @Test fun orderedAwayFromHome() { begin(); net.value = Net(true, wifi = false, metered = true); add("Das Boot"); until("bereit") { d.need.value == Need.LATER && long != null }; assertTrue(long!!.isUserInitiated) }

    @Test fun jobShowsProgressAndEnds() {
        begin(); slow = true; add("Das Boot", "Lola rennt"); flowing("Das Boot")
        val job = Robolectric.buildService(DownloadJob::class.java).create().get()
        assertTrue(main { job.onStartJob(parameters(DownloadKeeper.LONG)) }); pass(2_500)
        val n = note(DownloadKeeper.PROGRESS)!!
        assertEquals("Das Boot", n.text(Notification.EXTRA_TITLE)); assertTrue(n.text(Notification.EXTRA_TEXT)!!.endsWith("noch 1 weiterer")); assertEquals(listOf("Pause", "Abbrechen"), n.actions.map { it.title.toString() }); assertEquals(NotificationManager.IMPORTANCE_LOW, notes.getNotificationChannel(n.channelId).importance)
        assertEquals("Auf dem Sperrbildschirm steht kein Titel", "Downloads", n.publicVersion.text(Notification.EXTRA_TITLE))
        slow = false; main { d.pauseAll(); d.resumeAll() }; until("fertig") { d.all.value.all { it.state == State.DONE } }; until("beendet") { shadowOf(job).isJobFinished }; assertFalse(shadowOf(job).isRescheduleNeeded)
    }

    /** Verschwindet das Netz, beendet Android den Auftrag und bringt ihn wieder. Beendet ihn ein Mensch in den Einstellungen, bleibt er weg. */
    @Test fun stoppedByAndroidOrByPeople() {
        begin(); slow = true; add("Das Boot"); flowing("Das Boot")
        val job = Robolectric.buildService(DownloadJob::class.java).create().get()
        main { job.onStartJob(parameters(DownloadKeeper.LONG)) }
        assertTrue(main { job.onStopJob(parameters(DownloadKeeper.LONG, JobParameters.STOP_REASON_CONSTRAINT_CONNECTIVITY)) }); assertEquals(Stage.OPEN, entry("Das Boot").item.stage); assertNull(DownloadJob.running)
        main { job.onStartJob(parameters(DownloadKeeper.LONG)) }
        assertFalse(main { job.onStopJob(parameters(DownloadKeeper.LONG, JobParameters.STOP_REASON_USER)) }); assertNull(d.line); assertEquals(State.PAUSED, state("Das Boot"))
    }

    @Test fun theSpareJobStepsBackWhileTheLongOneRuns() {
        begin(); slow = true; add("Das Boot"); flowing("Das Boot")
        val a = Robolectric.buildService(DownloadJob::class.java).create().get(); val b = Robolectric.buildService(DownloadJob::class.java).create().get()
        main { a.onStartJob(parameters(DownloadKeeper.LONG)) }; assertFalse(main { b.onStartJob(parameters(DownloadKeeper.SPARE)) }); assertTrue(DownloadJob.running === a); until("bereit") { spare?.minLatencyMillis == DownloadKeeper.SPARE_MS }
    }

    /** Am Ende eine leise Meldung, aber nur, wenn niemand hinsieht, und beim Zurückkommen ist sie weg. */
    @Test fun tellsWhenItIsDone() {
        begin(); add("Das Boot"); done("Das Boot"); settle(); assertNull("Wer die App offen hat, sieht es selbst", note(DownloadKeeper.REPORT))
        slow = true; add("Lola rennt"); flowing("Lola rennt"); main { Robolectric.buildService(DownloadJob::class.java).create().get().onStartJob(parameters(DownloadKeeper.LONG)) }; ui.activityRule.scenario.moveToState(Lifecycle.State.CREATED); pass(5_000); assertEquals("Der Auftrag trägt es weiter", State.RUNNING, state("Lola rennt"))
        slow = false; graph.scope.launch { d.pauseAll(); d.resumeAll() }; until("fertig") { state("Lola rennt") == State.DONE && note(DownloadKeeper.REPORT) != null }
        note(DownloadKeeper.REPORT)!!.let { assertEquals("Fertig geladen", it.text(Notification.EXTRA_TITLE)); assertEquals("Lola rennt", it.text(Notification.EXTRA_TEXT)) }
        ui.activityRule.scenario.moveToState(Lifecycle.State.RESUMED); until("weg") { note(DownloadKeeper.REPORT) == null }
    }

    /** Ohne Auftrag friert Android die App bald ein. Bliebe die Verbindung dann offen, käme niemand zu Hause mehr an den Zugang. */
    @Test fun nothingHangsInTheBackground() {
        begin(); slow = true; add("Das Boot"); flowing("Das Boot"); ui.activityRule.scenario.moveToState(Lifecycle.State.CREATED); until("ruht") { d.line == null && entry("Das Boot").why == Hold.ASLEEP.words }; assertEquals("Android soll ihn gleich wecken", Need.WORK, d.need.value)
        val job = Robolectric.buildService(DownloadJob::class.java).create().get(); job.onStartJob(parameters(DownloadKeeper.LONG)); flowing("Das Boot")
        job.onStopJob(parameters(DownloadKeeper.LONG, JobParameters.STOP_REASON_DEVICE_STATE)); until("ruht") { d.line == null }
        ui.activityRule.scenario.moveToState(Lifecycle.State.RESUMED); until("läuft weiter") { d.line != null }
    }

    /** Android führt beide Aufträge im selben Dienst. Läuft die Zeit des gewöhnlichen ab, darf das den langen nicht mitreissen. */
    @Test fun theEndOfTheSpareJobDoesNotStopTheLongOne() {
        begin(); slow = true; add("Das Boot"); flowing("Das Boot"); val job = Robolectric.buildService(DownloadJob::class.java).create().get()
        main { job.onStartJob(parameters(DownloadKeeper.SPARE)) }; main { job.onStartJob(parameters(DownloadKeeper.LONG)) }
        assertTrue("Der gewöhnliche ist abgemeldet", shadowOf(job).isJobFinished); until("und liegt neu bereit") { spare?.minLatencyMillis == DownloadKeeper.SPARE_MS }
        assertFalse(main { job.onStopJob(parameters(DownloadKeeper.SPARE, JobParameters.STOP_REASON_TIMEOUT)) }); assertTrue(DownloadJob.running === job)
        ui.activityRule.scenario.moveToState(Lifecycle.State.CREATED); pass(5_000); assertEquals(State.RUNNING, state("Das Boot"))
        assertTrue(main { job.onStopJob(parameters(DownloadKeeper.LONG, JobParameters.STOP_REASON_CONSTRAINT_CONNECTIVITY)) }); assertNull(DownloadJob.running)
    }

    /** Nach Fehlschlägen lässt Android einen Auftrag stundenlang ruhen. Wer die App öffnet, bekommt darum einen neuen. */
    @Test fun openingTheAppOrdersAfresh() {
        begin(); slow = true; add("Das Boot"); flowing("Das Boot"); until("angemeldet") { long != null }; val old = long
        main { graph.keeper!!.tend() }; assertTrue("Sonst bleibt er, wie er ist", long === old)
        main { graph.keeper!!.opened() }; assertNotNull(long); assertFalse(long === old)
    }

    /** Der Dienst hört gerade auf, da kommt noch etwas dazu. */
    @Test @Config(sdk = [33]) fun theServiceComesBack() {
        begin(); slow = true; add("Das Boot"); flowing("Das Boot"); settle(); val s = Robolectric.buildService(DownloadService::class.java, shadowOf(app).nextStartedService).create().startCommand(0, 1); settle()
        while (shadowOf(app).nextStartedService != null) Unit
        main { s.destroy() }; assertEquals(DownloadService::class.java.name, shadowOf(app).nextStartedService?.component?.className); assertNull("Keine Meldung bleibt hängen", note(DownloadKeeper.PROGRESS))
    }

    /** Läuft nur der gewöhnliche Auftrag, darf ihn niemand durch einen neuen mit derselben Nummer abbrechen. */
    @Test fun theSpareJobIsNotReplacedByItself() {
        begin(); slow = true; add("Das Boot"); flowing("Das Boot"); val job = Robolectric.buildService(DownloadJob::class.java).create().get()
        main { job.onStartJob(parameters(DownloadKeeper.SPARE)) }; jobs.cancel(DownloadKeeper.SPARE); main { graph.keeper!!.tend() }; assertNull(spare)
    }

    @Test fun buttonsPauseContinueAndCancel() {
        begin(); slow = true; add("Das Boot"); flowing("Das Boot"); val id = entry("Das Boot").item.id
        fun press(what: String) = main { DownloadButtons().onReceive(app, Intent(what).putExtra(DownloadButtons.WHICH, id)) }
        press(DownloadButtons.PAUSE); assertNull(d.line); assertEquals(State.PAUSED, state("Das Boot"))
        press(DownloadButtons.RESUME); flowing("Das Boot")
        // Am Gerät eines Kindes bestimmen die Eltern.
        main { graph.switchProfile(graph.user.addProfile("Mia", 1, child = true)) }; press(DownloadButtons.CANCEL); assertEquals(1, d.all.value.size)
        val n = main { graph.keeper!!.progress() }; until("versteckt") { main { graph.keeper!!.progress() }.text(Notification.EXTRA_TITLE) == "Ein Download" }; assertNull(n.actions)
        main { graph.switchProfile(graph.user.family.value.profiles.first { !it.child }.id) }; press(DownloadButtons.CANCEL); assertTrue(d.all.value.isEmpty())
    }

    /** Ohne Erlaubnis für Meldungen lädt es genauso, nur unsichtbar. */
    @Test fun refusedNotificationsDoNotMatter() {
        shadowOf(app).denyPermissions(Manifest.permission.POST_NOTIFICATIONS); shadowOf(notes).setNotificationsEnabled(false)
        begin(); val job = Robolectric.buildService(DownloadJob::class.java).create().get(); slow = true; add("Das Boot"); flowing("Das Boot"); main { job.onStartJob(parameters(DownloadKeeper.LONG)) }; pass(3_000)
        slow = false; main { d.pauseAll(); d.resumeAll() }; done("Das Boot")
    }

    @Test @Config(sdk = [34]) fun job14() = orderedJobFrom14On()
    @Test @Config(sdk = [36]) fun job16() = orderedJobFrom14On()

    // ---- Bis Android 13 ----

    private fun service() {
        begin(); slow = true; add("Das Boot"); flowing("Das Boot"); settle()
        val started = shadowOf(app).nextStartedService; assertEquals(DownloadService::class.java.name, started!!.component!!.className); assertNull("Den langen Auftrag gibt es erst ab 14", long); assertNotNull(spare)
        val s = Robolectric.buildService(DownloadService::class.java, started).create().startCommand(0, 1); settle()
        val shadow = shadowOf(s.get()); assertEquals("Das Boot", shadow.lastForegroundNotification.text(Notification.EXTRA_TITLE)); assertFalse(shadow.isStoppedBySelf)
        val lock = org.robolectric.shadows.ShadowPowerManager.getLatestWakeLock(); assertTrue(lock.isHeld)
        slow = false; main { d.pauseAll(); d.resumeAll() }; done("Das Boot"); until("beendet") { shadow.isStoppedBySelf }; assertFalse("Der Akku", lock.isHeld); assertNull(spare); main { s.destroy() }
    }
    @Test @Config(sdk = [26]) fun service8() = service()
    @Test @Config(sdk = [30]) fun service11() = service()
    @Test @Config(sdk = [33]) fun service13() = service()
}
