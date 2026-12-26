package app.abyssal

import android.app.Application
import android.content.Context
import androidx.compose.runtime.Immutable
import androidx.core.content.edit
import androidx.lifecycle.AndroidViewModel
import app.abyssal.fold.LayoutOverride
import app.abyssal.game.EnergyAllocation
import app.abyssal.game.EnergySystem
import app.abyssal.game.FailReason
import app.abyssal.game.GameEngine
import app.abyssal.game.GameState
import app.abyssal.game.Helm
import app.abyssal.game.LogEntry
import app.abyssal.game.Phase
import app.abyssal.game.SectorStats
import app.abyssal.game.Step
import app.abyssal.game.UpgradeType
import app.abyssal.game.Upgrades
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlin.math.ceil
import kotlin.math.roundToInt

data class Settings(
    val muted: Boolean = false,
    val haptics: Boolean = true,
    /** Zugeklappt: true = Autopilot fährt weiter, false = Boot hält Position. */
    val coverAutopilot: Boolean = true,
    /** Nur zum Testen; wird nicht gespeichert. */
    val layoutOverride: LayoutOverride = LayoutOverride.AUTO,
)

/**
 * Gerundete Anzeigewerte. Ändert sich nur, wenn sich eine Anzeige wirklich ändert: So zeichnet
 * die Tiefsee-Ansicht mit 120 Hz, während die Instrumente nur bei Bedarf neu aufgebaut werden.
 */
@Immutable
data class HudState(
    val phase: Phase,
    val failReason: FailReason?,
    val sector: Int,
    val depth: Int,
    val distance: Int,
    val speedTenths: Int,
    val hull: Int,
    val battery: Int,
    val data: Int,
    val totalData: Int,
    val noisePercent: Int,
    val noiseCritical: Boolean,
    val threatPercent: Int,
    val throttlePercent: Int,
    val energy: EnergyAllocation,
    val upgrades: Upgrades,
    val helm: Helm,
    val economy: Boolean,
    val pingReady: Boolean,
    val canScan: Boolean,
    val scanning: Boolean,
    val droneReady: Boolean,
    val droneSeconds: Int?,
    val droneCooldown: Int,
    val repairReady: Boolean,
    val repairCooldown: Int,
    /** Nur in der Auswertung gefüllt, damit sie im Lauf keine Aktualisierungen auslöst. */
    val report: SectorReport?,
    val log: List<LogEntry>,
)

@Immutable
data class SectorReport(val stats: SectorStats, val anomaliesDone: Int, val anomaliesTotal: Int, val grade: String)

fun GameState.toHud() = HudState(
    phase = phase,
    failReason = failReason,
    sector = sector.number,
    depth = depth.roundToInt(),
    distance = distance.toInt(),
    speedTenths = (vx * 10).roundToInt().coerceAtLeast(0),
    // Aufrunden: Solange das Boot lebt, steht nie 0 in der Anzeige.
    hull = ceil(hull).toInt(),
    battery = ceil(battery).toInt(),
    data = data.toInt(),
    totalData = totalData.toInt(),
    noisePercent = (noise * 50).roundToInt() * 2,
    noiseCritical = noise > GameEngine.NOISE_LIMIT,
    threatPercent = (threat * 50).roundToInt() * 2,
    throttlePercent = (throttle * 100).roundToInt(),
    energy = energy,
    upgrades = upgrades,
    helm = helm,
    economy = economy,
    pingReady = canPing,
    canScan = scanTarget != null || (phase == Phase.RUNNING && scanCandidate() != null),
    scanning = scanTarget != null,
    droneReady = canDrone,
    droneSeconds = droneTime?.let { ceil(it).toInt() },
    droneCooldown = ceil(droneCooldown).toInt(),
    repairReady = canRepair,
    repairCooldown = ceil(repairCooldown).toInt(),
    report = if (phase == Phase.SECTOR_CLEARED || phase == Phase.FAILED) report() else null,
    log = log,
)

private fun GameState.report(): SectorReport {
    val done = sector.anomalies.count { it.depleted }
    val points = hull / 100f * 45f + battery / 100f * 15f + done * 40f / sector.anomalies.size
    val grade = when {
        phase == Phase.FAILED -> "–"
        points >= 75f -> "A"
        points >= 58f -> "B"
        points >= 40f -> "C"
        else -> "D"
    }
    return SectorReport(stats, done, sector.anomalies.size, grade)
}

/**
 * Hält den gesamten Spielzustand. Überlebt jeden Layout- und Konfigurationswechsel; beim Verlassen
 * der App wird zusätzlich gesichert, falls das System den Prozess beendet.
 */
class GameViewModel(app: Application, private val feedback: Feedback) : AndroidViewModel(app) {
    /** Vom Standard-Factory verwendet. */
    constructor(app: Application) : this(app, DeviceFeedback(app))

    private val prefs = app.getSharedPreferences("abyssal", Context.MODE_PRIVATE)

    private val _state = MutableStateFlow(load() ?: GameEngine.newGame(System.nanoTime()))
    val state: StateFlow<GameState> = _state.asStateFlow()

    private val _hud = MutableStateFlow(_state.value.toHud())
    val hud: StateFlow<HudState> = _hud.asStateFlow()

    private val _settings = MutableStateFlow(
        Settings(
            muted = prefs.getBoolean(KEY_MUTED, false),
            haptics = prefs.getBoolean(KEY_HAPTICS, true),
            coverAutopilot = prefs.getBoolean(KEY_AUTOPILOT, true),
        ),
    )
    val settings: StateFlow<Settings> = _settings.asStateFlow()

    private var onCover = false
    private var stoppedAt = 0L
    private var focused = true
    private var unfocusedSeconds = 0f
    /** Läuft nach langer Abwesenheit kurz ab: Wechselt das Steuer in dieser Zeit auf Hand, wartet das Pausenmenü. */
    private var returnGrace = 0f

    init {
        feedback.configure(_settings.value)
    }

    // --- Takt und Lebenszyklus ---

    /** Einmal pro Bild. Lange Lücken (App im Hintergrund, Fold-Wechsel) werden nicht nachgeholt. */
    fun onFrame(seconds: Float) {
        // Begrenzt: Das erste Bild nach der Rückkehr meldet die ganze Abwesenheit als Dauer.
        returnGrace -= seconds.coerceIn(0f, 0.05f)
        // Benachrichtigungsleiste oder zweites Fenster: von Hand kann gerade niemand steuern.
        // Die kurze Verzögerung überbrückt den Fokuswechsel beim Falten.
        unfocusedSeconds = if (focused) 0f else unfocusedSeconds + seconds.coerceIn(0f, 0.05f)
        if (unfocusedSeconds > 0.7f && _state.value.helm == Helm.MANUAL && _state.value.phase == Phase.RUNNING) {
            update { GameEngine.setPaused(it, true) }
        }
        if (_state.value.phase == Phase.RUNNING) apply(GameEngine.step(_state.value, seconds.coerceIn(0f, 0.05f)))
        feedback.ambience(_state.value)
    }

    fun onStart(nowMillis: Long) {
        feedback.resume()
        // Der kurze Displaywechsel beim Falten läuft durch; nach längerer Abwesenheit wartet das Pausenmenü.
        if (stoppedAt != 0L && nowMillis - stoppedAt > AWAY_MILLIS) {
            returnGrace = 2f
            pauseIfReturned()
        }
        stoppedAt = 0L
    }

    fun onStop(nowMillis: Long) {
        stoppedAt = nowMillis
        feedback.suspend()
        save()
    }

    fun onFocus(hasFocus: Boolean) {
        focused = hasFocus
    }

    private fun pauseIfReturned() {
        if (returnGrace > 0f && _state.value.helm == Helm.MANUAL) update { GameEngine.setPaused(it, true) }
    }

    override fun onCleared() = feedback.suspend()

    /** Meldet das sichtbare Layout: Auf dem Aussendisplay übernimmt die Automatik. */
    fun onLayout(cover: Boolean) {
        onCover = cover
        updateHelm()
        pauseIfReturned()
    }

    private fun updateHelm() {
        val helm = when {
            !onCover -> Helm.MANUAL
            _settings.value.coverAutopilot -> Helm.AUTOPILOT
            else -> Helm.HOLD
        }
        update { GameEngine.setHelm(it, helm) }
    }

    // --- Eingaben ---

    fun ping() = apply(GameEngine.ping(_state.value))
    fun toggleScan() = apply(GameEngine.toggleScan(_state.value))
    fun launchDrone() = apply(GameEngine.launchDrone(_state.value))
    fun emergencyRepair() = apply(GameEngine.emergencyRepair(_state.value))
    fun buyUpgrade(type: UpgradeType) = apply(GameEngine.buyUpgrade(_state.value, type))

    fun setDive(value: Float) = update { GameEngine.setDive(it, value) }
    fun setThrottle(value: Float) = update { GameEngine.setThrottle(it, value) }

    fun setEnergy(system: EnergySystem, value: Int) = clicked { GameEngine.setEnergy(it, system, value) }
    fun toggleEconomy() = clicked(GameEngine::toggleEconomy)
    fun setPaused(paused: Boolean) = clicked { GameEngine.setPaused(it, paused) }
    fun start() = clicked(GameEngine::start)
    fun nextSector() = clicked { GameEngine.nextSector(it, System.nanoTime()) }

    fun newGame() {
        clicked { GameEngine.start(GameEngine.newGame(System.nanoTime())) }
        updateHelm()
    }

    fun click() = feedback.click()

    fun changeSettings(change: (Settings) -> Settings) {
        val next = change(_settings.value)
        _settings.value = next
        prefs.edit {
            putBoolean(KEY_MUTED, next.muted)
            putBoolean(KEY_HAPTICS, next.haptics)
            putBoolean(KEY_AUTOPILOT, next.coverAutopilot)
        }
        feedback.configure(next)
        feedback.click()
        updateHelm()
    }

    // --- Intern ---

    private fun clicked(change: (GameState) -> GameState) {
        feedback.click()
        update(change)
    }

    private fun update(change: (GameState) -> GameState) = set(change(_state.value))

    private fun apply(step: Step) {
        set(step.state)
        step.events.forEach(feedback::event)
    }

    private fun set(next: GameState) {
        _state.value = next
        _hud.value = next.toHud()
    }

    private fun save() = prefs.edit { putString(KEY_STATE, json.encodeToString(_state.value)) }

    private fun load(): GameState? {
        val saved = prefs.getString(KEY_STATE, null) ?: return null
        return try {
            GameEngine.setPaused(json.decodeFromString<GameState>(saved), true)
        } catch (_: SerializationException) {
            null // Stand einer älteren App-Version: neu beginnen.
        } catch (_: IllegalArgumentException) {
            null
        }
    }

    private companion object {
        const val KEY_STATE = "state"
        const val KEY_MUTED = "muted"
        const val KEY_HAPTICS = "haptics"
        const val KEY_AUTOPILOT = "coverAutopilot"
        const val AWAY_MILLIS = 5_000L
        val json = Json { ignoreUnknownKeys = true }
    }
}
