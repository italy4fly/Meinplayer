package app.meinplayer.spiel

import android.content.Context
import android.content.Intent
import android.speech.tts.TextToSpeech
import android.speech.tts.Voice
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.edit
import androidx.lifecycle.compose.LifecycleResumeEffect
import java.util.Locale

/** Eine Stimme des Geräts, soweit sie für die Wahl zählt. Manche Hersteller schreiben „deu“ und „DEU“ statt „de“ und „DE“. */
data class Speaker(val id: String, val lang: String, val country: String, val quality: Int = Voice.QUALITY_NORMAL, val latency: Int = Voice.LATENCY_NORMAL, val online: Boolean = false, val missing: Boolean = false)

private val GERMAN = setOf("de", "deu", "ger")
private val HIGH_GERMAN = setOf("DE", "DEU", "AT", "AUT")

/**
 * Die deutschen Stimmen, die auf dem Gerät liegen, die beste zuerst. Für die Schweiz gibt es fast nie eine richtige, sondern nur einen Ersatz; darum kommen Deutschland und Österreich davor.
 * @param own die Stimme, die das Gerät selbst nähme: Klingen sonst alle gleich gut, haben die Eltern sie vielleicht dort schon ausgesucht
 */
fun ranked(all: List<Speaker>, own: String? = null) = all.filter { it.lang.lowercase() in GERMAN && !it.online && !it.missing }.distinctBy { it.id }
    .sortedWith(compareByDescending<Speaker> { it.country.uppercase() in HIGH_GERMAN }.thenByDescending { it.quality }.thenBy { it.latency }.thenByDescending { it.id == own }.thenByDescending { it.country.uppercase().startsWith("DE") }.thenBy { it.id })

/** In dieser Reihenfolge wird es versucht: zuerst, was die Eltern ausgesucht haben, sofern es noch da ist, dann die beste. */
fun wanted(all: List<Speaker>, chosen: String?, own: String? = null) = ranked(all, own).sortedByDescending { it.id == chosen }

/** Die Stimmen lesen „gross“ mit kurzem o. Gesprochen wird darum mit ß, geschrieben bleibt alles wie in der Schweiz üblich. */
fun forEar(text: String) = LONG.replace(text) { it.value.dropLast(2) + "ß" }
private val LONG = Regex("(?i)(gro|grö|blo|sto|stö|fu|fü|sü|grü|stra|spa|drau|\\w(ei|ie))ss(?!ch)|\\bauss(?=er)")

/** Kaum langsamer als normal und in der eigenen Tonlage: Verstellt klingt jede Stimme künstlich. */
private const val PACE = .95f
const val SAMPLE = "Hallo. Schön, dass du da bist. Was spielen wir heute?"

private const val PREFS = "spiele-stimme"
/** Die ausgesuchte Stimme gilt für alle Spiele, aber nur auf diesem Gerät: Andere Geräte haben andere. */
internal var Context.chosenVoice: String?
    get() = getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("name", null)
    set(id) = getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit { putString("name", id) }

/** Seit es die Erzählerin gibt, zählt eine Stimme des Geräts erst, wenn sie neben ihr ausgesucht wurde. Wer früher eine gewählt hat, hört darum zuerst die Erzählerin. */
private var Context.byDevice: Boolean
    get() = getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean("geraet", false)
    set(on) = getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit { putBoolean("geraet", on) }
/** Ob die Erzählerin spricht. */
internal val Context.narrated get() = !byDevice && Takes.exist(this)

private fun TextToSpeech.found(): Map<Speaker, Voice> = try { voices } catch (_: RuntimeException) { null }.orEmpty().filterNotNull().mapNotNull { v ->
    // Fremde Stimmen lassen manchmal etwas weg, das es laut Android immer gibt.
    val where: Locale = v.locale ?: return@mapNotNull null
    Speaker(v.name ?: return@mapNotNull null, where.language, where.country, v.quality, v.latency, v.isNetworkConnectionRequired, TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED in v.features.orEmpty()) to v
}.toMap()

/** Lässt das Gerät selbst wählen. @return der Name seiner Stimme, null, wenn es kein Deutsch kann */
private fun TextToSpeech.ownGerman(): String? = try {
    listOf(Locale.GERMANY, Locale.forLanguageTag("de-AT"), Locale.GERMAN, Locale.forLanguageTag("de-CH")).firstOrNull { isLanguageAvailable(it) >= TextToSpeech.LANG_AVAILABLE }?.let { language = it; voice?.name.orEmpty() }
} catch (_: RuntimeException) { null }

/** Stellt die beste deutsche Stimme ein, die ohne Internet spricht. @return false, wenn es keine gibt */
internal fun TextToSpeech.speakGerman(chosen: String?): Boolean {
    val own = ownGerman(); val found = found()
    fun take(v: Voice) = try { setVoice(v) == TextToSpeech.SUCCESS } catch (_: RuntimeException) { false }
    // Nennt das Gerät keine Liste, bleibt seine eigene Wahl; ins Internet geht auch sie nie.
    val ok = wanted(found.keys.toList(), chosen, own).any { take(found.getValue(it)) } || own != null && try { voice?.isNetworkConnectionRequired != true } catch (_: RuntimeException) { true }
    if (ok) { pace(1f); setPitch(1f) }
    return ok
}
internal fun TextToSpeech.pace(by: Float) = setSpeechRate(PACE * by)

const val NARRATOR = -1
/** Für die Einstellungen der Eltern: welche Stimmen es gibt, wie sie klingen, und wo es mehr davon gibt. Ihre technischen Namen sieht niemand. */
class VoiceBox internal constructor(private val context: Context) {
    /** Wie viele Stimmen zur Wahl stehen; null, solange das Gerät noch nachschaut. */
    var count by mutableStateOf<Int?>(null); private set
    /** Ob es die Erzählerin gibt. Sie braucht keine Stimme des Geräts und steht darum sofort zur Wahl. */
    val narrator = Takes.exist(context)
    /** Die Nummer der Stimme, [NARRATOR] für die Erzählerin. */
    var chosen by mutableStateOf(if (context.narrated) NARRATOR else 0); private set
    /** Die Seite des Geräts, auf der sich Stimmen laden lassen; null, wo es keine gibt. */
    var more by mutableStateOf<Intent?>(null); private set
    private var all = emptyList<Voice>()
    private var ready = false
    private var closed = false
    private val main = android.os.Handler(context.mainLooper)
    private val tts: TextToSpeech = TextToSpeech(context.applicationContext) { status -> main.post { if (!closed) { ready = status == TextToSpeech.SUCCESS; if (ready) look() else count = 0 } } }

    /** Auch nach dem Laden: Dann stehen die neuen Stimmen gleich da. */
    internal fun look() {
        if (!ready || closed) return
        val own = tts.ownGerman(); val found = tts.found()
        all = ranked(found.keys.toList(), own).map(found::getValue)
        if (chosen != NARRATOR) chosen = all.indexOfFirst { it.name == context.chosenVoice }.coerceAtLeast(0)
        count = all.size
        val load = Intent(TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA)
        // Zuerst die Seite der Stimme, die dieses Gerät benutzt: Bei einer anderen brächte das Laden nichts.
        more = listOfNotNull(tts.defaultEngine?.let { Intent(load).setPackage(it) }, load).firstOrNull { it.resolveActivity(context.packageManager) != null }
    }

    fun choose(i: Int) {
        val v = all.getOrNull(i) ?: return
        chosen = i; context.chosenVoice = v.name; if (narrator) context.byDevice = true
        reader?.stop()
        try { tts.voice = v; tts.pace(1f); tts.setPitch(1f); tts.speak(SAMPLE, TextToSpeech.QUEUE_FLUSH, null, "probe") } catch (_: RuntimeException) { }
    }
    private var reader: Narrator? = null
    private var sample: List<Take>? = null
    fun narrate() {
        if (!narrator) return
        chosen = NARRATOR; context.byDevice = false; if (ready) tts.stop()
        val r = reader ?: Narrator(PoolClips(context, main), { ms, act -> main.postDelayed({ if (!closed) act() }, ms) }) { }.also { reader = it }
        sample?.let { return r.say(it, false) }
        kotlin.concurrent.thread(name = "stimme") { val parts = Takes.load(context).of(SAMPLE).orEmpty(); main.post { sample = parts; if (!closed && chosen == NARRATOR) r.say(parts, false) } }
    }
    internal fun quiet() { if (ready) tts.stop(); reader?.stop() }
    internal fun close() { closed = true; tts.shutdown(); reader?.close() }
}

/** Die Stimme startet erst, wenn die Eltern diese Auswahl öffnen, und geht mit ihr wieder. */
@Composable
fun rememberVoiceBox(): VoiceBox {
    val context = LocalContext.current; val box = remember { VoiceBox(context) }
    LifecycleResumeEffect(box) { box.look(); onPauseOrDispose { box.quiet() } }
    DisposableEffect(box) { onDispose { box.close() } }
    return box
}
