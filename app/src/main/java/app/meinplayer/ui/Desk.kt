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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.meinplayer.R
import app.meinplayer.core.MovieDetails
import app.meinplayer.data.Keys
import app.meinplayer.graph
import app.meinplayer.playback.PlayState
import app.meinplayer.playback.Playable
import app.meinplayer.playback.PlaybackController

/**
 * Die Fläche unter dem Bild auf dem faltbaren Handy. Ein Film ist breit, der aufgeklappte Bildschirm fast quadratisch:
 * Statt schwarzer Balken stehen hier Sender, Folgen und Programm.
 * @param table aufgestellt wie ein Laptop: Dann liegen hier auch alle Knöpfe, und das Bild oben bleibt frei
 * @param dim eine Weile nicht berührt; aufgestellt soll die untere Hälfte dann nicht blenden
 */
@Composable
internal fun Desk(
    state: PlayState, controller: PlaybackController, posture: Posture, dim: Boolean, modifier: Modifier,
    onTouch: () -> Unit, onDrag: (Boolean) -> Unit, onSheet: (Sheet) -> Unit, onAspect: () -> Unit,
) {
    CountRebuild("Player")
    val item = state.item ?: return
    val table = posture.table != null
    val alpha by animateFloatAsState(if (table && dim) 0.4f else 1f, tween(if (dim) 900 else 150), label = "Abdunkeln")
    Row(
        modifier.background(if (table) Color.Black else MaterialTheme.colorScheme.background).graphicsLayer { this.alpha = alpha }
            // Schon der erste Griff macht wieder hell, wirkt aber trotzdem auf das, was darunter liegt.
            .pointerInput(Unit) { awaitEachGesture { awaitFirstDown(false, PointerEventPass.Initial); onTouch() } }
            // Oben schliesst das Bild an, dort ist keine Kamera im Weg.
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom)),
    ) {
        val list = item is Playable.Live && item.siblings.size > 1 || item is Playable.Show
        if (table) {
            Box(Modifier.weight(1f).fillMaxHeight(), Alignment.Center) { TableControls(state, controller, onTouch, onDrag, onSheet, onAspect) }
            if (list) Box(Modifier.weight(1f).fillMaxHeight()) { Companions(item, controller) }
        } else {
            val seam = posture.seam ?: (posture.size.width / 2)
            if (list) Box(if (posture.wide) Modifier.width(seam) else Modifier.weight(1f)) { Companions(item, controller) }
            if (posture.wide || !list) Box(Modifier.weight(1f).fillMaxHeight()) { About(item) }
        }
    }
}

/** Wozwischen man umschalten kann: die anderen Sender oder die anderen Folgen. */
@Composable
private fun Companions(item: Playable, controller: PlaybackController) {
    val graph = LocalContext.current.graph
    val user by graph.user.data.collectAsStateWithLifecycle()
    if (item is Playable.Live) ChannelList(item, controller) {}
    else if (item is Playable.Show) {
        val state = rememberLazyListState((item.episodes.indexOfFirst { it.id == item.episode.id } - 1).coerceAtLeast(0))
        Follow(state, item.episode.id, item.episodes.indexOfFirst { it.id == item.episode.id })
        LazyColumn(Modifier.fillMaxSize(), state, contentPadding = PaddingValues(vertical = 8.dp)) {
            items(item.episodes, key = { it.id }) { e ->
                EpisodeRow(e, item.series.poster, user.progress[Keys.episode(e.id)], playing = e.id == item.episode.id) {
                    if (e.id != item.episode.id) controller.playEpisode(item.copy(episode = e))
                }
            }
        }
    }
}

/** Was läuft, worum es geht und was danach kommt. */
@Composable
private fun About(item: Playable) = Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp, 12.dp), Arrangement.spacedBy(8.dp)) {
    val quiet = MaterialTheme.colorScheme.onSurfaceVariant
    if (item is Playable.Live) {
        val now = rememberNow()
        val programs = rememberPrograms(item.channel).filter { it.end > now }
        val current = programs.firstOrNull { it.start <= now }
        Text(item.title, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
        if (programs.isEmpty()) Text("Für diesen Sender gibt es keine Programmangaben.", color = quiet)
        if (current != null) {
            Text(current.title, style = MaterialTheme.typography.titleLarge)
            Text("${clock(current.start)} – ${clock(current.end)}", style = MaterialTheme.typography.labelLarge, color = quiet)
            current.description?.trim()?.takeIf { it.isNotEmpty() && it != current.title }?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
        }
        val later = programs.filter { it.start > now }
        if (later.isNotEmpty()) Text("Danach", Modifier.padding(top = 8.dp), style = MaterialTheme.typography.titleMedium)
        later.take(8).forEach { p ->
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(clock(p.start), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                Text(p.title, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
        return@Column
    }
    Text(item.title, style = MaterialTheme.typography.titleLarge)
    item.subtitle?.let { Text(it, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary) }
    val graph = LocalContext.current.graph
    val text = when (item) {
        is Playable.Film -> (load(item.movie.id, 0) { graph.repository.movieDetails(item.movie.id) } as? Loaded.Ready<MovieDetails>)?.value?.let { d -> listOfNotNull(d.plot, d.cast?.takeIf { it.isNotBlank() }?.let { "Mit $it" }).joinToString("\n\n") }
        is Playable.Show -> item.episode.plot ?: item.series.plot
        is Playable.CatchUp -> item.program.description
        else -> null
    }
    if (!text.isNullOrBlank()) Text(text, style = MaterialTheme.typography.bodyMedium)
}

/** Die Bedienung als Pult: Nichts davon liegt über dem Bild, und alles bleibt stehen. */
@Composable
private fun TableControls(state: PlayState, controller: PlaybackController, onTouch: () -> Unit, onDrag: (Boolean) -> Unit, onSheet: (Sheet) -> Unit, onAspect: () -> Unit) {
    val item = state.item ?: return
    val live = item as? Playable.Live
    Column(Modifier.widthIn(max = 600.dp).fillMaxWidth().verticalScroll(rememberScrollState()).padding(12.dp, 4.dp), Arrangement.spacedBy(8.dp), Alignment.CenterHorizontally) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            ActionIcon(R.drawable.ic_back, "Schließen") { controller.collapse() }
            Column(Modifier.weight(1f).padding(horizontal = 4.dp)) {
                Text(item.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                (item.subtitle ?: live?.variant?.label)?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis) }
            }
            CastButton()
        }
        SoundHint(controller)
        if (live != null) NowNext(live) else SeekBar(state, controller, onDrag, onTouch)
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) { Transport(state, controller, onTouch) }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ActionIcon(R.drawable.ic_audio, "Ton und Untertitel") { onSheet(Sheet.TRACKS) }
            if (live != null && live.channel.variants.size > 1) ActionIcon(R.drawable.ic_quality, "Qualität") { onSheet(Sheet.QUALITY) }
            ActionIcon(R.drawable.ic_aspect, "Bildformat") { onAspect() }
            ActionIcon(R.drawable.ic_timer, "Schlummer-Timer") { onSheet(Sheet.SLEEP) }
        }
    }
}
