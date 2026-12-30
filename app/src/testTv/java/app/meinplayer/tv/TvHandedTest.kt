package app.meinplayer.tv

import app.meinplayer.Graph
import app.meinplayer.core.Device
import app.meinplayer.core.HomeLink
import app.meinplayer.data.Ask
import app.meinplayer.data.Handover
import app.meinplayer.data.Keys
import app.meinplayer.data.Now
import app.meinplayer.data.Reply
import app.meinplayer.data.Shared
import app.meinplayer.data.Sync
import app.meinplayer.data.UserStore
import app.meinplayer.graph
import app.meinplayer.playback.PlayState
import app.meinplayer.playback.Playable
import app.meinplayer.playback.PlaybackController
import app.meinplayer.playback.Status
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.util.Base64
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger

/** Das Fold fragt den Fernseher, was läuft, und übernimmt. Gefragt wird über das Netz, bedient mit Tasten. */
class TvHandedTest : TvRobot() {
    @get:Rule val folder = TemporaryFolder()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    init { Graph.syncPort = ports.incrementAndGet() }
    private lateinit var fold: Sync
    private lateinit var store: UserStore
    /** Was auf dem Fold läuft, nachdem es übernommen hat. */
    @Volatile private var there: Now? = null
    private val asks = CopyOnWriteArrayList<Ask>()
    @After fun off() { if (::fold.isInitialized) fold.stop() }

    private val state get() = graph.player.state.value
    @Suppress("UNCHECKED_CAST")
    private fun set(s: PlayState) { ui.runOnUiThread { (PlaybackController::class.java.getDeclaredField("_state").apply { isAccessible = true }.get(graph.player) as MutableStateFlow<PlayState>).value = s; graph.player.expanded.value = true }; ui.waitForIdle() }
    private fun <T> wait(what: suspend () -> T): T { val a = scope.async { what() }; until("Antwort") { a.isCompleted }; return runBlocking { a.await() } }

    private fun home() {
        login()
        val key = Base64.getEncoder().encodeToString(HomeLink.newKey())
        ui.runOnUiThread { graph.user.lead(key); graph.sync.host(); graph.sync.stopHosting() }
        val mine = graph.user.family.value.let { Shared(it.profiles, it.removed, it.rules, it.ruleMarks, it.pin, it.pinMark) }
        store = UserStore(folder.newFolder(), scope).also { it.join(key, mine, mapOf(it.active.id to graph.user.active.id)) }
        fold = Sync(folder.newFolder(), store, scope, "Handy (Pixel Fold)", canHost = true, port = Graph.syncPort, version = "4.0 Fold")
        fold.watch = app.meinplayer.data.Watch { ask: Ask, _: Device -> asks += ask; val n = there; if (n != null && ask.stop == n.token) { there = null; Reply(now = n, done = true) } else Reply(now = n) }
        fold.start()
        var tries = 0
        until("bekannt") { if (tries++ % 5 == 0) runBlocking { fold.now(); graph.sync.now() }; fold.peers.value.any { it.watch > 0 && it.port > 0 } && graph.sync.peers.value.any { it.watch > 0 && it.port > 0 } }
    }
    private fun film() = Playable.Film(graph.repository.library.value!!.movieById.getValue(4))

    @Test fun foldTakesOverAndTheTelevisionTakesItBack() {
        home()
        assertTrue(wait { fold.elsewhere() }.isEmpty())
        set(PlayState(film(), Status.PLAYING, positionMs = 1_800_000, durationMs = 4_800_000))
        val e = wait { fold.elsewhere() }.single(); assertEquals("Lola rennt", e.now.title); assertEquals(1_800_000L, e.now.position)
        // Inzwischen lief es weiter: Es zählt die Stelle beim Anhalten.
        set(state.copy(status = Status.PLAYING, positionMs = 1_860_000, notice = null, error = null))
        val r = wait { fold.handOver(e.id, e.now.token, "dem Fold") } as Handover.Free
        assertEquals(1_860_000L, r.now?.position); assertNull(state.item)
        assertEquals(1_860_000L, graph.user.data.value.progress.getValue(Keys.movie(4)).positionMs)
        see("Auf dem Fold geht es weiter"); focusOn("In Ordnung"); shot("80-uebergeben")
        there = Now("f1", "Lola rennt", key = Keys.movie(4), position = 2_000_000)
        right(); focusOn("Hier weiterschauen"); ok()
        until("wieder hier") { state.item != null }
        assertEquals("Lola rennt", state.item?.title); assertEquals(1_998_000L, state.positionMs)
        assertEquals("dem Fernseher", asks.last { it.stop != null }.place); assertNull(there); assertNull(graph.others.handed.value)
    }

    @Test fun inOrdnungChangesNothing() {
        home(); set(PlayState(film(), Status.PAUSED, positionMs = 1_800_000, durationMs = 4_800_000))
        val e = wait { fold.elsewhere() }.single(); assertTrue(e.now.paused); wait { fold.handOver(e.id, e.now.token, "dem Fold") }
        focusOn("In Ordnung"); ok(); until("Meldung weg") { !sees("geht es weiter") }; assertNull(state.item); assertTrue(asks.none { it.stop != null })
    }

    /** Beide drücken zugleich: Nur eine Bitte gilt, die andere erfährt denselben Stand, und niemand hängt. */
    @Test fun bothAtOnce() {
        home(); set(PlayState(film(), Status.PAUSED, positionMs = 1_800_000, durationMs = 4_800_000))
        val e = wait { fold.elsewhere() }.single()
        val a = scope.async { fold.handOver(e.id, e.now.token, "dem Fold") }; val b = scope.async { fold.handOver(e.id, e.now.token, "dem Fold") }
        until("beide beantwortet") { a.isCompleted && b.isCompleted }
        runBlocking { listOf(a.await(), b.await()) }.forEach { assertEquals(1_800_000L, (it as Handover.Free).now?.position) }
        assertNull(state.item)
    }

    @Test fun aChildGivesNothingAwayAndGetsNothingBack() {
        home(); val film = film()
        ui.runOnUiThread { graph.switchProfile(graph.user.addProfile("Mia", 1, child = true)) }; ui.waitForIdle()
        set(PlayState(film, Status.PAUSED, positionMs = 1_800_000, durationMs = 4_800_000))
        val e = wait { fold.elsewhere() }.single(); wait { fold.handOver(e.id, e.now.token, "dem Fold") }
        see("Auf dem Fold geht es weiter"); focusOn("In Ordnung"); assertFalse(sees("Hier weiterschauen"))
    }

    @Test fun theSwitchInTheSettings() {
        home()
        left(8); down(6); focusOn("Einstellungen"); ok(); focusOn("Inhalte aktualisieren"); down(3); focusOn("Geräte abgleichen"); ok()
        focusOn("Jetzt abgleichen"); down(3); focusOn("Anderen Geräten zeigen"); shot("81-schalter"); ok()
        until("aus") { !graph.user.family.value.tellOthers }
        set(PlayState(film(), Status.PAUSED, positionMs = 1_800_000, durationMs = 4_800_000))
        assertEquals("", wait { fold.elsewhere() }.single().now.run { title + detail + key })
    }

    private companion object { val ports = AtomicInteger(19_500) }
}
