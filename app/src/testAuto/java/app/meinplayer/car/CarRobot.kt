package app.meinplayer.car

import android.os.Looper
import app.meinplayer.core.ContentType
import app.meinplayer.core.KidsAccess
import app.meinplayer.draht.Draht
import app.meinplayer.draht.Ear
import app.meinplayer.draht.Hitch
import app.meinplayer.draht.Host
import app.meinplayer.draht.No
import app.meinplayer.draht.Play
import app.meinplayer.draht.Source
import app.meinplayer.draht.Start
import app.meinplayer.draht.State
import app.meinplayer.draht.TestPipe
import app.meinplayer.draht.Wish
import app.meinplayer.draht.stream
import app.meinplayer.v4.DownloadRobot
import java.io.IOException
import java.time.Duration
import java.util.TimeZone
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread
import kotlinx.coroutines.flow.MutableStateFlow
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockResponseBody
import mockwebserver3.RecordedRequest
import okio.BufferedSink
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.robolectric.Shadows.shadowOf

/** Die echte Haupt-App mit ihrem Ende des Drahts, gegen einen Anbieter, der mitzählt, wie viele Verbindungen offen sind. Die Auto-App spielt der Test. */
internal abstract class CarRobot : DownloadRobot() {
    val online = MutableStateFlow(true)
    private val made = lazy { main { CarHost(graph, online, TestPipe::create) } }
    val host by made
    val ended = CopyOnWriteArrayList<Pair<String, No>>()
    val changes = AtomicInteger()
    val ear = object : Ear { override fun ended(ticket: String, no: No) { ended += ticket to no }; override fun changed() { changes.incrementAndGet() } }

    // ---- Der Anbieter ----

    val open = AtomicInteger()
    /** So viele Verbindungen waren höchstens zugleich offen. */
    val most = AtomicInteger()
    /** Was der Anbieter auf ein Stück antwortet; null = wie üblich. */
    @Volatile var answer: (RecordedRequest) -> MockResponse? = { null }
    val streamed = CopyOnWriteArrayList<String>()

    /** Wie begin(), aber mit dem zählenden Anbieter und der Auto-App am Draht. */
    fun arrive(user: () -> Unit = { begin() }) {
        val usual = server.http.dispatcher
        server.http.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.url.encodedPath
                if (path.endsWith(".php") || path.endsWith(".xml") || path.startsWith("/cover") || path.startsWith("/szene")) return usual.dispatch(request)
                streamed += path
                // Dass die alte zu ist, merkt der Server erst beim nächsten Schreiben, üblich sind 2 bis 25 ms. So viel Zeit bekommt er, mehr nicht.
                // Gezählt in Schritten und nicht nach der Uhr: Steht der ganze Prüfrechner eine halbe Sekunde still, kann in der Zeit auch die App nichts schliessen.
                var left = 80
                while (open.get() > 0 && left-- > 0) Thread.sleep(5)
                most.accumulateAndGet(open.get() + 1, ::maxOf)
                return answer(request) ?: if (path.startsWith("/live/")) flow() else usual.dispatch(request)
            }
        }
        user()
        ask { hello(Draht.PROTOCOL, ear) }
    }

    /** Ein Strom, der erst aufhört, wenn die App ihn schliesst. @param total null = ohne Ende */
    fun flow(total: Long? = null, code: Int = 200, from: Long = 0): MockResponse = MockResponse.Builder().code(code).body(object : MockResponseBody {
        override val contentLength = total?.let { it - from } ?: -1L
        override fun writeTo(sink: BufferedSink) {
            open.incrementAndGet()
            try {
                val packet = ByteArray(188 * 40) { if (it % 188 == 0) 0x47 else (it % 7).toByte() }
                var left = contentLength
                while (left != 0L) { val n = if (left < 0) packet.size else minOf(left, packet.size.toLong()).toInt(); sink.write(packet, 0, n); sink.flush(); if (left > 0) left -= n; Thread.sleep(4) }
            } finally { open.decrementAndGet() }
        }
    }).apply { if (code == 206) addHeader("Content-Range", "bytes $from-${total!! - 1}/$total") }.build()

    /** Ein Film, der so lange lädt, dass man darin springen kann. */
    fun long(r: RecordedRequest, total: Long = 50_000_000): MockResponse {
        val from = r.headers["Range"]?.substringAfter('=')?.substringBefore('-')?.toLong() ?: 0
        return flow(total, if (from > 0) 206 else 200, from)
    }

    // ---- Die Auto-App ----

    /** Ruft wie die Auto-App nie auf dem Hauptfaden. Der läuft inzwischen weiter, etwas schneller als die echte Uhr. */
    fun <T> ask(what: Host.() -> T): T {
        val h = host; var r: Result<T>? = null
        val t = thread { r = runCatching { h.what() } }
        val until = System.currentTimeMillis() + 40_000
        while (t.isAlive) { idle(10); Thread.sleep(3); check(System.currentTimeMillis() < until) { "Der Aufruf kehrt nicht zurück" } }
        return r!!.getOrThrow()
    }
    fun idle(ms: Long) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))

    fun play(key: String, series: Int = 0, at: Long? = 0): Play = ask { start(Wish(key, series, at)) }.also { assertNull("$key ${it.no}", it.no) }.play!!
    fun refused(key: String, series: Int = 0): No = ask { start(Wish(key, series)) }.also { assertNull(key, it.play) }.no!!
    fun at(p: Play, position: Long = 0): Source = ask { open(p.ticket, p.part, position) }
    /** Liest ein Stück davon und lässt die Leitung offen, wie ein Player, der gerade spielt. */
    fun watch(p: Play, position: Long = 0): java.io.InputStream = at(p, position).also { assertNull("${it.why}", it.why) }.stream().also { assertTrue(it.read(ByteArray(188)) > 0) }
    fun says(p: Play, at: Long = 0, duration: Long = 0, state: State = State.PLAYING) = ask { report(p.ticket, at, duration, state) }
    /** Nochmals fragen, solange die Haupt-App Hoffnung hat. */
    fun again(p: Play, at: Long = 0, hitch: Hitch = Hitch.LOST): Start {
        var s = ask { again(p.ticket, at, hitch) }
        repeat(80) { if (s.no?.soon == true) s = ask { again(p.ticket, at, hitch) } }
        return s
    }
    fun over(p: Play) = until("Schluss") { ended.any { it.first == p.ticket } }.let { ended.first { it.first == p.ticket }.second }
    fun alone() { assertTrue("${most.get()} Verbindungen zugleich, $streamed", most.get() <= 1); val until = System.currentTimeMillis() + 5_000; while (open.get() > 0 && System.currentTimeMillis() < until) Thread.sleep(10); assertEquals("noch offen", 0, open.get()) }

    // ---- Die Familie ----

    val library get() = graph.repository.library.value!!
    fun movie(name: String) = "movie:${library.movies.first { it.name == name }.id}"

    /** Ein Kind, das KiKA und die Kinderfilme darf. */
    fun kid(change: (KidsAccess) -> KidsAccess = { it }): String {
        val c = graph.repository.catalog.value!!
        val id = main { graph.user.addProfile("Mia", 1, child = true) }
        var a = KidsAccess(confirmed = true).withCategory(ContentType.MOVIE, c.movieCategories.first { it.id == "23" }, true)
        c.channels.first { it.name == "KiKA" }.let { a = a.withItem("live:${it.key}", it.name, true) }
        main { graph.user.editProfile(id) { it.copy(access = change(a)) } }
        return id
    }
    fun switch(id: String) { main { graph.switchProfile(id) }; until("Inhalte des Profils") { graph.repository.library.value?.profileId == id } }

    private val zone = TimeZone.getDefault()
    /** Auf dem Gerät ist es jetzt ungefähr so spät. */
    fun hour(h: Int) { TimeZone.setDefault(TimeZone.getTimeZone("GMT%+03d:00".format(Math.floorMod(h - (System.currentTimeMillis() / 3_600_000 % 24).toInt() + 11, 24) - 11))) }

    @After fun leave() { TimeZone.setDefault(zone); if (made.isInitialized()) main { host.close() }; answer = { null } }

    companion object { fun java.io.InputStream.reason() = try { use { while (it.read(ByteArray(8192)) >= 0) Unit }; null } catch (e: IOException) { e.message } }
}
