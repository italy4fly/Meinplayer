package app.meinplayer.sternenreise

import android.content.res.AssetManager
import android.net.Uri
import android.webkit.WebResourceResponse
import java.io.ByteArrayInputStream
import java.io.IOException
import java.io.InputStream

/** Eine Adresse, die es nirgends gibt: Selbst wenn etwas durchrutschte, käme es nirgends an. */
internal const val HOST = "sternenreise.invalid"
internal const val START = "https://$HOST/index.html"

/** Mehr als diese Dateien gibt es für die Seite nicht. */
internal val FILES = mapOf(
    "index.html" to "text/html", "rahmen.js" to "text/javascript", "fonts/fonts.css" to "text/css",
    "fonts/Andika-Regular.ttf" to "font/ttf", "fonts/Andika-Bold.ttf" to "font/ttf", "fonts/Baloo2-Bold.woff2" to "font/woff2",
)

/** Auch die Seite selbst darf nichts anderes holen und nirgends hin, egal was darin steht. */
internal val HEADERS = mapOf("Content-Security-Policy" to "default-src 'none'; script-src 'self' 'unsafe-inline'; style-src 'self' 'unsafe-inline'; font-src 'self'; img-src 'self' data:; base-uri 'none'; form-action 'none'")

/**
 * index.html liegt hier so, wie sie auf main steht, und lässt sich darum einfach austauschen.
 * Erst beim Öffnen kommen die Schriften aus der App statt von Google, und am Schluss der Rahmen dazu.
 */
internal fun frame(html: String) = html.lines().mapNotNull { l -> when {
    "fonts.googleapis.com/css2" in l -> "<link rel=\"stylesheet\" href=\"fonts/fonts.css\">"
    "rel=\"preconnect\"" in l -> null
    else -> l
} }.joinToString("\n").replace("</body>", "<script src=\"rahmen.js\"></script>\n</body>")

/** Jede Anfrage endet hier: Entweder liegt die Datei in der App, oder es gibt sie nicht. */
internal fun answer(assets: AssetManager, url: Uri): WebResourceResponse {
    val path = url.path.orEmpty().removePrefix("/"); val mime = FILES[path].takeIf { url.scheme == "https" && url.host == HOST }
    fun reply(code: Int, word: String, type: String, body: InputStream) = WebResourceResponse(type, if (type.startsWith("text")) "utf-8" else null, code, word, HEADERS, body)
    val file = try { mime?.let { assets.open("sternenreise/$path") } } catch (_: IOException) { null }
    if (mime == null || file == null) return reply(404, "Not Found", "text/plain", ByteArrayInputStream(ByteArray(0)))
    return reply(200, "OK", mime, if (path == "index.html") frame(file.use { it.readBytes().decodeToString() }).byteInputStream() else file)
}
