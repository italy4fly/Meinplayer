package app.meinplayer.tv

import app.meinplayer.ui.Hairline
import app.meinplayer.ui.Rim
import app.meinplayer.ui.pane
import app.meinplayer.ui.accentText
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.speech.RecognizerIntent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.meinplayer.R
import app.meinplayer.core.LiveChannel
import app.meinplayer.core.Movie
import app.meinplayer.core.ProgramSearch
import app.meinplayer.core.Series
import app.meinplayer.data.Keys
import app.meinplayer.data.Library
import app.meinplayer.graph
import app.meinplayer.ui.AppIcon
import app.meinplayer.ui.Bar
import app.meinplayer.ui.ChannelLogo
import app.meinplayer.ui.LocalCovered
import app.meinplayer.ui.NavViewModel
import app.meinplayer.ui.OnStage
import app.meinplayer.ui.Screen
import app.meinplayer.ui.ambience
import app.meinplayer.ui.minutes
import app.meinplayer.ui.moment
import app.meinplayer.ui.rememberMood
import app.meinplayer.ui.rememberNow
import app.meinplayer.ui.softly
import app.meinplayer.ui.whileSeen
import java.lang.ref.WeakReference
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** Eigene Tasten statt der Systemtastatur: Die verdeckt am Fernseher den halben Bildschirm und liegt auf jeder Box anders. */
@Composable
internal fun RowScope.KeyCap(id: String, label: String, weight: Float = 1f, icon: Int? = null, on: Boolean = false, onClick: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    val focused by source.collectIsFocusedAsState()
    val color = if (focused) OnHere else if (on) accentText else Color.White
    Box(
        Modifier.weight(weight).height(40.dp).halo(focused, 11.dp, tight = true).spot(id).clip(RoundedCornerShape(11.dp)).then(if (focused) Modifier.background(Here) else Modifier.background(KnobFill)).border(1.dp, Hairline, RoundedCornerShape(11.dp)).press(source, onClick = onClick).semantics { contentDescription = label }, Alignment.Center,
    ) { if (icon != null) AppIcon(icon, null, Modifier.size(20.dp), color) else Text(label, color = color, style = MaterialTheme.typography.titleMedium, maxLines = 1) }
}

/** Auch eine angeschlossene Tastatur oder die Tippfunktion einer Fernbedienungs-App schreibt hier hinein. */
@Composable
internal fun Modifier.typing(onChar: (Char) -> Unit, onErase: () -> Unit): Modifier {
    val char by rememberUpdatedState(onChar)
    val erase by rememberUpdatedState(onErase)
    return onPreviewKeyEvent {
        val c = it.utf16CodePoint
        when {
            it.key == Key.Backspace -> { if (it.type == KeyEventType.KeyDown) erase(); true }
            it.key in okKeys || c < 32 || c > 0xFFFF || c == 127 -> false
            // Taste und Fernbedienung melden Loslassen getrennt; geschrieben wird beim Drücken.
            else -> { if (it.type == KeyEventType.KeyDown) char(c.toChar()); true }
        }
    }
}

/** @param tv null = wird noch gesucht */
private class TvFound(val query: String, val hits: Library.Hits, val tv: List<ProgramSearch.Hit>?, library: Library) {
    // Nur lose gemerkt: Eine alte Suche soll nicht den ganzen vorigen Katalog im Speicher halten.
    private val library = WeakReference(library)
    fun fits(query: String, library: Library) = this.query == query && this.library.get() === library
}

internal const val TELEVISION = "Im Fernsehen"
internal val ShowHeight = 132.dp
internal val ProgramSearch.Hit.id get() = "${channel.key}@${program.start}"

/** Eine Sendung: Was läuft, leuchtet in der Farbe des Senders und zeigt, wie weit es ist. Was erst kommt, bleibt matt. */
@Composable
internal fun ShowCard(hit: ProgramSearch.Hit, id: String, now: Long, onLong: () -> Unit, onClick: () -> Unit) {
    val p = hit.program
    val live = now in p.start until p.end
    val time = moment(p.start, p.end, now) + if (live) "  ·  noch ${minutes((p.end - now).toInt().coerceAtLeast(60))}" else ""
    TvCard(id, Modifier.size(236.dp, ShowHeight).semantics { contentDescription = "${p.title}, $time, ${hit.channel.name}" }, onLong = onLong, onClick = onClick) {
        val ground = if (live) Modifier.ambience(rememberMood(hit.channel.name, hit.channel.logo).softly()) else Modifier.background(MaterialTheme.colorScheme.surfaceContainerHigh).background(KnobFill)
        Column(Modifier.fillMaxSize().then(ground).padding(12.dp), Arrangement.SpaceBetween) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                ChannelLogo(hit.channel, Modifier.size(52.dp, 32.dp))
                Text(hit.channel.name, Modifier.padding(start = 10.dp), style = MaterialTheme.typography.labelLarge, color = OnStage, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Column {
                Text(p.title, style = MaterialTheme.typography.titleSmall, color = Color.White, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(time, Modifier.padding(top = 2.dp), style = MaterialTheme.typography.labelMedium, color = OnStage, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (live) Bar(p.progress(now), Modifier.padding(top = 6.dp).clip(CircleShape), Color.White.copy(alpha = 0.2f))
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun TvSearch(library: Library, nav: NavViewModel) {
    val context = LocalContext.current
    val graph = context.graph
    val user by graph.user.data.whileSeen()
    val query = nav.query
    var menu by remember { mutableStateOf<LiveChannel?>(null) }
    var title by remember { mutableStateOf<Pair<String, String>?>(null) }
    // Kommt ein neues Programm, während das Bild läuft, wartet das Verzeichnis damit, bis man zurück ist: Die Kraft der Box gehört dann dem Bild.
    val guide by graph.repository.programGuide.state.whileSeen()
    val now = rememberNow()
    val search = graph.repository.programSearch
    val covered = LocalCovered.current
    LaunchedEffect(library, guide.version, covered) { if (!covered) { delay(200); withContext(Dispatchers.Default) { search.prepare(library.channels, guide.version) } } }
    // Beim Zurückkommen steht alles sofort wieder da, sonst fände der Fokus seine Stelle nicht mehr.
    val found by produceState((nav.found as? TvFound)?.takeIf { it.fits(query, library) }, library, query, guide.version) {
        if (query.isBlank()) { value = null; return@produceState }
        val known = value?.takeIf { it.fits(query, library) }
        if (known == null) delay(150)
        withContext(Dispatchers.Default) {
            val hits = known?.hits ?: library.search(query)
            val at = System.currentTimeMillis() / 1000
            // Was läuft, kann man gleich sehen: Es steht vor allem, was erst kommt, und beides der Zeit nach.
            suspend fun tv() = search.find(query, library.channels, guide.version, at, 30).sortedBy { maxOf(it.program.start, at) }
            // Meist ist beides zugleich da. Sonst steht der Platz für die Sendungen schon frei, und nichts rückt nach.
            val tv = withTimeoutOrNull(300) { tv() } ?: run { value = TvFound(query, hits, known?.tv, library).also { nav.found = it }; tv() }
            value = TvFound(query, hits, tv, library).also { nav.found = it }
        }
    }
    val speech = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        if (r.resultCode == Activity.RESULT_OK) r.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()?.let { nav.query = it }
    }
    val listen = remember { Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM).putExtra(RecognizerIntent.EXTRA_LANGUAGE, "de-DE") }
    val canListen = remember { listen.resolveActivity(context.packageManager) != null }
    fun add(c: Char) { if (nav.query.length < 40 && !(c == ' ' && (nav.query.isEmpty() || nav.query.endsWith(' ')))) nav.query += c.lowercaseChar() }
    fun erase() { nav.query = nav.query.dropLast(1) }

    Entry("t/a")
    val keys = remember { Group() }.apply { entry = "t/a" }
    val results = remember { Group() }
    var inside by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxSize().padding(start = ContentStart).typing(::add, ::erase), Arrangement.spacedBy(24.dp)) {
        FocusArea(keys) { area ->
            Column(area.width(280.dp).fillMaxHeight().padding(vertical = EdgeY), Arrangement.spacedBy(6.dp)) {
                Row(Modifier.fillMaxWidth().height(48.dp).pane(CircleShape, small = true).padding(horizontal = 18.dp), verticalAlignment = Alignment.CenterVertically) {
                    AppIcon(R.drawable.ic_search, null, Modifier.padding(end = 10.dp).size(20.dp), MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(query.ifEmpty { "Was suchst du?" }, style = MaterialTheme.typography.titleMedium, color = if (query.isEmpty()) MaterialTheme.colorScheme.onSurfaceVariant else Color.White, maxLines = 1, overflow = TextOverflow.StartEllipsis)
                }
                "abcdefghijklmnopqrstuvwxyz1234567890".chunked(6).forEach { line -> Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { line.forEach { c -> KeyCap("t/$c", c.uppercase()) { add(c) } } } }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    KeyCap("t/leer", "Leerzeichen", 2f) { add(' ') }
                    KeyCap("t/weg", "Löschen", icon = R.drawable.ic_backspace) { erase() }
                    KeyCap("t/alles", "Alles löschen", icon = R.drawable.ic_close) { nav.query = "" }
                }
                if (canListen) Row { KeyCap("t/sprechen", "Sprechen") { try { speech.launch(listen) } catch (_: ActivityNotFoundException) { } } }
            }
        }
        val h = found?.hits
        // Was zu Ende ging, während man schaute oder überlegte, führt ins Leere.
        val tv = remember(found, now) { found?.tv?.filter { it.program.end > now } }
        val waiting = guide.loading || !guide.opened
        when {
            h == null -> TvMessage(R.drawable.ic_search, "Wonach ist dir heute?", "Die Suche findet Sendungen, Filme, Serien und Sender. Zwei, drei Buchstaben genügen meist.")
            h.isEmpty && tv == null -> TvMessage(R.drawable.ic_search, "Sucht im Fernsehprogramm …", null)
            h.isEmpty && tv!!.isEmpty() -> TvMessage(
                R.drawable.ic_search, (if (waiting) "Noch nichts" else "Nichts") + " gefunden für „${found?.query}“",
                if (waiting) "Das Fernsehprogramm lädt noch. Sendungen erscheinen hier, sobald es da ist." else if (guide.loadedAt == 0L) "Versuche es mit weniger Buchstaben. Das Fernsehprogramm ist gerade nicht erreichbar." else "Versuche es mit weniger Buchstaben.",
            )
            else -> key(found?.query) {
                val pivot = with(LocalDensity.current) { remember { Pivot(60.dp.toPx()) } }
                results.entry = h.channels.firstOrNull()?.let { "Sender/${it.key}" } ?: tv?.firstOrNull()?.let { "$TELEVISION/${it.id}" } ?: h.movies.firstOrNull()?.let { "Filme/${it.id}" } ?: h.series.firstOrNull()?.let { "Serien/${it.id}" }
                val state = rememberLazyListState()
                // Kommen die Sendungen später dazu, stehen sie zuoberst im Bild, ausser man ist schon weiter unten unterwegs: Dann bleibt alles stehen.
                val television = tv == null || tv.isNotEmpty()
                remember(television) { if (!inside && state.firstVisibleItemIndex == 0 && state.firstVisibleItemScrollOffset == 0) state.requestScrollToItem(0); television }
                CompositionLocalProvider(LocalBringIntoViewSpec provides pivot) { FocusArea(results) { area ->
                    LazyColumn(area.onFocusChanged { inside = it.hasFocus }.fillMaxSize(), state, PaddingValues(top = EdgeY, bottom = EdgeY), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        if (h.channels.isNotEmpty()) item("sender") { TvRow("Sender", h.channels, LiveChannel::key, 8.dp) { c, id -> NowCard(c, id, { }, { menu = c }) { graph.player.playLive(c, library.channels) } } }
                        if (television) item("fernsehen") {
                            if (tv != null) TvRow(TELEVISION, tv, { it.id }, 8.dp) { hit, id ->
                                ShowCard(hit, id, now, { menu = hit.channel }) {
                                    if (now in hit.program.start until hit.program.end) graph.player.playLive(hit.channel, library.channels) else nav.open(Screen.Guide(hit.channel.key, hit.program.start))
                                }
                            } else Column {
                                Heading(TELEVISION, Modifier.padding(start = 8.dp, bottom = 2.dp))
                                Box(Modifier.height(ShowHeight + 22.dp).padding(start = 8.dp), Alignment.CenterStart) { Text("Sucht im Programm …", style = MaterialTheme.typography.titleSmall, color = quiet) }
                            }
                        }
                        if (h.movies.isNotEmpty()) item("filme") { TvRow("Filme", h.movies, Movie::id, 8.dp) { m, id -> TvPoster(id, m.name, m.poster, 112.dp, progress = user.progress[Keys.movie(m.id)]?.fraction, caption = m.year?.toString() ?: "", onLong = { title = Keys.movie(m.id) to m.name }) { nav.open(Screen.MovieDetail(m.id)) } } }
                        if (h.series.isNotEmpty()) item("serien") { TvRow("Serien", h.series, Series::id, 8.dp) { s, id -> TvPoster(id, s.name, s.poster, 112.dp, caption = s.year?.toString() ?: "", onLong = { title = Keys.series(s.id) to s.name }) { nav.open(Screen.SeriesDetail(s.id)) } } }
                    }
                } }
            }
        }
    }
    menu?.let { c -> TvMenu(c.name, channelActions(c, user.favorites, graph, nav)) { menu = null } }
    title?.let { (key, name) -> TvMenu(name, listOf(listAction(key, user.favorites, graph))) { title = null } }
}

/** Ein Textfeld als eigenes Fenster: oben, was schon dasteht, darunter die Tasten. */
@Composable
fun TvTextDialog(title: String, initial: String, onClose: () -> Unit, secret: Boolean = false, max: Int = 200, address: Boolean = false, digits: Boolean = false, done: String = "Fertig", onDone: (String) -> Unit) {
    var text by remember { mutableStateOf(initial) }
    var upper by remember { mutableStateOf(!secret && !address && initial.isEmpty()) }
    var signs by remember { mutableStateOf(false) }
    fun add(s: String) { if (digits && !s.all { it in '0'..'9' }) return; if (text.length + s.length <= max) text += s; if (!secret) upper = false }
    TvDialog(if (digits) "t/00" else "t/q", onClose, 620.dp) {
        Column(Modifier.typing({ add(if (upper) it.uppercase() else it.toString()) }) { text = text.dropLast(1) }, Arrangement.spacedBy(6.dp)) {
            // Hier steht auch, wenn etwas an der letzten Eingabe nicht stimmte.
            Text(title, Modifier.announced(), style = MaterialTheme.typography.titleLarge)
            // Bewusst lesbar: Mit der Fernbedienung vertippt man sich, und Punkte helfen niemandem.
            Box(Modifier.fillMaxWidth().padding(vertical = 8.dp).height(50.dp).border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(12.dp)).padding(horizontal = 16.dp), Alignment.CenterStart) {
                Text(text + "│", style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.StartEllipsis, modifier = Modifier.semantics { contentDescription = "Eingabe: $text" })
            }
            val rows = if (digits) listOf("1234567890") else if (signs) listOf("1234567890", "!@#$%&*()=", "+-_/\\?:;'\"", ".,<>[]{}|~") else listOf("1234567890", "qwertzuiop", "asdfghjklö", "yxcvbnmäü.")
            rows.forEachIndexed { y, line ->
                // Feste Namen nach Platz: Beim Umschalten auf Zeichen oder Grossbuchstaben bleibt der Fokus stehen.
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { line.forEachIndexed { x, c -> val s = if (upper) c.uppercase() else c.toString(); KeyCap(if (y == 1 && x == 0) "t/q" else "t/$y$x", s) { add(s) } } }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (digits) { KeyCap("t/weg", "Löschen", 1.4f, R.drawable.ic_backspace) { text = text.dropLast(1) }; return@Row }
                KeyCap("t/gross", "ABC", 1.4f, on = upper) { upper = !upper; signs = false }
                KeyCap("t/zeichen", if (signs) "abc" else "?!#", 1.4f, on = signs) { signs = !signs }
                if (address) { KeyCap("t/:", ":") { add(":") }; KeyCap("t//", "/") { add("/") }; KeyCap("t/http", "http://", 2f) { add("http://") } } else KeyCap("t/leer", "Leerzeichen", 3f) { add(" ") }
                KeyCap("t/weg", "Löschen", 1.4f, R.drawable.ic_backspace) { text = text.dropLast(1) }
            }
            TvButton(done, "fertig", Modifier.fillMaxWidth().padding(top = 10.dp), enabled = text.isNotBlank()) { onDone(text.trim()) }
        }
    }
}
