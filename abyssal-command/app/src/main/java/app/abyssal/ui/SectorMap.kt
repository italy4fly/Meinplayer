package app.abyssal.ui

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import app.abyssal.game.GameEngine
import app.abyssal.game.GameState

/** Strategische Karte des ganzen Sektors. Zeigt nur, was Sonar oder Drohne bereits erfasst haben. */
@Composable
fun SectorMap(state: State<GameState>, modifier: Modifier = Modifier) {
    val path = remember { Path() }
    Canvas(modifier.clipToBounds().semantics { contentDescription = "Sektorkarte" }) {
        val s = state.value
        val canyon = s.sector.canyon
        val pad = 8f * density
        val mapW = size.width - pad * 2
        // Schlucht samt Gefälle und Schwüngen passt immer hinein.
        val top = canyon.startDepth - canyon.halfHeight - 45f
        val bottom = canyon.endDepth + canyon.halfHeight + 45f
        fun px(x: Float) = pad + x / GameEngine.STAGE_LENGTH * mapW
        fun py(y: Float) = (y - top) / (bottom - top) * size.height

        path.rewind()
        val n = 80
        for (i in 0..n) {
            val x = GameEngine.STAGE_LENGTH * i / n
            if (i == 0) path.moveTo(px(x), py(canyon.ceiling(x))) else path.lineTo(px(x), py(canyon.ceiling(x)))
        }
        for (i in n downTo 0) {
            val x = GameEngine.STAGE_LENGTH * i / n
            path.lineTo(px(x), py(canyon.floor(x)))
        }
        path.close()
        drawPath(path, Color(0xFF0E2A33))
        drawPath(path, Color(0xFF2F5A66), style = Stroke(1.2f * density))

        for (i in 1..3) {
            val x = px(i * 250f)
            drawLine(Deck.Line, Offset(x, 0f), Offset(x, size.height), density, pathEffect = PathEffect.dashPathEffect(floatArrayOf(4f * density, 4f * density)))
        }
        for (z in s.sector.zones) if (z.charted) {
            val w = z.rx * 2 / GameEngine.STAGE_LENGTH * mapW
            val h = z.ry * 2 / (bottom - top) * size.height
            drawOval(Deck.Amber, Offset(px(z.x) - w / 2, py(z.y) - h / 2), Size(w, h), alpha = 0.45f)
        }
        for (r in s.sector.rocks) if (r.charted) drawCircle(Color(0xFF7FA3AB), (1.2f + r.r * 0.25f) * density, Offset(px(r.x), py(r.y)))
        for (a in s.sector.anomalies) if (a.charted) {
            val c = Offset(px(a.x), py(a.y))
            if (a.depleted) drawCircle(Deck.Teal, 3.5f * density, c, alpha = 0.6f, style = Stroke(1.2f * density))
            else drawCircle(Deck.Teal, 4f * density, c)
        }
        val goal = Offset(px(GameEngine.STAGE_LENGTH), py(canyon.endDepth))
        drawRect(Deck.Amber, goal - Offset(4f * density, 4f * density), Size(8f * density, 8f * density))

        val sub = Offset(px(s.distance), py(s.depth))
        path.rewind()
        path.moveTo(sub.x + 7f * density, sub.y)
        path.lineTo(sub.x - 5f * density, sub.y - 5f * density)
        path.lineTo(sub.x - 5f * density, sub.y + 5f * density)
        path.close()
        drawPath(path, Color.White)
    }
}
