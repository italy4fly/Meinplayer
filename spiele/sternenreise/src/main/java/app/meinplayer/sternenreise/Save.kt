package app.meinplayer.sternenreise

import android.content.Context
import app.meinplayer.spiel.Cupboard
import org.json.JSONException
import org.json.JSONObject

private const val HEAD = "sternenreise 1"
/** Der ganze Stand hat wenige tausend Zeichen. Mehr kann nur ein Fehler sein. */
internal const val MOST = 200_000

internal fun write(json: String) = "$HEAD\n$json"
/** Was darin steht, prüft die Seite selbst Stück für Stück. Hier zählt nur, ob die Datei ganz ist; sonst gibt es null. */
internal fun read(text: String): String? {
    val json = text.removePrefix("$HEAD\n").takeIf { it != text } ?: return null
    return try { JSONObject(json); json } catch (_: JSONException) { null }
}

/** Sterne, Sticker und Stufen eines Kindes. Der Speicher der Seite selbst ist aus, er gehörte allen Kindern zusammen. */
class Store(context: Context, file: String, prefs: String) : Cupboard<String>(context, file, prefs, ::read, ::write) {
    /** Der neueste Stand, auch wenn er noch nicht geschrieben ist: Die Seite kann jederzeit neu geladen werden. */
    @Volatile private var now: String? = null
    /** Gelesen wird nur einmal, die Stimme fragt bei jedem Satz danach. */
    @Volatile private var opened = false
    /** Seite und App fragen von zwei Fäden aus. Ohne Schloss könnte der alte Stand einen eben gespeicherten verdecken. */
    @Synchronized override fun load() = now ?: if (opened) null else super.load().also { opened = true; now = it }
    /** Wünschen die Eltern „Langsam sprechen“, liest das Gerät: Die Erzählerin hat nur ihr eigenes Tempo. */
    val slow get() = try { load()?.let { JSONObject(it).optJSONObject("settings")?.opt("slow") } == true } catch (_: JSONException) { false }
    @Synchronized override fun save(state: String) { if (state.length > MOST) return; now = state; super.save(state) }
}
