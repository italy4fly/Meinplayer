package app.meinplayer.auto

import android.media.MediaCodecInfo
import android.media.MediaFormat
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.datasource.DataSpec
import androidx.test.core.app.ApplicationProvider
import app.meinplayer.draht.CutException
import app.meinplayer.draht.Draht
import app.meinplayer.draht.FakeHost
import app.meinplayer.draht.Hitch
import app.meinplayer.draht.Play
import app.meinplayer.draht.Why
import app.meinplayer.draht.Wish
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.MediaCodecInfoBuilder
import org.robolectric.shadows.ShadowMediaCodecList
import java.io.IOException
import java.io.InterruptedIOException
import kotlin.concurrent.thread

/** Robolectric kennt keine Decoder; diese beiden sagen nur, dass es sie gäbe. */
internal fun someDecoders() {
    fun one(name: String, type: String, w: Int = 0) = MediaCodecInfoBuilder.newBuilder().setName(name).setCapabilities(MediaCodecInfoBuilder.CodecCapabilitiesBuilder.newBuilder().setMediaFormat(MediaFormat().apply { setString(MediaFormat.KEY_MIME, type) }).setProfileLevels(arrayOf(MediaCodecInfo.CodecProfileLevel().apply { profile = if (w > 0) MediaCodecInfo.CodecProfileLevel.AVCProfileHigh else MediaCodecInfo.CodecProfileLevel.AACObjectLC; level = if (w > 0) MediaCodecInfo.CodecProfileLevel.AVCLevel51 else 0 })).apply { if (w > 0) setColorFormats(intArrayOf(MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible)) }.build()).build()
    androidx.media3.exoplayer.mediacodec.MediaCodecUtil.clearDecoderInfoCache()
    ShadowMediaCodecList.addCodec(one("test.avc", "video/avc", 1)); ShadowMediaCodecList.addCodec(one("test.aac", "audio/mp4a-latm"))
}

/** Der echte Player und die echte Leitung gegen die erfundene Haupt-App. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class PlayerTest {
    private val app = ApplicationProvider.getApplicationContext<CarApp>()
    private val host = FakeHost()
    private val log = mutableListOf<String>(); private val hitches = mutableListOf<Hitch>(); private var ends = 0
    private val exo = ExoFilm(app, log::add).also { it.ear = object : FilmEar { override fun hitch(hitch: Hitch) { hitches += hitch }; override fun ended() { ends++ }; override fun paused() = Unit } }
    private val player get() = exo.player!!

    @Before fun decoders() = someDecoders()
    @After fun close() = exo.close()

    private fun start(key: String, at: Long? = null): Play = host.start(Wish(key, at = at)).play!!.also { exo.open(it, host) }
    private fun loaded() = until { exo.player?.let { !it.currentTracks.isEmpty } == true }
    private fun types() = player.currentTracks.groups.map { it.getTrackFormat(0).sampleMimeType!! }.sorted()
    private fun res(name: String) = javaClass.getResourceAsStream("/$name")!!.use { it.readBytes() }

    /** Datei gefunden, gelesen und genau so lang, wie sie ist. */
    @Test fun realFilmOpensAndLastsAsLongAsPromised() {
        start("movie:55", 42_000); loaded(); assertEquals(90_000.0, exo.durationMs.toDouble(), 100.0); assertEquals(listOf("audio/mp4a-latm", "video/avc"), types()); assertEquals(42_000, exo.positionMs)
        assertEquals("Kein Wiederholen", Player.REPEAT_MODE_OFF, player.repeatMode); assertTrue(hitches.isEmpty()); assertTrue(C.TRACK_TYPE_TEXT in player.trackSelectionParameters.disabledTrackTypes)
    }

    @Test fun `ein Sprung liest mittendrin weiter, nie über zwei Verbindungen`() {
        host.film = res("testfilm.mp4"); start("movie:55", 0); loaded(); val before = host.calls.size; exo.seekTo(80_000)
        until { host.calls.drop(before).any { it.startsWith("open") && it.substringAfterLast(' ').toLong() > 1_000_000 } || player.bufferedPosition > 80_000 }; assertEquals(80_000, exo.positionMs); assertEquals(1, host.mostAtOnce); assertTrue(hitches.isEmpty())
    }

    @Test fun `ein Sender als fortlaufender Strom`() { host.stream = res("sample.ts"); start("live:s0"); loaded(); assertTrue(types().toString(), "video/avc" in types()); assertTrue(hitches.isEmpty()); assertEquals(-1, host.calls.indexOf("again LOST")) }

    @Test fun `ein Sender als umgeschriebene Playlist`() { host.stream = res("sample.ts"); host.hls = true; start("live:s0"); loaded(); assertTrue(types().toString(), "video/avc" in types()); assertTrue(host.calls.toString(), host.calls.any { it.startsWith("open 1 ") }) }

    /** Ein hängender Anbieter darf weder Sprung noch Schliessen aufhalten. */
    @Test fun `Beenden geht auch, wenn die Leitung stumm ist`() { host.stream = ByteArray(0); start("live:s0"); until { host.openNow == 1 }; val t = System.nanoTime(); exo.close(); assertTrue((System.nanoTime() - t) / 1_000_000 < 1_000); host.stop(null, 0, 0); assertEquals(0, host.openNow) }

    @Test fun `kurze Aussetzer versucht der Player selbst, dreimal`() { host.refuseOpen.addAll(List(3) { Why.NO_NET }); start("movie:55", 0); loaded(); assertTrue(hitches.isEmpty()); assertEquals(1, host.calls.count { it.startsWith("start") }) }
    @Test fun `danach ist die Haupt-App dran`() { host.refuseOpen.addAll(List(9) { Why.SERVER }); start("movie:55", 0); until { hitches.isNotEmpty() }; assertEquals(listOf(Hitch.LOST), hitches); assertEquals(4, host.calls.count { it.startsWith("open") }) }
    @Test fun `bei allem anderen gleich`() { host.refuseOpen += Why.EXPIRED; start("movie:55", 0); until { hitches.isNotEmpty() }; assertEquals(1, host.calls.count { it.startsWith("open") }) }
    @Test fun `Unlesbares ist ein Formatfehler`() { host.film = ByteArray(50_000) { 7 }; start("movie:55", 0); until { hitches.isNotEmpty() }; assertEquals(log.toString(), Hitch.FORMAT, hitches.first()) }
    /** Nur Ton gibt es im Auto nicht. */
    @Test fun `ohne Bild läuft nichts`() { ShadowMediaCodecList.reset(); androidx.media3.exoplayer.mediacodec.MediaCodecUtil.clearDecoderInfoCache(); start("movie:55", 0); until { hitches.isNotEmpty() }; assertEquals(log.toString(), Hitch.FORMAT, hitches.first()) }

    /** Der echte ExoPlayer: Verliert er den Ton nur kurz, darf er danach nicht von selbst weiterspielen. */
    @Test fun audioFocusLossNeverResumesByItself() {
        start("movie:55", 0); idle(); val player = player; assertTrue(player.playWhenReady)
        // Den Ton holt sich ExoPlayer auf einem eigenen Faden, darum mit echter Geduld warten.
        val audio = shadowOf(app.getSystemService(android.media.AudioManager::class.java))
        until { audio.lastAudioFocusRequest != null }
        val focus = audio.lastAudioFocusRequest.audioFocusRequest?.let { android.media.AudioFocusRequest::class.java.getMethod("getOnAudioFocusChangeListener").invoke(it) as android.media.AudioManager.OnAudioFocusChangeListener } ?: audio.lastAudioFocusRequest.listener
        focus.onAudioFocusChange(android.media.AudioManager.AUDIOFOCUS_LOSS_TRANSIENT); until { !player.playWhenReady }
        focus.onAudioFocusChange(android.media.AudioManager.AUDIOFOCUS_GAIN); repeat(20) { Thread.sleep(20); idle() }
        assertFalse(player.playWhenReady); assertFalse(exo.playing); assertTrue(log.toString(), log.any { "Ton" in it })
        assertEquals(C.USAGE_MEDIA, player.audioAttributes.usage)
        exo.close(); assertNull(exo.player)
    }

    // ---- Die Leitung ----

    private fun read(d: WireDataSource): ByteArray { val out = java.io.ByteArrayOutputStream(); val b = ByteArray(7_000); while (true) { val n = d.read(b, 0, b.size); if (n < 0) return out.toByteArray(); out.write(b, 0, n) } }

    @Test fun `öffnet nur den Draht`() {
        val d = WireDataSource(host); host.start(Wish("movie:55"))
        for (bad in listOf("http://example.com/a.ts", "https://example.com/", "file:///data/data/x", "content://x/y", "android.resource://x/1", "draht://kurz/1", "data:text/plain,a")) { assertEquals(bad, Why.FORMAT, assertThrows(bad, CutException::class.java) { d.open(DataSpec(android.net.Uri.parse(bad))) }.why); d.close() }
        assertEquals(0, host.calls.count { it.startsWith("open") })
    }

    @Test fun `liest ab jeder Stelle genau, was da ist`() {
        val p = host.start(Wish("movie:55")).play!!; val d = WireDataSource(host); val uri = android.net.Uri.parse(Draht.address(p.ticket, p.part))
        assertEquals(host.film.size.toLong(), d.open(DataSpec(uri))); assertArrayEquals(host.film, read(d)); assertEquals(uri, d.uri); d.close(); assertNull(d.uri)
        assertEquals(1_000L, d.open(DataSpec(uri, 500, 1_000))); assertArrayEquals(host.film.copyOfRange(500, 1_500), read(d)); d.close()
        host.cut = 40_000 to Why.EXPIRED; d.open(DataSpec(uri)); assertEquals(Why.EXPIRED, assertThrows(CutException::class.java) { read(d) }.why); d.close()
    }

    @Test fun `eine stumme Leitung lässt sich unterbrechen`() {
        host.stream = ByteArray(0); val p = host.start(Wish("live:s0")).play!!; val d = WireDataSource(host); d.open(DataSpec(android.net.Uri.parse(Draht.address(p.ticket, p.part))))
        var got: IOException? = null; val t = thread { try { d.read(ByteArray(10), 0, 10) } catch (e: IOException) { got = e } }; Thread.sleep(200); t.interrupt(); t.join(2_000); assertFalse(t.isAlive); assertTrue(got is InterruptedIOException); d.close(); host.stop(null, 0, 0)
    }
}
