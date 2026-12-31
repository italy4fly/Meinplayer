package app.meinplayer.heldenkino

import android.content.Context
import app.meinplayer.spiel.Cupboard
import app.meinplayer.spiel.Flags
import app.meinplayer.spiel.NOTHING_YET
import app.meinplayer.spiel.SaveKind
import app.meinplayer.spiel.count
import app.meinplayer.spiel.listing

private const val HEAD = "heldenkino 1"
/** So viele Helden und Filme passen ins Regal. */
const val SPACE = 60
/** So viele Weggelegte werden aufgehoben. */
const val CRATE = 12

/** Alles, was das Kind gemacht hat. [heroes] und [films] stehen in der Reihenfolge, in der sie entstanden sind. [away] und [stored] sind die weggelegten, die letzten zuletzt: Auch Tage später kommen sie noch zurück. */
data class World(val heroes: List<Hero> = emptyList(), val films: List<Film> = emptyList(), val away: List<Hero> = emptyList(), val stored: List<Film> = emptyList()) {
    fun hero(id: Int) = heroes.firstOrNull { it.id == id }
    fun film(id: Int) = films.firstOrNull { it.id == id }
    fun without(h: Hero) = copy(heroes = heroes.filter { it.id != h.id }, away = (away + h).takeLast(CRATE))
    fun without(f: Film) = copy(films = films.filter { it.id != f.id }, stored = (stored + f).takeLast(CRATE))
    /** Der zuletzt Weggelegte kommt zurück an seinen alten Platz. */
    fun heroBack() = if (away.isEmpty()) this else copy(heroes = (heroes + away.last()).sortedBy { it.id }, away = away.dropLast(1))
    fun filmBack() = if (stored.isEmpty()) this else copy(films = (films + stored.last()).sortedBy { it.id }, stored = stored.dropLast(1))
    fun with(h: Hero) = copy(heroes = if (hero(h.id) == null) heroes + h else heroes.map { if (it.id == h.id) h else it })
    fun with(f: Film) = copy(films = if (film(f.id) == null) films + f else films.map { if (it.id == f.id) f else it })
}

/** Welche Seite offen war, mit welchem Helden, welchem Film und welchem Bild. */
data class Desk(val page: Page = Page.FOYER, val hero: Int = 0, val film: Int = 0, val panel: Int = 0, val area: Area = Area.BODY, val tab: Tab = Tab.PLACE)

data class State(val world: World, val desk: Desk)

/** Je Zeile ein Held oder ein Film, dazu eine Zeile mit der offenen Seite. */
fun write(s: State) = buildString {
    append(HEAD)
    s.desk.run { append("\nseite:$page,$hero,$film,$panel,$area,$tab") }
    for (h in s.world.heroes) append("\nheld:").append(h.write())
    for (f in s.world.films) append("\nfilm:").append(f.write())
    for (h in s.world.away) append("\nferien:").append(h.write())
    for (f in s.world.stored) append("\nkiste:").append(f.write())
}

/** Liest, was lesbar ist: Eine beschädigte Zeile kostet höchstens sich selbst. Eine fremde oder leere Datei ergibt null. */
fun read(text: String): State? {
    val lines = text.split('\n').map { it.trim() }
    if (lines[0] != HEAD) return null
    fun all(kind: String) = lines.mapNotNull { l -> l.removePrefix("$kind:").takeIf { it != l } }
    val heroes = all("held").mapNotNull(Hero::read).distinctBy { it.id }.take(SPACE); val films = all("film").mapNotNull(Film::read).distinctBy { it.id }.take(SPACE)
    val world = World(heroes, films, all("ferien").mapNotNull(Hero::read).distinctBy { it.id }.filter { h -> heroes.none { it.id == h.id } }.takeLast(CRATE), all("kiste").mapNotNull(Film::read).distinctBy { it.id }.filter { f -> films.none { it.id == f.id } }.takeLast(CRATE))
    val f = all("seite").firstOrNull().orEmpty().split(',')
    fun n(i: Int) = f.getOrNull(i)?.trim()?.toIntOrNull() ?: 0
    return State(world, Desk(Page.entries.firstOrNull { it.name == f[0] } ?: Page.FOYER, n(1), n(2), n(3), Area.entries.firstOrNull { it.name == f.getOrNull(4) } ?: Area.BODY, Tab.entries.firstOrNull { it.name == f.getOrNull(5) } ?: Tab.PLACE))
}

/** Alles ausser der offenen Seite. */
object CinemaSaves : SaveKind {
    override val form = 1
    override fun core(text: String) = read(text)?.let { if (it.world == World()) "" else write(State(it.world, Desk())) }
    override fun line(text: String) = read(text)?.world?.run { listing(count(heroes.size, "Held", "Helden"), count(films.size, "Film", "Filme")) ?: count(away.size + stored.size, "Weggelegtes", "Weggelegte") } ?: NOTHING_YET
}

interface Shelf : Flags { fun load(): State?; fun save(state: State) }

/** Helden und Filme auf diesem Gerät. */
class Store(context: Context, file: String = "heldenkino.txt", prefs: String = "heldenkino") : Cupboard<State>(context, file, prefs, ::read, ::write), Shelf

/** Der Held, an dem zuletzt gearbeitet wurde: Er geht auch anderswo zu Besuch. */
fun State.favourite() = world.hero(desk.hero) ?: world.heroes.lastOrNull()
