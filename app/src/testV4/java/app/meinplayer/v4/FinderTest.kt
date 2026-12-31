package app.meinplayer.v4

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import app.meinplayer.data.Elsewhere
import app.meinplayer.data.Now
import app.meinplayer.playback.Others
import app.meinplayer.AppRobot
import app.meinplayer.BuildConfig
import app.meinplayer.Finder
import app.meinplayer.Graph
import app.meinplayer.core.Grant
import app.meinplayer.core.KidsAccess
import app.meinplayer.core.search.Collector
import app.meinplayer.core.search.FactStore
import app.meinplayer.core.search.GenreDirectory
import app.meinplayer.core.search.SearchIndex
import app.meinplayer.core.search.complete
import app.meinplayer.downloads.Net
import app.meinplayer.downloads.nets
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.robolectric.Shadows.shadowOf
import java.io.File
import java.time.Duration

/** Der Motor der neuen Suche in der echten App, gegen den erfundenen Anbieter. */
class FinderTest : AppRobot() {
    private val net = MutableStateFlow(Net(true, wifi = true, metered = false))
    private val app: Application = ApplicationProvider.getApplicationContext()
    @get:Rule(order = -1) val on = object : ExternalResource() {
        override fun before() { Graph.withSearch = true; Graph.netFactory = { net }; Finder.collectorFactory = { s, next, ask -> Collector(s, next, ask, perDay = most, calm = 50, pause = 20) } }
        override fun after() { Graph.withSearch = BuildConfig.SEARCH; Graph.netFactory = ::nets; Finder.collectorFactory = { s, next, ask -> Collector(s, next, ask) } }
    }
    /** So viele fragt der Sammler hier am Tag; wie langsam er wirklich ist, prüft CollectorTest. */
    private var most = 0
    private val finder get() = graph.finder!!
    private val file get() = File(app.filesDir, "suche/titel.gz")
    private val asked get() = server.requests.count { "get_vod_info" in it }
    private fun <T> await(block: suspend () -> T): T { val j = graph.scope.async { block() }; until { j.isCompleted }; return runBlocking { j.await() } }
    private fun index(fresh: Boolean = false): SearchIndex = await { finder.index(graph.repository.library.value!!, fresh) }
    /** Lässt die Uhr der App laufen und dem Anbieter dazwischen Zeit zu antworten. */
    private fun settle() = repeat(60) { shadowOf(android.os.Looper.getMainLooper()).idleFor(Duration.ofMillis(100)); Thread.sleep(10) }

    @Test fun `was jemand öffnet, lässt sich danach finden, auch nach einem Neustart, und nach dem Abmelden ist es weg`() {
        login()
        assertTrue(index().search("herbig").isEmpty); assertEquals("Das Boot", index().search("das bot").hits()[0].name)
        await { graph.repository.movieDetails(1) }; until { finder.known == 1 }
        assertTrue("Beim Tippen bleibt das Verzeichnis, wie es ist", index().search("herbig").isEmpty)
        val f = index(fresh = true).search("lustig mit herbik"); assertEquals(listOf("Der Schuh des Manitu"), f.hits().map { it.name }); assertEquals("Zum Lachen mit Herbig", f.meant)
        val library = graph.repository.library.value!!; assertNotNull(finder.ready(library))
        ui.runOnUiThread { finder.visible.value = false }; until { finder.ready(library) == null }; until { file.exists() && FactStore(file).open().size == 1 }
        ui.runOnUiThread { graph.repository.logout() }; until { !file.parentFile!!.exists() }; assertEquals(0, finder.known)
    }

    @Test fun `Kinder sehen auch hier nur Freigegebenes`() {
        login(); await { graph.repository.movieDetails(1) }; await { graph.repository.movieDetails(51) } // laut Titelseite ein Psychothriller
        until { finder.known == 2 }
        ui.runOnUiThread { graph.user.addProfile("Mia", 1, true) }
        val kid = graph.user.family.value.profiles.first { it.child }
        ui.runOnUiThread { graph.user.editProfile(kid.id) { it.copy(access = KidsAccess(categories = listOf(Grant("MOVIE:23", "DE | KINDERFILME")), confirmed = true)) }; graph.switchProfile(kid.id) }
        until { graph.repository.library.value?.profileId == kid.id && graph.repository.library.value!!.movies.isNotEmpty() }
        // Ohne ausdrücklich danach zu fragen: Die Reihen auf der Startseite sind oft das Erste, was entsteht.
        index(); await { graph.repository.movieDetails(2) }; until { finder.known == 3 }; val before = await { finder.index(graph.repository.library.value!!) }
        await { finder.shelves(graph.repository.library.value!!, graph.user.data.value) }; assertTrue("Reihen für Kinder rechnen mit dem Neuesten", index() !== before)
        val i = index(fresh = true)
        assertTrue(i.search("biene maja").isEmpty); assertEquals("Das Sams", i.search("sams").hits()[0].name)
        assertTrue(i.search("herbig").isEmpty); assertTrue(i.complete("her").isEmpty()); assertEquals(0, i.people); assertEquals(2, i.everything.view().total)
        val rows = await { finder.shelves(graph.repository.library.value!!, graph.user.data.value) }; assertTrue(rows.isEmpty())
    }

    @Test fun `gesammelt wird nur im Stillen, und nur bei kostenlosem Netz`() {
        login(); val quiet = Finder.quiet(graph, net); var now: Boolean? = null
        val watch = graph.scope.async { quiet.collect { now = it } }
        until { now == true }; net.value = Net(true, wifi = true, metered = true); until { now == false }; net.value = Net(false); until { now == false }
        net.value = Net(true, wifi = false, metered = false, roaming = true); until { now == false }; net.value = Net(true, wifi = true, metered = false); until { now == true }
        ui.runOnUiThread { graph.repository.library.value!!.channels.let { graph.player.playLive(it[0], it) } }; until { now == false }
        ui.runOnUiThread { graph.player.stop() }; until { now == true }
        // Auf einem anderen eigenen Gerät läuft etwas über denselben Anbieter.
        @Suppress("UNCHECKED_CAST") val others = Others::class.java.getDeclaredField("_seen").apply { isAccessible = true }.get(graph.others) as MutableStateFlow<List<Elsewhere>>
        val tv = Elsewhere("tv", "Fernseher", Now("x")); others.value = listOf(tv); until { now == false }
        others.value = listOf(tv.copy(now = tv.now.copy(streaming = false))); until { now == true }; watch.cancel(); assertEquals(0, asked)
    }

    @Test fun `der Sammler findet Personen, ohne dass jemand etwas öffnet, und hält still, solange jemand schaut`() {
        most = 4; net.value = Net(true, wifi = true, metered = true); login(); settle(); assertEquals("Mobile Daten bleiben unberührt", 0, asked)
        ui.runOnUiThread { graph.repository.library.value!!.channels.let { graph.player.playLive(it[0], it) } }; net.value = Net(true, wifi = true, metered = false); settle(); assertEquals("Jemand schaut", 0, asked)
        ui.runOnUiThread { graph.player.stop() }; until { finder.known == 4 }; settle(); assertEquals("Für heute ist Schluss", 4, asked)
        assertEquals(4, index(fresh = true).search("herbig").size)
    }

    @Test fun `gefragt wird zuerst nach Filmen, von denen niemand das Genre weiss, und das Verzeichnis zählt mit`() {
        server.rich = true; server.genreless = true; most = 3; login(); until { finder.known == 3 }; ui.runOnUiThread { finder.visible.value = false }; until { file.exists() && FactStore(file).open().size == 3 }
        val c = graph.repository.catalog.value!!; val open = SearchIndex.unknown(c.movies, c.movieCategories, GenreDirectory(app.assets.open("filme.bin").use { it.readBytes() })); assertTrue("$open", open.size in 3..c.movies.size / 2)
        val ids = FactStore(file).open().all().keys.map { it.substringAfter("movie:").toInt() }; assertEquals("$ids", 3, ids.size); assertTrue("$ids nicht in $open", open.containsAll(ids))
        assertTrue("Nachgeschlagenes steht nie am Film selbst", c.movies.all { it.genre == null })
    }

    @Test fun `eine Ablehnung beendet das Sammeln`() {
        most = 50; server.detailsDown = true; login(); until { asked == 1 }; settle(); assertEquals(1, asked); assertEquals(0, finder.known)
    }
}

/** Ausgeschaltet ist nichts davon da. */
class FinderOffTest : AppRobot() {
    @get:Rule(order = -1) val off = object : ExternalResource() { override fun before() { Graph.withSearch = false }; override fun after() { Graph.withSearch = BuildConfig.SEARCH } }
    @Test fun `ohne Schalter wird nichts gemerkt, gesammelt oder zusätzlich gelesen`() {
        login(); assertNull(graph.finder)
        val j = graph.scope.async { graph.repository.movieDetails(1) }; until { j.isCompleted }; assertNotNull(graph.repository.knownMovie(1))
        until { File(ui.activity.filesDir, "catalog.json").exists() }
        repeat(30) { shadowOf(android.os.Looper.getMainLooper()).idleFor(Duration.ofSeconds(10)); Thread.sleep(5) }
        assertEquals("Nur die eine Seite, die jemand geöffnet hat", 1, server.requests.count { "get_vod_info" in it || "get_series_info" in it })
        assertFalse(File(ui.activity.filesDir, "suche").exists())
    }
}
