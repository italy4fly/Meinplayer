package app.meinplayer.ui

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import app.meinplayer.Log
import app.meinplayer.Prefs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.Codec
import org.jetbrains.skia.Data
import org.jetbrains.skia.Image
import org.jetbrains.skia.Rect
import org.jetbrains.skia.SamplingMode
import javax.sound.sampled.AudioSystem
import javax.sound.sampled.Clip
import javax.sound.sampled.FloatControl
import kotlin.math.log10

private const val RATE = 24
private fun resource(name: String) = Intro::class.java.getResourceAsStream("/vorspann/$name")!!

/** Einzelne JPEG-Bilder hintereinander. Ohne VLC, denn der braucht beim Start selbst einen Moment. */
internal fun introPictures(): List<ByteArray> {
    val all = resource("bilder.mjpeg").use { it.readBytes() }
    fun at(i: Int, b: Int) = all[i] == b.toByte()
    val starts = (0 until all.size - 2).filter { at(it, 0xFF) && at(it + 1, 0xD8) && at(it + 2, 0xFF) } + all.size
    return starts.zipWithNext { a, b -> all.copyOfRange(a, b) }
}

private fun picture(bytes: ByteArray): Image = Data.makeFromBytes(bytes).use { d ->
    Codec.makeFromData(d).use { c -> Bitmap().use { b -> b.allocPixels(c.imageInfo); c.readPixels(b); b.setImmutable(); Image.makeFromBitmap(b) } }
}

private fun sound(): Clip = AudioSystem.getAudioInputStream(resource("ton.wav").buffered()).use { s -> AudioSystem.getClip().apply { open(s) } }

private fun Clip.loudness(of: Float) {
    if (!isControlSupported(FloatControl.Type.MASTER_GAIN)) return
    val gain = getControl(FloatControl.Type.MASTER_GAIN) as FloatControl
    gain.value = (20 * log10(of.coerceAtLeast(0.0001f))).coerceIn(gain.minimum, gain.maximum)
}

@Composable
fun IntroFilm(intro: Intro, prefs: Prefs, modifier: Modifier) {
    // Jedes Bild gleich wieder freigeben, sonst liegen alle zusammen mit 400 MB im Speicher.
    var shown by remember { mutableStateOf<Image?>(null) }
    DisposableEffect(Unit) { onDispose { shown?.close(); shown = null } }
    LaunchedEffect(Unit) {
        // Neues Fenster mitten im Vorspann: nicht nochmals von vorn.
        if (intro.started) { intro.skip(); return@LaunchedEffect }
        val volume = if (prefs.values.muted) 0f else prefs.values.volume.coerceIn(0, 100) / 100f
        var clip: Clip? = null
        try {
            // Ohne Lautsprecher bleibt es beim Bild. Auf ein zögerndes Gerät wartet niemand.
            val opening = launch(Dispatchers.IO) {
                if (volume > 0f) runCatching { sound() }.onSuccess { c -> c.loudness(volume); if (intro.phase == Intro.Phase.PLAYING && !intro.started) clip = c else c.close() }
                    .onFailure { Log.write("Kein Ton für das Logo: ${it.javaClass.simpleName}") }
            }
            val pictures = withContext(Dispatchers.IO) { introPictures() }
            withTimeoutOrNull(1_200) { opening.join() }
            clip?.start()
            intro.started = true
            Log.write("Vorspann, ${pictures.size} Bilder, Ton ${if (clip != null) "an" else "aus"}")
            launch { snapshotFlow { intro.strength.value }.collect { v -> if (v < 1f) clip?.runCatching { loudness(volume * v) } } }
            val begin = withFrameNanos { it }
            var last = -1
            while (last < pictures.lastIndex) {
                val at = (withFrameNanos { it } - begin) * RATE / 1_000_000_000
                val n = at.toInt().coerceIn(0, pictures.lastIndex)
                if (n != last) { val next = withContext(Dispatchers.Default) { picture(pictures[n]) }; shown?.close(); shown = next; last = n }
            }
            kotlinx.coroutines.awaitCancellation()
        } catch (e: java.io.IOException) {
            Log.error("Vorspann", e); intro.skip()
        } finally {
            // Schließen kann auf manchen Geräten einen Moment dauern.
            withContext(NonCancellable + Dispatchers.IO) { clip?.runCatching { stop(); close() } }
        }
    }
    Canvas(modifier) { shown?.let { i -> drawIntoCanvas { it.nativeCanvas.drawImageRect(i, Rect.makeWH(i.width.toFloat(), i.height.toFloat()), Rect.makeWH(size.width, size.height), SamplingMode.LINEAR, null, true) } } }
}
