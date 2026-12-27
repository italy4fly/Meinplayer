package app.meinplayer.playback

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import app.meinplayer.MainActivity
import app.meinplayer.R
import app.meinplayer.graph

/**
 * Läuft, solange etwas auf dem Fernseher läuft: Ohne Vordergrunddienst verschläft ein liegendes Gerät Timer, Sendeschluss und nächste Folge.
 * Wie wach es dafür bleibt, bestimmt [hold].
 */
class RelayService : Service() {
    private var wake: PowerManager.WakeLock? = null
    private var wifi: WifiManager.WifiLock? = null

    override fun onCreate() { super.onCreate(); running = this }

    override fun onBind(intent: Intent?): IBinder? = null

    // Der Typ steht im Manifest. Der TV-App fehlt der Dienst ganz, weil sie nichts überträgt – das hält Lint dort für einen Fehler.
    @SuppressLint("ForegroundServiceType")
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            // Reihenfolge ist egal: stop() beendet über die Cast-Steuerung auch diesen Dienst.
            graph.player.stop()
            stopSelf()
            return START_NOT_STICKY
        }
        val type = if (Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK else 0
        ServiceCompat.startForeground(this, ID, notification(intent?.getStringExtra(EXTRA_DEVICE) ?: "TV"), type)
        pending = (pending - 1).coerceAtLeast(0)
        if (stopRequested && pending == 0) stopSelf() else acquire()
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        if (running === this) running = null
        free()
        super.onDestroy()
    }

    private fun free(all: Boolean = true) {
        wifi?.takeIf { it.isHeld }?.release()
        wifi = null
        if (!all) return
        wake?.takeIf { it.isHeld }?.release()
        wake = null
    }

    // Ohne Frist: Ein Fernseher läuft auch einmal den ganzen Tag. Die Sperre endet mit dem Dienst.
    @SuppressLint("WakelockTimeout")
    private fun acquire() {
        free(all = level == Hold.NONE)
        if (level != Hold.NONE && wake == null) {
            wake = getSystemService(PowerManager::class.java)
                .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "MeinPlayer:relay").apply { acquire() }
        }
        if (level == Hold.STREAM) {
            @Suppress("DEPRECATION")
            wifi = applicationContext.getSystemService(WifiManager::class.java)
                .createWifiLock(WifiManager.WIFI_MODE_FULL_HIGH_PERF, "MeinPlayer:relay").apply { acquire() }
        }
    }

    private fun notification(device: String): Notification {
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel(CHANNEL, getString(R.string.relay_channel), NotificationManager.IMPORTANCE_LOW))
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val stop = PendingIntent.getService(this, 1, Intent(this, RelayService::class.java).setAction(ACTION_STOP), PendingIntent.FLAG_IMMUTABLE)
        return NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_cast_connected)
            .setContentTitle(getString(R.string.relay_title, device))
            .setContentText(getString(R.string.relay_text))
            .setContentIntent(open)
            .addAction(R.drawable.ic_stop, getString(R.string.relay_stop), stop)
            .setOngoing(true)
            .build()
    }

    /** NONE: nur am Leben bleiben. AWAKE: Prozessor wach. STREAM: dazu volles WLAN, weil das Bild durch dieses Gerät läuft. */
    enum class Hold { NONE, AWAKE, STREAM }

    companion object {
        private var running: RelayService? = null
        private var level = Hold.STREAM

        val active get() = running != null || pending > 0

        fun hold(level: Hold) { if (this.level != level || level == Hold.STREAM) { this.level = level; running?.acquire() } }

        private const val ID = 4711
        private const val CHANNEL = "relay"
        private const val ACTION_STOP = "app.meinplayer.STOP_RELAY"
        private const val EXTRA_DEVICE = "device"

        /*
         * Android beendet die App, wenn ein angeforderter Vordergrunddienst gestoppt wird, bevor er sich gemeldet hat.
         * Deshalb wartet ein Stopp, bis alle Starts angekommen sind. Alles läuft auf dem Hauptthread.
         */
        private var pending = 0
        private var stopRequested = false

        fun start(context: Context, device: String?, level: Hold = Hold.STREAM) {
            stopRequested = false
            hold(level)
            try {
                context.startForegroundService(Intent(context, RelayService::class.java).putExtra(EXTRA_DEVICE, device))
                pending++
            } catch (_: IllegalStateException) {
                // Aus dem Hintergrund verboten (Android 12+). Das Relay läuft trotzdem, solange der Prozess lebt.
            }
        }

        fun stop(context: Context) {
            if (pending > 0) stopRequested = true else context.stopService(Intent(context, RelayService::class.java))
        }
    }
}
