package app.meinplayer.tv

import app.meinplayer.ui.pane
import app.meinplayer.ui.accentText
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.speech.RecognizerIntent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.meinplayer.R
import app.meinplayer.core.LiveChannel
import app.meinplayer.core.search.Counts
import app.meinplayer.core.search.Facet
import app.meinplayer.core.search.Filter
import app.meinplayer.core.search.Hit
import app.meinplayer.core.search.Kind
import app.meinplayer.core.search.Sort
import app.meinplayer.core.search.View
import app.meinplayer.data.Keys
import app.meinplayer.data.Library
import app.meinplayer.graph
import app.meinplayer.ui.AppIcon
import app.meinplayer.ui.Finds
import app.meinplayer.ui.LIST_ORDER
import app.meinplayer.ui.NavViewModel
import app.meinplayer.ui.Screen
import app.meinplayer.ui.Selection
import app.meinplayer.ui.Sieved
import app.meinplayer.ui.choices
import app.meinplayer.ui.finds
import app.meinplayer.ui.grouped
import app.meinplayer.ui.honest
import app.meinplayer.ui.icon
import app.meinplayer.ui.pressed
import app.meinplayer.ui.rememberFinds
import app.meinplayer.ui.rememberIndex
import app.meinplayer.ui.rememberMoods
import app.meinplayer.ui.rememberNow
import app.meinplayer.ui.rememberRoles
import app.meinplayer.ui.rememberSeen
import app.meinplayer.ui.rememberShows
import app.meinplayer.ui.rememberSieved
import app.meinplayer.ui.screen
import app.meinplayer.ui.sieves
import app.meinplayer.ui.themeRows
import app.meinplayer.ui.titles
import app.meinplayer.ui.wayOut
import app.meinplayer.ui.whileSeen
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Eine Reihe von Knöpfen. Sie bricht nicht um: Rauf und runter führt immer zur nächsten Reihe. */
@Composable
private fun Knobs(group: Group, start: Dp, content: @Composable () -> Unit) = FocusArea(group) { area ->
    Row(area.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(start = start, end = EdgeX, top = 4.dp, bottom = 4.dp), Arrangement.spacedBy(16.dp)) { content() }
}

/** Der Knopf zum Eingrenzen und daneben, was schon eingestellt ist. OK nimmt es wieder weg. */
@Composable
private fun WishRow(wish: Selection, query: String, usual: Sort, start: Dp, onOpen: () -> Unit, onChange: (Selection) -> Unit) {
    val group = remember { Group() }.apply { entry = "f/filter" }
    val pressed = wish.pressed(query, usual)
    group.Keep(listOf("f/filter") + pressed.map { "f/an ${it.first}" }) { it }
    Knobs(group, start) {
        TvButton("Filtern und sortieren", "f/filter", icon = R.drawable.ic_filter, onClick = onOpen)
        pressed.forEach { (label, without) -> key(label) { TvButton(label, "f/an $label", icon = R.drawable.ic_close) { onChange(without) } } }
    }
}

/** Zuerst, was sich einstellen lässt, mit OK dann die Möglichkeiten dazu. So bleibt es auch mit vier Pfeilen übersichtlich. */
@Composable
internal fun TvFilter(wish: Selection, usual: Sort, query: String, counts: Counts?, sorts: List<Sort>, total: Int, onChange: (Selection) -> Unit, onClose: () -> Unit) {
    var open by remember { mutableStateOf<String?>(null) }
    var from by remember { mutableStateOf("fertig") }
    val groups = if (counts == null) emptyList() else choices(wish, counts, sorts, total, query, usual)
    val group = groups.firstOrNull { it.title == open }
    // Der Einstieg steht fest, solange die Liste offen ist: Sonst spränge die Auswahl nach jedem OK an den Anfang.
    val first = remember(open, group == null) { group?.all?.let { a -> (a.firstOrNull { it.on } ?: a[0]).label } }
    TvDialog(if (group != null) "wahl/$first" else if (counts == null) "fertig" else from, { if (open != null) open = null else onClose() }, 520.dp) {
        if (group != null) {
            Text(group.title, Modifier.padding(start = 16.dp), style = MaterialTheme.typography.titleLarge)
            Text(listOfNotNull(group.note, if (group.many) "Mehrere sind möglich." else null).joinToString(". ").replace("..", "."), Modifier.padding(start = 16.dp, top = 4.dp, bottom = 8.dp), style = MaterialTheme.typography.bodyMedium, color = dim())
            group.all.forEach { c -> key(c.label) { TvLine("wahl/${c.label}", selected = c.on, onClick = { onChange(c.next); if (!group.many) open = null }) {
                Text(c.label, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (c.count != null) Text(grouped(c.count), Modifier.padding(horizontal = 12.dp), style = MaterialTheme.typography.titleSmall, color = dim())
                Box(Modifier.size(22.dp)) { if (c.on) AppIcon(R.drawable.ic_check, "Ausgewählt", Modifier.size(22.dp)) }
            } } }
            TvButton("Zurück", "zurueck", Modifier.padding(top = 12.dp)) { open = null }
            return@TvDialog
        }
        Text("Filtern und sortieren", Modifier.padding(start = 16.dp, bottom = 8.dp), style = MaterialTheme.typography.titleLarge)
        if (counts == null) CircularProgressIndicator(Modifier.padding(16.dp).size(28.dp))
        if (counts != null && groups.isEmpty()) Text(app.meinplayer.ui.NOTHING_TO_CHOOSE, Modifier.padding(start = 16.dp, bottom = 8.dp), style = MaterialTheme.typography.bodyLarge, color = dim())
        groups.forEach { g -> key(g.title) {
            val on = g.all.filter { it.on }.joinToString(", ") { it.label }
            TvLine("f/${g.title}", onClick = { from = "f/${g.title}"; open = g.title }) {
                Text(g.title, Modifier.width(170.dp), style = MaterialTheme.typography.titleMedium, maxLines = 1)
                Text(on.ifEmpty { "Alle" }, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, color = if (on.isEmpty() || g.facet == null && wish.sort == usual) dim() else androidx.compose.material3.LocalContentColor.current, maxLines = 1, overflow = TextOverflow.Ellipsis)
                AppIcon(R.drawable.ic_chevron, null, Modifier.size(20.dp))
            }
        } }
        Row(Modifier.padding(top = 16.dp), Arrangement.spacedBy(16.dp)) {
            TvButton(if (counts == null) "Schliessen" else if (total == 0) "Nichts übrig" else "${titles(total)} zeigen", "fertig", mark = accentText, icon = R.drawable.ic_check, onClick = onClose)
            // Bleibt stehen, damit einem der Knopf nicht unter dem Finger wegrutscht.
            TvButton("Zurücksetzen", "alles", enabled = wish.filter.active > 0 || wish.sort != usual) { from = "alles"; onChange(Selection(sort = usual)) }
        }
    }
}

/** Nichts übrig: Je ein Druck nimmt den Filter weg, an dem es liegt. */
@Composable
private fun TvNothingLeft(wish: Selection, usual: Sort, relaxed: Map<Facet, Int>, missing: String?, onChange: (Selection) -> Unit) = Column(Modifier.padding(start = Room, top = 24.dp), Arrangement.spacedBy(Apart)) {
    Text("Mit diesen Filtern bleibt nichts übrig", style = MaterialTheme.typography.titleLarge)
    if (missing != null) Text(missing, Modifier.padding(end = EdgeX), style = MaterialTheme.typography.bodyLarge, color = quiet)
    wish.wayOut(relaxed).take(3).forEach { (label, less) -> key(label) { TvButton(label, "raus/$label") { onChange(less) } } }
    TvButton("Zurücksetzen", "raus") { onChange(Selection(sort = usual)) }
}

/** Filter und Sortierung über dem Raster der Filme und Serien; null ohne die neue Suche. */
internal class TvSieve(private val sieved: Sieved?, category: String?, private val wish: Selection, private val onOpen: () -> Unit, private val onChange: (Selection) -> Unit) {
    // Bis das Neue feststeht, bleibt das Bisherige stehen.
    val ids = sieved?.ids?.takeIf { wish.sieves && sieved.wish.sieves }
    val mark = if (ids == null) category.orEmpty() else "${sieved!!.category} ${sieved.wish}"
    // Der Knopf wächst, wenn man auf ihm steht: Ohne den Rand links wäre er dann angeschnitten.
    @Composable fun Top(empty: Boolean) = Column(Modifier.offset(x = -Room)) {
        WishRow(wish, "", LIST_ORDER, Room, onOpen, onChange)
        if (ids == null) return@Column
        if (empty) TvNothingLeft(wish, LIST_ORDER, sieved?.relaxed.orEmpty(), sieved?.missing, onChange) else sieved?.missing?.let { Note(it) }
    }
}

@Composable
internal fun rememberTvSieve(library: Library, kind: Kind, category: String?, nav: NavViewModel): TvSieve? {
    if (LocalContext.current.graph.finds == null) return null
    val movies = kind == Kind.MOVIE; val wish = if (movies) nav.movieWish else nav.seriesWish
    fun change(w: Selection) { if (movies) nav.movieWish = w else nav.seriesWish = w }
    var open by remember { mutableStateOf(false) }
    val sieved = rememberSieved(library, kind, category, nav, open)
    if (open) TvFilter(wish, LIST_ORDER, "", sieved?.counts, sieved?.sorts.orEmpty(), sieved?.total ?: 0, ::change) { open = false }
    return TvSieve(sieved, category, wish, { open = true }, ::change)
}

/** Die neue Suche am Fernseher: links die Tasten, rechts zuoberst die Vorschläge. Von jeder Taste führt „Rechts“ dorthin. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun TvFind(library: Library, nav: NavViewModel) {
    val context = LocalContext.current
    val graph = context.graph
    val user by graph.user.data.whileSeen()
    val guide by graph.repository.programGuide.state.whileSeen()
    val notes by graph.reminders.notes.collectAsStateWithLifecycle()
    val child = graph.user.active.child
    val now = rememberNow()
    val query = nav.query; val wish = nav.wish
    var menu by remember { mutableStateOf<Pair<String, List<TvAction>>?>(null) }
    var sheet by remember { mutableStateOf(false) }
    val index by rememberIndex(library)
    val seen = rememberSeen()
    val f = rememberFinds(library, nav, index, seen, 120)
    val shows = rememberShows(library, nav, replay = false)
    val nothingAsked = query.isBlank() && wish.filter.active == 0
    // Was zu Ende ging, während man schaute oder überlegte, führt ins Leere.
    val television = query.isNotBlank() && wish.filter.copy(kinds = emptySet()).active == 0 && (wish.filter.kinds.isEmpty() || Kind.CHANNEL in wish.filter.kinds)
    val tv = remember(shows, now, television) { shows?.takeIf { television }?.hits?.filter { it.program.end > now } }

    val speech = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        if (r.resultCode == Activity.RESULT_OK) r.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()?.let { nav.query = it }
    }
    val listen = remember { Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM).putExtra(RecognizerIntent.EXTRA_LANGUAGE, "de-DE") }
    val canListen = remember { listen.resolveActivity(context.packageManager) != null }
    fun add(c: Char) { if (nav.query.length < 40 && !(c == ' ' && (nav.query.isEmpty() || nav.query.endsWith(' ')))) nav.query += c.lowercaseChar() }
    fun erase() { nav.query = nav.query.dropLast(1) }
    fun keep() { if (query.isNotBlank()) graph.reminders.searched(query) }
    fun ask(text: String) { nav.query = text; graph.reminders.searched(text) }
    fun open(h: Hit) { keep(); nav.open(h.screen) }

    val keys = remember { Group() }.apply { entry = "t/a" }
    val results = remember { Group() }
    val hints = remember { Group() }
    Row(Modifier.fillMaxSize().padding(start = ContentStart).typing(::add, ::erase), Arrangement.spacedBy(16.dp)) {
        FocusArea(keys) { area ->
            Column(area.width(280.dp).fillMaxHeight().padding(vertical = EdgeY), Arrangement.spacedBy(6.dp)) {
                Row(Modifier.fillMaxWidth().height(48.dp).pane(androidx.compose.foundation.shape.CircleShape).padding(horizontal = 18.dp), verticalAlignment = Alignment.CenterVertically) {
                    AppIcon(R.drawable.ic_search, null, Modifier.padding(end = 10.dp).size(20.dp), MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(query.ifEmpty { "Was suchst du?" }, style = MaterialTheme.typography.titleMedium, color = if (query.isEmpty()) MaterialTheme.colorScheme.onSurfaceVariant else Color.White, maxLines = 1, overflow = TextOverflow.StartEllipsis)
                }
                "abcdefghijklmnopqrstuvwxyz1234567890".chunked(6).forEach { line -> Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { line.forEach { c -> KeyCap("t/$c", c.uppercase()) { add(c) } } } }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    KeyCap("t/leer", "Leerzeichen", 2f) { add(' ') }
                    KeyCap("t/weg", "Löschen", icon = R.drawable.ic_backspace) { erase() }
                    KeyCap("t/alles", "Alles löschen", icon = R.drawable.ic_close) { nav.query = "" }
                }
                if (canListen) Row { KeyCap("t/sprechen", "Sprechen") { try { speech.launch(listen) } catch (_: ActivityNotFoundException) { } } }
            }
        }
        val recent = if (child) emptyList() else notes.searches[notes.active].orEmpty()
        val moods = rememberMoods(library, index)
        val themes = themeRows(library, nav, app.meinplayer.ui.LocalCovered.current, 0).let { (it.drop(3) + it.take(3)).take(4) }
        // Oben stehen Knöpfe: Vorschläge und „Meintest du“ beim Tippen, davor das zuletzt Gesuchte.
        val words: List<Knob> = when {
            nothingAsked -> recent.map { Knob("v/$it", it, R.drawable.ic_last) { ask(it) } }
            f == null -> emptyList()
            else -> listOfNotNull(f.meant?.let { Knob("v/meant", "Meintest du „$it“?", R.drawable.ic_search) { ask(it) } }) +
                f.completions.filter { it.text != f.query && it.label != f.meant }.map { c -> Knob("v/${c.type} ${c.label} ${c.hit?.key}", c.label, c.icon) { c.hit?.let(::open) ?: ask(c.text) } }
        }.distinctBy { it.id }
        val asked = if (nothingAsked) "" else "${f?.query} ${f?.wish}"
        val spots = LocalSpots.current
        val typing = spots.last?.startsWith("t/") != false
        // Nach jedem Buchstaben führt der Weg nach rechts wieder zum ersten Vorschlag.
        remember(asked) { if (typing) { results.last = null; hints.last = null }; asked }
        hints.entry = words.firstOrNull()?.id
        val nothing = !nothingAsked && f != null && f.total == 0
        results.entry = hints.entry ?: when {
            nothing -> if (f!!.sieved) "raus" else tv?.firstOrNull()?.let { "$TELEVISION/${it.id}" }
            nothingAsked -> moods.firstOrNull()?.let { "m/${it.name}" }
            else -> f?.channels?.firstOrNull()?.let { "Sender/${it.channel!!.key}" } ?: f?.movies?.firstOrNull()?.let { "${heading(Kind.MOVIE, f)}/${it.key}" } ?: f?.series?.firstOrNull()?.let { "${heading(Kind.SERIES, f)}/${it.key}" }
        } ?: "f/filter"
        // Verschwindet, was man gerade gedrückt hat, geht es bei den Treffern weiter und nicht wieder bei den Buchstaben.
        Entry(if (typing) "t/a" else results.entry)
        hints.Keep(words, asked) { it.id }
        val pivot = with(LocalDensity.current) { remember { Pivot(60.dp.toPx()) } }
        val list = rememberLazyListState(); val shown = remember { arrayOf(asked) }
        LaunchedEffect(asked) { if (shown[0] != asked) { shown[0] = asked; list.scrollToItem(0) } }
        CompositionLocalProvider(LocalBringIntoViewSpec provides pivot) { FocusArea(results) { area ->
            LazyColumn(area.fillMaxSize(), list, PaddingValues(top = EdgeY, bottom = EdgeY), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (words.isNotEmpty()) item("vorschlaege") { Column {
                    if (nothingAsked) Heading("Zuletzt gesucht", Modifier.padding(start = Room, bottom = 2.dp))
                    Knobs(hints, Room) { words.forEach { w -> key(w.id) { TvButton(w.label, w.id, Modifier.widthIn(max = 340.dp), icon = w.icon, onClick = w.onClick) } } }
                } }
                if (nothingAsked && moods.isNotEmpty()) item("stimmung") { Column {
                    val group = remember { Group() }.apply { entry = "m/${moods[0].name}" }
                    Heading("Wonach ist dir?", Modifier.padding(start = Room, bottom = 2.dp))
                    Knobs(group, Room) { moods.forEach { m -> key(m) { TvButton(m.label, "m/${m.name}") { nav.wish = Selection(Filter(moods = setOf(m))) } } } }
                } }
                item("filter") { WishRow(wish, query, Sort.BEST, Room, { sheet = true }) { nav.wish = it } }
                if (nothingAsked) themes.forEach { t -> item("reihe ${t.id}") { TvRow(t.title, t.titles, { it.key }, Room) { x, id -> TvPoster(id, x.name, x.poster, 112.dp, caption = x.year?.toString() ?: "", onLong = { menu = x.name to listOf(listAction(x.key, user.favorites, graph)) }) { nav.open(x.movie?.let { Screen.MovieDetail(it.id) } ?: Screen.SeriesDetail(x.series!!.id)) } } } }
                else if (f == null) item("moment") { Note("Einen Moment …") }
                else {
                    if (f.sieved) item("raus") { TvNothingLeft(wish, Sort.BEST, f.relaxed, f.missing) { nav.wish = it } }
                    else if (f.total == 0 && tv?.isEmpty() != false && (!television || tv != null)) item("nichts") {
                        val waiting = guide.loading || !guide.opened
                        Column(Modifier.padding(start = Room, top = 24.dp, end = EdgeX), Arrangement.spacedBy(8.dp)) {
                            Text((if (waiting) "Noch nichts" else "Nichts") + " gefunden für „${f.query}“", style = MaterialTheme.typography.titleLarge)
                            Text(if (waiting) "Das Fernsehprogramm lädt noch. Sendungen erscheinen hier, sobald es da ist." else "Versuche es mit weniger Buchstaben. ${if (guide.loadedAt == 0L) "Das Fernsehprogramm ist gerade nicht erreichbar." else honest(f.known)}", style = MaterialTheme.typography.bodyLarge, color = quiet)
                        }
                    }
                    if (f.channels.isNotEmpty()) item("sender") { TvRow("Sender", f.channels.mapNotNull { it.channel }, LiveChannel::key, Room) { c, id -> NowCard(c, id, { }, { menu = c.name to channelActions(c, user.favorites, graph, nav) }) { keep(); graph.player.playLive(c, library.channels) } } }
                    hits(Kind.MOVIE, f, f.movies, { user.progress[it]?.fraction }, { menu = it.name to listOf(listAction(it.key, user.favorites, graph)) }, ::open)
                    // Nicht anzuwählen: Der Weg mit den Pfeilen bleibt derselbe.
                    if (f.missing != null && !f.sieved) item("offen") { Column { if (f.movies.isEmpty()) Heading(Kind.MOVIE.label, Modifier.padding(start = Room, bottom = 2.dp)); Note(f.missing) } }
                    hits(Kind.SERIES, f, f.series, { null }, { menu = it.name to listOf(listAction(it.key, user.favorites, graph)) }, ::open)
                    if (f.because.isNotEmpty()) item("ehrlich") { Note(honest(f.known)) }
                    // Das Programm kommt zuletzt: Braucht es länger, rückt darüber nichts.
                    if (!tv.isNullOrEmpty()) item("fernsehen") { TvRow(TELEVISION, tv, { it.id }, Room) { hit, id ->
                        ShowCard(hit, id, now, { menu = hit.channel.name to channelActions(hit.channel, user.favorites, graph, nav) }) {
                            keep(); if (now in hit.program.start until hit.program.end) graph.player.playLive(hit.channel, library.channels) else nav.open(Screen.Guide(hit.channel.key, hit.program.start))
                        }
                    } }
                    else if (television && shows != null && tv == null) item("sucht") { Note("Sucht im Fernsehprogramm …") }
                }
            }
        } }
    }
    menu?.let { (title, actions) -> TvMenu(title, actions) { menu = null } }
    if (sheet) {
        val all by produceState<View?>(null, index, seen, nothingAsked, wish) { val i = index; value = if (i != null && nothingAsked) withContext(Dispatchers.Default) { i.everything.view(wish.filter, wish.sort, seen, 0) } else null }
        TvFilter(wish, Sort.BEST, query, if (nothingAsked) all?.counts else f?.counts, (if (nothingAsked) all?.sorts else f?.sorts).orEmpty(), (if (nothingAsked) all?.total else f?.total) ?: 0, { nav.wish = it }) { sheet = false }
    }
}

private class Knob(val id: String, val label: String, val icon: Int, val onClick: () -> Unit)

@Composable
private fun Note(text: String) = Text(text, Modifier.padding(start = Room, end = EdgeX, top = 4.dp, bottom = 4.dp), style = MaterialTheme.typography.titleSmall, color = quiet)

/** Unter den Plakaten ist nur Platz für den Titel: Warum alle da sind, steht darum über der Reihe. */
private fun heading(kind: Kind, f: Finds): String { val all = if (kind == Kind.MOVIE) f.movies else f.series; val shown = all.size; val count = f.count(kind)
    val why = all.map { f.because[it.key] }.distinct().singleOrNull()
    return kind.label + (if (why != null) "  ·  $why" else "") + if (count > shown) "  ·  ${grouped(shown)} von ${grouped(count)}" else "" }

private fun LazyListScope.hits(kind: Kind, f: Finds, hits: List<Hit>, progress: (String) -> Float?, onLong: (Hit) -> Unit, onOpen: (Hit) -> Unit) {
    if (hits.isNotEmpty()) item(kind.name) {
        TvRow(heading(kind, f), hits, { it.key }, Room) { h, id ->
            TvPoster(id, h.name, h.movie?.poster ?: h.series?.poster, 112.dp, progress = progress(h.key), caption = f.because[h.key] ?: (h.movie?.year ?: h.series?.year)?.toString() ?: "", onLong = { onLong(h) }) { onOpen(h) }
        }
    }
}

/** Alles, was von einer Person bekannt ist. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun TvPerson(name: String, library: Library, nav: NavViewModel) {
    val graph = LocalContext.current.graph
    if (graph.finds == null) return
    val user by graph.user.data.collectAsStateWithLifecycle()
    val role = rememberRoles(name, library, nav)
    var menu by remember { mutableStateOf<Hit?>(null) }
    if (role != null && role.hits.isEmpty()) return TvMessage(R.drawable.ic_person, name, "Dazu ist noch kein Titel bekannt. ${honest(role.known)}", "Zurück") { nav.back() }
    val group = remember { Group() }
    group.entry = role?.hits?.firstOrNull()?.key
    group.Keep(role?.hits.orEmpty()) { it.key }
    Entry(group.entry)
    CompositionLocalProvider(LocalBringIntoViewSpec provides Middle) { FocusArea(group) { area ->
        LazyVerticalGrid(GridCells.Fixed(6), area.fillMaxSize(), contentPadding = PaddingValues(start = ContentStart, end = EdgeX, top = EdgeY, bottom = EdgeY), verticalArrangement = Arrangement.spacedBy(18.dp), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
            item("person", { GridItemSpan(maxLineSpan) }) { Column(Modifier.padding(bottom = 8.dp), Arrangement.spacedBy(6.dp)) {
                Text(name, style = MaterialTheme.typography.headlineLarge, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold)
                Text(if (role == null) "Einen Moment …" else "${titles(role.hits.size)} bekannt. ${honest(role.known)}", style = MaterialTheme.typography.titleSmall, color = quiet)
            } }
            items(role?.hits.orEmpty(), key = { it.key }) { h ->
                TvPoster(h.key, h.name, h.movie?.poster ?: h.series?.poster, Dp.Unspecified, progress = user.progress[h.key]?.fraction, caption = (h.movie?.year ?: h.series?.year)?.toString() ?: if (h.series != null) "Serie" else "", onLong = { menu = h }) { nav.follow(h.screen) }
            }
        }
    } }
    menu?.let { h -> TvMenu(h.name, listOf(listAction(h.key, user.favorites, graph))) { menu = null } }
}
