package app.meinplayer.ui

import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.border
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import app.meinplayer.BuildConfig
import app.meinplayer.HomeRole
import app.meinplayer.R
import app.meinplayer.Reach
import app.meinplayer.SmartHome
import app.meinplayer.Vermittler
import app.meinplayer.data.Tv
import app.meinplayer.graph
import app.meinplayer.playback.PlayState
import kotlinx.coroutines.delay

/** Beim ersten Start zwei Fragen: welcher Fernseher, und ob die App von selbst erscheinen soll. Danach nur noch Tasten. */
@Composable
fun RemoteRoot(play: PlayState) {
    val graph = LocalContext.current.graph
    val family by graph.user.family.collectAsStateWithLifecycle()
    val home = rememberHomeRole()
    // Hinter dem Startbildschirm gibt es nichts, wohin Zurück führen könnte.
    BackHandler(home) { }
    when {
        family.tv == null -> ChooseTvScreen()
        !family.controlAsked && family.tv?.audioOnly == false -> ControlScreen()
        !family.startAsked && !home -> AutoStartScreen()
        else -> { MainScreen(play, covered = false); ReachAsk(play) }
    }
}

@Composable
private fun rememberHomeRole(): Boolean {
    val context = LocalContext.current
    var home by remember { mutableStateOf(HomeRole.held(context)) }
    LifecycleResumeEffect(Unit) { home = HomeRole.held(context); onPauseOrDispose { } }
    return home
}

@Composable
internal fun SetupPage(icon: Int, title: String, text: String, content: @Composable () -> Unit) = Column(
    Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(24.dp),
    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
) {
    AppIcon(icon, null, Modifier.size(64.dp), quietAccent)
    Text(title, style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
    Text(text, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
    content()
    PoweredBy()
}

@Composable
private fun ChooseTvScreen() {
    val graph = LocalContext.current.graph
    SetupPage(R.drawable.ic_tv, "Welcher Fernseher?", "Alles, was du auswählst, läuft danach sofort dort. Ändern kannst du das jederzeit oben auf der Fernbedienung.") {
        TvList(null) { graph.user.setTv(it) }
    }
}

@Composable
private fun TvList(selected: Tv?, onSelect: (Tv) -> Unit) {
    val context = LocalContext.current
    val cast = context.graph.cast
    val found by cast.found.collectAsStateWithLifecycle()
    var waited by remember { mutableStateOf(false) }
    val owner = LocalLifecycleOwner.current
    LaunchedEffect(owner) {
        // Weggelegt sucht sie nicht weiter: Das kostete die ganze Nacht Akku.
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            cast.discover(true)
            delay(10_000)
            waited = true
            while (true) { delay(20_000); cast.discover(true) }
        }
    }
    val shape = RoundedCornerShape(RoundCard)
    Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp)) {
        // Der eingestellte Fernseher bleibt sichtbar, auch wenn er gerade aus ist.
        val all = if (selected == null || found.any { it.id == selected.id }) found else listOf(selected) + found
        all.forEach { tv ->
            val chosen = tv.id == selected?.id
            Row(
                Modifier.fillMaxWidth().pressable(shape) { onSelect(tv) }.background(MaterialTheme.colorScheme.surfaceContainerHigh)
                    .border(1.dp, if (chosen) OnStage else Hairline, shape).padding(16.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                AppIcon(if (tv.audioOnly) R.drawable.ic_volume else R.drawable.ic_tv, null, tint = quietAccent)
                Column(Modifier.weight(1f)) {
                    Text(tv.name, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    val detail = when { chosen && found.none { it.id == tv.id } -> "Gerade nicht gefunden"; tv.audioOnly -> "Lautsprecher, nur Ton"; else -> tv.model }
                    if (detail != null) Text(detail, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (chosen) AppIcon(R.drawable.ic_check, "Ausgewählt")
            }
        }
        if (found.isEmpty() && waited) Text(
            "Kein Gerät gefunden. Prüfe, ob der Fernseher oder Chromecast eingeschaltet ist und beide im selben WLAN sind (nicht im Gäste-WLAN).",
            Modifier.fillMaxWidth().padding(vertical = 8.dp), textAlign = TextAlign.Center,
        )
        Row(Modifier.align(Alignment.CenterHorizontally).padding(8.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
            Text("Suche im WLAN …", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        TextButton({ HomeRole.open(context, Settings.ACTION_WIFI_SETTINGS) }, Modifier.align(Alignment.CenterHorizontally)) { Text("WLAN einstellen") }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TvSheet(onClose: () -> Unit) {
    val graph = LocalContext.current.graph
    val family by graph.user.family.collectAsStateWithLifecycle()
    GlassSheet(onClose, sheetState = rememberModalBottomSheetState(true)) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 24.dp), Arrangement.spacedBy(16.dp)) {
            Text("Auf welchem Fernseher?", style = MaterialTheme.typography.titleLarge)
            TvList(family.tv) { onClose(); graph.player.chooseTv(it) }
        }
    }
}

@Composable
private fun AutoStartScreen() {
    val graph = LocalContext.current.graph
    SetupPage(
        R.drawable.ic_remote, "Immer gleich da",
        "Wird die Fernbedienung zum Startbildschirm, erscheint sie von selbst: nach dem Entsperren, nach dem Einschalten und bei jedem Wisch nach Hause.\n\nIn den Einstellungen der App kannst du das jederzeit zurücknehmen.",
    ) {
        AutoStartButton(Modifier.fillMaxWidth().height(56.dp))
        TextButton({ graph.user.startAsked() }) { Text("Später") }
    }
}

@Composable
private fun AutoStartButton(modifier: Modifier = Modifier) {
    val request = rememberHomeRequest()
    Button(request, modifier) { Text("Als Startbildschirm festlegen") }
}

/** Fragt über Androids eigenen Dialog. Kommt der nicht mehr, weil schon zweimal abgelehnt wurde, helfen die Einstellungen. */
@Composable
private fun rememberHomeRequest(): () -> Unit {
    val context = LocalContext.current
    var askedAt by remember { mutableStateOf(0L) }
    val dialog = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        if (!HomeRole.held(context) && System.currentTimeMillis() - askedAt < 700) HomeRole.openSettings(context)
    }
    return {
        askedAt = System.currentTimeMillis()
        val intent = HomeRole.request(context)
        if (intent == null || runCatching { dialog.launch(intent) }.isFailure) HomeRole.openSettings(context)
    }
}

/**
 * Öffnet Google Home. Davor wird einmal erklärt, wie man zurückkommt. Solange die Fernbedienung nicht der Startbildschirm ist,
 * führte die Geste nach Hause woandershin – dann kommt zuerst das Angebot, das zu ändern.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SmartHomeDoor(onClose: () -> Unit) {
    val activity = LocalActivity.current ?: return
    val graph = activity.graph
    val family by graph.user.family.collectAsStateWithLifecycle()
    val home = rememberHomeRole()
    val straight = remember { home && family.returnShown }
    LaunchedEffect(Unit) { if (straight) { SmartHome.open(activity); onClose() } }
    if (straight) return
    GlassSheet(onClose, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(start = 24.dp, end = 24.dp, bottom = 32.dp), Arrangement.spacedBy(16.dp), Alignment.CenterHorizontally) {
            AppIcon(R.drawable.ic_home, null, Modifier.size(48.dp), quietAccent)
            Text("So kommst du zurück", style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
            Text(
                if (home) "Wische in Google Home vom unteren Rand nach oben oder drücke die Home-Taste. Schon ist die Fernbedienung wieder da.\n\nGeht der Bildschirm aus, kommt sie von selbst zurück."
                else "Mache die Fernbedienung zum Startbildschirm. Dann bringt dich ein Wisch vom unteren Rand nach oben immer direkt hierher zurück.",
                color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center,
            )
            val go = { if (home) graph.user.returnShown(); onClose(); SmartHome.open(activity) }
            if (home) Button(go, Modifier.fillMaxWidth().height(56.dp)) { Text("Google Home öffnen") }
            else {
                AutoStartButton(Modifier.fillMaxWidth().height(56.dp))
                TextButton(go) { Text("Trotzdem öffnen") }
            }
        }
    }
}

/** Abschnitt in den Einstellungen; hier geht es auch wieder hinaus. */
@Composable
fun RemoteSettings() {
    val context = LocalContext.current
    val family by context.graph.user.family.collectAsStateWithLifecycle()
    val home = rememberHomeRole()
    val request = rememberHomeRequest()
    var choosing by remember { mutableStateOf(false) }
    var linking by remember { mutableStateOf(false) }
    val control = family.controls[family.tv?.id]
    Group("Fernbedienung") {
        Entry("Fernseher", family.tv?.name ?: "Noch keiner gewählt") { choosing = true }
        if (family.tv != null) Entry(
            "Lautstärke und Ausschalten", if (control != null) "Eingerichtet über ${control.name}" else "Antippen, um sie direkt am Fernseher zu steuern",
        ) { linking = true }
        Entry(
            "Automatisch starten",
            if (home) "An – die Fernbedienung ist der Startbildschirm. Antippen, um wieder den normalen zu wählen." else "Aus – antippen, damit sie nach dem Entsperren von selbst erscheint",
        ) { if (home) HomeRole.openSettings(context) else request() }
        Entry("WLAN", "Muss dasselbe sein wie beim Fernseher") { HomeRole.open(context, Settings.ACTION_WIFI_SETTINGS) }
        if (family.link != null) ReachEntry()
        Entry("Displaysperre", "Tippe dort auf „Displaysperre“ und wähle „Keine“: Dann ist die Fernbedienung ohne Wischen und PIN sofort da") { HomeRole.open(context, Settings.ACTION_SECURITY_SETTINGS) }
        Entry("Android-Einstellungen", null) { HomeRole.open(context, Settings.ACTION_SETTINGS) }
    }
    if (choosing) TvSheet { choosing = false }
    if (linking) ControlSheet { linking = false }
}

internal const val REACH_LOCKED = "Nach einem Neustart musst du das Gerät zuerst einmal entsperren."
internal const val REACH_TITLE = "Weitergeben bei dunklem Bildschirm"

/** Was in den Einstellungen dazu steht. */
internal fun Reach.words() = when (this) {
    Reach.FORBIDDEN -> "Aus – Android hat dieser App verboten, im Hintergrund zu arbeiten. Antippen und dort beim Akku die Einschränkung aufheben."
    Reach.STOPPED -> "Unterbrochen – Android hat es beendet. Antippen, um es wieder einzuschalten."
    Reach.CHARGING -> "An – am Ladekabel zuverlässig. Im Akkubetrieb kann Android es unterbrechen. Antippen, um auch das zu erlauben."
    Reach.ALWAYS -> "An, auch im Akkubetrieb. Am zuverlässigsten ist es am Ladekabel."
}

@Composable
private fun ReachEntry() {
    val context = LocalContext.current
    val on by Vermittler.on.collectAsStateWithLifecycle()
    var allowed by remember { mutableStateOf(Vermittler.unlimited(context)) }
    var forbidden by remember { mutableStateOf(Vermittler.forbidden(context)) }
    var locked by remember { mutableStateOf(Vermittler.locked(context)) }
    LifecycleResumeEffect(Unit) { allowed = Vermittler.unlimited(context); locked = Vermittler.locked(context); forbidden = Vermittler.forbidden(context); onPauseOrDispose { } }
    val reach = Reach.of(forbidden, on, allowed)
    Entry(REACH_TITLE, reach.words() + if (locked && (reach == Reach.CHARGING || reach == Reach.ALWAYS)) " $REACH_LOCKED" else "") {
        when (reach) {
            Reach.FORBIDDEN -> Vermittler.openApp(context)
            Reach.STOPPED -> Vermittler.tend(context)
            Reach.CHARGING -> Vermittler.askUnlimited(context)
            Reach.ALWAYS -> HomeRole.open(context, Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
        }
    }
}

/** Einmal gefragt, sobald Geräte verbunden sind und die Tasten zu sehen sind, aber nie, solange etwas läuft: Dann will jemand die Fernbedienung benutzen. */
@Composable
private fun ReachAsk(play: PlayState) {
    val context = LocalContext.current
    val graph = context.graph
    val nav = viewModel<NavViewModel>()
    val family by graph.user.family.collectAsStateWithLifecycle()
    if (!BuildConfig.REMOTE || family.link == null || family.reachAsked || play.item != null || nav.tab != Tab.HOME || nav.stack.isNotEmpty()) return
    if (remember { Vermittler.unlimited(context) }) return
    AlertDialog(
        { graph.user.reachAsked() }, title = { Text("Auch im Akkubetrieb weitergeben?") },
        text = { Text("Diese Fernbedienung gibt Spielstände und Profile an deine anderen Geräte weiter, auch wenn ihr Bildschirm dunkel ist. Ohne Ladekabel schaltet Android das nach einer Weile vielleicht ab. Erlaubst du es, braucht sie etwas mehr Akku.\n\nÄndern kannst du das jederzeit in den Einstellungen.") },
        confirmButton = { TextButton({ graph.user.reachAsked(); Vermittler.askUnlimited(context) }) { Text("Erlauben") } },
        dismissButton = { TextButton({ graph.user.reachAsked() }) { Text("Nein") } },
    )
}

/** Beim ersten Start kommt man sonst nicht ins WLAN: Die App ist der Startbildschirm. */
@Composable
internal fun HomeRoleButton() { val context = LocalContext.current; TextButton({ HomeRole.open(context, Settings.ACTION_WIFI_SETTINGS) }) { Text("WLAN einstellen") } }
