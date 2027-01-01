package app.meinplayer.ui

import app.meinplayer.PlatformSettings
import androidx.compose.ui.platform.LocalUriHandler
import app.meinplayer.THIS_DEVICE
import app.meinplayer.V4
import app.meinplayer.ON_PC
import app.meinplayer.appGraph
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.meinplayer.BuildConfig
import app.meinplayer.R
import app.meinplayer.core.CatalogLoader
import app.meinplayer.core.Category
import app.meinplayer.core.CategoryRule
import app.meinplayer.core.ContentType
import app.meinplayer.core.Language
import app.meinplayer.core.Names
import app.meinplayer.data.CastMode

@Composable
fun SettingsScreen(nav: NavViewModel) {
    val graph = appGraph()
    val browser = LocalUriHandler.current
    val user by graph.user.data.whileSeen()
    val account by graph.repository.account.collectAsStateWithLifecycle()
    val library by graph.repository.library.collectAsStateWithLifecycle()
    val load by graph.repository.load.collectAsStateWithLifecycle()
    var confirmLogout by remember { mutableStateOf(false) }
    val s = user.settings
    val family by graph.user.family.whileSeen()
    val ring by graph.logins.ring.collectAsStateWithLifecycle()
    val gate = rememberParentGate()

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 32.dp)) {
        Group("Inhalte") {
            val counts = library?.let { "${it.channels.size} Sender · ${it.movies.size} Filme · ${it.series.size} Serien" }
            Entry(
                "Inhalte aktualisieren",
                load.step ?: load.error ?: listOfNotNull(counts, library?.loadedAt?.takeIf { it > 0 }?.let { "Stand: ${day(it / 1000)}, ${clock(it / 1000)} Uhr" }).joinToString("\n"),
            ) { graph.repository.refresh() }
            load.warnings.forEach { Text(it, Modifier.padding(horizontal = 16.dp, vertical = 2.dp), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
            rememberGuideInfo(library)?.let { Entry("Fernsehprogramm", it) { graph.repository.reloadGuide() } }
            Entry("Kategorien", "Gilt für alle Profile. Automatisch nur Deutsches. Hier kannst du einzelne Kategorien ein- oder ausblenden.") { nav.open(Screen.Categories(ContentType.LIVE)) }
            if (V4 && !graph.remote) Entry("Erinnerungen", "Sendungen, an die dich $THIS_DEVICE erinnert") { nav.open(Screen.Reminders) }
            Toggle("Erwachsenen-Inhalte ausblenden", "Auch in Suche und Favoriten", s.hideAdult) { on -> graph.user.settings { it.copy(hideAdult = on) } }
        }

        Group("Profile") {
            Entry("Geräte abgleichen", syncSummary()) { nav.open(Screen.Devices) }
            // Mit nur einem Profil gäbe es nichts zu fragen.
            if (!ON_PC && !graph.remote && (family.profiles.size > 1 || family.askWho))
                Toggle(ASK_TITLE, "Auch, wenn ein Erwachsener zehn Minuten weg war, aber nie, solange etwas läuft. " + (if (family.pin != null) "Für Erwachsene braucht es dann die Eltern-PIN. Kinderprofile öffnen sich ohne, auch das eines Geschwisters. " else "") + "Gilt nur für dieses Gerät.", family.askWho) { graph.user.askWho(it) }
        }

        PlatformSettings()

        Group("Wiedergabe") {
            Toggle("Nächste Folge automatisch starten", null, s.autoNext) { on -> graph.user.settings { it.copy(autoNext = on) } }
            if (!graph.remote) Toggle(STILL_TITLE, "Fragt nach, wenn vier Stunden lang niemand etwas gedrückt hat", family.stillThere) { graph.user.stillThere(it) }
            if (!ON_PC) Toggle("Tasten und Tippen spüren", "Feine Vibration, je nach Taste verschieden", s.haptics) { on -> graph.user.settings { it.copy(haptics = on) } }

            Toggle("Logo und Klang beim Start", null, s.intro) { on -> graph.user.settings { it.copy(intro = on) } }
        }

        if (!ON_PC) CastModes(s.castMode) { mode -> graph.user.settings { it.copy(castMode = mode) } }

        Group("Konto") {
            account?.let { a ->
                Info("Status", (if (a.status.equals("active", true)) "Aktiv" else a.status) + if (a.isTrial) " (Test)" else "")
                Info("Läuft ab", a.expiresAt?.let(::date) ?: "unbegrenzt")
                a.maxConnections?.let { Info("Gleichzeitige Streams", "$it" + (a.activeConnections?.let { n -> " ($n gerade aktiv)" } ?: "")) }
            }
            Entry("Anbieterzugänge", loginsSummary(ring)) { gate { nav.open(Screen.Logins) } }
            Entry("Dieses Gerät abmelden", "Entfernt alle Zugänge nur von hier") { gate { confirmLogout = true } }
        }

        Group("Über") {
            Info("Version", BuildConfig.VERSION_NAME)
            Entry("Quellcode & Lizenz", "GPL-3.0 · github.com/italy4fly/Meinplayer") {
                runCatching { browser.openUri("https://github.com/italy4fly/Meinplayer") }
            }
            // Das Verzeichnis dazu haben nur die Geräte mit der neuen Suche.
            if (!ON_PC && !graph.remote) Info("Filmgenres", "Wikidata (CC0)")
        }
        PoweredBy(Modifier.align(Alignment.CenterHorizontally).padding(top = 16.dp))
    }

    if (confirmLogout) AlertDialog(
        onDismissRequest = { confirmLogout = false }, title = { Text("Abmelden?") },
        text = { Text("Die Zugänge verschwinden nur von diesem Gerät, und es bekommt von den anderen keine mehr. Profile, Favoriten und Fortschritt bleiben erhalten.") },
        confirmButton = { TextButton({ confirmLogout = false; graph.player.stop(); nav.select(Tab.HOME); graph.repository.logout(); graph.pin.lock() }) { Text("Abmelden") } },
        dismissButton = { TextButton({ confirmLogout = false }) { Text("Abbrechen") } },
    )
}

internal const val ASK_TITLE = "Beim Öffnen fragen, wer schaut"

@Composable
private fun CastModes(selected: CastMode, onSelect: (CastMode) -> Unit) {
    Group("Übertragen auf Google-Geräte") {
        CastMode.entries.forEach { mode ->
            Row(
                Modifier.fillMaxWidth().selectable(selected == mode, role = Role.RadioButton) { onSelect(mode) }
                    .padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically,
            ) {
                RadioButton(selected == mode, null)
                Column(Modifier.padding(start = 16.dp)) {
                    Text(mode.label, style = MaterialTheme.typography.bodyLarge)
                    Text(mode.description, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
internal fun Group(title: String) = Text(
    title, Modifier.padding(start = 28.dp, top = 22.dp, bottom = 4.dp).semantics { heading() }, style = MaterialTheme.typography.labelLarge, color = quietAccent,
)

/** Ein Abschnitt auf einer eigenen Glasfläche. */
@Composable
internal fun Group(title: String, content: @Composable ColumnScope.() -> Unit) { Group(title); Column(Modifier.padding(start = 12.dp, end = 12.dp, top = 4.dp).fillMaxWidth().pane(RoundedCornerShape(22.dp)).padding(vertical = 4.dp), content = content) }

@Composable
internal fun Entry(title: String, text: String?, onClick: () -> Unit) = Column(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(16.dp, 12.dp)) {
    Text(title, style = MaterialTheme.typography.bodyLarge)
    if (!text.isNullOrEmpty()) Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun Info(label: String, value: String) = Row(Modifier.fillMaxWidth().padding(16.dp, 8.dp), Arrangement.SpaceBetween) {
    Text(label, style = MaterialTheme.typography.bodyLarge)
    Text(value, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
internal fun Toggle(title: String, text: String?, on: Boolean, onChange: (Boolean) -> Unit) = Row(
    Modifier.fillMaxWidth().switchable(on, onChange = onChange).padding(16.dp, 12.dp), verticalAlignment = Alignment.CenterVertically,
) {
    Column(Modifier.weight(1f)) {
        Text(title, style = MaterialTheme.typography.bodyLarge)
        if (text != null) Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    Spacer(Modifier.width(12.dp))
    GlassSwitch(on, null)
}

/** Feinsteuerung des Deutsch-Filters. Änderungen werden beim Verlassen der Seite geladen. */
@Composable
fun CategoriesScreen(initial: ContentType) {
    val graph = appGraph()
    val user by graph.user.data.whileSeen()
    val catalog by graph.repository.catalog.collectAsStateWithLifecycle()
    var type by remember { mutableStateOf(initial) }
    var query by remember { mutableStateOf("") }
    val before = remember { user.rules }
    DisposableEffect(Unit) { onDispose { if (graph.user.data.value.rules != before) graph.repository.refresh() } }

    fun visible(c: Category) = !(c.adult && user.settings.hideAdult) && when (user.rules[CatalogLoader.ruleKey(type, c.id)] ?: CategoryRule.AUTO) {
        CategoryRule.SHOW -> true
        CategoryRule.HIDE -> false
        CategoryRule.AUTO -> c.language == Language.GERMAN
    }

    val all = catalog?.categories(type).orEmpty()
    val list = remember(all, query) {
        val q = Names.searchable(query)
        // Sortierung bewusst nach Erkennung statt nach Schalterstellung: So springt beim Umschalten nichts.
        all.filter { q.isEmpty() || q in Names.searchable(it.rawName) }.sortedBy { it.language.ordinal.let { o -> if (o == Language.UNKNOWN.ordinal) 0.5 else o.toDouble() } }
    }

    Column(Modifier.fillMaxSize().imePadding()) {
        Row(Modifier.padding(horizontal = 16.dp), Arrangement.spacedBy(8.dp)) {
            listOf(ContentType.LIVE to "Live-TV", ContentType.MOVIE to "Filme", ContentType.SERIES to "Serien").forEach { (t, label) ->
                FilterChip(type == t, { type = t }, { Text(label) }, shape = CircleShape, colors = glassChip())
            }
        }
        OutlinedTextField(
            query, { query = it }, Modifier.fillMaxWidth().padding(16.dp, 8.dp), singleLine = true, colors = fieldColors(), shape = CircleShape,
            placeholder = { Text("Kategorie suchen") }, leadingIcon = { AppIcon(R.drawable.ic_search, null) },
        )
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
            if (user.rules.isNotEmpty() && query.isEmpty()) item {
                TextButton({ graph.user.update { it.copy(rules = emptyMap()) } }, Modifier.padding(horizontal = 8.dp)) { Text("Alles zurück auf automatisch") }
            }
            items(list, key = { it.id }) { c ->
                val key = CatalogLoader.ruleKey(type, c.id)
                if (type == ContentType.LIVE && c.language != Language.GERMAN && !(c.adult && user.settings.hideAdult)) {
                    MixedCategory(c, user.rules[key] ?: CategoryRule.AUTO) { rule ->
                        graph.user.update { d -> d.copy(rules = if (rule == CategoryRule.AUTO) d.rules - key else d.rules + (key to rule)) }
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                    return@items
                }
                val on = visible(c)
                Row(
                    Modifier.fillMaxWidth().switchable(on, !(c.adult && user.settings.hideAdult)) { value ->
                        val auto = c.language == Language.GERMAN
                        graph.user.update { d ->
                            d.copy(rules = if (value == auto) d.rules - key else d.rules + (key to if (value) CategoryRule.SHOW else CategoryRule.HIDE))
                        }
                    }.padding(16.dp, 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(c.rawName, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            if (c.adult && user.settings.hideAdult) "Durch den Jugendschutz ausgeblendet" else when (c.language) {
                                Language.GERMAN -> "Deutsch erkannt"
                                Language.FOREIGN -> "Andere Sprache"
                                Language.UNKNOWN -> "Sprache unklar"
                            },
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    GlassSwitch(on, null, enabled = !(c.adult && user.settings.hideAdult))
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
            }
            if (list.isEmpty()) item { Message(R.drawable.ic_filter, "Keine Kategorien", null) }
        }
    }
}

/** Live-Kategorien ohne eindeutig deutschen Namen: Hier gibt es mehr als an und aus. */
@Composable
private fun MixedCategory(category: Category, rule: CategoryRule, onChange: (CategoryRule) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().clickable(onClickLabel = "Ändern") { open = true }.padding(16.dp, 10.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(category.rawName, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                when (rule) {
                    CategoryRule.AUTO -> "Nur erkannte deutsche Sender"
                    CategoryRule.SHOW -> "Alle Sender, auch andere Sprachen"
                    CategoryRule.HIDE -> "Nichts daraus"
                },
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Box {
            Text(rule.label, Modifier.padding(start = 12.dp), style = MaterialTheme.typography.labelLarge, color = quietAccent)
            DropdownMenu(open, { open = false }) {
                CountDialog()
                CategoryRule.entries.forEach { r ->
                    DropdownMenuItem({ Text(r.label) }, { open = false; onChange(r) }, trailingIcon = { if (r == rule) AppIcon(R.drawable.ic_check, "Ausgewählt") })
                }
            }
        }
    }
}

private val CategoryRule.label get() = when (this) {
    CategoryRule.AUTO -> "Automatisch"
    CategoryRule.SHOW -> "Alles zeigen"
    CategoryRule.HIDE -> "Ausblenden"
}
