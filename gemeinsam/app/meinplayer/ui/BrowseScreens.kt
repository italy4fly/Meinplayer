package app.meinplayer.ui

import app.meinplayer.core.LiveChannel
import app.meinplayer.playback.KidsGate
import app.meinplayer.TAP
import app.meinplayer.WithScrollbar
import app.meinplayer.Sideways
import app.meinplayer.V4
import app.meinplayer.ON_PC
import app.meinplayer.appGraph
import app.meinplayer.core.Names
import androidx.compose.runtime.snapshotFlow
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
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
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.rememberUpdatedState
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import app.meinplayer.R
import app.meinplayer.core.ContentType
import app.meinplayer.core.KidsPolicy
import app.meinplayer.core.Movie
import app.meinplayer.core.PrimeTime
import app.meinplayer.core.Series
import app.meinplayer.core.search.Kind
import app.meinplayer.rememberSieve
import app.meinplayer.data.Keys
import app.meinplayer.data.Library
import app.meinplayer.data.UserData
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

const val FAVORITES = "favorites"
@Composable
internal fun screenPadding() = PaddingValues(bottom = 24.dp + LocalBelow.current)
internal val posterWidth @Composable get() = (if (ON_PC) 156.dp else if (LocalRoom.current == Room.WIDE) 148.dp else 124.dp) * if (bigLetters) 1.25f else 1f
/** So breit darf ein Plakat im Raster mindestens sein. */
@Composable
internal fun posterCell(child: Boolean) = (if (ON_PC) 148.dp else if (LocalRoom.current == Room.WIDE) 132.dp else 108.dp) + if (child) 42.dp else if (bigLetters) 28.dp else 0.dp

internal fun <T> LazyListScope.row(
    title: String, items: List<T>, key: (T) -> Any, action: String? = null, onAction: () -> Unit = {}, note: String? = null, card: @Composable (T) -> Unit,
) = item(key = title) {
    Column {
        SectionTitle(title, action = action, onAction = onAction)
        if (note != null) Text(note, Modifier.offset(y = (-8).dp).padding(horizontal = 16.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        val state = rememberLazyListState()
        val first = items.firstOrNull()?.let(key)
        // Neues landet links; wer am Anfang steht, soll es auch sehen.
        remember(first) { if (state.firstVisibleItemIndex == 0 && state.firstVisibleItemScrollOffset == 0) state.requestScrollToItem(0); first }
        Sideways(state) { LazyRow(Modifier.softEdges(state), state = state, contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            items(items, key = key) { card(it) }
        } }
    }
}

/** Was in der Spalte daneben offen ist, bekommt einen Rahmen. */
internal fun Modifier.beside(on: Boolean) = if (!on) this else drawWithContent {
    drawContent()
    // Ringsum etwas Luft, damit er weder das Plakat noch die Schrift darunter berührt.
    val air = 5.dp.toPx()
    drawRoundRect(Color.White.copy(alpha = 0.8f), Offset(-air, -air), Size(size.width + 2 * air, size.height + 2 * air), CornerRadius((if (V4) RoundSmall + 5.dp else 19.dp).toPx()), Stroke(2.dp.toPx()))
}

@Composable
internal fun MovieCard(movie: Movie, user: UserData, modifier: Modifier = Modifier, onClick: () -> Unit) =
    PosterCard(movie.name, movie.poster, movie.year?.toString(), user.progress[Keys.movie(movie.id)]?.fraction, modifier, onClick = onClick)

@Composable
internal fun SeriesCard(series: Series, modifier: Modifier = Modifier, onClick: () -> Unit) =
    PosterCard(series.name, series.poster, series.year?.toString() ?: series.genre, null, modifier, onClick = onClick)

// ---- Live-TV ----

@Composable
internal fun rememberChannels(library: Library, category: String?, user: UserData) = remember(library, category, if (category == FAVORITES) user.favorites else null) {
    when (category) {
        null -> library.channels
        FAVORITES -> user.favorites.mapNotNull { library.channelByKey[it.removePrefix("live:")] }
        else -> library.channels.filter { category in it.categoryIds }
    }
}

@Composable
fun LiveScreen(library: Library, nav: NavViewModel) {
    val graph = appGraph()
    val user by graph.user.data.whileSeen()
    // Nur welcher Sender läuft: Mit dem ganzen Stand würde die Liste zweimal je Sekunde neu aufgebaut.
    // Auf der Fernbedienung steht der letzte Sender noch da, wenn der Fernseher längst aus ist. Ohne Verbindung läuft er nicht.
    val running by graph.player.state.rememberPart { s -> s.item?.key.takeIf { !graph.remote || s.device != null } }
    CountRebuild("Senderliste")
    val profile = graph.user.active
    val child = profile.child
    val limited = child && profile.access.daytimeOnly
    val category = nav.liveCategory
    val channels = rememberChannels(library, category, user)
    val beside = (LocalBeside.current as? Screen.Guide)?.channelKey
    val state = rememberLazyListState()
    ScrollToTopOnChange(category, nav.jumps[Tab.LIVE]) { state.scrollToItem(0) }
    Column(Modifier.fillMaxSize()) {
        // Wer nur bis zum Abend schauen darf, für den ist 20:15 kein Angebot.
        val prime = PrimeTime.evening(rememberNow())
        val evening = prime.takeIf { nav.evening && !limited }
        if (!limited && library.channels.isNotEmpty()) Segments(
            listOf(false to "Jetzt", true to (if (isToday(prime)) "" else "Morgen ") + clock(prime)),
            evening != null, Modifier.padding(start = 16.dp, end = 16.dp, bottom = 6.dp),
        ) { nav.evening = it }
        CategoryChips(library.liveCategories, category, listOf(FAVORITES to "♥ Favoriten")) { nav.liveCategory = it }
        if (limited && !KidsPolicy.daytime(rememberNow())) Text(
            KidsGate.BEDTIME, Modifier.fillMaxWidth().padding(16.dp, 12.dp), color = quietAccent, style = MaterialTheme.typography.titleMedium,
        )
        if (channels.isEmpty()) {
            if (library.channels.isEmpty() && child) NothingForKids(R.drawable.ic_live)
            else if (category == FAVORITES) Message(R.drawable.ic_favorite_border, "Noch keine Lieblingssender", if (V4) "Öffne das Programm eines Senders und tippe dort auf das Herz. Dann steht er hier und ${if (graph.remote) "bei den Tasten" else "auf der Startseite"}." else "$TAP bei einem Sender auf das Herz, dann steht er hier und auf der Startseite.", scrolls, action = "Alle Sender") { nav.liveCategory = null }
            else Message(R.drawable.ic_live, "Keine Sender in dieser Kategorie", null, scrolls, action = "Alle Sender") { nav.liveCategory = null }
        } else if (V4) ChannelList(channels, if (graph.remote) library.channelNumber else null, state, evening, running, beside, user, nav) else {
            val card = @Composable { c: LiveChannel ->
                ProgramCard(
                    c, null, Keys.live(c.key) in user.favorites, playing = running == Keys.live(c.key), evening,
                    onFavorite = { graph.user.toggleFavorite(Keys.live(c.key)) }, onGuide = { nav.open(Screen.Guide(c.key)) }, beside = beside == c.key,
                ) { graph.player.playLive(c, channels) }
            }
            // Auf dem breiten Bildschirm stehen die Karten nebeneinander.
            if (ON_PC) {
                val grid = rememberLazyGridState()
                ScrollToTopOnChange(category, nav.jumps[Tab.LIVE]) { grid.scrollToItem(0) }
                WithScrollbar(grid) { LazyVerticalGrid(GridCells.Adaptive(400.dp), Modifier.fillMaxSize(), grid, contentPadding = screenPadding()) { items(channels, key = { it.key }) { card(it) } } }
            } else LazyColumn(Modifier.fillMaxSize(), state, contentPadding = screenPadding()) { items(channels, key = { it.key }) { card(it) } }
        }
    }
}

/** Mit sehr grosser Schrift in einem kleinen Fenster passt sonst der Knopf nicht mehr auf die Seite. */
private val scrolls @Composable get() = Modifier.verticalScroll(rememberScrollState()).padding(bottom = LocalBelow.current)

@Composable
private fun NothingForKids(icon: Int) = Message(icon, "Hier ist noch nichts freigegeben.", "Frag Mama oder Papa.", scrolls)

/** Neben einem offenen Titel wird das Raster schmaler und alles rutscht. Der angetippte soll trotzdem zu sehen bleiben. */
@Composable
private fun KeepInView(state: LazyGridState, id: Int?, at: Int) {
    val room = LocalRoom.current
    val where by rememberUpdatedState(at)
    // Nur wenn sich der Titel oder der Platz ändert: Wer die Kategorie wechselt, will an ihren Anfang.
    LaunchedEffect(room, id) {
        if (room == Room.USUAL || id == null) return@LaunchedEffect
        withFrameNanos { } // erst nach dem neuen Anordnen steht fest, was zu sehen ist
        val index = where
        if (index < 0) return@LaunchedEffect
        val info = state.layoutInfo
        val at = info.visibleItemsInfo.firstOrNull { it.index == index }
        if (at == null || at.offset.y < 0 || at.offset.y + at.size.height / 2 > info.viewportEndOffset) state.scrollToItem(index)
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
    val graph = appGraph()
    val user by graph.user.data.whileSeen()
    val child = graph.user.active.child
    val category = nav.movieCategory
    val sieve = rememberSieve(library, Kind.MOVIE, category, nav)
    val picked = sieve?.ids
    val movies = remember(library, category, picked) { picked?.mapNotNull(library.movieById::get) ?: if (category == null) library.movies else library.movies.filter { category in it.categoryIds } }
    val state = rememberLazyGridState()
    ScrollToTopOnChange(sieve?.mark ?: category, nav.jumps[Tab.MOVIES]) { state.scrollToItem(0) }
    val beside = (LocalBeside.current as? Screen.MovieDetail)?.id
    KeepInView(state, beside, remember(movies, beside) { movies.indexOfFirst { it.id == beside } })
    Column(Modifier.fillMaxSize()) {
        val chips = @Composable { CategoryChips(library.movieCategories, category) { nav.movieCategory = it } }
        if (sieve == null) chips() else sieve.Top(chips)
        if (movies.isEmpty() && picked != null) sieve?.Nothing()
        else if (movies.isEmpty() && child) NothingForKids(R.drawable.ic_movie)
        else if (movies.isEmpty()) Message(R.drawable.ic_movie, "Keine Filme gefunden", "Unter Einstellungen → Kategorien kannst du weitere freigeben.", scrolls, action = "Kategorien") { nav.open(Screen.Categories(ContentType.MOVIE)) }
        else WithScrollbar(state) { LazyVerticalGrid(GridCells.Adaptive(posterCell(child)), Modifier.fillMaxSize(), state, gridPadding(), verticalArrangement = Arrangement.spacedBy(12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            items(movies, key = { it.id }) { m -> MovieCard(m, user, Modifier.beside(m.id == beside)) { nav.open(Screen.MovieDetail(m.id)) } }
            sieve?.missing?.let { item("offen", { GridItemSpan(maxLineSpan) }) { Text(it, Modifier.padding(vertical = 8.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) } }
        } }
    }
}

@Composable
internal fun gridPadding() = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 24.dp + LocalBelow.current)

@Composable
fun SeriesScreen(library: Library, nav: NavViewModel) {
    val child = appGraph().user.active.child
    val category = nav.seriesCategory
    val sieve = rememberSieve(library, Kind.SERIES, category, nav)
    val picked = sieve?.ids
    val series = remember(library, category, picked) { picked?.mapNotNull(library.seriesById::get) ?: if (category == null) library.series else library.series.filter { category in it.categoryIds } }
    val state = rememberLazyGridState()
    ScrollToTopOnChange(sieve?.mark ?: category, nav.jumps[Tab.SERIES]) { state.scrollToItem(0) }
    val beside = (LocalBeside.current as? Screen.SeriesDetail)?.id
    KeepInView(state, beside, remember(series, beside) { series.indexOfFirst { it.id == beside } })
    Column(Modifier.fillMaxSize()) {
        val chips = @Composable { CategoryChips(library.seriesCategories, category) { nav.seriesCategory = it } }
        if (sieve == null) chips() else sieve.Top(chips)
        if (series.isEmpty() && picked != null) sieve?.Nothing()
        else if (series.isEmpty() && child) NothingForKids(R.drawable.ic_series)
        else if (series.isEmpty()) Message(R.drawable.ic_series, "Keine Serien gefunden", "Unter Einstellungen → Kategorien kannst du weitere freigeben.", scrolls, action = "Kategorien") { nav.open(Screen.Categories(ContentType.SERIES)) }
        else WithScrollbar(state) { LazyVerticalGrid(GridCells.Adaptive(posterCell(child)), Modifier.fillMaxSize(), state, gridPadding(), verticalArrangement = Arrangement.spacedBy(12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            items(series, key = { it.id }) { s -> SeriesCard(s, Modifier.beside(s.id == beside)) { nav.open(Screen.SeriesDetail(s.id)) } }
        } }
    }
}

// ---- Suche ----

@Composable
fun SearchScreen(library: Library, nav: NavViewModel) {
    val graph = appGraph()
    val user by graph.user.data.whileSeen()
    val keyboard = LocalSoftwareKeyboardController.current
    val focus = remember { FocusRequester() }
    val query = nav.query
    val hits by produceState<Pair<String, Library.Hits>?>(null, library, query) {
        if (query.isBlank()) { value = null; return@produceState }
        delay(120)
        value = query to withContext(Dispatchers.Default) { library.search(query) }
    }
    LaunchedEffect(Unit) { if (query.isBlank()) focus.requestFocus() }
    Column(Modifier.fillMaxSize().imePadding()) {
        OutlinedTextField(
            query, { nav.query = it }, Modifier.fillMaxWidth().padding(horizontal = 16.dp).focusRequester(focus), singleLine = true, shape = CircleShape,
            placeholder = { Text("Sender, Filme, Serien") }, leadingIcon = { AppIcon(R.drawable.ic_search, null) },
            trailingIcon = { if (query.isNotEmpty()) ActionIcon(R.drawable.ic_close, "Suche löschen") { nav.query = "" } },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search), keyboardActions = KeyboardActions(onSearch = { keyboard?.hide() }),
        )
        val h = hits?.second
        when {
            h == null -> Message(R.drawable.ic_search, "Wonach ist dir heute?", "Die Suche findet Sender, Filme und Serien gleichzeitig.", scrolls)
            h.isEmpty -> Message(R.drawable.ic_search, "Nichts gefunden für „$query“", "Prüfe die Schreibweise oder versuche es mit weniger Wörtern.", scrolls)
            // Neue Suche, neue Liste: sonst bliebe sie auf halber Höhe stehen.
            else -> key(hits?.first) {
            val list = rememberLazyListState()
            // Wer blättert, ist fertig mit Tippen.
            LaunchedEffect(list) { snapshotFlow { list.isScrollInProgress }.collect { if (it) keyboard?.hide() } }
            // "rtl" meint den Sender und nicht den Film, in dem es irgendwo vorkommt.
            val channelsFirst = remember { Names.searchable(query).trim().let { q -> h.channels.any { Names.searchable(it.name).startsWith(q) } } }
            LazyColumn(Modifier.fillMaxSize(), list, contentPadding = screenPadding()) {
                fun channels() { if (h.channels.isNotEmpty()) {
                    item(key = "sender") { SectionTitle("Sender") }
                    items(h.channels, key = { "c" + it.key }) { c ->
                        ChannelRow(c, Keys.live(c.key) in user.favorites, false, { graph.user.toggleFavorite(Keys.live(c.key)) }, { nav.open(Screen.Guide(c.key)) }) {
                            keyboard?.hide()
                            graph.player.playLive(c, library.channels)
                        }
                    }
                } }
                if (channelsFirst) channels()
                if (h.movies.isNotEmpty()) row("Filme", h.movies, { it.id }) { MovieCard(it, user, Modifier.width(posterWidth)) { nav.open(Screen.MovieDetail(it.id)) } }
                if (h.series.isNotEmpty()) row("Serien", h.series, { it.id }) { SeriesCard(it, Modifier.width(posterWidth)) { nav.open(Screen.SeriesDetail(it.id)) } }
                if (!channelsFirst) channels()
            } }
        }
    }
}
