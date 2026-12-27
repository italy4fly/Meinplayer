package app.meinplayer.tv

import android.app.Activity
import android.os.Handler
import android.os.Looper
import android.view.Display
import androidx.annotation.OptIn
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import app.meinplayer.Graph
import app.meinplayer.core.FrameRate
import kotlinx.coroutines.Job
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Stellt den Fernseher auf den Takt der Sendung ein. Die Streams verraten ihre Bildfrequenz meist nicht,
 * darum wird sie an den ersten Bildern gemessen. Beim Umschalten wird das Bild kurz schwarz; danach laufen Schwenks und Laufschriften ruhig.
 */
@OptIn(UnstableApi::class)
class Picture(private val activity: Activity, private val graph: Graph) {
    private val main = Handler(Looper.getMainLooper())

    init {
        (activity as LifecycleOwner).lifecycleScope.launch {
            combine(graph.player.local, graph.player.state.map { it.item == null }.distinctUntilChanged()) { player, idle -> player to (player == null && idle) }.distinctUntilChanged().collectLatest { (player, idle) ->
                if (player != null && graph.user.family.value.matchRate) {
                    // Derselbe Player spielt nacheinander Verschiedenes: Jeder Stream hat seinen eigenen Takt.
                    val next = object : Player.Listener { override fun onMediaItemTransition(item: MediaItem?, reason: Int) = watch(player) }
                    player.addListener(next)
                    watch(player)
                    try { awaitCancellation() } finally { player.removeListener(next) }
                }
                // Beim Zappen gibt es kurz keinen Player: Erst zurückstellen, wenn wirklich nichts mehr läuft.
                else if (idle) { delay(3_000); mode(0) }
            }
        }
    }

    private fun watch(player: ExoPlayer) {
        val times = ArrayList<Long>()
        var done = false
        // Läuft auf dem Wiedergabe-Thread.
        player.setVideoFrameMetadataListener { presentationTimeUs, _, _, _ ->
            if (done) return@setVideoFrameMetadataListener
            times += presentationTimeUs
            if (times.size < 60) return@setVideoFrameMetadataListener
            val fps = FrameRate.measure(times)
            times.clear()
            if (fps != null) { done = true; main.post { adjust(fps) } }
        }
    }

    private fun adjust(fps: Float) {
        if (activity.isDestroyed || graph.player.local.value == null) return
        @Suppress("DEPRECATION") val display = activity.windowManager.defaultDisplay ?: return
        fun of(m: android.view.Display.Mode) = FrameRate.Mode(m.modeId, m.physicalWidth, m.physicalHeight, m.refreshRate)
        FrameRate.choose(fps, of(display.mode), display.supportedModes.map(::of))?.let { if (it.id != display.mode.modeId) soundAfterSwitch(display); mode(it.id) }
    }

    /** Beim Umschalten handeln Box und Fernseher die HDMI-Verbindung neu aus. Ton, der schon lief, bleibt danach bei manchen Geräten stumm. */
    private fun soundAfterSwitch(display: Display) {
        val before = display.mode.modeId
        switching?.cancel()
        switching = (activity as LifecycleOwner).lifecycleScope.launch {
            val player = graph.player.local.value
            withTimeoutOrNull(6_000) { while (display.mode.modeId == before) delay(100) } ?: return@launch
            delay(1_500)
            if (graph.player.local.value === player) graph.player.restartAudio()
        }
    }
    private var switching: Job? = null

    private fun mode(id: Int) {
        val now = activity.window.attributes
        if (now.preferredDisplayModeId != id) activity.window.attributes = now.apply { preferredDisplayModeId = id }
    }
}
