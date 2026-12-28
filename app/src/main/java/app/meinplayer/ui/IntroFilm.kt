package app.meinplayer.ui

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
import app.meinplayer.Graph
import app.meinplayer.R

private var seen = false

/** Einmal je Start. Holt Android die App nur aus dem Hintergrund zurück ([saved]) oder läuft schon etwas, wäre das Logo im Weg. */
fun introFor(graph: Graph, saved: Bundle?): Intro {
    val due = Intro.enabled && !seen && saved == null && graph.player.state.value.item == null && graph.user.data.value.settings.intro
    if (Intro.enabled) seen = true
    return Intro(due)
}

@Composable
fun IntroFilm(intro: Intro, modifier: Modifier) {
    // Neue Android-Versionen melden Zurück nicht mehr als Taste.
    BackHandler(intro.phase == Intro.Phase.PLAYING) { intro.skip() }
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
                    if (quiet) p.setVolume(0f, 0f)
                    muted = quiet
                    p.setOnPreparedListener { it.start(); intro.started = true; Log.i("MeinPlayer", "Logo spielt, Ton ${if (quiet) "aus" else "an"}") }
                    p.setOnErrorListener { _, what, extra -> Log.w("MeinPlayer", "Logo spielt nicht: $what/$extra"); intro.skip(); true }
                    p.prepareAsync()
                } catch (e: Exception) { Log.w("MeinPlayer", "Logo spielt nicht", e); intro.skip() }
            }
            var muted = false
            override fun onSurfaceTextureSizeChanged(texture: SurfaceTexture, width: Int, height: Int) = Unit
            override fun onSurfaceTextureUpdated(texture: SurfaceTexture) = Unit
            override fun onSurfaceTextureDestroyed(texture: SurfaceTexture): Boolean { release(); return true }
            fun release() { player?.release(); player = null; surface?.release(); surface = null }
        }
    }
    DisposableEffect(film) { onDispose { film.release() } }
    LaunchedEffect(film) { snapshotFlow { intro.strength.value }.collect { v -> if (!film.muted && v < 1f) runCatching { film.player?.setVolume(v, v) } } }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { film.release(); intro.skip() }
    AndroidView({ TextureView(it).apply { isOpaque = false; surfaceTextureListener = film } }, modifier)
}
