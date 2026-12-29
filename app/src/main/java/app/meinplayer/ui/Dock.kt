package app.meinplayer.ui

import android.content.Context
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imeAnimationTarget
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsIgnoringVisibility
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import androidx.core.content.edit
import app.meinplayer.R
import app.meinplayer.graph
import app.meinplayer.playback.PlayState
import app.meinplayer.playback.Playable
import app.meinplayer.playback.PlaybackController
import app.meinplayer.playback.Status
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

// Weiterschauen beim Stöbern, nur auf dem Fold: Zurück macht das Bild klein, statt es zu beenden.
//
// Es ist immer dieselbe PlayerView mit derselben SurfaceView, sie wechselt nur Platz und Grösse. Eine SurfaceView, weil sie am wenigsten Strom braucht und HDR
// zeigt. Sie liegt hinter der App und scheint durch ein Loch: Runde Ecken entstehen von selbst, wenn man das Loch rundet. Weichzeichnen lässt sie sich nicht,
// darum liegt über dem Bild kein Glas, und die Knöpfe stehen daneben.

internal enum class Corner(val top: Boolean, val left: Boolean, val words: String) {
    TOP_LEFT(true, true, "Nach oben links schieben"), TOP_RIGHT(true, false, "Nach oben rechts schieben"),
    BOTTOM_LEFT(false, true, "Nach unten links schieben"), BOTTOM_RIGHT(false, false, "Nach unten rechts schieben"),
}

/** In welcher Ecke das kleine Bild wohnt. Gilt für dieses Gerät und bleibt auch nach einem Neustart. */
internal class DockSpot(context: Context) {
    private val store = context.getSharedPreferences("kleinesbild", Context.MODE_PRIVATE)
    var corner by mutableStateOf(Corner.entries.firstOrNull { it.name == store.getString("ecke", null) } ?: Corner.BOTTOM_RIGHT)
        private set
    fun move(to: Corner) { if (to != corner) { corner = to; store.edit { putString("ecke", to.name) } } }
}

/** @param frame das ganze kleine Fenster  @param picture darin das Bild */
internal class DockPlace(val frame: DpRect, val picture: DpRect)

private val EDGE = 12.dp
/** So hoch ist die Kopfzeile der Seiten. */
private val HEAD = 64.dp

/** Wie viel Platz das kleine Bild hat. Aufgeklappt ist es ein Fenster in einer Ecke, zugeklappt eine Leiste über den Reitern. */
internal data class DockRoom(val posture: Posture, val top: Dp, val bottom: Dp, val right: Dp, val fontScale: Float) {
    private val wide get() = posture.wide
    private val letters = (fontScale - 1f).coerceIn(0f, 1f)
    // Nie breiter als eine Hälfte, und in einem niedrigen Fenster nicht höher als ein gutes Drittel davon.
    val width = if (wide) minOf(300.dp, (posture.size.width - RAIL) / 2 - EDGE * 2, posture.size.height * 0.36f * 16 / 9) else (posture.size.width - EDGE * 2).coerceAtMost(560.dp)
    val height = if (wide) width * 9 / 16 + 56.dp + 24.dp * letters else 72.dp + 28.dp * letters
    /** So viel muss eine Seite am Rand frei lassen, damit nichts dauerhaft unter dem kleinen Fenster liegt. */
    val need = height + EDGE

    fun place(corner: Corner): DockPlace {
        val size = posture.size
        if (!wide) {
            val left = (size.width - width) / 2
            val y = size.height - bottom - 8.dp - tabHeight(fontScale) - 8.dp - height
            val picture = 56.dp
            return DockPlace(DpRect(left, y, left + width, y + height), DpRect(left + 8.dp, y + (height - picture) / 2, left + 8.dp + picture * 16 / 9, y + (height + picture) / 2))
        }
        // Aufgestellt wie ein Laptop bleibt es, wo es ist: Weder oben noch unten reicht es bis zum Knick, und beim Aufstellen springt nichts.
        val x = if (corner.left) RAIL + EDGE else size.width - right - EDGE - width
        val y = if (corner.top) top + HEAD + 4.dp else size.height - bottom - EDGE - height
        return DockPlace(DpRect(x, y, x + width, y + height), DpRect(x, y, x + width, y + width * 9 / 16))
    }

    /** So weit weicht es der Tastatur nach oben aus: Wer beim Schauen etwas sucht, soll weiterschauen können. Aufgestellt bleibt der Knick frei. */
    fun lift(corner: Corner, keyboard: Dp): Dp {
        if (keyboard <= 0.dp || wide && corner.top) return 0.dp
        val frame = place(corner).frame
        val free = posture.size.height - keyboard
        val edge = (posture.table?.first?.takeIf { wide && it in (free - height)..free } ?: free) - if (wide) EDGE else 8.dp
        return (frame.bottom - edge).coerceIn(0.dp, (frame.top - top - 4.dp).coerceAtLeast(0.dp))
    }
}

/** Im grossen Player sind die Leisten des Systems weg, danach kommen sie zurück. Das kleine Bild rechnet von Anfang an mit ihnen, sonst rutschte es nach. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun rememberDockRoom(posture: Posture): DockRoom {
    val bars = WindowInsets.systemBarsIgnoringVisibility.union(WindowInsets.displayCutout)
    return with(LocalDensity.current) { DockRoom(posture, bars.getTop(this).toDp(), WindowInsets.systemBarsIgnoringVisibility.getBottom(this).toDp(), bars.getRight(this, LocalLayoutDirection.current).toDp(), fontScale) }
}

/** Wie hoch die Tastatur steht, wenn sie fertig aufgegangen ist: So rechnet niemand bei jedem Bild ihrer Bewegung neu. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun keyboardHeight(): Dp = with(LocalDensity.current) { WindowInsets.imeAnimationTarget.getBottom(this).toDp() }

/** Wo der Finger das Fenster gerade hat, gemessen von seinem festen Platz aus. */
internal class DockHand(private val spot: DockSpot, private val room: () -> DockRoom, private val scope: CoroutineScope, private val density: () -> Density, private val feel: (Feel) -> Unit) {
    val offset = Animatable(Offset.Zero, Offset.VectorConverter)
    private val speed = VelocityTracker()
    /** Hier ist der Finger wirklich. [offset] kommt erst einen Moment später nach, davon weiterzurechnen verlöre schnelle Bewegungen. */
    private var held = Offset.Zero
    private fun at(c: Corner) = with(density()) { room().place(c).frame.toRect() }

    fun start() { speed.resetTracking(); held = offset.value }
    fun drag(time: Long, by: Offset) {
        val to = held + by; held = to
        speed.addPosition(time, to)
        scope.launch { offset.snapTo(to) }
    }
    /** Ein Schubs genügt: Entscheidend ist, wohin das Fenster noch gleiten würde. */
    fun drop() {
        val v = speed.calculateVelocity()
        val centre = at(spot.corner).center + held + Offset(v.x, v.y) * 0.12f
        val middle = Corner.entries.map { at(it).center }.let { all -> Offset(all.map { it.x }.average().toFloat(), all.map { it.y }.average().toFloat()) }
        move(Corner.entries.first { it.top == centre.y < middle.y && it.left == centre.x < middle.x }, held)
    }
    fun move(to: Corner, at: Offset = offset.value) {
        val from = at(spot.corner).topLeft + at
        spot.move(to)
        feel(Feel.SNAP)
        scope.launch { offset.snapTo(from - at(to).topLeft); offset.animateTo(Offset.Zero, spring(0.82f, 420f)) }
    }
}

@Composable
internal fun rememberDockHand(room: DockRoom): DockHand {
    val spot = LocalContext.current.graph.dockSpot
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val feel = rememberTouch()
    val now = remember { arrayOf<Any>(room, density) }.also { it[0] = room; it[1] = density }
    return remember(spot) { DockHand(spot, { now[0] as DockRoom }, scope, { now[1] as Density }) { feel(it) } }
}

/** Antippen macht gross, Ziehen trägt es in eine andere Ecke. */
private fun Modifier.dockTouch(hand: DockHand?, onOpen: () -> Unit) = pointerInput(hand) { detectTapGestures { onOpen() } }
    .then(if (hand == null) Modifier else Modifier.pointerInput(hand) {
        detectDragGestures({ hand.start() }, hand::drop, hand::drop) { change, by -> change.consume(); hand.drag(change.uptimeMillis, by) }
    })

internal fun DpRect.px(density: Density): Rect = with(density) { toRect() }

/** Ein fester Platz im Fenster. Für alles daneben zählt der ganze Raum. */
internal fun Modifier.dockedAt(place: DpRect) = layout { measurable, room ->
    val r = place.px(this)
    val p = measurable.measure(Constraints.fixed(r.width.toInt(), r.height.toInt()))
    layout(room.maxWidth, room.maxHeight) { p.place(r.left.toInt(), r.top.toInt()) }
}

/** Wo in dieser Fläche das eigentliche Bild steht, ohne schwarze Balken. */
internal fun Rect.fitted(shape: Float): Rect {
    if (isEmpty) return this
    val w = minOf(width, height * shape); val h = w / shape
    return Rect(center - Offset(w / 2, h / 2), androidx.compose.ui.geometry.Size(w, h))
}

/** Der Weg des Bildes zwischen gross und klein. Angeordnet ist es gleich am Ziel, nur gezeichnet wird es noch unterwegs: So ändert sich die Grösse der Fläche genau einmal. */
internal class Flight(private val from: Rect?) {
    val done = Animatable(if (from == null) 1f else 0f)
    /** @return Vergrösserung und Verschiebung für eine Fläche, die schon bei [to] liegt */
    fun at(to: Rect, shape: Float): Pair<Float, Offset> {
        val t = done.value
        if (from == null || t >= 1f || to.isEmpty) return 1f to Offset.Zero
        val a = from.fitted(shape); val b = to.fitted(shape)
        val scale = lerp(a.width / b.width, 1f, t)
        return scale to Offset(lerp(a.left, b.left, t), lerp(a.top, b.top, t)) - to.topLeft - (b.topLeft - to.topLeft) * scale
    }
}

/** Das Fenster unter und neben dem kleinen Bild: was läuft, Pause und Beenden. @param shown so weit ist es schon eingeblendet */
@Composable
internal fun DockFrame(place: DockPlace, wide: Boolean, state: PlayState, controller: PlaybackController, hand: DockHand, lift: () -> Float, shown: () -> Float) {
    CountRebuild("Kleines Bild")
    val item = state.item ?: return
    val shape = RoundedCornerShape(RoundCard)
    val open = { controller.expanded.value = true }
    Box(
        Modifier.dockedAt(place.frame).graphicsLayer { translationX = hand.offset.value.x; translationY = hand.offset.value.y - lift(); alpha = shown() }
            .shadow(16.dp, shape).background(MaterialTheme.colorScheme.surfaceContainerHigh, shape).border(1.dp, Hairline, shape).dockTouch(hand.takeIf { wide }, open),
    ) {
        Column(Modifier.fillMaxSize().padding(start = if (wide) 0.dp else place.picture.right - place.frame.left)) {
            if (wide) Spacer(Modifier.height(place.picture.bottom - place.picture.top))
            Row(Modifier.weight(1f).padding(start = if (wide) 14.dp else 12.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f).padding(end = 4.dp)) {
                    Text(item.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    SecondLine(state, item, wide)
                }
                when (state.status) {
                    Status.ERROR -> ActionIcon(R.drawable.ic_refresh, "Nochmal versuchen") { controller.retry() }
                    Status.ENDED -> ActionIcon(R.drawable.ic_replay, "Nochmal ansehen") { controller.togglePlay() }
                    Status.LOADING -> ActionIcon(R.drawable.ic_pause, "Pause") { controller.pause() }
                    Status.PLAYING -> ActionIcon(R.drawable.ic_pause, "Pause") { controller.togglePlay() }
                    else -> ActionIcon(R.drawable.ic_play, "Abspielen") { controller.togglePlay() }
                }
                ActionIcon(R.drawable.ic_close, "Beenden") { controller.stop() }
            }
        }
        // Der Strich liegt auf der Naht zwischen Bild und Knöpfen, zugeklappt am unteren Rand.
        if (state.durationMs > 0 && !item.isLive) Box(if (wide) Modifier.padding(top = place.picture.bottom - place.picture.top) else Modifier.align(Alignment.BottomCenter).padding(horizontal = RoundCard)) { Elapsed(state.durationMs) }
    }
}

@Composable
private fun SecondLine(state: PlayState, item: Playable, wide: Boolean) {
    val program = if (item is Playable.Live) { val now = rememberNow(); rememberKnownPrograms(item.channel)?.firstOrNull { now in it.start until it.end }?.title } else null
    val trouble = state.status == Status.ERROR
    val text = when {
        // Aufgeklappt steht der Grund gross im Bild.
        trouble -> if (wide) "Kein Bild" else state.error.orEmpty()
        state.status == Status.LOADING && state.notice != null -> state.notice
        state.status == Status.ENDED -> "Zu Ende"
        state.status == Status.PAUSED -> "Angehalten"
        else -> program ?: item.subtitle ?: return
    }
    Text(
        text, if (trouble && wide || text != state.notice && !trouble) Modifier else Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall, maxLines = if (wide) 1 else 2, overflow = TextOverflow.Ellipsis,
    )
}

/** Was über dem kleinen Bild liegt: nichts, solange es läuft. Es nimmt den Finger entgegen und sagt TalkBack, was sich machen lässt. */
@Composable
internal fun DockPicture(wide: Boolean, state: PlayState, controller: PlaybackController, hand: DockHand) {
    val spot = LocalContext.current.graph.dockSpot
    val open = { controller.expanded.value = true }
    val broken = state.status == Status.ERROR
    Box(
        Modifier.fillMaxSize().dockTouch(hand.takeIf { wide }, open).semantics {
            contentDescription = "Kleines Bild: ${state.item?.title.orEmpty()}"
            onClick("Gross anzeigen") { open(); true }
            // Wer nicht ziehen kann, wählt die Ecke aus der Liste.
            if (wide) customActions = Corner.entries.filter { it != spot.corner }.map { c -> CustomAccessibilityAction(c.words) { hand.move(c); true } }
        }.then(if (broken) Modifier.background(Color.Black.copy(alpha = 0.78f)) else Modifier),
        Alignment.Center,
    ) {
        if (state.status == Status.LOADING) Spinner(Modifier.size(if (wide) 32.dp else 22.dp), Color.White, 2.5.dp)
        if (broken) {
            if (wide) Text(state.error.orEmpty(), Modifier.padding(16.dp).semantics { liveRegion = LiveRegionMode.Polite }, Color.White, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center, maxLines = 6, overflow = TextOverflow.Ellipsis)
            else AppIcon(R.drawable.ic_error, null, Modifier.size(24.dp), Color.White)
        }
    }
}
