package app.meinplayer.tv

import app.meinplayer.ui.accentText
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.meinplayer.R
import app.meinplayer.core.Episode
import app.meinplayer.core.KidsPolicy
import app.meinplayer.core.LiveChannel
import app.meinplayer.core.Movie
import app.meinplayer.core.MovieDetails
import app.meinplayer.core.Program
import app.meinplayer.core.Series
import app.meinplayer.core.SeriesDetails
import app.meinplayer.core.Title
import app.meinplayer.data.Keys
import app.meinplayer.data.Library
import app.meinplayer.core.search.Fact
import app.meinplayer.graph
import app.meinplayer.personLink
import androidx.compose.foundation.layout.FlowRow
import app.meinplayer.playback.Playable
import app.meinplayer.playback.episodeName
import app.meinplayer.ui.Alike
import app.meinplayer.ui.AppIcon
import app.meinplayer.ui.Artwork
import app.meinplayer.ui.Bar
import app.meinplayer.ui.ChannelLogo
import app.meinplayer.ui.Label
import app.meinplayer.ui.LiveBadge
import app.meinplayer.ui.LiveRed
import app.meinplayer.ui.Loaded
import app.meinplayer.ui.NavViewModel
import app.meinplayer.ui.OnStage
import app.meinplayer.ui.Screen
import app.meinplayer.ui.clock
import app.meinplayer.ui.day
import app.meinplayer.ui.duration
import app.meinplayer.ui.load
import app.meinplayer.ui.minutes
import app.meinplayer.ui.nextUp
import app.meinplayer.ui.rememberAlike
import app.meinplayer.ui.rememberNow
import app.meinplayer.ui.whileSeen
import java.util.Locale

private val Left = ContentStart

private fun stars(rating: Double?) = rating?.takeIf { it > 0 }?.let { "★ " + String.format(Locale.GERMANY, "%.1f", it) }

/** Titel, Angaben, Handlung. Ist die Handlung länger als der Platz, zeigt sie der Knopf "Mehr" ganz. */
@Composable
private fun About(reason: String?, title: String, meta: String, plot: String?, lines: Int, onLong: (Boolean) -> Unit) = Column(Modifier.width(560.dp), Arrangement.spacedBy(8.dp)) {
    if (reason != null) Text(reason, style = MaterialTheme.typography.labelLarge, color = OnStage, maxLines = 1, overflow = TextOverflow.Ellipsis)
    Text(title, style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Bold, color = Color.White, maxLines = 2, overflow = TextOverflow.Ellipsis)
    if (meta.isNotEmpty()) Text(meta, style = MaterialTheme.typography.titleSmall, color = Color.White.copy(alpha = 0.8f), maxLines = 1, overflow = TextOverflow.Ellipsis)
    if (!plot.isNullOrBlank()) Text(plot, Modifier.weight(1f, false), style = MaterialTheme.typography.bodyLarge, color = Color.White.copy(alpha = 0.85f), maxLines = lines, overflow = TextOverflow.Ellipsis, onTextLayout = { onLong(it.hasVisualOverflow) })
}

@Composable
private fun More(title: String, text: String, facts: List<Pair<String, String?>>, nav: NavViewModel, onClose: () -> Unit) = TvDialog("zu", onClose, 620.dp) {
    Text(title, style = MaterialTheme.typography.titleLarge)
    Text(text, Modifier.padding(top = 12.dp), style = MaterialTheme.typography.bodyLarge)
    facts.filter { !it.second.isNullOrBlank() }.forEach { (label, value) ->
        Text(label, Modifier.padding(top = 12.dp), style = MaterialTheme.typography.labelLarge, color = quiet)
        val open = personLink(nav); val names = if (open == null) emptyList() else Fact.people(value)
        if (open != null && names.isNotEmpty()) FlowRow(Modifier.padding(top = 8.dp), Arrangement.spacedBy(16.dp), Arrangement.spacedBy(14.dp)) { names.forEach { n -> TvButton(n, "$label/$n", icon = R.drawable.ic_person) { onClose(); open(n) } } }
        else Text(value!!, style = MaterialTheme.typography.bodyMedium, maxLines = 3, overflow = TextOverflow.Ellipsis)
    }
    TvButton("Schliessen", "zu", Modifier.padding(top = 20.dp), onClick = onClose)
}

@Composable
private fun MyList(key: String, favorites: List<String>) {
    val graph = LocalContext.current.graph
    val on = key in favorites
    TvButton(if (on) "Gemerkt" else "Merken", "merken", icon = if (on) R.drawable.ic_favorite else R.drawable.ic_favorite_border, mark = LiveRed.takeIf { on }) { graph.user.toggleFavorite(key) }
}

/** Einzelne Titel und Sender gleich hier für ein Kind freigeben. */
@Composable
private fun ForKids(id: String, name: String, adult: Boolean, allows: (KidsPolicy) -> Boolean) {
    val graph = LocalContext.current.graph
    val family by graph.user.family.collectAsStateWithLifecycle()
    val catalog = graph.repository.catalog.collectAsStateWithLifecycle().value ?: return
    if (adult || family.active.child) return
    val gate = rememberTvGate()
    family.children.forEach { kid ->
        val on = remember(kid.access, catalog, id) { allows(KidsPolicy(kid.access, catalog)) }
        TvButton(if (on) "Für ${kid.name} freigegeben" else "Für ${kid.name} freigeben", "kind/${kid.id}", icon = if (on) R.drawable.ic_check else R.drawable.ic_star, on = on) {
            gate { graph.user.editProfile(kid.id) { it.copy(access = it.access.withItem(id, name, !on)) } }
        }
    }
}

/** Die Liste bewegt sich hier nicht mit dem Fokus, sondern nur zwischen zwei festen Stellen. */
@OptIn(ExperimentalFoundationApi::class)
private object Still : BringIntoViewSpec { override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float) = 0f }

/**
 * Oben der Titel, darunter verwandte. Wie viel von der Reihe hervorschaut, steht von Anfang an fest: Kommt sie einen Moment später, rückt nichts.
 * @param peek so hoch schaut die Reihe unten hervor, damit man sieht, dass es weitergeht
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun WithAlike(heading: String, alike: Alike, peek: Dp, content: @Composable () -> Unit) = BoxWithConstraints(Modifier.fillMaxSize()) {
    val graph = LocalContext.current.graph
    val user by graph.user.data.whileSeen()
    val scroll = rememberScrollState()
    var below by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf<Title?>(null) }
    // Zwei einsame Plakate sehen nach Versehen aus. Hat man selbst welche weggeräumt, bleiben die übrigen stehen.
    var enough by remember { mutableStateOf(false) }
    if (alike.titles.size >= 3) enough = true
    val top = maxHeight - peek
    val usual = LocalBringIntoViewSpec.current
    LaunchedEffect(below, scroll.maxValue) { if (scroll.maxValue < Int.MAX_VALUE) scroll.animateScrollTo(if (below) scroll.maxValue else 0, tween(260)) }
    CompositionLocalProvider(LocalBringIntoViewSpec provides Still) {
        Column(Modifier.fillMaxSize().verticalScroll(scroll)) {
            CompositionLocalProvider(LocalBringIntoViewSpec provides usual) {
                Box(Modifier.fillMaxWidth().height(top).graphicsLayer {
                    alpha = 1f - 0.65f * scroll.value / scroll.maxValue.coerceAtLeast(1).toFloat()
                    // Als fertiges Bild gemerkt: Sonst malte die Box den halben Bildschirm beim Blättern in der Reihe jedes Mal neu.
                    compositingStrategy = if (scroll.value > 0) CompositingStrategy.Offscreen else CompositingStrategy.Auto
                }) { content() }
                if (enough && alike.titles.isNotEmpty()) Box(Modifier.onFocusChanged { below = it.hasFocus }.padding(bottom = 16.dp)) {
                    TvRow(heading, alike.titles, { it.key }, Left) { t, id ->
                        TvPoster(id, t.name, t.poster, 108.dp, progress = t.movie?.let { user.progress[Keys.movie(it.id)]?.fraction }, caption = t.year?.toString() ?: "", onLong = { menu = t }) {
                            alike.nav.follow(t.movie?.let { Screen.MovieDetail(it.id) } ?: Screen.SeriesDetail(t.series!!.id))
                        }
                    }
                }
            }
        }
    }
    menu?.let { t -> TvMenu(t.name, listOf(listAction(t.key, user.favorites, graph), TvAction(R.drawable.ic_visibility_off, "Nicht mehr vorschlagen") { alike.onDismiss(t) })) { menu = null } }
}

@Composable
private fun Buttons(content: @Composable () -> Unit) {
    // Von unten kommend beginnt es bei der Hauptsache und nicht bei dem Knopf, der gerade darüber liegt.
    val group = remember { Group() }.apply { entry = "abspielen" }
    FocusArea(group) { area -> Row(area.horizontalScroll(rememberScrollState()).padding(vertical = 6.dp).padding(start = Left, end = EdgeX), Arrangement.spacedBy(16.dp)) { content() } }
}

@Composable
fun TvMovie(movie: Movie, library: Library, nav: NavViewModel) {
    val graph = LocalContext.current.graph
    val user by graph.user.data.whileSeen()
    val loaded = load(movie.id, 0) { graph.repository.movieDetails(movie.id) }
    val details = (loaded as? Loaded.Ready<MovieDetails>)?.value
    val progress = user.progress[Keys.movie(movie.id)]
    val resumable = progress != null && graph.player.resumePosition(Playable.Film(movie)) > 0
    // Die Detailantwort kennt die Dateiendung manchmal genauer als die Liste, und das Genre entscheidet mit, ob ein Kind den Film sehen darf.
    val playable = movie.copy(extension = details?.extension ?: movie.extension, genre = details?.genre ?: movie.genre)
    var long by remember { mutableStateOf(false) }
    var more by remember { mutableStateOf(false) }
    Entry("abspielen")
    val alike = rememberAlike(Title(playable), library, nav, loaded !is Loaded.Loading)
    BackdropImage(movie.name, details?.backdrop, movie.poster)
    WithAlike("Mehr wie dieser", alike, 84.dp) { Column(Modifier.fillMaxSize().padding(top = EdgeY, bottom = 12.dp), Arrangement.Bottom) {
        Column(Modifier.padding(start = Left)) {
            About(
                details?.genre, movie.name, listOfNotNull((movie.year ?: details?.year)?.toString(), details?.durationSecs?.let(::minutes), stars(movie.rating ?: details?.rating)).joinToString("  ·  "),
                details?.plot, 5,
            ) { long = it }
            if (resumable) Row(Modifier.padding(top = 16.dp).width(420.dp), verticalAlignment = Alignment.CenterVertically) {
                Bar(progress.fraction, Modifier.weight(1f).clip(CircleShape), Color.White.copy(alpha = 0.2f))
                Text("noch ${minutes(((progress.durationMs - progress.positionMs) / 1000).toInt().coerceAtLeast(60))}", Modifier.padding(start = 12.dp), style = MaterialTheme.typography.labelLarge, color = Color.White.copy(alpha = 0.8f))
            }
        }
        Spacer(Modifier.height(16.dp))
        Buttons {
            TvButton(if (resumable) "Weiterschauen ab ${duration(progress.positionMs)}" else "Abspielen", "abspielen", icon = R.drawable.ic_play, mark = accentText) { graph.player.playMovie(playable) }
            if (resumable) TvButton("Von vorn", "vorn", icon = R.drawable.ic_replay) { graph.player.playMovie(playable, fromStart = true) }
            MyList(Keys.movie(movie.id), user.favorites)
            if (long || !details?.cast.isNullOrBlank()) TvButton("Mehr dazu", "mehr") { more = true }
            ForKids(Keys.movie(movie.id), movie.name, movie.adult) { it.allows(playable) }
        }
    } }
    if (more) More(movie.name, details?.plot.orEmpty(), listOf("Mit" to details?.cast, "Regie" to details?.director), nav) { more = false }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun TvSeries(series: Series, library: Library, nav: NavViewModel) {
    val graph = LocalContext.current.graph
    val user by graph.user.data.whileSeen()
    var retry by remember { mutableIntStateOf(0) }
    val loaded = load(series.id, retry) { graph.repository.seriesDetails(series.id) }
    val details = (loaded as? Loaded.Ready<SeriesDetails>)?.value
    val upNext = remember(details, user.progress) { details?.let { nextUp(it.episodes, user.progress) } }
    val playable = series.copy(genre = details?.genre ?: series.genre)
    var season by rememberSaveable { mutableStateOf<Int?>(null) }
    var aimed by remember { mutableStateOf<Episode?>(null) }
    var long by remember { mutableStateOf(false) }
    var more by remember { mutableStateOf(false) }
    LaunchedEffect(details) { if (season == null) season = upNext?.season }
    Entry(if (upNext != null) "abspielen" else if (loaded is Loaded.Loading) null else "merken")
    val alike = rememberAlike(Title(playable), library, nav, loaded !is Loaded.Loading)
    BackdropImage(series.name, details?.backdrop, series.poster)
    WithAlike("Mehr wie diese", alike, 34.dp) { Column(Modifier.fillMaxSize().padding(top = EdgeY)) {
        val plot = details?.plot ?: series.plot
        Box(Modifier.fillMaxWidth().height(198.dp).padding(start = Left)) {
            val e = aimed
            // Steht man auf einer Folge, geht es oben um die Folge.
            if (e != null) About(series.name, "${e.number}. ${e.title}", listOfNotNull(if (e.season > 0) "Staffel ${e.season}" else "Extras", e.durationSecs?.let(::minutes)).joinToString("  ·  "), e.plot, 3) { }
            else About(
                details?.genre ?: series.genre, series.name,
                listOfNotNull(series.year?.toString(), details?.seasons?.size?.takeIf { it > 0 }?.let { if (it == 1) "1 Staffel" else "$it Staffeln" }, stars(series.rating)).joinToString("  ·  "), plot, 3,
            ) { long = it }
        }
        Buttons {
            if (upNext != null) {
                val started = user.progress[Keys.episode(upNext.id)]?.let { !it.finished && it.positionMs > 30_000 } == true
                TvButton("${episodeName(upNext.season, upNext.number)} ${if (started) "weiterschauen" else "abspielen"}", "abspielen", icon = R.drawable.ic_play, mark = accentText, onFocus = { aimed = null }) { graph.player.playEpisode(Playable.Show(playable, upNext, details!!.episodes)) }
            }
            MyList(Keys.series(series.id), user.favorites)
            if (long || !details?.cast.isNullOrBlank()) TvButton("Mehr dazu", "mehr", onFocus = { aimed = null }) { more = true }
            ForKids(Keys.series(series.id), series.name, series.adult) { it.allows(playable) }
        }
        when (loaded) {
            is Loaded.Loading -> Box(Modifier.fillMaxSize(), Alignment.Center) { CircularProgressIndicator() }
            is Loaded.Failed -> Column(Modifier.padding(start = Left, top = 24.dp)) {
                Text("Folgen konnten nicht geladen werden. ${loaded.message}", Modifier.padding(bottom = 12.dp))
                TvButton("Nochmal versuchen", "nochmal") { retry++ }
            }
            is Loaded.Ready -> {
                val all = loaded.value.episodes
                val seasons = loaded.value.seasons
                val shown = remember(all, season) { all.filter { it.season == (season ?: it.season) } }
                val pivot = with(LocalDensity.current) { remember { Pivot(Left.toPx()) } }
                if (all.isEmpty()) Text("Noch keine Folgen vorhanden", Modifier.padding(start = Left, top = 24.dp), style = MaterialTheme.typography.titleMedium)
                CompositionLocalProvider(LocalBringIntoViewSpec provides pivot) {
                    if (seasons.size > 1) {
                        val group = remember { Group() }
                        group.entry = "staffel/$season"; group.last = "staffel/$season"
                        // Die gewählte Staffel muss zu sehen sein, sonst spränge der Fokus auf die erste sichtbare und wechselte sie gleich mit.
                        val at = seasons.indexOf(season ?: upNext?.season)
                        val chips = rememberLazyListState(at.coerceAtLeast(0))
                        LaunchedEffect(at) { if (at >= 0 && chips.layoutInfo.visibleItemsInfo.none { it.index == at }) chips.scrollToItem(at) }
                        FocusArea(group) { area ->
                            LazyRow(area.padding(top = 6.dp), chips, contentPadding = PaddingValues(start = Left, end = EdgeX, top = 8.dp, bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                                items(seasons) { s -> TvButton(if (s == 0) "Extras" else "Staffel $s", "staffel/$s", on = s == season, onFocus = { season = s; aimed = null }) { season = s } }
                            }
                        }
                    }
                    val group = remember { Group() }
                    group.entry = (shown.firstOrNull { it.id == upNext?.id } ?: shown.firstOrNull())?.let { "folge/${it.id}" }
                    if (shown.none { "folge/${it.id}" == group.last }) group.last = null
                    androidx.compose.runtime.key(season) {
                        val list = rememberLazyListState(shown.indexOfFirst { it.id == upNext?.id }.coerceAtLeast(0))
                        FocusArea(group) { area ->
                            LazyRow(area, list, PaddingValues(start = Left, end = 40.dp, top = 12.dp, bottom = 2.dp), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                                items(shown, key = { it.id }) { e -> EpisodeCard(e, series.poster, user.progress[Keys.episode(e.id)]?.fraction, user.progress[Keys.episode(e.id)]?.finished == true, { aimed = e }) { graph.player.playEpisode(Playable.Show(playable, e, all)) } }
                            }
                        }
                    }
                }
            }
        }
    } }
    if (more) More(series.name, (details?.plot ?: series.plot).orEmpty(), listOf("Mit" to details?.cast), nav) { more = false }
}

@Composable
private fun EpisodeCard(e: Episode, fallback: String?, progress: Float?, seen: Boolean, onFocus: () -> Unit, onClick: () -> Unit) = Column(Modifier.width(188.dp)) {
    TvCard("folge/${e.id}", Modifier.size(188.dp, 106.dp), onFocus, onClick = onClick) {
        Artwork(e.image ?: fallback, "Folge ${e.number}", Modifier.fillMaxSize(), label = Label.CENTER)
        if (seen) Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.5f)).padding(8.dp), Alignment.TopEnd) { AppIcon(R.drawable.ic_check, "Gesehen", Modifier.size(22.dp), Color.White) }
        else if (progress != null) Bar(progress, Modifier.align(Alignment.BottomCenter).padding(8.dp).clip(CircleShape))
    }
    Text("${e.number}. ${e.title}", Modifier.padding(top = Under, start = 2.dp), style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
}

/**
 * Programm eines Senders. Was schon lief und noch gespeichert ist, startet mit OK.
 * @param at Beginn der Sendung, um die es geht; sonst steht man auf dem, was gerade läuft
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun TvGuide(channel: LiveChannel, library: Library, at: Long? = null) {
    val graph = LocalContext.current.graph
    val user by graph.user.data.whileSeen()
    var retry by remember { mutableIntStateOf(0) }
    val loaded = load(channel.key, retry) {
        val all = graph.repository.guide(channel)
        // Gesucht wurde im eigenen Programm. Nennt der Anbieter um diese Zeit etwas anderes, gilt hier trotzdem, was man eben gewählt hat.
        val own = if (at == null || at <= System.currentTimeMillis() / 1000) null else graph.repository.programGuide.programs(channel).firstOrNull { it.start == at }
        if (own == null) all else (all.filterNot { it.start == own.start || (it.start + it.end) / 2 in own.start until own.end } + own).sortedBy { it.start }
    }
    val now = rememberNow()
    var aimed by remember { mutableStateOf<Program?>(null) }
    val archiveFrom = now - (channel.archive?.archiveDays ?: 0) * 86_400L
    val programs = remember(loaded, archiveFrom / 3600) { (loaded as? Loaded.Ready<List<Program>>)?.value.orEmpty().filter { it.end > now || channel.archive != null && it.start >= archiveFrom } }
    fun replayable(p: Program) = channel.archive != null && p.start < now && p.serverStart != null
    /** Was OK auf dieser Sendung tut, oder warum nichts geschieht. */
    fun effect(p: Program) = when {
        replayable(p) -> if (p.end > now) "OK: von Anfang an ansehen" else "OK: ansehen"
        p.start > now -> "Kommt erst noch. Ansehen geht ab ${clock(p.start)} Uhr."
        p.end > now -> "OK: live ansehen"
        else -> "Schon vorbei und nicht zum Nachschauen gespeichert."
    }
    /** Hier wurde OK gedrückt, und es geschah nichts: Dann fällt der Grund dafür stärker auf. */
    var idle by remember { mutableStateOf<Long?>(null) }
    val current = programs.firstOrNull { it.end > now }
    // Der Anbieter nennt manchmal eine etwas andere Zeit als das Programm, in dem gesucht wurde.
    val start = at?.let { a -> programs.firstOrNull { it.start == a } ?: programs.firstOrNull { a in it.start until it.end } } ?: current
    val left = remember { Group() }.apply { entry = "live" }
    val right = remember { Group() }.apply { entry = start?.let { "p/${it.start}" } }
    Entry(if (loaded is Loaded.Loading) null else right.entry ?: "live")
    Row(Modifier.fillMaxSize().padding(start = Left, end = EdgeX), Arrangement.spacedBy(28.dp)) {
        FocusArea(left) { area ->
            Column(area.width(320.dp).fillMaxHeight().padding(vertical = EdgeY), Arrangement.spacedBy(14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    ChannelLogo(channel, Modifier.size(96.dp, 60.dp))
                    Text(channel.name, Modifier.padding(start = 14.dp), style = MaterialTheme.typography.titleLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
                Spacer(Modifier.height(4.dp))
                TvButton("Live ansehen", "live", icon = R.drawable.ic_play, mark = accentText) { graph.player.playLive(channel, library.channels) }
                MyList(Keys.live(channel.key), user.favorites)
                ForKids(Keys.live(channel.key), channel.name, channel.adult) { it.allows(channel) }
                Column(Modifier.weight(1f), Arrangement.spacedBy(10.dp, Alignment.Bottom)) { aimed?.let { p ->
                    Text(p.title, style = MaterialTheme.typography.titleLarge, maxLines = 3, overflow = TextOverflow.Ellipsis)
                    Text("${day(p.start)}, ${clock(p.start)} – ${clock(p.end)} Uhr", style = MaterialTheme.typography.labelLarge, color = quiet)
                    // Vor der Beschreibung: Eine lange schöbe diese Zeile sonst aus dem Bild.
                    Text(effect(p), Modifier.announced(), style = MaterialTheme.typography.labelLarge, color = if (idle == p.start) accentText else Color.White)
                    if (p.description.isNotBlank()) Text(p.description, Modifier.weight(1f, false), style = MaterialTheme.typography.bodyMedium, color = dim(), maxLines = 6, overflow = TextOverflow.Ellipsis)
                } }
            }
        }
        when {
            loaded is Loaded.Loading -> Box(Modifier.fillMaxSize(), Alignment.Center) { CircularProgressIndicator() }
            loaded is Loaded.Failed -> TvMessage(R.drawable.ic_error, "Programm nicht verfügbar", loaded.message, "Nochmal versuchen", "live2") { retry++ }
            programs.isEmpty() -> TvMessage(R.drawable.ic_schedule, "Kein Programm vorhanden", "Für diesen Sender gibt es keine Sendezeiten.")
            else -> {
                val rows = remember(programs) { programs.groupBy { day(it.start) }.flatMap { (d, l) -> listOf<Any>(d) + l } }
                val state = rememberLazyListState((rows.indexOf(start as Any?) - 3).coerceAtLeast(0))
                CompositionLocalProvider(LocalBringIntoViewSpec provides Middle) {
                    FocusArea(right) { area ->
                        LazyColumn(area.fillMaxSize(), state, PaddingValues(vertical = EdgeY), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            items(rows, key = { if (it is Program) it.start else it }) { row ->
                                if (row !is Program) Text(row as String, Modifier.padding(16.dp, 14.dp, 16.dp, 4.dp), style = MaterialTheme.typography.titleMedium, color = quiet)
                                else TvLine("p/${row.start}", onFocus = { aimed = row; idle = null }, onClick = {
                                    if (replayable(row)) graph.player.playCatchUp(channel, row) else if (now in row.start until row.end) graph.player.playLive(channel, library.channels) else idle = row.start
                                }) {
                                    Text(clock(row.start), Modifier.width(60.dp), style = MaterialTheme.typography.labelLarge, color = dim())
                                    Text(row.title, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, color = if (row.end <= now && !replayable(row)) dim() else androidx.compose.material3.LocalContentColor.current, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    if (now in row.start until row.end) LiveBadge()
                                    else if (replayable(row)) AppIcon(R.drawable.ic_replay, "Rückblick", Modifier.size(18.dp))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
