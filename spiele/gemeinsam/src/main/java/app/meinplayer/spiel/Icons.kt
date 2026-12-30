package app.meinplayer.spiel

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.rotate

// Zeichen für alles, was in mehr als einem Spiel vorkommt: würfeln, bestätigen, neu, ändern, weglegen.

private val Navy = Color(NAVY)
private val Amber = Color(AMBER)
/** Eine Fläche mit weichen Ecken. */
fun DrawScope.full(c: Color, vararg xy: Float) { val p = way(*xy, close = true); drawPath(p, c); drawPath(p, c, style = ink(.07f)) }

fun DrawScope.die() = rotate(-10f) { drawRoundRect(Color(PALETTE[5]), at(.1f, .1f), Size(size.width * .8f, size.height * .8f), CornerRadius(size.width * .2f)); for ((x, y) in listOf(.3f to .3f, .7f to .3f, .5f to .5f, .3f to .7f, .7f to .7f)) drawCircle(Color.White, size.width * .08f, at(x, y)) }
fun DrawScope.check() = drawPath(way(.14f, .54f, .4f, .8f, .88f, .24f), Navy, style = ink(.16f))
fun DrawScope.more() { drawPath(way(.3f, .14f, .72f, .5f, .3f, .86f), Navy, style = ink(.17f)) }
fun DrawScope.plus() { drawLine(Navy, at(.5f, .16f), at(.5f, .84f), size.width * .15f, StrokeCap.Round); drawLine(Navy, at(.16f, .5f), at(.84f, .5f), size.width * .15f, StrokeCap.Round) }
fun DrawScope.pen() = rotate(40f) { drawRect(Amber, at(.36f, .16f), Size(size.width * .28f, size.height * .54f)); drawRoundRect(Color(PALETTE[6]), at(.36f, .02f), Size(size.width * .28f, size.height * .18f), CornerRadius(size.width * .06f)); drawPath(way(.36f, .7f, .64f, .7f, .5f, .98f, close = true), Color(0xFFF5D6B0)); drawPath(way(.445f, .87f, .555f, .87f, .5f, .98f, close = true), Navy) }
fun DrawScope.crate() { drawRoundRect(Color(0xFFC08A54), at(.08f, .42f), Size(size.width * .84f, size.height * .5f), CornerRadius(size.width * .06f)); drawRoundRect(Color(0xFF9A6540), at(.04f, .36f), Size(size.width * .92f, size.height * .15f), CornerRadius(size.width * .05f)); drawLine(Navy, at(.5f, .02f), at(.5f, .24f), size.width * .1f, StrokeCap.Round); full(Navy, .36f, .16f, .64f, .16f, .5f, .32f); drawRoundRect(Color(CREAM), at(.36f, .62f), Size(size.width * .28f, size.height * .12f), CornerRadius(size.width * .05f)) }
