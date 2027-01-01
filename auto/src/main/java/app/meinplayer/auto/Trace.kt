package app.meinplayer.auto

import java.util.Locale

/**
 * Wie sauber ein Film lief, in einem Satz fürs Protokoll. Zählt nur mit und greift nirgends ein.
 * Die Zeiten sind Spielzeit: Pausen und Unterbrüche zählen nicht dazu.
 */
class Trace {
    private var played = 0L; private var since: Long? = null
    private var lost = 0; private var shown = 0
    private var lastLost = 0; private var lastShown = 0; private var lastAt = 0L
    /** Verluste der letzten Sekunden, als Beginn und Anzahl. */
    private val recent = ArrayDeque<Pair<Long, Int>>()
    private var early = 0; private var burst = 0; private var burstAt = 0L; private var badMs = 0L
    private var breaks = 0; private var brokenMs = 0L; private var broken: Long? = null; private var jumping = false

    fun run(now: Long) { if (since == null) since = now }
    fun rest(now: Long) { played = at(now); since = null }
    private fun at(now: Long) = played + (since?.let { now - it } ?: 0)

    /** Der Stand der Zähler des Players; gerechnet wird mit dem Zuwachs seit dem letzten Mal. */
    fun count(now: Long, lostSoFar: Int, shownSoFar: Int) {
        val from = lastAt; val to = at(now); val more = lostSoFar - lastLost
        shown += shownSoFar - lastShown; lastLost = lostSoFar; lastShown = shownSoFar; lastAt = to
        if (more <= 0) return
        lost += more; badMs += to - from
        if (from < SPAN_MS) early += more
        recent += from to more
        while (to - recent.first().first > SPAN_MS && recent.size > 1) recent.removeFirst()
        val sum = recent.sumOf { it.second }
        if (sum > burst) { burst = sum; burstAt = recent.first().first }
    }
    /** Der Player beginnt mit neuen Zählern. */
    fun renew() { lastLost = 0; lastShown = 0 }

    /** Es fehlt Nachschub. Nach einem Sprung ist das normal und zählt nicht. */
    fun dry(now: Long) { if (broken == null && !jumping) { broken = now; breaks++ } }
    fun flows(now: Long) { jumping = false; stopBreak(now) }
    fun jump(now: Long) { stopBreak(now); jumping = true }
    fun stopBreak(now: Long) { broken?.let { brokenMs += now - it }; broken = null }

    fun words(now: Long): String {
        val time = at(now); val off = brokenMs + (broken?.let { now - it } ?: 0)
        return "Gespielt ${clockText(time)}" + (if (time >= SPAN_MS) ", etwa ${((lost + shown) * 1_000L + time / 2) / time} Bilder/s" else "") + ": " +
            (if (lost == 0) "kein Bild verloren, $shown gezeigt" else "$lost ${if (lost == 1) "Bild" else "Bilder"} verloren, $shown gezeigt, ${spread(time)}") + "; " +
            (if (breaks == 0) "kein Unterbruch" else "$breaks ${if (breaks == 1) "Unterbruch" else "Unterbrüche"}, zusammen ${"%.1f".format(Locale.GERMAN, off / 1_000.0)} s")
    }

    private fun spread(time: Long) = when {
        early >= lost * MOST -> "${most(early)} in den ersten ${SPAN_MS / 1_000} s"
        burst >= lost * MOST -> "${most(burst)} auf einmal nach ${clockText(burstAt)}"
        else -> "verteilt auf ${seconds(badMs)} von ${seconds(time)} s" + (if (early > 0) ", am Anfang $early" else "") + ", am meisten nach ${clockText(burstAt)} ($burst)"
    }
    private fun most(part: Int) = if (part == lost) "alle" else "fast alle"
    private fun seconds(ms: Long) = (ms + 500) / 1_000

    private companion object { const val SPAN_MS = 5_000L; const val MOST = 0.8 }
}
