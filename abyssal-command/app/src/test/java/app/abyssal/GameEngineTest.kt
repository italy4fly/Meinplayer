package app.abyssal

import app.abyssal.game.EnergyAllocation
import app.abyssal.game.EnergySystem
import app.abyssal.game.FailReason
import app.abyssal.game.GameEngine
import app.abyssal.game.GameEvent
import app.abyssal.game.GameState
import app.abyssal.game.Helm
import app.abyssal.game.Phase
import app.abyssal.game.SectorGenerator
import app.abyssal.game.UpgradeType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.hypot

class GameEngineTest {
    private val dt = 1 / 60f

    private fun running(seed: Long = 1) = GameEngine.start(GameEngine.newGame(seed))

    /** Lange Simulationen auf alle Kerne verteilen; jede ist unabhängig und deterministisch. */
    private fun eachInParallel(seeds: Iterable<Long>, numbers: Iterable<Int>, check: (Long, Int) -> Unit) =
        seeds.flatMap { seed -> numbers.map { seed to it } }.parallelStream().forEach { (seed, number) -> check(seed, number) }

    private fun GameState.simulate(seconds: Float, control: (GameState) -> GameState = { it }): Pair<GameState, List<GameEvent>> {
        var s = this
        val events = mutableListOf<GameEvent>()
        repeat((seconds / dt).toInt()) {
            val step = GameEngine.step(control(s), dt)
            s = step.state
            events += step.events
        }
        return s to events
    }

    @Test fun startwerteEntsprechenDerVorgabe() {
        val s = GameEngine.newGame(5)
        assertEquals(500f, s.depth, 0f)
        assertEquals(500f, s.sector.canyon.center(0f), 0.001f)
        assertEquals(100f, s.hull, 0f)
        assertEquals(100f, s.battery, 0f)
        assertEquals(0f, s.data, 0f)
        assertEquals(1000f, GameEngine.STAGE_LENGTH, 0f)
    }

    @Test fun energieBleibtImBudget() {
        var e = EnergyAllocation()
        for (system in EnergySystem.entries) e = e.with(system, 99)
        assertTrue(e.used <= EnergyAllocation.BUDGET)
        assertEquals(0, EnergyAllocation().with(EnergySystem.HULL, -4).hull)
    }

    @Test fun pingDecktAufUndKostetEnergie() {
        val s = running()
        val target = s.sector.anomalies.first()
        val near = s.copy(distance = target.x - 30f, depth = target.y, throttle = 0f, invulnerable = 99f)
        assertTrue(near.sector.anomalies.none { near.isRevealed(it.revealedUntil) })
        assertNull(near.scanCandidate())
        val ping = GameEngine.ping(near)
        assertEquals(listOf(GameEvent.PING), ping.events)
        assertEquals(near.battery - GameEngine.PING_COST, ping.state.battery, 0.001f)
        assertEquals("Zweiter Ping erst nach Abklingzeit", ping.state, GameEngine.ping(ping.state).state)
        val (after, events) = ping.state.simulate(1.5f)
        assertTrue(GameEvent.CONTACT in events)
        assertTrue(after.sector.anomalies.first().let { after.isRevealed(it.revealedUntil) })
        val (later, _) = after.simulate(20f)
        assertFalse(later.isRevealed(later.sector.anomalies.first().revealedUntil))
    }

    @Test fun scanSammeltDatenBisZurErschoepfung() {
        val s = running()
        val target = s.sector.anomalies.first()
        val near = s.copy(distance = target.x - 10f, depth = target.y, throttle = 0f, sector = s.sector.copy(currentStrength = 0f, zones = s.sector.zones.take(1).map { it.copy(x = 5000f) }))
        val revealed = GameEngine.ping(near).state.simulate(1f).first
        val (done, events) = GameEngine.toggleScan(revealed).state.simulate(8f)
        assertTrue(GameEvent.SCAN_DONE in events)
        assertEquals(target.total, done.data, 0.05f)
        assertTrue(done.sector.anomalies.first().depleted)
    }

    @Test fun felsKollisionSchadetUndBlockiert() {
        val s = running()
        val rock = s.sector.rocks.first()
        val (after, events) = s.copy(distance = rock.x - rock.r - 10f, depth = rock.y, throttle = 1f, sector = s.sector.copy(currentStrength = 0f)).simulate(4f)
        assertTrue(GameEvent.COLLISION in events)
        assertTrue(after.hull < 100f)
        assertTrue(hypot(after.distance - rock.x, after.depth - rock.y) >= rock.r + GameEngine.SUB_RADIUS - 0.05f)
    }

    @Test fun leereBatterieUndZerstoerteHuelleBeendenDieMission() {
        val battery = GameEngine.step(running().copy(battery = 0.001f), 0.05f)
        assertEquals(FailReason.BATTERY, battery.state.failReason)
        assertTrue(GameEvent.FAILED in battery.events)
        val hull = GameEngine.step(running().copy(hull = -1f), dt)
        assertEquals(FailReason.HULL, hull.state.failReason)
        assertEquals(0f, hull.state.hull, 0f)
    }

    @Test fun pauseHaeltAllesAn() {
        val paused = GameEngine.setPaused(running(), true)
        assertEquals(paused, GameEngine.step(paused, 1f).state)
        assertEquals(paused, GameEngine.ping(paused).state)
    }

    @Test fun sektorenSchliessenNahtlosAnUndWerdenSchwieriger() {
        val cleared = running().copy(distance = 999.99f, vx = 5f, depth = running().sector.canyon.endDepth, hull = 50f, battery = 10f).let { GameEngine.step(it, 0.05f) }
        assertEquals(Phase.SECTOR_CLEARED, cleared.state.phase)
        val next = GameEngine.nextSector(cleared.state, 9)
        assertEquals(2, next.sector.number)
        assertEquals(cleared.state.sector.canyon.endDepth, next.depth, 0.001f)
        assertEquals(80f, next.hull, 0.5f)
        assertEquals(100f, next.battery, 0f)
        assertTrue(next.sector.rocks.size > cleared.state.sector.rocks.size - 1)
        assertTrue(next.sector.damageFactor > cleared.state.sector.damageFactor)
    }

    @Test fun ausbauWirkt() {
        val rich = running().copy(data = 500f, throttle = 1f)
        val battery = GameEngine.buyUpgrade(rich, UpgradeType.BATTERY).state
        assertTrue(GameEngine.drain(battery) < GameEngine.drain(rich))
        assertEquals(460f, battery.data, 0f)
        val poor = running()
        assertEquals(poor, GameEngine.buyUpgrade(poor, UpgradeType.HULL).state)
        fun noise(s: GameState) = s.copy(sector = s.sector.copy(rocks = emptyList())).simulate(5f).first.noise
        assertTrue(noise(GameEngine.buyUpgrade(rich, UpgradeType.DRIVE).state) < noise(rich))
    }

    @Test fun jederSektorIstPassierbar() {
        for (seed in 1L..60L) for (number in 1..10) {
            val sector = SectorGenerator.create(seed, number, 500f)
            for (rock in sector.rocks) {
                val above = rock.y - rock.r - sector.canyon.ceiling(rock.x)
                val below = sector.canyon.floor(rock.x) - rock.y - rock.r
                assertTrue("Seed $seed Sektor $number: Durchfahrt ${maxOf(above, below)}", maxOf(above, below) > 16f)
            }
            for ((a, b) in sector.rocks.zipWithNext()) assertTrue(hypot(b.x - a.x, b.y - a.y) - a.r - b.r > 8f)
        }
    }

    @Test fun autopilotErreichtDieStationOhneSchaden() {
        eachInParallel(1L..60L, 1..10) { seed, number ->
            val sector = SectorGenerator.create(seed, number, 500f)
            val start = GameEngine.setHelm(running(seed).copy(sector = sector), Helm.AUTOPILOT)
            val (end, _) = start.simulate(600f)
            assertEquals("Seed $seed Sektor $number bei ${end.distance} m, Batterie ${end.battery}", Phase.SECTOR_CLEARED, end.phase)
            assertEquals(100f, end.hull, 0f)
        }
    }

    @Test fun autopilotFindetNachUebernahmeAusJederLageHeraus() {
        eachInParallel(1L..25L, listOf(2, 6, 9)) { seed, number ->
            val sector = SectorGenerator.create(seed, number, 500f)
            val rock = sector.rocks[seed.toInt() % 8 + 3]
            // Hinter dem Felsen eingeklemmt, einmal oberhalb und einmal unterhalb.
            for (side in listOf(-1f, 1f)) {
                val s = running(seed).copy(sector = sector, distance = rock.x - 2f, depth = rock.y + side * (rock.r + 3f))
                val (end, _) = GameEngine.setHelm(s, Helm.AUTOPILOT).simulate(600f)
                assertEquals("Seed $seed Sektor $number Seite $side bei ${end.distance} m", Phase.SECTOR_CLEARED, end.phase)
            }
        }
    }

    @Test fun wegtauchenVonDerWandSchadetNicht() {
        val base = running().let { it.copy(sector = it.sector.copy(rocks = emptyList(), currentStrength = 0f)) }
        for (x in 60..900) {
            val s = base.copy(distance = x.toFloat(), depth = base.sector.canyon.ceiling(x.toFloat()) + GameEngine.SUB_RADIUS + 0.01f, vx = 0f, vy = 5f, throttle = 0f, dive = 1f)
            assertFalse(GameEvent.COLLISION in GameEngine.step(s, 0.05f).events)
        }
    }

    @Test fun drohneWirdAnDerStationEingeholt() {
        val s = running().copy(distance = 999.9f, vx = 6f, droneTime = 5f)
        val end = GameEngine.step(s.copy(depth = s.sector.canyon.endDepth), 0.05f).state
        assertEquals(Phase.SECTOR_CLEARED, end.phase)
        assertNull(end.droneTime)
        assertTrue(end.data >= 8f)
    }

    @Test fun reparaturWarntVorSchwacherBatterieUndSchontDieReserve() {
        val s = running().copy(battery = 30f, hull = 50f)
        assertTrue(GameEvent.LOW_BATTERY in GameEngine.emergencyRepair(s).events)
        assertFalse(GameEngine.setHelm(s.copy(battery = 26f), Helm.AUTOPILOT).canRepair)
    }

    @Test fun uebernahmeInDruckzoneWarnt() {
        val s = running()
        val zone = s.sector.zones[0]
        val inside = GameEngine.setHelm(s.copy(distance = zone.x, depth = zone.y, throttle = 0f, sector = s.sector.copy(rocks = emptyList())), Helm.AUTOPILOT)
        val (_, events) = GameEngine.setThrottle(GameEngine.setHelm(inside, Helm.MANUAL), 0f).simulate(4f)
        assertEquals(1, events.count { it == GameEvent.PRESSURE })
    }

    @Test fun autopilotHaeltBeiReserveAnStattZuScheitern() {
        val start = GameEngine.setHelm(running().copy(battery = 16f), Helm.AUTOPILOT)
        val (end, _) = start.simulate(200f)
        assertEquals(Phase.RUNNING, end.phase)
        assertTrue(end.battery > GameEngine.AUTOPILOT_RESERVE - 1f)
    }

    /** Eine umsichtige Handfahrt mit Pings und Scans muss den ersten Sektor meist schaffen. */
    @Test fun ersterSektorIstVonHandSchaffbar() {
        val results = (1L..20L).map { seed ->
            running(seed).simulate(300f) { s ->
                if (s.phase != Phase.RUNNING) return@simulate s
                var n = s
                if (s.pingCooldown <= 0f && s.sector.anomalies.none { !it.depleted && it.x > s.distance && s.isRevealed(it.revealedUntil) } && (s.time * 60).toInt() % 700 == 5) n = GameEngine.ping(n).state
                if (n.scanTarget == null) n = GameEngine.toggleScan(n).state
                val rock = s.sector.rocks.firstOrNull { it.x + it.r > s.distance - 3f && it.x - s.distance < 45f }
                val center = s.sector.canyon.center(s.distance + 10f)
                val target = if (rock != null && abs(center - rock.y) < rock.r + 10f) {
                    if (rock.y > s.sector.canyon.center(rock.x)) rock.y - rock.r - 12f else rock.y + rock.r + 12f
                } else center
                GameEngine.setThrottle(GameEngine.setDive(n, (target - s.depth) / 6f), 0.85f)
            }.first
        }
        println(results.joinToString("\n") { "${it.phase} ${it.failReason} x=${it.distance.toInt()} hull=${it.hull.toInt()} bat=${it.battery.toInt()} data=${it.totalData.toInt()} t=${it.stats.seconds.toInt()} coll=${it.stats.collisions} pings=${it.stats.pings}" })
        assertTrue(results.count { it.phase == Phase.SECTOR_CLEARED } >= 16)
    }
}
