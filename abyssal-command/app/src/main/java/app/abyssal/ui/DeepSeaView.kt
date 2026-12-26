package app.abyssal.ui

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import app.abyssal.game.Anomaly
import app.abyssal.game.AnomalyKind
import app.abyssal.game.GameEngine
import app.abyssal.game.GameState
import app.abyssal.game.PressureZone
import app.abyssal.game.Rock
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

/**
 * Seitenansicht der Schlucht. [state] und [clock] werden nur in der Zeichenphase gelesen,
 * darum löst ein neues Bild weder Recomposition noch Layout aus.
 */
@Composable
fun DeepSeaView(state: State<GameState>, clock: State<Double>, modifier: Modifier = Modifier) {
    val painter = remember { SeaPainter() }
    Canvas(modifier.clipToBounds()) { with(painter) { paint(state.value, clock.value) } }
}

private class SeaPainter {
    private val path = Path()
    private val rockShapes = HashMap<Int, Path>()
    private val snow = Random(11).let { r -> List(110) { Triple(r.nextFloat(), r.nextFloat(), 0.25f + r.nextFloat() * 0.75f) } }

    // Kamera des aktuellen Bildes
    private var scale = 1f
    private var camX = 0f
    private var camY = 0f
    private var halfH = 0f

    private fun sx(x: Float) = (x - camX) * scale
    private fun sy(y: Float) = (y - camY) * scale + halfH

    fun DrawScope.paint(s: GameState, clock: Double) {
        if (size.minDimension < 1f) return
        val t = (clock % 3600.0).toFloat()
        // Mindestens 110 m Breite und 60 m Höhe sichtbar, egal in welchem Format.
        scale = min(size.width / 110f, size.height / 60f)
        halfH = size.height / 2
        camX = s.distance - size.width / scale * 0.27f
        camY = s.depth * 0.6f + s.sector.canyon.center(s.distance) * 0.4f

        drawWater()
        val shakeX = s.shake * s.shake * 9f * density * sin(t * 71f)
        val shakeY = s.shake * s.shake * 7f * density * sin(t * 57f + 1f)
        translate(shakeX, shakeY) {
            drawRidge(s, 0.35f, 9f, Color(0xFF091920))
            drawRidge(s, 0.6f, 3f, Color(0xFF0A1D25))
            drawLeviathan(s, t)
            drawSnow(s, t)
            drawCurrents(s, t)
            for (z in s.sector.zones) if (visible(z.x, z.rx)) drawZone(z, s, t)
            drawCanyon(s)
            drawStation(s, t)
            for (r in s.sector.rocks) if (visible(r.x, r.r)) drawRock(r, s)
            for (a in s.sector.anomalies) if (visible(a.x, 12f)) drawAnomaly(a, s, t)
            drawScan(s, t)
            drawSub(s, t)
            for (w in s.waves) {
                val fade = 1f - w.radius / w.maxRadius
                val center = Offset(sx(w.x), sy(w.y))
                for (k in 0..2) {
                    val radius = (w.radius - k * 3f) * scale
                    if (radius > 0) drawCircle(Deck.Teal.copy(alpha = fade * (0.75f - k * 0.25f)), radius, center, style = Stroke((3f - k) * density))
                }
            }
        }
        drawDamage(s, t)
    }

    private fun DrawScope.visible(x: Float, r: Float): Boolean {
        val px = sx(x)
        val pr = r * scale + 20f * density
        return px > -pr && px < size.width + pr
    }

    /** Helligkeit durch die Bordscheinwerfer: hell in der Nähe, fast schwarz in der Ferne. */
    private fun lit(s: GameState, x: Float, y: Float): Float {
        val dx = x - s.distance
        val dy = y - s.depth
        val reach = if (dx > 0) 60f else 30f
        return (1f - sqrt(dx * dx + dy * dy) / reach).coerceIn(0f, 1f)
    }

    private fun reveal(s: GameState, until: Double) = ((until - s.time) / 1.5).coerceIn(0.0, 1.0).toFloat()

    private fun DrawScope.drawWater() {
        // Mit zunehmender Tiefe verschwindet das letzte Restlicht.
        val residual = (1f - (camY - 500f) / 900f).coerceIn(0.15f, 1f)
        val top = lerpColor(Deck.Abyss, Color(0xFF0C2A33), residual)
        drawRect(Brush.verticalGradient(listOf(top, Deck.Abyss, Color(0xFF03080A))))
    }

    private fun DrawScope.drawRidge(s: GameState, parallax: Float, amplitude: Float, color: Color) {
        val step = 14f * density
        val canyon = s.sector.canyon
        val base = halfH + (canyon.halfHeight * 0.55f + (canyon.center(s.distance) - camY)) * scale
        path.rewind()
        val bottom = size.height + 20f * density
        path.moveTo(-step, bottom)
        var px = -step
        while (px <= size.width + step) {
            val wx = px / scale + camX * parallax + canyon.phase * 40f
            val y = base - (amplitude * sin(wx * 0.06f) + 6f * sin(wx * 0.021f) + 2f * sin(wx * 0.19f)) * scale
            path.lineTo(px, y)
            px += step
        }
        path.lineTo(px, bottom)
        path.close()
        drawPath(path, color)
    }

    private fun DrawScope.drawCanyon(s: GameState) {
        val step = 7f * density
        val canyon = s.sector.canyon
        val rock = Color(0xFF0E2129)
        val rim = Color(0xFF2B5560)
        for (isFloor in listOf(false, true)) {
            fun edge(px: Float): Float {
                val wx = px / scale + camX
                return sy(if (isFloor) canyon.floor(wx) else canyon.ceiling(wx))
            }
            val outside = if (isFloor) size.height + 30f * density else -30f * density
            path.rewind()
            path.moveTo(-step, outside)
            var px = -step
            while (px <= size.width + step) { path.lineTo(px, edge(px)); px += step }
            path.lineTo(px, outside)
            path.close()
            drawPath(path, rock)
            drawPath(path, rim, style = Stroke(1.5f * density))
        }
    }

    private fun DrawScope.drawSnow(s: GameState, t: Float) {
        for ((u, v, near) in snow) {
            val x = wrap(u * size.width - camX * scale * near * 0.8f - t * 3f * density, size.width)
            val y = wrap(v * size.height - camY * scale * near * 0.8f + t * 5f * near * density, size.height)
            drawCircle(Color(0xFF9CC7CC), near * 1.3f * density, Offset(x, y), alpha = 0.10f + near * 0.20f)
        }
    }

    /** Strömungslinien: Neigung und Tempo zeigen, wohin das Wasser das Boot drückt. */
    private fun DrawScope.drawCurrents(s: GameState, t: Float) {
        val spacing = 13f
        val first = floor(camX / spacing).toInt()
        val count = (size.width / scale / spacing).toInt() + 2
        for (i in first..first + count) {
            val wx = i * spacing
            if (wx < 0f || wx > GameEngine.STAGE_LENGTH) continue
            val force = s.sector.canyon.current(wx, s.sector.currentStrength)
            if (abs(force) < 0.35f) continue
            for (k in 0..3) {
                val travel = wrap(k * 0.25f + i * 0.37f + t * force * 0.055f, 1f)
                val wy = s.sector.canyon.center(wx) + (travel * 2f - 1f) * s.sector.canyon.halfHeight
                val alpha = min(1f, abs(force) / 3f) * 0.38f * sin(travel * PI.toFloat())
                val start = Offset(sx(wx), sy(wy))
                drawLine(Deck.Teal, start, start + Offset(-1.5f * scale, force * 2.2f * scale), 1.5f * density, StrokeCap.Round, alpha = alpha)
            }
        }
    }

    private fun DrawScope.drawZone(z: PressureZone, s: GameState, t: Float) {
        val near = lit(s, z.x, z.y)
        val alpha = max(0.10f + near * 0.35f, reveal(s, z.revealedUntil) * 0.7f)
        val center = Offset(sx(z.x), sy(z.y))
        val full = Size(z.rx * 2 * scale, z.ry * 2 * scale)
        val radius = z.rx * scale
        withTransform({ scale(1f, z.ry / z.rx, center) }) {
            drawCircle(Brush.radialGradient(listOf(Deck.Amber.copy(alpha = alpha * 0.4f), Color.Transparent), center, radius), radius, center)
        }
        for (k in 0..2) {
            // Ringe laufen nach innen, als würde das Wasser zusammengepresst.
            val f = 1f - wrap(t * 0.22f + k / 3f, 1f)
            val ring = Size(full.width * f, full.height * f)
            drawOval(Deck.Amber, center - Offset(ring.width / 2, ring.height / 2), ring, alpha = alpha * (1f - f * 0.5f), style = Stroke(1.5f * density))
        }
    }

    private fun rockShape(rock: Rock): Path = rockShapes.getOrPut(rock.seed) {
        val rnd = Random(rock.seed)
        val points = 11
        Path().apply {
            for (i in 0 until points) {
                val a = 2 * PI.toFloat() * i / points
                val r = 0.86f + rnd.nextFloat() * 0.24f
                if (i == 0) moveTo(cos(a) * r, sin(a) * r) else lineTo(cos(a) * r, sin(a) * r)
            }
            close()
            // Bruchkanten im Inneren
            repeat(3) {
                val a = rnd.nextFloat() * 6.28f
                moveTo(cos(a) * 0.85f, sin(a) * 0.85f)
                lineTo(cos(a + 0.5f) * 0.4f, sin(a + 0.5f) * 0.4f)
                lineTo(cos(a + 1.5f) * 0.25f, sin(a + 1.5f) * 0.25f)
            }
        }
    }

    private fun DrawScope.drawRock(rock: Rock, s: GameState) {
        val light = lit(s, rock.x, rock.y)
        val echo = reveal(s, rock.revealedUntil)
        val r = rock.r * scale
        withTransform({
            translate(sx(rock.x), sy(rock.y))
            scale(r, r, Offset.Zero)
        }) {
            val shape = rockShape(rock)
            drawPath(shape, lerpColor(Color(0xFF0B191F), Color(0xFF2A444D), light))
            drawPath(shape, lerpColor(Color(0xFF16303A), Color(0xFF7FA3AB), light), style = Stroke(1.4f * density / r))
            if (echo > 0f) drawPath(shape, Deck.Teal, alpha = echo * 0.85f, style = Stroke(2f * density / r))
        }
    }

    private fun DrawScope.drawAnomaly(a: Anomaly, s: GameState, t: Float) {
        val alpha = reveal(s, a.revealedUntil)
        if (alpha <= 0f) return
        val c = Offset(sx(a.x), sy(a.y))
        val color = when (a.kind) {
            AnomalyKind.CRYSTAL -> Color(0xFF7DD3FC)
            AnomalyKind.BIOLUMINESCENCE -> Deck.Teal
            AnomalyKind.SIGNAL -> Color(0xFFF0ABFC)
        }
        val pulse = 1f + 0.12f * sin(t * 3f + a.id)
        val strength = alpha * (if (a.depleted) 0.25f else 1f)
        val glow = 9f * scale * pulse
        drawCircle(Brush.radialGradient(listOf(color.copy(alpha = 0.55f * strength), Color.Transparent), c, glow), glow, c)
        when (a.kind) {
            AnomalyKind.CRYSTAL -> for (k in -1..1) {
                val h = (if (k == 0) 4.2f else 2.8f) * scale
                val w = 1.0f * scale
                rotate(k * 32f, c) {
                    path.rewind()
                    path.moveTo(c.x, c.y - h); path.lineTo(c.x + w, c.y - h * 0.25f); path.lineTo(c.x, c.y + h * 0.4f); path.lineTo(c.x - w, c.y - h * 0.25f)
                    path.close()
                    drawPath(path, color, alpha = strength * 0.75f)
                }
            }
            AnomalyKind.BIOLUMINESCENCE -> for (k in 0..8) {
                val ang = k * 0.7f + t * (0.4f + (k % 3) * 0.2f)
                val d = (1.2f + (k % 4)) * scale
                drawCircle(color, (0.35f + (k % 3) * 0.2f) * scale, c + Offset(cos(ang) * d, sin(ang) * d * 0.7f), alpha = strength)
            }
            AnomalyKind.SIGNAL -> {
                rotate(45f + t * 20f, c) { drawRect(color, c - Offset(1.4f * scale, 1.4f * scale), Size(2.8f * scale, 2.8f * scale), alpha = strength, style = Stroke(2f * density)) }
                drawCircle(color, 0.7f * scale, c, alpha = strength)
            }
        }
        if (!a.depleted) {
            // Restlicher Datenvorrat als Ring
            val r = 6.5f * scale
            drawArc(color, -90f, 360f * a.left / a.total, false, c - Offset(r, r), Size(r * 2, r * 2), alpha = strength * 0.8f, style = Stroke(2f * density))
        }
    }

    private fun DrawScope.drawScan(s: GameState, t: Float) {
        val a = s.sector.anomalies.firstOrNull { it.id == s.scanTarget } ?: return
        val from = Offset(sx(s.distance + 4.5f), sy(s.depth + 0.8f))
        val to = Offset(sx(a.x), sy(a.y))
        val d = to - from
        val length = d.getDistance().coerceAtLeast(1f)
        val normal = Offset(-d.y, d.x) / length * (5f * scale)
        path.rewind()
        path.moveTo(from.x, from.y); path.lineTo(to.x + normal.x, to.y + normal.y); path.lineTo(to.x - normal.x, to.y - normal.y)
        path.close()
        drawPath(path, Brush.linearGradient(listOf(Deck.Teal.copy(alpha = 0.5f), Deck.Teal.copy(alpha = 0.12f)), from, to))
        val sweep = sin(t * 7f)
        drawLine(Color.White, from, to + normal * sweep, 1.5f * density, alpha = 0.6f)
    }

    private fun DrawScope.drawStation(s: GameState, t: Float) {
        val x = GameEngine.STAGE_LENGTH + 9f
        if (!visible(x, 25f)) return
        val c = Offset(sx(x), sy(s.sector.canyon.center(GameEngine.STAGE_LENGTH)))
        val u = scale
        drawCircle(Brush.radialGradient(listOf(Deck.Amber.copy(alpha = 0.30f), Color.Transparent), c, 26f * u), 26f * u, c)
        val metal = Color(0xFF29434C)
        drawLine(metal, c + Offset(-6f * u, 0f), c + Offset(-9f * u, 40f * u), 1.4f * u)
        drawLine(metal, c + Offset(6f * u, 0f), c + Offset(9f * u, 40f * u), 1.4f * u)
        drawRoundRect(metal, c - Offset(11f * u, 5f * u), Size(22f * u, 10f * u), androidx.compose.ui.geometry.CornerRadius(5f * u))
        drawArc(Color(0xFF365965), 180f, 180f, true, c - Offset(6f * u, 11f * u), Size(12f * u, 12f * u))
        for (k in -2..2) drawCircle(Deck.Amber, 1.1f * u, c + Offset(k * 3.8f * u, 0f), alpha = 0.7f + 0.3f * sin(t * 2f + k))
        drawCircle(Deck.Red, 0.7f * u, c - Offset(0f, 12f * u), alpha = if (t % 1.4f < 0.7f) 1f else 0.2f)
    }

    /** Schatten im Hintergrund: Je lauter das Boot, desto näher kommt er. */
    private fun DrawScope.drawLeviathan(s: GameState, t: Float) {
        val striking = s.sinceStrike < 1.6f
        val presence = if (striking) 1f else ((s.threat - 0.35f) / 0.65f).coerceIn(0f, 1f)
        if (presence <= 0f) return
        val length = 46f * scale
        val head = if (striking) {
            Offset(sx(s.distance) + (s.sinceStrike - 0.3f) * 60f * scale, sy(s.depth + 5f))
        } else {
            Offset(sx(s.distance - 42f + presence * 30f), sy(s.depth + 17f + 3f * sin(t * 0.6f)))
        }
        val body = Color(0xFF040C10)
        path.rewind()
        val n = 28
        for (side in intArrayOf(-1, 1)) for (step in 0..n) {
            val i = if (side == -1) step else n - step
            val f = i / n.toFloat()
            // Runde Schnauze, breiter Nacken, spitz auslaufender Schwanz
            val width = 5.2f * scale * sqrt(min(1f, f * 7f)) * (1f - f) * (1f + 0.15f * side)
            val p = head + Offset(-f * length, sin(t * 2.2f - f * 5f) * f * 6f * scale + side * width)
            if (side == -1 && step == 0) path.moveTo(p.x, p.y) else path.lineTo(p.x, p.y)
        }
        path.close()
        drawPath(path, body, alpha = 0.5f + 0.5f * presence)
        drawPath(path, Color(0xFF2F6470), alpha = presence * 0.8f, style = Stroke(1.2f * density))
        drawCircle(Deck.Red, 0.6f * scale, head + Offset(-3.4f * scale, -1.4f * scale), alpha = 0.4f + 0.6f * presence)
    }

    private fun DrawScope.drawSub(s: GameState, t: Float) {
        val c = Offset(sx(s.distance), sy(s.depth))
        val u = scale
        val pitch = Math.toDegrees(atan2(s.vy * 0.5f, max(4f, s.vx)).toDouble()).toFloat().coerceIn(-18f, 18f)
        rotate(pitch, c) {
            // Scheinwerferkegel
            val lamp = c + Offset(4.6f * u, 0.6f * u)
            path.rewind()
            path.moveTo(lamp.x, lamp.y); path.lineTo(lamp.x + 48f * u, lamp.y - 13f * u); path.lineTo(lamp.x + 48f * u, lamp.y + 17f * u)
            path.close()
            drawPath(path, Brush.radialGradient(listOf(Color(0x5CFFE9B8), Color(0x1AFFE9B8), Color.Transparent), lamp, 48f * u))

            // Blasen am Propeller
            val speed = (s.vx / 8f).coerceIn(0f, 1f)
            for (k in 0..6) {
                val f = wrap(t * (0.5f + speed) + k / 7f, 1f)
                drawCircle(
                    Color(0xFFA5D8DD), (0.2f + 0.35f * f) * u,
                    c + Offset((-6f - 13f * f * (0.3f + speed)) * u, (sin(k * 2.4f) * 1.6f - f * 3f) * u),
                    alpha = (1f - f) * 0.5f * speed,
                )
            }
            val hull = Color(0xFF3E626D)
            val dark = Color(0xFF1B333B)
            // Propeller, Ruder, Turm, Rumpf
            val blade = 2.2f * u * abs(cos(t * (4f + 22f * speed)))
            drawLine(Color(0xFF87A9B0), c + Offset(-5.9f * u, -blade), c + Offset(-5.9f * u, blade), 0.45f * u, StrokeCap.Round)
            path.rewind()
            path.moveTo(c.x - 3.6f * u, c.y); path.lineTo(c.x - 6f * u, c.y - 2.4f * u); path.lineTo(c.x - 4.9f * u, c.y)
            path.lineTo(c.x - 6f * u, c.y + 2.4f * u)
            path.close()
            drawPath(path, dark)
            path.rewind()
            path.moveTo(c.x - 1.7f * u, c.y - 1.4f * u); path.lineTo(c.x - 1.1f * u, c.y - 3.6f * u)
            path.lineTo(c.x + 0.9f * u, c.y - 3.6f * u); path.lineTo(c.x + 1.7f * u, c.y - 1.4f * u)
            path.close()
            drawPath(path, hull)
            drawLine(hull, c + Offset(-0.2f * u, -3.6f * u), c + Offset(-0.2f * u, -4.9f * u), 0.35f * u)
            drawRoundRect(
                Brush.verticalGradient(listOf(Color(0xFF6E97A2), hull, dark), c.y - 2.1f * u, c.y + 2.1f * u),
                c - Offset(5.2f * u, 2.1f * u), Size(10.4f * u, 4.2f * u), androidx.compose.ui.geometry.CornerRadius(2.1f * u),
            )
            drawLine(Deck.Amber, c + Offset(-3.6f * u, 1f * u), c + Offset(3.4f * u, 1f * u), 0.3f * u, alpha = 0.9f)
            for (k in 0..2) drawCircle(Color(0xFFFFE3A3), 0.6f * u, c + Offset((-1.8f + k * 2.1f) * u, -0.3f * u))
            drawCircle(Color(0xFFFFF3D1), 0.55f * u, lamp)
        }
        if (s.invulnerable > 0f && s.sinceStrike > 1.5f) {
            drawCircle(Deck.Teal, 7.5f * u, c, alpha = 0.18f + 0.12f * sin(t * 14f), style = Stroke(1.5f * density))
        }
    }

    private fun DrawScope.drawDamage(s: GameState, t: Float) {
        val low = if (s.hull < 30f) 0.16f + 0.08f * sin(t * 4f) else 0f
        val alpha = max(low, s.shake * 0.45f)
        if (alpha <= 0.01f) return
        val r = size.maxDimension * 0.72f
        drawRect(Brush.radialGradient(0.55f to Color.Transparent, 1f to Deck.Red.copy(alpha = alpha.coerceAtMost(0.5f)), center = center, radius = r))
    }

    private fun wrap(v: Float, range: Float): Float = ((v % range) + range) % range

    private fun lerpColor(a: Color, b: Color, f: Float) = androidx.compose.ui.graphics.lerp(a, b, f)
}
