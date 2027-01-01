package app.meinplayer.spiel

import android.content.Context
import android.util.AtomicFile
import androidx.core.content.edit
import java.io.File
import java.io.IOException
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import java.util.concurrent.atomic.AtomicReference

/** Kleine Schalter wie „Ton an“. */
interface Flags { fun flag(name: String, start: Boolean): Boolean; fun flag(name: String, start: Boolean, now: Boolean) }

/** Legt den Spielstand ab, von dort gleicht die App ihn ab. Geschrieben wird nach jeder Handlung, abseits vom Zeichnen, damit kein Bild stockt. */
open class Cupboard<T : Any>(context: Context, name: String, prefs: String, private val read: (String) -> T?, private val write: (T) -> String) : Flags {
    val file = File(context.filesDir, name).also { it.parentFile?.mkdirs() }
    private val atomic = AtomicFile(file)
    private val prefs = context.getSharedPreferences(prefs, Context.MODE_PRIVATE)
    private val worker = Executors.newSingleThreadExecutor()
    /** Was noch nicht auf dem Gerät liegt, auch weil das Schreiben eben misslang. */
    private val latest = AtomicReference<T?>()
    private val aside = File(file.path + ".kaputt")
    /** Die Datei ist da, liess sich aber nicht lesen. Fehlt sie bloss, war einfach noch niemand hier. */
    @Volatile var unreadable = false; private set

    open fun load(): T? {
        unreadable = false
        val text = text() ?: return null
        // Eine unlesbare Datei wird beiseitegelegt und nicht überschrieben: Vielleicht lässt sie sich noch retten.
        return read(text) ?: null.also { unreadable = true; try { file.copyTo(aside, overwrite = true) } catch (_: IOException) { } }
    }
    private fun text(): String? {
        // Oft klemmt der Speicher nur einen Augenblick. Beim Öffnen meldet Android auch dann „nicht gefunden“, darum zählt, ob die Datei da ist.
        repeat(3) { try { return atomic.readFully().decodeToString() } catch (_: IOException) { if (!file.exists()) return null; Thread.sleep(20) } }
        unreadable = true; return null
    }

    open fun save(state: T) {
        latest.set(state)
        // Bei schnellem Tippen zählt nur der neueste Stand, sonst staut sich auf langsamem Speicher die Arbeit.
        worker.execute(::store)
    }
    private fun store() {
        val newest = latest.getAndSet(null) ?: return
        try {
            // Was sich nicht einmal lesen liess, liegt noch unter seinem Namen. Verschieben geht auch dann.
            if (unreadable) { file.renameTo(aside); unreadable = false }
            val out = atomic.startWrite()
            try { out.write(write(newest).toByteArray()); atomic.finishWrite(out) } catch (e: IOException) { atomic.failWrite(out); throw e }
        } catch (_: IOException) { latest.compareAndSet(null, newest) } // Der Speicher ist voll: Der Stand bleibt gemerkt, der nächste Zug oder flush() versucht es wieder.
    }

    /** Beim Verlassen kurz warten, bis der letzte Stand wirklich auf dem Gerät liegt. */
    fun flush() { try { worker.submit(::store).get(2, TimeUnit.SECONDS) } catch (_: TimeoutException) { } }
    fun close() = worker.shutdown()

    override fun flag(name: String, start: Boolean) = prefs.getBoolean(name, start)
    override fun flag(name: String, start: Boolean, now: Boolean) = prefs.edit { putBoolean(name, now) }
}
