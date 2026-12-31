package app.meinplayer.auto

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
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.exoplayer.hls.HlsMediaSource
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy
import androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.media3.extractor.ts.DefaultTsPayloadReaderFactory
import app.meinplayer.draht.CutException
import app.meinplayer.draht.Draht
import app.meinplayer.draht.Form
import app.meinplayer.draht.Hitch
import app.meinplayer.draht.Host
import app.meinplayer.draht.Play
import app.meinplayer.draht.Why

/**
 * Der echte Film. Bewusst ohne MediaSession und ohne Dienst: So kann weder das Lenkrad noch Bluetooth
 * noch Android Auto den Film wieder anlaufen lassen, und ohne sichtbare Seite läuft nichts weiter.
 */
@OptIn(UnstableApi::class)
class ExoFilm(private val context: Context, private val log: (String) -> Unit) : Film {
    var player by mutableStateOf<ExoPlayer?>(null); private set
    override var ear: FilmEar? = null
    override var playing by mutableStateOf(false); private set
    override var loading by mutableStateOf(false); private set
    override val positionMs get() = player?.currentPosition ?: 0
    override val durationMs get() = player?.duration?.takeIf { it > 0 } ?: 0
    override val size get() = player?.videoSize?.takeIf { it.width > 0 }?.let { "${it.width} × ${it.height}" } ?: "–"
    override val dropped get() = player?.videoDecoderCounters?.let { it.ensureUpdated(); it.droppedBufferCount } ?: 0

    private var seen = false
    private var heard = false

    override fun open(play: Play, host: Host) {
        close(); seen = false; heard = false
        val wire = WireDataSource.Factory(host); val item = MediaItem.fromUri(Draht.address(play.ticket, play.part))
        val source = when (play.form) {
            Form.HLS -> HlsMediaSource.Factory(wire).setLoadErrorHandlingPolicy(patience).createMediaSource(item)
            // Wie am Handy: Viele Sender beginnen nicht mit einem vollen Bild, und Aufnahmen haben Lücken in den Zeiten.
            Form.PLAIN -> ProgressiveMediaSource.Factory(wire, DefaultExtractorsFactory().setTsExtractorFlags(DefaultTsPayloadReaderFactory.FLAG_ALLOW_NON_IDR_KEYFRAMES).setTsExtractorTimestampSearchBytes(1500 * 188))
                .setLoadErrorHandlingPolicy(patience).createMediaSource(item)
        }
        val sound = AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build()
        // Software-Decoder für AC-3, E-AC-3, DTS und MP2, die vielen Handys fehlen.
        val renderers = DefaultRenderersFactory(context).setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_ON).setEnableDecoderFallback(true)
        player = ExoPlayer.Builder(context, renderers).setAudioAttributes(sound, true).setHandleAudioBecomingNoisy(true).setWakeMode(C.WAKE_MODE_NONE)
            .setLoadControl(DefaultLoadControl.Builder().setBufferDurationsMs(15_000, 40_000, 1_000, 2_500).setTargetBufferBytes(48 * 1024 * 1024).build())
            .build().also {
                it.trackSelectionParameters = it.trackSelectionParameters.buildUpon().setPreferredAudioLanguages("de", "deu", "ger").setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true).build()
                it.addListener(watch); it.addAnalyticsListener(sounds)
                if (play.live) it.setMediaSource(source) else it.setMediaSource(source, play.at)
                it.prepare(); it.play()
            }
        loading = true
    }
    override fun play() { player?.play() }
    override fun pause() { player?.pause() }
    override fun seekTo(positionMs: Long) { player?.seekTo(positionMs) }
    override fun close() { val old = player; player = null; playing = false; loading = false; old?.removeListener(watch); old?.release() }

    /** Kurze Aussetzer an derselben Stelle nochmals versuchen, dreimal. Alles andere entscheidet die Haupt-App. */
    private val patience = object : DefaultLoadErrorHandlingPolicy(RETRIES) {
        override fun getRetryDelayMsFor(info: LoadErrorHandlingPolicy.LoadErrorInfo): Long {
            val why = generateSequence<Throwable>(info.exception) { it.cause }.filterIsInstance<CutException>().firstOrNull()?.why
            return if (why in PASSING && info.errorCount <= RETRIES) 500L * info.errorCount * info.errorCount else C.TIME_UNSET
        }
    }

    private val watch = object : Player.Listener {
        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
            playing = playWhenReady
            if (reason == Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_FOCUS_LOSS) log("Angehalten: Eine andere App braucht den Ton")
            if (reason == Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_BECOMING_NOISY) log("Angehalten: Der Tonausgang ist weg")
            if (!playWhenReady) ear?.paused()
        }
        // Nach einer kurzen Tonstörung würde ExoPlayer von selbst weiterspielen; darum wird daraus eine richtige Pause.
        override fun onPlaybackSuppressionReasonChanged(reason: Int) {
            if (reason == Player.PLAYBACK_SUPPRESSION_REASON_NONE) return
            log("Angehalten: Der Ton wurde kurz anderswo gebraucht"); player?.pause()
        }
        override fun onPlaybackStateChanged(state: Int) { loading = state == Player.STATE_BUFFERING; if (state == Player.STATE_ENDED) ear?.ended() }
        /** Nur Ton gibt es im Auto nicht, auch nicht, wenn sich das Bild nicht abspielen lässt oder der Sender ein Radio ist. */
        override fun onTracksChanged(tracks: Tracks) { if (!tracks.isEmpty && !tracks.isTypeSupported(C.TRACK_TYPE_VIDEO, true)) { log("Kein Bild dabei, das sich abspielen lässt"); ear?.hitch(Hitch.FORMAT) } }
        override fun onRenderedFirstFrame() { if (!seen) { seen = true; log("Erstes Bild an die Anzeige übergeben ($size)") } }
        override fun onPlayerError(error: PlaybackException) {
            if (error.errorCode == PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW) { player?.run { seekToDefaultPosition(); prepare() }; return }
            log("Hängt (Fehler ${error.errorCode})"); ear?.hitch(if (error.errorCode in 3000..5999) Hitch.FORMAT else Hitch.LOST)
        }
    }
    private val sounds = object : AnalyticsListener {
        override fun onAudioPositionAdvancing(eventTime: AnalyticsListener.EventTime, playoutStartSystemTimeMs: Long) { if (!heard) { heard = true; log("Ton läuft") } }
    }

    private companion object { const val RETRIES = 3; val PASSING = setOf(Why.NO_NET, Why.SERVER, Why.OTHER) }
}
