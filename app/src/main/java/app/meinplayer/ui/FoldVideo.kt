package app.meinplayer.ui

import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.PixelCopy
import android.view.SurfaceView
import android.view.View
import androidx.activity.compose.LocalActivity
import androidx.annotation.OptIn
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.PlayerView
import app.meinplayer.BuildConfig
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

/**
 * Das Fernsehbild liegt hinter der App und bliebe vom Glas unberührt. Solange geklappt wird, holt sich die App laufend eine Kopie davon.
 * Das letzte Bild überbrückt auch den Moment, in dem Android den Bildschirm wechselt.
 */
@OptIn(UnstableApi::class)
@Composable
internal fun VideoBehindGlass(view: PlayerView?) {
    if (!BuildConfig.HINGE || view == null || !FoldGlass.active || LocalActivity.current?.isInMultiWindowMode == true) return
    var frame by remember { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(view) {
        // Zwei im Wechsel: Das eine ist zu sehen, während das andere gefüllt wird.
        val spare = arrayOfNulls<Bitmap>(2)
        var turn = 0
        while (true) {
            val began = SystemClock.elapsedRealtime()
            val video = view.videoSurfaceView as? SurfaceView
            if (video != null && video.width > 0 && video.height > 0 && video.holder.surface.isValid) {
                val w = minOf(video.width, 1280)
                val h = (video.height.toLong() * w / video.width).toInt().coerceAtLeast(1)
                val into = spare[turn]?.takeIf { it.width == w && it.height == h } ?: Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { spare[turn] = it }
                // Ein neues Objekt je Bild, sonst merkte die Anzeige nicht, dass sich etwas geändert hat.
                if (copy(video, into)) { frame = into.asImageBitmap(); turn = 1 - turn }
            }
            // Fernsehen geht vor: Dreissig Bilder je Sekunde reichen hinter Milchglas, und braucht das Kopieren lange, bekommt das Video doppelt so viel Luft.
            val took = SystemClock.elapsedRealtime() - began
            delay(maxOf(33 - took, took * 2, 8))
        }
    }
    val image = frame ?: return
    Canvas(Modifier.fillMaxSize().clipToBounds()) {
        val video = view.videoSurfaceView ?: return@Canvas
        val at = placeIn(video, view)
        drawImage(image, dstOffset = at, dstSize = IntSize(video.width, video.height), filterQuality = FilterQuality.Medium)
        // Die Untertitel liegen über dem Bild und fehlen in der Kopie.
        view.subtitleView?.let { s ->
            val o = placeIn(s, view)
            drawIntoCanvas { c -> c.save(); c.translate(o.x.toFloat(), o.y.toFloat()); s.draw(c.nativeCanvas); c.restore() }
        }
    }
}

private fun placeIn(view: View, root: View): IntOffset {
    var x = 0f; var y = 0f
    var v: View? = view
    while (v != null && v !== root) { x += v.x; y += v.y; v = v.parent as? View }
    return IntOffset(x.toInt(), y.toInt())
}

private val main = Handler(Looper.getMainLooper())

private suspend fun copy(from: SurfaceView, into: Bitmap): Boolean = suspendCancellableCoroutine { done ->
    try {
        PixelCopy.request(from, into, { if (done.isActive) done.resume(it == PixelCopy.SUCCESS) }, main)
    } catch (_: IllegalArgumentException) { // die Fläche ist eben verschwunden
        done.resume(false)
    }
}
