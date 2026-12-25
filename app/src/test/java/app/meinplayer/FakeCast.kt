package app.meinplayer

import app.meinplayer.data.Tv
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

    data class Load(val item: Playable, val sources: List<CastSource>, val startMs: Long, val owner: String)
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

    override fun load(item: Playable, sources: List<CastSource>, startMs: Long, owner: String) {
        loads += Load(item, sources, startMs, owner)
        state.value = CastState(Status.LOADING, startMs)
    }
    override fun setPlaying(play: Boolean) { state.value = state.value.copy(status = if (play) Status.PLAYING else Status.PAUSED) }
    override fun seekTo(positionMs: Long) { state.value = state.value.copy(positionMs = positionMs) }
    override fun stop() { stopped++; state.value = CastState() }
    override fun disconnect() { if (device.value != null) drop(state.value.positionMs) }
    override fun refreshPosition() = Unit
}
