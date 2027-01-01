package app.meinplayer.core.search

import java.nio.ByteBuffer
import java.text.Normalizer
import java.time.LocalDate
import java.util.zip.CRC32
import kotlin.math.abs

/**
 * Genres vieler Filme zum Nachschlagen, für alles, wozu der Anbieter keines nennt. Eine beschädigte Datei weiss einfach nichts.
 * Was hier steht, dient nur der Suche und gehört nie an den Film selbst: Sonst entfiele bei Kindern die Prüfung vor dem Abspielen.
 *
 * Die Datei entsteht mit werkzeug/filmverzeichnis/bauen.py. Fassung 1: „MPGF“, Fassung, Stand, Anzahl Mischungen, Anzahl Einträge, Prüfsumme,
 * dann je Mischung eine Maske aus [BITS], dahinter Bit 25 „für Erwachsene“ (ältere Dateien haben es nicht), und je Eintrag acht Bytes, aufsteigend: 39 Bit Titel, 8 Bit Jahr seit 1880, 1 Bit „gibt es nur einmal“, 15 Bit Mischung.
 */
class GenreDirectory(bytes: ByteArray) {
    private val data = ByteBuffer.wrap(bytes)
    private val masks: IntArray
    private val first: Int
    /** So viele Titel stehen darin. */
    val size: Int

    init {
        val mixes = if (bytes.size > HEAD && data.getInt(0) == MAGIC && bytes[4].toInt() == VERSION) data.getInt(9) else -1; val n = if (mixes >= 0) data.getInt(13) else -1
        val whole = mixes in 0..0x7fff && n >= 0 && HEAD + 4L * mixes + 8L * n == bytes.size.toLong() && CRC32().run { update(bytes, 0, HEAD - 4); update(bytes, HEAD, bytes.size - HEAD); value.toInt() } == data.getInt(HEAD - 4)
        size = if (whole) n else 0; first = HEAD + 4 * maxOf(mixes, 0)
        masks = if (whole) IntArray(mixes) { i -> val m = data.getInt(HEAD + 4 * i); BITS.indices.fold(0) { x, b -> if (m and (1 shl b) != 0) x or BITS[b] else x } or if (m and (1 shl BITS.size) != 0) ADULTS else 0 } else IntArray(0)
    }

    /** @return die Bits aus [Genre], 0 = unbekannt */
    fun genres(name: String, year: Int?): Int = marked(name, year) and ADULTS.inv()
    /** Trickfilme für Erwachsene, Sexkomödien und Ähnliches: kein Erotikfilm, aber auch nichts für Kinder. */
    fun adults(name: String, year: Int?): Boolean = marked(name, year) and ADULTS != 0

    /** Genres und dazu das Zeichen [ADULTS] */
    internal fun marked(name: String, year: Int?): Int {
        if (size == 0) return 0
        var s = name.trim(); var y = year
        // Zuerst gilt der Titel, wie er dasteht: „1917“ und „Blade Runner 2049“ enden auf eine Zahl, die kein Jahr ist. Erst dann fällt hinten eines nach dem anderen weg.
        repeat(8) {
            find(s, y).let { if (it != 0) return it }
            val dated = inBrackets.find(s); val tag = if (dated == null) tags.find(s) else null; val bare = if (dated == null && tag == null) atEnd.find(s) else null
            val cut = dated ?: tag ?: bare ?: return 0
            if (tag == null) cut.groupValues[1].toInt().let { n -> if (bare != null && (n !in 1900..LocalDate.now().year + 1 || y != null && abs(y!! - n) > 1)) return 0; if (y == null) y = n }
            s = s.substring(0, cut.range.first).trimEnd(' ', '-', '–', '|', ',', ':', '·', '_')
            if (s.isEmpty()) return 0
        }
        return 0
    }

    private fun find(title: String, year: Int?): Int {
        val key = key(title); if (key.isEmpty()) return 0
        return look(key, year).takeIf { it != 0 } ?: key.replace("ae", "a").replace("oe", "o").replace("ue", "u").let { if (it == key) 0 else look(it, year) }
    }

    private fun look(key: String, year: Int?): Int {
        val h = hash(key); var lo = 0; var hi = size
        while (lo < hi) { val mid = (lo + hi) ushr 1; if (entry(mid) ushr 24 < h) lo = mid + 1 else hi = mid }
        var end = lo; while (end < size && entry(end) ushr 24 == h) end++
        if (lo == end) return 0
        // Ohne Jahr nur, was unverwechselbar ist: Kurze Titel heissen zu oft wie etwas anderes.
        if (year == null) return if (end - lo == 1 && key.length >= 8 && entry(lo) and ONLY != 0L) mask(lo) else 0
        (lo until end).firstOrNull { year(it) == year }?.let { return mask(it) }
        // Anbieter nennen manchmal das Jahr, in dem der Film hier ins Kino kam.
        return (lo until end).filter { abs(year(it) - year) == 1 }.singleOrNull()?.let(::mask) ?: 0
    }

    private fun entry(i: Int) = data.getLong(first + 8 * i)
    private fun year(i: Int) = FIRST + (entry(i) ushr 16 and 0xff).toInt()
    private fun mask(i: Int) = masks.getOrElse((entry(i) and 0x7fff).toInt()) { 0 }

    companion object {
        private const val MAGIC = 0x4d504746
        private const val VERSION = 1
        private const val HEAD = 21
        private const val FIRST = 1880
        private const val ONLY = 0x8000L
        /** Kein Genre, darum weit weg von deren Bits */
        internal const val ADULTS = 1 shl 30
        /** Die Reihenfolge gehört zum Dateiformat, nicht zu [Genre]: Dort darf sich etwas verschieben, hier nie. */
        private val BITS = "ACTION ADVENTURE ANIMATION ANIME BIOGRAPHY DOCU DRAMA FAMILY FANTASY HISTORY HEIMAT HORROR KIDS COMEDY WAR CRIME ROMANCE FAIRY MUSIC MYSTERY SCIFI SPORT THRILLER WESTERN CHRISTMAS"
            .split(' ').map { n -> Genre.entries.firstOrNull { it.name == n }?.bit ?: 0 }.toIntArray()

        private const val TAG = """(?:4k|8k|uhd|fhd|hd|sd|hq|hdr(?:10)?\+?|dv|dolby(?: vision| atmos)?|atmos|imax|3d|hevc|h\.? ?26[45]|x26[45]|avc|av1|(?:2160|1080|720|576|480)[pi]?|blu-?ray|bd-?rip|br-?rip|dvd-?rip|web(?:-?dl|-?rip)?|remux""" +
            """|de|ger|deu|german|deutsch|at|ch|en|eng|english|multi|dual|dl|ac3|vip|omu|ov|ut|sub|subbed|dubbed|uncut|unrated|remastered|extended(?: cut| edition| version)?|director['’]?s cut|kinofassung|langfassung)"""
        private val tags = Regex("""(?:[(\[{]\s*$TAG(?:[\s/,+|&.\-]+$TAG)*\s*[)\]}]|(?<=[\s|,._–\-])$TAG)\s*$""", RegexOption.IGNORE_CASE)
        private val inBrackets = Regex("""[(\[{]\s*((?:18|19|20)\d\d)\s*[)\]}]\s*$""")
        private val atEnd = Regex("""(?<=[\s|,–\-])((?:19|20)\d\d)$""")
        private val plain = Regex(" (?:und|and)(?= )")

        /** Klein, ohne Akzente, ß als ss, „und“ und „and“ wie „&“ weggelassen, dann nur Buchstaben und Ziffern. Zeichen für Zeichen wie in bauen.py, geprüft an schluessel.tsv. */
        internal fun key(title: String): String {
            val t = title.lowercase().replace("ß", "ss").let { if (it.all { c -> c < '\u0080' }) it else Normalizer.normalize(it, Normalizer.Form.NFD) }
            return plain.replace(t, " ").filter(Char::isLetterOrDigit)
        }

        /** FNV-1a mit 64 Bit, auf 39 gefaltet. */
        internal fun hash(key: String): Long {
            var h = -0x340d631b7bdddcdbL
            for (b in key.toByteArray()) h = (h xor (b.toLong() and 0xff)) * 0x100000001b3L
            return (h ushr 39 xor h) and (1L shl 39) - 1
        }
    }
}
