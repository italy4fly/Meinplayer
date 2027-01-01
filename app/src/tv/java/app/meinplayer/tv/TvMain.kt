package app.meinplayer.tv

import androidx.compose.ui.graphics.compositeOver
import app.meinplayer.ui.painted
import app.meinplayer.ui.accentText
import app.meinplayer.ui.LocalChild
import androidx.compose.ui.graphics.drawscope.Stroke
import app.meinplayer.ui.brightLight
import app.meinplayer.ui.ground
import app.meinplayer.ui.ForChild
import app.meinplayer.ui.LocalCovered
import app.meinplayer.ui.calm
import app.meinplayer.ui.rememberDrop
import app.meinplayer.ui.Drop
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.draw.drawBehind
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import app.meinplayer.Graph
import app.meinplayer.Playroom
import app.meinplayer.R
import app.meinplayer.core.ContentType
import app.meinplayer.data.Library
import app.meinplayer.data.LoadState
import app.meinplayer.data.SessionState
import app.meinplayer.graph
import app.meinplayer.playback.Playable
import app.meinplayer.ui.AppIcon
import app.meinplayer.ui.Avatar
import app.meinplayer.ui.BrandMark
import app.meinplayer.ui.NavViewModel
import app.meinplayer.ui.Play
import app.meinplayer.ui.PoweredBy
import app.meinplayer.ui.Screen
import app.meinplayer.ui.finds
import app.meinplayer.ui.STILL_TEXT
import app.meinplayer.ui.STILL_TITLE
import app.meinplayer.ui.Tab
import app.meinplayer.ui.expiryText
import app.meinplayer.ui.rememberExpiry
import app.meinplayer.ui.rememberPart
import kotlinx.coroutines.launch

val RailWidth = 84.dp
/** So weit links beginnt der Inhalt: Auch der leuchtende Rahmen der ersten Karte bleibt neben der Leiste frei. */
val ContentStart = RailWidth + 22.dp

/** Überlebt, was auf dem Bildschirm kommt und geht. */
class TvHub : ViewModel() {
    private val pages = HashMap<String, Spots>()
    fun spots(page: String) = pages.getOrPut(page) { Spots() }

    /** "Wer schaut?" füllt gerade den Bildschirm. */
    var choosing by mutableStateOf(false)
    /** Nach dem Einschalten zählt noch kein Profil als gewählt: Erst fragen, dann zeigen. */
    var fresh by mutableStateOf(true)

    /** Was noch lief, endet hier: Sonst schaltete ein Kind am Morgen das Programm der Eltern ein, ganz ohne Frage und PIN. */
    fun askAgain(graph: Graph) { if (graph.user.family.value.profiles.size > 1) { graph.player.stop(); graph.others.forget(); fresh = true; choosing = true } }
    fun forget() = pages.clear()
}

@Composable
fun TvRoot(hub: TvHub = viewModel()) {
    val graph = LocalContext.current.graph
    val session by graph.repository.session.collectAsStateWithLifecycle()
    // Ohne die laufende Stelle: Sonst entstünde alles über dem Bild zweimal je Sekunde neu.
    val play by graph.player.state.rememberPart { it.calm() }
    val expanded by graph.player.expanded.collectAsStateWithLifecycle()
    // Ohne eigenen Grund: Das Fenster hat schon einen, und darüber malt jede Seite ihren. Ein Anstrich weniger in jedem Bild.
    Box(Modifier.fillMaxSize()) { CompositionLocalProvider(androidx.compose.material3.LocalContentColor provides MaterialTheme.colorScheme.onBackground) {
        when (session) {
            SessionState.Starting -> Box(Modifier.fillMaxSize().ground(), Alignment.Center) { PoweredBy(Modifier.height(80.dp)) }
            SessionState.LoggedOut -> Box(Modifier.fillMaxSize().ground()) { TvLogin() }
            is SessionState.LoggedIn -> {
                remember { if (hub.fresh) { if (graph.user.family.value.profiles.size > 1) hub.choosing = true else hub.fresh = false }; true }
                val covered = expanded && play.item != null
                // Im Bereich der Kinder bleibt alles warm.
                ForChild(graph.user.family.collectAsStateWithLifecycle().value.active.child) {
                    TvMain(covered, hub)
                    if (covered) TvPlayer(play)
                    TvStill()
                    if (play.item == null && !hub.choosing) TvHanded()
                }
            }
        }
    } }
}

@Composable
private fun TvStill() {
    val player = LocalContext.current.graph.player
    val asking by player.still.asking.collectAsStateWithLifecycle()
    if (asking) TvDialog("weiter", { player.still.touch() }) {
        Text(STILL_TITLE, style = MaterialTheme.typography.titleLarge)
        Text(STILL_TEXT, Modifier.padding(top = 8.dp, bottom = 20.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            TvButton("Weiterschauen", "weiter") { player.still.touch() }
            TvButton("Beenden", "ende") { player.still.touch(); player.stop() }
        }
    }
}

/** Jemand hat auf einem anderen Gerät übernommen. Der Fokus steht auf dem Knopf, der nichts ändert: Ein Tastendruck im ersten Schreck soll niemandem das Bild wegnehmen. */
@Composable
private fun TvHanded() {
    val others = LocalContext.current.graph.others
    val handed by others.handed.collectAsStateWithLifecycle()
    val taking by others.taking.collectAsStateWithLifecycle()
    val h = handed ?: return
    TvDialog("gut", { others.dismiss() }, 560.dp) {
        Text("Auf ${h.place} geht es weiter", style = MaterialTheme.typography.titleLarge)
        Text(if (h.item == null) "Hier ist darum Pause." else if (h.item.isLive || h.item is Playable.CatchUp) "Hier ist darum Pause. Du kannst jederzeit zurückwechseln." else "Hier ist darum Pause. Deine Stelle ist gemerkt.", Modifier.padding(top = 8.dp, bottom = 20.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            TvButton("In Ordnung", "gut") { others.dismiss() }
            if (h.item != null) TvButton(if (taking != null) "Einen Moment …" else "Hier weiterschauen", "zurueck", icon = R.drawable.ic_play) { others.back() }
        }
    }
}

@Composable
private fun TvMain(covered: Boolean, hub: TvHub, nav: NavViewModel = viewModel()) {
    val graph = LocalContext.current.graph
    val library by graph.repository.library.collectAsStateWithLifecycle()
    val load by graph.repository.load.collectAsStateWithLifecycle()
    val catalog by graph.repository.catalog.collectAsStateWithLifecycle()
    val family by graph.user.family.collectAsStateWithLifecycle()
    val profile = family.active
    val pages = rememberSaveableStateHolder()

    if (hub.choosing) { Box(Modifier.fillMaxSize().ground()) { TvProfiles(nav, hub) }; return }

    // Hinter der Tür für Eltern hat ein Kind nichts verloren, egal wie es dorthin geriete.
    val playroom = graph.playroom?.takeIf { profile.child && it.shows(profile.id) }
    val screen = nav.stack.lastOrNull()?.takeIf { !(it.parental && profile.child) && (it != Play || playroom != null) }
    val playing = screen == Play
    // Ein Titel, den man neu öffnet, beginnt bei „Abspielen“; nur der Weg zurück führt an die alte Stelle.
    // Beim Koppeln bekommt das Profil eine neue Kennung; das Fenster dazu soll dabei stehen bleiben.
    val page = if (screen == Screen.Devices) "geraete" else "${profile.id}/${screen?.let { if (it.title) "$it#${nav.visit(it)}" else "$it" } ?: nav.tab.name}"
    val spots = hub.spots(page)
    val rail = remember { Spots() }
    /** Links wird gerade gehalten: Wer an den Anfang einer Reihe zurückfährt, will nicht ins Menü. */
    val holding = remember { booleanArrayOf(false) }
    val here = if (playing) "spielen" else if (Screen.Settings in nav.stack) "einstellungen" else nav.tab.name
    var inside by remember { mutableStateOf(false) }
    var onRail by remember { mutableStateOf(false) }
    val now by rememberUpdatedState(here)
    val view = LocalView.current

    // Nach jedem Seitenwechsel und nach dem Player steht der Fokus wieder dort, wo man war.
    val ready = library?.takeIf { it.profileId == profile.id }.let { it?.isEmpty == false || !load.loading && (load.error != null || it != null) }
    LaunchedEffect(page, covered, ready) { if (!covered) { launch { spots.tend({ onRail }) { inside } }; launch { spots.watch { inside || onRail } }; launch { spots.guard(view) { "drin=$inside Leiste=$onRail" } } } }

    // Das Verzeichnis aller Sendungen braucht gut zehn Megabyte. Ausserhalb der Suche hat die Box dafür Besseres zu tun.
    LaunchedEffect(nav.tab) { if (nav.tab != Tab.SEARCH) { graph.repository.programSearch.forget(); graph.finder?.forget() } }

    /** Freigaben, die aus dem Kinderprofil heraus geöffnet wurden: Wer sie verlässt, ist wieder das Kind. */
    val visiting = (nav.stack.lastOrNull() as? Screen.Access)?.fromChild == true
    /** Steht hier eine Auswahl, die noch nicht freigegeben ist? Dann fragt die Seite zuerst. */
    fun away(then: () -> Unit) { if (nav.guard?.invoke() != true) then() }
    val into = { spots.go(spots.last) || spots.go(spots.entry) || spots.goAnywhere() }

    val activity = LocalActivity.current as? TvActivity
    DisposableEffect(activity, covered) {
        activity?.onLost = { !covered && !inside && !onRail && rail.go(now) }
        onDispose { activity?.onLost = { false } }
    }

    BackHandler(!covered && !(onRail && nav.stack.isEmpty() && nav.tab == Tab.HOME)) {
        when {
            // „Spielen“ ist ein Reiter wie die anderen: Zurück führt zuerst in die Leiste.
            nav.stack.isNotEmpty() && !playing -> away { nav.leave(graph) }
            !onRail && rail.go(here) -> Unit
            else -> nav.select(Tab.HOME)
        }
    }

    Box(
        Modifier.fillMaxSize().drawWithContent { if (!covered) drawContent() }.ground()
            .onPreviewKeyEvent { if (it.type == KeyEventType.KeyDown) holding[0] = it.key == Key.DirectionLeft && it.nativeKeyEvent.repeatCount > 0; false },
    ) {
        CompositionLocalProvider(LocalSpots provides spots, LocalCovered provides covered) {
            Box(
                Modifier.fillMaxSize().onFocusChanged { inside = it.hasFocus }
                    .focusProperties {
                        // Hinter dem laufenden Bild hat der Fokus nichts verloren.
                        onEnter = { if (covered) cancelFocusChange() else if (requestedFocusDirection == FocusDirection.Right) spots.go(spots.last) }
                    }.focusGroup(),
            ) {
                // Beim Profilwechsel kommt der Katalog einen Moment später: Nie den des Vorgängers zeigen.
                val lib = library?.takeIf { it.profileId == profile.id }
                pages.SaveableStateProvider(page) {
                    val fade = remember { Animatable(0f) }
                    LaunchedEffect(Unit) { fade.animateTo(1f, tween(200)) }
                    Box(Modifier.fillMaxSize().graphicsLayer { alpha = fade.value }) { Page(screen, lib, load, catalog?.isEmpty == false && profile.child, nav, hub, covered) }
                }
            }
        }
        Rail(
            rail, here, profile.child, playroom, covered, holding, onLeave = into, onFocus = { onRail = it }, onProfile = { away { if (visiting) nav.leave(graph); hub.choosing = true } },
            onSettings = { away { if (visiting) nav.leave(graph) else if (nav.stack.singleOrNull() == Screen.Settings) into() else { nav.select(nav.tab); nav.open(Screen.Settings) } } },
            onPlay = { away { if (playing) into() else { nav.select(Tab.HOME); nav.open(Play) } } },
        ) { t -> away { if (visiting) nav.leave(graph); if (nav.stack.isEmpty() && nav.tab == t) into() else nav.select(t) } }
        val expiry = rememberExpiry()
        if (expiry != null && !covered && !load.loading && nav.stack.isEmpty() && nav.tab == Tab.HOME) Text(
            expiryText(expiry.first, expiry.second), Modifier.align(Alignment.TopEnd).padding(end = EdgeX - 12.dp, top = EdgeY + 30.dp * LocalDensity.current.fontScale.coerceAtLeast(1f) + 10.dp).smoked(CircleShape).padding(14.dp, 6.dp),
            style = MaterialTheme.typography.labelLarge,
        )
        if (load.loading && library?.isEmpty == false) Row(Modifier.align(Alignment.BottomEnd).padding(end = EdgeX, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp)
            Text(load.step.orEmpty(), Modifier.padding(start = 8.dp), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun Page(screen: Screen?, lib: Library?, load: LoadState, nothingForKids: Boolean, nav: NavViewModel, hub: TvHub, covered: Boolean) {
    val graph = LocalContext.current.graph
    val gone = @Composable { TvMessage(R.drawable.ic_error, "Nicht mehr verfügbar", "Der Anbieter hat diesen Inhalt entfernt.", "Zurück") { nav.back() } }
    when {
        screen == Play -> graph.playroom?.Page()
        screen == Screen.Settings -> TvSettings(nav)
        screen is Screen.Categories -> TvCategories(screen.type)
        screen == Screen.Family -> TvFamily(nav)
        screen == Screen.Devices -> TvDevices()
        screen is Screen.EditProfile -> TvEditProfile(screen.id, nav)
        screen is Screen.Access -> TvAccess(screen.id) { nav.leave(graph) }
        lib != null && lib.isEmpty && nothingForKids -> TvKidsEmpty(nav, hub)
        lib == null || lib.isEmpty -> Empty(load, lib != null, nav)
        screen is Screen.MovieDetail -> lib.movieById[screen.id]?.let { TvMovie(it, lib, nav) } ?: gone()
        screen is Screen.SeriesDetail -> lib.seriesById[screen.id]?.let { TvSeries(it, lib, nav) } ?: gone()
        screen is Screen.Person -> TvPerson(screen.name, lib, nav)
        screen is Screen.Guide -> lib.channelByKey[screen.channelKey]?.let { TvGuide(it, lib, screen.at) } ?: gone()
        else -> when (nav.tab) {
            Tab.HOME -> TvHome(lib, nav, covered)
            Tab.LIVE -> TvLive(lib, nav, covered)
            Tab.MOVIES -> TvMovies(lib, nav)
            Tab.SERIES -> TvSeriesList(lib, nav)
            Tab.SEARCH -> if (graph.finds != null) TvFind(lib, nav) else TvSearch(lib, nav)
        }
    }
}

@Composable
private fun Empty(load: LoadState, ready: Boolean, nav: NavViewModel) {
    val graph = LocalContext.current.graph
    when {
        load.loading || load.error == null && !ready -> Column(Modifier.fillMaxSize(), Arrangement.spacedBy(16.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) {
            CircularProgressIndicator()
            Text(load.step ?: "Inhalte werden vorbereitet …", Modifier.announced(), style = MaterialTheme.typography.titleLarge)
            if (load.loading) Text("Beim ersten Mal kann das eine Minute dauern.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        load.error != null -> TvMessage(R.drawable.ic_error, "Laden hat nicht geklappt", load.error, "Nochmal versuchen") { graph.repository.refresh() }
        else -> TvMessage(
            R.drawable.ic_filter, "Keine deutschen Inhalte erkannt", "Dein Anbieter benennt sie vielleicht ungewöhnlich. Schalte die passenden Kategorien selbst frei.", "Kategorien öffnen",
        ) { nav.open(Screen.Categories(ContentType.LIVE)) }
    }
}

/** Die Leiste links: schmal, solange man schaut; mit Namen, sobald man hineingeht. */
@Composable
private fun Rail(spots: Spots, here: String, child: Boolean, playroom: Playroom?, covered: Boolean, holding: BooleanArray, onLeave: () -> Boolean, onFocus: (Boolean) -> Unit, onProfile: () -> Unit, onSettings: () -> Unit, onPlay: () -> Unit, onSelect: (Tab) -> Unit) {
    val profile = LocalContext.current.graph.user.family.collectAsStateWithLifecycle().value.active
    var open by remember { mutableStateOf(false) }
    val width by animateDpAsState(if (open) 230.dp else RailWidth, tween(180), label = "Leiste")
    val shade by animateFloatAsState(if (open) 1f else 0f, tween(180), label = "Schatten")
    val base = MaterialTheme.colorScheme.background
    // Bis über die Namen hinaus deckend: Ein Filmtitel, der darunter durchscheint, stört beim Lesen.
    val dark = if (child) Color(0xFF0F0B07) else Color(0xFF070A10)
    val places = remember { mutableStateMapOf<String, Pair<Float, Float>>() }
    var focus by remember { mutableStateOf<String?>(null) }
    val drop = rememberDrop(focus?.takeIf { open }?.let(places::get), quick = 2_600f, slow = 900f)
    val item = remember { RailPlaces({ id, at -> places[id] = at }, { id, on -> if (on) focus = id else if (focus == id) focus = null }) }
    CompositionLocalProvider(LocalSpots provides spots, LocalRail provides item) {
        // Die Reihen ziehen hier unten durch; ohne Grund wären die Symbole auf den Plakaten nicht zu erkennen.
        Box(Modifier.fillMaxHeight().width(RailWidth).background(Brush.horizontalGradient(0f to base.copy(alpha = 0.92f), 0.62f to base.copy(alpha = 0.84f), 1f to base.copy(alpha = 0f))))
        Box(Modifier.fillMaxHeight().width(460.dp).graphicsLayer { alpha = shade }.background(Brush.horizontalGradient(0f to dark, 0.52f to dark, 1f to dark.copy(alpha = 0f))))
        Column(
            Modifier.fillMaxHeight().width(width).onFocusChanged { open = it.hasFocus; onFocus(it.hasFocus) }
                .focusProperties { 
                    // Nur nach links geht es hierher. Sonst klappte die Leiste auf, wenn man am Ende einer Liste weiterdrückt
                    // oder Android den Fokus nach einem Seitenwechsel von sich aus auf das Erstbeste setzt, und läge dann über den Filmen.
                    onEnter = { if (covered || requestedFocusDirection != FocusDirection.Enter && requestedFocusDirection != FocusDirection.Left || requestedFocusDirection == FocusDirection.Left && holding[0]) cancelFocusChange() else if (requestedFocusDirection == FocusDirection.Left) spots.go(here) }
                 }
                // Ausgeklappt verdeckt die Leiste den Anfang der Reihen. Nach rechts geht es deshalb ausdrücklich dorthin, wo man herkam.
                .onKeyEvent { it.type == KeyEventType.KeyDown && it.key == Key.DirectionRight && onLeave() }.focusGroup()
                .padding(start = 16.dp, top = EdgeY, bottom = EdgeY, end = 8.dp).capsule(places, if (playroom != null) "spielen" else Tab.entries.last().name, here).dropDown(drop),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            RailItem("profil", profile.name, false, open, onProfile) { Avatar(profile, 32.dp) }
            Spacer(Modifier.weight(1f))
            Tab.entries.forEach { t -> RailItem(t.name, t.label, here == t.name, open, { onSelect(t) }) { AppIcon(t.icon, null, Modifier.size(24.dp)) } }
            if (playroom != null) RailItem("spielen", Playroom.LABEL, here == "spielen", open, onPlay) { AppIcon(playroom.icon, null, Modifier.size(24.dp)) }
            Spacer(Modifier.weight(1f))
            if (!child) RailItem("einstellungen", "Einstellungen", here == "einstellungen", open, onSettings) { AppIcon(R.drawable.ic_settings, null, Modifier.size(24.dp)) }
            else BrandMark(Modifier.padding(start = 12.dp).size(28.dp))
        }
    }
}

/** Die Auswahl liegt nicht am Eintrag, sondern gleitet als Tropfen von einem zum andern. */
private class RailPlaces(val at: (String, Pair<Float, Float>) -> Unit, val focus: (String, Boolean) -> Unit)
private val LocalRail = staticCompositionLocalOf { RailPlaces({ _, _ -> }, { _, _ -> }) }

/** Die Kapsel aus Glas um die Reiter, fast deckend: Ein weisses Plakat oder halbe Wörter, die darunter durchziehen, stören die Zeichen nicht. Darin liegt eine hellere unter dem, wo man gerade ist. */
private fun Modifier.capsule(places: Map<String, Pair<Float, Float>>, last: String, here: String) = painted(Triple(places, last, here)) { (places, last, here) ->
    val from = places[Tab.entries.first().name]?.first; val to = places[last]?.second
    if (from == null || to == null) return@painted onDrawBehind { }
    val out = 3.dp.toPx(); val line = 1.dp.toPx(); val at = Offset(-out, from - out); val area = Size(size.width + 2 * out, to - from + 2 * out); val round = CornerRadius(27.dp.toPx())
    val glass = Color(0xFFA9C1DC); val base = Color(0xF2161920); val pen = Stroke(line)
    val fill = Brush.verticalGradient(listOf(glass.copy(alpha = 0.18f).compositeOver(base), glass.copy(alpha = 0.09f).compositeOver(base)), at.y, at.y + area.height)
    val edge = brightLight(); val spot = places[here]; val inner = CornerRadius(24.dp.toPx())
    onDrawBehind {
        drawRoundRect(fill, at, area, round); drawRoundRect(edge, at, area, round, style = pen)
        if (spot != null) { val (top, end) = spot; val size = Size(size.width, end - top); drawRoundRect(Color.White.copy(alpha = 0.20f), Offset(0f, top), size, inner); drawRoundRect(Color.White.copy(alpha = 0.26f), Offset(0f, top), size, inner, style = pen) }
    }
}

private fun Modifier.dropDown(drop: Drop) = drawBehind {
    val height = drop.end.value - drop.start.value
    if (height > 0f && drop.alpha.value > 0f) drawRoundRect(Here, Offset(0f, drop.start.value), Size(size.width, height), CornerRadius(24.dp.toPx()), alpha = drop.alpha.value)
}

@Composable
private fun RailItem(id: String, label: String, active: Boolean, open: Boolean, onClick: () -> Unit, icon: @Composable () -> Unit) {
    val source = remember { MutableInteractionSource() }
    val focused by source.collectIsFocusedAsState()
    val rail = LocalRail.current
    val color = if (focused) OnHere else if (active) Color.White else Color.White.copy(alpha = 0.76f)
    Row(
        Modifier.fillMaxWidth().onPlaced { it.positionInParent().y.let { y -> rail.at(id, y to y + it.size.height) } }.onFocusChanged { rail.focus(id, it.isFocused) }.spot(id).clip(CircleShape).press(source, onClick = onClick).height(48.dp).padding(horizontal = 10.dp).semantics(true) { contentDescription = label },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(32.dp), Alignment.Center) { CompositionLocalProvider(androidx.compose.material3.LocalContentColor provides if (active && !focused && LocalChild.current) accentText else color) { icon() } }
        if (open) Text(label, Modifier.padding(start = 14.dp), color = color, style = MaterialTheme.typography.titleMedium, maxLines = 1, softWrap = false)
    }
}
