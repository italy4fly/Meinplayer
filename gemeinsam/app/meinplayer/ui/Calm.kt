package app.meinplayer.ui

import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ProgressIndicatorDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.NonRestartableComposable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.meinplayer.playback.PlayState
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

// Unter einem laufenden Bild soll die Oberfläche ruhen: Jede Arbeit hier nimmt dem Video Kraft weg.

/** Nur ein Teil des Standes. Wer ihn liest, wird erst neu aufgebaut, wenn sich genau dieser Teil ändert. Er ist vom ersten Bild an richtig. */
@Composable
fun <S, T> StateFlow<S>.rememberPart(part: (S) -> T): State<T> {
    val flow = remember(this) { map(part).distinctUntilChanged() }
    val first = remember(this) { part(value) }
    return flow.collectAsStateWithLifecycle(first)
}

/** Alles ausser der laufenden Stelle, die sich zweimal je Sekunde ändert. Beim Übertragen wächst bei Live-TV auch die Dauer ständig, und niemand zeigt sie. */
fun PlayState.calm() = copy(positionMs = 0, durationMs = if (item?.isLive == true) 0 else durationMs)

/** Der Player liegt gerade darüber: Nichts hier ist zu sehen. */
val LocalCovered = compositionLocalOf { false }

/**
 * Für alles, was unter dem Player liegen kann: Solange er darüber liegt, bleibt der letzte Stand stehen, danach gilt vom ersten Bild an der wirkliche.
 * Sonst weckte schon das Merken der Stelle alle zehn Sekunden die ganze Startseite.
 */
@Composable
fun <T> StateFlow<T>.whileSeen(): State<T> = if (LocalCovered.current) remember(this) { mutableStateOf(value) } else collectAsStateWithLifecycle()

/** Bleibt aufgebaut und angeordnet, wird aber nicht gezeichnet: So stehen die Listen danach an derselben Stelle, und nichts springt. */
fun Modifier.restWhile(covered: Boolean) = layout { measurable, constraints ->
    val p = measurable.measure(constraints)
    layout(p.width, p.height) { if (!covered) p.place(0, 0) }
}

/** Dreht sich nur, solange es jemand sehen kann. Steht er still, ist er gleich gross. */
@Composable
fun Spinner(modifier: Modifier = Modifier, color: Color = ProgressIndicatorDefaults.circularColor, strokeWidth: Dp = ProgressIndicatorDefaults.CircularStrokeWidth) =
    if (LocalCovered.current) CircularProgressIndicator({ 0.25f }, modifier, color, strokeWidth) else CircularProgressIndicator(modifier, color, strokeWidth)

/** Dasselbe als dünne Linie. */
@Composable
fun LoadingLine(modifier: Modifier = Modifier) = if (LocalCovered.current) LinearProgressIndicator({ 0f }, modifier) else LinearProgressIndicator(modifier)

/** Zählt mit, was neu aufgebaut wird. In der App hört niemand zu, nur Tests. */
object Rebuilds { @Volatile var heard: ((String) -> Unit)? = null }

@Composable
@NonRestartableComposable
fun CountRebuild(name: String) = SideEffect { Rebuilds.heard?.invoke(name) }
