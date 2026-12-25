@file:OptIn(ExperimentalMaterial3Api::class)

package app.meinplayer.ui

import android.os.Build
import android.view.HapticFeedbackConstants
import android.widget.Toast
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
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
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
import app.meinplayer.graph
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun Avatar(profile: Profile, size: Dp, modifier: Modifier = Modifier, active: Boolean = false) {
    val color = profileColor(profile.color)
    Box(modifier.size(size)) {
        Box(
            (if (active) Modifier.border(3.dp, color, CircleShape).padding(6.dp) else Modifier).fillMaxSize().clip(CircleShape).background(color),
            Alignment.Center,
        ) {
            if (profile.name == Family.DEFAULT_NAME) AppIcon(R.drawable.ic_person, null, Modifier.size(size * 0.55f), OnProfile)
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
    val pin = LocalContext.current.graph.pin
    var pending by remember { mutableStateOf<(() -> Unit)?>(null) }
    pending?.let { action -> PinSheet("Eltern-PIN", onClose = { pending = null }) { pending = null; action() } }
    return { action -> if (pin.managing) action() else pending = action }
}

// ---- Wer schaut? ----

@Composable
fun ProfileSheet(nav: NavViewModel, onClose: () -> Unit) {
    val graph = LocalContext.current.graph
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

    if (asking == null && stopping == null && manage == null) ModalBottomSheet(onClose, sheetState = rememberModalBottomSheetState(true), containerColor = MaterialTheme.colorScheme.surfaceContainer) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
            Text("Wer schaut?", Modifier.fillMaxWidth().padding(bottom = 16.dp), style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
            FlowRow(Modifier.align(Alignment.CenterHorizontally).padding(horizontal = 16.dp), Arrangement.spacedBy(16.dp, Alignment.CenterHorizontally), Arrangement.spacedBy(16.dp), maxItemsInEachRow = 3) {
                family.profiles.forEach { p ->
                    Column(
                        Modifier.width(96.dp).pressable(RoundedCornerShape(16.dp)) {
                            when { p.id == active.id -> onClose(); active.child -> asking = p; else -> leave(p) }
                        }.padding(vertical = 8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Avatar(p, 76.dp, active = p.id == active.id)
                        Text(p.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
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
    stopping?.let { p ->
        AlertDialog(
            onClose, title = { Text("Zu ${p.name} wechseln?") }, text = { Text("Beim Wechsel stoppt die Wiedergabe auf ${graph.player.state.value.device ?: "dem Fernseher"}.") },
            confirmButton = { TextButton({ stopping = null; switch(p) }) { Text("Wechseln") } }, dismissButton = { TextButton(onClose) { Text("Abbrechen") } },
        )
    }
}

@Composable
private fun Line(icon: Int, text: String, onClick: () -> Unit) = Row(
    Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 24.dp, vertical = 16.dp),
    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp),
) { AppIcon(icon, null, tint = MaterialTheme.colorScheme.onSurfaceVariant); Text(text, style = MaterialTheme.typography.bodyLarge) }

// ---- PIN ----

private enum class PinStep { ENTER, PASSWORD, CREATE, REPEAT }

/** Fragt die Eltern-PIN ab oder legt sie fest, falls es noch keine gibt. */
@Composable
fun PinSheet(title: String, onClose: () -> Unit, onDone: () -> Unit) {
    val graph = LocalContext.current.graph
    val scope = rememberCoroutineScope()
    val haptic = rememberHaptic()
    // Kinderprofil ohne PIN gibt es nur nach einem Datenschaden: Dann hilft allein das TV-Passwort.
    var step by remember { mutableStateOf(if (graph.pin.exists) PinStep.ENTER else if (graph.user.active.child) PinStep.PASSWORD else PinStep.CREATE) }
    var digits by remember { mutableStateOf("") }
    var first by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var wait by remember { mutableLongStateOf(graph.pin.waitMs) }
    val shake = remember { Animatable(0f) }
    LaunchedEffect(Unit) { while (true) { wait = graph.pin.waitMs; delay(500) } }

    fun wrong(text: String) {
        error = text
        digits = ""
        wait = graph.pin.waitMs
        haptic(if (Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.REJECT else HapticFeedbackConstants.LONG_PRESS)
        scope.launch { repeat(3) { shake.animateTo(8f, tween(45)); shake.animateTo(-8f, tween(45)) }; shake.animateTo(0f, tween(45)) }
    }
    fun complete(pin: String) {
        when (step) {
            PinStep.ENTER -> { busy = true; scope.launch { val right = graph.pin.check(pin); busy = false; if (right) onDone() else wrong("Das war nicht die richtige PIN.") } }
            PinStep.CREATE -> { first = pin; digits = ""; error = null; step = PinStep.REPEAT }
            PinStep.REPEAT -> if (pin == first) { busy = true; scope.launch { graph.pin.set(pin); busy = false; onDone() } } else { step = PinStep.CREATE; wrong("Die PINs sind verschieden. Nochmal bitte.") }
            PinStep.PASSWORD -> Unit
        }
    }
    fun press(d: Char) {
        if (busy || digits.length >= 4) return
        haptic(HapticFeedbackConstants.KEYBOARD_TAP)
        error = null
        digits += d
        if (digits.length == 4) complete(digits)
    }

    ModalBottomSheet(onClose, sheetState = rememberModalBottomSheetState(true), containerColor = MaterialTheme.colorScheme.surfaceContainer) {
        Column(
            Modifier.fillMaxWidth().imePadding().verticalScroll(rememberScrollState()).padding(start = 24.dp, end = 24.dp, bottom = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                when (step) { PinStep.ENTER -> title; PinStep.PASSWORD -> "PIN vergessen?"; PinStep.CREATE -> "Eltern-PIN festlegen"; PinStep.REPEAT -> "PIN wiederholen" },
                style = MaterialTheme.typography.headlineSmall,
            )
            val hint = when {
                wait > 0 && step in listOf(PinStep.ENTER, PinStep.PASSWORD) -> "Bitte warte noch ${(wait + 999) / 1000} Sekunden."
                error != null -> error!!
                step == PinStep.PASSWORD -> "Gib das Passwort deines TV-Zugangs ein. Danach legst du eine neue PIN fest."
                step == PinStep.CREATE -> "Damit bleiben Kinder in ihrem Bereich."
                step == PinStep.REPEAT -> "Zur Sicherheit noch einmal dieselben vier Ziffern."
                else -> "Vier Ziffern"
            }
            Text(hint, textAlign = TextAlign.Center, minLines = 2, color = if (error != null || wait > 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)

            if (step == PinStep.PASSWORD) {
                var password by remember { mutableStateOf("") }
                fun send() {
                    if (busy || wait > 0 || password.isBlank()) return
                    busy = true
                    scope.launch {
                        val right = graph.pin.attempt { graph.repository.isPassword(password) }
                        busy = false
                        if (right) { error = null; digits = ""; step = PinStep.CREATE } else wrong("Das ist nicht das Passwort deines TV-Zugangs.")
                    }
                }
                OutlinedTextField(
                    password, { password = it }, Modifier.fillMaxWidth(), label = { Text("Passwort des TV-Zugangs") }, singleLine = true, visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(KeyboardCapitalization.None, autoCorrectEnabled = false, keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { send() }),
                )
                Button(::send, Modifier.fillMaxWidth().height(52.dp), enabled = password.isNotBlank() && wait == 0L && !busy) { Text("Weiter") }
                return@Column
            }

            Row(
                Modifier.offset(x = shake.value.dp).height(24.dp).semantics { contentDescription = "${digits.length} von 4 Ziffern eingegeben" },
                Arrangement.spacedBy(18.dp), Alignment.CenterVertically,
            ) {
                if (busy) CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
                else repeat(4) { i -> Box(Modifier.size(14.dp).background(if (i < digits.length) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant, CircleShape)) }
            }
            val enabled = !busy && (wait == 0L || step != PinStep.ENTER)
            listOf("123", "456", "789", " 0<").forEach { line ->
                Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                    line.forEach { c ->
                        when (c) {
                            ' ' -> Spacer(Modifier.size(72.dp))
                            '<' -> Box(Modifier.size(72.dp).clip(CircleShape).clickable(enabled) { digits = digits.dropLast(1) }, Alignment.Center) { AppIcon(R.drawable.ic_backspace, "Ziffer löschen") }
                            else -> Box(
                                Modifier.size(72.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHighest).clickable(enabled, role = Role.Button) { press(c) }, Alignment.Center,
                            ) { Text(c.toString(), style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.onSurface.copy(alpha = if (enabled) 1f else 0.35f)) }
                        }
                    }
                }
            }
            if (step == PinStep.ENTER) TextButton({ error = null; step = PinStep.PASSWORD }) { Text("PIN vergessen?") }
        }
    }
}

// ---- Familie verwalten ----

@Composable
fun FamilyScreen(nav: NavViewModel) {
    val graph = LocalContext.current.graph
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
            "Profile gelten nur auf diesem Handy." + if (family.children.isEmpty()) "" else
                "\n\nDie PIN schützt MeinPlayer, nicht das ganze Handy. Tipp: Mit „App anpinnen“ in den Android-Einstellungen bleibt ein Kind in der App.",
            Modifier.padding(16.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    if (changePin) NewPinSheet { changePin = false }
}

/** Neue PIN, nachdem die alte beim Öffnen dieser Seite schon geprüft wurde. */
@Composable
private fun NewPinSheet(onClose: () -> Unit) {
    val graph = LocalContext.current.graph
    val scope = rememberCoroutineScope()
    var text by remember { mutableStateOf("") }
    fun save() { if (text.length == 4) scope.launch { graph.pin.set(text); onClose() } }
    AlertDialog(
        onClose, title = { Text("Neue Eltern-PIN") },
        text = {
            OutlinedTextField(
                text, { v -> text = v.filter { it in '0'..'9' }.take(4) }, label = { Text("Vier Ziffern") }, singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done), keyboardActions = KeyboardActions(onDone = { save() }),
            )
        },
        confirmButton = { TextButton(::save, enabled = text.length == 4) { Text("Speichern") } }, dismissButton = { TextButton(onClose) { Text("Abbrechen") } },
    )
}

@Composable
fun EditProfileScreen(id: String?, nav: NavViewModel) {
    val graph = LocalContext.current.graph
    val family by graph.user.family.collectAsStateWithLifecycle()
    val existing = remember(id) { family.profiles.firstOrNull { it.id == id } }
    var name by remember(id) { mutableStateOf(existing?.name?.takeIf { it != Family.DEFAULT_NAME }.orEmpty()) }
    var color by remember(id) { mutableStateOf(existing?.color ?: (profileColors.indices.firstOrNull { c -> family.profiles.none { it.color == c } } ?: 0)) }
    var child by remember(id) { mutableStateOf(existing?.child) }
    var createPin by remember { mutableStateOf(false) }
    var delete by remember { mutableStateOf(false) }
    // Sonst springt nach der PIN-Eingabe die Tastatur wieder auf und verdeckt die Freigaben.
    val focus = LocalFocusManager.current
    val clean = name.trim()

    fun save() {
        if (existing != null) {
            graph.user.editProfile(existing.id) { it.copy(name = clean, color = color) }
            nav.back()
        } else {
            val created = graph.user.addProfile(clean, color, child == true)
            nav.back()
            nav.open(if (child == true) Screen.Access(created) else Screen.Family)
        }
    }

    Column(Modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 32.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
        Avatar(Profile("", clean.ifEmpty { Family.DEFAULT_NAME }, color, child == true), 96.dp, Modifier.align(Alignment.CenterHorizontally).padding(top = 8.dp))
        OutlinedTextField(
            name, { name = it.replace("\n", "").take(14) }, Modifier.fillMaxWidth(), label = { Text("Name") }, singleLine = true,
            keyboardOptions = KeyboardOptions(KeyboardCapitalization.Words, imeAction = ImeAction.Done),
        )
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
            profileColors.forEachIndexed { i, c ->
                Box(
                    Modifier.size(48.dp).clip(CircleShape).selectable(color == i, role = Role.RadioButton) { color = i }.semantics { contentDescription = "Farbe ${i + 1}" }.padding(4.dp)
                        .then(if (color == i) Modifier.border(3.dp, c, CircleShape).padding(6.dp) else Modifier).background(c, CircleShape),
                )
            }
        }
        if (existing == null) {
            Kind(false, child == false, "Erwachsen", "Alles, mit eigenen Vorschlägen") { child = false }
            Kind(true, child == true, "Kind", "Nur, was du freigibst") { child = true }
        }
        Button({ focus.clearFocus(); if (existing == null && child == true && !graph.pin.exists) createPin = true else save() }, Modifier.fillMaxWidth().height(52.dp), enabled = clean.isNotEmpty() && child != null) {
            Text(if (existing == null) "Weiter" else "Speichern")
        }
        if (existing?.child == true) OutlinedButton({
            if (clean.isNotEmpty()) graph.user.editProfile(existing.id) { it.copy(name = clean, color = color) }
            nav.open(Screen.Access(existing.id))
        }, Modifier.fillMaxWidth().height(52.dp)) { Text("Was darf ${existing.name} sehen?") }
        if (existing != null && existing.id != family.active.id) TextButton({ delete = true }, Modifier.align(Alignment.CenterHorizontally)) { Text("Profil löschen", color = MaterialTheme.colorScheme.error) }
    }
    if (createPin) PinSheet("Eltern-PIN", { createPin = false }) { createPin = false; save() }
    if (delete && existing != null) AlertDialog(
        { delete = false }, title = { Text("${existing.name} löschen?") }, text = { Text("Verlauf, Merkliste und Freigaben dieses Profils sind dann weg.") },
        confirmButton = { TextButton({ delete = false; nav.back(); graph.user.removeProfile(existing.id) }) { Text("Löschen") } },
        dismissButton = { TextButton({ delete = false }) { Text("Abbrechen") } },
    )
}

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

private class Entry(val id: String, val name: String, val note: String?, val allowed: Boolean)

@Composable
fun AccessScreen(id: String, onDone: () -> Unit) {
    val context = LocalContext.current
    val graph = context.graph
    val family by graph.user.family.collectAsStateWithLifecycle()
    val catalog = graph.repository.catalog.collectAsStateWithLifecycle().value
    val profile = family.profiles.firstOrNull { it.id == id && it.child }
    if (profile == null || catalog == null) {
        Message(R.drawable.ic_schedule, "Inhalte werden noch geladen", "Schau gleich nochmal vorbei.")
        return
    }
    var draft by remember { mutableStateOf(if (profile.access.confirmed) profile.access else KidsPolicy.suggestion(catalog, profile.access)) }
    var type by remember { mutableStateOf(ContentType.LIVE) }
    var query by remember { mutableStateOf("") }
    var opened by remember { mutableStateOf<String?>(null) }

    Column(Modifier.fillMaxSize().imePadding()) {
        Text(
            if (profile.access.confirmed) "${profile.name} sieht nur, was hier eingeschaltet ist."
            else "Ein Vorschlag ist schon angekreuzt. Dein Anbieter liefert keine verlässlichen Altersangaben: Schau kurz hinein, bevor du freigibst.",
            Modifier.padding(horizontal = 16.dp).padding(bottom = 8.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(Modifier.padding(horizontal = 16.dp), Arrangement.spacedBy(8.dp)) {
            listOf(ContentType.LIVE to "Sender", ContentType.MOVIE to "Filme", ContentType.SERIES to "Serien").forEach { (t, label) ->
                FilterChip(type == t, { type = t; opened = null }, { Text(label) }, shape = CircleShape)
            }
        }
        OutlinedTextField(
            query, { query = it }, Modifier.fillMaxWidth().padding(16.dp, 8.dp), singleLine = true, shape = CircleShape,
            placeholder = { Text(if (type == ContentType.LIVE) "Sender suchen" else "Titel suchen") }, leadingIcon = { AppIcon(R.drawable.ic_search, null) },
        )
        val found by produceState(emptyList<Entry>(), catalog, draft, type, query, opened) {
            value = withContext(Dispatchers.Default) { entries(catalog, draft, type, query, opened) }
        }
        val toggle = { e: Entry, on: Boolean -> draft = draft.withItem(e.id, e.name, on) }
        // Andere Art oder Suche: wieder von oben.
        val list = remember(type, query) { LazyListState() }
        LazyColumn(Modifier.weight(1f), list, PaddingValues(bottom = 16.dp)) {
            if (type == ContentType.LIVE) {
                if (query.isBlank()) item(key = "zeit") {
                    Choice("Sender nur von 6 bis 20 Uhr", "Abends zeigen manche Kindersender Programm für Erwachsene.", draft.daytimeOnly) { draft = draft.copy(daytimeOnly = it) }
                }
                titles(found, toggle)
            } else if (query.isNotBlank()) titles(found, toggle)
            else {
                val categories = catalog.categories(type).filter { !it.adult }.sortedByDescending(KidsPolicy::suggests)
                categories.forEach { c ->
                    item(key = "k${c.id}") {
                        val on = draft.categories.any { it.id == KidsPolicy.categoryId(type, c.id) && it.name == c.rawName }
                        CategoryLine(c, on, opened == c.id, { opened = if (opened == c.id) null else c.id }) { draft = draft.withCategory(type, c, it) }
                    }
                    if (opened == c.id) titles(found, toggle)
                }
            }
        }
        Button(
            {
                graph.user.editProfile(profile.id) { it.copy(access = draft.copy(confirmed = true)) }
                if (!profile.access.confirmed) Toast.makeText(context, "${profile.name} kann loslegen. Oben rechts wechselst du das Profil.", Toast.LENGTH_LONG).show()
                onDone()
            },
            Modifier.fillMaxWidth().padding(16.dp, 8.dp).height(52.dp),
        ) { Text(if (profile.access.confirmed) "Speichern" else "Freigeben") }
    }
}

/** Was in der Liste steht, mit dem Ergebnis, das wirklich gilt – nicht nur mit dem, was angetippt wurde. */
private fun entries(catalog: Catalog, draft: KidsAccess, type: ContentType, query: String, category: String?): List<Entry> {
    val policy = KidsPolicy(draft, catalog)
    val words = Names.searchable(query).split(' ').filter { it.isNotEmpty() }
    fun hit(name: String) = words.isEmpty() || Names.searchable(name).let { n -> words.all { it in n } }
    // Eine geöffnete Kategorie zeigt alles, was mit ihr freigegeben würde.
    val limit = if (words.isEmpty()) Int.MAX_VALUE else 200
    return when (type) {
        ContentType.LIVE -> catalog.channels.filter { !it.adult && hit(it.name) }
            .sortedByDescending { if (KidsPolicy.suggests(it)) 2 else if (KidsPolicy.mightSuit(it)) 1 else 0 }
            .map { Entry(Keys.live(it.key), it.name, if (KidsPolicy.suggests(it)) "Kindersender" else if (KidsPolicy.mightSuit(it)) "Abends auch Programm für Erwachsene" else null, policy.allows(it)) }
        ContentType.MOVIE -> catalog.movies.asSequence().filter { !it.adult && (if (words.isEmpty()) category in it.categoryIds else hit(it.name)) }.take(limit)
            .map { Entry(Keys.movie(it.id), it.name, it.year?.toString(), policy.allows(it)) }.toList()
        ContentType.SERIES -> catalog.series.asSequence().filter { !it.adult && (if (words.isEmpty()) category in it.categoryIds else hit(it.name)) }.take(limit)
            .map { Entry(Keys.series(it.id), it.name, it.year?.toString(), policy.allows(it)) }.toList()
    }
}

private fun LazyListScope.titles(list: List<Entry>, onChange: (Entry, Boolean) -> Unit) =
    items(list, key = { it.id }) { e -> Choice(e.name, e.note, e.allowed) { onChange(e, it) } }

@Composable
private fun Choice(title: String, text: String?, on: Boolean, onChange: (Boolean) -> Unit) = Row(
    Modifier.fillMaxWidth().toggleable(on, role = Role.Switch, onValueChange = onChange).padding(16.dp, 10.dp), verticalAlignment = Alignment.CenterVertically,
) {
    Column(Modifier.weight(1f).padding(end = 12.dp)) {
        Text(title, style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
        if (text != null) Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    Switch(on, null)
}

@Composable
private fun CategoryLine(category: Category, on: Boolean, open: Boolean, onOpen: () -> Unit, onChange: (Boolean) -> Unit) = Row(
    Modifier.fillMaxWidth().background(if (open) MaterialTheme.colorScheme.surfaceContainerHigh else Color.Transparent).clickable(onClickLabel = "Titel anzeigen", onClick = onOpen).padding(16.dp, 8.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    Column(Modifier.weight(1f)) {
        Text(category.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(if (open) "Titel ausblenden" else "Titel ansehen", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
    }
    Switch(on, onChange, Modifier.semantics { contentDescription = "${category.name} freigeben" })
}

/** Aus der Detailseite heraus: einzelne Titel und Sender für ein Kind freigeben. */
@Composable
fun KidsApproval(id: String, name: String, adult: Boolean, allows: (KidsPolicy) -> Boolean) {
    val graph = LocalContext.current.graph
    val family by graph.user.family.collectAsStateWithLifecycle()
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
    val graph = LocalContext.current.graph
    var asking by remember { mutableStateOf(false) }
    Message(R.drawable.ic_star, "Hier ist noch nichts freigegeben.", "Frag Mama oder Papa.", action = "Für Eltern") { asking = true }
    if (asking) PinSheet("Eltern-PIN", { asking = false }) {
        asking = false
        val kid = graph.user.active.id
        val parent = graph.user.family.value.profiles.firstOrNull { !it.child } ?: return@PinSheet
        nav.reset(Screen.Access(kid, fromChild = true))
        graph.switchProfile(parent.id)
    }
}
