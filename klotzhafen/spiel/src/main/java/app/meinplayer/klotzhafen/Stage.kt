package app.meinplayer.klotzhafen

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LightingColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import app.meinplayer.spiel.*
import kotlin.math.abs
import kotlin.math.sin

/** Wo was auf dem Bildschirm liegt. Unten bleibt Platz für das Regal, darüber das Wasser für die Schiffe. */
/** [inset] hält die äussersten Spalten vom Rand weg: Manche Fernseher schneiden dort ab, und jeder Klotz zeigt rechts noch seine Seite. */
class Layout(val w: Float, val h: Float, val tray: Float, dp: Float, inset: Float = 0f) {
    val front = (h * .145f).coerceIn(44 * dp, 100 * dp)
    val base = kotlin.math.round(h - tray - front)
    // Ganze Bildpunkte, damit zwischen zwei Steinen nie ein heller Spalt durchscheint.
    val cw = kotlin.math.floor((w - 2 * inset) / COLS).coerceAtLeast(1f)
    val left = kotlin.math.round((w - cw * COLS) / 2)
    val ch = kotlin.math.round(minOf(cw * .84f, (base - 4 * dp) / (ROWS + LANTERN + 1.06f))).coerceAtLeast(1f)
    val walk = base + front * .2f
    val sea = base + front * .86f
    fun col(x: Float) = kotlin.math.floor((x - left) / cw).toInt().coerceIn(0, COLS - 1)
    fun row(y: Float) = if (y > base + front * .3f) -1 else ((base - y) / ch).toInt().coerceIn(0, ROWS - 1)
}

/** Stellt die fertigen Bilder zusammen. Während des Zeichnens entsteht kein neues Objekt, damit die Bewegung auf schwachen Geräten nicht stockt. */
class Stage(val at: Layout, private val guest: Guest? = null) {
    val painter = Painter(at.cw, at.ch)
    private val cw = at.cw
    private val ch = at.ch
    private val skies = Array(3) { sky(it) }
    private val land = land()
    private val lit = painter.lit()
    private val glow = painter.glow(ch * .95f, 0xFFFFD27A.toInt(), .55f)
    private val beam = beam()
    private val puff = painter.puff(ch * .2f)
    private val heart = painter.heart(ch * .2f)
    private val people = Array(LOOKS) { painter.resident(it) }
    /** Gross gemalt für die Sprechblase. */
    val face = Painter(at.cw * 1.8f, at.ch * 1.8f).resident(1)
    private val clouds = Array(3) { painter.cloud(at.w * (.13f + it * .035f)) }
    private val far = painter.piece(Kind.BOAT, 0)
    private val filters = Array(33) { k -> val t = k / 32f; if (k == 0) null else LightingColorFilter(android.graphics.Color.rgb(l(255, 96, t), l(255, 108, t), l(255, 168, t)), android.graphics.Color.rgb(0, (4 * t).toInt(), (14 * t).toInt())) }
    private fun l(a: Int, b: Int, t: Float) = (a + (b - a) * t).toInt()

    private val pic = Paint(Paint.FILTER_BITMAP_FLAG)
    private val glowing = Paint(Paint.FILTER_BITMAP_FLAG)
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
    private val path = Path()
    private val whole = RectF(0f, 0f, at.w + 4, at.h + 4)
    private var seen = -1
    private var order = arrayOf<Block>()
    private var looks = arrayOf<Sprite>()
    private var posts = FloatArray(0)
    private var chimneys = FloatArray(0)
    /** Trägt der Turm seine Laterne? Gehört zum Stein an derselben Stelle in [order]. */
    private var crown = BooleanArray(0)
    private var aimed: Piece? = null
    private var aimedAt = -1
    private var aimedLook: Sprite? = null

    /** Nur nach einer Änderung an der Stadt wird neu sortiert und das passende Bild je Stein gewählt. */
    private fun arrange(life: Life) {
        val t = life.town
        order = life.blocks.sortedWith(compareBy({ it.piece.kind == Kind.CRANE }, { it.piece.y }, { it.piece.x })).toTypedArray()
        val smoking = life.houses.mapNotNull { h -> h.pieces.filter { it.kind == Kind.ROOF && t.at(it.x, it.top) == null }.maxByOrNull { it.y * 100 - it.x }?.id }.toSet()
        looks = Array(order.size) { painter.piece(order[it].piece.kind, order[it].piece.color, variant(t, order[it].piece, order[it].piece.id in smoking)) }
        crown = BooleanArray(order.size) { val p = order[it].piece; p.kind == Kind.TOWER && t.at(p.x, p.y + 1) == null }
        chimneys = order.filter { it.piece.id in smoking }.flatMap { listOf(it.piece.x + .63f, it.piece.y + 1.34f) }.toFloatArray()
        val p = ArrayList<Float>()
        for (q in t.pieces) if (q.kind != Kind.BOAT) for (c in q.cols) {
            if (q.kind == Kind.BRIDGE && c != q.x && c != q.x + 3) continue
            if (q.y == 0) { if (isWater(c)) p += listOf(c.toFloat(), 0f, -1f); continue }
            if (t.at(c, q.y - 1) == null) p += listOf(c.toFloat(), q.y.toFloat(), ((q.y - 1 downTo 0).firstOrNull { t.at(c, it) != null } ?: -1) + 1f)
        }
        posts = p.toFloatArray()
        seen = life.version
    }

    fun draw(c: Canvas, life: Life, ahead: Float) {
        if (seen != life.version) arrange(life)
        val time = life.tick + ahead
        val k = life.dark
        // Tag, Abendrot und Nacht sind drei fertige Himmel, die langsam ineinander übergehen.
        val i = if (k < .5f) 0 else 1
        val f = (k - i * .5f) * 2
        pic.colorFilter = null; pic.alpha = 255
        c.drawBitmap(skies[if (f > .995f) i + 1 else i], null, whole, pic)
        if (f in .005f..0.995f) { pic.alpha = (f * 255).toInt(); c.drawBitmap(skies[i + 1], null, whole, pic) }
        val filter = filters[(k * 32).toInt().coerceIn(0, 32)]
        pic.colorFilter = filter; fill.colorFilter = filter; line.colorFilter = filter
        pic.alpha = (230 - 150 * k).toInt()
        for (n in clouds.indices) { val span = at.w * 1.4f; val x = ((n * .37f + .1f) * span + (if (life.calm) 0f else time * at.w * .000045f * (1 + n * .3f))) % span - at.w * .2f; put(c, clouds[n], x, at.h * (.12f + .075f * ((n * 2) % 3)), pic) }
        pic.alpha = 255
        farShip(c, life, time)
        ripples(c, life, time, k)
        c.save(); c.translate(at.left, 0f)
        c.drawBitmap(land.bitmap, 0f, at.base - land.y, pic)
        drawPosts(c)
        drawBlocks(c, life, ahead)
        drawLights(c, life, ahead, time)
        smoke(c, life, time, k)
        for (m in life.people.indices) {
            val p = life.people[m]; if (p.out <= 0f) continue
            val x = (p.px + (p.x - p.px) * ahead) * cw
            val going = p.x != p.px
            val hop = if (p.hop > 0) abs(sin((p.hop - ahead) * .13f)) * ch * .16f else if (going) abs(sin(time * .16f + p.look)) * ch * .035f else 0f
            c.save(); c.translate(x, at.walk + (p.look % 3) * at.front * .035f - hop); val s = p.out; c.scale(if (p.right) s else -s, s); put(c, people[p.look], 0f, 0f, pic); c.restore()
        }
        life.guest?.let { if (guest != null) drawKiro(c, life, ahead, time, it, guest) }
        drawKiro(c, life, ahead, time, life.kiro, null)
        drawBoats(c, life, ahead, time)
        if (life.joy > 0) for (n in 0..5) {
            val t = ((240 - life.joy + ahead) - n * 18) / 130f
            if (t <= 0f || t >= 1f) continue
            glowing.alpha = (255 * (1 - t) * (t * 8).coerceAtMost(1f)).toInt()
            put(c, heart, (life.joyX + (n - 2.5f) * .42f + sin(t * 5 + n) * .12f) * cw, at.base - (1.2f + t * 2.6f + (n % 2) * .3f) * ch, glowing)
        }
        c.restore()
    }

    private fun put(c: Canvas, s: Sprite, x: Float, y: Float, p: Paint) = c.drawBitmap(s.bitmap, x - s.x, y - s.y, p)

    private fun farShip(c: Canvas, life: Life, time: Float) {
        val span = at.w * 1.3f
        val x = (at.w * .62f + if (life.calm) 0f else time * at.w * .00006f) % span - at.w * .15f
        c.save(); c.translate(x, at.base - ch * .78f); c.scale(.3f, .3f); put(c, far, 0f, 0f, pic); c.restore()
    }

    private fun ripples(c: Canvas, life: Life, time: Float, k: Float) {
        line.color = WHITE; line.strokeWidth = ch * .035f
        for (n in 0 until 26) {
            val deep = (n * 7 % 26) / 26f
            val y = at.base - ch * .6f + deep * (at.front + ch * .6f)
            val x = ((n * .618f) % 1f) * at.w * 1.04f + (if (life.calm) 0f else sin(time * .012f + n) * cw * .12f)
            val len = cw * (.1f + deep * .22f)
            line.alpha = ((.22f + .16f * if (life.calm) 0f else sin(time * .017f + n * 2)) * (255 - 110 * k)).toInt()
            c.drawLine(x - len, y, x + len, y, line)
        }
    }

    private fun drawPosts(c: Canvas) {
        fill.color = WOOD
        var i = 0
        while (i < posts.size) {
            val x = posts[i] * cw; val top = at.base - posts[i + 1] * ch; val water = posts[i + 2] < 0
            if (water) { fill.color = 0xFFC48E5B.toInt(); c.drawRoundRect(x - cw * .03f, top - ch * .02f, x + cw * 1.06f, top + ch * .13f, ch * .05f, ch * .05f, fill) }
            else for (n in 0..1) { fill.color = if (n == 0) WOOD else 0xFF96643A.toInt(); val l = x + cw * (.14f + n * .56f); c.drawRoundRect(l, top - ch * .05f, l + cw * .15f, at.base - posts[i + 2] * ch, ch * .04f, ch * .04f, fill) }
            i += 3
        }
    }

    private fun drawBlocks(c: Canvas, life: Life, ahead: Float) {
        for (i in order.indices) {
            val b = order[i]; if (b.piece.kind == Kind.BOAT || b.wait > 0) continue
            val x = life.x(b, ahead) * cw; var y = at.base - life.y(b, ahead) * ch
            if (b.gone) { val t = b.part(); pic.alpha = (255 * (1 - t)).toInt(); y -= t * ch * .5f }
            else if (b.span > 0 && b.left > 0 && b.fromY > b.piece.y + 1) pic.alpha = (255 * (b.part() * 4).coerceAtMost(1f)).toInt()
            put(c, looks[i], x, y, pic); pic.alpha = 255
            if (b.piece.kind == Kind.CRANE) hook(c, life, x, y, b.piece.id, ahead)
        }
    }

    private fun hook(c: Canvas, life: Life, x: Float, y: Float, id: Int, ahead: Float) {
        val hx = x - cw * (.62f + .16f * life.sway(.008f, id.toFloat(), ahead)); val hy = y - ch * (1.15f + .2f * life.sway(.011f, id * 2f, ahead))
        line.color = 0xFF3A4A6B.toInt(); line.alpha = 255; line.strokeWidth = cw * .03f
        c.drawLine(hx, y - ch * 1.87f, hx, hy, line)
        fill.color = WOOD; fill.alpha = 255; c.drawRoundRect(hx - cw * .16f, hy, hx + cw * .16f, hy + ch * .26f, ch * .05f, ch * .05f, fill)
        fill.color = 0xFFD9A86C.toInt(); c.drawRect(hx - cw * .16f, hy + ch * .09f, hx + cw * .16f, hy + ch * .13f, fill)
    }

    private fun drawLights(c: Canvas, life: Life, ahead: Float, time: Float) {
        if (life.dark < .28f) return
        for (i in order.indices) {
            val b = order[i]; if (b.gone || b.left > 0) continue
            val p = b.piece; val on = life.light(p.id); if (on <= 0f && p.kind == Kind.WINDOW) continue
            val x = p.x * cw; val y = at.base - p.y * ch
            // Laternen und Leuchtturm bleiben auch in der Nacht ein wenig an: ganz dunkel wird es nie.
            val stay = ((life.dark - .35f) * 4).coerceIn(0f, 1f) * if (life.asleep) .75f else 1f
            when (p.kind) {
                Kind.WINDOW -> { glowing.alpha = (255 * on).toInt(); put(c, lit, x, y, glowing); glowing.alpha = (150 * on).toInt(); put(c, glow, x + cw * .5f, y - ch * .5f, glowing) }
                Kind.LAMP -> { glowing.alpha = (255 * stay).toInt(); put(c, glow, x + cw * .5f, y - ch * .7f, glowing) }
                Kind.TOWER -> if (crown[i]) {
                    val mx = x + cw * .535f; val my = y - ch * 1.3f
                    val turn = life.sway(.006f, 1f, ahead)
                    glowing.alpha = (170 * stay * (.35f + .65f * abs(turn).coerceAtMost(1f))).toInt()
                    c.save(); c.translate(mx, my); c.scale(if (turn < 0) -(.25f - turn * .75f) else .25f + turn * .75f, 1f); put(c, beam, 0f, 0f, glowing); c.restore()
                    glowing.alpha = (255 * stay).toInt(); put(c, glow, mx, my, glowing)
                }
                else -> Unit
            }
        }
    }

    private fun smoke(c: Canvas, life: Life, time: Float, k: Float) {
        if (life.asleep && life.sleepTicks > 600) return
        var i = 0
        while (i < chimneys.size) {
            for (n in 0..2) {
                val t = if (life.calm) .2f + n * .22f else ((time + i * 41 + n * 80) % 240) / 240
                val s = .35f + t * .95f
                pic.alpha = (200 * (1 - t) * (t * 6).coerceAtMost(1f)).toInt()
                c.save(); c.translate((chimneys[i] + t * .45f + sin(t * 5 + n) * .05f) * cw, at.base - (chimneys[i + 1] + t * 1.1f) * ch); c.scale(s, s); put(c, puff, 0f, 0f, pic); c.restore()
            }
            i += 2
        }
        pic.alpha = 255
    }

    private fun drawBoats(c: Canvas, life: Life, ahead: Float, time: Float) {
        for (i in order.indices) {
            val b = order[i]; val p = b.piece; if (p.kind != Kind.BOAT || b.wait > 0) continue
            if (b.gone) pic.alpha = (255 * (1 - b.part())).toInt()
            val x = life.x(b, ahead) * cw; val y = at.sea - ch * .08f + life.sway(.022f, p.id * 1.7f, ahead) * ch * .035f
            c.save(); c.translate(x + cw, y); c.rotate(life.sway(.016f, p.id.toFloat(), ahead) * 1.1f); put(c, looks[i], -cw, 0f, pic); c.restore()
            fill.color = 0xFFE4F6FC.toInt(); fill.alpha = 120; c.drawOval(x + cw * .12f, y + ch * .02f, x + cw * 1.9f, y + ch * .15f, fill); fill.alpha = 255
            if (life.dark > .35f && !b.gone) { glowing.alpha = (200 * ((life.dark - .35f) * 3).coerceAtMost(1f)).toInt(); put(c, glow, x + cw * 1.1f, y - ch * .7f, glowing) }
            pic.alpha = 255
        }
    }

    /** Zeigt, wo der Stein landet oder welcher Stein gemeint ist: Leuchtrahmen, helle Spalte und ein durchscheinendes Vorbild. */
    fun aim(c: Canvas, life: Life, piece: Piece, taking: Boolean, ahead: Float, claw: Boolean = taking) {
        c.save(); c.translate(at.left, 0f)
        val boat = piece.kind == Kind.BOAT
        // Ein Schiff lässt sich auch unterwegs greifen, der Rahmen fährt dann mit.
        val l = (if (boat && taking) life.x(piece, ahead) else piece.x.toFloat()) * cw; val r = l + piece.kind.w * cw
        val b = if (boat) at.sea + ch * .06f else at.base - piece.y * ch; val t = b - ch * if (boat) 1.1f else piece.kind.h.toFloat()
        val pulse = .5f + .5f * life.sway(.07f, 0f, ahead)
        if (!taking) {
            pic.colorFilter = null; pic.alpha = 165; put(c, look(life, piece), l, if (boat) at.sea else b, pic); pic.alpha = 255
            fill.colorFilter = null; fill.color = WHITE; fill.alpha = 34; c.drawRect(l, 0f, r, t.coerceAtLeast(0f), fill); fill.alpha = 255
        }
        val o = ch * (.05f + .05f * pulse)
        line.colorFilter = null
        line.color = NAVY; line.alpha = 150; line.strokeWidth = ch * .15f; c.drawRoundRect(l - o, t - o, r + o, b + o, ch * .2f, ch * .2f, line)
        line.color = if (taking) 0xFFFF7A66.toInt() else 0xFFFFD25E.toInt(); line.alpha = 255; line.strokeWidth = ch * .085f; c.drawRoundRect(l - o, t - o, r + o, b + o, ch * .2f, ch * .2f, line)
        if (claw) claw(c, (l + r) / 2, t - ch * (.18f + .1f * pulse), ch * .5f)
        c.restore()
    }

    private fun look(life: Life, piece: Piece): Sprite {
        if (piece !== aimed || aimedAt != life.version) { aimed = piece; aimedAt = life.version; aimedLook = painter.piece(piece.kind, piece.color, variant(life.town, piece, false)) }
        return aimedLook!!
    }

    /** Vor dem ersten Stein: Ein helles Vorbild und eine Hand, die dorthin tippt. So braucht es keine Erklärung. */
    fun invite(c: Canvas, life: Life, piece: Piece, ahead: Float) {
        val boat = piece.kind == Kind.BOAT
        val t = if (life.calm) .5f else ((life.tick + ahead) % 150) / 150
        // Hinunter, kurz drücken, wieder hinauf.
        val press = if (life.calm) 1f else ((if (t < .5f) t * 2 else 2 - t * 2) * 1.5f).coerceAtMost(1f).let { it * it * (3 - 2 * it) }
        c.save(); c.translate(at.left, 0f)
        val x = piece.x * cw; val y = if (boat) at.sea else at.base
        pic.colorFilter = null; pic.alpha = (90 + 110 * press).toInt(); put(c, look(life, piece), x, y, pic); pic.alpha = 255
        hand(c, x + piece.kind.w * cw * .5f, y - ch * (.42f + .55f * (1 - press)), ch * 1.1f)
        c.restore()
    }

    private fun hand(c: Canvas, x: Float, y: Float, s: Float) {
        fill.colorFilter = null
        for (pass in 0..1) {
            val o = if (pass == 0) s * .05f else 0f; fill.color = if (pass == 0) NAVY else WHITE; fill.alpha = 255
            c.save(); c.rotate(-16f, x, y)
            c.drawRoundRect(x - s * .09f - o, y - o, x + s * .09f + o, y + s * .55f + o, s * .1f, s * .1f, fill)
            for (n in 1..3) c.drawRoundRect(x - s * .09f + n * s * .15f - o, y + s * (.22f + n * .025f) - o, x + s * .09f + n * s * .15f + o, y + s * .6f + o, s * .09f, s * .09f, fill)
            c.drawRoundRect(x - s * .25f - o, y + s * .36f - o, x - s * .08f + o, y + s * .62f + o, s * .09f, s * .09f, fill)
            c.drawRoundRect(x - s * .2f - o, y + s * .42f - o, x + s * .54f + o, y + s * .86f + o, s * .2f, s * .2f, fill)
            c.restore()
        }
    }

    /** Pfeil zum Regal für die Fernbedienung. */
    fun down(c: Canvas, life: Life, col: Int, ahead: Float) {
        val x = at.left + (col + .5f) * cw; val y = at.h - at.tray - ch * (.62f + .12f * life.sway(.07f, 0f, ahead)); val s = ch * .3f
        line.colorFilter = null; path.rewind(); path.moveTo(x - s, y); path.lineTo(x, y + s * .85f); path.lineTo(x + s, y)
        line.color = NAVY; line.alpha = 255; line.strokeWidth = s * .75f; c.drawPath(path, line); line.color = 0xFFFFD25E.toInt(); line.strokeWidth = s * .42f; c.drawPath(path, line)
    }

    /** Der Greifhaken aus dem Regal, nach unten gerichtet. */
    private fun claw(c: Canvas, x: Float, y: Float, s: Float) {
        path.rewind(); path.moveTo(x - s * .45f, y); path.lineTo(x - s * .5f, y - s * .4f); path.lineTo(x, y - s * .7f); path.lineTo(x + s * .5f, y - s * .4f); path.lineTo(x + s * .45f, y)
        line.color = NAVY; line.strokeWidth = s * .3f; c.drawPath(path, line); line.color = CREAM; line.strokeWidth = s * .16f; c.drawPath(path, line)
    }

    // --- Kiro ---

    private fun drawKiro(c: Canvas, life: Life, ahead: Float, time: Float, q: Kiro, who: Guest?) {
        val col = (q.x).toInt().coerceIn(0, COLS - 1)
        val high = q.y > .05f
        // Kiro bleibt auch abends gut zu sehen.
        val soft = filters[(life.dark * 14).toInt()]; fill.colorFilter = soft; line.colorFilter = soft
        val x = (q.px + (q.x - q.px) * ahead) * cw + if (high) painter.d * .5f else 0f
        val y = at.base - (q.py + (q.y - q.py) * ahead) * ch - if (high) painter.dy * .4f else 0f
        c.save(); c.translate(x, y + if (!high && isWater(col)) 0f else if (high) 0f else at.front * .06f)
        val size = minOf(ch * 1.16f, cw); val sleeps = life.asleep && !q.running && life.sleepTicks > 200
        if (who != null) who.draw(c, size, q.move, q.part, time, q.right, sleeps, life.calm, life.dark) else kiro(c, size, q.move, q.part, time, q.right, sleeps, life.calm)
        c.restore()
    }

    /** Kiro ist unser eigener kleiner Ninja: nachtblau, mit bernsteinfarbenem Schal. [s] ist seine Grösse. */
    fun kiro(c: Canvas, s: Float, move: Move?, part: Float, time: Float, right: Boolean, sleeps: Boolean, calm: Boolean) {
        val suit = 0xFF3E5CA6.toInt(); val dark = 0xFF2E4784.toInt()
        val run = move == Move.RUN; val climb = move == Move.CLIMB; val air = move == Move.HOP || move == Move.GLIDE
        val beat = if (calm && move == null) 0f else sin(time * if (move == null) .045f else .42f)
        c.save(); if (!right) c.scale(-1f, 1f)
        if (move == null) c.translate(0f, s * .09f)
        val bob = if (run) abs(beat) * s * .05f else if (move == null) beat * s * .008f else 0f
        c.translate(0f, -bob); if (run) c.rotate(5f)
        if (move == Move.GLIDE) { // Ein Papierschirm trägt ihn sanft hinunter.
            line.color = WOOD; line.alpha = 255; line.strokeWidth = s * .035f; c.drawLine(s * .1f, -s * .5f, s * .1f, -s * 1.35f, line)
            for (n in 0..3) { fill.color = if (n % 2 == 0) 0xFFE8604C.toInt() else CREAM; c.drawArc(-s * .48f, -s * 1.62f, s * .68f, -s * .98f, 180f + n * 45f, 45f, true, fill) }
        }
        // Schal hinten
        val wave = if (calm) 0f else sin(time * .13f) * s * .035f
        path.rewind(); path.moveTo(-s * .1f, -s * .42f); path.quadTo(-s * .3f, -s * .5f + wave, -s * .46f, -s * (if (move == null) .26f else .46f) - wave); path.lineTo(-s * .42f, -s * (if (move == null) .14f else .34f) - wave); path.quadTo(-s * .26f, -s * .34f + wave, -s * .08f, -s * .32f); path.close()
        fill.color = 0xFFDD9C2E.toInt(); fill.alpha = 255; c.drawPath(path, fill)
        // Beine
        fill.color = dark
        val swing = if (run) beat * 32f else if (climb) beat * 24f else if (air) 28f else 0f
        for (n in 0..1) {
            c.save(); c.translate(if (n == 0) -s * .07f else s * .08f, -s * .17f)
            c.rotate(if (move == null) (if (n == 0) -62f else -50f) else if (n == 0) swing else -swing)
            c.drawRoundRect(-s * .06f, -s * .03f, s * .06f, s * .17f, s * .05f, s * .05f, fill); c.restore()
        }
        fill.color = suit; c.drawRoundRect(-s * .17f, -s * .44f, s * .17f, -s * .1f, s * .1f, s * .1f, fill)
        fill.color = AMBER; c.drawRect(-s * .17f, -s * .22f, s * .17f, -s * .165f, fill)
        // Arme
        fill.color = dark
        for (n in 0..1) {
            c.save(); c.translate(if (n == 0) -s * .14f else s * .14f, -s * .38f)
            c.rotate(when { climb -> 180f + (if (n == 0) beat else -beat) * 26f; move == Move.GLIDE && n == 1 -> 175f; air -> if (n == 0) 120f else -120f; run -> (if (n == 0) -beat else beat) * 42f; else -> if (n == 0) 12f else -14f })
            c.drawRoundRect(-s * .05f, -s * .02f, s * .05f, s * .19f, s * .05f, s * .05f, fill); c.restore()
        }
        head(c, s, sleeps, if (move == null) (time + 200) % 260 < 7 else false)
        fill.color = AMBER; c.drawRoundRect(-s * .17f, -s * .46f, s * .18f, -s * .375f, s * .04f, s * .04f, fill)
        c.restore()
        if (sleeps) for (n in 0..2) { val t = if (calm) .3f + n * .2f else ((time + n * 70) % 210) / 210; line.color = CREAM; line.alpha = (200 * (1 - t)).toInt(); line.strokeWidth = s * .03f
            val z = s * (.05f + t * .05f); val zx = s * (.32f + t * .22f); val zy = -s * (.85f + t * .6f); c.drawLine(zx - z, zy - z, zx + z, zy - z, line); c.drawLine(zx + z, zy - z, zx - z, zy + z, line); c.drawLine(zx - z, zy + z, zx + z, zy + z, line) }
    }

    private fun head(c: Canvas, s: Float, closed: Boolean, blink: Boolean) {
        fill.alpha = 255
        fill.color = 0xFFDD9C2E.toInt(); path.rewind(); path.moveTo(-s * .24f, -s * .72f); path.lineTo(-s * .4f, -s * .82f); path.lineTo(-s * .36f, -s * .68f); path.lineTo(-s * .42f, -s * .6f); path.close(); c.drawPath(path, fill)
        fill.color = 0xFF3E5CA6.toInt(); c.drawRoundRect(-s * .28f, -s * .9f, s * .28f, -s * .4f, s * .22f, s * .22f, fill)
        fill.color = 0xFF6482CC.toInt(); c.drawOval(-s * .16f, -s * .88f, s * .1f, -s * .8f, fill)
        fill.color = 0xFFFFE0BD.toInt(); c.drawRoundRect(-s * .17f, -s * .69f, s * .27f, -s * .5f, s * .09f, s * .09f, fill)
        fill.color = AMBER; c.drawRoundRect(-s * .28f, -s * .77f, s * .28f, -s * .69f, s * .02f, s * .02f, fill)
        for (n in 0..1) { val ex = s * (-.04f + n * .19f)
            if (closed || blink) { line.color = NAVY; line.alpha = 255; line.strokeWidth = s * .028f; c.drawLine(ex - s * .035f, -s * .59f, ex + s * .035f, -s * .59f, line) }
            else { fill.color = NAVY; c.drawOval(ex - s * .036f, -s * .65f, ex + s * .036f, -s * .54f, fill); fill.color = WHITE; c.drawCircle(ex + s * .012f, -s * .62f, s * .014f, fill) } }
    }

    // --- Hintergrund, einmal gemalt ---

    private fun sky(which: Int): Bitmap = painter.sprite(at.w, at.h, 0f, 0f, .5f) { c ->
        val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG)
        fun tone(vararg v: Long) = v[which].toInt()
        val horizon = at.base - ch * .72f
        p.shader = LinearGradient(0f, 0f, 0f, horizon, intArrayOf(tone(0xFF6FC0EE, 0xFF4B5A9E, 0xFF0C1430), tone(0xFFA9DCF6, 0xFFD98BA0, 0xFF1B2C57), tone(0xFFEAF7F6, 0xFFFFD39A, 0xFF35507F)), floatArrayOf(0f, .58f, 1f), Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, at.w, horizon, p); p.shader = null
        val sx = at.w * .47f; val sy = at.h * if (which == 1) .47f else .2f; val sr = at.h * .05f
        p.shader = RadialGradient(sx, sy, sr * 5, tone(0x88FFF6CE, 0x99FFE0A0, 0x33DCE8FF), 0x00FFFFFF, Shader.TileMode.CLAMP); c.drawCircle(sx, sy, sr * 5, p); p.shader = null
        if (which == 2) { p.color = 0xFFFFF6DD.toInt(); for (n in 0 until 70) { p.alpha = 90 + n * 53 % 150; c.drawCircle((n * .6180339f % 1f) * at.w, (n * .3819f * 1.7f % 1f) * horizon * .8f, at.h * (.0016f + (n % 4) * .0007f), p) }; p.alpha = 255 }
        p.color = tone(0xFFFFF0B8, 0xFFFFE3AE, 0xFFFDF3D8); c.drawCircle(sx, sy, sr, p)
        if (which == 2) { p.color = 0xFFEADFC2.toInt(); c.drawCircle(sx - sr * .3f, sy - sr * .2f, sr * .2f, p); c.drawCircle(sx + sr * .35f, sy + sr * .3f, sr * .14f, p) }
        // Zwei Hügelketten geben Tiefe.
        val q = Path()
        for (layer in 0..1) {
            q.rewind(); q.moveTo(0f, horizon); val n = 5 + layer * 2; val hh = ch * (1.5f - layer * .55f)
            var x = -at.w * .05f * layer
            for (i in 0..n) { val ww = at.w * 1.15f / n; q.quadTo(x + ww / 2, horizon - hh * (.6f + ((i * 5 + layer * 3) % 7) / 7f), x + ww, horizon - hh * .12f); x += ww }
            q.lineTo(at.w, horizon); q.close()
            p.color = if (layer == 0) tone(0xFFB9DDE2, 0xFFB8809C, 0xFF263C69) else tone(0xFF97CDBB, 0xFF8F6C95, 0xFF1F3259); c.drawPath(q, p)
        }
        p.shader = LinearGradient(0f, horizon, 0f, at.h, intArrayOf(tone(0xFF8ED8EA, 0xFFF2B296, 0xFF2C4675), tone(0xFF48B2D8, 0xFF9A7BA8, 0xFF1C3158), tone(0xFF2C8DC6, 0xFF4F5795, 0xFF13213F)), floatArrayOf(0f, .4f, 1f), Shader.TileMode.CLAMP)
        c.drawRect(0f, horizon, at.w, at.h, p); p.shader = null
        p.shader = LinearGradient(sx - at.w * .1f, 0f, sx + at.w * .1f, 0f, intArrayOf(0x00FFFFFF, tone(0x44FFFFFF, 0x66FFE9C0, 0x33E8F0FF), 0x00FFFFFF), null, Shader.TileMode.CLAMP); c.drawRect(sx - at.w * .1f, horizon, sx + at.w * .1f, at.h, p)
    }.bitmap

    private fun land() = painter.sprite(cw * (COLS + .5f), ch * .6f + at.front, 0f, ch * .6f) { c ->
        val p = Paint(Paint.ANTI_ALIAS_FLAG); val q = Path()
        val wall = at.front * .62f; val path = at.front * .27f; val back = -painter.dy * 1.5f
        // Pfosten im Wasser: Darauf stehen Bausteine, und Kiro hüpft darüber.
        for (col in 0 until COLS) if (isWater(col)) for (n in 0..1) {
            val l = (col + .16f + n * .5f) * cw
            p.alpha = 255; p.shader = LinearGradient(l, 0f, l + cw * .18f, 0f, 0xFFC9945F.toInt(), 0xFF8A5B35.toInt(), Shader.TileMode.CLAMP); c.drawRoundRect(l, ch * .04f, l + cw * .18f, wall, cw * .05f, cw * .05f, p); p.shader = null
            p.color = 0xFFE3B988.toInt(); c.drawOval(l, 0f, l + cw * .18f, ch * .12f, p)
            p.color = 0x66FFFFFF; c.drawOval(l - cw * .06f, wall - ch * .05f, l + cw * .24f, wall + ch * .05f, p)
        }
        for ((n, s) in SHORES.withIndex()) {
            val l = s.first * cw - cw * .06f; val r = (s.last + 1) * cw + cw * .1f; val sand = n == 1
            val rr = at.front * .3f
            p.color = 0x44103A66; c.drawRoundRect(l - cw * .1f, wall * .8f, r + cw * .16f, wall * 1.16f, rr, rr, p); p.alpha = 255
            p.shader = LinearGradient(0f, path, 0f, wall, if (sand) 0xFFF3D7A2.toInt() else 0xFFC9BFB4.toInt(), if (sand) 0xFFD2A86C.toInt() else 0xFF8D8597.toInt(), Shader.TileMode.CLAMP)
            c.drawRoundRect(l, back, r, wall, rr, rr, p); p.shader = null
            if (!sand) { p.color = 0x33403A60; p.strokeWidth = ch * .03f; val m = (path + wall) / 2 + ch * .02f; c.drawLine(l + rr * .4f, m, r - rr * .4f, m, p)
                var x = l + cw * .5f; var k = 0; while (x < r - cw * .2f) { c.drawLine(x, if (k % 2 == 0) path else m, x, if (k % 2 == 0) m else wall - ch * .04f, p); x += cw * .42f; k++ } }
            else { p.color = 0x55B07B4A; for (k in 0 until 16) c.drawCircle(l + (r - l) * ((k * .618f) % 1f) * .94f + cw * .06f, path + (wall - path) * (.25f + (k % 5) * .13f), ch * .02f, p) }
            // Oben Gras, davor der helle Uferweg.
            p.alpha = 255; q.rewind(); q.addRoundRect(RectF(l, back, r, path), rr * .8f, rr * .8f, Path.Direction.CW)
            p.shader = LinearGradient(0f, back, 0f, path, if (sand) 0xFFB9DB86.toInt() else 0xFFA5D67F.toInt(), if (sand) 0xFFF6E0B2.toInt() else 0xFFEFE3CF.toInt(), Shader.TileMode.CLAMP); c.drawPath(q, p); p.shader = null
            p.color = 0x66FFFFFF; p.strokeWidth = ch * .035f; c.drawLine(l + rr, path - ch * .02f, r - rr, path - ch * .02f, p)
            for (k in s) { val x = (k + .5f + ((k * 5) % 3 - 1) * .3f) * cw; p.color = 0xFF6DB565.toInt(); p.strokeWidth = ch * .035f; p.strokeCap = Paint.Cap.ROUND; for (m in -1..1) c.drawLine(x, back + ch * .12f, x + m * ch * .06f, back - ch * .04f, p) }
        }
    }

    private fun beam() = painter.sprite(cw * 4.2f, ch * 2f, 0f, ch) { c ->
        val p = Paint(Paint.ANTI_ALIAS_FLAG); p.shader = LinearGradient(0f, 0f, cw * 4.1f, 0f, 0xBBFFE9A6.toInt(), 0x00FFE9A6, Shader.TileMode.CLAMP)
        val q = Path(); q.moveTo(0f, -ch * .1f); q.lineTo(cw * 4.1f, -ch * .8f); q.lineTo(cw * 4.1f, ch * .8f); q.lineTo(0f, ch * .1f); q.close(); c.drawPath(q, p)
    }
}

/** Welche Gestalt ein Stein bei diesen Nachbarn hat. */
fun variant(t: Town, p: Piece, smoking: Boolean): Int = when (p.kind) {
    Kind.STONE -> if (p.y == 0 && p.id >= 0 && t.at(p.x - 1, 0)?.kind != Kind.STONE) 1 else 0
    Kind.ROOF -> (if (t.at(p.x - 1, p.y)?.kind == Kind.ROOF) 1 else 0) + (if (t.at(p.x + 1, p.y)?.kind == Kind.ROOF) 2 else 0) + if (smoking) 4 else 0
    Kind.TOWER -> (if (t.at(p.x, p.y + 1) == null) 1 else 0) + 2 * (p.y % 2) + if (t.at(p.x, p.y + 1)?.kind == Kind.TOWER) 4 else 0
    Kind.TREE -> p.x % 3
    else -> 0
}
