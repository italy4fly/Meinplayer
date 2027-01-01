package app.meinplayer.ui

import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.material3.NavigationBarDefaults
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.annotation.DrawableRes
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.foundation.layout.consumeWindowInsets
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.LocalTextStyle
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.activity.compose.LocalActivity
import app.meinplayer.BuildConfig
import app.meinplayer.GADGET
import app.meinplayer.MainActivity
import app.meinplayer.R
import androidx.compose.foundation.layout.Spacer
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.unit.Dp
import app.meinplayer.core.ContentType
import app.meinplayer.data.Library
import app.meinplayer.data.LoadState
import app.meinplayer.data.Profile
import app.meinplayer.data.SessionState
import app.meinplayer.graph
import app.meinplayer.core.PrimeTime
import app.meinplayer.Playroom
import app.meinplayer.StayAtPlay
import app.meinplayer.playback.PlayState
import app.meinplayer.playback.Playable
import app.meinplayer.playback.Status

@Composable
fun Root(inPip: Boolean) {
    val family by LocalContext.current.graph.user.family.whileSeen()
    ForChild(family.active.child) { Shell(inPip) }
}

@Composable
private fun Shell(inPip: Boolean) {
    val graph = LocalContext.current.graph
    val session by graph.repository.session.collectAsStateWithLifecycle()
    // Ohne die laufende Stelle: Wer sie zeigt, holt sie sich selbst.
    val play by graph.player.state.rememberPart { it.calm() }
    val expanded by graph.player.expanded.collectAsStateWithLifecycle()
    val docked by graph.player.docked.collectAsStateWithLifecycle()
    val asks: WhoAsks = viewModel()
    Surface(Modifier.fillMaxSize().ground(), color = Color.Transparent, contentColor = MaterialTheme.colorScheme.onBackground) {
        when (session) {
            SessionState.Starting -> Box(Modifier.fillMaxSize(), Alignment.Center) { PoweredBy() }
            SessionState.LoggedOut -> LoginScreen()
            is SessionState.LoggedIn -> if (graph.remote) RemoteRoot(play) else if (asks.open) WhoScreen(asks, viewModel()) else {
                val showPlayer = expanded && play.item != null
                // Bleibt auch unter dem Player bestehen, sonst wären alle Listen danach wieder oben.
                val small = docked && !showPlayer && play.item != null && !play.casting
                // Neben dem kleinen Bild arbeiten die Seiten wie immer. Im Bild-im-Bild des Systems sieht sie niemand.
                val covered = showPlayer || small && inPip
                CompositionLocalProvider(LocalCovered provides covered) { Box(Modifier.fillMaxSize().restWhile(covered)) { MainScreen(play, covered, small) } }
                if (showPlayer || small) {
                    // Vor dem Player, damit dessen eigene Zurück-Behandlung (Sperre, Senderliste) Vorrang hat.
                    if (showPlayer) BackHandler { graph.player.collapse() }
                    PlayerScreen(play, inPip, small)
                }
                if (!inPip && !LocalBehindFilm.current) { StillAsk(); if (BuildConfig.V4) { ReminderHost(); if (play.item == null) HandedOver() } }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainScreen(play: PlayState, covered: Boolean, docked: Boolean = false, nav: NavViewModel = viewModel()) {
    CountRebuild("Hauptseite")
    val graph = LocalContext.current.graph
    val library by graph.repository.library.collectAsStateWithLifecycle()
    val load by graph.repository.load.collectAsStateWithLifecycle()
    val catalog by graph.repository.catalog.collectAsStateWithLifecycle()
    val family by graph.user.family.whileSeen()
    val profile = family.active
    // Hinter der Tür für Eltern hat ein Kind nichts verloren, egal wie es dorthin geriete.
    val playroom = graph.playroom?.takeIf { profile.child && it.shows(profile.id) }
    val screen = nav.stack.lastOrNull()?.takeIf { !(it.parental && profile.child) && (it != Play || playroom != null) }
    // „Spielen“ ist für das Kind ein Reiter wie die anderen, auch wenn die Seite obenauf liegt.
    val playing = screen == Play
    fun play() { nav.select(Tab.HOME); nav.open(Play) }
    if (playroom != null) StayAtPlay(playing, ::play)
    val pages = rememberSaveableStateHolder()
    var choosing by remember(nav.homes) { mutableStateOf(false) }
    var goingHome by remember(nav.homes) { mutableStateOf(false) }
    // Aufgeklappt steht die Liste links und das Offene rechts, getrennt durch das Scharnier.
    val posture = rememberPosture()
    val left = (posture.seam ?: (posture.size.width / 2)) - RAIL
    val paired = posture.wide && left >= 300.dp && posture.size.width - RAIL - left >= 320.dp && nav.stack.all { it.title } && library?.let { it.profileId == profile.id && !it.isEmpty } == true
    val user by graph.user.data.whileSeen()
    // Bei Live-TV soll die rechte Seite nie leer sein: Dort steht, was auf dem laufenden oder dem obersten Sender kommt.
    val first = if (paired && nav.tab == Tab.LIVE) library?.takeIf { it.profileId == profile.id }?.let { rememberChannels(it, nav.liveCategory, user) }.orEmpty() else emptyList()
    val suggested = if (screen == null && first.isNotEmpty()) Screen.Guide((play.item as? Playable.Live)?.channel?.key?.takeIf { library?.channelByKey?.containsKey(it) == true } ?: first.first().key) else null
    val beside = (screen ?: suggested)?.takeIf { paired }
    val split = beside != null
    SideEffect { nav.beside = split }
    // Bei Live-TV steht rechts immer ein Sender. Einen anderen anzusehen führt nirgendwohin, von wo man zurück müsste: Oben bleibt alles, wie es ist.
    val browsing = BuildConfig.V4 && split && nav.tab == Tab.LIVE
    val typing = LocalFocusManager.current
    // Sonst blinkte unter dem Player der Strich im Suchfeld weiter.
    LaunchedEffect(covered) { if (covered) typing.clearFocus() }
    LaunchedEffect(screen, split) { if (split && screen != null) typing.clearFocus() }
    // Beim Koppeln bekommt das Profil eine neue Kennung; das Fenster dazu soll dabei stehen bleiben.
    fun page(s: Screen?) = if (s == Screen.Devices) "geraete" else "${profile.id}/${s?.toString() ?: nav.tab.name}"
    val showsTitle = screen is Screen.MovieDetail || screen is Screen.SeriesDetail || screen is Screen.Guide
    val remote = graph.remote
    val keys = remote && screen == null && nav.tab == Tab.HOME
    // Nebeneinander hat jede Seite ihr eigenes Licht: Daran sieht man, was zusammengehört.
    val glow = (if (showsTitle && !split) nav.besideGlow else nav.glow)?.takeIf { showsTitle && !split || (screen == null || split) && nav.tab == Tab.HOME }
    // Auf der Seite eines Titels taucht sein Cover den ganzen Raum in Farbe, sonst fällt nur von oben etwas Licht herein.
    val deep = !split && (screen is Screen.MovieDetail || screen is Screen.SeriesDetail)
    val paneGlow = nav.besideGlow.takeIf { split }
    val paneLight = animateColorAsState(paneGlow?.top?.let { inRoom(it) }?.copy(alpha = if (beside is Screen.Guide) 0.18f else 0.28f) ?: Color.Transparent, tween(600), label = "Licht rechts")
    val paneShade = animateColorAsState(paneGlow?.bottom?.let { inRoom(it) }?.copy(alpha = if (beside is Screen.Guide) 0.10f else 0.14f) ?: Color.Transparent, tween(600), label = "Schatten rechts")
    val paneGround = MaterialTheme.colorScheme.surfaceContainerLow; val paneHigh = lerp(paneGround, roomLight, 0.38f)
    val light = animateColorAsState(glow?.top?.let { inRoom(it) }?.copy(alpha = if (deep) 0.34f else 0.28f) ?: Color.Transparent, tween(600), label = "Licht")
    val shade = animateColorAsState(glow?.bottom?.takeIf { keys }?.let { inRoom(it) }?.copy(alpha = 0.30f) ?: Color.Transparent, tween(600), label = "Schatten")
    val backdrop = rememberBackdrop()
    // Seiten zum Blättern laufen unter der Leiste durch. Wo unten etwas feststeht oder getippt wird, bleibt sie frei.
    val under = !keys && (screen == null || showsTitle || playing)
    // Liegt das Handy offen auf der Familienseite herum, fragt sie beim nächsten Öffnen wieder nach der PIN, auch wenn darüber noch etwas anderes offen ist.
    var locked by remember { mutableStateOf(false) }
    LaunchedEffect(screen) { if (nav.stack.none { it.behindPin }) locked = false }
    // Der wirkliche Stand: Beim Aufwachen kann die Fernbedienung schon zu den Tasten zurückgekehrt sein.
    LifecycleEventEffect(Lifecycle.Event.ON_START) { if (nav.stack.any { it.behindPin } && !graph.pin.managing) locked = true }
    fun leave() { if (nav.guard?.invoke() != true) { if (browsing) nav.select(Tab.HOME) else nav.leave(graph) } }
    fun switchTo(t: Tab) { if (nav.guard?.invoke() != true) { if (screen is Screen.Access) nav.leave(graph); nav.select(t) } }
    // Auf den Tasten steht das in der Anzeige. Die Lautstärketasten am Rand gehen aber auf jeder Seite.
    val context = LocalContext.current
    val touch = rememberTouch()
    if (remote && !keys) LaunchedEffect(Unit) { graph.buttons.problems.collect { touch(Feel.NO); Toast.makeText(context, it, Toast.LENGTH_LONG).show() } }
    BackHandler(nav.canGoBack && !covered) { leave() }
    // Aufgeklappt und auf dem Tablet macht die Seite ihm Platz, auf der es liegt.
    val activity = LocalActivity.current as? MainActivity
    BackHandler(docked && !nav.canGoBack && !covered) { activity?.leaveWatching() }
    val dock = if (docked) rememberDockRoom(posture) else null
    val corner = if (dock != null && posture.wide) graph.dockSpot.corner else null
    // Als Fernbedienung gibt es keinen großen Player: Ausgewähltes startet am Fernseher, hier erscheinen die Tasten.
    if (remote) {
        val expanded by graph.player.expanded.collectAsStateWithLifecycle()
        LaunchedEffect(expanded) { if (expanded) { graph.player.expanded.value = false; nav.showRemote() } }
    }

    Scaffold(
        // Das Licht des wichtigsten Titels fällt von oben in den Raum.
        Modifier.drawBehind { if (shade.value.alpha > 0f) drawRect(shade.value) }.coverLight(light).then(
            // Die rechte Seite liegt als eigenes Blatt neben dem Scharnier. Rechts reicht es über den Rand hinaus.
            if (!split) Modifier else Modifier.drawWithCache {
                val at = Offset((RAIL + left + SEAM).toPx(), 0f); val sheet = Size(size.width - at.x + RoundStage.toPx(), size.height); val round = CornerRadius(RoundStage.toPx())
                val fill = paneShade.value.compositeOver(paneGround); val top = paneShade.value.compositeOver(paneHigh); val c = paneLight.value; val high = size.height * COVER_REACH
                // Wo das Licht aufhört, ist es durchsichtig. Die Rundung unten braucht darum keine eigene Form.
                val shine = Brush.verticalGradient(0f to c, 0.45f to c.copy(alpha = c.alpha * 0.48f), 1f to c.copy(alpha = 0f), endY = high)
                // Auch rechts fällt das Licht des Raums von oben herein, und eine feine Kante zeigt, wo das Blatt beginnt.
                val body = Brush.verticalGradient(0f to top, 0.6f to fill, endY = size.height); val line = Stroke(1.dp.toPx())
                onDrawBehind { drawRoundRect(body, at, sheet, round); if (c.alpha > 0f) drawRoundRect(shine, at, sheet, round); drawRoundRect(Hairline, at, sheet, round, line) }
            },
        ),
        containerColor = Color.Transparent,
        topBar = {
            if (keys) RemoteTopBar(profile, play, nav) { choosing = true }
            else if (posture.wide) WideBar(
                if ((screen == null || split) && nav.tab == Tab.HOME) greeting(profile) else title(screen.takeIf { !split }, nav.tab), left.takeIf { split }, beside?.let(::kind).orEmpty(),
                margin = if (screen != null && !screen.title && !playing) ((posture.size.width - RAIL - PAGE) / 2).coerceAtLeast(0.dp) else 0.dp,
                onBack = if (screen != null && !browsing && !playing) ({ leave() }) else null, deeper = nav.stack.size > 1,
            ) {
                CastButton()
                // Mitten in einer Seite für Eltern wechselt niemand das Profil, und halb Eingetipptes ginge dabei verloren.
                if (screen?.behindPin != true) ProfileButton(profile) { choosing = true }
            } else TopAppBar(
                title = { Text(if ((screen == null || split) && nav.tab == Tab.HOME) greeting(profile) else title(screen.takeIf { !split }, nav.tab), Modifier.semantics { heading() }, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleLarge) },
                navigationIcon = {
                    if (screen != null && !playing) ActionIcon(R.drawable.ic_back, "Zurück") { leave() }
                    else if (nav.tab == Tab.HOME) BrandMark(Modifier.padding(start = 12.dp, end = 4.dp).size(30.dp))
                },
                actions = {
                    CastButton()
                    if (screen == null || playing) ProfileButton(profile) { choosing = true }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent),
            )
        },
        bottomBar = {
            // Frei schwebend: Die Seite ist ringsum zu sehen und verliert sich nach unten im Dunkeln.
            val ground = shade.value.compositeOver(MaterialTheme.colorScheme.background)
            Column(
                // Fängt auch Tipps knapp neben dem Glas ab: Was darunter liegt, war nicht gemeint.
                Modifier.fillMaxWidth().pointerInput(Unit) {}.drawBehind { if (under && (!posture.wide || play.item != null && !docked)) drawRect(Brush.verticalGradient(0f to ground.copy(alpha = 0f), 0.6f to ground.copy(alpha = 0.75f), 1f to ground.copy(alpha = 0.92f))) }
                    .windowInsetsPadding(NavigationBarDefaults.windowInsets).padding(start = if (posture.wide) RAIL else 12.dp, end = 12.dp, top = 8.dp, bottom = 8.dp),
                Arrangement.spacedBy(8.dp), Alignment.CenterHorizontally,
            ) {
                Undo()
                if (dock != null) { if (!posture.wide) Spacer(Modifier.height(dock.height)) }
                else if (play.item != null && !keys) MiniPlayer(play, backdrop.takeIf { under })
                if (!posture.wide) TabBar(nav.tab.takeIf { screen == null }, remote, door = remote && !profile.child, backdrop.takeIf { under }, shade.value, playroom, playing, onPlay = ::play, onDoor = { goingHome = true }) { switchTo(it) }
            }
        },
    ) { padding ->
        val room = if (under) PaddingValues(top = padding.calculateTopPadding()) else padding
        CompositionLocalProvider(LocalBelow provides if (under) padding.calculateBottomPadding() else 0.dp) { Column(Modifier.fillMaxSize().behindGlass(backdrop).padding(room).consumeWindowInsets(room)) {
            // Beim Profilwechsel kommt der Katalog einen Moment später: Nie den des Vorgängers zeigen.
            val lib = library?.takeIf { it.profileId == profile.id }
            if (load.loading && lib != null) LoadingLine(Modifier.fillMaxWidth().height(2.dp))
            val offer = rememberOffer(load.error)
            fun downloads() { if (nav.stack.lastOrNull() != Screen.Downloads) nav.open(Screen.Downloads) }
            // Bei den Downloads selbst wäre der Hinweis darauf überflüssig.
            if ((load.error != null || offer != null) && lib != null && !lib.isEmpty && !(offer != null && screen == Screen.Downloads)) {
                // Oben in einer Ecke läge das kleine Bild sonst auf der Meldung, rechts sogar auf ihrem Knopf.
                val aside = if (dock != null && corner?.top == true) dock.width + 24.dp else 0.dp
                val besideRail = posture.wide && !(aside > 0.dp && corner?.left == true)
                Box(Modifier.padding(start = if (aside > 0.dp && corner?.left == true) RAIL + aside else 0.dp, end = if (corner?.left == false) aside else 0.dp)) { if (offer != null) OfferBar(offer, besideRail, ::downloads) { graph.repository.refresh() } else Banner(load.error!!, besideRail) { graph.repository.refresh() } }
            }
            // Eigener Zustand je Seite: Beim Zurückkehren steht die Liste noch an derselben Stelle.
            val content = @Composable { screen: Screen? -> pages.SaveableStateProvider(page(screen)) {
                val fade = remember { Animatable(0f) }
                LaunchedEffect(Unit) { fade.animateTo(1f, tween(160)) }
                Box(Modifier.fillMaxSize().graphicsLayer { alpha = if (locked) 0f else fade.value }) {
                    when {
                        playing -> playroom?.Page()
                        screen == Screen.Settings -> SettingsScreen(nav)
                        screen is Screen.Categories -> CategoriesScreen(screen.type)
                        screen == Screen.Family -> FamilyScreen(nav)
                        screen == Screen.Devices -> DevicesScreen()
                        screen == Screen.Reminders -> RemindersScreen(nav)
                        screen == Screen.Downloads -> DownloadsScreen(nav)
                        screen == Screen.Logins -> LoginsScreen(nav)
                        screen == Screen.AddLogin -> AddLoginScreen(nav)
                        screen is Screen.EditProfile -> EditProfileScreen(screen.id, nav)
                        screen is Screen.Access -> AccessScreen(screen.id, nav) { nav.leave(graph) }
                        lib != null && lib.isEmpty && profile.child && catalog?.isEmpty == false -> KidsEmpty(nav)
                        // Ohne Inhalte bliebe nur eine Fehlerseite. Was auf dem Gerät liegt, geht trotzdem.
                        (lib == null || lib.isEmpty) && offer != null -> Box(Modifier.fillMaxSize(), Alignment.Center) { OfferPage(offer, ::downloads) { graph.repository.refresh() } }
                        lib == null || lib.isEmpty -> EmptyLibrary(load, ready = lib != null, nav)
                        screen != null -> Detail(screen, lib, nav)
                        else -> when (nav.tab) {
                            Tab.HOME -> if (remote) RemoteScreen(lib, play, nav) else HomeScreen(lib, nav, covered)
                            Tab.LIVE -> LiveScreen(lib, nav)
                            Tab.MOVIES -> MoviesScreen(lib, nav)
                            Tab.SERIES -> SeriesScreen(lib, nav)
                            Tab.SEARCH -> if (LocalContext.current.graph.finds != null) FindPage(lib, nav) else if (BuildConfig.V4) SearchPage(lib, nav) else SearchScreen(lib, nav)
                        }
                    }
                }
            } }
            // Aufgestellt wie ein Laptop endet die Bühne über dem Knick. Schaut oben schon das kleine Bild zu, beginnt sie erst darunter: Quer über dem Knick stünde sie sonst.
            val table = posture.table
            // Mit normaler Schrift passt der Knopf eines Senders noch über den Knick.
            val large = bigLetters
            val head = padding.calculateTopPadding()
            val below = table?.takeIf { corner?.top == true }?.let { (_, bottom) -> bottom - head }
            fun lowered(side: Boolean?, page: Screen?) = below != null && (side == null || corner?.left == side) && (page is Screen.MovieDetail || page is Screen.SeriesDetail || page is Screen.Guide && large || page == null && nav.tab == Tab.HOME)
            fun stage(side: Boolean?, page: Screen?) = if (!posture.wide) null else Stage(left, when {
                table == null -> (posture.size.height * 0.54f).coerceIn(320.dp, 520.dp)
                lowered(side, page) -> (posture.size.height - table.second - padding.calculateBottomPadding() - 12.dp).coerceAtLeast(300.dp)
                else -> (table.first - head - 12.dp).coerceAtLeast(300.dp)
            })
            // Unten dürfen Listen darunter durchlaufen, oben und bei festen Seiten beginnt der Inhalt erst daneben.
            val beneath = @Composable { left: Boolean?, page: Screen?, inner: @Composable () -> Unit ->
                val here = corner != null && dock != null && (left == null || corner.left == left)
                val floats = here && !corner!!.top && under
                val ends = here && !corner!!.top && !under
                val ground = MaterialTheme.colorScheme.background
                CompositionLocalProvider(LocalBelow provides LocalBelow.current + if (floats) dock!!.need else 0.dp) {
                    Box(Modifier.fillMaxSize().padding(top = if (here && corner!!.top) maxOf(dock!!.need, below?.takeIf { lowered(left, page) } ?: 0.dp) else 0.dp, bottom = if (ends) dock!!.need else 0.dp)
                        // Eine feste Seite endet über dem kleinen Bild weich statt mitten in einer Zeile.
                        .then(if (ends) Modifier.drawWithContent { drawContent(); val h = 40.dp.toPx(); drawRect(Brush.verticalGradient(listOf(ground.copy(alpha = 0f), ground), size.height - h, size.height), Offset(0f, size.height - h)) } else Modifier)) { inner() }
                }
            }
            Row(Modifier.fillMaxSize()) {
                if (posture.wide) SideRail(nav.tab.takeIf { screen == null || split }, low = posture.size.height < 700.dp, playroom, playing, onPlay = ::play) { switchTo(it) }
                // Liste und Titel haben je ihren festen Platz. So bleiben beide beim Auf- und Zuklappen, wo sie waren.
                if (screen == null || split) CompositionLocalProvider(LocalRoom provides if (split) Room.HALF else if (posture.wide) Room.WIDE else Room.USUAL, LocalBeside provides beside, LocalStage provides stage(true.takeIf { split }, null)) {
                    Box(if (split) Modifier.width(left).fillMaxHeight() else Modifier.weight(1f).fillMaxHeight()) { beneath(true.takeIf { split }, null) { content(null) } }
                }
                (if (split) beside else screen)?.let { open ->
                    CompositionLocalProvider(LocalRoom provides if (split) Room.HALF else if (posture.wide) Room.WIDE else Room.USUAL, LocalStage provides stage(false.takeIf { split }, open)) {
                        // Einstellungen quer über den ganzen Bildschirm liest niemand gern.
                        Box(Modifier.weight(1f).fillMaxHeight().padding(start = if (split) SEAM else 0.dp), Alignment.TopCenter) { Box(if (posture.wide && !open.title && !playing) Modifier.widthIn(max = PAGE) else Modifier) { beneath(false.takeIf { split }, open) { content(open) } } }
                    }
                }
            }
        } }
    }
    // Ein Fenster läge über dem Vorspann statt darunter.
    if (locked && !LocalBehindFilm.current) PinSheet("Eltern-PIN", { locked = false; if (!nav.endVisit()) nav.stack.removeAll { it.behindPin } }) { locked = false }
    if (goingHome) SmartHomeDoor { goingHome = false }
    if (choosing) ProfileSheet(nav) { choosing = false }
}

/** Platz für die seitliche Leiste samt Rand. */
internal val RAIL = 96.dp
/** So viel Luft lässt das rechte Blatt zum Scharnier. */
private val SEAM = 6.dp
/** Einstellungen werden nie breiter. */
private val PAGE = 640.dp

private fun kind(screen: Screen) = when (screen) { is Screen.MovieDetail -> "Film"; is Screen.SeriesDetail -> "Serie"; is Screen.Person -> "Person"; else -> "Programm" }

@Composable
private fun ProfileButton(profile: Profile, onClick: () -> Unit) = IconButton(onClick, Modifier.padding(end = 4.dp).semantics { contentDescription = "Profil wechseln" }) { Avatar(profile, 36.dp) }

/**
 * Aufgeklappt hat jede Seite ihre eigene Überschrift, in einer Linie mit dem, was darunter steht. Das Kreuz gehört zur rechten.
 * @param left Breite der linken Seite, wenn rechts etwas daneben steht
 * @param deeper rechts geht es zuerst zum vorigen Titel zurück; dann steht dort ein Pfeil
 */
@Composable
private fun WideBar(title: String, left: Dp?, beside: String, margin: Dp, onBack: (() -> Unit)?, deeper: Boolean, actions: @Composable () -> Unit) = Row(
    Modifier.fillMaxWidth().windowInsetsPadding(TopAppBarDefaults.windowInsets).height(64.dp), verticalAlignment = Alignment.CenterVertically,
) {
    val style = MaterialTheme.typography.titleLarge
    Box(Modifier.width(RAIL), Alignment.Center) { BrandMark(Modifier.size(32.dp)) }
    Row((if (left != null) Modifier.width(left) else Modifier.weight(1f)).padding(start = margin), verticalAlignment = Alignment.CenterVertically) {
        if (left == null && onBack != null) ActionIcon(R.drawable.ic_back, "Zurück", Modifier.padding(start = 4.dp), onClick = onBack)
        Text(title, Modifier.padding(start = if (left == null && onBack != null) 4.dp else 16.dp, end = 8.dp).semantics { heading() }, maxLines = 1, overflow = TextOverflow.Ellipsis, style = style)
    }
    if (left != null) {
        Spacer(Modifier.width(if (onBack != null) SEAM + 4.dp else SEAM + 16.dp))
        if (onBack != null) ActionIcon(if (deeper) R.drawable.ic_back else R.drawable.ic_close, "Zurück", onClick = onBack)
        Text(beside, Modifier.weight(1f).padding(start = if (onBack != null) 4.dp else 0.dp).semantics { heading() }, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    actions()
}

/** Aufgeklappt liegen die Daumen an den Seiten: Dort stehen dann die Reiter, auf halber Höhe. */
@Composable
private fun SideRail(selected: Tab?, low: Boolean, playroom: Playroom?, playing: Boolean, onPlay: () -> Unit, onSelect: (Tab) -> Unit) = Box(
    // In einem niedrigen Fenster reichte sie sonst unter die Leiste mit dem laufenden Titel.
    Modifier.width(RAIL).fillMaxHeight().then(if (low) Modifier.padding(bottom = LocalBelow.current) else Modifier.windowInsetsPadding(NavigationBarDefaults.windowInsets)), Alignment.Center,
) {
    val count = Tab.entries.size + if (playroom != null) 1 else 0
    var finger by remember { mutableStateOf<Float?>(null) }
    val touch = rememberTouch()
    val select by rememberUpdatedState(onSelect)
    val drop = rememberDrop(
        finger?.let { (it - 0.5f / count).coerceIn(0f, (count - 1f) / count).let { a -> a to a + 1f / count } } ?: (if (playing) count - 1 else selected?.ordinal)?.let { it.toFloat() / count to (it + 1f) / count },
    )
    val play by rememberUpdatedState(onPlay)
    val shape = RoundedCornerShape(36.dp)
    Column(
        Modifier.width(76.dp).heightIn(max = (380.dp + 60.dp * (labelScale() - 1f)) * (count.toFloat() / Tab.entries.size)).fillMaxHeight().pane(shape).padding(vertical = 5.dp)
            .pointerInput(count) {
                detectVerticalDragGestures(
                    onDragStart = { finger = it.y / size.height }, onDragCancel = { finger = null },
                    onDragEnd = { touch(Feel.SNAP); finger?.let { f -> Tab.entries.getOrNull((f * count).toInt())?.let(select) ?: if (playroom != null) play() else select(Tab.entries.last()) }; finger = null },
                ) { change, _ ->
                    change.consume()
                    val to = (change.position.y / size.height).coerceIn(0f, 1f)
                    if (finger?.let { f -> (f * count).toInt() != (to * count).toInt() } == true) touch(Feel.STEP)
                    finger = to
                }
            }.dropBehindColumn(drop, 5.dp).selectableGroup(),
    ) {
        Tab.entries.forEach { t -> TabItem(t.label, t.icon, t == selected, Modifier.weight(1f).fillMaxWidth()) { touch(Feel.SNAP); onSelect(t) } }
        if (playroom != null) TabItem(Playroom.LABEL, playroom.icon, playing, Modifier.weight(1f).fillMaxWidth()) { touch(Feel.SNAP); onPlay() }
    }
}

/** Die Reiter in einer Kapsel aus Glas. Der Tropfen gleitet zum gewählten und lässt sich auch mit dem Finger dorthin ziehen. */
@Composable
private fun TabBar(selected: Tab?, remote: Boolean, door: Boolean, backdrop: Backdrop?, shade: Color, playroom: Playroom?, playing: Boolean, onPlay: () -> Unit, onDoor: () -> Unit, onSelect: (Tab) -> Unit) {
    val tabs = Tab.entries.size + if (playroom != null) 1 else 0
    // Ein sechster Reiter lässt auf schmalen Handys weniger Platz für grosse Schrift.
    val tight = playroom != null
    val count = tabs + if (door) 1 else 0
    var finger by remember { mutableStateOf<Float?>(null) }
    val touch = rememberTouch()
    val select by rememberUpdatedState(onSelect)
    val leave by rememberUpdatedState(if (playroom != null) onPlay else onDoor)
    val drop = rememberDrop(
        finger?.let { ((it - 0.5f / count).coerceIn(0f, (tabs - 1f) / count)).let { a -> a to a + 1f / count } } ?: (if (playing) tabs - 1 else selected?.ordinal)?.let { it.toFloat() / count to (it + 1f) / count },
    )
    val shape = RoundedCornerShape(32.dp)
    Row(
        Modifier.widthIn(max = 560.dp).fillMaxWidth().height(if (remote) 64.dp else tabHeight(LocalDensity.current.fontScale))
            .then(if (backdrop != null) Modifier.glass(backdrop, shade, 32.dp) else Modifier.clip(shape).background(Glass)).brightRim(shape).padding(horizontal = 5.dp)
            .pointerInput(count) {
                detectHorizontalDragGestures(
                    onDragStart = { finger = it.x / size.width }, onDragCancel = { finger = null },
                    onDragEnd = { touch(Feel.SNAP); finger?.let { f -> (f * count).toInt().coerceIn(0, count - 1).let { i -> Tab.entries.getOrNull(i)?.let(select) ?: leave() } }; finger = null },
                ) { change, _ -> 
                    change.consume()
                    val to = (change.position.x / size.width).coerceIn(0f, 1f)
                    if (finger?.let { f -> (f * count).toInt() != (to * count).toInt() } == true) touch(Feel.STEP)
                    finger = to
                }
            }.dropBehind(drop, 5.dp).selectableGroup(),
    ) {
        Tab.entries.forEach { t -> TabItem(if (remote && t == Tab.HOME) "Tasten" else t.label, if (remote && t == Tab.HOME) R.drawable.ic_remote else t.icon, t == selected, Modifier.weight(1f).fillMaxHeight(), tight) { touch(Feel.SNAP); onSelect(t) } }
        if (playroom != null) TabItem(Playroom.LABEL, playroom.icon, playing, Modifier.weight(1f).fillMaxHeight(), tight) { touch(Feel.SNAP); onPlay() }
        // Kein Reiter, sondern eine Tür nach draußen. Kindern bleibt sie verschlossen: Dahinter liegen Türschlösser und Kameras.
        if (door) TabItem("Zuhause", R.drawable.ic_home, false, Modifier.weight(1f).fillMaxHeight()) { touch(Feel.SNAP); onDoor() }
    }
}

@Composable
private fun TabItem(label: String, @DrawableRes icon: Int, selected: Boolean, modifier: Modifier, tight: Boolean = false, onClick: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.88f else 1f, spring(0.45f, 700f), label = "Druck")
    val color by animateColorAsState(Color.White.copy(alpha = if (selected) 1f else 0.74f), label = "Farbe")
    Column(
        modifier.selectable(selected, source, null, role = Role.Tab, onClick = onClick).padding(horizontal = if (tight) 2.dp else 5.dp).graphicsLayer { scaleX = scale; scaleY = scale },
        Arrangement.spacedBy(2.dp, Alignment.CenterVertically), Alignment.CenterHorizontally,
    ) {
        // Der offene Reiter liegt auf der helleren Kapsel; bei Kindern leuchtet sein Zeichen warm.
        AppIcon(icon, null, Modifier.size(24.dp), if (selected && LocalChild.current) MaterialTheme.colorScheme.primary else color)
        CompositionLocalProvider(LocalTextStyle provides MaterialTheme.typography.labelSmall.let { it.copy(color = color, fontSize = it.fontSize * (if (tight) labelScale().coerceAtMost(1.2f) else labelScale()) / LocalDensity.current.fontScale.coerceAtLeast(1f), lineHeight = if (BuildConfig.V4) 1.2.em else it.lineHeight) }) { TabLabel(label) }
    }
}

/** So hoch ist die Leiste mit den Reitern. */
internal fun tabHeight(fontScale: Float) = 64.dp + 20.dp * (if (BuildConfig.V4) fontScale.coerceIn(1f, 1.4f) - 1f else 0f)

/** So weit wächst die Schrift der Leiste mit. Mehr trägt sie nicht, ohne dass ein Wort abgeschnitten wird. Als Fernbedienung bleibt sie gleich: Darüber liegen die Tasten, und die sollen bleiben, wo die Hand sie kennt. */
@Composable
private fun labelScale() = if (BuildConfig.V4 && !LocalContext.current.graph.remote) LocalDensity.current.fontScale.coerceIn(1f, 1.4f) else 1f

/** Als Fernbedienung wächst hier die Schrift nicht mit, sonst wäre jeder Reiter anders gross. Auf schmalen Geräten lieber etwas kleiner als abgeschnitten. */
@Composable
private fun TabLabel(text: String) = Text(text, maxLines = 1, softWrap = false, autoSize = TextAutoSize.StepBased(if (BuildConfig.V4) LocalTextStyle.current.fontSize * (if (LocalContext.current.graph.remote) 0.64f else 0.8f) else 7.sp, LocalTextStyle.current.fontSize, 0.5.sp))

private fun title(screen: Screen?, tab: Tab) = when (screen) {
    null -> tab.label
    Play -> Playroom.LABEL
    Screen.Settings -> "Einstellungen"
    is Screen.Categories -> "Kategorien"
    is Screen.Guide -> "Programm"
    Screen.Family -> "Familie"
    Screen.Devices -> "Geräte abgleichen"
    Screen.Reminders -> "Erinnerungen"
    Screen.Downloads -> "Downloads"
    Screen.Logins -> "Anbieterzugänge"
    Screen.AddLogin -> "Neuer Zugang"
    is Screen.EditProfile -> if (screen.id == null) "Neues Profil" else "Profil"
    is Screen.Access -> "Freigaben"
    else -> ""
}

@Composable
private fun Detail(screen: Screen, library: Library, nav: NavViewModel) {
    val (name, art) = when (screen) {
        is Screen.MovieDetail -> library.movieById[screen.id].let { it?.name to it?.poster }
        is Screen.SeriesDetail -> library.seriesById[screen.id].let { it?.name to it?.poster }
        is Screen.Guide -> library.channelByKey[screen.channelKey].let { it?.name to it?.logo }
        else -> null to null
    }
    val mood = rememberMood(name.orEmpty(), art)
    LaunchedEffect(mood) { nav.besideGlow = mood.takeIf { name != null } }
    val gone = @Composable { Message(R.drawable.ic_error, "Nicht mehr verfügbar", "Der Anbieter hat diesen Inhalt entfernt.") }
    when (screen) {
        is Screen.MovieDetail -> library.movieById[screen.id]?.let { MovieDetailScreen(it, library, nav) } ?: gone()
        is Screen.SeriesDetail -> library.seriesById[screen.id]?.let { SeriesDetailScreen(it, library, nav) } ?: gone()
        is Screen.Person -> PersonPage(screen.name, library, nav)
        is Screen.Guide -> library.channelByKey[screen.channelKey]?.let {
            // Wer in der Übersicht auf 20:15 steht, meint auch hier die Sendung am Abend.
            val profile = LocalContext.current.graph.user.active
            val evening = nav.tab == Tab.LIVE && nav.evening && !(profile.child && profile.access.daytimeOnly)
            GuideScreen(it, library.channels, if (evening) PrimeTime.evening(rememberNow()) else null, screen.at) { if (nav.stack.isEmpty()) nav.open(screen) }
        } ?: gone()
        else -> Unit
    }
}

@Composable
private fun EmptyLibrary(load: LoadState, ready: Boolean, nav: NavViewModel) {
    val graph = LocalContext.current.graph
    // In einem kleinen Fenster mit grosser Schrift läge der Knopf sonst unter dem Rand.
    val all = Modifier.padding(bottom = LocalBelow.current).verticalScroll(rememberScrollState())
    Box(Modifier.fillMaxSize(), Alignment.Center) {
        when {
            load.loading || load.error == null && !ready -> Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Spinner()
                Text(load.step ?: "Inhalte werden vorbereitet …", Modifier.semantics { liveRegion = LiveRegionMode.Polite }, style = MaterialTheme.typography.titleMedium)
                if (load.loading) Text("Beim ersten Mal kann das eine Minute dauern.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            load.error != null -> Message(R.drawable.ic_error, "Laden hat nicht geklappt", load.error, all, action = "Nochmal versuchen") { graph.repository.refresh() }
            else -> Message(
                R.drawable.ic_filter, "Keine deutschen Inhalte erkannt",
                "Dein Anbieter benennt sie vielleicht ungewöhnlich. Schalte die passenden Kategorien selbst frei.", all, action = "Kategorien öffnen",
            ) { nav.open(Screen.Categories(ContentType.LIVE)) }
        }
    }
}

@Composable
private fun Banner(text: String, wide: Boolean, onRetry: () -> Unit) = Row(
    Modifier.padding(if (wide) RAIL + 16.dp else 16.dp, 4.dp, 16.dp, 4.dp).fillMaxWidth().pane(RoundedCornerShape(RoundCard)).padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically,
) {
    Text(text, Modifier.weight(1f).padding(vertical = 8.dp).semantics { liveRegion = LiveRegionMode.Polite }, style = MaterialTheme.typography.bodyMedium)
    TextButton(onRetry) { Text("Erneut") }
}

/** Wie weit der laufende Titel ist. Eigenständig, damit nur dieser Strich mit der Zeit geht. */
@Composable
internal fun Elapsed(durationMs: Long) {
    CountRebuild("Zeit")
    val position = if (LocalCovered.current) 0 else LocalContext.current.graph.player.state.rememberPart { it.positionMs }.value
    Bar((position.toFloat() / durationMs).coerceIn(0f, 1f), Modifier.height(3.dp), Color.Transparent)
}

/** Kleine Leiste, solange etwas auf dem Fernseher läuft oder auf dem Handy pausiert ist. */
@Composable
private fun MiniPlayer(play: PlayState, backdrop: Backdrop?) {
    val controller = LocalContext.current.graph.player
    val item = play.item ?: return
    val child = LocalContext.current.graph.user.active.child
    val remote = LocalContext.current.graph.remote
    val hidden = (item as? Playable.External)?.private == true
    val shape = RoundedCornerShape(22.dp)
    val mood = rememberMood(item.title, item.art).softly()
    Column(
        Modifier.widthIn(max = 560.dp).fillMaxWidth().then(if (backdrop != null) Modifier.glass(backdrop, mood.top.copy(alpha = 0.7f), 22.dp) else Modifier.clip(shape).ambience(mood, 0.72f)).brightRim(shape)
            .clickable(!hidden, onClickLabel = "Player öffnen") { controller.expanded.value = true },
    ) {
        // Erst nach der Rundung, sonst ragt der Strich aus der Ecke.
        if (play.durationMs > 0 && !item.isLive) Box(Modifier.padding(horizontal = 22.dp)) { Elapsed(play.durationMs) }
        Row(Modifier.padding(start = 12.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            if (item.art != null) Artwork(item.art, item.title, Modifier.size(44.dp).clip(RoundedCornerShape(8.dp)))
            else AppIcon(if (item.isLive) R.drawable.ic_live else R.drawable.ic_movie, null, Modifier.size(44.dp).padding(8.dp), Color.White.copy(alpha = 0.8f))
            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                Text(item.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    when {
                        play.status == Status.ERROR -> "Fehler – antippen für Details"
                        play.device != null -> "Auf ${play.device}"
                        remote -> "Nicht verbunden – antippen"
                        else -> "Auf dem $GADGET weiterschauen"
                    },
                    style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    color = if (play.status == Status.ERROR) MaterialTheme.colorScheme.error else quietAccent,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                )
            }
            if (hidden) {
                if (!child) ActionIcon(R.drawable.ic_close, "Beenden") { controller.stop() }
                return@Row
            }
            if (item is Playable.Live && play.casting) ActionIcon(R.drawable.ic_next, "Nächster Sender") { controller.step(1) }
            if (play.status == Status.LOADING) Spinner(Modifier.padding(12.dp).size(24.dp), strokeWidth = 2.dp)
            else ActionIcon(if (play.status == Status.PLAYING) R.drawable.ic_pause else R.drawable.ic_play, if (play.status == Status.PLAYING) "Pause" else "Abspielen") {
                if (!play.casting) controller.expanded.value = true
                controller.togglePlay()
            }
            ActionIcon(R.drawable.ic_close, "Beenden") { controller.stop() }
        }
    }
}
