package app.meinplayer.data

import app.meinplayer.Log
import app.meinplayer.core.Credentials
import app.meinplayer.onWindows
import com.sun.jna.platform.win32.Crypt32Util
import kotlinx.serialization.json.Json
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.nio.file.attribute.PosixFilePermissions

/** Speichert die Zugangsdaten so, wie Windows es für Passwörter vorsieht: Nur dieses Benutzerkonto auf diesem PC kann sie wieder lesen. */
class Vault(dir: File) {
    private val file = File(dir, "zugang.bin")

    fun load(): Credentials? {
        if (!file.exists()) return null
        return try {
            Json.decodeFromString<Credentials>(String(open(file.readBytes())))
        } catch (e: Exception) {
            // Etwa ein kopierter Ordner von einem anderen PC. Man meldet sich neu an; das überschreibt den alten Eintrag.
            Log.error("Zugangsdaten nicht lesbar", e)
            null
        }
    }

    fun save(credentials: Credentials) {
        val part = File(file.path + ".neu")
        part.delete()
        if (!onWindows) Files.createFile(part.toPath(), PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rw-------")))
        part.writeBytes(seal(Json.encodeToString(credentials).toByteArray()))
        Files.move(part.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING)
    }

    fun clear() { file.delete() }

    // Außerhalb von Windows läuft die App nur zum Entwickeln, mit erfundenen Zugangsdaten.
    private fun seal(plain: ByteArray) = if (onWindows) Crypt32Util.cryptProtectData(plain) else plain
    private fun open(sealed: ByteArray) = if (onWindows) Crypt32Util.cryptUnprotectData(sealed) else sealed
}
