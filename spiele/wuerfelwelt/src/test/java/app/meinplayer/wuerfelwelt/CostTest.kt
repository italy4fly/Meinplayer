package app.meinplayer.wuerfelwelt

import app.meinplayer.spiel.Rect4
import android.graphics.Bitmap
import android.graphics.Canvas
import app.meinplayer.spiel.Baker
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Misst auf diesem Rechner, was Backen, Bauen und ein Bild kosten. Geprüft wird nur der Müll je Bild: Die Zeiten sagen nichts über ein echtes Tablet, sie zeigen aber, wenn etwas plötzlich viel teurer wird. */
@RunWith(RobolectricTestRunner::class) @Config(sdk = [34]) @GraphicsMode(GraphicsMode.Mode.NATIVE)
class CostTest {
    @Before fun sync() { Baker.direct = true }
    @After fun back() { Baker.direct = false }
    private fun ms(what: String, n: Int = 1, body: () -> Unit): Double { val t = System.nanoTime(); repeat(n) { body() }; val m = (System.nanoTime() - t) / 1e6 / n; println("Kosten $what: %.2f ms".format(m)); return m }
    /** Der Übersetzer kennt hier nur Android, darum über Umwege: wie viel dieser Faden bisher angelegt hat. */
    private val bean = Class.forName("java.lang.management.ManagementFactory").getMethod("getThreadMXBean").invoke(null)!!
    private val count = Class.forName("com.sun.management.ThreadMXBean").getMethod("getThreadAllocatedBytes", Long::class.javaPrimitiveType)
    private fun allocated() = count.invoke(bean, Thread.currentThread().run { @Suppress("DEPRECATION") id }) as Long
    /** Beim Drehen malt der Hauptfaden selbst keine einzige Kachel, und je Bild landet höchstens ein Würfel. */
    @Test fun turningPaintsNothingOnTheMainThread() { Baker.direct = false; val p = Port(1280, 800, 1.33f, Rect4(96f, 14f, 768f, 480f), false); val baker = Baker(); val s = Stage(baker, false); s.size(p); val c = Canvas(Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888)); val folk = Folk(Land.MEADOW, 3, 3, false); val scene = Scene(); val main = org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper())
        fun frame(v: View, w: Cubes = TOWN) { scene.t++; s.show(w, v); s.draw(c, folk, scene) }
        fun ready(v: View) { var n = 0; while (!s.ready && n++ < 2000) { Thread.sleep(5); main.idle(); frame(v) }; assertTrue(s.ready) }
        frame(View()); ready(View()); repeat(20) { frame(View()) }
        for (r in 1..4) for (z in Zoom.entries) { val v = View(r and 3, z); s.show(TOWN, v); val empty = s.painted; assertTrue(!s.ready); ms("drehen auf dem Hauptfaden", 10) { frame(v) }; org.junit.Assert.assertEquals("Solange nichts aus dem Hintergrund kommt, entsteht auch keine Kachel", empty, s.painted); assertTrue(!s.ready); ready(v); assertTrue(s.painted > empty); repeat(20) { frame(v) } }
        var w = TOWN; for (x in 0 until 12) { val k = at(2 + x, 13, 12); val e = Edit(k, Block.AIR, Block.RED); w = w.with(e); s.edit(w, e, true) }; val before = s.landed; repeat(40) { val n = s.landed; s.draw(c, folk, scene.apply { t++ }); assertTrue(s.landed - n <= 1) }; org.junit.Assert.assertEquals(12, s.landed - before); s.close(); baker.close() }
    @Test fun costs() {
        for ((name, p) in listOf("Tablet" to Port(1280, 800, 1.33f, Rect4(96f, 14f, 768f, 480f), false), "Handy" to Port(2400, 1080, 3f, Rect4(80f, 8f, 640f, 270f), false), "Fernseher" to Port(1920, 1080, 2f, Rect4(106f, 26f, 750f, 400f), true))) {
            val s = Stage(Baker(), false); s.size(p); val whole = Canvas(Bitmap.createBitmap(p.w, p.h, Bitmap.Config.ARGB_8888))
            // Ein winziges Blatt: So zählt nur, was das Spiel rechnet, nicht was der Prozessor hier statt einer Grafikkarte malt.
            val c = Canvas(Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888))
            ms("$name erstes Bild samt Flächen") { s.show(TOWN, View()) }; for (r in 1..3) ms("$name drehen") { s.show(TOWN, View(r)) }; s.show(TOWN, View()); ms("$name ganze Insel") { s.show(TOWN, View(0, Zoom.FAR)) }; s.show(TOWN, View())
            var w = TOWN; var i = 0; ms("$name ein Würfel", 200) { val k = at(6 + i % 5, 9 + i / 5 % 4, 7); val e = Edit(k, w[k], if (w[k] == Block.AIR) Block.LAMP else Block.AIR); w = w.with(e); s.edit(w, e, false); i++ }
            val folk = Folk(Land.MEADOW, 12, 3, false); val scene = Scene().apply { dark = 1f; ghost = at(8, 9, 5); hand = Block.RED }; for (l in 0 until 24) { val k = at(3 + l % 8, 7 + l / 8, 3); if (w[k] == Block.AIR) { val e = Edit(k, Block.AIR, Block.LAMP); w = w.with(e); s.edit(w, e, false) } }
            repeat(200) { folk.step(w, false); scene.t++; s.draw(c, folk, scene) }
            // Dieselbe Fahrt noch einmal: Alle Kacheln liegen bereit, gemessen wird nur das Hinstellen.
            val views = Array(60) { View(0, Zoom.NEAR, 7.5f + it * .01f, 8f) }; var n = 0; 
            fun frame(c: Canvas) { folk.step(w, false); scene.t++; s.show(w, views[n++ % 60]); s.draw(c, folk, scene) }; repeat(300) { frame(c) }; val before = allocated(); ms("$name ein Bild, nur das Rechnen", 300) { frame(c) }; val waste = (allocated() - before) / 300
            ms("$name ein ganzes Nachtbild ohne Grafikkarte", 4) { frame(whole) }
            println("Kosten $name Müll je Bild: $waste Bytes, Speicher ${s.memory / 1024 / 1024} MB"); assertTrue("$name $waste", waste < 6000)
        }
        val m = Model(); ms("alle 14 Plankarten 320 x 300") { for (p in PLANS) m.plan(p.cells, 0, 320, 300, ground = p.ground) }; ms("Inselkarte 320 x 240") { m.isle(TOWN, 320, 240) }; ms("21 Regalbilder 100 x 100") { for (b in Block.ALL) if (b.mine) m.cube(b, 100) }
    }
}
