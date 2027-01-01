package app.meinplayer

import androidx.compose.ui.test.performTouchInput
import android.app.role.RoleManager
import android.content.Intent
import android.view.KeyEvent
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.performScrollToKey
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import app.meinplayer.data.Keys
import app.meinplayer.data.Progress
import app.meinplayer.data.Tv
import app.meinplayer.playback.CastState
import app.meinplayer.playback.Playable
import app.meinplayer.playback.RemoteMedia
import app.meinplayer.playback.Status
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Die App als Fernbedienung. Bildschirm wie beim Pixel 4 abzüglich Status- und Navigationsleiste. */
@Config(sdk = [33], qualifiers = "w393dp-h781dp-440dpi")
class RemoteTest : AppRobot() {
    override val remote = true
    private val tv = Tv("id-1", "Wohnzimmer TV", "Chromecast")
    private val bedroom = Tv("id-2", "Schlafzimmer", "Google TV Streamer")
    private val state get() = graph.player.state.value

    private fun press(label: String) = ui.onAllNodesWithContentDescription(label).onFirst().performClick()
    private fun setUp() {
        enterCredentials()
        waitFor("Welcher Fernseher?")
        ui.runOnUiThread { cast.found.value = listOf(tv, bedroom) }
        waitFor("Schlafzimmer")
        tap("Wohnzimmer TV")
        waitFor("Kein Samsung-Fernseher gefunden")
        ui.onNodeWithText("Später").performScrollTo().performClick()
        waitFor("Immer gleich da")
        ui.onNodeWithText("Später").performScrollTo().performClick()
        waitFor("Bereit")
        ui.waitUntil(10_000) { graph.repository.library.value?.isEmpty == false }
        waitFor("schaltet Das Erste ein")
    }
    private fun play() = ui.runOnUiThread { cast.connect(); cast.state.value = CastState(Status.PLAYING, 60_000, 0) }
    private fun loaded() = (cast.loads.last().item as Playable.Live).channel.name

    @Test fun firstStart() {
        enterCredentials()
        waitFor("Welcher Fernseher?")
        assertTrue("Sucht von selbst", cast.searching)
        ui.runOnUiThread { cast.found.value = listOf(tv, bedroom, Tv("id-3", "Küche", "Google Home Mini", audioOnly = true)) }
        waitFor("Lautsprecher, nur Ton")
        shot("r01-fernseher-waehlen")
        tap("Wohnzimmer TV")
        waitFor("Kein Samsung-Fernseher gefunden")
        tap("Später")
        waitFor("Immer gleich da")
        shot("r02-automatisch")
        tap("Später")
        waitFor("schaltet Das Erste ein")
        shot("r03-bereit")
        assertEquals(tv, graph.user.family.value.tv)
        assertTrue("Einschalten allein verbindet nicht", cast.selected.isEmpty())
    }

    @Test fun selectingAStreamSendsItStraightToTheTv() {
        setUp()
        tap("Live-TV")
        waitFor("Tatort")
        shot("r04-sender")
        tap("ZDF")
        waitFor("Verbinde mit Wohnzimmer TV")
        assertEquals(listOf(tv), cast.selected)
        assertNull("Nichts läuft auf dem Pixel", graph.player.local.value)
        shot("r05-verbinde")
        play()
        waitFor("Tatort")
        assertEquals("ZDF", loaded())
        assertEquals(1, cast.loads.size)
        shot("r06-laeuft")
        // Zurück führt in die Liste, aus der man kam
        ui.runOnUiThread { ui.activity.onBackPressedDispatcher.onBackPressed() }
        waitFor("♥ Favoriten")
        // Bei bestehender Verbindung geht es ohne Umweg
        ui.onNode(SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange)).performScrollToKey("vox")
        tap("VOX")
        ui.waitUntil(5_000) { cast.loads.size == 2 }
        assertEquals("VOX", loaded())
        assertEquals(1, cast.selected.size)
    }

    @Test fun moviesGoToTheTvToo() {
        setUp()
        tap("Filme")
        waitFor("Das Boot")
        tap("Das Boot")
        waitFor("Abspielen")
        ui.onAllNodesWithText("Abspielen", substring = true).onFirst().performClick()
        waitFor("Verbinde mit")
        ui.runOnUiThread { cast.connect(); cast.state.value = CastState(Status.PLAYING, 600_000, 8_000_000) }
        waitFor("Läuft")
        shot("r07-film")
        press("10 Sekunden vor")
        ui.waitForIdle()
        assertEquals(610_000, cast.state.value.positionMs)
        press("Pause")
        waitFor("Pausiert")
        press("Abspielen")
        waitFor("Läuft")
    }

    @Test fun unreachableTvExplainsItself() {
        setUp()
        press("Einschalten")
        waitFor("Verbinde mit")
        ui.runOnUiThread { cast.listener?.onConnectFailed("Wohnzimmer TV wurde nicht gefunden. Ist das Gerät eingesteckt und im selben WLAN?") }
        waitFor("wurde nicht gefunden")
        shot("r08-fehler")
        press("Abspielen")
        waitFor("Verbinde mit")
        assertEquals(2, cast.selected.size)
        play()
        waitFor("Tatort")
        assertEquals("Das Erste", loaded())
    }

    /** Pause, während die Verbindung noch aufgebaut wird: Sie kommt nicht später doch noch und schaltet etwas ein. */
    @Test fun pausingWhileConnectingStartsNothing() {
        setUp(); press("Einschalten"); waitFor("Verbinde mit"); val stopped = cast.stopped
        press("Pause"); ui.waitForIdle(); assertEquals(Status.PAUSED, graph.player.state.value.status); assertEquals("Die Suche ist abgebrochen", stopped + 1, cast.stopped)
        ui.runOnUiThread { cast.listener?.onConnectFailed("zu spät") }; assertEquals(Status.PAUSED, graph.player.state.value.status); assertTrue(cast.loads.isEmpty())
        press("Abspielen"); waitFor("Verbinde mit"); assertEquals(2, cast.selected.size); play(); waitFor("Tatort"); assertEquals("Das Erste", loaded())
    }

    @Test fun keys() {
        setUp()
        press("3")
        waitFor("RTL")
        shot("r09-ziffern")
        press("OK")
        waitFor("Verbinde mit")
        play()
        waitFor("Tatort")
        assertEquals("RTL", loaded())
        press("Nächster Sender")
        until { cast.loads.size == 2 }
        assertEquals("SAT.1", loaded())
        press("Letzter Sender")
        until { cast.loads.size == 3 }
        assertEquals("RTL", loaded())
        // Zweistellig, ohne OK
        press("1"); press("2")
        until { cast.loads.size == 4 }
        assertEquals("DMAX", loaded())
        press("9"); press("9")
        waitFor("Kein Sender")
        until { ui.onAllNodesWithText("Sender 99 gibt es nicht.").fetchSemanticsNodes().isNotEmpty() }
        assertEquals(4, cast.loads.size)

        press("Lauter")
        assertEquals(0.54f, cast.volume, 0.001f)
        ui.runOnUiThread { ui.activity.onKeyDown(KeyEvent.KEYCODE_VOLUME_DOWN, KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_VOLUME_DOWN)) }
        assertEquals(0.5f, cast.volume, 0.001f)
        // Gehalten geht es in vernünftigem Tempo weiter und nicht in einem Satz auf volle Lautstärke
        ui.runOnUiThread { repeat(10) { ui.activity.onKeyDown(KeyEvent.KEYCODE_VOLUME_UP, KeyEvent(0, 0, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_VOLUME_UP, it + 1)) } }
        assertTrue(cast.volume < 0.6f)
        cast.volume = 0.5f
        press("Stumm")
        assertTrue(cast.muted)
        press("Lauter")
        assertFalse(cast.muted)

        press("Aus")
        waitFor("Bereit")
        assertNull(cast.device.value)
        assertNull(state.item)
        // Ohne direkte Verbindung zum Fernseher bleibt die Taste nicht tot, sondern hilft weiter
        press("Ausschalten einrichten")
        waitFor("Lautstärke und Ausschalten")
    }

    @Test fun favoritesAndResuming() {
        setUp()
        ui.runOnUiThread {
            listOf("vox", "arte", "zdf", "daserste").forEach { graph.user.toggleFavorite(Keys.live(it)) }
            graph.user.saveProgress(Keys.movie(2), Progress(3_000_000, 8_000_000, 2))
            graph.user.saveProgress(Keys.episode(101), Progress(1_000_000, 3_060_000, 1, 1, 1, 1, "Geheimnisse", "mkv"))
        }
        tap("Weiterschauen")
        waitFor("Staffel 1, Folge 1")
        shot("r10-weiterschauen")
        tap("Favoriten")
        waitFor("ARTE")
        shot("r11-favoriten")
        press("ARTE")
        waitFor("Verbinde mit")
        play()
        ui.waitUntil(5_000) { cast.loads.size == 1 }
        assertEquals("ARTE", loaded())
        tap("Weiterschauen")
        tap("Das Boot")
        ui.waitUntil(5_000) { cast.loads.size == 2 }
        assertTrue(cast.loads.last().item is Playable.Film)
        assertEquals(2_997_000, cast.loads.last().startMs)
    }

    @Test fun changingTheTvMovesWhatIsPlaying() {
        setUp()
        press("Einschalten")
        waitFor("Verbinde mit")
        play()
        waitFor("Tatort")
        press("Fernseher wechseln")
        waitFor("Auf welchem Fernseher?")
        sheetShot("r12-wechseln")
        ui.onAllNodesWithText("Schlafzimmer").onLast().performClick()
        waitFor("Verbinde mit Schlafzimmer")
        assertEquals(bedroom, cast.selected.last())
        ui.runOnUiThread { cast.connect(name = "Schlafzimmer") }
        ui.waitUntil(5_000) { cast.loads.size == 2 }
        assertEquals("Das Erste", loaded())
        assertEquals(bedroom, graph.user.family.value.tv)
    }

    @Test fun reconnectingAdoptsInsteadOfRestarting() {
        setUp()
        press("Einschalten")
        waitFor("Verbinde mit")
        play()
        waitFor("Tatort")
        ui.runOnUiThread { cast.drop(0) }
        waitFor("Nicht verbunden")
        ui.runOnUiThread { cast.connect(RemoteMedia(Keys.live("daserste"), "Das Erste", null, true, graph.user.active.id)); cast.state.value = CastState(Status.PLAYING, 0, 0) }
        waitFor("Tatort")
        assertEquals(1, cast.loads.size)
        assertEquals("Das Erste", state.item?.title)
    }

    @Test fun switchingOffWhileConnecting() {
        setUp()
        press("Einschalten")
        waitFor("Verbinde mit")
        press("Aus")
        waitFor("Bereit")
        assertTrue("Verbindungsaufbau abgebrochen", cast.stopped > 0)
        ui.runOnUiThread { cast.connect() }
        ui.waitForIdle()
        assertTrue(cast.loads.isEmpty())
        assertNull(state.item)
    }

    @Test fun homeKeyLeadsBackToTheKeys() {
        setUp()
        tap("Filme")
        tap("Das Boot")
        waitFor("Abspielen")
        ui.runOnUiThread { MainActivity::class.java.getDeclaredMethod("onNewIntent", Intent::class.java).invoke(ui.activity, Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)) }
        waitFor("Bereit")
    }

    @Test fun settingsShowTheWayOut() {
        ui.runOnUiThread { shadowOf(ui.activity.getSystemService(RoleManager::class.java)).addHeldRole(RoleManager.ROLE_HOME) }
        enterCredentials()
        waitFor("Welcher Fernseher?")
        ui.runOnUiThread { cast.found.value = listOf(tv) }
        tap("Wohnzimmer TV")
        waitFor("Kein Samsung-Fernseher gefunden")
        tap("Später")
        press("Profil wechseln")
        waitFor("Wer schaut?")
        tap("Einstellungen")
        waitFor("Automatisch starten")
        shot("r13-einstellungen")
    }

    @Test @Config(qualifiers = "w360dp-h560dp-420dpi", fontScale = 1.3f)
    fun smallScreenWithLargeFont() {
        setUp()
        press("Einschalten")
        play()
        waitFor("Tatort")
        shot("r14-klein-gross")
    }

    @Test fun programOverview() {
        setUp()
        tap("Live-TV")
        waitFor("Danach")
        // Worum es geht, steht auf der Seite des Senders. Ansehen allein weckt den Fernseher nicht.
        press("Programm von ZDF")
        waitFor("Nachrichten des Tages"); waitFor("Live ansehen")
        assertTrue(cast.selected.isEmpty())
        shot("r23-programm")
        ui.runOnUiThread { ui.activity.onBackPressedDispatcher.onBackPressed() }
        waitFor("Danach")
        // Das Dreieck in der Zeile schaltet genau diesen Sender ein.
        press("ZDF einschalten")
        waitFor("Verbinde mit")
        play()
        until { cast.loads.isNotEmpty() }
        assertEquals("ZDF", loaded())
    }

    @Test fun eveningProgram() {
        setUp()
        tap("Live-TV")
        waitFor("Danach")
        val now = System.currentTimeMillis() / 1000
        val evening = app.meinplayer.core.PrimeTime.evening(now)
        ui.onNode(hasText("20:15", substring = true) and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab)).performClick()
        val running = evening + 300 in now - 1500 until now + 2100
        until { ui.onAllNodesWithText(server.titleAt(evening + 300)).fetchSemanticsNodes().isNotEmpty() && (running || ui.onAllNodesWithText("noch ", substring = true).fetchSemanticsNodes().isEmpty()) }
        shot("r25-abend")
        if (!running) {
            // Was noch nicht läuft, lässt sich nicht einschalten: Antippen führt zum ganzen Programm.
            // Ist sie bis 22 Uhr schon vorbei, steht dort wieder der Knopf für den Sender.
            if (now < evening) assertTrue(ui.onAllNodesWithContentDescription("ZDF einschalten").fetchSemanticsNodes().isEmpty())
            tap("ZDF")
            waitFor("Live ansehen")
            assertTrue(cast.loads.isEmpty() && cast.selected.isEmpty())
            ui.runOnUiThread { ui.activity.onBackPressedDispatcher.onBackPressed() }
        }
        waitFor("Jetzt")
        tap("Jetzt")
        waitFor("noch 35 Min.")
    }

    @Test fun unreachableProviderIsNotAMissingProgram() {
        server.epgDown = true
        setUp()
        tap("Live-TV")
        waitFor("Programm nicht abrufbar")
        assertTrue(ui.onAllNodesWithText("keine Programmangaben", substring = true, ignoreCase = true).fetchSemanticsNodes().isEmpty())
    }

    @Test @Config(qualifiers = "w360dp-h560dp-420dpi", fontScale = 1.3f)
    fun programOverviewWithLargeFont() {
        setUp()
        tap("Live-TV")
        waitFor("Danach")
        shot("r24-sender-gross")
        press("Programm von Das Erste")
        waitFor("Live ansehen")
        // Ob die Beschreibung gekürzt ist, weiß die Seite erst, wenn sie gezeichnet wurde.
        until { runCatching { scrollTo("Mehr") }.isSuccess }
        ui.onAllNodesWithText("Mehr").onFirst().performClick()
        waitFor("Weniger")
        shot("r24-programm-gross")
    }

    @Test fun smartHomeKeyAndTheWayBack() {
        val app = ui.activity.application
        val pm = shadowOf(app.packageManager)
        setUp()
        // Noch nicht Startbildschirm: Ohne den gäbe es keinen direkten Rückweg.
        tap("Zuhause")
        waitFor("Trotzdem öffnen")
        shot("r21-zuhause-startbildschirm")
        ui.runOnUiThread { shadowOf(app.getSystemService(RoleManager::class.java)).addHeldRole(RoleManager.ROLE_HOME) }
        // Androids Rückfrage liegt davor und geht wieder zu
        ui.activityRule.scenario.moveToState(androidx.lifecycle.Lifecycle.State.STARTED)
        ui.activityRule.scenario.moveToState(androidx.lifecycle.Lifecycle.State.RESUMED)
        waitFor("Google Home öffnen")
        shot("r22-zuhause-rueckweg")
        // Nicht installiert: Der Play Store hilft weiter.
        while (shadowOf(app).nextStartedActivity != null) Unit
        tap("Google Home öffnen")
        until { shadowOf(app).peekNextStartedActivity() != null }
        assertEquals("https://play.google.com/store/apps/details?id=${SmartHome.PACKAGE}", shadowOf(app).nextStartedActivity.dataString)
        // Beim nächsten Mal ohne Zwischenfrage
        val google = android.content.ComponentName(SmartHome.PACKAGE, "Start")
        pm.addActivityIfNotPresent(google)
        pm.addIntentFilterForActivity(google, android.content.IntentFilter(Intent.ACTION_MAIN).apply { addCategory(Intent.CATEGORY_LAUNCHER) })
        tap("Zuhause")
        until { shadowOf(app).peekNextStartedActivity() != null }
        assertEquals(google, shadowOf(app).nextStartedActivity.component)
        // Bildschirm aus: zurück zur Fernbedienung
        app.sendBroadcast(Intent(Intent.ACTION_SCREEN_OFF))
        until { shadowOf(app).peekNextStartedActivity() != null }
        assertTrue(shadowOf(app).nextStartedActivity.run { hasCategory(Intent.CATEGORY_HOME) && `package` == app.packageName })
    }

    @Test fun childrenHaveNoSmartHomeKey() {
        setUp()
        assertTrue(ui.onAllNodesWithText("Zuhause").fetchSemanticsNodes().isNotEmpty())
        ui.runOnUiThread { graph.switchProfile(graph.user.addProfile("Mia", 0, child = true)) }
        until { ui.onAllNodesWithText("Zuhause").fetchSemanticsNodes().isEmpty() }
    }

    @Test fun channelKeysWorkAfterASingleSearchHit() {
        setUp()
        ui.runOnUiThread { graph.repository.library.value!!.let { graph.player.playLive(it.channelByKey.getValue("vox"), listOf(it.channelByKey.getValue("vox"))) } }
        play()
        waitFor("Tatort")
        press("Nächster Sender")
        until { cast.loads.size == 2 }
        assertEquals("kabel eins", loaded())
    }

    @Test fun offDropsAHalfTypedNumber() {
        setUp()
        press("Einschalten")
        play()
        waitFor("Tatort")
        press("3")
        press("Aus")
        waitFor("Bereit")
        repeat(30) { shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(100)); ui.waitForIdle() }
        assertNull(state.item)
        assertEquals("Der Fernseher bleibt aus", 1, cast.selected.size)
    }

    @Test fun openingTheGuideDropsAHalfTypedNumber() {
        setUp()
        press("Einschalten")
        play()
        waitFor("Tatort")
        press("3")
        press("Programm")
        ui.waitForIdle()
        ui.runOnUiThread { ui.activity.onBackPressedDispatcher.onBackPressed() }
        repeat(30) { shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(100)); ui.waitForIdle() }
        assertEquals(1, cast.loads.size)
    }

    @Test fun finishedMovieStartsOverAndCanBeRewound() {
        setUp()
        val movie = graph.repository.library.value!!.movieById.getValue(2)
        ui.runOnUiThread { graph.player.playMovie(movie) }
        ui.runOnUiThread { cast.connect(); cast.state.value = CastState(Status.ENDED, 8_000_000, 8_000_000); cast.listener?.onFinished() }
        waitFor("Zu Ende")
        press("10 Sekunden vor")
        ui.waitForIdle()
        assertEquals(1, cast.loads.size)
        press("10 Sekunden zurück")
        ui.waitUntil(5_000) { cast.loads.size == 2 }
        assertEquals(7_990_000, cast.loads.last().startMs)
        ui.runOnUiThread { cast.state.value = CastState(Status.ENDED, 8_000_000, 8_000_000); cast.listener?.onFinished(); cast.drop(8_000_000) }
        assertEquals(Status.ENDED, state.status)
        press("Abspielen")
        ui.runOnUiThread { cast.connect() }
        ui.waitUntil(5_000) { cast.loads.size == 3 }
        assertEquals(0, cast.loads.last().startMs)
    }

    @Test fun anotherTvAfterAnErrorTriesAgain() {
        setUp()
        press("Einschalten")
        ui.runOnUiThread { cast.listener?.onConnectFailed("Wohnzimmer TV wurde nicht gefunden.") }
        waitFor("wurde nicht gefunden")
        ui.runOnUiThread { graph.player.chooseTv(bedroom) }
        waitFor("Verbinde mit Schlafzimmer")
        assertEquals(bedroom, cast.selected.last())
    }

    @Test fun reconnectingKeepsTheEpisode() {
        setUp()
        val library = graph.repository.library.value!!
        val episodes = (1..3).map { app.meinplayer.core.Episode(100 + it, 1, it, "Folge $it", null, null, null, "mkv") }
        ui.runOnUiThread { graph.player.playEpisode(Playable.Show(library.seriesById.getValue(1), episodes[0], episodes)) }
        ui.runOnUiThread { cast.connect(); cast.state.value = CastState(Status.PLAYING, 60_000, 3_000_000) }
        waitFor("SPULEN")
        ui.runOnUiThread { cast.drop(60_000); cast.connect(RemoteMedia(state.item!!.key, "Dark", null, false, graph.user.active.id)) }
        assertTrue(state.item is Playable.Show)
        assertEquals(1, cast.loads.size)
        press("Nächste Folge")
        ui.waitUntil(5_000) { cast.loads.size == 2 }
        assertEquals(102, (cast.loads.last().item as Playable.Show).episode.id)
    }

    /** Nach einem Neustart nennt der Fernseher nur die Nummer der Folge. */
    @Test fun runningEpisodeIsRecognised() {
        setUp()
        ui.runOnUiThread {
            graph.user.saveProgress(Keys.episode(101), Progress(1_000_000, 3_060_000, 1, 1, 1, 1, "Geheimnisse", "mkv"))
            cast.connect(RemoteMedia("episode:101", "Dark", null, false, graph.user.active.id))
        }
        until { state.item is Playable.Show }
        assertTrue(graph.player.canStep(1))
    }

    @Test fun homeClosesOpenWindows() {
        setUp()
        press("Schlummer-Timer")
        waitFor("30 Minuten")
        ui.runOnUiThread { androidx.lifecycle.ViewModelProvider(ui.activity)[app.meinplayer.ui.NavViewModel::class.java].home(graph) }
        until { ui.onAllNodesWithText("30 Minuten").fetchSemanticsNodes().isEmpty() }
    }

    private val samsung = app.meinplayer.core.SamsungInfo("uuid:1", "Samsung Q80", "QE55Q80", "192.168.1.20", "aa:bb:cc:dd:ee:ff", true, false, true)
    private val streamer = Tv("id-4", "Stube", "Google TV Streamer", host = "192.168.1.30")
    private fun startLinking(tv: Tv) {
        enterCredentials()
        waitFor("Welcher Fernseher?")
        ui.runOnUiThread { cast.found.value = listOf(tv) }
        waitFor(tv.name)
        tap(tv.name)
        waitFor("Lautstärke und Ausschalten")
    }
    private fun withSamsung() {
        links.samsungs = listOf(samsung)
        startLinking(streamer)
        waitFor("Samsung Q80")
        tap("Samsung Q80")
        waitFor("Klappt, fertig")
        tap("Klappt, fertig")
        waitFor("Immer gleich da")
        tap("Später")
        waitFor("schaltet Das Erste ein")
    }
    private fun arrived(vararg keys: String) { until { links.pressed.size >= keys.size }; assertEquals(keys.toList(), links.pressed.toList()) }

    @Test fun samsungIsAllowedOnceAndTriedOut() {
        links.samsungs = listOf(samsung)
        links.allowed = kotlinx.coroutines.CompletableDeferred()
        startLinking(streamer)
        waitFor("Samsung Q80")
        shot("r15-samsung")
        tap("Samsung Q80")
        waitFor("wähle dort „Zulassen“")
        shot("r16-zulassen")
        links.allowed.complete(true)
        waitFor("Probier es gleich aus")
        shot("r17-ausprobieren")
        tap("Lauter")
        arrived("VOLUME_UP")
        tap("Klappt, fertig")
        waitFor("Immer gleich da")
        assertEquals("schluessel", graph.buttons.control?.token)
    }

    @Test fun volumeAndPowerGoStraightToTheSamsung() {
        withSamsung()
        // Auch wenn über Cast gerade nichts verbunden ist
        press("Lauter"); arrived("VOLUME_UP")
        press("Leiser"); arrived("VOLUME_UP", "VOLUME_DOWN")
        press("Stumm"); arrived("VOLUME_UP", "VOLUME_DOWN", "MUTE")
        ui.activity.onKeyDown(KeyEvent.KEYCODE_VOLUME_UP, KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_VOLUME_UP))
        arrived("VOLUME_UP", "VOLUME_DOWN", "MUTE", "VOLUME_UP")
        links.pressed.clear()
        press("Ein oder aus"); press("Ein oder aus"); arrived("POWER")
        Thread.sleep(1_600)
        press("Einschalten")
        cast.muted = true
        play()
        waitFor("Tatort")
        until { !cast.muted } // sonst bliebe die Box stumm, obwohl der Fernseher laut ist
        // Dasselbe, wenn sie fast auf null steht. Leiser regelt immer nur den Fernseher.
        cast.volume = 0.05f
        links.pressed.clear()
        press("Leiser"); arrived("VOLUME_DOWN"); assertEquals(0.05f, cast.volume, 0.001f)
        press("Lauter"); arrived("VOLUME_DOWN", "VOLUME_UP"); assertEquals(0.09f, cast.volume, 0.001f)
        links.pressed.clear(); links.pressed += "POWER"; cast.volume = 0.5f
        press("Aus"); arrived("POWER", "OFF")
        waitFor("Bereit")
        assertNull(cast.device.value)
        assertEquals("Google Cast bleibt unberührt", 0.5f, cast.volume)
    }

    /** Am nächsten Abend steht noch der Sender von gestern in der Anzeige, der Fernseher ist aber aus. */
    @Test fun powerAfterTheConnectionEnded() {
        withSamsung()
        press("Einschalten"); play(); waitFor("Tatort")
        ui.runOnUiThread { cast.drop(0) }
        press("Ein oder aus"); arrived("POWER")
        assertTrue("OK macht mit dem Sender weiter", state.item is Playable.Live)
    }

    @Test fun sleepTimerTurnsTheTvOff() {
        withSamsung()
        press("Einschalten"); play(); waitFor("Tatort")
        press("Schlummer-Timer"); waitFor("Danach geht auch der Fernseher aus.")
        ui.runOnUiThread { graph.player.setSleepTimer(0) }
        arrived("OFF")
        until { state.item == null && cast.device.value == null }
    }

    /** Der Film ist vor dem Timer zu Ende, und die Box hat die Verbindung längst beendet. Der Fernseher soll trotzdem ausgehen. */
    @Test fun sleepTimerOutlivesTheConnection() {
        withSamsung()
        press("Einschalten"); play(); waitFor("Tatort")
        ui.runOnUiThread { graph.player.setSleepTimer(60); cast.drop(0) }
        assertTrue(graph.player.sleepAt.value != null)
        ui.runOnUiThread { graph.player.setSleepTimer(0) }
        arrived("OFF")
    }

    /** Lauter, leiser und Ziffern sind blind zu unterscheiden. Wer das nicht mag, schaltet es ab. */
    @Test fun keysFeelDifferent() {
        val motor = org.robolectric.Shadows.shadowOf(ui.activity.getSystemService(android.os.Vibrator::class.java))
        motor.setSupportedPrimitives(listOf(android.os.VibrationEffect.Composition.PRIMITIVE_CLICK, android.os.VibrationEffect.Composition.PRIMITIVE_TICK, android.os.VibrationEffect.Composition.PRIMITIVE_LOW_TICK))
        withSamsung()
        fun feel(key: String): List<String> {
            ui.onNodeWithContentDescription(key).performTouchInput { down(center) }
            ui.waitForIdle()
            return motor.primitiveSegmentsInPrimitiveEffects.map { "$it" }.also { ui.onNodeWithContentDescription(key).performTouchInput { up() }; ui.waitForIdle() }
        }
        val all = listOf("Lauter", "Leiser", "5", "6").map(::feel)
        assertEquals("$all", 4, all.toSet().size)
        graph.user.settings { it.copy(haptics = false) }
        val before = motor.primitiveSegmentsInPrimitiveEffects.toString()
        feel("5")
        assertEquals(before, motor.primitiveSegmentsInPrimitiveEffects.toString())
    }

    @Test fun newAddressAndMissingTv() {
        withSamsung()
        links.samsungs = listOf(samsung.copy(host = "192.168.1.77"))
        press("Lauter"); arrived("VOLUME_UP")
        assertEquals("192.168.1.77", graph.buttons.control?.host)
        links.reachable = false
        press("Lauter")
        waitFor("Samsung Q80 antwortet nicht")
        // Einschalten geht nicht unter, auch wenn die Lautstärke davor noch hängt.
        links.pressed.clear()
        links.hold = kotlinx.coroutines.CompletableDeferred()
        press("Lauter"); press("Lauter"); press("Ein oder aus")
        links.hold!!.complete(Unit)
        arrived("POWER")
    }

    @Test fun googleTvWithCodeWhenThereIsNoSamsung() {
        startLinking(streamer)
        waitFor("Kein Samsung-Fernseher gefunden")
        shot("r18-kein-samsung")
        tap("Über Stube mit Code verbinden")
        waitFor("Tippe den Code ein")
        fun type(code: String) { ui.onAllNodes(androidx.compose.ui.test.hasSetTextAction()).onFirst().performTextInput(code); ui.waitForIdle(); tap("Verbinden") }
        type("123456")
        waitFor("nicht der richtige Code")
        shot("r19-code")
        type("4f 21 ab")
        waitFor("Verbunden mit Stube")
        assertEquals("192.168.1.30", graph.buttons.control?.host)
    }

    /** Koppeln, Lautstärke und Ausschalten auf einem kleinen Handy mit grosser Schrift: jeder Knopf erreichbar, gross genug und ganz zu lesen. */
    @Test @Config(qualifiers = "w360dp-h640dp-320dpi", fontScale = 1.5f)
    fun linkingOnASmallPhoneWithLargeText() {
        fun whole(vararg names: String) = names.forEach { name ->
            val node = ui.onNode(hasText(name) and androidx.compose.ui.test.hasClickAction()).performScrollTo().fetchSemanticsNode(); val d = node.layoutInfo.density.density; val b = node.boundsInRoot
            assertTrue("$name $b", b.left >= 0 && b.right <= 360 * d && b.bottom <= 640 * d && node.touchBoundsInRoot.height / d >= 47.5f)
            val out = ArrayList<androidx.compose.ui.text.TextLayoutResult>(); ui.runOnUiThread { ui.onNodeWithText(name, useUnmergedTree = true).fetchSemanticsNode().config[androidx.compose.ui.semantics.SemanticsActions.GetTextLayoutResult].action!!(out) }
            out.single().let { assertTrue("$name ist abgeschnitten: ${it.size} ${it.multiParagraph.height}", (0 until it.lineCount).none { i -> it.isLineEllipsized(i) || it.getLineRight(i) > it.size.width + 2 } && it.multiParagraph.height <= b.height) }
        }
        links.samsungs = listOf(samsung); startLinking(streamer); waitFor("Samsung Q80"); shot("r26-klein-gross-samsung"); whole("Nochmal suchen", "Über Stube mit Code verbinden", "Später")
        tap("Über Stube mit Code verbinden"); waitFor("Tippe den Code ein"); shot("r27-klein-gross-code"); whole("Verbinden", "Später")
        ui.onAllNodes(androidx.compose.ui.test.hasSetTextAction()).onFirst().performTextInput("4f21ab"); ui.waitForIdle(); ui.onNodeWithText("Verbinden").performScrollTo().performClick()
        waitFor("Verbunden mit Stube"); shot("r28-klein-gross-ausprobieren"); whole("Leiser", "Lauter", "Klappt, fertig", "Klappt nicht, anders verbinden")
    }

    /** Das Profil eines Kindes macht auch die Fernbedienung warm: die Haupttaste in Gold statt Blau. */
    @Test fun childKeysAreWarm() {
        setUp(); ui.runOnUiThread { graph.switchProfile(graph.user.addProfile("Mia", 0, child = true).also { id -> graph.user.editProfile(id) { it.copy(access = app.meinplayer.core.KidsAccess(daytimeOnly = false).withItem("live:zdf", "ZDF", true)) } }) }; waitFor("schaltet ZDF ein"); ui.waitForIdle(); shot("r29-kind-tasten")
        val key = ui.onNodeWithContentDescription("Einschalten").fetchSemanticsNode().boundsInRoot
        val c = android.graphics.BitmapFactory.decodeFile("${System.getProperty("bilder")}/r29-kind-tasten.png").getPixel(key.left.toInt() + 30, key.center.y.toInt())
        assertTrue(Integer.toHexString(c), android.graphics.Color.red(c) > 200 && android.graphics.Color.blue(c) < 120)
    }

    @Test fun refusalIsExplainedAndSettingsOfferItAgain() {
        links.samsungs = listOf(samsung)
        links.allowed = kotlinx.coroutines.CompletableDeferred(false)
        startLinking(streamer)
        waitFor("Samsung Q80")
        tap("Samsung Q80")
        waitFor("hat nicht zugestimmt")
        shot("r20-abgelehnt")
    }
}
