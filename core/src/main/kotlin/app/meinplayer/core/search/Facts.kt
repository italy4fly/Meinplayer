package app.meinplayer.core.search

import app.meinplayer.core.MovieDetails
import app.meinplayer.core.Names
import app.meinplayer.core.SeriesDetails
import app.meinplayer.core.replace
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.io.IOException
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream

/**
 * Was die Seite eines Titels verraten hat, auf das Nötigste gekürzt.
 * @param id "movie:12" oder "series:7"
 * @param name Prüfzahl des Titels: Anbieter vergeben Nummern neu, und dann gehörte das hier zu einem anderen Film
 * @param cues siehe [Cues]
 * @param own jemand hat die Seite selbst geöffnet
 */
@Serializable
data class Fact(
    val id: String, val name: Int, val at: Long, val genre: String? = null, val cast: List<String> = emptyList(), val director: List<String> = emptyList(),
    val secs: Int? = null, val year: Int? = null, val cues: List<String> = emptyList(), val own: Boolean = false,
) {
    val empty get() = genre == null && cast.isEmpty() && director.isEmpty() && secs == null
    // Was jemand geöffnet hat, gehört in kein Protokoll.
    override fun toString() = "Fact(***)"

    companion object {
        fun name(title: String) = Names.key(title).hashCode()
        fun of(id: Int, title: String, d: MovieDetails, at: Long, own: Boolean) = Fact("movie:$id", name(title), at, d.genre?.take(120), people(d.cast), people(d.director, 3), d.durationSecs, d.year, Cues.of(d.plot), own)
        fun of(id: Int, title: String, d: SeriesDetails, at: Long) = Fact("series:$id", name(title), at, d.genre?.take(120), people(d.cast), cues = Cues.of(d.plot), own = true)

        /** Die ersten stehen in den grossen Rollen. Mehr merkt sich niemand, und mehr sucht auch niemand. */
        fun people(text: String?, most: Int = 8): List<String> = text.orEmpty().split(',', ';', '/', '|', '\n').map { it.substringBefore('(').trim() }
            .filter { n -> n.length in 3..48 && n.count(Char::isLetter) >= 3 && n.none(Char::isDigit) && !n.startsWith("http") && n.lowercase() !in nobody }.distinctBy(Words::joined).take(most)
        private val nobody = setOf("n/a", "null", "none", "unknown", "unbekannt", "keine angabe", "diverse", "various", "various artists")
    }
}

/**
 * Hält auf dem Gerät fest, was über die Titel eines Anbieters schon bekannt ist: eine gepackte Datei je Anbieter, eine Zeile je Titel.
 * Ist die Datei beschädigt, gilt alles bis zur ersten unlesbaren Stelle. Mehr als [most] Titel werden es nie, dann gehen die ältesten.
 */
class FactStore(private val file: File, val most: Int = MOST) {
    /** Was der Sammler über Neustarts hinweg wissen muss, sonst finge die Tagesmenge jedes Mal von vorn an. @param rest vorher wird nicht mehr gefragt @param last an diesem Film ist es zuletzt gescheitert */
    @Serializable data class Diary(val version: Int = 1, val day: Long = 0, val asked: Int = 0, val rest: Long = 0, val trouble: Int = 0, val last: Int = 0)

    private val json = Json { ignoreUnknownKeys = true; coerceInputValues = true }
    private val facts = LinkedHashMap<String, Fact>()
    private var changed = 0
    private var opened = false
    private var gone = false
    @Volatile var diary = Diary()
        private set
    /** Steigt mit jeder Neuigkeit. */
    @Volatile var version = 0
        private set

    /** Liest beim ersten Mal die Datei; nicht auf dem Hauptfaden aufrufen. */
    @Synchronized fun open(): FactStore {
        if (opened) return this
        opened = true
        try {
            if (file.exists()) GZIPInputStream(file.inputStream().buffered()).bufferedReader().use { r ->
                var bytes = 0L; var first = true
                while (facts.size < most) {
                    val line = r.readLine() ?: break
                    bytes += line.length
                    if (bytes > LARGEST) break
                    if (first) { diary = json.decodeFromString(line); first = false } else json.decodeFromString<Fact>(line).let { facts[it.id] = it }
                }
            }
        } catch (_: IOException) { } catch (_: IllegalArgumentException) { }
        if (facts.isNotEmpty()) version++
        size = facts.size
        return this
    }

    /** Fragt auch die Oberfläche: Sie soll nicht warten, bis eine Datei geschrieben ist. */
    @Volatile var size = 0
        private set
    @Synchronized fun all(): Map<String, Fact> = HashMap(facts)
    /** null auch dann, wenn unter der Nummer inzwischen etwas anderes steht. */
    @Synchronized fun of(id: String, title: String): Fact? = facts[id]?.takeIf { it.name == Fact.name(title) }

    @Synchronized fun put(f: Fact) {
        if (gone) return
        val old = facts[f.id]
        // Kam diesmal nichts, ist das Bekannte immer noch besser.
        if (old != null && old.name == f.name && (f.empty && !old.empty || old.copy(at = f.at, own = f.own) == f)) return
        facts.remove(f.id); facts[f.id] = f
        if (facts.size > most) facts.remove((facts.values.firstOrNull { !it.own } ?: facts.values.first()).id)
        size = facts.size; changed++; version++
    }

    @Synchronized fun note(edit: (Diary) -> Diary) { if (gone) return; val d = edit(diary); if (d != diary) { diary = d; changed++ } }

    /** @param least so viele Neuigkeiten müssen es sein, damit sich das Schreiben lohnt */
    @Synchronized fun save(least: Int = 1) {
        if (gone || changed < least) return
        val tmp = File(file.path + ".tmp")
        try {
            file.parentFile?.mkdirs()
            tmp.outputStream().use { out ->
                val zip = GZIPOutputStream(out.buffered())
                zip.write((json.encodeToString(diary) + "\n").toByteArray())
                for (f in facts.values) zip.write((json.encodeToString(f) + "\n").toByteArray())
                zip.finish(); zip.flush(); out.fd.sync()
            }
            tmp.replace(file)
            changed = 0
        } catch (_: IOException) { tmp.delete() /* Speicher voll: Der bisherige Stand bleibt, und beim nächsten Mal klappt es vielleicht. */ }
    }

    /** Abgemeldet: Es bleibt nichts liegen, und wer noch daran arbeitet, schreibt nichts mehr hin. */
    @Synchronized fun clear() { gone = true; facts.clear(); size = 0; diary = Diary(); version++; file.delete(); File(file.path + ".tmp").delete() }

    companion object {
        const val MOST = 15_000
        /** Entpackt; schützt vor einer Datei, die nicht von hier ist. */
        private const val LARGEST = 24_000_000L
    }
}
