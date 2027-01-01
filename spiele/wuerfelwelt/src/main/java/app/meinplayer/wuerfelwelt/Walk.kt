package app.meinplayer.wuerfelwelt

import app.meinplayer.spiel.Key

/** Der Rahmen der Fernbedienung, in Feldern der jetzigen Ansicht: rechts ist +x, unten ist +y. [s] ist die Höhe, auf der er steht, [z] der gemeinte Würfel, [dir] woher er kam. */
data class Step(val x: Int, val y: Int, val s: Int, val z: Int, val dir: Int = 0) {
    fun cell(rot: Int) = Sight(rot, 8).world(at(x, y, z.coerceIn(0, SIDE - 1)))
}

private val DX = intArrayOf(0, 1, 0, -1, 0); private val DY = intArrayOf(0, 0, 1, 0, -1)
private fun dir(k: Key) = when (k) { Key.RIGHT -> 1; Key.DOWN -> 2; Key.LEFT -> 3; Key.UP -> 4; Key.OK -> 0 }
private fun world(x: Int, y: Int, rot: Int) = at(when (rot) { 0 -> x; 1 -> y; 2 -> 15 - x; else -> 15 - y }, when (rot) { 0 -> y; 1 -> 15 - x; 2 -> 15 - y; else -> x }, 0)
private fun Cubes.top(x: Int, y: Int, rot: Int) = world(x, y, rot).let { top(it.cx, it.cy) }
private fun Cubes.floor(x: Int, y: Int, z: Int, rot: Int) = world(x, y, rot).let { floor(it.cx, it.cy, z) }
private fun Cubes.full(x: Int, y: Int, z: Int, rot: Int) = z in 0 until SIDE && this[world(x, y, rot) or (z shl 8)] != Block.AIR
private fun ok(x: Int, y: Int) = x in 0 until SIDE && y in 0 until SIDE

/** Setzen: Der Platz liegt auf dem, was dort steht, aber höchstens einen tiefer als hier. So baut OK, rechts, OK, rechts eine Brücke. */
fun Cubes.build(at: Step, k: Key, rot: Int): Step { val d = dir(k); val x = at.x + DX[d]; val y = at.y + DY[d]; if (d == 0 || !ok(x, y)) return at; val z = maxOf(top(x, y, rot), top(at.x, at.y, rot) - 1); return Step(x, y, z, z, d) }
/** Nach dem Setzen steht der Rahmen obenauf. */
fun Cubes.built(at: Step, rot: Int): Step { val z = top(at.x, at.y, rot); return at.copy(s = z, z = z) }

/** Schaufel: Vor einer Wand meint der Rahmen ihren Fuss, damit man hineingraben kann. Nochmals dieselbe Taste steigt hinauf, Würfel um Würfel, damit sich jeder anwählen lässt. */
fun Cubes.dig(at: Step, k: Key, rot: Int): Step {
    val d = dir(k); if (d == 0) return at
    if (at.dir == d && at.z >= at.s && full(at.x, at.y, at.z, rot)) over(at, rot)?.let { return it }
    val x = at.x + DX[d]; val y = at.y + DY[d]; if (!ok(x, y)) return at
    return if (full(x, y, at.s, rot)) front(x, y, at.s, d, rot) else ground(x, y, at.s, d, rot)
}
/** Was in derselben Säule als Nächstes darüber steht. Auf dem obersten Würfel ist man oben, und von dort geht es weiter. */
private fun Cubes.over(at: Step, rot: Int): Step? { val t = top(at.x, at.y, rot); val z = (at.z + 1 until t).firstOrNull { full(at.x, at.y, it, rot) } ?: return null; return at.copy(s = if (z == t - 1) t else at.s, z = z) }
private fun Cubes.front(x: Int, y: Int, s: Int, d: Int, rot: Int): Step { val t = top(x, y, rot); return if (t >= s + 2) Step(x, y, s, s, d) else Step(x, y, t, t - 1, d) }
private fun Cubes.ground(x: Int, y: Int, s: Int, d: Int, rot: Int): Step { val f = floor(x, y, s, rot); return Step(x, y, f, maxOf(f - 1, 0), d) }

/** Nach dem Graben: im Gang weiter geradeaus, sonst hinauf, solange darüber noch etwas steht, und erst dann zum nächsten Würfel darunter. So schwebt kein Turm, den man unten anfängt. */
fun Cubes.dug(at: Step, rot: Int): Step {
    if (at.z == at.s) { val x = at.x + DX[at.dir]; val y = at.y + DY[at.dir]; if (at.dir != 0 && ok(x, y) && full(x, y, at.s, rot)) return front(x, y, at.s, at.dir, rot) }
    if (at.z >= at.s) over(at, rot)?.let { return it }
    return ground(at.x, at.y, minOf(at.s, at.z), at.dir, rot)
}

/** Stellt den Rahmen über eine Weltzelle, zum Beispiel nach dem Drehen oder wenn zwischen Schaufel und Material gewechselt wird. */
fun Cubes.settle(cell: Int, dig: Boolean, rot: Int): Step { val v = Sight(rot, 8).turn(cell); val t = top(cell.cx, cell.cy); return Step(v.cx, v.cy, t, if (dig) maxOf(t - 1, 0) else t) }
