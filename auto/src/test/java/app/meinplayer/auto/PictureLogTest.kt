package app.meinplayer.auto

import android.graphics.SurfaceTexture
import android.view.Surface
import androidx.media3.common.C
import androidx.test.core.app.ApplicationProvider
import app.meinplayer.draht.FakeHost
import app.meinplayer.draht.Wish
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.SQLiteMode
import org.robolectric.shadows.ShadowMediaCodec

/**
 * Was das Protokoll über das Bild sagt, mit dem echten Player und laufendem Bild.
 * Der Bildtakt des Players lebt bis zum Schluss weiter und stört in Robolectric die Anzeigen anderer Tests.
 * Die Datenbank-Art braucht hier niemand; sie gibt dieser Klasse nur ihre eigene, getrennte Umgebung.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@SQLiteMode(SQLiteMode.Mode.LEGACY)
class PictureLogTest {
    private val host = FakeHost(); private val log = mutableListOf<String>()
    private val exo = ExoFilm(ApplicationProvider.getApplicationContext<CarApp>(), log::add)
    private val player get() = exo.player!!

    @Before fun decoders() = someDecoders()
    @After fun close() = exo.close()
    private fun start(key: String, at: Long) = host.start(Wish(key, at = at)).play!!.also { exo.open(it, host) }
    private fun res(name: String) = javaClass.getResourceAsStream("/$name")!!.use { it.readBytes() }

    /** Ein Decoder, der nur durchreicht, und eine Fläche: So läuft das Bild wirklich, ohne Ton. */
    private fun watch(key: String, decoder: Boolean = true) {
        if (decoder) ShadowMediaCodec.addDecoder("test.avc", ShadowMediaCodec.CodecConfig(300_000, 300_000) { from, to -> to.put(from) })
        start(key, 0); player.setVideoSurface(Surface(SurfaceTexture(0)))
        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon().setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, true).build()
    }

    @Test fun `nach dem Film steht da, wie das Bild lief`() {
        host.film = res("testfilm.mp4"); watch("movie:55"); until { exo.positionMs > 2_000 }
        assertEquals(listOf("Erstes Bild an die Anzeige übergeben (1280 × 720, 25 Bilder/s, H.264, Decoder test.avc in Software)"), log.toList())
        exo.pause(); idle(60_000); exo.seekTo(40_000); idle(); exo.play(); until { exo.positionMs > 42_000 }
        val c = player.videoDecoderCounters!!; val lost = c.droppedBufferCount; val shown = c.renderedOutputBufferCount; exo.close(); idle(60_000)
        assertEquals(log.toString(), 2, log.size); val found = Regex("Gespielt 0:0\\d.*: (kein|\\d+) Bild.* verloren, (\\d+) gezeigt.*; kein Unterbruch").matchEntire(log[1]); assertTrue(log[1], found != null)
        // Bis zum Schliessen zählt der Player auf seinem eigenen Faden noch weiter.
        assertTrue(log[1], (found!!.groupValues[1].toIntOrNull() ?: 0) in lost..c.droppedBufferCount); assertTrue(log[1], found.groupValues[2].toInt() in shown..c.renderedOutputBufferCount)
        exo.close(); assertEquals("Nur einmal", 2, log.size)
    }

    @Test fun `stockt der Nachschub, zählt es als Unterbruch`() {
        host.stream = res("sample.ts"); watch("live:s0"); until { exo.positionMs > 1_000 }; until { idle(100); exo.loading }; idle(3_000); exo.close()
        assertTrue(log[1], Regex(".*; 1 Unterbruch, zusammen 3,\\d s").matches(log[1]))
        assertEquals("Ohne Angabe im Strom bleibt die Bildrate weg", "Erstes Bild an die Anzeige übergeben (160 × 90, H.264, Decoder test.avc in Software)", log[0])
    }

    @Test fun `ohne Bild steht da, was hätte kommen sollen`() {
        host.film = res("testfilm.mp4"); watch("movie:55", decoder = false); until { player.videoFormat != null }; exo.close()
        assertEquals(1, log.size); assertTrue(log[0], log[0].startsWith("Es kam kein Bild (1280 × 720, 25 Bilder/s, H.264"))
    }
}
