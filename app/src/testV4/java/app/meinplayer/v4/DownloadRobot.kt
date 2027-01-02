package app.meinplayer.v4

import android.app.Application
import android.os.Looper
import android.os.SystemClock
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ApplicationProvider
import app.meinplayer.AppRobot
import app.meinplayer.BuildConfig
import app.meinplayer.Graph
import app.meinplayer.core.Downloader
import app.meinplayer.core.Episode
import app.meinplayer.core.Movie
import app.meinplayer.core.Series
import app.meinplayer.downloads.DownloadJob
import app.meinplayer.downloads.DownloadService
import app.meinplayer.downloads.Downloads.Answer
import app.meinplayer.downloads.Downloads.State
import app.meinplayer.downloads.Net
import app.meinplayer.downloads.nets
import app.meinplayer.ui.NavViewModel
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import mockwebserver3.MockResponse
import mockwebserver3.RecordedRequest
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.rules.ExternalResource
import org.robolectric.Shadows.shadowOf
import org.robolectric.util.ReflectionHelpers
import java.io.File
import java.time.Duration
import java.util.concurrent.TimeUnit
import kotlin.random.Random

/** Filme und Folgen für unterwegs, gegen einen Anbieter, der wirklich Dateien liefert und nur einen Stream erlaubt. */
abstract class DownloadRobot : AppRobot() {
    protected val net = MutableStateFlow(WIFI)
    protected val app: Application = ApplicationProvider.getApplicationContext()
    // Vor der App: Sie fragt beim Start danach.
    @get:Rule(order = -1) val on = object : ExternalResource() {
        override fun before() {
            // Bis Android 12 prüft Robolectric eine Berechtigung, die sich die App selbst gibt, und kennt sie nicht.
            shadowOf(app).grantPermissions(app.packageName + ".DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION")
            java.security.Security.addProvider(Keys)
            Graph.withDownloads = true; Graph.netFactory = { net }; Graph.loaderFactory = { Downloader(it, { room }, reserve = 1000, overlap = 1000, pauses = listOf(200, 200)) }
        }
        override fun after() { java.security.Security.removeProvider(Keys.name); Keys.kept.clear(); Graph.withDownloads = BuildConfig.DOWNLOADS; Graph.netFactory = ::nets; Graph.loaderFactory = { Downloader(it) }; DownloadJob.running = null; DownloadService.running = false }
    }
    protected var room = Long.MAX_VALUE / 2
    protected val d get() = graph.downloads!!
    protected val dir get() = app.getExternalFilesDir("downloads")!!
    protected val book get() = File(app.filesDir, "downloads/liste.json")

    /** Beim Ersetzen fehlt eine Datei für einen Augenblick. */
    protected fun File.holds(what: String) = runCatching { what in readText() }.getOrDefault(false)

    /** Solange zu, tröpfelt der Anbieter nur: Der Download läuft und wird nicht fertig. */
    @Volatile protected var slow = false
    protected val asked = java.util.Collections.synchronizedList(mutableListOf<String>())
    protected fun video(path: String) = Random(path.substringAfterLast('/').hashCode()).nextBytes(200_000).also { it[0] = 0x1A }
    protected fun serve(r: RecordedRequest): MockResponse {
        val path = r.url.encodedPath; val all = video(path)
        val from = r.headers["Range"]?.substringAfter('=')?.substringBefore('-')?.toInt() ?: 0
        asked += path + "@" + from
        return MockResponse.Builder().code(if (from > 0) 206 else 200).apply { if (from > 0) addHeader("Content-Range", "bytes $from-${all.size - 1}/${all.size}") }
            .body(Buffer().write(all, from, all.size - from)).apply { if (slow) throttleBody(4_000, 700, TimeUnit.MILLISECONDS) }.build()
    }

    protected fun begin() { server.filmSecs = 4; server.episodeSecs = 4; server.film = ::serve; login(); roomy() }
    /** Sonst zählt der freie Platz des Rechners: Unter 500 MB fragt die App erst nach, statt zu laden, und der Tipp auf den Pfeil bestellt nichts. */
    private fun roomy() = main { d.space = { 38_000_000_000 } }
    protected fun <T> main(block: () -> T): T { var r: Result<T>? = null; ui.runOnUiThread { r = runCatching(block) }; return r!!.getOrThrow() }
    protected fun film(name: String): Movie = graph.repository.library.value!!.movies.first { it.name == name }
    protected val dark: Series get() = graph.repository.library.value!!.series.first { it.name == "Dark" }
    protected val folgen: List<Episode> by lazy { runBlocking { graph.repository.seriesDetails(dark.id)!!.episodes } }
    protected fun add(vararg names: String) = names.forEach { n -> assertEquals(Answer.DONE, main { d.add(film(n)) }) }
    protected fun entry(title: String) = d.all.value.first { it.item.title == title }
    /** Läuft es in die Zeit, steht dabei, woran es hing. */
    protected fun until(what: String, condition: () -> Boolean) = try { until(condition) } catch (e: Throwable) { throw AssertionError("$what: ${d.all.value.map { listOf(it.item.title, it.state, it.have, it.total, it.why) }}, Zugang ${d.line}, geholt $asked, ${server.requests.takeLast(8)}", e) }
    protected fun state(title: String) = entry(title).state
    protected fun done(title: String) = until("fertig") { state(title) == State.DONE }
    protected fun flowing(title: String) = until("läuft") { state(title) == State.RUNNING && entry(title).have > 1_000 }
    /** Es vergeht Zeit, ohne dass etwas Bestimmtes geschehen muss. */
    protected fun pass(ms: Long) {
        val end = SystemClock.elapsedRealtime() + ms
        // Kurz schlafen: Die Antworten des Anbieters kommen in echter Zeit, die Uhr der App läuft hier viel schneller.
        val step = maxOf(200, ms / 1_500)
        while (SystemClock.elapsedRealtime() < end) { shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(step)); Thread.sleep(4) }
    }
    protected val play get() = graph.player.state.value
    protected fun live() = main { graph.repository.library.value!!.channels.let { graph.player.playLive(it.first(), it) } }
    protected fun settle() = repeat(25) { shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(20)); Thread.sleep(10) }

    /** Wie nach einem Neustart: eine frische App mit dem, was auf dem Speicher liegt. @param before was sich inzwischen geändert hat */
    protected fun restart(before: () -> Unit = {}) {
        until("Inhalte gemerkt") { File(app.filesDir, "catalog.json").exists() }
        settle(); main { graph.player.stop(); ViewModelProvider(ui.activity)[NavViewModel::class.java].reset(); graph.scope.cancel() }
        before()
        val box = graph.box
        ReflectionHelpers.setField(app, "everything", lazy { Graph(app, box) })
        ui.activityRule.scenario.recreate(); ui.waitForIdle(); roomy()
    }

    @After fun rest() { slow = false; main { graph.scope.cancel() } }

    protected fun <T> await(block: suspend () -> T): T { val j = graph.scope.async { block() }; until { j.isCompleted }; return runBlocking { j.await() } }

    companion object { val WIFI = Net(true, wifi = true, metered = false) }
}

/** Den Schlüsselspeicher von Android gibt es hier nicht. Ohne ihn wäre der Zugang nach einem Neustart vergessen. */
internal object Keys : java.security.Provider("AndroidKeyStore", 1.0, "nur für Tests") {
    val kept = java.util.concurrent.ConcurrentHashMap<String, javax.crypto.SecretKey>()
    private fun readResolve(): Any = Keys
    init { put("KeyStore.AndroidKeyStore", Store::class.java.name); put("KeyGenerator.AES", Maker::class.java.name) }

    class Maker : javax.crypto.KeyGeneratorSpi() {
        private var alias = ""
        override fun engineInit(random: java.security.SecureRandom?) = Unit
        override fun engineInit(size: Int, random: java.security.SecureRandom?) = Unit
        override fun engineInit(p: java.security.spec.AlgorithmParameterSpec, random: java.security.SecureRandom?) { alias = (p as android.security.keystore.KeyGenParameterSpec).keystoreAlias }
        override fun engineGenerateKey(): javax.crypto.SecretKey = javax.crypto.spec.SecretKeySpec(Random.nextBytes(32), "AES").also { kept[alias] = it }
    }

    class Store : java.security.KeyStoreSpi() {
        override fun engineGetKey(alias: String, password: CharArray?) = kept[alias]
        override fun engineDeleteEntry(alias: String) { kept.remove(alias) }
        override fun engineContainsAlias(alias: String) = kept.containsKey(alias)
        override fun engineIsKeyEntry(alias: String) = kept.containsKey(alias)
        override fun engineAliases(): java.util.Enumeration<String> = kept.keys()
        override fun engineSize() = kept.size
        override fun engineLoad(stream: java.io.InputStream?, password: CharArray?) = Unit
        override fun engineStore(stream: java.io.OutputStream?, password: CharArray?) = Unit
        override fun engineIsCertificateEntry(alias: String) = false
        override fun engineGetCertificate(alias: String) = null
        override fun engineGetCertificateChain(alias: String) = null
        override fun engineGetCertificateAlias(cert: java.security.cert.Certificate?) = null
        override fun engineGetCreationDate(alias: String) = null
        override fun engineSetKeyEntry(alias: String, key: java.security.Key, password: CharArray?, chain: Array<out java.security.cert.Certificate>?) = throw UnsupportedOperationException()
        override fun engineSetKeyEntry(alias: String, key: ByteArray, chain: Array<out java.security.cert.Certificate>?) = throw UnsupportedOperationException()
        override fun engineSetCertificateEntry(alias: String, cert: java.security.cert.Certificate?) = throw UnsupportedOperationException()
    }
}
