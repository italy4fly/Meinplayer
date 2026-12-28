package app.meinplayer.ui

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.foundation.clickable
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.verticalScroll
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.key
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.meinplayer.data.Keys
import app.meinplayer.playback.PlayState
import app.meinplayer.playback.Playable
import app.meinplayer.playback.PlaybackController
import app.meinplayer.playback.Status
import kotlinx.coroutines.delay
import androidx.compose.foundation.lazy.items
import androidx.compose.animation.fadeOut
import androidx.compose.animation.fadeIn
import androidx.compose.foundation.layout.widthIn
import java.util.Locale
import app.meinplayer.Hint
import app.meinplayer.appGraph
import app.meinplayer.sinceBoot
import app.meinplayer.playback.Track
import app.meinplayer.playback.Picture
import kotlin.math.roundToInt
import java.awt.image.BufferedImage
import java.awt.Point
import java.awt.Toolkit
import org.jetbrains.skia.SamplingMode
import org.jetbrains.skia.Rect
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.ColorType
import org.jetbrains.skia.ImageInfo
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.onPointerEvent
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.focusable
import androidx.compose.foundation.Canvas
import app.meinplayer.R
import org.jetbrains.skia.Image as SkiaImage

private enum class Sheet { MORE, TRACKS, QUALITY, SLEEP }

/** Wie das Bild in ein anders geformtes Fenster passt. */
private enum class Aspect(val label: String) { FIT("Ganzes Bild"), FILL("Ausfüllen"), WIDE("Gestreckt auf 16:9");

    fun next() = entries[(ordinal + 1) % entries.size]
}

/** Zeichnet das laufende Video. */
@Composable
fun VideoImage(picture: Picture, modifier: Modifier = Modifier, fill: Boolean = false, stretch: Boolean = false) {
    val holder = remember(picture) { object { var image: SkiaImage? = null; var drawn = -1L } }
    DisposableEffect(holder) { onDispose { holder.image?.close(); holder.image = null } }
    Canvas(modifier.clipToBounds()) {
        val count = picture.count
        if (count != holder.drawn) {
            holder.image?.close()
            holder.image = picture.read { pixels, w, h -> SkiaImage.makeRaster(ImageInfo(w, h, ColorType.BGRA_8888, ColorAlphaType.OPAQUE), pixels, w * 4) }
            holder.drawn = count
        }
        val image = holder.image ?: return@Canvas
        val ratio = if (stretch) 16f / 9f else picture.shape.takeIf { it > 0f } ?: (image.width.toFloat() / image.height)
        val wide = size.width / size.height > ratio
        val w = if (wide != fill) size.height * ratio else size.width
        val h = if (wide != fill) size.height else size.width / ratio
        val left = (size.width - w) / 2; val top = (size.height - h) / 2
        drawIntoCanvas { it.nativeCanvas.drawImageRect(image, Rect.makeWH(image.width.toFloat(), image.height.toFloat()), Rect.makeXYWH(left, top, w, h), SamplingMode.LINEAR, null, true) }
    }
}

private val hidden = runCatching { PointerIcon(Toolkit.getDefaultToolkit().createCustomCursor(BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB), Point(0, 0), "leer")) }.getOrDefault(PointerIcon.Default)

@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun PlayerScreen(state: PlayState, shell: Shell) {
    val controller = appGraph().player
    val item = state.item ?: return
    var controls by remember { mutableStateOf(true) }
    var moved by remember { mutableIntStateOf(0) }
    var over by remember { mutableStateOf(false) }
    var dragging by remember { mutableStateOf(false) }
    var sheet by remember { mutableStateOf<Sheet?>(null) }
    var aspect by remember { mutableStateOf(Aspect.FIT) }
    val focus = remember { FocusRequester() }
    var wheel by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(sheet) { if (sheet == null) focus.requestFocus() }
    LaunchedEffect(moved, shell.stirred, over, dragging, sheet, state.status, shell.channels) {
        controls = true
        // Auf den Knöpfen ruhend, angehalten oder bei einem Fehler bleibt alles stehen.
        if (over || dragging || sheet != null || state.status != Status.PLAYING) return@LaunchedEffect
        delay(3_000)
        controls = false
    }
    Box(
        Modifier.fillMaxSize().background(Color.Black).focusRequester(focus).focusable()
            .pointerHoverIcon(if (controls) PointerIcon.Default else hidden)
            .onPointerEvent(PointerEventType.Move) { moved++ }
            .onPointerEvent(PointerEventType.Scroll) { e ->
                if (shell.channels) return@onPointerEvent
                // Ein Touchpad schickt viele winzige Schritte, ein Mausrad ganze.
                wheel -= e.changes.first().scrollDelta.y
                val steps = wheel.toInt()
                if (steps != 0) { wheel -= steps; controller.louder(steps * 5); moved++ }
            },
    ) {
        Box(Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures(onDoubleTap = { shell.toggleFullscreen() }, onTap = { if (shell.channels) shell.channels = false else controller.togglePlay() }) }) {
            VideoImage(controller.picture, Modifier.fillMaxSize(), aspect == Aspect.FILL, aspect == Aspect.WIDE)
        }
        if (state.status == Status.LOADING) Column(Modifier.align(Alignment.Center), Arrangement.spacedBy(16.dp), Alignment.CenterHorizontally) {
            CircularProgressIndicator(Modifier.size(56.dp), strokeWidth = 3.dp)
            Text(state.notice ?: item.title, color = Color.White, style = MaterialTheme.typography.titleMedium)
        }
        if (state.status == Status.ERROR) Problem(state, controller, shell)
        AnimatedVisibility(controls && !shell.small, enter = fadeIn(tween(120)), exit = fadeOut(tween(300))) {
            Controls(state, controller, shell, aspect, { over = it }, { dragging = it }, { aspect = aspect.next() }) { sheet = it }
        }
        if (shell.small && controls) SmallControls(state, controller, shell)
        val quiet by controller.soundHint.collectAsStateWithLifecycle()
        quiet?.let { Row(Modifier.align(Alignment.TopCenter).padding(top = 72.dp).background(Color.Black.copy(alpha = 0.7f), CircleShape).padding(horizontal = 18.dp, vertical = 10.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
            AppIcon(R.drawable.ic_mute, null, Modifier.size(20.dp), MaterialTheme.colorScheme.primary); Text(it)
        } }
        Loud(controller)
        ChannelPanel(state, controller, shell)
    }
    sheet?.let { Options(it, state, controller, aspect, { aspect = aspect.next() }, { s -> sheet = s }) { sheet = null } }
}

/** Beim Drehen am Mausrad kurz zeigen, wie laut es ist. */
@Composable
private fun BoxScope.Loud(controller: PlaybackController) {
    val volume by controller.volume.collectAsStateWithLifecycle()
    var shown by remember { mutableStateOf(false) }
    var first by remember { mutableStateOf(true) }
    LaunchedEffect(volume) { if (first) { first = false; return@LaunchedEffect }; shown = true; delay(900); shown = false }
    AnimatedVisibility(shown, Modifier.align(Alignment.TopCenter).padding(top = 24.dp), enter = fadeIn(), exit = fadeOut()) {
        Row(Modifier.background(Color.Black.copy(alpha = 0.7f), CircleShape).padding(horizontal = 18.dp, vertical = 10.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
            AppIcon(if (volume.muted) R.drawable.ic_mute else R.drawable.ic_volume, null, Modifier.size(20.dp), Color.White)
            Text(if (volume.muted) "Stumm" else "${volume.percent} %", color = Color.White, style = MaterialTheme.typography.labelLarge)
        }
    }
}

@Composable
private fun BoxScope.Problem(state: PlayState, controller: PlaybackController, shell: Shell) = Column(
    Modifier.align(Alignment.Center).widthIn(max = 520.dp).padding(24.dp), Arrangement.spacedBy(16.dp), Alignment.CenterHorizontally,
) {
    AppIcon(R.drawable.ic_error, null, Modifier.size(48.dp), MaterialTheme.colorScheme.error)
    Text(state.error.orEmpty(), color = Color.White, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Button({ controller.retry() }) { Text("Nochmal versuchen") }
        if (state.item is Playable.Live && !shell.small) FilledTonalButton({ shell.channels = true }) { Text("Senderliste") }
    }
}

@OptIn(ExperimentalComposeUiApi::class)
private fun Modifier.watched(onOver: (Boolean) -> Unit) = onPointerEvent(PointerEventType.Enter) { onOver(true) }.onPointerEvent(PointerEventType.Exit) { onOver(false) }

@Composable
private fun Controls(state: PlayState, controller: PlaybackController, shell: Shell, aspect: Aspect, onOver: (Boolean) -> Unit, onDrag: (Boolean) -> Unit, onAspect: () -> Unit, onSheet: (Sheet) -> Unit) {
    val item = state.item ?: return
    val live = item as? Playable.Live
    DisposableEffect(Unit) { onDispose { onOver(false) } }
    Box(Modifier.fillMaxSize().drawBehind { drawRect(Brush.verticalGradient(0f to Color.Black.copy(alpha = 0.72f), 0.2f to Color.Transparent, 0.62f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.85f))) }) {
        Row(Modifier.fillMaxWidth().watched(onOver).padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            ActionIcon(R.drawable.ic_back, "Zurück · das Bild läuft klein weiter", tint = Color.White) { controller.expanded.value = false }
            Column(Modifier.weight(1f).padding(horizontal = 8.dp)) {
                Text(item.title, style = MaterialTheme.typography.titleLarge, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                (item.subtitle ?: live?.variant?.label)?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = Color.White.copy(alpha = 0.75f), maxLines = 1, overflow = TextOverflow.Ellipsis) }
            }
            if (live != null) {
                val store = appGraph().user
                val user by store.data.collectAsStateWithLifecycle()
                FavoriteButton(Keys.live(live.channel.key) in user.favorites) { store.toggleFavorite(Keys.live(live.channel.key)) }
            }
            ActionIcon(R.drawable.ic_close, "Beenden", tint = Color.White) { controller.stop() }
        }
        Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().watched(onOver).padding(horizontal = 20.dp, vertical = 12.dp), Arrangement.spacedBy(6.dp)) {
            if (live != null) NowNext(live) else SeekBar(state, controller, onDrag)
            BoxWithConstraints { val room = maxWidth; Row(verticalAlignment = Alignment.CenterVertically) {
                // Wird es eng, wandert das Seltenere in ein eigenes Fenster. Vollbild bleibt immer da.
                val wide = room >= 640.dp
                val steps = item is Playable.Live || item is Playable.Show
                if (steps) ActionIcon(R.drawable.ic_previous, if (live != null) "Voriger Sender (←)" else "Vorige Folge", tint = Color.White, enabled = controller.canStep(-1)) { controller.step(-1) }
                if (live == null) ActionIcon(R.drawable.ic_replay10, "10 Sekunden zurück (←)", tint = Color.White, enabled = state.canSeek) { controller.seekBy(-10_000) }
                val playing = state.status == Status.PLAYING || state.status == Status.LOADING
                Hint(if (playing) "Pause (Leertaste)" else "Abspielen (Leertaste)", Modifier.padding(horizontal = 6.dp)) {
                    FilledIconButton({ controller.togglePlay() }, Modifier.size(52.dp)) {
                        AppIcon(if (playing) R.drawable.ic_pause else if (state.status == Status.ENDED) R.drawable.ic_replay else R.drawable.ic_play, if (playing) "Pause" else "Abspielen", Modifier.size(30.dp))
                    }
                }
                if (live == null) ActionIcon(R.drawable.ic_forward10, "10 Sekunden vor (→)", tint = Color.White, enabled = state.canSeek) { controller.seekBy(10_000) }
                if (steps) ActionIcon(R.drawable.ic_next, if (live != null) "Nächster Sender (→)" else "Nächste Folge", tint = Color.White, enabled = controller.canStep(1)) { controller.step(1) }
                val volume by controller.volume.collectAsStateWithLifecycle()
                ActionIcon(if (volume.muted || volume.percent == 0) R.drawable.ic_mute else R.drawable.ic_volume, if (volume.muted) "Ton einschalten (M)" else "Stumm schalten (M)", tint = Color.White) { controller.toggleMute() }
                if (room >= 760.dp) SlimSlider(if (volume.muted) 0f else volume.percent / 100f, { controller.setVolume((it * 100).roundToInt()) }, "Lautstärke", Modifier.width(110.dp))
                Spacer(Modifier.weight(1f))
                if (live != null) ActionIcon(R.drawable.ic_list, "Senderliste (L)", tint = Color.White) { shell.channels = !shell.channels }
                if (!wide) ActionIcon(R.drawable.ic_more, "Ton, Qualität, Bildformat und Timer", tint = Color.White) { onSheet(Sheet.MORE) }
                if (wide) ActionIcon(R.drawable.ic_audio, "Ton und Untertitel", tint = Color.White) { onSheet(Sheet.TRACKS) }
                if (wide && live != null && live.channel.variants.size > 1) ActionIcon(R.drawable.ic_quality, "Qualität", tint = Color.White) { onSheet(Sheet.QUALITY) }
                if (wide) ActionIcon(R.drawable.ic_aspect, "Bildformat: ${aspect.label}", tint = Color.White, onClick = onAspect)
                if (wide) ActionIcon(R.drawable.ic_timer, "Schlummer-Timer", tint = Color.White) { onSheet(Sheet.SLEEP) }
                ActionIcon(R.drawable.ic_pip, "Kleines Fenster über allen anderen (P)", tint = Color.White) { shell.toggleSmall() }
                ActionIcon(R.drawable.ic_fullscreen, if (shell.fullscreen) "Vollbild verlassen (F)" else "Vollbild (F)", tint = Color.White) { shell.toggleFullscreen() }
            } }
        }
    }
}

@Composable
private fun BoxScope.SmallControls(state: PlayState, controller: PlaybackController, shell: Shell) = Row(
    Modifier.align(Alignment.BottomCenter).padding(8.dp).background(Color.Black.copy(alpha = 0.6f), CircleShape).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically,
) {
    val playing = state.status == Status.PLAYING || state.status == Status.LOADING
    if (state.item is Playable.Live) ActionIcon(R.drawable.ic_previous, "Voriger Sender", tint = Color.White) { controller.step(-1) }
    ActionIcon(if (playing) R.drawable.ic_pause else R.drawable.ic_play, if (playing) "Pause" else "Abspielen", tint = Color.White) { controller.togglePlay() }
    if (state.item is Playable.Live) ActionIcon(R.drawable.ic_next, "Nächster Sender", tint = Color.White) { controller.step(1) }
    ActionIcon(R.drawable.ic_pip, "Zurück zum grossen Fenster", tint = Color.White) { shell.toggleSmall() }
}

@Composable
private fun NowNext(live: Playable.Live) {
    val programs = rememberPrograms(live.channel)
    val now = rememberNow()
    val current = programs.firstOrNull { now in it.start until it.end }
    val next = programs.firstOrNull { it.start > now }
    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        LiveBadge()
        if (current != null) {
            Text(current.title, Modifier.weight(1f, false), color = Color.White, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("bis ${clock(current.end)}", color = Color.White.copy(alpha = 0.75f), style = MaterialTheme.typography.labelLarge)
            Bar(current.progress(now), Modifier.width(160.dp).clip(CircleShape), Color.White.copy(alpha = 0.22f))
        }
        if (next != null) Text("Danach ${clock(next.start)}  ${next.title}", Modifier.weight(1f, false), color = Color.White.copy(alpha = 0.75f), style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun SeekBar(state: PlayState, controller: PlaybackController, onDrag: (Boolean) -> Unit) {
    var target by remember { mutableStateOf<Float?>(null) }
    val duration = state.durationMs
    val fraction = target ?: if (duration > 0) (state.positionMs.toFloat() / duration).coerceIn(0f, 1f) else 0f
    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        Text(duration((fraction * duration).toLong()), color = Color.White, style = MaterialTheme.typography.labelLarge)
        SlimSlider(fraction, { target = it; onDrag(true) }, "Position", Modifier.weight(1f), state.canSeek) { target?.let { controller.seekTo((it * duration).toLong()) }; target = null; onDrag(false) }
        Text(duration(duration), color = Color.White, style = MaterialTheme.typography.labelLarge)
    }
}

/** Umschalten, ohne das laufende Bild zu verlassen. */
@Composable
private fun BoxScope.ChannelPanel(state: PlayState, controller: PlaybackController, shell: Shell) {
    val item = state.item as? Playable.Live ?: return
    AnimatedVisibility(shell.channels, Modifier.align(Alignment.CenterEnd), enter = slideInHorizontally { it }, exit = slideOutHorizontally { it }) {
        val list = rememberLazyListState((item.siblings.indexOfFirst { it.key == item.channel.key } - 2).coerceAtLeast(0))
        Column(Modifier.fillMaxHeight().width(400.dp).background(Color(0xF0111723)).pointerInput(Unit) { detectTapGestures { } }) {
            Row(Modifier.padding(start = 20.dp, top = 8.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Sender", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                ActionIcon(R.drawable.ic_close, "Senderliste schließen") { shell.channels = false }
            }
            val store = appGraph().user
            val user by store.data.collectAsStateWithLifecycle()
            LazyColumn(Modifier.fillMaxSize(), list) {
                items(item.siblings, key = { it.key }) { c ->
                    ChannelRow(c, Keys.live(c.key) in user.favorites, c.key == item.channel.key, { store.toggleFavorite(Keys.live(c.key)) }, null) { controller.playLive(c, item.siblings) }
                }
            }
        }
    }
}

// ---- Auswahl-Fenster ----

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Options(sheet: Sheet, state: PlayState, controller: PlaybackController, aspect: Aspect, onAspect: () -> Unit, onSheet: (Sheet) -> Unit, onClose: () -> Unit) = GlassSheet(onClose) {
    Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
        when (sheet) {
            Sheet.MORE -> {
                Option("Ton und Untertitel", null, false) { onSheet(Sheet.TRACKS) }
                if (((state.item as? Playable.Live)?.channel?.variants?.size ?: 0) > 1) Option("Qualität", null, false) { onSheet(Sheet.QUALITY) }
                Option("Bildformat", aspect.label, false, onAspect)
                Option("Schlummer-Timer", null, false) { onSheet(Sheet.SLEEP) }
            }
            Sheet.QUALITY -> (state.item as? Playable.Live)?.let { item ->
                SheetTitle("Qualität")
                item.channel.variants.forEach { v -> Option(v.label, v.rawName, v.streamId == item.variant.streamId) { onClose(); controller.playLive(item.channel, item.siblings, v) } }
            }
            Sheet.TRACKS -> {
                val tracks by controller.tracks.collectAsStateWithLifecycle()
                SheetTitle("Ton")
                if (tracks.audio.isEmpty()) Option("Keine Tonspur vorhanden", null, false, onClose)
                tracks.audio.forEach { t -> Option(name(t), t.label.takeIf { t.language != null }, t.id == tracks.audioId) { onClose(); controller.selectAudio(t) } }
                if (tracks.text.isNotEmpty()) {
                    SheetTitle("Untertitel")
                    Option("Aus", null, tracks.textId < 0) { onClose(); controller.selectSubtitles(null) }
                    tracks.text.forEach { t -> Option(name(t), t.label.takeIf { t.language != null }, t.id == tracks.textId) { onClose(); controller.selectSubtitles(t) } }
                }
            }
            Sheet.SLEEP -> {
                SheetTitle("Schlummer-Timer")
                val at by controller.sleepAt.collectAsStateWithLifecycle()
                at?.let { Option("Timer ausschalten", "Stoppt in etwa ${((it - sinceBoot()) / 60_000 + 1).coerceAtLeast(1)} Min.", false) { onClose(); controller.setSleepTimer(null) } }
                listOf(15, 30, 45, 60, 90, 120).forEach { m -> Option("$m Minuten", null, false) { onClose(); controller.setSleepTimer(m) } }
            }
        }
    }
}

private fun name(t: Track): String = t.language?.let { Locale.forLanguageTag(it).getDisplayLanguage(Locale.GERMAN) }?.takeIf { it.isNotBlank() }?.replaceFirstChar(Char::uppercase) ?: t.label.ifBlank { "Spur ${t.id}" }

@Composable
private fun SheetTitle(text: String) = Text(text, Modifier.padding(horizontal = 24.dp, vertical = 8.dp), style = MaterialTheme.typography.titleLarge)

@Composable
private fun Option(title: String, detail: String?, selected: Boolean, onClick: () -> Unit) = Row(
    Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 24.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically,
) {
    Column(Modifier.weight(1f)) {
        Text(title, style = MaterialTheme.typography.bodyLarge, color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
        if (detail != null) Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    if (selected) AppIcon(R.drawable.ic_check, "Ausgewählt", tint = MaterialTheme.colorScheme.primary)
}
