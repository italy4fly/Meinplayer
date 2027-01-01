package app.meinplayer.ui

import app.meinplayer.EpisodeDownload
import app.meinplayer.FilmDownload
import app.meinplayer.NextDownloads
import app.meinplayer.hasDownloads
import app.meinplayer.R
import androidx.compose.ui.semantics.Role
import app.meinplayer.core.search.Fact
import app.meinplayer.personLink
import app.meinplayer.appGraph
import app.meinplayer.core.Episode
import app.meinplayer.core.Movie
import app.meinplayer.core.Series
import app.meinplayer.core.Similar
import app.meinplayer.core.Title
import app.meinplayer.core.XtreamException
import app.meinplayer.data.Keys
import app.meinplayer.data.Library
import app.meinplayer.data.Progress
import app.meinplayer.data.guarded
import app.meinplayer.playback.Playable
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.Hyphens
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.meinplayer.playback.episodeName
import coil3.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

// Die Seite eines Films oder einer Serie: oben ein ruhiges Bild, darunter der Titel und ein einziger grosser Knopf.
// Bild, Titel und Knöpfe stehen vom ersten Augenblick an fest. Was erst geladen wird, kommt darunter dazu und schiebt nichts weg.

/** Wie [load], aber was die App schon weiss, steht sofort da. Sonst spränge die Seite beim Zurückkommen wieder nach oben. */
@Composable
private fun <T : Any> loadKnown(key: Any, retry: Int, known: T?, block: suspend () -> T?): Loaded<T> {
    val result by produceState<Loaded<T>>(known?.let { Loaded.Ready(it) } ?: Loaded.Loading, key, retry) {
        val before = value as? Loaded.Ready
        if (before == null) value = Loaded.Loading
        value = try {
            block()?.let { Loaded.Ready(it) } ?: before ?: Loaded.Failed("Keine Angaben vorhanden.")
        } catch (e: XtreamException) {
            before ?: Loaded.Failed(e.message.orEmpty())
        }
    }
    return result
}

/** Was auf dem grossen Knopf steht und was er tut. */
private class Main(val label: String, val icon: Int = R.drawable.ic_play, val onClick: () -> Unit)

@Composable
internal fun FilmPage(movie: Movie, library: Library, nav: NavViewModel) {
    val graph = appGraph()
    val user by graph.user.data.whileSeen()
    val loaded = loadKnown(movie.id, 0, graph.repository.knownMovie(movie.id)) { graph.repository.movieDetails(movie.id) }
    val details = (loaded as? Loaded.Ready)?.value
    val progress = user.progress[Keys.movie(movie.id)]
    val resumable = progress != null && graph.player.resumePosition(Playable.Film(movie)) > 0
    // Das Genre entscheidet mit, ob ein Kind den Film sehen darf, und die Dateiendung kennt die Detailantwort manchmal genauer.
    val playable = movie.copy(extension = details?.extension ?: movie.extension, genre = details?.genre ?: movie.genre)
    val main = Main(when { resumable -> "Weiterschauen, ${left(progress)}"; progress?.finished == true -> "Nochmal ansehen"; else -> "Abspielen" }) { graph.player.playMovie(playable) }
    val alike = rememberAlike(Title(playable), library, nav, loaded !is Loaded.Loading)
    // Mit grosser Schrift haben drei Knöpfe nebeneinander keinen Platz. Mit gewöhnlicher rücken sie nur etwas zusammen.
    val third = hasDownloads() && resumable
    val tight = if (third) PaddingValues(horizontal = 10.dp) else ButtonDefaults.ContentPadding
    TitleStage(
        movie.name, movie.poster, details?.backdrop, loaded !is Loaded.Loading,
        rating = movie.rating ?: details?.rating, facts = listOf((movie.year ?: details?.year)?.toString(), details?.durationSecs?.let(::minutes), short(playable.genre)),
        ahead = null, main = main, progress = progress?.fraction?.takeIf { resumable },
        actions = {
            if (resumable) Quiet(R.drawable.ic_replay, "Von vorn", tight) { graph.player.playMovie(playable, fromStart = true) }
            MyListButton(Keys.movie(movie.id), user.favorites, Modifier.weight(1f).height(48.dp), tight)
            if (!(third && bigLetters)) FilmDownload(playable, library, details)
        },
        below = if (third && bigLetters) ({ FilmDownload(playable, library, details, wide = true) }) else null,
        story = {
            val plot = details?.plot?.trim()
            // Abspielen geht auch ohne Beschreibung. Fehlt sie, steht hier, woran es liegt.
            if (!plot.isNullOrEmpty()) Story(plot) else Hint(if (loaded is Loaded.Failed) loaded.message else "Zu diesem Film gibt es keine Beschreibung.")
        },
        people = listOf("Mit" to details?.cast, "Regie" to details?.director), onPerson = personLink(nav),
        kids = { KidsApproval(Keys.movie(movie.id), movie.name, movie.adult) { it.allows(playable) } },
    ) { alike("Mehr wie dieser", alike) }
}

@Composable
internal fun SeriesPage(series: Series, library: Library, nav: NavViewModel) {
    val graph = appGraph()
    val user by graph.user.data.whileSeen()
    var retry by remember { mutableIntStateOf(0) }
    val loaded = loadKnown(series.id, retry, graph.repository.knownSeries(series.id)) { graph.repository.seriesDetails(series.id) }
    val details = (loaded as? Loaded.Ready)?.value
    val all = details?.episodes.orEmpty()
    val upNext = remember(details, user.progress) { details?.let { nextUp(it.episodes, user.progress) } }
    val playable = series.copy(genre = details?.genre ?: series.genre)
    // Ob man mitten in einer Folge steckt, weiss die App schon, bevor die Folgen geladen sind: So bleibt der Platz für den Fortschritt von Anfang an frei.
    val current = if (details != null) upNext?.let { user.progress[Keys.episode(it.id)] } else remember(user.progress) { user.progress.values.filter { it.seriesId == series.id }.maxByOrNull { it.updatedAt } }
    val resumable = current != null && !current.finished && current.positionMs > 30_000
    fun play(e: Episode, fromStart: Boolean = false) = graph.player.playEpisode(Playable.Show(playable, e, all), fromStart)

    // Beim Öffnen und nach jeder gesehenen Folge steht die Staffel da, in der es weitergeht. Dazwischen gilt, was jemand selbst gewählt hat.
    var chosen by rememberSaveable { mutableStateOf<Int?>(null) }
    var chosenAt by rememberSaveable { mutableStateOf<Int?>(null) }
    val season = chosen.takeIf { chosenAt == upNext?.id } ?: upNext?.season

    val alike = rememberAlike(Title(playable), library, nav, loaded !is Loaded.Loading)
    val main = when {
        loaded is Loaded.Failed -> Main("Nochmal laden", R.drawable.ic_refresh) { retry++ }
        upNext == null -> null
        else -> {
            val what = if (upNext.season == 0) "Extra" else "Folge"
            Main(when { resumable -> "Weiterschauen, ${left(current)}"; current?.finished == true -> "$what ${upNext.number} nochmal ansehen"; else -> "$what ${upNext.number} ansehen" }) { play(upNext) }
        }
    }
    val plot = (details?.plot ?: series.plot)?.trim()
    TitleStage(
        series.name, series.poster, details?.backdrop, loaded !is Loaded.Loading,
        rating = series.rating, facts = listOf(series.year?.toString(), details?.seasons?.count { it > 0 }?.takeIf { it > 0 }?.let { if (it == 1) "1 Staffel" else "$it Staffeln" }, short(playable.genre)),
        // Wo man mitten drin steckt, weiss die App schon, bevor der Anbieter antwortet.
        ahead = (upNext?.let { ahead(it.season, it.number, it.title) } ?: current?.takeIf { resumable }?.let { ahead(it.season, it.episode, it.title) }).orEmpty(), main = main, progress = current?.fraction?.takeIf { resumable },
        actions = {
            if (resumable && upNext != null) Quiet(R.drawable.ic_replay, "Von vorn") { play(upNext, fromStart = true) }
            else if (resumable && loaded is Loaded.Loading) Spacer(Modifier.weight(1f))
            MyListButton(Keys.series(series.id), user.favorites, Modifier.weight(1f).height(48.dp))
        },
        below = { NextDownloads(playable, all, loaded is Loaded.Loading) },
        story = {
            if (loaded is Loaded.Failed) Hint("Die Folgen konnten nicht geladen werden. ${loaded.message}")
            else if (all.isEmpty()) Hint("Noch keine Folgen vorhanden.")
            if (!plot.isNullOrEmpty()) Story(plot)
        },
        people = listOf("Mit" to details?.cast), onPerson = personLink(nav),
        kids = { KidsApproval(Keys.series(series.id), series.name, series.adult) { it.allows(playable) } },
        middle = { fade ->
            val seasons = details?.seasons.orEmpty()
            if (seasons.size > 1) item(key = "staffeln") { Seasons(seasons, season, Modifier.then(fade)) { chosen = it; chosenAt = upNext?.id } }
            if (all.isNotEmpty()) item(key = "folgen") {
                val shown = remember(all, season) { all.filter { it.season == (season ?: it.season) } }
                // Je Staffel eine eigene Stelle: Die nächste beginnt nicht irgendwo in der Mitte.
                key(season) { Episodes(shown, upNext, details?.backdrop ?: series.poster, user.progress, fade, { e, m -> EpisodeDownload(playable, e, all, m) }) { play(it) } }
            }
        },
    ) { alike("Mehr wie diese", alike) }
}

private fun left(p: Progress) = "noch ${minutes(((p.durationMs - p.positionMs) / 1000).toInt().coerceAtLeast(60))}"
private fun ahead(season: Int?, number: Int?, title: String?) = listOfNotNull(if (season != null && number != null) episodeName(season, number) else null, title).joinToString("  ·  ")
/** Zwei Genres sagen genug. */
private fun short(genre: String?) = genre?.split(',', '/', '|')?.map { it.trim() }?.filter { it.isNotEmpty() }?.take(2)?.joinToString(", ")

// ---- Aufbau ----

/**
 * @param settled die Antwort des Anbieters ist da oder kommt nicht mehr. Erst dann steht unter den Knöpfen etwas Endgültiges.
 * @param ahead worum es beim grossen Knopf geht; leer hält den Platz frei, null braucht keinen
 */
@Composable
private fun TitleStage(
    name: String, poster: String?, backdrop: String?, settled: Boolean, rating: Double?, facts: List<String?>, ahead: String?, main: Main?, progress: Float?,
    actions: @Composable RowScope.() -> Unit, below: (@Composable () -> Unit)?, story: @Composable () -> Unit, people: List<Pair<String, String?>>, onPerson: ((String) -> Unit)?, kids: @Composable () -> Unit,
    middle: LazyListScope.(Modifier) -> Unit = {}, end: LazyListScope.() -> Unit,
) {
    CountRebuild("Titelseite")
    val wide = LocalRoom.current == Room.WIDE
    val shown = remember { Animatable(if (settled) 1f else 0f) }
    LaunchedEffect(settled) { if (settled) shown.animateTo(1f, tween(280)) else shown.snapTo(0f) }
    val fade = Modifier.graphicsLayer { alpha = shown.value }
    val scale = LocalDensity.current.fontScale.coerceAtLeast(1f)
    val room = LocalStage.current?.height

    val lead = @Composable {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(name, Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineMedium.copy(hyphens = Hyphens.Auto), maxLines = 4, overflow = TextOverflow.Ellipsis)
            Facts(rating, facts)
        }
        Column(Modifier.padding(top = 16.dp), Arrangement.spacedBy(10.dp)) {
            if (ahead != null) Text(ahead.ifEmpty { " " }, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (progress != null) Bar(progress, Modifier.padding(bottom = 4.dp).clip(CircleShape), Color.White.copy(alpha = 0.16f))
            if (main != null || !settled) MainButton(main)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), content = actions)
            below?.invoke()
        }
    }
    val text = @Composable { if (settled) Column(fade) { story() } else Waiting() }
    val names = @Composable { if (settled) Column(fade, Arrangement.spacedBy(12.dp)) { people.forEach { (label, value) -> Person(label, value, onPerson) } } }

    LazyColumn(Modifier.fillMaxSize(), rememberLazyListState(), contentPadding = PaddingValues(top = 4.dp, bottom = 32.dp + LocalBelow.current)) {
        if (wide) item(key = "buehne") {
            // Bild und Angaben nebeneinander: So füllt die Seite das Quadrat, und der Knopf bleibt oben.
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), Arrangement.spacedBy(24.dp)) {
                Box(Modifier.weight(0.42f, fill = false)) { Tall(name, poster ?: backdrop, Modifier.heightIn(max = room ?: 480.dp).aspectRatio(2f / 3f)) }
                Column(Modifier.weight(0.58f).padding(top = 4.dp)) { lead(); Spacer(Modifier.height(16.dp)); text(); Spacer(Modifier.height(12.dp)); names() }
            }
        } else {
            item(key = "buehne") {
                // Aufgestellt und mit grosser Schrift gibt das Bild etwas Höhe ab, damit der Knopf über dem Knick bleibt.
                val height = minOf(232.dp, room?.let { it - (if (ahead != null) 218 else 192).dp * scale } ?: 232.dp).coerceAtLeast(112.dp)
                Picture(name, poster, backdrop, Modifier.padding(horizontal = 16.dp).fillMaxWidth().height(height))
            }
            item(key = "haupt") { Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 14.dp)) { lead() } }
            item(key = "inhalt") { Box(Modifier.padding(start = 16.dp, end = 16.dp, top = 14.dp)) { text() } }
        }
        if (!settled) return@LazyColumn
        middle(fade)
        if (!wide && people.any { !it.second.isNullOrBlank() }) item(key = "leute") { Box(Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp)) { names() } }
        item(key = "kinder") { Column(Modifier.narrow().padding(horizontal = 16.dp).then(fade), Arrangement.spacedBy(8.dp)) { Spacer(Modifier.height(8.dp)); kids() } }
        end()
    }
}

/** Ein breites Szenenbild, wenn der Anbieter eines hat. Sonst steht das Plakat selbst auf der Bühne, im Licht seiner eigenen Farben. */
@Composable
private fun Picture(name: String, poster: String?, backdrop: String?, modifier: Modifier) {
    val mood = rememberMood(name, poster).softly()
    var scene by remember(backdrop) { mutableStateOf(false) }
    val over = animateFloatAsState(if (scene) 1f else 0f, tween(400), label = "Szenenbild")
    val covered by remember { derivedStateOf { over.value == 1f } }
    Box(modifier.clip(RoundedCornerShape(RoundStage)).border(1.dp, Rim, RoundedCornerShape(RoundStage)).cover(name, mood)) {
        if (!covered) {
            if (poster != null) Artwork(poster, name, Modifier.align(Alignment.Center).padding(vertical = 16.dp).fillMaxHeight().aspectRatio(2f / 3f, matchHeightConstraintsFirst = true).clip(cardShape).border(1.dp, Hairline, cardShape))
            else Artwork(null, name, Modifier.fillMaxSize())
        }
        // Manche Anbieter schicken als Szenenbild noch einmal das Plakat. Hochkant wäre davon nur ein Streifen zu sehen.
        if (backdrop != null) AsyncImage(
            backdrop, null, Modifier.fillMaxSize().graphicsLayer { alpha = over.value }, contentScale = ContentScale.Crop,
            onSuccess = { s -> scene = s.painter.intrinsicSize.let { it.width > it.height * 1.2f } }, onError = { scene = false },
        )
    }
}

@Composable
private fun Tall(name: String, art: String?, modifier: Modifier) = RoundedCornerShape(RoundStage).let { Artwork(art, name, modifier.clip(it).border(1.dp, Hairline, it)) }

/** Eine ruhige Zeile. Ihre Höhe steht fest, auch wenn Dauer und Genre erst später kommen. */
@Composable
private fun Facts(rating: Double?, facts: List<String?>) = Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
    val lines = if (bigLetters) 2 else 1
    if (rating != null) Rating(rating)
    Text(
        // Bei grosser Schrift steht das Letzte, das Genre, auf einer eigenen Zeile, statt dass ein Punkt übrig bleibt.
        facts.filterNot { it.isNullOrBlank() }.let { if (lines > 1 && it.size > 1) it.dropLast(1).joinToString("  ·  ") + "\n" + it.last() else it.joinToString("  ·  ") }, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
        minLines = lines, maxLines = lines, overflow = TextOverflow.Ellipsis,
    )
}

/** Der eine helle Knopf. Solange noch nicht feststeht, was er tut, dreht sich darin der Kreis. */
@Composable
private fun MainButton(main: Main?) {
    val device = startsOn()
    Button({ main?.onClick?.invoke() }, Modifier.fillMaxWidth().heightIn(min = 56.dp), enabled = main != null, colors = mainButton(), contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp)) {
        if (main == null) return@Button Spinner(Modifier.size(24.dp), MaterialTheme.colorScheme.onSurfaceVariant, 2.dp)
        AppIcon(if (device != null && main.icon == R.drawable.ic_play) R.drawable.ic_cast_connected else main.icon, null, Modifier.size(24.dp))
        Spacer(Modifier.width(8.dp))
        val style = LocalTextStyle.current.merge(MaterialTheme.typography.titleMedium)
        Column {
            Text(main.label, style = style, maxLines = 1, overflow = TextOverflow.Ellipsis, autoSize = fitting(style))
            // Der Name eines Fernsehers kann lang sein. In einer eigenen Zeile verdrängt er nicht, was der Knopf tut.
            if (device != null && main.icon == R.drawable.ic_play) Text("auf $device", style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun RowScope.Quiet(icon: Int, label: String, padding: PaddingValues = ButtonDefaults.ContentPadding, onClick: () -> Unit) = Button(onClick, Modifier.weight(1f).height(48.dp), colors = glassButton(), contentPadding = padding) {
    AppIcon(icon, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text(label, maxLines = 1)
}

@Composable
private fun Hint(text: String) = Text(text, Modifier.padding(vertical = 4.dp), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)

/** Vier Zeilen genügen meistens; der Rest klappt auf. */
@Composable
private fun Story(text: String) {
    var open by rememberSaveable { mutableStateOf(false) }
    var long by remember { mutableStateOf(open) }
    Column(Modifier.fillMaxWidth().then(if (long) Modifier.clip(cardShape).clickable(onClickLabel = if (open) "Weniger anzeigen" else "Ganz lesen") { open = !open } else Modifier)) {
        Text(text, Modifier.padding(vertical = 4.dp), style = MaterialTheme.typography.bodyLarge, maxLines = if (open) Int.MAX_VALUE else 4, overflow = TextOverflow.Ellipsis, onTextLayout = { if (!open) long = it.hasVisualOverflow })
        if (long) Text(if (open) "Weniger" else "Mehr", Modifier.padding(vertical = 4.dp), style = MaterialTheme.typography.labelLarge, color = quietAccent)
    }
}

/** Hält den Platz der Beschreibung frei. Ohne Bewegung: Meistens ist sie da, bevor man hinschaut. */
@Composable
private fun Waiting() = Column(Modifier.padding(vertical = 8.dp), Arrangement.spacedBy(10.dp)) {
    val line = with(LocalDensity.current) { MaterialTheme.typography.bodyLarge.fontSize.toDp() }
    for (part in listOf(1f, 0.94f, 0.97f, 0.6f)) Box(Modifier.fillMaxWidth(part).height(line - 2.dp).clip(CircleShape).background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.07f)))
}

@Composable
private fun Person(label: String, value: String?, onOpen: ((String) -> Unit)?) {
    if (value.isNullOrBlank()) return
    val names = remember(value, onOpen == null) { if (onOpen == null) emptyList() else Fact.people(value, 24) }
    if (onOpen != null && names.isNotEmpty()) return People(label, names, onOpen)
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodyLarge, maxLines = 4, overflow = TextOverflow.Ellipsis)
    }
}

/** Jeder Name führt zu dem, was von dieser Person sonst noch da ist. Alle stehen in einer Zeile zum Schieben: So bleibt die Seite auch bei zwanzig Namen kurz. */
@Composable
private fun People(label: String, names: List<String>, onOpen: (String) -> Unit) = Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
    Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) { names.forEach { n -> Name(n, "Mehr mit $n") { onOpen(n) } } }
}

@Composable
private fun Name(text: String, does: String, onClick: () -> Unit) = Box(Modifier.heightIn(min = 48.dp).clip(CircleShape).background(Glass).border(1.dp, Hairline, CircleShape).clickable(onClickLabel = does, role = Role.Button, onClick = onClick).padding(horizontal = 16.dp, vertical = 8.dp), Alignment.Center) {
    Text(text, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
}

// ---- Folgen ----

@Composable
private fun Seasons(seasons: List<Int>, selected: Int?, modifier: Modifier, onSelect: (Int) -> Unit) {
    val at = seasons.indexOf(selected)
    val state = rememberLazyListState((at - 1).coerceAtLeast(0))
    Follow(state, at) { state.animateScrollToItem((at - 1).coerceAtLeast(0)) }
    LazyRow(modifier.padding(top = 12.dp).softEdges(state), state, PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(seasons, key = { it }) { s -> FilterChip(s == selected, { onSelect(s) }, { Text(if (s == 0) "Extras" else "Staffel $s") }, shape = CircleShape, colors = glassChip()) }
    }
}

/** Rückt die Reihe nach, wenn inzwischen etwas anderes an der Reihe ist. Wer selbst geblättert hat, findet sie sonst beim Zurückkommen so vor, wie er sie verliess. */
@Composable
private fun Follow(state: LazyListState, at: Int, move: suspend () -> Unit) {
    var seen by rememberSaveable { mutableIntStateOf(at) }
    LaunchedEffect(at) {
        if (at == seen) return@LaunchedEffect
        seen = at
        val room = state.layoutInfo
        if (at >= 0 && room.visibleItemsInfo.none { it.index == at && it.offset >= 0 && it.offset + it.size <= room.viewportEndOffset }) move()
    }
}

private val episodeWidth @Composable get() = if (bigLetters) 264.dp else 224.dp

/** Alle Folgen einer Staffel nebeneinander, und zwar gleich dort, wo es weitergeht. So bleiben Titel und Knopf stehen, auch bei vierundzwanzig Folgen. */
@Composable
private fun Episodes(list: List<Episode>, next: Episode?, fallback: String?, progress: Map<String, Progress>, modifier: Modifier, corner: @Composable (Episode, Modifier) -> Unit, onPlay: (Episode) -> Unit) {
    val at = list.indexOfFirst { it.id == next?.id }
    // Die vorige Folge schaut links noch hervor: So sieht man, dass es auch zurück geht, und der weiche Rand liegt auf ihr statt auf der nächsten.
    val before = (at - 1).coerceAtLeast(0)
    val peek = if (at > 0) with(LocalDensity.current) { (episodeWidth - 14.dp).roundToPx() } else 0
    val state = rememberLazyListState(before, peek)
    Follow(state, at) { state.animateScrollToItem(before, peek) }
    val stories = remember(list) { list.any { !it.plot.isNullOrBlank() } }
    LazyRow(modifier.padding(top = 12.dp).softEdges(state), state, PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        items(list, key = { it.id }) { e -> EpisodeCard(e, fallback, progress[Keys.episode(e.id)], e.id == next?.id, stories, { corner(e, it) }) { onPlay(e) } }
    }
}

/** Jede Karte ist gleich hoch, egal wie lang der Titel ist: Sonst wippte die Seite beim Blättern. */
@Composable
private fun EpisodeCard(e: Episode, fallback: String?, progress: Progress?, next: Boolean, stories: Boolean, corner: @Composable (Modifier) -> Unit, onClick: () -> Unit) {
    val quiet = MaterialTheme.colorScheme.onSurfaceVariant
    val state = if (next) "Als Nächstes" else if (progress?.finished == true) "Gesehen" else null
    Column(Modifier.width(episodeWidth).pressable(cardShape, onClick = onClick)) {
        Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(cardShape).border(if (next) 2.dp else 1.dp, if (next) MaterialTheme.colorScheme.primary else Hairline, cardShape)) {
            // Nummer und Titel stehen darunter: Vorlesen soll sie nur einmal.
            Artwork(e.image ?: fallback, "Folge ${e.number}", Modifier.fillMaxSize().clearAndSetSemantics { }, label = Label.CENTER)
            if (progress?.finished == true) Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.5f)))
            if (state != null) Row(
                Modifier.align(Alignment.TopStart).padding(8.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.72f)).padding(horizontal = 10.dp, vertical = 4.dp), Arrangement.spacedBy(4.dp), Alignment.CenterVertically,
            ) {
                if (!next) AppIcon(R.drawable.ic_check, null, Modifier.size(14.dp), Color.White)
                Text(state, style = MaterialTheme.typography.labelMedium, color = Color.White)
            }
            if (progress != null && !progress.finished && progress.fraction > 0.01f) Bar(progress.fraction, Modifier.align(Alignment.BottomCenter).padding(10.dp).clip(CircleShape))
            corner(Modifier.align(Alignment.TopEnd))
        }
        val words = @Composable { title: String, length: String, plot: String, full: Boolean ->
            Column(Modifier.padding(horizontal = 2.dp, vertical = 8.dp), Arrangement.spacedBy(2.dp)) {
                Text(title, style = MaterialTheme.typography.titleSmall, minLines = if (full) 2 else 1, maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (full || length.isNotEmpty()) Text(length, style = MaterialTheme.typography.bodySmall, color = quiet, maxLines = 1)
                if (stories) Text(plot, style = MaterialTheme.typography.bodySmall, color = quiet, minLines = if (full) 2 else 1, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
        Box {
            // Unsichtbar der ganze Platz. So folgt nach einem kurzen Titel trotzdem gleich die Dauer.
            Box(Modifier.clearAndSetSemantics { }) { words("", "", "", true) }
            words("${e.number}. ${e.title}", e.durationSecs?.let(::minutes).orEmpty(), e.plot.orEmpty(), false)
        }
    }
}

// ---- Mehr davon ----

/** Einmal je offenem Titel gesucht, abseits der Oberfläche. Beim Zurückkommen steht die Reihe sofort wieder da. */
@Composable
internal fun rememberAlike(title: Title, library: Library, nav: NavViewModel, settled: Boolean): Alike {
    val graph = appGraph()
    val user by graph.user.data.whileSeen()
    val found by produceState(nav.alike(library, title.key), library, settled) {
        if (!settled) return@produceState
        guarded {
            value = nav.alike(library, title.key) ?: withContext(Dispatchers.Default) {
                Similar.to(title, library.titles, graph.user.data.value.dismissed.toSet(), graph.repository.knownPeople())
            }.also { nav.keep(library, title.key, it) }
        }
    }
    val wanted = remember(found, user.dismissed) { found.orEmpty().filter { it.key !in user.dismissed } }
    return Alike(wanted, nav) { graph.user.dismiss(it.key) }
}

internal class Alike(val titles: List<Title>, val nav: NavViewModel, val onDismiss: (Title) -> Unit)

/** Zwei einsame Plakate sehen nach Versehen aus. */
private fun LazyListScope.alike(heading: String, a: Alike) {
    if (a.titles.size >= 3) row(heading, a.titles, { it.key }) { t ->
        var asking by remember { mutableStateOf(false) }
        PosterCard(t.name, t.poster, t.year?.toString(), null, Modifier.width(posterWidth), onLongClick = { asking = true }) {
            a.nav.follow(t.movie?.let { Screen.MovieDetail(it.id) } ?: Screen.SeriesDetail(t.series!!.id))
        }
        if (asking) ActionSheet(t.name, listOf(SheetAction(R.drawable.ic_visibility_off, "Nicht mehr vorschlagen") { a.onDismiss(t) })) { asking = false }
    }
}
