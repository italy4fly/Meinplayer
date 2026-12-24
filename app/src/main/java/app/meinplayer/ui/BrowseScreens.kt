package app.meinplayer.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.meinplayer.R
import app.meinplayer.core.ContentType
import app.meinplayer.core.LiveChannel
import app.meinplayer.core.Movie
import app.meinplayer.core.Series
import app.meinplayer.data.Keys
import app.meinplayer.data.Library
import app.meinplayer.data.Progress
import app.meinplayer.data.UserData
import app.meinplayer.graph
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

const val FAVORITES = "favorites"
private val screenPadding = PaddingValues(bottom = 24.dp)

// ---- Start ----

private data class Resume(val key: String, val progress: Progress, val movie: Movie?, val series: Series?)

/** Angefangene Filme und je Serie die zuletzt gesehene Folge. */
private fun resumeList(library: Library, user: UserData): List<Resume> = user.progress.entries
    .sortedByDescending { it.value.updatedAt }
    .mapNotNull { (key, p) ->
        val seriesId = p.seriesId
        if (seriesId != null && p.updatedAt <= (user.hiddenSeries[seriesId] ?: 0)) null
        else if (seriesId != null) library.seriesById[seriesId]?.let { Resume(key, p, null, it) }
        else library.movieById[key.substringAfter(':').toIntOrNull()]?.takeIf { !p.finished && p.positionMs > 30_000 }?.let { Resume(key, p, it, null) }
    }
    .distinctBy { it.series?.let { s -> "s${s.id}" } ?: it.key }
    .take(15)

@Composable
fun HomeScreen(library: Library, nav: NavViewModel) {
    val graph = LocalContext.current.graph
    val user by graph.user.data.collectAsStateWithLifecycle()
    val resume = remember(library, user.progress, user.hiddenSeries) { resumeList(library, user) }
    val favorites = remember(library, user.favorites) { user.favorites.mapNotNull { library.channelByKey[it.removePrefix("live:")] } }
    val recent = remember(library, user.recentChannels) { user.recentChannels.mapNotNull(library.channelByKey::get) }
    val myList = remember(library, user.favorites) {
        user.favorites.mapNotNull { key ->
            val id = key.substringAfter(':').toIntOrNull()
            when {
                key.startsWith("movie:") -> library.movieById[id]
                key.startsWith("series:") -> library.seriesById[id]
                else -> null
            }
        }
    }

    val state = rememberLazyListState()
    // Kommt oben ein neuer Abschnitt dazu, würde die Liste sonst an der alten Stelle kleben und ihn verstecken.
    val sections = listOf(resume.isEmpty(), favorites.isEmpty(), recent.isEmpty(), myList.isEmpty())
    remember(sections) { if (state.firstVisibleItemIndex == 0 && state.firstVisibleItemScrollOffset == 0) state.requestScrollToItem(0); sections }
    LazyColumn(Modifier.fillMaxSize(), state, contentPadding = screenPadding) {
        if (resume.isNotEmpty()) row("Weiterschauen", resume, { it.key }) { r ->
            val subtitle = r.progress.episode?.let { "S${r.progress.season} F$it" + if (r.progress.finished) " gesehen" else "" }
                ?: "noch ${minutes(((r.progress.durationMs - r.progress.positionMs) / 1000).toInt())}"
            PosterCard(
                r.movie?.name ?: r.series!!.name, r.movie?.poster ?: r.series?.poster, subtitle, r.progress.fraction, Modifier.width(116.dp),
                onLongClick = { if (r.series != null) graph.user.hideSeries(r.series.id) else graph.user.clearProgress(r.key) },
            ) { nav.open(r.movie?.let { Screen.MovieDetail(it.id) } ?: Screen.SeriesDetail(r.series!!.id)) }
        }
        if (favorites.isNotEmpty()) row("Lieblingssender", favorites, { it.key }, "Alle", { nav.liveCategory = FAVORITES; nav.browse(Tab.LIVE) }) {
            ChannelTile(it) { graph.player.playLive(it, favorites) }
        }
        if (recent.isNotEmpty()) row("Zuletzt eingeschaltet", recent, { it.key }) { ChannelTile(it) { graph.player.playLive(it, recent) } }
        if (favorites.isEmpty() && recent.isEmpty() && library.channels.isNotEmpty()) {
            val first = library.channels.take(15)
            row("Live-TV", first, { it.key }, "Alle Sender", { nav.liveCategory = null; nav.browse(Tab.LIVE) }) {
                ChannelTile(it) { graph.player.playLive(it, library.channels) }
            }
            item {
                Text(
                    "Tipp: Mit dem Herz neben einem Sender landet er hier auf der Startseite.", Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (myList.isNotEmpty()) row("Meine Liste", myList, { if (it is Movie) "m${it.id}" else "s${(it as Series).id}" }) { entry ->
            if (entry is Movie) MovieCard(entry, user, Modifier.width(116.dp)) { nav.open(Screen.MovieDetail(entry.id)) }
            else SeriesCard(entry as Series, Modifier.width(116.dp)) { nav.open(Screen.SeriesDetail(entry.id)) }
        }
        if (library.movies.isNotEmpty()) row("Neue Filme", library.movies.take(20), { it.id }, "Alle", { nav.movieCategory = null; nav.browse(Tab.MOVIES) }) {
            MovieCard(it, user, Modifier.width(116.dp)) { nav.open(Screen.MovieDetail(it.id)) }
        }
        if (library.series.isNotEmpty()) row("Neue Serien & Folgen", library.series.take(20), { it.id }, "Alle", { nav.seriesCategory = null; nav.browse(Tab.SERIES) }) {
            SeriesCard(it, Modifier.width(116.dp)) { nav.open(Screen.SeriesDetail(it.id)) }
        }
    }
}

private fun <T> LazyListScope.row(
    title: String, items: List<T>, key: (T) -> Any, action: String? = null, onAction: () -> Unit = {}, card: @Composable (T) -> Unit,
) = item(key = title) {
    Column {
        SectionTitle(title, action = action, onAction = onAction)
        val state = rememberLazyListState()
        val first = items.firstOrNull()?.let(key)
        // Neues landet links; wer am Anfang steht, soll es auch sehen.
        remember(first) { if (state.firstVisibleItemIndex == 0 && state.firstVisibleItemScrollOffset == 0) state.requestScrollToItem(0); first }
        LazyRow(state = state, contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            items(items, key = key) { card(it) }
        }
    }
}

@Composable
private fun ChannelTile(channel: LiveChannel, onClick: () -> Unit) {
    val now = rememberNow()
    val current = rememberPrograms(channel).firstOrNull { now in it.start until it.end }
    Column(Modifier.width(128.dp).clip(RoundedCornerShape(12.dp)).clickable(onClick = onClick)) {
        ChannelLogo(channel, Modifier.size(width = 128.dp, height = 76.dp))
        Text(channel.name, Modifier.padding(top = 6.dp, start = 2.dp), style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(
            current?.title.orEmpty(), Modifier.padding(start = 2.dp, bottom = 4.dp), style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun MovieCard(movie: Movie, user: UserData, modifier: Modifier = Modifier, onClick: () -> Unit) =
    PosterCard(movie.name, movie.poster, movie.year?.toString(), user.progress[Keys.movie(movie.id)]?.fraction, modifier, onClick = onClick)

@Composable
private fun SeriesCard(series: Series, modifier: Modifier = Modifier, onClick: () -> Unit) =
    PosterCard(series.name, series.poster, series.year?.toString() ?: series.genre, null, modifier, onClick = onClick)

// ---- Live-TV ----

@Composable
fun LiveScreen(library: Library, nav: NavViewModel) {
    val graph = LocalContext.current.graph
    val user by graph.user.data.collectAsStateWithLifecycle()
    val play by graph.player.state.collectAsStateWithLifecycle()
    val category = nav.liveCategory
    val channels = remember(library, category, if (category == FAVORITES) user.favorites else null) {
        when (category) {
            null -> library.channels
            FAVORITES -> user.favorites.mapNotNull { library.channelByKey[it.removePrefix("live:")] }
            else -> library.channels.filter { category in it.categoryIds }
        }
    }
    val state = rememberLazyListState()
    ScrollToTopOnChange(category, nav.jumps[Tab.LIVE]) { state.scrollToItem(0) }
    Column(Modifier.fillMaxSize()) {
        CategoryChips(library.liveCategories, category, listOf(FAVORITES to "♥ Favoriten")) { nav.liveCategory = it }
        if (channels.isEmpty()) {
            if (category == FAVORITES) Message(R.drawable.ic_favorite_border, "Noch keine Lieblingssender", "Tippe bei einem Sender auf das Herz, dann steht er hier und auf der Startseite.", action = "Alle Sender") { nav.liveCategory = null }
            else Message(R.drawable.ic_live, "Keine Sender in dieser Kategorie", null, action = "Alle Sender") { nav.liveCategory = null }
        } else LazyColumn(Modifier.fillMaxSize(), state, contentPadding = screenPadding) {
            items(channels, key = { it.key }) { c ->
                ChannelRow(
                    c, Keys.live(c.key) in user.favorites, playing = play.item?.key == Keys.live(c.key),
                    onFavorite = { graph.user.toggleFavorite(Keys.live(c.key)) }, onGuide = { nav.open(Screen.Guide(c.key)) },
                ) { graph.player.playLive(c, channels) }
            }
        }
    }
}

/** Springt nur bei einem echten Wechsel nach oben, nicht beim Zurückkehren auf die Seite. */
@Composable
private fun ScrollToTopOnChange(category: String?, jumps: Int?, scroll: suspend () -> Unit) {
    val wanted = "$category#${jumps ?: 0}"
    // Gespeichert, weil der Wechsel auch von der Startseite aus passieren kann, während diese Liste gar nicht da ist.
    var shown by rememberSaveable { mutableStateOf(wanted) }
    LaunchedEffect(wanted) { if (shown != wanted) { scroll(); shown = wanted } }
}

// ---- Filme & Serien ----

@Composable
fun MoviesScreen(library: Library, nav: NavViewModel) {
    val user by LocalContext.current.graph.user.data.collectAsStateWithLifecycle()
    val category = nav.movieCategory
    val movies = remember(library, category) { if (category == null) library.movies else library.movies.filter { category in it.categoryIds } }
    val state = rememberLazyGridState()
    ScrollToTopOnChange(category, nav.jumps[Tab.MOVIES]) { state.scrollToItem(0) }
    Column(Modifier.fillMaxSize()) {
        CategoryChips(library.movieCategories, category) { nav.movieCategory = it }
        if (movies.isEmpty()) Message(R.drawable.ic_movie, "Keine Filme gefunden", "Unter Einstellungen → Kategorien kannst du weitere freigeben.", action = "Kategorien") { nav.open(Screen.Categories(ContentType.MOVIE)) }
        else LazyVerticalGrid(GridCells.Adaptive(108.dp), Modifier.fillMaxSize(), state, gridPadding, verticalArrangement = Arrangement.spacedBy(12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            items(movies, key = { it.id }) { m -> MovieCard(m, user) { nav.open(Screen.MovieDetail(m.id)) } }
        }
    }
}

private val gridPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 24.dp)

@Composable
fun SeriesScreen(library: Library, nav: NavViewModel) {
    val category = nav.seriesCategory
    val series = remember(library, category) { if (category == null) library.series else library.series.filter { category in it.categoryIds } }
    val state = rememberLazyGridState()
    ScrollToTopOnChange(category, nav.jumps[Tab.SERIES]) { state.scrollToItem(0) }
    Column(Modifier.fillMaxSize()) {
        CategoryChips(library.seriesCategories, category) { nav.seriesCategory = it }
        if (series.isEmpty()) Message(R.drawable.ic_series, "Keine Serien gefunden", "Unter Einstellungen → Kategorien kannst du weitere freigeben.", action = "Kategorien") { nav.open(Screen.Categories(ContentType.SERIES)) }
        else LazyVerticalGrid(GridCells.Adaptive(108.dp), Modifier.fillMaxSize(), state, gridPadding, verticalArrangement = Arrangement.spacedBy(12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            items(series, key = { it.id }) { s -> SeriesCard(s) { nav.open(Screen.SeriesDetail(s.id)) } }
        }
    }
}

// ---- Suche ----

@Composable
fun SearchScreen(library: Library, nav: NavViewModel) {
    val graph = LocalContext.current.graph
    val user by graph.user.data.collectAsStateWithLifecycle()
    val keyboard = LocalSoftwareKeyboardController.current
    val focus = remember { FocusRequester() }
    val query = nav.query
    val hits by produceState<Pair<String, Library.Hits>?>(null, library, query) {
        if (query.isBlank()) { value = null; return@produceState }
        delay(120)
        value = query to withContext(Dispatchers.Default) { library.search(query) }
    }
    LaunchedEffect(Unit) { if (query.isBlank()) focus.requestFocus() }
    Column(Modifier.fillMaxSize()) {
        OutlinedTextField(
            query, { nav.query = it }, Modifier.fillMaxWidth().padding(horizontal = 16.dp).focusRequester(focus), singleLine = true, shape = CircleShape,
            placeholder = { Text("Sender, Filme, Serien") }, leadingIcon = { AppIcon(R.drawable.ic_search, null) },
            trailingIcon = { if (query.isNotEmpty()) ActionIcon(R.drawable.ic_close, "Suche löschen") { nav.query = "" } },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search), keyboardActions = KeyboardActions(onSearch = { keyboard?.hide() }),
        )
        val h = hits?.second
        when {
            h == null -> Message(R.drawable.ic_search, "Wonach ist dir heute?", "Die Suche findet Sender, Filme und Serien gleichzeitig.")
            h.isEmpty -> Message(R.drawable.ic_search, "Nichts gefunden für „$query“", "Prüfe die Schreibweise oder versuche es mit weniger Wörtern.")
            // Neue Suche, neue Liste: sonst bliebe sie auf halber Höhe stehen.
            else -> key(hits?.first) { LazyColumn(Modifier.fillMaxSize(), contentPadding = screenPadding) {
                if (h.movies.isNotEmpty()) row("Filme", h.movies, { it.id }) { MovieCard(it, user, Modifier.width(116.dp)) { nav.open(Screen.MovieDetail(it.id)) } }
                if (h.series.isNotEmpty()) row("Serien", h.series, { it.id }) { SeriesCard(it, Modifier.width(116.dp)) { nav.open(Screen.SeriesDetail(it.id)) } }
                if (h.channels.isNotEmpty()) {
                    item(key = "sender") { SectionTitle("Sender") }
                    items(h.channels, key = { "c" + it.key }) { c ->
                        ChannelRow(c, Keys.live(c.key) in user.favorites, false, { graph.user.toggleFavorite(Keys.live(c.key)) }, { nav.open(Screen.Guide(c.key)) }) {
                            keyboard?.hide()
                            graph.player.playLive(c, h.channels)
                        }
                    }
                }
            } }
        }
    }
}
