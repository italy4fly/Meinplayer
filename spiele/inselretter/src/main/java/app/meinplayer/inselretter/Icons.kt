package app.meinplayer.inselretter

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.inset
import androidx.compose.ui.graphics.drawscope.rotate
import app.meinplayer.spiel.AMBER
import app.meinplayer.spiel.CREAM
import app.meinplayer.spiel.NAVY
import app.meinplayer.spiel.PALETTE
import app.meinplayer.spiel.at
import app.meinplayer.spiel.full
import app.meinplayer.spiel.ink
import app.meinplayer.spiel.light
import app.meinplayer.spiel.shade
import app.meinplayer.spiel.way

private val Navy = Color(NAVY)
private val Amber = Color(AMBER)
private val Red = Color(PALETTE[0])

/** Jede Richtung hat ihre Farbe, auf dem Steuerkreuz und auf dem Band dieselbe. */
internal fun Go.paint() = when (this) { Go.UP -> PALETTE[4]; Go.RIGHT -> PALETTE[2]; Go.DOWN -> PALETTE[5]; Go.LEFT -> PALETTE[6]; Go.TAKE -> 0xFFF2A03D.toInt() }

/** Der Leuchtturm: Von überall führt dieser Knopf nach Hause. */
fun DrawScope.tower() {
    drawPath(way(.32f, .94f, .38f, .36f, .62f, .36f, .68f, .94f, close = true), Color.White); drawPath(way(.335f, .82f, .35f, .64f, .65f, .64f, .665f, .82f, close = true), Red); drawPath(way(.37f, .46f, .38f, .36f, .62f, .36f, .63f, .46f, close = true), Red); drawPath(way(.32f, .94f, .38f, .36f, .62f, .36f, .68f, .94f, close = true), Navy, style = ink(.045f))
    drawRect(Amber, at(.40f, .19f), Size(size.width * .2f, size.height * .16f)); full(Red, .36f, .18f, .5f, .06f, .64f, .18f); drawLine(Navy, at(.32f, .36f), at(.68f, .36f), size.width * .06f, StrokeCap.Round)
    for ((x, k) in listOf(.24f to -1, .76f to 1)) for (i in -1..1) drawLine(Amber, at(x, .27f + i * .05f), at(x + k * .17f, .27f + i * .13f), size.width * .05f, StrokeCap.Round)
}
/** Ein Pfeil auf seiner Kachel. */
fun DrawScope.arrow(go: Go, col: Color = Color.White) = if (go == Go.TAKE) take(col) else rotate(when (go) { Go.UP -> -90f; Go.DOWN -> 90f; Go.LEFT -> 180f; else -> 0f }) { val p = way(.14f, .38f, .50f, .38f, .50f, .16f, .90f, .50f, .50f, .84f, .50f, .62f, .14f, .62f, close = true); drawPath(p, col); drawPath(p, col, style = ink(.06f)) }
/** Aufladen: etwas kommt in die Kiste. */
fun DrawScope.take(col: Color = Color.White) { drawLine(col, at(.5f, .08f), at(.5f, .34f), size.width * .13f, StrokeCap.Round); full(col, .30f, .30f, .70f, .30f, .5f, .52f); drawPath(way(.12f, .56f, .20f, .88f, .80f, .88f, .88f, .56f), col, style = ink(.12f)) }
/** Eine Kachel mit Farbe, Kante und Pfeil. Gilt sie mehrmals, stehen unten so viele Punkte. */
fun DrawScope.tile(t: Tile, pale: Boolean = false) {
    val col = t.go.paint(); val r = CornerRadius(size.width * .22f); val lip = size.height * .07f; val a = if (pale) .42f else 1f
    drawRoundRect(Color(shade(col, .34f)), Offset(0f, lip), Size(size.width, size.height - lip), r, alpha = a); drawRoundRect(Color(col), Offset.Zero, Size(size.width, size.height - lip), r, alpha = a); drawRoundRect(Color(light(col, .28f)), Offset(size.width * .08f, size.height * .04f), Size(size.width * .84f, size.height * .10f), r, alpha = a * .8f)
    val many = t.n > 1; val q = if (many) .23f else .19f; val top = if (many) .07f else .15f
    inset(size.width * q, size.height * top, size.width * q, size.height * (2 * q - top)) { arrow(t.go, Color.White.copy(alpha = if (pale) .8f else 1f)) }
    if (many) { val g = size.width * .155f; val w = g * t.n + size.width * .06f; drawRoundRect(Color(CREAM), at(.5f, .67f) - Offset(w / 2, 0f), Size(w, size.height * .20f), CornerRadius(size.width * .1f), alpha = a); for (i in 0 until t.n) drawCircle(Navy, size.width * .058f, Offset(size.width / 2 + (i - (t.n - 1) / 2f) * g, size.height * .77f), alpha = a) }
}
/** Mal: aus einer Kachel werden mehrere. */
fun DrawScope.times() { for (i in 2 downTo 0) { drawRoundRect(Color(light(PALETTE[2], i * .25f)), at(.06f + i * .15f, .12f + i * -.03f), Size(size.width * .5f, size.height * .5f), CornerRadius(size.width * .12f)); drawRoundRect(Color.White, at(.06f + i * .15f, .12f + i * -.03f), Size(size.width * .5f, size.height * .5f), CornerRadius(size.width * .12f), style = Stroke(size.width * .035f)) }; for (i in 0..2) drawCircle(Navy, size.width * .085f, at(.24f + i * .26f, .82f)) }
/** Ein Radierer. */
fun DrawScope.rubber() = rotate(-35f) { drawRoundRect(Color(PALETTE[6]), at(.06f, .30f), Size(size.width * .88f, size.height * .40f), CornerRadius(size.width * .1f)); drawRoundRect(Color(0xFFFFF7EC), at(.42f, .30f), Size(size.width * .52f, size.height * .40f), CornerRadius(size.width * .1f)); drawRect(Color(PALETTE[4]), at(.38f, .30f), Size(size.width * .14f, size.height * .40f)); drawRoundRect(Navy, at(.06f, .30f), Size(size.width * .88f, size.height * .40f), CornerRadius(size.width * .1f), style = Stroke(size.width * .055f)) }
/** Die Glühlampe: ein kleiner Hinweis. */
fun DrawScope.bulb() { for (i in 0..4) rotate(-80f + i * 40f, at(.5f, .42f)) { drawLine(Amber, at(.5f, .02f), at(.5f, .09f), size.width * .07f, StrokeCap.Round) }; drawCircle(Color(0xFFFFDC7A), size.width * .27f, at(.5f, .42f)); drawCircle(Navy, size.width * .27f, at(.5f, .42f), style = Stroke(size.width * .055f)); drawRoundRect(Color(0xFF8D96AC), at(.38f, .68f), Size(size.width * .24f, size.height * .22f), CornerRadius(size.width * .05f)); drawLine(Navy, at(.38f, .79f), at(.62f, .79f), size.width * .05f, StrokeCap.Round); drawPath(way(.42f, .46f, .5f, .54f, .58f, .46f), Navy, style = ink(.05f)) }
fun DrawScope.halt() = drawRoundRect(Navy, at(.2f, .2f), Size(size.width * .6f, size.height * .6f), CornerRadius(size.width * .14f))
fun DrawScope.again() { drawArc(Navy, -50f, 290f, false, at(.16f, .16f), Size(size.width * .68f, size.height * .68f), style = ink(.13f)); full(Navy, .52f, .02f, .86f, .16f, .60f, .38f) }
fun DrawScope.side(left: Boolean) = drawPath(if (left) way(.68f, .14f, .28f, .5f, .68f, .86f) else way(.32f, .14f, .72f, .5f, .32f, .86f), Navy, style = ink(.17f))
/** Ein Wimpel mit Herz: Hier war schon jemand. */
fun DrawScope.pennant() { drawLine(Color(CREAM), at(.2f, .06f), at(.2f, .96f), size.width * .10f, StrokeCap.Round); full(Red, .26f, .12f, .92f, .34f, .26f, .60f); drawCircle(Amber, size.width * .08f, at(.2f, .06f)); drawCircle(Color.White, size.width * .07f, at(.42f, .35f)) }
