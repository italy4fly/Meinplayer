package app.meinplayer.inselretter

import app.meinplayer.spiel.RadioCorner
import app.meinplayer.spiel.Rect4

/** Wo die acht mal fünf Felder liegen: [u] ist die Breite eines Feldes, ([x], [y]) das linke obere Eck vom ersten, alles in dp. */
data class Field(val u: Float, val x: Float, val y: Float)

/** Wo was steht, in dp. Reine Rechnung, damit sie sich für jede Bildschirmgrösse prüfen lässt. Unten links bleibt frei für das [radio], wo es zu sehen ist. */
class Layout(val w: Float, val h: Float, val tv: Boolean, val radio: RadioCorner? = null) {
    /** Aufgeklappt ist ein Fold fast quadratisch, und auch ein Tablet mit 3 zu 4 ist hochkant kaum höher als breit: Dort ist nur nebeneinander Platz genug. */
    val tall = h > w * 1.25f && !(w >= 700 && h < w * 1.4f) && !(w >= 440 && h < 640)
    val low = !tall && h < 480
    /** Ein halbes Fenster auf einem Tablet: Alles rückt zusammen, damit die Insel nicht zu klein wird. */
    private val half = !tall && !low && w < 600
    /** Fernseher schneiden den Rand gerne ab. */
    private val m = if (tv) 26f else if (low || half) 8f else 14f
    private val gap = if (low) 4f else 8f
    private val round = if (low) 64f else 68f
    val columns = if (tall || half) 2 else 3

    private val tile = if (half) (h * .11f).coerceIn(52f, 64f) else minOf(84f, h * .068f).coerceAtLeast(64f)
    /** Wie hoch die Insel hochkant sein darf, damit darunter Band und Steuerkreuz noch gross genug für Finger sind. */
    private val map = minOf(w * .74f, h - 5 * m - round - 2 * tile - 8 - 3 * gap - 3 * if (h < 700) 56 else 64)

    /** In so vielen Reihen liegen hochkant die Pinsel. Auf einem Handy sind zwei zu wenig. */
    private val pots = if ((w - 2 * m - 5 * gap) / 6 < 64) 3 else 2

    /** Unten das Band mit den Kacheln. Hochkant und im halben Fenster liegt es in zwei Reihen, sonst wären sie für Finger zu klein. */
    private fun belt(faces: Int, count: Int): List<Rect4> {
        val n = count + if (faces > 1) faces else 0; val extra = if (faces > 1) 10f else 0f
        if (tall) { val s = tile; val x = (w - 5 * s - 4 * gap) / 2; return List(n) { Rect4(x + it % 5 * (s + gap), map + 2 * m + round + it / 5 * (s + gap), s, s) } }
        if (half) { val s = tile; val x = (w - 5 * s - 4 * gap) / 2; return List(n) { Rect4(x + it % 5 * (s + gap), h - m - 2 * s - gap + it / 5 * (s + gap), s, s) } }
        // Ist es für zwei Helfer eng, rücken die Kacheln zusammen, statt kleiner als ein Finger zu werden.
        val tight = !low && (w - 2 * m - extra - (n - 1) * gap) / n < 64; val gap = if (tight) 2f else gap; val m = if (tight) 8f else m
        val s = minOf((w - 2 * m - extra - (n - 1) * gap) / n, if (low) 71f else 76f); val x = (w - n * s - (n - 1) * gap - extra) / 2
        val y = h - m - s
        return List(n) { Rect4(x + it * (s + gap) + if (faces > 1 && it >= faces) extra else 0f, y, s, s) }
    }
    fun strip(p: Play): List<Rect4> { val n = p.trip?.crew?.size ?: 1; return belt(n, slots(n)).drop(if (n > 1) n else 0) }
    private fun faces(p: Play): List<Rect4> { val n = p.trip!!.crew.size; return if (n > 1) belt(n, slots(n)).take(n) else emptyList() }

    /** Rechts, wo der Daumen liegt: das Steuerkreuz und darunter der grosse Knopf. */
    private val t: Float; private val board: Rect4; private val go: Rect4
    init {
        val foot = belt(1, SLOTS)[if (tall) SLOTS - 1 else 0]
        if (tall) { t = minOf(112f, (h - foot.bottom - 2 * m - 8 - 2 * gap) / 3, maxOf(64f, (w - 3 * m - 2 * gap - 96) / 3)); val pw = 3 * t + 2 * gap; val gw = minOf(200f, w - pw - 3 * m); board = Rect4((w - pw - m - gw) / 2, foot.bottom + m + 8, pw, pw); go = Rect4(board.right + m, board.y, gw, pw) }
        else { val most = if (half) (w * .11f).coerceAtLeast(48f) else maxOf(if (w < 760) 80f else 86f, w * .088f); val top = m + if (low) 0f else if (half) most + 12 else round + 12; val room = foot.y - gap * (if (low) 1 else 2) - top; val gh = if (low || half) 64f else maxOf(76f, h * .11f); t = minOf(most, (room - gh - gap * 3) / 3); val pw = 3 * t + 2 * gap; board = Rect4(w - m - pw, top, pw, pw); go = Rect4(board.x, board.bottom + gap, pw, gh) }
    }
    /** Der ganze Platz rechts, wenn dort etwas anderes steht als das Steuerkreuz. */
    private val side get() = Rect4(board.x, board.y, go.right - board.x, go.bottom - board.y)

    /** Links neben den Bildern ist im Querformat nur eine schmale Spalte frei. */
    fun slim(p: Play) = !tall && !p.menu && (p.page == Page.HOME || p.page == Page.CHART || p.page == Page.ISLES || p.page == Page.CARD && low)

    /** Beim Malen steht das Radio nur dort, wo es weder die Insel noch einen Knopf berührt. */
    fun free(p: Play): Boolean {
        val r = radio?.box(h, slim(p)) ?: return false; val f = field(p.page)
        fun away(o: Rect4) = o.x >= r.right + 6 || o.right <= r.x - 6 || o.y >= r.bottom + 6 || o.bottom <= r.y - 6
        return away(Rect4(f.x, f.y, COLS * f.u, ROWS * DEEP * f.u)) && boxes(p).values.all(::away)
    }

    private fun corner(i: Int): Rect4 = if (low) Rect4(m, m + i * (round + 8), round, round) else if (tall) Rect4(m + i * (round + 12), m, round, round) else if (half) Rect4(board.x + i * (t + gap), m, t, t) else Rect4(board.x + i * (board.w - round) / 2, m, round, round)
    private fun plain(i: Int): Rect4 = Rect4(m + i * (round + 12), m, round, round)

    /** Der Platz für die Insel auf der jeweiligen Seite. */
    fun field(page: Page): Field {
        val foot = belt(1, SLOTS)[0]
        // Auf einem hochkanten Handy zählt für die Felder jeder Millimeter bis zum Rand.
        val e = if (w < 480) 8f else m
        val a = if (tall) Rect4(e, m + round + if (page == Page.MAP || h >= 700) 4 else 12, w - 2 * e, if (page == Page.MAP) foot.y - m - round - 18 else minOf(w * .8f, h - 4 * m - round - (if (h < 700) 12 else 4) - pots * 66 - (pots + 1) * gap - 96)) else { val own = radio.takeIf { page == Page.CARD || page == Page.BUILD && !low }; val x = if (low) own?.let { it.wide(true) + 6 } ?: (m + round + 8) else m; Rect4(x, m, board.x - x - 12, (if (page == Page.MAP) foot.y - 6 else if (own != null && !low) h - own.high(false) - 6 else h - m) - m) }
        val u = minOf(a.w / (COLS + .2f), a.h / (ROWS * DEEP + ABOVE + BELOW)); return Field(u, a.x + (a.w - COLS * u) / 2, a.y + (a.h - (ROWS * DEEP + ABOVE + BELOW) * u) / 2 + ABOVE * u)
    }
    /** Die Heimatinsel steht über den beiden Bildern. */
    val home: Field get() { val room = (if (tall) h * .50f else h - cards.h - m - 6) - if (low) 4f else 12f; val u = minOf(w / 8.8f, room / (3.6f * DEEP + 1.35f)); return Field(u, (w - COLS * u) / 2, (if (low) 4f else 12f) + 1.35f * u) }
    private val cards get() = if (tall) Rect4(m, h * .56f, w - 2 * m, if (radio != null) h * .44f - radio.high(false) - 12 else h * .40f) else { val cw = minOf(w * .36f, 360f, if (radio != null) (w - 24) / 2 - radio.wide(true) - 12 else w); val ch = if (low) 112f else minOf(h * .33f, 190f); Rect4((w - 2 * cw - 24) / 2, h - m - ch, 2 * cw + 24, ch) }

    private fun grid(n: Int): Rect4 { val rows = 6 / columns; val top = m + round + if (low) 0f else 8f; val x0 = if (tall) m else maxOf(m + 78f, (radio?.wide(true) ?: 0f) + 12); val a = Rect4(x0, if (low) m else top, w - 2 * x0, h - m - (if (low) m else top) - if (tall) 96f else 0f); val cw = (a.w - (columns - 1) * 10) / columns; val ch = (a.h - (rows - 1) * 6) / rows; val high = minOf(ch, cw * .78f); return Rect4(a.x + n % columns * (cw + 10), a.y + n / columns * (ch + 6) + (ch - high) / 2, cw, high) }

    /** Der gestrichelte Seeweg von Insel zu Insel, von der ersten bis zur letzten. */
    fun route() = List(6) { grid(it) }

    fun boxes(p: Play): Map<Id, Rect4> = buildMap {
        fun put(k: Btn, r: Rect4, n: Int = 0) { put(Id(k, n), r) }
        if (p.menu) { val s = minOf(200f, h * .5f, w * .36f); put(Btn.GO_ON, Rect4(w / 2 - s - 16, (h - s) / 2, s, s)); put(Btn.FINISH, Rect4(w / 2 + 16, (h - s) / 2, s, s)); return@buildMap }
        when (p.page) {
            Page.HELLO -> { val s = if (low) 104f else 136f; put(Btn.START, Rect4((w - s) / 2, if (tall) h - s - maxOf(m + h * .08f, (radio?.high(false) ?: 0f) + 8) else h - m - s - 4, s, s)) }
            Page.NIGHT -> { val s = if (low) 100f else 124f; // Unten steht am letzten Abend der Gutenachtsatz, dann weicht der Knopf zur Seite aus. Die Schlafenden verdeckt er nie.
                val y = if (tall) h * .62f else if (p.over) h * .42f - s / 2 else h - m - s; val n = if (p.over) 1 else 2; val x = if (p.over && !tall) w - m - s else (w - n * s - (n - 1) * 24) / 2; if (!p.over) put(Btn.WAKE, Rect4(x, y, s, s)); put(Btn.CLOSE, Rect4(x + (n - 1) * (s + 24), y, s, s)) }
            Page.HOME -> { put(Btn.MOON, plain(0)); put(Btn.SOUND, plain(1)); val c = cards; if (tall) { val ch = (c.h - 20) / 2; put(Btn.SEA, Rect4(c.x, c.y, c.w, ch)); put(Btn.SHELF, Rect4(c.x, c.y + ch + 20, c.w, ch)) } else { val cw = (c.w - 24) / 2; put(Btn.SEA, Rect4(c.x, c.y, cw, c.h)); put(Btn.SHELF, Rect4(c.x + cw + 24, c.y, cw, c.h)) } }
            Page.CHART, Page.ISLES -> {
                val a = if (low) Rect4(m, m, 64f, 64f) else plain(0); put(Btn.HOME, a); put(Btn.SOUND, if (low) Rect4(w - m - 64, m, 64f, 64f) else plain(1))
                // Auf dem Handy steht unten links das Radio; der Pfeil liegt dann zwischen ihm und dem Haus.
                val s = 66f; val y = if (tall) h - m - 84 else if (low) radio?.let { (a.bottom + h - it.high(true) - s) / 2 } ?: (h - m - s) else h / 2 - s / 2
                // Auf einem hochkanten Handy reichte das Radio bis unter den ersten Pfeil, darum rücken beide nach rechts.
                val beside = (radio?.wide(false) ?: 0f) + 8; val prev = maxOf(w / 2 - 100, beside)
                if (p.page == Page.CHART) { p.onChart.forEachIndexed { i, n -> put(Btn.MISSION, grid(i), n) }; put(Btn.PREV, Rect4(if (tall) prev else m, y, s, s + if (tall) 18 else 0)); put(Btn.NEXT, Rect4(if (tall) minOf(prev + 134, w - m - s) else w - m - s, y, s, s + if (tall) 18 else 0)) }
                else { if (p.undoable) put(Btn.UNDO, if (low) Rect4(m, if (radio != null) y else h - m - 64, 64f, 64f) else plain(2)); p.onSheet.forEachIndexed { i, n -> put(if (n == 0) Btn.NEW else Btn.ISLE, grid(i), (n - 1).coerceAtLeast(0)) }; if (p.sheets > 1) put(Btn.MORE, Rect4(if (tall) maxOf(w / 2 - s / 2, beside) else w - m - s, y, s, s)) }
            }
            Page.CARD -> { put(Btn.HOME, corner(0)); put(Btn.SOUND, corner(1)); val a = if (tall && radio != null) side.let { it.copy(y = it.y - radio.high(false)) } else side; val s = (a.h - 12) * if (tall) .5f else .56f; put(Btn.PLAY, Rect4(a.x, a.y, a.w, s)); val q = (a.w - 12) / 2; val r = a.h - s - 12; put(Btn.EDIT, Rect4(a.x, a.y + s + 12, q, r)); put(Btn.AWAY, Rect4(a.x + q + 12, a.y + s + 12, q, r)) }
            Page.BUILD -> {
                put(Btn.HOME, corner(0)); put(Btn.SOUND, corner(1)); put(Btn.UNDO, corner(2))
                val top = if (tall) field(Page.BUILD).let { it.y + (ROWS * DEEP + BELOW) * it.u } + m else board.y; val bottom = h - m; val gh = if (low) 64f else if (tall) 96f else 76f; val rows = if (tall) pots else 4; val cols = 12 / rows
                val aw = if (tall) w - 2 * m else board.w; val s = minOf((aw - (cols - 1) * gap) / cols, (bottom - gh - gap - top - (rows - 1) * gap) / rows); val hh = if (tall) s else (bottom - gh - gap - top - (rows - 1) * gap) / rows; val x = if (tall) m else board.x + (board.w - 3 * s - 2 * gap) / 2; val high = minOf(hh, s * 1.12f)
                fun place(i: Int) = Rect4(x + i % cols * (s + gap), top + i / cols * (high + gap), s, high)
                for (b in Paint.entries) put(Btn.BRUSH, place(b.ordinal), b.ordinal); put(Btn.DICE, place(Paint.entries.size))
                put(if (p.mend == null) Btn.PLAY else Btn.MEND, Rect4(if (tall) (w - board.w) / 2 else board.x, place(Paint.entries.size).bottom + gap * 1.5f, board.w, gh))
            }
            Page.MAP -> {
                put(Btn.HOME, corner(0)); put(Btn.SOUND, corner(1))
                fun pad(x: Int, y: Int) = Rect4(board.x + x * (t + gap), board.y + y * (t + gap), t, t)
                when (p.mode) {
                    Mode.PLAN -> { put(Btn.UNDO, corner(2)); for ((g, x, y) in PAD) put(Btn.ARROW, pad(x, y), g.ordinal); if (p.loads) put(Btn.TAKE, pad(0, 0)); if (p.times) put(Btn.TIMES, pad(2, 0)); put(Btn.CREW, pad(1, 1)); put(Btn.HINT, pad(0, 2)); put(Btn.ERASE, pad(2, 2)); put(Btn.GO, go)
                        faces(p).forEachIndexed { i, r -> put(Btn.FACE, r, i) }; strip(p).forEachIndexed { i, r -> if (i < p.band.size) put(Btn.SLOT, r, i) } }
                    Mode.CREW -> { val a = side; val f = if (low) 66f else 76f; val s = (a.w - gap) / 2; val r = (a.h - f - 2 * gap) / 2; for (q in Helper.entries) put(Btn.HELPER, Rect4(a.x + q.ordinal % 2 * (s + gap), a.y + q.ordinal / 2 * (r + gap), s, r), q.ordinal); put(Btn.COLOR, Rect4(a.x, a.bottom - f, f, f)); put(Btn.CHECK, Rect4(a.x + f + gap, a.bottom - f, a.w - f - gap, f)) }
                    Mode.DRIVE -> { clear(); val a = minOf(go.h, go.w / 1.4f, 100f); put(Btn.STOP, Rect4(go.x + (go.w - a * 1.4f) / 2, go.y + (go.h - a) / 2, a * 1.4f, a)) }
                    Mode.JOY -> { val a = side; val s = (a.h - 12) * .58f; put(Btn.ONWARD, Rect4(a.x, a.y, a.w, s)); put(Btn.AGAIN, Rect4(a.x, a.y + s + 12, a.w, a.h - s - 12)) }
                }
            }
        }
    }
    /** Der Kasten hinter den Knöpfen rechts, damit sie zusammengehören. */
    fun tray(p: Play): Rect4? { if (p.menu) return null; val a = if (p.page == Page.MAP && (p.mode == Mode.PLAN || p.mode == Mode.CREW)) side else if (p.page == Page.BUILD) boxes(p).filterKeys { it.key == Btn.BRUSH || it.key == Btn.DICE || it.key == Btn.PLAY || it.key == Btn.MEND }.values.let { v -> val x = v.minOf { it.x }; val y = v.minOf { it.y }; Rect4(x, y, v.maxOf { it.right } - x, v.maxOf { it.bottom } - y) } else return null; val q = if (low) 5f else 9f; return Rect4(a.x - q, a.y - q, a.w + 2 * q, a.h + 2 * q) }
}
