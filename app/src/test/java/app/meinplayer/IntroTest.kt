package app.meinplayer

import androidx.compose.ui.test.onAllNodesWithText
import org.junit.Assert.assertTrue
import org.junit.Test

/** Hier gibt es kein Video: Das Logo darf den Start trotzdem nicht aufhalten. */
class IntroTest : AppRobot() {
    override val intro = true

    @Test fun startsWithoutPicture() {
        assertTrue(ui.onAllNodesWithText("Willkommen", substring = true).fetchSemanticsNodes().isEmpty())
        until { ui.onAllNodesWithText("Willkommen", substring = true).fetchSemanticsNodes().isNotEmpty() }
        login()
    }
}
