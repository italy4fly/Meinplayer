package app.meinplayer

import javax.net.ssl.SSLContext
import app.meinplayer.core.HomeLink
import app.meinplayer.core.ProgramGuide
import app.meinplayer.data.LoginStore
import app.meinplayer.data.PinLock
import app.meinplayer.data.Repository
import app.meinplayer.data.SessionState
import app.meinplayer.data.Sync
import app.meinplayer.data.UserStore
import app.meinplayer.data.Vault
import app.meinplayer.playback.CastTarget
import app.meinplayer.playback.Engine
import app.meinplayer.playback.NoCast
import app.meinplayer.playback.PlaybackController
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import okhttp3.Dispatcher
import okhttp3.OkHttpClient
import java.io.File
import java.util.concurrent.TimeUnit

/** Alles, was genau einmal existieren soll. */
class Graph(dir: File, engine: Engine, guideSources: List<ProgramGuide.Feed> = ProgramGuide.SOURCES, syncPort: Int = HomeLink.PORT) {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    val http: OkHttpClient = Trust().let { trust -> OkHttpClient.Builder().sslSocketFactory(SSLContext.getInstance("TLS").apply { init(null, arrayOf(trust), null) }.socketFactory, trust) }
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
        .addInterceptor { chain -> chain.proceed(chain.request().newBuilder().header("User-Agent", USER_AGENT).build()) }
        .build()

    /** Eigener Dispatcher: Hunderte Sender-Logos dürfen den Rest nicht ausbremsen. */
    val imageHttp: OkHttpClient = http.newBuilder().dispatcher(Dispatcher().apply { maxRequestsPerHost = 8 }).readTimeout(15, TimeUnit.SECONDS).build()

    val user = UserStore(dir, scope)
    val logins = LoginStore(Vault(dir))
    val repository = Repository(dir, http, logins, user, scope, ProgramGuide(http, dir, guideSources))
    val remote = BuildConfig.REMOTE
    val cast: CastTarget = NoCast
    val prefs = Prefs(dir)
    val player = PlaybackController(engine, http, repository, user, prefs, scope)
    val pin = PinLock(user)
    /** Hält die Profile mit den anderen Geräten gleich. */
    val sync = Sync(dir, user, scope, "PC" + (System.getenv("COMPUTERNAME")?.ifBlank { null }?.let { " ($it)" } ?: ""), canHost = false, port = syncPort, onRules = { scope.launch { if (repository.session.value is SessionState.LoggedIn) repository.refresh() } }, log = Log::write, logins = logins, version = BuildConfig.VERSION_NAME)

    init { repository.awake = { sync.seen && player.state.value.item == null } }

    /** Reihenfolge zählt: Erst endet die Wiedergabe und merkt sich die Stelle im alten Profil, dann gehört die App dem neuen. */
    fun switchProfile(id: String) {
        if (id == user.active.id) return
        player.stop()
        user.activate(id)
        if (user.active.child) pin.lock()
    }

    companion object { const val USER_AGENT = "MeinPlayer/${BuildConfig.VERSION_NAME} (Windows)" }
}
