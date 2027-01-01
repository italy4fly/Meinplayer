package app.meinplayer.v4

import android.app.Activity
import android.os.SystemClock
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.onAllNodesWithText
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import app.meinplayer.klotzhafen.Phase
import app.meinplayer.klotzhafen.Tile
import app.meinplayer.spiel.GameActivity
import app.meinplayer.spielen.KlotzhafenActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File

/** Hinein, hinaus und was geschieht, wenn sich in der Zwischenzeit etwas geändert hat. */
@Config(sdk = [35], qualifiers = OUTSIDE)
class GameDoorsTest : ToyRobot() {
    private fun hafen(of: String = kid) = File(ui.activity.filesDir, "spielen/klotzhafen-$of.txt")
    private fun Activity.back() = (this as androidx.activity.ComponentActivity).onBackPressedDispatcher.onBackPressed()

    /** Fertig, wecken, wieder fertig, und zweimal schnell Zurück: Die Gutenacht ist trotzdem zu sehen. Ohne Zeit weckt niemand mehr. */
    @Test fun finishWakeAndOutAgain() { family(); for (t in FOUR) door(t); spent(20 * 60); for (t in FIVE) late(t) }
    private fun <A : GameActivity<*, *, *>> door(t: Toy<A>) = t.open { onActivity { a ->
        t.start(a); t.calm(a); t.finish(a); assertTrue(t.id, t.night(a)); assertFalse(t.over(a)); t.play(a, 2, hands = false); t.wake(a); assertFalse("${t.id} ist wieder wach", t.night(a)); t.play(a, 1)
        t.finish(a); assertTrue(t.night(a)); repeat(2) { a.back() }; assertFalse("${t.id}: So schnell nicht", a.play.closed); t.play(a, 2, hands = false); assertTrue(t.night(a)); a.back(); assertTrue(t.id, a.play.closed)
    }; frames(); onActivity { assertTrue("${t.id} geht zu", it.isFinishing) } }
    private fun <A : GameActivity<*, *, *>> late(t: Toy<A>) = t.open { onActivity { a ->
        assertTrue(t.id, t.night(a) && t.over(a)); t.wake(a); assertTrue(t.night(a)); repeat(2) { a.back() }; assertFalse(t.id, a.play.closed); pass(1_600); t.play(a, 2, hands = false); a.back(); assertTrue(t.id, a.play.closed)
    } }

    /**
     * Das Spiel liegt in den letzten Apps, und inzwischen ändert sich etwas, meist auf einem anderen Gerät.
     * @param back was geschieht, wenn das Kind einfach zurückkommt  @param closes ob es zu ist, wenn Android die Seite neu aufbauen muss  @param rebuilt was sonst auf der neu aufgebauten Seite gilt
     */
    private fun changed(closes: Boolean = true, back: (KlotzhafenActivity) -> Unit = { }, rebuilt: (KlotzhafenActivity) -> Unit = { }, what: () -> Unit) {
        family()
        HARBOUR.open {
            onActivity { a -> a.play.press(Tile.START); a.play.touch(4, 0) }; moveToState(Lifecycle.State.CREATED); quiet("gesichert") { hafen().exists() }; val before = hafen().readText(); val used = room.time.of(kid).used
            act(what); pass(1_000); assertEquals("Im Hintergrund verbraucht es nichts", used, room.time.of(kid).used); moveToState(Lifecycle.State.RESUMED); onActivity(back); frames(5); recreate(); if (closes) { var shut = false; if (state == Lifecycle.State.DESTROYED) shut = true else onActivity { shut = it.isFinishing }; assertTrue("Das Spiel geht zu", shut) } else onActivity(rebuilt)
            pass(1_000); if (kid in graph.user.family.value.children.map { it.id }) assertEquals("Der Stand ist unberührt", before, hafen().readText())
        }
    }
    private fun gone(t: Toy<*>) { ActivityScenario.launch(t.page).use { assertEquals(Lifecycle.State.DESTROYED, it.state) } }
    /** Ohne Spielzeit wird es im offenen Spiel sofort Abend, und danach geht es nicht mehr auf. */
    @Test fun noMorePlaying() { changed(back = { a -> HARBOUR.play(a, 2); assertTrue(a.play.ending) }) { room.time.limit(kid, 0) }; gone(HARBOUR) }
    @Test fun theGameIsHidden() { changed { room.time.show(kid, "klotzhafen", false) }; gone(HARBOUR); CINEMA.open { onActivity { assertFalse("Nur dieses", it.isFinishing) } } }
    /** Baut Android die Seite beim anderen Kind neu auf, ist es dessen Hafen und nie der fremde. */
    @Test fun anotherChild() {
        lateinit var other: String
        changed(closes = false, rebuilt = { a ->
            assertTrue("Auf der neu aufgebauten Seite steht nichts vom ersten Kind", a.play.town.pieces.isEmpty()); if (a.play.phase == Phase.HELLO) a.play.press(Tile.START); a.play.touch(8, 0); assertEquals(8, a.play.town.pieces.single().x)
        }) { other = graph.user.addProfile("Mia", 4, child = true); graph.switchProfile(other) }
        quiet("gesichert beim zweiten Kind") { hafen(other).exists() && hafen(other).readText() != hafen().readText() }
        HARBOUR.open { onActivity { a -> assertEquals("Jedes Kind hat seinen eigenen Hafen", 8, a.play.town.pieces.single().x) } }; act { graph.switchProfile(kid) }; HARBOUR.open { onActivity { a -> assertEquals(4, a.play.town.pieces.single().x) } }
    }
    /** Ein gelöschtes Profil nimmt sein Spiel mit, auch das, was noch in den letzten Apps liegt. Sonst läge nach dem nächsten Zug wieder ein Stand da. */
    @Test fun theProfileIsGone() {
        family(); HARBOUR.open {
            lateinit var page: KlotzhafenActivity; onActivity { a -> page = a; a.play.press(Tile.START); a.play.touch(4, 0) }; moveToState(Lifecycle.State.CREATED); quiet("gesichert") { hafen().exists() }
            act { graph.switchProfile(parent) }; pass(1_000); assertTrue("Ein Wechsel allein nimmt nichts weg", hafen().exists()); act { graph.user.removeProfile(kid) }; quiet("Das Spiel geht zu") { page.isFinishing }; quiet("aufgeräumt") { !hafen().exists() }
        }
        pass(2_000); assertFalse("Und es kommt auch nichts zurück", hafen().exists())
    }

    /** Die Seite blieb in der Nacht liegen. Um vier Uhr früh beginnt ein neuer Tag. */
    @Test fun inTheMorningItCanBeWokenAgain() {
        family(); for (t in FIVE) { spent((room.time.of(kid).left / 1000).toInt()); night(t) }
    }
    private fun <A : GameActivity<*, *, *>> night(t: Toy<A>) {
        t.open {
            onActivity { assertTrue(t.id, t.night(it) && t.over(it)) }; moveToState(Lifecycle.State.CREATED); morning(); moveToState(Lifecycle.State.RESUMED)
            onActivity { a -> assertFalse("${t.id}: Der neue Tag", t.over(a)); assertTrue("Geweckt wird es erst vom Kind", t.night(a)); t.wake(a); assertFalse(t.id, t.night(a)) }
        }
        spent((room.time.of(kid).left / 1000).toInt())
        // Und wer sie die ganze Nacht offen liess, findet beim nächsten Öffnen die volle Zeit.
        t.open { onActivity { assertTrue(t.over(it)) }; morning(); pass(100); onActivity { a -> t.play(a, 2, hands = false); t.close(a); assertTrue(t.id, a.play.closed) } }
        assertEquals(20 * 60_000L, room.time.of(kid).left); t.open { onActivity { assertFalse(t.id, t.night(it)) } }
    }
    private fun morning() { SystemClock.setCurrentTimeMillis(System.currentTimeMillis()); org.robolectric.shadows.ShadowSystemClock.advanceBy(java.time.Duration.ofHours(24)) }

    /** Eine falsche PIN führt in der Sternenreise nirgends hin, und Zurück führt wieder ins Spiel. */
    @Test fun aWrongPinOnTheJourney() {
        family(); ui.activityRule.scenario.moveToState(Lifecycle.State.CREATED); val s = androidx.test.core.app.ActivityScenario.launch(app.meinplayer.spielen.SternenreiseActivity::class.java); s.onActivity { it.play.askParents() }; waitFor("Eltern-PIN"); typePin("1111"); ui.waitForIdle()
        s.onActivity { assertTrue("Noch immer wird gefragt", it.play.asking) }; waitFor("Eltern-PIN"); androidx.test.espresso.Espresso.pressBack(); ui.waitForIdle()
        until { var open = true; s.onActivity { open = it.play.asking }; !open }; ui.onAllNodesWithText("Eltern-PIN").assertCountEquals(0); s.onActivity { assertEquals("home", it.play.where); assertFalse(it.play.closed) }; s.close()
    }
    /** Ohne PIN schützt auch in MeinPlayer nichts. Dann genügt das lange Drücken in der Seite. */
    @Test fun withoutAPinTheJourneyAsksNothing() {
        family(); val f = graph.user; val set = f.javaClass.declaredMethods.first { it.name == "commit" && it.parameterCount == 2 }.apply { isAccessible = true }; ui.runOnUiThread { set.invoke(f, true, { x: app.meinplayer.data.Family -> x.copy(pin = null) }) }; ui.waitForIdle()
        androidx.test.core.app.ActivityScenario.launch(app.meinplayer.spielen.SternenreiseActivity::class.java).use { s ->
            fun web(v: android.view.View): android.webkit.WebView? = if (v is android.webkit.WebView) v else if (v is android.view.ViewGroup) (0 until v.childCount).firstNotNullOfOrNull { web(v.getChildAt(it)) } else null
            s.onActivity { a -> web(a.window.decorView)!!.let { w -> shadowOf(w).webViewClient.onPageFinished(w, "") }; a.play.askParents() }; ui.waitForIdle(); ui.onAllNodesWithText("Eltern-PIN").assertCountEquals(0)
            s.onActivity { a -> assertFalse(a.play.asking); assertTrue("Die Seite der Eltern geht auf", "__parents" in shadowOf(web(a.window.decorView)!!).lastEvaluatedJavascript) }
        }
    }
}
