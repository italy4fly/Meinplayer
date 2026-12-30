package app.meinplayer.sternenreise

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Sagt der Seite, wann ein Satz beginnt und endet: Erst danach kommt die nächste Aufgabe.
 * Gefragt wird die Stimme selbst, ob sie noch spricht. Nicht jede meldet verlässlich, dass sie fertig ist, und die Seite wartete dann lange.
 */
internal class Speech(private val scope: CoroutineScope, private val speaking: () -> Boolean, private val tell: (id: Int, what: String) -> Unit) {
    private var job: Job? = null
    private var id = 0

    fun started(next: Int) {
        stop(); id = next
        job = scope.launch {
            var waited = 0
            while (!speaking() && waited++ < 25) delay(STEP)
            if (!speaking()) return@launch over("error")
            tell(id, "start")
            // Zwischen zwei Sätzen ist sie kurz still, das ist noch nicht das Ende.
            var still = 0
            while (still < 2) { delay(STEP); still = if (speaking()) 0 else still + 1 }
            over("end")
        }
    }
    private fun over(what: String) { job = null; tell(id, what) }
    /** Abgebrochen gilt auch als fertig, sonst wartete die Seite auf einen Satz, der nie mehr kommt. */
    fun stop() { if (job == null) return; job?.cancel(); over("end") }

    private companion object { const val STEP = 120L }
}
