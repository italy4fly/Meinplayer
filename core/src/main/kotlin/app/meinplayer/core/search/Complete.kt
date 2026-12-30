package app.meinplayer.core.search

/**
 * Ein Vorschlag beim Tippen.
 * @param text damit geht die Suche weiter; genau das stünde nach dem Antippen im Feld
 * @param hit führt stattdessen gleich zu diesem Titel
 * @param count so viele Treffer hat [text]
 */
class Completion internal constructor(val type: Type, val label: String, val text: String, val hit: Hit?, val count: Int) {
    enum class Type { TITLE, PERSON, GENRE, MOOD, TIME }
}

/** Ergänzt, was gerade getippt wird: höchstens [limit] Vorschläge, und keiner führt ins Leere. */
fun SearchIndex.complete(query: String, limit: Int = 6, alive: () -> Unit = {}): List<Completion> = complete(search(query, alive), limit, alive)

/** Dasselbe, wenn schon gesucht wurde. */
fun SearchIndex.complete(found: Found, limit: Int = 6, alive: () -> Unit = {}): List<Completion> {
    val query = found.query
    val words = Words.of(query)
    val typing = words.lastOrNull()?.takeIf { query.last().let { c -> !c.isWhitespace() } } ?: return emptyList()
    val start = query.trimEnd().let { q -> var from = 0; Words.each(q) { _, f, _ -> from = f }; q.substring(0, from) }
    val before = words.dropLast(1); val alone = before.isEmpty()

    /** Zählt nach, statt zu schätzen. Was die Suche danach nicht oder nur mit Tippfehlern fände, wird nicht vorgeschlagen. */
    fun offer(type: Completion.Type, label: String): Completion? {
        val text = start + label
        val n = Search(this, text, alive).run(exact = true).size
        return if (n == 0) null else Completion(type, label, text, null, n)
    }

    val ideas = ArrayList<Completion>()
    if (typing.length >= 2 || !alone && typing[0].isDigit()) {
        val meant = LinkedHashSet<Idea>()
        val plain = Words.pulledIn(typing).ifEmpty { typing }
        val phrase = words.takeLast(2).joinToString(" ")
        for (w in Ideas.phrases) if ((w.startsWith(typing) || w.startsWith(plain)) && (typing.length >= 3 || w.length <= 4)) Ideas.of(listOf(w)).let { it ?: Ideas.of(w.split(' ')) }?.singleOrNull()?.let(meant::add)
        if (typing[0].isDigit()) {
            // „19“ und „199“ sind auf dem Weg zu einem Jahrzehnt.
            for (from in 2010 downTo 1930 step 10) if (typing.length > 1 && from.toString().startsWith(typing) || "${from % 100}er".startsWith(typing)) meant += Ideas.decades(from)
            Ideas.of(listOf(typing))?.singleOrNull()?.let(meant::add)
        }
        val ordered = meant.sortedBy { !Words.joined(it.label).startsWith(typing) }
        for (i in ordered) {
            if (ideas.size == 2) break
            val type = when (i) { is Idea.Of -> Completion.Type.GENRE; is Idea.Feels -> Completion.Type.MOOD; is Idea.Years, Idea.New, is Idea.Short -> Completion.Type.TIME; else -> continue }
            // „zum la…“ soll nicht zu „zum Zum Lachen“ werden.
            if (i is Idea.Feels && !alone && Words.joined(i.label).startsWith(phrase)) continue
            offer(type, i.label)?.let(ideas::add)
        }
    }

    val people = ArrayList<Completion>()
    if (typing.length >= 3 && !typing[0].isDigit()) {
        val t = t; val fits = ByteArray(t.names.size); t.people.strict(typing, emptyList(), open = true, alone = false, inside = Words.ROOM, out = fits)
        // Der Vorname steht vielleicht schon da: „michael her“.
        val first = before.lastOrNull()?.takeIf { it !in Ideas.filler && it.length > 1 }
        val best = t.names.indices.filter { fits[it] > 0 && (Words.of(t.names[it]).let { w -> first == null || Ideas.of(listOf(first)) != null || first in w }) }
            .sortedWith(compareByDescending<Int> { p -> t.rolesAt[p + 1] - t.rolesAt[p] }.thenBy { t.names[it] })
        for (p in best.take(6)) {
            if (people.size == 2) break
            val name = t.names[p]
            val head = if (first != null && first in Words.of(name)) start.trimEnd().let { s -> var from = 0; Words.each(s) { _, f, _ -> from = f }; s.substring(0, from) } else start
            val text = head + name
            val n = Search(this, text, alive).run(exact = true).size
            if (n > 0) people += Completion(Completion.Type.PERSON, name, text, null, n)
        }
    }

    // Titel stehen für das Ganze, nicht für das letzte Wort. Was erst ab 18 ist, wird nie vorgeschlagen.
    val taken = HashSet<Any>()
    val titles = found.docs.asSequence().take(40).filter { !adult(it) && (found.meant != null || Words.of(name(it)).any { w -> words.any(w::startsWith) } || t.titles.whole(it, words.joinToString("")) > 0) }
        .filter { taken.add(kind(it) to Words.joined(name(it))) }.take(limit).map { d -> Completion(Completion.Type.TITLE, name(d), name(d), hit(d, found.meant != null), 1) }.toList()
    // Beginnt ein Titel genau so, ist er wohl gemeint. Sonst führt der allgemeinere Vorschlag eher weiter.
    val exact = titles.filter { it.hit != null && t.titles.whole(it.hit.doc, words.joinToString("")) > 0 }.take(2)
    return (exact + ideas + people + (titles - exact.toSet())).take(limit)
}
