package app.abyssal

import android.content.Context
import android.os.SystemClock
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.VibrationEffect.Composition
import android.os.VibratorManager
import app.abyssal.audio.SoundEngine
import app.abyssal.game.GameEvent
import app.abyssal.game.GameState
import app.abyssal.game.Phase

/** Ton und Haptik. Als Schnittstelle, damit Tests ohne Hardware auskommen. */
interface Feedback {
    fun event(event: GameEvent)
    fun click()
    fun ambience(state: GameState)
    fun configure(settings: Settings)
    fun resume()
    fun suspend()
}

class DeviceFeedback(context: Context) : Feedback {
    private val sound = SoundEngine()
    private val haptics = Haptics(context)

    override fun event(event: GameEvent) {
        sound.play(event)
        haptics.play(event)
    }

    override fun click() {
        sound.click()
        haptics.click()
    }

    override fun ambience(state: GameState) {
        val running = state.phase == Phase.RUNNING
        val speed = (state.vx / 10f).coerceIn(0f, 1f)
        sound.engineLevel = if (running) 0.25f + 0.75f * speed else 0f
        sound.engineSpeed = speed
        sound.scanning = running && state.scanTarget != null
    }

    override fun configure(settings: Settings) {
        sound.muted = settings.muted
        haptics.enabled = settings.haptics
    }

    override fun resume() = sound.start()
    override fun suspend() = sound.stop()
}

class Haptics(context: Context) {
    var enabled = true

    private val vibrator = context.getSystemService(VibratorManager::class.java).defaultVibrator
    private val attributes = VibrationAttributes.createForUsage(VibrationAttributes.USAGE_MEDIA)

    private val click = VibrationEffect.createPredefined(VibrationEffect.EFFECT_CLICK)

    /** Anschwellende und nachlaufende Pulse, passend zur auslaufenden Schallwelle. */
    private val ping =
        if (vibrator.areAllPrimitivesSupported(Composition.PRIMITIVE_QUICK_RISE, Composition.PRIMITIVE_QUICK_FALL, Composition.PRIMITIVE_LOW_TICK)) {
            VibrationEffect.startComposition()
                .addPrimitive(Composition.PRIMITIVE_QUICK_RISE, 0.8f)
                .addPrimitive(Composition.PRIMITIVE_QUICK_FALL, 0.9f)
                .addPrimitive(Composition.PRIMITIVE_LOW_TICK, 0.7f, 110)
                .addPrimitive(Composition.PRIMITIVE_LOW_TICK, 0.45f, 160)
                .addPrimitive(Composition.PRIMITIVE_LOW_TICK, 0.25f, 210)
                .compose()
        } else {
            waveform(longArrayOf(0, 60, 40, 60, 80, 50, 120, 40), intArrayOf(0, 90, 200, 110, 0, 70, 0, 35))
        }

    private val collision =
        if (vibrator.areAllPrimitivesSupported(Composition.PRIMITIVE_THUD)) {
            VibrationEffect.startComposition()
                .addPrimitive(Composition.PRIMITIVE_THUD, 1f)
                .addPrimitive(Composition.PRIMITIVE_THUD, 0.5f, 60)
                .compose()
        } else {
            waveform(longArrayOf(0, 110, 60, 60), intArrayOf(0, 255, 0, 120))
        }

    private val strike = waveform(longArrayOf(0, 180, 60, 240, 80, 120), intArrayOf(0, 255, 60, 220, 0, 110))
    private val warning = waveform(longArrayOf(0, 40, 90, 40), intArrayOf(0, 180, 0, 180))
    private val success = waveform(longArrayOf(0, 25, 60, 25, 60, 50), intArrayOf(0, 90, 0, 140, 0, 220))
    private val tick = VibrationEffect.createPredefined(VibrationEffect.EFFECT_TICK)

    private fun waveform(timings: LongArray, amplitudes: IntArray) = VibrationEffect.createWaveform(timings, amplitudes, -1)

    private var priority = 0
    private var busyUntil = 0L

    fun click() = vibrate(click, 1, 0)

    fun play(event: GameEvent) = when (event) {
        GameEvent.STRIKE -> vibrate(strike, 4, 680)
        GameEvent.COLLISION -> vibrate(collision, 3, 230)
        GameEvent.PRESSURE, GameEvent.THREAT, GameEvent.LOW_BATTERY, GameEvent.LOW_HULL, GameEvent.FAILED -> vibrate(warning, 2, 170)
        GameEvent.CLEARED, GameEvent.SCAN_DONE, GameEvent.UPGRADE -> vibrate(success, 2, 220)
        GameEvent.PING -> vibrate(ping, 1, 500)
        GameEvent.CONTACT, GameEvent.SCAN_START, GameEvent.DRONE_OUT, GameEvent.DRONE_BACK, GameEvent.REPAIR -> vibrate(tick, 0, 0)
    }

    /** Ein neuer Effekt bricht den laufenden ab. Schwächere warten deshalb nicht, sondern entfallen. */
    private fun vibrate(effect: VibrationEffect, level: Int, millis: Long) {
        val now = SystemClock.uptimeMillis()
        if (!enabled || (now < busyUntil && level < priority)) return
        priority = level
        busyUntil = now + millis
        vibrator.vibrate(effect, attributes)
    }
}
