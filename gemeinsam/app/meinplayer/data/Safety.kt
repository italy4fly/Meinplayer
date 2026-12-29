package app.meinplayer.data

import app.meinplayer.core.replace
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.io.File
import java.io.IOException

/**
 * Erst vollständig daneben schreiben und auf den Speicher zwingen, dann tauschen: Geht mittendrin der Strom weg, bleibt die alte Datei heil.
 * @param ready läuft, wenn die neue Fassung sicher daneben liegt; vorher darf niemand etwas Altes wegräumen
 */
@Throws(IOException::class)
internal fun File.writeSafely(bytes: ByteArray, ready: () -> Unit = { }) {
    val tmp = File("$path.tmp")
    tmp.outputStream().use { it.write(bytes); it.fd.sync() }
    ready()
    tmp.replace(this)
}

/** Ein Lesefehler kann vorübergehen, etwa gleich nach dem Einschalten. Erst nach dem zweiten Versuch gilt die Datei als verloren. */
@Throws(IOException::class)
internal fun File.readPatiently(read: (File) -> String = { it.readText() }): String = try { read(this) } catch (e: IOException) {
    if (!exists()) throw e
    Thread.sleep(150)
    read(this)
}

/**
 * Für Arbeit in einer Schleife, die nie enden soll: Ein unerwarteter Fehler wird gemeldet wie jeder andere, aber die nächste Runde kommt trotzdem.
 * Ein Abbruch der Schleife selbst geht durch; einer, der nur etwas darin betraf, nicht.
 */
internal suspend fun guarded(work: suspend () -> Unit) {
    try { work() } catch (_: CancellationException) { currentCoroutineContext().ensureActive() } catch (e: Exception) {
        val context = currentCoroutineContext()
        context[CoroutineExceptionHandler]?.handleException(context, e) ?: Thread.currentThread().let { it.uncaughtExceptionHandler?.uncaughtException(it, e) }
    }
}
