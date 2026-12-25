package app.sternenreise

import android.annotation.SuppressLint
import android.app.Activity
import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.util.Log
import android.view.View
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.view.WindowManager
import android.webkit.ConsoleMessage
import android.webkit.JavascriptInterface
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import android.window.OnBackInvokedDispatcher
import java.io.ByteArrayInputStream
import java.io.IOException

/**
 * Zeigt das Lernspiel bildschirmfüllend an. Das Spiel selbst ist die Webseite aus den
 * App-Dateien; diese Klasse gibt ihr, was eine Webseite auf dem Tablet nicht hat:
 * die Vorlesestimme des Geräts, einen sicheren Speicher und einen festen Vollbildrahmen.
 */
class MainActivity : Activity() {

    private lateinit var web: WebView
    private lateinit var voice: Voice
    private var pageReady = false

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            window.attributes = window.attributes.apply {
                layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }

        voice = Voice(this) { script -> runJs(script) }

        web = WebView(this)
        web.setBackgroundColor(getColor(R.color.night))
        web.overScrollMode = View.OVER_SCROLL_NEVER
        web.isHapticFeedbackEnabled = false
        web.isLongClickable = false
        web.setOnLongClickListener { true }          // kein Textmarkieren bei langem Druck
        web.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            mediaPlaybackRequiresUserGesture = false // Töne dürfen ohne vorherigen Tipp spielen
            textZoom = 100                           // Schriftgrösse des Systems verschiebt das Layout nicht
            setSupportZoom(false)
            allowFileAccess = false
            allowContentAccess = false
            blockNetworkLoads = true
            setGeolocationEnabled(false)
        }
        web.webViewClient = GameClient()
        web.webChromeClient = object : WebChromeClient() {
            override fun onConsoleMessage(message: ConsoleMessage): Boolean {
                Log.i(TAG, "${message.messageLevel()} ${message.message()} (Zeile ${message.lineNumber()})")
                return true
            }
        }
        web.addJavascriptInterface(Bridge(), "Android")
        setContentView(web)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            onBackInvokedDispatcher.registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_DEFAULT) { backToStart() }
        }

        web.loadUrl(START)
    }

    /** Zurück führt zur Startseite des Spiels, nie aus der App: Die verlässt man mit der Home-Taste. */
    private fun backToStart() = runJs("window.__back && window.__back()")

    // Ab Android 13 kommt Zurück über den oben angemeldeten Rückruf, davor hier.
    @SuppressLint("GestureBackNavigation")
    @Deprecated("Bis Android 12 kommt die Zurück-Taste hier an.")
    override fun onBackPressed() = backToStart()

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) {
            hideSystemBars()
            runJs("window.__appState && window.__appState()")   // etwa nach der Rückfrage zum Fixieren
        }
    }

    private fun hideSystemBars() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            window.setDecorFitsSystemWindows(false)
            window.insetsController?.let {
                it.hide(WindowInsets.Type.systemBars())
                it.systemBarsBehavior = WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            }
        } else {
            @Suppress("DEPRECATION")
            window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or
                View.SYSTEM_UI_FLAG_FULLSCREEN or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
                View.SYSTEM_UI_FLAG_LAYOUT_STABLE or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or
                View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
        }
    }

    override fun onPause() {
        runJs("window.__pause && window.__pause()")
        voice.stop()
        web.onPause()
        super.onPause()
    }

    override fun onResume() {
        super.onResume()
        web.onResume()
        voice.retry()
        runJs("window.__resume && window.__resume()")
    }

    override fun onDestroy() {
        voice.shutdown()
        web.removeJavascriptInterface("Android")
        web.destroy()
        super.onDestroy()
    }

    private fun runJs(script: String) {
        runOnUiThread { if (pageReady && !isDestroyed) web.evaluateJavascript(script, null) }
    }

    private fun isPinnedNow(): Boolean {
        val manager = getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        return manager.lockTaskModeState != ActivityManager.LOCK_TASK_MODE_NONE
    }

    /** Liefert die Spieldateien aus der App und sonst nichts. */
    private inner class GameClient : WebViewClient() {

        override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse {
            val url = request.url
            if (url.host != HOST || url.scheme != "https") return blocked()
            val path = url.path.orEmpty().trimStart('/').ifEmpty { "index.html" }
            if (".." in path) return blocked()
            return try {
                WebResourceResponse(mimeOf(path), if (isText(path)) "utf-8" else null, assets.open(path))
            } catch (missing: IOException) {
                blocked()
            }
        }

        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean =
            request.url.host != HOST            // das Spiel verlässt seine eigene Seite nie

        override fun onPageFinished(view: WebView, url: String) {
            pageReady = true
            // Falls die Stimme schon bereit war, bevor die Seite zuhören konnte.
            if (voice.state != "loading") runJs("window.__voiceReady && window.__voiceReady()")
            if (intent.getBooleanExtra("selftest", false)) runSelfTest()
        }

        /** Fällt die Anzeige aus (zu wenig Speicher, Update), startet das Spiel neu statt abzustürzen. */
        override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
            pageReady = false
            recreate()
            return true
        }

        private fun blocked() = WebResourceResponse("text/plain", "utf-8", 404, "Not Found", emptyMap(), ByteArrayInputStream(ByteArray(0)))

        private fun isText(path: String) = path.endsWith(".html") || path.endsWith(".css") || path.endsWith(".js")

        private fun mimeOf(path: String) = when (path.substringAfterLast('.', "")) {
            "html" -> "text/html"
            "css" -> "text/css"
            "js" -> "text/javascript"
            "ttf" -> "font/ttf"
            "woff2" -> "font/woff2"
            "txt" -> "text/plain"
            else -> "application/octet-stream"
        }
    }

    /** Spielt alle Spiele einmal selbst durch. Nur für den Gerätetest: adb ... --ez selftest true */
    private fun runSelfTest() {
        val script = try {
            assets.open("selftest.js").bufferedReader().use { it.readText() }
        } catch (missing: IOException) {
            Log.e(TAG, "SELFTEST FAIL selftest.js fehlt")
            return
        }
        web.evaluateJavascript(script, null)
    }

    /** Was das Spiel vom Tablet nutzen darf. Jede Methode läuft auf einem Hintergrund-Thread. */
    private inner class Bridge {

        @JavascriptInterface
        fun speak(text: String, id: Int, rate: Float) = voice.speak(text, id, rate)

        @JavascriptInterface
        fun stopSpeaking() = voice.stop()

        /** "ready", "loading" oder "missing" */
        @JavascriptInterface
        fun voiceState(): String = voice.state

        @JavascriptInterface
        fun installVoice() {
            runOnUiThread {
                val install = Intent(TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                val settings = Intent("com.android.settings.TTS_SETTINGS").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                try {
                    startActivity(install)
                } catch (noInstaller: Exception) {
                    try { startActivity(settings) } catch (noSettings: Exception) { Log.w(TAG, "Keine Sprachausgabe-Einstellungen gefunden") }
                }
            }
        }

        @JavascriptInterface
        fun load(): String = prefs().getString(KEY, "") ?: ""

        @JavascriptInterface
        fun save(json: String) {
            if (json.length <= MAX_SAVE) prefs().edit().putString(KEY, json).apply()
        }

        @JavascriptInterface
        fun pin() = runOnUiThread { try { startLockTask() } catch (refused: Exception) { Log.w(TAG, "Fixieren nicht möglich", refused) } }

        @JavascriptInterface
        fun unpin() = runOnUiThread { try { stopLockTask() } catch (refused: Exception) { Log.w(TAG, "Lösen nicht möglich", refused) } }

        @JavascriptInterface
        fun isPinned(): Boolean = isPinnedNow()

        @JavascriptInterface
        fun version(): String = BuildConfig.VERSION_NAME + " (" + BuildConfig.VERSION_CODE + ")"

        /** Ergebniszeile des Gerätetests. */
        @JavascriptInterface
        fun report(line: String) {
            Log.i(TAG, "SELFTEST " + line.take(4000))
        }

        private fun prefs() = getSharedPreferences("spielstand", Context.MODE_PRIVATE)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (pageReady && intent.getBooleanExtra("selftest", false)) runSelfTest()
    }

    private companion object {
        const val TAG = "Sternenreise"
        const val HOST = "sternenreise.invalid"
        const val START = "https://$HOST/index.html"
        const val KEY = "store"
        const val MAX_SAVE = 200_000
    }
}
