package app.meinplayer.wuerfelwelt

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import app.meinplayer.spiel.AMBER
import app.meinplayer.spiel.NAVY
import app.meinplayer.spiel.PALETTE
import app.meinplayer.spiel.at
import app.meinplayer.spiel.full
import app.meinplayer.spiel.ink
import app.meinplayer.spiel.shade
import app.meinplayer.spiel.way

private val Navy = Color(NAVY)
private val Amber = Color(AMBER)
private val Red = Color(PALETTE[0])

/** Eine runde Sandschaufel, wie am Strand. */
fun DrawScope.shovel() = rotate(38f) {
    val s = size.width; drawLine(Navy, at(.5f, .16f), at(.5f, .56f), s * .17f, StrokeCap.Round); drawLine(Color(0xFFF1B25C), at(.5f, .16f), at(.5f, .56f), s * .09f, StrokeCap.Round)
    drawArc(Navy, 0f, 360f, false, at(.36f, -.05f), Size(s * .28f, s * .24f), style = Stroke(s * .13f)); drawArc(Red, 0f, 360f, false, at(.36f, -.05f), Size(s * .28f, s * .24f), style = Stroke(s * .06f))
    drawRoundRect(Navy, at(.27f, .48f), Size(s * .46f, s * .54f), CornerRadius(s * .23f)); drawRoundRect(Red, at(.31f, .52f), Size(s * .38f, s * .46f), CornerRadius(s * .19f)); drawRoundRect(Color(0x66FFFFFF), at(.38f, .59f), Size(s * .09f, s * .26f), CornerRadius(s * .05f))
}
/** Die Zurück-Taste, wie sie auf der Fernbedienung ist, und daneben, wohin sie führt. */
fun DrawScope.backKey() {
    val s = size.width; drawCircle(Color(0x44142A4A), s * .48f, at(.5f, .54f)); drawCircle(Navy, s * .48f); drawCircle(Color(0xFFFFF3DC), s * .41f, style = Stroke(s * .035f))
    drawPath(Path().apply { moveTo(s * .30f, s * .42f); lineTo(s * .58f, s * .42f); cubicTo(s * .78f, s * .42f, s * .78f, s * .69f, s * .58f, s * .69f); lineTo(s * .42f, s * .69f) }, Color.White, style = ink(.085f)); drawPath(way(.40f, .28f, .26f, .42f, .40f, .56f), Color.White, style = ink(.085f))
}
/** Die Schublade: drei Knöpfe, der offene ist gross. */
fun DrawScope.drawer(d: Drawer) {
    val s = size.width; val cols = listOf(Color(tint(Block.LEAF)), Color(tint(Block.BRICK)), Color(tint(Block.BLUE)))
    drawRoundRect(Color(0xFFC08A54), at(.04f, .30f), Size(s * .92f, s * .60f), CornerRadius(s * .13f)); drawRoundRect(Color(0xFFE2B377), at(.11f, .37f), Size(s * .78f, s * .40f), CornerRadius(s * .09f)); drawRoundRect(Navy, at(.36f, .80f), Size(s * .28f, s * .07f), CornerRadius(s * .04f))
    for (i in 0..2) { val on = i == d.ordinal; val c = at(.26f + i * .24f, if (on) .38f else .57f); drawCircle(Color(shade(0xFFE2B377.toInt(), .22f)), s * if (on) .17f else .085f, c + Offset(0f, s * .03f)); drawCircle(cols[i], s * if (on) .16f else .08f, c); if (on) drawCircle(Color(0x77FFFFFF), s * .05f, c - Offset(s * .05f, s * .06f)) }
}
/** Die Insel dreht sich: ein kleiner Hügel mit einem Bogenpfeil darum. */
fun DrawScope.spin() {
    val s = size.width; drawOval(Color(tint(Block.SAND)), at(.24f, .52f), Size(s * .52f, s * .24f)); drawArc(Color(MOSS), 180f, 180f, true, at(.31f, .34f), Size(s * .38f, s * .52f)); drawLine(Color(tint(Block.TRUNK)), at(.5f, .34f), at(.5f, .20f), s * .07f, StrokeCap.Round); drawCircle(Color(tint(Block.LEAF)), s * .11f, at(.5f, .14f))
    drawArc(Navy, 20f, 200f, false, at(.05f, .36f), Size(s * .90f, s * .52f), style = ink(.10f)); full(Navy, .82f, .34f, 1f, .60f, .72f, .62f)
}
/** Nah und fern: eine Lupe über der kleinen Insel oder einem grossen Blatt. */
fun DrawScope.lens(near: Boolean) {
    val s = size.width; drawLine(Navy, at(.64f, .64f), at(.90f, .90f), s * .16f, StrokeCap.Round); drawCircle(Color(0xFFBFE9F5), s * .33f, at(.40f, .40f))
    if (near) { drawOval(Color(tint(Block.SAND)), at(.24f, .38f), Size(s * .32f, s * .14f)); drawArc(Color(MOSS), 180f, 180f, true, at(.29f, .28f), Size(s * .22f, s * .28f)) } else { drawLine(Navy, at(.26f, .40f), at(.54f, .40f), s * .09f, StrokeCap.Round); drawLine(Navy, at(.40f, .26f), at(.40f, .54f), s * .09f, StrokeCap.Round) }
    drawCircle(Navy, s * .33f, at(.40f, .40f), style = Stroke(s * .10f))
}
/** Eine Baurolle mit einem kleinen Haus darauf. */
fun DrawScope.roll() {
    val s = size.width; drawRect(Color(0xFF5B9BE0), at(.16f, .16f), Size(s * .68f, s * .66f)); for (y in listOf(.12f, .80f)) { drawRoundRect(Navy, at(.06f, y - .06f), Size(s * .88f, s * .16f), CornerRadius(s * .08f)); drawRoundRect(Color(0xFF86B9F0), at(.12f, y - .02f), Size(s * .76f, s * .08f), CornerRadius(s * .04f)) }
    drawPath(way(.30f, .48f, .50f, .28f, .70f, .48f), Color.White, style = ink(.07f)); drawPath(way(.35f, .48f, .35f, .69f, .65f, .69f, .65f, .48f), Color.White, style = ink(.07f)); drawLine(Color.White, at(.50f, .69f), at(.50f, .58f), s * .08f, StrokeCap.Round)
}
/** Die Werkstatt: ein Häuschen, darin brennt der Ofen. */
fun DrawScope.shed() {
    val s = size.width; drawRoundRect(Color(tint(Block.PLANK)), at(.14f, .40f), Size(s * .72f, s * .54f), CornerRadius(s * .08f)); drawRect(Navy, at(.68f, .08f), Size(s * .12f, s * .24f)); full(Red, .10f, .44f, .5f, .12f, .90f, .44f)
    drawRoundRect(Navy, at(.32f, .54f), Size(s * .36f, s * .40f), CornerRadius(s * .16f)); flame(.5f, .78f, 1f)
}
/** Eine runde Flamme. */
fun DrawScope.flame(x: Float, y: Float, k: Float) { val s = size.width; for ((r, c) in listOf(.135f to 0xFFF28A3C, .085f to 0xFFFFD35A)) { drawCircle(Color(c), s * r * k, at(x, y)); drawPath(way(x - r * .82f * k, y - r * .55f * k, x, y - r * 2.1f * k, x + r * .82f * k, y - r * .55f * k, close = true), Color(c)) } }
/** Eine Laterne für die Nacht. */
fun DrawScope.lantern() {
    val s = size.width; drawCircle(Color(0x55FFC94A), s * .48f, at(.5f, .56f)); drawArc(Navy, 180f, 180f, false, at(.34f, .02f), Size(s * .32f, s * .32f), style = ink(.07f)); drawRoundRect(Navy, at(.24f, .20f), Size(s * .52f, s * .72f), CornerRadius(s * .14f)); drawRoundRect(Color(0xFFFFE9A8), at(.31f, .31f), Size(s * .38f, s * .48f), CornerRadius(s * .10f)); flame(.5f, .62f, .95f)
}
/** Meine Inseln: drei kleine im Meer. */
fun DrawScope.isles() {
    val s = size.width; drawRoundRect(Color(tint(Block.SEA)), at(.02f, .10f), Size(s * .96f, s * .80f), CornerRadius(s * .20f))
    for ((x, y, k) in listOf(Triple(.30f, .40f, 1f), Triple(.72f, .36f, .75f), Triple(.58f, .72f, 1.15f))) { drawOval(Color(tint(Block.SAND)), at(x - .17f * k, y - .03f * k), Size(s * .34f * k, s * .17f * k)); drawArc(Color(tint(Block.LEAF)), 180f, 180f, true, at(x - .12f * k, y - .13f * k), Size(s * .24f * k, s * .34f * k)) }
}
fun DrawScope.side(left: Boolean) = drawPath(if (left) way(.68f, .14f, .28f, .5f, .68f, .86f) else way(.32f, .14f, .72f, .5f, .32f, .86f), Navy, style = ink(.17f))
/** Ein Farbtropfen. */
fun DrawScope.drop(b: Block) {
    val s = size.width; val col = tint(b); for ((k, c) in listOf(1f to Color(shade(col, .35f)), .88f to Color(col))) { drawCircle(c, s * .30f * k, at(.5f, .62f)); drawPath(way(.5f - .285f * k, .62f - .10f * k, .5f, .62f - .56f * k, .5f + .285f * k, .62f - .10f * k, close = true), c) }; drawCircle(Color(0x88FFFFFF), s * .07f, at(.40f, .56f))
}
/** Die gleiche Insel, aber frisch: ein Pluszeichen in einem Kreis. */
fun DrawScope.fresh() { drawCircle(Amber); val s = size.width; drawLine(Navy, at(.5f, .27f), at(.5f, .73f), s * .13f, StrokeCap.Round); drawLine(Navy, at(.27f, .5f), at(.73f, .5f), s * .13f, StrokeCap.Round) }
