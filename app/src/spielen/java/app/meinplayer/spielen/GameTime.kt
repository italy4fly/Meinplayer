package app.meinplayer.spielen

import app.meinplayer.spiel.Time
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.time.Instant
import java.time.ZoneId
import kotlin.concurrent.thread
import kotlin.math.roundToInt

/**
 * Wie lange ein Kind heute gespielt hat und darf.
 * @param limit Minuten am Tag, [ALL] = uneingeschränkt, 0 = in diesem Profil gibt es kein „Spielen“
 * @param cap „Heute noch 10 Minuten“: Bis zu diesem Stand von [used] geht es heute, egal was sonst gilt
 * @param said das Ende ist schon angekündigt
 * @param hidden Spiele, die dieses Kind nicht sieht
 * @param free Spiele, die keine Spielzeit verbrauchen und darum auch nie schlafen gehen
 */
@Serializable
data class Allotment(val limit: Int = START, val day: Long = 0, val used: Long = 0, val cap: Long? = null, val said: Boolean = false, val hidden: Set<String> = emptySet(), val free: Set<String> = emptySet()) {
    val left get() = if (limit == 0) 0 else ((cap ?: (limit * MINUTE)) - used).coerceAtLeast(0)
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

/** @param at wann es war, als das Gerät seit [elapsed] Millisekunden lief, und zwar nach dem Einschalten Nummer [boot]  @param away Kinder, für die es „Spielen“ nur auf diesem Gerät nicht gibt */
@Serializable
internal data class Book(val kids: Map<String, Allotment> = emptyMap(), val at: Long = 0, val elapsed: Long = 0, val boot: Int = -1, val zone: String = "UTC", val away: Set<String> = emptySet())

/**
 * Die Spielzeit je Kind, nur für dieses Gerät und für alle Spiele zusammen. Ein neuer Tag beginnt um 4 Uhr früh.
 * Welcher Tag ist, sagt die gestellte Uhr nur einmal nach dem Einschalten. Danach zählt das Gerät selbst weiter: Wer die Uhr vorstellt, bekommt darum keinen neuen Tag.
 * Kennt das Gerät die Zeit aus dem Netz, gilt immer die: An ihr kann niemand drehen, auch nicht mit einem Neustart, und eine beim Einschalten falsche Uhr am Fernseher heilt von selbst.
 * @param net die Zeit aus dem Netz, null solange sie niemand weiss
 * @param aside erledigt das regelmässige Speichern neben dem Spiel her
 */
class GameTime(private val file: File, private val wall: () -> Long, private val elapsed: () -> Long, boot: Int, zone: ZoneId, private val net: () -> Long? = { null }, private val aside: (() -> Unit) -> Unit = { thread(name = "Spielzeit", isDaemon = true, block = it) }) {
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
        return if (day > k.day) k.copy(day = day, used = 0, cap = null, said = false)
        // Ging die Uhr vorher falsch, liegt der gemerkte Tag in der Zukunft. Neue Zeit gibt es dafür nicht, aber morgen wieder.
        else k.copy(day = day)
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

    fun limit(kid: String, minutes: Int) { change(kid) { it.copy(limit = minutes, cap = null, said = false) }; flush() }
    fun tenMore(kid: String) { change(kid) { it.copy(cap = it.used + 10 * Allotment.MINUTE, said = false) }; flush() }

    fun show(kid: String, game: String, on: Boolean) { change(kid) { it.copy(hidden = if (on) it.hidden - game else it.hidden + game) }; flush() }
    fun count(kid: String, game: String, on: Boolean) { change(kid) { it.copy(free = if (on) it.free - game else it.free + game) }; flush() }

    /** „Spielen auf diesem Gerät“. Gilt nur hier und geht nie zu den anderen Geräten. */
    fun here(kid: String) = kid !in _book.value.away
    fun here(kid: String, on: Boolean) { val b = _book.value; _book.value = b.copy(away = if (on) b.away - kid else b.away + kid); flush() }

    /** Das Profil gibt es nicht mehr. */
    fun forget(kid: String) { val b = _book.value; if (kid in b.kids || kid in b.away) { _book.value = b.copy(kids = b.kids - kid, away = b.away - kid); flush() } }

    /** Beim Koppeln bekommen Profile neue Kennungen. Hatten beide schon gespielt, zählt der grössere Verbrauch. */
    fun rename(ids: Map<String, String>) {
        val b = _book.value
        val kids = b.kids.entries.groupBy({ ids[it.key] ?: it.key }, { it.value }).mapValues { (_, all) -> all.maxWith(compareBy({ it.day }, { it.used })) }
        val away = b.away.mapTo(HashSet()) { ids[it] ?: it }
        if (kids != b.kids || away != b.away) { _book.value = b.copy(kids = kids, away = away); flush() }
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
        /** So früh wird angekündigt, dass bald Feierabend ist. */
        const val SOON = 3 * Allotment.MINUTE
        /** Der 1. Dezember 2026. Früher gab es kein „Spielen“. */
        const val SANE = 1_796_083_200_000L
    }
}
