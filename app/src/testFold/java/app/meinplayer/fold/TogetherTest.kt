package app.meinplayer.fold

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Looper
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelProvider
import androidx.window.layout.FoldingFeature
import androidx.window.layout.WindowLayoutInfo
import androidx.window.testing.layout.FoldingFeature
import androidx.window.testing.layout.WindowLayoutInfoPublisherRule
import app.meinplayer.AppRobot
import app.meinplayer.ReminderReceiver
import app.meinplayer.Reminders
import app.meinplayer.core.KidsPolicy
import app.meinplayer.core.Program
import app.meinplayer.core.ProgramGuide
import app.meinplayer.data.Keys
import app.meinplayer.data.Library
import app.meinplayer.playback.PlayState
import app.meinplayer.playback.Playable
import app.meinplayer.playback.PlaybackController
import app.meinplayer.playback.Status
import app.meinplayer.ui.Corner
import app.meinplayer.ui.NavViewModel
import app.meinplayer.ui.Rebuilds
import app.meinplayer.ui.Screen
import app.meinplayer.ui.Tab
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.lang.ref.WeakReference

private const val INSIDE = "w852dp-h883dp-390dpi"
private const val OUTSIDE = "w411dp-h892dp-420dpi"

/** Was sich erst zeigt, wenn alles zusammenkommt: kleines Bild, Erinnerungen, Suche, Titel und Klappen. So, wie eine Familie es an einem Abend benutzt. */
@Config(sdk = [35], qualifiers = INSIDE)
class TogetherTest : AppRobot() {
    override val guides = listOf(ProgramGuide.Feed(server.guide, "DE"))
    @get:Rule(order = -1) val hinge = WindowLayoutInfoPublisherRule()
    private val nav get() = ViewModelProvider(ui.activity)[NavViewModel::class.java]
    private val library get() = graph.repository.library.value!!
    private val player get() = graph.player
    private val now get() = System.currentTimeMillis() / 1000
    @Suppress("UNCHECKED_CAST")
    private val state get() = PlaybackController::class.java.getDeclaredField("_state").apply { isAccessible = true }.get(player) as MutableStateFlow<PlayState>
    private val live get() = (state.value.item as? Playable.Live)?.channel?.key

    private fun bend(s: FoldingFeature.State, way: FoldingFeature.Orientation) { hinge.overrideWindowLayoutInfo(WindowLayoutInfo(listOf(FoldingFeature(ui.activity, state = s, orientation = way)))); ui.waitForIdle() }
    private fun flat() = bend(FoldingFeature.State.FLAT, FoldingFeature.Orientation.VERTICAL)
    private fun table() = bend(FoldingFeature.State.HALF_OPENED, FoldingFeature.Orientation.HORIZONTAL)
    private fun turn(to: String) {
        if (to != INSIDE) hinge.overrideWindowLayoutInfo(WindowLayoutInfo(emptyList()))
        ui.runOnUiThread { RuntimeEnvironment.setQualifiers(to); ui.activity.onConfigurationChanged(ui.activity.resources.configuration); ui.activity.window.decorView.dispatchConfigurationChanged(ui.activity.resources.configuration) }
        ui.waitForIdle()
    }
    private fun begin(inside: Boolean = true) {
        server.guideTitles = listOf("Tatort: Das Haus am See", "Tagesschau", "Der Bergdoktor", "Quiz am Abend")
        login(); if (inside) flat()
        until { graph.repository.programGuide.state.value.let { it.loadedAt > 0 && !it.loading } }
    }
    private fun show(s: PlayState) { ui.runOnUiThread { player.expanded.value = true; state.value = s }; ui.waitForIdle() }
    private fun channel(n: Int = 0) = show(library.channels[n].let { PlayState(Playable.Live(it, it.variants[0], library.channels), Status.PLAYING) })
    private fun film(at: Long = 1_260_000, id: Int = 1) = show(PlayState(Playable.Film(library.movieById.getValue(id)), Status.PLAYING, positionMs = at, durationMs = 5_220_000))
    private fun back() { ui.runOnUiThread { ui.activity.onBackPressedDispatcher.onBackPressed() }; ui.waitForIdle() }
    /** Der echte Player findet hier kein Video. Damit sein Fehler nicht genau vor „Zurück“ kommt, geschieht beides in einem Zug. */
    private fun dock() { ui.runOnUiThread { state.value = state.value.copy(status = Status.PLAYING, notice = null, error = null); player.expanded.value = true; ui.activity.onBackPressedDispatcher.onBackPressed() }; ui.waitForIdle(); assertTrue(player.docked.value && !player.expanded.value) }
    private fun to(corner: Corner) { ui.runOnUiThread { graph.dockSpot.move(corner) }; ui.waitForIdle() }
    private fun shows(text: String) = until { ui.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty() }
    private fun gone(text: String) = until { ui.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isEmpty() }
    private fun search(text: String) { nav.takeIf { it.tab != Tab.SEARCH }?.let { tap("Suche") }; ui.waitForIdle(); ui.onNode(hasSetTextAction()).performTextReplacement(text) }
    private fun bells() = ui.onAllNodes(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Switch))
    private fun window(): DpRect {
        val p = ui.onNodeWithContentDescription("Kleines Bild", substring = true).getBoundsInRoot(); val x = ui.onAllNodesWithContentDescription("Beenden").onLast().getBoundsInRoot()
        return DpRect(minOf(p.left, x.left), minOf(p.top, x.top), maxOf(p.right, x.right), maxOf(p.bottom, x.bottom))
    }
    private fun DpRect.meets(o: DpRect) = left < o.right && o.left < right && top < o.bottom && o.top < bottom
    private fun remind(key: String, title: String = "Aktenzeichen XY", start: Long = now + 100) = ui.runOnUiThread { graph.reminders.toggle(library.channels.first { it.key == key }, Program(title, "", start, start + 5400, null, false)) }
    private fun ring() { graph.reminders.now = { now + 61 }; graph.reminders.check() }
    private fun child(): String {
        lateinit var id: String
        ui.runOnUiThread { id = graph.user.addProfile("Mia", 2, true); graph.user.editProfile(id) { it.copy(access = KidsPolicy.suggestion(graph.repository.catalog.value!!).copy(confirmed = true)) } }
        runBlocking { graph.pin.set("2580") }
        return id
    }
    private fun keyboard(height: Dp) {
        val px = with(ui.density) { height.roundToPx() }; val ime = WindowInsetsCompat.Type.ime()
        ui.runOnUiThread { ViewCompat.dispatchApplyWindowInsets(ui.activity.window.decorView, WindowInsetsCompat.Builder().setInsets(ime, Insets.of(0, 0, 0, px)).setVisible(ime, px > 0).build()) }; ui.waitForIdle()
    }

    // ---- Aufgestellt wie ein Laptop

    /** Oben schaut das kleine Bild zu, darunter wird gestöbert: Dann beginnt die Bühne unter dem Knick, statt quer darüber zu liegen. */
    @Test fun nothingLiesAcrossTheHinge() {
        begin(); table(); film(); dock(); to(Corner.TOP_RIGHT); tap("Start"); shows("Jetzt im Fernsehen"); ui.waitForIdle(); shot("R1-aufgestellt-start")
        val fold = 441.dp
        assertTrue(window().bottom < fold)
        assertTrue("${ui.onNodeWithText("Jetzt im Fernsehen").getBoundsInRoot()}", ui.onNodeWithText("Jetzt im Fernsehen").getBoundsInRoot().top >= fold)
        tap("Filme"); shows("Lola rennt"); tap("Lola rennt"); shows("Abspielen"); ui.waitForIdle(); shot("R2-aufgestellt-film")
        val name = ui.onAllNodesWithText("Lola rennt").fetchSemanticsNodes().map { it.boundsInRoot }.filter { it.left > 426 * ui.density.density }.maxOf { it.top }
        assertTrue("Der Titel steht unter dem Knick: $name", name >= with(ui.density) { fold.toPx() })
        val play = ui.onNodeWithText("Abspielen").getBoundsInRoot(); assertTrue("$play", play.bottom < 883.dp && play.top > fold)
        to(Corner.TOP_LEFT); shot("R3-aufgestellt-film-links"); assertTrue("Rechts ist nichts im Weg, dort bleibt es oben", ui.onNodeWithText("Abspielen").getBoundsInRoot().bottom < fold)
        to(Corner.BOTTOM_RIGHT); tap("Start"); ui.waitForIdle(); assertTrue(ui.onNodeWithText("Jetzt im Fernsehen").getBoundsInRoot().top < 200.dp)
    }
    @Test fun nothingLiesAcrossTheHingeWithLargeType() {
        RuntimeEnvironment.setFontScale(1.5f); ui.activityRule.scenario.recreate(); begin(); table(); film(); dock(); to(Corner.TOP_RIGHT); tap("Start"); shows("Jetzt im Fernsehen"); ui.waitForIdle(); shot("R4-aufgestellt-start-gross")
        assertTrue(ui.onNodeWithText("Jetzt im Fernsehen").getBoundsInRoot().top >= 441.dp)
        tap("Live-TV"); shows("Live ansehen"); ui.waitForIdle(); shot("R5-aufgestellt-live-gross"); assertTrue(ui.onNodeWithText("Live ansehen").getBoundsInRoot().top >= 441.dp)
    }

    // ---- Erinnerung und kleines Bild

    /** Der Hinweis kommt, während das Bild klein in einer Ecke liegt: Beides muss sich bedienen lassen, überall. */
    @Test fun theBannerAndThePictureShareTheScreen() {
        begin(); channel(); dock(); remind("zdf"); ring(); shows("Aktenzeichen XY"); ui.waitForIdle()
        fun clear(where: String) {
            val picture = window()
            for (n in listOf(ui.onNodeWithText("Einschalten"), ui.onNodeWithContentDescription("Erinnerung schliessen"))) n.assertIsDisplayed()
            val banner = ui.onNodeWithText("Einschalten").getBoundsInRoot()
            // Am oberen Rand des Bildes darf er kurz ein paar Punkte bedecken, mehr nicht.
            assertTrue("$where: $banner auf $picture", !banner.meets(picture) || banner.bottom - picture.top < 4.dp)
            val pause = ui.onAllNodesWithContentDescription("Pause").onLast().getBoundsInRoot(); assertTrue(where, pause.top > banner.bottom)
        }
        for (c in Corner.entries) { to(c); clear("$c"); if (c.top) shot("R6-hinweis-${c.name.lowercase()}") }
        to(Corner.TOP_RIGHT); table(); clear("aufgestellt"); flat()
        search("Tatort"); shows("Im Fernsehen"); to(Corner.BOTTOM_RIGHT); keyboard(320.dp); clear("Tastatur"); shot("R7-hinweis-tastatur"); keyboard(0.dp)
        turn(OUTSIDE); clear("aussen"); shot("R8-hinweis-aussen"); keyboard(300.dp); clear("aussen mit Tastatur"); keyboard(0.dp)
        turn(INSIDE); flat(); tap("Einschalten"); until { live == "zdf" }; gone("Aktenzeichen XY"); assertTrue("Was man einschaltet, geht gross auf", player.expanded.value)
    }

    @Test fun switchingOnKeepsThePlaceInTheFilm() {
        begin(); film(1_260_000); dock(); remind("zdf")
        ui.runOnUiThread { state.value = state.value.copy(status = Status.PLAYING, positionMs = 2_000_000) }
        ring(); shows("Aktenzeichen XY"); tap("Einschalten"); until { live == "zdf" }
        assertEquals(2_000_000L, graph.user.data.value.progress[Keys.movie(1)]?.positionMs)
    }

    @Test fun switchingOnWhileCastingGoesToTheTelevision() {
        begin(); channel(); ui.runOnUiThread { cast.connect() }; until { cast.loads.isNotEmpty() }
        remind("zdf"); ring(); shows("Aktenzeichen XY"); ui.waitForIdle(); shot("R9-hinweis-fernseher"); tap("Einschalten")
        until { (cast.loads.last().item as? Playable.Live)?.channel?.key == "zdf" }
        assertNull("Am Handy läuft nichts daneben", player.local.value); assertTrue(!player.docked.value)
    }

    /** Im Bild im Bild gibt es keinen Platz für den Hinweis: Er geht zu den Benachrichtigungen und steht danach wieder oben. */
    @Test fun insideAndroidsWindowItWaits() {
        begin(); shadowOf(ui.activity.application).grantPermissions(Manifest.permission.POST_NOTIFICATIONS); shadowOf(ui.activity.packageManager).setSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE, true)
        channel(); dock(); remind("zdf")
        fun pip(on: Boolean) { ui.runOnUiThread { ui.activity.onPictureInPictureModeChanged(on, ui.activity.resources.configuration) }; ui.waitForIdle() }
        pip(true); ring(); ui.waitForIdle(); assertTrue(graph.reminders.banner.value.isEmpty())
        pip(false); shows("Aktenzeichen XY"); assertTrue(player.docked.value); assertEquals("daserste", live)
    }

    /** Geht die App in den Hintergrund, darf nichts mehr als Hinweis in ihr landen: Dort sähe es niemand. Es zählt, dass sie sich vorher abmeldet. */
    @Test fun aReminderNeverRingsIntoAnInvisibleApp() {
        begin(); remind("zdf"); ring(); shows("Aktenzeichen XY")
        val seen = mutableListOf<Boolean>(); val listen = CoroutineScope(Dispatchers.Unconfined)
        listen.launch { graph.reminders.banner.collect { seen += graph.sync.seen } }; seen.clear()
        ui.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
        assertEquals("Beim Weggehen gilt die App schon als unsichtbar", listOf(false), seen.toList()); seen.clear()
        ui.activityRule.scenario.moveToState(Lifecycle.State.RESUMED); shows("Aktenzeichen XY")
        assertEquals("Beim Wiederkommen gilt sie schon als sichtbar", listOf(true), seen.toList()); listen.cancel()
    }

    @Test fun aStrangeMessageRingsNothing() {
        begin(); remind("zdf"); graph.reminders.now = { now + 61 }
        fun send(action: String?) { ReminderReceiver().onReceive(ui.activity.applicationContext, Intent(action)); repeat(10) { Thread.sleep(20); shadowOf(Looper.getMainLooper()).idle() } }
        send(null); send("irgend.etwas"); assertTrue(graph.reminders.banner.value.isEmpty())
        send(Reminders.WINDOW); until { graph.reminders.banner.value.isNotEmpty() }
    }

    /** Mia bekommt das Handy, während Papas Sender klein läuft: Das Bild geht, seine Erinnerung verrät nichts, und zurück bei Papa ist alles da. */
    @Test fun anotherPersonTakesOver() {
        begin(); channel(); dock(); remind("zdf", "Der Exorzist"); val papa = graph.user.active.id; val mia = child()
        ui.runOnUiThread { nav.reset(); graph.switchProfile(mia) }; until { graph.repository.library.value?.profileId == mia }
        assertNull(state.value.item); assertTrue(!player.docked.value)
        ring(); shows("Eine Sendung beginnt gleich"); assertTrue(ui.onAllNodesWithText("Exorzist", substring = true).fetchSemanticsNodes().isEmpty())
        ui.runOnUiThread { graph.switchProfile(papa) }; shows("Der Exorzist")
        // Das Kinderprofil wird gelöscht: Papas Erinnerung bleibt.
        ui.runOnUiThread { graph.user.removeProfile(mia) }; ui.waitForIdle(); assertEquals(1, graph.reminders.notes.value.reminders.size)
        tap("Einschalten"); until { live == "zdf" }
    }

    // ---- Wege durch die App

    @Test fun backTakesTheSameWay() {
        begin(false); turn(OUTSIDE); film(id = 2); dock(); tap("Filme"); shows("Lola rennt"); tap("Lola rennt"); shows("Mehr wie dieser")
        val first = nav.stack.single()
        val more = library.movies.first { it.id != (first as Screen.MovieDetail).id }
        ui.runOnUiThread { nav.follow(Screen.MovieDetail(more.id)) }; ui.waitForIdle(); assertEquals(2, nav.stack.size); shot("R10-aussen-titel-klein")
        turn(INSIDE); flat(); assertEquals(2, nav.stack.size); assertTrue(player.docked.value)
        ui.onNodeWithContentDescription("Kleines Bild", substring = true).performClick(); ui.waitForIdle(); assertTrue(player.expanded.value)
        dock(); assertEquals("Klein zählt nicht als Schritt zurück", 2, nav.stack.size)
        back(); assertEquals(first, nav.stack.single()); back(); assertTrue(nav.stack.isEmpty()); assertEquals(Tab.MOVIES, nav.tab)
        back(); assertEquals(Tab.HOME, nav.tab); assertTrue(player.docked.value)
    }

    @Test @Config(qualifiers = OUTSIDE) fun fromTheSearchToAChannelAndBack() {
        begin(false); search("Tatort"); shows("Jetzt, noch"); ui.waitForIdle()
        ui.onAllNodes(hasText("Tatort: Das Haus am See") and hasClickAction()).onFirst().performClick(); shows("Live ansehen")
        ui.onNodeWithText("Live ansehen").performClick(); ui.waitForIdle(); assertTrue(player.expanded.value); val key = live
        dock(); ui.onNodeWithText("Live ansehen").assertIsDisplayed(); shot("R11-aussen-sender-klein")
        back(); ui.onNode(hasSetTextAction()).assertIsDisplayed(); ui.onNode(hasSetTextAction() and hasText("Tatort")).assertIsDisplayed(); assertEquals(key, live); shot("R12-aussen-suche-klein")
        turn(INSIDE); flat(); ui.onNode(hasSetTextAction() and hasText("Tatort")).assertIsDisplayed(); assertTrue(player.docked.value); shot("R13-innen-suche-klein")
    }

    /** Glocken in der rechten Spalte: gross genug, und auch die letzte lässt sich unter dem kleinen Bild hervorholen. */
    @Test fun everyBellCanBeReached() {
        begin(); channel(); dock(); to(Corner.BOTTOM_RIGHT); ui.runOnUiThread { nav.select(Tab.LIVE); nav.open(Screen.Guide("zdf")) }; until { bells().fetchSemanticsNodes().size >= 3 }; ui.waitForIdle(); shot("R14-glocken")
        val lists = ui.onAllNodes(hasScrollToNodeAction()); val right = lists.fetchSemanticsNodes().indices.maxBy { lists.fetchSemanticsNodes()[it].boundsInRoot.left }
        repeat(12) { lists[right].performTouchInput { swipe(center, center - Offset(0f, height * 0.4f), 200) }; ui.waitForIdle() }; shot("R15-glocken-ende")
        val picture = window()
        val last = bells().fetchSemanticsNodes().indices.map { bells()[it].getBoundsInRoot() }.filter { it.left > 426.dp }.maxBy { it.top.value }
        assertTrue("$last unter $picture", !last.meets(picture)); assertTrue("$last", last.width >= 47.5.dp && last.height >= 47.5.dp)
    }

    /** Neben einer zweiten App: Auch in einem niedrigen oder schmalen Fenster bleibt neben dem kleinen Bild genug Platz. */
    @Test fun besideAnotherApp() {
        begin(); channel(); dock()
        for ((name, size) in listOf("niedrig" to "w852dp-h500dp-390dpi", "mittel" to "w640dp-h883dp-390dpi", "schmal" to "w420dp-h883dp-390dpi", "klein" to "w420dp-h430dp-390dpi")) {
            turn(size)
            for (c in listOf(Corner.TOP_RIGHT, Corner.BOTTOM_RIGHT)) {
                to(c); tap("Start"); ui.waitForIdle(); val w = window(); val h = ui.onRoot().getBoundsInRoot()
                assertTrue("$name $c: $w in $h", w.left >= 0.dp && w.right <= h.right && w.top >= 0.dp && w.bottom <= h.bottom)
                // Das Wort auf dem grossen Knopf braucht seinen Platz.
                if (name == "mittel") ui.onNodeWithText("Ansehen").getBoundsInRoot().let { assertTrue("$name $c: $it", it.width >= 140.dp) }
                shot("R16-$name-${c.name.lowercase()}")
            }
        }
    }

    // ---- Ruhe und Speicher

    /** Neben dem kleinen Bild wird alle zehn Sekunden gemerkt, wie weit der Film ist. Die grosse Karte darf dabei nicht jedes Mal aufblitzen. */
    @Test fun theStartPageDoesNotFlicker() {
        begin(); film(); dock(); tap("Start"); shows("Weiterschauen"); ui.waitForIdle()
        // Bei angehaltener Uhr lässt sich nur das ganze Fenster festhalten. Gemessen wird das Licht auf der linken Hälfte der Bühne.
        fun light(name: String): Double {
            shot(name); val image = android.graphics.BitmapFactory.decodeFile("${System.getProperty("bilder")}/$name.png")
            return (image.width / 6 until image.width / 2 step 9).sumOf { x -> (image.height / 8 until image.height / 2 step 9).sumOf { y -> androidx.compose.ui.graphics.Color(image.getPixel(x, y)).luminance().toDouble() } }
        }
        val before = light("R17-start-film-klein")
        ui.mainClock.autoAdvance = false
        ui.runOnUiThread {
            state.value = state.value.copy(positionMs = state.value.positionMs + 10_000)
            PlaybackController::class.java.getDeclaredMethod("saveProgress").apply { isAccessible = true }.invoke(player)
        }
        repeat(3) { ui.mainClock.advanceTimeByFrame() }
        val after = light("R17-danach"); ui.mainClock.autoAdvance = true
        assertEquals("Gleich hell", 1.0, after / before, 0.03)
    }

    /** Mit Suche, Titel und Erinnerungen daneben geht nur die Zeit. */
    @Test fun allPagesRestBesideThePicture() {
        begin(); remind("zdf", start = now + 9000); film(); dock()
        fun measure(): Map<String, Int> {
            val built = mutableMapOf<String, Int>()
            until { built.clear(); Rebuilds.heard = { built.merge(it, 1, Int::plus) }; android.os.SystemClock.sleep(300); ui.waitForIdle(); built.isEmpty() }
            ui.mainClock.autoAdvance = false; repeat(3) { ui.mainClock.advanceTimeByFrame() }; built.clear()
            repeat(6) { ui.runOnUiThread { state.value = state.value.let { it.copy(status = Status.PLAYING, positionMs = it.positionMs + 500) } }; repeat(2) { ui.mainClock.advanceTimeByFrame() } }
            Rebuilds.heard = null; ui.mainClock.autoAdvance = true
            return built
        }
        // Alle 30 Sekunden schauen die Seiten auf die Uhr, das darf einmal dazwischenkommen.
        fun quiet(where: String) = generateSequence { measure() }.take(4).toList().let { all -> assertTrue("$where: $all", all.count { it == mapOf("Zeit" to 6) } >= 2) }
        search("Tatort"); shows("Im Fernsehen"); quiet("Suche")
        tap("Filme"); tap("Lola rennt"); shows("Mehr wie dieser"); quiet("Titel")
        ui.runOnUiThread { nav.open(Screen.Reminders) }; shows("Aktenzeichen XY"); quiet("Erinnerungen")
    }

    /** Ein neuer Katalog löst den alten ab. Der hat zwanzigtausend Titel und darf nicht an einer alten Suche oder an „Mehr wie dieser“ hängen bleiben. */
    @Test fun theOldCatalogueIsLetGo() {
        begin(); val nav = NavViewModel()
        // In einer eigenen Funktion, damit der Test den Katalog nicht selbst festhält.
        fun use(): WeakReference<Library> {
            val old = Library(graph.repository.catalog.value!!, false)
            nav.keep(old, "film", emptyList()); assertEquals(emptyList<Any>(), nav.alike(old, "film")); assertNull(nav.alike(library, "film"))
            nav.found = Class.forName("app.meinplayer.ui.Found").declaredConstructors.single { !it.isSynthetic }.apply { isAccessible = true }.newInstance("tatort", old.search("tatort"), null, null, old, "1")
            return WeakReference(old)
        }
        val old = use()
        until { System.gc(); old.get() == null }
        assertTrue(nav.found != null)
    }
}
