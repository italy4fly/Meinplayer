package app.meinplayer.data

import app.meinplayer.core.replace
import app.meinplayer.core.Account
import app.meinplayer.core.Catalog
import app.meinplayer.core.CatalogLoader
import app.meinplayer.core.Credentials
import app.meinplayer.core.KidsAccess
import app.meinplayer.core.KidsPolicy
import app.meinplayer.core.LiveChannel
import app.meinplayer.core.MovieDetails
import app.meinplayer.core.Names
import app.meinplayer.core.PrimeTime
import app.meinplayer.core.Program
import app.meinplayer.core.ProgramGuide
import app.meinplayer.core.ProgramSearch
import app.meinplayer.core.SeriesDetails
import app.meinplayer.core.XtreamApi
import app.meinplayer.core.XtreamException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.decodeFromStream
import kotlinx.serialization.json.encodeToStream
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import java.io.File
import java.util.concurrent.ConcurrentHashMap

sealed interface SessionState {
    /** Beim Start: gespeicherte Daten werden gelesen. */
    data object Starting : SessionState
    data object LoggedOut : SessionState
    data class LoggedIn(val api: XtreamApi) : SessionState
}

data class LoadState(val step: String? = null, val error: String? = null, val warnings: List<String> = emptyList()) {
    val loading get() = step != null
}

/** Was der Anbieter zuletzt über einen Zugang gesagt hat. @param dead abgelaufen, gesperrt oder falsches Passwort */
data class LoginState(val account: Account? = null, val problem: String? = null, val dead: Boolean = false)

@OptIn(ExperimentalSerializationApi::class)
class Repository(
    dir: File,
    private val http: OkHttpClient,
    private val store: LoginStore,
    private val user: UserStore,
    private val scope: CoroutineScope,
    /** Fernsehprogramm, unabhängig vom Anbieter. */
    val programGuide: ProgramGuide,
    /** Auch behalten, wer in den Serien mitspielt. Nur für die neue Suche. */
    private val people: Boolean = false,
) {
    private val file = File(dir, "catalog.json")
    private val json = Json { ignoreUnknownKeys = true; coerceInputValues = true }

    private val _session = MutableStateFlow<SessionState>(SessionState.Starting)
    val session: StateFlow<SessionState> = _session.asStateFlow()
    private val _catalog = MutableStateFlow<Catalog?>(null)
    val catalog: StateFlow<Catalog?> = _catalog.asStateFlow()
    private val _load = MutableStateFlow(LoadState())
    val load: StateFlow<LoadState> = _load.asStateFlow()
    private val _account = MutableStateFlow<Account?>(null)
    val account: StateFlow<Account?> = _account.asStateFlow()

    val library: StateFlow<Library?> =
        combine(_catalog, user.family.map(::viewer).distinctUntilChanged()) { c, v ->
            // Scheitert es einmal, darf nicht die Auswahl des vorigen Profils stehen bleiben, und beim nächsten Mal geht es weiter.
            var library: Library? = null
            guarded { library = c?.let { Library(it, v.hideAdult, v.access?.let { a -> KidsPolicy(a, c) }, v.profileId) } }
            library
        }
            .flowOn(Dispatchers.Default)
            .stateIn(scope, SharingStarted.Eagerly, null)

    /** Alles, wovon abhängt, was ein Profil zu sehen bekommt. */
    private data class Viewer(val profileId: String, val hideAdult: Boolean, val access: KidsAccess?)
    private fun viewer(f: Family) = f.active.let { Viewer(it.id, it.child || it.data.settings.hideAdult, it.access.takeIf { _ -> it.child }) }

    /** Der Ausweg, wenn die Eltern-PIN vergessen wurde. */
    fun isPassword(text: String): Boolean = logins.any { it.credentials?.password == text.trim() }

    /** Der Zugang, über den Inhalte und Programm geladen werden. Womit gerade geschaut wird, bestimmt [app.meinplayer.playback.Lines]. */
    val api: XtreamApi? get() = (session.value as? SessionState.LoggedIn)?.api

    // ---- Zugänge ----

    val logins: List<Login> get() = store.ring.value?.usable.orEmpty()
    private val _states = MutableStateFlow<Map<String, LoginState>>(emptyMap())
    /** Stand je Zugang, soweit in dieser Sitzung schon gefragt. */
    val states: StateFlow<Map<String, LoginState>> = _states.asStateFlow()
    private val apis = ConcurrentHashMap<String, XtreamApi>()

    fun apiOf(id: String?): XtreamApi? {
        val credentials = logins.firstOrNull { it.id == id }?.credentials ?: return null
        return apis[id!!]?.takeIf { it.credentials == credentials } ?: try { XtreamApi(http, credentials, people).also { apis[id] = it } } catch (_: XtreamException) { null }
    }

    fun nameOf(id: String?): String = logins.withIndex().firstOrNull { it.value.id == id }?.let { (i, l) -> l.name.ifEmpty { "Zugang ${i + 1}" } } ?: "Zugang"

    /** Fragt den Anbieter, wie es um einen Zugang steht. */
    @Throws(XtreamException::class)
    suspend fun check(id: String): Account {
        val api = apiOf(id) ?: throw XtreamException(XtreamException.Kind.NETWORK, "Diesen Zugang gibt es nicht mehr.")
        return try {
            api.account().also { a -> note(id, LoginState(a)); withContext(Dispatchers.IO) { store.proven(id) } }
        } catch (e: XtreamException) {
            val dead = e.kind == XtreamException.Kind.EXPIRED || e.kind == XtreamException.Kind.AUTH
            note(id, LoginState(_states.value[id]?.account, e.message, dead))
            throw e
        }
    }

    private fun note(id: String, state: LoginState) { if (logins.none { it.id == id }) return; _states.update { it + (id to state) }; elect() }

    suspend fun checkAll() = coroutineScope { logins.forEach { l -> launch { try { check(l.id) } catch (_: XtreamException) { } } } }

    /** Der erste brauchbare Zugang der Liste ist zuständig. Läuft er ab, rückt der nächste nach. */
    private fun elect() {
        if (store.ring.value == null) return
        val all = logins
        val best = all.firstOrNull { _states.value[it.id]?.dead != true && apiOf(it.id) != null } ?: all.firstOrNull { apiOf(it.id) != null }
        val api = apiOf(best?.id)
        if (api == null) { if (session.value is SessionState.LoggedIn) signedOut(); return }
        if (this.api !== api) _session.value = SessionState.LoggedIn(api)
        _account.value = _states.value[best!!.id]?.account
    }

    /** Ein weiterer Zugang. Gespeichert wird er erst, wenn der Anbieter ihn annimmt und es derselbe Anbieter ist. */
    @Throws(XtreamException::class)
    suspend fun add(credentials: Credentials) {
        val api = XtreamApi(http, credentials)
        val account = api.account()
        if (!sameProvider(api)) throw XtreamException(XtreamException.Kind.FORMAT, "Dieser Zugang gehört zu einem anderen Anbieter. Zusammen funktionieren nur Zugänge beim selben Anbieter.")
        _states.update { it + (loginId(credentials) to LoginState(account)) }
        withContext(Dispatchers.IO) { store.put(credentials) }
        elect()
    }

    /** Derselbe Anbieter kann mehrere Adressen haben. Dann entscheidet, ob hinter denselben Nummern dieselben Sender stecken. */
    private suspend fun sameProvider(api: XtreamApi): Boolean {
        fun host(c: Credentials?) = c?.server?.toHttpUrlOrNull()?.host
        if (logins.any { host(it.credentials) == host(api.credentials) }) return true
        val known = _catalog.value?.channels.orEmpty().flatMap { it.variants }.associate { it.streamId to it.rawName }
        if (known.isEmpty()) return true
        val same = api.live { _, _ -> true }.count { known[it.streamId] == it.name }
        return same * 10 >= known.size * 8
    }

    fun rename(id: String, name: String) = change { store.rename(id, name) }
    fun move(id: String, by: Int) = change { store.move(id, by) }
    fun remove(id: String) = change { store.remove(id) }
    private fun change(edit: () -> Unit) { scope.launch { withContext(Dispatchers.IO) { edit() } } }

    private var refreshJob: Job? = null

    /** Ist die App zu sehen und schaut gerade niemand? Nur dann lädt sie stündlich nach, was veraltet ist. */
    var awake: () -> Boolean = { false }

    init {
        scope.launch {
            launch { guarded { programGuide.open() } }
            guarded { withContext(Dispatchers.IO) { store.open() } }
            if (logins.isEmpty()) _session.value = SessionState.LoggedOut else _catalog.value = withContext(Dispatchers.IO) { readCatalog() }
            guarded { elect(); refreshIfStale() }
            // Von hier oder von einem anderen Gerät geändert.
            store.ring.map { logins }.distinctUntilChanged().drop(1).collect { all ->
                guarded {
                    val before = session.value
                    // Ein neues Passwort verdient eine neue Chance.
                    _states.update { s -> s.filterKeys { id -> all.any { it.id == id && apis[id].let { a -> a == null || a.credentials == it.credentials } } } }
                    elect()
                    if (before == SessionState.LoggedOut && session.value != before) refreshIfStale()
                }
            }
        }
        scope.launch { while (true) { delay(60 * 60_000L); guarded { if (awake()) refreshIfStale() } } }
    }

    /** Prüft die Zugangsdaten beim Anbieter und merkt sie sich erst dann. */
    @Throws(XtreamException::class)
    suspend fun login(credentials: Credentials) {
        val account = XtreamApi(http, credentials).account()
        _states.update { it + (loginId(credentials) to LoginState(account)) }
        withContext(Dispatchers.IO) { store.open(); store.put(credentials) }
        elect()
        refresh()
    }

    /** Nur dieses Gerät. Die anderen behalten ihre Zugänge. */
    fun logout() { store.clear(); signedOut() }

    private fun signedOut() {
        refreshJob?.cancel()
        guideJob?.cancel()
        file.delete()
        epg.clear()
        evenings.clear()
        movieDetails.clear()
        seriesDetails.clear()
        apis.clear()
        _states.value = emptyMap()
        _catalog.value = null
        _account.value = null
        _load.value = LoadState()
        _session.value = SessionState.LoggedOut
    }

    /** Beim Öffnen der App: Katalog höchstens alle zwölf Stunden neu laden, einen lückenhaften früher. */
    fun refreshIfStale() {
        if (api == null) return
        refreshGuide()
        // Damit auch der Hinweis auf ein baldiges Ende stimmt.
        if (logins.size > 1) scope.launch { checkAll() }
        if (refreshJob?.isActive == true) return
        val age = System.currentTimeMillis() - (_catalog.value?.loadedAt ?: 0)
        val maxAge = if (_catalog.value?.complete == false) RETRY_AGE_MS else MAX_AGE_MS
        // Andere Kategorien können auch vom Abgleich kommen, während hier gerade nichts zu laden war.
        val outdated = _catalog.value?.rules.let { it != null && it != user.data.value.rules }
        if (age !in 0..maxAge || outdated) refresh() else if (_account.value == null) scope.launch { updateAccount() }
    }

    fun refresh() {
        if (api == null) return
        refreshJob?.cancel()
        refreshJob = scope.launch {
            _load.value = LoadState(step = "Verbinde …")
            try {
                val api = reach()
                val rules = user.data.value.rules
                val result = withContext(Dispatchers.Default) {
                    CatalogLoader(api).load(rules, _catalog.value) { _load.value = LoadState(step = it) }
                }
                val catalog = result.catalog.copy(rules = rules)
                _catalog.value = catalog
                _load.value = LoadState(warnings = result.warnings)
                refreshGuide()
                withContext(Dispatchers.IO) { writeCatalog(catalog) }
            } catch (e: XtreamException) {
                _load.value = LoadState(error = e.message)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Gemeldet wird er vom Scope. Hier zählt, dass die Anzeige nicht für immer lädt.
                _load.value = LoadState(error = "Beim Laden ist etwas schiefgegangen. Versuch es noch einmal.")
                throw e
            }
        }
    }

    private var guideJob: Job? = null

    fun reloadGuide() = refreshGuide(force = true)

    private fun refreshGuide(force: Boolean = false) {
        val channels = _catalog.value?.channels ?: return
        if (api == null || programGuide.state.value.loading) return
        guideJob?.cancel()
        guideJob = scope.launch {
            guarded { programGuide.refresh(channels, force) }
            // Bleibt die App lange offen, etwa am Fernseher, kommt das neue Programm von selbst. Was zu tun ist, entscheidet dort die Uhr.
            while (true) {
                delay(if (programGuide.state.value.failed) (ProgramGuide.RETRY + 5) * 1000 else 60 * 60_000)
                guarded { _catalog.value?.channels?.let { programGuide.refresh(it) } }
            }
        }
    }

    /** Der Reihe nach, bis ein Zugang antwortet. Ist der Server selbst weg, hilft ein zweiter Zugang dort auch nicht. */
    private suspend fun reach(): XtreamApi {
        var first: XtreamException? = null
        val down = HashSet<String>()
        for (l in logins) {
            if (l.credentials!!.server in down) continue
            try { check(l.id); return apiOf(l.id) ?: continue } catch (e: XtreamException) {
                if (first == null) first = e
                if (_states.value[l.id]?.dead != true) down += l.credentials.server
            }
        }
        throw first ?: XtreamException(XtreamException.Kind.NETWORK, "Es ist kein Zugang hinterlegt.")
    }

    private suspend fun updateAccount() { try { reach() } catch (_: XtreamException) { /* nur Anzeige */ } }

    /** Der Anbieter lehnt einen Stream ab: Liegt es am Abo selbst? Liefert dann den Grund. */
    suspend fun refusal(id: String?): String? = try {
        id?.let { check(it) }
        null
    } catch (e: XtreamException) {
        e.message.takeIf { e.kind == XtreamException.Kind.EXPIRED || e.kind == XtreamException.Kind.AUTH }
    }

    // ---- Details & Programm ----

    private val movieDetails = ConcurrentHashMap<Int, MovieDetails>()
    private val seriesDetails = ConcurrentHashMap<Int, Pair<Long, SeriesDetails>>()

    /** Ist der zuständige Zugang eben abgelaufen, springt der nächste ein. */
    private suspend fun <T> ask(question: suspend (XtreamApi) -> T): T? {
        val api = api ?: return null
        return try { question(api) } catch (e: XtreamException) {
            if (e.kind != XtreamException.Kind.AUTH || logins.size < 2) throw e
            updateAccount()
            question(this.api?.takeIf { it !== api } ?: throw e)
        }
    }

    /** Schon geladen? Dann steht eine Seite beim Zurückkommen sofort fertig da. */
    fun knownMovie(id: Int): MovieDetails? = movieDetails[id]
    fun knownSeries(id: Int): SeriesDetails? = seriesDetails[id]?.second
    /** Besetzung und Regie der Titel, deren Seite in dieser Sitzung schon offen war. */
    fun knownPeople(): Map<String, String> = movieDetails.entries.associate { (id, d) -> Keys.movie(id) to listOfNotNull(d.cast, d.director).joinToString(",") } + seriesDetails.entries.associate { (id, d) -> Keys.series(id) to d.second.cast.orEmpty() }

    /** Eben kam die Seite eines Films oder einer Serie; genau eines von beiden ist da. Hört niemand zu, geschieht nichts. */
    var learned: (id: Int, film: MovieDetails?, show: SeriesDetails?) -> Unit = { _, _, _ -> }

    suspend fun movieDetails(id: Int): MovieDetails? = movieDetails[id] ?: ask { it.movieDetails(id) }?.also { movieDetails[id] = it; learned(id, it, null) }

    suspend fun seriesDetails(id: Int): SeriesDetails? {
        seriesDetails[id]?.let { (at, d) -> if (System.currentTimeMillis() - at < 30 * 60_000) return d }
        return ask { it.seriesDetails(id) }?.also { seriesDetails[id] = System.currentTimeMillis() to it; learned(id, null, it) }
    }

    private class Epg(val programs: List<Program>, val validUntil: Long, val failed: Boolean = false)
    private val epg = ConcurrentHashMap<Int, Epg>()
    private val epgSlots = Semaphore(4)

    /** Steht ohne Anfrage beim Anbieter bereit? */
    fun hasGuide(channel: LiveChannel) = programGuide.knows(channel)

    /** Aus der eigenen Programmquelle. Beim allerersten Mal wird kurz gewartet, statt den Anbieter mit Anfragen zu überhäufen. */
    private suspend fun ownPrograms(channel: LiveChannel): List<Program> {
        programGuide.state.first { it.opened }
        if (!hasGuide(channel) && programGuide.state.value.let { it.loading && it.loadedAt == 0L }) {
            withTimeoutOrNull(20_000) { programGuide.state.first { hasGuide(channel) || !it.loading } }
        }
        return if (hasGuide(channel)) programGuide.programs(channel) else emptyList()
    }

    /** Der Anbieter war beim letzten Versuch nicht erreichbar – das heißt nicht, dass es kein Programm gibt. */
    fun programsFailed(channel: LiveChannel) = epg[channel.epgVariant.streamId]?.failed == true

    /** Schon geladen und noch gültig? Sonst null. */
    fun knownPrograms(channel: LiveChannel): List<Program>? =
        epg[channel.epgVariant.streamId]?.takeIf { it.validUntil > now() }?.programs?.filter { it.end > now() }

    /** Programm, das jetzt und danach läuft. Fehlt es, ist die Liste leer – das ist bei vielen Sendern normal. */
    suspend fun nowNext(channel: LiveChannel): List<Program> {
        val api = api ?: return emptyList()
        val id = channel.epgVariant.streamId
        fun fresh() = knownPrograms(channel)
        fresh()?.let { return it }
        ownPrograms(channel).filter { it.end > now() }.take(4).takeIf { p -> p.any { it.start <= now() } }?.let {
            epg[id] = Epg(it, it.first().end)
            return it
        }
        return epgSlots.withPermit {
            fresh() ?: try {
                val programs = api.shortEpg(id).filter { it.end > now() }
                epg[id] = Epg(programs, programs.firstOrNull()?.end ?: (now() + 20 * 60))
                programs
            } catch (_: XtreamException) {
                // Was schon bekannt war, stimmt weiterhin.
                val programs = epg[id]?.programs.orEmpty().filter { it.end > now() }
                epg[id] = Epg(programs, now() + 2 * 60, failed = true)
                programs
            }
        }
    }

    private val evenings = ConcurrentHashMap<Pair<Int, Long>, Epg>()

    init {
        // Neues Programm da: Was bisher als „nichts bekannt“ gemerkt war, stimmt vielleicht nicht mehr.
        scope.launch { programGuide.state.map { it.version }.distinctUntilChanged().collect { epg.clear(); evenings.clear() } }
    }

    fun eveningFailed(channel: LiveChannel, at: Long) = evenings[channel.epgVariant.streamId to at]?.failed == true

    /** Schon geladen und noch gültig? Sonst null. */
    fun knownEvening(channel: LiveChannel, at: Long): List<Program>? =
        evenings[channel.epgVariant.streamId to at]?.takeIf { it.validUntil > now() }?.programs
            ?: knownPrograms(channel)?.let { PrimeTime.pick(it, at) }?.takeIf { it.size == 2 }

    /** Die Sendung um 20:15 und die danach. Leer, wenn der Anbieter nichts dazu weiß. */
    suspend fun evening(channel: LiveChannel, at: Long): List<Program> {
        val api = api ?: return emptyList()
        knownEvening(channel, at)?.let { return it }
        val id = channel.epgVariant.streamId
        PrimeTime.pick(ownPrograms(channel), at).takeIf { it.isNotEmpty() }?.let {
            evenings[id to at] = Epg(it, now() + 60 * 60)
            return it
        }
        return epgSlots.withPermit {
            knownEvening(channel, at) ?: try {
                // So viele Sendungen, dass es üblicherweise bis zum Abend reicht. Nur wenn nicht, wird das ganze, viel größere Programm geladen.
                val soon = api.shortEpg(id, limit = 6 + ((at - now()).coerceAtLeast(0) / 3600 * 3).toInt())
                val part = PrimeTime.pick(soon, at)
                val found = if (part.size == 2 || soon.isEmpty()) part else try {
                    PrimeTime.pick(api.fullEpg(id), at).ifEmpty { part }
                } catch (e: XtreamException) {
                    part.ifEmpty { throw e }
                }
                // Ist die Sendung vorbei, lassen manche Anbieter sie weg. Was schon bekannt war, stimmt weiterhin.
                val programs = found.ifEmpty { evenings[id to at]?.programs.orEmpty() }
                evenings[id to at] = Epg(programs, now() + if (found.isEmpty()) 20 * 60 else 60 * 60)
                programs
            } catch (_: XtreamException) {
                val programs = evenings[id to at]?.programs.orEmpty()
                evenings[id to at] = Epg(programs, now() + 2 * 60, failed = true)
                programs
            }
        }
    }

    @Throws(XtreamException::class)
    suspend fun guide(channel: LiveChannel): List<Program> {
        val own = ownPrograms(channel)
        // Für den Rückblick braucht es die Zeiten des Anbieters; sonst genügt das eigene Programm und ist sofort da.
        if (own.isNotEmpty() && channel.archive == null) return own
        val theirs = try {
            api?.fullEpg((channel.archive ?: channel.epgVariant).streamId).orEmpty()
        } catch (e: XtreamException) {
            if (own.isEmpty()) throw e else emptyList()
        }
        // Reicht das Programm des Anbieters nicht so weit, geht es mit dem eigenen weiter.
        val last = theirs.maxOfOrNull { it.end } ?: 0
        return theirs + own.filter { (it.start + it.end) / 2 >= last && it.start > (theirs.lastOrNull()?.start ?: 0) }
    }

    /** Sucht Sendungen im eigenen Programm. Den Anbieter dafür nach Hunderten Sendern zu fragen, wäre zu viel. */
    val programSearch = ProgramSearch { if (hasGuide(it)) programGuide.programs(it) else emptyList() }

    /**
     * Was von diesem Titel schon lief und sich nachholen lässt. Was im Rückblick wirklich steht, weiss nur der Anbieter:
     * Er wird darum gefragt, aber nur zu den wenigen Sendern, auf denen der Titel überhaupt vorkommt.
     */
    suspend fun replays(query: String, channels: List<LiveChannel>): List<ProgramSearch.Hit> {
        val words = Names.searchable(query).split(' ').filter { it.isNotEmpty() }
        val now = now()
        // Vorbei ist es seit höchstens ein paar Stunden noch im eigenen Programm: Auch das ist ein Hinweis auf den Sender.
        val where = programSearch.find(query, channels, programGuide.state.value.version, now - 6 * 3600).map { it.channel }.filter { it.archive != null }.distinctBy { it.key }.take(4)
        return where.flatMap { c ->
            val from = now - c.archive!!.archiveDays * 86_400L
            val all = try { ask { it.fullEpg(c.archive!!.streamId) }.orEmpty() } catch (_: XtreamException) { emptyList() }
            all.filter { p -> p.end <= now && p.start >= from && p.serverStart != null && Names.searchable(p.title).let { t -> words.all { it in t } } }.map { ProgramSearch.Hit(c, it) }
        }.sortedByDescending { it.program.start }.take(12)
    }

    private fun now() = System.currentTimeMillis() / 1000

    private fun readCatalog(): Catalog? = try {
        file.inputStream().buffered().use { json.decodeFromStream<Catalog>(it) }
    } catch (_: Exception) {
        null
    }

    private fun writeCatalog(catalog: Catalog) {
        val tmp = File(file.path + ".tmp")
        try {
            tmp.outputStream().buffered().use { json.encodeToStream(catalog, it) }
            // Zwischenzeitlich abgemeldet? Dann nichts liegen lassen.
            if (api != null) tmp.replace(file) else tmp.delete()
        } catch (_: java.io.IOException) {
            // Speicher voll: Der bisherige Stand ist besser als keiner.
            tmp.delete()
        }
    }

    private companion object {
        const val MAX_AGE_MS = 12 * 60 * 60_000L
        const val RETRY_AGE_MS = 45 * 60_000L
    }
}
