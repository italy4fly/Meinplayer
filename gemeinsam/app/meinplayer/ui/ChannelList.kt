package app.meinplayer.ui

import app.meinplayer.R
import app.meinplayer.appGraph
import app.meinplayer.core.LiveChannel
import app.meinplayer.data.Keys
import app.meinplayer.data.UserData
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp

// Die Senderliste auf dem Fold: viele Sender auf einen Blick, das Ausführliche steht daneben.

/** Merkt sich je Profil, dass der Hinweis zum Antippen gesehen ist. */
internal const val LIST_HINT = "tipp:senderliste"

/** Zeilenhöhen im Verhältnis zur Schrift. */
private const val SMALL_LINE = 1.33f
private const val STRONG_LINE = 1.38f

/** @param beside der Sender, dessen Programm rechts offen ist; null = nur eine Spalte, dann schaltet auch ein Tipp auf die Zeile ein */
@Composable
internal fun ChannelList(channels: List<LiveChannel>, state: LazyListState, evening: Long?, running: String?, beside: String?, user: UserData, nav: NavViewModel) {
    val graph = appGraph()
    val paired = beside != null
    val hint = paired && LIST_HINT !in user.dismissed
    fun learned() { if (hint) graph.user.dismiss(LIST_HINT) }
    CompositionLocalProvider(LocalNow provides rememberUpdatedState(rememberNow())) {
        LazyColumn(Modifier.fillMaxSize(), state, contentPadding = PaddingValues(top = 4.dp, bottom = 24.dp + LocalBelow.current)) {
            // Der Platz bleibt immer in der Liste: Verschwindet der Hinweis, rückt sie sanft nach, statt zu springen.
            item(key = LIST_HINT, contentType = "tipp") { AnimatedVisibility(hint) { ListHint { learned() } } }
            items(channels, key = { it.key }, contentType = { "sender" }) { c ->
                ChannelLine(
                    c, evening, playing = running == Keys.live(c.key), favorite = Keys.live(c.key) in user.favorites, selected = if (paired) beside == c.key else null,
                    onGuide = { learned(); nav.open(Screen.Guide(c.key)) },
                ) {
                    learned()
                    // Ist rechts schon etwas offen, soll dort nach dem Player auch der Sender stehen, den man eingeschaltet hat.
                    if (paired && nav.stack.isNotEmpty()) nav.open(Screen.Guide(c.key))
                    graph.player.playLive(c, channels)
                }
            }
        }
    }
}

@Composable
private fun ListHint(onClose: () -> Unit) = Row(
    Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 6.dp, bottom = 4.dp).background(MaterialTheme.colorScheme.surfaceContainerHigh, RoundedCornerShape(14.dp)).padding(start = 14.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    Text("Antippen zeigt das Programm. Das Dreieck schaltet ein.", Modifier.weight(1f).padding(vertical = 10.dp), style = MaterialTheme.typography.bodyMedium)
    ActionIcon(R.drawable.ic_close, "Hinweis schliessen", tint = MaterialTheme.colorScheme.onSurfaceVariant, onClick = onClose)
}

/**
 * Ein Sender in einer Zeile. Der Text hat immer gleich viel Platz, auch leer: So ist die Höhe schon richtig, bevor das Programm da ist.
 * @param selected steht sein Programm rechts daneben? null = es gibt kein Rechts, dann schaltet ein Tipp auf die Zeile ein
 * @param evening statt des laufenden das Programm um diese Zeit
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun ChannelLine(channel: LiveChannel, evening: Long?, playing: Boolean, favorite: Boolean, selected: Boolean?, onGuide: () -> Unit, onPlay: () -> Unit) {
    CountRebuild("Senderzeile")
    val repository = appGraph().repository
    val programs = if (evening != null) rememberEvening(channel, evening) else rememberKnownPrograms(channel)
    val now = rememberNow()
    val current = if (evening != null) programs?.firstOrNull() else programs?.firstOrNull { now in it.start until it.end }
    val next = if (evening != null) programs?.getOrNull(1) else programs?.firstOrNull { it.start > now }
    val live = evening == null || if (current != null) now in current.start until current.end else now >= evening
    // Läuft die Sendung noch nicht, will man mit einer Spalte wissen, worum es geht, und nicht den Sender von jetzt.
    val shows = selected != null || !live
    val quiet = MaterialTheme.colorScheme.onSurfaceVariant
    val small = MaterialTheme.typography.labelMedium.copy(lineHeight = SMALL_LINE.em, letterSpacing = 0.1.sp)
    val strong = MaterialTheme.typography.titleMedium.copy(lineHeight = STRONG_LINE.em, letterSpacing = 0.sp)
    val density = LocalDensity.current
    val lines = if (density.fontScale >= 1.3f) 2 else 1
    // Die Zeilenhöhe hängt an der Schrift: Android vergrössert kleine Schrift stärker als grosse, feste Werte passten dann nicht mehr.
    val height = with(density) { small.fontSize.toDp() * SMALL_LINE * 3 + strong.fontSize.toDp() * STRONG_LINE * lines } + 2.dp
    val missing = programs != null && current == null && next == null
    val shape = RoundedCornerShape(16.dp)
    Row(
        Modifier.fillMaxWidth().padding(start = 8.dp, end = 4.dp, top = 2.dp, bottom = 2.dp).clip(shape).then(if (selected == true) Modifier.background(GlassStrong) else Modifier)
            .combinedClickable(
                null, TouchIndication(selected == null), onClick = if (shows) onGuide else onPlay, onClickLabel = if (shows) "Programm zeigen" else "Einschalten",
                onLongClick = onGuide.takeIf { selected == null }, onLongClickLabel = "Programm zeigen".takeIf { selected == null },
            ).semantics { if (selected != null) this.selected = selected }
            .padding(start = 8.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Fehlt das Logo, steht der Name darin noch einmal: Der wächst nicht mit der Schrift und wird nicht zweimal vorgelesen.
        CompositionLocalProvider(LocalDensity provides Density(density.density, 1f)) { ChannelLogo(channel, Modifier.size(56.dp, 42.dp).clearAndSetSemantics { }) }
        Column(Modifier.weight(1f).height(height).padding(start = 12.dp, end = 6.dp), Arrangement.Center) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                // Ohne Programm ist der Sender selbst das Wichtigste in der Zeile.
                Text(channel.name, Modifier.weight(1f, fill = false), style = if (missing) strong else small, color = if (missing) MaterialTheme.colorScheme.onSurface else quiet, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (favorite) AppIcon(R.drawable.ic_favorite, "Favorit", Modifier.padding(start = 6.dp).size(11.dp), quiet)
                if (playing) Row(Modifier.padding(start = 8.dp).semantics(mergeDescendants = true) { contentDescription = "Läuft gerade bei dir" }, verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(6.dp).background(LiveRed, CircleShape))
                    Text("LIVE", Modifier.padding(start = 4.dp), style = small, color = LiveRed, fontWeight = FontWeight.Bold, maxLines = 1)
                }
            }
            Text(
                current?.title ?: next?.title ?: if (!missing) "" else when {
                    if (evening != null) repository.eveningFailed(channel, evening) else repository.programsFailed(channel) -> "Programm nicht abrufbar"
                    else -> "Keine Programmangaben"
                }, style = if (missing) small.copy(fontWeight = FontWeight.Normal) else strong,
                color = if (missing) quiet else MaterialTheme.colorScheme.onSurface, minLines = if (programs == null) lines else 1, maxLines = lines, overflow = TextOverflow.Ellipsis,
            )
            if (!missing) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (current != null && live) Bar(current.progress(now), Modifier.weight(1f).height(3.dp).clip(CircleShape), MaterialTheme.colorScheme.surfaceContainerHighest)
                Text(
                    when {
                        current != null && live -> "noch ${short(current.end - now)}"
                        current != null -> "${clock(current.start)} – ${clock(current.end)}" + if (current.end <= now) " · vorbei" else ""
                        next != null -> "Ab ${clock(next.start)}"
                        else -> ""
                    }, style = small, color = quiet, maxLines = 1,
                )
            }
            if (!missing) Text(if (current != null && next != null) "Danach ${clock(next.start)} ${next.title}" else "", style = small, color = quiet, fontWeight = FontWeight.Normal, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        // Mit nur einer Spalte muss man sehen, wo es zum Programm geht; aufgeklappt genügt ein Tipp auf die Zeile.
        if (selected == null) ActionIcon(R.drawable.ic_schedule, "Programm von ${channel.name}", tint = quiet, onClick = onGuide)
        FilledTonalIconButton(onPlay, Modifier.size(48.dp).border(1.dp, Hairline, CircleShape), IconButtonDefaults.filledTonalIconButtonColors(GlassStrong, Color.White)) {
            AppIcon(R.drawable.ic_play, "${channel.name} einschalten", Modifier.size(26.dp))
        }
    }
}

/** „85 Min.“ statt „1 Std. 25 Min.“: Sonst bliebe bei grosser Schrift vom Balken daneben nichts übrig. */
internal fun short(secs: Long): String {
    val min = ((secs + 59) / 60).coerceAtLeast(1)
    return if (min < 120) "$min Min." else "${(min + 30) / 60} Std."
}

/** Geht es seitlich noch weiter, läuft die Reihe weich aus, statt mitten im Wort abgeschnitten zu sein. */
internal fun Modifier.softEnds(state: ScrollableState): Modifier = graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.drawWithContent {
    drawContent()
    val fade = 36.dp.toPx()
    if (state.canScrollBackward) drawRect(Brush.horizontalGradient(listOf(Color.Transparent, Color.Black), 0f, fade), size = Size(fade, size.height), blendMode = BlendMode.DstIn)
    if (state.canScrollForward) drawRect(Brush.horizontalGradient(listOf(Color.Black, Color.Transparent), size.width - fade, size.width), Offset(size.width - fade, 0f), Size(fade, size.height), blendMode = BlendMode.DstIn)
}
