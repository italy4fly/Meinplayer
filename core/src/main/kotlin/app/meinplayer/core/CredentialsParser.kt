package app.meinplayer.core

import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/**
 * Versteht, was Anbieter so verschicken: den kompletten Textblock ("Benutzername: … Passwort: … Server: …"),
 * einen get.php-/player_api.php-Link oder einen Stream-Link.
 */
object CredentialsParser {

    private val url = Regex("""https?://[^\s"'<>]+""", RegexOption.IGNORE_CASE)
    private val user = Regex("""(?:benutzername|benutzer|username|user ?name|user|login|nutzername)\s*[:=]\s*(\S+)""", RegexOption.IGNORE_CASE)
    private val pass = Regex("""(?:passwort|password|kennwort|pass|pw)\s*[:=]\s*(\S+)""", RegexOption.IGNORE_CASE)
    private val server = Regex("""(?:server|host|portal|url|dns|adresse)[^:=\n]{0,12}[:=]\s*(\S+)""", RegexOption.IGNORE_CASE)

    fun parse(text: String): Credentials? {
        for (m in url.findAll(text)) {
            val u = m.value.trimEnd('.', ',', ';', ')').toHttpUrlOrNull() ?: continue
            val name = u.queryParameter("username")
            val pw = u.queryParameter("password")
            if (!name.isNullOrBlank() && !pw.isNullOrBlank()) {
                return Credentials(origin(u.scheme, u.host, u.port), name, pw)
            }
        }
        val name = user.find(text)?.groupValues?.get(1)
        val pw = pass.find(text)?.groupValues?.get(1)
        val host = server.find(text)?.groupValues?.get(1) ?: url.find(text)?.value
        if (name == null || pw == null || host == null) return null
        return normalizeServer(host)?.let { Credentials(it, name, pw) }
    }

    /** "example.com:8080/" → "http://example.com:8080"; null, wenn das keine Adresse ist. */
    fun normalizeServer(input: String): String? {
        val t = input.trim().trimEnd('/', ',', ';')
        if (t.isEmpty() || t.any { it.isWhitespace() }) return null
        val u = (if (t.contains("://")) t else "http://$t").toHttpUrlOrNull() ?: return null
        val base = origin(u.scheme, u.host, u.port)
        val path = u.encodedPath.trimEnd('/')
        // Manche Panels liegen in einem Unterordner; bekannte Endpunkte gehören aber nicht zur Basis.
        return if (path.isEmpty() || path.endsWith(".php") || path.endsWith("/c")) base else base + path
    }

    private fun origin(scheme: String, host: String, port: Int): String {
        val default = if (scheme == "https") 443 else 80
        val h = if (host.contains(':')) "[$host]" else host
        return if (port == default) "$scheme://$h" else "$scheme://$h:$port"
    }
}
