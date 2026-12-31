package app.meinplayer.auto

import android.app.Application
import android.content.Context
import android.os.SystemClock
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

class CarApp : Application() {
    val store by lazy { Store(this) }
    /** Lebt so lange wie die App: Schliessen und neu öffnen hebt die Sperre nicht auf. */
    val lock by lazy { SpeedLock(clock) }
    /** Überlebt die Seite, damit die letzte Stelle auch beim Schliessen noch zur Haupt-App kommt. */
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    val link by lazy { wire(this) }

    // Nur die Tests tauschen diese Teile aus.
    var clock: () -> Long = SystemClock::elapsedRealtime
    var speed: (Context) -> SpeedSource = ::GpsSpeed
    var film: (Context, (String) -> Unit) -> Film = ::ExoFilm
    /** Hier wird mit der Haupt-App gesprochen, nie auf dem Hauptfaden: Jede Antwort darf dauern. */
    var io: CoroutineDispatcher = Dispatchers.IO
    var wire: (CarApp) -> Link = { BoundLink(it, it.scope, it.io) }
}

val Context.car get() = applicationContext as CarApp
