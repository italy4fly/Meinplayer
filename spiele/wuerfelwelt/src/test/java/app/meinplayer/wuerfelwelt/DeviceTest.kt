package app.meinplayer.wuerfelwelt

import android.content.ComponentName
import android.graphics.Bitmap
import android.graphics.Canvas
import android.speech.tts.TextToSpeech
import android.view.KeyEvent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.getUnclippedBoundsInRoot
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
        override fun before() { val c = ApplicationProvider.getApplicationContext<android.app.Application>(); shadowOf(c.packageManager).addActivityIfNotPresent(ComponentName(c, CubeActivity::class.java)); Baker.direct = true
            // Hier hören wir der Stimme des Geräts zu; mit Aufnahmen bliebe sie stumm.
            app.meinplayer.spiel.Takes.folder = java.io.File("gibt-es-nicht") }
        override fun after() { Baker.direct = false; app.meinplayer.spiel.Takes.folder = null }
    }
    @get:Rule(order = 1) val ui = createAndroidComposeRule<CubeActivity>()
    private val play get() = ui.activity.play
    private fun tick(ms: Long = 300) { ui.mainClock.advanceTimeBy(ms); shadowOf(android.os.Looper.getMainLooper()).idle() }
    private fun press(code: Int, times: Int = 1) = repeat(times) { ui.runOnUiThread { ui.activity.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, code)); ui.activity.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, code)) }; tick() }
    private fun back() { ui.runOnUiThread { ui.activity.onBackPressedDispatcher.onBackPressed() }; tick() }
    private fun tap(name: String) { ui.onNodeWithContentDescription(name).performClick(); tick() }
    private fun shot(name: String) = ui.onNode(isRoot()).captureRoboImage("${System.getProperty("bilder")}/$name.png")
    private fun touch(cell: Int) { val v = play.view; ui.onNodeWithContentDescription("Insel").performTouchInput { down(Offset(play.port.screenX(v, cell), play.port.screenY(v, cell))) }; tick(200); ui.onNodeWithContentDescription("Insel").performTouchInput { up() }; tick(400) }
    @Before fun ruhig() { ui.mainClock.autoAdvance = false; tick() }

    /** Vom ersten Tipp bis zum Funkelstein und zum ersten fertigen Turm, nur mit dem Finger. */
    @Test fun buildByTouch() {
        tap("Los"); assertEquals(Page.WORLD, play.page); for (c in STAIRS) { touch(c); assertEquals(Block.RED, play.world[c]) }; tick(4500); tap("Schaufel"); touch(Land.MEADOW.treasure[0]); assertTrue(play.knows(Block.SPARK)); tap("Rückgängig"); assertEquals(Block.SPARK, play.world[Land.MEADOW.treasure[0]])
        tap("Baupläne"); tap("Bauplan Kleiner Turm"); tick(3000); var n = 0; while (play.plan != null && n++ < 40) { val s = play.sheet; if (s != null) { tap("Bündel mit ${s.left}"); tick(3000) } else { val c = play.scene(0f).next; if (c >= 0) touch(c) else tick(500) } }; assertEquals(setOf("turm"), play.s.done); tick(600); shot("finger")
    }
    /** Zwei Finger bauen nichts: Sie verschieben und wechseln zwischen nah und fern. */
    @Test fun twoFingers() {
        tap("Los"); touch(STAIRS[0]); val w = play.world; val v = play.view; val isle = ui.onNodeWithContentDescription("Insel")
        isle.performTouchInput { down(0, Offset(400f, 300f)); down(1, Offset(560f, 300f)) }; tick(); isle.performTouchInput { moveTo(0, Offset(430f, 330f)); moveTo(1, Offset(590f, 330f)); up(1); up(0) }; tick(); assertEquals(w, play.world); assertTrue(play.view != v)
        isle.performTouchInput { down(0, Offset(250f, 300f)); down(1, Offset(750f, 300f)) }; tick(); isle.performTouchInput { moveTo(0, Offset(450f, 300f)); moveTo(1, Offset(520f, 300f)); up(0); up(1) }; tick(); assertEquals(Zoom.FAR, play.view.zoom); assertEquals(w, play.world)
    }

    @Test @Config(sdk = [26, 36]) fun oldAndNewAndroid() { tap("Los"); touch(STAIRS[0]); tick(500); shot("android-${android.os.Build.VERSION.SDK_INT}"); assertEquals(Block.RED, play.world[STAIRS[0]]) }

    private fun bigEnough(least: Int) {
        tick(); val nodes = ui.onAllNodes(hasClickAction()); val all = nodes.fetchSemanticsNodes(); assertTrue("${all.size}", all.size >= least)
        for (i in all.indices) nodes[i].assertWidthIsAtLeast(63.5.dp).assertHeightIsAtLeast(63.5.dp)
        assertTrue("Alles hat einen Namen", all.all { n -> n.config.toString().let { "ContentDescription" in it || "Text" in it } })
    }
    private fun targets() { bigEnough(1); tap("Los"); bigEnough(14); tap("Baupläne"); bigEnough(9); tap("Bauplan Treppe"); bigEnough(6); tap("Vorbild"); tick(); back(); tap("Plan verlassen"); tap("Werkstatt"); bigEnough(12); tap("Zurück zur Insel"); tap("Pause"); bigEnough(5); tap("Meine Inseln"); bigEnough(3) }
    @Test fun targetsOnTheTablet() = targets()
    @Test @Config(qualifiers = "w800dp-h360dp-land-xhdpi") fun targetsOnThePhone() = targets()
    @Test @Config(qualifiers = "w800dp-h1280dp-port-mdpi") fun targetsUpright() = targets()

    @Test @Config(qualifiers = "w960dp-h540dp-land-television-xhdpi") fun televisionWithRemote() {
        val ok = KeyEvent.KEYCODE_DPAD_CENTER; assertTrue("Der Rahmen ist von Anfang an da", play.keys); press(ok); assertEquals(Page.WORLD, play.page); assertEquals(Btn.CELL, play.focus.key); press(KeyEvent.KEYCODE_DPAD_RIGHT); press(KeyEvent.KEYCODE_DPAD_LEFT); press(ok, 3); assertEquals(Lead.SPARK, play.s.lead)
        tick(5500); press(ok); assertTrue(play.knows(Block.SPARK)); back(); assertEquals(Btn.SHOVEL, play.focus.key); press(KeyEvent.KEYCODE_DPAD_RIGHT, 2); assertEquals(Btn.MAT, play.focus.key); press(ok); assertEquals(Btn.CELL, play.focus.key); val w = play.world; press(ok); assertEquals("Ein doppelter Druck nimmt nur die Farbe", w, play.world); tick(); press(ok); assertTrue(w != play.world)
        ui.runOnUiThread { for (r in 0..20) ui.activity.dispatchKeyEvent(KeyEvent(0, 0, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_RIGHT, r)) }; tick()
        back(); back(); assertTrue(play.menu); press(KeyEvent.KEYCODE_DPAD_RIGHT, 4); assertEquals(Btn.FINISH, play.focus.key); press(ok); assertEquals(Page.NIGHT, play.page); back(); assertFalse(ui.activity.isFinishing); tick(3000); back(); assertTrue(ui.activity.isFinishing)
    }

    /** Das System beendet die App im Hintergrund, mitten im Bauen und mitten in der Werkstatt. */
    @Test fun processDeathKeepsEverything() {
        tap("Los"); touch(STAIRS[0]); val w = play.world; val old = play; ui.activityRule.scenario.recreate(); tick(); assertTrue(old !== play); assertEquals(Page.WORLD, play.page); assertEquals(w, play.world); assertEquals(Lead.STAIR, play.s.lead); tap("Rückgängig"); assertEquals(Land.MEADOW.fresh, play.world)
        tap("Werkstatt"); tap("Feiner Sand"); tap("Ofen"); ui.activityRule.scenario.recreate(); tick(); assertEquals(Page.SHOP, play.page); assertTrue("Das Glas ist trotzdem da", play.knows(Block.GLASS))
    }
    private fun away(ms: Long = 1000) { ui.activityRule.scenario.moveToState(Lifecycle.State.STARTED); tick(ms); ui.activityRule.scenario.moveToState(Lifecycle.State.RESUMED); tick() }
    /** Ein Anruf, während der Finger aufliegt: Danach ist nichts gebaut, und der nächste Tipp baut wieder. */
    @Test fun aCallUnderTheFingerBuildsNothing() { tap("Los"); val isle = ui.onNodeWithContentDescription("Insel"); val w = play.world; val v = play.view; isle.performTouchInput { down(Offset(play.port.screenX(v, STAIRS[0]), play.port.screenY(v, STAIRS[0]))) }; tick(200); assertEquals(STAIRS[0], play.scene(0f).ghost); away(); isle.performTouchInput { up() }; tick(400); assertEquals(w, play.world); touch(STAIRS[0]); assertEquals(Block.RED, play.world[STAIRS[0]]) }
    /** Dasselbe, während sich das Rechenblatt füllt: Es füllt sich danach fertig, und der Plan geht weiter. */
    @Test fun aCallWhileTheSheetFills() { tap("Los"); tap("Baupläne"); tap("Bauplan Treppe"); tick(3000); var n = 0; while (play.sheet == null && n++ < 9) { val c = play.scene(0f).next; if (c >= 0) touch(c) else tick(500) }; tick(500); val w = play.world; tap("Bündel mit ${play.sheet!!.left}"); assertTrue(play.sheet!!.full); away(5000); assertTrue("Unterwegs läuft nichts", play.sheet?.full == true); tick(3500); assertEquals(null, play.sheet); assertEquals("treppe", play.plan?.id); assertEquals(w, play.world); touch(play.scene(0f).next); assertTrue(w != play.world) }
    /** Neu gestartet auf dem zweiten Blatt, bei den Landschaften und in der Nacht: Immer steht eine richtige Seite da, und der Rahmen liegt auf einem ihrer Knöpfe. */
    @Test @Config(qualifiers = "w800dp-h360dp-land-xhdpi") fun everyPageSurvivesANewStart() {
        fun again(page: Page) { val old = play; ui.activityRule.scenario.recreate(); tick(); assertTrue(old !== play); assertEquals(page, play.page); assertTrue("${play.focus}", play.focus in play.layout.boxes(play)) }
        tap("Los"); tap("Baupläne"); tap("Nächste Pläne"); assertEquals(1, play.leaf); again(Page.PLANS); tap("Zurück zur Insel"); tap("Pause"); tap("Meine Inseln"); tap("Neue Insel"); assertTrue(play.lands); again(Page.ISLES); tap("Neue Insel"); tap("Stille Bucht"); assertEquals(Land.BAY, play.isle.land); assertEquals(2, play.s.isles.size)
        tap("Pause"); tap("Fertig"); again(Page.NIGHT); tap("Weiterspielen"); assertEquals(Page.WORLD, play.page); assertEquals(Land.BAY, play.isle.land)
    }
    @Test @Config(qualifiers = "w960dp-h540dp-land-television-xhdpi") fun aHeldKeyBuildsOnce() { val ok = KeyEvent.KEYCODE_DPAD_CENTER; press(ok); assertEquals(Btn.CELL, play.focus.key); val w = play.world; tick(400); ui.runOnUiThread { for (r in 0..20) ui.activity.dispatchKeyEvent(KeyEvent(0, 0, KeyEvent.ACTION_DOWN, ok, r)); ui.activity.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, ok)) }; tick(); assertEquals(1, (0 until CELLS).count { w[it] != play.world[it] }) }

    /** So wie auf dem Gerät: Gemalt wird im Hintergrund, und nichts fehlt danach. */
    @Test fun paintingBehindTheScenes() {
        val b = Bitmap.createBitmap(1277, 798, Bitmap.Config.ARGB_8888); fun wait(n: Int) = repeat(n) { tick(100); ui.runOnUiThread { ui.activity.window.decorView.draw(Canvas(b)) }; Thread.sleep(30) }
        Baker.direct = false; tap("Los"); wait(60); touch(STAIRS[0]); wait(20); shot("hintergrund")
        val v = play.view; val c = at(8, 9, 2); val q = b.getPixel(play.port.screenX(v, c).toInt(), (play.port.screenY(v, c) - play.port.cube(v) * .4f).toInt()); assertTrue("Dort ist Wiese: ${Integer.toHexString(q)}", android.graphics.Color.green(q) > android.graphics.Color.blue(q) + 40)
        tap("Baupläne"); wait(40); shot("hintergrund-plaene")
    }
    @Test fun aBrokenFileIsKeptAside() { val s = ui.activity.store; s.flush(); s.file.writeText("Unsinn"); assertEquals(null, Store(ui.activity).load()); assertEquals("Unsinn", java.io.File(s.file.path + ".kaputt").readText()) }

    @Test fun nothingRunsWhileHidden() {
        tap("Los"); val t = play.tick; tick(500); assertTrue(play.tick > t); ui.activityRule.scenario.moveToState(Lifecycle.State.STARTED); val hidden = play.tick; tick(1000); assertEquals(hidden, play.tick)
        ui.activityRule.scenario.moveToState(Lifecycle.State.RESUMED); tick(500); assertTrue(play.tick - hidden in 5..60)
    }
    @Test fun itSpeaksGermanWhenItCan() {
        val tts = shadowOf(ShadowTextToSpeech.getLastTextToSpeechInstance()); ShadowTextToSpeech.addLanguageAvailability(java.util.Locale.GERMANY); tts.onInitListener.onInit(TextToSpeech.SUCCESS); tick(); tick()
        assertEquals("Hallo. Schön, dass du da bist.", tts.lastSpokenText); tap("Los"); tick(); assertTrue(tts.spokenTextList.toString(), tts.spokenTextList.any { "Treppe" in it })
    }
    @Test fun withoutAVoiceParentsAreToldOnce() { shadowOf(ShadowTextToSpeech.getLastTextToSpeechInstance()).onInitListener.onInit(TextToSpeech.ERROR); tick(); tick(); val hint = ui.onNodeWithText("Für die Eltern", substring = true).getUnclippedBoundsInRoot(); assertTrue("Der grosse Knopf bleibt frei", hint.bottom < ui.onNodeWithContentDescription("Los").getUnclippedBoundsInRoot().top); shot("ohne-stimme") }

    /** Beim Schieben in der Nacht entsteht fast kein Müll, sonst stockt das schwache Tablet beim Aufräumen. */
    @Test fun movingMakesNoRubbish() {
        val bean = Class.forName("java.lang.management.ManagementFactory").getMethod("getThreadMXBean").invoke(null); val count = Class.forName("com.sun.management.ThreadMXBean").getMethod("getThreadAllocatedBytes", Long::class.java)
        fun bytes() = count.invoke(bean, Thread.currentThread().id) as Long
        val c = Canvas(Bitmap.createBitmap(1277, 798, Bitmap.Config.ARGB_8888)); val p = Play(FakeShelf(FULL.copy(night = true)), FakeEars(), false); p.screen(Layout(960f, 600f, false), 1.33f); p.press(Id(Btn.START)); repeat(300) { p.step() }; val baker = Baker(); val s = Stage(baker, false)
        fun all() { for (i in 0 until 200) { p.pan(if (i % 100 < 50) 3f else -3f, 0f); p.step(); val e = p.scene(.5f); s.size(p.port); s.show(p.world, p.look); s.draw(c, p.folk, e) } }
        // Lädt Java nebenher einmal etwas nach, zählt das nicht: Es gilt der ruhigste Durchgang.
        all(); all(); val used = (1..3).minOf { val before = bytes(); all(); (bytes() - before) / 200 }; println("Müll je Bild: $used Bytes"); s.close(); baker.close(); assertTrue("$used Bytes je Bild", used < 6_000)
    }
}
