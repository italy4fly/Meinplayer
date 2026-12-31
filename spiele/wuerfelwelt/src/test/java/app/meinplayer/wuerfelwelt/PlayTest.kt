package app.meinplayer.wuerfelwelt

import app.meinplayer.spiel.Allowance
import app.meinplayer.spiel.Key
import app.meinplayer.spiel.RadioCorner
import app.meinplayer.spiel.Spot
import app.meinplayer.spiel.Time
import org.junit.Assert.*
import org.junit.Test
import kotlin.random.Random

class PlayTest {
    private fun begin(tv: Boolean = false) = Child(tv = tv).apply { p.greet(); wait(30); press(Btn.START); wait(30) }
    private fun town(tv: Boolean = false) = Child(FakeShelf(FULL), tv).apply { wait(30); press(Btn.START); wait(30) }
    private fun fresh(lead: Lead = Lead.DONE, tv: Boolean = false) = Child(FakeShelf(State(lead = lead, view = View(0, Zoom.NEAR, 8f, 8f))), tv).apply { wait(30); press(Btn.START); wait(30) }

    private fun beginning(c: Child) = with(c) {
        assertEquals("Hallo. Schön, dass du da bist.", ears.said[0]); assertEquals(Lead.STAIR, p.s.lead); assertEquals(3, wants().size); assertEquals(Block.RED, p.hand)
        while (p.s.lead == Lead.STAIR) if (tv) key(Key.OK) else touch(p.scene(0f).next)
        assertTrue("Juhu, der Wolli ist unten." in ears.said); wait(260); assertTrue(p.spark); assertEquals(MumpelAct.POINT, p.folk.act)
        val treasure = Land.MEADOW.treasure[0]; assertFalse(p.knows(Block.SPARK))
        if (tv) { assertNull("Die Schaufel liegt schon bereit", p.hand); assertEquals(treasure, p.cursor); key(Key.OK) } else { assertEquals(Id(Btn.SHOVEL), p.hint); tap(Btn.SHOVEL); assertEquals(treasure, p.pointing); touch(treasure) }
        assertEquals(Block.AIR, p.world[treasure]); assertEquals(5, p.s.stock[Block.SPARK]); assertTrue("Ein Funkelstein! Der gehört jetzt dir." in ears.said); assertEquals(Lead.FREE, p.s.lead)
        var steps = 0; wait(60 * 121); while (p.s.lead == Lead.FREE && steps++ < 100) wait(); assertEquals(Lead.DONE, p.s.lead); assertEquals(Id(Btn.PLANS), p.hint); assertTrue("Mumpel hat auch Baupläne. Wenn du magst, schau hinein." in ears.said)
    }
    @Test fun theBeginningByTouch() = beginning(begin())
    @Test fun theBeginningByRemote() { val c = begin(true); assertTrue(c.p.keys); beginning(c); assertTrue("Mit der Zurück-Taste kommst du zum Regal." in c.ears.said) }

    /** Alle vierzehn Pläne hintereinander, vom ersten Start an, wie es wirklich geschieht. */
    private fun everything(c: Child) = with(c) {
        beginning(this)
        for (q in PLANS) { if (p.world.site(q, p.isle.land, p.view.rot, MID) == null) { press(Btn.MOON); press(Btn.ISLES); press(Btn.NEW); press(Btn.LAND, 0) }; plan(q.id); assertTrue(q.id in p.s.done); assertNull(p.isle.site); assertTrue(ears.said.last { it.endsWith("Ein Wolli zieht ein.") }.startsWith(q.done)); wait(40) }
        assertEquals(14, p.s.done.size); assertEquals(p.s.isles, read(write(shelf.state!!))!!.isles); println("${if (tv) "Tasten: $keysUsed Drücker" else "Finger: $pans mal geschoben"}, ${p.s.isles.size} Inseln, ${p.s.stock.size} Materialien")
    }
    @Test fun everythingByTouch() = everything(begin())
    @Test fun everythingByRemote() = everything(begin(true))
    @Test fun everythingOnAPhone() { for ((w, h) in listOf(800f to 360f, 390f to 844f)) { val c = Child(w = w, h = h); c.p.greet(); c.wait(30); c.tap(Btn.START); c.wait(30); everything(c) } }

    /** Neben dem Radio ist alles genauso zu erreichen. */
    @Test fun everythingBesideTheRadio() { for ((w, h, tv) in listOf(Triple(800f, 360f, false), Triple(740f, 360f, false), Triple(390f, 844f, false), Triple(960f, 600f, false), Triple(960f, 540f, true))) { val c = Child(tv = tv, w = w, h = h, radio = RadioCorner(tv, true)); c.p.greet(); c.wait(30); c.press(Btn.START); c.wait(30); everything(c) } }
    /** Beim Bauen führen die Pfeile nie zum Radio. Vom Regal aus geht es nach unten hin, und Zurück führt wieder zu den Würfeln. */
    @Test fun theWayToTheRadio() = with(Child(FakeShelf(FULL), true, h = 540f, radio = RadioCorner(true, true))) {
        wait(30); assertTrue(p.edge(Key.DOWN)); key(Key.OK); wait(30); assertTrue(p.quiet && p.slim); val w = p.world
        repeat(20) { key(Key.DOWN); assertFalse(p.edge(Key.DOWN)) }; back(); assertTrue(p.focus.shelved); assertTrue(p.edge(Key.DOWN)); assertFalse(p.edge(Key.UP)); assertFalse(p.edge(Key.LEFT))
        p.backFromRadio(); assertEquals(Btn.CELL, p.focus.key); assertFalse(p.menu); assertEquals(w, p.world)
        back(); key(Key.UP); assertEquals(Id(Btn.TURN), p.focus); assertFalse("Darunter kommt zuerst die Lupe", p.edge(Key.DOWN)); key(Key.DOWN); assertEquals(Id(Btn.ZOOM), p.focus); assertTrue("Gleich darunter steht das Radio", p.edge(Key.DOWN))
        key(Key.UP); key(Key.RIGHT); key(Key.DOWN); assertFalse("Rechts geht es ins Regal", p.focus.key == Btn.SHOP && p.edge(Key.DOWN))
        repeat(3) { if (!p.menu) back() }; assertTrue(p.menu); assertTrue(p.quiet && p.edge(Key.DOWN)); p.backFromRadio(); assertFalse("Aus dem Menü führt Zurück hinaus", p.menu)
    }

    @Test fun towers() = with(fresh()) {
        val ground = at(8, 9, 2); assertEquals(Block.EARTH, p.world[ground]); val (x, y) = point(ground, Face.TOP); repeat(4) { p.down(x, y); wait(6); p.lift(); wait(2) }
        assertEquals("Schnelles Tippen an derselben Stelle baut in die Höhe", 7, p.world.top(8, 9)); wait(60); repeat(4) { tap(Btn.UNDO) }; assertEquals(Land.MEADOW.fresh, p.world); assertFalse(p.undoable); assertEquals(10, p.s.stock[Block.EARTH])
    }
    @Test fun besideAndAbove() = with(fresh()) {
        val c = at(8, 9, 3); top(c - 256); assertNotEquals(Block.AIR, p.world[c]); wait(40)
        val (x, y) = point(c, Face.FRONT); touch(x, y); assertNotEquals("Auf die Vorderseite getippt, kommt er davor", Block.AIR, p.world[at(8, 10, 3)]); wait(40)
        val (a, b) = point(c, Face.RIGHT); touch(a, b); assertNotEquals(Block.AIR, p.world[at(9, 9, 3)])
    }
    @Test fun nothingWithoutLettingGo() = with(fresh()) {
        val w = p.world; val (x, y) = point(at(8, 9, 2), Face.TOP); p.down(x, y); wait(10); assertEquals(at(8, 9, 3), p.scene(0f).ghost); p.cancel(); assertEquals(-1, p.scene(0f).ghost); p.lift(); assertEquals(w, p.world)
        p.down(x, y); wait(5); p.back(); p.lift(); assertEquals("Das Menü ist offen", w, p.world); assertTrue(p.menu)
    }
    /** Ein Finger, der beim Loslassen noch etwas verrutscht, baut dort, wohin er vorher zeigte. */
    @Test fun aSlippingFinger() = with(fresh()) { val (x, y) = point(at(8, 9, 2), Face.TOP); val u = p.port.cube(p.view); p.down(x, y); wait(20); p.move(x + u * .9f, y); wait(2); p.lift(); assertNotEquals(Block.AIR, p.world[at(8, 9, 3)]) }
    /** Weit über das Land gezogen: Das Bild rückt mit, und nichts wird gebaut oder gegraben. */
    @Test fun aLongPullOverLandMovesTheView() { for (dig in listOf(false, true)) with(fresh()) { if (dig) tap(Btn.SHOVEL); val w = p.world; val v = p.view; val (x, y) = point(at(8, 9, 2), Face.TOP); val u = p.port.cube(v); p.down(x, y); for (i in 1..12) { p.move(x + u * .25f * i, y); wait(1) }; assertEquals(-1, p.scene(0f).ghost); p.lift(); assertEquals(w, p.world); assertNotEquals(v, p.view)
        val s = p.view; val (a, b) = point(at(8, 9, 2), Face.TOP); p.down(a, b); wait(9); p.move(a + u, b); wait(9); p.lift(); assertEquals("Ein kleiner Ruck zielt nur", s, p.view); assertNotEquals(w, p.world) } }
    @Test fun theSeaMovesTheView() = with(fresh()) { val v = p.view; var hit: Pair<Float, Float>? = null; for (y in 100..480 step 10) for (x in 100..850 step 10) if (hit == null && open(x.toFloat(), y.toFloat()) && p.port.hit(p.world, v, x.toFloat(), y.toFloat()).let { it == MISS || p.world[it.cell] == Block.SEA }) hit = x.toFloat() to y.toFloat()
        val (x, y) = hit ?: run { p.pan(-400f, 0f); 700f to 300f }; val w = p.world; val before = p.view; p.down(x, y); for (i in 1..20) p.move(x + i * 5, y); wait(20); p.lift(); assertNotEquals(before, p.view); assertEquals(w, p.world) }
    @Test fun farAndNear() = with(fresh()) { p.pinch(false); assertEquals(Zoom.FAR, p.view.zoom); val w = p.world; val x = p.port.screenX(p.view, at(11, 11, 2)); val y = p.port.screenY(p.view, at(11, 11, 2)); touch(x, y); assertEquals(Zoom.NEAR, p.view.zoom); assertEquals("In der Ferne wird nicht gebaut", w, p.world); tap(Btn.ZOOM); assertEquals(Zoom.FAR, p.view.zoom); tap(Btn.TURN); assertEquals(1, p.view.rot) }
    @Test fun bottomSeaAndSky() = with(fresh()) {
        tap(Btn.SHOVEL); val c = at(8, 9, 2); touch(c); touch(c - 256); val n = ears.said.size; wait(30); val deep = (0..2).first { p.world[at(8, 9, it)] != Block.AIR && p.world.top(8, 9) == it + 1 }; if (p.world[at(8, 9, deep)] == Block.BED) { point(at(8, 9, deep), Face.TOP).let { (x, y) -> touch(x, y) }; assertTrue("Hier ist der Boden zu Ende." in ears.said.drop(n - 1)) }
        assertTrue(p.s.stock[Block.EARTH]!! > 10); assertEquals(Block.BED, p.world[at(8, 9, 0)])
    }
    @Test fun theSkyIsTheLimit() = with(fresh(tv = true)) { val c = p.cursor; repeat(20) { key(Key.OK) }; assertEquals(16, p.world.top(c.cx, c.cy)); assertTrue("Höher geht es nicht. Bis hier reicht der Himmel." in ears.said); assertTrue(p.s.stock.values.all { it > 0 }) }

    @Test fun stockNeverRunsOut() = with(fresh(tv = true)) {
        val b = p.hand!!; repeat(9) { key(Key.OK) }; assertEquals(1, p.s.stock[b]); key(Key.OK); assertEquals(LOAD, p.s.stock[b]); assertTrue("Mumpel bringt Nachschub." in ears.said)
        val c = p.cursor; press(Btn.UNDO); assertEquals(LOAD + 1, p.s.stock[b]); assertTrue(c >= 0)
    }
    @Test fun undoAfterARestart() = with(fresh()) { val w = p.world; top(at(8, 9, 2)); wait(40); top(at(9, 11, 2)); restart(); assertNotEquals(w, p.world); tap(Btn.UNDO); tap(Btn.UNDO); assertEquals(w, p.world) }

    /** Mitten im Plan, mitten im Rechenblatt und mitten in der Werkstatt beendet: Es geht dort weiter. */
    @Test fun killedAtAnyMoment() { for (tv in listOf(false, true)) with(fresh(tv = tv)) { val dice = Random(4); for (id in listOf("haus", "brunnen", "leuchtturm")) plan(id) { n -> if (n > 1 && dice.nextInt(4) == 0) { val s = p.s.copy(); val plan = p.plan; restart(); assertEquals(plan, p.plan); assertEquals(s.isles.map { it.world }, p.s.isles.map { it.world }) } }; assertEquals(3, p.s.done.size) } }
    @Test fun leaveAndComeBack() { for (tv in listOf(false, true)) with(fresh(tv = tv)) {
        press(Btn.PLANS); press(Btn.CARD, 1); wait(INTRO + 20); if (tv) key(Key.OK) else touch(p.scene(0f).next); if (p.sheet != null) press(Btn.MUMPEL); val w = p.world; press(Btn.LEAVE); assertNull(p.plan); assertNotNull(p.isle.site); assertEquals("Der Plan wartet auf dich.", ears.said.last()); assertEquals(0, wants().size)
        restart(); assertNull("Auch nach dem Neustart wartet er", p.plan); press(Btn.PLANS); if (tv) assertEquals(Id(Btn.CARD, 1), p.focus); press(Btn.CARD, 1); assertEquals("Hier bauen wir weiter.", ears.said.last()); assertEquals(w, p.world); assertNotNull(p.plan) } }

    private fun first(hand: Block?, tv: Boolean = false, w: Float = 960f, h: Float = 600f) = Child(FakeShelf(State(lead = Lead.DONE, hand = hand, view = View(0, Zoom.NEAR, 8f, 8f))), tv, w, h).apply { wait(30); press(Btn.START); wait(30) }
    /** Der allererste Plan mit der Schaufel in der Hand, und das Material kennt noch niemand: Ein Tipp auf den leuchtenden Platz gräbt keine Löcher, er führt in die Werkstatt. */
    @Test fun aPlaceIsNeverAHole() { for (tv in listOf(false, true)) for (id in PLANS.map { it.id }) with(first(null, tv)) {
        val tip = if (tv) "Drück auf die runde Taste in der Mitte." else "Tipp auf die leuchtenden Plätze."; press(Btn.PLANS); while (Id(Btn.CARD, PLANS.indexOfFirst { it.id == id }) !in p.layout.boxes(p)) press(Btn.NEXT); press(Btn.CARD, PLANS.indexOfFirst { it.id == id }); wait(INTRO + 60); val w = p.world; val strange = p.mats.any { !p.knows(it) }
        if (!strange) { assertTrue("$id $tv", tip in ears.said); assertNotNull(p.hand); return@with }
        assertFalse("$id: zuerst in die Werkstatt", tip in ears.said); val e = wants().first { !p.knows(blockOf(it)) }; if (tv && p.hand != null) press(Btn.MAT, p.mats.indexOfFirst { !p.knows(it) }) else if (tv) { key(Key.UP); if (p.focus.key != Btn.CELL) back(); assertEquals(Btn.CELL, p.focus.key); key(Key.OK) } else touch(cellOf(e))
        assertEquals(id, Page.SHOP, p.page); assertEquals(w, p.world); discover(); assertEquals(Page.WORLD, p.page); wait(60); if (p.mats.all { p.knows(it) }) assertTrue("$id: und danach der Hinweis", tip in ears.said) } }
    /** Wer im Plan absichtlich zur Schaufel greift, gräbt weiter überall, nur nicht unter einem leuchtenden Platz. */
    @Test fun theShovelInAPlan() = with(first(Block.STONE)) { tap(Btn.PLANS); tap(Btn.CARD, 1); wait(INTRO + 20); tap(Btn.SHOVEL); val c = cellOf(wants().first { it and Scene.DONE == 0 }); touch(c); assertEquals("Hier will das Kind bauen", Block.STONE, p.world[c]); assertNotEquals(Block.AIR, p.world[c - 256]); assertEquals(Block.STONE, p.hand); wait(40); tap(Btn.SHOVEL); touch(c); assertEquals("Den eigenen Würfel gräbt sie weg", Block.AIR, p.world[c]) }
    /** Was das Kind an die Plätze eines Plans gestellt hat, bleibt dort, bis es selbst etwas daran ändert. */
    @Test fun nothingIsBuiltOver() { for (q in PLANS) for (a in q.asks) with(first(Block.BLUE)) { val i = PLANS.indexOf(q); tap(Btn.PLANS); while (Id(Btn.CARD, i) !in p.layout.boxes(p)) tap(Btn.NEXT); tap(Btn.CARD, i); wait(INTRO + 40); tap(Btn.LEAVE); val site = p.isle.site!!
        var w = p.world; for (l in q.steps.take(a.layer)) for (e in l) { val c = site.world(q, e and 4095); w = w.with(Edit(c, w[c], blockOf(e))) }; val own = q.steps[a.layer].filter { it and Scene.OPEN == 0 }.map { site.world(q, it and 4095) }; for (c in own) w = w.with(Edit(c, w[c], Block.BLUE))
        val c = Child(FakeShelf(p.s.copy(isles = listOf(p.isle.copy(world = w)), stock = Block.ALL.filter { it.mine }.associateWith { 9 }))); c.wait(30); c.tap(Btn.START); c.tap(Btn.PLANS); while (Id(Btn.CARD, i) !in c.p.layout.boxes(c.p)) c.tap(Btn.NEXT); c.tap(Btn.CARD, i); c.wait(400); assertEquals("${q.id} ${a.layer}", w, c.p.world); assertNull(c.p.sheet) } }
    /** Das Blatt setzt keinen einzigen Würfel: Gefragt wird, wenn das Kind so viele gesetzt hat, und die übrigen setzt es auch selbst. */
    @Test fun theChildPlacesEveryCube() { for (tv in listOf(false, true)) with(town(tv)) { press(Btn.MOON); press(Btn.ISLES); press(Btn.NEW); press(Btn.LAND, 0); for (q in PLANS.filter { it.id in listOf("treppe", "tor", "burg") }) { val id = q.id; if (p.world.site(q, p.isle.land, p.view.rot, MID) == null) { press(Btn.MOON); press(Btn.ISLES); press(Btn.NEW); press(Btn.LAND, 0) }; sheets = 0; var seen: Cubes? = null
        plan(id) { val s = p.sheet; if (s != null) { val i = p.isle.site!!; assertEquals("$id: das stimmt wirklich", s.ask.have, q.steps[s.ask.layer].count { blockOf(it) == s.ask.block && p.world[i.world(q, it and 4095)] == s.ask.block }); seen?.let { assertEquals("Das Blatt baut nichts", it, p.world) }; seen = p.world } else seen = null }; assertTrue("$id $sheets", sheets >= q.asks.size); wait(60) } } }
    /** Die Einführung wird nie abgeschnitten, auch nicht vom Rechenblatt. */
    @Test fun theIntroductionIsHeard() { for (q in PLANS) with(first(Block.RED)) { val i = PLANS.indexOf(q); tap(Btn.PLANS); while (Id(Btn.CARD, i) !in p.layout.boxes(p)) tap(Btn.NEXT); tap(Btn.CARD, i); assertTrue(q.start in ears.said); val cuts = ears.cuts; wait(900); assertEquals(q.id, cuts, ears.cuts) }
        with(first(Block.RED)) { tap(Btn.PLANS); tap(Btn.CARD, 1); wait(INTRO + 20); var cuts = ears.cuts; var n = 0; while (p.sheet == null && n++ < 9) { cuts = ears.cuts; touch(p.scene(0f).next); wait(30) }; assertNotNull(p.sheet); assertEquals("Auch das Blatt wartet, bis der Satz davor fertig ist", cuts, ears.cuts) } }

    private val screens = listOf(960f to 540f, 960f to 600f, 390f to 844f, 800f to 360f)
    /** Hoch oben an einem Turm gedreht: Die Insel bleibt im Bild, mit dem Finger und mit den Tasten. */
    @Test fun turningNeverLosesTheIsland() { for ((w, h) in screens) for (high in listOf(3, 8, 10, 12, 16)) for ((x, y) in listOf(8 to 9, 3 to 11, 12 to 8)) {
        var m = Land.MEADOW.fresh; for (z in 3 until high) m = m.with(Edit(at(x, y, z), Block.AIR, Block.RED)); val state = State(listOf(Isle(1, Land.MEADOW, m)), lead = Lead.DONE, view = View(0, Zoom.NEAR, x.toFloat(), y.toFloat()))
        fun Child.seen() = (0 until CELLS).count { p.world.digs(it) && p.port.screenX(p.view, it) in 0f..w && p.port.screenY(p.view, it) in 0f..h }
        with(Child(FakeShelf(state), w = w, h = h)) { wait(30); tap(Btn.START); wait(30); repeat(8) { p.pan(0f, 300f); wait(2) }; repeat(4) { tap(Btn.TURN); assertTrue("$w x $h Turm $high bei $x,$y nach ${it + 1}: ${p.view} ${seen()}", seen() >= 4) } }
        with(Child(FakeShelf(state), true, w, h)) { wait(30); p.press(Id(Btn.START)); wait(30); repeat(4) { p.press(Id(Btn.TURN)); wait(40); assertTrue("$w x $h Turm $high bei $x,$y nach ${it + 1}: ${p.view} ${p.cursor.cz} ${seen()}", seen() >= 4); val sx = p.port.screenX(p.view, p.cursor); val sy = p.port.screenY(p.view, p.cursor); assertTrue("$w x $h Turm $high Rahmen bei $sx,$sy", open(sx, sy)) } } } }
    @Test fun turningTwiceKeepsThePlace() = with(fresh()) { val v = p.view; repeat(4) { tap(Btn.TURN) }; assertTrue("$v ${p.view}", kotlin.math.abs(v.x - p.view.x) <= 1.5f && kotlin.math.abs(v.y - p.view.y) <= 1.5f) }

    /** Vom zweiten Blatt aus gekippt: Hochkant stehen alle Pläne auf einem, und quer schlägt es das richtige wieder auf. */
    @Test fun turningThePhoneKeepsTheCards() = with(Child(FakeShelf(FULL), w = 800f, h = 360f)) { wait(30); tap(Btn.START); tap(Btn.PLANS); if (Id(Btn.CARD, 13) !in p.layout.boxes(p)) tap(Btn.NEXT); assertEquals(1, p.leaf); p.screen(Layout(360f, 800f, false), 1f); assertEquals(14, p.layout.boxes(p).keys.count { it.key == Btn.CARD }); p.screen(Layout(800f, 360f, false), 1f); assertTrue(p.layout.boxes(p).keys.any { it.key == Btn.CARD }) }

    private val way = "Mit der Zurück-Taste kommst du zum Regal."
    /** Den Weg zum Regal hört man, sooft es nötig ist, nie mitten in einem anderen Satz, und nicht mehr, sobald man ihn einmal gegangen ist. */
    @Test fun theWayToTheShelf() { val shelf = FakeShelf(State(lead = Lead.FREE)); val c = Child(shelf, true); with(c) { wait(30); press(Btn.START); val cuts = ears.cuts; wait(200); assertTrue(way in ears.said); assertEquals("Und nichts schneidet ihn ab", cuts, ears.cuts); assertTrue(p.signEnd > p.tick); assertNotNull(p.layout.sign(p)); wait(60 * 181); assertEquals(2, ears.said.count { it == way }); wait(60 * 1000); assertEquals(3, ears.said.count { it == way }) }
        val again = Child(shelf, true); with(again) { wait(30); press(Btn.START); wait(200); assertTrue("Beim nächsten Mal wieder", way in ears.said); back(); key(Key.RIGHT) }; val known = Child(shelf, true); with(known) { wait(30); press(Btn.START); wait(60 * 200); assertFalse(way in ears.said) }
        val sister = FakeShelf(State(lead = Lead.FREE)).also { it.flags += shelf.flags }; with(Child(sister, true)) { wait(30); press(Btn.START); wait(200); assertTrue("Ein anderes Kind am selben Gerät hört ihn noch", way in ears.said) }
        with(Child(FakeShelf(State(lead = Lead.FREE)))) { wait(30); tap(Btn.START); wait(400); assertFalse("Mit dem Finger braucht es ihn nicht", way in ears.said) } }

    /** Ein tiefer Bauplatz auf dem niedrigsten Handy: Auch die vorderste Reihe steht über dem Regal, und die hinterste ist noch im Bild. */
    @Test fun everyPlaceIsAboveTheShelf() { for ((w, h) in screens + listOf(640f to 360f, 740f to 360f)) for (q in PLANS) for (radio in listOf(null, RadioCorner(false, true))) with(Child(FakeShelf(State(lead = Lead.DONE, hand = Block.STONE, stock = Block.ALL.filter { it.mine }.associateWith { 9 })), w = w, h = h, radio = radio)) {
        wait(30); tap(Btn.START); val i = PLANS.indexOf(q); tap(Btn.PLANS); while (Id(Btn.CARD, i) !in p.layout.boxes(p)) tap(Btn.NEXT); tap(Btn.CARD, i); wait(INTRO + 20); val half = .775f * p.port.cube(p.view)
        for (e in wants()) { val y = p.port.screenY(p.view, cellOf(e)); assertTrue("${q.id} $w x $h ${Child.xyz(cellOf(e))} unten bei ${y + half}, frei ist ${p.layout.free}", y + half <= p.layout.free.bottom + 2); assertTrue("${q.id} $w x $h ${Child.xyz(cellOf(e))} oben bei ${y - half}", y - half >= 0) } } }
    /** Wer Mumpel zum ersten Mal sieht, sieht ihn ganz, und den Funkelstein daneben auch. */
    @Test fun mumpelIsInThePicture() { for ((w, h) in screens + (360f to 740f)) for (tv in listOf(false, true)) with(Child(tv = tv, w = w, h = h)) { wait(30); press(Btn.START); wait(30); while (p.s.lead == Lead.STAIR) if (tv) key(Key.OK) else touch(p.scene(0f).next); wait(500); assertEquals(MumpelAct.POINT, p.folk.act)
        for (c in listOf(p.folk.place, Land.MEADOW.treasure[0])) { val x = p.port.screenX(p.view, c); val u = p.port.cube(p.view); assertTrue("$w x $h ${Child.xyz(c)} bei $x", x - u >= 0 && x + u <= w) } } }
    /** Zwei gleiche Rahmen gibt es nie: Sobald das Kind selbst zeigt, führt nur noch seiner. */
    @Test fun onlyOneFrame() { with(begin(true)) { assertTrue(p.scene(0f).aimed); back(); assertTrue(p.focus.shelved); assertFalse(p.scene(0f).aimed) }; with(begin()) { assertFalse(p.scene(0f).aimed); val c = p.scene(0f).next; p.down(p.port.screenX(p.view, c), p.port.screenY(p.view, c)); assertTrue(p.scene(0f).aimed) } }
    /** Gute Nacht sagt nur, was stimmt: Ohne fertigen Plan gibt es noch kein Haus. */
    @Test fun goodNightIsTrue() { val none = "Fertig für heute. Was du gebaut hast, bleibt stehen. Gute Nacht."; for ((shelf, words) in listOf(FakeShelf() to none, FakeShelf(FULL) to "Fertig für heute. Die Wollis kuscheln sich in deine Häuser. Gute Nacht.")) with(Child(shelf)) { wait(30); tap(Btn.START); tap(Btn.MOON); tap(Btn.FINISH); assertEquals(words, ears.said.last()) } }

    @Test fun wrongColorIsNoDisaster() = with(town()) {
        val i = PLANS.indexOfFirst { it.id == "zaun" }; p.press(Id(Btn.MOON)); wait(); tap(Btn.ISLES); tap(Btn.NEW); tap(Btn.LAND, 0); wait(); tap(Btn.PLANS); tap(Btn.CARD, i); wait(INTRO + 20)
        while (wants().any { it and Scene.OPEN == 0 && it and Scene.DONE == 0 }) { touch(cellOf(wants().first { it and Scene.OPEN == 0 && it and Scene.DONE == 0 })); wait() }
        assertTrue("Wie geht der bunte Zaun weiter?" in ears.said); val e = wants().first { it and Scene.DONE == 0 }; val wrong = if (blockOf(e) == Block.RED) Block.WHITE else Block.RED; if (p.hand != wrong) tap(Btn.MAT, p.mats.indexOf(wrong)); val n = ears.said.size; touch(cellOf(e)); assertEquals(wrong, p.world[cellOf(e)]); assertEquals("Wie geht der bunte Zaun weiter?", ears.said.drop(n).last())
        assertTrue("Der Geist verrät die Farbe nicht", p.scene(0f).hand == wrong); tap(Btn.MAT, p.mats.indexOf(blockOf(e))); wait(30); touch(cellOf(e)); assertEquals("Drübertippen genügt", blockOf(e), p.world[cellOf(e)])
    }
    @Test fun sheets() = with(town()) {
        p.press(Id(Btn.MOON)); wait(); tap(Btn.ISLES); tap(Btn.NEW); tap(Btn.LAND, 0); val q = PLANS.first { it.asks.isNotEmpty() }; tap(Btn.PLANS); tap(Btn.CARD, PLANS.indexOf(q)); var n = 0; while (p.sheet == null && n++ < 200) { wait(); if (p.sheet == null && p.scene(0f).next >= 0) wants().firstOrNull { it and Scene.DONE == 0 }?.let { touch(cellOf(it)) } }
        val s = p.sheet!!; assertEquals(s.ask.have, s.ask.need - s.left); val few = s.offer.indexOfFirst { it < s.left }; if (few >= 0) { tap(Btn.BUNDLE, few); assertEquals("Da fehlt noch etwas.", ears.said.last()); assertEquals(s.offer.let { s.left - it[few] }, p.sheet!!.left) }
        tap(Btn.PLACES); assertEquals(s.ask.count(), ears.said.last()); tap(Btn.MUMPEL); assertNull("Mumpel hilft auch so", p.sheet); wait(100); assertNull("Und fragt nicht nochmals", p.sheet)
    }
    /** „Der Rest kommt ins Regal“: Dort liegt er danach auch, und das Regal läuft nicht über. */
    @Test fun theRestGoesToTheShelf() { for ((had, has) in listOf(3 to 5, 19 to SHELF)) with(Child(FakeShelf(State(lead = Lead.DONE, hand = Block.STONE, stock = Mix.START.associateWith { had })))) {
        wait(30); tap(Btn.START); tap(Btn.PLANS); tap(Btn.CARD, 1); wait(INTRO + 20); var n = 0; while (p.sheet == null && n++ < 9) { touch(p.scene(0f).next); wait(30) }; val s = p.sheet!!; assertEquals(1, s.left); val w = p.world
        tap(Btn.BUNDLE, s.offer.indexOf(3)); assertEquals("Das reicht. Der Rest kommt ins Regal.", ears.said.last()); assertEquals(has, p.s.stock[s.ask.block]); assertEquals(w, p.world); assertEquals(has, shelf.state!!.stock[s.ask.block]) } }
    @Test fun theBack() { for (tv in listOf(false, true)) with(town(tv)) {
        for (b in listOf(Btn.PLANS, Btn.SHOP)) { press(b); assertNotEquals(Page.WORLD, p.page); back(); assertEquals(Page.WORLD, p.page) }
        press(Btn.MOON); assertTrue(p.menu); assertTrue(p.quiet); back(); assertFalse(p.menu); assertFalse(p.quiet); press(Btn.MOON); press(Btn.ISLES); press(Btn.NEW); assertTrue(p.lands); back(); assertFalse(p.lands); back(); assertEquals(Page.WORLD, p.page)
        press(Btn.MOON); press(Btn.FINISH); assertEquals(Page.NIGHT, p.page); assertFalse(p.quiet); back(); assertFalse("Die Gutenacht ist zu sehen", p.closed); wait(100); if (tv) assertEquals(Btn.CLOSE, p.focus.key); back(); assertTrue(p.closed) } }
    @Test fun everyMixture() = with(fresh()) {
        tap(Btn.SHOP); for (b in Mix.START) { val i = p.stuff.indexOf(b); if (i < 0) continue; for (at in listOf(Btn.SAW, Btn.OVEN)) { tap(Btn.STUFF, p.stuff.indexOf(b)); tap(at); wait(WORK + 5) } }
        for (a in 0..2) for (b in 0..2) { tap(Btn.DROP, a); tap(Btn.DROP, b); wait(WORK + 5) }; for (b in listOf(Block.PLANK, Block.BRICK, Block.GLASS)) for (at in listOf(Btn.SAW, Btn.OVEN)) { tap(Btn.STUFF, p.stuff.indexOf(b)); tap(at); wait(WORK + 5) }
        assertEquals("Nur der Funkelstein fehlt noch", Drawer.entries.flatMap { it.list }.toSet() - Block.SPARK, p.s.stock.keys.toSet() - Block.BED - Block.SEA); assertTrue(p.s.stock.values.all { it in 1..SHELF })
    }
    @Test fun islesComeAndGo() { for (tv in listOf(false, true)) with(town(tv)) {
        press(Btn.MOON); press(Btn.ISLES); val first = p.isle; press(Btn.AWAY); assertEquals(2, p.s.isles.size); assertEquals(1, p.s.away.size); assertNotEquals(first.id, p.isle.id); press(Btn.UNDO); assertEquals(3, p.s.isles.size); press(Btn.ISLE, p.s.isles.indexOfFirst { it.id == first.id }); assertEquals(first.world, p.world)
        repeat(5) { press(Btn.MOON); press(Btn.ISLES); press(Btn.NEW); press(Btn.LAND, it % 3) }; assertEquals(SPACE, p.s.isles.size); press(Btn.MOON); press(Btn.ISLES); assertFalse(Id(Btn.NEW) in p.layout.boxes(p)); repeat(7) { press(Btn.AWAY) }; assertFalse("Eine bleibt immer", p.canPutAway); restart(); assertEquals(1, p.s.isles.size); assertEquals(7, p.s.away.size) } }
    @Test fun noRoomLeft() = with(Child(FakeShelf(FULL))) { wait(30); tap(Btn.START); val q = PLANS.indexOfFirst { p.world.site(it, p.isle.land, 0, MID) == null }; if (q >= 0) { tap(Btn.PLANS); tap(Btn.CARD, q); assertEquals(Page.ISLES, p.page); assertNull(p.isle.site) } else println("Im Dorf ist für jeden Plan noch Platz") }
    @Test fun nightAndSound() = with(town()) { tap(Btn.MOON); tap(Btn.NIGHT); assertTrue(p.s.night); wait(300); assertEquals(1f, p.dark, .01f); restart(); assertEquals(1f, p.dark, .01f); tap(Btn.MOON); tap(Btn.NIGHT); wait(300); assertEquals(0f, p.dark, .01f); tap(Btn.MOON); tap(Btn.SOUND); val n = ears.tones.size; val m = ears.said.size; tap(Btn.GO_ON); tap(Btn.SHOP); assertEquals(n, ears.tones.size); assertEquals(m, ears.said.size) }
    @Test fun bedtime() { var time = Time.ENOUGH; val c = Child(FakeShelf(FULL), allowance = Allowance { time }); with(c) {
        wait(30); tap(Btn.START); time = Time.SOON; wait(200); assertTrue(SOON_WORDS in ears.said); assertNotNull(p.words); p.heard(); time = Time.OVER; wait(FADE + 1200); assertEquals(Page.NIGHT, p.page); assertTrue(NIGHT_WORDS in ears.said); assertFalse(Id(Btn.WAKE) in p.layout.boxes(p)); p.morning(); assertTrue(Id(Btn.WAKE) in p.layout.boxes(p)); wait(); tap(Btn.WAKE); assertEquals(Page.WORLD, p.page) }
        val late = Child(FakeShelf(FULL), over = true); late.p.greet(); assertEquals(ASLEEP_WORDS, late.ears.said[0]); assertEquals(Page.NIGHT, late.p.page) }

    /** Mit den Pfeilen kommt man im Plan zu jedem Platz einer Schicht. */
    @Test fun arrowsReachEveryPlace() { for (q in PLANS) for (rot in 0..3) { val s = Land.MEADOW.fresh.site(q, Land.MEADOW, rot, MID) ?: continue; val v = View(rot, Zoom.NEAR); val port = Layout(960f, 540f, true).port(1f); val u = port.cube(v)
        for (l in q.steps) { val all = l.map { val c = s.world(q, it and 4095); Spot(c, port.screenX(v, c) / u, port.screenY(v, c) / u) }; for (a in all) assertEquals("${q.id} $rot", all.map { it.id }.toSet(), all.reach(a.id)) } } }

    /** Wildes Tippen und Drücken, und zwischendurch wird die App beendet. */
    @Test fun monkey() { for (seed in 1..60) { val r = Random(seed); var time = Time.ENOUGH; val shelf = FakeShelf(if (seed % 3 == 0) FULL else null); val tv = seed % 4 == 0
        fun new(at: String?) = Play(shelf, FakeEars(), seed % 5 == 0, at, tv, Allowance { time }, r.nextInt(12) == 0).also { it.screen(if (seed % 2 == 0) Layout(800f, 360f, tv) else Layout(600f, 960f, tv), 1f); it.greet() }
        var p = new(null); repeat(1500) { val w = p.layout.w; val h = p.layout.h
            when (r.nextInt(16)) { 0 -> p.back(); in 1..4 -> p.key(Key.entries.random(r)); in 5..8 -> { p.down(r.nextFloat() * w, r.nextFloat() * h); repeat(r.nextInt(6)) { p.move(r.nextFloat() * w, r.nextFloat() * h); p.step() }; if (r.nextInt(5) > 0) p.lift() }; 9 -> p.pan(r.nextInt(-300, 300).toFloat(), r.nextInt(-300, 300).toFloat()); 10 -> p.pinch(r.nextBoolean()); 11 -> if (r.nextInt(20) == 0) { p.hidden(); p = new(p.place) }; 12 -> if (r.nextInt(40) == 0) time = Time.entries.random(r); else -> p.tap(p.layout.boxes(p).keys.random(r)) }
            repeat(if (r.nextInt(12) == 0) 400 else r.nextInt(25)) { p.step() }; p.scene(.5f); p.changes.clear()
            assertTrue(p.s.stock.values.all { it in 1..SHELF }); assertTrue(p.s.isles.size in 1..SPACE && p.s.away.size <= CRATE); assertTrue("${p.view}", p.view.x in -15f..30f && p.view.y in -15f..30f); if (p.settled) assertTrue("${p.focus} ${p.page}", p.focus.key == Btn.CELL || !p.keys || p.focus in p.layout.boxes(p))
            shelf.state?.let { assertEquals(it, read(write(it))) }; if (p.closed) { time = Time.ENOUGH; p = new(null) } } } }
}
