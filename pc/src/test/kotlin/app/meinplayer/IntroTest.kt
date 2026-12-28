package app.meinplayer

import app.meinplayer.ui.introPictures
import org.jetbrains.skia.Image
import org.junit.Assert.assertEquals
import org.junit.Test
import javax.sound.sampled.AudioSystem

class IntroTest {
    @Test fun `Bild und Ton des Logos sind gleich lang`() {
        val pictures = introPictures()
        pictures.forEach { b -> Image.makeFromEncoded(b).use { assertEquals(1280, it.width) } }
        val seconds = AudioSystem.getAudioInputStream(javaClass.getResourceAsStream("/vorspann/ton.wav")!!.buffered()).use { it.frameLength / it.format.sampleRate }
        assertEquals(4.6f, seconds, 0.05f)
        assertEquals(seconds, pictures.size / 24f, 0.1f)
    }
}
