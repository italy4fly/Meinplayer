package app.meinplayer.v4

import android.os.Looper
import android.speech.tts.TextToSpeech
import androidx.test.core.app.ApplicationProvider
import app.meinplayer.spiel.DeviceEars
import app.meinplayer.spiel.Takes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowTextToSpeech
import java.time.Duration
import java.util.Locale

/** Jedes Spiel spricht und musiziert durch dieselben Ohren. Sie sagen dem Radio Bescheid, ohne dass ein Spiel etwas davon weiss. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class EarsTest {
    private fun pass(ms: Long = 50) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))

    @After fun recordingsAgain() { Takes.folder = null }

    @Test fun theRadioHearsWhenAGameSpeaksOrPlaysMusic() {
        Locale.setDefault(Locale.GERMANY); for (l in listOf(Locale.GERMAN, Locale.GERMANY, Locale("de", "CH"))) ShadowTextToSpeech.addLanguageAvailability(l)
        val context = ApplicationProvider.getApplicationContext<android.content.Context>(); val told = mutableListOf<Pair<Boolean, Boolean>>(); var german: Boolean? = null
        // Hier geht es um die Stimme des Geräts, darum ohne die Aufnahmen der Erzählerin.
        Takes.folder = java.io.File(context.cacheDir, "keine-aufnahmen")
        val ears = DeviceEars(context, emptyMap<String, Int>(), emptySet(), listOf(context.resources.getIdentifier("freude", "raw", context.packageName)), .3f) { german = it }
        ears.beside = { talk, music -> told += talk to music }; ears.awake = true
        shadowOf(ShadowTextToSpeech.getLastTextToSpeechInstance()).onInitListener.onInit(TextToSpeech.SUCCESS); pass(); assertEquals(true, german)
        ears.say("Hallo"); assertEquals(listOf(true to false), told); pass(); assertEquals("Und danach wieder", true to false, told.first()); pass(21_000); assertEquals(false to false, told.last()); assertEquals("Je einmal", 2, told.size)
        told.clear(); ears.loop(0); assertEquals(listOf(false to true), told); ears.say("Fertig"); assertEquals(true to true, told.last()); ears.quiet(); assertEquals(false to true, told.last()); ears.loop(-1); assertEquals(false to false, told.last())
        ears.close(); val n = told.size; pass(30_000); assertTrue("Danach Ruhe", told.size == n)
    }
}
