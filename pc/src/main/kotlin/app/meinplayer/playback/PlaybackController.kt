package app.meinplayer.playback

import app.meinplayer.Log
import app.meinplayer.Prefs
import app.meinplayer.core.Episode
import app.meinplayer.core.LiveChannel
import app.meinplayer.core.LiveVariant
import app.meinplayer.core.Movie
import app.meinplayer.core.Program
import app.meinplayer.core.XtreamException
import app.meinplayer.data.Repository
import app.meinplayer.data.UserStore
import app.meinplayer.keepAwake
import app.meinplayer.sinceBoot
import app.meinplayer.toast
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

/** Wiedergabe am PC: Umschalten, Fortsetzen und Fehlerbehandlung wie auf dem Handy, abgespielt vom Kern von VLC. */
class PlaybackController(
    private val engine: Engine,
    http: OkHttpClient,
    private val repository: Repository,
    private val user: UserStore,
    private val prefs: Prefs,
    private val scope: CoroutineScope,
) : Engine.Listener {
    private val _state = MutableStateFlow(PlayState())
    val state: StateFlow<PlayState> = _state.asStateFlow()

    /** Großer Player sichtbar? Sonst läuft das Bild klein in der Ecke weiter. */
    val expanded = MutableStateFlow(false)
    private val _sleepAt = MutableStateFlow<Long?>(null)
    val sleepAt: StateFlow<Long?> = _sleepAt.asStateFlow()
    val picture get() = engine.picture
    val tracks get() = engine.tracks

    data class Loudness(val percent: Int, val muted: Boolean)
    private val _volume = MutableStateFlow(prefs.values.let { Loudness(it.volume.coerceIn(0, 100), it.muted) })
    val volume: StateFlow<Loudness> = _volume.asStateFlow()

    private val _soundHint = MutableStateFlow<String?>(null)
    /** Warum gerade nichts zu hören ist; null, solange nichts auffällt. */
    val soundHint: StateFlow<String?> = _soundHint.asStateFlow()

    private val kids = KidsGate(user, repository)
    private val diary = Diary(user)
    /** Über welchen Zugang geschaut wird. */
    private val lines = Lines(repository)
    val line get() = lines.current
    /** "Schaust du noch?" */
    val still = StillThere({ user.family.value.stillThere })
    private val probe = http.newBuilder().callTimeout(8, TimeUnit.SECONDS).build()

    private var sources: List<LocalSource> = emptyList()
    private var sourceIndex = 0
    private var retries = 0
    /** Diese Quelle hat schon ein Bild geliefert; [everWorked]: irgendeine seit [startedAt]. */
    private var sourceWorked = false
    private var everWorked = false
    private var startedAt = 0L
    private var playingSince = 0L
    /** Zuletzt kam etwas vom Stream. */
    private var aliveAt = 0L
    private var lastSaved = 0L
    /** Hat der Mensch angehalten? */
    private var wantsPlay = false
    /** Ist gerade ein Stream geöffnet? */
    private var open = false
    private var lastTime = -1L
    /** Hier soll es losgehen; manche Dateien überhören das beim Öffnen und werden nachträglich dorthin gespult. */
    private var startAt = 0L
    /** Die Länge stammt nicht aus dem Stream, sondern aus dem Programm oder der Liste. */
    private var guessed = false
    private var pausedAt = 0L
    private var retryJob: Job? = null
    private var checkJob: Job? = null
    private var silenceJob: Job? = null
    /** Beim schnellen Zappen wird erst der Sender eingeschaltet, bei dem man bleibt. */
    private var zapJob: Job? = null

    init {
        engine.listener = this
        engine.volume(_volume.value.percent, _volume.value.muted)
        scope.launch { engine.broken.collect { if (it != null && _state.value.item != null) fail(it) } }
        scope.launch { while (true) { delay(500); tick() } }
    }

    // ---- Starten ----

    fun playLive(channel: LiveChannel, siblings: List<LiveChannel>, variant: LiveVariant? = null) {
        val list = if (siblings.size < 2) repository.library.value?.channels.orEmpty() else siblings
        val item = Playable.Live(channel, variant ?: variantOf(channel), list.ifEmpty { listOf(channel) })
        if (refused(item)) return
        if (variant != null) user.update { it.copy(variants = it.variants + (channel.key to variant.streamId)) }
        user.addRecent(channel.key)
        play(item)
    }

    /** Das Beste unter 4K: Der Bildschirm ist groß, und die Leitung am PC meist gut. */
    private fun variantOf(channel: LiveChannel) = Sources.defaultVariant(channel, user.data.value.variants[channel.key], big = false)

    fun playCatchUp(channel: LiveChannel, program: Program) = play(Playable.CatchUp(channel, program))
    fun playMovie(movie: Movie, fromStart: Boolean = false) = play(Playable.Film(movie), if (fromStart) 0 else null)
    fun playEpisode(item: Playable.Show, fromStart: Boolean = false) = play(item, if (fromStart) 0 else null)

    /** @param startMs null = dort weitermachen, wo zuletzt aufgehört wurde */
    fun play(item: Playable, startMs: Long? = null) {
        if (refused(item)) return
        diary.save(_state.value)
        val start = startMs ?: resumePosition(item)
        expanded.value = true
        begin(item, start)
    }

    private fun begin(item: Playable, startMs: Long) {
        listOf(checkJob, retryJob, zapJob).forEach { it?.cancel() }
        kids.blocked(item)?.let { return fail(it, item) }
        if (kids.needsGenre(item)) return check(item, startMs)
        engine.broken.value?.let { return fail(it, item) }
        _state.value = PlayState(item, Status.LOADING, null, startMs, _state.value.durationMs.takeIf { _state.value.item?.key == item.key } ?: 0)
        // Lief eben noch etwas, soll der Anbieter erst merken, dass es zu Ende ist.
        val busy = open
        if (lines.begin() && !busy) return start(item, startMs)
        close()
        checkJob = scope.launch {
            if (busy) delay(ZAP_DELAY_MS)
            if (!lines.begun) lines.choose()
            checkJob = null
            // Währenddessen kann schon jemand gespult haben.
            start(item, if (item.isLive) 0 else _state.value.positionMs)
        }
    }

    private fun load(item: Playable) {
        val api = lines.api
        sources = if (api == null) emptyList() else Sources.local(item, api, lines.account?.formats.orEmpty(), big = false)
        // In einer .ts-Aufnahme kann VLC nur grob springen, im HLS-Stream genau.
        if (item is Playable.CatchUp) sources = sources.sortedBy { !it.url.substringBefore('?').endsWith(".m3u8") }
    }

    private fun start(item: Playable, startMs: Long) {
        load(item)
        sourceIndex = 0; retries = 0; sourceWorked = false; everWorked = false
        startedAt = sinceBoot()
        if (sources.isEmpty()) return fail("Dafür liefert der Anbieter keinen Stream.")
        prepare(startMs)
    }

    private fun prepare(startMs: Long) {
        val item = _state.value.item ?: return
        val source = sources.getOrNull(sourceIndex) ?: return
        silenceJob?.cancel()
        _soundHint.value = null
        wantsPlay = true
        open = true
        lines.hold()
        playingSince = 0
        aliveAt = sinceBoot()
        chosen = false
        lastTime = -1
        startAt = startMs
        guessed = false
        Log.write("Öffne ${kind(item)}, Quelle ${sourceIndex + 1}/${sources.size}")
        engine.open(source.url, startMs, item.isLive)
    }

    private fun kind(item: Playable) = when (item) { is Playable.Live -> "Sender"; is Playable.CatchUp -> "Rückblick"; is Playable.Film -> "Film"; else -> "Folge" }

    private fun close() {
        listOf(retryJob, silenceJob).forEach { it?.cancel() }
        _soundHint.value = null
        wantsPlay = false
        if (open) { engine.close(); lines.release() }
        open = false
    }

    // ---- Kinder ----

    /** Läuft gerade etwas Erlaubtes, bleibt es an: Ein Klick auf etwas Gesperrtes gibt nur den Grund an. */
    private fun refused(item: Playable): Boolean {
        val now = _state.value
        if (now.item == null || now.item.key == item.key || now.status == Status.ERROR || now.status == Status.ENDED) return false
        toast(kids.blocked(item) ?: return false)
        return true
    }

    /** Viele Listen nennen kein Genre. Ein Horrorfilm in der Kinder-Kategorie fällt erst in den Details auf. */
    private fun check(item: Playable, startMs: Long) {
        close()
        _state.value = PlayState(item, Status.LOADING, null, startMs)
        val profile = user.active.id
        checkJob = scope.launch {
            val known = try {
                kids.withGenre(item)
            } catch (e: XtreamException) {
                return@launch fail(e.message ?: "Keine Verbindung. Prüfe dein Internet und versuche es erneut.")
            }
            checkJob = null
            if (user.active.id == profile) begin(known, startMs)
        }
    }

    private fun fail(reason: String, item: Playable? = _state.value.item) {
        close()
        _state.value = PlayState(item, Status.ERROR, null, _state.value.positionMs.takeIf { _state.value.item?.key == item?.key } ?: 0, error = reason)
    }

    fun resumePosition(item: Playable): Long = diary.resumePosition(item)

    fun retry() { val s = _state.value; s.item?.let { begin(it, if (it.isLive) 0 else s.positionMs) } }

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
                val target = list[(list.indexOfFirst { it.key == item.channel.key } + delta).mod(list.size)]
                zapJob?.cancel()
                checkJob?.cancel()
                diary.save(_state.value)
                // Sofort zeigen, wohin es geht; der alte Stream macht schon Platz.
                close()
                val next = Playable.Live(target, variantOf(target), list)
                _state.value = PlayState(next, Status.LOADING)
                zapJob = scope.launch {
                    delay(ZAP_DELAY_MS)
                    zapJob = null
                    user.addRecent(target.key)
                    begin(next, 0)
                }
            }
            is Playable.Show -> (if (delta > 0) item.next else item.previous)?.let { next(item, it) }
            else -> Unit
        }
    }

    /** Nicht über play(): Ein verkleinerter Player soll dabei klein bleiben. */
    private fun next(show: Playable.Show, episode: Episode) {
        diary.save(_state.value)
        val item = show.copy(episode = episode)
        begin(item, resumePosition(item))
    }

    // ---- Bedienung ----

    fun togglePlay() {
        val s = _state.value
        when {
            s.item == null -> Unit
            s.status == Status.ERROR || s.status == Status.ENDED && s.item.isLive -> retry()
            s.status == Status.ENDED -> begin(s.item, 0)
            s.status == Status.PLAYING || s.status == Status.LOADING -> pause()
            // Pausiertes Fernsehen geht am aktuellen Punkt weiter statt Minuten hinterher.
            !open || s.item.isLive -> begin(s.item, if (s.item.isLive) 0 else s.positionMs)
            else -> { wantsPlay = true; aliveAt = sinceBoot(); engine.pause(false) }
        }
    }

    fun pause() {
        val s = _state.value
        if (s.item == null || s.status != Status.PLAYING && s.status != Status.LOADING) return
        diary.save(s)
        listOf(zapJob, checkJob).forEach { it?.cancel() }
        // Einen Sender anzuhalten heißt, ihn abzugeben: Die Verbindung zählt beim Anbieter sonst weiter.
        if (s.item.isLive || s.status == Status.LOADING || retryJob?.isActive == true) close() else { wantsPlay = false; pausedAt = sinceBoot(); engine.pause(true) }
        _state.update { it.copy(status = Status.PAUSED, notice = null) }
    }

    fun seekTo(positionMs: Long) {
        val s = _state.value
        if (!s.canSeek || s.item == null) return
        val target = positionMs.coerceIn(0, s.durationMs)
        if (!open) {
            // Zu Ende oder abgegeben: Zurückspulen heißt, an dieser Stelle neu zu starten.
            if (s.status != Status.ENDED) _state.update { it.copy(positionMs = target) } else if (target < s.durationMs - 1_000) begin(s.item, target)
            return
        }
        aliveAt = sinceBoot()
        _state.update { it.copy(positionMs = target) }
        startAt = 0
        engine.seek(target, s.durationMs)
    }

    fun seekBy(deltaMs: Long) = seekTo(_state.value.positionMs + deltaMs)

    fun stop() {
        diary.save(_state.value)
        diary.forget()
        listOf(zapJob, checkJob).forEach { it?.cancel() }
        _state.value = PlayState()
        expanded.value = false
        _sleepAt.value = null
        close()
    }

    fun setSleepTimer(minutes: Int?) { _sleepAt.value = minutes?.let { sinceBoot() + it * 60_000L } }

    fun setVolume(percent: Int) = loudness(Loudness(percent.coerceIn(0, 100), false))
    /** Wer die Lautstärke verstellt, will etwas hören: Stumm gilt dann nicht mehr. */
    fun louder(by: Int) = setVolume(_volume.value.percent + by)
    fun toggleMute() = _volume.value.let { loudness(if (it.percent == 0) Loudness(40, false) else it.copy(muted = !it.muted)) }
    private fun loudness(to: Loudness) {
        _volume.value = to
        engine.volume(to.percent, to.muted)
    }

    // ---- Ton und Untertitel ----

    /** Was bei einer Serie oder einem Film eingestellt wurde, gilt auch für die nächste Folge und nach einer Pause. */
    private data class Choice(val of: String, val audio: String? = null, val text: String? = null)
    private var choice: Choice? = null
    /** Die Auswahl ist auf diesen Stream schon angewendet. */
    private var chosen = false
    private fun choice(): Choice {
        val item = _state.value.item
        val of = (item as? Playable.Show)?.series?.id?.toString() ?: item?.key.orEmpty()
        return choice?.takeIf { it.of == of } ?: Choice(of)
    }

    fun selectAudio(track: Track) { choice = choice().copy(audio = track.language ?: track.label); engine.audio(track.id) }
    /** @param track null = keine Untertitel */
    fun selectSubtitles(track: Track?) { choice = choice().copy(text = track?.let { it.language ?: it.label }); engine.subtitles(track?.id ?: -1) }

    private fun applyChoice() {
        val t = tracks.value
        if (chosen || t.audio.isEmpty() && t.text.isEmpty()) return
        chosen = true
        val c = choice()
        if (c.audio != null) t.audio.firstOrNull { (it.language ?: it.label) == c.audio }?.let { if (it.id != t.audioId) engine.audio(it.id) }
        val text = c.text?.let { w -> t.text.firstOrNull { (it.language ?: it.label) == w } }?.id ?: -1
        // Untertitel nur auf Wunsch: Manche Sender schalten sie sonst von selbst ein.
        if (text != t.textId) engine.subtitles(text)
    }

    /** Bild ohne Ton ist für den Player kein Fehler, für den Menschen aber schon. */
    private fun listen() {
        silenceJob?.cancel()
        silenceJob = scope.launch {
            delay(5_000)
            val s = _state.value
            if (s.status != Status.PLAYING || tracks.value.audio.isNotEmpty() || picture.count == 0L) return@launch
            val more = ((s.item as? Playable.Live)?.channel?.variants?.size ?: 0) > 1
            _soundHint.value = "Der Anbieter schickt hier gerade keinen Ton mit." + if (more) " Probiere eine andere Qualität." else ""
        }
    }

    // ---- Meldungen aus dem Player ----

    override fun onBuffering(percent: Float) {
        if (!open || !wantsPlay) return
        aliveAt = sinceBoot()
        if (percent < 100f) _state.update { if (it.status == Status.PLAYING) it.copy(status = Status.LOADING) else it } else if (playingSince > 0) running()
    }

    override fun onPlaying() {
        if (!open) return
        // Während des Öffnens angehalten: Dann bleibt es dabei.
        if (!wantsPlay) return engine.pause(true)
        aliveAt = sinceBoot()
        applyChoice()
    }

    private fun running() {
        val first = playingSince == 0L
        if (first) { playingSince = sinceBoot(); Log.write("Läuft (${picture.width}x${picture.height}, ${tracks.value.audio.size} Tonspuren)"); listen() }
        sourceWorked = true
        everWorked = true
        _state.update { if (it.status == Status.LOADING || it.status == Status.PAUSED) it.copy(status = Status.PLAYING, error = null, notice = null) else it }
    }

    override fun onPaused() { if (open && !wantsPlay) _state.update { if (it.item != null) it.copy(status = Status.PAUSED) else it } }

    override fun onTime(ms: Long) {
        if (!open || !wantsPlay) return
        // Bleibt ein Sender stehen, meldet VLC weiter dieselbe Zeit. Das zählt nicht als Leben.
        if (ms == lastTime) return
        lastTime = ms
        aliveAt = sinceBoot()
        running()
        applyChoice()
        if (_state.value.item?.isLive != false) return
        if (_state.value.durationMs <= 0 && sinceBoot() - playingSince > 1_500) expected()?.let { d -> guessed = true; _state.update { it.copy(durationMs = d) } }
        if (startAt > 0) {
            if (ms >= startAt - 15_000) startAt = 0
            else if (_state.value.durationMs > startAt) { engine.seek(startAt, _state.value.durationMs); startAt = 0; return }
            else if (sinceBoot() - playingSince < 4_000) return
        }
        _state.update { it.copy(positionMs = ms.coerceAtLeast(0)) }
    }

    /** Wie lang es sein müsste, wenn der Stream selbst nichts sagt. */
    private fun expected(): Long? = when (val item = _state.value.item) {
        is Playable.CatchUp -> (item.program.end - item.program.start) * 1000
        is Playable.Show -> item.episode.durationSecs?.let { it * 1000L }
        else -> null
    }?.takeIf { it > 0 } ?: _state.value.item?.let { user.data.value.progress[it.key]?.durationMs?.takeIf { d -> d > 0 } }

    override fun onLength(ms: Long) { if (ms > 0) guessed = false; if (open && _state.value.item?.isLive == false && ms > 0) _state.update { it.copy(durationMs = ms) } }

    override fun onEnd() {
        if (!open) return
        val s = _state.value
        val item = s.item ?: return
        // Während der Pause getrennt: Weiter geht es dann an derselben Stelle.
        if (!wantsPlay) return close()
        // Bricht die Verbindung ab, meldet VLC das wie ein normales Ende. Weit vor dem Schluss ist es keines.
        val early = s.durationMs > 0 && s.positionMs < s.durationMs - maxOf(30_000, s.durationMs / if (guessed) 8 else 20)
        if (item.isLive || !sourceWorked || early) failure() else ended()
    }

    override fun onError() { if (open) failure() }

    private fun ended() {
        val s = _state.value
        Log.write("Zu Ende")
        diary.finished(s)
        close()
        val show = s.item as? Playable.Show
        // Ganz fertig: Die Serie belegt keinen Platz mehr bei "Weiterschauen".
        if (show != null && show.next == null) user.hideSeries(show.series.id)
        val next = show?.next?.takeIf { user.data.value.settings.autoNext }
        if (next != null) { still.nextEpisode(); begin(show.copy(episode = next), 0) } else _state.update { it.copy(status = Status.ENDED, positionMs = it.durationMs) }
    }

    /** Verbindungsabriss oder toter Stream: erst still reparieren, dann verständlich melden. */
    private fun failure() {
        val item = _state.value.item ?: return
        if (retryJob?.isActive == true) return
        if (!wantsPlay) { close(); return _state.update { it.copy(status = Status.PAUSED, notice = null) } }
        val now = sinceBoot()
        if (playingSince > 0 && now - playingSince > 20_000) { retries = 0; lines.settled() }
        val position = if (item.isLive) 0 else _state.value.positionMs
        val same = sourceWorked && retries < 3 || !item.isLive && !sourceWorked && retries < 1
        // Ein toter Sender mit vielen Varianten soll nicht minutenlang laden.
        val givenUp = item.isLive && !everWorked && now - startedAt > 40_000
        Log.write("Unterbrochen, Quelle ${sourceIndex + 1}/${sources.size}, Versuch $retries")
        val url = sources.getOrNull(sourceIndex)?.url
        silenceJob?.cancel()
        engine.close()
        // VLC verrät nicht, ob der Anbieter abgelehnt hat. Gibt es noch andere Zugänge, lohnt es sich nachzufragen.
        if (!givenUp && lines.several && !lines.exhausted && url != null && (!sourceWorked || retries > 0) && asked != url) {
            asked = url
            _state.update { it.copy(status = Status.LOADING, notice = "Verbinde neu …") }
            retryJob = scope.launch {
                delay(300)
                val refused = refuses(ask(url))
                retryJob = null
                if (refused) changeLine(position) else failure()
            }
            return
        }
        asked = null
        if (!givenUp && (same || sourceIndex + 1 < sources.size)) {
            if (same) retries++ else { sourceIndex++; retries = 0; sourceWorked = false }
            val live = item as? Playable.Live
            val other = live?.channel?.variants?.firstOrNull { it.streamId == sources[sourceIndex].streamId }?.takeIf { it != live.variant }
            _state.update { it.copy(status = Status.LOADING, item = if (other != null) live.copy(variant = other) else it.item, notice = if (other != null) "Wechsle auf ${other.label} …" else "Verbinde neu …") }
            retryJob = scope.launch {
                delay(if (same) 500L * retries * retries else 300)
                retryJob = null
                prepare(position)
            }
            return
        }
        open = false
        if (everWorked) lines.release() else lines.releaseNow()
        // VLC verrät nicht, was der Server gesagt hat. Einmal selbst nachfragen, damit die Meldung stimmt.
        _state.update { it.copy(notice = null) }
        retryJob = scope.launch {
            // Der Anbieter soll den alten Stream erst als beendet zählen.
            delay(1_000)
            val code = url?.let { ask(it) }
            Log.write("Aufgegeben, Antwort ${code ?: "keine"}")
            val refusal = if (code == 401 || code == 403) repository.refusal(lines.current) else null
            // Antwortet der Server ganz normal, liegt es am Inhalt.
            val text = refusal ?: trouble(item, code?.takeIf { it >= 400 }, format = code != null && code < 400 && !item.isLive, lines.account)
            retryJob = null
            fail(text)
        }
    }

    private var asked: String? = null

    /** Der Zugang ist belegt: über einen anderen an derselben Stelle weiter. */
    private fun changeLine(position: Long) {
        retryJob = scope.launch {
            asked = null
            if (lines.ghost()) delay(2_000) else {
                val from = lines.name
                lines.refused()
                if (lines.choose()) {
                    Log.write("Zugang belegt, nehme einen anderen")
                    _state.update { it.copy(notice = switching(from, lines.name)) }
                    delay(200)
                } else if (lines.allBusy()) { retryJob = null; return@launch fail(Lines.ALL_BUSY) }
                // Sonst liegt es nicht an der Zahl der Streams. Dann geht es weiter wie mit einem einzigen Zugang, der Reihe nach durch die Qualitäten.
            }
            retryJob = null
            load(_state.value.item ?: return@launch)
            sourceIndex = 0; retries = 0; sourceWorked = false
            startedAt = sinceBoot()
            if (sources.isEmpty()) fail("Dafür liefert der Anbieter keinen Stream.") else prepare(position)
        }
    }

    private suspend fun ask(url: String): Int? = withContext(Dispatchers.IO) {
        runCatching { probe.newCall(Request.Builder().url(url).header("Range", "bytes=0-0").build()).execute().use { it.code } }.getOrNull()
    }

    private fun tick() {
        val s = _state.value
        _sleepAt.value?.let { if (sinceBoot() >= it) return stop() }
        val item = s.item ?: return
        if (item is Playable.Live && s.status != Status.ERROR) kids.blocked(item)?.let { diary.save(s); listOf(zapJob, checkJob).forEach { j -> j?.cancel() }; return fail(it) }
        diary.count(s)
        if (still.tick((s.status == Status.PLAYING || s.status == Status.LOADING) && _sleepAt.value == null, item.isLive)) return stop()
        val now = sinceBoot()
        if (s.status == Status.PLAYING) keepAwake()
        // Darf nur ein Gerät schauen, soll ein angehaltener Film es nicht ewig für sich behalten.
        if (open && !wantsPlay && s.status == Status.PAUSED && now - pausedAt > 60_000 && (lines.account?.maxConnections ?: 1) <= 1) close()
        // Manche Server nehmen die Verbindung an und schicken dann nichts.
        if (open && wantsPlay && retryJob?.isActive != true) {
            val patience = if (item.isLive && !sourceWorked) 12_000 else 18_000
            if (now - aliveAt > patience) { aliveAt = now; failure() }
        }
        if (s.status == Status.PLAYING && now - lastSaved > 10_000) { lastSaved = now; diary.save(s) }
    }

    /** Beim Schließen des Fensters. */
    fun shutdown() {
        diary.save(_state.value)
        prefs.update { it.copy(volume = _volume.value.percent, muted = _volume.value.muted) }
        engine.release()
    }

    private companion object { const val ZAP_DELAY_MS = 350L }
}
