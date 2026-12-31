package app.meinplayer.sternenreise

import android.view.KeyEvent
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebView
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.click
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ApplicationProvider
import app.meinplayer.spiel.Allowance
import app.meinplayer.spiel.Home
import app.meinplayer.spiel.Takes
import app.meinplayer.spiel.Time
import app.meinplayer.spiel.tap
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowTextToSpeech

class TestJourney : JourneyActivity() {
    override fun home() = Home("spielen/sternenreise-test.txt", "sternenreise", Allowance { spent += it; if (over) Time.OVER else if (soon) Time.SOON.also { soon = false } else Time.ENOUGH }) { over }
    @Composable override fun Gate(onClose: () -> Unit, onOpen: () -> Unit) = Text("PIN", Modifier.tap("Richtige PIN", onOpen))
    companion object { var over = false; var soon = false; var spent = 0L }
}

/** Der Rahmen um die Seite auf dem Gerät. Die Seite selbst prüft pruefe.js im Browser. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w960dp-h600dp-land-213dpi")
class DeviceTest {
    // Hier spricht das Gerät; wie es mit den Aufnahmen klingt, prüft NarratorTest.
    @get:Rule(order = -1) val device = object : ExternalResource() { override fun before() { Takes.folder = java.io.File("gibt-es-nicht") }; override fun after() { Takes.folder = null } }
    @get:Rule(order = 0) val known = object : ExternalResource() { override fun before() { val c = ApplicationProvider.getApplicationContext<android.app.Application>(); 
        // Wie in der App angemeldet: ohne Leiste, und Drehen und Aufklappen baut die Seite nicht neu.
        shadowOf(c.packageManager).addOrUpdateActivity(android.content.pm.ActivityInfo().apply { packageName = c.packageName; name = TestJourney::class.java.name; theme = R.style.ReiseNacht; configChanges = -1 }); TestJourney.over = false; TestJourney.soon = false; TestJourney.spent = 0 } }
    @get:Rule(order = 1) val ui = createAndroidComposeRule<TestJourney>()
    private val game get() = ui.activity; private val play get() = game.play; private val web get() = game.web!!
    private val bridge get() = game.Bridge()
    private fun tick(ms: Long = 100) = repeat(2) { shadowOf(android.os.Looper.getMainLooper()).idle(); ui.mainClock.advanceTimeBy(ms); shadowOf(android.os.Looper.getMainLooper()).idle() }
    private fun turn(size: String) { val same = game; RuntimeEnvironment.setQualifiers("+$size"); ui.runOnUiThread { game.dispatchConfigurationChanged() }; tick(500); assertSame(same, game) }
    private fun android.app.Activity.dispatchConfigurationChanged() { window.decorView.dispatchConfigurationChanged(resources.configuration) }
    private fun shot(name: String) = ui.onNode(isRoot()).captureRoboImage("${System.getProperty("bilder")}/$name.png")
    private fun loaded() { ui.runOnUiThread { shadowOf(web).webViewClient.onPageFinished(web, START) } }
    private val last get() = shadowOf(web).lastEvaluatedJavascript
    private fun gone(crashed: Boolean) = ui.runOnUiThread { assertTrue("Sonst beendet Android die App", shadowOf(web).webViewClient.onRenderProcessGone(web, object : RenderProcessGoneDetail() { override fun didCrash() = crashed; override fun rendererPriorityAtExit() = 0 })) }
    @Before fun ruhig() { ui.mainClock.autoAdvance = false; tick() }

    /** Auf echten Geräten blieb die Seite sonst leer: Ohne feste Höhe misst eine Webansicht am Inhalt, und der ist so hoch wie sie. */
    @Test fun thePageFillsTheScreen() { ui.runOnUiThread { for (p in listOf(web.layoutParams.width, web.layoutParams.height)) assertEquals(android.view.ViewGroup.LayoutParams.MATCH_PARENT, p) } }

    @Test fun theWebViewIsShutTight() {
        assertEquals(START, shadowOf(web).lastLoadedUrl)
        web.settings.apply { assertTrue(javaScriptEnabled); assertTrue(blockNetworkLoads); assertFalse("Er gehörte allen Kindern zusammen", domStorageEnabled); assertFalse(allowFileAccess); assertFalse(allowContentAccess); assertFalse(javaScriptCanOpenWindowsAutomatically); assertEquals(100, textZoom) }
        assertTrue("Von aussen schaut niemand hinein", java.io.File("src/main/java").walk().none { it.isFile && "setWebContentsDebugging" in it.readText() })
        val client = shadowOf(web).webViewClient; val request = object : android.webkit.WebResourceRequest { override fun getUrl() = android.net.Uri.parse("https://example.com/"); override fun isForMainFrame() = true; override fun isRedirect() = false; override fun hasGesture() = true; override fun getMethod() = "GET"; override fun getRequestHeaders() = emptyMap<String, String>() }
        assertTrue(client.shouldOverrideUrlLoading(web, request)); assertEquals(404, client.shouldInterceptRequest(web, request)!!.statusCode)
        assertEquals("Die Seite bekommt genau das und nichts mehr", setOf("load", "save", "voiceState", "voice", "more", "read", "stopSpeaking", "at", "parents", "leave"), JourneyActivity.Bridge::class.java.declaredMethods.filter { it.isAnnotationPresent(android.webkit.JavascriptInterface::class.java) }.map { it.name }.toSet())
    }

    @Test fun parentsNeedThePin() {
        loaded(); bridge.parents(); tick(); ui.onNodeWithText("PIN").assertIsDisplayed(); assertFalse("__parents" in last.orEmpty()); ui.onNodeWithContentDescription("Richtige PIN").performClick(); tick(); assertTrue("__parents" in last)
    }

    @Test fun backLeadsHomeAndThenOut() {
        loaded(); bridge.at("aufgabe", ""); tick(); ui.runOnUiThread { game.onBackPressedDispatcher.onBackPressed() }; tick(); assertTrue("__back" in last); assertFalse(game.isFinishing); bridge.at("home", ""); tick(); ui.runOnUiThread { game.onBackPressedDispatcher.onBackPressed() }; tick(); assertTrue(game.isFinishing)
    }

    @Test fun theSaveIsTheApps() { bridge.save("{\"a\":1}"); assertEquals("{\"a\":1}", bridge.load()); assertTrue(game.store.file.path.endsWith("spielen/sternenreise-test.txt")); ui.runOnUiThread { game.store.flush() }; assertTrue("{\"a\":1}" in game.store.file.readText()) }

    /** Drehen und Aufklappen baut die Seite nicht neu; die App meldet dafür dieselben Änderungen an wie bei den anderen Spielen. */
    @Test fun aKeyGoesToThePageAndThePauseReachesIt() {
        loaded(); val same = web; ui.runOnUiThread { game.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_RIGHT)) }
        ui.activityRule.scenario.moveToState(Lifecycle.State.CREATED); assertTrue("__pause" in last); ui.activityRule.scenario.moveToState(Lifecycle.State.RESUMED); tick(); assertTrue("__resume" in last); assertSame(same, web)
    }

    @Test fun aCrashIsNoCatastrophe() {
        loaded(); bridge.at("aufgabe", ""); tick(); gone(crashed = true); tick(); assertNull(game.web); assertEquals(Trouble.FAILED, play.trouble); ui.onNodeWithText(FAILED_WORDS).assertIsDisplayed(); shot("ausgefallen")
        ui.onNodeWithContentDescription("Noch einmal versuchen").performClick(); tick(); assertNotNull(game.web); assertNull(play.trouble)
        // Holt das Gerät nur den Speicher, geht es still weiter; geschieht es gleich noch einmal, fragt die Seite.
        shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(61)); gone(crashed = false); tick(); assertNull(play.trouble); assertNotNull(game.web); gone(crashed = false); tick(); assertEquals(Trouble.FAILED, play.trouble)
        ui.onNodeWithContentDescription("Fertig").performClick(); tick(); assertTrue(game.isFinishing)
    }

    /** Das Gerät beendet die Seite oder die ganze App mitten in der Runde. */
    @Test fun theRoundGoesOnAfterARestart() {
        val round = "{\"id\":\"plus\",\"done\":3,\"len\":5,\"recent\":[\"3 + 1\"]}"
        loaded(); bridge.at("aufgabe", round); tick(); gone(crashed = false); tick(); bridge.at("home", ""); tick(); loaded(); tick(); assertTrue(last, "__again" in last && "plus" in last)
        bridge.at("aufgabe", round); tick(); ui.activityRule.scenario.recreate(); tick(); bridge.at("home", ""); tick(); loaded(); tick(); assertTrue(last, "__again" in last && "plus" in last)
        bridge.at("home", ""); tick(); ui.activityRule.scenario.recreate(); tick(); loaded(); tick(); assertFalse("__again" in last.orEmpty())
    }

    /** Startbildschirm, dann das Symbol der App: Android schliesst das Spiel dabei ganz. Beim nächsten Mal sind die Sterne der Runde noch da, bis das Kind selbst auf die Startseite geht. */
    @Test fun theRoundSurvivesClosingTheGame() {
        fun idle() = shadowOf(android.os.Looper.getMainLooper()).idle()
        fun fresh(act: (TestJourney) -> Unit) = org.robolectric.Robolectric.buildActivity(TestJourney::class.java).use { c -> c.setup(); val g = c.get(); idle(); assertEquals(START, shadowOf(g.web!!).lastLoadedUrl); g.Bridge().at("home", ""); idle(); shadowOf(g.web!!).webViewClient.onPageFinished(g.web!!, START); idle(); act(g); idle() }
        loaded(); bridge.save("{\"stars\":5}"); bridge.at("aufgabe", "{\"id\":\"plus\",\"done\":3,\"len\":5}"); tick(); ui.activityRule.scenario.moveToState(Lifecycle.State.DESTROYED)
        fresh { g -> assertFalse(g.play.greeting); val s = shadowOf(g.web!!).lastEvaluatedJavascript; assertTrue(s, "__again" in s && "plus" in s); assertEquals("{\"stars\":5}", g.Bridge().load()); g.Bridge().at("aufgabe", g.play.round) }
        fresh { g -> assertTrue("__again" in shadowOf(g.web!!).lastEvaluatedJavascript); g.Bridge().at("home", "") }
        fresh { g -> assertTrue(g.play.greeting); assertEquals("", g.play.round); assertFalse("__again" in shadowOf(g.web!!).lastEvaluatedJavascript.orEmpty()) }
    }

    /** Fast quadratisch aufgeklappt entscheidet die Kamera am Rand, ob die Seite hoch oder quer ist. Das Radio richtet sich nach der Seite und nicht nach dem Bildschirm. */
    @Test fun theRadioAsksThePageAndNotTheScreen() {
        // Hier misst sich die Webansicht selbst nicht; ihr Platz ist der, den sie auf dem Gerät ganz füllt.
        fun size() = (web.parent as android.view.View).let { it.width to it.height }
        fun cut(left: Int, top: Int) {
            val insets = androidx.core.view.WindowInsetsCompat.Builder().setInsets(androidx.core.view.WindowInsetsCompat.Type.displayCutout(), androidx.core.graphics.Insets.of(left, top, 0, 0)).build()
            ui.runOnUiThread { val v = game.findViewById<android.view.View>(android.R.id.content); androidx.core.view.ViewCompat.setOnApplyWindowInsetsListener(v) { _, _ -> insets }; v.requestApplyInsets() }; tick(500); ui.waitForIdle(); tick(500)
        }
        turn("w852dp-h883dp-port-160dpi"); assertFalse(play.broad); cut(0, 47); assertEquals(852 to 836, size()); assertTrue(play.broad)
        cut(0, 0); turn("w883dp-h852dp-land-160dpi"); assertTrue(play.broad); cut(47, 0); assertEquals(836 to 852, size()); assertFalse(play.broad)
    }

    @Test fun aVeryOldWebViewSaysSo() { bridge.at("alt", ""); tick(); assertNull(game.web); ui.onNodeWithText(OLD_WORDS).assertIsDisplayed(); turn("w360dp-h800dp-port-320dpi"); shot("zu-alt-hoch"); ui.onNodeWithContentDescription("Fertig").assertIsDisplayed().assertHeightIsAtLeast(64.dp) }

    /** Die Seite räumt beim Einschlafen selbst noch auf, und das kommt erst nach dem Satz der App an. */
    @Test fun theGoodNightIsNotCutOff() {
        ShadowTextToSpeech.addLanguageAvailability(java.util.Locale.GERMANY); val tts = shadowOf(ShadowTextToSpeech.getLastTextToSpeechInstance()); ui.runOnUiThread { tts.onInitListener.onInit(android.speech.tts.TextToSpeech.SUCCESS) }; tick()
        loaded(); bridge.at("aufgabe", ""); TestJourney.over = true; ui.runOnUiThread { repeat(45) { play.second() } }; bridge.at("abend", ""); tick(); assertEquals(NIGHT_WORDS, tts.lastSpokenText); val before = tts.isStopped
        bridge.stopSpeaking(); tick(); assertFalse(before); assertFalse("Die Gutenacht wird zu Ende gesprochen", tts.isStopped)
    }

    @Test fun withoutAWebViewItSaysSo() {
        gone(crashed = true); tick()
        for (error in listOf(RuntimeException("fehlt"), UnsatisfiedLinkError("wird erneuert"))) { ui.runOnUiThread { game.makeWeb = { throw error }; play.again() }; tick(); assertEquals(Trouble.MISSING, play.trouble) }
        ui.onNodeWithText(MISSING_WORDS).assertIsDisplayed(); shot("fehlt"); turn("w360dp-h800dp-port-320dpi"); shot("fehlt-hoch")
        ui.runOnUiThread { game.makeWeb = { WebView(game) } }; ui.onNodeWithContentDescription("Noch einmal versuchen").performClick(); tick(); assertNotNull(game.web)
    }

    @Test fun theVoiceIsTheSharedOne() {
        ShadowTextToSpeech.addLanguageAvailability(java.util.Locale.GERMANY); assertEquals("loading", bridge.voice("plus"))
        val tts = shadowOf(ShadowTextToSpeech.getLastTextToSpeechInstance()); ui.runOnUiThread { tts.onInitListener.onInit(android.speech.tts.TextToSpeech.SUCCESS) }; tick(); assertEquals("ready", bridge.voice("plus")); assertEquals("Ohne den Rahmen soll die Seite nie sprechen", "loading", bridge.voiceState())
        loaded(); assertTrue("__voiceReady" in last); assertEquals(0, bridge.read("Welches ist grösser?", "Anders gesagt.", "compare", 7)); tick(); assertEquals("Welches ist größer?", tts.lastSpokenText)
    }

    @Test fun eveningAndNight() {
        loaded(); bridge.at("aufgabe", ""); TestJourney.over = true; ui.runOnUiThread { repeat(20) { play.second() } }; tick(); assertTrue(play.dark > .3f); shot("daemmerung")
        ui.runOnUiThread { repeat(25) { play.second() } }; assertFalse(bridge.more()); bridge.at("abend", ""); tick(); assertTrue(play.night); assertEquals(android.view.View.INVISIBLE, web.visibility)
        bridge.read("Noch etwas", "Noch etwas.", FRAME, 9); tick()
        for ((name, size) in mapOf("nacht-tablet" to "w960dp-h600dp-land-213dpi", "nacht-handy-quer" to "w800dp-h360dp-land-320dpi", "nacht-handy-hoch" to "w360dp-h800dp-port-320dpi", "nacht-tablet-hoch" to "w800dp-h1280dp-port-213dpi", "nacht-fold" to "w841dp-h701dp-land-390dpi")) {
            turn(size); shot(name); ui.onNodeWithText(NIGHT_WORDS).assertIsDisplayed(); ui.onNodeWithContentDescription("Fertig").assertHeightIsAtLeast(64.dp).assertWidthIsAtLeast(64.dp)
        }
        assertEquals(0, ui.onAllNodesWithContentDescription("Weiterspielen").fetchSemanticsNodes().size)
        ui.activityRule.scenario.moveToState(Lifecycle.State.CREATED); TestJourney.over = false; ui.activityRule.scenario.moveToState(Lifecycle.State.RESUMED); tick(); shot("geweckt-handy-hoch")
        ui.onNodeWithContentDescription("Weiterspielen").performClick(); tick(); assertFalse(play.night); assertEquals(android.view.View.VISIBLE, web.visibility)
    }

    /** Der Satz am Abend liegt über den Knöpfen der Seite. Ein Tipp räumt ihn weg, aber nicht, bevor ihn jemand sehen konnte. */
    @Test fun aTapMakesRoomAgain() {
        for ((name, size) in listOf("hoch" to "w360dp-h800dp-port-320dpi", "quer" to "w800dp-h360dp-land-320dpi")) {
            turn(size); loaded(); bridge.at("aufgabe", ""); tick(); val touched = mutableListOf<Int>(); 
            // Hier misst sich die Webansicht selbst nicht, darum hört ihr Platz zu.
            ui.runOnUiThread { (web.parent as android.view.View).setOnTouchListener { _, e -> touched += e.actionMasked; true } }
            assertEquals(0, ui.onAllNodesWithContentDescription("Verstanden").fetchSemanticsNodes().size); TestJourney.soon = true; ui.runOnUiThread { play.second() }; tick(); ui.onNodeWithText(SOON_WORDS).assertIsDisplayed(); shot("ansage-$name")
            val at = ui.onNodeWithContentDescription("Verstanden").fetchSemanticsNode().boundsInRoot.center; fun touch() { ui.onNode(isRoot()).performTouchInput { click(at) }; tick() }
            touch(); ui.onNodeWithText(SOON_WORDS).assertIsDisplayed(); assertTrue("Der Tipp gilt dem Satz und nicht der Seite darunter", touched.isEmpty())
            ui.runOnUiThread { repeat(3) { play.second() } }; touch(); assertEquals(0, ui.onAllNodesWithText(SOON_WORDS).fetchSemanticsNodes().size); assertTrue(touched.isEmpty())
            touch(); assertEquals("Jetzt gehört die Stelle wieder der Seite", android.view.MotionEvent.ACTION_DOWN, touched.firstOrNull()); assertEquals("aufgabe", play.where); assertFalse(play.ending)
        }
    }

    @Test fun parentsReadTheHintOnlyOnce() {
        fun mute() { ui.runOnUiThread { shadowOf(ShadowTextToSpeech.getLastTextToSpeechInstance()).onInitListener.onInit(android.speech.tts.TextToSpeech.ERROR) }; tick() }
        fun hints() = ui.onAllNodesWithText("Für die Eltern", substring = true).fetchSemanticsNodes().size
        mute(); assertEquals(1, hints()); ui.activityRule.scenario.recreate(); tick(); mute(); assertEquals(0, hints()); assertTrue(play.greeting); assertEquals("missing", bridge.voice("letters"))
    }

    @Test fun theAnnouncementAndTheHint() {
        ui.runOnUiThread { shadowOf(ShadowTextToSpeech.getLastTextToSpeechInstance()).onInitListener.onInit(android.speech.tts.TextToSpeech.ERROR) }; tick(); ui.onNodeWithText("Für die Eltern", substring = true).assertIsDisplayed(); assertEquals("missing", bridge.voice("letters")); shot("hinweis")
    }
    @Test @Config(sdk = [26, 36]) fun oldAndNewAndroid() { loaded(); bridge.at("aufgabe", ""); tick(); assertEquals("aufgabe", play.where) }
}
