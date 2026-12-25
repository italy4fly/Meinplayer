package app.sternenreise

import android.content.Context
import android.media.AudioAttributes
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import java.util.Locale

/**
 * Die deutsche Vorlesestimme des Tablets. Meldet dem Spiel, wann ein Satz beginnt und endet,
 * damit es erst danach zur nächsten Aufgabe geht.
 *
 * @param tell führt eine Zeile JavaScript im Spiel aus
 */
class Voice(context: Context, private val tell: (String) -> Unit) {

    private val appContext = context.applicationContext

    /** Zählt die Anläufe, damit eine verspätete Antwort eines alten Anlaufs nichts mehr ändert. */
    private var attempt = 0

    /** "loading" bis die Stimme bereit ist, dann "ready" oder "missing". */
    @Volatile
    var state: String = "loading"
        private set

    private var tts: TextToSpeech? = null

    init {
        start()
    }

    private fun start() {
        val mine = ++attempt
        state = "loading"
        tts = TextToSpeech(appContext) { status -> if (mine == attempt) onInit(status) }
    }

    /** Sucht die Stimme noch einmal, etwa nachdem die Eltern sie in den Einstellungen installiert haben. */
    fun retry() {
        if (state != "missing") return
        tts?.shutdown()
        start()
    }

    private fun onInit(status: Int) {
        val engine = tts
        if (status != TextToSpeech.SUCCESS || engine == null) {
            finish("missing")
            return
        }
        val german = listOf(Locale.GERMANY, Locale("de", "CH"), Locale.GERMAN).firstOrNull {
            val available = engine.isLanguageAvailable(it)
            available != TextToSpeech.LANG_MISSING_DATA && available != TextToSpeech.LANG_NOT_SUPPORTED
        }
        if (german == null) {
            finish("missing")
            return
        }
        engine.language = german
        // Eine Stimme, die ohne Internet spricht: Die App hat keinen Netzzugriff.
        try {
            engine.voices
                ?.filter { it.locale.language == "de" && !it.isNetworkConnectionRequired && "notInstalled" !in it.features }
                ?.maxWithOrNull(compareBy({ it.locale.country == german.country }, { it.quality }))
                ?.let { engine.voice = it }
        } catch (odd: Exception) {
            Log.w("Sternenreise", "Stimmenliste nicht lesbar", odd)
        }
        engine.setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                .build()
        )
        engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(id: String) = tell("window.__voice && window.__voice($id, 'start')")
            override fun onDone(id: String) = tell("window.__voice && window.__voice($id, 'end')")
            @Deprecated("Ältere Android-Versionen melden Fehler hier.")
            override fun onError(id: String) = tell("window.__voice && window.__voice($id, 'error')")
            override fun onError(id: String, code: Int) = tell("window.__voice && window.__voice($id, 'error')")
            override fun onStop(id: String, interrupted: Boolean) = tell("window.__voice && window.__voice($id, 'end')")
        })
        finish("ready")
    }

    private fun finish(result: String) {
        state = result
        tell("window.__voiceReady && window.__voiceReady()")
    }

    /** Spricht den Satz sofort und bricht ab, was gerade gesprochen wird. */
    fun speak(text: String, id: Int, rate: Float) {
        val engine = tts
        if (state != "ready" || engine == null) {
            tell("window.__voice && window.__voice($id, 'end')")
            return
        }
        engine.setSpeechRate(rate.coerceIn(0.5f, 1.5f))
        val result = engine.speak(text.take(MAX_TEXT), TextToSpeech.QUEUE_FLUSH, Bundle(), id.toString())
        if (result != TextToSpeech.SUCCESS) tell("window.__voice && window.__voice($id, 'error')")
    }

    fun stop() {
        if (state == "ready") tts?.stop()
    }

    fun shutdown() {
        attempt++
        state = "missing"
        tts?.shutdown()
        tts = null
    }

    private companion object {
        const val MAX_TEXT = 1000
    }
}
