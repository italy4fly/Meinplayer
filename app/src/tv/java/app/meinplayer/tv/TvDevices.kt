package app.meinplayer.tv

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.meinplayer.KeepAwake
import app.meinplayer.R
import app.meinplayer.graph
import app.meinplayer.ui.AppIcon
import app.meinplayer.ui.Avatar
import app.meinplayer.ui.Joining
import app.meinplayer.ui.SYNC_ACCOUNT
import app.meinplayer.ui.SYNC_CODE
import app.meinplayer.ui.SYNC_INTRO
import app.meinplayer.ui.SYNC_LAPSED
import app.meinplayer.ui.SYNC_LEAVE
import app.meinplayer.ui.SYNC_REVERSE
import app.meinplayer.ui.SYNC_WHERE
import app.meinplayer.ui.TELL_TEXT
import app.meinplayer.ui.TELL_TITLE
import app.meinplayer.ui.almost
import app.meinplayer.ui.joined
import app.meinplayer.ui.newPin
import app.meinplayer.ui.rememberJoining
import app.meinplayer.ui.rememberMillis
import app.meinplayer.ui.seen
import app.meinplayer.ui.spaced
import kotlinx.coroutines.launch

@Composable
fun TvDevices() {
    val graph = LocalContext.current.graph
    val sync = graph.sync
    val scope = rememberCoroutineScope()
    val family by graph.user.family.collectAsStateWithLifecycle()
    val peers by sync.peers.collectAsStateWithLifecycle()
    val busy by sync.busy.collectAsStateWithLifecycle()
    var hosting by remember { mutableStateOf(false) }
    var joining by remember { mutableStateOf(false) }
    var leaving by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<String?>(null) }
    val now = rememberMillis()
    val gate = rememberTvGate()

    // Der erste Eintrag heisst in beiden Fällen gleich: Nach dem Verbinden steht der Fokus nicht im Leeren.
    Entry("erstes")
    Sheetlike("Geräte abgleichen") {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = EdgeY)) {
            if (family.link == null) {
                Text(SYNC_INTRO, Modifier.padding(16.dp, 8.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                TvEntry("erstes", "Code auf dem Fernseher zeigen", "Und auf Handy, Fernbedienung oder PC eingeben", icon = R.drawable.ic_tv) { gate { hosting = true } }
                TvEntry("eingeben", "Code eingeben", "Wenn ein anderes Gerät ihn zeigt", icon = R.drawable.ic_phone) { gate { joining = true } }
                Text(SYNC_CODE, Modifier.padding(16.dp, 8.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(SYNC_ACCOUNT, Modifier.padding(16.dp, 8.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                TvEntry("erstes", "Jetzt abgleichen", if (busy) "Suche deine Geräte …" else result ?: "Sonst von selbst, sobald zwei Geräte gleichzeitig im WLAN sind", icon = R.drawable.ic_refresh) {
                    if (!busy) scope.launch { result = sync.now().let { if (it.isEmpty()) "Gerade ist kein anderes Gerät erreichbar. Öffne dort die App." else "Abgeglichen mit ${it.sorted().joinToString(", ")}" } }
                }
                TvEntry("weiteres", "Weiteres Gerät verbinden", "Zeigt einen Code", icon = R.drawable.ic_add) { gate { hosting = true } }
                TvEntry("beenden", "Abgleich beenden", "Die Profile bleiben auf diesem Fernseher, wie sie sind", icon = R.drawable.ic_close) { leaving = true }
                TvToggle("zeigen", TELL_TITLE, TELL_TEXT, family.tellOthers) { graph.user.tellOthers(it) }
                Text("Verbundene Geräte", Modifier.padding(start = 16.dp, top = 16.dp, bottom = 4.dp), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                if (peers.isEmpty()) Text("Noch hat sich kein Gerät gemeldet.", Modifier.padding(16.dp, 6.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                peers.forEach { p ->
                    Column(Modifier.padding(16.dp, 6.dp)) {
                        Text(p.name, style = MaterialTheme.typography.titleMedium)
                        Text(p.seen(now), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
    if (hosting) TvHost { hosting = false }
    if (joining) TvJoin { joining = false }
    if (leaving) TvConfirm("Abgleich beenden?", "Dieser Fernseher macht dann für sich allein weiter. Deine Profile und Favoriten bleiben überall erhalten.", "Beenden", { leaving = false }) { sync.leave() }
}

@Composable
private fun TvHost(onClose: () -> Unit) {
    val sync = LocalContext.current.graph.sync
    val code by sync.code.collectAsStateWithLifecycle()
    val joined by sync.joined.collectAsStateWithLifecycle()
    val lapsed by sync.lapsed.collectAsStateWithLifecycle()
    val peers by sync.peers.collectAsStateWithLifecycle()
    val linked = remember { sync.linked }
    val done = peers.any { it.id == joined?.id }
    LaunchedEffect(Unit) { sync.host() }
    DisposableEffect(Unit) { onDispose { sync.stopHosting() } }
    if (!done && !lapsed) KeepAwake()
    TvDialog("zu", onClose, 520.dp) {
        Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(16.dp), Alignment.CenterHorizontally) {
            val c = code
            if (c != null) {
                Text("Code für das andere Gerät", style = MaterialTheme.typography.titleLarge)
                Text(spaced(c), Modifier.semantics { contentDescription = "Code " + c.toList().joinToString(" ") }, style = MaterialTheme.typography.displayLarge, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                Text(SYNC_WHERE, textAlign = TextAlign.Center)
                Text(if (linked) SYNC_LEAVE else SYNC_REVERSE, textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else if (joined != null) {
                Text(if (done) "Verbunden" else "Fast fertig", style = MaterialTheme.typography.titleLarge)
                if (done) AppIcon(R.drawable.ic_check, null, Modifier.size(56.dp), MaterialTheme.colorScheme.primary) else CircularProgressIndicator()
                joined?.let { Text(if (done) joined(it.name) else almost(it.name), textAlign = TextAlign.Center) }
            } else if (lapsed) Text(SYNC_LAPSED, style = MaterialTheme.typography.titleLarge)
            else CircularProgressIndicator()
            // Eine Taste mit fester Kennung: So bleibt der Fokus, auch wenn darüber alles wechselt.
            if (lapsed) TvButton("Neuer Code", "zu") { sync.host() }
            else TvButton(if (joined != null) "Fertig" else "Abbrechen", "zu", onClick = onClose)
        }
    }
}

@Composable
internal fun TvJoin(onClose: () -> Unit) {
    val joining = rememberJoining()
    fun close() { joining.cancel(); onClose() }
    when (joining.step) {
        Joining.Step.CODE -> TvTextDialog(joining.error ?: "Sechs Ziffern vom anderen Gerät", "", ::close, secret = true, max = 6, digits = true, done = "Verbinden") { joining.submit(it) }
        Joining.Step.SEARCHING -> TvDialog("zu", ::close) {
            Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(16.dp), Alignment.CenterHorizontally) { CircularProgressIndicator(); Text("Suche das andere Gerät …"); TvButton("Abbrechen", "zu", onClick = ::close) }
        }
        Joining.Step.WHO -> TvDialog("w0", ::close, 560.dp) {
            Text("Wer ist „${joining.asked?.name}“?", style = MaterialTheme.typography.titleLarge)
            Text("So heisst ein Profil auf diesem Fernseher. Gehört es zu jemandem von „${joining.from}“, werden beide zusammengelegt.", Modifier.padding(top = 8.dp, bottom = 12.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
            joining.choices.forEachIndexed { i, p -> TvLine("w$i", onClick = { joining.answer(p) }) { Avatar(p, 40.dp); Text(p.name, Modifier.padding(start = 16.dp), style = MaterialTheme.typography.titleMedium) } }
            TvEntry("eigen", "Jemand anderes", "Als eigenes Profil behalten", icon = R.drawable.ic_person) { joining.answer(null) }
        }
        Joining.Step.DONE -> TvDialog("zu", ::close) {
            Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(16.dp), Alignment.CenterHorizontally) {
                AppIcon(R.drawable.ic_check, null, Modifier.size(56.dp), MaterialTheme.colorScheme.primary)
                Text("Dieser Fernseher gleicht sich jetzt mit „${joining.from}“ ab. Ab jetzt geht das von selbst.", textAlign = TextAlign.Center)
                if (joining.newPin) Text(newPin(joining.from), textAlign = TextAlign.Center)
                TvButton("Fertig", "zu", onClick = ::close)
            }
        }
    }
}
