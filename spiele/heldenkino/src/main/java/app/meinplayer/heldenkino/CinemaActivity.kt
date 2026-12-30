package app.meinplayer.heldenkino

import androidx.compose.runtime.Composable
import app.meinplayer.spiel.DeviceEars
import app.meinplayer.spiel.GameActivity
import app.meinplayer.spiel.Home
import app.meinplayer.spiel.Start

/** Das Heldenkino als eigene Seite. Ohne weitere Angaben: ein Spielstand, so viel Zeit man will. */
open class CinemaActivity : GameActivity<Play, Store, Tone>() {
    override fun home(): Home? = Home("heldenkino.txt", "heldenkino")
    override fun store(home: Home) = Store(this, home.file, home.prefs)
    override fun ears(ready: (Boolean) -> Unit) = DeviceEars(this,
        mapOf(Tone.POP to R.raw.kino_plopp, Tone.CLOTH to R.raw.kino_stoff, Tone.PAGE to R.raw.kino_seite, Tone.CURTAIN to R.raw.kino_vorhang, Tone.JOY to R.raw.kino_freude, Tone.WIND to R.raw.kino_wind,
            Tone.LIGHT to R.raw.kino_licht, Tone.WATER to R.raw.kino_wasser, Tone.PLANTS to R.raw.kino_ranken, Tone.MUSIC to R.raw.kino_musik, Tone.RAINBOW to R.raw.kino_regenbogen),
        setOf(Tone.POP, Tone.CLOTH, Tone.PAGE), listOf(R.raw.kino_film_tag, R.raw.kino_film_abend), .20f, ready = ready)
    override fun play(start: Start, store: Store, ears: DeviceEars<Tone>) = Play(store, object : Ears {
        override fun play(tone: Tone) = ears.play(tone)
        override fun loop(which: Int) = ears.loop(which)
        override fun say(text: String) = ears.say(text)
        override fun tell(text: String) = ears.say(text, after = true)
        override fun millis(text: String) = ears.millis(text)
        override val speaking get() = ears.speaking
        override fun quiet() = ears.quiet()
    }, start.calm, start.resume, start.tv, start.home.allowance, start.home.over())
    @Composable override fun Page(play: Play, tv: Boolean, hint: String?) = Cinema(play, tv, hint)
}
