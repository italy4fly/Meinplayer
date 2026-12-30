package app.meinplayer.klotzhafen

import android.content.Context
import app.meinplayer.spiel.Cupboard
import app.meinplayer.spiel.Flags

const val UNDO = 30
private const val HEAD = "klotzhafen 1"

/** Jede Zeile ist ein Stand, der letzte ist die Stadt von jetzt; die davor sind für den Rückgängig-Pfeil. */
fun write(states: List<Town>) = buildString {
    append(HEAD)
    for (t in states) { append('\n'); t.pieces.joinTo(this, ";") { "${it.id},${it.kind.key},${it.color},${it.x}" } }
}

/** Liest, was lesbar ist. Eine fremde oder leere Datei ergibt null. */
fun read(text: String): List<Town>? {
    val lines = text.split('\n')
    if (lines[0].trim() != HEAD || lines.size < 2) return null
    return lines.drop(1).takeLast(UNDO + 1).map { line ->
        Town.of(line.split(';').mapNotNull { part ->
            val f = part.trim().split(',')
            val kind = Kind.entries.firstOrNull { it.key.toString() == f.getOrNull(1) } ?: return@mapNotNull null
            Piece(f[0].toIntOrNull() ?: return@mapNotNull null, kind, f.getOrNull(2)?.toIntOrNull() ?: return@mapNotNull null, f.getOrNull(3)?.toIntOrNull() ?: return@mapNotNull null)
        })
    }
}

interface Shelf : Flags { fun load(): List<Town>?; fun save(state: List<Town>) }

internal const val TOWN = "stadt.txt"
internal const val PREFS = "klotzhafen"

/** Die Stadt auf diesem Gerät. */
class Store(context: Context, town: String = TOWN, prefs: String = PREFS) : Cupboard<List<Town>>(context, town, prefs, ::read, ::write), Shelf
