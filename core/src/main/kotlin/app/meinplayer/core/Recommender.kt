package app.meinplayer.core

import kotlinx.serialization.Serializable
import java.time.DayOfWeek
import java.time.Instant
import java.time.ZoneId
import kotlin.math.pow
import kotlin.math.roundToInt

/** Einmal Fernsehen: welcher Sender, seit wann (Epochensekunden), wie lange. */
@Serializable
data class ChannelView(val key: String, val startedAt: Long, val secs: Int)

/** Was jemand an einem Titel gezeigt hat: gesehen oder gemerkt. Zeit in Epochensekunden. */
data class Signal(val key: String, val weight: Double, val at: Long, val favorite: Boolean = false)

/** Film oder Serie, reduziert auf das, was für Vorschläge zählt. */
class Title private constructor(
    val key: String, val name: String, val movie: Movie?, val series: Series?,
    categoryIds: List<String>, genre: String?, val year: Int?, val rating: Double?, val added: Long,
) {
    constructor(m: Movie) : this("movie:${m.id}", m.name, m, null, m.categoryIds, m.genre, m.year, m.rating, m.added)
    constructor(s: Series) : this("series:${s.id}", s.name, null, s, s.categoryIds, s.genre, s.year, s.rating, s.modified)

    val poster get() = movie?.poster ?: series?.poster
    internal val category = (if (movie != null) "m" else "s") + categoryIds.firstOrNull()
    internal val features: List<String> =
        categoryIds.map { (if (movie != null) "m" else "s") + it } + genre.orEmpty().split(',', '/', '|', '&').mapNotNull { g -> g.trim().lowercase().takeIf { it.length > 2 }?.let { "g$it" } }
    internal val decade get() = year?.let { it / 10 * 10 }
}

data class Suggestion(val title: Title, val reason: String)

/** @param personal false, solange zu wenig bekannt ist, um "für dich" zu behaupten */
class Suggestions(val items: List<Suggestion>, val personal: Boolean, val seed: Title?, val similar: List<Suggestion>)

/**
 * Vorschläge ohne Cloud und ohne Zusatzabfragen, nur aus Katalog und eigenem Verlauf.
 * Die Begründung ist immer der Punkt, der wirklich den Ausschlag gab.
 */
object Recommender {
    private const val ENOUGH = 3

    fun suggest(titles: List<Title>, signals: List<Signal>, hidden: Set<String>, now: Long, count: Int = 20): Suggestions {
        val byKey = titles.associateBy { it.key }
        val known = signals.mapNotNull { s -> byKey[s.key]?.let { it to s.copy(weight = s.weight * 0.5.pow((now - s.at).coerceAtLeast(0) / 86_400.0 / 45)) } }
            .filter { it.second.weight > 0.02 } // Uraltes zählt nicht mehr
            .sortedByDescending { it.second.weight }
        val frequency = HashMap<String, Int>()
        titles.forEach { t -> t.features.forEach { frequency.merge(it, 1, Int::plus) } }
        // Was auf einen Großteil zutrifft ("Filme DE"), sagt nichts über Geschmack.
        val tooBroad = titles.size * if (titles.size < 60) 0.5 else 0.25
        fun telling(t: Title) = t.features.filter { frequency.getValue(it) <= tooBroad }

        val taste = HashMap<String, Double>()
        val cause = HashMap<String, Pair<Title, Signal>>()
        for ((t, s) in known) for (f in telling(t)) { taste.merge(f, s.weight, Double::plus); cause.putIfAbsent(f, t to s) }
        val strongest = taste.values.maxOrNull() ?: 1.0
        val total = known.sumOf { it.second.weight }
        val decades = known.groupBy { it.first.decade }.mapValues { (_, l) -> l.sumOf { it.second.weight } / total }
        val personal = known.size >= ENOUGH && taste.isNotEmpty()
        val seen = signals.mapTo(HashSet()) { it.key } + hidden
        val day = now / 86_400

        fun score(t: Title): Pair<Double, Suggestion> {
            val liked = telling(t).mapNotNull { f -> taste[f]?.let { f to it / strongest } }.sortedByDescending { it.second }
            val affinity = 0.55 * ((liked.getOrNull(0)?.second ?: 0.0) * 0.75 + (liked.getOrNull(1)?.second ?: 0.0) * 0.25)
            val rated = t.rating?.takeIf { it > 0 && it < 10 }
            val rating = 0.20 * (rated?.let { ((it - 5) / 4).coerceIn(0.0, 1.0) } ?: 0.4)
            val fresh = 0.15 * (1 - (now - t.added) / 86_400.0 / 60).coerceIn(0.0, 1.0)
            val share = if (personal) t.decade?.let { decades[it] } ?: 0.0 else 0.0
            val decade = 0.10 * share
            val best = maxOf(affinity, rating, fresh, decade)
            val reason = when {
                best == affinity && liked.isNotEmpty() -> cause.getValue(liked[0].first).let { (c, s) -> if (s.favorite) "Passt zu „${c.name}“ auf deiner Liste" else "Weil du „${c.name}“ gesehen hast" }
                best == decade && share >= 0.5 -> "Aus den ${(t.decade!! % 100).toString().padStart(2, '0')}ern, wie vieles bei dir"
                best == fresh && fresh > 0 -> "Neu bei deinem Anbieter"
                rated != null && rated >= 7 -> (rated * 10).roundToInt().let { "Hoch bewertet: ${it / 10},${it % 10}" }
                fresh > 0 -> "Neu bei deinem Anbieter"
                else -> t.year?.let { "Aus dem Jahr $it" } ?: "Zum Entdecken"
            }
            // Winziger Tageswürfel: gleich gute Titel wechseln sich ab, aber nicht unter dem Finger.
            val dice = Math.floorMod(mix(t.key.hashCode() xor day.toInt() * -0x61c88647), 1000) / 1000.0 * 0.03
            return affinity + rating + fresh + decade + dice to Suggestion(t, reason)
        }

        // Anbieter führen denselben Film oft mehrfach: Gesehenes nicht als Kopie vorschlagen und nichts doppelt.
        fun same(t: Title) = Triple(t.movie != null, Names.key(t.name).ifEmpty { t.key }, t.year)
        val seenTitles = seen.mapNotNullTo(HashSet()) { byKey[it]?.let(::same) }
        val ranked = titles.filter { it.key !in seen && (seenTitles.isEmpty() || same(it) !in seenTitles) }.map(::score)
            .sortedByDescending { it.first }.map { it.second }.distinctBy { same(it.title) }

        val seed = known.firstOrNull { (t, s) -> !s.favorite && s.weight >= 0.4 && telling(t).isNotEmpty() }?.first
        val seedFeatures = seed?.let(::telling)?.toSet().orEmpty()
        val similar = if (!personal || seed == null) emptyList() else ranked.asSequence()
            .map { s -> s to telling(s.title).count { it in seedFeatures } }.filter { it.second > 0 }
            .sortedByDescending { it.second }.take(12).map { it.first }.toList().takeIf { it.size >= 4 }.orEmpty()
        val taken = similar.mapTo(HashSet()) { it.title.key }

        val perCategory = HashMap<String, Int>()
        val rest = ranked.filter { it.title.key !in taken }
        val varied = rest.filter { perCategory.merge(it.title.category, 1, Int::plus)!! <= 4 }.take(count)
        val chosen = varied.toHashSet()
        val items = varied + if (varied.size < 6) rest.filter { it !in chosen }.take(count - varied.size) else emptyList()
        return Suggestions(items, personal, seed.takeIf { similar.isNotEmpty() }, similar)
    }

    /** Verwürfelt alle Bits, damit aus dem nächsten Tag wirklich eine andere Reihenfolge wird. */
    private fun mix(seed: Int): Int {
        var h = (seed xor (seed ushr 16)) * -0x7a143595
        h = (h xor (h ushr 13)) * -0x3d4d51cb
        return h xor (h ushr 16)
    }

    /** Sender, die jemand um diese Zeit gewohnheitsmäßig einschaltet: an mindestens drei Tagen in vier Wochen. */
    fun habits(views: List<ChannelView>, now: Long, zone: ZoneId = ZoneId.systemDefault()): List<String> {
        fun at(secs: Long) = Instant.ofEpochSecond(secs).atZone(zone)
        fun weekend(d: DayOfWeek) = d == DayOfWeek.SATURDAY || d == DayOfWeek.SUNDAY
        val here = at(now)
        return views.filter { v ->
            val t = at(v.startedAt)
            val hours = Math.floorMod(t.hour - here.hour, 24)
            now - v.startedAt in 3_600..28 * 86_400L && weekend(t.dayOfWeek) == weekend(here.dayOfWeek) && (hours <= 1 || hours == 23)
        }.groupBy { it.key }.mapValues { (_, l) -> l.map { at(it.startedAt).toLocalDate() }.distinct().size }
            .filter { it.value >= ENOUGH }.entries.sortedByDescending { it.value }.map { it.key }
    }
}
