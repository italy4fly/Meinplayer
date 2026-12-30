package app.meinplayer.core.search

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class ShelvesTest {
    private val index = Shop.index
    private val june = LocalDate.of(2026, 6, 10).toEpochDay(); private val advent = LocalDate.of(2026, 12, 10).toEpochDay()
    private fun List<Shelf>.show() = map { s -> s.id to s.hits.map { it.key } }

    @Test fun `einen Tag lang dieselben Reihen, morgen andere`() {
        val today = Shelves.of(index, june); assertTrue(today.size in 4..8)
        assertEquals(today.show(), Shelves.of(SearchIndex.of(Shop.content()), june).show()); assertNotEquals(today.show(), Shelves.of(index, june + 1).show())
    }

    @Test fun `kein Titel zweimal, keine halben Reihen, jede hält, was sie verspricht`() {
        for (day in june..june + 40) {
            val rows = Shelves.of(index, day, rows = 20); val all = rows.flatMap { it.hits }.map { Words.joined(it.name) }
            assertEquals(all.size, all.toSet().size); assertTrue(rows.all { it.hits.size >= 6 }); assertTrue(rows.none { it.id == "weihnachten" })
            for (r in rows) for (h in r.hits) when (r.id) {
                "deutsche-klassiker" -> assertTrue(h.name, h.movie!!.categoryIds == listOf("27") && h.movie!!.year!! <= 1995)
                "achtziger" -> assertTrue(h.movie!!.year in 1980..1989)
                "nerven" -> assertTrue(index.genres(h).any { it == Genre.HORROR || it == Genre.THRILLER })
                "familie", "sonntag" -> assertTrue(h.name, index.genres(h).none { it in setOf(Genre.HORROR, Genre.THRILLER, Genre.CRIME, Genre.WAR) })
                "kurzer-abend" -> assertTrue(Shop.facts.getValue(h.key).secs!! <= 95 * 60)
            }
        }
        assertTrue((june..june + 40).any { d -> Shelves.of(index, d).any { it.id == "deutsche-klassiker" } }); assertTrue((june..june + 40).any { d -> Shelves.of(index, d).any { it.id == "kurzer-abend" } })
    }

    @Test fun `Weihnachten nur zur Weihnachtszeit und nur, wenn es genug gibt`() {
        assertTrue(Shelves.of(index, advent).none { it.id == "weihnachten" })
        val more = Shop.movies + List(6) { Shop.movies.first { m -> m.name == "Der kleine Lord" }.copy(id = 800 + it, name = "Das Fest Teil $it", year = 2000 + it) }
        val i = SearchIndex.of(Shop.content(more)); assertEquals("weihnachten", Shelves.of(i, advent).first().id); assertTrue(Shelves.of(i, june).none { it.id == "weihnachten" })
    }

    @Test fun `Gesehenes verschwindet, der Rest bleibt in seiner Reihenfolge`() {
        val before = Shelves.of(index, june); val gone = before.maxBy { it.hits.size }.hits.first().key
        val after = Shelves.of(index, june, setOf(gone)); assertTrue(after.flatMap { it.hits }.none { it.key == gone })
        val row = before.maxBy { it.hits.size }; val kept = after.firstOrNull { it.id == row.id }!!.hits.map { it.key }
        val common = row.hits.map { it.key }.filter { it in kept }; assertEquals(common, kept.filter { it in common }); assertTrue(common.size >= row.hits.size - 3)
    }

    @Test fun `im Kinderprofil keine Reihen für Erwachsene`() = (june..june + 30).forEach { d -> assertTrue(Shelves.of(index, d, child = true, rows = 20).none { it.id in setOf("nerven", "krimi", "herz", "wahr", "spitze", "frueher", "achtziger", "neunziger") }) }
}
