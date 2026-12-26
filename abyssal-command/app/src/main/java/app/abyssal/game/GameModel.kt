package app.abyssal.game

import kotlinx.serialization.Serializable
import kotlin.math.PI
import kotlin.math.sin

/*
 * Weltkoordinaten in Metern: x = zurückgelegte Distanz, y = Tiefe (nach unten wachsend).
 * Alle Klassen sind unveränderlich; [GameEngine] erzeugt pro Schritt einen neuen Zustand.
 */

@Serializable
enum class Phase { BRIEFING, RUNNING, PAUSED, SECTOR_CLEARED, FAILED }

@Serializable
enum class FailReason { HULL, BATTERY }

/** Wer das Boot führt. Auf dem Aussendisplay übernimmt [AUTOPILOT] oder [HOLD]. */
@Serializable
enum class Helm { MANUAL, AUTOPILOT, HOLD }

enum class EnergySystem { DRIVE, SONAR, HULL }

@Serializable
data class EnergyAllocation(val drive: Int = 4, val sonar: Int = 3, val hull: Int = 3) {
    val used get() = drive + sonar + hull
    val free get() = BUDGET - used

    operator fun get(system: EnergySystem) = when (system) {
        EnergySystem.DRIVE -> drive
        EnergySystem.SONAR -> sonar
        EnergySystem.HULL -> hull
    }

    /** Setzt ein System auf [value]; begrenzt durch Systemmaximum und freies Budget. */
    fun with(system: EnergySystem, value: Int): EnergyAllocation {
        val v = value.coerceIn(0, minOf(MAX_PER_SYSTEM, this[system] + free))
        return when (system) {
            EnergySystem.DRIVE -> copy(drive = v)
            EnergySystem.SONAR -> copy(sonar = v)
            EnergySystem.HULL -> copy(hull = v)
        }
    }

    companion object {
        const val BUDGET = 10
        const val MAX_PER_SYSTEM = 6
    }
}

enum class UpgradeType { BATTERY, DRIVE, HULL }

@Serializable
data class Upgrades(val battery: Int = 0, val drive: Int = 0, val hull: Int = 0) {
    operator fun get(type: UpgradeType) = when (type) {
        UpgradeType.BATTERY -> battery
        UpgradeType.DRIVE -> drive
        UpgradeType.HULL -> hull
    }

    fun raised(type: UpgradeType) = when (type) {
        UpgradeType.BATTERY -> copy(battery = battery + 1)
        UpgradeType.DRIVE -> copy(drive = drive + 1)
        UpgradeType.HULL -> copy(hull = hull + 1)
    }

    /** Preis der nächsten Stufe in Forschungsdaten, null bei Vollausbau. */
    fun cost(type: UpgradeType): Int? = this[type].let { if (it >= MAX_LEVEL) null else 40 + it * 35 }

    companion object {
        const val MAX_LEVEL = 5
    }
}

@Serializable
data class Rock(
    val id: Int, val x: Float, val y: Float, val r: Float, val seed: Int,
    val revealedUntil: Double = -1.0, val charted: Boolean = false,
)

@Serializable
data class PressureZone(
    val id: Int, val x: Float, val y: Float, val rx: Float, val ry: Float,
    val revealedUntil: Double = -1.0, val charted: Boolean = false,
) {
    /** 0 am Rand, 1 im Zentrum, negativ ausserhalb. */
    fun depthInside(px: Float, py: Float): Float {
        val dx = (px - x) / rx
        val dy = (py - y) / ry
        return 1f - (dx * dx + dy * dy)
    }
}

@Serializable
enum class AnomalyKind(val label: String) {
    CRYSTAL("Kristallfeld"), BIOLUMINESCENCE("Leuchtkolonie"), SIGNAL("Fremdsignal")
}

@Serializable
data class Anomaly(
    val id: Int, val x: Float, val y: Float, val kind: AnomalyKind,
    val total: Float, val left: Float,
    val revealedUntil: Double = -1.0, val charted: Boolean = false,
) {
    val depleted get() = left <= 0f
}

/** Verlauf der Schlucht. Beginn und Ende liegen immer auf der Mittellinie, damit Sektoren nahtlos anschliessen. */
@Serializable
data class Canyon(val startDepth: Float, val endDepth: Float, val halfHeight: Float, val phase: Float) {
    fun center(x: Float): Float {
        val t = (x / GameEngine.STAGE_LENGTH).coerceIn(0f, 1f)
        val envelope = sin(t * PI.toFloat())
        return startDepth + (endDepth - startDepth) * t +
            envelope * (13f * sin(x * 0.013f + phase) - 13f * sin(phase) + 6f * sin(x * 0.031f + phase * 2f))
    }

    fun ceiling(x: Float) = center(x) - halfHeight - roughness(x, 0f)
    fun floor(x: Float) = center(x) + halfHeight + roughness(x, 40f)

    private fun roughness(x: Float, offset: Float) =
        2.6f * sin(x * 0.11f + phase + offset) + 1.4f * sin(x * 0.27f + phase * 3f + offset)

    /** Vertikale Strömung in m/s. Am Start und an der Station ruhig. */
    fun current(x: Float, strength: Float): Float {
        val t = (x / GameEngine.STAGE_LENGTH).coerceIn(0f, 1f)
        return strength * sin(t * PI.toFloat()) * sin(x * 0.021f + phase * 1.7f)
    }
}

@Serializable
data class Sector(
    val number: Int,
    val canyon: Canyon,
    val currentStrength: Float,
    val damageFactor: Float,
    val rocks: List<Rock>,
    val zones: List<PressureZone>,
    val anomalies: List<Anomaly>,
)

@Serializable
data class SonarWave(val x: Float, val y: Float, val radius: Float, val maxRadius: Float)

@Serializable
enum class LogLevel { INFO, GOOD, WARN, ALARM }

@Serializable
data class LogEntry(val id: Int, val time: Int, val text: String, val level: LogLevel)

@Serializable
data class SectorStats(
    val seconds: Double = 0.0,
    val data: Float = 0f,
    val pings: Int = 0,
    val collisions: Int = 0,
    val damage: Float = 0f,
)

@Serializable
data class GameState(
    val phase: Phase = Phase.BRIEFING,
    val failReason: FailReason? = null,
    val sector: Sector,
    /** Simulationszeit in Sekunden; steht in der Pause still. */
    val time: Double = 0.0,

    val distance: Float = 0f,
    val depth: Float,
    val vx: Float = 0f,
    val vy: Float = 0f,
    val throttle: Float = 0f,
    val dive: Float = 0f,

    val hull: Float = 100f,
    val battery: Float = 100f,
    val data: Float = 0f,
    val totalData: Float = 0f,

    val energy: EnergyAllocation = EnergyAllocation(),
    val upgrades: Upgrades = Upgrades(),
    val helm: Helm = Helm.MANUAL,
    val economy: Boolean = false,

    val waves: List<SonarWave> = emptyList(),
    val pingCooldown: Float = 0f,
    val scanTarget: Int? = null,

    /** Aktueller Geräuschpegel 0..1. Zu viel Lärm lockt den Leviathan an ([threat] 0..1). */
    val noise: Float = 0f,
    val threat: Float = 0f,
    /** Sekunden seit dem letzten Leviathan-Angriff, für die Darstellung. */
    val sinceStrike: Float = 99f,

    val invulnerable: Float = 0f,
    val shake: Float = 0f,

    /** Ob die Hülle gerade unter dem Druck einer Zone leidet. */
    val underPressure: Boolean = false,

    /** Letzter Befehl der Wegplanung und Zeitpunkt der nächsten Planung. */
    val autoThrottle: Float = 0f,
    val autoDive: Float = 0f,
    val nextPlan: Double = 0.0,

    val droneTime: Float? = null,
    val droneCooldown: Float = 0f,
    val repairCooldown: Float = 0f,

    val stats: SectorStats = SectorStats(),
    val log: List<LogEntry> = emptyList(),
    val nextLogId: Int = 0,
) {
    /** Unter Automatik bleibt die Reserve unangetastet, sonst bliebe das Boot liegen. */
    private val reserve get() = if (helm == Helm.MANUAL) 0f else GameEngine.AUTOPILOT_RESERVE

    val canPing get() = phase == Phase.RUNNING && pingCooldown <= 0f && battery > GameEngine.PING_COST
    val canDrone get() = phase == Phase.RUNNING && droneTime == null && droneCooldown <= 0f && battery > GameEngine.DRONE_COST + reserve
    val canRepair get() = phase == Phase.RUNNING && repairCooldown <= 0f && hull < 100f && battery > GameEngine.REPAIR_COST + reserve

    fun isRevealed(until: Double) = until > time

    /** Nächste aufgedeckte Anomalie in Scan-Reichweite. */
    fun scanCandidate(): Anomaly? = sector.anomalies
        .filter { !it.depleted && isRevealed(it.revealedUntil) && distanceTo(it) <= GameEngine.scanRange(this) }
        .minByOrNull(::distanceTo)

    fun distanceTo(a: Anomaly): Float {
        val dx = a.x - distance
        val dy = a.y - depth
        return kotlin.math.sqrt(dx * dx + dy * dy)
    }
}

/** Einmalige Ereignisse für Ton und Haptik. */
enum class GameEvent {
    PING, CONTACT, COLLISION, PRESSURE, STRIKE, THREAT, SCAN_START, SCAN_DONE,
    DRONE_OUT, DRONE_BACK, REPAIR, UPGRADE, LOW_BATTERY, LOW_HULL, CLEARED, FAILED,
}

data class Step(val state: GameState, val events: List<GameEvent> = emptyList())
