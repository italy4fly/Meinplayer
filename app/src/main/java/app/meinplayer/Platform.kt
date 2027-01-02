package app.meinplayer

import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.isImeVisible
import android.content.ClipboardManager
import android.content.Context
import android.os.SystemClock
import android.widget.Toast
import androidx.annotation.DrawableRes
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import app.meinplayer.core.Episode
import app.meinplayer.core.Movie
import app.meinplayer.core.MovieDetails
import app.meinplayer.core.Series
import app.meinplayer.core.search.Kind
import app.meinplayer.data.Library
import app.meinplayer.ui.NavViewModel
import app.meinplayer.ui.Screen
import app.meinplayer.ui.Sieve
import app.meinplayer.ui.ThemeRow
import app.meinplayer.ui.finds
import app.meinplayer.ui.DownloadSettings
import app.meinplayer.ui.HomeRoleButton
import app.meinplayer.ui.RemoteSettings
import app.meinplayer.ui.ReportSettings
import androidx.compose.ui.graphics.nativeCanvas
import coil3.Image
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.toBitmap

// Was Handy und PC verschieden lösen. Das Gegenstück steht unter pc/src.

const val ON_PC = false
/** Zwei Verläufe zusammenzählen kann Android erst ab 9. Davor malt es jeden Verlauf über ein kleines Bild und kennt den Index nicht, um den es in Paint.kt geht. */
internal val ADDS_LIGHT = android.os.Build.VERSION.SDK_INT >= 28
/** Behält die Grafik ein fertiges Bild? Siehe kept in Paint.kt. Davor baut Compose solche Ebenen mit Umwegen; dort wird lieber jedes Mal gemalt. */
internal val KEEPS_LAYERS = android.os.Build.VERSION.SDK_INT >= 29
/** Malt gerade die Grafik des Geräts und nicht ein Foto oder ein Test? */
internal fun androidx.compose.ui.graphics.Canvas.onGpu() = nativeCanvas.isHardwareAccelerated
/** Die Oberfläche der Version 4.0. Der Fernseher und der PC behalten ihre eigene. */
val V4 = BuildConfig.V4
/** Was nur Sinn hat, wo das Bild selbst läuft: kleines Bild, Bild im Bild, Erinnerungen, „Wer schaut gerade?“. Auf der Fernbedienung läuft nie eines, und sie schläft die meiste Zeit. */
internal val PLAYS_HERE = BuildConfig.V4 && !BuildConfig.REMOTE
/** "Tippe auf …" oder "Klicke auf …" */
const val TAP = "Tippe"
/** Ein Tablet nennt die App nicht „Handy“; das Fold bleibt auch aufgeklappt eines. Der [Graph] weiss es, bevor es jemand liest. */
internal var onTablet = false
    private set
/** „Handy“ oder „Tablet“, für alle Sätze über dieses Gerät. */
internal val GADGET get() = if (onTablet) "Tablet" else "Handy"
val THIS_DEVICE get() = if (BuildConfig.TV) "deine Box" else "dein $GADGET"
/** Es zählt der ganze Bildschirm: In einem geteilten Fenster bleibt ein Tablet ein Tablet. */
internal fun lookAtDevice(context: Context) {
    val m = android.util.DisplayMetrics()
    @Suppress("DEPRECATION") context.getSystemService(android.hardware.display.DisplayManager::class.java).getDisplay(android.view.Display.DEFAULT_DISPLAY)?.getRealMetrics(m)
    onTablet = !BuildConfig.TV && !BuildConfig.HINGE && minOf(m.widthPixels, m.heightPixels) >= 600 * m.density && m.density > 0
}

/** Millisekunden seit dem Einschalten; läuft auch weiter, wenn jemand die Uhr stellt. */
fun sinceBoot(): Long = SystemClock.elapsedRealtime()

/** Der Bildschirm bleibt an, solange das hier zu sehen ist. */
@Composable
fun KeepAwake() {
    val view = LocalView.current
    DisposableEffect(view) { view.keepScreenOn = true; onDispose { view.keepScreenOn = false } }
}

@Composable
fun appGraph(): Graph = LocalContext.current.graph

@Composable
fun picture(@DrawableRes id: Int): Painter = painterResource(id)

@Composable
fun rememberToast(): (String) -> Unit { val context = LocalContext.current; return { Toast.makeText(context, it, Toast.LENGTH_LONG).show() } }

/** Liest die Zwischenablage erst beim Aufruf. */
@Composable
fun rememberClipboard(): () -> String {
    val context = LocalContext.current
    return { context.getSystemService(ClipboardManager::class.java).primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty() }
}

fun ImageRequest.Builder.readable() = allowHardware(false)
fun Image.pixels(): IntArray = toBitmap().let { b -> IntArray(b.width * b.height).also { b.getPixels(it, 0, b.width, 0, 0, b.width, b.height) } }

/** Am Handy leistet das langes Drücken. */
fun Modifier.onRightClick(@Suppress("UNUSED_PARAMETER") action: (() -> Unit)?) = this

/** Erklärung zu einem Symbol, wenn die Maus darauf ruht. */
@Composable
fun Hint(@Suppress("UNUSED_PARAMETER") text: String, modifier: Modifier, content: @Composable () -> Unit) = androidx.compose.foundation.layout.Box(modifier) { content() }

@Composable
fun Sideways(@Suppress("UNUSED_PARAMETER") state: LazyListState, content: @Composable () -> Unit) = content()

@Composable
fun WithScrollbar(@Suppress("UNUSED_PARAMETER") state: LazyGridState, content: @Composable () -> Unit) = content()

@Composable
fun PlatformSettings() { DownloadSettings(); if (appGraph().remote) RemoteSettings(); appGraph().playroom?.Settings(); ReportSettings() }

@Composable
fun LoginExtras() { if (appGraph().remote) HomeRoleButton() }

/** Eine Zeile für die Startseite, falls auf einem anderen eigenen Gerät etwas läuft; sonst null. */
@Composable
fun rememberElsewhere(): (@Composable () -> Unit)? = if (V4) app.meinplayer.ui.elsewhereLine() else null

// Downloads: Ist der Schalter dafür aus, zeigt nichts davon etwas an.

@Composable
fun hasDownloads(): Boolean = appGraph().downloads != null

/** Eine Zeile für die Startseite und ob schon etwas geladen ist; null ohne Downloads. */
@Composable
fun rememberDownloads(onOpen: () -> Unit): Pair<Boolean, @Composable () -> Unit>? = app.meinplayer.ui.downloadLine(onOpen)

/** @param wide eine ganze Zeile mit Text statt nur ein Zeichen */
@Composable
fun FilmDownload(movie: Movie, library: Library, details: MovieDetails?, wide: Boolean = false, modifier: Modifier = Modifier) = app.meinplayer.ui.FilmMark(movie, library, details, wide, modifier)

@Composable
fun EpisodeDownload(series: Series, episode: Episode, all: List<Episode>, modifier: Modifier) = app.meinplayer.ui.EpisodeMark(series, episode, all, modifier)

@Composable
fun NextDownloads(series: Series, all: List<Episode>, loading: Boolean, modifier: Modifier = Modifier) = app.meinplayer.ui.NextMarks(series, all, loading, modifier)

// Neue Suche: Ist der Schalter dafür aus, zeigt nichts davon etwas an.

/** Filter und Sortierung über der Film- oder Serienliste. */
@Composable
fun rememberSieve(library: Library, kind: Kind, category: String?, nav: NavViewModel): Sieve? = app.meinplayer.ui.listSieve(library, kind, category, nav)

/** Themenreihen für die Startseite. */
@Composable
fun rememberThemes(library: Library, nav: NavViewModel, covered: Boolean): List<ThemeRow> = app.meinplayer.ui.themeRows(library, nav, covered).take(3)

/** Führt von einem Namen zu allem, was von dieser Person bekannt ist. */
@Composable
fun personLink(nav: NavViewModel): ((String) -> Unit)? = appGraph().finds?.let { { name -> nav.follow(Screen.Person(name)) } }

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun keyboardOpen(): Boolean = WindowInsets.isImeVisible
