package app.meinplayer.sternenreise

import app.meinplayer.spiel.key
import app.meinplayer.spiel.units

/** Alles ausserhalb einer Übung: Begrüssung, Abschluss, Sticker, Pause und Abend. */
const val FRAME = "rahmen"
internal const val SCRIPT = "sternenreise/stimme.txt"

/**
 * Was die Erzählerin vorliest, je Übung: die Sätze der Seite aus stimme.txt und die des Abends von hier.
 * Eine Übung, die hier fehlt, liest immer das Gerät; das sind die mit einzelnen Buchstaben, siehe texte.js.
 */
fun journeyTexts(script: List<String>): Map<String, List<String>> {
    val out = LinkedHashMap<String, MutableList<String>>(); var now: MutableList<String>? = null
    for (l in script) if (l.startsWith("[")) now = out.getOrPut(l.trim('[', ']')) { mutableListOf() } else if (l.isNotBlank() && !l.startsWith("#")) now!! += l
    // Der Abend kündigt sich mitten in der Aufgabe an, mit derselben Stimme.
    for ((group, texts) in out) { texts += SOON_WORDS; if (group == FRAME) { texts += NIGHT_WORDS; texts += ASLEEP_WORDS } }
    return out
}

/** Welche Aufnahmen jede Übung braucht. Fehlt auch nur eine, liest das Gerät die ganze Übung: Sonst wechselte die Stimme von Aufgabe zu Aufgabe. */
internal fun journeyKeys(script: List<String>) = journeyTexts(script).mapValues { (_, texts) -> texts.flatMap(::units).map(::key).toSet() }
