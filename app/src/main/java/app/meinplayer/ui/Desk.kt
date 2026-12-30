package app.meinplayer.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import app.meinplayer.core.Episode
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.meinplayer.R
import app.meinplayer.core.MovieDetails
import app.meinplayer.data.Keys
import app.meinplayer.graph
import app.meinplayer.playback.PlayState
import app.meinplayer.playback.Playable
import app.meinplayer.playback.Status
import app.meinplayer.playback.PlaybackController

/**
 * Die Fläche unter dem Bild im Player. Ein Film ist breit, ein Handy hochkant schmal und aufgeklappt fast quadratisch:
 * Statt schwarzer Balken stehen hier Sender, Folgen und Programm.
 * @param table aufgestellt wie ein Laptop: Dann liegen hier auch alle Knöpfe, und das Bild oben bleibt frei
 * @param dim eine Weile nicht berührt; aufgestellt soll die untere Hälfte dann nicht blenden
 */
@Composable
internal fun Desk(
    state: PlayState, controller: PlaybackController, posture: Posture, tools: Tools, dim: Boolean, modifier: Modifier,
    onTouch: () -> Unit, onDrag: (Boolean) -> Unit,
) {
    CountRebuild("Player")
    val item = state.item ?: return
    val table = posture.table != null
    val alpha by animateFloatAsState(if (table && dim) 0.4f else 1f, tween(if (dim) 900 else 150), label = "Abdunkeln")
    val list = item is Playable.Live && item.siblings.size > 1 || item is Playable.Show
    val shell = modifier.background(if (table) Color.Black else MaterialTheme.colorScheme.background).graphicsLayer { this.alpha = alpha }
        // Schon der erste Griff macht wieder hell, wirkt aber trotzdem auf das, was darunter liegt.
        .pointerInput(Unit) { awaitEachGesture { awaitFirstDown(false, PointerEventPass.Initial); onTouch() } }
        // Oben schliesst das Bild an, dort ist keine Kamera im Weg.
        .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom))
    if (table) Row(shell) {
        Box(Modifier.weight(1f).fillMaxHeight(), Alignment.Center) { TableControls(state, controller, tools, roomy = !list, onTouch, onDrag) }
        if (list) Box(Modifier.weight(1f).fillMaxHeight()) { Companions(item, controller, Color.Black) }
    }
    else if (posture.wide) Column(shell) {
        // Für die Leiste unter den Daumen ist es hier zu schmal: Dann stehen die Werkzeuge wie auf dem Handy unter dem Bild.
        if (!posture.thumbs) WordRow(tools.under, Modifier.padding(horizontal = 8.dp, vertical = 4.dp))
        val seam = posture.seam ?: (posture.size.width / 2)
        val rest = Modifier.weight(1f).fillMaxWidth()
        if (list) Row(rest) {
            Box(Modifier.width(seam)) { Companions(item, controller) }
            Box(Modifier.weight(1f).fillMaxHeight()) { if (item is Playable.Live) AboutChannel(item) else AboutEpisode(item) }
        }
        // Ist nur ein einziger Sender freigegeben, gibt es nichts zum Umschalten: Dann stehen links die Sendung und rechts, was danach kommt.
        else if (item is Playable.Live) Row(rest) {
            Box(Modifier.width(seam)) { AboutChannel(item, after = false) }
            Box(Modifier.weight(1f).fillMaxHeight()) { AboutChannel(item, running = false) }
        }
        else AboutFilm(item, controller, seam, rest)
    }
    else Column(shell) {
        // Über dem kleinen Bild aussen wäre es für alle Knöpfe zu eng.
        WordRow(tools.under, Modifier.padding(horizontal = 8.dp, vertical = 4.dp))
        Box(Modifier.weight(1f)) {
            if (list) Companions(item, controller) else if (item is Playable.Live) AboutChannel(item) else AboutFilm(item, controller, null, Modifier.fillMaxSize())
            // Der Hinweis schwebt: Kommt er gerade beim Tippen, rutscht einem kein Knopf unter dem Finger weg.
            if (state.status == Status.LOADING) state.notice?.let { Notice(it, Modifier.align(Alignment.BottomCenter).padding(start = 12.dp, end = 12.dp, bottom = if (list || item is Playable.Live) 16.dp else 92.dp)) }
        }
    }
}

/** Wozwischen man umschalten kann: die anderen Sender oder die anderen Folgen. */
@Composable
private fun Companions(item: Playable, controller: PlaybackController, ground: Color = MaterialTheme.colorScheme.background) {
    if (item is Playable.Live) ChannelList(item, controller) {}
    else if (item is Playable.Show) EpisodeList(item, controller, ground)
}

/** Folgen und dazwischen je Staffel eine Überschrift, in der Reihenfolge des Anbieters. */
internal fun withSeasons(episodes: List<Episode>): List<Any> = buildList {
    var season: Int? = null
    episodes.forEach { e -> if (e.season != season) { add(e.season); season = e.season }; add(e) }
}

@Composable
private fun EpisodeList(item: Playable.Show, controller: PlaybackController, ground: Color) {
    // Beim Schauen merkt sich die App alle zehn Sekunden die Stelle. Nur wenn sich etwas anderes als die laufende Folge ändert, geht das die Liste etwas an.
    val running = Keys.episode(item.episode.id)
    val data = LocalContext.current.graph.user.data
    val others by key(running) { data.rememberPart { d -> d.progress - running } }
    val own = remember(running) { data.value.progress[running] }
    val lines = remember(item.episodes) { withSeasons(item.episodes) }
    val at = remember(lines, item.episode.id) { lines.indexOfFirst { it is Episode && it.id == item.episode.id } }
    // Gleich unter die stehende Überschrift, damit davor nicht eine halbe Folge hervorschaut.
    val under = with(LocalDensity.current) { -(MaterialTheme.typography.titleMedium.lineHeight.toPx() + 20.dp.toPx()).toInt() }
    val state = rememberLazyListState(at.coerceAtLeast(0), if (at > 0) under else 0)
    LaunchedEffect(item.episode.id) {
        val seen = state.layoutInfo.visibleItemsInfo
        if (at < 0 || seen.isEmpty()) return@LaunchedEffect
        // Unter der stehenden Überschrift oder halb unter dem Rand zählt nicht als gesehen.
        val top = seen.firstOrNull { it.contentType == SEASON }?.size ?: 0
        if (seen.none { it.index == at && it.offset >= top && it.offset + it.size <= state.layoutInfo.viewportEndOffset }) state.animateScrollToItem(at, under)
    }
    LazyColumn(Modifier.fillMaxSize(), state, contentPadding = PaddingValues(bottom = 8.dp)) {
        lines.forEachIndexed { i, line ->
            if (line is Episode) item(line.id, EPISODE) {
                EpisodeRow(line, item.series.poster, others[Keys.episode(line.id)] ?: own.takeIf { line.id == item.episode.id }, playing = line.id == item.episode.id) {
                    if (line.id != item.episode.id) controller.playEpisode(item.copy(episode = line))
                }
            } else stickyHeader("Staffel $i", SEASON) {
                Text(
                    if (line == 0) "Extras" else "Staffel $line",
                    Modifier.fillMaxWidth().background(ground).padding(16.dp, 10.dp).semantics { heading() }, style = MaterialTheme.typography.titleMedium,
                )
            }
        }
    }
}
private const val SEASON = "Staffel"
private const val EPISODE = "Folge"

private val quiet @Composable get() = MaterialTheme.colorScheme.onSurfaceVariant

@Composable
private fun Page(modifier: Modifier = Modifier, content: @Composable () -> Unit) =
    Column(modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp, 16.dp), Arrangement.spacedBy(16.dp)) { content() }

/** Ein Sender: was läuft, worum es geht und was danach kommt. */
@Composable
private fun AboutChannel(item: Playable.Live, running: Boolean = true, after: Boolean = true) = Page {
    val now = rememberNow()
    val programs = rememberKnownPrograms(item.channel)?.filter { it.end > now }
    val current = programs?.firstOrNull { it.start <= now }
    if (running) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        ChannelLogo(item.channel, Modifier.size(width = 64.dp, height = 42.dp))
        Text(item.title, Modifier.weight(1f), quiet, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        LiveBadge()
    }
    if (running && programs?.isEmpty() == true) Text("Für diesen Sender gibt es keine Programmangaben.", color = quiet)
    if (running && current != null) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(current.title, style = MaterialTheme.typography.headlineSmall)
            Text("${clock(current.start)} – ${clock(current.end)}", style = MaterialTheme.typography.labelLarge, color = quiet)
            Bar(current.progress(now), Modifier.padding(top = 2.dp).clip(CircleShape), Color.White.copy(alpha = 0.16f))
        }
        Description(current.description, current.title)
    }
    val later = programs.orEmpty().filter { it.start > now }
    if (after && later.isNotEmpty()) Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Danach", Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium)
        later.take(8).forEach { p ->
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Text(clock(p.start), Modifier.alignByBaseline(), quiet, style = MaterialTheme.typography.labelLarge)
                Text(p.title, Modifier.alignByBaseline(), style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun Description(text: String?, title: String = "") {
    text?.trim()?.takeIf { it.isNotEmpty() && it != title }?.let { Text(it, style = MaterialTheme.typography.bodyLarge.copy(lineHeight = MaterialTheme.typography.bodyLarge.lineHeight * 1.05f)) }
}

/** Eine Folge: Die Liste steht daneben, hier geht es nur um diese eine. */
@Composable
private fun AboutEpisode(item: Playable) = Page {
    val show = item as? Playable.Show ?: return@Page
    Text(show.series.name, color = quiet, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(show.episode.title, style = MaterialTheme.typography.headlineSmall)
        MetaLine(if (show.episode.season == 0) "Extra ${show.episode.number}" else "Staffel ${show.episode.season}, Folge ${show.episode.number}", show.episode.durationSecs?.let(::minutes))
    }
    Description(show.episode.plot ?: show.series.plot)
}

/** Ein Film oder eine Sendung von gestern: Daneben gibt es keine Liste, dafür Platz für alles Wissenswerte und zwei grosse Knöpfe in Reichweite der Daumen. */
@Composable
private fun AboutFilm(item: Playable, controller: PlaybackController, seam: Dp?, modifier: Modifier) {
    val graph = LocalContext.current.graph
    val movie = (item as? Playable.Film)?.movie
    val loaded = if (movie != null) load(movie.id, 0) { graph.repository.movieDetails(movie.id) } else null
    val details = (loaded as? Loaded.Ready<MovieDetails>)?.value
    val past = item as? Playable.CatchUp
    val plot = details?.plot ?: past?.program?.description
    val about = @Composable {
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            if (movie != null) Artwork(movie.poster, movie.name, Modifier.width(92.dp).aspectRatio(2f / 3f).clip(cardShape).border(1.dp, Hairline, cardShape))
            else if (past != null) ChannelLogo(past.channel, Modifier.size(width = 92.dp, height = 60.dp))
            Column(Modifier.weight(1f), Arrangement.spacedBy(6.dp)) {
                Text(item.title, style = MaterialTheme.typography.headlineSmall, maxLines = 3, overflow = TextOverflow.Ellipsis)
                if (movie != null) MetaLine((movie.year ?: details?.year)?.toString(), details?.durationSecs?.let(::minutes))
                past?.let { MetaLine(it.channel.name, day(it.program.start), "${clock(it.program.start)} – ${clock(it.program.end)}") }
                (movie?.genre ?: details?.genre)?.takeIf { it.isNotBlank() }?.let { Text(it, color = quiet, style = MaterialTheme.typography.bodyMedium) }
            }
        }
    }
    val story = @Composable {
        Description(plot, item.title)
        // Ohne Netz gibt es vielleicht doch eine: Dann steht da, woran es liegt.
        if (loaded is Loaded.Failed) Text(loaded.message, color = quiet)
        else if (plot.isNullOrBlank() && loaded !is Loaded.Loading) Text("Zu diesem Titel gibt es keine Beschreibung.", color = quiet)
    }
    val people = @Composable {
        Fact("Mit", details?.cast)
        Fact("Regie", details?.director)
    }
    val restart: @Composable RowScope.() -> Unit = {
        BigAction(R.drawable.ic_replay, "Von vorn") { controller.fromStart(item) }
    }
    val keep: @Composable RowScope.() -> Unit = {
        if (movie != null) {
            val favorites by graph.user.data.rememberPart { it.favorites }
            val on = Keys.movie(movie.id) in favorites
            BigAction(if (on) R.drawable.ic_favorite else R.drawable.ic_favorite_border, if (on) "Gemerkt" else "Merken", if (on) LiveRed else Color.White) { graph.user.toggleFavorite(Keys.movie(movie.id)) }
        } else if (past != null) BigAction(R.drawable.ic_live, "Jetzt live") {
            controller.playLive(past.channel, graph.repository.library.value?.channels?.takeIf { all -> all.any { it.key == past.channel.key } } ?: listOf(past.channel))
        }
    }
    // Was nicht mehr ganz Platz hat, läuft vor den Knöpfen sanft aus: So sieht man, dass es weitergeht.
    val ground = MaterialTheme.colorScheme.background
    val fade = Modifier.drawWithContent {
        drawContent()
        val high = 28.dp.toPx()
        drawRect(Brush.verticalGradient(listOf(ground.copy(alpha = 0f), ground), size.height - high, size.height), Offset(0f, size.height - high), Size(size.width, high))
    }
    Column(modifier) {
        if (seam != null) Row(Modifier.weight(1f).then(fade)) {
            Page(Modifier.width(seam)) { about(); people() }
            Page(Modifier.weight(1f)) { story() }
        } else Page(Modifier.weight(1f).then(fade)) { about(); story(); people() }
        if (seam != null) Row(Modifier.padding(bottom = 16.dp)) {
            Row(Modifier.width(seam).padding(start = 20.dp, end = 12.dp)) { restart() }
            Row(Modifier.weight(1f).padding(start = 12.dp, end = 20.dp)) { keep() }
        } else Row(Modifier.padding(16.dp, 12.dp), Arrangement.spacedBy(12.dp)) { restart(); keep() }
    }
}

/** Von vorn heisst: Er läuft jetzt, und zwar vom Anfang. Auch wenn er steht, zu Ende ist oder noch gar nicht geladen war. */
private fun PlaybackController.fromStart(item: Playable) {
    val s = state.value
    if (!s.canSeek || s.status != Status.PLAYING && s.status != Status.PAUSED) return play(item, 0)
    seekTo(0)
    if (s.status == Status.PAUSED) togglePlay()
}

@Composable
private fun RowScope.BigAction(icon: Int, text: String, tint: Color = Color.White, onClick: () -> Unit) =
    Button(onClick, Modifier.weight(1f).height(56.dp), shape = RoundedCornerShape(18.dp), colors = ButtonDefaults.buttonColors(Glass, Color.White), contentPadding = PaddingValues(horizontal = 12.dp)) {
        AppIcon(icon, null, Modifier.size(22.dp), tint)
        Spacer(Modifier.width(10.dp))
        Text(text, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }

@Composable
private fun Fact(label: String, value: String?) {
    if (value.isNullOrBlank()) return
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(label, style = MaterialTheme.typography.labelLarge, color = quiet)
        Text(value, style = MaterialTheme.typography.bodyLarge)
    }
}

/** Die Bedienung als Pult: Nichts davon liegt über dem Bild, und alles bleibt stehen. @param roomy ohne Liste daneben: Dann dürfen die Knöpfe grösser sein */
@Composable
private fun TableControls(state: PlayState, controller: PlaybackController, tools: Tools, roomy: Boolean, onTouch: () -> Unit, onDrag: (Boolean) -> Unit) {
    val item = state.item ?: return
    val live = item as? Playable.Live
    Column(Modifier.widthIn(max = 640.dp).fillMaxWidth().verticalScroll(rememberScrollState()).padding(12.dp, 4.dp), Arrangement.spacedBy(if (roomy) 14.dp else 8.dp), Alignment.CenterHorizontally) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            ActionIcon(R.drawable.ic_back, "Schließen") { controller.collapse() }
            Column(Modifier.weight(1f).padding(horizontal = 4.dp)) {
                Text(item.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                (item.subtitle ?: live?.variant?.label)?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis) }
            }
            tools.heart?.let { ActionIcon(it.icon, it.description, tint = it.tint, onClick = it.onClick) }
            CastButton()
        }
        SoundHint(controller)
        if (live != null) NowNext(live) else SeekBar(state, controller, onDrag, onTouch)
        // Neben der Liste der Folgen ist nur für die gewohnte Grösse Platz.
        val scale = if (roomy) 1.35f else if (live != null) 1.15f else 1f
        Row(horizontalArrangement = Arrangement.spacedBy(if (roomy) 24.dp else if (live != null) 20.dp else 8.dp), verticalAlignment = Alignment.CenterVertically) { Transport(state, controller, scale, onTouch) }
        VolumeRow(Modifier.widthIn(max = 480.dp).padding(horizontal = 12.dp))
        WordRow(tools.rest)
    }
}
