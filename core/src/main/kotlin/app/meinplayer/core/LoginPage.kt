package app.meinplayer.core

import java.io.BufferedInputStream
import java.io.Closeable
import java.io.IOException
import java.io.InputStream
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger

/**
 * Lange Zugangsdaten mit der TV-Fernbedienung zu tippen ist eine Qual. Darum zeigt der Fernseher eine kleine Seite im Heimnetz:
 * Handy verbindet sich, Nachricht des Anbieters einfügen, fertig. Die Seite gibt nie etwas preis, sie nimmt nur entgegen –
 * und auch das nur mit dem Code, der gerade auf dem Fernseher steht.
 *
 * @param submit meldet an; liefert null bei Erfolg, sonst den Grund. Läuft auf einem Hintergrund-Thread.
 */
class LoginPage(private val code: String, private val submit: (Credentials) -> String?) : Closeable {
    private val socket = try { ServerSocket(PORT) } catch (_: IOException) { ServerSocket(0) }
    private val workers = Executors.newFixedThreadPool(4) { Thread(it, "Anmeldeseite").apply { isDaemon = true } }
    private val wrong = AtomicInteger()
    private val busy = Any()
    val port: Int get() = socket.localPort

    init {
        Thread({
            while (!socket.isClosed) {
                val client = try { socket.accept() } catch (_: IOException) { continue }
                try { workers.execute { client.use(::serve) } } catch (_: java.util.concurrent.RejectedExecutionException) { client.close() }
            }
        }, "Anmeldeseite").apply { isDaemon = true }.start()
    }

    override fun close() {
        try { socket.close() } catch (_: IOException) { }
        workers.shutdown() // eine laufende Antwort ("Fertig") geht noch hinaus
    }

    private fun serve(client: Socket) {
        try {
            client.soTimeout = 10_000
            val input = BufferedInputStream(client.getInputStream())
            val request = line(input)?.split(' ') ?: return
            var length = 0
            var budget = 100
            while (true) {
                val header = line(input) ?: return
                if (header.isEmpty()) break
                if (--budget < 0) return
                if (header.startsWith("Content-Length:", true)) length = header.substringAfter(':').trim().toIntOrNull() ?: 0
            }
            val path = request.getOrElse(1) { "/" }
            val answer = when {
                request[0] == "GET" && path.substringBefore('?') == "/" -> 200 to form(fields(path.substringAfter('?', ""))["code"].orEmpty(), emptyMap(), null)
                request[0] == "POST" && length in 0..MAX_BODY -> 200 to receive(fields(String(read(input, length))))
                else -> 404 to page("<p>Diese Seite gibt es hier nicht.</p>")
            }
            val body = answer.second.toByteArray()
            client.getOutputStream().apply {
                write(("HTTP/1.1 ${answer.first} OK\r\nContent-Type: text/html; charset=utf-8\r\nContent-Length: ${body.size}\r\nCache-Control: no-store\r\n" +
                    "Referrer-Policy: no-referrer\r\nContent-Security-Policy: default-src 'none'; style-src 'unsafe-inline'; form-action 'self'\r\nConnection: close\r\n\r\n").toByteArray())
                write(body)
                flush()
            }
        } catch (_: IOException) {
            // Handy weg oder Verbindung abgebrochen
        }
    }

    private fun receive(f: Map<String, String>): String {
        val sent = f["code"].orEmpty().filter { it.isDigit() }
        if (wrong.get() >= MAX_WRONG) return page("<p>Zu viele falsche Codes. Öffne die App auf dem Fernseher neu.</p>")
        if (sent != code) { wrong.incrementAndGet(); return form("", f, "Der Code stimmt nicht. Er steht auf dem Fernseher.") }
        val credentials = CredentialsParser.parse(f["text"].orEmpty()) ?: single(f)
            ?: return form(sent, f, "Darin fehlen Benutzername, Passwort oder Server. Füge die ganze Nachricht deines Anbieters ein.")
        // Doppelt getippt: nacheinander statt durcheinander.
        val error = synchronized(busy) { submit(credentials) }
        return if (error == null) page("<div class=ok>✓</div><h1>Fertig!</h1><p>Der Fernseher ist angemeldet. Diese Seite kannst du schließen.</p>") else form(sent, f, error)
    }

    private fun single(f: Map<String, String>): Credentials? {
        val server = CredentialsParser.normalizeServer(f["server"].orEmpty()) ?: return null
        val user = f["user"].orEmpty().trim()
        val password = f["password"].orEmpty().trim()
        return if (user.isEmpty() || password.isEmpty()) null else Credentials(server, user, password)
    }

    private fun form(code: String, old: Map<String, String>, error: String?) = page(buildString {
        append("<h1>Fernseher anmelden</h1>")
        if (error != null) append("<p class=err>${escape(error)}</p>")
        append("<form method=post action=/ autocomplete=off>")
        append("<label>Code vom Fernseher<input name=code inputmode=numeric maxlength=4 required value=\"${escape(code.filter { it.isDigit() }.take(4))}\"></label>")
        append("<label>Nachricht deines Anbieters oder Playlist-Link<textarea name=text rows=6 autocapitalize=off autocorrect=off spellcheck=false placeholder=\"Hier einfügen\">${escape(old["text"].orEmpty())}</textarea></label>")
        append("<details${if (old["server"].isNullOrBlank()) "" else " open"}><summary>Oder einzeln eintippen</summary>")
        append("<label>Server<input name=server autocapitalize=off autocorrect=off spellcheck=false value=\"${escape(old["server"].orEmpty())}\"></label>")
        append("<label>Benutzername<input name=user autocapitalize=off autocorrect=off spellcheck=false value=\"${escape(old["user"].orEmpty())}\"></label>")
        append("<label>Passwort<input name=password type=password></label></details>")
        append("<button>Fernseher anmelden</button></form>")
        append("<p class=dim>Die Daten gehen direkt an deinen Fernseher und verlassen dein Heimnetz auf diesem Weg nicht.</p>")
    })

    private fun page(content: String) = """<!doctype html><html lang=de><meta charset=utf-8><meta name=viewport content="width=device-width,initial-scale=1"><title>MeinPlayer</title><style>
body{margin:0;background:#0b0f17;color:#edf1f8;font:17px/1.5 system-ui,sans-serif}main{max-width:30rem;margin:auto;padding:28px 20px}h1{font-size:26px;margin:0 0 16px}
label{display:block;margin:16px 0 0;color:#a6b1c4;font-size:15px}input,textarea{box-sizing:border-box;width:100%;margin-top:6px;padding:14px;border:1px solid #55617a;border-radius:14px;background:#141b28;color:#edf1f8;font:inherit}
summary{margin-top:18px;color:#f5b84b}button{width:100%;margin-top:24px;padding:16px;border:0;border-radius:28px;background:#f5b84b;color:#2a1c00;font:600 17px system-ui,sans-serif}
.err{color:#ff8a80}.dim{color:#a6b1c4;font-size:14px;margin-top:24px}.ok{font-size:64px;color:#7ed6a5}footer{color:#a6b1c4;font-size:13px;margin-top:32px}</style><main>$content<footer>MeinPlayer · Powered by Mascaro Intelligence</footer></main></html>"""

    private fun escape(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")

    private fun fields(encoded: String): Map<String, String> = encoded.split('&').mapNotNull { part ->
        try { URLDecoder.decode(part.substringBefore('='), "UTF-8") to URLDecoder.decode(part.substringAfter('=', ""), "UTF-8") } catch (_: IllegalArgumentException) { null }
    }.toMap()

    private fun line(input: InputStream): String? {
        val text = StringBuilder()
        while (true) {
            val c = input.read()
            if (c < 0) return null
            if (c == '\n'.code) return text.toString().trimEnd('\r')
            if (text.length > 8_192) return null
            text.append(c.toChar())
        }
    }

    private fun read(input: InputStream, length: Int): ByteArray {
        val bytes = ByteArray(length)
        var at = 0
        while (at < length) { val n = input.read(bytes, at, length - at); if (n < 0) throw IOException("abgebrochen"); at += n }
        return bytes
    }

    private companion object {
        /** Leicht abzutippen; ist er belegt, tut es jeder andere. */
        const val PORT = 8899
        const val MAX_BODY = 32_768
        const val MAX_WRONG = 20
    }
}
