package app.meinplayer.sternenreise

import android.view.View
import android.view.ViewGroup
import android.webkit.WebView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import app.meinplayer.spiel.AMBER
import app.meinplayer.spiel.CREAM
import app.meinplayer.spiel.ParentHint
import app.meinplayer.spiel.Spoken
import app.meinplayer.spiel.moon
import app.meinplayer.spiel.shield
import app.meinplayer.spiel.tap
import kotlinx.coroutines.delay

private val Night = Color(0xFF151A3A)
private val Cream = Color(CREAM)

/** Die Seite füllt alles, darüber liegt nur, was die App zu sagen hat: Dämmerung, Feierabend und Hinweise. */
@Composable
internal fun JourneyPage(play: Journey, web: WebView?, hint: String?, open: () -> Unit) = Box(Modifier.fillMaxSize().background(Night)) {
    val owner = LocalLifecycleOwner.current
    LaunchedEffect(play) { owner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) { while (true) { delay(1000); play.second() } } }
    // Schläft die Rakete schon beim Öffnen, wird die Webansicht erst nach dem Aufwecken gebraucht.
    LaunchedEffect(play.night, play.trouble) { open() }
    val covered = play.night || play.trouble != null
    if (web != null) key(web) {
        AndroidView({ web.also { (it.parent as? ViewGroup)?.removeView(it) } }, Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.displayCutout).onSizeChanged { play.broad = it.width > it.height }) { it.visibility = if (covered) View.INVISIBLE else View.VISIBLE }
    }
    if (!covered) {
        Canvas(Modifier.fillMaxSize()) { if (play.ending) drawRect(Color(0xFF0B0E24).copy(alpha = play.dark * .5f)) }
        // Ein Tipp auf den Satz macht darunter wieder Platz.
        play.words?.let { Box(Modifier.align(Alignment.TopCenter).windowInsetsPadding(WindowInsets.displayCutout).padding(12.dp).tap("Verstanden") { play.heard() }) { Spoken(it, night = true, low = true) { dusk() } } }
        if (hint != null) ParentHint(hint)
    } else if (play.night) Quiet(if (play.over) play.words ?: NIGHT_WORDS else MORE_WORDS, if (play.over) null else "Weiterspielen", play::wake, play::leave)
    else Quiet(when (play.trouble) { Trouble.MISSING -> MISSING_WORDS; Trouble.OLD -> OLD_WORDS; else -> FAILED_WORDS }, "Noch einmal versuchen", play::again, play::leave)
}

internal const val MORE_WORDS = "Es gibt wieder etwas Zeit. Magst du weiterspielen?"
internal const val MISSING_WORDS = "Die Sternenreise startet hier gerade nicht.\nFür die Eltern: Auf dem Gerät fehlt „Android System WebView“, oder es ist ausgeschaltet."
internal const val OLD_WORDS = "Die Sternenreise startet hier gerade nicht.\nFür die Eltern: „Android System WebView“ ist auf dem Gerät zu alt. Im Play Store lässt es sich aktualisieren."
internal const val FAILED_WORDS = "Die Rakete macht eine kleine Pause. Deine Sterne sind gut aufgehoben."

/** Eine ruhige Seite mit der schlafenden Rakete: für den Feierabend und wenn etwas klemmt. Der Text steht neben oder unter ihr und nie über dem Gesicht. */
@Composable
private fun BoxScope.Quiet(text: String, go: String?, onGo: () -> Unit, onOut: () -> Unit) = BoxWithConstraints(Modifier.matchParentSize().shield()) {
    val low = maxHeight < 480.dp; val wide = maxWidth > maxHeight; val high = maxHeight; val tall = maxHeight > 900.dp
    val picture: @Composable (Modifier, Brush) -> Unit = { m, fade -> Box(m) { Image(painterResource(R.drawable.reise_schlaf), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop); Box(Modifier.fillMaxSize().background(fade)) } }
    val words: @Composable (Modifier) -> Unit = { m ->
        Column(m.verticalScroll(rememberScrollState()).padding(24.dp, 16.dp), Arrangement.spacedBy(if (low) 18.dp else 26.dp), Alignment.CenterHorizontally) {
            Text(text, Modifier.widthIn(max = 480.dp).semantics { heading(); liveRegion = LiveRegionMode.Polite }, Cream, fontSize = if (low) 18.sp else 22.sp, lineHeight = if (low) 25.sp else 31.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
            if (go != null) Pill(go, true, onGo)
            Pill("Fertig", go == null, onOut)
        }
    }
    val edge = Modifier.windowInsetsPadding(WindowInsets.displayCutout)
    if (wide) Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) { picture(Modifier.weight(1.1f).fillMaxHeight(), Brush.horizontalGradient(.7f to Color.Transparent, 1f to Night)); words(edge.weight(1f)) }
    else Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) { picture(Modifier.weight(1f).fillMaxWidth(), Brush.verticalGradient(.88f to Color.Transparent, 1f to Night)); words(edge.heightIn(max = high * .62f).padding(bottom = if (tall) 72.dp else 12.dp)) }
}

@Composable
private fun Pill(name: String, main: Boolean, act: () -> Unit) = Box(Modifier.heightIn(min = 64.dp).background(if (main) Color(AMBER) else Color(0xFF2A3266), CircleShape).tap(name, act).padding(horizontal = 26.dp), Alignment.Center) {
    Text(name, color = if (main) Night else Cream, fontSize = 18.sp, lineHeight = 21.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, maxLines = 2)
}

private fun DrawScope.dusk() { drawRect(Color(0xFF2B2F6B)); drawCircle(Color(0x44FFE7B0), size.width * .4f); val s = size.width * .15f; drawContext.transform.inset(s, s, s, s); moon(); drawContext.transform.inset(-s, -s, -s, -s) }
