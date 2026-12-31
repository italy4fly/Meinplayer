package app.meinplayer.spiel

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.flow.StateFlow
import kotlin.math.sin

/** Wie es um das Radio steht: aus, es sucht den Sender, es spielt, oder vom Sender kommt gerade nichts. */
enum class Tune { OFF, SEARCHING, PLAYING, ASLEEP }

/** Ein Radio, das neben dem Spiel laufen darf. Woher es kommt und wer es hören darf, weiss das Spiel nicht. */
interface Radio {
    val tune: StateFlow<Tune>
    /** Der Knopf für den nächsten Sender. null, wenn es nichts zu wechseln gibt. */
    val dial: StateFlow<Dial?>
    fun toggle()
    /** Zum nächsten Sender, nach dem letzten wieder zum ersten. Ist das Radio aus, geht es damit an. */
    fun turn()
    /** Das Spiel spricht oder macht Musik: So lange tritt das Radio zurück. */
    fun beside(talk: Boolean, music: Boolean)
}

/** [sign] ist das Bild des Senders, der gerade dran ist: Daran erkennt ihn, wer noch nicht liest. [next] heisst der, zu dem ein Tipp führt. */
class Dial(val next: String, val sign: DrawScope.() -> Unit)

/**
 * Wo das Radio in einem Spiel steht, in dp: immer unten links. Rahmen und Spiele rechnen mit demselben Platz.
 * Hat es nur eine schmale Spalte („slim“), steht der Senderknopf über dem Radio statt daneben.
 * @param two mit Senderknopf
 */
data class RadioCorner(val tv: Boolean, val two: Boolean) {
    val edge = if (tv) 36f else 12f; val size = if (tv) 80f else 72f
    private fun long(many: Boolean) = if (many) 2 * size + GAP else size
    /** So weit reicht es vom linken und vom unteren Rand. */
    fun wide(slim: Boolean) = edge + long(two && !slim)
    fun high(slim: Boolean) = edge + long(two && slim)
    fun box(h: Float, slim: Boolean) = Rect4(edge, h - high(slim), long(two && !slim), long(two && slim))
    companion object { const val GAP = 10f }
}
/** Der Platz, den ein Spiel dem Radio freihält. null, wo es keines gibt. */
val LocalRadio = staticCompositionLocalOf<RadioCorner?> { null }

/** Wo der Rahmen der Fernbedienung gerade steht. */
internal enum class Focus { GAME, RADIO, DIAL }
internal var focus by mutableStateOf(Focus.GAME)
/** So lange zeigt das Spiel den Rahmen nirgends, sonst wären es zwei. */
val atRadio get() = focus != Focus.GAME

private val Navy = Color(NAVY)
private val Cream = Color(CREAM)

/** Der kleine Knopf auf den ruhigen Seiten jedes Spiels. */
@Composable
internal fun RadioButton(tune: Tune, size: Dp, ringed: Boolean, modifier: Modifier, act: () -> Unit) {
    val on = tune == Tune.PLAYING || tune == Tune.SEARCHING
    Box(modifier.size(size).shadow(5.dp, CircleShape).background(if (ringed) Color.White else Cream, CircleShape).then(if (ringed) Modifier.frame(CircleShape) else Modifier).tap(if (on) "Radio aus" else "Radio an", act), Alignment.Center) {
        Canvas(Modifier.size(size * .74f)) { radioSet(tune) }
    }
}

/** Der Senderknopf daneben: das Bild des Senders, und ein kleiner Pfeil sagt, dass es noch andere gibt. */
@Composable
internal fun DialButton(dial: Dial, size: Dp, ringed: Boolean, act: () -> Unit) = Box(Modifier.size(size).tap(dial.next, act), Alignment.Center) {
    Box(Modifier.size(size).shadow(5.dp, CircleShape).background(if (ringed) Color.White else Cream, CircleShape).then(if (ringed) Modifier.frame(CircleShape) else Modifier))
    Canvas(Modifier.size(size * .8f).clip(CircleShape)) { dial.sign(this) }
    // Der Pfeil liegt über dem Rand und über dem Rahmen der Fernbedienung, sonst sähe man ihn nicht ganz.
    Canvas(Modifier.align(Alignment.BottomEnd).size(size * .34f)) { drawCircle(Navy); drawCircle(Color(AMBER), this.size.width * .42f); drawPath(way(.42f, .3f, .62f, .5f, .42f, .7f), Navy, style = ink(.12f)) }
}

/** Das Radio mit Gesicht, überall dasselbe: Man sieht ihm an, wie es ihm geht. Gezeichnet ins ganze Quadrat. */
fun DrawScope.radioSet(tune: Tune) {
    val red = Color(0xFFE8604C); val deep = Color(0xFFB9434A)
    drawLine(deep, at(.70f, .24f), at(.86f, .06f), size.width * .028f, StrokeCap.Round); drawCircle(Color(PALETTE[1]), size.width * .04f, at(.87f, .055f))
    drawArc(deep, 180f, 180f, false, at(.24f, .10f), Size(size.width * .38f, size.height * .26f), style = ink(.045f))
    for (x in listOf(.24f, .68f)) drawRoundRect(deep, at(x, .86f), Size(size.width * .1f, size.height * .07f), CornerRadius(size.width * .03f))
    drawRoundRect(deep, at(.05f, .22f), Size(size.width * .9f, size.height * .68f), CornerRadius(size.width * .15f))
    drawRoundRect(Brush.verticalGradient(listOf(Color(0xFFF58A6E), red), size.height * .2f, size.height * .8f), at(.05f, .22f), Size(size.width * .9f, size.height * .645f), CornerRadius(size.width * .15f))
    drawRoundRect(Color(0xFFE9D6B4), at(.12f, .295f), Size(size.width * .76f, size.height * .385f), CornerRadius(size.width * .1f)); drawRoundRect(Cream, at(.12f, .285f), Size(size.width * .76f, size.height * .375f), CornerRadius(size.width * .1f))
    // Unten die Regler und dazwischen die Schlitze, aus denen der Ton kommt.
    for (x in listOf(.185f, .815f)) { drawCircle(deep, size.width * .055f, at(x, .775f)); drawCircle(Cream, size.width * .046f, at(x, .765f)); drawLine(Navy, at(x, .765f), at(x + if (tune == Tune.PLAYING) .022f else -.022f, .742f), size.width * .018f, StrokeCap.Round) }
    for (i in 0..5) drawLine(deep, at(.33f + i * .068f, .735f), at(.33f + i * .068f, .805f), size.width * .024f, StrokeCap.Round)
    for (x in listOf(.25f, .75f)) drawCircle(Color(0x66F193B4), size.width * .055f, at(x, .535f))
    val line = ink(.032f)
    for (x in listOf(.355f, .645f)) when (tune) {
        Tune.PLAYING -> drawArc(Navy, 200f, 140f, false, at(x - .055f, .405f), Size(size.width * .11f, size.height * .11f), style = line)
        Tune.ASLEEP -> drawArc(Navy, 20f, 140f, false, at(x - .055f, .375f), Size(size.width * .11f, size.height * .1f), style = line)
        else -> { val up = if (tune == Tune.SEARCHING) .016f else 0f; drawCircle(Navy, size.width * .044f, at(x, .445f)); drawCircle(Color.White, size.width * .016f, at(x + .013f + up, .43f - up)) }
    }
    when (tune) {
        Tune.PLAYING -> { drawArc(Navy, 0f, 180f, true, at(.415f, .48f), Size(size.width * .17f, size.height * .17f), style = Fill); drawArc(red, 0f, 180f, true, at(.455f, .555f), Size(size.width * .09f, size.height * .07f), style = Fill) }
        Tune.OFF -> drawArc(Navy, 25f, 130f, false, at(.44f, .46f), Size(size.width * .12f, size.height * .12f), style = line)
        Tune.SEARCHING -> drawCircle(Navy, size.width * .026f, at(.5f, .565f))
        Tune.ASLEEP -> drawLine(Navy, at(.475f, .565f), at(.525f, .565f), size.width * .028f, StrokeCap.Round)
    }
}

/** Eine Note. */
fun DrawScope.note(x: Float, y: Float, s: Float, color: Color) {
    val c = Offset(x, y)
    drawCircle(color, s * .22f, c); drawLine(color, c + Offset(s * .19f, 0f), c + Offset(s * .19f, -s * .75f), s * .1f, StrokeCap.Round); drawLine(color, c + Offset(s * .19f, -s * .75f), c + Offset(s * .5f, -s * .55f), s * .15f, StrokeCap.Round)
}

/** Was um das Radio herum in Bewegung ist: Noten, solange es spielt, und kleine z, solange es schläft. [turn] läuft von 0 bis 1 und beginnt dort wieder ganz ohne Sprung. */
fun DrawScope.radioAir(tune: Tune, turn: Float) {
    if (tune != Tune.PLAYING && tune != Tune.ASLEEP) return
    for (i in 0..2) {
        val t = (turn + i / 3f) % 1f; val clear = (sin(t * Math.PI).toFloat() * 1.5f).coerceIn(0f, 1f)
        if (tune == Tune.PLAYING) { val left = i == 1; val x = if (left) .06f - .08f * t else .95f + .10f * t + .03f * sin(t * 9f); note(size.width * x, size.height * (.55f - .5f * t), size.width * (.13f + .03f * i), Color(PALETTE[intArrayOf(1, 3, 6)[i]]).copy(alpha = clear)) }
        else { val s = .05f + .05f * t; val x = .84f + .18f * t; val y = .26f - .24f * t; drawPath(way(x, y, x + s, y, x, y + s, x + s, y + s), Color(0xFFDCE6FA).copy(alpha = clear), style = ink(.02f)) }
    }
}
