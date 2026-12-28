package app.meinplayer.playback

import app.meinplayer.data.Tv
import kotlinx.coroutines.flow.MutableStateFlow

/** Am Fernseher gibt es nichts zu übertragen: Die Box spielt selbst. */
object NoCast : CastTarget {
    override var listener: CastTarget.Listener? = null
    override val available = MutableStateFlow(false)
    override val device = MutableStateFlow<String?>(null)
    override val state = MutableStateFlow(CastState())
    override val workedRoute: Route? = null
    override val found = MutableStateFlow(emptyList<Tv>())
    override fun discover(on: Boolean) = Unit
    override fun select(tv: Tv) = Unit
    override fun load(item: Playable, sources: List<CastSource>, startMs: Long, owner: String, line: String?, quick: Boolean) = Unit
    override fun setPlaying(play: Boolean) = Unit
    override fun seekTo(positionMs: Long) = Unit
    override fun stop() = Unit
    override fun disconnect() = Unit
    override fun refreshPosition() = Unit
    override var volume = 0f
    override var muted = false
}
