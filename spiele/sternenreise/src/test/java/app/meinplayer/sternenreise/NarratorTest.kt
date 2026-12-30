package app.meinplayer.sternenreise

import android.speech.tts.TextToSpeech
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.core.app.ApplicationProvider
import app.meinplayer.spiel.Takes
import app.meinplayer.spiel.key
import app.meinplayer.spiel.units
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowTextToSpeech
import java.io.File
import java.util.Locale

private const val SHOWN = "Super! 2 plus 3 ist 5."
private const val TOLD = "Super gemacht! Zwei plus drei ist fünf."

/** Wer in der Sternenreise vorliest. Aufgenommen ist hier alles vom Rahmen und von Plus, von Minus fehlt ein einziger Satz. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w960dp-h600dp-land-213dpi")
class NarratorTest {
    @get:Rule(order = 0) val known = object : ExternalResource() {
        override fun before() {
            val c = ApplicationProvider.getApplicationContext<android.app.Application>()
            shadowOf(c.packageManager).addOrUpdateActivity(android.content.pm.ActivityInfo().apply { packageName = c.packageName; name = TestJourney::class.java.name; theme = R.style.ReiseNacht; configChanges = -1 }); TestJourney.over = false
            val keys = journeyKeys(File("src/main/assets/sternenreise/stimme.txt").readLines()); val some = keys.getValue(FRAME) + keys.getValue("plus") + (keys.getValue("minus") - key("Zwanzig minus neun ist elf."))
            Takes.folder = File(c.cacheDir, "stimme").apply { mkdirs(); File(this, "index.txt").writeText(some.joinToString("\n") { "$it 900" }) }
            ShadowTextToSpeech.reset(); ShadowTextToSpeech.addLanguageAvailability(Locale.GERMANY)
        }
        override fun after() { Takes.folder = null }
    }
    @get:Rule(order = 1) val ui = createAndroidComposeRule<TestJourney>()
    private val game get() = ui.activity; private val bridge get() = game.Bridge()
    private val tts get() = shadowOf(ShadowTextToSpeech.getLastTextToSpeechInstance())
    private fun tick(ms: Long = 0) { shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(ms)) }
    private fun until(what: String, ok: () -> Boolean) { val end = System.currentTimeMillis() + 5000; while (!ok()) { assertTrue(what, System.currentTimeMillis() < end); Thread.sleep(5); tick() } }
    private fun answer(status: Int = TextToSpeech.SUCCESS) { ui.runOnUiThread { tts.onInitListener.onInit(status) }; tick() }
    private fun <T> Any.field(name: String): T { val f = javaClass.getDeclaredField(name); f.isAccessible = true; @Suppress("UNCHECKED_CAST") return f.get(this) as T }
    /** Im Test entpackt niemand; hier meldet sich eine verlangte Aufnahme, oder sie lässt sich nicht öffnen. */
    private fun arrive(unit: String, good: Boolean = true) {
        val clips = game.ears.field<Any>("narrator").field<Any>("clips"); val pool = shadowOf(clips.field<android.media.SoundPool>("pool")); val before = clips.field<Map<Int, Any>>("waiting").size
        until("$unit wird geholt") { clips.field<Map<Int, Any>>("waiting").isNotEmpty() }; pool.notifyPathLoaded(File(Takes.folder, "${key(unit)}.ogg").path, good); tick()
        until("$unit ist da") { clips.field<Map<Int, Any>>("waiting").size <= before }
    }
    private fun loaded() = ui.runOnUiThread { shadowOf(game.web!!).webViewClient.onPageFinished(game.web!!, START) }
    @Before fun ready() { ui.mainClock.autoAdvance = false; until("Aufnahmen") { bridge.voice(FRAME) == "ready" } }

    @Test fun eachExerciseHasOneVoice() {
        assertEquals("ready", bridge.voice("plus")); for (g in listOf("letters", "anlaut", "build", "minus", "read", "")) assertEquals("$g liest das Gerät, und das ist noch nicht so weit", "loading", bridge.voice(g))
        answer(); for (g in listOf("letters", "minus", "plus")) assertEquals("ready", bridge.voice(g))
        assertEquals("Zwei Sätze zu 900 ms und die Pause dazwischen", 1860, bridge.read(SHOWN, TOLD, "plus", 1)); tick(); assertNull(tts.lastSpokenText); assertTrue(game.ears.speaking)
        // Dieser Satz ist aufgenommen, aber von Minus fehlt ein anderer; und beim Buchstabenspiel zählt auch das nicht.
        for ((n, g) in listOf("minus", "letters").withIndex()) { tts.clearLastSpokenText(); assertEquals(0, bridge.read("Schau, die richtige Antwort leuchtet.$n", "Schau, die richtige Antwort leuchtet.", g, 2 + n)); tick(); assertEquals("Schau, die richtige Antwort leuchtet.$n", tts.lastSpokenText) }
    }
    @Test fun withoutAGermanVoiceOnlyTheLettersAreSilent() { answer(TextToSpeech.ERROR); assertEquals("missing", bridge.voice("letters")); assertEquals("ready", bridge.voice("plus")); assertEquals("ready", bridge.voice(FRAME)) }
    @Test fun slowlyMeansTheDevice() {
        answer(); bridge.save("{\"settings\":{\"slow\":true}}"); assertEquals(0, bridge.read(SHOWN, TOLD, "plus", 1)); tick(); assertEquals(SHOWN, tts.lastSpokenText)
        bridge.save("{\"settings\":{\"slow\":false}}"); assertEquals(1860, bridge.read(SHOWN, TOLD, "plus", 2))
    }
    /** Mitten in der Aufgabe spricht der Abend mit ihrer Stimme, die Gutenacht immer mit der des Rahmens. */
    @Test fun theEveningKeepsTheVoice() {
        answer(); loaded(); fun soon(round: String): String? { tts.clearLastSpokenText(); game.ears.quiet(); bridge.at("aufgabe", round); tick(); ui.runOnUiThread { game.say(SOON_WORDS, true) }; tick(); return tts.lastSpokenText }
        assertEquals(SOON_WORDS, soon("{\"id\":\"letters\"}")); assertNull(soon("{\"id\":\"plus\"}")); assertTrue(game.ears.speaking)
        TestJourney.over = true; bridge.at("aufgabe", "{\"id\":\"letters\"}"); tts.clearLastSpokenText(); ui.runOnUiThread { repeat(45) { game.play.second() } }; bridge.at("abend", "{\"id\":\"letters\"}"); tick(); assertTrue(game.play.night); assertNull(tts.lastSpokenText); assertTrue(game.ears.speaking)
    }
    /** Fällt eine Aufnahme aus, wechselt die ganze Übung und nicht ein Satz. */
    @Test fun aLostRecordingMovesTheWholeExercise() {
        answer(); bridge.read(SHOWN, TOLD, "plus", 1); until("beide verlangt") { game.ears.field<Any>("narrator").field<Any>("clips").field<Map<Int, Any>>("waiting").size == 2 }; for (u in units(TOLD)) arrive(u, good = false); assertFalse("Niemand bleibt stehen", game.ears.speaking)
        assertEquals(0, bridge.read("Andere Aufgabe.", units(TOLD)[0], "plus", 2)); assertFalse(bridge.voice("plus") == "loading")
    }
    /** Die Seite wartet den Feierabend ab, statt ihn mit der nächsten Aufgabe abzuschneiden. */
    @Test fun thePageWaitsForTheAnnouncement() {
        answer(); loaded(); bridge.at("aufgabe", "{\"id\":\"plus\"}"); bridge.read(SHOWN, TOLD, "plus", 1); tick(); ui.runOnUiThread { game.say(SOON_WORDS, true) }; tick(); assertTrue("__longer" in shadowOf(game.web!!).lastEvaluatedJavascript); assertTrue(game.ears.speaking)
    }
    @Test fun puttingItAwayEndsTheSentence() {
        answer(); loaded(); bridge.read(SHOWN, TOLD, "plus", 3); tick(130); ui.activityRule.scenario.moveToState(androidx.lifecycle.Lifecycle.State.STARTED); tick()
        assertFalse(game.ears.speaking); assertTrue("Die Seite erfährt es", "__voice(3, 'end')" in shadowOf(game.web!!).lastEvaluatedJavascript)
        ui.activityRule.scenario.moveToState(androidx.lifecycle.Lifecycle.State.RESUMED); tick(); assertFalse("Der alte Satz kommt nicht wieder", game.ears.speaking); assertEquals(1860, bridge.read(SHOWN, TOLD, "plus", 4)); tick(); assertTrue(game.ears.speaking); assertNull(tts.lastSpokenText)
    }
    @Test fun thePageHearsStartAndEnd() {
        answer(); loaded(); val told = mutableListOf<String>()
        bridge.read(SHOWN, TOLD, "plus", 7); tick(130); told += shadowOf(game.web!!).lastEvaluatedJavascript; until("beide verlangt") { game.ears.field<Any>("narrator").field<Any>("clips").field<Map<Int, Any>>("waiting").size == 2 }; for (u in units(TOLD)) arrive(u); until("Ende") { tick(200); "end" in shadowOf(game.web!!).lastEvaluatedJavascript }
        assertTrue(told.single(), "__voice(7, 'start')" in told.single()); assertTrue("__voice(7, 'end')" in shadowOf(game.web!!).lastEvaluatedJavascript)
    }
}
