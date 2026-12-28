package app.meinplayer

import app.meinplayer.core.Credentials
import app.meinplayer.core.XtreamException
import app.meinplayer.data.Keyring
import app.meinplayer.data.Login
import app.meinplayer.data.LoginStore
import app.meinplayer.data.SessionState
import app.meinplayer.data.Vault
import app.meinplayer.data.loginId
import app.meinplayer.data.merge
import app.meinplayer.playback.Lines
import app.meinplayer.playback.StillThere
import app.meinplayer.playback.Status
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.swing.Swing
import kotlinx.coroutines.withContext
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import kotlin.random.Random

/** Mehrere Zugänge: hinterlegen, wechseln, ablaufen lassen. */
class LoginsTest {
    @get:Rule val folder = TemporaryFolder()
    private val server = DemoServer()
    private val engine = FakeEngine()
    private lateinit var graph: Graph
    private val player get() = graph.player
    private val state get() = player.state.value

    private fun <T> ui(action: suspend () -> T): T = runBlocking { withContext(Dispatchers.Swing) { action() } }
    private fun until(what: String, seconds: Int = 12, condition: () -> Boolean) {
        val end = System.nanoTime() + seconds * 1_000_000_000L
        while (!ui { condition() }) { check(System.nanoTime() < end) { "Kam nicht: $what. Zustand $state, ${engine.calls}" }; Thread.sleep(20) }
    }
    private fun login(name: String, password: String = "geheim") = Credentials(server.address.trimEnd('/'), name, password)
    private fun id(name: String) = loginId(login(name))
    /** Spielt nur, was der Anbieter auch zulässt. */
    private fun who(url: String?) = url?.toString()?.substringBeforeLast('/')?.substringBeforeLast('/')?.substringAfterLast('/')

    @Before fun start() {
        server.videoCode = 200
        server.others["bert"] = "bertgeheim"; server.others["cora"] = "corageheim"
        engine.works = { (server.active[who(it)] ?: 0) < server.maxConnections }
        graph = ui { Graph(folder.root, engine, emptyList()) }
        ui { graph.repository.login(login("anna")) }
        until("Katalog") { graph.repository.library.value?.isEmpty == false }
    }
    @After fun close() { ui { player.stop() }; server.http.close() }

    private fun more() { ui { graph.repository.add(login("bert", "bertgeheim")); graph.repository.add(login("cora", "corageheim")) } }
    private fun live(name: String) = ui { graph.repository.library.value!!.channels.let { all -> player.playLive(all.first { it.name == name }, all) } }

    @Test fun `belegter Zugang wird schon vor dem Start umgangen`() {
        more(); server.active["anna"] = 1
        live("ZDF")
        until("läuft") { state.status == Status.PLAYING }
        assertEquals("bert", who(engine.url)); assertEquals(id("bert"), player.line)
        // Beim Zappen bleibt es bei der eigenen Leitung, ohne den Anbieter zu fragen.
        val asked = server.requests.count { it.endsWith("api.php?") }
        ui { player.step(1) }
        until("nächster Sender") { state.status == Status.PLAYING && state.item?.title == "RTL" }
        assertEquals("bert", who(engine.url)); assertEquals(asked, server.requests.count { it.endsWith("api.php?") })
    }

    @Test fun `abgelehnt trotz freier Zahlen nimmt den naechsten`() {
        more(); server.countsLag = true; server.active["anna"] = 1; server.active["bert"] = 1
        live("ZDF")
        until("läuft über Cora") { state.status == Status.PLAYING && who(engine.url) == "cora" }
        // Nicht jede Qualität einzeln probiert: je Zugang ein Versuch und eine Nachfrage
        assertEquals(1, engine.calls.count { it.startsWith("open") } - 2)
    }

    @Test fun `alle belegt`() {
        more(); listOf("anna", "bert", "cora").forEach { server.active[it] = 1 }
        live("ZDF")
        until("Meldung") { state.status == Status.ERROR }
        assertEquals(Lines.ALL_BUSY, state.error)
        // Einer hört auf: Nochmal versuchen genügt.
        server.active["cora"] = 0
        ui { player.retry() }
        until("läuft wieder") { state.status == Status.PLAYING }
        assertEquals("cora", who(engine.url))
    }

    @Test fun `ein Film geht nach dem Wechsel an derselben Stelle weiter`() {
        more()
        val film = ui { graph.repository.library.value!!.movies.first() }
        ui { player.play(app.meinplayer.playback.Playable.Film(film), 600_000) }
        until("läuft") { state.status == Status.PLAYING }
        ui { engine.listener!!.onTime(700_000) }
        // Die Verbindung reisst ab, und inzwischen hat jemand anderes den Zugang.
        server.active["anna"] = 1
        ui { engine.listener!!.onError() }
        until("weiter über Bert") { state.status == Status.PLAYING && who(engine.url) == "bert" }
        assertEquals(700_000L, engine.start)
    }

    @Test fun `ein einziger Zugang fragt niemanden`() {
        val asked = server.requests.size
        live("ZDF")
        assertEquals(Status.PLAYING, state.status); assertEquals(asked, server.requests.size)
    }

    @Test fun `offline ist nicht belegt`() {
        more(); server.videoCode = 404; engine.works = { false }
        live("ZDF")
        until("Meldung", 30) { state.status == Status.ERROR }
        assertTrue(state.error, "offline" in state.error!!)
        assertEquals("Alles über denselben Zugang", setOf("anna"), server.streams.toSet())
    }

    @Test fun `falsches Passwort und fremder Anbieter kommen nicht auf die Liste`() {
        assertThrows(XtreamException::class.java) { ui { graph.repository.add(login("bert", "falsch")) } }
        val other = DemoServer().apply { foreign = true }
        // Dieselbe Maschine unter anderem Namen, damit die Adresse allein nichts beweist.
        val e = assertThrows(XtreamException::class.java) { ui { graph.repository.add(Credentials(other.address.replace("localhost", "127.0.0.1").trimEnd('/'), "dora", "geheim")) } }
        assertTrue(e.message, "anderen Anbieter" in e.message!!)
        val same = DemoServer()
        ui { graph.repository.add(Credentials(same.address.replace("localhost", "127.0.0.1").trimEnd('/'), "dora", "geheim")) }
        assertEquals(2, graph.repository.logins.size)
        listOf(other, same).forEach { it.http.close() }
    }

    @Test fun `laeuft der erste ab, uebernimmt der zweite`() {
        more(); server.expired += "anna"
        ui { graph.repository.refresh() }
        until("geladen") { !graph.repository.load.value.loading && graph.repository.api?.credentials?.username == "bert" }
        assertNull(graph.repository.load.value.error)
        live("ZDF"); until("läuft") { state.status == Status.PLAYING }
        assertEquals("bert", who(engine.url))
    }

    @Test fun `gespeichert wird verschluesselt an einem Ort, und nach dem Neustart ist alles da`() {
        more()
        graph.logins.move(id("cora"), -2)
        val again = LoginStore(Vault(folder.root)).also { it.open() }
        assertEquals(listOf("cora", "anna", "bert"), again.ring.value!!.usable.map { it.credentials!!.username })
        ui { graph.user.flush() }
        folder.root.walk().filter { it.isFile && it.name != "zugaenge.bin" }.forEach { f -> assertFalse(f.name, listOf("geheim", "\"anna\"", "\"bert\"").any { it in f.readText() }) }
        assertTrue(graph.repository.isPassword("corageheim")); assertFalse(graph.repository.isPassword("nein"))
    }

    @Test fun `der Zugang aus 3_1 zieht um`() {
        val dir = folder.newFolder("alt")
        // Verschlüsselt wie in 3.1, unter Windows also wirklich mit Windows.
        Vault(dir).write("""{"server":"http://tv.example","username":"anna","password":"geheim"}""")
        assertTrue(File(dir, "zugaenge.bin").renameTo(File(dir, "zugang.bin")))
        val store = LoginStore(Vault(dir)).also { it.open() }
        assertEquals("anna", store.ring.value!!.usable.single().credentials!!.username)
        assertFalse(File(dir, "zugang.bin").exists())
        assertEquals(store.ring.value, LoginStore(Vault(dir)).also { it.open() }.ring.value)
    }

    @Test fun `abmelden vergisst alles nur hier`() {
        more(); ui { graph.logins.share(true); graph.repository.logout() }
        assertEquals(SessionState.LoggedOut, graph.repository.session.value)
        assertTrue(graph.logins.ring.value!!.let { it.logins.isEmpty() && it.apart })
        assertNull("Meldet anderen nichts", graph.logins.shared())
        ui { graph.repository.login(login("anna")) }
        assertEquals(1, graph.repository.logins.size)
    }

    @Test fun `zusammenfuehren ist ueberall gleich, und Geloeschtes bleibt weg`() {
        val r = Random(7)
        fun some() = List(r.nextInt(5)) { Login("z${r.nextInt(4)}", if (r.nextInt(4) == 0) null else login("u", "p${r.nextInt(3)}"), rank = r.nextInt(3), mark = r.nextLong(4)) }.distinctBy { it.id }
        repeat(2_000) {
            val (a, b, c) = Triple(some(), some(), some())
            assertEquals(merge(a, b), merge(b, a)); assertEquals(merge(merge(a, b), c), merge(a, merge(b, c))); assertEquals(merge(a, a), merge(a, emptyList()))
        }
        val x = Login("x", login("anna"), mark = 5)
        assertNull(merge(listOf(x), listOf(x.copy(credentials = null))).single().credentials)
        assertEquals(emptyList<Login>(), Keyring(listOf(x.copy(credentials = null))).usable)
    }

    @Test fun `nach einem Aussetzer bleibt die eigene Leitung im Rennen`() {
        more(); server.active["bert"] = 1; server.active["cora"] = 1
        live("ZDF"); until("läuft") { state.status == Status.PLAYING }
        // Kurz weg: Der Anbieter zählt den alten Stream noch ein paar Sekunden und lehnt so lange ab.
        val field = player.javaClass.getDeclaredField("playingSince").apply { isAccessible = true }
        ui { field.setLong(player, sinceBoot() - 30_000) }
        server.active["anna"] = 1
        ui { engine.listener!!.onError() }
        Thread.sleep(5_500); server.active["anna"] = 0
        until("wieder da", 15) { state.status == Status.PLAYING }
        assertEquals("anna", who(engine.url))
    }

    @Test fun `abmelden waehrend der Anbieter noch antwortet`() {
        repeat(20) { ui { graph.repository.refresh() }; Thread.sleep((it % 5).toLong()); ui { graph.repository.logout() }; ui { graph.repository.login(login("anna")) } }
        until("Katalog") { graph.repository.library.value?.isEmpty == false }
    }

    @Test fun `was sich nicht lesen laesst, wird nicht ueberschrieben`() {
        val dir = folder.newFolder("kaputt"); val file = File(dir, "zugaenge.bin").apply { writeText("unlesbar") }
        val store = LoginStore(Vault(dir)).also { it.open() }
        assertNull("Nimmt am Verteilen nicht teil", store.shared())
        store.answered(false, 99); store.fresh(); store.share(false)
        assertEquals("unlesbar", file.readText())
        store.rejoin(); store.answered(false, 100)
        assertEquals("Auch ein Holen ohne Ergebnis lässt alles liegen", "unlesbar", file.readText())
        store.put(login("anna")); assertTrue("anna" in Vault(dir).read()!!)
        store.clear(); assertFalse("anna" in Vault(dir).read()!!)
    }

    @Test fun `loeschen gilt nur dort, wo geteilt wird`() {
        val store = LoginStore(Vault(folder.newFolder("l"))).also { it.open() }
        store.put(login("anna")); store.put(login("bert")); store.remove(id("bert"))
        assertEquals("Spurlos weg", 1, store.ring.value!!.logins.size)
        store.share(true); store.put(login("bert")); store.remove(id("bert"))
        assertNull(store.ring.value!!.logins.first { it.id == id("bert") }.credentials)
        store.fresh(); assertFalse(store.ring.value!!.share); assertEquals(0L, store.ring.value!!.shareMark)
    }

    @Test fun `Schaust du noch`() {
        var now = 0L
        val still = StillThere({ true }) { now }
        fun pass(ms: Long, live: Boolean = true) = still.tick(true, live).let { now += ms; still.tick(true, live) }
        assertFalse(pass(StillThere.LONG - 1)); assertFalse(still.asking.value)
        assertFalse(pass(2)); assertTrue(still.asking.value)
        still.touch(); assertFalse(still.asking.value)
        pass(StillThere.LONG + 1); assertTrue("Keine Antwort beendet", pass(StillThere.WAIT + 1)); assertFalse(still.asking.value)
        // Ein langer Film ist kein Grund zu fragen, die fünfte Folge ohne Tastendruck schon.
        pass(StillThere.LONG + 1, live = false); assertFalse(still.asking.value)
        repeat(StillThere.EPISODES) { still.nextEpisode() }; still.tick(true, false); assertTrue(still.asking.value)
        assertNotNull(still)
    }
}
