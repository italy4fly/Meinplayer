package app.meinplayer.ui

import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.ui.platform.LocalLayoutDirection
import kotlinx.coroutines.launch
import app.meinplayer.R
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.DisposableEffect
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.Animatable
import androidx.compose.ui.unit.Dp
import androidx.compose.foundation.shape.RoundedCornerShape
import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Surface
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import android.view.WindowManager
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.unit.IntSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogWindowProvider

internal val canBlur = Build.VERSION.SDK_INT >= 31

class Backdrop internal constructor(internal val layer: GraphicsLayer) {
    internal var at by mutableStateOf(Offset.Zero)
}

@Composable
fun rememberBackdrop(): Backdrop { val layer = rememberGraphicsLayer(); return remember(layer) { Backdrop(layer) } }

/** Was hierin gezeichnet wird, schimmert durch das Glas. */
fun Modifier.behindGlass(b: Backdrop): Modifier = if (!canBlur) this else onGloballyPositioned { b.at = it.positionInRoot() }.drawWithContent {
    b.layer.record { this@drawWithContent.drawContent() }
    drawLayer(b.layer)
}

private val Edge = Brush.verticalGradient(0f to Color.White.copy(alpha = 0.42f), 1f to Color.White.copy(alpha = 0f), startY = 0f, endY = 130f)

/** Von unten kommende Fenster aus demselben Glas: Die Seite dahinter bleibt als Farbe spürbar, lenkt aber nicht ab. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GlassSheet(onClose: () -> Unit, sheetState: SheetState = rememberModalBottomSheetState(), content: @Composable ColumnScope.() -> Unit) {
    val context = LocalContext.current
    // Im Energiesparmodus und auf schwachen Geräten schaltet Android den Weichzeichner ab.
    val blur = remember { canBlur && context.getSystemService(WindowManager::class.java).isCrossWindowBlurEnabled }
    ModalBottomSheet(
        onClose, sheetState = sheetState, shape = RoundedCornerShape(topStart = 36.dp, topEnd = 36.dp), contentColor = MaterialTheme.colorScheme.onSurface,
        containerColor = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = if (blur) 0.8f else 0.97f),
        // Die helle Kante oben macht aus der Fläche Glas.
        dragHandle = { Box(Modifier.fillMaxWidth().drawBehind { val line = 1.dp.toPx(); drawRoundRect(Edge, Offset(line / 2, line / 2), Size(size.width - line, size.height * 3), CornerRadius(36.dp.toPx()), style = Stroke(line)) }, Alignment.Center) { BottomSheetDefaults.DragHandle() } },
    ) {
        val view = LocalView.current
        val radius = with(LocalDensity.current) { 20.dp.roundToPx() }
        if (blur) SideEffect {
            val window = generateSequence(view.parent) { it.parent }.filterIsInstance<DialogWindowProvider>().firstOrNull()?.window
            if (Build.VERSION.SDK_INT >= 31 && window != null && window.attributes.blurBehindRadius != radius) {
                window.addFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
                window.attributes = window.attributes.apply { blurBehindRadius = radius }
            }
        }
        content()
    }
}

/** Der deckende Grund im kleinen Fenster: Was darunter liegt, schiene sonst durch die Schrift. */
private val WindowBase @Composable get() = lerp(MaterialTheme.colorScheme.surfaceContainer, Color.Black, 0.12f)
/** So hell ist er unten, wo die Liste ausläuft. */
internal val WindowGround @Composable get() = lerp(WindowBase, Color.White, 0.03f)

/**
 * Ein kleines Fenster aus Glas unten rechts. Daneben tippen, Zurück, das Kreuz oder ein Wisch nach rechts oder unten schliesst es.
 * @param above so hoch ist das Bedienfeld des Players: Es bleibt darunter frei, solange genug Platz ist  @param stage so hoch ist die Fläche, über der es liegt, in Pixeln, oder 0 für den ganzen Bildschirm: Höher als sie ragte es oben hinaus  @param onPlace die linke obere Ecke im Bildschirm, und null, sobald es zu ist
 */
@Composable
fun GlassPopover(onClose: () -> Unit, above: Dp = 0.dp, width: Dp = 340.dp, stage: Int = 0, onPlace: (Offset?) -> Unit = {}, content: @Composable ColumnScope.() -> Unit) {
    val shape = RoundedCornerShape(24.dp); val density = LocalDensity.current
    val around = LocalWindowInfo.current.containerSize; val all = with(density) { around.height.toDp() }
    val place by rememberUpdatedState(onPlace); val close by rememberUpdatedState(onClose)
    DisposableEffect(Unit) { onDispose { place(null) } }
    val scope = rememberCoroutineScope(); val away = remember { Animatable(Offset.Zero, Offset.VectorConverter) }
    val far = with(density) { 72.dp.toPx() }; val quick = with(density) { 600.dp.toPx() }
    fun drag(by: Offset) { scope.launch { away.snapTo((away.value + by).let { Offset(it.x.coerceAtLeast(0f), it.y.coerceAtLeast(0f)) }) } }
    fun drop(speed: Float) { if (maxOf(away.value.x, away.value.y) > far || away.value != Offset.Zero && speed > quick) close() else scope.launch { away.animateTo(Offset.Zero, spring(0.8f, 500f)) } }
    // Ist die Liste oben angekommen, zieht derselbe Finger das Fenster mit nach unten.
    val pull = remember { object : NestedScrollConnection {
        override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
            if (source != NestedScrollSource.UserInput || available.y >= 0f || away.value.y <= 0f) return Offset.Zero
            val back = maxOf(available.y, -away.value.y); drag(Offset(0f, back)); return Offset(0f, back)
        }
        override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
            if (source != NestedScrollSource.UserInput || available.y <= 0f) return Offset.Zero
            drag(Offset(0f, available.y)); return Offset(0f, available.y)
        }
        override suspend fun onPreFling(available: Velocity): Velocity { if (away.value == Offset.Zero) return Velocity.Zero; drop(available.y); return available }
    } }
    val below = if (above > 0.dp && all - above >= 200.dp) above else 24.dp
    val most = if (stage > 0) minOf(all * 0.86f, with(density) { stage.toDp() } - 36.dp) else all * 0.86f
    val free = WindowInsets.safeDrawing; val right = with(density) { 24.dp.toPx() } + free.getRight(density, LocalLayoutDirection.current); val foot = with(density) { below.toPx() } + free.getBottom(density)
    // Ändert sich nur der Bildschirm und nicht das Fenster, beim Drehen etwa, liegt die Ecke trotzdem woanders.
    var own by remember { mutableStateOf(IntSize.Zero) }
    LaunchedEffect(own, around, right, foot) { if (own != IntSize.Zero) place(Offset(around.width - right - own.width, around.height - foot - own.height)) }
    Popup(Alignment.BottomEnd, onDismissRequest = onClose, properties = PopupProperties(focusable = true)) {
        // Auch der Abstand darunter und rechts gehört schon zu „daneben“.
        Box(Modifier.pointerInput(right, foot) { detectTapGestures { if (it.x > size.width - right || it.y > size.height - foot) close() } }.safeDrawingPadding().padding(end = 24.dp, bottom = below, top = 12.dp)) {
            Surface(
                // Die Ecke, und nicht wohin der Finger es gerade zieht: Dahinter soll dabei nichts flackern.
                Modifier.onSizeChanged { own = it }
                    .graphicsLayer { translationX = away.value.x; translationY = away.value.y; alpha = 1f - (maxOf(away.value.x, away.value.y) / (far * 4)).coerceIn(0f, 0.6f) }
                    .nestedScroll(pull).draggable(rememberDraggableState { drag(Offset(it, 0f)) }, Orientation.Horizontal, onDragStopped = { drop(it) })
                    // Am Rand ist keine Liste, die den Zug nach unten weitergäbe.
                    .draggable(rememberDraggableState { drag(Offset(0f, it)) }, Orientation.Vertical, onDragStopped = { drop(it) })
                    .width(width).heightIn(max = most.coerceAtLeast(120.dp)).testTag("Fenster"), shape, Color.Transparent, MaterialTheme.colorScheme.onSurface,
            ) {
                Box(Modifier.background(WindowBase).pane(shape)) {
                    Column(Modifier.padding(top = 10.dp), content = content)
                    ActionIcon(R.drawable.ic_close, "Fenster schliessen", Modifier.align(Alignment.TopEnd).padding(top = 4.dp, end = 6.dp).background(MaterialTheme.colorScheme.surfaceContainerHigh, CircleShape), MaterialTheme.colorScheme.onSurfaceVariant, onClick = onClose)
                }
            }
        }
    }
}
