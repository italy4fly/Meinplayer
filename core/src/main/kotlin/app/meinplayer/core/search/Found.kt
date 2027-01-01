package app.meinplayer.core.search

import app.meinplayer.core.Names
import app.meinplayer.core.Quality

/** Die Knöpfe, mit denen sich ein Ergebnis eingrenzen lässt. Innerhalb eines Knopfs gilt „oder“, zwischen ihnen „und“. */
enum class Facet { KIND, GENRE, MOOD, YEARS, QUALITY, RATING, SEEN, LANGUAGE }

/**
 * @param years etwa 1990..1999 oder 2004..2004
 * @param quality mindestens; nur bei Titeln, deren Qualität der Anbieter nennt
 * @param rating mindestens, von 10
 * @param seen true = schon gesehen, false = noch nicht
 * @param german true = deutsch, false = andere Sprachen; lohnt nur, wer auch fremdsprachige Kategorien eingeblendet hat
 */
data class Filter(
    val kinds: Set<Kind> = emptySet(), val genres: Set<Genre> = emptySet(), val moods: Set<Mood> = emptySet(), val years: IntRange? = null,
    val quality: Quality? = null, val rating: Int? = null, val seen: Boolean? = null, val german: Boolean? = null,
) {
    /** So viele Knöpfe sind gedrückt. */
    val active: Int get() = Facet.entries.count(::uses)
    fun uses(f: Facet) = when (f) {
        Facet.KIND -> kinds.isNotEmpty(); Facet.GENRE -> genres.isNotEmpty(); Facet.MOOD -> moods.isNotEmpty(); Facet.YEARS -> years != null
        Facet.QUALITY -> quality != null; Facet.RATING -> rating != null; Facet.SEEN -> seen != null; Facet.LANGUAGE -> german != null
    }
    fun without(f: Facet) = when (f) {
        Facet.KIND -> copy(kinds = emptySet()); Facet.GENRE -> copy(genres = emptySet()); Facet.MOOD -> copy(moods = emptySet()); Facet.YEARS -> copy(years = null)
        Facet.QUALITY -> copy(quality = null); Facet.RATING -> copy(rating = null); Facet.SEEN -> copy(seen = null); Facet.LANGUAGE -> copy(german = null)
    }
}

enum class Sort(val label: String) { BEST("Passt am besten"), NEW("Neu dabei"), YEAR("Erscheinungsjahr"), RATING("Bewertung"), NAME("A bis Z"), LENGTH("Kürzeste zuerst") }

/**
 * Wie viele Titel übrig bleiben, wenn man diese Auswahl antippt. Alle anderen Knöpfe sind schon berücksichtigt, und was auf null führte, fehlt.
 * [decades] und [years] nennen das erste Jahr; [quality] und [rating] zählen „mindestens“.
 */
class Counts internal constructor(
    val kinds: Map<Kind, Int>, val genres: Map<Genre, Int>, val moods: Map<Mood, Int>, val decades: Map<Int, Int>, val years: Map<Int, Int>,
    val quality: Map<Quality, Int>, val rating: Map<Int, Int>, val seen: Map<Boolean, Int>, val german: Map<Boolean, Int>,
) {
    /** Ein Knopf mit nur einer Möglichkeit ist keiner. */
    fun offers(f: Facet): Boolean = when (f) {
        Facet.KIND -> kinds.size > 1; Facet.GENRE -> genres.size > 1; Facet.MOOD -> moods.isNotEmpty(); Facet.YEARS -> decades.size > 1
        Facet.QUALITY -> quality.isNotEmpty(); Facet.RATING -> rating.isNotEmpty(); Facet.SEEN -> seen.size > 1; Facet.LANGUAGE -> german.size > 1
    }
}

/**
 * @param total so viele sind es insgesamt; [hits] zeigt höchstens so viele wie verlangt
 * @param sorts nur, wonach sich hier wirklich ordnen lässt
 * @param relaxed ist die Seite leer: So viele wären es ohne diesen einen Knopf
 * @param open so viele Filme passen zu allen übrigen Knöpfen, nur kennt die App ihr Genre nicht: Sie fehlen darum
 */
class View internal constructor(val hits: List<Hit>, val total: Int, val counts: Counts, val sorts: List<Sort>, val relaxed: Map<Facet, Int>, val open: Int = 0)

/** Was zu einem Text gefunden wurde. @param meant so wäre es wohl richtig geschrieben: „Meintest du …“; null, wenn nichts zu berichtigen war */
class Found internal constructor(internal val index: SearchIndex, val query: String, internal val docs: IntArray, private val scores: IntArray?, val meant: String?, private val typos: Set<Int> = emptySet()) {
    val size get() = docs.size
    val isEmpty get() = docs.isEmpty()
    /** Die besten zuerst. Beim blossen Stöbern gibt es noch keine Reihenfolge, dafür ist [view] da. */
    fun hits(limit: Int = 60): List<Hit> = docs.take(limit).map { index.hit(it, it in typos) }

    /**
     * Grenzt ein und ordnet, ohne neu zu suchen.
     * @param seen Schlüssel dessen, was dieses Profil schon gesehen hat, etwa "movie:12"
     */
    fun view(filter: Filter = Filter(), sort: Sort = Sort.BEST, seen: Set<String> = emptySet(), limit: Int = 300, alive: () -> Unit = {}): View {
        val t = index.t
        fun ids(kind: String) = seen.mapNotNull { if (it.startsWith(kind)) it.substring(kind.length).toIntOrNull() else null }.toIntArray().also { it.sort() }
        val films = ids("movie:"); val shows = ids("series:")
        val genres = filter.genres.fold(0) { m, g -> m or g.bit }; val moods = filter.moods.fold(0) { m, g -> m or g.bit }
        val kinds = IntArray(3); val byGenre = IntArray(Genre.entries.size); val byMood = IntArray(Mood.entries.size); val years = IntArray(256)
        val quality = IntArray(6); val rating = IntArray(11); val bySeen = IntArray(2); val german = IntArray(3); val relaxed = IntArray(Facet.entries.size)
        val left = Ints(256); var lengths = 0; var rated = 0; var dated = 0; var older = 0; var open = 0
        val guessed = (1 shl Facet.GENRE.ordinal) or (1 shl Facet.MOOD.ordinal)
        for ((i, d) in docs.withIndex()) {
            if (i and 4095 == 0) alive()
            val kind = index.kind(d); val y = t.year[d].toInt(); val r = t.rating[d] / 10
            val known = kind != Kind.CHANNEL && (if (kind == Kind.MOVIE) films else shows).binarySearch(index.id(d)) >= 0
            // Welche Knöpfe stehen diesem Titel im Weg? Steht nur einer im Weg, zählt er bei dessen anderen Möglichkeiten mit.
            var miss = 0
            fun need(f: Facet, ok: Boolean) { if (!ok) miss = miss or (1 shl f.ordinal) }
            if (filter.kinds.isNotEmpty()) need(Facet.KIND, kind in filter.kinds)
            if (genres != 0) need(Facet.GENRE, t.genres[d] and genres != 0)
            if (moods != 0) need(Facet.MOOD, t.moods[d].toInt() and moods != 0)
            filter.years?.let { need(Facet.YEARS, y in it) }
            filter.quality?.let { need(Facet.QUALITY, t.quality[d] > it.rank) }
            filter.rating?.let { need(Facet.RATING, r >= it) }
            filter.seen?.let { need(Facet.SEEN, kind != Kind.CHANNEL && known == it) }
            filter.german?.let { need(Facet.LANGUAGE, t.language[d].toInt() == if (it) 1 else 2) }
            fun counts(f: Facet) = miss and (1 shl f.ordinal).inv() == 0
            if (miss == 0) { left.add(d); if (t.minutes[d] > 0) lengths++; if (t.rating[d] > 0) rated++; if (y > 0) dated++; if (t.added[d] > 0) older++ }
            if (miss != 0 && miss and guessed.inv() == 0 && kind == Kind.MOVIE && t.genres[d] == 0 && !index.adult(d)) open++
            if (miss != 0 && Integer.bitCount(miss) > 1) continue
            for (f in Facet.entries) if (counts(f)) relaxed[f.ordinal]++
            if (counts(Facet.KIND)) kinds[kind.ordinal]++
            if (counts(Facet.GENRE)) for (g in byGenre.indices) if (t.genres[d] and (1 shl g) != 0) byGenre[g]++
            if (counts(Facet.MOOD)) for (g in byMood.indices) if (t.moods[d].toInt() and (1 shl g) != 0) byMood[g]++
            if (counts(Facet.YEARS) && y in FIRST..FIRST + 255) years[y - FIRST]++
            if (counts(Facet.QUALITY)) quality[t.quality[d].toInt()]++
            if (counts(Facet.RATING)) rating[r]++
            if (counts(Facet.SEEN) && kind != Kind.CHANNEL) bySeen[if (known) 1 else 0]++
            if (counts(Facet.LANGUAGE)) german[t.language[d].toInt()]++
        }
        fun <T> some(all: List<T>, n: (T) -> Int): Map<T, Int> = all.associateWith(n).filterValues { it > 0 }
        val counts = Counts(
            some(Kind.entries) { kinds[it.ordinal] }, some(Genre.entries) { byGenre[it.ordinal] }.toList().sortedByDescending { it.second }.toMap(), some(Mood.entries) { byMood[it.ordinal] },
            some((2050 downTo FIRST step 10).toList()) { f -> (f..f + 9).sumOf { years.getOrElse(it - FIRST) { 0 } } }, some((2050 downTo FIRST).toList()) { years[it - FIRST] },
            some(listOf(Quality.UHD, Quality.FHD, Quality.HD)) { q -> (q.rank + 1..5).sumOf { quality[it] } }, some(listOf(8, 7, 6)) { m -> (m..10).sumOf { rating[it] } },
            some(listOf(false, true)) { bySeen[if (it) 1 else 0] }, some(listOf(true, false)) { german[if (it) 1 else 2] },
        )
        val sorts = Sort.entries.filter { when (it) { Sort.BEST -> true; Sort.NAME -> left.count > 1; Sort.NEW -> older > 1; Sort.YEAR -> dated > 1; Sort.RATING -> rated > 1; Sort.LENGTH -> lengths > 1 } }
        alive()
        val order = order(left.done(), sort)
        return View(order.take(limit).map { index.hit(it, it in typos) }, left.count, counts, sorts, if (left.count > 0) emptyMap() else some(Facet.entries.filter(filter::uses)) { relaxed[it.ordinal] }, open)
    }

    /** Was nicht bekannt ist, steht hinten. Bei Gleichstand gilt, was besser passt. */
    private fun order(left: IntArray, sort: Sort): IntArray {
        val t = index.t
        if (sort == Sort.BEST && scores != null) return left
        if (sort == Sort.NAME) return left.map { it to Words.joined(index.name(it)) }.sortedWith(compareBy({ it.second.isEmpty() }, { it.second.firstOrNull()?.isDigit() == true }, { it.second })).map { it.first }.toIntArray()
        val by = LongArray(left.size) { i -> val d = left[i]
            val v: Long = when (sort) { Sort.NEW -> t.added[d] / 60; Sort.YEAR -> t.year[d].toLong(); Sort.RATING -> t.rating[d].toLong(); Sort.LENGTH -> t.minutes[d].let { if (it > 0) 2000L - it else 0L }; else -> Search.popular(index, d).toLong() }
            (v.coerceIn(0, 0x7ffffffe) shl 32) or (Int.MAX_VALUE - i).toLong()
        }.also { it.sort() }
        return IntArray(left.size) { left[Int.MAX_VALUE - (by[by.size - 1 - it] and 0xffffffffL).toInt()] }
    }

    /** Wer aus dem Text hier mitspielt: „Mit …“ oder „Regie: …“. Sonst null, dann erklärt sich der Treffer durch seinen Titel oder sein Genre. */
    fun because(hit: Hit): String? {
        val t = index.t; val said = Words.of(meant ?: query).filter { it.length > 1 && it !in Ideas.filler }
        if (said.isEmpty()) return null
        val title = Words.of(hit.name)
        val by = (t.castAt[hit.doc] until t.castAt[hit.doc + 1]).map { t.cast[it] }.filter { p -> Words.of(t.names[p shr 1]).any { w -> said.any { it.length > 2 && w.startsWith(it) && title.none { x -> x.startsWith(it) } } } }
        val best = by.maxByOrNull { p -> Words.of(t.names[p shr 1]).count { w -> said.any(w::startsWith) } } ?: return null
        return (if (best and 1 == 1) "Regie: " else "Mit ") + t.names[best shr 1]
    }

    internal companion object { const val FIRST = 1880 }
}

/** Derselbe Film steht bei manchen Anbietern mehrfach im Katalog. */
internal fun SearchIndex.same(d: Int): Any = Triple(kind(d), Names.film(name(d)).ifEmpty { d.toString() }, t.year[d])
