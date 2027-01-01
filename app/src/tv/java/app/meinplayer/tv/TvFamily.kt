package app.meinplayer.tv

import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.draw.drawBehind
import app.meinplayer.ui.Deep
import app.meinplayer.ui.GlassSwitch
import app.meinplayer.ui.rim
import app.meinplayer.ui.pane
import app.meinplayer.ui.announcing
import app.meinplayer.ui.lost
import app.meinplayer.ui.next
import app.meinplayer.ui.current
import app.meinplayer.ui.profileColor
import app.meinplayer.ui.surprise
import app.meinplayer.ui.Face
import app.meinplayer.ui.Part
import app.meinplayer.data.Look
import app.meinplayer.core.KidsAccess
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.utf16CodePoint
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import app.meinplayer.ui.fitting
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.meinplayer.R
import app.meinplayer.core.ContentType
import app.meinplayer.core.KidsPolicy
import app.meinplayer.data.Family
import app.meinplayer.data.Profile
import app.meinplayer.graph
import app.meinplayer.ui.AccessEntry
import app.meinplayer.ui.AppIcon
import app.meinplayer.ui.Avatar
import app.meinplayer.ui.NavViewModel
import app.meinplayer.ui.PinEntry
import app.meinplayer.ui.PinStep
import app.meinplayer.ui.PoweredBy
import app.meinplayer.ui.Screen
import app.meinplayer.ui.entries
import app.meinplayer.ui.profileColors
import app.meinplayer.ui.rememberPinEntry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Fragt nur dann nach der PIN, wenn es nötig ist, und macht danach weiter. */
@Composable
fun rememberTvGate(): (() -> Unit) -> Unit {
    val pin = LocalContext.current.graph.pin
    var pending by remember { mutableStateOf<(() -> Unit)?>(null) }
    pending?.let { action -> TvPin("Eltern-PIN", { pending = null }) { pending = null; action() } }
    return { action -> if (pin.managing) action() else pending = action }
}

/** Vier Ziffern: mit dem Steuerkreuz oder den Zifferntasten der Fernbedienung. */
@Composable
fun TvPin(title: String, onClose: () -> Unit, change: Boolean = false, onDone: () -> Unit) {
    val entry = rememberPinEntry(onDone, change) { }
    var typing by remember { mutableStateOf(false) }
    if (typing) {
        TvTextDialog("Passwort des TV-Zugangs", "", { typing = false }, secret = true, done = "Weiter") { typing = false; entry.password(it) }
        return
    }
    TvDialog(if (entry.step == PinStep.PASSWORD) "passwort" else "5", onClose, 380.dp) {
        Column(
            Modifier.fillMaxWidth().onPreviewKeyEvent { e ->
                val c = e.utf16CodePoint
                if (e.key == Key.Backspace) { if (e.type == KeyEventType.KeyDown) entry.erase(); true }
                else if (c in '0'.code..'9'.code) { if (e.type == KeyEventType.KeyDown) entry.press(c.toChar()); true } else false
            },
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(if (LocalDensity.current.fontScale > 1.15f) 4.dp else 8.dp),
        ) {
            Text(entry.heading(title), style = MaterialTheme.typography.headlineSmall)
            Text(entry.hint, Modifier.announcing(entry), textAlign = TextAlign.Center, minLines = 2, color = if (entry.alarm) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
            if (entry.step == PinStep.PASSWORD) {
                if (entry.busy) CircularProgressIndicator()
                TvButton("Passwort eintippen", "passwort", Modifier.padding(top = 8.dp)) { typing = true }
                return@Column
            }
            Row(Modifier.height(26.dp).semantics { contentDescription = "${entry.digits.length} von 4 Ziffern eingegeben" }, Arrangement.spacedBy(18.dp), Alignment.CenterVertically) {
                if (entry.busy) CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
                else repeat(4) { i -> Box(Modifier.size(15.dp).then(if (i < entry.digits.length) Modifier.background(MaterialTheme.colorScheme.primary, CircleShape) else Modifier.border(2.dp, Color.White.copy(alpha = 0.6f), CircleShape))) }
            }
            listOf("123", "456", "789", " 0<").forEach { line ->
                Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    line.forEach { c ->
                        if (c == ' ') Spacer(Modifier.size(56.dp)) else {
                            val source = remember { MutableInteractionSource() }
                            val focused by source.collectIsFocusedAsState()
                            // Bleibt auch während des Prüfens anwählbar, sonst verlöre der Fokus seinen Platz.
                            Box(
                                Modifier.size(56.dp).graphicsLayer { alpha = if (entry.enabled) 1f else 0.4f }.halo(focused, tight = true).spot(c.toString()).clip(CircleShape).then(if (focused) Modifier.background(Here) else Modifier.knob()).rim(CircleShape)
                                    .press(source) { if (c == '<') entry.erase() else entry.press(c) }.semantics { contentDescription = if (c == '<') "Ziffer löschen" else c.toString() }, Alignment.Center,
                            ) {
                                val color = if (focused) OnHere else Color.White
                                if (c == '<') AppIcon(R.drawable.ic_backspace, null, Modifier.size(24.dp), color) else Text(c.toString(), style = MaterialTheme.typography.titleLarge, color = color)
                            }
                        }
                    }
                }
            }
            if (entry.step == PinStep.ENTER) TvButton("PIN vergessen?", "vergessen", Modifier.padding(top = 6.dp)) { entry.forgotten() }
        }
    }
}

// ---- Wer schaut? ----

@Composable
fun TvProfiles(nav: NavViewModel, hub: TvHub) {
    val graph = LocalContext.current.graph
    val activity = LocalActivity.current
    val family by graph.user.family.collectAsStateWithLifecycle()
    val active = family.active
    val spots = remember { Spots() }
    var asking by remember { mutableStateOf<Pair<String, () -> Unit>?>(null) }
    val gate = rememberTvGate()

    fun enter(p: Profile) {
        if (p.id != active.id) { nav.reset(); hub.forget(); graph.switchProfile(p.id) }
        hub.fresh = false
        hub.choosing = false
    }
    fun choose(p: Profile) {
        // Der Fernseher steht im Wohnzimmer: Ein Kind soll nicht einfach das Profil der Eltern öffnen können.
        // Aus einem Kinderprofil heraus immer, auch zum Geschwister. Nur beim Einschalten darf jedes Kind selbst in sein Profil.
        val locked = p.id != active.id && active.child && !(p.child && hub.fresh) || !p.child && hub.fresh && family.pin != null && family.lockAdults
        if (locked) asking = "Eltern-PIN für ${p.name}" to { enter(p) } else enter(p)
    }
    // Beim Einschalten führt Zurück aus der App hinaus, nicht an der Frage vorbei.
    BackHandler { if (hub.fresh) activity?.moveTaskToBack(true) else hub.choosing = false }

    CompositionLocalProvider(LocalSpots provides spots) {
        Entry("p/${active.id}")
        LaunchedEffect(Unit) { spots.tend { spots.last != null } }
        Column(Modifier.fillMaxSize().padding(EdgeX, EdgeY), horizontalAlignment = Alignment.CenterHorizontally) {
            Spacer(Modifier.weight(1f))
            Text("Wer schaut?", style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Bold)
            // Sechs Kacheln passen nur nebeneinander, wenn jede etwas schmaler ist.
            val tile = if (family.profiles.size >= Family.MAX_PROFILES) 124.dp else 132.dp
            Row(Modifier.padding(top = 36.dp).then(if (family.profiles.size > Family.MAX_PROFILES) Modifier.horizontalScroll(rememberScrollState()) else Modifier), Arrangement.spacedBy(20.dp)) {
                family.profiles.forEach { p -> Person("p/${p.id}", p.name, { Avatar(p, 104.dp) }, p.child, p.id == active.id && !hub.fresh, width = tile) { choose(p) } }
                if (!active.child && !hub.fresh && family.profiles.size < Family.MAX_PROFILES) Person("neu", "Hinzufügen", {
                    Box(Modifier.size(104.dp).background(Color.White.copy(alpha = 0.1f), CircleShape), Alignment.Center) { AppIcon(R.drawable.ic_add, null, Modifier.size(44.dp), Color.White) }
                }, add = true, width = tile) { gate { hub.choosing = false; nav.open(Screen.EditProfile(null)) } }
            }
            if (!active.child && !hub.fresh) TvButton(if (family.profiles.size > 1) "Familie verwalten" else "Mein Profil bearbeiten", "familie", Modifier.padding(top = 32.dp), R.drawable.ic_settings) {
                gate { hub.choosing = false; nav.open(if (family.profiles.size > 1) Screen.Family else Screen.EditProfile(active.id)) }
            }
            if (active.child && !hub.fresh) Text("Zum Wechseln braucht es die Eltern-PIN.", Modifier.padding(top = 28.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.weight(1f))
            PoweredBy()
        }
    }
    asking?.let { (title, action) -> TvPin(title, { asking = null }) { asking = null; action() } }
}

/** Kacheln aus Glas: Kinder leuchten warm, wer gerade schaut, trägt einen Haken, und was es noch nicht gibt, hat erst einen gestrichelten Rand. */
@Composable
private fun Person(id: String, name: String, picture: @Composable () -> Unit, warm: Boolean = false, here: Boolean = false, add: Boolean = false, width: androidx.compose.ui.unit.Dp = 132.dp, onClick: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    val focused by source.collectIsFocusedAsState()
    val glass = if (add) Modifier.drawBehind {
        val w = 1.5.dp.toPx(); val dash = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 5.dp.toPx()))
        drawRoundRect(Color.White.copy(alpha = 0.4f), Offset(w / 2, w / 2), Size(size.width - w, size.height - w), CornerRadius(24.dp.toPx()), Stroke(w, pathEffect = dash))
    } else Modifier.pane(Panel, warm)
    Box(Modifier.width(width).halo(focused, 24.dp).spot(id).press(source, onClick = onClick).then(glass)) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            picture()
            Text(name, Modifier.padding(top = 12.dp), style = MaterialTheme.typography.titleMedium, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (here) Box(Modifier.align(Alignment.TopEnd).padding(8.dp).size(24.dp).background(MaterialTheme.colorScheme.primary, CircleShape), Alignment.Center) { AppIcon(R.drawable.ic_check, null, Modifier.size(17.dp), Deep) }
    }
}

// ---- Familie verwalten ----

/** Seite mit Titel und einer Liste, wie sie Einstellungen, Familie und Freigaben gemeinsam haben. */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
internal fun Sheetlike(title: String, content: @Composable () -> Unit) = Column(Modifier.fillMaxHeight().padding(start = ContentStart, top = EdgeY).width(600.dp)) {
    Text(title, Modifier.padding(start = 16.dp, bottom = 12.dp), style = MaterialTheme.typography.headlineMedium)
    // Die Liste rollt auf einer Fläche aus Glas. Sie wird nur einmal gemalt, gleich wie lang die Liste ist.
    Box(Modifier.weight(1f).fillMaxWidth().padding(bottom = 16.dp).pane(Panel).padding(horizontal = 8.dp)) { Column(Modifier.padding(vertical = 12.dp)) { CompositionLocalProvider(LocalBringIntoViewSpec provides Inset) { content() } } }
}

@Composable
fun TvFamily(nav: NavViewModel) {
    val graph = LocalContext.current.graph
    val family by graph.user.family.collectAsStateWithLifecycle()
    var changePin by remember { mutableStateOf(false) }
    ParentsOnly(nav) {
        Entry("f/${family.active.id}")
        Sheetlike("Familie") {
            val scroll = rememberScrollState(); Column(Modifier.fading(scroll).verticalScroll(scroll).padding(bottom = Fade)) {
                family.profiles.forEach { p ->
                    TvLine("f/${p.id}", onClick = { nav.open(Screen.EditProfile(p.id)) }) {
                        Avatar(p, 44.dp)
                        Column(Modifier.weight(1f).padding(start = 16.dp)) {
                            Text(p.name, style = MaterialTheme.typography.titleMedium)
                            Text(if (p.child) "Kind" else "Erwachsen", style = MaterialTheme.typography.bodyMedium, color = dim())
                        }
                        AppIcon(R.drawable.ic_chevron, null)
                    }
                }
                if (family.profiles.size < Family.MAX_PROFILES) TvEntry("neu", "Profil hinzufügen", icon = R.drawable.ic_add) { nav.open(Screen.EditProfile(null)) }
                if (family.pin != null) {
                    TvToggle("sperre", "PIN vor Erwachsenen-Profilen", "Beim Einschalten kommt ein Kind so nur in sein eigenes Profil", family.lockAdults) { graph.user.bigScreen(lockAdults = it) }
                    TvEntry("pin", "Eltern-PIN ändern", icon = R.drawable.ic_lock) { changePin = true }
                }
                Text(if (family.link != null) "Diese Profile werden mit deinen anderen Geräten abgeglichen." else "Diese Profile gelten nur auf diesem Fernseher. Unter „Einstellungen“ kannst du sie mit anderen Geräten abgleichen.", Modifier.padding(16.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
    if (changePin) TvPin("", { changePin = false }, change = true) { changePin = false }
}

/** Kommt man nach einer Pause auf eine Elternseite zurück, fragt sie wieder nach der PIN. */
@Composable
private fun ParentsOnly(nav: NavViewModel, content: @Composable () -> Unit) {
    val graph = LocalContext.current.graph
    val owner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    val spots = LocalSpots.current
    var open by remember { mutableStateOf(true) }
    var reopened by remember { mutableStateOf(false) }
    // Beim Eintippen der PIN war die Seite weg; danach steht der Fokus wieder dort, wo er war.
    LaunchedEffect(open, reopened) { if (open && reopened) { spots.settle { spots.current != null }; reopened = false } }
    androidx.lifecycle.compose.LifecycleEventEffect(androidx.lifecycle.Lifecycle.Event.ON_START, owner) { if (!graph.pin.managing) open = false }
    if (open) content() else TvPin("Eltern-PIN", { val s = nav.stack.lastOrNull(); if (s is Screen.Access && s.fromChild) nav.leave(graph) else nav.stack.removeAll { it.behindPin } }) { reopened = true; open = true }
}

// ---- Profil anlegen oder ändern ----

@Composable
fun TvEditProfile(id: String?, nav: NavViewModel) {
    val graph = LocalContext.current.graph
    val family by graph.user.family.collectAsStateWithLifecycle()
    val existing = remember(id) { family.profiles.firstOrNull { it.id == id } }
    var name by remember(id) { mutableStateOf(existing?.name?.takeIf { it != Family.DEFAULT_NAME }.orEmpty()) }
    var color by remember(id) { mutableStateOf(existing?.color ?: (profileColors.indices.firstOrNull { c -> family.profiles.none { it.color == c } } ?: 0)) }
    var child by remember(id) { mutableStateOf(existing?.child) }
    var look by remember(id) { mutableStateOf(if (existing == null) surprise() else existing.look) }
    var styling by remember { mutableStateOf(false) }
    fun wear(l: Look?) { look = l; if (existing != null) graph.user.editProfile(existing.id) { it.copy(look = l) } }
    var typing by remember { mutableStateOf(false) }
    var createPin by remember { mutableStateOf(false) }
    var delete by remember { mutableStateOf(false) }

    fun save() {
        if (existing != null) {
            // Name, Farbe und Avatar sind schon beim Auswählen gespeichert.
            nav.back()
        } else {
            val created = graph.user.addProfile(name, color, child == true, look)
            nav.back()
            nav.open(if (child == true) Screen.Access(created) else Screen.Family)
        }
    }
    ParentsOnly(nav) {
        Entry("name")
        Row(Modifier.fillMaxSize().padding(end = EdgeX), Arrangement.spacedBy(40.dp)) {
            Sheetlike(if (existing == null) "Neues Profil" else "Profil") {
                val scroll = rememberScrollState(); Column(Modifier.fading(scroll).verticalScroll(scroll).padding(bottom = Fade), Arrangement.spacedBy(6.dp)) {
                    TvEntry("name", name.ifEmpty { "Name" }, if (name.isEmpty()) "OK zum Eintippen" else "Name ändern", icon = R.drawable.ic_person) { typing = true }
                    TvEntry("avatar", "Avatar gestalten", if (look == null) "Statt des Buchstabens" else "Figur, Frisur, Brille und mehr", icon = R.drawable.ic_favorite) { if (look == null) wear(surprise()); styling = true }
                    val group = remember { Group() }
                    group.entry = "farbe/$color"; group.last = "farbe/$color"
                    FocusArea(group) { area ->
                        Row(area.padding(horizontal = 10.dp, vertical = 6.dp), Arrangement.spacedBy(12.dp)) {
                            profileColors.forEachIndexed { i, c ->
                                val source = remember { MutableInteractionSource() }
                                val focused by source.collectIsFocusedAsState()
                                Box(
                                    Modifier.size(58.dp).spot("farbe/$i").press(source) { color = i; if (existing != null) graph.user.editProfile(existing.id) { p -> p.copy(color = i) } }.semantics { contentDescription = "Farbe ${i + 1}" }.padding(8.dp).halo(focused).background(c, CircleShape), Alignment.Center,
                                ) { if (color == i) AppIcon(R.drawable.ic_check, "Ausgewählt", Modifier.size(24.dp), OnHere) }
                            }
                        }
                    }
                    if (existing == null) {
                        TvEntry("gross", "Erwachsen", "Alles, mit eigenen Vorschlägen", icon = R.drawable.ic_person, selected = child == false, trailing = { if (child == false) AppIcon(R.drawable.ic_check, "Ausgewählt") }) { child = false }
                        TvEntry("klein", "Kind", "Nur, was du freigibst", icon = R.drawable.ic_star, selected = child == true, trailing = { if (child == true) AppIcon(R.drawable.ic_check, "Ausgewählt") }) { child = true }
                    }
                    if (existing?.child == true) TvEntry("freigaben", "Was darf ${name.ifEmpty { existing.name }} sehen?", icon = R.drawable.ic_star) { nav.open(Screen.Access(existing.id)) }
                    if (existing != null && existing.id != family.active.id) TvEntry("loeschen", "Profil löschen", icon = R.drawable.ic_close) { delete = true }
                    TvButton(if (existing == null) "Weiter" else "Fertig", "speichern", Modifier.padding(start = 12.dp, top = 10.dp), enabled = (name.isNotEmpty() || existing != null) && child != null) {
                        if (existing == null && child == true && !graph.pin.exists) createPin = true else save()
                    }
                }
            }
            Box(Modifier.weight(1f).fillMaxHeight(), Alignment.Center) { Avatar(Profile("", name.ifEmpty { Family.DEFAULT_NAME }, color, child == true, look = look), 170.dp) }
        }
    }
    if (styling) look?.let { l -> TvLook(l, color, { styling = false }, ::wear) }
    if (typing) TvTextDialog("Name", name, { typing = false }, max = 14) { name = it; typing = false; if (existing != null) graph.user.editProfile(existing.id) { p -> p.copy(name = it) } }
    if (createPin) TvPin("Eltern-PIN", { createPin = false }) { createPin = false; save() }
    if (delete && existing != null) TvConfirm("${name.ifEmpty { existing.name }} löschen?", lost(existing, family.link != null), "Löschen", { delete = false }) { nav.back(); graph.user.removeProfile(existing.id) }
}

/** OK blättert ein Merkmal weiter; das Gesicht darüber zeigt sofort, wie es aussieht. */
@Composable
private fun TvLook(look: Look, color: Int, onClose: () -> Unit, onChange: (Look?) -> Unit) = TvDialog("FIGURE", onClose, 720.dp) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(32.dp)) {
        Face(look, profileColor(color), Modifier.size(210.dp))
        Column(Modifier.weight(1f)) {
            Part.of(look).forEach { p -> TvEntry(p.name, p.label, p.current(look)) { onChange(p.next(look)) } }
            TvEntry("zufall", "Überrasch mich", icon = R.drawable.ic_refresh) { onChange(surprise()) }
            TvEntry("buchstabe", "Nur Buchstabe", icon = R.drawable.ic_person) { onClose(); onChange(null) }
            TvEntry("fertig", "Fertig", icon = R.drawable.ic_check, onClick = onClose)
        }
    }
}

// ---- Was darf ein Kind sehen? ----

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun TvAccess(id: String, onDone: () -> Unit) {
    val graph = LocalContext.current.graph
    val nav = androidx.lifecycle.viewmodel.compose.viewModel<NavViewModel>()
    val family by graph.user.family.collectAsStateWithLifecycle()
    val catalog = graph.repository.catalog.collectAsStateWithLifecycle().value
    val profile = family.profiles.firstOrNull { it.id == id && it.child }
    if (profile == null || catalog == null) return TvMessage(R.drawable.ic_schedule, "Inhalte werden noch geladen", "Schau gleich nochmal vorbei.", "Zurück") { onDone() }
    val first = remember { if (profile.access.confirmed) profile.access else KidsPolicy.suggestion(catalog, profile.access) }
    /** Immer frisch gelesen: Zwei Tasten in einem Moment sähen sonst beide den Stand vor der ersten. */
    fun selection() = nav.draft?.takeIf { it.first == id }?.second ?: first
    // Nach der Freigabe zählt immer der gespeicherte Stand: Er kann sich auch von einem anderen Gerät aus ändern.
    val draft = if (profile.access.confirmed) profile.access else selection()
    var type by remember { mutableStateOf(ContentType.LIVE) }
    var query by remember { mutableStateOf("") }
    var opened by remember { mutableStateOf<String?>(null) }
    var typing by remember { mutableStateOf(false) }
    val found by produceState(emptyList<AccessEntry>(), catalog, draft, type, query, opened) { value = withContext(Dispatchers.Default) { entries(catalog, draft, type, query, opened) } }
    fun save() { if (!profile.access.confirmed) graph.user.editProfile(profile.id) { if (it.access.confirmed) it else it.copy(access = selection().copy(confirmed = true)) }; onDone() }
    /** Einmal freigegeben, gilt jeder Schalter sofort: Zurück darf nichts verwerfen. */
    fun change(edit: (KidsAccess) -> KidsAccess) {
        if (profile.access.confirmed) graph.user.editProfile(profile.id) { it.copy(access = edit(it.access).copy(confirmed = true)) } else nav.draft = id to edit(selection())
    }

    var asking by remember { mutableStateOf(false) }
    DisposableEffect(profile.access.confirmed) {
        nav.guard = if (profile.access.confirmed) null else ({ asking = true; true })
        onDispose { nav.guard = null }
    }

    @Composable
    fun Choice(e: AccessEntry) = TvToggle("a/${e.id}", e.name, e.note, e.allowed) { on -> change { it.withItem(e.id, e.name, on) } }
    ParentsOnly(nav) {
        // Hier drin, damit auch diese Frage nach einer Pause erst wieder die PIN braucht. Der Fokus steht auf dem Knopf, der nichts ändert.
        if (asking && !profile.access.confirmed) TvDialog("weiter", { asking = false }, 620.dp) {
            Text("Noch nicht freigegeben", style = MaterialTheme.typography.titleLarge)
            Text("Ohne Freigabe sieht ${profile.name} nichts, und deine Auswahl geht verloren.", Modifier.padding(top = 8.dp, bottom = 20.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(horizontalArrangement = Arrangement.spacedBy(Apart)) {
                TvButton("Weiter auswählen", "weiter") { asking = false }
                TvButton("Freigeben", "freigeben", icon = R.drawable.ic_check) { asking = false; save() }
                TvButton("Verwerfen", "verwerfen") { asking = false; onDone() }
            }
        }
        Entry("fertig")
        Row(Modifier.fillMaxSize().padding(start = ContentStart, end = EdgeX), Arrangement.spacedBy(28.dp)) {
            val left = remember { Group() }.apply { entry = "fertig" }
            FocusArea(left) { area ->
                // Mit grosser Schrift wird es eng. Was oben steht, rückt zusammen und rollt notfalls, damit „Freigeben“ immer ganz dasteht.
                val near = LocalDensity.current.fontScale > 1.15f
                Column(area.width(270.dp).fillMaxHeight().padding(vertical = EdgeY), Arrangement.spacedBy(8.dp)) { CompositionLocalProvider(LocalBringIntoViewSpec provides Inset) { Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), Arrangement.spacedBy(if (near) 2.dp else 8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) { Avatar(profile, 52.dp); 
                        // Auch mit einem langen Namen höchstens drei Zeilen: Die Schrift wird dann kleiner, sonst rutschte „Suchen“ aus dem Bild.
                        Text("Was darf ${profile.name} sehen?", Modifier.padding(start = 14.dp), style = MaterialTheme.typography.titleLarge.copy(lineHeight = 1.3.em), maxLines = 3, overflow = TextOverflow.Ellipsis, autoSize = fitting(MaterialTheme.typography.titleLarge))
                    }
                    Text(
                        if (profile.access.confirmed) "${profile.name} sieht nur, was hier eingeschaltet ist." else "Ein Vorschlag ist schon eingeschaltet. Dein Anbieter liefert keine verlässlichen Altersangaben: Schau kurz hinein, bevor du freigibst.",
                        Modifier.padding(vertical = if (near) 2.dp else 6.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    listOf(ContentType.LIVE to "Sender", ContentType.MOVIE to "Filme", ContentType.SERIES to "Serien").forEach { (t, label) -> TvEntry("art/$t", label, selected = type == t) { type = t; opened = null } }
                    TvEntry("suche", if (query.isEmpty()) "Suchen" else "Suche: $query", icon = R.drawable.ic_search) { if (query.isEmpty()) typing = true else query = "" }
                    } }
                    TvButton(if (profile.access.confirmed) "Fertig" else "Freigeben", "fertig", Modifier.fillMaxWidth(), R.drawable.ic_check) { save() }
                }
            }
            val categories = remember(catalog, type) { catalog.categories(type).filter { !it.adult }.sortedByDescending(KidsPolicy::suggests) }
            val right = remember { Group() }
            right.entry = if (type == ContentType.LIVE && query.isBlank()) "zeit" else if (query.isNotBlank()) found.firstOrNull()?.let { "a/${it.id}" } else categories.firstOrNull()?.let { "k${it.id}" }
            // Andere Art oder Suche: wieder von oben.
            val list = remember(type, query) { right.last = null; LazyListState() }
            CompositionLocalProvider(LocalBringIntoViewSpec provides Middle) {
                FocusArea(right) { area ->
                    LazyColumn(area.fillMaxSize(), list, PaddingValues(vertical = EdgeY), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        if (type == ContentType.LIVE) {
                            if (query.isBlank()) item("zeit") { TvToggle("zeit", "Sender nur von 6 bis 20 Uhr", "Abends zeigen manche Kindersender Programm für Erwachsene.", draft.daytimeOnly) { on -> change { it.copy(daytimeOnly = on) } } }
                            items(found, key = { it.id }) { Choice(it) }
                        } else if (query.isNotBlank()) items(found, key = { it.id }) { Choice(it) }
                        else categories.forEach { c ->
                            item("k${c.id}") {
                                val on = draft.categories.any { it.id == KidsPolicy.categoryId(type, c.id) && it.name == c.rawName }
                                // OK öffnet die Kategorie; geschaltet wird sie in der ersten Zeile darin.
                                TvEntry("k${c.id}", c.name, if (opened == c.id) "Titel ausblenden" else if (on) "Freigegeben – OK zum Ansehen" else "OK zum Ansehen", selected = opened == c.id, trailing = { GlassSwitch(on, null, Modifier.padding(start = 16.dp, end = 4.dp), light = androidx.compose.material3.LocalContentColor.current == OnHere) }) { opened = if (opened == c.id) null else c.id }
                            }
                            if (opened == c.id) {
                                item("g${c.id}") {
                                    val on = draft.categories.any { it.id == KidsPolicy.categoryId(type, c.id) && it.name == c.rawName }
                                    TvToggle("g${c.id}", "Alles in „${c.name}“ freigeben", null, on, Modifier.padding(start = 20.dp)) { share -> change { it.withCategory(type, c, share) } }
                                }
                                items(found, key = { it.id }) { Box(Modifier.padding(start = 20.dp)) { Choice(it) } }
                            }
                        }
                    }
                }
            }
        }
    }
    if (typing) TvTextDialog(if (type == ContentType.LIVE) "Sender suchen" else "Titel suchen", "", { typing = false }, done = "Suchen") { query = it; typing = false }
}

/** Kinderprofil, in dem noch nichts freigegeben ist. */
@Composable
fun TvKidsEmpty(nav: NavViewModel, hub: TvHub) {
    val graph = LocalContext.current.graph
    var asking by remember { mutableStateOf(false) }
    TvMessage(R.drawable.ic_star, "Hier ist noch nichts freigegeben.", "Frag Mama oder Papa.", "Für Eltern") { asking = true }
    if (asking) TvPin("Eltern-PIN", { asking = false }) {
        asking = false
        hub.forget()
        nav.letParentsIn(graph)
    }
}
