package app.meinplayer

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.toPainter
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.type
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowPlacement
import androidx.compose.ui.window.WindowPosition
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import app.meinplayer.playback.VlcEngine
import app.meinplayer.ui.Intro
import app.meinplayer.ui.IntroFilm
import app.meinplayer.ui.MeinPlayerTheme
import app.meinplayer.ui.NavViewModel
import app.meinplayer.ui.Root
import app.meinplayer.ui.Shell
import app.meinplayer.ui.WithIntro
import coil3.ImageLoader
import coil3.SingletonImageLoader
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import coil3.request.crossfade
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import java.awt.AWTEvent
import java.awt.Dimension
import java.awt.GraphicsEnvironment
import java.awt.Rectangle
import java.awt.Toolkit
import java.awt.event.AWTEventListener
import java.io.File
import java.io.RandomAccessFile
import java.nio.channels.FileLock
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.concurrent.thread
import javax.imageio.ImageIO

/** Ein Ordner im Benutzerkonto; Windows lässt ihn beim Aktualisieren und Entfernen der App stehen. */
private fun dataDir(): File =
    (System.getProperty("meinplayer.daten")?.let(::File) ?: System.getenv("LOCALAPPDATA")?.let { File(it, "MeinPlayer") } ?: File(System.getProperty("user.home"), ".meinplayer")).apply { mkdirs() }

private var lock: FileLock? = null

/** Zweimal offen würden sich beide Fenster die Daten überschreiben. Das zweite holt darum nur das erste nach vorn. */
private fun alone(dir: File): Boolean {
    lock = runCatching { RandomAccessFile(File(dir, "offen"), "rw").channel.tryLock() }.getOrNull()
    if (lock != null) return true
    File(dir, "zeigen").writeText("")
    return false
}

/** Ist Windows oder ein Treiber letztes Mal abgestürzt? Dann zeichnet die App diesmal ohne Grafikkarte, damit sie sicher aufgeht. */
private fun crashed(dir: File): Boolean {
    val report = System.getProperty("compose.application.resources.dir")?.let { File(it).parentFile }?.listFiles { f -> f.name == "absturz.log" }?.firstOrNull() ?: return false
    val text = runCatching { report.useLines { l -> l.take(120).toList() } }.getOrDefault(emptyList())
    runCatching { File(dir, "absturz.txt").writeText(text.joinToString("\n")); report.delete() }
    // Der Kopf nennt nur, womit das Programm gestartet wurde. Wo es passiert ist, steht danach.
    val drawing = text.dropWhile { "T H R E A D" !in it }.any { "skiko" in it || "d3d" in it.lowercase() || "dxgi" in it.lowercase() }
    Log.write("Letztes Mal abgestürzt, ${if (drawing) "beim Zeichnen" else "Bericht in absturz.txt"}")
    return drawing
}

fun main() {
    val dir = dataDir()
    if (!alone(dir)) return
    Locale.setDefault(Locale.GERMANY)
    Log.open(dir)
    Log.write("MeinPlayer-PC ${BuildConfig.VERSION_NAME}, ${System.getProperty("os.name")} ${System.getProperty("os.version")}, ${LocalDate.now().format(DateTimeFormatter.ofPattern("EEEE"))}")
    if (crashed(dir)) System.setProperty("skiko.renderApi", "SOFTWARE")
    val calls = File(dir, "zeigen").apply { delete() }
    val graph = Graph(dir, VlcEngine(CoroutineScope(SupervisorJob() + Dispatchers.Main), VlcEngine.bundled()))
    SingletonImageLoader.setSafe { context ->
        ImageLoader.Builder(context).components { add(OkHttpNetworkFetcherFactory(callFactory = { graph.imageHttp })) }.crossfade(true).build()
    }
    val icon = ImageIO.read(Log::class.java.getResource("/symbol.png")).toPainter()

    application(exitProcessOnExit = true) {
        val saved = remember { graph.prefs.values.onScreen() }
        val state = rememberWindowState(
            if (saved.maximized) WindowPlacement.Maximized else WindowPlacement.Floating,
            position = if (saved.x != null && saved.y != null) WindowPosition(saved.x.dp, saved.y.dp) else WindowPosition(Alignment.Center),
            size = DpSize(saved.width.dp, saved.height.dp),
        )
        val shell = remember { Shell(state) }
        val nav = remember { NavViewModel() }
        val intro = remember { Intro(graph.user.data.value.settings.intro) }
        var closing by remember { mutableStateOf(false) }
        fun close() {
            if (closing) return
            closing = true
            // Bleibt beim Aufräumen etwas hängen, ließe sich die App sonst nicht wieder öffnen.
            thread(isDaemon = true) { Thread.sleep(8_000); quit() }
            shell.keep()
            graph.prefs.update {
                val at = shell.position
                it.copy(shell.size.width.value.toInt(), shell.size.height.value.toInt(), if (at.isSpecified) at.x.value.toInt() else null, if (at.isSpecified) at.y.value.toInt() else null, shell.placement == WindowPlacement.Maximized)
            }
            Log.write("Geschlossen")
            graph.user.flush()
            java.awt.Window.getWindows().forEach { it.isVisible = false }
            graph.player.shutdown()
            graph.user.flush()
            // Was eben noch geschaut wurde, sollen die anderen Geräte wissen.
            runBlocking(Dispatchers.IO) { graph.sync.last(2_500) }
            quit()
        }
        key(Drawing.window) {
            Window(::close, state, title = "MeinPlayer-PC", icon = icon, alwaysOnTop = shell.small, onPreviewKeyEvent = { if (intro.phase == Intro.Phase.PLAYING) { if (it.type == KeyEventType.KeyDown) intro.skip(); true } else shell.key(it, graph, nav) }, onKeyEvent = { shell.lateKey(it, graph, nav) }) {
                DisposableEffect(Unit) {
                    val hand = AWTEventListener { graph.player.still.active() }
                    Toolkit.getDefaultToolkit().addAWTEventListener(hand, AWTEvent.KEY_EVENT_MASK or AWTEvent.MOUSE_EVENT_MASK or AWTEvent.MOUSE_MOTION_EVENT_MASK or AWTEvent.MOUSE_WHEEL_EVENT_MASK)
                    onDispose { Toolkit.getDefaultToolkit().removeAWTEventListener(hand) }
                }
                LaunchedEffect(Unit) {
                    shell.renewed()
                    shell.room = {
                        val at = window.graphicsConfiguration
                        val edge = Toolkit.getDefaultToolkit().getScreenInsets(at)
                        at.bounds.run { Rectangle(x + edge.left, y + edge.top, width - edge.left - edge.right, height - edge.top - edge.bottom) }
                    }
                    if (onWindows) shell.cover = Borderless { window.windowHandle }::set
                    window.minimumSize = Dimension(360, 220)
                    java.awt.Color(0x0B, 0x0F, 0x17).let { window.background = it; window.contentPane.background = it; window.rootPane.background = it }
                    while (true) {
                        delay(700)
                        if (calls.exists()) { calls.delete(); state.isMinimized = false; window.toFront(); window.requestFocus() }
                    }
                }
                LaunchedEffect(shell.mode) { shell.arrange() }
                LaunchedEffect(state.isMinimized) { if (!state.isMinimized) { graph.repository.refreshIfStale(); graph.sync.start() } else graph.sync.stop() }
                CompositionLocalProvider(LocalGraph provides graph) { MeinPlayerTheme { WithIntro(intro, { IntroFilm(intro, graph.prefs, it) }) { Root(shell, nav) } } }
                LaunchedEffect(intro.phase) { if (intro.phase == Intro.Phase.OVER) Log.write("Vorspann zu Ende") }
            }
        }
    }
}

/** Ein Fenster, das zuletzt auf einem inzwischen abgesteckten Bildschirm stand, käme sonst unsichtbar zurück. */
private fun Prefs.Values.onScreen(): Prefs.Values {
    val screens = GraphicsEnvironment.getLocalGraphicsEnvironment().screenDevices.map { it.defaultConfiguration.bounds }
    val seen = x != null && y != null && screens.any { it.intersects(Rectangle(x + 40, y, 120, 40)) }
    val most = GraphicsEnvironment.getLocalGraphicsEnvironment().maximumWindowBounds
    return copy(width = width.coerceIn(480, maxOf(480, most.width)), height = height.coerceIn(320, maxOf(320, most.height)), x = x.takeIf { seen }, y = y.takeIf { seen })
}
