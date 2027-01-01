package app.meinplayer.core.search

/** Eine von Hand ausgedachte Reihe, gefüllt aus dem Katalog. @param note was sie verspricht, in einem Satz und nicht mehr, als bekannt ist */
class Shelf internal constructor(val id: String, val title: String, val note: String, val hits: List<Hit>)

/**
 * Themenreihen. Sie halten einen Tag lang still, zeigen keinen Titel zweimal und nichts, was schon gesehen wurde.
 * Passt zu wenig, fehlt die Reihe: Eine halbe Reihe sieht nach Panne aus.
 */
object Shelves {
    private const val LEAST = 6
    private const val POOL = 90

    /** @param kids auch im Kinderprofil; was darin steht, haben ohnehin die Eltern freigegeben */
    private class Theme(val id: String, val title: String, val note: String, val kids: Boolean = false, val season: (month: Int, day: Int) -> Boolean = { _, _ -> true }, val fits: SearchIndex.(Int) -> Boolean)

    private fun bits(vararg g: Genre) = g.fold(0) { m, x -> m or x.bit }
    private val dark = bits(Genre.HORROR, Genre.THRILLER, Genre.CRIME, Genre.WAR)
    private val soft = bits(Genre.FAMILY, Genre.FAIRY, Genre.KIDS)
    private fun SearchIndex.film(d: Int) = kind(d) == Kind.MOVIE
    private fun SearchIndex.has(d: Int, mask: Int) = t.genres[d] and mask != 0
    /** Mit dem Verzeichnis oder ohne: Es darf einen Film in eine Reihe bringen, aber aus keiner nehmen, in die ihn Kategorie oder Anbieter stellen. */
    private fun SearchIndex.fits(d: Int, any: Int, never: Int) = among(t.own[d], any, never) || among(t.genres[d], any, never)
    private fun among(genres: Int, any: Int, never: Int) = genres and any != 0 && genres and never == 0
    private fun SearchIndex.feels(d: Int, m: Mood) = t.moods[d].toInt() and m.bit != 0
    private fun SearchIndex.rated(d: Int, least: Int) = t.rating[d] >= least

    private val themes = listOf(
        Theme("neu-und-gut", "Neu und gut bewertet", "Kam vor Kurzem dazu", true) { fresh(it) && rated(it, 70) },
        Theme("kurzer-abend", "Für einen kurzen Abend", "Filme von höchstens rund anderthalb Stunden", true) { film(it) && t.minutes[it] in 45..SHORT && !rated0(it, 50) },
        // „Zeichentrick“ allein genügt nicht, wenn das Verzeichnis es düsterer weiss.
        Theme("familie", "Für die ganze Familie", "Familien-, Trick- und Märchenfilme", true) { film(it) && !grown(it) && (among(t.own[it], soft, dark) || among(t.genres[it], soft or Genre.ANIMATION.bit, dark)) },
        Theme("deutsche-klassiker", "Deutsche Klassiker", "Aus den Klassiker- und Heimatfilm-Regalen deines Anbieters") { film(it) && old(it) },
        Theme("sonntag", "Verregneter Sonntag", "Leichtes und Abenteuerliches, gut bewertet", true) { film(it) && rated(it, 65) && fits(it, bits(Genre.COMEDY, Genre.ADVENTURE, Genre.FANTASY, Genre.ROMANCE, Genre.FAMILY), dark) },
        Theme("wahr", "Wahre Geschichten", "Nach der Beschreibung oder als Biografie geführt") { feels(it, Mood.TRUE) },
        Theme("lachen", "Zum Lachen", "Komödien", true) { feels(it, Mood.FUNNY) },
        Theme("krimi", "Krimiabend", "Filme und Serien zum Miträtseln") { fits(it, Genre.CRIME.bit, Genre.COMEDY.bit) },
        Theme("nerven", "Nichts für schwache Nerven", "Horror und Thriller") { fits(it, bits(Genre.HORROR, Genre.THRILLER), bits(Genre.COMEDY, Genre.KIDS, Genre.FAMILY, Genre.ANIMATION)) },
        Theme("herz", "Fürs Herz", "Liebesgeschichten") { feels(it, Mood.ROMANTIC) },
        Theme("abenteuer", "Grosse Abenteuer", "Abenteuer und Fantasy", true) { fits(it, bits(Genre.ADVENTURE, Genre.FANTASY), Genre.HORROR.bit) },
        Theme("staunen", "Zum Staunen", "Dokumentationen", true) { fits(it, Genre.DOCU.bit, dark) },
        Theme("achtziger", "Zurück in die 80er", "Filme von 1980 bis 1989") { film(it) && t.year[it] in 1980..1989 },
        Theme("neunziger", "Zurück in die 90er", "Filme von 1990 bis 1999") { film(it) && t.year[it] in 1990..1999 },
        Theme("frueher", "Kino von früher", "Filme aus der Zeit vor 1970") { film(it) && t.year[it] in 1..1969 },
        Theme("bestbild", "In 4K", "Filme, die dein Anbieter in 4K führt", true) { film(it) && t.quality[it] > 4 },
        Theme("spitze", "Besonders gut bewertet", "Ab 8 von 10") { rated(it, 80) },
        Theme("weihnachten", "Weihnachtszeit", "Weihnachtsfilme", true, { m, d -> m == 12 || m == 11 && d >= 20 || m == 1 && d <= 6 }) { has(it, Genre.CHRISTMAS.bit) },
    )
    private fun SearchIndex.rated0(d: Int, below: Int) = t.rating[d] in 1 until below
    /** Woher ein Film stammt, sagt kein Anbieter. Verlässlich ist nur, wenn schon die Kategorie es verspricht. */
    private fun SearchIndex.old(d: Int) = Cues.CLASSIC in cues(d) && t.year[d].toInt().let { it == 0 || it <= 1995 }

    /**
     * @param hidden Schlüssel, die nicht mehr vorkommen sollen: gesehen, angefangen, abgelehnt
     * @param day Tage seit 1970 in der Zeitzone des Geräts
     * @param child im Kinderprofil fallen Reihen und Filme weg, die nichts für Kinder sind
     */
    fun of(index: SearchIndex, day: Long, hidden: Set<String> = emptySet(), child: Boolean = false, rows: Int = 8, each: Int = 20, alive: () -> Unit = {}): List<Shelf> {
        val date = java.time.LocalDate.ofEpochDay(day)
        val open = themes.filter { (!child || it.kids) && it.season(date.monthValue, date.dayOfMonth) }
        // Jeden Tag andere Reihen, aber was zur Jahreszeit gehört und was neu ist, bleibt vorn.
        val order = open.sortedBy { t -> if (t.id == "weihnachten") -2 else if (t.id == "neu-und-gut") -1 else mix(t.id.hashCode(), day) and 0xffff }
        val pools = order.associateWith { theme ->
            alive()
            val fits = (index.channelCount until index.size).filter { !index.adult(it) && !(child && index.grown(it)) && theme.fits(index, it) }
            fits.sortedWith(compareByDescending<Int> { Search.popular(index, it) }.thenBy { it }).asSequence().filter { index.hit(it).key !in hidden }.distinctBy(index::same).take(POOL)
                .sortedBy { mix(index.hit(it).key.hashCode(), day) }.toList()
        }.filterValues { it.size >= LEAST }
        // Wer wenig Auswahl hat, darf zuerst zugreifen. Sonst nähme „Zum Lachen“ den kleinen Reihen die Titel weg.
        val chosen = order.filter { it in pools }.take(rows + 3); val taken = HashSet<Any>(); val got = HashMap<Theme, List<Int>>()
        for (theme in chosen.sortedBy { pools.getValue(it).size }) {
            val mine = pools.getValue(theme).filter { index.same(it) !in taken }.take(each)
            if (mine.size >= LEAST) { got[theme] = mine; mine.forEach { taken += index.same(it) } }
        }
        return chosen.filter { it in got }.take(rows).map { Shelf(it.id, it.title, it.note, got.getValue(it).map { d -> index.hit(d) }) }
    }

    /** Verwürfelt gleichmässig; derselbe Titel liegt am selben Tag immer an derselben Stelle, auch wenn ein anderer verschwindet. */
    private fun mix(seed: Int, day: Long): Int {
        var h = seed xor day.toInt() * -0x61c88647
        h = (h xor (h ushr 16)) * -0x7a143595; h = (h xor (h ushr 13)) * -0x3d4d51cb
        return (h xor (h ushr 16)) and Int.MAX_VALUE
    }
}
