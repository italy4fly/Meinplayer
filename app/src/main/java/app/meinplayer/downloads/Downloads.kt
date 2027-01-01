package app.meinplayer.downloads

import app.meinplayer.core.Catalog
import app.meinplayer.core.Downloader
import app.meinplayer.core.Episode
import app.meinplayer.core.Fetched
import app.meinplayer.core.HomeLink
import app.meinplayer.core.Movie
import app.meinplayer.core.Names
import app.meinplayer.core.Restart
import app.meinplayer.core.Series
import app.meinplayer.core.Snag
import app.meinplayer.core.Way
import app.meinplayer.core.XtreamException
import app.meinplayer.core.replace
import app.meinplayer.data.Elsewhere
import app.meinplayer.data.Keys
import app.meinplayer.data.Repository
import app.meinplayer.data.SessionState
import app.meinplayer.data.UserStore
import app.meinplayer.data.guarded
import app.meinplayer.playback.Offline
import app.meinplayer.playback.PlayState
import app.meinplayer.playback.Playable
import app.meinplayer.playback.PlaybackController
import app.meinplayer.playback.Status
import app.meinplayer.sinceBoot
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.util.Locale
import java.util.UUID
import java.util.concurrent.TimeUnit

/**
 * Filme und Folgen für unterwegs: eine Liste, die der Reihe nach geladen wird, immer nur einer aufs Mal.
 * Ein Download belegt beim Anbieter denselben einen Platz wie ein Stream. Darum macht er jedem Platz, der schauen will: hier sofort, bei anderen Geräten, sobald es sich herausfinden lässt.
 * Ausser dem Laden selbst läuft alles auf dem Hauptfaden.
 * @param folder wo die Videos liegen; null, solange der Speicher nicht da ist
 */
class Downloads(
    private val dir: File, private val folder: () -> File?, private val repository: Repository, private val user: UserStore, http: OkHttpClient, private val pictures: OkHttpClient, private val scope: CoroutineScope,
    val net: StateFlow<Net>, private val clock: () -> Long = ::sinceBoot, loader: (OkHttpClient) -> Downloader = { Downloader(it) },
) : Offline {
    private val shelf = Shelf(dir)
    private val _book = MutableStateFlow(shelf.read())
    val book: StateFlow<Book> = _book.asStateFlow()
    // Eigene Verbindungen: Ein hängender Server soll weder Bild noch Listen aufhalten.
    private val loader = loader(http.newBuilder().readTimeout(40, TimeUnit.SECONDS).dispatcher(okhttp3.Dispatcher()).connectionPool(okhttp3.ConnectionPool(0, 1, TimeUnit.SECONDS)).build())

    enum class State { WAITING, RUNNING, PAUSED, DONE, FAILED }
    /** @param why worauf gewartet wird oder warum es nicht ging, fertig zum Anzeigen */
    data class Entry(val item: Download, val state: State, val have: Long, val total: Long?, val why: String?) {
        val fraction: Float get() = if (state == State.DONE) 1f else total?.takeIf { it > 0 }?.let { (have.toFloat() / it).coerceIn(0f, 1f) } ?: 0f
    }

    /** Was sich laufend ändert und darum nicht auf den Speicher gehört. */
    private data class Live(val running: String? = null, val have: Map<String, Long> = emptyMap(), val hold: Hold? = null, val late: Map<String, Hold> = emptyMap())
    private val live = MutableStateFlow(Live())
    private val _need = MutableStateFlow(if (_book.value.items.any { it.stage == Stage.OPEN && !it.gone }) Need.WORK else Need.NONE)
    /** Ob und wie dringend die App dafür wach bleiben soll. */
    val need: StateFlow<Need> = _need.asStateFlow()

    /** Eben gelöscht und noch zurückzuholen. @param owner nur dieses Profil bekommt es zu sehen */
    data class Bin(val ids: Set<String>, val title: String, val owner: String)
    private val _bin = MutableStateFlow<Bin?>(null)
    val bin: StateFlow<Bin?> = _bin.asStateFlow()

    /** Alles, ohne Rücksicht auf das Profil. Nur für das, was die App selbst wissen muss. */
    internal val all: StateFlow<List<Entry>> = combine(_book, live, _bin, ::entries).stateIn(scope, SharingStarted.Eagerly, entries(_book.value, live.value, null))

    /** Das Urteil je Titel gilt, bis sich etwas daran ändert: Der Fortschritt kommt zweimal pro Sekunde, und der Katalog ist gross. */
    private data class Asked(val item: Download, val access: Any, val catalog: Catalog?)
    private val verdicts = java.util.concurrent.ConcurrentHashMap<String, Pair<Asked, Boolean>>()
    // Muss über der Liste stehen: Die rechnet sofort auf einem anderen Faden los. Käme es erst danach, bräche sie manchmal ab und bliebe leer.

    /** Was das aktive Profil hat. Ändern Eltern die Freigaben oder jemand das Profil, ist es sofort weg. */
    val list: StateFlow<List<Entry>> = combine(all, user.family.map { it.active }.distinctUntilChanged { a, b -> a.id == b.id && a.child == b.child && a.access == b.access && a.data.settings.hideAdult == b.data.settings.hideAdult }, repository.catalog) { all, p, c ->
        p.id to all.filter { known(it.item, p, c) }
    }.flowOn(Dispatchers.Default).combine(user.family.map { it.active.id }.distinctUntilChanged()) { (of, list), now -> if (of == now) list else emptyList() }.stateIn(scope, SharingStarted.Eagerly, emptyList())

    private fun known(d: Download, p: app.meinplayer.data.Profile, c: Catalog?): Boolean {
        val asked = Asked(d, listOf(p.id, p.child, p.access, p.data.settings.hideAdult), c)
        verdicts[d.id]?.let { (a, v) -> if (a.item == d && a.access == asked.access && a.catalog === c) return v }
        return allowed(d, p, c).also { verdicts[d.id] = asked to it }
    }

    private fun entries(b: Book, l: Live, bin: Bin?) = b.items.filter { !it.gone && bin?.ids?.contains(it.id) != true }.map { d ->
        val have = l.have[d.id] ?: 0
        when (d.stage) {
            Stage.DONE -> Entry(d, State.DONE, d.total ?: 0, d.total, null)
            Stage.FAILED -> Entry(d, State.FAILED, have, d.total, d.reason)
            Stage.PAUSED -> Entry(d, State.PAUSED, have, d.total, "Angehalten")
            Stage.OPEN -> if (l.running == d.id) Entry(d, State.RUNNING, have, d.total, d.note)
                // Eine Pause mit Grund ist etwas anderes, als einfach noch nicht an der Reihe zu sein.
                else (l.hold ?: l.late[d.id]).let { h -> Entry(d, if (h != null) State.PAUSED else State.WAITING, have, d.total, h?.words) }
        }
    }

    // ---- Wer sonst noch schaut ----

    private var player: PlaybackController? = null
    private var others: suspend () -> List<Elsewhere> = { emptyList() }
    /** Während geladen wird, sollen andere Geräte danach fragen können, auch wenn die App nicht zu sehen ist. */
    private var listen: (Boolean) -> Unit = { }
    /** Bleibt die App gerade wach? Sonst friert Android sie mitten im Laden ein, die Verbindung hängt, und der Zugang wäre für alle anderen belegt. */
    var awake: () -> Boolean = { true }
    private var watching = false
    /** Bis dahin zählt der Anbieter den eben beendeten eigenen Stream vielleicht noch. */
    private var quietUntil = 0L
    /** Alles ruht bis dahin, und warum. */
    private var rest: Pair<Hold, Long>? = null
    private var busyTries = 0
    /** Über diesen Zugang wird gerade geladen; null, wenn keine Verbindung offen ist. */
    var line: String? = null
        private set
    private var lastLine: String? = null
    private var closedAt = -GHOST

    fun follow(player: PlaybackController, others: suspend () -> List<Elsewhere>, listen: (Boolean) -> Unit) {
        this.player = player; this.others = others; this.listen = listen
        player.offline = this
        player.state.map { busy(it) to it.item?.key }.distinctUntilChanged().onEach { poke() }.launchIn(scope)
        player.expanded.onEach { poke() }.launchIn(scope)
        player.guest.onEach { poke() }.launchIn(scope)
    }

    /** Belegt der Player den Zugang? Auch wer vor der Meldung „belegt“ sitzt, will gerade schauen und nicht laden. */
    private fun busy(s: PlayState? = player?.state?.value) = player?.let { it.streaming || s?.status == Status.ERROR && !it.fromFile && it.expanded.value } == true
    /** Schaut das gerade jemand? Auch über eine andere Fassung desselben Titels: Die spielt dieselbe Datei. */
    private fun using(d: Download) = player?.let { p -> listOfNotNull(p.state.value.item, p.guest.value?.item) }.orEmpty().any { it.key == d.key || d.matches(it) }

    override val waiting get() = need.value != Need.NONE
    override val freeNet get() = net.value.let { it.online && !it.metered }

    override fun giveWay(): String? {
        val counted = line ?: lastLine?.takeIf { clock() - closedAt < GHOST }
        quietUntil = clock() + QUIET
        // Nicht auf die Schleife warten: Jeder Augenblick zählt, bis der Anbieter den Platz wieder frei gibt.
        cut()
        poke()
        return counted
    }

    /** Ein anderes Gerät braucht den Zugang, den der Download belegt. */
    fun cede() = pauseFor(Hold.ELSEWHERE, CEDED)

    private fun pauseFor(why: Hold, ms: Long) { rest = why to clock() + ms; cut(); poke() }
    private fun cut() { job?.cancel(); closed() }
    private fun closed() { if (line != null) { lastLine = line; line = null; closedAt = clock() } }

    // ---- Bestellen und ändern ----

    enum class Answer { DONE, ALREADY, PARENTS, UNSUPPORTED }

    /** Was auf dem Gerät eines Kindes liegt, bestimmen die Eltern, ausser sie haben ihm das Laden erlaubt. */
    val needsParent get() = locked(false) && !_book.value.kids
    /** @param parent die PIN wurde eben eingegeben */
    private fun locked(parent: Boolean) = user.active.child && !parent

    fun add(movie: Movie, parent: Boolean = false): Answer = order(listOf(Download(newId(), movie.extension, movie.copy(poster = null))), parent) { it.movieCategories.filter { c -> c.id in movie.categoryIds } }

    /** @param all alle Folgen der Serie */
    fun add(series: Series, episodes: List<Episode>, all: List<Episode>, parent: Boolean = false): Answer {
        val answer = order(episodes.map { Download(newId(), it.extension, series = series.copy(poster = null), episode = it.copy(image = null)) }, parent) { it.seriesCategories.filter { c -> c.id in series.categoryIds } }
        if (answer == Answer.DONE) remember(series.id, all)
        return answer
    }

    /** Die nächsten Folgen, die weder gesehen noch schon da sind. */
    fun coming(series: Series, all: List<Episode>, count: Int = 3): List<Episode> {
        val seen = user.data.value.progress
        val at = all.indexOfLast { seen[Keys.episode(it.id)]?.finished == true }
        // Eine angefangene Folge kommt zuerst dran.
        val from = all.withIndex().filter { (i, e) -> i > at && seen[Keys.episode(e.id)] != null }.minOfOrNull { it.index } ?: (at + 1)
        return all.drop(from).filter { e -> _book.value.items.none { !it.gone && _bin.value?.ids?.contains(it.id) != true && it.matches(Playable.Show(series, e, all)) } }.take(count)
    }

    private fun order(wanted: List<Download>, parent: Boolean, categories: (Catalog) -> List<app.meinplayer.core.Category>): Answer {
        if (needsParent && !parent) return Answer.PARENTS
        // Wer gleich nach dem Löschen wieder bestellt, will es einfach zurück.
        val back = _bin.value?.ids.orEmpty().filterTo(HashSet()) { id -> item(id)?.let { d -> wanted.any { d.matches(bare(it)) } } == true }
        if (back.isNotEmpty()) { _bin.update { b -> b?.copy(ids = b.ids - back)?.takeIf { it.ids.isNotEmpty() } }; poke() }
        val catalog = repository.catalog.value
        val home = home(repository.logins.firstOrNull()?.credentials?.server)
        val new = wanted.filter { w -> _book.value.items.none { !it.gone && it.matches(bare(w)) } }
        // Was es noch gibt, aber nicht klappte, versucht es nochmals.
        val failed = _book.value.items.filter { d -> !d.gone && d.stage == Stage.FAILED && wanted.any { d.matches(bare(it)) } }
        failed.forEach { retry(it.id) }
        if (new.isEmpty()) return if (failed.isEmpty() && back.isEmpty()) Answer.ALREADY else Answer.DONE
        // Eine Abspielliste ist kein Film, sondern besteht aus Tausenden Stücken.
        val good = new.filter { it.extension.lowercase(Locale.ROOT).let { e -> e.length in 1..5 && e.all(Char::isLetterOrDigit) && e !in setOf("m3u8", "m3u", "mpd") } }
        if (good.isEmpty()) return Answer.UNSUPPORTED
        val now = System.currentTimeMillis()
        change { b -> b.copy(items = b.items + good.mapIndexed { i, d -> d.copy(categories = catalog?.let(categories).orEmpty(), home = home, addedAt = now + i) }) }
        return Answer.DONE
    }

    private fun newId() = "d" + UUID.randomUUID().toString().take(12)
    private fun home(server: String?) = server?.toHttpUrlOrNull()?.host?.let { HomeLink.digest(it.toByteArray()).take(10) }.orEmpty()
    private fun bare(d: Download): Playable = d.movie?.let { Playable.Film(it) } ?: Playable.Show(d.series!!, d.episode!!, listOf(d.episode))

    fun pause(id: String) { edit(id) { if (it.stage == Stage.OPEN) it.copy(stage = Stage.PAUSED) else it }; if (live.value.running == id) cut(); poke() }
    fun resume(id: String) { late -= id; edit(id) { if (it.stage == Stage.PAUSED) it.copy(stage = Stage.OPEN) else it }; again() }
    fun pauseAll() { cut(); change { b -> b.copy(items = b.items.map { if (it.stage == Stage.OPEN) it.copy(stage = Stage.PAUSED) else it }) }; poke() }
    fun resumeAll() { change { b -> b.copy(items = b.items.map { if (it.stage == Stage.PAUSED) it.copy(stage = Stage.OPEN) else it }) }; again() }
    /** Nochmals versuchen, was nicht geklappt hat. */
    fun retry(id: String) {
        val d = item(id)?.takeIf { it.stage == Stage.FAILED } ?: return
        val fresh = d.reason in FROM_ZERO
        late -= id; tries -= id
        // Zuerst wegräumen: Sonst verschwände dem neuen Versuch die Datei, in die er gerade schreibt.
        fun go() { edit(id) { if (it.stage == Stage.FAILED) it.copy(stage = Stage.OPEN, reason = null, note = null) else it }; again() }
        if (fresh) scope.launch { withContext(Dispatchers.IO) { part(d)?.let(loader::discard) }; go() } else go()
    }
    /** Als Nächstes. */
    fun first(id: String) { change { b -> b.copy(items = b.items.sortedBy { it.id != id }) }; if (live.value.running != id) cut(); poke() }

    /** Läuft es gerade, verschwindet es aus der Liste, und die Datei geht, sobald der Player sie loslässt. */
    fun remove(id: String, parent: Boolean = false): Answer {
        if (locked(parent)) return Answer.PARENTS
        edit(id) { it.copy(gone = true) }
        if (live.value.running == id) cut()
        poke()
        return Answer.DONE
    }

    private var emptying: Job? = null

    /** Wie [remove], aber noch eine Weile rückgängig zu machen. Beendet jemand inzwischen die App, bleibt es lieber da. */
    fun discard(ids: Collection<String>, title: String, parent: Boolean = false, undoMs: Long = 8_000): Answer {
        if (locked(parent)) return Answer.PARENTS
        empty()
        _bin.value = Bin(ids.toSet(), title, user.active.id)
        if (live.value.running in ids) cut()
        poke()
        emptying = scope.launch { delay(undoMs); empty() }
        return Answer.DONE
    }
    fun undo() { emptying?.cancel(); _bin.value = null; poke() }
    private fun empty() {
        emptying?.cancel()
        val ids = _bin.value?.ids ?: return
        // In dieser Reihenfolge: Sonst stünde es für einen Augenblick wieder da.
        change { b -> b.copy(items = b.items.map { if (it.id in ids) it.copy(gone = true) else it }) }
        _bin.value = null
        poke()
    }

    /** Was auf dem Gerät frei ist, und wie viel davon ein neuer Download nehmen dürfte. Der Rest gehört Android und dem, was schon wartet. */
    internal var space: (File) -> Long = { it.usableSpace }
    data class Room(val free: Long, val usable: Long)
    fun room(): Room? = folder()?.let { f ->
        val free = space(f)
        Room(free, free - RESERVE - all.value.filter { it.state != State.DONE && it.state != State.FAILED }.sumOf { ((it.total ?: 0) - it.have).coerceAtLeast(0) })
    }

    fun kids(on: Boolean) = change { it.copy(kids = on) }
    fun wifiOnly(on: Boolean) { change { it.copy(wifiOnly = on) }; poke() }
    fun tidy(on: Boolean) { change { it.copy(tidy = on) }; poke() }

    /** Jemand hat die App geöffnet oder Android sie geweckt: Vielleicht geht es inzwischen. */
    fun again() { if (rest?.first != Hold.ELSEWHERE) rest = null; late.clear(); poke() }

    private fun item(id: String) = _book.value.items.firstOrNull { it.id == id }
    private fun edit(id: String, how: (Download) -> Download) = change { b -> b.copy(items = b.items.map { if (it.id == id) how(it) else it }) }
    private fun change(how: (Book) -> Book) {
        val old = _book.value
        _book.value = how(old)
        if (_book.value != old) { scope.launch(Dispatchers.IO) { save() }; poke() }
    }
    /** Liest den Stand erst, wenn er an der Reihe ist: Ein langsamer älterer darf keinen neueren überschreiben. */
    private fun save() = synchronized(shelf) { shelf.write(_book.value) }

    private fun remember(series: Int, all: List<Episode>) { if (all.isNotEmpty()) change { b -> b.copy(shows = b.shows + (series to all.map { it.copy(plot = null, image = null) })) } }

    // ---- Dateien ----

    private fun file(d: Download) = folder()?.let { File(it, "${d.id}.${d.extension.lowercase(Locale.ROOT)}") }
    private fun part(d: Download) = folder()?.let { File(it, "${d.id}.part") }
    fun poster(d: Download): File? = shelf.poster(d.id).takeIf { d.poster }
    fun scene(d: Download): File? = shelf.scene(d.id).takeIf { d.scene }

    private fun find(item: Playable) = _book.value.items.filter { it.stage == Stage.DONE && !it.gone && it.matches(item) }.minByOrNull { it.key != item.key }
    override fun file(item: Playable): File? = find(item)?.let(::file)?.takeIf { it.exists() }

    override fun blocked(item: Playable): String? {
        val p = user.active
        if (!p.child) return null
        return if (find(item)?.let { known(it, p, repository.catalog.value) } == true) null else "Das ist hier nicht freigegeben. Frag Mama oder Papa."
    }

    /** Die Angaben zu einem Film, der nicht offen ist: nur für die Wahl der Qualität. */
    fun details(id: Int) = repository.knownMovie(id)
    suspend fun fetchDetails(id: Int) = repository.movieDetails(id)

    /** Zum Abspielen, mit den Bildern vom Gerät. Null, wenn es nicht (mehr) da ist. */
    fun playable(id: String): Playable? {
        val d = item(id)?.takeIf { it.stage == Stage.DONE && !it.gone } ?: return null
        val art = poster(d)?.let { android.net.Uri.fromFile(it).toString() }
        d.movie?.let { return Playable.Film(it.copy(poster = art)) }
        val own = _book.value.items.filter { it.stage == Stage.DONE && !it.gone && it.series?.id == d.series!!.id }.mapNotNull { it.episode }.sortedWith(compareBy({ it.season }, { it.number }))
        // Ohne vollständige Liste gilt, was da ist.
        val all = _book.value.shows[d.series!!.id]?.takeIf { l -> l.any { it.id == d.episode!!.id } } ?: own
        return Playable.Show(d.series.copy(poster = art), d.episode!!, all)
    }

    // ---- Der Reihe nach ----

    private val wake = Channel<Unit>(Channel.CONFLATED)
    private var job: Job? = null
    /** Diese hier warten einzeln: bis wann und warum. */
    private val late = HashMap<String, Pair<Hold, Long>>()
    private val tries = HashMap<String, Int>()
    private val asked = HashSet<String>()

    internal fun poke() { wake.trySend(Unit) }

    init {
        scope.launch {
            withContext(Dispatchers.IO) { measure(); sweepFolder() }
            merge(net.map { }, repository.session.map { }, repository.catalog.map { }, user.family.map { f -> f.profiles.map { it.data.progress } }.distinctUntilChanged().map { }, repository.states.map { s -> s.mapValues { it.value.dead } }.distinctUntilChanged().map { }).onEach { poke() }.launchIn(scope)
            repository.catalog.onEach { c -> if (c != null) guarded { refit(c) } }.launchIn(scope)
            while (true) {
                guarded { step() }
                withTimeoutOrNull(nextIn()) { wake.receive() }
            }
        }
    }

    /** Wie viel von jedem schon da ist, steht nur in den Dateien selbst. */
    private fun measure() { val have = _book.value.items.filter { it.stage != Stage.DONE }.associate { it.id to (part(it)?.length() ?: 0) }; live.update { it.copy(have = have + it.have) } }

    /** Videos, zu denen es nichts mehr gibt, belegen nur Platz. */
    private fun sweepFolder() { val ids = _book.value.items.mapTo(HashSet()) { it.id }; folder()?.listFiles().orEmpty().forEach { if (it.name.substringBefore('.') !in ids) it.delete() } }

    private suspend fun step() {
        val busy = busy()
        if (watching && !busy) quietUntil = clock() + QUIET
        watching = busy
        tidyUp()
        // Verlängert oder neu angemeldet: gleich weiter.
        if (rest?.first == Hold.EXPIRED && repository.logins.any { repository.states.value[it.id]?.dead != true }) rest = null
        val hold = hold()
        val now = live.value.running
        val bin = _bin.value?.ids.orEmpty()
        if (now != null && (hold != null || now in bin || item(now).let { it == null || it.gone || it.stage != Stage.OPEN })) cut()
        val t = clock()
        late.values.removeAll { it.second <= t }
        val open = _book.value.items.filter { it.stage == Stage.OPEN && !it.gone && it.id !in bin }
        // Erst wenn der vorige wirklich aufgehört hat: Zwei Verbindungen gibt es nie.
        if (job?.isCompleted != false && hold == null) open.firstOrNull { it.id !in late }?.let(::start)
        val running = job?.takeIf { it.isActive } != null
        live.update { it.copy(hold = hold, late = late.mapValues { l -> l.value.first }) }
        _need.value = when {
            open.isEmpty() -> Need.NONE
            running -> Need.WORK
            hold != null -> hold.need
            else -> open.map { late[it.id]?.first?.need ?: Need.WORK }.min()
        }
        listen(running)
        if (!running) complete(online = net.value.online && awake() && hold != Hold.LOGIN && hold != Hold.EXPIRED)
    }

    private fun nextIn(): Long = (listOfNotNull(rest?.second, quietUntil.takeIf { it > clock() }) + late.values.map { it.second }).minOrNull()?.let { (it - clock()).coerceIn(50, IDLE) } ?: IDLE

    /** Was gerade alle aufhält; null = es kann losgehen. */
    private fun hold(): Hold? {
        val n = net.value; val b = _book.value
        return when {
            busy() || clock() < quietUntil -> Hold.PLAYING
            repository.session.value == SessionState.LoggedOut -> Hold.LOGIN
            !n.online -> Hold.OFFLINE
            n.roaming && !n.wifi -> Hold.ROAMING
            b.wifiOnly && !n.wifi -> Hold.WIFI
            b.wifiOnly && n.metered -> Hold.METERED
            !awake() -> Hold.ASLEEP
            rest.let { it != null && clock() < it.second } -> rest!!.first
            repository.catalog.value == null -> if (repository.load.value.error != null) Hold.SERVER else Hold.CATALOG
            else -> null
        }
    }

    private fun start(d: Download) {
        live.update { it.copy(running = d.id) }
        val mine = scope.launch {
            try { load(d.id) } catch (e: CancellationException) { throw e } catch (e: Exception) {
                // Etwas Unerwartetes: gemeldet wird es wie jedes andere, und die Schleife versucht nicht sofort dasselbe.
                late[d.id] = Hold.SERVER to clock() + 10 * MINUTE
                throw e
            } finally { closed(); live.update { it.copy(running = null) } }
        }
        job = mine
        mine.invokeOnCompletion { poke() }
    }

    private suspend fun load(id: String) {
        val d = fit(item(id) ?: return) ?: return
        details(d)
        val ready = item(id) ?: return
        val part = part(ready); val file = file(ready)
        if (part == null || file == null) return trouble(ready, Hold.STORAGE, "Der Speicher ist nicht da.")
        val before = live.value.have[id] ?: 0
        val end = coroutineScope {
            val watch = launch { watch() }
            try {
                loader.fetch(part, file, ready.atLeast, { have, total ->
                    live.update { it.copy(have = it.have + (id to have)) }
                    if (total != null && total != item(id)?.total) scope.launch { edit(id) { it.copy(total = total) } }
                }, { why -> scope.launch { edit(id) { it.copy(note = if (why == Restart.CHANGED) "Beim Anbieter liegt eine neue Fassung. Es beginnt von vorn" else "Der Anbieter kann Unterbrochenes nicht fortsetzen. Es beginnt von vorn") } } }) { way(ready) }
            } finally { watch.cancel(); closed() }
        }
        // Es ging voran: Dann ist die nächste Störung wieder eine erste.
        if ((live.value.have[id] ?: 0) - before > PROGRESS || end is Fetched.Done) { busyTries = 0; tries -= id }
        settle(ready, end)
    }

    private fun settle(d: Download, end: Fetched) {
        when (end) {
            is Fetched.Done -> edit(d.id) { it.copy(stage = Stage.DONE, total = end.bytes, doneAt = System.currentTimeMillis(), note = null, reason = null) }
            is Fetched.Stuck -> when (end.why) {
                // Den Grund hat way() schon gemerkt.
                Snag.BUSY if end.code == null -> Unit
                Snag.BUSY -> refused(end.code, end.waitSecs)
                Snag.STUB -> strange(d, end, "Der Anbieter schickt statt des Videos nur einen kurzen Hinweis.")
                Snag.NOT_VIDEO -> strange(d, end, "Der Anbieter schickt statt des Videos nur eine Textseite.")
                Snag.GONE -> if (count(d) >= 2) fail(d, "Dieses Video gibt es beim Anbieter nicht mehr.") else late[d.id] = Hold.SERVER to clock() + 10 * MINUTE
                Snag.SERVER, Snag.NETWORK -> trouble(d, Hold.SERVER, "Der Server des Anbieters hat immer wieder abgebrochen.", end.waitSecs)
                Snag.FULL -> late[d.id] = Hold.SPACE to clock() + 10 * MINUTE
                Snag.STORAGE -> trouble(d, Hold.STORAGE, "Auf den Speicher liess sich nicht schreiben.")
                Snag.NO_RESUME -> fail(d, NO_RESUME)
            }
        }
        // Wer die App jetzt beendet, soll es nicht nochmals laden.
        scope.launch(Dispatchers.IO) { save() }
    }

    private fun count(d: Download) = ((tries[d.id] ?: 0) + 1).also { tries[d.id] = it }
    private fun fail(d: Download, why: String) { tries -= d.id; edit(d.id) { it.copy(stage = Stage.FAILED, reason = why, note = null) } }

    /** Meist heisst auch das „belegt“. Kommt bei diesem Titel immer wieder nur das, liegt es an ihm, und die anderen sollen nicht darauf warten. */
    private fun strange(d: Download, end: Fetched.Stuck, why: String) {
        val n = count(d)
        if (n > ROUNDS) fail(d, why) else if (n <= 2) refused(end.code, end.waitSecs) else late[d.id] = Hold.BUSY to clock() + STEPS[(n - 1).coerceAtMost(STEPS.lastIndex)]
    }

    /** Erst immer seltener versuchen, nach vielen Stunden aufgeben. Ohne Netz zählt es nicht. */
    private fun trouble(d: Download, hold: Hold, why: String, waitSecs: Long? = null) {
        if (!net.value.online) return
        val n = count(d)
        if (n > ROUNDS) fail(d, why) else late[d.id] = hold to clock() + maxOf(STEPS[(n - 1).coerceAtMost(STEPS.lastIndex)], (waitSecs ?: 0).coerceAtMost(3600) * 1000)
        // Vielleicht ist der ganze Server weg: Dann soll nicht die halbe Liste in einer Sekunde anklopfen.
        if (hold == Hold.SERVER) rest = Hold.SERVER to clock() + MINUTE / 2
    }

    /** Der Anbieter gibt nichts heraus. Vielleicht ist das Abo zu Ende, sonst schaut wohl jemand. */
    private fun refused(code: Int?, waitSecs: Long?) {
        lastLine?.let { refusedAt[it] = clock() }
        // Ist noch ein anderer Zugang da, kommt er gleich dran, mit etwas Abstand.
        val more = repository.logins.any { l -> refusedAt[l.id].let { it == null || clock() - it > REFUSED } && repository.states.value[l.id]?.dead != true }
        rest = Hold.BUSY to clock() + if (more) 5_000 else maxOf(STEPS[busyTries.coerceAtMost(STEPS.lastIndex)].also { busyTries++ }, (waitSecs ?: 0).coerceAtMost(3600) * 1000)
        if (code == 401 || code == 402 || code == 403) lastLine?.let { l -> scope.launch { if (repository.refusal(l) != null && repository.logins.all { repository.states.value[it.id]?.dead == true }) { rest = Hold.EXPIRED to clock() + 60 * MINUTE; poke() } } }
    }

    // ---- Welcher Zugang ----

    private val refusedAt = HashMap<String, Long>()

    private suspend fun theirs(): List<Elsewhere> = withTimeoutOrNull(8_000) { others() }.orEmpty().filter { it.now.streaming }

    /** Schaut dort jemand über diesen Zugang? Nennt das Gerät keinen und gibt es nur einen, dann über diesen. */
    private fun Elsewhere.uses(id: String) = now.line == id || now.line == null && repository.logins.size == 1

    /** Vor jeder Verbindung: Ist ein Zugang frei? Den Anbieter erst fragen und dann laden, denn manche werfen sonst den hinaus, der schon schaut. */
    private suspend fun way(d: Download): Way = withContext(Dispatchers.Main.immediate) {
        closed()
        if (hold() != null) return@withContext Way.Shut
        val theirs = theirs()
        var elsewhere = false; var unclear = false; var dead = false
        // Zuerst der bisherige, dann von hinten: Wer schaut, nimmt meist den ersten.
        val ways = repository.logins.reversed().sortedWith(compareBy({ l -> refusedAt[l.id]?.let { clock() - it < REFUSED } == true }, { it.id != lastLine }))
        for (l in ways) {
            val used = theirs.count { it.uses(l.id) }
            val a = try { repository.check(l.id) } catch (_: XtreamException) { if (repository.states.value[l.id]?.dead == true) dead = true else unclear = true; continue }
            val ghost = if (l.id == lastLine && clock() - closedAt < GHOST) 1 else 0
            // Die Zahlen des Anbieters hinken nach, und die Geräte zu Hause sind nicht alle zu hören: Es gilt, was mehr ist.
            if (maxOf((a.activeConnections ?: 0) - ghost, used) >= (a.maxConnections ?: if (used > 0) 1 else Int.MAX_VALUE)) { if (used > 0) elsewhere = true; continue }
            val api = repository.apiOf(l.id) ?: continue
            // Beim Nachfragen kann jemand auf Abspielen getippt haben.
            if (hold() != null) return@withContext Way.Shut
            line = l.id
            return@withContext Way.Open(d.movie?.let { api.movieUrl(it.id, it.extension) } ?: api.episodeUrl(d.episode!!.id, d.episode.extension))
        }
        rest = when {
            elsewhere -> Hold.ELSEWHERE to clock() + 5 * MINUTE
            dead && !unclear && ways.all { repository.states.value[it.id]?.dead == true } -> Hold.EXPIRED to clock() + 60 * MINUTE
            else -> (if (unclear) Hold.SERVER else Hold.BUSY) to clock() + STEPS[busyTries.coerceAtMost(STEPS.lastIndex)].also { busyTries++ }
        }
        Way.Shut
    }

    /** Während geladen wird: Beginnt zu Hause jemand zu schauen, macht der Download Platz. */
    private suspend fun watch() {
        var round = 0; var crowded = 0
        while (true) {
            delay(MINUTE)
            val l = line ?: continue
            if (theirs().any { it.uses(l) } && !roomy(l)) return pauseFor(Hold.ELSEWHERE, 5 * MINUTE)
            if (++round % 3 != 0) continue
            // Fremde Geräte sagen nichts, aber der Anbieter zählt mit. Einmal kann es der eigene alte Stream sein.
            val a = try { repository.check(l) } catch (_: XtreamException) { continue }
            crowded = if ((a.activeConnections ?: 0) > (a.maxConnections ?: Int.MAX_VALUE)) crowded + 1 else 0
            if (crowded >= 2) return pauseFor(Hold.BUSY, 10 * MINUTE)
        }
    }

    /** Erlaubt der Zugang mehrere Streams, und ist noch Platz? */
    private fun roomy(id: String) = repository.states.value[id]?.account.let { a -> a?.maxConnections != null && a.maxConnections!! > 1 && (a.activeConnections ?: Int.MAX_VALUE) <= a.maxConnections!! }

    // ---- Was zum Titel gehört ----

    /** Anbieter vergeben Nummern neu. Vor jedem Start: Steckt hinter der Nummer noch derselbe Titel, und wenn nicht, wo ist er jetzt? @return null, wenn es jetzt nicht geht */
    private suspend fun fit(d: Download): Download? {
        val c = repository.catalog.value ?: return null
        val stranger = d.home.isNotEmpty() && repository.logins.none { home(it.credentials?.server) == d.home }
        fun lost(): Download? { fail(d, "Diesen Titel gibt es beim Anbieter nicht mehr."); return null }
        d.movie?.let { own ->
            val now = withContext(Dispatchers.Default) { moved(own, c) }
            if (now != null) return if (now.id == own.id) d else d.copy(movie = own.copy(id = now.id, extension = now.extension)).also { n -> edit(d.id) { it.copy(movie = n.movie) } }
            // Vielleicht ist nur seine Kategorie ausgeblendet. Gehört die Nummer aber jemand anderem, wäre es der falsche Film.
            return if (stranger || c.movies.any { it.id == own.id }) lost() else d
        }
        val own = d.series!!; val e = d.episode!!
        // Nicht auf dem Hauptfaden: Zehntausend Namen zu vergleichen, liesse das Bild ruckeln.
        val series = withContext(Dispatchers.Default) { c.series.firstOrNull { it.id == own.id && Download.same(it.name, own.name) } ?: c.series.filter { (own.year == null || it.year == null || it.year == own.year) && Download.same(it.name, own.name) }.singleOrNull() }
        if (series == null && (stranger || c.series.any { it.id == own.id })) return lost()
        val id = series?.id ?: own.id
        val all = try { repository.seriesDetails(id)?.episodes.orEmpty() } catch (_: XtreamException) {
            // Ist der ganze Anbieter weg oder nur das Internet, kann die Folge nichts dafür: Dann ruht alles, und sie versucht es danach weiter.
            if (!net.value.online) return null
            if (repository.logins.any { l -> try { repository.check(l.id); true } catch (_: XtreamException) { false } }) trouble(d, Hold.SERVER, "Der Anbieter antwortet nicht.")
            else rest = if (repository.logins.all { repository.states.value[it.id]?.dead == true }) Hold.EXPIRED to clock() + 60 * MINUTE else Hold.SERVER to clock() + STEPS[busyTries.coerceAtMost(STEPS.lastIndex)].also { busyTries++ }
            return null
        }
        val now = all.firstOrNull { it.id == e.id && it.season == e.season && it.number == e.number } ?: all.firstOrNull { it.season == e.season && it.number == e.number } ?: return if (all.isEmpty()) d else lost()
        remember(id, all)
        if (id == own.id && now.id == e.id && now.extension == e.extension) return d
        return d.copy(series = own.copy(id = id), episode = e.copy(id = now.id, extension = now.extension)).also { n -> edit(d.id) { it.copy(series = n.series, episode = n.episode) } }
    }

    /** Derselbe Film unter seiner heutigen Nummer. Gibt es mehrere mit diesem Namen, entscheidet niemand auf gut Glück. */
    private fun moved(own: Movie, c: Catalog): Movie? = c.movies.firstOrNull { it.id == own.id && Download.same(it.name, own.name) }
        ?: Names.key(own.name).let { k -> c.movies.filter { it.year == own.year && Names.key(it.name) == k }.singleOrNull() }

    /** Neuer Katalog: Auch fertige Filme ziehen mit um. Sonst passten die gemerkte Stelle und die Seite des Films nicht mehr dazu. */
    private suspend fun refit(c: Catalog) {
        val films = _book.value.items.filter { it.stage == Stage.DONE && it.movie != null && !using(it) }
        if (films.isEmpty()) return
        val new = withContext(Dispatchers.Default) { films.mapNotNull { d -> moved(d.movie!!, c)?.takeIf { it.id != d.movie.id }?.let { d.id to it.id } } }
        for ((id, movie) in new) edit(id) { it.copy(movie = it.movie!!.copy(id = movie)) }
    }

    /** Beschreibung, Genre und Bilder, damit die Seite auch ohne Netz vollständig ist. Klappt es nicht, lädt der Film trotzdem. */
    private suspend fun details(d: Download) {
        asked += d.id
        try {
            if (!d.known && d.movie != null) repository.movieDetails(d.movie.id)?.let { i ->
                edit(d.id) { it.copy(known = true, plot = i.plot, genre = i.genre ?: d.movie.genre, cast = i.cast, director = i.director, durationSecs = i.durationSecs) }
                i.backdrop?.let { if (picture(it, shelf.scene(d.id))) edit(d.id) { e -> e.copy(scene = true) } }
            } else if (!d.known) repository.seriesDetails(d.series!!.id)?.let { i ->
                edit(d.id) { it.copy(known = true, plot = it.episode?.plot ?: i.plot, genre = i.genre ?: d.series.genre, cast = i.cast) }
                (i.episodes.firstOrNull { it.id == d.episode!!.id }?.image ?: i.backdrop)?.let { if (picture(it, shelf.scene(d.id))) edit(d.id) { e -> e.copy(scene = true) } }
            }
        } catch (_: XtreamException) { }
        val c = repository.catalog.value ?: return
        if (!d.poster) (d.movie?.let { m -> c.movies.firstOrNull { it.id == m.id }?.poster } ?: d.series?.let { s -> c.series.firstOrNull { it.id == s.id }?.poster })?.let { if (picture(it, shelf.poster(d.id))) edit(d.id) { e -> e.copy(poster = true) } }
    }

    /** Was beim Laden fehlte, wird bei Gelegenheit nachgeholt, je Titel einmal. */
    private fun complete(online: Boolean) {
        if (!online || repository.catalog.value == null) return
        val d = _book.value.items.firstOrNull { !it.gone && it.stage == Stage.DONE && (!it.known || !it.poster) && it.id !in asked } ?: return
        asked += d.id
        scope.launch { guarded { details(d) }; poke() }
    }

    private suspend fun picture(url: String, to: File): Boolean = withContext(Dispatchers.IO) {
        try {
            pictures.newCall(Request.Builder().url(url).build()).execute().use { r ->
                val bytes = if (r.isSuccessful) r.body.source().let { s -> s.request(PICTURE + 1); s.buffer.takeIf { it.size in 1..PICTURE }?.readByteArray() } else null
                if (bytes == null || String(bytes, 0, minOf(bytes.size, 5), Charsets.ISO_8859_1).trimStart().startsWith("<")) return@use
                val tmp = File(to.path + ".tmp")
                tmp.writeBytes(bytes); tmp.replace(to)
            }
        } catch (_: IOException) { } catch (_: IllegalArgumentException) { }
        to.exists()
    }

    // ---- Aufräumen ----

    private suspend fun tidyUp() {
        val b = _book.value
        if (b.tidy) for (d in b.items) if (d.episode != null && d.stage == Stage.DONE && !d.gone && watched(d) && !using(d)) edit(d.id) { it.copy(gone = true) }
        // Der abgebrochene Download schreibt vielleicht noch seinen letzten Stand.
        val out = _book.value.items.filter { it.gone && !using(it) && (live.value.running != it.id || job?.isCompleted != false) }
        val missing = withContext(Dispatchers.IO) {
            for (d in out) { file(d)?.delete(); part(d)?.let(loader::discard) }
            folder()?.takeIf { it.isDirectory }?.let { _book.value.items.filter { d -> d.stage == Stage.DONE && !d.gone && file(d)?.exists() == false } }.orEmpty()
        }
        for (d in out) { late -= d.id; tries -= d.id; verdicts -= d.id }
        val ids = out.mapTo(HashSet()) { it.id }
        // Jetzt ist vielleicht wieder Platz.
        if (ids.isNotEmpty()) late.values.removeAll { it.first == Hold.SPACE }
        if (ids.isNotEmpty()) change { x -> x.items.filter { it.id !in ids }.let { left -> x.copy(items = left, shows = x.shows.filterKeys { s -> left.any { it.series?.id == s } }) } }
        for (d in missing) fail(d, "Die Datei ist nicht mehr auf dem Gerät.")
    }

    /** Zu Ende geschaut, seit sie geladen ist, und niemand steckt noch mittendrin. Auch wer sie am Fernseher fertig schaut, zählt nach dem Abgleich. */
    private fun watched(d: Download): Boolean {
        val all = user.family.value.profiles.mapNotNull { it.data.progress[d.key] }
        return all.any { it.finished && it.updatedAt > d.doneAt } && all.none { !it.finished && it.updatedAt > d.doneAt - STILL_MS }
    }

    companion object {
        private const val MINUTE = 60_000L
        /** So viel lässt auch der [Downloader] frei. */
        private const val RESERVE = 500L * 1024 * 1024
        /** So lange zählt ein geschlossener Stream beim Anbieter oft noch mit. */
        private const val GHOST = 12_000L
        /** Nach dem Schauen kurz warten: Vielleicht kommt gleich die nächste Folge. */
        internal const val QUIET = 15_000L
        private const val CEDED = 10 * MINUTE
        private const val REFUSED = 5 * MINUTE
        private const val IDLE = 10 * MINUTE
        private const val PROGRESS = 1024L * 1024
        private const val PICTURE = 4L * 1024 * 1024
        private const val STILL_MS = 30 * 86_400_000L
        private val STEPS = listOf(1, 2, 5, 10, 20, 30).map { it * MINUTE }
        private const val ROUNDS = 12
        private const val NO_RESUME = "Der Anbieter kann Unterbrochenes nicht fortsetzen, und es brach mehrmals ab."
        private val FROM_ZERO = setOf(NO_RESUME)
    }
}
