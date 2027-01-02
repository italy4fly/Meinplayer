package app.meinplayer.car

import app.meinplayer.core.Device
import app.meinplayer.data.Ask
import app.meinplayer.downloads.Downloads
import app.meinplayer.draht.Draht
import app.meinplayer.draht.Form
import app.meinplayer.draht.Hitch
import app.meinplayer.draht.Start
import app.meinplayer.draht.State
import app.meinplayer.draht.Why
import app.meinplayer.draht.Wish
import app.meinplayer.draht.stream
import app.meinplayer.playback.Playable
import app.meinplayer.playback.Status
import kotlin.concurrent.thread
import mockwebserver3.MockResponse
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Ein Zugang, eine Verbindung: nie zwei, egal was im Auto und am Handy geschieht. */
internal class CarConnectionTest : CarRobot() {
    private fun begin(films: Boolean) { arrive(); if (films) answer = { r -> if (r.url.encodedPath.startsWith("/live/")) null else long(r) } }

    @Test fun jumpsCloseTheOldOne() {
        begin(true); val p = play(movie("Das Boot"))
        for (at in listOf(0L, 10_000_000L, 3_000_000L, 49_000_000L)) watch(p, at)
        assertEquals(4, streamed.size)
        ask { stop(p.ticket, 60_000, 600_000) }; alone()
    }

    @Test fun zappingAndFromFilmToChannel() {
        begin(true); watch(play(movie("Das Boot")))
        for (c in listOf("live:zdf", "live:rtl", "live:zdf")) watch(play(c))
        // Der Platz gehört schon uns: Der Anbieter wird beim Umschalten nicht jedes Mal gefragt.
        ask { stop(null, 0, 0) }; alone()
    }

    @Test fun sixQuickZaps() {
        begin(true); val keys = library.channels.take(6).map { "live:${it.key}" }
        val h = host; val answers = arrayOfNulls<Start>(6)
        // Kein Aufruf wartet auf den vorigen, wie bei jemandem, der ungeduldig tippt.
        val all = keys.mapIndexed { i, k -> Thread.sleep(15); thread { answers[i] = h.start(Wish(k)); answers[i]!!.play?.let { p -> h.open(p.ticket, p.part, 0).data } } }
        while (all.any { it.isAlive }) { idle(10); Thread.sleep(3) }
        val last = answers.mapNotNull { it!!.play }.filter { p -> says(p).no == null }
        assertEquals("Nur einer gilt", 1, last.size)
        for (a in answers) assertTrue(a!!.play != null || a.no!!.why == Why.STOPPED)
        ask { stop(null, 0, 0) }; alone()
    }

    @Test fun aWaitingStartIsCalledOff() {
        arrive(); val h = host; server.details = java.util.concurrent.CountDownLatch(1); var a: Start? = null
        val t = thread { a = h.start(Wish("series:1")) }
        repeat(30) { idle(10); Thread.sleep(5) }; assertTrue(t.isAlive)
        ask { stop(null, 0, 0) }; while (t.isAlive) { idle(10); Thread.sleep(3) }
        assertEquals(Why.STOPPED, a!!.no!!.why); server.details!!.countDown(); assertTrue(streamed.isEmpty())
    }

    /** Der Player holt Playlist und Stück nebeneinander. */
    @Test fun piecesOfAPlaylistTakeTurns() {
        arrive(); server.film = null
        answer = { r -> r.url.encodedPath.let { p ->
            if (p.endsWith(".ts") && "/live/" in p) MockResponse(code = 404)
            else if (p.endsWith("m3u8")) MockResponse(body = "#EXTM3U\n#EXT-X-TARGETDURATION:4\n#EXT-X-MEDIA-SEQUENCE:1\n" + (1..4).joinToString("") { "#EXTINF:4,\n/teil/$it.ts\n" })
            else flow(2_000_000)
        } }
        var p = play("live:kika"); assertEquals(Form.PLAIN, p.form); assertEquals(Why.GONE, at(p).why)
        p = again(p).play!!; assertEquals(Form.HLS, p.form)
        val list = String(at(p).stream().use { it.readBytes() }); val parts = list.lines().mapNotNull(Draht::partOf); assertEquals(list, 4, parts.size)
        val h = host; val sizes = java.util.concurrent.ConcurrentHashMap<Int, Int>()
        val all = (parts.map { it.second } + p.part).map { n -> thread { sizes[n] = h.open(p.ticket, n, 0).stream().use { it.readBytes().size } } }
        while (all.any { it.isAlive }) { idle(5); Thread.sleep(3) }
        for ((_, n) in parts) assertEquals(2_000_000, sizes[n]); assertEquals(list.length, sizes[p.part])
        alone()
    }

    @Test fun aDownloadMakesRoomAndReturns() {
        arrive(); add("Metropolis"); done("Metropolis"); slow = true; add("Das Boot"); flowing("Das Boot"); most.set(0)
        val p = play("live:zdf"); assertNull(d.line); watch(p); assertTrue(says(p).no == null)
        pass(15_000); says(p); assertNull("Es lädt nichts daneben", d.line)
        slow = false; ask { stop(p.ticket, 0, 0) }; done("Das Boot"); alone()
        // Eine Datei vom Handy stört dagegen keinen Download.
        slow = true; add("Good Bye, Lenin!"); flowing("Good Bye, Lenin!"); assertTrue(play(movie("Metropolis")).phone); pass(2_000); assertNotNull(d.line); slow = false
    }

    @Test fun aFileNeedsNobody() {
        arrive(); add("Das Boot"); done("Das Boot"); streamed.clear(); online.value = false
        val p = play(movie("Das Boot")); assertTrue(p.phone); assertTrue(video("/movie/anna/geheim/2.mkv").contentEquals(at(p).stream().use { it.readBytes() }))
        assertEquals(50_000, at(p, 150_000).also { assertEquals(50_000, it.length) }.stream().use { it.readBytes().size }); assertTrue(streamed.isEmpty()); assertFalse(graph.player.streaming)
        assertEquals(0, at(p, 200_000).stream().use { it.readBytes().size })
        // Gelöscht wird sie erst, wenn sie im Auto niemand mehr braucht.
        val file = java.io.File(dir, "${entry("Das Boot").item.id}.mkv"); main { d.remove(entry("Das Boot").item.id) }; settle(); assertTrue(file.exists())
        ask { stop(p.ticket, 0, 0) }; until("weg") { !file.exists() }
    }

    @Test fun thePhoneTakesOver() {
        begin(true); val p = play("live:zdf"); watch(p); assertTrue(graph.player.streaming)
        val other = library.channels.first { it.name == "RTL" }
        main { graph.player.playLive(other, library.channels) }
        over(p).let { assertEquals(Why.PHONE, it.why); assertEquals("Am Handy läuft jetzt etwas anderes.", it.text) }
        until("am Handy") { streamed.last().substringAfterLast('/').startsWith("2") }
        assertEquals(Why.PHONE, says(p).no!!.why); assertEquals(Why.STOPPED, at(p).why)
        assertNull(graph.player.guest.value); main { graph.player.stop() }; alone()
    }

    @Test fun theCarTakesOverFromThePhone() {
        begin(true); live(); until("am Handy") { play.status == Status.LOADING && streamed.isNotEmpty() }
        watch(play(movie("Das Boot"))); assertNull(play.item); ask { stop(null, 0, 0) }; alone()
    }

    @Test fun unbindingEndsEverything() {
        begin(true); val p = play(movie("Das Boot")); watch(p); says(p, 100_000, 5_000_000)
        main { host.close() }; alone(); assertNull(graph.player.guest.value); assertEquals(100_000, graph.user.data.value.progress["movie:2"]!!.positionMs)
        assertEquals(Why.STOPPED, at(p).why)
    }

    @Test fun silenceEndsItToo() {
        begin(true); val p = play(movie("Das Boot")); watch(p); says(p)
        pass(15_000); assertNull(says(p).no); pass(22_000); assertEquals(Why.STOPPED, over(p).why); alone()
    }

    @Test fun triesAgainWithoutASecondOne() {
        begin(true); var p = play("live:zdf")
        repeat(5) { watch(p); says(p); pass(12_000); says(p); pass(12_000); p = again(p).play!!; assertTrue(p.live); assertEquals(0, p.at) }
        watch(p); ask { stop(p.ticket, 0, 0) }; alone()
    }

    // ---- Belegt und übertragen ----

    @Test fun busyElsewhere() {
        begin(true); server.active["anna"] = 1
        refused(movie("Das Boot")).let { assertEquals(Why.BUSY, it.why); assertTrue(it.anyway); assertFalse(it.phone); assertEquals("Dein Zugang wird gerade benutzt, vielleicht zu Hause am Fernseher.", it.text) }
        assertTrue(streamed.isEmpty()); assertNull(graph.player.guest.value)
        val film = movie("Das Boot"); val p = ask { start(Wish(film, anyway = true)) }.play!!; watch(p); ask { stop(p.ticket, 0, 0) }
        switch(kid()); assertFalse(ask { start(Wish("movie:51", anyway = true)) }.no!!.anyway)
    }

    @Test fun castingLeavesOnlyFiles() {
        begin(true); answer = { null }; add("Das Boot"); done("Das Boot")
        // Das Auto fragt nach der Liste des Profils. Die entsteht auf einem anderen Faden und weiss erst einen Augenblick später davon.
        until("in der Liste") { d.list.value.any { it.state == Downloads.State.DONE } }; main { cast.device.value = "Wohnzimmer" }
        refused("live:zdf").let { assertEquals(Why.CASTING, it.why); assertTrue(it.phone); assertTrue(it.text.endsWith("Was auf dem Handy liegt, geht trotzdem.")) }
        assertTrue(play(movie("Das Boot")).phone); val id = kid(); assertNotNull(ask { child(id) }.stuck); assertFalse(graph.user.active.child)
    }

    /** Am Fernseher läuft die nächste Folge von selbst an, und niemand hat das Handy berührt. */
    @Test fun aFileInTheCarSurvivesTheNextEpisodeOnTheTv() {
        begin(true); answer = { null }; add("Das Boot"); done("Das Boot"); val all = folgen; main { cast.connect(); graph.player.playEpisode(Playable.Show(dark, all[0], all)) }; until("am Fernseher") { cast.loads.size == 1 }
        val p = play(movie("Das Boot")); assertTrue(p.phone); main { cast.listener!!.onFinished() }; until("nächste Folge") { cast.loads.size == 2 }
        assertEquals("episode:102", cast.loads.last().item.key); assertNull(says(p).no); assertTrue(ended.isEmpty()); assertNotNull(graph.player.guest.value)
        main { cast.drop(0); graph.player.playMovie(film("Metropolis")) }; assertEquals(Why.PHONE, over(p).why)
    }

    @Test fun theOthersAtHomeSeeOnlyThatItIsTaken() {
        begin(true); val p = play("live:zdf"); watch(p)
        val from = Device("d1", "Fernseher (Wohnzimmer)")
        val now = await { graph.others.answer(Ask("x"), from) }.now!!
        assertTrue(now.streaming && now.live); assertEquals("", now.title); assertEquals("", now.key)
        await { graph.others.answer(Ask("x", stop = now.token), from) }.let { assertTrue(it.done) }
        assertEquals(Why.BUSY, over(p).why); alone()
    }

    @Test fun theAppKnowsSomethingRuns() { begin(true); val p = play("live:zdf"); assertNotNull(graph.player.guest.value); assertFalse(graph.repository.awake()); says(p, state = State.PAUSED); ask { stop(p.ticket, 0, 0) }; assertNull(graph.player.guest.value) }
}
