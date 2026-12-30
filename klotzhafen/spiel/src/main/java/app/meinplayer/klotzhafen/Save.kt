package app.meinplayer.klotzhafen

import android.content.Context
import android.util.AtomicFile
import androidx.core.content.edit
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import java.util.concurrent.atomic.AtomicReference

const val UNDO = 30
private const val HEAD = "klotzhafen 1"

/** Jede Zeile ist ein Stand, der letzte ist die Stadt von jetzt; die davor sind für den Rückgängig-Pfeil. */
fun write(states: List<Town>) = buildString {
    append(HEAD)
    for (t in states) { append('\n'); t.pieces.joinTo(this, ";") { "${it.id},${it.kind.key},${it.color},${it.x}" } }
}

/** Liest, was lesbar ist. Eine fremde oder leere Datei ergibt null. */
fun read(text: String): List<Town>? {
    val lines = text.split('\n')
    if (lines[0].trim() != HEAD || lines.size < 2) return null
    return lines.drop(1).takeLast(UNDO + 1).map { line ->
        Town.of(line.split(';').mapNotNull { part ->
            val f = part.trim().split(',')
            val kind = Kind.entries.firstOrNull { it.key.toString() == f.getOrNull(1) } ?: return@mapNotNull null
            Piece(f[0].toIntOrNull() ?: return@mapNotNull null, kind, f.getOrNull(2)?.toIntOrNull() ?: return@mapNotNull null, f.getOrNull(3)?.toIntOrNull() ?: return@mapNotNull null)
        })
    }
}

interface Shelf { fun load(): List<Town>?; fun save(states: List<Town>); fun flag(name: String, start: Boolean): Boolean; fun flag(name: String, start: Boolean, now: Boolean) }

/** Die Stadt liegt nur auf diesem Gerät. Geschrieben wird nach jeder Handlung, abseits vom Zeichnen, damit kein Bild stockt. */
class Store(context: Context, town: String = "stadt.txt", prefs: String = "klotzhafen") : Shelf {
    val file = File(context.filesDir, town).also { it.parentFile?.mkdirs() }
    private val atomic = AtomicFile(file)
    private val prefs = context.getSharedPreferences(prefs, Context.MODE_PRIVATE)
    private val worker = Executors.newSingleThreadExecutor()

    private val latest = AtomicReference<List<Town>?>()

    override fun load(): List<Town>? {
        val text = try { atomic.readFully().decodeToString() } catch (_: java.io.IOException) { return null }
        // Eine unlesbare Datei wird beiseitegelegt und nicht überschrieben: Vielleicht lässt sie sich noch retten.
        return read(text) ?: null.also { try { file.copyTo(File(file.path + ".kaputt"), overwrite = true) } catch (_: java.io.IOException) { } }
    }

    override fun save(states: List<Town>) {
        latest.set(states)
        // Bei schnellem Tippen zählt nur der neueste Stand, sonst staut sich auf langsamem Speicher die Arbeit.
        worker.execute {
            val states = latest.getAndSet(null) ?: return@execute
            val out = try { atomic.startWrite() } catch (_: java.io.IOException) { return@execute }
            try { out.write(write(states).toByteArray()); atomic.finishWrite(out) } catch (_: java.io.IOException) { atomic.failWrite(out) }
        }
    }

    /** Beim Verlassen kurz warten, bis der letzte Stand wirklich auf dem Gerät liegt. */
    fun flush() { try { worker.submit {}.get(2, TimeUnit.SECONDS) } catch (_: TimeoutException) { } }
    fun close() = worker.shutdown()

    override fun flag(name: String, start: Boolean) = prefs.getBoolean(name, start)
    override fun flag(name: String, start: Boolean, now: Boolean) = prefs.edit { putBoolean(name, now) }
}
