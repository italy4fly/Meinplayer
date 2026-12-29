package app.meinplayer.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.system.measureTimeMillis

class SimilarTest {
    private fun film(id: Int, name: String, genre: String? = null, year: Int? = 2000, rating: Double? = 7.0, category: String = "1", adult: Boolean = false) =
        Movie(id, name, null, rating, year, id.toLong(), listOf(category), "mkv", adult, genre)
    private fun show(id: Int, name: String, genre: String?) = Title(Series(id, name, null, 7.0, 2010, 0, listOf("1"), genre))
    private fun List<Movie>.titles() = map(::Title)
    private fun List<Title>.ids() = map { it.movie!!.id }
    /** Viele, die nichts miteinander zu tun haben. */
    private val crowd = List(60) { film(1000 + it, "Irgendwas ${('a' + it % 26)}${it}", "Doku", 1960 + it % 10, category = "9") }

    @Test fun `gemeinsames Genre schlaegt nur dieselbe breite Kategorie`() {
        val open = film(1, "Der Schuh des Manitu", "Komödie, Western")
        val all = listOf(open, film(2, "Zwei glorreiche Halunken", "Western"), film(3, "Traumschiff", "Komödie, Western"), film(4, "Das Boot", "Krieg")) + crowd
        assertEquals(listOf(3, 2, 4), Similar.to(Title(open), all.titles()).ids())
    }

    @Test fun `eine Reihe steht zuerst, auch in einer anderen Kategorie`() {
        val open = film(1, "Harry Potter und der Stein der Weisen", "Fantasy", 2001)
        val all = listOf(open, film(2, "Der Hobbit", "Fantasy", 2001, 9.0), film(3, "Harry Potter und die Kammer des Schreckens", null, 2002, category = "5")) + crowd
        assertEquals(3, Similar.to(Title(open), all.titles()).ids().first())
        fun saga(a: String, b: String) = Similar.to(Title(film(1, a, category = "1")), listOf(film(2, b, category = "2")).titles()).isNotEmpty()
        for ((a, b) in listOf("Toy Story" to "Toy Story 3", "Rocky" to "Rocky II", "Star Wars: Episode IV" to "Star Wars: Episode V", "Blade Runner" to "Blade Runner 2049", "Tatort - Der Fall" to "Tatort: Böses Ende")) assertTrue("$a / $b", saga(a, b) && saga(b, a))
        for ((a, b) in listOf("Das Leben der Anderen" to "Das Leben des David Gale", "Star Trek" to "Star Wars", "Dark" to "Darkest Hour", "Die Welle" to "Die Brücke", "1917" to "1984", "Es" to "Es war einmal")) assertTrue("$a / $b", !saga(a, b) && !saga(b, a))
    }

    @Test fun `naeher im Jahr und besser bewertet kommt frueher`() {
        val open = film(1, "Lola rennt", year = 1998)
        val all = listOf(open, film(2, "Alt", year = 1950), film(3, "Nah", year = 1999), film(4, "Nah und gut", year = 1999, rating = 8.8)) + crowd
        assertEquals(listOf(4, 3, 2), Similar.to(Title(open), all.titles()).ids())
    }

    @Test fun `bekannte Namen verbinden, unbekannte schaden nicht`() {
        val open = film(1, "Der Schuh des Manitu", category = "1")
        val all = listOf(open, film(2, "Bullyparade", category = "2"), film(3, "Nebenan", category = "1")) + crowd
        val people = mapOf("movie:1" to "Michael Herbig, Christian Tramitz", "movie:2" to "christian tramitz, Michael Herbig")
        assertEquals(listOf(2, 3), Similar.to(Title(open), all.titles(), people = people).ids())
        assertEquals(listOf(3), Similar.to(Title(open), all.titles()).ids())
    }

    @Test fun `nie er selbst, keine Kopie, nichts Verstecktes, nichts ab 18, nur dieselbe Art`() {
        val open = film(1, "Das Boot", "Drama", 1981)
        val all = listOf(open, film(2, "Das Boot", "Drama", 1981), film(3, "Das  Boot", "Drama", null), film(4, "Versteckt", "Drama"), film(5, "Heiss", "Drama", adult = true), film(6, "Victoria", "Drama"), film(7, "Victoria", "Drama"))
        val titles = all.titles() + show(1, "Das Boot", "Drama")
        val got = Similar.to(Title(open), titles, hidden = setOf("movie:4"))
        assertEquals(1, got.size); assertEquals("Victoria", got.single().name)
        assertTrue("Zu Titeln ab 18 wird nichts vorgeschlagen", Similar.to(Title(open.copy(adult = true)), titles).isEmpty())
        assertEquals("Ein Remake ist ein eigener Film", listOf(8), Similar.to(Title(open), listOf(film(8, "Das Boot", "Drama", 2018)).titles()).ids())
        assertEquals(listOf("series:3"), Similar.to(show(2, "Dark", "Drama"), all.titles() + show(2, "Dark", "Drama") + show(3, "Der Pass", "Drama")).map { it.key })
    }

    @Test fun `fehlende Angaben sind kein Problem`() {
        val bare = Movie(1, "???", null, null, null, 0, emptyList(), "mkv")
        assertTrue(Similar.to(Title(bare), emptyList()).isEmpty())
        assertTrue(Similar.to(Title(bare), (listOf(bare) + crowd).titles()).isEmpty())
        assertTrue(Similar.to(Title(film(1, "")), listOf(bare, film(2, "")).titles()).size <= 1)
    }

    /** Dieselbe Bibliothek in anderer Reihenfolge ergibt dieselbe Reihe, und auch eine riesige ist schnell durchsucht. */
    @Test fun `immer gleich und schnell genug fuer 20000 Titel`() {
        val genres = listOf("Drama", "Komödie", "Action, Thriller", "Science-Fiction", "Western", "Krimi, Drama")
        val all = List(20_000) { film(it, "Der Film Nummer $it", genres[it % 6], 1950 + it % 75, 5 + it % 40 / 10.0, "${it % 40}") }.titles()
        val people = List(500) { "movie:$it" to "Schauspieler ${it % 50}, Regisseurin ${it % 30}" }.toMap()
        val first = Similar.to(all[7], all, people = people)
        assertEquals(12, first.size)
        assertEquals(first.map { it.key }, Similar.to(all[7], all.shuffled(java.util.Random(4)), people = people).map { it.key })
        val ms = measureTimeMillis { repeat(5) { Similar.to(all[it], all, people = people) } } / 5
        println("Ähnliche unter 20'000: $ms ms")
        assertTrue("$ms ms", ms < 1_500)
    }
}
