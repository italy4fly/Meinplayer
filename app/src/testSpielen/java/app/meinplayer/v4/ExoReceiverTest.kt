package app.meinplayer.v4

import android.os.Looper
import androidx.compose.ui.graphics.Color
import androidx.test.core.app.ApplicationProvider
import app.meinplayer.spielen.ExoReceiver
import app.meinplayer.spielen.Sign
import app.meinplayer.spielen.Station
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import mockwebserver3.SocketEffect
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.util.concurrent.CopyOnWriteArrayList

/** Der wirkliche Empfänger gegen einen kleinen eigenen Server. Ton gibt es hier keinen, nur wen er fragt und was er bei Störungen meldet. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ExoReceiverTest {
    private val asked = CopyOnWriteArrayList<RecordedRequest>()
    private val server = MockWebServer().apply {
        dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                asked += request
                return when (request.url.encodedPath) {
                    "/hier" -> MockResponse.Builder().code(302).addHeader("Location", "/weg").build()
                    "/fremd" -> MockResponse.Builder().code(302).addHeader("Location", "http://localhost:$port/anderswo").build()
                    "/kreis" -> MockResponse.Builder().code(302).addHeader("Location", "/kreis").build()
                    "/still" -> MockResponse.Builder().onResponseStart(SocketEffect.Stall).build()
                    "/tot" -> MockResponse.Builder().onResponseStart(SocketEffect.CloseSocket()).build()
                    else -> MockResponse(code = 404)
                }
            }
        }
        start()
    }
    private val signs = CopyOnWriteArrayList<Sign>()
    private val radio = ExoReceiver(ApplicationProvider.getApplicationContext(), OkHttpClient()) { signs += it }
    @After fun close() { radio.stop(); server.close() }

    private fun play(path: String, until: Sign = Sign.BROKEN) {
        signs.clear(); asked.clear(); radio.play(Station("t", "Test", "http://127.0.0.1:${server.port}$path", Color.Black to Color.Black, Color.Black, {})); wait(until)
    }
    private fun wait(until: Sign, again: () -> Unit = { }) {
        val end = System.nanoTime() + 10_000_000_000; while (until !in signs) { assertTrue("Keine Antwort", System.nanoTime() < end); again(); shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(20)); Thread.sleep(5) }
    }

    @Test fun reportsAStationThatIsGoneOnceAndDoesNotAskAgainItself() { play("/weg"); assertEquals(1, asked.size); play("/tot"); assertFalse(Sign.SOUND in signs) }
    @Test fun followsOnlyToItsOwnHosts() {
        play("/hier"); assertEquals(listOf("/hier", "/weg"), asked.map { it.url.encodedPath })
        play("/fremd"); assertEquals("Der fremde Rechner erfährt nichts", listOf("/fremd"), asked.map { it.url.encodedPath })
        play("/kreis"); assertEquals(4, asked.size)
    }
    /** Wird der Kopfhörer ausgesteckt, ist das Radio sofort still, statt laut aus dem Gerät zu kommen. */
    @Test fun isSilentWhenTheHeadphonesAreUnplugged() {
        play("/still", Sign.WAITING); assertFalse(Sign.TAKEN in signs); // Der Player meldet sich auf einem eigenen Faden für diese Nachricht an. Darum kommt sie hier so oft, bis er sie hört.
        wait(Sign.TAKEN) { ApplicationProvider.getApplicationContext<android.content.Context>().sendBroadcast(android.content.Intent(android.media.AudioManager.ACTION_AUDIO_BECOMING_NOISY)) }; assertFalse("Und es ist keine Störung, die es selbst beheben möchte", Sign.BROKEN in signs)
    }
    @Test fun tellsNothingAboutAnyone() { play("/weg"); val r = asked.single(); assertTrue(r.headers.names().map { it.lowercase() }.toString(), r.headers.none { (n, _) -> n.lowercase() in setOf("cookie", "authorization", "referer") }) }
}
