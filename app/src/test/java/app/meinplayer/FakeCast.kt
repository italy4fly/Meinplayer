package app.meinplayer

import app.meinplayer.core.SamsungInfo
import app.meinplayer.core.TvKey
import app.meinplayer.core.TvLink
import app.meinplayer.core.TvProblem
import app.meinplayer.data.Tv
import app.meinplayer.data.TvControl
import app.meinplayer.playback.GoogleTvPairing
import app.meinplayer.playback.TvLinks
import kotlinx.coroutines.CompletableDeferred
import app.meinplayer.playback.CastSource
import app.meinplayer.playback.CastState
import app.meinplayer.playback.CastTarget
import app.meinplayer.playback.Playable
import app.meinplayer.playback.RemoteMedia
import app.meinplayer.playback.Route
import app.meinplayer.playback.Status
import kotlinx.coroutines.flow.MutableStateFlow

/** Ein Fernseher, der tut, was der Test will. */
class FakeCast : CastTarget {
    override var listener: CastTarget.Listener? = null
    override val available = MutableStateFlow(false)
    override val device = MutableStateFlow<String?>(null)
    override val state = MutableStateFlow(CastState())
    override var workedRoute: Route? = null
    override var volume = 0.5f

    data class Load(val item: Playable, val sources: List<CastSource>, val startMs: Long, val owner: String, val line: String? = null, val quick: Boolean = false)
    val loads = mutableListOf<Load>()
    var stopped = 0

    override var muted = false
    override val found = MutableStateFlow<List<Tv>>(emptyList())
    var searching = false
    /** Das Gerät, mit dem sich die App verbinden will. */
    val selected = mutableListOf<Tv>()
    override fun discover(on: Boolean) { searching = on }
    override fun select(tv: Tv) { selected += tv }

    fun connect(running: RemoteMedia? = null, name: String = "Wohnzimmer TV") { device.value = name; listener?.onConnected(running) }
    fun drop(positionMs: Long) { device.value = null; state.value = CastState(); listener?.onDisconnected(positionMs) }

    override fun load(item: Playable, sources: List<CastSource>, startMs: Long, owner: String, line: String?, quick: Boolean) {
        loads += Load(item, sources, startMs, owner, line, quick)
        state.value = CastState(Status.LOADING, startMs)
    }
    var gaveUp = 0
    override fun giveUp() { gaveUp++ }
    override fun setPlaying(play: Boolean) { state.value = state.value.copy(status = if (play) Status.PLAYING else Status.PAUSED) }
    override fun seekTo(positionMs: Long) { state.value = state.value.copy(positionMs = positionMs) }
    override fun stop() { stopped++; state.value = CastState() }
    override fun disconnect() { if (device.value != null) drop(state.value.positionMs) }
    override fun refreshPosition() = Unit
}

/** Fernseher im Heimnetz, die auf direkte Tasten hören. */
class FakeLinks : TvLinks {
    var samsungs = listOf<SamsungInfo>()
    var allowed = CompletableDeferred(true)
    var reachable = true
    var hold: CompletableDeferred<Unit>? = null
    /** Was am Fernseher ankam. */
    val pressed = java.util.concurrent.CopyOnWriteArrayList<String>()
    val opened = java.util.concurrent.CopyOnWriteArrayList<TvControl>()

    override suspend fun samsungs() = samsungs
    override suspend fun allow(info: SamsungInfo): TvControl {
        if (!allowed.await()) throw TvProblem(TvProblem.Reason.NOT_ALLOWED)
        return TvControl(TvControl.Kind.SAMSUNG, info.id, info.name, info.host, info.mac, "schluessel")
    }
    override suspend fun pair(tv: Tv, host: String) = object : GoogleTvPairing {
        private var closed = false
        override suspend fun finish(code: String): TvControl {
            kotlinx.coroutines.delay(300)
            if (closed) throw TvProblem(TvProblem.Reason.UNREACHABLE)
            if (code != "4F21AB") throw TvProblem(TvProblem.Reason.WRONG_CODE)
            return TvControl(TvControl.Kind.GOOGLE_TV, tv.id, tv.name, host)
        }
        override fun close() { closed = true }
    }
    override fun open(control: TvControl, onToken: (String) -> Unit): TvLink {
        opened += control
        return object : TvLink {
            private fun arrive(what: String) { if (reachable && samsungs.none { it.id == control.id && it.host != control.host }) pressed += what else throw TvProblem(TvProblem.Reason.UNREACHABLE) }
            override suspend fun press(key: TvKey) { hold?.await(); arrive(key.name) }
            // Wecken geht auch, wenn der Fernseher nicht antwortet.
            override suspend fun power(off: Boolean) { if (off) arrive("OFF") else pressed += "POWER" }
            override fun close() = Unit
        }
    }
}
