package app.meinplayer.wuerfelwelt

import app.meinplayer.spiel.Allowance
import app.meinplayer.spiel.Key
import app.meinplayer.spiel.RadioCorner
import app.meinplayer.spiel.Spot
import app.meinplayer.spiel.Time
import org.junit.Assert.*
import org.junit.Test
import kotlin.random.Random
import kotlin.math.hypot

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

    /** Zwei Pläne auf einer Insel: Der erste wartet genau so, wie er verlassen wurde. */
    @Test fun aSecondPlanLetsTheFirstWait() { for (tv in listOf(false, true)) with(fresh(tv = tv)) {
        plan("burg", { p.layer == 2 }); val site = p.isle.site; assertNotNull(site); press(Btn.LEAVE); choose("schiff"); assertEquals("schiff", p.plan?.id); wait(INTRO + 20); press(Btn.LEAVE); ears.said.clear()
        choose("burg"); assertTrue("Hier bauen wir weiter." in ears.said); assertEquals(site, p.isle.site); assertEquals("burg", p.plan?.id); assertEquals(2, p.layer) } }
    /** Beide werden am Ende fertig, auch nach einem Neustart dazwischen, und keiner steht je auf dem Platz des anderen. */
    @Test fun bothWaitingPlansGetFinished() { for (tv in listOf(false, true)) with(fresh(tv = tv)) {
        fun ground(q: Site) = PLANS.first { it.id == q.plan }.let { p -> (0 until p.deep).flatMap { y -> (0 until p.wide).map { x -> Sight(q.rot, 8).world(q.x + x, q.y + y, 0) } } }.toSet()
        plan("haus", { p.layer == 1 }); val house = p.isle.site!!; press(Btn.LEAVE); plan("brunnen", { p.layer == 1 }); val well = p.isle.site!!; press(Btn.LEAVE); assertEquals(emptySet<Int>(), ground(house) intersect ground(well))
        restart(); for (q in PLANS) if (q.id != "haus" && q.id != "brunnen") p.world.site(q, p.isle.land, p.view.rot, MID, listOf(house, well))?.let { assertEquals(q.id, emptySet<Int>(), ground(it) intersect (ground(house) + ground(well))) }
        plan("haus"); assertTrue("haus" in p.s.done); assertEquals("Der andere wartet noch", listOf(well.plan), (listOfNotNull(p.isle.site) + p.isle.waiting).map { it.plan }); restart(); plan("brunnen"); assertEquals(setOf("haus", "brunnen"), p.s.done.toSet()); assertNull(p.isle.site); assertEquals(emptyList<Site>(), p.isle.waiting) } }

    /** Überall steht ein Zaun: Hier hat kein Plan mehr Platz. */
    private fun fenced(l: Land): Cubes { var w = l.fresh; for (y in 0..15) for (x in 0..15) { val z = w.top(x, y); if (w[at(x, y, z - 1)] != Block.SEA) w = w.with(Edit(at(x, y, z), Block.AIR, Block.FENCE)) }; return w }
    /** Auf einer vollen Insel führt jeder Plan zu den Inseln, und dort geht es immer weiter, auch mit vielen. */
    @Test fun thereIsAlwaysAWayToANewIsle() { var full = 0; val land = Land.MEADOW; val w = fenced(land)
        for ((here, there) in listOf(1 to 0, SPACE to 0, SPACE to 12, SPACE to CRATE - 1)) for (q in PLANS) with(Child(FakeShelf(State((1..here).map { Isle(it, land, w) }, (1..there).map { Isle(100 + it, land) }, lead = Lead.DONE)))) {
            wait(30); tap(Btn.START); choose(q.id); full++; assertEquals(Page.ISLES, p.page); assertNull(p.isle.site); assertEquals("Hier ist kein Platz mehr dafür. Magst du auf eine neue Insel gehen?", ears.said.last())
            if (here == SPACE) { assertEquals("$here und $there: Das führt weiter", Id(Btn.AWAY), p.hint); tap(Btn.AWAY); assertNull(p.hint) }; tap(Btn.NEW); tap(Btn.LAND, 0); assertEquals(land.fresh, p.world); choose(q.id); assertEquals(q.id, p.plan?.id); assertEquals(here.coerceAtMost(SPACE - 1) + 1, p.s.isles.size) }
        assertEquals(4 * PLANS.size, full) }
    @Test fun withoutAReasonNothingGlowsOnTheIsles() = with(Child(FakeShelf(State((1..SPACE).map { Isle(it, Land.MEADOW) }, lead = Lead.DONE)))) { wait(30); tap(Btn.START); tap(Btn.MOON); tap(Btn.ISLES); assertNull(p.hint) }
    @Test fun aPlanOnEveryLand() { for (l in Land.entries) with(town()) { tap(Btn.MOON); tap(Btn.ISLES); tap(Btn.NEW); tap(Btn.LAND, l.ordinal); assertEquals(l.spoken, ears.said.last()); assertEquals(l.fresh, p.world); val n = p.folk.all.size; plan("tor"); assertTrue("tor" in p.s.done); assertEquals(l, p.isle.land); assertTrue("Einer zieht ein", p.folk.all.size > n || n == Folk.MOST) } }

    private val stairs = "Der kleine Wolli möchte herunter. Bau ihm eine Treppe."; private val unknown = "Das kennen wir noch nicht. In der Werkstatt kannst du es machen."
    /** Wer gleich am Anfang schlafen geht und wieder aufwacht, weiss danach trotzdem, was zu tun ist. */
    @Test fun wakingUpKeepsTheTask() = with(Child()) { p.greet(); wait(30); back(); assertEquals(Page.NIGHT, p.page); wait(); val n = ears.said.size; val cuts = ears.cuts; tap(Btn.WAKE); assertEquals(Page.WORLD, p.page); assertEquals(listOf("Guten Morgen.", stairs), ears.said.drop(n)); assertEquals("Der Auftrag wartet, bis der Gruss fertig ist", cuts + 1, ears.cuts) }
    @Test fun wakingUpInAPlanStillTellsAboutTheWorkshop() = with(fresh()) { choose("haus"); wait(INTRO + 20); assertTrue(unknown in ears.said); tap(Btn.MOON); tap(Btn.FINISH); wait(); val n = ears.said.size; tap(Btn.WAKE); assertEquals(listOf("Guten Morgen.", unknown), ears.said.drop(n)) }
    /** In Häuser kuschelt sich nur, wer eines hat. */
    @Test fun goodNightKnowsWhatStands() { val houses = "Fertig für heute. Die Wollis kuscheln sich in deine Häuser. Gute Nacht."; val none = "Fertig für heute. Was du gebaut hast, bleibt stehen. Gute Nacht."
        for (q in PLANS) with(Child(FakeShelf(State(lead = Lead.DONE, done = setOf(q.id))))) { wait(30); tap(Btn.START); tap(Btn.MOON); tap(Btn.FINISH); assertEquals(q.id, if (q.id in listOf("haus", "baumhaus", "leuchtturm", "burg")) houses else none, ears.said.last()) } }
    @Test fun theGreetingFitsWhatIsThere() {
        fun said(s: State?) = Child(FakeShelf(s)).run { p.greet(); assertEquals(1, ears.said.size); wait(30); tap(Btn.START); restart(); val n = ears.said.size; p.greet(); wait(); assertFalse("Kein zweiter Gruss auf derselben Seite", ears.said.drop(n).any { "Hallo" in it || "Willkommen" in it }); ears.said.toList() }
        val new = said(null); assertEquals("Hallo. Schön, dass du da bist.", new[0]); assertEquals(stairs, new[1]); assertEquals("Willkommen zurück in der Würfelwelt.", said(FULL)[0])
        val site = Land.MEADOW.fresh.site(plan("zaun")!!, Land.MEADOW, 0, MID)!!; val s = State(listOf(Isle(1, Land.MEADOW, site = site)), lead = Lead.DONE, busy = true); assertEquals(listOf("Willkommen zurück in der Würfelwelt.", "Hier bauen wir weiter."), said(s).take(2)) }

    // --- Werkstatt ---

    private val rich get() = State(lead = Lead.DONE, view = View(0, Zoom.NEAR, 8f, 8f), stock = Block.ALL.filter { it.mine }.associateWith { 7 })
    private fun rich(hand: Block? = null) = Child(FakeShelf(rich.copy(hand = hand))).apply { wait(30); tap(Btn.START); wait(30) }
    /** Jedes Material an jeder Station: Es wird etwas daraus, oder ein Satz sagt, warum nicht. Verloren geht nie etwas. */
    @Test fun everyMaterialAtEveryStation() = with(rich()) { tap(Btn.SHOP); var made = 0
        for (b in p.stuff) for (at in listOf(Btn.SAW, Btn.OVEN, Btn.POT)) { val to = if (at == Btn.SAW) Mix.saw(b) else if (at == Btn.OVEN) Mix.oven(b) else null; tap(Btn.STUFF, p.stuff.indexOf(b)); assertEquals(b.spoken, ears.said.last()); assertEquals(b, p.picked); val old = p.s.stock; val n = ears.said.size
            p.tap(Id(at)); wait(); assertEquals("$b $at", to, p.work?.to); assertEquals(1, ears.said.size - n); wait(WORK + 5); assertNull(p.work); if (to != null) made++
            for ((k, v) in old) assertEquals("$b $at $k", if (k == to) v + LOAD else v, p.s.stock[k]); for (k in old.keys) p.s.stock[k]!!.let { assertTrue(it in 1..SHELF) }; if (to != null) { restart(); p.press(Id(Btn.SHOP)); wait() }; if (p.s.stock.values.any { it > SHELF - LOAD }) return@with fail("Zu viel im Regal") }
        assertEquals(7, made); for (d in 0..2) { val old = p.s.stock; repeat(2) { tap(Btn.DROP, d) }; assertEquals("Die Farbe bleibt gleich. Nimm zwei verschiedene.", ears.said.last()); assertNull(p.work); assertEquals(old, p.s.stock) } }
    @Test fun aBusyMachineTakesNothingElse() = with(rich()) { tap(Btn.SHOP); tap(Btn.STUFF, p.stuff.indexOf(Block.SAND)); val old = p.s.stock; tap(Btn.OVEN); val n = ears.said.size; val w = p.work; repeat(20) { for (b in listOf(Id(Btn.SAW), Id(Btn.OVEN), Id(Btn.POT), Id(Btn.DROP), Id(Btn.STUFF, it % 9))) p.tap(b); p.step() }; assertSame(w, p.work); assertEquals(n, ears.said.size); wait(WORK); assertNull(p.work); assertEquals(old + (Block.GLASS to old[Block.GLASS]!! + LOAD), p.s.stock) }
    /** Wer geht, bevor es fertig ist, hat es trotzdem, und nichts bleibt hängen. */
    @Test fun leavingTheWorkshopEarlyLosesNothing() { for (at in listOf(1, 45, 89)) with(fresh()) { tap(Btn.SHOP); tap(Btn.STUFF, p.stuff.indexOf(Block.SAND)); p.tap(Id(Btn.OVEN)); wait(at); assertNotNull(p.work); p.back(); assertEquals(Page.WORLD, p.page); assertNull(p.work); assertNull(p.errand); wait(200); assertEquals(Page.WORLD, p.page); assertEquals("$at", LOAD, p.s.stock[Block.GLASS]); assertEquals(10, p.s.stock[Block.SAND]); assertEquals(Block.GLASS, p.hand); tap(Btn.SHOP); assertNull(p.work); assertTrue(Block.GLASS in p.stuff) } }

    // --- Ton, Regal und Ränder ---

    @Test fun silenceStaysOverARestart() { val shelf = FakeShelf(FULL); val c = Child(shelf); with(c) { wait(30); tap(Btn.START); tap(Btn.MOON); assertTrue(p.sound); tap(Btn.SOUND); assertFalse(p.sound); tap(Btn.GO_ON); val n = ears.tones.size + ears.said.size; tap(Btn.SHOVEL); top(Land.MEADOW.treasure[0]); assertEquals(n, ears.tones.size + ears.said.size) }
        with(Child(shelf)) { p.greet(); wait(30); assertFalse("Auch nach dem Schliessen", p.sound); tap(Btn.START); tap(Btn.SHOP); tap(Btn.HOME); assertEquals(0, ears.tones.size + ears.said.size); tap(Btn.MOON); assertEquals(0, ears.said.size); tap(Btn.SOUND); assertEquals(listOf("Der Ton ist an."), ears.said); assertEquals(listOf(Tone.POP), ears.tones); tap(Btn.GO_ON); tap(Btn.SHOP); assertEquals(3, ears.said.size + ears.tones.size - 2) }
        with(Child(shelf)) { p.greet(); assertTrue(p.sound); assertEquals(1, ears.said.size) } }
    /** Jedes der einundzwanzig Materialien: sein Satz, sein Klang, sein Würfel, und Rückgängig bringt beides zurück. */
    @Test fun everyMaterialIsItself() = with(rich()) { var n = 0; val c = at(8, 9, 3)
        for (d in 0..2) { for (b in p.drawer.list) { tap(Btn.MAT, p.mats.indexOf(b)); assertEquals(b, p.hand); assertEquals(b.spoken, ears.said.last()); assertEquals(b.tone, ears.tones.last()); val old = p.s.stock; ears.tones.clear(); top(c - 256); assertEquals(b, p.world[c]); assertEquals(b.tone, ears.tones[0]); assertEquals(old + (b to 6), p.s.stock); wait(40); tap(Btn.UNDO); assertEquals(old, p.s.stock); assertEquals(Land.MEADOW.fresh, p.world); n++ }; tap(Btn.DRAWER) }; assertEquals(21, n); assertEquals(21, Block.ALL.filter { it.mine }.map { it.spoken }.toSet().size) }
    @Test fun theDrawersGoRound() = with(rich()) { val first = p.drawer; val seen = (0..2).map { p.mats.also { tap(Btn.DRAWER) } }; assertEquals(first, p.drawer); assertEquals(Drawer.entries.map { it.list }.toSet(), seen.toSet()); for ((i, b) in p.mats.withIndex()) assertTrue("$b", Id(Btn.MAT, i) in p.layout.boxes(p)) }

    /** Die Schaufel tut keinem weh: Wer angetippt wird, hüpft, auch vor einem Würfel. */
    @Test fun aWolliHopsAndNothingIsDug() = with(rich()) { val at = at(8, 9, 3); p.folk.put(0, at); val w = p.world; val f = p.folk.all[0]; val g = p.port.sight(p.view); ears.tones.clear(); touch(p.port.originX(p.view) + g.midX(f.x, f.y), p.port.originY(p.view) + g.midY(f.x, f.y, f.z + .42f)); assertEquals(w, p.world); assertTrue(f.glad > 0); assertEquals(listOf(Tone.SQUEAK), ears.tones); wait(60); top(at(10, 11, 2)); assertNotEquals("Daneben gräbt sie wieder", w, p.world) }
    /** Bei den schweren Plänen erscheinen die Umrisse erst, wer lange nichts tut, und in der nächsten Schicht wieder erst dann. */
    @Test fun whoPondersSeesMore() = with(rich(Block.ORANGE)) { choose("katze"); wait(INTRO + 20)
        fun help() = p.scene(0f).help
        assertEquals(Help.FRAME, help()); wait(500); assertEquals(Help.FRAME, help()); p.down(480f, 300f); p.cancel(); wait(600); assertEquals("Ein Tipp stellt die Uhr zurück", Help.FRAME, help()); wait(140); assertEquals(Help.OUTLINE, help())
        while (p.layer == 0) { if (p.sheet != null) tap(Btn.MUMPEL) else touch(cellOf(wants().first { it and Scene.DONE == 0 })); wait() }; assertEquals(1, p.layer); assertEquals(Help.FRAME, help()) }
    /** Oben der Himmel, unten der Grund, ringsum das Meer: überall ein Laut, und nichts geht kaputt. */
    @Test fun ceilingFloorAndSeaByFinger() {
        var w = Land.MEADOW.fresh; for (z in 3..14) w = w.with(Edit(at(8, 9, z), Block.AIR, Block.RED)); for (y in 6..11) for (x in 6..11) if (x != 8 || y != 9) for (z in 1..2) w = w.with(Edit(at(x, y, z), w[at(x, y, z)], Block.AIR))
        with(Child(FakeShelf(rich.copy(isles = listOf(Isle(1, Land.MEADOW, w)), hand = Block.RED)))) { wait(30); tap(Btn.START); wait(30); repeat(4) { p.pan(0f, 200f) }; top(at(8, 9, 14)); assertEquals(16, p.world.top(8, 9)); wait(60); val full = p.world; val stock = p.s.stock; ears.tones.clear(); top(at(8, 9, 15)); assertEquals("Höher geht es nicht. Bis hier reicht der Himmel.", ears.said.last()); assertEquals(listOf(Tone.HMM), ears.tones); assertEquals(full, p.world); assertEquals(stock, p.s.stock)
            tap(Btn.SHOVEL); wait(200); val floor = find { it != MISS && it.cell.cz == 0 && it.face == Face.TOP && !it.rim && p.world[it.cell] == Block.BED }; ears.tones.clear(); touch(floor.first, floor.second); assertEquals(listOf(Tone.HMM), ears.tones); assertEquals("Hier ist der Boden zu Ende.", ears.said.last()); assertEquals(full, p.world)
            val sea = find { it == MISS || p.world[it.cell] == Block.SEA }; ears.tones.clear(); touch(sea.first, sea.second); assertEquals(listOf(Tone.SPLASH), ears.tones); assertEquals(full, p.world) } }
    /** Schiebt das Bild hinauf, bis irgendwo zu sehen ist, was gesucht wird, und kein Wolli davorsteht: Den würde das Kind streicheln. */
    private fun Child.find(what: (Int) -> Boolean): Pair<Float, Float> { repeat(20) { (100..500 step 6).flatMap { y -> (110..850 step 6).map { x -> x.toFloat() to y.toFloat() } }.firstOrNull { (x, y) -> open(x, y) && what(p.port.hit(p.world, p.view, x, y)) && p.folk.all.none { hypot(p.port.screenX(p.view, it.at) - x, p.port.screenY(p.view, it.at) - y) < 1.2f * p.port.cube(p.view) } }?.let { return it }; p.pan(0f, -80f) }; error("Das ist nirgends zu sehen") }
    private fun Child.edge(): Pair<Float, Float> = (100..450 step 6).flatMap { y -> (104..154 step 6).map { x -> x.toFloat() to y.toFloat() } }.first { (x, y) -> open(x, y) && p.port.hit(p.world, p.view, x, y).let { it != MISS && it.face == Face.TOP && !it.rim && p.world[it.cell] != Block.SEA } }
    @Test fun thePictureFollowsWhoBuildsAtTheEdge() = with(rich(Block.RED)) { p.pan(-200f, 0f); wait(); val (x, y) = edge(); val v = p.view; val w = p.world; p.down(x, y); wait(9); p.lift(); assertNotEquals(w, p.world); wait(30); assertEquals("Erst nach einer kleinen Pause", v, p.view); wait(90); assertTrue(p.port.screenX(p.view, (0 until CELLS).first { w[it] != p.world[it] }) > x + 40) }
    @Test fun thePictureNeverMovesUnderAFinger() = with(rich(Block.RED)) { p.pan(-200f, 0f); wait(); val (x, y) = edge(); p.down(x, y); wait(9); p.lift(); wait(20); val v = p.view; p.down(x, y); wait(120); assertEquals(v, p.view); p.cancel(); wait(60); assertNotEquals("Danach schon", v, p.view) }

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
