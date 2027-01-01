package app.meinplayer.spiel

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.os.Bundle
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.addCallback
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle

/** Was ein Spiel zum Anfangen bekommt. [resume] ist der Ort, an dem es vor einem Neustart durch das System stand. */
class Start(val calm: Boolean, val resume: String?, val tv: Boolean, val home: Home)

/** Ein Spiel als eigene Seite. Drehen, Zurück, Tasten und ein Neustart durch das System sind hier an einem Ort gelöst, für jedes Spiel und jede App, in der es wohnt. */
abstract class GameActivity<P : Playing, S : Cupboard<*>, T : Any> : ComponentActivity() {
    /** null heisst: Hier darf gerade nicht gespielt werden, die Seite geht gleich wieder zu. */
    protected abstract fun home(): Home?
    protected abstract fun store(home: Home): S
    protected abstract fun ears(ready: (Boolean) -> Unit): DeviceEars<T>
    protected abstract fun play(start: Start, store: S, ears: DeviceEars<T>): P
    @Composable protected abstract fun Page(play: P, tv: Boolean, hint: String?)
    /** Alles schläft, das Kind hat sich verabschiedet. */
    protected open fun leave() = finish()
    private var home: Home? = null
    lateinit var play: P; private set
    lateinit var store: S; private set
    /** Hier spricht das Spiel; über [DeviceEars.beside] erfährt, wer leiser werden will, wann es beginnt und endet. */
    lateinit var ears: DeviceEars<T>; private set
    private var hint by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val home = home() ?: return finish()
        this.home = home
        enableEdgeToEdge()
        WindowCompat.getInsetsController(window, window.decorView).apply { hide(WindowInsetsCompat.Type.systemBars()); systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE }
        val tv = resources.configuration.uiMode and Configuration.UI_MODE_TYPE_MASK == Configuration.UI_MODE_TYPE_TELEVISION || packageManager.hasSystemFeature(PackageManager.FEATURE_LEANBACK)
        store = store(home)
        val voice = ears { german -> if (german) play.greet() else silent() }
        ears = voice
        voice.beside = { talk, music -> home.radio?.beside(talk, music) }
        focus = Focus.GAME
        // Nach einem Neustart durch das System geht es ohne Begrüssung genau dort weiter.
        play = play(Start(!ValueAnimator.areAnimatorsEnabled(), savedInstanceState?.getString("phase"), tv, home), store, voice)
        // Zurück gilt immer dem Spiel, und was dort aufgeht, hat auch den Rahmen.
        onBackPressedDispatcher.addCallback(this) { val radio = atRadio; focus = Focus.GAME; if (radio) play.backFromRadio() else play.back() }
        setContent {
            LaunchedEffect(play.closed) { if (play.closed) leave() }
            val dial = home.radio?.dial?.collectAsStateWithLifecycle()?.value
            CompositionLocalProvider(LocalRadio provides home.radio?.let { RadioCorner(tv, dial != null) }) { Page(play, tv, hint.takeIf { play.greeting }) }
            home.radio?.let { r -> if (beside(r)) Box(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.displayCutout), Alignment.BottomStart) { Corner(r, dial, RadioCorner(tv, dial != null)) } else SideEffect { focus = Focus.GAME } }
        }
    }

    @Composable private fun Corner(r: Radio, dial: Dial?, at: RadioCorner) {
        val radio = @Composable { RadioButton(r.tune.collectAsStateWithLifecycle().value, at.size.dp, focus == Focus.RADIO || focus == Focus.DIAL && dial == null, Modifier) { r.toggle() } }
        val next = @Composable { if (dial != null) DialButton(dial, at.size.dp, focus == Focus.DIAL) { r.turn() } }
        val place = Modifier.padding(at.edge.dp); val gap = Arrangement.spacedBy(RadioCorner.GAP.dp)
        if (play.slim) Column(place, gap) { next(); radio() } else Row(place, gap) { radio(); next() }
    }

    /** Einmal für die Eltern, danach nie wieder: Das Spiel selbst braucht keine Stimme. */
    private fun silent() {
        play.loop()
        // Wer schon spielt, sieht den Hinweis nicht mehr; dann kommt er beim nächsten Start.
        if (!play.greeting || store.flag("stimmeGesagt", false)) return
        store.flag("stimmeGesagt", false, true)
        hint = "Für die Eltern: Auf diesem Gerät ist keine deutsche Stimme eingerichtet.\nDas Spiel geht genauso gut ohne, alles ist mit Bildern erklärt."
    }

    /** Das Radio gehört dem Rahmen: Kein Spiel weiss davon. Am Abend geht es mit dem Spiel schlafen, dann ist auch der Knopf weg. */
    private fun beside(r: Radio?) = r != null && play.quiet && !play.ending
    /** @return true, wenn die Taste dem Radio galt und nicht dem Spiel */
    private fun toRadio(key: Key): Boolean {
        val radio = home?.radio.takeIf { beside(it) } ?: run { focus = Focus.GAME; return false }
        if (focus == Focus.GAME) { if (key != Key.DOWN || !play.edge(key)) return false; focus = Focus.RADIO; return true }
        val two = radio.dial.value != null; if (!two) focus = Focus.RADIO
        val onDial = focus == Focus.DIAL
        // Steht der Senderknopf über dem Radio, führen die Pfeile auch dorthin, wo man ihn sieht.
        when (key) {
            Key.OK -> if (onDial) radio.turn() else radio.toggle()
            if (play.slim) Key.UP else Key.RIGHT -> focus = if (two && !onDial) Focus.DIAL else Focus.GAME
            if (play.slim) Key.DOWN else Key.LEFT -> focus = Focus.RADIO
            Key.UP, Key.RIGHT -> focus = Focus.GAME
            else -> Unit
        }
        return true
    }

    /** Alle Tasten gehen direkt ins Spiel und nicht über den Fokus des Systems: So kann der Rahmen nie verloren gehen. */
    @SuppressLint("RestrictedApi") // Fehlalarm: Die Methode gehört zu jeder Android-Seite und ist dort frei.
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (home == null) return super.dispatchKeyEvent(event)
        val key = when (event.keyCode) {
            KeyEvent.KEYCODE_DPAD_LEFT -> Key.LEFT
            KeyEvent.KEYCODE_DPAD_RIGHT -> Key.RIGHT
            KeyEvent.KEYCODE_DPAD_UP -> Key.UP
            KeyEvent.KEYCODE_DPAD_DOWN -> Key.DOWN
            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER, KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_SPACE -> Key.OK
            else -> return super.dispatchKeyEvent(event)
        }
        // Eine gehaltene OK-Taste wählt nur einmal, gehaltene Pfeile laufen weiter.
        if (event.action == KeyEvent.ACTION_DOWN && (event.repeatCount == 0 || (key != Key.OK && event.repeatCount % 2 == 0)) && !toRadio(key)) { if (event.repeatCount == 0) play.pressed(key) else play.key(key) }
        return true
    }

    override fun onSaveInstanceState(outState: Bundle) { super.onSaveInstanceState(outState); if (home != null) outState.putString("phase", play.place) }
    override fun onResume() {
        super.onResume()
        val home = home ?: return
        if (play.ending && !home.over()) play.morning()
        ears.awake = true; play.loop()
    }
    override fun onPause() { super.onPause(); if (home == null) return; play.hidden(); ears.awake = false; ears.quiet(); ears.loop(-1) }
    override fun onStop() { super.onStop(); if (home != null) store.flush() }
    override fun onDestroy() { super.onDestroy(); if (home == null) return; ears.close(); store.close() }
}
