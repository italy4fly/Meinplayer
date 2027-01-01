package app.meinplayer.v4

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.unit.dp
import app.meinplayer.BuildConfig
import app.meinplayer.core.search.Filter
import app.meinplayer.core.search.Genre
import app.meinplayer.core.search.Kind
import app.meinplayer.core.search.Mood
import app.meinplayer.core.search.Sort
import app.meinplayer.showCovers
import app.meinplayer.ui.Screen
import app.meinplayer.ui.Tab
import app.meinplayer.ui.Selection
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeFalse
import org.junit.Test
import org.robolectric.annotation.Config

/** Ein Rundgang durch die neue Suche in jeder Grösse. Nichts ragt seitlich hinaus, und alles ist gross genug für den Daumen. */
class FindPicturesTest : FindRobot() {
    private fun tour(size: String, wide: Boolean = false) {
        fun pic(name: String) { settle(); gone("Sucht im Programm"); shot("suche-$name-$size"); fits(name) }
        fun sheet(name: String) { settle(); sheetShot("suche-$name-$size") }
        server.rich = true; server.scenes = true; server.showCovers(ui.activity); begin(wide); learn(1, 2, 2007)
        main { graph.user.dismiss("willkommen"); graph.user.introSeen(); listOf("Michael Herbig", "Tatort", "Komödie").forEach(graph.reminders::searched) }
        toSearch(); shows("Wonach ist dir?"); pic("01-leer"); until { runCatching { reach("Kommt im Fernsehen") }.isSuccess }; pic("01b-leer-unten")
        type("her"); shows("Michael Herbig"); pic("02-vorschlaege")
        clickFirst("Michael Herbig"); shows("Mit Michael Herbig"); gone("Herr der Ringe"); pic("03-person")
        type("hary poter"); gone("Mit Michael Herbig"); shows("Meintest du"); main { nav.suggesting = false }; pic("04-meintest")
        type("Komödie"); gone("Meintest du"); shows("Filme"); main { nav.suggesting = false }; pic("05-genre")
        click("Filtern und sortieren"); shows("Zeit"); sheet("06-blatt")
        main { nav.wish = Selection(Filter(kinds = setOf(Kind.MOVIE), years = 2000..2009), Sort.RATING) }; shows("Zurücksetzen"); sheet("07-blatt-gewaehlt")
        // Auch die Zahl im gewählten Filter steht dunkel auf Blau.
        legible(hasContentDescription("Titel", substring = true) and hasAnyAncestor(isSelected()), Color(0xFF4A8FE7))
        click("zeigen"); shows("Filme  ·"); pic("08-raster")
        main { nav.wish = Selection(Filter(genres = setOf(Genre.WESTERN), years = 2010..2019)) }; shows("bleibt nichts übrig"); pic("09-leer-durch-filter")
        main { nav.wish = Selection() }; type("xyzxyz"); shows("Nichts gefunden"); pic("10-nichts")
        main { nav.reset(); nav.select(Tab.MOVIES) }; shows("Alle"); pic("11-filme")
        main { nav.movieWish = Selection(Filter(genres = setOf(Genre.COMEDY)), Sort.RATING) }; shows("Komödie entfernen"); pic("12-filme-gefiltert")
        main { nav.open(Screen.MovieDetail(1)) }; until { graph.repository.knownMovie(1) != null }; settle(); if (!wide) { reach("Regie"); lift() }; shows("Regie"); pic("13-titel")
        clickFirst("Christian Tramitz"); shows("3 Titel bekannt"); pic("14-person-seite")
        main { nav.select(Tab.HOME) }; until { nav.themes != null }; settle(); reach("Neu und gut bewertet"); pic("15-start-reihen")
    }
    /** Der Satz zu den Filmen, die fehlen: unter der Reihe, ohne einen einzigen Film, auf der leeren Seite und unter der Liste. */
    private fun note(size: String, wide: Boolean = false) {
        fun pic(name: String) { settle(); shot("suche-$name-$size"); fits(name) }
        server.rich = true; server.genreless = true; server.sad = true; server.scenes = true; server.showCovers(ui.activity); begin(wide); main { graph.user.dismiss("willkommen"); graph.user.introSeen() }
        toSearch(); main { nav.wish = Selection(Filter(moods = setOf(Mood.FUNNY))) }; shows("kennt die App das Genre"); pic("16-stimmung")
        main { nav.wish = Selection(Filter(kinds = setOf(Kind.MOVIE), genres = setOf(Genre.WESTERN))) }; shows("Filme  ·"); pic("17-raster")
        main { nav.wish = Selection(Filter(genres = setOf(Genre.REALITY))) }; shows("bleibt nichts übrig"); pic("18-nichts-uebrig")
        main { nav.movieWish = Selection(Filter(genres = setOf(Genre.WESTERN)), Sort.NEW); nav.select(Tab.MOVIES) }; shows("Western entfernen"); pic("19-liste")
        toSearch(); main { nav.wish = Selection(Filter(moods = setOf(Mood.TOUCHING))) }; shows("an der Beschreibung"); pic("20-mitfuehlen")
    }
    private fun fits(name: String) {
        val w = ui.onAllNodes(isRoot()).onFirst().getUnclippedBoundsInRoot().right
        val all = ui.onAllNodes(hasClickAction()); repeat(all.fetchSemanticsNodes().size) { i -> all[i].getUnclippedBoundsInRoot().let { b -> assertTrue("$name: $b ist breiter als $w", b.right - b.left <= w) } }
    }

    private fun handy() = assumeFalse("Nur mit der App für Handy und Tablet", BuildConfig.HINGE)
    @Test @Config(qualifiers = "w360dp-h640dp-320dpi") fun small() = tour("360x640")
    @Test @Config(qualifiers = "w360dp-h640dp-320dpi", fontScale = 1.5f) fun smallBig() = tour("360x640-gross")
    @Test @Config(qualifiers = "w430dp-h932dp-320dpi") fun large() = tour("430x932")
    @Test @Config(qualifiers = "w360dp-h640dp-320dpi", fontScale = 1.5f) fun noteSmallBig() = note("360x640-gross")
    @Test @Config(qualifiers = "w430dp-h932dp-320dpi") fun noteLarge() = note("430x932")
    @Test @Config(qualifiers = INSIDE) fun noteInside() = note(if (BuildConfig.HINGE) "fold-offen" else "800x1280", wide = true)
    @Test @Config(qualifiers = INSIDE) fun inside() = tour(if (BuildConfig.HINGE) "fold-offen" else "800x1280", wide = true)
    @Test @Config(qualifiers = INSIDE, fontScale = 1.5f) fun insideBig() = tour(if (BuildConfig.HINGE) "fold-offen-gross" else "800x1280-gross", wide = true)
    @Test @Config(qualifiers = "w960dp-h600dp-land-240dpi") fun tablet() { handy(); tour("960x600", wide = true) }
    @Test @Config(qualifiers = "w1280dp-h800dp-land-240dpi") fun tabletLarge() { handy(); tour("1280x800", wide = true) }
}
