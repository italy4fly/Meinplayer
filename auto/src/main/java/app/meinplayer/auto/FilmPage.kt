package app.meinplayer.auto

import androidx.compose.ui.unit.Dp
import androidx.compose.foundation.border
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.draw.drawWithCache
import android.content.Context
import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import kotlinx.coroutines.delay

@Composable
internal fun FilmPage(session: Session, video: @Composable () -> Unit) {
    var controls by remember { mutableStateOf(true) }
    var taps by remember { mutableIntStateOf(0) }
    // Hält etwas anderes als du den Film an, etwa ein Anruf, kommen die Knöpfe zurück, statt dass ein stummes Standbild bleibt.
    val playing = session.film.playing && !session.waiting
    if (!playing) controls = true
    LaunchedEffect(controls, taps, playing) { if (controls && playing) { delay(6_000); controls = false } }
    if (session.play != null) video()
    Box(Modifier.fillMaxSize().clickable(remember { MutableInteractionSource() }, null, onClickLabel = "Knöpfe zeigen oder ausblenden") { controls = !controls || !playing })
    if (controls) Controls(session) { taps++ }
    val notice = session.notice
    if (notice == null) { if (session.waiting) Box(Modifier.fillMaxSize(), Alignment.Center) { Turning(Modifier.background(Color(0xE6161920), CircleShape).padding(14.dp)) } }
    // Zwischen Titel und Balken, damit beide frei bleiben.
    else Box(Modifier.fillMaxSize().safeDrawingPadding().padding(Gap, Gap + Touch, Gap, Gap + Main + if (session.bar) 80.dp else 26.dp), Alignment.Center) {
        Row(Modifier.background(Color(0xE6161920), RoundedCornerShape(24.dp)).border(1.dp, Rim, RoundedCornerShape(24.dp)).padding(20.dp, 10.dp), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
            if (session.waiting) Turning(Modifier, 40.dp)
            Words(notice, Modifier.weight(1f, false), lines = 3, center = true)
        }
    }
}

@Composable
private fun Controls(session: Session, onTap: () -> Unit) = Box(Modifier.fillMaxSize()) {
    val live = session.live
    Row(
        Modifier.align(Alignment.TopCenter).fillMaxWidth().background(Brush.verticalGradient(0f to Color.Black.copy(alpha = .9f), .78f to Color.Black.copy(alpha = .78f), 1f to Color.Transparent)).safeDrawingPadding().padding(Gap, Gap, Gap, 40.dp),
        Arrangement.spacedBy(Gap), Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Words(session.title, size = 28.sp, bold = true)
            if (live) { session.show?.let { Words("Jetzt: ${it.title}") }; session.later?.let { Words("Danach: ${it.title}", color = Soft) } }
            else session.line?.let { Words(it, color = Soft) }
        }
        CarButton(if (session.fill) "Einpassen" else "Ausfüllen", Modifier.width(150.dp)) { onTap(); session.changeFit() }
    }
    BoxWithConstraints(Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = .75f), Color.Black.copy(alpha = .92f)))), Alignment.BottomCenter) {
        val few = maxWidth < 700.dp // hochkant passen nicht alle nebeneinander
        Column(Modifier.safeDrawingPadding().padding(Gap, 32.dp, Gap, Gap).widthIn(max = 1100.dp).fillMaxWidth().panel(if (session.bar) Touch - 30.dp else 0.dp)) {
            if (session.bar) Bar(session, onTap)
            val buttons = listOfNotNull<@Composable RowScope.() -> Unit>(
                if (!live) ({ FilmButton("−10 s", session.canSeek) { onTap(); session.skip(-10_000) } }) else if (session.canZap) ({ FilmButton("Voriger\nSender") { onTap(); session.zap(-1) } }) else null,
                { FilmButton(if (session.parked || session.play != null && !session.film.playing && !session.mending) "Weiter" else "Pause", main = true) { onTap(); session.toggle() } },
                if (!live) ({ FilmButton("+10 s", session.canSeek) { onTap(); session.skip(10_000) } }) else if (session.canZap) ({ FilmButton("Nächster\nSender") { onTap(); session.zap(1) } }) else null,
                if (session.play?.after != null) ({ FilmButton("Nächste") { onTap(); session.next() } }) else null,
                { FilmButton("Beenden") { session.quit() } },
            )
            // Zeilen statt FlowRow: Dort endete der letzte Knopf ein paar Punkte vor dem Rand.
            Column(verticalArrangement = Arrangement.spacedBy(Gap)) { buttons.chunked(if (few) 3 else 5).forEach { some -> Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(Gap)) { some.forEach { it() } } } }
        }
    }
}

/** Eine Fläche aus Glas hinter Balken und Knöpfen. Nur gemalt und etwas grösser als sie: Kein Knopf rückt deswegen. @param skip so viel oben ist nur Fläche zum Antippen */
private fun Modifier.panel(skip: Dp) = drawWithCache {
    val out = 18.dp.toPx(); val line = 1.dp.toPx(); val at = Offset(-out, skip.toPx() - out); val area = Size(size.width + 2 * out, size.height - skip.toPx() + 2 * out); val round = CornerRadius(40.dp.toPx())
    val shine = Brush.verticalGradient(listOf(Color(0x1FA9C1DC), Color(0x0AA9C1DC)), at.y, at.y + area.height); val rim = Rim; val pen = Stroke(line)
    onDrawBehind { drawRoundRect(Color(0xC70F1218), at, area, round); drawRoundRect(shine, at, area, round); drawRoundRect(rim, at, area, round, style = pen) }
}

private val Session.bar get() = !live && duration > 0

/** Antippen oder schieben springt dorthin. Der Balken ist dünn, die Fläche dafür so gross wie ein Knopf. Sie liegt über dem Balken: Wer einen Knopf etwas zu hoch trifft, soll nicht springen. */
@Composable
private fun Bar(session: Session, onTap: () -> Unit) {
    var drag by remember { mutableFloatStateOf(-1f) }
    val duration by rememberUpdatedState(session.duration); val at = if (drag >= 0) (drag * duration).toLong() else session.at
    fun jump(to: Float) { onTap(); session.seek((to * duration).toLong()) }
    Row(Modifier.fillMaxWidth().padding(bottom = Gap), Arrangement.spacedBy(20.dp), Alignment.Bottom) {
        Words(clockText(at), bold = drag >= 0)
        Box(
            Modifier.weight(1f).height(Touch).semantics { contentDescription = "Stelle im Film"; progressBarRangeInfo = ProgressBarRangeInfo(at.toFloat() / duration, 0f..1f); setProgress { jump(it); true } }
                .pointerInput(Unit) { detectTapGestures { jump((it.x / size.width).coerceIn(0f, 1f)) } }
                .pointerInput(Unit) { detectHorizontalDragGestures({ drag = (it.x / size.width).coerceIn(0f, 1f) }, { jump(drag); drag = -1f }, { drag = -1f }) { change, _ -> onTap(); drag = (change.position.x / size.width).coerceIn(0f, 1f) } },
            Alignment.BottomCenter,
        ) { Box(Modifier.height(30.dp), Alignment.Center) { Meter(at.toFloat() / duration, Modifier.fillMaxWidth(), if (drag >= 0) 14.dp else 10.dp, knob = true) } }
        Words(clockText(duration), color = Soft)
    }
}

@Composable
private fun RowScope.FilmButton(text: String, enabled: Boolean = true, main: Boolean = false, onClick: () -> Unit) = CarButton(text, Modifier.weight(1f).height(Main), enabled = enabled, light = main, onClick = onClick)

/** Das Filmbild. Die Anzeige bleibt nur an, während der Film wirklich läuft. */
@OptIn(UnstableApi::class)
@Composable
internal fun FilmSurface(session: Session) {
    val film = session.film as? ExoFilm ?: return
    AndroidView({ context: Context -> PlayerView(context).apply { useController = false } }, Modifier.fillMaxSize(), onRelease = { it.player = null }) {
        it.player = film.player
        it.keepScreenOn = film.playing
        it.resizeMode = if (session.fill) AspectRatioFrameLayout.RESIZE_MODE_ZOOM else AspectRatioFrameLayout.RESIZE_MODE_FIT
    }
}
