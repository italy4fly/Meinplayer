package app.meinplayer.ui

import androidx.compose.ui.semantics.onClick
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.material3.ripple
import android.widget.Toast
import androidx.annotation.DrawableRes
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.meinplayer.R
import app.meinplayer.core.LiveChannel
import app.meinplayer.data.Library
import app.meinplayer.data.Profile
import app.meinplayer.core.TvKey
import app.meinplayer.graph
import app.meinplayer.playback.PlayState
import app.meinplayer.playback.Playable
import app.meinplayer.playback.Status
import app.meinplayer.playback.episodeName
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

private val Connected = Color(0xFF7ED6A5)

/** Zeigt, wohin gesendet wird; antippen wechselt den Fernseher. */
@Composable
fun TvButton(modifier: Modifier = Modifier) {
    var choosing by remember { mutableStateOf(false) }
    ActionIcon(R.drawable.ic_tv, "Fernseher wählen", modifier) { choosing = true }
    if (choosing) TvSheet { choosing = false }
}

@Composable
fun RemoteTopBar(profile: Profile, play: PlayState, nav: NavViewModel, onProfile: () -> Unit) {
    val graph = LocalContext.current.graph
    val family by graph.user.family.collectAsStateWithLifecycle()
    val device by graph.cast.device.collectAsStateWithLifecycle()
    var choosing by remember(nav.homes) { mutableStateOf(false) }
    var linking by remember(nav.homes) { mutableStateOf(false) }
    // Was ein anderes Profil eingeschaltet hat, darf ein Kind nicht abwürgen.
    val foreign = profile.child && (play.item as? Playable.External)?.private == true
    val control = family.controls[family.tv?.id]
    Row(
        Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // Nur mit bestehender Verbindung ist der Fernseher sicher an. Was von gestern noch in der Anzeige steht, sagt darüber nichts.
        val live = play.device != null || device != null && play.item != null
        val anything = play.item != null || device != null
        val canLink = control == null && !anything && family.tv?.audioOnly == false && !profile.child
        val context = LocalContext.current
        val label = when { live || control == null && !canLink -> "Aus"; canLink -> "Ausschalten einrichten"; else -> "Ein oder aus" }
        Key(label, Modifier.size(52.dp), CircleShape, enabled = (anything || control != null || canLink) && !foreign, feel = Feel.POWER, onPress = {
            nav.typed = ""
            if (canLink) { linking = true; return@Key }
            // Erst dem Fernseher Bescheid geben: Er soll nicht noch kurz die Startseite von Google TV zeigen.
            if (control != null) graph.buttons.power(off = live)
            if (if (control != null) live || device != null else anything) graph.player.powerOff()
            if (control == null && family.tv?.audioOnly == false && !profile.child)
                Toast.makeText(context, "Wiedergabe beendet. Soll auch der Fernseher ausgehen? Drück nochmal und richte es ein.", Toast.LENGTH_LONG).show()
        }) { AppIcon(R.drawable.ic_power, null, tint = LiveRed) }
        Row(
            Modifier.weight(1f).height(52.dp).pressable(CircleShape) { choosing = true }.background(Glass).border(1.dp, Hairline, CircleShape).padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(Modifier.size(9.dp).background(if (device != null) Connected else MaterialTheme.colorScheme.outline, CircleShape).semantics { contentDescription = if (device != null) "Verbunden mit" else "Bereit für" })
            Text(device ?: family.tv?.name ?: "Fernseher wählen", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            AppIcon(R.drawable.ic_down, "Fernseher wechseln", Modifier.size(20.dp), MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Avatar(profile, 44.dp, Modifier.pressable(CircleShape, onClick = onProfile).semantics { contentDescription = "Profil wechseln" })
    }
    if (choosing) TvSheet { choosing = false }
    if (linking) ControlSheet { linking = false }
}

private enum class Pad(val label: String) { DIGITS("Ziffern"), FAVORITES("Favoriten"), RESUME("Weiterschauen") }

/** Eine Fernbedienung zum Anfassen: Anzeige, Wippen für Lautstärke und Sender, OK, Ziffern. Alles passt auf einen Bildschirm. */
@Composable
fun RemoteScreen(library: Library, play: PlayState, nav: NavViewModel) {
    val graph = LocalContext.current.graph
    val player = graph.player
    val cast = graph.cast
    val user by graph.user.data.collectAsStateWithLifecycle()
    val device by cast.device.collectAsStateWithLifecycle()
    val sleepAt by player.sleepAt.collectAsStateWithLifecycle()
    var sheet by remember(nav.homes) { mutableStateOf<Sheet?>(null) }
    var pad by rememberSaveable { mutableStateOf(Pad.DIGITS) }

    val item = play.item
    val live = item as? Playable.Live
    val foreign = (item as? Playable.External)?.private == true
    val recent = user.recentChannels.mapNotNull(library.channelByKey::get)
    val resting = item == null || item is Playable.External || play.status == Status.ENDED && item.isLive
    val standby = recent.firstOrNull() ?: library.channels.firstOrNull()

    // Das Licht dessen, was läuft, fällt auf das ganze Gerät.
    val mood = rememberMood(item?.title.orEmpty(), item?.art)
    LaunchedEffect(mood, item == null) { nav.glow = mood.takeIf { item != null } }

    // ---- Anzeige: Ziffern, Hinweise, Lautstärke ----
    val typed = nav.typed
    var hint by remember { mutableStateOf<String?>(null) }
    var volume by remember(device) { mutableFloatStateOf(cast.volume) }
    var muted by remember(device) { mutableStateOf(cast.muted) }
    var known by remember(device) { mutableStateOf(cast.volumeKnown) }
    var volumeAt by remember { mutableLongStateOf(0L) }
    LaunchedEffect(device) {
        // Auch die Tasten am Gerät und die Fernbedienung des Fernsehers verstellen die Lautstärke.
        if (device == null) return@LaunchedEffect
        delay(1_000)
        volume = cast.volume; muted = cast.muted
        while (true) {
            delay(250)
            known = cast.volumeKnown
            if (cast.volume != volume || cast.muted != muted) { volume = cast.volume; muted = cast.muted; volumeAt = System.nanoTime() }
        }
    }
    LaunchedEffect(volumeAt) { if (volumeAt != 0L) { delay(1_800); volumeAt = 0 } }
    LaunchedEffect(hint) { if (hint != null) { delay(2_200L + 40L * hint!!.length); hint = null } }

    fun tune(channel: LiveChannel, list: List<LiveChannel> = library.channels) {
        nav.typed = ""
        // Immer der wirkliche Stand: Wer schnell tippt, ist der Anzeige manchmal einen Schritt voraus.
        val now = player.state.value
        if (channel.key != (now.item as? Playable.Live)?.channel?.key || now.status != Status.PLAYING && now.status != Status.LOADING) player.playLive(channel, list)
    }
    fun commit() {
        val number = nav.typed.toIntOrNull()
        nav.typed = ""
        val channel = number?.let { library.channels.getOrNull(it - 1) }
        if (channel != null) tune(channel) else hint = "Sender $number gibt es nicht."
    }
    LaunchedEffect(typed) {
        if (typed.isEmpty()) return@LaunchedEffect
        // Kann keine weitere Ziffer mehr passen, geht es schneller.
        delay(if ((typed.toIntOrNull() ?: 0) * 10 > library.channels.size) 700 else 1_800)
        commit()
    }
    fun digit(d: Int) { hint = null; if (nav.typed.length < 4 && !(nav.typed.isEmpty() && d == 0)) nav.typed += d }

    val family by graph.user.family.collectAsStateWithLifecycle()
    val control = family.controls[family.tv?.id]
    // "Stumm" gilt hier dem Fernseher. Ist zusätzlich die Box noch stumm, von früher oder aus einer anderen App, käme man da nicht mehr heraus.
    LaunchedEffect(device, control != null) { if (device != null && control != null) { delay(1_500); if (cast.muted) cast.muted = false } }
    val touch = rememberTouch()
    LaunchedEffect(Unit) { graph.buttons.problems.collect { touch(Feel.NO); hint = it } }

    fun louder(by: Float) {
        // Der Fernseher zeigt seine Lautstärke dann selbst an.
        if (control != null) { graph.buttons.press(if (by > 0) TvKey.VOLUME_UP else TvKey.VOLUME_DOWN); if (device != null) cast.follow(by); return }
        if (device == null) { hint = "Die Lautstärke geht, sobald auf dem Fernseher etwas läuft."; return }
        cast.louder(by)
        muted = cast.muted
        volume = cast.volume
        volumeAt = System.nanoTime()
    }
    // Beim Übergeben immer { ok() } statt ::ok schreiben: Verweise auf lokale Funktionen gelten als gleich, auch wenn sich der Stand darin geändert hat.
    fun ok() = when {
        nav.typed.isNotEmpty() -> commit()
        foreign -> Unit
        item == null || resting && item is Playable.Live -> standby?.let { tune(it) } ?: Unit
        else -> player.togglePlay()
    }
    fun step(delta: Int) { nav.typed = ""; if (player.canStep(delta)) player.step(delta) else if (item !is Playable.Show) standby?.let { tune(it) } }
    fun seek(ms: Long) { nav.typed = ""; player.seekBy(ms) }
    /** Der Sender davor; steht der Fernseher still, der zuletzt gesehene. */
    fun last() {
        val now = (player.state.value.item as? Playable.Live)?.channel?.key
        val before = graph.user.data.value.recentChannels.filter { it != now }.firstNotNullOfOrNull(library.channelByKey::get)
        if (before != null) tune(before) else hint = "Noch kein Sender davor."
    }

    CompositionLocalProvider(LocalContentColor provides Color.White) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val needed = 540.dp * LocalDensity.current.fontScale.coerceIn(1f, 1.4f)
            Column(
                Modifier.verticalScroll(rememberScrollState(), maxHeight < needed).height(maxOf(maxHeight, needed)).padding(horizontal = 16.dp).padding(top = 4.dp, bottom = 12.dp),
                Arrangement.spacedBy(12.dp),
            ) {
                Display(
                    play, library, standby, typed, hint, if (volumeAt != 0L) (if (muted) 0f else volume) else null, Modifier.weight(0.27f),
                    quiet = play.status == Status.PLAYING && play.device != null && known && (cast.muted || volume < 0.1f),
                    onSound = if (item != null && !foreign && play.device != null) ({ sheet = Sheet.SOUND }) else null,
                    onQuality = if ((live?.channel?.variants?.size ?: 0) > 1) ({ sheet = Sheet.QUALITY }) else null,
                )
                Row(Modifier.weight(0.31f).fillMaxWidth(), Arrangement.spacedBy(12.dp)) {
                    Rocker("LAUT", R.drawable.ic_plus, "Lauter", { louder(0.04f) }, R.drawable.ic_minus, "Leiser", { louder(-0.04f) }, repeat = true, upFeel = Feel.UP, downFeel = Feel.DOWN)
                    Column(Modifier.weight(1f).fillMaxHeight(), Arrangement.spacedBy(10.dp), Alignment.CenterHorizontally) {
                        val playing = item != null && (play.status == Status.PLAYING || play.status == Status.LOADING)
                        val label = when { typed.isNotEmpty() -> "OK"; item == null -> "Einschalten"; playing -> "Pause"; else -> "Abspielen" }
                        Key(label, Modifier.weight(1f).aspectRatio(1f, true), CircleShape, primary = true, enabled = !foreign, feel = Feel.MAIN, onPress = { ok() }) {
                            if (typed.isNotEmpty()) Text("OK", style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.onPrimary)
                            else if (play.status == Status.LOADING) CircularProgressIndicator(Modifier.size(34.dp), MaterialTheme.colorScheme.onPrimary, strokeWidth = 3.dp)
                            else AppIcon(if (playing) R.drawable.ic_pause else R.drawable.ic_play, null, Modifier.size(44.dp), MaterialTheme.colorScheme.onPrimary)
                        }
                        Row(Modifier.height(48.dp), Arrangement.spacedBy(10.dp)) {
                            Key(if (muted && control == null) "Ton an" else "Stumm", Modifier.weight(1f).fillMaxHeight(), CircleShape, onPress = {
                                if (control != null) graph.buttons.press(TvKey.MUTE)
                                else if (device == null) hint = "Die Lautstärke geht, sobald auf dem Fernseher etwas läuft."
                                else { muted = !cast.muted; cast.muted = muted; volumeAt = System.nanoTime() }
                            }) { AppIcon(R.drawable.ic_mute, null, tint = if (muted && control == null) LiveRed else LocalContentColor.current) }
                            if (item is Playable.Show) Key("Nächste Folge", Modifier.weight(1f).fillMaxHeight(), CircleShape, enabled = player.canStep(1), onPress = { step(1) }) { AppIcon(R.drawable.ic_next, null) }
                            else Key("Letzter Sender", Modifier.weight(1f).fillMaxHeight(), CircleShape, onPress = { last() }) { AppIcon(R.drawable.ic_last, null) }
                        }
                    }
                    val seekable = item is Playable.Film || item is Playable.Show || item is Playable.CatchUp || item is Playable.External && !item.isLive && !item.private
                    if (seekable) Rocker("SPULEN", R.drawable.ic_forward10, "10 Sekunden vor", { seek(10_000) }, R.drawable.ic_replay10, "10 Sekunden zurück", { seek(-10_000) }, play.canSeek, play.canSeek)
                    else Rocker("SENDER", R.drawable.ic_up, "Nächster Sender", { step(1) }, R.drawable.ic_down, "Voriger Sender", { step(-1) })
                }
                Pads(pad) { pad = it }
                Box(Modifier.weight(0.38f).fillMaxWidth()) {
                    when (pad) {
                        Pad.DIGITS -> Digits({ digit(it) }, sleepAt != null, live != null, { sheet = Sheet.SLEEP }) { live?.let { nav.open(Screen.Guide(it.channel.key)) } }
                        Pad.FAVORITES -> Favorites(library, user.favorites, recent, live?.channel?.key, nav) { c, list -> tune(c, list) }
                        Pad.RESUME -> Resuming(remember(library, user.progress, user.hiddenSeries) { resumeList(library, user) }, nav) { r -> nav.typed = ""; r.movie?.let { player.playMovie(it) } ?: nav.open(r.screen) }
                    }
                }
            }
        }
    }
    sheet?.let { OptionsSheet(it, play, player) { sheet = null } }
}

/** Die beleuchtete Anzeige oben: Sie nimmt die Farbe dessen an, was läuft. */
@Composable
private fun Display(
    play: PlayState, library: Library, standby: LiveChannel?, typed: String, hint: String?, volume: Float?, modifier: Modifier, quiet: Boolean, onSound: (() -> Unit)?, onQuality: (() -> Unit)?,
) {
    val item = play.item
    val shape = RoundedCornerShape(RoundStage)
    val soft = Color.White.copy(alpha = 0.75f)
    val number = { c: LiveChannel -> library.channelNumber[c.key]?.let { "$it  " }.orEmpty() }
    Box(modifier.fillMaxWidth().clip(shape).ambience(rememberMood(item?.title ?: standby?.name ?: "Bereit", if (item != null) item.art else standby?.logo).softly()).border(1.dp, Hairline, shape).padding(horizontal = 16.dp, vertical = 12.dp)) {
        when {
            typed.isNotEmpty() -> Row(Modifier.fillMaxSize(), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
                Text(typed, style = MaterialTheme.typography.displayMedium, fontWeight = FontWeight.Bold)
                Text(library.channels.getOrNull((typed.toIntOrNull() ?: 0) - 1)?.name ?: "Kein Sender", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            hint != null -> Text(hint, Modifier.align(Alignment.Center).semantics { liveRegion = LiveRegionMode.Polite }, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
            play.status == Status.ERROR && item != null -> Column(Modifier.fillMaxSize(), Arrangement.spacedBy(4.dp, Alignment.CenterVertically)) {
                Text(item.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(play.error.orEmpty(), Modifier.weight(1f, false).semantics { liveRegion = LiveRegionMode.Polite }, style = MaterialTheme.typography.bodyMedium, maxLines = 4, overflow = TextOverflow.Ellipsis)
                Text("▶ versucht es nochmal", style = MaterialTheme.typography.labelLarge)
            }
            item == null -> Column(Modifier.fillMaxSize(), Arrangement.spacedBy(4.dp, Alignment.CenterVertically)) {
                Text("Bereit", style = MaterialTheme.typography.headlineSmall)
                Text(if (standby != null) "▶ schaltet ${standby.name} ein. Oder wähle unten, was laufen soll." else "Wähle unten, was laufen soll.", style = MaterialTheme.typography.bodyMedium, color = soft)
                PoweredBy(Modifier.padding(top = 6.dp).height(42.dp))
            }
            // Die Anzeige wächst nur bis hierher mit, siehe [RemoteScreen]. Noch grösser verschwände unten die Zeit.
            else -> CompositionLocalProvider(LocalDensity provides LocalDensity.current.let { Density(it.density, it.fontScale.coerceAtMost(1.4f)) }) { Column(Modifier.fillMaxSize(), Arrangement.SpaceBetween) {
                Row(Modifier.heightIn(min = 28.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    // Was zu tun ist, braucht den Platz nötiger.
                    if (item.isLive && play.status == Status.PLAYING && play.notice == null && !quiet) LiveBadge()
                    val status = play.notice ?: if (quiet) "Fast stumm: Drück „Lauter“" else when (play.status) {
                        Status.LOADING -> "Wird geladen …"
                        Status.PLAYING -> if (item.isLive) "" else "Läuft"
                        Status.ENDED -> "Zu Ende"
                        else -> if (play.device == null) "▶ macht weiter. Nicht verbunden." else "Pausiert"
                    }
                    Text(status, Modifier.weight(1f), style = MaterialTheme.typography.labelLarge, color = if (play.notice != null || quiet) Color.White else soft, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    if (onSound != null) ActionIcon(R.drawable.ic_audio, "Kein Ton?", Modifier.size(32.dp), onClick = onSound)
                    if (onQuality != null) ActionIcon(R.drawable.ic_quality, "Qualität", Modifier.size(32.dp), onClick = onQuality)
                }
                val live = item as? Playable.Live
                val now = rememberNow()
                val programs = if (live != null) rememberPrograms(live.channel) else emptyList()
                val current = programs.firstOrNull { now in it.start until it.end }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    if (live != null) ChannelLogo(live.channel, Modifier.size(76.dp, 50.dp))
                    else if (item.art != null) Artwork(item.art, item.title, Modifier.size(38.dp, 56.dp).clip(RoundedCornerShape(8.dp)))
                    Column(Modifier.weight(1f)) {
                        Text(live?.let { number(it.channel) }.orEmpty() + item.title, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        val detail = if (live != null) current?.title else item.subtitle
                        if (detail != null) Text(detail, style = MaterialTheme.typography.bodyMedium, color = soft, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                Box(Modifier.fillMaxWidth().height(30.dp), Alignment.CenterStart) {
                    when {
                        volume != null -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            AppIcon(if (volume == 0f) R.drawable.ic_mute else R.drawable.ic_volume, "Lautstärke", Modifier.size(20.dp))
                            Bar(volume, Modifier.weight(1f).clip(CircleShape), Color.White.copy(alpha = 0.25f))
                            Text("${(volume * 100).roundToInt()}", style = MaterialTheme.typography.labelLarge)
                        }
                        current != null -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text(clock(current.start), style = MaterialTheme.typography.labelMedium)
                            Bar(current.progress(now), Modifier.weight(1f).clip(CircleShape), Color.White.copy(alpha = 0.25f))
                            Text(clock(current.end), style = MaterialTheme.typography.labelMedium)
                        }
                        !item.isLive && (item as? Playable.External)?.private != true -> SeekBar(play, LocalContext.current.graph.player) {}
                    }
                }
            } }
        }
    }
}

/** Eine Taste mit Gewicht: gibt nach, vibriert kurz und wiederholt sich auf Wunsch, solange man drückt. */
@Composable
private fun Key(
    label: String, modifier: Modifier, shape: Shape = RoundedCornerShape(RoundCard), primary: Boolean = false, enabled: Boolean = true, repeat: Boolean = false, feel: Feel = Feel.KEY,
    onPress: () -> Unit, content: @Composable () -> Unit,
) {
    val touch = rememberTouch()
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.92f else 1f, spring(0.5f, 900f), label = "Taste")
    val action by rememberUpdatedState(onPress)
    var repeated by remember { mutableStateOf(false) }
    // Schon beim Drücken und nicht erst beim Loslassen, wie bei einer echten Taste. Zweiteilige Impulse würde das Hochkommen abschneiden.
    val feeling by rememberUpdatedState(feel)
    LaunchedEffect(source) {
        source.interactions.collect {
            if (it is PressInteraction.Press) touch(feeling)
            else if (it is PressInteraction.Release && (feeling == Feel.KEY || feeling == Feel.MAIN)) touch(Feel.RELEASE)
        }
    }
    if (repeat) LaunchedEffect(pressed) {
        if (!pressed) return@LaunchedEffect
        repeated = false
        delay(450)
        while (true) { repeated = true; touch(Feel.STEP); action(); delay(130) }
    }
    val colors = MaterialTheme.colorScheme
    // Matt statt gläsern: Nur die Haupttaste leuchtet, alle anderen erkennt die Hand an Platz und Form.
    val face = if (primary) colors.primary else Color.White.copy(alpha = 0.10f)
    Box(
        modifier.graphicsLayer { scaleX = scale; scaleY = scale; alpha = if (enabled) 1f else 0.38f }.clip(shape).background(face, shape).border(1.dp, if (primary) Color.Transparent else Hairline, shape)
            // TalkBack löst die Taste aus, ohne sie zu drücken.
            .semantics { contentDescription = label; if (enabled) onClick { touch(feeling); action(); true } }
            .clickable(source, ripple(), enabled, role = Role.Button) {
                if (repeated) { repeated = false; return@clickable }
                action()
            },
        Alignment.Center,
    ) { content() }
}

@Composable
private fun Rocker(
    label: String, @DrawableRes up: Int, upLabel: String, onUp: () -> Unit, @DrawableRes down: Int, downLabel: String, onDown: () -> Unit,
    upEnabled: Boolean = true, downEnabled: Boolean = true, repeat: Boolean = false, upFeel: Feel = Feel.KEY, downFeel: Feel = Feel.KEY,
) = Column(Modifier.width(88.dp).fillMaxHeight().background(Glass, RoundedCornerShape(32.dp)), horizontalAlignment = Alignment.CenterHorizontally) {
    Key(upLabel, Modifier.weight(1f).fillMaxWidth(), RoundedCornerShape(32.dp, 32.dp, 12.dp, 12.dp), enabled = upEnabled, repeat = repeat, feel = upFeel, onPress = onUp) { AppIcon(up, null, Modifier.size(32.dp)) }
    Text(label, Modifier.padding(vertical = 4.dp), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
    Key(downLabel, Modifier.weight(1f).fillMaxWidth(), RoundedCornerShape(12.dp, 12.dp, 32.dp, 32.dp), enabled = downEnabled, repeat = repeat, feel = downFeel, onPress = onDown) { AppIcon(down, null, Modifier.size(32.dp)) }
}

// Die Höhe von 3.2: Höher schöbe sie alle Tasten darüber und darunter weg.
@Composable
private fun Pads(selected: Pad, onSelect: (Pad) -> Unit) = LocalDensity.current.let { d ->
    // Grösser hat „Weiterschauen“ neben den beiden anderen keinen Platz und verlöre den letzten Buchstaben.
    CompositionLocalProvider(LocalDensity provides Density(d.density, d.fontScale.coerceAtMost(1.15f))) {
        Segments(Pad.entries.map { it to it.label }, selected, weight = { if (it == Pad.RESUME) 1.25f else 1f }, height = 38.dp, onSelect = onSelect)
    }
}

@Composable
private fun Digits(onDigit: (Int) -> Unit, sleeping: Boolean, guide: Boolean, onSleep: () -> Unit, onGuide: () -> Unit) = Column(Modifier.fillMaxSize(), Arrangement.spacedBy(8.dp)) {
    @Composable fun RowScope.number(n: Int) = Key("$n", Modifier.weight(1f).fillMaxHeight(), feel = if (n == 5) Feel.NOTCH else Feel.KEY, onPress = { onDigit(n) }) { Text("$n", style = MaterialTheme.typography.titleLarge) }
    for (row in 0..2) Row(Modifier.weight(1f), Arrangement.spacedBy(8.dp)) { for (n in row * 3 + 1..row * 3 + 3) number(n) }
    Row(Modifier.weight(1f), Arrangement.spacedBy(8.dp)) {
        Key("Schlummer-Timer", Modifier.weight(1f).fillMaxHeight(), onPress = onSleep) { AppIcon(R.drawable.ic_timer, null, tint = if (sleeping) MaterialTheme.colorScheme.primary else LocalContentColor.current) }
        number(0)
        Key("Programm", Modifier.weight(1f).fillMaxHeight(), enabled = guide, onPress = onGuide) { AppIcon(R.drawable.ic_schedule, null) }
    }
}

/** Lieblingssender als große Tasten; ohne Favoriten die zuletzt gesehenen. */
@Composable
private fun Favorites(library: Library, favorites: List<String>, recent: List<LiveChannel>, playing: String?, nav: NavViewModel, onTune: (LiveChannel, List<LiveChannel>) -> Unit) {
    val mine = remember(library, favorites) { favorites.mapNotNull { library.channelByKey[it.removePrefix("live:")] } }
    val shown = mine.ifEmpty { recent }
    if (shown.isEmpty()) return Empty("Hier liegen deine Lieblingssender. Tippe bei „Live-TV“ auf das Uhr-Symbol und dann auf das Herz.", "Sender ansehen") { nav.liveCategory = null; nav.select(Tab.LIVE) }
    LazyVerticalGrid(GridCells.Fixed(3), Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        items(shown, key = { it.key }) { c ->
            val shape = cardShape
            ChannelLogo(
                c, Modifier.fillMaxWidth().height(60.dp).pressable(shape) { onTune(c, if (mine.isEmpty()) library.channels else mine) }
                    .border(if (c.key == playing) 2.dp else 1.dp, if (c.key == playing) OnStage else Hairline, shape).semantics { contentDescription = c.name },
            )
        }
    }
}

@Composable
private fun Resuming(list: List<Resume>, nav: NavViewModel, onOpen: (Resume) -> Unit) {
    if (list.isEmpty()) return Empty("Angefangene Filme und Serien warten hier auf dich.", "Filme ansehen") { nav.select(Tab.MOVIES) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) {
        list.forEach { r ->
            val shape = cardShape
            Row(
                Modifier.fillMaxWidth().pressable(shape) { onOpen(r) }.background(MaterialTheme.colorScheme.surfaceContainerHigh).border(1.dp, Hairline, shape).padding(8.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Artwork(r.movie?.poster ?: r.series?.poster, r.name, Modifier.size(34.dp, 48.dp).clip(RoundedCornerShape(6.dp)))
                Column(Modifier.weight(1f)) {
                    Text(r.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(r.progress.episode?.let { if (r.progress.finished) "Nächste Folge" else episodeName(r.progress.season, it) } ?: r.remaining, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                }
                AppIcon(if (r.movie != null) R.drawable.ic_play else R.drawable.ic_chevron, null, Modifier.padding(end = 4.dp), MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun Empty(text: String, action: String, onAction: () -> Unit) = Column(
    Modifier.fillMaxSize().padding(horizontal = 24.dp), Arrangement.spacedBy(12.dp, Alignment.CenterVertically), Alignment.CenterHorizontally,
) {
    Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
    Key(action, Modifier.height(44.dp), CircleShape, onPress = onAction) { Text(action, Modifier.padding(horizontal = 20.dp), style = MaterialTheme.typography.labelLarge) }
}
