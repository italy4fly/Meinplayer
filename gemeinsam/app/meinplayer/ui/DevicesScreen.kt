package app.meinplayer.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.meinplayer.KeepAwake
import app.meinplayer.V4
import app.meinplayer.ON_PC
import app.meinplayer.R
import app.meinplayer.appGraph
import app.meinplayer.data.Family
import app.meinplayer.data.Peer
import app.meinplayer.data.Profile
import app.meinplayer.data.Sync
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId

/** Ablauf beim Verbinden mit dem Code eines anderen Geräts. Handy, PC und Fernseher zeigen ihn verschieden an. */
class Joining(private val sync: Sync, private val family: () -> Family, private val scope: CoroutineScope) {
    enum class Step { CODE, SEARCHING, WHO, DONE }

    var step by mutableStateOf(Step.CODE)
        private set
    var error by mutableStateOf<String?>(null)
        private set
    /** Von diesem Profil muss jemand sagen, wer es auf den anderen Geräten ist. */
    var asked by mutableStateOf<Profile?>(null)
        private set
    var choices by mutableStateOf<List<Profile>>(emptyList())
        private set
    var from by mutableStateOf("")
        private set
    /** Hier gilt ab jetzt die Eltern-PIN der anderen. */
    var newPin by mutableStateOf(false)
        private set
    private var invitation: Sync.Invitation? = null
    private val same = LinkedHashMap<String, String>()
    private val settled = HashSet<String>()
    private var search: Job? = null

    fun submit(code: String) {
        if (step != Step.CODE) return
        val digits = code.filter { it in '0'..'9' }
        if (digits.length != 6) { error = "Der Code hat sechs Ziffern."; return }
        error = null
        step = Step.SEARCHING
        search = scope.launch {
            try {
                val i = sync.knock(digits)
                invitation = i
                from = i.from
                same.clear(); settled.clear()
                same.putAll(Sync.matches(family(), i.shared))
                next()
            } catch (e: Sync.JoinException) { error = e.message; step = Step.CODE }
        }
    }

    /** @param who Profil auf dem anderen Gerät; null = hier ist jemand, den es dort noch nicht gibt */
    fun answer(who: Profile?) {
        val p = asked ?: return
        if (who == null) settled += p.id else same[p.id] = who.id
        next()
    }

    private fun next() {
        val i = invitation ?: return
        for (p in family().profiles) {
            if (p.id in same || p.id in settled) continue
            choices = i.shared.profiles.filter { it.child == p.child && it.id !in same.values }
            if (choices.isEmpty()) { settled += p.id; continue }
            asked = p
            step = Step.WHO
            return
        }
        asked = null
        newPin = i.shared.pin != null && i.shared.pin != family().pin
        sync.join(i, same)
        step = Step.DONE
    }

    fun cancel() { search?.cancel() }
}

@Composable
fun rememberJoining(): Joining {
    val graph = appGraph()
    val scope = rememberCoroutineScope()
    return remember { Joining(graph.sync, { graph.user.family.value }, scope) }
}

val SYNC_INTRO = "Favoriten, „Weiterschauen“, Avatare${if (ON_PC) " und Freigaben" else ", Freigaben, Spielstände und Spielzeit"} sind dann auf allen Geräten gleich. Der Abgleich läuft verschlüsselt in deinem WLAN, ganz ohne Internet-Konto."
const val SYNC_ACCOUNT = "Anbieterzugänge werden nur weitergegeben, wenn das jemand ausdrücklich erlaubt hat. Hat es ein verbundenes Gerät schon erlaubt, gilt das auch für die Zugänge dieses Geräts."
const val SYNC_WHERE = "Öffne auf dem anderen Gerät „Einstellungen“ → „Geräte abgleichen“ → „Code eingeben“."
/** Nur ein Gerät ohne Kopplung gibt Codes ein. Ist das andere schon verbunden, geht es nur umgekehrt. */
const val SYNC_REVERSE = "Steht dort „Weiteres Gerät verbinden“? Dann tippe darauf und gib den Code hier ein."
const val SYNC_LEAVE = "Steht dort „Weiteres Gerät verbinden“? Dann wähle dort zuerst „Abgleich beenden“, danach erscheint „Code eingeben“."
const val SYNC_CODE = "Den Code findest du auf dem anderen Gerät unter „Einstellungen“ → „Geräte abgleichen“ → „Code zeigen“. Ist es schon mit anderen verbunden, heisst es dort „Weiteres Gerät verbinden“."
const val SYNC_WHEN = "Sonst von selbst, sobald MeinPlayer auf zwei Geräten gleichzeitig offen ist, im selben WLAN"
const val SYNC_STAYS = "Die Fernbedienung gibt auch weiter, wenn ihr Bildschirm dunkel ist."
/** @param stays eine Fernbedienung ist dabei, die auch mit dunklem Bildschirm antwortet */
fun syncWhen(stays: Boolean) = if (stays) "$SYNC_WHEN. $SYNC_STAYS" else SYNC_WHEN
const val SYNC_LAPSED = "Dieser Code gilt nicht mehr."

fun almost(name: String) = "$name kennt den Code. Fragt es dort nach einem Profil, beantworte das jetzt."
fun joined(name: String) = "$name ist dabei. Ab jetzt gleichen sich beide von selbst ab."
fun newPin(from: String) = "Hier gilt jetzt die Eltern-PIN von „$from“."

const val TELL_TITLE = "Anderen Geräten zeigen, was hier läuft"
const val TELL_TEXT = "Ausgeschaltet sehen sie nur, dass etwas läuft, aber nicht was."

/** "gerade eben", "vor 5 Min.", … Ab einem Tag zählt der Kalender: Vorgestern um 23 Uhr ist nicht gestern. */
fun ago(at: Long, now: Long, zone: ZoneId = ZoneId.systemDefault()): String {
    val min = (now - at) / 60_000
    fun day(t: Long) = Instant.ofEpochMilli(t).atZone(zone).toLocalDate().toEpochDay()
    val days = day(now) - day(at)
    return when {
        min < 2 -> "gerade eben"
        min < 60 -> "vor $min Min."
        // Endet die Sommerzeit, hat der Tag 25 Stunden.
        min < 24 * 60 || days < 1 -> "vor ${min / 60} Std."
        days == 1L -> "gestern"
        else -> "vor $days Tagen"
    }
}

@Composable
fun rememberMillis(): Long { val now by produceState(System.currentTimeMillis()) { while (true) { delay(20_000); value = System.currentTimeMillis() } }; return now }

@Composable
fun syncSummary(): String {
    val graph = appGraph()
    val family by graph.user.family.collectAsStateWithLifecycle()
    val peers by graph.sync.peers.collectAsStateWithLifecycle()
    return if (family.link == null) "Favoriten und „Weiterschauen“ auf allen Geräten gleich" else peers.maxOfOrNull { it.at }?.let { "Eingeschaltet · zuletzt ${ago(it, rememberMillis())}" } ?: "Eingeschaltet"
}

fun Peer.seen(now: Long) = "Abgeglichen ${ago(maxOf(at, 0), maxOf(now, at))}" + when {
    version.isEmpty() -> " · braucht noch das Update auf 3.2"
    behind -> " · braucht das Update auf 4.8, damit Spielstände, Spielzeit und Kinderradio mitgehen"
    else -> ""
}

/** Dieses Gerät könnte beim [app.meinplayer.data.Spielbuch] mitmachen, hat aber noch eine Version vor 4.8. Den PC gibt es nur bis 3.2, und er braucht es nicht. */
val Peer.behind get() = !ON_PC && book == 0 && version.split('.').map { it.toIntOrNull() ?: 0 }.let { v -> v[0] == 4 && v.getOrElse(1) { 0 } < 8 }

/** 123456 → 123 456 */
fun spaced(code: String) = code.take(3) + " " + code.drop(3)

@Composable
fun DevicesScreen() {
    val graph = appGraph()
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
    // Mit dem Code kommt ein fremdes Gerät an alle Profile und vielleicht an die Zugänge: Das ist Sache der Eltern.
    val gate = rememberParentGate()

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 32.dp)) {
        if (family.link == null) {
            Column(Modifier.padding(16.dp), Arrangement.spacedBy(12.dp)) {
                Text("Ein Profil, alle Geräte", style = MaterialTheme.typography.headlineSmall)
                Text(SYNC_INTRO, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(SYNC_ACCOUNT, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Button({ gate { joining = true } }, Modifier.fillMaxWidth().padding(top = 8.dp)) { Text("Code eingeben") }
                if (sync.canHost) {
                    OutlinedButton({ gate { hosting = true } }, Modifier.fillMaxWidth()) { Text("Code auf diesem Gerät zeigen") }
                    Text("Beginne auf einem Gerät mit „Code zeigen“ und gib ihn auf dem anderen ein. Weitere Geräte kommen danach auf dieselbe Weise dazu.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else Text("Ein Handy, die Fernbedienung oder der Fernseher zeigt den Code. $SYNC_CODE", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        } else {
            Group("Verbundene Geräte") {
                if (peers.isEmpty()) Text("Noch hat sich kein Gerät gemeldet.", Modifier.padding(16.dp, 12.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                peers.forEach { p ->
                    Column(Modifier.fillMaxWidth().padding(16.dp, 10.dp)) {
                        Text(p.name, style = MaterialTheme.typography.bodyLarge)
                        Text(p.seen(now), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            Group("Abgleich") {
                Entry("Jetzt abgleichen", if (busy) "Suche deine Geräte …" else result ?: syncWhen(graph.remote || peers.any { it.stays > 0 })) {
                    if (!busy) scope.launch { result = sync.now().let { if (it.isEmpty()) "Gerade ist kein anderes Gerät erreichbar. Öffne dort die App." else "Abgeglichen mit ${it.sorted().joinToString(", ")}" } }
                }
                if (sync.canHost) Entry("Weiteres Gerät verbinden", "Zeigt einen Code") { gate { hosting = true } }
                else Text("Weitere Geräte verbindest du mit dem Code vom Handy, von der Fernbedienung oder vom Fernseher.", Modifier.padding(16.dp, 12.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (V4 && !graph.remote) Toggle(TELL_TITLE, TELL_TEXT, family.tellOthers) { graph.user.tellOthers(it) }
                Entry("Abgleich beenden", "Die Profile bleiben auf diesem Gerät, wie sie sind") { leaving = true }
            }
        }
    }
    ShareOnce(hosting || joining)
    if (hosting) HostDialog { hosting = false }
    if (joining) JoinDialog { joining = false }
    if (leaving) AlertDialog(
        { leaving = false }, title = { Text("Abgleich beenden?") }, text = { Text("Dieses Gerät macht dann für sich allein weiter. Deine Profile und Favoriten bleiben überall erhalten.") },
        confirmButton = { TextButton({ leaving = false; sync.leave() }) { Text("Beenden") } }, dismissButton = { TextButton({ leaving = false }) { Text("Abbrechen") } },
    )
}

@Composable
private fun HostDialog(onClose: () -> Unit) {
    val sync = appGraph().sync
    val code by sync.code.collectAsStateWithLifecycle()
    val joined by sync.joined.collectAsStateWithLifecycle()
    val lapsed by sync.lapsed.collectAsStateWithLifecycle()
    val peers by sync.peers.collectAsStateWithLifecycle()
    val linked = remember { sync.linked }
    val done = peers.any { it.id == joined?.id }
    LaunchedEffect(Unit) { sync.host() }
    DisposableEffect(Unit) { onDispose { sync.stopHosting() } }
    if (!done && !lapsed) KeepAwake()
    AlertDialog(
        onClose, title = { Text(if (code != null || joined == null) "Code für das andere Gerät" else if (done) "Verbunden" else "Fast fertig") },
        text = {
            Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(16.dp), Alignment.CenterHorizontally) {
                val c = code
                if (c != null) {
                    Text(spaced(c), Modifier.semantics { contentDescription = "Code " + c.toList().joinToString(" ") }, style = MaterialTheme.typography.displayMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary, maxLines = 1)
                    Text(SYNC_WHERE, textAlign = TextAlign.Center)
                    Text(if (linked) SYNC_LEAVE else SYNC_REVERSE, textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else if (joined != null) {
                    if (done) AppIcon(R.drawable.ic_check, null, Modifier.size(48.dp), MaterialTheme.colorScheme.primary) else Spinner()
                    joined?.let { Text(if (done) joined(it.name) else almost(it.name), Modifier.semantics { liveRegion = LiveRegionMode.Polite }, textAlign = TextAlign.Center) }
                } else if (lapsed) {
                    Text(SYNC_LAPSED, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, textAlign = TextAlign.Center)
                    Button({ sync.host() }) { Text("Neuer Code") }
                } else Spinner()
            }
        },
        confirmButton = { TextButton(onClose) { Text(if (joined != null) "Fertig" else "Abbrechen") } },
    )
}

@Composable
internal fun JoinDialog(onClose: () -> Unit) {
    val joining = rememberJoining()
    var text by remember { mutableStateOf("") }
    fun close() { joining.cancel(); onClose() }
    AlertDialog(
        ::close,
        title = { Text(when (joining.step) { Joining.Step.WHO -> "Wer ist „${joining.asked?.name}“?"; Joining.Step.DONE -> "Verbunden"; else -> "Code eingeben" }) },
        text = {
            Column(Modifier.fillMaxWidth().then(if (joining.step == Joining.Step.WHO) Modifier.verticalScroll(rememberScrollState()) else Modifier), Arrangement.spacedBy(12.dp)) {
                when (joining.step) {
                    Joining.Step.CODE -> {
                        Text(SYNC_CODE)
                        OutlinedTextField(
                            text, { v -> text = v.filter { it in '0'..'9' }.take(6) }, Modifier.fillMaxWidth(), label = { Text("Sechs Ziffern") }, singleLine = true, colors = fieldColors(), isError = joining.error != null,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done), keyboardActions = KeyboardActions(onDone = { joining.submit(text) }),
                        )
                        joining.error?.let { Text(it, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, color = MaterialTheme.colorScheme.error) }
                    }
                    Joining.Step.SEARCHING -> Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) { Spinner(Modifier.size(28.dp), strokeWidth = 3.dp); Text("Suche das andere Gerät …") }
                    Joining.Step.WHO -> {
                        Text("So heisst ein Profil auf diesem Gerät. Gehört es zu jemandem von „${joining.from}“, werden beide zusammengelegt.")
                        joining.choices.forEach { p -> Who(p, p.name) { joining.answer(p) } }
                        joining.asked?.let { p -> Who(p, "Jemand anderes, als eigenes Profil behalten") { joining.answer(null) } }
                    }
                    Joining.Step.DONE -> { Text("Dieses Gerät gleicht sich jetzt mit „${joining.from}“ ab. Ab jetzt geht das von selbst."); if (joining.newPin) Text(newPin(joining.from)) }
                }
            }
        },
        confirmButton = {
            when (joining.step) {
                Joining.Step.CODE -> TextButton({ joining.submit(text) }, enabled = text.length == 6) { Text("Verbinden") }
                Joining.Step.DONE -> TextButton(::close) { Text("Fertig") }
                else -> TextButton(::close) { Text("Abbrechen") }
            }
        },
        dismissButton = { if (joining.step == Joining.Step.CODE) TextButton(::close) { Text("Abbrechen") } },
    )
}

@Composable
private fun Who(profile: Profile, label: String, onClick: () -> Unit) = OutlinedButton(onClick, Modifier.fillMaxWidth()) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) { Avatar(profile, 36.dp); Text(label) }
}
