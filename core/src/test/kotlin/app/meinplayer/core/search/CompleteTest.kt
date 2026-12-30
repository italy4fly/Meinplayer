package app.meinplayer.core.search

import app.meinplayer.core.Quality
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Vorschläge beim Tippen, Filter und Sortierung. */
class CompleteTest {
    private val index = Shop.index
    private fun of(q: String, type: Completion.Type) = index.complete(q).filter { it.type == type }

    @Test fun `jede Art von Vorschlag, und jeder führt zu genau so vielen Treffern`() {
        assertEquals("Komödie", of("kom", Completion.Type.GENRE).first().label); assertEquals("Christian Tramitz", of("tram", Completion.Type.PERSON).single().label)
        assertEquals("Der Schuh des Manitu", of("der schuh", Completion.Type.TITLE).first().hit!!.name); assertEquals("90er Jahre", of("90", Completion.Type.TIME).single().label); assertEquals("90er Jahre", of("199", Completion.Type.TIME).single().label)
        assertEquals("Zum Lachen", of("lusti", Completion.Type.MOOD).single().label); assertEquals("Zum Gruseln", of("grus", Completion.Type.MOOD).single().label); assertEquals("Neu", of("neu", Completion.Type.TIME).single().label)
        for (q in listOf("k", "ko", "kom", "krimi 9", "lustig mit her", "michael her", "komödie aus den 9", "neu kom", "horr", "science f", "har", "das b", "hary pot", "schw", "spannend 19", "wahre g", "zum l", "er", "fal"))
            for (c in index.complete(q).also { assertTrue(q, it.size <= 6) }) if (c.hit == null) { val f = index.search(c.text); assertEquals("$q → ${c.text}", c.count, f.size); assertTrue(c.count > 0) }
    }

    @Test fun `ergänzt das letzte Wort und lässt den Anfang stehen`() {
        assertEquals("lustig mit Michael Herbig", of("lustig mit her", Completion.Type.PERSON).first().text); assertEquals(1, of("lustig mit her", Completion.Type.PERSON).first().count)
        assertEquals("michael her wird nicht zu „michael Michael Herbig“", "Michael Herbig", of("michael her", Completion.Type.PERSON).first().text)
        assertEquals("krimi 90er Jahre", of("krimi 9", Completion.Type.TIME).first().text)
        assertTrue("Wo beides zusammen nichts ergibt, steht auch nichts", of("dokumentation her", Completion.Type.PERSON).isEmpty())
        assertTrue(index.complete("krimi ").isEmpty()); assertTrue(index.complete("").isEmpty()); assertTrue(index.complete("qwertz").isEmpty())
    }

    @Test fun `ein vertippter Titel wird berichtigt vorgeschlagen, keiner steht doppelt da`() {
        val c = index.complete("schindlrs"); assertEquals("Schindlers Liste", c.first().label); assertTrue(c.first().hit!!.typo)
        val twice = SearchIndex.of(Shop.content(Shop.movies + Shop.movies.first { it.name == "Titanic" }.copy(id = 999))); assertEquals(1, twice.complete("titan").count { it.label == "Titanic" })
        assertEquals(setOf("Christian Tramitz"), of("tramitz", Completion.Type.PERSON).map { it.label }.toSet())
    }

    @Test fun `Zahlen an den Filtern stimmen immer`() {
        val seen = setOf("movie:${Shop.movies.first { it.name == "Titanic" }.id}", "series:1", "live:rtl", "movie:quatsch")
        for (q in listOf("", "krimi", "drama 90er", "herbig")) for (base in listOf(Filter(), Filter(genres = setOf(Genre.DRAMA)), Filter(kinds = setOf(Kind.MOVIE), years = 1990..1999), Filter(seen = false, rating = 7))) {
            val found = if (q.isEmpty()) index.everything else index.search(q)
            val c = found.view(base, seen = seen).counts
            fun check(what: String, n: Int, f: Filter) { assertTrue(n > 0); assertEquals("$q $base $what", n, found.view(f, seen = seen).total) }
            c.kinds.forEach { (k, n) -> check("$k", n, base.copy(kinds = setOf(k))) }; c.genres.forEach { (k, n) -> check("$k", n, base.copy(genres = setOf(k))) }; c.moods.forEach { (k, n) -> check("$k", n, base.copy(moods = setOf(k))) }
            c.decades.forEach { (k, n) -> check("$k", n, base.copy(years = k..k + 9)) }; c.years.forEach { (k, n) -> check("$k", n, base.copy(years = k..k)) }; c.quality.forEach { (k, n) -> check("$k", n, base.copy(quality = k)) }
            c.rating.forEach { (k, n) -> check("$k", n, base.copy(rating = k)) }; c.seen.forEach { (k, n) -> check("$k", n, base.copy(seen = k)) }
        }
    }

    @Test fun `eine leere Seite sagt, welcher Knopf im Weg ist`() {
        val v = index.search("krimi").view(Filter(genres = setOf(Genre.WESTERN), rating = 7)); assertEquals(0, v.total); assertTrue(v.hits.isEmpty()); assertEquals(setOf(Facet.GENRE), v.relaxed.keys)
        assertEquals(v.relaxed[Facet.GENRE], index.search("krimi").view(Filter(rating = 7)).total); assertEquals(2, Filter(genres = setOf(Genre.WESTERN), rating = 7).active)
        assertEquals(Filter(rating = 7), Filter(genres = setOf(Genre.WESTERN), rating = 7).without(Facet.GENRE))
    }

    @Test fun `gesehen und ungesehen`() {
        val id = Shop.movies.first { it.name == "Titanic" }.id
        assertEquals(listOf("Titanic"), index.everything.view(Filter(seen = true), seen = setOf("movie:$id")).hits.map { it.name })
        assertFalse(index.everything.view(Filter(seen = false), seen = setOf("movie:$id"), limit = 999).hits.any { it.name == "Titanic" || it.kind == Kind.CHANNEL })
        assertFalse(index.everything.view().counts.offers(Facet.SEEN))
    }

    @Test fun `Sortierungen`() {
        val all = index.everything; val films = Filter(kinds = setOf(Kind.MOVIE))
        fun <T : Comparable<T>> falling(l: List<T>) = l.zipWithNext().all { (a, b) -> a >= b }
        assertTrue(falling(all.view(films, Sort.NEW).hits.map { it.movie!!.added / 60 })); assertTrue(falling(all.view(films, Sort.YEAR).hits.map { it.movie!!.year!! })); assertTrue(falling(all.view(films, Sort.RATING).hits.map { it.movie!!.rating!! }))
        all.view(films, Sort.NAME).hits.map { it.name }.let { assertEquals("Alien", it.first()); assertTrue("Zahlen stehen hinten", it.last() in setOf("1917", "2012")); assertTrue(it.indexOf("Känguru-Chroniken") < it.indexOf("Keinohrhasen")) }
        assertEquals(listOf("Lola rennt", "Oh Boy", "Der Schuh des Manitu"), all.view(films, Sort.LENGTH).hits.take(3).map { it.name })
        assertEquals("Das weiss nur, wer die Länge kennt", listOf(Sort.BEST, Sort.NEW, Sort.YEAR, Sort.RATING, Sort.NAME), index.search("western").view().sorts); assertTrue(Sort.LENGTH in all.view().sorts)
        assertEquals("Nichts geht verloren", all.view(films, Sort.LENGTH, limit = 999).hits.map { it.key }.toSet(), all.view(films, limit = 999).hits.map { it.key }.toSet())
        val only = SearchIndex.of(Shop.content(channels = emptyList(), series = emptyList())); assertFalse(only.everything.view().counts.offers(Facet.KIND)); assertTrue(only.everything.view().counts.quality.containsKey(Quality.UHD))
    }
}
