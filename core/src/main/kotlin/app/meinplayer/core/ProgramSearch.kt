package app.meinplayer.core

import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Findet Sendungen über alle Sender, für die nächsten Tage. Das Verzeichnis entsteht erst bei der ersten Suche
 * und gilt, bis es ein neues Programm oder andere Sender gibt.
 */
class ProgramSearch(private val programs: suspend (LiveChannel) -> List<Program>) {
    class Hit(val channel: LiveChannel, val program: Program)

    /** Titel wiederholen sich ständig: Jeder steht nur einmal da, mit allen Sendezeiten dahinter. */
    private class Index(val of: Any, val channels: List<LiveChannel>, val titles: Map<String, List<Hit>>)

    @Volatile private var index: Index? = null
    private val building = Mutex()

    /** @param of Woran sich zeigt, dass das Verzeichnis veraltet ist, etwa die Ausgabe des Programms */
    private suspend fun index(channels: List<LiveChannel>, of: Any): Index = building.withLock {
        index?.takeIf { it.of == of && it.channels === channels } ?: run {
            index = null
            val titles = HashMap<String, MutableList<Hit>>()
            for (c in channels) {
                currentCoroutineContext().ensureActive()
                // Die Beschreibungen bleiben auf der Festplatte: Tausende davon wären zu viel für den Speicher.
                for (p in programs(c)) titles.getOrPut(Names.searchable(p.title)) { ArrayList(2) } += Hit(c, if (p.description.isEmpty()) p else p.copy(description = ""))
            }
            Index(of, channels, titles).also { index = it }
        }
    }

    /** Legt das Verzeichnis schon an, solange noch niemand fertig getippt hat. So beginnt es nicht bei jedem Buchstaben von vorn. */
    suspend fun prepare(channels: List<LiveChannel>, of: Any) { index(channels, of) }

    /** Gibt den Speicher frei; die nächste Suche legt das Verzeichnis neu an. */
    fun forget() { index = null }

    /** Läuft gerade, dann was als Nächstes kommt. Passt der Anfang des Titels, geht das vor. */
    suspend fun find(query: String, channels: List<LiveChannel>, of: Any, now: Long, limit: Int = 60): List<Hit> {
        val words = Names.searchable(query).split(' ').filter { it.isNotEmpty() }
        // Ein einzelner Buchstabe steckt in fast jedem Titel.
        if (words.sumOf { it.length } < 2) return emptyList()
        val order = channels.withIndex().associate { (i, c) -> c.key to i }
        fun rank(title: String) = when { " ${words[0]}" in " $title" && title.startsWith(words[0]) -> 0; " ${words[0]}" in " $title" -> 1; else -> 2 }
        return index(channels, of).titles.entries.filter { (t, _) -> words.all { it in t } }
            .flatMap { (t, hits) -> val r = rank(t); hits.filter { it.program.end > now }.map { r to it } }
            .sortedWith(compareBy({ it.first }, { maxOf(it.second.program.start, now) }, { order[it.second.channel.key] }))
            // HD und SD desselben Senders sind schon eins, Regionalausgaben nicht: Dieselbe Sendung zur selben Zeit genügt dreimal.
            .let { all -> val seen = HashMap<Pair<String, Long>, Int>(); all.filter { (_, h) -> seen.merge(h.program.title to h.program.start, 1, Int::plus)!! <= 3 } }
            .take(limit).map { it.second }
    }
}
