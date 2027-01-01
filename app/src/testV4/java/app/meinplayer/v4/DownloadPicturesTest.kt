package app.meinplayer.v4

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModelProvider
import androidx.window.layout.FoldingFeature
import androidx.window.layout.WindowLayoutInfo
import androidx.window.testing.layout.FoldingFeature
import androidx.window.testing.layout.WindowLayoutInfoPublisherRule
import app.meinplayer.BuildConfig
import app.meinplayer.data.Keys
import app.meinplayer.data.Progress
import app.meinplayer.downloads.Downloads.State
import app.meinplayer.downloads.Net
import app.meinplayer.showCovers
import app.meinplayer.ui.NavViewModel
import app.meinplayer.ui.Screen
import mockwebserver3.MockResponse
import okio.Buffer
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeFalse
import org.junit.Rule
import org.junit.Test
import org.robolectric.annotation.Config
import java.io.File
import java.io.RandomAccessFile
import java.util.concurrent.TimeUnit

/** Ein Rundgang durch alles, was man von den Downloads sieht, in jeder Grösse. Die Zahlen sind so, wie sie zu Hause wären. */
class DownloadPicturesTest : DownloadRobot() {
    @get:Rule(order = -2) val hinge = WindowLayoutInfoPublisherRule()
    private val nav get() = ViewModelProvider(ui.activity)[NavViewModel::class.java]
    private fun open(s: Screen) { main { nav.reset(s) }; ui.waitForIdle() }
    private fun appears(text: String) = until("„$text“ erscheint") { ui.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty() }
    private val total = 4_242_000_000L

    private fun tour(size: String, wide: Boolean = false) {
        if (wide && BuildConfig.HINGE) hinge.overrideWindowLayoutInfo(WindowLayoutInfo(listOf(FoldingFeature(ui.activity, state = FoldingFeature.State.FLAT, orientation = FoldingFeature.Orientation.VERTICAL))))
        fun pic(name: String) { settle(); ui.waitForIdle(); shot("$name-$size") }
        fun sheet(name: String) { settle(); ui.waitForIdle(); sheetShot("$name-$size") }
        fun click(text: String) { ui.onAllNodes(hasText(text) and hasClickAction()).onLast().performClick(); ui.waitForIdle() }
        /** Nichts ragt seitlich hinaus. */
        fun fits() { val w = ui.onAllNodes(isRoot()).onFirst().getUnclippedBoundsInRoot().right; ui.onAllNodes(hasClickAction() and SemanticsMatcher("Knopf") { it.config.getOrElseNullable(SemanticsProperties.ContentDescription) { null }?.any { t -> "löschen" in t || "Film herunterladen" == t || "Download" == t } == true }).let { all -> repeat(all.fetchSemanticsNodes().size) { i -> all[i].getUnclippedBoundsInRoot().let { b -> assertTrue("$b von $w", b.left >= 0.dp && b.right <= w) } } } }
        server.showCovers(ui.activity); server.scenes = true; begin()
        add("Das Boot", "Im Westen nichts Neues", "Metropolis"); main { d.add(dark, folgen.take(3), folgen) }; until("alles da") { d.all.value.size == 6 && d.all.value.all { it.state == State.DONE && it.item.poster } }
        net.value = Net(false); add("Lola rennt", "Nosferatu"); until("wartet") { state("Nosferatu") == State.PAUSED && book.holds("Nosferatu") }
        restart {
            var i = 0; val sizes = listOf(6_480_000_000L, 3_912_000_000L, 2_210_000_000L, 1_180_000_000L, 1_240_000_000L, 1_090_000_000L)
            book.writeText(book.readText().replace(Regex("\"total\":200000")) { "\"total\":${sizes[i++ % 6]}" }.replace(Regex("\"durationSecs\":4\\b"), "\"durationSecs\":5220"))
            val lola = Regex("\"id\":\"(d[^\"]+)\",\"extension\":\"mkv\",\"movie\":\\{\"id\":\\d+,\"name\":\"Lola").find(book.readText())!!.groupValues[1]
            book.writeText(book.readText().replace("\"id\":\"$lola\",", "\"id\":\"$lola\",\"total\":$total,"))
            RandomAccessFile(File(dir, "$lola.part"), "rw").use { it.setLength(1_450_000_000) }
            server.rate = 6500; server.filmSecs = 5220; server.episodeSecs = 3060
            server.film = { r -> val from = r.headers["Range"]?.substringAfter('=')?.substringBefore('-')?.toLong() ?: 0; MockResponse.Builder().code(206).addHeader("Content-Range", "bytes $from-${total - 1}/$total").body(Buffer().write(ByteArray(400_000))).throttleBody(2_000, 700, TimeUnit.MILLISECONDS).build() }
        }
        until("wieder da") { graph.repository.library.value?.movies?.isNotEmpty() == true && d.list.value.size == 8 }; main { d.space = { 38_400_000_000 } }
        main { graph.user.dismiss("willkommen") ; graph.user.introSeen(); val t = System.currentTimeMillis(); graph.user.saveProgress(Keys.movie(2), Progress(3_000_000, 5_220_000, t)); graph.user.saveProgress(Keys.episode(101), Progress(3_050_000, 3_060_000, t - 9_000, 1, 1, 1, "Geheimnisse", "mkv")) }
        open(Screen.Downloads); pic("01-seite-ohne-netz"); main { nav.back() }; appears("Kein Internet"); pic("02-start-ohne-netz")
        net.value = WIFI; until("lädt") { d.all.value.any { it.state == State.RUNNING && it.fraction > 0.3f } }; pic("03-start")
        open(Screen.Downloads); appears("Lädt"); pic("04-seite"); fits()
        ui.onAllNodes(hasScrollToNodeAction()).onLast().performScrollToNode(hasText("Staffel 1, Folge 3", substring = true)); pic("05-seite-unten"); fits()
        ui.onAllNodesWithContentDescription("Dark, Staffel 1, Folge 3 löschen").onLast().performClick(); appears("gelöscht"); pic("06-rueckgaengig"); click("Rückgängig")
        ui.onAllNodes(hasScrollToNodeAction()).onLast().performScrollToNode(hasText("Lola rennt")); ui.onAllNodes(hasText("Lola rennt") and hasClickAction()).onFirst().performClick(); appears("Nicht mehr laden"); sheet("07-stand"); ui.activity.let { main { nav.back() } }
        open(Screen.MovieDetail(4)); appears("Blutsbrüder"); pic("08-film-laedt"); fits()
        open(Screen.MovieDetail(2)); appears("Blutsbrüder"); pic("09-film-geladen")
        open(Screen.MovieDetail(9)); appears("Blutsbrüder"); pic("10-film"); fits(); ui.onAllNodes(hasContentDescription("Film herunterladen")).onLast().performClick(); appears("Etwa"); sheet("11-groesse"); click("Herunterladen"); until("bestellt") { d.list.value.any { it.item.title == "Victoria" } }
        open(Screen.SeriesDetail(dark.id)); appears("Folgen laden"); pic("12-serie")
        ui.onAllNodes(hasScrollToNodeAction() and SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange)).onLast().performScrollToNode(hasText("Mit") or hasText("Mehr wie diese")); pic("13-serie-folgen")
        ui.onAllNodes(hasScrollToNodeAction() and SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange)).onLast().let { it.performScrollToNode(hasText("Folgen laden", substring = true)); if (ui.onAllNodesWithText("Folgen laden", substring = true).onLast().getUnclippedBoundsInRoot().top > ui.onAllNodes(isRoot()).onFirst().getUnclippedBoundsInRoot().bottom / 2) it.performTouchInput { swipeUp(centerY, centerY - 120.dp.toPx(), 500) } }; settle(); click("Weitere 3 Folgen laden"); appears("Etwa"); sheet("14-drei-folgen"); main { nav.reset() }
        open(Screen.Settings); ui.onAllNodesWithText("Gesehene Folgen löschen").onLast().performScrollTo(); pic("15-einstellungen")
        main { d.all.value.forEach { d.remove(it.item.id) } }; until("leer") { d.list.value.isEmpty() }; open(Screen.Downloads); appears("Noch nichts geladen"); pic("16-leer")
    }

    private fun handy() = assumeFalse("Nur mit der App für Handy und Tablet", BuildConfig.HINGE)
    @Test @Config(qualifiers = "w360dp-h640dp-320dpi") fun small() = tour("360x640")
    @Test @Config(qualifiers = "w360dp-h640dp-320dpi", fontScale = 1.5f) fun smallBig() = tour("360x640-gross")
    @Test @Config(qualifiers = "w430dp-h932dp-320dpi") fun large() = tour("430x932")
    @Test @Config(qualifiers = INSIDE) fun inside() = tour(if (BuildConfig.HINGE) "fold-offen" else "800x1280", wide = true)
    @Test @Config(qualifiers = INSIDE, fontScale = 1.5f) fun insideBig() = tour(if (BuildConfig.HINGE) "fold-offen-gross" else "800x1280-gross", wide = true)
    @Test @Config(qualifiers = "w960dp-h600dp-land-240dpi") fun tablet() { handy(); tour("960x600", wide = true) }
    @Test @Config(qualifiers = "w1280dp-h800dp-land-240dpi") fun tabletLarge() { handy(); tour("1280x800", wide = true) }
}
