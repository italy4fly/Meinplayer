package app.meinplayer

import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.launch
import android.app.Application
import android.content.Context
import android.net.wifi.WifiManager
import android.os.Build
import android.os.PowerManager
import android.os.SystemClock
import app.meinplayer.core.Downloader
import app.meinplayer.core.HomeLink
import app.meinplayer.data.SessionState
import app.meinplayer.data.SpielbuchStore
import app.meinplayer.data.Sync
import app.meinplayer.core.ProgramGuide
import app.meinplayer.core.StreamRelay
import app.meinplayer.core.search.GenreDirectory
import app.meinplayer.data.LoginStore
import app.meinplayer.data.PinLock
import app.meinplayer.data.Repository
import app.meinplayer.data.UserStore
import app.meinplayer.data.Vault
import app.meinplayer.downloads.DownloadKeeper
import app.meinplayer.downloads.Downloads
import app.meinplayer.downloads.Net
import app.meinplayer.downloads.nets
import app.meinplayer.playback.CastManager
import app.meinplayer.playback.CastTarget
import app.meinplayer.playback.Guest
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
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import okhttp3.OkHttpClient
import java.io.File
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

class App : Application(), SingletonImageLoader.Factory {
    /** Hält fest, woran die App scheitert. */
    val box by lazy { BlackBox(File(filesDir, "berichte"), ::secrets) }
    private val everything = lazy { Graph(this, box) }
    val graph by everything

    /** Eigenständig: Klingelt ein Wecker, braucht es dafür weder Anbieter noch Netz. */
    val reminders by lazy { Reminders(this, CoroutineScope(SupervisorJob() + Dispatchers.IO + box.handler)) }

    override fun onCreate() {
        super.onCreate()
        box.install()
        // Liest eine Datei: Bis die Oberfläche danach fragt, ist das erledigt.
        if (BuildConfig.V4) thread(name = "Erinnerungen", isDaemon = true) { reminders }
        // Android braucht für die Antwort manchmal einen Moment; der Start wartet nicht darauf.
        thread(name = "Fehlerbericht", isDaemon = true) { box.review(this) }
    }

    /** Nur was ohnehin schon im Speicher liegt: Mitten in einem Absturz wird nichts mehr geöffnet. */
    private fun secrets(): List<String> = if (!everything.isInitialized()) emptyList() else runCatching {
        graph.logins.ring.value?.logins.orEmpty().mapNotNull { it.credentials }.flatMap { listOf(it.server, it.username, it.password) }
    }.getOrDefault(emptyList())

    override fun newImageLoader(context: PlatformContext) = ImageLoader.Builder(context)
        .components { add(OkHttpNetworkFetcherFactory(callFactory = { graph.imageHttp })) }
        .crossfade(true)
        .build()
}

/** Alles, was genau einmal existieren soll. Lebt so lange wie der Prozess. */
class Graph(context: Context, val box: BlackBox) {
    /** Mit Fänger: Ein unerwarteter Fehler in einem Nebenjob beendet nicht die ganze App. */
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate + box.handler)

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

    /** Bilder, die es nicht gibt, werden eine Weile nicht mehr angefragt. */
    val deadLinks = DeadLinks({ DeadLinks.online(context) }, SystemClock::elapsedRealtime)

    /** Eigener Dispatcher: Hunderte Sender-Logos dürfen die Wiedergabe nicht ausbremsen. */
    val imageHttp: OkHttpClient = http.newBuilder()
        .dispatcher(okhttp3.Dispatcher().apply { maxRequestsPerHost = 8 })
        .connectTimeout(6, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .addInterceptor(deadLinks)
        .build()

    /** Als Fernbedienung läuft nichts auf diesem Gerät: Alles geht sofort an den eingestellten Fernseher. */
    val remote = asRemote

    init { lookAtDevice(context) }
    /** So heisst dieses Gerät bei den anderen. */
    val device = deviceName(context, remote)

    val user = UserStore(context.filesDir, scope)
    val logins = LoginStore(Vault(context))
    internal val introDay by lazy { app.meinplayer.ui.IntroDay(context) }
    internal val dockSpot by lazy { app.meinplayer.ui.DockSpot(context) }
    val repository = Repository(context.filesDir, http, logins, user, scope, ProgramGuide(http, context.filesDir, guideSources), people = withSearch)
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
    /** Spielstände, Spielzeit und Kinderradio aller Geräte. Auch die Fernbedienung hat eines: Sie versteht es nicht, gibt es aber weiter. */
    val spielbuch = SpielbuchStore(context.filesDir) { android.util.Log.i("MeinPlayer", it) }.also { it.follow(user, scope) }
    /** Hält die Profile mit den anderen Geräten gleich. */
    val sync = Sync(
        context.filesDir, user, scope, device, canHost = true, always = remote, port = syncPort,
        radio = { on -> runCatching { if (on) radio?.acquire() else radio?.release() } }, onRules = { scope.launch { if (repository.session.value is SessionState.LoggedIn) repository.refresh() } },
        log = { android.util.Log.i("MeinPlayer", it) }, logins = logins, version = BuildConfig.VERSION_NAME, book = spielbuch, hold = { stayAwake(context) },
    )

    /** Was auf den anderen eigenen Geräten läuft. */
    val others = app.meinplayer.playback.Others(sync, user, repository, player, scope, when { BuildConfig.TV -> "dem Fernseher"; BuildConfig.HINGE -> "dem Fold"; else -> "dem $GADGET" })

    /** Nur in Gebrauch, wo [BuildConfig.V4] gilt. Die Fernbedienung merkt sich darin nur, wonach zuletzt gesucht wurde. */
    val reminders = (context.applicationContext as App).reminders

    /** „Spielen“ für Kinder; null, wo es das nicht gibt. */
    internal val playroom: Playroom?
    /** Einmal für alle, die es wissen müssen: Android meldet jedes Netz jedem einzeln. */
    private val net by lazy { netFactory(context) }
    /** Filme und Folgen für unterwegs. Null, wo es sie nicht gibt: Dann läuft davon auch nichts. */
    val downloads: Downloads? = if (!withDownloads || !PLAYS_HERE) null else Downloads(
        File(context.filesDir, "downloads"), { context.getExternalFilesDir("downloads") }, repository, user, http, imageHttp, scope, net, loader = loaderFactory,
    ).also { d ->
        d.follow(player, { sync.elsewhere(child = true) }, sync::listen)
        others.downloads = d
    }
    /** Hält die App wach, solange geladen wird. */
    val keeper = downloads?.let { DownloadKeeper(context.applicationContext, it, user, scope) { sync.seen } }

    /** Die neue Suche. Null, solange sie ausgeschaltet ist: Dann wird weder etwas gemerkt noch gesammelt. */
    val finder: Finder? = if (!withSearch) null else Finder(File(context.filesDir, "suche"), repository, user, scope, if (remote) null else Finder.quiet(this, net)) { directory(context) }

    init {
        if (BuildConfig.V4 || withSearch) reminders.follow(this)
        playroom = Playroom.of(context, this)
        // Fernbedienung und PC sagen weiterhin nichts darüber und werden auch nicht gefragt.
        if (PLAYS_HERE || BuildConfig.TV) sync.watch = others
        repository.awake = { sync.seen && player.state.value.item == null && player.guest.value == null }
        DeadLinks.onNetwork(context, deadLinks::clear)
        repository.load.map { it.loading }.distinctUntilChanged().filter { it }.onEach { deadLinks.clear() }.launchIn(scope)
        // Zuletzt: Ab hier ist alles da, was der Dienst braucht.
        if (BuildConfig.REMOTE) Vermittler.follow(context.applicationContext, user, scope)
    }

    /** Reihenfolge zählt: Erst endet die Wiedergabe und merkt sich die Stelle im alten Profil, dann gehört die App dem neuen. */
    fun switchProfile(id: String) {
        if (id == user.active.id) return
        player.showOut(Guest.Leave.PROFILE)
        player.stop()
        others.forget()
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
        internal var withDownloads = BuildConfig.DOWNLOADS
        internal var withSearch = BuildConfig.SEARCH
        internal var netFactory: (Context) -> StateFlow<Net> = ::nets
        internal var loaderFactory: (OkHttpClient) -> Downloader = { Downloader(it) }

        private fun deviceName(context: Context, remote: Boolean): String {
            val model = android.provider.Settings.Global.getString(context.contentResolver, android.provider.Settings.Global.DEVICE_NAME)?.ifBlank { null } ?: Build.MODEL ?: "Android"
            return (if (remote) "Fernbedienung" else if (BuildConfig.TV) "Fernseher" else GADGET) + " ($model)"
        }

        /** Hält den Prozessor während eines Abgleichs wach. Mit Frist: Bleibt ein Gespräch hängen, kostet es nicht die ganze Nacht Strom. */
        private fun stayAwake(context: Context): AutoCloseable? = runCatching {
            val lock = context.applicationContext.getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "MeinPlayer:abgleich")
            lock.setReferenceCounted(false); lock.acquire(60_000)
            AutoCloseable { lock.release() }
        }.getOrNull()

        /** Zu gross, um immer dazuliegen: gelesen wird es, wenn das Verzeichnis der Suche entsteht. */
        private fun directory(context: Context): GenreDirectory? = try { GenreDirectory(context.assets.open("filme.bin").use { it.readBytes() }) } catch (_: java.io.IOException) { null }

        private const val USER_AGENT = "MeinPlayer/${BuildConfig.VERSION_NAME} (Android)"
    }
}

val Context.graph: Graph get() = (applicationContext as App).graph
