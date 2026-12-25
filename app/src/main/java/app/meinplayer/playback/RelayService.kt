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

/** Hält Handy und WLAN wach, solange der Stream über das Handy zum Fernseher läuft. */
class RelayService : Service() {
    private var wake: PowerManager.WakeLock? = null
    private var wifi: WifiManager.WifiLock? = null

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
        wake?.takeIf { it.isHeld }?.release()
        wifi?.takeIf { it.isHeld }?.release()
        super.onDestroy()
    }

    private fun acquire() {
        if (wake == null) {
            wake = getSystemService(PowerManager::class.java)
                .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "MeinPlayer:relay").apply { acquire(6 * 60 * 60_000L) }
        }
        if (wifi == null) {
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

    companion object {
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

        fun start(context: Context, device: String?) {
            stopRequested = false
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
