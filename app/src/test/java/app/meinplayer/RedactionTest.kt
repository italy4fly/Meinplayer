package app.meinplayer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Alle Werte sind erfunden. */
class RedactionTest {
    private val bad = listOf("geheim", "anna", "panel", "example", "fritz", "192.168", "203.0.113", "2001:db8", "fe80", "Z2VoZWlt", "4711")

    private fun check(text: String, vararg known: String) {
        val clean = Redaction.clean(text, known.toList())
        for (b in bad) assertTrue("„$b“ steht noch in: $clean\nvorher: $text", !clean.replace("‹geheim›", "").contains(b, ignoreCase = true))
    }

    @Test fun addressesInAnyForm() = listOf(
        "Response{protocol=http/1.1, code=403, message=Forbidden, url=http://panel.example:8080/live/anna/geheim/4711.ts}",
        "http://panel.example/anna/geheim/4711",
        "HTTPS://PANEL.EXAMPLE/movie/anna/geheim/4711.mkv?token=geheim",
        "http://anna:geheim@panel.example:8080/",
        "java.io.IOException: http://panel.example/live/anna/ge'he\"im)4711/1.m3u8 kaputt",
        "rtmp://panel.example/anna/geheim",
        "http:/panel.example/anna/geheim",
        "Umleitung auf http%3A%2F%2Fpanel.example%2Flive%2Fanna%2Fgeheim%2F4711.ts",
        "panel.example:8080/live/anna/geheim/4711.ts",
        "panel.example",
        "(panel.example)",
        "-panel.example,",
        "Kein Kontakt zu panel.example.",
        "müller-panel.example antwortet nicht",
        "panel.example.: Name or service not known",
        "/player_api.php?username=anna&password=geheim&action=get_live_streams",
        "get.php?username=anna",
        "/live/anna/geheim/4711.ts",
        "live/anna/geheim/4711.ts",
        "/anna/geheim/4711",
        "geheim/4711.ts",
        "GET /series/anna/geheim/4711.mp4 HTTP/1.1",
        "/0123abcd/r/aHR0cDovL3BhbmVsLmV4YW1wbGUvbGl2ZS9hbm5hL2dlaGVpbS8x/4711.ts",
        "aHR0cDovL3BhbmVsLmV4YW1wbGUvYW5uYS9nZWhlaW0vMQZ2VoZWlt",
    ).forEach { check(it) }

    @Test fun networkErrors() = listOf(
        "Unable to resolve host \"panel.example\": No address associated with hostname",
        "Unable to resolve host \"panel\": No address associated with hostname",
        "Failed to connect to panel/203.0.113.7:8080",
        "failed to connect to /203.0.113.7 (port 80) from /192.168.1.20 (port 40112) after 6000ms",
        "Failed to connect to /[2001:db8::7]:8080",
        "connect to fe80::1%wlan0 failed",
        "Hostname panel.example not verified:\n    certificate: sha256/AbCdEf0123456789AbCdEf0123456789AbCdEf01234=\n    DN: CN=*.panel.example,O=Panel\n    subjectAltNames: [panel.example, www.panel.example]",
        "unexpected end of stream on panel:8080",
        "Invalid URL host: \"panel und mehr geheim\"",
        "Verbindung zu fritz.box abgelehnt, 192.168.178.1",
        "CLEARTEXT communication to panel.example not permitted by network security policy",
        "Expected URL scheme 'http' or 'https' but no scheme was found for anna:g...",
    ).forEach { check(it) }

    @Test fun credentialsInAnyForm() = listOf(
        "username=anna&password=geheim",
        "username=anna, password=geheim",
        "user anna, password geheim abgelehnt",
        "Benutzer 'anna' unbekannt",
        "{\"username\":\"anna\", \"password\": \"geheim mit Leerzeichen\"}",
        "Credentials(server=http://panel.example, username=anna, password=geheim)",
        "Benutzername: anna\nPasswort: geheim",
        "Authorization: Basic YW5uYTpnZWhlaW0=",
        "Unexpected JSON token at offset 12: Expected EOF at path: $\nJSON input: .....ame\":\"anna\",\"x\":\"geheim\", mehr geheim\nund geheim",
        "For input string: \"geheim\"",
        "Unexpected char 0x0a at 3 in Cookie value: geheim",
        "Mail an anna.muster@example.org ging nicht",
        "anna@panel",
    ).forEach { check(it) }

    @Test fun knownValuesGoEvenWithoutAnyHint() {
        check("Antwort war annageheim und GEHEIM", "geheim", "anna")
        check("Rest p%C3%A4ss geheim ", "geheim", "päss")
        assertEquals("Rest ‹geheim›", Redaction.clean("Rest p%C3%A4ss", listOf("päss")))
        check("Zu panel und Panel geschickt", "http://panel:8080/")
        assertEquals("zu kurz, um zu verraten", Redaction.clean("zu kurz, um zu verraten", listOf("zu", "")))
    }

    @Test fun whatHelpsStays() = listOf(
        "java.lang.String cannot be cast to app.meinplayer.playback.Playable\$Live",
        "Attempt to invoke virtual method on a null object reference",
        "/data/user/0/app.meinplayer/files/family.json: open failed: ENOSPC (No space left on device)",
        "Address already in use",
        "Index 5 out of bounds for length 3",
        "HTTP 404",
        "Field 'activeId' is required",
    ).forEach { assertEquals(it, Redaction.clean(it)) }

    @Test fun hugeTextsDoNotStallTheCrash() {
        // Der erste Durchgang muss sich auf einem vollen Rechner erst warmlaufen. Rechnet eine Regel wirklich ewig, tut sie es jedes Mal.
        var best = Long.MAX_VALUE
        repeat(3) {
            val start = System.nanoTime()
            if (best > 5_000) {
                for (c in listOf("a", "a1", "a.", "a-", "1:", "/", "\"", "user", "a@")) Redaction.clean(c.repeat(4_000 / c.length))
                best = minOf(best, (System.nanoTime() - start) / 1_000_000)
            }
        }
        assertTrue("$best ms", best < 5_000)
    }
}
