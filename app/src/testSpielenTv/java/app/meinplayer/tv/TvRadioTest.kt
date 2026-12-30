package app.meinplayer.tv

import android.view.KeyEvent
import androidx.test.core.app.ActivityScenario
import app.meinplayer.Playroom
import app.meinplayer.spielen.HeldenkinoActivity
import com.github.takahirom.roborazzi.captureRoboImage
import app.meinplayer.spiel.Tune
import app.meinplayer.spielen.GameRoom
import app.meinplayer.spielen.KidsRadio
import app.meinplayer.spielen.Receiver
import app.meinplayer.spielen.STATIONS
import app.meinplayer.spielen.Sign
import app.meinplayer.spielen.Station
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource

/** Das Kinderradio am Fernseher, nur mit Tasten. */
class TvRadioTest : TvRobot() {
    private var now: Station? = null
    private lateinit var sign: (Sign) -> Unit
    private val before = KidsRadio.receiver
    @get:Rule(order = -1) val switch = object : ExternalResource() {
        override fun before() { Playroom.on = true; KidsRadio.receiver = { _, _, s -> sign = s; object : Receiver { override fun play(station: Station) { now = station; s(Sign.SOUND) }; override fun stop() { now = null }; override fun volume(to: Float) = Unit } } }
        override fun after() { Playroom.on = false; KidsRadio.receiver = before }
    }
    private val room get() = graph.playroom as GameRoom
    private lateinit var kid: String
    private fun family(child: Boolean = true) {
        login(); ui.runOnUiThread { kid = graph.user.addProfile("Mia", 3, child = true); graph.user.editProfile(kid) { it.copy(access = it.access.copy(confirmed = true)) } }; runBlocking { graph.pin.set("2580") }
        if (child) { ui.runOnUiThread { graph.switchProfile(kid) }; until("Profil") { graph.repository.library.value?.profileId == kid && focus().isNotEmpty() } }
    }
    private fun toPlay() { until("in der Leiste") { left(); "Mia" in focus() || focus().substringBefore(" ") in setOf("Start", "Suche", "Spielen", "Einstellungen") }; repeat(8) { if ("Spielen" !in focus()) down() }; ok(); focusOn("Klotzhafen") }

    @Test fun playsByRemoteAndNeverLosesTheFocus() {
        family(); toPlay(); pause(300); shot("radio-1-aus"); up(); focusOn("Radio an"); pause(300); shot("radio-2-fokus"); ok(); until("spielt") { room.radio.tune.value == Tune.PLAYING }; focusOn("Radio aus"); assertEquals(STATIONS[0], now); pause(400); shot("radio-3-spielt")
        right(); focusOn("Mini Flux"); right(); focusOn("Wolkenradio"); right(); up(2); focusOn("Wolkenradio"); ok(); until("anderer Sender") { now == STATIONS[1] }; see("Das Radio spielt."); pause(400); shot("radio-4-sender"); ok(); until("aus") { now == null }; assertTrue("Wolkenradio" in focus())
        down(); focusOn("Klotzhafen"); repeat(4) { up(); down() }; focusOn("Klotzhafen"); up(); focusOn("Wolkenradio"); ok(); until("spielt wieder") { now != null }
        // Während man darauf steht, wird es Abend oder die Eltern schalten es aus.
        ui.runOnUiThread { repeat(20 * 60) { room.time.spend(kid, 1000) } }; see("Morgen spielt es wieder"); pause(300); shot("radio-5-abend"); assertTrue(focus().isNotEmpty()); ok(); assertEquals(Tune.OFF, room.radio.tune.value)
        ui.runOnUiThread { room.radio.rules.change(kid) { it.copy(on = false) } }; until("Fokus nicht verloren") { focus().isNotEmpty() && !sees("Kinderradio") }
    }

    /** Im Spiel geht es mit dem Pfeil nach unten zum Radio und mit dem nach oben zurück. */
    @Test fun theButtonInTheGame() {
        family(); ui.mainClock.autoAdvance = false; fun frames() = repeat(30) { ui.mainClock.advanceTimeByFrame() }
        ActivityScenario.launch(HeldenkinoActivity::class.java).use { s ->
            fun look(n: String) { frames(); s.onActivity { it.window.decorView.captureRoboImage("build/outputs/roborazzi/tv-radio-spiel-$n.png") } }
            fun press(code: Int) { s.onActivity { it.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, code)); it.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, code)) } }
            look("1"); press(KeyEvent.KEYCODE_DPAD_DOWN); look("2"); press(KeyEvent.KEYCODE_DPAD_CENTER); assertEquals(Tune.PLAYING, room.radio.tune.value); look("3")
            press(KeyEvent.KEYCODE_DPAD_UP); press(KeyEvent.KEYCODE_DPAD_CENTER); s.onActivity { assertEquals(app.meinplayer.heldenkino.Page.WORKSHOP, it.play.page) }; look("4")
        }
    }

    @Test fun parentsDecideByRemote() {
        family(child = false); ui.runOnUiThread { graph.pin.lock(); androidx.lifecycle.ViewModelProvider(ui.activity)[app.meinplayer.ui.NavViewModel::class.java].open(app.meinplayer.ui.Screen.Settings) }; see("Kinderradio für Mia")
        until("Eintrag") { if ("Kinderradio" in focus()) true else { down(); false } }; pause(300); shot("radio-6-einstellungen"); ok(); see("Eltern-PIN"); type("2580"); see("60 MB"); pause(300); shot("radio-7-eltern")
        down(); focusOn("Mini Flux"); ok(); until("Sender aus") { room.radio.rules.of(kid).stations == listOf(STATIONS[1]) }; up(); focusOn("Kinderradio"); ok(); until("alles aus") { !room.radio.rules.of(kid).on }; back(); focusOn("Kinderradio für Mia")
    }
}
