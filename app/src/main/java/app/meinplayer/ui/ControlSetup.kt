package app.meinplayer.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.meinplayer.R
import app.meinplayer.core.SamsungInfo
import app.meinplayer.core.TvKey
import app.meinplayer.core.TvProblem
import app.meinplayer.data.TvControl
import app.meinplayer.graph
import app.meinplayer.playback.GoogleTvPairing
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

private const val WHY = "Google Cast kann den Ton und den Strom deines Fernsehers nicht schalten. Darum verbindet sich die Fernbedienung einmal direkt mit ihm."

@Composable
internal fun ControlScreen() {
    val graph = LocalContext.current.graph
    SetupPage(R.drawable.ic_volume, "Lautstärke und Ausschalten", WHY) { ControlSetup("Später") { graph.user.controlAsked() } }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ControlSheet(onClose: () -> Unit) = ModalBottomSheet(onClose, sheetState = rememberModalBottomSheetState(true), containerColor = MaterialTheme.colorScheme.surfaceContainer) {
    Column(
        Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).imePadding().padding(horizontal = 20.dp).padding(bottom = 24.dp),
        Arrangement.spacedBy(16.dp), Alignment.CenterHorizontally,
    ) {
        Text("Lautstärke und Ausschalten", style = MaterialTheme.typography.titleLarge)
        Text(WHY, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
        ControlSetup("Schliessen", onClose)
    }
}

private sealed interface Step {
    data object Search : Step
    data class Choose(val found: List<SamsungInfo>) : Step
    data class Allow(val name: String) : Step
    /** @param pairing der eingetippte Code wird noch geprüft; so lange muss die Verbindung offen bleiben */
    data class ShowCode(val pairing: GoogleTvPairing? = null) : Step
    data class Code(val pairing: GoogleTvPairing, val error: String? = null) : Step
    data class Failed(val text: String) : Step
    data class Done(val name: String) : Step
}

/** Sucht den Samsung-Fernseher; findet sich keiner, geht es über Google TV. */
@Composable
private fun ControlSetup(later: String, onClose: () -> Unit) {
    val graph = LocalContext.current.graph
    val links = graph.buttons.links
    val scope = rememberCoroutineScope()
    val family by graph.user.family.collectAsStateWithLifecycle()
    val found by graph.cast.found.collectAsStateWithLifecycle()
    val tv = family.tv ?: return
    val host = found.firstOrNull { it.id == tv.id }?.host ?: tv.host
    var step by remember { mutableStateOf<Step>(Step.Search) }
    var search by remember { mutableIntStateOf(0) }
    var work by remember { mutableStateOf<Job?>(null) }
    val soft = MaterialTheme.colorScheme.onSurfaceVariant

    // Verlassen heißt auch: Der Code auf dem Fernseher verschwindet.
    val pairing = when (val s = step) { is Step.Code -> s.pairing; is Step.ShowCode -> s.pairing; else -> null }
    DisposableEffect(pairing) { onDispose { pairing?.close() } }

    fun attempt(block: suspend () -> Step) {
        work?.cancel()
        work = scope.launch {
            step = try { block() } catch (e: CancellationException) { throw e } catch (e: Exception) {
                Step.Failed(when ((e as? TvProblem)?.reason) {
                    TvProblem.Reason.NOT_ALLOWED -> "Der Fernseher hat nicht zugestimmt. Kommt keine Frage mehr, erlaube „Fernbedienung“ am Samsung unter Einstellungen → Verbindung → Gerätemanager (Externes Gerät) → Geräteliste."
                    else -> "Keine Antwort. Prüfe, ob das Gerät eingeschaltet und im selben WLAN ist."
                })
            }
        }
    }
    fun save(control: TvControl): Step { graph.user.setControl(tv.id, control); return Step.Done(control.name) }
    fun samsung(info: SamsungInfo) { step = Step.Allow(info.name); attempt { save(links.allow(info)) } }
    fun google() { val address = host ?: return; step = Step.ShowCode(); attempt { Step.Code(links.pair(tv, address)) } }

    LaunchedEffect(search) { step = Step.Search; attempt { Step.Choose(links.samsungs()) } }

    @Composable fun Waiting(text: String) = Row(Modifier.padding(8.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
        Text(text, Modifier.weight(1f, false))
    }
    @Composable fun Google() { if (host != null) TextButton({ google() }) { Text("Über ${tv.name} mit Code verbinden", textAlign = TextAlign.Center) } }

    when (val now = step) {
        Step.Search -> Waiting("Suche den Samsung-Fernseher. Er muss eingeschaltet sein …")
        is Step.Choose -> {
            val shape = RoundedCornerShape(16.dp)
            now.found.forEach { info ->
                Row(
                    Modifier.fillMaxWidth().pressable(shape) { samsung(info) }.background(MaterialTheme.colorScheme.surfaceContainerHigh).border(1.dp, Hairline, shape).padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    AppIcon(R.drawable.ic_tv, null, tint = MaterialTheme.colorScheme.primary)
                    Column(Modifier.weight(1f)) {
                        Text(info.name, style = MaterialTheme.typography.titleMedium)
                        Text(info.model ?: "Samsung", style = MaterialTheme.typography.bodyMedium, color = soft)
                    }
                }
            }
            if (now.found.isEmpty()) Text("Kein Samsung-Fernseher gefunden. Schalte ihn ein und prüfe, ob er selbst im WLAN ist: Einstellungen → Verbindung → Netzwerk.", color = MaterialTheme.colorScheme.primary, textAlign = TextAlign.Center)
            FilledTonalButton({ search++ }, Modifier.height(48.dp)) { Text("Nochmal suchen") }
            Google()
        }
        is Step.Allow -> Waiting("Schau auf den Fernseher und wähle dort „Zulassen“.")
        is Step.ShowCode -> Waiting(if (now.pairing != null) "Code wird geprüft …" else "${tv.name} zeigt gleich einen Code …")
        is Step.Code -> {
            var code by remember(now.pairing) { mutableStateOf("") }
            fun send() {
                if (code.length != 6) return
                val sent = code
                // Ein Code gilt nur für einen Versuch.
                step = Step.ShowCode(now.pairing)
                attempt {
                    try { save(now.pairing.finish(sent)) } catch (e: TvProblem) {
                        if (e.reason != TvProblem.Reason.WRONG_CODE) throw e
                        Step.Code(links.pair(tv, host ?: throw e), "Das war nicht der richtige Code. Auf dem Fernseher steht jetzt ein neuer.")
                    }
                }
            }
            Text("Tippe den Code ein, der auf dem Fernseher steht.", textAlign = TextAlign.Center)
            OutlinedTextField(
                code, { code = it.uppercase().filter { c -> c in '0'..'9' || c in 'A'..'F' }.take(6) }, Modifier.fillMaxWidth(), label = { Text("Code") }, singleLine = true,
                isError = now.error != null, supportingText = now.error?.let { { Text(it) } },
                keyboardOptions = KeyboardOptions(KeyboardCapitalization.Characters, false, KeyboardType.Ascii, ImeAction.Done), keyboardActions = KeyboardActions { send() },
            )
            Button({ send() }, Modifier.fillMaxWidth().height(52.dp), enabled = code.length == 6) { Text("Verbinden") }
        }
        is Step.Failed -> {
            Text(now.text, color = MaterialTheme.colorScheme.primary, textAlign = TextAlign.Center)
            FilledTonalButton({ search++ }, Modifier.height(48.dp)) { Text("Nochmal versuchen") }
            Google()
        }
        is Step.Done -> {
            var problem by remember { mutableStateOf<String?>(null) }
            LaunchedEffect(Unit) { graph.buttons.problems.collect { problem = it } }
            Text("Verbunden mit ${now.name}. Probier es gleich aus:", textAlign = TextAlign.Center)
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                FilledTonalButton({ problem = null; graph.buttons.press(TvKey.VOLUME_DOWN) }, Modifier.weight(1f).height(56.dp)) { Text("Leiser") }
                FilledTonalButton({ problem = null; graph.buttons.press(TvKey.VOLUME_UP) }, Modifier.weight(1f).height(56.dp)) { Text("Lauter") }
            }
            problem?.let { Text(it, color = MaterialTheme.colorScheme.primary, textAlign = TextAlign.Center) }
            Button({ graph.user.controlAsked(); onClose() }, Modifier.fillMaxWidth().height(52.dp)) { Text("Klappt, fertig") }
            TextButton({ search++ }) { Text("Klappt nicht, anders verbinden") }
        }
    }
    if (step !is Step.Done) TextButton(onClose) { Text(later) }
}
