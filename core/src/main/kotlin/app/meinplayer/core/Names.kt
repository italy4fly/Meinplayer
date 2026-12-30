package app.meinplayer.core

/** Räumt Anbieter-Namen auf: "|DE| RTL ᶠᴴᴰ" → "RTL" + Full HD. */
object Names {

    private val superscripts = mapOf(
        'ᴬ' to 'A', 'ᴮ' to 'B', 'ᶜ' to 'C', 'ᴰ' to 'D', 'ᴱ' to 'E', 'ᶠ' to 'F', 'ᴳ' to 'G', 'ᴴ' to 'H', 'ᴵ' to 'I', 'ᴶ' to 'J',
        'ᴷ' to 'K', 'ᴸ' to 'L', 'ᴹ' to 'M', 'ᴺ' to 'N', 'ᴼ' to 'O', 'ᴾ' to 'P', 'ᴿ' to 'R', 'ˢ' to 'S', 'ᵀ' to 'T', 'ᵁ' to 'U',
        'ⱽ' to 'V', 'ᵂ' to 'W', 'ᵛ' to 'V', 'ˣ' to 'X', 'ʸ' to 'Y', 'ᶻ' to 'Z', 'ʰ' to 'H', 'ᵈ' to 'D', 'ᵏ' to 'K', 'ᵘ' to 'U',
        'ᵖ' to 'P', 'ᵃ' to 'A', 'ʷ' to 'W', 'ʳ' to 'R', 'ᵉ' to 'E', '⁰' to '0', '¹' to '1', '²' to '2', '³' to '3', '⁴' to '4',
        '⁵' to '5', '⁶' to '6', '⁷' to '7', '⁸' to '8', '⁹' to '9', '⁺' to '+',
    )

    private const val L = """(?<![\p{L}\d])"""
    private const val R = """(?![\p{L}\d])"""
    private val uhd = Regex("""$L(uhd|4k|2160p?|3840p?|8k)$R""", RegexOption.IGNORE_CASE)
    private val fhd = Regex("""$L(fhd|full ?hd|1080[pi]?)$R""", RegexOption.IGNORE_CASE)
    private val hd = Regex("""$L(hd\+?|hq|720p?)$R""", RegexOption.IGNORE_CASE)
    private val sd = Regex("""$L(sd|576[pi]?|480p?)$R""", RegexOption.IGNORE_CASE)
    private val low = Regex("""$L(lq|low|mobile|360p?)$R""", RegexOption.IGNORE_CASE)
    private val hevc = Regex("""$L(hevc|h\.? ?265|x265)$R""", RegexOption.IGNORE_CASE)
    private val extras = Regex("""$L(raw|h\.? ?264|x264|avc|vip|backup|\d{2,3} ?fps|dolby|hdr(10)?\+?)$R""", RegexOption.IGNORE_CASE)

    private const val TAG = """(?:DE|GER|DEU|GERMAN|GERMANY|DEUTSCH|DEUTSCHLAND|AT|CH|DACH|D-A-CH|D|4K|UHD|FHD|HD|VOD|VIP)"""
    private val leadTag = Regex("""^[\s|\[\(\{•★☆●◉┃│▎❘]*$TAG\s*[|:\-–—•★☆●◉┃│▎❘\]\)\}»>/]+\s*""", RegexOption.IGNORE_CASE)
    private val leadTagUpperSpaced = Regex("""^(?:DE|GER)\s+(?=\S)""")
    private val trailTag = Regex("""\s*(?:[\(\[|]\s*(?:DE|GER|GERMAN|DEUTSCH|AT|CH|4K|UHD|HD|FHD|MULTI)\s*[\)\]|]?)\s*$""", RegexOption.IGNORE_CASE)
    private val year = Regex("""(?:[\(\[]\s*((?:19|20)\d{2})\s*[\)\]]|\s[-–|]\s*((?:19|20)\d{2}))\s*$""")
    private val decoration = Regex("""[★☆●◉◆◇■□▪▫►▶✦✪❖⭐|┃│▎❘]+""")
    private val flags = Regex("""[\x{1F1E6}-\x{1F1FF}]""")
    private val hyphenTitle = Regex("""^(?!D-A-CH)(D|AT|CH)-(?=\S)""", RegexOption.IGNORE_CASE)
    private val spaces = Regex("""\s+""")
    private val emptyBrackets = Regex("""\(\s*\)|\[\s*\]""")

    fun normalize(raw: String): String =
        if (raw.none { it in superscripts }) raw else buildString {
            raw.forEachIndexed { i, c ->
                val plain = superscripts[c]
                // "RTLᴴᴰ" braucht ein Leerzeichen, sonst entsteht "RTLHD".
                if (plain != null && i > 0 && raw[i - 1] !in superscripts && !raw[i - 1].isWhitespace()) append(' ')
                append(plain ?: c)
            }
        }

    data class Parsed(val name: String, val quality: Quality, val hevc: Boolean)

    fun parseChannel(raw: String): Parsed {
        val text = normalize(raw)
        val quality = when {
            uhd.containsMatchIn(text) -> Quality.UHD
            fhd.containsMatchIn(text) -> Quality.FHD
            hd.containsMatchIn(text) -> Quality.HD
            low.containsMatchIn(text) -> Quality.LOW
            else -> Quality.SD
        }
        return Parsed(clean(raw), quality, hevc.containsMatchIn(text))
    }

    /** Sendername ohne Länderkennung und Qualitätsangabe. */
    fun clean(raw: String): String {
        return tidy(stripQuality(stripTags(normalize(raw)))).ifEmpty { tidy(raw) }
    }

    /** Welche Qualität der Anbieter im Namen eines Films nennt; null, wenn keine. */
    fun quality(raw: String): Quality? = normalize(raw).let { t -> when { uhd in t -> Quality.UHD; fhd in t -> Quality.FHD; hd in t -> Quality.HD; sd in t -> Quality.SD; else -> null } }
    private operator fun CharSequence.contains(r: Regex) = r.containsMatchIn(this)

    /** Derselbe Film in 4K heisst bei manchen Anbietern „Titel 4K“. Zum Vergleichen zählt nur der Titel. */
    fun film(name: String): String = key(listOf(uhd, fhd, hd, sd).fold(name) { s, r -> r.replace(s, " ") }.ifBlank { name })

    internal fun stripQuality(text: String): String =
        listOf(uhd, fhd, hd, sd, low, hevc, extras).fold(text) { s, r -> r.replace(s, " ") }.trim()

    /** Film-/Serientitel: Kennungen und Jahreszahl entfernen, sonst nichts anfassen. */
    fun cleanTitle(raw: String): Pair<String, Int?> {
        val text = normalize(raw)
        // "D-Tox" und "D-Day" sind Titel, keine Kennung.
        var s = trailTag.replace(if (hyphenTitle.containsMatchIn(text)) text else stripTags(text), "").trim()
        val y = year.find(s)
        val value = y?.let { it.groupValues[1].ifEmpty { it.groupValues[2] }.toInt() }
        if (y != null && y.range.first > 0) s = s.removeRange(y.range)
        s = trailTag.replace(s, "")
        return tidy(s).ifEmpty { tidy(raw) } to value
    }

    fun cleanCategory(raw: String): String {
        val s = trailTag.replace(stripTags(normalize(raw)), "")
        val cleaned = tidy(s).ifEmpty { tidy(raw) }
        // Nur reine GROSSSCHRIFT entschärfen; kurze Kürzel (ARD, UFC) bleiben.
        return if (cleaned.any { it.isLowerCase() }) cleaned
        else cleaned.split(' ').joinToString(" ") { w -> if (w.length <= 3) w else w.lowercase().replaceFirstChar { it.uppercase() } }
    }

    /** Trennzeilen wie "##### GERMANY #####" sind keine Sender. */
    fun isSeparator(raw: String): Boolean {
        val t = raw.trim()
        if (t.none { it.isLetterOrDigit() }) return true
        return Regex("""^([#=*\-_▬━═■►◄~•])\1{1,}.*([#=*\-_▬━═■►◄~•])\2{1,}$""").matches(t)
    }

    fun key(name: String): String = buildString {
        name.lowercase().forEach { if (it.isLetterOrDigit() || it == '+') append(it) }
    }

    /** Für die Suche: klein, ohne Umlaute/Akzente, damit "Uber" auch "Über" findet. */
    fun searchable(text: String): String = java.text.Normalizer.normalize(text.lowercase().replace("ß", "ss"), java.text.Normalizer.Form.NFD)
        .filter { it.isLetterOrDigit() || it == ' ' || it == '+' }

    private fun stripTags(text: String): String {
        var s = flags.replace(text, "").trim()
        repeat(3) { s = leadTag.replace(s, "") }
        return leadTagUpperSpaced.replace(s, "")
    }

    private fun tidy(s: String) = emptyBrackets.replace(decoration.replace(flags.replace(s, ""), " "), " ")
        .replace(spaces, " ").trim().trim('-', '–', ':', '|', '/', '_', ',').trim()
}
