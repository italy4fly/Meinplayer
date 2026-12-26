package app.abyssal.game

import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/** Reine Spiellogik ohne Android-Abhängigkeiten: alter Zustand + Eingabe → neuer Zustand + Ereignisse. */
object GameEngine {
    const val STAGE_LENGTH = 1000f
    const val START_DEPTH = 500f
    const val SUB_RADIUS = 3f

    const val PING_COST = 3f
    const val PING_COOLDOWN = 2.5f
    const val DRONE_COST = 6f
    const val DRONE_COOLDOWN = 25f
    const val DRONE_FLIGHT = 10f
    const val REPAIR_COST = 12f
    const val REPAIR_AMOUNT = 15f
    const val REPAIR_COOLDOWN = 30f
    /** Unter diesem Ladestand hält der Autopilot an, statt das Boot zu verlieren. */
    const val AUTOPILOT_RESERVE = 15f

    private const val WAVE_SPEED = 55f
    private const val MAX_STEP = 1f / 60f
    private const val LOG_SIZE = 40
    private const val PLAN_INTERVAL = 0.2

    // --- Abgeleitete Werte ---

    private fun economyFactor(s: GameState) = if (s.economy) 0.6f else 1f

    fun maxSpeed(s: GameState) = (3f + 1.2f * s.energy.drive) * economyFactor(s)
    fun diveSpeed(s: GameState) = (4f + 0.7f * s.energy.drive) * economyFactor(s)
    fun pingRange(s: GameState) = (55f + 13f * s.energy.sonar) * (if (s.economy) 0.75f else 1f)
    fun scanRange(s: GameState) = 22f + 3f * s.energy.sonar
    private fun scanRate(s: GameState) = 4f + 1.3f * s.energy.sonar
    private fun revealSeconds(s: GameState) = 7f + s.energy.sonar

    private fun damageTaken(s: GameState, raw: Float) =
        raw * s.sector.damageFactor * (1f - 0.08f * s.energy.hull) * (1f - 0.12f * s.upgrades.hull)

    /** Batterieverbrauch in Prozentpunkten pro Sekunde. */
    fun drain(s: GameState): Float {
        val drive = 0.045f * s.energy.drive * s.throttle * (1f - 0.05f * s.upgrades.drive)
        val scan = if (s.scanTarget != null) 0.35f else 0f
        val raw = 0.04f + drive + 0.015f * s.energy.sonar + 0.015f * s.energy.hull + scan
        return raw * (if (s.economy) 0.5f else 1f) / (1f + 0.18f * s.upgrades.battery)
    }

    // --- Spielablauf ---

    fun newGame(seed: Long, helm: Helm = Helm.MANUAL): GameState {
        val sector = SectorGenerator.create(seed, 1, START_DEPTH)
        return GameState(sector = sector, depth = START_DEPTH, helm = helm)
            .log("Abyssal Command bereit. Tiefe 500 m.", LogLevel.INFO)
    }

    fun start(s: GameState): GameState = if (s.phase != Phase.BRIEFING) s else
        s.copy(phase = Phase.RUNNING, throttle = 0.5f)
            .log("Sektor ${s.sector.number}: Kurs auf Station, ${STAGE_LENGTH.toInt()} m.", LogLevel.INFO)

    fun nextSector(s: GameState, seed: Long): GameState {
        if (s.phase != Phase.SECTOR_CLEARED) return s
        val sector = SectorGenerator.create(seed, s.sector.number + 1, s.sector.canyon.endDepth)
        return s.copy(
            phase = Phase.RUNNING,
            sector = sector,
            distance = 0f,
            depth = sector.canyon.startDepth,
            vx = 0f, vy = 0f, dive = 0f, throttle = 0.5f,
            hull = min(100f, s.hull + 30f),
            battery = 100f,
            waves = emptyList(), scanTarget = null, pingCooldown = 0f,
            noise = 0f, threat = 0f, sinceStrike = 99f, shake = 0f,
            droneTime = null, droneCooldown = 0f, repairCooldown = 0f,
            underPressure = false, nextPlan = 0.0,
            invulnerable = 2f,
            stats = SectorStats(),
        ).log("Sektor ${sector.number}: Batterie geladen, Hülle geflickt.", LogLevel.GOOD)
    }

    fun setPaused(s: GameState, paused: Boolean): GameState = when {
        paused && s.phase == Phase.RUNNING -> s.copy(phase = Phase.PAUSED, dive = 0f)
        !paused && s.phase == Phase.PAUSED -> s.copy(phase = Phase.RUNNING)
        else -> s
    }

    /** Wechsel zwischen Hand- und Automatikführung beim Auf- und Zuklappen. */
    fun setHelm(s: GameState, helm: Helm): GameState {
        if (helm == s.helm) return s
        val next = s.copy(
            helm = helm,
            dive = 0f,
            scanTarget = null,
            underPressure = false,
            nextPlan = 0.0,
            // Schonfrist, damit nach dem Aufklappen Zeit zum Orientieren bleibt.
            invulnerable = if (helm == Helm.MANUAL) max(s.invulnerable, 3f) else s.invulnerable,
        )
        if (s.phase != Phase.RUNNING && s.phase != Phase.PAUSED) return next
        return next.log(
            when (helm) {
                Helm.MANUAL -> "Brücke besetzt. Handsteuerung aktiv."
                Helm.AUTOPILOT -> "Autopilot übernimmt. Sichere Schleichfahrt."
                Helm.HOLD -> "Boot hält Position."
            },
            LogLevel.INFO,
        )
    }

    // --- Aktionen ---

    fun setEnergy(s: GameState, system: EnergySystem, value: Int) = s.whileRunning { copy(energy = energy.with(system, value)) }
    fun setThrottle(s: GameState, value: Float) = s.whileRunning { copy(throttle = value.coerceIn(0f, 1f)) }
    fun setDive(s: GameState, value: Float) = s.whileRunning { copy(dive = value.coerceIn(-1f, 1f)) }
    private inline fun GameState.whileRunning(change: GameState.() -> GameState) = if (phase == Phase.RUNNING) change() else this

    fun toggleEconomy(s: GameState): GameState {
        if (s.phase != Phase.RUNNING) return s
        val on = !s.economy
        return s.copy(economy = on).log(
            if (on) "Sparmodus: halber Verbrauch, weniger Fahrt." else "Sparmodus beendet.", LogLevel.INFO,
        )
    }

    fun ping(s: GameState): Step {
        if (!s.canPing) return Step(s)
        return spent(
            s,
            s.copy(
                battery = s.battery - PING_COST,
                pingCooldown = PING_COOLDOWN,
                waves = s.waves + SonarWave(s.distance, s.depth, 0f, pingRange(s)),
                noise = min(1f, s.noise + 0.25f),
                threat = min(1f, s.threat + 0.05f),
                stats = s.stats.copy(pings = s.stats.pings + 1),
            ),
            GameEvent.PING,
        )
    }

    fun toggleScan(s: GameState): Step {
        if (s.phase != Phase.RUNNING) return Step(s)
        if (s.scanTarget != null) return Step(s.copy(scanTarget = null))
        val target = s.scanCandidate() ?: return Step(s)
        return Step(s.copy(scanTarget = target.id), listOf(GameEvent.SCAN_START))
    }

    fun launchDrone(s: GameState): Step {
        if (!s.canDrone) return Step(s)
        return spent(
            s,
            s.copy(battery = s.battery - DRONE_COST, droneTime = DRONE_FLIGHT)
                .log("Drohne ausgesetzt. Rückkehr in ${DRONE_FLIGHT.toInt()} s.", LogLevel.INFO),
            GameEvent.DRONE_OUT,
        )
    }

    fun emergencyRepair(s: GameState): Step {
        if (!s.canRepair) return Step(s)
        return spent(
            s,
            s.copy(
                battery = s.battery - REPAIR_COST,
                hull = min(100f, s.hull + REPAIR_AMOUNT),
                repairCooldown = REPAIR_COOLDOWN,
            ).log("Not-Reparatur: Hülle +${(min(100f, s.hull + REPAIR_AMOUNT) - s.hull).toInt()} %.", LogLevel.GOOD),
            GameEvent.REPAIR,
        )
    }

    /** Schliesst eine Aktion ab, die Batterie gekostet hat. */
    private fun spent(before: GameState, after: GameState, event: GameEvent): Step {
        val events = mutableListOf(event)
        return Step(warnBattery(before, after, events), events)
    }

    private fun warnBattery(before: GameState, after: GameState, events: MutableList<GameEvent>): GameState {
        if (before.battery < 25f || after.battery >= 25f) return after
        events += GameEvent.LOW_BATTERY
        return after.log("Batterie unter 25 %.", LogLevel.WARN)
    }

    fun buyUpgrade(s: GameState, type: UpgradeType): Step {
        val cost = s.upgrades.cost(type) ?: return Step(s)
        if (s.phase == Phase.FAILED || s.data < cost) return Step(s)
        val name = when (type) {
            UpgradeType.BATTERY -> "Stärkere Batterie"
            UpgradeType.DRIVE -> "Leiserer Antrieb"
            UpgradeType.HULL -> "Robustere Hülle"
        }
        return Step(
            s.copy(data = s.data - cost, upgrades = s.upgrades.raised(type))
                .log("$name: Stufe ${s.upgrades[type] + 1} eingebaut.", LogLevel.GOOD),
            listOf(GameEvent.UPGRADE),
        )
    }

    // --- Simulation ---

    /** Rückt die Simulation um [dt] Sekunden vor, intern in gleichmässig kleinen Schritten. */
    fun step(state: GameState, dt: Float): Step {
        var s = state
        val events = mutableListOf<GameEvent>()
        var rest = dt
        while (rest > 1e-5f && s.phase == Phase.RUNNING) {
            val h = min(rest, MAX_STEP)
            s = tick(s, h, events)
            rest -= h
        }
        return Step(s, events)
    }

    private fun tick(before: GameState, dt: Float, events: MutableList<GameEvent>): GameState {
        var s = before.copy(
            time = before.time + dt,
            pingCooldown = max(0f, before.pingCooldown - dt),
            droneCooldown = max(0f, before.droneCooldown - dt),
            repairCooldown = max(0f, before.repairCooldown - dt),
            invulnerable = max(0f, before.invulnerable - dt),
            shake = max(0f, before.shake - dt * 1.6f),
            sinceStrike = before.sinceStrike + dt,
            stats = before.stats.copy(seconds = before.stats.seconds + dt),
        )
        s = move(s, dt, events)
        s = sonar(s, dt, events)
        s = scan(s, dt, events)
        s = hazards(s, dt, events)
        s = drone(s, dt, events)
        s = battery(s, dt, events)

        if (before.hull >= 30f && s.hull < 30f && s.hull > 0f) {
            events += GameEvent.LOW_HULL
            s = s.log("Hüllenbruch droht!", LogLevel.ALARM)
        }
        return when {
            s.hull <= 0f -> fail(s, FailReason.HULL, events)
            s.battery <= 0f -> fail(s, FailReason.BATTERY, events)
            s.distance >= STAGE_LENGTH -> {
                events += GameEvent.CLEARED
                // Eine Drohne im Wasser wird an der Station eingeholt, ihre Daten zählen noch.
                val docked = if (s.droneTime != null) drone(s, DRONE_FLIGHT, events) else s
                docked.copy(phase = Phase.SECTOR_CLEARED, distance = STAGE_LENGTH, dive = 0f, scanTarget = null, waves = emptyList())
                    .log("Station erreicht. Sektor ${s.sector.number} abgeschlossen.", LogLevel.GOOD)
            }
            else -> s
        }
    }

    private fun fail(s: GameState, reason: FailReason, events: MutableList<GameEvent>): GameState {
        events += GameEvent.FAILED
        return s.copy(
            phase = Phase.FAILED, failReason = reason, dive = 0f, scanTarget = null,
            hull = max(0f, s.hull), battery = max(0f, s.battery),
        ).log(if (reason == FailReason.HULL) "Hülle zerstört. Mission abgebrochen." else "Batterie leer. Mission abgebrochen.", LogLevel.ALARM)
    }

    private fun move(state: GameState, dt: Float, events: MutableList<GameEvent>): GameState {
        val s = if (state.helm == Helm.AUTOPILOT && state.time >= state.nextPlan) {
            val command = Autopilot.plan(state)
            state.copy(autoThrottle = command.throttle, autoDive = command.dive, nextPlan = state.time + PLAN_INTERVAL)
        } else state
        val canyon = s.sector.canyon
        val throttle: Float
        val dive: Float
        val speedLimit: Float
        val drift: Float
        when (s.helm) {
            Helm.MANUAL -> {
                throttle = s.throttle; dive = s.dive; speedLimit = maxSpeed(s)
                drift = canyon.current(s.distance, s.sector.currentStrength)
            }
            Helm.AUTOPILOT -> {
                val cruising = s.battery > AUTOPILOT_RESERVE
                throttle = if (cruising) s.autoThrottle else 0f
                dive = if (cruising) s.autoDive else 0f
                speedLimit = 3f * economyFactor(s)
                drift = 0f
            }
            Helm.HOLD -> { throttle = 0f; dive = 0f; speedLimit = 0f; drift = 0f }
        }
        var vx = s.vx + (throttle * speedLimit - s.vx) * (1f - exp(-0.9f * dt))
        var vy = s.vy + (dive * diveSpeed(s) + drift - s.vy) * (1f - exp(-2.2f * dt))
        var x = s.distance + vx * dt
        var y = s.depth + vy * dt
        var impact = 0f

        for (rock in s.sector.rocks) {
            val dx = x - rock.x
            val dy = y - rock.y
            val reach = rock.r + SUB_RADIUS
            if (abs(dx) > reach || abs(dy) > reach) continue
            val d = sqrt(dx * dx + dy * dy)
            if (d >= reach) continue
            // Aus dem Felsen schieben. Bei exakt mittigem Treffer nach oben ausweichen.
            val nx = if (d > 1e-3f) dx / d else 0f
            val ny = if (d > 1e-3f) dy / d else -1f
            x = rock.x + nx * reach
            y = rock.y + ny * reach
            val approach = -(vx * nx + vy * ny)
            if (approach > 0f) {
                impact = max(impact, approach)
                vx += 1.4f * approach * nx
                vy += 1.4f * approach * ny
            }
        }
        val top = canyon.ceiling(x) + SUB_RADIUS
        val bottom = canyon.floor(x) - SUB_RADIUS
        // Die Wände sind geneigt: Entscheidend ist, wie schnell sich Boot und Wand annähern.
        if (y < top) {
            val wall = (canyon.ceiling(x + 1f) - canyon.ceiling(x - 1f)) / 2f * vx
            val closing = max(0f, wall - vy)
            impact = max(impact, closing); y = top; vy = wall + 0.4f * closing
        }
        if (y > bottom) {
            val wall = (canyon.floor(x + 1f) - canyon.floor(x - 1f)) / 2f * vx
            val closing = max(0f, vy - wall)
            impact = max(impact, closing); y = bottom; vy = wall - 0.4f * closing
        }

        val moved = s.copy(distance = max(0f, x), depth = y, vx = vx, vy = vy)
        if (impact < 0.8f || s.invulnerable > 0f || s.helm != Helm.MANUAL) return moved
        events += GameEvent.COLLISION
        val damage = damageTaken(s, 5f + impact * 1.5f)
        return moved.hurt(damage).copy(
            invulnerable = 1.2f,
            shake = min(1f, 0.4f + impact * 0.06f),
            noise = min(1f, s.noise + 0.3f),
            stats = moved.stats.let { it.copy(collisions = it.collisions + 1, damage = it.damage + damage) },
        ).log("Kollision mit Fels!", LogLevel.ALARM)
    }

    /** Schallwellen ausbreiten; was die Front überstreicht, wird für einige Sekunden sichtbar. */
    private fun sonar(s: GameState, dt: Float, events: MutableList<GameEvent>): GameState {
        if (s.waves.isEmpty()) return s
        val until = s.time + revealSeconds(s)
        var sector = s.sector
        var contacts = 0
        for (wave in s.waves) {
            val from = wave.radius
            val to = wave.radius + WAVE_SPEED * dt
            fun hit(x: Float, y: Float): Boolean {
                val dx = x - wave.x
                val dy = y - wave.y
                val d = sqrt(dx * dx + dy * dy)
                return d >= from && d < to
            }
            if (sector.rocks.any { hit(it.x, it.y) }) sector = sector.copy(
                rocks = sector.rocks.map { if (hit(it.x, it.y)) it.copy(revealedUntil = until, charted = true) else it },
            )
            if (sector.zones.any { hit(it.x, it.y) }) sector = sector.copy(
                zones = sector.zones.map { if (hit(it.x, it.y)) it.copy(revealedUntil = until, charted = true) else it },
            )
            if (sector.anomalies.any { !it.depleted && hit(it.x, it.y) }) sector = sector.copy(
                anomalies = sector.anomalies.map {
                    if (!it.depleted && hit(it.x, it.y)) {
                        if (!it.charted) contacts++
                        it.copy(revealedUntil = until, charted = true)
                    } else it
                },
            )
        }
        val next = s.copy(
            sector = sector,
            waves = s.waves.map { it.copy(radius = it.radius + WAVE_SPEED * dt) }.filter { it.radius < it.maxRadius },
        )
        if (contacts == 0) return next
        events += GameEvent.CONTACT
        return next.log(if (contacts == 1) "Sonarkontakt: Anomalie geortet." else "Sonarkontakt: $contacts Anomalien geortet.", LogLevel.GOOD)
    }

    private fun scan(s: GameState, dt: Float, events: MutableList<GameEvent>): GameState {
        val target = s.sector.anomalies.firstOrNull { it.id == s.scanTarget } ?: return s.copy(scanTarget = null)
        // Etwas Spielraum, damit der Strahl am Rand der Reichweite nicht flackert.
        if (s.distanceTo(target) > scanRange(s) * 1.15f) {
            return s.copy(scanTarget = null).log("Scan abgerissen: ausser Reichweite.", LogLevel.WARN)
        }
        val gain = min(target.left, scanRate(s) * dt)
        val left = target.left - gain
        val next = s.copy(
            sector = s.sector.copy(
                anomalies = s.sector.anomalies.map {
                    if (it.id == target.id) it.copy(left = left, revealedUntil = max(it.revealedUntil, s.time + 3.0)) else it
                },
            ),
            stats = s.stats.copy(data = s.stats.data + gain),
            data = s.data + gain,
            totalData = s.totalData + gain,
        )
        if (left > 0f) return next
        events += GameEvent.SCAN_DONE
        return next.copy(scanTarget = null).log("${target.kind.label} erfasst: +${target.total.toInt()} Daten.", LogLevel.GOOD)
    }

    private fun hazards(s: GameState, dt: Float, events: MutableList<GameEvent>): GameState {
        val manual = s.helm == Helm.MANUAL
        val driveNoise = if (manual) s.energy.drive / 6f * s.throttle * 0.85f * (1f - 0.13f * s.upgrades.drive) * economyFactor(s) else 0.05f
        val noise = s.noise + (driveNoise - s.noise) * (1f - exp(-0.8f * dt))
        // Oberhalb des Schwellwerts nähert sich der Leviathan, darunter verliert er die Spur.
        val threatRate = if (noise > NOISE_LIMIT) (noise - NOISE_LIMIT) * 0.16f else -0.035f
        var next = s.copy(noise = noise, threat = (s.threat + threatRate * dt).coerceIn(0f, 1f))
        if (!manual) return next
        // Passive Regeneration durch Energie im Hüllenfeld, nur bis 60 %.
        if (next.hull < 60f) next = next.copy(hull = min(60f, next.hull + 0.03f * s.energy.hull * dt))

        val pressure = s.sector.zones.maxOf { it.depthInside(s.distance, s.depth) }
        val suffering = pressure > 0f && s.invulnerable <= 0f
        if (suffering) {
            val damage = damageTaken(s, (1.5f + 3f * pressure) * dt)
            next = next.hurt(damage).copy(shake = max(next.shake, 0.15f), stats = next.stats.copy(damage = next.stats.damage + damage))
        }
        next = next.copy(underPressure = suffering || (s.underPressure && pressure > 0f))
        if (suffering && !s.underPressure) {
            events += GameEvent.PRESSURE
            next = next.log("Druckzone! Hülle unter Last.", LogLevel.WARN)
        }
        if (s.threat < 0.6f && next.threat >= 0.6f) {
            events += GameEvent.THREAT
            next = next.log("Grosser Kontakt folgt dem Lärm. Fahrt drosseln!", LogLevel.WARN)
        }
        if (next.threat >= 1f && s.invulnerable <= 0f) {
            events += GameEvent.STRIKE
            val damage = damageTaken(s, 14f)
            next = next.hurt(damage).copy(
                threat = 0.2f, sinceStrike = 0f, shake = 1f, invulnerable = 1.5f,
                stats = next.stats.copy(damage = next.stats.damage + damage),
            ).log("Leviathan rammt das Boot!", LogLevel.ALARM)
        }
        return next
    }

    const val NOISE_LIMIT = 0.5f

    private fun drone(s: GameState, dt: Float, events: MutableList<GameEvent>): GameState {
        val flight = s.droneTime ?: return s
        if (flight - dt > 0f) return s.copy(droneTime = flight - dt)
        // Ertrag hängt nur vom Zustand ab, damit die Simulation deterministisch bleibt.
        val gain = 8f + ((s.distance * 7f).toInt() + s.stats.pings * 3) % 8
        val until = s.time + 12.0
        events += GameEvent.DRONE_BACK
        return s.copy(
            droneTime = null,
            droneCooldown = DRONE_COOLDOWN,
            data = s.data + gain,
            totalData = s.totalData + gain,
            stats = s.stats.copy(data = s.stats.data + gain),
            sector = s.sector.copy(
                anomalies = s.sector.anomalies.map {
                    if (!it.depleted && it.x - s.distance in -20f..180f) it.copy(revealedUntil = until, charted = true) else it
                },
            ),
        ).log("Drohne zurück: +${gain.toInt()} Daten, Umgebung kartiert.", LogLevel.GOOD)
    }

    private fun battery(s: GameState, dt: Float, events: MutableList<GameEvent>): GameState {
        val use = when (s.helm) {
            Helm.MANUAL -> drain(s)
            Helm.AUTOPILOT -> if (s.battery > AUTOPILOT_RESERVE) 0.12f * (if (s.economy) 0.5f else 1f) / (1f + 0.18f * s.upgrades.battery) else 0f
            Helm.HOLD -> 0f
        }
        val next = warnBattery(s, s.copy(battery = s.battery - use * dt), events)
        return if (s.helm == Helm.AUTOPILOT && s.battery > AUTOPILOT_RESERVE && next.battery <= AUTOPILOT_RESERVE) {
            next.log("Reserve erreicht. Autopilot hält an.", LogLevel.WARN)
        } else next
    }

    private fun GameState.hurt(amount: Float) = copy(hull = hull - amount)

    private fun GameState.log(text: String, level: LogLevel) = copy(
        log = (listOf(LogEntry(nextLogId, stats.seconds.toInt(), text, level)) + log).take(LOG_SIZE),
        nextLogId = nextLogId + 1,
    )
}
