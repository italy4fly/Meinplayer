package app.meinplayer.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.meinplayer.Finder
import app.meinplayer.Graph
import app.meinplayer.appGraph
import app.meinplayer.core.ProgramSearch
import app.meinplayer.core.search.Completion
import app.meinplayer.core.search.Counts
import app.meinplayer.core.search.Facet
import app.meinplayer.core.search.Filter
import app.meinplayer.core.search.Found
import app.meinplayer.core.search.Hit
import app.meinplayer.core.search.Kind
import app.meinplayer.core.search.Mood
import app.meinplayer.core.search.SearchIndex
import app.meinplayer.core.search.Sort
import app.meinplayer.core.search.View
import app.meinplayer.core.search.complete
import app.meinplayer.data.Library
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.lang.ref.WeakReference
import java.time.LocalDate

// Was Handy und Fernseher an der neuen Suche gemeinsam haben: suchen, eingrenzen, erklären. Wie es aussieht, entscheidet jeder selbst.

/** Die neue Suche, wo sie eingeschaltet ist. Auf der Fernbedienung bleibt es bei der bisherigen. */
internal val Graph.finds: Finder? get() = finder?.takeIf { !remote }

// ---- Eingrenzen ----

/** Eine Möglichkeit auf dem Filterblatt. @param count so viele Titel blieben übrig; null, wo Zählen nichts sagt */
internal class Pick(val label: String, val count: Int?, val on: Boolean, val next: Selection)
/** @param note was daran unsicher ist, in einem Satz @param many es lassen sich mehrere zugleich wählen */
internal class PickGroup(val facet: Facet?, val title: String, val note: String?, val many: Boolean, val all: List<Pick>)

/** Vor dem Tippen gibt es nichts, was passen könnte: Dann heisst die Vorgabe anders. */
internal fun Sort.label(query: String) = if (this == Sort.BEST && query.isBlank()) "Vorgeschlagen" else label

internal fun years(r: IntRange) = when { r.first == r.last -> "${r.first}"; r.first < 2000 -> "${r.first % 100}er Jahre"; else -> "${r.first}er Jahre" }
private fun stars(n: Int) = "Ab $n von 10"
private fun seenLabel(seen: Boolean) = if (seen) "Schon gesehen" else "Noch nicht gesehen"
private fun language(german: Boolean) = if (german) "Deutsch" else "Andere Sprachen"

/** Alles, was sich einstellen lässt. Was ins Leere führte oder nichts wegliesse, fehlt; was gewählt ist, steht immer da, sonst liesse es sich nicht mehr abwählen. */
internal fun choices(wish: Selection, counts: Counts, sorts: List<Sort>, total: Int, query: String, usual: Sort): List<PickGroup> {
    val f = wish.filter
    fun <T> many(facet: Facet, title: String, note: String?, offered: Map<T, Int>, chosen: Set<T>, label: (T) -> String, next: (Set<T>) -> Filter) =
        // Ein Film kann mehrere Genres haben: Haben alle Treffer dieselben, liesse keines davon etwas weg.
        if (chosen.isEmpty() && (!counts.offers(facet) || offered.values.all { it >= total })) null
        else PickGroup(facet, title, note, true, (offered.keys + chosen).map { v -> Pick(label(v), offered[v] ?: 0, v in chosen, wish.copy(filter = next(if (v in chosen) chosen - v else chosen + v))) })
    fun <T> one(facet: Facet, title: String, note: String?, offered: Map<T, Int>, chosen: T?, label: (T) -> String, next: (T?) -> Filter) =
        if (chosen == null && (offered.isEmpty() || !counts.offers(facet))) null
        else PickGroup(facet, title, note, false, (offered.keys + listOfNotNull(chosen)).map { v -> Pick(label(v), offered[v] ?: 0, v == chosen, wish.copy(filter = next(v.takeIf { it != chosen }))) })
    // „Ab 6 von 10“ hilft nicht, wenn ohnehin alles besser ist.
    fun <T> useful(offered: Map<T, Int>, chosen: T?) = if (chosen != null) offered else offered.filterValues { it < total }
    val order = if (total < 2 && wish.sort == usual) emptyList() else (sorts + wish.sort).distinct().filter { it == usual || it != Sort.BEST || query.isNotBlank() }.sortedBy { it != usual }
    return listOfNotNull(
        if (order.size < 2) null else PickGroup(null, "Sortieren", null, false, order.map { Pick(it.label(query), null, it == wish.sort, wish.copy(sort = it)) }),
        many(Facet.KIND, "Art", null, counts.kinds, f.kinds, { it.label }) { f.copy(kinds = it) },
        many(Facet.GENRE, "Genre", null, counts.genres, f.genres, { it.label }) { f.copy(genres = it) },
        // Niemand liefert Stimmungen: Das soll hier auch niemand glauben.
        many(Facet.MOOD, "Stimmung", "Von der App aus Genre und Beschreibung geschätzt", counts.moods, f.moods, { it.label }) { f.copy(moods = it) },
        one(Facet.YEARS, "Aus welcher Zeit", null, counts.decades.mapKeys { (y, _) -> y..y + 9 }, f.years, ::years) { f.copy(years = it) },
        one(Facet.RATING, "Bewertung", "Laut deinem Anbieter", useful(counts.rating, f.rating), f.rating, ::stars) { f.copy(rating = it) },
        one(Facet.SEEN, "Gesehen", null, counts.seen, f.seen, ::seenLabel) { f.copy(seen = it) },
        one(Facet.QUALITY, "Bildqualität", "Nur wo dein Anbieter sie nennt", useful(counts.quality, f.quality), f.quality, { if (it == app.meinplayer.core.Quality.UHD) it.label else "Ab ${it.label}" }) { f.copy(quality = it) },
        one(Facet.LANGUAGE, "Sprache", "Nach der Kategorie des Anbieters", counts.german, f.german, ::language) { f.copy(german = it) },
    )
}

/** Was gerade gedrückt ist, je mit dem Wunsch, der ohne es übrig bliebe. */
internal fun Selection.pressed(query: String, usual: Sort): List<Pair<String, Selection>> = buildList {
    val f = filter
    f.kinds.forEach { add(it.label to copy(filter = f.copy(kinds = f.kinds - it))) }
    f.genres.forEach { add(it.label to copy(filter = f.copy(genres = f.genres - it))) }
    f.moods.forEach { add(it.label to copy(filter = f.copy(moods = f.moods - it))) }
    f.years?.let { add(years(it) to copy(filter = f.without(Facet.YEARS))) }
    f.rating?.let { add(stars(it) to copy(filter = f.without(Facet.RATING))) }
    f.seen?.let { add(seenLabel(it) to copy(filter = f.without(Facet.SEEN))) }
    f.quality?.let { add((if (it == app.meinplayer.core.Quality.UHD) it.label else "Ab ${it.label}") to copy(filter = f.without(Facet.QUALITY))) }
    f.german?.let { add(language(it) to copy(filter = f.without(Facet.LANGUAGE))) }
    // Allein „Bewertung“ klänge wie noch ein Filter.
    if (sort != usual) add((when (sort) { Sort.RATING -> "Nach Bewertung"; Sort.YEAR -> "Nach Jahr"; else -> sort.label(query) }) to copy(sort = usual))
}

/** Ein Tipp genügt: Die nächstliegenden Möglichkeiten, die wirklich etwas weglassen und trotzdem etwas übrig lassen. */
internal fun handy(wish: Selection, counts: Counts, total: Int, query: String, usual: Sort): List<Pick> {
    fun pick(facet: Facet, most: Int) = if (wish.filter.uses(facet)) emptyList() else choices(wish, counts, emptyList(), total, query, usual).firstOrNull { it.facet == facet }?.all.orEmpty().filter { !it.on && (it.count ?: 0) in 1 until total }.take(most)
    return pick(Facet.KIND, 3) + pick(Facet.GENRE, 3) + pick(Facet.SEEN, 1)
}

/** Wege aus einer leeren Seite: Was käme ohne diesen einen Knopf? */
internal fun Selection.wayOut(relaxed: Map<Facet, Int>): List<Pair<String, Selection>> = relaxed.entries.sortedByDescending { it.value }.map { (facet, n) ->
    val less = copy(filter = filter.without(facet)); val left = less.pressed("", sort).mapTo(HashSet()) { it.first }
    "Ohne ${pressed("", sort).map { it.first }.filter { it !in left }.joinToString(" und ") { "„$it“" }}: ${hits(n)}" to less
}

internal fun hits(n: Int) = if (n == 1) "1 Treffer" else "${grouped(n)} Treffer"
internal fun titles(n: Int) = if (n == 1) "1 Titel" else "${grouped(n)} Titel"
/** 12’400 liest sich leichter als 12400, und so schreibt man es hier. */
internal fun grouped(n: Int) = n.toString().reversed().chunked(3).joinToString("’").reversed()

/** Wie weit die App Personen schon kennt. Wer vergeblich sucht, soll wissen, dass es nicht am Namen liegen muss. */
internal fun honest(known: Int) = if (known == 0) "Wer mitspielt, lernt die App erst nach und nach." else "Wer mitspielt, weiss die App erst bei ${if (known == 1) "einem Titel" else "${grouped(known)} Titeln"}. Es werden nach und nach mehr."

/** Wie viele Filme fehlen, nur weil niemand ihr Genre nennt. Sonst sähe es so aus, als gäbe es nicht mehr. */
internal fun missing(n: Int): String? = when (n) { 0 -> null; 1 -> "Von einem Film kennt die App das Genre noch nicht. Er fehlt darum hier."; else -> "Von ${grouped(n)} Filmen kennt die App das Genre noch nicht. Sie fehlen darum hier." }

/** Warum in einem eingegrenzten Ergebnis Filme fehlen. Was sich nur der Beschreibung ansehen lässt, liegt nicht am Genre, und es gilt auch dann, wenn jedes Genre bekannt ist. */
internal fun missing(filter: Filter, open: Int): String? = if (filter.genres.isEmpty() && filter.moods.isNotEmpty() && filter.moods.all { it.needsPlot } && (filter.kinds.isEmpty() || Kind.MOVIE in filter.kinds)) PLOT_MISSING else missing(open)
internal const val PLOT_MISSING = "Das erkennt die App an der Beschreibung. Bei Filmen kennt sie die erst nach und nach."

// ---- Suchen ----

/** Das Verzeichnis zu dieser Bibliothek; null, solange es entsteht. Unter dem laufenden Bild wartet es: Die Kraft gehört dann dem Bild. */
@Composable
internal fun rememberIndex(library: Library, wanted: Boolean = true): State<SearchIndex?> = key(library) {
    val finder = appGraph().finds!!; val covered = LocalCovered.current
    produceState(finder.ready(library), wanted, covered) { if (wanted && !covered) value = finder.index(library, fresh = true) }
}

@Composable
internal fun rememberSeen(): Set<String> { val user by appGraph().user.data.whileSeen(); return remember(user.progress) { Finder.seen(user) } }

/** Eine fertige Seite der Suche. */
internal class Finds(
    val query: String, val wish: Selection, val most: Int, val size: Int, view: View, val meant: String?, why: (Hit) -> String?, val completions: List<Completion>, val known: Int, library: Library, child: Boolean = false,
) {
    // Nur lose gemerkt: Kommt ein neuer Katalog, soll nicht eine alte Suche den ganzen vorigen im Speicher halten.
    private val library = WeakReference(library)
    val total = view.total; val counts = view.counts; val sorts = view.sorts; val relaxed = view.relaxed
    private val by = view.hits.groupBy { it.kind }.mapValues { it.value.take(if (single) most else ROW) }
    val movies = by[Kind.MOVIE].orEmpty(); val series = by[Kind.SERIES].orEmpty(); val channels = by[Kind.CHANNEL].orEmpty()
    /** Warum ein Titel dabei ist, wenn man es ihm nicht ansieht. */
    val because: Map<String, String> = (movies + series).mapNotNull { h -> why(h)?.let { h.key to it } }.toMap()
    /** Ein Satz zu den Filmen, die hier fehlen. Ein Kind kann damit nichts anfangen. */
    val missing = if (child) null else missing(wish.filter, view.open)?.let { if (movies.isEmpty() && total > 0) "Noch kein Film dazu bekannt. $it" else it }
    fun count(kind: Kind) = if (wish.filter.kinds.isEmpty() || kind in wish.filter.kinds) counts.kinds[kind] ?: 0 else 0
    /** Nur Filme oder nur Serien: Dann füllen sie die Seite, statt in einer Reihe zu stehen. */
    val single get() = wish.filter.kinds.size == 1
    /** Es liegt nur am Filter, dass nichts da ist. */
    val sieved get() = total == 0 && wish.filter.active > 0 && (size > 0 || query.isBlank())
    fun fits(library: Library) = this.library.get() === library
    companion object { const val ROW = 40 }
}

private const val PAGE = "suche"
private class Asked(val index: SearchIndex, val query: String, val found: Found)

/** Was es zu [NavViewModel.query] und [NavViewModel.wish] gibt; null, wenn nach nichts gefragt ist oder es noch nichts zu zeigen gibt. */
@Composable
internal fun rememberFinds(library: Library, nav: NavViewModel, index: SearchIndex?, seen: Set<String>, most: Int): Finds? {
    val covered = LocalCovered.current
    val query = nav.query.trim(); val wish = nav.wish
    // Ein neuer Filter braucht keine neue Suche.
    val last = remember { arrayOfNulls<Asked>(1) }
    val child = appGraph().user.active.child
    val finds by produceState((nav.kept[PAGE] as? Finds)?.takeIf { it.fits(library) }, library, index, query, wish, seen, most, covered) {
        if (query.isBlank() && wish.filter.active == 0) { value = null; nav.kept -= PAGE; return@produceState }
        val i = index ?: return@produceState
        if (covered) return@produceState
        val same = last[0]?.let { it.index === i && it.query == query } == true
        // Wer schnell tippt, meint erst das ganze Wort.
        if (!same && value != null && value?.query != query) delay(90)
        value = withContext(Dispatchers.Default) {
            val context = currentCoroutineContext(); val alive = { context.ensureActive() }
            val found = if (same) last[0]!!.found else if (query.isBlank()) i.everything else i.search(nav.query.trimStart(), alive)
            last[0] = Asked(i, query, found)
            val view = found.view(wish.filter, wish.sort, seen, if (wish.filter.kinds.size == 1) most else Int.MAX_VALUE, alive)
            val old = value?.takeIf { same && it.query == query }
            val told = if (query.isBlank()) emptyList() else old?.completions ?: i.complete(found, 5, alive)
            Finds(query, wish, most, found.size, view, found.meant, found::because, told, i.withPeople, library, child)
        }.also { nav.kept[PAGE] = it }
    }
    // Ein Kind sieht nie, was es in der neuen Bibliothek nicht mehr gibt, auch nicht für einen Augenblick.
    return finds?.takeIf { !child || it.fits(library) }
}

/** Was im Fernsehen kommt. @param hits null = wird noch gesucht @param replays null = der Anbieter wird noch gefragt */
internal class Shows(val query: String, val hits: List<ProgramSearch.Hit>?, val replays: List<ProgramSearch.Hit>?, val version: Any, library: Library) {
    private val library = WeakReference(library)
    private val at = System.currentTimeMillis()
    fun fits(query: String, library: Library, version: Any) = this.query == query && this.library.get() === library && this.version == version
    val fresh get() = replays != null && System.currentTimeMillis() - at < 60_000
}

/** Das Fernsehprogramm hat sein eigenes Verzeichnis und lässt sich nicht nach Genres eingrenzen. @param replay auch nach Vergangenem fragen */
@Composable
internal fun rememberShows(library: Library, nav: NavViewModel, replay: Boolean): Shows? {
    val repository = appGraph().repository; val covered = LocalCovered.current
    val guide by repository.programGuide.state.whileSeen()
    val query = nav.query.trim(); val version = guide.version
    LaunchedEffect(library, version, covered) { if (!covered) { delay(200); withContext(Dispatchers.Default) { repository.programSearch.prepare(library.channels, version) } } }
    val shows by produceState((nav.kept["fernsehen"] as? Shows)?.takeIf { it.fits(query, library, version) }, library, query, version, covered) {
        if (query.isBlank()) { value = null; return@produceState }
        if (covered || value?.let { it.fresh && it.fits(query, library, version) } == true) return@produceState
        val known = value?.takeIf { it.fits(query, library, version) }
        delay(150)
        withContext(Dispatchers.Default) {
            val now = System.currentTimeMillis() / 1000
            // Was läuft, kann man gleich sehen: Es steht vor allem, was erst kommt, und beides der Zeit nach.
            suspend fun find() = repository.programSearch.find(query, library.channels, version, now).sortedBy { maxOf(it.program.start, now) }
            val hits = known?.hits ?: withTimeoutOrNull(300) { find() } ?: run { value = Shows(query, null, null, version, library); find() }
            value = Shows(query, hits, known?.replays ?: if (replay) null else emptyList(), version, library).also { nav.kept["fernsehen"] = it }
            if (!replay) return@withContext
            // Der Anbieter wird erst gefragt, wenn jemand wirklich fertig getippt hat.
            delay(500)
            value = Shows(query, hits, repository.replays(query, library.channels), version, library).also { nav.kept["fernsehen"] = it }
        }
    }
    return shows?.takeIf { it.query == query }
}

/** Stimmungen, zu denen es etwas gibt. Ein Kind sieht sie erst, wenn feststeht, dass wirklich etwas Erlaubtes dahintersteht. */
@Composable
internal fun rememberMoods(library: Library, index: SearchIndex?): List<Mood> {
    val child = appGraph().user.active.child
    val some by produceState(if (child) emptyList() else Mood.entries, library, index) { if (index != null) value = withContext(Dispatchers.Default) { index.everything.view(limit = 0).counts.moods.keys.toList() } }
    return some
}

// ---- Listen ----

/** Eine eingegrenzte Film- oder Serienliste. */
internal class Sieved(val category: String?, val wish: Selection, val ids: List<Int>, val total: Int, val counts: Counts, val sorts: List<Sort>, val relaxed: Map<Facet, Int>, val missing: String?)
internal val LIST_ORDER = Sort.NEW
internal val Selection.sieves get() = filter.active > 0 || sort != LIST_ORDER

/** Rechnet nur, solange etwas eingegrenzt ist oder jemand das Filterblatt offen hat. Sonst bleibt die Liste, wie sie immer war, und kostet nichts. */
@Composable
internal fun rememberSieved(library: Library, kind: Kind, category: String?, nav: NavViewModel, open: Boolean): Sieved? {
    val wish = if (kind == Kind.MOVIE) nav.movieWish else nav.seriesWish
    val wanted = open || wish.sieves; val child = appGraph().user.active.child
    val index by rememberIndex(library, wanted)
    val seen = rememberSeen(); val covered = LocalCovered.current; val page = "liste ${kind.name}"
    val sieved by produceState(nav.kept[page] as? Sieved, index, category, wish, seen, wanted, covered) {
        if (!wanted) { value = null; nav.kept -= page; return@produceState }
        val i = index ?: return@produceState
        if (covered) return@produceState
        value = withContext(Dispatchers.Default) {
            val context = currentCoroutineContext()
            i.all(kind, category).view(wish.filter, wish.sort, seen, Int.MAX_VALUE) { context.ensureActive() }.let { v -> Sieved(category, wish, v.hits.map { it.movie?.id ?: it.series!!.id }, v.total, v.counts, v.sorts, v.relaxed, if (child || kind != Kind.MOVIE) null else missing(wish.filter, v.open)) }
        }.also { nav.kept[page] = it }
    }
    return sieved
}

// ---- Personen und Reihen ----

/** Alles mit dieser Person, Neueres zuerst; null, solange gesucht wird. */
internal class Role(val hits: List<Hit>, val known: Int)
@Composable
internal fun rememberRoles(name: String, library: Library, nav: NavViewModel): Role? {
    val index by rememberIndex(library); val page = "person $name"
    val roles by produceState(nav.kept[page] as? Role, index, name) {
        val i = index ?: return@produceState
        nav.kept.keys.removeAll { it.startsWith("person ") && it != page }
        value = withContext(Dispatchers.Default) { Role(i.with(name).view(sort = Sort.YEAR).hits, i.withPeople) }.also { nav.kept[page] = it }
    }
    val role = roles ?: return null
    return remember(role, library) { Role(role.hits.filter { h -> h.movie?.let { it.id in library.movieById } ?: h.series?.let { it.id in library.seriesById } ?: false }, role.known) }
}

/** Themenreihen, einmal am Tag zusammengestellt. Beim Öffnen der App wartet das, bis die Startseite steht. */
@Composable
internal fun themeRows(library: Library, nav: NavViewModel, covered: Boolean, wait: Long = 1_500): List<ThemeRow> {
    val graph = appGraph(); val finder = graph.finds ?: return emptyList()
    val user by graph.user.data.whileSeen()
    LaunchedEffect(library, covered) {
        val today = LocalDate.now(); val day = today.toEpochDay()
        if (covered || nav.themes?.fits(library, day) == true) return@LaunchedEffect
        delay(wait)
        nav.themes = Themes(library, day, finder.shelves(library, graph.user.data.value, today))
        // Am Fernseher ist der Speicher knapp: Auf der Startseite braucht das Verzeichnis danach niemand mehr.
        if (app.meinplayer.BuildConfig.TV && nav.tab != Tab.SEARCH) finder.forget()
    }
    val themes = nav.themes ?: return emptyList()
    return remember(themes, library, user.dismissed) { themes.rows(library, user) }
}
