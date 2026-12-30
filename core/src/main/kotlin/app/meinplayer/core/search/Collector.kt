package app.meinplayer.core.search

import app.meinplayer.core.MovieDetails
import app.meinplayer.core.XtreamException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext

/**
 * Holt nach und nach, wer in welchem Film mitspielt. Der Anbieter soll davon nichts merken:
 * Es läuft höchstens eine Anfrage aufs Mal, dazwischen liegt fast eine Minute, und nach [perDay] ist für heute Schluss.
 * Beim ersten Fehler hört es auf: Fehlt nur das Netz, für eine Stunde, sonst bis morgen.
 * Gearbeitet wird nur, solange jemand sagt, dass es passt; siehe [run].
 * @param next der nächste Film, der sich lohnt; null, wenn es nichts mehr zu fragen gibt
 * @param ask fragt den Anbieter genau einmal
 * @param now Epochenmillisekunden @param zone Versatz der Ortszeit in Millisekunden, damit der Tag um Mitternacht wechselt
 */
class Collector(
    private val store: FactStore, private val next: suspend (FactStore) -> Wanted?, private val ask: suspend (Int) -> MovieDetails?,
    private val now: () -> Long = System::currentTimeMillis, private val zone: (Long) -> Int = { java.util.TimeZone.getDefault().getOffset(it) },
    private val dice: () -> Double = Math::random, private val perDay: Int = PER_DAY, private val calm: Long = CALM, private val pause: Long = PAUSE,
) {
    /** Ein Film, dessen Seite noch niemand kennt. @param twins derselbe Film unter weiteren Nummern: Was für einen gilt, gilt für alle, und jede gesparte Frage ist eine gute. */
    class Wanted(val id: Int, val name: String, val twins: List<Pair<Int, String>> = emptyList())

    /** So viele Filme, von denen hintereinander gar nichts zu erfahren war. Manche Anbieter wissen einfach nichts. */
    private var empty = 0

    /** @param ready App zu sehen, Netz kostenlos, niemand schaut, nichts lädt. Wird es falsch, bricht auch eine laufende Anfrage ab. */
    suspend fun run(ready: Flow<Boolean>) = ready.distinctUntilChanged().collectLatest { ok -> if (ok) try { work() } finally { withContext(NonCancellable) { store.save() } } }

    private suspend fun work() {
        // Auch nach jeder Störung wieder von vorn: Wer die App nur kurz öffnet, löst gar nichts aus.
        delay(calm)
        while (true) {
            val at = now(); val d = store.diary; val today = (at + zone(at)) / DAY
            // Eine verstellte Uhr soll weder die Tagesmenge zurücksetzen noch alles für immer anhalten.
            val count = if (today > d.day || d.day > today + 1) 0 else d.asked
            val rest = d.rest.takeIf { it > at && it <= at + DAY + HOUR }
            if (rest != null) { delay(minOf(rest - at, HOUR)); continue }
            if (count >= perDay) { delay(HOUR); continue }
            // Voll: Was jemand selbst öffnet, darf noch Altes verdrängen, das hier nicht.
            val w = if (store.size >= store.most) null else next(store)
            if (w == null) { delay(HOUR); continue }
            // Gezählt wird vorher: Bricht mittendrin alles ab, hat der Anbieter die Anfrage trotzdem gesehen.
            store.note { it.copy(day = today, asked = count + 1, rest = 0, trouble = if (count == 0) 0 else it.trouble) }
            try {
                val answer = ask(w.id)
                val fact = Fact.of(w.id, w.name, answer ?: NOTHING, at, own = false)
                store.put(fact)
                for ((id, name) in w.twins) store.put(Fact.of(id, name, answer ?: NOTHING, at, own = false))
                empty = if (fact.empty) empty + 1 else 0
                if (empty >= POINTLESS) { empty = 0; stop(at, tomorrow = true) }
            } catch (e: CancellationException) { throw e } catch (e: XtreamException) {
                // Scheitert es zum zweiten Mal hintereinander am selben Film, liegt es an ihm. Ohne das fragte die App jeden Tag nur noch nach diesem einen.
                val stuck = store.diary.last == w.id; store.note { it.copy(last = w.id) }
                // Eine unlesbare Antwort betrifft vielleicht nur diesen Film. Er kommt nicht noch einmal dran.
                if (e.kind == XtreamException.Kind.FORMAT || stuck) store.put(Fact.of(w.id, w.name, NOTHING, at, own = false))
                stop(at, tomorrow = e.kind != XtreamException.Kind.NETWORK)
            }
            store.save(least = 10)
            delay(pause + (dice() * pause * SPREAD).toLong())
        }
    }

    private fun stop(at: Long, tomorrow: Boolean) = store.note { it.copy(rest = at + if (tomorrow || it.trouble > 0) DAY else HOUR, trouble = it.trouble + 1) }

    companion object {
        const val PER_DAY = 150
        const val CALM = 90_000L
        const val PAUSE = 40_000L
        /** Die Pausen sind verschieden lang, sonst fragten mehrere Geräte im Gleichtakt. */
        const val SPREAD = 0.75
        const val POINTLESS = 5
        private const val HOUR = 3_600_000L
        private const val DAY = 24 * HOUR
        private val NOTHING = MovieDetails(null, null, null, null, null, null, null, null, null)
    }
}
