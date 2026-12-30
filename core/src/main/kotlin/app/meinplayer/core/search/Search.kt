package app.meinplayer.core.search

/**
 * Eine Suche. Jedes getippte Wort muss irgendwo passen: im Titel, bei den Personen oder als Genre, Stimmung, Zeit und dergleichen.
 * So versteht sie „lustig mit …“ und „krimi 90er“, ohne raten zu müssen, was wozu gehört.
 * Tippfehler kommen erst ins Spiel, wenn es so, wie es dasteht, nichts Rechtes gibt.
 */
internal class Search(private val index: SearchIndex, private val query: String, private val alive: () -> Unit) {
    private val t = index.t
    private val n = index.size

    /** Ein Wort oder eine Wendung. @param ideas was damit gemeint sein kann, jeweils alles zusammen */
    private inner class Token(val text: String, val others: List<String>, val open: Boolean, val hinted: Boolean, var needed: Boolean) {
        var ideas: List<Pair<List<Idea>, Int>> = emptyList(); var not = false
        val titles = ByteArray(n); val people = ByteArray(t.names.size); val meant = ByteArray(n); var fits = titles
        /** Mit dem Nachbarn zusammen war es eine einzige Wendung. */
        var span = 0
    }

    private val tokens: List<Token>
    /** Alles in einem Stück, ohne Leerzeichen. */
    private val glued: String

    init {
        val raw = query.take(80); val words = ArrayList<String>(); val spelled = ArrayList<String>()
        Words.each(raw) { w, from, to -> if (words.size < 9) { words += w; spelled += Words.joined(Words.spelledOut(raw.substring(from, to))) } }
        glued = words.joinToString("")
        val open = raw.lastOrNull()?.isWhitespace() != true
        // Nur Füllwörter: Dann ist wohl doch ein Titel gemeint, etwa „Das und mit“.
        val serious = words.any { it !in Ideas.filler }
        var hinted = false; val list = ArrayList<Token>()
        for ((i, w) in words.withIndex()) {
            if (w in Ideas.people) hinted = true else if (w in Ideas.filler || Ideas.of(listOf(w)) != null) hinted = false
            val last = i == words.lastIndex
            // Ein eben erst begonnenes Wort soll noch nichts wegnehmen.
            val begun = last && open && i > 0 && (w.length == 1 && !w[0].isDigit() || w.length == 2 && Ideas.people.any { it.startsWith(w) })
            list += Token(w, (listOf(spelled[i], Words.pulledIn(w)) + Words.sameNumber(w) + Words.numbered(w)).distinct() - w, last && open, hinted, !serious || w !in Ideas.filler && !begun)
        }
        tokens = list
        var i = 0
        while (i < tokens.size) {
            val hit = (3 downTo 1).firstNotNullOfOrNull { k -> if (i + k > tokens.size) null else Ideas.said(tokens.subList(i, i + k).map { it.text })?.let { k to it } }
            if (hit == null) { i++; continue }
            for (k in i until i + hit.first) { tokens[k].ideas = listOf(hit.second to Fit.IDEA); tokens[k].span = hit.first; tokens[k].needed = true }
            tokens.getOrNull(i - 1)?.takeIf { it.text in Ideas.without }?.let { w -> w.needed = false; for (k in i until i + hit.first) tokens[k].not = true }
            i += hit.first
        }
        tokens.lastOrNull()?.takeIf { it.open && it.ideas.isEmpty() && it.text.length >= 4 && it.needed }?.let { l ->
            l.ideas = Ideas.words.filter { it.startsWith(l.text) }.mapNotNull { Ideas.of(listOf(it)) }.distinct().map { it to Fit.IDEA_START }
        }
    }

    private val needed = tokens.filter { it.needed }.ifEmpty { tokens }

    /** @param exact nur nachsehen, ob und wie oft es das genau so gibt; ohne Tippfehler geht das viel schneller */
    fun run(exact: Boolean = false): Found {
        if (needed.isEmpty() || n == 0) return Found(index, query, IntArray(0), null, null)
        for (k in tokens) {
            alive()
            t.titles.strict(k.text, k.others, k.open, needed.size == 1, 4, k.titles)
            if (index.channelCount > 0 && k.text.length in 2..3) channelParts(k)
            if (k.needed && k.text !in Ideas.without) t.people.strict(k.text, k.others, k.open, false, Words.ROOM, k.people)
        }
        joined()
        for (k in needed) { alive(); k.ideas.forEach { (all, fit) -> idea(k, all, fit) }; k.fits = combine(k) }
        // Wer „Arte“ tippt und den Sender bekommt, sucht nicht auch noch den „Kindergarten Cop“.
        val strict = rank(null).let { l -> if (l.any { it.whole }) l.filter { !it.within } else l }
        val whole = strict.count { it.whole }
        if (whole > 0 || strict.size > 3) return found(strict, emptyList(), null)
        if (exact) return found(emptyList(), emptyList(), null)

        // Nichts, oder nur Wörter, die zufällig so anfangen. Je mehr schon dasteht, desto weniger darf falsch sein.
        val most = if (strict.isEmpty()) 5 else 2
        for (k in needed) {
            alive()
            t.titles.loose(k.text, k.open, most, k.titles); t.people.loose(k.text, k.open, most, k.people)
            if (k.span == 0 && k.text.length >= 5) for (w in Ideas.words) {
                val d = Words.distance(k.text, w, (Words.allowed(k.text.length) - 1).coerceAtMost(most))
                if (d != Words.NO) Ideas.of(listOf(w))?.let { k.ideas = k.ideas + (it to Fit.TYPO - 4 * d); idea(k, it, Fit.TYPO - 4 * d) }
            }
            k.fits = combine(k)
        }
        if (needed.size > 1 || strict.isEmpty()) ByteArray(n).let { all -> t.titles.nearly(glued, all); for (k in needed) for (d in 0 until n) if (all[d] > k.fits[d]) { k.fits[d] = all[d]; k.titles[d] = all[d] } }
        alive()
        val seen = strict.mapTo(HashSet()) { it.doc }
        var typos = rank(null).filter { it.doc !in seen }
        // Eines der kurzen Wörter darf ganz daneben sein, wenn sonst alles passt: „fack you göte“.
        if (typos.isEmpty() && seen.isEmpty() && needed.size > 2) needed.filter { it.text.length <= 3 && it.ideas.isEmpty() }.firstNotNullOfOrNull { k -> rank(k).ifEmpty { null } }?.let { typos = it }
        val best = typos.maxOfOrNull { it.base } ?: return found(strict, emptyList(), null)
        typos = typos.filter { it.base >= best - 4 }
        return found(strict, typos, if (strict.isEmpty()) meant(typos.maxWith(compareBy({ it.score }, { -it.doc })).doc) else null)
    }

    /** Sender heissen „ServusTV“ und „Super RTL“: Dort zählt auch ein kurzes Ende. */
    private fun channelParts(k: Token) {
        for (d in 0 until index.channelCount) if (k.titles[d] == 0.toByte()) Words.each(index.name(d)) { w, _, _ -> if (w.length > k.text.length && w.endsWith(k.text)) k.titles[d] = (Fit.INSIDE + 3).toByte() }
    }

    /** „Kinder Garten Cop“ und „har rypotter“: Was auseinandergerissen wurde, gehört vielleicht zusammen. */
    private fun joined() {
        for (i in 0 until tokens.size - 1) {
            val a = tokens[i]; val b = tokens[i + 1]
            if (!a.needed || !b.needed || a.text.length + b.text.length < 4) continue
            // „pro 7“ heisst „ProSieben“.
            val both = ByteArray(n); val who = ByteArray(t.names.size)
            for (end in b.others + b.text) { t.titles.exact(a.text + end, b.open, Fit.JOINED, both); t.people.exact(a.text + end, b.open, Fit.JOINED, who) }
            for (d in 0 until n) if (both[d] > 0) for (k in listOf(a, b)) if (both[d] > k.titles[d]) k.titles[d] = both[d]
            for (p in who.indices) if (who[p] > 0) for (k in listOf(a, b)) if (who[p] > k.people[p]) k.people[p] = who[p]
        }
        if (needed.size < 2 || glued.length < 3) return
        val all = ByteArray(n); t.titles.together(glued, tokens.last().open, all)
        // „kein ohr hasen“ ist ein einziges Wort.
        if (tokens.size > 2) t.titles.exact(glued, tokens.last().open, Fit.JOINED, all)
        for (d in 0 until n) if (all[d] > 0) for (k in needed) if (all[d] > k.titles[d]) k.titles[d] = all[d]
    }

    private fun idea(k: Token, all: List<Idea>, fit: Int) {
        for (d in (if (k.not) index.channelCount else 0) until n) {
            if (k.meant[d] >= fit || index.adult(d) || all.all { index.fits(d, it) } == k.not) continue
            // „ohne Horror“: Von wem das Genre nicht bekannt ist, der könnte trotzdem Horror sein.
            if (k.not && t.genres[d] == 0) continue
            // Einen Sender macht seine Kategorie noch nicht zum besten Treffer.
            k.meant[d] = (if (fit == Fit.IDEA && d < index.channelCount && all.none { it is Idea.Only || it is Idea.AtLeast }) Fit.IDEA_CHANNEL else fit).toByte()
        }
    }

    /** Das Beste aus Titel, Personen und Gemeintem, je Titel. */
    private fun combine(k: Token): ByteArray {
        val out = ByteArray(n)
        if (!k.not) for (d in 0 until n) out[d] = if (k.hinted && k.titles[d] > 0) (k.titles[d] - 15).coerceAtLeast(1).toByte() else k.titles[d]
        if (!k.not) for (p in k.people.indices) { val s = k.people[p].toInt(); if (s > 0) { val f = (if (k.hinted) s else (s - if (s > 50) 5 else 2)).toByte(); for (r in t.rolesAt[p] until t.rolesAt[p + 1]) { val d = t.roles[r]; if (f > out[d]) out[d] = f } } }
        for (d in 0 until n) if (k.meant[d] > out[d]) out[d] = k.meant[d]
        return out
    }

    /** @param within ein Wort steht nur irgendwo mitten in einem anderen */
    private class Ranked(val doc: Int, val base: Int, val score: Int, val whole: Boolean, val within: Boolean)

    /** @param except dieses Wort darf fehlen */
    private fun rank(except: Token?): List<Ranked> {
        val must = needed.filter { it !== except }
        // Spielt dieselbe Person bei mehreren Wörtern mit, sind es Vor- und Nachname und nicht zwei verschiedene Leute.
        val same = ByteArray(n)
        if (must.size > 1) for (p in t.names.indices) { val c = must.count { it.people[p] > 0 }; if (c > 1) for (r in t.rolesAt[p] until t.rolesAt[p + 1]) if (c > same[t.roles[r]]) same[t.roles[r]] = c.toByte() }
        // „neue filme“ und „krimi serien“ beschreiben etwas. Steht nur eines der Wörter zufällig in einem Titel, geht vor, was wirklich gemeint ist.
        val told = must.size > 1 && must.all { it.span > 0 && !it.not }
        val out = ArrayList<Ranked>()
        docs@ for (d in 0 until n) {
            if (d and 4095 == 0) alive()
            var low = Fit.EXACT; var sum = 0; var titles = 0; var whole = true; var within = false
            if (told) for (k in must) if (k.titles[d] > 0) titles++
            val chance = told && titles in 1 until must.size; titles = 0
            for (k in must) { var f = k.fits[d].toInt(); if (f == 0) continue@docs; if (chance) f = if (k.meant[d] > 0) k.meant[d].toInt() else minOf(f, Fit.INSIDE - 1); if (f == Fit.INSIDE) within = true; if (f < low) low = f; sum += f; if (k.titles[d] > 0) titles++; if (!Fit.whole(f)) whole = false }
            // Was erst ab 18 ist, findet nur, wer den Titel tippt, nie wer stöbert.
            if (titles < must.size && index.adult(d)) continue
            val base = (low * 3 + sum * 2 / must.size) / 5 - if (except != null) 4 else 0
            val name = t.titles.whole(d, glued)
            var bonus = if (name == 2) 60 else if (name == 1) 25 else 0
            if (name > 0) whole = whole || name == 2
            if (same[d] > 1) bonus += 6 * same[d]
            for (k in tokens) if (!k.needed && k.titles[d] == Fit.EXACT.toByte()) bonus += 2
            if (titles > 0) bonus += 5 * titles / t.titles.count(d).coerceAtLeast(1)
            // „rtl“ meint den Sender und nicht den Film, in dem es irgendwo vorkommt.
            if (d < index.channelCount && titles == must.size) bonus += 8
            out += Ranked(d, base, (base + bonus) * 10 + popular(index, d), whole, within)
        }
        return out
    }

    private fun found(strict: List<Ranked>, typos: List<Ranked>, meant: String?): Found {
        val l = strict + typos
        // Rang und Stelle in einer Zahl: So lassen sich Zehntausende ohne Umweg sortieren.
        val order = LongArray(l.size) { (l[it].score.toLong() shl 32) or (Int.MAX_VALUE - l[it].doc).toLong() }.also { it.sort() }
        val ids = IntArray(l.size); val scores = IntArray(l.size)
        for (i in order.indices) { val o = order[order.size - 1 - i]; ids[i] = Int.MAX_VALUE - (o and 0xffffffffL).toInt(); scores[i] = (o shr 32).toInt() }
        return Found(index, query, ids, scores, meant, typos.mapTo(HashSet()) { it.doc })
    }

    /** Wie es richtig geschrieben wäre, mit Umlauten, aus dem besten Treffer genommen. */
    private fun meant(d: Int): String? {
        var lost = false; var far = 0
        val said = tokens.map { k ->
            if (!k.needed) return@map k.text
            var best = Words.NO; var word = k.text; var sure = false
            fun look(text: String) = Words.each(text) { w, from, to ->
                val c = if (w == k.text || w in k.others) 0 else if (k.open && w.startsWith(k.text)) 0 else Words.distance(k.text, w, 12, loose = true).let { x -> if (k.open) minOf(x, Words.distance(k.text, w, 12, start = true)) else x }
                if (c < best) { best = c; word = text.substring(from, to) }
            }
            look(index.name(d))
            for (r in t.castAt[d] until t.castAt[d + 1]) look(t.names[t.cast[r] shr 1])
            k.ideas.filter { (all, _) -> all.all { index.fits(d, it) } }.maxByOrNull { it.second }?.let { (all, f) -> if (Fit.IDEA - f < best * 8 || best > 4) { word = all.joinToString(" ") { it.label }; sure = true } }
            far = maxOf(far, if (sure) 0 else best)
            // Was zu keinem Wort wirklich passt, wird nicht herbeigeraten: Aus „gladiator 2“ würde sonst „Gladiator Gladiator“.
            if (sure || best <= Words.allowed(k.text.length) + 1 || Words.sound(k.text).let { it != 0 && it == Words.sound(Words.joined(word)) }) word else null.also { if (!k.text.all(Char::isDigit)) lost = true }
        }.filterNotNull().distinct()
        // Ein einziges Wort kann auch mehrere meinen: „fakju“ ist eher „Fack ju“ als „Fack“.
        beginning(index.name(d))?.let { (b, near) -> if (lost || said.isEmpty() || needed.size == 1 && near < far) return b.takeIf { Words.joined(it) != tokens.joinToString(" ") { k -> k.text } } }
        if (said.isEmpty()) return index.name(d)
        // Passen die Wörter einzeln nicht, war es der ganze Titel.
        val text = if (Words.of(said.joinToString(" ")).joinToString("") == glued) index.name(d) else said.joinToString(" ")
        return text.takeIf { Words.joined(it) != tokens.joinToString(" ") { k -> k.text } }
    }

    /** So viel vom Titel, wie getippt wurde, wenn die Wörter anders getrennt waren: „speiderman“ meint „Spider-Man“. */
    private fun beginning(name: String): Pair<String, Int>? {
        val b = StringBuilder(); var best = Words.allowed(glued.length) + 1; var upTo = 0
        Words.each(name) { w, _, to -> b.append(w); val d = Words.distance(glued, b.toString(), best - 1); if (d < best) { best = d; upTo = to } }
        return if (upTo == 0) null else name.substring(0, upTo) to best
    }

    companion object {
        /** Entscheidet nur bei sonst gleichem Rang. */
        fun popular(index: SearchIndex, d: Int): Int { val r = index.t.rating[d].toInt(); return (if (r == 0) 20 else (r - 40).coerceIn(0, 50)) + if (index.fresh(d)) 5 else 0 }
    }
}
