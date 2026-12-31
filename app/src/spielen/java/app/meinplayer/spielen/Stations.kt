package app.meinplayer.spielen

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import okhttp3.HttpUrl.Companion.toHttpUrl

/**
 * Ein Sender im Kinderradio.
 * @param name so nennt sich der Sender selbst
 * @param url der öffentliche Stream, er wird unverändert abgespielt
 * @param sky Himmel oben und unten auf seinem Bild, [land] die Hügel davor
 * @param sign sein Zeichen, selbst gezeichnet und nie ein Logo: Daran erkennt ihn, wer noch nicht liest
 * @param hosts nur von diesen Rechnern darf er kommen; leitet ein Sender anderswohin weiter, kommt der Name hier dazu. Mit Punkt am Anfang gilt er für alle Rechner dieses Anbieters. Der Test „Radio“ auf GitHub folgt ihnen wirklich
 */
class Station(val id: String, val name: String, val url: String, val sky: Pair<Color, Color>, val land: Color, val sign: DrawScope.() -> Unit, hosts: Set<String> = emptySet()) { val hosts = hosts + url.toHttpUrl().host }

internal fun at(host: String, hosts: Set<String>) = hosts.any { host == it || it.startsWith(".") && host.endsWith(it) }

/** Alle Sender. Hier wird geändert, sonst nirgends. */
internal var STATIONS = listOf(
    Station("miniflux", "Mini Flux", "https://channels.fluxfm.de/mini-flux/externalembedflxhp/stream.mp3", Color(0xFF2F6F73) to Color(0xFF7CC0A2), Color(0xFF2B5A4C), DrawScope::bird, hosts = setOf(".radiosphere.io")),
    Station("wolkenradio", "Wolkenradio", "http://de.wolkenradio.net/stream128", Color(0xFF3F6FB5) to Color(0xFF9CC8EC), Color(0xFF41679C), DrawScope::cloud, hosts = setOf("wolkenradio.spcast.eu")),
    Station("pilatus", "Radio Pilatus", "https://chmedia.streamabc.net/79-pilatus-mp3-192-4664468", Color(0xFFD9694F) to Color(0xFFF7C27A), Color(0xFF3E6B57), DrawScope::mountain, hosts = setOf(".streamabc.net")),
)

private val Navy = Color(0xFF1B2A47)
private fun DrawScope.p(x: Float, y: Float) = Offset(size.width * x, size.height * y)
private fun DrawScope.stroke(w: Float) = Stroke(size.width * w, cap = StrokeCap.Round, join = StrokeJoin.Round)

/** Ein singender Vogel auf seinem Zweig. */
private fun DrawScope.bird() {
    drawLine(Color(0xFF6B4A2E), p(.06f, .85f), p(.94f, .80f), size.width * .055f, StrokeCap.Round); drawOval(Color(0xFF8FD39A), p(.80f, .67f), Size(size.width * .17f, size.height * .10f))
    val tail = Path().apply { moveTo(size.width * .30f, size.height * .58f); lineTo(size.width * .04f, size.height * .52f); lineTo(size.width * .09f, size.height * .70f); lineTo(size.width * .34f, size.height * .72f); close() }
    drawPath(tail, Color(0xFFD9892B)); drawPath(tail, Color(0xFFD9892B), style = stroke(.04f))
    for (x in listOf(.45f, .55f)) drawLine(Color(0xFFB5622A), p(x, .74f), p(x, .84f), size.width * .035f, StrokeCap.Round)
    drawCircle(Color(0xFFFFCF5C), size.width * .27f, p(.50f, .52f)); drawCircle(Color(0xFFFFCF5C), size.width * .19f, p(.61f, .32f)); drawCircle(Color(0xFFFFEDC2), size.width * .16f, p(.58f, .60f))
    val wing = Path().apply { moveTo(size.width * .28f, size.height * .46f); quadraticTo(size.width * .52f, size.height * .42f, size.width * .50f, size.height * .62f); quadraticTo(size.width * .34f, size.height * .70f, size.width * .28f, size.height * .46f); close() }
    drawPath(wing, Color(0xFFEDA03A))
    // Der offene Schnabel sagt: Hier wird gesungen.
    for ((a, b) in listOf(.20f to .29f, .40f to .33f)) drawPath(Path().apply { moveTo(size.width * .76f, size.height * .26f); lineTo(size.width * .96f, size.height * a); lineTo(size.width * .77f, size.height * (b + .05f)); close() }, Color(0xFFE8604C))
    drawCircle(Navy, size.width * .034f, p(.64f, .28f)); drawCircle(Color.White, size.width * .012f, p(.65f, .268f))
    for ((i, x) in listOf(.50f, .57f, .64f).withIndex()) drawLine(Color(0xFFEDA03A), p(.57f, .15f), p(x - .03f, .06f + .02f * (i % 2)), size.width * .035f, StrokeCap.Round)
}

/** Eine freundliche Wolke vor der Sonne. */
private fun DrawScope.cloud() {
    drawCircle(Color(0x44FFE08A), size.width * .27f, p(.70f, .32f)); drawCircle(Color(0xFFFFD35C), size.width * .19f, p(.70f, .32f))
    for (pass in 0..1) {
        val c = if (pass == 0) Color(0xFFB9D3EC) else Color.White; val d = if (pass == 0) .035f else 0f
        drawCircle(c, size.width * .17f, p(.26f, .62f + d)); drawCircle(c, size.width * .235f, p(.48f, .50f + d)); drawCircle(c, size.width * .17f, p(.73f, .61f + d))
        drawRoundRect(c, p(.12f, .56f + d), Size(size.width * .76f, size.height * .23f), CornerRadius(size.width * .115f))
    }
    for (x in listOf(.40f, .58f)) drawCircle(Navy, size.width * .032f, p(x, .55f))
    for (x in listOf(.32f, .66f)) drawCircle(Color(0x66F193B4), size.width * .04f, p(x, .63f))
    drawArc(Navy, 20f, 140f, false, p(.43f, .54f), Size(size.width * .12f, size.height * .12f), style = stroke(.026f))
}

/** Ein freundlicher Berg mit Schnee auf dem Gipfel. */
private fun DrawScope.mountain() {
    drawCircle(Color(0x44FFF0B8), size.width * .22f, p(.78f, .26f)); drawCircle(Color(0xFFFFE08A), size.width * .14f, p(.78f, .26f))
    fun peak(vararg at: Pair<Float, Float>) = Path().apply { at.forEachIndexed { i, (x, y) -> if (i == 0) moveTo(size.width * x, size.height * y) else lineTo(size.width * x, size.height * y) }; close() }
    val back = peak(.46f to .84f, .74f to .44f, .95f to .84f); drawPath(back, Color(0xFF5E7291)); drawPath(back, Color(0xFF5E7291), style = stroke(.05f))
    val front = peak(.07f to .84f, .42f to .17f, .78f to .84f); drawPath(front, Color(0xFF7F95B5)); drawPath(front, Color(0xFF7F95B5), style = stroke(.06f))
    val snow = peak(.42f to .17f, .285f to .43f, .355f to .39f, .42f to .46f, .49f to .39f, .56f to .43f); drawPath(snow, Color.White); drawPath(snow, Color.White, style = stroke(.045f))
    for (x in listOf(.34f, .50f)) drawCircle(Navy, size.width * .032f, p(x, .58f))
    for (x in listOf(.27f, .57f)) drawCircle(Color(0x88F193B4), size.width * .04f, p(x, .66f))
    drawArc(Navy, 20f, 140f, false, p(.36f, .57f), Size(size.width * .12f, size.height * .12f), style = stroke(.026f))
}

/** Himmel und Hügel eines Senders. Am Abend gehört derselbe Ort der Nacht. */
internal fun DrawScope.meadow(s: Station, night: Boolean) {
    val (top, low) = if (night) Color(0xFF10182F) to Color(0xFF27355F) else s.sky
    drawRect(Brush.verticalGradient(listOf(top, low)))
    if (night) for ((x, y, r) in listOf(Triple(.08f, .2f, 2f), Triple(.2f, .1f, 1.4f), Triple(.45f, .16f, 1.8f), Triple(.62f, .08f, 1.3f), Triple(.8f, .22f, 2f), Triple(.93f, .12f, 1.4f))) drawCircle(Color(0xFFFFF3DC), r * density, p(x, y))
    val land = if (night) Color(0xFF1C2647) else s.land
    fun hill(from: Float, peak: Float, to: Float, c: Color) = drawPath(Path().apply { moveTo(0f, size.height * from); quadraticTo(size.width * .35f, size.height * peak, size.width, size.height * to); lineTo(size.width, size.height); lineTo(0f, size.height); close() }, c)
    hill(.60f, .42f, .86f, land.copy(alpha = .5f)); hill(.88f, .92f, .62f, land)
}
