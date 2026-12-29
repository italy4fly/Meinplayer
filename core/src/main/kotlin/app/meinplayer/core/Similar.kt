package app.meinplayer.core

import kotlin.math.abs
import kotlin.math.ln

/** „Mehr wie dieser“: verwandte Titel aus der eigenen Bibliothek. Alles kommt aus dem Katalog, niemand wird gefragt. */
object Similar {
    /**
     * @param to der offene Titel, gern schon mit dem genaueren Genre aus den Details
     * @param hidden Schlüssel von Titeln, die nicht mehr vorgeschlagen werden sollen
     * @param people Besetzung und Regie je Schlüssel, soweit bekannt; Namen mit Komma getrennt
     * @return die ähnlichsten zuerst, bei gleichem Stand immer in derselben Reihenfolge
     */
    fun to(to: Title, titles: List<Title>, hidden: Set<String> = emptySet(), people: Map<String, String> = emptyMap(), count: Int = 12): List<Title> {
        if (to.movie?.adult == true || to.series?.adult == true) return emptyList()
        val film = to.movie != null
        val others = titles.filter { (it.movie != null) == film && it.key != to.key && it.key !in hidden && it.movie?.adult != true && it.series?.adult != true }
        // Je seltener ein Merkmal, desto mehr sagt es: „Filme DE“ haben alle gemeinsam, „Western“ nicht.
        val own = to.features.distinct()
        val frequency = IntArray(own.size)
        for (t in others) for (i in own.indices) if (own[i] in t.features) frequency[i]++
        val all = ln(others.size + 2.0)
        val telling = DoubleArray(own.size) { (ln((others.size + 2.0) / (frequency[it] + 1)) / all).coerceIn(0.0, 1.0) }
        val genres = own.indices.filter { own[it][0] == 'g' }.sumOf { telling[it] }.coerceAtLeast(0.2)
        val saga = Saga(to.name)
        val team = names(people[to.key])

        fun score(t: Title): Double {
            var genre = 0.0; var category = 0.0; var linked = false
            for (i in own.indices) if (own[i] in t.features) { linked = true; if (own[i][0] == 'g') genre += telling[i] else category = maxOf(category, telling[i]) }
            val together = saga.sameAs(t.name)
            val shared = if (team.isEmpty()) 0 else names(people[t.key]).count { it in team }
            if (!linked && !together && shared == 0) return NONE
            val years = if (to.year != null && t.year != null) (1 - abs(to.year - t.year) / 15.0).coerceAtLeast(0.0) else 0.0
            val rated = t.rating?.takeIf { it > 0 && it < 10 }?.let { ((it - 5) / 4).coerceIn(0.0, 1.0) } ?: 0.3
            return (if (together) 3.0 else 0.0) + 1.0 * genre / genres + 0.8 * category + 0.6 * shared.coerceAtMost(2) + 0.35 * years + 0.25 * rated
        }

        // Anbieter führen denselben Film oft mehrfach: weder ihn selbst noch etwas anderes doppelt zeigen.
        val self = Names.key(to.name)
        fun copy(t: Title) = Names.key(t.name).let { it.isNotEmpty() && it == self } && (t.year == null || to.year == null || t.year == to.year)
        return others.map { it to score(it) }.filter { it.second > NONE }
            .sortedWith(compareByDescending<Pair<Title, Double>> { it.second }.thenByDescending { it.first.rating ?: 0.0 }.thenByDescending { it.first.added }.thenBy { it.first.key })
            .asSequence().map { it.first }.filter { !copy(it) }.distinctBy { Names.key(it.name).ifEmpty { it.key } to it.year }.take(count).toList()
    }

    private const val NONE = -1.0
    private fun names(text: String?) = text.orEmpty().split(',', '/', ';').mapNotNullTo(HashSet()) { n -> n.trim().lowercase().takeIf { it.length > 4 } }

    /** Erkennt eine Reihe am Titel: „Toy Story“ und „Toy Story 3“, „Harry Potter und …“. Ein gemeinsames „Das Leben …“ genügt nicht. */
    private class Saga(name: String) {
        private val first = name.trim().takeWhile { it.isLetterOrDigit() }
        private val words = words(name)
        private val base = base(name)

        fun sameAs(other: String): Boolean {
            // Beides verlangt dasselbe erste Wort. Damit ist bei fast allen Titeln sofort Schluss.
            if (first.isEmpty() || !other.trimStart().startsWith(first, ignoreCase = true)) return false
            if (base.any(::telling) && base(other) == base) return true
            return words.zip(words(other)).takeWhile { (a, b) -> a == b }.count { telling(it.first) } >= 2
        }

        private fun words(s: String) = Names.searchable(s).split(' ').filter { it.isNotEmpty() }
        /** Vor dem Untertitel und ohne die Nummer dahinter. */
        private fun base(s: String): List<String> {
            val all = words(s.substringBefore(':').substringBefore(" - ").substringBefore(" – "))
            return all.dropLastWhile { w -> w in parts || w.all { it.isDigit() } }.ifEmpty { all }
        }
        private fun telling(word: String) = word.length > 2 && word !in common
    }

    private val parts = setOf("teil", "kapitel", "episode", "part", "ii", "iii", "iv", "v", "vi", "vii", "viii", "ix")
    private val common = setOf(
        "der", "die", "das", "den", "dem", "des", "ein", "eine", "einer", "eines", "und", "oder", "von", "vom", "zum", "zur", "mit", "aus", "für", "fur", "auf", "bei", "nach", "ist", "nicht",
        "the", "and", "for", "from", "with", "new", "neue", "neuen", "neues",
    )
}
