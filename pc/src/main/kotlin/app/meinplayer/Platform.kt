package app.meinplayer

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.rememberScrollbarAdapter
import androidx.compose.foundation.VerticalScrollbar
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.ScrollbarStyle
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.material3.PlainTooltip
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.onPointerEvent
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.res.loadXmlImageVector
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import app.meinplayer.core.Episode
import app.meinplayer.core.LiveChannel
import app.meinplayer.core.Movie
import app.meinplayer.core.MovieDetails
import app.meinplayer.core.Program
import app.meinplayer.core.Series
import app.meinplayer.data.Library
import app.meinplayer.core.search.Kind
import app.meinplayer.ui.ActionIcon
import app.meinplayer.ui.NavViewModel
import app.meinplayer.ui.Sieve
import app.meinplayer.ui.ThemeRow
import coil3.Image
import coil3.request.ImageRequest
import coil3.toBitmap
import com.sun.jna.platform.win32.Kernel32
import com.sun.jna.platform.win32.WinBase
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.launch
import org.xml.sax.InputSource
import java.awt.Toolkit
import java.awt.datatransfer.DataFlavor
import java.util.concurrent.ConcurrentHashMap

// Was Handy und PC verschieden lösen. Das Gegenstück für Android steht unter app/src/main.

const val ON_PC = true
internal const val ADDS_LIGHT = true
internal const val KEEPS_LAYERS = false
internal fun androidx.compose.ui.graphics.Canvas.onGpu() = false
const val V4 = false
const val TAP = "Klicke"
const val THIS_DEVICE = "dein PC"

val onWindows = System.getProperty("os.name").startsWith("Windows")

fun sinceBoot(): Long = System.nanoTime() / 1_000_000

val LocalGraph = staticCompositionLocalOf<Graph> { error("Graph fehlt") }

/** Der PC zeigt nichts, wofür er wach bleiben müsste. */
@Composable
fun KeepAwake() { }

@Composable
fun appGraph(): Graph = LocalGraph.current

private val pictures = ConcurrentHashMap<Int, ImageVector>()

/** Liest die Zeichnungen der Android-App. */
@Composable
fun picture(id: Int): Painter = rememberVectorPainter(remember(id) {
    pictures.getOrPut(id) { R::class.java.getResourceAsStream("/symbole/${R.files[id]}.xml")!!.use { loadXmlImageVector(InputSource(it), Density(1f)) } }
})

/** Der PC fragt die anderen Geräte nicht, was dort läuft. */
@Composable
fun rememberElsewhere(): (@Composable () -> Unit)? = null

/** Kurze Meldungen am unteren Rand. */
val notices = MutableSharedFlow<String>(extraBufferCapacity = 4)
fun toast(text: String) { notices.tryEmit(text) }

@Composable
fun rememberToast(): (String) -> Unit = ::toast

@Composable
fun rememberClipboard(): () -> String = { runCatching { Toolkit.getDefaultToolkit().systemClipboard.getData(DataFlavor.stringFlavor) as? String }.getOrNull().orEmpty() }

fun ImageRequest.Builder.readable() = this
fun Image.pixels(): IntArray = toBitmap().let { b -> IntArray(b.width * b.height) { b.getColor(it % b.width, it / b.width) } }

fun Modifier.onRightClick(action: (() -> Unit)?): Modifier = if (action == null) this else pointerInput(action) {
    awaitPointerEventScope {
        while (true) {
            val e = awaitPointerEvent(PointerEventPass.Initial)
            if (e.type == PointerEventType.Press && e.buttons.isSecondaryPressed) { e.changes.forEach { it.consume() }; action() }
        }
    }
}

/** Erklärung zu einem Symbol, wenn die Maus darauf ruht. */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun Hint(text: String, modifier: Modifier, content: @Composable () -> Unit) = androidx.compose.material3.TooltipBox(
    androidx.compose.material3.TooltipDefaults.rememberTooltipPositionProvider(androidx.compose.material3.TooltipAnchorPosition.Above),
    { PlainTooltip(containerColor = Color(0xFF2A3448), contentColor = Color.White) { androidx.compose.material3.Text(text) } }, androidx.compose.material3.rememberTooltipState(), modifier,
) { content() }

/** Eine Reihe zum Blättern. Eine Maus kann nicht wischen, darum erscheinen beim Darüberfahren Pfeile. */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun Sideways(state: LazyListState, content: @Composable () -> Unit) {
    var over by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    fun turn(by: Int) { scope.launch { state.animateScrollBy(by * state.layoutInfo.viewportSize.width * 0.8f) } }
    Box(Modifier.onPointerEvent(PointerEventType.Enter) { over = true }.onPointerEvent(PointerEventType.Exit) { over = false }) {
        content()
        if (over && state.canScrollBackward) Arrow(R.drawable.ic_back, "Zurückblättern", Alignment.CenterStart) { turn(-1) }
        if (over && state.canScrollForward) Arrow(R.drawable.ic_chevron, "Weiterblättern", Alignment.CenterEnd) { turn(1) }
    }
}

@Composable
private fun androidx.compose.foundation.layout.BoxScope.Arrow(icon: Int, label: String, at: Alignment, onClick: () -> Unit) =
    Box(Modifier.align(at).padding(horizontal = 6.dp).background(Color(0xE61A2231), CircleShape)) { ActionIcon(icon, label, tint = Color.White, onClick = onClick) }

private val barStyle = ScrollbarStyle(32.dp, 8.dp, CircleShape, 200, Color.White.copy(alpha = 0.14f), Color.White.copy(alpha = 0.4f))

@Composable
fun WithScrollbar(state: LazyGridState, content: @Composable () -> Unit) = Box(Modifier.fillMaxSize()) {
    content()
    VerticalScrollbar(rememberScrollbarAdapter(state), Modifier.align(Alignment.CenterEnd).fillMaxHeight().padding(vertical = 6.dp, horizontal = 2.dp), style = barStyle)
}

@Composable
fun PlatformSettings() = Unit

@Composable
fun LoginExtras() = Unit

// Herunterladen lässt sich nur auf dem Handy und dem Tablet.
@Composable fun hasDownloads() = false
@Composable fun rememberDownloads(@Suppress("UNUSED_PARAMETER") onOpen: () -> Unit): Pair<Boolean, @Composable () -> Unit>? = null
@Suppress("UNUSED_PARAMETER") @Composable fun FilmDownload(movie: Movie, library: Library, details: MovieDetails?, wide: Boolean = false, modifier: Modifier = Modifier) = Unit
@Suppress("UNUSED_PARAMETER") @Composable fun EpisodeDownload(series: Series, episode: Episode, all: List<Episode>, modifier: Modifier) = Unit
@Suppress("UNUSED_PARAMETER") @Composable fun NextDownloads(series: Series, all: List<Episode>, loading: Boolean, modifier: Modifier = Modifier) = Unit

// Die neue Suche gibt es auf dem PC nicht.
@Suppress("UNUSED_PARAMETER") @Composable fun rememberSieve(library: Library, kind: Kind, category: String?, nav: NavViewModel): Sieve? = null
@Suppress("UNUSED_PARAMETER") @Composable fun rememberThemes(library: Library, nav: NavViewModel, covered: Boolean): List<ThemeRow> = emptyList()
@Suppress("UNUSED_PARAMETER") @Composable fun personLink(nav: NavViewModel): ((String) -> Unit)? = null

/** Erinnerungen gibt es nur auf dem Handy. */
@Composable
fun ReminderBell(@Suppress("UNUSED_PARAMETER") channel: LiveChannel, @Suppress("UNUSED_PARAMETER") program: Program, @Suppress("UNUSED_PARAMETER") modifier: Modifier = Modifier, @Suppress("UNUSED_PARAMETER") wide: Boolean = false) = Unit

@Composable
fun keyboardOpen() = false

/** Alles ist gesichert: sofort Schluss, ohne auf fremde Fäden von VLC zu warten. */
fun quit() {
    if (onWindows) Kernel32.INSTANCE.run { TerminateProcess(GetCurrentProcess(), 0) }
    Runtime.getRuntime().halt(0)
}

/** Solange etwas läuft, soll der Bildschirm nicht dunkel werden. */
fun keepAwake() { if (onWindows) runCatching { Kernel32.INSTANCE.SetThreadExecutionState(WinBase.ES_DISPLAY_REQUIRED or WinBase.ES_SYSTEM_REQUIRED) } }
