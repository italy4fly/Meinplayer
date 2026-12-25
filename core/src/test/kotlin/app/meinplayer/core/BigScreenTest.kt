package app.meinplayer.core

import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BigScreenTest {
    private val http = OkHttpClient()
    private val got = mutableListOf<Credentials>()
    private val page = LoginPage("4711") { got += it; if (it.password == "geheim") null else "Passwort <falsch>" }

    private fun post(vararg fields: Pair<String, String>): String {
        val body = FormBody.Builder().apply { fields.forEach { (k, v) -> add(k, v) } }.build()
        return http.newCall(Request.Builder().url("http://127.0.0.1:${page.port}/").post(body).build()).execute().use { it.body.string() }
    }

    @Test fun pasteOnThePhoneLogsInTheTv() = page.use {
        val form = http.newCall(Request.Builder().url("http://127.0.0.1:${page.port}/?code=4711").build()).execute().use { it.body.string() }
        assertTrue("value=\"4711\"" in form)
        assertTrue("Fertig!" in post("code" to "4711", "text" to "Benutzername: anna\r\nPasswort: geheim\r\nServer: http://demo.tv:8080", "server" to "", "user" to "", "password" to ""))
        assertEquals(listOf(Credentials("http://demo.tv:8080", "anna", "geheim")), got)
    }

    @Test fun singleFieldsAndErrors() = page.use {
        assertTrue("fehlen" in post("code" to "4711", "text" to "Hallo"))
        val answer = post("code" to "4711", "text" to "", "server" to "demo.tv:8080", "user" to "\"><b>", "password" to "x")
        assertTrue("Passwort &lt;falsch&gt;" in answer)
        assertFalse("<b>" in answer)
        assertFalse("value=\"x\"" in answer) // das Passwort kommt nie zurück
        assertTrue("Fertig!" in post("code" to "4711", "server" to "demo.tv:8080", "user" to "anna", "password" to "geheim"))
    }

    @Test fun nothingWithoutTheCode() = page.use {
        repeat(20) { assertTrue("Code stimmt nicht" in post("code" to "%04d".format(it), "text" to "Benutzername: a Passwort: geheim Server: http://b.tv")) }
        assertTrue("Zu viele" in post("code" to "4711", "text" to "Benutzername: a Passwort: geheim Server: http://b.tv"))
        assertTrue(got.isEmpty())
    }

    private val modes = listOf(60f, 59.94f, 50f, 30f, 25f, 24f, 23.976f, 120f).mapIndexed { i, hz -> FrameRate.Mode(i, 3840, 2160, hz) } + FrameRate.Mode(9, 1920, 1080, 50f)

    @Test fun picksTheMatchingRefreshRate() {
        fun hz(fps: Float, current: Int = 0) = FrameRate.choose(fps, modes[current], modes)?.hz
        assertEquals(50f, hz(50f))
        assertEquals(50f, hz(25f))
        assertEquals(24f, hz(23.976f))
        assertNull(hz(29.97f)); assertNull(hz(60f)); assertNull(hz(25f, 2)) // passt schon
        assertNull(FrameRate.choose(50f, modes[0], listOf(modes[0], modes.last()))) // nie die Auflösung ändern
    }

    @Test fun measuresFromTimestamps() {
        assertEquals(50f, FrameRate.measure(List(40) { it * 20_000L })!!, 0.01f)
        assertEquals(23.976f, FrameRate.measure(List(60) { it * 1001_000L / 24 / 1000 * 1000 })!!, 0.05f) // auf Millisekunden gerundet, wie in MKV
        assertEquals(25f, FrameRate.measure(List(60) { it * 40_000L + if (it > 30) 400_000 else 0 })!!, 0.01f)
        assertNull(FrameRate.measure(List(10) { it * 20_000L }))
        assertNull(FrameRate.measure(List(40) { it * it * 1_000L }))
    }
}
