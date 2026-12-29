package app.meinplayer

import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import app.meinplayer.data.Keys
import app.meinplayer.data.Progress
import app.meinplayer.playback.CastState
import app.meinplayer.playback.Playable
import app.meinplayer.playback.RemoteMedia
import app.meinplayer.playback.Status
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Startseite, Profile und Kinderbereich. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w393dp-h852dp-420dpi")
class FamilyTest : AppRobot() {
    @Test fun homeKnowsTheViewer() {
        login()
        waitFor("Deine Startseite lernt dich kennen")
        shot("15-erster-start")
        val now = System.currentTimeMillis()
        ui.runOnUiThread {
            graph.user.introSeen()
            // Drei Dramen gesehen, eines angefangen: Dramen müssen vorn liegen und den wahren Grund nennen
            listOf(2, 4, 6).forEach { graph.user.saveProgress(Keys.movie(it), Progress(7_900_000, 8_000_000, now - it * 86_400_000L)) }
            graph.user.saveProgress(Keys.movie(8), Progress(3_000_000, 8_000_000, now - 3_600_000))
            graph.user.toggleFavorite(Keys.live("zdf")); graph.user.toggleFavorite(Keys.live("daserste"))
        }
        // Die Startseite rechnet beim nächsten Besuch neu, nicht unter dem Finger
        tap("Serien"); tap("Start")
        waitFor("Mach da weiter, wo du warst")
        shot("16-persoenlich")
        scrollTo("Für dich")
        shot("16b-fuer-dich")
        scrollTo("Mach da weiter, wo du warst")
        ui.onNodeWithContentDescription("Anderer Vorschlag").performClick()
        ui.waitUntil(5_000) { ui.onAllNodesWithText("Mach da weiter, wo du warst").fetchSemanticsNodes().isEmpty() }
        shot("17-anderer-vorschlag")
    }

    @Test fun childStaysInItsOwnWorld() {
        login()
        val all = graph.repository.library.value!!
        val adult = graph.user.active.id
        // Auf dem Fold steht immer nur ein Hinweis da: Der zur Familie kommt nach dem zur Startseite.
        if (BuildConfig.FOLD) { waitFor("Deine Startseite lernt dich kennen"); ui.onNodeWithContentDescription("Hinweis schliessen").performClick(); waitFor("Profil anlegen") }
        tap("Profil anlegen")
        waitFor("Neues Profil")
        ui.onNode(hasSetTextAction()).performTextInput("Mia")
        tap("Kind")
        shot("20-profil-anlegen")
        // Ein eigenes Gesicht: ein Fuchs mit Mütze
        ui.onNodeWithContentDescription("Fuchs").performScrollTo().performClick()
        tap("Extra")
        ui.onAllNodes(hasScrollToNodeAction()).onLast().performScrollToNode(hasContentDescription("Mütze"))
        ui.onNodeWithContentDescription("Mütze").performClick()
        shot("20b-avatar")
        ui.onNodeWithText("Weiter").performScrollTo().performClick()
        waitFor("Eltern-PIN festlegen")
        typePin("2580")
        waitFor("PIN wiederholen")
        typePin("2580")
        until { ui.onAllNodesWithText("Freigaben").fetchSemanticsNodes().isNotEmpty() }
        waitFor("KiKA")
        shot("21-freigaben-sender")
        tap("Filme"); waitFor("Kinderfilme")
        tap("Kinderfilme"); waitFor("Das Sams")
        shot("22-freigaben-filme")
        // Zurück verwirft nichts ungefragt
        ui.onNodeWithContentDescription("Zurück").performClick()
        waitFor("Noch nicht freigegeben")
        ui.runOnUiThread { ui.activity.onBackPressedDispatcher.onBackPressed() }
        ui.onAllNodesWithText("Freigeben").onLast().performClick()
        waitFor(if (BuildConfig.FOLD) "Jetzt im Fernsehen" else "Deine Startseite")

        ui.onNodeWithContentDescription("Profil wechseln").performClick()
        waitFor("Wer schaut?")
        sheetShot("23-wer-schaut")
        tap("Mia")
        ui.waitUntil(10_000) { graph.repository.library.value?.profileId != adult }
        assertEquals(3 to 4, graph.user.active.look?.let { it.figure to it.extra })
        val kids = graph.repository.library.value!!
        assertEquals(listOf("KiKA"), kids.channels.map { it.name })
        assertEquals("„Krieg“ im Titel bleibt trotz freigegebener Kategorie zu", setOf(50, 51, 52), kids.movies.map { it.id }.toSet())
        assertTrue(kids.search("Boot").isEmpty)
        waitFor("Mia")
        shot("24-kinder-start")

        // Zweites Schloss: auch an den Listen vorbei startet nichts
        ui.runOnUiThread { graph.player.playMovie(all.movieById.getValue(2)) }
        assertEquals(Status.ERROR, graph.player.state.value.status)
        assertNull(graph.player.local.value)
        ui.runOnUiThread { graph.player.stop() }

        server.videoCode = 503
        // Läuft etwas Erlaubtes, unterbricht ein Tipp auf Gesperrtes es nicht
        ui.runOnUiThread { graph.player.playMovie(kids.movieById.getValue(52)) }
        until { graph.player.local.value != null }
        ui.runOnUiThread { graph.player.playMovie(all.movieById.getValue(2)) }
        assertEquals(Keys.movie(52), graph.player.state.value.item?.key)
        assertTrue(graph.player.state.value.status != Status.ERROR)
        // Das Genre steht oft erst in den Details: Der Psychothriller aus der Kinder-Kategorie startet nicht
        ui.runOnUiThread { graph.player.stop(); graph.player.playMovie(kids.movieById.getValue(51)) }
        until { graph.player.state.value.status == Status.ERROR }
        assertNull(graph.player.local.value)
        ui.runOnUiThread { graph.player.stop() }
        // Einstellungen gibt es nicht
        ui.onNodeWithContentDescription("Profil wechseln").performClick()
        waitFor("Eltern-PIN")
        ui.onAllNodesWithText("Einstellungen").assertCountEquals(0)
        tap("Ich")
        waitFor("Vier Ziffern")
        typePin("1111")
        until { ui.onAllNodesWithText("Das war nicht die richtige PIN.").fetchSemanticsNodes().isNotEmpty() }
        assertTrue(graph.user.active.child)
        sheetShot("25-pin")
        typePin("2580")
        until { graph.user.active.id == adult }
        ui.waitUntil(10_000) { graph.repository.library.value?.profileId == adult }
    }

    @Test fun switchingKeepsProgressWithItsOwnerAndHidesTheOthersTv() {
        login()
        val library = graph.repository.library.value!!
        val me = graph.user.active.id
        lateinit var partner: String
        ui.runOnUiThread {
            partner = graph.user.addProfile("Alex", 1, child = false)
            cast.connect()
            graph.player.playMovie(library.movieById.getValue(1))
        }
        until { cast.loads.size == 1 }
        assertEquals(me, cast.loads.single().owner)
        ui.runOnUiThread { cast.state.value = CastState(Status.PLAYING, 1_200_000, 5_220_000) }
        ui.runOnUiThread { graph.switchProfile(partner) }
        assertNull(graph.player.state.value.item)
        assertEquals(1, cast.stopped)
        assertTrue(graph.user.data.value.progress.isEmpty())
        assertEquals(1_200_000L, graph.user.family.value.profiles.first { it.id == me }.data.progress[Keys.movie(1)]?.positionMs)
        // Nach einem Neustart läuft auf dem Fernseher noch etwas von mir: Alex sieht, dass, aber nicht was
        ui.runOnUiThread { cast.listener!!.onRemoteMedia(RemoteMedia(Keys.movie(1), "Geheimer Film", null, false, owner = me)) }
        waitFor("Auf dem Fernseher läuft etwas")
        ui.onAllNodesWithText("Geheimer Film").assertCountEquals(0)
    }

    @Test fun fastZappingOpensOnlyTheLastChannel() {
        login()
        val library = graph.repository.library.value!!
        ui.runOnUiThread { graph.player.playLive(library.channels[0], library.channels) }
        val before = server.requests.count { it.startsWith("/live/") }
        ui.runOnUiThread { repeat(5) { graph.player.step(1) } }
        assertEquals("Der neue Sender steht sofort da", library.channels[5].key, (graph.player.state.value.item as Playable.Live).channel.key)
        until { server.requests.count { it.startsWith("/live/") } > before && graph.user.data.value.recentChannels.first() == library.channels[5].key }
        val ids = server.requests.filter { it.startsWith("/live/") }.map { it.substringAfterLast('/').substringBefore('.').toInt() }.toSet()
        val skipped = library.channels.subList(1, 5).flatMap { c -> c.variants.map { it.streamId } }.toSet()
        assertTrue(ids.intersect(skipped).isEmpty())
    }

    /** Wer nur das eine Profil hat, braucht für ein Gesicht keinen Namen zu erfinden. */
    @Test fun avatarWithoutName() {
        login()
        val id = graph.user.active.id
        ui.runOnUiThread { androidx.lifecycle.ViewModelProvider(ui.activity)[app.meinplayer.ui.NavViewModel::class.java].open(app.meinplayer.ui.Screen.EditProfile(id)) }
        waitFor("Avatar gestalten"); tap("Avatar gestalten")
        ui.onNodeWithText("Speichern").performScrollTo().performClick()
        until { graph.user.active.look != null }
        assertEquals("Ich", graph.user.active.name)
    }

    /** Aus der Suche oder mit einem einzigen Favoriten gestartet: Umschalten geht trotzdem, durch alle Sender. */
    @Test fun singleHitStillZaps() {
        login()
        val library = graph.repository.library.value!!
        val zdf = library.channelByKey.getValue("zdf")
        ui.runOnUiThread { graph.player.playLive(zdf, listOf(zdf)); graph.player.step(1) }
        assertEquals(library.channels[library.channels.indexOf(zdf) + 1].key, (graph.player.state.value.item as Playable.Live).channel.key)
    }

    @Test @Config(qualifiers = "w360dp-h740dp-420dpi", fontScale = 1.5f)
    fun homeSurvivesSmallScreensAndLargeText() {
        login()
        waitFor("Deine Startseite")
        shot("18-grosse-schrift")
    }
}
