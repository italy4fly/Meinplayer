package app.meinplayer.klotzhafen

import android.content.Context
import app.meinplayer.spiel.Cupboard
import app.meinplayer.spiel.Flags
import app.meinplayer.spiel.NOTHING_YET
import app.meinplayer.spiel.SaveKind
import app.meinplayer.spiel.count
import app.meinplayer.spiel.listing

const val UNDO = 30
/** So viele weggeräumte Städte werden aufgehoben. */
const val CRATE = 5
private const val HEAD = "klotzhafen 1"
private const val AWAY = "weg:"

/** @param states der letzte Stand ist die Stadt von jetzt; die davor sind für den Rückgängig-Pfeil  @param away die weggeräumten Städte, die letzte zuletzt, keine davon leer */
class State(val states: List<Town>, val away: List<Town> = emptyList()) { val town get() = states.last() }

/** Räumt diese Stadt weg. Ist die Kiste voll, weicht die kleinste: Ein paar einzelne Steine verdrängen nie eine grosse Stadt. */
fun List<Town>.stow(t: Town): List<Town> {
    val all = filter { it.pieces != t.pieces } + t
    return if (all.size <= CRATE) all else all.dropLast(1).minBy { it.pieces.size }.let { small -> all.filter { it !== small } }
}

/** Jede Zeile ist ein Stand. Die weggeräumten stehen vorn: Auch eine ältere Fassung nimmt die letzte Zeile als die Stadt von jetzt. */
fun write(s: State) = buildString {
    fun town(t: Town) = t.pieces.joinTo(this, ";") { "${it.id},${it.kind.key},${it.color},${it.x}" }
    append(HEAD)
    for (t in s.away) { append('\n').append(AWAY); town(t) }
    for (t in s.states) { append('\n'); town(t) }
}

/** Liest, was lesbar ist. Eine fremde oder leere Datei ergibt null. */
fun read(text: String): State? {
    val lines = text.split('\n')
    if (lines[0].trim() != HEAD || lines.size < 2) return null
    val (away, states) = lines.drop(1).partition { it.startsWith(AWAY) }
    return State(states.takeLast(UNDO + 1).map(::town).ifEmpty { listOf(Town.EMPTY) }, away.map { town(it.removePrefix(AWAY)) }.filter { it.pieces.isNotEmpty() }.takeLast(CRATE))
}
private fun town(line: String) = Town.of(line.split(';').mapNotNull { part ->
    val f = part.trim().split(',')
    val kind = Kind.entries.firstOrNull { it.key.toString() == f.getOrNull(1) } ?: return@mapNotNull null
    Piece(f[0].toIntOrNull() ?: return@mapNotNull null, kind, f.getOrNull(2)?.toIntOrNull() ?: return@mapNotNull null, f.getOrNull(3)?.toIntOrNull() ?: return@mapNotNull null)
})

/** Gebaut ist, was dasteht und was in der Kiste liegt. Die Nummern der Steine zählen nicht: Wer einen wegnimmt und gleich wieder hinstellt, hat dieselbe Stadt. */
object HarbourSaves : SaveKind {
    override val form = 1
    override fun core(text: String) = read(text)?.let { s -> if (s.town.pieces.isEmpty() && s.away.isEmpty()) "" else (s.away + s.town).joinToString("\n") { t -> t.pieces.joinToString(";") { "${it.kind.key},${it.color},${it.x}" } } }
    override fun line(text: String) = read(text)?.let { s -> listing(count(s.town.pieces.size, "Teil im Hafen", "Teile im Hafen"), count(s.away.size, "alte Stadt", "alte Städte")) } ?: NOTHING_YET
}

interface Shelf : Flags { fun load(): State?; fun save(state: State) }

internal const val TOWN = "stadt.txt"
internal const val PREFS = "klotzhafen"

/** Die Stadt auf diesem Gerät. */
class Store(context: Context, town: String = TOWN, prefs: String = PREFS) : Cupboard<State>(context, town, prefs, ::read, ::write), Shelf
