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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat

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
    /** Hier spricht das Spiel; über [DeviceEars.onSpeech] erfährt, wer leiser werden will, wann es beginnt und endet. */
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
        // Nach einem Neustart durch das System geht es ohne Begrüssung genau dort weiter.
        play = play(Start(!ValueAnimator.areAnimatorsEnabled(), savedInstanceState?.getString("phase"), tv, home), store, voice)
        onBackPressedDispatcher.addCallback(this) { play.back() }
        setContent {
            LaunchedEffect(play.closed) { if (play.closed) leave() }
            Page(play, tv, hint.takeIf { play.greeting })
        }
    }

    /** Einmal für die Eltern, danach nie wieder: Das Spiel selbst braucht keine Stimme. */
    private fun silent() {
        play.loop()
        // Wer schon spielt, sieht den Hinweis nicht mehr; dann kommt er beim nächsten Start.
        if (!play.greeting || store.flag("stimmeGesagt", false)) return
        store.flag("stimmeGesagt", false, true)
        hint = "Für die Eltern: Auf diesem Gerät ist keine deutsche Stimme eingerichtet.\nDas Spiel geht genauso gut ohne, alles ist mit Bildern erklärt."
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
        if (event.action == KeyEvent.ACTION_DOWN && (event.repeatCount == 0 || (key != Key.OK && event.repeatCount % 2 == 0))) play.key(key)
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
