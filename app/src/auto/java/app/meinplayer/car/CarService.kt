package app.meinplayer.car

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Binder
import android.os.IBinder
import app.meinplayer.draht.Draht
import app.meinplayer.draht.HostStub
import app.meinplayer.graph

/**
 * Hier meldet sich MeinPlayer Auto. Kein Vordergrunddienst und keine Benachrichtigung: Er lebt nur, solange die Seite im Auto offen ist.
 * Löst sie sich oder stirbt sie, ruft Android [onUnbind].
 */
class CarService : Service() {
    private val host by lazy { CarHost(graph) }

    override fun onBind(intent: Intent?): IBinder = HostStub(host, { admit(this) }) { e ->
        // Nur die Art des Fehlers: In den Meldungen selbst stehen Adresse und Zugang.
        android.util.Log.w("MeinPlayer", "Auto: " + e.javaClass.simpleName)
    }

    override fun onUnbind(intent: Intent?): Boolean { host.close(); return false }

    companion object {
        /** Nur die eigene Auto-App, und nur gleich unterschrieben. Läuft bei jedem Aufruf auf dessen Faden, nicht beim Binden: Dort wäre der Aufrufer Android. */
        internal fun admit(context: Context, uid: Int = Binder.getCallingUid()) {
            val p = context.packageManager
            if (p.getPackagesForUid(uid)?.contains(Draht.CAR) != true || p.checkSignatures(Draht.CAR, context.packageName) != PackageManager.SIGNATURE_MATCH) throw SecurityException("Nur für MeinPlayer Auto")
        }
    }
}
