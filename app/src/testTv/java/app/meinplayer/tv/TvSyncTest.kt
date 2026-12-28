package app.meinplayer.tv

import app.meinplayer.Graph
import app.meinplayer.data.Keys
import app.meinplayer.data.Sync
import app.meinplayer.data.UserStore
import app.meinplayer.graph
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

/** Fernseher und Handy verbinden, in beide Richtungen, nur mit Tasten. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-land-television-xhdpi-notouch-dpad")
class TvSyncTest : TvRobot() {
    @get:Rule val folder = TemporaryFolder()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val port = 18_960
    init { Graph.syncPort = port }

    private fun phone(name: String): Pair<UserStore, Sync> {
        val user = UserStore(folder.newFolder(name), scope)
        return user to Sync(folder.newFolder("$name-geraete"), user, scope, "Handy ($name)", canHost = true, port = port)
    }

    private fun openPage() {
        login()
        until("Fokus") { focus().isNotEmpty() }
        left(8); down(6); focusOn("Einstellungen"); ok(); focusOn("Inhalte aktualisieren")
        down(3); focusOn("Geräte abgleichen"); ok()
        focusOn("Code auf dem Fernseher zeigen")
    }

    @Test fun televisionShowsTheCode() {
        val (user, sync) = phone("Pixel")
        openPage(); shot("60-abgleich")
        ok()
        until("Code") { graph.sync.code.value != null }
        see(graph.sync.code.value!!.take(3)); shot("61-code")
        user.toggleFavorite(Keys.movie(1))
        val code = graph.sync.code.value!!
        val i = scope.async { sync.knock(code) }
        until("angeklopft") { i.isCompleted }
        @Suppress("OPT_IN_USAGE") val invitation = i.getCompleted()
        see("Fast fertig")
        sync.join(invitation, mapOf(user.active.id to invitation.shared.profiles.single().id))
        see("Verbunden"); shot("62-verbunden")
        focusOn("Fertig"); ok(); focusOn("Jetzt abgleichen"); see("Handy (Pixel)")
        until("Favorit") { Keys.movie(1) in graph.user.data.value.favorites }
        shot("63-geraete")
        // Am Fernseher angefangen: Das Handy weiss Bescheid.
        ui.runOnUiThread { graph.user.toggleFavorite(Keys.live("zdf")) }
        sync.start(); Thread.sleep(500)
        ok(); see("Abgeglichen mit Handy")
        until("beim Handy") { Keys.live("zdf") in user.data.value.favorites }
        down(2); focusOn("Abgleich beenden"); ok(); focusOn("Abbrechen"); right(); ok()
        focusOn("Code auf dem Fernseher zeigen")
        assertEquals(false, graph.sync.linked)
        sync.stop()
    }

    @Test fun televisionTypesTheCode() {
        val (user, sync) = phone("Galaxy")
        user.editProfile(user.active.id) { it.copy(name = "Anna") }
        val mia = user.addProfile("Mia", 1, child = true)
        sync.start(); sync.host()
        openPage()
        down(); focusOn("Code eingeben"); ok()
        see("Sechs Ziffern"); type(sync.code.value!!); shot("64-tippen")
        until("Fertig-Taste") { down(); "Verbinden" in focus() }
        ok()
        see("Wer ist „Ich“?"); focusOn("Anna"); shot("65-wer"); ok()
        see("Ab jetzt geht das von selbst"); focusOn("Fertig"); ok(); focusOn("Jetzt abgleichen")
        assertEquals(listOf("Anna", "Mia"), graph.user.family.value.profiles.map { it.name })
        assertEquals(mia, graph.user.family.value.children.single().id)
        sync.stop()
    }
}
