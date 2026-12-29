package app.meinplayer

import app.meinplayer.core.CategoryRule
import app.meinplayer.core.ChannelView
import app.meinplayer.core.Credentials
import app.meinplayer.core.Grant
import app.meinplayer.data.LoginStore
import app.meinplayer.data.Vault
import app.meinplayer.data.loginId
import app.meinplayer.data.Look
import app.meinplayer.data.PinHash
import app.meinplayer.data.Progress
import app.meinplayer.data.Shared
import app.meinplayer.data.Sync
import app.meinplayer.data.UserStore
import app.meinplayer.data.merge
import app.meinplayer.data.shared
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.concurrent.atomic.AtomicInteger
import kotlin.random.Random

/** Mehrere Geräte im selben Netz, jedes mit eigenem Ordner. */
class SyncTest {
    @get:Rule val folder = TemporaryFolder()
    private val port = ports.incrementAndGet()

    private inner class Gadget(val name: String, canHost: Boolean = true, val dir: File = folder.newFolder(name)) {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val user = UserStore(dir, scope)
        val reloads = AtomicInteger()
        val logins = LoginStore(Vault(dir)).also { it.open() }
        val names get() = logins.ring.value!!.usable.map { it.credentials!!.username }
        val sync = Sync(dir, user, scope, name, canHost, port = port, onRules = { reloads.incrementAndGet() }, logins = logins, version = "3.2")
        val data get() = user.data.value
        val family get() = user.family.value
        fun shared() = family.shared(0)
        fun open() { sync.start(); if (sync.canHost && sync.linked) Thread.sleep(300) }
        fun now() = runBlocking { sync.now() }
    }

    private fun until(what: String, test: () -> Boolean) { val end = System.nanoTime() + 20_000_000_000; while (!test()) { if (System.nanoTime() > end) throw AssertionError(what); Thread.sleep(50) } }

    private fun pair(host: Gadget, guest: Gadget, who: (Sync.Invitation) -> Map<String, String> = { i -> if (guest.user.active.name == "Ich") mapOf(guest.user.active.id to i.shared.profiles.first().id) else emptyMap() }) {
        host.open()
        host.sync.host()
        Thread.sleep(300)
        val i = runBlocking { guest.sync.knock(host.sync.code.value!!) }
        guest.sync.join(i, Sync.matches(guest.family, i.shared) + who(i))
        guest.open()
        until("verbunden") { host.sync.joined.value?.name == guest.name && host.sync.peers.value.any { it.name == guest.name } && host.family.shared(0).digest() == guest.family.shared(0).digest() }
        assertNull("Der Code gilt nur einmal", host.sync.code.value)
    }

    @Test fun `vier Geraete werden gleich`() {
        val tv = Gadget("Fernseher")
        val phone = Gadget("Handy")
        val pc = Gadget("PC", canHost = false)
        val remote = Gadget("Fernbedienung")
        tv.user.toggleFavorite("live:zdf")
        phone.user.toggleFavorite("movie:1"); phone.user.toggleFavorite("movie:2")
        phone.user.saveProgress("movie:7", Progress(600_000, 5_400_000, System.currentTimeMillis()))
        // "Ich" heisst jeder, darum fragt die App. Hier ist es überall dieselbe Person.
        pair(tv, phone)
        pair(tv, pc)
        // Auch über ein anderes Gerät als das erste
        pair(phone, remote)
        val all = listOf(tv, phone, pc, remote)
        until("alle gleich") { all.forEach { it.now() }; all.map { it.shared().digest() }.distinct().size == 1 }
        all.forEach { g ->
            assertEquals(g.name, 1, g.family.profiles.size)
            assertEquals(g.name, setOf("live:zdf", "movie:1", "movie:2"), g.data.favorites.toSet())
            assertEquals(g.name, 600_000L, g.data.progress.getValue("movie:7").positionMs)
        }
        assertEquals(tv.data.favorites, pc.data.favorites)

        // Am PC weitergeschaut und einen Favoriten entfernt: Der Fernseher weiss es, ohne dass jemand etwas antippt.
        pc.user.saveProgress("movie:7", Progress(1_200_000, 5_400_000, System.currentTimeMillis()))
        pc.user.toggleFavorite("live:zdf")
        until("Änderung kommt von selbst an") { tv.data.progress["movie:7"]?.positionMs == 1_200_000L && "live:zdf" !in tv.data.favorites }
        until("und weiter") { remote.data.progress["movie:7"]?.positionMs == 1_200_000L && "live:zdf" !in remote.data.favorites && "live:zdf" !in phone.data.favorites }
        assertTrue(pc.sync.peers.value.any { it.name == "Fernseher" })
        all.forEach { it.sync.stop() }
    }

    private fun access(name: String, password: String = "p") = Credentials("http://tv.example", name, password)

    @Test fun `Zugaenge kommen erst nach dem Ja auf alle Geraete`() {
        val tv = Gadget("Fernseher"); val phone = Gadget("Handy"); val pc = Gadget("PC", canHost = false)
        listOf(tv, phone, pc).forEach { it.logins.put(access("anna")) }
        phone.logins.put(access("bert"))
        pair(tv, phone); pair(tv, pc)
        listOf(phone, pc, tv).forEach { it.now() }
        assertEquals("Ohne Erlaubnis bleibt alles, wo es ist", listOf("anna"), tv.names)
        assertFalse("Und nichts davon steht bei den Profilen", String(phone.shared().bytes()).contains("bert"))

        phone.logins.share(true)
        until("verteilt") { phone.now(); pc.now(); listOf(tv, pc).all { it.names == listOf("anna", "bert") && it.logins.ring.value!!.share } }
        // Neues Passwort und Löschen kommen auch vom PC aus überall an.
        pc.logins.put(access("bert", "neu")); pc.logins.remove(loginId(access("anna")))
        until("überall") { pc.now(); phone.now(); listOf(tv, phone).all { g -> g.names == listOf("bert") && g.logins.ring.value!!.usable.single().credentials!!.password == "neu" } }

        // Abgemeldet: Dieses Gerät bekommt nichts mehr, bis es wieder mitmacht. Den anderen fehlt nichts.
        pc.logins.clear(); pc.now(); phone.now()
        assertEquals(emptyList<String>(), pc.names); assertEquals(listOf("bert"), phone.names)
        pc.logins.rejoin(); until("wieder da") { pc.now(); pc.names == listOf("bert") }

        phone.logins.share(false); until("aus gilt überall") { phone.now(); pc.now(); listOf(tv, pc).none { it.logins.ring.value!!.share } }
        phone.logins.put(access("cora")); phone.now(); pc.now()
        assertEquals(listOf("bert"), tv.names)
        listOf(tv, phone, pc).forEach { it.sync.stop() }
    }

    @Test fun `ein Ja gilt nicht fuer die naechsten Geraete`() {
        val phone = Gadget("Handy"); val tv = Gadget("Fernseher"); val stranger = Gadget("Fremd")
        phone.logins.put(access("anna")); stranger.logins.put(access("fremd"))
        pair(phone, tv); phone.logins.share(true); until("verteilt") { tv.now(); tv.names == listOf("anna") }
        phone.sync.leave(); until("vergessen") { phone.logins.ring.value!!.shareMark == 0L }
        pair(stranger, phone); repeat(2) { phone.now(); stranger.now() }
        assertEquals(listOf("anna"), phone.names); assertEquals(listOf("fremd"), stranger.names)
        listOf(phone, tv, stranger).forEach { it.sync.stop() }
    }

    @Test fun `ein neues Geraet bekommt alles, ein altes stoert nicht`() {
        val phone = Gadget("Handy"); phone.logins.put(access("anna"))
        val fresh = Gadget("Neu")
        pair(phone, fresh); phone.logins.share(true)
        until("angemeldet") { fresh.now(); fresh.names == listOf("anna") }
        // Version 3.1 kennt keine Zugänge. Profile gleicht sie weiter ab.
        val dir = folder.newFolder("Alt")
        val user = UserStore(dir, fresh.scope)
        val old = Sync(dir, user, fresh.scope, "Alt", canHost = true, port = port)
        phone.sync.host(); Thread.sleep(300)
        old.join(runBlocking { old.knock(phone.sync.code.value!!) }, emptyMap())
        until("Alt abgeglichen") { runBlocking { old.now() }; user.family.value.shared(0).digest() == phone.shared().digest() }
        assertEquals("", phone.sync.peers.value.first { it.name == "Alt" }.version); assertEquals("3.2", phone.sync.peers.value.first { it.name == "Neu" }.version)
        listOf(phone, fresh).forEach { it.sync.stop() }
    }

    @Test fun `falscher Code und kein Geraet`() {
        val host = Gadget("Handy")
        val guest = Gadget("PC", canHost = false)
        assertThrows(Sync.JoinException::class.java) { runBlocking { guest.sync.knock("123456") } }
        host.sync.host(); Thread.sleep(300)
        val code = host.sync.code.value!!
        val wrong = if (code == "000000") "000001" else "000000"
        repeat(5) { assertEquals("Der Code stimmt nicht.", assertThrows(Sync.JoinException::class.java) { runBlocking { guest.sync.knock(wrong) } }.message) }
        assertFalse("Nach fünf Versuchen gibt es einen neuen Code", host.sync.code.value == code)
        assertFalse(host.sync.linked); assertFalse(guest.sync.linked)
        host.sync.stopHosting(); Thread.sleep(300)
        assertThrows(Sync.JoinException::class.java) { runBlocking { guest.sync.knock(code) } }
    }

    @Test fun `Familie kommt zusammen`() {
        val tv = Gadget("Fernseher")
        tv.user.editProfile(tv.user.active.id) { it.copy(name = "Stefan", look = Look(1, 2, 3)) }
        val mia = tv.user.addProfile("Mia", 2, child = true)
        tv.user.setPin(PinHash("s", "h"))
        tv.user.editProfile(mia) { it.copy(access = it.access.copy(allowed = listOf(Grant("movie:1", "x")), confirmed = true)) }
        tv.user.update { it.copy(rules = mapOf("LIVE:5" to CategoryRule.SHOW)) }
        val pc = Gadget("PC", canHost = false)
        pc.user.settings { it.copy(haptics = false) }
        pc.user.toggleFavorite("movie:9")
        val alex = pc.user.addProfile("Alex", 1, child = false)
        pc.user.toggleFavorite("series:3")
        // "Ich" ist hier Stefan, Alex ist neu
        pair(tv, pc) { i -> mapOf(pc.user.active.id to i.shared.profiles.single { it.name == "Stefan" }.id) }
        assertEquals(setOf("Stefan", "Mia", "Alex"), pc.family.profiles.map { it.name }.toSet())
        assertEquals("Stefan", pc.user.active.name)
        assertEquals(Look(1, 2, 3), pc.user.active.look)
        assertEquals(PinHash("s", "h"), pc.family.pin)
        assertTrue(pc.family.children.single().access.confirmed)
        assertEquals(CategoryRule.SHOW, pc.data.rules["LIVE:5"])
        assertEquals("Andere Kategorien brauchen neue Inhalte", 1, pc.reloads.get())
        assertFalse("bleibt Sache des Geräts", pc.data.settings.haptics)
        assertTrue(tv.data.settings.haptics)
        assertEquals(setOf("movie:9", "series:3"), tv.data.favorites.toSet())

        // Mia schaut am PC, während der Fernseher ihr Profil löscht: Sie fällt nicht hinaus, danach ist es überall weg.
        pc.user.activate(mia)
        tv.user.removeProfile(mia)
        assertNull(tv.family.pin)
        until("gelöscht") { pc.now(); mia in pc.family.removed }
        assertEquals("Mia", pc.user.active.name)
        assertNotNull("Die Sperre bleibt, solange ein Kind davorsitzt", pc.family.pin)
        assertEquals(tv.shared().digest(), pc.shared().digest())
        pc.user.activate(alex)
        assertEquals(setOf("Stefan", "Alex"), pc.family.profiles.map { it.name }.toSet())
        assertNull(pc.family.pin)
        pc.now()
        assertEquals(setOf("Stefan", "Alex"), tv.family.profiles.map { it.name }.toSet())
        listOf(tv, pc).forEach { it.sync.stop() }
    }

    @Test fun `Abgleich beenden und kaputte Datei`() {
        val a = Gadget("Handy"); val b = Gadget("Fernseher")
        pair(a, b)
        b.sync.leave()
        b.user.toggleFavorite("movie:5")
        a.now(); Thread.sleep(500)
        assertTrue(b.now().isEmpty())
        assertFalse("movie:5" in a.data.favorites)
        assertTrue(b.sync.peers.value.isEmpty())
        a.sync.stop(); a.user.flush()
        assertNotNull(Gadget("Handy", dir = a.dir).family.link)
        a.user.toggleFavorite("movie:6"); a.user.flush()
        File(a.dir, "family.json").writeText("{kaputt")
        assertTrue("Ein älterer Stand ist da: Profile und Kopplung bleiben", Gadget("Handy", dir = a.dir).family.let { it.link != null && it.profiles.size == a.family.profiles.size })
        a.dir.listFiles { f -> f.name.startsWith("family.json") }!!.forEach { it.writeText("{kaputt") }
        assertNull("Leere Profile dürfen sich nicht verteilen", Gadget("Handy", dir = a.dir).family.link)
    }

    @Test fun `zu oft geraten`() {
        val host = Gadget("Handy"); val guest = Gadget("PC", canHost = false)
        host.sync.host(); Thread.sleep(300)
        repeat(15) { runCatching { runBlocking { guest.sync.knock(if (host.sync.code.value == "111111") "222222" else "111111") } } }
        until("Kein Code mehr") { host.sync.lapsed.value && host.sync.code.value == null }
        host.sync.host()
        assertFalse(host.sync.lapsed.value); assertNotNull(host.sync.code.value)
        // Kurz in eine andere App und zurück: Der Code gilt noch.
        val code = host.sync.code.value
        host.sync.start(); host.sync.stop(); Thread.sleep(500)
        assertEquals(code, host.sync.code.value)
        runBlocking { guest.sync.knock(code!!) }
        // Beim Gast abgebrochen: Verbunden ist nichts.
        until("Code erkannt") { host.sync.joined.value?.name == "PC" }; assertTrue(host.sync.peers.value.isEmpty())
        assertFalse(guest.sync.linked)
    }

    private fun lone(name: String) = UserStore(folder.newFolder(name), CoroutineScope(Dispatchers.Unconfined))

    @Test fun `wer beim Verbinden er selbst bleiben will, bleibt es`() {
        val a = lone("a"); val b = lone("b")
        assertTrue("Ich ist nicht zwingend derselbe Mensch", Sync.matches(a.family.value, b.family.value.shared()).isEmpty())
        val ben = a.addProfile("Ben", 1, child = false)
        a.lead("k"); b.join("k", a.family.value.shared(), emptyMap())
        assertEquals(setOf("Ich", "Ich 2", "Ben"), b.family.value.profiles.map { it.name }.toSet())
        assertEquals("Ich 2", b.active.name)
        b.activate(ben); b.toggleFavorite("movie:3")
        // b macht allein weiter, inzwischen löscht a das Profil. Beim nächsten Verbinden bleibt es auf Wunsch eigenständig.
        b.unlink(); a.removeProfile(ben)
        b.join("k", a.family.value.shared(), Sync.matches(b.family.value, a.family.value.shared()))
        a.merge(b.family.value.shared())
        assertEquals("Ben", b.active.name)
        for (s in listOf(a, b)) assertEquals(listOf("movie:3"), s.family.value.profiles.single { it.name == "Ben" }.data.favorites)
        assertEquals(a.family.value.shared(0).digest(), b.family.value.shared(0).digest())
    }

    @Test fun `benutztes Profil ueberlebt das Ende des Abgleichs`() {
        val a = lone("a"); val b = lone("b"); val c = lone("c")
        val ben = a.addProfile("Ben", 1, child = false)
        a.lead("k"); b.join("k", a.family.value.shared(), mapOf(b.active.id to a.active.id))
        b.activate(ben); b.toggleFavorite("movie:3")
        a.removeProfile(ben); b.merge(a.family.value.shared())
        b.unlink()
        // Jetzt teilt b mit jemand anderem, und auch nach einem Wechsel ist Ben noch da.
        b.lead("k2"); c.join("k2", b.family.value.shared(), emptyMap())
        b.activate(b.family.value.profiles.first { it.name == "Ich" }.id)
        for (s in listOf(b, c)) assertEquals(listOf("movie:3"), s.family.value.profiles.single { it.name == "Ben" }.data.favorites)
    }

    @Test fun `ein neues Geraet aendert weder PIN noch Freigaben`() {
        // Wie nach dem Update von 3.0: Es gibt noch keine Zeitpunkte.
        fun old(name: String, pin: String, access: String) = File(folder.newFolder(name), "family.json").run {
            writeText("""{"activeId":"p$name","profiles":[{"id":"p$name","name":"Stefan"},{"id":"m$name","name":"Mia","child":true,"access":{"allowed":[$access],"confirmed":true}}],"pin":{"salt":"$pin","hash":"h"}}""")
            UserStore(parentFile, CoroutineScope(Dispatchers.Unconfined))
        }
        for ((x, y) in listOf("a" to "z", "z" to "a")) {
            val phone = lone("handy$x"); phone.editProfile(phone.active.id) { it.copy(name = "Stefan") }
            val tv = old("tv$x", x, """{"id":"movie:1","name":"x"}"""); val tablet = old("tablet$x", y, "")
            fun join(s: UserStore) { val all = phone.family.value.shared(); s.join("k", all, Sync.matches(s.family.value, all)); phone.merge(s.family.value.shared()) }
            phone.lead("k"); join(tv); join(tablet); tv.merge(phone.family.value.shared())
            for (s in listOf(phone, tv, tablet)) {
                assertEquals(x, s.family.value.pin!!.salt)
                assertEquals(listOf("movie:1"), s.family.value.children.single().access.allowed.map { it.id })
            }
        }
    }

    @Test fun `Serie ausblenden trotz falscher Uhr`() {
        val a = lone("a")
        val ahead = System.currentTimeMillis() + 600_000
        a.saveProgress("episode:1", Progress(10, 100, ahead, seriesId = 7))
        a.hideSeries(7)
        assertTrue(a.data.value.progress.getValue("episode:1").updatedAt <= a.data.value.hiddenSeries.getValue(7))
        a.saveProgress("episode:1", Progress(20, 100, System.currentTimeMillis(), seriesId = 7))
        assertTrue("Weitergeschaut ist sie wieder da", a.data.value.progress.getValue("episode:1").updatedAt > a.data.value.hiddenSeries.getValue(7))
    }

    @Test fun `neuere Aenderung gewinnt, egal in welcher Reihenfolge`() {
        fun store(n: Int) = UserStore(folder.newFolder("z$n"), CoroutineScope(Dispatchers.Unconfined))
        for (seed in 1..60) {
            val r = Random(seed)
            val s = List(3) { store(seed * 10 + it) }
            s[0].lead("k")
            s.drop(1).forEach { it.join("k", s[0].family.value.shared(), mapOf(it.active.id to s[0].active.id)) }
            fun swap(a: UserStore, b: UserStore) { val x = a.family.value.shared(); b.merge(x); a.merge(b.family.value.shared()) }
            repeat(120) {
                val g = s.random(r)
                val k = "movie:${r.nextInt(8)}"
                when (r.nextInt(13)) {
                    0, 1 -> g.toggleFavorite(k)
                    2, 3 -> g.saveProgress(k, Progress(r.nextLong(1000), 1000, System.currentTimeMillis() - r.nextLong(5)))
                    4 -> g.clearProgress(k)
                    5 -> g.addRecent("k${r.nextInt(30)}")
                    6 -> g.addView(ChannelView("k${r.nextInt(3)}", r.nextLong(4), r.nextInt(900)))
                    7 -> g.dismiss(k)
                    8 -> g.hideSeries(r.nextInt(4))
                    9 -> g.update { d -> d.copy(variants = d.variants + (k to r.nextInt(3)), rules = if (r.nextBoolean()) d.rules + (k to CategoryRule.HIDE) else d.rules - k) }
                    10 -> g.settings { it.copy(autoNext = r.nextBoolean()) }
                    11 -> g.editProfile(g.active.id) { it.copy(name = "N${r.nextInt(5)}") }
                    else -> { val (a, b) = s.shuffled(r); swap(a, b) }
                }
            }
            // Zusammenführen ist unabhängig davon, wer anfängt
            val (x, y, z) = s.map { it.family.value.shared(0) }
            assertEquals(merge(x, y, 0).digest(), merge(y, x, 0).digest())
            assertEquals(merge(merge(x, y, 0), z, 0).digest(), merge(x, merge(y, z, 0), 0).digest())
            assertEquals(x.digest(), merge(x, x, 0).digest())
            assertEquals("Übertragen ändert nichts", x.digest(), Shared.of(x.bytes()).digest())
            swap(s[0], s[1]); swap(s[1], s[2]); swap(s[0], s[1])
            assertEquals("Lauf $seed", 1, s.map { it.family.value.shared(0).digest() }.distinct().size)
            assertEquals(s[0].data.value.favorites, s[2].data.value.favorites)
        }
    }

    @Test fun `was zuletzt geschah, gilt`() {
        val a = UserStore(folder.newFolder("a"), CoroutineScope(Dispatchers.Unconfined))
        val b = UserStore(folder.newFolder("b"), CoroutineScope(Dispatchers.Unconfined))
        a.toggleFavorite("movie:1")
        a.lead("k"); b.join("k", a.family.value.shared(), mapOf(b.active.id to a.active.id))
        fun swap() { b.merge(a.family.value.shared()); a.merge(b.family.value.shared()) }
        // Entfernt bleibt entfernt, auch wenn das andere Gerät es noch hat
        a.toggleFavorite("movie:1"); swap()
        assertTrue(a.data.value.favorites.isEmpty() && b.data.value.favorites.isEmpty())
        // Uhr des einen Geräts geht eine Stunde vor: Danach muss das andere trotzdem noch etwas ändern können
        val ahead = System.currentTimeMillis() + 3_600_000
        a.saveProgress("movie:2", Progress(10, 100, ahead)); swap()
        b.saveProgress("movie:2", Progress(50, 100, System.currentTimeMillis())); swap()
        assertEquals(50L, a.data.value.progress.getValue("movie:2").positionMs)
        b.clearProgress("movie:2"); swap()
        assertNull(a.data.value.progress["movie:2"])
        a.saveProgress("movie:2", Progress(20, 100, System.currentTimeMillis())); swap()
        assertEquals(20L, b.data.value.progress.getValue("movie:2").positionMs)
        // Reihenfolge der zuletzt gesehenen Sender
        a.addRecent("zdf"); Thread.sleep(3); b.addRecent("rtl"); Thread.sleep(3); a.addRecent("ard"); Thread.sleep(3); swap(); a.addRecent("rtl"); swap()
        assertEquals(listOf("rtl", "ard", "zdf"), b.data.value.recentChannels)
    }

    private companion object { val ports = AtomicInteger(18_900) }
}
