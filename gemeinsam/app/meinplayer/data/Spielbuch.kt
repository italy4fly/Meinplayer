package app.meinplayer.data

import app.meinplayer.core.HomeLink
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.util.UUID

// Das Spielbuch: Spielstände, Spielzeit, Kinderradio und was sonst seit 4.8 auf allen Geräten gleich ist.
// Es reist für sich, neben den Profilen: Ältere Geräte liessen neue Felder bei den Profilen fallen und glichen sich dann ohne Ende ab.

/** @param mark wann zuletzt geändert, siehe [SpielbuchStore.later]. Der jüngere Wert gilt, bei Gleichstand der strengere. */
@Serializable
data class Timed<T>(val value: T, val mark: Long)

/** @param kids nach der Kennung des Kinderprofils  @param people nach der Kennung eines Erwachsenen-Profils */
@Serializable
data class Spielbuch(val kids: Map<String, KidBook> = emptyMap(), val people: Map<String, Personal> = emptyMap())

/**
 * Alles rund ums Spielen eines Kindes. Spiele und Sender, die dieses Gerät nicht kennt, bleiben stehen und gehen weiter.
 * @param limit Minuten am Tag  @param shown je Spiel: zu sehen?  @param counts je Spiel: verbraucht es Spielzeit?
 * @param used je Gerät, wie viel dort gespielt wurde; der Schlüssel ist [SpielbuchStore.me]
 * @param ten „Heute noch 10 Minuten“
 * @param saves je Spiel
 */
@Serializable
data class KidBook(
    val limit: Timed<Int>? = null, val shown: Map<String, Timed<Boolean>> = emptyMap(), val counts: Map<String, Timed<Boolean>> = emptyMap(),
    val radio: Timed<Boolean>? = null, val stations: Map<String, Timed<Boolean>> = emptyMap(), val lastStation: Timed<String>? = null,
    val used: Map<String, Used> = emptyMap(), val ten: Ten? = null, val saves: Map<String, Shelf> = emptyMap(),
)

/**
 * Was auf einem Gerät gespielt wurde. Nur dieses Gerät schreibt es.
 * @param n zählt jede Änderung; die höchste Zahl gilt, nicht der jüngste Tag: So heilt ein falsches Datum von selbst
 * @param ten von welchem [Ten.mark] dieses Gerät weiss  @param base so viel war dort schon gespielt, als es davon erfuhr
 */
@Serializable
data class Used(val n: Long, val day: Long, val ms: Long, val ten: Long = 0, val base: Long = 0)

@Serializable
data class Ten(val mark: Long, val day: Long)

/**
 * Ein Spielstand, wie er im Regal steht. Der Text dazu liegt für sich, siehe [SpielbuchStore.text].
 * @param id einmalig, auch wenn derselbe Stand zurückgeholt und wieder weggelegt wird
 * @param vv je Gerät ([SpielbuchStore.me]), wie weit es daran gebaut hat, und dazu eine eigene Kennung für den Anfang: Was neu begonnen wurde, enthält nichts Früheres, auch nicht vom selben Gerät. Enthält ein Stand den anderen, ersetzt er ihn; sonst wurde getrennt gebaut.
 * @param by Name des Geräts, auf dem er entstand, etwa „Fernseher (Google TV)“
 * @param form Fassung des Spiels, das ihn schrieb. Eine unbekannte wird aufgehoben und weitergegeben, aber nie geöffnet.
 * @param line was darin steckt. Schreibt das Gerät, das den Stand gemacht hat: Nicht jedes kennt jedes Spiel.
 * @param run bleibt beim Weiterbauen gleich und wechselt, wenn jemand von vorn beginnt, wählt oder zurückholt
 * @param pick die letzte Wahl der Eltern, aus der er kommt
 */
@Serializable
data class Head(val id: String, val vv: Map<String, Long>, val sha: String, val at: Long, val by: String, val form: Int, val line: String, val run: String = "", val pick: Pick? = null)

/**
 * Was die Eltern gewählt haben. Damit gilt die Wahl auch für das, was daran schon weitergebaut war, ohne dass ihr Gerät davon wusste, siehe [followed].
 * @param run, vv vom gewählten Stand vor der Wahl  @param all so weit war danach der neue: Die anderen zur Wahl stecken darin
 */
@Serializable
data class Pick(val run: String, val vv: Map<String, Long>, val all: Map<String, Long>)

/** @param heads mehr als einer: getrennt gebaut, die Eltern wählen  @param aside aufgehoben  @param dropped endgültig gelöscht, mit Zeitpunkt */
@Serializable
data class Shelf(val heads: List<Head> = emptyList(), val aside: List<Head> = emptyList(), val dropped: Map<String, Long> = emptyMap())

/** Nur für Erwachsene. @param searches zuletzt Gesuchtes mit Zeitpunkt  @param cleared alles bis dahin ist vergessen */
@Serializable
data class Personal(val haptics: Timed<Boolean>? = null, val searches: Map<String, Long> = emptyMap(), val cleared: Long = 0)

/** Eindeutige Form: Haben zwei Geräte dasselbe, kommt Byte für Byte dasselbe heraus. */
internal fun Spielbuch.bytes() = json.encodeToString(tidy()).toByteArray()
internal fun Spielbuch.digest() = HomeLink.digest(bytes())
internal fun spielbuch(bytes: ByteArray): Spielbuch = json.decodeFromString(String(bytes))
private val json = Json { ignoreUnknownKeys = true }

// ---- Zusammenführen ----
// Hängt nie von der Uhr ab, auch nicht davon, wer zuerst fragt: Sonst glichen sich zwei Geräte ohne Ende ab.

private const val SEARCHES = 6

fun merge(a: Spielbuch, b: Spielbuch): Spielbuch = Spielbuch(both(a.kids, b.kids, ::merge), both(a.people, b.people, ::merge)).tidy()

/** Was nur eine Seite kennt, bleibt: Etwas Fehlendes gewinnt nie. */
private fun <V : Any> both(a: Map<String, V>, b: Map<String, V>, pick: (V, V) -> V): Map<String, V> =
    (a.keys + b.keys).associateWith { val x = a[it]; val y = b[it]; if (x == null) y!! else if (y == null) x else pick(x, y) }
private fun <V : Any> either(a: V?, b: V?, pick: (V, V) -> V): V? = if (a == null) b else if (b == null) a else pick(a, b)

/** @param ease je kleiner, desto strenger; entscheidet bei Gleichstand */
private fun <T, C : Comparable<C>> newer(ease: (T) -> C) = { a: Timed<T>, b: Timed<T> -> if (a.mark != b.mark) (if (a.mark > b.mark) a else b) else if (ease(a.value) <= ease(b.value)) a else b }
private val off = newer<Boolean, Boolean> { it }
private val on = newer<Boolean, Boolean> { !it }

private val further = compareBy(Used::n, Used::ms, Used::day, Used::ten).thenByDescending(Used::base)

private fun merge(a: KidBook, b: KidBook) = KidBook(
    either(a.limit, b.limit, newer { it }), both(a.shown, b.shown, off), both(a.counts, b.counts, on),
    either(a.radio, b.radio, off), both(a.stations, b.stations, off), either(a.lastStation, b.lastStation, newer { it }),
    both(a.used, b.used) { x, y -> maxOf(x, y, further) }, either(a.ten, b.ten) { x, y -> maxOf(x, y, compareBy(Ten::mark).thenByDescending(Ten::day)) },
    both(a.saves, b.saves) { x, y -> Shelf(x.heads + y.heads, x.aside + y.aside, both(x.dropped, y.dropped, ::maxOf)).tidy() },
)

private fun merge(a: Personal, b: Personal) = Personal(either(a.haptics, b.haptics, off), both(a.searches, b.searches, ::maxOf), maxOf(a.cleared, b.cleared))

private infix fun Map<String, Long>.holds(other: Map<String, Long>) = other.all { (k, n) -> n <= (this[k] ?: 0) }

/** Steckt der andere Stand ganz in diesem? Gleich weit und gleich im Inhalt ist es derselbe, dann bleibt überall derselbe übrig. */
private fun Head.beats(o: Head) = vv holds o.vv && (!(o.vv holds vv) || sha == o.sha && compareValuesBy(this, o, Head::id, Head::toString) < 0)

private fun Head.tidy() = copy(vv = vv.toSortedMap(), pick = pick?.run { copy(vv = vv.toSortedMap(), all = all.toSortedMap()) })
private fun Shelf.tidy(): Shelf {
    val all = heads.map { it.tidy() }.distinct()
    return Shelf(
        all.filter { h -> all.none { it.beats(h) } }.sortedWith(compareBy(Head::id, Head::toString)),
        // Bewusst Gelöschtes bringt kein anderes Gerät zurück.
        aside.filter { it.id !in dropped }.map { it.tidy() }.groupBy { it.id }.values.map { same -> same.minBy(Head::toString) }.sortedBy { it.id },
        dropped.toSortedMap(),
    )
}

/** Sortiert und ohne Leeres. Für alles, was hineinkommt: So hängt der Vergleich nie an der Reihenfolge. */
internal fun Spielbuch.tidy() = Spielbuch(
    kids.mapValues { (_, k) ->
        k.copy(shown = k.shown.toSortedMap(), counts = k.counts.toSortedMap(), stations = k.stations.toSortedMap(), used = k.used.toSortedMap(), saves = k.saves.mapValues { it.value.tidy() }.filterValues { it != Shelf() }.toSortedMap())
    }.filterValues { it != KidBook() }.toSortedMap(),
    people.mapValues { (_, p) ->
        p.copy(searches = p.searches.filterValues { it > p.cleared }.entries.sortedWith(compareBy({ -it.value }, { it.key })).take(SEARCHES).associate { it.toPair() }.toSortedMap())
    }.filterValues { it != Personal() }.toSortedMap(),
)

private val Spielbuch.every get() = kids.values.asSequence().flatMap { it.saves.values }.flatMap { it.heads + it.aside }
/** Alle Texte, die zu diesem Buch gehören. */
internal fun Spielbuch.texts() = every.mapTo(HashSet()) { it.sha }
/** Stände, auf die das nicht zutrifft, stehen danach nicht mehr da. */
internal fun Spielbuch.only(good: (Head) -> Boolean): Spielbuch = if (every.all(good)) this else
    copy(kids = kids.mapValues { (_, k) -> k.copy(saves = k.saves.mapValues { (_, s) -> s.copy(heads = s.heads.filter(good), aside = s.aside.filter(good)) }) }).tidy()
/**
 * Was [to] nach dem Zusammenführen brauchen wird und noch nicht hat. Beide Seiten rechnen das für sich aus und kommen auf dieselbe Liste.
 * Ändern sich die Regeln von [merge] je, braucht der Gruss dafür ein neues Feld.
 */
internal fun missing(to: Spielbuch, from: Spielbuch): List<String> = (merge(to, from).texts() - to.texts()).sorted()

// ---- Spielstände ----
// Kein Schritt verliert einen Stand: Wer nicht mehr gilt, steckt im neuen oder ist aufgehoben. Endgültig weg ist nur, was jemand löscht.

fun Spielbuch.kid(id: String): KidBook = kids[id] ?: KidBook()
fun Spielbuch.kid(id: String, edit: (KidBook) -> KidBook): Spielbuch = copy(kids = kids + (id to edit(kid(id))))
fun Spielbuch.shelf(kid: String, game: String): Shelf = kid(kid).saves[game] ?: Shelf()
fun Spielbuch.shelf(kid: String, game: String, edit: (Shelf) -> Shelf): Spielbuch = kid(kid) { it.copy(saves = it.saves + (game to edit(shelf(kid, game)))) }

/** So weit wie alle zusammen. */
private fun List<Map<String, Long>>.together(): Map<String, Long> = flatMap { it.entries }.groupBy({ it.key }, { it.value }).mapValues { it.value.max() }.toSortedMap()
/** Derselbe Inhalt, nur weiter. Jedes Gerät kommt für sich auf denselben neuen Stand samt Kennung: Sonst entstünden auf zweien wieder zwei verschiedene, und das ohne Ende. */
private fun Head.up(to: Map<String, Long>, pick: Pick?) = copy(id = HomeLink.digest("$to $sha".toByteArray()).take(12), vv = to, pick = pick)
/** Haben zwei Eltern gleichzeitig denselben gewählt, zählen beide Wahlen. */
private fun List<Pick>.of(p: Pick) = p.copy(all = filter { it.run == p.run && it.vv == p.vv }.map { it.all }.together())
private fun fresh() = UUID.randomUUID().toString().take(12)

/** Alles, was in [from] steckt, und eine Änderung von [me] dazu. */
private fun Shelf.after(from: List<Head>, me: String, now: Long): Map<String, Long> {
    val all = HashMap<String, Long>()
    from.forEach { h -> h.vv.forEach { (k, n) -> all[k] = maxOf(all[k] ?: 0, n) } }
    // Auch getrennte und aufgehobene Stände zählen: Zwei verschiedene von diesem Gerät dürfen nie gleich weit sein.
    all[me] = maxOf(now, ((heads + aside + from).maxOfOrNull { it.vv[me] ?: 0 } ?: 0) + 1)
    return all
}

/**
 * Auf dem Gerät [me] wurde weitergebaut.
 * @param from der Stand, von dem es dort ausging; null = keiner. Kam inzwischen von woanders ein anderer, stehen danach beide da.
 * @param at wann zuletzt daran gebaut wurde. Nach einem Update oder Absturz liegt das weit vor [now].
 * @param keep hebt [from] auf: Es wurde nicht weitergebaut, sondern von vorn begonnen
 */
fun Shelf.built(from: Head?, me: String, now: Long, sha: String, by: String, form: Int, line: String, at: Long = now, keep: Boolean = false): Shelf {
    val all = after(listOfNotNull(from), me, now)
    val h = Head(fresh(), if (from == null) all + (fresh() to 1) else all, sha, at, by, form, line, if (from == null || keep) fresh() else from.run, from?.pick?.takeIf { !keep })
    val rest = if (keep && from != null && aside.none { it.sha == from.sha }) away(listOf(from), h, now) else this
    return rest.copy(heads = heads + h).tidy()
}

/** Legt [away] zu den aufgehobenen. Gibt es davon schon einen mit demselben Inhalt, bleibt nur der neue. */
private fun Shelf.away(away: List<Head>, kept: Head, now: Long): Shelf {
    val put = away.filter { it.sha != kept.sha }.distinctBy { it.sha }
    val twice = aside.filter { a -> a.sha == kept.sha || put.any { it.sha == a.sha } }
    return copy(aside = aside - twice.toSet() + put, dropped = dropped + twice.associate { it.id to now })
}

/**
 * Die Eltern wählen: Mit [id] geht es überall weiter, die anderen werden aufgehoben. Was am gewählten inzwischen woanders weitergebaut wurde, gehört dazu ([followed]); wer an einem anderen weiterbaut, dessen Stand kommt später wieder dazu.
 * @param vv wie weit der gewählte war, als die Eltern ihn sahen: Baut das Kind währenddessen daran weiter, gilt die Wahl für das, was daraus wurde
 * @return dasselbe Regal, wenn es nichts zu wählen gibt oder nicht mehr klar ist, was gemeint war
 */
fun Shelf.chosen(id: String, me: String, now: Long, vv: Map<String, Long>? = null): Shelf {
    if (heads.size < 2) return this
    val h = heads.firstOrNull { it.id == id } ?: vv?.let { heads.singleOrNull { h -> h.vv holds it } }
        // Liegt er schon bei den aufgehobenen, hat jemand anders gewählt, und der jetzige enthält ihn nur darum.
        ?.takeIf { id !in dropped && aside.none { a -> a.vv holds vv } } ?: return this
    val all = after(heads, me, now)
    return away(heads - h, h, now).copy(heads = listOf(h.copy(id = fresh(), vv = all, run = fresh(), pick = Pick(h.run, h.vv, all)))).tidy()
}

/**
 * Wer am gewählten Stand weitergebaut hat, bevor die Wahl bei ihm ankam, baut in Wahrheit am neuen weiter. Ohne das käme die Frage nach jeder Wahl wieder, solange das Kind spielt.
 * Haben zwei getrennt daran weitergebaut, bleiben beide. Wie bei [joined] kommt jedes Gerät für sich auf dasselbe.
 */
fun Shelf.followed(): Shelf {
    val picks = heads.mapNotNull { it.pick }.filter { it.run != "" }.distinct()
    val out = heads.map { h ->
        val mine = picks.filter { h.run == it.run && h.vv holds it.vv && !(h.vv holds it.all) }
        if (mine.isEmpty()) h else h.up((mine.map { it.all } + h.vv).together(), picks.of(mine.last()))
    }
    return if (out == heads) this else copy(heads = out).tidy()
}

/** Tauscht den aufgehobenen Stand [id] mit dem jetzigen. Er bekommt eine neue Kennung: Unter der alten gilt er als gelöscht. */
fun Shelf.fetched(id: String, me: String, now: Long): Shelf {
    val h = aside.firstOrNull { it.id == id } ?: return this
    val left = copy(aside = aside - h, dropped = dropped + (id to now))
    return left.away(heads, h, now).copy(heads = listOf(h.copy(id = fresh(), vv = after(heads + h, me, now), run = fresh(), pick = null))).tidy()
}

/** Endgültig weg, überall. */
fun Shelf.dropped(id: String, now: Long): Shelf = if (aside.none { it.id == id }) this else copy(dropped = dropped + (id to now)).tidy()

/**
 * Getrennt gebaut und doch dasselbe: Dann gibt es nichts zu fragen.
 * @param same was zwei Stände vergleicht; null = nicht zu lesen, der bleibt für sich
 */
fun Shelf.joined(same: (Head) -> String?): Shelf {
    val out = heads.groupBy { h -> same(h)?.let { "=$it" } ?: h.id }.values.map { all ->
        val top = all.maxWith(compareBy(Head::at, Head::id))
        if (all.size == 1) top else {
            top.up(all.map { it.vv }.together(), all.mapNotNull(Head::pick).let { picks -> (top.pick ?: picks.firstOrNull())?.let(picks::of) })
        }
    }
    return if (out.size == heads.size) this else copy(heads = out).tidy()
}
