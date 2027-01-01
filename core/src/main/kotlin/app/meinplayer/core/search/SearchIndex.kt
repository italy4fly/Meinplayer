package app.meinplayer.core.search

import app.meinplayer.core.Category
import app.meinplayer.core.ContentType
import app.meinplayer.core.KidsPolicy
import app.meinplayer.core.Language
import app.meinplayer.core.LiveChannel
import app.meinplayer.core.Movie
import app.meinplayer.core.Quality
import app.meinplayer.core.Series

/**
 * Woraus gesucht wird: was das Profil sehen darf, Neuestes zuerst.
 * @param facts was über einzelne Titel schon bekannt ist
 * @param kids im Kinderprofil: Ein erst später bekanntes Genre kann einen Film wieder ausschliessen
 * @param now Epochensekunden; danach richtet sich, was als neu gilt
 * @param directory Genres zum Nachschlagen, wo weder die Liste noch die Titelseite eines nennt
 */
class Content(
    val channels: List<LiveChannel>, val movies: List<Movie>, val series: List<Series>, val categories: (ContentType) -> List<Category>,
    val facts: Map<String, Fact> = emptyMap(), val kids: KidsPolicy? = null, val now: Long = 0, val directory: GenreDirectory? = null,
)

/** Ein Treffer; genau eines davon ist da. @param typo nur gefunden, weil ein Tippfehler angenommen wurde */
class Hit internal constructor(internal val doc: Int, val movie: Movie?, val series: Series?, val channel: LiveChannel?, val typo: Boolean = false) {
    val name: String get() = movie?.name ?: series?.name ?: channel!!.name
    val kind: Kind get() = if (movie != null) Kind.MOVIE else if (series != null) Kind.SERIES else Kind.CHANNEL
    val key: String get() = movie?.let { "movie:${it.id}" } ?: series?.let { "series:${it.id}" } ?: "live:${channel!!.key}"
}

/**
 * Das Verzeichnis hinter Suche, Vorschlägen, Filtern und Reihen. Unveränderlich: Wer darin sucht, stört niemanden.
 * Der Reihe nach stehen darin Sender, Filme, Serien; bei gleichem Rang gewinnt, was weiter vorn steht, also das Neuere.
 */
class SearchIndex private constructor(private val items: Array<Any>, internal val channelCount: Int, internal val movieCount: Int, private val facts: Map<Int, List<String>>, private val told: Told) {
    /** Je Titel eine Zelle: So passt der ganze Katalog in wenige hundert Kilobyte und ist in einem Zug durchgesehen. */
    internal class Told(val size: Int) {
        val year = ShortArray(size); val rating = ByteArray(size); val genres = IntArray(size); /** ohne das Verzeichnis */ val own = IntArray(size); val moods = ShortArray(size)
        /** 0 = unbekannt, sonst Rang + 1 */
        val quality = ByteArray(size); val minutes = ShortArray(size); val added = LongArray(size)
        /** 0 = unbekannt, 1 = deutsch, 2 = andere Sprache */
        val language = ByteArray(size)
        val flags = ByteArray(size)
        lateinit var titles: Field; lateinit var people: Field; lateinit var names: Array<String>
        /** Titel → Person * 2, plus 1 für die Regie; Person → Titel */
        lateinit var castAt: IntArray; lateinit var cast: IntArray; lateinit var rolesAt: IntArray; lateinit var roles: IntArray
        var newest = Long.MAX_VALUE
    }

    val size get() = told.size
    internal val t get() = told
    /** So viele Personen lassen sich finden. */
    val people get() = told.names.size
    /** So viele Titel haben mindestens eine bekannte Person. */
    val withPeople: Int by lazy { (0 until size).count { told.castAt[it + 1] > told.castAt[it] } }

    internal fun kind(d: Int) = if (d < channelCount) Kind.CHANNEL else if (d < channelCount + movieCount) Kind.MOVIE else Kind.SERIES
    internal fun name(d: Int): String = when (val i = items[d]) { is Movie -> i.name; is Series -> i.name; else -> (i as LiveChannel).name }
    internal fun hit(d: Int, typo: Boolean = false) = items[d].let { Hit(d, it as? Movie, it as? Series, it as? LiveChannel, typo) }
    internal fun adult(d: Int) = told.flags[d].toInt() and ADULT != 0
    /** Nichts, was man Kindern oder der ganzen Familie empfiehlt */
    internal fun grown(d: Int) = told.flags[d].toInt() and GROWN != 0
    internal fun fresh(d: Int) = told.added[d] >= told.newest
    internal fun cues(d: Int) = facts[d].orEmpty()
    internal fun id(d: Int): Int = when (val i = items[d]) { is Movie -> i.id; is Series -> i.id; else -> -1 }

    internal fun fits(d: Int, idea: Idea): Boolean = when (idea) {
        is Idea.Of -> told.genres[d] and idea.genre.bit != 0
        is Idea.Feels -> told.moods[d].toInt() and idea.mood.bit != 0
        is Idea.Years -> told.year[d].toInt().let { y -> y != 0 && idea.ranges.any { y in it } }
        is Idea.Only -> kind(d) == idea.kind
        is Idea.AtLeast -> told.quality[d] > idea.quality.rank
        is Idea.Short -> told.minutes[d] in 1..idea.minutes
        Idea.New -> fresh(d)
        Idea.Good -> told.rating[d] >= 70
    }

    fun search(query: String, alive: () -> Unit = {}): Found = Search(this, query, alive).run()
    /** Alles zum Blättern mit Filtern. Was erst ab 18 ist, kommt hier nie vor. */
    val everything: Found by lazy { Found(this, "", IntArray(size - (0 until size).count(::adult)).also { a -> var n = 0; for (d in 0 until size) if (!adult(d)) a[n++] = d }, null, null) }

    /** Eine ganze Liste zum Eingrenzen, auf Wunsch nur eine Kategorie daraus. Anders als beim Stöbern gehört alles dazu: Wer in dieser Liste blättert, sieht es dort ohnehin. */
    fun all(kind: Kind, category: String? = null): Found {
        val out = Ints()
        for (d in 0 until size) if (kind(d) == kind && (category == null || when (val i = items[d]) { is Movie -> category in i.categoryIds; is Series -> category in i.categoryIds; else -> category in (i as LiveChannel).categoryIds })) out.add(d)
        return Found(this, "", out.done(), null, null)
    }

    /** Worin genau diese Person vorkommt, soweit bekannt. Anders als bei der Suche zählt nur der ganze Name. */
    fun with(person: String): Found {
        val name = Words.joined(person); val p = told.names.indices.firstOrNull { Words.joined(told.names[it]) == name }
        return Found(this, "", if (p == null) IntArray(0) else told.roles.copyOfRange(told.rolesAt[p], told.rolesAt[p + 1]), null, null)
    }

    /** Warum dieser Titel zu dieser Stimmung gehört; null, wenn er es nicht tut. */
    fun reason(hit: Hit, mood: Mood): String? = if (told.moods[hit.doc].toInt() and mood.bit == 0) null else mood.reason(told.own[hit.doc], cues(hit.doc)) ?: mood.reason(told.genres[hit.doc], cues(hit.doc))
    fun genres(hit: Hit): List<Genre> = Genre.list(told.genres[hit.doc])
    fun moods(hit: Hit): List<Mood> = Mood.entries.filter { told.moods[hit.doc].toInt() and it.bit != 0 }
    /** Wer mitspielt, soweit bekannt; Regie zuletzt. */
    fun people(hit: Hit): List<String> = (told.castAt[hit.doc] until told.castAt[hit.doc + 1]).map { told.cast[it] }.sortedBy { it and 1 }.map { told.names[it shr 1] }

    companion object {
        internal const val ADULT = 1
        internal const val GROWN = 2
        private const val DAY = 86_400L

        /** Rechnet eine Weile; nie auf dem Hauptfaden. @param alive wirft, sobald es niemand mehr braucht */
        fun of(c: Content, alive: () -> Unit = {}): SearchIndex {
            val movies = c.movies.filterFacts(c) { m, f -> c.kids!!.allows(m.copy(genre = f)) }
            val series = c.series.filterFacts(c) { s, f -> c.kids!!.allows(s.copy(genre = f)) }
            val items = arrayOfNulls<Any>(c.channels.size + movies.size + series.size)
            var n = 0; c.channels.forEach { items[n++] = it }; movies.forEach { items[n++] = it }; series.forEach { items[n++] = it }
            val t = Told(n); val cues = HashMap<Int, List<String>>()
            val names = ArrayList<String>(); val known = HashMap<String, Int>(); val cast = Ints(); val castAt = IntArray(n + 1)

            class Shelf(cat: Category) { val genres = Genre.of(cat.name); val cues = Cues.shelf(cat.name); val language = when (cat.language) { Language.GERMAN -> 1; Language.FOREIGN -> 2; else -> 0 } }
            val shelves = ContentType.entries.associateWith { type -> c.categories(type).associate { it.id to Shelf(it) } }
            val parsed = HashMap<String, Int>()
            fun genre(text: String?) = if (text == null) 0 else parsed.getOrPut(text) { Genre.of(text) }

            for (d in 0 until n) {
                if (d and 511 == 0) alive()
                castAt[d] = cast.count
                val i = items[d]
                val type = when (i) { is Movie -> ContentType.MOVIE; is Series -> ContentType.SERIES; else -> ContentType.LIVE }
                val ids = when (i) { is Movie -> i.categoryIds; is Series -> i.categoryIds; else -> (i as LiveChannel).categoryIds }
                val shelved = ids.mapNotNull { shelves.getValue(type)[it] }
                t.language[d] = (shelved.maxOfOrNull { it.language } ?: 0).toByte()
                var genres = shelved.fold(0) { m, s -> m or s.genres }
                if (i is LiveChannel) {
                    t.genres[d] = genres; t.quality[d] = ((i.variants.maxOfOrNull { it.quality.rank } ?: -1) + 1).toByte(); if (i.adult) t.flags[d] = ADULT.toByte()
                    continue
                }
                val m = i as? Movie; val s = i as? Series
                val f = c.facts[if (m != null) "movie:${m.id}" else "series:${s!!.id}"]?.takeIf { it.name == Fact.name(m?.name ?: s!!.name) }
                val told = genre(m?.genre ?: s?.genre) or genre(f?.genre)
                val found = if (m != null && !m.adult) c.directory?.marked(m.name, m.year ?: f?.year) ?: 0 else 0
                val grown = found and GenreDirectory.ADULTS != 0 || c.kids != null && grim(found) && (genres or told) and SOFT == 0
                if (grown) t.flags[d] = GROWN.toByte()
                val own = genres or told; genres = own or if (told != 0) 0 else if (c.kids != null) forKids(found) else found and GenreDirectory.ADULTS.inv()
                val clues = ((f?.cues ?: Cues.of(s?.plot)) + shelved.flatMap { it.cues }).distinct()
                if (clues.isNotEmpty()) cues[d] = clues
                t.genres[d] = genres; t.own[d] = own
                // Das Verzeichnis darf eine Stimmung hinzufügen, aber keine nehmen: Was im Regal „Komödien“ steht, bleibt zum Lachen, auch wenn es darin spukt.
                t.moods[d] = if (grown && c.kids != null) 0 else (Mood.of(own, clues) or Mood.of(genres, clues)).toShort()
                t.year[d] = (m?.year ?: s?.year ?: f?.year ?: 0).toShort()
                // Eine glatte 10 oder 0 heisst meist nur, dass niemand abgestimmt hat.
                t.rating[d] = ((m?.rating ?: s?.rating)?.takeIf { it > 0 && it < 10 }?.let { Math.round(it * 10).toInt() } ?: 0).toByte()
                t.quality[d] = ((m?.quality?.rank ?: -1) + 1).toByte()
                t.minutes[d] = ((f?.secs ?: 0) / 60).coerceIn(0, 999).toShort()
                t.added[d] = m?.added ?: s!!.modified
                if ((m?.adult ?: s!!.adult)) { t.flags[d] = ADULT.toByte(); continue } // Wer darin mitspielt, wird nirgends vorgeschlagen.
                fun play(who: List<String>, role: Int) { for (p in who) {
                    val key = Words.joined(p); if (key.isEmpty()) continue
                    val id = known.getOrPut(key) { names += p; names.size - 1 }
                    if ((castAt[d] until cast.count).none { cast.all[it] shr 1 == id }) cast.add(id * 2 + role)
                } }
                play(f?.cast?.ifEmpty { null } ?: Fact.people(s?.cast), 0); play(f?.director.orEmpty(), 1)
            }
            castAt[n] = cast.count
            t.cast = cast.done(); t.castAt = castAt; t.names = names.toTypedArray()
            t.rolesAt = IntArray(names.size + 1); for (p in t.cast) t.rolesAt[(p shr 1) + 1]++
            for (p in names.indices) t.rolesAt[p + 1] += t.rolesAt[p]
            t.roles = IntArray(t.cast.size); val fill = t.rolesAt.copyOf()
            for (d in 0 until n) for (k in castAt[d] until castAt[d + 1]) t.roles[fill[t.cast[k] shr 1]++] = d
            alive()

            @Suppress("UNCHECKED_CAST") val index = SearchIndex(items as Array<Any>, c.channels.size, movies.size, cues, t)
            t.titles = Field(n, alive, index::name)
            t.people = Field(names.size, alive) { names[it] }
            // Neu ist, was in den letzten dreissig Tagen dazukam. Kam wenig dazu, gelten die letzten fünfzig: Wer „neu“ tippt, soll nicht vor einer leeren Seite stehen.
            val dates = t.added.filter { it in 1..c.now + DAY }.toLongArray().also { it.sort() }
            if (dates.isNotEmpty()) t.newest = minOf(c.now - 30 * DAY, dates[(dates.size - 50).coerceAtLeast(0)])
            // Steht beim halben Katalog dasselbe junge Datum, hat der Anbieter ihn nur neu eingelesen. Dann sagt es nichts.
            if (dates.size > 200 && dates.count { it >= t.newest } > dates.size / 2) t.newest = Long.MAX_VALUE
            return index
        }

        /**
         * Was Kinder von den Genres aus dem Verzeichnis sehen: nur, was sicher für sie ist, also Kinder-, Familien-, Märchen- und Trickfilme, und davon nichts Düsteres.
         * „Komödie“ allein genügt nicht: So heissen auch derbe Filme ab 16, und kein Verzeichnis kennt sie alle. Dann bleibt es für sie ein Film ohne Genre, wie jeder Krimi. Ein Trickfilm mit Ganoven ist trotzdem ein Trickfilm.
         * Horror, Thriller und Krieg gibt es auch gezeichnet für Erwachsene: Da genügt „Trickfilm“ nicht. Vorgeschlagen wird so einer nur, wenn Kategorie oder Anbieter ihn Kinder-, Familien- oder Märchenfilm nennen.
         * Ausblenden oder freigeben kann das Verzeichnis nichts, das entscheiden allein die Eltern.
         */
        private fun forKids(found: Int): Int = if (found and GenreDirectory.ADULTS != 0 || grim(found) || found and GENTLE == 0) 0 else found and DARK.inv()
        private fun grim(found: Int) = found and GRIM != 0 && found and SOFT == 0
        private val GRIM = Genre.HORROR.bit or Genre.THRILLER.bit or Genre.WAR.bit
        private val DARK = GRIM or Genre.CRIME.bit
        private val SOFT = Genre.KIDS.bit or Genre.FAMILY.bit or Genre.FAIRY.bit
        private val GENTLE = SOFT or Genre.ANIMATION.bit

        /** Nummern der Filme, zu denen weder Kategorie noch Liste noch Verzeichnis ein Genre wissen: Nur bei ihnen bringt es eines, den Anbieter zu fragen. */
        fun unknown(movies: List<Movie>, shelves: List<Category>, directory: GenreDirectory?): Set<Int> {
            val telling = shelves.filter { Genre.of(it.name) != 0 }.mapTo(HashSet()) { it.id }
            return movies.filter { m -> m.categoryIds.none(telling::contains) && Genre.of(m.genre) == 0 && (directory?.genres(m.name, m.year) ?: 0) == 0 }.mapTo(HashSet()) { it.id }
        }

        /** Kinder: Verrät erst die Titelseite, dass es ein Thriller ist, verschwindet er auch hier wieder. */
        private inline fun <T> List<T>.filterFacts(c: Content, allows: (T, String) -> Boolean): List<T> = if (c.kids == null || c.facts.isEmpty()) this else filter { i ->
            val (key, name) = if (i is Movie) "movie:${i.id}" to i.name else (i as Series).let { "series:${it.id}" to it.name }
            c.facts[key]?.takeIf { it.genre != null && it.name == Fact.name(name) }?.let { allows(i, it.genre!!) } ?: true
        }
    }
}
