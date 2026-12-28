package app.meinplayer

import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import app.meinplayer.data.Keys
import app.meinplayer.data.Sync
import app.meinplayer.data.UserStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w393dp-h852dp-420dpi")
class SyncUiTest : AppRobot() {
    @get:Rule val folder = TemporaryFolder()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    init { Graph.syncPort = 18_970 }

    @Test fun phoneShowsTheCode() {
        login()
        ui.onAllNodes(androidx.compose.ui.test.hasContentDescription("Profil wechseln", substring = true)).onFirst().performClick()
        waitFor("Wer schaut?"); tap("Einstellungen")
        waitFor("Geräte abgleichen"); ui.onAllNodesWithText("Geräte abgleichen").onLast().performScrollTo().performClick()
        waitFor("Ein Profil, alle Geräte"); shot("60-abgleich")

        // Handy zeigt, ein anderes Gerät tippt
        tap("Code auf diesem Gerät zeigen")
        until { graph.sync.code.value != null }
        sheetShot("61-code")
        val tv = UserStore(folder.newFolder("tv"), scope)
        tv.toggleFavorite(Keys.movie(2))
        val far = Sync(folder.newFolder("tv2"), tv, scope, "Fernseher (Google TV)", canHost = true, port = 18_970)
        val code = graph.sync.code.value!!
        val i = scope.async { far.knock(code) }
        until { i.isCompleted }
        @Suppress("OPT_IN_USAGE") val invitation = i.getCompleted()
        until { ui.onAllNodesWithText("Fast fertig").fetchSemanticsNodes().isNotEmpty() }
        far.join(invitation, mapOf(tv.active.id to invitation.shared.profiles.single().id))
        until { ui.onAllNodesWithText("Verbunden").fetchSemanticsNodes().isNotEmpty() }
        sheetShot("62-verbunden"); tap("Fertig")
        until { Keys.movie(2) in graph.user.data.value.favorites }
        waitFor("Fernseher (Google TV)"); shot("63-geraete")
        // Den Code eintippen prüft der Gerätetest: Ein Textfeld in einem Fenster kommt im Simulator nie zur Ruhe.
        tap("Abgleich beenden"); tap("Beenden"); waitFor("Code auf diesem Gerät zeigen")
        assertEquals(false, graph.sync.linked)
        far.stop()
    }
}
