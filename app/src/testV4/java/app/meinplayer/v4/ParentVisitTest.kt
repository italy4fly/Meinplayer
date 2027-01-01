package app.meinplayer.v4

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelProvider
import app.meinplayer.AppRobot
import app.meinplayer.data.UserStore
import app.meinplayer.ui.NavViewModel
import app.meinplayer.ui.Screen
import app.meinplayer.ui.Tab
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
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

    private fun toDownloads() { visit(); ui.runOnUiThread { nav.open(Screen.Downloads) }; ui.waitForIdle(); assertFalse(graph.user.active.child) }

    /** „Kein Internet“ führt von den Freigaben zu den Downloads. Von dort weg gehört die App trotzdem wieder dem Kind. */
    @Test fun leavingThroughTheDownloadsEndsTheVisit() {
        toDownloads(); ui.runOnUiThread { nav.leave(graph) }; ui.waitForIdle(); assertEquals("Zurück führt erst wieder zu den Freigaben", listOf<Screen>(Screen.Access(kid, fromChild = true)), nav.stack.toList()); assertFalse(graph.user.active.child)
        ui.runOnUiThread { nav.open(Screen.Downloads) }; ui.waitForIdle(); ui.onAllNodesWithText("Filme").onLast().performClick(); ui.waitForIdle()
        assertEquals(kid, graph.user.active.id); assertTrue(nav.stack.isEmpty()); assertEquals(Tab.MOVIES, nav.tab)
    }

    @Test fun everyOtherWayEndsItToo() {
        toDownloads(); ui.runOnUiThread { nav.browse(Tab.MOVIES) }; assertEquals(kid, graph.user.active.id)
        ui.runOnUiThread { nav.letParentsIn(graph); repeat(9) { nav.follow(Screen.MovieDetail(it)) } }; assertFalse(graph.user.active.child); ui.runOnUiThread { nav.home(graph) }; assertEquals("Auch nach einem langen Weg", kid, graph.user.active.id)
    }

    @Test fun putDownOnTheDownloadsItAsksAgain() {
        toDownloads(); fun away() { ui.runOnUiThread { graph.pin.lock() }; ui.activityRule.scenario.moveToState(Lifecycle.State.CREATED); ui.activityRule.scenario.moveToState(Lifecycle.State.RESUMED); ui.waitForIdle() }
        away(); waitFor("Eltern-PIN"); typePin("2580"); until { ui.onAllNodesWithText("Eltern-PIN").fetchSemanticsNodes(false).isEmpty() }; assertEquals("Mit PIN geht es weiter", Screen.Downloads, nav.stack.last()); assertFalse(graph.user.active.child)
        away(); waitFor("Eltern-PIN"); sheetShot("G-besuch-pin"); ui.onNode(SemanticsMatcher.keyIsDefined(SemanticsActions.Dismiss)).performSemanticsAction(SemanticsActions.Dismiss)
        until { graph.user.active.child }; assertEquals(kid, graph.user.active.id); assertTrue(nav.stack.isEmpty())
    }

    /** Android räumt nur die Seite weg, die App selbst lebt weiter. */
    @Test fun whenThePageIsGoneItIsTheChildsAgain() {
        visit(); ui.runOnUiThread { ui.activity.viewModelStore.clear() }; assertEquals(kid, graph.user.active.id)
    }
}
