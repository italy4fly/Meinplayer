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
        override fun after() { app.meinplayer.spiel.Baker.direct = false; Playroom.on = false; KidsRadio.receiver = before }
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
        right(); focusOn("Mini Flux"); right(); focusOn("Wolkenradio"); right(); focusOn("Radio Pilatus"); right(); focusOn("Radio Pilatus"); left(); up(2); focusOn("Wolkenradio"); ok(); until("anderer Sender") { now == STATIONS[1] }; see("Das Radio spielt."); pause(400); shot("radio-4-sender"); ok(); until("aus") { now == null }; assertTrue("Wolkenradio" in focus())
        down(); focusOn("Klotzhafen"); repeat(4) { up(); down() }; focusOn("Klotzhafen"); up(); focusOn("Wolkenradio"); ok(); until("spielt wieder") { now != null }
        // Während man darauf steht, wird es Abend oder die Eltern schalten es aus.
        ui.runOnUiThread { repeat(20 * 60) { room.time.spend(kid, 1000) } }; see("Morgen spielt es wieder"); pause(300); shot("radio-5-abend"); assertTrue(focus().isNotEmpty()); ok(); assertEquals(Tune.OFF, room.radio.tune.value)
        ui.runOnUiThread { room.radio.rules.change(kid) { it.copy(on = false) } }; until("Fokus nicht verloren") { focus().isNotEmpty() && !sees("Kinderradio") }
    }

    /** Im Spiel geht es mit dem Pfeil nach unten zum Radio und mit dem nach oben zurück. */
    @Test fun theButtonInTheGame() {
        app.meinplayer.spiel.Baker.direct = true; family(); ui.mainClock.autoAdvance = false; fun frames() = repeat(30) { ui.mainClock.advanceTimeByFrame() }
        ActivityScenario.launch(HeldenkinoActivity::class.java).use { s ->
            fun look(n: String) { frames(); s.onActivity { it.window.decorView.captureRoboImage("build/outputs/roborazzi/tv-radio-spiel-$n.png") } }
            fun press(code: Int) { s.onActivity { it.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, code)); it.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, code)) } }
            look("1"); press(KeyEvent.KEYCODE_DPAD_DOWN); look("2"); press(KeyEvent.KEYCODE_DPAD_CENTER); assertEquals(Tune.PLAYING, room.radio.tune.value); look("3")
            press(KeyEvent.KEYCODE_DPAD_UP); press(KeyEvent.KEYCODE_DPAD_CENTER); s.onActivity { assertEquals(app.meinplayer.heldenkino.Page.WORKSHOP, it.play.page) }; look("4")
        }
    }

    /** Immer steht genau ein Rahmen da: im Spiel, auf dem Radio oder auf dem Senderknopf. */
    @Test fun theDialByRemote() {
        app.meinplayer.spiel.Baker.direct = true; family(); ui.mainClock.autoAdvance = false; fun frames() = repeat(30) { ui.mainClock.advanceTimeByFrame() }
        val down = KeyEvent.KEYCODE_DPAD_DOWN; val up = KeyEvent.KEYCODE_DPAD_UP; val left = KeyEvent.KEYCODE_DPAD_LEFT; val right = KeyEvent.KEYCODE_DPAD_RIGHT; val ok = KeyEvent.KEYCODE_DPAD_CENTER
        fun <A : android.app.Activity> ActivityScenario<A>.press(vararg codes: Int) = onActivity { a -> for (c in codes) { a.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, c)); a.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, c)) } }
        fun <A : android.app.Activity> ActivityScenario<A>.look(n: String) { frames(); onActivity { it.window.decorView.captureRoboImage("build/outputs/roborazzi/tv-radio-sender-$n.png") } }
        fun station() = room.radio.stand.value.station
        fun tune() = room.radio.tune.value
        ActivityScenario.launch(HeldenkinoActivity::class.java).use { s ->
            frames(); s.press(down, right); s.look("1"); s.press(ok); assertEquals("Aus dem Aus heraus", STATIONS[1], station()); assertEquals(Tune.PLAYING, tune()); s.look("2"); s.press(ok, ok, ok); assertEquals("Einmal reihum", STATIONS[1], station())
            s.press(left, ok); assertEquals("Links ist wieder das Radio", Tune.OFF, tune()); s.press(ok); s.press(left, down); s.press(right, right); s.onActivity { assertEquals(false, app.meinplayer.spiel.atRadio) }
            // Durchs Foyer: Ganz unten im Spiel geht es weiter zum Radio, davor nicht.
            s.press(ok); s.onActivity { assertEquals(app.meinplayer.heldenkino.Page.WORKSHOP, it.play.page); it.play.back(); assertEquals(app.meinplayer.heldenkino.Page.FOYER, it.play.page) }; frames()
            s.press(up); s.onActivity { assertEquals(false, app.meinplayer.spiel.atRadio) }; s.look("foyer-1"); s.press(down); s.onActivity { assertEquals("Erst die Bilder", false, app.meinplayer.spiel.atRadio) }; s.press(down); s.onActivity { assertTrue(app.meinplayer.spiel.atRadio) }; s.look("foyer-2")
            s.press(right); s.look("foyer-3"); s.press(up); s.onActivity { assertEquals(false, app.meinplayer.spiel.atRadio) }
            s.onActivity { a -> a.play.press(app.meinplayer.heldenkino.Id(app.meinplayer.heldenkino.Btn.WORKSHOP)); a.play.press(app.meinplayer.heldenkino.Id(app.meinplayer.heldenkino.Btn.AREA, app.meinplayer.heldenkino.Area.EMBLEM.ordinal)); a.play.press(app.meinplayer.heldenkino.Id(app.meinplayer.heldenkino.Btn.BRUSH)); assertEquals(app.meinplayer.heldenkino.Page.PAINT, a.play.page) }; frames(); s.look("malen-1"); s.press(down, down, down, down, down, down, down, down); s.onActivity { assertTrue(app.meinplayer.spiel.atRadio) }; s.look("malen-2")
        }
        // Zurück vom Radio aus: Was sich im Spiel öffnet, hat den Rahmen, und OK gilt ihm und nicht dem Radio.
        ActivityScenario.launch(HeldenkinoActivity::class.java).use { s ->
            frames(); s.press(ok); s.onActivity { it.onBackPressedDispatcher.onBackPressed(); assertEquals(app.meinplayer.heldenkino.Page.FOYER, it.play.page) }; frames()
            for (way in listOf(intArrayOf(down, down), intArrayOf(down, down, right))) { s.press(*way); val before = tune() to station()
                s.onActivity { assertTrue(app.meinplayer.spiel.atRadio); it.onBackPressedDispatcher.onBackPressed(); assertTrue(it.play.menu); assertEquals(false, app.meinplayer.spiel.atRadio) }; s.look("menu"); s.press(ok); s.onActivity { assertEquals(false, it.play.menu) }; assertEquals(before, tune() to station()); frames() }
        }
        // In der schmalen Spalte liegt der Senderknopf oben, und die Pfeile führen dorthin, wo man ihn sieht.
        ActivityScenario.launch(app.meinplayer.spielen.InselretterActivity::class.java).use { s ->
            repeat(4) { frames() }; s.press(ok); frames(); s.onActivity { a -> repeat(2) { a.play.press(app.meinplayer.inselretter.Id(app.meinplayer.inselretter.Btn.HOME)) } }; frames(); s.onActivity { assertEquals(app.meinplayer.inselretter.Page.HOME, it.play.page) }; s.look("insel-1"); s.press(down); s.onActivity { assertTrue(it.play.slim); assertTrue(app.meinplayer.spiel.atRadio) }; val before = station(); s.press(up, ok); assertTrue(before != station()); s.look("insel-2"); val t = tune(); s.press(down, ok); assertTrue(t != tune()); s.press(up, up); s.onActivity { assertEquals(false, app.meinplayer.spiel.atRadio) }
            s.onActivity { it.play.press(app.meinplayer.inselretter.Id(app.meinplayer.inselretter.Btn.SEA)) }; frames(); s.look("insel-3"); s.press(down, down, down); s.onActivity { assertTrue(app.meinplayer.spiel.atRadio) }; s.press(right); s.look("insel-4"); s.onActivity { assertEquals(false, app.meinplayer.spiel.atRadio) }
            // Beim Malen: von der untersten Reihe geht es gleich darunter weiter.
            s.onActivity { a -> a.play.press(app.meinplayer.inselretter.Id(app.meinplayer.inselretter.Btn.HOME)); a.play.press(app.meinplayer.inselretter.Id(app.meinplayer.inselretter.Btn.SHELF)); assertEquals(app.meinplayer.inselretter.Page.BUILD, a.play.page) }; frames(); s.press(left, left, down, down); s.onActivity { assertEquals(false, app.meinplayer.spiel.atRadio) }; s.press(down); s.onActivity { assertTrue(app.meinplayer.spiel.atRadio) }; s.press(right); s.look("insel-malen"); s.press(up); s.onActivity { assertEquals(false, app.meinplayer.spiel.atRadio); assertEquals(app.meinplayer.inselretter.Btn.CELL, it.play.focus.key) }
        }
        // Beim Bauen gehören die Pfeile den Würfeln. Zurück führt ins Regal, von dort geht es nach unten zum Radio, und Zurück ist man wieder beim Bauen.
        ActivityScenario.launch(app.meinplayer.spielen.WuerfelweltActivity::class.java).use { s ->
            fun back() { s.onActivity { it.onBackPressedDispatcher.onBackPressed() }; frames() }
            fun away() = s.onActivity { assertEquals(false, app.meinplayer.spiel.atRadio) }
            frames(); s.press(down); s.onActivity { assertTrue(app.meinplayer.spiel.atRadio) }; s.look("wuerfel-1"); s.press(up, up); away(); s.press(ok); frames(); s.onActivity { assertEquals(app.meinplayer.wuerfelwelt.Page.WORLD, it.play.page); assertTrue(it.play.quiet) }; s.look("wuerfel-2-bauen")
            s.press(down, down, down, down, down, down); away(); var w: app.meinplayer.wuerfelwelt.Cubes? = null; s.onActivity { w = it.play.world; assertEquals(app.meinplayer.wuerfelwelt.Btn.CELL, it.play.focus.key) }
            back(); away(); s.look("wuerfel-3-regal"); s.press(down); s.onActivity { assertTrue(app.meinplayer.spiel.atRadio) }; s.look("wuerfel-4-radio"); val before = station(); s.press(up, ok); assertTrue(before != station()); assertEquals(Tune.PLAYING, tune()); s.look("wuerfel-5-sender")
            back(); away(); s.onActivity { assertEquals("Gleich wieder bei den Würfeln", app.meinplayer.wuerfelwelt.Btn.CELL, it.play.focus.key); assertEquals(false, it.play.menu); assertEquals("Und nichts ist gebaut", w, it.play.world) }; s.look("wuerfel-6-zurueck"); s.press(ok); frames(); s.onActivity { assertTrue("Hier baut OK", w != it.play.world) }
            // In der Werkstatt, bei den Plänen und bei den Inseln steht es unter der untersten Reihe.
            for ((n, k) in listOf("werkstatt" to app.meinplayer.wuerfelwelt.Btn.SHOP, "plaene" to app.meinplayer.wuerfelwelt.Btn.PLANS, "inseln" to app.meinplayer.wuerfelwelt.Btn.ISLES)) { s.onActivity { it.play.press(app.meinplayer.wuerfelwelt.Id(k)) }; frames(); repeat(4) { s.press(down) }; s.onActivity { assertTrue(n, app.meinplayer.spiel.atRadio) }; s.look("wuerfel-7-$n"); s.press(right); away(); back() }
        }
        // Nur ein Sender: Neben dem Radio kommt gleich wieder das Spiel.
        ui.runOnUiThread { room.radio.rules.change(kid) { it.copy(off = setOf(STATIONS[1].id, STATIONS[2].id)) } }
        ActivityScenario.launch(app.meinplayer.spielen.KlotzhafenActivity::class.java).use { s -> frames(); s.press(down); s.onActivity { assertTrue(app.meinplayer.spiel.atRadio) }; s.look("einer"); s.press(right); s.onActivity { assertEquals(false, app.meinplayer.spiel.atRadio) } }
    }

    @Test fun parentsDecideByRemote() {
        family(child = false); ui.runOnUiThread { graph.pin.lock(); androidx.lifecycle.ViewModelProvider(ui.activity)[app.meinplayer.ui.NavViewModel::class.java].open(app.meinplayer.ui.Screen.Settings) }; see("Kinderradio für Mia")
        until("Eintrag") { if ("Kinderradio" in focus()) true else { down(); false } }; pause(300); shot("radio-6-einstellungen"); ok(); see("Eltern-PIN"); type("2580"); see("60 bis 90 MB"); pause(300); shot("radio-7-eltern")
        down(); focusOn("Mini Flux"); ok(); until("Sender aus") { room.radio.rules.of(kid).stations == listOf(STATIONS[1], STATIONS[2]) }; up(); focusOn("Kinderradio"); ok(); until("alles aus") { !room.radio.rules.of(kid).on }; back(); focusOn("Kinderradio für Mia")
    }
}
