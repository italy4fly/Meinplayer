package app.meinplayer.ui

import androidx.annotation.DrawableRes
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.mediarouter.app.MediaRouteButton
import app.meinplayer.R
import app.meinplayer.core.Category
import app.meinplayer.core.LiveChannel
import app.meinplayer.core.Program
import app.meinplayer.graph
import coil3.compose.AsyncImage
import com.google.android.gms.cast.framework.CastButtonFactory
import kotlinx.coroutines.delay
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

@Composable
fun AppIcon(@DrawableRes id: Int, description: String?, modifier: Modifier = Modifier, tint: Color = LocalContentColor.current) =
    Icon(painterResource(id), description, modifier, tint)

@Composable
fun ActionIcon(@DrawableRes id: Int, description: String, modifier: Modifier = Modifier, tint: Color = LocalContentColor.current, enabled: Boolean = true, onClick: () -> Unit) =
    IconButton(onClick, modifier, enabled) { AppIcon(id, description, tint = if (enabled) tint else tint.copy(alpha = 0.3f)) }

/** Der offizielle Google-Cast-Knopf: öffnet Geräteauswahl bzw. "Verbindung trennen". */
@Composable
fun CastButton(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val available by context.graph.cast.available.collectAsStateWithLifecycle()
    if (!available || LocalInspectionMode.current) return
    AndroidView(
        factory = { c ->
            AppCompatDelegate.setCompatVectorFromResourcesEnabled(true)
            MediaRouteButton(c).apply {
                // Auch ohne gefundenes Gerät sichtbar – sonst sucht man den Knopf vergeblich.
                @Suppress("DEPRECATION") setAlwaysVisible(true)
                CastButtonFactory.setUpMediaRouteButton(c.applicationContext, this)
            }
        },
        modifier = modifier.size(48.dp),
    )
}

/** Bild mit sauberem Ersatz: Viele Anbieter-Logos sind tote Links. */
@Composable
fun Artwork(url: String?, name: String, modifier: Modifier = Modifier, scale: ContentScale = ContentScale.Crop, padding: Dp = 0.dp) {
    var loaded by remember(url) { mutableStateOf(false) }
    Box(modifier.background(MaterialTheme.colorScheme.surfaceContainerHigh), contentAlignment = Alignment.Center) {
        if (!loaded) Text(
            name, Modifier.padding(6.dp), color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 3, overflow = TextOverflow.Ellipsis,
            style = MaterialTheme.typography.labelSmall, textAlign = TextAlign.Center,
        )
        if (url != null) AsyncImage(
            model = url, contentDescription = null, contentScale = scale,
            modifier = Modifier.fillMaxSize().padding(padding), onSuccess = { loaded = true }, onError = { loaded = false },
        )
    }
}

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier, action: String? = null, onAction: () -> Unit = {}) {
    Row(modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 20.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(text, Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
        if (action != null) Row(
            Modifier.clip(CircleShape).clickable(onClick = onAction).padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(action, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
            AppIcon(R.drawable.ic_chevron, null, Modifier.size(18.dp), MaterialTheme.colorScheme.primary)
        }
    }
}

@Composable
fun CategoryChips(categories: List<Category>, selected: String?, extra: List<Pair<String, String>> = emptyList(), onSelect: (String?) -> Unit) {
    if (categories.isEmpty() && extra.isEmpty()) return
    val state = rememberLazyListState()
    val entries = remember(categories, extra) { listOf<Pair<String?, String>>(null to "Alle") + extra + categories.map { it.id to it.name } }
    LaunchedEffect(Unit) {
        val i = entries.indexOfFirst { it.first == selected }
        if (i > 2) state.scrollToItem(i - 1)
    }
    LazyRow(state = state, contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(entries, key = { it.first ?: "" }) { (id, label) ->
            FilterChip(selected = id == selected, onClick = { onSelect(id) }, label = { Text(label, maxLines = 1) }, shape = CircleShape)
        }
    }
}

@Composable
fun PosterCard(title: String, poster: String?, subtitle: String?, progress: Float?, modifier: Modifier = Modifier, onLongClick: (() -> Unit)? = null, onClick: () -> Unit) {
    Column(
        modifier.clip(RoundedCornerShape(12.dp)).combinedClickable(onClick = onClick, onLongClick = onLongClick, onLongClickLabel = "Entfernen".takeIf { onLongClick != null })
            .semantics(mergeDescendants = true) {},
    ) {
        Box {
            Artwork(poster, title, Modifier.fillMaxWidth().aspectRatio(2f / 3f).clip(RoundedCornerShape(12.dp)))
            if (progress != null && progress > 0.01f) LinearProgressIndicator(
                progress = { progress }, Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(8.dp).height(4.dp),
                trackColor = Color.Black.copy(alpha = 0.6f), drawStopIndicator = {},
            )
        }
        Text(title, Modifier.padding(top = 6.dp, start = 2.dp, end = 2.dp), style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(
            subtitle.orEmpty(), Modifier.padding(horizontal = 2.dp).padding(bottom = 4.dp), style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
    }
}

/** Laufende und nächste Sendung; lädt erst, wenn der Eintrag kurz sichtbar bleibt. */
@Composable
fun rememberPrograms(channel: LiveChannel): List<Program> {
    val repository = LocalContext.current.graph.repository
    val now = rememberNow()
    // key: Beim Umschalten darf nicht kurz das Programm des vorigen Senders stehen bleiben.
    return key(channel.key) {
        val programs by produceState(emptyList<Program>(), now / 60) {
            if (value.isEmpty()) delay(250)
            value = repository.nowNext(channel)
        }
        programs
    }
}

/** Aktuelle Zeit in Epochensekunden, halbminütlich aktualisiert. */
@Composable
fun rememberNow(): Long {
    var now by remember { mutableLongStateOf(System.currentTimeMillis() / 1000) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(30_000)
            now = System.currentTimeMillis() / 1000
        }
    }
    return now
}

@Composable
fun ChannelRow(channel: LiveChannel, favorite: Boolean, playing: Boolean, onFavorite: () -> Unit, onGuide: (() -> Unit)?, onClick: () -> Unit) {
    val programs = rememberPrograms(channel)
    val now = rememberNow()
    val current = programs.firstOrNull { now in it.start until it.end }
    Row(
        Modifier.fillMaxWidth()
            .background(if (playing) MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.6f) else Color.Transparent)
            .combinedClickable(onClick = onClick, onLongClick = onGuide, onLongClickLabel = "Programm anzeigen")
            .padding(start = 16.dp, top = 8.dp, bottom = 8.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ChannelLogo(channel, Modifier.size(width = 76.dp, height = 50.dp))
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(channel.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val upcoming = programs.firstOrNull { it.start > now }
            when {
                current != null -> {
                    Text(current.title, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    LinearProgressIndicator(
                        progress = { current.progress(now) }, Modifier.padding(top = 5.dp).fillMaxWidth().height(3.dp),
                        trackColor = MaterialTheme.colorScheme.surfaceContainerHighest, drawStopIndicator = {},
                    )
                }
                upcoming != null -> Text(
                    "${clock(upcoming.start)} ${upcoming.title}", style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (onGuide != null) ActionIcon(
            if (channel.archive != null) R.drawable.ic_replay else R.drawable.ic_schedule,
            if (channel.archive != null) "Programm und Rückblick" else "Programm", tint = MaterialTheme.colorScheme.onSurfaceVariant, onClick = onGuide,
        )
        FavoriteButton(favorite, onFavorite)
    }
}

@Composable
fun ChannelLogo(channel: LiveChannel, modifier: Modifier = Modifier) =
    Artwork(channel.logo, channel.name, modifier.clip(RoundedCornerShape(10.dp)), ContentScale.Fit, padding = 6.dp)

@Composable
fun FavoriteButton(favorite: Boolean, onClick: () -> Unit) = ActionIcon(
    if (favorite) R.drawable.ic_favorite else R.drawable.ic_favorite_border,
    if (favorite) "Aus Favoriten entfernen" else "Zu Favoriten hinzufügen",
    tint = if (favorite) LiveRed else MaterialTheme.colorScheme.onSurfaceVariant, onClick = onClick,
)

@Composable
fun Message(@DrawableRes icon: Int, title: String, text: String?, modifier: Modifier = Modifier, action: String? = null, onAction: () -> Unit = {}) {
    Column(modifier.fillMaxWidth().padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        AppIcon(icon, null, Modifier.size(48.dp), MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(16.dp))
        Text(title, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
        if (text != null) Text(
            text, Modifier.padding(top = 8.dp), style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center,
        )
        if (action != null) Button(onAction, Modifier.padding(top = 20.dp)) { Text(action) }
    }
}

@Composable
fun LiveBadge(modifier: Modifier = Modifier) = Row(
    modifier.clip(RoundedCornerShape(6.dp)).background(LiveRed).padding(horizontal = 7.dp, vertical = 2.dp).semantics { contentDescription = "Live" },
) { Text("LIVE", color = Color.White, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold) }

@Composable
fun MetaLine(vararg parts: String?) = Text(
    parts.filterNot { it.isNullOrBlank() }.joinToString("  ·  "), style = MaterialTheme.typography.bodyMedium,
    color = MaterialTheme.colorScheme.onSurfaceVariant,
)

@Composable
fun Rating(value: Double) = Row(verticalAlignment = Alignment.CenterVertically) {
    AppIcon(R.drawable.ic_star, "Bewertung", Modifier.size(16.dp), MaterialTheme.colorScheme.primary)
    Spacer(Modifier.width(4.dp))
    Text(String.format(Locale.GERMANY, "%.1f", value), style = MaterialTheme.typography.bodyMedium)
}

private val clockFormat = DateTimeFormatter.ofPattern("HH:mm", Locale.GERMANY)
private val dayFormat = DateTimeFormatter.ofPattern("EEEE, d. MMMM", Locale.GERMANY)
private val dateFormat = DateTimeFormatter.ofPattern("d. MMMM yyyy", Locale.GERMANY)
private fun at(epochSecs: Long) = Instant.ofEpochSecond(epochSecs).atZone(ZoneId.systemDefault())

fun clock(epochSecs: Long): String = clockFormat.format(at(epochSecs))
fun date(epochSecs: Long): String = dateFormat.format(at(epochSecs))
fun day(epochSecs: Long): String {
    val d = at(epochSecs).toLocalDate()
    val today = java.time.LocalDate.now()
    return when (d) {
        today -> "Heute"
        today.minusDays(1) -> "Gestern"
        today.plusDays(1) -> "Morgen"
        else -> dayFormat.format(d)
    }
}

fun duration(ms: Long): String {
    val s = ms.coerceAtLeast(0) / 1000
    return if (s >= 3600) String.format(Locale.ROOT, "%d:%02d:%02d", s / 3600, s / 60 % 60, s % 60) else String.format(Locale.ROOT, "%d:%02d", s / 60, s % 60)
}

fun minutes(secs: Int): String = (secs / 60).let { if (it >= 60) "${it / 60} Std. ${it % 60} Min." else "$it Min." }
