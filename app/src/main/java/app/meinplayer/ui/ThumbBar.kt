package app.meinplayer.ui

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioManager
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import app.meinplayer.BuildConfig
import app.meinplayer.R
import app.meinplayer.playback.PlayState
import app.meinplayer.playback.Playable
import app.meinplayer.playback.PlaybackController

/** Ein Knopf des Players. @param word steht darunter, wenn Platz ist  @param on ist eingeschaltet, dann leuchtet er  @param description sagt TalkBack */
internal class Tool(val icon: Int, val word: String, val description: String, val enabled: Boolean = true, val tint: Color = Color.White, val on: Boolean = false, val onClick: () -> Unit)

/** Umschalten und Springen, in der gewohnten Reihenfolge und immer am selben Platz. */
private fun skips(state: PlayState, controller: PlaybackController, onTouch: () -> Unit): List<Tool> {
    val item = state.item
    val live = item?.isLive == true
    val steps = item is Playable.Live || item is Playable.Show
    return listOfNotNull(
        Tool(R.drawable.ic_previous, if (live) "Voriger" else "Vorige", if (live) "Voriger Sender" else "Vorige Folge", controller.canStep(-1)) { onTouch(); controller.step(-1) }.takeIf { steps },
        Tool(R.drawable.ic_replay10, "−10 s", "10 Sekunden zurück", state.canSeek) { onTouch(); controller.seekBy(-10_000) }.takeIf { !live },
        Tool(R.drawable.ic_forward10, "+10 s", "10 Sekunden vor", state.canSeek) { onTouch(); controller.seekBy(10_000) }.takeIf { !live },
        Tool(R.drawable.ic_next, if (live) "Nächster" else "Nächste", if (live) "Nächster Sender" else "Nächste Folge", controller.canStep(1)) { onTouch(); controller.step(1) }.takeIf { steps },
    )
}

/**
 * Aufgeklappt hält man das Handy mit beiden Händen: Links unter dem Daumen liegt das Umschalten und Springen, ganz rechts Abspielen und Pause.
 * Über dem Scharnier liegt nichts, dort knickt das Glas, und kein Daumen kommt hin.
 */
@Composable
internal fun ThumbBar(state: PlayState, controller: PlaybackController, seam: Dp?, left: List<Tool>, right: List<Tool>, onTouch: () -> Unit) {
    val before = with(LocalDensity.current) { WindowInsets.safeDrawing.getLeft(this, LocalLayoutDirection.current).toDp() } + BAR_EDGE
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val middle = seam?.let { it - before } ?: (maxWidth / 2)
        val near = skips(state, controller, onTouch) + left
        val nearWidth = ((middle - 20.dp) / near.size).coerceAtMost(76.dp)
        val farWidth = ((maxWidth - middle - 20.dp - 72.dp) / right.size).coerceAtMost(76.dp)
        val normal = MaterialTheme.typography.labelMedium
        val fits = wordsFit(near, nearWidth) && wordsFit(right, farWidth)
        // Ohne Scharnier darf die Leiste über die Mitte hinausreichen: Lieber das, als mit grosser Schrift nur noch Symbole zu zeigen.
        val even = ((maxWidth - 20.dp - 72.dp) / (near.size + right.size)).coerceAtMost(116.dp)
        val fine = normal.copy(fontSize = normal.fontSize * 0.9f, letterSpacing = 0.sp)
        val spread = !BuildConfig.HINGE && !fits
        val style = if (!spread || wordsFit(near + right, even)) normal else fine
        val words = fits || spread && wordsFit(near + right, even, style)
        val nearCell = if (spread && words) even else nearWidth
        val farCell = if (spread && words) even else farWidth
        Row(
            Modifier.fillMaxWidth().height(76.dp)
                // Ein Tipp knapp daneben soll nicht gleich alles ausblenden.
                .pointerInput(Unit) { detectTapGestures { onTouch() } }.padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            near.forEach { WordIcon(it, words, Modifier.width(nearCell), 28.dp, style) }
            Spacer(Modifier.weight(1f))
            right.forEach { WordIcon(it, words, Modifier.width(farCell), style = style) }
            PlayPause(state, controller, 60.dp, onTouch)
        }
    }
}

internal val BAR_EDGE = 12.dp
internal val BarGlass = Color(0xDE161920)
private val NoticeGlass = Color(0xFF222832)
internal val Sheen = Brush.verticalGradient(0f to Color.White.copy(alpha = 0.09f), 0.5f to Color.Transparent)

/**
 * Alles zum Bedienen auf einer einzigen Glasfläche. Hinter dem Fernsehbild gibt es nichts zum Weichzeichnen: Das Video liegt auf einer eigenen Ebene. Darum ein ruhiges, dunkles Glas.
 */
internal fun Modifier.playerPanel(): Modifier = RoundedCornerShape(28.dp).let { padding(BAR_EDGE).fillMaxWidth().clip(it).background(BarGlass).background(Sheen).border(1.dp, Rim, it) }

/** Entweder steht unter jedem Symbol sein Wort oder unter keinem: Abgeschnittene Wörter helfen niemandem. */
@Composable
private fun wordsFit(tools: List<Tool>, cell: Dp, style: TextStyle = MaterialTheme.typography.labelMedium): Boolean {
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    return remember(tools.map { it.word }, cell, density, style) { with(density) { tools.all { measurer.measure(it.word, style, softWrap = false).size.width.toDp() + 4.dp <= cell } } }
}

/** Die Werkzeuge als Reihe unter dem Bild oder auf dem Tisch, gleichmässig verteilt. */
@Composable
internal fun WordRow(tools: List<Tool>, modifier: Modifier = Modifier) = BoxWithConstraints(modifier.fillMaxWidth()) {
    val normal = MaterialTheme.typography.labelMedium
    val cell = (maxWidth / tools.size.coerceAtLeast(1)).coerceAtMost(88.dp)
    val words = wordsFit(tools, cell)
    if (words || BuildConfig.HINGE || tools.isEmpty()) return@BoxWithConstraints Row(Modifier.fillMaxWidth(), Arrangement.Center) { tools.forEach { WordIcon(it, words, Modifier.width(cell)) } }
    // Auf schmalen Handys fehlt oft nur ein Hauch: Dann sind die Wörter etwas kleiner. Mit grosser Schrift gibt es lieber zwei Reihen als Symbole, die niemand kennt.
    val fine = normal.copy(fontSize = normal.fontSize * 0.9f, letterSpacing = 0.sp)
    val small = wordsFit(tools, cell, fine)
    val half = (tools.size + 1) / 2
    val wide = (maxWidth / half).coerceAtMost(110.dp)
    val two = !small && wordsFit(tools, wide)
    Column { tools.chunked(if (two) half else tools.size).forEach { row -> Row(Modifier.fillMaxWidth(), Arrangement.Center) { row.forEach { WordIcon(it, small || two, Modifier.width(if (two) wide else cell), style = if (small) fine else normal) } } } }
}

@Composable
private fun WordIcon(tool: Tool, words: Boolean, modifier: Modifier, icon: Dp = 24.dp, style: TextStyle = MaterialTheme.typography.labelMedium) = Column(
    modifier.height(60.dp).clip(RoundedCornerShape(18.dp)).clickable(tool.enabled, role = Role.Button, onClick = tool.onClick).semantics { contentDescription = tool.description; if (tool.on) stateDescription = "Eingeschaltet" },
    Arrangement.Center, Alignment.CenterHorizontally,
) {
    val fade = if (tool.enabled) 1f else 0.35f
    AppIcon(tool.icon, null, Modifier.size(28.dp).padding((28.dp - icon) / 2), (if (tool.on) accentText else tool.tint).copy(alpha = fade))
    if (words) Text(tool.word, Modifier.padding(top = 2.dp), Color.White.copy(alpha = 0.85f * fade), style = style, maxLines = 1, softWrap = false)
}

/** Warum gerade kein Bild kommt. TalkBack liest es von selbst vor, ohne etwas zu unterbrechen. */
@Composable
internal fun Notice(text: String, modifier: Modifier = Modifier) = Text(
    text, modifier.widthIn(max = 480.dp).clip(RoundedCornerShape(22.dp)).background(NoticeGlass).border(1.dp, Rim, RoundedCornerShape(22.dp)).padding(14.dp, 11.dp).semantics { liveRegion = LiveRegionMode.Polite },
    // Bricht der Text um, soll nicht ein einzelnes Wort übrig bleiben.
    Color.White, style = MaterialTheme.typography.bodyLarge.copy(lineBreak = LineBreak.Heading), textAlign = TextAlign.Center,
)

/** Lautstärke dieses Handys. Drückt jemand die Tasten am Rand, geht der Regler mit. */
@Composable
internal fun VolumeRow(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val audio = remember(context) { context.getSystemService(AudioManager::class.java) }
    val max = remember(audio) { audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1) }
    var level by remember(audio) { mutableIntStateOf(audio.getStreamVolume(AudioManager.STREAM_MUSIC)) }
    // Android kennt nur wenige Stufen. Unter dem Finger soll der Regler trotzdem nicht springen.
    var held by remember { mutableStateOf<Float?>(null) }
    DisposableEffect(audio) {
        val keys = object : BroadcastReceiver() {
            override fun onReceive(c: Context, i: Intent) { level = audio.getStreamVolume(AudioManager.STREAM_MUSIC) }
        }
        ContextCompat.registerReceiver(context, keys, IntentFilter("android.media.VOLUME_CHANGED_ACTION"), ContextCompat.RECEIVER_NOT_EXPORTED)
        onDispose { context.unregisterReceiver(keys) }
    }
    val shown = held ?: (level.toFloat() / max)
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        AppIcon(if (shown < 0.5f / max) R.drawable.ic_mute else R.drawable.ic_volume, null, tint = Color.White.copy(alpha = 0.85f))
        SlimSlider(
            shown, {
                held = it
                val next = Math.round(it * max)
                // Bei „Bitte nicht stören“ lässt Android die Lautstärke manchmal nicht verstellen.
                if (next != level) try { audio.setStreamVolume(AudioManager.STREAM_MUSIC, next, 0); level = next } catch (_: SecurityException) { }
            }, "Lautstärke", Modifier.weight(1f).padding(start = 12.dp).semantics { stateDescription = "${Math.round(shown * 100)} %" }, reach = 48.dp,
        ) { held = null }
    }
}
