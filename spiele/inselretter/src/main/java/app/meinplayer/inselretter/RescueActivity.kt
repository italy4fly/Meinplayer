package app.meinplayer.inselretter

import androidx.compose.runtime.Composable
import app.meinplayer.spiel.DeviceEars
import app.meinplayer.spiel.GameActivity
import app.meinplayer.spiel.Home
import app.meinplayer.spiel.Start

/** Inselretter als eigene Seite. Ohne weitere Angaben: ein Spielstand, so viel Zeit man will. */
open class RescueActivity : GameActivity<Play, Store, Tone>() {
    override fun home(): Home? = Home("inselretter.txt", "inselretter")
    /** Wer zu Besuch kommt, weiss nur die App, in der auch die anderen Spiele wohnen. */
    protected open fun guest(): Guest? = null
    private val guest by lazy(::guest)
    override fun store(home: Home) = Store(this, home.file, home.prefs)
    override fun ears(ready: (Boolean) -> Unit) = DeviceEars(this,
        mapOf(Tone.UP to R.raw.insel_hoch, Tone.DOWN to R.raw.insel_runter, Tone.LEFT to R.raw.insel_links, Tone.RIGHT to R.raw.insel_rechts, Tone.POP to R.raw.insel_plopp, Tone.PAGE to R.raw.insel_seite, Tone.LOAD to R.raw.insel_laden, Tone.DIG to R.raw.insel_graben,
            Tone.SPLASH to R.raw.insel_platsch, Tone.LIGHT to R.raw.insel_licht, Tone.CRANK to R.raw.insel_kurbel, Tone.BELL to R.raw.insel_glocke, Tone.JOY to R.raw.insel_freude, Tone.HMM to R.raw.insel_hm, Tone.BOING to R.raw.insel_hopp),
        setOf(Tone.POP, Tone.LOAD), listOf(R.raw.insel_tuckern), .16f, ready = ready)
    override fun play(start: Start, store: Store, ears: DeviceEars<Tone>) = Play(store, object : Ears {
        override fun play(tone: Tone) = ears.play(tone)
        override fun loop(which: Int) = ears.loop(which)
        override fun say(text: String) = ears.say(text)
        override fun quiet() = ears.quiet()
    }, start.calm, start.resume, start.tv, start.home.allowance, start.home.over(), guest?.name)
    @Composable override fun Page(play: Play, tv: Boolean, hint: String?) = Islands(play, tv, hint, guest = guest)
}
