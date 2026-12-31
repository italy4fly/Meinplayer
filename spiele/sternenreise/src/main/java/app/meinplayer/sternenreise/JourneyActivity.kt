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
import org.json.JSONException
import org.json.JSONObject
import kotlin.concurrent.thread

/** Die Sternenreise als eigene Seite. Die Webansicht entsteht erst hier, die App selbst merkt davon nichts. */
abstract class JourneyActivity : GameActivity<Journey, Store, Unit>(), Stage {
    private lateinit var voice: DeviceEars<Unit>
    /** Welche Aufnahmen jede Übung braucht. Wer sie liest, entscheidet sich nur hier. */
    private val keys by lazy { assets.open(SCRIPT).bufferedReader().use { journeyKeys(it.readLines()) } }
    private var greeted = false
    private var hinted = false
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

    override fun ears(ready: (Boolean) -> Unit) = DeviceEars<Unit>(this, emptyMap(), emptySet(), emptyList(), 0f, both = true) {
        // Buchstaben liest immer das Gerät, darum braucht es hier beide Stimmen. Jede meldet sich, sobald sie bereit ist.
        if (!greeted && state(FRAME) == "ready") { greeted = true; ready(true) }
        if (!hinted && voice.settled && voice.device == false) { hinted = true; ready(false) }
        run("window.__voiceReady && window.__voiceReady()")
    }.also { voice = it; thread(name = "sätze") { keys } }

    /** Ob die Erzählerin diese Übung liest: nur, wenn sie alles davon aufgenommen hat. */
    private fun narrates(group: String) = keys[group]?.let { voice.recorded(it) } == true && !store.slow
    /** Ob in dieser Übung gesprochen werden kann: „loading“, „ready“ oder „missing“. */
    private fun state(group: String) = if (!voice.settled) "loading" else if (narrates(group)) "ready" else when (voice.device) { null -> "loading"; true -> "ready"; false -> "missing" }
    /** Der Abend kündigt sich mit der Stimme der laufenden Übung an. Die Runde kommt von der Seite; ohne Runde ist man nicht in einer Übung. */
    private fun group() = if (play.night || play.round.isEmpty()) FRAME else try { JSONObject(play.round).optString("id") } catch (_: JSONException) { FRAME }
    private var radio: app.meinplayer.spiel.Radio? = null
    override fun play(start: Start, store: Store, ears: DeviceEars<Unit>) = Journey(this, start.home.allowance, start.home.over(), start.resume ?: store.round, SystemClock::uptimeMillis).also { radio = start.home.radio }
    override fun store(home: app.meinplayer.spiel.Home) = Store(this, home.file, home.prefs)

    @Composable override fun Page(play: Journey, tv: Boolean, hint: String?) {
        JourneyPage(play, web, hint, ::open)
        if (play.asking) Gate({ play.parents(false) }) { play.parents(true) }
    }

    // --- Stage ---

    override fun run(script: String) { runOnUiThread { if (loaded) web?.evaluateJavascript(script, null) } }
    override fun say(text: String, after: Boolean) { if (after) run("window.__longer && window.__longer()") else speech.stop(); val group = group(); voice.pace(1f); voice.say(text, after) { text.takeIf { narrates(group) } } }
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
            radio?.let { run("document.body.classList.add('radio'${if (it.dial.value != null) ", 'sender'" else ""})") }
            run("window.__voiceReady && window.__voiceReady()")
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
        /** Fragt nur die Seite allein, bevor der Rahmen da ist. Dann soll sie noch schweigen, sonst spräche sie ohne ihn. */
        @JavascriptInterface fun voiceState() = "loading"
        @JavascriptInterface fun voice(group: String) = state(group)
        @JavascriptInterface fun more() = play.more
        /**
         * @param told wie die Erzählerin diesen Text sagt
         * @return wie viele Millisekunden sie braucht, 0, wenn ihn das Gerät liest
         */
        @JavascriptInterface fun read(text: String, told: String, group: String, id: Int): Int {
            val ms = if (narrates(group)) voice.millis(told) else null
            // Alles ist aufgenommen, und doch fehlt ein Satz: Das wäre ein Fehler in stimme.txt. Dann spricht einmal das Gerät, und das Kind bleibt nicht stehen.
            main { if (!play.night) { voice.pace(if (store.slow) .8f else 1f); speech.stop(); voice.say(text.take(1000)) { told.takeIf { ms != null } }; speech.started(id) } }
            return ms ?: 0
        }
        /** Kommt die Seite damit erst nach dem Einschlafen, schnitte sie sonst die Gutenacht ab. */
        @JavascriptInterface fun stopSpeaking() = main { if (!play.night) voice.quiet(); speech.stop() }
        /** Bis die Seite fertig geladen ist, weiss sie noch nichts von der Runde, die sie gleich zurückbekommt. */
        @JavascriptInterface fun at(place: String, round: String) = main { if (place == "alt") { drop(); play.fails(Trouble.OLD) } else { play.at(place, if (loaded) round else play.round); store.round = play.round } }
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
