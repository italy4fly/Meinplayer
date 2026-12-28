package app.meinplayer.core

import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/**
 * Setzt die fertige Datei an die Stelle der alten. File.renameTo ersetzt unter Windows nichts und meldet das nur leise.
 * Dort hält auch gern ein Virenscanner die Datei einen Augenblick fest, darum mehrere Versuche.
 */
fun File.replace(old: File) {
    repeat(6) { n ->
        try { Files.move(toPath(), old.toPath(), StandardCopyOption.REPLACE_EXISTING); return } catch (e: IOException) { if (n == 5) throw e }
        Thread.sleep(30L * (n + 1))
    }
}
