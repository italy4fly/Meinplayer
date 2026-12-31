package app.meinplayer.car

import app.meinplayer.core.Credentials
import okhttp3.HttpUrl
import java.net.URLEncoder

/**
 * Schreibt eine HLS-Playlist so um, dass keine Adresse mehr darin steht: An ihrer Stelle steht, was [address] dafür vergibt.
 * Durch kommt nur, was der Player braucht. Alles andere kann der Anbieter frei beschriften, auch mit dem Zugang.
 */
internal object Playlist {
    const val START = "#EXTM3U"
    private val plain = setOf(
        "#EXTM3U", "#EXT-X-VERSION", "#EXT-X-TARGETDURATION", "#EXT-X-MEDIA-SEQUENCE", "#EXT-X-DISCONTINUITY-SEQUENCE", "#EXT-X-PLAYLIST-TYPE", "#EXT-X-INDEPENDENT-SEGMENTS", "#EXT-X-I-FRAMES-ONLY",
        "#EXT-X-ENDLIST", "#EXT-X-DISCONTINUITY", "#EXT-X-BYTERANGE", "#EXT-X-PROGRAM-DATE-TIME", "#EXT-X-GAP", "#EXT-X-BITRATE",
    )
    private val listed = mapOf(
        "#EXT-X-KEY" to setOf("METHOD", "URI", "IV", "KEYFORMAT", "KEYFORMATVERSIONS"), "#EXT-X-SESSION-KEY" to setOf("METHOD", "URI", "IV", "KEYFORMAT", "KEYFORMATVERSIONS"), "#EXT-X-MAP" to setOf("URI", "BYTERANGE"),
        "#EXT-X-MEDIA" to setOf("TYPE", "URI", "GROUP-ID", "LANGUAGE", "NAME", "DEFAULT", "AUTOSELECT", "FORCED", "INSTREAM-ID", "CHANNELS"),
        "#EXT-X-STREAM-INF" to setOf("BANDWIDTH", "AVERAGE-BANDWIDTH", "CODECS", "RESOLUTION", "FRAME-RATE", "AUDIO", "VIDEO", "CLOSED-CAPTIONS"), "#EXT-X-START" to setOf("TIME-OFFSET", "PRECISE"),
    )
    // Was durchkommt, hat eine feste Form. Freien Text gibt es keinen, auch nicht in Namen von Gruppen.
    private val number = Regex("""-?\d{1,15}(?:[.x@/]\d{1,15}){0,8}""")
    private val word = Regex("""[A-Z]{2,10}\d{0,2}(?:-(?:[A-Z]{2,8}|\d{3})){0,2}""")
    private val time = Regex("""\d{4}-\d\d-\d\d[T ]\d\d:\d\d(?::\d\d(?:[.,]\d{1,9})?)?(?:Z|[+-]\d\d:?\d\d)?""")
    private val shapes = mapOf(
        "IV" to Regex("0[xX][0-9a-fA-F]{1,32}"), "LANGUAGE" to Regex("[A-Za-z]{2,3}(?:-[A-Za-z]{2,4}){0,2}"), "CHANNELS" to Regex("""\d{1,2}(?:/JOC)?"""),
        "CODECS" to Regex("""[a-z][a-z0-9-]{2,3}(?:\.[A-Za-z0-9]{1,8}){0,9}(?:, ?[a-z][a-z0-9-]{2,3}(?:\.[A-Za-z0-9]{1,8}){0,9}){0,5}"""),
        "KEYFORMAT" to Regex("identity|com\\.apple\\.streamingkeydelivery|com\\.microsoft\\.playready|com\\.widevine|urn:uuid:edef8ba9-79d6-4ace-a3c8-27dcd51d21ed"),
    )
    /** Ohne diese geht es auch. */
    private val spare = setOf("LANGUAGE", "CODECS", "CHANNELS", "RESOLUTION", "FRAME-RATE")
    private val attribute = Regex("""([A-Z0-9-]+)=("[^"]*"|[^",]*)""")
    private val duration = Regex("""\d{1,6}(?:\.\d{1,9})?""")

    /** @return null, wenn sich etwas darin nicht sicher umschreiben lässt */
    fun rewrite(text: String, base: HttpUrl, secrets: Collection<String>, address: (HttpUrl) -> String): String? {
        val out = StringBuilder()
        var names = 0; val groups = mutableMapOf<String, Int>()
        for (raw in text.removePrefix("\uFEFF").lineSequence()) {
            val line = raw.trim()
            if (line.isEmpty()) continue
            if (!line.startsWith("#")) { out.append(address(base.resolve(line) ?: return null)).append('\n'); continue }
            val tag = line.substringBefore(':'); val rest = line.substringAfter(':', "").trim()
            if (tag == "#EXTINF") { out.append("#EXTINF:").append(duration.matchAt(rest, 0)?.value ?: return null).append(",\n"); continue }
            if (tag in plain) { if (rest.isNotEmpty() && !number.matches(rest) && !word.matches(rest) && !time.matches(rest)) return null; out.append(tag); if (rest.isNotEmpty()) out.append(':').append(rest); out.append('\n'); continue }
            val allowed = listed[tag] ?: continue
            // Untertitel sind freier Text, und einen Knopf dafür gibt es im Auto nicht.
            if (tag == "#EXT-X-MEDIA" && "TYPE=SUBTITLES" in rest) continue
            val all = attribute.findAll(rest).toList().mapNotNull { m ->
                val (name, given) = m.destructured
                val bare = given.removeSurrounding("\"")
                when {
                    name !in allowed -> null
                    name == "URI" -> "URI=\"${address(base.resolve(bare) ?: return null)}\""
                    // Der Player verlangt einen Namen; gezeigt wird er nirgends.
                    name == "NAME" -> "NAME=\"${++names}\""
                    name in setOf("GROUP-ID", "AUDIO", "VIDEO") || name == "CLOSED-CAPTIONS" && bare != "NONE" -> "$name=\"${groups.getOrPut(bare) { groups.size + 1 }}\""
                    !(shapes[name]?.matches(bare) ?: (number.matches(bare) || word.matches(bare))) -> if (name in spare) null else return null
                    else -> "$name=$given"
                }
            }
            out.append(tag).append(':').append(all.joinToString(",")).append('\n')
        }
        return out.toString().takeIf { clean(it, secrets) }
    }

    /** Die letzte Prüfung, unabhängig davon, wie es zustande kam. */
    fun clean(text: String, secrets: Collection<String>): Boolean {
        val rest = text.replace(own, "")
        return "://" !in rest && secrets.none { s ->
            // Ein Zugang aus Ziffern steckt zufällig in vielen Zahlen, ein ganz kurzer in vielen Wörtern: Dort zählt nur das Ganze. An Buchstaben oder Strichen angehängt ist eine Nummer trotzdem eine.
            val part = if (s.length < 4) "[\\w.]" else if (s.all(Char::isDigit)) "[0-9a-fx.]" else null
            if (part != null) Regex("(?<!$part)${Regex.escape(s)}(?!$part)", RegexOption.IGNORE_CASE).containsMatchIn(rest) else rest.contains(s, ignoreCase = true)
        }
    }
    private val own = Regex("draht://[0-9a-f]{32}/[0-9]+")

    /** Alles, was nie hinüber darf, in jeder Schreibweise. */
    fun secrets(c: Credentials?, address: HttpUrl): List<String> = (listOfNotNull(c?.username, c?.password, c?.server?.substringAfter("://")?.substringBefore('/')?.substringBefore(':')) + address.host)
        .filter { it.isNotBlank() }.flatMap { listOf(it, URLEncoder.encode(it, "UTF-8"), URLEncoder.encode(it, "UTF-8").replace("+", "%20")) }.distinct()
}
