package app.meinplayer.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import app.meinplayer.core.LiveChannel
import app.meinplayer.core.Movie
import app.meinplayer.core.Series
import app.meinplayer.core.Suggestion
import app.meinplayer.core.Title
import app.meinplayer.core.XtreamException
import app.meinplayer.data.HomePicks
import app.meinplayer.data.Library
import app.meinplayer.data.Progress
import app.meinplayer.data.Repository
import app.meinplayer.data.Taste
import app.meinplayer.data.UserData
import app.meinplayer.graph
import app.meinplayer.playback.Playable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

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

/** Die angefangene Folge samt ihrer Serie, nach einer fertigen die nächste; null, wenn es keine gibt oder sie sich ohne Netz nicht finden lässt. */
internal suspend fun Repository.showOf(r: Resume): Playable.Show? {
    val series = r.series ?: return null
    val all = try { seriesDetails(series.id)?.episodes.orEmpty() } catch (_: XtreamException) { emptyList() }
    val at = all.indexOfFirst { it.id.toString() == r.key.substringAfter(':') }.takeIf { it >= 0 } ?: return null
    return all.getOrNull(if (r.progress.finished) at + 1 else at)?.let { Playable.Show(series, it, all) }
}

/** Was auf der Startseite steht, egal ob auf dem Handy oder am Fernseher. */
internal data class HomeContent(
    val picks: HomePicks?, val resume: List<Resume>, val mine: List<LiveChannel>, val suggestions: List<Suggestion>, val similar: List<Suggestion>,
    val favorites: List<LiveChannel>, val myList: List<Title>,
)

@Composable
internal fun rememberHome(library: Library, nav: NavViewModel, covered: Boolean): HomeContent {
    val graph = LocalContext.current.graph
    val user by graph.user.data.collectAsStateWithLifecycle()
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
    return HomeContent(picks, resume, mine, suggestions, similar, favorites, myList)
}
