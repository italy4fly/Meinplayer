package app.meinplayer

import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import okhttp3.Call
import okhttp3.Callback
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class DeadLinksTest {
    private var now = 0L
    private var online = true
    private val dead = DeadLinks({ online }, { now })
    /** Zählt, was wirklich ins Netz ginge. */
    private var asked = 0
    @Volatile private var answer: () -> Unit = { }
    private val http = OkHttpClient.Builder().addInterceptor(dead).addInterceptor { asked++; answer(); it.proceed(it.request()) }.build()
    private val server = MockWebServer().apply {
        dispatcher = object : Dispatcher() { override fun dispatch(request: RecordedRequest) = MockResponse(code = request.url.pathSegments.first().toInt()) }
        start()
    }
    private fun get(path: String): Int? = try { http.newCall(Request.Builder().url(server.url(path)).build()).execute().use { it.code } } catch (_: IOException) { null }

    @After fun tearDown() = server.close()

    @Test fun goneImagesAreNotAskedForAgain() {
        assertEquals(404, get("/404"))
        assertEquals("Sofort ein Fehler, ohne Anfrage", null, get("/404")); assertEquals(1, asked)
        now += DeadLinks.LONG - 1; get("/404"); assertEquals(1, asked)
        now += 1; assertEquals(404, get("/404")); assertEquals(2, asked)
        get("/410"); get("/410"); assertEquals(3, asked)
        get("/403"); now += DeadLinks.SHORT; get("/403"); assertEquals("Eine Ablehnung gilt nur kurz", 5, asked)
        repeat(2) { assertEquals(200, get("/200")); assertEquals(500, get("/500")) }
        assertEquals("Anderes wird nicht gemerkt", 9, asked)
        dead.clear(); assertEquals(404, get("/404")); assertEquals(10, asked)
    }

    @Test fun deadServersGetAShortBreakButOnlyWhenOnline() {
        answer = { throw java.net.UnknownHostException("weg") }
        online = false
        repeat(2) { get("/200") }; assertEquals("Ohne Internet liegt es nicht an der Adresse", 2, asked)
        online = true
        repeat(2) { get("/200") }; assertEquals(3, asked)
        now += DeadLinks.SHORT; answer = { }
        assertEquals(200, get("/200"))
    }

    @Test fun scrollingPastIsNoFailure() {
        val waiting = CountDownLatch(1); val go = CountDownLatch(1); val done = CountDownLatch(1)
        answer = { waiting.countDown(); go.await(5, TimeUnit.SECONDS) }
        val call = http.newCall(Request.Builder().url(server.url("/200")).build())
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) = done.countDown()
            override fun onResponse(call: Call, response: Response) { response.close(); done.countDown() }
        })
        assertTrue(waiting.await(5, TimeUnit.SECONDS)); call.cancel(); go.countDown(); assertTrue(done.await(5, TimeUnit.SECONDS))
        answer = { }
        assertEquals(200, get("/200"))
    }

    @Test fun failuresOfTheOldNetworkDoNotCount() {
        // Das WLAN reisst ab, das Handynetz übernimmt, und erst danach scheitert die alte Verbindung.
        answer = { dead.clear(); throw java.net.SocketTimeoutException("altes Netz") }
        assertEquals(null, get("/200"))
        answer = { }
        assertEquals(200, get("/200"))
    }

    @Test fun aBrokenSystemServiceIsNotACrash() {
        val context = object : android.content.ContextWrapper(null) { override fun getSystemService(name: String): Any = throw SecurityException("Package android does not belong to 10123"); override fun getSystemServiceName(c: Class<*>) = "x" }
        assertEquals(false, DeadLinks.online(context))
    }

    @Test fun memoryIsBounded() {
        answer = { throw IOException("weg") }
        get("/200?0")
        for (i in 1..DeadLinks.MAX) get("/200?$i")
        get("/200?${DeadLinks.MAX}"); assertEquals(DeadLinks.MAX + 1, asked)
        get("/200?0"); assertEquals("Das Älteste ist vergessen", DeadLinks.MAX + 2, asked)
    }
}
