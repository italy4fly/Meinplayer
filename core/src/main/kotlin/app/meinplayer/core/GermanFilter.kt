package app.meinplayer.core

/**
 * Entscheidet anhand der (sehr uneinheitlichen) Anbieter-Namen, ob etwas deutschsprachig ist.
 *
 * Wichtig ist die Reihenfolge: Eine klare Kennung am Anfang ("FR | …") schlägt alles Schwächere, denn
 * "FR | FILMS DE NOEL" enthält zwar "DE", ist aber französisch.
 */
object GermanFilter {

    private val germanCodes = setOf("DE", "GER", "DEU", "GERM", "AT", "AUT", "CH", "DACH")

    private val foreignCodes = setOf(
        "EN", "ENG", "UK", "GB", "US", "USA", "CA", "CAN", "AU", "NZ", "IE", "FR", "FRA", "IT", "ITA", "ES", "ESP",
        "PT", "POR", "BR", "BRA", "NL", "NLD", "BE", "BEL", "LU", "DK", "SE", "SWE", "NO", "NOR", "FI", "FIN", "IS", "PL",
        "POL", "CZ", "SK", "HU", "HUN", "RO", "ROM", "BG", "BUL", "GR", "GRE", "TR", "TUR", "AL", "ALB", "MK", "RS",
        "SRB", "HR", "CRO", "BA", "BIH", "SI", "SLO", "ME", "XK", "RU", "RUS", "UA", "UKR", "BY", "LT", "LV", "EE", "GE",
        "AM", "AZ", "KZ", "AR", "ARA", "ARAB", "IR", "PER", "IL", "ISR", "SA", "KSA", "AE", "UAE", "EG", "MA", "MAR", "DZ",
        "TN", "LY", "IQ", "SY", "LB", "JO", "KW", "QA", "OM", "YE", "KU", "KURD", "IN", "IND", "PK", "BD", "LK", "NP",
        "AF", "AFG", "AFR", "CN", "TW", "HK", "JP", "KR", "TH", "VN", "PH", "MY", "SG", "MX", "CO", "CL", "PE", "VE", "LAT",
        "LATAM", "SC", "SCAN", "EXYU", "EX-YU", "YU", "ZA", "NG", "GH", "SN", "SO", "ET", "MT", "CY", "SUR",
    )

    /** Kürzel, die auch normale Wörter sind – zählen nur mit Trennzeichen direkt dahinter. */
    private val ambiguousCodes =
        setOf("IT", "NO", "ES", "SO", "IN", "IS", "AL", "BE", "MY", "ME", "SI", "AM", "MA", "SA", "CO", "CA", "PE", "AT", "CH", "OM", "PER")

    private val strongGerman =
        Regex("""(?<!\p{L})(german|germany|deutsch|deutsche[rsnm]?|deutschland|deutschsprachig\w*|allemagne|alemania|germania|almanya|austria|österreich|oesterreich|schweiz|switzerland|swiss)(?!\p{L})""", RegexOption.IGNORE_CASE)

    private val weakGerman =
        Regex("""(?<!\p{L})(bundesliga|dfb|kinder|kinderfilme|spielfilme|dokus?|dokumentation(en)?|nachrichten|komödien?|abenteuer|krimis?|familie|familienfilme|liebesfilme|zeichentrick|weihnachten|weihnachtsfilme|heimatfilme?|kriegsfilme|kino|kinofilme?|serien|neuheiten|neueste|öffentlich|regionalsender|vollprogramm|hörspiele)(?!\p{L})""", RegexOption.IGNORE_CASE)

    private val foreignWords =
        Regex("""(?<!\p{L})(english|british|england|scotland|ireland|irish|american?|america|united kingdom|united states|canada|canadian|australian?|french|france|français|francais|italian?|italiano|italy|spanish|spain|españa|espana|español|espanol|castellano|latino|latin|portugal|portuguese|portugu[eê]s|brazil|brasil|dutch|netherlands?|nederlands?|holland|belgium|belgi[eë]|belgique|denmark|danish|dansk|sweden|swedish|svensk[at]?|norway|norwegian|norsk|finland|finnish|suomi|nordic|scandinavian?|poland|polish|polska|polskie|czech|slovak(ia)?|hungary|hungarian|magyar|romanian?|rom[âa]nia|bulgarian?|greek|greece|turkish|turkey|türkiye|turkiye|türkisch|türk|turk|albanian?|shqip|kosov[ao]|macedonian?|serbian?|srbija|croatian?|hrvatska|bosnian?|slovenian?|balkan|ex-?yu|yugoslavia|russian?|ukrain(e|ian)|georgian?|armenian?|arab(ic|ia|isch)?|persian|iran(ian)?|farsi|israel|hebrew|egypt|morocco|maroc|algerian?|tunisian?|iraq|syrian?|lebanon|kurd(ish|istan)?|indian?|hindi|punjabi|tamil|telugu|malayalam|bangla|bollywood|pakistan|urdu|afghan(istan)?|africa|african|somali|china|chinese|japan|japanese|korean?|thai(land)?|vietnam|philippines|pinoy|asian?|mexico|argentina|colombia|chile|peru)(?!\p{L})""", RegexOption.IGNORE_CASE)

    /** Bekannte deutschsprachige Sender – greift nur, wenn sonst jede Kennung fehlt. */
    private val germanBrands =
        Regex("""^(das erste|ard(?!\p{L})|zdf|3sat|kika(?!\p{L})|pro ?sieben|pro ?7|sat\.? ?1(?!\d)|kabel (eins|1)|vox(?!\p{L})|rtl ?(zwei|2|ii|nitro|up)(?!\p{L})|super ?rtl|n-?tv(?!\p{L})|welt(?!\p{L})|n24|tele ?5|sport ?1(?!\d)|phoenix(?!\p{L})|wdr|ndr|mdr|swr|rbb|hr[- ]fernsehen|br[- ]fernsehen|ard[- ]alpha|tagesschau ?24|orf ?(1|2|iii|3|sport)|servus ?tv|puls ?(4|24)|atv ?2?$|srf ?(1|zwei|2|info)|sixx|dmax|deluxe music|sky bundesliga|anixe|zee one|bibel ?tv|comedy central (de|vh))""", RegexOption.IGNORE_CASE)

    private val swissNotGerman = Regex("""(?<!\p{L})(rts|rsi|canal ?\+|la ?(1|2)|léman bleu|teleticino)(?!\p{L})""", RegexOption.IGNORE_CASE)

    private val adult = Regex("""(?<!\p{L})((xxx|adults?(?!\s+swim)|erwachsene|erotik\p{L}*|erotic\p{L}*|porn\p{L}*|sexfilme?|playboy|hustler|brazzers)(?!\p{L})|(fsk|ab)\s*-?\s*18(?!\s*frei)(?!\d)(?!\s*[:.]\s*\d)(?!\s*(uhr|h)(?!\p{L}))|18\s?\+|\+\s?18)""", RegexOption.IGNORE_CASE)

    private const val DELIMS = """[|:\-–—•★☆●◉┃│▎❘\]\)\}»>/\\_~]"""
    private val leadDelimited = Regex("""^([A-Za-z]{1,6}|[Ee][Xx][- ]?[Yy][Uu]|D-A-CH)\s*$DELIMS""")
    private val leadSpaced = Regex("""^([A-Z]{2,5})\s""")
    private val trailing = Regex("""[\s|:\-–—•\(\[\{/]([A-Z]{2,5})\s*[\)\]\}|]*\s*$""")
    private val inner = Regex("""[|\(\[\{:/•★\-]\s*([A-Z]{2,5})\s*[|\)\]\}:/•★\-]""")

    /** "VOD | DE ACTION": Kennung hinter einem neutralen Vorspann, danach nur ein Leerzeichen. */
    private val innerSpaced = Regex("""[|:\-–—•★/]\s*(DE|GER|DEU)\s""")
    private val liveLeadWord = Regex("""^(german|germany|deutsch|deutschland)\s*$DELIMS""", RegexOption.IGNORE_CASE)
    private val liveLeadSpaced = Regex("""^(DE|GER|DEU)\s""")
    /** Die Kürzel bedeuten sonst Brasilien und Kroatien. */
    private val publicRegional = Regex("""^(br|hr)\s*[\-|:]?\s*fernsehen""", RegexOption.IGNORE_CASE)

    fun isAdult(name: String) = adult.containsMatchIn(name)

    /** @param item true für einzelne Sender/Filme: Titel sind freier formuliert, daher strenger prüfen. */
    fun classify(rawName: String, item: Boolean = false, live: Boolean = false): Language {
        flagLanguage(rawName)?.let { return it }
        val name = Names.normalize(rawName).trimStart { !it.isLetterOrDigit() }
        if (name.isEmpty()) return Language.UNKNOWN
        if (publicRegional.containsMatchIn(name)) return Language.GERMAN
        if (item && live && (liveLeadWord.containsMatchIn(name) || liveLeadSpaced.containsMatchIn(name))) return Language.GERMAN

        val lead = leadDelimited.find(name)?.groupValues?.get(1)?.uppercase()?.replace(" ", "")
        // "Es: Kapitel 2" oder "It - …" sind Filmtitel, keine Länderkennung – Kennungen stehen in Großbuchstaben.
        val leadIsUpper = lead != null && name.startsWith(lead, ignoreCase = false)
        if (lead != null && (leadIsUpper || !item)) {
            if (lead in germanCodes || lead == "D-A-CH" || lead == "D" && leadIsUpper) return Language.GERMAN
            if (lead in foreignCodes) {
                return if (!item && strongGerman.containsMatchIn(name)) Language.GERMAN else Language.FOREIGN
            }
        }
        if (!item) {
            leadSpaced.find(name)?.groupValues?.get(1)?.let { code ->
                if (code in germanCodes && code !in ambiguousCodes) return Language.GERMAN
                if (code in foreignCodes && code !in ambiguousCodes && !strongGerman.containsMatchIn(name)) return Language.FOREIGN
            }
        }
        if (!item && (strongGerman.containsMatchIn(name) || innerSpaced.containsMatchIn(name))) return Language.GERMAN

        val codes = buildList {
            inner.findAll(name).forEach { add(it.groupValues[1]) }
            trailing.find(name)?.let { m ->
                val code = m.groupValues[1]
                val bracketed = m.value.trimEnd().last().let { it == ')' || it == ']' || it == '}' || it == '|' }
                if (bracketed || code !in ambiguousCodes) add(code)
            }
        }
        if (codes.any { it in germanCodes }) return Language.GERMAN
        if (codes.any { it in foreignCodes }) return Language.FOREIGN
        // "MTV DE HD": Die Qualität am Ende verdeckt die Kennung. Hier zählt nur ein deutscher Fund.
        if (item && live && trailing.find(Names.stripQuality(name))?.groupValues?.get(1).let { it == "DE" || it == "GER" }) return Language.GERMAN
        if (item) return Language.UNKNOWN

        if (foreignWords.containsMatchIn(name)) return Language.FOREIGN
        if (weakGerman.containsMatchIn(name)) return Language.GERMAN
        return Language.UNKNOWN
    }

    fun accepts(itemName: String, category: Category?, rule: CategoryRule, type: ContentType): Boolean {
        when (rule) {
            CategoryRule.SHOW -> return true
            CategoryRule.HIDE -> return false
            CategoryRule.AUTO -> Unit
        }
        val categoryLanguage = category?.language ?: Language.UNKNOWN
        // Bei Filmen und Serien ist die Kategorie verlässlich, Titel wie "IT: …" sind es nicht.
        if (type != ContentType.LIVE && categoryLanguage != Language.UNKNOWN) return categoryLanguage == Language.GERMAN

        val itemLanguage = classify(itemName, item = true, live = type == ContentType.LIVE)
        if (type == ContentType.LIVE && itemLanguage != Language.FOREIGN && swissNotGerman.containsMatchIn(Names.clean(itemName)) &&
            leadCode(itemName) == "CH"
        ) return false
        return when (itemLanguage) {
            Language.GERMAN -> true
            Language.FOREIGN -> false
            Language.UNKNOWN -> when (categoryLanguage) {
                Language.GERMAN -> true
                Language.FOREIGN -> false
                Language.UNKNOWN -> type == ContentType.LIVE && germanBrands.containsMatchIn(Names.clean(itemName))
            }
        }
    }

    private fun leadCode(rawName: String): String? =
        leadDelimited.find(Names.normalize(rawName).trimStart { !it.isLetterOrDigit() })?.groupValues?.get(1)?.uppercase()

    /** Österreichische und Schweizer Ausgaben eines Senders zeigen oft ein anderes Programm. */
    fun country(rawName: String): String {
        val flags = flagCodes(rawName)
        val code = flags.firstOrNull() ?: leadCode(rawName) ?: trailing.find(Names.stripQuality(Names.normalize(rawName)))?.groupValues?.get(1)
        return if (code == "AT" || code == "CH") code else "DE"
    }

    /** Flaggen-Emojis (🇩🇪) bestehen aus zwei "Regional Indicator"-Zeichen. */
    private fun flagCodes(name: String): List<String> {
        val letters = name.codePoints().toArray().filter { it in 0x1F1E6..0x1F1FF }.map { 'A' + (it - 0x1F1E6) }
        return letters.chunked(2).filter { it.size == 2 }.map { it.joinToString("") }
    }

    private fun flagLanguage(name: String): Language? {
        val codes = flagCodes(name).ifEmpty { return null }
        return if (codes.any { it == "DE" || it == "AT" || it == "CH" }) Language.GERMAN else Language.FOREIGN
    }
}
