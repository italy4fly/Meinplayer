package app.meinplayer.tv

import android.os.Bundle
import android.os.SystemClock
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.lifecycle.lifecycleScope
import app.meinplayer.graph
import app.meinplayer.playback.Status
import app.meinplayer.ui.MeinPlayerTheme
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

class TvActivity : ComponentActivity() {
    private val hub: TvHub by viewModels()
    private lateinit var picture: Picture
    private var leftAt = 0L

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        picture = Picture(this, graph)
        // Neu geöffnet, aber der Player lief noch: Auch dann kommt zuerst die Frage, wer schaut.
        if (hub.fresh && graph.user.family.value.profiles.size > 1) graph.player.stop()
        setContent { MeinPlayerTheme { TvRoot() } }
        lifecycleScope.launch {
            combine(graph.player.state, graph.player.expanded) { s, expanded -> expanded && s.item != null && (s.status == Status.PLAYING || s.status == Status.LOADING) }
                .distinctUntilChanged().collect { on ->
                    // Pausiert darf der Bildschirmschoner kommen; das schont auch das Panel.
                    if (on) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                }
        }
    }

    override fun onStart() {
        super.onStart()
        // Nach einigen Stunden sitzt vielleicht jemand anderes vor dem Fernseher.
        if (leftAt > 0 && SystemClock.elapsedRealtime() - leftAt > 3 * 3_600_000L) hub.askAgain(graph)
        graph.player.onForeground()
        graph.repository.refreshIfStale()
    }

    override fun onStop() {
        super.onStop()
        leftAt = SystemClock.elapsedRealtime()
        graph.player.onBackground()
        graph.user.flush()
    }
}
