package app.meinplayer.klotzhafen

import android.content.Context
import app.meinplayer.klotzhafen.spiel.R
import app.meinplayer.spiel.DeviceEars

/** Die Töne vom Hafen. */
fun harbourEars(context: Context, ready: (Boolean) -> Unit) = DeviceEars(context,
    mapOf(Tone.TOCK to R.raw.tock, Tone.DEEP to R.raw.tief, Tone.SPLASH to R.raw.platsch, Tone.LIFT to R.raw.heben, Tone.CLICK to R.raw.klick, Tone.JOY to R.raw.freude),
    setOf(Tone.TOCK, Tone.DEEP), listOf(R.raw.wellen), .22f, ready = ready)

class HarbourEars(private val device: DeviceEars<Tone>) : Ears {
    override fun play(tone: Tone) = device.play(tone)
    override fun waves(on: Boolean) = device.loop(if (on) 0 else -1)
    override fun say(text: String) = device.say(text)
    override fun quiet() = device.quiet()
}
