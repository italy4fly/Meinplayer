package app.meinplayer.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId
import java.time.ZonedDateTime

class RecommenderTest {
    private val now = 1_800_000_000L
    private val day = 86_400L
    private fun movie(id: Int, cat: String, rating: Double? = 6.0, year: Int? = null, added: Long = 0) = Title(Movie(id, "Film $id", null, rating, year, added, listOf(cat), "mp4"))
    /** Fünf gleich große Kategorien, damit jede etwas aussagt */
    private val titles = (1..100).map { movie(it, "k${it % 5}") }
    private fun seen(id: Int, daysAgo: Int = 1) = Signal("movie:$id", 1.0, now - daysAgo * day)

    @Test fun tasteLeadsAndNamesItsRealCause() {
        val s = Recommender.suggest(titles, listOf(seen(5), seen(10), seen(15)), emptySet(), now)
        assertTrue(s.personal)
        val all = s.similar + s.items.take(4)
        assertTrue(all.all { it.title.movie!!.categoryIds == listOf("k0") })
        assertEquals("Weil du „Film 5“ gesehen hast", all.first().reason)
        assertEquals("Film 5", s.seed?.name)
    }

    @Test fun nothingTwiceNothingSeenNothingHidden() {
        val s = Recommender.suggest(titles, listOf(seen(5), seen(10), seen(15)), setOf("movie:20"), now)
        val keys = (s.items + s.similar).map { it.title.key }
        assertEquals(keys.size, keys.toSet().size)
        assertTrue(keys.none { it in setOf("movie:5", "movie:10", "movie:15", "movie:20") })
    }

    @Test fun claimsNothingPersonalTooEarly() {
        val s = Recommender.suggest(titles, listOf(seen(5)), emptySet(), now)
        assertFalse(s.personal)
        assertNull(s.seed)
        assertEquals(20, s.items.size)
        assertFalse(Recommender.suggest(titles, emptyList(), emptySet(), now).personal)
    }

    @Test fun ancientHistoryDoesNotBreakAnything() {
        val s = Recommender.suggest(titles, listOf(Signal("movie:5", 1.0, 0), Signal("movie:6", 1.0, 0), Signal("movie:7", 1.0, 0)), emptySet(), now)
        assertFalse(s.personal)
        assertTrue(s.items.isNotEmpty())
    }

    @Test fun broadCategoriesProveNothing() {
        val same = (1..100).map { movie(it, "alles") }
        val s = Recommender.suggest(same, listOf(seen(1), seen(2), seen(3)), emptySet(), now)
        assertTrue((s.items + s.similar).none { it.reason.startsWith("Weil") })
    }

    @Test fun reasonsMatchWhatMadeTheDifference() {
        val list = titles + movie(201, "x", rating = 9.0) + movie(202, "y", rating = 5.0, added = now - day)
        val s = Recommender.suggest(list, emptyList(), emptySet(), now).items.associateBy { it.title.key }
        assertEquals("Hoch bewertet: 9,0", s.getValue("movie:201").reason)
        assertEquals("Neu bei deinem Anbieter", s.getValue("movie:202").reason)
    }

    @Test fun steadyAllDayAndVaried() {
        val a = Recommender.suggest(titles, emptyList(), emptySet(), now).items.map { it.title.key }
        assertEquals(a, Recommender.suggest(titles, emptyList(), emptySet(), now + 60).items.map { it.title.key })
        val perCategory = Recommender.suggest(titles, emptyList(), emptySet(), now).items.groupBy { it.title.movie!!.categoryIds }
        assertTrue(perCategory.values.all { it.size <= 4 })
    }

    @Test fun copiesOfTheSameFilmCountOnce() {
        fun copy(id: Int, name: String) = Title(Movie(id, name, null, 8.0, 2021, 0, listOf("k0"), "mp4"))
        val s = Recommender.suggest(titles + copy(300, "Dune") + copy(301, "Dune") + copy(302, "Heidi") + copy(303, "Heidi"), listOf(seen(300), seen(5), seen(10)), emptySet(), now)
        val names = (s.items + s.similar).map { it.title.name }
        assertFalse("Dune" in names)
        assertEquals(1, names.count { it == "Heidi" })
    }

    @Test fun tomorrowBringsSomethingElse() {
        val many = (1..300).map { movie(it, "k${it % 30}") }
        fun day(n: Int) = Recommender.suggest(many, emptyList(), emptySet(), now + n * day).items.map { it.title.key }.toSet()
        assertTrue((0..6).all { (day(it) intersect day(it + 1)).size < 10 })
    }

    @Test fun habitsNeedThreeDaysAtTheSameTime() {
        val zone = ZoneId.of("Europe/Zurich")
        fun at(d: Int, h: Int) = ZonedDateTime.of(2026, 6, d, h, 10, 0, 0, zone).toEpochSecond()
        val evening = at(18, 20) // Donnerstag
        val views = listOf(15, 16, 17).map { ChannelView("zdf", at(it, 19), 1800) } + ChannelView("rtl", at(17, 20), 1800) + ChannelView("rtl", at(17, 20) + 60, 1800) +
            listOf(15, 16, 17).map { ChannelView("arte", at(it, 9), 1800) } + listOf(6, 7, 13).map { ChannelView("vox", at(it, 20), 1800) }
        assertEquals(listOf("zdf"), Recommender.habits(views, evening, zone))
    }
}
