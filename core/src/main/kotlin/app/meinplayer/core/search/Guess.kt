package app.meinplayer.core.search

/** „Meintest du …?“ für die einfache Suche der Fernbedienung: Sie findet nur, was genau so geschrieben ist. */
object Guess {
    /** Der Name, der dem Getippten am nächsten kommt. null, wenn keiner nahe genug ist: Ein falscher Vorschlag hilft weniger als gar keiner. */
    fun nearest(query: String, names: Sequence<String>): String? {
        val asked = Words.of(query); if (asked.isEmpty() || asked.size > 6) return null
        val glued = asked.joinToString(""); val room = IntArray(Words.ROOM * 3)
        // Einzelne Buchstaben und sehr kurze Wörter müssen genau stimmen, dafür sorgt allowed().
        fun far(a: String, b: String, start: Boolean) = Words.distance(a, b, Words.allowed(a.length), start = start, room = room)
        var best: String? = null; var least = Int.MAX_VALUE
        for (name in names) {
            val words = Words.of(name); if (words.isEmpty()) continue
            var sum = 0
            for (a in asked) { val d = words.minOf { far(a, it, a.length >= 4) }; if (d >= Words.NO) { sum = Words.NO; break }; sum += d }
            // Auch „dasboot“ meint „Das Boot“.
            if (glued.length >= 5) sum = minOf(sum, far(glued, words.joinToString(""), true))
            if (sum >= Words.NO) continue
            // Bei gleicher Nähe gewinnt der kürzere Name: „Tatort“ vor „Tatort Berlin“.
            val score = sum * 1000 + name.length
            if (score < least) { least = score; best = name }
        }
        return best?.takeIf { it.trim() != query.trim() }
    }
}
