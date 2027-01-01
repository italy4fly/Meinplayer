package app.meinplayer.tv

import android.view.KeyEvent
import androidx.compose.ui.test.onAllNodesWithText
import androidx.lifecycle.ViewModelProvider
import app.meinplayer.BuildConfig
import app.meinplayer.Finder
import app.meinplayer.Graph
import app.meinplayer.core.Grant
import app.meinplayer.core.KidsAccess
import app.meinplayer.core.ProgramGuide
import app.meinplayer.core.search.Collector
import app.meinplayer.core.search.Filter
import app.meinplayer.core.search.Genre
import app.meinplayer.core.search.Mood
import app.meinplayer.core.search.Sort
import app.meinplayer.downloads.Net
import app.meinplayer.downloads.nets
import app.meinplayer.showCovers
import app.meinplayer.ui.NavViewModel
import app.meinplayer.ui.Screen
import app.meinplayer.ui.Selection
import app.meinplayer.ui.Tab
import java.util.concurrent.CountDownLatch
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.robolectric.shadows.ShadowDialog

/** Die neue Suche am Fernseher, bedient nur mit den Tasten der Fernbedienung. */
class TvFindTest : TvRobot() {
    override val guides get() = listOf(ProgramGuide.Feed(server.guide, "DE"))
    @get:Rule(order = -1) val on = object : ExternalResource() {
        override fun before() { Graph.withSearch = true; Graph.netFactory = { MutableStateFlow(Net(true, wifi = true, metered = false)) }; Finder.collectorFactory = { s, next, ask -> Collector(s, next, ask, perDay = 0) } }
        override fun after() { Graph.withSearch = BuildConfig.SEARCH; Graph.netFactory = ::nets; Finder.collectorFactory = { s, next, ask -> Collector(s, next, ask) } }
    }
    private val nav get() = ViewModelProvider(ui.activity)[NavViewModel::class.java]
    private val dialog get() = ShadowDialog.getLatestDialog()?.isShowing == true
    private fun begin(vararg known: Int) {
        server.rich = true; server.guideTitles = listOf("Tatort: Das Haus am See", "Tagesschau", "Der Bergdoktor", "Quiz am Abend"); server.showCovers(ui.activity); login()
        until("Programm geladen") { graph.repository.programGuide.state.value.let { it.loadedAt > 0 && !it.loading } }
        known.forEach { id -> val j = graph.scope.async { graph.repository.movieDetails(id) }; until("Titelseite $id") { j.isCompleted } }; until("gelernt") { graph.finder!!.known >= known.size }
    }
    private fun main(block: () -> Unit) { ui.runOnUiThread(block); ui.waitForIdle() }
    private fun search(text: String = "") { until("Fokus") { focus().isNotEmpty() }; left(8); down(4); focusOn("Suche"); ok(); focusOn("A"); if (text.isNotEmpty()) type(text) }
    private fun across() = until("rechts von den Tasten") { if (focus().substringBefore(" ").let { it.length > 1 && it !in setOf("Leerzeichen", "Löschen", "Alles") }) true else { right(); false } }
    private fun erase(n: Int) = repeat(n) { press(KeyEvent.KEYCODE_DEL) }

    @Test fun suggestionsAreOneStepAway() {
        begin(1, 2); search("her"); see("Michael Herbig"); pause(); shot("find-02-vorschlaege")
        // Von jeder Taste aus führt der Weg nach rechts auf den ersten Vorschlag.
        across(); focusOn("Fürs Herz"); left(); down(3); across(); focusOn("Fürs Herz")
        until("auf der Person") { if ("Michael Herbig" in focus()) true else { right(); false } }; ok()
        until("übernommen") { nav.query == "Michael Herbig" }; until("auf dem ersten Treffer") { focus().isNotEmpty() && "Michael Herbig" !in focus().substringBefore("Mit ") && focus() != "A A" }; see("Mit Michael Herbig"); pause(); shot("find-03-person")
        assertEquals("Michael Herbig", graph.reminders.notes.value.let { it.searches[it.active].orEmpty() }.first())
        // Ein Titel führt gleich auf seine Seite, und Zurück wieder auf denselben Knopf.
        main { nav.query = "lola" }; until("Vorschlag") { sees("Lola rennt") }; pause(); left(8); right(); across(); focusOn("Lola rennt"); ok()
        until("Titelseite") { nav.stack.lastOrNull() is Screen.MovieDetail }; focusOn("Abspielen"); back(); focusOn("Lola rennt"); assertEquals("lola", nav.query)
    }

    @Test fun meantAndResults() {
        begin(); search("hary poter"); see("Meintest du „Harry Potter“?"); pause(); shot("find-04-meintest")
        across(); focusOn("Meintest du"); down(); focusOn("Filtern"); down(); focusOn("Harry Potter"); val card = focus(); ok()
        until("Titelseite") { nav.stack.lastOrNull() is Screen.MovieDetail }; focusOn("Abspielen"); back(); focusOn(card); assertEquals("hary poter", nav.query)
        up(2); focusOn("Meintest du"); ok(); until("übernommen") { nav.query == "Harry Potter" }; until("Fokus bleibt bei den Treffern") { focus().isNotEmpty() && focus() != "A A" }
    }

    @Test fun filterWithFourArrows() {
        begin(); search(); main { nav.query = "komödie" }; see("Filme"); across(); until("Filterknopf") { if ("Filtern" in focus()) true else { down(); false } }; ok()
        until("Blatt") { dialog }; see("Aus welcher Zeit"); focusOn("zeigen"); pause(); shot("find-05-filter")
        until("Genre") { if (focus().startsWith("Genre")) true else { up(); false } }; ok(); see("Mehrere sind möglich"); until("Liebe") { if (focus().startsWith("Liebe")) true else { down(); false } }; ok()
        assertEquals(setOf(Genre.ROMANCE), nav.wish.filter.genres); pause(); shot("find-06-genre"); assertTrue("Die Auswahl bleibt, wo sie war: ${focus()}", focus().startsWith("Liebe"))
        // Zurück führt erst zur Übersicht, dann hinaus.
        back(); focusOn("Genre"); assertTrue(dialog); until("Sortieren") { if (focus().startsWith("Sortieren")) true else { up(); false } }; ok(); until("Bewertung") { if (focus().startsWith("Bewertung")) true else { down(); false } }; ok()
        focusOn("Sortieren"); assertEquals(Sort.RATING, nav.wish.sort); until("fertig") { if ("zeigen" in focus()) true else { if ("Zurücksetzen" in focus()) left() else down(); false } }; pause(); shot("find-07-gewaehlt"); ok(); until("zu") { !dialog }
        focusOn("Filtern"); see("Nach Bewertung"); pause(); shot("find-08-gefiltert")
        // Rechts vom Knopf steht, was eingestellt ist: OK nimmt es weg, und der Fokus geht nicht verloren.
        right(); focusOn("Liebe"); ok(); until("weg") { nav.wish.filter.active == 0 }; until("Fokus bleibt bei den Treffern") { focus().isNotEmpty() && focus() != "A A" }
    }

    @Test fun nothingLeftHasAWayOut() {
        begin(); search("boot"); see("Das Boot"); main { nav.wish = Selection(Filter(years = 2010..2019)) }; see("Mit diesen Filtern bleibt nichts übrig"); pause(); shot("find-09-leer")
        across(); until("Ausweg") { if ("Ohne „2010er Jahre“" in focus()) true else { down(); false } }; ok(); see("Das Boot"); assertEquals(Selection(), nav.wish); until("Fokus bleibt bei den Treffern") { focus().isNotEmpty() && focus() != "A A" }
        left(8); right(); until("Tasten") { focus().isNotEmpty() }; main { nav.query = "xyxyxy" }; see("Nichts gefunden für „xyxyxy“"); until("Fokus") { focus().isNotEmpty() }; pause(); shot("find-10-nichts")
    }

    @Test fun inspirationBeforeTyping() {
        begin(); main { graph.reminders.searched("Tatort"); graph.reminders.searched("Harry Potter") }; search(); see("Zuletzt gesucht"); see("Wonach ist dir?"); until("Reihen") { nav.themes != null }; pause(); shot("find-01-leer")
        across(); focusOn("Harry Potter"); down(); focusOn("Zum Lachen"); down(); focusOn("Filtern"); down(); pause(); shot("find-01b-reihe"); val card = focus(); assertTrue(card.isNotEmpty() && "Filtern" !in card)
        ok(); until("Titelseite") { nav.stack.isNotEmpty() }; back(); focusOn(card)
        up(2); focusOn("Zum Lachen"); ok(); see("Filme"); assertEquals(1, nav.wish.filter.moods.size); until("Fokus bleibt bei den Treffern") { focus().isNotEmpty() && focus() != "A A" }
        // Zurück führt von überall wieder in die Leiste und nicht in eine Sackgasse.
        back(); focusOn("Suche")
    }

    /** Nennt der Anbieter kein Genre, hilft das mitgelieferte Verzeichnis. Der Satz dazu steht nur da: Mit den Pfeilen bleibt niemand an ihm hängen. */
    @Test fun moodsKnowFilmsOnTheirOwn() {
        server.genreless = true; begin(); search(); see("Wonach ist dir?"); val before = server.requests.size; across(); focusOn("Zum Lachen"); ok(); see("Filme"); see("Filmen kennt die App das Genre noch nicht"); until("Fokus bleibt bei den Treffern") { focus().isNotEmpty() && focus() != "A A" }; pause(); shot("find-16-stimmung")
        assertTrue(server.requests.drop(before).none { "get_vod_info" in it }); val was = focus(); down(); down(); up(); until("Fokus geht nicht verloren") { focus().isNotEmpty() }; assertTrue(was.isNotEmpty())
        main { nav.wish = Selection(Filter(genres = setOf(Genre.REALITY))) }; see("Mit diesen Filtern bleibt nichts übrig"); see("Sie fehlen darum hier"); pause(); shot("find-17-nichts-uebrig")
        main { nav.movieWish = Selection(Filter(genres = setOf(Genre.WESTERN)), Sort.NEW); nav.select(Tab.MOVIES) }; see("Filmen kennt die App das Genre noch nicht"); until("auf einem Film") { focus().isNotEmpty() }; pause(); shot("find-18-liste")
    }

    /** Kein Genre verrät, was traurig ist, nur die Beschreibung, und die nennt der Anbieter bei Filmen erst auf Nachfrage. */
    @Test fun touchingNamesTheRealReason() {
        server.sad = true; begin(); main { nav.wish = Selection(Filter(moods = setOf(Mood.TOUCHING))) }; search(); see("Noch kein Film dazu bekannt. Das erkennt die App an der Beschreibung. Bei Filmen kennt sie die erst nach und nach."); assertFalse(sees("das Genre noch nicht")); pause(); shot("find-19-mitfuehlen")
        main { nav.movieWish = Selection(Filter(moods = setOf(Mood.TOUCHING)), Sort.NEW); nav.select(Tab.MOVIES) }; see("bleibt nichts übrig"); see("Das erkennt die App an der Beschreibung."); pause(); shot("find-20-mitfuehlen-liste")
    }

    @Test fun televisionStillWorks() {
        begin(); search("tatort"); see("Im Fernsehen"); across(); until("auf der Sendung") { if ("Jetzt" in focus()) true else { down(); false } }; ok(); until("Player") { graph.player.expanded.value }
        until("Player zu") { back(); !graph.player.expanded.value }; until("wieder auf der Karte") { "Jetzt" in focus() }
        // Nach einem Genre lässt sich das Programm nicht filtern: Dann steht es auch nicht da.
        main { nav.wish = Selection(Filter(genres = setOf(Genre.CRIME))) }; until("ohne Programm") { !sees("Im Fernsehen") }
    }

    /** Das Programm kommt erst, während man schon in den Filmen steht: Der Fokus bleibt, wo er ist. */
    @Test fun lateGuideMovesNobody() {
        val gate = CountDownLatch(1); server.guideHeld = gate; server.guideTitles = listOf("Das Boot: Die Doku", "Bergdoktor")
        try {
            login(); search("boot"); see("Das Boot"); assertFalse(sees("Im Fernsehen")); across(); until("auf dem Film") { if (nav.query == "boot" && "Filtern" in focus()) { down(); true } else { down(); false } }; focusOn("Das Boot"); val was = focus()
            gate.countDown(); until("Programm geladen") { graph.repository.programGuide.state.value.let { it.loadedAt > 0 && !it.loading } }; see("Im Fernsehen"); pause(); assertEquals(was, focus())
            down(); until("Sendungen darunter") { "Die Doku" in focus() }; up(); focusOn(was)
            // Nur Sendungen: Dann führt der Weg nach rechts gleich auf die erste.
            left(8); right(); main { nav.query = "bergdok" }; see("Bergdoktor"); pause(); across(); focusOn("Bergdoktor")
        } finally { gate.countDown() }
    }

    @Test fun movieListFiltersInPlace() {
        begin(); until("Fokus") { focus().isNotEmpty() }; main { nav.select(Tab.MOVIES) }; focusOn("Barbie"); pause(); shot("find-11-filme"); assertTrue(nav.kept.isEmpty())
        up(); focusOn("Filtern"); ok(); until("Blatt") { dialog }; see("Stimmung"); until("Genre") { if (focus().startsWith("Genre")) true else { up(); false } }; ok()
        until("Western") { if (focus().startsWith("Western")) true else { down(); false } }; ok(); back(); until("fertig") { if ("zeigen" in focus()) true else { if ("Zurücksetzen" in focus()) left() else down(); false } }; ok()
        until("gefiltert") { !sees("Barbie") }; focusOn("Filtern"); pause(); shot("find-12-filme-gefiltert"); right(); focusOn("Western"); down(); until("auf einem Film") { focus().isNotEmpty() && "Western" !in focus() }; val card = focus(); ok(); focusOn("Abspielen"); back(); focusOn(card)
        up(); ok(); until("weg") { nav.movieWish == Selection(sort = Sort.NEW) || dialog }
    }

    @Test fun peopleLeadOn() {
        begin(1, 2); main { nav.open(Screen.MovieDetail(1)) }; focusOn("Abspielen"); until("Mehr") { if ("Mehr dazu" in focus()) true else { right(); false } }; ok(); until("Fenster") { dialog }; see("Christian Tramitz"); pause(); shot("find-13-mehr")
        until("Name") { if ("Christian Tramitz" in focus()) true else { right(); false } }; ok()
        until("Personenseite") { nav.stack.last() == Screen.Person("Christian Tramitz") }; see("2 Titel bekannt"); focusOn("Manitu"); right(); pause(); shot("find-14-person"); val first = focus(); ok()
        until("weiter") { nav.stack.last() is Screen.MovieDetail }; back(); focusOn(first); back(); until("Titelseite") { nav.stack.last() == Screen.MovieDetail(1) }
        main { nav.open(Screen.Person("Niemand Bekanntes")) }; see("noch kein Titel bekannt"); focusOn("Zurück"); ok(); until("zurück") { nav.stack.last() == Screen.MovieDetail(1) }
    }

    @Test fun rowsOnTheStartPage() {
        begin(); main { history() }; see("Weiterschauen"); until("Reihen") { nav.themes != null }; until("Fokus") { focus().isNotEmpty() }
        val library = graph.repository.library.value!!; until("Der Speicher ist wieder frei") { graph.finder!!.ready(library) == null }; val row = nav.themes!!.rows(library, graph.user.data.value).first()
        assertFalse("Weit unter Weiterschauen", sees(row.title)); until("bei der Reihe") { if (sees(row.title) && row.titles.any { it.name in focus() }) true else { down(); false } }; pause(); shot("find-15-start")
    }

    @Test fun kidsSeeOnlyWhatIsAllowed() {
        begin(1, 51); main { graph.reminders.searched("Tatort"); graph.user.addProfile("Mia", 1, true) }
        val kid = graph.user.family.value.profiles.first { it.child }
        main { graph.user.editProfile(kid.id) { it.copy(access = KidsAccess(categories = listOf(Grant("MOVIE:23", "DE | KINDERFILME")), confirmed = true)) }; nav.reset(); graph.switchProfile(kid.id) }
        until("Kinderprofil") { graph.repository.library.value?.let { it.profileId == kid.id && it.movies.isNotEmpty() } == true }
        main { nav.select(Tab.SEARCH) }; pause(); assertFalse(sees("Zuletzt gesucht")); assertFalse(sees("Tatort"))
        for (q in listOf("herbig", "barbie", "dark", "2023", "tatort")) { main { nav.query = q }; pause(600); shot("find-kind-$q"); for (b in listOf("Manitu", "Barbie", "Oppenheimer", "Dark", "Tatort", "Harry")) assertFalse("$q zeigt $b: ${ui.onAllNodesWithText(b, true).fetchSemanticsNodes(false).map(::texts)}", sees(b)) }
        main { nav.query = "sams" }; see("Das Sams")
    }
}

/** Ausgeschaltet bleibt am Fernseher alles, wie es war. */
class TvFindOffTest : TvRobot() {
    @get:Rule(order = -1) val off = object : ExternalResource() { override fun before() { Graph.withSearch = false }; override fun after() { Graph.withSearch = BuildConfig.SEARCH } }
    private val nav get() = ViewModelProvider(ui.activity)[NavViewModel::class.java]
    @Test fun nothingNewWithoutTheSwitch() {
        server.rich = true; login(); until("Fokus") { focus().isNotEmpty() }; main { nav.select(Tab.MOVIES) }; focusOn("Barbie"); val was = focus(); up(); assertEquals(was, focus()); assertFalse(sees("Filtern"))
        main { nav.select(Tab.SEARCH) }; see("Wonach ist dir heute?"); assertFalse(sees("Filtern")); main { nav.query = "tatort" }; pause(500)
        assertNull(nav.themes); assertTrue(nav.kept.isEmpty()); assertTrue(graph.reminders.notes.value.searches.isEmpty())
    }
    private fun main(block: () -> Unit) { ui.runOnUiThread(block); ui.waitForIdle() }
}
