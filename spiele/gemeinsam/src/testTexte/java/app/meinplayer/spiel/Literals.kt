package app.meinplayer.spiel

import java.io.File

/** Der Ordner des ganzen Projekts; Tests starten je nach Modul an einem anderen Ort. */
val ROOT: File = generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "settings.gradle.kts").exists() }

/**
 * Alle ganzen Sätze, die fest im Quelltext dieser Dateien stehen. So kommt ein neuer Satz von selbst in die Liste, niemand muss ihn zweimal aufschreiben.
 * Was erst beim Spielen zusammengesetzt wird, zählt jedes Spiel selbst auf.
 */
fun literals(folder: String, vararg files: String): Set<String> {
    val out = LinkedHashSet<String>()
    for (f in files) {
        val s = File(ROOT, "$folder/$f.kt").readText(); var i = 0
        // Liest Programm bis [end]; Sätze stehen auch mitten in anderen Sätzen, als Auswahl in ${…}.
        fun code(end: Char?) { while (i < s.length) { val c = s[i]
            if (c == end) return
            when {
                s.startsWith("//", i) -> i = s.indexOf('\n', i).let { if (it < 0) s.length else it }
                s.startsWith("/*", i) -> i = s.indexOf("*/", i) + 2
                s.startsWith("\"\"\"", i) -> i = s.indexOf("\"\"\"", i + 3) + 3
                c == '\'' -> i += if (s[i + 1] == '\\') 4 else 3
                c == '{' -> { i++; code('}'); i++ }
                c == '"' -> { i++; val b = StringBuilder(); var whole = true
                    while (s[i] != '"') when { s[i] == '\\' -> { b.append(s[i + 1]); i += 2 }; s.startsWith("\${", i) -> { whole = false; i += 2; code('}'); i++ }; s[i] == '$' -> { whole = false; i++ }; else -> b.append(s[i++]) }
                    i++; val t = b.trim().toString(); if (whole && t.length > 3 && t.last() in ".!?" && t[0].isUpperCase()) out += t }
                else -> i++
            }
        } }
        code(null)
    }
    return out
}

/** Was gesagt wurde, aber in keinem aufgezählten Text steht: Dafür gäbe es keine Aufnahme. */
fun unknown(said: Collection<String>, texts: Set<String>): Set<String> { val known = texts.flatMapTo(HashSet(), ::units); return said.toSet().flatMapTo(LinkedHashSet(), ::units) - known }
