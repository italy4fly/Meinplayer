package app.meinplayer.sternenreise

import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import org.json.JSONObject
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/** Die Seite kommt ganz aus der App, und nichts führt hinaus. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PagesTest {
    private val assets = ApplicationProvider.getApplicationContext<android.app.Application>().assets
    private fun get(url: String) = answer(assets, Uri.parse(url))

    @Test fun onlyThePagesOwnFiles() {
        for ((name, mime) in FILES) get("https://$HOST/$name").let { assertEquals(name, 200, it.statusCode); assertEquals(mime, it.mimeType); assertTrue(name, it.data.readBytes().isNotEmpty()); assertTrue("default-src 'none'" in it.responseHeaders.getValue("Content-Security-Policy")) }
        for (url in listOf("https://$HOST/", "https://$HOST/../rahmen.js", "https://$HOST/fonts/Andika-OFL.txt", "http://$HOST/index.html", "https://fonts.googleapis.com/css2", "https://example.com/index.html", "file:///android_asset/sternenreise/index.html", "content://a/index.html", "data:text/html,x")) get(url).let { assertEquals(url, 404, it.statusCode); assertEquals(0, it.data.readBytes().size) }
    }

    @Test fun nothingIsAskedOfGoogle() {
        val page = get(START).data.readBytes().decodeToString()
        assertFalse("http://" in page || "https://" in page); assertFalse("google" in page.lowercase())
        assertTrue("fonts/fonts.css" in page); assertEquals("Der Rahmen kommt genau einmal und zuletzt", page.lastIndexOf("<script"), page.indexOf("<script src=\"rahmen.js\">"))
        // Jede Schrift, von der das Blatt spricht, ist auch dabei.
        val css = get("https://$HOST/fonts/fonts.css").data.readBytes().decodeToString(); val used = Regex("url\\(['\"]?([^'\")]+)").findAll(css).map { "fonts/" + it.groupValues[1] }.toSet()
        assertEquals(FILES.keys.filter { it.startsWith("fonts/") && !it.endsWith(".css") }.toSet(), used)
        // Damit prüft pruefe.js im Browser genau das, was auch die App ausliefert.
        val out = File("build/seite").apply { deleteRecursively() }
        for (name in FILES.keys) File(out, name).apply { parentFile!!.mkdirs(); writeBytes(get("https://$HOST/$name").data.readBytes()) }
        File("src/test/seite/selftest.js").copyTo(File(out, "selftest.js")); File(out, "kopf.json").writeText(JSONObject(HEADERS).toString())
    }

    @Test fun theSaveComesBackAndDamageDoesNoHarm() {
        val c = ApplicationProvider.getApplicationContext<android.app.Application>()
        fun store(kid: String) = Store(c, "spielen/sternenreise-$kid.txt", "sternenreise")
        store("a").apply { assertNull(load()); save("{\"stickers\":[\"x\"]}"); assertEquals("Auch bevor es geschrieben ist", "{\"stickers\":[\"x\"]}", load()); save("x".repeat(MOST + 1)); flush(); close() }
        store("a").apply { assertEquals("{\"stickers\":[\"x\"]}", load()); close() }; store("b").apply { assertNull("Jedes Kind hat seinen eigenen Stand", load()); close() }
        for (text in listOf("", "sternenreise 1\n", "sternenreise 1\n{\"a\":", "[1]", "{}")) { store("a").apply { file.writeText(text); assertNull(text, load()); save("{\"neu\":1}"); flush(); close() }; store("a").apply { assertNotNull(load()); close() } }
        assertArrayEquals("Der alte Stand liegt noch daneben", "{}".toByteArray(), File(c.filesDir, "spielen/sternenreise-a.txt.kaputt").readBytes())
    }
}
