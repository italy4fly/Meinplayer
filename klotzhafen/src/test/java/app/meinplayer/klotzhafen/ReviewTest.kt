package app.meinplayer.klotzhafen

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import app.meinplayer.spiel.Key
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Ungeduldige Kinder tippen daneben, bauen alles voll und bauen weiter, während Kiro schon läuft. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w1280dp-h800dp-land-mdpi")
class ReviewTest {
    // Hier hören wir der Stimme des Geräts zu; mit Aufnahmen bliebe sie stumm.
    @get:Rule(order = -1) val device = object : org.junit.rules.ExternalResource() { override fun before() { app.meinplayer.spiel.Takes.folder = java.io.File("gibt-es-nicht") }; override fun after() { app.meinplayer.spiel.Takes.folder = null } }
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()
    private val play get() = ui.activity.play
    private fun tick(ms: Long = 100) { ui.mainClock.advanceTimeBy(ms); shadowOf(android.os.Looper.getMainLooper()).idle() }
    private fun tap(name: String) { ui.onNodeWithContentDescription(name).performClick(); tick() }
    private fun shot(name: String) { tick(48); ui.onNode(isRoot()).captureRoboImage("${System.getProperty("bilder")}/$name.png") }
    @Before fun ruhig() { ui.mainClock.autoAdvance = false; tick() }

    @Test fun tappingBesideTheShelfOrTheColoursBuildsNothing() {
        tap("Los"); val field = ui.onNodeWithContentDescription("Hafen")
        field.performTouchInput { down(Offset(20f, height - 40f)); up() }; tick(); assertEquals("neben dem Regal", 0, play.town.pieces.size)
        tap("Farbe"); val a = ui.onNodeWithContentDescription("Farbe Rot").fetchSemanticsNode().boundsInRoot
        field.performTouchInput { down(Offset(a.left + 3, a.top + 3)); up() }; tick()
        assertEquals("zwischen den Farben", 0, play.town.pieces.size); assertEquals("Die Farben bleiben offen", Zone.POTS, play.zone)
    }

    private fun fill() { for (c in 0 until COLS) repeat(ROWS) { play.choose(if (it == 0) 1 else if (it % 2 == 1) 3 else 5); play.paint((c + it) % COLORS); play.touch(c, 0) } }

    @Test fun kiroIsStillVisibleOnTheHighestTower() {
        tap("Los"); play.choose(Kind.TOWER.ordinal + 1); repeat(ROWS) { play.touch(6, 0) }; play.press(Top.KIRO)
        var n = 0; while (play.life.kiro.running && n++ < 9000) play.step()
        val high = Layout(1280f, 800f, 92f, 1f, 6f).run { base - play.life.kiro.y * ch - minOf(ch * 1.16f, cw) * .9f }
        shot("p-hoch"); assertTrue("Kopf bei $high", high >= 0)
    }

    @Test fun fullMap() { tap("Los"); fill(); repeat(5) { play.touch(3, 0) }; tick(2000); shot("p-voll") }
    @Test @Config(qualifiers = "w960dp-h540dp-land-television-xhdpi") fun fullTv() { play.press(Tile.START); fill(); play.key(Key.OK); tick(2000); shot("p-voll-tv") }

    /** Auf dem Fernseher wird der Rahmen bei jedem Bild gezeichnet; er darf in einer vollen Stadt keinen Müll machen. */
    @Test fun theFrameIsCheapInAFullTown() {
        tap("Los"); fill(); play.choose(TAKE); play.hover(4, 2)
        val bean = Class.forName("java.lang.management.ManagementFactory").getMethod("getThreadMXBean").invoke(null)
        val count = Class.forName("com.sun.management.ThreadMXBean").getMethod("getThreadAllocatedBytes", Long::class.java)
        fun bytes() = count.invoke(bean, Thread.currentThread().id) as Long
        repeat(3000) { play.target }; val before = bytes(); var seen = 0
        // Das Testwerkzeug braucht selbst rund 200 Bytes je Zugriff.
        repeat(1000) { if (play.target != null) seen++ }; val used = bytes() - before
        assertEquals(1000, seen); assertTrue("$used Bytes für 1000 Bilder", used < 400_000)
    }

    private val tts get() = shadowOf(org.robolectric.shadows.ShadowTextToSpeech.getLastTextToSpeechInstance())
    private fun voiceReady() { org.robolectric.shadows.ShadowTextToSpeech.addLanguageAvailability(java.util.Locale.GERMANY); tts.onInitListener.onInit(android.speech.tts.TextToSpeech.SUCCESS); tick(); tick() }

    /** Auf einem langsamen Gerät ist das Kind schneller als die Stimme: Der Satz kommt nach und fehlt nicht. */
    @Test fun aLateVoiceStillSaysWhatComesNext() { tap("Los"); voiceReady(); assertEquals("Was möchtest du heute bauen?", tts.lastSpokenText) }

    /** Startet die Stimme erst, wenn die App schon im Hintergrund liegt, bleibt es still. */
    @Test fun nothingSpeaksInTheBackground() {
        ui.activityRule.scenario.moveToState(androidx.lifecycle.Lifecycle.State.STARTED); voiceReady(); assertEquals(null, tts.lastSpokenText)
        ui.activityRule.scenario.moveToState(androidx.lifecycle.Lifecycle.State.RESUMED); tick(); assertEquals("Hallo. Schön, dass du da bist.", tts.lastSpokenText)
    }

    /** Wer schon baut, sieht den Hinweis für die Eltern nicht; dann darf er auch nicht als gezeigt gelten. */
    @Test fun anUnseenHintIsShownNextTime() {
        tap("Los"); tts.onInitListener.onInit(android.speech.tts.TextToSpeech.ERROR); tick(); tick()
        assertEquals(false, ui.activity.store.flag("stimmeGesagt", false))
    }

    /** Sehr langsamer Speicher: Das Verlassen wartet kurz und stürzt nicht ab, und der neueste Stand zählt. */
    @Test fun aSlowDiskDoesNotCrashOnLeaving() {
        val store = Store(ui.activity)
        val worker = Store::class.java.superclass.getDeclaredField("worker").apply { isAccessible = true }.get(store) as java.util.concurrent.ExecutorService
        worker.execute { Thread.sleep(2600) }
        store.save(State(listOf(build(Kind.STONE at (0 to 4))))); store.save(State(listOf(build(Kind.ROOF at (0 to 4)))))
        store.flush(); store.flush(); assertEquals(Kind.ROOF, store.load()!!.town.pieces.single().kind)
    }

    @Test @Config(qualifiers = "w960dp-h600dp-land-213dpi") fun theFirstStepIsShown() { tap("Los"); play.run(75); shot("p-einladung"); assertTrue(play.inviting); play.touch(4, 0); assertEquals(false, play.inviting); repeat(60) { play.step() }; play.press(Top.KIRO); shot("p-erster-stein") }
    @Test @Config(qualifiers = "w960dp-h540dp-land-television-xhdpi") fun theShelfIsShownOnTelevision() { play.key(Key.OK); tick(); shot("p-tv-pfeil"); play.key(Key.DOWN); assertTrue(play.shelfFound); shot("p-tv-regal") }
    @Test @Config(qualifiers = "w800dp-h360dp-land-xhdpi") fun phone() { tap("Los"); play.run(75); shot("p-handy"); fill(); play.press(Top.IDEA); shot("p-handy-voll") }
    private fun Play.run(n: Int) = repeat(n) { step() }
}
