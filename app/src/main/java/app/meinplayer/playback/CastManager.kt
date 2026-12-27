package app.meinplayer.playback

import android.content.Context
import android.net.Uri
import android.os.SystemClock
import androidx.mediarouter.media.MediaRouteSelector
import androidx.mediarouter.media.MediaRouter
import app.meinplayer.BuildConfig
import app.meinplayer.core.StreamRelay
import app.meinplayer.data.Tv
import com.google.android.gms.cast.CastDevice
import com.google.android.gms.cast.CastMediaControlIntent
import com.google.android.gms.cast.Cast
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
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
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
        /** [CastTarget.select] hat es nicht geschafft. @param reason verständlich für den Nutzer */
        fun onConnectFailed(reason: String)
    }

    var listener: Listener?
    val available: StateFlow<Boolean>
    val device: StateFlow<String?>
    val state: StateFlow<CastState>
    val workedRoute: Route?

    /** Fernseher und andere Google-Geräte im WLAN, solange [discover] eingeschaltet ist. */
    val found: StateFlow<List<Tv>>
    fun discover(on: Boolean)
    /** Ohne Auswahldialog mit diesem Gerät verbinden. Meldet sich über onConnected oder onConnectFailed. */
    fun select(tv: Tv)

    fun load(item: Playable, sources: List<CastSource>, startMs: Long, owner: String)
    fun setPlaying(play: Boolean)
    fun seekTo(positionMs: Long)
    fun stop()
    fun disconnect()
    /** Der Schlummer-Timer läuft: Bis er fertig ist, muss die App am Leben bleiben, auch wenn der Film vorher endet. Nur einschalten, solange die App sichtbar ist. */
    var timer: Boolean get() = false; set(_) {}
    fun refreshPosition()
    var volume: Float
    var muted: Boolean
    /** Hat das Gerät seine Lautstärke schon gemeldet? Vorher heißt 0 nichts. */
    val volumeKnown: Boolean get() = true
    /** Lauter oder leiser. Wer die Lautstärke verstellt, will etwas hören: Stumm gilt dann nicht mehr. */
    fun louder(by: Float) { if (muted) muted = false; volume += by }
    /** Die Tasten regeln den Fernseher direkt. Ist die Box selbst fast stumm, bliebe er bei jeder Lautstärke still: Dann kommt sie beim Lauterstellen mit. */
    fun follow(by: Float) { if (by > 0 && (muted || volume < 0.3f)) louder(by) }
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

    // ---- Geräte finden und verbinden ----

    private val _found = MutableStateFlow<List<Tv>>(emptyList())
    override val found = _found.asStateFlow()
    private val router by lazy { MediaRouter.getInstance(context) }
    private val selector by lazy {
        MediaRouteSelector.Builder().addControlCategory(CastMediaControlIntent.categoryForCast(CastMediaControlIntent.DEFAULT_MEDIA_RECEIVER_APPLICATION_ID)).build()
    }
    private val routes = object : MediaRouter.Callback() {
        override fun onRouteAdded(router: MediaRouter, route: MediaRouter.RouteInfo) = list()
        override fun onRouteRemoved(router: MediaRouter, route: MediaRouter.RouteInfo) = list()
        override fun onRouteChanged(router: MediaRouter, route: MediaRouter.RouteInfo) = list()
    }
    private var selecting: Job? = null
    private var target: Tv? = null
    /** Wartet auf die Antwort des Geräts: verbunden oder abgelehnt. */
    private var answer: CompletableDeferred<Boolean>? = null

    private fun devices(): List<Pair<MediaRouter.RouteInfo, Tv>> = router.routes.filter { !it.isDefault && it.isEnabled && it.matchesSelector(selector) }.map { r ->
        val device = CastDevice.getFromBundle(r.extras)
        r to Tv(device?.deviceId ?: r.id, r.name, device?.modelName?.takeIf { it.isNotBlank() && it != r.name }, device?.hasCapability(CastDevice.CAPABILITY_VIDEO_OUT) == false, device?.inetAddress?.hostAddress)
    }

    private fun list() { _found.value = devices().map { it.second }.distinctBy { it.id }.sortedWith(compareBy({ it.audioOnly }, { it.name.lowercase() })) }

    private var searching = false

    override fun discover(on: Boolean) {
        searching = on
        // Geht der Bildschirm mitten im Verbinden aus, wird trotzdem zu Ende gesucht.
        if (on || selecting?.isActive != true) scan(on)
    }

    private fun scan(on: Boolean) {
        router.removeCallback(routes)
        // Erneutes Anmelden stößt auch die gründliche Suche wieder an; Android beendet sie sonst nach einer halben Minute.
        if (on) router.addCallback(selector, routes, MediaRouter.CALLBACK_FLAG_REQUEST_DISCOVERY or MediaRouter.CALLBACK_FLAG_PERFORM_ACTIVE_SCAN)
        list()
    }

    private suspend fun route(tv: Tv, waitMs: Long): MediaRouter.RouteInfo? = withTimeoutOrNull(waitMs) {
        var route: MediaRouter.RouteInfo? = null
        while (route == null) {
            val all = devices()
            // Nach dem Zurücksetzen hat ein Gerät eine neue Kennung, heißt aber meist noch gleich.
            route = all.firstOrNull { it.second.id == tv.id }?.first ?: all.filter { it.second.name == tv.name }.singleOrNull()?.first
            if (route == null) delay(250)
        }
        route
    }

    override fun select(tv: Tv) {
        if (session?.isConnected == true && session?.castDevice?.deviceId == tv.id) return
        if (selecting?.isActive == true && target?.id == tv.id) return
        cancelSelect()
        target = tv
        // Jetzt, solange die App sichtbar ist: Wer nach dem Tippen gleich den Bildschirm ausschaltet, soll trotzdem ein Bild bekommen.
        RelayService.start(context, tv.name)
        selecting = scope.launch {
            if (withTimeoutOrNull(8_000) { _available.first { it } } == null) return@launch failed("Google Cast ist auf diesem Gerät nicht verfügbar. Aktualisiere die Google-Play-Dienste und starte es neu.")
            if (LanAddress.find(context) == null) return@launch failed("Dieses Gerät ist nicht im WLAN. Verbinde es mit demselben WLAN wie ${tv.name}.")
            scan(true)
            repeat(2) { attempt ->
                val route = route(tv, if (attempt == 0) 15_000 else 5_000) ?: return@launch failed("${tv.name} wurde nicht gefunden. Ist das Gerät eingesteckt und im selben WLAN?")
                val wait = CompletableDeferred<Boolean>().also { answer = it }
                // Noch von einer abgerissenen Verbindung ausgewählt: Erst lösen, sonst passiert nichts.
                if (route.isSelected) { router.unselect(MediaRouter.UNSELECT_REASON_STOPPED); delay(300) }
                router.selectRoute(route)
                if (withTimeoutOrNull(15_000) { wait.await() } == true) return@launch
                router.unselect(MediaRouter.UNSELECT_REASON_STOPPED)
                delay(800)
            }
            failed("${tv.name} antwortet nicht. Zieh notfalls kurz den Stecker des Geräts und versuche es erneut.")
        }
    }

    private fun selected() {
        selecting = null
        target = null
        if (!searching) scan(false)
    }

    private fun failed(reason: String) {
        selected()
        releaseRelay()
        listener?.onConnectFailed(reason)
    }

    private fun cancelSelect() {
        if (selecting?.isActive != true) return
        selecting?.cancel()
        selected()
        releaseRelay()
        if (session == null && !router.selectedRoute.isDefault) router.unselect(MediaRouter.UNSELECT_REASON_STOPPED)
    }

    // ---- Verbindung ----

    private val sessions = object : SessionManagerListener<CastSession> {
        override fun onSessionStarted(session: CastSession, sessionId: String) = connected(session)
        override fun onSessionResumed(session: CastSession, wasSuspended: Boolean) = connected(session)
        override fun onSessionEnded(session: CastSession, error: Int) = disconnected(session)
        override fun onSessionStartFailed(session: CastSession, error: Int) { answer?.complete(false); disconnected(session) }
        override fun onSessionResumeFailed(session: CastSession, error: Int) = disconnected(session)
        override fun onSessionStarting(session: CastSession) = Unit
        override fun onSessionEnding(session: CastSession) { refreshPosition() }
        override fun onSessionResuming(session: CastSession, sessionId: String) = Unit
        override fun onSessionSuspended(session: CastSession, reason: Int) = volumeUnknown()
    }

    private fun connected(s: CastSession) {
        answer?.complete(true)
        val chosen = selecting != null
        if (chosen) selected()
        val again = session === s
        session?.remoteMediaClient?.unregisterCallback(callback)
        if (!again) session?.removeCastListener(volumes)
        session = s
        s.remoteMediaClient?.registerCallback(callback)
        _device.value = s.castDevice?.friendlyName ?: "Chromecast"
        // Auch nach einem kurzen Abriss meldet das Gerät erst einmal 0.
        volumeUnknown()
        if (again) return
        s.addCastListener(volumes)
        val running = running(s.remoteMediaClient?.mediaStatus)
        adopted = running != null
        mayAdopt = running == null
        listener?.onConnected(running)
        if (chosen && loading?.isActive != true) releaseRelay()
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

    /** Beim Wechsel des Fernsehers meldet sich der alte manchmal erst ab, wenn der neue schon verbunden ist. */
    private fun disconnected(ended: CastSession) { if (session === ended) disconnected() }

    private fun disconnected() {
        if (session == null) return
        val position = _state.value.positionMs
        loading?.cancel()
        session?.remoteMediaClient?.unregisterCallback(callback)
        session?.removeCastListener(volumes)
        session = null
        current = null
        adopted = false
        mayAdopt = false
        workedRoute = null
        releaseRelay()
        wantedAt = 0
        _device.value = null
        _state.value = CastState()
        listener?.onDisconnected(position)
    }

    // ---- Laden ----

    override fun load(item: Playable, sources: List<CastSource>, startMs: Long, owner: String) {
        reloads = 0
        this.owner = owner
        RelayService.start(context, _device.value)
        start(item, sources, startMs)
    }

    private fun start(item: Playable, sources: List<CastSource>, startMs: Long) {
        loading?.cancel()
        current = null
        adopted = false
        mayAdopt = false
        if (session == null) {
            releaseRelay()
            _state.value = CastState(Status.ERROR, startMs, error = "Die Verbindung zum Fernseher ist abgerissen. Verbinde dich bitte neu.")
            return
        }
        _state.value = CastState(Status.LOADING, positionMs = startMs)
        loading = scope.launch {
            // Kurzer WLAN-Aussetzer: Die Verbindung kommt meist von selbst zurück. Bis dahin wäre jeder Sender "offline".
            if (session?.isConnected != true || client == null) {
                _state.value = CastState(Status.LOADING, startMs, notice = "Verbindung unterbrochen, verbinde neu …")
                if (withTimeoutOrNull(12_000) { while (session?.isConnected != true || client == null) delay(200) } == null) {
                    releaseRelay()
                    _state.value = CastState(Status.ERROR, startMs, error = "Die Verbindung zum Fernseher ist abgerissen. ▶ versucht es nochmal.")
                    return@launch
                }
                _state.value = CastState(Status.LOADING, startMs)
            }
            sources.forEachIndexed { i, source ->
                if (i > 0) _state.value = CastState(Status.LOADING, startMs, notice = "Versuche einen anderen Weg …")
                val url = prepare(source) ?: return@forEachIndexed
                when (tryLoad(item, source, url, startMs)) {
                    Outcome.PLAYING -> {
                        workedRoute = source.route
                        current = Current(item, sources, source, url)
                        playingSince = System.currentTimeMillis()
                        // Der Dienst bleibt: Aus dem Hintergrund ließe er sich für die nächste Folge nicht neu starten. Wie wach, bestimmt publish().
                        if (source.route == Route.DIRECT) relay.stopLive()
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
        LanAddress.find(context) == null -> (if (BuildConfig.REMOTE) "Fernbedienung" else "Handy") + " und Fernseher müssen im selben WLAN sein."
        item.isLive -> "Der Sender lässt sich auf diesem Gerät gerade nicht abspielen. Er ist vielleicht offline oder nutzt ein Format, das es nicht kennt."
        else -> "Dieses Gerät kann das Format der Datei nicht abspielen." + if (BuildConfig.REMOTE) "" else " Auf dem Handy läuft sie trotzdem."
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

    override var timer = false
        set(on) {
            if (field == on) return
            field = on
            if (on) { if (session != null && !RelayService.active) RelayService.start(context, _device.value, RelayService.Hold.NONE) }
            else if (current == null && !adopted && loading?.isActive != true && selecting?.isActive != true) releaseRelay()
        }

    private fun releaseRelay() {
        relay.stopLive()
        if (timer) RelayService.hold(RelayService.Hold.NONE) else RelayService.stop(context)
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
        // Holt der Fernseher das Bild selbst, muss dieses Gerät nur wach sein, solange danach noch eine Folge kommt.
        current?.takeIf { it.source.route == Route.DIRECT }?.let {
            RelayService.hold(if (status != Status.PAUSED && (it.item as? Playable.Show)?.next != null) RelayService.Hold.AWAKE else RelayService.Hold.NONE)
        }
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
        cancelSelect()
        loading?.cancel()
        current = null
        adopted = false
        mayAdopt = false
        client?.stop()
        releaseRelay()
        _state.value = CastState()
    }

    override fun disconnect() {
        cancelSelect()
        refreshPosition()
        try {
            CastContext.getSharedInstance()?.sessionManager?.endCurrentSession(true)
        } catch (_: IllegalStateException) {
            // Verbindung ist schon weg.
        }
        disconnected()
    }

    /** Der Fernseher bestätigt erst nach einem Moment; schnelle Tastendrücke sollen sich trotzdem addieren. */
    private var wanted = 0f
    private var wantedAt = 0L

    /**
     * Gleich nach dem Verbinden heisst 0 nur "noch nicht gemeldet". Von dort aus einen Schritt lauter zu stellen, würde das Gerät
     * auf 5 % setzen, und zwar für alles, was darauf läuft.
     */
    override var volumeKnown = false
        private set
    private fun volumeUnknown() { volumeKnown = false; wantedAt = 0 }
    private val volumes = object : Cast.Listener() { override fun onVolumeChanged() { volumeKnown = true } }

    override fun louder(by: Float) {
        if (session?.isConnected != true || !volumeKnown && volume == 0f) return
        super.louder(by)
    }

    override var volume: Float
        get() = if (SystemClock.elapsedRealtime() - wantedAt < 1_500) wanted else try { session?.volume?.toFloat() ?: 0f } catch (_: IllegalStateException) { 0f }
        set(value) {
            wanted = value.coerceIn(0f, 1f)
            wantedAt = SystemClock.elapsedRealtime()
            try { session?.volume = wanted.toDouble() } catch (_: Exception) { /* Verbindung gerade weg */ }
        }

    override var muted: Boolean
        get() = try { session?.isMute == true } catch (_: IllegalStateException) { false }
        set(value) { try { session?.isMute = value } catch (_: Exception) { /* Verbindung gerade weg */ } }
}
