package app.meinplayer.playback

import kotlinx.coroutines.Deferred
import kotlinx.coroutines.CompletableDeferred
import android.content.Context
import app.meinplayer.core.AndroidTv
import app.meinplayer.core.SamsungInfo
import app.meinplayer.core.SamsungTv
import app.meinplayer.core.TvIdentity
import app.meinplayer.core.TvKey
import app.meinplayer.core.TvLink
import app.meinplayer.core.TvProblem
import app.meinplayer.data.Tv
import app.meinplayer.data.TvControl
import app.meinplayer.data.UserStore
import app.meinplayer.data.guarded
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import java.io.File

/** Verbindungen ins Heimnetz; in Tests ausgetauscht. */
interface TvLinks {
    suspend fun samsungs(): List<SamsungInfo>
    /** Fragt am Fernseher um Erlaubnis und liefert danach, was zu merken ist. */
    suspend fun allow(info: SamsungInfo): TvControl
    /** Lässt Google TV einen Code anzeigen. Die Antwort nimmt den Code entgegen. */
    suspend fun pair(tv: Tv, host: String): GoogleTvPairing
    fun open(control: TvControl, onToken: (String) -> Unit): TvLink
}

interface GoogleTvPairing {
    suspend fun finish(code: String): TvControl
    fun close()
}

class HomeTvLinks(private val context: Context, private val http: OkHttpClient) : TvLinks {
    private val lock = Any()
    private var identity: TvIdentity? = null
    private suspend fun identity() = withContext(Dispatchers.IO) { load() }
    private fun load() = synchronized(lock) { identity ?: TvIdentity.load(File(context.filesDir, "googletv.key")).also { identity = it } }

    override suspend fun samsungs(): List<SamsungInfo> = LanAddress.find(context)?.let { SamsungTv.find(http, it) }.orEmpty()

    override suspend fun allow(info: SamsungInfo): TvControl {
        var token: String? = null
        val tv = SamsungTv(http, info.host, info.mac, null) { token = it }
        try { tv.allow() } finally { tv.close() }
        return TvControl(TvControl.Kind.SAMSUNG, info.id, info.name, info.host, info.mac, token)
    }

    override suspend fun pair(tv: Tv, host: String): GoogleTvPairing {
        val pairing = AndroidTv.Pairing.start(host, identity())
        return object : GoogleTvPairing {
            override suspend fun finish(code: String): TvControl {
                pairing.finish(code)
                return TvControl(TvControl.Kind.GOOGLE_TV, tv.id, tv.name, host)
            }
            override fun close() = pairing.close()
        }
    }

    override fun open(control: TvControl, onToken: (String) -> Unit): TvLink = when (control.kind) {
        TvControl.Kind.SAMSUNG -> SamsungTv(http, control.host, control.mac, control.token, onToken = onToken)
        TvControl.Kind.GOOGLE_TV -> AndroidTv(control.host, load())
    }
}

/** Lautstärke, Stumm und Ein/Aus direkt am Fernseher. Die Tasten kommen der Reihe nach an. */
class TvButtons(private val user: UserStore, private val cast: CastTarget, val links: TvLinks, private val scope: CoroutineScope) {
    /** Womit sich der eingestellte Fernseher steuern lässt; null = noch nicht eingerichtet. */
    val control: TvControl? get() = user.family.value.let { it.controls[it.tv?.id] }

    private val _problems = MutableSharedFlow<String>(extraBufferCapacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    /** Verständliche Meldungen für die Anzeige. */
    val problems = _problems.asSharedFlow()

    private var link: Pair<TvControl, TvLink>? = null
    private var searchedAt = 0L
    private var poweredAt = 0L

    // Kurz halten: Nach dem Loslassen soll die Lautstärke nicht weiterlaufen.
    private class Action(val power: Boolean = false, val run: suspend (TvLink) -> Unit) { val done = CompletableDeferred<Unit>() }
    private val keys = Channel<Action>(3)

    init {
        scope.launch {
            for (key in keys) {
                var next: Action? = key
                while (next != null) {
                    val now: Action = next
                    var left: Action? = null
                    // Scheitert eine Taste ganz unerwartet, muss die nächste trotzdem ankommen und niemand vergeblich warten.
                    try { guarded { left = run(now) } } finally { now.done.complete(Unit) }
                    next = left
                }
            }
        }
    }

    fun press(key: TvKey) { keys.trySend(Action { it.press(key) }) }

    /** Zweimal kurz hintereinander hieße aus und gleich wieder an. Das Ergebnis ist fertig, sobald der Befehl angekommen oder gescheitert ist. */
    fun power(off: Boolean): Deferred<Unit>? {
        val now = System.nanoTime()
        if (poweredAt != 0L && now - poweredAt < 1_500_000_000) return null
        poweredAt = now
        val action = Action(true) { it.power(off) }
        scope.launch { keys.send(action) }
        return action.done
    }

    /** Im Ruhezustand keine Verbindung halten; das kostet nur Akku. */
    fun rest() { if (link != null) scope.launch { keys.send(Action { it.close() }) } }

    /** Liefert, was trotz eines Fehlers noch zu tun ist. */
    private suspend fun run(action: Action): Action? {
        val control = control ?: return null
        try {
            try {
                withContext(Dispatchers.IO) { action.run(open(control)) }
            } catch (e: TvProblem) {
                if (e.reason != TvProblem.Reason.UNREACHABLE) throw e
                // Der Router vergibt manchmal neue Adressen.
                val moved = withContext(Dispatchers.IO) { relocate(control) } ?: throw e
                user.family.value.tv?.let { user.setControl(it.id, moved) }
                withContext(Dispatchers.IO) { action.run(open(moved)) }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            close()
            // Lautstärketasten, die sich inzwischen angestaut haben, würden nur dieselbe Meldung bringen. Einschalten kann aber helfen.
            var power: Action? = null
            while (true) { val waiting = keys.tryReceive().getOrNull() ?: break; if (waiting.power) power = waiting }
            if (power != null) return power
            _problems.tryEmit(
                if ((e as? TvProblem)?.reason != TvProblem.Reason.NOT_ALLOWED) "${control.name} antwortet nicht. Ist das Gerät an und im selben WLAN?"
                else "${control.name} lässt die Fernbedienung nicht mehr zu. Richte „Lautstärke und Ausschalten“ in den Einstellungen neu ein.",
            )
        }
        return null
    }

    private fun open(control: TvControl): TvLink {
        link?.let { (known, link) -> if (known.copy(token = null) == control.copy(token = null)) return link }
        close()
        val tvId = user.family.value.tv?.id
        return links.open(control) { token -> scope.launch { if (tvId != null) user.family.value.controls[tvId]?.takeIf { it.id == control.id }?.let { user.setControl(tvId, it.copy(token = token)) } } }
            .also { link = control to it }
    }

    private suspend fun relocate(control: TvControl): TvControl? {
        val host = when (control.kind) {
            TvControl.Kind.GOOGLE_TV -> cast.found.value.firstOrNull { it.id == control.id }?.host
            TvControl.Kind.SAMSUNG -> {
                if (searchedAt != 0L && System.nanoTime() - searchedAt < 60_000_000_000) return null
                searchedAt = System.nanoTime()
                links.samsungs().firstOrNull { it.id == control.id }?.host
            }
        }
        return host?.takeIf { it != control.host }?.let { control.copy(host = it) }
    }

    private fun close() { link?.second?.close(); link = null }
}
