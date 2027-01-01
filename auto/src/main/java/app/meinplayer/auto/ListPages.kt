package app.meinplayer.auto

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.coerceAtMost
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.meinplayer.draht.Area
import app.meinplayer.draht.Channel
import app.meinplayer.draht.Draht
import app.meinplayer.draht.Channels
import app.meinplayer.draht.Episode
import app.meinplayer.draht.Episodes
import app.meinplayer.draht.Group
import app.meinplayer.draht.Show
import kotlinx.coroutines.delay

private fun Modifier.page() = fillMaxSize().safeDrawingPadding().padding(start = Gap, end = Gap, top = Gap)
/** Schmaler ist eine Anzeige nur hochkant. */
private val Narrow = 600.dp
/** Unten rollen die Listen bis an den Rand. */
private val Below = PaddingValues(bottom = Gap)

// ---- Serien, Filme, Auf dem Handy ----

@Composable
internal fun RowsPage(session: Session) = Column(Modifier.page(), Arrangement.spacedBy(16.dp)) {
    val lists = session.lists; val rows = lists.rows.value
    Header(when (lists.area) { Area.SERIES -> "Serien"; Area.MOVIES -> "Filme"; Area.PHONE -> "Auf dem Handy" }, session::back)
    val state = rememberLazyListState()
    if (rows == null || rows.rows.isEmpty()) Empty(lists.rows, rows?.text) { lists.rows(lists.area) }
    else LazyColumn(Modifier.fillMaxSize(), state, Below, verticalArrangement = Arrangement.spacedBy(Gap)) {
        items(rows.rows, { it.title }) { row ->
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Words(row.title, bold = true)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(Gap)) {
                    items(row.items, { it.key }) { item ->
                        Column(Modifier.width(144.dp).clip(RoundedCornerShape(16.dp)).clickable(role = Role.Button) { session.open(item) }, Arrangement.spacedBy(8.dp)) {
                            Cover(lists, item.key, item.title, item.picture, Modifier.fillMaxWidth().aspectRatio(2 / 3f), item.fraction)
                            Words(item.title, lines = 2)
                        }
                    }
                }
            }
        }
    }
}

// ---- Film ----

@Composable
internal fun MoviePage(session: Session) = Column(Modifier.page().padding(bottom = Gap), Arrangement.spacedBy(Gap)) {
    val slot = session.lists.movie; val film = slot.value
    Header(film?.item?.title.orEmpty(), session::back)
    if (film == null || film.text != null) Empty(slot, film?.text) { slot.refresh() }
    else BoxWithConstraints { val most = minOf(260.dp, maxWidth * .35f); Row(Modifier.fillMaxSize(), Arrangement.spacedBy(Gap)) {
        BoxWithConstraints(Modifier.fillMaxHeight()) { Cover(session.lists, film.item.key, film.item.title, film.item.picture, Modifier.width((maxHeight * 2 / 3).coerceAtMost(most)).aspectRatio(2 / 3f), film.item.fraction) }
        Column(Modifier.weight(1f).fillMaxHeight(), Arrangement.spacedBy(16.dp)) {
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), Arrangement.spacedBy(12.dp)) {
                film.line?.let { Words(it, color = accentText, lines = 2) }
                film.plot?.let { Words(it, Modifier.widthIn(max = 900.dp), Bright, lines = 4) }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(Gap), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                if (film.at < 60_000) CarButton("Abspielen", Modifier.widthIn(min = 200.dp), light = true, big = true) { session.start(film, false) }
                else {
                    CarButton("Weiter bei ${film.at / 60_000} Min.", light = true, big = true) { session.start(film, false) }
                    CarButton("Von vorne", big = true) { session.start(film, true) }
                }
            }
        }
    } }
}

// ---- Serie ----

@Composable
internal fun SeriesPage(session: Session) = Column(Modifier.page(), Arrangement.spacedBy(16.dp)) {
    val slot = session.lists.series; val all = slot.value; val id = all?.item?.key.orEmpty().number
    // Schon die gewünschte: Rasche Tipps zählen so von dort weiter. Kam sie nicht an, gilt wieder die, die dasteht.
    val season = session.lists.season?.takeIf { !slot.failed } ?: all?.season
    val seasons: (@Composable () -> Unit)? = if (all == null || all.text != null || all.seasons.isEmpty()) null else ({
            val i = all.seasons.indexOf(season)
            if (all.seasons.size > 1) SignButton(Sign.MINUS, "Vorige Staffel", enabled = i > 0) { session.lists.series(id, all.seasons[i - 1]) }
            Words(if (season == 0) "Extras" else "Staffel $season", bold = true)
            if (all.seasons.size > 1) SignButton(Sign.PLUS, "Nächste Staffel", enabled = i in 0 until all.seasons.lastIndex) { session.lists.series(id, all.seasons[i + 1]) }
    })
    // Hochkant bliebe neben den Staffeln vom Titel nur der Anfang: Dann stehen sie darunter.
    BoxWithConstraints { if (maxWidth < Narrow) Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Header(all?.item?.title.orEmpty(), session::back); if (seasons != null) Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(Gap), Alignment.CenterVertically) { seasons() }
    } else Header(all?.item?.title.orEmpty(), session::back, end = { seasons?.invoke() }) }
    if (slot.failed && session.lists.season != null) Words("Das hat gerade nicht geklappt. Versuch es nochmals.", color = accentText, lines = 2)
    if (all == null || all.text != null || all.episodes.isEmpty()) Empty(slot, all?.text) { slot.refresh() }
    else if (season != all.season) Box(Modifier.fillMaxSize(), Alignment.Center) { Turning() } else EpisodeList(session, all)
}

@Composable
private fun EpisodeList(session: Session, all: Episodes) {
    val id = all.item.key.number
    // Öffnet immer bei der Folge, bei der es weiterginge; beim Blättern oben.
    val at = "${all.item.key} ${all.season} ${all.from}"
    var seen by remember { mutableStateOf(at) }
    val state = remember { LazyListState(maxOf(0, all.episodes.indexOfFirst { it.key == all.next }) + if (all.from > 0) 1 else 0) }
    LaunchedEffect(at) { if (seen != at) { seen = at; state.scrollToItem(0) } }
    LazyColumn(Modifier.fillMaxSize(), state, Below, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (all.from > 0) item { CarButton("Frühere Folgen", Modifier.fillMaxWidth()) { session.lists.series(id, all.season, maxOf(0, all.from - Draht.EPISODES)) } }
        items(all.episodes, { it.key }) { EpisodeRow(it, it.key == all.next) { session.start(all.item, it) } }
        if (all.more) item { CarButton("Weitere Folgen", Modifier.fillMaxWidth()) { session.lists.series(id, all.season, all.from + all.episodes.size) } }
        if (all.phone) item { Words("Hier steht nur, was auf dem Handy liegt.", color = Soft, lines = 2) }
    }
}

@Composable
private fun EpisodeRow(e: Episode, next: Boolean, onClick: () -> Unit) = Row(
    Modifier.fillMaxWidth().heightIn(min = 88.dp).tile(next).clickable(role = Role.Button, onClick = onClick).padding(20.dp, 10.dp), Arrangement.spacedBy(16.dp), Alignment.CenterVertically,
) {
    Words("${e.number}", Modifier.widthIn(min = 44.dp), if (next) accentText else Soft, bold = true)
    Column(Modifier.weight(1f), Arrangement.spacedBy(8.dp)) {
        Words(e.title, color = if (e.seen) Soft else Bright, lines = 2)
        e.fraction?.let { Meter(it, Modifier.fillMaxWidth()) }
    }
    e.line?.let { Words(it, Modifier.widthIn(max = 180.dp), Soft) }
    if (e.seen) Glyph(Sign.SEEN, Soft, 24.dp) else if (next) Glyph(Sign.PLAY, accentText, 28.dp)
}

// ---- Live-TV ----

@Composable
internal fun LivePage(session: Session) = BoxWithConstraints(Modifier.page()) {
    val lists = session.lists; val slot = lists.channels; val all = slot.value
    // Die Gruppen bleiben stehen, während die Sender einer anderen noch unterwegs sind.
    var groups by remember { mutableStateOf(all?.groups.orEmpty()) }
    if (all != null && all.groups != groups) groups = all.groups
    val chosen = lists.group ?: all?.group
    val name: @Composable () -> Unit = { Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) { SignButton(Sign.BACK, "Zurück", onClick = session::back); Words("Live-TV", size = 30.sp, bold = true) } }
    val group: @Composable (Group, Modifier) -> Unit = { g, m ->
        Box(m.heightIn(min = Touch).tile(g.id == chosen).clickable(role = Role.Button) { lists.channels(g.id) }.padding(16.dp, 8.dp), Alignment.CenterStart) { Words(g.title, color = if (g.id == chosen) accentText else Soft, bold = g.id == chosen, lines = 2) }
    }
    val channels: @Composable () -> Unit = { if (all == null || all.channels.isEmpty()) Empty(slot, all?.text) { lists.channels() } else ChannelList(session, all) }
    // Hochkant stehen die Gruppen über den Sendern, sonst bliebe von deren Namen nur der Anfang.
    // Die Sender stehen dabei an derselben Stelle im Code: Ändert sich die Breite, bleibt man in der Liste, wo man war.
    val narrow = maxWidth < Narrow
    Column(Modifier.fillMaxSize(), Arrangement.spacedBy(16.dp)) {
        if (narrow) {
            name()
            if (groups.isNotEmpty()) LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) { items(groups, { it.id }) { g -> group(g, Modifier.widthIn(min = Main, max = 232.dp)) } }
        }
        Row(Modifier.weight(1f).fillMaxWidth(), Arrangement.spacedBy(Gap)) {
            if (!narrow) Column(Modifier.width(232.dp).fillMaxHeight(), Arrangement.spacedBy(16.dp)) {
                name()
                LazyColumn(Modifier.weight(1f), rememberLazyListState(), Below, verticalArrangement = Arrangement.spacedBy(12.dp)) { items(groups, { it.id }) { g -> group(g, Modifier.fillMaxWidth()) } }
            }
            Box(Modifier.weight(1f).fillMaxHeight()) { channels() }
        }
    }
}

@Composable
private fun ChannelList(session: Session, all: Channels) {
    val lists = session.lists
    val state = rememberSaveable(all.group, saver = LazyListState.Saver) { LazyListState() }
    val now by produceState(System.currentTimeMillis() / 1000) { while (true) { delay(15_000); value = System.currentTimeMillis() / 1000 } }
    LazyColumn(Modifier.fillMaxSize(), state, Below, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        all.text?.let { item { Words(it, color = Soft, lines = 3) } }
        items(all.channels, { it.key }) { c -> ChannelRow(lists, c, now) { session.start(c) } }
        if (all.more) item { CarButton("Mehr anzeigen", Modifier.fillMaxWidth()) { lists.moreChannels() } }
    }
}

internal fun Show.fraction(now: Long) = if (end > start && now in start..end) (now - start).toFloat() / (end - start) else null

@Composable
private fun ChannelRow(lists: Lists, c: Channel, now: Long, onClick: () -> Unit) = Row(
    Modifier.fillMaxWidth().heightIn(min = 88.dp).tile().clickable(role = Role.Button, onClick = onClick).padding(16.dp, 10.dp), Arrangement.spacedBy(20.dp), Alignment.CenterVertically,
) {
    Box(Modifier.size(88.dp, 64.dp).clip(RoundedCornerShape(12.dp)).background(light(c.name).second), Alignment.Center) {
        Picture(lists, c.key, c.picture, Modifier.fillMaxSize().padding(6.dp), ContentScale.Fit) { Words(c.name.split(' ').mapNotNull { it.firstOrNull() }.joinToString("").take(3), bold = true) }
    }
    Column(Modifier.weight(1f), Arrangement.spacedBy(4.dp)) {
        Words(c.name, bold = true)
        c.now?.let { Words("Jetzt: ${it.title}"); it.fraction(now)?.let { f -> Meter(f, Modifier.fillMaxWidth().padding(vertical = 2.dp), 4.dp) } }
        c.next?.let { Words("Danach: ${it.title}", color = Soft) }
    }
}
