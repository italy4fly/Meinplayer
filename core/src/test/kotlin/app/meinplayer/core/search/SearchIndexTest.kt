package app.meinplayer.core.search

import app.meinplayer.core.Category
import app.meinplayer.core.Grant
import app.meinplayer.core.KidsAccess
import app.meinplayer.core.KidsPolicy
import app.meinplayer.core.Catalog
import app.meinplayer.core.Language
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchIndexTest {
    private val index = Shop.index
    private fun names(q: String, n: Int = 60) = index.search(q).hits(n).map { it.name }
    private fun first(q: String) = names(q, 1).firstOrNull()

    /** So tippen Leute wirklich. Links das Getippte, rechts der erste Treffer. */
    private val typed = """
        das boot = Das Boot | boot = Das Boot | das bot = Das Boot | das boott = Das Boot | dsa boot = Das Boot
        manitu = Der Schuh des Manitu | manitou = Der Schuh des Manitu | der schu des manitu = Der Schuh des Manitu | schuhdesmanitu = Der Schuh des Manitu | manito = Der Schuh des Manitu
        harry potter = Harry Potter und der Gefangene von Askaban | hary poter = Harry Potter und der Gefangene von Askaban | harrypotter = Harry Potter und der Gefangene von Askaban | har rypotter = Harry Potter und der Gefangene von Askaban | herry potter = Harry Potter und der Gefangene von Askaban | harry potter aska = Harry Potter und der Gefangene von Askaban | hary potter gefangener = Harry Potter und der Gefangene von Askaban
        herr der ringe = Der Herr der Ringe: Die Gefährten | her der ringe = Der Herr der Ringe: Die Gefährten | herr der rimge = Der Herr der Ringe: Die Gefährten | herr der ringe türme = Der Herr der Ringe: Die zwei Türme | herr der ringe tuerme = Der Herr der Ringe: Die zwei Türme
        spiderman = Spider-Man: No Way Home | spider man = Spider-Man: No Way Home | speiderman = Spider-Man: No Way Home | xmen = X-Men | x men = X-Men
        stirb langsam = Stirb langsam | stirb langsahm = Stirb langsam | stib langsam = Stirb langsam | rocky 2 = Rocky II | rocky ii = Rocky II | rocky = Rocky | roky = Rocky | stirb langsam zwei = Stirb langsam 2
        fack ju göhte = Fack ju Göhte | fack ju goethe = Fack ju Göhte | fuck you goethe = Fack ju Göhte | fack ju göte = Fack ju Göhte | keinohrhase = Keinohrhasen | kein ohr hasen = Keinohrhasen | keinorhasen = Keinohrhasen
        schwarzwaldmaedel = Schwarzwaldmädel | schwarzwaldmadel = Schwarzwaldmädel | schwartzwaldmädel = Schwarzwaldmädel | strasse der hoffnung = Die Straße der Hoffnung | strase der hofnung = Die Straße der Hoffnung | weiße band = Das weisse Band | das weise band = Das weisse Band
        pünktchen & anton = Pünktchen und Anton | puenktchen = Pünktchen und Anton | pünktschen = Pünktchen und Anton | känguru = Känguru-Chroniken | kaenguru = Känguru-Chroniken | känguruh = Känguru-Chroniken | haselnüse = Drei Haselnüsse für Aschenbrödel | drei haselnusse aschenbrodel = Drei Haselnüsse für Aschenbrödel
        winetou = Winnetou | winnetu = Winnetou | sisi = Sissi | nosveratu = Nosferatu | metropolus = Metropolis | systemsprengr = Systemsprenger | sistemsprenger = Systemsprenger
        forest gump = Forrest Gump | forrest gamp = Forrest Gump | schindlers liste = Schindlers Liste | schindler liste = Schindlers Liste | pulp fikschen = Pulp Fiction | pulp fiktion = Pulp Fiction | titanik = Titanic | matrx = Matrix | martix = Matrix
        juressic park = Jurassic Park | jurasic parc = Jurassic Park | interstela = Interstellar | interstelar = Interstellar | intrestellar = Interstellar | exorcist = Der Exorzist | halloween = Halloween | haloween = Halloween | openheimer = Oppenheimer
        ziemlich beste freunde = Ziemlich beste Freunde | zimlich beste freunde = Ziemlich beste Freunde | willkomen bei den hartmans = Willkommen bei den Hartmanns | kinder garten cop = Kindergarten Cop | kindergartencop = Kindergarten Cop
        zurück in die zukunft = Zurück in die Zukunft | zurueck in die zukunft = Zurück in die Zukunft | zurük in die zukunft = Zurück in die Zukunft | good by lenin = Good Bye, Lenin! | goodbye lenin = Good Bye, Lenin! | gut bye lenin = Good Bye, Lenin!
        oceans eleven = Ocean's Eleven | ocean’s eleven = Ocean's Eleven | mission imposible = Mission: Impossible | barbi = Barbie | es = Es | m = M | 1917 = 1917 | 2012 = 2012 | 3 haselnüsse = Drei Haselnüsse für Aschenbrödel
        rtl = RTL | zdf = ZDF | servus = ServusTV | pro 7 = ProSieben | pro sieben = ProSieben | sat 1 = SAT.1 | sat1 = SAT.1 | kabel 1 = kabel eins | vier blocks = 4 Blocks | rosenheimcops = Die Rosenheim-Cops | rosenheim kops = Die Rosenheim-Cops
        babilon berlin = Babylon Berlin | tatort reiniger = Tatortreiniger | strombek = Stromberg | bergdocktor = Der Bergdoktor | loewenzahn = Löwenzahn | dark = Dark | drak = Dark | dakr = Dark
        bader meinhof = Der Baader Meinhof Komplex | dirtydancing = Dirty Dancing | dörti dancing = Dirty Dancing | tschik = Tschick | bibi und tina = Bibi & Tina | hotzenplotz = Der Räuber Hotzenplotz | hozenploz = Der Räuber Hotzenplotz | ronja reubertochter = Ronja Räubertochter
    """.trim().lines().flatMap { it.split('|') }.map { it.split(" = ").let { (a, b) -> a.trim() to b.trim() } }

    @Test fun `findet, was gemeint war`() {
        assertTrue(typed.size > 120)
        val wrong = typed.mapNotNull { (q, want) -> names(q, 3).takeIf { it.firstOrNull() != want }?.let { "„$q“: $it statt $want" } }
        assertEquals(wrong.joinToString("\n"), 0, wrong.size)
    }

    /** Unsinn, zu Kurzes, Fremdes: lieber nichts als irgendetwas. */
    private val nothing = listOf(
        "", " ", "...", "!?", "😀", "qwertz", "asdf", "asdfgh", "xyz", "xyzxyz", "zzzz", "hjkl", "jklö", "blablabla", "krxmpf", "0", "99999", "123456", "31415", "wpqx", "bcdfg", "aaaaaaa", "lorem ipsum", "donaudampfschiff",
        "harry xyzzy", "das boot qqq", "krimi qwertz", "boz", "drk", "mtx", "tzn", "rbb", "ndr", "wetterbericht", "steuererklärung", "waschmaschine", "kühlschrank kaufen", "lustig mit qwertz", "mit", "unter 5 minuten", "4711", "1888er",
        "Hausmeisterei", "Zahnarzttermin", "Einkaufsliste", "Parkplatz", "Telefonbuch", "ohne ohne", "Marmeladenbrot", "Fahrradschlauch",
    )
    @Test fun `findet nichts, wo nichts ist`() {
        val junk = nothing.mapNotNull { q -> names(q, 3).takeIf { it.isNotEmpty() }?.let { "„$q“: $it" } }
        assertEquals(junk.joinToString("\n"), 0, junk.size)
    }

    @Test fun `versteht mehreres auf einmal`() {
        fun all(q: String) = names(q).toSet()
        assertEquals(setOf("Der Schuh des Manitu"), all("lustig mit herbig"))
        assertEquals(setOf("Der Schuh des Manitu"), all("etwas lustiges mit Michael Herbig"))
        assertEquals(setOf("Der Schuh des Manitu", "Der Dieb der Farben"), all("komödie tramitz"))
        assertEquals("Der Schuh des Manitu", first("herbik lustig"))
        assertEquals(setOf("Pulp Fiction", "Das Schweigen der Lämmer", "Sieben", "Basic Instinct", "Die üblichen Verdächtigen", "Tödliches Rätsel", "Emil und die Detektive").minus("Emil und die Detektive"), all("krimi 90er"))
        assertEquals(all("krimi 90er"), all("krimis aus den 90er jahren")); assertEquals(all("krimi 90er"), all("Krimi neunziger")); assertEquals(all("krimi 90er"), all("Kriminalfilme 1990er"))
        val new4k = index.search("neu 4k").hits()
        assertTrue(new4k.isNotEmpty() && new4k.all { it.movie?.quality?.label == "4K" && it.movie!!.added > Shop.NOW - 30 * 86_400L }); assertFalse("Matrix" in new4k.map { it.name })
        assertEquals(setOf("Halloween"), all("horror unter 92 minuten")); assertTrue("Halloween" in all("kurzer gruselfilm") && "Shining" !in all("kurz gruselig"))
        assertTrue(index.search("krimiserie").hits().let { l -> l.isNotEmpty() && l.all { it.kind == Kind.SERIES } })
        assertEquals("Titanic", first("romanze 1997")); assertEquals(setOf("Das Wunder von Bern", "Der Vogelmensch", "Flucht über den Pass"), all("wahre geschichte").filter { index.moods(index.search(it).hits(1)[0]).contains(Mood.TRUE) && !index.genres(index.search(it).hits(1)[0]).contains(Genre.BIOGRAPHY) }.toSet())
        assertFalse(all("science fiction ohne horror").let { "Alien" in it || it.isEmpty() }); assertTrue("Alien" in all("science fiction"))
        assertTrue(index.search("beste komödien").hits().all { (it.movie?.rating ?: it.series!!.rating!!) >= 7 })
        // Das Genre gewinnt nie gegen einen Titel, in dem das Wort wirklich steht.
        assertEquals("Sky Krimi", first("krimi")); assertEquals("Krieg der Knöpfe", first("krieg")); assertEquals("Die unendliche Geschichte", first("geschichte"))
    }

    @Test fun `Personen, auch falsch geschrieben oder nach Gehör`() {
        assertEquals("Der Schuh des Manitu", first("herbig")); assertEquals("Der Schuh des Manitu", first("mihael herbich")); assertEquals("Der Schuh des Manitu", first("maikel herbig"))
        assertEquals("Der Dieb der Farben", first("dschackeline braunstone")); assertEquals("Der Dieb der Farben", first("jacqueline brownston"))
        assertEquals("Tödliches Rätsel", first("Hollerbek")); assertEquals("Tödliches Rätsel", first("klas hollerbeck")); assertEquals("Tödliches Rätsel", first("istbruk"))
        assertEquals("Aus der Serienliste", listOf("Stromberg"), names("Piet Wackerstein"))
        val f = index.search("falkenrath"); assertEquals(setOf("Lola rennt", "Stromberg"), f.hits().map { it.name }.toSet()); assertTrue(f.hits().all { f.because(it) == "Mit Henrike Falkenrath" })
        index.search("von eastbrook").let { assertEquals("Regie: Clea Eastbrook", it.because(it.hits(1)[0])) }
        assertNull(index.search("titanic").let { it.because(it.hits(1)[0]) })
        // Vor- und Nachname gehören zu einer Person, erst danach kommt, wo zwei verschiedene so heissen.
        assertEquals("Der Dieb der Farben", first("Christian Brownstone"))
    }

    @Test fun `ganz vor Anfang vor Mittendrin vor Tippfehler, dann beliebter und neuer`() {
        assertEquals(listOf("Rocky", "Rocky II"), names("rocky", 2)); assertEquals(listOf("Matrix", "Matrix Reloaded"), names("matr", 2))
        assertEquals("Bei gleichem Rang das besser Bewertete", listOf("Der Herr der Ringe: Die Gefährten", "Der Herr der Ringe: Die zwei Türme"), names("herr der ringe", 2))
        assertEquals("RTL", first("rtl")); assertEquals(setOf("RTL", "RTLZWEI", "Super RTL"), names("rtl", 3).toSet())
        assertEquals("Gleiche Suche, gleiche Reihenfolge", names("krimi"), SearchIndex.of(Shop.content()).search("krimi").hits().map { it.name })
        assertTrue("Ein Wort mittendrin", "Der Untergang" in names("gang") || "Der Untergang" in names("tergang"))
    }

    @Test fun `ein vermuteter Tippfehler ist gekennzeichnet`() {
        index.search("hary poter").let { f -> assertTrue(f.hits().all { it.typo }); assertEquals("Harry Potter", f.meant) }
        index.search("haselnüse").let { assertEquals("Haselnüsse", it.meant) }
        index.search("lustik mit herbik").let { assertEquals("Zum Lachen mit Herbig", it.meant) }
        index.search("komedie").let { assertEquals("Komödie", it.meant); assertTrue(it.size > 5) }
        index.search("har rypoter").let { assertTrue(it.meant.orEmpty(), it.meant!!.startsWith("Harry Potter")) }
        for (q in listOf("harry potter", "harry pot", "harrypotter", "schwarzwaldmaedel", "komödie", "herbig", "goehte")) index.search(q).let { assertNull(q, it.meant); assertTrue(q, it.hits().none { h -> h.typo } && !it.isEmpty) }
        for (q in typed.map { it.first }) index.search(q).meant?.let { m -> assertTrue("„$q“ führt über „$m“ ins Leere", index.search(m).let { !it.isEmpty && it.hits(1)[0].name == first(q) }) }
    }

    @Test fun `kurze Eingaben bleiben streng, jedes Zwischenwort beim Tippen ergibt etwas`() {
        assertEquals("M", first("m")); assertTrue(names("ma").all { n -> Words.of(n).any { it.startsWith("ma") } }); assertTrue(names("dar").contains("Dark"))
        assertTrue(names("br").none { it == "Dark" })
        for (title in listOf("Der Schuh des Manitu", "Harry Potter und der Stein der Weisen", "Zurück in die Zukunft", "Keinohrhasen")) for (i in 4..title.length) assertTrue(title.take(i), title in names(title.take(i), 80) || i < 5)
    }

    @Test fun `eine Liste zum Eingrenzen enthält alles, was in ihr steht, und nichts anderes`() {
        assertEquals(Shop.movies.size, index.all(Kind.MOVIE).size); assertEquals(Shop.series.size, index.all(Kind.SERIES).size)
        assertEquals("Was erst ab 18 ist, steht in der Liste auch", Shop.movies.filter { "29" in it.categoryIds }.map { it.name }, index.all(Kind.MOVIE, "29").hits().map { it.name })
        assertEquals(Shop.movies.filter { "23" in it.categoryIds }.map { it.name }.toSet(), index.all(Kind.MOVIE, "23").hits().map { it.name }.toSet())
        assertTrue(index.all(Kind.SERIES, "23").isEmpty)
    }

    @Test fun `eine Person auf der Titelseite führt genau zu ihren Titeln`() {
        assertEquals(setOf("Der Schuh des Manitu", "Der Dieb der Farben"), index.with("Christian Tramitz").hits().map { it.name }.toSet())
        assertEquals("Serien gehören dazu", setOf("Lola rennt", "Stromberg"), index.with("Henrike Falkenrath").hits().map { it.name }.toSet())
        assertTrue("Ein halber Name ist nicht dieselbe Person", index.with("Tramitz").isEmpty); assertTrue(index.with("").isEmpty); assertTrue(index.with("Niemand Bekanntes").isEmpty)
    }

    @Test fun `was erst ab 18 ist, findet nur der Titel`() {
        assertEquals(listOf("Heisse Nächte"), names("heisse nächte"))
        for (q in listOf("2005", "film", "2000er", "ohne horror")) assertFalse(q, "Heisse Nächte" in names(q, 500))
        assertFalse(index.everything.view(limit = 500).hits.any { it.name == "Heisse Nächte" }); assertTrue(index.complete("heis").none { it.label == "Heisse Nächte" })
        assertTrue(Shelves.of(index, 5).flatMap { it.hits }.none { it.movie?.adult == true })
    }

    @Test fun `Kinder finden nur, was freigegeben ist, auch wenn die Titelseite erst später mehr verrät`() {
        val access = KidsAccess(categories = listOf(Grant("MOVIE:23", "DE | KINDERFILME")))
        val catalog = Catalog(movieCategories = Shop.movieShelves, seriesCategories = Shop.seriesShelves, liveCategories = Shop.liveShelves, movies = Shop.movies)
        val kids = KidsPolicy(access, catalog); val allowed = Shop.movies.filter(kids::allows)
        val secret = listOf(Shop.fact("Das Sams", listOf("Henrike Falkenrath"), genre = "Psychothriller"), Shop.fact("Heidi", listOf("Piet Wackerstein"))).associateBy { it.id } + Shop.facts.filterKeys { k -> allowed.none { "movie:${it.id}" == k } }
        val i = SearchIndex.of(Shop.content(allowed, secret, kids, emptyList(), emptyList()))
        assertTrue(i.search("sams").isEmpty); assertTrue(i.search("falkenrath").isEmpty); assertTrue(i.search("herbig").isEmpty); assertEquals("Heidi", i.search("wackerstein").hits()[0].name)
        assertEquals("Auch gezählt wird nur Erlaubtes", 1, i.people); assertTrue(i.complete("her").none { "Herbig" in it.label }); assertTrue(i.complete("fal").isEmpty()); assertTrue(i.complete("hor").isEmpty()); assertTrue(i.complete("krimi").none { it.type == Completion.Type.TITLE && it.hit!!.movie!! !in allowed })
        val v = i.everything.view(); assertEquals(allowed.size - 1, v.total); assertFalse(Genre.HORROR in v.counts.genres); assertFalse(Genre.THRILLER in v.counts.genres)
        val own = access.withItem("movie:${Shop.movies.first { it.name == "Das Sams" }.id}", "Das Sams", true)
        assertFalse("Die Eltern haben ihn selbst erlaubt", SearchIndex.of(Shop.content(allowed, secret, KidsPolicy(own, catalog), emptyList(), emptyList())).search("sams").isEmpty)
    }

    @Test fun `ein bekanntes Detail gilt nur, solange die Nummer noch derselbe Film ist`() {
        val moved = Shop.movies.map { if (it.name == "Der Schuh des Manitu") it.copy(name = "Traumschiff Periode 1") else it }
        assertTrue(SearchIndex.of(Shop.content(moved)).search("herbig").isEmpty)
    }

    @Test fun `Stimmungen lassen sich begründen und behaupten nichts Unbekanntes`() {
        fun hit(n: String) = index.search(n).hits(1)[0]
        assertEquals("Steht beim Anbieter unter Komödie", index.reason(hit("fack ju göhte"), Mood.FUNNY)); assertNull(index.reason(hit("Das Boot"), Mood.FUNNY)); assertNull(index.reason(hit("Alien"), Mood.FUNNY))
        assertEquals("Danach klingt die Beschreibung", index.reason(hit("systemsprenger"), Mood.TOUCHING)); assertEquals("Die Beschreibung spricht von einer wahren Geschichte", index.reason(hit("wunder von bern"), Mood.TRUE))
        assertTrue("Ohne Genre und Beschreibung keine Stimmung", index.moods(hit("krieg der knöpfe")).isEmpty())
        assertEquals(emptyList<String>(), Cues.of("Dies ist keine wahre Geschichte.")); assertEquals(emptyList<String>(), Cues.of("Er sagt die Wahrheit über seine Geschichte.")); assertEquals(listOf(Cues.TRUE), Cues.of("Der Film beruht auf wahren Begebenheiten."))
        assertEquals("Ein einzelnes Wort ist noch keine Stimmung", 0, Mood.of(Genre.THRILLER.bit, listOf("geist")) and Mood.SCARY.bit); assertEquals(Mood.SCARY.bit, Mood.of(Genre.THRILLER.bit, listOf("geist", "verflucht")) and Mood.SCARY.bit)
    }

    @Test fun `Genres in vielen Schreibweisen`() {
        fun of(s: String) = Genre.list(Genre.of(s)).toSet()
        assertEquals(setOf(Genre.ACTION, Genre.ADVENTURE), of("Action & Adventure")); assertEquals(setOf(Genre.SCIFI, Genre.FANTASY), of("Sci-Fi & Fantasy")); assertEquals(setOf(Genre.WAR), of("Kriegsfilme")); assertEquals(setOf(Genre.CRIME, Genre.THRILLER), of("KRIMI / THRILLER"))
        assertEquals(setOf(Genre.ROMANCE), of("Liebesfilm")); assertEquals(emptySet<Genre>(), of("Netflix Neuheiten 2024")); assertEquals(emptySet<Genre>(), of("Wahre Geschichten")); assertEquals(setOf(Genre.DOCU), of("Dokumentarfilm"))
    }

    @Test fun `abbrechen geht jederzeit`() {
        class Enough : RuntimeException()
        var n = 0
        for (stop in listOf(1, 3, 6)) { n = 0; assertNotNull(runCatching { index.search("lustig mit herbik") { if (++n == stop) throw Enough() } }.exceptionOrNull() as? Enough) }
        assertNotNull(runCatching { SearchIndex.of(Shop.content()) { throw Enough() } }.exceptionOrNull() as? Enough)
    }

    @Test fun `leerer Katalog`() {
        val none = SearchIndex.of(Content(emptyList(), emptyList(), emptyList(), { emptyList() }))
        assertTrue(none.search("krimi").isEmpty); assertTrue(none.complete("kri").isEmpty()); assertEquals(0, none.everything.view().total); assertTrue(Shelves.of(none, 1).isEmpty())
    }

    @Test fun `Sprache gibt es nur, wo es mehr als eine gibt`() {
        assertFalse(index.everything.view().counts.offers(Facet.LANGUAGE))
        val french = Category("90", "FR | FILMS", "Films", Language.FOREIGN); val film = Shop.movies[0].copy(id = 900, name = "Le Voyage", categoryIds = listOf("90"))
        val i = SearchIndex.of(Content(emptyList(), Shop.movies + film, emptyList(), { t -> Shop.categories(t) + french }))
        i.everything.view().counts.let { assertTrue(it.offers(Facet.LANGUAGE)); assertEquals(1, it.german[false]) }
        assertEquals(listOf("Le Voyage"), i.everything.view(Filter(german = false)).hits.map { it.name })
    }

    @Test fun `verrät eine Schreibweise, die es gibt, und rät keine herbei`() {
        val table = mapOf("harry potter 9" to "Harry Potter", "speiderman" to "Spider-Man", "fakju" to "Fack ju", "fack you göte" to "Fack ju Göhte", "matrix 9" to "Matrix", "hary poter" to "Harry Potter")
        for ((typed, meant) in table) assertEquals(typed, meant, Shop.index.search(typed).meant)
        Shop.index.search("kein ohr hasen").let { assertEquals("Keinohrhasen", it.hits(1).single().name); assertNull("Das ist kein Tippfehler", it.meant) }
    }

    @Test fun `Ziffer und Wort zusammengeschrieben`() {
        for ((typed, name) in listOf("pro7" to "ProSieben", "rtl2" to "RTLZWEI", "kabel1" to "kabel eins", "rocky2" to "Rocky II")) Shop.index.search(typed).let { assertEquals(typed, name, it.hits(1).firstOrNull()?.name); assertNull(it.meant) }
    }

    @Test fun `wer etwas beschreibt, bekommt keine zufälligen Titel, und ein Krieger ist kein Krieg`() {
        assertTrue(Shop.index.search("krieger").hits().none { it.name == "Das Boot" }); assertTrue(Shop.index.search("musiker").isEmpty)
        assertEquals(listOf("Das Erste"), Shop.index.search("das erste").hits().map { it.name }); assertTrue(Shop.index.search("arte").size > 0)
        // „Im Westen nichts Neues“ und „Neues vom Nachbarn“ tragen das Wort nur im Namen.
        val old = Shop.movies.first { it.name == "Rocky" }.copy(id = 900, name = "Neue Reise", added = 1, rating = 9.9, genre = null, categoryIds = emptyList())
        val many = List(60) { old.copy(id = 1000 + it, name = "Titel $it", added = Shop.NOW - it, rating = 5.0) }
        val index = SearchIndex.of(Shop.content(movies = many + old, series = emptyList(), facts = emptyMap()))
        assertTrue(index.search("neue filme").hits(5).none { it.movie!!.id == 900 }); assertEquals(900, index.search("neue reise").hits(1).single().movie!!.id)
    }

    @Test fun `Umlaute ausgeschrieben gelten auch für Genres`() {
        assertNull(Shop.index.search("komoedie").meant); assertEquals(Shop.index.search("komödie").size, Shop.index.search("komoedie").size)
        assertTrue(Shop.index.complete("maerch").any { it.label == "Märchen" })
    }
}
