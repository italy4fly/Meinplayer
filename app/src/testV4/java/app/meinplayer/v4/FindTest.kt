package app.meinplayer.v4

import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import app.meinplayer.BuildConfig
import app.meinplayer.AppRobot
import app.meinplayer.Graph
import app.meinplayer.core.Grant
import app.meinplayer.core.KidsAccess
import app.meinplayer.core.search.Filter
import app.meinplayer.core.search.Genre
import app.meinplayer.core.search.Kind
import app.meinplayer.core.search.Mood
import app.meinplayer.core.search.Sort
import app.meinplayer.data.Keys
import app.meinplayer.data.Progress
import app.meinplayer.ui.Screen
import app.meinplayer.ui.Selection
import app.meinplayer.ui.Tab
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.robolectric.annotation.Config

/** Die neue Suche, wie man sie bedient: tippen, wählen, eingrenzen, zurückkommen. */
@Config(sdk = [35], qualifiers = OUTSIDE)
class FindTest : FindRobot() {
    private fun recent() = graph.reminders.notes.value.let { it.searches[it.active].orEmpty() }
    private fun field() = ui.onNode(hasSetTextAction()).fetchSemanticsNode().config[androidx.compose.ui.semantics.SemanticsProperties.EditableText].text

    @Test fun `ein Vorschlag führt weiter, zum Titel gleich auf seine Seite, zur Person zu ihren Filmen`() {
        begin(); learn(1); type("her"); shows("1 Titel")
        clickFirst("Michael Herbig"); assertEquals("Michael Herbig", field()); shows("Mit Michael Herbig"); gone("1 Titel"); assertEquals(listOf("Michael Herbig"), recent())
        shows("weiss die App erst bei einem Titel")
        type("lola"); shows("1998"); clickFirst("Lola rennt"); until { nav.stack.lastOrNull() is Screen.MovieDetail }
        back(); shows("lola"); assertEquals("lola", nav.query)
    }

    @Test fun `ein Tippfehler findet trotzdem etwas, und ein Tipp übernimmt die richtige Schreibweise`() {
        begin(); type("nosfertu"); shows("Meintest du"); clickFirst("Meintest du"); assertEquals("Nosferatu", field()); gone("Meintest du"); shows("Nosferatu")
    }

    @Test fun `Eingrenzen mit einem Tipp, sichtbar und mit einem Tipp wieder weg`() {
        server.rich = true; begin(); type("komödie"); shows("Alle"); main { nav.suggesting = false }
        click("Filtern und sortieren"); shows("Aus welcher Zeit"); click("Liebe"); shows("Zurücksetzen"); click("Bewertung"); click("zeigen"); gone("Aus welcher Zeit")
        assertEquals(Selection(Filter(genres = setOf(Genre.ROMANCE)), Sort.RATING), nav.wish); shows("Liebe entfernen"); shows("Nach Bewertung entfernen")
        click("Liebe entfernen"); assertEquals(Selection(sort = Sort.RATING), nav.wish); gone("Liebe entfernen")
        click("Filtern und sortieren"); click("Zurücksetzen"); assertEquals(Selection(), nav.wish); back(); assertEquals("komödie", nav.query)
    }

    @Test fun `die Zahl auf dem Knopf stimmt mit dem überein, was danach dasteht`() {
        server.rich = true; begin(); type("komödie"); shows("Alle"); click("Filtern und sortieren"); shows("Aus welcher Zeit")
        val genre = words().zipWithNext().first { (a, b) -> a == "Liebe" && b.toIntOrNull() != null }.second
        click("Liebe"); shows("$genre Titel zeigen")
    }

    @Test fun `bleibt nichts übrig, führt ein Tipp wieder hinaus`() {
        server.rich = true; begin(); type("boot"); shows("Das Boot"); main { nav.wish = Selection(Filter(years = 2010..2019)) }
        shows("Mit diesen Filtern bleibt nichts übrig"); assertFalse(seen("Nichts gefunden")); click("Ohne „2010er Jahre“"); shows("Das Boot"); assertEquals(Selection(), nav.wish)
        type("xyzxyz"); shows("Nichts gefunden für „xyzxyz“"); click("Lieber stöbern"); shows("Wonach ist dir?"); assertEquals("", nav.query)
    }

    @Test fun `ein Filter von vorhin lässt die Seite bei einer neuen Suche nicht einfach leer`() {
        begin(); type("boot"); shows("Das Boot"); main { nav.wish = Selection(Filter(kinds = setOf(Kind.MOVIE)), Sort.RATING) }
        type("tagesschau"); shows("Nichts gefunden für „tagesschau“"); click("Überall suchen"); shows("Im Fernsehen"); assertEquals(Selection(sort = Sort.RATING), nav.wish)
    }

    @Test fun `was nichts wegliesse, steht nicht zur Wahl`() {
        begin(); type("boot"); shows("Das Boot"); click("Filtern und sortieren"); shows("nichts einzugrenzen"); assertFalse(seen("von 10")); click("zeigen"); gone("nichts einzugrenzen"); settle()
    }

    @Test fun `was im Fernsehen kommt, gehört dazu, solange nach nichts gefiltert wird, das es dort nicht gibt`() {
        begin(); type("tatort"); shows("Im Fernsehen"); shows("Tatort: Das Haus am See"); gone("Sucht im Programm"); gone("Nichts gefunden")
        main { nav.wish = Selection(Filter(genres = setOf(Genre.CRIME))) }; gone("Tatort: Das Haus am See")
        main { nav.wish = Selection() }; type("rtl"); shows("Sender"); assertTrue(words().toString(), "RTL" in words())
    }

    @Test fun `eine Stimmung genügt, ganz ohne Tippen`() {
        server.rich = true; begin(); toSearch(); shows("Wonach ist dir?"); clickFirst("Zum Lachen"); assertEquals(Selection(Filter(moods = setOf(Mood.FUNNY))), nav.wish)
        shows("Zum Lachen entfernen"); shows("Alle"); click("Zum Lachen entfernen"); shows("Wonach ist dir?")
    }

    /** So war es bis 4.7: Nennt der Anbieter kein Genre, standen zu jeder Stimmung nur Serien da. */
    @Test fun `auch ohne ein Genre vom Anbieter gibt es Filme zum Lachen, ohne ihn etwas zu fragen, und was fehlt, steht dabei`() {
        server.rich = true; server.genreless = true; begin(); assertTrue(graph.repository.library.value!!.movies.all { it.genre == null })
        val before = server.requests.size; toSearch(); shows("Wonach ist dir?"); clickFirst("Zum Lachen"); shows("Filme"); shows("Filmen kennt die App das Genre noch nicht"); shows("Sie fehlen darum hier.")
        val found = nav.finds(); assertTrue("$found", found.size > 5 && "Der Schuh des Manitu" in found); settle()
        assertEquals("Keine einzige Nachfrage", emptyList<String>(), server.requests.drop(before).filter { "get_vod_info" in it || "get_series_info" in it })
        assertTrue("Am Film selbst bleibt es offen", graph.repository.library.value!!.movies.all { it.genre == null }); assertEquals(0, finder.known)
        main { nav.wish = Selection(Filter(kinds = setOf(Kind.MOVIE))) }; shows("Filme  ·"); assertFalse("Ohne Genre im Filter fehlt nichts", seen("kennt die App das Genre"))
        main { nav.wish = Selection(Filter(kinds = setOf(Kind.SERIES), genres = setOf(Genre.DRAMA))) }; shows("Serien  ·"); assertFalse("Bei Serien geht es nicht um Filme", seen("kennt die App das Genre"))
        main { nav.wish = Selection(Filter(genres = setOf(Genre.REALITY))) }; shows("bleibt nichts übrig"); shows("kennt die App das Genre noch nicht")
        // In der Filmliste steht es unter dem letzten Film.
        main { nav.movieWish = Selection(Filter(genres = setOf(Genre.WESTERN)), Sort.NEW); nav.select(Tab.MOVIES) }; shows("Western entfernen"); reach("Filmen kennt die App das Genre noch nicht")
    }

    /** Kein Genre verrät, was traurig ist, nur die Beschreibung, und die nennt der Anbieter bei Filmen erst auf Nachfrage. */
    @Test fun `zum Mitfühlen sagt den wahren Grund, warum keine Filme da sind`() {
        server.rich = true; server.sad = true; begin(); main { nav.wish = Selection(Filter(moods = setOf(Mood.TOUCHING))) }; toSearch()
        shows("Serien"); shows("Noch kein Film dazu bekannt. Das erkennt die App an der Beschreibung. Bei Filmen kennt sie die erst nach und nach."); assertFalse(seen("das Genre noch nicht"))
        main { nav.wish = Selection(Filter(moods = setOf(Mood.TOUCHING), kinds = setOf(Kind.MOVIE))) }; shows("bleibt nichts übrig"); shows("Das erkennt die App an der Beschreibung."); assertFalse(seen("das Genre noch nicht"))
        main { nav.wish = Selection(Filter(moods = setOf(Mood.TOUCHING), kinds = setOf(Kind.SERIES))) }; shows("Serien  ·"); assertFalse("Bei Serien geht es nicht um Filme", seen("an der Beschreibung"))
        main { nav.wish = Selection(); nav.movieWish = Selection(Filter(moods = setOf(Mood.TOUCHING)), Sort.NEW); nav.select(Tab.MOVIES) }; shows("bleibt nichts übrig"); shows("Das erkennt die App an der Beschreibung.")
        main { nav.movieWish = Selection(sort = Sort.NEW); nav.seriesWish = Selection(Filter(moods = setOf(Mood.TOUCHING)), Sort.NEW); nav.select(Tab.SERIES) }; shows("Zum Mitfühlen entfernen"); settle(); assertFalse(seen("an der Beschreibung"))
    }

    @Test fun `Drehen, Aufklappen und ein Titel dazwischen ändern nichts an der Suche`() {
        server.rich = true; begin(); type("komödie"); shows("Alle"); main { nav.suggesting = false; nav.wish = Selection(Filter(kinds = setOf(Kind.MOVIE), genres = setOf(Genre.ROMANCE)), Sort.RATING) }
        shows("Filme  ·"); val wish = nav.wish; val first = nav.finds()
        for (size in listOf(ACROSS, INSIDE, OUTSIDE)) { turn(size); if (size == INSIDE && BuildConfig.HINGE) flat(); assertEquals("komödie", field()); assertEquals(wish, nav.wish); shows("Filme  ·"); assertEquals(first, nav.finds()) }
        clickFirst("Tatsächlich"); until { nav.stack.isNotEmpty() }; turn(ACROSS); back(); assertEquals("komödie", field()); shows("Filme  ·"); assertEquals(first, nav.finds())
    }
    private fun app.meinplayer.ui.NavViewModel.finds() = (kept["suche"] as app.meinplayer.ui.Finds).movies.map { it.name }

    @Test fun `das Filterblatt bleibt beim Drehen offen`() {
        server.rich = true; begin(); type("komödie"); shows("Alle"); click("Filtern und sortieren"); shows("Sortieren"); turn(ACROSS); shows("Sortieren"); assertTrue(ui.onAllNodes(isDialog()).fetchSemanticsNodes().isNotEmpty())
    }

    @Test fun `die Filmliste lässt sich am gleichen Ort eingrenzen und merkt es sich`() {
        server.rich = true; begin(); main { nav.select(Tab.MOVIES) }; shows("Filtern und sortieren"); assertTrue("Ohne Filter wird nichts gerechnet", nav.kept.isEmpty())
        click("Filtern und sortieren"); shows("Stimmung"); clickFirst("weitere"); click("Western"); click("zeigen"); shows("Western entfernen"); gone("Barbie")
        main { nav.select(Tab.SERIES) }; assertFalse(seen("Western entfernen")); main { nav.select(Tab.MOVIES) }; shows("Western entfernen")
        main { nav.movieCategory = "23" }; shows("bleibt nichts übrig"); click("Zurücksetzen"); gone("bleibt nichts übrig"); reach("Das Sams"); assertEquals(Selection(sort = Sort.NEW), nav.movieWish)
    }

    @Test fun `eine Person auf der Titelseite führt zu ihren anderen Titeln und zurück`() {
        begin(); learn(1, 2); main { nav.open(Screen.MovieDetail(1)) }; until { graph.repository.knownMovie(1) != null }; settle(); reach("Christian Tramitz"); clickFirst("Christian Tramitz")
        until { nav.stack.last() == Screen.Person("Christian Tramitz") }; shows("2 Titel bekannt"); shows("weiss die App erst bei 2 Titeln"); clickFirst("Das Boot"); until { nav.stack.last() == Screen.MovieDetail(2) }
        back(); shows("2 Titel bekannt"); back(); until { nav.stack.last() == Screen.MovieDetail(1) }
    }

    @Test fun `Themenreihen stehen unter Weiterschauen, höchstens drei, und lassen sich abwählen`() {
        server.rich = true; begin(); main { graph.user.dismiss("willkommen"); graph.user.saveProgress(Keys.movie(2), Progress(3_000_000, 8_000_000, 2)) }
        shows("Weiterschauen"); until { nav.themes != null }; settle()
        val top = ui.onAllNodesWithText("Weiterschauen").onFirst().getUnclippedBoundsInRoot().top
        assertTrue("Weiterschauen bleibt oben", top.value < TALL / 2f + 200)
        val rows = nav.themes!!.rows(graph.repository.library.value!!, graph.user.data.value); assertTrue(rows.isNotEmpty())
        reach(rows[0].title); assertTrue(!seen("Weiterschauen") || ui.onAllNodesWithText("Weiterschauen").onFirst().getUnclippedBoundsInRoot().top < ui.onAllNodesWithText(rows[0].title).onFirst().getUnclippedBoundsInRoot().top)
        val gone = rows[0].titles[0]; main { graph.user.dismiss(gone.key) }
        assertFalse(gone.key in nav.themes!!.rows(graph.repository.library.value!!, graph.user.data.value).flatMap { r -> r.titles.map { it.key } })
        // Am Untertitel erkannt: „Für die ganze Familie“ heisst auch der Hinweis auf die Profile.
        reach(rows[0].note); rows.drop(3).forEach { r -> assertTrue("${r.title} ist zu viel", runCatching { reach(r.note) }.isFailure) }
    }

    @Test fun `ein Kind sieht nirgends etwas, das nicht freigegeben ist`() {
        server.rich = true; begin(); learn(1, 51, 2007); main { graph.reminders.searched("Tatort"); graph.user.addProfile("Mia", 1, true) }
        toSearch(); type("her"); shows("Michael Herbig"); main { nav.wish = Selection(Filter(genres = setOf(Genre.COMEDY))) }
        val kid = graph.user.family.value.profiles.first { it.child }
        main { graph.user.editProfile(kid.id) { it.copy(access = KidsAccess(categories = listOf(Grant("MOVIE:23", "DE | KINDERFILME")), confirmed = true)) }; nav.reset(); graph.switchProfile(kid.id) }
        until { graph.repository.library.value?.profileId == kid.id && graph.repository.library.value!!.movies.isNotEmpty() }
        val allowed = graph.repository.library.value!!.movies.map { it.name }.toSet(); val banned = listOf("Herbig", "Manitu", "Oppenheimer", "Barbie", "Dark", "Tatort", "Das Boot", "Harry")
        fun clean(where: String) { settle(); words().forEach { w -> banned.forEach { assertFalse("$where: $w", it in w) } } }
        toSearch(); assertEquals("", nav.query); assertEquals(Selection(), nav.wish); clean("leere Suche"); assertFalse(seen("Zuletzt gesucht"))
        for (q in listOf("her", "herbig", "bar", "oppen", "dark", "tatort", "2023", "komödie", "gruseln")) { type(q); clean(q) }
        type(""); main { nav.wish = Selection(Filter(genres = setOf(Genre.CRIME))) }; shows("bleibt nichts übrig"); assertFalse("Was die App nicht weiss, ist nichts für Kinder", seen("kennt die App das Genre")); main { nav.wish = Selection() }
        type("sams"); shows("Das Sams"); main { nav.suggesting = false }
        type(""); click("Filtern und sortieren"); shows("Titel zeigen"); assertTrue(words().toString(), await { finder.index(graph.repository.library.value!!) }.everything.size.let { n -> assertTrue(n <= graph.repository.library.value!!.movies.size); "$n Titel zeigen" } in words()); back()
        main { nav.open(Screen.Person("Michael Herbig")) }; shows("noch kein Titel bekannt"); assertFalse(seen("Manitu"))
        main { nav.back(); nav.select(Tab.HOME) }; settle(); until { nav.themes != null }; assertTrue(nav.themes!!.rows(graph.repository.library.value!!, graph.user.data.value).all { r -> r.titles.all { it.name in allowed } }); clean("Startseite")
        type("sams"); shows("Das Sams"); clickFirst("Das Sams"); assertEquals("Für Kinder wird nichts gemerkt", emptyList<String>(), recent())
    }

    @Test fun `was man zuletzt suchte, steht oben und lässt sich löschen`() {
        begin(); main { graph.reminders.searched("Nosferatu") }; toSearch(); shows("Zuletzt gesucht"); click("Nosferatu"); assertEquals("Nosferatu", field()); shows("1922")
        type(""); click("Löschen"); gone("Zuletzt gesucht")
    }

    @Test fun `die Sprache fehlt im Filter, solange es nur eine gibt`() {
        begin(); toSearch(); click("Filtern und sortieren"); shows("Genre"); assertFalse("Sprache" in words()); assertNull(nav.wish.filter.german)
    }
}

/** Ausgeschaltet sieht alles aus wie bisher. */
@Config(sdk = [35], qualifiers = OUTSIDE)
class FindOffTest : AppRobot() {
    @get:Rule(order = -1) val off = object : ExternalResource() { override fun before() { Graph.withSearch = false }; override fun after() { Graph.withSearch = BuildConfig.SEARCH } }
    private val nav get() = androidx.lifecycle.ViewModelProvider(ui.activity)[app.meinplayer.ui.NavViewModel::class.java]
    private fun has(t: String) = ui.onAllNodes(hasText(t, true) or androidx.compose.ui.test.hasContentDescription(t, true)).fetchSemanticsNodes(false).isNotEmpty()

    @Test fun `ohne Schalter bleibt die bisherige Suche, die Listen haben keinen Filter und Namen führen nirgends hin`() {
        server.rich = true; login()
        ui.runOnUiThread { nav.select(Tab.MOVIES) }; until { has("Barbie") }; assertFalse(has("Filtern und sortieren"))
        ui.runOnUiThread { nav.select(Tab.SEARCH) }; ui.waitForIdle(); assertFalse(has("Wonach ist dir?")); assertFalse(has("Titel, Person, Genre")); assertFalse(has("Filtern und sortieren"))
        ui.runOnUiThread { nav.open(Screen.MovieDetail(1)) }; until { graph.repository.knownMovie(1) != null }; until { has("Christian Tramitz") }
        assertTrue(ui.onAllNodes(hasText("Christian Tramitz") and androidx.compose.ui.test.hasClickAction()).fetchSemanticsNodes(false).isEmpty())
        ui.runOnUiThread { nav.select(Tab.HOME) }; ui.waitForIdle(); assertNull(nav.themes); assertTrue(nav.kept.isEmpty())
    }
}
