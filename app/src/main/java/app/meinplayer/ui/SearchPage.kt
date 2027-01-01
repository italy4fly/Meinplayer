package app.meinplayer.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.meinplayer.R
import app.meinplayer.Graph
import app.meinplayer.ReminderBell
import app.meinplayer.core.Names
import app.meinplayer.core.ProgramSearch
import app.meinplayer.core.search.Guess
import app.meinplayer.data.Keys
import app.meinplayer.data.Library
import app.meinplayer.graph
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.lang.ref.WeakReference

/** @param tv null = wird noch gesucht @param replays null = der Anbieter wird noch gefragt */
private class Found(val query: String, val hits: Library.Hits, val tv: List<ProgramSearch.Hit>?, val replays: List<ProgramSearch.Hit>?, library: Library, val version: Any) {
    // Nur lose gemerkt: Kommt ein neuer Katalog, soll nicht eine alte Suche den ganzen vorigen mit seinen zwanzigtausend Titeln im Speicher halten.
    private val library = WeakReference(library)
    private val at = System.currentTimeMillis()
    /** Erst wenn auch der Anbieter nichts weiss, ist es wirklich nichts. Fehlt noch das Programm, gibt es auch nichts, wonach er zu fragen wäre. */
    fun empty(loading: Boolean) = hits.isEmpty && tv?.isEmpty() == true && (loading || replays?.isEmpty() == true)
    fun fits(query: String, library: Library, version: Any) = this.query == query && this.library.get() === library && this.version == version
    /** Alles beisammen und noch nicht lange her: Niemand muss dafür noch einmal suchen oder den Anbieter fragen. */
    val fresh get() = replays != null && System.currentTimeMillis() - at < 60_000
}

/** Danach lohnt es sich zu suchen, wenn einem nichts einfällt. Gezeigt wird nur, wozu gerade wirklich etwas kommt. */
internal val IDEAS = listOf("Tatort", "Tagesschau", "Fussball", "Quiz", "Krimi", "Doku", "Rosenheim-Cops", "Bergdoktor", "Wetter")
internal val KIDS_IDEAS = listOf("Maus", "Sandmännchen", "Löwenzahn", "Wickie", "Biene Maja", "Peppa", "Checker", "Heidi")

/** Die Suche: findet neben Filmen, Serien und Sendern auch, was im Fernsehen läuft und kommt. */
@Composable
fun SearchPage(library: Library, nav: NavViewModel) {
    CountRebuild("Suche")
    val graph = LocalContext.current.graph
    val repository = graph.repository
    val user by graph.user.data.whileSeen()
    val keyboard = LocalSoftwareKeyboardController.current
    val focus = remember { FocusRequester() }
    val query = nav.query
    val guide by repository.programGuide.state.collectAsStateWithLifecycle()
    // Solange hier jemand überlegt oder tippt, entsteht schon das Verzeichnis. Ein neuer Buchstabe bricht nur die Suche darin ab.
    LaunchedEffect(library, guide.version) { delay(200); withContext(Dispatchers.Default) { repository.programSearch.prepare(library.channels, guide.version) } }
    // Wer von einem Sender zurückkommt, findet die Liste sofort so vor, wie er sie verlassen hat.
    val found by produceState((nav.found as? Found)?.takeIf { it.fits(query, library, guide.version) }, library, query, guide.version) {
        if (query.isBlank()) { value = null; return@produceState }
        if (value?.let { it.fresh && it.fits(query, library, guide.version) } == true) return@produceState
        // Dieselbe Suche noch einmal: Was der Anbieter dazu schon gesagt hat, bleibt solange stehen.
        val known = value?.takeIf { it.fits(query, library, guide.version) }?.replays
        delay(150)
        withContext(Dispatchers.Default) {
            val hits = library.search(query)
            val now = System.currentTimeMillis() / 1000
            // Was läuft, kann man gleich sehen: Es steht vor allem, was erst kommt, und beides der Zeit nach.
            suspend fun tv() = repository.programSearch.find(query, library.channels, guide.version, now).sortedBy { maxOf(it.program.start, now) }
            // Meist ist beides zugleich da, dann steht alles auf einmal da und nichts rückt nach.
            val tv = withTimeoutOrNull(300) { tv() } ?: run { value = Found(query, hits, null, known, library, guide.version); tv() }
            value = Found(query, hits, tv, known, library, guide.version)
            // Der Anbieter wird erst gefragt, wenn jemand wirklich fertig getippt hat.
            delay(500)
            value = Found(query, hits, tv, repository.replays(query, library.channels), library, guide.version).also { nav.found = it }
        }
    }
    LaunchedEffect(Unit) { if (query.isBlank()) focus.requestFocus() }
    fun keep() { keyboard?.hide(); graph.reminders.searched(query) }
    Column(Modifier.fillMaxSize().imePadding()) {
        OutlinedTextField(
            query, { nav.query = it }, Modifier.fillMaxWidth().padding(horizontal = 16.dp).focusRequester(focus), singleLine = true, shape = CircleShape,
            placeholder = { Text("Sendung, Film, Serie, Sender", maxLines = 1, overflow = TextOverflow.Ellipsis) }, leadingIcon = { AppIcon(R.drawable.ic_search, null) },
            trailingIcon = { if (query.isNotEmpty()) ActionIcon(R.drawable.ic_close, "Suche löschen") { nav.query = ""; focus.requestFocus() } },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search), keyboardActions = KeyboardActions(onSearch = { keep() }),
            colors = fieldColors(),
        )
        val f = found
        when {
            f == null -> if (query.isBlank()) Ideas(library, guide.version, nav) { nav.query = it; keyboard?.hide() }
            f.empty(guide.loading || !guide.opened) -> {
                val near by produceState<String?>(null, f) { value = withContext(Dispatchers.Default) { meant(f.query, library, graph, guide.version) } }
                Message(
                    R.drawable.ic_search, (if (guide.loading || !guide.opened) "Noch nichts" else "Nichts") + " gefunden für „${f.query}“",
                    if (guide.loading || !guide.opened) "Das Fernsehprogramm lädt noch. Sendungen erscheinen hier, sobald es da ist." else if (guide.loadedAt == 0L) "Das Fernsehprogramm ist gerade nicht erreichbar. Filme, Serien und Sender findest du trotzdem." else "Prüfe die Schreibweise oder versuche es mit weniger Wörtern.",
                    action = near?.let { "Meintest du „$it“?" }, onAction = { near?.let { nav.query = it; keyboard?.hide() } },
                )
            }
            // Neue Suche, neue Liste: sonst bliebe sie auf halber Höhe stehen.
            else -> key(f.query) {
                val h = f.hits
                val list = rememberLazyListState()
                // Wer blättert, ist fertig mit Tippen.
                LaunchedEffect(list) { snapshotFlow { list.isScrollInProgress }.collect { if (it) keyboard?.hide() } }
                // "rtl" meint den Sender und nicht den Film, in dem es irgendwo vorkommt.
                val channelsFirst = remember { Names.searchable(f.query).trim().let { q -> h.channels.any { Names.searchable(it.name).startsWith(q) } } }
                var all by rememberSaveable { mutableStateOf(false) }
                CompositionLocalProvider(LocalNow provides rememberUpdatedState(rememberNow())) { LazyColumn(Modifier.fillMaxSize(), list, contentPadding = screenPadding()) {
                    fun channels() { if (h.channels.isNotEmpty()) {
                        item(key = "sender") { SectionTitle("Sender") }
                        items(h.channels, key = { "c" + it.key }, contentType = { "sender" }) { c ->
                            ChannelRow(c, Keys.live(c.key) in user.favorites, false, { graph.user.toggleFavorite(Keys.live(c.key)) }, { keep(); nav.open(Screen.Guide(c.key)) }, if (graph.remote) library.channelNumber[c.key] else null) { keep(); graph.player.playLive(c, library.channels) }
                        }
                    } }
                    fun television() {
                        val tv = f.tv
                        if (tv == null || tv.isNotEmpty()) item(key = "fernsehen") { SectionTitle("Im Fernsehen") }
                        if (tv == null) item(key = "sucht") { Quietly("Sucht im Programm …") }
                        else {
                            items(if (all) tv else tv.take(FEW), key = { "p" + it.channel.key + it.program.start }, contentType = { "sendung" }) { TvHit(it, library, nav) { keep() } }
                            if (!all && tv.size > FEW) item(key = "mehr") { More("Alle ${tv.size} Sendungen zeigen") { all = true; keyboard?.hide() } }
                        }
                        // Fehlt das Programm noch, soll niemand glauben, es käme nichts.
                        if (tv != null && tv.isEmpty() && guide.loading) item(key = "laedt") { Quietly("Das Fernsehprogramm lädt noch. Sendungen erscheinen hier, sobald es da ist.") }
                    }
                    if (channelsFirst) channels()
                    television()
                    if (h.movies.isNotEmpty()) row("Filme", h.movies, { it.id }) { MovieCard(it, user, Modifier.width(posterWidth)) { keep(); nav.open(Screen.MovieDetail(it.id)) } }
                    if (h.series.isNotEmpty()) row("Serien", h.series, { it.id }) { SeriesCard(it, Modifier.width(posterWidth)) { keep(); nav.open(Screen.SeriesDetail(it.id)) } }
                    if (!channelsFirst) channels()
                    // Kommt als Letztes, weil der Anbieter dafür gefragt werden muss: Weiter oben schöbe es alles andere unter dem Finger weg.
                    if (!f.replays.isNullOrEmpty()) {
                        item(key = "nachholen") { SectionTitle("Zum Nachschauen") }
                        items(f.replays, key = { "r" + it.channel.key + it.program.start }, contentType = { "sendung" }) { TvHit(it, library, nav) { keep() } }
                    }
                } }
            }
        }
    }
}

/** Was jemand mit einem Tippfehler wohl gemeint hat. Sendungen zuerst, aber nur, wenn davon wirklich etwas kommt. */
private suspend fun meant(query: String, library: Library, graph: Graph, version: Any): String? {
    val now = System.currentTimeMillis() / 1000
    return Guess.nearest(query, (if (graph.user.active.child) KIDS_IDEAS else IDEAS).asSequence())?.takeIf { graph.repository.programSearch.find(it, library.channels, version, now, 1).isNotEmpty() }
        ?: Guess.nearest(query, library.channels.asSequence().map { it.name } + library.movies.asSequence().map { it.name } + library.series.asSequence().map { it.name })
}

/** So viele Sendungen stehen zuerst da. Sonst lägen die Filme unter Dutzenden Wiederholungen begraben. */
internal const val FEW = 5

@Composable
internal fun Quietly(text: String) = Text(text, Modifier.padding(16.dp, 8.dp).semantics { liveRegion = LiveRegionMode.Polite }, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)

@Composable
internal fun More(text: String, onClick: () -> Unit) = Row(Modifier.padding(start = 4.dp).clip(CircleShape).clickable(onClick = onClick).heightIn(min = 48.dp).padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
    Text(text, style = MaterialTheme.typography.labelLarge, color = quietAccent); AppIcon(R.drawable.ic_down, null, Modifier.padding(start = 4.dp).size(18.dp), quietAccent)
}

/** Eine Sendung: Antippen zeigt den Sender und worum es geht. Rechts steht, was man jetzt gleich damit tun kann. */
@Composable
internal fun TvHit(hit: ProgramSearch.Hit, library: Library, nav: NavViewModel, onUse: () -> Unit) {
    val graph = LocalContext.current.graph
    val p = hit.program; val c = hit.channel
    val now = rememberNow()
    val live = now in p.start until p.end
    val beside = LocalBeside.current as? Screen.Guide
    val here = beside?.channelKey == c.key && beside.at == p.start
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 8.dp).clip(cardShape).background(if (here) GlassStrong else Color.Transparent)
            .clickable(onClickLabel = "Mehr dazu") { onUse(); nav.open(Screen.Guide(c.key, p.start)) }.heightIn(min = 68.dp).padding(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ChannelLogo(c, Modifier.size(64.dp, 44.dp))
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(p.title, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(moment(p.start, p.end, now) + (if (live) ", noch ${length(p.end - now)}" else "") + (if (bigLetters || LocalRoom.current == Room.HALF) "\n" else "  ·  ") + c.name, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        val round = Modifier.size(48.dp).border(1.dp, Hairline, CircleShape)
        val colors = IconButtonDefaults.filledTonalIconButtonColors(GlassStrong, Color.White)
        when {
            live -> FilledTonalIconButton({ onUse(); graph.player.playLive(c, library.channels) }, round, colors) { AppIcon(R.drawable.ic_play, "${c.name} einschalten", Modifier.size(26.dp)) }
            p.start > now -> ReminderBell(c, p)
            c.archive != null && p.serverStart != null -> FilledTonalIconButton({ onUse(); graph.player.playCatchUp(c, p) }, round, colors) { AppIcon(R.drawable.ic_replay, "${p.title} nachschauen") }
        }
    }
}

/** Noch nichts getippt: zuletzt Gesuchtes, ein paar Ideen, zu denen wirklich etwas kommt, und die eigenen Erinnerungen. Die Fernbedienung erinnert nicht. */
@Composable
private fun Ideas(library: Library, version: Any, nav: NavViewModel, onPick: (String) -> Unit) {
    val graph = LocalContext.current.graph
    val notes by graph.reminders.notes.collectAsStateWithLifecycle()
    val child = graph.user.active.child
    val recent = if (child) emptyList() else notes.searches[notes.active].orEmpty()
    val ideas by produceState(emptyList<String>(), library, version) {
        value = withContext(Dispatchers.Default) {
            val now = System.currentTimeMillis() / 1000
            (if (child) KIDS_IDEAS else IDEAS).filter { graph.repository.programSearch.find(it, library.channels, version, now, 1).isNotEmpty() }.take(5)
        }
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = LocalBelow.current + 24.dp)) {
        if (recent.isNotEmpty()) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                SectionTitle("Zuletzt gesucht", Modifier.weight(1f))
                TextButton({ graph.reminders.forgetSearches() }, Modifier.padding(top = 12.dp, end = 8.dp)) { Text("Löschen", color = quietAccent) }
            }
            Words(recent, onPick)
        }
        if (graph.remote) { if (recent.isEmpty()) Quietly("Findet Sendungen, Filme, Serien und Sender. Was du startest, läuft am Fernseher.") }
        else RemindersCard(notes.coming(notes.active, rememberNow()).size, if (recent.isEmpty()) 16.dp else 24.dp) { nav.open(Screen.Reminders) }
        // Zuunterst, weil sie erst einen Moment später feststehen: Weiter oben schöben sie die Karte unter dem Finger weg.
        val fresh = ideas.filterNot { i -> recent.any { it.equals(i, true) } }
        if (fresh.isNotEmpty()) { SectionTitle("Kommt im Fernsehen"); Words(fresh, onPick) }
    }
}

@Composable
internal fun RemindersCard(count: Int, above: Dp, onOpen: () -> Unit) {
    val shape = RoundedCornerShape(RoundCard)
    Row(
        Modifier.padding(16.dp, above, 16.dp, 0.dp).fillMaxWidth().pane(shape).clickable(onClick = onOpen).heightIn(min = 72.dp).padding(16.dp, 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AppIcon(R.drawable.ic_bell, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Column(Modifier.weight(1f).padding(horizontal = 16.dp)) {
            Text("Erinnerungen", style = MaterialTheme.typography.titleMedium)
            Text(if (count == 0) "Die Glocke bei einer Sendung erinnert dich kurz vor Beginn." else if (count == 1) "Eine Sendung vorgemerkt" else "$count Sendungen vorgemerkt", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        AppIcon(R.drawable.ic_chevron, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
internal fun Words(words: List<String>, onPick: (String) -> Unit) = FlowRow(Modifier.fillMaxWidth().padding(horizontal = 16.dp), Arrangement.spacedBy(8.dp), Arrangement.spacedBy(8.dp)) {
    words.forEach { w -> AssistChip({ onPick(w) }, { Text(w, maxLines = 1, overflow = TextOverflow.Ellipsis) }, Modifier.heightIn(min = 48.dp), shape = CircleShape, colors = AssistChipDefaults.assistChipColors(containerColor = Glass, labelColor = MaterialTheme.colorScheme.onSurface), border = BorderStroke(1.dp, Hairline)) }
}
