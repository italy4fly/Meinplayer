package app.meinplayer.ui

import app.meinplayer.sinceBoot
import kotlinx.coroutines.delay
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.WindowPlacement
import androidx.compose.ui.window.WindowPosition
import androidx.compose.ui.window.WindowState
import app.meinplayer.Graph
import java.awt.Rectangle

/** Das Fenster und seine Tasten. */
class Shell(private val window: WindowState) {
    enum class Mode { NORMAL, FULL, SMALL }

    var mode by mutableStateOf(Mode.NORMAL); private set
    val fullscreen get() = mode == Mode.FULL
    /** Kleines Bild über allen anderen Fenstern. */
    val small get() = mode == Mode.SMALL
    /** null = gerade unterwegs */
    private var arranged: Mode? = Mode.NORMAL

    /** Wie das gewöhnliche Fenster zuletzt aussah. */
    var size = window.size; private set
    var position = window.position; private set
    var placement = window.placement; private set

    /** Der freie Platz auf dem Bildschirm, auf dem das Fenster gerade steht. */
    var room: () -> Rectangle? = { null }

    /** Legt das Fenster ohne Rahmen über den Bildschirm; null = das macht der Baukasten. */
    var cover: ((Boolean) -> Unit)? = null
    private var covered = false

    /** Das Fenster ist ein neues: Vollbild oder kleines Bild muss es erst wieder werden. */
    fun renewed() { covered = false; if (mode != Mode.NORMAL) arranged = null }

    /** Zählt Tastendrücke im Player, damit die Bedienung kurz erscheint. */
    var stirred by mutableIntStateOf(0); private set
    /** Senderliste neben dem Bild. */
    var channels by mutableStateOf(false)

    fun toggleFullscreen() = change(if (fullscreen) Mode.NORMAL else Mode.FULL)
    fun toggleSmall() = change(if (small) Mode.NORMAL else Mode.SMALL)

    /** Zurück zum gewöhnlichen Fenster, etwa wenn die Wiedergabe endet. */
    fun leaveSpecial() { change(Mode.NORMAL); channels = false }

    private fun change(to: Mode) {
        keep()
        if (to == Mode.SMALL) channels = false
        mode = to
    }

    fun keep() {
        if (mode != Mode.NORMAL || arranged != Mode.NORMAL) return
        if (window.placement == WindowPlacement.Fullscreen) return
        placement = window.placement
        if (placement == WindowPlacement.Floating) { size = window.size; position = window.position; return }
        // Maximiert auf einen anderen Bildschirm geschoben: Dorthin soll es auch zurückgehen.
        val here = room() ?: return
        val old = position
        if (!old.isSpecified || !here.contains(old.x.value.toInt() + 60, old.y.value.toInt() + 20)) position = WindowPosition((here.x + 40).dp, (here.y + 40).dp)
    }

    /** Bringt das Fenster in die gewünschte Form. Windows braucht nach dem Vollbild einen Moment, bis es eine neue Größe annimmt. */
    suspend fun arrange() {
        if (mode == arranged) return
        arranged = null
        if (covered && mode != Mode.FULL) { cover?.invoke(false); covered = false; delay(150) }
        val was = window.placement
        when (mode) {
            Mode.FULL -> if (cover == null) window.placement = WindowPlacement.Fullscreen else {
                window.placement = WindowPlacement.Floating
                if (was != WindowPlacement.Floating) delay(250)
                cover?.invoke(true)
                covered = true
            }
            Mode.SMALL -> {
                window.placement = WindowPlacement.Floating
                if (was != WindowPlacement.Floating) delay(250)
                window.size = DpSize(480.dp, 300.dp)
                // Unten rechts stört es am wenigsten.
                room()?.let { window.position = WindowPosition((it.x + it.width - 496).dp, (it.y + it.height - 316).dp) }
            }
            Mode.NORMAL -> {
                window.placement = WindowPlacement.Floating
                if (was != WindowPlacement.Floating) delay(250)
                window.size = size
                window.position = position
                if (placement != WindowPlacement.Floating) { delay(150); window.placement = placement }
            }
        }
        delay(250)
        arranged = mode
    }

    private fun watching(graph: Graph) = graph.player.expanded.value && graph.player.state.value.item != null

    private val down = mutableMapOf<Key, Long>()
    /** Eine gehaltene Taste meldet sich immer wieder. Umschalter sollen davon nicht flattern. */
    private fun held(key: Key): Boolean {
        val now = sinceBoot()
        return down.put(key, now).let { it != null && now - it < 700 }
    }

    /** Zuerst gefragt, noch vor Feldern und Knöpfen. true = erledigt */
    fun key(e: KeyEvent, graph: Graph, nav: NavViewModel): Boolean {
        if (e.type != KeyEventType.KeyDown) { down.remove(e.key); return openDialogs == 0 && watching(graph) && e.key in playerKeys }
        if (held(e.key) && e.key in switches) return watching(graph) && openDialogs == 0
        val player = graph.player
        when {
            e.key == Key.F11 && openDialogs == 0 -> { if (watching(graph)) toggleFullscreen(); return true }
            e.key == Key.MediaPlayPause -> { player.togglePlay(); return true }
            e.key == Key.MediaStop -> { player.stop(); return true }
            e.key == Key.MediaNext -> { player.step(1); return true }
            e.key == Key.MediaPrevious -> { player.step(-1); return true }
        }
        if (openDialogs > 0 || !watching(graph) || e.isCtrlPressed || e.isAltPressed) return false
        val live = player.state.value.item?.isLive == true
        when (e.key) {
            Key.Escape -> when { channels -> channels = false; fullscreen -> toggleFullscreen(); small -> toggleSmall(); else -> player.expanded.value = false }
            Key.Spacebar, Key.K -> player.togglePlay()
            Key.F -> toggleFullscreen()
            Key.P -> toggleSmall()
            Key.M -> player.toggleMute()
            Key.L -> if (live) channels = !channels
            Key.DirectionUp -> player.louder(5)
            Key.DirectionDown -> player.louder(-5)
            Key.DirectionLeft -> if (live) player.step(-1) else player.seekBy(if (e.isShiftPressed) -60_000 else -10_000)
            Key.DirectionRight -> if (live) player.step(1) else player.seekBy(if (e.isShiftPressed) 60_000 else 10_000)
            Key.PageUp -> player.step(-1)
            Key.PageDown -> player.step(1)
            else -> return false
        }
        stirred++
        return true
    }

    /** Was kein Feld für sich gebraucht hat. */
    fun lateKey(e: KeyEvent, graph: Graph, nav: NavViewModel): Boolean {
        if (e.type != KeyEventType.KeyDown || watching(graph) || openDialogs > 0 || graph.repository.api == null) return false
        val tab = when (e.key) { Key.One -> Tab.HOME; Key.Two -> Tab.LIVE; Key.Three -> Tab.MOVIES; Key.Four -> Tab.SERIES; Key.Five, Key.F -> Tab.SEARCH; else -> null }
        return when {
            e.isCtrlPressed && tab != null -> { if (nav.guard?.invoke() != true) { if (nav.stack.lastOrNull() is Screen.Access) nav.leave(graph); nav.select(tab) }; true }
            e.key == Key.Escape || e.key == Key.DirectionLeft && e.isAltPressed -> { back(graph, nav); true }
            else -> false
        }
    }

    fun back(graph: Graph, nav: NavViewModel) { if (nav.canGoBack && nav.guard?.invoke() != true) nav.leave(graph) }

    private companion object {
        val switches = setOf(Key.F11, Key.F, Key.P, Key.M, Key.L, Key.Spacebar, Key.K, Key.Escape, Key.MediaPlayPause)
        val playerKeys = setOf(Key.Escape, Key.Spacebar, Key.K, Key.F, Key.P, Key.M, Key.L, Key.DirectionUp, Key.DirectionDown, Key.DirectionLeft, Key.DirectionRight, Key.PageUp, Key.PageDown)
    }
}
