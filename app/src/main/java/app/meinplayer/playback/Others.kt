package app.meinplayer.playback

import app.meinplayer.core.Device
import app.meinplayer.core.HomeLink
import app.meinplayer.core.Program
import app.meinplayer.core.XtreamException
import app.meinplayer.data.Ask
import app.meinplayer.data.Elsewhere
import app.meinplayer.data.Handover
import app.meinplayer.data.Now
import app.meinplayer.data.Reply
import app.meinplayer.data.Repository
import app.meinplayer.data.Sync
import app.meinplayer.data.UserStore
import app.meinplayer.data.Watch
import app.meinplayer.data.line
import app.meinplayer.sinceBoot
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.UUID

/**
 * „Wer schaut gerade?“ Sagt den eigenen Geräten, was hier läuft, fragt sie danach und lässt eine Wiedergabe von einem zum anderen wandern.
 * Alles hier läuft auf dem Hauptfaden, gesprochen wird daneben. Was jemand schaut, steht nie im Protokoll.
 * @param place wo es weitergeht, wenn hier jemand übernimmt: „dem Handy“
 */
class Others(
    private val sync: Sync, private val user: UserStore, private val repository: Repository, private val player: PlaybackController, private val scope: CoroutineScope, private val place: String,
) : Watch {
    private val _seen = MutableStateFlow<List<Elsewhere>>(emptyList())
    /** Wo gerade etwas läuft, nach der letzten Antwort. */
    val seen: StateFlow<List<Elsewhere>> = _seen.asStateFlow()
    private val _taking = MutableStateFlow<String?>(null)
    /** Dieses Gerät macht gerade Platz. */
    val taking: StateFlow<String?> = _taking.asStateFlow()
    /** @param about was hier laufen sollte; null, wenn von der Startseite aus gefragt wurde. Sonst stünde die Meldung später bei einem anderen Titel. */
    data class Trouble(val text: String, val about: String?)
    private val _trouble = MutableStateFlow<Trouble?>(null)
    /** Warum das Übernehmen nicht ging. */
    val trouble: StateFlow<Trouble?> = _trouble.asStateFlow()

    /** Was hier lief, bis jemand auf einem anderen Gerät übernahm. @param item null, wenn es von hier aus nicht zurückzuholen ist */
    data class Handed(val by: String, val place: String, val item: Playable?, val position: Long)
    private val _handed = MutableStateFlow<Handed?>(null)
    val handed: StateFlow<Handed?> = _handed.asStateFlow()

    /** Lädt dieses Gerät gerade, belegt auch das einen Zugang. Es steht nirgends auf einer Startseite; nur wer nicht schauen kann, weil alles belegt ist, sieht dort „Dort läuft gerade etwas“ und kann übernehmen. */
    var downloads: app.meinplayer.downloads.Downloads? = null

    private var job: Job? = null
    /** Zählt, was eine noch laufende Frage überholt: Ein langsames Gerät soll nicht zurückbringen, was eben übernommen wurde. */
    private var round = 0
    /** Nur wer eine Wiedergabe gezeigt bekam, kann sie benennen. */
    private val salt = UUID.randomUUID().toString()
    /** Zuletzt übergeben und wann: Kam unsere Antwort nicht an, fragt das andere Gerät noch einmal. */
    private var last: Pair<Now, Long>? = null

    init { player.state.map { it.item != null }.distinctUntilChanged().filter { it }.onEach { _handed.value = null }.launchIn(scope) }

    // ---- Antworten ----

    override suspend fun answer(ask: Ask, from: Device): Reply = withContext(Dispatchers.Main.immediate) {
        val now = now(ask.child)
        val before = last?.takeIf { (n, at) -> n.token == ask.stop && now?.token != n.token && sinceBoot() - at < REPEAT_MS }?.first
        when {
            ask.stop == null -> Reply(now = now)
            // Ein Kind beendet nichts und erfährt auch nicht, was eben noch lief.
            ask.child -> Reply(now = now)
            before != null -> Reply(now = before, done = true)
            // Entschieden wurde über etwas anderes: Hier läuft es weiter.
            now == null || now.token != ask.stop -> Reply(now = now)
            now.token == downloading()?.token -> { last = now to sinceBoot(); downloads?.cede(); Reply(now = now, done = true) }
            else -> { last = now to sinceBoot(); stepAside(ask, from); Reply(now = now, done = true) }
        }
    }

    /** Hier ist Schluss. Die Stelle ist gemerkt und gesichert, bevor das andere Gerät die Antwort bekommt. */
    private suspend fun stepAside(ask: Ask, from: Device) {
        val s = player.state.value
        if (s.item == null) return player.showOut(Guest.Leave.ELSEWHERE)
        // Ein Kind nimmt niemandem etwas weg, auch nicht zurück.
        _handed.value = Handed(from.id, ask.place.line().ifEmpty { "„${short(from.name)}“" }, s.item?.takeIf { it !is Playable.External && !user.active.child }, s.positionMs)
        // „Schaust du noch?“ wäre jetzt die falsche Frage.
        player.still.touch()
        player.stop()
        withContext(Dispatchers.IO) { user.flush() }
    }

    private fun downloading(): Now? = downloads?.line?.takeIf { !player.streaming }?.let { Now(HomeLink.digest("$salt Download $it".toByteArray()).take(16), line = it) }

    private fun now(child: Boolean): Now? = downloading() ?: playing(child)

    private fun playing(child: Boolean): Now? {
        val s = player.state.value
        val item = s.item ?: return driving()
        if (s.status == Status.ERROR || s.status == Status.ENDED || s.status == Status.IDLE) return null
        val streaming = player.streaming
        val profile = user.active
        val bare = Now(
            HomeLink.digest("$salt ${profile.id} ${item.key} ${item.title}".toByteArray()).take(16), live = item.isLive, paused = s.status == Status.PAUSED,
            streaming = streaming, line = player.line.takeIf { streaming },
        )
        // Was Erwachsene schauen, erfährt ein Kinderprofil gar nicht erst.
        if (!user.family.value.tellOthers || child && !profile.child || item is Playable.External && item.private) return bare
        val secs = System.currentTimeMillis() / 1000
        return bare.copy(
            title = item.title, detail = when (item) { is Playable.Live -> repository.knownPrograms(item.channel)?.firstOrNull { secs in it.start until it.end }?.title; is Playable.Film -> null; else -> item.subtitle }.orEmpty(),
            key = if (item is Playable.External) "" else item.key, series = (item as? Playable.Show)?.series?.id ?: 0,
            start = (item as? Playable.CatchUp)?.program?.start ?: 0, end = (item as? Playable.CatchUp)?.program?.end ?: 0, serverStart = (item as? Playable.CatchUp)?.program?.serverStart,
            position = if (item.isLive) 0 else s.positionMs, on = s.device,
        )
    }

    /** Im Auto: Es belegt den Zugang, mehr erfährt niemand. */
    private fun driving(): Now? = player.guest.value?.takeIf { it.streaming }?.let { Now(HomeLink.digest("$salt Auto ${it.item.key}".toByteArray()).take(16), live = it.item.isLive, streaming = true, line = player.line) }

    // ---- Fragen ----

    /** @param seek gründlicher, wenn jemand auf die Antwort wartet */
    suspend fun look(seek: Boolean = false) {
        val profile = user.active
        val mine = ++round
        val list = sync.elsewhere(profile.child, seek)
        // Während ein Gerät Platz macht, soll seine Zeile nicht unter dem Finger wechseln.
        if (mine == round && user.active.id == profile.id && user.active.child == profile.child && _taking.value == null) _seen.value = list.filter { !profile.child || knows(it.now) }
    }

    fun forget() { round++; _seen.value = emptyList(); _handed.value = null; _trouble.value = null }
    fun dismiss() { _handed.value = null }
    fun told() { _trouble.value = null }

    /**
     * Gibt es das auch hier? Nur dann steht der Titel da und lässt sich übernehmen: Was dieses Profil ausgeblendet hat, soll nicht auf diesem Weg erscheinen.
     * Bei einem anderen Anbieter gehört dieselbe Nummer zu einem anderen Film, darum zählt auch der Name.
     */
    fun knows(now: Now): Boolean {
        val lib = repository.library.value?.takeIf { it.profileId == user.active.id } ?: return false
        val id = now.key.substringAfter(':')
        return when (now.key.substringBefore(':')) {
            "live" -> lib.channelByKey[id].let { it != null && player.blocked(Playable.Live(it, it.variants.first(), emptyList())) == null }
            "catchup" -> lib.channelByKey[id.substringBeforeLast(':')].let { it?.archive != null && player.blocked(Playable.CatchUp(it, program(now))) == null }
            "movie" -> id.toIntOrNull()?.let(lib.movieById::get).let { it != null && it.name == now.title && player.blocked(Playable.Film(it)) == null }
            // Ob eine Serie freigegeben ist, entscheidet die Liste selbst; die Folge steht erst nach dem Laden fest.
            "episode" -> lib.seriesById[now.series]?.name == now.title
            else -> false
        }
    }

    private fun program(now: Now) = Program(now.title, "", now.start, now.end, now.serverStart, true)

    private suspend fun find(now: Now): Playable? {
        if (!knows(now)) return null
        val lib = repository.library.value ?: return null
        val id = now.key.substringAfter(':')
        return when (now.key.substringBefore(':')) {
            "live" -> lib.channelByKey[id]?.let { player.live(it) }
            "catchup" -> lib.channelByKey[id.substringBeforeLast(':')]?.let { Playable.CatchUp(it, program(now)) }
            "movie" -> id.toIntOrNull()?.let(lib.movieById::get)?.let { Playable.Film(it) }
            else -> lib.seriesById[now.series]?.let { series ->
                val all = try { repository.seriesDetails(series.id)?.episodes } catch (_: XtreamException) { null }.orEmpty()
                all.firstOrNull { it.id.toString() == id }?.let { Playable.Show(series, it, all) }
            }
        }
    }

    // ---- Übernehmen ----

    /** Erst nach einer Bestätigung aufrufen. @param wanted was hier laufen soll; null = dasselbe wie dort, an derselben Stelle */
    fun take(e: Elsewhere, wanted: Playable? = null) {
        if (job?.isActive == true || user.active.child) return
        _trouble.value = null
        _taking.value = e.id
        val profile = user.active.id
        val before = player.state.value.item?.key
        fun fail(text: String) { _trouble.value = Trouble(text, wanted?.key) }
        // Wer inzwischen geschlossen oder etwas anderes gewählt hat, will das hier nicht mehr.
        fun still() = user.active.id == profile && !user.active.child && player.state.value.let { now ->
            if (wanted != null) now.item?.key == wanted.key && now.status == Status.ERROR else now.item == null || now.item.key == before
        }
        job = scope.launch { try {
            // Zuerst muss feststehen, dass es hier auch läuft: Sonst hätte am Ende niemand mehr ein Bild.
            val item = wanted ?: find(e.now)
            if (item == null || player.blocked(item) != null) return@launch fail("Das lässt sich hier gerade nicht abspielen.")
            // Die Folgen einer Serie zu laden kann dauern. Dort soll niemand umsonst aufhören.
            if (!still()) return@launch
            when (val r = sync.handOver(e.id, e.now.token, place)) {
                Handover.Silent -> fail("„${short(e.name)}“ antwortet nicht. Ist es dort schon aus, versuche es nochmal. Sonst beende es dort von Hand.")
                is Handover.Changed -> {
                    fail("Auf „${short(e.name)}“ läuft inzwischen etwas anderes.")
                    _seen.update { all -> all.map { if (it.id == e.id) it.copy(now = r.now) else it } }
                }
                is Handover.Free -> {
                    _seen.update { all -> all.filter { it.id != e.id } }
                    if (!there() || !still()) return@launch
                    val there = r.now ?: e.now
                    // Ein, zwei Sekunden früher, damit niemand den Anschluss verliert.
                    val at = if (item.isLive) 0 else if (there.key == item.key) (there.position - 2_000).coerceAtLeast(0) else if (item.key == before) player.state.value.positionMs else 0
                    player.playInstead(item, at, there.line)
                }
            }
        } finally { round++; _taking.value = null } }
    }

    /** Hier lief es, bis jemand übernahm, und hier soll es wieder laufen. */
    fun back() {
        val h = _handed.value ?: return
        val item = h.item ?: return dismiss()
        if (job?.isActive == true || user.active.child) return
        _taking.value = h.by
        val profile = user.active.id
        job = scope.launch { try {
            val other = sync.elsewhere(seek = true).firstOrNull { it.id == h.by }
            // Wer die Meldung inzwischen weggedrückt hat, will auch dort nichts beenden.
            if (user.active.id != profile || _handed.value !== h) return@launch
            val then = (other?.let { sync.handOver(h.by, it.now.token, place) } as? Handover.Free)?.let { it.now ?: other.now }
            // Antwortet es nicht mehr, ist vielleicht trotzdem ein Zugang frei. Sonst sagt der Player, woran es liegt.
            if (!there() || user.active.id != profile || _handed.value !== h) return@launch
            player.playInstead(item, if (item.isLive) 0 else if (then?.key == item.key) (then.position - 2_000).coerceAtLeast(0) else h.position, then?.line)
        } finally { round++; _taking.value = null } }
    }

    /** Beim Klappen ist die App einen Moment lang weg. Bleibt sie es, soll im Hintergrund nichts von selbst loslaufen. */
    private suspend fun there() = withTimeoutOrNull(3_000) { while (!sync.seen) delay(100); true } == true

    companion object {
        private const val REPEAT_MS = 20_000L

        /** „Fernseher (Wohnzimmer)“ heisst für alle im Haus einfach „Wohnzimmer“. */
        fun short(name: String) = name.line().let { n -> n.substringAfter('(', "").removeSuffix(")").trim().ifEmpty { n } }
    }
}
