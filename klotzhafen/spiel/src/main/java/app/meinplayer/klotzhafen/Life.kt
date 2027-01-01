package app.meinplayer.klotzhafen

import kotlin.math.abs
import kotlin.math.sin

const val DAY = 60 * 210
const val FADE = 60 * 40
const val EVENING = 60 * 80
private const val DUSK = .86f

/** Ein Stein auf dem Bildschirm. Er weiss, von wo er kommt, und findet weich an seinen Platz. */
class Block(var piece: Piece, var fromX: Float, var fromY: Float, var left: Int, var span: Int) {
    var gone = false
    var wait = 0
    fun part() = if (span == 0) 1f else 1f - left.toFloat() / span
}

/** Ein Bewohner spaziert auf dem Uferweg vor seinem Haus. */
class Resident(val look: Int, var home: Float, private val shore: IntRange) {
    var x = home; var px = home; var right = look % 2 == 0
    /** 0 im Haus, 1 draussen. */
    var out = 0f
    var hop = 0
    private var pause = 60 + look * 47
    private var goal = home

    fun step(roll: Int, inside: Boolean, still: Boolean) {
        px = x
        if (hop > 0) hop--
        val homeward = inside && abs(x - home) > .05f
        if (inside && !homeward) { out = (out - .02f).coerceAtLeast(0f); return }
        out = (out + .02f).coerceAtMost(1f)
        if (inside) goal = home else if (still) return
        if (abs(goal - x) < .02f) {
            if (--pause < 0) { pause = 120 + roll % 300; goal = (home - 2f + (roll / 7 % 41) / 10f).coerceIn(shore.first + .3f, shore.last + .7f) }
        } else { right = goal > x; x += if (right) .011f else -.011f }
    }
}

/** Alles, was sich bewegt, in festen Schritten von einer Sechzigstelsekunde. Kennt weder Bildschirm noch Android. */
class Life(town: Town, var calm: Boolean, private val landed: (Kind) -> Unit = {}) {
    var town = town; private set
    val blocks = ArrayList<Block>()
    val people = ArrayList<Resident>()
    var houses = town.houses(); private set
    val kiro = Kiro(tops(town))
    /** Ein Besuch geht dieselben Wege wie Kiro, ein paar Schritte hinter ihm. */
    var guest: Kiro? = null; private set
    private var follow = 0
    fun welcome() { val t = tops(town); guest = Kiro(t, seat(t, kiro.x.toInt())) { seat(it) } }
    var tick = 0; private set
    /** 0 Tag, 1 Nacht. */
    var dark = 0f; private set
    var asleep = false; private set
    /** Der letzte Abend von heute: Es wird langsam dunkel und nicht wieder hell. */
    private var last = false
    var sleepTicks = 0; private set
    var joy = 0; private set
    var joyX = 7f; private set
    private var clock = 0
    private var seed = 7
    /** Nur wenn sich die Reihenfolge ändert, muss die Bühne neu sortieren. */
    var version = 0; private set

    init { town.pieces.forEach { blocks += Block(it, it.x.toFloat(), it.y.toFloat(), 0, 0) }; settlePeople(); people.forEach { it.out = 1f } }

    fun show(next: Town) {
        val before = town
        town = next; houses = next.houses(); version++
        val byId = next.pieces.associateBy { it.id }
        for (b in blocks) {
            val p = byId[b.piece.id]
            if (p == null) { if (!b.gone) { rest(b); b.gone = true; b.left = 22; b.span = 22 } }
            else if (p.y != b.piece.y || p.x != b.piece.x || b.gone) { rest(b); b.gone = false; b.piece = p; time(b, abs(b.fromY - p.y)) }
        }
        val shown = blocks.mapTo(HashSet()) { it.piece.id }
        val fresh = next.pieces.filter { it.id !in shown }
        fresh.forEachIndexed { i, p ->
            val b = if (p.kind == Kind.BOAT) Block(p, if (p.x < COLS / 2) -3f else COLS + 1f, 0f, 200, 200) else Block(p, p.x.toFloat(), p.y + 1.7f, 20, 20)
            // Kommt mit dem Pfeil eine ganze Stadt zurück, setzt sie sich nach und nach zusammen.
            if (fresh.size > 2) b.wait = i * 3
            if (calm) { b.wait = 0; b.left = 1; b.span = 1 }
            blocks += b
        }
        if (!before.heights.contentEquals(next.heights) || before.pieces.size != next.pieces.size) { val t = tops(next); kiro.changed(t); guest?.changed(t) }
        settlePeople()
    }

    private fun rest(b: Block) { b.fromX = x(b); b.fromY = y(b); b.wait = 0 }
    private fun time(b: Block, way: Float) { b.span = if (calm) 1 else 16 + (way * 5).toInt(); b.left = b.span }

    fun x(b: Block, ahead: Float = 0f): Float { val e = 1 - part(b, ahead); return b.piece.x + (b.fromX - b.piece.x) * e * e * e }
    /** Hinunter wie ein leichter Stein, hinauf weich. */
    fun y(b: Block, ahead: Float = 0f): Float {
        val t = part(b, ahead); val to = b.piece.y.toFloat()
        val e = if (b.fromY > to) t * t else t * t * (3 - 2 * t)
        return b.fromY + (to - b.fromY) * e
    }
    /** Das Schiff, das gerade vor dieser Spalte zu sehen ist, auch wenn es noch unterwegs ist. */
    fun boatAt(col: Int) = blocks.firstOrNull { it.piece.kind == Kind.BOAT && !it.gone && it.wait == 0 && x(it).let { x -> col + .5f >= x && col + .5f < x + it.piece.kind.w } }?.piece
    /** Wo der Stein gerade zu sehen ist. Wird bei jedem Bild gefragt, darum ohne Iterator. */
    fun x(p: Piece, ahead: Float): Float { for (i in blocks.indices) { val b = blocks[i]; if (!b.gone && b.piece.id == p.id) return x(b, ahead) }; return p.x.toFloat() }
    private fun part(b: Block, ahead: Float) = if (b.span == 0 || b.gone) (if (b.gone) 0f else 1f) else ((b.span - b.left + if (b.wait > 0) 0f else ahead) / b.span).coerceIn(0f, 1f)

    private fun settlePeople() {
        val homes = houses.flatMap { h -> List(h.people) { h.door.x + .5f + it * .35f } }.take(8)
        while (people.size > homes.size) people.removeAt(people.lastIndex)
        homes.forEachIndexed { i, home ->
            val shore = SHORES.minBy { s -> maxOf(s.first - home, home - s.last - 1, 0f) }
            val at = home.coerceIn(shore.first + .3f, shore.last + .7f)
            if (i < people.size && people[i].home == at) return@forEachIndexed
            val r = Resident(i % LOOKS, at, shore)
            if (i < people.size) { r.x = people[i].x.coerceIn(shore.first + .3f, shore.last + .7f); r.px = r.x; r.out = people[i].out; people[i] = r } else { r.hop = if (calm) 0 else 50; people += r }
        }
    }

    fun rejoice(at: Float) { joy = 240; joyX = at; if (!calm) people.forEach { it.hop = 100 } }
    fun sleep() { asleep = true; sleepTicks = 0 }
    fun wake() { asleep = false; last = false; clock = DAY + FADE + EVENING }
    fun evening() { last = true }
    /** Wird bei jedem Schritt gefragt, darum ohne Iterator. */
    fun moving(): Boolean { for (i in blocks.indices) if (blocks[i].left > 0) return true; return false }
    /** Wer später noch einmal hereinschaut, findet alle schon im Bett. */
    fun rest() { asleep = true; sleepTicks = 1200; dark = 1f; people.forEach { it.out = 0f; it.x = it.home; it.px = it.home } }
    private var touring = false
    fun tour() { kiro.run(); touring = true; if (guest != null) follow = 50 }

    fun step() {
        tick++
        seed = (seed * 1103515245 + 12345) and 0x7fffffff
        if (asleep) { sleepTicks++; dark = (dark + 1f / 420).coerceAtMost(1f) } else {
            clock = (clock + 1) % (DAY + FADE + EVENING + FADE)
            val want = DUSK * when {
                last -> 1f
                clock < DAY -> 0f
                clock < DAY + FADE -> (clock - DAY).toFloat() / FADE
                clock < DAY + FADE + EVENING -> 1f
                else -> 1f - (clock - DAY - FADE - EVENING).toFloat() / FADE
            }
            // Auch beim Aufwecken wird es nur langsam heller, nie auf einen Schlag.
            val pace = if (last) DUSK / FADE else 1f / 420
            dark += (want - dark).coerceIn(-pace, pace)
        }
        if (joy > 0) joy--
        var i = 0
        while (i < blocks.size) {
            val b = blocks[i]
            if (b.wait > 0) b.wait-- else if (b.left > 0 && --b.left == 0) {
                if (b.gone) { blocks.removeAt(i); version++; continue }
                b.fromX = b.piece.x.toFloat(); b.fromY = b.piece.y.toFloat(); landed(b.piece.kind)
            }
            i++
        }
        for (k in people.indices) people[k].step(seed ushr 8, asleep || dark > .7f, calm)
        kiro.step()
        if (follow > 0 && --follow == 0) guest?.run()
        guest?.step()
        // Nach der Runde freuen sich alle ein wenig mit.
        if (touring && !kiro.running) { touring = false; if (!calm) for (k in people.indices) people[k].hop = 50 }
    }

    /** Fenster gehen am Abend nacheinander an und beim Schlafen nacheinander aus. */
    fun light(id: Int): Float {
        val late = (id * 37 % 17) / 17f
        val on = ((dark - .3f - late * .3f) * 6).coerceIn(0f, 1f)
        return if (!asleep) on else on * (1 - ((sleepTicks - 420 - late * 500) / 120f)).coerceIn(0f, 1f)
    }

    fun sway(speed: Float, shift: Float, ahead: Float) = if (calm) 0f else sin((tick + ahead) * speed + shift)
}

const val LOOKS = 6

/** Trägt ein Leuchtturm seine Laterne, steht Kiro erst auf deren Kuppel. */
const val LANTERN = .8f
fun tops(t: Town) = FloatArray(COLS) { c -> t.heights[c] + if (t.heights[c] > 0 && t.at(c, t.heights[c] - 1)?.kind == Kind.TOWER) LANTERN else 0f }
