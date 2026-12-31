package app.meinplayer.v4

import android.view.KeyEvent
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import app.meinplayer.spiel.Tune
import app.meinplayer.spielen.HeldenkinoActivity
import app.meinplayer.spielen.InselretterActivity
import app.meinplayer.spielen.KlotzhafenActivity
import app.meinplayer.spielen.Receiver
import app.meinplayer.spielen.STATIONS
import app.meinplayer.spielen.Sign
import app.meinplayer.spielen.Station
import app.meinplayer.spielen.SternenreiseActivity
import app.meinplayer.spielen.WuerfelweltActivity
import app.meinplayer.wuerfelwelt.Btn as CubeBtn
import app.meinplayer.wuerfelwelt.Id as CubeId
import app.meinplayer.wuerfelwelt.Page as CubePage
import app.meinplayer.heldenkino.Btn
import app.meinplayer.heldenkino.Id
import app.meinplayer.klotzhafen.Phase
import app.meinplayer.klotzhafen.Tile
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** Spielt nur so, als ob. */
class FakeReceiver : Receiver {
    var now: Station? = null; var starts = 0; var loud = 0f; var quietest = 1f
    lateinit var sign: (Sign) -> Unit
    /** Kommt gleich Ton, oder ist der Sender weg? */
    var alive = true
    override fun play(station: Station) { now = station; starts++; if (alive) sign(Sign.SOUND) }
    override fun stop() { now = null }
    override fun volume(to: Float) { loud = to; quietest = minOf(quietest, to) }
}

/** Das Kinderradio in der App: wer es hört, was es beendet, und dass es dem Fernsehen nie im Weg steht. */
@Config(sdk = [35], qualifiers = OUTSIDE)
class RadioTest : GameRobot() {
    private val radio get() = room.radio
    private val tune get() = radio.tune.value
    private fun act(block: () -> Unit) { ui.runOnUiThread(block); ui.waitForIdle() }
    private fun on(s: Station = STATIONS[0]) { act { radio.tap(s) }; until { tune == Tune.PLAYING && ear.loud == 1f } }
    private fun toPlay() { tap("Spielen"); waitFor("Bau dir") }

    @Test fun oneTapPlaysAndTheNextStops() {
        family(); toPlay(); val asked = server.requests.size; val watched = graph.user.active.toString()
        ui.onNodeWithText("Musik für dich.", useUnmergedTree = true).performClick(); until { tune == Tune.PLAYING }; waitFor("Das Radio spielt."); assertEquals("Der erste in der Liste", STATIONS[0], ear.now)
        ui.onNodeWithContentDescription("Wolkenradio").performClick(); until { ear.now == STATIONS[1] && tune == Tune.PLAYING }; shot("radio-spielt")
        ui.onNodeWithContentDescription("Radio Pilatus").performClick(); until { ear.now == STATIONS[2] && tune == Tune.PLAYING }; ui.onNodeWithContentDescription("Wolkenradio").performClick(); until { ear.now == STATIONS[1] && tune == Tune.PLAYING }
        // Nichts davon berührt Fernsehen, Filme, Zugang, Verlauf oder den Anbieter.
        assertNull(graph.player.state.value.item); assertFalse(graph.player.streaming); assertTrue(server.streams.isEmpty()); assertEquals(asked, server.requests.size); assertEquals(watched, graph.user.active.toString())
        ui.onNodeWithContentDescription("Wolkenradio").performClick(); until { ear.now == null }; assertEquals(Tune.OFF, tune)
        ui.onNodeWithText("Musik für dich.", useUnmergedTree = true).performClick(); until { ear.now != null }; assertEquals("Der zuletzt gehörte", STATIONS[1], ear.now)
    }

    @Test fun aFilmStopsItAndItStaysSilent() {
        family(); server.videoCode = 503; val film = graph.repository.library.value!!.movieById.getValue(52); on()
        act { graph.player.playMovie(film) }; until { ear.now == null }; assertEquals(Tune.OFF, tune); act { graph.player.stop() }; repeat(20) { ui.waitForIdle() }; assertEquals("Kein Neustart nach dem Film", 1, ear.starts)
        // Umgekehrt endet der Film, der noch klein in der Ecke läuft.
        act { graph.player.playMovie(film) }; until { graph.player.state.value.item != null }; act { graph.player.collapse(); radio.tap(STATIONS[0]) }; assertNull(graph.player.state.value.item); until { ear.now != null }; assertEquals(Tune.PLAYING, tune)
    }

    @Test fun onlyForTheChildWhoTurnedItOn() {
        family(child = false); act { radio.toggle() }; assertEquals("Erwachsene haben keines", 0, ear.starts)
        switchTo(kid); on(); switchTo(parent); until { ear.now == null }; assertEquals(Tune.OFF, tune)
        lateinit var other: String; act { other = graph.user.addProfile("Ben", 4, child = true) }; switchTo(kid); on(); switchTo(other); until { ear.now == null }; assertEquals(2, ear.starts)
    }

    @Test fun eveningComesForTheRadioToo() {
        family(); on(); play(20); assertEquals(Tune.OFF, tune); assertNotNull("Es verklingt langsam", ear.now); toPlaySleeping(); act { radio.toggle(); radio.tap(STATIONS[1]) }; assertEquals("Und beginnt heute nicht mehr", Tune.OFF, tune)
        until { ear.now == null }; assertEquals(1, ear.starts); act { room.time.tenMore(kid) }; waitFor("Musik für dich."); on()
    }
    /** Wer eine Stunde lang spielt, ist noch da. */
    @Test fun itStaysAsLongAsSomeonePlays() {
        family(); on()
        repeat(3) { org.robolectric.shadows.ShadowSystemClock.advanceBy(java.time.Duration.ofMinutes(25)); act { room.time.spend(kid, 1000) }; repeat(5) { ui.waitForIdle(); ui.mainClock.advanceTimeByFrame() }; assertEquals(Tune.PLAYING, tune) }
    }

    /** Eine andere Schriftgrösse baut die Seite neu auf. Dabei geht niemand weg. */
    @Test fun rebuildingThePageIsNotLeaving() { family(); on(); ear.quietest = 1f; ui.activityRule.scenario.recreate(); ui.waitForIdle(); assertEquals(Tune.PLAYING, tune); assertEquals(1, ear.starts); assertEquals("Ganz ohne Schwanken", 1f, ear.quietest) }
    private fun toPlaySleeping() { tap("Spielen"); waitFor("Das Radio schläft. Morgen spielt es wieder.") }

    @Test fun leavingTheAppEndsIt() {
        family(); on(); ui.activityRule.scenario.moveToState(Lifecycle.State.CREATED); until0 { ear.now == null }; assertEquals(Tune.OFF, tune)
        ui.activityRule.scenario.moveToState(Lifecycle.State.RESUMED); ui.waitForIdle(); assertEquals(1, ear.starts)
    }
    /** Auch wenn gerade keine Seite zu sehen ist. */
    private fun until0(ok: () -> Boolean) { repeat(100) { org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(100)); if (ok()) return }; throw AssertionError("Nicht eingetreten") }

    @Test fun aStationThatIsGoneSleepsAndTheGamesGoOn() {
        family(); toPlay(); ear.alive = false; act { radio.toggle() }; waitFor("Einen Moment"); repeat(2) { act { ear.sign(Sign.BROKEN) }; until { ear.now != null || tune == Tune.ASLEEP } }
        act { if (ear.now != null) ear.sign(Sign.BROKEN) }; waitFor("Das Radio schläft gerade."); ui.onNodeWithText("Klotzhafen").performScrollTo().assertIsDisplayed()
        ear.alive = true; until { tune == Tune.PLAYING }
    }

    /** Der Knopf im Spiel und das Zurücktreten, wenn es spricht. */
    @Test fun theGameKnowsTheRadioOnlyThroughItsFrame() {
        family(); on()
        ActivityScenario.launch(KlotzhafenActivity::class.java).use { s ->
            s.onActivity { a ->
                fun press(code: Int) { a.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, code)); a.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, code)) }
                assertEquals("Ein Spiel stört es nicht", Tune.PLAYING, tune); assertEquals(Phase.HELLO, a.play.phase)
                press(KeyEvent.KEYCODE_DPAD_DOWN); press(KeyEvent.KEYCODE_DPAD_CENTER); assertEquals(Tune.OFF, tune); assertEquals("Das Spiel merkt nichts davon", Phase.HELLO, a.play.phase)
                press(KeyEvent.KEYCODE_DPAD_CENTER); assertEquals(Tune.SEARCHING, tune); press(KeyEvent.KEYCODE_DPAD_UP); press(KeyEvent.KEYCODE_DPAD_CENTER); assertEquals(Phase.BUILD, a.play.phase)
                press(KeyEvent.KEYCODE_DPAD_DOWN); press(KeyEvent.KEYCODE_DPAD_CENTER); assertEquals("Beim Bauen gehören alle Tasten dem Spiel", Tune.SEARCHING, tune)
            }
        }
        act { radio.beside(talk = true, music = false) }; until { ear.loud in .27f..0.29f }; act { radio.beside(talk = false, music = false) }; until { ear.loud == 1f }
    }

    /** Ein Spiel bewegt sich immer. Hier läuft seine Uhr darum nur, wenn man sie weiterstellt. */
    private fun frames(until: () -> Boolean = { false }) { ui.mainClock.autoAdvance = false; repeat(60) { ui.mainClock.advanceTimeByFrame(); org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(50)); if (until()) return } }
    private fun button(text: String) = ui.onAllNodesWithContentDescription(text)
    @Test fun theButtonInBothGames() {
        family(); on(); ui.mainClock.autoAdvance = false
        for (page in listOf(KlotzhafenActivity::class.java, HeldenkinoActivity::class.java)) ActivityScenario.launch(page).use {
            frames(); button("Radio aus").onLast().performClick(); frames { tune == Tune.OFF }; assertEquals(Tune.OFF, tune)
            frames(); button("Radio an").onLast().performClick(); frames { tune == Tune.PLAYING }; assertEquals(Tune.PLAYING, tune)
        }
    }

    /** Reihum durch die erlaubten Sender, am Ende wieder von vorn. Das Bild wechselt sofort, auch wenn der alte Sender noch verklingt. */
    @Test fun theDialGoesRoundWhatTheParentsAllow() {
        family(); assertEquals("Wolkenradio", radio.dial.value!!.next); act { radio.turn() }; assertEquals("Aus dem Aus heraus beginnt es", STATIONS[1], radio.stand.value.station); until { tune == Tune.PLAYING && ear.loud == 1f }; assertEquals("Radio Pilatus", radio.dial.value!!.next)
        act { radio.turn() }; assertEquals(STATIONS[2], radio.stand.value.station); assertEquals("Mini Flux", radio.dial.value!!.next); assertEquals("Der alte verklingt noch", STATIONS[1], ear.now); until { ear.now == STATIONS[2] && ear.loud == 1f }; assertEquals(0f, ear.quietest)
        act { radio.turn() }; until { ear.now == STATIONS[0] && ear.loud == 1f }
        // Ein Sender ist gesperrt: Er wird übersprungen, vorwärts und über das Ende hinweg.
        act { radio.rules.change(kid) { it.allow(STATIONS[1], false) } }; assertEquals("Radio Pilatus", radio.dial.value!!.next); act { radio.turn() }; until { ear.now == STATIONS[2] && ear.loud == 1f }; act { radio.turn() }; until { ear.now == STATIONS[0] && ear.loud == 1f }
        act { radio.rules.change(kid) { it.allow(STATIONS[2], false) } }; assertNull("Mit einem Sender gibt es nichts zu wechseln", radio.dial.value); act { radio.turn() }; assertEquals(Tune.PLAYING, tune); assertEquals(STATIONS[0], ear.now)
        act { radio.rules.change(kid) { app.meinplayer.spielen.RadioRule() } }; play(20); act { radio.turn() }; assertEquals("Abends schläft auch dieser Knopf", Tune.OFF, tune)
    }
    /** Mehrmals schnell hintereinander: Es gilt der letzte Tipp, und dazwischen fängt keiner an. */
    @Test fun quickTapsEndAtTheLastOne() { family(); on(); act { radio.turn(); radio.turn() }; until { ear.now == STATIONS[2] && ear.loud == 1f }; assertEquals(2, ear.starts) }

    @Test fun theDialInTheGame() {
        family(); on(); ui.mainClock.autoAdvance = false
        for (page in listOf(KlotzhafenActivity::class.java, HeldenkinoActivity::class.java, InselretterActivity::class.java, WuerfelweltActivity::class.java, SternenreiseActivity::class.java)) ActivityScenario.launch(page).use { val next = radio.dial.value!!.next
            frames(); button(next).onLast().performClick(); frames { ear.now?.name == next && tune == Tune.PLAYING }; assertEquals(page.simpleName, next, ear.now?.name); frames(); button(radio.dial.value!!.next).onLast().assertIsDisplayed()
        }
        // Nur noch einer erlaubt: Das Radio bleibt, der Senderknopf nicht.
        ui.runOnUiThread { radio.rules.change(kid) { it.copy(off = STATIONS.drop(1).map { s -> s.id }.toSet()) } }
        ActivityScenario.launch(HeldenkinoActivity::class.java).use { frames(); button("Radio an").onLast().assertIsDisplayed(); assertNull(radio.dial.value) }
    }
    /** Beim Bauen: Ein Tipp auf das Radio, daneben oder dazwischen baut darunter nichts, einer auf die Wiese schon. */
    private fun whileBuilding(screen: String) {
        family(); RuntimeEnvironment.setQualifiers("+$screen"); on(); ui.mainClock.autoAdvance = false
        ActivityScenario.launch(WuerfelweltActivity::class.java).use { s ->
            fun touch(x: Float, y: Float) { for (up in listOf(false, true)) { s.onActivity { a -> val t = android.os.SystemClock.uptimeMillis(); android.view.MotionEvent.obtain(t, t, if (up) android.view.MotionEvent.ACTION_UP else android.view.MotionEvent.ACTION_DOWN, x, y, 0).let { e -> a.dispatchTouchEvent(e); e.recycle() } }; frames() } }
            frames(); s.onActivity { it.play.press(CubeId(CubeBtn.START)) }; frames(); val next = radio.dial.value!!.next
            s.onActivity { a -> assertEquals(CubePage.WORLD, a.play.page); assertTrue("Auch beim Bauen ist es da", a.play.quiet); assertTrue(a.play.undoable.not()) }
            val a = button("Radio aus").onLast().fetchSemanticsNode().boundsInRoot; val b = button(next).onLast().fetchSemanticsNode().boundsInRoot; assertFalse(a.overlaps(b))
            touch((a.center.x + b.center.x) / 2, (a.center.y + b.center.y) / 2); assertEquals("Dazwischen", Tune.PLAYING, tune); touch(b.center.x, b.center.y); frames { ear.now?.name == next && tune == Tune.PLAYING }; assertEquals(next, ear.now?.name); touch(a.center.x, a.center.y); assertEquals(Tune.OFF, tune); touch(a.center.x, a.center.y); frames { tune == Tune.PLAYING }; assertEquals(Tune.PLAYING, tune)
            var x = 0f; var y = 0f; s.onActivity { q -> assertFalse("Nichts ist gebaut", q.play.undoable); assertEquals(CubePage.WORLD, q.play.page); q.play.scene(0f).next.let { c -> x = q.play.port.screenX(q.play.view, c); y = q.play.port.screenY(q.play.view, c) } }
            touch(x, y); s.onActivity { assertTrue("Und hier wird gebaut", it.play.undoable) }; assertEquals(Tune.PLAYING, tune)
        }
    }
    @Test fun whileBuildingOnTheTablet() = whileBuilding("w960dp-h600dp-land-213dpi")
    @Test fun whileBuildingOnThePhone() = whileBuilding("w800dp-h360dp-land-xhdpi")
    @Test fun whileBuildingUnfolded() = whileBuilding("w841dp-h701dp-land-xhdpi")
    @Test fun whileBuildingUpright() = whileBuilding("w800dp-h1280dp-port-hdpi")

    /** Mitten in der Runde: hochkant unter der Aufgabe, quer daneben. */
    @Test fun besideATaskOfTheJourney() {
        family(); on(); ui.mainClock.autoAdvance = false
        for ((n, q) in listOf("hoch" to "w360dp-h800dp-port-320dpi", "quer" to "w800dp-h360dp-land-320dpi")) { RuntimeEnvironment.setQualifiers("+$q"); ActivityScenario.launch(SternenreiseActivity::class.java).use { s ->
            s.onActivity { it.play.at("aufgabe") }; frames(); s.onActivity { assertEquals(n == "quer", it.play.slim); it.window.decorView.captureRoboImage("${System.getProperty("bilder")}/radio-spiel-reise-$n.png") }
            val a = button("Radio aus").onLast().fetchSemanticsNode().boundsInRoot; val b = button(radio.dial.value!!.next).onLast().fetchSemanticsNode().boundsInRoot; assertFalse(a.overlaps(b)); assertEquals(n == "quer", b.bottom < a.top); s.onActivity { it.play.at("parents") }; frames(); button("Radio aus").assertCountEquals(0) } }
    }

    /** Der Knopf auf allen ruhigen Seiten: Er darf dort nichts verdecken. */
    private fun inGames(name: String, screen: String) { app.meinplayer.spiel.Baker.direct = true; try { pictures(name, screen) } finally { app.meinplayer.spiel.Baker.direct = false } }
    private fun pictures(name: String, screen: String) {
        family(); RuntimeEnvironment.setQualifiers("+$screen"); on(); fun ActivityScenario<out android.app.Activity>.look(n: String) { frames(); onActivity { it.window.decorView.captureRoboImage("${System.getProperty("bilder")}/radio-spiel-$name-$n.png") } }
        ui.mainClock.autoAdvance = false
        ActivityScenario.launch(KlotzhafenActivity::class.java).use { s -> s.look("hafen-1"); s.onActivity { it.play.press(Tile.START) }; s.look("hafen-2"); s.onActivity { it.play.back() }; s.look("hafen-3") }
        ui.runOnUiThread { radio.toggle() }
        ActivityScenario.launch(HeldenkinoActivity::class.java).use { s -> s.look("kino-1"); s.onActivity { a -> a.play.tap(Id(Btn.START)); a.play.tap(Id(Btn.OPTION, 2)); a.play.tap(Id(Btn.DONE)); a.play.back(); a.play.back() }; s.look("kino-2"); s.onActivity { a -> a.play.tap(Id(Btn.GO_ON)); assertTrue(a.play.quiet) }; s.look("kino-foyer")
            s.onActivity { a -> a.play.press(Id(Btn.WORKSHOP)); a.play.press(Id(Btn.HERO)); a.play.press(Id(Btn.EDIT)); a.play.press(Id(Btn.AREA, app.meinplayer.heldenkino.Area.EMBLEM.ordinal)); a.play.press(Id(Btn.BRUSH)); assertEquals(app.meinplayer.heldenkino.Page.PAINT, a.play.page) }; s.look("kino-malen") }
        ActivityScenario.launch(InselretterActivity::class.java).use { s ->
            fun go(k: app.meinplayer.inselretter.Btn, n: Int = 0) = s.onActivity { it.play.press(app.meinplayer.inselretter.Id(k, n)) }
            s.look("insel-1"); go(app.meinplayer.inselretter.Btn.START); s.look("insel-2-heim"); go(app.meinplayer.inselretter.Btn.SEA); s.look("insel-3-karte"); go(app.meinplayer.inselretter.Btn.MISSION, 0)
            s.onActivity { assertFalse("Beim Planen ist kein Platz", it.play.quiet) }; s.look("insel-4-plan"); go(app.meinplayer.inselretter.Btn.HOME); s.onActivity { assertTrue("Ein Schritt weiter ist es da", it.play.quiet) }
            go(app.meinplayer.inselretter.Btn.HOME); go(app.meinplayer.inselretter.Btn.SHELF); s.look("insel-5-malen"); s.onActivity { assertTrue("Beim Malen, wo Platz ist", it.play.quiet || it.play.layout.low) }; go(app.meinplayer.inselretter.Btn.HOME); s.onActivity { assertTrue(it.play.quiet) }; s.look("insel-6")
        }
        ActivityScenario.launch(WuerfelweltActivity::class.java).use { s ->
            // Auf dem kleinsten Handy ist es beim Bauen einen Tipp entfernt, im Menü. Überall sonst steht es immer da.
            fun go(n: String, k: CubeBtn, i: Int = 0, here: Boolean = true) { s.onActivity { it.play.press(CubeId(k, i)) }; s.look("wuerfel-$n"); s.onActivity { assertEquals("$n $k", here, it.play.quiet) } }
            val room = name != "klein"; s.look("wuerfel-1"); go("2-bauen", CubeBtn.START, here = room); go("3-werkstatt", CubeBtn.SHOP, here = room); go("4-insel", CubeBtn.HOME, here = room); go("5-plaene", CubeBtn.PLANS); go("6-plan", CubeBtn.CARD, 4, room); go("7-menue", CubeBtn.MOON); go("8-inseln", CubeBtn.ISLES); go("9-neu", CubeBtn.NEW)
        }
    }
    @Test fun inGamesOnThePhone() = inGames("handy", "w800dp-h360dp-land-xhdpi")
    @Test fun inGamesOnASmallPhone() = inGames("klein", "w640dp-h360dp-land-xhdpi")
    @Test fun inGamesOnABigTablet() = inGames("gross", "w1280dp-h800dp-land-hdpi")
    @Test fun inGamesOnTheTablet() = inGames("tablet", "w960dp-h600dp-land-213dpi")
    @Test fun inGamesUpright() = inGames("hochkant", "w800dp-h1280dp-port-hdpi")
    @Test fun inGamesUnfolded() = inGames("fold", "w841dp-h701dp-land-xhdpi")
    @Test fun inGamesUnfoldedUpright() = inGames("foldhoch", "w852dp-h883dp-port-hdpi")

    @Test fun parentsDecideBehindThePin() {
        family(child = false); ui.runOnUiThread { graph.pin.lock(); nav.open(app.meinplayer.ui.Screen.Settings) }; waitFor("Wiedergabe")
        ui.onNodeWithText("Kinderradio für Mia").performScrollTo(); shot("radio-einstellungen"); tap("Kinderradio für Mia"); waitFor("Eltern-PIN"); typePin("2580"); waitFor("60 bis 90 MB"); sheetShot("radio-eltern")
        ui.onAllNodesWithText("Mini Flux").onLast().performClick(); until { radio.rules.of(kid).stations == listOf(STATIONS[1], STATIONS[2]) }; waitFor("Wolkenradio und Radio Pilatus")
        act { graph.switchProfile(kid) }; on(STATIONS[1]); act { radio.rules.change(kid) { it.copy(on = false) } }; until { ear.now == null }; assertEquals(Tune.OFF, tune)
        switchTo(kid); toPlay(); ui.onAllNodesWithText("Kinderradio").assertCountEquals(0); act { radio.toggle() }; assertEquals("Ausgeschaltet bleibt aus", 1, ear.starts)
        ui.mainClock.autoAdvance = false; ActivityScenario.launch(KlotzhafenActivity::class.java).use { frames(); button("Radio an").assertCountEquals(0) }
    }

    @Test fun theSettingsMoveWithTheChild() { family(); act { radio.rules.change(kid) { it.copy(on = false) }; graph.user.renamed(mapOf(kid to "neu")) }; assertFalse(radio.rules.of("neu").on) }

    /** Alle Grössen und Zustände, zum Hinschauen. */
    private fun pages(name: String, screen: String, letters: Float = 1f) {
        family(); RuntimeEnvironment.setFontScale(letters); RuntimeEnvironment.setQualifiers("+$screen"); ui.activityRule.scenario.recreate(); ui.waitForIdle(); waitFor("Filme"); toPlay(); shot("radio-$name-1-aus")
        on(); waitFor("Das Radio spielt."); shot("radio-$name-2-spielt"); act { ear.alive = false; ear.sign(Sign.BROKEN) }; until { ear.now != null }; act { ear.sign(Sign.BROKEN) }; waitFor("schläft gerade"); shot("radio-$name-3-stoerung"); play(20); waitFor("Morgen spielt es wieder"); shot("radio-$name-4-abend")
    }
    @Test fun phone() = pages("handy", "w360dp-h800dp-480dpi")
    @Test fun phoneBigLetters() = pages("handy-gross", "w360dp-h640dp-320dpi", 1.5f)
    @Test fun phoneTiny() = pages("handy-schmal", "w320dp-h640dp-320dpi", 1.3f)
    @Test fun tabletPortrait() = pages("tablet-hoch", "w600dp-h960dp-port-213dpi", 1.3f)
    @Test fun tablet() = pages("tablet", "w960dp-h600dp-land-213dpi")
    @Test fun unfolded() = pages("fold", "w852dp-h883dp-390dpi")
}
