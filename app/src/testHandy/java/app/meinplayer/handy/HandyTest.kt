package app.meinplayer.handy

import android.Manifest
import android.app.Activity
import android.app.Application
import android.app.NotificationManager
import android.app.PictureInPictureParams
import android.app.RemoteAction
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.content.res.Configuration
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ApplicationProvider
import app.meinplayer.AppRobot
import app.meinplayer.BuildConfig
import app.meinplayer.ReminderReceiver
import app.meinplayer.core.Program
import app.meinplayer.graph
import app.meinplayer.playback.PlayState
import app.meinplayer.playback.Playable
import app.meinplayer.playback.PlaybackController
import app.meinplayer.playback.Status
import app.meinplayer.showCovers
import app.meinplayer.ui.NavViewModel
import app.meinplayer.ui.Tab
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadow.api.Shadow
import org.robolectric.shadows.ShadowActivity

/** MeinPlayer 4.0 auf gewöhnlichen Handys und Tablets: jede Grösse, quer, geteilt, mit grosser Schrift und auf dem ältesten Android. */
class HandyTest : AppRobot() {
    /** Bis Android 12 prüft die App selbst, ob sie eigene Nachrichten empfangen darf. Auf echten Geräten gewährt das die Installation. */
    @get:Rule(order = -1) val installed = object : ExternalResource() {
        override fun before() { ApplicationProvider.getApplicationContext<Application>().let { shadowOf(it).grantPermissions("${it.packageName}.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION") } }
    }
    private val nav get() = ViewModelProvider(ui.activity)[NavViewModel::class.java]
    private val library get() = graph.repository.library.value!!
    private val player get() = graph.player
    /** Hier gibt es kein echtes Video. Darum schreibt der Test selbst, was sonst der Player meldet. */
    @Suppress("UNCHECKED_CAST")
    private val state get() = PlaybackController::class.java.getDeclaredField("_state").apply { isAccessible = true }.get(player) as MutableStateFlow<PlayState>
    private fun show(s: PlayState) { ui.runOnUiThread { player.expanded.value = true; state.value = s }; ui.waitForIdle() }
    private fun live(n: Int = 0) = show(library.channels[n].let { PlayState(Playable.Live(it, it.variants[0], library.channels), Status.PLAYING) })
    private fun film() = show(PlayState(Playable.Film(library.movieById.getValue(1)), Status.PLAYING, positionMs = 1_260_000, durationMs = 5_220_000))
    private fun back() { ui.runOnUiThread { ui.activity.onBackPressedDispatcher.onBackPressed() }; ui.waitForIdle() }
    /** Der echte Player findet hier kein Video. Damit sein Fehler nicht genau vor „Zurück“ kommt, geschieht beides in einem Zug. */
    private fun dock() { ui.runOnUiThread { state.value = state.value.copy(status = Status.PLAYING, notice = null, error = null); ui.activity.onBackPressedDispatcher.onBackPressed() }; ui.waitForIdle(); assertTrue(player.docked.value && !player.expanded.value) }
    private fun turn(to: String) {
        ui.runOnUiThread { RuntimeEnvironment.setQualifiers(to); ui.activity.onConfigurationChanged(ui.activity.resources.configuration); ui.activity.window.decorView.dispatchConfigurationChanged(ui.activity.resources.configuration) }
        ui.waitForIdle()
    }
    private fun shown(description: String) = ui.onAllNodesWithContentDescription(description).fetchSemanticsNodes().any { it.layoutInfo.isPlaced && !it.boundsInRoot.isEmpty }
    private val screen get() = ui.activity.resources.configuration.let { DpRect(0.dp, 0.dp, it.screenWidthDp.dp, it.screenHeightDp.dp) }
    private fun fits(what: String, b: DpRect, least: Int = 47) = assertTrue("$what: $b auf $screen", b.left >= (-1).dp && b.top >= (-1).dp && b.right <= screen.right + 1.dp && b.bottom <= screen.bottom + 1.dp && b.width >= least.dp && b.height >= least.dp)
    /** Beim Wechsel zwischen klein und gross gibt es manche Knöpfe kurz zweimal: Gemeint ist der grössere. */
    private fun node(name: String) = ui.onAllNodesWithContentDescription(name).fetchSemanticsNodes().maxBy { it.boundsInRoot.run { width * height } }
    private fun button(name: String) = node(name).boundsInRoot.dp()
    private fun Rect.dp() = with(ui.density) { DpRect(left.toDp(), top.toDp(), right.toDp(), bottom.toDp()) }
    /** Wo ein Finger den Knopf trifft: Symbole sind kleiner gezeichnet als die Fläche, die auf sie hört. */
    private fun reach(name: String) = node(name).touchBoundsInRoot.dp()
    private fun meets(a: DpRect, b: DpRect) = a.left < b.right && b.left < a.right && a.top < b.bottom && b.top < a.bottom
    private fun bottomTab() = ui.onAllNodesWithText("Live-TV").onLast()

    @Test fun nameAndFeatures() {
        assertEquals("4.8", BuildConfig.VERSION_NAME)
        assertTrue("Höher als alles, was schon verteilt ist", BuildConfig.VERSION_CODE > 32)
        assertTrue(BuildConfig.V4 && !BuildConfig.HINGE && !BuildConfig.REMOTE && !BuildConfig.TV)
    }

    /** Einmal durch die ganze App: Was man dauernd braucht, ist auf jedem Bildschirm ganz da und gross genug. @param tour so heissen die Bilder */
    private fun around(tour: String) {
        server.showCovers(ui.activity); login()
        until { nav.picks != null }; rest(); shot("$tour-1-start")
        for (tab in listOf("Start", "Live-TV", "Filme", "Serien", "Suche")) ui.onAllNodes(hasText(tab) and hasClickAction()).onLast().getBoundsInRoot().let { b -> fits(tab, b, 40) }
        bottomTab().performClick(); waitFor("Danach"); rest(); shot("$tour-2-live")
        fits("Das Dreieck", reach("Das Erste einschalten"))
        ui.onAllNodesWithContentDescription("Programm von Das Erste").fetchSemanticsNodes().firstOrNull()?.let { ui.onNodeWithContentDescription("Programm von Das Erste").performClick() }
        waitFor("Live ansehen"); rest(); shot("$tour-3-programm")
        fits("Live ansehen", ui.onAllNodesWithText("Live ansehen").onFirst().getBoundsInRoot(), 40)
        ui.runOnUiThread { nav.stack.clear(); nav.select(Tab.MOVIES) }; ui.waitForIdle(); waitFor("Lola rennt"); tap("Lola rennt"); waitFor("Abspielen"); rest(); shot("$tour-4-film")
        fits("Abspielen", ui.onAllNodesWithText("Abspielen").onFirst().getBoundsInRoot(), 40)
        ui.runOnUiThread { nav.stack.clear(); nav.select(Tab.SEARCH) }; ui.waitForIdle(); ui.onAllNodes(hasSetTextAction()).onLast().performTextInput("Tat"); waitFor("Tatort"); ui.waitForIdle(); shot("$tour-5-suche")
        live(); rest(); live(); shot("$tour-6-sender")
        val tools = listOf("Ton und Untertitel", "Bildformat", "Schlummer-Timer", "Bildschirm sperren")
        for (name in listOf("Schließen", "Voriger Sender", "Pause", "Nächster Sender") + tools) fits(name, reach(name), if (name in tools) 44 else 47)
        for (name in tools) assertTrue("$name liegt auf Pause", !meets(button(name), button("Pause")))
        film(); shot("$tour-7-film")
        for (name in listOf("Schließen", "10 Sekunden zurück", "Pause", "10 Sekunden vor", "Bildformat")) fits(name, reach(name), if (name in tools) 44 else 47)
        assertTrue("Der Strich mit der Zeit liegt nicht auf dem Knopf", !meets(button("Position"), button("Pause")))
        for (word in listOf("Ton", "Format", "Timer", "Sperren")) assertTrue("Unter dem Symbol steht „$word“", ui.onAllNodesWithText(word, useUnmergedTree = true).fetchSemanticsNodes().any { it.layoutInfo.isPlaced })
        live(); dock(); shot("$tour-8-klein")
        for (name in listOf("Pause", "Beenden")) fits(name, reach(name))
    }
    /** Was noch lädt, soll auf dem Bild fertig dastehen. */
    private fun rest() { val end = System.nanoTime() + 1_200_000_000; until { System.nanoTime() > end } }
    private fun big(to: Float) { RuntimeEnvironment.setFontScale(to); ui.activityRule.scenario.recreate() }

    @Test @Config(qualifiers = "w360dp-h640dp-320dpi") fun smallPhone() = around("h1-360x640")
    @Test @Config(qualifiers = "w360dp-h640dp-320dpi") fun smallPhoneBigLetters() { big(1.5f); around("h2-360x640-gross") }
    @Test @Config(qualifiers = "w430dp-h932dp-420dpi") fun bigPhone() = around("h3-430x932")
    @Test @Config(qualifiers = "w601dp-h961dp-213dpi") fun smallTablet() = around("h4-600x960")
    @Test @Config(qualifiers = "w961dp-h601dp-land-213dpi") fun smallTabletAcross() = around("h5-960x600")
    @Test @Config(qualifiers = "w1280dp-h800dp-land-160dpi") fun tabletAcross() = around("h6-1280x800")
    @Test @Config(qualifiers = "w1280dp-h800dp-land-160dpi") fun tabletAcrossBigLetters() { big(1.5f); around("h7-1280x800-gross") }
    @Test @Config(qualifiers = "w800dp-h1280dp-160dpi") fun tabletBigLetters() { big(1.5f); around("h8-800x1280-gross") }
    /** Zwei Apps nebeneinander auf dem Tablet. */
    @Test @Config(qualifiers = "w632dp-h800dp-160dpi") fun halfATablet() = around("h9-halbes-tablet")
    @Test @Config(qualifiers = "w400dp-h800dp-160dpi") fun aThirdOfATablet() = around("h10-schmales-fenster")

    /** Wie seit jeher: Der Film dreht das Handy quer, die Seiten stehen hochkant. Das kleine Bild überlebt beides mit demselben Player. */
    @Test @Config(qualifiers = "w360dp-h780dp-320dpi") fun theFilmTurnsThePhoneAndSurvivesTheWayBack() {
        login(); server.videoCode = 503
        assertEquals(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT, ui.activity.requestedOrientation)
        ui.runOnUiThread { player.playLive(library.channels[0], library.channels) }; until { player.local.value != null }
        val engine = player.local.value!!
        fun same(where: String) { assertSame(where, engine, player.local.value); assertEquals(where, 1, engine.mediaItemCount); assertNotNull(where, state.value.item) }
        assertEquals(ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE, ui.activity.requestedOrientation)
        turn("w780dp-h360dp-land-320dpi"); same("quer"); ui.onNodeWithText("Drehen").performClick(); ui.waitForIdle()
        assertEquals("„Drehen“ stellt es hochkant", ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT, ui.activity.requestedOrientation)
        turn("w360dp-h780dp-port-320dpi"); same("von Hand hochkant"); assertTrue(shown("Drehen"))
        turn("w780dp-h360dp-land-320dpi"); dock(); same("klein")
        assertEquals("Klein steht das Handy wieder hochkant", ActivityInfo.SCREEN_ORIENTATION_PORTRAIT, ui.activity.requestedOrientation)
        turn("w360dp-h780dp-port-320dpi"); same("hochkant und klein"); assertTrue(player.docked.value); shot("h11-zurueckgedreht")
        for (name in listOf("Beenden")) fits(name, reach(name))
        ui.onNodeWithContentDescription("Kleines Bild", substring = true).performClick(); ui.waitForIdle()
        assertTrue(player.expanded.value); same("wieder gross"); assertEquals(ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE, ui.activity.requestedOrientation)
    }

    /** Ein Tablet hält man, wie man will. */
    @Test @Config(qualifiers = "w800dp-h1280dp-160dpi") fun aTabletIsNeverTurned() {
        login(); fun free(where: String) = assertEquals(where, ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED, ui.activity.requestedOrientation)
        free("Seiten"); live(); free("Film"); assertTrue("Dort dreht man das Gerät, nicht das Bild", !shown("Drehen"))
        turn("w1280dp-h800dp-land-160dpi"); free("quer"); assertTrue(!shown("Drehen")); dock(); free("klein"); assertTrue(player.docked.value)
        turn("w800dp-h1280dp-port-160dpi"); free("zurück"); assertTrue(player.docked.value)
    }

    /** Android sagt erst Bescheid, dass das kleine Fenster weg ist, und nennt die neue Grösse danach. Ein Tablet darf dabei nicht hochkant stecken bleiben. */
    @Test @Config(qualifiers = "w1280dp-h800dp-land-160dpi") fun aTabletStaysFreeAfterPictureInPicture() {
        login(); live(); dock(); ui.runOnUiThread { ui.activity.enterPip() }
        ui.runOnUiThread { RuntimeEnvironment.setQualifiers("sw168dp-w300dp-h168dp-land-160dpi"); assertEquals(168, ui.activity.resources.configuration.smallestScreenWidthDp); ui.activity.onPictureInPictureModeChanged(true, Configuration(ui.activity.resources.configuration)) }; ui.waitForIdle()
        ShadowActivity::class.java.getDeclaredField("isInPictureInPictureMode").apply { isAccessible = true }.setBoolean(shadowOf(ui.activity), false)
        ui.runOnUiThread { ui.activity.onPictureInPictureModeChanged(false, Configuration(ui.activity.resources.configuration).apply { smallestScreenWidthDp = 800; screenWidthDp = 1280; screenHeightDp = 800 }) }; turn("sw800dp-w1280dp-h800dp-land-160dpi")
        assertEquals(ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED, ui.activity.requestedOrientation); assertTrue(player.docked.value)
    }

    /** Grosse Handys sind quer hoch genug für die breite Bedienung. Drehen muss man sie trotzdem können. */
    @Test @Config(qualifiers = "w997dp-h448dp-land-360dpi") fun hugePhoneAcross() = across("h14-997x448")
    @Test @Config(qualifiers = "w640dp-h360dp-land-320dpi") fun smallPhoneAcrossBigLetters() { big(1.5f); across("h15-640x360-gross") }
    private fun across(name: String) {
        login(); live(); rest(); live(); shot("$name-1-sender")
        val tools = listOf("Ton und Untertitel", "Bildformat", "Schlummer-Timer", "Bildschirm sperren", "Drehen")
        fun check(all: List<String>) { for (n in all) fits(n, reach(n), 44); for (a in all) for (b in all) assertTrue("$a liegt auf $b", a == b || !meets(button(a), button(b))) }
        check(listOf("Schließen", "Voriger Sender", "Pause", "Nächster Sender") + tools)
        film(); shot("$name-2-film"); check(listOf("Schließen", "10 Sekunden zurück", "Pause", "10 Sekunden vor", "Position") + tools)
    }

    @Test fun remindersAreSetUp() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        for (action in listOf(Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED, Intent.ACTION_TIME_CHANGED, Intent.ACTION_TIMEZONE_CHANGED))
            assertTrue(action, app.packageManager.queryBroadcastReceivers(Intent(action).setPackage(app.packageName), 0).any { it.activityInfo.name == ReminderReceiver::class.java.name })
        assertTrue(app.packageManager.getPackageInfo(app.packageName, PackageManager.GET_PERMISSIONS).requestedPermissions!!.contains(Manifest.permission.RECEIVE_BOOT_COMPLETED))
    }

    // ---- Das älteste Android, auf dem die App läuft

    @Test @Config(sdk = [26], qualifiers = "w360dp-h640dp-320dpi") fun oldestAndroid() = around("h12-android8")

    @Test @Config(sdk = [26], qualifiers = "w360dp-h640dp-320dpi") fun oldestAndroidTakesThePictureAlongAndReminds() {
        login(); shadowOf(ui.activity.packageManager).setSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE, true)
        live(); dock(); back(); assertEquals(Tab.HOME, nav.tab)
        assertTrue("Zurück auf der Startseite nimmt das Bild mit", ui.activity.isInPictureInPictureMode)
        // Erinnern: Der Wecker steht, und in der geschlossenen App kommt eine Meldung mit eigenem Kanal.
        val start = System.currentTimeMillis() / 1000 + 100
        ui.runOnUiThread { graph.reminders.toggle(library.channels[1], Program("Aktenzeichen XY", "", start, start + 5400, null, false)) }
        ui.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
        lateinit var app: Application
        ui.activityRule.scenario.onActivity { app = it.application; it.graph.reminders.run { now = { start - 40 }; check() } }
        val notes = app.getSystemService(NotificationManager::class.java); val note = shadowOf(notes).allNotifications.single { "Aktenzeichen XY" in it.extras.getString("android.title").orEmpty() }
        assertNotNull(notes.getNotificationChannel(note.channelId)); assertEquals("Einschalten", note.actions.single().title)
        ui.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
    }

    /** Bis Android 11 fragt niemand nach den Knöpfen im kleinen Fenster: Nach „Pause“ muss dort trotzdem „Abspielen“ stehen, sonst geht es nie mehr weiter. */
    @Test @Config(sdk = [30], shadows = [ToldActivity::class], qualifiers = "w360dp-h640dp-320dpi") fun theButtonInTheSmallWindowFollowsOnOlderAndroid() {
        login(); shadowOf(ui.activity.packageManager).setSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE, true)
        live(); ui.runOnUiThread { state.value = state.value.copy(status = Status.PLAYING, error = null); ui.activity.enterPip() }; ui.waitForIdle()
        fun words() = Shadow.extract<ToldActivity>(ui.activity).buttons
        assertTrue(ui.activity.isInPictureInPictureMode); assertTrue("${words()}", "Pause" in words())
        ui.runOnUiThread { state.value = state.value.copy(status = Status.PAUSED) }; ui.waitForIdle()
        assertTrue("${words()}", "Abspielen" in words() && "Pause" !in words())
    }
}

/** Merkt sich, welche Knöpfe Android zuletzt für das kleine Fenster bekommen hat. */
@Implements(Activity::class)
class ToldActivity : ShadowActivity() {
    var buttons = emptyList<String>(); private set
    @Suppress("UNCHECKED_CAST")
    private fun read(p: PictureInPictureParams) { buttons = (PictureInPictureParams::class.java.getMethod("getActions").invoke(p) as List<RemoteAction>?).orEmpty().map { it.title.toString() } }
    @Implementation override fun enterPictureInPictureMode(params: PictureInPictureParams): Boolean { read(params); return super.enterPictureInPictureMode(params) }
    @Implementation fun setPictureInPictureParams(params: PictureInPictureParams) = read(params)
}
