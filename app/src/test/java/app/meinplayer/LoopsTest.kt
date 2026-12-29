package app.meinplayer

import android.content.Context
import android.net.ConnectivityManager
import android.net.LinkAddress
import android.net.LinkProperties
import android.net.NetworkCapabilities
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import app.meinplayer.core.Credentials
import app.meinplayer.core.ProgramGuide
import app.meinplayer.core.StreamRelay
import app.meinplayer.core.TvKey
import app.meinplayer.core.TvLink
import app.meinplayer.data.LoginStore
import app.meinplayer.data.Repository
import app.meinplayer.data.Sync
import app.meinplayer.data.Tv
import app.meinplayer.data.TvControl
import app.meinplayer.data.UserStore
import app.meinplayer.data.Vault
import app.meinplayer.data.guarded
import app.meinplayer.playback.CastManager
import app.meinplayer.playback.CastSource
import app.meinplayer.playback.Route
import app.meinplayer.playback.TvButtons
import app.meinplayer.playback.TvLinks
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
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
import java.net.BindException
import java.net.InetAddress
import java.net.ServerSocket
import java.net.SocketAddress
import java.time.Duration
import java.util.concurrent.CopyOnWriteArrayList

/** Was im Hintergrund endlos läuft, überlebt einen unerwarteten Fehler. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class LoopsTest {
    @get:Rule val folder = TemporaryFolder()
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val errors = CopyOnWriteArrayList<Throwable>()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate + CoroutineExceptionHandler { _, e -> errors += e })
    private val server = DemoServer()
    private val user by lazy { UserStore(folder.newFolder(), scope) }

    @After fun tearDown() { scope.cancel(); server.http.close() }

    private fun until(what: String, stepMs: Long = 50, test: () -> Boolean) {
        val end = System.nanoTime() + 15_000_000_000
        while (!test()) { if (System.nanoTime() > end) throw AssertionError(what); shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(stepMs)); Thread.sleep(5) }
    }

    @Test fun guardedKeepsGoingUntilItIsCancelled() {
        var rounds = 0
        val loop = scope.launch { while (true) { guarded { if (++rounds % 2 == 0) error("x") else throw CancellationException("galt nur etwas darin") }; kotlinx.coroutines.delay(10) } }
        until("Runden") { rounds > 5 }
        assertTrue(errors.isNotEmpty() && errors.all { it is IllegalStateException })
        loop.cancel()
        val so = rounds
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1))
        assertEquals(so, rounds); assertTrue(loop.isCancelled)
        val waiting = scope.launch { guarded { awaitCancellation() }; rounds = -1 }
        waiting.cancel(); shadowOf(Looper.getMainLooper()).idle()
        assertEquals("Ein Abbruch geht durch", so, rounds)
    }

    @Test fun syncGoesOn() {
        // Ein Schlüssel, der sich nicht lesen lässt: Jede Runde scheitert, aber es muss weitere geben.
        user.lead("!kaputt!")
        val sync = Sync(folder.newFolder(), user, scope, "Test", canHost = false, port = 18_991)
        sync.start()
        until("drei Runden", 5_000) { errors.size >= 3 }
        assertTrue(errors.all { it is IllegalArgumentException })
        sync.stop()
    }

    private fun repository(feeds: List<ProgramGuide.Feed> = emptyList()): Repository {
        val dir = folder.newFolder()
        return OkHttpClient().let { Repository(dir, it, LoginStore(Vault(context)), user, scope, ProgramGuide(it, dir, feeds)) }
    }

    @Test fun hourlyReloadGoesOn() {
        var asked = 0
        repository().awake = { asked++; error("x") }
        until("dreimal gefragt", 600_000) { asked >= 3 }
        assertTrue(errors.size >= 3)
    }

    @Test fun guideGoesOn() {
        // Eine unbrauchbare Adresse lässt jeden Versuch mit einem Programmfehler scheitern.
        val repository = repository(listOf(ProgramGuide.Feed("keine Adresse", "DE")))
        val login = scope.async { repository.login(Credentials(server.address, "anna", "geheim")) }
        until("angemeldet") { login.isCompleted && repository.catalog.value != null }
        until("ein Fehler") { errors.isNotEmpty() }
        val first = errors.size
        until("weitere Versuche", 600_000) { errors.size >= first + 3 }
        assertTrue(errors.toString(), errors.all { it is IllegalArgumentException })
        assertFalse(repository.load.value.loading)
    }

    @Test fun libraryRecoversAndNeverKeepsTheOldSelection() {
        val repository = repository()
        val login = scope.async { repository.login(Credentials(server.address, "anna", "geheim")) }
        until("angemeldet") { login.isCompleted && repository.library.value?.isEmpty == false }
        val good = repository.catalog.value!!
        val catalog = ReflectionHelpers.getField<kotlinx.coroutines.flow.MutableStateFlow<app.meinplayer.core.Catalog?>>(repository, "_catalog")
        // Nur beim Auswählen, nicht schon beim Vergleich mit dem bisherigen Stand
        val broken = object : AbstractList<app.meinplayer.core.Movie>() {
            override val size = 1
            override fun get(index: Int) = if (Throwable().stackTrace.any { it.className.endsWith(".Library") }) error("kaputt") else good.movies.first().copy(id = -1)
        }
        catalog.value = good.copy(movies = broken)
        until("gemeldet") { errors.any { it.message == "kaputt" } }
        until("nichts statt Altem") { repository.library.value == null }
        catalog.value = good
        until("geht weiter") { repository.library.value?.isEmpty == false }
    }

    @Test fun nextKeyArrivesAfterAFailure() {
        val pressed = mutableListOf<TvKey>()
        val control = TvControl(TvControl.Kind.SAMSUNG, "s", "Test", "tv")
        val links = object : TvLinks by FakeLinks() {
            override fun open(control: TvControl, onToken: (String) -> Unit) = object : TvLink {
                override suspend fun press(key: TvKey) { if (key == TvKey.MUTE) error("kaputt"); pressed += key }
                override suspend fun power(off: Boolean) = Unit
                // Auch das Aufräumen danach geht schief
                override fun close() { error("kaputt") }
            }
        }
        user.setTv(Tv("t", "Test")); user.setControl("t", control)
        val buttons = TvButtons(user, FakeCast(), links, scope)
        buttons.press(TvKey.MUTE)
        until("Fehler gemeldet") { errors.isNotEmpty() }
        buttons.press(TvKey.VOLUME_UP)
        until("nächste Taste") { pressed == listOf(TvKey.VOLUME_UP) }
    }

    @Test fun relayWithoutAPortIsAnOrdinaryCastError() {
        val relay = StreamRelay(OkHttpClient(), folder.newFolder()) { object : ServerSocket() { override fun bind(endpoint: SocketAddress?, backlog: Int) = throw BindException("belegt") } }
        val manager = context.getSystemService(ConnectivityManager::class.java)
        val network = manager.activeNetwork!!
        shadowOf(manager).setNetworkCapabilities(network, ShadowNetworkCapabilities.newInstance().also { shadowOf(it).addTransportType(NetworkCapabilities.TRANSPORT_WIFI) })
        shadowOf(manager).setLinkProperties(network, LinkProperties().apply {
            setLinkAddresses(listOf(ReflectionHelpers.callConstructor(LinkAddress::class.java, ClassParameter.from(InetAddress::class.java, InetAddress.getByName("192.168.1.20")), ClassParameter.from(Int::class.javaPrimitiveType!!, 24))))
        })
        val cast = CastManager(context, relay, scope)
        val source = CastSource("http://127.0.0.1:1/x.mp4", "video/mp4", Route.RELAY)
        val url = scope.async { cast.prepare(source) }
        until("vorbereitet") { url.isCompleted }
        @Suppress("OPT_IN_USAGE") assertNull(url.getCompleted())
        assertTrue(errors.toString(), errors.isEmpty())
        val movie = app.meinplayer.playback.Playable.External("Test", null, false)
        assertTrue(cast.failureText(movie, listOf(source)), "nicht an den Fernseher weiterreichen" in cast.failureText(movie, listOf(source)))
    }
}
