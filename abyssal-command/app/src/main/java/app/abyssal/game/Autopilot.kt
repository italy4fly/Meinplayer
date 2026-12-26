package app.abyssal.game

import kotlin.math.abs
import kotlin.math.min

/**
 * Wegplanung für die sichere Schleichfahrt. Legt ein Raster vor das Boot und rechnet vom Horizont
 * rückwärts den günstigsten Weg um Felsen und Wände. Führt voraus kein Weg weiter, setzt es zurück.
 */
internal object Autopilot {
    /** [throttle] ist negativ beim Zurücksetzen. */
    data class Command(val throttle: Float, val dive: Float)

    private const val COLUMN = 2f
    private const val COLUMNS = 45
    private const val CELL = 1.5f
    private const val HALF = 46
    private const val ROWS = 2 * HALF + 1
    private const val CLIMB_COST = 0.8f
    private const val INF = 1e9f

    fun plan(s: GameState): Command {
        // Spalte 0 liegt am Boot, Zeile HALF auf seiner Tiefe.
        val forward = Array(COLUMNS) { FloatArray(ROWS) }
        val best = Array(COLUMNS) { FloatArray(ROWS) }
        for (c in COLUMNS - 1 downTo 0) {
            val cell = cellCosts(s, s.distance + c * COLUMN)
            if (c == 0) cell[HALF] = min(cell[HALF], 1f)
            for (r in 0 until ROWS) {
                forward[c][r] = when {
                    cell[r] >= INF -> INF
                    c == COLUMNS - 1 -> cell[r]
                    else -> min(INF, cell[r] + best[c + 1][r])
                }
                best[c][r] = forward[c][r]
            }
            // Innerhalb der Spalte auf- und absteigen, aber nie durch Hindernisse.
            for (r in 1 until ROWS) if (cell[r] < INF) best[c][r] = min(best[c][r], best[c][r - 1] + CLIMB_COST)
            for (r in ROWS - 2 downTo 0) if (cell[r] < INF) best[c][r] = min(best[c][r], best[c][r + 1] + CLIMB_COST)
        }
        if (best[0][HALF] >= INF) {
            // Sackgasse: zurück, dabei zur Mitte der Schlucht streben.
            val toCenter = s.sector.canyon.center(s.distance) - s.depth
            return Command(-1f, (toCenter / 6f).coerceIn(-1f, 1f))
        }

        // Dem Weg ein kurzes Stück folgen und dorthin steuern.
        var c = 0
        var r = HALF
        var climbFirst = 0
        while (c < 4) {
            if (forward[c][r] <= best[c][r] + 1e-3f) { c++; continue }
            val up = if (r > 0) best[c][r - 1] else INF
            val down = if (r < ROWS - 1) best[c][r + 1] else INF
            r += if (up < down) -1 else 1
            if (c == 0) climbFirst++
        }
        val dive = ((r - HALF) * CELL / 4f).coerceIn(-1f, 1f)
        return Command(if (climbFirst > 1) 0.1f else 1f, dive)
    }

    private fun cellCosts(s: GameState, x: Float): FloatArray {
        val canyon = s.sector.canyon
        val reach = GameEngine.SUB_RADIUS + 0.4f
        val ceiling = canyon.ceiling(x) + reach
        val floor = canyon.floor(x) - reach
        val center = canyon.center(x)
        val rocks = s.sector.rocks.filter { abs(it.x - x) < it.r + reach + 3f }
        val zones = s.sector.zones.filter { abs(it.x - x) < it.rx }
        return FloatArray(ROWS) { r ->
            val y = s.depth + (r - HALF) * CELL
            if (y < ceiling || y > floor) return@FloatArray INF
            var cost = 1f + abs(y - center) * 0.004f
            for (rock in rocks) {
                val dx = x - rock.x
                val dy = y - rock.y
                val square = dx * dx + dy * dy
                val hard = rock.r + reach
                if (square < hard * hard) return@FloatArray INF
                val soft = hard + 3f
                if (square < soft * soft) cost += 3f
            }
            if (zones.any { it.depthInside(x, y) > 0f }) cost += 4f
            cost
        }
    }
}
