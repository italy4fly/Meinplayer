package app.meinplayer.spielen

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.meinplayer.R
import app.meinplayer.data.Profile
import app.meinplayer.ui.AlertDialog
import app.meinplayer.ui.AppIcon
import app.meinplayer.ui.GlassSheet
import app.meinplayer.ui.Hairline
import app.meinplayer.ui.RoundCard
import app.meinplayer.ui.quietAccent
import app.meinplayer.ui.rememberNow
import kotlinx.coroutines.launch

// Spielstände für die Eltern, am Handy, Tablet und Fold. Hierher führt immer der Weg über die PIN.

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Sheet(title: String, text: String?, onClose: () -> Unit, content: @Composable ColumnScope.() -> Unit) = GlassSheet(onClose, rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
    Column(Modifier.verticalScroll(rememberScrollState()).padding(start = 24.dp, end = 24.dp, bottom = 24.dp), Arrangement.spacedBy(14.dp)) {
        Text(title, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge)
        if (text != null) Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        content()
    }
}

/** Ein Stand: woher, was darin steckt, wann zuletzt daran gebaut wurde. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SaveBox(card: SaveCard, buttons: @Composable () -> Unit) {
    val shape = RoundedCornerShape(RoundCard); val quiet = MaterialTheme.colorScheme.onSurfaceVariant
    Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = .6f), shape).border(1.dp, Hairline, shape).padding(start = 18.dp, end = 18.dp, top = 14.dp, bottom = 10.dp)) {
        Text(card.line, style = MaterialTheme.typography.titleMedium)
        Text(from(card.device), Modifier.padding(top = 4.dp), style = MaterialTheme.typography.bodyMedium)
        Text(built(card.at, rememberNow() * 1000L), style = MaterialTheme.typography.bodyMedium, color = quiet)
        if (card.tooNew) Text(TOO_NEW, Modifier.padding(top = 8.dp, bottom = 4.dp), style = MaterialTheme.typography.bodyMedium)
        FlowRow(Modifier.fillMaxWidth().padding(top = 8.dp), Arrangement.spacedBy(8.dp)) { buttons() }
    }
}

/** Getrennt gebaut: Welcher Stand soll weitergehen? */
@Composable
internal fun ChoiceSheet(desk: SaveDesk, kid: Profile, game: String, onClose: () -> Unit) {
    val all by desk.open.collectAsStateWithLifecycle()
    val now = all.firstOrNull { it.kid == kid.id && it.game == game }
    var last by remember { mutableStateOf(now) }
    var sure by remember { mutableStateOf<SaveCard?>(null) }
    var working by remember { mutableStateOf(false) }
    var done by remember { mutableStateOf(false) }
    var again by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    if (done) return Sheet("${TITLES[game]} für ${kid.name}", null, onClose) {
        Row(Modifier.semantics { liveRegion = LiveRegionMode.Polite }, Arrangement.spacedBy(16.dp), Alignment.CenterVertically) { AppIcon(R.drawable.ic_check, null, tint = MaterialTheme.colorScheme.primary); Text(done(linked()), style = MaterialTheme.typography.bodyLarge) }
        Button(onClose, Modifier.align(Alignment.End)) { Text(READY) }
    }
    // Inzwischen hat jemand auf einem anderen Gerät gewählt.
    val choice = now ?: last.takeIf { working }
    if (choice == null) { LaunchedEffect(Unit) { onClose() }; return }
    val n = choice.cards.size
    Sheet(WHICH, whichText(kid.name, game, n), onClose) {
        if (again) Text(AGAIN, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodyLarge)
        choice.cards.forEach { card -> SaveBox(card) { if (!card.tooNew) Button({ sure = card }, enabled = !working) { Text(GO_ON) } } }
        TextButton(onClose, Modifier.align(Alignment.CenterHorizontally)) { Text(LATER) }
    }
    sure?.let { card ->
        AlertDialog(
            { sure = null }, title = { Text(sure(card.device)) }, text = { Text(sureText(n, linked()) + if (desk.busy(game)) " $STILL_OPEN" else "") },
            confirmButton = { TextButton({ sure = null; last = choice; working = true; scope.launch { if (desk.choose(kid.id, game, card)) done = true else again = true; working = false } }) { Text(GO) } }, dismissButton = { TextButton({ sure = null }) { Text(CANCEL) } },
        )
    }
}

/** Alles, was bei einer Wahl zur Seite gelegt wurde. */
@Composable
internal fun KeptSheet(desk: SaveDesk, children: List<Profile>, onClose: () -> Unit) {
    val kept by desk.kept.collectAsStateWithLifecycle()
    var fetch by remember { mutableStateOf<Pair<Choice, SaveCard>?>(null) }
    var drop by remember { mutableStateOf<Pair<Choice, SaveCard>?>(null) }
    var done by remember { mutableStateOf(false) }
    Sheet(KEPT, if (kept.isEmpty()) NOTHING_KEPT else KEPT_TEXT, onClose) {
        if (done) Text(done(linked()), Modifier.semantics { liveRegion = LiveRegionMode.Polite }, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodyMedium)
        for (c in kept) {
            val kid = children.firstOrNull { it.id == c.kid } ?: continue
            Text("${TITLES[c.game]} für ${kid.name}", Modifier.padding(top = 6.dp).semantics { heading() }, style = MaterialTheme.typography.labelLarge, color = quietAccent)
            c.cards.forEach { card -> SaveBox(card) { if (!card.tooNew) Button({ fetch = c to card }) { Text(FETCH_BACK) }; TextButton({ drop = c to card }) { Text(DROP) } } }
        }
    }
    fetch?.let { (c, card) ->
        AlertDialog(
            { fetch = null }, title = { Text(sure(card.device)) }, text = { Text(FETCH_BACK_TEXT + if (desk.busy(c.game)) " $STILL_OPEN" else "") },
            confirmButton = { TextButton({ fetch = null; done = true; desk.fetchBack(c.kid, c.game, card.id) }) { Text(FETCH_BACK) } }, dismissButton = { TextButton({ fetch = null }) { Text(CANCEL) } },
        )
    }
    drop?.let { (c, card) ->
        AlertDialog(
            { drop = null }, title = { Text("${card.line} löschen?") }, text = { Text(dropText(linked())) },
            confirmButton = { TextButton({ drop = null; done = false; desk.drop(c.kid, c.game, card.id) }) { Text(DROP) } }, dismissButton = { TextButton({ drop = null }) { Text(CANCEL) } },
        )
    }
}

/** Im Kinderprofil, nach der PIN: nur dieser eine Wunsch, ohne das Profil zu wechseln. */
@Composable
internal fun MoreSheet(room: GameRoom, kid: Profile, onClose: () -> Unit) = Sheet("Spielzeit für ${kid.name}", room.allotment(kid.id).summary(), onClose) {
    Row(Modifier.fillMaxWidth().clickable { room.time.tenMore(kid.id); onClose() }.padding(vertical = 14.dp), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
        AppIcon(R.drawable.ic_timer, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Column { Text(TEN, style = MaterialTheme.typography.bodyLarge); Text(room.allotment(kid.id).tenText, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
    }
}

/** Einmal nach dem Update: Die Zeit gilt jetzt für alle Geräte zusammen. */
@Composable
internal fun TogetherNotice(kid: Profile, limit: Int, onFits: () -> Unit, onChange: () -> Unit) {
    val shape = RoundedCornerShape(RoundCard)
    Column(Modifier.padding(horizontal = 16.dp, vertical = 6.dp).fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainer, shape).border(1.dp, Hairline, shape).padding(start = 16.dp, end = 8.dp, top = 14.dp, bottom = 4.dp)) {
        Text(nowTogether(kid.name, limit), Modifier.padding(end = 8.dp), style = MaterialTheme.typography.bodyLarge)
        Row(Modifier.align(Alignment.End)) { TextButton(onChange) { Text(CHANGE) }; TextButton(onFits) { Text(FITS) } }
    }
}
