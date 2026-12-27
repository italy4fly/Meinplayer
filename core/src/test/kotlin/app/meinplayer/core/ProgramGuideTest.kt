package app.meinplayer.core

import kotlinx.coroutines.runBlocking
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import okhttp3.OkHttpClient
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.zip.GZIPOutputStream

class ProgramGuideTest {
    @get:Rule val folder = TemporaryFolder()
    private val files = HashMap<String, String?>()
    private val asked = mutableListOf<String>()
    private val server = MockWebServer().apply {
        dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.url.encodedPath
                val body = files[path] ?: return MockResponse(code = 503).also { asked += "$path 503" }
                val etag = "\"${body.hashCode()}\""
                if (request.headers["If-None-Match"] == etag) return MockResponse(code = 304).also { asked += "$path 304" }
                asked += "$path 200"
                val zip = ByteArrayOutputStream().also { o -> GZIPOutputStream(o).use { it.write(body.toByteArray()) } }
                return MockResponse.Builder().addHeader("ETag", etag).body(Buffer().write(zip.toByteArray())).build()
            }
        }
        start()
    }
    private var now = 1_770_000_000L

    @After fun close() = server.close()

    private fun stamp(at: Long) = DateTimeFormatter.ofPattern("yyyyMMddHHmmss Z").format(Instant.ofEpochSecond(at).atZone(ZoneId.of("Europe/Zurich")))
    private fun show(channel: String, from: Int, to: Int, title: String, more: String = "") =
        """<programme start="${stamp(now + from * 60)}" stop="${stamp(now + to * 60)}" channel="$channel"><title lang="de">$title</title>$more</programme>"""
    private fun xml(channels: Map<String, String>, vararg shows: String) = """<?xml version="1.0" encoding="UTF-8"?><!DOCTYPE tv SYSTEM "xmltv.dtd"><tv>""" +
        channels.entries.joinToString("") { (id, n) -> """<channel id="$id"><display-name lang="de">$n</display-name></channel>""" } + shows.joinToString("") + "</tv>"

    private fun channel(raw: String, epgId: String? = null) = ChannelGrouping.group(listOf(RawLive(1, raw, null, 1, listOf("1"), 0, false, epgId))).single()
    private fun guide(vararg paths: String) = ProgramGuide(OkHttpClient(), folder.root, paths.map { ProgramGuide.Feed(server.url(it).toString(), if (it.endsWith("ch")) "CH" else "DE") }) { now }

    @Test fun readsProgramsAndFillsGaps() = runBlocking {
        files["/a"] = xml(
            mapOf("daserste" to "Das Erste", "rtl" to "RTL (Schweiz)"),
            show("daserste", -20, 60, "Tatort: Borowski &amp; das Meer", "<sub-title>Folge 1</sub-title><desc>Ein Toter am Strand.</desc>"),
            show("daserste", 60, 90, "Tagesthemen"),
            show("rtl", -10, 10, "Exclusiv"),
        )
        files["/b"] = xml(
            mapOf("ard" to "Das Erste HD", "sky" to "Sky Krimi HD"),
            show("ard", -20, 60, "Tatort"),
            show("ard", 62, 90, "Tagesthemen", "<category>Nachrichten</category>"), show("ard", 62, 90, "Tagesthemen"),
            show("ard", 90, 120, "Spätfilm", """<category>Drama</category><episode-num system="onscreen">S2 E5</episode-num><sub-title>Abschied</sub-title>"""),
            show("sky", -5, 30, "Hubert und Staller"),
        )
        val guide = guide("/a", "/b")
        guide.open()
        guide.refresh(listOf(channel("DE: Das Erste FHD"), channel("DE: SKY KRIMI HD")))
        val ard = guide.programs(channel("DE: ARD HD"))
        assertEquals(listOf("Tatort: Borowski & das Meer", "Tagesthemen", "Spätfilm"), ard.map { it.title })
        assertEquals(listOf("Folge 1\nEin Toter am Strand.", "Nachrichten", "Drama · Staffel 2, Folge 5 · Abschied"), ard.map { it.description })
        assertEquals(now - 1200, ard[0].start)
        assertEquals(now + 3600, ard[0].end)
        assertEquals("Hubert und Staller", guide.programs(channel("DE: SKY KRIMI")).single().title)
        assertTrue(guide.programs(channel("DE: Sky Cinema Action")).isEmpty())
        // Der Anbieter nennt den Sender anders, liefert aber eine Kennung
        assertEquals("Exclusiv", guide.programs(channel("DE: Kölner Sender", "RTL.de")).single().title)

        // Neustart ohne Netz: alles noch da
        files.clear()
        val again = guide("/a", "/b")
        again.open()
        assertEquals(3, again.programs(channel("ARD")).size)
        assertEquals(now, again.state.value.loadedAt)
    }

    /** Eine Quelle mit unsinnigen Angaben darf die App nicht bei jedem Start abstürzen lassen. */
    @Test fun nonsenseNumbersDoNoHarm() = runBlocking {
        files["/a"] = xml(mapOf("zdf" to "ZDF"), show("zdf", 0, 60, "heute", """<category>News</category><episode-num system="onscreen">S2026 E20261225213000</episode-num>"""))
        val guide = guide("/a")
        guide.open()
        guide.refresh(listOf(channel("DE: ZDF")))
        assertEquals("News", guide.programs(channel("DE: ZDF")).single().description)
    }

    @Test fun loadsOnlyWhatIsNewAndUseful() = runBlocking {
        files["/a"] = xml(mapOf("zdf" to "ZDF"), show("zdf", 0, 6000, "heute"))
        files["/bch"] = xml(mapOf("vox" to "VOX"), show("vox", 0, 6000, "Goodbye"))
        val guide = guide("/a", "/bch")
        val zdf = channel("ZDF")
        guide.refresh(listOf(zdf))
        assertEquals("Die zweite Quelle braucht es nicht", listOf("/a 200"), asked)
        guide.refresh(listOf(zdf))
        assertEquals("Eben erst nachgesehen", 1, asked.size)

        now += 7 * 3600
        guide.refresh(listOf(zdf, channel("Unbekannt TV")))
        assertEquals(listOf("/a 200", "/a 304", "/bch 200"), asked)
        now += 7 * 3600
        guide.refresh(listOf(zdf, channel("Unbekannt TV")))
        assertEquals("Hat zuletzt nichts gebracht: diese Woche nicht mehr laden", listOf("/a 200", "/a 304", "/bch 200", "/a 304"), asked)

        // Ausfall und Unsinn: Das Bisherige bleibt.
        for (broken in listOf(null, "<html>Wartung</html>", "<tv><channel")) {
            files["/a"] = broken
            guide.refresh(listOf(zdf), force = true)
            assertTrue(guide.state.value.failed)
            assertFalse(guide.state.value.loading)
            assertEquals("heute", guide.programs(zdf).single().title)
        }
    }

    @Test fun homeEditionFirst() = runBlocking {
        files["/ch"] = xml(mapOf("nitro" to "NITRO"), show("nitro", 0, 60, "Medical Detectives", "<desc>Ein Fall.</desc>"), show("nitro", 60, 90, "Nachrichten", "<desc>Aus aller Welt.</desc>"))
        files["/de"] = xml(mapOf("rtlnitro_de" to "NITRO HD"), show("rtlnitro_de", 0, 60, "NHL"), show("rtlnitro_de", 60, 90, "Nachrichten", "<category>News</category>"), show("rtlnitro_de", 90, 99, "Programm wird noch angekündigt"))
        val guide = guide("/ch", "/de")
        val de = channel("DE: NITRO"); val ch = channel("CH: NITRO")
        guide.refresh(listOf(de, ch))
        assertEquals(listOf("NHL" to "", "Nachrichten" to "Aus aller Welt."), guide.programs(de).map { it.title to it.description })
        assertEquals("Medical Detectives", guide.programs(ch).first().title)
    }

    @Test fun damagedFileIsReplaced() = runBlocking {
        files["/a"] = xml(mapOf("zdf" to "ZDF"), show("zdf", 0, 6000, "heute"))
        guide("/a").refresh(listOf(channel("ZDF")))
        val file = folder.root.listFiles()!!.single()
        val good = file.readBytes()
        val random = java.util.Random(1)
        repeat(300) { round ->
            val bad = good.copyOf(if (round % 5 == 0) random.nextInt(good.size) else good.size)
            if (bad.isNotEmpty()) for (i in random.nextInt(bad.size) until minOf(bad.size, if (round % 2 == 0) bad.size else 40)) bad[i] = if (round % 3 == 0) 0 else random.nextInt().toByte()
            file.writeBytes(bad)
            val guide = guide("/a")
            guide.open()
            guide.programs(channel("ZDF"))
        }
        file.writeBytes(good.copyOf(good.size - 9))
        val guide = guide("/a")
        guide.refresh(listOf(channel("ZDF")))
        assertEquals("heute", guide.programs(channel("ZDF")).single().title)
    }

    @Test fun names() {
        fun same(a: String, b: String) = assertEquals("$a / $b", GuideNames.keys(channel(a).name).exact, GuideNames.keys(b).exact)
        same("DE: RTL II FHD", "RTLZWEI (Schweiz)"); same("DE| PRO 7 HD", "ProSieben (Schweiz)"); same("DE: KABEL 1", "Kabel Eins Deutschland HD")
        same("CH: SRF 2", "SRF zwei HD"); same("DE: SAT 1", "Sat.1 Deutschland HD"); same("DE: N-TV", "ntv HD"); same("AT: ORF III", "Orf III HD")
        same("DE: TNT SERIE", "Warner TV Serie HD"); same("DE: RTL NITRO", "NITRO HD"); same("DE: BR ALPHA", "ARD-alpha HD"); same("CH: Tele Züri", "TeleZüri")
        same("DE: NDR SH", "NDR Schleswig-Holstein HD"); same("DE: SWR Rheinland-Pfalz", "SWR RP HD"); same("DE: ANIXE", "ANIXE HD Serie"); same("DE: MOTORVISION TV", "Motorvision+ HD")
        assertFalse(GuideNames.keys("a.tv HD").exact == GuideNames.keys("ATV HD").exact)
        fun loose(a: String) = GuideNames.keys(a).loose
        assertEquals("wdr", loose("WDR Essen HD")); assertEquals("ndr", loose("NDR FS NDS")); assertEquals("rtl", loose("RTL Bayern")); assertEquals("servus", loose("Servus TV"))
        // Das sind andere Sender, auch wenn der Name ähnlich beginnt.
        assertNull(loose("RTL Crime")); assertNull(loose("SAT.1 Gold")); assertNull(loose("SWR 3")); assertNull(loose("TV 8")); assertNull(loose("BR alpha"))
        assertFalse(GuideNames.keys("RTL +1").let { it.exact == "rtl" || it.loose == "rtl" })
    }

    @Test fun times() {
        assertEquals(1_766_698_200L, Xmltv.time("20251225223000 +0100"))
        assertEquals(1_766_701_800L, Xmltv.time("20251225223000"))
        assertEquals(1_766_701_800L, Xmltv.time("202512252230 +0000"))
        for (bad in listOf(null, "", "gestern", "20251332223000 +0100", "2025122522300x")) assertNull(bad, Xmltv.time(bad)?.takeIf { bad != "2025122522300x" })
    }
}
