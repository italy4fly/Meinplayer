package app.meinplayer.auto

import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.meinplayer.draht.Draht
import app.meinplayer.draht.Ear
import app.meinplayer.draht.FakeHost
import app.meinplayer.draht.Host
import app.meinplayer.draht.No
import app.meinplayer.draht.Play
import kotlinx.coroutines.Job
import org.robolectric.Shadows.shadowOf
import java.time.Duration

class FakeFilm : Film {
    override var ear: FilmEar? = null
    override var playing by mutableStateOf(false)
    override var loading by mutableStateOf(false)
    override var positionMs = 0L
    override var durationMs = 90_000L
    override val size = "1280 × 720"
    override var dropped = 0
    var open = false
    var starts = 0
    var seeks = 0
    val opened = mutableListOf<Play>()
    override fun open(play: Play, host: Host) { open = true; opened += play; positionMs = play.at; loading = false; play() }
    override fun play() { playing = true; starts++ }
    override fun pause() { playing = false }
    override fun seekTo(positionMs: Long) { seeks++; this.positionMs = positionMs }
    override fun close() { open = false; playing = false; loading = false }
    /** Zu Ende gespielt. */
    fun finish() { positionMs = durationMs; ear!!.ended() }
}

class FakeSpeed(var allowed: Boolean = true) : SpeedSource {
    var heard: ((Float) -> Unit)? = null
    override fun start(onKmh: (Float) -> Unit) = allowed.also { if (it) heard = onKmh }
    override fun stop() { heard = null }
}

/** Der Draht zur erfundenen Haupt-App, ohne Android dazwischen. */
class FakeLink(val far: Host = FakeHost(), private val at: Tie = Tie.READY) : Link(), Ear {
    var connected = 0; var disconnected = 0; var retries = 0; var last: Job? = null
    override fun connect() { connected++; if (at == Tie.READY) { far.hello(Draht.PROTOCOL, this); now(Tie.READY, far) } else now(at) }
    override fun disconnect(after: Job?) { disconnected++; last = after }
    override fun retry() { retries++ }
    fun lose(tie: Tie = Tie.RESTARTING) = now(tie)
    fun back() = now(Tie.READY, far)
    override fun ended(ticket: String, no: No) = heardEnded(ticket, no)
    override fun changed() = heardChanged()
}

internal fun idle(ms: Long = 1_000) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))
/** Auf andere Fäden mit echter Geduld warten. */
internal fun until(what: () -> Boolean) { repeat(500) { if (what()) return; Thread.sleep(20); idle(20) }; error("Nie eingetreten") }
