package app.meinplayer.car

import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Aus einer Playlist kommt nie eine Adresse und nie ein Zugang heraus. */
class PlaylistTest {
    private val base = "http://panel.beispiel.test:8080/live/anna/geheim/7.m3u8?token=abc".toHttpUrl()
    private val secrets = listOf("anna", "geheim", "panel.beispiel.test")
    private val seen = mutableListOf<String>()
    private fun rewrite(text: String, hidden: List<String> = secrets) = Playlist.rewrite(text, base, hidden) { u -> seen += u.toString(); "draht://${"a".repeat(32)}/${seen.size}" }

    @Test fun segmentsKeysAndMaps() {
        val out = rewrite("""
            #EXTM3U
            #EXT-X-VERSION:3
            #EXT-X-TARGETDURATION:6
            #EXT-X-MEDIA-SEQUENCE:42
            #EXT-X-KEY:METHOD=AES-128,URI="/key?user=anna&pass=geheim",IV=0x0000000000000000000000000000002A
            #EXT-X-MAP:URI="init.mp4",BYTERANGE="700@0"
            #EXTINF:5.96,anna schaut
            /hls/anna/geheim/42.ts
            #EXTINF:6,
            //cdn.beispiel.test/43.ts?x=geheim
        """.trimIndent())!!
        assertEquals(
            """
            #EXTM3U
            #EXT-X-VERSION:3
            #EXT-X-TARGETDURATION:6
            #EXT-X-MEDIA-SEQUENCE:42
            #EXT-X-KEY:METHOD=AES-128,URI="draht://${"a".repeat(32)}/1",IV=0x0000000000000000000000000000002A
            #EXT-X-MAP:URI="draht://${"a".repeat(32)}/2",BYTERANGE="700@0"
            #EXTINF:5.96,
            draht://${"a".repeat(32)}/3
            #EXTINF:6,
            draht://${"a".repeat(32)}/4

            """.trimIndent(), out,
        )
        assertEquals(listOf("http://panel.beispiel.test:8080/key?user=anna&pass=geheim", "http://panel.beispiel.test:8080/live/anna/geheim/init.mp4", "http://panel.beispiel.test:8080/hls/anna/geheim/42.ts", "http://cdn.beispiel.test/43.ts?x=geheim"), seen)
    }

    @Test fun masterPlaylists() {
        val out = rewrite("#EXTM3U\n#EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID=\"ton\",NAME=\"anna\",URI=\"ton.m3u8\",X-WER=\"geheim\"\n#EXT-X-MEDIA:TYPE=SUBTITLES,GROUP-ID=\"u\",NAME=\"x\",URI=\"u.m3u8\"\n#EXT-X-STREAM-INF:BANDWIDTH=2000000,CODECS=\"avc1.64001f,mp4a.40.2\",RESOLUTION=1280x720,AUDIO=\"ton\"\nhd.m3u8\n")!!
        assertTrue(out, "TYPE=AUDIO,GROUP-ID=\"1\",NAME=\"1\",URI=\"draht://" in out); assertTrue(out, "CODECS=\"avc1.64001f,mp4a.40.2\"" in out); assertTrue(out, "AUDIO=\"1\"" in out); assertFalse(out, "SUBTITLES" in out); assertEquals(2, seen.size)
    }

    /** Alles, womit ein Anbieter etwas hinüberschmuggeln könnte. */
    @Test fun whatIsNotNeededStaysHere() {
        val out = rewrite("#EXTM3U\n# http://anna:geheim@panel.beispiel.test\n#EXT-X-SESSION-DATA:DATA-ID=\"x\",VALUE=\"geheim\"\n#EXT-X-DATERANGE:ID=\"anna\",X=\"http://a/b\"\n#EXT-X-DEFINE:NAME=\"p\",VALUE=\"geheim\"\n#EXTVLCOPT:http-user-agent=anna\n#EXTINF:4,http://panel.beispiel.test\na.ts\n")!!
        assertEquals("#EXTM3U\n#EXTINF:4,\ndraht://${"a".repeat(32)}/1\n", out)
    }

    @Test fun whatCannotBeRewrittenIsRefused() {
        for (bad in listOf("skd://abc", "data:text/plain;base64,AA", "ftp://panel.beispiel.test/a.ts")) assertNull(bad, rewrite("#EXTM3U\n#EXT-X-KEY:METHOD=AES-128,URI=\"$bad\"\n#EXTINF:4,\na.ts\n"))
        // In einer Angabe versteckt, die sonst durchkommt.
        assertNull(rewrite("#EXTM3U\n#EXT-X-KEY:METHOD=AES-128,URI=\"k\",KEYFORMAT=\"geheim\"\n"))
        assertNull(rewrite("#EXTM3U\n#EXT-X-PLAYLIST-TYPE:http://panel.beispiel.test/\n")); assertNull(rewrite("#EXTM3U\n#EXT-X-PROGRAM-DATE-TIME:ANNA\n"))
        assertNull(rewrite("#EXTM3U\n#EXTINF:geheim,\na.ts\n"))
    }

    /** Ein Name aus Ziffern, angehängt an anderes. Gruppen bekommen eigene Nummern, der Rest hat eine feste Form. */
    @Test fun aNumberAsNameStaysHereToo() {
        val login = listOf("73529184", "4711"); val head = "#EXTM3U\n#EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID=\"aud_73529184\",LANGUAGE=\"de-4711\",NAME=\"u\",URI=\"ton.m3u8\"\n"
        val out = rewrite("$head#EXT-X-STREAM-INF:BANDWIDTH=2000000,CODECS=\"u73529184\",VIDEO=\"73529184\",AUDIO=\"aud_73529184\",CLOSED-CAPTIONS=NONE\nhd.m3u8\n", login)!!
        assertEquals("#EXTM3U\n#EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID=\"1\",NAME=\"1\",URI=\"draht://${"a".repeat(32)}/1\"\n#EXT-X-STREAM-INF:BANDWIDTH=2000000,VIDEO=\"2\",AUDIO=\"1\",CLOSED-CAPTIONS=NONE\ndraht://${"a".repeat(32)}/2\n", out)
        for (bad in listOf("#EXT-X-KEY:METHOD=AES-128,URI=\"k\",KEYFORMAT=\"u73529184\"", "#EXT-X-PLAYLIST-TYPE:U_73529184", "#EXT-X-MEDIA-SEQUENCE:u73529184", "#EXT-X-MEDIA-SEQUENCE:73529184")) assertNull(bad, rewrite("#EXTM3U\n$bad\n#EXTINF:4,\na.ts\n", login))
        for (text in listOf("aud_73529184", "u73529184", "73529184-x")) assertFalse(text, Playlist.clean(text, login)); for (text in listOf("BANDWIDTH=1473529184", "IV=0xA4711F", "avc1.4711", "1.4711")) assertTrue(text, Playlist.clean(text, login))
    }

    /** Was Anbieter wirklich schicken, kommt weiterhin durch. */
    @Test fun whatThePlayerNeedsGetsThrough() {
        for (line in listOf("#EXT-X-PROGRAM-DATE-TIME:2026-12-31T10:00:00.000+01:00", "#EXT-X-PLAYLIST-TYPE:EVENT", "#EXT-X-BYTERANGE:700@0", "#EXT-X-START:TIME-OFFSET=-12.5,PRECISE=YES", "#EXT-X-KEY:METHOD=NONE", "#EXT-X-KEY:METHOD=SAMPLE-AES-CTR,IV=0xAB,KEYFORMAT=\"identity\",KEYFORMATVERSIONS=\"1/2\"",
            "#EXT-X-MEDIA:TYPE=CLOSED-CAPTIONS,LANGUAGE=\"de-CH\",DEFAULT=NO,INSTREAM-ID=\"CC1\"", "#EXT-X-MEDIA:TYPE=AUDIO,CHANNELS=\"16/JOC\"", "#EXT-X-STREAM-INF:BANDWIDTH=2000000,CODECS=\"hvc1.2.4.L153.B0,ec-3\",RESOLUTION=1920x1080,FRAME-RATE=29.970"))
            assertTrue(line, line in rewrite("#EXTM3U\n$line\n#EXTINF:4,\na.ts\n").orEmpty())
        assertTrue("#EXT-X-TARGETDURATION:10" in rewrite("#EXTM3U\n#EXT-X-TARGETDURATION: 10\n#EXTINF: 4,\na.ts\n")!!)
    }

    /** Ein Zugang aus lauter Ziffern steckt zufällig auch in einer Bandbreite. */
    @Test fun numbersAreNotSecretsByChance() {
        val text = "#EXTM3U\n#EXT-X-STREAM-INF:BANDWIDTH=2123456\na.m3u8\n"
        assertTrue(rewrite(text, listOf("123456")) != null); assertNull(rewrite(text, listOf("2123456")))
    }
}
