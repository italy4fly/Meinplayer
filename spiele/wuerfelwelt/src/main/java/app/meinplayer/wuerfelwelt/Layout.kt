package app.meinplayer.wuerfelwelt

import app.meinplayer.spiel.RadioCorner
import app.meinplayer.spiel.Rect4

/** Wo was steht, in dp. Reine Rechnung, damit sie sich für jede Bildschirmgrösse prüfen lässt. Die Welt füllt immer das ganze Bild, die Knöpfe schweben darüber. Unten links bleibt frei für das [radio], wo es zu sehen ist. */
class Layout(val w: Float, val h: Float, val tv: Boolean, val radio: RadioCorner? = null) {
    /** Ein kleines Fenster neben oder über einem anderen Programm. Es ist eingeteilt wie hochkant: Quer hätten neun Kacheln nebeneinander keinen Platz. */
    private val snug = w < 480 && h < 480
    val tall = h > w || snug
    val low = !tall && h < 480
    /** Fernseher schneiden den Rand gerne ab. */
    private val m = if (tv) 26f else if (snug) 4f else if (low || tall && w < 480) 8f else 14f
    private val g = if (w < 700) 4f else if (low) 6f else 8f
    /** Ein runder Knopf. */
    private val b = if (snug) minOf(64f, (w - 2 * m - 4 * g) / 5, maxOf(48f, h * .18f)) else if (tall) minOf(68f, (w - 2 * m - 4 * g) / 5) else if (low) minOf(64f, (h - 2 * m - 64 - 4 * g) / 4).coerceAtLeast(40f) else 68f
    /** Quer steht das Radio als Säule unter den Knöpfen links, hochkant als Reihe unter dem Regal. So bleibt es im ganzen Spiel am selben Ort. */
    val slim = !tall
    /** Auch beim Bauen ist Platz dafür. Nur auf ganz kleinen Handys nicht: Dort nähme es den Kacheln zu viel weg und ist einen Tipp entfernt im Menü. */
    val roomy = radio != null && !snug && (tall || (w - m - radio.wide(true) - 9 * g) / 9 >= 63.5f && h - radio.high(true) >= m + 2 * (b + g))
    /** So weit nach links und nach unten dürfen die Knöpfe. */
    private val start = if (roomy && !tall) radio!!.wide(true) + g else m
    private val bottom = if (roomy && tall) h - radio!!.high(false) - g else h - m
    /** Auf dem Handy ziehen zwei Knöpfe nach rechts, damit das Radio links Platz hat. */
    private val split = roomy && low
    /** Eine Kachel im Regal. */
    private val t = if (snug) b else if (tall) minOf(84f, (w - 2 * m - 4 * g) / 5) else minOf(if (low) 64f else 76f, (w - m - start - 8 * g) / 9)
    private val shelf = bottom - t - if (tall) t + g else 0f
    /** Links beginnt der Platz neben den Knöpfen und dem Radio. */
    private val inner = maxOf(m + b + g, start)
    private fun row(count: Int) = maxOf((w - count * t - (count - 1) * g) / 2, start)

    /** Ob das Radio auf dieser Seite Platz hat, ohne irgendetwas zu berühren. In der Nacht ist es still. */
    fun holds(p: Play): Boolean {
        val r = radio?.box(h, slim) ?: return false
        if (p.page == Page.NIGHT || !roomy && !p.menu && (p.page == Page.WORLD || p.page == Page.SHOP)) return false
        return boxes(p).values.none { it.x < r.right + 2 && r.x < it.right + 2 && it.y < r.bottom + 2 && r.y < it.bottom + 2 }
    }

    /** Der Teil, den auf der Insel kein Knopf verdeckt. Er bleibt gleich, ob ein Plan offen ist oder nicht: Sonst spränge das Bild. */
    val free = if (tall) Rect4(m, m + b + g, w - 2 * m, shelf - 2 * g - m - b) else Rect4(inner, m, w - inner - m - b - g, shelf - g - m)
    fun port(density: Float) = Port((w * density).toInt().coerceAtLeast(1), (h * density).toInt().coerceAtLeast(1), density, free, tv)

    private fun left(i: Int) = Rect4(m, m + i * (b + g), b, b)
    private fun top(i: Int) = Rect4(m + i * (w - 2 * m - b) / 4, m, b, b)
    private fun right(i: Int) = Rect4(w - m - b, m + i * (b + g), b, b)

    private val columns = if (snug) (if (w >= 400) 4 else 3) else if (tall) 3 else if (w >= 800 && !low) 5 else 4
    /** Im kleinen Fenster stehen so viele Reihen Karten, wie man noch gut trifft. */
    private val rows = if (snug) ((h - 2 * m - b - g + 8) / 72).toInt().coerceAtLeast(1) else 0
    val perPage = if (snug) columns * rows else if (low) 8 else 15
    /** Neben den Karten steht das Radio immer, auch auf dem kleinsten Handy. */
    private val side = maxOf(m + b + g + 4, if (radio != null) radio.wide(true) + g else 0f)
    private val cardEnd = if (radio != null) bottom else h - m
    private fun card(i: Int, cols: Int, rows: Int, from: Float = side): Rect4 { val x = if (tall) m else from; val y = if (tall) m + b + g else m; val cw = (w - m - x - (cols - 1) * 8) / cols; val ch = (cardEnd - y - (rows - 1) * 8) / rows; return Rect4(x + i % cols * (cw + 8), y + i / cols * (ch + 8), cw, ch) }

    /** Der Kasten hinter dem Rechenblatt. */
    fun sheet(need: Int): Rect4 { val p = places(need); return Rect4(p.x - 14, p.y - 14, p.w + 28, p.h + 28) }
    private val bundle = minOf((w - 2 * m - 32) / 3, if (snug) h * .3f else if (low) 100f else 140f)
    private val mumpel = if (snug) 56f else if (low) 96f else 120f
    private val bundles = if (low || snug) h - m - bundle else if (tall) minOf(h * .62f, h - m - bundle - 20 - mumpel) else h - m - bundle - 30
    private fun places(need: Int): Rect4 { val rows = (need + 4) / 5
        // Im kleinen Fenster steht Mumpel links neben dem Blatt.
        if (snug) { val x = m + mumpel + 22; val q = minOf((w - m - 14 - x - 48) / 5, 44f, (bundles - 2 * m - 52 - (rows - 1) * 6) / rows); val pw = 5 * q + 48; val ph = rows * q + (rows - 1) * 6 + 24; return Rect4(x + (w - m - 14 - x - pw) / 2, (bundles - ph) / 2, pw, ph) }
        val q = minOf((w - 2 * m - 76 - if (tall) 0f else 220f) / 5, if (low) 44f else 64f, (bundles - 54 - (rows - 1) * 6) / rows); val pw = 5 * q + 48; val ph = rows * q + (rows - 1) * 6 + 24; return Rect4((w - pw) / 2, (bundles - ph) / 2, pw, ph) }

    /** Die drei Stationen der Werkstatt. */
    val saw: Rect4; val oven: Rect4; val pot: Rect4
    private val drop: Float
    init {
        val drops = 3 * DROP + 2 * g + 16
        if (snug) { val x = m + b + g; val all = shelf - 2 * g - m; val cw = (w - m - x - g) / 2; val hh = all * .42f; saw = Rect4(x, m, cw, hh); oven = Rect4(x + cw + g, m, cw, hh); pot = Rect4(m, m + hh + g, w - 2 * m, all - hh) }
        else if (tall) { val y = m + b + g; val hh = minOf((shelf - g - y - g) / 2, 360f); val cw = (w - 2 * m - g) / 2; val o = (shelf - g - y - 2 * hh - g) / 2; saw = Rect4(m, y + o, cw, hh); oven = Rect4(m + cw + g, y + o, cw, hh); pot = Rect4(m, y + o + hh + g, w - 2 * m, hh) }
        else { val x = inner; val aw = w - m - x; val hh = minOf(shelf - g - m, 320f); val y = m + (shelf - g - m - hh) / 2; val cw = minOf(240f, (aw - drops - 2 * g) / 2).coerceAtLeast(1f); val pw = minOf(280f, aw - 2 * cw - 2 * g).coerceAtLeast(1f); val o = x + (aw - 2 * cw - pw - 2 * g) / 2; saw = Rect4(o, y, cw, hh); oven = Rect4(o + cw + g, y, cw, hh); pot = Rect4(o + 2 * cw + 2 * g, y, pw, hh) }
        drop = if (snug) (pot.h * .56f).coerceIn(48f, DROP) else DROP
    }

    /** Neben dem Regal steht mit der Fernbedienung klein die Zurück-Taste: So kommt man dorthin. Steht links das Radio, liegt sie rechts vom Regal. Wo dafür kein Platz ist, fehlt sie. */
    fun sign(p: Play): Rect4? { if (tall || p.page != Page.WORLD || p.menu || p.large || p.sheet != null) return null; val s = if (low) 46f else 56f; val all = boxes(p); val r = all[Id(Btn.SHOVEL)] ?: return null; if (!roomy) return Rect4(r.x - g - s, r.y + (t - s) / 2, s, s).takeIf { it.x >= m }
        val x = all.maxOf { (id, o) -> if (id.shelved) o.right else 0f } + g; val q = minOf(s, w - m - x); return Rect4(x, r.y + (t - q) / 2, q, q).takeIf { n -> q >= 46f && all.values.none { it.x < n.right && it.bottom > n.y && it.right > n.x } } }

    /** Auf kleinen Bildschirmen ist die Schaufel schnell verfehlt. Wer sie knapp daneben antippt, hat sie trotzdem in der Hand und baut dahinter nichts. Nur ein schmaler Streifen, damit die Insel davor frei bleibt. */
    fun brim(boxes: Map<Id, Rect4>): Rect4? = if (tv || minOf(w, h) >= 480) null else boxes[Id(Btn.SHOVEL)]?.let { Rect4(it.x - BRIM, it.y - BRIM, it.w + 2 * BRIM, it.h + 2 * BRIM) }

    fun boxes(p: Play): Map<Id, Rect4> = buildMap {
        fun put(k: Btn, r: Rect4, n: Int = 0) { put(Id(k, n), r) }
        fun shelf(i: Int, count: Int) = Rect4(row(count) + i * (t + g), bottom - t, t, t)
        if (p.menu) {
            val all = listOf(Btn.GO_ON, Btn.ISLES, Btn.NIGHT, Btn.SOUND, Btn.FINISH)
            if (tall) { val high = h - if (snug) radio?.high(false) ?: 0f else 0f; val s = minOf(150f, (w - 2 * m - 24) / 3, (high - 2 * m - 12) / 2); for ((i, k) in all.withIndex()) { val c = if (i < 3) 3 else 2; put(k, Rect4((w - c * s - (c - 1) * 12) / 2 + (i % 3) * (s + 12), high / 2 - s - 6 + i / 3 * (s + 12), s, s)) } }
            else { val s = minOf(150f, (w - 2 * m - 48) / 5, h * .36f); val y = if (low) minOf((h - m - 100 - s) / 2, h - (radio?.high(p.slim) ?: 0f) - 4 - s).coerceAtLeast(m) else (h - s) / 2 - 20; for ((i, k) in all.withIndex()) put(k, Rect4((w - 5 * s - 48) / 2 + i * (s + 12), y, s, s)) }
            return@buildMap
        }
        when (p.page) {
            Page.HELLO -> { val s = if (snug) minOf(104f, h * .36f) else if (low) 104f else 136f; put(Btn.START, Rect4((w - s) / 2, h - m - s - if (snug) (radio?.high(false) ?: 0f) + 4 else if (tall) 110f else 4f, s, s)) }
            Page.NIGHT -> { val s = if (snug) minOf(96f, h * .3f) else if (low) 100f else 124f; val n = if (p.over) 1 else 2; val y = if (snug) h - m - s else if (tall) h * .66f else if (p.over) h * .42f - s / 2 else h - m - s; val x = if (p.over && !tall) w - m - s else (w - n * s - (n - 1) * 24) / 2
                if (!p.over) put(Btn.WAKE, Rect4(x, y, s, s)); put(Btn.CLOSE, Rect4(x + (n - 1) * (s + 24), y, s, s)) }
            Page.WORLD -> {
                val sheet = p.sheet
                if (p.large) { val s = minOf(w, h) - 2 * m - if (tall) 0f else 16f; put(Btn.MODEL, Rect4((w - s) / 2, (h - s) / 2, s, s)); return@buildMap }
                if (sheet != null) {
                    val r = places(sheet.ask.need); put(Btn.PLACES, r)
                    put(Btn.MUMPEL, if (snug) Rect4(r.x - 14 - 8 - mumpel, r.y, mumpel, mumpel) else if (tall) Rect4((w - mumpel) / 2, bundles + bundle + 20, mumpel, mumpel) else Rect4(r.x - 14 - mumpel - 8, if (low) bundles - mumpel - 12 else r.y, mumpel, mumpel))
                    if (!sheet.full) sheet.offer.forEachIndexed { i, _ -> put(Btn.BUNDLE, Rect4((w - 3 * bundle - 32) / 2 + i * (bundle + 16), bundles, bundle, bundle), i) }; return@buildMap }
                val n = p.mats.size
                if (tall) { put(Btn.MOON, top(0)); put(Btn.TURN, top(1)); put(Btn.ZOOM, top(2)) } else { put(Btn.MOON, left(0)); put(Btn.UNDO, left(1))
                    // Neben einem kurzen Regal, oder wo es schmal genug ist, liegen die beiden ganz unten; sonst darüber.
                    val deep = split && (p.plan != null || row(9) + 9 * t + 8 * g <= w - m - b - g); val at = { i: Int -> if (deep) Rect4(w - m - b, h - m - b - (1 - i) * (b + g), b, b) else if (split) right(2 + i) else left(2 + i) }
                    put(Btn.TURN, at(0)); put(Btn.ZOOM, at(1)) }
                if (p.plan != null) {
                    val s = if (snug) minOf(w * .36f, shelf - 2 * g - m - b) else if (low) minOf(128f, shelf - 2 * g - m - b) else if (tall) minOf(200f, w * .4f) else minOf(200f, h * .3f)
                    put(Btn.LEAVE, if (tall) top(3) else right(0)); if (tall) put(Btn.UNDO, top(4)); put(Btn.MODEL, Rect4(w - m - s, m + b + g, s, s)); put(Btn.SHOVEL, shelf(0, n + 1)); for (i in 0 until n) put(Btn.MAT, shelf(i + 1, n + 1), i)
                } else {
                    put(Btn.PLANS, if (tall) top(3) else right(0)); put(Btn.SHOP, if (tall) top(4) else right(1))
                    if (tall) {
                        val x = (w - 5 * t - 4 * g) / 2; val cell = { i: Int -> Rect4(x + i % 5 * (t + g), shelf + i / 5 * (t + g), t, t) }
                        put(Btn.SHOVEL, cell(0)); for (i in 0 until n) put(Btn.MAT, cell(if (i < 4) i + 1 else i + 2), i); put(Btn.DRAWER, cell(5)); put(Btn.UNDO, cell(9))
                    }
                    else { put(Btn.SHOVEL, shelf(0, 9)); put(Btn.DRAWER, shelf(1, 9)); for (i in 0 until n) put(Btn.MAT, shelf(i + 2, 9), i) }
                }
            }
            Page.SHOP -> {
                put(Btn.HOME, left(0)); put(Btn.SAW, saw); put(Btn.OVEN, oven); for (i in 0..2) put(Btn.DROP, Rect4(pot.x + (pot.w - 3 * drop - 2 * g) / 2 + i * (drop + g), pot.bottom - 8 - drop, drop, drop), i)
                val per = if (tall) 5 else 9; val n = p.stuff.size
                for (i in 0 until n) { val row = i / per; val c = minOf(per, n - row * per); put(Btn.STUFF, Rect4(row(c) + i % per * (t + g), shelf + row * (t + g), t, t), i) }
            }
            Page.PLANS -> { put(Btn.HOME, left(0)); val rows = perPage / columns; val from = p.leaf * perPage; for (i in from until minOf(from + perPage, PLANS.size)) put(Btn.CARD, card(i - from, columns, rows), i)
                // Neben dem Radio ist nur für einen Pfeil Platz. Mehr braucht es nicht: Nach dem letzten Blatt kommt das erste.
                if (PLANS.size > perPage) if (snug) { put(Btn.PREV, top(3)); put(Btn.NEXT, top(4)) } else if (radio != null) put(Btn.NEXT, left(1)) else { put(Btn.PREV, Rect4(m, h - m - 2 * b - g, b, b)); put(Btn.NEXT, Rect4(m, h - m - b, b, b)) } }
            Page.ISLES -> { val cols = if (snug) columns else if (tall) 2 else 4; val rows = (8 + cols - 1) / cols; val x = if (radio != null && low) side + b + 10 else side; // auf dem Handy liegen Kiste und Zurückholen neben dem Haus
                put(Btn.HOME, left(0))
                if (p.lands) { val n = if (tall && !snug) 1 else 3; val big = card(0, n, 3 / n); val s = minOf(big.h, big.w * .95f); for (i in 0..2) card(i, n, 3 / n).let { put(Btn.LAND, Rect4(it.x, it.y + (it.h - s) / 2, it.w, s), i) } }
                else { val new = if (p.s.isles.size < SPACE) 1 else 0; if (new == 1) put(Btn.NEW, card(0, cols, rows, x)); for (i in p.s.isles.indices) put(Btn.ISLE, card(i + new, cols, rows, x), i)
                    if (p.canPutAway) put(Btn.AWAY, if (tall) top(3) else if (radio == null) Rect4(m, h - m - 2 * b - g, b, b) else if (low) Rect4(side, m, b, b) else left(1)); if (p.canFetch) put(Btn.UNDO, if (tall) top(4) else if (radio == null) Rect4(m, h - m - b, b, b) else if (low) Rect4(side, m + b + g, b, b) else left(2)) } }
        }
    }
    private companion object { const val DROP = 64f; const val BRIM = 12f }
}
