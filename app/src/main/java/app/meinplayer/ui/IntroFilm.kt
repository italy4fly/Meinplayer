package app.meinplayer.ui

import android.content.Context
import android.graphics.SurfaceTexture
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaPlayer
import android.os.Bundle
import android.util.Log
import android.view.Surface
import android.view.TextureView
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import app.meinplayer.BuildConfig
import app.meinplayer.Graph
import app.meinplayer.R
import androidx.core.content.edit
import androidx.navigationevent.NavigationEventDispatcher
import androidx.navigationevent.NavigationEventHandler
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.LocalNavigationEventDispatcherOwner
import kotlinx.coroutines.delay
import java.time.LocalDate

internal var seen = false

/** Ab hier steht das fertige Logo da, und der Klang holt zum letzten Mal aus. Genau dort beginnt im Film ein ganzes Bild, darum springt der Player ohne Umweg hin. */
private const val FINISHED = 3_000L

/** An welchem Tag zuletzt der ganze Film lief. Nur auf diesem Gerät: Jedes begrüsst einmal am Tag. */
internal class IntroDay(context: Context) {
    private val store = context.getSharedPreferences("vorspann", Context.MODE_PRIVATE)
    fun full(today: LocalDate = LocalDate.now()) = store.getString("tag", null) != today.toString()
    fun seen(today: LocalDate = LocalDate.now()) = store.edit { putString("tag", today.toString()) }
}

/** Einmal je Start. Holt Android die App nur aus dem Hintergrund zurück ([saved]) oder läuft schon etwas, wäre das Logo im Weg. */
fun introFor(graph: Graph, saved: Bundle?): Intro {
    // Wer auf eine Erinnerung tippt, will die Sendung sehen und keinen Vorspann.
    val due = Intro.enabled && !seen && (!BuildConfig.V4 || graph.reminders.wanted.value == null) && saved == null && graph.player.state.value.item == null && graph.user.data.value.settings.intro
    if (Intro.enabled) seen = true
    if (!due || !BuildConfig.V4 && !BuildConfig.TV) return Intro(due)
    val full = graph.introDay.full()
    // Die Box hat einen schwachen Chip, und unter dem Film kämpfte die Seite mit ihm um den Fokus: Dort entsteht sie wie bisher erst danach.
    return Intro(true, short = !full, beneath = !BuildConfig.TV) { if (full) graph.introDay.seen() }
}

@Composable
fun IntroFilm(intro: Intro, modifier: Modifier) {
    // Neue Android-Versionen melden Zurück nicht mehr als Taste.
    BackHandler(intro.phase == Intro.Phase.PLAYING) { intro.wave() }
    if (intro.beneath && intro.phase == Intro.Phase.PLAYING) BackFirst { intro.wave() }
    val context = LocalContext.current
    val film = remember {
        object : TextureView.SurfaceTextureListener {
            var player: MediaPlayer? = null
            var surface: Surface? = null

            override fun onSurfaceTextureAvailable(texture: SurfaceTexture, width: Int, height: Int) {
                if (player != null) return
                val p = MediaPlayer().also { player = it }
                try {
                    val audio = context.getSystemService(AudioManager::class.java)
                    // Lautlos heißt lautlos, und über fremde Musik oder ein Gespräch spielt das Logo nicht drüber.
                    val quiet = audio.ringerMode != AudioManager.RINGER_MODE_NORMAL || audio.isMusicActive || audio.mode != AudioManager.MODE_NORMAL
                    p.setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
                    context.resources.openRawResourceFd(R.raw.vorspann).use { p.setDataSource(it.fileDescriptor, it.startOffset, it.length) }
                    p.setSurface(Surface(texture).also { surface = it })
                    if (quiet || intro.short) p.setVolume(0f, 0f)
                    muted = quiet
                    fun play() { p.start(); intro.started = true; Log.i("MeinPlayer", "Logo spielt, ${if (intro.short) "kurz, " else ""}Ton ${if (quiet) "aus" else "an"}") }
                    p.setOnPreparedListener { if (intro.short) it.seekTo(FINISHED, MediaPlayer.SEEK_PREVIOUS_SYNC) else play() }
                    if (intro.short) p.setOnSeekCompleteListener { if (!intro.started) play() }
                    p.setOnErrorListener { _, what, extra -> Log.w("MeinPlayer", "Logo spielt nicht: $what/$extra"); intro.skip(); true }
                    p.prepareAsync()
                } catch (e: Exception) { Log.w("MeinPlayer", "Logo spielt nicht", e); intro.skip() }
            }
            var muted = false
            override fun onSurfaceTextureSizeChanged(texture: SurfaceTexture, width: Int, height: Int) = Unit
            override fun onSurfaceTextureUpdated(texture: SurfaceTexture) { if (intro.started) intro.pictured = true }
            override fun onSurfaceTextureDestroyed(texture: SurfaceTexture): Boolean { release(); return true }
            fun release() { player?.release(); player = null; surface?.release(); surface = null }
        }
    }
    DisposableEffect(film) { onDispose { film.release() } }
    // Mitten im Klang einzusteigen knackte sonst.
    if (intro.short) LaunchedEffect(intro.started) { if (intro.started && !film.muted) for (i in 1..8) { runCatching { film.player?.setVolume(i / 8f, i / 8f) }; delay(15) } }
    LaunchedEffect(film) { snapshotFlow { intro.strength.value }.collect { v -> if (!film.muted && v < 1f) runCatching { film.player?.setVolume(v, v) } } }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { film.release(); intro.skip() }
    AndroidView({ TextureView(it).apply { isOpaque = false; surfaceTextureListener = film } }, modifier)
}

/** Die Startseite unter dem Film meldet ihr eigenes Zurück später an und bekäme es darum zuerst. Hier geht der Film vor. */
@Composable
private fun BackFirst(onBack: () -> Unit) {
    val dispatcher = LocalNavigationEventDispatcherOwner.current?.navigationEventDispatcher ?: return
    DisposableEffect(dispatcher) {
        val first = object : NavigationEventHandler<NavigationEventInfo>(NavigationEventInfo.None, isBackEnabled = true) { override fun onBackCompleted() = onBack() }
        dispatcher.addHandler(first, NavigationEventDispatcher.PRIORITY_OVERLAY)
        onDispose { first.remove() }
    }
}
