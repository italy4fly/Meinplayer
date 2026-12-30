package app.meinplayer.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NamesTest {
    @Test fun channels() {
        val cases = mapOf(
            "DE: RTL HD" to Names.Parsed("RTL", Quality.HD, false),
            "|DE| RTL ᶠᴴᴰ" to Names.Parsed("RTL", Quality.FHD, false),
            "DE ★ ProSiebenᴴᴰ" to Names.Parsed("ProSieben", Quality.HD, false),
            "[DE] Sky Sport Bundesliga 1 UHD HEVC" to Names.Parsed("Sky Sport Bundesliga 1", Quality.UHD, true),
            "DE | SAT.1 (1080p) [RAW]" to Names.Parsed("SAT.1", Quality.FHD, false),
            "ZDF" to Names.Parsed("ZDF", Quality.SD, false),
            "🇩🇪 Das Erste H.265 50fps" to Names.Parsed("Das Erste", Quality.SD, true),
            "DE - VOX HD+" to Names.Parsed("VOX", Quality.HD, false),
            "GER: Deluxe Music" to Names.Parsed("Deluxe Music", Quality.SD, false),
            "DE RTL II HD" to Names.Parsed("RTL II", Quality.HD, false),
        )
        cases.forEach { (raw, expected) -> assertEquals(raw, expected, Names.parseChannel(raw)) }
    }

    @Test fun titles() {
        val cases = mapOf(
            "DE - Der Schuh des Manitu (2001)" to ("Der Schuh des Manitu" to 2001),
            "4K-DE - Dune (2021)" to ("Dune" to 2021),
            "Oppenheimer - 2023" to ("Oppenheimer" to 2023),
            "Heat (1995) (DE)" to ("Heat" to 1995),
            "1917" to ("1917" to null),
            "Blade Runner 2049" to ("Blade Runner 2049" to null),
            "Es: Kapitel 2 [DE]" to ("Es: Kapitel 2" to null),
            "|DE| Dark" to ("Dark" to null),
            "Spider-Man: No Way Home" to ("Spider-Man: No Way Home" to null),
            "Der Junge muss an die frische Luft" to ("Der Junge muss an die frische Luft" to null),
            "D-Tox (2002)" to ("D-Tox" to 2002),
            "At-Home" to ("At-Home" to null),
            "Made in China" to ("Made in China" to null),
        )
        cases.forEach { (raw, expected) -> assertEquals(raw, expected, Names.cleanTitle(raw)) }
    }

    @Test fun categories() {
        assertEquals("Sport", Names.cleanCategory("DE | SPORT"))
        assertEquals("Sky Cinema", Names.cleanCategory("|DE| Sky Cinema"))
        assertEquals("Germany", Names.cleanCategory("GERMANY"))
        assertEquals("Netflix Serien", Names.cleanCategory("DE-NETFLIX SERIEN"))
    }

    @Test fun separators() {
        assertTrue(Names.isSeparator("##### GERMANY #####"))
        assertTrue(Names.isSeparator("▬▬▬ DE SPORT ▬▬▬"))
        assertTrue(Names.isSeparator("----"))
        assertFalse(Names.isSeparator("DE: RTL HD"))
        assertFalse(Names.isSeparator("3+"))
    }

    @Test fun search() = assertEquals("uber strasse creme", Names.searchable("Über Straße Crème"))

    @Test fun grouping() {
        fun raw(id: Int, name: String, cat: String, archive: Int = 0) = RawLive(id, name, null, id, listOf(cat), archive, false)
        val result = ChannelGrouping.group(
            listOf(
                raw(9, "### DE ###", "1"), raw(1, "DE: RTL HD", "1"), raw(2, "DE: RTL UHD HEVC", "2"), raw(3, "DE: RTL FHD", "1", 7),
                raw(4, "DE: RTL II HD", "1"), raw(5, "DE: Sky Sport 1 HD", "1"), raw(6, "DE: Sky Sport 2 HD", "1"),
            ),
        )
        assertEquals(listOf("RTL", "RTL II", "Sky Sport 1", "Sky Sport 2"), result.map { it.name })
        assertEquals(listOf(2, 3, 1), result[0].variants.map { it.streamId })
        assertEquals(listOf("1", "2"), result[0].categoryIds)
        assertEquals(3, result[0].archive?.streamId)

        val borders = ChannelGrouping.group(
            listOf(raw(1, "DE: Sky Sport 1 HD", "1"), raw(2, "AT: Sky Sport 1 FHD", "1"), raw(3, "DE: ORF 1", "1"), raw(4, "AT: ORF 1 HD", "1"), raw(5, "CH: SRF 1", "1")),
        )
        assertEquals(listOf("Sky Sport 1", "Sky Sport 1 (AT)", "ORF 1", "SRF 1"), borders.map { it.name })
        val merged = ChannelGrouping.group(listOf(raw(1, "DE: RTL HD", "1"), raw(2, "CH: RTL HD", "1"), raw(3, "RTL CH FHD", "1")))
        assertEquals(setOf(1, 2, 3), merged.flatMap { c -> c.variants.map { it.streamId } }.toSet())
        assertEquals(merged.size, merged.map { it.key }.distinct().size)
        assertEquals(listOf("skysport1", "skysport1at", "orf1", "srf1"), borders.map { it.key })
    }

    @Test fun sameFilmInAnotherQuality() {
        assertEquals(Quality.UHD, Names.quality("DE - Das Boot 4K (1981)")); assertEquals(Quality.HD, Names.quality("DE: Das Boot HD")); assertNull(Names.quality("DE - Das Boot (1981)")); assertNull(Names.quality("Das Sams"))
        assertEquals(Names.film("Das Boot"), Names.film("Das Boot 4K")); assertTrue(Names.film("Das Boot") != Names.film("Das Boot 2")); assertTrue(Names.film("4K").isNotBlank())
    }
}
