package app.meinplayer.v4

import androidx.lifecycle.Lifecycle
import app.meinplayer.heldenkino.Btn
import app.meinplayer.heldenkino.Id
import app.meinplayer.heldenkino.Page
import app.meinplayer.inselretter.Btn as IsleBtn
import app.meinplayer.inselretter.Go
import app.meinplayer.inselretter.Id as IsleId
import app.meinplayer.inselretter.Mode
import app.meinplayer.klotzhafen.Kind
import app.meinplayer.klotzhafen.Phase
import app.meinplayer.klotzhafen.Tile
import app.meinplayer.klotzhafen.Top
import app.meinplayer.spiel.GameActivity
import app.meinplayer.spiel.Tune
import app.meinplayer.spielen.HeldenkinoActivity
import app.meinplayer.spielen.InselretterActivity
import app.meinplayer.spielen.STATIONS
import app.meinplayer.spielen.WuerfelweltActivity
import app.meinplayer.wuerfelwelt.Btn as CubeBtn
import app.meinplayer.wuerfelwelt.Id as CubeId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.robolectric.annotation.Config

/** Der ganze Feierabend in der App, mit der echten Spielzeit und dem Radio daneben. */
@Config(sdk = [35], qualifiers = OUTSIDE)
class GameEveningTest : ToyRobot() {
    private val tune get() = room.radio.tune.value
    private fun buttons() = count("Radio aus") + count("Radio an")

    /**
     * Ansage, Dämmerung, Nacht, und die Karte schläft.
     * @param busy beginnt kurz vor der Nacht etwas, das fertig werden darf, und sagt, ob es noch läuft
     */
    private fun <A : GameActivity<*, *, *>> Toy<A>.evening(asleep: String, busy: (A) -> (() -> Boolean), after: (A) -> Unit = { }) {
        family(); act { room.radio.tap(STATIONS[0]) }; quiet("Radio") { tune == Tune.PLAYING }; spent(20 * 60 - 185)
        open {
            onActivity { a -> start(a); play(a, 4); assertNull(words(a)); calm(a) }; frames(); assertEquals("Auf der ruhigen Seite steht das Radio", 1, buttons())
            onActivity { a -> back(a); play(a, 3); assertEquals(soonWords, words(a)); assertFalse(a.play.ending); play(a, 170); assertFalse("Danach ist noch Zeit", a.play.ending); play(a, 10); assertTrue(a.play.ending); assertFalse(night(a)) }
            quiet("Das Radio geht mit schlafen") { tune == Tune.OFF }; assertNotNull("Es verklingt langsam", ear.now)
            onActivity { a -> calm(a) }; frames(); assertEquals("Und sein Knopf ist weg", 0, buttons())
            onActivity { a ->
                back(a); play(a, 33); assertFalse(night(a)); val runs = busy(a); assertTrue("Es läuft etwas", runs()); var n = 0
                while (runs() && n++ < 90) { assertFalse("Mitten darin wird niemand unterbrochen", night(a)); second(a) }; assertTrue("Und es wird fertig", n < 90); after(a)
                n = 0; while (!night(a) && n++ < 60) second(a); assertTrue(night(a)); assertTrue(over(a)); assertEquals(nightWords, words(a))
            }
            pass(41_000); assertNull("Jetzt ist es ganz still", ear.now); assertTrue("Höchstens eine Minute mehr", room.time.of(kid).used <= 21 * 60_000L)
            onActivity { a -> play(a, 2, hands = false); wake(a); assertTrue("Heute weckt es niemand mehr", night(a)); close(a); assertTrue(a.play.closed) }
        }
        card(asleep)
    }
    /** Von der ruhigen Seite wieder ins Spiel. */
    private fun back(a: GameActivity<*, *, *>) { if (a is app.meinplayer.spielen.KlotzhafenActivity && a.play.phase == Phase.MENU) a.play.press(Tile.GO_ON) }

    @Test fun inTheHarbourTheShipStillArrives() = HARBOUR.evening("Der Hafen schläft. Morgen geht es weiter.", { a -> a.play.choose(Kind.BOAT.ordinal + 1); a.play.touch(3, 0); assertEquals(1, a.play.town.pieces.size); { a.play.life.moving() } }) { assertEquals(1, it.play.town.pieces.size) }
    @Test fun inTheCinemaTheFilmGoesOnToItsPoster() = CINEMA.evening("Die Helden schlafen. Morgen geht es weiter.", { a -> a.film(); a.play.press(Id(Btn.ACTION)); assertEquals(Page.SHOW, a.play.page); { a.play.page == Page.SHOW } }) { a: HeldenkinoActivity -> assertEquals("Das Plakat darf man noch sehen", Page.POSTER, a.play.page); assertTrue(a.play.film!!.shown) }
    @Test fun onTheIslesTheRescueArrives() = ISLES.evening("Die Inseln schlafen. Morgen geht es weiter.", { a -> a.play.press(IsleId(IsleBtn.SEA)); a.play.press(IsleId(IsleBtn.MISSION, 0)); a.play.press(IsleId(IsleBtn.CHECK)); repeat(2) { a.play.press(IsleId(IsleBtn.ARROW, Go.RIGHT.ordinal)) }; a.play.press(IsleId(IsleBtn.GO)); { a.play.mode == Mode.DRIVE } }) { a: InselretterActivity -> assertEquals("Und das Tier freut sich noch", Mode.JOY, a.play.mode); assertEquals(listOf(0), a.play.world.done) }
    @Test fun inTheCubesTheWorkIsFinished() { var had = 0; CUBES.evening("Die Würfelwelt schläft. Morgen geht es weiter.", { a -> had = a.play.s.stock.size; a.play.press(CubeId(CubeBtn.SHOP)); a.play.press(CubeId(CubeBtn.STUFF, 0)); a.play.press(CubeId(CubeBtn.SAW)); if (a.play.work == null) { a.play.press(CubeId(CubeBtn.STUFF, 0)); a.play.press(CubeId(CubeBtn.OVEN)) }; { a.play.work != null } }) { a: WuerfelweltActivity -> assertTrue("Im Regal liegt etwas Neues", a.play.s.stock.size > had) } }
    @Test fun onTheJourneyTheTaskMayBeSolved() { var left = 30; JOURNEY.evening("Die Rakete schläft. Morgen geht es weiter.", { a -> a.play.at("aufgabe"); { left-- > 0 } }) { a -> assertFalse("Eine neue Aufgabe gibt es nicht mehr", a.play.more); a.play.at("abend") } }

    /** Das Menü war gerade offen, als es so weit war. Das nächste Spiel, oder dasselbe nach einem Neustart, sagt es trotzdem noch. */
    @Test fun theNextGameStillSaysIt() {
        family(); spent(17 * 60 - 10)
        HARBOUR.open { onActivity { a -> HARBOUR.start(a); HARBOUR.menu(a); HARBOUR.play(a, 20); assertNull("Hinter dem Menü sähe es niemand", a.play.words); a.play.press(Tile.DONE); HARBOUR.play(a, 2, hands = false); a.play.press(Tile.CLOSE); assertTrue(a.play.closed) } }
        CINEMA.open { onActivity { a -> CINEMA.start(a); CINEMA.play(a, 3); assertEquals(CINEMA.soonWords, a.play.words); CINEMA.play(a, 20); assertNull(a.play.words) } }
        ISLES.open { onActivity { a -> ISLES.start(a); ISLES.play(a, 5); assertNull("Einmal genügt", a.play.words) } }
        act { room.time.tenMore(kid) }; spent(7 * 60 - 10)
        CUBES.open { onActivity { a -> CUBES.start(a); CUBES.menu(a); CUBES.play(a, 20); assertNull(a.play.words) }; recreate(); onActivity { a -> assertEquals(app.meinplayer.wuerfelwelt.Page.WORLD, a.play.page); CUBES.play(a, 3); assertEquals(CUBES.soonWords, a.play.words) } }
    }

    /** Es wird schon dunkel, da geben die Eltern noch zehn Minuten. */
    @Test fun tenMoreMinutesAtDuskMakeItBrightAgain() {
        family(); for (t in FIVE) again(t)
    }
    private fun <A : GameActivity<*, *, *>> again(t: Toy<A>) {
        act { room.time.tenMore(kid) }
        spent(((room.time.of(kid).left - 65_000) / 1000).toInt())
        t.open {
            onActivity { a -> t.start(a); t.play(a, 75); assertTrue(t.id, a.play.ending); assertFalse(t.night(a)) }
            moveToState(Lifecycle.State.CREATED); act { room.time.tenMore(kid) }; moveToState(Lifecycle.State.RESUMED)
            onActivity { a -> assertFalse(t.id, a.play.ending); assertFalse(t.night(a)); t.play(a, 60); assertFalse("Und es bleibt hell", t.night(a)); assertNull(t.words(a)); t.calm(a) }
            frames(); assertEquals("${t.id}: Das Radio ist wieder da", 1, buttons()); act { room.radio.toggle() }; quiet("Radio") { tune == Tune.PLAYING }
            onActivity { a -> back(a); t.play(a, 5 * 60 + 55); assertNull(t.id, t.words(a)); t.play(a, 10); assertEquals("${t.id}: Der Satz kommt noch einmal", t.soonWords, t.words(a)) }
        }
        act { if (tune != Tune.OFF) room.radio.toggle() }; quiet("still") { ear.now == null }
    }
}
