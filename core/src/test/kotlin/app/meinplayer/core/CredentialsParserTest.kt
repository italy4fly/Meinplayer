package app.meinplayer.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CredentialsParserTest {
    private val expected = Credentials("http://tv.example.com:8080", "anna", "s3cret")
    private fun check(text: String) = assertEquals(text, expected.let { listOf(it.server, it.username, it.password) },
        CredentialsParser.parse(text)?.let { listOf(it.server, it.username, it.password) })

    @Test fun formats() {
        check("Xtream Codes Zugriff\n\nBenutzername: anna\nPasswort: s3cret\nServer: http://tv.example.com:8080")
        check("Username: anna Password: s3cret Host: tv.example.com:8080")
        check("http://tv.example.com:8080/get.php?username=anna&password=s3cret&type=m3u_plus&output=ts")
        check("Dein Link: http://tv.example.com:8080/player_api.php?username=anna&password=s3cret.".removeSuffix("."))
        check("Server URL: http://tv.example.com:8080/\nUser: anna\nPass: s3cret")
        check("Zugangsdaten Login:\nBenutzername: anna\nPasswort: s3cret\nURL: http://tv.example.com:8080")
        check("Host: tv.example.com\nPort: 8080\nUsername: anna\nPassword: s3cret")
        check("*Username:* anna\n*Password:* s3cret\n*Server:* http://tv.example.com:8080")
        check("Benutzername:\nanna\nPasswort:\ns3cret\nServer:\nhttp://tv.example.com:8080")
        assertEquals(Credentials("http://tv.example.com:8080", "user123", "pass123"), CredentialsParser.parse("Username: user123 Password: pass123 Host: tv.example.com:8080"))
        assertEquals(Credentials("http://host.tv:8000", "login7", "pw1"), CredentialsParser.parse("User: login7 Pass: pw1 Server: host.tv Port: 8000"))
        assertNull(CredentialsParser.parse("Hallo Welt"))
    }

    @Test fun servers() {
        assertEquals("http://a.b", CredentialsParser.normalizeServer(" a.b/ "))
        assertEquals("https://a.b", CredentialsParser.normalizeServer("https://a.b:443"))
        assertEquals("http://a.b:80".removeSuffix(":80"), CredentialsParser.normalizeServer("http://a.b:80/get.php"))
        assertNull(CredentialsParser.normalizeServer("nicht gültig"))
        assertNull(CredentialsParser.normalizeServer(""))
    }

    @Test fun neverPrintsSecrets() = assertEquals("Credentials(***)", expected.toString())
}
