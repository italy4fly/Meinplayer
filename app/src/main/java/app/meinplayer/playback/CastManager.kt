package app.meinplayer.playback

import android.content.Context
import android.net.Uri
import android.os.SystemClock
import androidx.mediarouter.media.MediaRouteSelector
import androidx.mediarouter.media.MediaRouter
import app.meinplayer.GADGET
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
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.Executors
import kotlin.coroutines.resume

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
    /** Angehalten, bevor es lief oder während die Verbindung weg war: Am Fernseher ist dann nichts, und Play fängt hier wieder an. */
    private class Held(val item: Playable, val sources: List<CastSource>, val positionMs: Long)
    private var held: Held? = null
    /** Was gerade geladen wird. */
    private var wanting: Held? = null
    private var reloads = 0
    private var owner = ""
    private var line: String? = null
    private var quick = false
    private var playingSince = 0L
    /** Dieser Titel lief hier schon: Dann ist eine Störung meist nur das Internet, und Warten lohnt sich. */
    private var worked: String? = null
    /** Die Adressen, die der Fernseher dafür bekam. */
    private val asked = HashSet<String>()
    /** Was er früher von hier bekam. Davon kann noch ein Rest zu sehen sein: Das ist niemand anderes, und sein Ende sagt nichts. */
    private val past = HashSet<String>()
    /** Ein Auftrag ist unterwegs: Bis er ankommt, zeigt der Fernseher noch, was vorher war. */
    private var sending: Any? = null
    /** Dieses Gerät konnte dem Fernseher keinen Anschluss anbieten. */
    private var closed = false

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
        selecting = work({ failed("Die Verbindung zu ${tv.name} hat nicht geklappt. Versuch es noch einmal.") }) {
            if (withTimeoutOrNull(8_000) { _available.first { it } } == null) return@work failed("Google Cast ist auf diesem Gerät nicht verfügbar. Aktualisiere die Google-Play-Dienste und starte es neu.")
            if (LanAddress.find(context) == null) return@work failed("Dieses Gerät ist nicht im WLAN. Verbinde es mit demselben WLAN wie ${tv.name}.")
            scan(true)
            repeat(2) { attempt ->
                val route = route(tv, if (attempt == 0) 15_000 else 5_000) ?: return@work failed("${tv.name} wurde nicht gefunden. Ist das Gerät eingesteckt und im selben WLAN?")
                val wait = CompletableDeferred<Boolean>().also { answer = it }
                // Noch von einer abgerissenen Verbindung ausgewählt: Erst lösen, sonst passiert nichts.
                if (route.isSelected) { router.unselect(MediaRouter.UNSELECT_REASON_STOPPED); delay(300) }
                router.selectRoute(route)
                if (withTimeoutOrNull(15_000) { wait.await() } == true) return@work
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
                line = it.customData?.optString("line")?.ifEmpty { null },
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
        held = null
        asked.clear()
        past.clear()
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

    override fun load(item: Playable, sources: List<CastSource>, startMs: Long, owner: String, line: String?, quick: Boolean) {
        if (worked != item.key) worked = null
        // Denselben Titel nochmals: Was davon noch zu sehen ist, bis das Neue kommt, ist nicht das einer anderen App.
        val mine = client?.mediaStatus?.takeIf { worked != null && it.playerState != MediaStatus.PLAYER_STATE_IDLE }?.mediaInfo?.contentId?.takeIf { it in asked }
        past += asked
        asked.clear()
        mine?.let { asked += it }
        reloads = 0
        this.owner = owner
        this.line = line
        this.quick = quick
        RelayService.start(context, _device.value)
        start(item, sources, startMs)
    }

    /** Auch nach einem ganz unerwarteten Fehler darf die Anzeige nicht für immer laden. Gemeldet wird er vom Scope. */
    private fun work(onCrash: () -> Unit, block: suspend CoroutineScope.() -> Unit) = scope.launch {
        try { block() } catch (e: CancellationException) { throw e } catch (e: Exception) { if (isActive) onCrash(); throw e }
    }

    private fun start(item: Playable, sources: List<CastSource>, startMs: Long) {
        loading?.cancel()
        // Was dort eben noch lief, soll diesem Titel weichen.
        if (adopted) client?.mediaStatus?.mediaInfo?.contentId?.let { past += it }
        current = null
        held = null
        wanting = Held(item, sources, startMs)
        adopted = false
        mayAdopt = false
        if (session == null) {
            releaseRelay()
            _state.value = CastState(Status.ERROR, startMs, error = "Die Verbindung zum Fernseher ist abgerissen. Verbinde dich bitte neu.")
            return
        }
        _state.value = CastState(Status.LOADING, positionMs = startMs)
        loading = work({ loading = null; broken(item, sources, startMs) }) {
            val until = SystemClock.elapsedRealtime() + Detour.PATIENT_MS
            // In einer Pause nur, was eben lief: Kommt das Internet gerade zurück, soll das Bild nicht deshalb schlechter werden.
            var ways = sources
            while (true) {
                if (attempt(item, sources, ways, startMs)) return@work
                if (!patient(item) || SystemClock.elapsedRealtime() > until) break
                // Ohne den Dienst schliefe das Gerät ein, und niemand versuchte es wieder.
                RelayService.hold(RelayService.Hold.STREAM)
                _state.value = CastState(Status.LOADING, startMs, notice = PlaybackController.OFFLINE)
                if (interrupted()) { loading = null; endedElsewhere(); return@work }
                ways = sources.filter { it.streamId == sources.first().streamId }
            }
            loading = null // sonst hielte giveUp() den Versuch noch für offen
            broken(item, sources, startMs)
        }
    }

    /** Lief es schon, und liegt es weder am Zugang noch am Format? */
    private fun patient(item: Playable): Boolean {
        val http = relay.upstreamError
        if (worked != item.key || session == null || refuses(http) || http == 404 || http == 410) return false
        // Mit mehreren Zugängen könnte der Fernseher auch abgewiesen worden sein, ohne es zu sagen: Das klärt dann PlaybackController.
        return relay.lost || !relay.served && !quick
    }

    /** Ein paar Sekunden bis zum nächsten Versuch. @return true, wenn inzwischen jemand am Fernseher Schluss gemacht oder etwas anderes gestartet hat */
    private suspend fun interrupted(): Boolean {
        repeat(12) {
            delay(500)
            val status = client?.mediaStatus
            val id = status?.mediaInfo?.contentId ?: return@repeat
            val idle = status.playerState == MediaStatus.PLAYER_STATE_IDLE
            if (id in asked) { if (idle && status.idleReason == MediaStatus.IDLE_REASON_CANCELED) return true } else if (!idle && id !in past) return true
        }
        return false
    }

    /** Einmal alle Wege. @return false, wenn keiner ging */
    private suspend fun attempt(item: Playable, sources: List<CastSource>, ways: List<CastSource>, startMs: Long): Boolean {
        relay.upstreamError = 0
        relay.served = false
        relay.lost = false
        closed = false
        // Kurzer WLAN-Aussetzer: Die Verbindung kommt meist von selbst zurück. Bis dahin wäre jeder Sender "offline".
        if (session?.isConnected != true || client == null) {
            _state.value = CastState(Status.LOADING, startMs, notice = "Verbindung unterbrochen, verbinde neu …")
            if (withTimeoutOrNull(12_000) { while (session?.isConnected != true || client == null) delay(200) } == null) {
                if (patient(item)) return false
                releaseRelay()
                _state.value = CastState(Status.ERROR, startMs, error = "Die Verbindung zum Fernseher ist abgerissen. ▶ versucht es nochmal.")
                return true
            }
            _state.value = CastState(Status.LOADING, startMs)
        }
        // Beim Warten steht schon da, worauf man wartet.
        val waiting = _state.value.notice == PlaybackController.OFFLINE
        ways.forEachIndexed { i, source ->
            if (i > 0 && !waiting) _state.value = CastState(Status.LOADING, startMs, notice = "Versuche einen anderen Weg …")
            // Mit einem anderen Zugang geht es schneller, als hier jeden Weg abzuklappern.
            if (quick && refuses(relay.upstreamError)) return@forEachIndexed
            val url = prepare(source) ?: return@forEachIndexed
            asked += url
            val order = Any().also { sending = it }
            when (try { tryLoad(item, source, url, startMs) } finally { if (sending === order) sending = null }) {
                Outcome.PLAYING -> {
                    workedRoute = source.route
                    worked = item.key
                    current = Current(item, sources, source, url)
                    playingSince = System.currentTimeMillis()
                    // Der Dienst bleibt: Aus dem Hintergrund ließe er sich für die nächste Folge nicht neu starten. Wie wach, bestimmt publish().
                    if (source.route == Route.DIRECT) relay.stopAll()
                    listener?.onSourceChosen(source)
                    loading = null // ab hier gelten wieder die Meldungen des Fernsehers
                    update()
                    return true
                }
                Outcome.TAKEN_OVER -> {
                    loading = null
                    endedElsewhere()
                    return true
                }
                Outcome.FAILED -> Unit
            }
        }
        return false
    }

    /** Kommt vielleicht noch ein anderer Zugang dran, bleibt der Dienst bis [giveUp]: Aus dem Hintergrund ließe er sich nicht neu starten. */
    private fun broken(item: Playable, sources: List<CastSource>, positionMs: Long) {
        if (quick) relay.stopAll() else releaseRelay()
        _state.value = CastState(Status.ERROR, positionMs, error = failureText(item, sources), refused = refuses(relay.upstreamError), served = relay.served)
    }

    override fun giveUp() { if (loading?.isActive != true && selecting?.isActive != true && current == null) releaseRelay() }

    /** Am Fernseher beendet oder von einer anderen App übernommen – nicht dagegen ankämpfen. */
    private fun endedElsewhere() {
        current = null
        held = null
        adopted = false
        releaseRelay()
        _state.value = CastState()
        listener?.onStoppedOnDevice()
    }

    internal fun failureText(item: Playable, sources: List<CastSource>) = when {
        sources.isEmpty() -> "Für diesen Inhalt gibt es keinen Weg zum Fernseher."
        LanAddress.find(context) == null -> (if (BuildConfig.REMOTE) "Fernbedienung" else GADGET) + " und Fernseher müssen im selben WLAN sein."
        closed -> (if (BuildConfig.REMOTE) "Die Fernbedienung" else "Dein $GADGET") + " kann das Bild gerade nicht an den Fernseher weiterreichen. Schliess die App ganz und öffne sie neu."
        session?.isConnected == false -> "Die Verbindung zum Fernseher ist abgerissen. ▶ versucht es nochmal."
        refuses(relay.upstreamError) || relay.upstreamError >= 500 -> trouble(item, relay.upstreamError, false, null)
        relay.lost || !item.isLive && worked == item.key && !relay.served -> "Keine Verbindung. Prüfe dein Internet und versuche es erneut."
        item.isLive -> "Der Sender lässt sich auf diesem Gerät gerade nicht abspielen. Er ist vielleicht offline oder nutzt ein Format, das es nicht kennt."
        else -> "Dieses Gerät kann das Format der Datei nicht abspielen." + if (BuildConfig.REMOTE) "" else " Auf dem $GADGET läuft sie trotzdem."
    }

    /** Liefert die Adresse, die der Fernseher aufrufen soll, und startet dafür nötigenfalls das Relay. */
    internal suspend fun prepare(source: CastSource): String? {
        // Erst die eigene Verbindung zum Anbieter schließen: Viele Zugänge erlauben nur einen Stream.
        if (relay.stopAll()) delay(800)
        if (source.route == Route.DIRECT) return source.url
        val host = LanAddress.find(context) ?: return null
        try { withContext(Dispatchers.IO) { relay.start() } } catch (_: IOException) { closed = true; return null }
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
            .setCustomData(JSONObject().put("key", item.key).put("owner", owner).apply { line?.let { put("line", it) } })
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
        relay.stopAll()
        if (timer) RelayService.hold(RelayService.Hold.NONE) else RelayService.stop(context)
    }

    // ---- Status ----

    private val callback = object : RemoteMediaClient.Callback() {
        override fun onStatusUpdated() = update()
    }

    /** Zeigt der Fernseher inzwischen etwas, das nicht von hier kommt? */
    private fun taken(): Boolean {
        val status = client?.mediaStatus ?: return false
        val id = status.mediaInfo?.contentId ?: return false
        return current == null && !adopted && sending == null && status.playerState != MediaStatus.PLAYER_STATE_IDLE && id !in asked && id !in past
    }

    private fun update() {
        // Während des Ladens bestimmt start() den Zustand – sonst flackern alte Meldungen durch.
        if (loading?.isActive == true) return
        if (held != null) { if (taken()) endedElsewhere(); return }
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
                    broken(item, sources, position)
                }
            }
        }
    }

    override fun refreshPosition() {
        val s = _state.value
        if (loading?.isActive == true || held != null || s.status != Status.PLAYING && s.status != Status.PAUSED) return
        val client = client ?: return
        _state.value = s.copy(positionMs = client.approximateStreamPosition, durationMs = client.streamDuration.coerceAtLeast(0))
    }

    // ---- Steuerung ----

    override fun setPlaying(play: Boolean) {
        val h = held
        when {
            play && h != null -> { RelayService.start(context, _device.value); start(h.item, h.sources, h.positionMs) }
            !play && loading?.isActive == true -> wanting?.let(::hold)
            h == null -> client?.let { if (play) it.play() else it.pause() }
        }
    }

    /** Pause, bevor ein Bild da ist: nicht heimlich weiter versuchen, sonst liefe der Film später allein an. */
    private fun hold(what: Held) {
        val others = taken()
        loading?.cancel()
        loading = null
        if (others) return endedElsewhere()
        held = what
        // Hat der Fernseher den Auftrag schon, finge er sonst selbst damit an. Dass er danach still ist, war dann niemand am Fernseher.
        client?.stop()
        past += asked
        asked.clear()
        releaseRelay()
        _state.value = CastState(Status.PAUSED, what.positionMs)
    }

    override fun seekTo(positionMs: Long) {
        held?.let { held = Held(it.item, it.sources, positionMs) } ?: client?.seek(MediaSeekOptions.Builder().setPosition(positionMs).build())
        _state.value = _state.value.copy(positionMs = positionMs)
    }

    override fun stop() {
        cancelSelect()
        // Schaut dort inzwischen jemand anderes, geht das diese App nichts an.
        val others = taken()
        loading?.cancel()
        current = null
        held = null
        adopted = false
        mayAdopt = false
        worked = null
        if (!others) client?.stop()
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
