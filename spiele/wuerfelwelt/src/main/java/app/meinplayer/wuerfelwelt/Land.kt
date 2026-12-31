package app.meinplayer.wuerfelwelt

/** Die drei Landschaften. `.` Meer, `1` Strand, `2` Wiese, `T` Wiese mit Baum, `a` bis `e` immer höherer Fels. */
enum class Land(private val map: String, private val sparks: List<Int>) {
    MEADOW("""
        ................
        ...aabbb11......
        ..aabcdcb211....
        .1aabccba2221...
        .12aabba22T221..
        .122aac22222T1..
        .122222222222211
        .12222222222221.
        .T2222222222221.
        .12222222222221.
        .12222222222221.
        ..22222222222211
        ..12222222222211
        ...122222222111.
        .....1112211....
        ................""", listOf(at(4, 5, 3), at(6, 2, 4), at(6, 3, 4))),
    BAY("""
        ................
        ......11111.....
        ....112T22211...
        ...12222222T21..
        ..1222222222221.
        .1222222222222b.
        .12222222222abb.
        .1T22222222aabc.
        .12222222222abb.
        .1222222222221..
        .11222222222211.
        ..11...22222211.
        ...1....112211..
        ....1...11111...
        .....1111.......
        ................""", listOf(at(14, 8, 3), at(13, 7, 3))),
    PEAKS("""
        ................
        ..bbb.....aab...
        .bcddb1.1abcdb..
        .bdeec2222cedb..
        .abddb2222bccb..
        .1aab22T222aaT1.
        .12222222222221.
        .12222222222221.
        .12222222222221.
        .T2222222222221.
        .12222222222221.
        .12222222222221.
        ..122222222221..
        ...11222222111..
        .....111111.....
        ................""", listOf(at(5, 3, 3), at(3, 3, 6), at(11, 3, 5)));

    val rows = map.trimIndent().lines()

    /** Die Insel, wie sie aus dem Meer kommt. */
    val fresh: Cubes by lazy {
        val a = ByteArray(CELLS); fun put(x: Int, y: Int, z: Int, b: Block) { a[at(x, y, z)] = b.ordinal.toByte() }
        for (y in 0 until SIDE) for (x in 0 until SIDE) { val k = rows[y][x]
            if (k == '.') { put(x, y, 0, Block.SEA); put(x, y, 1, Block.SEA); continue }
            put(x, y, 0, Block.BED)
            when (k) { '1' -> put(x, y, 1, Block.SAND); '2', 'T' -> { put(x, y, 1, Block.STONE); put(x, y, 2, Block.EARTH) }; else -> for (z in 1..k - 'a' + 3) put(x, y, z, Block.STONE) } }
        for (y in 0 until SIDE) for (x in 0 until SIDE) if (rows[y][x] == 'T') { for (z in 3..5) put(x, y, z, Block.TRUNK); put(x, y, 6, Block.LEAF)
            for (d in 0..3) { val i = x + (1 - d) % 2; val j = y + (2 - d) % 2; put(i, j, 5, Block.LEAF) } }
        for (s in sparks) a[s] = Block.SPARK.ordinal.toByte()
        Cubes(a)
    }
    val treasure get() = sparks
}
