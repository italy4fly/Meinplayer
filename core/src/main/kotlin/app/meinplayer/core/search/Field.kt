package app.meinplayer.core.search

/** Wächst mit, ohne jede Zahl einzeln zu verpacken. */
internal class Ints(size: Int = 1024) {
    var all = IntArray(size); var count = 0
    fun add(v: Int) { if (count == all.size) all = all.copyOf(count * 2); all[count++] = v }
    fun done(): IntArray = all.copyOf(count)
}

/** Wie gut ein getipptes Wort passt. Die Zahlen ordnen nur: ganz vor Anfang vor Gemeintem vor Mittendrin vor Vertippt. */
internal object Fit {
    const val EXACT = 100; const val SAME = 97; const val JOINED = 92
    /** plus bis zu 6, je mehr vom Wort schon dasteht */
    const val START = 80
    const val GLUED = 78; const val GLUED_START = 76; const val IDEA = 74; const val IDEA_CHANNEL = 64
    const val INSIDE = 55; const val IDEA_START = 50
    /** weniger 4 je Punkt */
    const val TYPO = 48; const val SOUND = 34
    /** Ab hier steht jedes Wort vollständig da. */
    fun whole(f: Int) = f >= JOINED - 5 || f == GLUED || f == IDEA || f == IDEA_CHANNEL
}

/**
 * Viele kurze Texte (Titel oder Namen) und ihre Wörter. Jedes Wort steht nur einmal da, sortiert: Wortanfänge liegen darum beieinander,
 * und um Tippfehler zu finden, müssen nur die verschiedenen Wörter durchgesehen werden und nicht alle Titel.
 */
internal class Field(val size: Int, alive: () -> Unit, text: (Int) -> String) {
    val words: Array<String>
    private val masks: IntArray
    private val sounds: IntArray
    /** Eintrag → seine Wörter */
    private val at = IntArray(size + 1); private val of: IntArray
    /** Wort → seine Einträge */
    private val hitsAt: IntArray; private val hits: IntArray
    /** Alle Texte ohne Leerzeichen hintereinander: findet „harrypotter“ und „schuhdesmanitu“. */
    private val glued: String; private val gluedAt = IntArray(size + 1)

    init {
        val ids = HashMap<String, Int>(size.coerceAtLeast(16)); val list = ArrayList<String>(size); val seq = Ints(size * 4 + 16)
        val all = StringBuilder(size * 18 + 16)
        for (i in 0 until size) {
            if (i and 1023 == 0) alive()
            at[i] = seq.count; gluedAt[i] = all.length
            Words.each(text(i)) { w, _, _ -> seq.add(ids.getOrPut(w) { list += w; list.size - 1 }); all.append(w) }
            all.append('\n')
        }
        at[size] = seq.count; gluedAt[size] = all.length
        glued = all.toString()
        alive()
        words = list.toTypedArray().also { it.sort() }
        val place = IntArray(words.size); for (i in words.indices) place[ids.getValue(words[i])] = i
        of = seq.done(); for (i in of.indices) of[i] = place[of[i]]
        hitsAt = IntArray(words.size + 1); for (w in of) hitsAt[w + 1]++
        for (i in words.indices) hitsAt[i + 1] += hitsAt[i]
        hits = IntArray(of.size); val fill = hitsAt.copyOf()
        for (e in 0 until size) for (k in at[e] until at[e + 1]) hits[fill[of[k]]++] = e
        alive()
        masks = IntArray(words.size) { Words.mask(words[it]) }
        sounds = IntArray(words.size) { Words.sound(words[it]) }
    }

    fun count(e: Int) = at[e + 1] - at[e]
    private fun mark(w: Int, fit: Int, out: ByteArray) { for (k in hitsAt[w] until hitsAt[w + 1]) { val e = hits[k]; if (out[e] < fit) out[e] = fit.toByte() } }
    private fun lower(word: String): Int { val i = words.binarySearch(word); return if (i >= 0) i else -i - 1 }

    private inline fun starting(word: String, each: (Int) -> Unit) { var i = lower(word); while (i < words.size && words[i].startsWith(word)) each(i++) }

    /** @param open daran wird noch getippt @param alone es ist das einzige Wort @param inside ab so vielen Buchstaben darf es auch mittendrin stehen */
    fun strict(word: String, others: List<String>, open: Boolean, alone: Boolean, inside: Int, out: ByteArray) {
        val digits = word.all(Char::isDigit)
        starting(word) { i ->
            val w = words[i]
            if (w.length == word.length) mark(i, Fit.EXACT, out)
            else if (if (open) word.length >= 2 else word.length >= 3 && !digits) mark(i, Fit.START + 6 * word.length / w.length, out)
            // Ein einzelner Buchstabe steckt überall. Er zählt nur ganz vorn.
            else if (open && alone && !digits) for (k in hitsAt[i] until hitsAt[i + 1]) { val e = hits[k]; if (of[at[e]] == i && out[e] < Fit.START) out[e] = Fit.START.toByte() }
        }
        for (o in others) starting(o) { i -> if (words[i].length == o.length) mark(i, Fit.SAME, out) else if (o.length >= 4 && open) mark(i, Fit.START - 2, out) }
        if (digits) return
        if (word.length >= inside) for (i in words.indices) { val w = words[i]; if (w.length > word.length) { val p = w.indexOf(word, 1); if (p > 0) mark(i, Fit.INSIDE + if (p + word.length == w.length) 3 else 0, out) } }
        if (word.length >= 4) together(word, open, out)
        // „kabel1“ steht als „kabel eins“ da.
        for (o in Words.numbered(word)) together(o, open, out)
    }

    fun exact(word: String, open: Boolean, fit: Int, out: ByteArray) = starting(word) { i -> if (words[i].length == word.length || open) mark(i, fit, out) }

    /** Zusammengeschrieben, was mehrere Wörter sind. Muss an einem Wortanfang beginnen, sonst fände „erbe“ auch „der Berg“. */
    fun together(text: String, open: Boolean, out: ByteArray) {
        var p = glued.indexOf(text)
        while (p >= 0) {
            var e = gluedAt.binarySearch(p); if (e < 0) e = -e - 2
            var start = gluedAt[e]; var k = at[e]
            while (start < p) start += words[of[k++]].length
            val end = p + text.length
            if (start == p) {
                var n = 0; while (start < end) { start += words[of[k++]].length; n++ }
                val fit = if (start == end) Fit.GLUED else if (open) Fit.GLUED_START else 0
                if (n > 1 && fit > out[e]) out[e] = fit.toByte()
            }
            p = glued.indexOf(text, p + 1)
        }
    }

    /** Mit Tippfehlern, oder weil es gleich klingt. */
    fun loose(word: String, open: Boolean, most: Int, out: ByteArray) {
        val limit = minOf(Words.allowed(word.length), most)
        if (limit == 0 || word.all(Char::isDigit)) return
        val mask = Words.mask(word); val sound = Words.sound(word); val room = IntArray(Words.ROOM * 3)
        for (i in words.indices) {
            val w = words[i]; val longer = w.length - word.length
            // Jeder Buchstabe, der nur im einen Wort vorkommt, kostet mindestens zwei Punkte. Das schliesst fast alles aus, ohne zu vergleichen.
            if (2 * Integer.bitCount(mask and masks[i].inv() and Words.SILENT.inv()) <= limit && longer >= -limit) {
                if (longer <= limit && 2 * Integer.bitCount(masks[i] and mask.inv() and Words.SILENT.inv()) <= limit) {
                    val d = Words.distance(word, w, limit, room = room)
                    if (d != Words.NO) { mark(i, Fit.TYPO - 4 * d, out); continue }
                }
                if (open && longer > 0 && word.length >= 5) {
                    val d = Words.distance(word, w, limit - 1, start = true, room = room)
                    if (d != Words.NO) { mark(i, Fit.TYPO - 5 - 4 * d, out); continue }
                }
            }
            if (most >= 5 && sound != 0 && sounds[i] == sound && Words.distance(word, w, word.length, loose = true, room = room) != Words.NO) mark(i, Fit.SOUND, out)
        }
    }

    /** Der Anfang des Texts ohne Leerzeichen, mit Tippfehlern, bis zu einem Wortende: für „speiderman“ und „har rypoter“. Der erste Buchstabe muss stimmen, sonst wäre viel zu vergleichen. */
    fun nearly(text: String, out: ByteArray) {
        val limit = Words.allowed(text.length) - 1
        if (text.length < 7 || text.length >= Words.ROOM) return
        val room = IntArray(Words.ROOM * 3); val mask = Words.mask(text)
        for (e in 0 until size) {
            val from = gluedAt[e]; if (glued[from] != text[0]) continue
            var end = from; var there = 0
            for (k in at[e] until at[e + 1]) {
                end += words[of[k]].length; there = there or masks[of[k]]
                if (end - from < text.length - limit) continue
                if (end - from > text.length + limit || 2 * Integer.bitCount(there and mask.inv() and Words.SILENT.inv()) > limit) break
                if (2 * Integer.bitCount(mask and there.inv() and Words.SILENT.inv()) > limit) continue
                val d = Words.distance(text, glued.substring(from, end), limit, room = room)
                if (d != Words.NO && Fit.TYPO - 4 * d > out[e]) out[e] = (Fit.TYPO - 4 * d).toByte()
            }
        }
    }

    /** @return 2 = der ganze Text, 1 = sein Anfang */
    fun whole(e: Int, text: String): Int = if (!glued.startsWith(text, gluedAt[e])) 0 else if (gluedAt[e] + text.length == gluedAt[e + 1] - 1) 2 else 1
}
