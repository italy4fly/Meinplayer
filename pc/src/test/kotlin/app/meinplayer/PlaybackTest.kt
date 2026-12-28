package app.meinplayer

import app.meinplayer.core.Credentials
import app.meinplayer.core.Episode
import app.meinplayer.playback.Playable
import app.meinplayer.playback.Status
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.swing.Swing
import kotlinx.coroutines.withContext
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** Die Steuerung mit einem erfundenen Anbieter und einem Player, der nur so tut. */
class PlaybackTest {
    @get:Rule val folder = TemporaryFolder()
    private val server = DemoServer()
    private val engine = FakeEngine()
    private lateinit var graph: Graph
    private val player get() = graph.player
    private val state get() = player.state.value
    private val library get() = graph.repository.library.value!!

    private fun <T> ui(action: suspend () -> T): T = runBlocking { withContext(Dispatchers.Swing) { action() } }
    private fun until(what: String, seconds: Int = 10, condition: () -> Boolean) {
        val end = System.nanoTime() + seconds * 1_000_000_000L
        while (!ui { condition() }) { check(System.nanoTime() < end) { "Kam nicht: $what. Zustand $state, ${engine.calls}" }; Thread.sleep(20) }
    }

    @Before fun login() {
        graph = ui { Graph(folder.root, engine, emptyList()) }
        ui { graph.repository.login(Credentials(server.address, "anna", "geheim")) }
        until("Katalog") { graph.repository.library.value?.isEmpty == false }
    }
    @After fun close() { ui { player.stop() }; server.http.close() }

    private fun channel(name: String) = library.channels.first { it.name == name }
    private fun live(name: String) = ui { player.playLive(channel(name), library.channels) }

    @Test fun `ein Sender laeuft und gibt beim Anhalten die Leitung frei`() {
        live("ZDF")
        assertEquals(Status.PLAYING, state.status)
        assertTrue(player.expanded.value)
        // Von selbst eingeschaltete Untertitel gehen wieder aus.
        assertTrue("text -1" in engine.calls)
        ui { player.togglePlay() }
        assertEquals(Status.PAUSED, state.status)
        assertNull(engine.url)
        ui { player.togglePlay() }
        assertEquals(Status.PLAYING, state.status)
        ui { player.stop() }
        assertNull(state.item); assertNull(engine.url); assertFalse(player.expanded.value)
    }

    @Test fun `schnelles Umschalten oeffnet nur den letzten Sender`() {
        live("ZDF")
        engine.calls.clear()
        ui { repeat(3) { player.step(1) } }
        assertEquals("ProSieben", state.item!!.title.let { library.channels[library.channels.indexOfFirst { c -> c.name == "ZDF" } + 3].name; it })
        until("Bild") { state.status == Status.PLAYING }
        assertEquals(1, engine.calls.count { it.startsWith("open") })
    }

    @Test fun `ein toter Stream weicht auf eine andere Qualitaet aus`() {
        live("ZDF")
        val best = ui { engine.url!!.substringAfterLast('/').substringBefore('.') }
        ui { player.stop() }
        engine.works = { "/$best." !in it }
        live("ZDF")
        until("andere Qualität") { state.status == Status.PLAYING }
        assertTrue((state.item as Playable.Live).variant.streamId.toString() != best)
    }

    @Test fun `ist alles tot, steht da warum`() {
        engine.works = { false }
        ui { player.playMovie(library.movies.first()) }
        until("Meldung", 20) { state.status == Status.ERROR }
        assertTrue(state.error!!, state.error!!.isNotBlank())
        assertNull(engine.url)
        engine.works = { true }
        ui { player.retry() }
        assertEquals(Status.PLAYING, state.status)
    }

    @Test fun `ein Film geht dort weiter, wo er aufgehoert hat`() {
        val movie = library.movies.first()
        ui { player.playMovie(movie); engine.listener!!.onTime(1_200_000); player.stop() }
        // Ein paar Sekunden zurück, um wieder hineinzufinden.
        assertTrue(ui { player.resumePosition(Playable.Film(movie)) } in 1_170_000..1_200_000)
        ui { player.playMovie(movie) }
        assertTrue(engine.start > 1_100_000)
        ui { player.playMovie(movie, fromStart = true) }
        until("von vorn") { engine.start == 0L && state.status == Status.PLAYING }
    }

    @Test fun `bricht ein Film ab, meldet VLC ein Ende, und es geht an der Stelle weiter`() {
        ui { player.playMovie(library.movies.first()); engine.listener!!.onTime(1_200_000); engine.listener!!.onEnd() }
        assertEquals(Status.LOADING, state.status)
        until("Fortsetzung") { state.status == Status.PLAYING }
        assertTrue(engine.start in 1_170_000..1_200_000)
    }

    @Test fun `nach einer Folge kommt die naechste, und die Tonspur bleibt`() {
        val series = library.series.first()
        val details = ui { graph.repository.seriesDetails(series.id)!! }
        val show = Playable.Show(series, details.episodes.first { it.season > 0 }, details.episodes)
        ui { player.playEpisode(show); player.selectAudio(engine.tracks.value.audio[1]) }
        engine.calls.clear()
        ui { engine.listener!!.onTime(engine.length - 500); engine.listener!!.onEnd() }
        fun now(): Episode = (state.item as Playable.Show).episode
        assertEquals(show.next, now())
        assertTrue("${engine.calls}", "ton 2" in engine.calls)
        // Ohne die Automatik bleibt die Folge am Ende stehen.
        ui { graph.user.settings { it.copy(autoNext = false) }; engine.listener!!.onTime(engine.length - 500); engine.listener!!.onEnd() }
        assertEquals(Status.ENDED, state.status)
    }

    @Test fun `Lautstaerke ueberlebt den Neustart`() {
        ui { player.setVolume(35); player.shutdown() }
        assertEquals(35, Prefs(folder.root).values.volume)
        assertTrue("release" in engine.calls)
    }

    @Test fun `Gemerktes ueberlebt mehrmaliges Speichern`() {
        // Unter Windows ersetzt ein einfaches Umbenennen keine Datei: Es zaehlte sonst nur das erste Mal.
        ui { listOf("live:a", "live:b", "live:c").forEach { graph.user.toggleFavorite(it); graph.user.flush() } }
        val again = ui { Graph(folder.root, FakeEngine(), emptyList()) }
        assertEquals(listOf("live:c", "live:b", "live:a"), again.user.data.value.favorites)
        // Das zeitversetzte Speichern darf gerade noch dabei sein.
        until("keine Reste") { folder.root.listFiles()!!.none { it.name.endsWith(".tmp") } }
    }

    @Test fun `ein Rueckblick ohne Laenge laesst sich spulen und bricht nicht als Ende ab`() {
        engine.length = 0
        val channel = library.channels.first { it.archive != null }
        val now = System.currentTimeMillis() / 1000
        ui { player.playCatchUp(channel, app.meinplayer.core.Program("Test", "", now - 7200, now - 3600, "2026-01-31 20:15:00", true)) }
        assertTrue(engine.url!!, "m3u8" in engine.url!!)
        until("Laenge") { engine.listener!!.onTime(System.nanoTime() / 1_000_000 % 100_000 + 1_000); state.canSeek }
        assertEquals(3_600_000, state.durationMs)
        ui { engine.listener!!.onTime(1_500_000); engine.listener!!.onEnd() }
        assertEquals(Status.LOADING, state.status)
        until("Fortsetzung") { state.status == Status.PLAYING }
        assertEquals(1_500_000, engine.start)
    }

    @Test fun `ein eingefrorener Sender gilt nicht als lebendig`() {
        live("ZDF")
        until("neue Verbindung", 30) { engine.listener!!.onTime(5_000); engine.calls.count { it.startsWith("open") } > 1 }
    }

    @Test fun `waehrend der Pause getrennt geht es an derselben Stelle weiter`() {
        ui { player.playMovie(library.movies.first()); engine.listener!!.onTime(1_200_000); player.pause(); engine.listener!!.onEnd() }
        assertEquals(Status.PAUSED, state.status)
        ui { player.togglePlay() }
        assertEquals(1_200_000, engine.start)
    }

    @Test fun `der Schlummer-Timer schaltet aus`() {
        live("ZDF")
        ui { player.setSleepTimer(0) }
        until("Ende") { state.item == null }
    }

    @Test fun `ohne VLC gibt es eine Meldung statt eines schwarzen Bildes`() {
        ui { engine.broken.value = "kaputt" }
        live("ZDF")
        assertEquals("kaputt", state.error)
    }
}
