package app.meinplayer.spielen

import app.meinplayer.data.KidBook
import app.meinplayer.data.Spielbuch
import app.meinplayer.data.SpielbuchStore
import app.meinplayer.data.Ten
import app.meinplayer.data.Timed
import app.meinplayer.data.Used
import app.meinplayer.data.kid
import app.meinplayer.spiel.Time
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient
import kotlinx.serialization.json.Json
import java.io.File
import java.time.Instant
import java.time.ZoneId
import kotlin.concurrent.thread
import kotlin.math.roundToInt

/**
 * Wie lange ein Kind heute gespielt hat und darf.
 * @param limit Minuten am Tag, [ALL] = uneingeschränkt, 0 = in diesem Profil gibt es kein „Spielen“
 * @param used nur auf diesem Gerät
 * @param cap „Heute noch 10 Minuten“: Bis zu diesem Stand von [used] geht es heute, egal was sonst gilt
 * @param said das Ende ist schon angekündigt
 * @param hidden Spiele, die dieses Kind nicht sieht
 * @param free Spiele, die keine Spielzeit verbrauchen und darum auch nie schlafen gehen
 * @param ten von welchem [Ten.mark] die Zugabe stammt, 0 = von diesem Gerät allein  @param base so viel war hier schon gespielt, als sie ankam
 * @param apart was heute auf den anderen Geräten gespielt wurde  @param since davon das seit der Zugabe
 */
@Serializable
data class Allotment(val limit: Int = START, val day: Long = 0, val used: Long = 0, val cap: Long? = null, val said: Boolean = false, val hidden: Set<String> = emptySet(), val free: Set<String> = emptySet(),
                     val ten: Long = 0, val base: Long = 0, @Transient val apart: Long = 0, @Transient val since: Long = 0) {
    val left get() = if (limit == 0) 0 else (if (cap != null) cap - used - since else limit * MINUTE - used - apart).coerceAtLeast(0)
    /** Wegen einer halben Minute fängt niemand mehr an: Kaum hätte das Kind gebaut, würde es schon Abend. */
    val over get() = left < MINUTE

    companion object { const val START = 20; const val MINUTE = 60_000L; const val STEP = 10; const val MOST = 240
        /** Uneingeschränkt sind einfach alle Minuten eines Tages: So braucht keine Rechnung einen Sonderfall. */
        const val ALL = 24 * 60
        /** Der Regler hat hinter 240 Minuten eine kleine Lücke, damit niemand aus Versehen „Uneingeschränkt“ trifft. */
        const val SPAN = MOST / STEP + 3
        fun at(place: Float) = if (place > SPAN - 1.5f) ALL else (place.roundToInt() * STEP).coerceIn(0, MOST)
        fun place(limit: Int) = if (limit > MOST) SPAN.toFloat() else limit / STEP.toFloat()
        /** Eine Stufe weiter mit der Fernbedienung. Frühere Werte wie 45 liegen zwischen zwei Stufen. */
        fun next(limit: Int, up: Boolean) = when {
            up -> if (limit >= MOST) ALL else limit / STEP * STEP + STEP
            limit > MOST -> MOST
            else -> ((limit - 1) / STEP * STEP).coerceAtLeast(0)
        }
    }
}

/**
 * @param at wann es war, als das Gerät seit [elapsed] Millisekunden lief, und zwar nach dem Einschalten Nummer [boot]  @param away Kinder, für die es „Spielen“ nur auf diesem Gerät nicht gibt
 * @param form 0 = aus der Zeit, als jedes Gerät für sich zählte  @param ask Kinder, bei denen die Eltern noch nicht gesehen haben, dass die Zeit nun für alle Geräte zusammen gilt
 * @param late davon jene, bei denen „Passt“ auf einem anderen Gerät kam, das die Zeit von hier noch nicht kannte: Hier sehen die Eltern es noch einmal
 * @param far was die anderen Geräte melden; steht im Spielbuch und darum nicht in dieser Datei
 */
@Serializable
internal data class Book(val kids: Map<String, Allotment> = emptyMap(), val at: Long = 0, val elapsed: Long = 0, val boot: Int = -1, val zone: String = "UTC", val away: Set<String> = emptySet(),
                         val form: Int = 0, val ask: Set<String> = emptySet(), val late: Set<String> = emptySet(), @Transient val far: Map<String, List<Used>> = emptyMap())

/**
 * Die Spielzeit je Kind, für alle Spiele und alle verbundenen Geräte zusammen. Ein neuer Tag beginnt um 4 Uhr früh.
 * Gezählt wird hier nur, was auf diesem Gerät gespielt wird. Was die Eltern wollen und was anderswo gespielt wurde, kommt aus dem Spielbuch ([hear]) und bleibt hier als Letztes gültig, auch wenn das Spielbuch verloren geht.
 * Welcher Tag ist, sagt die gestellte Uhr nur einmal nach dem Einschalten. Danach zählt das Gerät selbst weiter: Wer die Uhr vorstellt, bekommt darum keinen neuen Tag.
 * Kennt das Gerät die Zeit aus dem Netz, gilt immer die: An ihr kann niemand drehen, auch nicht mit einem Neustart, und eine beim Einschalten falsche Uhr am Fernseher heilt von selbst.
 * @param net die Zeit aus dem Netz, null solange sie niemand weiss
 * @param store null = dieses Gerät ganz für sich
 * @param aside erledigt das regelmässige Speichern neben dem Spiel her
 */
class GameTime(private val file: File, private val wall: () -> Long, private val elapsed: () -> Long, boot: Int, zone: ZoneId, private val net: () -> Long? = { null }, private val store: SpielbuchStore? = null, private val aside: (() -> Unit) -> Unit = { thread(name = "Spielzeit", isDaemon = true, block = it) }) {
    private val json = Json { ignoreUnknownKeys = true }
    private val _book = MutableStateFlow(read())
    internal val book: StateFlow<Book> = _book.asStateFlow()
    @Volatile private var unsaved = 0L

    init {
        val b = _book.value
        // Eine leere Batterie stellt manche Geräte auf ein Datum von früher. Dann gilt die Uhr, sobald sie wieder stimmt.
        if (b.boot != boot || elapsed() < b.elapsed || b.at < SANE) {
            _book.value = b.copy(at = wall(), elapsed = elapsed(), boot = boot, zone = zone.id)
            // Sofort festhalten: Sonst fragte jeder Neustart der App die gestellte Uhr noch einmal, bis wieder jemand spielt.
            aside(::flush)
        }
    }

    private fun read() = try { json.decodeFromString<Book>(file.readText()) } catch (_: java.io.IOException) { Book() } catch (_: IllegalArgumentException) { Book() }

    private fun now(b: Book) = net()?.takeIf { it >= SANE } ?: if (b.at < SANE) wall() else b.at + elapsed() - b.elapsed
    private fun day(b: Book) = Instant.ofEpochMilli(now(b)).atZone(ZoneId.of(b.zone)).minusHours(4).toLocalDate().toEpochDay()

    fun of(kid: String): Allotment = today(_book.value, kid)
    private fun today(b: Book, kid: String): Allotment {
        val k = b.kids[kid] ?: Allotment(); val day = day(b)
        val now = if (day > k.day) k.copy(day = day, used = 0, cap = null, said = false, ten = 0, base = 0)
        // Ging die Uhr vorher falsch, liegt der gemerkte Tag in der Zukunft. Neue Zeit gibt es dafür nicht, aber morgen wieder.
        else k.copy(day = day)
        // Auch morgen zählt mit: Geht die Uhr eines Geräts ein wenig vor, ist sein Tag schon der nächste.
        val far = b.far[kid].orEmpty().filter { it.day == day || it.day == day + 1 }
        return now.copy(apart = far.sumOf { it.ms }, since = if (now.ten == 0L) 0 else far.filter { it.ten == now.ten }.sumOf { (it.ms - it.base).coerceAtLeast(0) })
    }

    /** Geändert wird nur auf dem Hauptfaden. Er wartet nie auf das Speichern, das nur liest. */
    private fun change(kid: String, by: (Allotment) -> Allotment): Allotment {
        val b = _book.value; val next = by(today(b, kid))
        _book.value = b.copy(kids = b.kids + (kid to next))
        return next
    }

    /** Das Kind öffnet ein Spiel. Lag der gemerkte Tag wegen einer falschen Uhr in der Zukunft, gilt ab jetzt der heutige: Sonst bliebe der Hafen zu, bis die Zukunft da ist. */
    fun enter(kid: String) = change(kid) { it }

    /** So viel wurde gerade gespielt. Angekündigt wird das Ende genau einmal. */
    fun spend(kid: String, ms: Long): Time {
        var soon = false
        val k = change(kid) { k -> k.copy(used = k.used + ms).let { if (!it.said && it.left in 1..SOON) { soon = true; it.copy(said = true) } else it } }
        unsaved += ms
        // Neben dem Spiel her, damit kein Bild stockt. Ein Absturz verschenkt so höchstens zehn Sekunden.
        if (unsaved >= 10_000) { unsaved = 0; aside(::flush) }
        return if (k.left == 0L) Time.OVER else if (soon) Time.SOON else Time.ENOUGH
    }

    /** Die Ankündigung konnte gerade nicht dastehen. Sie kommt wieder, auch in einem anderen Spiel oder nach einem Neustart. */
    fun later(kid: String) { change(kid) { it.copy(said = false) } }

    // ---- Was die Eltern entscheiden, gilt auf allen Geräten ----

    private fun tell(kid: String, edit: (KidBook) -> KidBook) { store?.change { it.kid(kid, edit) } }
    /** Jünger als alles, was bisher zur Zeit entschieden wurde: Eine neue Grenze beendet die Zugabe, eine Zugabe geht der Grenze vor. */
    private fun mark(kid: String) = store?.run { val k = book.value.kid(kid); later(maxOf(k.limit?.mark ?: 0, k.ten?.mark ?: 0)) } ?: 0

    fun limit(kid: String, minutes: Int) {
        val mark = mark(kid)
        change(kid) { it.copy(limit = minutes, cap = null, said = false) }
        _book.value = _book.value.let { it.copy(ask = it.ask - kid) }
        tell(kid) { it.copy(limit = Timed(minutes, mark)) }
        flush()
    }
    fun tenMore(kid: String) {
        val mark = mark(kid)
        val day = change(kid) { it.more(mark) }.day
        tell(kid) { it.copy(ten = Ten(mark, day)) }
        flush()
    }
    private fun Allotment.more(mark: Long) = copy(cap = used + 10 * Allotment.MINUTE, said = false, ten = mark, base = used)

    fun show(kid: String, game: String, on: Boolean) {
        change(kid) { it.copy(hidden = if (on) it.hidden - game else it.hidden + game) }
        tell(kid) { it.copy(shown = it.shown + (game to Timed(on, store!!.later(it.shown[game]?.mark)))) }
        flush()
    }
    fun count(kid: String, game: String, on: Boolean) {
        change(kid) { it.copy(free = if (on) it.free - game else it.free + game) }
        tell(kid) { it.copy(counts = it.counts + (game to Timed(on, store!!.later(it.counts[game]?.mark)))) }
        flush()
    }

    /** „Passt“: Danach fragt auch kein anderes Gerät mehr, ausser es brachte eine andere Zeit mit, siehe [hear]. Alles, was jemand wirklich eingestellt hat, ist jünger und gilt weiter. */
    fun agree(kid: String) {
        val limit = of(kid).limit
        _book.value = _book.value.let { it.copy(ask = it.ask - kid) }
        tell(kid) { k -> if ((k.limit?.mark ?: 0) > OLD) k else k.copy(limit = Timed(limit, OLD + 1)) }
        flush()
    }

    // ---- Spielbuch ----

    /**
     * Einmal beim Start: Was im Spielbuch fehlt, kommt aus dieser Datei. Das ist so nach dem Update auf 4.8, und wenn das Spielbuch verloren ging.
     * Der früheste Zeitpunkt sorgt dafür, dass jede echte Entscheidung auf einem anderen Gerät vorgeht. Was noch ist wie am Anfang, sagt nichts darüber, was die Eltern wollen.
     */
    fun enrol(kids: Set<String>) {
        val b = _book.value
        if (b.form == 0) {
            // „Aus“ galt bisher nur hier. Für alle Geräte zusammen nähme es dem Kind das Spielen auch dort weg, wo es darf.
            val off = b.kids.filterValues { it.limit == 0 }.keys
            _book.value = b.copy(form = 1, away = b.away + off, ask = b.kids.keys.intersect(kids), kids = b.kids.mapValues { (id, k) -> if (id in off) k.copy(limit = Allotment.START) else k })
        }
        for ((id, a) in _book.value.kids) if (id in kids) tell(id) { k ->
            k.copy(
                limit = k.limit ?: Timed(a.limit, OLD).takeIf { a.limit != Allotment.START },
                shown = a.hidden.associateWith { Timed(false, OLD) } + k.shown, counts = a.free.associateWith { Timed(false, OLD) } + k.counts,
            )
        }
        if (_book.value != b) flush()
    }

    /** Das Spielbuch hat sich geändert, meist weil sich ein anderes Gerät gemeldet hat. Nur auf dem Hauptfaden. @param kids Profile, die es hier gibt */
    fun hear(book: Spielbuch, kids: Set<String>) {
        val b = _book.value; val day = day(b)
        val next = HashMap(b.kids)
        for ((id, k) in book.kids) if (id in kids) {
            val old = b.kids[id] ?: Allotment()
            var a = old.copy(limit = k.limit?.value ?: old.limit, hidden = old.hidden.with(k.shown), free = old.free.with(k.counts))
            if (a.limit != old.limit) a = a.copy(said = false)
            val ten = k.ten?.takeIf { it.mark > (k.limit?.mark ?: 0) && it.day == day }
            if (ten != null && ten.mark != old.ten) a = today(b.copy(kids = mapOf(id to a)), id).more(ten.mark)
            else if (ten == null && old.ten > 0) a = a.copy(cap = null, ten = 0, base = 0)
            if (a != old) next[id] = a
        }
        val far = book.kids.filterKeys { it in kids }.mapValues { (_, k) -> (k.used - store?.me.orEmpty()).values.toList() }.filterValues { it.isNotEmpty() }
        // Ein „Passt“ wusste nichts von einer Zeit, die es hier ändert. Was die Eltern seither wirklich eingestellt haben, gilt dagegen ohne weitere Frage.
        val agreed = b.ask.filterTo(HashSet()) { book.kids[it]?.limit?.mark == OLD + 1 }
        val late = agreed.filterTo(HashSet()) { id -> id in b.late || b.kids[id]?.limit.let { it != null && it != Allotment.START && it != book.kids[id]?.limit?.value } }
        val ask = b.ask.filterTo(HashSet()) { it in late || (book.kids[it]?.limit?.mark ?: 0) <= OLD }
        if (next == b.kids && far == b.far && ask == b.ask && late == b.late) return
        _book.value = b.copy(kids = next, far = far, ask = ask, late = late)
        // Was die anderen gespielt haben, steht im Spielbuch und muss hier nicht noch einmal gesichert werden.
        if (next != b.kids || ask != b.ask) aside(::flush)
    }
    private fun Set<String>.with(rules: Map<String, Timed<Boolean>>) = this - rules.filterValues { it.value }.keys + rules.filterValues { !it.value }.keys

    /** Trägt ein, was hier gespielt wurde. Liest nur, darum darf es jeder Faden. */
    fun report(kids: Set<String>) {
        val store = store ?: return; val b = _book.value
        for (id in b.kids.keys) if (id in kids) store.change { book ->
            val a = today(b, id); val was = book.kids[id]?.used?.get(store.me); val now = Used(was?.n ?: 0, a.day, a.used, a.ten, a.base)
            if (now == was || was == null && a.used == 0L && a.ten == 0L) book else book.kid(id) { it.copy(used = it.used + (store.me to now.copy(n = now.n + 1))) }
        }
    }

    /** „Spielen auf diesem Gerät“. Gilt nur hier und geht nie zu den anderen Geräten. */
    fun here(kid: String) = kid !in _book.value.away
    fun here(kid: String, on: Boolean) { val b = _book.value; _book.value = b.copy(away = if (on) b.away - kid else b.away + kid); flush() }

    /** Das Profil gibt es nicht mehr. */
    fun forget(kid: String) { val b = _book.value; if (kid in b.kids || kid in b.away) { _book.value = b.copy(kids = b.kids - kid, away = b.away - kid, ask = b.ask - kid); flush() } }

    /** Beim Koppeln bekommen Profile neue Kennungen. Hatten beide schon gespielt, zählt der grössere Verbrauch. */
    fun rename(ids: Map<String, String>) {
        val b = _book.value
        val kids = b.kids.entries.groupBy({ ids[it.key] ?: it.key }, { it.value }).mapValues { (_, all) -> all.maxWith(compareBy({ it.day }, { it.used })) }
        val away = b.away.mapTo(HashSet()) { ids[it] ?: it }
        if (kids != b.kids || away != b.away) { _book.value = b.copy(kids = kids, away = away, ask = b.ask.mapTo(HashSet()) { ids[it] ?: it }, late = b.late.mapTo(HashSet()) { ids[it] ?: it }); flush() }
    }

    @Synchronized
    fun flush() {
        unsaved = 0
        val part = File(file.path + ".neu")
        try {
            file.parentFile?.mkdirs()
            // Erst wirklich auf dem Speicher, dann umbenannt: Zieht jemand den Stecker, bleibt der alte Stand heil.
            part.outputStream().use { it.write(json.encodeToString(Book.serializer(), _book.value).toByteArray()); it.fd.sync() }
            if (!part.renameTo(file)) part.copyTo(file, overwrite = true)
        } catch (_: java.io.IOException) { }
    }

    companion object {
        /** Zeitpunkt für alles, was vor 4.8 eingestellt wurde. */
        const val OLD = 1L
        /** So früh wird angekündigt, dass bald Feierabend ist. */
        const val SOON = 3 * Allotment.MINUTE
        /** Der 1. Dezember 2026. Früher gab es kein „Spielen“. */
        const val SANE = 1_796_083_200_000L
    }
}
