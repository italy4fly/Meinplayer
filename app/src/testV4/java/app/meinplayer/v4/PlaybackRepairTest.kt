package app.meinplayer.v4

import android.content.Context
import android.net.ConnectivityManager
import android.net.LinkAddress
import android.net.LinkProperties
import android.net.NetworkCapabilities
import android.os.Looper
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.test.core.app.ApplicationProvider
import app.meinplayer.core.Credentials
import app.meinplayer.core.StreamRelay
import app.meinplayer.playback.Break
import app.meinplayer.playback.CastManager
import app.meinplayer.playback.CastSource
import app.meinplayer.playback.CastTarget
import app.meinplayer.playback.Detour
import app.meinplayer.playback.Playable
import app.meinplayer.playback.PlaybackController
import app.meinplayer.playback.PlayState
import app.meinplayer.playback.RemoteMedia
import app.meinplayer.playback.Route
import app.meinplayer.playback.Status
import com.google.android.gms.cast.Cast
import com.google.android.gms.cast.MediaError
import com.google.android.gms.cast.MediaInfo
import com.google.android.gms.cast.MediaLoadRequestData
import com.google.android.gms.cast.MediaSeekOptions
import com.google.android.gms.cast.MediaStatus
import com.google.android.gms.cast.framework.CastOptions
import com.google.android.gms.cast.framework.CastSession
import com.google.android.gms.cast.framework.SessionManagerListener
import com.google.android.gms.cast.framework.media.RemoteMediaClient
import com.google.android.gms.common.api.PendingResult
import com.google.android.gms.common.api.PendingResults
import java.net.InetAddress
import java.time.Duration
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockResponseBody
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import mockwebserver3.SocketEffect
import okhttp3.OkHttpClient
import okhttp3.Request
import okio.BufferedSink
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowNetworkCapabilities
import org.robolectric.util.ReflectionHelpers
import org.robolectric.util.ReflectionHelpers.ClassParameter

/** Störungen beim Schauen: Was sich von selbst reparieren lässt, soll niemand merken. */
class PlaybackRepairTest : DownloadRobot() {
    private val player get() = graph.player
    private val state: MutableStateFlow<PlayState> get() = ReflectionHelpers.getField(player, "_state")
    private fun set(what: String, value: Any) = ReflectionHelpers.setField(player, what, value)
    private fun <T> field(what: String): T = ReflectionHelpers.getField(player, what)
    private val at get() = main { player.local.value!!.currentPosition }
    private fun pass(ms: Long, step: Long = 50) { val end = android.os.SystemClock.elapsedRealtime() + ms; while (android.os.SystemClock.elapsedRealtime() < end) { shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(step)); Thread.sleep(2) } }

    /** Ein Film, der nach dieser Beschreibung schon eine Weile läuft. Der Anbieter hält die Leitung und schickt nichts mehr: So stört kein echter Fehler. */
    private fun watching(position: Long = 300_000, duration: Long = 5_000_000) {
        server.film = { MockResponse.Builder().onResponseStart(SocketEffect.Stall).build() }; login()
        main { player.playMovie(film("Das Boot"), fromStart = true) }; ran(position, duration)
    }
    private fun ran(position: Long, duration: Long) { settle(); main { set("sourceWorked", true); set("everWorked", true); state.value = state.value.copy(status = Status.PLAYING, positionMs = position, durationMs = duration) } }
    private fun fails(code: Int) = main { ReflectionHelpers.getField<Player.Listener>(player, "playerEvents").onPlayerError(PlaybackException("x", null, code)) }

    // ---- Ein Aussetzer ----

    @Test fun oneGlitchDoesNotEndTheFilm() {
        watching(); fails(PlaybackException.ERROR_CODE_DECODING_FAILED); assertEquals(Status.LOADING, play.status); assertNull(play.error)
        pass(800); assertEquals("ein paar Sekunden später, über die Stelle hinweg", 305_000, at)
        ran(305_500, 5_000_000); fails(PlaybackException.ERROR_CODE_DECODING_FAILED)
        assertEquals("Gleich nochmals ist es doch das Format", Status.ERROR, play.status); assertTrue(play.error, "Format" in play.error!!)
    }

    @Test fun whatNeverRanIsAFormatProblem() {
        watching(); main { set("sourceWorked", false); set("everWorked", false) }; fails(PlaybackException.ERROR_CODE_DECODING_FAILED); assertEquals(Status.ERROR, play.status)
    }

    @Test fun aFileGetsTheSameSecondChance() {
        begin(); add("Das Boot"); done("Das Boot")
        // Die Bytes sind keine Videodatei: Der echte Player scheitert daran jedes Mal.
        main { player.playMovie(film("Das Boot"), fromStart = true) }; until("aus") { play.status == Status.ERROR }; assertEquals("Sie lief nie", 0, field<Int>("retries"))
        main { player.retry(); set("sourceWorked", true) }; until("wieder aus") { play.status == Status.ERROR }; assertEquals(1, field<Int>("retries")); assertTrue(play.error, "Download" in play.error!!)
    }

    @Test fun theRuleItself() {
        fun way(format: Boolean = true, worked: Boolean = true, retries: Int = 0, more: Boolean = false, live: Boolean = false) =
            Detour.of(Break(live, null, format, silent = false, online = true, worked, ever = worked, retries, more, 60_000, 0, several = false, exhausted = false, awaiting = false))
        assertEquals(Detour.SAME, way()); assertEquals(Detour.SAME, way(live = true, more = true)); assertEquals(Detour.END, way(retries = 1)); assertEquals(Detour.NEXT, way(retries = 1, more = true, live = true))
        assertEquals(Detour.END, way(worked = false)); assertEquals(Detour.NEXT, way(worked = false, more = true)); assertEquals("Ein Abriss bekommt weiterhin drei Versuche", Detour.SAME, way(format = false, retries = 2))
    }

    // ---- Spulen ----

    @Test fun seekingNeverReachesTheEnd() {
        watching(100_000, 600_000)
        main { player.seekTo(600_000) }; assertEquals(590_000, play.positionMs)
        main { player.seekBy(10_000) }; assertEquals(590_000, play.positionMs)
        main { state.value = state.value.copy(positionMs = 596_000); player.seekBy(10_000) }; assertEquals("Nie zurück, wenn man vorwärts will", 596_000, play.positionMs)
        main { state.value = state.value.copy(positionMs = 596_000, durationMs = 600_000); player.seekBy(-10_000) }; assertEquals(586_000, play.positionMs)
        main { state.value = state.value.copy(positionMs = 2_000, durationMs = 5_000); player.seekTo(5_000) }; assertEquals("Ein ganz kurzes Video", 2_000, play.positionMs)
        main { player.stop(); cast.connect(); player.playMovie(film("Das Boot"), fromStart = true) }; until("übertragen") { cast.loads.isNotEmpty() }
        main { cast.state.value = cast.state.value.copy(status = Status.PLAYING, positionMs = 1_000, durationMs = 600_000) }; settle(); main { player.seekTo(600_000) }; assertEquals("Auch am Fernseher", 590_000, cast.state.value.positionMs)
    }

    @Test fun seekingWhileReconnectingCounts() {
        watching(); fails(PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED); assertEquals("Verbinde neu …", play.notice)
        main { player.seekTo(1_000_000) }; pass(800); assertEquals("nach dem neuen Verbinden", 1_000_000, at)
        ran(1_000_000, 5_000_000); main { set("retries", 3) }; fails(PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED); assertEquals(PlaybackController.OFFLINE, play.notice)
        main { player.seekTo(2_000_000) }; pass(4_500); assertEquals("nach dem ruhigen Warten", 2_000_000, at)
    }

    @Test fun seekingWithoutANetworkCounts() {
        watching(); val manager = shadowOf(app.getSystemService(ConnectivityManager::class.java)); val net = app.getSystemService(ConnectivityManager::class.java).activeNetwork!!
        main { manager.networkCallbacks.toList().forEach { it.onLost(net) } }; until("kein Netz") { !player.online.value }
        fails(PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED); assertEquals(PlaybackController.OFFLINE, play.notice); main { player.seekTo(2_500_000) }; pass(3_000)
        main { manager.networkCallbacks.toList().forEach { it.onAvailable(net) } }; pass(1_500); assertEquals(2_500_000, at)
    }

    /** Das WLAN steht, nur der Weg zum Anbieter ist weg: Jeder Versuch fängt neu an, die Länge bleibt bekannt. */
    @Test fun seekingWhileTheProviderIsGoneCounts() {
        watching(); server.film = { MockResponse.Builder().onResponseStart(SocketEffect.CloseSocket()).build() }; val asked = server.streams.size
        main { player.local.value!!.seekTo(300_000) }; ran(300_000, 5_000_000); main { set("retries", 3) }; fails(PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED); until("mehrere Versuche") {  server.streams.size >= asked + 2 && play.notice == PlaybackController.OFFLINE }
        assertEquals(5_000_000, play.durationMs); assertTrue(play.canSeek); main { player.seekBy(60_000) }; assertEquals(360_000, play.positionMs)
        server.film = { MockResponse.Builder().onResponseStart(SocketEffect.Stall).build() }; pass(5_000); assertEquals(360_000, at)
        main { player.playMovie(graph.repository.library.value!!.movies.first { it.name != "Das Boot" }, fromStart = true) }; pass(500); assertEquals("Ein anderer Film hat seine eigene Länge", 0, play.durationMs)
    }

    /** Am Fernseher heisst der Tipp während „Keine Verbindung“ Pause, auch auf der Mitte der Fernbedienung. */
    @Test fun theMiddleKeyPausesTheWaiting() {
        login(); main { cast.connect(); player.playMovie(film("Das Boot"), fromStart = true) }; until("übertragen") { cast.loads.isNotEmpty() }
        main { cast.state.value = cast.state.value.copy(status = Status.LOADING, positionMs = 1_000, notice = PlaybackController.OFFLINE) }; settle(); main { player.togglePlay() }; assertEquals(Status.PAUSED, cast.state.value.status)
        main { cast.state.value = cast.state.value.copy(status = Status.PAUSED, notice = null) }; settle(); main { player.togglePlay() }; assertEquals(Status.PLAYING, cast.state.value.status)
        // Ist das WLAN selbst weg, steht etwas anderes da, und der Tipp heisst trotzdem Pause.
        main { cast.state.value = cast.state.value.copy(status = Status.LOADING, notice = "Verbindung unterbrochen, verbinde neu …") }; settle(); main { player.togglePlay() }; assertEquals(Status.PAUSED, cast.state.value.status)
    }

    /** Der Fernseher hat den neuen Auftrag noch gar nicht: Auch dann heisst Pause, dass nichts anfängt. Was dort noch von vorhin läuft, hört auf. */
    @Test fun pausingBeforeTheTvKnowsStartsNothing() {
        login(); val all = graph.repository.library.value!!.channels; main { cast.connect(); player.playLive(all.first(), all) }; until("übertragen") { cast.loads.size == 1 }
        main { cast.state.value = cast.state.value.copy(status = Status.PLAYING) }; settle(); main { player.step(1) }; val next = play.item!!.key; assertEquals(Status.LOADING, play.status); val stopped = cast.stopped
        main { player.pause() }; assertEquals(Status.PAUSED, play.status); pass(3_000); assertEquals("Nichts springt an", 1, cast.loads.size); assertEquals(Status.PAUSED, play.status); assertEquals(next, play.item?.key); assertEquals("Der vorige Sender ist aus", stopped + 1, cast.stopped)
        main { player.togglePlay() }; until("jetzt schon") { cast.loads.size == 2 }; assertEquals(next, cast.loads.last().item.key)
    }

    /** Abgelehnt, und die App sucht noch einen anderen Zugang. */
    @Test fun pausingWhileItLooksForALoginStartsNothing() {
        server.others["bert"] = "bertgeheim"; login(); kotlinx.coroutines.runBlocking { graph.repository.add(Credentials(server.address.trimEnd('/'), "bert", "bertgeheim")) }; until("zwei Zugänge") { graph.repository.logins.size == 2 }
        main { cast.connect(); player.playMovie(film("Das Boot"), fromStart = true) }; until("übertragen") { cast.loads.size == 1 }
        main { cast.state.value = cast.state.value.copy(status = Status.PLAYING, positionMs = 700_000, durationMs = 5_000_000) }; settle()
        main { cast.state.value = cast.state.value.copy(status = Status.ERROR, error = "Geht nicht") }; until("prüft") { play.notice == "Prüfe den Zugang …" }
        main { player.togglePlay() }; assertEquals(Status.PAUSED, play.status); assertNull(play.notice); pass(12_000); assertEquals(1, cast.loads.size); assertEquals(Status.PAUSED, play.status); assertEquals(700_000, play.positionMs)
        // Spulen merkt sich nur die Stelle.
        main { player.seekTo(800_000) }; pass(8_000); assertEquals(1, cast.loads.size); assertEquals(Status.PAUSED, play.status)
        main { player.togglePlay() }; until("jetzt schon") { cast.loads.size == 2 }; assertEquals(800_000, cast.loads.last().startMs)
    }

    // ---- Weg und wieder da ----

    /** Eben übernommen und gleich den Bildschirm aus: Danach steht ein angehaltener Film da und kein Ladekreis. */
    @Test fun leavingDuringAHandover() {
        server.maxConnections = 2; server.film = { MockResponse.Builder().onResponseStart(SocketEffect.Stall).build() }; login()
        main { player.playInstead(Playable.Film(film("Das Boot")), 60_000, null) }; assertEquals(PlaybackController.FREEING, play.notice)
        main { player.onBackground() }; pass(3_000); assertEquals(Status.PAUSED, play.status); assertNull(play.notice); assertEquals(60_000, play.positionMs); assertNull(player.local.value)
        main { player.onForeground() }; pass(500); assertEquals("Nichts springt von selbst an", Status.PAUSED, play.status)
        main { player.togglePlay() }; pass(500); assertEquals(Status.LOADING, play.status); assertEquals(60_000, at)
    }

    @Test fun theChosenQualityComesBack() {
        login(); val zdf = graph.repository.library.value!!.channels.first { it.name == "ZDF" }; val variant = { (play.item as Playable.Live).variant }
        main { player.playLive(zdf, listOf(zdf)) }; val usual = variant(); val other = zdf.variants.first { it != usual }
        fun worse(status: Status) = main { state.value = state.value.copy(item = (state.value.item as Playable.Live).copy(variant = other), status = status) }
        until("alles probiert") { play.status == Status.ERROR }; assertNotEquals("Zuletzt lief eine andere", usual, variant())
        main { player.retry() }; assertEquals("Nochmal", usual, variant())
        worse(Status.PLAYING); main { player.onBackground(); player.onForeground() }; assertEquals("zurück in der App", usual, variant())
        worse(Status.PLAYING); main { player.onBackground() }; main { player.togglePlay() }; assertEquals("nach der Pause", usual, variant())
        main { player.playLive(zdf, listOf(zdf), other) }; main { state.value = state.value.copy(item = (state.value.item as Playable.Live).copy(variant = usual), status = Status.ERROR); player.retry() }
        assertEquals("Von Hand gewählt gilt", other, variant())
    }
}

/** Die echte Übertragung mit einem erfundenen Fernseher. Er holt sich den Film wirklich, bei einem Anbieter, der mitzählt. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class CastRepairTest {
    @get:Rule val folder = TemporaryFolder()
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val http = MockWebServer()
    private val relay by lazy { StreamRelay(OkHttpClient(), folder.newFolder()) }
    private val cast by lazy { CastManager(context, relay, scope) }
    private val tv by lazy { Tv(context) }
    private val open = AtomicInteger(); private val most = AtomicInteger()
    /** Was der Anbieter statt des Films schickt. */
    @Volatile private var instead: MockResponse? = null
    private val down get() = MockResponse.Builder().onResponseStart(SocketEffect.CloseSocket()).build()

    private class Loaded(override val done: Boolean) : Answer
    private interface Answer : RemoteMediaClient.MediaChannelResult {
        val done: Boolean
        override fun getStatus() = com.google.android.gms.common.api.Status(if (done) 0 else 2100)
        override fun getCustomData() = null
        override fun getMediaError(): MediaError? = null
    }

    /** Am Fernseher. */
    private inner class Client : RemoteMediaClient(com.google.android.gms.cast.internal.zzar("x")) {
        val loads = mutableListOf<Pair<String, Long>>()
        @Volatile var status: MediaStatus? = null
        @Volatile var reading = 0
        var plays = true
        var stopped = 0
        fun shows(url: String, state: Int, why: Int = 0) { status = MediaStatus.Builder().setMediaInfo(MediaInfo.Builder(url).setContentUrl(url).setContentType("video/mp4").setStreamType(MediaInfo.STREAM_TYPE_BUFFERED).build()).setPlayerState(state).setIdleReason(why).build() }
        override fun load(request: MediaLoadRequestData): PendingResult<MediaChannelResult> {
            val url = request.mediaInfo!!.contentUrl!!; loads += url to request.currentTime; val mine = ++reading
            shows(url, MediaStatus.PLAYER_STATE_LOADING)
            thread(isDaemon = true) {
                try {
                    OkHttpClient().newCall(Request.Builder().url(url.replace("192.168.1.20", "127.0.0.1")).build()).execute().use { r ->
                        if (mine != reading) return@thread
                        if (!r.isSuccessful || !plays) return@thread shows(url, MediaStatus.PLAYER_STATE_IDLE, MediaStatus.IDLE_REASON_ERROR)
                        shows(url, MediaStatus.PLAYER_STATE_PLAYING)
                        val piece = ByteArray(4_096); while (mine == reading && r.body.byteStream().read(piece) >= 0) Thread.sleep(5)
                    }
                } catch (_: java.io.IOException) { }
                if (mine == reading) shows(url, MediaStatus.PLAYER_STATE_IDLE, MediaStatus.IDLE_REASON_ERROR)
            }
            return PendingResults.immediatePendingResult(Loaded(true) as MediaChannelResult)
        }
        override fun getMediaStatus() = status
        override fun getApproximateStreamPosition() = 300_000L
        override fun getStreamDuration() = 5_000_000L
        override fun registerCallback(c: Callback) = Unit
        override fun unregisterCallback(c: Callback) = Unit
        override fun stop(): PendingResult<MediaChannelResult> { stopped++; reading++; status?.mediaInfo?.contentId?.let { shows(it, MediaStatus.PLAYER_STATE_IDLE, MediaStatus.IDLE_REASON_CANCELED) }; return PendingResults.immediatePendingResult(Loaded(true) as MediaChannelResult) }
        override fun seek(o: MediaSeekOptions): PendingResult<MediaChannelResult> = PendingResults.immediatePendingResult(Loaded(true) as MediaChannelResult)
    }
    private inner class Tv(c: Context) : CastSession(c, "x", null, CastOptions.Builder().setReceiverApplicationId("x").build(), null, null) {
        val client = Client(); var on = true
        override fun isConnected() = on
        override fun getRemoteMediaClient() = client
        override fun getCastDevice() = null
        override fun addCastListener(l: Cast.Listener) = Unit
        override fun removeCastListener(l: Cast.Listener) = Unit
    }

    private var ended = 0
    private val film = Playable.External("Test", null, false)
    private val sources by lazy { http.url("/movie/a/b/1.mp4").toString().let { listOf(CastSource(it, "video/mp4", Route.RELAY), CastSource(it, "video/mp4", Route.DIRECT)) } }

    @Before fun setUp() {
        http.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                instead?.let { return it }
                val until = System.currentTimeMillis() + 1_000; while (open.get() > 0 && System.currentTimeMillis() < until) Thread.sleep(5)
                most.accumulateAndGet(open.incrementAndGet(), ::maxOf)
                return MockResponse.Builder().body(object : MockResponseBody {
                    override val contentLength = 5_000_000_000
                    override fun writeTo(sink: BufferedSink) = try { val piece = ByteArray(1_024); while (instead == null) { sink.write(piece); sink.flush(); Thread.sleep(2) } } finally { open.decrementAndGet() }
                }).build()
            }
        }
        http.start()
        val manager = context.getSystemService(ConnectivityManager::class.java); val network = manager.activeNetwork!!
        shadowOf(manager).setNetworkCapabilities(network, ShadowNetworkCapabilities.newInstance().also { shadowOf(it).addTransportType(NetworkCapabilities.TRANSPORT_WIFI) })
        shadowOf(manager).setLinkProperties(network, LinkProperties().apply {
            setLinkAddresses(listOf(ReflectionHelpers.callConstructor(LinkAddress::class.java, ClassParameter.from(InetAddress::class.java, InetAddress.getByName("192.168.1.20")), ClassParameter.from(Int::class.javaPrimitiveType!!, 24))))
        })
        cast.listener = object : CastTarget.Listener {
            override fun onConnected(running: RemoteMedia?) = Unit
            override fun onRemoteMedia(running: RemoteMedia) = Unit
            override fun onDisconnected(lastPositionMs: Long) = Unit
            override fun onFinished() = Unit
            override fun onStoppedOnDevice() { ended++ }
            override fun onSourceChosen(source: CastSource) = Unit
            override fun onConnectFailed(reason: String) = Unit
        }
        ReflectionHelpers.getField<SessionManagerListener<CastSession>>(cast, "sessions").onSessionStarted(tv, "x")
    }
    @After fun tearDown() { tv.client.reading++; cast.stop(); scope.cancel(); relay.close(); http.close() }

    private fun pass(ms: Long, step: Long = 100) { repeat((ms / step).toInt()) { shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(step)); Thread.sleep(3) } }
    private fun until(what: String, test: () -> Boolean) { val end = System.currentTimeMillis() + 20_000; while (!test()) { if (System.currentTimeMillis() > end) throw AssertionError("$what: ${cast.state.value}, ${tv.client.loads}"); pass(100, 50) } }
    private val now get() = cast.state.value
    /** Der Fernseher meldet, was los ist. */
    private fun news() = ReflectionHelpers.getField<RemoteMediaClient.Callback>(cast, "callback").onStatusUpdated()

    private fun plays() { cast.load(film, sources, 0, "ich"); until("läuft") { now.status == Status.PLAYING } }
    /** Der Film lief, dann ist der Anbieter weg. */
    private fun breaks(how: MockResponse) { plays(); instead = how; until("der Fernseher merkt es") { tv.client.status!!.playerState == MediaStatus.PLAYER_STATE_IDLE }; news() }

    @Test fun anOutageOnlyInterrupts() {
        breaks(down); until("wartet") { now.notice == PlaybackController.OFFLINE }
        pass(90_000); assertEquals(Status.LOADING, now.status); assertEquals(PlaybackController.OFFLINE, now.notice); assertNull(now.error); assertEquals("Die Stelle bleibt", 300_000, now.positionMs)
        val tries = tv.client.loads.size; assertTrue("$tries Versuche", tries in 8..40)
        instead = null; until("geht weiter") { now.status == Status.PLAYING }; assertEquals(300_000, tv.client.loads.last().second); assertEquals(0, ended); assertEquals("nie zwei Verbindungen", 1, most.get())
    }

    @Test fun afterFiveMinutesItSaysWhy() {
        breaks(down); until("wartet") { now.notice == PlaybackController.OFFLINE }; pass(330_000); assertEquals(Status.ERROR, now.status)
        assertEquals("Keine Verbindung. Prüfe dein Internet und versuche es erneut.", now.error); assertEquals(300_000, now.positionMs); val n = tv.client.loads.size; pass(60_000); assertEquals("Dann ist Ruhe", n, tv.client.loads.size)
    }

    @Test fun stoppingEndsTheWaiting() {
        breaks(down); until("wartet") { now.notice == PlaybackController.OFFLINE }; cast.stop(); assertEquals(Status.IDLE, now.status)
        instead = null; val n = tv.client.loads.size; pass(30_000); assertEquals(n, tv.client.loads.size); assertEquals(Status.IDLE, now.status); assertEquals(0, open.get())
    }

    /** Wer während des Wartens auf Pause tippt und aus dem Zimmer geht, findet den Film später an derselben Stelle. */
    @Test fun pausingEndsTheWaiting() {
        breaks(down); until("wartet") { now.notice == PlaybackController.OFFLINE }; cast.setPlaying(false); news(); cast.refreshPosition()
        assertEquals(Status.PAUSED, now.status); assertNull(now.notice); assertEquals(300_000, now.positionMs)
        instead = null; val n = tv.client.loads.size; pass(330_000); assertEquals("Nichts springt von selbst an", n, tv.client.loads.size); assertEquals(Status.PAUSED, now.status); assertEquals(0, open.get()); assertEquals(0, ended)
        cast.seekTo(400_000); cast.refreshPosition(); assertEquals(400_000, now.positionMs)
        cast.setPlaying(true); until("geht weiter") { now.status == Status.PLAYING }; assertEquals(n + 1, tv.client.loads.size); assertEquals(400_000, tv.client.loads.last().second); assertEquals("nie zwei Verbindungen", 1, most.get())
    }

    /** Weiter, obwohl der Anbieter noch weg ist: Dann wird wieder gewartet. */
    @Test fun playingAgainGoesOnWaiting() {
        breaks(down); until("wartet") { now.notice == PlaybackController.OFFLINE }; cast.setPlaying(false); pass(1_000); cast.setPlaying(true); until("wartet wieder") { now.notice == PlaybackController.OFFLINE }
        pass(30_000); assertEquals(Status.LOADING, now.status); assertEquals(0, ended); instead = null; until("geht weiter") { now.status == Status.PLAYING }; assertEquals(300_000, tv.client.loads.last().second)
    }

    /** Auch beim ersten Laden: Der Fernseher hat den Auftrag vielleicht schon und finge sonst allein an. */
    @Test fun pausingWhileItLoadsStartsNothing() {
        cast.load(film, sources, 60_000, "ich"); until("geladen") { tv.client.loads.isNotEmpty() }; if (now.status != Status.LOADING) return
        cast.setPlaying(false); assertEquals(Status.PAUSED, now.status); assertEquals(60_000, now.positionMs); assertEquals(1, tv.client.stopped); pass(30_000); assertEquals(1, tv.client.loads.size); assertEquals(0, open.get())
        cast.stop(); cast.setPlaying(true); pass(3_000); assertEquals("Nach dem Beenden ist nichts mehr gemerkt", 1, tv.client.loads.size)
    }

    /** Der Fernseher zeigt noch den Rest von vorhin, und jemand tippt den Sender nochmals an. Der einzige Weg braucht das Internet. */
    @Test fun theOldPictureIsNotSomeoneElse() {
        plays(); val old = tv.client.loads.last().first; instead = down; tv.client.reading++; tv.client.shows(old, MediaStatus.PLAYER_STATE_BUFFERING)
        val only = listOf(CastSource(http.url("/live/a/b/1.ts").toString(), "application/x-mpegurl", Route.SEGMENT))
        repeat(2) { cast.load(film, only, 0, "ich"); until("wartet") { ended > 0 || now.notice == PlaybackController.OFFLINE }; pass(7_000); assertEquals("${it + 1}. Tipp", 0, ended); assertEquals(PlaybackController.OFFLINE, now.notice) }
        tv.client.shows(old, MediaStatus.PLAYER_STATE_IDLE, MediaStatus.IDLE_REASON_CANCELED); until("am Fernseher beendet") { ended == 1 }
        // War dort schon vorher Schluss, hält das den neuen Start nicht auf.
        cast.load(film, only, 0, "ich"); until("wartet") { ended > 1 || now.notice == PlaybackController.OFFLINE }; pass(7_000); assertEquals(1, ended)
    }

    @Test fun somethingElseOnTheTvEndsTheWaiting() {
        breaks(down); until("wartet") { now.notice == PlaybackController.OFFLINE }; tv.client.shows("https://anderswo.invalid/x", MediaStatus.PLAYER_STATE_PLAYING); until("überlassen") { ended == 1 }
        val n = tv.client.loads.size; instead = null; pass(30_000); assertEquals(n, tv.client.loads.size); assertEquals(Status.IDLE, now.status)
    }

    /** Angehalten, und im Wohnzimmer schaut inzwischen jemand anderes: Hier zu beenden stört dort niemanden. */
    @Test fun somethingElseOnTheTvEndsThePause() {
        breaks(down); until("wartet") { now.notice == PlaybackController.OFFLINE }; val old = tv.client.loads.last().first; cast.setPlaying(false); news(); assertEquals(0, ended)
        tv.client.shows(old, MediaStatus.PLAYER_STATE_BUFFERING); news(); assertEquals("Der Rest von vorhin ist nicht jemand anderes", 0, ended); assertEquals(Status.PAUSED, now.status)
        tv.client.shows("https://anderswo.invalid/x", MediaStatus.PLAYER_STATE_PLAYING); news(); assertEquals(1, ended); assertEquals(Status.IDLE, now.status)
    }

    /** Dasselbe nach einer Störung: Beendet wird nur, was von hier ist. */
    @Test fun closingLeavesTheFilmOfOthersAlone() {
        instead = down; cast.load(film, sources, 0, "ich"); until("geht nicht") { now.status == Status.ERROR }; val n = tv.client.stopped
        tv.client.shows("https://anderswo.invalid/x", MediaStatus.PLAYER_STATE_PLAYING); cast.stop(); assertEquals(n, tv.client.stopped); assertEquals(MediaStatus.PLAYER_STATE_PLAYING, tv.client.status!!.playerState); assertEquals(Status.IDLE, now.status)
    }

    /** Ein neuer Titel ist unterwegs, am Fernseher läuft noch der alte von hier: Beenden heisst beides. */
    @Test fun closingWhileTheNextOneLoadsStopsTheOldOne() {
        plays(); val n = tv.client.stopped; cast.load(Playable.External("Anderes", null, true), sources, 0, "ich"); cast.stop(); assertEquals(n + 1, tv.client.stopped); pass(3_000); assertEquals(0, open.get())
    }

    /** Die Absage auf die eigene Pause kommt oft erst, wenn schon wieder Play getippt ist. */
    @Test fun theOwnPauseDoesNotEndTheNextStart() {
        plays(); val old = tv.client.loads.last().first; instead = down; tv.client.reading++; tv.client.shows(old, MediaStatus.PLAYER_STATE_BUFFERING)
        cast.load(film, listOf(CastSource(http.url("/live/a/b/1.ts").toString(), "application/x-mpegurl", Route.SEGMENT)), 0, "ich"); until("wartet") { now.notice == PlaybackController.OFFLINE }
        cast.setPlaying(false); tv.client.shows(old, MediaStatus.PLAYER_STATE_BUFFERING); cast.setPlaying(true); until("wartet wieder") { ended > 0 || now.notice == PlaybackController.OFFLINE }; pass(3_000); assertEquals(0, ended)
        tv.client.shows(old, MediaStatus.PLAYER_STATE_IDLE, MediaStatus.IDLE_REASON_CANCELED); pass(10_000); assertEquals(0, ended); assertEquals(Status.LOADING, now.status)
    }

    @Test fun aRefusalIsToldAtOnce() { breaks(MockResponse(code = 403)); pass(15_000); assertEquals(Status.ERROR, now.status); assertTrue(now.refused) }

    @Test fun whatNeverRanDoesNotWait() {
        instead = down; cast.load(film, sources, 0, "ich"); pass(15_000); assertEquals(Status.ERROR, now.status); assertEquals("Und es liegt nicht am Format", "Keine Verbindung. Prüfe dein Internet und versuche es erneut.", now.error)
    }

    @Test fun aRealFormatProblemStaysOne() {
        plays(); tv.client.plays = false; instead = MockResponse(body = "kaputt"); until("der Fernseher merkt es") { tv.client.status!!.playerState == MediaStatus.PLAYER_STATE_IDLE }; news()
        pass(15_000); assertEquals(Status.ERROR, now.status); assertTrue(now.error, "Format" in now.error!!)
    }

    /** Der Fernseher hängt an der Leitung und liest nicht mehr: Wer aufhört oder woanders schaut, bekommt den Platz sofort. */
    @Test fun stoppingFreesTheLoginAtOnce() {
        cast.load(film, sources.take(1), 0, "ich"); until("läuft") { now.status == Status.PLAYING }; assertEquals(1, open.get())
        cast.stop(); val end = System.currentTimeMillis() + 1_500; while (open.get() > 0 && System.currentTimeMillis() < end) Thread.sleep(10); assertEquals(0, open.get()); assertEquals(1, tv.client.stopped)
    }

    /** Auch das WLAN kann kurz weg sein, etwa wenn der Router neu startet. */
    @Test fun aLostTvIsWaitedForToo() {
        breaks(down); tv.on = false; pass(60_000); assertEquals(Status.LOADING, now.status); tv.on = true; instead = null; until("geht weiter") { now.status == Status.PLAYING }
    }
}
