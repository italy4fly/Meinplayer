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
 * @param both ob dieses Spiel auch neben der Erzählerin immer die Stimme des Geräts braucht; dann startet sie gleich mit, und [ready] meldet sich bei jeder der beiden
 * @param ready meldet einmal, ob gesprochen werden kann
 */
class DeviceEars<T : Any>(private val context: Context, tones: Map<T, Int>, private val varied: Set<T>, loops: List<Int>, private val loud: Float, private val both: Boolean = false, private val ready: (Boolean) -> Unit) {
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
    @Volatile private var takes: Takes? = null
    /** Ob schon feststeht, ob es die Erzählerin gibt. Vorher spricht niemand, sonst finge das Gerät an und sie machte weiter. */
    @Volatile var settled = false; private set
    private var narrator: Narrator? = null
    /** Die Stimme des Geräts startet nur, wenn es sie braucht. */
    private var tts: TextToSpeech? = null
    @Volatile private var answered = false
    @Volatile private var german = false
    /** Ob das Gerät Deutsch vorlesen kann; null, solange es noch nicht geantwortet hat. */
    val device: Boolean? get() = if (answered) german else null
    /** Ein Text und wie ihn die Erzählerin sagt; das zweite zählt erst, wenn er wirklich dran ist. */
    private class Line(val text: String, val narrated: () -> String?)
    /** Der letzte Satz, solange die Stimme noch startet: Auf langsamen Geräten ist ein Kind oft schneller. */
    private var waiting: Line? = null
    /** Texte, die der anderen Stimme nicht ins Wort fallen dürfen. */
    private val later = ArrayDeque<Line>()
    private var last = ""
    private var byNarrator = false

    /** Im Hintergrund wird nie gesprochen, auch wenn die Stimme erst dann bereit ist. */
    var awake = false
        set(on) { field = on; if (on) late() }
    /** Ob gerade gesprochen wird, gleich mit welcher Stimme. Nur hier beginnt und endet das Sprechen; folgen zwei Sätze aufeinander, bleibt es dazwischen an. */
    var speaking = false
        private set(on) { if (field != on) { field = on; beside(on, wanted >= 0) } }
    /** Erfährt, wenn das Spiel spricht oder Musik macht: Ein Radio daneben wird so lange leiser. Kommt immer auf dem Hauptfaden. */
    var beside: (talk: Boolean, music: Boolean) -> Unit = { _, _ -> }
    /** Ob wirklich etwas zu hören ist. Bei der Stimme des Geräts fragt das ein anderes Programm und ist nichts für jedes einzelne Bild. */
    val audible get() = !closed && speaking && (byNarrator || tts?.isSpeaking == true)

    init {
        pool.setOnLoadCompleteListener { _, id, _ -> if (loopIds.getOrNull(wanted) == id) startLoop() }
        val wished = context.narrated
        if (wished) thread(name = "stimme") { val found = Takes.load(context); main.post { if (!closed) { settled = true; if (found.empty) { if (answered) tell(german) else device() } else { narrator = Narrator(PoolClips(context, main), { ms, act -> main.postDelayed({ if (!closed) act() }, ms) }, found::lost, ::ended); takes = found; tell(true) } } } }
        else settled = true
        if (!wished || both) device()
    }
    private fun tell(voice: Boolean) { if (!told || both) { told = true; ready(voice) }; late() }

    private fun device() {
        if (tts != null) return
        // Die Stimme meldet sich manchmal schon, bevor das Feld gesetzt ist; darum erst danach auf dem Hauptfaden weiter.
        tts = TextToSpeech(context.applicationContext) { status -> main.post { if (!closed) { german = status == TextToSpeech.SUCCESS && prepare(); answered = true; tell(german) } } }
    }
    private fun prepare(): Boolean {
        if (!tts!!.speakGerman(context.chosenVoice)) return false
        tts!!.pace(slow)
        tts!!.setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
        return true
    }

    fun play(tone: T) {
        // Winzige Unterschiede in der Tonhöhe, damit viele Klötze nicht wie eine Maschine klingen.
        val rate = if (tone in varied) RATES[count++ % RATES.size] else 1f
        pool.play(ids.getValue(tone), .55f, .55f, 1, 0, rate)
    }

    fun loop(which: Int) { if (which == wanted) return; pool.stop(stream); stream = 0; wanted = which; if (which >= 0) startLoop(); beside(speaking, which >= 0) }
    private fun startLoop() { if (stream == 0) stream = pool.play(loopIds[wanted], loud, loud, 0, -1, 1f) }

    /** Wie viele Millisekunden die Erzählerin für diesen Text braucht; null, wenn ihn das Gerät spricht und es niemand vorher weiss. */
    fun millis(text: String): Int? = takes?.of(text)?.millis()

    /** Ob die Erzählerin das alles aufgenommen hat, siehe [key]. */
    fun recorded(keys: Collection<String>) = takes?.all(keys) == true

    /**
     * @param after wartet, bis der letzte Satz fertig ist, statt ihn abzuschneiden
     * @param narrated wie die Erzählerin diesen Text sagt; bei null liest ihn das Gerät, auch wenn es Aufnahmen gibt
     */
    fun say(text: String, after: Boolean = false, narrated: () -> String? = { text }) = say(Line(text, narrated), after)
    private fun say(line: Line, after: Boolean) {
        val text = line.text
        if (!awake || !settled) { waiting = line; return }
        // Wer schnell weitertippt, soll den Satz zu Ende hören und nicht immer wieder nur seinen Anfang.
        if (speaking && text == last) return
        val parts = line.takes()
        if (parts == null && !answered) { if (!after) quiet(); waiting = line; if (takes != null) device(); return }
        waiting = null
        if (parts == null && !german) { if (!after) quiet(); return }
        val mine = parts != null
        if (after && speaking && (later.isNotEmpty() || byNarrator != mine)) { later += line; return }
        if (!after) { later.clear(); if (speaking && byNarrator != mine) hush() }
        begin(text, parts, after)
    }
    private fun Line.takes() = narrated()?.let { takes?.of(it) }
    private fun begin(text: String, parts: List<Take>?, after: Boolean) {
        last = text; byNarrator = parts != null; speaking = true
        if (parts != null) narrator!!.say(parts, after) else {
            // Nimmt die Stimme den Satz gar nicht an, ist sofort wieder Ruhe.
            val taken = tts!!.speak(forEar(text), if (after) TextToSpeech.QUEUE_ADD else TextToSpeech.QUEUE_FLUSH, null, "k") == TextToSpeech.SUCCESS
            main.removeCallbacks(look); main.postDelayed(look, if (taken) 400 else 0)
        }
    }
    /** Nicht jedes Gerät meldet zuverlässig, wann seine Stimme fertig ist. Darum wird nachgefragt, und nur solange sie spricht. */
    private val look = object : Runnable { override fun run() { if (closed || byNarrator || !speaking) return; if (tts?.isSpeaking == true) main.postDelayed(this, 120) else ended() } }
    private fun ended() {
        while (true) { val next = later.removeFirstOrNull() ?: break; val parts = next.takes(); if (parts != null || german) return begin(next.text, parts, true) }
        speaking = false
    }
    private fun late() { waiting?.let { if (awake && (takes != null || answered)) say(it, false) } }
    private fun hush() { main.removeCallbacks(look); narrator?.stop(); if (german) tts?.stop() }
    fun quiet() { waiting = null; later.clear(); hush(); speaking = false }
    /** Wie schnell das Gerät den nächsten Satz spricht; 1 ist wie überall. Die Erzählerin hat immer ihr eigenes Tempo. */
    fun pace(by: Float) { slow = by; if (german && !closed) tts?.pace(by) }
    private var slow = 1f
    fun close() { quiet(); closed = true; narrator?.close(); tts?.shutdown(); pool.release() }

    private companion object { val RATES = floatArrayOf(1f, 1.06f, .95f, 1.02f, .98f, 1.09f) }
}
