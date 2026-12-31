package app.meinplayer.ui

import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.meinplayer.Graph
import app.meinplayer.data.Profile
import app.meinplayer.graph
import app.meinplayer.playback.Status
import kotlinx.coroutines.launch

/** „Beim Öffnen fragen, wer schaut“: Merkt sich, ob die Frage gerade dasteht. Drehen und Falten überlebt sie, einen Neustart der App nicht. */
class WhoAsks : ViewModel() {
    var open by mutableStateOf(false)
        private set
    /** Wann die App zuletzt aus dem Blick ging; null = sie wurde eben erst gestartet. */
    private var leftAt: Long? = null

    fun opened(graph: Graph) {
        val left = leftAt
        val f = graph.user.family.value
        if (left != null && (SystemClock.elapsedRealtime() - left < PAUSE || f.active.child)) return
        // Was läuft, wird nie unterbrochen: weder hier noch am Fernseher noch im Auto. Angehaltenes wartet auch über die Frage hinweg.
        val running = graph.player.guest.value != null || graph.player.state.value.let { it.item != null && (it.casting || it.status == Status.PLAYING || it.status == Status.LOADING) }
        if (f.askWho && !graph.remote && f.profiles.size > 1 && !running) open = true
    }
    fun left() { leftAt = SystemClock.elapsedRealtime() }
    fun done() { open = false }

    internal companion object { const val PAUSE = 10 * 60_000L }
}

/** Füllt den ganzen Bildschirm: Bis jemand geantwortet hat, ist vom vorigen Profil nichts zu sehen. */
@Composable
internal fun WhoScreen(asks: WhoAsks, nav: NavViewModel) {
    val graph = LocalContext.current.graph
    val activity = LocalActivity.current
    val family by graph.user.family.collectAsStateWithLifecycle()
    var asking by remember { mutableStateOf<Profile?>(null) }
    var stopping by remember { mutableStateOf<Profile?>(null) }
    fun go(p: Profile) { if (p.id != family.active.id) { nav.reset(); graph.switchProfile(p.id) }; asks.done(); graph.scope.launch { graph.player.onForeground() } }
    // Die Verbindung zum Fernseher meldet sich manchmal erst nach dem Start zurück.
    fun leave(p: Profile) { if (p.id != family.active.id && graph.player.state.value.let { it.casting && it.item != null }) stopping = p else go(p) }

    BackHandler { activity?.moveTaskToBack(true) }
    // Unter der PIN-Eingabe schienen die Gesichter sonst durch.
    Box(Modifier.fillMaxSize().graphicsLayer { alpha = if (asking != null) 0f else 1f }.safeDrawingPadding(), Alignment.Center) {
        Column(Modifier.widthIn(max = 480.dp).verticalScroll(rememberScrollState()).padding(vertical = 24.dp), Arrangement.spacedBy(24.dp), Alignment.CenterHorizontally) {
            BrandMark(Modifier.size(48.dp))
            Text("Wer schaut?", Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineMedium)
            Faces(family.profiles, null, 104.dp) { p -> if (!p.child && family.pin != null) asking = p else leave(p) }
            if (family.pin != null) Text("Für Erwachsene braucht es die Eltern-PIN.", Modifier.padding(horizontal = 24.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
        }
    }
    asking?.let { p -> PinSheet("Eltern-PIN", { asking = null }) { asking = null; leave(p) } }
    stopping?.let { p -> StopsThere(p, { stopping = null }) { stopping = null; go(p) } }
}
