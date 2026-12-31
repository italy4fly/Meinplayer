package app.meinplayer.v4

import app.meinplayer.core.ContentType
import app.meinplayer.core.Downloader
import app.meinplayer.core.KidsAccess
import app.meinplayer.core.Movie
import app.meinplayer.data.Keys
import app.meinplayer.data.Progress
import app.meinplayer.data.SessionState
import app.meinplayer.downloads.Download
import app.meinplayer.downloads.Downloads
import app.meinplayer.downloads.Downloads.Answer
import app.meinplayer.downloads.Downloads.State
import app.meinplayer.downloads.Hold
import app.meinplayer.downloads.Need
import app.meinplayer.downloads.Net
import app.meinplayer.downloads.Stage
import app.meinplayer.playback.Playable
import app.meinplayer.playback.Status
import mockwebserver3.MockResponse
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Netz, Zugang, Neustart, Löschen und Kinder. */
class DownloadRulesTest : DownloadRobot() {
    /** Wie nach einem Neustart des Geräts: Alles, was die zweite Liste weiss, hat sie vom Speicher. */
    private fun reopened(): Downloads = main { Downloads(File(app.filesDir, "downloads"), { dir }, graph.repository, graph.user, graph.http, graph.http, graph.scope, net, loader = { Downloader(it, { room }, reserve = 1000, overlap = 1000) }) }
    private fun saved(what: String) = until("gemerkt") { book.holds(what) }
    private fun id(title: String) = entry(title).item.id
    private fun mkv(title: String) = File(dir, "${id(title)}.mkv")
    private fun uri() = main { graph.player.local.value?.currentMediaItem?.localConfiguration?.uri?.scheme }

    /** Kaum geöffnet, rechnet die Liste schon, während der Rest erst entsteht. Früher blieb sie dabei manchmal für immer leer. */
    @Test fun listIsThereEveryTime() { begin(); add("Das Boot"); done("Das Boot"); saved("DONE"); val all = List(60) { reopened() }; until("alle da") { all.all { it.list.value.size == 1 } } }

    // ---- Netz ----

    /** Unter Last braucht die App einen Moment länger. */
    private fun waits(why: Hold) = until(why.name) { entry("Das Boot").why == why.words }

    @Test fun onlyOverWifi() {
        begin(); net.value = Net(true, wifi = false, metered = true); add("Das Boot"); waits(Hold.WIFI)
        // Der Grund steht sofort da, die Dringlichkeit folgt erst mit dem nächsten Schritt.
        until("später") { d.need.value == Need.LATER }; assertTrue(asked.isEmpty())
        // Der Hotspot eines Handys ist WLAN und kostet trotzdem.
        net.value = Net(true, wifi = true, metered = true); waits(Hold.METERED); assertTrue(asked.isEmpty())
        slow = true; net.value = WIFI; flowing("Das Boot")
        net.value = Net(true, wifi = false, metered = true); waits(Hold.WIFI); assertNull(d.line)
        // Wer es erlaubt, lädt auch unterwegs, aber nie im Ausland.
        main { d.wifiOnly(false) }; until("läuft weiter") { d.line != null }
        net.value = Net(true, wifi = false, metered = true, roaming = true); waits(Hold.ROAMING); assertNull(d.line)
        net.value = Net(false); waits(Hold.OFFLINE)
        slow = false; net.value = WIFI; done("Das Boot"); assertArrayEquals(video("/movie/anna/geheim/2.mkv"), mkv("Das Boot").readBytes())
    }

    // ---- Zugang ----

    @Test fun loggedOutWaitsAndStillPlays() {
        begin(); add("Das Boot"); done("Das Boot"); slow = true; add("Lola rennt"); flowing("Lola rennt")
        val item = main { d.playable(id("Das Boot"))!! }
        main { graph.repository.logout() }; until("abgemeldet") { graph.repository.session.value == SessionState.LoggedOut && d.line == null && entry("Lola rennt").why == Hold.LOGIN.words }
        assertEquals(Need.NONE, d.need.value)
        main { graph.player.play(item) }; settle(); assertEquals("file", uri())
        main { graph.player.stop() }
    }

    @Test fun expiredLoginIsNamed() {
        begin(); add("Das Boot"); done("Das Boot"); server.expired += "anna"; add("Lola rennt")
        until("abgelaufen") { entry("Lola rennt").why == Hold.EXPIRED.words }; assertEquals("Dafür muss die App nicht wach bleiben", Need.NONE, d.need.value); assertEquals(1, asked.size)
        main { graph.player.playMovie(film("Das Boot")) }; settle(); assertEquals("file", uri()); main { graph.player.stop() }
        server.expired.clear(); main { d.again() }; done("Lola rennt")
    }

    /** Der Anbieter hat alle Nummern verschoben: Hinter der alten steckt jetzt ein anderer Film. */
    @Test fun changedNumbers() {
        begin(); add("Das Boot"); done("Das Boot"); net.value = Net(false); add("Lola rennt")
        main { graph.user.saveProgress(Keys.movie(3), Progress(1_000_000, 5_000_000, 5)) }
        server.renumbered = 1; await { graph.repository.refresh() }; until("neu") { film("Lola rennt").id == 5 }
        until("umgezogen") { entry("Das Boot").item.movie!!.id == 3 }; assertNotNull(main { d.file(Playable.Film(film("Das Boot"))) })
        net.value = WIFI; done("Lola rennt"); assertTrue(asked.toString(), asked.last().startsWith("/movie/anna/geheim/5.")); assertEquals(5, entry("Lola rennt").item.movie!!.id)
    }

    /** Der Titel ist weg, und hinter seiner Nummer steckt ein anderer Film: Der darf nicht unter falschem Namen landen. */
    @Test fun vanishedFromTheOffer() {
        begin(); net.value = Net(false); add("Das Boot"); server.withdrawn = setOf("Das Boot (1981)"); server.renumbered = 1; await { graph.repository.refresh() }; until("neu") { graph.repository.library.value!!.movies.none { it.name == "Das Boot" } }
        net.value = WIFI; until("weg") { state("Das Boot").let { it == State.FAILED || it == State.DONE } }
        assertEquals("Diesen Titel gibt es beim Anbieter nicht mehr.", entry("Das Boot").why); assertTrue(asked.isEmpty())
    }

    // ---- Der Anbieter benimmt sich daneben ----

    @Test fun aTextPageGivesUpInTheEnd() {
        begin(); server.film = { r -> if ("/2." in r.url.encodedPath) MockResponse(body = "<html>Bitte später</html>") else serve(r) }; add("Das Boot", "Lola rennt")
        until("belegt") { entry("Das Boot").why == Hold.BUSY.words }
        // Ein einziger schlechter Titel hält die anderen nicht ewig auf.
        pass(600_000); assertEquals(State.DONE, state("Lola rennt")); assertFalse(state("Das Boot") == State.DONE)
        repeat(12) { pass(1_900_000) }
        assertEquals("Der Anbieter schickt statt des Videos nur eine Textseite.", entry("Das Boot").why); assertEquals(State.FAILED, state("Das Boot"))
        val n = server.streams.size; pass(1_900_000); assertEquals("Dann ist Ruhe", n, server.streams.size)
        server.film = ::serve; main { d.retry(id("Das Boot")) }; done("Das Boot")
    }

    @Test fun missingAtTheProvider() {
        begin(); server.film = { MockResponse(code = 404) }; add("Das Boot"); until("später") { entry("Das Boot").why == Hold.SERVER.words }
        pass(620_000); assertEquals("Dieses Video gibt es beim Anbieter nicht mehr.", entry("Das Boot").why); assertEquals(2, server.streams.size)
    }

    @Test fun aServerThatIsDownIsAskedCalmly() {
        begin(); server.film = { MockResponse(code = 503) }; add("Das Boot", "Lola rennt", "Metropolis"); until("weg") { entry("Das Boot").why == Hold.SERVER.words }
        val n = server.streams.size; pass(10_000); assertEquals("Nicht gleich die ganze Liste", n, server.streams.size)
        server.film = ::serve; pass(600_000); assertTrue(d.all.value.all { it.state == State.DONE })
    }

    /** Der Anbieter antwortet auf keine Frage mehr, das WLAN steht noch. */
    private fun silent(on: Boolean) { server.http.dispatcher = if (on) object : mockwebserver3.Dispatcher() { override fun dispatch(request: mockwebserver3.RecordedRequest): MockResponse { silentlyAsked++; return MockResponse(code = 502) } } else usual }
    private val usual by lazy { server.http.dispatcher }
    @Volatile private var silentlyAsked = 0
    private fun episode(): String { usual; val all = folgen; main { d.add(dark, all.take(1), all) }; org.robolectric.util.ReflectionHelpers.getField<MutableMap<Int, *>>(graph.repository, "seriesDetails").clear(); return all.first().title }
    private fun first() = d.all.value.single()

    /** Eine lange Störung ist nicht die Schuld der Folge: Danach geht es von selbst weiter. */
    @Test fun anOutageDoesNotCountAgainstAnEpisode() {
        begin(); net.value = Net(false); episode(); silent(true); net.value = WIFI
        until("wartet") { first().why == Hold.SERVER.words }
        pass(8 * 3_600_000L); assertEquals(State.PAUSED, first().state); assertEquals(Hold.SERVER.words, first().why); assertTrue("$silentlyAsked Fragen", silentlyAsked in 10..80)
        silent(false); pass(1_900_000); until("geladen") { first().state == State.DONE }
    }

    /** Weiss der Anbieter nur zu dieser einen Serie nichts, wartet niemand ewig darauf. */
    @Test fun aSingleBrokenSeriesGivesUpInTheEnd() {
        begin(); net.value = Net(false); episode(); server.detailsDown = true; net.value = WIFI
        until("wartet") { first().why == Hold.SERVER.words }
        pass(8 * 3_600_000L); assertEquals(State.FAILED, first().state); assertEquals("Der Anbieter antwortet nicht.", first().why)
    }

    @Test fun fullStorageWaits() {
        begin(); room = 50_000; add("Das Boot"); until("voll") { entry("Das Boot").why == Hold.SPACE.words }; assertFalse(mkv("Das Boot").exists())
        room = Long.MAX_VALUE / 2; main { d.again() }; done("Das Boot")
    }

    // ---- Neustart ----

    @Test fun survivesARestart() {
        begin(); slow = true; add("Das Boot", "Lola rennt"); flowing("Das Boot"); main { d.pause(id("Lola rennt")); d.wifiOnly(false) }; saved("PAUSED"); net.value = Net(false); until("steht") { d.line == null }; settle()
        val again = reopened(); settle()
        assertEquals(listOf("Das Boot", "Lola rennt"), again.all.value.map { it.item.title }); assertTrue(again.all.value[0].have > 0); assertEquals(Stage.PAUSED, again.all.value[1].item.stage); assertFalse(again.book.value.wifiOnly)
        assertEquals("Offenes wird gleich gemeldet", Need.LATER, again.need.value)
    }

    @Test fun aBrokenListIsRebuilt() {
        begin(); add("Das Boot"); done("Das Boot"); saved("\"DONE\""); until("Zettel") { File(app.filesDir, "downloads/${id("Das Boot")}.json").holds("\"DONE\"") }; settle()
        book.writeText("{\"items\":[{\"id")
        val again = reopened(); settle()
        assertEquals(State.DONE, again.all.value.single().state); assertTrue("Die Datei bleibt", mkv("Das Boot").exists()); assertNotNull(main { again.playable(id("Das Boot")) })
    }

    @Test fun strayFilesGoAndMissingOnesAreTold() {
        begin(); add("Das Boot"); done("Das Boot"); saved("\"DONE\""); settle(); val file = mkv("Das Boot")
        val stray = File(dir, "dfremd.mkv").apply { writeText("x") }; assertTrue(file.delete())
        val again = reopened(); until("bemerkt") { !stray.exists() && again.all.value.single().state == State.FAILED }
        assertEquals("Die Datei ist nicht mehr auf dem Gerät.", again.all.value.single().why); assertNull(main { again.playable(again.all.value.single().item.id) })
    }

    // ---- Schauen und Löschen ----

    @Test fun deletingWhilePlayingIsSafe() {
        begin(); add("Das Boot"); done("Das Boot"); val file = mkv("Das Boot")
        main { graph.player.playMovie(film("Das Boot")) }; settle(); main { d.remove(id("Das Boot")) }; settle()
        assertTrue("Aus der Liste gleich", d.all.value.isEmpty()); assertTrue("Die Datei erst, wenn niemand mehr schaut", file.exists())
        main { graph.player.stop() }; until("gelöscht") { !file.exists() }; assertTrue(d.book.value.items.isEmpty())
    }

    /** Die Fassung in 4K hat eine eigene Nummer, spielt aber dieselbe Datei. */
    @Test fun deletingWhileAnotherVersionPlaysIt() {
        begin(); add("Das Boot"); done("Das Boot"); val file = mkv("Das Boot")
        main { graph.player.playMovie(film("Das Boot").copy(id = 99)) }; settle(); assertEquals("file", uri()); main { d.remove(id("Das Boot")) }; settle()
        assertTrue("Die Datei erst, wenn niemand mehr schaut", file.exists())
        main { graph.player.stop() }; until("gelöscht") { !file.exists() }
    }

    /** War der Player schon weg, galt nach dem Beenden alles Nächste noch als Datei, und der Download lief neben dem Fernseher her. */
    @Test fun nothingStaysAFileForever() {
        begin(); add("Das Boot"); done("Das Boot"); main { graph.player.playMovie(film("Das Boot")) }; settle(); assertTrue(graph.player.fromFile)
        main { graph.player.plainSound(true); graph.player.stop() }; assertFalse(graph.player.fromFile)
    }

    /** Mit zwei Zugängen bliebe ein angehaltener Film im Hintergrund offen, und der Download wartete die ganze Nacht auf ihn. */
    @Test fun aFilmInTheBackgroundDoesNotBlockForever() {
        server.maxConnections = 2; begin(); until("zwei Plätze") { graph.repository.account.value?.maxConnections == 2 }; net.value = Net(false); add("Lola rennt")
        // Der Anbieter nimmt an und schickt nichts: Der Film hält den Zugang.
        server.film = { MockResponse.Builder().onResponseStart(mockwebserver3.SocketEffect.Stall).build() }
        main { graph.player.playMovie(film("Metropolis")) }; settle(); assertTrue(main { graph.player.streaming })
        main { graph.player.onBackground() }; assertFalse("Er macht Platz", main { graph.player.streaming }); assertEquals(Status.PAUSED, play.status)
    }

    /** Eine Dauer in Millisekunden machte aus jedem Film einen „kurzen Hinweis“. */
    @Test fun nonsenseDurations() {
        val d = Download("d1", "mkv", Movie(1, "Das Boot", null, null, 1981, 0, emptyList(), "mkv"), durationSecs = 5_220_000)
        assertTrue("${d.atLeast}", d.atLeast < 300_000_000)
    }

    @Test fun deletingWhileLoading() {
        begin(); slow = true; add("Das Boot"); flowing("Das Boot"); val part = File(dir, "${id("Das Boot")}.part"); assertTrue(part.exists())
        main { d.remove(id("Das Boot")) }; assertNull(d.line); until("weg") { dir.listFiles()!!.isEmpty() && d.book.value.items.isEmpty() }
    }

    @Test fun aVanishedFileIsExplained() {
        begin(); add("Das Boot"); done("Das Boot"); val n = asked.size
        main { graph.player.playMovie(film("Das Boot")) }; until("Fehler") { graph.player.state.value.status == Status.ERROR }
        assertEquals("Zufallsbytes sind kein Film", "Der Download lässt sich nicht lesen. Lösche ihn und lade ihn neu.", play.error); assertFalse(main { graph.player.streaming })
        pass(30_000); assertEquals("Und kein heimlicher Stream", n, asked.size)
    }

    /** Nach der letzten geladenen Folge geht es ohne kostenloses Netz nicht weiter. */
    @Test fun nextEpisodeStaysOffline() {
        begin(); val all = folgen; main { d.add(dark, all.take(2), all) }; until("beide") { d.all.value.size == 2 && d.all.value.all { it.state == State.DONE } }
        net.value = Net(true, wifi = false, metered = true); val n = server.streams.size
        val first = main { d.playable(d.all.value[0].item.id) } as Playable.Show
        main { graph.player.play(first, 0) }; settle(); main { graph.player.step(1) }; settle()
        assertEquals("episode:102", play.item!!.key); assertEquals("file", uri()); assertEquals(n, server.streams.size)
        assertFalse(d.freeNet); net.value = WIFI; assertTrue(d.freeNet)
    }

    @Test fun watchedEpisodesGo() {
        begin(); val all = folgen; main { d.add(dark, all.take(2), all) }; until("beide") { d.all.value.size == 2 && d.all.value.all { it.state == State.DONE } }
        val (a, b) = d.all.value.map { File(dir, "${it.item.id}.mkv") }
        fun seen(e: Int, at: Long, part: Double = 1.0) = main { graph.user.saveProgress(Keys.episode(e), Progress((3_060_000 * part).toLong(), 3_060_000, at)) }
        val now = System.currentTimeMillis()
        seen(101, now + 1000); settle(); assertTrue("Nur, wenn jemand das will", a.exists())
        main { d.tidy(true) }; until("weg") { !a.exists() }; assertTrue(b.exists())
        seen(102, now + 1000, 0.5); settle(); assertTrue("Erst halb gesehen", b.exists())
        main { graph.player.play(d.playable(d.all.value.single().item.id)!!, 0) }; seen(102, now + 2000); settle(); assertTrue("Der Player hält sie noch", b.exists())
        main { graph.player.stop() }; seen(102, now + 3000); until("weg") { !b.exists() }
    }

    // ---- Kinder ----

    @Test fun childrenSeeOnlyWhatTheyMay() {
        begin(); add("Das Boot", "Lola rennt"); done("Lola rennt"); done("Das Boot")
        val boot = Playable.Film(film("Das Boot")); val lola = Playable.Film(film("Lola rennt")); val drama = graph.repository.catalog.value!!.movieCategories.first { it.id == boot.movie.categoryIds.single() }
        assertEquals(2, d.list.value.size)
        val kid = main { graph.user.addProfile("Mia", 1, child = true).also(graph::switchProfile) }
        until("alles zu") { d.list.value.isEmpty() }; assertNotNull(main { d.blocked(boot) })
        fun rules(a: KidsAccess) = main { graph.user.editProfile(kid) { it.copy(access = a) } }
        rules(KidsAccess().withCategory(ContentType.MOVIE, drama, true).withItem("movie:${lola.movie.id}", "Lola rennt", false))
        until("nur das Erlaubte") { d.list.value.map { it.item.title } == listOf("Das Boot") }
        assertNull(main { d.blocked(boot) })
        // Bestellen und löschen nur mit PIN.
        assertEquals(Answer.PARENTS, main { d.add(boot.movie) }); assertEquals(Answer.PARENTS, main { d.remove(id("Das Boot")) }); assertEquals(2, d.all.value.size)
        // Die Eltern nehmen es zurück: sofort weg, und es spielt auch nicht mehr.
        rules(KidsAccess()); until("weg") { d.list.value.isEmpty() }
        assertNotNull(main { d.blocked(boot) }); main { graph.player.play(boot) }; settle(); assertNull(uri()); main { graph.player.play(lola) }; settle(); assertNull(uri())
        assertEquals(Answer.DONE, main { d.remove(id("Das Boot"), parent = true) }); until("gelöscht") { d.all.value.size == 1 }
    }
}
