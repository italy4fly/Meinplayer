package app.meinplayer.draht

import android.os.Parcel
import android.os.ParcelFileDescriptor
import org.robolectric.RuntimeEnvironment
import java.io.IOException
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference

/**
 * Ersatz für [ParcelFileDescriptor.createReliablePipe] unter Robolectric: Dort ist eine Leitung nur eine Datei, die sofort „zu Ende“ ist, und der Grund eines Abrisses geht verloren.
 * Diese hier wartet wie eine echte. Zwei Unterschiede bleiben: Schliesst der Leser, merkt es der Schreiber nicht, und nach dem Weg durch ein Paket ist der Grund weg (dann gilt [Why.OTHER]).
 * Nur unter Linux.
 */
object TestPipe {
    private val count = AtomicInteger()

    /** @return zuerst das Ende zum Lesen, dann das zum Schreiben, wie bei Android */
    fun create(): Array<ParcelFileDescriptor> {
        val f = RuntimeEnvironment.getTempDirectory().createIfNotExists("leitung").resolve("l${count.incrementAndGet()}").toFile()
        check(ProcessBuilder("mkfifo", f.path).start().waitFor() == 0) { "mkfifo geht hier nicht" }
        val why = AtomicReference<String>()
        // Zuerst zum Schreiben: Das Lesen wartet beim Öffnen, bis jemand schreibt.
        val write = ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_WRITE); val read = ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY); f.delete()
        return arrayOf(ReadEnd(read, why), WriteEnd(write, why))
    }

    private class ReadEnd(private val inner: ParcelFileDescriptor, private val why: AtomicReference<String>) : ParcelFileDescriptor(inner) {
        override fun canDetectErrors() = true
        override fun checkError() { why.get()?.let { throw IOException(it) } }
        override fun writeToParcel(out: Parcel, flags: Int) = inner.writeToParcel(out, flags)
    }
    private class WriteEnd(inner: ParcelFileDescriptor, private val why: AtomicReference<String>) : ParcelFileDescriptor(inner) {
        override fun closeWithError(msg: String) { why.set(msg); close() }
    }
}
