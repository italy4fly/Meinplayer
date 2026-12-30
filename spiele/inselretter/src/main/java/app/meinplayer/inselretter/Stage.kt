package app.meinplayer.inselretter

import android.graphics.Canvas
import android.graphics.Paint
import app.meinplayer.spiel.CREAM
import app.meinplayer.spiel.PALETTE
import app.meinplayer.spiel.Sprite
import app.meinplayer.spiel.WHITE
import app.meinplayer.spiel.alpha
import app.meinplayer.spiel.light
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlin.math.sqrt

internal fun ease(k: Float) = k.coerceIn(0f, 1f).let { it * it * (3 - 2 * it) }

/** Stellt eine Insel und alle, die sich darauf bewegen, auf die Bühne. Hier wird nichts gemalt, nur Fertiges hingestellt, und in keinem Bild etwas angelegt. */
class Stage(private val kit: Kit, val cast: Cast, private val x0: Float, private val y0: Float, private val calm: Boolean) {
    private val u = kit.u; private val isle = cast.isle; private val row = DEEP * u
    private val q = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG); private val pen = Paint(Paint.ANTI_ALIAS_FLAG)
    private val hx = FloatArray(2); private val hy = FloatArray(2); private val up = FloatArray(2); private val wet = FloatArray(2); private val roll = FloatArray(2)
    private val face = arrayOf(Dir.RIGHT, Dir.RIGHT)
    /** So steht es da, wenn noch niemand losgefahren ist. */
    val start = isle.scene(1)
    private val swim = isle.friends.map { isle.grounds[it.cell].wet }
    // Wartet gleich darüber noch jemand, rückt die Blase zur Seite.
    private val aside = FloatArray(isle.friends.size) { i -> val c = isle.friends[i].cell; if (isle.friends.any { it.cell == c - COLS }) if (c.col > 0) -.52f else .52f else 0f }
    private fun px(c: Int) = x0 + (c.col + .5f) * u
    private fun py(c: Int) = y0 + (c.row + .5f) * row

    private fun put(c: Canvas, s: Sprite, x: Float, y: Float, a: Float = 1f) { q.alpha = (a * 255).toInt().coerceIn(0, 255); c.drawBitmap(s.bitmap, x - s.x, y - s.y, q) }
    private fun put(c: Canvas, s: Sprite, x: Float, y: Float, sx: Float, sy: Float, a: Float = 1f, turn: Float = 0f) { c.save(); c.translate(x, y); if (turn != 0f) c.rotate(turn); c.scale(sx, sy); put(c, s, 0f, 0f, a); c.restore() }

    /** Steht auf dem Feld schon jemand oder etwas, hält der Wagen ein wenig davor. */
    private fun side(c: Int, s: Scene, who: Int): Float { for (i in isle.friends.indices) if (isle.friends[i].cell == c && (s.need[i] >= 0 && isle.friends[i].wish != Wish.HOME || s.need[i] > 0)) return -.17f; return if (s.at.size > 1 && s.at[1 - who] == c) if (who == 0) -.18f else .20f else 0f }
    private fun fore(c: Int, s: Scene): Float { val g = isle.grounds[c]; if (g == Ground.HOUSE || g == Ground.APPLES || g == Ground.BLANKETS || g == Ground.LANTERNS) return .34f; for (i in isle.friends.indices) if (isle.friends[i].cell == c) return .22f; return .14f }
    private fun high(c: Int) = if (isle.grounds[c] == Ground.ROCK) .50f else 0f
    private fun deep(c: Int, s: Scene) = when (isle.grounds[c]) { Ground.WATER, Ground.FERRY -> 1f; Ground.DRAW -> if (s.down) 0f else 1f; else -> 0f }

    /** Der Weg, wie ihn die Kacheln zeigen: kleine Trittsteine von Feld zu Feld, am Ende ein Ring. */
    fun trail(c: Canvas, way: IntArray, col: Int, t: Float) {
        pen.style = Paint.Style.FILL
        for (i in 0 until way.lastIndex) { val ax = px(way[i]); val ay = py(way[i]) + u * .14f; val bx = px(way[i + 1]); val by = py(way[i + 1]) + u * .14f; val n = maxOf(1, (maxOf(abs(bx - ax), abs(by - ay)) / (u * .31f)).toInt())
            for (k in 1..n) { val f = k / (n + 0f); val x = ax + (bx - ax) * f; val y = ay + (by - ay) * f; pen.color = alpha(0xFF2A3A5A.toInt(), .30f); c.drawOval(x - u * .085f, y - u * .050f, x + u * .085f, y + u * .080f, pen); pen.color = WHITE; c.drawOval(x - u * .085f, y - u * .065f, x + u * .085f, y + u * .055f, pen); pen.color = col; c.drawOval(x - u * .055f, y - u * .044f, x + u * .055f, y + u * .034f, pen) } }
        val e = way.last(); val r = u * (.36f + if (calm) 0f else .025f * sin(t * .07f)); pen.style = Paint.Style.STROKE; pen.strokeWidth = u * .085f; pen.color = WHITE; c.drawOval(px(e) - r, py(e) + u * .14f - r * .72f, px(e) + r, py(e) + u * .14f + r * .72f, pen); pen.strokeWidth = u * .045f; pen.color = col; c.drawOval(px(e) - r, py(e) + u * .14f - r * .72f, px(e) + r, py(e) + u * .14f + r * .72f, pen); pen.style = Paint.Style.FILL
    }

    fun ground(c: Canvas, s: Scene, beat: Beat?, k: Float, t: Float) {
        put(c, cast.land, x0, y0)
        for (i in 0 until CELLS) { val g = isle.grounds[i]
            if (g == Ground.DRAW) { val left = i.col == 0 || isle.grounds[i - 1] != Ground.DRAW; val falls = beat?.act == Act.CRANK
                if (s.down) put(c, kit.lowered(), px(i), py(i)) else if (falls && k > .55f) { val f = ease((k - .55f) / .4f); put(c, kit.raised(left), px(i), py(i), 1f, 1f - f, 1f - f); put(c, kit.lowered(), px(i), py(i), f) } else if (left || i.col == COLS - 1 || isle.grounds[i + 1] != Ground.DRAW) put(c, kit.raised(left), px(i), py(i)) }
            else if (g == Ground.EARTH && (s.isOpen(i) || beat?.act == Act.DIG && beat.cell == i)) put(c, kit.open(), px(i), py(i)) }
        if (!calm) for (i in 0..1) { val w = u * 16; val x = (t * .16f * u / 60 + i * w * .55f) % w - u * 3; put(c, kit.shadow(), x0 + x, y0 + u * (1.0f + i * 1.9f)) }
    }

    /**
     * @param t läuft immer weiter, [k] ist der Anteil des laufenden Stücks der Fahrt
     * @param think was dem Helfer gerade durch den Kopf geht
     */
    fun actors(c: Canvas, s: Scene, crew: List<Helper>, cars: Array<Car?>, beat: Beat?, k: Float, t: Float, mode: Mode, think: Tour?, joy: Float, active: Int) {
        val e = ease(k); var raftX = if (s.raft >= 0) px(s.raft) else 0f; var raftY = if (s.raft >= 0) py(s.raft) else 0f
        for (w in crew.indices) { val at = s.at[w]; val b = beat?.takeIf { it.who == w }
            hx[w] = px(at) + side(at, s, w) * u; hy[w] = py(at) + fore(at, s) * u; up[w] = high(at); wet[w] = if (crew[w].skill == Ground.WATER) deep(at, s) else 0f
            if (b != null) { b.dir?.let { face[w] = it }
                if (b.act == Act.MOVE || b.act == Act.SAIL) { val to = b.after.at[w]; val f = if (b.act == Act.SAIL) e else k; val x1 = px(to) + side(to, b.after, w) * u; val y1 = py(to) + fore(to, b.after) * u
                    if (b.act == Act.SAIL) { hx[w] = px(at) + (px(to) - px(at)) * f; hy[w] = py(at) + u * .14f + (py(to) - py(at)) * f; raftX = hx[w]; raftY = hy[w] - u * .12f; wet[w] = 0f }
                    else { hx[w] += (x1 - hx[w]) * f; hy[w] += (y1 - hy[w]) * f; val a = up[w]; val z = high(to); up[w] = a + (z - a) * ease(if (z > a) f * 1.5f else f * 1.5f - .5f); val d = if (crew[w].skill == Ground.WATER) deep(to, s) else 0f; wet[w] += (d - wet[w]) * f }
                    roll[w] = (hx[w] - x0 + hy[w] - y0) / (kit.crew.radius(crew[w]) * u) * 57.3f }
                else if (b.act == Act.DIG || b.act == Act.LIGHT) { val push = .16f * ease(k * 3); hx[w] += b.dir!!.dx * push * u; hy[w] += b.dir.dy * push * row; if (b.act == Act.DIG && !calm) hx[w] += sin(t * 1.1f) * u * .012f }
                else if (b.act == Act.WALL) { val push = .13f * sin((k * 2.2f).coerceAtMost(1f) * PI.toFloat()); hx[w] += b.dir!!.dx * push * u; hy[w] += b.dir.dy * push * row }
                else if (b.act == Act.CALL) { val f = b.before.raft; raftX = px(f) + (px(b.cell) - px(f)) * e; raftY = py(f) + (py(b.cell) - py(f)) * e } }
            else if (beat == null && face[w] == Dir.UP) face[w] = Dir.DOWN }
        if (s.raft >= 0) put(c, kit.raft(), raftX, raftY + if (calm) 0f else sin(t * .045f) * u * .015f)
        for (r in 0 until ROWS) {
            for (i in r * COLS until (r + 1) * COLS) { val z = cast.stand[i] ?: continue; val g = isle.grounds[i]
                if (g == Ground.EARTH) { if (s.isOpen(i)) continue; if (beat?.act == Act.DIG && beat.cell == i) { put(c, z, px(i), py(i) + u * .12f * e, 1f + .08f * e, 1f - e); continue } }
                if (g == Ground.BALL && (s.isGone(i) || beat?.act == Act.TAKE && beat.cell == i && k > .1f)) continue
                if (g == Ground.CRANK && beat?.act == Act.CRANK) put(c, z, px(i), py(i), 1f + .02f * sin(t * .5f), 1f) else put(c, z, px(i), py(i))
                cast.signs[i]?.let { put(c, it, px(i) - u * .24f, py(i) - u * .60f) } }
            for (i in isle.friends.indices) friend(c, i, r, s, beat, k, t, mode, joy)
            for (w in crew.indices) if (((hy[w] - y0) / row).toInt().coerceIn(0, ROWS - 1) == r) car(c, w, s, crew, cars, beat, k, t, mode, think, joy)
            for (i in r * COLS until (r + 1) * COLS) if (isle.grounds[i] == Ground.FOG) { val lit = beat?.act == Act.LIGHT && beat.cell == i; val a = if (s.isOpen(i)) 0f else if (lit) 1f - e else 1f; if (a < 1f) put(c, kit.lamp(), px(i), py(i), 1f - a); if (a > 0f) for (l in 0..1) put(c, kit.fog(l), px(i) + (if (calm) 0f else sin(t * .012f + i * 1.3f + l * 2) * u * .07f) + (1 - a) * (if (l == 0) -1 else 1) * u * .5f, py(i), a) }
        }
        // Die Blasen kommen zuletzt: Was jemand möchte, verdeckt kein Baum.
        if (mode != Mode.JOY) for (i in isle.friends.indices) { val f = isle.friends[i]; val n = s.need[i]; if (n <= 0 || beat?.act == Act.HELP && beat.friend == i || beat?.act == Act.BOARD && beat.friend == i) continue; val near = near(f.cell); val o = if (calm) 0f else sin(t * .05f + i * 2) * u * .018f
            put(c, cast.wishes[i][(if (f.wish.goods == null) 1 else n) - 1], px(f.cell) + near * u * .22f + aside[i] * u, py(f.cell) - u * ((if (f.beast == Beast.RABBIT) .80f else .62f) - abs(aside[i]) * .55f + near * .36f) + o) }
        if (mode == Mode.PLAN && think?.end == End.WALL) { val w = think.who; if (w == active) put(c, kit.thought(think.wall), hx[w] + u * .12f, hy[w] - u * (up[w] + if (crew[w] == Helper.IBEX) 1.02f else .84f) + if (calm) 0f else sin(t * .05f) * u * .02f) }
        fly(c, s, beat, k, t)
        if (joy > 0f) party(c, t, joy)
    }
    private fun near(cell: Int): Float { var most = 0f; for (w in hx.indices) { if (hx[w] == 0f) continue; val dx = (hx[w] - px(cell)) / u; val dy = (hy[w] - py(cell)) / u; most = maxOf(most, 1.3f - sqrt(dx * dx + dy * dy) * 1.15f) }; return most.coerceIn(0f, 1f) }

    private fun friend(c: Canvas, i: Int, r: Int, s: Scene, beat: Beat?, k: Float, t: Float, mode: Mode, joy: Float) {
        val f = isle.friends[i]; val b = beat?.takeIf { it.friend == i }; val home = f.wish == Wish.HOME && s.need[i] == 0
        if (s.need[i] < 0) { if (b?.act == Act.HOME) { if (f.home.row != r) return; val e = ease(k * 1.6f); val x = hx[b.who] + (px(f.home) + u * .22f - hx[b.who]) * e; val y = hy[b.who] - u * .3f + (py(f.home) + u * .30f - hy[b.who] + u * .3f) * e - sin(e * PI.toFloat()) * u * .25f; put(c, cast.beasts[i][1], x, y, .62f + .23f * e, .62f + .23f * e) }; return }
        val at = if (home) f.home else f.cell; if (at.row != r) return
        val near = if (home) 1f else near(at); var x = px(at) + near * u * .22f; var y = py(at) + u * (if (home) .30f else .13f) - near * u * (if (home) 0f else .06f); val glad = s.need[i] == 0 || b?.act == Act.HELP || b?.act == Act.GIVE && k > .6f
        if (b?.act == Act.BOARD) { val e = ease(k * 1.4f); x += (hx[b.who] - u * .2f - x) * e; y += (hy[b.who] - u * .22f - y) * e - sin(e * PI.toFloat()) * u * .3f; put(c, cast.beasts[i][1], x, y, 1f - .38f * e, 1f - .38f * e); return }
        val hop = if (calm) 0f else if (b?.act == Act.HELP || b?.act == Act.HOME) abs(sin(k * 9f)) * .13f * (1 - k * .4f) else if (joy > 0 && glad) abs(sin(t * .11f + i)) * .10f * joy else 0f
        val breath = if (calm) 0f else .012f * sin(t * .04f + i * 2.1f)
        // Wer auf die Fahrt wartet, hüpft ab und zu ein kleines bisschen, damit man ihn findet.
        val call = if (!calm && !glad && mode == Mode.PLAN) { val p = (t + i * 130) % 420; if (p < 40) sin(p / 40 * PI.toFloat()) * .05f else 0f } else 0f
        val z = if (home) .85f else 1f - .06f * near
        put(c, cast.beasts[i][if (glad) 1 else 0], x, y - (hop + call) * u, z * (1 - breath), z * (1 + breath))
        if (swim[i]) put(c, kit.foam(), x, y + u * .01f, .78f + breath, .9f)
    }

    private fun car(c: Canvas, w: Int, s: Scene, crew: List<Helper>, cars: Array<Car?>, beat: Beat?, k: Float, t: Float, mode: Mode, think: Tour?, joy: Float) {
        val v = cars[crew[w].ordinal] ?: return; val d = face[w]; val flip = if (d == Dir.LEFT) -1f else 1f; val runs = beat?.who == w && (beat.act == Act.MOVE)
        val mood = if (joy > 0 || beat?.who == w && (beat.act == Act.HELP || beat.act == Act.HOME)) 1 else if (think?.who == w && think.end == End.WALL || beat?.who == w && (beat.act == Act.WALL || beat.act == Act.LOOK)) 2 else 0
        val shake = if (calm) 0f else if (runs) sin(t * .9f) * .008f else if (beat?.who == w && beat.act == Act.CRANK) sin(t * .4f) * .012f else sin(t * .045f + w) * .004f
        val sail = wet[w]; val y = hy[w] - (up[w] + shake) * u + sail * u * (.05f + if (calm) 0f else .012f * sin(t * .06f)); val x = hx[w]; val size = .96f
        if (up[w] == 0f && sail < .5f) { pen.color = alpha(0xFF2A4A3A.toInt(), .22f); c.drawOval(x - u * .42f, y - u * .05f, x + u * .42f, y + u * .07f, pen) }
        // Wer mitfährt, sitzt hinten.
        for (i in isle.friends.indices) if (s.need[i] == -1 - w && !(beat?.act == Act.HOME && beat.friend == i)) put(c, cast.beasts[i][1], x - (if (d == Dir.UP || d == Dir.DOWN) .16f else .25f * flip) * u, y - u * .24f, .62f, .62f)
        if (beat?.who == w && beat.act == Act.LIGHT) put(c, kit.shine(), x + beat.dir!!.dx * u * .5f, y - u * .5f + beat.dir.dy * row * .5f, 1f + k, 1f + k, sin(k * PI.toFloat()))
        when (d) {
            Dir.UP -> put(c, v.back, x, y, size, size); Dir.DOWN -> put(c, v.front[mood], x, y, size, size)
            else -> { put(c, v.side[mood], x, y, size * flip, size); if (sail < .5f) for (e in -1..1 step 2) put(c, v.wheel, x + e * v.axle * size, y - v.radius * size + shake * u, size, size, 1f, if (runs) roll[w] else 0f) }
        }
        if (sail > .05f) put(c, kit.foam(), x, y - u * .02f, 1.05f, 1f, sail)
        // Was geladen ist, sieht man über dem Wagen, eines neben dem anderen zum Mitzählen.
        var n = 0; for (g in Goods.entries) n += s.carries(w, g); if (n > 0) { val step = u * .24f; val y1 = y - u * if (crew[w] == Helper.IBEX) 1.20f else if (crew[w] == Helper.OWL) 1.08f else .92f; val x1 = x - (n - 1) * step / 2; pen.color = alpha(0xFF2A4A5A.toInt(), .28f); c.drawRoundRect(x1 - step * .72f, y1 - u * .13f, x1 + (n - 1) * step + step * .72f, y1 + u * .17f, u * .15f, u * .15f, pen); pen.color = CREAM; c.drawRoundRect(x1 - step * .72f, y1 - u * .15f, x1 + (n - 1) * step + step * .72f, y1 + u * .15f, u * .15f, u * .15f, pen); var at = 0; for (g in Goods.entries) for (j in 0 until s.carries(w, g)) put(c, kit.goods(g), x1 + at++ * step, y1) }
    }

    /** Was durch die Luft kommt: Äpfel auf den Wagen, Herzen vom Tier, Erde vom Graben. */
    private fun fly(c: Canvas, s: Scene, beat: Beat?, k: Float, t: Float) {
        val b = beat ?: return; val w = b.who; val e = ease(k * 1.25f)
        when (b.act) {
            Act.TAKE -> { val x = px(b.cell); val y = py(b.cell) - u * if (b.goods == Goods.BALL) .1f else .55f; put(c, kit.goods(b.goods!!), x + (hx[w] - x) * e, y + (hy[w] - u * .95f - y) * e - sin(e * PI.toFloat()) * u * .3f, 1.25f, 1.25f, if (k > .9f) (1 - k) * 10 else 1f) }
            Act.GIVE -> { val x = px(b.cell) + u * .22f; val y = py(b.cell) - u * .15f; val x1 = hx[w]; val y1 = hy[w] - u * .95f; put(c, kit.goods(b.goods!!), x1 + (x - x1) * e, y1 + (y - y1) * e - sin(e * PI.toFloat()) * u * .35f, 1.25f, 1.25f, if (k > .85f) (1 - k) * 6.6f else 1f) }
            Act.HELP, Act.HOME -> { val at = if (b.act == Act.HOME) isle.friends[b.friend].home else b.cell; for (i in 0..4) { val f = (k * 1.5f - i * .1f); if (f <= 0f || f >= 1f) continue; put(c, kit.heart(), px(at) + u * (.12f + (i * 2 % 5 - 2) * .26f + .06f * sin(f * 6 + i)), py(at) - u * (.55f + f * .7f), .8f + .7f * ease(f * 3), .8f + .7f * ease(f * 3), 1 - ease((f - .6f) * 2.5f)) } }
            Act.DIG -> for (i in 0..5) { val f = (k * 2.2f + i * .17f) % 1f; put(c, kit.puff(), px(b.cell) + u * (i - 2.5f) * .16f * (1 + f), py(b.cell) - u * f * .35f, .6f + f, .6f + f, (1 - f) * (1 - ease((k - .8f) * 5))) }
            Act.LOOK, Act.WALL -> put(c, kit.thought(if (b.act == Act.LOOK) Ground.LAND else wallOf(b)), hx[w] + u * .12f, hy[w] - u * (up[w] + if (crewHigh(w)) 1.02f else .84f), 1f, 1f, ease(k * 3) * if (b.act == Act.LOOK) 1 - ease((k - .8f) * 5) else 1f)
            else -> Unit
        }
    }
    private var ibex = 0
    private fun crewHigh(w: Int) = ibex shr w and 1 == 1
    /** Merkt sich, wer Hörner hat: Über denen beginnt die Gedankenblase weiter oben. */
    fun crew(crew: List<Helper>) { ibex = 0; for (i in crew.indices) if (crew[i] == Helper.IBEX) ibex = ibex or (1 shl i) }
    private fun wallOf(b: Beat): Ground? = b.dir!!.from(b.cell)?.let { isle.grounds[it] }

    /** Blütenblätter und Herzen schweben langsam herunter. */
    private fun party(c: Canvas, t: Float, joy: Float) { if (calm) return; for (i in 0..21) { val f = (t * .0032f + i * .618f) % 1f; val a = joy * sin(f * PI.toFloat()); put(c, kit.petal(i % 6), x0 + u * ((i * 2.37f) % 8f + .3f * sin(t * .02f + i)), y0 + u * (f * 4.4f - .5f), 2.1f, 1.3f + .8f * sin(t * .06f + i), a, t * .8f + i * 40) } }

    /** Zwei Möwen kommen ab und zu vorbei. */
    fun gulls(c: Canvas, w: Float, t: Float) { if (calm) return; for (i in 0..1) { val f = (t + i * 260) % 2400 / 1500; if (f < 1f) put(c, kit.gull(), -u + f * (w + 2 * u), y0 + u * (.2f + i * .5f - f * .8f) + sin(t * .03f + i) * u * .1f, 1f, .75f + .25f * sin(t * .14f + i * 2)) } }
    /** Der Vorschlag beim Bauen: Hier fehlt noch etwas, damit jemand hinkommt. */
    fun ghost(c: Canvas, m: Mend, t: Float) { val a = if (calm) .8f else .62f + .25f * sin(t * .06f); for (i in m.cells.indices) { val g = m.cells[i]; put(c, kit.shine(), px(g), py(g)); put(c, if (m.isle.grounds[g] == Ground.BRIDGE) kit.plank(m.isle.across(g)) else kit.meadow(), px(g), py(g), a); frame(c, g, t) } }
    /** Hier wartet ein Platz auf das erste Tier. */
    fun call(c: Canvas, cell: Int, t: Float) { put(c, kit.shine(), px(cell), py(cell)); frame(c, cell, t) }
    /** Ein ruhig atmender Rahmen um ein Feld, damit man es auch vom Sofa aus sieht. */
    private fun frame(c: Canvas, cell: Int, t: Float) { val o = u * (.04f + if (calm) 0f else .025f * sin(t * .06f)); val x = x0 + cell.col * u; val y = y0 + cell.row * row; pen.style = Paint.Style.STROKE; for (i in 0..1) { pen.strokeWidth = u * if (i == 0) .10f else .055f; pen.color = if (i == 0) WHITE else 0xFFF2A03D.toInt(); c.drawRoundRect(x - o, y - o, x + u + o, y + row + o, u * .2f, u * .2f, pen) }; pen.style = Paint.Style.FILL }
    /** Der Held aus dem Kino wartet am Hafen und freut sich mit. */
    fun guest(c: Canvas, who: Guest, s: Scene, t: Float) { val at = isle.starts[0]; if (at in s.at) return; c.save(); c.translate(px(at), py(at) + u * .12f); who.draw(c, u * .95f, t, true, false, calm); c.restore() }
    fun cursor(c: Canvas, cell: Int) { val x = x0 + cell.col * u; val y = y0 + cell.row * row; pen.style = Paint.Style.STROKE; pen.strokeWidth = u * .13f; pen.color = app.meinplayer.spiel.NAVY; c.drawRoundRect(x, y, x + u, y + row, u * .2f, u * .2f, pen); pen.strokeWidth = u * .08f; pen.color = 0xFFFFC93C.toInt(); c.drawRoundRect(x, y, x + u, y + row, u * .2f, u * .2f, pen); pen.style = Paint.Style.FILL }
    companion object { val TRAIL = intArrayOf(light(PALETTE[4], .05f), light(PALETTE[5], .05f)) }
}

/** Die Heimatinsel mit allen, die dort wohnen. */
class HomeStage(private val kit: Kit, private val w: Float, private val h: Float, private val x0: Float, private val y0: Float, private val calm: Boolean, private val beasts: List<Beast>, private val cars: List<Car>, sea: android.graphics.Bitmap) {
    private val u = kit.u; private val row = DEEP * u; private val home = HomeArt(u)
    private val back: android.graphics.Bitmap
    private val sprites = beasts.map { b -> listOf(kit.beast(b, Mood.WAIT), kit.beast(b, Mood.HAPPY), kit.beast(b, Mood.SLEEP)) }
    private val stand = HOME_ISLE.grounds.mapIndexed { i, g -> kit.art.stand(g, i) }
    private val tower = home.tower(); private val beam = home.beam(); private val boat = home.boat(); private val jetty = home.jetty(); private val moon = home.moon(); private val star = home.star(u * .05f)
    private val foam = kit.foam(); private val gull = kit.gull(); private val shadow = kit.shadow()
    private val order = beasts.indices.sortedBy { YARD[it].second }
    private val q = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
    init {
        back = android.graphics.Bitmap.createBitmap(w.toInt().coerceAtLeast(1), h.toInt().coerceAtLeast(1), android.graphics.Bitmap.Config.ARGB_8888); val c = Canvas(back); c.scale(2f, 2f); c.drawBitmap(sea, 0f, 0f, q); c.scale(.5f, .5f)
        val land = kit.art.land(HOME_ISLE, false); c.drawBitmap(land.bitmap, x0 - land.x, y0 - land.y, null); c.drawBitmap(jetty.bitmap, x0 + 3.5f * u - jetty.x, y0 + 3.75f * row - jetty.y, null)
    }
    private fun put(c: Canvas, s: Sprite, x: Float, y: Float, sx: Float = 1f, sy: Float = 1f, a: Float = 1f) { q.alpha = (a * 255).toInt().coerceIn(0, 255); if (sx == 1f && sy == 1f) c.drawBitmap(s.bitmap, x - s.x, y - s.y, q) else { c.save(); c.translate(x, y); c.scale(sx, sy); c.drawBitmap(s.bitmap, -s.x, -s.y, q); c.restore() } }

    /** @param dark 0 am Tag, 1 in der Nacht */
    fun draw(c: Canvas, t: Float, dark: Float, night: Boolean, guest: Guest?) {
        c.drawBitmap(back, 0f, 0f, null)
        if (!calm && !night) for (i in 0..1) { val n = w + u * 4; put(c, shadow, (t * .16f * u / 60 + i * n * .5f) % n - u * 2, y0 + u * (.8f + i * 1.7f)) }
        val swing = if (calm) 0f else sin(t * .03f) * u * .025f
        for (r in 0..3) { val low = r * row
            for (i in r * COLS until (r + 1) * COLS) stand[i]?.let { put(c, it, x0 + (i.col + .5f) * u, y0 + (r + .5f) * row) }
            if (r == 1) put(c, tower, x0 + 6.05f * u, y0 + 1.62f * row)
            for (k in order.indices) { val i = order[k]; val (yx, yy) = YARD[i]; if (yy * u < low || yy * u >= low + row && r < 3) continue
                // Einer nach dem anderen macht einen kleinen Hopser; alle zusammen wäre ein Gewimmel.
                val p = (t + i * 97) % (97 * 12); val hop = if (calm || night || p > 50) 0f else sin(p / 50 * PI.toFloat()) * .10f; val breath = if (calm) 0f else sin(t * (if (night) .025f else .04f) + i) * .014f
                put(c, sprites[i][if (night) 2 else if (p < 110) 1 else 0], x0 + yx * u, y0 + yy * u - hop * u, .80f * (1 - breath), .80f * (1 + breath)) }
        }
        // Vorn am Steg stehen die vier mit ihren Wagen, dazwischen liegt das Boot.
        for (i in cars.indices) { val v = cars[i]; val x = x0 + SPOTS[i] * u; val y = y0 + 3.42f * row; q.alpha = 255; put(c, v.front[if (night) 3 else if (((t / 240).toInt()) % 4 == i) 1 else 0], x, y + if (calm) 0f else sin(t * .045f + i) * u * .006f, .92f, .92f) }
        put(c, boat, x0 + 6.45f * u, y0 + 4.55f * row + swing, 1f, 1f)
        guest?.let { c.save(); c.translate(x0 + 3.5f * u, y0 + 3.98f * row); it.draw(c, u * 1.0f, t, !night, night, calm); c.restore() }
        if (!calm && !night) for (i in 0..1) { val f = (t + i * 300) % 2000 / 1500; if (f < 1f) put(c, gull, -u + f * (w + 2 * u), y0 + u * (.5f - i * .5f - f * .5f) + sin(t * .03f + i) * u * .1f, 1f, .75f + .25f * sin(t * .14f + i * 2)) }
        if (dark > 0f) { c.drawColor(((dark * 150).toInt() shl 24) or 0x10163A)
            if (night) { for (i in 0..17) put(c, star, w * ((i * .618f) % 1f), h * .30f * ((i * .377f) % 1f), 1f, 1f, dark * if (calm) .8f else .55f + .4f * sin(t * .03f + i * 2)); put(c, moon, w * .14f, h * .17f, 1f, 1f, dark) } }
        // Der Leuchtturm wacht. Er leuchtet ruhig, ohne zu blinken.
        val s = .7f + .9f * dark + if (calm) 0f else .05f * sin(t * .035f); put(c, beam, x0 + 6.05f * u, y0 + 1.62f * row - 2.0f * u, s, s, .35f + .6f * dark)
    }
    private companion object { val SPOTS = floatArrayOf(.98f, 1.84f, 2.70f, 4.42f) }
}
