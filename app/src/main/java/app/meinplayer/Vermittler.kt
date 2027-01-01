package app.meinplayer

import android.annotation.SuppressLint
import android.app.ActivityManager
import android.app.KeyguardManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.net.wifi.WifiManager
import android.os.BatteryManager
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.provider.Settings
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import app.meinplayer.data.UserStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * Nur auf der Fernbedienung, und nur solange Geräte verbunden sind: Sie liegt immer zuhause und gibt weiter, was Tablet und Fernseher einander verpassen.
 * Dafür muss sie auch mit dunklem Bildschirm antworten. Ohne Vordergrunddienst nimmt Android ihr im Akkubetrieb nach wenigen Minuten das Netz.
 *
 * Das Gespräch selbst führt [app.meinplayer.data.Sync]. Dieser Dienst hält nur die Tür offen:
 * Am Ladekabel bleibt das Gerät wach und hört auch Rundrufe. Im Akkubetrieb darf es schlafen; ein Anruf weckt es, und wach bleibt es nur, bis er zu Ende ist.
 */
@SuppressLint("ForegroundServiceType") // Steht in src/fernbedienung. Die anderen Apps starten ihn nie.
class Vermittler : Service() {
    private var wake: PowerManager.WakeLock? = null
    private var wifi: WifiManager.WifiLock? = null
    private var calls: WifiManager.MulticastLock? = null
    private var listening = false
    /** Nummer des jüngsten Starts. */
    private var last = 0
    private val power = object : BroadcastReceiver() { override fun onReceive(context: Context, intent: Intent) = plugged(intent.action == Intent.ACTION_POWER_CONNECTED) }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // Zuerst melden: Android wartet nur einige Sekunden darauf, und auf einem alten Gerät dauert alles Weitere.
        try {
            ServiceCompat.startForeground(this, ID, notification(), if (Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE else 0)
        } catch (e: RuntimeException) {
            // Nach einem Abbruch startet Android den Dienst manchmal neu, erlaubt ihm den Vordergrund aber nicht. Beim nächsten Öffnen oder Nachsehen klappt es.
            refused(e)
            // Den Anschluss trotzdem öffnen: Am Ladekabel antwortet die App auch ohne den Dienst.
            graph; stopSelf(startId)
            return START_NOT_STICKY
        }
        running = this; last = startId; _on.value = true
        // Wer den Graph anfasst, öffnet damit auch den Anschluss für die anderen Geräte.
        if (!graph.sync.linked) { end(); return START_NOT_STICKY }
        if (!listening) {
            listening = true
            ContextCompat.registerReceiver(this, power, IntentFilter(Intent.ACTION_POWER_CONNECTED).apply { addAction(Intent.ACTION_POWER_DISCONNECTED) }, ContextCompat.RECEIVER_NOT_EXPORTED)
            plugged((registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0) != 0)
        }
        return START_STICKY
    }

    /** Mit Nummer: Kam inzwischen ein neuer Start, bleibt der Dienst. Würde er vor dessen Meldung beendet, beendete Android die App. */
    private fun end() { gone(); stopSelf(last) }
    private fun gone() { if (running === this) { running = null; _on.value = false } }

    override fun onDestroy() {
        gone()
        if (listening) unregisterReceiver(power)
        plugged(false)
        super.onDestroy()
    }

    // Ohne Frist: Am Ladekabel kostet es keinen Akku, und beim Ausstecken oder Beenden ist Schluss.
    @SuppressLint("WakelockTimeout")
    private fun plugged(on: Boolean) {
        if (!on) {
            wake?.takeIf { it.isHeld }?.release(); wifi?.takeIf { it.isHeld }?.release(); calls?.takeIf { it.isHeld }?.release()
            wake = null; wifi = null; calls = null
            return
        }
        if (wake != null) return
        wake = getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "MeinPlayer:vermittler").apply { acquire() }
        val net = applicationContext.getSystemService(WifiManager::class.java) ?: return
        runCatching {
            @Suppress("DEPRECATION")
            wifi = net.createWifiLock(WifiManager.WIFI_MODE_FULL_HIGH_PERF, "MeinPlayer:vermittler").apply { acquire() }
            // Ein eigener: Den anderen gibt der Abgleich frei, sobald die App nicht mehr zu sehen ist.
            calls = net.createMulticastLock("vermittler").apply { acquire() }
        }
    }

    private fun notification(): Notification {
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL, getString(R.string.reach_channel), NotificationManager.IMPORTANCE_LOW).apply { setShowBadge(false) },
        )
        return NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_remote)
            .setContentTitle(getString(R.string.reach_title))
            .setContentText(getString(R.string.reach_text))
            .setStyle(NotificationCompat.BigTextStyle().bigText(getString(R.string.reach_text)))
            .setContentIntent(PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE))
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setSilent(true).setShowWhen(false).setOngoing(true)
            .build()
    }

    companion object {
        private const val ID = 4730
        private const val CHANNEL = "vermittler"
        internal const val WATCH = 4731

        private var running: Vermittler? = null
        private val _on = MutableStateFlow(false)
        /** Läuft der Dienst gerade? */
        val on: StateFlow<Boolean> = _on.asStateFlow()

        /** Folgt der Kopplung: Mit dem ersten verbundenen Gerät geht es los, mit „Abgleich beenden“ ist Schluss. */
        fun follow(context: Context, user: UserStore, scope: CoroutineScope) { scope.launch { user.family.map { it.link != null }.distinctUntilChanged().collect { set(context, it) } } }

        /** Sieht nach, ob der Dienst läuft, wenn er soll. Darf jederzeit gerufen werden. */
        fun tend(context: Context) = set(context, context.graph.sync.linked)

        private fun set(context: Context, linked: Boolean) {
            if (!BuildConfig.REMOTE) return
            watch(context, linked)
            if (!linked) { running?.end(); return }
            if (running != null) return
            try { ContextCompat.startForegroundService(context, Intent(context, Vermittler::class.java)) } catch (e: RuntimeException) { refused(e) }
        }

        /** Aus dem Hintergrund verbietet Android das manchmal. Solange die App lebt, antwortet sie auch ohne den Dienst, nur nicht im Tiefschlaf. */
        private fun refused(e: RuntimeException) {
            if (e !is IllegalStateException && e !is SecurityException) throw e
            Log.i("MeinPlayer", "Vermittler: Android erlaubt den Dienst gerade nicht (${e.javaClass.simpleName})")
        }

        /**
         * Einmal pro Stunde, auch nach einem Neustart: Hat Android die App beendet, weckt die Wache sie wieder. Den Dienst darf sie dabei nur starten, wenn die App vom Stromsparen ausgenommen ist.
         * Sonst antwortet die App danach nur, solange das Gerät wach ist, und der Dienst läuft erst wieder, wenn jemand es benutzt. Nach einem gewöhnlichen Abbruch startet Android ihn ohnehin selbst neu (START_STICKY).
         */
        @SuppressLint("MissingPermission") // Steht in src/fernbedienung. Die anderen Apps kommen nie hierher.
        private fun watch(context: Context, on: Boolean) {
            val jobs = context.getSystemService(JobScheduler::class.java)
            if (!on) jobs.cancel(WATCH)
            else if (jobs.getPendingJob(WATCH) == null) runCatching { jobs.schedule(JobInfo.Builder(WATCH, ComponentName(context, VermittlerWache::class.java)).setPeriodic(3_600_000).setPersisted(true).build()) }
        }

        // ---- Was Android erlaubt ----

        /** Nimmt Android diese App vom Stromsparen aus? */
        fun unlimited(context: Context) = context.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(context.packageName)

        /** Jemand hat in den Android-Einstellungen „Eingeschränkt“ gewählt. */
        fun forbidden(context: Context) = Build.VERSION.SDK_INT >= 28 && context.getSystemService(ActivityManager::class.java).isBackgroundRestricted

        /** Androids eigene Rückfrage. */
        @SuppressLint("BatteryLife") // Die App kommt nicht aus dem Play Store, und ohne Ausnahme gibt sie im Akkubetrieb nicht verlässlich weiter.
        fun askUnlimited(context: Context) { open(context, Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS) }

        /** Mit PIN oder Muster gibt Android nach einem Neustart erst nach dem ersten Entsperren frei, was diese App gespeichert hat. */
        fun locked(context: Context) = context.getSystemService(KeyguardManager::class.java).isDeviceSecure

        fun openApp(context: Context) { open(context, Settings.ACTION_APPLICATION_DETAILS_SETTINGS) }

        private fun open(context: Context, action: String) {
            runCatching { context.startActivity(Intent(action, "package:${context.packageName}".toUri())) }.onFailure { HomeRole.open(context, Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS) }
        }
    }
}

/** Wie weit auf die Fernbedienung Verlass ist, wenn ihr Bildschirm dunkel ist. */
enum class Reach {
    FORBIDDEN, STOPPED, CHARGING, ALWAYS;
    companion object { fun of(forbidden: Boolean, on: Boolean, unlimited: Boolean) = if (forbidden) FORBIDDEN else if (!on) STOPPED else if (unlimited) ALWAYS else CHARGING }
}

/** Nach dem Einschalten und nach einem Update der App. */
class VermittlerStart : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) { if (intent.action == Intent.ACTION_BOOT_COMPLETED || intent.action == Intent.ACTION_MY_PACKAGE_REPLACED) Vermittler.tend(context) }
}

class VermittlerWache : JobService() {
    override fun onStartJob(params: JobParameters): Boolean { Vermittler.tend(this); return false }
    override fun onStopJob(params: JobParameters) = false
}
