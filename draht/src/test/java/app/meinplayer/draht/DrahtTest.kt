package app.meinplayer.draht

import android.os.IBinder
import android.os.IInterface
import android.os.Parcel
import android.os.ParcelFileDescriptor
import android.os.RemoteException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Tut, als läge die Gegenseite in einem anderen Prozess: Jeder Aufruf geht wirklich durch ein Paket. */
private class Far(private val near: IBinder) : IBinder by near {
    override fun queryLocalInterface(descriptor: String): IInterface? = null
    override fun transact(code: Int, data: Parcel, reply: Parcel?, flags: Int): Boolean { data.setDataPosition(0); return near.transact(code, data, reply, flags).also { reply?.setDataPosition(0) } }
}

private fun far(host: Host, check: () -> Unit = { }, fault: (Throwable) -> Unit = { throw AssertionError(it) }): Host = HostProxy(ICarHost.Stub.asInterface(Far(HostStub(host, check, fault))))

/** Die Regeln gegen die erfundene Haupt-App, quer durch den ganzen Draht. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class FakeHostTest : HostRules() {
    private val fake = FakeHost()
    override val host = far(fake)
    override val film = "movie:55"
    override val bytes get() = fake.film
    override val channel = "live:s0"

    @Test fun `Stören und Nachsehen`() {
        val heard = mutableListOf<Pair<String, No>>(); var changed = 0
        host.hello(1, object : Ear { override fun ended(ticket: String, no: No) { heard += ticket to no }; override fun changed() { changed++ } })
        fake.refuse += No(Why.BUSY, "Besetzt", phone = true, anyway = true); assertEquals(No(Why.BUSY, "Besetzt", phone = true, anyway = true), host.start(Wish("series:7")).no)
        val p = host.start(Wish("series:7")).play!!; assertEquals("episode:7102", p.key); assertEquals(7, p.series); assertEquals(3, p.after!!.number)
        assertEquals(p.after, host.start(Wish(p.after!!.key, p.series)).play!!.let { q -> assertEquals("Dunkle Wasser", q.title); Episode(q.key, 3, "Folge 3", "45 Min.", phone = true) })
        fake.changed(); assertEquals(1, changed)
        val t = fake.ticket!!; host.report(t, 5_000, 90_000, State.PLAYING); fake.end(No(Why.PHONE, "Am Handy läuft jetzt etwas anderes.")); assertEquals(listOf(t to No(Why.PHONE, "Am Handy läuft jetzt etwas anderes.")), heard)
        assertEquals(listOf(Triple(5_000L, 90_000L, State.PLAYING)), fake.reports.toList()); assertNull(fake.ticket); assertEquals("p2", host.child("p2").who.id); assertTrue(host.home().children.isEmpty())
    }

    @Test fun `ein Abriss ist kein Ende`() {
        val p = host.start(Wish("movie:55")).play!!; fake.cut = 50_000 to Why.EXPIRED
        assertEquals(Why.EXPIRED, assertThrows(CutException::class.java) { fake.open(p.ticket, p.part, 0).stream().readBytes() }.why)
        // Stirbt die Haupt-App, nennt niemand einen Grund: Dann zählt, dass weniger kam als versprochen.
        fake.cut = 50_000 to Why.EXPIRED; assertEquals(Why.OTHER, assertThrows(CutException::class.java) { host.open(p.ticket, p.part, 0).stream().readBytes() }.why)
        fake.refuseOpen += Why.BUSY; assertEquals(Why.BUSY, host.open(p.ticket, p.part, 0).why)
    }

    @Test fun `eine neue Verbindung schliesst die alte`() {
        val p = host.start(Wish("live:s0")).play!!; val a = fake.open(p.ticket, p.part, 0).stream(); a.read(); val b = host.open(p.ticket, p.part, 0).stream()
        assertThrows(CutException::class.java) { while (a.read(ByteArray(8_192)) >= 0) Unit }; assertTrue(b.read() >= 0); assertEquals(1, fake.mostAtOnce); assertEquals(1, fake.openNow)
        host.stop(p.ticket, 0, 0); assertEquals(0, fake.openNow)
    }

    @Test fun `Playlist zeigt nur auf Stücke des Tickets`() {
        fake.hls = true; val p = host.start(Wish("live:s1")).play!!; assertEquals(Form.HLS, p.form)
        val lines = host.open(p.ticket, p.part, 0).stream().use { it.readBytes().decodeToString() }.lines().filter { it.isNotEmpty() && !it.startsWith("#") }; assertEquals(3, lines.size)
        for (l in lines) { val (t, n) = Draht.partOf(l)!!; assertEquals(p.ticket, t); host.open(t, n, 0).data!!.close() }
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class DrahtTest {
    @Test fun `alles kommt an, wie es war`() {
        fun <T> same(value: T, there: String, back: T) = assertEquals(there, value, back)
        val who = Who("p1", "Zoë «Ä»", true, 3); val item = Item("series:7", "Über „Uns“ \n \u0000", "S1", .25f, true, true); val show = Show("Tagesschau", 1, 2); val e = Episode("episode:1", 4, "x", "y", true, 1f, true)
        Home(Phase.READY, "t", who, false, listOf(item), true, true, true, true, listOf(who), "s").let { same(it, "Home", Draht.decode(Draht.encode(it))) }
        Rows(listOf(Row("r", listOf(item))), "t").let { same(it, "Rows", Draht.decode(Draht.encode(it))) }
        Film(item, "l", "p", 9, "t").let { same(it, "Film", Draht.decode(Draht.encode(it))) }
        Episodes(item, listOf(0, 1), 1, 200, true, listOf(e), "episode:1", "t").let { same(it, "Episodes", Draht.decode(Draht.encode(it))) }
        Channels(listOf(Group("a", "b")), "a", 60, true, listOf(Channel("live:zdf", "ZDF", true, true, show, show)), "t").let { same(it, "Channels", Draht.decode(Draht.encode(it))) }
        Wish("episode:9", 7, 0, true).let { same(it, "Wish", Draht.decode(Draht.encode(it))) }; assertNull(Draht.decode<Wish>(Draht.encode(Wish("a"))).at)
        Start(Play("t", 3, Form.HLS, true, 5, "k", 7, "a", "b", true, e, show, show, "n"), No(Why.BUSY, "x", true, true, true)).let { same(it, "Start", Draht.decode(Draht.encode(it))) }
        Go(No(Why.PHONE), show, show).let { same(it, "Go", Draht.decode(Draht.encode(it))) }
    }

    @Test fun `neuere Fassungen dürfen mehr sagen`() {
        assertEquals(Home(), Draht.decode<Home>("""{"phase":"DREAMING","mehr":{"a":[1]},"who":{"name":"","alter":3}}"""))
        assertEquals(No(Why.OTHER, "Text"), Draht.decode<No>("""{"why":"NEUER_GRUND","text":"Text"}""")); assertEquals(Why.OTHER, whyOf("NEUER_GRUND")); assertEquals(Why.OTHER, whyOf(null))
        assertEquals(Hello.Fit.YES, Hello(1, 1).fit(1, 1)); assertEquals(Hello.Fit.YES, Hello(3, 1).fit(1, 1)); assertEquals(Hello.Fit.HOST_TOO_OLD, Hello(1, 1).fit(2, 2)); assertEquals(Hello.Fit.CAR_TOO_OLD, Hello(3, 2).fit(1, 1)); assertEquals(Hello.Fit.HOST_TOO_OLD, Hello().fit(1, 1))
    }

    @Test fun `die grössten Listen passen durch`() {
        val long = "Ein sehr langer Titel mit Umlauten äöü, wie ihn Anbieter gern vergeben, und noch etwas dahinter (2019) [Teil 2]"; val item = Item("series:1234567890", long, long, .123456f, true, true); val show = Show(long, 1_900_000_000, 1_900_000_000)
        Draht.encode(Home(resume = List(15) { item })); Draht.encode(Rows(List(12) { Row(long, List(Draht.ROW) { item }) }))
        Draht.encode(Episodes(item, List(80) { it }, episodes = List(Draht.EPISODES) { Episode("episode:1234567890", 1, long, long, true, .123456f, true) }))
        Draht.encode(Channels(List(80) { Group("1234", long) }, channels = List(Draht.CHANNELS) { Channel("live:$long", long, true, true, show, show) }))
        assertThrows(IllegalStateException::class.java) { Draht.encode(Film(plot = "x".repeat(Draht.LIMIT + 1))) }
    }

    @Test fun `Adressen gelten nur in dieser Form`() {
        val t = "0123456789abcdef".repeat(2); assertEquals(t to 17, Draht.partOf(Draht.address(t, 17)))
        for (bad in listOf("http://a/1", "draht://kurz/1", "draht://$t/", "draht://$t/-1", "draht://$t/1/../2", "draht://$t/1?a", "draht://${t.uppercase()}/1")) assertNull(bad, Draht.partOf(bad))
    }

    /** Eine Ausnahme mit einer Adresse im Text darf nie drüben ankommen. */
    @Test fun `Fehler verraten nichts`() {
        val secret = "http://anbieter.example/live/anna/geheim/1.ts"; val seen = mutableListOf<Throwable>(); val fake = FakeHost()
        for (e in listOf(IllegalStateException(secret), IllegalArgumentException(secret), SecurityException(secret), UnsupportedOperationException(secret), java.io.IOException(secret), NullPointerException(secret))) {
            fun no(): Nothing = throw e
            val broken = object : Host by fake { override fun home() = no(); override fun open(ticket: String, part: Int, position: Long, length: Long) = no(); override fun start(wish: Wish) = no(); override fun stop(ticket: String?, at: Long, duration: Long, finished: Boolean) = no() }
            val host = far(broken) { seen += it }
            for (call in listOf<() -> Unit>({ host.home() }, { host.open("a", 0, 0) }, { host.start(Wish("a")) }, { host.stop("a", 0, 0) })) {
                val got = assertThrows(RemoteException::class.java) { call() }
                assertFalse(generateSequence<Throwable>(got) { it.cause }.any { "anna" in it.toString() || "geheim" in it.toString() })
            }
        }
        assertEquals(24, seen.size)
    }

    /** Jede Tür, nicht nur die erste: Auch ein später dazugekommener Aufruf fällt hier auf. */
    @Test fun `Fremde kommen durch keinen Aufruf`() {
        val fake = FakeHost(); val wire = ICarHost.Stub.asInterface(Far(HostStub(fake, { throw SecurityException("Nicht für dich") }, { throw AssertionError(it) })))
        val doors = ICarHost::class.java.declaredMethods.filter { !java.lang.reflect.Modifier.isStatic(it.modifiers) }; assertEquals(13, doors.size)
        for (m in doors) {
            val args = m.parameterTypes.map { t -> when (t) { Int::class.java -> 1; Long::class.java -> 1L; Boolean::class.java -> true; String::class.java -> "{}"; else -> object : ICarCallback.Stub() { override fun ended(a: String, b: String) = Unit; override fun changed() = Unit } } }
            val e = assertThrows(m.name, java.lang.reflect.InvocationTargetException::class.java) { m.invoke(wire, *args.toTypedArray()) }; assertTrue(m.name, e.cause is SecurityException)
        }
        assertTrue(fake.calls.isEmpty())
    }

    @Test fun `eine Datei steht schon an der richtigen Stelle`() {
        val f = java.io.File.createTempFile("draht", null).apply { writeText("0123456789"); deleteOnExit() }
        val d = ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY); java.io.FileInputStream(d.fileDescriptor).channel.position(4)
        assertEquals("456789", Source(d, 6).stream().use { it.readBytes().decodeToString() })
    }
}
