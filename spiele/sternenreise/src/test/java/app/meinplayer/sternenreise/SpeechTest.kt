package app.meinplayer.sternenreise

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.android.asCoroutineDispatcher
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.util.concurrent.TimeUnit

/** Die Seite erfährt zu jedem Satz genau ein Ende, sonst bliebe das Kind stehen. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SpeechTest {
    private val main = android.os.Looper.getMainLooper(); private var speaking = false; private val told = mutableListOf<String>()
    private val speech = Speech(CoroutineScope(android.os.Handler(main).asCoroutineDispatcher()), { speaking }) { id, what -> told += "$id $what" }
    private fun pass(ms: Long) = shadowOf(main).idleFor(ms, TimeUnit.MILLISECONDS)

    @Test fun startsAndEnds() { speech.started(1); pass(200); assertEquals(emptyList<String>(), told); speaking = true; pass(200); assertEquals(listOf("1 start"), told); pass(5000); speaking = false; pass(130); speaking = true; pass(500); assertEquals("Eine kurze Lücke ist kein Ende", 1, told.size); speaking = false; pass(500); assertEquals(listOf("1 start", "1 end"), told) }
    @Test fun aVoiceThatNeverStartsDoesNotBlock() { speech.started(1); pass(4000); assertEquals(listOf("1 error"), told); pass(4000); assertEquals(1, told.size) }
    @Test fun theNextSentenceEndsTheOneBefore() { speaking = true; speech.started(1); pass(200); speech.started(2); pass(200); speech.stop(); speech.stop(); pass(2000); assertEquals(listOf("1 start", "1 end", "2 start", "2 end"), told) }
}
