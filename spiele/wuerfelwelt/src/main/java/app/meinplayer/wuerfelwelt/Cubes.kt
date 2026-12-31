package app.meinplayer.wuerfelwelt

/** Die Welt ist ein Kasten aus 16 × 16 × 16 Zellen. y = 0 ist hinten, z = 0 ganz unten. */
const val SIDE = 16
const val CELLS = SIDE * SIDE * SIDE
fun at(x: Int, y: Int, z: Int) = z shl 8 or (y shl 4) or x
val Int.cx get() = this and 15
val Int.cy get() = this shr 4 and 15
val Int.cz get() = this shr 8 and 15
fun inside(x: Int, y: Int, z: Int) = x or y or z in 0 until SIDE

/** CUBE deckt alles dahinter zu, CLEAR ist durchsichtig, SMALL füllt seine Zelle nicht aus. */
enum class Shape { NONE, CUBE, CLEAR, SMALL }

/** Woraus die Welt besteht. [key] ist das Zeichen im Spielstand und in den Bauplänen; es darf sich nie ändern. */
enum class Block(val key: Char, val shape: Shape = Shape.CUBE, val glows: Boolean = false) {
    AIR('.', Shape.NONE), SEA('~'), BED('#'),
    EARTH('e'), SAND('s'), STONE('t'), TRUNK('h'), LEAF('l'), WATER('w'), SPARK('f', glows = true),
    PLANK('b'), FENCE('z', Shape.SMALL), ROOF('d', Shape.SMALL), GLASS('g', Shape.CLEAR, true), BRICK('i'), LAMP('a', glows = true), CLOUD('k'),
    RED('R'), YELLOW('Y'), BLUE('B'), WHITE('W'), ORANGE('O'), GREEN('G'), LILAC('L');

    /** Das hat das Kind in der Hand; Luft, Meer und Grund gehören der Welt. */
    val mine get() = ordinal > 2

    companion object {
        val ALL: Array<Block> = entries.toTypedArray()
        private val byKey = ALL.associateBy { it.key }
        fun of(key: Char): Block? = byKey[key]
    }
}

/** Eine Handlung. [paid] heisst: Sie hat einen Würfel aus dem Vorrat gekostet. */
data class Edit(val cell: Int, val old: Block, val new: Block, val paid: Boolean = false) { fun back() = Edit(cell, new, old, paid) }

/** Ein Stand der Welt. Er ändert sich nie: Jede Handlung ergibt einen neuen. So dürfen Maler, Speicher und Rückgängig ihn behalten, ohne sich abzusprechen. */
class Cubes(private val a: ByteArray, val rev: Int = 0) {
    init { require(a.size == CELLS) }
    operator fun get(cell: Int): Block = Block.ALL[a[cell].toInt()]
    /** Rund um den Kasten liegt das Meer. */
    fun at(x: Int, y: Int, z: Int): Block = if (inside(x, y, z)) this[app.meinplayer.wuerfelwelt.at(x, y, z)] else if (z in 0..1) Block.SEA else Block.AIR
    fun with(e: Edit) = Cubes(a.copyOf().also { it[e.cell] = e.new.ordinal.toByte() }, rev + 1)

    /** Je Säule, welche Höhen ganz zugedeckt sind, als Bits. Danach fragt der Maler bei jedem Würfel mehrmals. */
    val mask: IntArray by lazy { IntArray(SIDE * SIDE).also { m -> for (c in 0 until CELLS) if (this[c].shape == Shape.CUBE) m[c and 255] = m[c and 255] or (1 shl c.cz) } }

    /** Die erste freie Höhe über allem in dieser Säule. */
    fun top(x: Int, y: Int): Int { var z = SIDE; while (z > 0 && at(x, y, z - 1) == Block.AIR) z--; return z }
    /** Der Boden, auf dem man steht, wenn man von [z] hinunterfällt. */
    fun floor(x: Int, y: Int, z: Int): Int { var f = z; while (f > 0 && at(x, y, f - 1) == Block.AIR) f--; return f }
    /** Frei, im Kasten, und mindestens eine Seite berührt etwas. Das Meer trägt auch. */
    fun holds(cell: Int): Boolean {
        if (cell !in 0 until CELLS || this[cell] != Block.AIR) return false
        val x = cell.cx; val y = cell.cy; val z = cell.cz
        return at(x, y, z - 1) != Block.AIR || at(x - 1, y, z) != Block.AIR || at(x + 1, y, z) != Block.AIR || at(x, y - 1, z) != Block.AIR || at(x, y + 1, z) != Block.AIR || at(x, y, z + 1) != Block.AIR
    }
    fun digs(cell: Int) = cell in 0 until CELLS && this[cell].mine

    private val text by lazy { Array(SIDE) { z -> buildString { var i = z shl 8; val end = i + 256; while (i < end) { val b = a[i]; var n = 1; while (i + n < end && a[i + n] == b) n++; append(Block.ALL[b.toInt()].key).append(n); i += n } } } }
    /** Eine Lage als Lauflängen, zum Beispiel „~23.4t2“. Einmal gerechnet und gemerkt, sonst würden alle Inseln bei jedem Tipp neu geschrieben. */
    fun layer(z: Int): String = text[z]

    override fun equals(other: Any?) = other is Cubes && a.contentEquals(other.a)
    override fun hashCode() = a.contentHashCode()

    companion object {
        /** Bis zu dieser Höhe stammt eine fehlende oder kaputte Lage aus der frischen Insel, darüber bleibt sie leer. */
        private const val GROWN = 8
        fun of(layers: Map<Int, String>, land: Land): Cubes {
            val a = ByteArray(CELLS); val fresh = land.fresh
            for (z in 0 until SIDE) { val l = layers[z]?.let(::unroll); for (i in 0 until 256) { val c = z shl 8 or i; a[c] = l?.get(i) ?: if (z < GROWN) fresh.a[c] else 0 } }
            return Cubes(a)
        }
        /** Genau 256 Zellen, sonst null. Ein Zeichen aus einer neueren Fassung wird Stein: So bleibt wenigstens die Form stehen. */
        private fun unroll(text: String): ByteArray? {
            val out = ByteArray(256); var n = 0; var i = 0
            while (i < text.length) {
                val k = text[i++]; if (k.isDigit() || k.isWhitespace()) return null
                var count = 0; val from = i; while (i < text.length && text[i] in '0'..'9' && i - from < 4) count = count * 10 + (text[i++] - '0')
                if (count == 0 || n + count > 256) return null
                val b = (Block.of(k) ?: Block.STONE).ordinal.toByte(); repeat(count) { out[n++] = b }
            }
            return out.takeIf { n == 256 }
        }
    }
}
