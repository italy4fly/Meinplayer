package app.meinplayer.ui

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
import androidx.compose.material3.FilledIconButton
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.meinplayer.R
import app.meinplayer.core.LiveChannel

/** Ein Sender in der Programmübersicht: was läuft, worum es geht, was danach kommt. Antippen schaltet ein. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ProgramCard(channel: LiveChannel, number: Int?, favorite: Boolean, playing: Boolean, onFavorite: () -> Unit, onGuide: () -> Unit, onPlay: () -> Unit) {
    val programs = rememberKnownPrograms(channel)
    val now = rememberNow()
    val current = programs?.firstOrNull { now in it.start until it.end }
    val next = programs?.firstOrNull { it.start > now }
    val quiet = MaterialTheme.colorScheme.onSurfaceVariant
    Surface(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 5.dp).clip(RoundedCornerShape(18.dp))
            .combinedClickable(onClickLabel = "Einschalten", onClick = onPlay, onLongClick = onGuide, onLongClickLabel = "Ganzes Programm"),
        shape = RoundedCornerShape(18.dp), color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(if (playing) 2.dp else 1.dp, if (playing) MaterialTheme.colorScheme.primary else Hairline),
    ) {
        // Solange das Programm lädt, ist der Platz schon reserviert: Sonst rutschte einem die Liste unter dem Finger weg.
        Column(Modifier.heightIn(min = if (programs == null) 196.dp else 0.dp).padding(start = 14.dp, end = 14.dp, top = 6.dp, bottom = 14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                ChannelLogo(channel, Modifier.size(56.dp, 36.dp))
                if (number != null) Text("$number", Modifier.padding(start = 12.dp), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                Text(channel.name, Modifier.weight(1f).padding(start = if (number != null) 8.dp else 12.dp), style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (playing) LiveBadge()
                ActionIcon(
                    if (channel.archive != null) R.drawable.ic_replay else R.drawable.ic_schedule,
                    if (channel.archive != null) "Programm und Rückblick" else "Programm", tint = quiet, onClick = onGuide,
                )
                FavoriteButton(favorite, onFavorite)
            }
            Row(Modifier.padding(top = 4.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    when {
                        current != null -> {
                            Text(current.title, style = MaterialTheme.typography.titleLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Text("${clock(current.start)} – ${clock(current.end)}  ·  noch ${remaining(current.end - now)}", Modifier.padding(top = 2.dp), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                        }
                        next != null -> Text("Ab ${clock(next.start)}: ${next.title}", style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        programs != null -> Text("Für diesen Sender gibt es keine Programmangaben.", style = MaterialTheme.typography.bodyMedium, color = quiet)
                    }
                }
                FilledIconButton(onPlay, Modifier.size(48.dp)) { AppIcon(R.drawable.ic_play, "${channel.name} einschalten") }
            }
            if (current != null) {
                Bar(current.progress(now), Modifier.padding(top = 10.dp).clip(CircleShape), MaterialTheme.colorScheme.surfaceContainerHighest)
                val text = current.description.trim()
                if (text.isNotEmpty() && text != current.title) Description(text, current.start, onGuide)
                if (next != null) Row(Modifier.padding(top = 10.dp), Arrangement.spacedBy(8.dp)) {
                    Text("Danach ${clock(next.start)}", style = MaterialTheme.typography.labelLarge, color = quiet)
                    Text(next.title, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

private fun remaining(secs: Long): String {
    val min = ((secs + 59) / 60).coerceAtLeast(1)
    return if (min < 60) "$min Min." else "${min / 60} Std." + if (min % 60 > 0) " ${min % 60} Min." else ""
}

/** Drei Zeilen genügen meistens; der Rest klappt auf. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Description(text: String, start: Long, onGuide: () -> Unit) {
    var open by remember(text, start) { mutableStateOf(false) }
    var long by remember(text, start) { mutableStateOf(false) }
    Column(if (long) Modifier.combinedClickable(onClickLabel = if (open) "Weniger anzeigen" else "Ganz lesen", onLongClick = onGuide, onLongClickLabel = "Ganzes Programm") { open = !open } else Modifier) {
        Text(
            text, Modifier.padding(top = 10.dp), style = MaterialTheme.typography.bodyMedium, maxLines = if (open) Int.MAX_VALUE else 3, overflow = TextOverflow.Ellipsis,
            onTextLayout = { if (it.hasVisualOverflow) long = true },
        )
        if (long) Text(if (open) "Weniger" else "Mehr", Modifier.padding(vertical = 4.dp), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
    }
}
