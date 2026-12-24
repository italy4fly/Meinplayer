package app.meinplayer.playback

import android.content.Context
import android.net.Uri
import app.meinplayer.core.StreamRelay
import com.google.android.gms.cast.HlsSegmentFormat
import com.google.android.gms.cast.HlsVideoSegmentFormat
import com.google.android.gms.cast.MediaInfo
import com.google.android.gms.cast.MediaLoadRequestData
import com.google.android.gms.cast.MediaMetadata
import com.google.android.gms.cast.MediaSeekOptions
import com.google.android.gms.cast.MediaStatus
import com.google.android.gms.cast.framework.CastContext
import com.google.android.gms.cast.framework.CastSession
import com.google.android.gms.cast.framework.SessionManagerListener
import com.google.android.gms.cast.framework.media.RemoteMediaClient
import com.google.android.gms.common.images.WebImage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import java.util.concurrent.Executors
import kotlin.coroutines.resume

data class CastState(
    val status: Status = Status.IDLE,
    val positionMs: Long = 0,
    val durationMs: Long = 0,
    val notice: String? = null,
    val error: String? = null,
)

/** Was der Fernseher beim Verbinden schon abspielt. @param owner Profil, das es gestartet hat (zufällige Kennung, kein Name) */
data class RemoteMedia(val key: String?, val title: String, val art: String?, val isLive: Boolean, val owner: String? = null)

/** Der Fernseher aus Sicht der Wiedergabesteuerung. Als Interface, damit sich die Steuerung ohne Chromecast testen lässt. */
interface CastTarget {
    interface Listener {
        fun onConnected(running: RemoteMedia?)
        /** Der Fernseher meldet erst nach dem Verbinden, was er schon abspielt. */
        fun onRemoteMedia(running: RemoteMedia)
        fun onDisconnected(lastPositionMs: Long)
        fun onFinished()
        fun onStoppedOnDevice()
        fun onSourceChosen(source: CastSource)
    }

    var listener: Listener?
    val available: StateFlow<Boolean>
    val device: StateFlow<String?>
    val state: StateFlow<CastState>
    val workedRoute: Route?

    fun load(item: Playable, sources: List<CastSource>, startMs: Long, owner: String)
    fun setPlaying(play: Boolean)
    fun seekTo(positionMs: Long)
    fun stop()
    fun disconnect()
    fun refreshPosition()
    var volume: Float
}

class CastManager(
    private val context: Context,
    private val relay: StreamRelay,
    private val scope: CoroutineScope,
) : CastTarget {
    override var listener: CastTarget.Listener? = null
    private val _available = MutableStateFlow(false)
    override val available = _available.asStateFlow()
    private val _device = MutableStateFlow<String?>(null)
    override val device = _device.asStateFlow()
    private val _state = MutableStateFlow(CastState())
    override val state = _state.asStateFlow()
    override var workedRoute: Route? = null
        private set

    private var session: CastSession? = null
    private val client: RemoteMediaClient? get() = session?.remoteMediaClient

    private var loading: Job? = null
    private class Current(val item: Playable, val sources: List<CastSource>, val source: CastSource, val url: String)
    private var current: Current? = null
    /** Frisch verbunden: Läuft dort schon etwas, darf es übernommen werden. */
    private var mayAdopt = false
    /** Angezeigt wird etwas, das nicht diese App-Sitzung gestartet hat. */
    private var adopted = false
    private var reloads = 0
    private var owner = ""
    private var playingSince = 0L

    init {
        try {
            CastContext.getSharedInstance(context, Executors.newSingleThreadExecutor())
                .addOnSuccessListener { cast ->
                    _available.value = true
                    cast.sessionManager.addSessionManagerListener(sessions, CastSession::class.java)
                    cast.sessionManager.currentCastSession?.takeIf { it.isConnected }?.let { connected(it) }
                }
                .addOnFailureListener { _available.value = false }
        } catch (_: Exception) {
            // Gerät ohne Google-Play-Dienste: Die App funktioniert dann eben ohne Übertragen.
        }
    }

    // ---- Verbindung ----

    private val sessions = object : SessionManagerListener<CastSession> {
        override fun onSessionStarted(session: CastSession, sessionId: String) = connected(session)
        override fun onSessionResumed(session: CastSession, wasSuspended: Boolean) = connected(session)
        override fun onSessionEnded(session: CastSession, error: Int) = disconnected()
        override fun onSessionStartFailed(session: CastSession, error: Int) = disconnected()
        override fun onSessionResumeFailed(session: CastSession, error: Int) = disconnected()
        override fun onSessionStarting(session: CastSession) = Unit
        override fun onSessionEnding(session: CastSession) { refreshPosition() }
        override fun onSessionResuming(session: CastSession, sessionId: String) = Unit
        override fun onSessionSuspended(session: CastSession, reason: Int) = Unit
    }

    private fun connected(s: CastSession) {
        val again = session === s
        session?.remoteMediaClient?.unregisterCallback(callback)
        session = s
        s.remoteMediaClient?.registerCallback(callback)
        _device.value = s.castDevice?.friendlyName ?: "Chromecast"
        if (again) return
        val running = running(s.remoteMediaClient?.mediaStatus)
        adopted = running != null
        mayAdopt = running == null
        listener?.onConnected(running)
        update()
    }

    private fun running(status: MediaStatus?): RemoteMedia? =
        status?.mediaInfo?.takeIf { status.playerState != MediaStatus.PLAYER_STATE_IDLE }?.let {
            RemoteMedia(
                key = it.customData?.optString("key")?.ifEmpty { null },
                title = it.metadata?.getString(MediaMetadata.KEY_TITLE) ?: "Wiedergabe",
                art = it.metadata?.images?.firstOrNull()?.url?.toString(),
                isLive = it.streamType == MediaInfo.STREAM_TYPE_LIVE,
                owner = it.customData?.optString("owner")?.ifEmpty { null },
            )
        }

    private fun disconnected() {
        if (session == null) return
        val position = _state.value.positionMs
        loading?.cancel()
        session?.remoteMediaClient?.unregisterCallback(callback)
        session = null
        current = null
        adopted = false
        mayAdopt = false
        workedRoute = null
        releaseRelay()
        _device.value = null
        _state.value = CastState()
        listener?.onDisconnected(position)
    }

    // ---- Laden ----

    override fun load(item: Playable, sources: List<CastSource>, startMs: Long, owner: String) {
        reloads = 0
        this.owner = owner
        start(item, sources, startMs)
    }

    private fun start(item: Playable, sources: List<CastSource>, startMs: Long) {
        loading?.cancel()
        current = null
        adopted = false
        mayAdopt = false
        if (client == null) {
            _state.value = CastState(Status.ERROR, startMs, error = "Die Verbindung zum Fernseher ist abgerissen. Verbinde dich bitte neu.")
            return
        }
        _state.value = CastState(Status.LOADING, positionMs = startMs)
        loading = scope.launch {
            sources.forEachIndexed { i, source ->
                if (i > 0) _state.value = CastState(Status.LOADING, startMs, notice = "Versuche einen anderen Weg …")
                val url = prepare(source) ?: return@forEachIndexed
                when (tryLoad(item, source, url, startMs)) {
                    Outcome.PLAYING -> {
                        workedRoute = source.route
                        current = Current(item, sources, source, url)
                        playingSince = System.currentTimeMillis()
                        if (source.route == Route.DIRECT) releaseRelay()
                        listener?.onSourceChosen(source)
                        loading = null // ab hier gelten wieder die Meldungen des Fernsehers
                        update()
                        return@launch
                    }
                    Outcome.TAKEN_OVER -> {
                        loading = null
                        endedElsewhere()
                        return@launch
                    }
                    Outcome.FAILED -> Unit
                }
            }
            releaseRelay()
            _state.value = CastState(Status.ERROR, startMs, error = failureText(item, sources))
        }
    }

    /** Am Fernseher beendet oder von einer anderen App übernommen – nicht dagegen ankämpfen. */
    private fun endedElsewhere() {
        current = null
        adopted = false
        releaseRelay()
        _state.value = CastState()
        listener?.onStoppedOnDevice()
    }

    private fun failureText(item: Playable, sources: List<CastSource>) = when {
        sources.isEmpty() -> "Für diesen Inhalt gibt es keinen Weg zum Fernseher."
        LanAddress.find(context) == null -> "Handy und Fernseher müssen im selben WLAN sein."
        item.isLive -> "Der Sender lässt sich auf diesem Gerät gerade nicht abspielen. Er ist vielleicht offline oder nutzt ein Format, das es nicht kennt."
        else -> "Dieses Gerät kann das Format der Datei nicht abspielen. Auf dem Handy läuft sie trotzdem."
    }

    /** Liefert die Adresse, die der Fernseher aufrufen soll, und startet dafür nötigenfalls das Relay. */
    private suspend fun prepare(source: CastSource): String? {
        // Erst die eigene Verbindung zum Anbieter schließen: Viele Zugänge erlauben nur einen Stream.
        if (relay.stopLive()) delay(800)
        if (source.route == Route.DIRECT) return source.url
        val host = LanAddress.find(context) ?: return null
        withContext(Dispatchers.IO) { relay.start() }
        RelayService.start(context, _device.value)
        if (source.route == Route.RELAY) return relay.relayUrl(host, source.url)
        // Inzwischen umgeschaltet? Dann darf keine verwaiste Verbindung zurückbleiben.
        val live = withContext(Dispatchers.IO) { relay.startLive(host, source.url).also { if (!isActive) it.close() } }
        val ready = withContext(Dispatchers.IO) { live.awaitReady(25_000) }
        return if (ready) live.url else null
    }

    private enum class Outcome { PLAYING, FAILED, TAKEN_OVER }

    private suspend fun tryLoad(item: Playable, source: CastSource, url: String, startMs: Long): Outcome {
        val client = client ?: return Outcome.FAILED
        val metadata = MediaMetadata(if (item is Playable.Show) MediaMetadata.MEDIA_TYPE_TV_SHOW else MediaMetadata.MEDIA_TYPE_MOVIE).apply {
            putString(MediaMetadata.KEY_TITLE, item.title)
            item.subtitle?.let { putString(MediaMetadata.KEY_SUBTITLE, it) }
            item.art?.let { addImage(WebImage(Uri.parse(it))) }
        }
        val info = MediaInfo.Builder(url).setContentUrl(url).setContentType(source.mime).setMetadata(metadata)
            .setStreamType(if (item.isLive) MediaInfo.STREAM_TYPE_LIVE else MediaInfo.STREAM_TYPE_BUFFERED)
            .setCustomData(JSONObject().put("key", item.key).put("owner", owner))
            .apply {
                if (source.mime.contains("mpegurl", ignoreCase = true)) {
                    setHlsSegmentFormat(HlsSegmentFormat.TS)
                    setHlsVideoSegmentFormat(HlsVideoSegmentFormat.MPEG2_TS)
                }
            }.build()
        val request = MediaLoadRequestData.Builder().setMediaInfo(info).setAutoplay(true)
            .apply { if (!item.isLive && startMs > 0) setCurrentTime(startMs) }.build()

        val accepted = withTimeoutOrNull(25_000) {
            suspendCancellableCoroutine { cont ->
                client.load(request).setResultCallback { r -> if (cont.isActive) cont.resume(r.status.isSuccess) }
            }
        } ?: false
        if (!accepted) return Outcome.FAILED

        // "Angenommen" heißt noch nicht "läuft": Erst wenn das Bild da ist, gilt der Weg als gut.
        var foreign = 0
        return withTimeoutOrNull(20_000) {
            var outcome: Outcome? = null
            while (outcome == null) {
                val status = client.mediaStatus
                val id = status?.mediaInfo?.contentId
                if (id == url) {
                    foreign = 0
                    outcome = when (status.playerState) {
                        MediaStatus.PLAYER_STATE_PLAYING, MediaStatus.PLAYER_STATE_PAUSED -> Outcome.PLAYING
                        MediaStatus.PLAYER_STATE_IDLE -> when (status.idleReason) {
                            MediaStatus.IDLE_REASON_ERROR -> Outcome.FAILED
                            MediaStatus.IDLE_REASON_CANCELED, MediaStatus.IDLE_REASON_INTERRUPTED -> Outcome.TAKEN_OVER
                            else -> null
                        }
                        else -> null
                    }
                } else if (id != null && status.playerState != MediaStatus.PLAYER_STATE_IDLE && ++foreign > 5) outcome = Outcome.TAKEN_OVER
                if (outcome == null) delay(200)
            }
            outcome
        } ?: Outcome.FAILED
    }

    private fun releaseRelay() {
        relay.stopLive()
        RelayService.stop(context)
    }

    // ---- Status ----

    private val callback = object : RemoteMediaClient.Callback() {
        override fun onStatusUpdated() = update()
    }

    private fun update() {
        // Während des Ladens bestimmt start() den Zustand – sonst flackern alte Meldungen durch.
        if (loading?.isActive == true) return
        val client = client ?: return
        val status = client.mediaStatus ?: return
        val own = current
        if (own == null && !adopted) {
            val media = running(status)
            if (!mayAdopt || media == null) return
            mayAdopt = false
            adopted = true
            listener?.onRemoteMedia(media)
        }
        val id = status.mediaInfo?.contentId
        if (own != null && id != null && id != own.url) return endedElsewhere()
        when (status.playerState) {
            MediaStatus.PLAYER_STATE_PLAYING -> publish(Status.PLAYING)
            MediaStatus.PLAYER_STATE_PAUSED -> publish(Status.PAUSED)
            MediaStatus.PLAYER_STATE_BUFFERING, MediaStatus.PLAYER_STATE_LOADING -> publish(Status.LOADING)
            MediaStatus.PLAYER_STATE_IDLE -> idle(status.idleReason)
        }
    }

    private fun publish(status: Status) {
        val client = client ?: return
        _state.value = CastState(status, client.approximateStreamPosition, client.streamDuration.coerceAtLeast(0))
    }

    private fun idle(reason: Int) {
        val own = current ?: return if (adopted) endedElsewhere() else Unit
        val (item, sources, source) = Triple(own.item, own.sources, own.source)
        val finished = reason == MediaStatus.IDLE_REASON_FINISHED
        when {
            reason == MediaStatus.IDLE_REASON_CANCELED || reason == MediaStatus.IDLE_REASON_INTERRUPTED -> endedElsewhere()
            finished && !item.isLive -> {
                current = null
                _state.value = CastState(Status.ENDED, _state.value.durationMs, _state.value.durationMs)
                listener?.onFinished()
                // Folgt gleich die nächste Folge, muss der Dienst weiterlaufen: Aus dem Hintergrund ließe er sich nicht neu starten.
                if (loading?.isActive != true) releaseRelay()
            }
            finished || reason == MediaStatus.IDLE_REASON_ERROR -> {
                // Abgerissen: Ein paar Mal neu starten, bevor der Nutzer etwas davon merkt.
                if (System.currentTimeMillis() - playingSince > 60_000) reloads = 0
                val position = _state.value.positionMs
                if (reloads++ < 3) start(item, listOf(source) + (sources - source), position)
                else {
                    current = null
                    releaseRelay()
                    _state.value = CastState(Status.ERROR, position, error = failureText(item, sources))
                }
            }
        }
    }

    override fun refreshPosition() {
        val s = _state.value
        if (loading?.isActive == true || s.status != Status.PLAYING && s.status != Status.PAUSED) return
        val client = client ?: return
        _state.value = s.copy(positionMs = client.approximateStreamPosition, durationMs = client.streamDuration.coerceAtLeast(0))
    }

    // ---- Steuerung ----

    override fun setPlaying(play: Boolean) { client?.let { if (play) it.play() else it.pause() } }

    override fun seekTo(positionMs: Long) {
        client?.seek(MediaSeekOptions.Builder().setPosition(positionMs).build())
        _state.value = _state.value.copy(positionMs = positionMs)
    }

    override fun stop() {
        loading?.cancel()
        current = null
        adopted = false
        mayAdopt = false
        client?.stop()
        releaseRelay()
        _state.value = CastState()
    }

    override fun disconnect() {
        try {
            CastContext.getSharedInstance()?.sessionManager?.endCurrentSession(true)
        } catch (_: IllegalStateException) {
            // Verbindung ist schon weg.
        }
    }

    override var volume: Float
        get() = try { session?.volume?.toFloat() ?: 0f } catch (_: IllegalStateException) { 0f }
        set(value) {
            try { session?.volume = value.coerceIn(0f, 1f).toDouble() } catch (_: Exception) { /* Verbindung gerade weg */ }
        }
}
