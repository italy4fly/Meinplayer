package app.meinplayer.core

import org.junit.Assert.assertEquals
import org.junit.Test

class GermanFilterTest {
    private fun cat(expected: Language, vararg names: String) = names.forEach { assertEquals(it, expected, GermanFilter.classify(it)) }

    @Test fun germanCategories() = cat(
        Language.GERMAN,
        "DE | SPORT", "|DE| Sky Cinema", "DE: Kinder", "[DE] Filme 2024", "DE ★ DOKU", "GERMANY FHD", "GERMAN MOVIES", "Deutschland",
        "🇩🇪 Vollprogramme", "🇦🇹 ORF", "VOD | DE | Action", "NETFLIX DE", "Filme (DE)", "Deutsche Serien", "D-A-CH Sport", "EU | GERMANY",
        "AT | Austria", "CH: Schweiz", "ALLEMAGNE", "4K UHD - DE", "DE-NETFLIX SERIEN", "DE SPORT HD", "Österreich", "ÖSTERREICH", "Kinder",
        "GER - Amazon Prime", "Deutsch | Neu", "BUNDESLIGA", "VOD | DE ACTION", "4K | DE FILME", "SERIES | DE NETFLIX", "KINOFILME 2024", "NETFLIX SERIEN",
    )

    @Test fun foreignCategories() = cat(
        Language.FOREIGN,
        "FR | FILMS DE NOEL", "ES | PELICULAS DE ACCION", "UK | SPORTS", "TR | SPOR", "EN - Movies", "IT: Cinema", "US| NEWS", "USA NEWS",
        "ENGLISH MOVIES", "NETFLIX TURKISH", "🇫🇷 Cinéma", "PL | BUNDESLIGA", "NL | KINDER", "EX-YU | FILMOVI", "EXYU SPORT", "Arabic Kids",
        "POLSKA", "AR | MBC", "SKY UK", "Movies (EN)", "TÜRKİYE", "Türkisch", "LATINO | CINE DE ACCION", "FR | DE NOEL",
    )

    @Test fun unknownCategories() = cat(Language.UNKNOWN, "NETFLIX", "SPORT PPV", "4K MOVIES", "Café de Flore", "Musica de los 80", "HD", "###", "PELICULAS DE 2024")

    private fun item(name: String, language: Language?, type: ContentType = ContentType.LIVE, rule: CategoryRule = CategoryRule.AUTO) =
        GermanFilter.accepts(name, language?.let { Category("1", "x", "x", it) }, rule, type)

    @Test fun itemsInsideCategories() {
        assertEquals(true, item("RTL HD", Language.GERMAN))
        assertEquals("fremder Sender in deutscher Kategorie", false, item("TR: TRT 1", Language.GERMAN))
        assertEquals("deutscher Sender in Sammelkategorie", true, item("DE: Sky Sport 1", Language.UNKNOWN))
        assertEquals("bekannter Sender ohne Kennung", true, item("ZDF HD", Language.UNKNOWN))
        assertEquals(true, item("Sat.1 FHD", Language.UNKNOWN))
        for (n in listOf("GERMANY: RTL", "DE RTL HD", "MTV DE HD", "HISTORY DE HD")) assertEquals(n, true, item(n, Language.UNKNOWN))
        for (n in listOf("BR-Fernsehen HD", "HR-Fernsehen HD", "BR | Fernsehen")) assertEquals(n, true, item(n, Language.GERMAN))
        assertEquals(false, item("BR: Globo", Language.GERMAN))
        assertEquals(false, item("CNN", Language.UNKNOWN))
        assertEquals(false, item("RTL 4", Language.UNKNOWN))
        assertEquals(false, item("CNN", Language.FOREIGN))
        assertEquals("Westschweiz ist nicht deutsch", false, item("CH: RTS 1 HD", Language.GERMAN))
        assertEquals(true, item("CH: SRF 1 HD", Language.GERMAN))
    }

    @Test fun movieTitlesThatLookLikeCountryCodes() {
        for (t in listOf("Es: Kapitel 2", "IT: Chapter Two", "US - Wir", "No - Adios", "In: Time"))
            assertEquals(t, true, item(t, Language.GERMAN, ContentType.MOVIE))
        assertEquals(false, item("Der Untergang", Language.FOREIGN, ContentType.MOVIE))
        assertEquals(true, item("DE - Der Untergang", Language.UNKNOWN, ContentType.MOVIE))
        assertEquals(false, item("The Matrix", Language.UNKNOWN, ContentType.MOVIE))
    }

    @Test fun userRulesWin() {
        assertEquals(true, item("CNN", Language.FOREIGN, rule = CategoryRule.SHOW))
        assertEquals(false, item("DE: ZDF", Language.GERMAN, rule = CategoryRule.HIDE))
    }

    @Test fun adult() {
        for (n in listOf("DE | XXX", "Erwachsene", "FOR ADULTS", "18+ Filme", "ADULT", "DE | Erotikfilme", "DE | PORNOS", "DE | FSK18", "FILME AB 18")) assertEquals(n, true, GermanFilter.isAdult(n))
        for (n in listOf("DE | FSK 18 frei", "Young Adultery", "Sex and the City", "Action 2018", "DE: Adult Swim HD", "ab 1800", "DE: Sky Sport Event ab 18:30 Uhr", "DAZN Event ab 18 Uhr", "Live ab 18.30")) assertEquals(n, false, GermanFilter.isAdult(n))
    }
}
