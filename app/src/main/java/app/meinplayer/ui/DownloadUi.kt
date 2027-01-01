package app.meinplayer.ui

import androidx.compose.foundation.border
import android.content.Context
import android.net.Uri
import androidx.activity.compose.LocalActivity
import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import app.meinplayer.MainActivity
import app.meinplayer.R
import app.meinplayer.appGraph
import app.meinplayer.core.Episode
import app.meinplayer.core.Movie
import app.meinplayer.core.MovieDetails
import app.meinplayer.core.Names
import app.meinplayer.core.Quality
import app.meinplayer.core.Series
import app.meinplayer.data.Library
import app.meinplayer.data.Progress
import app.meinplayer.data.guarded
import app.meinplayer.downloads.Download
import app.meinplayer.downloads.DownloadKeeper
import app.meinplayer.downloads.Downloads
import app.meinplayer.downloads.Downloads.Answer
import app.meinplayer.downloads.Downloads.Entry
import app.meinplayer.downloads.Downloads.State
import app.meinplayer.downloads.Stage
import app.meinplayer.playback.Playable
import app.meinplayer.playback.episodeName
import app.meinplayer.rememberToast
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

// Alles, was man von den Downloads sieht. Ist der Schalter dafür aus, gibt es sie nicht, und nichts hiervon erscheint.

/** Zahl und Einheit bleiben zusammen, auch wo die Zeile umbricht. */
private fun size(bytes: Long) = DownloadKeeper.size(bytes).replace(' ', '\u00A0')
/** Ab hier lohnt sich vorher ein Blick auf Grösse und Speicher. Eine gewöhnliche Folge liegt darunter. */
private const val LARGE = 2_000_000_000L
/** Nennt der Anbieter keine Bitrate, rechnet die App mit 5 Mbit/s. Das entscheidet nur, ob sie nachfragt; als Grösse steht es nirgends. */
private fun guess(secs: Int?, usual: Int) = (secs?.takeIf { it > 0 } ?: usual) * 625_000L

// ---- Das Zeichen ----

/** Wie es darum steht, in zwei Wörtern. In Zehnerschritten: Wer es sich vorlesen lässt, will nicht jedes Prozent hören. */
private fun Entry?.words() = when (this?.state) {
    null -> "Nicht geladen"
    State.WAITING -> "Wartet"
    State.RUNNING -> if (total == null) "Lädt" else "Lädt, ${(fraction * 10).toInt() * 10} Prozent"
    State.PAUSED -> if (item.stage == Stage.PAUSED) "Angehalten" else "Wartet"
    State.DONE -> "Geladen"
    State.FAILED -> "Hat nicht geklappt"
}

/** Laden, wartet, Ring mit Fortschritt, fertig, Problem: jedes mit eigener Form, nicht nur in anderer Farbe. */
@Composable
private fun Sign(entry: Entry?, size: Dp = 24.dp) = Box(Modifier.size(size), Alignment.Center) {
    val state = entry?.state
    val inner = Modifier.size(size * 0.58f)
    if (state == State.RUNNING || state == State.PAUSED && entry.fraction > 0f) {
        if (state == State.RUNNING && entry.total == null) Spinner(Modifier.fillMaxSize(), MaterialTheme.colorScheme.primary, 2.5.dp)
        else CircularProgressIndicator({ entry.fraction }, Modifier.fillMaxSize(), if (state == State.RUNNING) MaterialTheme.colorScheme.primary else Color.White.copy(alpha = 0.7f), 2.5.dp, Color.White.copy(alpha = 0.22f), gapSize = 0.dp)
        AppIcon(if (state == State.RUNNING) R.drawable.ic_download else if (entry.item.stage == Stage.PAUSED) R.drawable.ic_pause else R.drawable.ic_schedule, null, inner, Color.White)
        return@Box
    }
    AppIcon(
        when (state) {
            null -> R.drawable.ic_download
            State.DONE -> R.drawable.ic_downloaded
            State.FAILED -> R.drawable.ic_error
            State.PAUSED -> if (entry.item.stage == Stage.PAUSED) R.drawable.ic_pause else R.drawable.ic_schedule
            else -> R.drawable.ic_schedule
        },
        null, Modifier.fillMaxSize(), if (state == State.FAILED) MaterialTheme.colorScheme.error else Color.White,
    )
}

/** Der Stand dazu; null, solange es nicht bestellt ist. */
@Composable
private fun Downloads.rememberEntry(item: Playable): Entry? = key(item.key) { list.rememberPart { all -> all.firstOrNull { it.item.matches(item) } }.value }

/** Tippen bestellt oder erklärt, wie es steht. Gehört zu [look], das nur aussehen muss. */
@Composable
private fun Mark(d: Downloads, item: Playable, wish: () -> Wish, look: @Composable (Entry?, () -> Unit) -> Unit) {
    val entry = d.rememberEntry(item)
    var ordering by remember { mutableStateOf<Wish?>(null) }
    var looking by remember { mutableStateOf<String?>(null) }
    val delete = rememberDelete(d)
    look(entry) { if (entry == null) ordering = wish() else looking = entry.item.id }
    ordering?.let { Order(d, it) { ordering = null } }
    looking?.let { EntrySheet(d, it, elsewhere = true, delete) { looking = null } }
}

/** @param wide als ganze Zeile mit Text, wo neben den anderen Knöpfen kein Platz bleibt */
@Composable
internal fun FilmMark(movie: Movie, library: Library, details: MovieDetails?, wide: Boolean, modifier: Modifier) {
    val d = appGraph().downloads ?: return
    Mark(d, Playable.Film(movie), { filmWish(d, movie, library, details) }) { entry, onClick ->
        if (wide) Labelled(if (entry == null) "Herunterladen" else entry.words(), modifier, entry, onClick)
        else FilledTonalIconButton(
            onClick, modifier.size(48.dp).border(1.dp, Rim, CircleShape).semantics { contentDescription = if (entry == null) "Film herunterladen" else "Download"; if (entry != null) stateDescription = entry.words() },
            colors = IconButtonDefaults.filledTonalIconButtonColors(Glass, Color.White),
        ) { Sign(entry) }
    }
}

@Composable
private fun Labelled(text: String, modifier: Modifier, entry: Entry?, onClick: () -> Unit, enabled: Boolean = true) =
    Button(onClick, modifier.fillMaxWidth().heightIn(min = 48.dp), enabled, colors = glassButton(), contentPadding = PaddingValues(horizontal = 16.dp)) {
        Sign(entry, 20.dp); Spacer(Modifier.width(10.dp)); Text(text, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }

/** Auf dem Bild einer Folge, mit dunklem Grund wie die Marke daneben. */
@Composable
internal fun EpisodeMark(series: Series, e: Episode, all: List<Episode>, modifier: Modifier) {
    val d = appGraph().downloads ?: return
    Mark(d, Playable.Show(series, e, all), { episodesWish(d, series, listOf(e), all) }) { entry, onClick ->
        IconButton(onClick, modifier.size(48.dp).semantics { contentDescription = if (entry == null) "Folge ${e.number} herunterladen" else "Download von Folge ${e.number}"; if (entry != null) stateDescription = entry.words() }) {
            Box(Modifier.size(32.dp).background(Color.Black.copy(alpha = 0.72f), CircleShape), Alignment.Center) { Sign(entry, if (entry?.state == State.RUNNING || entry?.state == State.PAUSED) 24.dp else 20.dp) }
        }
    }
}

/** Für die nächste Reise: ein Tipp statt drei. Solange die Folgen noch nicht da sind, hält der Knopf nur seinen Platz. */
@Composable
internal fun NextMarks(series: Series, all: List<Episode>, loading: Boolean, modifier: Modifier) {
    val graph = appGraph()
    val d = graph.downloads ?: return
    val user by graph.user.data.whileSeen()
    val here by d.list.rememberPart { l -> l.map { it.item.id } }
    val next = remember(all, here, user.progress) { d.coming(series, all) }
    if (next.isEmpty() && !loading) return
    val more = here.isNotEmpty() && remember(all, here) { d.list.value.any { e -> all.any { e.item.matches(Playable.Show(series, it, all)) } } }
    var ordering by remember { mutableStateOf<Wish?>(null) }
    val n = if (loading) 3 else next.size
    Labelled(if (more) (if (n == 1) "Eine weitere Folge laden" else "Weitere $n Folgen laden") else if (n == 1) "Nächste Folge laden" else "Nächste $n Folgen laden", modifier, null, { ordering = episodesWish(d, series, next, all) }, !loading)
    ordering?.let { Order(d, it) { ordering = null } }
}

// ---- Bestellen ----

/** @param bytes so gross ungefähr; null, wenn es der Anbieter nicht verrät  @param guess entscheidet nur, ob vorher ein Blick auf den Speicher nötig ist */
private class Choice(val quality: Quality?, val bytes: Long?, val guess: Long, val more: (suspend () -> Long?)? = null, val add: (Boolean) -> Answer)
private class Wish(val title: String, val text: String?, val count: Int, val choices: List<Choice>)

private fun filmWish(d: Downloads, movie: Movie, library: Library, details: MovieDetails?): Wish {
    fun choice(m: Movie, known: MovieDetails?, more: (suspend () -> MovieDetails?)?): Choice {
        var found = known
        return Choice(m.quality, known?.bytes, known?.bytes ?: guess(known?.durationSecs, 2 * 3600), more?.let { { it().also { x -> found = x ?: found }?.bytes } }) { parent -> d.add(m.copy(extension = found?.extension ?: m.extension, genre = found?.genre ?: m.genre), parent) }
    }
    val own = choice(movie, details, null)
    // Denselben Film in anderer Qualität führen Anbieter als eigenen Titel. Ohne Jahr könnte es auch ein ganz anderer sein.
    val name = Names.film(movie.name)
    val others = if (movie.year == null) emptyList() else library.movies.filter { it.id != movie.id && it.year == movie.year && it.quality != movie.quality && Names.film(it.name) == name }.distinctBy { it.quality }
    return Wish(movie.name, null, 1, (listOf(own) + others.map { m -> choice(m, d.details(m.id)) { d.fetchDetails(m.id) } }).sortedByDescending { it.quality?.rank ?: -1 })
}

private fun episodesWish(d: Downloads, series: Series, list: List<Episode>, all: List<Episode>): Wish {
    val bytes = list.map { it.bytes }.takeIf { l -> l.all { it != null } }?.sumOf { it!! }
    val text = if (list.size == 1) list.first().let { "${episodeName(it.season, it.number)} · ${it.title}" } else list.joinToString("\n") { "${episodeName(it.season, it.number)} · ${it.title}" }
    return Wish(series.name, text, list.size, listOf(Choice(null, bytes, bytes ?: list.sumOf { guess(it.durationSecs, 45 * 60) }) { parent -> d.add(series, list, all, parent) }))
}

/** Vom Tipp bis zur Bestellung: zuerst die Eltern, dann nur wenn nötig ein Blick auf Grösse und Speicher. */
@Composable
private fun Order(d: Downloads, wish: Wish, onClose: () -> Unit) {
    var parent by remember { mutableStateOf(false) }
    val locked = remember { d.needsParent }
    if (locked && !parent) return PinSheet("Eltern-PIN", onClose) { parent = true }
    val toast = rememberToast()
    val activity = LocalActivity.current as? MainActivity
    val nav: NavViewModel = viewModel()
    fun order(c: Choice) {
        val answer = c.add(parent)
        toast(when (answer) {
            Answer.DONE -> later(d, wish.count)
            Answer.ALREADY -> "Das ist schon bei deinen Downloads."
            Answer.PARENTS -> "Das dürfen nur deine Eltern laden."
            Answer.UNSUPPORTED -> "Das lässt sich leider nicht laden, nur direkt schauen."
        })
        onClose()
        if (answer == Answer.DONE) activity?.askToNotify()
    }
    // Der Speicher kann einen Augenblick brauchen. Bis er antwortet, erscheint nichts, statt dass Zahlen nachrutschen.
    val room by produceState<Result<Downloads.Room?>?>(null) { value = Result.success(withContext(Dispatchers.IO) { d.room() }) }
    val free = room ?: return
    val space = free.getOrNull()
    val paid = remember { !d.book.value.wifiOnly && d.net.value.let { it.online && it.metered } }
    val single = wish.choices.singleOrNull()
    if (single != null && !paid && single.guess < LARGE && (space == null || single.guess <= space.usable)) return LaunchedEffect(Unit) { order(single) }
    OrderSheet(d, wish, space, paid, onClose, { onClose(); if (nav.stack.lastOrNull() != Screen.Downloads) nav.open(Screen.Downloads) }) { order(it) }
}

/** Was jetzt geschieht. Wartet es zuerst auf etwas, soll niemand vergeblich auf den Ring schauen. */
private fun later(d: Downloads, count: Int): String {
    val net = d.net.value
    val them = if (count == 1) "Das lädt" else "$count Folgen laden"
    return when {
        !net.online -> "Gemerkt. $them, sobald du wieder Internet hast."
        d.book.value.wifiOnly && (!net.wifi || net.metered) -> "Gemerkt. $them, sobald du im WLAN bist."
        count == 1 -> "Wird geladen. Du findest es bei deinen Downloads."
        else -> "$count Folgen werden geladen. Du findest sie bei deinen Downloads."
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Sheet(title: String, onClose: () -> Unit, content: @Composable ColumnScope.() -> Unit) = GlassSheet(onClose, rememberModalBottomSheetState(true)) {
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
        Text(title, Modifier.padding(horizontal = 24.dp, vertical = 4.dp).semantics { heading() }, style = MaterialTheme.typography.titleLarge, maxLines = 3, overflow = TextOverflow.Ellipsis)
        content()
    }
}

@Composable
private fun OrderSheet(d: Downloads, wish: Wish, space: Downloads.Room?, paid: Boolean, onClose: () -> Unit, onRoom: () -> Unit, onOrder: (Choice) -> Unit) {
    val quiet = MaterialTheme.colorScheme.onSurfaceVariant
    var at by remember { mutableIntStateOf(wish.choices.indexOfFirst { it.more == null }) }
    // Wie gross die anderen Fassungen sind, erfährt die App erst, wenn jemand überhaupt die Wahl hat.
    val sizes by produceState(wish.choices.map { it.bytes }) { wish.choices.forEachIndexed { i, c -> if (value[i] == null && c.more != null) guarded { val b = c.more.invoke(); value = value.toMutableList().also { it[i] = b } } } }
    val bytes = sizes[at]
    Sheet(wish.title, onClose) {
        wish.text?.let { Text(it, Modifier.padding(horizontal = 24.dp, vertical = 4.dp), style = MaterialTheme.typography.bodyLarge, color = quiet) }
        if (wish.choices.size > 1) Column(Modifier.padding(vertical = 8.dp).selectableGroup()) {
            wish.choices.forEachIndexed { i, c ->
                Row(Modifier.fillMaxWidth().selectable(i == at, role = Role.RadioButton) { at = i }.heightIn(min = 52.dp).padding(horizontal = 24.dp), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
                    RadioButton(i == at, null)
                    Text(c.quality?.label ?: "Normale Qualität", Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                    sizes[i]?.let { Text("etwa ${size(it)}", style = MaterialTheme.typography.bodyMedium, color = quiet) }
                }
            }
        }
        val full = space != null && (bytes ?: 0) > space.usable
        Text(
            listOfNotNull(if (bytes != null) "Etwa ${size(bytes)}" else "Wie gross es ist, zeigt sich beim Laden", space?.let { "${size(it.free)} frei" }).joinToString("  ·  "),
            Modifier.padding(horizontal = 24.dp, vertical = 6.dp), style = MaterialTheme.typography.bodyLarge,
        )
        if (full) Text("Dafür ist zu wenig Platz. Lösche zuerst etwas.", Modifier.padding(horizontal = 24.dp), style = MaterialTheme.typography.bodyMedium, color = quiet)
        else if (paid) Text("Du bist nicht im WLAN. Das braucht dein Datenvolumen.", Modifier.padding(horizontal = 24.dp), style = MaterialTheme.typography.bodyMedium, color = quiet)
        // Liegt gar nichts da, was man löschen könnte, führte der Weg dorthin ins Leere.
        val something = remember { d.list.value.isNotEmpty() }
        Button({ if (full) onRoom() else onOrder(wish.choices[at]) }, Modifier.padding(24.dp, 16.dp, 24.dp, 0.dp).fillMaxWidth().heightIn(min = 56.dp), enabled = !full || something) {
            Text(if (!full) (if (wish.count == 1) "Herunterladen" else "${wish.count} Folgen laden") else if (something) "Platz schaffen" else "Zu wenig Platz", style = MaterialTheme.typography.titleMedium)
        }
    }
}

// ---- Ansehen, anhalten, löschen ----

/** Löschen lässt sich rückgängig machen. Kinder brauchen dafür die Eltern. */
@Composable
private fun rememberDelete(d: Downloads): (Collection<String>, String) -> Unit {
    var pending by remember { mutableStateOf<Pair<Collection<String>, String>?>(null) }
    val time = LocalAccessibilityManager.current
    // Wer die App vorgelesen bekommt, braucht länger bis zum Knopf.
    fun go(ids: Collection<String>, title: String, parent: Boolean) = d.discard(ids, title, parent, time?.calculateRecommendedTimeoutMillis(UNDO, containsText = true, containsControls = true) ?: UNDO)
    pending?.let { (ids, title) -> PinSheet("Eltern-PIN", { pending = null }) { pending = null; go(ids, title, true) } }
    return { ids, title -> if (go(ids, title, false) == Answer.PARENTS) pending = ids to title }
}
private const val UNDO = 8_000L

private val Download.name get() = episode?.let { "$title, ${episodeName(it.season, it.number)}" } ?: title

private fun Entry.status(): String = when (state) {
    State.WAITING -> "Wartet, bis es an der Reihe ist"
    State.RUNNING -> listOfNotNull(if (have == 0L) "Beginnt gerade" else "Lädt gerade, ${amount()}", why).joinToString("\n")
    State.PAUSED -> why ?: "Angehalten"
    State.DONE -> "Geladen, ${size(have)}. Du kannst es auch ohne Internet schauen."
    State.FAILED -> "Das hat nicht geklappt. ${why.orEmpty()}".trim()
}
private fun Entry.amount() = total?.let { "${size(have)} von ${size(it)}" } ?: size(have)

/** @param elsewhere von der Seite eines Titels aus: Dann führt ein Weg zu allen */
@Composable
private fun EntrySheet(d: Downloads, id: String, elsewhere: Boolean, onDelete: (Collection<String>, String) -> Unit, onClose: () -> Unit) {
    val child by appGraph().user.family.rememberPart { it.active.child }
    val entry = d.list.rememberPart { l -> l.firstOrNull { it.item.id == id } }.value ?: return LaunchedEffect(Unit) { onClose() }
    val first = d.list.rememberPart { l -> l.firstOrNull { it.item.stage == Stage.OPEN }?.item?.id == id }.value
    val nav: NavViewModel = viewModel()
    val item = entry.item
    Sheet(item.title, onClose) {
        if (item.episode != null) Text(item.subtitle.orEmpty(), Modifier.padding(horizontal = 24.dp), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(entry.status(), Modifier.padding(horizontal = 24.dp, vertical = 8.dp), style = MaterialTheme.typography.bodyLarge)
        if (entry.state != State.DONE && entry.fraction > 0f) Bar(entry.fraction, Modifier.padding(24.dp, 4.dp, 24.dp, 12.dp).clip(CircleShape), Color.White.copy(alpha = 0.16f))
        @Composable fun line(@DrawableRes icon: Int, text: String, action: () -> Unit) = Row(
            Modifier.fillMaxWidth().clickable(role = Role.Button) { onClose(); action() }.padding(horizontal = 24.dp, vertical = 16.dp), Arrangement.spacedBy(16.dp), Alignment.CenterVertically,
        ) { AppIcon(icon, null, tint = MaterialTheme.colorScheme.onSurfaceVariant); Text(text, style = MaterialTheme.typography.bodyLarge) }
        // Die Reihenfolge und das Anhalten gehören den Grossen. Ein Kind sieht, wie es steht.
        if (!child) when (item.stage) {
            Stage.OPEN -> {
                if (!first && entry.state != State.RUNNING) line(R.drawable.ic_up, "Als Nächstes laden") { d.first(id) }
                line(R.drawable.ic_pause, "Anhalten") { d.pause(id) }
            }
            Stage.PAUSED -> line(R.drawable.ic_download, "Weiterladen") { d.resume(id) }
            Stage.FAILED -> line(R.drawable.ic_refresh, "Nochmal versuchen") { d.retry(id) }
            Stage.DONE -> Unit
        }
        line(R.drawable.ic_delete, if (entry.state == State.DONE) "Löschen" else "Nicht mehr laden") { onDelete(listOf(id), item.name) }
        if (elsewhere) line(R.drawable.ic_list, "Alle Downloads") { nav.open(Screen.Downloads) }
    }
}

/** Eben gelöscht: Ein Tipp holt es zurück. Steht über der Leiste, wo der Daumen schon ist. */
@Composable
internal fun Undo() {
    val graph = appGraph()
    val d = graph.downloads ?: return
    val bin by d.bin.collectAsStateWithLifecycle()
    val who by graph.user.family.rememberPart { it.active.id }
    val now = bin?.takeIf { it.owner == who }
    // Beim Verschwinden soll noch dastehen, was dastand.
    var last by remember { mutableStateOf<Downloads.Bin?>(null) }
    if (now != null && last != now) last = now
    AnimatedVisibility(now != null, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
        Row(
            Modifier.widthIn(max = 560.dp).fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainerHigh, RoundedCornerShape(RoundCard)).padding(start = 16.dp, end = 4.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("„${last?.title}“ gelöscht", Modifier.weight(1f).padding(vertical = 8.dp).semantics { liveRegion = LiveRegionMode.Polite }, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            TextButton(d::undo, Modifier.heightIn(min = 48.dp)) { Text("Rückgängig") }
        }
    }
}

// ---- Die Seite ----

/** Oben, was gerade lädt, darunter alles, was auch ohne Internet geht. */
@Composable
fun DownloadsScreen(nav: NavViewModel) {
    val graph = appGraph()
    val d = graph.downloads ?: return
    val list by d.list.collectAsStateWithLifecycle()
    val user by graph.user.data.whileSeen()
    val child by graph.user.family.rememberPart { it.active.child }
    val net by d.net.collectAsStateWithLifecycle()
    val quiet = MaterialTheme.colorScheme.onSurfaceVariant
    val toast = rememberToast()
    val delete = rememberDelete(d)
    var looking by remember { mutableStateOf<String?>(null) }
    val open = remember(list) { list.filter { it.state != State.DONE }.sortedBy { if (it.state == State.RUNNING) 0 else when (it.item.stage) { Stage.OPEN -> 1; Stage.PAUSED -> 2; else -> 3 } } }
    val done = remember(list) { list.filter { it.state == State.DONE } }
    val films = remember(done) { done.filter { it.item.movie != null }.sortedByDescending { it.item.doneAt } }
    val shows = remember(done) { done.filter { it.item.episode != null }.groupBy { it.item.series!!.name }.map { (name, l) -> name to l.sortedWith(compareBy({ it.item.episode!!.season }, { it.item.episode!!.number })) } }
    val free by produceState<Long?>(null, done.size) { value = withContext(Dispatchers.IO) { d.room()?.free } }
    fun play(e: Entry) { d.playable(e.item.id)?.let { graph.player.play(it) } ?: toast("Das ist gerade nicht zu finden. Vielleicht fehlt der Speicher.") }

    looking?.let { EntrySheet(d, it, elsewhere = false, delete) { looking = null } }
    if (list.isEmpty()) return Box(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), Alignment.TopCenter) {
        val locked = child && d.needsParent
        Message(
            R.drawable.ic_download, "Noch nichts geladen",
            if (locked) "Such dir einen Film oder eine Folge aus und tippe mit deinen Eltern auf den Pfeil nach unten. Danach kannst du auch ohne Internet schauen."
            else "Öffne einen Film oder eine Serie und tippe auf den Pfeil nach unten. Danach kannst du auch ohne Internet schauen, zum Beispiel im Zug.",
            Modifier.padding(top = 24.dp), if (net.online) "Film aussuchen" else null,
        ) { nav.select(Tab.MOVIES) }
    }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = screenPadding()) {
        item(key = "speicher") {
            Text(listOfNotNull("${size(list.sumOf { it.have })} belegt", free?.let { "${size(it)} frei" }).joinToString("  ·  "), Modifier.padding(horizontal = 16.dp, vertical = 4.dp), style = MaterialTheme.typography.bodyMedium, color = quiet)
        }
        if (open.isNotEmpty()) {
            // Warten alle auf dasselbe, steht es einmal oben statt auf jeder Zeile.
            val why = open.takeIf { it.size > 1 }?.map { e -> e.why.takeIf { e.item.stage == Stage.OPEN && e.state == State.PAUSED } }?.distinct()?.singleOrNull()
            item(key = "offen") {
                val some = open.any { it.item.stage == Stage.OPEN }; val paused = open.any { it.item.stage == Stage.PAUSED }
                // Ohne den Pfeil anderer Überschriften: Er verspräche eine weitere Seite.
                Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 16.dp, bottom = 4.dp).heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(if (open.any { it.state == State.RUNNING }) "Lädt" else "Noch nicht geladen", Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.titleLarge)
                    if (!child && open.size > 1 && (some || paused)) TextButton({ if (some) d.pauseAll() else d.resumeAll() }) { Text(if (some) "Alle anhalten" else "Alle weiterladen", color = quietAccent) }
                }
                if (why != null) Text(why, Modifier.padding(start = 16.dp, end = 16.dp, bottom = 8.dp), style = MaterialTheme.typography.bodyMedium, color = quiet)
            }
            items(open, key = { it.item.id }) { e ->
                val item = e.item
                Line(
                    d.art(item), item.title, item.subtitle.takeIf { item.episode != null }, if (why != null) e.amount().takeIf { e.have > 0 } else if (e.state == State.RUNNING && e.have > 0) listOfNotNull(e.amount(), e.why).joinToString("\n") else e.status(), Modifier.animateItem(), "Mehr dazu", { looking = item.id }, error = e.state == State.FAILED,
                    bar = e.fraction.takeIf { it > 0f && e.state != State.FAILED }, active = e.state == State.RUNNING,
                ) {
                    if (!child) when (item.stage) {
                        Stage.OPEN -> ActionIcon(R.drawable.ic_pause, "${item.name} anhalten", tint = quiet) { d.pause(item.id) }
                        Stage.PAUSED -> ActionIcon(R.drawable.ic_download, "${item.name} weiterladen", tint = quiet) { d.resume(item.id) }
                        else -> ActionIcon(R.drawable.ic_refresh, "${item.name} nochmal versuchen", tint = quiet) { d.retry(item.id) }
                    }
                }
            }
        }
        if (films.isNotEmpty()) item(key = "filme") { SectionTitle("Filme") }
        items(films, key = { it.item.id }) { e ->
            val p = user.progress[e.item.key]
            Line(d.art(e.item), e.item.title, null, told(e, p, if (bigLetters) "\n" else "  ·  "), Modifier.animateItem(), "Abspielen", { play(e) }, bar = p?.takeIf { !it.finished }?.fraction?.takeIf { it > 0.01f }) {
                ActionIcon(R.drawable.ic_delete, "${e.item.name} löschen", tint = quiet) { delete(listOf(e.item.id), e.item.name) }
            }
        }
        if (shows.isNotEmpty()) item(key = "serien") { SectionTitle("Serien") }
        shows.forEach { (name, l) ->
            item(key = "serie $name") {
                Line(d.art(l.first().item), name, null, "${if (l.size == 1) "1 Folge" else "${l.size} Folgen"}  ·  ${size(l.sumOf { it.have })}", Modifier.animateItem(), null, null) {
                    if (l.size > 1) ActionIcon(R.drawable.ic_delete, "Alle Folgen von $name löschen", tint = quiet) { delete(l.map { it.item.id }, "$name, ${l.size} Folgen") }
                }
            }
            items(l, key = { it.item.id }) { e ->
                val p = user.progress[e.item.key]
                Line(null, e.item.subtitle.orEmpty(), null, told(e, p, if (bigLetters) "\n" else "  ·  "), Modifier.animateItem(), "Abspielen", { play(e) }, bar = p?.takeIf { !it.finished }?.fraction?.takeIf { it > 0.01f }) {
                    ActionIcon(R.drawable.ic_delete, "${e.item.name} löschen", tint = quiet) { delete(listOf(e.item.id), e.item.name) }
                }
            }
        }
    }
}

private fun Downloads.art(d: Download) = poster(d)?.let { Uri.fromFile(it).toString() }.orEmpty()

/** „Gesehen“ oder wie lange es noch dauert, und wie viel Platz es braucht. */
private fun told(e: Entry, p: Progress?, between: String): String {
    val secs = e.item.durationSecs ?: e.item.episode?.durationSecs
    val time = when { p?.finished == true -> "Gesehen"; p != null && p.positionMs > 30_000 -> "Noch ${minutes(((p.durationMs - p.positionMs) / 1000).toInt().coerceAtLeast(60))}"; else -> secs?.takeIf { it >= 60 }?.let(::minutes) }
    return listOfNotNull(time, size(e.have)).joinToString(between)
}

private val ART = 44.dp

/** Eine Zeile mit Plakat. @param art null bei Folgen: Ihr Plakat steht schon bei der Serie, darum sind sie nur eingerückt */
@Composable
private fun Line(
    art: String?, title: String, second: String?, text: String?, modifier: Modifier, label: String?, onClick: (() -> Unit)?, error: Boolean = false, bar: Float? = null, active: Boolean = false, action: @Composable () -> Unit,
) = Row(
    modifier.fillMaxWidth().then(if (onClick != null) Modifier.clickable(onClickLabel = label, onClick = onClick) else Modifier).heightIn(min = 60.dp).padding(start = 16.dp, end = 4.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically,
) {
    val quiet = MaterialTheme.colorScheme.onSurfaceVariant
    if (art != null) Artwork(art.ifEmpty { null }, title, Modifier.size(ART, ART * 1.5f).clip(RoundedCornerShape(8.dp))) else Spacer(Modifier.width(ART))
    Column(Modifier.weight(1f).padding(horizontal = 16.dp), Arrangement.spacedBy(2.dp)) {
        Text(title, style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
        if (second != null) Text(second, style = MaterialTheme.typography.bodyMedium, color = quiet, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (!text.isNullOrEmpty()) Text(text, style = MaterialTheme.typography.bodyMedium, color = if (error) MaterialTheme.colorScheme.error else quiet, maxLines = 4, overflow = TextOverflow.Ellipsis)
        // Amber heisst: Hier geschieht gerade etwas. Angehalten und Angefangenes bleiben hell.
        if (bar != null) Bar(bar, Modifier.padding(top = 6.dp).clip(CircleShape), Color.White.copy(alpha = 0.16f), if (active) MaterialTheme.colorScheme.primary else Color.White.copy(alpha = 0.6f))
    }
    action()
}

// ---- Wege dorthin ----

/** Die eine Zeile auf der Startseite. @return ob schon etwas da ist, und die Zeile dazu */
@Composable
internal fun downloadLine(onOpen: () -> Unit): Pair<Boolean, @Composable () -> Unit>? {
    val d = appGraph().downloads ?: return null
    // Ohne die laufende Zahl: Sonst baute sich die Startseite beim Laden zweimal je Sekunde neu auf.
    val (done, open, bytes) = d.list.rememberPart { l -> Triple(l.count { it.state == State.DONE }, l.count { it.state != State.DONE }, l.filter { it.state == State.DONE }.sumOf { it.have }) }.value
    val text = when {
        done == 0 && open == 0 -> "Filme und Folgen auch ohne Internet schauen"
        done == 0 -> if (open == 1) "Einer ist unterwegs" else "$open sind unterwegs"
        else -> listOfNotNull("$done Titel", size(bytes), if (open > 0) "$open\u00A0unterwegs" else null).joinToString("  ·  ")
    }
    return (done + open > 0) to {
        Row(
            Modifier.padding(16.dp, 16.dp, 16.dp, 0.dp).fillMaxWidth().clip(RoundedCornerShape(RoundCard)).background(MaterialTheme.colorScheme.surfaceContainer).clickable(role = Role.Button, onClick = onOpen).heightIn(min = 64.dp).padding(start = 16.dp, end = 12.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val quiet = MaterialTheme.colorScheme.onSurfaceVariant
            AppIcon(R.drawable.ic_download, null, Modifier.size(24.dp), quiet)
            Column(Modifier.weight(1f).padding(horizontal = 16.dp)) {
                Text("Downloads", style = MaterialTheme.typography.titleMedium)
                Text(text, style = MaterialTheme.typography.bodyMedium, color = quiet)
            }
            AppIcon(R.drawable.ic_chevron, null, Modifier.size(20.dp), quiet)
        }
    }
}

/** @param retry ohne Netz sinnlos: Dann geht es von selbst weiter */
internal class Offer(val title: String, val text: String, val retry: Boolean)

/** Ohne Internet, oder wenn der Anbieter nicht antwortet: Was auf dem Gerät liegt, geht trotzdem. Null, wenn nichts da ist oder alles geht. */
@Composable
internal fun rememberOffer(error: String?): Offer? {
    val d = appGraph().downloads ?: return null
    val any by d.list.rememberPart { l -> l.any { it.state == State.DONE } }
    val net by d.net.collectAsStateWithLifecycle()
    // Beim Wechsel vom WLAN ins Mobilnetz fehlt das Netz einen Augenblick. Dafür soll nichts aufblitzen.
    val offline by produceState(!net.online, net.online) { if (!net.online && !value) delay(3_000); value = !net.online }
    return when { !any -> null; offline -> Offer("Kein Internet", "Deine Downloads kannst du trotzdem schauen.", false); error != null -> Offer("Laden hat nicht geklappt", "Deine Downloads kannst du trotzdem schauen.", true); else -> null }
}

/** Ersetzt oben die Fehlermeldung. */
@Composable
internal fun OfferBar(offer: Offer, wide: Boolean, onOpen: () -> Unit, onRetry: () -> Unit) {
    val go = @Composable { m: Modifier -> Button(onOpen, m.heightIn(min = 48.dp), colors = glassButton(), contentPadding = PaddingValues(horizontal = 16.dp)) { Text("Downloads", maxLines = 1) } }
    val below = bigLetters && !wide
    // Aufgeklappt beginnt der Text dort, wo auch die Überschrift steht.
    Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainerHigh).padding(if (wide) RAIL + 16.dp else 16.dp, 8.dp, 16.dp, 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).padding(end = 12.dp).semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }) {
                Text(offer.title, style = MaterialTheme.typography.titleSmall)
                Text(offer.text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (offer.retry) ActionIcon(R.drawable.ic_refresh, "Nochmal versuchen", onClick = onRetry)
            if (!below) go(Modifier)
        }
        if (below) go(Modifier.padding(top = 8.dp).fillMaxWidth())
    }
}

/** Statt einer Fehlerseite, wenn beim Start nichts zu holen war. */
@Composable
internal fun OfferPage(offer: Offer, onOpen: () -> Unit, onRetry: () -> Unit) = Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
    Message(R.drawable.ic_download, offer.title, offer.text, action = "Downloads öffnen", onAction = onOpen)
    TextButton(onRetry, Modifier.heightIn(min = 48.dp)) { Text("Nochmal versuchen") }
}

// ---- Einstellungen ----

@Composable
internal fun DownloadSettings() {
    val graph = appGraph()
    val d = graph.downloads ?: return
    val nav: NavViewModel = viewModel()
    val book by d.book.collectAsStateWithLifecycle()
    val all by d.all.rememberPart { l -> l.count { it.state == State.DONE } to l.sumOf { it.have } / 50_000_000 * 50_000_000 }
    val kids by graph.user.family.rememberPart { f -> f.profiles.any { it.child } }
    val gate = rememberParentGate()
    val free by produceState<Long?>(null, all) { value = withContext(Dispatchers.IO) { d.room()?.free } }
    val used = remember(all) { d.all.value.sumOf { it.have } }
    Group("Downloads") {
        Entry("Belegter Speicher", listOfNotNull(if (used == 0L) "Noch nichts geladen" else size(used), free?.let { "${size(it)} frei" }).joinToString("  ·  ")) { nav.open(Screen.Downloads) }
        Toggle("Nur im WLAN laden", "Schont dein Datenvolumen", book.wifiOnly, d::wifiOnly)
        Toggle("Gesehene Folgen löschen", "Von selbst, sobald du eine geladene Folge fertig geschaut hast. Filme bleiben.", book.tidy, d::tidy)
        if (kids) Toggle("Kinder dürfen selbst laden", if (book.kids) "Alles, was für sie freigegeben ist. Löschen geht nur mit Eltern-PIN." else "Laden und Löschen geht nur mit Eltern-PIN.", book.kids) { on -> gate { d.kids(on) } }
    }
}

/** Gefragt wird einmal, gleich nach der ersten Bestellung: Da versteht jeder, wofür es gut ist. Ein Nein ist in Ordnung, geladen wird trotzdem. */
internal fun firstOrder(context: Context) = context.getSharedPreferences("downloads", Context.MODE_PRIVATE).let { p -> !p.getBoolean("gefragt", false).also { p.edit().putBoolean("gefragt", true).apply() } }
