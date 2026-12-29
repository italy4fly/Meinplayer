package app.meinplayer.autoprobe

import android.content.Context
import androidx.annotation.OptIn
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.analytics.AnalyticsListener

/**
 * Der echte Film. Bewusst ohne MediaSession und ohne Dienst: So kann weder das Lenkrad noch Bluetooth
 * noch Android Auto den Film wieder anlaufen lassen, und ohne sichtbare Seite läuft nichts weiter.
 */
@OptIn(UnstableApi::class)
class ExoFilm(private val context: Context, private val log: (String) -> Unit, private val failed: (String) -> Unit) : Film {
    var player by mutableStateOf<ExoPlayer?>(null); private set
    override var playing by mutableStateOf(false); private set
    override val positionMs get() = player?.currentPosition ?: 0
    override val size get() = player?.videoSize?.takeIf { it.width > 0 }?.let { "${it.width} × ${it.height}" } ?: "–"
    override val dropped get() = player?.videoDecoderCounters?.let { it.ensureUpdated(); it.droppedBufferCount } ?: 0

    private var seen = false
    private var heard = false

    override fun open(positionMs: Long) {
        close(); seen = false; heard = false
        val sound = AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build()
        player = ExoPlayer.Builder(context).setAudioAttributes(sound, true).setHandleAudioBecomingNoisy(true).setWakeMode(C.WAKE_MODE_NONE).build().also {
            it.addListener(watch); it.addAnalyticsListener(sounds)
            it.repeatMode = Player.REPEAT_MODE_ONE
            it.setMediaItem(MediaItem.fromUri("android.resource://${context.packageName}/${R.raw.testfilm}"), positionMs)
            it.prepare(); it.play()
        }
    }
    override fun play() { player?.play() }
    override fun pause() { player?.pause() }
    override fun seekTo(positionMs: Long) { player?.seekTo(positionMs) }
    override fun close() { player?.release(); player = null; playing = false }

    private val watch = object : Player.Listener {
        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
            playing = playWhenReady
            if (reason == Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_FOCUS_LOSS) log("Angehalten: Eine andere App braucht den Ton")
            if (reason == Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_BECOMING_NOISY) log("Angehalten: Der Tonausgang ist weg")
        }
        // Nach einer kurzen Tonstörung würde ExoPlayer von selbst weiterspielen; darum wird daraus eine richtige Pause.
        override fun onPlaybackSuppressionReasonChanged(reason: Int) {
            if (reason == Player.PLAYBACK_SUPPRESSION_REASON_NONE) return
            player?.pause(); log("Angehalten: Der Ton wurde kurz anderswo gebraucht")
        }
        override fun onRenderedFirstFrame() { if (!seen) { seen = true; log("Erstes Bild an die Anzeige übergeben ($size)") } }
        override fun onPlayerError(error: PlaybackException) = failed(error.errorCodeName)
    }
    private val sounds = object : AnalyticsListener {
        override fun onAudioPositionAdvancing(eventTime: AnalyticsListener.EventTime, playoutStartSystemTimeMs: Long) { if (!heard) { heard = true; log("Ton läuft") } }
    }
}
