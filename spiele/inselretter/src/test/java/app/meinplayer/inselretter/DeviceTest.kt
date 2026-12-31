package app.meinplayer.inselretter

import android.content.ComponentName
import android.graphics.Bitmap
import android.graphics.Canvas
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
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ApplicationProvider
import app.meinplayer.spiel.Baker
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowTextToSpeech

/** Die echte Seite, bedient mit echten Fingern und echten Tasten. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w960dp-h600dp-land-213dpi")
class DeviceTest {
    // Das Spiel hat selbst keine App; für den Test kennt das System seine Seite trotzdem.
    @get:Rule(order = 0) val known = object : ExternalResource() {
        override fun before() { val c = ApplicationProvider.getApplicationContext<android.app.Application>(); shadowOf(c.packageManager).addActivityIfNotPresent(ComponentName(c, RescueActivity::class.java)); Baker.direct = true
            // Hier hören wir der Stimme des Geräts zu; mit Aufnahmen bliebe sie stumm.
            app.meinplayer.spiel.Takes.folder = java.io.File("gibt-es-nicht") }
        override fun after() { Baker.direct = false; app.meinplayer.spiel.Takes.folder = null }
    }
    @get:Rule(order = 1) val ui = createAndroidComposeRule<RescueActivity>()
    private val play get() = ui.activity.play
    private fun tick(ms: Long = 300) { ui.mainClock.advanceTimeBy(ms); shadowOf(android.os.Looper.getMainLooper()).idle() }
    private fun press(code: Int, times: Int = 1) = repeat(times) { ui.runOnUiThread { ui.activity.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, code)); ui.activity.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, code)) }; tick() }
    private fun back() { ui.runOnUiThread { ui.activity.onBackPressedDispatcher.onBackPressed() }; tick() }
    private fun tap(name: String) { ui.onNodeWithContentDescription(name).performClick(); tick() }
    private fun shot(name: String) = ui.onNode(isRoot()).captureRoboImage("${System.getProperty("bilder")}/$name.png")
    private fun ride() { var n = 0; while (play.mode == Mode.DRIVE && n++ < 400) tick(200); assertTrue(play.mode != Mode.DRIVE); tick(500) }
    private fun finger(vararg cells: Int) { val d = ui.activity.resources.displayMetrics.density; val f = Layout(ui.activity.resources.configuration.screenWidthDp.toFloat(), ui.activity.resources.configuration.screenHeightDp.toFloat(), false).field(play.page)
        fun at(c: Int) = Offset((f.x + (c.col + .5f) * f.u) * d, (f.y + (c.row + .5f) * f.u * DEEP) * d)
        ui.onNodeWithContentDescription("Insel").performTouchInput { down(at(cells[0])); for (c in cells.drop(1)) moveTo(at(c)); up() }; tick() }
    @Before fun ruhig() { ui.mainClock.autoAdvance = false; tick() }

    /** Vom ersten Tipp bis zum ersten geretteten Tier und zur ersten eigenen Insel, nur mit dem Finger. */
    @Test fun rescueAndBuildByTouch() {
        tap("Los"); assertEquals(Page.MAP, play.page); tap("Jorin"); tap("Fertig gewählt"); tap("Nach rechts"); tap("Nach rechts"); tap("Rückgängig"); assertEquals(1, play.trip!!.plans[0].size); finger(cell(3, 2), cell(4, 2)); assertEquals("Der Finger zieht den Weg weiter", 2, play.trip!!.plans[0].size)
        tap("Losfahren"); tick(500); assertEquals(Mode.DRIVE, play.mode); tap("Anhalten"); assertEquals(Mode.PLAN, play.mode); tap("Losfahren"); ride(); assertEquals(Mode.JOY, play.mode); assertEquals(listOf(0), play.world.done)
        tap("Zur Heimatinsel"); tap("Zur Heimatinsel"); assertEquals(Page.HOME, play.page); tap("Meine Inseln"); assertEquals(Page.BUILD, play.page); tap("Wasser"); finger(cell(4, 1), cell(4, 3)); assertEquals("Auch ein schneller Strich hat keine Löcher", listOf(cell(4, 1), cell(4, 2), cell(4, 3)), listOf(cell(4, 1), cell(4, 2), cell(4, 3)).filter { play.own.isle.grounds[it] == Ground.WATER })
        tap("Eine Brücke"); finger(cell(4, 2)); tap("Ein Tier, das Hilfe braucht"); finger(cell(5, 2)); tap("Spielen"); assertEquals(Page.MAP, play.page); tap("Fertig gewählt"); repeat(3) { tap("Nach rechts") }; tap("Losfahren"); ride(); assertEquals(Mode.JOY, play.mode); shot("finger")
    }

    @Test @Config(sdk = [26, 36]) fun oldAndNewAndroid() { tap("Los"); tap("Fertig gewählt"); tap("Nach rechts"); tick(500); shot("android-${android.os.Build.VERSION.SDK_INT}"); assertEquals(1, play.trip!!.plans[0].size) }

    private fun bigEnough(least: Int) {
        tick(); val nodes = ui.onAllNodes(hasClickAction()); val all = nodes.fetchSemanticsNodes(); assertTrue("${all.size}", all.size >= least)
        for (i in all.indices) nodes[i].assertWidthIsAtLeast(63.5.dp).assertHeightIsAtLeast(63.5.dp)
        assertTrue("Alles hat einen Namen", all.all { n -> n.config.toString().let { "ContentDescription" in it || "Text" in it } })
    }
    private fun targets() { bigEnough(1); tap("Los"); bigEnough(8); tap("Fertig gewählt"); tap("Nach rechts"); bigEnough(12); tap("Zur Heimatinsel"); bigEnough(10); tap("Zur Heimatinsel"); tap("Meine Inseln"); bigEnough(15) }
    @Test fun targetsOnTheTablet() = targets()
    @Test @Config(qualifiers = "w800dp-h360dp-land-xhdpi") fun targetsOnThePhone() = targets()
    @Test @Config(qualifiers = "w800dp-h1280dp-port-mdpi") fun targetsUpright() = targets()
    @Test @Config(qualifiers = "w852dp-h883dp-port-mdpi") fun targetsUnfolded() = targets()

    @Test @Config(qualifiers = "w960dp-h540dp-land-television-xhdpi") fun televisionWithRemote() {
        val ok = KeyEvent.KEYCODE_DPAD_CENTER; assertTrue("Der Rahmen ist von Anfang an da", play.keys); press(ok); assertEquals(Page.MAP, play.page); press(KeyEvent.KEYCODE_DPAD_DOWN, 4); assertTrue(play.focus.key in setOf(Btn.CHECK, Btn.COLOR)); press(KeyEvent.KEYCODE_DPAD_RIGHT); assertEquals(Btn.CHECK, play.focus.key); press(ok); assertEquals(Mode.PLAN, play.mode)
        assertEquals("Beim ersten Mal steht der Rahmen auf dem richtigen Pfeil", Id(Btn.ARROW, Go.RIGHT.ordinal), play.focus); press(ok, 2); press(KeyEvent.KEYCODE_DPAD_DOWN, 2); assertEquals(Btn.GO, play.focus.key); press(ok); assertEquals(Mode.DRIVE, play.mode); ride(); assertEquals(Mode.JOY, play.mode); assertEquals(Btn.ONWARD, play.focus.key)
        ui.runOnUiThread { for (r in 0..20) ui.activity.dispatchKeyEvent(KeyEvent(0, 0, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_RIGHT, r)) }
        back(); assertEquals(Page.CHART, play.page); assertEquals(Btn.MISSION, play.focus.key); back(); assertEquals(Page.HOME, play.page); back(); assertTrue(play.menu); press(KeyEvent.KEYCODE_DPAD_RIGHT); press(ok); assertEquals(Page.NIGHT, play.page); back(); assertFalse(ui.activity.isFinishing); tick(3000); back(); assertTrue(ui.activity.isFinishing)
    }

    /** Das System beendet die App im Hintergrund, mitten im Plan und sogar mitten in der Fahrt. */
    @Test fun processDeathKeepsEverything() {
        tap("Los"); tap("Nelja"); tap("Fertig gewählt"); repeat(3) { tap("Nach rechts") }; val trip = play.trip; val old = play; ui.activityRule.scenario.recreate(); tick(); assertTrue(old !== play); assertEquals(Page.MAP, play.page); assertEquals(Mode.PLAN, play.mode); assertEquals(trip, play.trip)
        tap("Losfahren"); tick(400); assertEquals(Mode.DRIVE, play.mode); ui.activityRule.scenario.recreate(); tick(); assertEquals("Nach der unterbrochenen Fahrt liegt der Plan da", Mode.PLAN, play.mode); assertEquals(trip!!.plans, play.trip!!.plans)
    }
    /** So wie auf dem Gerät: Gemalt wird im Hintergrund, und nichts fehlt danach. */
    @Test fun paintingBehindTheScenes() { Baker.direct = false; tap("Los"); repeat(60) { tick(100); Thread.sleep(30) }; tap("Fertig gewählt"); repeat(20) { tick(100); Thread.sleep(30) }; shot("hintergrund"); tap("Zur Heimatinsel"); repeat(40) { tick(100); Thread.sleep(30) }; shot("hintergrund-karte") }
    @Test fun aBrokenFileIsKeptAside() { val s = ui.activity.store; s.flush(); s.file.writeText("Unsinn"); assertEquals(null, Store(ui.activity).load()); assertEquals("Unsinn", java.io.File(s.file.path + ".kaputt").readText()) }

    @Test fun nothingRunsWhileHidden() {
        tap("Los"); val t = play.tick; tick(500); assertTrue(play.tick > t); ui.activityRule.scenario.moveToState(Lifecycle.State.STARTED); val hidden = play.tick; tick(1000); assertEquals(hidden, play.tick)
        ui.activityRule.scenario.moveToState(Lifecycle.State.RESUMED); tick(500); assertTrue(play.tick - hidden in 5..60)
    }
    @Test fun itSpeaksGermanWhenItCan() {
        val tts = shadowOf(ShadowTextToSpeech.getLastTextToSpeechInstance()); ShadowTextToSpeech.addLanguageAvailability(java.util.Locale.GERMANY); tts.onInitListener.onInit(TextToSpeech.SUCCESS); tick(); tick()
        assertEquals("Hallo. Schön, dass du da bist. Das Inselboot wartet.", tts.lastSpokenText); tap("Los"); assertTrue("Lamm" in tts.lastSpokenText)
    }
    @Test fun withoutAVoiceParentsAreToldOnce() { shadowOf(ShadowTextToSpeech.getLastTextToSpeechInstance()).onInitListener.onInit(TextToSpeech.ERROR); tick(); tick(); ui.onNodeWithText("Für die Eltern", substring = true).assertExists(); shot("ohne-stimme") }

    /** Während der Fahrt entsteht fast kein Müll, sonst stockt das schwache Tablet beim Aufräumen. */
    @Test fun aDriveMakesNoRubbish() {
        val bean = Class.forName("java.lang.management.ManagementFactory").getMethod("getThreadMXBean").invoke(null); val count = Class.forName("com.sun.management.ThreadMXBean").getMethod("getThreadAllocatedBytes", Long::class.java)
        fun bytes() = count.invoke(bean, Thread.currentThread().id) as Long
        val c = Canvas(Bitmap.createBitmap(960, 600, Bitmap.Config.ARGB_8888)); var worst = 0L; var which = -1
        for ((n, m) in MISSIONS.withIndex()) { val i = m.isle; val kit = Kit(40f, i.land); val s = Stage(kit, kit.cast(i), 60f, 60f, false); val cars = Array<Car?>(4) { kit.car(Helper.entries[it], it) }; val way = i.solve(m.best, true)!!; val tour = i.drive(m.best, List(m.best.size) { w -> way.filter { it.first == w }.map { it.second } }); s.crew(m.best)
            fun all() { for ((q, b) in tour.beats.withIndex()) for (k in 0..3) { s.ground(c, b.before, b, k / 4f, q * 40f + k); s.actors(c, b.before, m.best, cars, b, k / 4f, q * 40f + k, Mode.DRIVE, null, 0f, b.who); s.gulls(c, 960f, q * 40f + k) } }
            all(); val before = bytes(); all(); val used = (bytes() - before) / (tour.beats.size * 4); if (used > worst) { worst = used; which = n } }
        println("Müll je Bild: höchstens $worst Bytes (Einsatz ${which + 1})"); assertTrue("Einsatz ${which + 1}: $worst Bytes je Bild", worst < 6_000)
    }
}
