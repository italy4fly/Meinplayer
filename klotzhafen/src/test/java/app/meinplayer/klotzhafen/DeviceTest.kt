package app.meinplayer.klotzhafen

import android.speech.tts.TextToSpeech
import android.view.KeyEvent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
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
        press(KeyEvent.KEYCODE_DPAD_CENTER); press(KeyEvent.KEYCODE_DPAD_DOWN); press(KeyEvent.KEYCODE_DPAD_RIGHT, 3); press(KeyEvent.KEYCODE_DPAD_CENTER); tick(400); press(KeyEvent.KEYCODE_DPAD_CENTER)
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

    // --- Jeder Knopf mit dem Finger ---

    private val tts get() = shadowOf(org.robolectric.shadows.ShadowTextToSpeech.getLastTextToSpeechInstance())
    private fun voice() { org.robolectric.shadows.ShadowTextToSpeech.addLanguageAvailability(Locale.GERMANY); tts.onInitListener.onInit(TextToSpeech.SUCCESS); tick(); tick() }
    private fun there(name: String) = ui.onAllNodesWithContentDescription(name).fetchSemanticsNodes().isNotEmpty()

    @Test fun theMenuByFinger() {
        tap("Los"); tap("Pause"); assertEquals(Phase.MENU, play.phase); tap("Weiterbauen"); assertEquals(Phase.BUILD, play.phase)
        tap("Pause"); assertFalse(play.waves); tap("Wellen an"); assertTrue(play.waves); assertEquals(Phase.MENU, play.phase); assertTrue(there("Wellen aus")); tap("Wellen aus"); assertFalse(play.waves); assertTrue(there("Wellen an"))
    }
    @Test fun startingAfreshByFinger() {
        tap("Los"); tapField(4); tapField(4); val before = play.town.pieces; tap("Pause"); tap("Neu anfangen"); assertTrue(play.town.pieces.isEmpty()); assertEquals(Phase.BUILD, play.phase); tap("Rückgängig"); assertEquals(before, play.town.pieces)
    }
    @Test fun besideTheTilesNothingHappens() {
        tap("Los"); tapField(4); val before = play.town.pieces; tap("Pause")
        // Das tippt dorthin, wo hinter dem Menü der Knopf liegt.
        for (behind in listOf("Rückgängig", "Ein Dach", "Farbe", "Kiro läuft")) tap(behind)
        for (x in listOf(.02f, .5f, .98f)) { ui.onNode(isRoot()).performTouchInput { down(Offset(width * x, height * .25f)); up() }; tick() }
        assertEquals(Phase.MENU, play.phase); assertEquals(before, play.town.pieces); assertEquals(Kind.STONE, play.kind); assertFalse(play.life.kiro.running)
    }
    /** Ist der Ton aus, hört man auch keine Wellen: Dann schaltet die Kachel sie ein und muss das auch sagen. */
    @Test fun theWavesTileSaysWhatItDoes() {
        tap("Los"); tap("Pause"); tap("Wellen an"); tap("Weiterbauen"); tap("Ton aus"); tap("Pause"); assertTrue("Ton aus, Wellen gemerkt", there("Wellen an")); assertFalse(there("Wellen aus"))
        tap("Wellen an"); assertTrue(play.sound && play.waves); assertTrue(there("Wellen aus"))
    }

    @Test fun theHookTakesTheBoatAndNotTheHouse() {
        tap("Los"); tapField(4); tapField(4); tap("Ein Schiff"); tapField(4); assertEquals(1, play.town.boats.size); tick(4000); tap("Wegnehmen")
        val field = ui.onNodeWithContentDescription("Hafen"); val d = ui.activity.resources.displayMetrics.density; val sea = field.fetchSemanticsNode().size.let { Layout(it.width.toFloat(), it.height.toFloat(), 92 * d, d, 6 * d).sea / it.height }
        tapField(4, sea); assertEquals(0, play.town.boats.size); assertEquals(2, play.town.heights[4]); tick(400)
        // An der leeren Kaimauer zeigt der Rahmen auf keinen Stein, und Loslassen nimmt auch keinen.
        field.performTouchInput { down(Offset(width * 4.5f / COLS, height * sea)) }; tick(); assertEquals(null, play.target); field.performTouchInput { up() }; tick(); assertEquals(2, play.town.heights[4])
    }

    private fun every(choose: (String) -> Unit) {
        voice(); tap("Los")
        // Der Baustein ist schon gewählt und meldet sich darum erst, wenn man von einem anderen zu ihm zurückkommt.
        for (k in Kind.entries.drop(1) + Kind.STONE) {
            choose(k.spoken.removeSuffix(".")); assertEquals(k, play.kind); assertEquals(k.spoken, tts.lastSpokenText); tapField(5)
            val p = play.town.pieces.single(); assertEquals(k, p.kind); assertTrue("$k steht dort, wo der Finger war", 5 in p.cols); assertEquals(k.w, (0 until COLS).count { c -> play.town.boatAt(c) != null || play.town.heights[c] > 0 }); assertEquals(if (k == Kind.BOAT) 0 else k.h, play.town.heights[5]); tap("Rückgängig"); assertTrue(play.town.pieces.isEmpty())
        }
        choose("Wegnehmen"); assertTrue(play.taking); assertEquals("Wegnehmen.", tts.lastSpokenText)
    }
    @Test fun allTenPiecesByFinger() = every(::tap)
    @Test fun allTenPiecesWithAScreenReader() { every { ui.onNodeWithContentDescription(it).performSemanticsAction(SemanticsActions.OnClick); tick() }; ui.onNodeWithContentDescription("Farbe").performSemanticsAction(SemanticsActions.OnClick); tick(); assertEquals(Zone.POTS, play.zone) }

    @Test fun allEightColours() {
        voice(); tap("Los")
        for ((i, name) in COLOR_NAMES.withIndex()) { tap("Farbe"); tap("Farbe " + name.removeSuffix(".")); assertEquals(name, tts.lastSpokenText.replace("ß", "ss")); assertEquals(Zone.TRAY, play.zone); assertFalse("Die Reihe ist wieder zu", there("Farbe Rot")); tapField(5); assertEquals(i, play.town.pieces.single().color); tap("Rückgängig") }
    }
    @Test fun aSecondTapOnThePotClosesIt() { tap("Los"); tap("Farbe"); assertTrue(there("Farbe Rot")); tap("Farbe"); assertEquals(Zone.TRAY, play.zone); assertFalse(there("Farbe Rot")) }

    @Test fun pauseAndSoundByFinger() {
        voice(); tap("Los"); tap("Pause"); assertEquals(Phase.MENU, play.phase); assertEquals("Weiterbauen, oder fertig für heute?", tts.lastSpokenText); tap("Weiterbauen")
        tap("Ton aus"); assertTrue(there("Ton an")); tap("Ein Dach"); assertEquals("Es bleibt still", "Weiterbauen, oder fertig für heute?", tts.lastSpokenText); tap("Ton an"); assertEquals("Der Ton ist an.", tts.lastSpokenText); assertTrue(play.sound)
        tap("Ton aus"); ui.activityRule.scenario.recreate(); tick(); assertFalse("Auch nach dem Neustart", play.sound); assertTrue(there("Ton an"))
    }
    @Test fun atNightTheTownIsLeftAlone() {
        tap("Los"); tapField(4); val before = play.town.pieces; tap("Pause"); tap("Fertig für heute"); for (c in listOf(0, 4, 7, 10, 13)) tapField(c); assertEquals(Phase.NIGHT, play.phase); assertEquals(before, play.town.pieces); tap("Weiterbauen"); assertEquals(Phase.BUILD, play.phase); assertEquals(before, play.town.pieces)
    }
    @Test fun reducedMotionOfTheDeviceReachesTheGame() { assertFalse(play.life.calm); android.animation.ValueAnimator::class.java.getMethod("setDurationScale", Float::class.javaPrimitiveType).invoke(null, 0f); ui.activityRule.scenario.recreate(); tick(); assertTrue(play.life.calm) }

    // --- Neustart durch das System ---

    private fun again() { val old = play; ui.activityRule.scenario.recreate(); tick(); assertTrue(old !== play) }
    @Test fun processDeathOnEveryPage() {
        again(); assertEquals(Phase.HELLO, play.phase); tap("Los"); tapField(4); val before = play.town.pieces
        tap("Farbe"); again(); assertEquals(Phase.BUILD, play.phase); assertEquals(Zone.FIELD, play.zone); assertFalse(there("Farbe Rot"))
        tap("Pause"); again(); assertEquals("Aus dem Menü geht es zum Bauen", Phase.BUILD, play.phase); assertEquals(before, play.town.pieces)
    }
    @Test fun processDeathAtNight() {
        tap("Los"); tapField(4); val before = play.town.pieces; tap("Pause"); tap("Fertig für heute"); again(); assertEquals(Phase.NIGHT, play.phase); tap("Weiterbauen"); assertEquals(Phase.BUILD, play.phase); assertEquals(before, play.town.pieces)
        tap("Pause"); tap("Fertig für heute"); again(); tick(3000); tap("Tschüss"); assertTrue(ui.activity.isFinishing)
    }
    /** Was das Gerät im Hintergrund wirklich spielen soll; -1 ist Stille. */
    private val waves get() = ui.activity.ears.let { e -> app.meinplayer.spiel.DeviceEars::class.java.getDeclaredField("wanted").apply { isAccessible = true }.getInt(e) }
    @Test fun theWavesStopWhileHidden() {
        fun away() { ui.activityRule.scenario.moveToState(androidx.lifecycle.Lifecycle.State.STARTED); assertEquals(-1, waves); ui.activityRule.scenario.moveToState(androidx.lifecycle.Lifecycle.State.RESUMED); tick() }
        tap("Los"); assertEquals(-1, waves); tap("Pause"); tap("Wellen an"); assertEquals(0, waves); away(); assertEquals("Sie kommen wieder", 0, waves)
        tap("Weiterbauen"); tap("Ton aus"); assertEquals(-1, waves); away(); assertEquals("Ohne Ton bleiben sie aus", -1, waves)
    }

    // --- Abgebrochene Gesten ---

    @Test fun aCancelledGestureBuildsNothing() {
        tap("Los"); val field = ui.onNodeWithContentDescription("Hafen"); field.performTouchInput { down(Offset(width * .3f, height * .4f)); moveTo(Offset(width * .5f, height * .4f)) }; tick(); assertTrue(play.hover); field.performTouchInput { cancel() }; tick(); assertFalse(play.hover); assertTrue(play.town.pieces.isEmpty())
        val window = ui.onNodeWithContentDescription("Ein Fenster"); window.performTouchInput { down(center); moveBy(Offset(0f, -60f)); moveBy(Offset(0f, -height * 3f)) }; tick(); assertTrue(play.hover); window.performTouchInput { cancel() }; tick(); assertFalse(play.hover); assertTrue(play.town.pieces.isEmpty())
        tapField(4); assertEquals("Danach geht alles wie immer", 1, play.town.pieces.size)
    }
    @Test fun aPiecePutBackIntoTheShelfIsNotBuilt() {
        tap("Los"); val window = ui.onNodeWithContentDescription("Ein Fenster"); window.performTouchInput { down(center); moveBy(Offset(0f, -60f)); moveBy(Offset(0f, -height * 3f)) }; tick(); assertTrue(play.hover)
        window.performTouchInput { moveBy(Offset(0f, height * 3f)); moveBy(Offset(0f, 60f)) }; tick(); assertFalse(play.hover); window.performTouchInput { up() }; tick(); assertTrue(play.town.pieces.isEmpty()); assertFalse(play.hover); assertEquals(Kind.WINDOW, play.kind)
    }
    @Test fun backWhilePullingBuildsNothingBehindTheMenu() {
        tap("Los"); val window = ui.onNodeWithContentDescription("Ein Fenster"); window.performTouchInput { down(center); moveBy(Offset(0f, -60f)); moveBy(Offset(0f, -height * 3f)) }; tick(); assertTrue(play.hover)
        back(); assertEquals(Phase.MENU, play.phase); window.performTouchInput { moveBy(Offset(20f, 0f)) }; tick(); assertFalse(play.hover); window.performTouchInput { up() }; tick(); assertEquals(Phase.MENU, play.phase); assertTrue(play.town.pieces.isEmpty())
    }

    @Test @Config(qualifiers = "w960dp-h540dp-land-television-xhdpi") fun aHeldArrowWalks() {
        press(KeyEvent.KEYCODE_DPAD_CENTER); val from = play.col; ui.runOnUiThread { for (r in 0..8) ui.activity.dispatchKeyEvent(KeyEvent(0, 0, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_RIGHT, r)) }; assertEquals("Jede zweite Wiederholung zählt", from + 5, play.col); assertTrue(play.town.pieces.isEmpty())
    }
}

private const val OLD = "klotzhafen 1\n\n1,s,0,4\n1,s,0,4;2,r,2,4"
