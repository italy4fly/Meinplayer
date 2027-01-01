package app.meinplayer.tv

import android.graphics.Rect
import android.util.Log
import android.view.View
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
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
import androidx.compose.runtime.snapshotFlow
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
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Am Fernseher ist der Fokus alles: Er ist Zeigefinger und Lesezeichen zugleich. Jede Stelle, die man ansteuern kann, hat einen festen Namen.
 * So weiss die App nach dem Zurückkommen aus einem Film genau, auf welchem Plakat man stand – auch wenn die Liste neu aufgebaut wurde.
 */
class Spots {
    internal val placed = LinkedHashMap<String, FocusRequester>()
    internal val views = HashMap<String, BringIntoViewRequester>()
    /** Hier stand der Fokus zuletzt. */
    var last: String? = null
    /** Hier beginnt die Seite, wenn man zum ersten Mal kommt. */
    var entry: String? = null
    /** Dorthin soll der Fokus, sobald es die Stelle gibt. */
    var wanted by mutableStateOf<String?>(null)
    /** Hier steht er in diesem Moment. */
    internal var current: String? = null
    /** Die gewählte Stelle ist verschwunden, etwa weil sie gerade aus der Liste entfernt wurde. */
    internal var lost by mutableStateOf<String?>(null)
    /** Was an ihre Stelle gerückt ist. */
    internal var heir: String? = null

    fun go(id: String?): Boolean = id != null && placed[id]?.tryFocus() == true
    /** Zuerst an den Anfang der Seite: Auf einer langsamen Box ist er vielleicht erst jetzt so weit. Sonst lieber in den Inhalt als in die Kategorien daneben. */
    fun goAnywhere() = go(entry) || placed.keys.toList().sortedBy { it.startsWith("kat/") }.any(::go)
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
    val view = remember { BringIntoViewRequester() }
    val focused by rememberUpdatedState(onFocus)
    DisposableEffect(spots, id) { spots.place(id, requester); spots.views[id] = view; onDispose { spots.remove(id, requester); if (spots.views[id] === view) spots.views.remove(id); if (spots.last == id && (spots.current == null || spots.current == id)) { spots.current = null; spots.lost = id } } }
    if (spots.wanted == id) LaunchedEffect(spots, id) {
        repeat(10) { if (requester.tryFocus()) { spots.wanted = null; return@LaunchedEffect }; withFrameNanos { } }
    }
    return bringIntoViewRequester(view).focusRequester(requester).onFocusChanged { if (it.isFocused) { spots.last = id; spots.current = id; group?.last = id; focused() } else if (spots.current == id) spots.current = null }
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
    lost = null
    heir = null
    var tries = 0
    try {
        while (!arrived() && tries < 200) {
            wanted = if (tries < 12) last ?: entry else entry
            delay(50)
            tries++
            // Gibt es die Stelle nicht mehr und liegt der Anfang der Liste ausser Sicht, ist jede andere besser als keine.
            if (tries > 20 && entry != null && !arrived()) goAnywhere()
        }
    } finally { wanted = null }
}

/** Steht der Fokus nirgends, hört keine Taste mehr auf den Menschen. Das darf nie länger als einen Augenblick so bleiben. */
suspend fun Spots.watch(somewhere: () -> Boolean) = snapshotFlow(somewhere).collectLatest { ok ->
    if (ok) return@collectLatest
    delay(500)
    while (true) { settle(somewhere); delay(500) }
}

/**
 * Danach darf er nie mehr verloren gehen: Verschwindet, worauf man stand, rückt der Nachbar nach, sonst geht es an den Anfang der Seite.
 * @param elsewhere der Mensch ist gerade absichtlich nicht hier, sondern in der Leiste
 */
suspend fun Spots.tend(elsewhere: () -> Boolean = { false }, arrived: () -> Boolean) {
    settle(arrived)
    snapshotFlow { lost }.collect { if (it != null) { if (!elsewhere()) recover(); lost = null } }
}

/** Ist wirklich etwas gewählt? Gefragt wird die Oberfläche selbst, denn Meldungen über den Fokus gehen beim schnellen Blättern manchmal verloren. */
internal fun View.marked(): Boolean {
    if (!isFocused) return false
    val at = Rect().also(::getFocusedRect)
    return at.width() in 1 until width || at.height() in 1 until height
}

/** Steht die Auswahl außerhalb des Bildes? Das passiert, wenn eine Liste beim schnellen Blättern stehen bleibt, bevor sie nachgerückt ist. */
private fun View.outside(): Boolean {
    val at = Rect().also(::getFocusedRect)
    return at.centerX() !in 0..width || at.centerY() !in 0..height
}

/** Letzte Sicherung: Ist zweimal hintereinander nichts gewählt, obwohl alle anderen das glauben, geht es dorthin zurück, wo man stand. */
suspend fun Spots.guard(view: View, state: () -> String) {
    var missing = 0
    while (true) {
        delay(350)
        if (!view.hasWindowFocus() || view.marked() && !view.outside()) { missing = 0; continue }
        if (++missing < 2) continue
        if (view.marked()) { withTimeoutOrNull(1_500) { views[current ?: last]?.bringIntoView() }; if (missing == 2) Log.w("MeinPlayer", "Auswahl war nicht im Bild, jetzt ${if (view.outside()) "immer noch nicht" else "wieder"}"); continue }
        // Die Seite lädt noch und sagt selbst, wohin es danach geht. Sonst landete man auf „Merken“ statt auf „Abspielen“.
        if (entry == null) { go(last); continue }
        val before = "${state()} Ansicht=${view.isFocused} jetzt=${current != null} zuletzt=${last in placed} Stellen=${placed.size}"
        if (!view.isFocused) view.requestFocus()
        val back = go(last) || go(entry) || goAnywhere()
        if (missing == 2) Log.w("MeinPlayer", "Auswahl fehlte: $before zurück=$back gewählt=${view.marked()}")
    }
}

private suspend fun Spots.recover() {
    repeat(200) { n ->
        // Android setzt den Fokus manchmal von sich aus irgendwohin. Das gilt nicht; was der Mensch danach wählt, schon.
        if (n > 6 && current != null) return
        if (go(heir)) { heir = null; return }
        if (n > 6) heir = null
        if (heir == null && go(entry)) return
        if (n > 20 && entry != null && goAnywhere()) return
        delay(30)
    }
}

/**
 * Hält den Platz in einer Liste, deren Inhalt sich ändert.
 * @param scope wechselt er (andere Kategorie), geht es in der neuen Liste von vorn los
 */
@Composable
fun <T> Group.Keep(items: List<T>, scope: Any? = null, id: (T) -> String) {
    val spots = LocalSpots.current
    val before = remember { arrayOfNulls<Any?>(2) }
    remember(items, scope) {
        val ids = items.map(id)
        @Suppress("UNCHECKED_CAST") val old = before[0] as List<String>?
        val moved = old != null && before[1] != scope
        before[0] = ids
        before[1] = scope
        val at = last
        if (at != null && (moved || at !in ids)) {
            val next = if (moved) ids.firstOrNull() else ids.getOrNull((old?.indexOf(at) ?: 0).coerceIn(0, ids.lastIndex.coerceAtLeast(0)))
            if (spots.current == at) { spots.heir = next; spots.lost = at }
            // Unter dem laufenden Bild steht der Fokus gerade nicht hier; danach soll er trotzdem zum Nachbarn und nicht an den Anfang der Seite.
            else if (spots.current == null && spots.last == at && next != null) spots.last = next
            last = if (moved) null else next
        }
        ids
    }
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

/** Rückt eine Stelle nach, während OK noch gedrückt ist, gilt dieser Druck nicht ihr. */
@Composable
fun Modifier.ownKeys(): Modifier {
    val mine = remember { booleanArrayOf(false) }
    return onPreviewKeyEvent {
        if (it.key !in okKeys) return@onPreviewKeyEvent false
        if (it.type == KeyEventType.KeyDown && it.nativeKeyEvent.repeatCount == 0) mine[0] = true
        val pass = mine[0]
        if (it.type == KeyEventType.KeyUp) mine[0] = false
        !pass
    }
}

/** Wer OK gedrückt hält, bis ein Fenster aufgeht, soll darin nicht gleich den ersten Knopf auslösen. */
@Composable
fun Modifier.freshKeys(): Modifier {
    val armed = remember { booleanArrayOf(false) }
    return onPreviewKeyEvent {
        if (it.type == KeyEventType.KeyDown && it.nativeKeyEvent.repeatCount == 0) armed[0] = true
        it.key in okKeys && !armed[0]
    }
}
