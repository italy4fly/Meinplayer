package app.meinplayer.klotzhafen

import androidx.compose.runtime.Composable
import app.meinplayer.spiel.DeviceEars
import app.meinplayer.spiel.GameActivity
import app.meinplayer.spiel.Home
import app.meinplayer.spiel.Start

/** Der Klotzhafen als eigene Seite. Ohne weitere Angaben ist es die Probe-App: ein Spielstand, so viel Zeit man will. */
open class HarbourActivity : GameActivity<Play, Store, Tone>() {
    override fun home(): Home? = Home(TOWN, PREFS)
    /** Wer im Hafen zu Besuch ist; in der Probe-App niemand. */
    protected open fun guest(): Guest? = null
    private val guest by lazy(::guest)
    override fun store(home: Home) = Store(this, home.file, home.prefs)
    override fun ears(ready: (Boolean) -> Unit) = harbourEars(this, ready)
    override fun play(start: Start, store: Store, ears: DeviceEars<Tone>) =
        Play(store, HarbourEars(ears), start.calm, start.resume?.let(Phase::valueOf), start.tv, start.home.allowance, start.home.over(), guest?.name)
    @Composable override fun Page(play: Play, tv: Boolean, hint: String?) = Harbour(play, tv, hint, guest = guest)
}

/** Ein kleiner Besuch, den ein anderes Spiel mitbringt. Er malt sich selbst, der Hafen kennt nur seinen Namen und sagt ihm, was er gerade tut. */
interface Guest {
    val name: String
    /** Die Füsse stehen auf dem Nullpunkt, [s] ist die Grösse. */
    fun draw(c: android.graphics.Canvas, s: Float, move: Move?, part: Float, time: Float, right: Boolean, sleeps: Boolean, calm: Boolean, dark: Float)
}
