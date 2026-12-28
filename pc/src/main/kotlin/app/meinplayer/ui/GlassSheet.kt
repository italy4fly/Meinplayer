package app.meinplayer.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SheetState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog

/** Auf dem PC öffnet sich ein Fenster in der Mitte statt eines Blatts von unten. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GlassSheet(onClose: () -> Unit, @Suppress("UNUSED_PARAMETER") sheetState: SheetState = rememberModalBottomSheetState(), content: @Composable ColumnScope.() -> Unit) = Dialog(onDismissRequest = onClose) {
    CountDialog()
    val shape = RoundedCornerShape(28.dp)
    CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurface) {
        Column(
            Modifier.widthIn(max = 460.dp).fillMaxWidth().heightIn(max = 640.dp).clip(shape).background(MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.98f)).border(1.dp, Rim, shape).padding(top = 24.dp),
            content = content,
        )
    }
}
