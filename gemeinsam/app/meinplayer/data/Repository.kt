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
import app.meinplayer.core.PrimeTime
import app.meinplayer.core.Program
import app.meinplayer.core.ProgramGuide
import app.meinplayer.core.SeriesDetails
import app.meinplayer.core.XtreamApi
import app.meinplayer.core.XtreamException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.decodeFromStream
import kotlinx.serialization.json.encodeToStream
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

@OptIn(ExperimentalSerializationApi::class)
class Repository(
    dir: File,
    private val http: OkHttpClient,
    private val vault: Vault,
    private val user: UserStore,
    private val scope: CoroutineScope,
    /** Fernsehprogramm, unabhängig vom Anbieter. */
    val programGuide: ProgramGuide,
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
            c?.let { Library(it, v.hideAdult, v.access?.let { a -> KidsPolicy(a, c) }, v.profileId) }
        }
            .flowOn(Dispatchers.Default)
            .stateIn(scope, SharingStarted.Eagerly, null)

    /** Alles, wovon abhängt, was ein Profil zu sehen bekommt. */
    private data class Viewer(val profileId: String, val hideAdult: Boolean, val access: KidsAccess?)
    private fun viewer(f: Family) = f.active.let { Viewer(it.id, it.child || it.data.settings.hideAdult, it.access.takeIf { _ -> it.child }) }

    /** Der Ausweg, wenn die Eltern-PIN vergessen wurde. */
    fun isPassword(text: String): Boolean = api?.credentials?.password?.let { it == text.trim() } == true

    val api: XtreamApi? get() = (session.value as? SessionState.LoggedIn)?.api

    private var refreshJob: Job? = null

    init {
        scope.launch {
            launch { programGuide.open() }
            val credentials = withContext(Dispatchers.IO) { vault.load() }
            if (credentials == null) {
                _session.value = SessionState.LoggedOut
                return@launch
            }
            _catalog.value = withContext(Dispatchers.IO) { readCatalog() }
            _session.value = SessionState.LoggedIn(XtreamApi(http, credentials))
            refreshIfStale()
        }
    }

    /** Prüft die Zugangsdaten beim Anbieter und merkt sie sich erst dann. */
    @Throws(XtreamException::class)
    suspend fun login(credentials: Credentials) {
        val api = XtreamApi(http, credentials)
        _account.value = api.account()
        withContext(Dispatchers.IO) { runCatching { vault.save(credentials) } }
        _session.value = SessionState.LoggedIn(api)
        refresh()
    }

    fun logout() {
        refreshJob?.cancel()
        guideJob?.cancel()
        vault.clear()
        file.delete()
        epg.clear()
        evenings.clear()
        movieDetails.clear()
        seriesDetails.clear()
        _catalog.value = null
        _account.value = null
        _load.value = LoadState()
        _session.value = SessionState.LoggedOut
    }

    /** Beim Öffnen der App: Katalog höchstens alle zwölf Stunden neu laden, einen lückenhaften früher. */
    fun refreshIfStale() {
        refreshGuide()
        if (refreshJob?.isActive == true) return
        val age = System.currentTimeMillis() - (_catalog.value?.loadedAt ?: 0)
        val maxAge = if (_catalog.value?.complete == false) RETRY_AGE_MS else MAX_AGE_MS
        // Andere Kategorien können auch vom Abgleich kommen, während hier gerade nichts zu laden war.
        val outdated = _catalog.value?.rules.let { it != null && it != user.data.value.rules }
        if (age !in 0..maxAge || outdated) refresh() else if (_account.value == null) scope.launch { updateAccount() }
    }

    fun refresh() {
        val api = api ?: return
        refreshJob?.cancel()
        refreshJob = scope.launch {
            _load.value = LoadState(step = "Verbinde …")
            try {
                _account.value = api.account()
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
            programGuide.refresh(channels, force)
            // Bleibt die App lange offen, etwa am Fernseher, kommt das neue Programm von selbst. Was zu tun ist, entscheidet dort die Uhr.
            while (true) {
                delay(if (programGuide.state.value.failed) (ProgramGuide.RETRY + 5) * 1000 else 60 * 60_000)
                _catalog.value?.channels?.let { programGuide.refresh(it) }
            }
        }
    }

    private suspend fun updateAccount() {
        try { _account.value = api?.account() } catch (_: XtreamException) { /* nur Anzeige */ }
    }

    /** Der Anbieter lehnt einen Stream ab: Liegt es am Abo selbst? Liefert dann den Grund. */
    suspend fun refusal(): String? = try {
        _account.value = api?.account()
        null
    } catch (e: XtreamException) {
        e.message.takeIf { e.kind == XtreamException.Kind.EXPIRED || e.kind == XtreamException.Kind.AUTH }
    }

    // ---- Details & Programm ----

    private val movieDetails = ConcurrentHashMap<Int, MovieDetails>()
    private val seriesDetails = ConcurrentHashMap<Int, Pair<Long, SeriesDetails>>()

    suspend fun movieDetails(id: Int): MovieDetails? = movieDetails[id] ?: api?.movieDetails(id)?.also { movieDetails[id] = it }

    suspend fun seriesDetails(id: Int): SeriesDetails? {
        seriesDetails[id]?.let { (at, d) -> if (System.currentTimeMillis() - at < 30 * 60_000) return d }
        return api?.seriesDetails(id)?.also { seriesDetails[id] = System.currentTimeMillis() to it }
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

    private fun now() = System.currentTimeMillis() / 1000

    private fun readCatalog(): Catalog? = try {
        file.inputStream().buffered().use { json.decodeFromStream<Catalog>(it) }
    } catch (_: Exception) {
        null
    }

    private fun writeCatalog(catalog: Catalog) {
        try {
            val tmp = File(file.path + ".tmp")
            tmp.outputStream().buffered().use { json.encodeToStream(catalog, it) }
            // Zwischenzeitlich abgemeldet? Dann nichts liegen lassen.
            if (api != null) tmp.replace(file) else tmp.delete()
        } catch (_: java.io.IOException) {
            file.delete()
        }
    }

    private companion object {
        const val MAX_AGE_MS = 12 * 60 * 60_000L
        const val RETRY_AGE_MS = 45 * 60_000L
    }
}
