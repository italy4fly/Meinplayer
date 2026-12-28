package app.meinplayer.data

import app.meinplayer.core.replace
import app.meinplayer.Log
import app.meinplayer.core.Credentials
import app.meinplayer.onWindows
import com.sun.jna.platform.win32.Crypt32Util
import kotlinx.serialization.json.Json
import java.io.File
import java.nio.file.Files
import java.nio.file.attribute.PosixFilePermissions

/** Speichert die Zugangsdaten so, wie Windows es für Passwörter vorsieht: Nur dieses Benutzerkonto auf diesem PC kann sie wieder lesen. */
class Vault(dir: File) {
    private val file = File(dir, "zugaenge.bin")
    private val oldFile = File(dir, "zugang.bin")

    /** Der einzige Zugang aus Versionen bis 3.1. */
    fun old(): Credentials? = open(oldFile)?.let { runCatching { Json.decodeFromString<Credentials>(it) }.getOrNull() }
    fun forgetOld() { oldFile.delete() }

    fun read(): String? = open(file)
    /** Liegt etwas da, ob lesbar oder nicht? */
    fun stored() = file.exists() || oldFile.exists()
    fun forget() { file.delete(); oldFile.delete() }

    private fun open(from: File): String? {
        if (!from.exists()) return null
        return try {
            String(open(from.readBytes()))
        } catch (e: Exception) {
            // Etwa ein kopierter Ordner von einem anderen PC. Man meldet sich neu an; das überschreibt den alten Eintrag.
            Log.error("Zugangsdaten nicht lesbar", e)
            null
        }
    }

    fun write(text: String) {
        val part = File(file.path + ".neu")
        part.delete()
        if (!onWindows) Files.createFile(part.toPath(), PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rw-------")))
        part.writeBytes(seal(text.toByteArray()))
        part.replace(file)
    }

    // Außerhalb von Windows läuft die App nur zum Entwickeln, mit erfundenen Zugangsdaten.
    private fun seal(plain: ByteArray) = if (onWindows) Crypt32Util.cryptProtectData(plain) else plain
    private fun open(sealed: ByteArray) = if (onWindows) Crypt32Util.cryptUnprotectData(sealed) else sealed
}
