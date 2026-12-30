package app.meinplayer.klotzhafen

import kotlin.math.abs
import kotlin.math.floor

enum class Move { RUN, HOP, CLIMB, GLIDE }

/** Ein Stück Weg in Feldern und Etagen; [ticks] sind Sechzigstelsekunden. */
class Leg(val move: Move, val x0: Float, val y0: Float, val x1: Float, val y1: Float, val ticks: Int)

/** Der Weg entsteht Spalte für Spalte aus den Höhen: Zu jeder Stufe gibt es eine passende Bewegung, darum bleibt Kiro nie stecken. */
fun route(tops: FloatArray, from: Int, to: Int): List<Leg> {
    val legs = ArrayList<Leg>()
    val dir = if (to >= from) 1 else -1
    var c = from
    while (c != to) {
        val x0 = c + .5f; val x1 = c + dir + .5f
        val y0 = tops[c]; val y1 = tops[c + dir]; val dy = y1 - y0
        when {
            abs(dy) < .15f -> legs += Leg(Move.RUN, x0, y0, x1, y1, 21)
            dy > 1.1f -> {
                val wall = c + .5f + dir * .24f
                legs += Leg(Move.RUN, x0, y0, wall, y0, 7)
                legs += Leg(Move.CLIMB, wall, y0, wall, y1 - .35f, (dy * 17).toInt())
                legs += Leg(Move.HOP, wall, y1 - .35f, x1, y1, 20)
            }
            dy < -1.1f -> legs += Leg(Move.GLIDE, x0, y0, x1, y1, 26 + (-dy * 15).toInt())
            else -> legs += Leg(Move.HOP, x0, y0, x1, y1, 27)
        }
        c += dir
    }
    return legs
}

/** Kiro sitzt auf dem höchsten Punkt, bis er laufen darf. Dann läuft er über die ganze Stadt und setzt sich wieder hin. */
class Kiro(private var tops: FloatArray, start: Int = SHORES[0].first, private val seat: (FloatArray) -> Int = ::perch) {
    var x = start + .5f; private set
    var y = tops[start]; private set
    var px = x; private set
    var py = y; private set
    var move: Move? = null; private set
    /** Wie weit das laufende Stück ist, 0 bis 1. */
    var part = 0f; private set
    var right = true; private set
    private var goals = ArrayDeque<Int>()
    /** Wohin das laufende Stück führt; null, wenn er sich nur auf eine neue Höhe setzt. */
    private var goal: Int? = null
    private var legs: List<Leg> = emptyList()
    private var leg = 0
    private var done = 0
    val running get() = leg < legs.size || goals.isNotEmpty()
    private val column get() = floor(x).toInt().coerceIn(0, COLS - 1)

    /** Auch auf dem Heimweg oder wenn sich unter ihm gerade etwas bewegt, zählt der Knopf: Dann hängt er die Runde an. */
    fun run() {
        if (goals.isNotEmpty()) return
        val first = if (column < COLS / 2) 0 else COLS - 1
        goals = ArrayDeque(listOf(first, COLS - 1 - first, seat(tops)).filterIndexed { i, g -> i != 0 || g != column })
    }

    /** Die Stadt hat sich verändert: Von da, wo er gerade ist, geht es auf den neuen Höhen weiter. */
    fun changed(now: FloatArray) {
        tops = now
        val c = column
        // Wer baut, während Kiro läuft, soll seine Runde nicht abkürzen: Das angefangene Ziel bleibt bestehen.
        val open = if (leg < legs.size) goal else null
        legs = if (abs(y - now[c]) > .01f || abs(x - c - .5f) > .01f) listOf(settle(c + .5f, now[c])) else emptyList()
        leg = 0; done = 0; goal = null
        if (open != null || goals.isNotEmpty()) goals = ArrayDeque(listOfNotNull(open.takeIf { goals.isNotEmpty() }) + goals.dropLast(1) + seat(tops))
    }

    private fun settle(toX: Float, toY: Float): Leg {
        val dy = toY - y
        return Leg(if (dy < -1.1f) Move.GLIDE else if (dy > 1.1f) Move.CLIMB else Move.HOP, x, y, toX, toY, 24 + (abs(dy) * 13).toInt())
    }

    fun step() {
        px = x; py = y
        if (leg >= legs.size) {
            if (goals.isEmpty()) { move = null; part = 0f; return }
            val to = goals.removeFirst(); goal = to; legs = route(tops, column, to); leg = 0; done = 0
            if (legs.isEmpty()) return
        }
        val l = legs[leg]
        done++
        part = done.toFloat() / l.ticks
        move = l.move
        if (l.x1 != l.x0) right = l.x1 > l.x0
        // Beim Schweben zuerst über die Kante hinaus und dann gerade hinunter, sonst ginge es quer durch die Wand.
        val glide = l.move == Move.GLIDE
        x = l.x0 + (l.x1 - l.x0) * if (glide) (part / .4f).coerceAtMost(1f) else part
        y = l.y0 + (l.y1 - l.y0) * (if (glide) ((part - .2f) / .8f).coerceAtLeast(0f) else part) + arc(l)
        if (done >= l.ticks) { x = l.x1; y = l.y1; leg++; done = 0 }
    }

    private fun arc(l: Leg) = when (l.move) {
        Move.HOP -> 4 * part * (1 - part) * (.35f + .25f * abs(l.y1 - l.y0).coerceAtMost(1f))
        else -> 0f
    }
}

/** Der höchste Platz; bei gleicher Höhe der nächste. */
fun perch(tops: FloatArray) = (0 until COLS).maxBy { tops[it] * 100 - abs(it - COLS / 2) - if (isWater(it)) 50 else 0 }
/** Wo der Besuch steht: der höchste Platz mit etwas Abstand zu Kiro, damit sich die beiden nie verdecken. */
fun seat(tops: FloatArray, taken: Int? = null): Int { val kiro = perch(tops); return (0 until COLS).filter { abs(it - kiro) > 1 && (taken == null || abs(it - taken) > 1) }.maxBy { tops[it] * 100 - abs(it - kiro) - if (isWater(it)) 50 else 0 } }
