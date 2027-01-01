package app.meinplayer.playback

import android.content.Context
import android.os.PowerManager
import android.os.SystemClock
import android.util.Log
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
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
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
import app.meinplayer.PLAYS_HERE
import app.meinplayer.core.LiveChannel
import app.meinplayer.core.LiveVariant
import app.meinplayer.core.Program
import app.meinplayer.core.Movie
import app.meinplayer.core.XtreamException
import app.meinplayer.data.Keys
import app.meinplayer.data.Repository
import app.meinplayer.data.SessionState
import app.meinplayer.data.Tv
import app.meinplayer.data.UserStore
import app.meinplayer.data.guarded
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient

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
    internal val online: StateFlow<Boolean> = online(context),
    private val moves: StateFlow<Int> = moves(context),
) : CastTarget.Listener {

    private val _state = MutableStateFlow(PlayState())
    val state: StateFlow<PlayState> = _state.asStateFlow()

    /** Großer Player sichtbar? */
    val expanded = MutableStateFlow(false)
    /** Nur mit [BuildConfig.V4]: Das Bild läuft klein weiter, während man in der App stöbert. Zählt nur, solange der grosse Player zu ist und nichts übertragen wird. */
    private val _docked = MutableStateFlow(false)
    val docked: StateFlow<Boolean> = _docked.asStateFlow()
    /** Breite durch Höhe des laufenden Bildes. */
    private val _shape = MutableStateFlow(16f / 9)
    val shape: StateFlow<Float> = _shape.asStateFlow()

    /** Der lokale Player, solange auf dem Handy abgespielt wird. */
    private val _local = MutableStateFlow<ExoPlayer?>(null)
    val local: StateFlow<ExoPlayer?> = _local.asStateFlow()
    private val _tracks = MutableStateFlow(Tracks.EMPTY)
    val tracks: StateFlow<Tracks> = _tracks.asStateFlow()
    private val _sleepAt = MutableStateFlow<Long?>(null)
    /** Zeitpunkt (elapsedRealtime), zu dem der Schlummer-Timer stoppt. */
    val sleepAt: StateFlow<Long?> = _sleepAt.asStateFlow()

    private val kids = KidsGate(user, repository)
    /** Die Downloads, falls es sie in dieser App gibt. */
    var offline: Offline? = null
    /** Es läuft eine Datei vom Gerät. Dafür braucht es weder Netz noch Zugang, und der Anbieter zählt nichts. */
    var fromFile = false
        private set
    /** Am Fernseher läuft immer der Stream: Er kommt an die Datei nicht heran. */
    private fun fileOf(item: Playable) = if (cast.device.value == null) offline?.file(item) else null
    private fun barred(item: Playable) = if (fileOf(item) != null) offline?.blocked(item) else kids.blocked(item)
    private val diary = Diary(user)
    /** Über welchen Zugang geschaut wird. */
    private val lines = Lines(repository)
    val line get() = lines.current
    private val _guest = MutableStateFlow<Guest?>(null)
    /** Es läuft etwas im Auto, über dieses Handy. */
    val guest: StateFlow<Guest?> = _guest.asStateFlow()
    /** "Schaust du noch?" */
    val still = StillThere({ user.family.value.stillThere })
    /** Bild im Bild: Man schaut, während man das Handy für anderes benutzt. */
    var inPip = false
    /** Seit wann die Übertragung ohne Unterbruch läuft. */
    private var castSince = 0L
    private var mediaSession: MediaSession? = null
    private var sources: List<LocalSource> = emptyList()
    private var sourceIndex = 0
    private var retries = 0
    /** Diese Quelle hat seit dem Einschalten schon ein Bild geliefert. */
    @Volatile private var sourceWorked = false
    /** Seit [startedAt] kam von irgendeiner Quelle ein Bild. */
    private var everWorked = false
    private var startedAt = 0L
    /** Seit wann ein schon laufendes Bild weg ist; 0, solange es läuft. */
    private var lostAt = 0L
    private var zappedAt = 0L
    /** Für die Messung: Wann wurde zuletzt umgeschaltet? */
    private var askedAt = 0L
    private var retryJob: Job? = null
    private var playingSince = 0L
    private var waitingSince = 0L

    /** Wann das Gerät das Netz gewechselt hat; 0, sobald deshalb neu verbunden wurde. */
    private var movedAt = 0L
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
    /** Vom Fernseher gemeldet, bevor die Inhalte geladen waren. */
    private var unresolved: RemoteMedia? = null

    init {
        cast.listener = this
        moves.drop(1).onEach { movedAt = SystemClock.elapsedRealtime() }.launchIn(scope)
        cast.state.onEach { s -> guarded {
            if (_state.value.casting) {
                if (s.status == Status.PLAYING && castSince == 0L) castSince = SystemClock.elapsedRealtime()
                if (s.status == Status.ERROR || s.status == Status.ENDED || s.status == Status.IDLE) lines.release(ran = !s.refused || castSince > 0)
                if (s.status == Status.ERROR) { if (otherLine(s)) return@guarded; cast.giveUp() }
            }
            // IDLE heißt "getrennt oder beendet" und kommt vor dem Rückruf dazu – es darf die letzte Position nicht löschen.
            if (s.status != Status.IDLE && zapJob?.isActive != true && checkJob?.isActive != true && _state.value.casting && _state.value.item != null) _state.update {
                it.copy(status = s.status, positionMs = s.positionMs, durationMs = s.durationMs, notice = s.notice, error = s.error, busy = s.refused)
            }
        } }.launchIn(scope)
        // Beim Übertragen schläft das Handy ein; ohne Wecksperre würden Schlummer-Timer und Sendeschluss für Kinder verschlafen.
        val lock = context.getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "MeinPlayer:sleep").apply { setReferenceCounted(false) }
        val bedtime = combine(_state, user.family) { s, f -> s.casting && s.item is Playable.Live && s.status != Status.ERROR && f.active.child && f.active.access.daytimeOnly }
            .distinctUntilChanged().map { limited -> if (limited) SystemClock.elapsedRealtime() + KidsGate.untilEvening() else null }
        combine(_sleepAt, _state.map { it.casting }.distinctUntilChanged(), bedtime) { at, casting, end -> listOfNotNull(at.takeIf { casting || remote }, end).maxOrNull() }.distinctUntilChanged().onEach { at ->
            if (at != null) lock.acquire((at - SystemClock.elapsedRealtime()).coerceAtLeast(0) + 60_000) else if (lock.isHeld) lock.acquire(30_000) // das Ausschalten des Fernsehers braucht noch einen Moment
        }.launchIn(scope)
        repository.library.onEach { library -> guarded {
            val media = unresolved
            if (library != null && media != null && _state.value.item is Playable.External) { _state.update { it.copy(item = restore(media)) }; recognise(media) }
        } }.launchIn(scope)
        // Klein läuft es weiter, während man in den Einstellungen den letzten Zugang löscht, oder am Fernseher verschwindet er durch den Abgleich: Danach gibt es kein Fenster mehr, in dem man es beenden könnte.
        if (PLAYS_HERE || BuildConfig.TV) repository.session.onEach { s -> guarded { if (s == SessionState.LoggedOut) { showOut(Guest.Leave.LOGGED_OUT); if (_state.value.item != null) stop() } } }.launchIn(scope)
        scope.launch {
            while (true) {
                delay(500)
                guarded { tick() }
            }
        }
    }

    /** Geht hier etwas Unerwartetes schief, soll das dastehen und nicht ewig ein Ladekreis. */
    private fun work(block: suspend CoroutineScope.() -> Unit) = scope.launch {
        try { block() } catch (e: CancellationException) { throw e } catch (e: Exception) {
            _state.update { if (it.item == null) it else it.copy(status = Status.ERROR, notice = null, error = "Das hat nicht geklappt. Versuche es nochmal.") }
            throw e
        }
    }

    // ---- Starten ----

    fun playLive(channel: LiveChannel, siblings: List<LiveChannel>, variant: LiveVariant? = null) {
        val chosen = variant ?: variantOf(channel)
        // Auch nach einem einzelnen Suchtreffer oder Favoriten soll man weiterschalten können.
        val list = if (siblings.size < 2) repository.library.value?.takeIf { it.profileId == user.active.id }?.channels.orEmpty() else siblings
        val item = Playable.Live(channel, chosen, list.ifEmpty { listOf(channel) })
        if (variant == null && enlarge(item)) return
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
        if (startMs == null && item !is Playable.Live && enlarge(item)) return
        if (refused(item)) return
        saveProgress()
        val start = startMs ?: resumePosition(item)
        expanded.value = true
        begin(item, start)
    }

    /** Läuft genau das schon klein, wird es nur gross. Neu zu laden kostete Zeit, und der Anbieter sähe zwei Streams. */
    private fun enlarge(item: Playable): Boolean {
        val s = _state.value
        if (!_docked.value || expanded.value || s.casting || s.item?.key != item.key || s.status == Status.ERROR || s.status == Status.ENDED) return false
        // Weitergeschaltet wird ab jetzt durch die Liste, aus der man kommt.
        if (item is Playable.Live) _state.update { now -> (now.item as? Playable.Live)?.let { now.copy(item = it.copy(siblings = item.siblings)) } ?: now }
        expanded.value = true
        if (s.status == Status.PAUSED) togglePlay()
        return true
    }

    private fun begin(item: Playable, startMs: Long) {
        interrupted = false
        startJob?.cancel()
        checkJob?.cancel()
        retryJob?.cancel()
        zapJob?.cancel()
        unresolved = null
        previous = null
        barred(item)?.let { return block(item, it) }
        takeOver()
        fileOf(item)?.let { return startFile(item, it, startMs) }
        if (fromFile) { fromFile = false; stopLocal() }
        if (kids.needsGenre(item)) return check(item, startMs)
        castSince = 0
        val device = cast.device.value
        if (remote && device == null) return connect(item, startMs)
        connecting = false
        val hadLocal = _local.value?.mediaItemCount?.let { it > 0 } == true
        // Lief eben noch ein Download, zählt ihn der Anbieter noch einen Moment. Das ist wie ein Platz, den ein anderes Gerät eben frei gemacht hat.
        offline?.giveWay()?.let(lines::handed)
        val ready = lines.begin()
        _state.value = PlayState(item, Status.LOADING, device, startMs, _state.value.durationMs.takeIf { _state.value.item?.key == item.key } ?: 0)
        if (device == null) {
            if (ready) return startLocal(item, startMs)
            stopLocal()
            checkJob = work {
                lines.choose()
                checkJob = null
                // Währenddessen kann schon jemand gespult haben.
                startLocal(item, if (item.isLive) 0 else _state.value.positionMs)
            }
            return
        }
        stopLocal()
        startJob = work {
            // Viele Anbieter erlauben nur einen Stream gleichzeitig – dem alten kurz Zeit zum Schließen geben.
            if (hadLocal) delay(800)
            if (!ready) lines.choose()
            transmit(item, startMs)
        }
    }

    private fun transmit(item: Playable, startMs: Long) {
        val api = lines.api ?: return
        lines.hold()
        cast.load(item, Sources.cast(item, api, formats(), user.data.value.settings.castMode, cast.workedRoute), startMs, user.active.id, lines.id, quick = lines.several && !lines.exhausted)
    }

    /** Am Fernseher ging es nicht: Liegt es daran, dass der Zugang belegt ist, versucht es die App über einen anderen. */
    private fun otherLine(s: CastState): Boolean {
        val item = _state.value.item ?: return false
        val ran = castSince > 0
        if (castSince > 0 && SystemClock.elapsedRealtime() - castSince > 60_000) lines.settled()
        castSince = 0
        if (item is Playable.External || !lines.several || lines.exhausted || cast.device.value == null) return false
        // Gab der Anbieter den Stream eben heraus, ist der Zugang nicht belegt.
        if (s.served && !s.refused) return false
        val position = if (item.isLive) 0 else s.positionMs
        startJob?.cancel()
        startJob = work {
            _state.update { it.copy(status = Status.LOADING, positionMs = s.positionMs, notice = "Prüfe den Zugang …", error = null) }
            if (s.refused && lines.ghost()) { delay(2_500); return@work transmit(item, position) }
            if (!s.refused) {
                // Erst den eigenen alten Stream vergessen lassen: Was dann noch zählt, ist jemand anderes.
                if (ran) delay(4_000)
                lines.releaseNow()
            }
            var error = s.error
            if (s.refused || lines.busy()) {
                val from = lines.name
                lines.refused()
                if (lines.choose()) {
                    _state.update { it.copy(notice = switching(from, lines.name)) }
                    return@work transmit(item, position)
                }
                // Sind andere frei, liegt es nicht an der Zahl der Streams. Dann wie mit einem einzigen Zugang jeden Weg probieren.
                if (lines.allBusy()) error = Lines.ALL_BUSY else return@work transmit(item, position)
            }
            cast.giveUp()
            _state.update { it.copy(status = Status.ERROR, notice = null, error = error, busy = s.refused || error == Lines.ALL_BUSY) }
        }
        return true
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

    /** Läuft gerade etwas Erlaubtes, bleibt es an: Ein Tipp auf etwas Gesperrtes gibt nur den Grund an. */
    private fun refused(item: Playable): Boolean {
        val now = _state.value
        if (now.item == null || now.item.key == item.key || now.status == Status.ERROR || now.status == Status.ENDED) return false
        val reason = barred(item) ?: return false
        Toast.makeText(context, reason, Toast.LENGTH_LONG).show()
        return true
    }

    /** Viele Listen nennen kein Genre. Ein Horrorfilm in der Kinder-Kategorie fällt erst in den Details auf. */
    private fun check(item: Playable, startMs: Long) {
        stopLocal()
        _state.value = PlayState(item, Status.LOADING, screenName(), startMs)
        val profile = user.active.id
        checkJob = work {
            val known = try {
                kids.withGenre(item)
            } catch (e: XtreamException) {
                if (cast.device.value != null) cast.stop()
                _state.update { it.copy(status = Status.ERROR, error = e.message ?: "Keine Verbindung. Prüfe dein Internet und versuche es erneut.") }
                return@work
            }
            checkJob = null
            if (user.active.id == profile) begin(known, startMs)
        }
    }

    private fun block(item: Playable, reason: String) {
        stopLocal()
        val device = cast.device.value
        if (device != null || connecting) cast.stop()
        connecting = false
        _state.value = PlayState(item, Status.ERROR, device, error = reason)
    }

    private fun formats() = lines.account?.formats.orEmpty()

    fun resumePosition(item: Playable): Long = diary.resumePosition(item)

    fun retry() {
        val s = _state.value
        s.item?.takeIf { it !is Playable.External }?.let { begin(chosen(it), if (it.isLive) 0 else s.positionMs) }
    }

    /** Nach einer Störung lief der Sender vielleicht in einer anderen Qualität. Beim nächsten Anlauf gilt wieder die gewählte. */
    private fun chosen(item: Playable): Playable = if (item is Playable.Live) item.copy(variant = variantOf(item.channel)) else item

    // ---- Mit den anderen Geräten ----

    fun blocked(item: Playable) = barred(item)
    fun live(channel: LiveChannel) = Playable.Live(channel, variantOf(channel), repository.library.value?.channels.orEmpty().ifEmpty { listOf(channel) })

    /** Belegt dieses Gerät gerade einen Zugang, auch pausiert oder am Fernseher? */
    val streaming get() = _state.value.let { s -> s.item != null && s.status != Status.ERROR && s.status != Status.ENDED && !fromFile && (s.casting || s.status == Status.LOADING || _local.value?.let { it.mediaItemCount > 0 } == true) } || _guest.value?.streaming == true

    /** Ein anderes Gerät hat eben für uns aufgehört. Der Anbieter braucht einen Moment, bis er das merkt; so lange steht schon da, worauf man wartet. @param line Zugang, der dort frei wird */
    fun playInstead(item: Playable, startMs: Long, line: String?) {
        val holding = streaming
        takeOver()
        saveProgress()
        listOf(startJob, zapJob, checkJob).forEach { it?.cancel() }
        stopLocal()
        fromFile = false
        // Läuft hier schon etwas, geht es auf dem eigenen Zugang weiter.
        if (!holding) lines.handed(line)
        (item as? Playable.Live)?.let { user.addRecent(it.channel.key) }
        expanded.value = true
        _state.value = PlayState(item, Status.LOADING, cast.device.value, startMs, notice = FREEING)
        zapJob = work { delay(if (holding || lines.several) 800 else 2_000); zapJob = null; begin(item, startMs) }
    }

    // ---- Im Auto ----

    /** Leiht dem Auto den Zugang: Verbucht wird er weiterhin nur hier. Was am Handy läuft, hört dafür auf; eine Datei stört eine Übertragung nicht. */
    internal fun lend(to: Guest): Lines {
        if (_state.value.item != null && (to.streaming || !_state.value.casting)) stop()
        // Lädt gerade etwas, macht es dem Auto Platz wie sonst dem Handy.
        if (to.streaming) offline?.giveWay()?.let(lines::handed)
        _guest.value = to
        return lines
    }
    /** Der Gast ist fertig und seine Verbindung zu. @param ran falsch, wenn der Anbieter sie abgelehnt hat */
    internal fun giveBack(from: Guest, ran: Boolean) {
        if (from.streaming) lines.release(ran)
        if (_guest.value === from) _guest.value = null
    }
    /** Hier beginnt etwas. Geht es an den Fernseher, darf im Auto eine Datei weiterlaufen, siehe [lend]. */
    private fun takeOver() { if (_guest.value?.streaming == true || cast.device.value == null) showOut(Guest.Leave.PHONE) }
    /** Im Auto ist Schluss. Danach ist der Zugang frei. */
    fun showOut(why: Guest.Leave) { _guest.value?.end?.invoke(why) }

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
                checkJob?.cancel()
                // Sofort zeigen, wohin es geht; der alte Stream macht schon Platz. Der Player selbst bleibt: Ihn neu zu bauen kostet Zeit.
                rest()
                val now = SystemClock.elapsedRealtime()
                // Wer nur einmal wischt, wartet kaum. Erst wer weiterblättert, soll nicht jeden Sender dazwischen einschalten.
                val wait = if (now - zappedAt > 1_500 && !_state.value.casting) FIRST_ZAP_MS else ZAP_DELAY_MS
                zappedAt = now
                askedAt = now
                val variant = variantOf(target)
                _state.update { PlayState(Playable.Live(target, variant, list), Status.LOADING, it.device) }
                zapJob = work {
                    delay(wait)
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
        interrupted = false
        val s = _state.value
        when {
            s.item == null -> Unit
            s.status == Status.ERROR || s.status == Status.ENDED && s.item.isLive -> retry()
            s.status == Status.ENDED -> begin(s.item, 0)
            // Solange am Fernseher noch nichts zu sehen ist, heisst der Tipp Pause wie beim grossen Knopf.
            s.casting && (s.status == Status.PLAYING || s.status == Status.LOADING) -> pause()
            parked() -> begin(chosen(s.item), if (s.item.isLive) 0 else s.positionMs)
            s.casting -> cast.setPlaying(true)
            // Nach dem Trennen vom Fernseher ist lokal noch nichts geladen.
            _local.value?.mediaItemCount.let { it == null || it == 0 } -> begin(chosen(s.item), if (s.item.isLive) 0 else s.positionMs)
            else -> _local.value?.let { p ->
                // Pausiertes Live-TV wieder am aktuellen Punkt fortsetzen statt Minuten hinterher.
                if (!p.playWhenReady && s.item.isLive) retry() else p.playWhenReady = !p.playWhenReady
            }
        }
    }

    fun pause() {
        interrupted = false
        if ((zapJob?.isActive == true || checkJob?.isActive == true) && !_state.value.casting) { zapJob?.cancel(); checkJob?.cancel(); return park() }
        when {
            _state.value.casting && (connecting || listOf(startJob, zapJob, checkJob).any { it?.isActive == true }) -> parkCast()
            _state.value.casting -> cast.setPlaying(false)
            broken() -> park()
            else -> _local.value?.pause()
        }
    }

    /** Der Auftrag ist noch gar nicht beim Fernseher: Er geht auch nicht mehr hin, und was dort noch von vorhin läuft, hört auf. */
    private fun parkCast() {
        listOf(startJob, zapJob, checkJob).forEach { it?.cancel() }
        val idle = !connecting && cast.state.value.status in NOTHING
        connecting = false
        _state.update { it.copy(status = Status.PAUSED, notice = null, error = null) }
        if (idle) cast.giveUp() else cast.stop()
    }

    /** Angehalten, und der Fernseher weiss von nichts: Play fängt hier wieder an. */
    private fun parked() = _state.value.let { it.casting && it.status == Status.PAUSED && it.item !is Playable.External } && cast.state.value.status in NOTHING

    private fun broken() = retryJob?.isActive == true || _local.value?.playerError != null

    /** Pausiert, während die Verbindung weg ist: nicht heimlich weiter verbinden, Play macht an derselben Stelle weiter. */
    private fun park() {
        stopLocal()
        _state.update { it.copy(status = Status.PAUSED, notice = null) }
    }

    fun seekTo(positionMs: Long) {
        val s = _state.value
        if (!s.canSeek) return
        val target = positionMs.coerceIn(0, maxOf(s.positionMs, s.durationMs - Detour.TAIL_MS))
        // Der Film ist am Fernseher schon zu Ende: Zurückspulen heißt, ihn an dieser Stelle neu zu starten. Vorspulen heißt dann nichts mehr.
        if (s.status == Status.ENDED && s.item != null && _local.value == null) {
            if (target < s.durationMs - 1_000) begin(s.item, target)
            return
        }
        _state.update { it.copy(positionMs = target) }
        if (s.casting) { if (!parked()) cast.seekTo(target) } else _local.value?.seekTo(target)
    }

    fun seekBy(deltaMs: Long) = seekTo(_state.value.positionMs + deltaMs)

    fun stop() {
        interrupted = false
        saveProgress()
        zapJob?.cancel()
        unresolved = null
        diary.forget()
        startJob?.cancel()
        checkJob?.cancel()
        val casting = _state.value.casting || connecting
        if (casting) lines.release()
        connecting = false
        previous = null
        _state.value = PlayState()
        expanded.value = false
        _docked.value = false
        _sleepAt.value = null
        cast.timer = false
        if (casting) cast.stop()
        stopLocal()
    }

    /** Zurück-Taste im großen Player: Auf dem Fernseher läuft die Wiedergabe weiter, auf dem Handy klein in der App, ausser es gibt nichts mehr zu sehen. Vor 4.0 endete sie dort. */
    fun collapse() {
        val s = _state.value
        if (s.casting) expanded.value = false
        else if (PLAYS_HERE && s.item != null && s.status != Status.ERROR && s.status != Status.ENDED) {
            // Gleich steht die Startseite wieder da: Was dort zum Weiterschauen steht, soll nicht erst Sekunden später nachrücken.
            saveProgress()
            _docked.value = true; expanded.value = false
        }
        else stop()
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
        listOf(startJob, zapJob, checkJob).forEach { it?.cancel() }
        stopLocal()
        _state.update { it.copy(status = Status.LOADING, error = null) }
        zapJob = work {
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

    private var graceJob: Job? = null

    /** @param folding Das Handy wird gerade geklappt und ist noch an: Dann ist die App gleich wieder da, und der Stream läuft weiter. */
    fun onBackground(folding: Boolean = false) {
        graceJob?.cancel()
        val s = _state.value
        if (folding && !s.casting && s.item != null && (s.status == Status.PLAYING || s.status == Status.LOADING)) {
            saveProgress()
            graceJob = scope.launch { delay(FOLD_MS); graceJob = null; onBackground() }
            return
        }
        interrupted = false
        saveProgress()
        // Auch wer eben erst übernimmt oder umschaltet, hat noch keinen Player, den man anhalten könnte.
        val checking = (checkJob?.isActive == true || zapJob?.isActive == true) && !_state.value.casting
        if (!_state.value.casting) { zapJob?.cancel(); checkJob?.cancel() }
        // Eine Fehlermeldung wartet nur im Vordergrund auf das Netz: Im Hintergrund soll nichts von selbst loslegen.
        if (!s.casting && s.status == Status.ERROR) retryJob?.cancel()
        if (s.casting || s.item == null || s.status == Status.ERROR) return
        backgrounded = s.status == Status.PLAYING || s.status == Status.LOADING
        // Zu Ende bleibt zu Ende: Play beginnt dann von vorn und nicht in der letzten Sekunde.
        if (s.status == Status.ENDED) return stopLocal()
        // Verbindung ganz schließen, auch bei Filmen: Der Anbieter zählt offene Verbindungen, und oft ist nur eine erlaubt.
        // Sofort und nicht später, denn Android friert die App im Hintergrund bald ein.
        val alone = (lines.account?.maxConnections ?: 1) <= 1
        // Wartet ein Download, macht auch ein angehaltener Film Platz: Sonst hielte er ihn im Hintergrund stundenlang auf.
        if (s.item.isLive || checking || broken() || BuildConfig.TV || (alone || offline?.waiting == true) && !fromFile) park() else _local.value?.pause()
    }

    fun onForeground() {
        if (graceJob?.isActive == true) { graceJob?.cancel(); graceJob = null; return }
        val s = _state.value
        if (backgrounded && !s.casting && s.item?.isLive == true) begin(chosen(s.item), 0)
        interrupted = backgrounded && !s.casting && s.item?.isLive == false
        backgrounded = false
    }

    /** Ein Film lief, als die App den Bildschirm verlor. */
    private var interrupted = false

    /** Nur zum Auf- oder Zuklappen angehalten: von selbst weiter, wo es war. */
    fun resumeAfterFold() {
        if (interrupted && _state.value.status == Status.PAUSED) togglePlay()
        interrupted = false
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
            .setMediaSourceFactory(DefaultMediaSourceFactory(OkHttpDataSource.Factory(http).let { net -> if (offline == null) net else DefaultDataSource.Factory(context, net) }, extractors).setLoadErrorHandlingPolicy(patience))
            .setLoadControl(DefaultLoadControl.Builder().setBufferDurationsMs(20_000, 60_000, 1_000, 2_500)
                // Eine TV-Box hat wenig Speicher und beendet bei Knappheit gern die ganze App. Auch Handys ziehen seit Android 17 eine Grenze.
                .apply { if (BuildConfig.TV) setTargetBufferBytes(64 * 1024 * 1024) else setTargetBufferBytes(96 * 1024 * 1024) }.build())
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
            broke("beim Laden", loadErrorInfo.exception, code)
            return if (!sourceWorked && (code == 404 || code == 410 || refuses(code) && lines.several)) C.TIME_UNSET else super.getRetryDelayMsFor(loadErrorInfo)
        }
    }

    /** Hält fest, warum neu verbunden wird. Nur die Art des Fehlers: In den Meldungen selbst stehen Adresse und Zugang. */
    private fun broke(where: String, error: Throwable?, code: Int?) {
        val kinds = generateSequence(error) { it.cause }.take(4).joinToString(" < ") { it.javaClass.simpleName }
        // „Connection reset“ und Ähnliches sagt, wer aufgelegt hat. Alles mit Ziffern oder Punkten könnte eine Adresse sein.
        val why = generateSequence(error) { it.cause }.lastOrNull()?.message?.takeIf { m -> m.all { it.isLetter() || it == ' ' } }
        Log.i("MeinPlayer", listOfNotNull("Unterbruch $where:", kinds, code, why).joinToString(" "))
    }

    private fun startLocal(item: Playable, startMs: Long) {
        val api = lines.api ?: return
        open(Sources.local(item, api, formats(), if (BuildConfig.TV) user.family.value.uhd else null), startMs)
    }

    private fun startFile(item: Playable, file: java.io.File, startMs: Long) {
        connecting = false
        // Lief eben noch ein Stream, endet er hier.
        rest()
        fromFile = true
        _state.value = PlayState(item, Status.LOADING, null, startMs, _state.value.durationMs.takeIf { _state.value.item?.key == item.key } ?: 0)
        open(listOf(LocalSource(android.net.Uri.fromFile(file).toString())), startMs)
    }

    private fun open(from: List<LocalSource>, startMs: Long) {
        sources = from
        startedAt = SystemClock.elapsedRealtime()
        everWorked = false
        lostAt = 0
        sourceIndex = 0
        retries = 0
        sourceWorked = false
        if (sources.isEmpty()) {
            _state.update { it.copy(status = Status.ERROR, error = "Dafür liefert der Anbieter keinen Stream.") }
            return
        }
        applyChoice(ensurePlayer())
        prepare(play = true, startMs)
    }

    /** @param at gelesen erst jetzt: Während neu verbunden wurde, hat vielleicht jemand gespult */
    private fun prepare(play: Boolean, at: Long = _state.value.positionMs) {
        val item = _state.value.item ?: return
        val startMs = if (item.isLive) 0 else at
        val source = sources.getOrNull(sourceIndex) ?: return
        val player = ensurePlayer()
        val media = MediaItem.Builder().setUri(source.url)
            .setMediaMetadata(
                MediaMetadata.Builder().setTitle(item.title).setArtist(item.subtitle)
                    .setArtworkUri(item.art?.let(android.net.Uri::parse)).build(),
            ).build()
        if (!fromFile) lines.hold()
        playingSince = 0
        waitingSince = if (play) SystemClock.elapsedRealtime() else 0
        if (startMs > 0) player.setMediaItem(media, startMs) else player.setMediaItem(media)
        player.playWhenReady = play
        player.prepare()
    }

    /** Der Stream endet, der Player bleibt für den nächsten Sender bereit. */
    private fun rest() {
        retryJob?.cancel()
        silenceJob?.cancel()
        _soundHint.value = null
        val p = _local.value ?: return
        lines.release()
        p.stop()
        p.clearMediaItems()
    }

    private fun stopLocal() {
        // Auch wenn der Player schon weg ist: Sonst gälte das Nächste noch als Datei, und ein Download liefe daneben her.
        fromFile = fromFile && _state.value.item != null
        retryJob?.cancel()
        silenceJob?.cancel()
        _soundHint.value = null
        val p = _local.value ?: return
        lines.release()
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
                lostAt = 0
                if (askedAt > 0) { Log.i("MeinPlayer", "Umgeschaltet in ${now - askedAt} ms"); askedAt = 0 }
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
                    positionMs = player.currentPosition.coerceAtLeast(0), 
                    // Bei jedem neuen Versuch kennt der Player die Länge erst wieder, wenn etwas kommt. Spulen soll auch vorher gehen.
                    durationMs = player.duration.takeIf { d -> d != C.TIME_UNSET } ?: it.durationMs,
                )
            }
        }

        override fun onVideoSizeChanged(size: VideoSize) { if (size.width > 0 && size.height > 0) _shape.value = size.width * size.pixelWidthHeightRatio / size.height }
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
    private fun failure(error: PlaybackException?, moved: Boolean = false) {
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
        if (playingSince > 0 && now - playingSince > 20_000) { retries = 0; if (!fromFile) lines.settled() }
        if (fromFile) return fileFailure(item, error)
        val http = generateSequence<Throwable>(error) { it.cause }
            .filterIsInstance<HttpDataSource.InvalidResponseCodeException>().firstOrNull()?.responseCode
        val format = error != null && error.errorCode in 3000..5999
        broke(if (error == null) "weil nichts mehr kam" else "beim Abspielen", error, http)
        if (everWorked && lostAt == 0L) lostAt = now
        val way = Detour.of(Break(
            item.isLive, http, format, error == null, online.value, sourceWorked, everWorked, retries, sourceIndex + 1 < sources.size, now - startedAt, now - lostAt, lines.several, lines.exhausted, lines.awaiting, moved,
        ))
        if (way == Detour.NET) return awaitNet()
        if (way == Detour.HANDED) {
            _state.update { it.copy(status = Status.LOADING, notice = FREEING) }
            retryJob = work { delay(2_000); fromTheTop() }
            return
        }
        if (way == Detour.LINE) return changeLine()
        val sameSource = way == Detour.SAME
        if (sameSource || way == Detour.NEXT) {
            if (sameSource && format) skip()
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
            retryJob = work {
                delay(if (sameSource) 500L * retries * retries else 300)
                retryJob = null
                prepare(play = _local.value?.playWhenReady != false)
            }
            return
        }
        if (way == Detour.LATER) return later()
        player.stop()
        _state.update { it.copy(status = Status.ERROR, notice = null, error = trouble(item, http, format, lines.account), busy = refuses(http)) }
        if (http == 401 || http == 403) scope.launch {
            val reason = repository.refusal(lines.current) ?: return@launch
            _state.update { if (it.item?.key == item.key && it.status == Status.ERROR) it.copy(error = reason, busy = false) else it }
        }
    }

    /** Über eine beschädigte Stelle hinweg. */
    private fun skip() = _state.update { if (it.item?.isLive != false || it.durationMs <= 0) it else it.copy(positionMs = (it.positionMs + Detour.SKIP_MS).coerceAtMost(maxOf(it.positionMs, it.durationMs - Detour.TAIL_MS))) }

    /** Eine Datei vom Gerät: Da hilft weder Netz noch ein anderer Zugang. „Nochmal versuchen“ nimmt den Stream, falls sie nicht mehr da ist. */
    private fun fileFailure(item: Playable, error: PlaybackException?) {
        broke("beim Abspielen einer Datei", error, null)
        val gone = offline?.file(item) == null
        if (!gone && sourceWorked && retries < 1) {
            retries++
            skip()
            _state.update { it.copy(status = Status.LOADING) }
            retryJob = work { delay(500); retryJob = null; prepare(play = _local.value?.playWhenReady != false) }
            return
        }
        _local.value?.stop()
        val decoder = error != null && error.errorCode in 4000..5999
        _state.update { it.copy(status = Status.ERROR, notice = null, error = if (gone) "Der Download ist nicht mehr auf dem Gerät." else if (decoder) trouble(item, null, true, null) else "Der Download lässt sich nicht lesen. Lösche ihn und lade ihn neu.") }
    }

    /** Wartet auf das Netz und macht dann an derselben Stelle weiter. */
    private fun awaitNet() {
        _state.update { it.copy(status = Status.LOADING, notice = OFFLINE, error = null) }
        _local.value?.stop()
        retryJob = work {
            val back = withTimeoutOrNull(Detour.PATIENT_MS) { online.first { it } } != null
            if (!back) {
                _state.update { it.copy(status = Status.ERROR, notice = null, error = "Kein Internet. Prüfe die Verbindung und versuche es erneut.") }
                // Auch danach noch von selbst weiter, aber nur, solange die Meldung dasteht.
                online.first { it }
                _state.update { it.copy(status = Status.LOADING, notice = "Verbinde neu …", error = null) }
            }
            // Das Netz meldet sich etwas früher, als es wirklich trägt.
            delay(500)
            fromTheTop()
        }
    }

    /** Alle Wege probiert: in Ruhe nochmals von vorn, statt gleich aufzugeben. */
    private fun later() {
        _state.update { it.copy(status = Status.LOADING, notice = OFFLINE, error = null) }
        retryJob = work { delay(4_000); fromTheTop() }
    }

    private fun fromTheTop() {
        retryJob = null
        sourceIndex = 0
        retries = 0
        startedAt = SystemClock.elapsedRealtime()
        // Was schon lief, bekommt mehrere Versuche: Kurz nach der Rückkehr trägt das Netz oft noch nicht, und das Bild soll nicht deshalb schlechter werden.
        sourceWorked = everWorked
        // Unterwegs wurden vielleicht andere Qualitäten versucht: Es gilt wieder die gewählte.
        val first = sources.firstOrNull()?.streamId
        _state.update { s ->
            val live = s.item as? Playable.Live
            live?.channel?.variants?.firstOrNull { it.streamId == first }?.let { s.copy(item = live.copy(variant = it)) } ?: s
        }
        prepare(play = _local.value?.playWhenReady != false)
    }

    /** Der Zugang ist belegt: über einen anderen an derselben Stelle weiter. */
    private fun changeLine() {
        _state.update { it.copy(status = Status.LOADING, notice = "Verbinde neu …") }
        retryJob = work {
            val patient = lines.ghost()
            if (patient) delay(2_000) else {
                val from = lines.name
                lines.refused()
                if (lines.choose()) {
                    _state.update { it.copy(notice = switching(from, lines.name)) }
                    delay(200)
                } else if (lines.allBusy()) {
                    retryJob = null
                    _local.value?.stop()
                    return@work _state.update { it.copy(status = Status.ERROR, notice = null, error = Lines.ALL_BUSY, busy = true) }
                }
                // Sonst liegt es nicht an der Zahl der Streams. Dann geht es weiter wie mit einem einzigen Zugang, der Reihe nach durch die Qualitäten.
            }
            val item = _state.value.item
            val api = lines.api
            retryJob = null
            if (item == null || api == null) return@work
            sources = Sources.local(item, api, formats(), if (BuildConfig.TV) user.family.value.uhd else null)
            sourceIndex = 0
            retries = 0
            sourceWorked = false
            startedAt = SystemClock.elapsedRealtime()
            prepare(play = _local.value?.playWhenReady != false)
        }
    }

    /** Ersetzt auf der Fernbedienung, was der Schlummer-Timer beim Übertragen tut. */
    var onSleep: (() -> Unit)? = null

    private fun ended() {
        diary.finished(_state.value)
        // Ganz fertig: Die Serie belegt keinen Platz mehr bei "Weiterschauen". Wer wieder eine Folge schaut, sieht sie dort wieder.
        (_state.value.item as? Playable.Show)?.takeIf { it.next == null }?.let { user.hideSeries(it.series.id) }
        val next = (_state.value.item as? Playable.Show)?.takeIf { user.data.value.settings.autoNext }?.let { show -> show.next?.let { show.copy(episode = it) } }
        // Nach einer Folge vom Gerät geht es nur dann übers Netz weiter, wenn das nichts kostet: Wer im Zug Geladenes schaut, rechnet nicht mit Gigabytes übers Mobilnetz.
        if (next != null && (!fromFile || fileOf(next) != null || offline?.freeNet == true)) { still.nextEpisode(); begin(next, 0) } else _state.update { it.copy(status = Status.ENDED, positionMs = it.durationMs) }
    }

    private fun tick() {
        val s = _state.value
        _sleepAt.value?.let { if (SystemClock.elapsedRealtime() >= it) {
            _sleepAt.value = null
            onSleep?.invoke() ?: stop()
            return
        } }
        if (s.item == null) return
        // Neben dem kleinen Bild können Eltern die Freigaben ändern, während der Film läuft.
        if ((s.item is Playable.Live || _docked.value && !expanded.value) && s.status != Status.ERROR) barred(s.item)?.let { saveProgress(); listOf(startJob, zapJob, checkJob).forEach { j -> j?.cancel() }; return block(s.item, it) }
        diary.count(s)
        // Beim Übertragen sähe die Frage niemand: Sie stünde auf dem Handy, nicht am Fernseher. Im kleinen Bild hat sie keinen Platz.
        if (still.tick(!s.casting && !inPip && (s.status == Status.PLAYING || s.status == Status.LOADING) && _sleepAt.value == null, s.item.isLive)) return stop()
        if (s.casting) cast.refreshPosition()
        else _local.value?.let { p ->
            if (s.status == Status.PLAYING || s.status == Status.PAUSED) {
                val position = p.currentPosition.coerceAtLeast(0)
                if (position != s.positionMs) _state.update { it.copy(positionMs = position) }
            }
            // Manche Server nehmen die Verbindung an und schicken dann nichts.
            val time = SystemClock.elapsedRealtime()
            // Beim Wechsel vom WLAN ins Mobilnetz bleibt die alte Verbindung oft einfach stumm: Dann gleich eine neue, aber nur einmal je Wechsel.
            val moved = !fromFile && movedAt > 0 && time - movedAt < 60_000
            val since = if (moved) maxOf(waitingSince, movedAt) else waitingSince
            val patience = if (moved) 5_000 else if (s.item.isLive && !sourceWorked) 12_000 else 18_000
            // Ganz ohne Netz kommt sicher nichts mehr: Das gleich sagen, statt noch lange „Verbinde neu“ zu zeigen.
            if (s.status == Status.LOADING && waitingSince > 0 && time - waitingSince > 1_000 && !online.value && !fromFile && retryJob?.isActive != true) failure(null)
            else if (s.status == Status.LOADING && waitingSince > 0 && time - since > patience) {
                movedAt = 0
                waitingSince = time
                failure(null, moved)
            }
        }
        val now = SystemClock.elapsedRealtime()
        if (s.status == Status.PLAYING && now - lastSaved > 10_000) { lastSaved = now; saveProgress() }
    }

    // ---- Fortschritt ----

    private fun saveProgress() = diary.save(_state.value)

    // ---- Fernseher ----

    override fun onConnected(running: RemoteMedia?) {
        // Übertragen hat seine eigene Leiste, auch nachdem der Fernseher wieder getrennt ist.
        _docked.value = false
        if (_guest.value?.streaming == true) showOut(Guest.Leave.PHONE)
        // Von selbst wieder verbunden: übernehmen, was am Fernseher läuft, statt es neu zu starten.
        if (remote && !connecting) { saveProgress(); previous = _state.value.item; _state.value = PlayState() }
        val s = _state.value
        when {
            // Eine Sperrmeldung darf nicht beenden, was am Fernseher schon läuft.
            s.item != null && kids.blocked(s.item) != null -> {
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
        fromFile = false
        unresolved = running.takeIf { repository.library.value == null }
        lines.adopt(running.line)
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
            if (user.active.id == profile && kids.blocked(show) == null) _state.update { if (it.item === shown) it.copy(item = show) else it }
        }
    }

    private fun restore(media: RemoteMedia): Playable {
        val library = repository.library.value
        val key = media.key.orEmpty()
        val id = key.substringAfter(':')
        val profile = user.active
        val hidden = Playable.External("Auf dem Fernseher läuft etwas", null, media.isLive, private = true)
        if (media.owner != null && media.owner != profile.id) return hidden
        previous?.takeIf { it.key == media.key && kids.blocked(it) == null }?.let { return it }
        return when {
            library == null || library.profileId != profile.id -> null
            key.startsWith("live:") -> library.channelByKey[id]?.let { Playable.Live(it, Sources.defaultVariant(it, null), library.channels) }
            key.startsWith("movie:") -> id.toIntOrNull()?.let { library.movieById[it] }?.let { Playable.Film(it) }
            else -> null
        } ?: if (profile.child) hidden else Playable.External(media.title, media.art, media.isLive)
    }

    override fun onDisconnected(lastPositionMs: Long) {
        if (_state.value.casting) lines.release()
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
        lines.release()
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
        const val OFFLINE = "Keine Verbindung. Es geht von selbst weiter …"
        const val FREEING = "Gleich geht es weiter …"
        /** So meldet sich ein Fernseher, auf dem nichts von hier läuft. */
        private val NOTHING = setOf(Status.IDLE, Status.ERROR, Status.ENDED)
        private const val ZAP_DELAY_MS = 400L
        private const val FIRST_ZAP_MS = 180L
        /** So kurz hält Android die App an, wenn sie nur den Bildschirm wechselt. */
        private const val FOLD_MS = 2_500L
    }
}
