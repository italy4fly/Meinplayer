package app.meinplayer

import app.meinplayer.core.Catalog
import app.meinplayer.core.ContentType
import app.meinplayer.core.KidsAccess
import app.meinplayer.core.KidsPolicy
import app.meinplayer.core.Movie
import app.meinplayer.core.MovieDetails
import app.meinplayer.core.Names
import app.meinplayer.core.XtreamException
import app.meinplayer.core.search.Collector
import app.meinplayer.core.search.Content
import app.meinplayer.core.search.Fact
import app.meinplayer.core.search.FactStore
import app.meinplayer.core.search.GenreDirectory
import app.meinplayer.core.search.SearchIndex
import app.meinplayer.core.search.Shelf
import app.meinplayer.core.search.Shelves
import app.meinplayer.data.Keys
import app.meinplayer.data.Library
import app.meinplayer.data.Repository
import app.meinplayer.data.SessionState
import app.meinplayer.data.UserData
import app.meinplayer.data.UserStore
import app.meinplayer.data.guarded
import app.meinplayer.downloads.Need
import app.meinplayer.downloads.Net
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.time.LocalDate

/**
 * Bringt die neue Suche mit dem zusammen, was die App weiss: Katalog, Profil und was über einzelne Titel schon bekannt ist.
 * Das Bekannte bleibt auf dem Gerät und gehört zum Anbieter, nicht zu einem Profil. Wer sich abmeldet, nimmt es mit.
 * @param quiet darf gerade gesammelt werden? null = hier nie; siehe [Finder.quiet]
 * @param directory Genres zum Nachschlagen; liest jedes Mal die Datei, null = es gibt keine
 */
class Finder(
    private val dir: File, private val repository: Repository, private val user: UserStore, private val scope: CoroutineScope, quiet: Flow<Boolean>?,
    private val directory: () -> GenreDirectory? = { null },
) {
    /** Ist die App zu sehen? */
    val visible = MutableStateFlow(false)

    // Alle Zugänge gehören zum selben Anbieter, sonst nimmt die App sie nicht an. Darum genügt eine Datei, und auch die Tagesmenge gilt für alle zusammen.
    private val file = File(dir, "titel.gz")
    private val lock = Any()
    @Volatile private var current: FactStore? = null
    /** Liest beim ersten Mal eine Datei: nie auf dem Hauptfaden. Null, wenn niemand angemeldet ist. */
    private fun store(): FactStore? = synchronized(lock) { if (repository.session.value is SessionState.LoggedIn) current ?: FactStore(file).open().also { current = it } else null }
    /** So viele Titel sind schon genauer bekannt. */
    val known: Int get() = current?.size ?: 0

    private fun leave() { synchronized(lock) { current?.clear(); current = null; queue = null; dir.deleteRecursively() }; forget() }

    // ---- Verzeichnis ----

    private class Built(val library: Library, val version: Int, val index: SearchIndex)
    @Volatile private var built: Built? = null
    private val building = Mutex()

    /**
     * Das Verzeichnis zu dieser Bibliothek. Beim ersten Mal dauert es einen Moment, danach ist es sofort da.
     * @param fresh auch neu anlegen, wenn inzwischen mehr über einzelne Titel bekannt ist. Für das Öffnen der Suche, nicht für jeden Buchstaben.
     */
    suspend fun index(library: Library, fresh: Boolean = false): SearchIndex = built?.takeIf { it.library === library && !fresh }?.index ?: withContext(Dispatchers.Default) { building.withLock {
        val store = store(); val version = store?.version ?: 0
        built?.takeIf { it.library === library && (!fresh || it.version == version) }?.index ?: run {
            // Zwei davon zugleich im Speicher braucht niemand.
            if (built?.library !== library) built = null
            val profile = user.family.value.profiles.firstOrNull { it.id == library.profileId }
            // Unbekanntes Profil: lieber zu streng als einmal zu offen.
            val kids = if (profile == null || profile.child) KidsPolicy(profile?.access ?: KidsAccess(), repository.catalog.value ?: Catalog()) else null
            val context = currentCoroutineContext()
            val content = Content(library.channels, library.movies, library.series, { t -> when (t) { ContentType.LIVE -> library.liveCategories; ContentType.MOVIE -> library.movieCategories; ContentType.SERIES -> library.seriesCategories } }, store?.all().orEmpty(), kids, System.currentTimeMillis() / 1000, directory())
            SearchIndex.of(content) { context.ensureActive() }.also { built = Built(library, version, it) }
        }
    } }

    /** Das Verzeichnis, falls es schon fertig ist. */
    fun ready(library: Library): SearchIndex? = built?.takeIf { it.library === library }?.index

    /** Gibt den Speicher frei; beim nächsten Mal entsteht es neu. */
    fun forget() { built = null }

    /** Themenreihen für dieses Profil und diesen Tag. */
    suspend fun shelves(library: Library, data: UserData, today: LocalDate = LocalDate.now()): List<Shelf> {
        val child = user.family.value.profiles.firstOrNull { it.id == library.profileId }?.child != false
        // Beim Kind zählt auch, was erst seit eben über einen Titel bekannt ist.
        val index = index(library, fresh = child)
        return withContext(Dispatchers.Default) { val context = currentCoroutineContext(); Shelves.of(index, today.toEpochDay(), started(data) + data.dismissed, child) { context.ensureActive() } }
    }

    // ---- Sammeln ----

    private var queue: Pair<Catalog, Iterator<List<Movie>>>? = null

    /** Zuerst, wovon noch niemand das Genre kennt, denn das fehlt bei jeder Stimmung. Darin, wonach am ehesten jemand sucht: Beliebtes und Neues. Alles zu erfragen, dauerte Jahre und brächte wenig. */
    private fun line(c: Catalog): Iterator<List<Movie>> {
        val newest = c.movies.maxOfOrNull { it.added } ?: 0; val unknown = SearchIndex.unknown(c.movies, c.movieCategories, directory())
        return c.movies.filter { !it.adult }.sortedByDescending { m -> (m.rating?.takeIf { it < 10 } ?: 5.0) + (if (newest - m.added < 60 * 86_400L) 2.0 else 0.0) + if (m.id in unknown) 100.0 else 0.0 }
            .groupBy { Names.film(it.name).ifEmpty { "${it.id}" } to it.year }.values.take(MOST).iterator()
    }

    private fun next(store: FactStore): Collector.Wanted? = synchronized(lock) {
        val c = repository.catalog.value ?: return null
        val q = queue?.takeIf { it.first === c } ?: (c to line(c)).also { queue = it }
        while (q.second.hasNext()) { val l = q.second.next(); if (l.all { store.of(Keys.movie(it.id), it.name) == null }) return Collector.Wanted(l[0].id, l[0].name, l.drop(1).map { it.id to it.name }) }
        null
    }

    private var collector: Pair<FactStore, Collector>? = null
    /** Bewusst nicht über [Repository.movieDetails]: Das versuchte es nach einer Ablehnung gleich mit dem nächsten Zugang. */
    private suspend fun gather(ready: Flow<Boolean>) = ready.distinctUntilChanged().collectLatest { ok ->
        val store = (if (ok) store() else null) ?: return@collectLatest
        val c = collector?.takeIf { it.first === store }?.second ?: collectorFactory(store, ::next) { id ->
            // Kein Zugang ist keine Antwort: Sonst gälte der Film für immer als unbekannt.
            (repository.api ?: throw XtreamException(XtreamException.Kind.NETWORK, "Kein Zugang.")).movieDetails(id)
        }.also { collector = store to it }
        c.run(flowOf(true))
    }

    // Muss zuunterst stehen: Der Sammler läuft sofort auf einem anderen Faden los und braucht alles darüber.
    init {
        scope.launch { repository.session.collect { s -> if (s == SessionState.LoggedOut) guarded { withContext(Dispatchers.IO) { leave() } } } }
        // Was jemand ohnehin öffnet, kostet keine einzige Anfrage mehr.
        repository.learned = { id, film, show -> scope.launch(Dispatchers.IO) { guarded {
            val catalog = repository.catalog.value
            val m = if (film != null) catalog?.movies?.firstOrNull { it.id == id } else null; val s = if (show != null) catalog?.series?.firstOrNull { it.id == id } else null
            val now = System.currentTimeMillis()
            // Was erst ab 18 ist, soll nirgends festgehalten sein.
            if (m != null && !m.adult) store()?.put(Fact.of(id, m.name, film!!, now, own = true)) else if (s != null && !s.adult) store()?.put(Fact.of(id, s.name, show!!, now))
            store()?.save(least = 5)
        } } }
        scope.launch { visible.collect { if (!it) { forget(); guarded { withContext(Dispatchers.IO) { synchronized(lock) { current }?.save() } } } } }
        if (quiet != null) scope.launch(Dispatchers.Default) { guarded { gather(combine(quiet, visible, repository.catalog.map { it != null }, repository.session) { q, v, c, s -> q && v && c && s is SessionState.LoggedIn }) } }
    }

    companion object {
        /** So viele Filme lohnen sich. Danach kommt nur noch dazu, was jemand öffnet. */
        const val MOST = 5_000
        /** Nur Tests tauschen das aus: Sie können nicht minutenlang warten. */
        internal var collectorFactory: (FactStore, suspend (FactStore) -> Collector.Wanted?, suspend (Int) -> MovieDetails?) -> Collector = { s, next, ask -> Collector(s, next, ask) }

        /** Was in diesem Profil als gesehen gilt: Filme bis zum Abspann, Serien, sobald jemand angefangen hat. */
        fun seen(data: UserData): Set<String> = data.progress.mapNotNullTo(HashSet()) { (key, p) -> p.seriesId?.let(Keys::series) ?: key.takeIf { p.finished } }
        private fun started(data: UserData): Set<String> = data.progress.mapTo(HashSet()) { (key, p) -> p.seriesId?.let(Keys::series) ?: key }

        /** Kostenloses Netz, niemand schaut, nichts lädt. */
        fun quiet(graph: Graph, net: StateFlow<Net>): Flow<Boolean> = combine(
            net.map { it.online && !it.metered && !it.roaming }, combine(graph.player.state, graph.player.guest) { s, g -> s.item == null && g?.streaming != true }, graph.repository.load.map { !it.loading },
            // Schaut jemand auf einem anderen eigenen Gerät über denselben Anbieter, hat das Vorrang, soweit es bekannt ist.
            graph.others.seen.map { l -> l.none { it.now.streaming } },
            graph.repository.programGuide.state.map { !it.loading }, graph.downloads?.need?.map { it == Need.NONE || it == Need.LATER } ?: flowOf(true),
        ) { all -> all.all { it } }.distinctUntilChanged()
    }
}
