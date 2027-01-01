package app.meinplayer.v4

import app.meinplayer.AppRobot
import app.meinplayer.Graph
import app.meinplayer.core.HomeLink
import app.meinplayer.data.KidBook
import app.meinplayer.data.Personal
import app.meinplayer.data.Shared
import app.meinplayer.data.SpielbuchStore
import app.meinplayer.data.Sync
import app.meinplayer.data.Timed
import app.meinplayer.data.UserStore
import app.meinplayer.data.built
import app.meinplayer.data.kid
import app.meinplayer.data.shelf
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.robolectric.annotation.Config
import java.io.File
import java.util.Base64
import java.util.concurrent.atomic.AtomicInteger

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

    @get:Rule val folder = TemporaryFolder()
    private val port = ports.incrementAndGet()
    init { Graph.syncPort = port }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var far: Sync? = null
    @After fun off() { far?.stopHosting(); scope.cancel() }

    /** Die ganze App und ein zweites Gerät, über das Netz: Spielstand, Spielzeit, Vibration und Suchen gehen hin und her. */
    @Test fun reachesAnotherDevice() {
        login()
        val papa = graph.user.active.id; lateinit var kid: String; ui.runOnUiThread { kid = graph.user.addProfile("Mia", 3, child = true); graph.reminders.searched("tatort") }
        val key = Base64.getEncoder().encodeToString(HomeLink.newKey()); val shared = graph.user.family.value.let { Shared(it.profiles, it.removed, it.rules, it.ruleMarks, it.pin, it.pinMark) }
        val user = UserStore(folder.newFolder(), scope); user.join(key, shared, mapOf(user.active.id to papa))
        val book = SpielbuchStore(folder.newFolder()) { }.also { it.follow(user, scope) }; val harbour = "klotzhafen 1\n1,s,0,4;2,r,2,4"
        val sha = book.put(harbour); book.change { b -> b.shelf(kid, "klotzhafen") { it.built(null, book.me, book.later(null), sha, "Fernseher (Probe)", 1, "2 Teile im Hafen") }.kid(kid) { it.copy(limit = Timed(45, 5)) }.let { it.copy(people = mapOf(papa to Personal(haptics = Timed(false, 9), searches = mapOf("krimi" to 9L)))) } }
        far = Sync(folder.newFolder(), user, scope, "Fernseher (Probe)", canHost = true, port = port, version = "4.8", book = book).also { it.start() }
        ui.runOnUiThread { graph.user.lead(key); graph.sync.start() }
        fun me() = graph.user.family.value.profiles.first { it.id == papa }.data.settings
        var tries = 0; until { if (tries++ % 10 == 0) runBlocking { graph.sync.now() }; graph.spielbuch.book.value.kid(kid).limit?.value == 45 && !me().haptics }
        until { graph.reminders.notes.value.searches[papa].orEmpty().containsAll(listOf("tatort", "krimi")) }
        until { book.book.value.people[papa]?.searches.orEmpty().keys == setOf("tatort", "krimi") }
        if (graph.playroom != null) until { File(ui.activity.filesDir, "spielen/klotzhafen-$kid.txt").let { it.exists() && it.readText() == harbour } }
    }

    private companion object { val ports = AtomicInteger(19_600) }
}
