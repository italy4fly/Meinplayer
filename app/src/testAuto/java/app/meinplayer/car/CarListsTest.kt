package app.meinplayer.car

import android.graphics.BitmapFactory
import app.meinplayer.data.Progress
import app.meinplayer.downloads.Downloads
import app.meinplayer.draht.Area
import app.meinplayer.draht.Draht
import app.meinplayer.draht.Source
import app.meinplayer.draht.Why
import app.meinplayer.draht.stream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Was im Auto zu sehen ist, kommt aus denselben Listen wie am Handy. */
internal class CarListsTest : CarRobot() {
    @Test fun homeAndRows() {
        server.rich = true; arrive(); add("Das Boot"); done("Das Boot"); val now = System.currentTimeMillis()
        main { graph.user.toggleFavorite("movie:3"); graph.user.toggleFavorite("series:2"); graph.user.saveProgress("movie:4", Progress(1_200_000, 4_800_000, now)); graph.user.saveProgress("episode:102", Progress(600_000, 3_060_000, now + 1, 1, 1, 2, "Lügen", "mkv")) }
        val home = ask { home() }; assertTrue(home.series && home.movies && home.live && home.phone && home.online); assertNull(home.text)
        assertEquals(listOf("series:1" to "S1 F2 · noch 41 Min.", "movie:4" to "noch 1 Std. 0 Min."), home.resume.map { it.key to it.line })
        val films = ask { rows(Area.MOVIES) }.rows; assertEquals(listOf("Weiterschauen", "Meine Liste", "Auf dem Handy"), films.take(3).map { it.title }); assertTrue(films.any { it.title == "Neue Filme" }); assertTrue("${films.map { it.title }}", films.size > 5 && films.size <= 12)
        for (r in films) { assertTrue(r.items.size in 1..Draht.ROW); assertTrue(r.items.all { it.key.startsWith("movie:") }) }
        assertEquals(listOf("movie:2"), films.first { it.title == "Auf dem Handy" }.items.map { it.key }); assertTrue(films.first { it.title == "Auf dem Handy" }.items.single().phone)
        val shows = ask { rows(Area.SERIES) }.rows; assertTrue(shows.any { it.title == "Neue Serien & Folgen" }); assertTrue(shows.flatMap { it.items }.all { it.key.startsWith("series:") })
        assertEquals("series:2", shows.first { it.title == "Meine Liste" }.items.single().key)
    }

    @Test fun filmAndEpisodes() {
        arrive(); ask { movie(1) }.let { assertEquals("Der Schuh des Manitu", it.item.title); assertEquals("2001 · Komödie, Western", it.line); assertTrue(it.plot!!.startsWith("Zwei Blutsbrüder")) }
        ask { episodes(1) }.let { e -> assertEquals(listOf(1, 2), e.seasons); assertEquals(1, e.season); assertEquals("episode:101", e.next); assertEquals(4, e.episodes.size); assertFalse(e.more) }
        ask { episodes(1, 2) }.let { e -> assertEquals(2, e.season); assertEquals("episode:201", e.episodes.first().key) }
        assertNotNull(ask { episodes(4711) }.text)
    }

    @Test fun episodesOnThePhoneWithoutNet() {
        arrive(); main { d.add(dark, folgen.take(2), folgen) }; until("geladen") { d.list.value.count { it.state == Downloads.State.DONE } == 2 }; online.value = false
        val e = ask { episodes(1) }; assertEquals(4, e.episodes.size); assertEquals(listOf(true, true, false, false), e.episodes.map { it.phone })
        val p = play("series:1", at = null); assertTrue(p.phone); assertTrue(p.after!!.phone); val q = play(p.after!!.key, series = 1); assertNull("Die dritte liegt nicht hier", q.after)
        assertTrue(ask { rows(Area.PHONE) }.rows.single().items.single().let { it.phone && it.title == "Dark" })
        ask { stop(null, 0, 0) }; assertEquals(Why.NO_NET, refused("episode:103", series = 1).why)
    }

    @Test fun onlyWhatIsOnThePhone() {
        arrive(); main { d.add(dark, listOf(folgen[1], folgen.last()), folgen) }; until("geladen") { d.list.value.count { it.state == Downloads.State.DONE } == 2 }; server.requests.clear()
        val e = ask { episodes(1, phone = true) }; assertTrue(e.phone); assertEquals(listOf(1, 2), e.seasons); assertEquals(listOf("episode:102"), e.episodes.map { it.key }); assertEquals("episode:102", e.next)
        assertEquals(listOf("episode:204"), ask { episodes(1, 2, phone = true) }.episodes.map { it.key }); assertTrue(server.requests.none { "get_series_info" in it })
        assertNotNull(ask { episodes(2, phone = true) }.text)
    }

    /** Schwacher Empfang in der Tiefgarage: Was geladen ist, wartet nicht auf den Anbieter. */
    @Test fun aSavedEpisodeWaitsForNobody() {
        arrive { begin(); main { d.add(dark, folgen.take(2), folgen) }; until("geladen") { d.list.value.count { it.state == Downloads.State.DONE } == 2 }; restart(); until("Inhalte") { graph.repository.library.value?.isEmpty == false } }
        val gate = java.util.concurrent.CountDownLatch(1); server.details = gate; server.requests.clear()
        try {
            assertNull(graph.repository.knownSeries(1)); for (p in listOf(play("episode:102", series = 1), play("series:1", at = null))) { assertTrue(p.phone); assertEquals(1, p.series) }
            assertTrue("${server.requests}", server.requests.none { "get_series_info" in it })
            val t = System.nanoTime(); assertEquals(4, ask { episodes(1) }.episodes.size); assertTrue("Die Seite wartet nur kurz", (System.nanoTime() - t) / 1_000_000 < 12_000)
        } finally { gate.countDown() }
    }

    @Test fun channelsAndGroups() {
        arrive(); main { graph.user.toggleFavorite("live:rtl"); graph.user.addRecent("vox"); graph.user.addRecent("rtl"); graph.user.addRecent("zdf") }; server.requests.clear()
        val first = ask { channels() }; assertEquals("Meine Sender", first.groups.first().title); assertEquals("Alle Sender", first.groups[1].title); assertEquals(listOf("live:rtl", "live:zdf", "live:vox"), first.channels.map { it.key }); assertEquals(listOf(true, false, false), first.channels.map { it.favorite })
        val all = ask { channels(Stock.ALL) }; assertEquals(17, all.channels.size); assertFalse(all.more); assertEquals(2, ask { channels(Stock.ALL, 15) }.channels.size)
        val group = first.groups.first { "SCHWEIZ" in it.title.uppercase() }; assertEquals(listOf("live:srf 1"), ask { channels(group.id) }.channels.map { it.key }.map { it.replace("srf1", "srf 1") })
        assertTrue("Keine Anfrage je Sender", server.requests.none { "epg" in it || "simple_data" in it })
    }

    @Test fun pictures() {
        server.covers = true; server.logos = true; server.painter = { a, _ -> java.io.ByteArrayOutputStream().also { o -> android.graphics.Bitmap.createBitmap(900, 1350, android.graphics.Bitmap.Config.ARGB_8888).apply { eraseColor(a) }.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, o) }.toByteArray() }
        arrive(); assertTrue(ask { movie(1) }.item.picture)
        for ((key, wide, is_) in listOf(Triple("movie:1", 200, 200), Triple("series:1", 5_000, 600), Triple("live:zdf", 120, 120))) { val b = ask { picture(key, wide) }!!.let { Source(it).stream().use { s -> s.readBytes() } }; assertEquals(key, is_, BitmapFactory.decodeByteArray(b, 0, b.size).width); assertTrue(b.size < 60_000) }
        for (key in listOf("movie:999", "http://localhost/x.png", "", "live:")) assertNull(key, ask { picture(key, 200) })
    }

    @Test fun withoutNetOrAnythingSaved() { arrive(); online.value = false; ask { home() }.let { assertEquals("Kein Internet, und auf dem Handy ist nichts gespeichert.", it.text); assertFalse(it.phone || it.live); assertTrue(it.resume.isEmpty()) } }
}
