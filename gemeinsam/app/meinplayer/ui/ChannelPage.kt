package app.meinplayer.ui

import app.meinplayer.R
import app.meinplayer.ReminderBell
import app.meinplayer.appGraph
import app.meinplayer.core.LiveChannel
import app.meinplayer.core.Names
import app.meinplayer.core.PrimeTime
import app.meinplayer.core.Program
import app.meinplayer.data.Keys
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/**
 * Ein Sender auf dem Fold: oben fest der Knopf zum Einschalten, darunter was läuft und worum es geht, dann alles Weitere.
 * @param evening statt des Laufenden steht die Sendung um diese Zeit gross oben
 * @param picked Beginn einer Sendung aus der Suche oder den Erinnerungen: Dann geht es hier zuerst um sie
 * @param onKeep vor dem Antippen des Herzens: Fällt der Sender dadurch aus der Liste daneben, soll er hier trotzdem stehen bleiben
 */
@Composable
internal fun ChannelPage(channel: LiveChannel, siblings: List<LiveChannel>, evening: Long?, picked: Long? = null, onKeep: () -> Unit = {}) {
    val graph = appGraph()
    val user by graph.user.data.whileSeen()
    var retry by remember { mutableIntStateOf(0) }
    val loaded = load(channel.key, retry) { graph.repository.guide(channel) }
    val known = rememberKnownPrograms(channel)
    val now = rememberNow()
    // Das Laufende kennt die Liste daneben meistens schon: Es steht sofort da, während das ganze Programm noch lädt.
    val all = (loaded as? Loaded.Ready)?.value
    val running = all?.firstOrNull { now in it.start until it.end } ?: known?.firstOrNull { now in it.start until it.end }
    val tonight = if (evening != null) rememberEvening(channel, evening) else null
    // Quellen runden verschieden: Eine Minute nach dem Beginn läuft sie in jeder.
    val there = if (picked != null) all?.firstOrNull { picked + 60 in it.start until it.end } else null
    // Nennt der Anbieter um diese Zeit etwas anderes als die Suche, gilt, was angetippt wurde.
    val own by produceState<Program?>(null, channel.key, picked) { value = if (picked == null) null else graph.repository.programGuide.programs(channel).firstOrNull { it.start == picked && it.end > now } }
    val wanted = own?.takeIf { o -> there == null || Names.key(there.title).let { t -> Names.key(o.title).let { !t.startsWith(it) && !it.startsWith(t) } } } ?: there
    val current = if (picked != null) wanted ?: running.takeIf { all != null } else if (evening == null) running else all?.let { PrimeTime.pick(it, evening).firstOrNull() } ?: tonight?.firstOrNull()
    val after = current?.start ?: now
    val archive = channel.archive
    var back by rememberSaveable { mutableStateOf(false) }
    val entries = remember(all, back, now / 60, after) {
        val from = now - (archive?.archiveDays ?: 0) * 86_400L
        val list = all.orEmpty().distinctBy { it.start }
        // Beim Rückblick steht das Neueste oben: Meistens sucht man, was man gerade verpasst hat.
        val shown = if (back) list.filter { it.end <= now && it.start >= from && it.serverStart != null }.asReversed() else list.filter { it.end > now && it.start > after }
        shown.groupBy { day(it.start) }.flatMap { (day, p) -> listOf<Any>(day) + p }
    }
    var open by rememberSaveable { mutableStateOf<Long?>(null) }
    val state = rememberLazyListState()
    var from by rememberSaveable { mutableStateOf(evening) }
    LaunchedEffect(evening) {
        // Wechselt die Liste daneben zwischen „Jetzt“ und 20:15, steht auch hier wieder oben, worum es geht.
        if (from != evening) { open = null; back = false; state.scrollToItem(0) }
        from = evening
    }

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            ChannelLogo(channel, Modifier.size(width = 76.dp, height = 50.dp))
            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                Text(channel.name, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                MetaLine(channel.variants.map { it.quality.label }.distinct().joinToString(", "))
            }
            FavoriteButton(Keys.live(channel.key) in user.favorites) { onKeep(); graph.user.toggleFavorite(Keys.live(channel.key)) }
        }
        PlayButton("Live ansehen", Modifier.narrow().padding(horizontal = 16.dp, vertical = 4.dp)) { graph.player.playLive(channel, siblings) }
        LazyColumn(Modifier.fillMaxSize(), state, contentPadding = screenPadding()) {
            item(key = "jetzt") {
                if (current != null) Current(current, now, if (archive != null && current.start <= now && current.serverStart != null) ({ graph.player.playCatchUp(channel, current) }) else null) {
                    ReminderBell(channel, current, Modifier.padding(top = 10.dp), wide = true)
                }
                // Reicht das Programm noch nicht bis zum Abend, darf hier nicht wortlos etwas anderes stehen.
                else if (evening != null && !all.isNullOrEmpty()) Text("Für ${clock(evening)} gibt es noch keine Programmangaben.", Modifier.padding(16.dp, 12.dp), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            item(key = "kinder") { Column(Modifier.padding(horizontal = 16.dp)) { KidsApproval(Keys.live(channel.key), channel.name, channel.adult) { it.allows(channel) } } }
            item(key = "wahl") {
                if (archive != null && !all.isNullOrEmpty()) Segments(
                    listOf(false to "Danach", true to "Rückblick ${archive.archiveDays} ${if (archive.archiveDays == 1) "Tag" else "Tage"}"), back, Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp), { if (it) 1.4f else 1f },
                ) { back = it; open = null }
            }
            when (loaded) {
                is Loaded.Loading -> item(key = "laden") { Box(Modifier.fillMaxWidth().padding(32.dp), Alignment.Center) { Spinner() } }
                is Loaded.Failed -> item(key = "fehler") { Message(R.drawable.ic_error, "Programm nicht verfügbar", loaded.message, action = "Nochmal versuchen") { retry++ } }
                is Loaded.Ready -> if (entries.isEmpty() && (current == null || back)) item(key = "leer") {
                    if (back) Message(R.drawable.ic_replay, "Hier gibt es gerade keinen Rückblick", null) else Message(R.drawable.ic_schedule, "Kein Programm vorhanden", "Für diesen Sender gibt es keine Sendezeiten.")
                }
            }
            items(entries, key = { if (it is Program) it.start else it }, contentType = { it is Program }) { e ->
                if (e is Program) Later(e, open == e.start, { open = if (open == e.start) null else e.start }, if (back) ({ graph.player.playCatchUp(channel, e) }) else null) { ReminderBell(channel, e) }
                else Text(
                    // Ohne Rückblick fehlt der Umschalter darüber; dann sagt die Überschrift, was folgt.
                    if (e == "Heute" && archive == null) "Danach" else e.toString(), Modifier.padding(16.dp, 18.dp, 16.dp, 4.dp).semantics { heading() }, style = MaterialTheme.typography.titleMedium,
                )
            }
        }
    }
}

@Composable
private fun Current(p: Program, now: Long, onReplay: (() -> Unit)?, bell: @Composable () -> Unit) = Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp)) {
    val quiet = MaterialTheme.colorScheme.onSurfaceVariant
    Text(p.title, style = MaterialTheme.typography.headlineSmall, maxLines = 3, overflow = TextOverflow.Ellipsis)
    val live = now in p.start until p.end
    val times = "${clock(p.start)} – ${clock(p.end)}"
    Text(if (live) "$times  ·  noch ${length(p.end - now)}" else if (p.end <= now) "$times  ·  vorbei" else "${day(p.start)}, $times", Modifier.padding(top = 4.dp), style = MaterialTheme.typography.labelLarge, color = quiet)
    if (live) Bar(p.progress(now), Modifier.padding(top = 10.dp).clip(CircleShape), MaterialTheme.colorScheme.surfaceContainerHighest)
    val text = p.description.trim().takeIf { it.isNotEmpty() && it != p.title }
    if (text != null) {
        var open by remember(p.start) { mutableStateOf(false) }
        var long by remember(p.start) { mutableStateOf(false) }
        Column(Modifier.padding(top = 8.dp).fillMaxWidth().then(if (long) Modifier.clip(cardShape).clickable(onClickLabel = if (open) "Weniger anzeigen" else "Ganz lesen") { open = !open } else Modifier)) {
            Text(text, Modifier.padding(vertical = 4.dp), style = MaterialTheme.typography.bodyLarge, maxLines = if (open) Int.MAX_VALUE else 5, overflow = TextOverflow.Ellipsis, onTextLayout = { if (it.hasVisualOverflow) long = true })
            if (long) Text(if (open) "Weniger" else "Mehr", Modifier.padding(bottom = 4.dp), style = MaterialTheme.typography.labelLarge, color = quiet)
        }
    }
    if (onReplay != null) Button(onReplay, Modifier.padding(top = 8.dp).heightIn(min = 48.dp), colors = glassButton()) {
        AppIcon(R.drawable.ic_replay, null, Modifier.size(20.dp)); Spacer(Modifier.width(8.dp)); Text("Von Anfang an ansehen")
    }
    if (p.start > now) bell()
}

/** Eine Sendung von später oder früher. Antippen zeigt, worum es geht. */
@Composable
private fun Later(p: Program, open: Boolean, onToggle: () -> Unit, onReplay: (() -> Unit)?, bell: @Composable () -> Unit) = Column {
    val quiet = MaterialTheme.colorScheme.onSurfaceVariant
    val text = p.description.trim().takeIf { it != p.title }.orEmpty()
    Row(
        Modifier.fillMaxWidth().clickable(onClickLabel = if (open) "Weniger anzeigen" else "Worum geht es?", onClick = onToggle).heightIn(min = 52.dp).padding(start = 16.dp, end = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(clock(p.start), Modifier.padding(end = 16.dp), style = MaterialTheme.typography.labelLarge, color = quiet)
        Text(p.title, Modifier.weight(1f).padding(vertical = 10.dp), style = MaterialTheme.typography.bodyLarge, maxLines = if (open) 4 else 1, overflow = TextOverflow.Ellipsis)
        AppIcon(R.drawable.ic_down, null, Modifier.padding(start = 8.dp).size(20.dp).rotate(if (open) 180f else 0f), quiet.copy(alpha = 0.6f))
        if (onReplay != null) ActionIcon(R.drawable.ic_replay, "${p.title} ansehen", onClick = onReplay) else bell()
    }
    if (open) Text("Bis ${clock(p.end)} Uhr" + if (text.isEmpty()) "" else "\n$text", Modifier.padding(start = 16.dp, end = 16.dp, bottom = 14.dp), style = MaterialTheme.typography.bodyMedium, color = quiet)
    HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
}
