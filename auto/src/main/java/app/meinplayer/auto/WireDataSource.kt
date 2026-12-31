package app.meinplayer.auto

import android.net.Uri
import android.os.RemoteException
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.BaseDataSource
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import app.meinplayer.draht.CutException
import app.meinplayer.draht.Draht
import app.meinplayer.draht.Host
import app.meinplayer.draht.Why
import app.meinplayer.draht.stream
import java.io.IOException
import java.io.InterruptedIOException
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

/** Liest, was die Haupt-App durch die Leitung schickt. Öffnet nur Adressen der Form [Draht.address], auch wenn in einer Playlist etwas anderes steht. */
@OptIn(UnstableApi::class)
class WireDataSource(private val host: Host) : BaseDataSource(true) {
    private var uri: Uri? = null
    private var line: Line? = null
    private var started = false

    override fun open(spec: DataSpec): Long {
        val (ticket, part) = Draht.partOf(spec.uri.toString()) ?: throw CutException(Why.FORMAT)
        transferInitializing(spec)
        uri = spec.uri
        val length = Line(host, ticket, part, spec.position, spec.length).also { line = it }.length()
        started = true; transferStarted(spec)
        return if (length >= 0) length else spec.length
    }
    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (length == 0) return 0
        return line!!.read(buffer, offset, length).also { if (it > 0) bytesTransferred(it) }
    }
    override fun getUri() = uri
    override fun close() { line?.close(); line = null; uri = null; if (started) { started = false; transferEnded() } }

    class Factory(private val host: Host) : DataSource.Factory { override fun createDataSource() = WireDataSource(host) }

    /**
     * Öffnet und liest auf einem eigenen Faden: Weder der Aufruf hinüber noch eine stumme Leitung lassen sich unterbrechen, und sonst hinge daran jeder Sprung.
     * Der Faden schliesst seine Leitung selbst. Hängt er noch, endet er, sobald die Haupt-App ihr Ende schliesst; das tut sie beim nächsten [Host.open] und bei [Host.stop].
     */
    private class Line(host: Host, ticket: String, part: Int, position: Long, length: Long) {
        private val queue = ArrayBlockingQueue<Any>(8)
        @Volatile private var closed = false
        private var chunk = NOTHING
        private var used = 0

        init {
            thread(isDaemon = true, name = "Draht") {
                try {
                    if (closed) return@thread
                    val source = host.open(ticket, part, position, length)
                    source.why?.let { source.data?.close(); throw CutException(it) }
                    if (source.data == null) throw CutException(Why.OTHER)
                    source.stream().use { from ->
                        put(source.length)
                        while (!closed) { val b = ByteArray(CHUNK); val n = from.read(b); if (n < 0) break; put(if (n == b.size) b else b.copyOf(n)) }
                    }
                    put(NOTHING)
                } catch (e: IOException) { put(e) } catch (_: RemoteException) { put(CutException(Why.OTHER)) } catch (_: SecurityException) { put(CutException(Why.OTHER)) }
            }
        }
        private fun put(what: Any) { while (!closed && !queue.offer(what, 200, TimeUnit.MILLISECONDS)) Unit }
        private fun take(): Any = try { queue.take() } catch (_: InterruptedException) { throw InterruptedIOException() }

        fun length(): Long = when (val first = take()) { is Long -> first; else -> throw first as IOException }
        fun read(to: ByteArray, offset: Int, length: Int): Int {
            while (used == chunk.size) {
                val next = take()
                if (next !is ByteArray) { queue.offer(next); throw next as IOException }
                if (next === NOTHING) { queue.offer(next); return C.RESULT_END_OF_INPUT }
                chunk = next; used = 0
            }
            val n = minOf(length, chunk.size - used)
            chunk.copyInto(to, offset, used, used + n); used += n
            return n
        }
        fun close() { closed = true; queue.clear() }
    }

    private companion object { const val CHUNK = 32 * 1024; val NOTHING = ByteArray(0) }
}
