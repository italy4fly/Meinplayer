package app.meinplayer.auto

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.IBinder
import android.os.RemoteException
import android.os.UserManager
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.meinplayer.draht.Draht
import app.meinplayer.draht.Ear
import app.meinplayer.draht.Hello
import app.meinplayer.draht.Host
import app.meinplayer.draht.HostProxy
import app.meinplayer.draht.ICarHost
import app.meinplayer.draht.No
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** Wie es um die Haupt-App steht. @param again Beschriftung des Knopfs, der gleich nochmals nachsieht; null = keiner */
enum class Tie(val text: String, val again: String? = null) {
    SEARCHING("MeinPlayer lädt noch. Das dauert einen Moment."),
    READY(""),
    MISSING("MeinPlayer ist auf diesem Handy nicht installiert."),
    HOST_TOO_OLD("MeinPlayer auf dem Handy ist zu alt fürs Auto. Aktualisiere die App am Handy.", "Nochmal prüfen"),
    CAR_TOO_OLD("MeinPlayer Auto ist zu alt. Aktualisiere die App am Handy.", "Nochmal prüfen"),
    MISMATCH("Die beiden Apps passen nicht zusammen. Installiere beide aus derselben Quelle."),
    RESTARTING("MeinPlayer auf dem Handy startet gerade neu.", "Nochmal"),
    LOCKED("Entsperre dein Handy einmal, dann geht es weiter.", "Nochmal"),
}

/** Wer den Draht gerade braucht. Alles kommt auf dem Hauptfaden an. */
interface LinkUser {
    /** [Link.tie] ist neu. Ohne [Link.host] gilt auch kein Ticket mehr. */
    fun tied()
    fun changed()
    fun ended(ticket: String, no: No) = Unit
}

/** Der eine Draht der App. Die Seite im Auto und die am Handy teilen ihn sich, damit die Haupt-App nur ein Gegenüber kennt. */
abstract class Link {
    var tie by mutableStateOf(Tie.SEARCHING); private set
    var host: Host? = null; private set
    private val users = LinkedHashSet<LinkUser>()

    fun hold(user: LinkUser) { if (users.add(user) && users.size == 1) connect() else user.tied() }
    /** @param after wird noch abgewartet, damit die letzte Stelle sicher drüben ankommt */
    fun drop(user: LinkUser, after: Job? = null) { if (users.remove(user) && users.isEmpty()) { host = null; tie = Tie.SEARCHING; disconnect(after) } }

    protected fun now(tie: Tie, host: Host? = null) { if (tie == this.tie && host === this.host) return; this.tie = tie; this.host = host; users.toList().forEach { it.tied() } }
    protected fun heardChanged() = users.toList().forEach { it.changed() }
    protected fun heardEnded(ticket: String, no: No) = users.toList().forEach { it.ended(ticket, no) }

    protected abstract fun connect()
    protected abstract fun disconnect(after: Job?)
    /** Gleich nachsehen statt beim nächsten Mal. */
    abstract fun retry()
}

/** Bindet den Dienst der Haupt-App, solange jemand ihn braucht. Startet dort nichts und hält hier nichts wach. */
class BoundLink(private val context: Context, private val scope: CoroutineScope, private val io: CoroutineDispatcher) : Link() {
    private var wire: Wire? = null
    private var looking: Job? = null

    override fun connect() = retry()
    /** Sieht immer wieder nach: Die Haupt-App kann auch jetzt erst installiert, aktualisiert oder entsperrt werden. */
    override fun retry() { looking?.cancel(); looking = scope.launch { while (true) { if (host == null) wire?.greet() ?: bind(); delay(LOOK_MS) } } }
    override fun disconnect(after: Job?) {
        looking?.cancel(); val old = wire ?: return; wire = null
        if (after == null) old.release() else scope.launch { withTimeoutOrNull(CLOSE_MS) { after.join() }; old.release() }
    }

    private fun bind() {
        obstacle(context)?.let { return now(it) }
        val new = Wire(); wire = new
        // Die Haupt-App soll so lange ans Netz dürfen, wie die Seite hier zu sehen ist, auch bei dunklem Handy.
        val flags = Context.BIND_AUTO_CREATE or Context.BIND_IMPORTANT or Context.BIND_INCLUDE_CAPABILITIES
        val bound = try { context.bindService(INTENT, new, flags) } catch (_: SecurityException) { new.release(); wire = null; return now(Tie.MISMATCH) }
        if (!bound) { new.release(); wire = null; now(Tie.RESTARTING) }
    }

    private inner class Wire : ServiceConnection, Ear {
        private var door: Host? = null
        private var greeting = false
        private var released = false
        private val current get() = wire === this

        fun greet() {
            val host = door ?: return; if (greeting) return; greeting = true
            scope.launch {
                val tie = try {
                    when (withContext(io) { host.hello(Draht.PROTOCOL, this@Wire) }.fit()) { Hello.Fit.YES -> Tie.READY; Hello.Fit.HOST_TOO_OLD -> Tie.HOST_TOO_OLD; Hello.Fit.CAR_TOO_OLD -> Tie.CAR_TOO_OLD }
                } catch (_: RemoteException) { Tie.RESTARTING } catch (_: SecurityException) { Tie.MISMATCH }
                greeting = false
                if (current && door === host) now(tie, host.takeIf { tie == Tie.READY })
            }
        }
        fun release() { if (released) return; released = true; try { context.unbindService(this) } catch (_: IllegalArgumentException) { } }

        override fun onServiceConnected(name: ComponentName, service: IBinder) { if (!current || name.packageName != Draht.HOST) return; door = HostProxy(ICarHost.Stub.asInterface(service)); greet() }
        // Abgestürzt: Android startet den Dienst von selbst wieder und ruft dann onServiceConnected.
        override fun onServiceDisconnected(name: ComponentName) { door = null; greeting = false; if (current) now(Tie.RESTARTING) }
        // Aktualisiert: Diese Bindung kommt nie wieder.
        override fun onBindingDied(name: ComponentName) { release(); if (!current) return; wire = null; now(Tie.RESTARTING); retry() }
        override fun onNullBinding(name: ComponentName) { release(); if (!current) return; wire = null; now(Tie.HOST_TOO_OLD) }

        override fun changed() { scope.launch { if (current) heardChanged() } }
        override fun ended(ticket: String, no: No) { scope.launch { if (current) heardEnded(ticket, no) } }
    }

    companion object {
        private const val LOOK_MS = 5_000L
        private const val CLOSE_MS = 3_000L
        private val INTENT = Intent().setComponent(ComponentName(Draht.HOST, Draht.SERVICE))

        /** Was sich schon ohne Bindung sagen lässt. Nur die echte, gleich unterschriebene Haupt-App kommt in Frage. */
        internal fun obstacle(context: Context): Tie? {
            val p = context.packageManager
            try { p.getPackageInfo(Draht.HOST, 0) } catch (_: PackageManager.NameNotFoundException) { return Tie.MISSING }
            if (!context.getSystemService(UserManager::class.java).isUserUnlocked) return Tie.LOCKED
            if (p.checkSignatures(context.packageName, Draht.HOST) != PackageManager.SIGNATURE_MATCH) return Tie.MISMATCH
            val service = p.resolveService(INTENT, 0)?.serviceInfo ?: return Tie.HOST_TOO_OLD
            return Tie.MISMATCH.takeIf { service.packageName != Draht.HOST || service.permission != Draht.PERMISSION }
        }
    }
}
