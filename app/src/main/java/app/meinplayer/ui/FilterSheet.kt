package app.meinplayer.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.meinplayer.R
import app.meinplayer.core.search.Counts
import app.meinplayer.core.search.Facet
import app.meinplayer.core.search.Kind
import app.meinplayer.core.search.Sort
import app.meinplayer.data.Library

/** Der Knopf dazu: Die Zahl sagt, wie viel gerade eingestellt ist. */
@Composable
internal fun FilterButton(active: Int, modifier: Modifier = Modifier, onClick: () -> Unit) = Box(modifier) {
    IconButton(onClick, Modifier.size(48.dp).border(1.dp, Hairline, CircleShape).background(if (active > 0) GlassStrong else Glass, CircleShape)) {
        AppIcon(R.drawable.ic_filter, "Filtern und sortieren" + if (active > 0) ", $active eingestellt" else "", tint = Color.White)
    }
    if (active > 0) Box(Modifier.align(Alignment.TopEnd).size(20.dp).background(Color.White, CircleShape).clearAndSetSemantics { }, Alignment.Center) {
        Text("$active", color = MaterialTheme.colorScheme.background, style = MaterialTheme.typography.labelSmall)
    }
}

/** Was eingestellt ist, steht immer da und geht mit einem Tipp wieder weg. Dahinter kommt, was sich gerade anbietet. */
@Composable
internal fun WishChips(pressed: List<Pair<String, Selection>>, handy: List<Pick>, modifier: Modifier = Modifier, onChange: (Selection) -> Unit) {
    if (pressed.isEmpty() && handy.isEmpty()) return
    val state = rememberLazyListState()
    // Neues kommt links dazu und soll zu sehen sein.
    LaunchedEffect(pressed.size) { if (state.firstVisibleItemIndex > 0) state.animateScrollToItem(0) }
    LazyRow(modifier.softEdges(state), state, PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(pressed, key = { "an " + it.first }) { (label, without) ->
            FilterChip(true, { onChange(without) }, {
                Row(Modifier.clearAndSetSemantics { contentDescription = "$label entfernen" }, Arrangement.spacedBy(6.dp), Alignment.CenterVertically) { Text(label, maxLines = 1); AppIcon(R.drawable.ic_close, null, Modifier.size(16.dp)) }
            }, Modifier.heightIn(min = 40.dp), CircleShape, glassChip())
        }
        items(handy, key = { "aus " + it.label }) { c -> FilterChip(false, { onChange(c.next) }, { Counted(c) }, Modifier.heightIn(min = 40.dp), CircleShape, glassChip()) }
    }
}

@Composable
private fun Counted(c: Pick) = Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
    if (c.on) AppIcon(R.drawable.ic_check, null, Modifier.size(16.dp))
    Text(c.label, maxLines = 1, overflow = TextOverflow.Ellipsis)
    // Nur eine Zahl vorzulesen, sagte niemandem etwas.
    if (c.count != null) Text(grouped(c.count), Modifier.semantics { contentDescription = titles(c.count) }, color = if (c.on) LocalContentColor.current else MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
}

/**
 * Alles zum Eingrenzen und Ordnen auf einem Blatt. Jede Zahl sagt, was dabei herauskäme, und unten steht der Weg zurück.
 * @param counts null, solange das Verzeichnis entsteht
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun FilterSheet(wish: Selection, usual: Sort, query: String, counts: Counts?, sorts: List<Sort>, total: Int, onChange: (Selection) -> Unit, onClose: () -> Unit) = GlassSheet(onClose, rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
    Row(Modifier.fillMaxWidth().padding(start = 24.dp, end = 12.dp).heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("Filtern und sortieren", Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.titleLarge)
        if (wish.filter.active > 0 || wish.sort != usual) TextButton({ onChange(Selection(sort = usual)) }) { Text("Zurücksetzen", color = quietAccent, maxLines = 1) }
    }
    Column(Modifier.weight(1f, false).verticalScroll(rememberScrollState()).padding(horizontal = 24.dp)) {
        if (counts == null) Row(Modifier.padding(vertical = 32.dp), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) { Spinner(Modifier.size(24.dp), MaterialTheme.colorScheme.onSurfaceVariant, 2.dp); Text("Einen Moment …", style = MaterialTheme.typography.bodyLarge) }
        else choices(wish, counts, sorts, total, query, usual).also { if (it.isEmpty()) Text(NOTHING_TO_CHOOSE, Modifier.padding(vertical = 16.dp), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant) }.forEach { c ->
            // Was selten vorkommt, steht erst auf Wunsch da: Siebenundzwanzig Genres auf einmal wären eine Wand.
            var all by rememberSaveable(c.title) { mutableStateOf(false) }
            val shown = if (all || c.all.size <= FEW_CHOICES + 2) c.all else c.all.filterIndexed { i, x -> i < FEW_CHOICES || x.on }
            Text(c.title, Modifier.padding(top = 16.dp).semantics { heading() }, style = MaterialTheme.typography.titleMedium)
            if (c.note != null) Text(c.note, Modifier.padding(top = 2.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            FlowRow(Modifier.fillMaxWidth().padding(top = 8.dp), Arrangement.spacedBy(8.dp), Arrangement.spacedBy(4.dp)) {
                shown.forEach { x -> FilterChip(x.on, { onChange(x.next) }, { Counted(x) }, Modifier.heightIn(min = 40.dp), CircleShape, glassChip()) }
                if (shown.size < c.all.size) FilterChip(false, { all = true }, { Text("${c.all.size - shown.size} weitere") }, Modifier.heightIn(min = 40.dp), CircleShape, glassChip())
            }
        }
    }
    // Der Knopf steht fest unter dem Daumen, während darüber geblättert wird.
    Button(onClose, Modifier.align(Alignment.CenterHorizontally).widthIn(max = 420.dp).fillMaxWidth().padding(horizontal = 24.dp).padding(top = 12.dp, bottom = 16.dp).navigationBarsPadding().heightIn(min = 52.dp)) {
        Text(if (counts == null) "Schliessen" else if (total == 0) "Nichts übrig" else "${titles(total)} zeigen", Modifier.semantics { liveRegion = LiveRegionMode.Polite }, maxLines = 1)
    }
}
internal const val NOTHING_TO_CHOOSE = "Bei so wenigen Treffern gibt es nichts einzugrenzen."
private const val FEW_CHOICES = 8

/** Nichts übrig: Je ein Tipp nimmt den Filter weg, an dem es liegt. @param missing Filme, die nur fehlen, weil ihr Genre unbekannt ist */
@Composable
internal fun NothingLeft(wish: Selection, usual: Sort, relaxed: Map<Facet, Int>, missing: String?, modifier: Modifier = Modifier, onChange: (Selection) -> Unit) = Column(modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 24.dp + LocalBelow.current), horizontalAlignment = Alignment.CenterHorizontally) {
    Message(R.drawable.ic_filter, "Mit diesen Filtern bleibt nichts übrig", listOfNotNull(if (relaxed.isEmpty()) "Nimm einen davon weg, dann geht es weiter." else null, missing).joinToString(" ").ifEmpty { null }, action = "Zurücksetzen") { onChange(Selection(sort = usual)) }
    FlowRow(Modifier.padding(horizontal = 24.dp), Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally), Arrangement.spacedBy(8.dp)) {
        wish.wayOut(relaxed).take(3).forEach { (label, less) -> FilterChip(false, { onChange(less) }, { Text(label) }, Modifier.heightIn(min = 48.dp).clip(CircleShape), CircleShape, glassChip()) }
    }
}

/** Filter und Sortierung über den Filmen und Serien. */
@Composable
internal fun listSieve(library: Library, kind: Kind, category: String?, nav: NavViewModel): Sieve? {
    if (app.meinplayer.appGraph().finds == null) return null
    val movies = kind == Kind.MOVIE; val wish = if (movies) nav.movieWish else nav.seriesWish
    fun change(w: Selection) { if (movies) nav.movieWish = w else nav.seriesWish = w }
    var open by rememberSaveable { mutableStateOf(false) }
    val sieved = rememberSieved(library, kind, category, nav, open)
    if (open) FilterSheet(wish, LIST_ORDER, "", sieved?.counts, sieved?.sorts.orEmpty(), sieved?.total ?: 0, ::change) { open = false }
    return object : Sieve {
        // Bis das Neue feststeht, bleibt das Bisherige stehen.
        override val ids = sieved?.ids?.takeIf { wish.sieves && sieved.wish.sieves }
        override val mark = if (ids == null) category.toString() else "${sieved!!.category} ${sieved.wish}"
        @Composable override fun Top(categories: @Composable () -> Unit) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                // Neben einer Titelseite tun die Kategorien das schon selbst.
                val room = LocalRoom.current
                Box(Modifier.weight(1f).then(if (room == Room.HALF) Modifier else Modifier.graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.drawWithContent {
                    drawContent()
                    // Vor dem Knopf laufen die Kategorien weich aus, statt mitten im Wort abgeschnitten zu sein.
                    val wide = 16.dp.toPx(); drawRect(Brush.horizontalGradient(listOf(Color.Black, Color.Transparent), size.width - wide, size.width), Offset(size.width - wide, 0f), size.copy(width = wide), blendMode = BlendMode.DstIn)
                })) { categories() }
                FilterButton(wish.filter.active + if (wish.sort != LIST_ORDER) 1 else 0, Modifier.padding(start = 8.dp, end = 16.dp)) { open = true }
            }
            WishChips(wish.pressed("", LIST_ORDER), emptyList(), Modifier.padding(top = 4.dp), ::change)
        }
        @Composable override fun Nothing() = NothingLeft(wish, LIST_ORDER, sieved?.relaxed.orEmpty(), sieved?.missing, onChange = ::change)
        override val missing = sieved?.missing?.takeIf { ids != null }
    }
}
