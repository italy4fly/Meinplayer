package app.meinplayer.spielen

import app.meinplayer.spiel.Tune
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.max
import kotlin.math.min

/** Was den Ton wirklich macht. */
interface Receiver {
    fun play(station: Station)
    fun stop()
    fun volume(to: Float)
}

/** Was von dort zurückkommt. TAKEN: Ein Anruf, eine andere App oder ein Film hat den Ton übernommen. */
enum class Sign { SOUND, WAITING, BROKEN, TAKEN }

/**
 * Wie sich das Radio verhält, ohne Android: Es blendet sanft ein und aus, tritt zurück, wenn das Spiel spricht, und fragt bei Störungen immer seltener nach.
 * Von selbst beginnt es nie. Was es beendet hat, spielt danach keine Rolle: Weiter geht es erst, wenn jemand wieder tippt.
 * @param now Millisekunden, die nur vorwärts laufen
 */
class RadioSet(private val receiver: Receiver, first: Station, private val now: () -> Long) {
    data class Stand(val station: Station, val tune: Tune = Tune.OFF)
    private val _stand = MutableStateFlow(Stand(first))
    val stand: StateFlow<Stand> = _stand.asStateFlow()
    private var tune get() = _stand.value.tune; set(t) { _stand.value = _stand.value.copy(tune = t) }

    /** Der Empfänger hat einen Sender. Das bleibt so, bis es ganz still geworden ist. */
    private var running = false
    private var sounding = false
    /** Seit wann nichts kommt, oder seit wann es ohne Unterbruch klingt. */
    private var since = 0L
    private var tries = 0
    /** Wann der nächste Versuch dran ist; 0, wenn keiner ansteht. */
    private var retryAt = 0L
    /** Erst verklingt der alte Sender, dann kommt der neue. */
    private var change = false
    /** Die App ist gerade nicht zu sehen. */
    private var away = false
    private var awayAt = 0L
    private var endsAt = 0L
    private var talk = false
    private var music = false
    private var talkedAt = Long.MIN_VALUE / 2

    private var fade = 0f
    private var fadeMs = OUT
    private var duck = 1f
    private var told = -1f
    private var last = now()
    /** Es wird gerade lauter oder leiser. Davor stand die Uhr dafür still: Sonst wäre der erste Schritt nach einer Pause ein hörbarer Sprung. */
    private var gliding = false

    /** Ein Tipp auf einen Sender: Läuft er, wird es still, sonst beginnt er. */
    fun tap(station: Station) {
        if (station.id == _stand.value.station.id && (tune == Tune.PLAYING || tune == Tune.SEARCHING)) return off()
        _stand.value = Stand(station, Tune.SEARCHING); tries = 0; retryAt = 0; touched()
        if (running && fade > 0f) { change = true; fadeMs = OUT } else tuneIn()
    }

    /** Hier ist noch jemand. Sonst liefe es die ganze Nacht, wenn ein Kind dabei einschläft. */
    fun touched() { endsAt = now() + ALONE }

    fun off(ms: Long = OUT) {
        fadeMs = if (tune == Tune.OFF && running) min(fadeMs, ms) else ms
        tune = Tune.OFF; retryAt = 0; change = false
        if (!sounding) halt()
    }

    /** Wer kurz weg ist, etwa beim Aufklappen, kommt zurück, bevor es ganz still ist. */
    fun away(on: Boolean) { if (on == away) return; away = on; awayAt = now(); fadeMs = if (tune == Tune.OFF) min(fadeMs, LEAVE) else if (on) LEAVE else OUT }

    fun beside(talk: Boolean, music: Boolean) { if (this.talk && !talk) talkedAt = now(); this.talk = talk; this.music = music }

    fun sign(s: Sign) {
        if (!running) return
        when (s) {
            Sign.SOUND -> if (!sounding) { sounding = true; since = now(); if (tune != Tune.OFF && !change) { tune = Tune.PLAYING; fadeMs = OUT } }
            Sign.WAITING -> if (sounding) { sounding = false; since = now() }
            Sign.BROKEN -> broken()
            Sign.TAKEN -> { halt(); tune = Tune.OFF; change = false }
        }
    }

    private fun tuneIn() { change = false; retryAt = 0; fade = 0f; sounding = false; running = true; since = now(); told = 0f; receiver.volume(0f); receiver.play(_stand.value.station) }
    private fun halt() { if (running) { running = false; receiver.stop() }; sounding = false; fade = 0f }

    private fun broken() {
        halt()
        if (tune == Tune.OFF) return
        if (change) return tuneIn()
        // Einen kurzen Aussetzer merkt niemand. Danach, oder wenn schon der Anfang so lange still war, sagt das Bild, dass gerade nichts kommt, und irgendwann ist mit Fragen Schluss.
        if (tries < PAUSES.size) { if (tries > 0 || tune == Tune.SEARCHING && now() - since >= SLOW) tune = Tune.ASLEEP; retryAt = now() + PAUSES[tries++] } else { tune = Tune.ASLEEP; retryAt = 0 }
    }

    /** Ein Schritt weiter. @return wann der nächste nötig ist, null heisst: erst wenn wieder etwas geschieht */
    fun step(): Long? {
        val t = now(); val past = if (gliding) (t - last).coerceIn(0, 200).toFloat() else 0f; last = t
        // Beim Aufklappen ist die App nur einen Augenblick weg. Auch wer dann noch sucht, sucht danach weiter.
        val brief = away && tune != Tune.OFF && t - awayAt < LEAVE
        if (away && !running && !brief) { tune = Tune.OFF; retryAt = 0 }
        if (tune == Tune.PLAYING && t > endsAt) off(NIGHT)
        val quiet = tune == Tune.OFF || change || away
        if (running) {
            if (quiet) fade = max(0f, fade - past / fadeMs) else if (sounding) fade = min(1f, fade + past / IN)
            if (quiet && fade == 0f && !brief) if (change && !away) tuneIn() else { halt(); tune = Tune.OFF; change = false }
        }
        val held = !talk && t - talkedAt < HOLD
        val goal = if (talk || held) TALK else if (music) MUSIC else 1f
        // Läuft nichts, muss auch nichts gleiten.
        duck = if (!running) goal else if (duck > goal) max(goal, duck - past / DOWN) else min(goal, duck + past / UP)
        if (running && fade * duck != told) { told = fade * duck; receiver.volume(told) }
        if (running && !sounding && !quiet && t - since > if (tune == Tune.PLAYING) STALL else START) broken()
        if (running && sounding && t - since > STEADY) tries = 0
        if (!away && retryAt in 1..t) tuneIn()
        gliding = running && (quiet || sounding && fade < 1f || duck != goal || held)
        return when {
            !running -> if (brief) TICK else if (retryAt > 0) (retryAt - t).coerceAtLeast(1) else null
            gliding -> TICK
            !sounding -> 500
            else -> 5_000
        }
    }

    companion object {
        const val TICK = 50L
        /** Sanft herein, und so rasch hinaus, dass ein Tipp auch wie einer wirkt. */
        const val IN = 1_000L; const val OUT = 400L
        /** Beim Verlassen der App. */
        const val LEAVE = 1_500L
        /** Am Abend wird es zusammen mit dem Spiel dunkel; das braucht dort ebenso lange. */
        const val NIGHT = 40_000L
        /** So viel bleibt übrig, wenn das Spiel spricht oder selbst Musik macht. */
        const val TALK = .28f; const val MUSIC = .6f
        const val DOWN = 400L; const val UP = 1_600L
        /** Zwischen zwei Sätzen lohnt sich das Lauterwerden nicht. */
        const val HOLD = 700L
        /** So lange darf es still sein: beim Einschalten länger als mittendrin. */
        const val START = 12_000L; const val STALL = 8_000L
        /** Hat ein Kind schon so lange gewartet, sagt das Bild gleich, was los ist. */
        const val SLOW = 5_000L
        val PAUSES = listOf(1_000L, 5_000L, 15_000L, 40_000L, 90_000L)
        /** Danach gilt ein Sender wieder als gesund. */
        const val STEADY = 30_000L
        /** So lange läuft es, ohne dass jemand etwas antippt oder spielt. */
        const val ALONE = 60 * 60_000L
    }
}
