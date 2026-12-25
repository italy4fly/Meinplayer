package app.meinplayer.tv

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import kotlinx.coroutines.delay

/**
 * Am Fernseher ist der Fokus alles: Er ist Zeigefinger und Lesezeichen zugleich. Jede Stelle, die man ansteuern kann, hat einen festen Namen.
 * So weiss die App nach dem Zurückkommen aus einem Film genau, auf welchem Plakat man stand – auch wenn die Liste neu aufgebaut wurde.
 */
class Spots {
    private val placed = HashMap<String, FocusRequester>()
    /** Hier stand der Fokus zuletzt. */
    var last: String? = null
    /** Hier beginnt die Seite, wenn man zum ersten Mal kommt. */
    var entry: String? = null
    /** Dorthin soll der Fokus, sobald es die Stelle gibt. */
    var wanted by mutableStateOf<String?>(null)

    fun go(id: String?): Boolean = id != null && placed[id]?.tryFocus() == true
    internal fun place(id: String, at: FocusRequester) { placed[id] = at }
    internal fun remove(id: String, at: FocusRequester) { if (placed[id] === at) placed.remove(id) }
}

internal fun FocusRequester.tryFocus(): Boolean = try { requestFocus() } catch (_: IllegalStateException) { false }

val LocalSpots = staticCompositionLocalOf { Spots() }

/** Eine Reihe oder Spalte, die sich merkt, wo man in ihr stand. */
class Group { var last: String? = null; var entry: String? = null }
private val LocalGroup = compositionLocalOf<Group?> { null }

/** Benannte Stelle; gehört vor das, was den Fokus bekommt. */
@Composable
fun Modifier.spot(id: String, onFocus: () -> Unit = {}): Modifier {
    val spots = LocalSpots.current
    val group = LocalGroup.current
    val requester = remember { FocusRequester() }
    val focused by rememberUpdatedState(onFocus)
    DisposableEffect(spots, id) { spots.place(id, requester); onDispose { spots.remove(id, requester) } }
    if (spots.wanted == id) LaunchedEffect(spots, id) {
        repeat(10) { if (requester.tryFocus()) { spots.wanted = null; return@LaunchedEffect }; withFrameNanos { } }
    }
    return focusRequester(requester).onFocusChanged { if (it.isFocused) { spots.last = id; group?.last = id; focused() } }
}

/** Wer die Seite zum ersten Mal betritt, landet hier. */
@Composable
fun Entry(id: String?) { val spots = LocalSpots.current; SideEffect { spots.entry = id } }

/** Von aussen kommend geht es dorthin zurück, wo man in dieser Gruppe war, sonst an ihren Anfang. */
@Composable
fun FocusArea(group: Group, content: @Composable (Modifier) -> Unit) {
    val spots = LocalSpots.current
    val modifier = Modifier.focusProperties {
        onEnter = { if (requestedFocusDirection != FocusDirection.Enter) spots.go(group.last) || spots.go(group.entry) }
    }.focusGroup()
    CompositionLocalProvider(LocalGroup provides group) { content(modifier) }
}

/** Bringt den Fokus auf eine Seite, auch wenn ihr Inhalt erst noch geladen wird. */
suspend fun Spots.settle(arrived: () -> Boolean) {
    var tries = 0
    while (!arrived() && tries < 200) {
        wanted = if (tries < 12) last ?: entry else entry
        delay(50)
        tries++
    }
    wanted = null
}

/** Der Fokus wandert nicht an den Rand: Das Gewählte bleibt an seinem Platz, die Liste schiebt sich darunter durch. */
@OptIn(ExperimentalFoundationApi::class)
class Pivot(private val at: Float) : BringIntoViewSpec {
    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float =
        offset - at.coerceAtMost((containerSize - size).coerceAtLeast(0f))
}

/** In langen Listen steht das Gewählte ein Stück unter dem oberen Rand, damit man sieht, woher man kommt. */
@OptIn(ExperimentalFoundationApi::class)
object Middle : BringIntoViewSpec {
    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float = offset - (containerSize - size).coerceAtLeast(0f) * 0.4f
}

val okKeys = setOf(Key.DirectionCenter, Key.Enter, Key.NumPadEnter)

/** Wer OK gedrückt hält, bis ein Fenster aufgeht, soll darin nicht gleich den ersten Knopf auslösen. */
@Composable
fun Modifier.freshKeys(): Modifier {
    val armed = remember { booleanArrayOf(false) }
    return onPreviewKeyEvent {
        if (it.type == KeyEventType.KeyDown && it.nativeKeyEvent.repeatCount == 0) armed[0] = true
        it.key in okKeys && !armed[0]
    }
}
