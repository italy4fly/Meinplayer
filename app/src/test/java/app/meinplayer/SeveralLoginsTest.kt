package app.meinplayer

import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import app.meinplayer.core.Credentials
import app.meinplayer.data.LoginStore
import app.meinplayer.data.Sync
import app.meinplayer.data.UserStore
import app.meinplayer.data.Vault
import app.meinplayer.data.loginId
import app.meinplayer.playback.CastState
import app.meinplayer.playback.Lines
import app.meinplayer.playback.RemoteMedia
import app.meinplayer.playback.Status
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** Mehrere Zugänge am Handy: verwalten, verteilen und beim Übertragen wechseln. */
class SeveralLoginsTest : AppRobot() {
    @get:Rule val folder = TemporaryFolder()
    init { Graph.syncPort = 18_975; server.others["bert"] = "bertgeheim"; server.videoCode = 403 }

    private val state get() = graph.player.state.value
    private fun access(name: String, password: String) = Credentials(server.address.trimEnd('/'), name, password)
    private fun more() { runBlocking { graph.repository.add(access("bert", "bertgeheim")) }; until { graph.repository.logins.size == 2 } }
    private fun live(name: String) = ui.runOnUiThread { graph.repository.library.value!!.channels.let { all -> graph.player.playLive(all.first { it.name == name }, all) } }
    private fun settings() {
        ui.onAllNodes(hasContentDescription("Profil wechseln", substring = true)).onFirst().performClick()
        waitFor("Wer schaut?"); tap("Einstellungen"); waitFor("Anbieterzugänge")
    }

    @Test fun castingSwitchesToTheFreeLogin() {
        login(); more(); server.active["anna"] = 1
        ui.runOnUiThread { cast.connect() }
        live("ZDF")
        until { cast.loads.size == 1 }
        assertEquals("Schon vor dem Start umgangen", loginId(access("bert", "")), cast.loads.last().line)
        assertTrue(cast.loads.last().sources.all { "/bert/" in it.url })
        // Mitten im Film ist Bert belegt, Anna dafür frei.
        ui.runOnUiThread { graph.player.playMovie(graph.repository.library.value!!.movies.first()) }
        until { cast.loads.size == 2 }
        ui.runOnUiThread { cast.state.value = CastState(Status.PLAYING, 700_000, 5_000_000) }
        server.active["anna"] = 0; server.active["bert"] = 1
        ui.runOnUiThread { cast.state.value = CastState(Status.ERROR, 700_000, 5_000_000, error = "Geht nicht", refused = true) }
        // Vielleicht zählt noch der eigene alte Stream: einmal kurz warten, dann über Anna.
        until { cast.loads.size == 3 }
        assertEquals(loginId(access("bert", "")), cast.loads.last().line); assertTrue(cast.loads.last().quick)
        ui.runOnUiThread { cast.state.value = CastState(Status.ERROR, 700_000, 5_000_000, error = "Geht nicht", refused = true) }
        until { cast.loads.size == 4 }
        assertEquals(loginId(access("anna", "")), cast.loads.last().line); assertEquals(700_000L, cast.loads.last().startMs)
        assertEquals("Der Dienst muss für den nächsten Versuch weiterlaufen", 0, cast.gaveUp)
        // Beide lehnen ab: Bert lief eben noch hier, vielleicht zählte nur der alte Stream. Einmal bekommt er noch eine Gelegenheit.
        server.active["anna"] = 1
        ui.runOnUiThread { cast.state.value = CastState(Status.ERROR, 700_000, error = "Geht nicht", refused = true) }
        until { cast.loads.size == 5 }
        assertEquals(loginId(access("bert", "")), cast.loads.last().line)
        // Und wenn niemand mehr frei ist, steht genau das da.
        ui.runOnUiThread { cast.state.value = CastState(Status.ERROR, 700_000, error = "Geht nicht", refused = true) }
        until { state.status == Status.ERROR }
        assertEquals(Lines.ALL_BUSY, state.error); assertEquals(5, cast.loads.size); assertEquals(1, cast.gaveUp)
    }

    @Test fun formatTroubleIsNotCalledBusy() {
        login(); more(); ui.runOnUiThread { cast.connect() }
        live("ZDF"); until { cast.loads.size == 1 }
        // Der eigene Stream wird noch gezählt, der Anbieter hat ihn aber herausgegeben.
        server.active["anna"] = 1
        ui.runOnUiThread { cast.state.value = CastState(Status.ERROR, error = "Unbekanntes Format", served = true) }
        until { state.status == Status.ERROR }
        assertEquals("Unbekanntes Format", state.error); assertEquals(1, cast.loads.size)
    }

    @Test fun whenLoginsAreFreeEveryWayIsTried() {
        login(); more(); ui.runOnUiThread { cast.connect() }
        live("ZDF"); until { cast.loads.size == 1 }
        repeat(2) { n ->
            ui.runOnUiThread { cast.state.value = CastState(Status.ERROR, error = "Abgelehnt", refused = true) }
            until { cast.loads.size == n + 2 }
        }
        assertTrue("Zuletzt wie mit einem einzigen Zugang", !cast.loads.last().quick)
        ui.runOnUiThread { cast.state.value = CastState(Status.ERROR, error = "Abgelehnt", refused = true) }
        until { state.status == Status.ERROR }
        assertEquals("Abgelehnt", state.error)
    }

    @Test fun takesOverWhatRunsOnTheTv() {
        login(); more()
        ui.runOnUiThread { cast.connect(); cast.listener!!.onRemoteMedia(RemoteMedia("live:zdf", "ZDF", null, true, line = loginId(access("bert", "")))); cast.state.value = CastState(Status.PLAYING) }
        assertEquals(loginId(access("bert", "")), graph.player.line)
        // Zappen bleibt auf der Leitung, die der Fernseher schon hat, auch wenn der Anbieter sie als belegt zählt.
        server.active["bert"] = 1
        ui.runOnUiThread { graph.player.step(1) }
        until { cast.loads.isNotEmpty() }
        assertEquals(loginId(access("bert", "")), cast.loads.last().line)
    }

    @Test fun oneLoginBehavesAsBefore() {
        login(); ui.runOnUiThread { cast.connect() }
        live("ZDF"); until { cast.loads.size == 1 }
        assertEquals(null, cast.loads.last().line)
        ui.runOnUiThread { cast.state.value = CastState(Status.ERROR, error = "Geht nicht", refused = true) }
        until { state.status == Status.ERROR }
        assertEquals("Geht nicht", state.error); assertEquals(1, cast.loads.size)
    }

    @Test fun manageAndShare() {
        login(); more(); settings()
        ui.onAllNodesWithText("Anbieterzugänge").onLast().performScrollTo().performClick()
        waitFor("Zugang 2"); waitFor("Frei"); shot("70-zugaenge")
        ui.onAllNodesWithText("Zugang 2").onFirst().performClick(); waitFor("Früher verwenden"); sheetShot("71-bearbeiten")
        tap("Früher verwenden"); until { graph.repository.logins.first().credentials!!.username == "bert" }
        ui.onAllNodesWithText("Zugang 2").onFirst().performClick(); waitFor("Löschen"); tap("Löschen")
        waitFor("Zugang 2 löschen?"); ui.onAllNodesWithText("Löschen").onLast().performClick()
        until { graph.repository.logins.size == 1 && graph.repository.api?.credentials?.username == "bert" }

        // Ein Gerät ohne eigenen Zugang wird verbunden und nach dem Ja von allein angemeldet.
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val user = UserStore(folder.newFolder("tv"), scope)
        val logins = LoginStore(Vault(ui.activity.createDeviceProtectedStorageContext())).also { it.open() }
        logins.clear(); logins.rejoin()
        val far = Sync(folder.newFolder("tv2"), user, scope, "Fernseher (Google TV)", canHost = true, port = 18_975, logins = logins, version = "3.2")
        ui.runOnUiThread { graph.sync.host() }; until { graph.sync.code.value != null }
        val code = graph.sync.code.value!!
        val i = scope.async { far.knock(code) }; until { i.isCompleted }
        @Suppress("OPT_IN_USAGE") val invitation = i.getCompleted()
        far.join(invitation, mapOf(user.active.id to invitation.shared.profiles.single().id))
        until { ui.onAllNodesWithText("Zugänge auf alle Geräte?").fetchSemanticsNodes().isNotEmpty() }
        sheetShot("72-verteilen")
        assertTrue("Noch nichts verschickt", logins.ring.value!!.usable.isEmpty())
        tap("Ja, verteilen")
        far.start()
        until { runBlocking { far.now() }; logins.ring.value!!.usable.map { it.credentials!!.username } == listOf("bert") }
        far.stop()
    }

    @Test fun asksWhetherAnyoneIsWatching() {
        login(); shot("73-vorher")
        ui.runOnUiThread { repeat(9) { graph.player.still.nextEpisode() } }
        assertTrue(!graph.player.still.asking.value)
        server.days["anna"] = 5
        runBlocking { graph.repository.checkAll() }
        waitFor("Dein Zugang läuft in 5 Tagen ab"); shot("74-ablauf")
        tap("Verstanden"); until { ui.onAllNodesWithText("Dein Zugang läuft in 5 Tagen ab").fetchSemanticsNodes().isEmpty() }
    }
}
