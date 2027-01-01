package app.meinplayer.tv

import androidx.compose.foundation.interaction.collectIsPressedAsState
import app.meinplayer.ui.Rim
import app.meinplayer.ui.softly
import app.meinplayer.ui.rememberMood
import androidx.compose.ui.focus.onFocusChanged
import androidx.annotation.DrawableRes
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.zIndex
import app.meinplayer.R
import app.meinplayer.core.LiveChannel
import app.meinplayer.ui.AppIcon
import app.meinplayer.ui.Artwork
import app.meinplayer.ui.Bar
import app.meinplayer.ui.ChannelLogo
import app.meinplayer.ui.Hairline
import app.meinplayer.ui.Label
import app.meinplayer.ui.ambience
import app.meinplayer.ui.clock
import app.meinplayer.ui.minutes
import app.meinplayer.ui.rememberNow
import app.meinplayer.ui.rememberPrograms

/** Manche Fernseher schneiden den Rand ab; innerhalb davon ist alles sicher zu sehen. */
val EdgeX = 48.dp
val EdgeY = 28.dp

/** Weiss heisst am Fernseher immer: Hier bist du gerade. Amber bleibt der Hauptsache, dem Fortschritt und dem, was eingeschaltet ist. */
val Here = Color(0xFFF4F7FD)
val OnHere = Color(0xFF0B0F17)
val shape = RoundedCornerShape(12.dp)

/** Überschriften und Angaben, die nur begleiten. */
val quiet: Color @Composable get() = MaterialTheme.colorScheme.onSurfaceVariant

@Composable
fun dim(): Color = LocalContentColor.current.copy(alpha = 0.72f)

@Composable
private fun grow(focused: Boolean, to: Float, source: MutableInteractionSource): Float {
    // Die Fernbedienung der Box kann nicht vibrieren. Dafür gibt sichtbar nach, was man drückt, und federt zurück.
    val pressed by source.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.95f else if (focused) to else 1f, if (pressed) spring(1f, 2_000f) else spring(0.55f, 500f), label = "Fokus")
    return scale
}

/** Alles, was sich mit OK auslösen lässt. Gedrückt halten öffnet die Optionen. */
@Composable
fun Modifier.press(source: MutableInteractionSource, enabled: Boolean = true, onLong: (() -> Unit)? = null, onClick: () -> Unit): Modifier =
    // Ausdrücklich: Compose lässt Klickbares sonst nur ausserhalb der Touch-Bedienung anwählen.
    // Auch Ausgegrautes bleibt anwählbar: Schaltet sich ein Knopf ab, während man darauf steht, wäre der Fokus sonst weg.
    focusProperties { canFocus = true }.ownKeys().combinedClickable(source, null, onLongClick = onLong, onLongClickLabel = "Optionen") { if (enabled) onClick() }.then(if (enabled) Modifier else Modifier.semantics { disabled() })

/** Kachel mit Bild: Der weisse Rahmen zeigt, wo man ist. */
@Composable
fun TvCard(id: String, modifier: Modifier, onFocus: () -> Unit = {}, onLong: (() -> Unit)? = null, onClick: () -> Unit, content: @Composable BoxScope.(Boolean) -> Unit) {
    val source = remember { MutableInteractionSource() }
    val focused by source.collectIsFocusedAsState()
    val scale = grow(focused, 1.07f, source)
    Box(modifier.zIndex(if (focused) 1f else 0f).graphicsLayer { scaleX = scale; scaleY = scale }.spot(id, onFocus).press(source, onLong = onLong, onClick = onClick)) {
        Box(Modifier.fillMaxSize().clip(shape)) { content(focused) }
        Box(Modifier.matchParentSize().border(if (focused) 3.dp else 1.dp, if (focused) Here else Hairline, shape))
    }
}

/** @param mark Farbe des Symbols, solange man nicht darauf steht: Amber für die Hauptsache der Seite, Rot fürs Herz */
@Composable
fun TvButton(text: String, id: String, modifier: Modifier = Modifier, @DrawableRes icon: Int? = null, on: Boolean = false, mark: Color? = null, enabled: Boolean = true, onFocus: () -> Unit = {}, onClick: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    val focused by source.collectIsFocusedAsState()
    val scale = grow(focused, 1.05f, source)
    val color = if (focused) OnHere else if (on) MaterialTheme.colorScheme.primary else Color.White
    Row(
        modifier.graphicsLayer { scaleX = scale; scaleY = scale; alpha = if (enabled) 1f else 0.4f }.spot(id, onFocus).clip(CircleShape)
            .background(if (focused) Here else Color.White.copy(alpha = 0.13f)).border(1.dp, Rim, CircleShape).press(source, enabled, onClick = onClick).heightIn(min = 42.dp).padding(horizontal = 18.dp),
        Arrangement.spacedBy(9.dp, Alignment.CenterHorizontally), Alignment.CenterVertically,
    ) {
        if (icon != null) AppIcon(icon, null, Modifier.size(20.dp), mark?.takeIf { !focused } ?: color)
        Text(text, color = color, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** Nur ein Symbol; der Name erscheint darunter, sobald man darauf steht. */
@Composable
fun TvIcon(@DrawableRes icon: Int, label: String, id: String, modifier: Modifier = Modifier, on: Boolean = false, enabled: Boolean = true, big: Boolean = false, mark: Color? = null, onClick: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    val focused by source.collectIsFocusedAsState()
    val scale = grow(focused, 1.08f, source)
    Column(modifier.width(if (big) 84.dp else 76.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier.graphicsLayer { scaleX = scale; scaleY = scale; alpha = if (enabled) 1f else 0.35f }.spot(id).clip(CircleShape).background(if (focused) Here else Color.White.copy(alpha = 0.13f))
                .press(source, enabled, onClick = onClick).size(if (big) 58.dp else 48.dp).semantics { contentDescription = label }, Alignment.Center,
        ) { AppIcon(icon, null, Modifier.size(if (big) 32.dp else 25.dp), if (focused) OnHere else mark ?: if (on) MaterialTheme.colorScheme.primary else Color.White) }
        Text(label, Modifier.padding(top = 6.dp).graphicsLayer { alpha = if (focused) 1f else 0f }, style = MaterialTheme.typography.labelMedium, color = Color.White, maxLines = 1, softWrap = false)
    }
}

/** Zeile einer Liste. */
@Composable
fun TvLine(
    id: String, modifier: Modifier = Modifier, selected: Boolean = false, enabled: Boolean = true, onFocus: () -> Unit = {}, onLong: (() -> Unit)? = null, onClick: () -> Unit,
    padding: PaddingValues = PaddingValues(horizontal = 16.dp, vertical = 10.dp), content: @Composable RowScope.(Boolean) -> Unit,
) {
    val source = remember { MutableInteractionSource() }
    val focused by source.collectIsFocusedAsState()
    Row(
        modifier.fillMaxWidth().spot(id, onFocus).clip(shape).background(if (focused) Here else if (selected) Color.White.copy(alpha = 0.10f) else Color.Transparent)
            .press(source, enabled, onLong, onClick).padding(padding),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CompositionLocalProvider(LocalContentColor provides if (focused) OnHere else if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface) { content(focused) }
    }
}

@Composable
fun TvEntry(id: String, title: String, text: String? = null, modifier: Modifier = Modifier, @DrawableRes icon: Int? = null, selected: Boolean = false, enabled: Boolean = true, onFocus: () -> Unit = {}, trailing: @Composable () -> Unit = {}, onClick: () -> Unit) =
    TvLine(id, modifier, selected, enabled, onFocus, onClick = onClick) {
        if (icon != null) { AppIcon(icon, null, Modifier.size(24.dp)); Spacer(Modifier.width(14.dp)) }
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (!text.isNullOrEmpty()) Text(text, style = MaterialTheme.typography.bodyMedium, color = dim())
        }
        trailing()
    }

@Composable
fun TvToggle(id: String, title: String, text: String?, on: Boolean, modifier: Modifier = Modifier, enabled: Boolean = true, onChange: (Boolean) -> Unit) =
    TvEntry(id, title, text, modifier, enabled = enabled, trailing = { Switch(on, null, Modifier.padding(start = 12.dp).semantics { contentDescription = if (on) "$title: ein" else "$title: aus" }, enabled = enabled) }) { onChange(!on) }

@Composable
fun Heading(text: String, modifier: Modifier = Modifier) = Text(text, modifier, style = MaterialTheme.typography.titleMedium, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)

/** Plakat; ohne Bild steht der Titel darauf. */
@Composable
fun TvPoster(id: String, title: String, poster: String?, width: Dp, modifier: Modifier = Modifier, progress: Float? = null, caption: String? = null, onFocus: () -> Unit = {}, onLong: (() -> Unit)? = null, onClick: () -> Unit) {
    var loaded by remember(poster) { mutableStateOf(false) }
    var on by remember { mutableStateOf(false) }
    Column(modifier.width(width).onFocusChanged { on = it.hasFocus }) {
        TvCard(id, Modifier.fillMaxWidth().aspectRatio(2f / 3f).semantics { contentDescription = title }, onFocus, onLong, onClick) {
            Artwork(poster, title, Modifier.fillMaxSize(), label = Label.POSTER) { loaded = it }
            if (progress != null && progress > 0.01f) Bar(progress, Modifier.align(Alignment.BottomCenter).padding(8.dp).clip(CircleShape))
        }
        if (caption != null) Text(
            if (loaded) title else caption, Modifier.padding(start = 2.dp, top = 8.dp), style = MaterialTheme.typography.labelLarge, color = if (on) Color.White else MaterialTheme.colorScheme.onSurfaceVariant, minLines = 2, maxLines = 2, overflow = TextOverflow.Ellipsis,
        )
    }
}

/** Waagrechte Reihe: Das Gewählte steht immer links, die Reihe zieht darunter durch. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun <T> TvRow(title: String, items: List<T>, key: (T) -> Any, start: Dp = 0.dp, gap: Dp = 14.dp, card: @Composable (T, String) -> Unit) {
    val group = remember { Group() }
    val state = rememberLazyListState()
    val first = items.firstOrNull()?.let(key)
    fun id(item: T) = "$title/${key(item)}"
    group.entry = items.firstOrNull()?.let(::id)
    group.Keep(items, id = ::id)
    remember(first) { if (state.firstVisibleItemIndex == 0 && state.firstVisibleItemScrollOffset == 0) state.requestScrollToItem(0); first }
    Column {
        Heading(title, Modifier.padding(start = start, bottom = 2.dp))
        val pivot = with(LocalDensity.current) { remember(start) { Pivot(start.toPx()) } }
        CompositionLocalProvider(LocalBringIntoViewSpec provides pivot) {
            FocusArea(group) { area ->
                LazyRow(area, state, PaddingValues(start = start, end = EdgeX, top = 10.dp, bottom = 12.dp), horizontalArrangement = Arrangement.spacedBy(gap)) {
                    itemsIndexed(items, key = { _, i -> key(i) }) { _, i -> card(i, id(i)) }
                }
            }
        }
    }
}

/** Sender in einer Liste: Nummer, Logo, was gerade läuft. */
@Composable
fun TvChannelLine(channel: LiveChannel, number: Int?, id: String, playing: Boolean, favorite: Boolean, onFocus: () -> Unit = {}, onLong: (() -> Unit)? = null, onClick: () -> Unit) {
    val programs = rememberPrograms(channel)
    val now = rememberNow()
    val current = programs.firstOrNull { now in it.start until it.end }
    TvLine(id, selected = playing, onFocus = onFocus, onLong = onLong, onClick = onClick, padding = PaddingValues(start = 6.dp, end = 12.dp, top = 6.dp, bottom = 6.dp)) {
        Text(number?.toString().orEmpty(), Modifier.width(38.dp), style = MaterialTheme.typography.labelLarge, color = dim(), textAlign = TextAlign.Center, maxLines = 1)
        ChannelLogo(channel, Modifier.size(72.dp, 46.dp))
        Column(Modifier.weight(1f).padding(start = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(channel.name, Modifier.weight(1f, false), style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (favorite) AppIcon(R.drawable.ic_favorite, "Favorit", Modifier.padding(start = 6.dp).size(14.dp))
            }
            Text(current?.title.orEmpty(), style = MaterialTheme.typography.bodyMedium, color = dim(), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Bar(current?.progress(now) ?: 0f, Modifier.padding(top = 4.dp).height(3.dp).clip(CircleShape).graphicsLayer { alpha = if (current != null) 1f else 0f }, LocalContentColor.current.copy(alpha = 0.18f))
        }
    }
}

/** Was läuft auf diesem Sender? */
@Composable
fun NowCard(channel: LiveChannel, id: String, onFocus: () -> Unit, onLong: () -> Unit, onClick: () -> Unit) {
    val now = rememberNow()
    val current = rememberPrograms(channel).firstOrNull { now in it.start until it.end }
    TvCard(id, Modifier.size(208.dp, 118.dp).semantics { contentDescription = channel.name }, onFocus, onLong, onClick) {
        Column(Modifier.fillMaxSize().ambience(rememberMood(channel.name, channel.logo).softly()).padding(12.dp), Arrangement.SpaceBetween) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                ChannelLogo(channel, Modifier.size(52.dp, 32.dp))
                Text(channel.name, Modifier.padding(start = 10.dp), style = MaterialTheme.typography.labelLarge, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (current != null) Column {
                Text(current.title, style = MaterialTheme.typography.titleSmall, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("noch ${minutes((current.end - now).toInt().coerceAtLeast(60))}", Modifier.padding(bottom = 6.dp), style = MaterialTheme.typography.labelMedium, color = Color.White.copy(alpha = 0.75f))
                Bar(current.progress(now), Modifier.clip(CircleShape), Color.White.copy(alpha = 0.2f))
            }
        }
    }
}

/** Fenster in der Mitte. Der Fokus bleibt darin, und beim Schliessen steht er wieder dort, wo er war. */
@Composable
fun TvDialog(entry: String, onClose: () -> Unit, width: Dp = 440.dp, content: @Composable ColumnScope.() -> Unit) = Dialog(onClose, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
    val spots = remember { Spots() }
    LaunchedEffect(entry) { spots.last = null; spots.entry = entry; spots.tend { spots.last != null } }
    CompositionLocalProvider(LocalSpots provides spots, LocalContentColor provides MaterialTheme.colorScheme.onSurface) {
        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.6f)).freshKeys(), Alignment.Center) {
            Column(
                Modifier.padding(vertical = EdgeY).width(width).clip(RoundedCornerShape(24.dp)).background(MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.95f)).border(1.dp, Rim, RoundedCornerShape(24.dp))
                    .verticalScroll(rememberScrollState()).padding(24.dp), content = content,
            )
        }
    }
}

class TvAction(@param:DrawableRes val icon: Int?, val label: String, val detail: String? = null, val selected: Boolean = false, val onClick: () -> Unit)

@Composable
fun TvMenu(title: String, actions: List<TvAction>, onClose: () -> Unit) {
    val chosen = actions.indexOfFirst { it.selected }.coerceAtLeast(0)
    TvDialog("o$chosen", onClose) {
        Text(title, Modifier.padding(start = 16.dp, bottom = 12.dp), style = MaterialTheme.typography.titleLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
        actions.forEachIndexed { i, a -> TvEntry("o$i", a.label, a.detail, icon = a.icon, selected = a.selected, trailing = { if (a.selected) AppIcon(R.drawable.ic_check, "Ausgewählt") }) { onClose(); a.onClick() } }
    }
}

@Composable
fun TvConfirm(title: String, text: String, yes: String, onClose: () -> Unit, onYes: () -> Unit) = TvDialog("nein", onClose) {
    Text(title, style = MaterialTheme.typography.titleLarge)
    Text(text, Modifier.padding(top = 8.dp, bottom = 20.dp), color = dim())
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        TvButton("Abbrechen", "nein", onClick = onClose)
        TvButton(yes, "ja") { onClose(); onYes() }
    }
}

/** Hinweis statt Inhalt, mit höchstens einem Knopf. */
@Composable
fun TvMessage(@DrawableRes icon: Int, title: String, text: String?, action: String? = null, id: String = "hinweis", onAction: () -> Unit = {}) {
    if (action != null) Entry(id)
    Column(Modifier.fillMaxSize().padding(horizontal = 80.dp), Arrangement.Center, Alignment.CenterHorizontally) {
        AppIcon(icon, null, Modifier.size(52.dp), MaterialTheme.colorScheme.onSurfaceVariant)
        Text(title, Modifier.padding(top = 16.dp), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
        if (text != null) Text(text, Modifier.padding(top = 8.dp), color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
        if (action != null) TvButton(action, id, Modifier.padding(top = 24.dp), onClick = onAction)
    }
}

/** Wird vorgelesen, sobald es erscheint oder sich ändert, auch wenn die Auswahl gerade woanders steht. */
fun Modifier.announced() = semantics { liveRegion = LiveRegionMode.Polite }

/** Uhrzeit oben rechts, wie man es vom Fernseher kennt. */
@Composable
fun Clock(modifier: Modifier = Modifier) = Text("${clock(rememberNow())}", modifier, style = MaterialTheme.typography.titleMedium, color = Color.White.copy(alpha = 0.85f))
