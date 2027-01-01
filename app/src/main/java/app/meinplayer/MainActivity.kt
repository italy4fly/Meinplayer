package app.meinplayer

import android.Manifest
import android.app.PendingIntent
import android.app.PictureInPictureParams
import android.app.RemoteAction
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Rect
import android.graphics.drawable.Icon
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.os.SystemClock
import android.provider.Settings
import android.util.Rational
import android.view.KeyEvent
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.app.PictureInPictureModeChangedInfo
import androidx.core.content.ContextCompat
import androidx.core.util.Consumer
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import app.meinplayer.downloads.DownloadKeeper
import app.meinplayer.playback.Status
import app.meinplayer.ui.BehindFoldGlass
import app.meinplayer.ui.FoldGlass
import app.meinplayer.ui.IntroFilm
import app.meinplayer.ui.MeinPlayerTheme
import app.meinplayer.ui.NavViewModel
import app.meinplayer.ui.Root
import app.meinplayer.ui.Screen
import app.meinplayer.ui.WithIntro
import app.meinplayer.ui.firstOrder
import app.meinplayer.ui.WhoAsks
import app.meinplayer.ui.introFor
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import app.meinplayer.core.TvKey
import kotlinx.coroutines.launch
import java.lang.ref.WeakReference

/** FragmentActivity, weil der Geräte-Auswahldialog von Google Cast ein Fragment ist. */
class MainActivity : FragmentActivity() {
    private var inPip by mutableStateOf(false)
    private val player get() = graph.player
    private val nav: NavViewModel by viewModels()
    private val asks: WhoAsks by viewModels()
    private var leftAt = 0L

    /** Listen und Detailseiten haben quer auf einem Handy keinen Platz. Tablets dürfen sich drehen. */
    private val resting get() = resting(resources.configuration)
    private fun resting(on: Configuration) = if (on.smallestScreenWidthDp < 600) ActivityInfo.SCREEN_ORIENTATION_PORTRAIT else ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED

    /** Tablet oder aufgeklappt: Da passt jedes Bild auch ohne Drehen. */
    private val large get() = resources.configuration.smallestScreenWidthDp >= 600
    private var wasLarge = false
    private var folded = false
    /** Videos gehören quer, ausser es ist genug Platz da. Wer mitten im Schauen zuklappt, hält das Handy hochkant und dreht es selbst. */
    private val cinema get() = if (BuildConfig.V4 && large || folded) ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED else ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE

    /** Läuft gerade ein Bild auf dem Handy, das Vollbild und Bild-im-Bild rechtfertigt? */
    private var watching = false
    /** Dasselbe, aber auch klein in einer Ecke der App. Dann bleibt der Bildschirm an, Ausrichtung und Leisten gehören den Seiten. */
    private var picture = false
    private var active = false

    private val notifications = registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (graph.remote && !onlyHome()) return
        // Die App ist immer dunkel, also auch bei hellem Systemthema helle Symbole in der Statusleiste.
        SystemBarStyle.dark(Color.TRANSPARENT).let { enableEdgeToEdge(it, it) }
        if (player.state.value.item == null || !player.expanded.value) requestedOrientation = resting
        wasLarge = large
        // Nach einem Neuaufbau käme derselbe Tipp ein zweites Mal an.
        if (savedInstanceState == null) reminded(intent)
        if (PLAYS_HERE) { ContextCompat.registerReceiver(this, pipPress, IntentFilter(PIP), ContextCompat.RECEIVER_NOT_EXPORTED); listening = true }
        val intro = introFor(graph, savedInstanceState)
        setContent { MeinPlayerTheme { WithIntro(intro, { IntroFilm(intro, it) }) { BehindFoldGlass(inPip) { Root(inPip) } } } }

        addOnPictureInPictureModeChangedListener(Consumer<PictureInPictureModeChangedInfo> { info ->
            inPip = info.isInPictureInPictureMode
            player.inPip = inPip
            // Im kleinen Bild hat der Hinweis keinen Platz: Solange steht er bei den Benachrichtigungen.
            if (PLAYS_HERE) if (inPip) graph.reminders.leave() else if (lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) graph.reminders.back()
            // Bild-im-Bild weggewischt: Die Activity ist dann nur noch "erstellt".
            // Hier gilt in der App noch die Grösse des kleinen Fensters. Danach fragte niemand mehr, und ein Tablet bliebe hochkant stecken.
            if (!inPip && !watching) requestedOrientation = resting(info.newConfig)
            if (inPip && Build.VERSION.SDK_INT < 31) tellPip()
            if (!inPip && !lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED) && !player.state.value.casting) player.stop()
        })

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                if (!graph.remote) launch {
                    combine(player.state, player.expanded, player.docked) { s, expanded, docked ->
                        val here = s.item != null && !s.casting
                        Triple(here && expanded, here && (expanded || docked), s.status == Status.PLAYING || s.status == Status.LOADING)
                    }.distinctUntilChanged().collect { (watching, picture, active) -> onWatching(watching, picture, active) }
                }
                if (PLAYS_HERE) launch { player.state.map { s -> s.item?.key to s.canSeek }.distinctUntilChanged().collect { tellPip() } }
                // Den Katalog neu zu laden kostet Kraft: Das wartet, bis niemand mehr schaut.
                launch { combine(player.state, player.expanded, player.docked) { _, _, _ -> busy() }.distinctUntilChanged().drop(1).collect { if (!it) graph.repository.refreshIfStale() } }
                launch {
                    // Erst fragen, wenn es einen Sinn ergibt: für die Steuerung in der Benachrichtigung beim Übertragen.
                    graph.cast.device.filterNotNull().first()
                    if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED)
                        notifications.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
            }
        }
    }

    /**
     * Android führt den Startbildschirm in einem eigenen Stapel. Öffnet jemand die App anders (Benachrichtigung, Installation),
     * gäbe es sie zweimal – mit zwei verschiedenen Ständen. Hier bleibt immer nur die eine übrig.
     */
    private fun onlyHome(): Boolean {
        if (intent.hasCategory(Intent.CATEGORY_HOME)) {
            shown?.get()?.takeIf { it !== this && !it.isFinishing && !it.isDestroyed }?.finishAndRemoveTask()
        } else if (HomeRole.held(this)) {
            startActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            finishAndRemoveTask()
            return false
        }
        shown = WeakReference(this)
        return true
    }

    private companion object {
        var shown: WeakReference<MainActivity>? = null
        var started = 0
        const val PIP = "app.meinplayer.BILD_IM_BILD"
    }

    /** Auf diesem Gerät läuft gerade ein Bild. */
    private fun busy() = (player.expanded.value || player.docked.value) && player.state.value.let { it.item != null && !it.casting }

    private fun onWatching(now: Boolean, picture: Boolean, active: Boolean) {
        val before = watching
        val gone = this.picture && !picture
        watching = now; this.picture = picture; this.active = active
        if (picture && active) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        if (Build.VERSION.SDK_INT >= 31 && canPip) setPictureInPictureParams(pipParams().setAutoEnterEnabled(picture && active).build()) else tellPip()
        // Zu Ende (Schlummer-Timer, Übertragen): kein leeres Fensterchen stehen lassen.
        if (gone && inPip && !moveTaskToBack(true)) finish()
        if (now == before) return
        if (!now) folded = false
        if (!inPip) requestedOrientation = if (now) cinema else resting
        showSystemBars(!now)
        if (!now) resetBrightness()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        if (PLAYS_HERE && !isInPictureInPictureMode) turned()
    }

    /** Auf- oder zugeklappt, oder ein Tablet teilt seinen Bildschirm nicht mehr mit einer zweiten App: Jetzt gilt eine andere Ausrichtung. Beim Klappen läuft der Film dort weiter. */
    private fun turned() {
        if (large == wasLarge) return
        wasLarge = large
        folded = BuildConfig.HINGE && watching && !large
        requestedOrientation = if (watching) cinema else resting
        if (!BuildConfig.HINGE) return
        // Android hält die App beim Wechsel des Bildschirms manchmal kurz an.
        turnedAt = SystemClock.elapsedRealtime()
        resumeFilm()
    }

    private var turnedAt = 0L

    /** Je nach Gerät kommt der neue Bildschirm vor, während oder nach dem Anhalten. */
    private fun resumeFilm() {
        if (leftAt > 0 && SystemClock.elapsedRealtime() - leftAt < 30_000 && turnedAt > leftAt - 3_000) player.resumeAfterFold()
    }

    override fun onUserInteraction() { super.onUserInteraction(); graph.player.still.active() }

    override fun onStart() {
        super.onStart()
        started++
        if (graph.remote) {
            SmartHome.back(this)
            graph.cast.discover(true)
            // Wer die Fernbedienung nach einer Weile wieder in die Hand nimmt, will Tasten sehen und nicht die Liste von gestern.
            if (leftAt > 0 && SystemClock.elapsedRealtime() - leftAt > 120_000) nav.home(graph)
        }
        // Fragt die App erst, wer schaut, wartet auch ein Sender auf die Antwort.
        asks.opened(graph)
        if (!asks.open) player.onForeground()
        if (PLAYS_HERE) turned()
        if (BuildConfig.HINGE) resumeFilm()
        if (!busy()) graph.repository.refreshIfStale()
        graph.sync.start()
        // Jetzt ist die App zu sehen: Falls Android den Dienst vorhin nicht erlaubt hat, darf er nun starten.
        if (graph.remote) Vermittler.tend(this)
        // Nur solange die App zu sehen ist, darf sie einen längeren Download anmelden.
        graph.keeper?.opened()
        graph.finder?.visible?.value = true
        // Erst wenn die App als sichtbar gilt: Klingelte es dazwischen, stünde der Hinweis sonst nur bei den Benachrichtigungen.
        if (PLAYS_HERE && !isInPictureInPictureMode) graph.reminders.back()
    }

    override fun onStop() {
        super.onStop()
        // Kurz gibt es zwei davon (siehe onlyHome): Die alte darf der neuen nichts abstellen.
        val last = --started == 0
        if (graph.remote && last) { graph.cast.discover(false); graph.buttons.rest() }
        leftAt = SystemClock.elapsedRealtime()
        asks.left()
        // Zum Wechseln des Bildschirms hält Android die App manchmal kurz an. Zugeklappt und eingesteckt geht dagegen der Bildschirm aus.
        val folding = BuildConfig.HINGE && !isFinishing && !isInPictureInPictureMode && getSystemService(PowerManager::class.java).isInteractive &&
            (FoldGlass.active || turnedAt > 0 && leftAt - turnedAt < 3_000)
        player.onBackground(folding) // im Bild-im-Bild kommt onStop erst, wenn der Bildschirm ausgeht
        graph.user.flush()
        if (last) { graph.sync.stop(); graph.keeper?.left(); graph.finder?.visible?.value = false }
        // Danach: Was jetzt noch fällig wird, geht gleich zu den Benachrichtigungen, statt in einer unsichtbaren App zu stehen.
        if (last && PLAYS_HERE) graph.reminders.leave()
    }

    /** Home-Taste, wenn die App der Startbildschirm ist: zurück zu den Tasten. */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (graph.remote && intent.hasCategory(Intent.CATEGORY_HOME)) nav.home(graph)
        reminded(intent)
    }

    /** Eine Erinnerung wurde angetippt. Wer die App später aus der Übersicht holt, bekommt denselben Auftrag noch einmal, meint aber nur die App. */
    private fun reminded(intent: Intent) {
        if (PLAYS_HERE && intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY == 0) intent.getStringExtra(Reminders.EXTRA)?.let(graph.reminders::tapped)
        // Dasselbe bei der Meldung vom Laden: Sie führt zu den Downloads. Wer gerade schaut, soll dabei bleiben.
        if (graph.downloads != null && intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY == 0 && intent.getBooleanExtra(DownloadKeeper.OPEN, false) && !player.expanded.value && nav.stack.lastOrNull() != Screen.Downloads) nav.open(Screen.Downloads)
    }

    /** Damit sich das Handy melden darf, wenn etwas fertig geladen ist. */
    internal fun askToNotify() {
        if (Build.VERSION.SDK_INT >= 33 && firstOrder(this) && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) notifications.launch(Manifest.permission.POST_NOTIFICATIONS)
    }

    // ---- Bild im Bild ----

    val canPip get() = packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)
    private fun pipParams() = PictureInPictureParams.Builder().setAspectRatio(Rational(16, 9)).apply {
        if (!PLAYS_HERE) return@apply
        // Android lehnt sehr breite und sehr hohe Fenster ab.
        setAspectRatio(Rational((shape.coerceIn(0.42f, 2.38f) * 1000).toInt(), 1000))
        // Das Fenster wächst genau aus dem Bild heraus, ob es gross war oder klein in seiner Ecke.
        frame?.let { setSourceRectHint(it) }
        if (Build.VERSION.SDK_INT >= 31) setSeamlessResizeEnabled(true)
        setActions(pipButtons())
    }

    private var frame: Rect? = null
    private var shape = 16f / 9

    /** Der Player sagt, wo das Bild steht und wie breit es ist. */
    internal fun frame(at: androidx.compose.ui.geometry.Rect, shape: Float) {
        if (at.isEmpty) return
        frame = Rect(at.left.toInt(), at.top.toInt(), at.right.toInt(), at.bottom.toInt()); this.shape = shape
        tellPip()
    }
    /** Bis Android 11 zählt es nur, solange das kleine Fenster offen ist: Sonst bliebe dort nach „Pause“ der Knopf „Pause“ stehen, und es ginge nicht mehr weiter. */
    private fun tellPip() {
        if (!PLAYS_HERE || !canPip || !picture) return
        if (Build.VERSION.SDK_INT >= 31) setPictureInPictureParams(pipParams().setAutoEnterEnabled(active).build())
        else if (isInPictureInPictureMode) setPictureInPictureParams(pipParams().build())
    }

    /** Drei Knöpfe erlaubt Android: Pause in der Mitte, daneben die Sender oder bei Filmen ein Sprung. */
    private fun pipButtons(): List<RemoteAction> {
        val live = player.state.value.item?.isLive == true
        fun button(what: String, icon: Int, words: String, on: Boolean = true) = RemoteAction(
            Icon.createWithResource(this, icon), words, words,
            PendingIntent.getBroadcast(this, what.hashCode(), Intent(PIP).setPackage(packageName).putExtra("was", what), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT),
        ).apply { isEnabled = on }
        val seek = player.state.value.canSeek
        return listOf(
            if (live) button("zurueck", R.drawable.ic_previous, "Voriger Sender", player.canStep(-1)) else button("minus", R.drawable.ic_replay10, "10 Sekunden zurück", seek),
            if (active) button("pause", R.drawable.ic_pause, "Pause") else button("weiter", R.drawable.ic_play, "Abspielen"),
            if (live) button("vor", R.drawable.ic_next, "Nächster Sender", player.canStep(1)) else button("plus", R.drawable.ic_forward10, "10 Sekunden vor", seek),
        )
    }

    private val pipPress = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            // Kurz gibt es zwei davon (siehe onlyHome): Nur die im kleinen Fenster hört zu, sonst schaltete ein Tipp zweimal um.
            if (!isInPictureInPictureMode) return
            when (intent.getStringExtra("was")) {
                "zurueck" -> player.step(-1)
                "vor" -> player.step(1)
                "minus" -> player.seekBy(-10_000)
                "plus" -> player.seekBy(10_000)
                "pause" -> player.pause()
                "weiter" -> player.togglePlay()
            }
        }
    }

    /** @return false, wenn es jemand im System abgeschaltet hat */
    fun enterPip(): Boolean = try { enterPictureInPictureMode(pipParams().build()) } catch (_: IllegalStateException) { false }

    /** Zurück auf der Startseite verlässt die App. Läuft das kleine Bild noch, geht es als Bild im Bild mit, sonst endet es wie immer im Hintergrund. */
    fun leaveWatching() { if (!(picture && active && canPip && enterPip())) moveTaskToBack(true) }

    override fun onDestroy() {
        if (listening) unregisterReceiver(pipPress)
        super.onDestroy()
    }
    private var listening = false

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if (Build.VERSION.SDK_INT < 31 && picture && canPip && player.state.value.status == Status.PLAYING) enterPip()
    }

    // ---- Bildschirm ----

    fun toggleOrientation() {
        requestedOrientation = if (resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE)
            ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT else ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
    }

    fun showSystemBars(show: Boolean) {
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        if (show) controller.show(WindowInsetsCompat.Type.systemBars()) else controller.hide(WindowInsetsCompat.Type.systemBars())
    }

    /** Helligkeit nur für dieses Fenster, 0..1. */
    var brightness: Float
        get() = window.attributes.screenBrightness.takeIf { it >= 0 }
            ?: (Settings.System.getInt(contentResolver, Settings.System.SCREEN_BRIGHTNESS, 128) / 255f)
        set(value) { window.attributes = window.attributes.apply { screenBrightness = value.coerceIn(0.01f, 1f) } }

    private fun resetBrightness() {
        window.attributes = window.attributes.apply { screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE }
    }

    /** Die Lautstärketasten regeln beim Übertragen den Fernseher. */
    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        val step = volumeStep(keyCode) ?: return super.onKeyDown(keyCode, event)
        // Gehalten kommt die Taste zwanzigmal pro Sekunde: Der Fernseher wäre im Nu auf voller Lautstärke.
        val now = SystemClock.elapsedRealtime()
        if ((event?.repeatCount ?: 0) > 0 && now - steppedAt < 130) return true
        steppedAt = now
        if (graph.remote && graph.buttons.control != null) {
            graph.buttons.press(if (step > 0) TvKey.VOLUME_UP else TvKey.VOLUME_DOWN)
            if (graph.cast.device.value != null) graph.cast.follow(step)
        }
        else if (graph.cast.device.value != null) graph.cast.louder(step)
        else if (event?.repeatCount == 0) Toast.makeText(this, "Die Lautstärke geht, sobald auf dem Fernseher etwas läuft.", Toast.LENGTH_SHORT).show()
        return true
    }

    override fun onKeyUp(keyCode: Int, event: KeyEvent?): Boolean = volumeStep(keyCode) != null || super.onKeyUp(keyCode, event)

    private var steppedAt = 0L

    private fun volumeStep(keyCode: Int): Float? = when {
        graph.cast.device.value == null && !graph.remote -> null
        keyCode == KeyEvent.KEYCODE_VOLUME_UP -> 0.04f
        keyCode == KeyEvent.KEYCODE_VOLUME_DOWN -> -0.04f
        else -> null
    }
}
