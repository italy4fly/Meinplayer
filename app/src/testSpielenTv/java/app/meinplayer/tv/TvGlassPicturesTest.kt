package app.meinplayer.tv

import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import androidx.lifecycle.ViewModelProvider
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.TrackGroup
import androidx.media3.common.Tracks
import androidx.media3.ui.PlayerView
import app.meinplayer.BuildConfig
import app.meinplayer.Graph
import app.meinplayer.NAMES
import app.meinplayer.Playroom
import app.meinplayer.SKIES
import app.meinplayer.data.Keys
import app.meinplayer.data.Progress
import app.meinplayer.playback.PlayState
import app.meinplayer.playback.Playable
import app.meinplayer.playback.PlaybackController
import app.meinplayer.playback.Status
import app.meinplayer.scenery
import app.meinplayer.showCovers
import app.meinplayer.spiel.Takes
import app.meinplayer.ui.NavViewModel
import app.meinplayer.ui.Screen
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.captureScreenRoboImage
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.robolectric.annotation.Config

/** Was am Glas seit 4.9 heikel ist und sonst kein Test fotografiert: fast weisse Plakate, grosse Schrift, das Fenster rechts im Player. Alle Titel sind erfunden. */
class TvGlassPicturesTest : TvRobot() {
    @get:Rule(order = -1) val switch = object : ExternalResource() {
        override fun before() { Playroom.on = true; Takes.folder = java.io.File("gibt-es-nicht"); Graph.withSearch = true }
        override fun after() { Playroom.on = false; Takes.folder = null; Graph.withSearch = BuildConfig.SEARCH }
    }
    private val nav get() = ViewModelProvider(ui.activity)[NavViewModel::class.java]
    private val library get() = graph.repository.library.value!!

    @Before fun names() {
        server.renames = NAMES; server.coverColors = SKIES; server.scenes = true
        server.plot = "Auf der letzten Fähre des Jahres begegnen sich zwei Menschen, die beide etwas zurücklassen wollen. Dann zieht Nebel auf, und der Hafen ist plötzlich weiter weg als je zuvor."
    }
    private fun begin() {
        server.showCovers(ui.activity); server.painter = { a, b -> scenery(400, 600, a, b) }; server.widePainter = { a, b -> scenery(1280, 720, a, b) }
        login()
    }
    private fun main(block: () -> Unit) { ui.runOnUiThread(block); ui.waitForIdle() }
    private fun used() {
        val now = System.currentTimeMillis()
        main {
            library.channels.take(4).forEach { graph.user.toggleFavorite(Keys.live(it.key)) }
            graph.user.saveProgress(Keys.movie(4), Progress(1_500_000, 5_200_000, now - 9_000)); graph.user.saveProgress(Keys.movie(7), Progress(4_100_000, 5_900_000, now - 8_000))
            graph.user.saveProgress(Keys.episode(102), Progress(1_700_000, 3_060_000, now - 7_000, 1, 1, 2, "Lügen", "mkv")); graph.user.saveProgress(Keys.movie(2), Progress(3_000_000, 8_000_000, now))
        }
        until("Startseite") { focus().isNotEmpty() }; see("Mach da weiter")
    }
    @OptIn(ExperimentalRoborazziApi::class)
    private fun picture(name: String) { pause(2_000); ui.waitForIdle(); captureScreenRoboImage("build/outputs/roborazzi/tv-glas-$name.png") }
    private fun find(what: String, step: () -> Unit) = until(what) { if (what in focus()) true else { step(); false } }

    @Suppress("UNCHECKED_CAST")
    private fun <T> flow(name: String) = PlaybackController::class.java.getDeclaredField(name).apply { isAccessible = true }.get(graph.player) as MutableStateFlow<T>
    /** Robolectric zeigt kein Video: Ein gemaltes Standbild steht an seiner Stelle. */
    private fun show(s: PlayState, a: Long, b: Long) {
        main { graph.player.expanded.value = true; flow<PlayState>("_state").value = s }
        main {
            fun find(v: View): PlayerView? = v as? PlayerView ?: (v as? ViewGroup)?.let { g -> (0 until g.childCount).firstNotNullOfOrNull { find(g.getChildAt(it)) } }
            val bytes = scenery(1920, 1080, a.toInt(), b.toInt())
            find(ui.activity.window.decorView)!!.overlayFrameLayout!!.addView(ImageView(ui.activity).apply { scaleType = ImageView.ScaleType.CENTER_CROP; setImageBitmap(android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size)) })
        }
    }
    private fun tracks() {
        fun group(id: String, selected: Boolean, f: Format) = Tracks.Group(TrackGroup(id, f), false, intArrayOf(C.FORMAT_HANDLED), booleanArrayOf(selected))
        fun sound(l: String, n: Int) = Format.Builder().setSampleMimeType("audio/mp4a-latm").setLanguage(l).setChannelCount(n).build()
        main { flow<Tracks>("_tracks").value = Tracks(listOf(group("1", true, sound("de", 6)), group("2", false, sound("en", 2)), group("3", false, Format.Builder().setSampleMimeType("text/vtt").setLanguage("de").build()), group("4", true, Format.Builder().setSampleMimeType("text/vtt").setLanguage("fr").build()))) }
    }

    @Test fun start() { begin(); used(); picture("start") }
    @Test fun soundWindow() {
        begin(); show(PlayState(Playable.Film(library.movieById.getValue(2)), Status.PAUSED, positionMs = 3_120_000, durationMs = 5_220_000), 0xFF173A5E, 0xFFF0A35E)
        press(KeyEvent.KEYCODE_MENU); focusOn("Abspielen"); picture("player"); tracks(); find("Ton & Text") { right() }; ok(); see("Untertitel"); picture("player-ton")
    }
    @Test @Config(fontScale = 1.3f) fun largeType() { begin(); used(); picture("start-gross"); main { nav.open(Screen.Settings) }; see("Wiedergabe"); find("Ruhige Bewegungen") { down() }; picture("einstellungen-gross") }
    @Test fun brightCovers() {
        server.coverColors = listOf(0xFFF4F6F8 to 0xFFFFFFFF, 0xFFFFF6E0 to 0xFFFFFFFF, 0xFFE8F2FA to 0xFFFFFFFF)
        begin(); used(); picture("start-hell"); main { nav.open(Screen.SeriesDetail(library.series[0].id)) }; until("Folgen") { "abspielen" in focus() || "weiterschauen" in focus() }; picture("serie-hell")
    }
}
