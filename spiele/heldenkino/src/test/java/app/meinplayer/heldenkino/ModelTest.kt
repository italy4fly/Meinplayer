package app.meinplayer.heldenkino

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.random.Random

/** Helden, Filme, Sätze und Schauspiel, ganz ohne Bild. */
class ModelTest {
    private fun film(r: Random, id: Int) = Film(id, List(1 + r.nextInt(2)) { random(Hero.blank(id * 2 + it), r.nextInt(999)).copy(drawing = r.nextLong() and ((1L shl HALF * LINES) - 1)) }, List(FEWEST + r.nextInt(2)) { Panel(Place.entries.random(r), Light.entries.random(r), Guest.entries.random(r), Mood.entries.random(r), Prop.entries.random(r), Deed.entries.random(r).takeIf { r.nextInt(5) > 0 }) }, r.nextBoolean())

    // --- Speichern ---

    @Test fun everythingSurvivesTheShelf() {
        val r = Random(7); repeat(200) { n -> val films = List(1 + n % 5) { film(r, it + 1) }; val s = State(World(films.flatMap { it.cast }.distinctBy { it.id }, films), Desk(Page.entries.random(r), r.nextInt(9), r.nextInt(9), r.nextInt(4), Area.entries.random(r), Tab.entries.random(r))); assertEquals(s, read(write(s))) }
    }
    @Test fun brokenFilesNeverCrashAndKeepWhatIsReadable() {
        assertNull(read("")); assertNull(read("Unsinn")); assertNull(read("klotzhafen 1\n1,s,0,4")); assertEquals(World(), read("heldenkino 1")!!.world)
        val text = write(FULL); val r = Random(3)
        repeat(3000) { val b = StringBuilder(text); repeat(1 + r.nextInt(6)) { if (b.isNotEmpty()) when (r.nextInt(3)) { 0 -> b.deleteCharAt(r.nextInt(b.length)); 1 -> b.insert(r.nextInt(b.length + 1), "|,/.-9x\n"[r.nextInt(8)]); else -> b.setLength(r.nextInt(b.length + 1)) } }
            read(b.toString())?.world?.films?.forEach { f -> assertTrue(f.cast.size in 1..2 && f.panels.size in FEWEST..MOST); tell(f) } }
        // Eine zerstörte Zeile kostet nur sich selbst.
        assertEquals(listOf(1, 3, 4), read(text.replace("held:2,", "held:kaputt,"))!!.world.heroes.map { it.id })
        assertEquals(1, read("heldenkino 1\nheld:1\nheld:1\nheld:-4\nheld:99999999999")!!.world.heroes.size)
    }
    /** Eine Zeile aus einer Fassung mit weniger Angaben: Der Rest nimmt den Anfangswert. */
    @Test fun olderAndNewerLinesAreRead() {
        val h = Hero.read("5,1,2,3")!!; assertEquals(Shape.entries[1], h.shape); assertEquals(2, h.skin); assertEquals(Suit.PLAIN, h.suit); assertEquals(BLANK, h.color)
        assertEquals(HEROES[0], Hero.read(HEROES[0].write() + ",7,7,7")); assertEquals("Unbekanntes wird zum Anfangswert", Hair.NONE, Hero.read("5,1,2,3,999")!!.hair)
    }

    // --- Helden ---

    @Test fun namesAndChoicesHaveNoDoubles() {
        assertEquals(NAMES.size, NAMES.toSet().size); assertTrue(NAMES.size >= 40)
        for (a in Area.entries) { val h = HEROES[0]; val all = (0 until a.size).map { a.put(h, it) }; assertEquals(a.size, all.toSet().size); all.forEachIndexed { i, q -> assertEquals(i, a.of(q)); assertTrue(a.spoken(i).length > 2) }; for (i in 0 until a.colors) assertEquals(i, a.color(a.paint(h, i))) }
        for (t in Tab.entries) for (i in 0 until t.size) assertEquals(i, t.of(t.put(Panel(), i)))
    }
    @Test fun theDiceShowsEverythingSoonerOrLater() {
        val all = (1..600).map { random(Hero.blank(3), it) }; assertTrue(all.toSet().size > 590); assertEquals(all[4], random(Hero.blank(3), 5))
        for (a in Area.entries) { val seen = all.map { a.of(it) }.toSet(); val never = (0 until a.size) - seen; assertTrue("$a: $never", never.size <= if (a == Area.EMBLEM) 2 else if (a == Area.NAME) 3 else 1) }
        assertTrue("Umhang und Anzug sind immer verschieden", all.all { it.color != it.second })
    }
    @Test fun theOwnSignIsMirrored() { val d = cell(1, 2); assertTrue(d.painted(1, 2) && d.painted(2 * HALF - 2, 2)); assertFalse(d.painted(2, 2)); assertEquals(HALF * LINES, (0 until HALF).flatMap { c -> (0 until LINES).map { cell(c, it) } }.toSet().size) }

    // --- Sätze ---

    /** Jeder Satz, der überhaupt entstehen kann: kurz, vollständig, und nie ein verlorenes Loch. */
    @Test fun everySentenceIsWhole() {
        for (d in Deed.entries) for (g in Guest.entries) for (m in Mood.entries) for (q in Prop.entries) for (w in Power.entries) for (two in listOf(false, true)) {
            val lead = HEROES[0].copy(power = w); val f = Film(1, if (two) listOf(lead, HEROES[1]) else listOf(lead), List(FEWEST) { Panel(Place.entries[(g.ordinal + it) % 8], Light.entries[(m.ordinal + it) % 4], g, m, q, d) })
            for (t in tell(f)) for (s in listOf(t.opening, t.action)) {
                assertTrue("$d $g: $s", s.isEmpty() || s.last() in ".!?" && "  " !in s && "null" !in s && s[0].isUpperCase()); assertFalse(s, Regex("\\b(der der|die die|das das)\\b").containsMatchIn(s))
                assertTrue("Zu lang: $s", s.split('.', '!', '?', ':').all { it.length <= 90 }); assertFalse(s, 'ß' in s)
            }
            assertTrue(f.title.isNotBlank())
        }
    }
    @Test fun openingsAreAllDifferentAndReady() { assertEquals(OPENINGS.size, OPENINGS.toSet().size); assertTrue(OPENINGS.all { it.deed != null }); assertTrue(Place.entries.all { p -> OPENINGS.any { it.place == p } }) }
    @Test fun surprisesAreAlwaysPlayable() { val f = FILMS[1]; val all = (1..80).flatMap { t -> f.panels.indices.map { surprise(f, it, t) } }; assertTrue(all.all { it.deed != null }); assertTrue(all.toSet().size > 100); assertNotNull(tell(f.copy(panels = all.take(4)))) }

    // --- Schauspiel ---

    /** Alle Taten mit allen Gästen, Gefühlen und Kräften: Niemand verlässt die Bühne, niemand springt von einem Bild zum nächsten. */
    @Test fun nobodyJumpsOrLeavesTheStage() {
        val f = Frame(); val x = FloatArray(6); val y = FloatArray(6); var worst = 0f; var where = ""; val arms = FloatArray(15); val wasOff = BooleanArray(5); var sharp = 0f; var corner = ""; var things = List(12) { 0f }; val thingOn = BooleanArray(3); var cover = false; var perch = false
        for (d in Deed.entries) for (g in listOf(Guest.HEDGEHOG, Guest.TROLL, Guest.MUDDLE)) for (m in Mood.entries) for (w in listOf(Power.WIND, Power.PLANTS, Power.RAINBOW)) for (calm in listOf(false, true)) {
            val p = Panel(Place.ROOFS, Light.DAY, g, m, Prop.KEY, d); val act = 150f; x.fill(Float.NaN); wasOff.fill(true)
            for (t in 0..(150 + 460)) { play(p, w, true, true, t.toFloat(), act, calm, f)
                val who = listOf(f.hero, f.friend, f.pet, f.guest, f.muddle)
                who.forEachIndexed { i, o -> if (!o.on) { wasOff[i] = true; x[i] = Float.NaN; return@forEachIndexed }
                    // Der Kuddelmuddel wirbelt erst herein, wenn alles andere schon da ist.
                    if (t > if (i == 4) 215 else 130) assertTrue("$d $g $m $i bei $t: ${o.x}/${o.y}", o.x in .2f..15.8f && o.y in -.6f..7.6f)
                    if (!x[i].isNaN()) { val jump = maxOf(abs(o.x - x[i]), abs(o.y - y[i])); if (jump > worst) { worst = jump; where = "$d $g $m $w $i bei $t" } }; x[i] = o.x; y[i] = o.y
                    val turn = maxOf(abs(o.armL - arms[i * 3]), abs(o.armR - arms[i * 3 + 1]), abs(o.tilt - arms[i * 3 + 2])); if (!wasOff[i] && turn > sharp) { sharp = turn; corner = "$d $g $m $w $calm $i bei $t" }; wasOff[i] = false; arms[i * 3] = o.armL; arms[i * 3 + 1] = o.armR; arms[i * 3 + 2] = o.tilt }
                // Auch Dinge und Kulissen tauchen nie plötzlich auf. Nur was gesucht wird, wartet unsichtbar hinter seinem Versteck.
                val now = f.things.flatMap { q -> if (q.on) listOf(q.x, q.y, q.size * minOf(q.alpha * 2, 1f), q.alpha) else listOf(0f, 0f, 0f, 0f) }; if (t > 0 && f.things.indices.all { f.things[it].on == thingOn[it] }) for (i in now.indices) { val jump = abs(now[i] - things[i]); if (jump > worst) { worst = jump; where = "$d $g $m $w Ding ${i / 4}/${i % 4} bei $t" } }
                things = now; if (t == 0) { cover = f.cover; perch = f.perch } else { assertEquals("$d Kulisse bei $t", cover, f.cover); assertEquals("$d Kulisse bei $t", perch, f.perch) }
                f.things.forEachIndexed { i, q -> if (t > 0 && q.on != thingOn[i]) assertTrue("$d Ding $i erscheint plötzlich bei $t", !q.on || d == Deed.SEARCH && abs(q.x - 12.9f) < .1f && q.size < .52f || q.alpha < .15f || q.size < .15f || q.x > 15f); thingOn[i] = q.on }
            }
        }
        assertTrue("$worst: $where", worst < .22f); assertTrue("Ein Arm oder der Kopf zuckt um $sharp Grad: $corner", sharp < 14f)
    }
    @Test fun theSameMomentAlwaysLooksTheSame() { val a = Frame(); val b = Frame(); for (t in 0..500 step 37) { play(OPENINGS[0], Power.WIND, true, true, 999f, 100f, false, b); play(OPENINGS[0], Power.WIND, true, true, t.toFloat(), 100f, false, a); play(OPENINGS[0], Power.WIND, true, true, t.toFloat(), 100f, false, b); assertEquals(a.guest.x, b.guest.x); assertEquals(a.hero.armR, b.hero.armR); assertEquals(a.flow, b.flow) } }

    // --- Vorstellung ---

    @Test fun everyFilmComesToItsEnd() {
        for (f in FILMS) { val said = ArrayList<String>(); val tones = ArrayList<Tone>(); val s = Show(f, said::add, tones::add); var n = 0; while (s.act != Act.DONE && n < 20_000) { s.step(); n++ }
            assertEquals(Act.DONE, s.act); assertTrue("${n / 60} Sekunden", n / 60 in 30..100); assertTrue(said.first() == "Film ab!" && said.last() == "Das war dein Film."); assertTrue(said.size >= 2 * f.told.size); assertTrue("Wenige leise Töne", tones.size <= 6 + 3 * f.told.size) }
        assertNotEquals(FILMS[0].title, FILMS[1].title)
    }
    @Test fun aSlowDeviceWaitsInsteadOfStuttering() { val s = Show(FILMS[0], { }, { }); s.hold = true; repeat(2000) { s.step() }; assertEquals(Act.NEAR, s.act); s.hold = false; repeat(80) { s.step() }; assertEquals(Act.PLAY, s.act) }
    @Test fun emptySheetsAreSkipped() { val f = FILMS[0].copy(panels = listOf(Panel(), FILMS[0].panels[0], Panel())); val s = Show(f, { }, { }); var n = 0; while (s.act != Act.DONE && n++ < 9000) s.step(); assertEquals(Act.DONE, s.act); assertEquals(1, tell(f).size) }

    /** Zwölf neue Filme fangen zwölfmal anders an; der dreizehnte ist wieder wie der erste. */
    @Test fun twelveFilmsBeginDifferently() {
        val p = Play(FakeShelf(State(World(HEROES), Desk())), FakeEars(), false, Page.FILMS.name)
        val first = List(13) { n -> p.press(Id(Btn.NEW)); assertEquals(Page.COMIC, p.page); assertEquals(n + 1, p.film!!.id); val start = p.film!!.panels; assertEquals(FEWEST, start.size); assertTrue("Die anderen Blätter sind leer und am selben Ort", start.drop(1).all { it.deed == null && it.place == start[0].place })
            p.press(Id(Btn.TAB, Tab.MOOD.ordinal)); p.press(Id(Btn.OPTION, (start[0].mood.ordinal + 1) % Mood.entries.size)); p.press(Id(Btn.HOME)); p.press(Id(Btn.SHELF)); start[0] }
        assertEquals(OPENINGS, first.take(12)); assertEquals(12, first.take(12).toSet().size); assertEquals(first[0], first[12]); assertEquals(13, p.world.films.size)
    }
}
