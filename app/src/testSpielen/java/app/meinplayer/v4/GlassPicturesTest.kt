package app.meinplayer.v4

import android.content.pm.PackageManager
import org.junit.Assert.assertFalse
import org.robolectric.Shadows.shadowOf
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.test.isPopup
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.test.click
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.robolectric.RuntimeEnvironment
import android.widget.ImageView
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.TrackGroup
import androidx.media3.common.Tracks
import androidx.media3.ui.PlayerView
import androidx.window.layout.FoldingFeature
import androidx.window.layout.WindowLayoutInfo
import androidx.window.testing.layout.FoldingFeature
import androidx.window.testing.layout.WindowLayoutInfoPublisherRule
import app.meinplayer.data.Keys
import app.meinplayer.data.Progress
import app.meinplayer.playback.Playable
import app.meinplayer.playback.PlayState
import app.meinplayer.playback.PlaybackController
import app.meinplayer.playback.Status
import app.meinplayer.NAMES
import app.meinplayer.SKIES
import app.meinplayer.scenery
import app.meinplayer.showCovers
import app.meinplayer.ui.Screen
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.captureScreenRoboImage
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.robolectric.annotation.Config

/** Was am Glas seit 4.9 heikel ist und sonst kein Test fotografiert: fast weisse Plakate, das kleinste Handy, die Fenster rechts im Player. Alle Titel sind erfunden. */
@Config(sdk = [35], qualifiers = PHONE)
class GlassPicturesTest : GameRobot() {
    @get:Rule(order = -2) val hinge = WindowLayoutInfoPublisherRule()
    private val library get() = graph.repository.library.value!!

    @Before fun names() {
        server.renames = NAMES
        server.coverColors = SKIES
        server.plot = "Auf der letzten Fähre des Jahres begegnen sich zwei Menschen, die beide etwas zurücklassen wollen. Dann zieht Nebel auf, und der Hafen ist plötzlich weiter weg als je zuvor."
        server.scenes = true
    }

    private fun begin() {
        server.showCovers(ui.activity); server.painter = { a, b -> scenery(400, 600, a, b) }; server.widePainter = { a, b -> scenery(960, 540, a, b) }
        login()
    }
    private fun used() {
        val now = System.currentTimeMillis()
        ui.runOnUiThread {
            graph.user.introSeen(); library.channels.take(3).forEach { graph.user.toggleFavorite(Keys.live(it.key)) }; graph.user.addRecent(library.channels[4].key)
            graph.user.saveProgress(Keys.movie(4), Progress(1_500_000, 5_200_000, now - 9_000)); graph.user.saveProgress(Keys.movie(7), Progress(4_100_000, 5_900_000, now - 8_000))
            graph.user.saveProgress(Keys.episode(102), Progress(1_700_000, 3_060_000, now - 7_000, 1, 1, 2, "Lügen", "mkv")); graph.user.saveProgress(Keys.movie(2), Progress(3_000_000, 8_000_000, now))
        }
        until { nav.picks != null }; waitFor("Mach da weiter, wo du warst")
    }
    private fun settle() { val end = System.nanoTime() + 2_000_000_000; until { System.nanoTime() > end }; ui.waitForIdle() }
    @OptIn(ExperimentalRoborazziApi::class)
    private fun picture(name: String) { settle(); captureScreenRoboImage("${System.getProperty("bilder")}/glas-$name.png") }

    @Suppress("UNCHECKED_CAST")
    private fun <T> flow(name: String) = PlaybackController::class.java.getDeclaredField(name).apply { isAccessible = true }.get(graph.player) as MutableStateFlow<T>
    private fun show(s: PlayState) { ui.runOnUiThread { graph.player.expanded.value = true; flow<PlayState>("_state").value = s }; ui.waitForIdle() }

    /** Robolectric zeigt kein Video: Ein gemaltes Standbild steht an seiner Stelle. */
    private fun still(a: Long, b: Long) = ui.runOnUiThread {
        fun find(v: android.view.View): PlayerView? = v as? PlayerView ?: (v as? android.view.ViewGroup)?.let { g -> (0 until g.childCount).firstNotNullOfOrNull { find(g.getChildAt(it)) } }
        val bytes = scenery(1600, 900, a.toInt(), b.toInt())
        find(ui.activity.window.decorView)!!.overlayFrameLayout!!.addView(ImageView(ui.activity).apply { scaleType = ImageView.ScaleType.CENTER_CROP; setImageBitmap(android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size)) })
    }
    private fun tracks() {
        fun group(id: String, selected: Boolean, f: Format) = Tracks.Group(TrackGroup(id, f), false, intArrayOf(C.FORMAT_HANDLED), booleanArrayOf(selected))
        fun sound(l: String, n: Int) = Format.Builder().setSampleMimeType("audio/mp4a-latm").setLanguage(l).setChannelCount(n).build()
        ui.runOnUiThread { flow<Tracks>("_tracks").value = Tracks(listOf(group("1", true, sound("de", 6)), group("2", false, sound("en", 2)), group("3", false, Format.Builder().setSampleMimeType("text/vtt").setLanguage("de").build()), group("4", true, Format.Builder().setSampleMimeType("text/vtt").setLanguage("fr").build()))) }
    }

    private fun watch() { begin(); show(PlayState(Playable.Film(library.movieById.getValue(2)), Status.PAUSED, positionMs = 3_120_000, durationMs = 5_220_000)); still(0xFF173A5E, 0xFFF0A35E) }
    private fun press(what: String) { ui.onAllNodesWithContentDescription(what).onFirst().performClick(); ui.waitForIdle() }

    // ---- Startseite und Film ----
    @Test fun startAndFilm() { begin(); used(); picture("start"); ui.runOnUiThread { nav.open(Screen.MovieDetail(2)) }; waitFor("Fähre"); picture("film") }
    @Test fun brightCovers() {
        server.coverColors = listOf(0xFFF4F6F8 to 0xFFFFFFFF, 0xFFFFF6E0 to 0xFFFFFFFF, 0xFFE8F2FA to 0xFFFFFFFF)
        begin(); used(); picture("start-hell"); ui.runOnUiThread { nav.open(Screen.MovieDetail(2)) }; waitFor("Fähre"); picture("film-hell")
    }
    /** Auch auf dem kleinsten Handy steht der grosse Knopf über der Leiste. */
    private fun mainButtonShows() {
        val button = ui.onNode(hasText("Weiterschauen") and hasClickAction()).getBoundsInRoot(); val bar = ui.onAllNodesWithText("Live-TV").onFirst().getBoundsInRoot()
        assertTrue("$button über $bar", button.height >= 48.dp && button.bottom < bar.top)
    }
    /** Und man sieht ohne Blättern, was gerade läuft: eine ganze Karte zwischen Bühne und Leiste. */
    private fun nowShows() {
        val row = ui.onNodeWithText("Jetzt auf deinen Sendern").getBoundsInRoot(); val bar = ui.onAllNodesWithText("Live-TV").onFirst().getBoundsInRoot()
        val card = ui.onAllNodes(hasText("Hafenkrimi", substring = true) and hasClickAction()).onFirst().getBoundsInRoot()
        assertTrue("$row, $card über $bar", card.top > row.top && card.bottom < bar.top)
    }
    @Test @Config(qualifiers = SMALL) fun smallestPhone() { begin(); used(); picture("start-klein"); mainButtonShows(); nowShows() }
    @Test @Config(qualifiers = SMALL, fontScale = 1.5f) fun smallestPhoneLargeType() { begin(); used(); picture("start-klein-gross"); mainButtonShows() }
    /** „Anderer Vorschlag“ tauscht nur die Bühne. Die Reihen darunter bleiben, wo der Finger sie eben noch sah. */
    @Test @Config(qualifiers = SMALL) fun rowsStayPut() {
        begin(); used(); repeat(2) {
            press("Anderer Vorschlag"); settle()
            val live = ui.onNodeWithText("Jetzt auf deinen Sendern").getBoundsInRoot(); val last = ui.onNode(hasText("Weiterschauen") and !hasClickAction()).getBoundsInRoot()
            assertTrue("$live, $last", live.top < last.top)
        }
    }
    /** Auch beim ersten Öffnen, solange der Hinweis noch dasteht. */
    private fun nowShowsAtFirst(name: String) {
        begin(); until { nav.picks != null }; picture(name)
        val card = ui.onAllNodes(hasText("Hafenkrimi", substring = true) and hasClickAction()).onFirst().getBoundsInRoot(); val bar = ui.onAllNodesWithText("Live-TV").onFirst().getBoundsInRoot()
        // In grosser Schrift darf höchstens der Rand der Karte unter die Leiste reichen, nie ihre Schrift.
        assertTrue("$card über $bar", card.bottom - 12.dp < bar.top)
    }
    @Test @Config(qualifiers = SMALL) fun firstStartOnSmallestPhone() = nowShowsAtFirst("start-klein-neu")
    @Test @Config(qualifiers = SMALL, fontScale = 1.5f) fun firstStartOnSmallestPhoneLargeType() = nowShowsAtFirst("start-klein-neu-gross")
    @Test @Config(qualifiers = OPENED) fun unfolded() {
        begin(); hinge.overrideWindowLayoutInfo(WindowLayoutInfo(listOf(FoldingFeature(ui.activity, state = FoldingFeature.State.FLAT, orientation = FoldingFeature.Orientation.VERTICAL)))); ui.waitForIdle()
        used(); picture("start-innen")
        // Das Wort auf dem grossen Knopf steht ganz da, auch in der schmalen Hälfte.
        val words = mutableListOf<TextLayoutResult>()
        ui.onAllNodes(hasText("Weiterschauen") and !hasClickAction(), useUnmergedTree = true).onFirst().performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(words) }
        assertTrue(!words.single().hasVisualOverflow && !words.single().isLineEllipsized(0))
    }

    // ---- Fenster rechts im Player ----
    private fun sound(name: String) { watch(); tracks(); press("Ton und Untertitel"); waitFor("Untertitel"); picture(name); ui.onNodeWithText("Französisch").assertIsDisplayed() }
    @Test @Config(qualifiers = PHONE_ACROSS) fun soundWindow() = sound("player-ton")
    @Test @Config(qualifiers = PHONE_ACROSS, fontScale = 1.5f) fun soundWindowLargeType() = sound("player-ton-gross")
    @Test @Config(qualifiers = OPENED) fun soundWindowUnfolded() = sound("player-ton-innen")
    @Test @Config(qualifiers = PHONE_ACROSS) fun timerWindow() { watch(); press("Schlummer-Timer"); waitFor("15 Minuten"); picture("player-timer") }
    @Test @Config(qualifiers = PHONE_ACROSS) fun qualityWindow() {
        begin(); show(library.channels.first { it.variants.size > 1 }.let { PlayState(Playable.Live(it, it.variants[0], library.channels), Status.PAUSED) }); still(0xFF1F5B57, 0xFFE9C46A); press("Qualität"); picture("player-qualitaet")
    }
    private fun there(what: String) = ui.onAllNodesWithContentDescription(what).fetchSemanticsNodes().isNotEmpty()
    private val window get() = ui.onNodeWithTag("Fenster")
    private fun gone() { until { ui.onAllNodesWithTag("Fenster").fetchSemanticsNodes().isEmpty() }; ui.waitForIdle(); assertTrue("Der Player bleibt offen", graph.player.expanded.value) }
    private fun live() {
        begin(); val c = library.channels.first { it.variants.size > 1 }
        show(PlayState(Playable.Live(c, c.variants.last(), library.channels), Status.PAUSED)); still(0xFF1F5B57, 0xFFE9C46A)
    }

    /** Kein halbes Herz und kein halber Knopf neben dem Fenster: Was es anschneidet, tritt zurück und kommt danach wieder. */
    @Test @Config(qualifiers = PHONE_ACROSS) fun nothingPeeksOutBehindTheWindow() {
        live(); val corner = listOf("Zu Favoriten hinzufügen", "Aus Favoriten entfernen")
        assertTrue(corner.any(::there) && there("Abspielen"))
        press("Ton und Untertitel".takeIf(::there) ?: "Schlummer-Timer"); window.assertIsDisplayed(); settle()
        // Das Fenster zählt für sich, der Player darunter vom Bildschirm aus.
        val size = window.fetchSemanticsNode().size; val around = ui.activity.window.decorView; val dot = ui.density.density
        val at = Rect(around.width - 24 * dot - size.width, 0f, around.width.toFloat(), 12 * dot + size.height)
        assertTrue("$at", at.left > around.width / 2f); picture("player-fenster-frei")
        for (name in listOf("Abspielen", "Nächster Sender")) for (n in ui.onAllNodesWithContentDescription(name).fetchSemanticsNodes()) assertTrue("$name unter dem Fenster", !n.boundsInWindow.overlaps(at))
        ui.onNodeWithContentDescription("Fenster schliessen").performClick(); gone()
        assertTrue(corner.any(::there) && there("Abspielen"))
    }
    /** Quer ist wenig Platz: Der Hinweis beim Verbinden liegt weder auf dem Bedienfeld noch auf den Knöpfen. */
    private fun noticeStandsFree() {
        begin(); val c = library.channels[0]; show(PlayState(Playable.Live(c, c.variants[0], library.channels), Status.LOADING, notice = "Verbinde neu …")); settle(); picture("player-hinweis")
        val at = ui.onNodeWithText("Verbinde neu …").getBoundsInRoot()
        for (other in listOf(ui.onAllNodesWithContentDescription("Pause").onFirst(), ui.onAllNodesWithText("Hafenkrimi", substring = true).onFirst())) {
            val b = other.getBoundsInRoot(); assertTrue("$at auf $b", at.bottom <= b.top || at.top >= b.bottom)
        }
    }
    @Test @Config(qualifiers = PHONE_ACROSS) fun noticeAcross() = noticeStandsFree()
    @Test @Config(qualifiers = PHONE_ACROSS, fontScale = 1.5f) fun noticeAcrossLargeType() = noticeStandsFree()
    /** Vier Wege hinaus: daneben tippen, Zurück, nach rechts und nach unten wischen. Ein kurzer Ruck lässt es offen. */
    @Test @Config(qualifiers = PHONE_ACROSS) fun windowClosesEasily() {
        watch(); fun open() { if (!there("Schlummer-Timer")) ui.runOnUiThread { graph.player.expanded.value = true }; press("Schlummer-Timer"); waitFor("15 Minuten") }
        open(); window.performTouchInput { down(center); moveBy(Offset(viewConfiguration.touchSlop + 10f, 0f)); advanceEventTime(400); moveBy(Offset(10f, 0f)); advanceEventTime(400); up() }; settle(); window.assertIsDisplayed()
        window.performTouchInput { swipeRight() }; gone()
        open(); window.performTouchInput { swipeDown() }; gone()
        open(); window.performTouchInput { swipeDown(startY = height * 0.4f) }; gone()
        open(); androidx.test.espresso.Espresso.pressBack(); gone()
        // Rechts neben und unter dem Fenster liegt noch seine eigene Ebene, sonst überall die des Players.
        open(); ui.onNode(isPopup()).performTouchInput { click(Offset(width - 8f, height / 3f)) }; gone()
        open(); ui.onNode(isPopup()).performTouchInput { click(Offset(width / 2f, height - 20f)) }; gone()
        open(); ui.runOnUiThread { val own = (window.fetchSemanticsNode().root as ViewRootForTest).view.parent as android.view.View; val t = android.os.SystemClock.uptimeMillis(); own.onTouchEvent(android.view.MotionEvent.obtain(t, t, android.view.MotionEvent.ACTION_OUTSIDE, 0f, 0f, 0)) }; gone()
    }
    private fun turn(to: String) {
        ui.runOnUiThread { RuntimeEnvironment.setQualifiers(to); ui.activity.onConfigurationChanged(ui.activity.resources.configuration); ui.activity.window.decorView.dispatchConfigurationChanged(ui.activity.resources.configuration) }
        ui.waitForIdle(); settle()
    }
    /** Gedreht oder aufgeklappt, während das Fenster offen ist: Es bleibt offen, und was es nicht mehr verdeckt, ist wieder da. */
    @Test @Config(qualifiers = PHONE_ACROSS) fun turningKeepsTheWindow() {
        watch(); tracks(); press("Schlummer-Timer"); waitFor("15 Minuten"); settle(); val knob = there("Abspielen")
        turn(PHONE); picture("player-gedreht"); ui.onNodeWithText("15 Minuten").assertIsDisplayed(); assertTrue("Hochkant verdeckt nichts die Knöpfe", there("Abspielen"))
        turn(PHONE_ACROSS); picture("player-zurueckgedreht"); window.assertIsDisplayed(); assertEquals(knob, there("Abspielen"))
        turn(OPENED.replace("390", "420")); picture("player-aufgeklappt"); window.assertIsDisplayed(); assertTrue(there("Abspielen"))
        ui.onNodeWithContentDescription("Fenster schliessen").performClick(); gone()
    }
    /** Steht unter dem Bild noch etwas, bleibt das Fenster über dem Bild: Früher ragte es oben hinaus und rutschte dann ganz weg. */
    private fun overTheStage(name: String) {
        watch(); tracks(); press("Mehr darunter zeigen"); settle()
        for ((i, what) in listOf("Ton und Untertitel", "Schlummer-Timer").withIndex()) {
            press(what); settle(); if (i == 0) picture("player-$name")
            val at = window.fetchSemanticsNode(); val corner = IntArray(2).also((at.root as ViewRootForTest).view::getLocationOnScreen)
            assertTrue("$what ${corner.toList()} ${at.boundsInWindow}", corner[1] + at.boundsInWindow.top >= 0f && at.boundsInWindow.height >= at.size.height - 1)
            ui.onNodeWithContentDescription("Fenster schliessen").performClick(); ui.waitForIdle()
        }
    }
    @Test @Config(qualifiers = OPENED) fun windowFitsOverTheStage() = overTheStage("ton-mehr")
    @Test @Config(qualifiers = "w600dp-h960dp-xhdpi") fun windowFitsOverALowStage() = overTheStage("ton-mehr-schmal")
    @Test @Config(qualifiers = OPENED, fontScale = 1.5f) fun windowFitsOverTheStageLargeType() = overTheStage("ton-mehr-gross")
    /** Gleich grosses Fenster, gedrehter Bildschirm: Die Knöpfe oben richten sich nach dem neuen Ort und nicht nach dem alten. */
    @Test @Config(qualifiers = "w960dp-h600dp-land-xhdpi") fun turningTheTabletMovesTheWindow() {
        shadowOf(ui.activity.packageManager).setSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE, true)
        watch(); press("Schlummer-Timer"); settle(); assertFalse("Das Fenster liegt darüber", there("Bild im Bild"))
        turn("w600dp-h960dp-port-xhdpi"); picture("player-tablet-gedreht"); window.assertIsDisplayed(); assertTrue(there("Bild im Bild"))
    }
    /** Das Gewählte ist beim Öffnen ganz zu sehen, auch ganz unten in der Liste und in grosser Schrift. */
    private fun chosenShows() {
        live(); press("Qualität"); settle(); picture("player-gewaehlt")
        val at = window.fetchSemanticsNode().boundsInWindow; val row = ui.onNode(hasContentDescription("Ausgewählt") and hasAnyAncestor(hasTestTag("Fenster"))).fetchSemanticsNode()
        assertTrue("$at, ${row.boundsInWindow}", row.boundsInWindow.height >= row.size.height - 1 && row.boundsInWindow.bottom <= at.bottom)
    }
    @Test @Config(qualifiers = PHONE_ACROSS) fun chosenEntryShows() = chosenShows()
    @Test @Config(qualifiers = PHONE_ACROSS, fontScale = 1.5f) fun chosenEntryShowsLargeType() = chosenShows()
}

private const val SMALL = "w360dp-h640dp-xhdpi"
private const val PHONE = "w411dp-h891dp-420dpi"
private const val PHONE_ACROSS = "w891dp-h411dp-land-420dpi"
private const val OPENED = "w852dp-h883dp-390dpi"
