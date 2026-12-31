package app.meinplayer.car

import app.meinplayer.core.Credentials
import app.meinplayer.draht.Area
import app.meinplayer.draht.Draht
import app.meinplayer.draht.Form
import app.meinplayer.draht.State
import app.meinplayer.draht.Why
import app.meinplayer.draht.stream
import mockwebserver3.MockResponse
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.robolectric.shadows.ShadowLog

/** Der Zugang verlässt die Haupt-App nie: nicht in Listen, nicht in Playlists, nicht in Gründen und nicht im Protokoll. */
internal class CarSecretTest : CarRobot() {
    private val name = "Verraeter77"; private val word = "Sesam-oeffne+Dich9"
    private val said = mutableListOf<String>()
    private fun <T> T.heard(): T = also { said += it.toString() }

    private fun signIn() {
        server.others[name] = word; waitFor("Willkommen")
        await { graph.repository.login(Credentials(server.address, name, word)) }; until("Inhalte") { graph.repository.library.value?.isEmpty == false }
    }

    @Test fun nothingEverLeaks() {
        server.covers = true; server.logos = true; server.plot = "Mehr auf http://$name:x@localhost/film ansehen."; ShadowLog.clear()
        arrive(::signIn)
        val host = server.http.hostName; val port = server.http.port; val evil = """
            #EXTM3U
            #EXT-X-TARGETDURATION:4
            # http://$host:$port/$name/$word
            #EXT-X-SESSION-DATA:DATA-ID="$name",VALUE="$word"
            #EXT-X-DATERANGE:ID="$word",X-A="http://$host/"
            #EXT-X-KEY:METHOD=AES-128,URI="/key/$name/$word/k"
            #EXTINF:4,$name $word
            http://$host:$port/hls/$name/$word/1.ts
            #EXTINF:4,
            2.ts?user=$name&pass=$word
        """.trimIndent()
        ask { home() }.also { said += Draht.encode(it) }; for (a in Area.entries) said += Draht.encode(ask { rows(a) }); said += Draht.encode(ask { channels(Stock.ALL) }); said += Draht.encode(ask { movie(1) }); said += Draht.encode(ask { episodes(1) })
        assertTrue(said.any { "Mehr auf  ansehen." in it })

        answer = { r -> r.url.encodedPath.let { p -> if ("/live/" in p && p.endsWith(".ts") && !p.endsWith("/2.ts")) MockResponse(code = 404) else if (p.endsWith("m3u8")) MockResponse(body = evil) else flow(50_000) } }
        var p = play("live:kika"); said += Draht.encode(p); said += "${at(p).why}"; p = again(p).play!!; said += Draht.encode(p); assertEquals(Form.HLS, p.form)
        val list = String(at(p).stream().use { it.readBytes() }); said += list
        val parts = list.lines().mapNotNull(Draht::partOf) + Regex("draht://[0-9a-f]+/\\d+").findAll(list).mapNotNull { Draht.partOf(it.value) }; assertEquals(5, parts.size); assertEquals(2, list.lines().count { Draht.partOf(it) != null })
        for ((t, n) in parts) assertTrue(ask { open(t, n, 0) }.stream().use { it.readBytes().size } == 50_000)
        said += Draht.encode(says(p))

        // Bosheiten: Weiterleitung, versteckt in einer Angabe, und Abrisse aller Art.
        answer = { MockResponse(body = evil.replace("METHOD=AES-128", "METHOD=AES-128,KEYFORMAT=\"$name\"")) }; at(p).let { assertEquals(Why.FORMAT, it.why); said += "${it.why}" }
        for (code in listOf(302, 403, 404, 500)) { answer = { MockResponse.Builder().code(code).addHeader("Location", "http://$host:1/$name/$word").body("$name $word").build() }; val q = play("movie:1"); said += "${at(q).why}"; said += again(q).let { Draht.encode(it) } }
        answer = { MockResponse.Builder().body(okio.Buffer().write(ByteArray(900_000) { (it % 5).toByte() })).onResponseBody(mockwebserver3.SocketEffect.CloseSocket()).build() }
        play("movie:1").let { said += with(CarRobot) { at(it).stream().reason() }.orEmpty() }
        answer = { null }; val q = play("live:zdf"); watch(q); main { graph.repository.logout() }; said += Draht.encode(over(q)); said += Draht.encode(says(q, state = State.PAUSED))

        val secrets = listOf(name, word, "Sesam-oeffne%2BDich9", host, ":$port", "://")
        for (text in said) { val bare = text.replace(Regex("draht://[0-9a-f]{32}/\\d+"), ""); for (s in secrets) assertFalse("$s in $text", bare.contains(s, ignoreCase = true)) }
        val log = ShadowLog.getLogs().filter { it.tag == "MeinPlayer" }.joinToString("\n") { it.msg + it.throwable?.message.orEmpty() }
        assertTrue("Es wurde etwas festgehalten", "Auto: Unterbruch" in log); for (s in secrets - "://") assertFalse("$s im Protokoll", log.contains(s, ignoreCase = true))
        alone()
    }
}
