package app.meinplayer.inselretter

/** Womit das Kind seine Insel malt. */
enum class Paint(val ground: Ground?, val spoken: String) {
    LAND(Ground.LAND, "Wiese."), WATER(Ground.WATER, "Wasser."), BRIDGE(Ground.BRIDGE, "Eine Brücke."),
    TREE(Ground.TREE, "Ein Baum."), ROCK(Ground.ROCK, "Ein Felsen."), EARTH(Ground.EARTH, "Ein Erdhügel."), FOG(Ground.FOG, "Nebel."),
    HOUSE(Ground.HOUSE, "Ein Haus."), APPLES(Ground.APPLES, "Ein Apfelbaum."), BEAST(null, "Ein Tier, das Hilfe braucht."), START(Ground.START, "Hier fährt das Inselboot los.")
}

/** Eine neue Insel ist schon ein kleines Stück Wiese mit Hafen, damit niemand vor dem leeren Meer sitzt. */
val FRESH = Isle.draw(Land.MEADOW, """
    ........
    ..####..
    ..S###..
    ..####..
    ........""")

/** Malt ein Feld. Der Hafen bleibt immer da: Er zieht nur um. Nochmals dasselbe auf dasselbe Feld macht wieder Wiese daraus. Die Wiese nimmt auch ein Tier weg, aber nur mit [tap]: Ein Strich, der darüber hinwegführt, lässt es stehen. */
fun Isle.paint(c: Int, p: Paint, beast: Beast = Beast.LAMB, tap: Boolean = true): Isle {
    val old = grounds[c]
    if (p == Paint.START) return if (old == Ground.START) this else copy(cells = cells.replace(Ground.START.key, Ground.LAND.key), friends = friends.filter { it.cell != c }).with(c, Ground.START).tidy()
    if (old == Ground.START) return this
    if (p == Paint.BEAST) {
        val here = friend(c); if (here != null) return copy(friends = friends.map { if (it === here) wish(here) else it }).tidy()
        // Wer schwimmen kann, darf ins Wasser, für alle anderen kommt ein Stück Wiese dazu.
        val base = if (old == Ground.LAND || old == Ground.WATER && beast.swims) this else with(c, Ground.LAND)
        return base.copy(friends = (friends + Friend(beast, c)).takeLast(MOST_FRIENDS)).tidy()
    }
    if (p == Paint.LAND && old == Ground.LAND) return if (tap) copy(friends = friends.filter { it.cell != c }) else this
    return with(c, if (old == p.ground && p.ground != Ground.WATER) Ground.LAND else p.ground!!).let { if (p == Paint.WATER) it.copy(friends = friends.filter { f -> f.cell != c }) else it }.tidy()
}

/** Der nächste Wunsch, der auf dieser Insel auch zu erfüllen ist: Besuch, ein bis drei Äpfel, nach Hause. */
private fun Isle.wish(f: Friend): Friend {
    val all = listOf(f.copy(wish = Wish.VISIT, n = 1, home = -1)) + (if (Ground.APPLES in grounds) (1..3).map { f.copy(wish = Wish.APPLE, n = it, home = -1) } else emptyList()) + if (Ground.HOUSE in grounds) listOf(f.copy(wish = Wish.HOME, n = 1, home = -1)) else emptyList()
    return all[(all.indexOfFirst { it.wish == f.wish && it.n == f.n } + 1) % all.size]
}

/** Wohin ein Helfer kommen muss, damit allen geholfen ist. Bei den Äpfeln genügt irgendein Baum. */
private fun Isle.goals() = friends.flatMap { f -> listOfNotNull(listOf(f.cell), listOf(f.home).takeIf { f.home >= 0 }, f.wish.goods?.let { g -> (0 until CELLS).filter { grounds[it].goods == g } }) }.distinct()

/** So weit ragt ein Ding über sein Feld hinaus, in Feldern. */
private val Ground.above get() = when (this) { Ground.HOUSE, Ground.APPLES -> .55f; Ground.TREE, Ground.ROCK, Ground.EARTH -> .32f; else -> 0f }

/** Das Ding oder Tier, dessen Bild der Punkt [x], [y] berührt oder um höchstens [near] verfehlt, oder -1. Alles zählt in Feldern, und es zählt nur, was die Wiese wegnehmen kann. */
fun Isle.beside(x: Float, y: Float, near: Float): Int {
    fun far(c: Int): Float { val dx = maxOf(c.col - x, x - c.col - 1, 0f); val dy = maxOf(c.row - grounds[c].above - y, y - c.row - 1, 0f) * DEEP; return dx * dx + dy * dy }
    return (0 until CELLS).filter { when (grounds[it]) { Ground.LAND -> friend(it) != null; Ground.WATER, Ground.START -> false; else -> true } }.minByOrNull(::far)?.takeIf { far(it) <= near * near } ?: -1
}

/** Wie weit es von [from] zu jedem Feld ist, gerechnet in Umbauten: Wo [h] schon fahren kann, kostet es nichts. Zurück kommt auch, über welches Feld. */
private fun Isle.costs(from: Int, h: Helper): Pair<IntArray, IntArray> {
    val far = IntArray(CELLS) { Int.MAX_VALUE }; val via = IntArray(CELLS) { -1 }; far[from] = 0; val open = ArrayDeque<Int>().also { it += from }; val s = scene(1)
    // Jeder Schritt kostet noch eine Kleinigkeit, sonst machte der Weg unnötige Schlenker.
    while (open.isNotEmpty()) { val c = open.removeFirst(); for (d in Dir.entries) { val q = d.from(c) ?: continue; val f = far[c] + 1 + if (free(s, q, h)) 0 else if (grounds[q].wet) 200 else 300; if (f < far[q]) { far[q] = f; via[q] = c; open += q } } }
    return far to via
}

/** Wer allein auf dieser Insel allen helfen kann. */
fun Isle.reach() = Helper.entries.filter { h -> val far = costs(starts[0], h).first; goals().all { g -> g.any { far[it] < 200 } } }

/** Was auf der Insel fehlt, damit ein Weg entsteht: diese Felder werden zur Brücke oder zur Wiese. */
class Mend(val isle: Isle, val cells: List<Int>, val bridge: Boolean)

/** Sucht den kleinsten Umbau, mit dem ein Helfer überall hinkommt. Wasser bekommt eine Brücke, das ist das Schönste; nur wo das nichts nützt, wird etwas zur Wiese. */
fun Isle.mend(): Mend? = Helper.entries.map { h ->
    var now = this; val changed = ArrayList<Int>()
    for (goal in goals()) { val (far, via) = now.costs(starts[0], h); var c = goal.minBy { far[it] }; val s = scene(1)
        while (c != starts[0]) { if (!now.free(s, c, h)) { changed += c; now = now.with(c, if (now.grounds[c].wet) Ground.BRIDGE else Ground.LAND) }; c = via[c] } }
    Mend(now, changed, changed.any { now.grounds[it] == Ground.BRIDGE })
}.filter { it.isle.reach().isNotEmpty() }.minByOrNull { m -> m.cells.sumOf { c -> (if (m.isle.grounds[c] == Ground.BRIDGE) 2 else 3).toInt() } }

/** Würfelt eine Insel, auf der es immer etwas zu helfen gibt. Dieselbe Zahl ergibt immer dieselbe. */
fun surprise(turn: Int): Isle {
    val r = java.util.Random(turn * 7919L + 17)
    repeat(60) {
        val g = CharArray(CELLS) { '.' }; fun put(c: Int, k: Char) { g[c] = k }
        // Zwei runde Inseln, dazwischen Wasser.
        val sides = listOf(1 + r.nextInt(2) to 2, 5 + r.nextInt(2) to 1 + r.nextInt(3))
        for ((mx, my) in sides) for (y in 0 until ROWS) for (x in 0 until COLS) { val d = (x - mx) * (x - mx) * .8f + (y - my) * (y - my); if (d < 2.6f + r.nextFloat() * 1.3f) put(cell(x, y), '#') }
        val start = cell(sides[0].first - 1, 2); put(start, 'S')
        val y = 2; for (x in sides[0].first..sides[1].first) if (g[cell(x, y)] == '.' && r.nextInt(3) > 0) put(cell(x, y), '=')
        fun spot(): Int { repeat(40) { val c = r.nextInt(CELLS); if (g[c] == '#') return c }; return -1 }
        for (k in "TT" + "TRREEFA H".filter { it != ' ' && r.nextInt(2) == 0 }) { val c = spot(); if (c >= 0) put(c, k) }
        var isle = Isle(String(g), emptyList(), Land.entries[r.nextInt(Land.entries.size)])
        repeat(1 + r.nextInt(2)) { val c = spot(); if (c >= 0 && kotlin.math.abs(c.col - start.col) > 1 && isle.friend(c) == null) { var f = Friend(Beast.entries[r.nextInt(Beast.entries.size)], c); repeat(r.nextInt(6)) { f = isle.wish(f) }; isle = isle.copy(friends = isle.friends + f) } }
        isle = isle.tidy(); if (isle.friends.isNotEmpty() && isle.reach().isNotEmpty()) return isle
    }
    return FRESH.paint(cell(4, 2), Paint.BEAST)
}
