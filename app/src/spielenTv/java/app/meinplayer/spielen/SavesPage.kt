package app.meinplayer.spielen

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.meinplayer.R
import app.meinplayer.data.Profile
import app.meinplayer.tv.TvAction
import app.meinplayer.tv.TvButton
import app.meinplayer.tv.TvConfirm
import app.meinplayer.tv.TvDialog
import app.meinplayer.tv.TvEntry
import app.meinplayer.tv.TvMenu
import app.meinplayer.tv.quiet
import app.meinplayer.ui.rememberNow
import kotlinx.coroutines.launch

// Spielstände für die Eltern, am Fernseher. Hierher führt immer der Weg über die PIN. Immer nur ein Fenster: Das nächste löst das vorige ab.

@Composable
private fun Head(title: String, text: String?) {
    Text(title, Modifier.padding(start = 16.dp, end = 16.dp, bottom = 6.dp), style = MaterialTheme.typography.titleLarge)
    if (text != null) Text(text, Modifier.padding(start = 16.dp, end = 16.dp, bottom = 12.dp), style = MaterialTheme.typography.bodyMedium, color = quiet)
}

@Composable
private fun details(card: SaveCard) = "${from(card.device)}\n${built(card.at, rememberNow() * 1000L)}" + if (card.tooNew) "\n$TOO_NEW" else ""

@Composable
private fun Done(onClose: () -> Unit) = TvDialog("fertig", onClose) {
    Text(done(linked()), Modifier.padding(bottom = 20.dp).semantics { liveRegion = LiveRegionMode.Polite }, style = MaterialTheme.typography.titleMedium)
    TvButton(READY, "fertig", icon = R.drawable.ic_check, onClick = onClose)
}

/** Getrennt gebaut: Welcher Stand soll weitergehen? */
@Composable
internal fun ChoiceDialog(desk: SaveDesk, kid: Profile, game: String, onClose: () -> Unit) {
    val all by desk.open.collectAsStateWithLifecycle()
    val now = all.firstOrNull { it.kid == kid.id && it.game == game }
    var last by remember { mutableStateOf(now) }
    var sure by remember { mutableStateOf<SaveCard?>(null) }
    var working by remember { mutableStateOf<SaveCard?>(null) }
    var done by remember { mutableStateOf(false) }
    var again by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    if (done) return Done(onClose)
    // Inzwischen hat jemand auf einem anderen Gerät gewählt.
    val choice = now ?: last.takeIf { working != null }
    if (choice == null) { LaunchedEffect(Unit) { onClose() }; return }
    val n = choice.cards.size
    // Die Rückfrage bleibt stehen, bis wirklich gewählt ist.
    (working ?: sure)?.let { card -> return TvConfirm(sure(card.device), sureText(n, linked()) + if (desk.busy(game)) " $STILL_OPEN" else "", GO, { sure = null }) {
        if (working == null) { last = choice; working = card; scope.launch { if (desk.choose(kid.id, game, card)) done = true else again = true; working = null } }
    } }
    TvDialog("stand/${choice.cards.firstOrNull { !it.tooNew }?.id}", onClose, 620.dp) {
        Head(WHICH, whichText(kid.name, game, n))
        if (again) Text(AGAIN, Modifier.padding(start = 16.dp, end = 16.dp, bottom = 12.dp).semantics { liveRegion = LiveRegionMode.Polite }, style = MaterialTheme.typography.titleSmall)
        choice.cards.forEach { card -> TvEntry("stand/${card.id}", card.line, details(card), enabled = !card.tooNew) { sure = card } }
        TvEntry("spaeter", LATER, icon = R.drawable.ic_schedule, onClick = onClose)
    }
}

/** Alles, was bei einer Wahl zur Seite gelegt wurde. */
@Composable
internal fun KeptDialog(desk: SaveDesk, children: List<Profile>, onClose: () -> Unit) {
    val kept by desk.kept.collectAsStateWithLifecycle()
    var open by remember { mutableStateOf<Pair<Choice, SaveCard>?>(null) }
    var drop by remember { mutableStateOf<Pair<Choice, SaveCard>?>(null) }
    var done by remember { mutableStateOf(false) }
    if (done) return Done(onClose)
    drop?.let { (c, card) -> return TvConfirm("${card.line} löschen?", dropText(linked()), DROP, { drop = null }) { desk.drop(c.kid, c.game, card.id) } }
    open?.let { (c, card) ->
        return TvMenu(card.line, listOfNotNull(
            TvAction(R.drawable.ic_refresh, FETCH_BACK, FETCH_BACK_TEXT + if (desk.busy(c.game)) " $STILL_OPEN" else "") { done = true; desk.fetchBack(c.kid, c.game, card.id) }.takeIf { !card.tooNew },
            TvAction(R.drawable.ic_close, DROP) { drop = c to card },
        )) { open = null }
    }
    TvDialog(kept.firstOrNull()?.let { "stand/${it.cards[0].id}" } ?: "zu", onClose, 620.dp) {
        Head(KEPT, if (kept.isEmpty()) NOTHING_KEPT else KEPT_TEXT)
        for (c in kept) {
            val kid = children.firstOrNull { it.id == c.kid } ?: continue
            Text("${TITLES[c.game]} für ${kid.name}", Modifier.padding(start = 16.dp, top = 8.dp, bottom = 2.dp), style = MaterialTheme.typography.labelLarge, color = quiet)
            c.cards.forEach { card -> TvEntry("stand/${card.id}", card.line, details(card)) { open = c to card } }
        }
        TvEntry("zu", READY, icon = R.drawable.ic_check, onClick = onClose)
    }
}

/** Im Kinderprofil, nach der PIN: nur dieser eine Wunsch, ohne das Profil zu wechseln. */
@Composable
internal fun MoreDialog(room: GameRoom, kid: Profile, onClose: () -> Unit) = TvDialog("zugabe", onClose) {
    Head("Spielzeit für ${kid.name}", room.allotment(kid.id).summary())
    TvEntry("zugabe", TEN, room.allotment(kid.id).tenText, icon = R.drawable.ic_timer) { onClose(); room.time.tenMore(kid.id) }
    TvEntry("nein", CANCEL, icon = R.drawable.ic_close, onClick = onClose)
}

/** Einmal nach dem Update: Die Zeit gilt jetzt für alle Geräte zusammen. */
@Composable
internal fun TogetherDialog(kid: Profile, limit: Int, onClose: () -> Unit, onFits: () -> Unit, onChange: () -> Unit) = TvDialog("passt", onClose) {
    Head("Spielzeit für ${kid.name}", nowTogether(kid.name, limit))
    TvEntry("passt", FITS, icon = R.drawable.ic_check) { onClose(); onFits() }
    TvEntry("aendern", CHANGE, icon = R.drawable.ic_timer) { onClose(); onChange() }
}
