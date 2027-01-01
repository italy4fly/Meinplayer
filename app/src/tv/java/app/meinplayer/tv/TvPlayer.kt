@file:kotlin.OptIn(ExperimentalFoundationApi::class)

package app.meinplayer.tv

import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.geometry.Offset
import androidx.compose.foundation.Canvas
import androidx.compose.ui.graphics.lerp
import app.meinplayer.ui.rail
import app.meinplayer.ui.painted
import app.meinplayer.ui.accentText
import app.meinplayer.ui.CountRebuild
import app.meinplayer.ui.LiveRed
import app.meinplayer.ui.NavViewModel
import app.meinplayer.ui.FAVORITES
import androidx.lifecycle.viewmodel.compose.viewModel
import android.view.ViewGroup
import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import app.meinplayer.R
import app.meinplayer.data.Keys
import app.meinplayer.graph
import app.meinplayer.playback.PlayState
import app.meinplayer.playback.Playable
import app.meinplayer.playback.PlaybackController
import app.meinplayer.playback.Status
import app.meinplayer.ui.AppIcon
import app.meinplayer.ui.Bar
import app.meinplayer.ui.ChannelLogo
import app.meinplayer.ui.LiveBadge
import app.meinplayer.ui.OnStage
import app.meinplayer.ui.choices
import app.meinplayer.ui.clock
import app.meinplayer.ui.duration
import app.meinplayer.ui.rememberNow
import app.meinplayer.ui.rememberPart
import app.meinplayer.ui.rememberPrograms
import app.meinplayer.ui.surround
import app.meinplayer.ui.trackLabel
import kotlinx.coroutines.delay

/** Was gerade über dem Bild liegt. */
private enum class Layer { NONE, INFO, CONTROLS, CHANNELS }
private enum class Sheet { QUALITY, TRACKS, SLEEP, MORE }

@OptIn(UnstableApi::class)
private enum class Aspect(val label: String, val mode: Int) {
    FIT("Original", AspectRatioFrameLayout.RESIZE_MODE_FIT), ZOOM("Zoom", AspectRatioFrameLayout.RESIZE_MODE_ZOOM), FILL("Gestreckt", AspectRatioFrameLayout.RESIZE_MODE_FILL),
}

private val digits = listOf(Key.Zero, Key.One, Key.Two, Key.Three, Key.Four, Key.Five, Key.Six, Key.Seven, Key.Eight, Key.Nine)
private val padDigits = listOf(Key.NumPad0, Key.NumPad1, Key.NumPad2, Key.NumPad3, Key.NumPad4, Key.NumPad5, Key.NumPad6, Key.NumPad7, Key.NumPad8, Key.NumPad9)

/**
 * Bild ohne alles, bis man eine Taste drückt.
 * [state] kommt ohne die laufende Stelle; nur der Balken liest sie.
 * Live: hoch/runter schaltet um, links öffnet die Senderliste, OK die Bedienung. Film: OK hält an, links/rechts spult.
 */
@OptIn(UnstableApi::class)
@Composable
fun TvPlayer(state: PlayState, nav: NavViewModel = viewModel()) {
    val graph = LocalContext.current.graph
    val controller = graph.player
    val player by controller.local.collectAsStateWithLifecycle()
    val library by graph.repository.library.collectAsStateWithLifecycle()
    val item = state.item ?: return
    CountRebuild("Fernseher")
    val live = item as? Playable.Live
    val spots = remember { Spots() }
    val root = remember { FocusRequester() }
    var layer by remember { mutableStateOf(Layer.INFO) }
    var sheet by remember { mutableStateOf<Sheet?>(null) }
    var panel by remember { mutableIntStateOf(0) }
    var touched by remember { mutableLongStateOf(0L) }
    var aspect by remember { mutableStateOf(Aspect.FIT) }
    var typed by remember { mutableStateOf("") }
    /** Eine Nummer, zu der es keinen Sender gibt. */
    var missing by remember { mutableStateOf<Int?>(null) }
    /** Ziel beim Spulen; gesprungen wird erst, wenn man kurz loslässt. */
    var target by remember { mutableStateOf<Long?>(null) }
    /** Der Sender davor, für den Sprung zurück. */
    var before by remember { mutableStateOf<Playable.Live?>(null) }
    /** Nur was eine Weile lief, zählt als "davor" – nicht, woran man beim Umschalten vorbeikam. */
    var watched by remember { mutableStateOf<Playable.Live?>(null) }
    var shown by remember { mutableStateOf(live?.channel?.key) }
    var held by remember { mutableStateOf<Key?>(null) }
    /** Die Bedienung ging durchs Spulen auf: Dann steht man auf dem Balken und nicht auf einem Knopf. */
    var scrubbing by remember { mutableStateOf(false) }
    val current by rememberUpdatedState(state)

    fun touch() { touched = System.nanoTime() }
    fun show(l: Layer) { if (layer != l) scrubbing = false; layer = l; touch() }
    fun zap(delta: Int) { controller.step(delta); show(Layer.INFO) }
    fun scrub(delta: Long, repeat: Int) {
        val s = current
        if (!s.canSeek) return
        // Je länger man hält, desto grösser die Schritte.
        val speed = when { repeat < 6 -> 1; repeat < 20 -> 3; else -> 6 }
        val step = minOf(kotlin.math.abs(delta) * speed, maxOf(kotlin.math.abs(delta), s.durationMs / 80))
        // Nie ganz bis ans Ende: Das gälte als gesehen, und schon liefe die nächste Folge.
        val at = controller.state.value.positionMs
        target = ((target ?: at) + if (delta < 0) -step else step).coerceIn(0, maxOf(at, s.durationMs - 10_000))
        if (layer != Layer.CONTROLS) { show(Layer.CONTROLS); scrubbing = true } else touch()
    }
    fun commit() { target?.let { controller.seekTo(it) }; target = null }

    LaunchedEffect(live?.channel?.key) {
        if (live != null && shown != null && shown != live.channel.key) {
            watched?.takeIf { it.channel.key != live.channel.key }?.let { before = it }
            if (layer == Layer.NONE) show(Layer.INFO)
        }
        shown = live?.channel?.key
    }
    LaunchedEffect(live?.channel?.key, state.status == Status.PLAYING) { if (live != null && state.status == Status.PLAYING) { delay(10_000); watched = live } }
    LaunchedEffect(item.key) { target = null; touch() }
    // "touched" zählt jeden Tastendruck: Gesprungen wird erst nach dem Loslassen.
    LaunchedEffect(target, touched) { if (target != null) { delay(700); commit() } }
    LaunchedEffect(typed) {
        if (typed.isEmpty()) return@LaunchedEffect
        delay(if (typed.length >= 4) 300 else 1_600)
        library?.let { lib -> val n = typed.toIntOrNull() ?: 0; lib.channels.getOrNull(n - 1)?.let { controller.playLive(it, lib.channels) } ?: run { missing = n } }
        typed = ""
        show(Layer.INFO)
    }
    LaunchedEffect(missing) { if (missing != null) { delay(2_000); missing = null } }
    // Zu Ende: zurück dorthin, wo man den Film ausgesucht hat.
    LaunchedEffect(state.status == Status.ENDED) { if (state.status == Status.ENDED) { delay(1_200); controller.collapse() } }
    LaunchedEffect(layer, touched, state.status, sheet) {
        if (sheet != null || state.status == Status.ERROR) return@LaunchedEffect
        val wait = when (layer) { Layer.NONE, Layer.CHANNELS -> return@LaunchedEffect; Layer.INFO -> 5_000L; Layer.CONTROLS -> 6_000L }
        if (state.status == Status.PLAYING) { delay(wait); layer = Layer.NONE }
    }
    val broken = state.status == Status.ERROR
    LaunchedEffect(layer, broken) {
        spots.last = null
        when {
            broken && layer != Layer.CHANNELS -> spots.tend { spots.last != null }
            layer == Layer.CONTROLS || layer == Layer.CHANNELS -> spots.tend { spots.last != null }
            else -> { spots.wanted = null; repeat(20) { if (root.tryFocus()) return@LaunchedEffect; delay(30) } }
        }
    }
    // Erst schliesst Zurück, was über dem Bild liegt, dann den Player.
    BackHandler {
        target = null
        if (layer == Layer.CHANNELS || layer == Layer.CONTROLS && !broken) layer = Layer.NONE else controller.collapse()
    }

    fun digit(k: Key) = digits.indexOf(k).takeIf { it >= 0 } ?: padDigits.indexOf(k)

    /** @return true, wenn die Taste hier schon alles getan hat */
    fun down(e: KeyEvent): Boolean {
        val repeat = e.nativeKeyEvent.repeatCount
        touch()
        when (e.key) {
            Key.MediaPlayPause, Key.Spacebar -> { if (repeat == 0) { commit(); controller.togglePlay(); if (live == null) show(Layer.CONTROLS) }; return true }
            Key.MediaPlay -> { if (repeat == 0 && current.status in setOf(Status.PAUSED, Status.ENDED, Status.ERROR)) { commit(); controller.togglePlay() }; return true }
            Key.MediaPause -> { controller.pause(); show(Layer.CONTROLS); return true }
            Key.MediaStop -> { controller.collapse(); return true }
            Key.ChannelUp, Key.PageUp -> { if (live != null) zap(1); return true }
            Key.ChannelDown, Key.PageDown -> { if (live != null) zap(-1); return true }
            Key.MediaNext -> { controller.step(1); show(Layer.INFO); return true }
            Key.MediaPrevious -> { controller.step(-1); show(Layer.INFO); return true }
            Key.MediaFastForward -> { scrub(30_000, repeat); return true }
            Key.MediaRewind -> { scrub(-30_000, repeat); return true }
            Key.Guide -> { if (live != null) show(Layer.CHANNELS); return true }
            Key.Info, Key.Menu -> { show(Layer.CONTROLS); return true }
        }
        if (live != null && digit(e.key) >= 0 && layer != Layer.CHANNELS) {
            if (repeat == 0 && typed.length < 4) { missing = null; typed += digit(e.key) }
            return true
        }
        val delta = when (e.key) { Key.DirectionLeft -> -10_000L; Key.DirectionRight -> 10_000L; else -> 0L }
        if (live == null && delta != 0L && layer == Layer.CONTROLS && (held == e.key && repeat > 0 || scrubbing && spots.last == null)) { scrub(delta, repeat); return true }
        // Ein toter Sender darf nicht zur Sackgasse werden.
        if (live != null && broken && layer != Layer.CHANNELS && controller.canStep(1)) when (e.key) {
            Key.DirectionUp -> { zap(1); return true }
            Key.DirectionDown -> { zap(-1); return true }
        }
        if (layer == Layer.CONTROLS || layer == Layer.CHANNELS || broken) return false
        if (live != null) when (e.key) {
            Key.DirectionUp -> zap(1)
            Key.DirectionDown -> zap(-1)
            Key.DirectionLeft -> show(Layer.CHANNELS)
            Key.DirectionRight -> show(Layer.CONTROLS)
            in okKeys -> show(Layer.CONTROLS)
            else -> return false
        } else when (e.key) {
            Key.DirectionLeft -> scrub(-10_000, repeat)
            Key.DirectionRight -> scrub(10_000, repeat)
            Key.DirectionUp, Key.DirectionDown -> show(Layer.CONTROLS)
            in okKeys -> { if (repeat == 0) controller.togglePlay(); show(Layer.CONTROLS) }
            else -> return false
        }
        return true
    }

    CompositionLocalProvider(LocalSpots provides spots, LocalContentColor provides Color.White) {
        Box(
            Modifier.fillMaxSize().background(Color.Black)
                // Dahinter wartet noch die Seite, von der man kam: Der Fokus darf nicht dorthin entwischen.
                .focusProperties { onExit = { if (requestedFocusDirection != FocusDirection.Enter && requestedFocusDirection != FocusDirection.Exit) cancelFocusChange() } }
                .onPreviewKeyEvent { e ->
                    when {
                        // Eine Taste, die hier gewirkt hat, gehört bis zum Loslassen hierher und löst nicht noch den Knopf aus, der eben erschien.
                        e.type == KeyEventType.KeyUp -> if (held == e.key) { held = null; true } else false
                        e.type != KeyEventType.KeyDown -> false
                        held == e.key && e.nativeKeyEvent.repeatCount > 0 && e.key in okKeys -> true
                        down(e) -> { held = e.key; true }
                        else -> held == e.key && e.nativeKeyEvent.repeatCount > 0
                    }
                }.focusGroup(),
        ) {
            // Hält den Fokus, solange nur das Bild da ist. Daneben statt darum herum: Sonst verschluckte Compose ein Zurück, um vom Knopf hierher zu springen.
            Box(Modifier.fillMaxSize().focusRequester(root).focusable())
            AndroidView(
                factory = { c ->
                    PlayerView(c).apply {
                        useController = false
                        isFocusable = false
                        descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS
                        layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                        setShutterBackgroundColor(android.graphics.Color.BLACK)
                    }
                },
                update = { it.player = player; it.resizeMode = aspect.mode }, onRelease = { it.player = null }, modifier = Modifier.fillMaxSize().semantics { contentDescription = "Video" },
            )

            // Etwas über der Mitte: Darunter liegt die Bedienung, und der Hinweis soll nicht an sie stossen.
            if (state.status == Status.LOADING) Column(Modifier.align(BiasAlignment(0f, -0.3f)).background(Color.Black.copy(alpha = 0.6f), RoundedCornerShape(20.dp)).padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                CircularProgressIndicator(color = Color.White)
                state.notice?.let { Text(it, Modifier.padding(top = 14.dp).announced(), style = MaterialTheme.typography.titleMedium) }
            }
            if (state.status == Status.PAUSED && layer == Layer.NONE) AppIcon(R.drawable.ic_pause, "Angehalten", Modifier.align(Alignment.Center).size(72.dp).background(Color.Black.copy(alpha = 0.5f), CircleShape).padding(14.dp))

            AnimatedVisibility(!broken && (layer == Layer.INFO || layer == Layer.CONTROLS), Modifier.fillMaxSize(), fadeIn(), fadeOut()) {
                Overlay(state, sheet != null || typed.isNotEmpty() || missing != null, layer == Layer.CONTROLS, scrubbing, target, before?.takeIf { it.channel.key != live?.channel?.key }, controller, onBefore = { b -> watched = live; controller.playLive(b.channel, b.siblings) }, onScrub = ::scrub, onOk = { commit(); controller.togglePlay() }, onChannels = { show(Layer.CHANNELS) }, onSheet = { sheet = it }, onPanel = { panel = it })
            }
            if (broken && layer != Layer.CHANNELS) Problem(state, controller) { show(Layer.CHANNELS) }

            AnimatedVisibility(layer == Layer.CHANNELS && live != null, Modifier.fillMaxHeight(), slideInHorizontally { -it }, slideOutHorizontally { -it }) {
                val lib = library
                if (lib != null && live != null) {
                    // Mit der Liste beginnen, durch die gerade umgeschaltet wird.
                    var category by remember {
                        val keys = live.siblings.map { it.key }
                        mutableStateOf(listOf(null, FAVORITES, nav.liveCategory).firstOrNull { c -> channelsOf(lib, c, graph.user.data.value.favorites).map { it.key } == keys })
                    }
                    Row(Modifier.fillMaxHeight().background(Color(0xF5101319)).padding(start = 24.dp, end = 20.dp), Arrangement.spacedBy(12.dp)) {
                        ChannelColumns(lib, category, { category = it }, item.key, live.channel, onLong = { graph.user.toggleFavorite(Keys.live(it.key)) }) { c, list -> show(Layer.INFO); if (c.key != live.channel.key || broken) controller.playLive(c, list) }
                    }
                }
            }

            val corner = Modifier.align(Alignment.TopEnd).padding(EdgeX, EdgeY).smoked(RoundedCornerShape(18.dp)).padding(24.dp, 12.dp)
            missing?.let { Text("Sender $it gibt es nicht", corner.announced(), style = MaterialTheme.typography.headlineSmall) }
            if (typed.isNotEmpty()) Row(corner, verticalAlignment = Alignment.CenterVertically) {
                Text(typed, style = MaterialTheme.typography.displayMedium, color = Color.White)
                Text(library?.channels?.getOrNull((typed.toIntOrNull() ?: 0) - 1)?.name ?: "Kein Sender", Modifier.padding(start = 20.dp).widthIn(max = 260.dp), style = MaterialTheme.typography.headlineSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        sheet?.let { s -> Options(s, state, controller, aspect, { aspect = it }, { sheet = it }, with(LocalDensity.current) { panel.toDp() } + 22.dp + 10.dp) { if (sheet == s) sheet = null; touch() } }
    }
}

@Composable
private fun Overlay(
    state: PlayState, aside: Boolean, controls: Boolean, scrubbing: Boolean, target: Long?, before: Playable.Live?, controller: PlaybackController, onBefore: (Playable.Live) -> Unit, onScrub: (Long, Int) -> Unit, onOk: () -> Unit, onChannels: () -> Unit, onSheet: (Sheet) -> Unit, onPanel: (Int) -> Unit,
) {
    val graph = LocalContext.current.graph
    val item = state.item ?: return
    val live = item as? Playable.Live
    val library by graph.repository.library.collectAsStateWithLifecycle()
    val user by graph.user.data.collectAsStateWithLifecycle()
    Box(Modifier.fillMaxSize().painted(controls) { strong ->
        val high = size.height * 0.25f; val top = Brush.verticalGradient(0f to Color.Black.copy(alpha = if (strong) 0.65f else 0.35f), 1f to Color.Transparent, endY = high)
        onDrawBehind { drawRect(top, size = size.copy(height = high)) }
    }) {
        if (!aside) Clock(Modifier.align(Alignment.TopEnd).padding(EdgeX, EdgeY))
        // Der Schatten hängt am Titel und nicht am Bildschirm: So ist er auch mit grosser Schrift über einem weissen Bild dunkel genug.
        Column(Modifier.align(Alignment.BottomStart).fillMaxWidth().painted(live == null) { title ->
            val rise = (if (title) 130.dp else 60.dp).toPx(); val all = rise + size.height; val at = rise / all
            val dark = Brush.verticalGradient(0f to Color.Transparent, at * 0.5f to Color.Black.copy(alpha = if (title) 0.26f else 0.14f), at to Color.Black.copy(alpha = if (title) 0.60f else 0.34f), (at + 0.3f).coerceAtMost(0.9f) to Color.Black.copy(alpha = 0.66f), 1f to Color.Black.copy(alpha = 0.94f), startY = -rise, endY = size.height)
            onDrawBehind { drawRect(dark, Offset(0f, -rise), size.copy(height = all)) }
        }.padding(start = EdgeX, end = EdgeX, bottom = 22.dp)) {
            if (live == null) {
                Text(item.title, style = MaterialTheme.typography.headlineMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                item.subtitle?.let { Text(it, style = MaterialTheme.typography.titleMedium, color = Color.White.copy(alpha = 0.92f), maxLines = 1, overflow = TextOverflow.Ellipsis) }
            }
            // Alles zum Bedienen liegt auf einer Fläche aus Glas; der Titel steht frei darüber.
            Column(Modifier.padding(top = 12.dp).fillMaxWidth().onSizeChanged { onPanel(it.height) }.smoked(Panel).padding(start = 20.dp, end = 20.dp, top = if (live == null) 4.dp else 16.dp, bottom = if (controls) 8.dp else 14.dp)) {
            if (live != null) NowNext(live, library?.channelNumber?.get(live.channel.key)) else SeekLine(controller, state.durationMs, target, controls, onScrub, onOk)
            if (controls) {
                val playing = state.status == Status.PLAYING || state.status == Status.LOADING
                Entry(if (live != null) "sender" else if (scrubbing) "balken" else "play")
                Row(Modifier.fillMaxWidth().padding(top = 14.dp), Arrangement.spacedBy(6.dp)) {
                    if (live == null) {
                        TvIcon(if (playing) R.drawable.ic_pause else R.drawable.ic_play, if (playing) "Pause" else "Abspielen", "play") { if (state.status == Status.LOADING) controller.pause() else controller.togglePlay() }
                        if (item is Playable.Show) {
                            TvIcon(R.drawable.ic_previous, "Vorige Folge", "zurueck", enabled = controller.canStep(-1)) { controller.step(-1) }
                            TvIcon(R.drawable.ic_next, "Nächste Folge", "weiter", enabled = controller.canStep(1)) { controller.step(1) }
                        }
                        TvIcon(R.drawable.ic_replay, "Von vorn", "vorn", enabled = state.canSeek) { controller.seekTo(0) }
                    } else {
                        TvIcon(R.drawable.ic_list, "Senderliste", "sender", onClick = onChannels)
                        if (before != null) TvIcon(R.drawable.ic_last, before.title, "davor") { onBefore(before) }
                        val key = Keys.live(live.channel.key)
                        TvIcon(if (key in user.favorites) R.drawable.ic_favorite else R.drawable.ic_favorite_border, "Favorit", "favorit", mark = LiveRed.takeIf { key in user.favorites }) { graph.user.toggleFavorite(key) }
                        TvIcon(if (playing) R.drawable.ic_pause else R.drawable.ic_play, if (playing) "Pause" else "Abspielen", "play") { if (state.status == Status.LOADING) controller.pause() else controller.togglePlay() }
                    }
                    Spacer(Modifier.weight(1f))
                    if (live != null && live.channel.variants.size > 1) TvIcon(R.drawable.ic_quality, "Qualität", "qualitaet") { onSheet(Sheet.QUALITY) }
                    TvIcon(R.drawable.ic_audio, "Ton & Text", "ton") { onSheet(Sheet.TRACKS) }
                    TvIcon(R.drawable.ic_aspect, "Bildformat", "format") { onSheet(Sheet.MORE) }
                    TvIcon(R.drawable.ic_timer, "Timer", "timer", on = controller.sleepAt.collectAsStateWithLifecycle().value != null) { onSheet(Sheet.SLEEP) }
                }
            } else if (live != null) Text("▲▼ umschalten     ◀ Senderliste     OK Bedienung", Modifier.padding(top = 10.dp), style = MaterialTheme.typography.labelLarge, color = Color.White.copy(alpha = 0.8f))
            }
        }
    }
}

@Composable
private fun NowNext(item: Playable.Live, number: Int?) {
    val programs = rememberPrograms(item.channel)
    val now = rememberNow()
    val current = programs.firstOrNull { now in it.start until it.end }
    val next = programs.firstOrNull { it.start > now }
    Row(verticalAlignment = Alignment.CenterVertically) {
        ChannelLogo(item.channel, Modifier.size(120.dp, 76.dp))
        Column(Modifier.weight(1f).padding(start = 20.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (number != null) Text("$number", Modifier.padding(end = 10.dp), style = MaterialTheme.typography.titleLarge, color = OnStage)
                Text(item.title, Modifier.weight(1f, false), style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                LiveBadge(Modifier.padding(start = 12.dp))
                Text(item.variant.label, Modifier.padding(start = 10.dp), style = MaterialTheme.typography.labelMedium, color = Color.White.copy(alpha = 0.7f))
            }
            if (current != null) {
                Row(Modifier.padding(top = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(current.title, Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("${clock(current.start)} – ${clock(current.end)}", Modifier.padding(start = 16.dp), style = MaterialTheme.typography.titleSmall)
                }
                Bar(current.progress(now), Modifier.padding(vertical = 8.dp).clip(CircleShape), Color.White.copy(alpha = 0.25f))
            }
            if (next != null) Text("Danach ${clock(next.start)}  ${next.title}", style = MaterialTheme.typography.titleSmall, color = Color.White.copy(alpha = 0.75f), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** Mit den Pfeilen links und rechts spulen; das Ziel steht gross über dem Balken. */
@Composable
private fun SeekLine(controller: PlaybackController, durationMs: Long, target: Long?, active: Boolean, onScrub: (Long, Int) -> Unit, onOk: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    val focused by source.collectIsFocusedAsState()
    val max = durationMs.coerceAtLeast(1)
    val position by controller.state.rememberPart { it.positionMs }
    val shown = target ?: position
    val scrub by rememberUpdatedState(onScrub)
    Row(
        Modifier.fillMaxWidth().padding(top = 10.dp).then(
            if (active) Modifier.spot("balken").onPreviewKeyEvent { e ->
                if (e.key in okKeys) { if (e.type == KeyEventType.KeyDown && e.nativeKeyEvent.repeatCount == 0) onOk(); return@onPreviewKeyEvent true }
                val delta = when (e.key) { Key.DirectionLeft -> -10_000L; Key.DirectionRight -> 10_000L; else -> return@onPreviewKeyEvent false }
                if (e.type == KeyEventType.KeyDown) scrub(delta, e.nativeKeyEvent.repeatCount)
                true
            }.focusable(interactionSource = source) else Modifier,
        ).semantics { contentDescription = "Position ${duration(shown)}" },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(duration(shown), Modifier.width(76.dp), style = if (target != null) MaterialTheme.typography.titleLarge else MaterialTheme.typography.titleSmall, color = if (target != null) accentText else Color.White)
        val color = MaterialTheme.colorScheme.primary; val held = focused || target != null; val fraction = (shown.toFloat() / max).coerceIn(0f, 1f)
        Canvas(Modifier.weight(1f).height(34.dp)) {
            val thick = (if (held) 8.dp else 6.dp).toPx(); val y = size.height / 2
            rail(fraction, y - thick / 2, thick, color, lerp(color, Color.White, 0.5f), Color.White.copy(alpha = 0.26f))
            val at = Offset((size.width * fraction).coerceIn(y / 2, size.width - y / 2), y)
            // Der helle Griff; steht man auf dem Balken, leuchtet ein Ring darum.
            if (active) { if (held) { drawCircle(color, 17.dp.toPx(), at, 0.30f); drawCircle(lerp(color, Color.White, 0.42f), 14.dp.toPx(), at, style = Stroke(2.5.dp.toPx())) }; drawCircle(Here, (if (held) 9.5.dp else 7.dp).toPx(), at) }
        }
        Text(if (durationMs > 0) "−" + duration(durationMs - shown) else "--:--", Modifier.width(84.dp), style = MaterialTheme.typography.titleSmall, textAlign = TextAlign.End)
    }
}

@Composable
private fun Problem(state: PlayState, controller: PlaybackController, onChannels: () -> Unit) {
    Entry("nochmal")
    Column(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.8f)), Arrangement.spacedBy(14.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) {
        AppIcon(R.drawable.ic_error, null, Modifier.size(48.dp))
        Text(state.item?.title.orEmpty(), style = MaterialTheme.typography.titleLarge)
        Text(state.error.orEmpty(), Modifier.width(560.dp).announced(), style = MaterialTheme.typography.titleMedium, color = Color.White.copy(alpha = 0.85f), textAlign = TextAlign.Center)
        Row(Modifier.padding(top = 8.dp), Arrangement.spacedBy(20.dp)) {
            TvButton("Nochmal versuchen", "nochmal", icon = R.drawable.ic_refresh) { controller.retry() }
            if (state.item is Playable.Live) TvButton("Senderliste", "sender", icon = R.drawable.ic_list, onClick = onChannels)
            TvButton("Zurück", "zurueck") { controller.collapse() }
        }
        if (state.item is Playable.Live && controller.canStep(1)) Text("▲▼ nächster Sender", Modifier.padding(top = 6.dp), style = MaterialTheme.typography.labelLarge, color = Color.White.copy(alpha = 0.8f))
    }
}

@Composable
private fun Options(sheet: Sheet, state: PlayState, controller: PlaybackController, aspect: Aspect, onAspect: (Aspect) -> Unit, onSheet: (Sheet) -> Unit, above: androidx.compose.ui.unit.Dp, onClose: () -> Unit) {
    val item = state.item
    when (sheet) {
        Sheet.QUALITY -> if (item is Playable.Live) TvMenu(
            "Qualität", item.channel.variants.map { v -> TvAction(null, v.label, v.rawName, v.streamId == item.variant.streamId) { controller.playLive(item.channel, item.siblings, v) } }, true, above, onClose,
        ) else onClose()
        Sheet.MORE -> TvMenu("Bildformat", Aspect.entries.map { a -> TvAction(null, a.label, selected = a == aspect) { onAspect(a) } }, true, above, onClose)
        Sheet.SLEEP -> {
            val at by controller.sleepAt.collectAsStateWithLifecycle()
            val left = at?.let { ((it - android.os.SystemClock.elapsedRealtime()) / 60_000 + 1).coerceAtLeast(1) }
            TvMenu(
                "Schlummer-Timer",
                listOfNotNull(left?.let { TvAction(R.drawable.ic_close, "Timer ausschalten", "Stoppt in etwa $it Min.") { controller.setSleepTimer(null) } }) + listOf(15, 30, 45, 60, 90, 120).map { m -> TvAction(null, "$m Minuten") { controller.setSleepTimer(m) } }, true, above, onClose,
            )
        }
        Sheet.TRACKS -> {
            val tracks by controller.tracks.collectAsStateWithLifecycle()
            val audio = tracks.choices(C.TRACK_TYPE_AUDIO)
            val text = tracks.choices(C.TRACK_TYPE_TEXT)
            val sound = audio.mapIndexed { n, (g, i) -> TvAction(R.drawable.ic_audio, trackLabel(g, i, n + 1), surround(g, i), g.isTrackSelected(i)) { controller.selectTrack(g, i) } }
            val titles = if (text.isEmpty()) emptyList() else listOf(TvAction(R.drawable.ic_list, "Untertitel aus") { controller.disableSubtitles() }) +
                text.mapIndexed { n, (g, i) -> TvAction(R.drawable.ic_list, "Untertitel: ${trackLabel(g, i, n + 1)}", null, g.isTrackSelected(i)) { controller.selectTrack(g, i) } }
            val graph = LocalContext.current.graph
            val plain = graph.user.family.collectAsStateWithLifecycle().value.plainSound
            val why = controller.soundHint.collectAsStateWithLifecycle().value
            val help = TvAction(R.drawable.ic_volume, if (plain) "Einfachen Ton ausschalten" else "Kein Ton? Einfachen Ton einschalten", why ?: "Startet das Bild kurz neu") { controller.plainSound(!plain) }
            TvMenu("Ton und Untertitel", sound + titles + help, true, above, onClose)
        }
    }
}
