package app.meinplayer.car

import app.meinplayer.core.Credentials
import app.meinplayer.draht.Form
import app.meinplayer.draht.Hitch
import app.meinplayer.draht.No
import app.meinplayer.draht.Phase
import app.meinplayer.draht.Play
import app.meinplayer.draht.State
import app.meinplayer.draht.Why
import app.meinplayer.draht.Wish
import app.meinplayer.draht.stream
import mockwebserver3.MockResponse
import okio.Buffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Was geschieht, wenn der Anbieter nicht liefert, und was sich die App danach merkt. */
internal class CarDetourTest : CarRobot() {
    private fun code(c: Int): (Any?) -> MockResponse? = { MockResponse(code = c) }

    // ---- Ersatzwege ----

    @Test fun theNextQualityThenTheOtherFormat() {
        arrive(); answer = { r -> if (r.url.encodedPath.endsWith("/13.ts")) null else MockResponse(code = 404) }
        var p = play("live:zdf"); val tried = mutableListOf<Pair<Form, String?>>()
        while (at(p).also { it.data?.close() }.why != null) { p = again(p).play!!; tried += p.form to p.notice }
        assertTrue("$tried", tried.any { it.first == Form.HLS }); assertTrue("$tried", tried.any { it.second?.startsWith("Weiter in ") == true }); assertTrue(tried.size <= 6)
        // Der letzte, der 13.ts war, trägt 4K oder Full HD, je nachdem, was der Anbieter dort führt.
        assertTrue(streamed.last(), streamed.last().endsWith("/13.ts"))
        ask { stop(p.ticket, 0, 0) }; alone()
    }

    @Test fun aDeadChannelSaysSo() {
        arrive(); answer = code(404); val p = play("live:zdf"); assertEquals(Why.GONE, at(p).why)
        var n = 0; var s = again(p); while (s.play != null) { assertEquals(Why.GONE, at(s.play!!).why); s = again(s.play!!); check(n++ < 12) }
        assertEquals(Why.GONE, s.no!!.why); assertEquals("Dieser Sender läuft gerade nicht.", s.no!!.text); assertNull(graph.player.guest.value); assertEquals(Why.GONE, says(p).no!!.why)
    }

    @Test fun netGoneAndBack() {
        arrive(); var p = play("live:zdf"); val s = watch(p); says(p)
        online.value = false; val soon = ask { again(p.ticket, 0, Hitch.LOST) }.no!!
        assertTrue(soon.soon); assertEquals(Why.NO_NET, soon.why); assertEquals("Keine Verbindung. Es geht gleich weiter …", soon.text); assertNull(says(p).no)
        s.close(); online.value = true; p = again(p).play!!; watch(p); ask { stop(p.ticket, 0, 0) }; alone()
    }

    @Test fun netStaysAway() {
        arrive(); add("Das Boot"); done("Das Boot"); answer = { long(it) }; val p = play("movie:1"); watch(p); says(p, 90_000, 5_000_000)
        online.value = false; val s = again(p, 95_000)
        assertEquals(Why.NO_NET, s.no!!.why); assertFalse(s.no!!.soon); assertEquals("Kein Internet. Die Stelle ist gemerkt.", s.no!!.text); assertTrue(s.no!!.phone)
        assertEquals(95_000, graph.user.data.value.progress["movie:1"]!!.positionMs); assertEquals(Why.NO_NET, refused("live:zdf").why)
    }

    @Test fun whatTheProviderSays() {
        arrive()
        for ((code, why) in listOf(401 to Why.BUSY, 403 to Why.BUSY, 458 to Why.BUSY, 404 to Why.GONE, 500 to Why.SERVER)) {
            answer = code(code); var p: Play? = play("movie:1"); var no: No? = null; var n = 0
            while (p != null) { assertEquals("$code", why, at(p).why); again(p).let { p = it.play; no = it.no }; check(n++ < 6) }
            assertEquals("$code", why, no!!.why); assertEquals(why == Why.BUSY, no!!.anyway)
        }
        // Abgelaufen steht dort, wenn es wirklich am Abo liegt.
        answer = code(403); val p = play("movie:1"); at(p); server.expired += "anna"
        again(p).no!!.let { assertEquals(Why.EXPIRED, it.why); assertEquals("Dein Abo ist abgelaufen.", it.text) }
    }

    @Test fun rangesTheProviderHandlesBadly() {
        arrive(); val all = ByteArray(300_000) { (it % 251).toByte() }.also { it[0] = 0x1A }
        // 416 heisst: Da ist schon Schluss.
        answer = { MockResponse(code = 416) }; val p = play("movie:1"); assertEquals(0, at(p, 300_000).also { assertEquals(0, it.length) }.stream().use { it.readBytes().size })
        // Er schickt immer alles: Ein kurzes Stück lässt sich überlesen.
        answer = { MockResponse.Builder().body(Buffer().write(all)).build() }
        assertTrue(all.copyOfRange(100_000, all.size).contentEquals(at(p, 100_000).also { assertEquals(200_000, it.length) }.stream().use { it.readBytes() }))
        assertEquals(1_000, ask { open(p.ticket, p.part, 100_000, 1_000) }.stream().use { it.readBytes().size })
        answer = { flow(50_000_000) }; assertEquals(Why.FORMAT, at(p, 20_000_000).why); alone()
    }

    /** Aus einer Adresse, die ein Film sein sollte, kommt keine Playlist und keine Textseite hinüber. */
    @Test fun textIsNoFilm() {
        arrive(); val p = play("movie:1")
        for (text in listOf("#EXTM3U\n#EXTINF:4,\nhttp://localhost/anna/geheim/1.ts\n", "<html><body>http://localhost/live/anna/geheim/1.ts nicht erlaubt</body></html>")) { answer = { MockResponse(body = text) }; assertEquals(Why.FORMAT, at(p).why) }
    }

    @Test fun aBreakSaysOnlyWhy() {
        arrive(); answer = { MockResponse.Builder().body(Buffer().write(ByteArray(900_000) { (it % 7).toByte() })).onResponseBody(mockwebserver3.SocketEffect.CloseSocket()).build() }
        val p = play("movie:1"); assertEquals("SERVER", with(CarRobot) { at(p).stream().reason() })
        answer = { null }; val q = play("live:zdf"); val s = watch(q); ask { stop(q.ticket, 0, 0) }; assertEquals("STOPPED", with(CarRobot) { s.reason() })
    }

    /** Lehnt der Anbieter gleich nach einem Sprung ab, zählt er meist noch die alte Verbindung. */
    @Test fun aGhostIsWaitedOutOnce() {
        arrive(); answer = { long(it) }; val p = play("movie:1"); watch(p); var n = 0
        answer = { if (n++ == 0) MockResponse(code = 403) else long(it) }; watch(p, 5_000_000); assertEquals(2, n); alone1(p)
    }
    private fun alone1(p: Play) { ask { stop(p.ticket, 0, 0) }; alone() }

    @Test fun anotherLoginWhenOneIsRefused() {
        arrive(); server.others["berta"] = "geheim2"; await { graph.repository.add(Credentials(server.address, "berta", "geheim2")) }; until("zwei") { graph.repository.logins.size == 2 }
        answer = { r -> if ("/anna/" in r.url.encodedPath) MockResponse(code = 403) else null }
        var p = play("live:zdf"); var n = 0
        while (at(p).also { it.data?.close() }.why != null) { p = again(p).play!!; check(n++ < 4) }
        assertTrue("/berta/" in streamed.last()); alone1(p)
    }

    /** Lief es schon, kann das Gerät das Format: Ein Aussetzer kostet dann nur ein paar Sekunden und nicht den Film. */
    @Test fun oneGlitchDoesNotEndTheFilm() {
        arrive(); answer = { long(it) }; var p = play("movie:1"); watch(p); says(p, 600_000, 5_000_000)
        p = again(p, 600_000, Hitch.FORMAT).play!!; assertEquals("über die Stelle hinweg", 605_000, p.at); watch(p)
        assertEquals("Gleich nochmals ist es doch das Format", Why.FORMAT, again(p, 605_000, Hitch.FORMAT).no!!.why); alone()
        val q = play("movie:1"); watch(q); assertEquals("Es lief nie", Why.FORMAT, again(q, 0, Hitch.FORMAT).no!!.why)
        // Lange genug gut gelaufen: Dann zählt der nächste wieder als erster.
        var r = play("movie:1"); says(r, 600_000, 5_000_000); r = again(r, 600_000, Hitch.FORMAT).play!!; repeat(6) { says(r, 605_000 + it * 4_200L, 5_000_000); idle(4_200) }; r = again(r, 626_000, Hitch.FORMAT).play!!
        ask { stop(r.ticket, 0, 0) }; alone()
    }

    @Test fun oneGlitchInAFileNeither() {
        arrive(); add("Das Boot"); done("Das Boot"); online.value = false; var p = play(movie("Das Boot")); assertTrue(p.phone)
        assertEquals("Es lief nie", Why.FORMAT, again(p, 0, Hitch.FORMAT).no!!.why)
        p = play(movie("Das Boot")); says(p, 4_995_000, 5_000_000); p = again(p, 4_995_000, Hitch.FORMAT).play!!
        assertEquals("Nie weiter ans Ende", 4_995_000, p.at); assertEquals(Why.FORMAT, again(p, 4_995_000, Hitch.FORMAT).no!!.why)
    }

    // ---- Fortschritt ----

    @Test fun progressAndResume() {
        arrive(); answer = { long(it) }; val key = "movie:2"
        val p = play(key); says(p, 600_000, 5_000_000); ask { stop(p.ticket, 700_000, 5_000_000) }
        assertEquals(700_000, graph.user.data.value.progress[key]!!.positionMs)
        assertEquals(697_000, play(key, at = null).at); assertEquals(0, play(key, at = 0).at)
        val home = ask { home() }.resume.first(); assertEquals(key, home.key); assertEquals("noch 1 Std. 11 Min.", home.line); assertEquals(0.14f, home.fraction!!, 0.001f)
        assertEquals(697_000, ask { movie(2) }.at)
    }

    @Test fun nextEpisodeOnlyAfterATapAndTheLastOneLeaves() {
        arrive(); answer = { long(it) }; val p = play("series:1", at = null); assertEquals("episode:101", p.key); assertEquals(1, p.series); assertEquals("episode:102", p.after!!.key); assertEquals("Dark", p.title)
        ask { stop(p.ticket, 3_060_000, 3_060_000, finished = true) }; val before = streamed.size; pass(5_000); assertEquals("Nichts startet von selbst", before, streamed.size)
        assertEquals("series:1", ask { home() }.resume.first().key); assertEquals("Nächste Folge", ask { home() }.resume.first().line)
        assertEquals("episode:102", play("series:1", at = null).key)
        val last = play("episode:204", series = 1); assertNull(last.after); ask { stop(last.ticket, 3_060_000, 3_060_000, finished = true) }
        assertTrue(ask { home() }.resume.none { it.key == "series:1" })
    }

    @Test fun progressBelongsToTheProfileOfTheTicket() {
        arrive(); answer = { long(it) }; val adult = graph.user.active.id; val kid = kid(); val p = play("movie:2"); says(p, 300_000, 5_000_000, State.PLAYING)
        switch(kid); assertEquals(Why.PROFILE, over(p).why); ask { stop(p.ticket, 400_000, 5_000_000) }
        assertTrue(graph.user.data.value.progress.isEmpty()); assertEquals(300_000, graph.user.family.value.profiles.first { it.id == adult }.data.progress["movie:2"]!!.positionMs)
    }

    @Test fun channelsAreRemembered() { arrive(); val p = play("live:zdf"); says(p); ask { stop(p.ticket, 0, 0) }; assertEquals("zdf", graph.user.data.value.recentChannels.first()); assertEquals("live:zdf", ask { channels() }.channels.first().key); assertTrue(graph.user.data.value.progress.isEmpty()) }

    @Test fun signingOutEndsIt() { arrive(); val p = play("live:zdf"); watch(p); main { graph.repository.logout() }; assertEquals(Why.LOGGED_OUT, over(p).why); alone(); assertEquals(Phase.LOGGED_OUT, ask { home() }.phase); assertEquals(Why.LOGGED_OUT, ask { start(Wish("movie:1")) }.no!!.why) }
}
