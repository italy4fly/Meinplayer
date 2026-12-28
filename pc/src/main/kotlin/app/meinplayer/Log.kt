package app.meinplayer

import java.io.File
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

/**
 * Ein kleines Protokoll für den Fall, dass etwas nicht läuft. Adressen stehen nie darin, denn sie enthalten die Zugangsdaten.
 * Von Fehlern wird darum nur die Art festgehalten, nicht der Text.
 */
object Log {
    private var file: File? = null
    private val time = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss.SSS")

    fun open(dir: File) {
        val f = File(dir, "protokoll.txt")
        if (f.length() > 500_000) runCatching { File(dir, "protokoll-alt.txt").let { old -> old.delete(); f.renameTo(old) } }
        file = f
        Thread.setDefaultUncaughtExceptionHandler { thread, e -> error("Fehler in ${thread.name}", e) }
    }

    @Synchronized
    fun write(text: String) { runCatching { file?.appendText("${time.format(LocalDateTime.now())} $text\n") } }

    fun error(where: String, e: Throwable) {
        val chain = generateSequence(e) { it.cause }.take(4)
        write("$where: " + chain.joinToString("\n  verursacht durch ") { c -> c.javaClass.name + c.stackTrace.take(14).joinToString("") { "\n    $it" } })
    }
}
