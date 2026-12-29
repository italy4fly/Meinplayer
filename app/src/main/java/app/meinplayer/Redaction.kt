package app.meinplayer

import java.net.URLEncoder

/**
 * Nimmt aus fremden Texten alles heraus, was zu jemandem oder zu einem Anbieter führt. Fehlertexte enthalten Adressen in jeder Form,
 * und bei Xtream stehen Benutzername und Passwort mitten in der Adresse. Darum im Zweifel lieber zu viel als zu wenig.
 */
object Redaction {
    private const val ADDRESS = "‹Adresse›"
    private const val SECRET = "‹geheim›"

    /**
     * Reihenfolge zählt: erst ganze Adressen, dann was davon ohne den Anfang übrig sein kann.
     * Jede Regel beginnt nur am Wortanfang, sonst rechnete ein langer Text mitten im Absturz ewig.
     */
    private val rules: List<Pair<Regex, String>> = listOf(
        // Beim Lesen von Antworten zitiert der Fehler ein Stück davon, mitten aus dem Text: Da ist kein Feldname mehr verlässlich.
        Regex("""JSON input:.*""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)) to "JSON input: $SECRET",
        // Alles bis zum nächsten Leerzeichen: Ein Passwort darf auch Klammern und Anführungszeichen enthalten.
        Regex("""(?<!\S)\S*:/\S*""") to ADDRESS,
        // Verschlüsselt geschrieben: http%3A%2F%2F…
        Regex("""(?<!\S)\S*%(?:2F|3A|40|3D|3F|26)\S*""", RegexOption.IGNORE_CASE) to ADDRESS,
        // username=…, "password": "…", Passwort: …
        Regex(
            """((?<![\p{L}_-])[\p{L}_-]*(?:user|benutzer|pass|pwd|kennwort|token|secret|login|credential|auth|key|cookie|session|value)[\p{L}_-]*["']?\s*(?:[=:]|\bis\b|\bist\b)\s*)(?:(?:bearer|basic)\s+)?("[^"]*"?|'[^']*'?|\S+)""",
            RegexOption.IGNORE_CASE,
        ) to "$1$SECRET",
        Regex("""\b(?:bearer|basic)\s+\S+""", RegexOption.IGNORE_CASE) to SECRET,
        Regex("""(?<!\S)\S*\.php\S*""", RegexOption.IGNORE_CASE) to ADDRESS,
        Regex("""(?<!\S)[^\s@]+@(?![0-9a-f]{1,8}\b)\S+""", RegexOption.IGNORE_CASE) to "‹Mail›",
        // Namen ohne Punkt, etwa der eines Geräts im Heimnetz, erkennt man nur an dem, was davor steht.
        Regex("""\b((?:(?:resolve host|connect to|connection to|connected to|hostname|host|was found for)\b["']?[ =:]+|(?:server|address|CN|DNS)["']?\s*[=:]\s*))(?!["'(\[]?‹)(?:"[^"]*"?|'[^']*'?|\S+)""", RegexOption.IGNORE_CASE) to "$1$ADDRESS",
        // Auch ohne Doppelpunkt: user anna, Passwort geheim
        Regex("""((?<![\p{L}\p{N}_-])(?:user(?:name)?|benutzer(?:name)?|login|password|passwort|kennwort|pwd)\s+)(?!["']?‹)(?:"[^"]*"?|'[^']*'?|\S+)""", RegexOption.IGNORE_CASE) to "$1$SECRET",
        // Name im Heimnetz mit Anschluss: panel:8080
        Regex("""(?<!\S)[^\s:]*\p{L}[^\s:]*:\d{4,5}(?!\d)\S*""") to ADDRESS,
        // Was in Anführungszeichen steht, sind Daten: For input string: "…"
        Regex(""""[^"]*"""") to "‹Text›",
        // IP-Adressen samt allem, was daran klebt: name/1.2.3.4:80
        Regex("""(?<!\S)\S*(?<!\d)\d{1,3}(?:\.\d{1,3}){3}(?!\d)\S*""") to ADDRESS,
        Regex("""(?<!\S)\S*(?<![\p{L}\p{N}:])(?:[0-9a-f]{0,4}:){2,7}[0-9a-f]{0,4}(?![\p{L}\p{N}])\S*""", RegexOption.IGNORE_CASE) to ADDRESS,
        // Pfade wie /live/name/passwort/12.ts, auch ohne Anfang. Nur die eigenen Dateien bleiben lesbar.
        Regex("""(?<!\S)["'(]?(?!/data/(?:user/\d+|data)/app\.meinplayer[\w.]*/[\w.-]+/[\w.-]+["'):;,]*(?:\s|$))[^\s/]*/[^\s/]*/\S*""") to ADDRESS,
        Regex("""(?<!\S)(?!HTTP/)[^\s/]+/\d+(?:\.\w+)?\b\S*""") to ADDRESS,
        // Lange Zeichenketten: verschlüsselte Adressen und Schlüssel
        Regex("""(?<![\w+/=-])(?=[\w+/=-]*\d)(?=[\w+/=-]*[A-Za-z])[\w+/=-]{24,}""") to SECRET,
    )

    // Ohne wiederholte Gruppen: Java arbeitet solche verschachtelt ab und liefe bei langen Texten selbst über.
    private val name = Regex("""[\p{L}\p{N}_$-][\p{L}\p{N}_$.-]*\.[\p{L}\p{N}_$-]{2,}\.?(?:[:/?]\S*)?""")
    private val code = Regex("""(?:java|javax|kotlin|kotlinx|android|androidx|com\.google\.android|com\.android|okhttp3|okio|coil3|org\.json|app\.meinplayer|libcore|dalvik|sun)\.(?:[\w$.]*\.)?[A-Z][\w$]*""")
    private val ownFile = Regex("""[\w-]+\.(?:json|bin|tmp|txt|kt|java|defekt)|lib[\w-]+\.so|\d+\.\d+""")
    private val ownPath = Regex("""/data/\S+""")

    /** @param known Benutzernamen, Passwörter und Server, soweit sie gerade bekannt sind */
    fun clean(text: String, known: Collection<String> = emptyList()): String {
        var s = hide(text, known)
        for ((what, instead) in rules) s = what.replace(s, instead)
        val own = ownPath.findAll(s).map { it.range }.toList()
        // Rechnernamen sehen aus wie Klassennamen. Nur was sicher eine Klasse oder eine eigene Datei ist, bleibt stehen.
        return name.replace(s) { m ->
            val word = m.value.trimEnd(':', '.')
            if (own.any { m.range.first in it } || code.matches(word) || ownFile.matches(word)) m.value else ADDRESS
        }
    }

    /** Nur das ausdrücklich Bekannte, in jeder Schreibweise. */
    fun hide(text: String, known: Collection<String>): String {
        val forms = known.flatMap { k ->
            val host = k.substringAfter("://").substringBefore('/').substringBefore(':')
            listOf(k, host).flatMap { listOf(it, URLEncoder.encode(it, "UTF-8"), URLEncoder.encode(it, "UTF-8").replace("+", "%20")) }
        }.filter { it.length >= 3 }.distinct().sortedByDescending { it.length }
        return forms.fold(text) { t, k -> t.replace(k, SECRET, ignoreCase = true) }
    }
}
