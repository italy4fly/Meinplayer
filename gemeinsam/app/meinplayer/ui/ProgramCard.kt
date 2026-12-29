package app.meinplayer.ui

import app.meinplayer.appGraph
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.meinplayer.R
import app.meinplayer.core.LiveChannel
import app.meinplayer.core.Program

/**
 * Ein Sender in der Programmübersicht: was läuft, worum es geht, was danach kommt. Antippen schaltet ein.
 * @param beside sein ganzes Programm steht gerade daneben
 * @param evening statt des laufenden das Programm um diese Zeit. Läuft es noch nicht, gibt es nichts einzuschalten; Antippen zeigt dann das ganze Programm.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ProgramCard(channel: LiveChannel, number: Int?, favorite: Boolean, playing: Boolean, evening: Long?, onFavorite: () -> Unit, onGuide: () -> Unit, beside: Boolean = false, onPlay: () -> Unit) {
    val repository = appGraph().repository
    val programs = if (evening != null) rememberEvening(channel, evening) else rememberKnownPrograms(channel)
    val now = rememberNow()
    val current = if (evening != null) programs?.firstOrNull() else programs?.firstOrNull { now in it.start until it.end }
    val next = if (evening != null) programs?.getOrNull(1) else programs?.firstOrNull { it.start > now }
    val live = evening == null || if (current != null) now in current.start until current.end else now >= evening
    val quiet = MaterialTheme.colorScheme.onSurfaceVariant
    Surface(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 5.dp).clip(RoundedCornerShape(18.dp))
            .combinedClickable(null, TouchIndication(true), onClickLabel = if (live) "Einschalten" else "Ganzes Programm", onClick = if (live) onPlay else onGuide, onLongClick = onGuide, onLongClickLabel = "Ganzes Programm"),
        shape = RoundedCornerShape(18.dp), color = if (beside) GlassStrong else Glass,
        border = BorderStroke(if (playing) 2.dp else 1.dp, if (playing) MaterialTheme.colorScheme.primary else Hairline),
    ) {
        Column(Modifier.padding(start = 14.dp, end = 14.dp, top = 6.dp, bottom = 10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                ChannelLogo(channel, Modifier.size(56.dp, 36.dp))
                if (number != null) Text("$number", Modifier.padding(start = 12.dp), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                Text(channel.name, Modifier.weight(1f).padding(start = if (number != null) 8.dp else 12.dp), style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                // Bei großer Schrift braucht der Name den Platz; der Rahmen zeigt es schon.
                if (playing && LocalDensity.current.fontScale < 1.2f) LiveBadge()
                ActionIcon(
                    if (channel.archive != null) R.drawable.ic_replay else R.drawable.ic_schedule,
                    if (channel.archive != null) "Programm und Rückblick" else "Programm", tint = quiet, onClick = onGuide,
                )
                FavoriteButton(favorite, onFavorite)
            }
            Row(Modifier.padding(top = 4.dp).heightIn(min = 48.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    when {
                        // Solange es lädt, steht alles schon leer da: Sonst rutschte einem die Liste unter dem Finger weg.
                        programs == null -> {
                            Text("", style = MaterialTheme.typography.titleLarge)
                            Text("", Modifier.padding(top = 2.dp), style = MaterialTheme.typography.labelLarge)
                        }
                        current != null -> {
                            Text(current.title, style = MaterialTheme.typography.titleLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Text("${clock(current.start)} – ${clock(current.end)}  ·  ${if (live) "noch ${length(current.end - now)}" else if (current.end <= now) "vorbei" else length(current.end - current.start)}", Modifier.padding(top = 2.dp), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                        }
                        next != null -> Text("Ab ${clock(next.start)}: ${next.title}", style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        else -> Text(when {
                            if (evening != null) repository.eveningFailed(channel, evening) else repository.programsFailed(channel) -> "Das Programm ist gerade nicht abrufbar."
                            evening != null -> "Für ${clock(evening)} gibt es noch keine Programmangaben."
                            else -> "Für diesen Sender gibt es keine Programmangaben."
                        }, style = MaterialTheme.typography.bodyMedium, color = quiet)
                    }
                }
                if (live) FilledIconButton(onPlay, Modifier.size(48.dp)) { AppIcon(R.drawable.ic_play, "${channel.name} einschalten") }
            }
            if (current != null || programs == null) {
                Bar(current?.progress(now) ?: 0f, Modifier.padding(top = 10.dp).alpha(if (live) 1f else 0f).clip(CircleShape), MaterialTheme.colorScheme.surfaceContainerHighest)
                Details(current?.description?.trim()?.takeIf { it != current.title }.orEmpty(), current?.start, next, onGuide)
            }
        }
    }
}

internal fun length(secs: Long): String {
    val min = ((secs + 59) / 60).coerceAtLeast(1)
    return if (min < 60) "$min Min." else "${min / 60} Std." + if (min % 60 > 0) " ${min % 60} Min." else ""
}

/** Immer gleich hoch, egal wie viel dasteht. Drei Zeilen genügen meistens; der Rest klappt auf. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Details(text: String, start: Long?, next: Program?, onGuide: () -> Unit) {
    var open by remember(text, start) { mutableStateOf(false) }
    var long by remember(text, start) { mutableStateOf(false) }
    val quiet = MaterialTheme.colorScheme.onSurfaceVariant
    Column(if (long) Modifier.combinedClickable(null, TouchIndication(true), onClickLabel = if (open) "Weniger anzeigen" else "Ganz lesen", onLongClick = onGuide, onLongClickLabel = "Ganzes Programm") { open = !open } else Modifier) {
        Text(
            text, Modifier.padding(top = 10.dp), style = MaterialTheme.typography.bodyMedium, minLines = 3, maxLines = if (open) Int.MAX_VALUE else 3, overflow = TextOverflow.Ellipsis,
            onTextLayout = { if (it.hasVisualOverflow) long = true },
        )
        Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
            Text(if (next != null) "Danach ${clock(next.start)}" else "", style = MaterialTheme.typography.labelLarge, color = quiet)
            Text(next?.title.orEmpty(), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (long) Text(if (open) "Weniger" else "Mehr", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
        }
    }
}
