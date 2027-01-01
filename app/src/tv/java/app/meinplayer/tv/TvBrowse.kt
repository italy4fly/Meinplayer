package app.meinplayer.tv

import app.meinplayer.ui.pane
import app.meinplayer.playback.KidsGate
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import app.meinplayer.core.search.Kind
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.meinplayer.Graph
import app.meinplayer.R
import app.meinplayer.core.Category
import app.meinplayer.core.ContentType
import app.meinplayer.core.KidsPolicy
import app.meinplayer.core.LiveChannel
import app.meinplayer.data.Keys
import app.meinplayer.data.Library
import app.meinplayer.graph
import app.meinplayer.ui.Bar
import app.meinplayer.ui.ChannelLogo
import app.meinplayer.ui.FAVORITES
import app.meinplayer.ui.NavViewModel
import app.meinplayer.ui.Screen
import app.meinplayer.ui.clock
import app.meinplayer.ui.rememberNow
import app.meinplayer.ui.rememberPrograms
import app.meinplayer.ui.whileSeen
import kotlinx.coroutines.delay

internal fun channelActions(c: LiveChannel, favorites: List<String>, graph: Graph, nav: NavViewModel): List<TvAction> {
    val on = Keys.live(c.key) in favorites
    return listOf(
        TvAction(if (on) R.drawable.ic_favorite else R.drawable.ic_favorite_border, if (on) "Aus Favoriten entfernen" else "Zu Favoriten hinzufügen") { graph.user.toggleFavorite(Keys.live(c.key)) },
        TvAction(R.drawable.ic_schedule, if (c.archive != null) "Programm und Rückblick" else "Programm") { nav.open(Screen.Guide(c.key)) },
    )
}

internal fun listAction(key: String, favorites: List<String>, graph: Graph) = (key in favorites).let { on ->
    TvAction(if (on) R.drawable.ic_favorite else R.drawable.ic_favorite_border, if (on) "Aus „Meine Liste“ entfernen" else "Auf „Meine Liste“ setzen") { graph.user.toggleFavorite(key) }
}

/** Links die Kategorien: Es genügt, darüberzufahren, rechts erscheint gleich der Inhalt. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun CategoryColumn(entries: List<Pair<String?, String>>, selected: String?, group: Group, width: Dp, onSelect: (String?) -> Unit) {
    var aimed by remember { mutableStateOf(selected) }
    LaunchedEffect(aimed) { if (aimed != selected) { delay(220); onSelect(aimed) } }
    group.last = "kat/${selected.orEmpty()}"
    val state = rememberLazyListState((entries.indexOfFirst { it.first == selected } - 3).coerceAtLeast(0))
    CompositionLocalProvider(LocalBringIntoViewSpec provides Middle) {
        FocusArea(group) { area ->
            // Wer schnell nach rechts weitergeht, meint schon die neue Kategorie.
            LazyColumn(area.onFocusChanged { if (!it.hasFocus && aimed != selected) onSelect(aimed) }.width(width).fillMaxHeight(), state, PaddingValues(vertical = EdgeY), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                items(entries, key = { it.first.orEmpty() }) { (id, name) ->
                    TvLine("kat/${id.orEmpty()}", selected = id == selected, onFocus = { aimed = id }, onClick = { onSelect(id) }, padding = PaddingValues(horizontal = 12.dp, vertical = 9.dp)) {
                        Text(name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}

private fun named(all: String, categories: List<Category>) = listOf<Pair<String?, String>>(null to all) + categories.map { it.id to it.name }

internal fun channelsOf(library: Library, category: String?, favorites: List<String>) = when (category) {
    null -> library.channels
    FAVORITES -> favorites.mapNotNull { library.channelByKey[it.removePrefix("live:")] }
    else -> library.channels.filter { category in it.categoryIds }
}

/** Kategorien und Sender nebeneinander – auf der Live-Seite und über dem laufenden Bild dieselbe Bedienung. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun ChannelColumns(
    library: Library, category: String?, onCategory: (String?) -> Unit, playing: String?, start: LiveChannel? = null, onFocus: (LiveChannel) -> Unit = {}, onLong: ((LiveChannel) -> Unit)?, onPlay: (LiveChannel, List<LiveChannel>) -> Unit,
) {
    val graph = LocalContext.current.graph
    val user by graph.user.data.whileSeen()
    val channels = remember(library, category, if (category == FAVORITES) user.favorites else null) { channelsOf(library, category, user.favorites) }
    val entries = remember(library) { listOf<Pair<String?, String>>(null to "Alle Sender", FAVORITES to "♥ Favoriten") + library.liveCategories.map { it.id to it.name } }
    val left = remember { Group() }
    val right = remember { Group() }
    val at = start?.let { s -> channels.indexOfFirst { it.key == s.key } } ?: -1
    val state = rememberLazyListState((at - 3).coerceAtLeast(0))
    // Gespeichert: Beim Zurückkommen aus dem Programm soll die Liste nicht nach oben springen.
    var shown by rememberSaveable { mutableStateOf(category.orEmpty()) }
    LaunchedEffect(category) { if (shown != category.orEmpty()) { shown = category.orEmpty(); state.scrollToItem(0) } }
    right.entry = (channels.getOrNull(at) ?: channels.firstOrNull())?.let { "s/${it.key}" }
    right.Keep(channels, category) { "s/${it.key}" }
    Entry(right.entry ?: "kat/${category.orEmpty()}")
    CategoryColumn(entries, category, left, 176.dp, onCategory)
    if (channels.isEmpty()) Box(Modifier.width(372.dp).fillMaxHeight().padding(24.dp), Alignment.CenterStart) {
        Text(if (category == FAVORITES) "Noch keine Lieblingssender.\n\nHalte bei einem Sender OK gedrückt, dann kannst du ihn hier ablegen." else "Hier ist nichts dabei.", style = MaterialTheme.typography.titleMedium, color = dim())
    } else CompositionLocalProvider(LocalBringIntoViewSpec provides Middle) {
        FocusArea(right) { area ->
            LazyColumn(area.width(372.dp).fillMaxHeight(), state, PaddingValues(vertical = EdgeY), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                items(channels, key = { it.key }) { c ->
                    TvChannelLine(c, library.channelNumber[c.key], "s/${c.key}", playing == Keys.live(c.key), Keys.live(c.key) in user.favorites, { onFocus(c) }, onLong?.let { { it(c) } }) { onPlay(c, channels) }
                }
            }
        }
    }
}

@Composable
fun TvLive(library: Library, nav: NavViewModel, covered: Boolean) {
    val graph = LocalContext.current.graph
    val user by graph.user.data.whileSeen()
    var menu by remember { mutableStateOf<LiveChannel?>(null) }
    var looking by remember { mutableStateOf<LiveChannel?>(null) }
    if (library.channels.isEmpty()) return if (graph.user.active.child) NothingForKids(R.drawable.ic_live) else TvMessage(R.drawable.ic_live, "Keine Sender gefunden", "Unter Einstellungen → Kategorien kannst du weitere freigeben.", "Kategorien") { nav.open(Screen.Categories(ContentType.LIVE)) }
    Row(Modifier.fillMaxSize().padding(start = RailWidth + 10.dp), Arrangement.spacedBy(12.dp)) {
        ChannelColumns(library, nav.liveCategory, { nav.liveCategory = it }, null, null, { looking = it }, { menu = it }) { c, list -> graph.player.playLive(c, list) }
        Box(Modifier.weight(1f).fillMaxHeight().padding(top = EdgeY, end = EdgeX, bottom = EdgeY)) {
            Clock(Modifier.align(Alignment.TopEnd))
            looking?.let { ProgramPanel(it, Modifier.padding(top = 14.dp + 22.dp * LocalDensity.current.fontScale.coerceAtLeast(1f))) }
        }
    }
    menu?.let { c -> TvMenu(c.name, channelActions(c, user.favorites, graph, nav)) { menu = null } }
}

/** Was läuft und was kommt auf dem Sender, auf dem man steht. */
@Composable
private fun ProgramPanel(channel: LiveChannel, modifier: Modifier) {
    val profile = LocalContext.current.graph.user.active
    val programs = rememberPrograms(channel)
    val now = rememberNow()
    val current = programs.firstOrNull { now in it.start until it.end }
    Column(modifier.fillMaxWidth().pane(Panel).padding(16.dp), Arrangement.spacedBy(8.dp)) {
        ChannelLogo(channel, Modifier.size(112.dp, 70.dp))
        if (profile.child && profile.access.daytimeOnly && !KidsPolicy.daytime(now)) Text(KidsGate.BEDTIME, style = MaterialTheme.typography.titleSmall)
        Text(current?.title ?: channel.name, style = MaterialTheme.typography.titleLarge, maxLines = 3, overflow = TextOverflow.Ellipsis)
        if (current != null) {
            Text("${clock(current.start)} – ${clock(current.end)} Uhr", style = MaterialTheme.typography.labelLarge, color = quiet)
            Bar(current.progress(now), Modifier.clip(CircleShape), Color.White.copy(alpha = 0.2f))
            // Mit grosser Schrift bekommt die Beschreibung, was übrig bleibt: Was danach kommt, soll immer ganz da stehen.
            if (current.description.isNotBlank()) Text(current.description, Modifier.weight(1f, false), style = MaterialTheme.typography.bodyMedium, color = dim(), maxLines = 5, overflow = TextOverflow.Ellipsis)
        }
        programs.filter { it.start > now }.take(3).forEach { p ->
            Row(Modifier.fillMaxWidth()) {
                Text(clock(p.start), Modifier.padding(end = 8.dp).widthIn(min = 40.dp), style = MaterialTheme.typography.labelLarge, color = dim())
                Text(p.title, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        Text("OK halten: Favorit und Programm", Modifier.padding(top = 4.dp), style = MaterialTheme.typography.labelMedium, color = dim())
    }
}

@Composable
internal fun NothingForKids(icon: Int) = TvMessage(icon, "Hier ist noch nichts freigegeben.", "Frag Mama oder Papa.")

private class Tile(val key: String, val name: String, val poster: String?, val year: Int?, val screen: Screen)

@Composable
fun TvMovies(library: Library, nav: NavViewModel) {
    val category = nav.movieCategory
    val sieve = rememberTvSieve(library, Kind.MOVIE, category, nav)
    val titles = remember(library, category, sieve?.ids) { (sieve?.ids?.mapNotNull(library.movieById::get) ?: if (category == null) library.movies else library.movies.filter { category in it.categoryIds }).map { Tile(Keys.movie(it.id), it.name, it.poster, it.year, Screen.MovieDetail(it.id)) } }
    TitleGrid(titles, named("Alle Filme", library.movieCategories), category, { nav.movieCategory = it }, nav, R.drawable.ic_movie, "Keine Filme gefunden", ContentType.MOVIE, sieve)
}

@Composable
fun TvSeriesList(library: Library, nav: NavViewModel) {
    val category = nav.seriesCategory
    val sieve = rememberTvSieve(library, Kind.SERIES, category, nav)
    val titles = remember(library, category, sieve?.ids) { (sieve?.ids?.mapNotNull(library.seriesById::get) ?: if (category == null) library.series else library.series.filter { category in it.categoryIds }).map { Tile(Keys.series(it.id), it.name, it.poster, it.year, Screen.SeriesDetail(it.id)) } }
    TitleGrid(titles, named("Alle Serien", library.seriesCategories), category, { nav.seriesCategory = it }, nav, R.drawable.ic_series, "Keine Serien gefunden", ContentType.SERIES, sieve)
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TitleGrid(titles: List<Tile>, entries: List<Pair<String?, String>>, category: String?, onCategory: (String?) -> Unit, nav: NavViewModel, icon: Int, nothing: String, type: ContentType, sieve: TvSieve?) {
    val graph = LocalContext.current.graph
    val user by graph.user.data.whileSeen()
    if (titles.isEmpty() && category == null && sieve?.ids == null) return if (graph.user.active.child) NothingForKids(icon) else TvMessage(icon, nothing, "Unter Einstellungen → Kategorien kannst du weitere freigeben.", "Kategorien") { nav.open(Screen.Categories(type)) }
    val left = remember { Group() }
    val right = remember { Group() }
    val state = rememberLazyGridState()
    var menu by remember { mutableStateOf<Tile?>(null) }
    val mark = sieve?.mark ?: category.orEmpty()
    var shown by rememberSaveable { mutableStateOf(mark) }
    LaunchedEffect(mark) { if (shown != mark) { shown = mark; state.scrollToItem(0) } }
    right.entry = titles.firstOrNull()?.key ?: sieve?.let { "f/filter" }
    // Steht man auf dem Filterknopf, bleibt man dort, auch wenn sich die Liste darunter ändert.
    if (right.last?.startsWith("f/") != true) right.Keep(titles, mark) { it.key }
    Entry(right.entry ?: "kat/${category.orEmpty()}")
    Row(Modifier.fillMaxSize().padding(start = RailWidth + 10.dp), Arrangement.spacedBy(4.dp)) {
        CategoryColumn(entries, category, left, 190.dp, onCategory)
        CompositionLocalProvider(LocalBringIntoViewSpec provides Middle) {
            FocusArea(right) { area ->
                LazyVerticalGrid(
                    GridCells.Fixed(5), area.weight(1f).fillMaxHeight(), state, PaddingValues(start = Room, end = EdgeX, top = EdgeY, bottom = EdgeY),
                    verticalArrangement = Arrangement.spacedBy(18.dp), horizontalArrangement = Arrangement.spacedBy(20.dp),
                ) {
                    if (sieve != null) item("filter", { GridItemSpan(maxLineSpan) }) { sieve.Top(titles.isEmpty()) }
                    items(titles, key = { it.key }) { t ->
                        TvPoster(t.key, t.name, t.poster, Dp.Unspecified, progress = user.progress[t.key]?.fraction, caption = t.year?.toString() ?: "", onLong = { menu = t }) { nav.open(t.screen) }
                    }
                }
            }
        }
    }
    menu?.let { t -> TvMenu(t.name, listOf(listAction(t.key, user.favorites, graph))) { menu = null } }
}
