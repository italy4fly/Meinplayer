package app.meinplayer.core.search

import app.meinplayer.core.Category
import app.meinplayer.core.ContentType
import app.meinplayer.core.KidsPolicy
import app.meinplayer.core.Language
import app.meinplayer.core.LiveChannel
import app.meinplayer.core.LiveVariant
import app.meinplayer.core.Movie
import app.meinplayer.core.Quality
import app.meinplayer.core.Series

/** Ein kleiner Katalog mit bekannten Titeln, so uneinheitlich beschriftet wie bei echten Anbietern. Personen kommen nur aus den Demodaten oder sind erfunden. */
internal object Shop {
    const val NOW = 1_800_000_000L
    private const val DAY = 86_400L
    val movieShelves = listOf("20" to "Klassiker", "21" to "Drama", "22" to "Action & Abenteuer", "23" to "Kinderfilme", "24" to "Komödien", "25" to "Horror", "26" to "Neuheiten", "27" to "Heimatfilme", "28" to "Dokumentationen", "29" to "Erotik", "30" to "Krimi & Thriller", "31" to "Wahre Geschichten", "32" to "Science Fiction", "33" to "Weihnachtsfilme")
        .map { (id, n) -> Category(id, "DE | ${n.uppercase()}", n, Language.GERMAN, n == "Erotik") }
    val seriesShelves = listOf(Category("40", "DE | SERIEN", "Serien", Language.GERMAN), Category("41", "DE | KRIMISERIEN", "Krimiserien", Language.GERMAN))
    val liveShelves = listOf(Category("1", "DE | VOLLPROGRAMM", "Vollprogramm", Language.GERMAN), Category("2", "DE | SPORT", "Sport", Language.GERMAN), Category("3", "DE | DOKU", "Doku", Language.GERMAN))

    /** Titel|Jahr|Regal|Genre|Bewertung */
    private val films = """
        Der Schuh des Manitu|2001|24|Komödie, Western|7.1
        Das Boot|1981|21|Krieg, Drama|8.4
        Good Bye, Lenin!|2003|21|Tragikomödie, Drama|7.6
        Lola rennt|1998|20||7.6
        Das Leben der Anderen|2006|21|Drama, Thriller|8.4
        Im Westen nichts Neues|2022|21|Krieg, Drama|7.8
        Metropolis|1927|20|Science-Fiction|8.3
        Nosferatu|1922|25|Horror|7.9
        Victoria|2015|21|Drama, Krimi|7.6
        Toni Erdmann|2016|24|Drama, Komödie|7.3
        Systemsprenger|2019|21|Drama|7.8
        Der Untergang|2004|21|Krieg, Historie|8.2
        Der Räuber Hotzenplotz|2022|23|Familie|6.4
        Die Biene Maja|2014|23|Animation|5.8
        Das Sams|2001|23||6.1
        Krieg der Knöpfe|2011|23||6.5
        Harry Potter und der Stein der Weisen|2001|22|Fantasy, Abenteuer|7.7
        Harry Potter und die Kammer des Schreckens|2002|22|Fantasy, Abenteuer|7.5
        Harry Potter und der Gefangene von Askaban|2004|22|Fantasy, Abenteuer|7.9
        Der Herr der Ringe: Die Gefährten|2001|22|Fantasy, Abenteuer|8.8
        Der Herr der Ringe: Die zwei Türme|2002|22|Fantasy, Abenteuer|8.7
        Fluch der Karibik|2003|22|Abenteuer, Fantasy|8.0
        Spider-Man: No Way Home|2021|22|Action, Science-Fiction|8.2
        X-Men|2000|22|Action, Science-Fiction|7.4
        Stirb langsam|1988|22|Action, Thriller|8.2
        Stirb langsam 2|1990|22|Action, Thriller|7.1
        Rocky II|1979|22|Drama, Sport|7.3
        Rocky|1976|22|Drama, Sport|8.1
        Fack ju Göhte|2013|24|Komödie|7.0
        Fack ju Göhte 2|2015|24|Komödie|6.2
        Willkommen bei den Hartmanns|2016|24|Komödie|6.6
        Keinohrhasen|2007|24|Komödie, Liebesfilm|6.6
        Honig im Kopf|2014|24|Tragikomödie|6.8
        Zwei glorreiche Halunken|1966|20|Western|8.8
        Spiel mir das Lied vom Tod|1968|20|Western|8.5
        Winnetou|1963|20|Western, Abenteuer|6.7
        Der Schatz im Silbersee|1962|20|Western, Abenteuer|6.8
        Sissi|1955|27|Historie, Romanze|6.9
        Schwarzwaldmädel|1950|27||5.9
        Die Mädels vom Immenhof|1955|27||6.4
        Die Geierwally|1956|27|Drama|5.6
        Der Förster vom Silberwald|1954|27||6.0
        Das Wirtshaus im Spessart|1958|27|Komödie|6.9
        Heidi|2015|23|Familie, Drama|7.4
        Pünktchen und Anton|1999|23|Familie|6.6
        Emil und die Detektive|2001|23|Familie, Krimi|6.2
        Ronja Räubertochter|1984|23|Fantasy, Familie|7.5
        Die unendliche Geschichte|1984|23|Fantasy, Abenteuer|7.4
        Känguru-Chroniken|2020|24|Komödie|5.4
        Das weisse Band|2009|21|Drama, Mystery|7.8
        Die Straße der Hoffnung|1996|21|Drama|6.1
        Drei Haselnüsse für Aschenbrödel|1973|23|Märchen|7.9
        Der kleine Lord|1980|33|Familie, Drama|7.6
        Kevin – Allein zu Haus|1990|33|Komödie, Familie|7.7
        Tatsächlich... Liebe|2003|24|Komödie, Romanze|7.6
        Titanic|1997|21|Drama, Romanze|7.9
        Forrest Gump|1994|21|Drama, Romanze|8.8
        Schindlers Liste|1993|21|Biografie, Drama, Historie|9.0
        Pulp Fiction|1994|30|Krimi, Drama|8.9
        Das Schweigen der Lämmer|1991|30|Krimi, Thriller|8.6
        Sieben|1995|30|Krimi, Mystery|8.6
        Basic Instinct|1992|30|Krimi, Thriller|7.1
        Der Name der Rose|1986|30|Krimi, Mystery|7.7
        Die üblichen Verdächtigen|1995|30|Krimi, Mystery|8.5
        Knives Out|2019|30|Krimi, Komödie|7.9
        Tödliches Rätsel|1992|30|Krimi|6.5
        Halloween|1978|25|Horror|7.7
        Der Exorzist|1973|25|Horror|8.1
        Conjuring|2013|25|Horror, Mystery|7.5
        Scream|1996|25|Horror, Mystery|7.4
        Es|2017|25|Horror|7.3
        Shining|1980|25|Horror|8.4
        Jurassic Park|1993|32|Abenteuer, Science-Fiction|8.2
        Matrix|1999|32|Action, Science-Fiction|8.7
        Matrix Reloaded|2003|32|Action, Science-Fiction|7.2
        Blade Runner 2049|2017|32|Science-Fiction, Drama|8.0
        Alien|1979|32|Horror, Science-Fiction|8.5
        Interstellar|2014|32|Abenteuer, Drama, Science-Fiction|8.6
        Zurück in die Zukunft|1985|32|Abenteuer, Komödie, Science-Fiction|8.5
        Ein Hund namens Beethoven|1992|23|Familie, Komödie|5.7
        Unsere Erde|2007|28|Dokumentation|7.9
        Die Reise der Pinguine|2005|28|Dokumentation, Familie|7.5
        Unser Universum|2018|28||8.1
        Der Vogelmensch|2016|31||6.9
        Flucht über den Pass|2012|31||7.0
        Das Wunder von Bern|2003|21|Drama, Sport|6.9
        1917|2019|21|Krieg, Drama|8.2
        2012|2009|22|Action, Science-Fiction|5.8
        M|1931|20|Krimi, Thriller|8.3
        Oh Boy|2012|21|Drama, Komödie|7.4
        Barbie|2023|26|Komödie, Abenteuer|6.9
        Oppenheimer|2023|26|Biografie, Drama|8.3
        Dune: Part Two|2024|26|Science-Fiction, Abenteuer|8.5
        Der Dieb der Farben|2024|26|Komödie, Krimi|7.2
        Ocean's Eleven|2001|30|Krimi, Thriller|7.7
        Mission: Impossible|1996|22|Action, Thriller|7.2
        Bibi & Tina|2014|23|Familie, Musical|5.1
        Bernd das Brot rettet Weihnachten|2010|33||6.0
        Buddenbrooks|2008|21|Drama|5.9
        Die Welle|2008|21|Drama, Thriller|7.6
        Der Baader Meinhof Komplex|2008|21|Biografie, Drama|7.3
        Kindergarten Cop|1990|24|Action, Komödie|6.2
        Ziemlich beste Freunde|2011|24|Biografie, Komödie, Drama|8.5
        Heisse Nächte|2005|29||5.0
        Das Phantom der Oper|2004|21|Musical, Drama|7.2
        Der Pianist|2002|21|Biografie, Drama|8.5
        Tschick|2016|24|Komödie, Drama|7.0
        Dirty Dancing|1987|21|Drama, Romanze, Musik|7.0
    """.trimIndent().lines().map { it.split('|') }

    val movies: List<Movie> = films.mapIndexed { i, (name, year, shelf, genre, rating) ->
        val fresh = shelf == "26"
        Movie(i + 1, name, null, rating.toDouble(), year.toInt(), if (fresh) NOW - i % 20 * DAY else NOW - 400 * DAY - i * DAY, listOf(shelf), "mkv", shelf == "29", genre.ifEmpty { null }, if (fresh && i % 2 == 0 || name == "Matrix") Quality.UHD else null)
    }.sortedByDescending { it.added }
    private val shows = listOf("Dark" to "Drama, Mystery", "Babylon Berlin" to "Krimi, Drama", "Tatortreiniger" to "Komödie", "Stromberg" to "Komödie", "Der Pass" to "Krimi", "4 Blocks" to "Krimi, Drama", "Die Rosenheim-Cops" to "Krimi, Komödie", "Der Bergdoktor" to "Drama", "Löwenzahn" to "Kinder")
    val series: List<Series> = shows.mapIndexed { i, (n, g) -> Series(i + 1, n, null, 8.0 + i / 10.0, 2010 + i, NOW - 100 * DAY - i, listOf(if ("Krimi" in g) "41" else "40"), g, cast = if (n == "Stromberg") "Henrike Falkenrath, Piet Wackerstein" else null) }
    val channels = listOf("Das Erste", "ZDF", "RTL", "RTLZWEI", "Super RTL", "SAT.1", "ProSieben", "ServusTV", "3sat", "KiKA", "Sky Krimi", "Eurosport 1", "DMAX", "kabel eins")
        .mapIndexed { i, n -> LiveChannel(n.lowercase(), n, null, i + 1, listOf(if (n.startsWith("Euro")) "2" else if (n == "DMAX") "3" else "1"), listOf(LiveVariant(i, n, if (i < 3) Quality.UHD else Quality.HD))) }

    private val manitu = listOf("Michael Herbig", "Christian Tramitz", "Sky du Mont")
    private fun film(name: String) = movies.first { it.name == name }
    fun fact(name: String, cast: List<String> = emptyList(), director: List<String> = emptyList(), genre: String? = null, minutes: Int? = null, plot: String? = null) =
        film(name).let { Fact("movie:${it.id}", Fact.name(name), 1, genre, cast, director, minutes?.times(60), null, Cues.of(plot)) }
    val facts: Map<String, Fact> = listOf(
        fact("Der Schuh des Manitu", manitu, listOf("Michael Herbig"), minutes = 87),
        fact("Der Dieb der Farben", listOf("Jacqueline Brownstone", "Christian Tramitz"), minutes = 92),
        fact("Tödliches Rätsel", listOf("Klaas Hollerbeck", "Jaqueline Winterfeldt"), listOf("Clea Eastbrook")),
        fact("Lola rennt", listOf("Henrike Falkenrath"), genre = "Thriller", minutes = 81),
        fact("Oh Boy", minutes = 85), fact("Tschick", minutes = 93), fact("Das Boot", minutes = 149), fact("Heidi", minutes = 111), fact("Das Sams", minutes = 95), fact("Halloween", minutes = 91),
        fact("Das Wunder von Bern", plot = "Ein Junge und sein Vater, nach einer wahren Begebenheit."),
        fact("Systemsprenger", plot = "Ein Mädchen und der Abschied von seiner Mutter."),
    ).associateBy { it.id }

    fun categories(t: ContentType) = when (t) { ContentType.LIVE -> liveShelves; ContentType.MOVIE -> movieShelves; ContentType.SERIES -> seriesShelves }
    fun content(movies: List<Movie> = this.movies, facts: Map<String, Fact> = this.facts, kids: KidsPolicy? = null, channels: List<LiveChannel> = this.channels, series: List<Series> = this.series, now: Long = NOW) = Content(channels, movies, series, ::categories, facts, kids, now)
    val index by lazy { SearchIndex.of(content()) }
}
