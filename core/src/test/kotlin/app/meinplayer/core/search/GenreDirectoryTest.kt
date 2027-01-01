package app.meinplayer.core.search

import app.meinplayer.core.Catalog
import app.meinplayer.core.Category
import app.meinplayer.core.Grant
import app.meinplayer.core.KidsAccess
import app.meinplayer.core.KidsPolicy
import app.meinplayer.core.Language
import app.meinplayer.core.Movie
import app.meinplayer.core.Names
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.ByteBuffer
import java.util.zip.CRC32

class GenreDirectoryTest {
    private val order = "ACTION ADVENTURE ANIMATION ANIME BIOGRAPHY DOCU DRAMA FAMILY FANTASY HISTORY HEIMAT HORROR KIDS COMEDY WAR CRIME ROMANCE FAIRY MUSIC MYSTERY SCIFI SPORT THRILLER WESTERN CHRISTMAS".split(' ')
    /** Schreibt die Datei so, wie es bauen.py tut. Titel|Jahr|Genres, mit * = diesen Titel gibt es nur einmal */
    private fun file(vararg rows: String): ByteArray {
        val all = rows.map { it.split('|') }; val mixes = all.map { it[2].removeSuffix("*") }.distinct()
        val entries = all.map { (t, y, g) -> (GenreDirectory.hash(GenreDirectory.key(t)) shl 24) or (y.toLong() - 1880 shl 16) or (if (g.endsWith("*")) 0x8000L else 0) or mixes.indexOf(g.removeSuffix("*")).toLong() }.sorted()
        val b = ByteBuffer.allocate(21 + 4 * mixes.size + 8 * entries.size).put("MPGF".toByteArray()).put(1).putInt(20260928).putInt(mixes.size).putInt(entries.size).putInt(0)
        mixes.forEach { m -> b.putInt(m.split(',').fold(0) { x, g -> x or (1 shl order.indexOf(g)) }) }; entries.forEach(b::putLong)
        val a = b.array(); return a.also { b.putInt(17, CRC32().run { update(a, 0, 17); update(a, 21, a.size - 21); value.toInt() }) }
    }
    private fun GenreDirectory.of(name: String, year: Int? = null) = Genre.list(genres(name, year)).joinToString(",") { it.name }
    private val bytes = file(
        "Titel der Reise|2019|DRAMA*", "1917|2019|WAR,DRAMA*", "2012|2009|ACTION,SCIFI*", "Blade Runner 2049|2017|SCIFI*", "Blade Runner|1982|SCIFI,CRIME*", "Bibi & Tina|2014|KIDS,FAMILY*",
        "Der Räuber Hotzenplotz|1974|KIDS", "Der Räuber Hotzenplotz|2006|FAMILY", "Der Räuber Hotzenplotz|2022|COMEDY", "Heimkehr|1999|DRAMA", "Heimkehr|2001|CRIME", "Fack ju Göhte|2013|COMEDY*", "Kurz|2010|COMEDY*", "Made in German|2004|DOCU*", "Wonder Woman 1984|2020|ACTION*",
    )
    private val d = GenreDirectory(bytes)

    @Test fun `gleiche Prüfzahlen wie beim Bauen`() {
        val rows = File("../werkzeug/filmverzeichnis/schluessel.tsv").readLines().filter { !it.startsWith('#') }.map { it.split('\t') }; assertTrue(rows.size >= 20)
        for ((title, key, hash) in rows) { assertEquals(title, key, GenreDirectory.key(title)); assertEquals(title, hash, "%010x".format(GenreDirectory.hash(key))) }
    }

    @Test fun `eine beschädigte Datei weiss nichts und stört nicht`() {
        assertEquals("DRAMA", d.of("Titel der Reise", 2019)); assertEquals(15, d.size)
        fun silent(what: String, b: ByteArray) = GenreDirectory(b).let { assertEquals(what, 0, it.size); assertEquals(what, 0, it.genres("Titel der Reise", 2019)) }
        silent("leer", ByteArray(0)); silent("nur der Kopf", bytes.copyOf(21)); silent("abgeschnitten", bytes.copyOf(bytes.size - 3)); silent("zu lang", bytes + 0); silent("etwas ganz anderes", ByteArray(500) { 7 })
        for (at in listOf(0, 4, 6, 9, 13, 17, 22, 60, bytes.size - 1)) silent("Stelle $at", bytes.copyOf().also { it[at] = (it[at] + 1).toByte() })
        silent("spätere Fassung", bytes.copyOf().also { it[4] = 2 }); silent("Anzahl unter null", bytes.copyOf().also { it[9] = -1; it[13] = -1 })
    }

    @Test fun `Zusätze der Anbieter stören nicht`() {
        for (raw in listOf("DE | Titel der Reise (2019) 4K", "DE | Titel der Reise (2019) [4K]", "Titel der Reise (2019) HEVC", "Titel der Reise 2019", "Titel der Reise - 2019", "Titel der Reise (2019) German DL 1080p BluRay x264", "DE ★ Titel der Reise (2019) [4K HDR]", "Titel der Reise [DE/EN] (2019)", "TITEL DER REISE UHD (2019) (DE)"))
            Names.cleanTitle(raw).let { (name, year) -> assertEquals("$raw → $name, $year", "DRAMA", d.of(name, year)) }
        assertEquals("Ein falsches Jahr im Namen ist trotzdem eines", "", d.of("Titel der Reise 2003")); assertEquals("", d.of("Titel der Reise 2003", 2019))
    }

    @Test fun `eine Zahl am Ende gehört zuerst zum Titel`() {
        assertEquals("DRAMA,WAR", d.of("1917", 2019)); assertEquals("DRAMA,WAR", d.of("1917 (2019) HD")); assertEquals("Vier Ziffern allein sind zu wenig", "", d.of("1917"))
        assertEquals("ACTION,SCIFI", d.of("2012 (2009)")); assertEquals("ACTION,SCIFI", d.of("2012", 2009))
        assertEquals("SCIFI", d.of("Blade Runner 2049")); assertEquals("SCIFI", d.of("Blade Runner 2049 (2017) 4K")); assertEquals("CRIME,SCIFI", d.of("Blade Runner 1982")); assertEquals("", d.of("Blade Runner 2050"))
        assertEquals("ACTION", d.of("Wonder Woman 1984", 2020)); assertEquals("Ein Titel, der auf eine Sprache endet", "DOCU", d.of("Made in German", 2004))
    }

    @Test fun `derselbe Titel zu verschiedenen Zeiten`() {
        assertEquals("KIDS", d.of("Der Räuber Hotzenplotz", 1974)); assertEquals("COMEDY", d.of("Der Räuber Hotzenplotz", 2022)); assertEquals("Ein Jahr daneben, und nur einer kommt in Frage", "FAMILY", d.of("Der Räuber Hotzenplotz", 2007))
        assertEquals("Zwei Jahre daneben", "", d.of("Der Räuber Hotzenplotz", 2004)); assertEquals("Ohne Jahr lässt es sich nicht sagen", "", d.of("Der Räuber Hotzenplotz"))
        assertEquals("Zwei kommen in Frage", "", d.of("Heimkehr", 2000)); assertEquals("DRAMA", d.of("Heimkehr", 1999)); assertEquals("DRAMA", d.of("Heimkehr", 1998))
        assertEquals("Unverwechselbar", "COMEDY", d.of("Fack ju Göhte")); assertEquals("Zu kurz, um ohne Jahr sicher zu sein", "", d.of("Kurz")); assertEquals("COMEDY", d.of("Kurz", 2010))
    }

    @Test fun `verschiedene Schreibweisen`() {
        for (t in listOf("Fack ju Göhte", "FACK JU GOEHTE", "Fack Ju Gohte")) assertEquals(t, "COMEDY", d.of(t, 2013))
        for (t in listOf("Bibi & Tina", "Bibi und Tina", "Bibi and Tina", "BIBI + TINA")) assertEquals(t, "FAMILY,KIDS", d.of(t, 2014))
        for (t in listOf("", " ", "???", "4K", "(2019)", "HD HD HD")) assertEquals(t, "", d.of(t, 2019)); assertEquals("", d.of("Gibt es nicht", 2019))
    }

    // ---- In der Suche ----

    private val shelves = listOf(Category("1", "DE | NEUHEITEN", "Neuheiten", Language.GERMAN), Category("2", "DE | KINDERFILME", "Kinderfilme", Language.GERMAN))
    private fun film(id: Int, name: String, genre: String? = null, shelf: String = "1", year: Int = 2000, adult: Boolean = false) = Movie(id, name, null, 7.0, year, 1000L - id, listOf(shelf), "mkv", adult, genre)
    private val films = listOf(film(1, "Die Lachnummer"), film(2, "Der Kommissar"), film(3, "Kleine Ganoven"), film(4, "Ganz Unbekannt"), film(5, "Vom Anbieter", "Western"), film(6, "Nur Trick"), film(7, "Verboten", adult = true), film(8, "Mit Seite"))
    private val look = GenreDirectory(file("Die Lachnummer|2000|COMEDY*", "Der Kommissar|2000|CRIME,DRAMA*", "Kleine Ganoven|2000|CRIME,ANIMATION,COMEDY*", "Vom Anbieter|2000|HORROR*", "Nur Trick|2000|ANIMATION*", "Verboten|2000|COMEDY*", "Mit Seite|2000|HORROR*"))
    private val facts = listOf(Fact("movie:8", Fact.name("Mit Seite"), 1, "Liebe")).associateBy { it.id }
    private fun index(movies: List<Movie> = films, kids: KidsPolicy? = null, directory: GenreDirectory? = look) = SearchIndex.of(Content(emptyList(), movies, emptyList(), { if (it == app.meinplayer.core.ContentType.MOVIE) shelves else emptyList() }, facts, kids, 1000, directory))
    private fun SearchIndex.known(id: Int) = all(Kind.MOVIE).hits().first { it.movie!!.id == id }.let(::genres)

    @Test fun `was der Anbieter nennt, gilt, und nur sonst wird nachgeschlagen`() {
        val i = index()
        assertEquals(listOf(Genre.COMEDY), i.known(1)); assertEquals(listOf(Genre.WESTERN), i.known(5)); assertEquals("Die Titelseite gilt auch", listOf(Genre.ROMANCE), i.known(8)); assertEquals(emptyList<Genre>(), i.known(4)); assertEquals("Nichts ab 18", emptyList<Genre>(), i.known(7))
        assertEquals(setOf(1, 3), i.everything.view(Filter(moods = setOf(Mood.FUNNY))).hits.map { it.movie!!.id }.toSet()); assertEquals(0, index(directory = null).everything.view(Filter(moods = setOf(Mood.FUNNY))).total)
        assertTrue("Am Film selbst steht davon nichts, sonst entfiele bei Kindern die Prüfung vor dem Abspielen", i.all(Kind.MOVIE).hits().filter { it.movie!!.id != 5 }.all { it.movie!!.genre == null })
    }

    @Test fun `gezählt wird, was nur wegen des unbekannten Genres fehlt`() {
        val i = index(); fun open(f: Filter) = i.everything.view(f).open
        assertEquals("Ohne Frage nach Genre fehlt nichts", 0, open(Filter())); assertEquals(0, open(Filter(years = 1990..1999)))
        assertEquals(1, open(Filter(moods = setOf(Mood.FUNNY)))); assertEquals(1, open(Filter(genres = setOf(Genre.CRIME)))); assertEquals(1, open(Filter(genres = setOf(Genre.CRIME), moods = setOf(Mood.FUNNY))))
        assertEquals("Er passt auch sonst nicht", 0, open(Filter(genres = setOf(Genre.CRIME), years = 1990..1999))); assertEquals("Es geht nicht um Filme", 0, open(Filter(genres = setOf(Genre.CRIME), kinds = setOf(Kind.SERIES)))); assertEquals(1, open(Filter(genres = setOf(Genre.CRIME), kinds = setOf(Kind.MOVIE))))
        assertEquals("Auch wenn nichts übrig bleibt", 1, i.everything.view(Filter(genres = setOf(Genre.SPORT))).let { assertEquals(0, it.total); it.open }); assertEquals("Was ab 18 ist, wird auch hier nicht erwähnt", 1, i.all(Kind.MOVIE).view(Filter(genres = setOf(Genre.CRIME))).open)
    }

    @Test fun `gefragt wird zuerst nach Filmen, zu denen niemand ein Genre weiss`() {
        assertEquals(setOf(4), SearchIndex.unknown(films, shelves, look)); assertEquals(films.map { it.id }.toSet() - 5, SearchIndex.unknown(films, shelves, null)); assertEquals("Die Kategorie sagt es schon", emptySet<Int>(), SearchIndex.unknown(listOf(film(9, "Neu", shelf = "2")), shelves, null))
    }

    @Test fun `für Kinder blendet das Verzeichnis nichts aus und schiebt nichts Düsteres vor`() {
        val mine = films.map { it.copy(categoryIds = listOf("2")) } + film(10, "Nicht erlaubt"); val kids = KidsPolicy(KidsAccess(categories = listOf(Grant("MOVIE:2", "DE | KINDERFILME"))), Catalog(movieCategories = shelves, movies = mine))
        val allowed = mine.filter(kids::allows); val i = index(allowed, kids)
        assertEquals("Der Krimi bleibt da, nur ohne Genre", listOf(Genre.KIDS), i.known(2)); assertEquals("Der Trickfilm mit Ganoven ist ein Trickfilm", setOf(Genre.KIDS, Genre.ANIMATION, Genre.COMEDY), i.known(3).toSet()); assertEquals(setOf(Genre.KIDS, Genre.ANIMATION), i.known(6).toSet())
        assertEquals("Es fehlt kein erlaubter Film", allowed.map { it.id }.toSet(), i.all(Kind.MOVIE).hits().map { it.movie!!.id }.toSet()); assertFalse(allowed.any { it.id == 10 || it.id == 7 })
        assertTrue(i.everything.view(Filter(genres = setOf(Genre.CRIME))).hits.isEmpty()); assertTrue(i.everything.view(Filter(moods = setOf(Mood.TENSE, Mood.SCARY))).hits.isEmpty())
        // Geprüft wird vor dem Abspielen weiterhin beim Anbieter: Dass das Verzeichnis den Film kennt, ändert daran nichts.
        for (h in i.all(Kind.MOVIE).hits().filter { it.movie!!.id != 5 }) { assertNull(h.movie!!.genre); assertTrue(kids.needsGenre(h.movie)) }
    }

    // ---- Die echte Datei ----

    private val real by lazy { File("../app/src/verzeichnis/assets/filme.bin").readBytes() }
    @Test fun `die mitgelieferte Datei ist ganz, klein genug und kennt bekannte Filme`() {
        assertTrue("${real.size} Bytes", real.size in 1_000_000..1_500_000); val r = GenreDirectory(real); assertTrue(r.size > 100_000)
        for ((film, genre) in listOf("Der Schuh des Manitu|2001" to "COMEDY", "Das Boot|1981" to "WAR", "Lola rennt|1998" to "THRILLER", "Ziemlich beste Freunde|2011" to "COMEDY", "Der König der Löwen|1994" to "ANIMATION", "Titanic|1997" to "ROMANCE", "Oppenheimer|2023" to "BIOGRAPHY", "Matrix|1999" to "SCIFI", "Drei Haselnüsse für Aschenbrödel|1973" to "FAIRY", "Die Eiskönigin - Völlig unverfroren|2013" to "ANIMATION"))
            film.split('|').let { (t, y) -> assertTrue("$film: ${r.of(t, y.toInt())}", genre in r.of(t, y.toInt()).split(',')) }
        // Erfundenes findet nichts.
        assertEquals("", r.of("Der Dieb der Farben", 2009)); assertNull("Nur Handy, Fold und Fernseher bringen sie mit, sonst wäre sie auch in PC-App und Fernbedienung", javaClass.classLoader.getResource("filme.bin"))
    }

    /** Wie viel davon der kleine Katalog der Tests trifft, wenn kein Anbieter ein Genre nennt. */
    @Test fun `die meisten bekannten Filme sind dabei`() {
        val r = GenreDirectory(real); val films = Shop.movies.filter { !it.adult }; val miss = films.filter { r.genres(it.name, it.year) == 0 }
        println("${films.size - miss.size} von ${films.size} Filmen, ohne: ${miss.joinToString { "${it.name} ${it.year}" }}"); assertTrue(films.size - miss.size >= films.size * 8 / 10)
    }
}
