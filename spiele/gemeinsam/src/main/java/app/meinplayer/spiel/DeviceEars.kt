package app.meinplayer.spiel

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import android.os.Handler
import android.speech.tts.TextToSpeech
import kotlin.concurrent.thread

/**
 * Töne und Stimme. Es spricht die Erzählerin mit ihren Aufnahmen; hat sie einen Text nicht oder wünschen es die Eltern anders, spricht das Gerät.
 * @param tones je Ton seine Datei
 * @param varied Töne, die oft hintereinander kommen und darum jedes Mal ein wenig anders klingen
 * @param loops leise Hintergrundgeräusche, von denen höchstens eines läuft
 * @param ready meldet einmal, ob gesprochen werden kann
 */
class DeviceEars<T : Any>(private val context: Context, tones: Map<T, Int>, private val varied: Set<T>, loops: List<Int>, private val loud: Float, private val ready: (Boolean) -> Unit) {
    private val looks = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
    private val pool = SoundPool.Builder().setMaxStreams(5).setAudioAttributes(looks).build()
    private val ids = tones.mapValues { pool.load(context, it.value, 1) }
    private val loopIds = loops.map { pool.load(context, it, 1) }
    /** Welches Hintergrundgeräusch laufen soll; -1 heisst Stille. */
    private var wanted = -1
    private var stream = 0
    private var count = 0

    private val main = Handler(context.mainLooper)
    private var closed = false
    private var told = false
    /** Die Aufnahmen, sobald ihr Verzeichnis gelesen ist. */
    private var takes: Takes? = null
    private var narrator: Narrator? = null
    /** Die Stimme des Geräts startet nur, wenn es sie braucht. */
    private var tts: TextToSpeech? = null
    private var answered = false
    private var german = false
    /** Der letzte Satz, solange die Stimme noch startet: Auf langsamen Geräten ist ein Kind oft schneller. */
    private var waiting: String? = null
    /** Texte, die der anderen Stimme nicht ins Wort fallen dürfen. */
    private val later = ArrayDeque<String>()
    private var last = ""
    private var byNarrator = false

    /** Im Hintergrund wird nie gesprochen, auch wenn die Stimme erst dann bereit ist. */
    var awake = false
        set(on) { field = on; if (on) late() }
    /** Ob gerade gesprochen wird, gleich mit welcher Stimme. Nur hier beginnt und endet das Sprechen; folgen zwei Sätze aufeinander, bleibt es dazwischen an. */
    var speaking = false
        private set(on) { if (field != on) { field = on; onSpeech(on) } }
    /** Wer leiser werden will, solange gesprochen wird, hört hier zu. Kommt immer auf dem Hauptfaden. */
    var onSpeech: (Boolean) -> Unit = {}

    init {
        pool.setOnLoadCompleteListener { _, id, _ -> if (loopIds.getOrNull(wanted) == id) startLoop() }
        if (context.narrated) thread(name = "stimme") { val found = Takes.load(context); main.post { if (!closed) { if (found.empty) device() else { narrator = Narrator(PoolClips(context, main), { ms, act -> main.postDelayed({ if (!closed) act() }, ms) }, found::lost, ::ended); takes = found; tell(true) } } } }
        else device()
    }
    private fun tell(voice: Boolean) { if (!told) { told = true; ready(voice) }; late() }

    private fun device() {
        if (tts != null) return
        // Die Stimme meldet sich manchmal schon, bevor das Feld gesetzt ist; darum erst danach auf dem Hauptfaden weiter.
        tts = TextToSpeech(context.applicationContext) { status -> main.post { if (!closed) { german = status == TextToSpeech.SUCCESS && prepare(); answered = true; tell(german) } } }
    }
    private fun prepare(): Boolean {
        if (!tts!!.speakGerman(context.chosenVoice)) return false
        tts!!.setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
        return true
    }

    fun play(tone: T) {
        // Winzige Unterschiede in der Tonhöhe, damit viele Klötze nicht wie eine Maschine klingen.
        val rate = if (tone in varied) RATES[count++ % RATES.size] else 1f
        pool.play(ids.getValue(tone), .55f, .55f, 1, 0, rate)
    }

    fun loop(which: Int) { if (which == wanted) return; pool.stop(stream); stream = 0; wanted = which; if (which >= 0) startLoop() }
    private fun startLoop() { if (stream == 0) stream = pool.play(loopIds[wanted], loud, loud, 0, -1, 1f) }

    /** Wie viele Millisekunden die Erzählerin für diesen Text braucht; null, wenn ihn das Gerät spricht und es niemand vorher weiss. */
    fun millis(text: String): Int? = takes?.of(text)?.millis()

    /** @param after wartet, bis der letzte Satz fertig ist, statt ihn abzuschneiden */
    fun say(text: String, after: Boolean = false) {
        if (!awake) { waiting = text; return }
        // Wer schnell weitertippt, soll den Satz zu Ende hören und nicht immer wieder nur seinen Anfang.
        if (speaking && text == last) return
        val parts = takes?.of(text)
        if (parts == null && !answered) { if (!after) quiet(); waiting = text; if (takes != null) device(); return }
        waiting = null
        if (parts == null && !german) { if (!after) quiet(); return }
        val mine = parts != null
        if (after && speaking && (later.isNotEmpty() || byNarrator != mine)) { later += text; return }
        if (!after) { later.clear(); if (speaking && byNarrator != mine) hush() }
        begin(text, parts, after)
    }
    private fun begin(text: String, parts: List<Take>?, after: Boolean) {
        last = text; byNarrator = parts != null; speaking = true
        if (parts != null) narrator!!.say(parts, after) else { tts!!.speak(forEar(text), if (after) TextToSpeech.QUEUE_ADD else TextToSpeech.QUEUE_FLUSH, null, "k"); main.removeCallbacks(look); main.postDelayed(look, 400) }
    }
    /** Nicht jedes Gerät meldet zuverlässig, wann seine Stimme fertig ist. Darum wird nachgefragt, und nur solange sie spricht. */
    private val look = object : Runnable { override fun run() { if (closed || byNarrator || !speaking) return; if (tts?.isSpeaking == true) main.postDelayed(this, 120) else ended() } }
    private fun ended() {
        while (true) { val next = later.removeFirstOrNull() ?: break; val parts = takes?.of(next); if (parts != null || german) return begin(next, parts, true) }
        speaking = false
    }
    private fun late() { waiting?.let { if (awake && (takes != null || answered)) say(it) } }
    private fun hush() { main.removeCallbacks(look); narrator?.stop(); if (german) tts?.stop() }
    fun quiet() { waiting = null; later.clear(); hush(); speaking = false }
    fun close() { quiet(); closed = true; narrator?.close(); tts?.shutdown(); pool.release() }

    private companion object { val RATES = floatArrayOf(1f, 1.06f, .95f, 1.02f, .98f, 1.09f) }
}
