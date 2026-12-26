package app.abyssal.audio

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Process
import app.abyssal.game.GameEvent
import java.util.concurrent.ConcurrentLinkedQueue
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.sin
import kotlin.random.Random

/**
 * Synthetisiert alle Klänge in Echtzeit in einen [AudioTrack]-Stream.
 * Ein eigener Thread mischt Motor, Scan-Ton und einmalige Klänge.
 * Kein Audio-Fokus: Eigene Musik der Spielerin oder des Spielers läuft weiter.
 */
class SoundEngine {
    @Volatile var muted = false
    /** Lautstärke des Motors, 0..1. */
    @Volatile var engineLevel = 0f
    /** Drehzahl des Motors, 0..1. */
    @Volatile var engineSpeed = 0f
    @Volatile var scanning = false

    private val incoming = ConcurrentLinkedQueue<Voice>()
    private var mixer: Mixer? = null

    fun start() {
        if (mixer != null) return
        mixer = Mixer().also { it.start() }
    }

    /** Beendet den Ton. Der Thread gibt seinen AudioTrack selbst frei, der Aufrufer wartet nicht. */
    fun stop() {
        mixer?.active = false
        mixer = null
    }

    fun click() = add(CLICK)

    fun play(event: GameEvent) {
        when (event) {
            GameEvent.PING -> add(PING)
            GameEvent.CONTACT -> add(CONTACT)
            GameEvent.COLLISION -> add(THUD)
            GameEvent.STRIKE -> { add(THUD); add(ROAR) }
            GameEvent.THREAT -> add(ROAR)
            GameEvent.PRESSURE -> add(CREAK)
            GameEvent.LOW_BATTERY, GameEvent.LOW_HULL -> add(ALARM)
            GameEvent.FAILED -> add(DESCEND)
            GameEvent.CLEARED, GameEvent.UPGRADE, GameEvent.SCAN_DONE, GameEvent.REPAIR, GameEvent.DRONE_BACK -> add(CHIME)
            GameEvent.SCAN_START, GameEvent.DRONE_OUT -> add(CLICK)
        }
    }

    private fun add(sound: Sound) {
        if (!muted && mixer != null && incoming.size < MAX_VOICES) incoming += Voice(sound)
    }

    /** Klang als Funktion der Zeit in Sekunden. */
    private class Sound(val seconds: Double, val wave: (Double) -> Double)

    private class Voice(val sound: Sound, var frame: Int = 0)

    private inner class Mixer : Thread("abyssal-audio") {
        @Volatile var active = true

        override fun run() {
            Process.setThreadPriority(Process.THREAD_PRIORITY_AUDIO)
            val track = try {
                createTrack()
            } catch (_: UnsupportedOperationException) {
                return // Kein Audioausgang: Das Spiel läuft stumm weiter.
            }
            try {
                mix(track)
            } catch (_: IllegalStateException) {
                // Ausgabegerät ist weggefallen.
            } finally {
                track.release()
            }
        }

        private fun createTrack(): AudioTrack {
            val minBytes = AudioTrack.getMinBufferSize(RATE, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT)
            return AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_GAME)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build(),
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setSampleRate(RATE)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .build(),
                )
                .setTransferMode(AudioTrack.MODE_STREAM)
                .setPerformanceMode(AudioTrack.PERFORMANCE_MODE_LOW_LATENCY)
                .setBufferSizeInBytes(maxOf(minBytes, BLOCK * 2 * 3))
                .build()
        }

        private fun mix(track: AudioTrack) {
            val out = ShortArray(BLOCK)
            val voices = ArrayList<Voice>()
            val noise = Random(7)
            var level = 0.0
            var speed = 0.0
            var scan = 0.0
            var enginePhase = 0.0
            var scanPhase = 0.0
            var rumble = 0.0
            var frame = 0L
            var silentBlocks = 0

            while (active) {
                val silent = engineLevel == 0f && level < 0.001 && !scanning && voices.isEmpty() && incoming.isEmpty()
                silentBlocks = if (silent) silentBlocks + 1 else 0
                // Stumm oder in einem Menü: Ausgabe anhalten statt Stille zu rechnen.
                if (muted || silentBlocks > 20) {
                    if (track.playState == AudioTrack.PLAYSTATE_PLAYING) { track.pause(); track.flush() }
                    if (muted) { voices.clear(); incoming.clear() }
                    sleep(if (muted) 50 else 10)
                    continue
                }
                if (track.playState != AudioTrack.PLAYSTATE_PLAYING) track.play()
                while (voices.size < MAX_VOICES) voices += incoming.poll() ?: break

                for (i in 0 until BLOCK) {
                    val t = frame++ / RATE.toDouble()
                    // Weiche Übergänge verhindern Knackser bei Zustandswechseln.
                    level += (engineLevel - level) * 0.0002
                    speed += (engineSpeed - speed) * 0.0001
                    scan += ((if (scanning) 1.0 else 0.0) - scan) * 0.001

                    enginePhase = (enginePhase + (42.0 + 34.0 * speed) / RATE) % 1.0
                    rumble += (noise.nextDouble(-1.0, 1.0) - rumble) * 0.02
                    // Obertöne, weil Telefonlautsprecher den Grundton kaum wiedergeben.
                    val engine = 0.5 * wave(enginePhase) + 0.35 * wave(enginePhase * 2) + 0.2 * wave(enginePhase * 4)
                    var sample = level * (0.10 * engine + 0.55 * rumble)

                    if (scan > 0.001) {
                        scanPhase = (scanPhase + (640.0 + 60.0 * wave(t * 5)) / RATE) % 1.0
                        sample += scan * 0.09 * wave(scanPhase) * (0.65 + 0.35 * wave(t * 9))
                    }
                    for (v in voices) {
                        val vt = v.frame++ / RATE.toDouble()
                        if (vt < v.sound.seconds) sample += v.sound.wave(vt)
                    }
                    // Weiche Begrenzung statt hartem Übersteuern.
                    out[i] = (sample / (1.0 + abs(sample)) * Short.MAX_VALUE).toInt().toShort()
                }
                voices.removeAll { it.frame >= it.sound.seconds * RATE }
                if (track.write(out, 0, BLOCK) < 0) return
            }
        }
    }

    private companion object {
        const val RATE = 48_000
        const val BLOCK = 480
        const val MAX_VOICES = 12

        fun wave(cycles: Double) = sin(2 * PI * cycles)
        fun decay(t: Double, rate: Double) = exp(-rate * t) * (t * 400).coerceAtMost(1.0)
        /** Gleitender Ton mit linearem Frequenzverlauf. */
        fun sweep(t: Double, from: Double, perSecond: Double) = wave(from * t + perSecond * t * t / 2)

        /** Abklingende Sinuswelle mit zwei Echos aus der Tiefe. */
        val PING = Sound(2.6) { t ->
            fun tone(at: Double, gain: Double) = if (t < at) 0.0 else gain * decay(t - at, 3.4) * wave(1150.0 * (t - at))
            tone(0.0, 0.5) + tone(0.55, 0.14) + tone(1.15, 0.05)
        }
        val CONTACT = Sound(0.5) { t -> 0.22 * decay(t, 9.0) * wave(1560.0 * t) }
        val CLICK = Sound(0.04) { t -> 0.18 * decay(t, 130.0) * wave(1900.0 * t) }
        val THUD = Sound(0.7) { t -> 0.9 * decay(t, 7.0) * sweep(t, 110.0, -70.0) + 0.25 * decay(t, 22.0) * wave(233.0 * t + 0.4 * wave(61.0 * t)) }
        val ROAR = Sound(1.8) { t -> 0.5 * sin(PI * t / 1.8) * wave(74.0 * t + 1.6 * wave(5.5 * t) + 0.5 * wave(37.0 * t)) }
        val CREAK = Sound(0.9) { t -> 0.22 * sin(PI * t / 0.9) * wave(210.0 * t + 2.5 * wave(3.1 * t)) * (0.6 + 0.4 * wave(23.0 * t)) }
        val ALARM = Sound(0.6) { t -> 0.2 * (if (t % 0.3 < 0.15) 1.0 else 0.0) * decay(t % 0.3, 2.0) * wave(880.0 * t) }
        val CHIME = Sound(1.1) { t ->
            fun note(at: Double, hz: Double) = if (t < at) 0.0 else 0.18 * decay(t - at, 5.0) * wave(hz * (t - at))
            note(0.0, 523.0) + note(0.12, 659.0) + note(0.24, 784.0)
        }
        val DESCEND = Sound(1.6) { t -> 0.35 * decay(t, 1.8) * sweep(t, 320.0, -160.0) }
    }
}
