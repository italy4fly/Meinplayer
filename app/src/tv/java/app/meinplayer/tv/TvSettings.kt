package app.meinplayer.tv

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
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
import app.meinplayer.graph
import app.meinplayer.ui.AppIcon
import app.meinplayer.ui.NavViewModel
import app.meinplayer.ui.PoweredBy
import app.meinplayer.ui.STILL_TITLE
import app.meinplayer.ui.Screen
import app.meinplayer.ui.shareText
import app.meinplayer.ui.text
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import app.meinplayer.ui.clock
import app.meinplayer.ui.date
import app.meinplayer.ui.day
import app.meinplayer.ui.rememberGuideInfo
import app.meinplayer.ui.syncSummary

@Composable
internal fun Part(text: String) = Text(text, Modifier.padding(start = 16.dp, top = 16.dp, bottom = 4.dp), style = MaterialTheme.typography.labelLarge, color = quiet)

@Composable
fun TvSettings(nav: NavViewModel) {
    val graph = LocalContext.current.graph
    val user by graph.user.data.collectAsStateWithLifecycle()
    val family by graph.user.family.collectAsStateWithLifecycle()
    val account by graph.repository.account.collectAsStateWithLifecycle()
    val library by graph.repository.library.collectAsStateWithLifecycle()
    val load by graph.repository.load.collectAsStateWithLifecycle()
    val ring by graph.logins.ring.collectAsStateWithLifecycle()
    val states by graph.repository.states.collectAsStateWithLifecycle()
    val play by graph.player.state.collectAsStateWithLifecycle()
    val gate = rememberTvGate()
    LaunchedEffect(Unit) { graph.repository.checkAll() }
    var leaving by remember { mutableStateOf(false) }
    var asking by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val peers by graph.sync.peers.collectAsStateWithLifecycle()
    if (asking) TvConfirm("Zugänge auf alle Geräte?", shareText(peers.map { it.name }), "Ja, verteilen", { asking = false }) {
        scope.launch { withContext(Dispatchers.IO) { graph.logins.share(true) }; graph.sync.now() }
    }
    Entry("neu")
    Row(Modifier.fillMaxSize().padding(end = EdgeX), Arrangement.spacedBy(36.dp)) {
        Sheetlike("Einstellungen") {
            val scroll = rememberScrollState(); Column(Modifier.fading(scroll).verticalScroll(scroll).padding(bottom = EdgeY)) {
                Part("Inhalte")
                TvEntry("neu", "Inhalte aktualisieren", load.step ?: load.error ?: library?.loadedAt?.takeIf { it > 0 }?.let { "Stand: ${day(it / 1000)}, ${clock(it / 1000)} Uhr" }) { graph.repository.refresh() }
                rememberGuideInfo(library)?.let { TvEntry("programm", "Fernsehprogramm", it) { graph.repository.reloadGuide() } }
                TvEntry("kategorien", "Kategorien", "Automatisch nur Deutsches. Hier blendest du einzelne ein oder aus.", trailing = { AppIcon(R.drawable.ic_chevron, null) }) { nav.open(Screen.Categories(ContentType.LIVE)) }
                TvToggle("erwachsene", "Erwachsenen-Inhalte ausblenden", "Auch in Suche und Favoriten", user.settings.hideAdult) { on -> graph.user.settings { it.copy(hideAdult = on) } }
                Part("Profile")
                TvEntry("geraete", "Geräte abgleichen", syncSummary(), trailing = { AppIcon(R.drawable.ic_chevron, null) }) { nav.open(Screen.Devices) }
                graph.playroom?.Settings()
                Part("Wiedergabe")
                TvToggle("folge", "Nächste Folge automatisch starten", null, user.settings.autoNext) { on -> graph.user.settings { it.copy(autoNext = on) } }
                TvToggle("rate", "Ruhige Bewegungen", "Stellt den Fernseher auf den Takt der Sendung ein. Beim Start wird das Bild dafür einmal kurz schwarz.", family.matchRate) { graph.user.bigScreen(matchRate = it) }
                TvToggle("ton", "Einfacher Ton", "Einschalten, wenn bei manchen Sendern oder Filmen kein Ton kommt. Dafür ohne Surround.", family.plainSound) { graph.user.bigScreen(plainSound = it) }
                TvToggle("uhd", "4K bevorzugen", "Braucht eine schnelle, stabile Verbindung", family.uhd) { graph.user.bigScreen(uhd = it) }
                TvToggle("noch", STILL_TITLE, "Fragt nach, wenn vier Stunden lang niemand etwas gedrückt hat", family.stillThere) { graph.user.stillThere(it) }
                TvToggle("logo", "Logo und Klang beim Start", null, user.settings.intro) { on -> graph.user.settings { it.copy(intro = on) } }
                Part("Konto")
                val sharing = ring?.let { it.share && !it.apart } == true
                if (family.link != null) TvToggle("teilen", "Zugänge auf allen Geräten", if (sharing) "Alle verbundenen Geräte kennen dieselben Anbieterzugänge" else "Die Anbieterzugänge bleiben auf diesem Gerät", sharing) { on ->
                    gate { if (on) asking = true else scope.launch(Dispatchers.IO) { graph.logins.share(false) } }
                }
                TvEntry("abmelden", "Dieses Gerät abmelden", "Entfernt alle Zugänge nur von dieser Box") { gate { leaving = true } }
            }
        }
        Column(Modifier.weight(1f).fillMaxHeight().padding(top = EdgeY + 60.dp, bottom = EdgeY), Arrangement.spacedBy(12.dp)) {
            library?.let { Fact("Inhalt", "${it.channels.size} Sender\n${it.movies.size} Filme\n${it.series.size} Serien") }
            val logins = ring?.usable.orEmpty()
            if (logins.size > 1) {
                logins.forEach { l -> Fact(graph.repository.nameOf(l.id), states[l.id].text(play.item != null && graph.player.line == l.id)) }
                Text("Zugänge verwaltest du am Handy, auf der Fernbedienung oder am PC.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else account?.let { a ->
                Fact("Status", (if (a.status.equals("active", true)) "Aktiv" else a.status) + if (a.isTrial) " (Test)" else "")
                Fact("Läuft ab", a.expiresAt?.let(::date) ?: "unbegrenzt")
                a.maxConnections?.let { Fact("Gleichzeitige Streams", "$it" + (a.activeConnections?.let { n -> " ($n gerade aktiv)" } ?: "")) }
            }
            load.warnings.forEach { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
            Spacer(Modifier.weight(1f))
            Fact("Version", BuildConfig.VERSION_NAME)
            Text("Filmgenres: Wikidata (CC0)", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            // Mit grosser Schrift bliebe für beides kein Platz, und die Angaben zählen mehr als das Logo.
            if (LocalDensity.current.fontScale < 1.2f) PoweredBy()
        }
    }
    if (leaving) TvConfirm("Abmelden?", "Die Zugänge verschwinden nur von diesem Fernseher, und er bekommt von den anderen Geräten keine mehr. Profile, Favoriten und Fortschritt bleiben erhalten.", "Abmelden", { leaving = false }) {
        graph.player.stop(); nav.reset(); graph.repository.logout(); graph.pin.lock()
    }
}

@Composable
private fun Fact(label: String, value: String) = Column {
    Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Text(value, style = MaterialTheme.typography.titleMedium)
}

/** Feinsteuerung des Deutsch-Filters. Änderungen werden beim Verlassen der Seite geladen. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun TvCategories(initial: ContentType) {
    val graph = LocalContext.current.graph
    val user by graph.user.data.collectAsStateWithLifecycle()
    val catalog by graph.repository.catalog.collectAsStateWithLifecycle()
    var type by remember { mutableStateOf(initial) }
    var query by remember { mutableStateOf("") }
    var typing by remember { mutableStateOf(false) }
    var mixed by remember { mutableStateOf<Category?>(null) }
    val before = remember { user.rules }
    DisposableEffect(Unit) { onDispose { if (graph.user.data.value.rules != before) graph.repository.refresh() } }
    val all = catalog?.categories(type).orEmpty()
    val list = remember(all, query) {
        val q = Names.searchable(query)
        // Sortierung nach Erkennung statt nach Schalterstellung: So springt beim Umschalten nichts.
        all.filter { q.isEmpty() || q in Names.searchable(it.rawName) }.sortedBy { it.language.ordinal.let { o -> if (o == Language.UNKNOWN.ordinal) 0.5 else o.toDouble() } }
    }
    fun rule(c: Category) = user.rules[CatalogLoader.ruleKey(type, c.id)] ?: CategoryRule.AUTO
    fun set(c: Category, rule: CategoryRule) { val key = CatalogLoader.ruleKey(type, c.id); graph.user.update { d -> d.copy(rules = if (rule == CategoryRule.AUTO) d.rules - key else d.rules + (key to rule)) } }

    Entry("art/$type")
    Row(Modifier.fillMaxSize().padding(start = ContentStart, end = EdgeX), Arrangement.spacedBy(28.dp)) {
        val left = remember { Group() }.apply { entry = "art/$type" }
        FocusArea(left) { area ->
            Column(area.width(240.dp).fillMaxHeight().padding(vertical = EdgeY), Arrangement.spacedBy(8.dp)) {
                Text("Kategorien", Modifier.padding(start = 16.dp, bottom = 8.dp), style = MaterialTheme.typography.headlineMedium)
                listOf(ContentType.LIVE to "Live-TV", ContentType.MOVIE to "Filme", ContentType.SERIES to "Serien").forEach { (t, label) -> TvEntry("art/$t", label, selected = type == t) { type = t } }
                TvEntry("suche", if (query.isEmpty()) "Suchen" else "Suche: $query", icon = R.drawable.ic_search) { if (query.isEmpty()) typing = true else query = "" }
                if (user.rules.isNotEmpty()) TvEntry("zurueck", "Alles zurück auf automatisch") { graph.user.update { it.copy(rules = emptyMap()) } }
            }
        }
        val right = remember { Group() }
        // Andere Art oder Suche: wieder von oben.
        val state = remember(type, query) { right.last = null; LazyListState() }
        right.entry = list.firstOrNull()?.let { "kat/$type/${it.id}" }
        CompositionLocalProvider(LocalBringIntoViewSpec provides Middle) {
            FocusArea(right) { area ->
                if (list.isEmpty()) Box(Modifier.weight(1f)) { TvMessage(R.drawable.ic_filter, "Keine Kategorien", null) }
                else LazyColumn(area.weight(1f).fillMaxHeight().fillMaxWidth(), state, contentPadding = PaddingValues(vertical = EdgeY), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    items(list, key = { "$type/${it.id}" }) { c ->
                        val hidden = c.adult && user.settings.hideAdult
                        val german = c.language == Language.GERMAN
                        val id = "kat/$type/${c.id}"
                        if (type == ContentType.LIVE && !german && !hidden) TvEntry(id, c.rawName, rule(c).text, trailing = { Text(rule(c).label, style = MaterialTheme.typography.labelLarge) }) { mixed = c }
                        else {
                            val on = !hidden && when (rule(c)) { CategoryRule.SHOW -> true; CategoryRule.HIDE -> false; CategoryRule.AUTO -> german }
                            TvToggle(
                                id, c.rawName, if (hidden) "Durch den Jugendschutz ausgeblendet" else when (c.language) { Language.GERMAN -> "Deutsch erkannt"; Language.FOREIGN -> "Andere Sprache"; Language.UNKNOWN -> "Sprache unklar" }, on,
                            ) { v -> if (!hidden) set(c, if (v == german) CategoryRule.AUTO else if (v) CategoryRule.SHOW else CategoryRule.HIDE) }
                        }
                    }
                }
            }
        }
    }
    mixed?.let { c -> TvMenu(c.rawName, CategoryRule.entries.map { r -> TvAction(null, r.label, r.text, r == rule(c)) { set(c, r) } }) { mixed = null } }
    if (typing) TvTextDialog("Kategorie suchen", "", { typing = false }, done = "Suchen") { query = it; typing = false }
}

private val CategoryRule.label get() = when (this) { CategoryRule.AUTO -> "Automatisch"; CategoryRule.SHOW -> "Alles zeigen"; CategoryRule.HIDE -> "Ausblenden" }
private val CategoryRule.text get() = when (this) { CategoryRule.AUTO -> "Nur erkannte deutsche Sender"; CategoryRule.SHOW -> "Alle Sender, auch andere Sprachen"; CategoryRule.HIDE -> "Nichts daraus" }
