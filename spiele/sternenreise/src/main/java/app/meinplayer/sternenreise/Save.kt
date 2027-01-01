package app.meinplayer.sternenreise

import android.content.Context
import app.meinplayer.spiel.Cupboard
import app.meinplayer.spiel.SaveKind
import app.meinplayer.spiel.count
import app.meinplayer.spiel.listing
import org.json.JSONArray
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

/** Die laufende Runde steht mit im Stand. Die Seite kennt das Feld nicht und bekommt es nie zu sehen. */
private const val ROUND = "runde"

/** Was die Seite sich merkt, bevor jemand gespielt hat; steht so auch in freshStore() in index.html. */
internal val FRESH = JSONObject("""{"v":1,"name":"Sternenkind","settings":{"voice":true,"sound":true,"auto":true,"capsOnly":false,"adapt":true,"explain":false,"slow":false,"calm":false,"len":5,"plan":4,"planStop":false,"theme":"mix"},"stickers":[],"stars":0}""")
internal val FRESH_GAME = JSONObject("""{"level":1,"good":0,"rounds":0,"hist":[]}""")

/** Sterne, Sticker, Stufen und was die Eltern eingestellt haben. Der Tag, die laufende Runde und die schon gehörten Erklärungen zählen nicht. */
object JourneySaves : SaveKind {
    override val form = 1
    override fun core(text: String): String? {
        val all = read(text)?.let(::JSONObject) ?: return null
        for (k in listOf("day", ROUND, "seen")) all.remove(k)
        // Was noch ist wie am Anfang, fällt weg: Sonst wäre schon der erste Blick auf die Seite ein eigener Stand.
        all.optJSONObject("games")?.let { games -> for (k in games.keys().asSequence().toList()) games.optJSONObject(k)?.let { it.drop(FRESH_GAME); if (it.length() == 0) games.remove(k) }; if (games.length() == 0) all.remove("games") }
        all.optJSONObject("settings")?.let { it.drop(FRESH.getJSONObject("settings")); if (it.length() == 0) all.remove("settings") }
        all.optJSONArray("stickers")?.let { a -> all.put("stickers", JSONArray(List(a.length()) { a.opt(it).toString() }.sorted())) }
        all.drop(FRESH)
        return if (all.length() == 0) "" else plain(all)
    }
    /** Sterne und Sticker werden sonst nie weniger. Gleich nach „Alles zurücksetzen“ stellen die Eltern oft etwas ein, darum genügt es nicht, auf einen leeren Stand zu warten. */
    override fun anew(was: String, now: String): Boolean {
        val a = JSONObject(read(was) ?: return false); val b = JSONObject(read(now) ?: return false)
        fun JSONObject.stickers() = optJSONArray("stickers")?.let { s -> List(s.length()) { s.opt(it).toString() } }.orEmpty().toSet()
        return b.optInt("stars") < a.optInt("stars") || !b.stickers().containsAll(a.stickers())
    }
    override fun line(text: String) = read(text)?.let(::JSONObject)?.let { listing(count(it.optInt("stars"), "Stern", "Sterne"), count(it.optJSONArray("stickers")?.length() ?: 0, "Sticker", "Sticker")) } ?: "Noch keine Sterne"

    private fun JSONObject.drop(base: JSONObject) { for (k in base.keys()) if (has(k) && plain(opt(k)) == plain(base.opt(k))) remove(k) }
    /** Immer dieselbe Reihenfolge, egal in welcher es aufgeschrieben wurde. */
    private fun plain(x: Any?): String = when (x) {
        is JSONObject -> x.keys().asSequence().sorted().joinToString(",", "{", "}") { "${JSONObject.quote(it)}:${plain(x.opt(it))}" }
        is JSONArray -> (0 until x.length()).joinToString(",", "[", "]") { plain(x.opt(it)) }
        is String -> JSONObject.quote(x)
        else -> x.toString()
    }
}

/** Sterne, Sticker und Stufen eines Kindes. Der Speicher der Seite selbst ist aus, er gehörte allen Kindern zusammen. */
class Store(context: Context, file: String, prefs: String) : Cupboard<String>(context, file, prefs, ::read, ::write) {
    /** Der neueste Stand, auch wenn er noch nicht geschrieben ist: Die Seite kann jederzeit neu geladen werden. */
    @Volatile private var now: String? = null
    private var kept = ""
    /** Gelesen wird nur einmal, die Stimme fragt bei jedem Satz danach. */
    @Volatile private var opened = false
    /** Seite und App fragen von zwei Fäden aus. Ohne Schloss könnte der alte Stand einen eben gespeicherten verdecken. */
    @Synchronized override fun load(): String? {
        if (now != null || opened) return now
        opened = true; val text = super.load() ?: return null
        val all = JSONObject(text); val r = all.optJSONObject(ROUND)
        now = if (all.has(ROUND)) { all.remove(ROUND); kept = r?.toString().orEmpty(); all.toString().takeIf { all.length() > 0 } } else text
        return now
    }
    /** Die angefangene Runde, so wie die Seite sie gemeldet hat; leer, wenn das Kind auf der Startseite war. Sie überlebt auch, dass Android das Spiel ganz schliesst. */
    @get:Synchronized @set:Synchronized var round: String
        get() { load(); return kept }
        set(value) { load(); if (value == kept) return; kept = value; put() }
    /** Wünschen die Eltern „Langsam sprechen“, liest das Gerät: Die Erzählerin hat nur ihr eigenes Tempo. */
    val slow get() = try { load()?.let { JSONObject(it).optJSONObject("settings")?.opt("slow") } == true } catch (_: JSONException) { false }
    @Synchronized override fun save(state: String) { if (state.length > MOST) return; load(); now = state; put() }
    private fun put() = super.save(if (kept.isEmpty()) now ?: "{}" else try { JSONObject(now ?: "{}").put(ROUND, JSONObject(kept)).toString() } catch (_: JSONException) { now ?: "{}" })
}
