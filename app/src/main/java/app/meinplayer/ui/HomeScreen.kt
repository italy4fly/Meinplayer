package app.meinplayer.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import app.meinplayer.R
import app.meinplayer.core.LiveChannel
import app.meinplayer.core.Movie
import app.meinplayer.core.Series
import app.meinplayer.core.Suggestion
import app.meinplayer.core.Title
import app.meinplayer.core.XtreamException
import app.meinplayer.data.Family
import app.meinplayer.data.Library
import app.meinplayer.data.Profile
import app.meinplayer.data.Progress
import app.meinplayer.data.Taste
import app.meinplayer.data.UserData
import app.meinplayer.graph
import app.meinplayer.playback.Playable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalTime

fun greeting(profile: Profile, hour: Int = LocalTime.now().hour): String {
    val hello = when (hour) { in 5..10 -> "Guten Morgen"; in 11..16 -> "Hallo"; else -> "Guten Abend" }
    return if (profile.name == Family.DEFAULT_NAME) hello else "$hello, ${profile.name}"
}

internal data class Resume(val key: String, val progress: Progress, val movie: Movie?, val series: Series?) {
    val name get() = movie?.name ?: series!!.name
    val remaining get() = "noch ${minutes(((progress.durationMs - progress.positionMs) / 1000).toInt().coerceAtLeast(60))}"
    val screen get() = movie?.let { Screen.MovieDetail(it.id) } ?: Screen.SeriesDetail(series!!.id)
}

/** Angefangene Filme und je Serie die zuletzt gesehene Folge. */
internal fun resumeList(library: Library, user: UserData): List<Resume> = user.progress.entries
    .sortedByDescending { it.value.updatedAt }
    .mapNotNull { (key, p) ->
        val seriesId = p.seriesId
        if (seriesId != null && p.updatedAt <= (user.hiddenSeries[seriesId] ?: 0)) null
        else if (seriesId != null) library.seriesById[seriesId]?.let { Resume(key, p, null, it) }
        else library.movieById[key.substringAfter(':').toIntOrNull()]?.takeIf { !p.finished && p.positionMs > 30_000 }?.let { Resume(key, p, it, null) }
    }
    .distinctBy { it.series?.let { s -> "s${s.id}" } ?: it.key }
    .take(15)

/** Der eine große Vorschlag ganz oben. */
private sealed interface Hero {
    val name: String
    data class Continue(val resume: Resume) : Hero { override val name get() = resume.name }
    data class Habit(val channel: LiveChannel) : Hero { override val name get() = channel.name }
    data class Pick(val suggestion: Suggestion) : Hero { override val name get() = suggestion.title.name }
    data object Welcome : Hero { override val name get() = "MeinPlayer" }
}

@Composable
fun HomeScreen(library: Library, nav: NavViewModel, covered: Boolean) {
    val graph = LocalContext.current.graph
    val user by graph.user.data.collectAsStateWithLifecycle()
    val family by graph.user.family.collectAsStateWithLifecycle()
    val resume = remember(library, user.progress, user.hiddenSeries) { resumeList(library, user) }
    val myList = remember(library, user.favorites) {
        user.favorites.mapNotNull { key ->
            val id = key.substringAfter(':').toIntOrNull()
            when {
                key.startsWith("movie:") -> library.movieById[id]?.let(::Title)
                key.startsWith("series:") -> library.seriesById[id]?.let(::Title)
                else -> null
            }
        }
    }
    // Nur beim Öffnen und nach dem Schauen neu rechnen: Nichts soll unter dem Finger wegrutschen.
    val owner = LocalLifecycleOwner.current
    LaunchedEffect(library, covered, owner) {
        // Auch bei der Rückkehr in die App: Am Abend gilt etwas anderes als am Mittag.
        if (!covered) owner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            nav.picks = graph.user.data.value.let { data -> withContext(Dispatchers.Default) { Taste.picks(library, data) } }
        }
    }
    val picks = nav.picks
    fun List<Suggestion>.wanted() = filter { it.title.key !in user.dismissed }
    val suggestions = remember(picks, user.dismissed) { picks?.suggestions?.items.orEmpty().wanted() }
    val similar = remember(picks, user.dismissed) { picks?.suggestions?.similar.orEmpty().wanted() }
    val favorites = remember(library, user.favorites) { user.favorites.mapNotNull { library.channelByKey[it.removePrefix("live:")] } }
    val mine = remember(picks, favorites, user.recentChannels) {
        (picks?.habits.orEmpty() + favorites + user.recentChannels.mapNotNull(library.channelByKey::get)).distinctBy { it.key }.take(10)
    }

    val heroes = remember(picks, suggestions, resume) {
        val fresh = resume.firstOrNull()?.takeIf { !it.progress.finished && System.currentTimeMillis() - it.progress.updatedAt < 72 * 3_600_000L }
        val newcomer = user.progress.isEmpty() && user.favorites.isEmpty() && user.recentChannels.isEmpty()
        if (picks == null && fresh == null) emptyList() else (
            listOfNotNull(Hero.Welcome.takeIf { newcomer }, fresh?.let(Hero::Continue), picks?.habits?.firstOrNull()?.let(Hero::Habit)) +
                // Vorschläge aus beiden Reihen, damit der zweite Tipp nicht immer aus derselben Ecke kommt.
                (suggestions.take(3) + similar.take(2)).map(Hero::Pick)
            ).take(5)
    }
    val hero = heroes.getOrNull(if (heroes.isEmpty()) 0 else nav.heroIndex % heroes.size)
    LaunchedEffect(hero) { nav.glow = hero?.name?.let(::ambienceOf) }

    var options by remember { mutableStateOf<Pair<String, SheetAction>?>(null) }
    fun suggestionOptions(t: Title) { options = t.name to SheetAction(R.drawable.ic_visibility_off, "Nicht mehr vorschlagen") { graph.user.dismiss(t.key) } }

    fun resumeOptions(r: Resume) {
        options = r.name to SheetAction(R.drawable.ic_close, "Aus Weiterschauen entfernen") { if (r.series != null) graph.user.hideSeries(r.series.id) else graph.user.clearProgress(r.key) }
    }

    val state = rememberLazyListState()
    // Kommt oben ein neuer Abschnitt dazu, würde die Liste sonst an der alten Stelle kleben und ihn verstecken.
    val sections = listOf(hero == null, resume.isEmpty(), mine.isEmpty(), suggestions.isEmpty(), myList.isEmpty())
    remember(sections) { if (state.firstVisibleItemIndex == 0 && state.firstVisibleItemScrollOffset == 0) state.requestScrollToItem(0); sections }
    LazyColumn(Modifier.fillMaxSize(), state, contentPadding = screenPadding) {
        if (hero != null) item(key = "hero") {
            HeroCard(hero, library, nav, if (heroes.size > 1) ({ nav.heroIndex++ }) else null) {
                when (hero) { is Hero.Continue -> resumeOptions(hero.resume); is Hero.Pick -> suggestionOptions(hero.suggestion.title); else -> Unit }
            }
        }
        if (family.profiles.size == 1 && !family.introSeen) item(key = "familie") {
            FamilyHint(onLater = { graph.user.introSeen() }) { graph.user.introSeen(); nav.open(Screen.EditProfile(null)) }
        }
        // Das Einzige, was offen ist, steht schon groß darüber.
        if (resume.size > 1 || resume.isNotEmpty() && heroes.none { it is Hero.Continue }) row("Weiterschauen", resume, { it.key }) { r ->
            val subtitle = r.progress.episode?.let { "S${r.progress.season} F$it" + if (r.progress.finished) " gesehen" else "" } ?: r.remaining
            PosterCard(
                r.name, r.movie?.poster ?: r.series?.poster, subtitle, r.progress.fraction.takeIf { !r.progress.finished }, Modifier.width(posterWidth),
                onLongClick = { resumeOptions(r) },
            ) { nav.open(r.screen) }
        }
        if (mine.isNotEmpty()) row("Jetzt auf deinen Sendern", mine, { it.key }, "Alle", { nav.liveCategory = if (favorites.isEmpty()) null else FAVORITES; nav.browse(Tab.LIVE) }) {
            NowCard(it) { graph.player.playLive(it, mine) }
        } else if (library.channels.isNotEmpty()) row("Jetzt im Fernsehen", library.channels.take(12), { it.key }, "Alle Sender", { nav.liveCategory = null; nav.browse(Tab.LIVE) }) {
            NowCard(it) { graph.player.playLive(it, library.channels) }
        }
        if (suggestions.isNotEmpty()) row(if (picks?.suggestions?.personal == true) "Für dich" else "Zum Entdecken", suggestions, { it.title.key }) { s ->
            SuggestionCard(s, nav) { suggestionOptions(s.title) }
        }
        val seed = picks?.suggestions?.seed
        if (seed != null && similar.isNotEmpty()) row("Weil du „${seed.name}“ gesehen hast", similar, { it.title.key }) { s ->
            TitleCard(s.title, s.title.year?.toString(), 1, nav) { suggestionOptions(s.title) }
        }
        if (myList.isNotEmpty()) row("Meine Liste", myList, { it.key }) { TitleCard(it, it.year?.toString(), 1, nav, null) }
        if (library.movies.isNotEmpty()) row("Neue Filme", library.movies.take(20), { it.id }, "Alle", { nav.movieCategory = null; nav.browse(Tab.MOVIES) }) {
            MovieCard(it, user, Modifier.width(posterWidth)) { nav.open(Screen.MovieDetail(it.id)) }
        }
        if (library.series.isNotEmpty()) row("Neue Serien & Folgen", library.series.take(20), { it.id }, "Alle", { nav.seriesCategory = null; nav.browse(Tab.SERIES) }) {
            SeriesCard(it, Modifier.width(posterWidth)) { nav.open(Screen.SeriesDetail(it.id)) }
        }
        item(key = "marke") { Box(Modifier.fillMaxWidth().padding(top = 32.dp), Alignment.Center) { PoweredBy() } }
    }
    options?.let { (title, action) -> ActionSheet(title, listOf(action)) { options = null } }
}

private fun open(title: Title, nav: NavViewModel) = nav.open(title.movie?.let { Screen.MovieDetail(it.id) } ?: Screen.SeriesDetail(title.series!!.id))

@Composable
private fun TitleCard(t: Title, subtitle: String?, lines: Int, nav: NavViewModel, onLongClick: (() -> Unit)?) =
    PosterCard(t.name, t.poster, subtitle, null, Modifier.width(posterWidth), lines, onLongClick) { open(t, nav) }

@Composable
private fun SuggestionCard(s: Suggestion, nav: NavViewModel, onLongClick: () -> Unit) = TitleCard(s.title, s.reason, 2, nav, onLongClick)

@Composable
private fun HeroCard(hero: Hero, library: Library, nav: NavViewModel, onNext: (() -> Unit)?, onOptions: () -> Unit) {
    val graph = LocalContext.current.graph
    val scope = rememberCoroutineScope()
    var busy by remember(hero) { mutableStateOf(false) }
    val now = rememberNow()
    val program = if (hero is Hero.Habit) rememberPrograms(hero.channel).firstOrNull { now in it.start until it.end } else null

    /** Die Folge direkt starten; klappt das ohne Netz nicht, führt der Knopf wenigstens zur Serie. */
    fun continueSeries(r: Resume) {
        if (busy) return
        busy = true
        scope.launch {
            val series = r.series!!
            val all = try { graph.repository.seriesDetails(series.id)?.episodes.orEmpty() } catch (_: XtreamException) { emptyList() }
            busy = false
            val episode = all.firstOrNull { it.id.toString() == r.key.substringAfter(':') }
            if (episode != null) graph.player.playEpisode(Playable.Show(series, episode, all)) else nav.open(r.screen)
        }
    }

    val reason: String; val title: String; val meta: String?; val poster: String?; val action: String; val onAction: () -> Unit
    var onOpen: (() -> Unit)? = null
    var progress: Float? = null
    when (hero) {
        is Hero.Continue -> {
            val r = hero.resume
            reason = "Mach da weiter, wo du warst"; title = r.name; poster = r.movie?.poster ?: r.series?.poster
            meta = listOfNotNull(r.progress.episode?.let { "S${r.progress.season} F$it" }, r.remaining).joinToString("  ·  ")
            progress = r.progress.fraction; action = "Weiterschauen"; onOpen = { nav.open(r.screen) }
            onAction = { r.movie?.let { graph.player.playMovie(it) } ?: continueSeries(r) }
        }
        is Hero.Habit -> {
            reason = "Schaust du oft um diese Zeit"; title = program?.title ?: hero.channel.name; poster = null
            meta = if (program != null) "${hero.channel.name}  ·  bis ${clock(program.end)} Uhr" else null
            progress = program?.progress(now); action = "Einschalten"; onAction = { graph.player.playLive(hero.channel, library.channels) }
        }
        is Hero.Pick -> {
            val t = hero.suggestion.title
            reason = hero.suggestion.reason; title = t.name; poster = t.poster
            meta = listOfNotNull(if (t.movie != null) "Film" else "Serie", t.year?.toString()).joinToString("  ·  ")
            action = "Ansehen"; onAction = { open(t, nav) }; onOpen = onAction
        }
        Hero.Welcome -> {
            reason = "Schön, dass du da bist"; title = "Deine Startseite lernt dich kennen"; poster = null
            meta = "Tippe bei Sendern, Filmen und Serien auf das Herz. Dann passen die Vorschläge bald zu dir."
            action = "Zu den Sendern"; onAction = { nav.liveCategory = null; nav.browse(Tab.LIVE) }
        }
    }

    val fade = remember(hero) { Animatable(0.25f) }
    LaunchedEffect(hero) { fade.animateTo(1f, tween(280)) }
    val shape = RoundedCornerShape(24.dp)
    val outer = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)
    Box((onOpen?.let { outer.pressable(shape, onOptions, "Optionen", it) } ?: outer.clip(shape)).border(1.dp, Hairline, shape).ambience(remember(hero) { ambienceOf(hero.name) }).heightIn(min = 248.dp)) {
        // Ohne Bild füllt ein großer, fast unsichtbarer Anfangsbuchstabe die Fläche.
        if (poster == null) Text(
            title.take(1), Modifier.align(Alignment.TopEnd).padding(end = 20.dp).graphicsLayer { alpha = 0.06f * fade.value }.clearAndSetSemantics { }, color = Color.White,
            style = MaterialTheme.typography.displayLarge.copy(fontSize = MaterialTheme.typography.displayLarge.fontSize * 3.2f, lineHeight = MaterialTheme.typography.displayLarge.lineHeight * 3.2f), fontWeight = FontWeight.Black,
        )
        Column(Modifier.graphicsLayer { alpha = fade.value }.padding(20.dp).heightIn(min = 208.dp), verticalArrangement = Arrangement.SpaceBetween) {
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(reason, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                    Text(title, style = MaterialTheme.typography.headlineMedium, color = Color.White, maxLines = 3, overflow = TextOverflow.Ellipsis)
                    if (!meta.isNullOrEmpty()) Text(meta, style = MaterialTheme.typography.bodyMedium, color = Color.White.copy(alpha = 0.8f))
                }
                if (poster != null) Artwork(poster, title, Modifier.width(108.dp).aspectRatio(2f / 3f).clip(cardShape).border(1.dp, Hairline, cardShape))
            }
            Column {
                Spacer(Modifier.height(16.dp))
                progress?.let { Bar(it, Modifier.padding(bottom = 14.dp).clip(CircleShape), Color.White.copy(alpha = 0.2f)) }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Button(onAction, Modifier.weight(1f).height(52.dp)) {
                        if (busy) CircularProgressIndicator(Modifier.size(22.dp), MaterialTheme.colorScheme.onPrimary, 2.dp)
                        else {
                            // Bei sehr großer Schrift zählt das Wort mehr als das Symbol.
                            if (LocalDensity.current.fontScale < 1.3f) { AppIcon(R.drawable.ic_play, null, Modifier.size(22.dp)); Spacer(Modifier.width(8.dp)) }
                            Text(action, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    if (onNext != null) FilledTonalIconButton(
                        onNext, Modifier.size(52.dp), colors = IconButtonDefaults.filledTonalIconButtonColors(Color.White.copy(alpha = 0.14f), Color.White),
                    ) { AppIcon(R.drawable.ic_refresh, "Anderer Vorschlag") }
                }
            }
        }
    }
}

/** Was läuft hier gerade? Der Sendername führt, denn ein Programm liefert nicht jeder Anbieter. */
@Composable
private fun NowCard(channel: LiveChannel, onClick: () -> Unit) {
    val now = rememberNow()
    val current = rememberPrograms(channel).firstOrNull { now in it.start until it.end }
    var logo by remember(channel.logo) { mutableStateOf(false) }
    Column(Modifier.width(224.dp).heightIn(min = 132.dp).pressable(cardShape, onClick = onClick).border(1.dp, Hairline, cardShape).ambience(remember(channel.name) { ambienceOf(channel.name) }).padding(14.dp), Arrangement.SpaceBetween) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            // Immer in voller Größe laden, aber erst Platz beanspruchen, wenn es das Logo wirklich gibt.
            if (channel.logo != null) Box(Modifier.layout { image, _ ->
                val p = image.measure(Constraints.fixed(44.dp.roundToPx(), 28.dp.roundToPx()))
                if (logo) layout(p.width + 10.dp.roundToPx(), p.height) { p.place(0, 0) } else layout(0, 0) { p.place(0, 0) }
            }) {
                coil3.compose.AsyncImage(channel.logo, null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit, onSuccess = { logo = true }, onError = { logo = false })
            }
            Text(channel.name, Modifier.weight(1f), style = if (current != null) MaterialTheme.typography.labelLarge else MaterialTheme.typography.titleLarge, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (current != null) Column {
            Text(current.title, style = MaterialTheme.typography.titleMedium, color = Color.White, maxLines = 2, minLines = 2, overflow = TextOverflow.Ellipsis)
            Text("noch ${minutes((current.end - now).toInt().coerceAtLeast(60))}", Modifier.padding(top = 2.dp, bottom = 8.dp), style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = 0.75f))
            Bar(current.progress(now), Modifier.clip(CircleShape), Color.White.copy(alpha = 0.2f))
        }
    }
}

@Composable
private fun FamilyHint(onLater: () -> Unit, onCreate: () -> Unit) {
    val shape = RoundedCornerShape(20.dp)
    Column(Modifier.padding(16.dp, 12.dp, 16.dp, 0.dp).fillMaxWidth().clip(shape).border(1.dp, Hairline, shape).padding(start = 20.dp, end = 12.dp, top = 16.dp, bottom = 8.dp)) {
        Text("Für die ganze Familie", style = MaterialTheme.typography.titleMedium)
        Text(
            "Eigene Vorschläge für deinen Partner oder deine Partnerin, ein sicherer Bereich für die Kinder.", Modifier.padding(top = 4.dp),
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(Modifier.align(Alignment.End)) {
            TextButton(onLater) { Text("Später") }
            TextButton(onCreate) { Text("Profil anlegen") }
        }
    }
}
