package app.meinplayer.draht

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Was für jede Haupt-App gilt, die erfundene und die echte. So prüfen die Tests der Auto-App nicht gegen ein Wunschbild. */
abstract class HostRules {
    protected abstract val host: Host
    /** Ein Film, der sich starten lässt, und sein Inhalt. */
    protected abstract val film: String
    protected abstract val bytes: ByteArray
    /** Ein Sender mit fortlaufendem Strom. */
    protected abstract val channel: String

    /** Ruft wie die Auto-App. Wer dafür den Hauptfaden braucht, wechselt hier auf einen anderen und lässt ihn inzwischen laufen. */
    protected open fun <T> ask(what: Host.() -> T): T = host.what()
    protected val heard = java.util.concurrent.CopyOnWriteArrayList<Pair<String, No>>()
    private val ear = object : Ear { override fun ended(ticket: String, no: No) { heard += ticket to no }; override fun changed() = Unit }

    private fun begin(key: String, at: Long? = 0): Play { assertEquals(Hello.Fit.YES, ask { hello(Draht.PROTOCOL, ear) }.fit()); return ask { start(Wish(key, at = at)) }.also { assertNull(it.no) }.play!! }

    @Test fun `Film ab Anfang und mittendrin`() {
        val p = begin(film); assertFalse(p.live); assertEquals(Form.PLAIN, p.form); assertEquals(film, p.key); assertNotNull(Draht.partOf(Draht.address(p.ticket, p.part)))
        ask { open(p.ticket, p.part, 0).also { assertEquals(bytes.size.toLong(), it.length) }.stream().use { s -> assertTrue(bytes.contentEquals(s.readBytes())) } }
        val from = bytes.size / 2
        ask { open(p.ticket, p.part, from.toLong()).also { assertEquals((bytes.size - from).toLong(), it.length) }.stream().use { s -> assertTrue(bytes.copyOfRange(from, bytes.size).contentEquals(s.readBytes())) } }
    }

    @Test fun `Sender beginnen live und ohne Ende`() {
        val p = begin(channel); assertTrue(p.live); assertEquals(0, p.at); assertNull(p.after)
        ask { open(p.ticket, p.part, 0).also { assertEquals(-1L, it.length) }.stream().use { s -> assertTrue(s.read(ByteArray(188)) > 0) } }
        ask { stop(p.ticket, 0, 0) }
    }

    @Test fun `ein neuer Start beendet den alten`() {
        val old = begin(film); val new = begin(channel); assertNotEquals(old.ticket, new.ticket); gone(old)
        assertNull(ask { report(new.ticket, 0, 0, State.PLAYING) }.no)
    }

    @Test fun `nach dem Schluss gilt das Ticket nicht mehr`() { val p = begin(film); ask { stop(p.ticket, 0, 0) }; gone(p); ask { stop(p.ticket, 0, 0) } }

    @Test fun `Schluss ohne Ticket beendet, was läuft`() { val p = begin(film); ask { stop(null, 0, 0) }; gone(p) }

    @Test fun `wer es nochmals versucht, bekommt ein neues Stück zum selben Ticket`() {
        val p = begin(film); val q = ask { again(p.ticket, 10_000, Hitch.LOST) }.play!!
        assertEquals(p.ticket, q.ticket); assertNotEquals(p.part, q.part); assertEquals(10_000, q.at)
        assertEquals(Why.STOPPED, ask { open(p.ticket, p.part, 0) }.why); assertNull(ask { open(q.ticket, q.part, 0) }.also { it.data!!.close() }.why)
    }

    @Test fun `Unbekanntes und Unsinniges wird abgelehnt`() {
        ask { hello(Draht.PROTOCOL, ear) }
        for (key in listOf("movie:999999", "series:999999", "live:gibtsnicht", "", "movie:", "movie:55/../../etc", "http://example.com/a.ts")) assertNotNull(key, ask { start(Wish(key)) }.also { assertNull(it.play) }.no!!.why)
        assertEquals(Why.STOPPED, ask { open("0".repeat(32), 0, 0) }.why); assertEquals(Why.STOPPED, ask { report("", 0, 0, State.PLAYING) }.no!!.why); assertEquals(Why.STOPPED, ask { again("", 0, Hitch.LOST) }.no!!.why)
        val p = begin(film); assertEquals(Why.STOPPED, ask { open(p.ticket, p.part + 5_000, 0) }.why)
    }

    @Test fun `Listen passen durch den Draht und führen nirgends hin`() {
        ask { hello(Draht.PROTOCOL, ear) }
        val all = listOf(Draht.encode(ask { home() }), Draht.encode(ask { channels() }), Draht.encode(ask { movie(film.substringAfter(':').toInt()) }), Draht.encode(ask { start(Wish(film)) })) + Area.entries.map { a -> Draht.encode(ask { rows(a) }) }
        for (text in all) assertFalse(text, "://" in text)
        for (r in ask { rows(Area.MOVIES) }.rows) assertTrue(r.title, r.items.isNotEmpty() && r.items.size <= Draht.ROW)
        assertTrue(ask { channels() }.channels.size <= Draht.CHANNELS)
    }

    private fun gone(p: Play) {
        assertEquals(Why.STOPPED, ask { open(p.ticket, p.part, 0) }.why); assertEquals(Why.STOPPED, ask { report(p.ticket, 0, 0, State.PLAYING) }.no!!.why); assertEquals(Why.STOPPED, ask { again(p.ticket, 0, Hitch.LOST) }.no!!.why)
    }
}
