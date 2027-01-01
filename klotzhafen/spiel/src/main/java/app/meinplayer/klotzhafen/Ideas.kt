package app.meinplayer.klotzhafen

/** Ein Wunsch aus dem Hafen. [sample] wird als Bild gezeigt, damit es auch ohne Stimme und ohne Lesen verständlich ist. */
class Idea(val say: String, sample: List<Triple<Kind, Int, Int>>, val met: (Town) -> Boolean) {
    val sample = Town.of(sample.mapIndexed { i, (kind, color, x) -> Piece(i + 1, kind, color, x) })
}

private fun p(kind: Kind, color: Int, x: Int) = Triple(kind, color, x)
/** Das Wasser zwischen den beiden Ufern. */
private val CANAL = SHORES[0].last + 1 until SHORES[1].first

val IDEAS = listOf(
    Idea("Magst du mir ein Haus mit einem Fenster bauen?", listOf(p(Kind.STONE, 0, 5), p(Kind.WINDOW, 1, 5), p(Kind.ROOF, 3, 5))) { t -> t.houses().any { it.windows >= 1 } },
    Idea("Magst du mir ein Haus mit drei Fenstern bauen?", listOf(p(Kind.WINDOW, 1, 5), p(Kind.WINDOW, 1, 6), p(Kind.WINDOW, 1, 7), p(Kind.ROOF, 0, 5), p(Kind.ROOF, 0, 6), p(Kind.ROOF, 0, 7))) { t -> t.houses().any { it.windows == 3 } },
    Idea("Magst du einen Leuchtturm bauen, drei Stücke hoch?", listOf(p(Kind.TOWER, 0, 6), p(Kind.TOWER, 0, 6), p(Kind.TOWER, 0, 6))) { t -> (0 until COLS).any { c -> run(t, c) { it.kind == Kind.TOWER } >= 3 } },
    Idea("Magst du eine Brücke über das Wasser bauen?", listOf(p(Kind.BRIDGE, 1, 8))) { t -> t.pieces.any { b -> b.kind == Kind.BRIDGE && CANAL.all { it in b.cols } } },
    Idea("Magst du drei Bäume nebeneinander pflanzen?", listOf(p(Kind.TREE, 2, 5), p(Kind.TREE, 2, 6), p(Kind.TREE, 2, 7))) { t -> (0..COLS - 3).any { x -> (0 until ROWS).any { y -> (0..2).all { t.at(x + it, y)?.kind == Kind.TREE } } } },
    Idea("Magst du eine Treppe für Kiro bauen? Eins, zwei, drei.", listOf(p(Kind.STONE, 4, 5), p(Kind.STONE, 4, 6), p(Kind.STONE, 4, 6), p(Kind.STONE, 4, 7), p(Kind.STONE, 4, 7), p(Kind.STONE, 4, 7))) { t ->
        (0..COLS - 3).any { x -> t.heights[x].let { a -> a > 0 && (t.heights[x + 1] - a == 1 && t.heights[x + 2] - a == 2) } || t.heights[x + 2].let { a -> a > 0 && (t.heights[x + 1] - a == 1 && t.heights[x] - a == 2) } }
    },
    Idea("Magst du eine bunte Mauer bauen, immer abwechselnd?", listOf(p(Kind.STONE, 0, 5), p(Kind.STONE, 1, 6), p(Kind.STONE, 0, 7), p(Kind.STONE, 1, 8))) { t -> (0 until ROWS).any { y -> (0..COLS - 4).any { x -> alternates(t, x, y) } } },
    Idea("Magst du eine Laterne ganz oben auf ein Dach stellen?", listOf(p(Kind.STONE, 5, 6), p(Kind.ROOF, 0, 6), p(Kind.LAMP, 4, 6))) { t -> t.pieces.any { l -> l.kind == Kind.LAMP && l.y > 0 && t.at(l.x, l.y - 1)?.kind == Kind.ROOF } },
    Idea("Magst du einen Baum unter eine Brücke stellen?", listOf(p(Kind.STONE, 3, 5), p(Kind.TREE, 2, 6), p(Kind.STONE, 3, 8), p(Kind.BRIDGE, 1, 5))) { t -> t.pieces.any { b -> b.kind == Kind.BRIDGE && b.cols.any { c -> t.column(c).any { it.kind == Kind.TREE && it.y < b.y } } } },
    Idea("Magst du zwei Schiffe in den Hafen holen?", listOf(p(Kind.BOAT, 0, 4), p(Kind.BOAT, 4, 7))) { t -> t.boats.size >= 2 },
    Idea("Magst du zwei gleich hohe Häuser bauen, mit etwas Platz dazwischen?", listOf(p(Kind.STONE, 6, 4), p(Kind.WINDOW, 6, 4), p(Kind.ROOF, 0, 4), p(Kind.STONE, 4, 7), p(Kind.WINDOW, 4, 7), p(Kind.ROOF, 0, 7))) { t ->
        t.houses().filter { it.top >= 2 }.groupingBy { it.top }.eachCount().any { it.value >= 2 }
    },
)

private fun run(t: Town, col: Int, ok: (Piece) -> Boolean): Int {
    var best = 0; var now = 0
    for (y in 0 until ROWS) { now = if (t.at(col, y)?.let(ok) == true) now + 1 else 0; best = maxOf(best, now) }
    return best
}

private fun alternates(t: Town, x: Int, y: Int): Boolean {
    val row = (0..3).map { t.at(x + it, y)?.takeIf { p -> p.kind == Kind.STONE || p.kind == Kind.WINDOW }?.color ?: return false }
    return row[0] == row[2] && row[1] == row[3] && row[0] != row[1]
}

/** Der nächste Wunsch, der noch nicht erfüllt ist: So wirkt nie etwas falsch, das schon dasteht. */
fun nextIdea(town: Town, after: Int): Int? = (1..IDEAS.size).map { (after + it).mod(IDEAS.size) }.firstOrNull { !IDEAS[it].met(town) }
