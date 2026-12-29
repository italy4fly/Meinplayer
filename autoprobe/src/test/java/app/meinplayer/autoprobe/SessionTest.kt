package app.meinplayer.autoprobe

import android.app.ActivityOptions
import android.os.Looper
import android.view.MotionEvent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDisplayManager
import java.time.Duration

class FakeFilm : Film {
    override var playing by mutableStateOf(false)
    override var positionMs = 0L
    override val size = "1280 × 720"
    override var dropped = 0
    var open = false
    var starts = 0
    override fun open(positionMs: Long) { open = true; this.positionMs = positionMs; play() }
    override fun play() { playing = true; starts++ }
    override fun pause() { playing = false }
    override fun seekTo(positionMs: Long) { this.positionMs = positionMs }
    override fun close() { open = false; playing = false }
}

class FakeSpeed(var allowed: Boolean = true) : SpeedSource {
    var heard: ((Float) -> Unit)? = null
    override fun start(onKmh: (Float) -> Unit) = allowed.also { if (it) heard = onKmh }
    override fun stop() { heard = null }
}

/** Die echte Auto-Seite mit erfundenem Film, erfundenem Tempo und eigener Uhr. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w1548dp-h583dp-mdpi")
class SessionTest {
    private val app = ApplicationProvider.getApplicationContext<ProbeApp>()
    private val film = FakeFilm()
    private val gps = FakeSpeed()
    private var now = 1_000_000L
    private val log get() = app.store.events.map { it.text }

    @Before fun fakes() { app.film = { _, _, _ -> film }; app.speed = { gps }; app.clock = { now } }
    private fun idle(ms: Long = 1_000) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))
    /** Wie Android Auto: Die Seite wird auf einer zweiten Anzeige geöffnet. */
    private val display by lazy { ShadowDisplayManager.addDisplay("w1548dp-h583dp-mdpi") }
    private fun car(on: Int = display) = Robolectric.buildActivity(CarActivity::class.java, null, ActivityOptions.makeBasic().setLaunchDisplayId(on).toBundle()).setup().also { idle() }
    private fun drive(kmh: Float, seconds: Int) = repeat(seconds) { now += 1_000; gps.heard!!(kmh) }

    @Test fun nothingStartsWithoutATap() { val s = car().get().session; idle(60_000); assertEquals(Page.START, s.page); assertEquals(0, film.starts); assertNull(s.resumeMs) }

    @Test fun pausingStopsAtOnceAndNeverResumes() {
        val c = car(); val s = c.get().session
        s.start(); film.positionMs = 42_300; assertTrue(film.playing)
        c.pause(); assertFalse("Schon onPause hält an", film.playing); assertFalse(film.open)
        c.stop(); assertNull("GPS ruht ohne sichtbare Seite", gps.heard)
        c.restart().start().resume(); idle(60_000)
        assertEquals(1, film.starts); assertEquals(Page.START, s.page); assertEquals("0:42", clockText(s.resumeMs!!))
        s.start(); assertEquals(42_300, film.positionMs); assertTrue(film.playing)
        assertTrue(log.any { "Angehalten bei 0:42: Seite nicht mehr im Vordergrund" in it })
    }

    @Test fun positionSurvivesAFreshStart() {
        val c = car(); c.get().session.start(); film.positionMs = 61_000; c.pause().stop().destroy()
        assertEquals(61_000, Store(app).positionMs); assertEquals(log, Store(app).events.map { it.text })
        val s = car().get().session; assertEquals(61_000L, s.resumeMs); s.start(fromBeginning = true); assertEquals(0, film.positionMs)
    }

    @Test fun rollingClosesTheFilmUntilStillAndTapped() {
        val s = car().get().session
        s.start(); film.positionMs = 30_000; drive(0f, 3); assertTrue(film.playing)
        drive(12f, 1); assertEquals(Page.LOCKED, s.page); assertFalse(film.open)
        s.start(); s.toggle(); s.unlock(); assertEquals(Page.LOCKED, s.page); assertEquals(1, film.starts)
        drive(0f, 6); idle(); assertEquals("Stehen allein genügt nicht", Page.LOCKED, s.page)
        s.unlock(); assertEquals(Page.START, s.page); assertEquals("Auch danach läuft nichts von selbst", 1, film.starts); assertEquals(30_000L, s.resumeMs)
    }

    @Test fun closingAndOpeningDoesNotLiftTheLock() {
        val c = car(); drive(20f, 1); c.pause().stop().destroy()
        val s = car().get().session; assertEquals(Page.LOCKED, s.page)
        now += 20 * 60_000; assertEquals(Page.START, car().get().session.page)
    }

    @Test fun withoutPermissionItSaysSoAndNoticesALaterYes() {
        gps.allowed = false; val a = car().get(); assertTrue("GPS nicht erlaubt" in a.info.lock)
        a.session.start(); assertTrue("Ohne GPS gilt die Sperre von Android Auto", film.playing)
        gps.allowed = true; idle(); assertTrue("kein GPS-Signal" in a.info.lock)
        drive(0f, 1); idle(); assertEquals("Android Auto und GPS", a.info.lock)
    }

    @Test fun removedDisplayStopsTheFilm() {
        val a = car().get(); a.session.start(); assertTrue(film.playing)
        ShadowDisplayManager.removeDisplay(display); idle()
        assertFalse(film.playing); assertEquals(Page.START, a.session.page); assertTrue(log.any { "Die Anzeige ist weg" in it })
    }

    /** Nach dem Trennen kann Android die Seite aufs Handy schieben, und dort sperrt Android Auto beim Fahren nichts. */
    @Test fun neverPlaysOnThePhoneItself() {
        val s = car(android.view.Display.DEFAULT_DISPLAY).get().session
        assertFalse(s.inCar); assertNull("Kein GPS am Handy", gps.heard); s.start(); s.start(otherPicture = true); assertEquals(Page.START, s.page); assertEquals(0, film.starts)
        s.placed(true); s.start(); assertTrue(film.playing)
    }

    @Test fun movingToThePhoneStopsTheFilm() {
        val a = car().get(); assertTrue(a.session.inCar); a.session.start()
        // Als hätte Android die Seite verschoben: Die gemerkte Anzeige stimmt nicht mehr, der Takt bemerkt es.
        CarActivity::class.java.getDeclaredField("shownOn").apply { isAccessible = true }.setInt(a, 99); idle()
        assertFalse(film.playing); assertEquals(Page.START, a.session.page); assertTrue(log.any { "andere Anzeige" in it })
    }

    @Test fun otherPictureStartsAtTheSamePlace() {
        val s = car().get().session; s.start(); film.positionMs = 20_000; s.interrupt("Test"); s.start(otherPicture = true)
        assertTrue(s.texture); assertEquals(20_000, film.positionMs); assertTrue(log.any { "Bildart 2" in it })
    }

    /** Der echte Film mit dem echten Player: Datei gefunden, gelesen und genau so lang, wie der Rest der App glaubt. */
    @Test fun realFilmOpensAndLastsAsLongAsPromised() {
        val heard = mutableListOf<String>(); val exo = ExoFilm(app, heard::add) { heard += it }; exo.open(42_000)
        repeat(200) { if (exo.player?.let { it.duration > 0 && !it.currentTracks.isEmpty } != true) { Thread.sleep(20); idle(20) } }
        assertEquals(heard.toString(), Session.FILM_MS.toDouble(), exo.player!!.duration.toDouble(), 100.0)
        assertEquals(listOf("audio/mp4a-latm", "video/avc"), exo.player!!.currentTracks.groups.map { it.getTrackFormat(0).sampleMimeType!! }.sorted())
        exo.close()
    }

    @Test fun foldingTurningAndDarkModeKeepTheSamePage() {
        val c = car(); val a = c.get(); a.session.start()
        for (q in listOf("+land", "+night", "+w1200dp-h500dp", "+hdpi")) { org.robolectric.RuntimeEnvironment.setQualifiers(q); c.configurationChange(app.resources.configuration); idle() }
        assertTrue("Nicht neu aufgebaut", a === c.get()); assertTrue(film.playing); assertEquals(1, film.starts)
        assertTrue(log.any { "Anzeige geändert" in it })
    }

    @Test fun phonePagePlaysAndMeasuresNothing() {
        val c = Robolectric.buildActivity(PhoneActivity::class.java).setup(); idle()
        c.configurationChange(app.resources.configuration).pause().stop().destroy(); idle()
        assertEquals(0, film.starts); assertNull(gps.heard); assertTrue(log.isEmpty())
    }

    @Test fun touchIsNoticedOnce() {
        val a = car().get(); assertFalse(a.info.touched)
        repeat(3) { a.dispatchTouchEvent(MotionEvent.obtain(0, 0, MotionEvent.ACTION_DOWN, 5f, 5f, 0)) }
        assertTrue(a.info.touched); assertEquals(1, log.count { it == "Berührung angekommen" })
    }

    /** Der echte ExoPlayer: Verliert er den Ton nur kurz, darf er danach nicht von selbst weiterspielen. */
    @Test fun audioFocusLossNeverResumesByItself() {
        val heard = mutableListOf<String>(); val exo = ExoFilm(app, heard::add) { heard += it }
        exo.open(0); idle(); val player = exo.player!!; assertTrue(player.playWhenReady)
        // Den Ton holt sich ExoPlayer auf einem eigenen Faden, darum mit echter Geduld warten.
        fun until(what: () -> Boolean) { repeat(200) { if (what()) return; Thread.sleep(20); idle(20) }; error("Nie eingetreten") }
        val audio = shadowOf(app.getSystemService(android.media.AudioManager::class.java))
        until { audio.lastAudioFocusRequest != null }
        val focus = audio.lastAudioFocusRequest.audioFocusRequest?.let { android.media.AudioFocusRequest::class.java.getMethod("getOnAudioFocusChangeListener").invoke(it) as android.media.AudioManager.OnAudioFocusChangeListener } ?: audio.lastAudioFocusRequest.listener
        focus.onAudioFocusChange(android.media.AudioManager.AUDIOFOCUS_LOSS_TRANSIENT); until { !player.playWhenReady }
        focus.onAudioFocusChange(android.media.AudioManager.AUDIOFOCUS_GAIN); repeat(20) { Thread.sleep(20); idle() }
        assertFalse(player.playWhenReady); assertFalse(exo.playing); assertTrue(heard.toString(), heard.any { "Ton" in it })
        assertEquals(Player.REPEAT_MODE_ONE, player.repeatMode); assertEquals(C.USAGE_MEDIA, player.audioAttributes.usage)
        exo.close(); assertNull(exo.player)
    }

    @Test fun reportHasNoPlaceNoSpeedNoSerial() {
        val s = car().get().session; s.start(); drive(47f, 1)
        val text = app.store.report(); assertTrue("GPS-Sperre" in text)
        for (bad in listOf("47", "km/h", android.os.Build.MODEL, android.os.Build.FINGERPRINT)) assertFalse("$bad im Bericht", bad in text)
    }
}
