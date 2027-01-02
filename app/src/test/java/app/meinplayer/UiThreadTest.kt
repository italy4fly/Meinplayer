package app.meinplayer

import android.os.Looper
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.withContext
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.concurrent.ConcurrentLinkedQueue
import kotlin.concurrent.thread

/** Auf jedem Gerät läuft die Oberfläche nur auf dem Hauptfaden. In den Tests muss das auch so sein, siehe [UiThread]. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class UiThreadTest {
    @get:Rule val ui = createComposeRule(UiThread())
    private val seen = ConcurrentLinkedQueue<String>()
    private fun note(what: String) { seen += "$what: ${if (Looper.getMainLooper().isCurrentThread) "Hauptfaden" else Thread.currentThread().name}" }

    @Test fun comesBackFromTheWorker() {
        ui.setContent { LaunchedEffect(Unit) {
            note("Beginn")
            withContext(Dispatchers.Default) { Thread.sleep(50) }; note("danach")
            delay(20); note("nach der Pause")
            withContext(Dispatchers.IO) { Thread.sleep(50) }; withFrameNanos { note("im Bild") }; note("nach dem Bild")
            yield(); note("Ende")
        } }
        ui.waitUntil(10_000) { seen.any { it.startsWith("Ende") } }
        assertEquals(listOf("Beginn", "danach", "nach der Pause", "im Bild", "nach dem Bild", "Ende").map { "$it: Hauptfaden" }, seen.toList())
    }

    /** So fing es an: Ein Arbeitsfaden meldet etwas Neues, und die Oberfläche hört zu. */
    @Test fun aWorkerMayTellButNotDraw() {
        val news = MutableStateFlow(0)
        ui.setContent {
            val n = news.collectAsState().value; note("gezeichnet"); BasicText("Stand $n")
            LaunchedEffect(Unit) { news.collect { note("gehört") } }
        }
        val worker = thread { for (i in 1..40) { news.value = i; Thread.sleep(3) } }
        ui.waitUntil(10_000) { ui.onAllNodesWithText("Stand 40").fetchSemanticsNodes().isNotEmpty() }
        worker.join()
        assertEquals(setOf("gezeichnet: Hauptfaden", "gehört: Hauptfaden"), seen.toSet())
    }

    /** Der echte Fehler darf nicht verschwinden: Was die App selbst auf einem Arbeitsfaden tut, bleibt dort und fällt auf. */
    @Test fun aRealMistakeStillShows() {
        var wrong: Throwable? = null; var done = false
        ui.setContent {
            val field = remember { FocusRequester() }; Box(Modifier.size(20.dp).focusRequester(field).focusable())
            LaunchedEffect(Unit) {
                withContext(Dispatchers.IO) { note("drüben"); wrong = runCatching { field.requestFocus() }.exceptionOrNull() }
                note("zurück"); done = true
            }
        }
        ui.waitUntil(10_000) { done }
        assertEquals("CalledFromWrongThreadException", wrong?.javaClass?.simpleName)
        assertTrue(seen.toString(), seen.first().startsWith("drüben: DefaultDispatcher-worker")); assertEquals("zurück: Hauptfaden", seen.last())
    }
}
