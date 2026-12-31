package app.meinplayer.playback

import app.meinplayer.core.Account
import app.meinplayer.core.XtreamApi
import app.meinplayer.core.XtreamException
import app.meinplayer.data.Login
import app.meinplayer.data.Repository
import app.meinplayer.sinceBoot
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Sucht für jeden Start einen Zugang, der gerade frei ist. Mit nur einem Zugang fragt sie niemanden und ändert nichts.
 * Alles hier läuft auf dem Hauptfaden.
 */
class Lines(private val repository: Repository, private val clock: () -> Long = ::sinceBoot) {
    /** Über diesen Zugang schaut dieses Gerät gerade oder schaute es zuletzt. */
    var current: String? = null
        private set
    /** Bis dahin zählt der Anbieter unseren eigenen Stream noch mit. */
    private var oursUntil = 0L
    private val tried = LinkedHashSet<String>()
    private val refusedAt = HashMap<String, Long>()
    private var waited = false
    /** Der eigene, eben beendete Stream: So lange zählt ihn der Anbieter vielleicht noch. */
    private var own: Pair<String, Long>? = null
    private var again = false
    /** Bis dahin wird ein Zugang frei, den ein anderes Gerät eben für uns losgelassen hat. */
    private var handedUntil = 0L
    val awaiting get() = clock() < handedUntil
    /** Der Zugang für diesen Start steht schon fest. */
    val begun get() = tried.isNotEmpty()
    /** Alle sind durch: Ab hier gilt, was mit nur einem Zugang gilt. */
    var exhausted = false
        private set

    val several get() = repository.logins.size > 1
    val api: XtreamApi? get() = (if (several) repository.apiOf(current) else null) ?: repository.api
    val account: Account? get() = (if (several) repository.states.value[current]?.account else null) ?: repository.account.value
    val name get() = repository.nameOf(current)
    /** Fürs Übertragen: die Kennung, wenn es Ausweichmöglichkeiten gibt. */
    val id get() = current?.takeIf { several }
    /** Der Platz gehört gerade uns, auch wenn der Anbieter ihn noch als belegt zählt. */
    val ours get() = clock() < oursUntil
    private fun known(id: String?) = repository.logins.any { it.id == id }

    /** Ein neuer Start. @return true, wenn es ohne Nachfrage losgehen kann, etwa beim Zappen auf dem eigenen Zugang */
    fun begin(): Boolean {
        tried.clear()
        exhausted = false
        again = false
        waited = !ours && !awaiting
        if (several && !(ours && known(current))) return false
        if (!several) current = repository.logins.firstOrNull()?.id
        current?.let(tried::add)
        return true
    }

    /** Der Stream ist offen. */
    fun hold() { oursUntil = Long.MAX_VALUE }
    /** @param ran falsch, wenn der Anbieter ihn abgelehnt hat.  Eben geschlossen. Viele Anbieter merken das erst nach ein paar Sekunden. */
    fun release(ran: Boolean = true) {
        if (oursUntil != Long.MAX_VALUE) return
        oursUntil = if (ran) clock() + GHOST else 0
        if (ran) own = current?.let { it to oursUntil }
    }
    /** Es kam gar kein Stream zustande: Was der Anbieter jetzt zählt, ist jemand anderes. */
    fun releaseNow() { oursUntil = 0; own = null }
    /** Auf dem Fernseher läuft schon etwas, das hier oder früher über diesen Zugang gestartet wurde. */
    fun adopt(id: String?) { if (known(id)) { current = id; hold() } }

    /** Ein anderes Gerät hat eben für uns aufgehört. Für den Anbieter ist das wie ein eigener, gerade beendeter Stream: Er zählt ihn noch einen Moment. @param id sein Zugang, falls bekannt */
    fun handed(id: String?) {
        handedUntil = clock() + GHOST
        oursUntil = 0
        val free = id?.takeIf(::known) ?: return
        current = free
        refusedAt -= free
        own = free to handedUntil
    }

    /** Gleich nach dem Umschalten abgelehnt: Wahrscheinlich zählt noch der eigene alte Stream. Einmal kurz warten lohnt sich. */
    fun ghost(): Boolean = !waited.also { waited = true }

    /** Läuft es schon eine Weile, darf bei einer Störung wieder jeder Zugang ran. */
    fun settled() {
        tried.clear()
        current?.let(tried::add)
        exhausted = false
        waited = false
        again = false
        own = current?.let { it to clock() + GHOST }
    }

    fun refused() { current?.let { refusedAt[it] = clock() }; oursUntil = 0 }

    /** Nimmt den nächsten Zugang, am liebsten den bisherigen, sonst den ersten freien. @return false, wenn alle schon probiert sind */
    suspend fun choose(): Boolean {
        val open = repository.logins.filter { it.id !in tried && repository.states.value[it.id]?.dead != true }
            .sortedWith(compareBy({ l -> refusedAt[l.id]?.let { clock() - it < COOLDOWN } == true }, { it.id != current }))
        var next = open.firstOrNull()
        if (next != null && free(next) == false) {
            val rest = open.drop(1)
            val answers = coroutineScope { rest.map { l -> async { free(l) } }.awaitAll() }
            // Die Zahlen des Anbieters hinken nach. Ist angeblich alles belegt, kostet ein Versuch trotzdem nichts: Er lehnt dann einfach ab.
            next = rest.filterIndexed { i, _ -> answers[i] == true }.firstOrNull() ?: rest.filterIndexed { i, _ -> answers[i] == null }.firstOrNull() ?: next
        }
        // Eben erst als abgelaufen erkannt.
        if (next != null && repository.states.value[next.id]?.dead == true) { tried += next.id; return choose() }
        // Kein anderer ist frei, aber der eigene Zugang wird es gleich wieder, sobald der Anbieter den alten Stream vergessen hat.
        val mine = own
        if (next == null && !again && mine != null && clock() < mine.second && known(mine.first)) {
            again = true
            delay(4_000)
            own = null
            current = mine.first
            oursUntil = 0
            return true
        }
        if (next == null) { exhausted = true; return false }
        if (next.id != current) { current = next.id; oursUntil = 0 }
        tried += next.id
        return true
    }

    /** Sagen alle Zugänge, dass sie belegt sind? */
    suspend fun allBusy(): Boolean {
        val all = repository.logins.filter { repository.states.value[it.id]?.dead != true }
        return all.isNotEmpty() && coroutineScope { all.map { l -> async { free(l) } }.awaitAll() }.all { it == false }
    }

    suspend fun busy(): Boolean = repository.logins.firstOrNull { it.id == current }?.let { free(it) } == false

    /** @return null, wenn es sich nicht sagen lässt */
    private suspend fun free(l: Login): Boolean? = try {
        withTimeoutOrNull(1_500) { repository.check(l.id) }?.let { a ->
            val active = a.activeConnections ?: return@let null
            active - (if (l.id == current && ours || own?.let { (id, until) -> id == l.id && clock() < until } == true) 1 else 0) < (a.maxConnections ?: return@let null)
        }
    } catch (_: XtreamException) { null }

    companion object {
        const val ALL_BUSY = "Alle Zugänge sind gerade belegt. Beende die Wiedergabe auf einem anderen Gerät und versuche es dann nochmal."
        /** So lange zählt ein geschlossener Stream beim Anbieter oft noch mit. */
        private const val GHOST = 12_000L
        private const val COOLDOWN = 60_000L
    }
}

fun switching(from: String, to: String) = if (from == to) "Verbinde neu …" else "$from ist belegt. Weiter über $to …"

/** Wer beim Schauen eingeschlafen ist, belegt sonst die ganze Nacht einen Zugang. */
class StillThere(private val on: () -> Boolean, private val clock: () -> Long = ::sinceBoot) {
    private var touchedAt = clock()
    private var episodes = 0
    private var askedAt = 0L
    private val _asking = kotlinx.coroutines.flow.MutableStateFlow(false)
    val asking: kotlinx.coroutines.flow.StateFlow<Boolean> get() = _asking

    /** Jemand hat etwas gedrückt oder angetippt. */
    fun touch() { touchedAt = clock(); episodes = 0; _asking.value = false }
    /** Jede Taste und jede Mausbewegung zählt, ausser die Frage steht schon da: Dann soll man in Ruhe antworten können. */
    fun active() { if (!_asking.value) touch() }
    /** Eine Folge begann von selbst. */
    fun nextEpisode() { episodes++ }

    /** @param watching es läuft etwas auf diesem Gerät, und kein Schlummer-Timer kümmert sich darum  @return true = keine Antwort, beenden */
    fun tick(watching: Boolean, live: Boolean): Boolean {
        val now = clock()
        if (!watching || !on()) { if (_asking.value) touch(); return false }
        if (_asking.value) return (now - askedAt > WAIT).also { if (it) touch() }
        if (now - touchedAt > (if (live) LONG else HOUR) && (live || episodes >= EPISODES)) { askedAt = now; _asking.value = true }
        return false
    }

    companion object {
        const val WAIT = 3 * 60_000L
        private const val HOUR = 60 * 60_000L
        const val LONG = 4 * HOUR
        const val EPISODES = 4
    }
}
