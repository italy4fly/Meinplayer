package app.meinplayer.ui

import androidx.compose.ui.draw.drawWithCache
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.meinplayer.core.ContentType
import app.meinplayer.data.Library
import app.meinplayer.data.LoadState
import app.meinplayer.data.Profile
import app.meinplayer.data.SessionState
import app.meinplayer.playback.PlayState
import app.meinplayer.playback.Status
import kotlinx.coroutines.delay
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.fadeOut
import androidx.compose.animation.fadeIn
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.foundation.layout.widthIn
import kotlinx.coroutines.flow.collectLatest
import app.meinplayer.Hint
import app.meinplayer.appGraph
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.input.pointer.PointerButton
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.onPointerEvent
import app.meinplayer.LocalGraph
import app.meinplayer.R
import app.meinplayer.notices

@Composable
fun Root(shell: Shell, nav: NavViewModel) {
    val graph = appGraph()
    val session by graph.repository.session.collectAsStateWithLifecycle()
    val play by graph.player.state.collectAsStateWithLifecycle()
    val expanded by graph.player.expanded.collectAsStateWithLifecycle()
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        when (session) {
            SessionState.Starting -> Box(Modifier.fillMaxSize(), Alignment.Center) { PoweredBy() }
            SessionState.LoggedOut -> LoginScreen()
            is SessionState.LoggedIn -> Box(Modifier.onMouseBack { if (expanded && play.item != null) { shell.leaveSpecial(); graph.player.expanded.value = false } else shell.back(graph, nav) }) {
                val watching = expanded && play.item != null
                LaunchedEffect(watching) { if (!watching) shell.leaveSpecial() }
                // Bleibt auch unter dem Player bestehen, sonst wären alle Listen danach wieder oben.
                MainScreen(play, watching, nav)
                if (watching) PlayerScreen(play, shell)
                StillAsk()
            }
        }
        Notices()
    }
}

@Composable
private fun Notices() {
    var text by remember { mutableStateOf<String?>(null) }
    var shown by remember { mutableStateOf("") }
    LaunchedEffect(Unit) { notices.collectLatest { shown = it; text = it; delay(5_000); text = null } }
    Box(Modifier.fillMaxSize().padding(32.dp), Alignment.BottomCenter) {
        AnimatedVisibility(text != null, enter = fadeIn() + slideInVertically { it }, exit = fadeOut()) {
            Text(shown, Modifier.widthIn(max = 560.dp).background(Color(0xF22A3448), CircleShape).rim(CircleShape).padding(horizontal = 24.dp, vertical = 14.dp), textAlign = TextAlign.Center)
        }
    }
}

/** Die Daumentaste an der Maus geht zurück wie im Browser. */
@OptIn(ExperimentalComposeUiApi::class)
private fun Modifier.onMouseBack(action: () -> Unit) = onPointerEvent(PointerEventType.Press, PointerEventPass.Initial) { if (it.button == PointerButton.Back) { it.changes.forEach { c -> c.consume() }; action() } }

@Composable
fun MainScreen(play: PlayState, covered: Boolean, nav: NavViewModel) {
    val graph = appGraph()
    val library by graph.repository.library.collectAsStateWithLifecycle()
    val load by graph.repository.load.collectAsStateWithLifecycle()
    val catalog by graph.repository.catalog.collectAsStateWithLifecycle()
    val family by graph.user.family.collectAsStateWithLifecycle()
    val profile = family.active
    // Hinter der Tür für Eltern hat ein Kind nichts verloren, egal wie es dorthin geriete.
    val screen = nav.stack.lastOrNull()?.takeIf { !(it.parental && profile.child) }
    val pages = rememberSaveableStateHolder()
    var choosing by remember { mutableStateOf(false) }
    // Beim Koppeln bekommt das Profil eine neue Kennung; das Fenster dazu soll dabei stehen bleiben.
    val page = if (screen == Screen.Devices) "geraete" else "${profile.id}/${screen?.toString() ?: nav.tab.name}"
    val deep = screen is Screen.MovieDetail || screen is Screen.SeriesDetail
    val glow = nav.glow?.takeIf { deep || screen is Screen.Guide || screen == null && nav.tab == Tab.HOME }
    val light by animateColorAsState(glow?.top?.copy(alpha = if (deep) 0.75f else 0.5f) ?: Color.Transparent, tween(600), label = "Licht")
    val shade by animateColorAsState(glow?.bottom?.takeIf { deep }?.copy(alpha = 0.7f) ?: Color.Transparent, tween(600), label = "Schatten")
    // Bleibt der PC auf der Familienseite stehen, fragt sie nach fünf Minuten wieder nach der PIN.
    var locked by remember { mutableStateOf(false) }
    LaunchedEffect(screen) {
        locked = false
        while (screen?.behindPin == true) { if (!graph.pin.managing && !(screen is Screen.Access && screen.fromChild)) locked = true; delay(5_000) }
    }
    /** Von den Freigaben weg geht es nie, ohne sie abzuschließen: Wer aus dem Kinderprofil kam, steht danach wieder dort. */
    fun away(then: () -> Unit) { if (nav.guard?.invoke() != true) { if (screen is Screen.Access) nav.leave(graph); then() } }
    fun leave() { if (nav.guard?.invoke() != true) nav.leave(graph) }

    // Unter dem kleinen Bild in der Ecke muss sich das Ende einer Liste hervorholen lassen.
    CompositionLocalProvider(LocalBelow provides if (play.item != null) 270.dp else 0.dp) { Box(
        Modifier.fillMaxSize().drawBehind {
            drawRect(shade)
            drawRect(Brush.verticalGradient(listOf(light, light.copy(alpha = 0f)), endY = size.height * 0.75f))
        },
    ) {
        Row(Modifier.fillMaxSize()) {
            SideBar(nav.tab.takeIf { screen == null }, profile, screen == Screen.Settings, onProfile = { away { choosing = true } }, onSettings = { away { if (!graph.user.active.child) nav.open(Screen.Settings) } }) { t ->
                away { nav.select(t) }
            }
            Column(Modifier.weight(1f).fillMaxHeight()) {
                Row(Modifier.fillMaxWidth().height(64.dp).padding(start = if (screen == null) 16.dp else 4.dp, end = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (screen != null) ActionIcon(R.drawable.ic_back, "Zurück") { leave() }
                    Text(if (screen == null && nav.tab == Tab.HOME) greeting(profile) else title(screen, nav.tab), Modifier.padding(start = if (screen != null) 4.dp else 0.dp), maxLines = 1, style = MaterialTheme.typography.headlineSmall)
                }
                // Beim Profilwechsel kommt der Katalog einen Moment später: Nie den des Vorgängers zeigen.
                val lib = library?.takeIf { it.profileId == profile.id }
                if (load.loading && lib != null) LinearProgressIndicator(Modifier.fillMaxWidth().height(2.dp))
                if (load.error != null && lib != null && !lib.isEmpty) Banner(load.error!!) { graph.repository.refresh() }
                pages.SaveableStateProvider(page) {
                    val fade = remember { Animatable(0f) }
                    LaunchedEffect(Unit) { fade.animateTo(1f, tween(160)) }
                    // Listen nutzen die ganze Breite. Lange Zeilen mit Text liest niemand gern, die bleiben schmal.
                    val width = when (screen) { null -> 1900.dp; is Screen.MovieDetail, is Screen.SeriesDetail -> 1100.dp; else -> 780.dp }
                    Box(Modifier.fillMaxSize().graphicsLayer { alpha = if (locked) 0f else fade.value }, Alignment.TopCenter) { Box(Modifier.widthIn(max = width).fillMaxSize().padding(bottom = if (screen?.parental == true) LocalBelow.current else 0.dp)) {
                        when {
                            screen == Screen.Settings -> SettingsScreen(nav)
                            screen is Screen.Categories -> CategoriesScreen(screen.type)
                            screen == Screen.Family -> FamilyScreen(nav)
                        screen == Screen.Devices -> DevicesScreen()
                        screen == Screen.Logins -> LoginsScreen(nav)
                        screen == Screen.AddLogin -> AddLoginScreen(nav)
                            screen is Screen.EditProfile -> EditProfileScreen(screen.id, nav)
                            screen is Screen.Access -> AccessScreen(screen.id, nav) { nav.leave(graph) }
                            lib != null && lib.isEmpty && profile.child && catalog?.isEmpty == false -> KidsEmpty(nav)
                            lib == null || lib.isEmpty -> EmptyLibrary(load, ready = lib != null, nav)
                            screen != null -> Detail(screen, lib, nav)
                            else -> when (nav.tab) {
                                Tab.HOME -> HomeScreen(lib, nav, covered)
                                Tab.LIVE -> LiveScreen(lib, nav)
                                Tab.MOVIES -> MoviesScreen(lib, nav)
                                Tab.SERIES -> SeriesScreen(lib, nav)
                                Tab.SEARCH -> SearchScreen(lib, nav)
                            }
                        }
                    } }
                }
            }
        }
        if (play.item != null && !covered) MiniPlayer(play, Modifier.align(Alignment.BottomEnd).padding(20.dp))
    } }
    // Nicht mitten im Film fragen: Die Seite darunter bleibt zu, bis man zu ihr zurückkehrt.
    if (locked && !covered) PinSheet("Eltern-PIN", { locked = false; nav.stack.removeAll { it.behindPin } }) { locked = false }
    if (choosing) ProfileSheet(nav) { choosing = false }
}

/** Alles Wichtige steht links. In schmalen Fenstern bleiben nur die Symbole. */
@Composable
private fun SideBar(selected: Tab?, profile: Profile, settings: Boolean, onProfile: () -> Unit, onSettings: () -> Unit, onSelect: (Tab) -> Unit) {
    val wide = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.width.toDp() } >= 1000.dp
    val shape = RoundedCornerShape(28.dp)
    val drop = rememberDrop(selected?.let { it.ordinal.toFloat() to it.ordinal + 1f })
    Column(
        Modifier.fillMaxHeight().padding(12.dp).width(if (wide) 208.dp else 64.dp).pane(shape).padding(8.dp),
        horizontalAlignment = if (wide) Alignment.Start else Alignment.CenterHorizontally,
    ) {
        Row(Modifier.padding(if (wide) PaddingValues(12.dp, 12.dp) else PaddingValues(vertical = 12.dp)), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            BrandMark(Modifier.size(30.dp))
            if (wide) Text("MeinPlayer", style = MaterialTheme.typography.titleLarge)
        }
        Spacer(Modifier.height(12.dp))
        Column(Modifier.dropBeside(drop, Tab.entries.size).selectableGroup()) {
            Tab.entries.forEach { t -> SideItem(t.label, t.icon, t == selected, wide) { onSelect(t) } }
        }
        Spacer(Modifier.weight(1f))
        if (!profile.child) SideItem("Einstellungen", R.drawable.ic_settings, settings, wide, onSettings)
        Hint(if (wide) "Profil wechseln" else "${profile.name} · Profil wechseln", Modifier) {
            Row(
                Modifier.then(if (wide) Modifier.fillMaxWidth() else Modifier).clip(CircleShape).clickable(onClickLabel = "Profil wechseln", onClick = onProfile).semantics { contentDescription = "Profil wechseln" }.padding(6.dp),
                Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
            ) {
                Avatar(profile, 36.dp)
                if (wide) Text(profile.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun SideItem(label: String, icon: Int, on: Boolean, wide: Boolean, onClick: () -> Unit) {
    val color by animateColorAsState(Color.White.copy(alpha = if (on) 1f else 0.78f), label = "Farbe")
    val row = @Composable {
        Row(
            Modifier.then(if (wide) Modifier.fillMaxWidth() else Modifier.width(48.dp)).height(48.dp).clip(CircleShape).selectable(on, role = Role.Tab, onClick = onClick).semantics { contentDescription = label }.padding(horizontal = 12.dp),
            Arrangement.spacedBy(14.dp), Alignment.CenterVertically,
        ) {
            AppIcon(icon, null, Modifier.size(24.dp), color)
            if (wide) Text(label, Modifier.clearAndSetSemantics { }, color = color, style = MaterialTheme.typography.titleMedium, maxLines = 1)
        }
    }
    if (wide) row() else Hint(label, Modifier, row)
}

/** Der Tropfen hinter dem gewählten Eintrag. Seine Kanten sind Vielfache der Zeilenhöhe. */
private fun Modifier.dropBeside(drop: Drop, count: Int) = drawWithCache { val edge = brightLight(); onDrawBehind {
    val row = size.height / count
    val top = drop.start.value * row
    val height = (drop.end.value - drop.start.value) * row
    if (height <= 0f || drop.alpha.value == 0f) return@onDrawBehind
    val round = CornerRadius(row / 2)
    val line = 1.dp.toPx()
    drawRoundRect(Color.White.copy(alpha = 0.15f), Offset(0f, top), Size(size.width, height), round, alpha = drop.alpha.value)
    drawRoundRect(edge, Offset(line / 2, top + line / 2), Size(size.width - line, height - line), round, drop.alpha.value, Stroke(line))
} }

private fun title(screen: Screen?, tab: Tab) = when (screen) {
    null -> tab.label
    Screen.Settings -> "Einstellungen"
    is Screen.Categories -> "Kategorien"
    is Screen.Guide -> "Programm"
    Screen.Family -> "Familie"
    Screen.Devices -> "Geräte abgleichen"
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
    LaunchedEffect(mood) { nav.glow = mood.takeIf { name != null } }
    val gone = @Composable { Message(R.drawable.ic_error, "Nicht mehr verfügbar", "Der Anbieter hat diesen Inhalt entfernt.") }
    when (screen) {
        is Screen.MovieDetail -> library.movieById[screen.id]?.let { MovieDetailScreen(it) } ?: gone()
        is Screen.SeriesDetail -> library.seriesById[screen.id]?.let { SeriesDetailScreen(it) } ?: gone()
        is Screen.Guide -> library.channelByKey[screen.channelKey]?.let { GuideScreen(it, library.channels) } ?: gone()
        else -> Unit
    }
}

@Composable
private fun EmptyLibrary(load: LoadState, ready: Boolean, nav: NavViewModel) {
    val graph = appGraph()
    Box(Modifier.fillMaxSize(), Alignment.Center) {
        when {
            load.loading || load.error == null && !ready -> Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
                CircularProgressIndicator()
                Text(load.step ?: "Inhalte werden vorbereitet …", style = MaterialTheme.typography.titleMedium)
                if (load.loading) Text("Beim ersten Mal kann das eine Minute dauern.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            load.error != null -> Message(R.drawable.ic_error, "Laden hat nicht geklappt", load.error, action = "Nochmal versuchen") { graph.repository.refresh() }
            else -> Message(
                R.drawable.ic_filter, "Keine deutschen Inhalte erkannt",
                "Dein Anbieter benennt sie vielleicht ungewöhnlich. Schalte die passenden Kategorien selbst frei.", action = "Kategorien öffnen",
            ) { nav.open(Screen.Categories(ContentType.LIVE)) }
        }
    }
}

@Composable
private fun Banner(text: String, onRetry: () -> Unit) = Row(
    Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainerHigh).padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically,
) {
    Text(text, Modifier.weight(1f).padding(vertical = 8.dp), style = MaterialTheme.typography.bodyMedium)
    TextButton(onRetry) { Text("Erneut") }
}

/** Beim Stöbern läuft das Bild klein in der Ecke weiter. */
@Composable
private fun MiniPlayer(play: PlayState, modifier: Modifier) {
    val controller = appGraph().player
    val item = play.item ?: return
    val shape = RoundedCornerShape(20.dp)
    Column(modifier.width(320.dp).clip(shape).background(Color(0xFF141B28)).rim(shape).clickable(onClickLabel = "Player öffnen") { controller.expanded.value = true }) {
        Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).background(Color.Black), Alignment.Center) {
            VideoImage(controller.picture, Modifier.fillMaxSize())
            if (play.status == Status.LOADING) CircularProgressIndicator(Modifier.size(32.dp), strokeWidth = 2.dp)
            if (play.status == Status.ERROR) Text(play.error.orEmpty(), Modifier.padding(16.dp), style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center)
        }
        if (play.durationMs > 0 && !item.isLive) Bar((play.positionMs.toFloat() / play.durationMs).coerceIn(0f, 1f), Modifier.height(3.dp), Color.Transparent)
        Row(Modifier.padding(start = 14.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(item.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                item.subtitle?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis) }
            }
            val playing = play.status == Status.PLAYING || play.status == Status.LOADING
            ActionIcon(if (playing) R.drawable.ic_pause else R.drawable.ic_play, if (playing) "Pause" else "Abspielen") { controller.togglePlay() }
            ActionIcon(R.drawable.ic_close, "Beenden") { controller.stop() }
        }
    }
}
