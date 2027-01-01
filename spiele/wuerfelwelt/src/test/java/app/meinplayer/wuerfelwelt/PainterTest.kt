package app.meinplayer.wuerfelwelt

import app.meinplayer.spiel.Rect4
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.os.Looper
import app.meinplayer.spiel.Baker
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.random.Random

@RunWith(RobolectricTestRunner::class) @Config(sdk = [34]) @GraphicsMode(GraphicsMode.Mode.NATIVE)
class PainterTest {
    @After fun back() { Baker.direct = false }
    private val port = Port(1100, 800, 1f, Rect4(0f, 0f, 1100f, 800f), false)
    private fun pixels(b: Bitmap) = IntArray(b.width * b.height).also { b.getPixels(it, 0, b.width, 0, 0, b.width, b.height) }
    private fun shot(s: Stage, dark: Float = 0f, folk: Folk = Folk(Land.MEADOW, 0, 1, true), t: Float = 0f): Bitmap { val b = Bitmap.createBitmap(port.w, port.h, Bitmap.Config.ARGB_8888); s.draw(Canvas(b), folk, Scene().apply { this.dark = dark; this.t = t }); return b }
    private fun stage(w: Cubes, v: View) = Stage(Baker(), true).also { it.size(port); it.show(w, v) }
    private fun same(what: String, a: Bitmap, b: Bitmap) { val x = pixels(a); val y = pixels(b); var n = 0; var first = -1; var worst = 0; for (i in x.indices) if (x[i] != y[i]) { if (first < 0) first = i; n++; for (s in 0..16 step 8) worst = maxOf(worst, kotlin.math.abs((x[i] shr s and 255) - (y[i] shr s and 255))) }; assertEquals("$what: höchstens $worst, erste Stelle ${first % a.width},${first / a.width}", 0, n) }
    private fun random(dice: Random, w: Cubes): Edit { while (true) { val c = at(1 + dice.nextInt(14), 1 + dice.nextInt(14), 1 + dice.nextInt(9)); if (w.holds(c)) return Edit(c, Block.AIR, Block.ALL[3 + dice.nextInt(21)]); if (w.digs(c) && dice.nextInt(3) > 0) return Edit(c, w[c], Block.AIR) } }

    /** Der wichtigste Test: Nachgemaltes gleicht frisch Gemaltem auf den Bildpunkt genau, bei Tag und bei Nacht. */
    @Test fun repairsEqualFresh() { Baker.direct = true; val dice = Random(6); for (r in 0..3) { val v = View(r, if (r == 3) Zoom.FAR else Zoom.NEAR); var w = TOWN; val s = stage(w, v); repeat(300) { val e = random(dice, w); w = w.with(e); s.edit(w, e, false) }; val fresh = stage(w, v); same("Tag $r", shot(fresh), shot(s)); same("Nacht $r", shot(fresh, 1f), shot(s, 1f)) } }

    /** Wird gebaut, während im Hintergrund noch gemalt wird, geht nichts verloren. */
    @Test fun editsWhileBaking() { Baker.direct = false; val dice = Random(7); var w = TOWN; val v = View(1); val s = stage(w, v); var rounds = 0
        repeat(25) { val e = random(dice, w); w = w.with(e); s.edit(w, e, false); Thread.sleep(8); shadowOf(Looper.getMainLooper()).idle() }
        while ((!s.ready || rounds < 20) && rounds++ < 1500) { Thread.sleep(10); shadowOf(Looper.getMainLooper()).idle(); shot(s) }
        assertTrue(s.ready); Baker.direct = true; same("im Hintergrund", shot(stage(w, v)), shot(s)) }

    /** Fällt ein Würfel, liegt er danach dort, wo er hingehört. */
    @Test fun flightsLand() { Baker.direct = true; val dice = Random(9); var w = Land.MEADOW.fresh; val s = Stage(Baker(), false).also { it.size(port); it.show(w, View()) }; var t = 0f; repeat(120) { val e = random(dice, w); w = w.with(e); s.edit(w, e, true); t += dice.nextInt(6); shot(s, t = t) }; val end = t + 100; shot(s, t = end); same("gelandet", shot(Stage(Baker(), false).also { it.size(port); it.show(w, View()) }, t = end + 20), shot(s, t = end + 20)) }

    @Test fun noHoles() { val s = Sight(0, 60); val f = Faces(s); val a = ByteArray(CELLS); for (i in 0 until 512) a[i] = (if (i < 256) Block.BED else Block.SAND).ordinal.toByte(); val b = Bitmap.createBitmap(500, 300, Bitmap.Config.ARGB_8888); val c = Canvas(b); val ox = 250 - s.px(8, 8); val oy = 150 - s.py(8, 8, 2); c.translate(ox.toFloat(), oy.toFloat()); Painter(f).paint(c, Cubes(a), -ox, -oy, 500 - ox, 300 - oy)
        for (p in pixels(b)) assertEquals(255, Color.alpha(p)) }

    /** Wer hinter einer Wand steht, ist nicht zu sehen; wer davor steht, schon. */
    @Test fun wallHides() { Baker.direct = true; var w = Land.MEADOW.fresh; for (x in 5..11) for (z in 3..5) w = w.with(Edit(at(x, 10, z), Block.AIR, Block.STONE)); for (dark in 0..1) { val v = View(); val none = shot(stage(w, v), dark.toFloat())
        fun with(cell: Int): Bitmap { val f = Folk(Land.MEADOW, 1, 1, true); f.put(0, cell); return shot(stage(w, v), dark.toFloat(), f) }
        same("dahinter", none, with(at(8, 9, 3))); val x = pixels(none); val y = pixels(with(at(8, 11, 3))); assertTrue(x.indices.count { x[it] != y[it] } > 500) } }

    /** Halb so fein gemalt, aber nach dem letzten Würfel ist auch das Leuchten wieder weg. */
    @Test fun lampsGoOut() { Baker.direct = true; val m = Land.MEADOW.fresh; val s = Stage(Baker(), true).also { it.size(port); it.show(m, View()) }; fun glow(b: Cubes) = shot(stage(b, View()), 1f)
        val c = at(8, 9, 3); val before = s.memory; val on = m.with(Edit(c, Block.AIR, Block.LAMP)); s.edit(on, Edit(c, Block.AIR, Block.LAMP), false); same("an", glow(on), shot(s, 1f)); val lit = s.memory; assertTrue(lit > before)
        s.edit(m, Edit(c, Block.LAMP, Block.AIR), false); same("aus", glow(m), shot(s, 1f)); assertTrue("${s.memory} $lit", s.memory < lit) }

    /** Ein Kind darf die ganze Insel mit Laternen zudecken. */
    @Test fun lanternsEverywhere() { Baker.direct = true; var w = Land.MEADOW.fresh; for (y in 0..15) for (x in 0..15) { val z = w.top(x, y); if (z < SIDE) w = w.with(Edit(at(x, y, z), Block.AIR, listOf(Block.LAMP, Block.GLASS, Block.SPARK)[(x + y) % 3])) }
        for (p in listOf(Port(1280, 800, 1.33f, Rect4(96f, 14f, 768f, 480f), false), Port(1920, 1080, 2f, Rect4(106f, 26f, 750f, 400f), true), Port(2400, 1080, 3f, Rect4(80f, 8f, 640f, 270f), false), Port(1080, 2400, 3f, Rect4(8f, 78f, 344f, 560f), false), Port(2208, 1840, 2.625f, Rect4(80f, 8f, 680f, 560f), false))) { val s = Stage(Baker(), false); s.size(p); val folk = Folk(Land.MEADOW, 12, 1, false); var most = 0
            for (r in 0..3) for (z in Zoom.entries) { for (i in 0..6) { s.show(w, View(r, z, 2f + i * 1.8f, 13f - i * 1.8f)); s.draw(Canvas(Bitmap.createBitmap(16, 16, Bitmap.Config.ARGB_8888)), folk, Scene().apply { dark = 1f; t = i.toFloat() }); most = maxOf(most, s.memory) } }
            println("Laternen überall ${p.w} x ${p.h}: ${most / 1024 / 1024} MB"); assertTrue("${p.w} $most", most < Budget.MOST)
            s.sleep(); println("schläft: ${s.memory / 1024 / 1024} MB"); assertTrue("${s.memory}", s.memory < 11 * 1024 * 1024) } }

    /** Nochmals gedreht, bevor alles gemalt war: Das alte Bild bleibt stehen, statt dass die Insel im Meer verschwindet. Dasselbe beim Zurückkommen aus der Werkstatt. */
    @Test fun neverABareSea() { Baker.direct = false; val s = Stage(Baker(), false); s.size(port); val none = Folk(Land.MEADOW, 0, 1, true)
        fun bake() { var n = 0; while (!s.ready && n++ < 1500) { Thread.sleep(5); shadowOf(Looper.getMainLooper()).idle(); s.show(TOWN, view) } }
        fun green(): Int { val b = Bitmap.createBitmap(port.w, port.h, Bitmap.Config.ARGB_8888); s.draw(Canvas(b), none, Scene()); return pixels(b).count { Color.green(it) > Color.blue(it) + 30 } }
        s.show(TOWN, view); bake(); val full = green(); assertTrue("$full", full > 50_000); view = View(1); s.show(TOWN, view); assertFalse(s.ready); assertTrue(green() > full / 2); view = View(2); s.show(TOWN, view); assertFalse(s.ready); assertTrue("Auch beim zweiten Tipp", green() > full / 2)
        bake(); s.sleep(); assertFalse(s.ready); s.show(TOWN, view); assertTrue("Zurück aus der Werkstatt", green() > full / 3); bake(); s.sleep(); s.show(Land.BAY.fresh, view); assertTrue("Eine andere Insel zeigt nicht zuerst die alte", s.ready || green() == 0); s.close() }
    private var view = View()

    /** Spiel und Bühne zusammen, wie auf der Seite. Gemalt wird im Hintergrund, und fertig wird es erst, wenn der Test es abholt. */
    private inner class Table(calm: Boolean, tv: Boolean = false) {
        val p = Play(FakeShelf(State(lead = Lead.DONE, view = View(0, Zoom.NEAR, 8f, 8f))), FakeEars(), calm, tv = tv).also { it.screen(Layout(960f, 600f, tv), 1f) }; val s = Stage(Baker(), calm); private val b = Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888)
        init { p.shown = { !s.stale(p.look) }; wait(20); p.press(Id(Btn.START)); wait(20); bake() }
        fun frame() { p.step(); val e = p.scene(0f); s.size(p.port); while (p.changes.isNotEmpty()) p.changes.removeFirst().let { s.edit(it.world, it.edit, it.fly) }; s.show(p.world, p.look); s.draw(Canvas(b), p.folk, e) }
        fun wait(n: Int) = repeat(n) { frame() }
        fun bake() { frame(); var n = 0; while (!s.ready && n++ < 2000) { Thread.sleep(5); shadowOf(Looper.getMainLooper()).idle(); s.show(p.world, p.look); s.draw(Canvas(b), p.folk, p.scene(0f)) }; assertTrue(s.ready); wait(2) }
        /** Eine Stelle, an der ein Tipp auf der Wiese baut. */
        fun spot() = (120..460 step 5).flatMap { y -> (200..760 step 5).map { x -> x.toFloat() to y.toFloat() } }.first { (x, y) -> p.port.hit(p.world, p.view, x, y).let { it != MISS && it.face == Face.TOP && !it.rim && it.cell.cz == 2 && p.world[it.cell] == Block.EARTH } }
        fun touch(x: Float, y: Float) { p.down(x, y); wait(6); p.lift(); wait(2) }
        fun close() = s.close()
    }
    /** Gleich nach dem Drehen steht noch das alte Bild da: Ein Tipp dorthin baute an einer ganz anderen Stelle. Also geschieht nichts, bis zu sehen ist, wohin. */
    @Test fun aTapRightAfterTurningHitsWhatIsSeen() { for (calm in listOf(false, true)) with(Table(calm)) { val w = p.world
        for (n in 1..4) { p.tap(Id(Btn.TURN)); for (i in 0..3) { frame(); assertFalse(s.ready); val (x, y) = spot(); touch(x, y); assertEquals("ruhig $calm, $n-mal gedreht", w, p.world) }; bake() }
        val (x, y) = spot(); val c = p.port.hit(p.world, p.view, x, y).cell; touch(x, y); assertNotEquals("Danach baut derselbe Tipp", Block.AIR, p.world[c + 256]); close() } }
    @Test fun aTapRightAfterZoomingHitsWhatIsSeen() { for (calm in listOf(false, true)) with(Table(calm)) { val w = p.world; p.tap(Id(Btn.ZOOM)); wait(2); assertFalse(s.ready); touch(480f, 300f); assertEquals("In der Ferne wartet er auch", Zoom.FAR, p.view.zoom); bake(); touch(480f, 300f); assertEquals(Zoom.NEAR, p.view.zoom); assertFalse(s.ready); val (x, y) = spot(); touch(x, y); assertEquals(w, p.world); bake(); val (a, b) = spot(); touch(a, b); assertNotEquals(w, p.world); close() } }
    @Test fun theRemoteWaitsForThePictureToo() { for (calm in listOf(false, true)) with(Table(calm, true)) { val w = p.world; p.press(Id(Btn.TURN)); p.backFromRadio(); wait(3); assertFalse(s.ready); assertEquals(Btn.CELL, p.focus.key); p.key(app.meinplayer.spiel.Key.OK); wait(3); assertEquals(w, p.world); val c = p.cursor; p.key(app.meinplayer.spiel.Key.RIGHT); assertNotEquals("Der Rahmen wandert trotzdem", c, p.cursor); bake(); p.key(app.meinplayer.spiel.Key.OK); wait(3); assertNotEquals(w, p.world); close() } }
    /** Beim Verschieben fehlen nur Kacheln am Rand: Da wird weitergebaut. Und kommt gar kein Bild, ist nach drei Sekunden trotzdem Schluss mit Warten. */
    @Test fun nobodyIsLockedOut() { with(Table(false)) { val w = p.world; p.pan(-420f, -160f); wait(1); assertFalse("Es fehlen Kacheln", s.ready); val (x, y) = spot(); touch(x, y); assertNotEquals(w, p.world); close() }
        with(Table(false)) { val w = p.world; p.tap(Id(Btn.TURN)); wait(150); spot().let { (x, y) -> touch(x, y) }; assertEquals(w, p.world); wait(40); assertFalse(s.ready); spot().let { (x, y) -> touch(x, y) }; assertNotEquals(w, p.world); close() } }

    /** Mehrere Würfel auf einmal: In jedem Bild landet nur einer. */
    @Test fun landingOneByOne() { Baker.direct = true; val m = Land.MEADOW.fresh; var w = m; val s = Stage(Baker(), false).also { it.size(port); it.show(m, View()) }; shot(s, t = 0f); for (x in 6..10) { val e = Edit(at(x, 10, 3), Block.AIR, Block.RED); w = w.with(e); s.edit(w, e, true) }; shot(s, t = 11f); assertEquals(1, s.landed); shot(s, t = 12f); assertEquals(2, s.landed); for (t in 13..16) shot(s, t = t.toFloat()); assertEquals(5, s.landed) }

    /** Auf dem Vorbild ist zu sehen, was in der jetzigen Schicht liegt, auch in der Mitte. */
    @Test fun theModelShowsTheTreasure() { val p = plan("burg")!!; val m = Model(); fun lilac(b: Bitmap) = pixels(b).count { Color.alpha(it) > 200 && Color.blue(it) > Color.green(it) + 60 && Color.red(it) > Color.green(it) + 20 }
        for (r in 0..3) { assertTrue(lilac(m.plan(p.cells, r, 200, 200, 2)) > 60); assertTrue("Auch in der fertigen Burg", lilac(m.plan(p.cells, r, 300, 300)) > 60); assertEquals(0, lilac(m.plan(p.cells, r, 200, 200, 0))) }
        // Je Schicht: Jeder Platz ist wenigstens von oben ganz zu sehen, wenn darüber nichts mehr steht.
        for (q in PLANS) for (i in q.steps.indices) { val a = ByteArray(CELLS); for (l in q.steps.take(i + 1)) for (e in l) a[e and 4095] = (e shr 12 and 255).toByte(); val w = Cubes(a); for (e in q.steps[i]) assertTrue("${q.id} $i", w.veiled(Sight(0, 40), e and 4095) < 3) } }

    @Test fun memory() { Baker.direct = true; for (p in listOf(Port(1280, 800, 1.33f, Rect4(96f, 14f, 768f, 480f), false), Port(2400, 1080, 3f, Rect4(80f, 8f, 640f, 270f), false), Port(2208, 1840, 2.625f, Rect4(80f, 8f, 680f, 560f), false))) { val s = Stage(Baker(), false); s.size(p); val folk = Folk(Land.MEADOW, 12, 1, false); var most = 0
        for (r in 0..3) for (z in Zoom.entries) { s.show(TOWN, View(r, z)); repeat(4) { s.draw(Canvas(Bitmap.createBitmap(16, 16, Bitmap.Config.ARGB_8888)), folk, Scene().apply { dark = 1f; t = it.toFloat() }) }; for (i in 0..6) s.show(TOWN, View(r, z, 2f + i * 1.8f, 13f - i * 1.8f)); most = maxOf(most, s.memory) }
        println("Speicher ${p.w} x ${p.h}: ${most / 1024 / 1024} MB, Mass ${p.scale}"); assertTrue("$most", most < Budget.MOST) } }
}
