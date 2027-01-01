package app.meinplayer.ui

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

/** Ein kleines Fenster aus Glas unten rechts. Daneben tippen oder Zurück schliesst es. @param above so hoch ist das Bedienfeld des Players: Es bleibt darunter frei, solange genug Platz ist */
@Composable
fun GlassPopover(onClose: () -> Unit, above: Dp = 0.dp, width: Dp = 340.dp, content: @Composable ColumnScope.() -> Unit) {
    val shape = RoundedCornerShape(24.dp); val density = LocalDensity.current
    val all = with(density) { LocalWindowInfo.current.containerSize.height.toDp() }
    Popup(Alignment.BottomEnd, onDismissRequest = onClose, properties = PopupProperties(focusable = true)) {
        Box(Modifier.safeDrawingPadding().padding(end = 24.dp, bottom = if (above > 0.dp && all - above >= 200.dp) above else 24.dp, top = 12.dp)) {
            Surface(Modifier.width(width).heightIn(max = all * 0.86f), shape, Color.Transparent, MaterialTheme.colorScheme.onSurface) {
                Column(Modifier.background(Color(0xFF171C27)).pane(shape).padding(top = 10.dp), content = content)
            }
        }
    }
}
