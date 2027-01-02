package app.meinplayer

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Kein Verlauf auf dem Bildschirm braucht mehr als drei Farben, denn sonst malt Skia mit einem Index, an dem der Emulator abstürzen kann. Mehr Farben malt Fade in Paint.kt, das Licht auf der Kante ist eine Summe. */
class GradientTest {
    /** Wo es anders sein darf, und warum. Beim PC spielt der Emulator keine Rolle, seine Ordner werden nicht gelesen. */
    private val allowed = mapOf(
        "Paint.kt: *stops.map" to "die Kante: immer zwei Verläufe mit je drei Farben, auf Android 8 einer mit vier; siehe ADDS_LIGHT",
        "Paint.kt: at(p.start)" to "Fade selbst: Jedes Stück hat höchstens drei Farben, das prüft GlassTest",
        "Drop.kt: DropLight" to "drei Farben, die Liste steht in derselben Datei",
        "PlaceArt.kt: 0f, top, 0f, 0f, cols" to "gemalt wird in ein Bild und nicht auf den Bildschirm",
        "Ui.kt: if (play.taking) listOf(" to "Klotzhafen: zwei Farben oder zwei andere",
        "RoomArt.kt: x, 0f, x + q" to "gemalt wird in ein Bild und nicht auf den Bildschirm",
        "Paint.kt: l, 0f, rr, 0f" to "Klotzhafen: gemalt wird in ein Bild und nicht auf den Bildschirm",
    )

    @Test fun noGradientNeedsAnIndex() {
        val root = File("..").canonicalFile; val used = mutableSetOf<String>(); var seen = 0; val bad = mutableListOf<String>()
        val files = listOf("app/src", "gemeinsam", "auto/src", "klotzhafen", "spiele").flatMap { root.resolve(it).walk().onEnter { d -> d.name != "build" && !d.name.startsWith("test") }.filter { f -> f.extension == "kt" } }
        for (file in files) for (args in gradients(file.readText())) {
            seen++; val colors = colors(args); if (colors != null && colors <= 3) continue
            val why = allowed.keys.firstOrNull { it.substringBefore(": ") == file.name && args.trim().startsWith(it.substringAfter(": ")) }
            if (why != null) used += why else bad += "${file.relativeTo(root)}: ${colors ?: "unbekannt viele"} Farben in (${args.trim().take(160)})"
        }
        assertTrue("Nur $seen Verläufe gefunden", seen > 60)
        assertTrue("Diese Verläufe brauchen einen Index, Fade in Paint.kt malt sie ohne:\n" + bad.joinToString("\n"), bad.isEmpty())
        assertEquals("Ausnahmen, die es nicht mehr braucht", emptySet<String>(), allowed.keys - used)
    }

    /** Die Suche findet, was sie finden soll. */
    @Test fun countsLikeSkia() {
        for ((code, n) in listOf(
            "Brush.verticalGradient(listOf(a, b.copy(alpha = f(1, 2))), 0f, h)" to 2, "verticalGradient(0f to a, 1f to b)" to 2, "verticalGradient(0f to a, .5f to b, 1f to c, endY = x)" to 3, "verticalGradient(0f to a, 0.6f to b)" to 3,
            "verticalGradient(0.35f to a, 0.7f to b, 1f to c)" to 4, "horizontalGradient(.2f to a, .5f to b, .8f to c)" to 5, "linearGradient(0f to a, .3f to b, .7f to c, 1f to d)" to 4, "verticalGradient(0f to a, at to b, 1f to c)" to 3, "verticalGradient(at to a, 1f to c)" to 3,
            "LinearGradient(0f, 0f, 0f, h, intArrayOf(a, mix(b, c, .5f), d, e), null, CLAMP)" to 4, "RadialGradient(x, y, r, a, b, CLAMP)" to 2, "RadialGradient(x, y, r, intArrayOf(a, b, c), floatArrayOf(0f, .5f, .8f), CLAMP)" to 4,
            "RadialGradient(x, y, r, intArrayOf(a, b, c), places, CLAMP)" to null, "LinearGradientShader(a, b, listOf(c, d, e), listOf(.1f, .5f, .9f))" to 5, "LinearGradientShader(a, b, listOf(c, d, e), listOf(0f, .5f, 1f))" to 3,
            "sweepGradient(colors)" to null, "LinearGradient(0f, 0f, 0f, h, colors, null, CLAMP)" to null, "verticalGradient(*stops)" to null, "LinearGradientShader(a, b, colors, stops)" to null,
        )) assertEquals(code, n, colors(gradients(code).single()))
        assertEquals(emptyList<String>(), gradients("import android.graphics.LinearGradient\n// linearGradient(0f to a)"))
    }

    /** Was in den Klammern jedes Verlaufs steht. */
    private fun gradients(text: String): List<String> = Regex("""\w*Gradient(Shader)?\(""", RegexOption.IGNORE_CASE).findAll(text).filter { m -> "//" !in text.substring(text.lastIndexOf('\n', m.range.first) + 1, m.range.first) }.map { m ->
        var depth = 1; var i = m.range.last + 1; while (depth > 0) { when (text[i++]) { '(' -> depth++; ')' -> depth-- } }; text.substring(m.range.last + 1, i - 1)
    }.toList()

    /** Mit wie vielen Farben Skia rechnet: Fehlt der Anfang bei 0 oder das Ende bei 1, kommt je eine dazu. Null, wenn es hier nicht zu sehen ist. */
    private fun colors(args: String): Int? {
        val parts = split(args); if (parts.any { it.startsWith("*") }) return null
        fun padded(stops: List<String>) = stops.size + (if (stops.first().toFloatOrNull() == 0f) 0 else 1) + (if (stops.last().toFloatOrNull() == 1f) 0 else 1)
        val stops = parts.filter { split(it, " to ").size == 2 }.map { split(it, " to ")[0] }; if (stops.isNotEmpty()) return padded(stops)
        fun inside(name: String) = parts.firstOrNull { it.startsWith("$name(") && it.endsWith(")") }?.let { split(it.substring(name.length + 1, it.length - 1)) }
        val list = inside("listOf") ?: inside("intArrayOf")
        if (list != null) return if (list.any { it.startsWith("*") }) null else if (split(list[0], " to ").size == 2) padded(list.map { split(it, " to ")[0] }) else {
            // Wo die Farben stehen: als zweite Liste, oder bei android.graphics als Feld und nur mit null gleichmässig verteilt. Aus einer Variablen ist es nicht zu sehen.
            val at = inside("floatArrayOf") ?: parts.filter { it.startsWith("listOf(") }.getOrNull(1)?.let { split(it.removePrefix("listOf(").dropLast(1)) }
            if (at != null) padded(at) else if (inside("intArrayOf") != null && "null" !in parts) null else list.size
        }
        // android.graphics mit zwei einzelnen Farben: vier oder drei Masse, zwei Farben, die Art der Fortsetzung.
        return if (parts.size in 6..7 && parts.last().endsWith("CLAMP") && parts.none { it == "null" || it.startsWith("floatArrayOf(") }) 2 else null
    }
    private fun split(text: String, by: String = ","): List<String> {
        val out = mutableListOf<String>(); var depth = 0; var from = 0; var i = 0
        while (i < text.length) { when (text[i]) { '(', '{', '[' -> depth++; ')', '}', ']' -> depth-- }; if (depth == 0 && text.startsWith(by, i)) { out += text.substring(from, i).trim(); from = i + by.length; i = from } else i++ }
        return (out + text.substring(from).trim()).filter { it.isNotEmpty() }
    }
}
