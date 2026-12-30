package app.meinplayer.fold

import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.window.layout.FoldingFeature
import androidx.window.layout.WindowLayoutInfo
import androidx.window.testing.layout.FoldingFeature
import androidx.window.testing.layout.WindowLayoutInfoPublisherRule
import app.meinplayer.AppRobot
import app.meinplayer.Graph
import app.meinplayer.core.Credentials
import app.meinplayer.core.Device
import app.meinplayer.core.HomeLink
import app.meinplayer.data.Ask
import app.meinplayer.data.Elsewhere
import app.meinplayer.data.Keys
import app.meinplayer.data.Now
import app.meinplayer.data.Reply
import app.meinplayer.data.Shared
import app.meinplayer.data.Sync
import app.meinplayer.data.UserStore
import app.meinplayer.data.Watch
import app.meinplayer.data.loginId
import app.meinplayer.playback.CastState
import app.meinplayer.playback.Lines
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
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.util.Base64
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger

private const val INSIDE = "w852dp-h883dp-390dpi"
private const val OUTSIDE = "w411dp-h892dp-420dpi"

/** „Wer schaut gerade?“ auf dem Fold. Die anderen Geräte sprechen wirklich über das Netz, nur was dort läuft, bestimmt der Test. */
@Config(sdk = [35], qualifiers = INSIDE)
class ElsewhereTest : AppRobot() {
    @get:Rule(order = -1) val hinge = WindowLayoutInfoPublisherRule()
    @get:Rule val folder = TemporaryFolder()
    private val port = ports.incrementAndGet()
    init { Graph.syncPort = port }
    private val key = HomeLink.newKey()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val all = mutableListOf<Far>()
    @After fun off() = all.forEach { it.sync.stop() }

    /** Ein anderes Gerät im Haus. */
    private inner class Far(name: String, @Volatile var now: Now?) : Watch {
        val asks = CopyOnWriteArrayList<Ask>()
        val takes get() = asks.filter { it.stop != null }
        @Volatile var onStop: () -> Unit = {}
        /** So lange lässt sich dieses Gerät mit jeder Antwort Zeit. */
        @Volatile var slow: java.util.concurrent.CountDownLatch? = null
        val user = UserStore(folder.newFolder(), scope)
        val sync: Sync
        init {
            val mine = graph.user.family.value.let { Shared(it.profiles, it.removed, it.rules, it.ruleMarks, it.pin, it.pinMark) }
            user.join(Base64.getEncoder().encodeToString(key), mine, mapOf(user.active.id to graph.user.active.id))
            sync = Sync(folder.newFolder(), user, scope, name, canHost = true, port = port, version = "4.0").also { it.watch = this }
            all += this; sync.start()
            var tries = 0
            until { if (tries++ % 5 == 0) runBlocking { graph.sync.now() }; graph.sync.peers.value.any { it.name == name && it.watch > 0 && it.port > 0 } }
        }
        override suspend fun answer(ask: Ask, from: Device): Reply {
            asks += ask
            slow?.await(2, java.util.concurrent.TimeUnit.SECONDS)
            val n = now
            if (ask.stop == null || n == null || ask.stop != n.token) return Reply(now = n)
            now = null; onStop()
            return Reply(now = n, done = true)
        }
        fun ask(ask: Ask = Ask("")): Reply = graph.others.let { o -> scope.async { o.answer(ask, Device("fern", "Fernseher (Wohnzimmer)")) } }.let { a -> until { a.isCompleted }; runBlocking { a.await() } }
    }

    private fun home() { login(); flat(); ui.runOnUiThread { graph.user.lead(Base64.getEncoder().encodeToString(key)); graph.sync.start() } }
    private val library get() = graph.repository.library.value!!
    private val state get() = graph.player.state.value
    /** Hier gibt es kein echtes Video. Darum schreibt der Test selbst, was sonst der Player meldet. */
    @Suppress("UNCHECKED_CAST")
    private fun set(s: PlayState) { ui.runOnUiThread { (PlaybackController::class.java.getDeclaredField("_state").apply { isAccessible = true }.get(graph.player) as MutableStateFlow<PlayState>).value = s }; ui.waitForIdle() }
    private fun channel(name: String) = library.channels.first { it.name == name }
    private fun live(name: String) = channel(name).let { Playable.Live(it, it.variants.first(), library.channels) }
    private fun film(id: Int) = Playable.Film(library.movieById.getValue(id))
    private fun flat() { hinge.overrideWindowLayoutInfo(WindowLayoutInfo(listOf(FoldingFeature(ui.activity, state = FoldingFeature.State.FLAT, orientation = FoldingFeature.Orientation.VERTICAL)))); ui.waitForIdle() }
    private fun table() { hinge.overrideWindowLayoutInfo(WindowLayoutInfo(listOf(FoldingFeature(ui.activity, state = FoldingFeature.State.HALF_OPENED, orientation = FoldingFeature.Orientation.HORIZONTAL)))); ui.waitForIdle() }
    private fun turn(to: String, font: Float = 1f) {
        if (to == OUTSIDE) hinge.overrideWindowLayoutInfo(WindowLayoutInfo(emptyList()))
        ui.runOnUiThread { RuntimeEnvironment.setFontScale(font); RuntimeEnvironment.setQualifiers(to); ui.activity.onConfigurationChanged(ui.activity.resources.configuration); ui.activity.window.decorView.dispatchConfigurationChanged(ui.activity.resources.configuration) }
        ui.waitForIdle()
    }
    private fun count(text: String) = ui.onAllNodesWithText(text, substring = true).fetchSemanticsNodes(false).size
    private fun see(text: String) = try { until { count(text) > 0 } } catch (e: Throwable) { shot("fehler"); throw AssertionError("Nicht zu sehen: $text. Zustand: ${state.status} ${state.error}", e) }
    private fun last(text: String) { ui.onAllNodesWithText(text).onLast().performClick(); ui.waitForIdle() }
    private fun line(name: String) = loginId(Credentials(server.address.trimEnd('/'), name, ""))

    private val news get() = Now("t1", "RTL", "Tagesschau", Keys.live("rtl"), live = true, line = line("anna"))
    private val lola get() = Now("t2", "Lola rennt", key = Keys.movie(4), position = 1_800_000, line = line("anna"))

    /** Der einzige Zugang ist belegt; der Anbieter lehnt ab, bis er frei ist. */
    private fun busy(item: Playable) {
        server.active["anna"] = 1; server.videoCode = 503
        ui.runOnUiThread { (item as? Playable.Live)?.let { graph.player.playLive(it.channel, library.channels) } ?: graph.player.playMovie((item as Playable.Film).movie) }
        until { state.status == Status.ERROR }
    }

    @Test fun takesOverWhatOneWantedToSee() {
        home(); val tv = Far("Fernseher (Wohnzimmer)", news)
        // Der Anbieter zählt den Stream noch einen Moment weiter.
        tv.onStop = { scope.async { kotlinx.coroutines.delay(3_000); server.active["anna"] = 0 } }
        busy(live("ZDF")); assertTrue(state.busy)
        see("Übernehmen"); see("Wohnzimmer"); see("RTL · Tagesschau"); shot("f-belegt-innen")
        turn(OUTSIDE); shot("f-belegt-aussen"); turn(OUTSIDE, 1.5f); shot("f-belegt-aussen-gross"); turn(INSIDE, 1.5f); shot("f-belegt-innen-gross"); turn(INSIDE); table(); shot("f-belegt-tisch"); flat()
        last("Übernehmen"); see("Auf „Wohnzimmer“ beenden?"); sheetShot("f-belegt-frage")
        assertTrue("Ohne Ja geschieht nichts", tv.takes.isEmpty())
        last("Abbrechen"); assertTrue(tv.takes.isEmpty())
        last("Übernehmen"); last("Übernehmen")
        until { tv.takes.isNotEmpty() }; assertEquals("dem Fold", tv.takes.single().place); assertEquals("t1", tv.takes.single().stop)
        until { state.status == Status.LOADING }
        assertEquals("ZDF", state.item?.title)
        // Die Geduld überbrückt den Moment: Es kommt kein Fehler mehr, sondern ein Versuch, der durchgeht.
        until { assertTrue("Kein neuer Fehler", state.error == null || server.active["anna"] == 0); server.active["anna"] == 0 && server.streams.size > 2 && state.notice != PlaybackController.FREEING }
        assertEquals("ZDF", state.item?.title); assertEquals(1, tv.takes.size)
    }

    @Test fun theSameFilmGoesOnAtTheSamePlace() {
        home(); val tv = Far("Fernseher (Wohnzimmer)", lola)
        tv.onStop = { server.active["anna"] = 0 }
        busy(film(4)); see("Übernehmen"); last("Übernehmen"); see("Es stoppt dort und läuft hier weiter."); last("Übernehmen")
        until { state.status == Status.LOADING }; assertEquals(1_798_000L, state.positionMs); assertEquals("Lola rennt", state.item?.title)
    }

    @Test fun aQuietLineOnTheStartPage() {
        home(); assertEquals(0, count("Hier weiterschauen"))
        val tv = Far("Fernseher (Wohnzimmer)", lola.copy(paused = true)); tv.onStop = { server.active["anna"] = 0 }
        see("Hier weiterschauen"); see("Wohnzimmer · angehalten"); shot("f-start-innen")
        turn(OUTSIDE); scrollTo("Hier weiterschauen"); shot("f-start-aussen"); turn(OUTSIDE, 1.5f); scrollTo("Hier weiterschauen"); shot("f-start-aussen-gross"); turn(INSIDE); see("Hier weiterschauen")
        last("Hier weiterschauen"); see("an derselben Stelle"); sheetShot("f-start-frage"); last("Hier weiterschauen")
        until { state.item != null }; assertEquals("Lola rennt", state.item?.title); assertEquals(1_798_000L, state.positionMs)
        assertEquals(1, tv.takes.size); assertTrue(graph.others.seen.value.isEmpty())
    }

    /** Solange die Startseite zugedeckt ist, wird niemand gefragt. */
    @Test fun nobodyIsAskedUnseen() {
        home(); val tv = Far("Fernseher (Wohnzimmer)", news); see("Hier weiterschauen")
        set(PlayState(live("ZDF"), Status.PLAYING)); ui.runOnUiThread { graph.player.expanded.value = true }; ui.waitForIdle()
        val before = tv.asks.size
        repeat(1_200) { org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(100)) }; ui.waitForIdle()
        assertEquals(before, tv.asks.size)
    }

    @Test fun meanwhileSomethingElseRuns() {
        home(); val tv = Far("Fernseher (Wohnzimmer)", news); busy(live("ZDF")); see("Übernehmen")
        last("Übernehmen"); tv.now = lola; last("Übernehmen")
        see("läuft inzwischen etwas anderes"); see("Lola rennt"); assertEquals("Dort läuft es weiter", "t2", tv.now?.token); assertEquals(Status.ERROR, state.status); shot("f-anderes")
        // Dort hat inzwischen jemand ausgemacht: Dann geht es einfach los.
        last("Übernehmen"); tv.now = null; server.active["anna"] = 0; last("Übernehmen")
        until { state.status == Status.LOADING }; assertEquals("ZDF", state.item?.title)
    }

    @Test fun theOtherDeviceIsOff() {
        home(); val tv = Far("Fernseher (Wohnzimmer)", news); busy(live("ZDF")); see("Übernehmen")
        last("Übernehmen")
        // Das Gerät verabschiedet sich erst noch vom Abgleich, bevor es nicht mehr zuhört.
        val at = graph.sync.peers.value.single().port; tv.sync.stop()
        until { runCatching { java.net.Socket("127.0.0.1", at).close() }.isFailure }
        last("Übernehmen")
        see("antwortet nicht"); assertEquals(Status.ERROR, state.status); shot("f-aus"); turn(OUTSIDE); shot("f-aus-aussen")
    }

    @Test fun withoutAnAnswerTheMessageStaysAsItWas() {
        home(); busy(live("ZDF")); ui.waitForIdle()
        assertEquals(1, count(state.error!!)); assertEquals(0, count("Übernehmen")); assertEquals(1, count("Nochmal versuchen"))
    }

    @Test fun whoClosedMeanwhileIsNotBroughtBack() {
        home(); val tv = Far("Fernseher (Wohnzimmer)", news); busy(live("ZDF")); see("Übernehmen")
        val hold = java.util.concurrent.CountDownLatch(1); tv.onStop = { hold.await() }
        last("Übernehmen"); last("Übernehmen"); until { tv.takes.isNotEmpty() }
        ui.runOnUiThread { graph.player.stop() }; hold.countDown()
        until { graph.others.taking.value == null }; assertNull(state.item)
    }

    /** Übernommen wird von der Startseite aus, und während das andere Gerät noch überlegt, wählt man hier etwas anderes. */
    @Test fun whatWasChosenMeanwhileStays() {
        home(); val tv = Far("Fernseher (Wohnzimmer)", lola); see("Hier weiterschauen")
        val hold = java.util.concurrent.CountDownLatch(1); tv.onStop = { hold.await() }
        last("Hier weiterschauen"); last("Hier weiterschauen"); until { tv.takes.isNotEmpty() }
        ui.runOnUiThread { graph.player.playLive(channel("ZDF"), library.channels) }; hold.countDown()
        until { graph.others.taking.value == null }; assertEquals("ZDF", state.item?.title)
    }

    /** Ein zweites Gerät antwortet langsam. Seine Antwort bringt die Zeile nicht zurück, die eben übernommen wurde. */
    @Test fun aSlowAnswerBringsNothingBack() {
        home(); val tv = Far("Fernseher (Wohnzimmer)", lola); val bed = Far("Fernseher (Schlafzimmer)", null); see("Hier weiterschauen")
        val hold = java.util.concurrent.CountDownLatch(1); bed.slow = hold
        val before = tv.asks.size; val e = graph.others.seen.value.single()
        val others = graph.others; val slow = scope.async(Dispatchers.Main) { others.look() }
        until { tv.asks.size > before }
        ui.runOnUiThread { graph.others.take(e) }; until { state.item != null && graph.others.taking.value == null }
        assertFalse("Das langsame Gerät überlegt noch", slow.isCompleted)
        hold.countDown(); until { slow.isCompleted }
        assertTrue(graph.others.seen.value.isEmpty())
    }

    /** Dort läuft inzwischen etwas, das hier niemand kennt: Die Zeile verschwindet, die Erklärung nicht. Und beim nächsten Titel steht sie nicht mehr da. */
    @Test fun theReasonOutlivesItsLine() {
        home(); val tv = Far("Fernseher (Wohnzimmer)", lola); see("Hier weiterschauen"); last("Hier weiterschauen")
        tv.now = Now("t9"); last("Hier weiterschauen"); until { tv.takes.isNotEmpty() && graph.others.taking.value == null }
        ui.waitForIdle(); assertEquals(0, count("Hier weiterschauen")); assertNull(state.item)
        assertEquals("Auf „Wohnzimmer“ läuft inzwischen etwas anderes.", org.robolectric.shadows.ShadowToast.getTextOfLatestToast())
        assertNull(graph.others.trouble.value)
    }

    /** Von der Startseite aus ging es nicht. Beim Sender, den man danach einschaltet, hat diese Meldung nichts verloren. */
    @Test fun theReasonStaysWithItsTitle() {
        home(); val tv = Far("Fernseher (Wohnzimmer)", lola); see("Hier weiterschauen"); val e = graph.others.seen.value.single()
        tv.now = null; busy(live("ZDF")); until { graph.others.seen.value.isEmpty() }
        ui.runOnUiThread { graph.others.take(e.copy(id = "weg")) }; until { graph.others.trouble.value != null }; ui.waitForIdle()
        assertEquals(0, count("antwortet nicht")); assertEquals(1, count(state.error!!))
    }

    @Test fun episodesAndProgrammesGoOnToo() {
        home(); val tv = Far("Fernseher (Wohnzimmer)", null); server.active["anna"] = 0
        val series = library.series.first(); val repository = graph.repository
        val all = scope.async { repository.seriesDetails(series.id) }.let { a -> until { a.isCompleted }; runBlocking { a.await() } }!!.episodes
        fun over(n: Now) { tv.now = n; val e = Elsewhere(graph.sync.peers.value.single().id, "Fernseher (Wohnzimmer)", n); ui.runOnUiThread { assertTrue(graph.others.knows(n)); graph.others.take(e) }; until { graph.others.taking.value == null && state.item?.key == n.key } }
        over(Now("e", series.name, key = Keys.episode(all.first().id), series = series.id, position = 600_000))
        assertEquals(598_000L, state.positionMs); assertEquals(all.size, (state.item as Playable.Show).episodes.size)
        val c = library.channels.first { it.archive != null }; val at = System.currentTimeMillis() / 1000 - 90_000
        over(Now("c", "Tatort", c.name, "catchup:${c.key}:$at", start = at, end = at + 5_400, serverStart = "2026-01-30 20:00:00", position = 60_000))
        assertEquals(58_000L, state.positionMs); assertEquals(at + 5_400, (state.item as Playable.CatchUp).program.end)
        // Diesen Titel gibt es hier nur unter anderem Namen: Es ist ein anderer Anbieter.
        assertFalse(graph.others.knows(Now("x", "Anders", key = Keys.episode(all.first().id), series = series.id)))
    }

    @Test fun severalDevicesAndLogins() {
        server.others["bert"] = "bertgeheim"
        home(); runBlocking { graph.repository.add(Credentials(server.address.trimEnd('/'), "bert", "bertgeheim")) }; until { graph.repository.logins.size == 2 }
        Far("Fernseher (Wohnzimmer)", news); val bed = Far("Fernseher (Schlafzimmer)", lola.copy(paused = true, line = line("bert"))); Far("Handy (Pixel)", news.copy(streaming = false))
        server.active["bert"] = 1; bed.onStop = { server.active["bert"] = 0 }
        busy(live("ZDF")); assertEquals(Lines.ALL_BUSY, state.error)
        see("Alle Zugänge sind gerade belegt"); see("RTL · Tagesschau"); see("Lola rennt"); shot("f-mehrere-innen"); assertEquals("Wer keinen Zugang belegt, kann keinen abgeben", 2, ui.onAllNodes(isSelectable()).fetchSemanticsNodes().count { "zimmer" in it.config.toString() })
        assertEquals(0, ui.onAllNodes(isSelectable()).fetchSemanticsNodes().count { "Pixel" in it.config.toString() })
        turn(OUTSIDE); shot("f-mehrere-aussen")
        ui.onAllNodesWithText("Übernehmen").onLast().fetchSemanticsNode().let { assertEquals("Der Knopf ist auch aussen ganz zu sehen", it.size.height.toFloat(), it.boundsInRoot.height, 1f) }
        turn(INSIDE)
        // Angehaltenes ist vorgewählt.
        last("Übernehmen"); see("Auf „Schlafzimmer“ beenden?"); last("Übernehmen")
        until { state.status == Status.LOADING }
        until { server.streams.lastOrNull() == "bert" && server.active["bert"] == 0 }
        assertEquals(line("bert"), graph.player.line)
    }

    @Test fun takingOverWhileCasting() {
        home(); val tv = Far("Fernseher (Wohnzimmer)", news); see("Hier weiterschauen")
        ui.runOnUiThread { cast.connect(name = "Küche"); graph.player.playMovie(library.movieById.getValue(4)) }
        until { cast.loads.size == 1 }
        ui.runOnUiThread { cast.state.value = CastState(Status.ERROR, 5_000, error = "Abgelehnt", refused = true) }
        until { state.status == Status.ERROR }; assertTrue(state.busy); see("Übernehmen"); shot("f-uebertragen")
        last("Übernehmen"); last("Übernehmen"); until { cast.loads.size == 2 }
        assertEquals(Keys.movie(4), cast.loads.last().item.key); assertEquals(1, tv.takes.size)
    }

    // ---- Kinder ----

    @Test fun childrenTakeNothing() {
        home(); val tv = Far("Fernseher (Wohnzimmer)", news)
        val kids = live("KiKA")
        ui.runOnUiThread { graph.switchProfile(graph.user.addProfile("Mia", 1, child = true)) }; ui.waitForIdle()
        set(PlayState(kids, Status.ERROR, error = Lines.ALL_BUSY, busy = true)); ui.runOnUiThread { graph.player.expanded.value = true }
        runBlocking { graph.others.look() }; until { tv.asks.any { it.child } }
        ui.waitForIdle(); assertEquals("Was Erwachsene schauen, bleibt unsichtbar", 0, count("Tagesschau")); assertEquals(0, count("Übernehmen"))
        ui.runOnUiThread { graph.others.take(Elsewhere(graph.sync.peers.value.single().id, "x", news)) }; ui.waitForIdle()
        assertTrue(tv.takes.isEmpty()); assertNull(graph.others.taking.value)
        shot("f-kind")
    }

    // ---- Das Fold wird selbst gefragt ----

    @Test fun answersAndStepsAside() {
        home(); val tv = Far("Fernseher (Wohnzimmer)", null)
        assertNull(tv.ask().now)
        set(PlayState(film(4), Status.PAUSED, positionMs = 1_800_000, durationMs = 4_800_000))
        val n = tv.ask().now!!; assertEquals("Lola rennt", n.title); assertEquals(1_800_000L, n.position); assertTrue(n.paused); assertEquals(Keys.movie(4), n.key)
        // Ein Kind erfährt nichts und beendet nichts.
        assertEquals("", tv.ask(Ask("", child = true)).now!!.run { title + key + detail })
        assertFalse(tv.ask(Ask("", n.token, child = true)).done); assertFalse(tv.ask(Ask("", "falsch")).done); assertEquals("Lola rennt", state.item?.title)
        // Ausgeschaltet: Dass etwas läuft, ja; was, nein.
        ui.runOnUiThread { graph.user.tellOthers(false) }; assertEquals("", tv.ask().now!!.run { title + key + detail }); ui.runOnUiThread { graph.user.tellOthers(true) }
        val r = tv.ask(Ask("", n.token, place = "dem Fernseher")); assertTrue(r.done); assertEquals(1_800_000L, r.now!!.position); assertNull(state.item)
        assertEquals("Die Stelle ist gemerkt", 1_800_000L, graph.user.data.value.progress.getValue(Keys.movie(4)).positionMs)
        assertTrue("Noch einmal dieselbe Bitte zählt nicht doppelt", tv.ask(Ask("", n.token)).done)
        tv.ask(Ask("", n.token, child = true)).let { assertFalse(it.done); assertNull("Auch gleich danach erfährt ein Kind nicht, was lief", it.now) }
        see("Auf dem Fernseher geht es weiter"); sheetShot("f-uebergeben"); assertEquals(0, count("Schaust du noch"))
        last("In Ordnung"); until { count("geht es weiter") == 0 }
    }

    @Test fun stepsAsideWhileDockedOrCasting() {
        home(); val tv = Far("Fernseher (Wohnzimmer)", null)
        set(PlayState(live("ZDF"), Status.PLAYING)); ui.runOnUiThread { graph.player.expanded.value = true }; ui.waitForIdle()
        ui.runOnUiThread { ui.activity.onBackPressedDispatcher.onBackPressed() }; ui.waitForIdle()
        assertTrue(tv.ask(Ask("", tv.ask().now!!.token, place = "dem Fernseher")).done); see("Auf dem Fernseher geht es weiter"); assertNull(state.item); last("In Ordnung")
        ui.runOnUiThread { cast.connect(name = "Küche"); graph.player.playMovie(library.movieById.getValue(4)) }; until { cast.loads.isNotEmpty() }
        ui.runOnUiThread { cast.state.value = CastState(Status.PLAYING, 700_000, 5_000_000) }; until { state.positionMs == 700_000L }
        val n = tv.ask().now!!; assertEquals("Küche", n.on); assertTrue(n.streaming); val before = cast.stopped
        assertTrue(tv.ask(Ask("", n.token)).done); assertTrue(cast.stopped > before); assertNull(state.item)
    }

    @Test fun theSwitchInTheSettings() {
        home(); Far("Fernseher (Wohnzimmer)", null)
        ui.onAllNodes(hasContentDescription("Profil wechseln", substring = true)).onFirst().performClick(); waitFor("Wer schaut?"); tap("Einstellungen")
        waitFor("Geräte abgleichen"); ui.onAllNodesWithText("Geräte abgleichen").onLast().performScrollTo().performClick()
        waitFor("Anderen Geräten zeigen, was hier läuft"); if (count("Zugänge auf alle Geräte?") > 0) last("Nein"); shot("f-schalter")
        assertTrue(graph.user.family.value.tellOthers); tap("Anderen Geräten zeigen, was hier läuft"); until { !graph.user.family.value.tellOthers }
    }

    private companion object { val ports = AtomicInteger(19_400) }
}
