package app.meinplayer.ui

import app.meinplayer.Sideways
import androidx.compose.foundation.layout.widthIn
import app.meinplayer.V4
import androidx.compose.ui.geometry.Offset
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.LayoutCoordinates
import app.meinplayer.ON_PC
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import app.meinplayer.appGraph
import androidx.compose.material3.ButtonDefaults
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.meinplayer.R
import app.meinplayer.core.Episode
import app.meinplayer.core.LiveChannel
import app.meinplayer.core.Movie
import app.meinplayer.core.MovieDetails
import app.meinplayer.core.Program
import app.meinplayer.core.Series
import app.meinplayer.core.SeriesDetails
import app.meinplayer.core.XtreamException
import app.meinplayer.data.Keys
import app.meinplayer.data.Library
import app.meinplayer.data.Progress
import app.meinplayer.playback.Playable
import app.meinplayer.playback.episodeName

internal sealed interface Loaded<out T> {
    data object Loading : Loaded<Nothing>
    data class Ready<T>(val value: T) : Loaded<T>
    data class Failed(val message: String) : Loaded<Nothing>
}

/** Lädt Details; [retry] hochzählen lädt neu. */
@Composable
internal fun <T : Any> load(key: Any, retry: Int, block: suspend () -> T?): Loaded<T> {
    val result by produceState<Loaded<T>>(Loaded.Loading, key, retry) {
        value = Loaded.Loading
        value = try {
            block()?.let { Loaded.Ready(it) } ?: Loaded.Failed("Keine Angaben vorhanden.")
        } catch (e: XtreamException) {
            Loaded.Failed(e.message.orEmpty())
        }
    }
    return result
}

@Composable
private fun Header(title: String, poster: String?, backdrop: String?, meta: @Composable () -> Unit) {
    // Wo der Text beginnt, vom oberen Rand des Bildes. Wird erst beim Zeichnen gelesen, darum kostet es keinen neuen Aufbau.
    var box by remember { mutableStateOf<LayoutCoordinates?>(null) }
    var textTop by remember { mutableFloatStateOf(0f) }
    Box(Modifier.fillMaxWidth().then(if (V4) Modifier.onPlaced { box = it } else Modifier)) {
        // Nach unten hin löst sich das Bild in die Farbstimmung der Seite auf.
        if (backdrop ?: poster != null) Artwork(
            backdrop ?: poster, title,
            Modifier.fillMaxWidth().height(if (LocalRoom.current == Room.HALF) 240.dp else minOf(with(LocalDensity.current) { LocalWindowInfo.current.containerSize.width.toDp() } * 9 / 16, 340.dp)).graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.drawWithContent {
                drawContent()
                // Seit 4.0 endet es dort, wo der Titel beginnt: Auch ein langer Name in grosser Schrift steht auf ruhigem Grund, selbst bei einem weissen Bild.
                val end = if (V4) (textTop / size.height).coerceIn(0.2f, 0.78f) else 0f
                drawRect(
                    if (V4) Brush.verticalGradient(0f to Color.Transparent, end * 0.35f to Color.Black, end * 0.5f to Color.Black, end to Color.Black.copy(alpha = 0.14f), (end + 0.16f) to Color.Transparent)
                    else Brush.verticalGradient(0f to Color.Transparent, 0.22f to Color.Black, 0.35f to Color.Black, 0.97f to Color.Transparent), blendMode = BlendMode.DstIn,
                )
            },
        ) else Spacer(Modifier.fillMaxWidth().height(184.dp))
        Row(Modifier.align(Alignment.BottomStart).padding(horizontal = 16.dp), verticalAlignment = Alignment.Bottom) {
            Artwork(poster, title, Modifier.width(if (ON_PC) 168.dp else 112.dp).aspectRatio(2f / 3f).clip(cardShape).border(1.dp, Hairline, cardShape))
            Column(Modifier.padding(start = 16.dp, bottom = 4.dp).then(if (V4) Modifier.onPlaced { text -> box?.takeIf { it.isAttached }?.let { textTop = it.localPositionOf(text, Offset.Zero).y } } else Modifier), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(title, Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineMedium, maxLines = 4, overflow = TextOverflow.Ellipsis)
                meta()
            }
        }
    }
}

@Composable
private fun Plot(text: String) {
    var open by remember { mutableStateOf(false) }
    Text(
        text, Modifier.fillMaxWidth().clickable { open = !open }.semantics { stateDescription = if (open) "Ganz zu sehen" else "Gekürzt" }.padding(horizontal = 16.dp, vertical = 8.dp), style = MaterialTheme.typography.bodyLarge,
        maxLines = if (open) Int.MAX_VALUE else 4, overflow = TextOverflow.Ellipsis,
    )
}

@Composable
private fun Fact(label: String, value: String?) {
    if (value.isNullOrBlank()) return
    Column(Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodyMedium)
    }
}

/** Ein Knopf quer über einen großen Bildschirm sähe aus wie ein Balken. */
@Composable
internal fun Modifier.narrow() = if (ON_PC || LocalRoom.current == Room.WIDE) widthIn(max = 420.dp) else this

/** Wo es läuft, wenn man jetzt startet; null = hier. Die Fernbedienung verbindet sich erst beim Starten, sagt es aber schon vorher: Bei ihr läuft alles am Fernseher. */
@Composable
internal fun startsOn(): String? {
    val graph = appGraph()
    val device by graph.cast.device.collectAsStateWithLifecycle()
    val chosen by graph.user.family.rememberPart { it.tv?.name }
    return device ?: chosen.takeIf { graph.remote }
}

/** Startknopf mit Hinweis, ob auf dem Fernseher oder dem Handy abgespielt wird. Überall derselbe helle wie bei Filmen und auf der Startseite, bei Kindern golden. */
@Composable
internal fun PlayButton(label: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val device = startsOn()
    Button(onClick, modifier.fillMaxWidth().then(if (appGraph().remote) Modifier.heightIn(min = 56.dp) else Modifier.height(52.dp)), colors = mainButton()) {
        AppIcon(if (device != null) R.drawable.ic_cast_connected else R.drawable.ic_play, null, Modifier.size(22.dp))
        Spacer(Modifier.width(8.dp))
        // Auf der Fernbedienung steht der Fernseher immer dabei. In einer eigenen Zeile verdrängt sein Name auch bei grosser Schrift nichts.
        if (device != null && appGraph().remote) Column {
            Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("auf $device", style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        else Text(if (device != null) "$label auf $device" else label, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

// ---- Film ----

@Composable
fun MovieDetailScreen(movie: Movie, library: Library? = null, nav: NavViewModel? = null) {
    val graph = appGraph()
    if (V4 && library != null && nav != null) return key(nav.visit(Screen.MovieDetail(movie.id))) { FilmPage(movie, library, nav) }
    val user by graph.user.data.whileSeen()
    val details = (load(movie.id, 0) { graph.repository.movieDetails(movie.id) } as? Loaded.Ready<MovieDetails>)?.value
    val progress = user.progress[Keys.movie(movie.id)]
    val resumable = progress != null && graph.player.resumePosition(Playable.Film(movie)) > 0
    // Die Detailantwort kennt die Dateiendung manchmal genauer als die Liste.
    // Und das Genre entscheidet mit, ob ein Kind den Film sehen darf.
    val playable = movie.copy(extension = details?.extension ?: movie.extension, genre = details?.genre ?: movie.genre)

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 32.dp + LocalBelow.current)) {
        item {
            Header(movie.name, movie.poster, details?.backdrop) {
                MetaLine((movie.year ?: details?.year)?.toString(), details?.durationSecs?.let(::minutes))
                (movie.rating ?: details?.rating)?.let { Rating(it) }
            }
        }
        item {
            Column(Modifier.narrow().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                PlayButton(if (resumable) "Weiterschauen ab ${duration(progress.positionMs)}" else "Abspielen") { graph.player.playMovie(playable) }
                if (resumable) Bar(progress.fraction, Modifier.clip(CircleShape), Color.White.copy(alpha = 0.2f))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (resumable) Button({ graph.player.playMovie(playable, fromStart = true) }, Modifier.weight(1f), colors = glassButton()) { Text("Von vorn") }
                    MyListButton(Keys.movie(movie.id), user.favorites, Modifier.weight(1f))
                }
                KidsApproval(Keys.movie(movie.id), movie.name, movie.adult) { it.allows(playable) }
            }
        }
        details?.plot?.let { item { Plot(it) } }
        item {
            Fact("Genre", details?.genre)
            Fact("Mit", details?.cast)
            Fact("Regie", details?.director)
        }
    }
}

@Composable
internal fun MyListButton(key: String, favorites: List<String>, modifier: Modifier = Modifier, padding: PaddingValues = ButtonDefaults.ContentPadding) {
    val graph = appGraph()
    val on = key in favorites
    Button({ graph.user.toggleFavorite(key) }, modifier.semantics { stateDescription = if (on) "Auf deiner Liste" else "Nicht auf deiner Liste" }, colors = glassButton(), contentPadding = padding) {
        AppIcon(if (on) R.drawable.ic_favorite else R.drawable.ic_favorite_border, null, Modifier.size(18.dp), if (on) LiveRed else if (V4) Color.White else MaterialTheme.colorScheme.primary)
        Spacer(Modifier.width(8.dp))
        Text(if (on) "Gemerkt" else "Merken")
    }
}

// ---- Serie ----

/** Welche Folge ist dran? Angefangene fortsetzen, sonst die nach der zuletzt gesehenen. */
internal fun nextUp(episodes: List<Episode>, progress: Map<String, Progress>): Episode? {
    val last = episodes.mapNotNull { e -> progress[Keys.episode(e.id)]?.let { e to it } }.maxByOrNull { it.second.updatedAt }
        ?: return episodes.firstOrNull { it.season > 0 } ?: episodes.firstOrNull()
    if (!last.second.finished) return last.first
    return episodes.getOrNull(episodes.indexOf(last.first) + 1) ?: last.first
}

@Composable
fun SeriesDetailScreen(series: Series, library: Library? = null, nav: NavViewModel? = null) {
    val graph = appGraph()
    if (V4 && library != null && nav != null) return key(nav.visit(Screen.SeriesDetail(series.id))) { SeriesPage(series, library, nav) }
    val user by graph.user.data.whileSeen()
    var retry by remember { mutableIntStateOf(0) }
    val loaded = load(series.id, retry) { graph.repository.seriesDetails(series.id) }
    val details = (loaded as? Loaded.Ready<SeriesDetails>)?.value
    val upNext = remember(details, user.progress) { details?.let { nextUp(it.episodes, user.progress) } }
    val playable = series.copy(genre = details?.genre ?: series.genre)
    var season by rememberSaveable { mutableStateOf<Int?>(null) }
    LaunchedEffect(details) { if (season == null) season = upNext?.season }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 32.dp + LocalBelow.current)) {
        item {
            Header(series.name, series.poster, details?.backdrop) {
                MetaLine(series.year?.toString(), details?.seasons?.size?.takeIf { it > 0 }?.let { if (it == 1) "1 Staffel" else "$it Staffeln" })
                series.rating?.let { Rating(it) }
            }
        }
        item {
            Column(Modifier.narrow().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (upNext != null) {
                    val started = user.progress[Keys.episode(upNext.id)]?.let { !it.finished && it.positionMs > 30_000 } == true
                    PlayButton("${episodeName(upNext.season, upNext.number)} ${if (started) "weiterschauen" else "abspielen"}") {
                        graph.player.playEpisode(Playable.Show(playable, upNext, details!!.episodes))
                    }
                }
                MyListButton(Keys.series(series.id), user.favorites, Modifier.fillMaxWidth())
                KidsApproval(Keys.series(series.id), series.name, series.adult) { it.allows(playable) }
            }
        }
        (details?.plot ?: series.plot)?.let { item { Plot(it) } }
        item { Fact("Genre", details?.genre ?: series.genre); Fact("Mit", details?.cast) }
        when (loaded) {
            is Loaded.Loading -> item { Box(Modifier.fillMaxWidth().padding(32.dp), Alignment.Center) { Spinner() } }
            is Loaded.Failed -> item { Message(R.drawable.ic_error, "Folgen konnten nicht geladen werden", loaded.message, action = "Nochmal versuchen") { retry++ } }
            is Loaded.Ready -> {
                val all = loaded.value.episodes
                if (all.isEmpty()) item { Message(R.drawable.ic_series, "Noch keine Folgen vorhanden", null) }
                if (loaded.value.seasons.size > 1) item {
                    val row = rememberLazyListState()
                    LaunchedEffect(season != null) { loaded.value.seasons.indexOf(season).let { if (it > 2) row.scrollToItem(it - 1) } }
                    Sideways(row) { LazyRow(Modifier.softEdges(row), state = row, contentPadding = PaddingValues(16.dp, 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(loaded.value.seasons) { s ->
                            FilterChip(s == season, { season = s }, { Text(if (s == 0) "Extras" else "Staffel $s") }, shape = CircleShape, colors = glassChip())
                        }
                    } }
                }
                items(all.filter { it.season == (season ?: it.season) }, key = { it.id }) { e ->
                    EpisodeRow(e, series.poster, user.progress[Keys.episode(e.id)]) { graph.player.playEpisode(Playable.Show(playable, e, all)) }
                }
            }
        }
    }
}

@Composable
internal fun EpisodeRow(episode: Episode, fallback: String?, progress: Progress?, playing: Boolean = false, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().then(if (playing) Modifier.background(MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.6f)) else Modifier).clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.width(128.dp).aspectRatio(16f / 9f).clip(RoundedCornerShape(10.dp))) {
            Artwork(episode.image ?: fallback, "Folge ${episode.number}", Modifier.fillMaxSize(), label = Label.CENTER)
            if (progress != null && !progress.finished) Bar(progress.fraction, Modifier.align(Alignment.BottomCenter))
            if (progress?.finished == true) Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.55f)), Alignment.Center) {
                AppIcon(R.drawable.ic_check, "Gesehen", tint = Color.White)
            }
        }
        Column(Modifier.weight(1f).padding(start = 12.dp)) {
            Text("${episode.number}. ${episode.title}", style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            val info = episode.durationSecs?.let(::minutes)
            if (info != null) Text(info, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            episode.plot?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis) }
        }
    }
}

// ---- Programm eines Senders ----

/** @param evening wer aus der Übersicht von 20:15 kommt, will zu dieser Sendung */
@Composable
fun GuideScreen(channel: LiveChannel, siblings: List<LiveChannel>, evening: Long? = null, picked: Long? = null, onKeep: () -> Unit = {}) {
    val graph = appGraph()
    if (V4) return ChannelPage(channel, siblings, evening, picked, onKeep)
    val user by graph.user.data.whileSeen()
    var retry by remember { mutableIntStateOf(0) }
    val loaded = load(channel.key, retry) { graph.repository.guide(channel) }
    val now = rememberNow()
    var selected by remember { mutableStateOf<Program?>(null) }
    val archiveFrom = now - (channel.archive?.archiveDays ?: 0) * 86_400L
    val state = rememberLazyListState()

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            ChannelLogo(channel, Modifier.size(width = 76.dp, height = 50.dp))
            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                Text(channel.name, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                MetaLine(channel.variants.map { it.quality.label }.distinct().joinToString(", "), channel.archive?.let { "Rückblick ${it.archiveDays} ${if (it.archiveDays == 1) "Tag" else "Tage"}" })
            }
            FavoriteButton(Keys.live(channel.key) in user.favorites) { graph.user.toggleFavorite(Keys.live(channel.key)) }
        }
        PlayButton("Live ansehen", Modifier.narrow().padding(horizontal = 16.dp, vertical = 8.dp)) { graph.player.playLive(channel, siblings) }
        Column(Modifier.padding(horizontal = 16.dp)) { KidsApproval(Keys.live(channel.key), channel.name, channel.adult) { it.allows(channel) } }
        when (loaded) {
            is Loaded.Loading -> Box(Modifier.fillMaxWidth().padding(32.dp), Alignment.Center) { Spinner() }
            is Loaded.Failed -> Message(R.drawable.ic_error, "Programm nicht verfügbar", loaded.message, action = "Nochmal versuchen") { retry++ }
            is Loaded.Ready -> {
                val programs = remember(loaded, archiveFrom / 3600) { loaded.value.filter { it.end > now || channel.archive != null && it.start >= archiveFrom } }
                LaunchedEffect(programs) {
                    val i = programs.indexOfFirst { it.end > now }
                    if (i > 0) state.scrollToItem(i + programs.take(i + 1).map { day(it.start) }.distinct().size - 1)
                }
                if (programs.isEmpty()) Message(R.drawable.ic_schedule, "Kein Programm vorhanden", "Für diesen Sender gibt es keine Sendezeiten.")
                else LazyColumn(Modifier.fillMaxSize(), state, contentPadding = screenPadding()) {
                    programs.groupBy { day(it.start) }.forEach { (label, list) ->
                        item(key = label) { Text(label, Modifier.padding(16.dp, 14.dp, 16.dp, 6.dp).semantics { heading() }, style = MaterialTheme.typography.titleMedium, color = quietAccent) }
                        items(list, key = { it.start }) { p ->
                            val past = p.end <= now
                            val live = now in p.start until p.end
                            val replayable = channel.archive != null && p.start < now && p.serverStart != null
                            ProgramRow(p, live, past, replayable, open = selected == p, onToggle = { selected = if (selected == p) null else p }) {
                                graph.player.playCatchUp(channel, p)
                            }
                            HorizontalDivider(Modifier.padding(start = 76.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ProgramRow(p: Program, live: Boolean, past: Boolean, replayable: Boolean, open: Boolean, onToggle: () -> Unit, onReplay: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().background(if (live) MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.4f) else Color.Transparent)
            .clickable(onClick = onToggle).padding(start = 16.dp, end = 4.dp, top = 10.dp, bottom = 10.dp),
    ) {
        Text(clock(p.start), Modifier.width(60.dp * if (V4) LocalDensity.current.fontScale.coerceAtLeast(1f) else 1f).padding(top = 2.dp), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Column(Modifier.weight(1f)) {
            Text(
                p.title, style = MaterialTheme.typography.bodyLarge, maxLines = if (open) 4 else 1, overflow = TextOverflow.Ellipsis,
                color = if (past && !replayable) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
            )
            if (open) Text(
                "bis ${clock(p.end)} Uhr" + if (p.description.isNotBlank()) "\n${p.description}" else "", Modifier.padding(top = 4.dp),
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (live) LiveBadge(Modifier.padding(8.dp))
        if (replayable) ActionIcon(R.drawable.ic_replay, "Von Anfang an ansehen", tint = quietAccent, onClick = onReplay)
    }
}

@Composable
internal fun glassButton() = ButtonDefaults.buttonColors(Glass, Color.White)
