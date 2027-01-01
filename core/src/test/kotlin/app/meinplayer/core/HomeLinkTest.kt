package app.meinplayer.core

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.math.BigInteger
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

class HomeLinkTest {
    private val port = 18_898

    /** Ein Tippfehler in der Primzahl fiele sonst nie auf, wäre aber eine Lücke. */
    @Test fun groupIsSafe() {
        val f = Srp::class.java.getDeclaredField("N").apply { isAccessible = true }
        val n = f.get(null) as BigInteger
        assertEquals(2048, n.bitLength())
        assertTrue(n.isProbablePrime(80))
        val q = n.shiftRight(1)
        assertTrue(q.isProbablePrime(80))
        assertFalse("2 erzeugt die ganze Gruppe", BigInteger.valueOf(2).modPow(q, n) == BigInteger.ONE)
    }

    @Test fun codeGivesSameKey() {
        val c = Srp.Client("123456")
        val s = Srp.Server("123456", c.public)
        val answer = s.confirm(c.proof(s.salt, s.public)!!)!!
        assertTrue(c.confirms(answer))
        assertArrayEquals(c.key, s.key)
        val wrong = Srp.Client("123457")
        val s2 = Srp.Server("123456", wrong.public)
        assertNull(s2.confirm(wrong.proof(s2.salt, s2.public)!!))
        assertNull("Null als Schlüssel", Srp.Server("123456", ByteArray(256)).confirm(ByteArray(32)))
    }

    @Test fun findsPairsAndTalks() {
        val wrong = AtomicInteger()
        var code: String? = "424242"
        var key: ByteArray? = null
        val heard = LinkedBlockingQueue<String>()
        HomeLink.Server("a", { key }, { code }, { wrong.incrementAndGet() }, { line, _ -> line.read(); heard += String(line.read()!!); line.write("zurück".toByteArray()) }, { line, _ -> line.write("schluessel".toByteArray()) }, port).use { server ->
            val found = HomeLink.find(HomeLink.PAIRING, "b", port = port)
            assertEquals("Rundruf", setOf("a"), found.map { it.id }.toSet())
            assertEquals(server.port, found[0].port)
            assertTrue("sich selbst nicht", HomeLink.find(HomeLink.PAIRING, "a", 400, port = port).isEmpty())
            assertThrows(WrongCodeException::class.java) { HomeLink.pair("127.0.0.1", server.port, "000000") { } }
            assertEquals(1, wrong.get())
            assertEquals("schluessel", HomeLink.pair("127.0.0.1", server.port, "424242") { String(it.read()!!) })

            code = null
            assertTrue(HomeLink.find(HomeLink.PAIRING, "b", 400, port = port).isEmpty())
            key = HomeLink.newKey()
            val big = "x".repeat(300_000)
            var answer = ""
            HomeLink.call("127.0.0.1", server.port, key!!) { it.write("hallo".toByteArray()); it.write(big.toByteArray()); answer = String(it.read()!!) }
            assertEquals("zurück", answer)
            assertEquals(big, heard.poll(3, TimeUnit.SECONDS))
            // Fremder Schlüssel: kein Wort
            assertThrows(IOException::class.java) { HomeLink.call("127.0.0.1", server.port, HomeLink.newKey()) { l -> l.write("hallo".toByteArray()); l.read() ?: throw IOException("aufgelegt") } }
            assertNull(heard.poll(300, TimeUnit.MILLISECONDS))
        }
    }

    /** Ein Anruf weckt ein schlafendes Gerät nur kurz. Bis er zu Ende ist, muss es wach bleiben, auch wenn jemand Unsinn schickt oder mittendrin auflegt. */
    @Test fun staysAwakeForEveryCall() {
        val key = HomeLink.newKey(); val held = AtomicInteger(); val seen = LinkedBlockingQueue<Int>(); val all = AtomicInteger()
        HomeLink.Server("a", { key }, { null }, { }, { line, _ -> seen += held.get(); line.read() }, { _, _ -> }, port + 1, { all.incrementAndGet(); held.incrementAndGet(); AutoCloseable { held.decrementAndGet() } }).use { server ->
            HomeLink.call("127.0.0.1", server.port, key) { it.write("hallo".toByteArray()) }; assertEquals(1, seen.poll(3, TimeUnit.SECONDS))
            java.net.Socket("127.0.0.1", server.port).use { it.getOutputStream().write("Unsinn".toByteArray()) }
            val end = System.nanoTime() + 5_000_000_000; while (all.get() < 2 || held.get() > 0) { assertTrue("Bleibt ewig wach", System.nanoTime() < end); Thread.sleep(20) }
        }
    }
}
