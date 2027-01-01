package app.meinplayer.v4

import androidx.lifecycle.ViewModelProvider
import app.meinplayer.AppRobot
import app.meinplayer.data.UserStore
import app.meinplayer.ui.NavViewModel
import app.meinplayer.ui.Screen
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.robolectric.annotation.Config

/** „Für Eltern“ im leeren Kinderprofil ist nur ein Besuch: Wie er auch endet, danach gehört die App wieder dem Kind. */
@Config(sdk = [35], qualifiers = OUTSIDE)
class ParentVisitTest : AppRobot() {
    private val nav get() = ViewModelProvider(ui.activity)[NavViewModel::class.java]
    private lateinit var kid: String

    private fun visit() {
        login(); runBlocking { graph.pin.set("2580") }
        ui.runOnUiThread { kid = graph.user.addProfile("Mia", 3, child = true); graph.switchProfile(kid) }
        until { graph.repository.library.value?.profileId == kid }; waitFor("noch nichts freigegeben")
        tap("Für Eltern"); ui.waitForIdle(); typePin("2580"); until { !graph.user.active.child }
        assertEquals(listOf<Screen>(Screen.Access(kid, fromChild = true)), nav.stack.toList())
    }

    /** Dieselben Dateien, wie nach einem Neustart gelesen. */
    private fun restarted() = UserStore(ui.activity.filesDir, CoroutineScope(Dispatchers.Unconfined)).active.id

    @Test fun afterARestartItIsTheChildsAgain() {
        visit(); assertEquals(kid, restarted())
        ui.runOnUiThread { nav.leave(graph) }; ui.waitForIdle(); assertEquals(kid, graph.user.active.id)
    }

    /** Android räumt nur die Seite weg, die App selbst lebt weiter. */
    @Test fun whenThePageIsGoneItIsTheChildsAgain() {
        visit(); ui.runOnUiThread { ui.activity.viewModelStore.clear() }; assertEquals(kid, graph.user.active.id)
    }
}
