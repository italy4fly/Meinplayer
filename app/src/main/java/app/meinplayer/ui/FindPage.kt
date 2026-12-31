package app.meinplayer.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.meinplayer.R
import app.meinplayer.core.Names
import app.meinplayer.core.search.Completion
import app.meinplayer.core.search.Filter
import app.meinplayer.core.search.Hit
import app.meinplayer.core.search.Kind
import app.meinplayer.core.search.Mood
import app.meinplayer.core.search.SearchIndex
import app.meinplayer.core.search.Sort
import app.meinplayer.data.Keys
import app.meinplayer.data.Library
import app.meinplayer.data.UserData
import app.meinplayer.graph
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal val Hit.screen: Screen get() = movie?.let { Screen.MovieDetail(it.id) } ?: series?.let { Screen.SeriesDetail(it.id) } ?: Screen.Guide(channel!!.key)

/** Die neue Suche: verzeiht Tippfehler, schlägt vor und lässt sich eingrenzen. Vor dem Tippen gibt sie Anregungen. */
@Composable
fun FindPage(library: Library, nav: NavViewModel) {
    CountRebuild("Suche")
    val graph = LocalContext.current.graph
    val user by graph.user.data.whileSeen()
    val guide by graph.repository.programGuide.state.collectAsStateWithLifecycle()
    val keyboard = LocalSoftwareKeyboardController.current
    val focus = remember { FocusRequester() }
    val query = nav.query; val wish = nav.wish
    // Kommt der Text aus einem Vorschlag, gehört der Strich ans Ende und nicht dorthin, wo zuletzt getippt wurde.
    var at by remember(nav) { mutableStateOf(TextRange(query.length)) }
    var composing by remember { mutableStateOf<TextRange?>(null) }
    val field = TextFieldValue(query, TextRange(at.start.coerceAtMost(query.length), at.end.coerceAtMost(query.length)), composing?.takeIf { it.max <= query.length })
    var most by rememberSaveable(query, wish.toString()) { mutableIntStateOf(PAGE) }
    var sheet by rememberSaveable { mutableStateOf(false) }
    val index by rememberIndex(library)
    val seen = rememberSeen()
    val found = rememberFinds(library, nav, index, seen, most)
    val shows = rememberShows(library, nav, replay = true)
    val nothingAsked = query.isBlank() && wish.filter.active == 0
    LaunchedEffect(Unit) { if (nothingAsked) focus.requestFocus() }
    fun done() { keyboard?.hide(); nav.suggesting = false }
    fun keep() { done(); if (query.isNotBlank()) graph.reminders.searched(query) }
    // Gemerkt wird, was gemeint war, und nicht die drei Buchstaben davor.
    fun ask(text: String) { nav.query = text; at = TextRange(text.length); composing = null; done(); graph.reminders.searched(text) }
    fun change(w: Selection) { done(); nav.wish = w }
    fun open(h: Hit) { keep(); nav.open(h.screen) }

    Column(Modifier.fillMaxSize().imePadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
            OutlinedTextField(
                field, { val typed = it.text != query; at = it.selection; composing = it.composition; if (typed) { nav.query = it.text; nav.suggesting = true } }, Modifier.weight(1f).focusRequester(focus), singleLine = true, shape = CircleShape,
                placeholder = { Text("Titel, Person, Genre", maxLines = 1, overflow = TextOverflow.Ellipsis) }, leadingIcon = { AppIcon(R.drawable.ic_search, null) },
                trailingIcon = { if (query.isNotEmpty()) ActionIcon(R.drawable.ic_close, "Suche löschen") { nav.query = ""; nav.suggesting = false; focus.requestFocus() } },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search), keyboardActions = KeyboardActions(onSearch = { keep() }), colors = fieldColors(),
            )
            FilterButton(wish.filter.active + if (wish.sort != Sort.BEST) 1 else 0) { keyboard?.hide(); sheet = true }
        }
        val f = found?.takeIf { !nothingAsked }
        WishChips(wish.pressed(query, Sort.BEST), if (f == null || f.total == 0) emptyList() else handy(wish, f.counts, f.total, query, Sort.BEST), Modifier.padding(top = 8.dp), ::change)
        if (nothingAsked) return@Column Inspiration(library, index, nav, guide.version, ::ask) { change(Selection(Filter(moods = setOf(it)))) }
        if (f == null) return@Column Quietly("Einen Moment …")

        // Nach Genres lässt sich das Fernsehprogramm nicht eingrenzen: Dann gehört es auch nicht dazwischen.
        val television = query.isNotBlank() && wish.filter.copy(kinds = emptySet()).active == 0 && (wish.filter.kinds.isEmpty() || Kind.CHANNEL in wish.filter.kinds)
        val tv = shows?.takeIf { television }
        val waiting = guide.loading || !guide.opened
        if (f.total == 0 && f.sieved) return@Column NothingLeft(wish, Sort.BEST, f.relaxed, f.missing, onChange = ::change)
        if (f.total == 0 && tv?.hits?.isEmpty() == true && (waiting || !tv.replays.orEmpty().any() && tv.replays != null)) return@Column Message(
            R.drawable.ic_search, (if (waiting) "Noch nichts" else "Nichts") + " gefunden für „${f.query}“",
            if (waiting) "Das Fernsehprogramm lädt noch. Sendungen erscheinen hier, sobald es da ist." else "Versuche es mit weniger Wörtern. ${if (guide.loadedAt == 0L) "Das Fernsehprogramm ist gerade nicht erreichbar." else honest(f.known)}", modifier = Modifier.verticalScroll(rememberScrollState()).padding(bottom = LocalBelow.current), action = "Lieber stöbern",
        ) { keyboard?.hide(); nav.query = ""; nav.suggesting = false }
        // Hier sucht gerade niemand im Fernsehprogramm, weil ein Filter es ausschliesst. Ohne das bliebe die Seite einfach leer.
        if (f.total == 0 && !television) return@Column Message(
            R.drawable.ic_search, "Nichts gefunden für „${f.query}“", "Es ist noch etwas eingegrenzt.", modifier = Modifier.verticalScroll(rememberScrollState()).padding(bottom = LocalBelow.current), action = "Überall suchen",
        ) { change(Selection(sort = wish.sort)) }
        // Neue Suche, neue Liste: sonst bliebe sie auf halber Höhe stehen.
        key(f.query, f.wish) {
            val list = rememberLazyListState()
            // Wer blättert, ist fertig mit Tippen.
            LaunchedEffect(list) { snapshotFlow { list.isScrollInProgress }.collect { if (it) keyboard?.hide() } }
            // „rtl“ meint den Sender und nicht den Film, in dem es irgendwo vorkommt.
            val channelsFirst = remember(f) { f.query.isNotBlank() && Names.searchable(f.query).trim().let { q -> f.channels.any { Names.searchable(it.name).startsWith(q) } } }
            var all by rememberSaveable { mutableStateOf(false) }
            CompositionLocalProvider(LocalNow provides rememberUpdatedState(rememberNow())) { BoxWithConstraints(Modifier.fillMaxSize()) {
                val cell = posterCell(graph.user.active.child); val columns = ((maxWidth - 32.dp + 12.dp) / (cell + 12.dp)).toInt().coerceAtLeast(2)
                LazyColumn(Modifier.fillMaxSize(), list, contentPadding = screenPadding()) {
                    if (nav.suggesting) items(f.completions, key = { "v ${it.type} ${it.label} ${it.hit?.key}" }, contentType = { "vorschlag" }) { c -> Suggested(c) { c.hit?.let(::open) ?: ask(c.text) } }
                    // Die Treffer gelten schon der richtigen Schreibweise. Wer sie antippt, übernimmt sie ins Feld.
                    if (f.meant != null) item(key = "meintest") { Meant(f.meant) { ask(f.meant) } }
                    fun channels() { if (f.channels.isNotEmpty()) {
                        item(key = "sender") { SectionTitle("Sender") }
                        items(f.channels, key = { it.key }, contentType = { "sender" }) { h -> val c = h.channel!!
                            ChannelRow(c, Keys.live(c.key) in user.favorites, false, { graph.user.toggleFavorite(Keys.live(c.key)) }, { open(h) }) { keep(); graph.player.playLive(c, library.channels) }
                        }
                    } }
                    if (channelsFirst) channels()
                    for (kind in listOf(Kind.MOVIE, Kind.SERIES)) {
                        titles(kind, f, columns, user, { change(wish.copy(filter = wish.filter.copy(kinds = setOf(kind)))) }, { most += PAGE }, ::open)
                        if (kind == Kind.MOVIE && f.missing != null) item(key = "offen") { if (f.movies.isEmpty()) SectionTitle(kind.label); Quietly(f.missing) }
                    }
                    // Wer nach Personen sucht, soll wissen, dass diese Liste nie ganz vollständig ist.
                    if (f.because.isNotEmpty()) item(key = "ehrlich") { Quietly(honest(f.known)) }
                    // Meist steht es im selben Augenblick fest: Nur wenn es dauert, steht hier, worauf man wartet.
                    if (tv != null && tv.hits == null) item(key = "sucht") { SectionTitle("Im Fernsehen"); Quietly("Sucht im Programm …") }
                    else if (!tv?.hits.isNullOrEmpty()) {
                        val shown = tv!!.hits!!
                        item(key = "fernsehen") { SectionTitle("Im Fernsehen") }
                        items(if (all) shown else shown.take(FEW), key = { "p" + it.channel.key + it.program.start }, contentType = { "sendung" }) { TvHit(it, library, nav) { keep() } }
                        if (!all && shown.size > FEW) item(key = "mehr") { More("Alle ${shown.size} Sendungen zeigen") { all = true; keyboard?.hide() } }
                    } else if (tv != null && guide.loading) item(key = "laedt") { Quietly("Das Fernsehprogramm lädt noch. Sendungen erscheinen hier, sobald es da ist.") }
                    if (!channelsFirst) channels()
                    // Kommt als Letztes, weil der Anbieter dafür gefragt werden muss: Weiter oben schöbe es alles andere unter dem Finger weg.
                    if (!tv?.replays.isNullOrEmpty()) {
                        item(key = "nachholen") { SectionTitle("Zum Nachschauen") }
                        items(tv!!.replays!!, key = { "r" + it.channel.key + it.program.start }, contentType = { "sendung" }) { TvHit(it, library, nav) { keep() } }
                    }
                }
            } }
        }
    }
    if (sheet) {
        // Ohne Suche und ohne Filter gelten die Zahlen für alles.
        val all by produceState<app.meinplayer.core.search.View?>(null, index, seen, nothingAsked, wish) { val i = index; value = if (i != null && nothingAsked) withContext(Dispatchers.Default) { i.everything.view(wish.filter, wish.sort, seen, 0) } else null }
        val counts = if (nothingAsked) all?.counts else found?.counts
        FilterSheet(wish, Sort.BEST, query, counts, (if (nothingAsked) all?.sorts else found?.sorts).orEmpty(), (if (nothingAsked) all?.total else found?.total) ?: 0, { nav.wish = it }) { sheet = false }
    }
}
private const val PAGE = 120

/** Eine Reihe je Art; ist nur nach dieser gefragt, füllt sie als Raster die Seite. */
private fun LazyListScope.titles(kind: Kind, f: Finds, columns: Int, user: UserData, onAll: () -> Unit, onMore: () -> Unit, onOpen: (Hit) -> Unit) {
    val hits = if (kind == Kind.MOVIE) f.movies else f.series
    if (hits.isEmpty()) return
    val count = f.count(kind)
    if (!f.single) return row(kind.label, hits, { it.key }, if (count > hits.size || hits.size > columns) "Alle ${grouped(count)}" else null, onAll) { HitCard(it, f.because[it.key], user, Modifier.width(posterWidth)) { onOpen(it) } }
    item(key = kind.label) { SectionTitle(kind.label + "  ·  " + grouped(count)) }
    hits.chunked(columns).let { rows -> items(rows, key = { "z" + it[0].key }, contentType = { "zeile" }) { line ->
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp), Arrangement.spacedBy(12.dp)) {
            line.forEach { h -> HitCard(h, f.because[h.key], user, Modifier.weight(1f)) { onOpen(h) } }
            repeat(columns - line.size) { Spacer(Modifier.weight(1f)) }
        }
    } }
    if (count > hits.size) item(key = "weiter") { More("Weitere Titel zeigen", onMore) }
}

@Composable
private fun HitCard(h: Hit, because: String?, user: UserData, modifier: Modifier, onClick: () -> Unit) {
    val m = h.movie; val s = h.series
    PosterCard(h.name, m?.poster ?: s?.poster, because ?: (m?.year ?: s?.year)?.toString() ?: s?.genre, m?.let { user.progress[Keys.movie(it.id)]?.fraction }, modifier, onClick = onClick)
}

/** Ein Vorschlag führt weiter: ein Titel gleich auf seine Seite, alles andere zu seinen Treffern. */
@Composable
private fun Suggested(c: Completion, onClick: () -> Unit) = Row(Modifier.fillMaxWidth().clickable(onClick = onClick).heightIn(min = 48.dp).padding(horizontal = 24.dp, vertical = 8.dp), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
    AppIcon(c.icon, null, Modifier.size(20.dp), MaterialTheme.colorScheme.onSurfaceVariant)
    Text(c.label, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
    Text(c.about, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
}

internal val Completion.icon get() = when (type) {
    Completion.Type.TITLE -> when (hit?.kind) { Kind.SERIES -> R.drawable.ic_series; Kind.CHANNEL -> R.drawable.ic_live; else -> R.drawable.ic_movie }
    Completion.Type.PERSON -> R.drawable.ic_person; Completion.Type.TIME -> R.drawable.ic_schedule; Completion.Type.GENRE, Completion.Type.MOOD -> R.drawable.ic_search
}
/** Was dahintersteht, in einem Wort. */
internal val Completion.about get() = when (type) {
    Completion.Type.TITLE -> when (hit?.kind) { Kind.SERIES -> "Serie"; Kind.CHANNEL -> "Sender"; else -> hit?.movie?.year?.toString() ?: "Film" }
    else -> titles(count)
}

@Composable
private fun Meant(text: String, onClick: () -> Unit) = Row(Modifier.padding(horizontal = 4.dp).clip(CircleShape).clickable(onClickLabel = "Schreibweise übernehmen", onClick = onClick).heightIn(min = 48.dp).padding(horizontal = 12.dp), Arrangement.spacedBy(4.dp), Alignment.CenterVertically) {
    Text("Meintest du", style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Text("„$text“?", style = MaterialTheme.typography.titleMedium, color = quietAccent, maxLines = 1, overflow = TextOverflow.Ellipsis)
}

/** Noch nichts gefragt: zuletzt Gesuchtes, Stimmungen, was im Fernsehen kommt, und Themenreihen. */
@Composable
private fun Inspiration(library: Library, index: SearchIndex?, nav: NavViewModel, version: Any, onAsk: (String) -> Unit, onMood: (Mood) -> Unit) {
    val graph = LocalContext.current.graph
    val notes by graph.reminders.notes.collectAsStateWithLifecycle()
    val child = graph.user.active.child; val keyboard = LocalSoftwareKeyboardController.current
    val recent = if (child) emptyList() else notes.searches[notes.active].orEmpty()
    val moods = rememberMoods(library, index)
    val ideas by produceState(emptyList<String>(), library, version) {
        value = withContext(Dispatchers.Default) {
            val now = System.currentTimeMillis() / 1000
            (if (child) KIDS_IDEAS else IDEAS).filter { graph.repository.programSearch.find(it, library.channels, version, now, 1).isNotEmpty() }.take(5)
        }
    }
    // Die ersten drei stehen schon auf der Startseite: Hier kommen zuerst die anderen.
    val themes = themeRows(library, nav, LocalCovered.current, 0).let { (it.drop(3) + it.take(3)).take(4) }
    val now = rememberNow()
    val list = rememberLazyListState()
    LaunchedEffect(list) { snapshotFlow { list.isScrollInProgress }.collect { if (it) keyboard?.hide() } }
    LazyColumn(Modifier.fillMaxSize(), list, contentPadding = screenPadding()) {
        if (recent.isNotEmpty()) item(key = "zuletzt") {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                SectionTitle("Zuletzt gesucht", Modifier.weight(1f))
                TextButton({ graph.reminders.forgetSearches() }, Modifier.padding(top = 12.dp, end = 8.dp)) { Text("Löschen", color = quietAccent) }
            }
            Words(recent, onAsk)
        }
        if (moods.isNotEmpty()) item(key = "stimmung") { SectionTitle("Wonach ist dir?"); Words(moods.map { it.label }) { label -> onMood(moods.first { it.label == label }) } }
        item(key = "erinnerungen") { RemindersCard(notes.coming(notes.active, now).size, if (recent.isEmpty() && moods.isEmpty()) 16.dp else 24.dp) { nav.open(Screen.Reminders) } }
        // Zuunterst, weil sie erst einen Moment später feststehen: Weiter oben schöben sie alles andere unter dem Finger weg.
        val fresh = ideas.filterNot { i -> recent.any { it.equals(i, true) } }
        if (fresh.isNotEmpty()) item(key = "kommt") { SectionTitle("Kommt im Fernsehen"); Words(fresh, onAsk) }
        themes.forEach { t -> row(t.title, t.titles, { it.key }, note = t.note) { x -> PosterCard(x.name, x.poster, x.year?.toString(), null, Modifier.width(posterWidth)) { keyboard?.hide(); nav.open(x.movie?.let { Screen.MovieDetail(it.id) } ?: Screen.SeriesDetail(x.series!!.id)) } } }
    }
}

/** Alles, was von einer Person bekannt ist, und die Ehrlichkeit, dass das nicht alles sein muss. */
@Composable
internal fun PersonPage(name: String, library: Library, nav: NavViewModel) {
    val graph = LocalContext.current.graph
    if (graph.finds == null) return
    val user by graph.user.data.whileSeen()
    val role = rememberRoles(name, library, nav)
    LazyVerticalGrid(GridCells.Adaptive(posterCell(graph.user.active.child)), Modifier.fillMaxSize(), contentPadding = gridPadding(), verticalArrangement = Arrangement.spacedBy(12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        item(key = "person", span = { GridItemSpan(maxLineSpan) }) {
            Column(Modifier.padding(bottom = 8.dp), Arrangement.spacedBy(6.dp)) {
                Text(name, Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineMedium)
                Text(
                    if (role == null) "Einen Moment …" else (if (role.hits.isEmpty()) "Dazu ist noch kein Titel bekannt. " else "${titles(role.hits.size)} bekannt. ") + honest(role.known),
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        items(role?.hits.orEmpty(), key = { it.key }) { h ->
            val y = (h.movie?.year ?: h.series?.year)?.toString()
            PosterCard(h.name, h.movie?.poster ?: h.series?.poster, if (h.series != null) listOfNotNull("Serie", y).joinToString("  ·  ") else y, h.movie?.let { user.progress[Keys.movie(it.id)]?.fraction }) { nav.follow(h.screen) }
        }
    }
}
