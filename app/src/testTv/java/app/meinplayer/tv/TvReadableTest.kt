package app.meinplayer.tv

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.lifecycle.ViewModelProvider
import androidx.media3.ui.PlayerView
import app.meinplayer.playback.PlayState
import app.meinplayer.playback.Playable
import app.meinplayer.playback.PlaybackController
import app.meinplayer.playback.Status
import app.meinplayer.showCovers
import app.meinplayer.ui.NavViewModel
import app.meinplayer.ui.Tab
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.captureScreenRoboImage
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertTrue
import org.junit.Test
import org.robolectric.annotation.Config

/** Gemessen am Bild: Der Titel im Player über einer weissen Szene und der Balken auf der weissen Zeile. */
class TvReadableTest : TvRobot() {
    @OptIn(ExperimentalRoborazziApi::class)
    private fun picture(name: String): Bitmap { val path = "build/outputs/roborazzi/tv-49-$name.png"; pause(1_500); ui.waitForIdle(); captureScreenRoboImage(path); return BitmapFactory.decodeFile(path) }
    private fun light(c: Int) = androidx.compose.ui.graphics.Color(c).luminance()
    private fun contrast(a: Float, b: Float) = (maxOf(a, b) + 0.05f) / (minOf(a, b) + 0.05f)

    @Suppress("UNCHECKED_CAST")
    private fun film(status: Status = Status.PAUSED) {
        server.showCovers(ui.activity); login(); val lib = graph.repository.library.value!!
        ui.runOnUiThread { graph.player.expanded.value = true; (PlaybackController::class.java.getDeclaredField("_state").apply { isAccessible = true }.get(graph.player) as MutableStateFlow<PlayState>).value = PlayState(Playable.Film(lib.movieById.getValue(2)), status, positionMs = 3_120_000, durationMs = 5_220_000) }
        ui.waitForIdle()
        ui.runOnUiThread {
            fun find(v: View): PlayerView? = v as? PlayerView ?: (v as? ViewGroup)?.let { g -> (0 until g.childCount).firstNotNullOfOrNull { find(g.getChildAt(it)) } }
            find(ui.activity.window.decorView)!!.overlayFrameLayout!!.addView(ImageView(ui.activity).apply { setBackgroundColor(Color.WHITE) })
        }
        ui.waitForIdle()
    }
    /** Der hellste Grund gleich links neben der Schrift, auf ganzer Höhe. */
    private fun title(image: Bitmap, name: String) {
        val lib = graph.repository.library.value!!; val movie = lib.movieById.getValue(2)
        for (text in listOf(movie.name, movie.year.toString())) {
            val at: Rect = ui.onAllNodesWithText(text, substring = true).fetchSemanticsNodes(false).map { it.boundsInRoot }.filter { it.top > 400 }.minByOrNull { it.top } ?: continue
            val worst = (at.top.toInt()..at.bottom.toInt()).maxOf { y -> light(image.getPixel((at.left - 8).toInt(), y)) }
            val ink = if (text == movie.name) 1f else light(androidx.compose.ui.graphics.Color.White.copy(alpha = 0.92f).let { c -> Color.argb(255, (c.red * 235).toInt(), (c.green * 235).toInt(), (c.blue * 235).toInt()) })
            val got = contrast(ink, worst); println("LESBAR $name „$text“ %.1f".format(got)); assertTrue("$name „$text“ $got", got >= 4.5f)
        }
    }
    private fun both(name: String) {
        film(); press(KeyEvent.KEYCODE_MENU); focusOn("Abspielen"); title(picture("weiss-$name"), name)
    }
    @Test fun titleOverWhite() = both("player")
    @Test @Config(fontScale = 1.3f) fun titleOverWhiteLarge() = both("player-gross")
    /** Solange man nichts drückt, stehen nur Titel und Balken da. */
    @Test fun titleWithoutButtons() { film(); pause(800); assertTrue(!sees("Abspielen")); title(picture("weiss-angaben"), "angaben") }
    @Test fun loadingKeepsClear() { film(Status.LOADING); press(KeyEvent.KEYCODE_MENU); picture("weiss-laden") }

    private fun bar(name: String) {
        until("auf dem Sender") { ui.runOnUiThread { ViewModelProvider(ui.activity)[NavViewModel::class.java].select(Tab.LIVE) }; focus().isNotEmpty() }
        pause(800); right(); pause(600); val image = picture(name)
        val row = ui.onAllNodes(isFocused(), useUnmergedTree = true).fetchSemanticsNodes().last().boundsInRoot
        val bar = ui.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.ProgressBarRangeInfo), useUnmergedTree = true).fetchSemanticsNodes().map { it.boundsInRoot }.first { it.center.y in row.top..row.bottom && it.left >= row.left && it.right <= row.right }
        val y = bar.center.y.toInt(); val fill = light(image.getPixel((bar.left + 6).toInt(), y)); val rest = light(image.getPixel((bar.right - 8).toInt(), y)); val white = light(image.getPixel((bar.left + 6).toInt(), (row.top + 6).toInt()))
        println("LESBAR $name Balken zu Zeile %.1f, Balken zu Rest %.1f".format(contrast(fill, white), contrast(fill, rest)))
        assertTrue("$name Zeile $white", white > 0.8f); assertTrue("$name ${contrast(fill, white)}", contrast(fill, white) >= 4.5f); assertTrue("$name ${contrast(fill, rest)}", contrast(fill, rest) >= 3f)
    }
    @Test fun barOnWhite() { server.showCovers(ui.activity); login { history() }; bar("balken") }
    @Test fun barOnWhiteForChildren() {
        server.showCovers(ui.activity); login()
        ui.runOnUiThread { val kid = graph.user.addProfile("Mia", 3, child = true); graph.user.editProfile(kid) { it.copy(access = app.meinplayer.core.KidsPolicy.suggestion(graph.repository.catalog.value!!).copy(confirmed = true, daytimeOnly = false)) }; graph.switchProfile(kid) }
        pause(1_500); bar("balken-kind")
    }

    /** Eine Reihe mit fast weissen Plakaten zieht unter der Leiste durch: Die Zeichen darin bleiben gut zu sehen, auch das Zahnrad ganz unten. */
    @Test fun railOverWhiteCovers() {
        server.coverColors = listOf(0xFFF4F6F8 to 0xFFFFFFFF, 0xFFE8F2FA to 0xFFFFFFFF); server.showCovers(ui.activity); server.painter = { a, b -> app.meinplayer.scenery(400, 600, a, b) }; login { history() }; until("Fokus") { focus().isNotEmpty() }
        var worst = Float.MAX_VALUE; val dp = ui.activity.resources.displayMetrics.density; val gear = ui.onAllNodesWithContentDescription("Einstellungen").onFirst().fetchSemanticsNode().boundsInRoot
        for (n in 0..3) {
            down(); pause(300); right(2); val image = picture("leiste-$n")
            // Gleich links und rechts neben jedem Zeichen, von oben bis unten.
            for (x in listOf(28, 34, 50, 56)) for (y in 0 until (gear.bottom / dp).toInt()) {
                val at = light(image.getPixel((x * dp).toInt(), (y * dp).toInt())); val near = PLACES.any { ui.onAllNodesWithContentDescription(it).fetchSemanticsNodes(false).firstOrNull()?.boundsInRoot?.let { b -> y * dp in b.top + 2 * dp..b.top + 10 * dp || y * dp in b.bottom - 10 * dp..b.bottom - 2 * dp } == true }
                if (near) worst = minOf(worst, contrast(light(androidx.compose.ui.graphics.Color.White.copy(alpha = 0.76f).let { c -> Color.argb(255, (255 * c.alpha).toInt(), (255 * c.alpha).toInt(), (255 * c.alpha).toInt()) }), at))
            }
        }
        println("LESBAR Leiste über weissen Plakaten %.1f".format(worst)); assertTrue("$worst", worst >= 4.5f)
    }

    /** Ein langer Name und grosse Schrift: Die Frage oben auf der Seite der Freigaben steht trotzdem ganz da, und „Freigeben“ auch. */
    @Test @Config(fontScale = 1.3f) fun longNameFitsOnTheAccessPage() {
        login(); val name = "Maximilian-Alexander der Jüngere"
        ui.runOnUiThread { val kid = graph.user.addProfile(name, 3, child = true); ViewModelProvider(ui.activity)[NavViewModel::class.java].open(app.meinplayer.ui.Screen.Access(kid)) }
        see("Was darf $name"); pause(800); picture("langer-name")
        for (text in listOf("Was darf $name", "Ein Vorschlag ist schon", "Sender", "Filme", "Serien", "Suchen", "Freigeben")) {
            val n = ui.onAllNodesWithText(text, substring = true, useUnmergedTree = true).fetchSemanticsNodes().first { it.boundsInRoot.left < 700 }; val out = mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
            ui.runOnUiThread { n.config[androidx.compose.ui.semantics.SemanticsActions.GetTextLayoutResult].action!!(out) }
            assertTrue("„$text“ ${n.boundsInRoot} von ${n.size}", n.boundsInRoot.height >= n.size.height - 1 && !out.single().isLineEllipsized(out.single().lineCount - 1))
        }
    }
}

private val PLACES = listOf("Live-TV", "Filme", "Serien", "Suche", "Einstellungen")
