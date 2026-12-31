package app.meinplayer.spiel

import android.content.Context
import android.content.res.AssetFileDescriptor
import android.media.AudioAttributes
import android.media.SoundPool
import android.os.Handler
import android.util.Log
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.RejectedExecutionException

private const val FOLDER = "stimme"
private const val INDEX = "index.txt"
/** So lange ist es zwischen zwei Sätzen zusätzlich still. Die Aufnahmen bringen selbst rund 200 ms Ruhe mit, zusammen ist es ein Atemzug. */
internal const val PAUSE = 60

/** Welche Sätze die Erzählerin aufgenommen hat und wie viele Millisekunden jeder dauert. */
class Takes(private val length: MutableMap<String, Int>) {
    /** Ob alle diese Aufnahmen da sind. */
    fun all(keys: Collection<String>) = length.keys.containsAll(keys)
    /** Die Stücke eines Textes, oder null, wenn auch nur eines fehlt: Mitten im Text wechselt nie die Stimme. */
    fun of(text: String): List<Take>? = units(text).map { u -> val k = key(u); Take(k, length[k] ?: return null) }.ifEmpty { null }
    /** Eine Aufnahme liess sich nicht öffnen: Das nächste Mal spricht hier das Gerät. */
    fun lost(key: String) { length -= key }
    val empty get() = length.isEmpty()

    companion object {
        /** Nur für Tests: Aufnahmen aus diesem Ordner statt aus der App. */
        var folder: File? = null
        private fun index(context: Context): InputStream = folder?.let { File(it, INDEX).inputStream() } ?: context.assets.open("$FOLDER/$INDEX")
        /** Ob es überhaupt Aufnahmen gibt. Das Verzeichnis zu öffnen geht schnell genug für den Hauptfaden, es zu lesen nicht. */
        fun exist(context: Context) = try { index(context).use { it.read() >= 0 } } catch (_: IOException) { false }
        fun load(context: Context) = try { index(context).bufferedReader().use { read(it.readLines()) } } catch (_: IOException) { Takes(HashMap()) }
        /** Je Zeile Schlüssel und Millisekunden; was nicht passt, gilt als nicht aufgenommen. */
        fun read(lines: List<String>) = Takes(lines.mapNotNull { l -> val f = l.trim().split(' '); val ms = f.getOrNull(1)?.toIntOrNull() ?: return@mapNotNull null; if (ms > 0) f[0] to ms else null }.toMap(ConcurrentHashMap()))
        internal fun fd(context: Context, key: String): AssetFileDescriptor = context.assets.openFd("$FOLDER/$key.ogg")
    }
}
class Take(val key: String, val ms: Int)
fun List<Take>.millis() = sumOf { it.ms } + (size - 1) * PAUSE

/** Was die Erzählerin von einem Abspieler braucht. */
internal interface Clips {
    /** Holt eine Aufnahme im Hintergrund. [ready] kommt immer später und immer auf dem Hauptfaden; null heisst, es ging nicht. */
    fun load(key: String, ready: (Int?) -> Unit)
    fun play(clip: Int)
    /** Still, und was noch unterwegs ist, wird nicht mehr gebraucht. */
    fun stop()
    fun drop(clip: Int)
    fun close()
}

/**
 * Spielt die Stücke eines Textes der Reihe nach ab. Während eines spricht, wird das nächste schon geholt, darum entsteht keine Lücke.
 * @param later führt etwas nach so vielen Millisekunden aus
 * @param done alles ist gesagt
 */
internal class Narrator(private val clips: Clips, private val later: (Long, () -> Unit) -> Unit, private val lost: (String) -> Unit = {}, private val done: () -> Unit) {
    private class Item(val take: Take) { var clip: Int? = null; var asked = false }
    private val queue = ArrayDeque<Item>()
    private var playing = false
    /** Was zu einem abgebrochenen Text gehört, kommt zu spät und gilt nicht mehr. */
    private var round = 0

    fun say(takes: List<Take>, after: Boolean) { if (!after) stop(); queue += takes.map(::Item); go() }

    private fun go() {
        for (i in 0..1) queue.getOrNull(i)?.let(::fetch)
        val now = queue.firstOrNull() ?: return; val clip = now.clip ?: return
        if (playing) return
        playing = true; clips.play(clip); val mine = round
        later(now.take.ms + PAUSE.toLong()) { if (mine == round) next() }
    }
    private fun next() { playing = false; queue.removeFirstOrNull()?.let(::free); if (queue.isEmpty()) done() else go() }
    private fun fetch(item: Item) {
        if (item.asked) return
        item.asked = true; val mine = round
        clips.load(item.take.key) { clip ->
            when {
                mine != round -> clip?.let(clips::drop)
                clip != null -> { item.clip = clip; go() }
                // Lieber fehlt einmal ein Satz, als dass alles danach hängen bleibt.
                else -> { lost(item.take.key); queue.remove(item); if (queue.isEmpty()) done() else go() }
            }
        }
    }
    /** Auf langsamen Geräten klingt der Schluss noch etwas nach; darum wird erst danach aufgeräumt. */
    private fun free(item: Item) { item.clip?.let { c -> later(1000) { clips.drop(c) } } }
    fun stop() { round++; clips.stop(); for (i in queue) i.clip?.let(clips::drop); queue.clear(); playing = false }
    fun close() { stop(); clips.close() }
}

/**
 * SoundPool, weil die Sätze kurz sind: Er entpackt im eigenen Hintergrund, setzt danach sofort ein und spielt hier schon alle Töne.
 * Ein MediaPlayer braucht für jeden Satz mehr Anlauf und viel mehr Verwaltung.
 */
internal class PoolClips(private val context: Context, private val main: Handler) : Clips {
    private val pool = SoundPool.Builder().setMaxStreams(1).setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build()).build()
    private val worker = Executors.newSingleThreadExecutor()
    private val waiting = HashMap<Int, (Int?) -> Unit>()
    /** Manchmal ist eine Aufnahme schon entpackt, bevor ihre Nummer hier bekannt ist. */
    private val early = HashMap<Int, Boolean>()
    private var stream = 0
    private var closed = false
    /** Zählt die Abbrüche. Wer schnell weitertippt, müsste sonst warten, bis lauter Sätze entpackt sind, die niemand mehr hört. */
    @Volatile private var era = 0

    init { pool.setOnLoadCompleteListener { _, id, status -> val ready = waiting.remove(id); if (ready != null) ready(id.takeIf { status == 0 }) else early[id] = status == 0 } }

    override fun load(key: String, ready: (Int?) -> Unit) { val mine = era; try { worker.execute {
        if (mine != era) return@execute
        val id = try { Takes.folder?.let { pool.load(File(it, "$key.ogg").path, 1) } ?: Takes.fd(context, key).use { pool.load(it, 1) } } catch (_: IOException) { 0 }
        main.post { if (!closed) { val known = early.remove(id); if (mine != era) pool.unload(id) else if (id == 0) ready(null) else if (known != null) ready(id.takeIf { known }) else waiting[id] = ready } }
    } } catch (_: RejectedExecutionException) { } }
    override fun play(clip: Int) {
        stream = pool.play(clip, 1f, 1f, 1, 0, 1f)
        // Von aussen sieht man diesem Abspieler nicht an, ob er spielt; der Gerätetest liest es hier.
        Log.i("MeinPlayer", if (stream != 0) "Erzählerin spricht" else "Erzählerin stumm")
    }
    override fun stop() { era++; pool.stop(stream); stream = 0; waiting.keys.forEach(pool::unload); waiting.clear() }
    override fun drop(clip: Int) { if (!closed) pool.unload(clip) }
    override fun close() { closed = true; waiting.clear(); worker.shutdown(); pool.release() }
}
