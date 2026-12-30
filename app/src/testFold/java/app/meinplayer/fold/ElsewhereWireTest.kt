package app.meinplayer.fold

import app.meinplayer.core.Device
import app.meinplayer.core.HomeLink
import app.meinplayer.data.Ask
import app.meinplayer.data.Handover
import app.meinplayer.data.Now
import app.meinplayer.data.Peer
import app.meinplayer.data.Reply
import app.meinplayer.data.Shared
import app.meinplayer.data.Sync
import app.meinplayer.data.UserStore
import app.meinplayer.data.Watch
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.util.Base64
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger

/** Was über die Leitung geht: Neue Geräte verstehen sich, und alte merken von alldem nichts. */
class ElsewhereWireTest {
    @get:Rule val folder = TemporaryFolder()
    private val port = ports.incrementAndGet()
    private val key = HomeLink.newKey()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val open = mutableListOf<AutoCloseable>()
    @After fun close() = open.forEach { it.close() }

    private inner class Gadget(name: String, watch: Watch?, val log: MutableList<String> = CopyOnWriteArrayList()) {
        val dir = folder.newFolder(name)
        val user = UserStore(dir, scope).also { it.lead(Base64.getEncoder().encodeToString(key)) }
        val sync = Sync(dir, user, scope, name, canHost = true, port = port, log = { log += it }, version = "4.0").also { it.watch = watch; it.start(); open += AutoCloseable { it.stop() } }
        fun ids() = sync.peers.value.associate { it.name to it.id }
        fun now() = runBlocking { sync.now() }
    }

    private fun until(what: String, test: () -> Boolean) { val end = System.nanoTime() + 20_000_000_000; while (!test()) { if (System.nanoTime() > end) throw AssertionError(what); Thread.sleep(50) } }

    // ---- Ein Gerät mit 3.1, 3.2 oder „3.2 Final“, genau so nachgebaut, wie es damals sprach ----

    @Serializable private data class OldHello(val device: Device, val digest: String, val logins: String? = null, val share: Boolean = false, val shareMark: Long = 0)
    private val oldJson = Json { ignoreUnknownKeys = true }

    private inner class Old {
        val user = UserStore(folder.newFolder(), scope).also { it.lead(Base64.getEncoder().encodeToString(key)) }
        /** Dieselbe Person auf beiden Geräten, wie nach dem Eintippen des Codes. */
        fun joins(g: Gadget) = user.join(Base64.getEncoder().encodeToString(key), g.user.family.value.let { Shared(it.profiles, it.removed, it.rules, it.ruleMarks, it.pin, it.pinMark) }, mapOf(user.active.id to g.user.active.id))
        /** Jede Begrüssung, die ankam, Zeichen für Zeichen. */
        val heard = CopyOnWriteArrayList<String>()
        val troubles = CopyOnWriteArrayList<Throwable>()
        val server = HomeLink.Server("alt", { key }, { null }, { }, { line, _ -> try { answer(line) } catch (e: Throwable) { troubles += e; throw e } }, { _, _ -> }, port).also { open += it }
        private fun mine() = user.family.value.let { Shared(it.profiles, it.removed, it.rules, it.ruleMarks, it.pin, it.pinMark) }
        private fun greeting(s: Shared) = OldHello(Device("alt", "Windows (PC)", server.port, "3.2 Final"), s.digest())
        private fun take(bytes: ByteArray) = user.merge(Shared.of(bytes))

        private fun answer(line: HomeLink.Line) {
            val text = String(line.read() ?: return); heard += text
            val hello = oldJson.decodeFromString<OldHello>(text)
            val greeting = greeting(mine())
            line.write(oldJson.encodeToString(greeting).toByteArray())
            if (hello.digest != greeting.digest) line.read()?.let { take(it); line.write(mine().bytes()) }
        }

        fun call(at: Int): OldHello {
            var hello: OldHello? = null
            HomeLink.call("127.0.0.1", at, key) { line ->
                val mine = mine(); val greeting = greeting(mine)
                line.write(oldJson.encodeToString(greeting).toByteArray())
                hello = oldJson.decodeFromString<OldHello>(String(line.read()!!).also { heard += it })
                if (hello!!.digest != greeting.digest) { line.write(mine.bytes()); take(line.read()!!) }
            }
            return hello!!
        }
    }

    private val film = Now("t1", "Lola rennt", key = "movie:4", position = 90_000)

    @Test fun oldAndNewStillSyncBothWays() {
        val asked = AtomicInteger()
        val fold = Gadget("Fold", { _, _ -> asked.incrementAndGet(); Reply(now = film) })
        val old = Old(); old.joins(fold)
        old.user.toggleFavorite("live:zdf"); fold.user.toggleFavorite("movie:7")
        // Das neue ruft das alte an.
        assertEquals(listOf("Windows (PC)"), fold.now())
        until("beide gleich") { fold.now(); old.user.data.value.favorites.toSet() == setOf("live:zdf", "movie:7") && "live:zdf" in fold.user.data.value.favorites }
        assertEquals("Nur ein Feld kommt dazu", setOf("device", "digest", "watch"), Json.parseToJsonElement(old.heard.first()).jsonObject.keys)
        // Das alte ruft das neue an.
        until("hört zu") { HomeLink.find(HomeLink.tag(key), "alt", 300, port = port).isNotEmpty() }
        val at = HomeLink.find(HomeLink.tag(key), "alt", 600, port = port).first().port
        old.user.toggleFavorite("movie:9")
        assertEquals("Fold", old.call(at).device.name)
        until("angekommen") { "movie:9" in fold.user.data.value.favorites }
        assertEquals(0, fold.sync.peers.value.single().watch); assertEquals("3.2 Final", fold.sync.peers.value.single().version)
        // Danach wird es nie gefragt, weder nach dem Laufenden noch um Platz.
        val before = old.heard.size
        assertTrue(runBlocking { fold.sync.elsewhere(seek = true) }.isEmpty())
        assertEquals(Handover.Silent, runBlocking { fold.sync.handOver("alt", "t1", "dem Fold") })
        assertEquals(before, old.heard.size); assertTrue(old.troubles.isEmpty()); assertEquals(0, asked.get()); assertTrue("${fold.log}", fold.log.isEmpty())
    }

    @Test fun aDeviceThatDoesNotTakePartSpeaksExactlyAsBefore() {
        val phone = Gadget("Handy", null); val old = Old()
        old.user.toggleFavorite("live:zdf"); phone.now()
        assertEquals(setOf("device", "digest"), Json.parseToJsonElement(old.heard.first()).jsonObject.keys)
        val tv = Gadget("Fernseher", { _, _ -> Reply(now = film) }); tv.now()
        until("kennt das Handy") { "Handy" in tv.ids() }
        assertTrue(runBlocking { tv.sync.elsewhere() }.isEmpty())
    }

    /** Auf dem Fernseher wurde wieder die alte Fassung installiert, das Fold glaubt aber noch, sie verstehe die Frage. */
    @Test fun aDowngradedDeviceIsLeftInPeace() {
        val fold = Gadget("Fold", { _, _ -> Reply() }); val old = Old(); fold.now()
        @Suppress("UNCHECKED_CAST") val peers = Sync::class.java.getDeclaredField("_peers").apply { isAccessible = true }.get(fold.sync) as kotlinx.coroutines.flow.MutableStateFlow<List<Peer>>
        peers.value = peers.value.map { it.copy(watch = 1) }
        assertTrue(runBlocking { fold.sync.elsewhere() }.isEmpty())
        assertEquals(Handover.Silent, runBlocking { fold.sync.handOver("alt", "t1", "dem Fold") })
        assertTrue("${old.troubles}", old.troubles.isEmpty())
        // Beim nächsten Abgleich stimmt es wieder.
        until("vergessen") { fold.now(); fold.sync.peers.value.single().watch == 0 }
    }

    @Test fun askAndHandOver() {
        val asks = CopyOnWriteArrayList<Ask>()
        var running: Now? = film
        val tv = Gadget("Fernseher (Wohnzimmer)", { a, from -> assertEquals("Fold", from.name); asks += a; if (a.stop != null && a.stop == running?.token) Reply(now = running, done = true).also { running = null } else Reply(now = running) })
        val fold = Gadget("Fold", { _, _ -> Reply() })
        until("bekannt") { fold.now(); fold.sync.peers.value.singleOrNull()?.watch == Sync.WATCH }
        val e = runBlocking { fold.sync.elsewhere(child = true) }.single()
        assertEquals("Fernseher (Wohnzimmer)", e.name); assertEquals(film, e.now); assertTrue(asks.single().child)
        // Inzwischen läuft etwas anderes: Darüber hat niemand entschieden.
        running = film.copy(token = "t2", title = "Dark")
        assertEquals("Dark", (runBlocking { fold.sync.handOver(e.id, "t1", "dem Fold") } as Handover.Changed).now.title)
        assertEquals("t2", (runBlocking { fold.sync.handOver(e.id, "t2", "dem Fold") } as Handover.Free).now!!.token); assertEquals("dem Fold", asks.last().place)
        // Nichts mehr da: Auch das ist frei. Und zu sehen ist auch nichts mehr.
        assertNull((runBlocking { fold.sync.handOver(e.id, "t2", "dem Fold") } as Handover.Free).now)
        assertTrue(runBlocking { fold.sync.elsewhere() }.isEmpty())
        // Ausgeschaltet: rasch und ohne Fehler.
        tv.sync.stop(); until("zu") { runCatching { java.net.Socket("127.0.0.1", fold.sync.peers.value.single().port).close() }.isFailure }
        assertEquals(Handover.Silent, runBlocking { fold.sync.handOver(e.id, "t2", "dem Fold") })
        assertTrue("${fold.log}", fold.log.none { "Lola" in it || "Dark" in it })
    }

    @Test fun nonsenseHarmsNobody() {
        var act: suspend (Ask) -> Reply = { Reply(now = film) }
        val tv = Gadget("Fernseher", { a, _ -> act(a) }); val fold = Gadget("Fold", { _, _ -> Reply() })
        until("bekannt") { fold.now(); fold.sync.peers.value.singleOrNull()?.watch == 1 }
        val peer = fold.sync.peers.value.single()
        fun send(text: String, by: ByteArray = key): String? = runCatching { var r: String? = null; HomeLink.call("127.0.0.1", peer.port, by) { l -> l.write(text.toByteArray()); r = l.read()?.let { String(it) } }; r }.getOrNull()
        val me = """"device":{"id":"x","name":"X"},"digest":"""""
        for (bad in listOf("", "null", "[]", "{", """{$me,"ask":7}""", """{$me,"ask":{}}""", """{$me,"ask":{"to":null}}""", """{$me,"ask":{"to":"${peer.id}","stop":[1]}}""", """{$me,"ask":{"to":"wer anders"}}""", """{$me,"neu":${"[".repeat(200_000)}""", """{$me,"ask":${"{\"a\":".repeat(100_000)}"""))
            assertNull(bad.take(60), send(bad))
        assertTrue(send("""{$me,"ask":{"to":"${peer.id}"}}""")!!.contains("Lola")); assertEquals("Eine Frage ist kein Abgleich", listOf("Fold"), tv.sync.peers.value.map { it.name })
        assertNull("Ein fremder Schlüssel bekommt nichts", send("""{$me,"ask":{"to":"${peer.id}"}}""", HomeLink.newKey()))
        act = { error("kaputt") }; assertTrue(runBlocking { fold.sync.elsewhere() }.isEmpty())
        act = { delay(60_000); Reply(now = film) }
        val t = System.nanoTime(); assertTrue(runBlocking { fold.sync.elsewhere() }.isEmpty()); assertTrue("Hängt nicht", System.nanoTime() - t < 5_000_000_000)
        // Übertriebenes kommt gestutzt an.
        act = { Reply(now = film.copy(title = "Lola\n\n" + "x".repeat(5_000), position = Long.MAX_VALUE)) }
        runBlocking { fold.sync.elsewhere() }.single().now.let { assertEquals(120, it.title.length); assertTrue("\n" !in it.title); assertEquals(86_400_000L, it.position) }
        act = { Reply(now = film) }; assertEquals(film, runBlocking { fold.sync.elsewhere() }.single().now)
        assertEquals("Und der Abgleich geht weiter", listOf("Fernseher"), fold.now())
        assertTrue(tv.log.none { "Lola" in it })
    }

    private companion object { val ports = AtomicInteger(19_300) }
}
