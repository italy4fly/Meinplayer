package app.meinplayer.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId
import java.time.ZonedDateTime

class KidsPolicyTest {
    private fun cat(id: String, raw: String, adult: Boolean = false) = Category(id, raw, raw, Language.GERMAN, adult)
    private fun movie(id: Int, name: String, cat: String, adult: Boolean = false, genre: String? = null) = Movie(id, name, null, null, null, 0, listOf(cat), "mp4", adult, genre)
    private fun channel(name: String, cat: String = "1") = LiveChannel(Names.key(name), name, null, 1, listOf(cat), listOf(LiveVariant(1, name, Quality.HD)))
    private val kids = cat("23", "DE | KINDERFILME")
    private val catalog = Catalog(
        liveCategories = listOf(cat("1", "DE | VOLLPROGRAMM"), cat("2", "DE | XXX", adult = true)),
        movieCategories = listOf(kids, cat("24", "DE | HORROR KIDS"), cat("25", "DE | DRAMA")),
        channels = listOf(channel("KiKA"), channel("Super RTL"), channel("RTL")),
    )
    private val open = KidsAccess().withCategory(ContentType.MOVIE, kids, true)

    @Test fun closedByDefault() {
        val p = KidsPolicy(KidsAccess(), catalog)
        assertFalse(p.allows(movie(1, "Das Sams", "23")))
        assertFalse(p.allows(channel("KiKA")))
    }

    @Test fun approvedCategoryOpensItsTitlesExceptDoubtfulOnes() {
        val p = KidsPolicy(open, catalog)
        assertTrue(p.allows(movie(1, "Das Sams", "23")))
        assertFalse(p.allows(movie(2, "Krieg der Knöpfe", "23")))
        assertFalse(p.allows(movie(3, "Irgendwas", "23", genre = "Action, Thriller")))
        assertFalse(p.allows(movie(4, "Irgendwas FSK 16", "23")))
        assertFalse(p.allows(movie(5, "Das Boot", "25")))
        assertFalse(p.allows(movie(6, "Verschoben", "99")))
    }

    @Test fun singleDecisionsWinButNeverForAdultContent() {
        val p = KidsPolicy(open.withItem("movie:2", "Krieg der Knöpfe", true).withItem("movie:1", "Das Sams", false).withItem("movie:7", "Heimlich", true), catalog)
        assertTrue(p.allows(movie(2, "Krieg der Knöpfe", "23")))
        assertFalse(p.allows(movie(1, "Das Sams", "23")))
        assertFalse(p.allows(movie(7, "Heimlich", "23", adult = true)))
        val live = KidsPolicy(KidsAccess().withItem("live:kika", "KiKA", true), catalog)
        assertTrue(live.allows(channel("KiKA")))
        assertFalse(live.allows(channel("KiKA", cat = "2")))
    }

    @Test fun findsHiddenWarnings() {
        for (t in listOf("Der Psychothriller", "Nacht (FSK: 16)", "Nacht FSK-18", "Nacht ab 12", "Krimidinner")) assertTrue(t, KidsPolicy.unsuitable(t))
        for (t in listOf("Mordsspaß im Zoo", "FSK 6", "Die 16 Freunde", "Abenteuer 12")) assertFalse(t, KidsPolicy.unsuitable(t))
    }

    @Test fun looksUpTheGenreOnlyWhereItMatters() {
        val p = KidsPolicy(open.withItem("movie:9", "Einzeln", true), catalog)
        assertTrue(p.needsGenre(movie(1, "Das Sams", "23")))
        assertFalse(p.needsGenre(movie(1, "Das Sams", "23", genre = "")))
        assertFalse(p.needsGenre(movie(9, "Einzeln", "25")))
        assertFalse(p.needsGenre(movie(5, "Das Boot", "25")))
    }

    @Test fun suggestionKeepsEarlierDecisions() {
        val own = KidsAccess().withItem("live:kika", "KiKA", false).withItem("movie:5", "Das Boot", true)
        val p = KidsPolicy(KidsPolicy.suggestion(catalog, own), catalog)
        assertFalse(p.allows(channel("KiKA")))
        assertTrue(p.allows(movie(5, "Das Boot", "25")))
        assertTrue(p.allows(movie(1, "Das Sams", "23")))
    }

    @Test fun reusedNumbersCloseAgain() {
        val p = KidsPolicy(KidsAccess().withItem("movie:2", "Das Sams", true), catalog)
        assertFalse(p.allows(movie(2, "Etwas ganz anderes", "25")))
        val renamed = catalog.copy(movieCategories = listOf(cat("23", "DE | ACTION")))
        assertFalse(KidsPolicy(open, renamed).allows(movie(1, "Das Sams", "23")))
    }

    @Test fun suggestsOnlyTheObvious() {
        val s = KidsPolicy.suggestion(catalog)
        assertEquals(listOf("MOVIE:23"), s.categories.map { it.id })
        assertEquals(listOf("live:kika"), s.allowed.map { it.id })
        assertTrue(KidsPolicy.mightSuit(channel("Super RTL")))
        assertFalse(KidsPolicy.mightSuit(channel("RTL")))
    }

    @Test fun daytimeEndsAtEight() {
        val zone = ZoneId.of("Europe/Zurich")
        fun t(h: Int, m: Int) = ZonedDateTime.of(2026, 3, 29, h, m, 0, 0, zone).toEpochSecond() // Tag der Zeitumstellung
        assertFalse(KidsPolicy.daytime(t(5, 59), zone = zone))
        assertTrue(KidsPolicy.daytime(t(6, 0), zone = zone))
        assertTrue(KidsPolicy.daytime(t(19, 59), zone = zone))
        assertFalse(KidsPolicy.daytime(t(20, 0), zone = zone))
        assertTrue(KidsPolicy.daytime(t(19, 0), t(20, 0), zone))
        assertFalse(KidsPolicy.daytime(t(19, 0), t(20, 15), zone))
    }
}
