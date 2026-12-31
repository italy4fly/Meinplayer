package app.meinplayer.draht

import android.os.ParcelFileDescriptor
import android.os.RemoteException

/**
 * Das Ende in der Haupt-App.
 * @param check läuft vor jedem Aufruf auf dem Faden des Aufrufers und wirft [SecurityException], wenn er hier nichts verloren hat
 * @param fault Was drinnen schiefging, bleibt drinnen: Android reicht sonst den Text einer Ausnahme hinüber, und darin könnte eine Adresse stehen.
 */
class HostStub(private val host: Host, private val check: () -> Unit, private val fault: (Throwable) -> Unit) : ICarHost.Stub() {
    private inline fun <T> safely(what: () -> T): T {
        check()
        return try { what() } catch (e: Exception) { fault(e); throw IllegalStateException(FAULT) }
    }

    override fun hello(protocol: Int, callback: ICarCallback) = safely { Draht.encode(host.hello(protocol, Caller(callback))) }
    override fun home() = safely { Draht.encode(host.home()) }
    override fun rows(area: String) = safely { Draht.encode(host.rows(Area.valueOf(area))) }
    override fun movie(id: Int) = safely { Draht.encode(host.movie(id)) }
    override fun episodes(series: Int, season: Int, from: Int, phone: Boolean) = safely { Draht.encode(host.episodes(series, season, from, phone)) }
    override fun channels(group: String?, from: Int) = safely { Draht.encode(host.channels(group, from)) }
    override fun picture(key: String, width: Int) = safely { host.picture(key, width) }
    override fun start(wish: String) = safely { Draht.encode(host.start(Draht.decode(wish))) }
    override fun again(ticket: String, at: Long, hitch: String) = safely { Draht.encode(host.again(ticket, at, Hitch.entries.firstOrNull { it.name == hitch } ?: Hitch.LOST)) }
    override fun open(ticket: String, part: Int, position: Long, length: Long) = safely {
        host.open(ticket, part, position, length).let { s -> Opened().apply { data = s.data; this.length = s.length; why = s.why?.name } }
    }
    override fun report(ticket: String, at: Long, duration: Long, state: String) = safely { Draht.encode(host.report(ticket, at, duration, State.entries.firstOrNull { it.name == state } ?: State.LOADING)) }
    override fun stop(ticket: String?, at: Long, duration: Long, finished: Boolean) = safely { host.stop(ticket, at, duration, finished) }
    override fun child(profile: String) = safely { Draht.encode(host.child(profile)) }

    /** Ist die Auto-App weg, merkt das der Dienst selbst; hier ist es kein Fehler. */
    private class Caller(private val to: ICarCallback) : Ear {
        override fun ended(ticket: String, no: No) { try { to.ended(ticket, Draht.encode(no)) } catch (_: RemoteException) { } }
        override fun changed() { try { to.changed() } catch (_: RemoteException) { } }
    }

    companion object { const val FAULT = "Fehler" }
}

/** Das Ende in der Auto-App. Wirft nur [RemoteException] (Haupt-App weg oder dort ging etwas schief) und [SecurityException] (die beiden Apps passen nicht zusammen). */
class HostProxy(private val wire: ICarHost) : Host {
    private inline fun <T> call(what: () -> T): T = try { what() } catch (e: RemoteException) { throw e } catch (e: SecurityException) { throw e } catch (e: RuntimeException) { throw RemoteException(e.javaClass.simpleName) }

    override fun hello(protocol: Int, ear: Ear): Hello = call { Draht.decode(wire.hello(protocol, Listener(ear))) }
    override fun home(): Home = call { Draht.decode(wire.home()) }
    override fun rows(area: Area): Rows = call { Draht.decode(wire.rows(area.name)) }
    override fun movie(id: Int): Film = call { Draht.decode(wire.movie(id)) }
    override fun episodes(series: Int, season: Int, from: Int, phone: Boolean): Episodes = call { Draht.decode(wire.episodes(series, season, from, phone)) }
    override fun channels(group: String?, from: Int): Channels = call { Draht.decode(wire.channels(group, from)) }
    override fun picture(key: String, width: Int): ParcelFileDescriptor? = call { wire.picture(key, width) }
    override fun start(wish: Wish): Start = call { Draht.decode(wire.start(Draht.encode(wish))) }
    override fun again(ticket: String, at: Long, hitch: Hitch): Start = call { Draht.decode(wire.again(ticket, at, hitch.name)) }
    override fun open(ticket: String, part: Int, position: Long, length: Long): Source = call { wire.open(ticket, part, position, length).let { o -> Source(o.data, o.length, o.why?.let(::whyOf)) } }
    override fun report(ticket: String, at: Long, duration: Long, state: State): Go = call { Draht.decode(wire.report(ticket, at, duration, state.name)) }
    override fun stop(ticket: String?, at: Long, duration: Long, finished: Boolean) = call { wire.stop(ticket, at, duration, finished) }
    override fun child(profile: String): Home = call { Draht.decode(wire.child(profile)) }

    private class Listener(private val ear: Ear) : ICarCallback.Stub() {
        override fun ended(ticket: String, no: String) = ear.ended(ticket, try { Draht.decode(no) } catch (_: IllegalArgumentException) { No() })
        override fun changed() = ear.changed()
    }
}
