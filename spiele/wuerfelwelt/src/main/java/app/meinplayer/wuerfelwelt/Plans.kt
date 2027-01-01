package app.meinplayer.wuerfelwelt

/** Ein Rechenblatt mitten in einer Schicht: So viele braucht es, und wenn das Kind so viele gesetzt hat, wird gefragt. [layer] zählt ab 0. */
class Ask(val layer: Int, val block: Block, val need: Int, val have: Int)

/**
 * Ein Bauplan. Je Schicht ein Text, von unten nach oben; `/` trennt die Reihen, die hinterste zuerst; `.` heisst: hier ist es egal.
 * Eine Schicht mit `_` am Anfang ersetzt den Boden. [open] sind die Plätze, die das Kind selbst herausfindet, dafür gibt es die [question].
 */
class Plan(val id: String, val layers: List<String>, val help: Help, val start: String, val done: String, val asks: List<Ask> = emptyList(), val open: Set<Int> = emptySet(), val question: String? = null) {
    private val rows = layers.map { it.removePrefix("_").split('/') }
    val wide = rows[0][0].length; val deep = rows[0].size; val high = layers.size
    /** So viele Schichten stecken im Boden. */
    val ground = if (layers[0][0] == '_') 1 else 0
    /** Alle Würfel je Schicht, mit Zelle, Material ab Bit 12 und offenem Feld in Bit 20, wie [Scene.want]. Der Kasten beginnt bei 0. */
    val steps: List<IntArray> = rows.mapIndexed { z, l -> l.flatMapIndexed { y, r -> r.mapIndexedNotNull { x, k -> if (k == '.') null else at(x, y, z).let { Scene.want(it, Block.of(k)!!, it in open) } } }.toIntArray() }
    val cells: IntArray = steps.flatMap { it.toList() }.toIntArray()
}

/** Wo ein Plan gebaut wird: [x], [y] in Feldern der Ansicht [rot], [z] ist die Höhe des Bodens. [asked] merkt sich als Bits, für welche Schichten schon gerechnet wurde. */
data class Site(val plan: String, val x: Int, val y: Int, val z: Int, val rot: Int, val asked: Int = 0) {
    /** Die Weltzelle zu einer Zelle des Plans. */
    fun world(p: Plan, cell: Int) = Sight(rot, 8).world(at(x + cell.cx, y + cell.cy, z + cell.cz - p.ground))
}

val PLANS = listOf(
    Plan("turm", listOf("t", "t", "t", "R"), Help.COLOR, "Wir bauen einen kleinen Turm. Immer einen Würfel auf den anderen.", "Der Turm steht. Der Wolli sieht jetzt weit übers Meer."),
    Plan("treppe", listOf("ttt", "tt.", "t.."), Help.COLOR, "Wir bauen eine Treppe. Drei, zwei, eins.", "Die Treppe ist fertig. Hopp, hopp, hopp.", listOf(Ask(0, Block.STONE, 3, 2))),
    Plan("zaun", listOf("RWRWRWR"), Help.COLOR, "Wir bauen einen bunten Zaun. Rot, Weiss, Rot, Weiss.", "So ein schöner bunter Zaun.", open = setOf(at(5, 0, 0), at(6, 0, 0)), question = "Wie geht der bunte Zaun weiter?"),
    Plan("tor", listOf("h..h", "h..h", "bbbb", "Y..Y"), Help.COLOR, "Wir bauen ein Tor. Zwei Pfosten, und ein Balken darüber.", "Das Tor ist offen. Alle dürfen hindurch.", listOf(Ask(2, Block.PLANK, 4, 2))),
    Plan("haus", listOf("bbb/b.b/b.b", "bbb/b.g/b.b", "RRR/RRR/RRR", ".../RRR/..."), Help.COLOR, "Wir bauen ein Haus mit Fenster und Tür.", "Das Haus ist fertig. Klopf, klopf, wer wohnt da?", listOf(Ask(0, Block.PLANK, 7, 5))),
    Plan("brunnen", listOf("iii/iwi/iii", ".../h.h/...", ".../h.h/...", ".../ddd/..."), Help.OUTLINE, "Wir bauen einen Brunnen. Zuerst kommt der Rand aus Ziegeln.", "Der Brunnen ist fertig. Das Wasser ist schön kühl.", listOf(Ask(0, Block.BRICK, 8, 5))),
    Plan("bruecke", listOf("_..www../..www..", "tt...tt/tt...tt", ".bbbbb./.bbbbb.", ".RWRWR./......."), Help.OUTLINE, "Wir bauen eine Brücke. Zuerst kommt der Bach.", "Die Brücke hält. Jetzt kommen alle trocken hinüber.", listOf(Ask(1, Block.STONE, 8, 4), Ask(2, Block.PLANK, 10, 5)), setOf(at(4, 0, 3), at(5, 0, 3)), "Welche Farbe kommt jetzt am Geländer?"),
    Plan("leuchtturm", listOf("RR/RR", "WW/WW", "RR/RR", "WW/WW", "RR/RR", "aa/aa", "dd/dd"), Help.OUTLINE, "Wir bauen einen Leuchtturm. Er hat rote und weisse Streifen.", "Der Leuchtturm leuchtet. Nun findet jedes Boot nach Hause.", listOf(Ask(2, Block.RED, 4, 3)), setOf(at(0, 0, 4), at(1, 0, 4), at(0, 1, 4), at(1, 1, 4)), "Welcher Streifen kommt jetzt?"),
    Plan("schiff", listOf("....../.GGGG./......", ".GGGG./GbbbbG/.GGGG.", "....../...h../......", "....../.WWh../......", "....../..Wh../......", "....../...R../......"), Help.OUTLINE, "Wir bauen ein Schiff mit einem weissen Segel.", "Das Schiff ist fertig. Bitte alle einsteigen.", listOf(Ask(1, Block.GREEN, 10, 7))),
    Plan("baumhaus", listOf(".../.h./...", ".../.h./...", ".../.h./...", "bbb/bhb/bbb", "zzz/zhz/z.z", ".../.h./...", "lll/lll/lll", ".../.l./..."), Help.OUTLINE, "Wir bauen ein Baumhaus, hoch über dem Boden.", "Das Baumhaus ist fertig. Hier oben hört man den Wind.", listOf(Ask(3, Block.PLANK, 8, 6))),
    Plan("katze", listOf("OOOOO/O.O..", "OOOOO/OWO..", "OOO.O/ORO..", "OOO../GOG..", "...../O.O.."), Help.FRAME, "Wir bauen eine grosse Katze.", "Die Katze ist fertig. Hörst du sie schnurren?", listOf(Ask(0, Block.ORANGE, 7, 5), Ask(2, Block.ORANGE, 6, 2))),
    Plan("regenbogen", listOf("RGL.LGR/kk...kk", "RGLLLGR/.......", "RGGGGGR/.......", ".RRRRR./......."), Help.FRAME, "Wir bauen einen Regenbogen. Er steht auf zwei Wolken.", "Der Regenbogen leuchtet über der ganzen Insel.", listOf(Ask(2, Block.GREEN, 5, 3))),
    Plan("rakete", listOf("R.R/.O./R.R", "RWR/WWW/RWR", ".W./WWW/.W.", ".W./WWg/.g.", ".W./WWW/.W.", ".../.R./...", ".../.d./..."), Help.FRAME, "Wir bauen eine Rakete. Sie fliegt bis zum Mond.", "Die Rakete ist fertig. Drei, zwei, eins, los!", listOf(Ask(2, Block.WHITE, 5, 2))),
    Plan("burg", listOf("ttttt/t...t/t.Y.t/t...t/tt.tt", "ttttt/t...t/t.Y.t/t...t/tt.tt", "tbbbt/b...b/b.f.b/b...b/tbbbt", "t.z.t/...../z...z/...../t.z.t", "t...t/...../...../...../t...t", "d...d/...../...../...../d...d"), Help.FRAME, "Wir bauen eine Burg mit vier Türmen und einem Schatz.", "Die Burg ist fertig. Der Schatz ist gut bewacht.", listOf(Ask(0, Block.STONE, 15, 10), Ask(2, Block.PLANK, 12, 10))),
)
fun plan(id: String) = PLANS.firstOrNull { it.id == id }

/** Wie viele Plätze dieser Schicht noch nicht stimmen. Was sonst noch herumsteht, gehört dem Kind und stört nie. */
fun Cubes.missing(p: Plan, s: Site, layer: Int): Int { var n = 0; for (e in p.steps[layer]) if (this[s.world(p, e and 4095)].ordinal != e shr 12 and 255) n++; return n }
/** Die unterste unfertige Schicht; gleich der Zahl aller Schichten, wenn der Plan fertig ist. */
fun Cubes.layer(p: Plan, s: Site): Int { for (i in p.steps.indices) if (missing(p, s, i) > 0) return i; return p.steps.size }
/** Füllt [scene] mit den Plätzen einer Schicht; bei [all] mit dem ganzen Plan, um ihn am Anfang zu zeigen. */
fun Cubes.wants(p: Plan, s: Site, layer: Int, scene: Scene, all: Boolean = false) {
    scene.wants = 0; scene.help = if (all) Help.COLOR else p.help
    for (i in (if (all) p.steps.indices else layer..minOf(layer, p.steps.lastIndex))) for (e in p.steps[i]) { val c = s.world(p, e and 4095); scene.want[scene.wants++] = c or (e and 0xFFF000) or (e and Scene.OPEN) or if (this[c].ordinal == e shr 12 and 255) Scene.DONE else 0 }
}

/**
 * Der Bauplatz nächst bei [near]: überall gleich hoch und fest, und darüber ist nichts. Vorn im Plan zeigt zum Kind; nur wenn das nirgends oder nur hinter Bäumen und Fels passt, wird er gedreht.
 * Ersetzt wird höchstens unberührte Landschaft, nie etwas, was das Kind gebaut hat. Auf den Plätzen in [taken] wird später weitergebaut; dort bleibt jede Säule frei, auch wo noch nichts steht.
 */
fun Cubes.site(p: Plan, land: Land, rot: Int, near: Int, taken: List<Site> = emptyList()): Site? { var best: Site? = null; var least = Float.MAX_VALUE; val held = BooleanArray(SIDE * SIDE)
    for (q in taken) plan(q.plan)?.let { o -> for (y in 0 until o.deep) for (x in 0 until o.wide) held[q.world(o, y * SIDE + x) and 255] = true }
    for (turn in 0..3) { val more = if (turn == 0) 0f else TURNED; if (least > more) site(p, land.fresh, held, rot + turn and 3, near, more, least) { s, d -> best = s; least = d } }; return best }
/** So viel weiter weg darf ein Platz liegen, bevor lieber das Bild gedreht wird. */
private const val TURNED = 16f
/** Was der Bauplatz kostet, weil von hier aus etwas davorsteht (was im Boden steckt, zählt nicht): Ein paar Schritte daneben ist besser als hinter einem Baum. */
private fun Cubes.cover(p: Plan, q: Site, s: Sight): Float { var n = 0; var gone = 0; for (e in p.cells) if (e.cz >= p.ground) { val v = veiled(s, q.world(p, e and 4095)); n += v; if (v == 3) gone++ }; return if (n == 0) 0f else 6 + 80f * n / (3 * p.cells.size) + 25 * gone }
private inline fun Cubes.site(p: Plan, fresh: Cubes, held: BooleanArray, rot: Int, near: Int, more: Float, most: Float, found: (Site, Float) -> Unit) {
    val s = Sight(rot, 8); val eye = Sight(rot, 40); val m = s.turn(near); var least = most
    for (y in 0..SIDE - p.deep) for (x in 0..SIDE - p.wide) {
        val dx = x + (p.wide - 1) / 2f - m.cx; val dy = y + (p.deep - 1) / 2f - m.cy; val d = dx * dx + dy * dy + more; if (d >= least) continue
        val z = s.world(x, y, 0).let { top(it.cx, it.cy) }; if (z < 1 || z + p.high - p.ground > SIDE) continue
        var fits = true
        for (j in y until y + p.deep) for (i in x until x + p.wide) if (fits) { val c = s.world(i, j, z - 1); val b = this[c]; fits = !held[c and 255] && b != Block.SEA && b.shape == Shape.CUBE && top(c.cx, c.cy) == z }
        if (fits && p.ground > 0) for (e in p.steps[0]) if (fits) { val c = s.world(x + e.cx, y + e.cy, z - 1); fits = c.cz > 0 && this[c] == fresh[c] }
        if (fits) { val q = Site(p.id, x, y, z, rot); val all = d + cover(p, q, eye); if (all < least) { least = all; found(q, all) } }
    }
}
