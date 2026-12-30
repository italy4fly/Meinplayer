package app.meinplayer.klotzhafen

import kotlin.math.abs

const val COLS = 14
/** Sechs Etagen: So passen auf jedem Bildschirm auch noch die Laterne des Leuchtturms und Kiro ganz oben darauf. */
const val ROWS = 6

/** Links das offene Wasser, dann der Hafen, ein Kanal und die Insel: Der Kanal lädt von selbst zum Brückenbauen ein. */
val SHORES = listOf(3..8, 11..13)
fun isWater(col: Int) = SHORES.none { col in it }

/** [cap]: gehört obendrauf. Kommt später ein Baustein dazu, schlüpft er darunter, damit das Dach immer oben bleibt. */
enum class Kind(val key: Char, val w: Int, val h: Int, val cap: Boolean, val spoken: String) {
    STONE('s', 1, 1, false, "Ein Baustein."),
    LONG('l', 2, 1, false, "Ein langer Stein."),
    WINDOW('w', 1, 1, false, "Ein Fenster."),
    ROOF('r', 1, 1, true, "Ein Dach."),
    TOWER('t', 1, 1, false, "Ein Leuchtturm."),
    BRIDGE('b', 4, 1, false, "Eine Brücke."),
    TREE('g', 1, 1, true, "Ein Baum."),
    LAMP('a', 1, 1, true, "Eine Laterne."),
    CRANE('k', 1, 2, true, "Ein Kran."),
    BOAT('o', 2, 1, false, "Ein Schiff."),
}

/** [y] ist die Etage. Schiffe liegen im Wasser vor dem Hafen und haben keine. */
data class Piece(val id: Int, val kind: Kind, val color: Int, val x: Int, val y: Int = 0) {
    val cols get() = x until x + kind.w
    val top get() = y + kind.h
}

/** Eine Stadt ist nur die Reihenfolge ihrer Steine; die Höhen ergeben sich daraus, darum kann nie etwas in der Luft hängen bleiben. */
class Town private constructor(val pieces: List<Piece>) {
    val heights = IntArray(COLS).also { h -> pieces.forEach { p -> if (p.kind != Kind.BOAT) for (c in p.cols) h[c] = maxOf(h[c], p.top) } }
    val boats get() = pieces.filter { it.kind == Kind.BOAT }

    fun at(col: Int, row: Int) = pieces.firstOrNull { it.kind != Kind.BOAT && col in it.cols && row in it.y until it.top }
    fun boatAt(col: Int) = pieces.firstOrNull { it.kind == Kind.BOAT && col in it.cols }
    /** Von oben nach unten, das Schiff davor zuletzt. */
    fun column(col: Int) = pieces.filter { it.kind != Kind.BOAT && col in it.cols }.sortedByDescending { it.y } + listOfNotNull(boatAt(col))

    /** Findet immer den nächsten Platz, der geht. Nur wenn wirklich alles voll ist, kommt null zurück. */
    fun place(id: Int, kind: Kind, color: Int, col: Int): Town? {
        val want = (col - (kind.w - 1) / 2).coerceIn(0, COLS - kind.w)
        return (0..COLS - kind.w).sortedBy { abs(it - want) }.firstNotNullOfOrNull { put(Piece(id, kind, color, it)) }
    }

    private fun put(new: Piece): Town? {
        if (new.kind == Kind.BOAT) return if (boats.none { b -> b.cols.any { it in new.cols } }) Town(pieces + new) else null
        val lifted = if (new.kind.cap) emptySet() else new.cols.flatMap { c ->
            // Eine Brücke führt über die Bäume in ihrer Mitte hinweg, statt sie hochzuheben.
            if (new.kind == Kind.BRIDGE && c in new.x + 1..new.x + 2) emptyList() else column(c).filter { it.kind != Kind.BOAT }.takeWhile { it.kind.cap }
        }.toSet()
        return settle(pieces.filter { it !in lifted } + new + pieces.filter { it in lifted }).takeIf { t -> t.heights.all { it <= ROWS } }
    }

    /** Was darüber lag, sinkt nach. */
    fun remove(id: Int) = settle(pieces.filter { it.id != id })

    companion object {
        val EMPTY = Town(emptyList())

        /** Setzt die Steine der Reihe nach ab. Doppelte, zu hohe oder unmögliche lässt er weg, damit auch eine beschädigte Datei eine gute Stadt ergibt. */
        fun of(raw: List<Piece>): Town {
            var town = EMPTY
            val seen = HashSet<Int>()
            for (p in raw) {
                if (p.x < 0 || p.x + p.kind.w > COLS || p.color !in 0 until COLORS || p.id !in 1..MAX_ID || !seen.add(p.id)) continue
                if (p.kind == Kind.BOAT && town.boats.any { b -> b.cols.any { it in p.cols } }) continue
                settle(town.pieces + p).takeIf { t -> t.heights.all { it <= ROWS } }?.let { town = it }
            }
            return town
        }

        private fun settle(order: List<Piece>): Town {
            val h = IntArray(COLS)
            return Town(order.map { p ->
                if (p.kind == Kind.BOAT) p.copy(y = 0) else p.copy(y = p.cols.maxOf { h[it] }).also { q -> for (c in q.cols) h[c] = q.top }
            })
        }
    }
}

const val COLORS = 8
/** Grössere oder negative Nummern stammen aus einer beschädigten Datei; -1 gehört dem Vorbild unter dem Finger. */
private const val MAX_ID = 1_000_000_000

/** Ein Haus: zusammenhängende Steine mit mindestens einem Dach. */
class House(val pieces: List<Piece>) {
    val windows = pieces.count { it.kind == Kind.WINDOW }
    val door = pieces.filter { it.kind != Kind.ROOF }.minBy { it.y * 100 + it.x }
    val top = pieces.maxOf { it.top }
    /** In grossen Häusern mit vielen Fenstern wohnen mehr. */
    val people get() = 1 + windows / 2
}

fun Town.houses(): List<House> {
    val walls = setOf(Kind.STONE, Kind.LONG, Kind.WINDOW, Kind.ROOF)
    val open = pieces.filter { it.kind in walls }.toMutableList()
    val found = ArrayList<House>()
    while (open.isNotEmpty()) {
        val group = arrayListOf(open.removeAt(0))
        var i = 0
        while (i < group.size) {
            val p = group[i++]
            val near = open.filter { q -> touches(p, q) }
            open.removeAll(near); group += near
        }
        if (group.any { it.kind == Kind.ROOF } && group.any { it.kind != Kind.ROOF }) found += House(group)
    }
    return found.sortedBy { it.door.x }
}

private fun touches(a: Piece, b: Piece): Boolean {
    val beside = a.y == b.y && (a.x + a.kind.w == b.x || b.x + b.kind.w == a.x)
    val stacked = (a.top == b.y || b.top == a.y) && a.cols.any { it in b.cols }
    return beside || stacked
}
