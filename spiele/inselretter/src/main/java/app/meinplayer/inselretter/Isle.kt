package app.meinplayer.inselretter

import app.meinplayer.spiel.Noun
import app.meinplayer.spiel.das
import app.meinplayer.spiel.der
import app.meinplayer.spiel.die

/** Acht mal fünf Felder: So bleibt jedes gross genug für einen kleinen Finger, und niemand muss schieben. */
const val COLS = 8
const val ROWS = 5
const val CELLS = COLS * ROWS

/** Was auf einem Feld ist. Der Buchstabe steht so auch im Spielstand. */
enum class Ground(val key: Char) {
    WATER('.'), LAND('#'), TREE('T'), ROCK('R'), EARTH('E'), FOG('F'), BRIDGE('='), DRAW('D'), CRANK('K'), FERRY('f'), HOUSE('H'), APPLES('A'), BLANKETS('B'), BALL('O'), LANTERNS('L'), START('S'), SECOND('Z');

    /** Was man hier aufladen kann. */
    val goods get() = when (this) { APPLES -> Goods.APPLE; BLANKETS -> Goods.BLANKET; BALL -> Goods.BALL; LANTERNS -> Goods.LANTERN; else -> null }
    /** Alles, was auf dem Wasser liegt statt auf der Insel. */
    val wet get() = this == WATER || this == BRIDGE || this == DRAW || this == FERRY

    companion object { fun of(key: Char) = entries.firstOrNull { it.key == key } }
}

enum class Goods(val word: Noun, val many: String) { APPLE(der("Apfel"), "Äpfel"), BLANKET(die("Decke"), "Decken"), BALL(der("Ball"), "Bälle"), LANTERN(die("Laterne"), "Laternen") }

/** Die vier vom Inselboot. Jeder fährt über Wiesen, Brücken und mit der Fähre, und jeder kann eine Sache, die sonst niemand kann: Er kommt über [skill] hinweg. */
enum class Helper(val called: String, val kind: String, val skill: Ground, val spoken: String) {
    OTTER("Tamo", "Otter", Ground.WATER, "Tamo, der Otter. Sein Wagen kann schwimmen."),
    BADGER("Runa", "Dächsin", Ground.EARTH, "Runa, die Dächsin. Sie gräbt sich durch jeden Erdhügel."),
    IBEX("Jorin", "Steinbock", Ground.ROCK, "Jorin, der Steinbock. Er klettert über Felsen."),
    OWL("Nelja", "Eule", Ground.FOG, "Nelja, die Eule. Ihre Laterne vertreibt den Nebel."),
}

/** Wer Hilfe braucht. [swims]: Diese Tiere dürfen auch im Wasser warten. */
enum class Beast(val word: Noun, val swims: Boolean = false) {
    LAMB(das("Lamm")), DUCK(die("Ente"), true), RABBIT(der("Hase", "Hasen")), TURTLE(die("Schildkröte"), true), PIG(das("Ferkel")), HEDGEHOG(der("Igel")),
    FROG(der("Frosch"), true), KITTEN(das("Kätzchen")), FOX(der("kleine Fuchs", "kleinen Fuchs")), MOUSE(die("Maus")), CALF(das("Kalb")), SEAL(die("Robbe"), true),
}

/** Was ein Tier sich wünscht: Besuch, nach Hause gebracht werden oder etwas gebracht bekommen. */
enum class Wish(val goods: Goods?) { VISIT(null), HOME(null), APPLE(Goods.APPLE), BLANKET(Goods.BLANKET), BALL(Goods.BALL), LANTERN(Goods.LANTERN) }

/** Ein Tier auf der Insel. [n] zählt, wie viel es sich wünscht, [home] ist das Feld mit seinem Haus. */
data class Friend(val beast: Beast, val cell: Int, val wish: Wish = Wish.VISIT, val n: Int = 1, val home: Int = -1)

/** Die fünf Gegenden. Sie sehen verschieden aus, gelten aber alle nach denselben Regeln. */
enum class Land(val spoken: String) { MEADOW("Die Wieseninseln."), LAGOON("Die blaue Bucht."), CLIFFS("Die Felseninseln."), ORCHARD("Die Apfelinseln."), MIST("Die Nebelinseln.") }

fun cell(x: Int, y: Int) = y * COLS + x
val Int.col get() = this % COLS
val Int.row get() = this / COLS

/** Eine Insel mit allem, was darauf steht. Sie ändert sich beim Fahren nie; was unterwegs geschieht, steht in [Scene]. */
data class Isle(val cells: String, val friends: List<Friend>, val land: Land = Land.MEADOW) {
    operator fun get(c: Int) = Ground.of(cells[c])!!
    val grounds by lazy { List(CELLS) { get(it) } }
    val starts by lazy { listOf(Ground.START, Ground.SECOND).map { cells.indexOf(it.key) }.filter { it >= 0 } }
    fun with(c: Int, g: Ground) = copy(cells = cells.replaceRange(c, c + 1, g.key.toString()))
    fun friend(c: Int) = friends.firstOrNull { it.cell == c }
    /** Über eine Brücke geht es von links nach rechts oder von oben nach unten, je nachdem, wo Land liegt. */
    fun across(c: Int): Boolean { fun firm(d: Dir): Boolean = d.from(c)?.let { !grounds[it].wet || grounds[it] == grounds[c] } ?: false
        return firm(Dir.LEFT) || firm(Dir.RIGHT) || !(firm(Dir.UP) || firm(Dir.DOWN)) }

    fun write() = cells + "|" + friends.joinToString(";") { "${it.beast},${it.cell},${it.wish},${it.n},${it.home}" } + "|" + land
    companion object {
        /** Liest nur, was als Insel taugt: vierzig bekannte Felder und genau einen Hafen für das Inselboot. */
        fun read(text: String): Isle? {
            val f = text.split('|'); val cells = f[0]
            if (cells.length != CELLS || cells.any { Ground.of(it) == null } || cells.count { it == Ground.START.key } != 1) return null
            val friends = f.getOrNull(1).orEmpty().split(';').mapNotNull { part ->
                val q = part.split(','); fun n(i: Int) = q.getOrNull(i)?.trim()?.toIntOrNull()
                Friend(Beast.entries.firstOrNull { it.name == q[0] } ?: return@mapNotNull null, n(1)?.takeIf { it in 0 until CELLS } ?: return@mapNotNull null, Wish.entries.firstOrNull { it.name == q.getOrNull(2) } ?: Wish.VISIT, (n(3) ?: 1).coerceIn(1, MOST_WISHED), n(4) ?: -1)
            }.distinctBy { it.cell }.take(MOST_FRIENDS)
            return Isle(cells, friends, Land.entries.firstOrNull { it.name == f.getOrNull(2) } ?: Land.MEADOW).tidy()
        }
        /** Zum Aufschreiben der Einsätze: fünf Zeilen mit je acht Zeichen. */
        fun draw(land: Land, picture: String, vararg friends: Friend) = Isle(picture.trimIndent().lines().joinToString("") { it.padEnd(COLS, '.') }, friends.toList(), land)
    }
}

/** Mehr als drei Tiere auf einer Insel überblickt niemand mehr. */
const val MOST_FRIENDS = 3
const val MOST_WISHED = 5

enum class Dir(val dx: Int, val dy: Int) { UP(0, -1), DOWN(0, 1), LEFT(-1, 0), RIGHT(1, 0);
    /** Das Nachbarfeld, oder null am Rand der Karte. */
    fun from(c: Int): Int? { val x = c.col + dx; val y = c.row + dy; return if (x in 0 until COLS && y in 0 until ROWS) cell(x, y) else null }
}

/** Räumt auf, was nach einer Änderung nicht mehr zusammenpasst: Tiere ohne Boden, Wünsche, die niemand erfüllen könnte. */
fun Isle.tidy(): Isle {
    val stay = friends.filter { f -> val g = grounds[f.cell]; g == Ground.LAND || g == Ground.WATER && f.beast.swims }
    val houses = (0 until CELLS).filter { grounds[it] == Ground.HOUSE }
    return copy(friends = stay.map { f ->
        val goods = f.wish.goods
        when {
            f.wish == Wish.HOME -> if (houses.isEmpty()) f.copy(wish = Wish.VISIT, home = -1) else if (f.home in houses) f else f.copy(home = houses.minBy { h -> kotlin.math.abs(h.col - f.cell.col) + kotlin.math.abs(h.row - f.cell.row) })
            goods != null && grounds.none { it.goods == goods } -> f.copy(wish = Wish.VISIT, n = 1, home = -1)
            f.wish == Wish.BALL -> f.copy(n = 1, home = -1)
            else -> f.copy(home = -1)
        }
    })
}
