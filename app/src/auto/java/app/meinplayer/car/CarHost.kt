package app.meinplayer.car

import android.os.ParcelFileDescriptor
import android.util.Log
import app.meinplayer.Graph
import app.meinplayer.core.XtreamException
import app.meinplayer.data.SessionState
import app.meinplayer.downloads.Downloads
import app.meinplayer.draht.Area
import app.meinplayer.draht.Channels
import app.meinplayer.draht.Draht
import app.meinplayer.draht.Ear
import app.meinplayer.draht.Episodes
import app.meinplayer.draht.Film
import app.meinplayer.draht.Form
import app.meinplayer.draht.Go
import app.meinplayer.draht.Hello
import app.meinplayer.draht.Hitch
import app.meinplayer.draht.Home
import app.meinplayer.draht.Host
import app.meinplayer.draht.No
import app.meinplayer.draht.Play
import app.meinplayer.draht.Rows
import app.meinplayer.draht.Source
import app.meinplayer.draht.Start
import app.meinplayer.draht.State
import app.meinplayer.draht.Why
import app.meinplayer.draht.Wish
import app.meinplayer.car.Stock.Companion.short
import app.meinplayer.playback.Break
import app.meinplayer.playback.Detour
import app.meinplayer.playback.Diary
import app.meinplayer.playback.Guest
import app.meinplayer.playback.KidsGate
import app.meinplayer.playback.Playable
import app.meinplayer.playback.Sources
import app.meinplayer.playback.episodeShort
import app.meinplayer.playback.refuses
import app.meinplayer.sinceBoot
import app.meinplayer.ui.nextUp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.io.File
import java.io.FileInputStream
import java.io.IOException

/**
 * Was MeinPlayer Auto von MeinPlayer bekommt. Entschieden wird alles hier und auf dem Hauptfaden; gelesen und geladen wird auf den Fäden der Aufrufer.
 * Am Handy läuft nie gleichzeitig etwas, und beim Anbieter gibt es höchstens eine Verbindung.
 */
internal class CarHost(
    private val graph: Graph, private val online: StateFlow<Boolean> = graph.player.online, pipe: () -> Array<ParcelFileDescriptor> = ParcelFileDescriptor::createReliablePipe, private val clock: () -> Long = ::sinceBoot,
) : Host {
    private val repository = graph.repository
    private val user = graph.user
    private val scope = CoroutineScope(graph.scope.coroutineContext + SupervisorJob(graph.scope.coroutineContext.job))
    private val stock = Stock(graph) { online.value }
    private val pump = Pump(graph.streamHttp, clock, { online.value }, pipe)
    private val kids = KidsGate(user, repository)
    private val diary = Diary(user)

    private var ear: Ear? = null
    @Volatile private var ride: Ride? = null
    /** Ein Start oder ein neuer Anlauf, auf den die Auto-App noch wartet. */
    private var waiting: Deferred<Start>? = null
    /** Warum das letzte Ticket endete, falls der Ruf dazu verloren ging. */
    private var last: Pair<String, No>? = null

    /** Beendet einen wartenden Anlauf mit diesem Grund. */
    private class Refused(val no: No) : CancellationException("Nein")

    private fun <T> main(block: suspend CoroutineScope.() -> T): T = runBlocking(Dispatchers.Main.immediate, block)
    private fun <T> aside(block: suspend CoroutineScope.() -> T): T = runBlocking(Dispatchers.Default, block)
    /** Nach drüben gerufen wird nie auf dem Hauptfaden. */
    private fun tell(what: Ear.() -> Unit) { val to = ear ?: return; graph.scope.launch(Dispatchers.IO) { to.what() } }

    init {
        scope.launch { while (true) { delay(1_000); ride?.let(::watch) } }
        val downloads = graph.downloads?.list?.map { l -> l.filter { it.state == Downloads.State.DONE }.map { it.item.id } } ?: flowOf(emptyList())
        val people = user.family.map { f -> listOf(f.active.id, f.active.child, f.active.access, f.active.data.settings.hideAdult, f.children.map { it.id to it.name }) }
        scope.launch {
            combine(repository.library, people, downloads, repository.session, combine(online, graph.cast.device) { a, b -> a to b }) { l, p, d, s, n -> listOf(l, p, d, s, n) }
                .distinctUntilChanged().drop(1).conflate().collect { tell { changed() }; delay(1_000) }
        }
    }

    // ---- Listen ----

    override fun hello(protocol: Int, ear: Ear): Hello = main { this@CarHost.ear = ear; repository.refreshIfStale(); Hello(Draht.PROTOCOL, Draht.OLDEST) }
    override fun home(): Home = stock.home()
    override fun rows(area: Area): Rows = aside { stock.rows(area) }
    override fun movie(id: Int): Film = aside { stock.movie(id) }
    override fun episodes(series: Int, season: Int, from: Int, phone: Boolean): Episodes = aside { stock.episodes(series, season, from, phone) }
    override fun channels(group: String?, from: Int): Channels = aside { stock.channels(group, from) }
    override fun picture(key: String, width: Int): ParcelFileDescriptor? = aside { stock.picture(key, width) }?.let { pump.hand(it).source.data }

    /** Nur hinein. Hinaus braucht es am Handy die PIN der Eltern. */
    override fun child(profile: String): Home {
        main {
            val to = user.family.value.children.firstOrNull { it.id == profile }
            if (to != null && !user.active.child && graph.cast.device.value == null) {
                ride?.let { end(it) }
                graph.switchProfile(to.id)
                withTimeoutOrNull(5_000) { repository.library.first { it == null || it.profileId == to.id } }
            }
        }
        return home()
    }

    // ---- Starten ----

    override fun start(wish: Wish): Start = main { ride?.let { end(it) }; wait { begin(wish) } }

    /** Ein neuer Anlauf überholt den, der noch wartet. */
    private suspend fun wait(block: suspend () -> Start): Start {
        waiting?.cancel()
        val mine = scope.async { block() }
        waiting = mine
        return try { mine.await() } catch (e: CancellationException) { Start(no = generateSequence<Throwable>(e) { it.cause }.filterIsInstance<Refused>().firstOrNull()?.no ?: STOPPED) } finally { if (waiting === mine) waiting = null }
    }

    private suspend fun begin(wish: Wish): Start {
        when (repository.session.value) { SessionState.LoggedOut -> refuse(Why.LOGGED_OUT, Words.LOGGED_OUT); SessionState.Starting -> refuse(Why.LOADING, Words.LOADING); else -> Unit }
        val profile = user.active.id
        var item = find(wish)
        val file = if (item.isLive) null else graph.downloads?.file(item)
        gate(item, file)?.let { throw Refused(it) }
        if (file == null && kids.needsGenre(item)) {
            item = try { kids.withGenre(item) } catch (_: XtreamException) { unreachable() }
            gate(item, null)?.let { throw Refused(it) }
        }
        val live = item as? Playable.Live
        val programs = if (live == null) emptyList() else if (user.active.child) withTimeoutOrNull(2_500) { repository.nowNext(live.channel) }.orEmpty() else repository.knownPrograms(live.channel).orEmpty()
        if (stock.air(programs).barred) refuse(Why.NOT_ALLOWED, Words.NOT_ALLOWED)
        if (user.active.id != profile) refuse(Why.PROFILE, Words.PROFILE)
        if (file == null && graph.cast.device.value != null) throw Refused(no(Why.CASTING, Words.CASTING, Words.STILL_PHONE))
        if (file == null && !online.value) refuse(Why.NO_NET, Words.NO_NET)

        val r = Ride(item, profile, file)
        r.programs = programs
        r.at = if (live != null) 0 else wish.at?.coerceAtLeast(0) ?: diary.resumePosition(item)
        r.guest = Guest(item, streaming = file == null) { why -> end(r, reason(why)) }
        ride = r
        last = null
        r.heardAt = clock()
        r.lines = graph.player.lend(r.guest)
        if (file == null) connect(r, anyway = wish.anyway && !user.active.child)?.let { return fail(r, it) }
        live?.let { user.addRecent(it.channel.key) }
        return Start(play(r))
    }

    /** Unbekannt und nicht freigegeben geben dieselbe Antwort. */
    private suspend fun find(w: Wish): Playable {
        val library = stock.library(); val done = stock.loaded()
        fun none(): Nothing = if (library == null) refuse(Why.LOADING, Words.LOADING) else refuse(Why.NOT_ALLOWED, Words.none(user.active.child))
        val name = w.key.substringAfter(':', ""); val id = name.toIntOrNull()
        when (w.key.substringBefore(':')) {
            "live" -> return library?.channelByKey?.get(name)?.takeIf(stock::clean)?.let(graph.player::live) ?: none()
            "movie" -> return library?.movieById?.get(id)?.takeIf(stock::clean)?.let { Playable.Film(it) } ?: done.firstOrNull { it.movie != null && it.movie.id == id }?.let { graph.downloads?.playable(it.id) } ?: none()
            "series", "episode" -> {
                val whole = w.key.startsWith("series")
                val from = if (whole) id else w.series.takeIf { it > 0 } ?: done.firstOrNull { it.episode != null && it.episode.id == id }?.series?.id
                val series = library?.seriesById?.get(from)?.takeIf(stock::clean) ?: done.firstOrNull { it.series != null && it.series.id == from }?.series ?: none()
                fun List<app.meinplayer.core.Episode>.wanted() = if (whole) nextUp(this, user.data.value.progress) else firstOrNull { it.id == id }
                val all = stock.episodesOf(series.id) { it.wanted() }?.first ?: unreachable()
                val e = all.wanted() ?: none()
                return Playable.Show(series, e, all)
            }
            else -> none()
        }
    }

    /** Die Kinderregeln, wie am Handy. */
    private fun gate(item: Playable, file: File?): No? = (if (file != null) graph.downloads?.blocked(item) else kids.blocked(item))?.let { No(if (it == KidsGate.BEDTIME) Why.BEDTIME else Why.NOT_ALLOWED, it) }

    /** Sucht einen freien Zugang. Gefragt wird der Anbieter nur, wenn der Platz nicht ohnehin schon uns gehört, etwa beim Umschalten. */
    private suspend fun connect(r: Ride, anyway: Boolean): No? {
        val lines = r.lines
        val ours = lines.ours || lines.awaiting
        if (ours) pump.warm()
        if (!lines.begin()) lines.choose()
        val busy = !ours && !anyway && lines.busy()
        if (repository.states.value[lines.current]?.dead == true) verdict(r)?.let { return it }
        if (busy) return busy()
        aim(r)
        return if (r.sources.isEmpty()) no(Why.SERVER, Words.SERVER) else null
    }

    private fun aim(r: Ride) {
        r.sources = r.lines.api?.let { Sources.local(r.item, it, r.lines.account?.formats.orEmpty()) }.orEmpty()
        r.index = 0; r.retries = 0; r.worked = false; r.startedAt = clock()
        r.lines.hold()
    }

    private fun play(r: Ride, notice: String? = null): Play {
        val url = r.sources.getOrNull(r.index)?.url?.toHttpUrlOrNull()
        val part = r.next(url, hls = url?.pathSegments?.lastOrNull()?.endsWith(".m3u8", true) == true)
        r.http = null; r.format = false; r.netSince = 0; r.heardAt = clock()
        val item = r.item; val show = item as? Playable.Show; val air = stock.air(r.programs)
        val after = show?.next?.takeIf { online.value || graph.downloads?.file(show.copy(episode = it)) != null }
        return Play(
            r.ticket, part, if (r.hls) Form.HLS else Form.PLAIN, item.isLive, r.at, item.key, show?.series?.id ?: 0, item.title.short(), (show?.episode?.let { "${episodeShort(it.season, it.number)} · ${it.title}" } ?: item.subtitle)?.short(), r.file != null,
            after?.let { stock.episode(it).copy(phone = graph.downloads?.file(show.copy(episode = it)) != null) }, air.now, air.next, notice,
        )
    }

    // ---- Hängen geblieben ----

    override fun again(ticket: String, at: Long, hitch: Hitch): Start = main {
        val r = ride?.takeIf { it.ticket == ticket } ?: return@main Start(no = parted(ticket))
        r.heardAt = clock()
        if (!r.item.isLive) r.at = at.coerceAtLeast(0)
        wait { retry(r, hitch) }
    }

    /** Dieselben Regeln wie am Handy, siehe [Detour]. Wartet nie lange: Sonst stünde im Auto minutenlang nichts Neues. */
    private suspend fun retry(r: Ride, hitch: Hitch): Start {
        val now = clock(); val lines = r.lines
        if (r.playingSince > 0 && now - r.playingSince > 20_000) { r.retries = 0; if (r.file == null) lines.settled() }
        r.playingSince = 0
        r.file?.let { f ->
            if (!f.exists()) return fail(r, No(Why.GONE, Words.FILE_GONE))
            // Lief sie schon, war es vielleicht nur ein Aussetzer oder eine beschädigte Stelle.
            if (hitch == Hitch.FORMAT) { if (!r.worked || r.retries > 0) return fail(r, No(Why.FORMAT, Words.FORMAT)); skip(r) }
            if (r.retries++ >= 3) return fail(r, No(Why.FORMAT, Words.FORMAT))
            return Start(play(r))
        }
        if (r.ever && r.lostAt == 0L) r.lostAt = now
        val format = r.format || hitch == Hitch.FORMAT
        val way = Detour.of(Break(
            r.item.isLive, r.http, format, silent = hitch == Hitch.STUCK || hitch == Hitch.ENDED, online.value, r.worked, r.ever, r.retries, r.index + 1 < r.sources.size, now - r.startedAt, now - r.lostAt,
            lines.several, lines.exhausted, lines.awaiting,
        ))
        Log.i("MeinPlayer", "Auto: Unterbruch $hitch ${r.http ?: ""} $way")
        // Was jetzt noch offen ist, taugt nichts mehr.
        pump.cut()
        when (way) {
            Detour.NET -> {
                if (r.netSince == 0L) r.netSince = now
                if (withTimeoutOrNull(WAIT) { online.first { it } } == null)
                    return if (clock() - r.netSince < Detour.PATIENT_MS) Start(no = No(Why.NO_NET, Words.WAITING, soon = true)) else fail(r, lost(r))
                delay(500)
                return top(r)
            }
            Detour.HANDED -> { delay(2_000); return top(r) }
            Detour.LINE -> {
                if (lines.ghost()) delay(2_000) else {
                    lines.refused()
                    if (lines.choose()) delay(200) else if (lines.allBusy()) return fail(r, busy())
                }
                aim(r)
                return Start(play(r, AGAIN))
            }
            Detour.SAME -> { if (hitch == Hitch.FORMAT) skip(r); r.retries++; delay(500L * r.retries * r.retries); return Start(play(r, AGAIN)) }
            Detour.NEXT -> {
                r.index++; r.retries = 0; r.worked = false
                delay(300)
                return Start(play(r, if (variant(r)) "Weiter in ${(r.item as Playable.Live).variant.label}" else AGAIN))
            }
            Detour.LATER -> { delay(4_000); return top(r) }
            Detour.END -> return fail(r, trouble(r, format))
        }
    }

    /** Über eine beschädigte Stelle hinweg, wie am Handy. */
    private fun skip(r: Ride) { if (!r.item.isLive && r.duration > 0) r.at = (r.at + Detour.SKIP_MS).coerceAtMost(maxOf(r.at, r.duration - Detour.TAIL_MS)) }

    /** Nochmals von vorn. Was schon lief, bekommt mehrere Versuche. */
    private fun top(r: Ride): Start {
        r.index = 0; r.retries = 0; r.startedAt = clock(); r.worked = r.ever
        variant(r)
        return Start(play(r, AGAIN))
    }

    /** Hält fest, welche Qualität die Quelle jetzt hat. @return ist es eine andere als eben? */
    private fun variant(r: Ride): Boolean {
        val live = r.item as? Playable.Live ?: return false
        val now = live.channel.variants.firstOrNull { it.streamId == r.sources.getOrNull(r.index)?.streamId } ?: return false
        if (now == live.variant) return false
        r.item = live.copy(variant = now)
        return true
    }

    // ---- Das Bild ----

    override fun open(ticket: String, part: Int, position: Long, length: Long): Source {
        val r = ride?.takeIf { it.ticket == ticket } ?: return Source(null, why = Why.STOPPED)
        r.file?.let { return if (part == r.first && position >= 0) file(it, position, length) else Source(null, why = Why.STOPPED) }
        val url = r.url(part) ?: return Source(null, why = Why.STOPPED)
        val hidden = Playlist.secrets(repository.apiOf(r.lines.current)?.credentials ?: repository.api?.credentials, url)
        val list: ((String, HttpUrl) -> String?)? = if (!r.hls) null else { text, base -> Playlist.rewrite(text, base, hidden + base.host) { Draht.address(ticket, r.part(it)) } }
        val o = pump.open(url, position, length, live = r.item.isLive && !r.hls, list, strict = r.hls && part == r.first) { ride === r && r.has(part) }
        if (o.source.why == null) r.ran = true
        if (o.source.why != Why.STOPPED) main { if (r.has(part)) { r.http = o.http; r.format = o.source.why == Why.FORMAT; r.heardAt = clock() } }
        return o.source
    }

    private fun file(f: File, position: Long, length: Long): Source = try {
        val d = ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY)
        val left = (f.length() - position).coerceAtLeast(0)
        // Der Strom gehört dem Descriptor und wird darum nicht geschlossen.
        FileInputStream(d.fileDescriptor).channel.position(position)
        Source(d, if (length < 0) left else minOf(left, length))
    } catch (_: IOException) { Source(null, why = Why.GONE) }

    // ---- Melden ----

    override fun report(ticket: String, at: Long, duration: Long, state: State): Go = main {
        val r = ride?.takeIf { it.ticket == ticket } ?: return@main Go(parted(ticket))
        val now = clock()
        r.heardAt = now; r.state = state
        if (!r.item.isLive) { r.at = at.coerceAtLeast(0); r.duration = duration.coerceAtLeast(0) }
        if (state == State.PLAYING) { r.worked = true; r.ever = true; r.lostAt = 0; if (r.playingSince == 0L) r.playingSince = now }
        save(r)
        if (r.item.isLive) stock.air(r.programs).let { Go(null, it.now, it.next) } else Go()
    }

    override fun stop(ticket: String?, at: Long, duration: Long, finished: Boolean) {
        main {
            val r = ride?.takeIf { ticket == null || it.ticket == ticket }
            if (ticket == null || r != null) waiting?.cancel()
            if (r == null) return@main
            if (duration > 0 && !r.item.isLive) { r.at = at.coerceAtLeast(0); r.duration = duration }
            if (finished && !r.item.isLive && user.active.id == r.profile) {
                diary.finished(r.played)
                (r.item as? Playable.Show)?.takeIf { it.next == null }?.let { user.hideSeries(it.series.id) }
                r.duration = 0
            }
            end(r)
        }
        user.flush()
    }

    private fun save(r: Ride) { if (user.active.id == r.profile) diary.save(r.played) }

    /** Jede Sekunde: Darf es noch laufen, und schaut dort noch jemand? */
    private fun watch(r: Ride) {
        val live = r.item as? Playable.Live
        val no = when {
            repository.session.value == SessionState.LoggedOut -> reason(Guest.Leave.LOGGED_OUT)
            user.active.id != r.profile -> reason(Guest.Leave.PROFILE)
            waiting == null && clock() - r.heardAt > Draht.SILENCE_MS -> STOPPED
            else -> gate(r.item, r.file) ?: if (live != null && stock.air(r.programs).barred) No(Why.NOT_ALLOWED, Words.NOT_ALLOWED) else null
        }
        if (no != null) return end(r, no)
        diary.count(r.played)
        // Fragt den Anbieter nur, wenn das Bekannte abgelaufen ist.
        if (live != null && (r.programsAt == 0L || clock() - r.programsAt > 30_000)) { r.programsAt = clock(); scope.launch { r.programs = repository.nowNext(live.channel) } }
    }

    // ---- Schluss ----

    /** Merkt die Stelle, schliesst die Verbindung, gibt den Zugang zurück. @param no weshalb, falls die Auto-App es noch nicht weiss */
    private fun end(r: Ride, no: No? = null) {
        if (ride !== r) return
        ride = null
        if (no != null) { last = r.ticket to no; waiting?.cancel(Refused(no)); tell { ended(r.ticket, no) } }
        save(r)
        diary.forget()
        pump.cut()
        graph.player.giveBack(r.guest, ran = r.ran || pump.warm)
        graph.scope.launch(Dispatchers.IO) { user.flush() }
    }
    private fun fail(r: Ride, no: No): Start { end(r); last = r.ticket to no; return Start(no = no) }
    private fun parted(ticket: String) = last?.takeIf { it.first == ticket }?.second ?: STOPPED

    /** Die Auto-App ist weg. */
    fun close() = main { ride?.let { end(it) }; ear = null; scope.cancel(); stock.close(); if (graph.finder?.visible?.value == false) graph.finder.forget() }

    // ---- Warum nicht ----

    private fun refuse(why: Why, text: String): Nothing = throw Refused(no(why, text))
    private fun unreachable(): Nothing = if (online.value) refuse(Why.SERVER, Words.SERVER) else refuse(Why.NO_NET, Words.NO_NET)

    /** @param more nur, wenn auf dem Handy wirklich etwas liegt */
    private fun no(why: Why, text: String, more: String = "", anyway: Boolean = false): No {
        val phone = why in INSTEAD && stock.loaded().isNotEmpty()
        return No(why, if (phone) text + more else text, phone, anyway)
    }
    private fun busy() = no(Why.BUSY, Words.BUSY, anyway = !user.active.child)
    private fun lost(r: Ride) = no(Why.NO_NET, if (r.item.isLive) Words.NO_NET else Words.NO_NET + Words.KEPT)
    private fun reason(why: Guest.Leave) = when (why) {
        Guest.Leave.PHONE -> No(Why.PHONE, Words.PHONE); Guest.Leave.PROFILE -> No(Why.PROFILE, Words.PROFILE)
        Guest.Leave.LOGGED_OUT -> No(Why.LOGGED_OUT, Words.LOGGED_OUT); Guest.Leave.ELSEWHERE -> no(Why.BUSY, Words.BUSY)
    }

    /** Liegt es am Abo selbst? */
    private suspend fun verdict(r: Ride): No? = try { r.lines.current?.let { id -> withTimeoutOrNull(5_000) { repository.check(id) } }; null } catch (e: XtreamException) {
        when (e.kind) { XtreamException.Kind.EXPIRED -> no(Why.EXPIRED, Words.EXPIRED, Words.GOES_ON); XtreamException.Kind.AUTH -> No(Why.LOGGED_OUT, Words.LOGGED_OUT); else -> null }
    }

    private suspend fun trouble(r: Ride, format: Boolean): No {
        val http = r.http
        if (http == 401 || http == 403) verdict(r)?.let { return it }
        return when {
            refuses(http) -> busy()
            http == 404 || http == 410 -> No(Why.GONE, if (r.item.isLive) Words.DEAD_CHANNEL else Words.DEAD_FILM)
            http != null -> no(Why.SERVER, Words.SERVER)
            format -> No(Why.FORMAT, Words.FORMAT)
            !online.value -> lost(r)
            r.item.isLive -> No(Why.GONE, Words.DEAD_CHANNEL)
            else -> no(Why.SERVER, Words.SERVER)
        }
    }

    private companion object {
        const val AGAIN = "Verbinde neu …"
        /** Länger wartet ein Aufruf nicht, bis er sagt, was los ist. */
        const val WAIT = 8_000L
        val STOPPED = No(Why.STOPPED)
        /** Da hilft, was auf dem Handy liegt. */
        val INSTEAD = setOf(Why.NO_NET, Why.BUSY, Why.EXPIRED, Why.CASTING, Why.SERVER)
    }
}
