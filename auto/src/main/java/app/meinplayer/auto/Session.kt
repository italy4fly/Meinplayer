package app.meinplayer.auto

import android.os.RemoteException
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.meinplayer.draht.Area
import app.meinplayer.draht.Channel
import app.meinplayer.draht.Draht
import app.meinplayer.draht.Episode
import app.meinplayer.draht.Hitch
import app.meinplayer.draht.Home
import app.meinplayer.draht.Host
import app.meinplayer.draht.Item
import app.meinplayer.draht.No
import app.meinplayer.draht.Phase
import app.meinplayer.draht.Play
import app.meinplayer.draht.Show
import app.meinplayer.draht.State
import app.meinplayer.draht.Why
import app.meinplayer.draht.Wish
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** Was die Seite im Auto vom Player braucht. Schmal gehalten, damit die Tests einen erfundenen Film einlegen können. */
interface Film {
    var ear: FilmEar?
    /** Soll laufen, auch wenn gerade noch geladen wird. */
    val playing: Boolean
    val loading: Boolean
    val positionMs: Long
    /** 0 = unbekannt */
    val durationMs: Long
    val size: String
    val dropped: Int
    fun open(play: Play, host: Host)
    fun play()
    fun pause()
    fun seekTo(positionMs: Long)
    fun close()
}

interface FilmEar {
    fun hitch(hitch: Hitch)
    fun ended()
    /** Angehalten, auch wenn es niemand hier war, etwa bei einem Anruf. */
    fun paused()
}

enum class Page { START, ROWS, MOVIE, SERIES, LIVE, WHO, FILM, TROUBLE, DONE, LOCKED }

/**
 * Ablauf auf der Anzeige im Auto. Anlaufen kann etwas nur über [start], [zap], [next], [repeat] und [toggle], und jedes davon hängt an einem Fingertipp.
 * Alles andere hält nur an. Einzige Ausnahme ist [hitch]: Was schon lief und abriss, geht auf derselben Seite weiter.
 * Läuft ganz auf dem Hauptfaden; nur die Rufe zur Haupt-App nicht.
 */
class Session(val film: Film, val lock: SpeedLock, private val store: Store, val link: Link, private val scope: CoroutineScope, private val io: CoroutineDispatcher) : LinkUser, FilmEar {
    val lists = Lists(scope, io) { link.host }
    var page by mutableStateOf(Page.START); private set
    private val trail = ArrayDeque<Page>()
    var fill by mutableStateOf(store.fill); private set
    /** Liegt die Seite auf einer anderen Anzeige als der des Handys? Nur dort wacht Android Auto über das Fahren. */
    var inCar by mutableStateOf(true); private set
    /** Die Seite ist im Vordergrund. Nur dann läuft etwas an: Ein Tipp kann noch ankommen, wenn sie schon am Verschwinden ist. */
    var front = false

    // ---- Was läuft ----

    /** Das gültige Ticket; null, solange noch gefragt wird oder nach langer Pause. */
    var play by mutableStateOf<Play?>(null); private set
    var title by mutableStateOf(""); private set
    var line by mutableStateOf<String?>(null); private set
    var live by mutableStateOf(false); private set
    var show by mutableStateOf<Show?>(null); private set
    var later by mutableStateOf<Show?>(null); private set
    var at by mutableLongStateOf(0L); private set
    var duration by mutableLongStateOf(0L); private set
    /** Kurz einzublenden, oder solange es hängt. */
    var notice by mutableStateOf<String?>(null); private set
    /** Angehalten und die Verbindung abgegeben. Weiter geht es mit einem neuen Start. */
    var parked by mutableStateOf(false); private set
    /** Die Haupt-App sucht gerade einen anderen Weg. */
    var mending by mutableStateOf(false); private set
    val running get() = page == Page.FILM
    val waiting get() = running && !parked && (play == null || mending || film.loading)
    val canSeek get() = play != null && !mending && !live && duration > 0
    var trouble by mutableStateOf<No?>(null); private set
    /** Was eben zu Ende ging. */
    var done by mutableStateOf<Play?>(null); private set

    private var wish = Wish()
    /** Steigt mit jedem Start und jedem Ende. Eine Antwort zu einer alten Zahl zählt nicht mehr. */
    private var run = 0
    private var asking: Job? = null
    /** Was noch zu Ende gemeldet wird. Erst danach darf Neues beginnen oder die Bindung gelöst werden. */
    var closing: Job? = null; private set
    private var ticking: Job? = null
    private var reporting: Job? = null
    private var seeking: Job? = null
    private var gathering = false
    private var who: String? = null
    private var online = true

    init { film.ear = this; lists.home.then = ::noteProfile }

    // ---- Seiten ----

    /** Die Seite wird (wieder) sichtbar: Eine noch gültige GPS-Sperre gilt auch nach Schliessen und Öffnen. */
    fun shown() { lock.reopened(); top(if (lock.locked) Page.LOCKED else Page.START) }

    private fun top(to: Page = Page.START) { trail.clear(); page = to; refresh() }
    /** Zur Fehlerseite führt kein Zurück: Ihr Text gilt nur einmal. */
    private fun go(to: Page) { if (page == to) return; if (page == Page.TROUBLE) trail.clear() else trail.addLast(page); page = to }
    fun home() { if (page != Page.LOCKED && !running) top() }
    fun back() {
        if (page == Page.LOCKED) return
        if (running) return quit()
        leave()
    }
    private fun leave() { page = trail.removeLastOrNull() ?: Page.START; refresh() }
    /** Holt neu, was zu sehen ist; erst wenn die letzte Stelle drüben ist, sonst stünde unter Weiterschauen die alte. */
    private fun refresh() {
        val here = page
        scope.launch {
            closing?.let { withTimeoutOrNull(CLOSE_MS) { it.join() } }
            if (page != here || link.host == null) return@launch
            when (here) {
                Page.START, Page.WHO -> lists.home()
                Page.ROWS -> lists.rows.refresh()
                Page.MOVIE -> lists.movie.refresh()
                Page.SERIES -> lists.series.refresh()
                Page.LIVE -> lists.channels()
                else -> Unit
            }
        }
    }
    /** Solange die Haupt-App noch lädt oder das Netz fehlt, sieht die Startseite von selbst wieder nach. */
    fun lookAgain() { if (page == Page.START && link.host != null && lists.home.value.let { it == null || it.phase != Phase.READY || !it.online }) lists.home() }

    private val browsing get() = page != Page.LOCKED && !running && link.host != null
    fun open(area: Area) { if (!browsing) return; go(Page.ROWS); lists.rows(area) }
    fun openLive() { if (!browsing) return; go(Page.LIVE); lists.channels() }
    fun openWho() { if (!browsing) return; go(Page.WHO); lists.home() }
    fun open(item: Item) { if (browsing) if (item.key.startsWith("movie:")) { go(Page.MOVIE); lists.movie(item.key.number) } else { val phone = page == Page.ROWS && lists.area == Area.PHONE; go(Page.SERIES); lists.open(item.key.number, phone) } }
    /** Nur hinein in ein Kinderprofil; hinaus geht es am Handy. */
    fun child(id: String) { if (browsing) { lists.home.load(keep = true, repeat = false) { child(id) } } }

    /** Hat das Profil gewechselt, gehört nichts mehr von dem, was dasteht, hierher. */
    private fun noteProfile(home: Home) {
        if (home.phase != Phase.READY) return
        val other = who != null && who != home.who.id; who = home.who.id
        // Ohne Netz zeigt die Seite einer Serie nur, was auf dem Handy liegt.
        if (online != home.online) { online = home.online; if (page == Page.SERIES && !other) lists.series.refresh() }
        if (other) { lists.forget(); if (page == Page.LOCKED || page == Page.TROUBLE || running) trail.clear() else top() }
    }

    override fun changed() { if (link.host == null) return; if (page != Page.START && page != Page.WHO) refresh(); lists.home() }
    override fun tied() {
        if (link.host != null) { lists.home(); return }
        interrupt("MeinPlayer auf dem Handy ist weg")
        if (page != Page.LOCKED) top()
        lists.home.clear(); lists.forget()
    }

    /** Trennt sich das Auto, kann Android die Seite aufs Handy schieben. Dort sperrt Android Auto nicht, also läuft dort auch kein Film. */
    fun placed(onCarDisplay: Boolean) {
        if (inCar == onCarDisplay) return
        inCar = onCarDisplay
        store.log(if (inCar) "Seite liegt jetzt auf der Anzeige im Auto" else "Seite liegt auf dem Handy, hier läuft kein Film")
    }

    // ---- Starten, nur nach einem Tipp ----

    fun start(item: Item) = start(Wish(item.key), item.title, item.line)
    fun start(item: app.meinplayer.draht.Film, fromBeginning: Boolean) = start(Wish(item.item.key, at = if (fromBeginning) 0 else null), item.item.title)
    fun start(series: Item, episode: Episode) = start(Wish(episode.key, series.key.number), series.title, episode.title)
    fun start(channel: Channel) = tune(channel)
    fun next() { val p = play ?: done ?: return; val e = p.after ?: return; start(Wish(e.key, p.series), p.title, e.title) }

    private fun start(what: Wish, title: String, line: String? = null, wait: Long = 0) {
        if (lock.locked || !inCar || !front || page == Page.LOCKED || link.host == null) return
        release()
        wish = what; this.title = title; this.line = line; live = what.key.startsWith("live:")
        if (!live) { show = null; later = null }
        trouble = null; done = null; notice = null; parked = false; at = what.at ?: 0; duration = 0
        when (page) { Page.FILM -> Unit; Page.TROUBLE, Page.DONE -> page = Page.FILM; else -> go(Page.FILM) }
        begin(wait)
    }

    private fun begin(wait: Long) {
        val mine = ++run; gathering = wait > 0
        val before = closing
        scope.launch {
            if (wait > 0) delay(wait)
            if (mine != run) return@launch
            gathering = false
            before?.let { withTimeoutOrNull(CLOSE_MS) { it.join() } }
            if (mine == run) ask(mine)
        }
    }

    private fun ask(mine: Int) {
        val host = link.host ?: return; val what = wish
        val job = scope.launch {
            val answer = call { host.start(what) }
            if (mine != run) { answer?.play?.let { p -> call { host.stop(p.ticket, p.at, 0) } }; return@launch }
            asking = null
            val p = answer?.play ?: return@launch refused(if (answer == null) UNREACHABLE else answer.no ?: No())
            store.log((if (p.live) "Sender" else if (p.series != 0) "Folge" else "Film") + " gestartet" + (if (p.live) "" else " bei ${clockText(p.at)}") + if (p.phone) ", vom Handy" else ", gestreamt")
            take(p, host); tick(host)
        }
        if (job.isActive) asking = job
    }

    private fun take(p: Play, host: Host) {
        play = p; title = p.title; line = p.line; live = p.live; notice = p.notice; mending = false
        if (p.live) { show = p.now; later = p.next }
        at = p.at
        film.open(p, host)
    }

    /** @return null, wenn die Haupt-App nicht antworten konnte */
    private suspend fun <T> call(what: () -> T): T? = withContext(io) { try { what() } catch (_: RemoteException) { null } catch (_: SecurityException) { null } }

    // ---- Während es läuft ----

    fun toggle() {
        if (!running || lock.locked || !front) return
        if (parked) { store.log("Weiter von dir"); parked = false; notice = null; return begin(0) }
        if (play == null || mending) { store.log("Pause von dir"); return park() }
        if (film.playing) { store.log("Pause von dir"); film.pause(); paused() } else { store.log("Weiter von dir"); film.play() }
    }

    /** Einen Sender gibt es nicht auf Vorrat: Dort heisst Pause, die Verbindung gleich abzugeben. */
    override fun paused() { if (running && live && play != null) park() }

    private fun park() { val p = place(); wish = again(p); release(); at = p; notice = null; parked = true }
    /** Dasselbe nochmals, an dieser Stelle. */
    private fun again(at: Long) = play?.let { Wish(it.key, it.series, if (it.live) null else at) } ?: wish.copy(anyway = false)

    private fun place() = if (live) 0 else if (seeking != null || play == null || mending) at else film.positionMs

    fun skip(ms: Long) = seek(at + ms)
    /** Mehrere Tipps ergeben einen Sprung: Jeder kostet beim Anbieter eine neue Verbindung. */
    fun seek(to: Long) {
        if (!running || !canSeek) return
        // Höchstens bis kurz vor den Schluss, wie am Handy: Sonst wäre der Film zu Ende und gälte als gesehen.
        at = to.coerceIn(0, maxOf(at, duration - TAIL_MS)); seeking?.cancel()
        seeking = scope.launch { delay(GATHER_MS); seeking = null; film.seekTo(at) }
    }

    /** Der nächste Sender in der Liste, aus der man kam. Der alte endet sofort, der neue beginnt, sobald das Tippen aufhört. */
    fun zap(step: Int) {
        if (!running || !live) return
        val all = lists.channels.value ?: return; if (all.channels.isEmpty()) return
        val i = all.channels.indexOfFirst { it.key == wish.key }
        if (all.more && i + step >= all.channels.size - 5) lists.moreChannels()
        tune(all.channels[(i + step).mod(all.channels.size)], if (gathering) GATHER_MS else FIRST_MS)
    }
    val canZap get() = live && (lists.channels.value?.channels?.size ?: 0) > 1

    private fun tune(c: Channel, wait: Long = 0) { start(Wish(c.key), c.name, wait = wait); if (running) { show = c.now; later = c.next } }

    fun changeFit() { fill = !fill; store.fill = fill; store.log(if (fill) "Bildgrösse: ausfüllen" else "Bildgrösse: einpassen") }

    private fun tick(host: Host) {
        ticking?.cancel()
        ticking = scope.launch {
            var n = 0; var still = 0; var stuck = 0; var told = 0
            while (true) {
                delay(TICK_MS); n++
                if (seeking == null && !mending) { at = place(); if (film.durationMs > 0) duration = film.durationMs }
                told = if (notice == null || mending) 0 else told + 1
                if (told * TICK_MS >= 5_000) notice = null
                if (n % (Draht.REPORT_MS / TICK_MS).toInt() == 0) report(host)
                still = if (film.playing || mending) 0 else still + 1
                if (still * TICK_MS >= Draht.PAUSE_MS) { store.log("Lange Pause, Verbindung abgegeben"); park(); return@launch }
                stuck = if (film.playing && film.loading && !mending) stuck + 1 else 0
                if (stuck * TICK_MS >= Draht.SILENCE_MS) { stuck = 0; hitch(Hitch.STUCK) }
            }
        }
    }

    private fun report(host: Host) {
        val p = play ?: return; if (reporting?.isActive == true) return
        val state = if (mending || film.playing && film.loading) State.LOADING else if (film.playing) State.PLAYING else State.PAUSED; val at = place(); val of = if (live) 0 else duration
        reporting = scope.launch {
            val go = call { host.report(p.ticket, at, of, state) } ?: return@launch
            if (play?.ticket != p.ticket) return@launch
            go.no?.let { return@launch ended(p.ticket, it) }
            if (p.live) { show = go.now; later = go.next }
        }
    }

    /** Der Player kommt nicht weiter. Die Haupt-App weiss warum und sucht einen anderen Weg, solange noch Hoffnung ist. */
    override fun hitch(hitch: Hitch) {
        val p = play ?: return; if (mending || !running) return
        val host = link.host ?: return interrupt("MeinPlayer auf dem Handy ist weg")
        // Reisst es in der Pause ab, wartet es auf den Tipp: Ein neuer Weg liefe sonst von selbst los.
        if (!film.playing) return park()
        val from = place(); val mine = run
        seeking?.cancel(); seeking = null
        mending = true; at = from; film.close()
        store.log("Neuer Versuch bei ${clockText(from)} (${hitch.words})")
        scope.launch {
            while (true) {
                val answer = call { host.again(p.ticket, from, hitch) }
                if (mine != run) return@launch
                val no = answer?.no
                if (no?.soon == true) { notice = no.text; delay(1_000); if (mine != run) return@launch; continue }
                answer?.play?.let { return@launch take(it, host) }
                return@launch refused(if (answer == null) UNREACHABLE else no ?: No())
            }
        }
    }

    override fun ended() {
        val p = play ?: return; if (!running || mending) return
        if (p.live) return hitch(Hitch.ENDED)
        release(finished = true); store.log("Zu Ende gesehen"); done = p; page = Page.DONE
    }

    /** Schluss von drüben. Ein altes Ticket geht niemanden mehr etwas an. */
    override fun ended(ticket: String, no: No) { if (play?.ticket == ticket) refused(no) }

    private fun refused(no: No) {
        val key = play?.live; val p = place(); wish = again(p); release()
        if (key == false) at = p
        if (!running) return
        if (no.why == Why.STOPPED) return leave()
        store.log("Geht nicht: ${no.why.words}"); trouble = no; page = Page.TROUBLE
    }

    /** Nach einem Nein, nur auf einen Tipp. */
    fun repeat(anyway: Boolean = false) { if (page == Page.TROUBLE) start(wish.copy(anyway = anyway && trouble?.anyway == true), title, line) }

    // ---- Aufhören ----

    fun quit() { if (!running) return; stopHere("Von dir beendet"); leave() }

    /** Hält sofort an und merkt sich die Stelle; weiter geht es nur mit einem neuen Tipp auf der Startseite. */
    fun interrupt(reason: String) { if (running) { stopHere(reason); top() } }

    private fun stopHere(reason: String) {
        val p = place(); val lost = film.dropped; release()
        store.log("Angehalten" + (if (live) "" else " bei ${clockText(p)}") + ": $reason" + if (lost > 0) " (verlorene Bilder: $lost)" else "")
    }

    fun speed(kmh: Float) {
        lock.speed(kmh)
        if (!lock.locked || page == Page.LOCKED) return
        val was = running
        if (was) release()
        top(Page.LOCKED)
        store.log("GPS-Sperre: Das Auto rollt" + if (was) ", angehalten" else "")
    }

    fun unlock() {
        if (page != Page.LOCKED || !lock.release()) return
        top()
        store.log("GPS-Sperre von dir aufgehoben, das Auto steht")
    }

    /** Bild und Ton sofort weg, danach die Stelle hinüber. Wartet drüben noch ein Start, endet auch der. */
    private fun release(finished: Boolean = false) {
        val p = play; val place = place(); val of = if (live) 0 else duration; val open = asking?.takeIf { it.isActive }
        run++; film.close(); ticking?.cancel(); reporting = null; seeking?.cancel(); seeking = null; asking = null; mending = false; gathering = false; play = null
        val host = link.host ?: return
        if (p == null && open == null) return
        val before = closing
        closing = scope.launch {
            before?.let { withTimeoutOrNull(CLOSE_MS) { it.join() } }
            call { host.stop(p?.ticket, place, of, finished) }
            open?.let { withTimeoutOrNull(CLOSE_MS) { it.join() } }
        }
    }

    companion object {
        private const val TICK_MS = 500L; private const val CLOSE_MS = 3_000L
        private const val FIRST_MS = 180L; private const val GATHER_MS = 400L
        private const val TAIL_MS = 10_000L
        val UNREACHABLE = No(Why.LOADING, Tie.RESTARTING.text)
    }
}

/** Fürs Protokoll, das jemand am Handy liest. */
private val Hitch.words get() = when (this) { Hitch.LOST -> "Verbindung weg"; Hitch.FORMAT -> "nicht abspielbar"; Hitch.ENDED -> "Sender hörte auf"; Hitch.STUCK -> "es kam nichts mehr" }
private val Why.words get() = when (this) {
    Why.OTHER -> "unbekannter Grund"; Why.LOADING -> "MeinPlayer ist noch nicht bereit"; Why.LOGGED_OUT -> "abgemeldet"; Why.NOT_ALLOWED -> "hier nicht freigegeben"; Why.BEDTIME -> "Sendeschluss"
    Why.CASTING -> "das Handy überträgt gerade"; Why.BUSY -> "der Zugang ist belegt"; Why.EXPIRED -> "das Abo ist abgelaufen"; Why.GONE -> "gibt es nicht mehr"; Why.NO_NET -> "kein Internet"
    Why.SERVER -> "der Anbieter antwortet nicht"; Why.FORMAT -> "nicht abspielbar"; Why.STOPPED -> "schon beendet"; Why.PHONE -> "am Handy läuft etwas anderes"; Why.PROFILE -> "das Profil hat gewechselt"
}

fun clockText(ms: Long) = if (ms >= 3_600_000) "%d:%02d:%02d".format(ms / 3_600_000, ms / 60_000 % 60, ms / 1_000 % 60) else "%d:%02d".format(ms / 60_000, ms / 1_000 % 60)
