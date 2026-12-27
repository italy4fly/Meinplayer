package app.meinplayer

import androidx.media3.common.C
import app.meinplayer.playback.Ear
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder

class EarTest {
    private fun second(value: Short) = ByteBuffer.allocateDirect(48_000 * 4).order(ByteOrder.nativeOrder()).apply { while (hasRemaining()) putShort(value); flip() }

    @Test fun tellsSilenceFromSound() {
        val ear = Ear()
        ear.flush(48_000, 2, C.ENCODING_PCM_16BIT)
        repeat(19) { ear.handleBuffer(second(0)) }
        assertFalse("19 Sekunden sind noch kein Urteil", ear.silent())
        ear.handleBuffer(second(1))
        assertTrue(ear.silent())
        ear.handleBuffer(second(500))
        assertFalse(ear.silent())
        assertTrue(ear.heard)
        ear.reset()
        ear.flush(48_000, 2, C.ENCODING_AC3)
        repeat(30) { ear.handleBuffer(second(0)) }
        assertFalse("Durchgereichtes Dolby lässt sich nicht beurteilen", ear.silent())
    }
}
