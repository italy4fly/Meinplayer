package app.meinplayer.inselretter

/** Die Kacheln, aus denen ein Plan besteht: vier Pfeile und das Aufladen. */
enum class Go(val dir: Dir?) { UP(Dir.UP), DOWN(Dir.DOWN), LEFT(Dir.LEFT), RIGHT(Dir.RIGHT), TAKE(null) }
/** Eine Kachel auf dem Band. [n] sagt, wie oft sie hintereinander gilt. */
data class Tile(val go: Go, val n: Int = 1)
/** So viele Kacheln haben auf dem Band Platz, und wie oft eine Kachel höchstens gilt. */
const val SLOTS = 10
const val SLOTS_TWO = 8
const val MOST_TIMES = 5
/** So viel von einer Sorte passt auf den Wagen. */
const val CARGO = 5

/**
 * Wie es auf der Insel gerade steht. Unveränderlich: Jeder Schritt ergibt einen neuen Stand, darum lässt sich jeder Weg noch einmal fahren, zurücknehmen und durchrechnen.
 * @param at wo die Helfer stehen
 * @param load was auf ihren Wagen liegt, je Sorte drei Bits
 * @param open welche Erdhügel und Nebelfelder schon frei sind
 * @param down die Zugbrücke ist unten
 * @param gone was es nur einmal gab und schon aufgeladen ist
 * @param need je Tier, was noch fehlt; 0 heisst zufrieden, unter 0 sitzt es auf einem Wagen
 * @param raft das Feld, an dem die Fähre wartet
 */
data class Scene(val at: List<Int>, val load: List<Int>, val open: Long, val down: Boolean, val gone: Long, val need: List<Int>, val raft: Int) {
    val done get() = need.all { it == 0 }
    fun carries(who: Int, g: Goods) = load[who] shr (g.ordinal * 3) and 7
    fun aboard(who: Int) = need.indices.filter { need[it] == -1 - who }
    fun isOpen(c: Int) = open shr c and 1L == 1L
    fun isGone(c: Int) = gone shr c and 1L == 1L
}

fun Isle.scene(helpers: Int = starts.size) = Scene(starts.take(helpers), List(helpers) { 0 }, 0, false, 0, friends.map { if (it.wish.goods != null) it.n else 1 }, grounds.indexOf(Ground.FERRY))

/** Was auf der Fahrt geschieht, Stück für Stück. */
enum class Act(val ticks: Int) {
    MOVE(36), DIG(66), LIGHT(66), CALL(60), SAIL(44), CRANK(84), TAKE(44), LOOK(60), HELP(96), GIVE(40), BOARD(84), HOME(100),
    /** Hier geht es nicht weiter: Der Helfer hält an, schaut und überlegt. */
    WALL(90),
}
/** Ein Stück der Fahrt. [slot] und [turn] sagen, zu welcher Kachel es gehört, [before] und [after], wie es davor und danach aussieht. */
class Beat(val act: Act, val who: Int, val dir: Dir?, val slot: Int, val turn: Int, val before: Scene, val after: Scene, val cell: Int, val friend: Int = -1, val goods: Goods? = null, val ticks: Int = act.ticks)

private fun Scene.put(who: Int, c: Int) = copy(at = at.toMutableList().also { it[who] = c })
private fun Scene.want(i: Int, n: Int) = copy(need = need.toMutableList().also { it[i] = n })
private fun Scene.pack(who: Int, g: Goods, by: Int) = copy(load = load.toMutableList().also { it[who] += by shl (g.ordinal * 3) })

/** Ob [h] so, wie es jetzt ist, auf dieses Feld fahren kann. Freiräumen zählt mit. */
fun Isle.free(s: Scene, c: Int, h: Helper): Boolean = when (val g = grounds[c]) {
    Ground.TREE -> false
    Ground.DRAW -> s.down || h.skill == Ground.WATER
    Ground.EARTH, Ground.FOG -> s.isOpen(c) || h.skill == g
    Ground.WATER, Ground.ROCK -> h.skill == g
    // Mit der Fähre fährt man, darum steht hier nur, wer ohne sie hinüberkommt.
    Ground.FERRY -> h.skill == Ground.WATER
    else -> true
}

/** Wo die Fähre von [c] aus in dieser Richtung hinführt, oder -1. */
internal fun Isle.landing(c: Int, d: Dir): Int { var at = c; while (grounds[at] == Ground.FERRY) at = d.from(at) ?: return -1; return at }

/** Ein Pfeil: genau ein Feld weiter, oder mit der Fähre bis ans andere Ufer. null heisst: Hier geht es so nicht weiter. */
fun Isle.move(s: Scene, who: Int, h: Helper, d: Dir, slot: Int = 0, turn: Int = 0, out: MutableList<Beat>? = null): Scene? {
    var now = s; val from = s.at[who]; val c = d.from(from) ?: return null; val g = grounds[c]
    fun beat(act: Act, next: Scene, cell: Int, friend: Int = -1, goods: Goods? = null, ticks: Int = act.ticks) { out?.add(Beat(act, who, d, slot, turn, now, next, cell, friend, goods, ticks)); now = next }
    val to: Int
    if (g == Ground.FERRY && h.skill != Ground.WATER) {
        to = landing(c, d); if (to < 0 || !free(s, to, h)) return null
        val far = Dir.entries.first { it.dx == -d.dx && it.dy == -d.dy }.from(to)!!
        // Liegt das Floss am anderen Ufer, kommt es zuerst herüber.
        if (now.raft != c) beat(Act.CALL, now.copy(raft = c), c)
        val fields = kotlin.math.abs(to - from) / if (d.dy == 0) 1 else COLS
        beat(Act.SAIL, now.put(who, to).copy(raft = far), to, ticks = Act.SAIL.ticks * fields)
    } else {
        if (!free(s, c, h)) return null
        to = c
        if ((g == Ground.EARTH || g == Ground.FOG) && !s.isOpen(c)) beat(if (g == Ground.EARTH) Act.DIG else Act.LIGHT, now.copy(open = now.open or (1L shl c)), c)
        beat(Act.MOVE, now.put(who, to), to)
    }
    if (grounds[to] == Ground.CRANK && !now.down) beat(Act.CRANK, now.copy(down = true), to)
    for (i in friends.indices) { val f = friends[i]; val need = now.need[i]
        if (f.home == to && need == -1 - who) beat(Act.HOME, now.want(i, 0), to, i)
        if (f.cell != to || need <= 0) continue
        when (val w = f.wish.goods) {
            null -> if (f.wish == Wish.VISIT) beat(Act.HELP, now.want(i, 0), to, i) else beat(Act.BOARD, now.want(i, -1 - who), to, i)
            else -> while (now.need[i] > 0 && now.carries(who, w) > 0) beat(Act.GIVE, now.pack(who, w, -1).want(i, now.need[i] - 1), to, i, w).also { if (now.need[i] == 0) beat(Act.HELP, now, to, i) }
        }
    }
    return now
}

/** Aufladen: ein Stück, wenn hier etwas liegt. Liegt hier nichts, schaut sich der Helfer nur um, und die Fahrt geht weiter. */
fun Isle.take(s: Scene, who: Int, slot: Int = 0, turn: Int = 0, out: MutableList<Beat>? = null): Scene {
    val c = s.at[who]; val g = grounds[c].goods
    val next = if (g == null || s.isGone(c) || s.carries(who, g) >= CARGO) s else s.pack(who, g, 1).let { if (g == Goods.BALL) it.copy(gone = it.gone or (1L shl c)) else it }
    out?.add(Beat(if (next === s) Act.LOOK else Act.TAKE, who, null, slot, turn, s, next, c, goods = g)); return next
}

enum class End { DONE, SHORT, WALL }
/** Eine ganze Fahrt, schon zu Ende gerechnet. [who], [slot] und [turn] sagen, wie weit der Plan reicht, [wall], was im Weg war (null am Rand der Karte). */
class Tour(val beats: List<Beat>, val end: End, val who: Int, val slot: Int, val turn: Int, val wall: Ground?, val last: Scene)

/** Fährt die Pläne der Reihe nach ab: zuerst der erste Helfer bis zu seinem Ende, dann der zweite. */
fun Isle.drive(crew: List<Helper>, plans: List<List<Tile>>, from: Scene = scene(crew.size)): Tour {
    val out = ArrayList<Beat>(); var s = from; var at = Triple(0, 0, 0)
    for (who in crew.indices) for ((slot, tile) in plans[who].withIndex()) for (turn in 0 until tile.n) {
        if (s.done) return Tour(out, End.DONE, who, slot, turn, null, s)
        at = Triple(who, slot, turn + 1); val d = tile.go.dir
        s = if (d == null) take(s, who, slot, turn, out) else move(s, who, crew[who], d, slot, turn, out) ?: run {
            out += Beat(Act.WALL, who, d, slot, turn, s, s, s.at[who]); val c = d.from(s.at[who])
            // Fährt die Fähre an ein Ufer, an dem man nicht aussteigen kann, ist dort das Hindernis.
            return Tour(out, End.WALL, who, slot, turn, c?.let { if (grounds[it] == Ground.FERRY) landing(it, d).let { l -> if (l < 0) Ground.WATER else grounds[l] } else grounds[it] }, s)
        }
    }
    return Tour(out, if (s.done) End.DONE else End.SHORT, at.first, at.second, at.third, null, s)
}

/** Wohin die Pfeile zeigen, so wie das Kind sie gelegt hat und ohne zu verraten, ob es dort weitergeht. Nur die Fähre zählt schon als Ganzes, sonst sähe der Weg falsch aus. */
fun Isle.trace(from: Int, plan: List<Tile>, h: Helper): List<Int> = buildList {
    var at = from; add(at)
    for (t in plan) { val d = t.go.dir ?: continue; repeat(t.n) { var c = d.from(at) ?: return@repeat; if (grounds[c] == Ground.FERRY && h.skill != Ground.WATER) c = landing(c, d).takeIf { it >= 0 } ?: c; at = c; add(at) } }
}

/** Wer eine Kachel weiterlegen will, fragt hier: der kürzeste Rest des Plans von [from] an, je Schritt der Helfer und seine Kachel. null, wenn es mit diesen Helfern nicht geht. */
fun Isle.solve(crew: List<Helper>, times: Boolean, from: Scene = scene(crew.size), who: Int = 0): List<Pair<Int, Tile>>? {
    class Node(val s: Scene, val who: Int, val before: Node?, val tile: Tile?)
    // Was der letzte Helfer selbst frei machen kann, hält ihn nie auf. Zählte es mit, gäbe es auf einer Insel voller Erdhügel unendlich viele Stände.
    val easy = grounds.indices.fold(0L) { m, i -> if (grounds[i] == crew.last().skill) m or (1L shl i) else m }
    fun same(s: Scene, w: Int) = if (w == crew.lastIndex && s.open and easy != 0L) s.copy(open = s.open and easy.inv()) else s
    val seen = HashSet<Pair<Scene, Int>>(); val open = ArrayDeque<Node>()
    fun add(s: Scene, w: Int, before: Node?, tile: Tile?) { for (k in w until crew.size) { if (!seen.add(same(s, k) to k)) break; open += Node(s, k, before, tile) } }
    // Mehr aufladen als gewünscht hilft nie und machte die Suche nur gross.
    fun wanted(s: Scene, g: Goods) = friends.indices.sumOf { if (friends[it].wish.goods == g) s.need[it].coerceAtLeast(0) else 0 } - crew.indices.sumOf { s.carries(it, g) }
    add(from, who, null, null)
    while (open.isNotEmpty()) {
        val n = open.removeFirst()
        if (n.s.done) return generateSequence(n) { it.before }.mapNotNull { k -> k.tile?.let { k.before!!.who to it } }.toList().asReversed()
        for (go in Go.entries) { var s = n.s
            for (k in 1..if (times) MOST_TIMES else 1) {
                val d = go.dir
                s = if (d == null) { val g = grounds[s.at[n.who]].goods ?: break; if (wanted(s, g) <= 0) break; take(s, n.who).takeIf { it != s } ?: break } else move(s, n.who, crew[n.who], d) ?: break
                add(s, n.who, n, Tile(go, k)); if (s.done) break
            }
        }
    }
    return null
}
