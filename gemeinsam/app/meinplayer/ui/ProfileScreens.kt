@file:OptIn(ExperimentalMaterial3Api::class)

package app.meinplayer.ui

import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.runtime.LaunchedEffect
import app.meinplayer.ui.Face
import androidx.compose.foundation.focusable
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.input.key.utf16CodePoint
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.Key
import app.meinplayer.keyboardOpen
import app.meinplayer.BuildConfig
import app.meinplayer.ON_PC
import app.meinplayer.rememberToast
import app.meinplayer.appGraph
import androidx.compose.material3.ripple
import androidx.compose.material3.ButtonDefaults
import androidx.compose.runtime.DisposableEffect
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.meinplayer.R
import app.meinplayer.core.Catalog
import app.meinplayer.core.Category
import app.meinplayer.core.ContentType
import app.meinplayer.core.KidsAccess
import app.meinplayer.core.KidsPolicy
import app.meinplayer.core.Names
import app.meinplayer.data.Family
import app.meinplayer.data.Keys
import app.meinplayer.data.Profile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun Avatar(profile: Profile, size: Dp, modifier: Modifier = Modifier, active: Boolean = false) {
    val color = profileColor(profile.color)
    val nameless = profile.id.isNotEmpty() && !profile.child && profile.look == null && profile.color == 0 && profile.name == Family.DEFAULT_NAME
    Box(modifier.size(size)) {
        Box(
            (if (active) Modifier.border(3.dp, if (nameless) Color.White.copy(alpha = 0.7f) else color, CircleShape).padding(6.dp) else Modifier).fillMaxSize().clip(CircleShape).then(if (nameless) Modifier.background(NamelessFill).rim(CircleShape) else Modifier.background(color)),
            Alignment.Center,
        ) {
            if (profile.look != null) Face(profile.look, color, Modifier.fillMaxSize())
            else if (profile.name == Family.DEFAULT_NAME) AppIcon(R.drawable.ic_person, null, Modifier.size(size * 0.55f), if (nameless) HighlightWhite else OnProfile)
            else Text(
                profile.name.take(1).uppercase(), color = OnProfile, fontWeight = FontWeight.Bold,
                style = if (size > 50.dp) MaterialTheme.typography.headlineMedium else MaterialTheme.typography.titleMedium,
            )
        }
        if (profile.child) Box(
            Modifier.align(Alignment.BottomEnd).size(size * 0.36f).background(MaterialTheme.colorScheme.surfaceContainer, CircleShape).padding(2.dp), Alignment.Center,
        ) { AppIcon(R.drawable.ic_star, "Kind", Modifier.fillMaxSize(), color) }
    }
}

/** Fragt nur dann nach der PIN, wenn es nötig ist, und macht danach weiter. */
@Composable
fun rememberParentGate(): (() -> Unit) -> Unit {
    val pin = appGraph().pin
    var pending by remember { mutableStateOf<(() -> Unit)?>(null) }
    pending?.let { action -> PinSheet("Eltern-PIN", onClose = { pending = null }) { pending = null; action() } }
    return { action -> if (pin.managing) action() else pending = action }
}

// ---- Wer schaut? ----

@Composable
fun ProfileSheet(nav: NavViewModel, onClose: () -> Unit) {
    val graph = appGraph()
    val family by graph.user.family.collectAsStateWithLifecycle()
    val active = family.active
    var asking by remember { mutableStateOf<Profile?>(null) }
    var stopping by remember { mutableStateOf<Profile?>(null) }
    // Immer nur ein Fenster: Die PIN-Eingabe löst die Auswahl ab, statt mit ihr zu stapeln.
    var manage by remember { mutableStateOf<(() -> Unit)?>(null) }
    fun gate(action: () -> Unit) { if (graph.pin.managing) action() else manage = action }

    fun switch(p: Profile) { onClose(); nav.reset(); graph.switchProfile(p.id) }
    /** Auf dem Fernseher läuft vielleicht gerade etwas für alle – das nicht ungefragt abwürgen. */
    fun leave(p: Profile) { if (graph.player.state.value.let { it.casting && it.item != null }) stopping = p else switch(p) }

    if (asking == null && stopping == null && manage == null) GlassSheet(onClose, sheetState = rememberModalBottomSheetState(true)) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
            Text("Wer schaut?", Modifier.fillMaxWidth().padding(bottom = 16.dp), style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
            Faces(family.profiles, active.id, modifier = Modifier.align(Alignment.CenterHorizontally)) { p -> when { p.id == active.id -> onClose(); active.child -> asking = p; else -> leave(p) } }
            if (active.child) Text(
                "Zum Wechseln braucht es die Eltern-PIN.", Modifier.fillMaxWidth().padding(24.dp, 20.dp, 24.dp, 0.dp), textAlign = TextAlign.Center,
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            ) else {
                Spacer(Modifier.height(16.dp))
                if (family.profiles.size < Family.MAX_PROFILES) Line(R.drawable.ic_add, "Profil hinzufügen") { gate { onClose(); nav.open(Screen.EditProfile(null)) } }
                if (family.profiles.size > 1 || active.name != Family.DEFAULT_NAME) Line(R.drawable.ic_person, "Familie verwalten") { gate { onClose(); nav.open(Screen.Family) } }
                else Line(R.drawable.ic_person, "Mein Profil bearbeiten") { gate { onClose(); nav.open(Screen.EditProfile(active.id)) } }
                Line(R.drawable.ic_settings, "Einstellungen") { onClose(); nav.open(Screen.Settings) }
            }
        }
    }
    manage?.let { action -> PinSheet("Eltern-PIN", onClose) { manage = null; action() } }
    asking?.let { p -> PinSheet("Eltern-PIN", onClose) { asking = null; leave(p) } }
    stopping?.let { p -> StopsThere(p, onClose) { stopping = null; switch(p) } }
}

/** Alle Gesichter der Familie zum Antippen. @param active dieses ist hervorgehoben */
@Composable
internal fun Faces(profiles: List<Profile>, active: String?, size: Dp = 76.dp, modifier: Modifier = Modifier, onPick: (Profile) -> Unit) =
    FlowRow(modifier.padding(horizontal = 16.dp), Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally), Arrangement.spacedBy(12.dp), maxItemsInEachRow = 3) {
        profiles.forEach { p ->
            val here = p.id == active; // Gold gehört den Kindern: Ist es auch der Akzent, ist der Rahmen weiss.
            val line = if (LocalChild.current) HighlightWhite else MaterialTheme.colorScheme.primary; val tile = RoundedCornerShape(RoundStage)
            Box { Column(
                // Kinder leuchten warm. Wer gerade schaut, trägt Rahmen und Haken.
                Modifier.width(size + 28.dp).pressable(RoundedCornerShape(RoundStage)) { onPick(p) }.pane(RoundedCornerShape(RoundStage), warm = p.child).then(if (here) Modifier.background(line.copy(alpha = 0.16f)).border(2.5.dp, line, tile) else Modifier).padding(horizontal = 8.dp, vertical = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Avatar(p, size, active = here)
                Text(p.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
                if (here) Box(Modifier.align(Alignment.TopEnd).padding(7.dp).size(22.dp).background(line, CircleShape), Alignment.Center) { AppIcon(R.drawable.ic_check, null, Modifier.size(16.dp), tint = Deep) }
            }
        }
    }

@Composable
internal fun StopsThere(p: Profile, onClose: () -> Unit, onYes: () -> Unit) = AlertDialog(
    onClose, title = { Text("Zu ${p.name} wechseln?") }, text = { Text("Beim Wechsel stoppt die Wiedergabe auf ${appGraph().player.state.value.device ?: "dem Fernseher"}.") },
    confirmButton = { TextButton(onYes) { Text("Wechseln") } }, dismissButton = { TextButton(onClose) { Text("Abbrechen") } },
)

@Composable
private fun Line(icon: Int, text: String, onClick: () -> Unit) = Row(
    // Was es noch nicht gibt, hat erst einen gestrichelten Rand.
    Modifier.fillMaxWidth().then(if (icon == R.drawable.ic_add) Modifier.padding(horizontal = 16.dp, vertical = 4.dp).drawBehind {
        val w = 1.5.dp.toPx(); val dash = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 5.dp.toPx()))
        drawRoundRect(Color.White.copy(alpha = 0.36f), Offset(w / 2, w / 2), Size(size.width - w, size.height - w), CornerRadius(20.dp.toPx()), style = Stroke(w, pathEffect = dash))
    }.clip(RoundedCornerShape(20.dp)) else Modifier).clickable(onClick = onClick).padding(horizontal = if (icon == R.drawable.ic_add) 8.dp else 24.dp, vertical = 16.dp),
    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp),
) { AppIcon(icon, null, tint = MaterialTheme.colorScheme.onSurfaceVariant); Text(text, style = MaterialTheme.typography.bodyLarge) }

// ---- PIN ----

/** Die Ziffern lassen sich auch auf der Tastatur tippen, oben wie im Ziffernblock. */
private fun Modifier.typing(entry: PinEntry, focus: FocusRequester) = focusRequester(focus).onPreviewKeyEvent { e ->
    val digit = e.utf16CodePoint.toChar()
    when {
        e.type != KeyEventType.KeyDown -> false
        digit in '0'..'9' -> { entry.press(digit); true }
        e.key == Key.Backspace -> { entry.erase(); true }
        else -> false
    }
}.focusable()

/** Fragt die Eltern-PIN ab oder legt sie fest, falls es noch keine gibt. */
@Composable
fun PinSheet(title: String, onClose: () -> Unit, onDone: () -> Unit) {
    val graph = appGraph()
    val scope = rememberCoroutineScope()
    val touch = rememberTouch()
    val shake = remember { Animatable(0f) }
    val entry = rememberPinEntry({ touch(Feel.DONE); onDone() }) {
        touch(Feel.NO)
        scope.launch { repeat(3) { shake.animateTo(8f, tween(45)); shake.animateTo(-8f, tween(45)) }; shake.animateTo(0f, tween(45)) }
    }
    val step = entry.step
    val focus = remember { FocusRequester() }
    if (ON_PC) LaunchedEffect(step == PinStep.PASSWORD) { focus.requestFocus() }

    GlassSheet(onClose, sheetState = rememberModalBottomSheetState(true)) {
        Column(
            (if (ON_PC && step != PinStep.PASSWORD) Modifier.typing(entry, focus) else Modifier).fillMaxWidth().imePadding().verticalScroll(rememberScrollState()).padding(start = 24.dp, end = 24.dp, bottom = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(entry.heading(title), style = MaterialTheme.typography.headlineSmall)
            Text(entry.hint, Modifier.announcing(entry), textAlign = TextAlign.Center, minLines = 2, color = if (entry.alarm) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)

            if (step == PinStep.PASSWORD) {
                var password by remember { mutableStateOf("") }
                fun send() = entry.password(password)
                OutlinedTextField(
                    password, { password = it }, Modifier.focusRequester(focus).fillMaxWidth(), label = { Text("Passwort des TV-Zugangs") }, singleLine = true, colors = fieldColors(), visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(KeyboardCapitalization.None, autoCorrectEnabled = false, keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { send() }),
                )
                Button(::send, Modifier.fillMaxWidth().height(52.dp), enabled = password.isNotBlank() && entry.wait == 0L && !entry.busy) { Text("Weiter") }
                return@Column
            }

            Row(
                Modifier.offset(x = shake.value.dp).height(24.dp).semantics { contentDescription = "${entry.digits.length} von 4 Ziffern eingegeben" },
                Arrangement.spacedBy(18.dp), Alignment.CenterVertically,
            ) {
                if (entry.busy) Spinner(Modifier.size(24.dp), strokeWidth = 2.dp)
                // Leer ist ein Ring, gefüllt ein Punkt: So sieht man auch ohne Farbe, wie viele Ziffern schon stehen.
                else repeat(4) { i -> Box(Modifier.size(14.dp).then(if (i < entry.digits.length) Modifier.background(MaterialTheme.colorScheme.primary, CircleShape) else Modifier.border(1.5.dp, MaterialTheme.colorScheme.onSurfaceVariant, CircleShape))) }
            }
            val enabled = entry.enabled
            listOf("123", "456", "789", " 0<").forEach { line ->
                Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                    line.forEach { c ->
                        when (c) {
                            ' ' -> Spacer(Modifier.size(72.dp))
                            '<' -> Box(Modifier.size(72.dp).clip(CircleShape).clickable(enabled) { entry.erase() }, Alignment.Center) { AppIcon(R.drawable.ic_backspace, "Ziffer löschen") }
                            else -> Box(
                                Modifier.size(72.dp).clip(CircleShape).background(Glass).rim(CircleShape).clickable(null, ripple(), enabled, role = Role.Button) { touch(Feel.SOFT); entry.press(c) }, Alignment.Center,
                            ) { Text(c.toString(), style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.onSurface.copy(alpha = if (enabled) 1f else 0.35f)) }
                        }
                    }
                }
            }
            if (step == PinStep.ENTER) TextButton({ entry.forgotten() }) { Text("PIN vergessen?") }
        }
    }
}

// ---- Familie verwalten ----

@Composable
fun FamilyScreen(nav: NavViewModel) {
    val graph = appGraph()
    val family by graph.user.family.collectAsStateWithLifecycle()
    var changePin by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 32.dp)) {
        family.profiles.forEach { p ->
            Row(
                Modifier.fillMaxWidth().clickable { nav.open(Screen.EditProfile(p.id)) }.padding(16.dp, 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Avatar(p, 52.dp)
                Column(Modifier.weight(1f)) {
                    Text(p.name, style = MaterialTheme.typography.titleMedium)
                    Text(if (p.child) "Kind" else "Erwachsen", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                AppIcon(R.drawable.ic_chevron, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (family.profiles.size < Family.MAX_PROFILES) Line(R.drawable.ic_add, "Profil hinzufügen") { nav.open(Screen.EditProfile(null)) }
        if (family.pin != null) Line(R.drawable.ic_lock, "Eltern-PIN ändern") { changePin = true }
        Text(
            (if (family.link != null) "Diese Profile werden mit deinen anderen Geräten abgeglichen." else if (ON_PC) "Profile gelten nur auf diesem PC. Unter „Einstellungen“ kannst du sie mit anderen Geräten abgleichen." else "Profile gelten nur auf diesem Gerät. Unter „Einstellungen“ kannst du sie mit anderen Geräten abgleichen.") + if (family.children.isEmpty()) "" else
                if (ON_PC) "\n\nDie PIN schützt MeinPlayer, nicht den ganzen PC. Tipp: Ein eigenes Windows-Konto für dein Kind hält es von allem anderen fern." else "\n\nDie PIN schützt MeinPlayer, nicht das ganze Gerät. Tipp: Mit „App anpinnen“ in den Android-Einstellungen bleibt ein Kind in der App.",
            Modifier.padding(16.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    if (changePin) NewPinSheet { changePin = false }
}

/** Neue PIN, nachdem die alte beim Öffnen dieser Seite schon geprüft wurde. */
@Composable
private fun NewPinSheet(onClose: () -> Unit) {
    val graph = appGraph()
    val scope = rememberCoroutineScope()
    var text by remember { mutableStateOf("") }
    fun save() { if (text.length == 4) scope.launch { graph.pin.set(text); onClose() } }
    AlertDialog(
        onClose, title = { Text("Neue Eltern-PIN") },
        text = {
            OutlinedTextField(
                text, { v -> text = v.filter { it in '0'..'9' }.take(4) }, label = { Text("Vier Ziffern") }, singleLine = true, colors = fieldColors(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done), keyboardActions = KeyboardActions(onDone = { save() }),
            )
        },
        confirmButton = { TextButton(::save, enabled = text.length == 4) { Text("Speichern") } }, dismissButton = { TextButton(onClose) { Text("Abbrechen") } },
    )
}

@Composable
fun EditProfileScreen(id: String?, nav: NavViewModel) {
    val graph = appGraph()
    val family by graph.user.family.collectAsStateWithLifecycle()
    val existing = remember(id) { family.profiles.firstOrNull { it.id == id } }
    var name by remember(id) { mutableStateOf(existing?.name?.takeIf { it != Family.DEFAULT_NAME }.orEmpty()) }
    var color by remember(id) { mutableStateOf(existing?.color ?: (profileColors.indices.firstOrNull { c -> family.profiles.none { it.color == c } } ?: 0)) }
    var child by remember(id) { mutableStateOf(existing?.child) }
    // Wer neu dazukommt, bringt gleich ein Gesicht mit. Bestehende behalten ihren Buchstaben, bis sie selbst eines gestalten.
    var look by remember(id) { mutableStateOf(if (existing == null) surprise() else existing.look) }
    var createPin by remember { mutableStateOf(false) }
    var delete by remember { mutableStateOf(false) }
    // Sonst springt nach der PIN-Eingabe die Tastatur wieder auf und verdeckt die Freigaben.
    val focus = LocalFocusManager.current
    // Ein leeres Feld lässt den bisherigen Namen stehen, auch das "Ich" des ersten Profils.
    val clean = name.trim().ifEmpty { existing?.name.orEmpty() }

    /** Nur was hier geändert wurde: Den Rest hat inzwischen vielleicht ein anderes Gerät erneuert. */
    fun edit(old: Profile) = graph.user.editProfile(old.id) {
        it.copy(name = if (clean == old.name) it.name else clean, color = if (color == old.color) it.color else color, look = if (look == old.look) it.look else look)
    }

    fun save() {
        if (existing != null) {
            edit(existing)
            nav.back()
        } else {
            val created = graph.user.addProfile(clean, color, child == true, look)
            nav.back()
            nav.open(if (child == true) Screen.Access(created) else Screen.Family)
        }
    }

    val side = Modifier.padding(horizontal = 16.dp)
    Column(Modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(bottom = 32.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
        Avatar(Profile("", clean.ifEmpty { Family.DEFAULT_NAME }, color, child == true, look = look), 112.dp, Modifier.align(Alignment.CenterHorizontally).padding(top = 8.dp))
        Row(Modifier.align(Alignment.CenterHorizontally), Arrangement.spacedBy(10.dp)) {
            Button({ look = surprise() }, colors = ButtonDefaults.buttonColors(Glass, Color.White)) {
                AppIcon(R.drawable.ic_refresh, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text(if (look == null) "Avatar gestalten" else "Überrasch mich")
            }
            if (look != null) TextButton({ look = null }) { Text("Nur Buchstabe") }
        }
        OutlinedTextField(
            name, { name = it.replace("\n", "").take(14) }, side.fillMaxWidth(), label = { Text("Name") }, singleLine = true, colors = fieldColors(),
            keyboardOptions = KeyboardOptions(KeyboardCapitalization.Words, imeAction = ImeAction.Done),
        )
        if (existing == null) {
            Column(side, Arrangement.spacedBy(12.dp)) {
            Kind(false, child == false, "Erwachsen", "Alles, mit eigenen Vorschlägen") { child = false }
            Kind(true, child == true, "Kind", "Nur, was du freigibst") { child = true }
            }
        }
        look?.let { l -> LookPicker(l, profileColor(color)) { look = it } }
        Row(side.fillMaxWidth(), Arrangement.SpaceBetween) {
            profileColors.forEachIndexed { i, c ->
                Box(
                    Modifier.size(48.dp).clip(CircleShape).selectable(color == i, role = Role.RadioButton) { color = i }.semantics { contentDescription = "Farbe ${i + 1}" }.padding(4.dp)
                        .then(if (color == i) Modifier.border(3.dp, c, CircleShape).padding(6.dp) else Modifier).background(c, CircleShape),
                )
            }
        }
        Button({ focus.clearFocus(); if (existing == null && child == true && !graph.pin.exists) createPin = true else save() }, side.fillMaxWidth().height(52.dp), enabled = clean.isNotEmpty() && child != null) {
            Text(if (existing == null) "Weiter" else "Speichern")
        }
        if (existing?.child == true) OutlinedButton({
            if (clean.isNotEmpty()) edit(existing)
            nav.open(Screen.Access(existing.id))
        }, side.fillMaxWidth().height(52.dp)) { Text("Was darf ${existing.name} sehen?") }
        if (existing != null && existing.id != family.active.id) TextButton({ delete = true }, Modifier.align(Alignment.CenterHorizontally)) { Text("Profil löschen", color = MaterialTheme.colorScheme.error) }
    }
    if (createPin) PinSheet("Eltern-PIN", { createPin = false }) { createPin = false; save() }
    if (delete && existing != null) AlertDialog(
        { delete = false }, title = { Text("${existing.name} löschen?") }, text = { Text(lost(existing, family.link != null)) },
        confirmButton = { TextButton({ delete = false; nav.back(); graph.user.removeProfile(existing.id) }) { Text("Löschen") } },
        dismissButton = { TextButton({ delete = false }) { Text("Abbrechen") } },
    )
}

/** Solange die Wartezeit zählt, kennt die Sprachausgabe nur [PinEntry.spoken]: Schon ein geänderter Text wäre jede Sekunde eine neue Ansage. */
internal fun Modifier.announcing(entry: PinEntry) =
    if (entry.spoken == entry.hint) semantics { liveRegion = LiveRegionMode.Polite } else clearAndSetSemantics { text = AnnotatedString(entry.spoken); liveRegion = LiveRegionMode.Polite }

/** Was mit einem Profil verschwindet. @param linked mit anderen Geräten verbunden: Dann gibt es dort vielleicht Spielstände, auch wenn es hier keine Spiele gibt */
internal fun lost(p: Profile, linked: Boolean) = "Verlauf, Merkliste" + (if (p.child && (linked || !ON_PC && !BuildConfig.REMOTE)) ", Freigaben, Spielstände und Spielzeit" else " und Freigaben") +
    " dieses Profils sind dann weg" + if (!linked) "." else if (p.child) ", auf allen verbundenen Geräten." else ", auch auf deinen anderen Geräten."

@Composable
private fun Kind(star: Boolean, selected: Boolean, title: String, text: String, onClick: () -> Unit) {
    val shape = RoundedCornerShape(18.dp)
    Row(
        Modifier.fillMaxWidth().clip(shape).border(if (selected) 2.dp else 1.dp, if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant, shape)
            .selectable(selected, role = Role.RadioButton, onClick = onClick).padding(18.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        AppIcon(if (star) R.drawable.ic_star else R.drawable.ic_person, null, Modifier.size(28.dp), if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
        Column {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

// ---- Was darf ein Kind sehen? ----

internal class AccessEntry(val id: String, val name: String, val note: String?, val allowed: Boolean)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AccessScreen(id: String, nav: NavViewModel, onDone: () -> Unit) {
    val graph = appGraph()
    val toast = rememberToast()
    val family by graph.user.family.collectAsStateWithLifecycle()
    val catalog = graph.repository.catalog.collectAsStateWithLifecycle().value
    val profile = family.profiles.firstOrNull { it.id == id && it.child }
    if (profile == null || catalog == null) {
        Message(R.drawable.ic_schedule, "Inhalte werden noch geladen", "Schau gleich nochmal vorbei.")
        return
    }
    val first = remember { if (profile.access.confirmed) profile.access else KidsPolicy.suggestion(catalog, profile.access) }
    /** Immer frisch gelesen: Zwei Schalter in einem Moment sähen sonst beide den Stand vor dem ersten. */
    fun selection() = nav.draft?.takeIf { it.first == id }?.second ?: first
    var type by remember { mutableStateOf(ContentType.LIVE) }
    var query by remember { mutableStateOf("") }
    var opened by remember { mutableStateOf<String?>(null) }
    val confirmed = profile.access.confirmed
    // Nach der Freigabe zählt immer der gespeicherte Stand: Er kann sich auch von einem anderen Gerät aus ändern.
    val draft = if (confirmed) profile.access else selection()
    /** Einmal freigegeben, gilt jeder Schalter sofort. Vorher gilt nichts, bis jemand ausdrücklich freigibt. */
    fun change(edit: (KidsAccess) -> KidsAccess) {
        if (confirmed) graph.user.editProfile(profile.id) { it.copy(access = edit(it.access).copy(confirmed = true)) } else nav.draft = id to edit(selection())
    }
    fun release() {
        if (!confirmed) graph.user.editProfile(profile.id) { if (it.access.confirmed) it else it.copy(access = selection().copy(confirmed = true)) }
        if (!confirmed) toast("${profile.name} kann loslegen. ${if (ON_PC) "Links unten" else "Oben rechts"} wechselst du das Profil.")
        onDone()
    }
    var asking by remember { mutableStateOf(false) }
    DisposableEffect(confirmed) {
        nav.guard = if (confirmed) null else ({ asking = true; true })
        onDispose { nav.guard = null }
    }
    if (asking) AlertDialog(
        { asking = false }, title = { Text("Noch nicht freigegeben") }, text = { Text("Ohne Freigabe sieht ${profile.name} nichts, und deine Auswahl geht verloren.") },
        confirmButton = { TextButton({ asking = false; release() }) { Text("Freigeben") } }, dismissButton = { TextButton({ asking = false; onDone() }) { Text("Verwerfen") } },
    )

    Column(Modifier.fillMaxSize().imePadding()) {
        if (!keyboardOpen()) Text(
            if (profile.access.confirmed) "${profile.name} sieht nur, was hier eingeschaltet ist."
            else "Ein Vorschlag ist schon angekreuzt. Dein Anbieter liefert keine verlässlichen Altersangaben: Schau kurz hinein, bevor du freigibst.",
            Modifier.padding(horizontal = 16.dp).padding(bottom = 8.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(Modifier.padding(horizontal = 16.dp), Arrangement.spacedBy(8.dp)) {
            listOf(ContentType.LIVE to "Sender", ContentType.MOVIE to "Filme", ContentType.SERIES to "Serien").forEach { (t, label) ->
                FilterChip(type == t, { type = t; opened = null }, { Text(label) }, shape = CircleShape, colors = glassChip())
            }
        }
        OutlinedTextField(
            query, { query = it }, Modifier.fillMaxWidth().padding(16.dp, 8.dp), singleLine = true, colors = fieldColors(), shape = CircleShape,
            placeholder = { Text(if (type == ContentType.LIVE) "Sender suchen" else "Titel suchen") }, leadingIcon = { AppIcon(R.drawable.ic_search, null) },
        )
        val found by produceState(emptyList<AccessEntry>(), catalog, draft, type, query, opened) {
            value = withContext(Dispatchers.Default) { entries(catalog, draft, type, query, opened) }
        }
        val toggle = { e: AccessEntry, on: Boolean -> change { it.withItem(e.id, e.name, on) } }
        // Andere Art oder Suche: wieder von oben.
        val list = remember(type, query) { LazyListState() }
        LazyColumn(Modifier.weight(1f), list, PaddingValues(bottom = 16.dp)) {
            if (type == ContentType.LIVE) {
                if (query.isBlank()) item(key = "zeit") {
                    Choice("Sender nur von 6 bis 20 Uhr", "Abends zeigen manche Kindersender Programm für Erwachsene.", draft.daytimeOnly) { on -> change { it.copy(daytimeOnly = on) } }
                }
                titles(found, toggle)
            } else if (query.isNotBlank()) titles(found, toggle)
            else {
                val categories = catalog.categories(type).filter { !it.adult }.sortedByDescending(KidsPolicy::suggests)
                categories.forEach { c ->
                    item(key = "k${c.id}") {
                        val on = draft.categories.any { it.id == KidsPolicy.categoryId(type, c.id) && it.name == c.rawName }
                        CategoryLine(c, on, opened == c.id, { opened = if (opened == c.id) null else c.id }) { on -> change { it.withCategory(type, c, on) } }
                    }
                    if (opened == c.id) titles(found, toggle)
                }
            }
        }
        Button(
            ::release,
            Modifier.fillMaxWidth().padding(16.dp, 8.dp).height(52.dp),
        ) { Text(if (confirmed) "Fertig" else "Freigeben") }
    }
}

/** Was in der Liste steht, mit dem Ergebnis, das wirklich gilt – nicht nur mit dem, was angetippt wurde. */
internal fun entries(catalog: Catalog, draft: KidsAccess, type: ContentType, query: String, category: String?): List<AccessEntry> {
    val policy = KidsPolicy(draft, catalog)
    val words = Names.searchable(query).split(' ').filter { it.isNotEmpty() }
    fun hit(name: String) = words.isEmpty() || Names.searchable(name).let { n -> words.all { it in n } }
    // Eine geöffnete Kategorie zeigt alles, was mit ihr freigegeben würde.
    val limit = if (words.isEmpty()) Int.MAX_VALUE else 200
    return when (type) {
        ContentType.LIVE -> catalog.channels.filter { !it.adult && hit(it.name) }
            .sortedByDescending { if (KidsPolicy.suggests(it)) 2 else if (KidsPolicy.mightSuit(it)) 1 else 0 }
            .map { AccessEntry(Keys.live(it.key), it.name, if (KidsPolicy.suggests(it)) "Kindersender" else if (KidsPolicy.mightSuit(it)) "Abends auch Programm für Erwachsene" else null, policy.allows(it)) }
        ContentType.MOVIE -> catalog.movies.asSequence().filter { !it.adult && (if (words.isEmpty()) category in it.categoryIds else hit(it.name)) }.take(limit)
            .map { AccessEntry(Keys.movie(it.id), it.name, it.year?.toString(), policy.allows(it)) }.toList()
        ContentType.SERIES -> catalog.series.asSequence().filter { !it.adult && (if (words.isEmpty()) category in it.categoryIds else hit(it.name)) }.take(limit)
            .map { AccessEntry(Keys.series(it.id), it.name, it.year?.toString(), policy.allows(it)) }.toList()
    }
}

private fun LazyListScope.titles(list: List<AccessEntry>, onChange: (AccessEntry, Boolean) -> Unit) =
    items(list, key = { it.id }) { e -> Choice(e.name, e.note, e.allowed) { onChange(e, it) } }

@Composable
private fun Choice(title: String, text: String?, on: Boolean, onChange: (Boolean) -> Unit) = Row(
    Modifier.fillMaxWidth().switchable(on, onChange = onChange).padding(16.dp, 10.dp), verticalAlignment = Alignment.CenterVertically,
) {
    Column(Modifier.weight(1f).padding(end = 12.dp)) {
        Text(title, style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
        if (text != null) Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    GlassSwitch(on, null)
}

@Composable
private fun CategoryLine(category: Category, on: Boolean, open: Boolean, onOpen: () -> Unit, onChange: (Boolean) -> Unit) = Row(
    Modifier.fillMaxWidth().background(if (open) MaterialTheme.colorScheme.surfaceContainerHigh else Color.Transparent).clickable(onClickLabel = "Titel anzeigen", onClick = onOpen).padding(16.dp, 8.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    Column(Modifier.weight(1f)) {
        Text(category.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(if (open) "Titel ausblenden" else "Titel ansehen", style = MaterialTheme.typography.bodySmall, color = quietAccent)
    }
    val touch = rememberTouch()
    GlassSwitch(on, { onChange(it); touch(if (it) Feel.ON else Feel.OFF) }, Modifier.semantics { contentDescription = "${category.name} freigeben" })
}

/** Aus der Detailseite heraus: einzelne Titel und Sender für ein Kind freigeben. */
@Composable
fun KidsApproval(id: String, name: String, adult: Boolean, allows: (KidsPolicy) -> Boolean) {
    val graph = appGraph()
    val family by graph.user.family.whileSeen()
    val catalog = graph.repository.catalog.collectAsStateWithLifecycle().value ?: return
    if (adult || family.active.child) return
    val gate = rememberParentGate()
    family.children.forEach { kid ->
        val on = remember(kid.access, catalog, id) { allows(KidsPolicy(kid.access, catalog)) }
        OutlinedButton({ gate { graph.user.editProfile(kid.id) { it.copy(access = it.access.withItem(id, name, !on)) } } }, Modifier.fillMaxWidth()) {
            AppIcon(if (on) R.drawable.ic_check else R.drawable.ic_star, null, Modifier.size(18.dp), profileColor(kid.color))
            Spacer(Modifier.width(8.dp))
            Text(if (on) "Für ${kid.name} freigegeben" else "Für ${kid.name} freigeben", maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** Kinderprofil, in dem noch nichts freigegeben ist. */
@Composable
fun KidsEmpty(nav: NavViewModel) {
    val graph = appGraph()
    var asking by remember { mutableStateOf(false) }
    Message(R.drawable.ic_star, "Hier ist noch nichts freigegeben.", "Frag Mama oder Papa.", action = "Für Eltern") { asking = true }
    if (asking) PinSheet("Eltern-PIN", { asking = false }) {
        asking = false
        nav.letParentsIn(graph)
    }
}
