package app.meinplayer.spiel

import android.content.Context
import android.media.SoundPool
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.Voice
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowTextToSpeech
import java.io.File
import java.time.Duration
import java.util.Locale

private const val HELLO = "Hallo. Schön, dass du da bist. Was spielen wir heute?"

/** Die Erzählerin und die Stimme des Geräts zusammen, mit drei winzigen Aufnahmen aus den Testdateien. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class DeviceEarsTest {
    private val context = org.robolectric.RuntimeEnvironment.getApplication() as Context
    private val folder = File(javaClass.getResource("/stimme/index.txt")!!.toURI()).parentFile!!
    private val told = ArrayList<Boolean>(); private val speech = ArrayList<Boolean>()
    @Before fun clean() { Takes.folder = folder; ShadowTextToSpeech.reset() }
    @After fun away() { Takes.folder = null }

    private fun ears() = DeviceEars<Int>(context, emptyMap(), emptySet(), emptyList(), 0f) { told += it }.also { it.beside = { talk, _ -> speech += talk }; it.awake = true }
    private fun idle(ms: Long = 0) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))
    private fun until(what: String, ok: () -> Boolean) { val end = System.currentTimeMillis() + 5000; while (!ok()) { assertTrue(what, System.currentTimeMillis() < end); Thread.sleep(5); idle() } }
    private fun <T> Any.field(name: String): T { val f = javaClass.getDeclaredField(name); f.isAccessible = true; @Suppress("UNCHECKED_CAST") return f.get(this) as T }
    private val DeviceEars<Int>.pool get() = field<Any>("narrator").field<Any>("clips").field<SoundPool>("pool")
    private fun path(unit: String) = File(folder, "${key(unit)}.ogg").path
    /** Im Test entpackt niemand; hier meldet sich jede Aufnahme, sobald sie verlangt wurde. */
    private fun DeviceEars<Int>.arrive(unit: String) { until("$unit wird geholt") { field<Any>("narrator").field<Any>("clips").field<Map<Int, Any>>("waiting").isNotEmpty() }; shadowOf(pool).notifyPathLoaded(path(unit), true); idle() }
    private fun tts() = ShadowTextToSpeech.getLastTextToSpeechInstance()
    private fun german() { ShadowTextToSpeech.addLanguageAvailability(Locale.GERMANY); ShadowTextToSpeech.addVoice(Voice("eins", Locale.GERMANY, 400, 200, false, emptySet())); until("Stimme") { tts() != null }; shadowOf(tts()).onInitListener.onInit(TextToSpeech.SUCCESS); idle() }

    @Test fun theNarratorNeedsNoDeviceVoice() {
        val e = ears(); e.say(HELLO); until("bereit") { told.isNotEmpty() }; assertEquals(listOf(true), told); assertNull("Die Stimme des Geräts startet gar nicht erst", tts())
        assertTrue(e.speaking); e.arrive("Hallo. Schön, dass du da bist."); assertTrue(shadowOf(e.pool).wasPathPlayed(path("Hallo. Schön, dass du da bist."))); assertFalse(shadowOf(e.pool).wasPathPlayed(path("Was spielen wir heute?")))
        e.arrive("Was spielen wir heute?"); idle(e.millis("Hallo. Schön, dass du da bist.")!! + PAUSE.toLong()); assertTrue(shadowOf(e.pool).wasPathPlayed(path("Was spielen wir heute?"))); assertTrue("Auch in der Pause gilt es als Sprechen", e.speaking)
        idle(1000); assertFalse(e.speaking); assertEquals("Ein Anfang, ein Ende", listOf(true, false), speech); e.close(); idle(3000)
    }
    @Test fun whatIsNotRecordedTheDeviceSaysWhole() {
        val e = ears(); until("bereit") { told.isNotEmpty() }; e.say("Willkommen im Heldenkino. Das hat niemand aufgenommen."); german()
        assertEquals("Willkommen im Heldenkino. Das hat niemand aufgenommen.", shadowOf(tts()).lastSpokenText); assertTrue(e.speaking); assertEquals("Die Eltern hören nur einmal davon", listOf(true), told); assertNull(e.millis("Das hat niemand aufgenommen."))
        // Danach spricht wieder die Erzählerin, und das Gerät schweigt.
        e.say("Willkommen im Heldenkino."); assertTrue(shadowOf(tts()).isStopped); e.arrive("Willkommen im Heldenkino."); idle(3000); assertFalse(e.speaking); e.close()
    }
    @Test fun twoVoicesNeverTalkAtOnce() {
        val e = ears(); until("bereit") { told.isNotEmpty() }; e.say("Fremd."); german(); tts().stop(); idle(1000); assertFalse(e.speaking)
        e.say("Willkommen im Heldenkino."); e.arrive("Willkommen im Heldenkino."); shadowOf(tts()).clearLastSpokenText(); e.say("Noch ein fremder Satz.", after = true); assertNull(shadowOf(tts()).lastSpokenText)
        idle(600); assertEquals("Erst danach", "Noch ein fremder Satz.", shadowOf(tts()).lastSpokenText); assertTrue(e.speaking); e.quiet(); assertFalse(e.speaking); e.close()
    }
    /** Ein Spiel mit beiden Stimmen: Das Gerät startet gleich mit, sagt aber nichts, bevor die Erzählerin feststeht. */
    @Test fun aGameThatNeedsBothVoices() {
        val e = DeviceEars<Int>(context, emptyMap(), emptySet(), emptyList(), 0f, both = true) { told += it }; e.awake = true
        assertNull(e.device); e.say("Fremd."); assertNotNull(tts()); ShadowTextToSpeech.addLanguageAvailability(Locale.GERMANY); shadowOf(tts()).onInitListener.onInit(TextToSpeech.SUCCESS)
        until("beide") { e.settled && e.device == true }; idle(); assertEquals("Jede meldet sich", listOf(true, true), told); assertEquals("Fremd.", shadowOf(tts()).lastSpokenText)
        assertTrue(e.recorded(listOf(key("Willkommen im Heldenkino."), key("Was spielen wir heute?")))); assertFalse(e.recorded(listOf(key("Willkommen im Heldenkino."), key("Fehlt."))))
        // Das Spiel bestimmt, wer liest, und wie die Erzählerin es sagt.
        e.say("Willkommen im Heldenkino.") { null }; assertEquals("Willkommen im Heldenkino.", shadowOf(tts()).lastSpokenText)
        shadowOf(tts()).clearLastSpokenText(); e.say("Kino!") { "Willkommen im Heldenkino." }; assertTrue(shadowOf(tts()).isStopped); e.arrive("Willkommen im Heldenkino."); assertTrue(shadowOf(e.pool).wasPathPlayed(path("Willkommen im Heldenkino."))); assertNull(shadowOf(tts()).lastSpokenText); e.close()
    }
    /** Auf einem langsamen Gerät stünden sonst zwanzig Sätze vor dem, den das Kind zuletzt angetippt hat. */
    @Test fun quickFingersDoNotQueueUpOldRecordings() {
        val e = ears(); until("bereit") { told.isNotEmpty() }; fun loading() = e.field<Any>("narrator").field<Any>("clips").field<Map<Int, Any>>("waiting").size
        repeat(20) { e.say(if (it % 2 == 0) HELLO else "Willkommen im Heldenkino."); val end = System.currentTimeMillis() + 20; while (System.currentTimeMillis() < end) { Thread.sleep(2); idle() } }
        assertTrue("${loading()} warten", loading() <= 2); e.arrive("Willkommen im Heldenkino."); assertTrue(shadowOf(e.pool).wasPathPlayed(path("Willkommen im Heldenkino.")))
        e.say(HELLO); until("lädt") { loading() == 2 }; e.quiet(); assertEquals(0, loading()); e.close()
    }
    @Test fun nobodyTalksInTheBackground() {
        val e = ears(); until("bereit") { told.isNotEmpty() }; e.say("Willkommen im Heldenkino."); e.arrive("Willkommen im Heldenkino."); val before = e.speaking; e.say("Willkommen im Heldenkino."); assertTrue("Derselbe Satz fängt nicht neu an", before && e.speaking)
        e.awake = false; e.quiet(); assertFalse(e.speaking); e.say("Was spielen wir heute?"); assertFalse(e.speaking); e.awake = true; assertTrue("Beim Zurückkommen folgt der letzte Satz", e.speaking); e.close(); assertFalse(e.speaking)
    }
    @Test fun withoutRecordingsAllIsAsBefore() { Takes.folder = File("gibt-es-nicht"); val e = ears(); assertNotNull(tts()); e.say(HELLO); german(); assertEquals(listOf(true), told); assertEquals(HELLO, shadowOf(tts()).lastSpokenText); e.close() }

    @Test fun theNarratorIsTheNewDefaultOnce() {
        ShadowTextToSpeech.addLanguageAvailability(Locale.GERMANY); for ((n, q) in listOf("eins" to 400, "zwei" to 300)) ShadowTextToSpeech.addVoice(Voice(n, Locale.GERMANY, q, 200, false, emptySet()))
        context.chosenVoice = "zwei"; assertTrue("Die Wahl aus der ersten Zeit gilt nur noch unter den Stimmen des Geräts", context.narrated)
        val b = VoiceBox(context); assertTrue(b.narrator); assertEquals(NARRATOR, b.chosen); shadowOf(tts()).onInitListener.onInit(TextToSpeech.SUCCESS); idle(); assertEquals(2, b.count); assertEquals(NARRATOR, b.chosen)
        b.choose(1); assertEquals("zwei", context.chosenVoice); assertFalse(context.narrated); assertEquals(1, VoiceBox(context).let { c -> shadowOf(tts()).onInitListener.onInit(TextToSpeech.SUCCESS); idle(); c.chosen })
        b.narrate(); assertTrue(context.narrated); assertEquals(NARRATOR, b.chosen); b.close()
        Takes.folder = File("gibt-es-nicht"); assertFalse("Ohne Aufnahmen bleibt alles beim Gerät", context.narrated); assertFalse(VoiceBox(context).narrator)
    }
}
