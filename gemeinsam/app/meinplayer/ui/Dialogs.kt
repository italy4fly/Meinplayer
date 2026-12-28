package app.meinplayer.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue

/** So viele Fenster liegen gerade über der Seite. Am PC gehören ihnen dann alle Tasten. */
var openDialogs by mutableIntStateOf(0)
    private set

@Composable
fun CountDialog() = DisposableEffect(Unit) {
    openDialogs++
    onDispose { openDialogs-- }
}

@Composable
fun AlertDialog(
    onDismissRequest: () -> Unit, confirmButton: @Composable () -> Unit, dismissButton: @Composable (() -> Unit)? = null, title: @Composable (() -> Unit)? = null, text: @Composable (() -> Unit)? = null,
) {
    CountDialog()
    androidx.compose.material3.AlertDialog(onDismissRequest, confirmButton, dismissButton = dismissButton, title = title, text = text)
}
