package app.meinplayer.downloads

import app.meinplayer.core.Catalog
import app.meinplayer.core.Category
import app.meinplayer.core.Episode
import app.meinplayer.core.KidsPolicy
import app.meinplayer.core.Movie
import app.meinplayer.core.Names
import app.meinplayer.core.Series
import app.meinplayer.data.Keys
import app.meinplayer.data.Profile
import app.meinplayer.data.readPatiently
import app.meinplayer.data.writeSafely
import app.meinplayer.playback.Playable
import app.meinplayer.playback.episodeName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.io.IOException

/** Was von einem Download auch nach einem Neustart gilt. Warum gerade gewartet wird, ergibt sich immer neu, siehe [Hold]. */
@Serializable
enum class Stage { OPEN, PAUSED, DONE, FAILED }

/** Worauf gewartet wird. */
enum class Hold(val words: String, internal val need: Need) {
    PLAYING("Pause, solange du hier etwas schaust", Need.WORK),
    ASLEEP("Geht bald von selbst weiter", Need.WORK),
    OFFLINE("Wartet auf Internet", Need.LATER),
    WIFI("Wartet auf WLAN", Need.LATER),
    METERED("Wartet: Dieses WLAN ist als kostenpflichtig eingestellt", Need.LATER),
    ROAMING("Wartet, bis du zurück im eigenen Mobilnetz oder im WLAN bist", Need.LATER),
    BUSY("Wartet: Dein Zugang wird gerade benutzt", Need.SOON),
    ELSEWHERE("Pause, weil auf einem anderen Gerät jemand schaut", Need.SOON),
    SERVER("Wartet: Der Anbieter antwortet gerade nicht", Need.SOON),
    CATALOG("Wartet, bis die Inhalte geladen sind", Need.WORK),
    SPACE("Zu wenig Speicher frei. Lösche etwas, dann geht es weiter", Need.LATER),
    STORAGE("Auf den Speicher lässt sich gerade nicht schreiben", Need.SOON),
    LOGIN("Melde dich an, dann geht es weiter", Need.NONE),
    EXPIRED("Dein Abo ist abgelaufen. Danach geht es hier weiter", Need.NONE),
}

/** Wie dringend die App wach bleiben soll: jetzt, gleich wieder, wenn Netz oder Platz da ist, gar nicht. */
enum class Need { WORK, SOON, LATER, NONE }

/**
 * Ein Film oder eine Folge für unterwegs. Darin steht nie eine Adresse, auch keine von Bildern: Die baut die App erst beim Laden aus dem aktuellen Zugang.
 * @param id heisst wie die Datei und verrät nichts über den Inhalt
 * @param categories so, wie sie beim Bestellen hiessen: Danach entscheidet sich ohne Katalog, was ein Kind sehen darf
 * @param home unkenntlich gemachter Anbieter: Bei einem anderen gehört dieselbe Nummer zu etwas anderem
 */
@Serializable
data class Download(
    val id: String, val extension: String, val movie: Movie? = null, val series: Series? = null, val episode: Episode? = null, val categories: List<Category> = emptyList(), val home: String = "",
    val addedAt: Long = 0, val stage: Stage = Stage.OPEN, val total: Long? = null,
    /** Warum es nicht geklappt hat. */
    val reason: String? = null,
    /** Was unterwegs aufgefallen ist, etwa dass es von vorn beginnen musste. */
    val note: String? = null,
    val doneAt: Long = 0,
    /** Gelöscht, aber noch in Gebrauch: Die Datei geht, sobald der Player sie loslässt. */
    val gone: Boolean = false,
    /** Die Angaben unten sind geholt. Bis dahin weiss niemand, ob das Genre für ein Kind passt. */
    val known: Boolean = false,
    val plot: String? = null, val genre: String? = null, val cast: String? = null, val director: String? = null, val durationSecs: Int? = null, val poster: Boolean = false, val scene: Boolean = false,
) {
    val key get() = movie?.let { Keys.movie(it.id) } ?: Keys.episode(episode!!.id)
    val title get() = movie?.name ?: series!!.name
    val subtitle get() = episode?.let { "${episodeName(it.season, it.number)} · ${it.title}" } ?: movie?.year?.toString()
    val adult get() = movie?.adult == true || series?.adult == true || categories.any { it.adult }

    /** Kleiner ist kein Film, sondern ein Hinweis des Anbieters: weniger als 120 kbit/s gibt es nicht. */
    internal val atLeast get() = (durationSecs ?: episode?.durationSecs)?.let { minOf(it, LONGEST) * 15_000L } ?: LEAST

    /** Dasselbe Video? Die Nummer allein genügt nicht: Anbieter vergeben sie neu. */
    internal fun matches(item: Playable) = when (item) {
        // In 4K oder nicht: Es bleibt derselbe Film, und zweimal braucht ihn niemand.
        is Playable.Film -> movie != null && (movie.id == item.movie.id || movie.year != null && movie.year == item.movie.year) && Names.film(movie.name) == Names.film(item.movie.name)
        is Playable.Show -> episode != null && (episode.id == item.episode.id || series!!.id != item.series.id && episode.season == item.episode.season && episode.number == item.episode.number) && same(series!!.name, item.series.name)
        else -> false
    }

    // Was jemand schauen will, gehört in kein Protokoll.
    override fun toString() = "Download(***)"

    companion object {
        private const val LEAST = 2L * 1024 * 1024
        /** Manche Anbieter nennen Unsinn als Dauer. Danach wäre jeder Film nur ein kurzer Hinweis. */
        private const val LONGEST = 4 * 3600
        internal fun same(a: String, b: String) = Names.key(a) == Names.key(b)
    }
}

/** @param shows alle Folgen der Serien, von denen etwas geladen ist: Nur so ist auch ohne Netz klar, welche die nächste wäre */
@Serializable
data class Book(
    val items: List<Download> = emptyList(), val shows: Map<Int, List<Episode>> = emptyMap(),
    val wifiOnly: Boolean = true,
    /** Gesehene Folgen von selbst löschen. */
    val tidy: Boolean = false,
    /** Kinder dürfen hier ohne PIN laden, was sie sehen dürfen. Löschen bleibt Sache der Eltern. */
    val kids: Boolean = false,
)

/**
 * Darf dieses Profil das sehen? Steht der Titel noch im Katalog, gilt der Stand von dort, sonst der vom Bestellen.
 * Fehlt etwas, um es zu beurteilen, bleibt es für Kinder zu.
 */
internal fun allowed(d: Download, p: Profile, catalog: Catalog?): Boolean {
    if (!p.child) return !(d.adult && p.data.settings.hideAdult)
    fun genre(now: String?) = if (now == null && !d.known && (d.movie?.genre ?: d.series?.genre) == null) null else listOfNotNull(now, d.movie?.genre ?: d.series?.genre, d.genre).distinct().joinToString(", ")
    d.movie?.let { own ->
        val now = catalog?.movies?.firstOrNull { it.id == own.id && Download.same(it.name, own.name) }
        val rules = KidsPolicy(p.access, if (now != null) catalog else Catalog(movieCategories = d.categories))
        val m = (now ?: own).let { it.copy(genre = genre(it.genre), adult = it.adult || d.adult) }
        return rules.allows(m) && !rules.needsGenre(m)
    }
    val own = d.series!!
    val now = catalog?.series?.firstOrNull { it.id == own.id && Download.same(it.name, own.name) }
    val rules = KidsPolicy(p.access, if (now != null) catalog else Catalog(seriesCategories = d.categories))
    val s = (now ?: own).let { it.copy(genre = genre(it.genre), adult = it.adult || d.adult) }
    return rules.allows(s) && !rules.needsGenre(s)
}

/**
 * Hält die Liste auf dem Speicher. Neben ihr liegt zu jedem Download ein eigener Zettel: Ist die Liste kaputt, entsteht sie daraus neu, und niemand muss Gigabytes nochmals laden.
 */
internal class Shelf(private val dir: File) {
    private val json = Json { ignoreUnknownKeys = true; coerceInputValues = true }
    private val file = File(dir, "liste.json")
    private val written = HashMap<String, Download>()

    fun slip(id: String) = File(dir, "$id.json")
    fun poster(id: String) = File(dir, "$id.bild")
    fun scene(id: String) = File(dir, "$id.szene")

    fun read(): Book {
        if (!file.exists() && slips().isEmpty()) return Book()
        return try { json.decodeFromString<Book>(file.readPatiently()) } catch (_: Exception) { Book(slips().mapNotNull { f -> try { json.decodeFromString<Download>(f.readText()) } catch (_: Exception) { null } }.sortedBy { it.addedAt }) }
    }

    private fun slips() = dir.listFiles().orEmpty().filter { it.name.endsWith(".json") && it.name != file.name }

    /** @return false, wenn der Speicher voll ist. Die App läuft weiter, nur ohne Merken. */
    @Synchronized
    fun write(book: Book): Boolean = try {
        dir.mkdirs()
        // Zuerst die Zettel: Geht dazwischen der Strom weg, steht lieber einer zu viel da.
        for (d in book.items) if (written[d.id] != d) { slip(d.id).writeSafely(json.encodeToString(d).toByteArray()); written[d.id] = d }
        file.writeSafely(json.encodeToString(book).toByteArray())
        val ids = book.items.mapTo(HashSet()) { it.id }
        written.keys.retainAll(ids)
        dir.listFiles().orEmpty().forEach { f -> if (f.name != file.name && f.name.substringBefore('.') !in ids) f.delete() }
        true
    } catch (_: IOException) { false }
}
