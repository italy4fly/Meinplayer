package app.meinplayer

import app.meinplayer.core.Credentials
import app.meinplayer.core.Device
import app.meinplayer.core.HomeLink
import app.meinplayer.data.Head
import app.meinplayer.data.KidBook
import app.meinplayer.data.LoginStore
import app.meinplayer.data.Peer
import app.meinplayer.data.Shared
import app.meinplayer.data.SharedLogins
import app.meinplayer.data.Shelf
import app.meinplayer.data.Spielbuch
import app.meinplayer.data.SpielbuchStore
import app.meinplayer.data.Sync
import app.meinplayer.data.Timed
import app.meinplayer.data.Used
import app.meinplayer.data.UserStore
import app.meinplayer.data.Vault
import app.meinplayer.data.built
import app.meinplayer.data.bytes
import app.meinplayer.data.chosen
import app.meinplayer.data.digest
import app.meinplayer.data.kid
import app.meinplayer.data.shared
import app.meinplayer.data.shelf
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.Base64
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger

/** Das Spielbuch unterwegs zwischen echten Geräten, jedes mit eigenem Ordner. */
class SpielbuchSyncTest {
    @get:Rule val folder = TemporaryFolder()
    private val port = ports.incrementAndGet()
    private val all = ArrayList<Gadget>()

    /** @param knows false: vor 4.8 oder der PC */
    private inner class Gadget(val name: String, knows: Boolean = true, always: Boolean = false, canHost: Boolean = true, port: Int = this@SpielbuchSyncTest.port, val dir: File = folder.newFolder(name)) {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val log = CopyOnWriteArrayList<String>()
        val user = UserStore(dir, scope)
        val logins = LoginStore(Vault(dir)).also { it.open() }
        val book = if (knows) SpielbuchStore(dir) { log += it }.also { it.follow(user, scope) } else null
        /** Wie oft das Gerät wach gehalten wurde und wie oft gerade. */
        val holds = AtomicInteger(); val held = AtomicInteger()
        val sync = Sync(dir, user, scope, name, canHost, always, port, logins = logins, version = if (knows) "4.8" else "4.7", log = { log += it }, book = book, hold = { holds.incrementAndGet(); held.incrementAndGet(); AutoCloseable { held.decrementAndGet() } })
        val shelf get() = book!!.book.value.shelf(KID, "k")
        init { all += this }
        fun now() = runBlocking { sync.now() }
        fun open() { sync.start(); Thread.sleep(300) }
        fun build(text: String, from: Head? = shelf.heads.firstOrNull()) = book!!.run { val sha = put(text); change { it.shelf(KID, "k") { s -> s.built(from, me, later(null), sha, name, 1, "") } }; sha }
        fun texts() = shelf.heads.map { book!!.text(it.sha) }.toSet()
    }

    @After fun off() = all.forEach { it.scope.cancel(); it.sync.stopHosting() }

    private fun until(what: String, test: () -> Boolean) { val end = System.nanoTime() + 30_000_000_000; while (!test()) { if (System.nanoTime() > end) throw AssertionError(what + all.map { it.name to it.log }); Thread.sleep(50) } }

    /** Schon verbunden, mit demselben Kind. Wie nach dem Koppeln, nur ohne den Weg dorthin. */
    private fun family(vararg g: Gadget) = g.forEach { it.user.lead(LINK); it.user.merge(FAMILY) }

    @Test fun `vier Geraete, das alte und der PC stoeren nicht`() {
        val tv = Gadget("Fernseher"); val phone = Gadget("Handy"); val fold = Gadget("Fold"); val old = Gadget("Alt", knows = false); val pc = Gadget("PC", knows = false, canHost = false)
        family(tv, phone, fold, old, pc)
        val sha = tv.build("Hafen"); phone.book!!.change { it.kid(KID) { k -> k.copy(limit = Timed(40, 7), used = mapOf(phone.book.me to Used(1, 5, 60_000))) } }
        fold.book!!.change { it.kid(KID) { k -> k.copy(shown = mapOf("nur-neu" to Timed(false, 3))) } }
        listOf(tv, phone, fold, old).forEach { it.open() }
        until("alle drei gleich") { all.forEach { it.now() }; listOf(tv, phone, fold).map { it.book!!.book.value.digest() }.distinct().size == 1 && fold.shelf.heads.isNotEmpty() }
        for (g in listOf(tv, phone, fold)) { assertEquals("Hafen", g.book!!.text(sha)); assertEquals(40, g.book.book.value.kid(KID).limit!!.value); assertEquals(setOf("nur-neu"), g.book.book.value.kid(KID).shown.keys) }
        until("Profile gehen überall mit") { all.forEach { it.now() }; all.map { it.user.family.value.shared(0).digest() }.distinct().size == 1 }
        val peers = tv.sync.peers.value.associate { it.name to it.book }; assertEquals(mapOf("Handy" to 1, "Fold" to 1, "Alt" to 0, "PC" to 0), peers)

        // Zu zweit getrennt gebaut: überall steht beides, eine Wahl gilt überall.
        val from = tv.shelf.heads.single(); tv.build("Hafen am Fernseher", from); phone.build("Hafen am Handy", from)
        until("zwei Stände") { tv.now(); phone.now(); fold.now(); listOf(tv, phone, fold).all { it.texts() == setOf("Hafen am Fernseher", "Hafen am Handy") } }
        fold.book.change { it.shelf(KID, "k") { s -> s.chosen(s.heads.first { h -> h.by == "Handy" }.id, fold.book.me, fold.book.later(null)) } }
        until("entschieden") { fold.now(); tv.now(); listOf(tv, phone).all { it.texts() == setOf("Hafen am Handy") && it.shelf.aside.map { h -> it.book!!.text(h.sha) } == listOf("Hafen am Fernseher") } }
        assertTrue("Kein Inhalt und kein Name im Protokoll", all.none { g -> g.log.any { "Hafen" in it || "Mia" in it } })
    }

    @Test fun `die Fernbedienung bringt einen Stand zu einem Geraet, das den Absender nie trifft`() {
        // Jedes nur unter seinem eigenen Anschluss erreichbar: Tablet und Fernseher finden einander nicht.
        val remote = Gadget("Fernbedienung", always = true); val tablet = Gadget("Tablet", canHost = false); val tv = Gadget("Fernseher", canHost = false)
        family(remote, tablet, tv)
        // „always“ hört ohne sichtbare App zu, sobald gekoppelt ist.
        remote.sync.listen(true); Thread.sleep(500); assertFalse(remote.sync.seen)
        tablet.build("vom Tablet"); until("abgegeben") { tablet.now(); remote.shelf.heads.isNotEmpty() }
        tablet.scope.cancel()
        until("abgeholt") { tv.now(); tv.texts() == setOf("vom Tablet") }
        assertEquals(listOf("Fernbedienung"), tv.sync.peers.value.map { it.name })
        // Auch nach einem Neustart der Fernbedienung ist alles noch da.
        assertEquals("vom Tablet", SpielbuchStore(remote.dir) { }.let { s -> s.text(s.book.value.shelf(KID, "k").heads.single().sha) })
    }

    /** Die Fernbedienung nach einem Neustart: schon gekoppelt, und niemand hat sie seither in die Hand genommen. */
    private fun remote(dir: File = folder.newFolder()): Gadget { if (!File(dir, "family.json").exists()) Gadget("Fernbedienung", dir = dir).also { family(it); it.user.flush(); it.scope.cancel() }; return Gadget("Fernbedienung", always = true, dir = dir) }
    private fun Gadget.dies() { scope.cancel(); sync.javaClass.getDeclaredField("server").apply { isAccessible = true }.let { (it.get(sync) as? HomeLink.Server)?.close(); it.set(sync, null) } }

    @Test fun `abends aufs Tablet, morgens an den Fernseher, ohne die Fernbedienung anzufassen`() {
        val remote = remote(); val tablet = Gadget("Tablet", canHost = false); val tv = Gadget("Fernseher", canHost = false); family(tablet, tv)
        val sha = tablet.build("am Abend gebaut")
        until("abgegeben") { tablet.now(); remote.shelf.heads.isNotEmpty() }; tablet.scope.cancel(); assertFalse(remote.sync.seen)
        // Über Nacht beendet Android die App und startet sie neu. Was nach einem Anruf nicht auf der Platte ist, wäre weg.
        until("darf schlafen") { remote.held.get() == 0 }
        remote.dies(); val again = remote(remote.dir)
        until("abgeholt") { tv.now(); tv.texts() == setOf("am Abend gebaut") }; assertEquals(sha, tv.shelf.heads.single().sha); assertFalse(again.sync.seen)
        // Nur wer immer zuhause ist, sagt es auch.
        assertEquals(1, tv.sync.peers.value.single().stays); assertEquals(listOf(0), again.sync.peers.value.filter { it.name == "Fernseher" }.map { it.stays })
    }

    @Test fun `schlaeft die Fernbedienung noch, kommt der naechste Versuch nach Sekunden`() {
        val first = remote(); val tv = Gadget("Fernseher", canHost = false); family(tv); until("kennen sich") { tv.now(); tv.sync.peers.value.any { it.stays > 0 } }
        first.build("für den Morgen"); first.book!!.flush(); first.dies()
        tv.open(); Thread.sleep(2_500); assertTrue(tv.texts().isEmpty())
        remote(first.dir); val at = System.nanoTime(); until("abgeholt") { tv.texts() == setOf("für den Morgen") }; assertTrue("Nicht erst nach einer Minute", System.nanoTime() - at < 25_000_000_000)
    }

    @Test fun `beim Weglegen gibt es einen zweiten Versuch, und solange bleibt das Geraet wach`() {
        val first = remote(); val tablet = Gadget("Tablet", canHost = false); family(tablet); until("kennen sich") { tablet.now(); tablet.sync.peers.value.any { it.stays > 0 } }
        tablet.open(); tablet.sync.stop(); until("Ruhe") { tablet.held.get() == 0 && tablet.holds.get() > 0 }
        first.dies(); tablet.build("zuletzt gebaut"); val before = tablet.holds.get(); tablet.sync.stop(); Thread.sleep(1_500); assertEquals("Wach bis zum Schluss", 1, tablet.held.get())
        val second = remote(first.dir); until("doch noch abgegeben") { second.texts() == setOf("zuletzt gebaut") }; until("darf schlafen") { tablet.held.get() == 0 }; assertEquals(before + 1, tablet.holds.get())
    }

    @Test fun `mit neuer Adresse wird die Fernbedienung in derselben Runde gefunden`() {
        val remote = remote(); val dir = folder.newFolder(); val tv = Gadget("Fernseher", canHost = false, dir = dir); family(tv); until("kennen sich") { tv.now(); tv.sync.peers.value.any { it.stays > 0 } }
        tv.user.flush(); tv.scope.cancel()
        // Unter der gemerkten Adresse ist niemand mehr.
        File(dir, "geraete.json").run { val t = readText(); assertTrue("\"port\":$port" in t); writeText(t.replace("\"port\":$port", "\"port\":1")) }
        remote.build("trotzdem da"); val moved = Gadget("Fernseher", canHost = false, dir = dir)
        assertEquals(listOf("Fernbedienung"), moved.now()); assertEquals(setOf("trotzdem da"), moved.texts()); assertEquals(port, moved.sync.peers.value.single().port)
    }

    /** Ein Gerät, das die Fernbedienung schon kennt, nach einem Neustart. [edit] ändert, was es sich gemerkt hat. */
    private fun knows(name: String, canHost: Boolean, edit: (String) -> String = { it }): Gadget {
        val dir = folder.newFolder(); val g = Gadget(name, canHost = false, dir = dir); family(g); until("kennen sich") { g.now(); g.sync.peers.value.any { it.stays > 0 } }
        g.user.flush(); g.scope.cancel(); File(dir, "geraete.json").run { writeText(edit(readText())) }
        return Gadget(name, canHost = canHost, dir = dir)
    }
    private val Gadget.missed get() = sync.javaClass.getDeclaredField("missed").apply { isAccessible = true }.getBoolean(sync)
    private val Gadget.home get() = sync.peers.value.single { it.stays > 0 }
    private fun Gadget.hears() = (sync.javaClass.getDeclaredField("server").apply { isAccessible = true }.get(sync) as? HomeLink.Server)?.port

    /** Der Router hat neu verteilt: Unter der gemerkten Adresse der Fernbedienung antwortet jetzt das Tablet. */
    @Test fun `antwortet an der alten Adresse ein anderes Geraet, wird die Fernbedienung trotzdem gefunden`() {
        val remote = remote(); until("hört zu") { remote.hears() == port }
        val tablet = Gadget("Tablet"); family(tablet); tablet.open(); until("hört zu") { tablet.hears() != null }; val wrong = tablet.hears()!!; assertTrue(wrong != port)
        val tv = knows("Fernseher", canHost = false) { it.replace("\"port\":$port", "\"port\":$wrong") }; remote.build("trotzdem da")
        assertEquals(wrong, tv.home.port); assertEquals(setOf("Fernbedienung", "Tablet"), tv.now().toSet()); assertEquals(setOf("trotzdem da"), tv.texts()); assertEquals(port, tv.home.port); assertFalse(tv.missed)
        // Ist sie wirklich weg, gilt das Tablet nicht als Ersatz.
        remote.dies(); val later = Gadget("Später", canHost = false, dir = tv.dir.also { tv.user.flush(); tv.scope.cancel(); File(it, "geraete.json").run { writeText(readText().replace("\"port\":$port", "\"port\":$wrong")) } })
        assertEquals(listOf("Tablet"), later.now()); assertTrue(later.missed)
    }

    @Test fun `gehoert die alte Adresse jetzt dem Geraet selbst, gilt das nicht als erreicht`() {
        val remote = remote(); until("hört zu") { remote.hears() == port }; remote.build("trotzdem da")
        // Der Anschluss ist belegt, darum bekommt der Fernseher einen anderen. Genau den soll er sich gemerkt haben.
        val tv = knows("Fernseher", canHost = true); tv.sync.listen(true); until("hört zu") { tv.hears() != null }; val self = tv.hears()!!
        fun mislead() = tv.sync.run { val f = javaClass.getDeclaredField("_peers").apply { isAccessible = true }; @Suppress("UNCHECKED_CAST") (f.get(this) as MutableStateFlow<List<Peer>>).let { s -> s.value = s.value.map { if (it.stays > 0) it.copy(host = "127.0.0.1", port = self) else it } } }
        mislead(); assertEquals(listOf("Fernbedienung"), tv.now()); assertEquals(port, tv.home.port); assertEquals(setOf("trotzdem da"), tv.texts())
        remote.dies(); mislead(); assertEquals(emptyList<String>(), tv.now()); assertTrue(tv.missed)
    }

    @Test fun `wacht die Fernbedienung waehrend der Suche auf, klappt es noch in derselben Runde`() {
        val first = remote(); val tv = Gadget("Fernseher", canHost = false); family(tv); until("kennen sich") { tv.now(); tv.sync.peers.value.any { it.stays > 0 } }
        first.build("gerade noch"); first.book!!.flush(); first.dies()
        val late = Thread { Thread.sleep(300); remote(first.dir) }.apply { start() }; assertEquals(listOf("Fernbedienung"), tv.now()); late.join(); assertEquals(setOf("gerade noch"), tv.texts())
    }

    @Test fun `auf eine Fernbedienung, die seit Wochen schweigt, wartet niemand mehr`() {
        val remote = remote(); fun gone(days: Int) = knows("Tablet$days", canHost = false) { it.replace(Regex("\"at\":\\d+"), "\"at\":${System.currentTimeMillis() - days * 86_400_000L}") }
        val holiday = gone(15); val drawer = gone(30); remote.dies()
        assertEquals(emptyList<String>(), holiday.now()); assertTrue("Nach den Ferien zählt sie noch", holiday.missed); assertEquals(emptyList<String>(), drawer.now()); assertFalse(drawer.missed)
        // Meldet sie sich wieder, ist alles wie vorher.
        val back = remote(remote.dir); until("hört zu") { back.hears() == port }; assertEquals(listOf("Fernbedienung"), drawer.now()); back.dies(); drawer.now(); assertTrue(drawer.missed)
    }

    @Test fun `bei einem Anruf bleibt die Fernbedienung wach, bis er zu Ende ist`() {
        val remote = remote(); val tv = Gadget("Fernseher", canHost = false); family(tv); val sha = tv.build("Hafen"); until("angekommen") { tv.now(); remote.shelf.heads.any { it.sha == sha } }
        until("darf schlafen") { remote.held.get() == 0 }; assertTrue(remote.holds.get() > 0)
    }

    // ---- Störungen ----

    /** Ruft [g] an wie ein Gerät mit 4.8, das dieses Buch hat, und sagt danach, was [talk] will. */
    private fun ring(g: Gadget, book: Spielbuch, talk: (HomeLink.Line) -> Unit) = HomeLink.call("127.0.0.1", port, KEY) { line ->
        line.write(buildJsonObject { putJsonObject("device") { put("id", "probe"); put("name", "Probe") }; put("digest", g.user.family.value.shared().digest()); put("book", book.digest()) }.toString().toByteArray())
        assertTrue(Json.parseToJsonElement(String(line.read()!!)).jsonObject["book"] is JsonPrimitive)
        line.write(book.bytes()); line.read()!!
        talk(line)
    }
    private fun book(vararg text: ByteArray) = Spielbuch(mapOf(KID to KidBook(Timed(5, 99), saves = mapOf("k" to text.foldIndexed(Shelf()) { i, s, t -> s.built(null, "x$i", 9, HomeLink.digest(t), "Probe", 1, "") }))))
    private fun Spielbuch.order() = shelf(KID, "k").heads.map { it.sha }.sorted()

    @Test fun `abgebrochen, falsch oder zu gross aendert nichts`() {
        val g = Gadget("Handy"); family(g); g.build("mein Stand"); val before = g.book!!.book.value; g.open()
        val one = "eins".toByteArray(); val two = "zwei".toByteArray(); val b = book(one, two); val byText = listOf(one, two).associateBy { HomeLink.digest(it) }
        fun still(what: String) { Thread.sleep(400); assertEquals(what, before, g.book.book.value); assertEquals(what, setOf("mein Stand"), g.texts()) }
        ring(g, b) { }; still("gleich nach dem Buch aufgelegt")
        ring(g, b) { it.write(byText.getValue(b.order()[0])) }; still("nach dem ersten Text aufgelegt")
        ring(g, b) { l -> l.write(byText.getValue(b.order()[0])); l.write("etwas anderes".toByteArray()); assertNull(runCatching { l.read() }.getOrNull()) }; still("falsche Prüfsumme")
        val huge = ByteArray(SpielbuchStore.MOST + 1) { 'a'.code.toByte() }; ring(g, book(huge)) { it.write(huge); assertNull(runCatching { it.read() }.getOrNull()) }; still("zu gross")
        // Mitten in einem Text ist die Leitung weg.
        java.net.Socket("127.0.0.1", port).use { s ->
            val out = java.io.DataOutputStream(s.getOutputStream()); out.writeUTF("MeinPlayer1"); out.writeByte('S'.code); out.write(ByteArray(16)); out.writeInt(5_000); out.write(ByteArray(40)); out.flush()
        }
        still("mitten in einer Nachricht aufgelegt")
        assertTrue("Die Profile sind trotzdem abgeglichen", g.sync.peers.value.single().run { name == "Probe" && this.book == 1 })
        // Und beim nächsten Mal klappt alles.
        ring(g, b) { l -> b.order().forEach { l.write(byText.getValue(it)) }; assertEquals("mein Stand", String(l.read()!!)); assertNull(l.read()) }
        until("übernommen") { g.shelf.heads.size == 3 }; assertEquals(5, g.book.book.value.kid(KID).limit!!.value)
        assertFalse(g.log.any { "Stand" in it || "eins" in it || "Mia" in it })
    }

    /** Eine Gegenstelle legt mitten im Text auf, diesmal beim Anrufen. */
    @Test fun `auch beim Anrufen gilt alles oder nichts`() {
        val g = Gadget("Handy", canHost = false); family(g); val before = g.book!!.book.value; val one = "eins".toByteArray(); val b = book(one); var whole = false
        HomeLink.Server("probe", { KEY }, { null }, { }, { line, _ ->
            val hello = Json.parseToJsonElement(String(line.read()!!)).jsonObject
            line.write(buildJsonObject { putJsonObject("device") { put("id", "probe"); put("name", "Probe"); put("port", port) }; put("digest", hello.getValue("digest")); put("book", b.digest()) }.toString().toByteArray())
            line.read()!!; line.write(b.bytes()); if (whole) line.write(one)
        }, { _, _ -> }, port).use {
            assertEquals("Der Rest des Abgleichs zählt trotzdem", listOf("Probe"), g.now()); assertEquals(before, g.book.book.value)
            whole = true; g.now(); assertEquals(setOf("eins"), g.texts())
        }
    }

    // ---- Aufgezeichnete Nachrichten von 4.7 ----

    private fun file(name: String) = javaClass.getResourceAsStream("/abgleich-4.7/$name")!!.use { it.readBytes() }

    @Test fun `ein aufgezeichnetes 4_7 ruft an und wird angerufen`() {
        val g = Gadget("Handy"); g.user.lead(LINK); g.logins.put(Credentials("http://tv.example", "bert", "x")); g.logins.share(true); g.build("bleibt hier"); g.open()
        val shared = file("shared.json")
        HomeLink.call("127.0.0.1", port, KEY) { line ->
            line.write(file("hello.json")); val hello = Json.parseToJsonElement(String(line.read()!!)).jsonObject
            assertEquals("Der Gruss an ein altes Gerät sieht aus wie bisher", emptySet<String>(), hello.keys - Json.parseToJsonElement(String(file("hello.json"))).jsonObject.keys)
            line.write(shared); assertTrue(Shared.of(line.read()!!).profiles.any { it.name == "Mia" }); line.write(file("logins.json")); SharedLogins.of(line.read()!!)
            assertNull("Danach ist Schluss: Mehr versteht es nicht", line.read())
        }
        until("bekannt") { g.sync.peers.value.any { it.id == "probe-geraet" && it.book == 0 && it.version == "4.7" } }
        assertTrue(g.user.family.value.profiles.any { it.name == "Mia" })

        val caller = Gadget("Fold", canHost = false, port = port + 500); caller.user.lead(LINK); caller.logins.put(Credentials("http://tv.example", "bert", "x")); caller.logins.share(true); caller.build("bleibt auch hier"); var extra: ByteArray? = ByteArray(0)
        HomeLink.Server("probe-geraet", { KEY }, { null }, { }, { line, _ ->
            val hello = Json.parseToJsonElement(String(line.read()!!)).jsonObject; assertEquals(64, hello.getValue("book").jsonPrimitive.content.length)
            line.write(file("hello.json")); Shared.of(line.read()!!); line.write(shared); SharedLogins.of(line.read()!!); line.write(file("logins.json")); extra = line.read()
        }, { _, _ -> }, port + 500).use {
            assertEquals(listOf("Fernseher (Probe)"), caller.now()); until("zu Ende") { extra == null }
        }
        assertEquals(setOf("bleibt auch hier"), caller.texts()); assertTrue(caller.user.family.value.profiles.any { it.name == "Mia" })
        assertTrue(caller.log.toString(), caller.log.isEmpty())
    }

    // ---- Während eines Spiels ----

    @Test fun `im Spiel geht der Abgleich weiter, zu sehen ist die App nicht`() {
        val g = Gadget("Handy"); val tv = Gadget("Fernseher"); family(g, tv); val asked = AtomicInteger(); g.book!!.before = { asked.incrementAndGet() }; g.open()
        g.sync.playing(true); g.sync.stop(); Thread.sleep(300)
        assertFalse(g.sync.seen)
        // Der Fernseher erreicht das Handy, obwohl dort nur das Spiel zu sehen ist.
        tv.build("vom Fernseher"); until("angekommen") { tv.now(); g.texts() == setOf("vom Fernseher") }; assertFalse(g.sync.seen); assertTrue(asked.get() > 0)
        // Von selbst, ohne dass jemand etwas antippt: ein neuer Stand, aber nicht jede gespielte Sekunde
        tv.open(); g.build("im Spiel"); until("von selbst") { tv.texts() == setOf("im Spiel") }
        // Mit der Home-Taste hinaus: eine letzte Runde, dann Ruhe.
        g.build("zuletzt"); g.sync.playing(false); until("letzte Runde") { tv.texts() == setOf("zuletzt") }; assertFalse(g.sync.seen)
        until("Ruhe") { tv.now().isEmpty() }
        // Und direkt aus dem Startbildschirm ins Spiel
        g.sync.playing(true); until("wieder da") { tv.now() == listOf("Handy") }; g.sync.start(); assertTrue(g.sync.seen); g.sync.playing(false); assertTrue(g.sync.seen); Thread.sleep(300); assertEquals(listOf("Handy"), tv.now())
        runBlocking { g.sync.settle(1_500) }
    }

    @Test fun `beendet ist beendet`() {
        val a = Gadget("Handy"); val b = Gadget("Fernseher"); family(a, b); a.open(); b.open()
        for (g in listOf(a, b)) g.book!!.change { it.kid(KID) { k -> k.copy(used = k.used + (g.book.me to Used(1, 1, 1))) } }
        until("beide Zeiten") { a.now(); a.book!!.book.value.kid(KID).used.size == 2 }
        b.build("bleibt"); until("da") { b.now(); a.texts() == setOf("bleibt") }
        a.sync.leave(); assertEquals("Fremde Spielzeit zählt nicht mehr, der Spielstand bleibt", setOf(a.book!!.me), a.book.book.value.kid(KID).used.keys); assertEquals(setOf("bleibt"), a.texts())
        b.build("nachher"); b.now(); assertEquals(setOf("bleibt"), a.texts())
    }

    private companion object {
        val ports = AtomicInteger(19_200)
        const val KID = "pkind001"
        val KEY = ByteArray(32) { it.toByte() }
        val LINK: String = Base64.getEncoder().encodeToString(KEY)
        val FAMILY = Shared(listOf(app.meinplayer.data.Profile(KID, "Mia", child = true)))
    }
}
