package app.meinplayer.spiel

import android.content.Context
import android.util.AtomicFile
import androidx.core.content.edit
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import java.util.concurrent.atomic.AtomicReference

/** Kleine Schalter wie „Ton an“. */
interface Flags { fun flag(name: String, start: Boolean): Boolean; fun flag(name: String, start: Boolean, now: Boolean) }

/** Der Spielstand liegt nur auf diesem Gerät. Geschrieben wird nach jeder Handlung, abseits vom Zeichnen, damit kein Bild stockt. */
open class Cupboard<T : Any>(context: Context, name: String, prefs: String, private val read: (String) -> T?, private val write: (T) -> String) : Flags {
    val file = File(context.filesDir, name).also { it.parentFile?.mkdirs() }
    private val atomic = AtomicFile(file)
    private val prefs = context.getSharedPreferences(prefs, Context.MODE_PRIVATE)
    private val worker = Executors.newSingleThreadExecutor()
    private val latest = AtomicReference<T?>()

    open fun load(): T? {
        val text = try { atomic.readFully().decodeToString() } catch (_: java.io.IOException) { return null }
        // Eine unlesbare Datei wird beiseitegelegt und nicht überschrieben: Vielleicht lässt sie sich noch retten.
        return read(text) ?: null.also { try { file.copyTo(File(file.path + ".kaputt"), overwrite = true) } catch (_: java.io.IOException) { } }
    }

    open fun save(state: T) {
        latest.set(state)
        // Bei schnellem Tippen zählt nur der neueste Stand, sonst staut sich auf langsamem Speicher die Arbeit.
        worker.execute {
            val newest = latest.getAndSet(null) ?: return@execute
            val out = try { atomic.startWrite() } catch (_: java.io.IOException) { return@execute }
            try { out.write(write(newest).toByteArray()); atomic.finishWrite(out) } catch (_: java.io.IOException) { atomic.failWrite(out) }
        }
    }

    /** Beim Verlassen kurz warten, bis der letzte Stand wirklich auf dem Gerät liegt. */
    fun flush() { try { worker.submit {}.get(2, TimeUnit.SECONDS) } catch (_: TimeoutException) { } }
    fun close() = worker.shutdown()

    override fun flag(name: String, start: Boolean) = prefs.getBoolean(name, start)
    override fun flag(name: String, start: Boolean, now: Boolean) = prefs.edit { putBoolean(name, now) }
}
