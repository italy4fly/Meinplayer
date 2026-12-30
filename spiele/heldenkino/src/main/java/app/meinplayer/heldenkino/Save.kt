package app.meinplayer.heldenkino

import android.content.Context
import app.meinplayer.spiel.Cupboard
import app.meinplayer.spiel.Flags

private const val HEAD = "heldenkino 1"
/** So viele Helden und Filme passen ins Regal. */
const val SPACE = 60

/** Alles, was das Kind gemacht hat. [heroes] und [films] stehen in der Reihenfolge, in der sie entstanden sind. */
data class World(val heroes: List<Hero> = emptyList(), val films: List<Film> = emptyList()) {
    fun hero(id: Int) = heroes.firstOrNull { it.id == id }
    fun film(id: Int) = films.firstOrNull { it.id == id }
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
}

/** Liest, was lesbar ist: Eine beschädigte Zeile kostet höchstens sich selbst. Eine fremde oder leere Datei ergibt null. */
fun read(text: String): State? {
    val lines = text.split('\n').map { it.trim() }
    if (lines[0] != HEAD) return null
    fun all(kind: String) = lines.mapNotNull { l -> l.removePrefix("$kind:").takeIf { it != l } }
    val world = World(all("held").mapNotNull(Hero::read).distinctBy { it.id }.take(SPACE), all("film").mapNotNull(Film::read).distinctBy { it.id }.take(SPACE))
    val f = all("seite").firstOrNull().orEmpty().split(',')
    fun n(i: Int) = f.getOrNull(i)?.trim()?.toIntOrNull() ?: 0
    return State(world, Desk(Page.entries.firstOrNull { it.name == f[0] } ?: Page.FOYER, n(1), n(2), n(3), Area.entries.firstOrNull { it.name == f.getOrNull(4) } ?: Area.BODY, Tab.entries.firstOrNull { it.name == f.getOrNull(5) } ?: Tab.PLACE))
}

interface Shelf : Flags { fun load(): State?; fun save(state: State) }

/** Helden und Filme auf diesem Gerät. */
class Store(context: Context, file: String = "heldenkino.txt", prefs: String = "heldenkino") : Cupboard<State>(context, file, prefs, ::read, ::write), Shelf

/** Der Held, an dem zuletzt gearbeitet wurde: Er geht auch anderswo zu Besuch. */
fun State.favourite() = world.hero(desk.hero) ?: world.heroes.lastOrNull()
