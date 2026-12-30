package app.meinplayer.heldenkino

import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.util.concurrent.PriorityBlockingQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit

/** Malt Bilder im Hintergrund, eines nach dem anderen. Bis eines fertig ist, bleibt sein Platz einen Augenblick leer; dafür stockt auf schwachen Geräten nie das ganze Spiel. */
class Baker {
    private val done = mutableStateMapOf<Any, Any>()
    private val order = LinkedHashSet<Any>(); private val waiting = HashSet<Any>()
    private val hand by lazy { ThreadPoolExecutor(1, 1, 0, TimeUnit.SECONDS, PriorityBlockingQueue<Runnable>()) }
    private var count = 0
    /** Zuerst kommt, worauf das Kind wartet: der Held auf dem Podest und die Bühne. Die Kacheln daneben haben Zeit, auch wenn sich viele angestaut haben. */
    private class Job(private val first: Boolean, private val number: Int, private val work: () -> Unit) : Runnable, Comparable<Job> {
        override fun run() = work()
        override fun compareTo(other: Job) = compareValuesBy(this, other, { !it.first }, { it.number })
    }
    private val main = Handler(Looper.getMainLooper())
    @Volatile private var closed = false

    /** Im Hintergrund rechnen, danach auf dem Hauptfaden weitermachen. */
    fun <T> bake(paint: () -> T, first: Boolean = true, then: (T) -> Unit) { if (direct) return then(paint()); if (!closed) hand.execute(Job(first, count++) { if (!closed) { val r = paint(); main.post { if (!closed) then(r) } } }) }

    /** Das Bild zu [key], oder null, solange es noch gemalt wird. */
    @Suppress("UNCHECKED_CAST")
    fun <T : Any> get(key: Any, paint: () -> T): T? {
        done[key]?.let { return it as T }
        if (!waiting.add(key)) return null
        // Im Test ist das Bild sofort da, sonst sähe man auf den Probebildern leere Kacheln.
        if (direct) return paint().also { put(key, it) }
        bake(paint, false) { put(key, it) }; return null
    }
    private fun put(key: Any, value: Any) { waiting -= key; done[key] = value; order += key; while (order.size > KEEP) { val old = order.first(); order -= old; done -= old } }
    fun close() { closed = true; hand.shutdownNow() }

    companion object { var direct = false; private const val KEEP = 90 }
}

/** Die lebende Vorschau. Zwei Truppen wechseln sich ab: Während die eine spielt, zieht sich die andere hinter der Kulisse um. */
class Preview(private val u: Float, private val baker: Baker) {
    private val sides = Array(2) { Stage(Troupe(u)) }
    private var front = 0; private var busy = false
    private var wanted: Pair<Film, Panel>? = null
    /** Was gerade fertig dasteht. */
    var shown by mutableStateOf<Pair<Film, Panel>?>(null); private set
    val stage get() = sides[front]

    fun want(film: Film, p: Panel) { wanted = film to p; next() }
    private fun next() {
        val w = wanted ?: return; if (busy || w == shown) return
        busy = true; val back = 1 - front
        baker.bake({ if (w.second.deed == null) sides[back].backdrop(w.second) else sides[back].warm(w.first, w.second, PREVIEW_ACT) }) { front = back; busy = false; shown = w; next() }
    }
}
