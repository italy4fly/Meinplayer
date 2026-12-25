package app.meinplayer.core

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream
import java.util.concurrent.ConcurrentHashMap

/**
 * Fernsehprogramm aus freien Quellen, unabhängig vom Anbieter. Lädt im Hintergrund, höchstens einmal je neuer Ausgabe,
 * und danach steht das Programm aller Sender ohne weitere Anfragen bereit.
 *
 * Was abgerufen wird, verrät nichts über den Nutzer: Es sind immer dieselben öffentlichen Dateien, zugeordnet wird auf dem Gerät.
 */
class ProgramGuide(private val http: OkHttpClient, dir: File, feeds: List<Feed> = SOURCES, private val clock: () -> Long = { System.currentTimeMillis() / 1000 }) {
    /** @param country Aus welchem Land die Ausgaben stammen: RTL und NITRO zeigen in der Schweiz manchmal etwas anderes als in Deutschland. */
    data class Feed(val url: String, val country: String)

    private class Source(val feed: Feed, val archive: GuideArchive) { @Volatile var nextCheck = 0L }
    private val sources = feeds.map { Source(it, GuideArchive(File(dir, "programm-${it.url.hashCode().toUInt().toString(16)}.bin"))) }
    private val turn = Mutex()

    /** @param version zählt hoch, sobald es Neues gibt. */
    data class State(val version: Int = 0, val opened: Boolean = false, val loading: Boolean = false, val loadedAt: Long = 0, val failed: Boolean = false)
    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()

    /** Was beim letzten Mal geladen wurde. */
    suspend fun open() = withContext(Dispatchers.IO) {
        val new = sources.map { async { it.archive.open() } }.awaitAll().any { it }
        _state.update { it.copy(version = if (new) it.version + 1 else it.version, opened = true, loadedAt = newest()) }
    }

    private fun newest() = sources.maxOfOrNull { it.archive.loadedAt } ?: 0

    private class Wanted(val country: String, val keys: List<GuideNames.Keys>)
    private val wanted = ConcurrentHashMap<List<String>, Wanted>()
    private fun wanted(channel: LiveChannel) = wanted.getOrPut(listOf(channel.name) + channel.variants.flatMap { listOf(it.rawName, it.epgId.orEmpty()) }) {
        Wanted(
            GermanFilter.country(channel.variants.first().rawName),
            listOf(GuideNames.keys(channel.name)) + channel.variants.mapNotNull { it.epgId }.distinct().map(GuideNames::keysOfId),
        )
    }

    fun knows(channel: LiveChannel): Boolean = wanted(channel).let { w -> val now = clock(); sources.any { it.archive.has(w.keys, now) } }

    /** Programm von heute bis in gut einer Woche; leer, wenn keine Quelle den Sender kennt. */
    suspend fun programs(channel: LiveChannel): List<Program> = withContext(Dispatchers.IO) {
        val now = clock()
        val w = wanted(channel)
        val home = NEIGHBOURS[w.country] ?: NEIGHBOURS.getValue("DE")
        val order = sources.sortedBy { home.indexOf(it.feed.country) }
        // Erst überall genau dieser Sender, dann notfalls ein anderes Regionalprogramm
        listOf(true, false).flatMap { exact -> order.mapNotNull { it.archive.shows(w.keys, now, exact) } }.reduceOrNull(::complete).orEmpty().map { it.program }
    }

    /** Lädt nur Quellen, die gebraucht werden: Ausgaben aus dem Land der Sender, und solange noch Sender fehlen. */
    suspend fun refresh(channels: List<LiveChannel>, force: Boolean = false) {
        if (channels.isEmpty()) return
        turn.withLock {
            open()
            var failed = false
            try {
                withContext(Dispatchers.IO) {
                    var missing = channels.map(::wanted)
                    val all = missing
                    for ((i, s) in sources.withIndex()) {
                        val now = clock()
                        val hoped = if (i == 0) all else (missing + all.filter { it.country == s.feed.country }).distinct()
                        if (hoped.isEmpty()) continue
                        val useless = now - s.archive.loadedAt in 0..RETRY_USELESS && hoped.none { s.archive.has(it.keys, now) }
                        if (force || now >= s.nextCheck && !useless) {
                            _state.update { it.copy(loading = true) }
                            try {
                                if (load(s, now)) _state.update { it.copy(version = it.version + 1, loadedAt = newest()) }
                                s.nextCheck = now + CHECK
                            } catch (_: IOException) {
                                // Abgemeldet, während geladen wurde? Das ist kein Fehler der Quelle.
                                currentCoroutineContext().ensureActive()
                                failed = true
                                s.nextCheck = now + RETRY
                            }
                        }
                        missing = missing.filterNot { s.archive.has(it.keys, now) }
                    }
                }
                _state.update { it.copy(failed = failed) }
            } finally {
                _state.update { it.copy(loading = false) }
            }
        }
    }

    /** @return false, wenn es nichts Neues gibt */
    private suspend fun load(s: Source, now: Long): Boolean = runInterruptible {
        val request = Request.Builder().url(s.feed.url).apply { s.archive.etag?.let { header("If-None-Match", it) } }.build()
        http.newCall(request).execute().use { r ->
            if (r.code == 304) return@runInterruptible false
            if (!r.isSuccessful) throw IOException("Programmquelle antwortet mit ${r.code}")
            s.archive.replace(Limited(r.body.byteStream()), r.header("ETag"), now)
            true
        }
    }

    /** Falls eine Quelle einmal Unsinn liefert, soll das nicht den Speicher füllen. */
    private class Limited(input: InputStream) : FilterInputStream(input) {
        private var left = MAX_BYTES
        private fun count(n: Int): Int { if (n > 0) { left -= n; if (left < 0) throw IOException("Programmdaten zu groß") }; return n }
        override fun read() = super.read().also { if (it >= 0) count(1) }
        override fun read(b: ByteArray, off: Int, len: Int) = count(super.read(b, off, len))
    }

    companion object {
        /** Die erste Quelle gilt; die zweite füllt nur Lücken und liefert fehlende Beschreibungen nach. */
        internal fun complete(first: List<GuideArchive.Show>, second: List<GuideArchive.Show>): List<GuideArchive.Show> {
            var at = 0
            val described = first.map { s ->
                val p = s.program
                while (at < second.size && second[at].program.start < p.start - 300) at++
                // Um dieselbe Zeit kann auch noch das Wetter davor stehen: Der Titel entscheidet.
                val twin = if (s.full) null else generateSequence(at) { it + 1 }.map(second::getOrNull).takeWhile { it != null && it.program.start <= p.start + 300 }
                    .firstOrNull { it != null && (it.full || p.description.isBlank()) && sameTitle(it.program.title, p.title) }
                if (twin != null && twin.program.description.isNotBlank()) GuideArchive.Show(p.copy(description = twin.program.description), twin.full) else s
            }
            val result = ArrayList<GuideArchive.Show>(first.size)
            var free = Long.MIN_VALUE
            var next = 0
            fun fill(until: Long) {
                while (next < second.size && second[next].program.start < until) {
                    val s = second[next++]
                    if (s.program.start >= free && s.program.end <= until) { result += s; free = s.program.end }
                }
            }
            for (s in described) { fill(s.program.start); result += s; free = s.program.end }
            fill(Long.MAX_VALUE)
            return result
        }

        private fun sameTitle(a: String, b: String) = Names.key(a).take(6) == Names.key(b).take(6)

        /** Wo zuerst nachgesehen wird. */
        private val NEIGHBOURS = mapOf("DE" to listOf("DE", "CH", "AT"), "AT" to listOf("AT", "DE", "CH"), "CH" to listOf("CH", "DE", "AT"))

        /** Die erste hat ausführliche Beschreibungen und wird immer gebraucht, die anderen haben mehr Sender (die dritte auch einige von Sky). */
        val SOURCES = listOf(
            Feed("https://raw.githubusercontent.com/mathewmeconry/TV7_EPG_Data/master/tv7_teleboy_epg.xml.gz", "CH"),
            Feed("https://raw.githubusercontent.com/Fellfresse/Zattoo-EPG/master/zattoo_de_epg.xml.gz", "DE"),
            Feed("https://raw.githubusercontent.com/Fellfresse/Zattoo-EPG/master/zattoo_ch_epg.xml.gz", "CH"),
            Feed("https://raw.githubusercontent.com/Fellfresse/Zattoo-EPG/master/zattoo_at_epg.xml.gz", "AT"),
        )
        private const val CHECK = 6 * 3600L
        const val RETRY = 10 * 60L
        private const val RETRY_USELESS = 7 * 86_400L
        private const val MAX_BYTES = 80L * 1024 * 1024
    }
}
