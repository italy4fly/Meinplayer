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
import app.meinplayer.R
import app.meinplayer.graph
import app.meinplayer.ui.AppIcon
import app.meinplayer.ui.Avatar
import app.meinplayer.ui.Joining
import app.meinplayer.ui.SYNC_ACCOUNT
import app.meinplayer.ui.SYNC_INTRO
import app.meinplayer.ui.SYNC_WHERE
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

    // Der erste Eintrag heisst in beiden Fällen gleich: Nach dem Verbinden steht der Fokus nicht im Leeren.
    Entry("erstes")
    Sheetlike("Geräte abgleichen") {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = EdgeY)) {
            if (family.link == null) {
                Text(SYNC_INTRO, Modifier.padding(16.dp, 8.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                TvEntry("erstes", "Code auf dem Fernseher zeigen", "Und auf Handy, Fernbedienung oder PC eingeben", icon = R.drawable.ic_tv) { hosting = true }
                TvEntry("eingeben", "Code eingeben", "Wenn ein anderes Gerät ihn zeigt", icon = R.drawable.ic_phone) { joining = true }
                Text(SYNC_ACCOUNT, Modifier.padding(16.dp, 8.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                TvEntry("erstes", "Jetzt abgleichen", if (busy) "Suche deine Geräte …" else result ?: "Sonst von selbst, sobald zwei Geräte gleichzeitig im WLAN sind", icon = R.drawable.ic_refresh) {
                    if (!busy) scope.launch { result = sync.now().let { if (it.isEmpty()) "Gerade ist kein anderes Gerät erreichbar. Öffne dort die App." else "Abgeglichen mit ${it.sorted().joinToString(", ")}" } }
                }
                TvEntry("weiteres", "Weiteres Gerät verbinden", "Zeigt einen Code", icon = R.drawable.ic_add) { hosting = true }
                TvEntry("beenden", "Abgleich beenden", "Die Profile bleiben auf diesem Fernseher, wie sie sind", icon = R.drawable.ic_close) { leaving = true }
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
    LaunchedEffect(Unit) { sync.host() }
    DisposableEffect(Unit) { onDispose { sync.stopHosting() } }
    TvDialog("zu", onClose, 520.dp) {
        Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(16.dp), Alignment.CenterHorizontally) {
            val c = code
            if (c != null) {
                Text("Code für das andere Gerät", style = MaterialTheme.typography.titleLarge)
                Text(spaced(c), Modifier.semantics { contentDescription = "Code " + c.toList().joinToString(" ") }, style = MaterialTheme.typography.displayLarge, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                Text(SYNC_WHERE, textAlign = TextAlign.Center)
            } else if (joined != null) {
                Text("Verbunden", style = MaterialTheme.typography.titleLarge)
                AppIcon(R.drawable.ic_check, null, Modifier.size(56.dp), MaterialTheme.colorScheme.primary)
                Text("$joined ist dabei. Fragt es nach einem Profil, beantworte das dort.", textAlign = TextAlign.Center)
            } else CircularProgressIndicator()
            TvButton(if (code == null) "Fertig" else "Abbrechen", "zu", onClick = onClose)
        }
    }
}

@Composable
private fun TvJoin(onClose: () -> Unit) {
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
                TvButton("Fertig", "zu", onClick = ::close)
            }
        }
    }
}
