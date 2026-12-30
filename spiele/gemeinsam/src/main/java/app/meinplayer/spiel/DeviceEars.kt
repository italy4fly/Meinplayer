package app.meinplayer.spiel

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import android.speech.tts.TextToSpeech
import java.util.Locale

/**
 * Töne und Stimme des Geräts.
 * @param tones je Ton seine Datei
 * @param varied Töne, die oft hintereinander kommen und darum jedes Mal ein wenig anders klingen
 * @param loops leise Hintergrundgeräusche, von denen höchstens eines läuft
 * @param ready meldet einmal, ob es eine deutsche Stimme gibt
 */
class DeviceEars<T : Any>(context: Context, tones: Map<T, Int>, private val varied: Set<T>, loops: List<Int>, private val loud: Float, private val ready: (Boolean) -> Unit) {
    private val looks = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
    private val pool = SoundPool.Builder().setMaxStreams(5).setAudioAttributes(looks).build()
    private val ids = tones.mapValues { pool.load(context, it.value, 1) }
    private val loopIds = loops.map { pool.load(context, it, 1) }
    /** Welches Hintergrundgeräusch laufen soll; -1 heisst Stille. */
    private var wanted = -1
    private var stream = 0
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
        pool.setOnLoadCompleteListener { _, id, _ -> if (loopIds.getOrNull(wanted) == id) startLoop() }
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

    fun play(tone: T) {
        // Winzige Unterschiede in der Tonhöhe, damit viele Klötze nicht wie eine Maschine klingen.
        val rate = if (tone in varied) RATES[count++ % RATES.size] else 1f
        pool.play(ids.getValue(tone), .55f, .55f, 1, 0, rate)
    }

    fun loop(which: Int) { if (which == wanted) return; pool.stop(stream); stream = 0; wanted = which; if (which >= 0) startLoop() }
    private fun startLoop() { if (stream == 0) stream = pool.play(loopIds[wanted], loud, loud, 0, -1, 1f) }

    /** Ob gerade gesprochen wird. Das fragt ein anderes Programm und ist nichts für jedes einzelne Bild. */
    val speaking get() = german && !closed && tts.isSpeaking

    /** @param after wartet, bis der letzte Satz fertig ist, statt ihn abzuschneiden */
    fun say(text: String, after: Boolean = false) {
        if (!answered || !awake) { waiting = text; return }
        waiting = null
        // Wer schnell weitertippt, soll den Satz zu Ende hören und nicht immer wieder nur seinen Anfang.
        if (!german || text == last && tts.isSpeaking) return
        last = text; tts.speak(text, if (after) TextToSpeech.QUEUE_ADD else TextToSpeech.QUEUE_FLUSH, null, "k")
    }
    private fun late() { waiting?.let { if (answered && awake) say(it) } }
    fun quiet() { waiting = null; if (german) tts.stop() }
    fun close() { closed = true; tts.shutdown(); pool.release() }

    private companion object { val RATES = floatArrayOf(1f, 1.06f, .95f, 1.02f, .98f, 1.09f) }
}
