package app.meinplayer.core.search

/** Anbieter schreiben dasselbe Genre auf viele Arten. @param names gefaltet, das übliche Wort zuerst; zusammengesetzte wie „Kriegsfilm“ erkennt [of] selbst */
enum class Genre(val label: String, names: String) {
    ACTION("Action", "action,aktion"), ADVENTURE("Abenteuer", "abenteuer,adventure"), ANIMATION("Animation", "animation,animiert,zeichentrick,trickfilm,trick,cartoon,cartoons"),
    ANIME("Anime", "anime,manga"), BIOGRAPHY("Biografie", "biografie,biographie,biografisch,biography,biopic,filmbiografie,filmbiographie"),
    DOCU("Doku", "doku,dokus,dokumentation,dokumentationen,dokumentar,dokumentarisch,documentary,docu,reportage,reportagen"), DRAMA("Drama", "drama,dramen,melodram,tragodie"),
    FAMILY("Familie", "familie,familien,family"), FANTASY("Fantasy", "fantasy,fantasie"), HISTORY("Geschichte", "geschichte,historie,historien,historisch,history"),
    HEIMAT("Heimat", "heimat"), HORROR("Horror", "horror,grusel,slasher,splatter"), KIDS("Kinder", "kinder,kids,children"), COMEDY("Komödie", "komodie,komodien,comedy,lustspiel,parodie,satire,sitcom"),
    WAR("Krieg", "krieg,kriegs,war,antikriegs"), CRIME("Krimi", "krimi,krimis,kriminal,crime,polizei"), ROMANCE("Liebe", "liebe,liebes,romanze,romanzen,romance,romantik,schnulze"),
    FAIRY("Märchen", "marchen"), MUSIC("Musik", "musik,music,musical,musicals,konzert,konzerte"), MYSTERY("Mystery", "mystery"),
    SCIFI("Science-Fiction", "science fiction,sci fi,scifi,sf,zukunfts"), SPORT("Sport", "sport,sports,fussball"), THRILLER("Thriller", "thriller,psychothriller"),
    WESTERN("Western", "western,wildwest"), CHRISTMAS("Weihnachten", "weihnachten,weihnachts,christmas,xmas"), REALITY("Reality", "reality,realityshow"), SHOW("Show", "show,shows,unterhaltung,talk,talkshow");

    internal val names = names.split(',')
    val bit = 1 shl ordinal

    companion object {
        internal val byName: Map<String, Genre> = Genre.entries.flatMap { g -> g.names.map { it to g } }.toMap()
        private val ends = listOf("filme", "filmen", "film", "serien", "serie", "reihe")

        /** Ein einzelnes Wort: „Krimiserie“ und „Liebesfilme“ sind auch eines. */
        internal fun word(w: String): Genre? = byName[w] ?: ends.firstOrNull { w.length > it.length + 2 && w.endsWith(it) }?.let { byName[w.dropLast(it.length)] }

        /** Aus der Angabe des Anbieters oder dem Namen einer Kategorie. Was niemand kennt, bleibt weg. */
        internal fun of(text: String?): Int {
            if (text.isNullOrBlank()) return 0
            val words = Words.of(text); var found = 0
            // „Wahre Geschichten“ sind keine Historienfilme.
            for (i in words.indices) if (words[i] != "geschichten" && words[i] != "geschichte" || words.getOrNull(i - 1)?.startsWith("wahr") != true) (words.getOrNull(i + 1)?.let { byName[words[i] + " " + it] } ?: word(words[i]))?.let { found = found or it.bit }
            return found
        }

        internal fun list(mask: Int) = entries.filter { mask and it.bit != 0 }
    }
}

private fun mask(vararg g: Genre) = g.fold(0) { m, x -> m or x.bit }

/**
 * Stimmungen liefert kein Anbieter. Sie sind hier von Hand aus Genre und Beschreibung abgeleitet, nach Regeln, die sich nachlesen lassen:
 * Eines von [any] genügt, eines von [never] schliesst aus. Wörter der Beschreibung ([cues]) zählen erst ab [least] verschiedenen und nur bei einem Genre aus [with].
 * Im Zweifel hat ein Titel keine Stimmung. [reason] sagt, woran es lag.
 * @param words so nennt man sie beim Suchen, gefaltet und ohne Endung
 */
enum class Mood(val label: String, words: String, internal val any: Int, internal val never: Int, cues: String = "", internal val least: Int = 2, internal val with: Int = 0) {
    FUNNY("Zum Lachen", "lustig,witzig,komisch,lachen,zum lachen,heiter,humorvoll,humor,spassig,gute laune", mask(Genre.COMEDY), mask(Genre.HORROR, Genre.WAR)),
    TENSE("Spannend", "spannend,spannung,nervenkitzel,packend,fesselnd", mask(Genre.THRILLER, Genre.CRIME, Genre.MYSTERY), mask(Genre.COMEDY, Genre.KIDS, Genre.ANIMATION, Genre.FAMILY)),
    SCARY("Zum Gruseln", "gruselig,zum gruseln,gruseln,schaurig,unheimlich,gansehaut", mask(Genre.HORROR), mask(Genre.COMEDY, Genre.KIDS, Genre.FAMILY, Genre.ANIMATION), "geist,spuk,damon,verflucht,untote,zombie,vampir,besessen,exorzis", 2, mask(Genre.THRILLER, Genre.MYSTERY)),
    ROMANTIC("Fürs Herz", "romantisch,verliebt,furs herz,fur das herz,herzerwarmend", mask(Genre.ROMANCE), mask(Genre.HORROR, Genre.WAR, Genre.THRILLER, Genre.CRIME), "verlieb,liebesgeschichte,hochzeit,traummann,traumfrau,grosse liebe", 2, mask(Genre.COMEDY, Genre.DRAMA, Genre.HEIMAT)),
    TOUCHING("Zum Mitfühlen", "traurig,beruhrend,bewegend,ruhrend,emotional,weinen,zum weinen,heulen,ergreifend", 0, mask(Genre.COMEDY, Genre.HORROR, Genre.ACTION, Genre.KIDS), "abschied,trauer,sterben,stirbt,krebs,unheilbar,todkrank,verlust,schicksalsschlag,waise,beerdigung", 1, mask(Genre.DRAMA, Genre.ROMANCE)),
    COSY("Zum Entspannen", "entspannt,entspannend,entspannen,zum entspannen,gemutlich,leichte kost,wohlfuhl,abschalten,zum abschalten", mask(Genre.COMEDY, Genre.FAMILY, Genre.HEIMAT, Genre.ROMANCE, Genre.FAIRY), mask(Genre.HORROR, Genre.THRILLER, Genre.CRIME, Genre.WAR, Genre.ACTION, Genre.MYSTERY, Genre.DRAMA)),
    THOUGHTFUL("Zum Nachdenken", "nachdenklich,nachdenken,zum nachdenken,tiefgrundig,anspruchsvoll,klug", mask(Genre.BIOGRAPHY, Genre.HISTORY), mask(Genre.COMEDY, Genre.KIDS, Genre.ACTION, Genre.HORROR), "gesellschaft,moral,gewissen,schuld,identitat,freiheit,diktatur,uberwach,vorurteil,ungerechtigkeit", 2, mask(Genre.DRAMA, Genre.DOCU)),
    ADVENTUROUS("Voller Abenteuer", "abenteuerlich,episch,mitreissend", mask(Genre.ADVENTURE), mask(Genre.HORROR)),
    /** Keine Stimmung im engeren Sinn, aber so sucht man danach. */
    TRUE("Wahre Geschichten", "wahr,wahre geschichte,wahren geschichte,wahre geschichten,wahre begebenheit,wahre begebenheiten,wahren begebenheiten,echte geschichte,tatsachen", mask(Genre.BIOGRAPHY), 0, Cues.TRUE, 1, -1);

    internal val words = words.split(',')
    internal val cues = cues.split(',').filter { it.isNotEmpty() }.toSet()
    val bit = 1 shl ordinal
    /** Kein Genre verrät diese Stimmung, nur die Beschreibung. */
    val needsPlot get() = any == 0

    internal fun fits(genres: Int, found: Collection<String>): Boolean = genres and never == 0 && (genres and any != 0 || told(genres, found))
    private fun told(genres: Int, found: Collection<String>) = cues.isNotEmpty() && (with == -1 || genres and with != 0) && found.count { it in cues } >= least

    /** Ein Satz, der nicht mehr behauptet, als bekannt ist; null, wenn die Stimmung nicht passt. */
    fun reason(genres: Int, found: Collection<String>): String? = when {
        !fits(genres, found) -> null
        genres and any != 0 -> "Genre: ${Genre.list(genres and any).joinToString(" und ") { it.label }}"
        this == TRUE -> "Die Beschreibung spricht von einer wahren Geschichte"
        else -> "Danach klingt die Beschreibung"
    }

    companion object {
        internal fun of(genres: Int, found: Collection<String>): Int = entries.fold(0) { m, x -> if (x.fits(genres, found)) m or x.bit else m }
    }
}

/** Was in einer Beschreibung auf eine Stimmung hindeutet. Gemerkt werden nur diese Wörter: Tausende Beschreibungen wären zu viel für den Speicher. */
internal object Cues {
    const val TRUE = "=wahr"
    private val real = Regex("""\b(wahre[nr]?|realen?|tatsachliche[nr]?) (geschichten?|begebenheit(en)?|ereignis(se|sen)?|fall|fallen)\b|\bauf tatsachen\b""")
    private val not = Regex("""\b(keine|nicht) (eine |auf einer |auf )?(wahre[nr]?|reale[nr]?)\b""")
    private val stems by lazy { Mood.entries.flatMap { it.cues }.filter { it != TRUE } }
    private val single by lazy { stems.filter { ' ' !in it }.groupBy { it.take(3) } }

    /** Der Name einer Kategorie verspricht manchmal mehr als ein Genre. „Deutsche Filme“ zählt nicht: Das heisst oft nur, dass sie deutsch gesprochen sind. */
    const val CLASSIC = "=klassiker"
    private val classic = Regex("""\bdeutsche[rsn]? (film)?(klassiker|filmgeschichte|kinoklassiker)\b|\bdefa\b|\bufa\b|\bheimatfilme?\b""")
    fun shelf(name: String): List<String> = of(name) + if (classic.containsMatchIn(Words.joined(name))) listOf(CLASSIC) else emptyList()

    fun of(plot: String?): List<String> {
        if (plot.isNullOrBlank()) return emptyList()
        val words = Words.of(plot); val found = LinkedHashSet<String>(4)
        for (w in words) if (w.length > 4) single[w.take(3)]?.forEach { if (w.startsWith(it)) found += it }
        val all = words.joinToString(" ")
        for (s in stems) if (' ' in s && s in all) found += s
        if (("wahr" in all || "real" in all || "tatsach" in all) && real.containsMatchIn(all) && !not.containsMatchIn(all)) found += TRUE
        return found.toList()
    }
}
