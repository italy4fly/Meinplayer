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
import app.meinplayer.core.KidsPolicy
import app.meinplayer.data.Keys
import app.meinplayer.data.Progress
import app.meinplayer.playback.PlayState
import app.meinplayer.playback.Playable
import app.meinplayer.playback.PlaybackController
import app.meinplayer.playback.Status
import app.meinplayer.scenery
import app.meinplayer.showCovers
import app.meinplayer.spiel.Takes
import app.meinplayer.spielen.GameRoom
import app.meinplayer.ui.NavViewModel
import app.meinplayer.ui.Screen
import app.meinplayer.ui.Tab
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.captureScreenRoboImage
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.robolectric.annotation.Config

/** Bilder für den Entwurf des neuen Aussehens am Fernseher, mit lauter erfundenen Titeln. Läuft nur mit -Pentwurf=jetzt|blau|gold. */
class EntwurfTvTest : TvRobot() {
    @get:Rule(order = -1) val switch = object : ExternalResource() {
        override fun before() { Playroom.on = true; Takes.folder = java.io.File("gibt-es-nicht"); Graph.withSearch = true }
        override fun after() { Playroom.on = false; Takes.folder = null; Graph.withSearch = BuildConfig.SEARCH }
    }
    private val look = System.getProperty("entwurf")
    private val nav get() = ViewModelProvider(ui.activity)[NavViewModel::class.java]
    private val library get() = graph.repository.library.value!!
    private val room get() = graph.playroom as GameRoom

    @Before fun names() {
        assumeTrue(look != null)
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
    private fun picture(name: String) { pause(2_000); ui.waitForIdle(); captureScreenRoboImage("build/outputs/roborazzi/entwurf/tv-$name-$look.png") }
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

    @Test fun start() { begin(); used(); picture("start"); left(8); find("Start") { down() }; picture("menue") }
    @Test fun startSender() { begin(); used(); down(); pause(500); picture("start-sender") }
    @Test fun live() { begin(); used(); main { nav.select(Tab.LIVE) }; see("Hafenkrimi"); find("Nordblick") { if ("Kanal" in focus()) down() else right() }; picture("live") }
    @Test fun film() { begin(); used(); main { nav.open(Screen.MovieDetail(2)) }; focusOn("Weiterschauen"); picture("film") }
    @Test fun serie() { begin(); used(); main { nav.open(Screen.SeriesDetail(library.series[0].id)) }; until("Folgen") { "abspielen" in focus() || "weiterschauen" in focus() }; picture("serie") }
    @Test fun suche() { begin(); used(); main { nav.select(Tab.SEARCH) }; focusOn("A"); type("licht"); picture("suche") }
    @Test fun player() {
        begin(); show(PlayState(Playable.Film(library.movieById.getValue(2)), Status.PAUSED, positionMs = 3_120_000, durationMs = 5_220_000), 0xFF173A5E, 0xFFF0A35E)
        press(KeyEvent.KEYCODE_MENU); focusOn("Abspielen"); picture("player"); up(); until("auf dem Balken") { "Position" in focus() }; picture("player-balken"); down(); tracks(); find("Ton & Text") { right() }; ok(); see("Untertitel"); picture("player-ton")
    }
    @Test fun playerLive() {
        begin(); show(library.channels[0].let { PlayState(Playable.Live(it, it.variants[0], library.channels), Status.PAUSED) }, 0xFF1F5B57, 0xFFE9C46A); see("Hafenkrimi"); press(KeyEvent.KEYCODE_MENU); focusOn("Senderliste"); picture("player-live")
    }
    @Test fun einstellungen() { begin(); used(); main { graph.user.settings { it.copy(autoNext = false) }; nav.open(Screen.Settings) }; see("Wiedergabe"); find("Ruhige Bewegungen") { down() }; picture("einstellungen") }
    @Test fun profile() {
        begin(); used(); main { graph.user.editProfile(graph.user.active.id) { it.copy(name = "Papa", color = 1) }; graph.user.addProfile("Mama", 3, child = false); graph.user.addProfile("Mia", 0, child = true) }
        left(8); find("Papa") { up() }; ok(); see("Wer schaut?"); picture("profile")
    }
    private fun kid(): String { var id = ""; main { id = graph.user.addProfile("Mia", 0, child = true); graph.user.editProfile(id) { it.copy(access = KidsPolicy.suggestion(graph.repository.catalog.value!!).copy(confirmed = true)) } }; runBlocking { graph.pin.set("2580") }; return id }
    private fun child() { begin(); val mia = kid(); main { nav.reset(); graph.switchProfile(mia); graph.user.saveProgress(Keys.movie(51), Progress(1_500_000, 5_200_000, System.currentTimeMillis())) }; until("Profil") { graph.repository.library.value?.profileId == mia && focus().isNotEmpty() } }
    @Test fun kind() { child(); picture("kind") }
    @Test fun spielen() { child(); main { nav.open(app.meinplayer.ui.Play) }; focusOn("Klotzhafen"); picture("spielen") }
    @Test fun spielzeit() {
        begin(); val mia = kid(); main { room.time.limit(mia, 90); graph.pin.lock(); nav.open(Screen.Settings) }; see("Spielzeit für Mia"); find("Spielzeit") { down() }; ok(); see("Eltern-PIN"); type("2580"); focusOn("Jeden Tag"); picture("spielzeit")
    }
    /** Grosse Schrift: Passt noch alles? */
    @Test @Config(fontScale = 1.3f) fun gross() { begin(); used(); picture("start-gross"); main { nav.open(Screen.Settings) }; see("Wiedergabe"); find("Ruhige Bewegungen") { down() }; picture("einstellungen-gross") }
    /** Gegenprobe: fast weisse Plakate. */
    @Test fun hell() {
        server.coverColors = listOf(0xFFF4F6F8 to 0xFFFFFFFF, 0xFFFFF6E0 to 0xFFFFFFFF, 0xFFE8F2FA to 0xFFFFFFFF)
        begin(); used(); picture("start-hell"); main { nav.open(Screen.SeriesDetail(library.series[0].id)) }; until("Folgen") { "abspielen" in focus() || "weiterschauen" in focus() }; picture("serie-hell")
    }
}
