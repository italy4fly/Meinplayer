@file:kotlin.OptIn(ExperimentalMaterial3Api::class)

package app.meinplayer.ui

import kotlinx.coroutines.flow.first
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.unit.Dp
import androidx.compose.foundation.layout.RowScope
import androidx.compose.ui.semantics.heading
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.material3.ButtonDefaults
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.runtime.DisposableEffect
import android.widget.Toast
import android.view.accessibility.AccessibilityManager
import android.content.Context
import android.media.AudioManager
import android.view.ViewGroup
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.C
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import app.meinplayer.BuildConfig
import app.meinplayer.GADGET
import app.meinplayer.MainActivity
import app.meinplayer.R
import app.meinplayer.data.Keys
import app.meinplayer.graph
import app.meinplayer.playback.PlayState
import app.meinplayer.playback.Playable
import app.meinplayer.playback.PlaybackController
import app.meinplayer.playback.Status
import kotlinx.coroutines.delay
import java.util.Locale

internal enum class Sheet { QUALITY, TRACKS, SLEEP, SOUND }

private enum class Aspect(val label: String, val mode: Int) {
    @OptIn(UnstableApi::class) FIT("Original", AspectRatioFrameLayout.RESIZE_MODE_FIT),
    @OptIn(UnstableApi::class) ZOOM("Zoom", AspectRatioFrameLayout.RESIZE_MODE_ZOOM),
    @OptIn(UnstableApi::class) FILL("Gestreckt", AspectRatioFrameLayout.RESIZE_MODE_FILL),
}

@Composable
fun PlayerScreen(state: PlayState, inPip: Boolean, docked: Boolean = false) {
    CountRebuild("Player")
    val controller = LocalContext.current.graph.player
    CompositionLocalProvider(LocalContentColor provides Color.White) {
        if (state.casting) CastRemote(state, controller) else LocalPlayer(state, controller, inPip, docked)
    }
}

// ---- Auf dem Handy ----

@OptIn(UnstableApi::class)
@Composable
private fun LocalPlayer(state: PlayState, controller: PlaybackController, inPip: Boolean, docked: Boolean) {
    CountRebuild("Player")
    val activity = LocalActivity.current as? MainActivity
    val player by controller.local.collectAsStateWithLifecycle()
    var controls by remember { mutableStateOf(true) }
    var touched by remember { mutableLongStateOf(0L) }
    var locked by remember { mutableStateOf(false) }
    var channels by remember { mutableStateOf(false) }
    var sheet by remember { mutableStateOf<Sheet?>(null) }
    var panel by remember { mutableIntStateOf(0) }; var stage by remember { mutableIntStateOf(0) }
    // So weit reicht das kleine Fenster rechts, von links und von oben gemessen; null, solange keines offen ist.
    var window by remember { mutableStateOf<Offset?>(null) }
    var aspect by remember { mutableStateOf(Aspect.FIT) }
    var hint by remember { mutableStateOf<Pair<Int, String>?>(null) }
    var hintAt by remember { mutableLongStateOf(0L) }
    val current by rememberUpdatedState(state)

    fun hint(icon: Int, text: String) { hint = icon to text; hintAt = System.nanoTime() }
    val feel = rememberTouch()
    fun touch() { controls = true; touched = System.nanoTime() }

    // Hochkant und aufgeklappt bleibt neben dem breiten Bild viel Platz. Bei Live-TV füllen ihn Sender und Programm von selbst, bei Filmen erst auf Wunsch.
    val posture = rememberPosture()
    val tall = BuildConfig.V4 && (posture.wide || posture.size.width < 600.dp) && posture.size.height - posture.size.width * 9 / 16 >= 340.dp
    var wanted by rememberSaveable(state.item?.isLive) { mutableStateOf(state.item?.isLive == true) }
    // Klein in einer Ecke: Dasselbe Bild läuft weiter, während man die Seiten benutzt.
    val small = docked && !inPip
    val table = posture.table.takeIf { !inPip && !locked && !small }
    val desk = !inPip && !locked && !small && (table != null || tall && wanted && state.item !is Playable.External)
    LaunchedEffect(desk) { if (desk) channels = false }
    // Aufgeklappt gehört die Bedienung unter die Daumen. Neben einer anderen App ist es dafür zu eng.
    val thumbs = BuildConfig.V4 && posture.thumbs

    // Grosse Handys sind quer breit genug für zwei Spalten, ihr Player ist aber trotzdem ans Querformat gebunden.
    val turns = !posture.wide || !BuildConfig.HINGE && minOf(posture.size.width, posture.size.height) < 600.dp

    // Beim Zappen steht der neue Sender sofort da, das Bild darf einen Moment später kommen.
    var zapped by remember { mutableStateOf(false) }
    var shownKey by remember { mutableStateOf(state.item?.key) }
    LaunchedEffect(state.item?.key) {
        if (shownKey == state.item?.key) return@LaunchedEffect
        shownKey = state.item?.key
        zapped = state.item is Playable.Live
        delay(3_000)
        zapped = false
    }

    fun nextAspect() {
        aspect = Aspect.entries[(aspect.ordinal + 1) % Aspect.entries.size]
        hint(R.drawable.ic_aspect, aspect.label)
    }
    val store = LocalContext.current.graph.user
    val favorites by store.data.rememberPart { it.favorites }
    val liked = (state.item as? Playable.Live)?.let { Keys.live(it.channel.key) in favorites } == true
    // Dieselben Werkzeuge in der Leiste, unter dem Bild und auf dem Tisch.
    val timer by controller.sleepAt.collectAsStateWithLifecycle()
    val tools = remember(state.item, desk, tall, table != null, turns, liked, timer != null) { if (!BuildConfig.V4) Tools.NONE else {
        val item = state.item
        val live = item as? Playable.Live
        Tools(
            place = when {
                table != null || item is Playable.External -> null
                desk -> Tool(R.drawable.ic_fullscreen, "Vollbild", "Ganzer Bildschirm") { wanted = false; touch() }
                live != null -> Tool(R.drawable.ic_list, "Sender", "Senderliste") { if (tall) { wanted = true; touch() } else channels = true }
                !tall -> null
                item is Playable.Show -> Tool(R.drawable.ic_list, "Folgen", "Folgen darunter zeigen") { wanted = true; touch() }
                else -> Tool(R.drawable.ic_list, "Mehr", "Mehr darunter zeigen") { wanted = true; touch() }
            },
            heart = live?.let {
                Tool(if (liked) R.drawable.ic_favorite else R.drawable.ic_favorite_border, if (liked) "Gemerkt" else "Merken", if (liked) "Aus Favoriten entfernen" else "Zu Favoriten hinzufügen", tint = if (liked) LiveRed else Color.White) {
                    store.toggleFavorite(Keys.live(it.channel.key)); touch()
                }
            },
            rest = listOfNotNull(
                Tool(R.drawable.ic_audio, "Ton", "Ton und Untertitel") { sheet = Sheet.TRACKS },
                Tool(R.drawable.ic_quality, "Qualität", "Qualität") { sheet = Sheet.QUALITY }.takeIf { (live?.channel?.variants?.size ?: 0) > 1 },
                Tool(R.drawable.ic_aspect, "Format", "Bildformat") { touch(); nextAspect() },
                Tool(R.drawable.ic_timer, "Timer", "Schlummer-Timer", on = timer != null) { sheet = Sheet.SLEEP },
                Tool(R.drawable.ic_lock, "Sperren", "Bildschirm sperren") { locked = true; touch() }.takeIf { table == null },
                Tool(R.drawable.ic_rotate, "Drehen", "Drehen") { activity?.toggleOrientation() }.takeIf { turns && table == null },
            ),
        )
    } }

    LaunchedEffect(hintAt) { if (hint != null) { delay(900); hint = null } }
    var dragging by remember { mutableStateOf(false) }
    val timeouts = LocalAccessibilityManager.current
    LaunchedEffect(controls, touched, state.status, sheet, channels, dragging) {
        if (!controls || dragging || state.status != Status.PLAYING || sheet != null || channels) return@LaunchedEffect
        // Mit TalkBack muss man die Knöpfe erst finden: Dann bleiben sie stehen.
        if (activity?.getSystemService(AccessibilityManager::class.java)?.isTouchExplorationEnabled == true) return@LaunchedEffect
        delay(timeouts?.calculateRecommendedTimeoutMillis(4_000, containsControls = true) ?: 4_000)
        controls = false
    }
    // Zu Ende oder von aussen angehalten: Ein stehendes Bild ohne Knöpfe sieht aus wie abgestürzt.
    LaunchedEffect(state.status) { if (state.status == Status.ENDED) { locked = false; touch() } else if (state.status == Status.PAUSED) touch() }
    var told by remember { mutableStateOf(false) }
    LaunchedEffect(state.status == Status.PLAYING) {
        val audio = activity?.getSystemService(AudioManager::class.java) ?: return@LaunchedEffect
        if (!told && state.status == Status.PLAYING && !inPip && audio.getStreamVolume(AudioManager.STREAM_MUSIC) == 0) {
            told = true
            Toast.makeText(activity, "Dein $GADGET ist auf lautlos. Mit der Lautstärketaste kommt der Ton.", Toast.LENGTH_LONG).show()
        }
    }
    LaunchedEffect(controls, inPip, docked) { if (!docked) activity?.showSystemBars(false) }
    var wasSmall by remember { mutableStateOf(false) }
    // Wieder gross stehen die Knöpfe gleich da.
    LaunchedEffect(docked) { if (docked) { wasSmall = true; locked = false; channels = false; sheet = null } else if (wasSmall) { wasSmall = false; touch() } }

    // Gesperrt heißt gesperrt: Zurück zeigt dann nur den Entsperren-Knopf.
    // Klein gibt es das hier nicht, und gross meldet es sich neu an: So kommt es vor allem dran, was inzwischen auf den Seiten offen ist.
    if (!docked) BackHandler(locked && !inPip && state.status != Status.ERROR) { touch() }

    val density = LocalDensity.current
    val room = if (small) rememberDockRoom(posture) else null
    val place = room?.place(LocalContext.current.graph.dockSpot.corner)
    val hand = room?.let { rememberDockHand(it) }
    // Beim Tippen in der Suche weicht das kleine Bild der Tastatur aus.
    val lift = if (room != null) with(density) { room.lift(LocalContext.current.graph.dockSpot.corner, keyboardHeight()).toPx() } else 0f
    val lifted = if (room != null) animateFloatAsState(lift, tween(220), label = "Tastatur") else null
    val ratio by controller.shape.collectAsStateWithLifecycle()
    // Wo das Bild gerade hingehört. Daraus rechnet sich der Weg zwischen gross und klein, und Android weiss, woraus sein eigenes kleines Fenster entsteht.
    val cut = WindowInsets.displayCutout.getTop(density).toFloat()
    // Ohne Bild braucht es keine 16:9: Auf schmalen Handys passen so auch mit grosser Schrift Meldung und Knopf hinein.
    val roomy = !BuildConfig.HINGE && !posture.wide && state.status == Status.ERROR && (state.busy || density.fontScale > 1.1f)
    val screenHeight = posture.size.width * 9 / 16 * if (roomy) 1.35f else 1f
    val box = with(density) {
        val w = posture.size.width.toPx()
        if (place != null) place.picture.px(density) else if (table != null) Rect(0f, 0f, w, table.first.toPx())
        else if (desk) Rect(0f, cut, w, cut + screenHeight.toPx()) else Rect(0f, 0f, w, posture.size.height.toPx())
    }
    val last = remember { arrayOfNulls<Any>(2) }
    val flight = remember(docked) { Flight((last[0] as? Rect)?.takeIf { BuildConfig.V4 && !inPip && last[1] == posture.size }) }
    val seen = box.translate(0f, -lift)
    SideEffect { last[0] = seen; last[1] = posture.size }
    LaunchedEffect(flight) { flight.done.animateTo(1f, tween(280)) }
    if (BuildConfig.V4) LaunchedEffect(seen, ratio, inPip) { if (!inPip) activity?.frame(seen.fitted(ratio), ratio) }

    if (place != null && hand != null) DockFrame(place, posture.wide, state, controller, hand, { lifted?.value ?: 0f }) { flight.done.value }
    // Das Dunkel um das grosse Bild löst sich auf, während es klein wird.
    Column(Modifier.fillMaxSize().then(if (small) Modifier.drawBehind { if (flight.done.value < 1f) drawRect(Color.Black, alpha = 1f - flight.done.value) } else Modifier.background(Color.Black))) {
    // Immer dieselbe Bühne, nur verschieden gross: So läuft das Bild beim Klappen ohne Unterbruch weiter.
    Box(when {
        place != null -> Modifier.weight(1f).dockedAt(place.picture)
        table != null -> Modifier.fillMaxWidth().height(table.first)
        // Unter der Kamera beginnen, sonst verdeckt sie das Bild.
        desk -> Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Top)).height(screenHeight)
        else -> Modifier.fillMaxWidth().weight(1f)
    }.then(if (!BuildConfig.V4) Modifier else Modifier.graphicsLayer {
        val (scale, by) = flight.at(box, ratio)
        val held = hand?.offset?.value ?: Offset.Zero
        transformOrigin = TransformOrigin(0f, 0f); scaleX = scale; scaleY = scale; translationX = by.x + held.x; translationY = by.y + held.y - (lifted?.value ?: 0f)
        clip = small; shape = if (!posture.wide) RoundedCornerShape(RoundSmall) else RoundedCornerShape(topStart = RoundCard, topEnd = RoundCard)
    }).then(if (small) Modifier.background(Color.Black) else Modifier.onSizeChanged { stage = it.height })) {
        var screen by remember { mutableStateOf<PlayerView?>(null) }
        AndroidView(
            factory = { c ->
                PlayerView(c).apply {
                    screen = this
                    useController = false
                    layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                    setShutterBackgroundColor(android.graphics.Color.BLACK)
                }
            },
            update = { it.player = player; it.resizeMode = if (docked || inPip && BuildConfig.V4) Aspect.FIT.mode else aspect.mode },
            onRelease = { it.player = null },
            modifier = Modifier.fillMaxSize(),
        )
        if (inPip) return@Box
        VideoBehindGlass(screen)
        if (small) { if (hand != null) DockPicture(posture.wide, state, controller, hand); return@Box }

        Box(
            Modifier.fillMaxSize()
                .pointerInput(locked) {
                    detectTapGestures(
                        onTap = { if (controls) controls = false else touch() },
                        onDoubleTap = { offset ->
                            if (locked || !current.canSeek) return@detectTapGestures
                            if (offset.x < size.width / 2) { controller.seekBy(-10_000); hint(R.drawable.ic_replay10, "−10 s") }
                            else { controller.seekBy(10_000); hint(R.drawable.ic_forward10, "+10 s") }
                        },
                    )
                }
                .pointerInput(locked) {
                    if (locked || activity == null) return@pointerInput
                    val audio = activity.getSystemService(Context.AUDIO_SERVICE) as AudioManager
                    val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
                    var brightness = false
                    var level = 0f
                    var ignore = false
                    detectVerticalDragGestures(
                        onDragStart = { start ->
                            // Am oberen und unteren Rand beginnen Systemgesten.
                            ignore = start.y < size.height * 0.1f || start.y > size.height * 0.9f
                            brightness = start.x < size.width / 2
                            level = if (brightness) activity.brightness else audio.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() / max
                        },
                    ) { change, amount ->
                        if (ignore) return@detectVerticalDragGestures
                        change.consume()
                        level = (level - amount / (size.height * 0.7f)).coerceIn(0f, 1f)
                        if (brightness) activity.brightness = level
                        else audio.setStreamVolume(AudioManager.STREAM_MUSIC, Math.round(level * max), 0)
                        if (!brightness && Math.round(level * max) == 0) hint(R.drawable.ic_mute, "Stumm")
                        else hint(if (brightness) R.drawable.ic_brightness else R.drawable.ic_volume, "${Math.round(level * 100)} %")
                    }
                }
                .pointerInput(locked) { if (!locked) zapGesture { if (current.item is Playable.Live) { feel(Feel.SNAP); controller.step(it) } } }
                .semantics { contentDescription = "Video"; onClick("Bedienelemente anzeigen") { touch(); true } },
        )

        if (state.status == Status.LOADING) Column(Modifier.align(Alignment.Center).then(if (BuildConfig.V4) Modifier.zIndex(1f) else Modifier), horizontalAlignment = Alignment.CenterHorizontally) {
            // Mit sichtbaren Bedienelementen sitzt dort der Play-Knopf.
            if ((!controls || locked) && !zapped) CircularProgressIndicator(color = Color.White)
            state.notice?.let {
                if (!BuildConfig.V4) Text(it, Modifier.padding(top = if (controls) 120.dp else 12.dp))
                // Aussen ist das Bild zu klein für Knöpfe und Hinweis: Dann steht er darunter.
                else if (!desk || posture.wide || table != null) (controls && !thumbs && table == null).let { knobs ->
                    // Quer läge er unter den Knöpfen schon auf dem Bedienfeld: Dort steht er darüber.
                    val flat = posture.size.height < 480.dp
                    Notice(it, Modifier.padding(start = 12.dp, top = if (!knobs) 16.dp else if (flat) 0.dp else 190.dp, end = 12.dp, bottom = if (knobs && flat) 150.dp else 0.dp))
                }
            }
        }

        when {
            state.status == Status.ERROR -> ErrorPanel(state, controller, onBack = { controller.collapse() }.takeIf { table == null }, onChannels = if (desk) null else ({ channels = true }))
            locked -> androidx.compose.animation.AnimatedVisibility(controls, Modifier.align(Alignment.CenterStart), fadeIn(), fadeOut()) {
                FilledTonalButton({ locked = false; touch() }, Modifier.padding(32.dp)) {
                    AppIcon(R.drawable.ic_lock_open, null, tint = LocalContentColor.current); Spacer(Modifier.width(8.dp)); Text("Entsperren")
                }
            }
            // Aufgestellt liegen die Knöpfe unten auf dem Tisch.
            table != null -> Unit
            thumbs -> androidx.compose.animation.AnimatedVisibility(controls, enter = fadeIn(), exit = fadeOut()) {
                ThumbControls(state, controller, posture.seam, desk, tools, window, ::touch, activity?.takeIf { it.canPip }?.let { a -> { a.enterPip() } }, { panel = it }) { dragging = it }
            }
            else -> androidx.compose.animation.AnimatedVisibility(controls, enter = fadeIn(), exit = fadeOut()) {
                Controls(
                    state, controller, onTouch = ::touch, window = window, onLock = { locked = true; touch() }, onChannels = { if (tall) wanted = true else channels = true }.takeIf { !desk },
                    onDesk = { wanted = !wanted; touch() }.takeIf { tall && (desk || state.item !is Playable.Live) }, deskOpen = desk,
                    onSheet = { sheet = it }, onPanel = { panel = it }, onAspect = ::nextAspect,
                    onPip = activity?.takeIf { it.canPip }?.let { a -> { a.enterPip() } }, onRotate = activity?.takeIf { turns }?.let { a -> { a.toggleOrientation() } }, onDrag = { dragging = it }, tools = tools,
                )
            }
        }

        val live = state.item as? Playable.Live
        // Dauert das Laden länger, bleibt stehen, worauf man wartet.
        val waiting = zapped && live != null || BuildConfig.V4 && state.status == Status.LOADING
        androidx.compose.animation.AnimatedVisibility(waiting && !controls && !desk && state.status != Status.ERROR, Modifier.align(Alignment.BottomStart), fadeIn(), fadeOut()) {
            if (live != null) Column(
                Modifier.fillMaxWidth().background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.85f)))).safeDrawingPadding().padding(24.dp, 40.dp, 24.dp, 16.dp),
            ) {
                Text(live.title, Modifier.padding(start = 12.dp, bottom = 4.dp), style = MaterialTheme.typography.headlineMedium)
                NowNext(live)
            } else Column(Modifier.fillMaxWidth().background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.85f)))).safeDrawingPadding().padding(36.dp, 40.dp, 36.dp, 24.dp)) {
                Text(state.item?.title.orEmpty(), style = MaterialTheme.typography.headlineMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                state.item?.subtitle?.let { Text(it, color = Color.White.copy(alpha = 0.75f), maxLines = 1, overflow = TextOverflow.Ellipsis) }
            }
        }

        hint?.let { (icon, text) ->
            Row(
                Modifier.align(Alignment.TopCenter).padding(top = 72.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.7f)).padding(18.dp, 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) { AppIcon(icon, null); Spacer(Modifier.width(10.dp)); Text(text, style = MaterialTheme.typography.titleMedium) }
        }

        if (!desk) ChannelPanel(channels, state, controller) { channels = false }
        sheet?.let { OptionsSheet(it, state, controller, if (desk) 0 else panel, if (desk) stage else 0, { at -> window = at.takeIf { !desk } }) { sheet = null } }
    }
        if (desk) {
            if (table != null) Spacer(Modifier.height(table.second - table.first))
            Desk(state, controller, posture, tools, dim = !controls, Modifier.weight(1f).fillMaxWidth(), ::touch) { dragging = it }
        }
    }
}

@Composable
private fun Controls(
    state: PlayState, controller: PlaybackController, onTouch: () -> Unit, onLock: () -> Unit, onChannels: (() -> Unit)?, onDesk: (() -> Unit)?, deskOpen: Boolean, onSheet: (Sheet) -> Unit, onPanel: (Int) -> Unit,
    onAspect: () -> Unit, onPip: (() -> Unit)?, onRotate: (() -> Unit)?, onDrag: (Boolean) -> Unit, tools: Tools, window: Offset?,
) {
    CountRebuild("Player")
    val item = state.item ?: return
    val live = item as? Playable.Live
    // Oben und unten dunkel genug zum Lesen, in der Mitte bleibt das Bild sichtbar.
    Box(Modifier.fillMaxSize().painted(Unit) {
        val scrim = Fade(0f to Color.Black.copy(alpha = 0.78f), 0.3f to Color.Black.copy(alpha = 0.25f), 0.6f to Color.Black.copy(alpha = 0.2f), 1f to Color.Black.copy(alpha = 0.6f), end = size.height)
        onDrawBehind { scrim.draw(this) }
    }.safeDrawingPadding()) {
        Row(Modifier.align(Alignment.TopStart).fillMaxWidth().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
            ActionIcon(R.drawable.ic_back, "Schließen") { controller.collapse() }
            Column(Modifier.weight(1f).padding(horizontal = 4.dp)) {
                Text(item.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                (item.subtitle ?: live?.variant?.label)?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = 0.75f), maxLines = 1, overflow = TextOverflow.Ellipsis) }
            }
            if (live != null) {
                val store = LocalContext.current.graph.user
                val favorites by store.data.rememberPart { it.favorites }
                FavoriteButton(Keys.live(live.channel.key) in favorites, Modifier.beside(window, corner = true)) { store.toggleFavorite(Keys.live(live.channel.key)); onTouch() }
            }
            Row(Modifier.beside(window, corner = true)) {
                CastButton()
                if (onPip != null) ActionIcon(R.drawable.ic_pip, "Bild im Bild", onClick = onPip)
            }
        }

        // Steht darunter etwas, ist das Bild niedrig: Der grosse Knopf soll das Bedienfeld nicht berühren.
        Row(Modifier.align(Alignment.Center).padding(bottom = if (deskOpen && live == null) 12.dp else 0.dp).beside(window), Arrangement.spacedBy(20.dp), Alignment.CenterVertically) {
            Transport(state, controller, onTouch = onTouch)
        }

        // Unter dem Bild steht bei Live-TV schon alles: Dann gibt es hier keine leere Fläche.
        Column(Modifier.align(Alignment.BottomStart).then(if (live != null && deskOpen) Modifier.fillMaxWidth().padding(horizontal = 12.dp) else Modifier.onSizeChanged { onPanel(it.height) }.playerPanel().padding(horizontal = 12.dp, vertical = 4.dp))) {
            SoundHint(controller)
            // Unter dem Bild steht das Programm schon ausführlich.
            if (live != null) { if (!deskOpen) NowNext(live) } else SeekBar(state, controller, onDrag, onTouch)
            // Aussen liegen die Werkzeuge unter dem kleinen Bild, sobald dort etwas steht.
            if (BuildConfig.V4) { if (!deskOpen) WordRow(tools.under) } else BoxWithConstraints { val room = maxWidth; Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                // Hochkant reicht der Platz nur für die Symbole; "Drehen" muss erreichbar bleiben.
                val labels = room >= 440.dp * LocalDensity.current.fontScale.coerceAtLeast(1f)
                if (onDesk != null) ActionIcon(if (deskOpen) R.drawable.ic_fullscreen else R.drawable.ic_list, if (deskOpen) "Ganzer Bildschirm" else if (item is Playable.Show) "Folgen darunter zeigen" else "Mehr darunter zeigen", onClick = onDesk)
                if (live != null && onChannels != null) { if (labels) LabeledIcon(R.drawable.ic_list, "Sender", "Senderliste", onChannels) else ActionIcon(R.drawable.ic_list, "Senderliste", onClick = onChannels) }
                if (labels) LabeledIcon(R.drawable.ic_audio, "Ton", "Ton und Untertitel") { onSheet(Sheet.TRACKS) } else ActionIcon(R.drawable.ic_audio, "Ton und Untertitel") { onSheet(Sheet.TRACKS) }
                if (live != null && live.channel.variants.size > 1) ActionIcon(R.drawable.ic_quality, "Qualität") { onSheet(Sheet.QUALITY) }
                ActionIcon(R.drawable.ic_aspect, "Bildformat") { onTouch(); onAspect() }
                ActionIcon(R.drawable.ic_timer, "Schlummer-Timer") { onSheet(Sheet.SLEEP) }
                Spacer(Modifier.weight(1f))
                ActionIcon(R.drawable.ic_lock, "Bildschirm sperren", onClick = onLock)
                if (onRotate != null) ActionIcon(R.drawable.ic_rotate, "Drehen", onClick = onRotate)
            } }
        }
    }
}

/** Unter dem Fenster rechts schaute sonst ein halber Knopf hervor. Was es anschneidet, tritt ganz zurück, bis es wieder zu ist. @param corner die Knöpfe oben rechts, sonst die in der Mitte */
@Composable
private fun Modifier.beside(window: Offset?, corner: Boolean = false): Modifier {
    val around = LocalWindowInfo.current.containerSize
    val cut = window != null && with(LocalDensity.current) { if (corner) window.y < 72.dp.toPx() else window.x < around.width / 2 + 200.dp.toPx() && window.y < around.height / 2 + 40.dp.toPx() }
    val seen by animateFloatAsState(if (cut) 0f else 1f, tween(140), label = "Platz machen")
    return graphicsLayer { alpha = seen }.then(if (cut) Modifier.clearAndSetSemantics { } else Modifier)
}

/** Die Werkzeuge des Players. @param place wechselt zwischen ganzem Bild und dem, was darunter steht */
internal class Tools(val place: Tool?, val heart: Tool?, val rest: List<Tool>) {
    /** Auf dem Aussenbildschirm: Dort sitzt das Herz oben neben dem Titel. */
    val under = listOfNotNull(place) + rest
    companion object { val NONE = Tools(null, null, emptyList()) }
}

/** Aufgeklappt bleibt das Bild frei: oben nur Zurück, Titel und Übertragen, unten die Zeit und die Leiste für beide Daumen. */
@Composable
private fun ThumbControls(
    state: PlayState, controller: PlaybackController, seam: androidx.compose.ui.unit.Dp?, deskOpen: Boolean, tools: Tools, window: Offset?, onTouch: () -> Unit, onPip: (() -> Unit)?, onPanel: (Int) -> Unit, onDrag: (Boolean) -> Unit,
) {
    CountRebuild("Player")
    val item = state.item ?: return
    val live = item as? Playable.Live
    // Steht darunter noch etwas, gehört der untere Rand des Geräts nicht zum Bild.
    Box(Modifier.fillMaxSize().painted(Unit) {
        val scrim = Fade(0f to Color.Black.copy(alpha = 0.7f), 0.24f to Color.Transparent, 0.52f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.6f), end = size.height)
        onDrawBehind { scrim.draw(this) }
    }.windowInsetsPadding(if (deskOpen) WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Top) else WindowInsets.safeDrawing)) {
        Row(Modifier.align(Alignment.TopStart).fillMaxWidth().padding(8.dp, 4.dp), verticalAlignment = Alignment.CenterVertically) {
            ActionIcon(R.drawable.ic_back, "Schließen") { controller.collapse() }
            Column(Modifier.weight(1f).padding(horizontal = 6.dp)) {
                Text(item.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                (item.subtitle ?: live?.variant?.label)?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = 0.75f), maxLines = 1, overflow = TextOverflow.Ellipsis) }
            }
            Row(Modifier.beside(window, corner = true)) {
                CastButton()
                if (onPip != null) ActionIcon(R.drawable.ic_pip, "Bild im Bild", onClick = onPip)
            }
        }
        Column(Modifier.align(Alignment.BottomStart).onSizeChanged { onPanel(it.height) }.playerPanel()) {
            Column(Modifier.padding(start = 18.dp, end = 18.dp, top = 6.dp)) {
                SoundHint(controller)
                // Unter dem Bild steht das Programm schon ausführlich.
                if (live == null) SeekBar(state, controller, onDrag, onTouch) else if (!deskOpen) { NowNext(live); Spacer(Modifier.height(8.dp)) }
            }
            ThumbBar(state, controller, seam, listOfNotNull(tools.place, tools.heart), tools.rest, onTouch)
        }
    }
}

@Composable
internal fun SoundHint(controller: PlaybackController) {
    val quiet by controller.soundHint.collectAsStateWithLifecycle()
    quiet?.let {
        Row(Modifier.padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            AppIcon(R.drawable.ic_mute, null, Modifier.size(20.dp), if (BuildConfig.V4) Color.White else MaterialTheme.colorScheme.primary)
            Text(it, Modifier.padding(start = 10.dp), style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
private fun LabeledIcon(icon: Int, label: String, description: String, onClick: () -> Unit) = Row(
    Modifier.clip(CircleShape).clickable(onClickLabel = description, onClick = onClick).height(48.dp).padding(horizontal = 12.dp).semantics { contentDescription = description },
    Arrangement.spacedBy(8.dp), Alignment.CenterVertically,
) { AppIcon(icon, null); Text(label, style = MaterialTheme.typography.labelLarge) }

/** Waagrecht wischen schaltet um. Am Rand beginnt die Zurück-Geste des Systems, dort nicht. */
private suspend fun PointerInputScope.zapGesture(onStep: (Int) -> Unit) {
    val edge = 32.dp.toPx()
    val far = 64.dp.toPx()
    var ignore = false
    var moved = 0f
    detectHorizontalDragGestures(
        onDragStart = { moved = 0f; ignore = it.x < edge || it.x > size.width - edge },
        onDragEnd = { if (!ignore && kotlin.math.abs(moved) > far) onStep(if (moved < 0) 1 else -1) },
    ) { change, amount -> if (!ignore) { change.consume(); moved += amount } }
}

/** Die großen Knöpfe in der Mitte – identisch auf dem Handy und als Fernbedienung. */
@Composable
internal fun Transport(state: PlayState, controller: PlaybackController, scale: Float = 1f, onTouch: () -> Unit) {
    val live = state.item?.isLive == true
    val steps = state.item is Playable.Live || state.item is Playable.Show
    if (steps) BigIcon(R.drawable.ic_previous, if (live) "Voriger Sender" else "Vorige Folge", controller.canStep(-1), scale) { onTouch(); controller.step(-1) }
    if (!live) BigIcon(R.drawable.ic_replay10, "10 Sekunden zurück", state.canSeek, scale) { onTouch(); controller.seekBy(-10_000) }
    PlayPause(state, controller, 64.dp * scale, onTouch)
    if (!live) BigIcon(R.drawable.ic_forward10, "10 Sekunden vor", state.canSeek, scale) { onTouch(); controller.seekBy(10_000) }
    if (steps) BigIcon(R.drawable.ic_next, if (live) "Nächster Sender" else "Nächste Folge", controller.canStep(1), scale) { onTouch(); controller.step(1) }
}

/** Der einzige helle Knopf: Auf ihn kommt es an. */
@Composable
internal fun PlayPause(state: PlayState, controller: PlaybackController, size: androidx.compose.ui.unit.Dp, onTouch: () -> Unit) = Box(Modifier.size(size + 12.dp), Alignment.Center) {
    if (state.status == Status.LOADING) CircularProgressIndicator(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.primary, strokeWidth = 3.dp)
    val playing = state.status == Status.PLAYING || state.status == Status.LOADING
    val icon = when {
        playing -> R.drawable.ic_pause
        state.status == Status.ENDED -> R.drawable.ic_replay
        else -> R.drawable.ic_play
    }
    FilledIconButton({ onTouch(); if (state.status == Status.LOADING) controller.pause() else controller.togglePlay() }, Modifier.size(size)) {
        AppIcon(icon, if (playing) "Pause" else "Abspielen", Modifier.size(size * 0.5625f))
    }
}

@Composable
private fun BigIcon(icon: Int, description: String, enabled: Boolean, scale: Float, onClick: () -> Unit) {
    androidx.compose.material3.IconButton(onClick, Modifier.size(56.dp * scale), enabled) {
        AppIcon(icon, description, Modifier.size(34.dp * scale), Color.White.copy(alpha = if (enabled) 1f else 0.3f))
    }
}

/** Holt sich die laufende Stelle selbst: So geht nur diese Zeile mit der Zeit, nicht der ganze Player. */
@Composable
internal fun SeekBar(state: PlayState, controller: PlaybackController, onDrag: (Boolean) -> Unit = {}, onTouch: () -> Unit) {
    CountRebuild("Zeit")
    val position by controller.state.rememberPart { it.positionMs }
    var dragging by remember { mutableStateOf<Float?>(null) }
    val max = state.durationMs.coerceAtLeast(1)
    DisposableEffect(Unit) { onDispose { onDrag(false) } }
    val shown = dragging?.let { (it * max).toLong() } ?: position
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(duration(shown), Modifier.widthIn(min = 52.dp), style = MaterialTheme.typography.labelMedium)
        Box(Modifier.weight(1f).padding(horizontal = 8.dp)) {
            SlimSlider(
                dragging ?: (position.toFloat() / max).coerceIn(0f, 1f), { if (dragging == null) { onDrag(true); onTouch() }; dragging = it }, "Position",
                // „12 Prozent“ sagt beim Film niemandem etwas.
                Modifier.fillMaxWidth().then(if (BuildConfig.V4) Modifier.semantics { stateDescription = duration(shown) + if (state.durationMs > 0) " von ${duration(state.durationMs)}" else "" } else Modifier), state.canSeek, reach = if (BuildConfig.V4) 48.dp else 20.dp,
            ) { dragging?.let { controller.seekTo((it * max).toLong()) }; dragging = null; onDrag(false) }
            // Der Finger verdeckt die Zeit am Rand nicht, aber den Blick dorthin: Darum steht sie beim Ziehen gross darüber.
            if (BuildConfig.V4) dragging?.let { TimeBubble(duration(shown), it, Modifier.matchParentSize()) }
        }
        Text(if (state.durationMs > 0) "−" + duration(state.durationMs - shown) else "--:--", Modifier.widthIn(min = 52.dp), style = MaterialTheme.typography.labelMedium, textAlign = TextAlign.End)
    }
}

@Composable
private fun TimeBubble(text: String, at: Float, modifier: Modifier) = Text(
    text, modifier.layout { measurable, room ->
        val p = measurable.measure(Constraints())
        val thumb = 10.dp.roundToPx()
        layout(room.maxWidth, room.maxHeight) { p.place((thumb + ((room.maxWidth - 2 * thumb) * at).toInt() - p.width / 2).coerceIn(0, (room.maxWidth - p.width).coerceAtLeast(0)), 2.dp.roundToPx() - p.height) }
    }.clearAndSetSemantics { testTag = "Vorschau" }.clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHighest).rim(CircleShape).padding(16.dp, 7.dp),
    Color.White, style = MaterialTheme.typography.titleLarge.copy(fontFeatureSettings = "tnum"),
)

@Composable
internal fun NowNext(item: Playable.Live) {
    val programs = rememberPrograms(item.channel)
    val now = rememberNow()
    val current = programs.firstOrNull { now in it.start until it.end }
    val next = programs.firstOrNull { it.start > now }
    Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            LiveBadge()
            Text(current?.title ?: item.title, Modifier.weight(1f).padding(horizontal = 10.dp), style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (current != null) Text("${clock(current.start)} – ${clock(current.end)}", style = MaterialTheme.typography.labelMedium)
        }
        if (current != null) Bar(current.progress(now), Modifier.padding(vertical = 8.dp).clip(CircleShape), Color.White.copy(alpha = 0.25f))
        if (next != null) Text("Danach ${clock(next.start)}: ${next.title}", style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = 0.75f), maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun ErrorPanel(state: PlayState, controller: PlaybackController, onBack: (() -> Unit)?, onChannels: (() -> Unit)?) {
    BoxWithConstraints(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.75f)).safeDrawingPadding()) {
        // Über dem kleinen Bild aussen zählen nur Text und Knopf. Mit grosser Schrift war der Knopf sonst zu einem Strich zerdrückt.
        val small = BuildConfig.V4 && maxHeight < 300.dp
        if (onBack != null) Row(Modifier.fillMaxWidth().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
            ActionIcon(R.drawable.ic_back, "Schließen", onClick = onBack)
            Text(state.item?.title.orEmpty(), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            CastButton()
        }
        Column(Modifier.align(Alignment.Center).then(if (small) Modifier.padding(top = if (onBack != null) 56.dp else 0.dp).verticalScroll(rememberScrollState()).padding(16.dp, 4.dp) else Modifier.widthIn(max = 460.dp).padding(24.dp)), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
            if (BuildConfig.V4 && state.busy && BusyElsewhere(state, small) { controller.retry() }) return@Column
            if (!small) AppIcon(R.drawable.ic_error, null, Modifier.size(40.dp))
            Text(state.error.orEmpty(), if (BuildConfig.V4) Modifier.semantics { liveRegion = LiveRegionMode.Polite } else Modifier, textAlign = TextAlign.Center)
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Button({ controller.retry() }) { Text("Nochmal versuchen") }
                if (state.item is Playable.Live && onChannels != null) FilledTonalButton(onChannels) { Text("Senderliste") }
            }
        }
    }
}

private val SIDE = RoundedCornerShape(topStart = RoundStage, bottomStart = RoundStage)

/** Zappen, ohne das laufende Bild zu verlassen. */
@Composable
private fun ChannelPanel(visible: Boolean, state: PlayState, controller: PlaybackController, onClose: () -> Unit) {
    val item = state.item as? Playable.Live ?: return
    BackHandler(visible) { onClose() }
    if (visible) Box(Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { onClose() } })
    Box(Modifier.fillMaxSize(), Alignment.CenterEnd) {
        AnimatedVisibility(visible, enter = slideInHorizontally { it }, exit = slideOutHorizontally { it }) {
            Column(Modifier.fillMaxHeight().widthIn(max = 380.dp).fillMaxWidth(0.9f).clip(SIDE).background(MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.97f)).brightRim(SIDE).safeDrawingPadding()) {
                Row(Modifier.padding(start = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Sender", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                    ActionIcon(R.drawable.ic_close, "Senderliste schließen", onClick = onClose)
                }
                ChannelList(item, controller, onClose)
            }
        }
    }
}

/** Bleibt die Liste neben dem Bild stehen, wandert sie beim Umschalten mit. Was schon zu sehen ist, bewegt sich nicht. */
@Composable
internal fun Follow(list: androidx.compose.foundation.lazy.LazyListState, running: Any, at: Int) = LaunchedEffect(running) {
    val seen = list.layoutInfo.visibleItemsInfo
    if (at >= 0 && seen.isNotEmpty() && seen.none { it.index == at }) list.animateScrollToItem((at - 2).coerceAtLeast(0))
}

/** Alle Sender, der laufende ist hervorgehoben und gleich zu sehen. */
@Composable
internal fun ChannelList(item: Playable.Live, controller: PlaybackController, onPicked: () -> Unit) {
    val list = rememberLazyListState((item.siblings.indexOfFirst { it.key == item.channel.key } - 2).coerceAtLeast(0))
    Follow(list, item.channel.key, item.siblings.indexOfFirst { it.key == item.channel.key })
    val store = LocalContext.current.graph.user
    val favorites by store.data.rememberPart { it.favorites }
    LazyColumn(Modifier.fillMaxSize(), list) {
        itemsIndexed(item.siblings, key = { _, c -> c.key }) { _, c ->
            ChannelRow(c, Keys.live(c.key) in favorites, c.key == item.channel.key, { store.toggleFavorite(Keys.live(c.key)) }, null) {
                onPicked()
                controller.playLive(c, item.siblings)
            }
        }
    }
}

// ---- Auswahl-Fenster ----

/** In einem kleinen Fenster rückt das Gewählte von selbst ins Blickfeld. */
private val LocalSmallWindow = staticCompositionLocalOf { false }

/** @param panel Höhe des Bedienfelds darunter, in Pixeln  @param stage Höhe des Bildes, wenn darunter noch etwas steht  @param onPlace wo das kleine Fenster beginnt, und null, sobald es zu ist */
@Composable
internal fun OptionsSheet(sheet: Sheet, state: PlayState, controller: PlaybackController, panel: Int = 0, stage: Int = 0, onPlace: (Offset?) -> Unit = {}, onClose: () -> Unit) {
    // Quer und aufgeklappt genügt ein kleines Fenster über dem Bedienfeld: Das Bild bleibt daneben zu sehen. Hochkant kommt es von unten, in Reichweite des Daumens.
    val around = LocalWindowInfo.current.containerSize
    val density = LocalDensity.current; val small = around.width > around.height || with(density) { around.width.toDp() } >= 600.dp
    // Auf einem flachen Bild stehen Ton und Untertitel nebeneinander, sonst lägen die Untertitel unter dem Rand.
    val beside = small && sheet == Sheet.TRACKS && with(density) { around.width.toDp() >= 640.dp && (if (stage > 0) stage else around.height).toDp() < 480.dp } && controller.tracks.collectAsStateWithLifecycle().value.choices(C.TRACK_TYPE_TEXT).isNotEmpty()
    val frame: @Composable (@Composable ColumnScope.() -> Unit) -> Unit = if (small) { c -> CompositionLocalProvider(LocalSmallWindow provides true) { GlassPopover(onClose, with(density) { panel.toDp() }, if (beside) 600.dp else 340.dp, stage, onPlace, c) } } else { c -> GlassSheet(onClose, content = c) }
    frame {
        // Nebeneinander rollt jede Spalte für sich, sonst schöbe der gewählte Untertitel den gewählten Ton aus dem Bild.
        if (beside) return@frame TrackOptions(controller, true, onClose)
        Rolling(if (sheet == Sheet.TRACKS) 12.dp else 16.dp) {
            when (sheet) {
                Sheet.QUALITY -> (state.item as? Playable.Live)?.let { item ->
                    SheetTitle("Qualität")
                    item.channel.variants.forEach { v ->
                        Option(v.label, v.rawName, v.streamId == item.variant.streamId) { onClose(); controller.playLive(item.channel, item.siblings, v) }
                    }
                }
                Sheet.TRACKS -> TrackOptions(controller, beside, onClose)
                Sheet.SOUND -> {
                    val live = state.item as? Playable.Live
                    SheetTitle("Kein Ton am Fernseher?")
                    Text(
                        "Prüfe zuerst die Lautstärke. Kommt trotzdem nichts, nutzt " + (if (live != null) "dieser Sender" else "dieser Film") + " vielleicht ein Tonformat wie Dolby, das beim Übertragen stumm bleibt. " +
                            (if ((live?.channel?.variants?.size ?: 0) > 1) "Dann hilft oft eine andere Qualität. " else "") + "Die App „MeinPlayer TV“ direkt auf der Google-TV-Box spielt solche Formate.",
                        Modifier.padding(horizontal = 24.dp, vertical = 8.dp), color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (live != null && live.channel.variants.size > 1) live.channel.variants.forEach { v ->
                        Option(v.label, v.rawName, v.streamId == live.variant.streamId) { onClose(); controller.playLive(live.channel, live.siblings, v) }
                    }
                }
                Sheet.SLEEP -> {
                    SheetTitle("Schlummer-Timer")
                    val at by controller.sleepAt.collectAsStateWithLifecycle()
                    rememberNow() // die Restzeit soll auch weiterlaufen, wenn das Fenster offen bleibt
                    at?.let {
                        val left = ((it - android.os.SystemClock.elapsedRealtime()) / 60_000 + 1).coerceAtLeast(1)
                        Option("Timer ausschalten", "Stoppt in etwa $left Min.", null, false) { onClose(); controller.setSleepTimer(null) }
                    }
                    val graph = LocalContext.current.graph
                    if (graph.remote && graph.buttons.control != null) Text("Danach geht auch der Fernseher aus.", Modifier.padding(horizontal = 24.dp, vertical = 4.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    listOf(15, 30, 45, 60, 90, 120).forEach { m -> Option("$m Minuten", null, null, false) { onClose(); controller.setSleepTimer(m) } }
                }
            }
        }
    }
}

/** Im kleinen Fenster läuft unten weich aus, was noch kommt. */
@Composable
private fun Rolling(below: Dp, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    val scroll = rememberScrollState(); val ground = WindowGround
    Column((if (LocalSmallWindow.current) modifier.drawWithContent { drawContent(); if (scroll.canScrollForward) { val h = FADE.toPx(); drawRect(Brush.verticalGradient(listOf(ground.copy(alpha = 0f), ground), size.height - h, size.height), Offset(0f, size.height - h)) } } else modifier).verticalScroll(scroll).padding(bottom = below), content = content)
}
private val FADE = 36.dp

/** @param last rechts daneben sitzt im kleinen Fenster das Kreuz */
@Composable
private fun SheetTitle(text: String, last: Boolean = true) = Text(text, Modifier.semantics { heading() }.padding(start = 24.dp, top = 8.dp, end = if (last && LocalSmallWindow.current) 60.dp else 24.dp, bottom = 8.dp), style = MaterialTheme.typography.titleLarge)

/** @param selected null bei einem Befehl: Er lässt sich nicht auswählen und hat keinen Punkt  @param choice ob in der Liste etwas zur Wahl steht, sonst rückt nichts ein */
@Composable
private fun Option(title: String, detail: String?, selected: Boolean?, choice: Boolean = true, onClick: () -> Unit) {
    val near = remember { BringIntoViewRequester() }
    // Nicht nur am Rand, sondern über dem Auslauf der Liste. Erst wenn alles seinen Platz hat, steht fest, wohin.
    var high by remember { mutableIntStateOf(0) }; val edge = with(LocalDensity.current) { FADE.toPx() }
    if (selected == true && LocalSmallWindow.current) LaunchedEffect(Unit) { snapshotFlow { high }.first { it > 0 }; withFrameNanos { }; near.bringIntoView(Rect(0f, 0f, 1f, high + edge)) }
    Row(Modifier.fillMaxWidth().onSizeChanged { high = it.height }.bringIntoViewRequester(near).clickable(onClick = onClick).heightIn(min = 52.dp).padding(horizontal = 24.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        val dot = if (selected == true) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
        // Der Punkt im Kreis sagt es auch ohne Farbe.
        if (choice) Canvas(Modifier.padding(end = 16.dp).size(20.dp).then(if (selected == true) Modifier.semantics { contentDescription = "Ausgewählt" } else Modifier)) {
            if (selected != null) drawCircle(dot, size.minDimension / 2 - 1.dp.toPx(), style = Stroke(2.dp.toPx())); if (selected == true) drawCircle(dot, 5.dp.toPx())
        }
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, color = if (selected == true) accentText else LocalContentColor.current)
            if (detail != null) Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

internal fun Tracks.choices(type: Int): List<Pair<Tracks.Group, Int>> =
    groups.filter { it.type == type }.flatMap { g -> (0 until g.length).filter { g.isTrackSupported(it, true) }.map { g to it } }

internal fun trackLabel(group: Tracks.Group, index: Int, number: Int): String {
    val f = group.getTrackFormat(index)
    val language = f.language?.takeIf { it != "und" }?.let { Locale.forLanguageTag(it).getDisplayLanguage(Locale.GERMAN).replaceFirstChar(Char::uppercase) }
    return listOfNotNull(language, f.label?.takeIf { !it.equals(language, true) }).joinToString(" · ").ifEmpty { "Spur $number" }
}

internal fun surround(group: Tracks.Group, index: Int) = when (group.getTrackFormat(index).channelCount) { 6 -> "5.1"; 8 -> "7.1"; else -> null }

@Composable
private fun RowScope.TrackColumns(sound: @Composable () -> Unit, titles: @Composable () -> Unit) { Rolling(12.dp, Modifier.weight(1f)) { sound() }; Rolling(12.dp, Modifier.weight(1f)) { titles() } }

@Composable
private fun TrackOptions(controller: PlaybackController, beside: Boolean, onClose: () -> Unit) {
    val tracks by controller.tracks.collectAsStateWithLifecycle()
    val audio = tracks.choices(C.TRACK_TYPE_AUDIO)
    val text = tracks.choices(C.TRACK_TYPE_TEXT)
    val sound = @Composable {
    SheetTitle("Ton", last = !beside)
    val quiet by controller.soundHint.collectAsStateWithLifecycle()
    quiet?.let { Text(it, Modifier.padding(horizontal = 24.dp, vertical = 6.dp), color = accentText) }
    if (audio.isEmpty()) Option("Keine Auswahl verfügbar", null, null, false, onClose)
    audio.forEachIndexed { n, (g, i) ->
        Option(trackLabel(g, i, n + 1), surround(g, i), g.isTrackSelected(i)) { onClose(); controller.selectTrack(g, i) }
    }
    val plain = LocalContext.current.graph.user.family.collectAsStateWithLifecycle().value.plainSound
    Option(if (plain) "Einfachen Ton ausschalten" else "Kein Ton? Einfachen Ton einschalten", "Startet die Wiedergabe kurz neu", null, audio.isNotEmpty()) { onClose(); controller.plainSound(!plain) }
    }
    val titles = @Composable { if (text.isNotEmpty()) {
        SheetTitle("Untertitel", last = beside)
        Option("Aus", null, text.none { (g, i) -> g.isTrackSelected(i) }) { onClose(); controller.disableSubtitles() }
        text.forEachIndexed { n, (g, i) -> Option(trackLabel(g, i, n + 1), null, g.isTrackSelected(i)) { onClose(); controller.selectTrack(g, i) } }
    } }
    if (beside) Row { TrackColumns(sound, titles) } else { sound(); titles() }
}

// ---- Fernbedienung für den Fernseher ----

@Composable
private fun CastRemote(state: PlayState, controller: PlaybackController) {
    CountRebuild("Player")
    val feel = rememberTouch()
    val cast = LocalContext.current.graph.cast
    val activity = LocalActivity.current as? MainActivity
    val item = state.item ?: return
    var channels by remember { mutableStateOf(false) }
    var sheet by remember { mutableStateOf<Sheet?>(null) }
    var volume by remember(state.device) { mutableFloatStateOf(cast.volume) }
    LaunchedEffect(state.device) {
        activity?.showSystemBars(true)
        // Lautstärke kann sich auch über die TV-Fernbedienung ändern.
        while (true) { delay(2_000); volume = cast.volume }
    }
    // Derselbe Raum wie auf allen Seiten, oben im Licht des Covers.
    val light = animateColorAsState(inRoom(rememberMood(item.title, item.art).top).copy(alpha = 0.34f), tween(600), label = "Licht")
    Box(Modifier.fillMaxSize().ground().coverLight(light)) {
        // Aufgeklappt stehen die Sender gleich neben der Fernbedienung.
        val posture = rememberPosture()
        val beside = (item as? Playable.Live)?.takeIf { posture.wide && it.siblings.size > 1 }
        LaunchedEffect(beside != null) { if (beside != null) channels = false }
        Row(Modifier.fillMaxSize()) {
        Column(
            (if (beside != null) Modifier.width(posture.seam ?: (posture.size.width / 2)).fillMaxHeight() else Modifier.fillMaxSize()).safeDrawingPadding().verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            Row(Modifier.fillMaxWidth().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
                ActionIcon(R.drawable.ic_more, "Verkleinern") { controller.collapse() }
                Text("Läuft auf ${state.device}", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center, maxLines = 1, overflow = TextOverflow.Ellipsis)
                CastButton()
            }
            val portraitArt = item is Playable.Film || item is Playable.Show
            Artwork(
                item.art, item.title,
                Modifier.widthIn(max = 420.dp).fillMaxWidth(if (portraitArt) 0.52f else 0.75f).aspectRatio(if (portraitArt) 2f / 3f else 16f / 9f)
                    .pointerInput(Unit) { zapGesture { if (controller.state.value.item is Playable.Live) { feel(Feel.SNAP); controller.step(it) } } }.clip(RoundedCornerShape(24.dp)).border(1.dp, Hairline, RoundedCornerShape(24.dp)),
                if (portraitArt) ContentScale.Crop else ContentScale.Fit, if (portraitArt) 0.dp else 24.dp,
            )
            Column(Modifier.padding(horizontal = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(item.title, style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
                item.subtitle?.let { Text(it, color = Color.White.copy(alpha = 0.75f), textAlign = TextAlign.Center) }
                if (item is Playable.Live && item.siblings.size > 1) Text("Wische über das Bild, um umzuschalten", Modifier.padding(top = 4.dp), style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = 0.6f))
                state.notice?.let { if (BuildConfig.V4) Notice(it, Modifier.padding(top = 10.dp)) else Text(it, Modifier.padding(top = 6.dp), color = MaterialTheme.colorScheme.primary, textAlign = TextAlign.Center) }
            }
            if (state.status == Status.ERROR) Column(Modifier.padding(horizontal = 24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (!(BuildConfig.V4 && state.busy && BusyElsewhere(state, false) { controller.retry() })) {
                    Text(state.error.orEmpty(), Modifier.semantics { liveRegion = LiveRegionMode.Polite }, color = MaterialTheme.colorScheme.error, textAlign = TextAlign.Center)
                    Button({ controller.retry() }) { Text("Nochmal versuchen") }
                }
                FilledTonalButton({ cast.disconnect() }, colors = ButtonDefaults.filledTonalButtonColors(GlassStrong, Color.White)) { AppIcon(R.drawable.ic_phone, null); Spacer(Modifier.width(8.dp)); Text("Auf dem $GADGET ansehen") }
            } else {
                Column(Modifier.padding(horizontal = 12.dp)) { if (item is Playable.Live) NowNext(item) else if (!item.isLive) SeekBar(state, controller) {} }
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) { Transport(state, controller) {} }
            }
            Row(Modifier.widthIn(max = 460.dp).fillMaxWidth().padding(horizontal = 24.dp), verticalAlignment = Alignment.CenterVertically) {
                AppIcon(R.drawable.ic_volume, null)
                SlimSlider(volume, { volume = it; if (cast.muted) cast.muted = false; cast.volume = it }, "Lautstärke am Fernseher", Modifier.weight(1f).padding(start = 12.dp), color = if (BuildConfig.V4) Color.White else MaterialTheme.colorScheme.primary)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                if (item is Playable.Live) {
                    if (beside == null) ActionIcon(R.drawable.ic_list, "Senderliste") { channels = true }
                    if (item.channel.variants.size > 1) ActionIcon(R.drawable.ic_quality, "Qualität") { sheet = Sheet.QUALITY }
                }
                ActionIcon(R.drawable.ic_audio, "Kein Ton?") { sheet = Sheet.SOUND }
                ActionIcon(R.drawable.ic_timer, "Schlummer-Timer") { sheet = Sheet.SLEEP }
                FilledTonalButton({ controller.stop() }, colors = ButtonDefaults.filledTonalButtonColors(GlassStrong, Color.White)) { AppIcon(R.drawable.ic_stop, null); Spacer(Modifier.width(8.dp)); Text("Beenden") }
            }
            Spacer(Modifier.height(16.dp))
        }
        if (beside != null) Box(Modifier.weight(1f).fillMaxHeight().safeDrawingPadding()) { ChannelList(beside, controller) {} }
        }
        if (beside == null) ChannelPanel(channels, state, controller) { channels = false }
        sheet?.let { OptionsSheet(it, state, controller) { sheet = null } }
    }
}
