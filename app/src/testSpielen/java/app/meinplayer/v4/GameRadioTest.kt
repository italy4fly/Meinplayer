package app.meinplayer.v4

import android.view.View
import android.view.ViewGroup
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.performClick
import androidx.lifecycle.Lifecycle
import app.meinplayer.inselretter.Btn
import app.meinplayer.inselretter.Go
import app.meinplayer.inselretter.Id
import app.meinplayer.inselretter.Mode
import app.meinplayer.inselretter.Page
import app.meinplayer.klotzhafen.Phase
import app.meinplayer.klotzhafen.Top
import app.meinplayer.spiel.GameActivity
import app.meinplayer.spiel.Tune
import app.meinplayer.spielen.STATIONS
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.robolectric.annotation.Config

/** Das Kinderradio im Spiel: Jeder sichtbare Knopf wirkt, und es läuft genau so lange, wie jemand da ist. */
@Config(sdk = [35], qualifiers = OUTSIDE)
class GameRadioTest : ToyRobot() {
    private val radio get() = room.radio
    private val tune get() = radio.tune.value
    private fun on() { act { radio.tap(STATIONS[0]) }; quiet("Radio") { tune == Tune.PLAYING && ear.loud == 1f } }
    private fun click(name: String) { ui.onAllNodesWithContentDescription(name).onLast().performClick(); pass(50) }

    /** Die Sternenreise geht auch nach der Spielzeit noch, das Radio schläft dann aber: Sein Knopf ist nicht da, statt nichts zu tun. */
    @Test fun noRadioButtonWithoutEffect() {
        family(); act { room.time.count(kid, "sternenreise", false) }; val next = radio.dial.value!!.next
        JOURNEY.open { frames(); click("Radio an"); quiet("Solange Zeit ist, wirkt er") { ear.now == STATIONS[0] }; click(next); quiet("Und der für die Sender auch") { ear.now == STATIONS[1] }; frames(5); click("Radio aus"); quiet("aus") { ear.now == null } }
        spent(20 * 60)
        JOURNEY.open { frames(); onActivity { assertFalse(it.play.night); assertTrue(it.play.quiet) }; assertEquals(0, count("Radio an") + count("Radio aus")); for (s in STATIONS) assertEquals(s.name, 0, count(s.name)) }
        act { room.time.tenMore(kid) }; JOURNEY.open { frames(); click("Radio an"); quiet("Nach der Zugabe wirkt er wieder") { ear.now != null } }
    }

    /** Wer spielt, ist noch da, auch wenn das Spiel nicht zur Spielzeit zählt. Schläft jemand dabei ein, ist nach einer Stunde Schluss. */
    @Test fun theRadioStaysWhileAFreeGameIsPlayed() {
        family(); act { room.time.count(kid, "sternenreise", false) }; on()
        JOURNEY.open {
            fun minutes(n: Int, hands: Boolean) = repeat(n * 2) { onActivity { a -> if (hands) a.play.touch(); repeat(30) { a.play.second() } }; pass(30_000) }
            minutes(61, hands = true); assertEquals(Tune.PLAYING, tune); assertEquals("Verbraucht ist dafür nichts", 0L, room.time.of(kid).used)
            minutes(58, hands = false); assertEquals("Noch keine Stunde allein", Tune.PLAYING, tune); minutes(6, hands = false); assertEquals(Tune.OFF, tune); assertNull(ear.now)
        }
        assertEquals("Und gesucht hat es unterwegs nie", 1, ear.starts)
    }

    @Test fun onAndOffOnEveryQuietPageOfTheIsles() {
        family()
        ISLES.open {
            fun go(b: Btn, n: Int = 0) = onActivity { it.play.press(Id(b, n)) }
            fun works(where: String) { frames(); click("Radio an"); quiet("$where an") { ear.now != null && tune == Tune.PLAYING }; frames(5); click("Radio aus"); quiet("$where aus") { ear.now == null }; frames(5); click("Radio an"); quiet("$where wieder an") { ear.now != null }; frames(5); click("Radio aus"); quiet("$where") { ear.now == null } }
            works("Start"); onActivity { ISLES.start(it); assertEquals(Page.HOME, it.play.page) }; works("Heimatinsel"); go(Btn.SEA); works("Karte"); go(Btn.HOME); go(Btn.MOON); works("Menü"); go(Btn.GO_ON); go(Btn.SHELF); frames(); onActivity { assertEquals(Page.BUILD, it.play.page) }
            var quiet = false; onActivity { quiet = it.play.quiet }; if (quiet) works("Malen") else assertEquals("Wo kein Platz ist, steht auch keiner", 0, count("Radio an"))
            go(Btn.HOME); go(Btn.SEA); go(Btn.MISSION); go(Btn.CHECK); repeat(2) { go(Btn.ARROW, Go.RIGHT.ordinal) }; go(Btn.GO); onActivity { assertEquals(Mode.DRIVE, it.play.mode) }; frames(); assertEquals("Während der Fahrt ist keiner da", 0, count("Radio an"))
        }
    }

    @Test fun onAndOffInTheMenuOfTheHarbour() {
        family(); on()
        HARBOUR.open {
            onActivity { HARBOUR.start(it) }; frames(); assertEquals("Beim Bauen gehört das Bild den Steinen", 0, count("Radio aus")); onActivity { it.play.press(Top.MOON) }; frames()
            click("Radio aus"); quiet("aus") { ear.now == null }; frames(5); click("Radio an"); quiet("an") { tune == Tune.PLAYING }; frames(5); val next = radio.dial.value!!.next; click(next); quiet("weiter") { ear.now?.name == next }
            onActivity { assertEquals("Das Spiel merkt nichts davon", Phase.MENU, it.play.phase); it.play.back() }; frames(); assertEquals(Tune.PLAYING, tune)
        }
        assertEquals("Und auf der Seite spielt es weiter", Tune.PLAYING, tune)
    }

    private fun awake(v: View = ui.activity.window.decorView): Boolean = v.keepScreenOn || v is ViewGroup && (0 until v.childCount).any { awake(v.getChildAt(it)) }
    /** Der Bildschirm bleibt nur an, solange Musik spielt. Geht er aus, ist es auch im Spiel still und beginnt danach nicht von selbst. */
    @Test fun theScreenStaysOnOnlyWhileItPlays() {
        family(); tap("Spielen"); waitFor("Bau dir"); assertFalse(awake()); act { radio.toggle() }; until { tune == Tune.PLAYING }; ui.waitForIdle(); assertTrue(awake()); act { radio.toggle() }; ui.waitForIdle(); assertFalse(awake()); until { ear.now == null }
        on(); HARBOUR.open { moveToState(Lifecycle.State.CREATED); ui.activityRule.scenario.moveToState(Lifecycle.State.CREATED); quiet("Bildschirm aus") { ear.now == null }; assertEquals(Tune.OFF, tune); val n = ear.starts; moveToState(Lifecycle.State.RESUMED); pass(5_000); assertEquals(n, ear.starts) }
    }

    /** Ein stummes Spiel bleibt stumm, auch beim nächsten Mal. Das Radio geht das nichts an. */
    @Test fun aMutedGameLeavesTheRadioAlone() { german("eins"); family(); on(); for (t in FOUR) muted(t) }
    private fun <A : GameActivity<*, *, *>> muted(t: Toy<A>) {
        t.open { speaks(); onActivity { a -> t.start(a); assertTrue("${t.id} spricht", a.ears.speaking); t.sound!!(a); assertTrue(t.silent(a)); assertFalse(a.ears.speaking) }; quiet("wieder voll") { ear.loud == 1f } }
        ear.quietest = 1f
        t.open {
            speaks(); val before = org.robolectric.Shadows.shadowOf(spoken).lastSpokenText
            onActivity { a -> assertTrue("${t.id} weiss es noch", t.silent(a)); t.start(a); t.menu(a); t.play(a, 3); assertFalse(a.ears.speaking) }; pass(3_000)
            assertEquals("${t.id}: kein Satz", before, org.robolectric.Shadows.shadowOf(spoken).lastSpokenText); assertEquals("${t.id}: Das Radio wird nicht leiser", 1f, ear.quietest); assertEquals(Tune.PLAYING, tune)
        }
    }
}
