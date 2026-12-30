package app.meinplayer.core

import kotlinx.coroutines.runBlocking
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import okhttp3.OkHttpClient
import okhttp3.ResponseBody.Companion.asResponseBody
import okio.buffer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import java.util.Base64

class XtreamApiTest {
    private val server = MockWebServer()
    private val answers = HashMap<String?, String>()
    private lateinit var api: XtreamApi

    @Before fun setUp() {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val body = answers[request.url.queryParameter("action")] ?: return MockResponse(code = 500)
                return MockResponse(body = body)
            }
        }
        server.start()
        api = XtreamApi(OkHttpClient(), Credentials(server.url("/").toString(), "an na", "p/w"))
    }

    @After fun tearDown() = server.close()

    @Test fun account() = runBlocking {
        answers[null] = """{"user_info":{"auth":"1","status":"Active","exp_date":"1799999999","is_trial":"0","active_cons":0,
            "max_connections":"2","allowed_output_formats":["m3u8","ts"]},"server_info":{"timezone":"Europe/Berlin"}}"""
        val a = api.account()
        assertEquals(1799999999L, a.expiresAt)
        assertEquals(2, a.maxConnections)
        assertEquals(setOf("m3u8", "ts"), a.formats)
    }

    private fun expect(kind: XtreamException.Kind, block: suspend () -> Unit) = runBlocking {
        try { block(); fail("Fehler erwartet") } catch (e: XtreamException) {
            assertEquals(kind, e.kind)
            assertFalse("Zugangsdaten im Fehlertext", e.message!!.contains("an na") || e.message!!.contains("http"))
        }
    }

    @Test fun accountErrors() {
        answers[null] = """{"user_info":{"auth":0}}"""
        expect(XtreamException.Kind.AUTH) { api.account() }
        answers[null] = """{"user_info":{"auth":1,"status":"Expired"}}"""
        expect(XtreamException.Kind.EXPIRED) { api.account() }
        answers[null] = "<html>nginx</html>"
        expect(XtreamException.Kind.FORMAT) { api.account() }
        answers[null] = "[]"
        expect(XtreamException.Kind.FORMAT) { api.account() }
        answers.remove(null)
        expect(XtreamException.Kind.SERVER) { api.account() }
        server.close()
        expect(XtreamException.Kind.NETWORK) { api.account() }
    }

    @Test fun catalogKeepsOnlyGermanContentAndSurvivesMessyData() = runBlocking {
        answers["get_live_categories"] = """[{"category_id":"1","category_name":"DE | VOLLPROGRAMM"},{"category_id":2,"category_name":"UK | SPORTS"},
            {"category_id":"3","category_name":"DE | XXX"},{"category_id":"4","category_name":"MIXED"},{"category_id":null,"category_name":"kaputt"}]"""
        answers["get_live_streams"] = """[
            {"num":2,"name":"DE: RTL HD","stream_id":10,"stream_icon":"http://x/rtl.png","category_id":"1","tv_archive":0},
            {"num":"1","name":"DE: ZDF FHD","stream_id":"11","stream_icon":"","category_id":"1","tv_archive":1,"tv_archive_duration":"7"},
            {"num":3,"name":"DE: RTL 4K","stream_id":12,"stream_icon":null,"category_id":"1"},
            {"num":4,"name":"UK: BBC One","stream_id":13,"category_id":"2"},
            {"num":5,"name":"DE: Heiß","stream_id":14,"category_id":"3"},
            {"num":6,"name":"DE: DMAX","stream_id":15,"category_id":"4","category_ids":[4,1]},
            {"num":7,"name":null,"stream_id":16,"category_id":"1"}, "quatsch", null]"""
        answers["get_vod_categories"] = """[{"category_id":"20","category_name":"DE - ACTION"},{"category_id":"21","category_name":"FR | FILMS DE NOEL"}]"""
        answers["get_vod_streams"] = """{"0":{"name":"DE - Heat (1995)","stream_id":100,"rating":"8,3","added":"1700000000","category_id":"20","container_extension":"mkv"},
            "1":{"name":"Le Père Noël","stream_id":101,"category_id":"21"}}"""
        // Serien liefern Fehler 500 → alte Daten behalten, Rest trotzdem anzeigen
        val previous = Catalog(series = listOf(Series(1, "Dark", null, null, 2017, 0, listOf("9"))))
        val steps = mutableListOf<String>()
        val (c, warnings) = CatalogLoader(api) { 42 }.load(emptyMap(), previous, steps::add)

        assertEquals(listOf("ZDF", "RTL", "Heiß", "DMAX"), c.channels.map { it.name })
        assertEquals(listOf(12, 10), c.channels[1].variants.map { it.streamId })
        assertEquals("http://x/rtl.png", c.channels[1].logo)
        assertTrue(c.channels.single { it.name == "Heiß" }.adult)
        assertFalse(c.channels[0].adult)
        assertEquals(7, c.channels[0].archive?.archiveDays)
        assertEquals(listOf(Movie(100, "Heat", null, 8.3, 1995, 1700000000, listOf("20"), "mkv")), c.movies)
        assertEquals("Dark", c.series.single().name)
        assertEquals(1, warnings.size)
        assertEquals(3, steps.size)

        val shown = CatalogLoader(api).load(mapOf(CatalogLoader.ruleKey(ContentType.LIVE, "2") to CategoryRule.SHOW), null) {}.catalog
        assertTrue(shown.channels.any { it.name.contains("BBC") })
    }

    /** Wer die neue Suche nicht hat, soll auch keine grössere Liste im Speicher halten. */
    @Test fun castOfSeriesOnlyOnRequest() = runBlocking {
        answers["get_series"] = """[{"name":"DE - Dark","series_id":1,"category_id":"30","cast":"Michael Herbig, Sky du Mont"}]"""
        assertNull(api.series { _, _ -> true }.single().cast)
        assertEquals("Michael Herbig, Sky du Mont", XtreamApi(OkHttpClient(), api.credentials, people = true).series { _, _ -> true }.single().cast)
    }

    @Test fun emptyListsDoNotWipeWhatWasThere() = runBlocking {
        answers["get_live_categories"] = """[{"category_id":"1","category_name":"DE | VOLLPROGRAMM"}]"""
        answers["get_live_streams"] = """[{"num":1,"name":"DE: ZDF","stream_id":11,"category_id":"1"}]"""
        for (a in listOf("get_vod_categories", "get_vod_streams", "get_series_categories", "get_series")) answers[a] = "[]"
        val first = CatalogLoader(api).load(emptyMap(), null) {}
        assertTrue("Beim ersten Mal darf es keine Filme geben", first.warnings.isEmpty() && first.catalog.complete)

        val old = first.catalog.copy(movies = listOf(Movie(100, "Heat", null, 8.3, 1995, 0, listOf("20"), "mkv")), seriesCategories = first.catalog.liveCategories)
        val (c, warnings) = CatalogLoader(api).load(emptyMap(), old) {}
        assertEquals("Heat", c.movies.single().name)
        assertEquals(2, warnings.size)
        assertFalse(c.complete)

        answers["get_live_streams"] = "[]"
        expect(XtreamException.Kind.FORMAT) { CatalogLoader(api).load(emptyMap(), old) {} }
    }

    @Test fun emptyOrWrongAnswerIsAnErrorNotAnEmptyCatalog() {
        answers["get_vod_streams"] = ""
        expect(XtreamException.Kind.FORMAT) { api.movies { _, _ -> true } }
        answers["get_vod_streams"] = """{"user_info":{"auth":1}}"""
        expect(XtreamException.Kind.FORMAT) { api.movies { _, _ -> true } }
        answers["get_vod_streams"] = "[]"
        assertTrue(runBlocking { api.movies { _, _ -> true } }.isEmpty())
    }

    @Test fun seriesDetailsInBothShapes() = runBlocking {
        val ep = { id: Int, n: Int, s: Int -> """{"id":"$id","episode_num":$n,"title":"Dark - S0${s}E0$n - Titel $n","container_extension":"mkv","season":$s,"info":{"duration_secs":3000}}""" }
        answers["get_series_info"] = """{"info":{"plot":"P","backdrop_path":["http://b"]},"episodes":{"2":[${ep(3, 1, 2)}],"1":[${ep(2, 2, 1)},${ep(1, 1, 1)}]}}"""
        val a = api.seriesDetails(1)
        assertEquals(listOf(1, 2, 3), a.episodes.map { it.id })
        assertEquals("Titel 1", a.episodes[0].title)
        assertEquals(listOf(1, 2), a.seasons)
        assertEquals("http://b", a.backdrop)
        answers["get_series_info"] = """{"info":[],"episodes":[[${ep(1, 1, 1)}],[${ep(3, 1, 2)}]]}"""
        assertEquals(listOf(1, 3), api.seriesDetails(1).episodes.map { it.id })
        answers["get_series_info"] = """[]"""
        assertTrue(api.seriesDetails(1).episodes.isEmpty())
    }

    @Test fun movieDetailsWithEmptyInfoArray() = runBlocking {
        answers["get_vod_info"] = """{"info":[],"movie_data":{"container_extension":"mp4"}}"""
        val d = api.movieDetails(1)
        assertNull(d.plot)
        assertEquals("mp4", d.extension)
    }

    /** Nur manche Anbieter nennen die Bitrate. Unsinn zählt nicht als Grösse. */
    @Test fun sizeOnlyWhereTheBitrateMakesSense() = runBlocking {
        suspend fun film(info: String) = api.also { answers["get_vod_info"] = """{"info":{$info}}""" }.movieDetails(1)?.bytes
        assertEquals(4_500_000_000L, film(""""duration_secs":7200,"bitrate":"5000""""))
        assertNull(film(""""duration_secs":7200,"bitrate":0""")); assertNull(film(""""duration_secs":7200""")); assertNull(film(""""bitrate":5000""")); assertNull(film(""""duration_secs":7200,"bitrate":5000000"""))
        answers["get_series_info"] = """{"episodes":{"1":[{"id":"1","episode_num":1,"season":1,"title":"A","info":{"duration_secs":2400,"bitrate":4000}}]}}"""
        assertEquals(1_200_000_000L, api.seriesDetails(1).episodes.single().bytes)
    }

    @Test fun epgAndCatchup() = runBlocking {
        fun b(s: String) = Base64.getEncoder().encodeToString(s.toByteArray())
        answers["get_short_epg"] = """{"epg_listings":[
            {"title":"${b("Tagesschau für alle")}","description":"${b("Nachrichten")}","start":"2026-01-31 20:00:00","start_timestamp":"1000","stop_timestamp":"1900","has_archive":1},
            {"title":"Klartext!","description":null,"start_timestamp":"1900","stop_timestamp":"2800"}]}"""
        val p = api.shortEpg(5)
        assertEquals(listOf("Tagesschau für alle", "Klartext!"), p.map { it.title })
        assertEquals(0.5f, p[0].progress(1450), 0.001f)
        assertTrue(api.catchupUrl(5, p[0], "ts")!!.endsWith("/timeshift/an%20na/p%2Fw/15/2026-01-31:20-00/5.ts"))
        assertNull(api.catchupUrl(5, p[1], "ts"))
        assertTrue(api.liveUrl(5, "m3u8").endsWith("/live/an%20na/p%2Fw/5.m3u8"))
    }

    /** Was nach der Antwort noch in der Leitung steckt, darf nicht dort gelesen werden, wo gefragt wurde: In der App ist das der Hauptthread. */
    @Test fun answersAreClosedInTheBackground() {
        val closedOn = java.util.concurrent.LinkedBlockingQueue<Thread>()
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            val r = chain.proceed(chain.request())
            val body = object : okio.ForwardingSource(r.body.source()) { override fun close() { closedOn += Thread.currentThread(); super.close() } }
            r.newBuilder().body(body.buffer().asResponseBody()).build()
        }.build()
        val mine = XtreamApi(client, Credentials(server.url("/").toString(), "an na", "p/w"))
        answers[null] = """{"user_info":{"auth":1,"status":"Active"}}      """
        runBlocking { mine.account() }
        answers.remove(null)
        runBlocking { runCatching { mine.account() } }
        repeat(2) { assertTrue(closedOn.poll(5, java.util.concurrent.TimeUnit.SECONDS) !== Thread.currentThread()) }
    }

    @Test fun largeListsAreStreamed() = runBlocking {
        answers["get_vod_streams"] = (1..120_000).joinToString(",", "[", "]") {
            """{"num":$it,"name":"${if (it % 100 == 0) "DE" else "FR"} - Film $it","stream_id":$it,"category_id":"1","plot":"${"x".repeat(80)}"}"""
        }
        val t = System.nanoTime()
        assertEquals(1200, api.movies { n, _ -> n.startsWith("DE") }.size)
        println("120k Einträge in ${(System.nanoTime() - t) / 1_000_000} ms")
    }
}
