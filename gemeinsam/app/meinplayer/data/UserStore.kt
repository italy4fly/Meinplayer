package app.meinplayer.data

import app.meinplayer.core.replace
import app.meinplayer.core.CategoryRule
import app.meinplayer.core.ChannelView
import app.meinplayer.core.KidsAccess
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import app.meinplayer.BuildConfig
import java.util.UUID

private val phone = if (BuildConfig.REMOTE) "die Fernbedienung" else "dieses Gerät"

@Serializable
enum class CastMode(val label: String, val description: String) {
    AUTO("Automatisch", "Direkt, und wenn das nicht klappt, über $phone"),
    DIRECT("Direkt", "Der Fernseher holt den Stream selbst; $phone darf aus sein"),
    PHONE("Über $phone", "Hilft, wenn der Fernseher den Stream nicht direkt abspielt"),
}

@Serializable
data class Settings(
    val castMode: CastMode = CastMode.AUTO,
    val hideAdult: Boolean = true,
    val autoNext: Boolean = true,
    val haptics: Boolean = true,
    val intro: Boolean = true,
)

@Serializable
data class Progress(
    val positionMs: Long,
    val durationMs: Long,
    val updatedAt: Long,
    // Nur bei Folgen: genug, um ohne Netz "Weiterschauen" anzuzeigen und direkt zu starten.
    val seriesId: Int? = null,
    val season: Int? = null,
    val episode: Int? = null,
    val title: String? = null,
    val extension: String? = null,
) {
    val fraction: Float get() = if (durationMs <= 0) 0f else (positionMs.toFloat() / durationMs).coerceIn(0f, 1f)
    val finished: Boolean get() = durationMs > 0 && positionMs >= durationMs * 0.94
}

@Serializable
data class UserData(
    val favorites: List<String> = emptyList(),
    val recentChannels: List<String> = emptyList(),
    val progress: Map<String, Progress> = emptyMap(),
    val rules: Map<String, CategoryRule> = emptyMap(),
    /** Vom Nutzer gewählte Qualität pro Sender (Stream-ID). */
    val variants: Map<String, Int> = emptyMap(),
    /** Aus "Weiterschauen" entfernte Serien mit Zeitpunkt; wer weiterschaut, sieht sie dort wieder. */
    val hiddenSeries: Map<Int, Long> = emptyMap(),
    val settings: Settings = Settings(),
    /** Was wann live lief – daraus entsteht "Schaust du oft um diese Zeit". */
    val views: List<ChannelView> = emptyList(),
    /** "Nicht mehr vorschlagen". */
    val dismissed: List<String> = emptyList(),
)

/** Ein selbst gestaltetes Gesicht. Die Zahlen zeigen auf die Möglichkeiten in [app.meinplayer.ui.Part]; neue kommen immer hinten dazu. */
@Serializable
data class Look(val figure: Int = 0, val skin: Int = 1, val hair: Int = 0, val hairColor: Int = 2, val face: Int = 0, val extra: Int = 0)

@Serializable
data class Profile(
    val id: String,
    val name: String,
    val color: Int = 0,
    val child: Boolean = false,
    val data: UserData = UserData(),
    val access: KidsAccess = KidsAccess(),
    /** Ohne eigenen Avatar steht der Anfangsbuchstabe da. */
    val look: Look? = null,
    val marks: Marks = Marks(),
)

@Serializable
data class PinHash(val salt: String, val hash: String)

/** Ein Google-Gerät im WLAN. @param audioOnly Lautsprecher ohne Bild */
@Serializable
data class Tv(val id: String, val name: String, val model: String? = null, val audioOnly: Boolean = false, val host: String? = null)

/** Direkter Draht für Lautstärke und Ein/Aus: zum Samsung-Fernseher selbst oder zu Google TV. */
@Serializable
data class TvControl(val kind: Kind, val id: String, val name: String, val host: String, val mac: String? = null, val token: String? = null) {
    enum class Kind { SAMSUNG, GOOGLE_TV }
}

/** Alle Profile dieses Handys. Kategorien und Übertragungsweg gelten für alle, der Rest gehört zum Profil. */
@Serializable
data class Family(
    val version: Int = 2,
    val activeId: String,
    val profiles: List<Profile>,
    val rules: Map<String, CategoryRule> = emptyMap(),
    val castMode: CastMode = CastMode.AUTO,
    val pin: PinHash? = null,
    val pinFails: Int = 0,
    /** Der Hinweis auf die Profile wurde gesehen oder ist überflüssig. */
    val introSeen: Boolean = false,
    /** Logo und Klang beim Start. Gilt für das Gerät, denn sie kommen, bevor jemand sein Profil wählt. */
    val intro: Boolean = true,
    /** Fernbedienung: der eingestellte Fernseher. */
    val tv: Tv? = null,
    /** Fernbedienung: Die Frage nach dem automatischen Start wurde beantwortet. */
    val startAsked: Boolean = false,
    /** Fernbedienung: Wie man aus Google Home zurückkommt, ist erklärt. */
    val returnShown: Boolean = false,
    /** Fernbedienung: Die Frage, ob Android sie auch im Akkubetrieb erreichbar lässt, wurde beantwortet. */
    val reachAsked: Boolean = false,
    /** Zu jedem Cast-Gerät, womit sich dort Ton und Strom schalten lassen. */
    val controls: Map<String, TvControl> = emptyMap(),
    val controlAsked: Boolean = false,
    /** Fernseher: 4K von selbst wählen, wenn ein Sender es anbietet. */
    val uhd: Boolean = false,
    /** Fernseher: Bildwechsel des Fernsehers an die Sendung anpassen, damit Schwenks nicht ruckeln. */
    val matchRate: Boolean = true,
    /** Fernseher: Ton selbst entschlüsseln statt ihn als Dolby weiterzureichen. Kein Surround, dafür an jedem Gerät zu hören. */
    val plainSound: Boolean = false,
    /** Nach vier Stunden ohne Tastendruck nachfragen, ob noch jemand zuschaut. */
    val stillThere: Boolean = true,
    /** Andere eigene Geräte dürfen sehen, was hier läuft. Gilt nur für dieses Gerät. */
    val tellOthers: Boolean = true,
    /** Der Hinweis auf dieses Ablaufdatum wurde weggetippt. */
    val expirySeen: Long = 0,
    /** Fernseher: Steht im Wohnzimmer, also braucht auch das Öffnen eines Erwachsenen-Profils die PIN. */
    val lockAdults: Boolean = true,
    /** Handy, Fold und Tablet: beim Öffnen und nach einer längeren Pause fragen, wer schaut. Gilt nur für dieses Gerät. */
    val askWho: Boolean = false,
    /** Gelöschte Profile mit Zeitpunkt, damit kein anderes Gerät sie zurückbringt. */
    val removed: Map<String, Long> = emptyMap(),
    val ruleMarks: Map<String, Long> = emptyMap(),
    val pinMark: Long = 0,
    /** Schlüssel der gekoppelten Geräte. Steht bei den Profilen: Geht die Datei samt allen älteren Ständen kaputt, endet auch der Abgleich, statt leere Profile zu verteilen. */
    val link: String? = null,
) {
    val active: Profile get() = profiles.firstOrNull { it.id == activeId } ?: profiles.first()
    val children: List<Profile> get() = profiles.filter { it.child }

    /** So sieht das aktive Profil seine Daten. */
    internal fun view(): UserData = active.let { p ->
        p.data.copy(rules = rules, settings = p.data.settings.copy(castMode = castMode, intro = intro, hideAdult = p.child || p.data.settings.hideAdult))
    }

    internal fun with(d: UserData): Family {
        val saved = copy(intro = d.settings.intro, profiles = profiles.map { if (it.id == active.id) it.copy(data = d.copy(rules = emptyMap())) else it })
        return if (active.child) saved else saved.copy(rules = d.rules, castMode = d.settings.castMode)
    }

    companion object {
        const val DEFAULT_NAME = "Ich"
        const val MAX_PROFILES = 6

        internal fun of(old: UserData) =
            newId().let { id -> Family(activeId = id, profiles = listOf(Profile(id, DEFAULT_NAME)), rules = old.rules, castMode = old.settings.castMode).with(old) }

        /** Auf jedem Handy anders: Daran erkennt die App, ob das auf dem Fernseher von hier kommt. */
        internal fun newId() = "p" + UUID.randomUUID().toString().take(8)
    }
}

object Keys {
    fun live(key: String) = "live:$key"
    fun movie(id: Int) = "movie:$id"
    fun series(id: Int) = "series:$id"
    fun episode(id: Int) = "episode:$id"
}

@OptIn(FlowPreview::class)
class UserStore(
    dir: File, scope: CoroutineScope, private val clock: () -> Long = System::currentTimeMillis,
    /** Nur Tests tauschen das aus. */
    private val reader: (File) -> String = { it.readText() },
) {
    private val file = File(dir, "family.json")
    /** Ältere Stände, der jüngste zuerst: Eine einzige beschädigte Datei darf nicht Profile, Favoriten, PIN und Kopplung kosten. */
    private val older = (1..GENERATIONS).map { File("${file.path}.$it") }
    /** Stand vor den Profilen; wird einmal übernommen und bleibt als Sicherung liegen. */
    private val oldFile = File(dir, "user.json")
    /** Liegt da, solange ein Kind die App benutzt: Ist die Datei daneben kaputt, darf das nichts öffnen. Darin steht, welches Kind. */
    private val childMarker = File(dir, "child-active")
    private val json = Json { ignoreUnknownKeys = true; coerceInputValues = true }
    /** Zu wem es nach dem Besuch der Eltern zurückgeht, siehe [visiting]. */
    @Volatile private var visited: String? = null
    private var visits = false

    /** Eigene Sperre fürs Schreiben: Die Oberfläche soll nie auf den Speicher warten. */
    private val fileLock = Any()

    /** Wann zuletzt ein älterer Stand abgelegt wurde; null = seit dem Start noch nicht, der nächste gesicherte Stand kommt dazu. */
    private var copiedAt: Long? = null

    private val _family = MutableStateFlow(read())
    val family: StateFlow<Family> = _family.asStateFlow()
    private val _data = MutableStateFlow(_family.value.view())
    /** Die Daten des aktiven Profils. */
    val data: StateFlow<UserData> = _data.asStateFlow()
    val active: Profile get() = _family.value.active

    /** Beim Koppeln und Trennen bekommen Profile neue Kennungen (alt zu neu). Was nur auf diesem Gerät dazu gehört, muss mitgehen. */
    var renamed: (Map<String, String>) -> Unit = { }

    private var settled = _family.value.settled()

    init {
        if (!file.exists()) write() // die eben vergebene Kennung muss den Neustart überleben
        _family.drop(1).debounce(400).onEach { guarded { withContext(Dispatchers.IO) { write() } } }.launchIn(scope)
    }

    @Synchronized
    private fun set(marked: Boolean = true, change: (Family) -> Family) {
        val old = _family.value
        val next = change(old).let { if (marked) it.stamped(old, System.currentTimeMillis()) else it }
        _family.value = next
        _data.value = next.view()
    }

    fun update(change: (UserData) -> UserData) = set { it.with(change(it.view())) }

    /** Für alles, was ein Kind nicht durch schnelles Beenden der App rückgängig machen können soll. */
    private fun commit(marked: Boolean = true, change: (Family) -> Family) { set(marked, change); write() }

    /** Sofort sichern – aufrufen, bevor das System den Prozess beenden könnte. */
    fun flush() = write()

    fun toggleFavorite(key: String) = update {
        it.copy(favorites = if (key in it.favorites) it.favorites - key else listOf(key) + it.favorites)
    }

    fun addRecent(channelKey: String) = update {
        it.copy(recentChannels = (listOf(channelKey) + (it.recentChannels - channelKey)).take(20))
    }

    /** Wird während des Schauens laufend aufgerufen: dieselbe Sitzung wird ersetzt, nicht doppelt gezählt. */
    fun addView(view: ChannelView) = update { d ->
        d.copy(views = (listOf(view) + d.views.filterNot { it.key == view.key && it.startedAt == view.startedAt }).take(500))
    }

    fun saveProgress(key: String, progress: Progress) = update { d ->
        val all = d.progress + (key to progress)
        d.copy(progress = if (all.size <= 600) all else all.entries.sortedByDescending { it.value.updatedAt }.take(500).associate { it.toPair() })
    }

    fun clearProgress(key: String) = set { f ->
        val now = maxOf(System.currentTimeMillis(), f.active.data.progress[key]?.updatedAt ?: 0)
        f.copy(profiles = f.profiles.map { p -> if (p.id == f.active.id) p.copy(data = p.data.copy(progress = p.data.progress - key), marks = p.marks.copy(cleared = p.marks.cleared + (key to now))) else p })
    }

    fun hideSeries(id: Int) = update { d ->
        // Geht die Uhr des Geräts vor, auf dem geschaut wurde, liegt die Stelle in der Zukunft.
        d.copy(hiddenSeries = d.hiddenSeries + (id to maxOf(System.currentTimeMillis(), d.progress.values.filter { it.seriesId == id }.maxOfOrNull { it.updatedAt } ?: 0)))
    }

    fun dismiss(key: String) = update { it.copy(dismissed = (listOf(key) + it.dismissed).distinct().take(300)) }

    fun settings(change: (Settings) -> Settings) = update { it.copy(settings = change(it.settings)) }

    // ---- Familie ----

    /** Nicht direkt aufrufen, sondern über [app.meinplayer.Graph.switchProfile]: Vorher muss die Wiedergabe enden. */
    fun activate(id: String) { visited = active.id.takeIf { visits }; visits = false; commit { f -> activate(f, id) } }
    private fun activate(f: Family, id: String): Family {
        if (f.profiles.none { it.id == id }) return f
        // Woanders gelöschte Profile gehen, sobald sie niemand mehr benutzt.
        val left = f.profiles.filter { it.id == id || it.id !in f.removed }
        return f.copy(activeId = id, profiles = left, pin = f.pin.takeIf { left.any { it.child } })
    }

    /**
     * Vor dem Wechsel aufrufen, wenn Eltern nur kurz aus dem Kinderprofil heraus etwas einstellen („Für Eltern“).
     * Endet die App dabei, etwa weil Android Platz braucht, gehört sie beim nächsten Start wieder dem Kind. Der nächste Wechsel beendet den Besuch.
     */
    fun visiting() { visits = active.child }

    fun addProfile(name: String, color: Int, child: Boolean, look: Look? = null): String {
        val id = Family.newId()
        val profile = Profile(id, name, color, child, UserData(settings = Settings(autoNext = !child)), look = look)
        commit { it.copy(profiles = it.profiles + profile, introSeen = true) }
        return id
    }

    fun editProfile(id: String, change: (Profile) -> Profile) = commit { f -> f.copy(profiles = f.profiles.map { if (it.id == id) change(it) else it }) }

    /** Das aktive Profil bleibt immer bestehen; ohne Kind wird auch die PIN nicht mehr gebraucht. */
    fun removeProfile(id: String) = commit { f ->
        if (id == f.active.id) return@commit f
        val left = f.profiles.filter { it.id != id }
        f.copy(profiles = left, pin = f.pin.takeIf { left.any { it.child } })
    }

    fun setPin(pin: PinHash) = commit { it.copy(pin = pin, pinFails = 0) }
    fun setPinFails(count: Int) = commit { it.copy(pinFails = count) }
    fun setTv(tv: Tv) = commit { it.copy(tv = tv) }
    fun setControl(tvId: String, control: TvControl?) = commit { it.copy(controls = if (control == null) it.controls - tvId else it.controls + (tvId to control)) }
    fun controlAsked() = commit { it.copy(controlAsked = true) }
    fun startAsked() = commit { it.copy(startAsked = true) }
    fun returnShown() = commit { it.copy(returnShown = true) }
    fun reachAsked() = commit { it.copy(reachAsked = true) }
    /** Was am Fernseher für alle Profile gilt. */
    fun bigScreen(uhd: Boolean = family.value.uhd, matchRate: Boolean = family.value.matchRate, lockAdults: Boolean = family.value.lockAdults, plainSound: Boolean = family.value.plainSound) =
        commit { it.copy(uhd = uhd, matchRate = matchRate, lockAdults = lockAdults, plainSound = plainSound) }
    fun stillThere(on: Boolean) = commit { it.copy(stillThere = on) }
    fun askWho(on: Boolean) = commit { it.copy(askWho = on) }
    fun tellOthers(on: Boolean) = commit { it.copy(tellOthers = on) }
    fun expirySeen(at: Long) = commit { it.copy(expirySeen = at) }
    fun introSeen() = commit { it.copy(introSeen = true) }

    // ---- Abgleich mit den anderen Geräten ----

    /** Führt den Stand eines anderen Geräts mit diesem zusammen. */
    fun merge(other: Shared) {
        val before = _family.value
        if (merge(before.shared(), other).digest() == before.shared().digest()) return
        set(false) { it.with(merge(it.shared(), other)) }
    }

    /** Beendet den Abgleich. Was andere gelöscht haben und hier noch in Gebrauch ist, gehört ab jetzt nur diesem Gerät. */
    fun unlink() = commit(false) { f ->
        val ids = f.profiles.associate { it.id to if (it.id in f.removed) Family.newId() else it.id }
        renamed(ids)
        f.copy(link = null, activeId = ids.getValue(f.active.id), profiles = f.profiles.map { it.copy(id = ids.getValue(it.id)) })
    }

    /**
     * Beim ersten Koppeln: Profile derselben Person bekommen dieselbe Kennung, dann erst lässt sich zusammenführen.
     * Name, Avatar, Freigaben und PIN kommen vom anderen Gerät, gesammelt wird von beiden.
     * @param same eigene Kennung zu der auf dem anderen Gerät
     */
    fun join(key: String, other: Shared, same: Map<String, String>) = commit(false) { f ->
        // Stände aus älteren Versionen haben keine Zeitpunkte. Was die anderen schon teilen, geht trotzdem vor.
        val theirs = other.copy(profiles = other.profiles.map { it.first(1) }, pinMark = if (other.pin != null) maxOf(other.pinMark, 1) else other.pinMark)
        val names = other.profiles.mapTo(HashSet()) { it.name }
        // Wer hier ein eigenes Profil behält, behält es wirklich: auch wenn die anderen es früher gelöscht haben, und nicht unter demselben Namen wie jemand anderes.
        val ids = f.profiles.associate { p -> p.id to (same[p.id] ?: if (p.id in other.removed) Family.newId() else p.id) }
        renamed(ids)
        val renamed = f.copy(
            link = key, activeId = ids.getValue(f.active.id), pinMark = if (other.pin != null) 0 else f.pinMark,
            profiles = f.profiles.map { p ->
                val id = ids.getValue(p.id)
                if (p.id in same) p.copy(id = id, marks = p.marks.copy(settings = 0, look = 0, access = 0))
                else p.copy(id = id, name = if (p.name in names) (2..99).map { "${p.name.take(11)} $it" }.first { it !in names } else p.name).also { names += it.name }.first(1)
            },
            // Was dieses Gerät früher einmal gelöscht hat, geht die anderen nichts an.
            removed = f.removed.filterKeys { id -> other.profiles.none { it.id == id } },
        )
        renamed.with(merge(renamed.shared(), theirs))
    }

    /** Vor dem ersten Teilen: Was hier steht, gilt mehr als das eines neu dazukommenden Geräts. */
    fun lead(key: String) = commit(false) { f ->
        val now = System.currentTimeMillis()
        f.copy(link = key, profiles = f.profiles.map { it.first(1) }, pinMark = if (f.pin != null && f.pinMark == 0L) now else f.pinMark)
    }

    // ---- Datei ----

    private fun read(): Family = load().first()

    private fun parse(f: File): Family? = try { json.decodeFromString<Family>(f.readPatiently(reader)).takeIf { it.profiles.isNotEmpty() } } catch (_: Exception) { null }

    private fun load(): Family {
        // Bei vollem Speicher ließ sich der Wechsel ins Kinderprofil nicht sichern, die leere Markierung schon.
        parse(file)?.let { return if (childMarker.exists() && !it.active.child) lockedTo(it) else it }
        if (file.exists()) runCatching { file.replace(File(file.path + ".defekt")) }
        // Aus einem älteren Stand entsteht nicht gleich wieder ein älterer: Das verdrängte nur die übrigen.
        copiedAt = clock()
        val saved = older.firstNotNullOfOrNull(::parse) ?: Family.of(try { json.decodeFromString<UserData>(oldFile.readText()) } catch (_: Exception) { UserData() })
        // Im Zweifel zu: notfalls ein leeres Kinderprofil, das nur mit dem Passwort des TV-Zugangs zu verlassen ist.
        return if (childMarker.exists()) lockedTo(saved) else saved
    }

    private fun lockedTo(f: Family): Family {
        val last = runCatching { childMarker.readText() }.getOrDefault("")
        val kid = f.children.firstOrNull { it.id == last } ?: f.active.takeIf { it.child } ?: f.children.firstOrNull() ?: Profile("kind", "Kind", 1, child = true)
        return f.copy(profiles = if (kid in f.profiles) f.profiles else f.profiles + kid, activeId = kid.id)
    }

    private fun write() = synchronized(fileLock) {
        val family = _family.value
        if (family.active.child) try { childMarker.createNewFile(); childMarker.writeText(family.active.id) } catch (_: java.io.IOException) { }
        try {
            val bytes = json.encodeToString(family).toByteArray()
            file.writeSafely(bytes)
            if (!family.active.child && family.children.none { it.id == visited }) childMarker.delete()
            keep(family, bytes)
        } catch (_: java.io.IOException) {
            // Speicher voll: Die App läuft weiter, nur ohne Merken.
        }
    }

    /** Was aus einem älteren Stand nie zurückkommen darf: gelöschte Profile, eine alte PIN, frühere Freigaben, eine beendete Kopplung. */
    private fun Family.settled() = listOf(profiles.associate { it.id to (it.child to it.access) }, removed.keys, pin, link, lockAdults, askWho)

    /** Legt den eben gesicherten Stand zusätzlich als älteren ab: einmal je Start und danach einmal am Tag. */
    private fun keep(family: Family, bytes: ByteArray) {
        val now = clock()
        val next = family.settled()
        // Nach einer bewussten Änderung zählen die bisherigen nicht mehr. Sonst holte ein Dateifehler zurück, was jemand gelöscht oder gesperrt hat.
        val anew = next != settled
        if (!anew && copiedAt.let { it != null && now - it in 0 until DAY }) return
        older.first().writeSafely(bytes) {
            if (anew) older.forEach { it.delete() } else for (n in older.lastIndex downTo 1) if (older[n - 1].exists()) older[n - 1].replace(older[n])
        }
        copiedAt = now
        settled = next
    }

    private companion object {
        const val GENERATIONS = 3
        const val DAY = 86_400_000L
    }
}
