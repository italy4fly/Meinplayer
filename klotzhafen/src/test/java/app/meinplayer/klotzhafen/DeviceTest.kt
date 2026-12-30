package app.meinplayer.klotzhafen

import android.speech.tts.TextToSpeech
import android.view.KeyEvent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.util.Locale

/** Die echte App auf den vier Bildschirmen, bedient mit echten Fingern und echten Tasten. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w960dp-h600dp-land-213dpi")
class DeviceTest {
    // Hier hören wir der Stimme des Geräts zu; mit Aufnahmen bliebe sie stumm.
    @get:Rule(order = -1) val device = object : org.junit.rules.ExternalResource() { override fun before() { app.meinplayer.spiel.Takes.folder = java.io.File("gibt-es-nicht") }; override fun after() { app.meinplayer.spiel.Takes.folder = null } }
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()
    private val play get() = ui.activity.play
    private fun tick(ms: Long = 100) { ui.mainClock.advanceTimeBy(ms); shadowOf(android.os.Looper.getMainLooper()).idle() }
    private fun press(code: Int, times: Int = 1) = repeat(times) { ui.runOnUiThread { ui.activity.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, code)); ui.activity.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, code)) }; tick(32) }
    private fun back() { ui.runOnUiThread { ui.activity.onBackPressedDispatcher.onBackPressed() }; tick() }
    private fun tap(name: String) { ui.onNodeWithContentDescription(name).performClick(); tick() }
    /** Tippt mitten in eine Spalte, so wie ein Finger. */
    private fun tapField(col: Int, height: Float = .4f) { ui.onNodeWithContentDescription("Hafen").performTouchInput { down(Offset(width * (col + .5f) / COLS, this.height * height)); up() }; tick() }

    @Before fun ruhig() { ui.mainClock.autoAdvance = false; tick() }

    @Test fun touchBuildsTakesAwayAndUndoes() {
        tap("Los"); assertEquals(Phase.BUILD, play.phase)
        tapField(4); tapField(4); assertEquals(2, play.town.heights[4])
        tap("Ein Dach"); tapField(4); assertEquals(Kind.ROOF, play.town.at(4, 2)!!.kind)
        tap("Farbe"); tap("Farbe Blau"); assertEquals(4, play.color)
        tap("Ein Schiff"); tapField(8); assertEquals(1, play.town.boats.size)
        tap("Wegnehmen"); tapField(4, .72f); assertEquals(2, play.town.heights[4])
        tap("Rückgängig"); assertEquals(3, play.town.heights[4])
        tap("Kiro läuft"); assertTrue(play.life.kiro.running)
        tap("Idee"); assertTrue(play.idea != null); tap("Wunsch weglegen"); assertEquals(null, play.idea)
    }

    /** Ältestes erlaubtes Android und das neueste. */
    @Test @Config(sdk = [26, 36]) fun oldAndNewAndroid() { tap("Los"); tapField(4); tap("Kiro läuft"); tick(500); ui.onNode(isRoot()).captureRoboImage("${System.getProperty("bilder")}/android-${android.os.Build.VERSION.SDK_INT}.png"); assertEquals(1, play.town.pieces.size); back(); assertEquals(Phase.MENU, play.phase) }

    @Test fun draggingShowsTheSpotAndPlacesOnRelease() {
        tap("Los"); val field = ui.onNodeWithContentDescription("Hafen")
        field.performTouchInput { down(Offset(width * .1f, height * .4f)) }; tick(); assertTrue(play.hover); assertTrue(play.town.pieces.isEmpty())
        field.performTouchInput { moveTo(Offset(width * 7.5f / COLS, height * .4f)) }; tick(); assertEquals(7, play.ghost!!.x)
        field.performTouchInput { up() }; tick(); assertEquals(7, play.town.pieces.single().x); assertFalse(play.hover)
    }

    @Test fun aPieceCanBePulledOutOfTheShelf() {
        tap("Los")
        ui.onNodeWithContentDescription("Ein Fenster").performTouchInput { down(center); moveBy(Offset(0f, -60f)); moveBy(Offset(0f, -height * 3f)); moveBy(Offset(width * 2f, 0f)) }; tick(); assertTrue(play.hover)
        ui.onNodeWithContentDescription("Ein Fenster").performTouchInput { up() }; tick(); assertEquals(Kind.WINDOW, play.town.pieces.single().kind)
    }

    /** Ein ruhender Daumen am Rand darf das Bauen nicht verhindern und beim Loslassen nichts setzen. */
    @Test fun aRestingThumbDoesNotDisturb() {
        tap("Los"); val f = ui.onNodeWithContentDescription("Hafen")
        f.performTouchInput { down(1, Offset(5f, height * .5f)) }; tick(); f.performTouchInput { down(2, Offset(width * 6.5f / COLS, height * .4f)) }; tick(); f.performTouchInput { up(2) }; tick()
        f.performTouchInput { up(1) }; tick(); assertEquals(listOf(6), play.town.pieces.map { it.x })
    }

    private fun bigEnough() {
        tick(); val nodes = ui.onAllNodes(hasClickAction()); val n = nodes.fetchSemanticsNodes().size; assertTrue(n >= 17)
        for (i in 0 until n) nodes[i].assertWidthIsAtLeast(63.5.dp).assertHeightIsAtLeast(63.5.dp)
        val w = ui.onNode(isRoot()).fetchSemanticsNode().size.width
        nodes.fetchSemanticsNodes().forEach { assertTrue("${it.config} ragt hinaus", it.boundsInRoot.left >= 0 && it.boundsInRoot.right <= w + 1) }
    }
    @Test fun targetsOnTheTablet() { tap("Los"); bigEnough() }
    @Test @Config(qualifiers = "w800dp-h360dp-land-xhdpi") fun targetsOnThePhone() { tap("Los"); bigEnough() }
    @Test @Config(qualifiers = "w1280dp-h800dp-land-mdpi") fun targetsOnTheBigTablet() { tap("Los"); bigEnough() }

    @Test @Config(qualifiers = "w960dp-h540dp-land-television-xhdpi") fun televisionWithRemote() {
        assertTrue("Der Rahmen ist von Anfang an da", play.keys)
        press(KeyEvent.KEYCODE_DPAD_CENTER); assertEquals(Phase.BUILD, play.phase)
        press(KeyEvent.KEYCODE_DPAD_CENTER); press(KeyEvent.KEYCODE_DPAD_DOWN); press(KeyEvent.KEYCODE_DPAD_RIGHT, 3); press(KeyEvent.KEYCODE_DPAD_CENTER, 2)
        assertEquals(listOf(Kind.STONE, Kind.ROOF), play.town.pieces.map { it.kind })
        press(KeyEvent.KEYCODE_DPAD_RIGHT, 30); assertEquals(COLS - 1, play.col)
        press(KeyEvent.KEYCODE_DPAD_UP); press(KeyEvent.KEYCODE_DPAD_CENTER); assertTrue(play.life.kiro.running)
        // Wird OK gehalten, entsteht trotzdem nur ein Stein.
        press(KeyEvent.KEYCODE_DPAD_DOWN); val n = play.town.pieces.size
        ui.runOnUiThread { for (r in 0..20) ui.activity.dispatchKeyEvent(KeyEvent(0, 0, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_CENTER, r)) }; assertEquals(n + 1, play.town.pieces.size)
        back(); assertEquals(Phase.MENU, play.phase); press(KeyEvent.KEYCODE_DPAD_RIGHT); press(KeyEvent.KEYCODE_DPAD_CENTER); assertEquals(Phase.NIGHT, play.phase)
        back(); assertFalse(ui.activity.isFinishing); tick(3000); back(); assertTrue(ui.activity.isFinishing)
    }

    /** Das System beendet die App im Hintergrund: Danach steht jeder Stein noch da, und es geht ohne Begrüssung weiter. */
    @Test fun processDeathKeepsTheTown() {
        tap("Los"); tapField(3); tapField(5); tap("Ein Baum"); tapField(8); val before = play.town.pieces; val old = play
        ui.activityRule.scenario.recreate(); tick()
        assertTrue(old !== play); assertEquals(Phase.BUILD, play.phase); assertEquals(before, play.town.pieces); assertTrue(play.undoable)
    }

    /** Ein Hafen aus der ersten Probe-App, Zeichen für Zeichen wie damals gespeichert: Er liegt noch am selben Ort und geht auf. */
    @Test fun theTownOfAnEarlierVersionIsStillThere() {
        val file = File(ui.activity.filesDir, "stadt.txt"); ui.activity.store.flush(); file.writeText(OLD); ui.activityRule.scenario.recreate(); tick()
        assertEquals(listOf(Kind.STONE to 4, Kind.ROOF to 4), play.town.pieces.map { it.kind to it.x }); assertTrue(play.undoable); assertEquals("app.meinplayer.klotzhafen", ui.activity.packageName)
    }

    @Test fun aBrokenFileIsKeptAsideAndTheGameStarts() {
        val store = ui.activity.store; store.flush(); store.file.writeText("Unsinn")
        assertEquals(null, Store(ui.activity).load()); assertEquals("Unsinn", File(store.file.path + ".kaputt").readText())
    }

    @Test fun nothingRunsWhileHidden() {
        tap("Los"); val t = play.life.tick; tick(500); assertTrue(play.life.tick > t)
        ui.activityRule.scenario.moveToState(androidx.lifecycle.Lifecycle.State.STARTED); val hidden = play.life.tick; tick(1000); assertEquals(hidden, play.life.tick)
        ui.activityRule.scenario.moveToState(androidx.lifecycle.Lifecycle.State.RESUMED); tick(500); assertTrue(play.life.tick - hidden in 5..60)
    }

    @Test fun speaksGermanWhenItCan() {
        val tts = shadowOf(org.robolectric.shadows.ShadowTextToSpeech.getLastTextToSpeechInstance())
        org.robolectric.shadows.ShadowTextToSpeech.addLanguageAvailability(Locale.GERMANY)
        tts.onInitListener.onInit(TextToSpeech.SUCCESS); tick(); tick()
        assertEquals("Hallo. Schön, dass du da bist.", tts.lastSpokenText); tap("Los"); assertEquals("Was möchtest du heute bauen?", tts.lastSpokenText)
    }

    @Test fun withoutAGermanVoiceParentsAreToldOnce() {
        fun fail() { shadowOf(org.robolectric.shadows.ShadowTextToSpeech.getLastTextToSpeechInstance()).onInitListener.onInit(TextToSpeech.ERROR); tick(); tick() }
        fail(); ui.onNodeWithText("Für die Eltern", substring = true).assertExists()
        assertTrue(ui.activity.store.flag("stimmeGesagt", false)); tap("Los"); ui.onNodeWithText("Für die Eltern", substring = true).assertDoesNotExist(); tapField(4); assertEquals(1, play.town.pieces.size)
    }
}

private const val OLD = "klotzhafen 1\n\n1,s,0,4\n1,s,0,4;2,r,2,4"
