package app.meinplayer.v4

import android.widget.ImageView
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.TrackGroup
import androidx.media3.common.Tracks
import androidx.media3.ui.PlayerView
import androidx.window.layout.FoldingFeature
import androidx.window.layout.WindowLayoutInfo
import androidx.window.testing.layout.FoldingFeature
import androidx.window.testing.layout.WindowLayoutInfoPublisherRule
import app.meinplayer.BuildConfig
import app.meinplayer.core.KidsPolicy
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
import app.meinplayer.ui.Tab
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.captureScreenRoboImage
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.robolectric.annotation.Config

/** Bilder für den Entwurf des neuen Aussehens, mit lauter erfundenen Titeln. Läuft nur mit -Pentwurf=jetzt|blau|gold. */
@Config(sdk = [35], qualifiers = PHONE)
class EntwurfTest : GameRobot() {
    @get:Rule(order = -2) val hinge = WindowLayoutInfoPublisherRule()
    private val look = System.getProperty("entwurf")
    private val library get() = graph.repository.library.value!!

    @Before fun names() {
        assumeTrue(look != null)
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
    private fun picture(name: String) { settle(); captureScreenRoboImage("${System.getProperty("bilder")}/entwurf/$name-$look.png") }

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
        ui.runOnUiThread { flow<Tracks>(TRACKS).value = Tracks(listOf(group("1", true, sound("de", 6)), group("2", false, sound("en", 2)), group("3", false, Format.Builder().setSampleMimeType("text/vtt").setLanguage("de").build()), group("4", true, Format.Builder().setSampleMimeType("text/vtt").setLanguage("fr").build()))) }
    }

    @Test fun start() { begin(); used(); picture("start") }
    /** Mit Gewohnheit, aber ohne angefangenen Film: ein Sender auf der Bühne. */
    @Test fun startLive() {
        begin(); val now = System.currentTimeMillis() / 1000
        ui.runOnUiThread { graph.user.introSeen(); val key = library.channels[3].key; listOf(7, 14, 21).forEach { graph.user.addView(app.meinplayer.core.ChannelView(key, now - it * 86_400L, 3_000)) } }
        until { nav.picks?.habits?.isNotEmpty() == true }; picture("start-live")
    }
    /** Ohne angefangenen Film steht der Sender von jeden Abend oben. */
    @Test fun live() { begin(); used(); tap("Live-TV"); waitFor("Hafenkrimi"); picture("live") }
    @Test fun film() { begin(); used(); ui.runOnUiThread { nav.open(Screen.MovieDetail(2)) }; waitFor("Fähre"); picture("film") }
    @Test fun suche() {
        begin(); used(); ui.runOnUiThread { nav.select(Tab.SEARCH) }; ui.waitForIdle()
        ui.onAllNodes(hasSetTextAction()).onFirst().performTextInput("licht"); ui.waitForIdle(); ui.runOnUiThread { nav.suggesting = false }; picture("suche")
    }
    @Test fun profile() {
        begin(); used(); ui.runOnUiThread { graph.user.editProfile(graph.user.active.id) { it.copy(name = "Papa", color = 1) }; graph.user.addProfile("Mama", 3, child = false); graph.user.addProfile("Mia", 0, child = true); graph.user.addProfile("Ben", 2, child = true) }; ui.waitForIdle()
        ui.onAllNodesWithContentDescription("Profil wechseln").onFirst().performClick(); waitFor("Wer schaut?"); picture("profile")
    }
    @Test fun kind() {
        begin(); ui.runOnUiThread {
            graph.user.introSeen(); val mia = graph.user.addProfile("Mia", 0, child = true)
            graph.user.editProfile(mia) { it.copy(access = KidsPolicy.suggestion(graph.repository.catalog.value!!).copy(confirmed = true)) }; nav.reset(); graph.switchProfile(mia)
        }
        until { graph.repository.library.value?.profileId == graph.user.active.id && nav.picks != null }; waitFor("Spielen")
        ui.runOnUiThread { graph.user.saveProgress(Keys.movie(51), Progress(1_500_000, 5_200_000, System.currentTimeMillis())) }; waitFor("Mach da weiter"); picture("kind")
    }
    @Test @Config(qualifiers = PHONE_ACROSS) fun player() {
        begin(); show(PlayState(Playable.Film(library.movieById.getValue(2)), Status.PAUSED, positionMs = 3_120_000, durationMs = 5_220_000)); still(0xFF173A5E, 0xFFF0A35E); picture("player")
        tracks(); ui.onAllNodesWithContentDescription("Ton und Untertitel").onFirst().performClick(); waitFor("Untertitel"); picture("player-ton")
    }
    @Test fun playerHochkant() {
        begin(); show(library.channels[0].let { PlayState(Playable.Live(it, it.variants[0], library.channels), Status.PAUSED) }); still(0xFF1F5B57, 0xFFE9C46A); waitFor("Hafenkrimi"); picture("player-hochkant")
    }
    @Test fun einstellungen() { begin(); used(); ui.runOnUiThread { graph.user.settings { it.copy(autoNext = false) }; nav.open(Screen.Settings) }; waitFor("Wiedergabe"); ui.onNodeWithText("Logo und Klang beim Start").performScrollTo(); picture("einstellungen") }
    @Test fun spielzeit() {
        family(child = false); ui.runOnUiThread { room.time.limit(kid, 90); nav.open(Screen.Settings) }; waitFor("Wiedergabe"); ui.onNodeWithText("Spielzeit für Mia").performScrollTo().performClick(); ui.waitForIdle()
        if (ui.onAllNodesWithText("Eltern-PIN").fetchSemanticsNodes().isNotEmpty()) typePin("2580")
        waitFor("Jeden Tag"); picture("spielzeit")
    }
    /** Grosse Schrift: Passt noch alles? */
    @Test @Config(fontScale = 1.5f) fun gross() { begin(); used(); picture("start-gross"); ui.runOnUiThread { nav.open(Screen.Settings) }; waitFor("Wiedergabe"); ui.onNodeWithText("Logo und Klang beim Start").performScrollTo(); picture("einstellungen-gross") }
    private fun flat() { hinge.overrideWindowLayoutInfo(WindowLayoutInfo(listOf(FoldingFeature(ui.activity, state = FoldingFeature.State.FLAT, orientation = FoldingFeature.Orientation.VERTICAL)))); ui.waitForIdle() }
    @Test @Config(qualifiers = OPENED) fun foldStart() { begin(); flat(); used(); picture("fold-start") }
    @Test @Config(qualifiers = OPENED) fun foldPlayer() {
        begin(); flat(); show(PlayState(Playable.Film(library.movieById.getValue(2)), Status.PAUSED, positionMs = 3_120_000, durationMs = 5_220_000)); still(0xFF173A5E, 0xFFF0A35E); picture("fold-player")
    }

    // ---- Gegenproben: fast weisse Plakate, kleines Handy, Fenster mit grosser Schrift ----
    private fun bright() { server.coverColors = listOf(0xFFF4F6F8 to 0xFFFFFFFF, 0xFFFFF6E0 to 0xFFFFFFFF, 0xFFE8F2FA to 0xFFFFFFFF) }
    @Test fun hell() { bright(); begin(); used(); picture("start-hell"); ui.runOnUiThread { nav.open(Screen.MovieDetail(2)) }; waitFor("Fähre"); picture("film-hell") }
    @Test @Config(qualifiers = SMALL) fun klein() { begin(); used(); picture("start-klein") }
    @Test @Config(qualifiers = SMALL, fontScale = 1.5f) fun kleinGross() { begin(); used(); picture("start-klein-gross") }
    @Test @Config(qualifiers = PHONE_ACROSS, fontScale = 1.5f) fun fensterGross() {
        begin(); show(PlayState(Playable.Film(library.movieById.getValue(2)), Status.PAUSED, positionMs = 3_120_000, durationMs = 5_220_000)); still(0xFF173A5E, 0xFFF0A35E)
        tracks(); ui.onAllNodesWithContentDescription("Ton und Untertitel").onFirst().performClick(); waitFor("Untertitel"); picture("player-ton-gross")
    }
    @Test @Config(qualifiers = PHONE_ACROSS) fun fensterTimer() {
        begin(); show(PlayState(Playable.Film(library.movieById.getValue(2)), Status.PAUSED, positionMs = 3_120_000, durationMs = 5_220_000)); still(0xFF173A5E, 0xFFF0A35E)
        ui.onAllNodesWithContentDescription("Schlummer-Timer").onFirst().performClick(); waitFor("15 Minuten"); picture("player-timer")
    }
    @Test @Config(qualifiers = PHONE_ACROSS) fun fensterQualitaet() {
        begin(); show(library.channels.first { it.variants.size > 1 }.let { PlayState(Playable.Live(it, it.variants[0], library.channels), Status.PAUSED) }); still(0xFF1F5B57, 0xFFE9C46A)
        ui.onAllNodesWithContentDescription("Qualität").onFirst().performClick(); ui.waitForIdle(); picture("player-qualitaet")
    }

    private companion object {
        const val TRACKS = "_tracks"
    }
}

internal const val SMALL = "w360dp-h640dp-xhdpi"
internal const val PHONE = "w411dp-h891dp-420dpi"
internal const val PHONE_ACROSS = "w891dp-h411dp-land-420dpi"
internal const val OPENED = "w852dp-h883dp-390dpi"
