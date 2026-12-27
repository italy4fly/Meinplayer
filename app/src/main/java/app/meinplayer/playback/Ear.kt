package app.meinplayer.playback

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.audio.TeeAudioProcessor
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Hört mit, ob im entschlüsselten Ton überhaupt etwas ist. So lässt sich "kein Ton" dem Anbieter oder dem Gerät zuordnen. */
@OptIn(UnstableApi::class)
class Ear : TeeAudioProcessor.AudioBufferSink {
    @Volatile var heard = false
        private set
    @Volatile private var frames = 0L
    @Volatile private var rate = 0
    private var frameSize = 0
    private var readable = false

    fun reset() { heard = false; frames = 0 }

    /** Mindestens 20 Sekunden Ton, und jeder Wert darin war null. Leise Szenen rauschen immer ein wenig. */
    fun silent() = !heard && rate > 0 && frames >= 20L * rate

    override fun flush(sampleRateHz: Int, channelCount: Int, encoding: Int) {
        rate = sampleRateHz
        frameSize = channelCount * 2
        readable = encoding == C.ENCODING_PCM_16BIT
    }

    override fun handleBuffer(buffer: ByteBuffer) {
        if (!readable || heard || frameSize == 0) return
        val samples = buffer.order(ByteOrder.nativeOrder()).asShortBuffer()
        while (samples.hasRemaining()) if (samples.get().toInt() !in -2..2) { heard = true; return }
        frames += buffer.remaining() / frameSize
    }
}
