package app.meinplayer.ui

import androidx.compose.foundation.shape.RoundedCornerShape
import android.os.Build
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
