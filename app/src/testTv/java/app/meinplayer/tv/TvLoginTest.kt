package app.meinplayer.tv

import android.view.KeyEvent
import app.meinplayer.core.LoginPage
import app.meinplayer.core.XtreamException
import app.meinplayer.data.SessionState
import app.meinplayer.graph
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-land-television-xhdpi-notouch-dpad")
class TvLoginTest : TvRobot() {
    @Test fun loginByHand() {
        see("Willkommen")
        focusOn("Fernbedienung tippen")
        shot("01-anmelden")
        ok(); focusOn("Server")
        back(); focusOn("Fernbedienung tippen")
        ok(); focusOn("Server")
        ok()
        see("http://")
        shot("02-tasten")
        type(server.address.removePrefix("http://").substringBefore(":"))
        // Der Doppelpunkt hat auf dem Bildschirm eine eigene Taste.
        down(3)
        until("Doppelpunkt") { if (focus().startsWith(":")) true else { right(); false } }
        ok()
        type(server.address.substringAfterLast(":").trimEnd('/'))
        down()
        focusOn("Fertig"); ok()
        focusOn("Server"); down(); ok(); type("anna"); down(5); focusOn("Fertig"); ok()
        focusOn("Benutzername"); down(); ok(); type("falsch"); down(5); focusOn("Fertig"); ok()
        focusOn("Passwort"); down(); focusOn("Anmelden"); ok()
        see("falsch.")
        shot("03-falsch")
        up(); ok(); repeat(6) { press(KeyEvent.KEYCODE_DEL) }; type("geheim"); down(5); ok()
        focusOn("Passwort"); down(); ok()
        until("angemeldet") { graph.repository.library.value?.isEmpty == false }
    }

    /** Das Handy schickt die Nachricht des Anbieters an die kleine Seite, die der Fernseher zeigt. */
    @Test fun loginFromPhone() {
        see("Willkommen")
        val repository = graph.repository
        val page = LoginPage("4711") { c -> try { runBlocking { repository.login(c) }; null } catch (e: XtreamException) { e.message } }
        fun send(code: String, password: String): String = (URL("http://127.0.0.1:${page.port}/").openConnection() as HttpURLConnection).run {
            requestMethod = "POST"; doOutput = true
            outputStream.write(listOf("code" to code, "text" to "Benutzername: anna\nPasswort: $password\nServer: ${server.address}").joinToString("&") { (k, v) -> "$k=${URLEncoder.encode(v, "UTF-8")}" }.toByteArray())
            (if (responseCode < 400) inputStream else errorStream).bufferedReader().readText()
        }
        try {
            send("0000", "geheim"); assertEquals(SessionState.LoggedOut, graph.repository.session.value)
            assertTrue("falsch" in send("4711", "daneben")); assertEquals(SessionState.LoggedOut, graph.repository.session.value)
            send("4711", "geheim")
            until("angemeldet") { graph.repository.library.value?.isEmpty == false }
        } finally { page.close() }
    }
}
