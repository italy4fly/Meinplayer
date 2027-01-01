package app.meinplayer.heldenkino

import app.meinplayer.spiel.RadioCorner
import app.meinplayer.spiel.Rect4

/**
 * Wo auf dieser Bildschirmgrösse was hingehört. Nur Rechnen, kein Bild: So lässt sich für jedes Gerät prüfen, dass alles Platz hat und gross genug für kleine Finger ist.
 * @param tv Fernseher schneiden den Rand oft ab, darum bleibt dort mehr frei
 * @param radio steht im Foyer und am Maltisch unten links; dort bleibt ihm sein Platz
 */
class Plan(val w: Float, val h: Float, tv: Boolean, val radio: RadioCorner? = null) {
    val low = h < 420f
    val tall = h > w
    /** Ein Fenster neben einem anderen Programm: untereinander statt nebeneinander, wenn es schmal ist. */
    private val stacked = tall || w < 470f
    private val tight = stacked && h < 720f
    private val narrow = low && !stacked && w < 620f
    /** Auf einem halben Handy bleiben die Knöpfe gross genug für einen Finger, aber nicht grösser; sonst hätten die Bilder keinen Platz. */
    private val small = stacked && h < if (w < 462f) 640f else 600f
    /** Für drei Reihen Bilder reicht die Höhe nicht. */
    val flat = low || tight
    private val ex = if (tv) 44f else if (low) 6f else 14f
    private val ey = if (tv) 28f else if (low) 5f else 14f
    private val b = if (small) 48f else if (low || w < 700 || tv) 64f else 72f
    private val g = if (low || small) 5f else 10f
    /** Bühne, Vorschau oder Maltisch der offenen Seite. */
    var view = Rect4(0f, 0f, w, h); private set

    /** Am Maltisch zählt jeder Punkt Breite: Ist nicht viel da, steht der Senderknopf über dem Radio. */
    fun slim(p: Play) = !stacked && !p.menu && p.page == Page.PAINT && radio != null && (w - 2 * g - radio.wide(false) - ex - b - 3 * g) / (2 * HALF) < 43f

    fun boxes(p: Play): Map<Id, Rect4> = LinkedHashMap<Id, Rect4>().apply {
        fun put(k: Btn, x: Float, y: Float, w: Float, h: Float = w, n: Int = 0) { this[Id(k, n)] = Rect4(x, y, w.coerceAtLeast(8f), h.coerceAtLeast(8f)) }
        fun tiles(keys: List<Btn>, s: Float, cy: Float = h / 2) { val all = keys.size * s + (keys.size - 1) * 18; keys.forEachIndexed { i, k -> put(k, (w - all) / 2 + i * (s + 18), cy - s / 2, s) } }
        view = Rect4(0f, 0f, w, h)
        val mid = if (low) 128f else 160f
        if (p.menu) return@apply tiles(listOf(Btn.GO_ON, Btn.FINISH), mid, h * .56f)
        when (p.page) {
            Page.HELLO -> { val s = (h * .26f).coerceIn(96f, 150f); put(Btn.START, (w - s) / 2, h * .535f - s / 2, s) }
            Page.NIGHT -> { val s = if (low) 104f else 128f; val keys = if (p.over) listOf(Btn.CLOSE) else listOf(Btn.WAKE, Btn.CLOSE); keys.forEachIndexed { i, k -> put(k, w - ex - 4 - (keys.size - i) * s - (keys.size - 1 - i) * 14, ey + 4, s) } }
            Page.SHOW -> if (p.paused) tiles(listOf(Btn.GO_ON, Btn.STOP), mid)
            Page.FOYER -> {
                put(Btn.MOON, ex, ey, b); put(Btn.SOUND, ex + b + g, ey, b); val keys = listOf(Btn.WORKSHOP, Btn.FILM, Btn.SHELF); val y0 = ey + b + g; val room = h - (radio?.let { it.high(false) + 12 } ?: ey) - y0
                if (tall) { val ch = ((room - 4 * g) / 3).coerceAtMost(300f); val cw = minOf(w - 2 * ex, ch * 1.6f); keys.forEachIndexed { i, k -> put(k, (w - cw) / 2, y0 + (room - 3 * ch - 4 * g) / 2 + i * (ch + 2 * g), cw, ch) } }
                else { val cw = (w - 2 * ex - 4 * g) / 3; val ch = minOf(room, cw * 1.42f); keys.forEachIndexed { i, k -> put(k, ex + i * (cw + 2 * g), y0 + (room - ch) / 2, cw, ch) } }
            }
            Page.HEROES, Page.FILMS -> {
                put(Btn.HOME, ex, ey, b); put(Btn.SOUND, ex + b + g, ey, b); if (p.undoable) put(Btn.UNDO, ex + 2 * (b + g), ey, b)
                val y0 = ey + b + g; val right = if (p.sheets > 1) b + g else 0f; val cw = minOf((w - 2 * ex - right - 2 * g) / 3, 320f); val x0 = ex + (w - 2 * ex - right - 3 * cw - 2 * g) / 2; val ch = ((h - ey - y0 - g) / 2).coerceAtMost(cw * 1.1f); val top = y0 + ((h - ey - y0) - 2 * ch - g) / 2
                p.onSheet.forEachIndexed { i, n -> put(if (n == 0) Btn.NEW else if (p.page == Page.HEROES) Btn.HERO else Btn.REEL, x0 + (i % 3) * (cw + g), top + (i / 3) * (ch + g), cw, ch, (n - 1).coerceAtLeast(0)) }
                if (p.sheets > 1) put(Btn.MORE, w - ex - b, top + ch + g / 2 - b, b, 2 * b)
            }
            Page.CARD, Page.POSTER -> {
                put(Btn.HOME, ex, ey, b); put(Btn.SOUND, ex + b + g, ey, b)
                view = if (tall) Rect4(0f, 0f, w, h * .58f) else Rect4(0f, 0f, w * .56f, h)
                val x0 = if (tall) ex else w * .57f; val y0 = if (tall) h * .60f else ey; val aw = w - ex - x0; val ah = h - ey - y0; val small = if (p.page == Page.CARD) listOf(Btn.EDIT, Btn.PREVIEW, Btn.AWAY) else listOf(Btn.EDIT, Btn.AWAY)
                val s = minOf((aw - 2 * g) / 3, 140f, ah * .42f); val big = minOf(ah - s - 2 * g, 210f); val top = y0 + (ah - big - s - 2 * g) / 2; val row = small.size * s + (small.size - 1) * g; val wide = minOf(aw, 3 * s + 2 * g)
                put(if (p.page == Page.CARD) Btn.STAR else Btn.WATCH, x0 + (aw - wide) / 2, top, wide, big); small.forEachIndexed { i, k -> put(k, x0 + (aw - row) / 2 + i * (s + g), top + big + 2 * g, s) }
            }
            Page.WORKSHOP -> {
                val pw = if (stacked) w - 2 * ex else minOf(maxOf(548f, w * .58f), w - 2 * ex - 150); val px = w - ex - pw; val py = if (stacked) h * .38f else ey; val vw = if (stacked) w - 2 * ex else px - ex - g; val vh = if (stacked) py - ey - g else h - 2 * ey
                view = Rect4(ex, ey, vw, vh); val done = if (tight) b else b * 1.15f
                put(Btn.HOME, ex, ey, b); put(Btn.SOUND, ex, ey + b + g, b); put(Btn.UNDO, ex + vw - b, ey, b); put(Btn.DICE, ex + vw - b, ey + b + g, b)
                // Auf der schmalsten Bühne stünde der Haken vor dem Helden, darum rückt er unter den Würfel.
                if (small && vh < 3 * b + 2 * g) put(Btn.DONE, ex + vw - 2 * b - g, ey + b + g, b) else if (narrow) put(Btn.DONE, ex + vw - b, ey + 2 * (b + g), b) else put(Btn.DONE, ex + vw - done, ey + vh - done, done)
                val ph = h - ey - py; val paint = p.area.colors > 0 || p.area == Area.EMBLEM && p.hero.emblem == Emblem.OWN
                Area.entries.forEach { val tw = (pw - 4 * g) / 5; put(Btn.AREA, px + it.ordinal % 5 * (tw + g), py + it.ordinal / 5 * (b + g), tw, b, it.ordinal) }
                val oy = py + 2 * (b + g); val room = ph - 2 * (b + g) - if (paint) b + g else 0f; sheet(p, px, oy, pw, room)
                val gap = 4f; val cw = (pw - 7 * gap) / 8; val cy = oy + room + g
                for (i in 0 until p.area.colors) put(Btn.COLOR, px + i * (cw + gap), cy, cw, b, i)
                if (p.area == Area.EMBLEM && paint) put(Btn.BRUSH, px + pw / 2 - b * 1.2f, cy, b * 2.4f, b)
            }
            Page.PAINT -> {
                val keys = listOf(Btn.UNDO, Btn.CLEAR, Btn.SOUND, Btn.DONE)
                val left = if (stacked) 0f else radio?.wide(slim(p)) ?: 0f
                val d = if (stacked) minOf((w - 2 * ex) / (2 * HALF), (h - 2 * ey - b - 3 * g) / LINES, if (tight && radio != null) (h - radio.high(false) - 4 - b - 2 * g - ey) / LINES else h) else if (left > 0) minOf((w - left - g - ex - b - 3 * g) / (2 * HALF), (h - 2 * ey) / LINES) else minOf((w - 2 * ex - 2 * (b + 3 * g)) / (2 * HALF), (h - 2 * ey) / LINES)
                val x = if (left == 0f) (w - 2 * HALF * d) / 2 else maxOf((w - 2 * HALF * d) / 2, left + g); val y = if (stacked) minOf((h - b - 3 * g - LINES * d) / 2, if (tight && radio != null) h - radio.high(false) - 4 - b - 2 * g - LINES * d else h) else (h - LINES * d) / 2; view = Rect4(x, y, 2 * HALF * d, LINES * d)
                for (l in 0 until LINES) for (c in 0 until 2 * HALF) put(Btn.CELL, x + c * d, y + l * d, d, d, l * 2 * HALF + c)
                if (stacked) keys.forEachIndexed { i, k -> put(k, (w - 4 * b - 6 * g) / 2 + i * (b + 2 * g), view.bottom + 2 * g, b) } else { val step = (h - 2 * ey - 4 * b) / 3; keys.forEachIndexed { i, k -> put(k, w - ex - b, ey + i * (b + step), b) } }
            }
            Page.COMIC -> {
                val lw = if (stacked) w - 2 * ex else if (narrow) 5 * 48f + 4 * g else maxOf((w - 2 * ex - 2 * g) * if (low) .475f else .5f, 5 * 64f + 4 * g); val top = if (small) minOf(b, (lw - 64f - 6 * g) / 5) else minOf(b, (lw - 4 * g) / 5); val start = 5 * (top + g) + if (small) g else 0f; val beside = tight && lw - start >= 63.9f; val keys = listOfNotNull(Btn.HOME, Btn.SOUND, Btn.UNDO, Btn.SWAP, Btn.CUT.takeIf { p.film!!.panels.size > FEWEST })
                keys.forEachIndexed { i, k -> put(k, ex + i * (top + g), ey, top) }
                val sw = (lw - 3 * g) / 4; val sh = maxOf(sw * 9 / 16, if (low) 64f else 72f); val y0 = ey + top + g
                val vh = minOf(lw * 9 / 16, if (tight) (h - ey - y0 - sh - 3 * g - 2 * (b + g) - 2 * 64f - g - if (beside) 0f else b + g).coerceAtMost(h * .30f).coerceAtLeast(48f) else if (stacked) minOf(h * .30f, h - ey - y0 - sh - 3 * g - 2 * (b + g) - 3 * 64f - 2 * g - (b + g) - 4) else h - ey - y0 - sh - g); val vw = vh * 16 / 9; val slack = if (stacked) 0f else (h - ey - y0 - sh - g - vh) / 2
                view = Rect4(ex + (lw - vw) / 2, y0 + slack, vw, vh); put(Btn.PREVIEW, view.x, view.y, vw, vh); val sy = view.bottom + g
                for (i in p.film!!.panels.indices) put(Btn.PANEL, ex + i * (sw + g), sy, sw, sh, i); if (p.film!!.panels.size < MOST) put(Btn.NEW, ex + 3 * (sw + g), sy, sw, sh)
                val rx = if (stacked) ex else ex + lw + 2 * g; val rw = w - ex - rx; val ry = if (stacked) sy + sh + 2 * g else ey + b + g; val tw = (rw - 3 * g) / 4
                for (i in 0..Tab.entries.size) put(if (i == Tab.entries.size) Btn.DICE else Btn.TAB, rx + i % 4 * (tw + g), ry + i / 4 * (b + g), tw, b, if (i == Tab.entries.size) 0 else i)
                val oy = ry + 2 * (b + g); sheet(p, rx, oy, rw, h - ey - oy - if (stacked && !beside) b + g else 0f)
                // Im niedrigen Fenster steht „Film ab“ oben neben den runden Knöpfen; das spart eine ganze Reihe. Bleibt dort zu wenig für einen Finger, hat er unten seine eigene.
                if (beside) put(Btn.ACTION, ex + start, ey, lw - start, b) else put(Btn.ACTION, rx, if (stacked) h - ey - b else ey, rw, b)
            }
        }
    }

    /** Sechs Bilder in zwei Reihen, und daneben der Pfeil zu den nächsten. */
    private fun MutableMap<Id, Rect4>.sheet(p: Play, x: Float, y: Float, w: Float, room: Float) {
        val mw = if (narrow || small) 48f else 64f; val more = if (p.sheets > 1) mw + g else 0f; val cols = p.cols; val rows = PER_PAGE / cols
        val tw = (w - more - (cols - 1) * g) / cols; val th = ((room - (rows - 1) * g) / rows).coerceAtMost(tw * if (cols == 2) .62f else 1.15f); val all = rows * th + (rows - 1) * g; val top = y + (room - all) / 2
        p.onSheet.forEachIndexed { i, n -> this[Id(Btn.OPTION, n)] = Rect4(x + i % cols * (tw + g), top + i / cols * (th + g), tw.coerceAtLeast(8f), th.coerceAtLeast(8f)) }
        if (p.sheets > 1) this[Id(Btn.MORE)] = Rect4(x + w - mw, top, mw, all.coerceAtLeast(8f))
    }
}
