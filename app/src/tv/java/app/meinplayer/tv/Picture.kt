package app.meinplayer.tv

import android.os.Handler
import android.os.Looper
import android.app.Activity
import androidx.annotation.OptIn
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import app.meinplayer.Graph
import app.meinplayer.core.FrameRate
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/**
 * Stellt den Fernseher auf den Takt der Sendung ein. Die Streams verraten ihre Bildfrequenz meist nicht,
 * darum wird sie an den ersten Bildern gemessen. Beim Umschalten wird das Bild kurz schwarz; danach laufen Schwenks und Laufschriften ruhig.
 */
@OptIn(UnstableApi::class)
class Picture(private val activity: Activity, private val graph: Graph) {
    private val main = Handler(Looper.getMainLooper())

    init {
        (activity as LifecycleOwner).lifecycleScope.launch {
            graph.player.local.collectLatest { player ->
                if (player != null && graph.user.family.value.matchRate) watch(player)
                // Beim Zappen gibt es kurz keinen Player: Erst zurückstellen, wenn wirklich nichts mehr läuft.
                else if (player == null) { delay(3_000); if (graph.player.state.value.item == null) mode(0) }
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
        FrameRate.choose(fps, of(display.mode), display.supportedModes.map(::of))?.let { mode(it.id) }
    }

    private fun mode(id: Int) {
        val now = activity.window.attributes
        if (now.preferredDisplayModeId != id) activity.window.attributes = now.apply { preferredDisplayModeId = id }
    }
}
