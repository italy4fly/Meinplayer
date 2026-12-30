package app.meinplayer.klotzhafen

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import android.speech.tts.TextToSpeech
import app.meinplayer.klotzhafen.spiel.R
import java.util.Locale

/** Töne und Stimme des Geräts. [ready] meldet einmal, ob es eine deutsche Stimme gibt. */
class DeviceEars(context: Context, private val ready: (Boolean) -> Unit) : Ears {
    private val looks = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
    private val pool = SoundPool.Builder().setMaxStreams(5).setAudioAttributes(looks).build()
    private val ids = mapOf(Tone.TOCK to R.raw.tock, Tone.DEEP to R.raw.tief, Tone.SPLASH to R.raw.platsch, Tone.LIFT to R.raw.heben, Tone.CLICK to R.raw.klick, Tone.JOY to R.raw.freude).mapValues { pool.load(context, it.value, 1) }
    private val sea = pool.load(context, R.raw.wellen, 1)
    private var seaOn = false
    private var seaStream = 0
    private var german = false
    private var answered = false
    private var closed = false
    /** Der letzte Satz, solange die Stimme noch startet: Auf langsamen Geräten ist ein Kind oft schneller. */
    private var waiting: String? = null
    private var last = ""
    /** Im Hintergrund wird nie gesprochen, auch wenn die Stimme erst dann bereit ist. */
    var awake = false
        set(on) { field = on; if (on) late() }
    private var count = 0
    private lateinit var tts: TextToSpeech

    init {
        pool.setOnLoadCompleteListener { _, id, _ -> if (id == sea && seaOn) startSea() }
        // Die Stimme meldet sich manchmal schon, bevor das Feld gesetzt ist; darum erst danach auf dem Hauptfaden weiter.
        val main = android.os.Handler(context.mainLooper)
        tts = TextToSpeech(context.applicationContext) { status -> main.post { if (!closed) { german = status == TextToSpeech.SUCCESS && prepare(); answered = true; ready(german); late() } } }
    }

    private fun prepare(): Boolean {
        val lang = listOf(Locale("de", "CH"), Locale.GERMANY, Locale.GERMAN).firstOrNull { tts.isLanguageAvailable(it) >= TextToSpeech.LANG_AVAILABLE } ?: return false
        tts.language = lang
        // Nur Stimmen, die auf dem Gerät liegen: Das Spiel braucht nie eine Verbindung.
        val voices = try { tts.voices } catch (_: RuntimeException) { null }.orEmpty().filter { it.locale.language == "de" && !it.isNetworkConnectionRequired && TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED !in it.features }
        if (tts.voice?.isNetworkConnectionRequired == true) tts.voice = voices.maxByOrNull { it.quality } ?: return false
        tts.setSpeechRate(.88f); tts.setPitch(1.03f)
        tts.setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
        return true
    }

    override fun play(tone: Tone) {
        // Winzige Unterschiede in der Tonhöhe, damit viele Klötze nicht wie eine Maschine klingen.
        val rate = if (tone == Tone.TOCK || tone == Tone.DEEP) RATES[count++ % RATES.size] else 1f
        pool.play(ids.getValue(tone), .55f, .55f, 1, 0, rate)
    }

    override fun waves(on: Boolean) { if (on == seaOn) return; seaOn = on; if (on) startSea() else { pool.stop(seaStream); seaStream = 0 } }
    private fun startSea() { if (seaStream == 0) seaStream = pool.play(sea, .22f, .22f, 0, -1, 1f) }

    override fun say(text: String) {
        if (!answered || !awake) { waiting = text; return }
        waiting = null
        // Wer schnell weitertippt, soll den Satz zu Ende hören und nicht immer wieder nur seinen Anfang.
        if (!german || text == last && tts.isSpeaking) return
        last = text; tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, "k")
    }
    private fun late() { waiting?.let { if (answered && awake) say(it) } }
    override fun quiet() { waiting = null; if (german) tts.stop() }
    fun close() { closed = true; tts.shutdown(); pool.release() }

    private companion object { val RATES = floatArrayOf(1f, 1.06f, .95f, 1.02f, .98f, 1.09f) }
}
