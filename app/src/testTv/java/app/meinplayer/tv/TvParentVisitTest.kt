package app.meinplayer.tv

import app.meinplayer.data.UserStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

/** „Für Eltern“ im leeren Kinderprofil: Startet die Box dabei neu, gehört sie wieder dem Kind. */
class TvParentVisitTest : TvRobot() {
    @Test fun afterARestartItIsTheChildsAgain() {
        login(); runBlocking { graph.pin.set("2580") }; var kid = ""
        ui.runOnUiThread { kid = graph.user.addProfile("Mia", 3, child = true); graph.switchProfile(kid) }
        see("noch nichts freigegeben"); focusOn("Für Eltern"); ok()
        see("Eltern-PIN"); type("2580"); until("Besuch") { !graph.user.active.child }
        assertEquals(kid, UserStore(ui.activity.filesDir, CoroutineScope(Dispatchers.Unconfined)).active.id)
        focusOn("Freigeben"); back()
        see("Noch nicht freigegeben"); right(2); focusOn("Verwerfen"); ok(); until("wieder beim Kind") { graph.user.active.id == kid }
    }
}
