package app.meinplayer.v4

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicText
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModelProvider
import androidx.window.layout.FoldingFeature
import androidx.window.layout.WindowLayoutInfo
import androidx.window.testing.layout.FoldingFeature
import androidx.window.testing.layout.WindowLayoutInfoPublisherRule
import app.meinplayer.AppRobot
import app.meinplayer.BuildConfig
import app.meinplayer.data.Keys
import app.meinplayer.data.Progress
import app.meinplayer.playback.Playable
import app.meinplayer.showCovers
import app.meinplayer.ui.Ambience
import app.meinplayer.ui.Colors
import app.meinplayer.ui.NavViewModel
import app.meinplayer.ui.OnStage
import app.meinplayer.ui.Screen
import app.meinplayer.ui.WholeWords
import app.meinplayer.ui.ambiences
import app.meinplayer.ui.coverOf
import app.meinplayer.ui.moodOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.robolectric.annotation.Config


/** Ruhige Bühne: Startseite, zwei klare Seiten und Schrift, die jeder lesen kann. */
@Config(sdk = [35], qualifiers = INSIDE)
class StageTest : AppRobot() {
    @get:Rule(order = -1) val hinge = WindowLayoutInfoPublisherRule()
    private val nav get() = ViewModelProvider(ui.activity)[NavViewModel::class.java]
    private val library get() = graph.repository.library.value!!
    private fun bend(state: FoldingFeature.State, way: FoldingFeature.Orientation) {
        hinge.overrideWindowLayoutInfo(WindowLayoutInfo(listOf(FoldingFeature(ui.activity, state = state, orientation = way)))); ui.waitForIdle()
    }
    private fun flat() = bend(FoldingFeature.State.FLAT, FoldingFeature.Orientation.VERTICAL)
    private fun count(text: String) = ui.onAllNodesWithText(text).fetchSemanticsNodes().size
    private fun shown(description: String) = ui.onAllNodesWithContentDescription(description).fetchSemanticsNodes().isNotEmpty()
    private fun settle() { val end = System.nanoTime() + 1_500_000_000; until { System.nanoTime() > end } }

    /** Wer schon eine Weile schaut. */
    private fun used() {
        ui.runOnUiThread {
            graph.user.toggleFavorite(Keys.live("zdf")); graph.user.toggleFavorite(Keys.live("daserste")); graph.user.addRecent("rtl"); graph.user.introSeen()
            graph.user.saveProgress(Keys.movie(2), Progress(3_000_000, 8_000_000, System.currentTimeMillis()))
            graph.user.saveProgress(Keys.episode(101), Progress(3_000_000, 3_060_000, 1, 1, 1, 1, "Geheimnisse", "mkv"))
        }
        until { nav.picks != null }; waitFor("Mach da weiter, wo du warst")
    }

    private fun stageStands(bottom: androidx.compose.ui.unit.Dp) {
        val hero = ui.onAllNodesWithText("Mach da weiter, wo du warst").onFirst().getBoundsInRoot()
        val list = ui.onNodeWithText("Jetzt im Fernsehen").getBoundsInRoot()
        assertTrue("Der Vorschlag bleibt links vom Scharnier", hero.right <= SEAM.dp)
        assertTrue("Die Sender stehen rechts davon", list.left >= SEAM.dp)
        for (name in listOf("ZDF", "Das Erste")) {
            val b = ui.onAllNodesWithText(name, substring = true).onFirst().getBoundsInRoot()
            assertTrue("$name ohne Blättern: $b", b.top > list.top && b.bottom < bottom)
        }
    }

    @Test fun freshHomeShowsContentFirst() {
        login(); flat(); until { nav.picks != null }
        waitFor("Deine Startseite lernt dich kennen"); settle()
        shot("90-start-neu")
        val hint = ui.onNodeWithText("Deine Startseite lernt dich kennen", useUnmergedTree = true)
        hint.assertIsDisplayed()
        assertTrue("Erst der Inhalt, dann der Hinweis", hint.getBoundsInRoot().top > ui.onNodeWithText("Jetzt im Fernsehen").getBoundsInRoot().bottom + 200.dp)
        assertEquals("Nie zwei Hinweise zugleich", 0, count("Für die ganze Familie"))
        ui.onNodeWithContentDescription("Hinweis schliessen").performClick()
        until { count("Deine Startseite lernt dich kennen") == 0 }
        waitFor("Für die ganze Familie"); shot("90b-start-familie")
        ui.onNodeWithContentDescription("Hinweis schliessen").performClick()
        until { count("Für die ganze Familie") == 0 }
        assertTrue(!shown("Hinweis schliessen"))
    }

    @Test fun homeIsAStage() {
        server.showCovers(ui.activity)
        login(); flat(); used(); settle()
        shot("91-start-buehne")
        stageStands(600.dp)
        // Ein Tipp in der Liste schaltet ein.
        ui.onAllNodesWithText("ZDF", substring = true).onFirst().performClick()
        until { (graph.player.state.value.item as? Playable.Live)?.channel?.key == "zdf" }
    }

    @Test fun homeOnTheTable() {
        needsHinge()
        login(); used()
        bend(FoldingFeature.State.HALF_OPENED, FoldingFeature.Orientation.HORIZONTAL); settle()
        shot("92-start-aufgestellt")
        stageStands(441.dp)
        ui.onAllNodesWithText("Weiterschauen").onFirst().getBoundsInRoot().let { assertTrue("$it", it.bottom <= 441.dp) }
    }

    @Test @Config(qualifiers = OUTSIDE) fun homeOutside() {
        login(); until { nav.picks != null }; waitFor("Deine Startseite lernt dich kennen"); settle()
        shot("93-aussen-neu")
        ui.onNodeWithText("Deine Startseite lernt dich kennen", useUnmergedTree = true).assertIsDisplayed()
        assertEquals(0, count("Für die ganze Familie"))
        ui.onNodeWithContentDescription("Hinweis schliessen").performClick(); waitFor("Profil anlegen"); shot("93b-aussen-familie")
        used(); settle(); shot("94-aussen-start")
    }

    /** Wer am Fernseher schaut, lässt die Startseite offen und schaltet von dort weiter. */
    @Test fun listStaysPutWhileSwitching() {
        login(); flat(); used(); settle()
        fun place(name: String) = ui.onAllNodesWithText("$name  ·", substring = true).onFirst().getBoundsInRoot().top
        val before = listOf("RTL", "SAT.1", "VOX").map(::place)
        ui.runOnUiThread { graph.user.addRecent("vox") }; settle()
        assertEquals(before, listOf("RTL", "SAT.1", "VOX").map(::place))
    }

    /** Ein Kind mit einem einzigen Sender sieht keine leere Liste. */
    @Test fun childWithOneChannel() {
        login(); flat(); until { nav.picks != null }
        ui.runOnUiThread {
            val mia = graph.user.addProfile("Mia", 1, child = true)
            graph.user.editProfile(mia) { it.copy(access = app.meinplayer.core.KidsPolicy.suggestion(graph.repository.catalog.value!!).copy(confirmed = true)) }
            graph.switchProfile(mia)
        }
        until { graph.repository.library.value?.profileId == graph.user.active.id && nav.picks != null }
        waitFor("Jetzt im Fernsehen"); settle(); shot("102-kind")
        assertEquals(1, library.channels.size)
        ui.onAllNodesWithText(library.channels.first().name, substring = true).onFirst().assertIsDisplayed()
        val hero = ui.onNodeWithText("Ansehen").getBoundsInRoot(); val list = ui.onNodeWithText("Jetzt im Fernsehen").getBoundsInRoot()
        assertTrue("Die Reihe steht unter dem Vorschlag statt in einer leeren Liste daneben", list.top > hero.bottom)
        val card = ui.onNodeWithText("Ansehen").fetchSemanticsNode().boundsInRoot.right / ui.density.density
        assertTrue("Der Vorschlag hält Abstand zum Rand: $card", card <= WIDTH - 24)
        assertEquals("Hinweise zum Anlegen von Profilen gehen ein Kind nichts an", 0, count("Für die ganze Familie"))
    }

    /** Das Schlimmste auf einmal: weisses Plakat, langer Titel, grosse Schrift, wenig Höhe. */
    private fun brightPoster(name: String) {
        server.showCovers(ui.activity)
        server.painter = { _, _ -> java.io.ByteArrayOutputStream().also { out -> android.graphics.Bitmap.createBitmap(200, 300, android.graphics.Bitmap.Config.ARGB_8888).run { eraseColor(-1); compress(android.graphics.Bitmap.CompressFormat.PNG, 100, out) } }.toByteArray() }
        login()
        ui.runOnUiThread { graph.user.introSeen(); graph.user.saveProgress(Keys.movie(library.movies.first { it.name == "Im Westen nichts Neues" }.id), Progress(3_000_000, 8_000_000, System.currentTimeMillis())) }
        waitFor("Mach da weiter")
        onHinge { bend(FoldingFeature.State.HALF_OPENED, FoldingFeature.Orientation.HORIZONTAL) }; settle(); shot(name)
        val button = ui.onAllNodesWithText("Weiterschauen").onFirst().getBoundsInRoot()
        assertTrue("Der Knopf bleibt ganz und über dem Knick: $button", button.bottom <= (if (BuildConfig.HINGE) 441 else HEIGHT).dp && button.bottom - button.top >= 48.dp)
        val text = ui.onNodeWithText("Mach da weiter", substring = true, useUnmergedTree = true).getBoundsInRoot()
        val image = android.graphics.BitmapFactory.decodeFile("${System.getProperty("bilder")}/$name.png")
        val dot = image.width / WIDTH.toFloat()
        for (y in listOf(text.top, (text.top + text.bottom) / 2, text.bottom)) readable("Grund auf Höhe $y", OnStage, Color(image.getPixel(((text.left.value - 8) * dot).toInt(), (y.value * dot).toInt())))
    }
    @Test fun brightPosterStaysReadable() = brightPoster("103-hell")
    @Test @Config(fontScale = 1.5f) fun brightPosterStaysReadableBig() = brightPoster("103-hell-gross")
    @Test @Config(fontScale = 2f) fun brightPosterStaysReadableHuge() = brightPoster("103-hell-riesig")

    /** Auf der Seite eines Titels: Auch wo ein langer Name hoch hinaufreicht, liegt kein helles Bild mehr dahinter. */
    private fun brightHeader(name: String, pane: Float) {
        server.showCovers(ui.activity)
        server.painter = { _, _ -> java.io.ByteArrayOutputStream().also { out -> android.graphics.Bitmap.createBitmap(300, 300, android.graphics.Bitmap.Config.ARGB_8888).run { eraseColor(-1); compress(android.graphics.Bitmap.CompressFormat.PNG, 100, out) } }.toByteArray() }
        login(); if (pane > 0) flat()
        ui.runOnUiThread { nav.open(Screen.MovieDetail(library.movies.first { it.name == "Im Westen nichts Neues" }.id)) }; waitFor("Abspielen"); settle(); shot(name)
        val text = ui.onAllNodes(hasText("Im Westen nichts Neues") and isHeading()).fetchSemanticsNodes().map { it.boundsInRoot }.first { it.left > pane * ui.density.density }
        val image = android.graphics.BitmapFactory.decodeFile("${System.getProperty("bilder")}/$name.png")
        for (y in listOf(text.top, (text.top + text.bottom) / 2, text.bottom)) readable("Titel auf Höhe $y", Colors.onSurface, Color(image.getPixel((text.left - 4).toInt(), y.toInt())))
        readable("Jahr unter dem Titel", Colors.onSurfaceVariant, Color(image.getPixel((text.left - 4).toInt(), (text.bottom + 14 * ui.density.density).toInt())))
    }
    @Test fun brightHeaderStaysReadable() = brightHeader("106-hell-film", SEAM.toFloat())
    @Test @Config(fontScale = 1.5f) fun brightHeaderStaysReadableBig() = brightHeader("106-hell-film-gross", SEAM.toFloat())
    @Test @Config(qualifiers = OUTSIDE) fun brightHeaderStaysReadableOutside() = brightHeader("106-hell-film-aussen", 0f)

    @Test @Config(fontScale = 2f) fun hugeLettersInside() { login(); flat(); used(); settle(); shot("104-riesig-start"); tabsCarryTheirWords(); stageStands(640.dp) }
    @Test @Config(qualifiers = OUTSIDE, fontScale = 2f) fun hugeLettersOutside() { login(); used(); settle(); shot("105-riesig-aussen"); tabsCarryTheirWords() }

    /** Das Kreuz steht über dem, was es schliesst. */
    @Test fun rightPageHasItsOwnHeader() {
        login(); flat(); tap("Filme"); waitFor("Lola rennt")
        assertTrue("Die Überschrift steht über dem Inhalt, nicht über der Leiste", ui.onAllNodes(hasText("Filme") and isHeading()).onFirst().getBoundsInRoot().left >= 96.dp)
        tap("Lola rennt"); waitFor("Abspielen"); settle(); shot("95-film-neben-liste")
        assertTrue(ui.onNodeWithContentDescription("Zurück").getBoundsInRoot().left >= SEAM.dp)
        ui.onNode(hasText("Film") and isHeading()).assertIsDisplayed()
        ui.onNodeWithContentDescription("Profil wechseln").assertIsDisplayed()
        ui.runOnUiThread { ui.activity.onBackPressedDispatcher.onBackPressed() }; ui.waitForIdle()
        assertTrue(nav.stack.isEmpty()); assertTrue(!shown("Zurück"))
        ui.onNodeWithContentDescription("Profil wechseln").assertIsDisplayed()
        tap("Serien"); waitFor("Dark"); settle(); shot("96-serien")
    }

    @Test fun homeNarrowsBesideATitle() {
        server.showCovers(ui.activity)
        login(); flat(); used()
        ui.runOnUiThread { nav.open(Screen.SeriesDetail(1)) }; waitFor("Geheimnisse"); settle()
        shot("97-start-neben-serie")
        assertTrue(ui.onAllNodesWithText("Mach da weiter, wo du warst").onFirst().getBoundsInRoot().right <= SEAM.dp)
    }

    /** „Systemspreng/er“ gab es wirklich. Auf jedem Plakat, das in eine Reihe passt, bleibt jedes Wort ganz. */
    @Test fun wordsStayWhole() {
        val seen = mutableMapOf<String, TextLayoutResult>()
        val names = listOf("Systemsprenger", "Tatortreiniger", "Im Westen nichts Neues", "Das Leben der Anderen")
        ui.runOnUiThread { ui.activity.setContentView(androidx.compose.ui.platform.ComposeView(ui.activity).apply { setContent {
            androidx.compose.foundation.layout.Box { for (width in listOf(84, 100, 124)) for (name in names) BasicText(
                name, Modifier.size(width.dp, 120.dp), style = TextStyle(fontWeight = FontWeight.Bold), maxLines = 5, autoSize = WholeWords, onTextLayout = { seen["$name $width"] = it },
            ) }
        } }) }
        ui.waitForIdle()
        assertEquals(12, seen.size)
        for ((name, t) in seen) for (line in 0 until t.lineCount - 1) {
            val text = t.layoutInput.text.text; val end = t.getLineEnd(line)
            assertTrue("$name zerrissen: ${text.take(end)}|", end >= text.length || !text[end - 1].isLetterOrDigit() || !text[end].isLetterOrDigit())
        }
        for ((name, t) in seen) assertTrue("$name: ${t.size}, ${t.layoutInput.style.fontSize}, ${t.lineCount} Zeilen, ${t.didOverflowWidth} ${t.didOverflowHeight}", !t.hasVisualOverflow)
    }

    /** Alle Tasten der Leiste: gross genug zum Treffen, und kein Wort ragt über seine hinaus. */
    private fun tabsCarryTheirWords() {
        for (label in listOf("Start", "Live-TV", "Filme", "Serien", "Suche")) {
            val tab = ui.onAllNodes(hasText(label) and isSelectable()).onFirst()
            tab.assertIsDisplayed().assertHeightIsAtLeast(48.dp).assertWidthIsAtLeast(48.dp)
            val word = ui.onAllNodes(hasText(label) and SemanticsMatcher.keyNotDefined(SemanticsProperties.Heading), useUnmergedTree = true).onFirst().getBoundsInRoot()
            val room = tab.getBoundsInRoot()
            assertTrue("$label: $word in $room", word.left >= room.left && word.right <= room.right && word.bottom <= room.bottom)
            assertTrue("$label wächst mit", word.bottom - word.top >= 17.dp)
        }
    }

    @Test @Config(fontScale = 1.5f) fun bigLettersInside() {
        login(); flat(); used(); settle(); shot("98-gross-start")
        tabsCarryTheirWords(); stageStands(640.dp)
        ui.onAllNodesWithText("Weiterschauen").onFirst().assertIsDisplayed()
        tap("Filme"); waitFor("Lola rennt"); tap("Lola rennt"); waitFor("Abspielen"); settle(); shot("99-gross-film")
        tap("Live-TV"); waitFor("Live ansehen"); shot("99-gross-live")
    }

    @Test @Config(qualifiers = OUTSIDE, fontScale = 1.5f) fun bigLettersOutside() {
        login(); used(); settle(); shot("100-gross-aussen"); tabsCarryTheirWords()
        tap("Filme"); waitFor("Lola rennt"); settle(); shot("101-gross-aussen-filme")
        // Zwei breite Plakate nebeneinander, und der Titel darunter passt ganz.
        val title = "Der Schuh des Manitu"
        val seen = mutableListOf<TextLayoutResult>()
        ui.onAllNodesWithText(title, useUnmergedTree = true).fetchSemanticsNodes().first().config[androidx.compose.ui.semantics.SemanticsActions.GetTextLayoutResult].action!!(seen)
        assertTrue("$title ist abgeschnitten", !seen.first().hasVisualOverflow && !seen.first().isLineEllipsized(seen.first().lineCount - 1))
    }

    @Test fun rowsOfTitlesStayPut() {
        login(); flat(); tap("Filme"); waitFor("Lola rennt")
        // Titel und Jahr stehen schon ohne Bild unter dem Plakat, in derselben Reihenfolge wie danach.
        ui.onNode(hasText("Lola rennt") and hasText(library.movies.first { it.name == "Lola rennt" }.year.toString())).assertIsDisplayed()
    }

    // ---- Lesbar? ----

    private fun contrast(text: Color, ground: Color): Float {
        val a = text.compositeOver(ground).luminance() + 0.05f; val b = ground.luminance() + 0.05f
        return maxOf(a, b) / minOf(a, b)
    }
    private fun readable(what: String, text: Color, ground: Color) = contrast(text, ground).let { assertTrue("$what: $it", it >= 4.5f) }

    @Test fun everythingIsReadable() {
        val c = Colors
        for ((name, ground) in listOf("Seite" to c.background, "Blatt" to c.surfaceContainerLow, "Karte" to c.surfaceContainer, "hohe Karte" to c.surfaceContainerHigh)) {
            readable("Text auf $name", c.onSurface, ground); readable("Leises auf $name", c.onSurfaceVariant, ground); readable("Sekundär auf $name", c.secondary, ground)
        }
        readable("Knopf", c.onPrimary, c.primary)
        // Die hellsten Farben, die ein Plakat hergeben kann, in allen Tönen.
        val moods = (0 until 360 step 15).flatMap { h -> listOf(0.4f, 1f).map { s -> moodOf(IntArray(64) { android.graphics.Color.HSVToColor(floatArrayOf(h.toFloat(), s, 1f)) })!! } } +
            ambiences + listOf("Dark", "Lola rennt", "Systemsprenger", "Stromberg").map(::coverOf)
        val light = Color.White.copy(alpha = 0.13f)
        for (m: Ambience in moods) {
            readable("Titel im hellsten Eck", Color.White, light.compositeOver(m.top)); readable("Leises im Schatten", OnStage, m.bottom)
            readable("Leises auf der Karte", OnStage, light.copy(alpha = 0.10f).compositeOver(m.top))
            // Rechts neben der Liste liegt die Farbe des Titels über dem Blatt.
            val pane = m.top.copy(alpha = 0.55f).compositeOver(m.bottom.copy(alpha = 0.35f).compositeOver(c.surfaceContainerLow))
            readable("Leises auf dem Blatt", c.onSurfaceVariant, pane)
        }
    }

    @Test fun neighboursLookDifferent() {
        val a = coverOf("Im Westen nichts Neues"); val b = coverOf("Good Bye, Lenin!")
        assertNotEquals(a.top, b.top)
        assertEquals("Derselbe Name sieht immer gleich aus", a.top, coverOf("Im Westen nichts Neues").top)
    }
}
