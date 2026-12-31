package app.meinplayer.v4

import app.meinplayer.AppRobot
import app.meinplayer.data.KidBook
import app.meinplayer.data.Shared
import app.meinplayer.data.Timed
import app.meinplayer.data.kid
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.robolectric.annotation.Config

/** Hängt das Spielbuch in der echten App an den Profilen? */
@Config(sdk = [35], qualifiers = OUTSIDE)
class SpielbuchAppTest : AppRobot() {
    /** Auch Erinnerungen und Spiele hören beim Koppeln auf neue Kennungen. Keiner darf die anderen verdrängen. */
    @Test fun followsTheProfiles() {
        login()
        ui.runOnUiThread {
            val adult = graph.user.active.id; val kid = graph.user.addProfile("Mia", 3, child = true); graph.reminders.searched("tatort")
            graph.spielbuch.change { it.kid(kid) { KidBook(limit = Timed(45, 5)) } }
            graph.user.join("A".repeat(43) + "=", Shared(emptyList()), mapOf(kid to "pneu0001", adult to "pneu0002"))
            assertEquals(45, graph.spielbuch.book.value.kid("pneu0001").limit?.value); assertFalse(kid in graph.spielbuch.book.value.kids)
            assertTrue("pneu0002" in graph.reminders.notes.value.searches)
            graph.user.removeProfile("pneu0001")
        }
        until { graph.spielbuch.book.value.kids.isEmpty() }
    }
}
