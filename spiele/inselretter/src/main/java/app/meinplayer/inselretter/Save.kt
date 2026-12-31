package app.meinplayer.inselretter

import android.content.Context
import app.meinplayer.spiel.Cupboard
import app.meinplayer.spiel.Flags
import app.meinplayer.spiel.NOTHING_YET
import app.meinplayer.spiel.SaveKind
import app.meinplayer.spiel.count
import app.meinplayer.spiel.listing

private const val HEAD = "inselretter 1"
/** So viele eigene Inseln haben Platz, und so viele weggelegte werden aufgehoben. */
const val SPACE = 30
const val CRATE = 12

/** Eine selbst gebaute Insel. */
data class Own(val id: Int, val isle: Isle)

/**
 * Alles, was bleibt.
 * @param done welchen Tieren schon geholfen wurde, nach der Nummer des Einsatzes; sie wohnen danach auf der Heimatinsel
 * @param paints die Wagenfarbe jedes Helfers
 */
data class World(val own: List<Own> = emptyList(), val away: List<Own> = emptyList(), val done: List<Int> = emptyList(), val paints: List<Int> = START_PAINTS) {
    fun own(id: Int) = own.firstOrNull { it.id == id }
    fun with(o: Own) = copy(own = if (own(o.id) == null) own + o else own.map { if (it.id == o.id) o else it })
    fun without(o: Own) = copy(own = own.filter { it.id != o.id }, away = (away + o).takeLast(CRATE))
    fun back() = if (away.isEmpty()) this else copy(own = (own + away.last()).sortedBy { it.id }, away = away.dropLast(1))
    fun helped(i: Int) = if (i in done) this else copy(done = done + i)
}
val START_PAINTS = listOf(3, 1, 0, 5)

/** Wo gerade geplant wird. [from] ist ein Einsatz ab 0, eine eigene Insel ist das Negative ihrer Nummer. [rest] liegt noch blass auf dem Band, weil die letzte Fahrt nicht so weit kam. [past] ist schon gefahren und vom vollen Band abgerollt. */
data class Trip(val from: Int, val crew: List<Helper>, val plans: List<List<Tile>>, val rest: List<Tile> = emptyList(), val active: Int = 0, val chosen: Boolean = false, val past: List<List<Tile>> = plans.map { emptyList() })

/** Welche Seite offen war, welche Seekarte und welche eigene Insel. */
data class Desk(val page: Page = Page.HOME, val chart: Int = 0, val own: Int = 0)

data class State(val world: World = World(), val desk: Desk = Desk(), val trip: Trip? = null)

private fun List<Tile>.text() = joinToString(" ") { "${it.go}:${it.n}" }
private fun tiles(text: String, most: Int = SLOTS) = text.split(' ').mapNotNull { t -> val q = t.split(':'); Go.entries.firstOrNull { it.name == q[0] }?.let { Tile(it, (q.getOrNull(1)?.toIntOrNull() ?: 1).coerceIn(1, MOST_TIMES)) } }.take(most)

/** Je Zeile eine Sache, damit eine beschädigte Zeile höchstens sich selbst kostet. */
fun write(s: State) = buildString {
    append(HEAD)
    s.desk.run { append("\nseite:$page,$chart,$own") }
    append("\ngeholfen:").append(s.world.done.joinToString(",")); append("\nfarben:").append(s.world.paints.joinToString(","))
    s.trip?.run { append("\nfahrt:$from|${crew.joinToString(",")}|${plans.joinToString("/") { it.text() }}|${rest.text()}|$active|$chosen|${past.joinToString("/") { it.text() }}") }
    for (o in s.world.own) append("\ninsel:${o.id}|").append(o.isle.write())
    for (o in s.world.away) append("\nkiste:${o.id}|").append(o.isle.write())
}

/** Liest, was lesbar ist. Eine fremde oder leere Datei ergibt null. */
fun read(text: String): State? {
    val lines = text.split('\n').map { it.trim() }
    if (lines[0] != HEAD) return null
    fun all(kind: String) = lines.mapNotNull { l -> l.removePrefix("$kind:").takeIf { it != l } }
    fun ints(kind: String) = all(kind).firstOrNull().orEmpty().split(',').mapNotNull { it.trim().toIntOrNull() }
    fun isles(kind: String) = all(kind).mapNotNull { l -> val id = l.substringBefore('|').toIntOrNull()?.takeIf { it > 0 } ?: return@mapNotNull null; Isle.read(l.substringAfter('|', ""))?.takeIf { it.starts.size == 1 }?.let { Own(id, it) } }.distinctBy { it.id }
    val own = isles("insel").take(SPACE); val away = isles("kiste").filter { a -> own.none { it.id == a.id } }.takeLast(CRATE)
    val world = World(own, away, ints("geholfen").filter { it in MISSIONS.indices }.distinct(), ints("farben").takeIf { p -> p.size == START_PAINTS.size && p.all { it in 0 until CAR_PAINTS } } ?: START_PAINTS)
    val d = all("seite").firstOrNull().orEmpty().split(',')
    val desk = Desk(Page.entries.firstOrNull { it.name == d[0] } ?: Page.HOME, (d.getOrNull(1)?.toIntOrNull() ?: 0).coerceIn(0, (MISSIONS.size - 1) / PER_CHART), d.getOrNull(2)?.toIntOrNull() ?: 0)
    val trip = all("fahrt").firstOrNull()?.split('|')?.let { q ->
        val from = q[0].toIntOrNull() ?: return@let null; val isle = MISSIONS.getOrNull(from)?.isle ?: world.own(-from)?.isle ?: return@let null; val n = isle.starts.size
        val crew = q.getOrNull(1).orEmpty().split(',').mapNotNull { h -> Helper.entries.firstOrNull { it.name == h } }; if (crew.size != n || crew.distinct().size != n) return@let null
        val plans = q.getOrNull(2).orEmpty().split('/').map(::tiles); Trip(from, crew, List(n) { plans.getOrNull(it).orEmpty().take(slots(n)) }, tiles(q.getOrNull(3).orEmpty()), (q.getOrNull(4)?.toIntOrNull() ?: 0).coerceIn(0, n - 1), q.getOrNull(5) == "true", q.getOrNull(6).orEmpty().split('/').map { tiles(it, 200) }.let { p -> List(n) { p.getOrNull(it).orEmpty() } })
    }
    return State(world, desk, trip)
}

fun slots(helpers: Int) = if (helpers == 1) SLOTS else SLOTS_TWO

/** Alles ausser der offenen Seite und der Fahrt, die gerade geplant wird. In welcher Reihenfolge den Tieren geholfen wurde, ist gleich. */
object RescueSaves : SaveKind {
    override val form = 1
    override fun core(text: String) = read(text)?.world?.let { if (it == World()) "" else write(State(it.copy(done = it.done.sorted()))) }
    override fun line(text: String) = read(text)?.world?.run { listing(count(own.size, "eigene Insel", "eigene Inseln"), count(done.size, "Tier geholfen", "Tieren geholfen")) ?: count(away.size, "weggelegte Insel", "weggelegte Inseln") } ?: NOTHING_YET
}

interface Shelf : Flags { fun load(): State?; fun save(state: State) }

/** Der Spielstand auf diesem Gerät. */
class Store(context: Context, file: String = "inselretter.txt", prefs: String = "inselretter") : Cupboard<State>(context, file, prefs, ::read, ::write), Shelf
