package app.meinplayer.autoprobe

import android.app.Application
import android.content.Context
import android.os.SystemClock

class ProbeApp : Application() {
    val store by lazy { Store(this) }
    /** Lebt so lange wie die App: Schliessen und neu öffnen hebt die Sperre nicht auf. */
    val lock by lazy { SpeedLock(clock) }

    // Nur die Tests tauschen diese Teile aus.
    var clock: () -> Long = SystemClock::elapsedRealtime
    var speed: (Context) -> SpeedSource = ::GpsSpeed
    var film: (Context, (String) -> Unit, (String) -> Unit) -> Film = ::ExoFilm
}

val Context.probe get() = applicationContext as ProbeApp
