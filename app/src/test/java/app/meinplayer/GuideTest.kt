package app.meinplayer

import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Der Anbieter hat kein Programm: Es kommt aus der eigenen Quelle. */
class GuideTest : AppRobot() {
    override val guides = listOf(app.meinplayer.core.ProgramGuide.Feed(server.guide, "DE"))

    private fun open() {
        server.epgEmpty = true
        login()
        ui.waitUntil(20_000) { graph.repository.programGuide.state.value.let { it.loadedAt > 0 && !it.loading } }
        ui.onAllNodesWithText("Live-TV").onFirst().performClick()
    }

    @Test fun programWithoutTheProvider() {
        open()
        waitFor("Der Bergdoktor")
        waitFor("Quiz am Abend")
        // Auf dem Fold steht in der Liste nur, was läuft; worum es geht, sagt die Seite des Senders.
        if (BuildConfig.FOLD) ui.onNodeWithContentDescription("Programm von ZDF").performClick()
        waitFor("schwere Entscheidung")
        shot("26-eigenes-programm")
        val asked = server.requests.count { "epg" in it }
        // Nur für den Sender, den die Quelle nicht kennt, wird der Anbieter gefragt.
        assertTrue("$asked Anfragen", asked <= 1)
    }

    @Test fun eveningGuideAndSettings() {
        open()
        waitFor("Der Bergdoktor")
        val vox = graph.repository.library.value!!.channels.first { it.name == "VOX" }
        val zdf = graph.repository.library.value!!.channels.first { it.name == "ZDF" }
        kotlinx.coroutines.runBlocking {
            val now = System.currentTimeMillis() / 1000
            assertEquals(2, graph.repository.evening(zdf, app.meinplayer.core.PrimeTime.evening(now)).size)
            assertTrue(graph.repository.guide(zdf).size > 30)
            assertTrue(graph.repository.guide(vox).isEmpty())
        }
        val all = graph.repository.library.value!!.channels.size
        ui.runOnUiThread { assertEquals(all - 1, graph.repository.library.value!!.channels.count(graph.repository::hasGuide)) }
    }
}
