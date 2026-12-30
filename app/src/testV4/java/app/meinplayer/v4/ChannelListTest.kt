package app.meinplayer.v4

import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import androidx.lifecycle.ViewModelProvider
import androidx.window.layout.FoldingFeature
import androidx.window.layout.WindowLayoutInfo
import androidx.window.testing.layout.FoldingFeature
import androidx.window.testing.layout.WindowLayoutInfoPublisherRule
import app.meinplayer.AppRobot
import app.meinplayer.core.PrimeTime
import app.meinplayer.showCovers
import app.meinplayer.ui.Tab
import app.meinplayer.ui.short
import app.meinplayer.data.Keys
import app.meinplayer.playback.CastState
import app.meinplayer.playback.Playable
import app.meinplayer.playback.Status
import app.meinplayer.ui.LIST_HINT
import app.meinplayer.ui.NavViewModel
import app.meinplayer.ui.Rebuilds
import app.meinplayer.ui.Screen
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.util.TimeZone


/** Live-TV auf dem Fold: viele Sender auf einen Blick, daneben das Programm. */
@Config(sdk = [35], qualifiers = INSIDE)
class ChannelListTest : AppRobot() {
    @get:Rule(order = -1) val hinge = WindowLayoutInfoPublisherRule()
    private val nav get() = ViewModelProvider(ui.activity)[NavViewModel::class.java]
    private val library get() = graph.repository.library.value!!
    private val playing get() = (graph.player.state.value.item as? Playable.Live)?.channel?.key

    private fun fold(way: FoldingFeature.Orientation = FoldingFeature.Orientation.VERTICAL, state: FoldingFeature.State = FoldingFeature.State.FLAT) {
        hinge.overrideWindowLayoutInfo(WindowLayoutInfo(listOf(FoldingFeature(ui.activity, state = state, orientation = way)))); ui.waitForIdle()
    }
    private fun row(name: String) = ui.onAllNodes(hasText(name) and hasClickAction()).onFirst()
    private fun label(name: String) = row(name).fetchSemanticsNode().config[SemanticsActions.OnClick].label
    private fun selected(name: String) = row(name).fetchSemanticsNode().config.getOrNull(SemanticsProperties.Selected)
    private fun full(name: String) = row(name).fetchSemanticsNode().config[SemanticsProperties.Text].any { "Danach" in it.text }
    /** Alle Senderzeilen, die gerade zu sehen sind, mit ihren Texten. */
    private fun lines() = ui.onAllNodes(hasClickAction() and SemanticsMatcher.keyIsDefined(SemanticsProperties.Selected)).fetchSemanticsNodes()
        .filter { it.config[SemanticsActions.OnClick].label == "Programm zeigen" }.map { it.config.getOrNull(SemanticsProperties.Text).orEmpty() }.also { check(it.size >= 8) }
    private fun shows(text: String) = until { ui.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }
    private fun hint() = ui.onAllNodesWithText("Antippen zeigt das Programm. Das Dreieck schaltet ein.").fetchSemanticsNodes().isNotEmpty()
    private fun live(text: String = "Danach") { ui.onAllNodesWithText("Live-TV").onLast().performClick(); waitFor(text) }
    private fun px(dp: Int) = dp * ui.density.density
    private fun settled(rows: Int = 8) = until { ui.onAllNodesWithText("noch ", substring = true).fetchSemanticsNodes().size >= rows }
    private val zone = TimeZone.getDefault()
    /** Hier ist es immer zwischen 15 und 16 Uhr: Der Abend kommt erst noch. */
    private fun afternoon() { TimeZone.setDefault(TimeZone.getTimeZone("GMT%+03d:00".format(Math.floorMod(15 - (System.currentTimeMillis() / 3_600_000 % 24).toInt() + 11, 24) - 11))) }
    @After fun quiet() { Rebuilds.heard = null; TimeZone.setDefault(zone) }

    @Test fun manyChannelsAtOnce() {
        login(); fold()
        ui.runOnUiThread { graph.user.dismiss(LIST_HINT); graph.user.toggleFavorite(Keys.live("rtl")) }
        live(); settled(); shot("L1-innen")
        val below = library.channels.filter { c -> ui.onAllNodesWithContentDescription("${c.name} einschalten").fetchSemanticsNodes().isNotEmpty() && row(c.name).getBoundsInRoot().let { it.bottom <= HEIGHT.dp && it.height >= 76.dp } }
        assertTrue("$below", below.size >= 8)
        for (c in below) {
            assertTrue(row(c.name).getBoundsInRoot().height in 76.dp..88.dp)
            ui.onNodeWithContentDescription("${c.name} einschalten").getBoundsInRoot().let { assertTrue(it.width >= 48.dp && it.height >= 48.dp && it.right <= SEAM.dp) }
        }
        assertEquals("Programm zeigen", label("ZDF"))
    }

    /** Die Zeile ist vom ersten Bild an so hoch wie mit Programm, auch bei grosser Schrift. */
    @Test fun nothingJumpsWhileLoading() = steady()
    @Test fun nothingJumpsInLargeType() { RuntimeEnvironment.setFontScale(1.5f); ui.activityRule.scenario.recreate(); steady() }

    private fun steady() {
        login(); fold()
        ui.mainClock.autoAdvance = false
        ui.onAllNodesWithText("Live-TV").onLast().performClick()
        repeat(6) { ui.mainClock.advanceTimeByFrame() }
        // Was schon die Startseite geladen hat, steht sofort da und zählt hier nicht.
        val empty = library.channels.map { it.name }.first { ui.onAllNodes(hasText(it) and hasClickAction()).fetchSemanticsNodes().isNotEmpty() && !full(it) }
        val before = row(empty).getBoundsInRoot()
        ui.mainClock.autoAdvance = true
        until { full(empty) }
        assertEquals(empty, before, row(empty).getBoundsInRoot())
        // Und die letzte Zeile ist nicht angeschnitten: Kleine Schrift wächst bei grosser Einstellung stärker.
        val next = ui.onAllNodesWithText("Danach ", substring = true, useUnmergedTree = true).onFirst()
        assertEquals(next.getUnclippedBoundsInRoot(), next.getBoundsInRoot())
    }

    @Test fun sameHeightWithoutAProgram() {
        server.epgEmpty = true; login(); fold(); live("Keine Programmangaben")
        until { ui.onAllNodesWithText("Keine Programmangaben").fetchSemanticsNodes().size >= 7 }
        assertTrue(row("ZDF").getBoundsInRoot().height in 76.dp..88.dp)
        shot("L7-ohne-programm")
    }

    @Test fun tapShowsAndTriangleSwitchesOn() {
        login(); fold(); live(); settled()
        assertTrue(hint()); shot("L2-hinweis")
        assertEquals(true, selected("Das Erste")); assertEquals(false, selected("ZDF"))
        row("ZDF").performClick(); ui.waitForIdle()
        assertNull("Ein Tipp auf die Zeile schaltet nichts ein", graph.player.state.value.item)
        assertEquals(listOf(Screen.Guide("zdf")), nav.stack.toList()); assertEquals(true, selected("ZDF"))
        until { !hint() }
        assertTrue(LIST_HINT in graph.user.data.value.dismissed)
        ui.onNodeWithContentDescription("RTL einschalten").performClick(); ui.waitForIdle()
        assertEquals("rtl", playing)
        assertEquals("Rechts steht danach derselbe Sender", listOf(Screen.Guide("rtl")), nav.stack.toList())
        // Am Fernseher läuft er weiter, während man in der Liste blättert.
        ui.runOnUiThread { cast.connect() }; until { cast.loads.isNotEmpty() }
        ui.runOnUiThread { cast.state.value = CastState(Status.PLAYING, 0, 0); graph.player.collapse() }; ui.waitForIdle()
        ui.onAllNodesWithContentDescription("Läuft gerade bei dir", useUnmergedTree = true).assertCountEquals(1)
        shot("L3-laeuft")
    }

    @Test fun triangleAlsoEndsTheHint() {
        login(); fold(); live()
        ui.onNodeWithContentDescription("ZDF einschalten").performClick(); ui.waitForIdle()
        assertEquals("zdf", playing); assertTrue(LIST_HINT in graph.user.data.value.dismissed)
    }

    @Test fun rightSideTellsMoreAndNothingTwice() {
        login(); fold(); live(); settled(); row("ZDF").performClick()
        shows("Von Anfang an ansehen"); shows("Rückblick 3 Tage"); shot("L4-rechts")
        val right = ui.onAllNodesWithText("Tatort: Borowski und das Meer", useUnmergedTree = true).fetchSemanticsNodes().count { it.boundsInRoot.left > px(SEAM) && it.boundsInRoot.top < px(400) }
        assertEquals("Die laufende Sendung steht rechts nur einmal", 1, right)
        ui.onNodeWithContentDescription("Zu Favoriten hinzufügen").performClick(); ui.waitForIdle()
        assertEquals(listOf("live:zdf"), graph.user.data.value.favorites)
        ui.onAllNodes(hasText("Rückblick 3 Tage") and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab)).onFirst().performClick()
        until { ui.onAllNodesWithContentDescription("Tagesschau ansehen").fetchSemanticsNodes().isNotEmpty() }; shot("L5-rueckblick")
        ui.onAllNodesWithContentDescription("Tagesschau ansehen").onFirst().performClick(); ui.waitForIdle()
        assertTrue(graph.player.state.value.item is Playable.CatchUp)
    }

    @Test fun eveningUsesTheSameRow() {
        afternoon(); login(); fold(); live(); settled()
        val before = row("ZDF").getBoundsInRoot().height
        ui.onNode(hasText("20:15", substring = true) and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab)).performClick()
        until { row("ZDF").fetchSemanticsNode().config[SemanticsProperties.Text].let { t -> t.none { it.text.isEmpty() } && t.none { "noch " in it.text } } }
        assertEquals(before, row("ZDF").getBoundsInRoot().height)
        row("ZDF").performClick()
        // Rechts steht die Sendung von 20:15 gross oben, der Knopf darüber bleibt stehen.
        val evening = PrimeTime.evening(System.currentTimeMillis() / 1000) + 300
        until { ui.onAllNodesWithText("Heute, ", substring = true).fetchSemanticsNodes().isNotEmpty() }
        ui.onAllNodesWithText("Heute, ", substring = true).onFirst().assertIsDisplayed()
        val big = ui.onAllNodesWithText(server.titleAt(evening), useUnmergedTree = true).fetchSemanticsNodes().filter { it.boundsInRoot.left > px(SEAM) }.minBy { it.boundsInRoot.top }
        assertTrue("Der Titel ist mehr als eine Zeile der Liste", big.boundsInRoot.top < px(260)); ui.onNodeWithText("Live ansehen").assertIsDisplayed()
        shows("Rückblick 3 Tage"); shot("L6-abend")
        tap("Jetzt"); until { ui.onAllNodesWithText("Von Anfang an ansehen").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithText("Von Anfang an ansehen").assertIsDisplayed()
        assertNull(graph.player.state.value.item)
        ui.onNodeWithContentDescription("ZDF einschalten").assertIsDisplayed()
    }

    /** Reicht das Programm nicht bis zum Abend, steht das da, statt dass rechts wortlos etwas anderes erscheint. */
    @Test fun eveningNotKnownYet() {
        server.epgStep = 60; afternoon(); login(); fold(); live("Tatort")
        ui.onNode(hasText("20:15", substring = true) and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab)).performClick()
        shows("Für 20:15 gibt es noch keine Programmangaben."); shows("Keine Programmangaben"); shot("L17-abend-unbekannt")
    }

    @Test @Config(qualifiers = OUTSIDE) fun coverSwitchesOnAtOnce() {
        login(); live(); settled(5); shot("L8-aussen")
        assertTrue("Der Hinweis stimmt nur aufgeklappt", !hint())
        assertEquals("Einschalten", label("ZDF")); assertNull(selected("ZDF"))
        ui.onNodeWithContentDescription("Programm von ZDF").performClick()
        waitFor("Live ansehen"); shows("Rückblick 3 Tage"); shot("L9-aussen-programm")
        assertNull(graph.player.state.value.item)
        ui.onNodeWithContentDescription("Zurück").performClick(); ui.waitForIdle()
        row("ZDF").performClick(); ui.waitForIdle()
        assertEquals("zdf", playing); assertTrue(LIST_HINT !in graph.user.data.value.dismissed)
    }

    @Test @Config(qualifiers = OUTSIDE) fun coverShowsWhatComesInTheEvening() {
        afternoon(); login(); live(); settled(5)
        ui.onNode(hasText("20:15", substring = true) and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab)).performClick()
        until { label("ZDF") == "Programm zeigen" }
        row("ZDF").performClick(); shows("Live ansehen"); assertNull(graph.player.state.value.item)
    }

    @Test fun largeTypeInside() { RuntimeEnvironment.setFontScale(1.5f); ui.activityRule.scenario.recreate(); login(); fold(); live(); settledLarge(); shot("L10-innen-gross") }
    @Test @Config(qualifiers = OUTSIDE) fun largeTypeOutside() {
        RuntimeEnvironment.setFontScale(1.5f); ui.activityRule.scenario.recreate(); login(); live(); settledLarge(); shot("L11-aussen-gross")
        ui.onNodeWithContentDescription("Programm von ZDF").performClick(); shows("Rückblick 3 Tage"); shot("L12-aussen-programm-gross")
    }
    private fun settledLarge() = until { ui.onAllNodesWithText("noch ", substring = true).fetchSemanticsNodes().size >= 4 }

    /** Auch bei langen Sendungen und grosser Schrift bleibt vom Balken etwas übrig, und mit Fernseher passt der grosse Knopf. */
    @Test fun longShowsInLargeType() {
        server.epgStep = 8400; server.logos = true
        RuntimeEnvironment.setFontScale(1.5f); ui.activityRule.scenario.recreate(); server.showCovers(ui.activity); login(); fold()
        ui.runOnUiThread { cast.connect(); graph.user.dismiss(LIST_HINT) }; live(); waitFor("noch 115 Min.")
        val bars = ui.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.ProgressBarRangeInfo), useUnmergedTree = true)
        until { bars.fetchSemanticsNodes().size >= 5 }; shot("L14-lang-gross")
        for (b in bars.fetchSemanticsNodes().filter { !it.boundsInRoot.isEmpty }) assertTrue("${b.boundsInRoot}", b.boundsInRoot.width >= px(24))
        assertEquals(listOf("1 Min.", "119 Min.", "2 Std.", "3 Std."), listOf(5L, 119 * 60L, 120 * 60L, 160 * 60L).map(::short))
    }

    @Test fun logosFit() { server.logos = true; server.showCovers(ui.activity); login(); fold(); live(); settled(); shot("L15-logos") }

    /** Einen Sender anzusehen führt nirgendwohin: kein Pfeil zurück, das Profil bleibt erreichbar, und Zurück geht zum Start. */
    @Test fun lookingAroundIsNotAPage() {
        login(); fold(); live(); row("ZDF").performClick(); row("RTL").performClick(); ui.waitForIdle()
        ui.onAllNodesWithContentDescription("Zurück").assertCountEquals(0)
        ui.onNodeWithContentDescription("Profil wechseln").assertIsDisplayed()
        ui.runOnUiThread { ui.activity.onBackPressedDispatcher.onBackPressed() }; ui.waitForIdle()
        assertEquals(Tab.HOME, nav.tab); assertTrue(nav.stack.isEmpty())
    }

    /** Aus Versehen das Herz angetippt: Der Sender bleibt rechts stehen, bis man einen anderen wählt. */
    @Test fun lastHeartKeepsTheChannel() {
        login(); fold()
        ui.runOnUiThread { graph.user.toggleFavorite(Keys.live("zdf")); graph.user.toggleFavorite(Keys.live("rtl")); nav.liveCategory = app.meinplayer.ui.FAVORITES }
        live(); settledFew()
        val shown = library.channels.first { it.key in setOf("zdf", "rtl") && selected(it.name) == true }
        ui.onNodeWithContentDescription("Aus Favoriten entfernen").performClick(); ui.waitForIdle()
        assertEquals(listOf(Screen.Guide(shown.key)), nav.stack.toList())
        ui.onNodeWithContentDescription("Zu Favoriten hinzufügen").performClick(); ui.waitForIdle()
        assertEquals(2, graph.user.data.value.favorites.size)
        ui.runOnUiThread { graph.user.data.value.favorites.forEach { graph.user.toggleFavorite(it) } }; waitFor("Noch keine Lieblingssender")
        ui.onNodeWithText("Live ansehen").assertIsDisplayed(); shot("L16-ohne-favoriten")
    }
    private fun settledFew() = until { ui.onAllNodesWithText("noch ", substring = true).fetchSemanticsNodes().size >= 2 }

    /** Zuklappen und Aufklappen: Das offene Programm und die Stelle in der Liste bleiben. */
    @Test fun foldingKeepsThePlace() {
        login(); fold(); live(); settled()
        ui.onAllNodes(hasScrollToIndexAction())[1].performScrollToIndex(9); ui.waitForIdle(); row("DMAX").performClick(); ui.waitForIdle()
        RuntimeEnvironment.setQualifiers("+$OUTSIDE"); ui.activityRule.scenario.recreate(); ui.waitForIdle()
        waitFor("Live ansehen"); assertEquals(listOf(Screen.Guide("dmax")), nav.stack.toList())
        ui.onNodeWithContentDescription("Zurück").performClick(); waitFor("Danach")
        row("DMAX").assertIsDisplayed(); assertEquals("Einschalten", label("DMAX"))
        // Auf einem kurzen Handy steht die Zeile noch halb unter der Leiste: Ein Tipp in die Mitte träfe diese.
        ui.onNodeWithContentDescription("Programm von DMAX").performSemanticsAction(SemanticsActions.OnClick); ui.waitForIdle()
        RuntimeEnvironment.setQualifiers("+$INSIDE"); ui.activityRule.scenario.recreate(); fold()
        assertEquals(true, selected("DMAX")); row("DMAX").assertIsDisplayed()
    }

    @Test fun laptopPosture() { needsHinge(); login(); fold(FoldingFeature.Orientation.HORIZONTAL, FoldingFeature.State.HALF_OPENED); live(); settled(); shot("L13-aufgestellt") }

    /** Einen anderen Sender auszuwählen baut nur die beiden Zeilen neu, und geladen wird nur, was zu sehen ist. */
    @Test fun rowsStayQuiet() {
        login(); fold()
        // Erst die Startseite fertig laden lassen: Was dort noch unterwegs ist, fragt die Senderliste sonst ein zweites Mal an, und gezählt würde das Tempo des Rechners.
        until { ui.onAllNodesWithText("noch ", substring = true).fetchSemanticsNodes().size >= 6 }
        live(); settled(); row("ZDF").performClick(); until { !hint() }; shows("Rückblick 3 Tage")
        // Verschiedene Sender: Verschwindet eine Zeile, bricht ihre Anfrage ab, und die nächste Ansicht fragt für denselben Sender noch einmal.
        val asked = synchronized(server.guides) { server.guides.toSet() }.size
        assertTrue("Programm von $asked der ${library.channels.size} Sender geholt", asked <= HEIGHT / 88)
        var rows = 0
        Rebuilds.heard = { if (it == "Senderzeile") rows++ }
        // Wo der Hinweis war, rückt noch ein Sender nach und holt sein Programm.
        // Das beginnt erst eine Viertelsekunde (der angehaltenen Uhr) nach dem Erscheinen: Eine einzige stille Runde beweist darum noch nichts.
        var still = 0
        until { rows = 0; Thread.sleep(200); ui.waitForIdle(); still = if (rows == 0 && lines().all { l -> l.any { "Danach" in it.text } }) still + 1 else 0; still >= 6 }
        row("RTL").performClick(); ui.waitForIdle()
        assertEquals(2, rows)
        rows = 0
        ui.runOnUiThread { graph.user.addRecent("vox") }; ui.waitForIdle()
        assertEquals("Was die Zeile nicht zeigt, weckt sie nicht", 0, rows)
        // Beim Blättern baut sich jede neue Zeile höchstens zweimal: leer und mit Programm.
        ui.onAllNodes(hasScrollToIndexAction())[1].let { list -> list.performTouchInput { swipeUp() }; ui.waitForIdle(); list.performScrollToIndex(library.channels.size) }
        ui.waitForIdle(); until { full("Super RTL") }
        println("ZEILEN beim Blättern: $rows"); assertTrue("$rows", rows <= 2 * library.channels.size)
    }
}
