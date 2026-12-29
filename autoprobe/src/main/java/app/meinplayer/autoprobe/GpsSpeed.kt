package app.meinplayer.autoprobe

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Looper
import android.os.SystemClock

/** Woher das Tempo kommt; in den Tests erfunden. */
interface SpeedSource {
    /** Meldet km/h. Falsch, wenn es nichts zu hören gibt, etwa ohne Erlaubnis. */
    fun start(onKmh: (Float) -> Unit): Boolean
    fun stop()
}

fun Context.gpsAllowed() = checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED

/** Liest vom GPS nur das Tempo. Der Ort wird weder gespeichert noch weitergegeben. */
class GpsSpeed(private val context: Context) : SpeedSource {
    private val manager = context.getSystemService(LocationManager::class.java)
    private var listener: LocationListener? = null

    override fun start(onKmh: (Float) -> Unit): Boolean {
        stop()
        if (!context.gpsAllowed()) return false
        val heard = object : LocationListener {
            override fun onLocationChanged(it: Location) {
                val age = SystemClock.elapsedRealtimeNanos() - it.elapsedRealtimeNanos
                if (it.hasSpeed() && age < 2_000_000_000L) onKmh(it.speed * 3.6f) // eine alte Messung sagt nichts über jetzt
            }
            override fun onProviderDisabled(provider: String) = Unit
            override fun onProviderEnabled(provider: String) = Unit
        }
        return try {
            manager.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1_000, 0f, heard, Looper.getMainLooper())
            listener = heard; true
        } catch (_: SecurityException) { false } catch (_: IllegalArgumentException) { false } // entzogene Erlaubnis oder Gerät ohne GPS
    }
    override fun stop() { listener?.let(manager::removeUpdates); listener = null }
}
