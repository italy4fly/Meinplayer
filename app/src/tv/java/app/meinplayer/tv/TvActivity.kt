package app.meinplayer.tv

import android.media.AudioManager
import android.os.Bundle
import android.os.SystemClock
import android.view.KeyEvent
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.lifecycle.lifecycleScope
import app.meinplayer.graph
import app.meinplayer.playback.Status
import app.meinplayer.ui.IntroFilm
import app.meinplayer.ui.MeinPlayerTheme
import app.meinplayer.ui.WithIntro
import app.meinplayer.ui.introFor
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

class TvActivity : ComponentActivity() {
    private val hub: TvHub by viewModels()
    private lateinit var picture: Picture
    private var leftAt = 0L
    /** Nur beim ersten Einschalten: Wer später stumm schaltet, meint es so. */
    private var listened = false
    /** Links, während nichts gewählt ist. Android fragt dann gar nicht erst bei der Oberfläche nach. */
    var onLost: () -> Boolean = { false }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        picture = Picture(this, graph)
        // Neu geöffnet, aber der Player lief noch: Auch dann kommt zuerst die Frage, wer schaut.
        if (hub.fresh && graph.user.family.value.profiles.size > 1) graph.player.stop()
        val intro = introFor(graph, savedInstanceState)
        setContent { MeinPlayerTheme { WithIntro(intro, { IntroFilm(intro, it) }) { TvRoot() } } }
        lifecycleScope.launch {
            combine(graph.player.state, graph.player.expanded) { s, expanded -> expanded && s.item != null && (s.status == Status.PLAYING || s.status == Status.LOADING) }
                .distinctUntilChanged().collect { on ->
                    if (on && !listened) { listened = true; audible() }
                    // Pausiert darf der Bildschirmschoner kommen; das schont auch das Panel.
                    if (on) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                }
        }
    }

    /** Eine stumme Box lässt sich mit den Lautstärketasten oft nicht wecken, denn die regeln den Fernseher. Wer etwas einschaltet, will es hören. */
    private fun audible() {
        val audio = getSystemService(AudioManager::class.java)
        if (audio.isVolumeFixed) return
        val music = AudioManager.STREAM_MUSIC
        if (audio.isStreamMute(music)) audio.adjustStreamVolume(music, AudioManager.ADJUST_UNMUTE, 0)
        val max = audio.getStreamMaxVolume(music)
        // Nur bei null eingreifen, und leise: Manche Boxen zeigen hier die Lautstärke des Fernsehers, und es könnte Nacht sein.
        if (audio.getStreamVolume(music) == 0) audio.setStreamVolume(music, (max * 0.15f).toInt().coerceAtLeast(1), AudioManager.FLAG_SHOW_UI)
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean = keyCode == KeyEvent.KEYCODE_DPAD_LEFT && event?.repeatCount == 0 && onLost() || super.onKeyDown(keyCode, event)

    override fun onUserInteraction() { super.onUserInteraction(); graph.player.still.active() }

    override fun onStart() {
        super.onStart()
        // Nach einigen Stunden sitzt vielleicht jemand anderes vor dem Fernseher.
        if (leftAt > 0 && SystemClock.elapsedRealtime() - leftAt > 3 * 3_600_000L) hub.askAgain(graph)
        graph.player.onForeground()
        graph.repository.refreshIfStale()
        graph.sync.start()
        graph.finder?.visible?.value = true
    }

    override fun onStop() {
        super.onStop()
        leftAt = SystemClock.elapsedRealtime()
        graph.player.onBackground()
        graph.user.flush()
        graph.sync.stop()
        graph.finder?.visible?.value = false
    }
}
