package app.meinplayer.sternenreise

import android.annotation.SuppressLint
import android.os.SystemClock
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.webkit.JavascriptInterface
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.lifecycleScope
import app.meinplayer.spiel.DeviceEars
import app.meinplayer.spiel.GameActivity
import app.meinplayer.spiel.Start
import org.json.JSONObject

/** Die Sternenreise als eigene Seite. Die Webansicht entsteht erst hier, die App selbst merkt davon nichts. */
abstract class JourneyActivity : GameActivity<Journey, Store, Unit>(), Stage {
    private lateinit var voice: DeviceEars<Unit>
    /** Was die Seite von der Stimme weiss: „loading“, „ready“ oder „missing“. */
    @Volatile private var voiceState = "loading"
    /** null, solange die Seite schläft, fehlt oder ausgefallen ist. */
    internal var web by mutableStateOf<WebView?>(null); private set
    private var loaded = false
    private var front = false
    private var failedAt = -60_000L
    private val speech by lazy { Speech(lifecycleScope, { voice.audible }) { id, what -> run("window.__voice && window.__voice($id, '$what')") } }

    /** Fragt nach der Eltern-PIN; ohne sie bleibt der Elternbereich zu. */
    @Composable protected abstract fun Gate(onClose: () -> Unit, onOpen: () -> Unit)
    /** Nur Tests tauschen das aus. */
    internal var makeWeb: () -> WebView = { WebView(this) }

    override fun ears(ready: (Boolean) -> Unit) = DeviceEars<Unit>(this, emptyMap(), emptySet(), emptyList(), 0f, narrated = false) { german ->
        voiceState = if (german) "ready" else "missing"; ready(german); run("window.__voiceReady && window.__voiceReady()")
    }.also { voice = it }
    private var radio = false
    override fun play(start: Start, store: Store, ears: DeviceEars<Unit>) = Journey(this, start.home.allowance, start.home.over(), start.resume.orEmpty(), SystemClock::uptimeMillis).also { radio = start.home.radio != null }
    override fun store(home: app.meinplayer.spiel.Home) = Store(this, home.file, home.prefs)

    @Composable override fun Page(play: Journey, tv: Boolean, hint: String?) {
        JourneyPage(play, web, hint, ::open)
        if (play.asking) Gate({ play.parents(false) }) { play.parents(true) }
    }

    // --- Stage ---

    override fun run(script: String) { runOnUiThread { if (loaded) web?.evaluateJavascript(script, null) } }
    override fun say(text: String, after: Boolean) { if (!after) speech.stop(); voice.pace(1f); voice.say(text, after) }
    override val speaking get() = voice.speaking

    // --- Die Webansicht ---

    /** Öffnet die Seite, falls sie noch nicht da ist. Fehlt dem Gerät die Webansicht oder wird sie gerade erneuert, wirft Android hier ganz verschiedene Fehler. */
    private fun open() {
        if (web != null || play.trouble != null || play.night) return
        web = try { makeWeb().also(::prepare) } catch (_: RuntimeException) { play.fails(Trouble.MISSING); null } catch (_: LinkageError) { play.fails(Trouble.MISSING); null }
    }

    @SuppressLint("SetJavaScriptEnabled") // Es läuft nur die eigene Seite aus der App.
    private fun prepare(w: WebView) {
        // Ohne das misst die Webansicht ihre Höhe am Inhalt, und eine Seite, die immer so hoch sein will wie ihr Fenster, ist dann null hoch.
        w.layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        w.setBackgroundColor(getColor(R.color.reise_nacht)); w.overScrollMode = View.OVER_SCROLL_NEVER; w.isHapticFeedbackEnabled = false
        // Langes Drücken markierte sonst Text.
        w.isLongClickable = false; w.setOnLongClickListener { true }
        w.settings.apply {
            javaScriptEnabled = true; mediaPlaybackRequiresUserGesture = false; textZoom = 100; setSupportZoom(false)
            domStorageEnabled = false; allowFileAccess = false; allowContentAccess = false; blockNetworkLoads = true; setGeolocationEnabled(false)
        }
        w.webViewClient = Client(); w.addJavascriptInterface(Bridge(), "Android"); w.loadUrl(START)
    }

    private inner class Client : WebViewClient() {
        override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest) = answer(assets, request.url)
        /** Die Seite verlässt sich nie selbst. */
        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest) = true
        override fun onPageFinished(view: WebView, url: String) {
            if (view !== web || loaded) return
            loaded = true
            // Unten links liegt dann der Knopf fürs Radio; die Seite lässt ihm Platz.
            if (radio) run("document.body.classList.add('radio')")
            if (voiceState != "loading") run("window.__voiceReady && window.__voiceReady()")
            if (play.round.isNotEmpty()) run("window.__again && window.__again(JSON.parse(${JSONObject.quote(play.round)}))")
        }
        /** Ohne diese Antwort beendete Android die ganze App. */
        override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
            if (view !== web) return true
            drop()
            // Holt sich das Gerät nur den Speicher zurück, geht die Seite still wieder auf. Geschieht es gleich noch einmal, fragt sie lieber.
            val now = SystemClock.uptimeMillis(); if (detail.didCrash() || now - failedAt < 60_000) play.fails(Trouble.FAILED) else { play.restarts(); if (front) open() }
            failedAt = now
            return true
        }
    }
    private fun drop() { loaded = false; speech.stop(); val w = web ?: return; web = null; (w.parent as? ViewGroup)?.removeView(w); w.removeJavascriptInterface("Android"); w.destroy() }

    /** Alles, was die Seite von der App bekommt. Sie ruft von einem anderen Faden aus. */
    internal inner class Bridge {
        @JavascriptInterface fun load() = store.load().orEmpty()
        @JavascriptInterface fun save(json: String) = store.save(json)
        @JavascriptInterface fun voiceState() = voiceState
        @JavascriptInterface fun more() = play.more
        @JavascriptInterface fun speak(text: String, id: Int, rate: Float) = main { if (!play.night) { voice.pace(if (rate < .9f) .8f else 1f); speech.stop(); voice.say(text.take(1000)); speech.started(id) } }
        /** Kommt die Seite damit erst nach dem Einschlafen, schnitte sie sonst die Gutenacht ab. */
        @JavascriptInterface fun stopSpeaking() = main { if (!play.night) voice.quiet(); speech.stop() }
        /** Bis die Seite fertig geladen ist, weiss sie noch nichts von der Runde, die sie gleich zurückbekommt. */
        @JavascriptInterface fun at(place: String, round: String) = main { if (place == "alt") { drop(); play.fails(Trouble.OLD) } else play.at(place, if (loaded) round else play.round) }
        @JavascriptInterface fun parents() = main { play.askParents() }
        @JavascriptInterface fun leave() = main { play.leave() }
    }
    private fun main(act: () -> Unit) { runOnUiThread { if (!isDestroyed) act() } }

    // --- Die Seite kommt und geht ---

    override fun dispatchTouchEvent(event: MotionEvent): Boolean { if (front && event.actionMasked == MotionEvent.ACTION_DOWN) play.touch(); return super.dispatchTouchEvent(event) }
    /** Mit einer Tastatur bedient man die Seite selbst, nicht den Rahmen. */
    @SuppressLint("RestrictedApi")
    override fun dispatchKeyEvent(event: KeyEvent) = if (event.keyCode in PAGE_KEYS) { if (front) play.touch(); window.superDispatchKeyEvent(event) } else super.dispatchKeyEvent(event)

    override fun onResume() { super.onResume(); if (isFinishing) return; front = true; open(); web?.onResume(); if (!play.night) run(RESUME) }
    override fun onPause() { if (front) { run("window.__pause && window.__pause()"); speech.stop() }; front = false; super.onPause(); web?.onPause() }
    override fun onDestroy() { drop(); super.onDestroy() }

    private companion object { val PAGE_KEYS = setOf(KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER, KeyEvent.KEYCODE_SPACE) }
}
