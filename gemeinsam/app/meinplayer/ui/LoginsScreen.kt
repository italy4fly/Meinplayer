package app.meinplayer.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.meinplayer.R
import app.meinplayer.appGraph
import app.meinplayer.data.Keyring
import app.meinplayer.data.Login
import app.meinplayer.data.LoginState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

const val LOGINS_WHY = "Ist ein Zugang belegt, schaut dieses Gerät von selbst über den nächsten. Alle müssen beim selben Anbieter sein."
private const val DAY = 86_400L
private fun now() = System.currentTimeMillis() / 1000

/** Der Stand in einer Zeile. @param here dieses Gerät schaut gerade darüber */
fun LoginState?.text(here: Boolean): String {
    if (this == null) return "Wird geprüft …"
    problem?.let { return it }
    val a = account ?: return "Wird geprüft …"
    val max = a.maxConnections
    val active = a.activeConnections
    val use = when {
        here -> "Läuft gerade auf diesem Gerät"
        max == null || active == null -> "Aktiv"
        active >= max -> if (max == 1) "Belegt" else "Belegt ($active von $max)"
        active > 0 -> "$active von $max belegt"
        else -> "Frei"
    }
    return listOf(use, a.expiresAt?.let { if (it < now()) "abgelaufen" else "bis ${date(it)}" } ?: "ohne Ablaufdatum").joinToString(" · ")
}

/** Zum Wiedererkennen genügt der Anfang; ganz steht der Benutzername nirgends. */
private fun Login.hint() = "Benutzer ${credentials?.username.orEmpty().take(3)}…"

fun loginsSummary(ring: Keyring?): String = when (val n = ring?.usable?.size ?: 0) { 0, 1 -> "Weitere hinterlegen, damit niemand warten muss"; else -> "$n Zugänge" + if (ring?.share == true && !ring.apart) " · auf allen Geräten" else "" }

@Composable
fun LoginsScreen(nav: NavViewModel) {
    val graph = appGraph()
    val scope = rememberCoroutineScope()
    val ring by graph.logins.ring.collectAsStateWithLifecycle()
    val states by graph.repository.states.collectAsStateWithLifecycle()
    val unsaved by graph.logins.unsaved.collectAsStateWithLifecycle()
    val busyLine by graph.player.state.rememberPart { s -> graph.player.line.takeIf { s.item != null } }
    val family by graph.user.family.collectAsStateWithLifecycle()
    val peers by graph.sync.peers.collectAsStateWithLifecycle()
    val all = ring?.usable.orEmpty()
    val sharing = ring?.let { it.share && !it.apart } == true
    var chosen by remember { mutableStateOf<Login?>(null) }
    var naming by remember { mutableStateOf<Login?>(null) }
    var deleting by remember { mutableStateOf<Login?>(null) }
    var asking by remember { mutableStateOf(false) }
    var asked by remember { mutableStateOf(false) }
    LaunchedEffect(all.size) { graph.repository.checkAll() }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 32.dp)) {
        Text(LOGINS_WHY, Modifier.padding(16.dp, 12.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (unsaved) Text("Die Zugänge liessen sich auf diesem Gerät nicht sichern. Nach einem Neustart musst du dich vielleicht neu anmelden.", Modifier.padding(16.dp, 4.dp), color = MaterialTheme.colorScheme.error)
        val shape = RoundedCornerShape(20.dp)
        all.forEach { l ->
            val state = states[l.id]
            Row(
                Modifier.padding(16.dp, 6.dp).fillMaxWidth().clip(shape).background(Glass).border(1.dp, Rim, shape).clickable { chosen = l }.padding(16.dp, 14.dp),
                Arrangement.spacedBy(14.dp), Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(graph.repository.nameOf(l.id), style = MaterialTheme.typography.titleMedium)
                    Text(l.hint(), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(state.text(busyLine == l.id), Modifier.padding(top = 4.dp), style = MaterialTheme.typography.bodyMedium, color = if (state?.dead == true) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface)
                }
                AppIcon(R.drawable.ic_more, "Bearbeiten", Modifier.size(24.dp), MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Button({ nav.open(Screen.AddLogin) }, Modifier.fillMaxWidth().padding(16.dp, 10.dp)) { Text("Zugang hinzufügen") }

        Group("Im Heimnetz")
        when {
            family.link == null -> Entry("Geräte verbinden", "Dann gibst du die Zugänge nur einmal ein, und alle deine Geräte kennen sie.") { nav.open(Screen.Devices) }
            else -> {
                Toggle("Auf allen Geräten", if (sharing) "Änderungen kommen verschlüsselt über dein WLAN auf deine verbundenen Geräte." else "Die Zugänge bleiben auf diesem Gerät.", sharing) { on ->
                    if (on) asking = true else scope.launch(Dispatchers.IO) { graph.logins.share(false) }
                }
                peers.filter { it.version.isEmpty() }.takeIf { sharing && it.isNotEmpty() }?.let { old ->
                    Text("${old.joinToString(", ") { it.name }}: Hier fehlt noch das Update auf Version 3.2.", Modifier.padding(16.dp, 4.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
                }
            }
        }
        Text("Gerät verloren? Ändere zuerst die Passwörter beim Anbieter. Beende dann auf allen übrigen Geräten den Abgleich, verbinde sie neu und trage die neuen Passwörter hier ein.", Modifier.padding(16.dp, 16.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }

    chosen?.let { l ->
        val at = all.indexOfFirst { it.id == l.id }
        ActionSheet(graph.repository.nameOf(l.id), buildList {
            add(SheetAction(R.drawable.ic_person, "Umbenennen") { naming = l })
            if (at > 0) add(SheetAction(R.drawable.ic_up, "Früher verwenden") { graph.repository.move(l.id, -1) })
            if (at in 0 until all.size - 1) add(SheetAction(R.drawable.ic_down, "Später verwenden") { graph.repository.move(l.id, 1) })
            if (all.size > 1) add(SheetAction(R.drawable.ic_close, "Löschen") { deleting = l })
        }) { chosen = null }
    }
    naming?.let { l ->
        var text by remember(l.id) { mutableStateOf(l.name) }
        AlertDialog(
            { naming = null }, title = { Text("Name des Zugangs") },
            text = { OutlinedTextField(text, { text = it.take(24) }, singleLine = true, colors = fieldColors(), placeholder = { Text(graph.repository.nameOf(l.id)) }) },
            confirmButton = { TextButton({ graph.repository.rename(l.id, text); naming = null }) { Text("Speichern") } }, dismissButton = { TextButton({ naming = null }) { Text("Abbrechen") } },
        )
    }
    deleting?.let { l ->
        AlertDialog(
            { deleting = null }, title = { Text("${graph.repository.nameOf(l.id)} löschen?") },
            text = { Text(if (sharing) "Der Zugang verschwindet auch auf allen verbundenen Geräten. Beim Anbieter bleibt er bestehen." else "Der Zugang verschwindet auf diesem Gerät. Beim Anbieter bleibt er bestehen.") },
            confirmButton = { TextButton({ graph.repository.remove(l.id); deleting = null }) { Text("Löschen") } }, dismissButton = { TextButton({ deleting = null }) { Text("Abbrechen") } },
        )
    }
    if (asking) ShareAsk { asking = false; asked = true }
    ShareOnce(asked || asking || chosen != null || naming != null || deleting != null)
}

/** Kennt ein verbundenes Gerät die Zugänge schon, wird einmal gefragt. Danach steht der Schalter bei den Anbieterzugängen. */
@Composable
fun ShareOnce(hidden: Boolean) {
    val graph = appGraph()
    val ring by graph.logins.ring.collectAsStateWithLifecycle()
    val family by graph.user.family.collectAsStateWithLifecycle()
    val peers by graph.sync.peers.collectAsStateWithLifecycle()
    var later by remember { mutableStateOf(false) }
    if (!hidden && !later && family.link != null && peers.any { it.version.isNotEmpty() } && ring?.let { it.shareMark == 0L && !it.apart && it.usable.isNotEmpty() } == true && graph.pin.managing) ShareAsk { later = true }
}

fun shareText(devices: List<String>): String {
    val how = "deine Anbieterzugänge mit Passwort, verschlüsselt über dein WLAN"
    val who = if (devices.isEmpty()) "Alle verbundenen Geräte bekommen $how." else "Diese Geräte bekommen $how:\n\n" + devices.joinToString("\n") { "• $it" }
    return who + "\n\nAlle Zugänge müssen beim selben Anbieter sein." + if (devices.isEmpty()) "" else " Stimmt die Liste nicht, beende zuerst den Abgleich und verbinde deine Geräte neu."
}

/** Die einzige Frage zum Verteilen. Sie nennt die Geräte, damit niemand Passwörter an eines schickt, das längst jemand anderem gehört. */
@Composable
fun ShareAsk(onClose: () -> Unit) {
    val graph = appGraph()
    val scope = rememberCoroutineScope()
    val peers by graph.sync.peers.collectAsStateWithLifecycle()
    fun answer(on: Boolean) { onClose(); scope.launch { withContext(Dispatchers.IO) { graph.logins.share(on) }; if (on) graph.sync.now() } }
    AlertDialog(
        onClose, title = { Text("Zugänge auf alle Geräte?") },
        text = {
            Text(shareText(peers.map { it.name }))
        },
        confirmButton = { TextButton({ answer(true) }) { Text("Ja, verteilen") } }, dismissButton = { TextButton({ answer(false) }) { Text("Nein") } },
    )
}

@Composable
fun AddLoginScreen(nav: NavViewModel) {
    val graph = appGraph()
    Column(Modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(24.dp), Arrangement.spacedBy(14.dp), Alignment.CenterHorizontally) {
        Text("Kopiere die Nachricht deines Anbieters zum neuen Zugang. Vor dem Speichern wird er geprüft.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        LoginForm("Hinzufügen", server = graph.repository.api?.credentials?.server.orEmpty()) { graph.repository.add(it); nav.back() }
    }
}

/** Läuft ein Zugang in den nächsten zwei Wochen ab? Dann welcher, und wann. */
@Composable
fun rememberExpiry(): Pair<String, Long>? {
    val graph = appGraph()
    val states by graph.repository.states.collectAsStateWithLifecycle()
    val ring by graph.logins.ring.collectAsStateWithLifecycle()
    val family by graph.user.family.whileSeen()
    if (family.active.child) return null
    val all = ring?.usable.orEmpty()
    return all.mapNotNull { l -> states[l.id]?.account?.expiresAt?.let { l to it } }.filter { (_, at) -> at - now() < 14 * DAY && at > family.expirySeen }
        .minByOrNull { it.second }?.let { (l, at) -> (if (all.size > 1) graph.repository.nameOf(l.id) else "Dein Zugang") to at }
}

fun expiryText(name: String, at: Long): String = ((at - now()).toDouble() / DAY).let { d ->
    when { d < 0 -> "$name ist abgelaufen"; d < 1 -> "$name läuft heute ab"; d < 2 -> "$name läuft morgen ab"; else -> "$name läuft in ${d.toInt()} Tagen ab" }
}

@Composable
internal fun ExpiryHint(name: String, at: Long, onOk: () -> Unit) {
    val shape = RoundedCornerShape(20.dp)
    Column(Modifier.padding(16.dp, 12.dp, 16.dp, 0.dp).fillMaxWidth().clip(shape).background(Glass).border(1.dp, Rim, shape).padding(start = 20.dp, end = 12.dp, top = 16.dp, bottom = 8.dp)) {
        Text(expiryText(name, at), style = MaterialTheme.typography.titleMedium)
        Text("Am ${date(at)}. Verlängern kannst du bei deinem Anbieter.", Modifier.padding(top = 4.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        TextButton(onOk, Modifier.align(Alignment.End)) { Text("Verstanden") }
    }
}

const val STILL_TITLE = "Schaust du noch?"
const val STILL_TEXT = "Hier wurde lange nichts mehr gedrückt. Ohne Antwort endet die Wiedergabe in drei Minuten, damit der Zugang für andere frei wird."

@Composable
fun StillAsk() {
    val graph = appGraph()
    val asking by graph.player.still.asking.collectAsStateWithLifecycle()
    if (asking) AlertDialog(
        { graph.player.still.touch() }, title = { Text(STILL_TITLE) }, text = { Text(STILL_TEXT) },
        confirmButton = { TextButton({ graph.player.still.touch() }) { Text("Weiterschauen") } }, dismissButton = { TextButton({ graph.player.still.touch(); graph.player.stop() }) { Text("Beenden") } },
    )
}

/** Auf der Anmeldeseite: Wer schon ein anderes Gerät eingerichtet hat, muss nichts eintippen. */
@Composable
fun LoginFromOthers() {
    val graph = appGraph()
    val scope = rememberCoroutineScope()
    val family by graph.user.family.collectAsStateWithLifecycle()
    val busy by graph.sync.busy.collectAsStateWithLifecycle()
    var joining by remember { mutableStateOf(false) }
    // Abgemeldet hat es vielleicht ein Elternteil: Ohne PIN kommen die Zugänge nicht zurück.
    val gate = rememberParentGate()
    var result by remember { mutableStateOf<String?>(null) }
    if (family.link == null) TextButton({ gate { joining = true } }) { Text("Von einem anderen Gerät übernehmen") }
    else {
        TextButton({ gate { scope.launch { result = fetchLogins(graph.logins, graph.sync) } } }, enabled = !busy) { Text(if (busy) "Suche deine Geräte …" else "Von verbundenen Geräten übernehmen") }
        Text(result ?: FETCH_HOW, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
    }
    if (joining) JoinDialog { joining = false }
}

const val FETCH_HOW = "Damit das geht, müssen die Zugänge auf dem anderen Gerät freigegeben sein: am Handy und PC unter „Einstellungen“ → „Anbieterzugänge“, am Fernseher unter „Einstellungen“ → „Zugänge auf allen Geräten“."

suspend fun fetchLogins(logins: app.meinplayer.data.LoginStore, sync: app.meinplayer.data.Sync): String {
    withContext(Dispatchers.IO) { logins.rejoin() }
    return if (sync.now().isEmpty()) "Gerade ist kein anderes Gerät erreichbar. Öffne dort die App." else FETCH_HOW
}
