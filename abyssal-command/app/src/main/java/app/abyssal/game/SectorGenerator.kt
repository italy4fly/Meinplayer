package app.abyssal.game

import kotlin.random.Random

/** Erzeugt einen Sektor deterministisch aus Startwert und Nummer. */
object SectorGenerator {
    fun create(seed: Long, number: Int, startDepth: Float): Sector {
        val rnd = Random(seed * 31 + number)
        val difficulty = number - 1
        val canyon = Canyon(
            startDepth = startDepth,
            endDepth = startDepth + 60f + rnd.nextFloat() * 25f,
            halfHeight = (46f - difficulty * 2f).coerceAtLeast(36f),
            phase = rnd.nextFloat() * 6.28f,
        )
        fun yAt(x: Float, margin: Float) =
            canyon.center(x) + (rnd.nextFloat() * 2f - 1f) * (canyon.halfHeight - margin)

        // Einzelne Felsen mit Mindestabstand: Neben jedem Felsen bleibt immer eine Durchfahrt.
        val spacing = (62f - difficulty * 5f).coerceAtLeast(40f)
        val rocks = buildList {
            var x = 90f + rnd.nextFloat() * 20f
            while (x < GameEngine.STAGE_LENGTH - 70f) {
                val r = 5f + rnd.nextFloat() * (4f + difficulty * 0.8f).coerceAtMost(7f)
                add(Rock(size, x, yAt(x, r * 0.5f), r, rnd.nextInt()))
                x += spacing * (0.8f + rnd.nextFloat() * 0.4f)
            }
        }

        val zoneCount = (3 + difficulty).coerceAtMost(8)
        val zones = List(zoneCount) { i ->
            val x = 170f + (i + 0.2f + rnd.nextFloat() * 0.6f) * 740f / zoneCount
            PressureZone(i, x, yAt(x, 12f), 16f + rnd.nextFloat() * 10f, 11f + rnd.nextFloat() * 6f)
        }

        val anomalyCount = 9
        val anomalies = List(anomalyCount) { i ->
            // Bis zu zwanzig Versuche, damit keine Anomalie in einem Felsen steckt.
            val (x, y) = generateSequence {
                val x = 65f + (i + 0.1f + rnd.nextFloat() * 0.8f) * 870f / anomalyCount
                x to yAt(x, 8f)
            }.take(20).let { tries ->
                tries.firstOrNull { (x, y) ->
                    rocks.none { val dx = it.x - x; val dy = it.y - y; dx * dx + dy * dy < (it.r + 5f) * (it.r + 5f) }
                } ?: tries.first()
            }
            val amount = 14f + rnd.nextInt(12) + difficulty * 2f
            Anomaly(i, x, y, AnomalyKind.entries[rnd.nextInt(3)], amount, amount)
        }

        return Sector(
            number = number,
            canyon = canyon,
            currentStrength = (1.6f + difficulty * 0.35f).coerceAtMost(3.4f),
            damageFactor = (1f + difficulty * 0.12f).coerceAtMost(1.9f),
            rocks = rocks,
            zones = zones,
            anomalies = anomalies,
        )
    }
}
