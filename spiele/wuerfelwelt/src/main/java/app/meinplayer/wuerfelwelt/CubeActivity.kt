package app.meinplayer.wuerfelwelt

import androidx.compose.runtime.Composable
import app.meinplayer.spiel.DeviceEars
import app.meinplayer.spiel.GameActivity
import app.meinplayer.spiel.Home
import app.meinplayer.spiel.Start

/** Würfelwelt als eigene Seite. Ohne weitere Angaben: ein Spielstand, so viel Zeit man will. */
open class CubeActivity : GameActivity<Play, Store, Tone>() {
    override fun home(): Home? = Home("wuerfelwelt.txt", "wuerfelwelt")
    override fun store(home: Home) = Store(this, home.file, home.prefs)
    override fun ears(ready: (Boolean) -> Unit) = DeviceEars(this,
        mapOf(Tone.STONE to R.raw.wuerfel_stein, Tone.WOOD to R.raw.wuerfel_holz, Tone.SOFT to R.raw.wuerfel_weich, Tone.GLASS to R.raw.wuerfel_glas, Tone.SPLASH to R.raw.wuerfel_platsch, Tone.DIG to R.raw.wuerfel_graben, Tone.POP to R.raw.wuerfel_plopp, Tone.PAGE to R.raw.wuerfel_seite, Tone.TURN to R.raw.wuerfel_drehen,
            Tone.SAW to R.raw.wuerfel_saege, Tone.OVEN to R.raw.wuerfel_ofen, Tone.DROP to R.raw.wuerfel_tropfen, Tone.WHISTLE to R.raw.wuerfel_pfiff, Tone.SQUEAK to R.raw.wuerfel_quiek, Tone.JOY to R.raw.wuerfel_freude, Tone.HMM to R.raw.wuerfel_hm,
            Tone.N1 to R.raw.wuerfel_stufe1, Tone.N2 to R.raw.wuerfel_stufe2, Tone.N3 to R.raw.wuerfel_stufe3, Tone.N4 to R.raw.wuerfel_stufe4, Tone.N5 to R.raw.wuerfel_stufe5),
        setOf(Tone.STONE, Tone.WOOD, Tone.SOFT, Tone.GLASS, Tone.DIG, Tone.POP, Tone.SQUEAK), emptyList(), 0f, ready = ready)
    override fun play(start: Start, store: Store, ears: DeviceEars<Tone>) = Play(store, object : Ears {
        override fun play(tone: Tone) = ears.play(tone)
        override fun say(text: String, after: Boolean) = ears.say(text, after)
        override fun quiet() = ears.quiet()
    }, start.calm, start.resume, start.tv, start.home.allowance, start.home.over())
    @Composable override fun Page(play: Play, tv: Boolean, hint: String?) = Blocks(play, tv, hint)
}
