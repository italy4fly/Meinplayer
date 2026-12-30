package app.meinplayer.core.search

import java.text.Normalizer

/** Wie die Suche Wörter sieht: klein, ohne Akzente, an allem getrennt, was kein Buchstabe und keine Ziffer ist. */
internal object Words {
    /** @param at Anfang und Ende im ursprünglichen Text, damit ein Vorschlag wieder mit Umlauten dasteht */
    inline fun each(text: String, word: (folded: String, from: Int, to: Int) -> Unit) {
        val b = StringBuilder(24)
        var from = 0
        for (i in 0..text.length) {
            val c = if (i < text.length) text[i] else ' '
            // „Ocean’s“ ist ein Wort, „Spider-Man“ sind zwei.
            if (b.isNotEmpty() && (c == '\'' || c == '’' || c == '‘' || c == '´' || c == '`') || c in '\u0300'..'\u036f' || c == '\u00ad') continue
            val before = b.length
            fold(c, b)
            if (before == 0 && b.isNotEmpty()) from = i
            if (b.length == before && b.isNotEmpty()) { word(b.toString(), from, i); b.clear() }
        }
    }

    fun of(text: String): List<String> = ArrayList<String>(6).also { l -> each(text) { w, _, _ -> l += w } }
    fun joined(text: String): String = of(text).joinToString(" ")

    fun fold(c: Char, to: StringBuilder) {
        when (c) {
            in 'a'..'z', in '0'..'9' -> to.append(c)
            in 'A'..'Z' -> to.append(c + 32)
            'ä', 'Ä' -> to.append('a'); 'ö', 'Ö', 'ø', 'Ø' -> to.append('o'); 'ü', 'Ü' -> to.append('u'); 'ß', 'ẞ' -> to.append("ss")
            'æ', 'Æ' -> to.append("ae"); 'œ', 'Œ' -> to.append("oe"); 'ł', 'Ł' -> to.append('l'); 'đ', 'ð', 'Đ' -> to.append('d'); 'þ', 'Þ' -> to.append("th"); 'ı' -> to.append('i')
            else -> if (c > '\u007f' && c.isLetterOrDigit()) Normalizer.normalize(c.toString(), Normalizer.Form.NFD).forEach { if (it.isLetterOrDigit()) to.append(it.lowercaseChar()) }
        }
    }

    /** Wer keine Umlaute tippt, schreibt „ae“; mancher Anbieter auch. Beides soll zusammenfinden. */
    fun spelledOut(raw: String) = raw.replace("ä", "ae", true).replace("ö", "oe", true).replace("ü", "ue", true)
    fun pulledIn(word: String) = word.replace("ae", "a").replace("oe", "o").replace("ue", "u")

    private val numbers = listOf("1 i eins", "2 ii zwei", "3 iii drei", "4 iv vier", "5 v funf", "6 vi sechs", "7 vii sieben", "8 viii acht", "9 ix neun", "10 x zehn", "11 xi elf", "12 xii zwolf").map { it.split(' ') }
    /** „Rocky 2“ ist auch „Rocky II“ und „4 Blocks“ auch „Vier Blocks“. Einzelne Buchstaben bleiben, was sie sind. */
    fun sameNumber(word: String): List<String> = if (word.length == 1 && !word[0].isDigit()) emptyList() else numbers.firstOrNull { word in it }?.minus(word).orEmpty()

    private val glued = Regex("([a-z]{2,})(\\d{1,2})")
    /** „pro7“ heisst „ProSieben“ und „rtl2“ „RTLZWEI“. Ein einzelnes „i“ oder „v“ am Ende bleibt weg: Aus „sat1“ würde sonst „Satire“. */
    fun numbered(word: String): List<String> = glued.matchEntire(word)?.destructured?.let { (w, n) -> sameNumber(n).filter { it.length > 1 }.map { w + it } }.orEmpty()

    /** Welche Buchstaben vorkommen; leicht verwechselte teilen sich ein Bit. Damit fallen fast alle Wörter weg, bevor genau verglichen wird. */
    fun mask(word: String): Int { var m = 0; for (c in word) m = m or (1 shl bit(c)); return m }
    private fun bit(c: Char): Int = when (c) { in 'a'..'z' -> family(c) - 'a'; in '0'..'9' -> 26 + (c - '0') % 5; else -> 31 }
    /** h wird gern vergessen oder zu viel geschrieben. */
    const val SILENT = 1 shl ('h' - 'a')

    /** Laute, die man beim Schreiben verwechselt. */
    private val families = CharArray(26) { ('a' + it).let { c -> when (c) { 'q', 'c' -> 'k'; 't' -> 'd'; 'p' -> 'b'; 'v', 'w' -> 'f'; 'z' -> 's'; 'y', 'j' -> 'i'; else -> c } } }
    fun family(c: Char) = if (c in 'a'..'z') families[c - 'a'] else c
    private fun vowel(c: Char) = c == 'a' || c == 'e' || c == 'i' || c == 'o' || c == 'u' || c == 'y'

    const val NO = 99
    /** So viel darf an einem getippten Wort falsch sein: 2 Punkte sind ein falscher Buchstabe, 1 Punkt eine übliche Verwechslung. Kurze Wörter gleichen einander zu sehr. */
    fun allowed(length: Int) = when { length < 3 -> 0; length == 3 -> 1; length <= 5 -> 2; length <= 7 -> 3; length <= 10 -> 4; else -> 5 }

    /**
     * Wie weit zwei Wörter auseinander sind. Vertauschte und doppelte Buchstaben zählen halb, ebenso ein h und verwandte Laute.
     * @param start das getippte Wort darf auch nur der Anfang sein
     * @param loose Selbstlaute zählen kaum: für Wörter, die schon gleich klingen
     */
    fun distance(a: String, b: String, limit: Int, start: Boolean = false, loose: Boolean = false, room: IntArray = IntArray(ROOM * 3)): Int {
        val n = a.length; val m = b.length
        if (n >= ROOM || m >= ROOM || n == 0 || m == 0) return NO
        var past = 0; var last = ROOM; var row = ROOM * 2
        room[last] = 0
        for (j in 1..m) room[last + j] = room[last + j - 1] + loss(b, j - 1, loose)
        for (i in 1..n) {
            val x = a[i - 1]; val fx = family(x); val gone = loss(a, i - 1, loose)
            room[row] = room[last] + gone
            var best = room[row]
            for (j in 1..m) {
                val y = b[j - 1]
                var v = room[last + j - 1] + if (x == y) 0 else if (fx == family(y) || loose && vowel(x) && vowel(y)) 1 else 2
                v = minOf(v, room[last + j] + gone, room[row + j - 1] + loss(b, j - 1, loose))
                if (i > 1 && j > 1 && x == b[j - 2] && a[i - 2] == y && x != y) v = minOf(v, room[past + j - 2] + 1)
                room[row + j] = v
                if (v < best) best = v
            }
            if (best > limit) return NO
            val t = past; past = last; last = row; row = t
        }
        var d = room[last + m]
        if (start) for (j in (n - 1).coerceAtLeast(1)..m) d = minOf(d, room[last + j])
        // Am Wortanfang vertippt man sich selten; ohne diesen Punkt würde aus „Zwerg“ jeder „Berg“.
        if (family(a[0]) != family(b[0]) && !(m > 1 && n > 1 && a[0] == b[1] && a[1] == b[0])) d++
        return if (d > limit) NO else d
    }
    const val ROOM = 40
    private fun loss(s: String, i: Int, loose: Boolean): Int { val c = s[i]; return if (c == 'h' || i > 0 && family(s[i - 1]) == family(c) || loose && vowel(c)) 1 else 2 }

    /** Wie ein Wort klingt, nach der Kölner Phonetik: Sie ist fürs Deutsche gemacht. 0 = zu kurz, um etwas zu sagen. Englisches J wird gesprochen wie „dsch“. */
    fun sound(word: String): Int {
        if (word.length < 4 || word.length >= ROOM) return 0
        val w = (if (word.startsWith("dsch") || word.startsWith("tsch")) "j" + word.drop(4) else word).replace("ction", "kson").replace("tion", "son")
        var code = 1; var last = -1; var count = 0
        for (i in w.indices) {
            val c = w[i]; val next = w.getOrElse(i + 1) { ' ' }; val prev = if (i > 0) w[i - 1] else ' '
            val d = when (c) {
                'j' -> if (i == 0) 9 else 0
                'a', 'e', 'i', 'o', 'u', 'y' -> 0
                'h' -> continue
                'b' -> 1
                'p' -> if (next == 'h') 3 else 1
                'd', 't' -> if (next == 'c' || next == 's' || next == 'z') 8 else 2
                'f', 'v', 'w' -> 3
                'g', 'k', 'q' -> 4
                'c' -> if (prev == 's' || prev == 'z') 8 else if (next in "ahkoqux" || i == 0 && next in "lr") 4 else 8
                'x' -> { if (prev != 'c' && prev != 'k' && prev != 'q' && last != 4) { code = code * 31 + 4; count++ }; 8 }
                'l' -> 5
                'm', 'n' -> 6
                'r' -> 7
                's', 'z' -> 8
                in '0'..'9' -> return 0
                else -> continue
            }
            if (d != last && (d != 0 || i == 0)) { code = code * 31 + d + 1; if (d != 0) count++ }
            last = d
        }
        return if (count < 2) 0 else code
    }
}
