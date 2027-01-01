package app.meinplayer.auto

import android.app.KeyguardManager
import android.content.res.Configuration
import android.graphics.Color
import android.hardware.display.DisplayManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Display
import android.view.MotionEvent
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Wie es um die zweite Sperre steht. */
data class Info(val lock: String = "", val mayRelease: Boolean = false, val signal: Boolean = false)

/**
 * Die Seite auf der Anzeige im Auto. Android Auto öffnet sie nur im Stand und schliesst sie beim Losfahren;
 * die App hält sich daran, startet sich nie selbst und lässt ohne sichtbare Seite nichts weiterlaufen.
 */
open class CarActivity : ComponentActivity() {
    lateinit var session: Session; private set
    var info by mutableStateOf(Info()); private set
    private val store get() = car.store
    private val displays by lazy { getSystemService(DisplayManager::class.java) }
    private lateinit var speed: SpeedSource
    private var measuring = false
    private var ticking: Job? = null
    private var shownOn = Display.INVALID_DISPLAY
    private var lastScreen = ""
    private var touched = false

    private val removed = object : DisplayManager.DisplayListener {
        override fun onDisplayRemoved(id: Int) { if (id == shownOn) session.interrupt("Die Anzeige ist weg (Auto getrennt?)") }
        override fun onDisplayAdded(id: Int) = Unit
        override fun onDisplayChanged(id: Int) = Unit
    }

    /** Die Handy-Seite erbt von hier und zeigt die Auto-Seite nur, wenn sie doch einmal im Auto geöffnet wird. */
    protected open val forCar get() = true

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Die Seiten sind immer dunkel, auch am Tag: Uhr und Akku darüber bleiben deshalb hell.
        SystemBarStyle.dark(Color.TRANSPARENT).let { enableEdgeToEdge(it, it) }
        if (!forCar) return
        session = Session(car.film(this, store::log), car.lock, store, car.link, car.scope, car.io)
        speed = car.speed(this)
        shownOn = displayId()
        lastScreen = screenText()
        val where = if (shownOn == Display.DEFAULT_DISPLAY) "auf dem Handy, NICHT im Auto" else "auf einer zweiten Anzeige (Auto)"
        store.log("Geöffnet $where: $lastScreen, ${ownDisplay().refreshRate.toInt()} Hz" + if (savedInstanceState != null) ", neu aufgebaut" else "")
        session.placed(shownOn != Display.DEFAULT_DISPLAY)
        displays.registerDisplayListener(removed, Handler(Looper.getMainLooper()))
        WindowCompat.getInsetsController(window, window.decorView).apply {
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            hide(WindowInsetsCompat.Type.systemBars())
        }
        setContent { CarScreen(session, info) { FilmSurface(session) } }
    }

    override fun onStart() {
        super.onStart()
        if (!forCar) return
        checkPlace(); session.shown(); car.link.hold(session)
        ticking = lifecycleScope.launch { var n = 0; while (true) { tick(); if (++n % 10 == 0) session.lookAgain(); delay(500) } }
    }

    /** Der Wechsel der Anzeige kommt nicht immer als Meldung an, darum wird auch beim Öffnen und im Takt nachgesehen. */
    private fun checkPlace() {
        val now = displayId(); if (now == shownOn) return
        session.interrupt("Seite ist auf eine andere Anzeige gewandert")
        shownOn = now; session.placed(now != Display.DEFAULT_DISPLAY)
        if (!session.inCar) { speed.stop(); measuring = false } // versprochen ist: GPS nur, solange die Seite im Auto offen ist
    }

    private fun tick() {
        checkPlace()
        // Die Erlaubnis kann auch erst jetzt am Handy kommen, darum wird es immer wieder versucht.
        if (!measuring && session.inCar) measuring = speed.start { session.speed(it) }
        info = Info(
            lock = when {
                !session.inCar -> "auf dem Handy läuft kein Film"
                !measuring -> "nur Android Auto (GPS nicht erlaubt)"
                car.lock.signal -> "Android Auto und GPS"
                else -> "nur Android Auto (kein GPS-Signal)"
            },
            mayRelease = car.lock.mayRelease, signal = car.lock.signal,
        )
    }

    override fun onResume() { super.onResume(); if (forCar) session.front = true }

    // Schon hier anhalten: onStop kann Sekunden später kommen, und Ton beim Losfahren darf es nicht geben.
    override fun onPause() {
        super.onPause()
        if (!forCar) return
        session.front = false
        session.interrupt(if (isFinishing) "Seite wurde geschlossen" else "Seite nicht mehr im Vordergrund, ${phoneState()}")
    }

    override fun onStop() {
        super.onStop()
        if (!forCar) return
        // Vor allem anderen: Ab hier wacht kein GPS mehr, und der Draht ist gleich weg.
        session.interrupt("Seite nicht mehr sichtbar")
        ticking?.cancel(); speed.stop(); measuring = false
        car.link.drop(session, session.closing)
        store.log("Seite nicht mehr sichtbar, ${phoneState()}")
    }

    override fun onDestroy() {
        super.onDestroy()
        if (!forCar) return
        displays.unregisterDisplayListener(removed)
        session.film.close()
        store.log(if (isChangingConfigurations) "Seite wird neu aufgebaut" else "Seite beendet")
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        if (!forCar) return
        checkPlace()
        if (screenText() != lastScreen) { lastScreen = screenText(); store.log("Anzeige geändert: $lastScreen") }
    }

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        if (forCar && !touched && event.actionMasked == MotionEvent.ACTION_DOWN) {
            touched = true; store.log("Berührung angekommen")
        }
        return super.dispatchTouchEvent(event)
    }

    /** Die Anzeige, auf der diese Seite liegt; anders als das neuere getDisplay wirft das nie, auch nicht ganz früh oder im Test. */
    @Suppress("DEPRECATION")
    private fun ownDisplay(): Display = windowManager.defaultDisplay
    protected fun displayId() = ownDisplay().displayId
    private fun screenText(): String {
        val size = windowManager.currentWindowMetrics.bounds; val dpi = resources.configuration.densityDpi
        return "${size.width()} × ${size.height()} px, $dpi dpi"
    }

    /** Hilft später zu verstehen, ob das zugeklappte oder gesperrte Handy der Grund war. */
    private fun phoneState(): String {
        val on = displays.getDisplay(Display.DEFAULT_DISPLAY)?.state == Display.STATE_ON
        val keyguard = getSystemService(KeyguardManager::class.java).isKeyguardLocked
        return "Handy " + (if (on) "an" else "dunkel") + (if (keyguard) " und gesperrt" else "")
    }
}
