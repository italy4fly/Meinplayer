package app.meinplayer.heldenkino

import android.graphics.Bitmap
import android.graphics.Canvas
import app.meinplayer.spiel.Baker
import app.meinplayer.spiel.Key
import app.meinplayer.spiel.Time
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Was ungeduldige Kinder, drehende Bildschirme und lange Abende aus dem Spiel herausholen. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34])
class ReviewTest {
    private val shelf = FakeShelf(); private val ears = FakeEars(); private var time = Time.ENOUGH
    private fun play(state: State = FULL) = Play(shelf.also { it.state = state }, ears, false, allowance = { time })
    private fun Play.go(k: Btn, n: Int = 0) { assertTrue("$k $n fehlt auf $page", spots().any { it.id == Id(k, n) }); tap(Id(k, n)) }
    private fun Play.wait(n: Int) = repeat(n) { step() }
    @Before fun sync() { Baker.direct = true }
    @After fun back() { Baker.direct = false }

    /** Wer das Fold mitten im Film aufklappt, bekommt eine neue Bühne; auch dort muss es weitergehen, in jedem Teil und bei jedem Bild. */
    @Test fun aFilmGoesOnAfterUnfolding() {
        for (act in Act.entries - Act.DONE) for (at in if (act in setOf(Act.NEAR, Act.PLAY, Act.FAR)) 0..3 else if (act == Act.OPEN) 0..0 else 3..3) {
            val show = Show(FILMS[1], { }, { }); val c = Canvas(Bitmap.createBitmap(320, 200, Bitmap.Config.ARGB_8888)); val before = Cine(show, 320f, 200f, 1f, false, Baker()); var n = 0
            while (show.at != at || show.act != act || show.tick < 20) { show.step(); before.draw(c, show, 0f); assertTrue(n++ < 9000) }
            val after = Cine(show, 320f, 200f, 1f, false, Baker()); n = 0
            while (show.act != Act.DONE && n++ < 9000) { show.step(); after.draw(c, show, 0f); assertFalse("Bild $at, $act: Die Bühne bleibt stehen", show.hold) }
            assertEquals("Bild $at, $act", Act.DONE, show.act)
        }
    }

    /** Am Feierabend darf ein Film zu Ende laufen, aber nicht immer wieder von vorn. */
    @Test fun filmsDoNotKeepTheEveningAwake() {
        val p = play(); p.go(Btn.START); p.go(Btn.SHELF); p.go(Btn.REEL); time = Time.OVER; p.wait(70); p.wait(FADE - 60); assertTrue(p.ending); p.go(Btn.WATCH); var shows = 1; var n = 0
        while (p.page != Page.NIGHT && n++ < 60 * 60 * 10) { p.step(); if (p.page == Page.POSTER && n % 7 == 0) { p.press(Id(Btn.WATCH)); if (p.page == Page.SHOW) shows++ } }
        assertEquals(Page.NIGHT, p.page); assertEquals("Nur der eine Film wurde noch fertig geschaut", 1, shows); assertTrue(p.over)
    }
    /** Auch zwei gemütliche Tipps auf „Film ab“ starten den Film nur, und ein späterer hält ihn an. */
    @Test fun aSlowDoubleTapOnlyStartsTheFilm() {
        for (late in listOf(5, 20, 30)) { val p = play(); p.key(Key.LEFT); p.go(Btn.START); p.go(Btn.SHELF); p.go(Btn.REEL); p.go(Btn.WATCH); p.wait(late); p.key(Key.OK); assertFalse("Nach $late Schritten", p.paused); p.wait(40); p.key(Key.OK); assertTrue(p.paused) }
    }
    @Test fun aForgottenPauseEndsInTheNight() {
        val p = play(); p.go(Btn.START); p.go(Btn.SHELF); p.go(Btn.REEL); time = Time.OVER; p.wait(70); p.go(Btn.WATCH); p.wait(300); p.pause(); p.wait(FADE + 60 * 90); assertEquals(Page.NIGHT, p.page); assertTrue(p.over)
    }

    /** Wer auf einer Stelle herumhämmert, trifft abwechselnd „Weglegen“ und den nächsten Helden. Verloren geht dabei niemand. */
    @Test fun nobodyIsLostForGood() {
        val p = play(); p.go(Btn.START); p.go(Btn.WORKSHOP); repeat(4) { p.go(Btn.HERO); p.go(Btn.AWAY) }; assertTrue(p.world.heroes.isEmpty()); p.go(Btn.HOME)
        val q = play(shelf.state!!); q.go(Btn.START); q.press(Id(Btn.HOME)); q.press(Id(Btn.WORKSHOP)); if (q.page != Page.HEROES) { q.go(Btn.HOME) }
        val r = Play(shelf, ears, false, Page.HEROES.name); repeat(4) { r.go(Btn.UNDO) }; assertEquals("Alle sind aus den Ferien zurück", HEROES, r.world.heroes); assertTrue(r.spots().none { it.id.key == Btn.UNDO })
        r.go(Btn.HOME); r.go(Btn.SHELF); repeat(2) { r.go(Btn.REEL); r.go(Btn.AWAY) }; r.go(Btn.HOME); r.go(Btn.SHELF); repeat(2) { r.go(Btn.UNDO) }; assertEquals(FILMS, r.world.films)
    }
    @Test fun aNewHeroNeverGetsTheNumberOfOneOnHoliday() {
        val p = play(); p.go(Btn.START); p.go(Btn.WORKSHOP); p.go(Btn.HERO); assertEquals(4, p.hero.id); p.go(Btn.AWAY); p.go(Btn.NEW); assertEquals(5, p.hero.id)
    }

    /** Alles, was zur Geschichte gehört, ist im Bild auch ganz zu sehen: im Comic und am Ende des Films. */
    @Test fun theCameraCutsNobodyOff() {
        val f = Frame(); val bad = ArrayList<String>()
        for (d in Deed.entries) for (m in Mood.entries) for (two in listOf(false, true)) for (a in listOf(still(d, m), 340f)) {
            play(Panel(Place.ROOFS, Light.DAY, Guest.SHEEP, m, Prop.BALL, d), Power.WIND, two, true, 130 + a, 130f, false, f); val z = zoom(d, 130 + a, false)
            fun see(who: String, x: Float, half: Float) { val s = 8.2f + (x - 8.2f) * z; if (s - half * z < -.25f || s + half * z > 16.25f) bad += "$d $m $two $a: $who ${s - half * z}..${s + half * z}" }
            see("Held", f.hero.x, .8f); if (two) see("Zweiter", f.friend.x, .8f); see("Tier", f.pet.x, .45f); if (f.guest.on) see("Gast", f.guest.x, .9f); for (q in f.things) if (q.on) see("Ding", q.x, .5f * q.size)
        }
        assertTrue(bad.distinctBy { it.substringBefore(':') }.joinToString("\n"), bad.isEmpty())
    }

    @Test fun theGreetingIsRightForEveryGuest() {
        val said = Guest.entries.map { g -> tell(Film(1, listOf(HEROES[0]), List(3) { Panel(guest = g, deed = Deed.MEET) }))[0].action.substringAfter("Hallo, ") }
        assertTrue("$said", "kleiner Drache!" in said && "kleine Schnecke!" in said && "kleiner Krake!" in said && "Moosriese!" in said && "Huhn!" in said)
    }
    /** Einer hat einen Namen, zwei sind „die beiden Helden“, und wer es ist, wird vorher gesagt. */
    @Test fun oneHasANameTwoAreTheHeroes() {
        fun film(vararg cast: Hero, name: Panel) = Film(1, cast.toList(), List(3) { name })
        val gift = Panel(Place.WOOD, Light.DAY, Guest.SHEEP, Mood.HAPPY, Prop.CAKE, Deed.GIVE)
        assertEquals("Sonnenflitz hat ein Geschenk dabei. Schau, die Torte ist für dich! Danke, sagt das Schaf.", tell(film(HEROES[0], name = gift))[0].action); assertEquals("Hier spielt Sonnenflitz mit. Und das Schaf macht auch mit.", film(HEROES[0], name = gift).intro)
        assertEquals("Die beiden Helden haben ein Geschenk dabei. Schau, die Torte ist für dich! Danke, sagt das Schaf.", tell(film(HEROES[0], HEROES[2], name = gift))[0].action); assertEquals("Hier spielt Sonnenflitz mit. Auch Wellentanz ist dabei. Und das Schaf macht auch mit.", film(HEROES[0], HEROES[2], name = gift).intro)
        assertEquals("Hier spielt Sonnenflitz mit. Auch ein zweiter Held ist dabei. Und das Schaf macht auch mit.", film(HEROES[0], HEROES[2].copy(name = 0), name = gift).intro)
    }
    /** Mit Aufnahmen wartet der Film genau so lange, wie sie dauern. */
    @Test fun theFilmKnowsHowLongTheNarratorNeeds() {
        val slow = Show(FILMS[0], { }, { }, length = { 900 }); val quick = Show(FILMS[0], { }, { }, length = { 20 }); assertEquals(924, slow.beats[0].act); assertEquals(924 + 900 + 50, slow.beats[0].end); assertEquals(130, quick.beats[0].act); assertEquals("Zu sehen ist die Handlung immer ganz", 130 + ACTION + 50, quick.beats[0].end)
        val said = ArrayList<Pair<Int, String>>(); var n = 0; lateinit var s: Show; s = Show(FILMS[0], { said += n to it }, { }, length = { 400 }); while (s.act != Act.DONE) { s.step(); n++ }
        for ((a, b) in said.drop(1).dropLast(2).zipWithNext()) assertTrue("${a.second} | ${b.second}: ${b.first - a.first}", b.first - a.first >= 398)
    }
    @Test fun threeCarryTogether() = assertEquals("Die beiden Helden packen mit an. Zusammen geht es. Hau ruck!", tell(Film(1, listOf(HEROES[0], HEROES[2]), List(3) { Panel(guest = Guest.SHEEP, prop = Prop.BALL, deed = Deed.CARRY) }))[0].action)

    /** Eine Datei, die mitten im Film steht oder in der Nacht, führt nie auf eine leere Seite. */
    @Test fun everyStoredPageOpensSomethingToDo() { for (page in Page.entries) { val p = play(State(World(HEROES, FILMS), Desk(page, 2, 1))); p.go(Btn.START); assertTrue("$page", p.spots().isNotEmpty()) } }

    /** Angestaute Kacheln halten den Helden auf dem Podest nicht auf. */
    @Test fun theHeroComesBeforeTheTiles() {
        Baker.direct = false; val b = Baker(); val done = java.util.Collections.synchronizedList(ArrayList<String>()); val gate = java.util.concurrent.CountDownLatch(1)
        b.bake({ gate.await() }) { }; for (i in 0..5) b.get("Kachel $i") { done += "Kachel $i"; i }; b.bake({ done += "Held" }) { }; gate.countDown()
        val end = System.currentTimeMillis() + 5000; while (done.size < 7 && System.currentTimeMillis() < end) Thread.sleep(5); assertEquals(listOf("Held") + (0..5).map { "Kachel $it" }, done.toList()); b.close()
    }
    /** Eine langsame Stimme darf ausreden, aber nicht den ganzen Abend. */
    @Test fun aSlowVoiceMayFinish() {
        var talking = true; val s = Show(FILMS[0], { }, { }) { talking }; val end = s.beats[0].end; while (s.act != Act.PLAY) s.step(); repeat(end + 100) { s.step() }; assertEquals(Act.PLAY, s.act); talking = false; repeat(12) { s.step() }; assertEquals(Act.FAR, s.act)
        val t = Show(FILMS[0], { }, { }) { true }; var n = 0; while (t.act != Act.DONE && n++ < 12_000) t.step(); assertEquals(Act.DONE, t.act)
    }
    @Test fun leavingTheAppPausesTheFilmAndItsSentenceComesAgain() {
        val p = play(); p.go(Btn.START); p.go(Btn.SHELF); p.go(Btn.REEL); p.go(Btn.WATCH); while (p.show!!.act != Act.PLAY || p.show!!.tick < 60) p.step(); val words = p.show!!.words; p.hidden(); assertTrue(p.paused); ears.said.clear(); p.go(Btn.GO_ON); assertEquals(listOf(words), ears.said)
        p.go2(Page.POSTER); p.hidden(); assertFalse(p.paused)
    }
    private fun Play.go2(page: Page) { var n = 0; while (this.page != page && n++ < 9000) step(); assertEquals(page, this.page) }
    /** Wer während der Ansage weggeht, hört danach noch einmal, wer mitspielt. Vorher ist nichts verpasst, und sie kommt nur einmal. */
    @Test fun theAnnouncementComesAgain() {
        for (at in listOf(60, 115, 180, 999)) {
            val p = play(); p.go(Btn.START); p.go(Btn.SHELF); p.go(Btn.REEL); p.go(Btn.WATCH); if (at == 999) { while (p.show!!.act == Act.OPEN) p.step(); p.wait(20); assertEquals(Act.NEAR, p.show!!.act) } else { p.wait(at); assertEquals(Act.OPEN, p.show!!.act) }; val intro = p.film!!.intro; p.hidden(); ears.said.clear(); p.go(Btn.GO_ON); while (p.show!!.act != Act.PLAY) p.step()
            assertEquals("Weg bei Schritt $at", listOf(intro), ears.said)
        }
    }
    /** Der Satz vom Feierabend liegt oben über den Knöpfen; wer weiterspielt, bekommt sie bald zurück. */
    @Test fun theEveningNoteMakesRoom() {
        val p = play(); p.go(Btn.START); p.go(Btn.WORKSHOP); time = Time.SOON; p.wait(70); time = Time.ENOUGH; assertTrue(p.words != null); p.heard(); assertTrue("Einen Augenblick sieht man ihn immer", p.words != null); p.wait(150); p.key(app.meinplayer.spiel.Key.LEFT); assertEquals(null, p.words)
    }

    /** Wildes Tippen, Drücken, Weglegen, Weggehen und Wiederkommen: immer gibt es etwas zu tun, nichts geht verloren, und jeder Abend endet. */
    @Test fun anImpatientChildNeverGetsStuck() {
        for (seed in 1..40) {
            val r = java.util.Random(seed.toLong()); time = Time.ENOUGH; var p = play(if (seed % 2 == 0) FULL else State(World(), Desk()))
            repeat(500) {
                when (r.nextInt(12)) {
                    0 -> p.back(); 1 -> { p.key(app.meinplayer.spiel.Key.entries[r.nextInt(5)]) }
                    2 -> p.hidden(); 3 -> if (r.nextInt(8) == 0) p = Play(shelf, ears, false, allowance = { time })
                    else -> { val all = p.spots(); assertTrue("Saat $seed: ${p.page} ist leer", all.isNotEmpty() || p.page == Page.NIGHT || p.page == Page.SHOW); if (all.isNotEmpty()) p.press(all[r.nextInt(all.size)].id) }
                }
                p.wait(r.nextInt(40)); val s = shelf.state
                if (s != null) assertEquals("Saat $seed: Die Datei kennt alles", write(s), read(write(s))?.let(::write))
            }
            if (p.page != Page.NIGHT) { if (p.page == Page.HELLO) p.press(Id(Btn.START)); time = Time.OVER; var n = 0; while (p.page != Page.NIGHT && n++ < 60 * 60 * 8) p.step(); assertEquals("Saat $seed", Page.NIGHT, p.page) }
        }
    }
}
