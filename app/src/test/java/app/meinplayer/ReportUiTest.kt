package app.meinplayer

import android.content.Intent
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import app.meinplayer.ui.ReportSettings
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.robolectric.Shadows.shadowOf

/** Vom Fehler im Nebenjob bis zum Teilen. */
class ReportUiTest : AppRobot() {
    private fun settings() { ui.onAllNodes(androidx.compose.ui.test.hasContentDescription("Profil wechseln", substring = true))[0].performClick(); waitFor("Wer schaut?"); tap("Einstellungen"); waitFor("Geräte abgleichen") }

    @Test fun reportIsSharedOnlyByHand() {
        login()
        settings()
        ui.onAllNodesWithText("Fehlerbericht teilen").assertCountEquals(0)
        ui.runOnUiThread { graph.scope.launch { error("Anmelden als anna mit geheim bei ${server.address} ging nicht") } }
        waitFor("Fehlerbericht teilen")
        ui.onNodeWithText("Fehlerbericht teilen").performScrollTo()
        shot("70-fehlerbericht")
        assertEquals("Von selbst geht nichts hinaus", null, shadowOf(ui.activity).nextStartedActivity)
        tap("Fehlerbericht teilen")
        val chooser = shadowOf(ui.activity).nextStartedActivity
        assertEquals(Intent.ACTION_CHOOSER, chooser.action)
        @Suppress("DEPRECATION") val send = chooser.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)!!
        assertEquals(Intent.ACTION_SEND to "text/plain", send.action to send.type)
        val text = send.getStringExtra(Intent.EXTRA_TEXT)!!
        assertTrue(text, "IllegalStateException" in text && "reportIsSharedOnlyByHand" in text)
        for (bad in listOf("anna", "mit geheim", "localhost", "127.0.0.1")) assertFalse(text, bad in text)

        // Ein Kind sieht davon nichts
        ui.runOnUiThread { graph.user.activate(graph.user.addProfile("Mia", 1, child = true)) }
        until { ui.onAllNodesWithText("Fehlerbericht teilen").fetchSemanticsNodes().isEmpty() }
        ui.runOnUiThread { graph.user.activate(graph.user.family.value.profiles.first { !it.child }.id); ui.activity.setContentView(androidx.compose.ui.platform.ComposeView(ui.activity).apply { setContent { app.meinplayer.ui.MeinPlayerTheme { ReportSettings() } } }) }
        waitFor("Löschen")
        ui.runOnUiThread { graph.user.activate(graph.user.family.value.profiles.first { it.child }.id) }
        until { ui.onAllNodesWithText("Löschen").fetchSemanticsNodes().isEmpty() }
        ui.runOnUiThread { graph.user.activate(graph.user.family.value.profiles.first { !it.child }.id) }
        waitFor("Löschen"); tap("Löschen")
        until { ui.onAllNodesWithText("Fehlerbericht teilen").fetchSemanticsNodes().isEmpty() }
        assertEquals("", graph.box.text())
    }

    @Test fun deadLogosAreForgottenWithTheNextReload() {
        login()
        val url = server.http.url("/movie/anna/geheim/1.mp4") // darauf antwortet der Server mit 404
        val http = graph.imageHttp
        fun ask() = java.util.concurrent.CompletableFuture.supplyAsync { runCatching { http.newCall(okhttp3.Request.Builder().url(url).build()).execute().use { it.code } }.getOrNull() }.get()
        assertEquals(404, ask()); assertEquals(null, ask())
        ui.runOnUiThread { graph.repository.refresh() }
        until { !graph.repository.load.value.loading }
        assertEquals(404, ask())
        assertEquals(6_000 to 10_000, graph.imageHttp.connectTimeoutMillis to graph.imageHttp.readTimeoutMillis)
    }
}
