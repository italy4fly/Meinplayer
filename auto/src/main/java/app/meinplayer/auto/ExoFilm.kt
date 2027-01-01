package app.meinplayer.auto

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.annotation.OptIn
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DecoderCounters
import androidx.media3.exoplayer.DecoderReuseEvaluation
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.exoplayer.hls.HlsMediaSource
import androidx.media3.exoplayer.mediacodec.MediaCodecUtil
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
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.util.Locale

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

    private var seen = false
    private var heard = false

    // Nur fürs Protokoll: wie das Bild ankam und wer es entschlüsselt.
    private var trace = Trace()
    private var format: Format? = null
    private var decoder: String? = null
    /** Der Player springt selbst nach vorn, weil er beim Sender zu weit zurücklag. Das ist ein Unterbruch, kein Sprung von dir. */
    private var catchingUp = false
    private val main = Handler(Looper.getMainLooper())
    private val now get() = SystemClock.elapsedRealtime()
    private val counting = object : Runnable { override fun run() { count(); main.postDelayed(this, COUNT_MS) } }

    override fun open(play: Play, host: Host) {
        close(); seen = false; heard = false; trace = Trace(); format = null; decoder = null; catchingUp = false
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
    override fun close() {
        main.removeCallbacks(counting); count()
        val old = player; player = null; playing = false; loading = false; old?.removeListener(watch); old?.removeAnalyticsListener(sounds); old?.release()
        // Erst weg mit Bild und Ton, dann schreiben.
        if (old != null) { if (seen) log(trace.words(now)) else if (format != null) log("Es kam kein Bild (${picture()})") }
    }

    private fun count(counters: DecoderCounters? = player?.videoDecoderCounters) { counters?.let { it.ensureUpdated(); trace.count(now, it.droppedBufferCount, it.renderedOutputBufferCount) } }

    /** Grösse, Bilder pro Sekunde, Format und Decoder, soweit bekannt. */
    private fun picture(): String {
        val type = format?.sampleMimeType; val name = decoder
        // Die Liste hat der Player beim Wählen schon geholt, sie kommt hier aus seinem Vorrat.
        val hardware = if (type == null || name == null) null else try { MediaCodecUtil.getDecoderInfos(type, false, false).firstOrNull { it.name == name }?.hardwareAccelerated } catch (_: MediaCodecUtil.DecoderQueryException) { null }
        return listOfNotNull(size.takeIf { it != "–" } ?: format?.takeIf { it.width > 0 }?.let { "${it.width} × ${it.height}" }, format?.frameRate?.takeIf { it > 0 }?.let { "${DecimalFormat("0.##", DecimalFormatSymbols(Locale.GERMAN)).format(it)} Bilder/s" }, type?.let { CODECS[it] ?: it.substringAfter('/') },
            name?.let { "Decoder $it" + when (hardware) { true -> " in Hardware"; false -> " in Software"; null -> "" } }).joinToString()
    }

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
            if (!playWhenReady) trace.stopBreak(now)
            if (!playWhenReady) ear?.paused()
        }
        // Nach einer kurzen Tonstörung würde ExoPlayer von selbst weiterspielen; darum wird daraus eine richtige Pause.
        override fun onPlaybackSuppressionReasonChanged(reason: Int) {
            if (reason == Player.PLAYBACK_SUPPRESSION_REASON_NONE) return
            log("Angehalten: Der Ton wurde kurz anderswo gebraucht"); player?.pause()
        }
        override fun onPlaybackStateChanged(state: Int) {
            loading = state == Player.STATE_BUFFERING
            if (state == Player.STATE_BUFFERING) { if (seen) trace.dry(now) } else if (state != Player.STATE_IDLE) trace.flows(now)
            if (state == Player.STATE_ENDED) ear?.ended()
        }
        override fun onIsPlayingChanged(isPlaying: Boolean) { main.removeCallbacks(counting); count(); if (isPlaying) { trace.run(now); main.postDelayed(counting, COUNT_MS) } else trace.rest(now) }
        override fun onPositionDiscontinuity(oldPosition: Player.PositionInfo, newPosition: Player.PositionInfo, reason: Int) { if (reason == Player.DISCONTINUITY_REASON_SEEK) { if (catchingUp) catchingUp = false else trace.jump(now) } }
        /** Nur Ton gibt es im Auto nicht, auch nicht, wenn sich das Bild nicht abspielen lässt oder der Sender ein Radio ist. */
        override fun onTracksChanged(tracks: Tracks) { if (!tracks.isEmpty && !tracks.isTypeSupported(C.TRACK_TYPE_VIDEO, true)) { log("Kein Bild dabei, das sich abspielen lässt"); ear?.hitch(Hitch.FORMAT) } }
        override fun onRenderedFirstFrame() { if (!seen) { seen = true; log("Erstes Bild an die Anzeige übergeben (${picture()})") } }
        override fun onPlayerError(error: PlaybackException) {
            if (error.errorCode == PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW) { catchingUp = true; player?.run { seekToDefaultPosition(); prepare() }; return }
            log("Hängt (Fehler ${error.errorCode})"); ear?.hitch(if (error.errorCode in 3000..5999) Hitch.FORMAT else Hitch.LOST)
        }
    }
    private val sounds = object : AnalyticsListener {
        override fun onAudioPositionAdvancing(eventTime: AnalyticsListener.EventTime, playoutStartSystemTimeMs: Long) { if (!heard) { heard = true; log("Ton läuft") } }
        override fun onVideoInputFormatChanged(eventTime: AnalyticsListener.EventTime, format: Format, decoderReuseEvaluation: DecoderReuseEvaluation?) { this@ExoFilm.format = format }
        override fun onVideoDecoderInitialized(eventTime: AnalyticsListener.EventTime, decoderName: String, initializedTimestampMs: Long, initializationDurationMs: Long) { decoder = decoderName }
        override fun onVideoDisabled(eventTime: AnalyticsListener.EventTime, decoderCounters: DecoderCounters) { count(decoderCounters); trace.renew() }
    }

    private companion object {
        const val RETRIES = 3; val PASSING = setOf(Why.NO_NET, Why.SERVER, Why.OTHER)
        const val COUNT_MS = 1_000L
        val CODECS = mapOf(MimeTypes.VIDEO_H264 to "H.264", MimeTypes.VIDEO_H265 to "H.265", MimeTypes.VIDEO_MPEG2 to "MPEG-2", MimeTypes.VIDEO_MP4V to "MPEG-4", MimeTypes.VIDEO_AV1 to "AV1", MimeTypes.VIDEO_VP9 to "VP9", MimeTypes.VIDEO_DOLBY_VISION to "Dolby Vision")
    }
}
