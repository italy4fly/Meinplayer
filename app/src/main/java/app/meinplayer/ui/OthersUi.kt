package app.meinplayer.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import app.meinplayer.R
import app.meinplayer.data.Elsewhere
import app.meinplayer.data.guarded
import app.meinplayer.graph
import app.meinplayer.playback.Lines
import app.meinplayer.playback.Others
import app.meinplayer.playback.PlayState
import app.meinplayer.playback.Playable
import app.meinplayer.rememberToast
import kotlinx.coroutines.delay

/** Fragt nach, solange das hier zu sehen ist und es überhaupt ein Gerät gibt, das antworten kann. */
@Composable
private fun Look(seek: Boolean, every: Long) {
    val graph = LocalContext.current.graph
    val able by graph.sync.peers.rememberPart { all -> all.filter { it.watch > 0 }.map { it.id } }
    val profile by graph.user.family.rememberPart { it.active.id }
    val owner = LocalLifecycleOwner.current
    if (able.isNotEmpty()) LaunchedEffect(able, profile, owner) { owner.repeatOnLifecycle(Lifecycle.State.STARTED) { while (true) { guarded { graph.others.look(seek) }; delay(every) } } }
}

/** „RTL · Tagesschau“; null, wenn es dieses Profil nichts angeht. */
private fun Others.what(e: Elsewhere): String? = e.now.takeIf(::knows)?.let { n -> listOf(n.title, n.detail).filter { it.isNotEmpty() }.joinToString(" · ") }

/** Übernehmen lässt sich hier nur, was dieses Profil auch selbst einschalten könnte. Kinder nehmen niemandem etwas weg und sehen die Zeile nie. */
@Composable
internal fun elsewhereLine(): (@Composable () -> Unit)? {
    val graph = LocalContext.current.graph
    val child by graph.user.family.rememberPart { it.active.child }
    val car by graph.player.guest.collectAsStateWithLifecycle()
    val driving: (@Composable () -> Unit)? = car?.let { g -> { CarLine(if (child) null else g.item) } }
    if (child) return driving
    if (!LocalCovered.current) Look(seek = false, every = 45_000)
    // Hier und nicht bei der Zeile: Sie kann mit derselben Antwort verschwinden, und dann erführe niemand, warum nichts geschah.
    val trouble by graph.others.trouble.collectAsStateWithLifecycle()
    val toast = rememberToast()
    // Unter dem offenen Player nicht: Dort sähe es niemand.
    val covered = LocalCovered.current
    LaunchedEffect(trouble, covered) { trouble?.takeIf { it.about == null && !covered }?.let { toast(it.text); graph.others.told() } }
    // Kommt der Katalog erst danach, zählt die Antwort trotzdem.
    val library by graph.repository.library.collectAsStateWithLifecycle()
    val any by graph.others.seen.let { seen -> remember(library) { seen }.rememberPart { all -> all.any { graph.others.knows(it.now) } } }
    return if (any) ({ Column { driving?.invoke(); ElsewhereLine() } }) else driving
}

/** Im Auto spielt dieses Gerät selbst ab, zu sehen ist davon hier nichts. @param item null im Kinderprofil: Dort steht nur, dass etwas läuft */
@Composable
private fun CarLine(item: Playable?) = Row(
    Modifier.padding(16.dp, 12.dp, 16.dp, 0.dp).fillMaxWidth().clip(RoundedCornerShape(RoundCard)).background(MaterialTheme.colorScheme.surfaceContainer).heightIn(min = 48.dp).padding(16.dp, 10.dp).semantics(mergeDescendants = true) { },
    Arrangement.spacedBy(14.dp), Alignment.CenterVertically,
) {
    val quiet = MaterialTheme.colorScheme.onSurfaceVariant
    AppIcon(R.drawable.ic_car, null, Modifier.size(22.dp), quiet)
    Column(Modifier.weight(1f)) {
        Text("Im Auto läuft gerade etwas", style = if (item == null) MaterialTheme.typography.bodyMedium else MaterialTheme.typography.bodySmall, color = quiet)
        if (item != null) Text(listOfNotNull(item.title, item.subtitle).joinToString(" · "), style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun ElsewhereLine() {
    val others = LocalContext.current.graph.others
    val seen by others.seen.collectAsStateWithLifecycle()
    val taking by others.taking.collectAsStateWithLifecycle()
    var asking by remember { mutableStateOf<Elsewhere?>(null) }
    val shape = RoundedCornerShape(RoundCard)
    val quiet = MaterialTheme.colorScheme.onSurfaceVariant
    val below = LocalRoom.current != Room.WIDE || bigLetters
    Column(Modifier.padding(16.dp, 12.dp, 16.dp, 0.dp), Arrangement.spacedBy(8.dp)) {
        seen.filter { others.knows(it.now) }.take(3).forEach { e ->
            val action = @Composable { m: Modifier ->
                if (taking == e.id) Row(m.heightIn(min = 48.dp).padding(horizontal = 12.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) { Spinner(Modifier.size(16.dp), quiet, 2.dp); Text("Einen Moment …", style = MaterialTheme.typography.labelLarge, color = quiet) }
                else TextButton({ asking = e }, m, enabled = taking == null, colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.onSurface)) { Text("Hier weiterschauen") }
            }
            Column(Modifier.fillMaxWidth().clip(shape).background(MaterialTheme.colorScheme.surfaceContainer).padding(start = 16.dp, end = 8.dp, top = if (below) 12.dp else 8.dp, bottom = if (below) 4.dp else 8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    AppIcon(R.drawable.ic_tv, null, Modifier.size(22.dp), quiet)
                    Column(Modifier.weight(1f).padding(horizontal = 14.dp).semantics(mergeDescendants = true) { }) {
                        Text(Others.short(e.name) + if (e.now.paused) " · angehalten" else "", style = MaterialTheme.typography.bodySmall, color = quiet, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(others.what(e).orEmpty(), style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                    if (!below) action(Modifier)
                }
                // Der Text des Knopfs steht genau unter dem Titel.
                if (below) action(Modifier.padding(start = 24.dp))
            }
        }
    }
    asking?.let { e ->
        val live = e.now.live
        Sure("Hier weiterschauen?", "${e.now.title} läuft dann hier weiter${if (live) "" else ", an derselben Stelle,"} und stoppt auf „${Others.short(e.name)}“.", "Hier weiterschauen", { asking = null }) { others.take(e) }
    }
}

@Composable
private fun Sure(title: String, text: String, yes: String, onClose: () -> Unit, onYes: () -> Unit) = AlertDialog(
    onClose, title = { Text(title) }, text = { Text(text) },
    confirmButton = { TextButton({ onClose(); onYes() }) { Text(yes) } }, dismissButton = { TextButton(onClose) { Text("Abbrechen") } },
)

/**
 * Statt der blossen Fehlermeldung: wer gerade schaut, und ein Knopf, um zu übernehmen.
 * @return false, wenn es dazu nichts zu zeigen gibt; dann steht die gewohnte Meldung da
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun BusyElsewhere(state: PlayState, small: Boolean, onRetry: () -> Unit): Boolean {
    val graph = LocalContext.current.graph
    val others = graph.others
    val item = state.item ?: return false
    Look(seek = true, every = 20_000)
    val seen by others.seen.collectAsStateWithLifecycle()
    val taking by others.taking.collectAsStateWithLifecycle()
    val all by others.trouble.collectAsStateWithLifecycle()
    val trouble = all?.takeIf { it.about == item.key }?.text
    val child by graph.user.family.rememberPart { it.active.child }
    // Wo ohnehin nichts mehr geladen wird, bekäme man keinen Zugang. Angehaltenes zuerst: Dort sitzt vermutlich niemand davor.
    val list = remember(seen) { seen.filter { it.now.streaming }.sortedBy { !it.now.paused } }
    // Die Meldung gilt nur für diesen Versuch. Beim nächsten Sender wäre sie falsch.
    DisposableEffect(item.key) { onDispose { others.told() } }
    // Antwortet das Gerät nicht mehr, verschwindet seine Zeile, aber nicht die Erklärung dazu.
    if (list.isEmpty() && trouble == null) return false
    var chosen by remember { mutableStateOf<String?>(null) }
    var asking by remember { mutableStateOf<Elsewhere?>(null) }
    val e = list.firstOrNull { it.id == chosen } ?: list.firstOrNull()
    val quiet = Color.White.copy(alpha = 0.75f)
    Column(Modifier.widthIn(max = 440.dp).fillMaxWidth(), Arrangement.spacedBy(if (small) 6.dp else 16.dp), Alignment.CenterHorizontally) {
        // Auf dem kleinen Bild aussen zählt jede Zeile: Der Knopf soll ohne Schieben zu sehen sein.
        if (!small || trouble == null) Text(
            if (state.error == Lines.ALL_BUSY) "Alle Zugänge sind gerade belegt" else "Dein Zugang ist gerade belegt", Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            style = if (small) MaterialTheme.typography.titleSmall else MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center,
        )
        Column(if (small) Modifier.fillMaxWidth().heightIn(max = 96.dp).verticalScroll(rememberScrollState()) else Modifier.fillMaxWidth(), Arrangement.spacedBy(if (small) 4.dp else 8.dp)) {
            list.take(5).forEach { d ->
                val on = d.id == e?.id && list.size > 1 && !child
                val shape = RoundedCornerShape(if (small) RoundSmall else RoundCard)
                val name = Others.short(d.name)
                val what = (others.what(d) ?: "Dort läuft gerade etwas") + if (small && d.now.paused) " · angehalten" else ""
                Row(
                    Modifier.fillMaxWidth().clip(shape).background(MaterialTheme.colorScheme.surfaceContainerHigh).then(if (on) Modifier.border(1.5.dp, Color.White.copy(alpha = 0.6f), shape) else Modifier)
                        .then(if (list.size > 1 && !child) Modifier.selectable(on, role = Role.RadioButton) { chosen = d.id } else Modifier).heightIn(min = if (small) 42.dp else 48.dp).padding(16.dp, if (small) 4.dp else 12.dp),
                    Arrangement.spacedBy(14.dp), Alignment.CenterVertically,
                ) {
                    AppIcon(R.drawable.ic_tv, null, Modifier.size(22.dp), quiet)
                    if (small) Text("$name · $what", Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    else Column(Modifier.weight(1f)) {
                        Text(name + if (d.now.paused) " · angehalten" else "", style = MaterialTheme.typography.bodySmall, color = quiet, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(what, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                    if (on) AppIcon(R.drawable.ic_check, null, Modifier.size(22.dp))
                }
            }
        }
        trouble?.let { Text(it, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, style = if (small) MaterialTheme.typography.bodySmall else MaterialTheme.typography.bodyMedium, color = quiet, textAlign = TextAlign.Center) }
        if (child && e != null) Text("Frag Mama oder Papa, ob dort jemand fertig ist.", color = quiet, textAlign = TextAlign.Center)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            if (!child && e != null) Button({ asking = e }, Modifier.heightIn(min = 48.dp), enabled = taking == null) {
                if (taking != null) { Spinner(Modifier.padding(end = 10.dp).size(18.dp), Color.White, 2.dp); Text("Einen Moment …") } else Text("Übernehmen")
            }
            FilledTonalButton(onRetry, Modifier.heightIn(min = 48.dp), enabled = taking == null, colors = ButtonDefaults.filledTonalButtonColors(GlassStrong, Color.White)) { Text("Nochmal versuchen") }
        }
    }
    asking?.let { d ->
        val place = "„${Others.short(d.name)}“"
        val same = d.now.key == item.key
        val there = others.what(d)
        Sure(
            "Auf $place beenden?", (if (there != null) "Dort läuft gerade $there. " else "") + if (same) "Es stoppt dort und läuft hier weiter." else "Das stoppt dann, und hier beginnt ${item.title}.", "Übernehmen", { asking = null },
        ) { others.told(); others.take(d, item) }
    }
    return true
}

/** Jemand hat auf einem anderen Gerät übernommen, was hier lief. */
@Composable
internal fun HandedOver() {
    val others = LocalContext.current.graph.others
    val handed by others.handed.collectAsStateWithLifecycle()
    val taking by others.taking.collectAsStateWithLifecycle()
    val h = handed ?: return
    AlertDialog(
        { others.dismiss() }, title = { Text("Auf ${h.place} geht es weiter") }, text = { Text(if (h.item == null || h.item.isLive || h.item is Playable.CatchUp) "Hier ist darum Pause." else "Hier ist darum Pause. Deine Stelle ist gemerkt.") },
        confirmButton = { TextButton({ others.dismiss() }) { Text("In Ordnung") } },
        dismissButton = { if (h.item != null) TextButton({ others.back() }, enabled = taking == null) { Text(if (taking != null) "Einen Moment …" else "Hier weiterschauen") } },
    )
}
