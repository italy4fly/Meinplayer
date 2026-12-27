package app.meinplayer.playback

import android.content.Context
import android.os.PowerManager
import android.os.SystemClock
import android.widget.Toast
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.audio.TeeAudioProcessor
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy
import androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.media3.extractor.ts.DefaultTsPayloadReaderFactory
import androidx.media3.session.MediaSession
import app.meinplayer.BuildConfig
import app.meinplayer.core.Catalog
import app.meinplayer.core.ChannelView
import app.meinplayer.core.KidsAccess
import app.meinplayer.core.KidsPolicy
import app.meinplayer.core.LiveChannel
import app.meinplayer.core.LiveVariant
import app.meinplayer.core.Program
import app.meinplayer.core.Movie
import app.meinplayer.core.XtreamException
import app.meinplayer.data.Keys
import app.meinplayer.data.Progress
import app.meinplayer.data.Repository
import app.meinplayer.data.Tv
import app.meinplayer.data.UserStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import java.time.LocalDate
import java.time.ZoneId

enum class Status { IDLE, LOADING, PLAYING, PAUSED, ENDED, ERROR }

data class PlayState(
    val item: Playable? = null,
    val status: Status = Status.IDLE,
    /** Name des Fernsehers, falls dort abgespielt wird. */
    val device: String? = null,
    val positionMs: Long = 0,
    val durationMs: Long = 0,
    val notice: String? = null,
    val error: String? = null,
) {
    val casting get() = device != null
    val canSeek get() = item?.isLive == false && durationMs > 0
}

/** Eine Fernbedienung für alles: Zapping, Fortsetzen, Fehlerbehandlung – egal ob Handy oder Fernseher. */
@OptIn(UnstableApi::class)
class PlaybackController(
    private val context: Context,
    private val http: OkHttpClient,
    private val repository: Repository,
    private val user: UserStore,
    private val cast: CastTarget,
    private val scope: CoroutineScope,
    private val remote: Boolean = false,
) : CastTarget.Listener {

    private val _state = MutableStateFlow(PlayState())
    val state: StateFlow<PlayState> = _state.asStateFlow()

    /** Großer Player sichtbar? */
    val expanded = MutableStateFlow(false)

    /** Der lokale Player, solange auf dem Handy abgespielt wird. */
    private val _local = MutableStateFlow<ExoPlayer?>(null)
    val local: StateFlow<ExoPlayer?> = _local.asStateFlow()
    private val _tracks = MutableStateFlow(Tracks.EMPTY)
    val tracks: StateFlow<Tracks> = _tracks.asStateFlow()
    private val _sleepAt = MutableStateFlow<Long?>(null)
    /** Zeitpunkt (elapsedRealtime), zu dem der Schlummer-Timer stoppt. */
    val sleepAt: StateFlow<Long?> = _sleepAt.asStateFlow()

    private var mediaSession: MediaSession? = null
    private var sources: List<LocalSource> = emptyList()
    private var sourceIndex = 0
    private var retries = 0
    /** Diese Quelle hat seit dem Einschalten schon ein Bild geliefert. */
    @Volatile private var sourceWorked = false
    /** Seit [startedAt] kam von irgendeiner Quelle ein Bild. */
    private var everWorked = false
    private var startedAt = 0L
    private var retryJob: Job? = null
    private var playingSince = 0L
    private var waitingSince = 0L
    private var lastSaved = 0L
    private var backgrounded = false
    private var startJob: Job? = null
    /** Beim schnellen Zappen wird erst der Sender eingeschaltet, bei dem man bleibt. */
    private var zapJob: Job? = null
    /** Im Kinderprofil wird vor dem Start noch das Genre nachgeschlagen. */
    private var checkJob: Job? = null
    /** Fernbedienung: Die Verbindung zum Fernseher wird für den gewählten Titel gerade aufgebaut. */
    private var connecting = false
    /** Fernbedienung: Was vor einem Verbindungsabriss lief, mit allem, was die Meldung des Fernsehers nicht verrät. */
    private var previous: Playable? = null
    private var viewing: Viewing? = null
    /** Vom Fernseher gemeldet, bevor die Inhalte geladen waren. */
    private var unresolved: RemoteMedia? = null

    init {
        cast.listener = this
        cast.state.onEach { s ->
            // IDLE heißt "getrennt oder beendet" und kommt vor dem Rückruf dazu – es darf die letzte Position nicht löschen.
            if (s.status != Status.IDLE && zapJob?.isActive != true && checkJob?.isActive != true && _state.value.casting && _state.value.item != null) _state.update {
                it.copy(status = s.status, positionMs = s.positionMs, durationMs = s.durationMs, notice = s.notice, error = s.error)
            }
        }.launchIn(scope)
        // Beim Übertragen schläft das Handy ein; ohne Wecksperre würden Schlummer-Timer und Sendeschluss für Kinder verschlafen.
        val lock = context.getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "MeinPlayer:sleep").apply { setReferenceCounted(false) }
        val bedtime = combine(_state, user.family) { s, f -> s.casting && s.item is Playable.Live && s.status != Status.ERROR && f.active.child && f.active.access.daytimeOnly }
            .distinctUntilChanged().map { limited -> if (limited) SystemClock.elapsedRealtime() + untilEvening() else null }
        combine(_sleepAt, _state.map { it.casting }.distinctUntilChanged(), bedtime) { at, casting, end -> listOfNotNull(at.takeIf { casting || remote }, end).maxOrNull() }.distinctUntilChanged().onEach { at ->
            if (at != null) lock.acquire((at - SystemClock.elapsedRealtime()).coerceAtLeast(0) + 60_000) else if (lock.isHeld) lock.acquire(30_000) // das Ausschalten des Fernsehers braucht noch einen Moment
        }.launchIn(scope)
        repository.library.onEach { library ->
            val media = unresolved
            if (library != null && media != null && _state.value.item is Playable.External) { _state.update { it.copy(item = restore(media)) }; recognise(media) }
        }.launchIn(scope)
        scope.launch {
            while (true) {
                delay(500)
                tick()
            }
        }
    }

    // ---- Starten ----

    fun playLive(channel: LiveChannel, siblings: List<LiveChannel>, variant: LiveVariant? = null) {
        val chosen = variant ?: variantOf(channel)
        // Auch nach einem einzelnen Suchtreffer oder Favoriten soll man weiterschalten können.
        val list = if (siblings.size < 2) repository.library.value?.channels.orEmpty() else siblings
        val item = Playable.Live(channel, chosen, list.ifEmpty { listOf(channel) })
        if (refused(item)) return
        if (variant != null) user.update { it.copy(variants = it.variants + (channel.key to variant.streamId)) }
        user.addRecent(channel.key)
        play(item)
    }

    private fun variantOf(channel: LiveChannel) =
        Sources.defaultVariant(channel, user.data.value.variants[channel.key], if (BuildConfig.TV) user.family.value.uhd else null)

    fun playCatchUp(channel: LiveChannel, program: Program) = play(Playable.CatchUp(channel, program))
    fun playMovie(movie: Movie, fromStart: Boolean = false) = play(Playable.Film(movie), if (fromStart) 0 else null)
    fun playEpisode(item: Playable.Show, fromStart: Boolean = false) = play(item, if (fromStart) 0 else null)

    /** @param startMs null = dort weitermachen, wo zuletzt aufgehört wurde */
    fun play(item: Playable, startMs: Long? = null) {
        if (refused(item)) return
        saveProgress()
        val start = startMs ?: resumePosition(item)
        expanded.value = true
        begin(item, start)
    }

    private fun begin(item: Playable, startMs: Long) {
        startJob?.cancel()
        checkJob?.cancel()
        retryJob?.cancel()
        zapJob?.cancel()
        unresolved = null
        previous = null
        blocked(item)?.let { return block(item, it) }
        if (needsGenre(item)) return check(item, startMs)
        val device = cast.device.value
        if (remote && device == null) return connect(item, startMs)
        connecting = false
        val hadLocal = _local.value?.mediaItemCount?.let { it > 0 } == true
        _state.value = PlayState(item, Status.LOADING, device, startMs, _state.value.durationMs.takeIf { _state.value.item?.key == item.key } ?: 0)
        if (device == null) {
            startLocal(item, startMs)
            return
        }
        stopLocal()
        startJob = scope.launch {
            // Viele Anbieter erlauben nur einen Stream gleichzeitig – dem alten kurz Zeit zum Schließen geben.
            if (hadLocal) delay(800)
            val api = repository.api ?: return@launch
            val list = Sources.cast(item, api, formats(), user.data.value.settings.castMode, cast.workedRoute)
            cast.load(item, list, startMs, user.active.id)
        }
    }

    /** Fernbedienung: Erst jetzt verbinden – nicht schon beim Entsperren, das würde den Fernseher einschalten oder etwas anderes unterbrechen. */
    private fun connect(item: Playable, startMs: Long) {
        val tv = user.family.value.tv
        if (tv == null) {
            _state.value = PlayState(item, Status.ERROR, error = "Wähle zuerst einen Fernseher aus.")
            return
        }
        connecting = true
        _state.value = PlayState(item, Status.LOADING, tv.name, startMs, notice = "Verbinde mit ${tv.name} …")
        cast.select(tv)
    }

    override fun onConnectFailed(reason: String) {
        if (!connecting) return
        connecting = false
        zapJob?.cancel()
        checkJob?.cancel()
        _state.update { it.copy(status = Status.ERROR, device = null, notice = null, error = reason) }
    }

    /** Läuft gerade etwas, zieht es auf den neuen Fernseher um. */
    fun chooseTv(tv: Tv) {
        val before = _state.value
        val same = user.family.value.tv?.id == tv.id
        user.setTv(tv)
        if (same && !connecting) return
        if (cast.device.value != null) cast.disconnect()
        val now = _state.value
        if (now.item != null && now.item !is Playable.External && (before.status == Status.PLAYING || before.status == Status.LOADING || before.status == Status.ERROR && before.device == null)) begin(now.item, if (now.item.isLive) 0 else now.positionMs)
    }

    /** Aus-Taste: Wiedergabe beenden und den Fernseher wieder freigeben. */
    fun powerOff() {
        stop()
        cast.disconnect()
    }

    /** Auf welchem Fernseher das landet, worum es gerade geht. */
    private fun screenName() = cast.device.value ?: if (remote) user.family.value.tv?.name else null

    // ---- Kinder ----

    private var policy: Triple<KidsAccess, Catalog?, KidsPolicy>? = null

    /**
     * Zweites Schloss hinter den gefilterten Listen: Hier kommt alles vorbei, auch Wiederholen, nächste Folge und Zurückkehren in die App.
     * Liefert den Grund, warum etwas in diesem Profil nicht läuft.
     */
    private fun blocked(item: Playable): String? {
        val profile = user.active
        if (!profile.child) return null
        val catalog = repository.catalog.value
        val rules = policy?.takeIf { it.first == profile.access && it.second === catalog }?.third
            ?: KidsPolicy(profile.access, catalog ?: Catalog()).also { policy = Triple(profile.access, catalog, it) }
        val allowed = when (item) {
            is Playable.Live -> rules.allows(item.channel)
            is Playable.CatchUp -> rules.allows(item.channel)
            is Playable.Film -> rules.allows(item.movie)
            is Playable.Show -> rules.allows(item.series)
            is Playable.External -> false
        }
        return when {
            !allowed -> "Das ist hier nicht freigegeben. Frag Mama oder Papa."
            !profile.access.daytimeOnly -> null
            item is Playable.Live && !KidsPolicy.daytime(System.currentTimeMillis() / 1000) -> BEDTIME
            item is Playable.CatchUp && !KidsPolicy.daytime(item.program.start, item.program.end) -> "Diese Sendung lief am Abend. Such dir eine vom Tag aus."
            else -> null
        }
    }

    /** Läuft gerade etwas Erlaubtes, bleibt es an: Ein Tipp auf etwas Gesperrtes gibt nur den Grund an. */
    private fun refused(item: Playable): Boolean {
        val now = _state.value
        if (now.item == null || now.item.key == item.key || now.status == Status.ERROR || now.status == Status.ENDED) return false
        val reason = blocked(item) ?: return false
        Toast.makeText(context, reason, Toast.LENGTH_LONG).show()
        return true
    }

    private fun needsGenre(item: Playable): Boolean = user.active.child && policy?.third?.let {
        when (item) { is Playable.Film -> it.needsGenre(item.movie); is Playable.Show -> it.needsGenre(item.series); else -> false }
    } == true

    /** Viele Listen nennen kein Genre. Ein Horrorfilm in der Kinder-Kategorie fällt erst in den Details auf. */
    private fun check(item: Playable, startMs: Long) {
        stopLocal()
        _state.value = PlayState(item, Status.LOADING, screenName(), startMs)
        val profile = user.active.id
        checkJob = scope.launch {
            val known = try {
                when (item) {
                    is Playable.Film -> item.copy(movie = item.movie.copy(genre = repository.movieDetails(item.movie.id)?.genre.orEmpty()))
                    is Playable.Show -> item.copy(series = item.series.copy(genre = repository.seriesDetails(item.series.id)?.genre.orEmpty()))
                    else -> item
                }
            } catch (e: XtreamException) {
                if (cast.device.value != null) cast.stop()
                _state.update { it.copy(status = Status.ERROR, error = e.message ?: "Keine Verbindung. Prüfe dein Internet und versuche es erneut.") }
                return@launch
            }
            checkJob = null
            if (user.active.id == profile) begin(known, startMs)
        }
    }

    private fun untilEvening(): Long =
        (LocalDate.now().atTime(20, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli() - System.currentTimeMillis()).coerceAtLeast(0)

    private fun block(item: Playable, reason: String) {
        stopLocal()
        val device = cast.device.value
        if (device != null || connecting) cast.stop()
        connecting = false
        _state.value = PlayState(item, Status.ERROR, device, error = reason)
    }

    private fun formats() = repository.account.value?.formats.orEmpty()

    fun resumePosition(item: Playable): Long =
        if (item is Playable.Film || item is Playable.Show)
            user.data.value.progress[item.key]?.takeIf { !it.finished && it.positionMs > 30_000 }?.let { it.positionMs - 3_000 } ?: 0
        else 0

    fun retry() {
        val s = _state.value
        s.item?.takeIf { it !is Playable.External }?.let { begin(it, if (it.isLive) 0 else s.positionMs) }
    }

    // ---- Zapping / Folgen ----

    fun canStep(delta: Int): Boolean = when (val item = _state.value.item) {
        is Playable.Live -> item.siblings.size > 1
        is Playable.Show -> (if (delta > 0) item.next else item.previous) != null
        else -> false
    }

    fun step(delta: Int) {
        if (!canStep(delta)) return
        when (val item = _state.value.item) {
            is Playable.Live -> {
                val list = item.siblings
                val at = list.indexOfFirst { it.key == item.channel.key }
                val target = list[(at + delta).mod(list.size)]
                zapJob?.cancel()
                saveProgress()
                startJob?.cancel()
                // Sofort zeigen, wohin es geht; der alte Stream macht schon Platz.
                stopLocal()
                val variant = variantOf(target)
                _state.update { PlayState(Playable.Live(target, variant, list), Status.LOADING, it.device) }
                zapJob = scope.launch {
                    delay(ZAP_DELAY_MS)
                    zapJob = null
                    // Nicht über play(): Eine eben verkleinerte Fernbedienung soll nicht wieder aufspringen.
                    user.addRecent(target.key)
                    begin(Playable.Live(target, variant, list), 0)
                }
            }
            is Playable.Show -> (if (delta > 0) item.next else item.previous)?.let { play(item.copy(episode = it)) }
            else -> Unit
        }
    }

    // ---- Bedienung ----

    fun togglePlay() {
        val s = _state.value
        when {
            s.item == null -> Unit
            s.status == Status.ERROR || s.status == Status.ENDED && s.item.isLive -> retry()
            s.status == Status.ENDED -> begin(s.item, 0)
            s.casting -> cast.setPlaying(s.status != Status.PLAYING)
            // Nach dem Trennen vom Fernseher ist lokal noch nichts geladen.
            _local.value?.mediaItemCount.let { it == null || it == 0 } -> begin(s.item, if (s.item.isLive) 0 else s.positionMs)
            else -> _local.value?.let { p ->
                // Pausiertes Live-TV wieder am aktuellen Punkt fortsetzen statt Minuten hinterher.
                if (!p.playWhenReady && s.item.isLive) retry() else p.playWhenReady = !p.playWhenReady
            }
        }
    }

    fun pause() {
        if ((zapJob?.isActive == true || checkJob?.isActive == true) && !_state.value.casting) { zapJob?.cancel(); checkJob?.cancel(); return park() }
        when {
            _state.value.casting -> cast.setPlaying(false)
            broken() -> park()
            else -> _local.value?.pause()
        }
    }

    private fun broken() = retryJob?.isActive == true || _local.value?.playerError != null

    /** Pausiert, während die Verbindung weg ist: nicht heimlich weiter verbinden, Play macht an derselben Stelle weiter. */
    private fun park() {
        stopLocal()
        _state.update { it.copy(status = Status.PAUSED, notice = null) }
    }

    fun seekTo(positionMs: Long) {
        val s = _state.value
        if (!s.canSeek) return
        val target = positionMs.coerceIn(0, s.durationMs)
        // Der Film ist am Fernseher schon zu Ende: Zurückspulen heißt, ihn an dieser Stelle neu zu starten. Vorspulen heißt dann nichts mehr.
        if (s.status == Status.ENDED && s.item != null && _local.value == null) {
            if (target < s.durationMs - 1_000) begin(s.item, target)
            return
        }
        _state.update { it.copy(positionMs = target) }
        if (s.casting) cast.seekTo(target) else _local.value?.seekTo(target)
    }

    fun seekBy(deltaMs: Long) = seekTo(_state.value.positionMs + deltaMs)

    fun stop() {
        saveProgress()
        zapJob?.cancel()
        unresolved = null
        viewing = null
        startJob?.cancel()
        checkJob?.cancel()
        val casting = _state.value.casting || connecting
        connecting = false
        previous = null
        _state.value = PlayState()
        expanded.value = false
        _sleepAt.value = null
        cast.timer = false
        if (casting) cast.stop()
        stopLocal()
    }

    /** Zurück-Taste im großen Player: Auf dem Handy endet die Wiedergabe, auf dem Fernseher läuft sie weiter. */
    fun collapse() {
        if (_state.value.casting) expanded.value = false else stop()
    }

    fun setSleepTimer(minutes: Int?) {
        _sleepAt.value = minutes?.let { SystemClock.elapsedRealtime() + it * 60_000L }
        cast.timer = minutes != null
    }

    fun selectTrack(group: Tracks.Group, index: Int) {
        val p = _local.value ?: return
        p.trackSelectionParameters = p.trackSelectionParameters.buildUpon()
            .setTrackTypeDisabled(group.type, false)
            .setOverrideForType(TrackSelectionOverride(group.mediaTrackGroup, index))
            .build()
        val language = group.getTrackFormat(index).language?.takeIf { it != "und" }
        val before = choice()
        choice = if (group.type == C.TRACK_TYPE_AUDIO) before.copy(audio = language) else before.copy(text = language, subtitles = language != null)
    }

    /** Was bei einer Serie oder einem Film eingestellt wurde, gilt auch für die nächste Folge und nach einer Pause. */
    private data class Choice(val of: String, val audio: String? = null, val text: String? = null, val subtitles: Boolean = false)
    private var choice: Choice? = null
    private fun owner(item: Playable?) = (item as? Playable.Show)?.series?.id?.toString() ?: item?.key.orEmpty()
    private fun choice() = owner(_state.value.item).let { of -> choice?.takeIf { it.of == of } ?: Choice(of) }

    private fun applyChoice(p: ExoPlayer) {
        val c = choice()
        p.trackSelectionParameters = p.trackSelectionParameters.buildUpon()
            .clearOverridesOfType(C.TRACK_TYPE_AUDIO).clearOverridesOfType(C.TRACK_TYPE_TEXT)
            .setPreferredAudioLanguages(*listOfNotNull(c.audio, "de", "deu", "ger").toTypedArray())
            .setPreferredTextLanguage(c.text).setTrackTypeDisabled(C.TRACK_TYPE_TEXT, !c.subtitles)
            .build()
    }

    /** "Einfacher Ton" mitten im Bild umschalten: Der Player wird dafür neu aufgebaut und macht an derselben Stelle weiter. */
    fun plainSound(on: Boolean) {
        user.bigScreen(plainSound = on)
        val s = _state.value
        val item = s.item ?: return
        if (s.casting) return
        saveProgress()
        startJob?.cancel()
        zapJob?.cancel()
        stopLocal()
        _state.update { it.copy(status = Status.LOADING, error = null) }
        zapJob = scope.launch {
            // Dem Anbieter Zeit geben, die alte Verbindung zu vergessen.
            delay(800)
            zapJob = null
            begin(item, if (item.isLive) 0 else s.positionMs)
        }
    }

    fun disableSubtitles() {
        choice = choice().copy(text = null, subtitles = false)
        val p = _local.value ?: return
        p.trackSelectionParameters = p.trackSelectionParameters.buildUpon()
            .clearOverridesOfType(C.TRACK_TYPE_TEXT).setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true).build()
    }

    // ---- App-Lebenszyklus ----

    fun onBackground() {
        saveProgress()
        val checking = checkJob?.isActive == true && !_state.value.casting
        if (!_state.value.casting) { zapJob?.cancel(); checkJob?.cancel() }
        val s = _state.value
        if (s.casting || s.item == null || s.status == Status.ERROR) return
        backgrounded = s.status == Status.PLAYING || s.status == Status.LOADING
        // Zu Ende bleibt zu Ende: Play beginnt dann von vorn und nicht in der letzten Sekunde.
        if (s.status == Status.ENDED) return stopLocal()
        // Verbindung ganz schließen, auch bei Filmen: Der Anbieter zählt offene Verbindungen, und oft ist nur eine erlaubt.
        // Sofort und nicht später, denn Android friert die App im Hintergrund bald ein.
        val alone = (repository.account.value?.maxConnections ?: 1) <= 1
        if (s.item.isLive || checking || broken() || BuildConfig.TV || alone) park() else _local.value?.pause()
    }

    fun onForeground() {
        val s = _state.value
        if (backgrounded && !s.casting && s.item?.isLive == true) begin(s.item, 0)
        backgrounded = false
    }

    // ---- Lokaler Player ----

    private fun ensurePlayer(): ExoPlayer = _local.value ?: run {
        val extractors = DefaultExtractorsFactory()
            .setTsExtractorFlags(DefaultTsPayloadReaderFactory.FLAG_ALLOW_NON_IDR_KEYFRAMES)
            .setTsExtractorTimestampSearchBytes(1500 * 188)
        val renderers = object : DefaultRenderersFactory(context) {
            override fun buildAudioSink(context: Context, enableFloatOutput: Boolean, enableAudioTrackPlaybackParams: Boolean) =
                DefaultAudioSink.Builder(context).setEnableFloatOutput(enableFloatOutput).setEnableAudioOutputPlaybackParameters(enableAudioTrackPlaybackParams)
                    .setAudioProcessors(arrayOf(TeeAudioProcessor(ear))).build()
        }
            // Software-Decoder für AC-3, E-AC-3, DTS und MP2, die vielen Handys fehlen.
            .setExtensionRendererMode(if (user.family.value.plainSound) DefaultRenderersFactory.EXTENSION_RENDERER_MODE_PREFER else DefaultRenderersFactory.EXTENSION_RENDERER_MODE_ON)
            .setEnableDecoderFallback(true)
        ExoPlayer.Builder(context, renderers)
            .setMediaSourceFactory(DefaultMediaSourceFactory(OkHttpDataSource.Factory(http), extractors).setLoadErrorHandlingPolicy(patience))
            .setLoadControl(DefaultLoadControl.Builder().setBufferDurationsMs(20_000, 60_000, 1_000, 2_500)
                // Eine TV-Box hat wenig Speicher und beendet bei Knappheit gern die ganze App.
                .apply { if (BuildConfig.TV) setTargetBufferBytes(64 * 1024 * 1024) }.build())
            .setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(), true)
            // Am Fernseher meldet schon der Wechsel der Bildfrequenz "Ton weg" – das ist kein gezogener Kopfhörer.
            .setHandleAudioBecomingNoisy(!BuildConfig.TV)
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .setSeekBackIncrementMs(10_000)
            .setSeekForwardIncrementMs(10_000)
            .build().also { p ->
                p.trackSelectionParameters = p.trackSelectionParameters.buildUpon()
                    .setPreferredAudioLanguages("de", "deu", "ger")
                    .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                    .build()
                p.addListener(playerEvents)
                mediaSession = MediaSession.Builder(context, p).build()
                _local.value = p
            }
    }

    /** Was es noch gar nicht gab, wird durch Wiederholen nicht besser. Fehlt mitten im laufenden Sender ein Stück, dagegen schon. */
    private val patience = object : DefaultLoadErrorHandlingPolicy() {
        override fun getRetryDelayMsFor(loadErrorInfo: LoadErrorHandlingPolicy.LoadErrorInfo): Long {
            val code = (loadErrorInfo.exception as? HttpDataSource.InvalidResponseCodeException)?.responseCode
            return if (!sourceWorked && (code == 404 || code == 410)) C.TIME_UNSET else super.getRetryDelayMsFor(loadErrorInfo)
        }
    }

    private fun startLocal(item: Playable, startMs: Long) {
        val api = repository.api ?: return
        sources = Sources.local(item, api, formats(), if (BuildConfig.TV) user.family.value.uhd else null)
        startedAt = SystemClock.elapsedRealtime()
        everWorked = false
        sourceIndex = 0
        retries = 0
        sourceWorked = false
        if (sources.isEmpty()) {
            _state.update { it.copy(status = Status.ERROR, error = "Dafür liefert der Anbieter keinen Stream.") }
            return
        }
        applyChoice(ensurePlayer())
        prepare(startMs, play = true)
    }

    private fun prepare(startMs: Long, play: Boolean) {
        val item = _state.value.item ?: return
        val source = sources.getOrNull(sourceIndex) ?: return
        val player = ensurePlayer()
        val media = MediaItem.Builder().setUri(source.url)
            .setMediaMetadata(
                MediaMetadata.Builder().setTitle(item.title).setArtist(item.subtitle)
                    .setArtworkUri(item.art?.let(android.net.Uri::parse)).build(),
            ).build()
        playingSince = 0
        waitingSince = if (play) SystemClock.elapsedRealtime() else 0
        if (startMs > 0) player.setMediaItem(media, startMs) else player.setMediaItem(media)
        player.playWhenReady = play
        player.prepare()
    }

    private fun stopLocal() {
        retryJob?.cancel()
        silenceJob?.cancel()
        _soundHint.value = null
        val p = _local.value ?: return
        _local.value = null
        _tracks.value = Tracks.EMPTY
        p.removeListener(playerEvents)
        mediaSession?.release()
        mediaSession = null
        p.release()
    }

    private val playerEvents = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) {
            if (_state.value.casting || _state.value.item == null) return
            val now = SystemClock.elapsedRealtime()
            if (player.isPlaying) {
                if (playingSince == 0L) playingSince = now
                sourceWorked = true
                everWorked = true
            }
            val waiting = player.playbackState == Player.STATE_BUFFERING && player.playWhenReady
            waitingSince = if (!waiting) 0 else if (waitingSince > 0) waitingSince else now

            if (player.playerError != null) return // onPlayerError entscheidet
            val status = when (player.playbackState) {
                Player.STATE_BUFFERING -> if (player.playWhenReady) Status.LOADING else Status.PAUSED
                Player.STATE_READY -> if (player.playWhenReady) Status.PLAYING else Status.PAUSED
                Player.STATE_ENDED -> Status.ENDED
                else -> return
            }
            if (status == Status.ENDED) {
                if (_state.value.item?.isLive == true) failure(null) else ended()
                return
            }
            _state.update {
                it.copy(
                    status = status, error = null, notice = if (status == Status.PLAYING) null else it.notice,
                    positionMs = player.currentPosition.coerceAtLeast(0), durationMs = player.duration.takeIf { d -> d != C.TIME_UNSET } ?: 0,
                )
            }
        }

        override fun onPlayerError(error: PlaybackException) = failure(error)
        override fun onTracksChanged(tracks: Tracks) { _tracks.value = tracks; listen(tracks) }
    }

    private val _soundHint = MutableStateFlow<String?>(null)
    /** Warum gerade nichts zu hören ist; null, solange nichts auffällt. */
    val soundHint: StateFlow<String?> = _soundHint.asStateFlow()

    private fun noSound(why: String) {
        _soundHint.value = why
        Toast.makeText(context, why, Toast.LENGTH_LONG).show()
    }

    private var silenceJob: Job? = null
    private val ear = Ear()
    /** Bild ohne Ton ist kein Fehler für den Player, für den Menschen aber schon: Sagen, woran es liegt. */
    private fun listen(tracks: Tracks) {
        silenceJob?.cancel()
        _soundHint.value = null
        val p = _local.value ?: return
        if (!tracks.isTypeSelected(C.TRACK_TYPE_VIDEO)) return
        if (tracks.isTypeSelected(C.TRACK_TYPE_AUDIO)) {
            ear.reset()
            silenceJob = scope.launch {
                delay(1_000)
                while (!ear.silent()) { if (ear.heard) return@launch; delay(1_000) }
                if (_local.value === p && p.isPlaying) noSound("Der Anbieter schickt hier zurzeit nur Stille. An deinem Gerät liegt es nicht.")
                while (!ear.heard) delay(1_000)
                _soundHint.value = null
            }
            return
        }
        if (C.TRACK_TYPE_AUDIO in p.trackSelectionParameters.disabledTrackTypes) return
        silenceJob = scope.launch {
            delay(4_000)
            if (_local.value !== p || !p.isPlaying) return@launch
            val more = ((_state.value.item as? Playable.Live)?.channel?.variants?.size ?: 0) > 1
            val why = if (tracks.containsType(C.TRACK_TYPE_AUDIO)) "Dieses Tonformat kann das Gerät nicht abspielen." + (if (BuildConfig.TV) " „Einfacher Ton“ unter „Ton“ hilft oft." else "") else "Der Anbieter schickt hier gerade keinen Ton mit."
            noSound(why + if (more) " Probiere eine andere Qualität." else "")
        }
    }

    /** Baut nur den Ton neu auf. Das Bild läuft weiter. */
    fun restartAudio() {
        val p = _local.value ?: return
        fun off(value: Boolean) { p.trackSelectionParameters = p.trackSelectionParameters.buildUpon().setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, value).build() }
        off(true)
        scope.launch { delay(250); if (_local.value === p) off(false) }
    }

    /** Verbindungsabriss, kaputter Stream, unbekanntes Format: erst still reparieren, dann verständlich melden. */
    private fun failure(error: PlaybackException?) {
        val item = _state.value.item ?: return
        if (_state.value.casting || retryJob?.isActive == true) return
        val player = _local.value ?: return
        if (error?.errorCode == PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW) {
            player.seekToDefaultPosition()
            player.prepare()
            return
        }
        if (!player.playWhenReady) return park()
        val now = SystemClock.elapsedRealtime()
        if (playingSince > 0 && now - playingSince > 20_000) retries = 0
        val http = generateSequence<Throwable>(error) { it.cause }
            .filterIsInstance<HttpDataSource.InvalidResponseCodeException>().firstOrNull()?.responseCode
        val format = error != null && error.errorCode in 3000..5999
        val position = if (item.isLive) 0 else _state.value.positionMs

        val sameSource = !format && retries < 3 && (sourceWorked || !item.isLive && http == null)
        // Ein toter Sender mit vielen Varianten soll nicht minutenlang laden.
        val givenUp = item.isLive && !everWorked && now - startedAt > 40_000
        if (!givenUp && (sameSource || sourceIndex + 1 < sources.size)) {
            if (sameSource) retries++ else { sourceIndex++; retries = 0; sourceWorked = false }
            val source = sources[sourceIndex]
            _state.update { s ->
                val live = s.item as? Playable.Live
                val other = live?.channel?.variants?.firstOrNull { it.streamId == source.streamId }?.takeIf { it != live.variant }
                s.copy(
                    status = Status.LOADING,
                    item = if (other != null) live.copy(variant = other) else s.item,
                    notice = if (other != null) "Wechsle auf ${other.label} …" else "Verbinde neu …",
                )
            }
            retryJob = scope.launch {
                delay(if (sameSource) 500L * retries * retries else 300)
                retryJob = null
                prepare(position, play = _local.value?.playWhenReady != false)
            }
            return
        }
        player.stop()
        _state.update { it.copy(status = Status.ERROR, notice = null, error = message(item, http, format)) }
        if (http == 401 || http == 403) scope.launch {
            val reason = repository.refusal() ?: return@launch
            _state.update { if (it.item?.key == item.key && it.status == Status.ERROR) it.copy(error = reason) else it }
        }
    }

    private fun message(item: Playable, http: Int?, format: Boolean): String {
        val max = repository.account.value?.maxConnections
        return when {
            http != null && http in 401..403 && repository.account.value?.expiresAt?.let { it < System.currentTimeMillis() / 1000 } == true -> "Dein Abo ist abgelaufen."
            http == 401 || http == 403 || http == 429 || http == 458 || http == 509 ->
                "Der Anbieter lehnt den Stream ab." + if (max != null) " Dein Zugang erlaubt $max gleichzeitige${if (max == 1) "n Stream" else " Streams"} – läuft er noch woanders?" else " Läuft er noch auf einem anderen Gerät?"
            http == 404 || http == 410 -> if (item.isLive) "Dieser Sender ist beim Anbieter gerade offline." else "Diese Datei gibt es beim Anbieter nicht mehr."
            http != null -> "Der Server des Anbieters hat gerade ein Problem (Fehler $http)."
            format -> "Dieses Format kann ${if (BuildConfig.TV) "deine Box" else "dein Handy"} nicht abspielen."
            item.isLive -> "Der Sender sendet gerade nichts oder deine Verbindung ist zu langsam."
            else -> "Keine Verbindung. Prüfe dein Internet und versuche es erneut."
        }
    }

    /** Ersetzt auf der Fernbedienung, was der Schlummer-Timer beim Übertragen tut. */
    var onSleep: (() -> Unit)? = null

    private fun ended() {
        markFinished()
        // Ganz fertig: Die Serie belegt keinen Platz mehr bei "Weiterschauen". Wer wieder eine Folge schaut, sieht sie dort wieder.
        (_state.value.item as? Playable.Show)?.takeIf { it.next == null }?.let { user.hideSeries(it.series.id) }
        val next = (_state.value.item as? Playable.Show)?.takeIf { user.data.value.settings.autoNext }?.let { show -> show.next?.let { show.copy(episode = it) } }
        if (next != null) begin(next, 0) else _state.update { it.copy(status = Status.ENDED, positionMs = it.durationMs) }
    }

    private fun tick() {
        val s = _state.value
        _sleepAt.value?.let { if (SystemClock.elapsedRealtime() >= it) {
            _sleepAt.value = null
            onSleep?.invoke() ?: stop()
            return
        } }
        if (s.item == null) return
        if (s.item is Playable.Live && s.status != Status.ERROR) blocked(s.item)?.let { saveProgress(); return block(s.item, it) }
        countViewing(s)
        if (s.casting) cast.refreshPosition()
        else _local.value?.let { p ->
            if (s.status == Status.PLAYING || s.status == Status.PAUSED) {
                val position = p.currentPosition.coerceAtLeast(0)
                if (position != s.positionMs) _state.update { it.copy(positionMs = position) }
            }
            // Manche Server nehmen die Verbindung an und schicken dann nichts.
            val patience = if (s.item.isLive && !sourceWorked) 12_000 else 18_000
            if (s.status == Status.LOADING && waitingSince > 0 && SystemClock.elapsedRealtime() - waitingSince > patience) {
                waitingSince = SystemClock.elapsedRealtime()
                failure(null)
            }
        }
        val now = SystemClock.elapsedRealtime()
        if (s.status == Status.PLAYING && now - lastSaved > 10_000) { lastSaved = now; saveProgress() }
    }

    // ---- Fortschritt ----

    private class Viewing(val key: String, val startedAt: Long, var last: Long) { var ms = 0L }

    /** Zählt nur, was wirklich lief – Zappen und Pausen verfälschen sonst die Gewohnheiten. */
    private fun countViewing(s: PlayState) {
        val key = (s.item as? Playable.Live)?.channel?.key
        val now = SystemClock.elapsedRealtime()
        // Morgens derselbe Sender wie am Vorabend ist ein neues Mal, auch wenn die App dazwischen nur schlief.
        if (viewing?.let { it.key != key || now - it.last > 30 * 60_000 } == true) viewing = null
        if (key == null || s.status != Status.PLAYING) return
        val v = viewing ?: Viewing(key, System.currentTimeMillis() / 1000, now).also { viewing = it }
        v.ms += (now - v.last).coerceAtMost(2_000)
        v.last = now
    }

    private fun saveProgress() {
        val s = _state.value
        val item = s.item ?: return
        viewing?.takeIf { item is Playable.Live && it.key == item.channel.key && it.ms >= 180_000 }?.let { user.addView(ChannelView(it.key, it.startedAt, (it.ms / 1000).toInt())) }
        if (s.durationMs < 60_000 || s.positionMs < 5_000 || s.status == Status.ENDED || s.status == Status.LOADING && s.positionMs == 0L) return
        store(item, s.positionMs, s.durationMs)
    }

    private fun markFinished() {
        val s = _state.value
        val item = s.item ?: return
        val duration = s.durationMs.takeIf { it > 0 } ?: user.data.value.progress[item.key]?.durationMs ?: return
        store(item, duration, duration)
    }

    private fun store(item: Playable, position: Long, duration: Long) {
        val now = System.currentTimeMillis()
        when (item) {
            is Playable.Film -> user.saveProgress(item.key, Progress(position, duration, now))
            is Playable.Show -> user.saveProgress(
                item.key,
                Progress(position, duration, now, item.series.id, item.episode.season, item.episode.number, item.episode.title, item.episode.extension),
            )
            else -> Unit
        }
    }

    // ---- Fernseher ----

    override fun onConnected(running: RemoteMedia?) {
        // Von selbst wieder verbunden: übernehmen, was am Fernseher läuft, statt es neu zu starten.
        if (remote && !connecting) { saveProgress(); previous = _state.value.item; _state.value = PlayState() }
        val s = _state.value
        when {
            // Eine Sperrmeldung darf nicht beenden, was am Fernseher schon läuft.
            s.item != null && blocked(s.item) != null -> {
                saveProgress()
                stopLocal()
                _state.value = PlayState()
                expanded.value = false
                running?.let(::onRemoteMedia)
            }
            // Was auf dem Handy lief, wandert nahtlos auf den Fernseher.
            s.item != null -> {
                saveProgress()
                begin(s.item, if (s.item.isLive) 0 else s.positionMs)
            }
            running != null -> onRemoteMedia(running)
        }
    }

    override fun onRemoteMedia(running: RemoteMedia) {
        if (_state.value.item != null) return
        unresolved = running.takeIf { repository.library.value == null }
        _state.value = PlayState(restore(running), Status.LOADING, cast.device.value)
        recognise(running)
    }

    private var recogniseJob: Job? = null

    /** Der Fernseher nennt nur die Nummer der Folge. Zu welcher Serie sie gehört, steht im gemerkten Stand; damit gehen nächste Folge und Weiterschauen wieder. */
    private fun recognise(media: RemoteMedia) {
        recogniseJob?.cancel()
        val shown = _state.value.item as? Playable.External ?: return
        val key = media.key?.takeIf { it.startsWith("episode:") } ?: return
        val profile = user.active.id
        if (media.owner != null && media.owner != profile) return
        val library = repository.library.value?.takeIf { it.profileId == profile } ?: return
        val series = user.data.value.progress[key]?.seriesId?.let { library.seriesById[it] } ?: return
        recogniseJob = scope.launch {
            val details = try { repository.seriesDetails(series.id) } catch (_: XtreamException) { null } ?: return@launch
            val episode = details.episodes.firstOrNull { Keys.episode(it.id) == key } ?: return@launch
            val show = Playable.Show(if (user.active.child) series.copy(genre = details.genre.orEmpty()) else series, episode, details.episodes)
            if (user.active.id == profile && blocked(show) == null) _state.update { if (it.item === shown) it.copy(item = show) else it }
        }
    }

    private fun restore(media: RemoteMedia): Playable {
        val library = repository.library.value
        val key = media.key.orEmpty()
        val id = key.substringAfter(':')
        val profile = user.active
        val hidden = Playable.External("Auf dem Fernseher läuft etwas", null, media.isLive, private = true)
        if (media.owner != null && media.owner != profile.id) return hidden
        previous?.takeIf { it.key == media.key && blocked(it) == null }?.let { return it }
        return when {
            library == null || library.profileId != profile.id -> null
            key.startsWith("live:") -> library.channelByKey[id]?.let { Playable.Live(it, Sources.defaultVariant(it, null), library.channels) }
            key.startsWith("movie:") -> id.toIntOrNull()?.let { library.movieById[it] }?.let { Playable.Film(it) }
            else -> null
        } ?: if (profile.child) hidden else Playable.External(media.title, media.art, media.isLive)
    }

    override fun onDisconnected(lastPositionMs: Long) {
        startJob?.cancel()
        checkJob?.cancel()
        zapJob?.cancel()
        unresolved = null
        val s = _state.value
        if (s.item == null || !s.casting) return
        if (s.item is Playable.External) {
            _state.value = PlayState()
            expanded.value = false
            _sleepAt.value = null
            cast.timer = false
            return
        }
        // Zu Ende bleibt zu Ende: Play beginnt dann von vorn und nicht in der letzten Sekunde.
        if (s.status == Status.ENDED) {
            _state.value = s.copy(device = null, notice = null, error = null)
            return
        }
        // Nicht ungefragt laut auf dem Handy loslegen – ein Tipp auf Play macht dort weiter.
        _state.value = s.copy(
            device = null, status = Status.PAUSED, positionMs = lastPositionMs.takeIf { it > 0 } ?: s.positionMs, notice = null, error = null,
        )
        saveProgress()
    }

    /** Während fürs nächste Video noch das Genre gesucht wird, betrifft das Ende das alte. */
    override fun onFinished() { if (checkJob?.isActive != true) ended() }

    override fun onStoppedOnDevice() {
        startJob?.cancel()
        checkJob?.cancel()
        zapJob?.cancel()
        unresolved = null
        saveProgress()
        _state.value = PlayState()
        expanded.value = false
        _sleepAt.value = null
        cast.timer = false
    }

    override fun onSourceChosen(source: CastSource) {
        _state.update { s ->
            val live = s.item as? Playable.Live ?: return@update s
            val used = live.channel.variants.firstOrNull { it.streamId == source.streamId } ?: return@update s
            s.copy(item = live.copy(variant = used))
        }
    }

    companion object {
        const val BEDTIME = "Für heute ist Sendeschluss. Filme und Serien gehen weiter."
        private const val ZAP_DELAY_MS = 400L
    }
}
