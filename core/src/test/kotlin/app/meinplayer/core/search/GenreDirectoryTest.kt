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
    private val order = "ACTION ADVENTURE ANIMATION ANIME BIOGRAPHY DOCU DRAMA FAMILY FANTASY HISTORY HEIMAT HORROR KIDS COMEDY WAR CRIME ROMANCE FAIRY MUSIC MYSTERY SCIFI SPORT THRILLER WESTERN CHRISTMAS ERWACHSEN".split(' ')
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
    private fun SearchIndex.known(id: Int) = all(Kind.MOVIE).hits(100).first { it.movie!!.id == id }.let(::genres)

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

    // ---- Nichts für Kinder ----

    private val types = listOf("NEUHEITEN", "ZEICHENTRICK", "KOMÖDIEN").mapIndexed { i, n -> Category("${i + 1}", "DE | $n", n, Language.GERMAN) }
    /** Genug für vier Reihen, und weniger, als eine Reihe zur Auswahl ansieht */
    private val good = List(70) { film(100 + it, "Heiteres Abenteuer Nummer $it") }
    private val puppets = film(200, "Haus der Puppen"); private val crooks = film(201, "Kleine Ganoven")
    private val grim = listOf(film(300, "Untote im Zug"), film(301, "Der Feldzug"), film(302, "Wer bin ich wirklich"))
    private val rude = film(310, "Die freche Wurst"); private val party = film(311, "Die letzte Party")
    private val stock = GenreDirectory(file(*good.map { "${it.name}|2000|ANIMATION,COMEDY*" }.toTypedArray(), "Haus der Puppen|2000|ANIMATION,FAMILY,COMEDY,HORROR*", "Kleine Ganoven|2000|CRIME,ANIMATION,COMEDY*",
        "Untote im Zug|2000|ANIMATION,HORROR,COMEDY*", "Der Feldzug|2000|ANIMATION,DOCU,WAR,COMEDY*", "Wer bin ich wirklich|2000|ANIMATION,THRILLER,COMEDY*", "Die freche Wurst|2000|ANIMATION,COMEDY,ERWACHSEN*", "Die letzte Party|2000|COMEDY,ERWACHSEN*"))
    private fun stock(movies: List<Movie>, child: Boolean): SearchIndex {
        val kids = if (child) KidsPolicy(KidsAccess(categories = types.map { Grant("MOVIE:${it.id}", it.rawName) }), Catalog(movieCategories = types, movies = movies)) else null
        if (kids != null) assertTrue("Die Eltern haben alles davon erlaubt", movies.all(kids::allows))
        return SearchIndex.of(Content(emptyList(), movies, emptyList(), { if (it == app.meinplayer.core.ContentType.MOVIE) types else emptyList() }, emptyMap(), kids, 1000, stock))
    }
    /** Alles, was in zwei Monaten in dieser Reihe steht; ohne Namen in irgendeiner. */
    private fun SearchIndex.shown(child: Boolean, row: String? = null) = (20_000L..20_060L).flatMap { Shelves.of(this, it, child = child) }.filter { row == null || it.id == row }.flatMap { it.hits }.map { it.movie!!.id }.toSet()
    private fun SearchIndex.feeling(m: Mood) = everything.view(Filter(moods = setOf(m))).hits.map { it.movie!!.id }.toSet()

    /** Alle übrigen Stimmungen lassen sich schon am Genre erkennen. */
    @Test fun `nur zum Mitfühlen braucht es die Beschreibung`() = assertEquals(listOf(Mood.TOUCHING), Mood.entries.filter { it.needsPlot })

    @Test fun `ein düsterer Trickfilm wird Kindern nicht empfohlen`() {
        val i = stock(good + puppets + crooks + grim, true)
        for (g in grim) assertEquals("${g.name} bleibt ein Film ohne Genre", emptyList<Genre>(), i.known(g.id))
        assertEquals("Ausgeblendet wird er nicht", 75, i.all(Kind.MOVIE).size); assertEquals("Ein Trickfilm mit Ganoven ist trotzdem einer", setOf(Genre.ANIMATION, Genre.COMEDY), i.known(201).toSet()); assertEquals("Familien-Grusel auch", setOf(Genre.ANIMATION, Genre.FAMILY, Genre.COMEDY), i.known(200).toSet())
        val calm = (good + puppets + crooks).map { it.id }.toSet(); assertEquals(calm, i.feeling(Mood.FUNNY)); for (row in listOf("familie", "lachen")) assertTrue(row, i.shown(true, row).let { it.isNotEmpty() && calm.containsAll(it) })
    }

    @Test fun `was für Erwachsene gedacht ist, steht nie unter Familie und bei Kindern nirgends vorn`() {
        val child = stock(good + rude + party, true); for (id in listOf(310, 311)) { assertEquals(emptyList<Genre>(), child.known(id)); assertFalse(id in child.feeling(Mood.FUNNY)); assertFalse(id in child.shown(true)) }
        val adult = stock(good + rude + party, false); assertEquals("Erwachsene finden ihn", setOf(Genre.ANIMATION, Genre.COMEDY), adult.known(310).toSet()); assertTrue(adult.feeling(Mood.FUNNY).containsAll(listOf(310, 311)))
        assertTrue(adult.shown(false, "familie").isNotEmpty()); assertFalse(310 in adult.shown(false, "familie")); assertTrue(adult.shown(false, "lachen").containsAll(listOf(310, 311)))
        assertEquals("Das Zeichen selbst ist kein Genre", "ANIMATION,COMEDY", stock.of("Die freche Wurst", 2000)); assertEquals(Genre.ANIMATION.bit or Genre.COMEDY.bit, stock.genres("Die freche Wurst", 2000))
        assertFalse("Eine ältere Datei kennt das Zeichen nicht", d.adults("Titel der Reise", 2019)); assertFalse(d.adults("Gibt es nicht", 2000))
    }

    @Test fun `auch wenn Kategorie oder Anbieter Trickfilm oder Komödie sagen`() {
        for (shelf in listOf("2", "3")) for (genre in listOf(null, "Animation, Komödie")) {
            val bad = (grim + rude + party).map { it.copy(categoryIds = listOf(shelf), genre = genre) }; val i = stock(good + bad, true); val ids = bad.map { it.id }.toSet()
            assertEquals("$shelf $genre: vorn", emptySet<Int>(), i.shown(true) intersect ids); assertEquals("$shelf $genre: Stimmung", emptySet<Int>(), i.feeling(Mood.FUNNY) intersect ids); assertEquals("Zu finden bleibt alles", 75, i.all(Kind.MOVIE).size)
            assertFalse("$shelf $genre", 310 in stock(good + bad, false).shown(false, "familie"))
        }
        val told = grim[0].copy(genre = "Familie, Animation"); assertTrue("Nennt der Anbieter den Film selbst einen Familienfilm, zählt das", told.id in stock(good + told, true).shown(true)); assertFalse("Beim Zeichen für Erwachsene zählt es nicht", 310 in stock(good + rude.copy(genre = "Familie, Animation"), true).shown(true))
    }

    @Test fun `das Verzeichnis nimmt einem Film keine Stimmung, die er schon hatte`() {
        val shelves = listOf(Category("1", "DE | KOMÖDIEN", "Komödien", Language.GERMAN), Category("2", "DE | HORROR", "Horror", Language.GERMAN)); val films = listOf(film(1, "Blöder Schrecken"), film(2, "Trauriger Clown"), film(3, "Blöder Schrecken", shelf = "2"), film(4, "Flucht", shelf = "2"))
        fun index(d: GenreDirectory?) = SearchIndex.of(Content(emptyList(), films, emptyList(), { if (it == app.meinplayer.core.ContentType.MOVIE) shelves else emptyList() }, emptyMap(), null, 1000, d))
        val without = index(null); val with = index(GenreDirectory(file("Blöder Schrecken|2000|HORROR,COMEDY*", "Trauriger Clown|2000|COMEDY,DRAMA*", "Flucht|2000|COMEDY,ROMANCE*")))
        assertEquals(setOf(1, 2), without.feeling(Mood.FUNNY)); for (m in Mood.entries) assertTrue("$m", with.feeling(m).containsAll(without.feeling(m)))
        assertEquals("Ein Horrorfilm wird durch das Verzeichnis nicht lustig", setOf(1, 2), with.feeling(Mood.FUNNY)); assertEquals("Nach Genre lässt er sich unter beidem finden", setOf(Genre.COMEDY, Genre.HORROR), with.known(1).toSet())
        for (h in with.all(Kind.MOVIE).hits()) for (m in Mood.entries) assertEquals("${h.name} $m", m in with.moods(h), with.reason(h, m) != null)
    }

    /** Dreissig gleiche Filme in einer Kategorie, zu denen der Anbieter kein Genre nennt. @param look was das Verzeichnis weiss; null = gar nichts, wie in 4.7 */
    private fun lot(shelf: String, look: String?, child: Boolean = false, genre: String? = null): SearchIndex {
        val cats = listOf(Category("1", "DE | $shelf", shelf, Language.GERMAN)); val films = List(30) { film(it + 1, "Irgendein Film Nummer $it", genre) }
        val kids = if (child) KidsPolicy(KidsAccess(categories = listOf(Grant("MOVIE:1", "DE | $shelf"))), Catalog(movieCategories = cats, movies = films)).also { assertTrue("Von den Eltern erlaubt", films.all(it::allows)) } else null
        return SearchIndex.of(Content(emptyList(), films, emptyList(), { if (it == app.meinplayer.core.ContentType.MOVIE) cats else emptyList() }, emptyMap(), kids, 1000, look?.let { g -> GenreDirectory(file(*films.map { "${it.name}|2000|$g*" }.toTypedArray())) }))
    }

    @Test fun `Kindern schlägt das Verzeichnis nur vor, was sicher für sie ist`() {
        for (look in listOf("COMEDY", "COMEDY,DRAMA", "COMEDY,ROMANCE", "ADVENTURE,FANTASY", "DOCU", "BIOGRAPHY")) lot("NEUHEITEN", look, true).let { i ->
            for (m in Mood.entries) assertEquals("$look $m", emptySet<Int>(), i.feeling(m)); assertEquals(look, emptyList<Genre>(), i.known(1)); assertEquals("Zu finden bleibt alles", 30, i.all(Kind.MOVIE).size)
            for (row in listOf("familie", "lachen", "sonntag", "abenteuer", "staunen")) assertEquals("$look $row", emptySet<Int>(), i.shown(true, row)); assertTrue("Neues bleibt vorn", i.shown(true, "neu-und-gut").isNotEmpty())
        }
        for (look in listOf("COMEDY,ANIMATION", "COMEDY,FAMILY", "COMEDY,KIDS", "COMEDY,FAIRY")) lot("NEUHEITEN", look, true).let { i -> assertEquals(look, 30, i.feeling(Mood.FUNNY).size); for (row in listOf("familie", "lachen")) assertTrue("$look $row", i.shown(true, row).isNotEmpty()) }
        assertEquals("Was die Kategorie verspricht, gilt wie bisher", 30, lot("KOMÖDIEN", "COMEDY", true).feeling(Mood.FUNNY).size); assertEquals("Was der Anbieter nennt, auch", 30, lot("NEUHEITEN", "COMEDY", true, "Komödie").feeling(Mood.FUNNY).size)
        assertEquals("Erwachsene finden alle", 30, lot("NEUHEITEN", "COMEDY").feeling(Mood.FUNNY).size)
    }

    @Test fun `in einer Kategorie für Kinder bleibt ein Trickfilm mit Ganoven vorn`() {
        for (shelf in listOf("KINDERFILME", "FAMILIE", "MÄRCHEN")) for (look in listOf("ACTION,ANIMATION,CRIME,THRILLER", "ANIMATION,WAR", "COMEDY,HORROR")) {
            val before = lot(shelf, null, true); val i = lot(shelf, look, true); val what = "$shelf $look"
            for (row in listOf("familie", "neu-und-gut")) { assertTrue(what, before.shown(true, row).isNotEmpty()); assertTrue("$what $row", i.shown(true, row).isNotEmpty()) }
            for (m in Mood.entries) assertEquals("$what $m", before.feeling(m), i.feeling(m)); assertEquals("Das Düstere selbst erfährt das Kind nicht", before.known(1), i.known(1))
            lot(shelf, "$look,ERWACHSEN", true).let { x -> assertEquals("$what, für Erwachsene", emptySet<Int>(), x.shown(true)); for (m in Mood.entries) assertEquals(emptySet<Int>(), x.feeling(m)) }
        }
    }

    @Test fun `das Verzeichnis nimmt keinen Film aus einer Reihe, in der er schon stand`() {
        for ((shelf, look, row) in listOf(Triple("FAMILIENFILME", "ACTION,ANIMATION,CRIME,THRILLER", "familie"), Triple("KOMÖDIEN", "COMEDY,CRIME", "sonntag"), Triple("KRIMI", "COMEDY,CRIME", "krimi"), Triple("HORROR", "COMEDY,HORROR", "nerven"), Triple("ABENTEUER", "ADVENTURE,HORROR", "abenteuer"), Triple("DOKUS", "DOCU,WAR", "staunen"))) {
            assertTrue("$shelf ohne Verzeichnis", lot(shelf, null).shown(false, row).isNotEmpty()); assertTrue("$shelf → $row", lot(shelf, look).shown(false, row).isNotEmpty())
        }
        assertEquals("Ein düsterer Trickfilm ist auch im Regal „Zeichentrick“ nichts für die ganze Familie", emptySet<Int>(), lot("ZEICHENTRICK", "ANIMATION,HORROR").shown(false, "familie"))
        assertEquals("Einer für Erwachsene steht nicht einmal aus dem Familienregal dort", emptySet<Int>(), lot("FAMILIENFILME", "ANIMATION,COMEDY,ERWACHSEN").shown(false, "familie"))
    }

    // ---- Die echte Datei ----

    private val real by lazy { File("../app/src/verzeichnis/assets/filme.bin").readBytes() }
    @Test fun `die mitgelieferte Datei ist ganz, klein genug und kennt bekannte Filme`() {
        assertTrue("${real.size} Bytes", real.size in 1_000_000..1_500_000); val r = GenreDirectory(real); assertTrue(r.size > 100_000)
        for ((film, genre) in listOf("Der Schuh des Manitu|2001" to "COMEDY", "Das Boot|1981" to "WAR", "Lola rennt|1998" to "THRILLER", "Ziemlich beste Freunde|2011" to "COMEDY", "Der König der Löwen|1994" to "ANIMATION", "Titanic|1997" to "ROMANCE", "Oppenheimer|2023" to "BIOGRAPHY", "Matrix|1999" to "SCIFI", "Drei Haselnüsse für Aschenbrödel|1973" to "FAIRY", "Die Eiskönigin - Völlig unverfroren|2013" to "ANIMATION"))
            film.split('|').let { (t, y) -> assertTrue("$film: ${r.of(t, y.toInt())}", genre in r.of(t, y.toInt()).split(',')) }
        for (film in listOf("American Pie|1999", "American Pie 2|2001", "Superbad|2007", "Jungfrau (40), männlich, sucht…|2005", "Porky’s|1981", "Eurotrip|2004", "Road Trip|2000", "Harold & Kumar|2004", "Sex Tape|2014", "Project X|2012", "Dirty Grandpa|2016", "Bad Neighbors|2014", "Movie 43|2013", "Harte Jungs|2000", "Fikkefuchs|2017", "Zack and Miri Make a Porno|2008", "Feuchtgebiete|2013")) film.split('|').let { (t, y) -> assertTrue("$film: ${r.of(t, y.toInt())}", "COMEDY" in r.of(t, y.toInt()).split(',')); assertTrue("$film ist nichts für Kinder", r.adults(t, y.toInt())) }
        for (film in listOf("Sausage Party – Es geht um die Wurst|2016", "Fritz the Cat|1972", "South Park: Der Film|1999", "Kleines Arschloch|1997")) film.split('|').let { (t, y) -> assertTrue("$film: ${r.of(t, y.toInt())}", "ANIMATION" in r.of(t, y.toInt()).split(',')); assertTrue("$film ist nichts für Kinder", r.adults(t, y.toInt())) }
        for (film in listOf("Der König der Löwen|1994", "Die Eiskönigin - Völlig unverfroren|2013", "Shrek|2001", "Der Schuh des Manitu|2001", "Coraline|2009", "Chihiros Reise ins Zauberland|2001")) film.split('|').let { (t, y) -> assertTrue(film, r.genres(t, y.toInt()) != 0); assertFalse(film, r.adults(t, y.toInt())) }
        // Erfundenes findet nichts.
        assertEquals("", r.of("Der Dieb der Farben", 2009)); assertNull("Nur Handy, Fold und Fernseher bringen sie mit, sonst wäre sie auch in PC-App und Fernbedienung", javaClass.classLoader.getResource("filme.bin"))
    }

    /** Wie viel davon der kleine Katalog der Tests trifft, wenn kein Anbieter ein Genre nennt. */
    @Test fun `die meisten bekannten Filme sind dabei`() {
        val r = GenreDirectory(real); val films = Shop.movies.filter { !it.adult }; val miss = films.filter { r.genres(it.name, it.year) == 0 }
        println("${films.size - miss.size} von ${films.size} Filmen, ohne: ${miss.joinToString { "${it.name} ${it.year}" }}"); assertTrue(films.size - miss.size >= films.size * 8 / 10)
    }
}
