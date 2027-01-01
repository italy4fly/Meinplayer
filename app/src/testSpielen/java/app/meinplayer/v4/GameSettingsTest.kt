package app.meinplayer.v4

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.text.TextLayoutResult
import androidx.lifecycle.Lifecycle
import app.meinplayer.spielen.Allotment
import app.meinplayer.ui.Screen
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** „Spielen“ für die Eltern: der Regler unter dem Finger, grosse Schrift, Namen für den Bildschirmleser und die Stimmen. */
@Config(sdk = [35], qualifiers = OUTSIDE)
class GameSettingsTest : ToyRobot() {
    private fun screen(q: String, letters: Float = 1f) { RuntimeEnvironment.setFontScale(letters); RuntimeEnvironment.setQualifiers("+$q"); ui.activityRule.scenario.recreate(); ui.waitForIdle(); waitFor("Filme") }
    private fun settings() { ui.runOnUiThread { nav.open(Screen.Settings) }; waitFor("Wiedergabe") }
    private fun sheet(line: String, see: String) { ui.onNodeWithText(line).performScrollTo().performClick(); ui.waitForIdle(); if (ui.onAllNodesWithText("Eltern-PIN").fetchSemanticsNodes().isNotEmpty()) typePin("2580"); waitFor(see) }
    private fun close() { androidx.test.espresso.Espresso.pressBack(); ui.waitForIdle() }
    private val slider get() = ui.onNodeWithContentDescription("Spielzeit am Tag")
    private fun said() = slider.fetchSemanticsNode().config[SemanticsProperties.StateDescription]
    private fun limit() = room.time.of(kid).limit

    // Der Griff bleibt mit seiner Mitte zehn Punkte vom Rand weg, und zum Anfassen ist der Regler an beiden Seiten noch einmal so viel breiter.
    /** Ein Finger legt sich auf [from] und zieht, bis [to] dasteht. Loslassen muss, wer ihn braucht. @return was unterwegs dastand */
    private fun slide(from: Int, to: Int): List<String> {
        slider.performScrollTo(); val wide = slider.fetchSemanticsNode().size.width; val edge = 20 * ui.density.density; val seen = mutableListOf<String>()
        fun x(minutes: Int) = edge + (wide - 2 * edge) * Allotment.place(minutes) / Allotment.SPAN
        slider.performTouchInput { down(Offset(x(from), centerY)) }; val goal = if (to == 0) "Aus" else if (to > Allotment.MOST) "Uneingeschränkt" else "$to Minuten"; val way = if (to > from) 4f else -4f
        repeat(2 * wide / 4) { if (said() != goal) { slider.performTouchInput { moveBy(Offset(way, 0f)) }; seen += said() } }; assertEquals(goal, said()); return seen
    }
    private fun release() = slider.performTouchInput { up() }

    /** Gezogen wird in Zehnern, gespeichert erst beim Loslassen, und das Blatt bleibt dabei offen. */
    @Test fun theSliderFollowsTheFinger() {
        family(child = false); screen("w360dp-h640dp-320dpi", 1.5f); settings(); ui.runOnUiThread { graph.pin.lock() }; sheet("Spielzeit für Mia", "Jeden Tag"); slider.performScrollTo(); sheetShot("spielen-regler-finger")
        val seen = slide(20, 150); assertEquals("Unterwegs gilt noch das Alte", 20, limit()); assertTrue("$seen", seen.all { it.removeSuffix(" Minuten").toInt() % 10 == 0 }); assertEquals("Keine Stufe fehlt: $seen", 14, seen.distinct().size)
        release(); until { limit() == 150 }; ui.onNodeWithText("Jeden Tag").assertExists(); close(); waitFor("150 Minuten am Tag"); sheet("Spielzeit für Mia", "Jeden Tag"); assertEquals("150 Minuten", said())
        slide(150, Allotment.ALL); release(); until { limit() == Allotment.ALL }; close(); waitFor("Uneingeschränkt"); sheet("Spielzeit für Mia", "Jeden Tag"); assertEquals("Uneingeschränkt", said()); slide(Allotment.ALL, 0); release(); until { limit() == 0 }; close(); waitFor("Aus. „Spielen“")
    }

    /** Mitten im Einstellen wird das Gerät auf- und zugeklappt: Was eingestellt war, gilt, und die PIN wird nicht übergangen. */
    @Test fun theSheetSurvivesFolding() {
        family(child = false); settings(); ui.runOnUiThread { graph.pin.lock() }; sheet("Spielzeit für Mia", "Jeden Tag")
        slide(20, 90); release(); until { limit() == 90 }
        for (q in listOf("w852dp-h883dp-390dpi", OUTSIDE)) { ui.runOnUiThread { graph.pin.lock() }; RuntimeEnvironment.setQualifiers("+$q"); ui.activityRule.scenario.recreate(); ui.waitForIdle(); assertEquals(90, limit()); waitFor("Wiedergabe")
            if (ui.onAllNodesWithText("Jeden Tag").fetchSemanticsNodes().isEmpty()) { ui.onNodeWithText("Spielzeit für Mia").performScrollTo().performClick(); waitFor("Eltern-PIN"); typePin("2580"); waitFor("Jeden Tag") }
            assertEquals("90 Minuten", said()) }
        close(); waitFor("90 Minuten am Tag")
    }

    private fun every(n: SemanticsNode): List<SemanticsNode> = listOf(n) + n.children.flatMap(::every)
    private fun nodes(merged: Boolean) = ui.onAllNodes(androidx.compose.ui.test.isRoot(), useUnmergedTree = !merged).fetchSemanticsNodes().flatMap(::every)
    /** Kein Wort ist abgeschnitten, weder zur Seite noch nach unten. */
    private fun whole(where: String) = nodes(false).forEach { n ->
        val lay = mutableListOf<TextLayoutResult>(); n.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(lay)
        // Der Anfangsbuchstabe im Kreis eines Profils darf über seine Zeile hinausgehen, sichtbar ist er ganz.
        for (l in lay) if (l.layoutInput.text.length > 1) assertTrue("$where: „${l.layoutInput.text}“ ist abgeschnitten (${l.size}, ${l.multiParagraph.height})", l.multiParagraph.height <= l.size.height + 1 && (0 until l.lineCount).none { l.isLineEllipsized(it) || l.getLineRight(it) > l.size.width + 1 })
    }
    /** Alles, was man antippen kann, hat einen Namen, und kein Name steht für zwei verschiedene Dinge. */
    private fun named(where: String) { val all = nodes(true).filter { SemanticsActions.OnClick in it.config }; assertTrue(where, all.isNotEmpty())
        val names = all.map { n -> every(n).flatMap { it.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty() + it.config.getOrNull(SemanticsProperties.Text).orEmpty().map { t -> t.text } }.joinToString(" ").trim() }
        names.forEachIndexed { i, s -> assertTrue("$where: Nummer $i von $names bei ${all[i].boundsInRoot} hat keinen Namen", s.isNotEmpty()) }; assertEquals("$where: doppelt", names.distinct(), names) }
    private fun everywhere(look: (String) -> Unit) {
        for (t in listOf("Kinderradio", "Klotzhafen", "Heldenkino", "Inselretter", "Würfelwelt", "Sternenreise")) { ui.onNode(hasScrollAction()).performScrollToNode(hasText(t)); ui.waitForIdle(); look(t) }
    }
    private fun sheets(look: (String) -> Unit) {
        switchTo(parent); settings(); for ((line, see) in listOf("Spielzeit für Mia" to "Jeden Tag", "Kinderradio für Mia" to "60 bis 90 MB", "Stimme in den Spielen" to "Stimme 2")) { ui.onNodeWithText(line).performScrollTo(); ui.waitForIdle(); ui.onNodeWithText(line).performClick(); ui.waitForIdle()
            if (ui.onAllNodesWithText("Eltern-PIN").fetchSemanticsNodes().isNotEmpty()) typePin("2580"); if (line.startsWith("Stimme")) { until { org.robolectric.shadows.ShadowTextToSpeech.getLastTextToSpeechInstance() != null }; speaks() }; waitFor(see); ui.waitForIdle(); look(line); close() }
    }

    private fun big(screen: String, name: String, letters: Float) {
        german("eins", "zwei"); family(); screen(screen, letters); tap("Spielen"); waitFor("Bau dir"); everywhere { whole("$name $letters, $it"); shot("spielen-gross-$name-$letters-$it") }
        room.time.let { ui.runOnUiThread { spent(20 * 60) } }; waitFor("Morgen"); everywhere { whole("$name $letters abends, $it") }; sheets { whole("$name $letters, $it"); sheetShot("spielen-gross-$name-$letters-blatt-${it.substringBefore(' ')}") }
    }
    @Test fun bigLetters() = big("w360dp-h640dp-320dpi", "klein", 1.3f)
    @Test fun hugeLetters() = big("w411dp-h892dp-420dpi", "handy", 2f)

    @Test fun everythingHasAName() { german("eins", "zwei"); family(); tap("Spielen"); waitFor("Bau dir"); everywhere(::named); val next = room.radio.dial.value!!.next; assertEquals("Wolkenradio", next); ui.onNode(hasScrollAction()).performScrollToNode(hasText("Kinderradio")); ui.onNode(hasContentDescription(next) and hasClickAction()).assertExists(); sheets { nodesOfSheet(it) } }
    private fun nodesOfSheet(where: String) = named(where)

    private fun chosen(name: String): SemanticsNodeInteraction = ui.onNode(hasText(name) and isSelectable())
    /** Die ausgesuchte Stimme gilt in jedem Spiel, auch wenn die App inzwischen neu begonnen hat. */
    @Test fun theVoiceOutlivesARestart() {
        german("eins", "zwei"); family(child = false); settings(); sheet("Stimme in den Spielen", "Stimme in den Spielen"); speaks(); waitFor("Stimme 2"); chosen("Stimme 2").performClick(); ui.waitForIdle(); close()
        ui.activityRule.scenario.recreate(); ui.waitForIdle(); waitFor("Wiedergabe"); sheet("Stimme in den Spielen", "Stimme in den Spielen"); speaks(); waitFor("Stimme 2"); chosen("Stimme 2").assertIsSelected(); close(); switchTo(kid)
        for (t in listOf(HARBOUR, ISLES, JOURNEY)) t.open { speaks(); assertEquals(t.id, "zwei", spoken.voice.name) }
    }

    /** Die Seite des Geräts öffnet sich, und was dort geladen wurde, steht nach der Rückkehr da. */
    @Test fun aVoiceThatWasLoadedAppears() {
        german("eins", "zwei"); val pm = shadowOf(ui.activity.packageManager); val load = android.content.ComponentName("stimmen", "Laden"); pm.addActivityIfNotPresent(load); pm.addIntentFilterForActivity(load, android.content.IntentFilter(android.speech.tts.TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA).apply { addCategory(android.content.Intent.CATEGORY_DEFAULT) })
        family(child = false); settings(); sheet("Stimme in den Spielen", "Stimme in den Spielen"); speaks(); waitFor("Stimme 2"); ui.onAllNodesWithText("Stimme 3").assertCountEquals(0); chosen("Stimme 2").performClick(); ui.onNodeWithText("Weitere Stimmen laden").performScrollTo().performClick(); ui.waitForIdle(); assertEquals(android.speech.tts.TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA, shadowOf(ui.activity).nextStartedActivity.action)
        ui.activityRule.scenario.moveToState(Lifecycle.State.STARTED); org.robolectric.shadows.ShadowTextToSpeech.addVoice(android.speech.tts.Voice("neu", java.util.Locale.GERMANY, 500, 200, false, emptySet())); ui.activityRule.scenario.moveToState(Lifecycle.State.RESUMED); ui.waitForIdle()
        waitFor("Stimme 3"); chosen("Stimme 3").assertIsSelected(); chosen("Stimme 1").performClick(); ui.waitForIdle(); assertEquals("Die neue ist die beste und steht zuoberst", "neu", spoken.voice.name)
    }
}
