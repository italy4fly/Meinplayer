package app.meinplayer.autoprobe

import android.content.Context
import android.view.LayoutInflater
import android.widget.FrameLayout
import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.FlowRowScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import kotlinx.coroutines.delay

internal val Night = Color(0xFF0B0F17)
internal val Raised = Color(0xFF1B2433)
internal val Gold = Color(0xFFF5B84B)
internal val Bright = Color(0xFFEEF2FA)
internal val Soft = Color(0xFFAEB9CC)

@Composable
internal fun ProbeTheme(content: @Composable () -> Unit) =
    MaterialTheme(darkColorScheme(primary = Gold, onPrimary = Night, background = Night, surface = Night, onSurface = Bright), content = content)

/** Alles auf der Anzeige im Auto; [video] ist das eigentliche Bild, in den Tests ein Standbild. */
@Composable
internal fun CarScreen(session: Session, info: Info, video: @Composable () -> Unit) = ProbeTheme {
  // Eine grosse Schrift am Handy gilt auch im Auto und würde dort die Knöpfe sprengen; die Schrift hier ist schon gross.
  val density = LocalDensity.current
  CompositionLocalProvider(LocalDensity provides Density(density.density, minOf(1f, density.fontScale))) {
    Box(Modifier.fillMaxSize().background(if (session.page == Page.FILM) Color.Black else Night)) {
        when (session.page) {
            Page.START -> if (!session.inCar) OnPhonePage(info) else StartPage(session, info)
            Page.FILM -> FilmPage(session, info, video)
            Page.LOCKED -> LockedPage(session, info)
        }
    }
  }
}

@Composable
private fun CalmPage(info: Info, content: @Composable () -> Unit) =
    Column(Modifier.fillMaxSize().safeDrawingPadding().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), Arrangement.spacedBy(20.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) { content() }
        InfoLine(info)
    }

@Composable
private fun OnPhonePage(info: Info) = CalmPage(info) {
    Title("Nur auf der Anzeige im Auto")
    Text("Auf dem Handy läuft hier kein Film. Öffne die Probe im geparkten Auto über Android Auto.", color = Soft, fontSize = 24.sp, lineHeight = 32.sp, textAlign = TextAlign.Center)
}

@Composable
private fun StartPage(session: Session, info: Info) = CalmPage(info) {
    val resume = session.resumeMs
    Title("MeinPlayer Auto Probe")
    FlowRow(horizontalArrangement = Arrangement.spacedBy(24.dp, Alignment.CenterHorizontally), verticalArrangement = Arrangement.spacedBy(24.dp)) {
        CarButton(if (resume == null) "Film starten" else "Weiter bei ${clockText(resume)}", main = true, big = true) { session.start() }
        if (resume != null) CarButton("Von vorne", big = true) { session.start(fromBeginning = true) }
        if (resume != null) CarButton("Andere Bildart", big = true) { session.start(otherPicture = true) }
    }
    Text(session.problem ?: if (resume == null) "Nur im geparkten Auto" else "Nur im geparkten Auto. Bild schwarz? Dann «Andere Bildart».", color = if (session.problem != null) Gold else Soft, fontSize = 24.sp, lineHeight = 32.sp, textAlign = TextAlign.Center)
}

@Composable
private fun LockedPage(session: Session, info: Info) = CalmPage(info) {
    Title("Während der Fahrt gesperrt")
    Text(
        when {
            info.mayRelease -> "Das Auto steht. Du kannst die Sperre jetzt aufheben."
            info.signal -> "Sobald das Auto einige Sekunden steht, kannst du die Sperre aufheben."
            else -> "Zurzeit kommt kein GPS-Signal. Ohne Signal bleibt es gesperrt."
        }, color = Soft, fontSize = 24.sp, lineHeight = 32.sp, textAlign = TextAlign.Center,
    )
    CarButton("Sperre aufheben", main = true, big = true, enabled = info.mayRelease) { session.unlock() }
}

@Composable
private fun FilmPage(session: Session, info: Info, video: @Composable () -> Unit) {
    var controls by remember { mutableStateOf(true) }
    var taps by remember { mutableIntStateOf(0) }
    BackHandler { session.interrupt("Von dir beendet") }
    // Hält etwas anderes als du den Film an, etwa ein Anruf, kommen die Knöpfe zurück, statt dass ein stummes Standbild bleibt.
    val playing = session.film.playing
    if (!playing) controls = true
    LaunchedEffect(controls, taps, playing) { if (controls && playing) { delay(6_000); controls = false } }
    video()
    Box(Modifier.fillMaxSize().clickable(remember { MutableInteractionSource() }, null, onClickLabel = "Knöpfe zeigen oder ausblenden") { controls = !controls || !playing })
    if (controls) BoxWithConstraints(Modifier.fillMaxSize()) {
        InfoLine(info, Modifier.align(Alignment.TopCenter).fillMaxWidth().background(Color.Black.copy(alpha = .88f)).safeDrawingPadding().padding(24.dp, 12.dp))
        FlowRow(
            Modifier.align(Alignment.BottomCenter).safeDrawingPadding().padding(24.dp).widthIn(max = 1100.dp).fillMaxWidth(),
            Arrangement.spacedBy(24.dp), Arrangement.spacedBy(24.dp), maxItemsInEachRow = if (maxWidth < 760.dp) 3 else 5, // hochkant passen nicht alle nebeneinander
        ) {
            FilmButton("−10 s") { taps++; session.skip(-10_000) }
            FilmButton(if (session.film.playing) "Pause" else "Weiter", main = true) { taps++; session.toggle() }
            FilmButton("+10 s") { taps++; session.skip(10_000) }
            FilmButton(if (session.fill) "Einpassen" else "Ausfüllen") { taps++; session.changeFit() }
            FilmButton("Beenden") { session.interrupt("Von dir beendet") }
        }
    }
}

@Composable
private fun FlowRowScope.FilmButton(text: String, main: Boolean = false, onClick: () -> Unit) = CarButton(text, Modifier.weight(1f), main, onClick = onClick)

@Composable
private fun CarButton(text: String, modifier: Modifier = Modifier, main: Boolean = false, big: Boolean = false, enabled: Boolean = true, onClick: () -> Unit) = Button(
    onClick, modifier.heightIn(min = if (big) 96.dp else 80.dp), enabled, RoundedCornerShape(20.dp),
    ButtonDefaults.buttonColors(if (main) Gold else Raised, if (main) Night else Bright, Raised, Soft),
    contentPadding = PaddingValues(if (big) 40.dp else 6.dp, 8.dp),
) { Text(text, fontSize = if (big) 32.sp else 24.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false) }

@Composable
private fun Title(text: String) = Text(text, color = Bright, fontSize = 40.sp, lineHeight = 48.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)

@Composable
private fun InfoLine(info: Info, modifier: Modifier = Modifier) = Text(
    "Anzeige ${info.screen}  ·  Film ${info.film}  ·  Verlorene Bilder ${info.dropped}  ·  Berührung ${if (info.touched) "ja" else "noch keine"}  ·  Sperre: ${info.lock}",
    modifier, color = Soft, fontSize = 20.sp, lineHeight = 26.sp, textAlign = TextAlign.Center,
)

/** Das Filmbild. Die Anzeige bleibt nur an, während der Film wirklich läuft. */
@OptIn(UnstableApi::class)
@Composable
internal fun FilmSurface(session: Session) {
    val film = session.film as? ExoFilm ?: return
    AndroidView(
        { context: Context -> if (session.texture) LayoutInflater.from(context).inflate(R.layout.film_textur, FrameLayout(context), false) as PlayerView else PlayerView(context).apply { useController = false } }, Modifier.fillMaxSize(),
        onRelease = { it.player = null },
    ) {
        it.player = film.player
        it.keepScreenOn = film.playing
        it.resizeMode = if (session.fill) AspectRatioFrameLayout.RESIZE_MODE_ZOOM else AspectRatioFrameLayout.RESIZE_MODE_FIT
    }
}
