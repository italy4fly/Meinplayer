package app.meinplayer.v4

import app.meinplayer.core.Credentials
import app.meinplayer.core.Device
import app.meinplayer.data.Ask
import app.meinplayer.data.Elsewhere
import app.meinplayer.data.Keys
import app.meinplayer.data.Now
import app.meinplayer.data.Progress
import app.meinplayer.data.loginId
import app.meinplayer.downloads.Downloads.Answer
import app.meinplayer.downloads.Downloads.State
import app.meinplayer.downloads.Hold
import app.meinplayer.downloads.Need
import app.meinplayer.downloads.Net
import app.meinplayer.playback.Playable
import app.meinplayer.playback.PlaybackController
import app.meinplayer.playback.Status
import kotlinx.coroutines.runBlocking
import app.meinplayer.showCovers
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Laden und Platz machen. */
class DownloadsTest : DownloadRobot() {
    // ---- Laden ----

    @Test fun aFilmIsCompleteOffline() {
        server.showCovers(ui.activity); begin(); add("Das Boot"); done("Das Boot")
        val e = entry("Das Boot"); val item = e.item
        assertArrayEquals(video("/movie/anna/geheim/2.mkv"), File(dir, "${item.id}.mkv").readBytes()); assertEquals(200_000L, e.total); assertEquals(1f, e.fraction)
        assertEquals("Komödie, Western", item.genre); assertTrue(item.plot!!.startsWith("Zwei Blutsbrüder")); assertEquals("Michael Herbig", item.director)
        until { d.poster(entry("Das Boot").item)?.exists() == true }
        // Weder Adresse noch Zugang stehen irgendwo.
        until { book.holds("\"DONE\"") }; settle()
        for (f in File(app.filesDir, "downloads").listFiles()!!.filter { it.name.endsWith(".json") }) f.readText().let { t -> for (secret in listOf("anna", "geheim", "127.0.0.1", "localhost", "http")) assertFalse("$secret in ${f.name}", secret in t) }
        assertFalse(item.toString().contains("Boot"))

        // Kein Netz und der Anbieter weg: Es spielt trotzdem, aus der Datei, und niemand zählt einen Stream.
        net.value = Net(false); server.cut = true
        val streams = server.streams.size
        main { graph.player.playMovie((d.playable(item.id) as Playable.Film).movie) }; settle()
        assertEquals("file", main { graph.player.local.value!!.currentMediaItem!!.localConfiguration!!.uri.scheme })
        assertTrue(play.item!!.art!!.startsWith("file:")); assertFalse(main { graph.player.streaming }); assertEquals(streams, server.streams.size)
        main { graph.player.stop() }
        // Auch von der gewohnten Seite aus nimmt es die Datei.
        main { graph.player.playMovie(film("Das Boot")) }; settle()
        assertEquals("file", main { graph.player.local.value!!.currentMediaItem!!.localConfiguration!!.uri.scheme })
    }

    @Test fun oneAtATimeAndInOrder() {
        begin(); slow = true; add("Das Boot", "Lola rennt"); flowing("Das Boot")
        assertEquals(State.WAITING, state("Lola rennt")); assertEquals(1, asked.size)
        assertEquals("Zweimal bestellt ist einmal", Answer.ALREADY, main { d.add(film("Das Boot")) })
        slow = false; main { d.pause(entry("Das Boot").item.id) }
        done("Lola rennt"); assertEquals(State.PAUSED, state("Das Boot")); assertEquals("Angehalten", entry("Das Boot").why)
        main { d.resume(entry("Das Boot").item.id) }; done("Das Boot")
        assertTrue("Nicht von vorn: $asked", asked.last().substringAfter('@').toInt() > 0)
        assertArrayEquals(video("/movie/anna/geheim/2.mkv"), File(dir, "${entry("Das Boot").item.id}.mkv").readBytes())
    }

    @Test fun nextThreeEpisodes() {
        begin(); val all = folgen
        main { graph.user.saveProgress(Keys.episode(101), Progress(3_000_000, 3_060_000, 5, 1, 1, 1, "Geheimnisse", "mkv")) }
        assertEquals(listOf(102, 103, 104), d.coming(dark, all).map { it.id })
        assertEquals(Answer.DONE, main { d.add(dark, d.coming(dark, all), all) })
        assertEquals("Was schon bestellt ist, zählt nicht mit", listOf(201, 202, 203), d.coming(dark, all).map { it.id })
        until { d.all.value.size == 3 && d.all.value.all { it.state == State.DONE } }
        // Alle Folgen sind bekannt, auch die nicht geladenen: Sonst käme nach Folge 4 still und leise die falsche.
        val show = main { d.playable(d.all.value.last().item.id) } as Playable.Show
        assertEquals(104, show.episode.id); assertEquals(201, show.next!!.id); assertEquals(8, show.episodes.size)
    }

    @Test fun playlistsAreRefused() { begin(); assertEquals(Answer.UNSUPPORTED, main { d.add(film("Das Boot").copy(extension = "m3u8")) }); assertTrue(d.all.value.isEmpty()) }

    // ---- Platz machen ----

    /** Auf diesem Gerät geht das Schauen immer vor: Die Verbindung ist weg, bevor der Player seine öffnet, und danach geht es an derselben Stelle weiter. */
    @Test fun givesWayToThePlayer() {
        begin(); slow = true; add("Das Boot"); flowing("Das Boot"); server.mute = true
        live()
        assertNull("Sofort, nicht erst beim nächsten Nachsehen", d.line)
        until { state("Das Boot") == State.PAUSED }; assertEquals(Hold.PLAYING.words, entry("Das Boot").why)
        val n = asked.size; pass(20_000); assertEquals("Solange jemand schaut, kommt nichts dazu", n, asked.size)
        slow = false; main { graph.player.stop() }; pass(5_000); assertEquals("Vielleicht kommt gleich die nächste Folge", n, asked.size)
        done("Das Boot"); assertTrue(asked.last().substringAfter('@').toInt() > 0)
        assertArrayEquals(video("/movie/anna/geheim/2.mkv"), File(dir, "${entry("Das Boot").item.id}.mkv").readBytes())
    }

    /** Der Anbieter zählt den Download noch einen Moment: Dann wartet der Player kurz, statt „belegt“ zu melden. */
    @Test fun playerWaitsForTheGhostOfTheDownload() {
        begin(); slow = true; add("Das Boot"); flowing("Das Boot")
        server.active["anna"] = 1; live()
        until { play.notice == PlaybackController.FREEING }; assertTrue(play.status == Status.LOADING)
    }

    @Test fun playingAFileDoesNotStopTheOthers() {
        begin(); add("Das Boot"); done("Das Boot"); slow = true; add("Lola rennt"); flowing("Lola rennt")
        main { graph.player.playMovie(film("Das Boot")) }; pass(2_000)
        assertEquals(State.RUNNING, state("Lola rennt")); assertNotNull(d.line)
    }

    /** Erst fragen, dann laden: Manche Anbieter werfen sonst den hinaus, der schon schaut. */
    @Test fun aBusyLoginIsLeftAlone() {
        begin(); server.active["anna"] = 1; add("Das Boot")
        until { entry("Das Boot").why == Hold.BUSY.words }; assertEquals(State.PAUSED, state("Das Boot")); assertEquals(Need.SOON, d.need.value)
        assertTrue("Keine einzige Verbindung", server.streams.isEmpty())
        val checks = server.requests.count { it == "/player_api.php?" }; pass(30_000); assertEquals("Und kein Dauerfragen", checks, server.requests.count { it == "/player_api.php?" })
        server.active["anna"] = 0; main { d.again() }; done("Das Boot")
    }

    /** Die Zahlen hinken nach, und der Anbieter lehnt ab: Auch das ist kein Grund, zu hämmern. */
    @Test fun refusalsBackOff() {
        begin(); server.countsLag = true; server.active["anna"] = 1; add("Das Boot")
        until { entry("Das Boot").why == Hold.BUSY.words }; pass(50_000); assertEquals(1, server.streams.size)
        pass(15_000); until { server.streams.size == 2 }; until { entry("Das Boot").why == Hold.BUSY.words }; pass(100_000); assertEquals("Beim zweiten Mal dauert es länger", 2, server.streams.size)
    }

    @Test fun severalLoginsUseTheFreeOne() {
        server.others["bert"] = "bertgeheim"; begin()
        runBlocking { graph.repository.add(Credentials(server.address.trimEnd('/'), "bert", "bertgeheim")) }; until { graph.repository.logins.size == 2 }
        server.active["bert"] = 1; slow = true; add("Das Boot"); flowing("Das Boot")
        assertTrue(asked.toString(), asked.single().startsWith("/movie/anna/")); assertEquals(loginId(Credentials(server.address.trimEnd('/'), "anna", "")), d.line)
        // Dort beginnt jemand zu schauen, während hier Bert frei wird.
        server.active["bert"] = 0; server.active["anna"] = 1
        main { d.cede() }; slow = false; until { d.line == null }; pass(601_000); done("Das Boot")
        assertTrue(asked.toString(), asked.last().startsWith("/movie/bert/") && asked.last().substringAfter('@').toInt() > 0)
    }

    @Test fun givesWayToOtherDevicesAtHome() {
        begin(); var there = listOf<Elsewhere>()
        main { d.follow(graph.player, { there }, { }) }
        slow = true; add("Das Boot"); flowing("Das Boot")
        there = listOf(Elsewhere("tv", "Fernseher (Wohnzimmer)", Now("x", streaming = false))); pass(65_000); assertEquals("Lange Pausiertes stört nicht", State.RUNNING, state("Das Boot"))
        there = listOf(Elsewhere("tv", "Fernseher (Wohnzimmer)", Now("x", streaming = true))); until { d.line == null }
        until { entry("Das Boot").why == Hold.ELSEWHERE.words }
        val n = asked.size; pass(310_000); assertEquals("Dort wird immer noch geschaut", n, asked.size)
        slow = false; there = emptyList(); pass(300_000); done("Das Boot")
    }

    /** Am Fernseher steht „belegt“: Er erfährt von hier, dass etwas läuft, und kann übernehmen. */
    @Test fun answersOtherDevices() {
        begin(); slow = true; add("Das Boot"); flowing("Das Boot")
        val tv = Device("tv", "Fernseher", 0, "4.0"); fun ask(stop: String? = null, child: Boolean = false) = await { graph.others.answer(Ask("ich", stop, child, "dem Fernseher"), tv) }
        val now = ask().now!!
        assertTrue(now.streaming); assertEquals(d.line, now.line); assertEquals("Was geladen wird, geht niemanden etwas an", "", now.title + now.detail + now.key)
        assertFalse("Und auf der Startseite dort steht nichts davon", graph.others.knows(now))
        assertFalse("Ein Kind beendet nichts", ask(now.token, child = true).done); assertNotNull(d.line)
        assertTrue(ask(now.token).done); assertNull(d.line); assertNull(ask().now)
        assertTrue("Ging die Antwort verloren, fragt es nochmals", ask(now.token).done)
        until { entry("Das Boot").why == Hold.ELSEWHERE.words }
    }
}
