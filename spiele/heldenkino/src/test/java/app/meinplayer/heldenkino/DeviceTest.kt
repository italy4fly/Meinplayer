package app.meinplayer.heldenkino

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
import androidx.compose.ui.test.onAllNodesWithText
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
        override fun before() { val c = ApplicationProvider.getApplicationContext<android.app.Application>(); shadowOf(c.packageManager).addActivityIfNotPresent(ComponentName(c, CinemaActivity::class.java)); Baker.direct = true
            // Hier hören wir der Stimme des Geräts zu; mit Aufnahmen bliebe sie stumm.
            app.meinplayer.spiel.Takes.folder = java.io.File("gibt-es-nicht") }
        override fun after() { Baker.direct = false; app.meinplayer.spiel.Takes.folder = null }
    }
    @get:Rule(order = 1) val ui = createAndroidComposeRule<CinemaActivity>()
    private val play get() = ui.activity.play
    private fun tick(ms: Long = 300) { ui.mainClock.advanceTimeBy(ms); shadowOf(android.os.Looper.getMainLooper()).idle() }
    private fun press(code: Int, times: Int = 1) = repeat(times) { ui.runOnUiThread { ui.activity.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, code)); ui.activity.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, code)) }; tick(32) }
    private fun back() { ui.runOnUiThread { ui.activity.onBackPressedDispatcher.onBackPressed() }; tick() }
    private fun tap(name: String) { ui.onNodeWithContentDescription(name).performClick(); tick() }
    private fun shot(name: String) = ui.onNode(isRoot()).captureRoboImage("${System.getProperty("bilder")}/$name.png")
    @Before fun ruhig() { ui.mainClock.autoAdvance = false; tick() }

    /** Vom leeren Kino bis zum ersten eigenen Film, nur mit dem Finger. */
    @Test fun aHeroAndAFilmByTouch() {
        tap("Los"); assertEquals(Page.WORKSHOP, play.page); tap("Der Umhang"); tap("Farbe 3"); assertEquals(2, play.hero.second); tap("Das Zeichen"); repeat(play.sheets - 1) { tap("Mehr zeigen") }; play.tap(Id(Btn.OPTION, Emblem.OWN.ordinal)); tick()
        ui.onNodeWithContentDescription("Maltisch").performTouchInput { down(Offset(width * .15f, height * .3f)); moveTo(Offset(width * .45f, height * .3f)); up() }; tick()
        assertEquals("Auch ein schneller Strich hat keine Löcher", listOf(1, 2, 3, 4), (0 until HALF).filter { play.hero.drawing.painted(it, 2) }); tap("Rückgängig"); assertEquals(0L, play.hero.drawing); tap("Fertig"); tap("Fertig"); assertEquals(Page.CARD, play.page)
        tap("Film machen"); tap("Bild 2"); tap("Was passiert?"); play.tap(Id(Btn.OPTION, 0)); tick(); tap("Film ab"); assertEquals(Page.SHOW, play.page); tick(4000)
        tap("Pause"); assertTrue(play.paused); val t = play.show!!.tick; tick(1000); assertEquals("In der Pause steht alles still", t, play.show!!.tick); tap("Weiter"); tick(500); assertTrue(play.show!!.tick != t)
        tap("Pause"); tap("Aufhören"); assertEquals(Page.COMIC, play.page)
    }

    @Test @Config(sdk = [26, 36]) fun oldAndNewAndroid() { tap("Los"); play.tap(Id(Btn.OPTION, 1)); tick(500); shot("android-${android.os.Build.VERSION.SDK_INT}"); assertEquals(1, play.world.heroes.size) }

    /** Beim Zuschauen berührt niemand das Bild. Der Bildschirm bleibt trotzdem an, aber nur solange der Film läuft, und wer weggeht, verpasst nichts. */
    @Test fun theScreenStaysOnDuringTheFilmOnly() {
        fun on(v: android.view.View): Boolean = v.keepScreenOn || v is android.view.ViewGroup && (0 until v.childCount).any { on(v.getChildAt(it)) }
        fun lit() = on(ui.activity.window.decorView)
        tap("Los"); assertFalse(lit()); tap("Fertig"); tap("Film machen"); play.tap(Id(Btn.TAB, Tab.DEED.ordinal)); tick(); play.tap(Id(Btn.OPTION, 0)); tick(); tap("Film ab"); assertEquals(Page.SHOW, play.page); tick(1000); assertTrue(lit())
        tap("Pause"); assertFalse(lit()); tap("Weiter"); assertTrue(lit())
        ui.activityRule.scenario.moveToState(Lifecycle.State.STARTED); ui.activityRule.scenario.moveToState(Lifecycle.State.RESUMED); tick(); assertTrue(play.paused); assertFalse(lit())
        tap("Aufhören"); assertFalse(lit())
    }

    private fun bigEnough(least: Int) {
        tick(); val nodes = ui.onAllNodes(hasClickAction()); val all = nodes.fetchSemanticsNodes(); assertTrue(all.size >= least)
        for (i in all.indices) nodes[i].assertWidthIsAtLeast(63.5.dp).assertHeightIsAtLeast(63.5.dp)
        assertTrue("Alles hat einen Namen", all.all { n -> n.config.toString().let { "ContentDescription" in it || "Text" in it } })
    }
    private fun targets() { tap("Los"); bigEnough(20); play.tap(Id(Btn.OPTION, 1)); play.tap(Id(Btn.DONE)); tick(); bigEnough(5); play.tap(Id(Btn.STAR)); tick(); bigEnough(18) }
    @Test fun targetsOnTheTablet() = targets()
    @Test @Config(qualifiers = "w800dp-h360dp-land-xhdpi") fun targetsOnThePhone() = targets()

    @Test @Config(qualifiers = "w960dp-h540dp-land-television-xhdpi") fun televisionWithRemote() {
        assertTrue("Der Rahmen ist von Anfang an da", play.keys); press(KeyEvent.KEYCODE_DPAD_CENTER); assertEquals(Page.WORKSHOP, play.page)
        press(KeyEvent.KEYCODE_DPAD_RIGHT); press(KeyEvent.KEYCODE_DPAD_CENTER); assertEquals(Shape.entries[1], play.hero.shape)
        press(KeyEvent.KEYCODE_DPAD_UP); assertEquals(Btn.AREA, play.focus.key); press(KeyEvent.KEYCODE_DPAD_RIGHT, 9); assertEquals("Der Rahmen bleibt am Rand stehen", Btn.AREA, play.focus.key); press(KeyEvent.KEYCODE_DPAD_LEFT, 9); assertTrue(play.focus.key in setOf(Btn.HOME, Btn.SOUND))
        ui.runOnUiThread { for (r in 0..20) ui.activity.dispatchKeyEvent(KeyEvent(0, 0, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_RIGHT, r)) }
        back(); assertEquals(Page.FOYER, play.page); press(KeyEvent.KEYCODE_DPAD_RIGHT); press(KeyEvent.KEYCODE_DPAD_LEFT, 3); assertEquals(Btn.WORKSHOP, play.focus.key)
        back(); assertTrue(play.menu); press(KeyEvent.KEYCODE_DPAD_RIGHT); press(KeyEvent.KEYCODE_DPAD_CENTER); assertEquals(Page.NIGHT, play.page); back(); assertFalse(ui.activity.isFinishing); tick(3000); back(); assertTrue(ui.activity.isFinishing)
    }

    /** Zweimal schnell auf dieselbe Stelle, so wie Kinder tippen. */
    private fun twice(name: String) { val r = ui.onNodeWithContentDescription(name).fetchSemanticsNode().boundsInRoot; val at = r.center; repeat(2) { ui.onNode(isRoot()).performTouchInput { down(at); up() }; tick(130) } }
    private fun comic() { tap("Los"); play.tap(Id(Btn.OPTION, 1)); play.tap(Id(Btn.DONE)); play.tap(Id(Btn.STAR)); tick(); assertEquals(Page.COMIC, play.page) }
    /** Der zweite Tipp gilt dem Knopf, der eben noch dort war, nicht dem, was darunter erschienen ist. */
    @Test fun aDoubleTapNeverHitsWhatJustAppeared() {
        comic(); twice("Film ab"); assertEquals(Page.SHOW, play.page); assertFalse("Der Film läuft", play.paused)
        tick(500); tap("Pause"); assertTrue("Später hält ein Tipp ihn an", play.paused); tick(500); twice("Weiter"); assertEquals(Page.SHOW, play.page); assertFalse("Der Film läuft weiter", play.paused)
        tick(500); tap("Pause"); tap("Aufhören"); assertEquals(Page.COMIC, play.page); play.tap(Id(Btn.ACTION)); ui.runOnUiThread { var n = 0; while (play.page == Page.SHOW && n++ < 20_000) { play.show!!.hold = false; play.step() } }; tick(500); assertEquals(Page.POSTER, play.page); twice("Film anschauen"); assertEquals(Page.SHOW, play.page); assertFalse(play.paused)
        tick(500); tap("Pause"); tap("Aufhören"); tap("Ins Foyer"); tap("Pause"); assertTrue(play.menu); tick(500); twice("Weiter"); assertFalse(play.menu); assertEquals("Das Foyer bleibt offen", Page.FOYER, play.page)
        repeat(2) { play.tap(Id(Btn.WORKSHOP)); play.tap(Id(Btn.NEW)); play.tap(Id(Btn.DONE)); play.tap(Id(Btn.HOME)) }; tick(); assertEquals(3, play.world.heroes.size); play.tap(Id(Btn.WORKSHOP)); play.tap(Id(Btn.HERO, 1)); tick(500); twice("Weglegen"); assertEquals("Nur einer macht Ferien", 2, play.world.heroes.size); assertEquals(Page.HEROES, play.page)
    }
    @Test @Config(qualifiers = "w960dp-h540dp-land-television-xhdpi") fun aDoublePressNeverStopsTheFilm() {
        fun ok() { press(KeyEvent.KEYCODE_DPAD_CENTER); tick(100) }
        play.press(Id(Btn.START)); play.press(Id(Btn.OPTION, 1)); play.press(Id(Btn.DONE)); tick(500); assertEquals(Btn.STAR, play.focus.key); ok(); tick(500); press(KeyEvent.KEYCODE_DPAD_UP); walk(KeyEvent.KEYCODE_DPAD_RIGHT, Btn.ACTION)
        ok(); ok(); assertEquals(Page.SHOW, play.page); assertFalse("Der Film läuft", play.paused); tick(500); ok(); assertTrue(play.paused); tick(500); ok(); ok(); assertFalse("Der Film läuft weiter", play.paused); tick(500); ok(); assertTrue(play.paused)
    }

    /** Am Maltisch mit der Fernbedienung, nur mit den Pfeilen und OK. */
    private fun table() { play.press(Id(Btn.START)); play.press(Id(Btn.AREA, Area.EMBLEM.ordinal)); play.press(Id(Btn.MORE)); play.press(Id(Btn.OPTION, Emblem.OWN.ordinal)); tick(500); assertEquals(Page.PAINT, play.page); assertTrue(play.keys) }
    private fun walk(code: Int, to: Btn) { var n = 0; while (play.focus.key != to) { press(code); assertTrue("Kein Weg zu $to", n++ < 20) } }
    @Test @Config(qualifiers = "w960dp-h540dp-land-television-xhdpi") fun theRemoteDraws() {
        table(); assertEquals(Id(Btn.CELL, 34), play.focus); press(KeyEvent.KEYCODE_DPAD_CENTER); press(KeyEvent.KEYCODE_DPAD_LEFT); press(KeyEvent.KEYCODE_DPAD_CENTER); press(KeyEvent.KEYCODE_DPAD_UP); press(KeyEvent.KEYCODE_DPAD_CENTER); val three = cell(4, 3) or cell(3, 3) or cell(3, 2); assertEquals(three, play.hero.drawing); assertTrue("Rechts malt mit", play.hero.drawing.painted(5, 3) && play.hero.drawing.painted(6, 2))
        press(KeyEvent.KEYCODE_DPAD_CENTER); val two = cell(4, 3) or cell(3, 3); assertEquals("Noch einmal OK macht das Feld leer", two, play.hero.drawing)
        walk(KeyEvent.KEYCODE_DPAD_RIGHT, Btn.CLEAR); press(KeyEvent.KEYCODE_DPAD_CENTER); assertEquals(0L, play.hero.drawing); walk(KeyEvent.KEYCODE_DPAD_UP, Btn.UNDO); press(KeyEvent.KEYCODE_DPAD_CENTER); assertEquals("Das Blatt ist wieder da", two, play.hero.drawing); walk(KeyEvent.KEYCODE_DPAD_DOWN, Btn.DONE); press(KeyEvent.KEYCODE_DPAD_CENTER)
        assertEquals(Page.WORKSHOP, play.page); assertEquals(Id(Btn.OPTION, Emblem.OWN.ordinal), play.focus); assertEquals(two, play.world.heroes.single().drawing)
    }
    @Test @Config(qualifiers = "w960dp-h540dp-land-television-xhdpi") fun theOwnSignIsStillThere() {
        table(); press(KeyEvent.KEYCODE_DPAD_CENTER); play.press(Id(Btn.DONE)); tick(500); press(KeyEvent.KEYCODE_DPAD_LEFT); val other = play.focus.n; assertEquals(Btn.OPTION, play.focus.key); assertTrue(other != Emblem.OWN.ordinal); press(KeyEvent.KEYCODE_DPAD_CENTER); assertEquals(Emblem.entries[other], play.hero.emblem); assertEquals(cell(4, 3), play.hero.drawing)
        press(KeyEvent.KEYCODE_DPAD_RIGHT); press(KeyEvent.KEYCODE_DPAD_CENTER); assertEquals(Emblem.OWN, play.hero.emblem); assertEquals("Beim zweiten Mal bleibt die Werkstatt offen", Page.WORKSHOP, play.page); assertEquals(cell(4, 3), play.hero.drawing); walk(KeyEvent.KEYCODE_DPAD_DOWN, Btn.BRUSH); press(KeyEvent.KEYCODE_DPAD_CENTER); assertEquals(Page.PAINT, play.page)
    }
    @Test @Config(qualifiers = "w960dp-h540dp-land-television-xhdpi") fun aHeldArrowWalksAndAHeldOkChoosesOnce() {
        fun hold(code: Int, n: Int) = ui.runOnUiThread { for (r in 0 until n) ui.activity.dispatchKeyEvent(KeyEvent(0, 0, KeyEvent.ACTION_DOWN, code, r)); ui.activity.dispatchKeyEvent(KeyEvent(0, 0, KeyEvent.ACTION_UP, code, 0)) }
        table(); hold(KeyEvent.KEYCODE_DPAD_LEFT, 5); assertEquals("Der Rahmen wandert mehrere Felder", Id(Btn.CELL, 31), play.focus); hold(KeyEvent.KEYCODE_DPAD_LEFT, 20); assertEquals("und bleibt am Rand", Id(Btn.CELL, 30), play.focus)
        hold(KeyEvent.KEYCODE_DPAD_CENTER, 20); assertEquals("Ein Feld, nicht zwanzigmal an und aus", cell(0, 3), play.hero.drawing); assertEquals(Page.PAINT, play.page)
    }

    /** Das System beendet die App im Hintergrund, mitten im Comic und sogar mitten im Film. */
    @Test fun processDeathKeepsEverything() {
        tap("Los"); play.tap(Id(Btn.OPTION, 1)); play.tap(Id(Btn.DONE)); play.tap(Id(Btn.STAR)); play.tap(Id(Btn.DICE)); tick(); val world = play.world; val old = play
        ui.activityRule.scenario.recreate(); tick(); assertTrue(old !== play); assertEquals(Page.COMIC, play.page); assertEquals(world, play.world); assertEquals(world.films[0], play.film)
        tap("Film ab"); tick(2000); ui.activityRule.scenario.recreate(); tick(); assertEquals("Nach dem Film-Abbruch liegt der Comic da", Page.COMIC, play.page); assertEquals(world.films[0].panels, play.film!!.panels)
    }
    /** So wie auf dem Gerät: Gemalt wird im Hintergrund, und der Film wartet, bis seine Kulisse steht. */
    @Test fun paintingBehindTheScenes() {
        Baker.direct = false; tap("Los"); play.tap(Id(Btn.OPTION, 1)); play.tap(Id(Btn.DONE)); play.tap(Id(Btn.STAR)); tick(); play.tap(Id(Btn.DICE)); tick()
        play.tap(Id(Btn.ACTION)); var n = 0; while (play.show!!.act != Act.PLAY && n++ < 600) { tick(200); Thread.sleep(20) }; assertEquals(Act.PLAY, play.show!!.act)
        tick(1500); shot("hintergrund"); while (play.page == Page.SHOW && n++ < 1500) { tick(200); Thread.sleep(10)
            // Ein Gerät zeichnet immerzu, hier zeichnet nur das Foto. Beim Zeichnen merkt der Film, dass die Kulisse steht.
            if (play.show?.hold == true) shot("hintergrund") }; assertEquals(Page.POSTER, play.page); Thread.sleep(300); tick(); shot("hintergrund-plakat")
    }
    @Test fun aBrokenFileIsKeptAside() { val s = ui.activity.store; s.flush(); s.file.writeText("Unsinn"); assertEquals(null, Store(ui.activity).load()); assertEquals("Unsinn", java.io.File(s.file.path + ".kaputt").readText()) }

    @Test fun nothingRunsWhileHidden() {
        tap("Los"); val t = play.tick; tick(500); assertTrue(play.tick > t); ui.activityRule.scenario.moveToState(Lifecycle.State.STARTED); val hidden = play.tick; tick(1000); assertEquals(hidden, play.tick)
        ui.activityRule.scenario.moveToState(Lifecycle.State.RESUMED); tick(500); assertTrue(play.tick - hidden in 5..60)
    }
    @Test fun itSpeaksGermanWhenItCan() {
        val tts = shadowOf(ShadowTextToSpeech.getLastTextToSpeechInstance()); ShadowTextToSpeech.addLanguageAvailability(java.util.Locale.GERMANY); tts.onInitListener.onInit(TextToSpeech.SUCCESS); tick(); tick()
        assertEquals("Willkommen im Heldenkino.", tts.lastSpokenText); tap("Los"); assertEquals("Hallo. Wie soll dein Held aussehen?", tts.lastSpokenText)
    }
    @Test fun withoutAVoiceParentsAreToldOnce() {
        shadowOf(ShadowTextToSpeech.getLastTextToSpeechInstance()).onInitListener.onInit(TextToSpeech.ERROR); tick(); tick(); ui.onNodeWithText("Für die Eltern", substring = true).assertExists(); shot("ohne-stimme")
        tap("Los"); assertTrue(ui.onAllNodesWithText("Für die Eltern", substring = true).fetchSemanticsNodes().isEmpty())
    }

    /** Beim Spielen eines Bildes entsteht fast kein Müll, sonst stockt das schwache Tablet beim Aufräumen. */
    @Test fun aLivingPictureMakesNoRubbish() {
        val bean = Class.forName("java.lang.management.ManagementFactory").getMethod("getThreadMXBean").invoke(null); val count = Class.forName("com.sun.management.ThreadMXBean").getMethod("getThreadAllocatedBytes", Long::class.java)
        fun bytes() = count.invoke(bean, Thread.currentThread().id) as Long
        val c = Canvas(Bitmap.createBitmap(480, 270, Bitmap.Config.ARGB_8888)); var worst = 0L; var which: Deed? = null
        for (d in Deed.entries) { val f = Film(1, HEROES.take(2), listOf(Panel(Place.MEADOW, Light.RAIN, Guest.DRAGON, Mood.HAPPY, Prop.BALL, d))); val s = Stage(Troupe(30f)); val p = f.panels[0]
            for (t in 0..520 step 4) s.draw(c, f, p, t.toFloat(), 150f, false); val before = bytes(); for (t in 0..520 step 4) s.draw(c, f, p, t.toFloat(), 150f, false); val used = (bytes() - before) / 131; if (used > worst) { worst = used; which = d } }
        println("Müll je Bild: höchstens $worst Bytes ($which)"); assertTrue("$which: $worst Bytes je Bild", worst < 6_000)
    }
}
