package app.meinplayer.data

import app.meinplayer.core.HomeLink
import app.meinplayer.core.replace
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.io.IOException
import java.util.UUID
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/** @param bases je Kind und Spiel der Stand, von dem die Datei des Spiels auf diesem Gerät ausgeht. Bleibt hier. */
@Serializable
private data class Sheet(val me: String, val book: Spielbuch = Spielbuch(), val bases: Map<String, Map<String, Head>> = emptyMap())

/**
 * Hält das [Spielbuch] und die Texte der Spielstände dazu: `spielbuch.json` und `spielbuch/<Prüfsumme>.txt`.
 * Geändert wird sofort im Speicher und nebenher auf dem Datenträger, darum darf es auch der Hauptfaden tun. Die Texte kommen immer vor dem Buch, das sie nennt.
 * @param log bekommt nie Namen oder Inhalte
 */
class SpielbuchStore(dir: File, private val log: (String) -> Unit) {
    private val file = File(dir, "spielbuch.json")
    private val texts = File(dir, "spielbuch")
    private val json = Json { ignoreUnknownKeys = true }
    /** So steht es auf dem Datenträger; null = noch gar nicht. */
    private var written: Sheet? = null
    @Volatile private var sheet: Sheet = load()
    /** Kennung dieses Geräts im Spielbuch. Sie gehört zur selben Datei: Geht das Buch verloren, zählt dieses Gerät als neues, und seine Zähler beginnen nicht unter altem Namen von vorn. */
    val me: String = sheet.me
    private val _book = MutableStateFlow(sheet.book)
    val book: StateFlow<Spielbuch> = _book.asStateFlow()
    /** Noch nicht gesicherte Texte. Einer, den das Buch nie nennt, bleibt nur hier. */
    private val pending = HashMap<String, ByteArray>()
    @Volatile private var user: UserStore? = null

    /** Vor jedem Austausch: Spielstände ablegen und die gespielte Zeit eintragen. Läuft nie auf dem Hauptfaden. */
    @Volatile var before: () -> Unit = { }

    private val disk = Any()
    private val queued = AtomicBoolean()
    private val writer = ThreadPoolExecutor(1, 1, 10, TimeUnit.SECONDS, LinkedBlockingQueue()) { Thread(it, "Spielbuch").apply { isDaemon = true } }.apply { allowCoreThreadTimeOut(true) }

    init { if (written == null) save() }

    private fun load(): Sheet {
        val new = { Sheet(UUID.randomUUID().toString().take(12)) }
        if (!file.exists()) return new()
        val s = try { json.decodeFromString<Sheet>(file.readPatiently()) } catch (e: Exception) {
            if (e !is IOException && e !is IllegalArgumentException) throw e
            log("Spielbuch unlesbar: ${e.javaClass.simpleName}")
            runCatching { file.replace(File(file.path + ".defekt")) }
            return new()
        }
        // Fehlt ein Text, steht sein Stand hier nicht mehr. So holt ihn der nächste Abgleich von einem Gerät, das ihn noch hat.
        return s.copy(book = s.book.tidy().only { exists(it.sha) }).also { written = it }
    }

    private fun at(sha: String) = File(texts, "$sha.txt")
    /** Die Prüfsumme kommt auch von anderen Geräten und wird hier zum Dateinamen. */
    private fun exists(sha: String) = sha.length == 64 && sha.all { it in '0'..'9' || it in 'a'..'f' } && at(sha).exists()
    private fun Sheet.texts() = book.texts().also { all -> bases.values.forEach { b -> b.values.mapTo(all) { it.sha } } }

    @Synchronized
    private fun set(next: Sheet) { if (next == sheet) return; sheet = next; _book.value = next.book; save() }

    /** Ohne Umweg über die Platte. [edit] kann bei jedem Aufruf ein anderes Buch vorfinden: Der Abgleich ändert es auch. */
    @Synchronized
    fun change(edit: (Spielbuch) -> Spielbuch) = set(sheet.copy(book = edit(sheet.book).tidy()))

    /** Wovon die Datei dieses Spiels hier ausgeht; null = von keinem Stand im Buch. Ihr Text bleibt da, auch wenn das Buch ihn nicht mehr nennt. */
    fun base(kid: String, game: String): Head? = sheet.bases[kid]?.get(game)
    @Synchronized
    fun base(kid: String, game: String, head: Head?) {
        val games = (sheet.bases[kid].orEmpty()).let { if (head == null) it - game else it + (game to head) }
        set(sheet.copy(bases = if (games.isEmpty()) sheet.bases - kid else sheet.bases + (kid to games)))
    }

    /** Einen grösseren Stand bekämen die anderen Geräte nie. Er gehört darum gar nicht erst ins Buch. */
    fun fits(text: String) = text.toByteArray().size <= MOST

    /** @return die Prüfsumme (SHA-256), unter der [text] ihn wiederfindet. Gesichert wird er, sobald das Buch oder [base] ihn nennt. */
    fun put(text: String): String {
        val bytes = text.toByteArray()
        return HomeLink.digest(bytes).also { sha -> synchronized(this) { if (sha !in sheet.texts() || !at(sha).exists()) pending[sha] = bytes } }
    }
    fun text(sha: String): String? = bytes(sha)?.let { String(it) }

    internal fun bytes(sha: String): ByteArray? {
        synchronized(this) { pending[sha] }?.let { return it }
        val b = try { if (exists(sha)) at(sha).readBytes() else null } catch (_: IOException) { return null }
        if (b != null && HomeLink.digest(b) == sha) return b
        // Beschädigt oder weg: Auch dieser Stand kommt von einem anderen Gerät zurück, falls es ihn hat.
        if (b != null) at(sha).delete()
        synchronized(this) { if (sha !in pending && !exists(sha)) set(sheet.copy(book = sheet.book.only { it.sha != sha })) }
        return null
    }

    /** Ein neuer Zeitpunkt, jünger als der bekannte, auch wenn die Uhr eines Geräts falsch geht. */
    fun later(known: Long?): Long = maxOf(System.currentTimeMillis(), (known ?: 0) + 1)

    // ---- Profile ----

    /** Geht mit, wenn Profile neue Kennungen bekommen oder verschwinden. */
    fun follow(user: UserStore, scope: CoroutineScope) {
        this.user = user
        val others = user.renamed
        user.renamed = { ids -> others(ids); rename(ids) }
        // Die anderen Geräte nähmen sonst für ein neues Profil die Vibration dessen, der dort gerade schaut. Jede spätere Änderung geht vor.
        user.created = { p -> if (!p.child) change { b -> b.copy(people = b.people + (p.id to Personal(Timed(p.data.settings.haptics, 1)))) } }
        scope.launch { user.family.map { it.removed.keys to it.activeId }.distinctUntilChanged().collect { guarded { clean() } } }
    }

    /** Gelöscht ist nur, was als gelöscht vermerkt ist. Ein Profil, das hier bloss fehlt, sagt nichts. */
    private fun gone() = user?.family?.value?.removed?.keys.orEmpty()

    /** Das offene Profil behält alles bis zum Wechsel, auch wenn es woanders gelöscht wurde. */
    private fun clean() {
        val f = user?.family?.value ?: return
        val gone = f.removed.keys - f.activeId
        synchronized(this) { set(sheet.copy(book = sheet.book.without(gone), bases = sheet.bases - gone)) }
    }
    private fun Spielbuch.without(ids: Set<String>) = copy(kids = kids - ids, people = people - ids)

    @Synchronized
    private fun rename(ids: Map<String, String>) {
        fun <T> Map<String, T>.moved(put: (String, T) -> Spielbuch) = entries.map { (id, v) -> put(ids[id] ?: id, v) }
        val b = sheet.book
        // Wird aus zwei Profilen eines, kommt auch hier alles zusammen.
        val book = (b.kids.moved { id, k -> Spielbuch(kids = mapOf(id to k)) } + b.people.moved { id, p -> Spielbuch(people = mapOf(id to p)) }).fold(Spielbuch(), ::merge)
        set(sheet.copy(book = book, bases = sheet.bases.entries.groupBy({ ids[it.key] ?: it.key }, { it.value }).mapValues { (_, all) -> all.reduce { x, y -> y + x } }))
    }

    /** Vor dem Verbinden: Was die Eltern auf den anderen Geräten eingestellt haben, geht für diese Profile vor. Spielstände und Spielzeit kommen zusammen. */
    internal fun guest(ids: Set<String>) = change { b ->
        fun <T> Timed<T>.first() = copy(mark = 0)
        fun <T> Map<String, Timed<T>>.first() = mapValues { it.value.first() }
        b.copy(
            kids = b.kids.mapValues { (id, k) -> if (id !in ids) k else k.copy(limit = k.limit?.first(), shown = k.shown.first(), counts = k.counts.first(), radio = k.radio?.first(), stations = k.stations.first(), lastStation = k.lastStation?.first(), ten = null) },
            people = b.people.mapValues { (id, p) -> if (id !in ids) p else p.copy(haptics = p.haptics?.first()) },
        )
    }

    /** Der Abgleich ist beendet: Was auf den anderen Geräten gespielt wurde, zählt hier nicht mehr. */
    internal fun alone() = change { b -> b.copy(kids = b.kids.mapValues { (_, k) -> k.copy(used = k.used.filterKeys { it == me }) }) }

    // ---- Austausch ----

    private val asking = Any()

    /** Was die anderen Geräte sehen. Erst gesichert, dann gezeigt: Nach einem Absturz begänne sonst ein Zähler, den sie schon kennen, noch einmal. */
    internal fun shared(): Spielbuch {
        synchronized(asking) { try { before() } catch (e: RuntimeException) { log("Spielbuch vor dem Abgleich: ${e.javaClass.simpleName}") } }
        flush()
        return synchronized(this) { sheet.book.without(gone()).only { size(it.sha) <= MOST } }.tidy()
    }
    private fun size(sha: String) = pending[sha]?.size?.toLong() ?: at(sha).length()

    /** @param got alle Texte, die hier noch fehlten, schon geprüft */
    @Synchronized
    internal fun take(other: Spielbuch, got: Map<String, ByteArray>) {
        val next = merge(sheet.book, other.without(gone())).only { it.sha in got || it.sha in pending || exists(it.sha) }
        val needed = next.texts()
        got.forEach { (sha, b) -> if (sha in needed) pending[sha] = b }
        set(sheet.copy(book = next))
    }

    // ---- Datei ----

    private fun save() { if (queued.compareAndSet(false, true)) writer.execute { queued.set(false); flush() } }

    /** Sofort sichern, etwa bevor das System den Prozess beenden könnte. */
    fun flush() = synchronized(disk) {
        val (now, fresh) = synchronized(this) { val all = sheet.texts(); sheet to pending.filterKeys { it in all } }
        if (now === written && fresh.isEmpty()) return@synchronized
        try {
            texts.mkdirs()
            fresh.forEach { (sha, b) -> at(sha).writeSafely(b) }
            if (now !== written) file.writeSafely(json.encodeToString(now).toByteArray())
        } catch (e: IOException) {
            // Speicher voll: Die App läuft weiter, die nächste Änderung versucht es wieder.
            log("Spielbuch nicht gesichert: ${e.javaClass.simpleName}")
            return@synchronized
        }
        written = now
        synchronized(this) {
            fresh.keys.forEach(pending::remove)
            // Aufgeräumt wird erst jetzt: Auch die Fassung auf dem Datenträger nennt diese Texte nicht mehr.
            val used = sheet.texts() + now.texts()
            texts.listFiles().orEmpty().filter { it.name.removeSuffix(".tmp").removeSuffix(".txt") !in used }.forEach { it.delete() }
        }
    }

    internal companion object { /** Bytes je Text. */ const val MOST = 1_000_000 }
}
