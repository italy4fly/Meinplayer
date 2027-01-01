package app.meinplayer.tv

import app.meinplayer.ui.Fade
import androidx.compose.ui.geometry.Offset
import androidx.compose.animation.animateColorAsState
import app.meinplayer.ui.inRoom
import app.meinplayer.ui.Deep
import app.meinplayer.ui.painted
import androidx.compose.ui.unit.sp
import app.meinplayer.ui.ground
import androidx.compose.foundation.layout.Row
import app.meinplayer.ui.LiveBadge
import androidx.compose.ui.graphics.lerp
import app.meinplayer.playback.episodeName
import app.meinplayer.ui.OnStage
import app.meinplayer.ui.softly
import app.meinplayer.ui.rememberMood
import app.meinplayer.ui.Ambience
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.meinplayer.R
import app.meinplayer.core.LiveChannel
import app.meinplayer.core.Movie
import app.meinplayer.core.Series
import app.meinplayer.core.Title
import app.meinplayer.core.XtreamException
import app.meinplayer.data.Keys
import app.meinplayer.data.Library
import app.meinplayer.graph
import app.meinplayer.rememberThemes
import app.meinplayer.ui.NavViewModel
import app.meinplayer.ui.PoweredBy
import app.meinplayer.ui.Resume
import app.meinplayer.ui.Screen
import app.meinplayer.ui.clock
import app.meinplayer.ui.greeting
import app.meinplayer.ui.minutes
import app.meinplayer.ui.rememberHome
import app.meinplayer.ui.rememberNow
import app.meinplayer.ui.rememberPrograms
import app.meinplayer.ui.showOf
import app.meinplayer.ui.whileSeen
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.size.Size
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Worauf man gerade steht – füllt die Bühne oben. */
internal sealed interface Stage {
    val name: String
    val reason: String?
    data class Of(val title: Title, override val reason: String?, val meta: String? = null) : Stage { override val name get() = title.name }
    data class On(val channel: LiveChannel, override val reason: String?) : Stage { override val name get() = channel.name }
}

/** Unten wählt man aus, oben sieht man, worum es geht: gross, mit Bild und Beschreibung, ohne etwas öffnen zu müssen. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun TvHome(library: Library, nav: NavViewModel, covered: Boolean) {
    val graph = LocalContext.current.graph
    val scope = rememberCoroutineScope()
    val user by graph.user.data.whileSeen()
    val family by graph.user.family.whileSeen()
    val (picks, resume, mine, suggestions, similar, _, myList) = rememberHome(library, nav, covered)
    val newMovies = remember(library) { library.movies.take(20).map(::Title) }
    val newSeries = remember(library) { library.series.take(20).map(::Title) }
    var stage by remember { mutableStateOf<Stage?>(null) }
    var menu by remember { mutableStateOf<Pair<String, List<TvAction>>?>(null) }
    var busy by remember { mutableStateOf(false) }

    fun open(t: Title) = nav.open(t.movie?.let { Screen.MovieDetail(it.id) } ?: Screen.SeriesDetail(t.series!!.id))
    fun title(r: Resume) = r.movie?.let(::Title) ?: Title(r.series!!)
    /** Weiterschauen heisst weiterschauen: ein Druck, und es läuft. */
    fun resume(r: Resume) {
        r.movie?.let { return graph.player.playMovie(it) }
        if (busy) return
        busy = true
        scope.launch(Dispatchers.Main) { val show = graph.repository.showOf(r); busy = false; if (show != null) graph.player.playEpisode(show) else nav.open(r.screen) }
    }
    fun remember(t: Title) = listAction(t.key, user.favorites, graph)
    fun options(r: Resume) {
        menu = r.name to listOf(
            TvAction(R.drawable.ic_movie, "Alles dazu ansehen") { nav.open(r.screen) }, remember(title(r)),
            TvAction(R.drawable.ic_close, "Aus Weiterschauen entfernen") { if (r.series != null) graph.user.hideSeries(r.series!!.id) else graph.user.clearProgress(r.key) },
        )
    }
    fun options(t: Title, suggested: Boolean) {
        menu = t.name to listOfNotNull(remember(t), if (suggested) TvAction(R.drawable.ic_visibility_off, "Nicht mehr vorschlagen") { graph.user.dismiss(t.key) } else null)
    }
    fun options(c: LiveChannel) { menu = c.name to channelActions(c, user.favorites, graph, nav) }

    val channels = mine.ifEmpty { library.channels.take(12) }
    val channelRow = if (mine.isEmpty()) "Jetzt im Fernsehen" else "Jetzt auf deinen Sendern"
    val discover = if (picks?.suggestions?.personal == true) "Für dich" else "Zum Entdecken"
    val themes = rememberThemes(library, nav, covered)
    val lists = listOf("Meine Liste" to myList, "Neue Filme" to newMovies, "Neue Serien & Folgen" to newSeries)
    Entry(
        when {
            resume.isNotEmpty() -> "Weiterschauen/${resume[0].key}"
            channels.isNotEmpty() -> "$channelRow/${channels[0].key}"
            suggestions.isNotEmpty() -> "$discover/${suggestions[0].title.key}"
            else -> lists.firstOrNull { it.second.isNotEmpty() }?.let { (name, titles) -> "$name/${titles[0].key}" }
        },
    )
    val aimed = (stage as? Stage.Of)?.title
    val extra = rememberExtra(aimed?.movie, aimed?.series)
    BackdropImage(stage?.name, extra?.backdrop, aimed?.poster)
    Column(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxWidth().height(232.dp).padding(start = ContentStart, end = EdgeX, top = EdgeY)) {
            stage?.let { StageText(it, extra) } ?: Text(greeting(family.active), style = MaterialTheme.typography.displaySmall)
            Clock(Modifier.align(Alignment.TopEnd))
        }
        val density = LocalDensity.current
        val pivot = remember(density) { Pivot(with(density) { 36.dp.toPx() }) }
        val state = rememberLazyListState()
        val sections = listOf(resume.isEmpty(), channels.isEmpty(), suggestions.isEmpty(), myList.isEmpty())
        remember(sections) { if (state.firstVisibleItemIndex == 0 && state.firstVisibleItemScrollOffset == 0) state.requestScrollToItem(0); sections }
        CompositionLocalProvider(LocalBringIntoViewSpec provides pivot) {
            LazyColumn(Modifier.fillMaxSize(), state, PaddingValues(bottom = 40.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                val start = ContentStart
                if (resume.isNotEmpty()) item("weiter") {
                    TvRow("Weiterschauen", resume, { it.key }, start) { r, id ->
                        val meta = (if (r.progress.finished) listOf("Nächste Folge") else listOfNotNull(r.progress.episode?.let { episodeName(r.progress.season, it) }, r.remaining)).joinToString("  ·  ")
                        TvPoster(id, r.name, r.movie?.poster ?: r.series?.poster, Poster, progress = r.progress.fraction.takeIf { !r.progress.finished }, onFocus = { stage = Stage.Of(title(r), "Mach da weiter, wo du warst", meta) }, onLong = { options(r) }) { resume(r) }
                    }
                }
                if (channels.isNotEmpty()) item("jetzt") {
                    TvRow(channelRow, channels, { it.key }, start) { c, id ->
                        val habit = picks?.habits.orEmpty().any { it.key == c.key }
                        NowCard(c, id, { stage = Stage.On(c, if (habit) "Schaust du oft um diese Zeit" else "Jetzt live") }, { options(c) }) { graph.player.playLive(c, if (mine.isEmpty()) library.channels else channels) }
                    }
                }
                if (suggestions.isNotEmpty()) item("fuerdich") {
                    TvRow(discover, suggestions, { it.title.key }, start) { s, id ->
                        TvPoster(id, s.title.name, s.title.poster, Poster, onFocus = { stage = Stage.Of(s.title, s.reason) }, onLong = { options(s.title, true) }) { open(s.title) }
                    }
                }
                val seed = picks?.suggestions?.seed
                if (seed != null && similar.isNotEmpty()) item("weil") {
                    TvRow("Weil du „${seed.name}“ gesehen hast", similar, { it.title.key }, start) { s, id ->
                        TvPoster(id, s.title.name, s.title.poster, Poster, onFocus = { stage = Stage.Of(s.title, s.reason) }, onLong = { options(s.title, true) }) { open(s.title) }
                    }
                }
                lists.filter { it.second.isNotEmpty() }.forEach { (name, titles) ->
                    item(name) {
                        TvRow(name, titles, { it.key }, start) { t, id ->
                            TvPoster(id, t.name, t.poster, Poster, progress = t.movie?.let { user.progress[Keys.movie(it.id)]?.fraction }, onFocus = { stage = Stage.Of(t, null) }, onLong = { options(t, false) }) { open(t) }
                        }
                    }
                }
                themes.forEach { row ->
                    item("reihe ${row.id}") {
                        TvRow(row.title, row.titles, { it.key }, start) { t, id ->
                            // Was die Reihe verspricht, steht oben auf der Bühne.
                            TvPoster(id, t.name, t.poster, Poster, onFocus = { stage = Stage.Of(t, row.note) }, onLong = { options(t, true) }) { open(t) }
                        }
                    }
                }
                item("marke") { Box(Modifier.fillMaxWidth().padding(top = 12.dp), Alignment.Center) { PoweredBy() } }
            }
        }
    }
    menu?.let { (title, actions) -> TvMenu(title, actions) { menu = null } }
}

private val Poster = 108.dp

/** Bild und Beschreibung stehen nur in den Einzelheiten. Geladen werden sie, wenn man einen Moment stehen bleibt – nicht beim Durchfahren. */
internal class Extra(val plot: String?, val backdrop: String?, val genre: String?, val length: Int? = null)

@Composable
internal fun rememberExtra(movie: Movie?, series: Series?): Extra? {
    val repository = LocalContext.current.graph.repository
    val extra by produceState<Extra?>(null, movie?.id, series?.id) {
        value = null
        delay(450)
        value = try {
            movie?.let { m -> repository.movieDetails(m.id)?.let { Extra(it.plot, it.backdrop, it.genre, it.durationSecs) } }
                ?: series?.let { s -> repository.seriesDetails(s.id)?.let { Extra(it.plot, it.backdrop, it.genre) } }
        } catch (_: XtreamException) { null }
    }
    return extra
}

@Composable
private fun StageText(stage: Stage, extra: Extra?) {
    val now = rememberNow()
    val title: String; val meta: String; val text: String?
    when (stage) {
        is Stage.On -> {
            val p = rememberPrograms(stage.channel).firstOrNull { now in it.start until it.end }
            title = p?.title ?: stage.channel.name
            meta = if (p == null) "Live" else "${stage.channel.name}  ·  ${clock(p.start)} – ${clock(p.end)} Uhr  ·  noch ${minutes((p.end - now).toInt().coerceAtLeast(60))}"
            text = p?.description
        }
        is Stage.Of -> {
            val t = stage.title
            title = t.name
            meta = listOfNotNull(if (t.movie != null) "Film" else "Serie", t.year?.toString(), stage.meta, extra?.length?.let(::minutes)?.takeIf { stage.meta == null }, extra?.genre?.takeIf { it.length < 40 }).joinToString("  ·  ")
            text = extra?.plot ?: t.series?.plot
        }
    }
    // Mit grosser Schrift und langem Titel bekommt die Beschreibung, was übrig bleibt, statt in die Reihe darunter zu laufen.
    Column(Modifier.width(520.dp).fillMaxHeight(), Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (stage is Stage.On) LiveBadge(Modifier.padding(end = 10.dp))
            Text(stage.reason ?: "", style = MaterialTheme.typography.labelLarge, color = OnStage, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Text(title, style = MaterialTheme.typography.headlineLarge.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Bold, letterSpacing = (-0.5).sp), color = Color.White, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Text(meta, style = MaterialTheme.typography.titleSmall, color = Color.White.copy(alpha = 0.8f), maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (!text.isNullOrBlank()) Text(text, Modifier.weight(1f, false).padding(top = 2.dp), style = MaterialTheme.typography.bodyMedium, color = Color.White.copy(alpha = 0.75f), maxLines = 3, overflow = TextOverflow.Ellipsis)
    }
}

/** Grosses Bild oben rechts, das in den Hintergrund ausläuft. Gibt es nur ein Plakat, wird daraus weiches Licht; gibt es nichts, die Farbe des Titels. */
@Composable
internal fun BackdropImage(name: String?, backdrop: String?, poster: String?) {
    val mood = rememberMood(name.orEmpty(), poster ?: backdrop)
    // Erst beim Malen gelesen: Während das Licht wechselt, baut die Box die Seite nicht jedes Mal neu auf.
    val light = animateColorAsState(if (name != null) inRoom(mood.top).copy(alpha = 0.34f) else Color.Transparent, tween(600), label = "Licht")
    // Den Grund malt schon die Seite. Hier kommt nur das Licht des Covers dazu. Der Verlauf entsteht einmal, beim Überblenden wechselt allein seine Farbe.
    Box(Modifier.fillMaxSize().painted(light) { light ->
        val at = Offset(760.dp.toPx(), 40.dp.toPx()); val r = 560.dp.toPx(); val left = at.x - r
        val glow = Brush.radialGradient(0f to Color.White, 0.5f to Color.White.copy(alpha = 0.42f), 1f to Color.White.copy(alpha = 0f), center = at, radius = r)
        onDrawBehind { light.value.let { if (it.alpha > 0f) drawRect(glow, Offset(left, 0f), androidx.compose.ui.geometry.Size(size.width - left, size.height), colorFilter = ColorFilter.tint(it)) } }
    }) {
        // Beim schnellen Durchfahren bleibt das Bild stehen. Sonst lägen bald ein halbes Dutzend halb überblendete übereinander.
        val wanted = backdrop ?: poster
        var shown by remember { mutableStateOf(wanted to (backdrop == null)) }
        LaunchedEffect(wanted) { if (shown.first != wanted) { if (shown.first != null) delay(260); shown = wanted to (backdrop == null) } }
        Crossfade(shown, Modifier.align(Alignment.TopEnd).fillMaxHeight(0.68f).aspectRatio(16f / 9f), tween(500), "Hintergrund") { (url, soft) ->
            if (url != null) AsyncImage(
                // Winzig geladen und gross gezogen ergibt ein weiches Bild, ohne dass die Box dafür rechnen muss.
                ImageRequest.Builder(LocalContext.current).data(url).apply { if (soft) size(Size(40, 60)) }.build(), null,
                Modifier.fillMaxSize().graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen; alpha = if (soft) 0.32f else 0.85f }.painted(Unit) {
                    val side = Fade(0f to Color.Transparent, 0.2f to Color.Transparent, 0.35f to Color.Black.copy(alpha = 0.12f), 0.49f to Color.Black.copy(alpha = 0.34f), 0.66f to Color.Black.copy(alpha = 0.7f), 0.8f to Color.Black.copy(alpha = 0.93f), 0.95f to Color.Black, 1f to Color.Black, end = size.width, across = true)
                    // Nach unten läuft es aus, bevor die Reihen beginnen.
                    val down = Fade(0f to Color.Black, 0.35f to Color.Black, 0.7f to Color.Black.copy(alpha = 0.42f), 1f to Color.Transparent, end = size.height)
                    onDrawWithContent { drawContent(); side.draw(this, blendMode = BlendMode.DstIn); down.draw(this, blendMode = BlendMode.DstIn) }
                },
                contentScale = ContentScale.Crop,
            ) else Box(Modifier.fillMaxSize())
        }
    }
}
