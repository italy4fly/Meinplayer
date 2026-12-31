package app.meinplayer.wuerfelwelt

import kotlin.math.PI
import kotlin.math.sin
import kotlin.random.Random

/** Was Mumpel gerade tut. Meistens gräbt er irgendwo unter der Insel und ist nicht zu sehen. */
enum class MumpelAct { AWAY, PEEK, BRING, POINT, SLEEP }

/** Wie ein Wolli gerade aussieht. */
enum class Pose { SIT, BLINK, GLAD, SLEEP }

/**
 * Wer auf der Insel lebt. Reine Rechnung in festen Schritten: Die Wollis spazieren über alles, was gebaut wird, über Stufen von einem Würfel, und nachts suchen sie sich ein Dach.
 * Sie versperren nie etwas. Kommt ein Würfel dorthin, wo einer sitzt, hüpft er obenauf.
 */
class Folk(land: Land, count: Int, seed: Int, val calm: Boolean) {
    /** [at] ist die Zelle, in der er steht, [to] die nächste, [walk] der Weg dorthin von 0 bis 1. */
    class Wolli(val look: Int, var at: Int) {
        var to = at; var walk = 0f; var rest = 0; var glad = 0; var blink = 0; var asleep = false
        internal val path = IntArray(24); internal var left = 0
        /** Weltfelder mit Komma, [z] ist die Höhe der Füsse. */
        val x get() = at.cx + (to.cx - at.cx) * walk
        val y get() = at.cy + (to.cy - at.cy) * walk
        val z get() = at.cz + (to.cz - at.cz) * smooth(walk)
        /** So hoch über dem Boden ist er gerade beim Hüpfen. */
        val hop get() = (if (walk > 0) .22f * sin(walk * PI.toFloat()) else 0f) + if (glad > 0) .30f * kotlin.math.abs(sin(glad * PI.toFloat() / 18)) else 0f
        val pose get() = if (asleep) Pose.SLEEP else if (glad > 0) Pose.GLAD else if (blink < 7) Pose.BLINK else Pose.SIT
        private fun smooth(k: Float) = k * k * (3 - 2 * k)
    }
    private val dice = Random(seed)
    val all = ArrayList<Wolli>(MOST)
    var act = MumpelAct.AWAY; private set
    var place = 0; private set
    /** Seit wann Mumpel das tut. */
    var since = 0; private set
    private var tick = 0
    private val seen = IntArray(CELLS); private var stamp = 0; private val from = IntArray(CELLS); private val queue = IntArray(512)

    init { repeat(count.coerceIn(0, MOST)) { all += Wolli((it * 7 + seed).mod(LOOKS), start(land.fresh)) } }
    private fun start(w: Cubes): Int { repeat(400) { val x = 3 + dice.nextInt(10); val y = 6 + dice.nextInt(7); val c = at(x, y, minOf(w.top(x, y), SIDE - 1)); if (w.stands(c) && c.cz == 3 && all.none { it.at == c }) return c }; return spot(w, at(8, 8, 3)) }

    /** Setzt einen Wolli an eine bestimmte Stelle, zum Beispiel oben auf den Fels. */
    fun put(i: Int, cell: Int) { val f = all.getOrNull(i) ?: return; f.at = cell; f.to = cell; f.walk = 0f; f.left = 0; f.rest = 100_000 }

    fun step(world: Cubes, dark: Boolean) {
        tick++; since++
        for (i in all.indices) { val f = all[i]; settle(f, world)
            if (f.glad > 0) f.glad--; f.blink = (tick + i * 47) % 230
            if (f.to != f.at) { f.walk += if (f.to.cz == f.at.cz) .034f else .045f; if (f.walk >= 1f) { f.at = f.to; f.walk = 0f; onward(f, world) } }
            else if (f.rest > 0) { f.rest--; if (dark && !f.asleep && f.rest < 100_000 && covered(world, f.at)) f.asleep = true }
            // Höchstens einer überlegt sich in diesem Schritt ein neues Ziel.
            else if (tick % all.size == i) { if (dark && (covered(world, f.at) || f.asleep)) f.asleep = true else { wander(f, world, dark); if (f.left > 0) onward(f, world); f.rest = if (dark) 90 else 160 + dice.nextInt(420) } }
            if (!dark && f.asleep) { f.asleep = false; f.rest = 40 + dice.nextInt(100) } }
        if (act == MumpelAct.BRING && since > BRING) act(MumpelAct.AWAY) else if (act == MumpelAct.PEEK && since > PEEK) act(MumpelAct.AWAY)
    }
    private fun act(a: MumpelAct) { act = a; since = 0 }

    private fun onward(f: Wolli, w: Cubes) { if (f.left == 0) return; val n = f.path[--f.left]; if (w.stands(n) && near(w, f.at, n)) { f.to = n; f.walk = 0f } else f.left = 0 }
    /** Die Welt kann sich unter ihm verändert haben: Er steht danach wieder auf festem Boden, nie in einem Würfel und nie im Meer. */
    private fun settle(f: Wolli, w: Cubes) {
        if (f.to != f.at && !w.stands(f.to)) { f.to = f.at; f.walk = 0f; f.left = 0 }
        if (w.stands(f.at)) return
        if (f.to != f.at) { f.at = f.to; f.walk = 0f; f.left = 0; return }
        val x = f.at.cx; val y = f.at.cy
        val z = if (w[f.at] != Block.AIR) w.top(x, y) else w.floor(x, y, f.at.cz); val c = if (z < SIDE) at(x, y, z) else -1
        val n = if (c >= 0 && w.stands(c)) c else spot(w, f.at); f.at = n; f.to = n; f.walk = 0f; f.left = 0
    }
    /** Der nächste Platz, auf dem man überhaupt stehen kann. */
    private fun spot(w: Cubes, near: Int): Int { var best = near; var least = Int.MAX_VALUE; for (y in 0 until SIDE) for (x in 0 until SIDE) { val z = w.top(x, y); if (z >= SIDE) continue; val c = at(x, y, z); val d = (x - near.cx) * (x - near.cx) + (y - near.cy) * (y - near.cy); if (d < least && w.stands(c)) { least = d; best = c } }; return best }
    private fun near(w: Cubes, a: Int, b: Int): Boolean = kotlin.math.abs(a.cx - b.cx) + kotlin.math.abs(a.cy - b.cy) == 1 && when (b.cz - a.cz) { 0 -> true; 1 -> w.at(a.cx, a.cy, a.cz + 1) == Block.AIR; -1 -> w.at(b.cx, b.cy, b.cz + 1) == Block.AIR; else -> false }

    /** Sucht im Umkreis von acht Feldern. Tagsüber lockt alles, was hoch ist, nachts alles, was ein Dach hat. */
    private fun wander(f: Wolli, w: Cubes, dark: Boolean) {
        stamp++; var head = 0; var tail = 0; queue[tail++] = f.at; seen[f.at] = stamp; from[f.at] = -1; var goal = -1; var best = -1
        while (head < tail) { val c = queue[head++]; val worth = dice.nextInt(100) + if (dark) (if (covered(w, c)) 1000 else 0) else c.cz * 9
            if (c != f.at && worth > best) { best = worth; goal = c }
            for (d in 0..3) { val x = c.cx + (1 - d) % 2; val y = c.cy + (2 - d) % 2; if (x !in 0 until SIDE || y !in 0 until SIDE || kotlin.math.abs(x - f.at.cx) + kotlin.math.abs(y - f.at.cy) > 8) continue
                for (z in c.cz + 1 downTo c.cz - 1) { if (z !in 1 until SIDE) continue; val n = at(x, y, z); if (seen[n] == stamp || !w.stands(n) || !near(w, c, n) || tail == queue.size) continue; seen[n] = stamp; from[n] = c; queue[tail++] = n } } }
        f.left = 0; if (goal < 0 || dark && best < 1000) return
        var n = 0; var c = goal; while (c >= 0 && c != f.at) { n++; c = from[c] }
        // Vom Ziel zurück: Im Weg steht das Ende zuerst. Ist er länger als der Platz dafür, geht er nur den Anfang.
        c = goal; var skip = n - f.path.size; while (c != f.at) { if (skip-- <= 0) f.path[f.left++] = c; c = from[c] }
    }

    /** Dort wurde gebaut: Wer da sitzt, hüpft obenauf. */
    fun covered(cell: Int, world: Cubes) { for (f in all) if (f.at == cell || f.to == cell) { settle(f, world); f.glad = 18; f.asleep = false } }
    /** Angetippt: hüpft und quiekt. Ergibt, ob dort überhaupt jemand sass. */
    fun hop(near: Int): Boolean { for (f in all) if (f.at == near || f.at == near + 256) { f.glad = 36; f.asleep = false; return true }; return false }
    /** Der erste Wolli geht genau diesen Weg. */
    fun lead(vararg cells: Int) { val f = all.firstOrNull() ?: return; f.left = 0; for (i in cells.indices.reversed()) if (f.left < f.path.size) f.path[f.left++] = cells[i]; f.rest = 60; if (f.left > 0) { f.to = f.path[--f.left]; f.walk = 0f } }
    fun mumpel(act: MumpelAct, cell: Int) { place = cell; act(act) }
    /** Ein neuer Wolli zieht dort ein und freut sich. */
    fun movesIn(cell: Int) { if (all.size < MOST) all += Wolli((all.size * 7 + 3).mod(LOOKS), cell).also { it.glad = 54; it.rest = 400 } else all.last().let { it.at = cell; it.to = cell; it.walk = 0f; it.left = 0; it.glad = 54 } }
    fun sleep(world: Cubes, rot: Int) { for (f in all) { f.asleep = true; f.rest = 1000 }; if (act != MumpelAct.SLEEP) mumpel(MumpelAct.SLEEP, if (act != MumpelAct.AWAY && free(world, place)) place else bed(world, rot)) }
    private fun free(w: Cubes, c: Int) = w.stands(c) && all.none { it.at == c || it.to == c }
    /** Mumpels Schlafplatz: auf der Wiese, wo ihn von hier aus niemand verdeckt und wo keiner schläft. */
    private fun bed(w: Cubes, rot: Int): Int { val s = Sight(rot, 40); val m = s.world(8, 9, 3); var best = spot(w, m); var least = Int.MAX_VALUE
        for (y in 0 until SIDE) for (x in 0 until SIDE) { val z = w.top(x, y); if (z >= SIDE) continue; val c = at(x, y, z); val d = (x - m.cx) * (x - m.cx) + (y - m.cy) * (y - m.cy) + 12 * kotlin.math.abs(z - 3); if (d < least && free(w, c) && w.veiled(s, c) == 0) { least = d; best = c } }
        return best }

    companion object { const val MOST = 12; const val LOOKS = 24; const val BRING = 90; const val PEEK = 240 }
}

/** Hier kann jemand stehen: frei, fester Boden darunter, nicht auf dem Wasser. */
fun Cubes.stands(c: Int): Boolean { if (c < 256 || c >= CELLS || this[c] != Block.AIR) return false; val b = this[c - 256]; return b != Block.AIR && b != Block.SEA && b != Block.WATER && b != Block.ROOF && b != Block.FENCE }
/** Ein Dach über dem Kopf. */
private fun covered(w: Cubes, c: Int) = w.mask[c and 255] shr c.cz != 0
