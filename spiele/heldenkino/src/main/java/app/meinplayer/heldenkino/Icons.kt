package app.meinplayer.heldenkino

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import app.meinplayer.spiel.AMBER
import app.meinplayer.spiel.CREAM
import app.meinplayer.spiel.NAVY
import app.meinplayer.spiel.PALETTE
import app.meinplayer.spiel.at
import app.meinplayer.spiel.ink
import app.meinplayer.spiel.way

private val Navy = Color(NAVY)
private val Amber = Color(AMBER)
private val Red = Color(PALETTE[0])
private fun DrawScope.full(c: Color, vararg xy: Float) { val p = way(*xy, close = true); drawPath(p, c); drawPath(p, c, style = ink(.07f)) }

/** Das kleine Kino: Von überall führt dieser Knopf zurück ins Foyer. */
fun DrawScope.cinema() { full(Red, .08f, .42f, .5f, .1f, .92f, .42f); drawRect(Color(0xFFF3D9B0), at(.16f, .42f), Size(size.width * .68f, size.height * .48f)); drawRoundRect(Navy, at(.36f, .56f), Size(size.width * .28f, size.height * .36f), CornerRadius(size.width * .1f)); for (x in floatArrayOf(.25f, .75f)) drawCircle(Amber, size.width * .055f, at(x, .56f)); drawCircle(Color.White, size.width * .07f, at(.5f, .28f)) }
fun DrawScope.die() = rotate(-10f) { drawRoundRect(Color(PALETTE[5]), at(.1f, .1f), Size(size.width * .8f, size.height * .8f), CornerRadius(size.width * .2f)); for ((x, y) in listOf(.3f to .3f, .7f to .3f, .5f to .5f, .3f to .7f, .7f to .7f)) drawCircle(Color.White, size.width * .08f, at(x, y)) }
fun DrawScope.check() = drawPath(way(.14f, .54f, .4f, .8f, .88f, .24f), Navy, style = ink(.16f))
fun DrawScope.more() { drawPath(way(.3f, .14f, .72f, .5f, .3f, .86f), Navy, style = ink(.17f)) }
fun DrawScope.plus() { drawLine(Navy, at(.5f, .16f), at(.5f, .84f), size.width * .15f, StrokeCap.Round); drawLine(Navy, at(.16f, .5f), at(.84f, .5f), size.width * .15f, StrokeCap.Round) }
fun DrawScope.trade() { drawLine(Color(PALETTE[4]), at(.1f, .32f), at(.74f, .32f), size.width * .12f, StrokeCap.Round); full(Color(PALETTE[4]), .68f, .14f, .92f, .32f, .68f, .5f); drawLine(Red, at(.9f, .7f), at(.26f, .7f), size.width * .12f, StrokeCap.Round); full(Red, .32f, .52f, .08f, .7f, .32f, .88f) }
fun DrawScope.scissors() { val s = Stroke(size.width * .09f); drawLine(Color(0xFF8D96AC), at(.32f, .64f), at(.82f, .1f), size.width * .11f, StrokeCap.Round); drawLine(Color(0xFF6E7890), at(.68f, .64f), at(.18f, .1f), size.width * .11f, StrokeCap.Round); drawCircle(Red, size.width * .15f, at(.26f, .76f), style = s); drawCircle(Red, size.width * .15f, at(.74f, .76f), style = s) }
fun DrawScope.pen() = rotate(40f) { drawRect(Amber, at(.36f, .16f), Size(size.width * .28f, size.height * .54f)); drawRoundRect(Color(PALETTE[6]), at(.36f, .02f), Size(size.width * .28f, size.height * .18f), CornerRadius(size.width * .06f)); drawPath(way(.36f, .7f, .64f, .7f, .5f, .98f, close = true), Color(0xFFF5D6B0)); drawPath(way(.445f, .87f, .555f, .87f, .5f, .98f, close = true), Navy) }
/** Die Filmklappe: Hier entsteht ein Film. */
fun DrawScope.clapper() { rotate(-14f, at(.1f, .4f)) { drawRoundRect(Navy, at(.06f, .16f), Size(size.width * .88f, size.height * .17f), CornerRadius(size.width * .04f)); for (i in 0..3) drawPath(way(.14f + i * .21f, .16f, .24f + i * .21f, .16f, .18f + i * .21f, .33f, .08f + i * .21f, .33f, close = true), Color(CREAM)) }; drawRoundRect(Navy, at(.06f, .4f), Size(size.width * .88f, size.height * .54f), CornerRadius(size.width * .08f)); full(Amber, .42f, .54f, .66f, .67f, .42f, .8f) }
/** Ein Koffer: Wer weggelegt wird, geht nur in die Ferien. */
fun DrawScope.suitcase() { drawRoundRect(Color(0xFF7A5232), at(.34f, .14f), Size(size.width * .32f, size.height * .24f), CornerRadius(size.width * .08f), style = Stroke(size.width * .08f)); drawRoundRect(Color(0xFFC08A54), at(.06f, .3f), Size(size.width * .88f, size.height * .58f), CornerRadius(size.width * .12f)); for (x in floatArrayOf(.22f, .7f)) drawRect(Color(0xFF7A5232), at(x, .3f), Size(size.width * .08f, size.height * .58f)); drawCircle(Amber, size.width * .07f, at(.5f, .56f)) }
fun DrawScope.crate() { drawRoundRect(Color(0xFFC08A54), at(.08f, .42f), Size(size.width * .84f, size.height * .5f), CornerRadius(size.width * .06f)); drawRoundRect(Color(0xFF9A6540), at(.04f, .36f), Size(size.width * .92f, size.height * .15f), CornerRadius(size.width * .05f)); drawLine(Navy, at(.5f, .02f), at(.5f, .24f), size.width * .1f, StrokeCap.Round); full(Navy, .36f, .16f, .64f, .16f, .5f, .32f); drawRoundRect(Color(CREAM), at(.36f, .62f), Size(size.width * .28f, size.height * .12f), CornerRadius(size.width * .05f)) }
/** Aufgeschlagenes Buch: zurück zum Comic. */
fun DrawScope.comic() { for (k in 0..1) { drawRoundRect(Color(PALETTE[4]), at(.04f + k * .46f, .14f), Size(size.width * .46f, size.height * .74f), CornerRadius(size.width * .06f)); drawRoundRect(Color.White, at(.09f + k * .43f, .2f), Size(size.width * .37f, size.height * .27f), CornerRadius(size.width * .03f)); drawRoundRect(Color.White, at(.09f + k * .43f, .53f), Size(size.width * .37f, size.height * .27f), CornerRadius(size.width * .03f)) }; drawCircle(Amber, size.width * .07f, at(.28f, .33f)); drawCircle(Red, size.width * .07f, at(.7f, .66f)) }
/** Ein leeres Blatt: noch einmal von vorne malen. */
fun DrawScope.sheet() { full(Color.White, .22f, .1f, .64f, .1f, .8f, .28f, .8f, .9f, .22f, .9f); drawPath(way(.22f, .1f, .64f, .1f, .8f, .28f, .8f, .9f, .22f, .9f, close = true), Navy, style = ink(.07f)); drawPath(way(.62f, .1f, .62f, .3f, .8f, .3f), Navy, style = ink(.06f)) }
