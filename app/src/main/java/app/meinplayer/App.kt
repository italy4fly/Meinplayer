package app.meinplayer

import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.launch
import android.app.Application
import android.content.Context
import android.net.wifi.WifiManager
import android.os.Build
import app.meinplayer.core.HomeLink
import app.meinplayer.data.SessionState
import app.meinplayer.data.Sync
import app.meinplayer.core.ProgramGuide
import app.meinplayer.core.StreamRelay
import app.meinplayer.data.LoginStore
import app.meinplayer.data.PinLock
import app.meinplayer.data.Repository
import app.meinplayer.data.UserStore
import app.meinplayer.data.Vault
import app.meinplayer.playback.CastManager
import app.meinplayer.playback.CastTarget
import app.meinplayer.playback.HomeTvLinks
import app.meinplayer.playback.NoCast
import app.meinplayer.playback.PlaybackController
import app.meinplayer.playback.TvButtons
import app.meinplayer.playback.TvLinks
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import coil3.request.crossfade
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

class App : Application(), SingletonImageLoader.Factory {
    val graph by lazy { Graph(this) }

    override fun newImageLoader(context: PlatformContext) = ImageLoader.Builder(context)
        .components { add(OkHttpNetworkFetcherFactory(callFactory = { graph.imageHttp })) }
        .crossfade(true)
        .build()
}

/** Alles, was genau einmal existieren soll. Lebt so lange wie der Prozess. */
class Graph(context: Context) {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    val http: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
        .addInterceptor { chain ->
            chain.proceed(chain.request().newBuilder().header("User-Agent", USER_AGENT).build())
        }
        .build()

    /** Ein hängender Live-Stream soll schnell auffallen, damit neu verbunden wird. */
    val streamHttp: OkHttpClient = http.newBuilder()
        // Sonst wartet der Stream in derselben Schlange wie das Nachladen von Programm und Filmlisten.
        .dispatcher(okhttp3.Dispatcher().apply { maxRequestsPerHost = 16 })
        .readTimeout(12, TimeUnit.SECONDS)
        .build()

    /** Eigener Dispatcher: Hunderte Sender-Logos dürfen die Wiedergabe nicht ausbremsen. */
    val imageHttp: OkHttpClient = http.newBuilder()
        .dispatcher(okhttp3.Dispatcher().apply { maxRequestsPerHost = 8 })
        .readTimeout(15, TimeUnit.SECONDS)
        .build()

    /** Als Fernbedienung läuft nichts auf diesem Gerät: Alles geht sofort an den eingestellten Fernseher. */
    val remote = asRemote

    val user = UserStore(context.filesDir, scope)
    val logins = LoginStore(Vault(context))
    val repository = Repository(context.filesDir, http, logins, user, scope, ProgramGuide(http, context.filesDir, guideSources))
    val relay = StreamRelay(streamHttp, context.cacheDir)
    val cast: CastTarget = castFactory(context, relay, scope)
    val player = PlaybackController(context, streamHttp, repository, user, cast, scope, remote)

    /** Ton und Strom am Fernseher, wo Google Cast nicht hinkommt. */
    val buttons = TvButtons(user, cast, linksFactory(context, http), scope)

    init {
        // Am Fernseher eingeschlafen: Auf der Fernbedienung geht auch der Fernseher selbst aus, wie mit der Aus-Taste.
        if (remote) player.onSleep = {
            // Der Dienst, der dieses Gerät wach hält, endet mit der Wiedergabe. Darum erst den Fernseher ausschalten, dann aufhören.
            scope.launch {
                if (buttons.control != null) buttons.power(off = true)?.let { withTimeoutOrNull(20_000) { it.await() } }
                player.powerOff()
            }
        }
    }

    val pin = PinLock(user)

    private val radio = context.applicationContext.getSystemService(WifiManager::class.java)?.createMulticastLock("abgleich")?.apply { setReferenceCounted(false) }
    /** Hält die Profile mit den anderen Geräten gleich. */
    val sync = Sync(
        context.filesDir, user, scope, deviceName(context, remote), canHost = true, always = remote, port = syncPort,
        radio = { on -> runCatching { if (on) radio?.acquire() else radio?.release() } }, onRules = { scope.launch { if (repository.session.value is SessionState.LoggedIn) repository.refresh() } },
        log = { android.util.Log.i("MeinPlayer", it) }, logins = logins, version = BuildConfig.VERSION_NAME,
    )

    init { repository.awake = { sync.seen && player.state.value.item == null } }

    /** Reihenfolge zählt: Erst endet die Wiedergabe und merkt sich die Stelle im alten Profil, dann gehört die App dem neuen. */
    fun switchProfile(id: String) {
        if (id == user.active.id) return
        player.stop()
        user.activate(id)
        if (user.active.child) pin.lock()
    }

    companion object {
        /** Nur Tests tauschen das aus. */
        internal var castFactory: (Context, StreamRelay, CoroutineScope) -> CastTarget = if (BuildConfig.TV) { _, _, _ -> NoCast } else ::CastManager
        internal var linksFactory: (Context, OkHttpClient) -> TvLinks = ::HomeTvLinks
        internal var guideSources = ProgramGuide.SOURCES
        internal var asRemote = BuildConfig.REMOTE
        internal var syncPort = HomeLink.PORT

        private fun deviceName(context: Context, remote: Boolean): String {
            val model = android.provider.Settings.Global.getString(context.contentResolver, android.provider.Settings.Global.DEVICE_NAME)?.ifBlank { null } ?: Build.MODEL ?: "Android"
            return (if (remote) "Fernbedienung" else if (BuildConfig.TV) "Fernseher" else "Handy") + " ($model)"
        }

        private const val USER_AGENT = "MeinPlayer/${BuildConfig.VERSION_NAME} (Android)"
    }
}

val Context.graph: Graph get() = (applicationContext as App).graph
