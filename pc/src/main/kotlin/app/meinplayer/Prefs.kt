package app.meinplayer

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/** Was zu diesem PC gehört und zu keinem Profil: Fenster und Lautstärke. */
class Prefs(dir: File) {
    @Serializable
    data class Values(val width: Int = 1280, val height: Int = 800, val x: Int? = null, val y: Int? = null, val maximized: Boolean = false, val volume: Int = 100, val muted: Boolean = false)

    private val file = File(dir, "fenster.json")
    private val json = Json { ignoreUnknownKeys = true; coerceInputValues = true }

    var values: Values = runCatching { json.decodeFromString<Values>(file.readText()) }.getOrDefault(Values())
        private set

    @Synchronized
    fun update(change: (Values) -> Values) {
        val next = change(values)
        if (next == values) return
        values = next
        runCatching {
            val part = File(file.path + ".neu").apply { writeText(json.encodeToString(next)) }
            Files.move(part.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING)
        }
    }
}
