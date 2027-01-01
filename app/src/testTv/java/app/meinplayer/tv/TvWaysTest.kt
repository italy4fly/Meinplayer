package app.meinplayer.tv

import android.view.KeyEvent
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.isFocused
import androidx.lifecycle.ViewModelProvider
import app.meinplayer.core.ContentType
import app.meinplayer.data.Keys
import app.meinplayer.ui.finds
import app.meinplayer.showCovers
import app.meinplayer.ui.NavViewModel
import app.meinplayer.ui.Screen
import app.meinplayer.ui.Tab
import app.meinplayer.playback.PlayState
import app.meinplayer.playback.Playable
import app.meinplayer.playback.PlaybackController
import app.meinplayer.playback.Status
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Test
import org.robolectric.annotation.Config
import kotlin.random.Random

/** Kreuz und quer über jede Seite: Der Fokus ist immer da, ganz zu sehen, geht dorthin, wohin die Taste zeigt, und sein Ring verdeckt keinen Nachbarn und keine Schrift. */
class TvWaysTest : TvRobot() {
    private val nav get() = ViewModelProvider(ui.activity)[NavViewModel::class.java]
    /** Was schon da war, bevor der Player darüber aufging. Man sieht es nicht mehr. */
    private var below = emptySet<Int>()
    private val wrong = linkedSetOf<String>()

    private fun SemanticsNode.place() = Rect(positionInRoot, androidx.compose.ui.geometry.Size(size.width.toFloat(), size.height.toFloat()))
    private fun here() = ui.onAllNodes(isFocused(), useUnmergedTree = true).fetchSemanticsNodes(false).lastOrNull()
    private fun targets() = ui.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.Focused), useUnmergedTree = true).fetchSemanticsNodes(false)
    private fun words() = ui.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.Text), useUnmergedTree = true).fetchSemanticsNodes(false)
    private fun SemanticsNode.top() = generateSequence(this) { it.parent }.last().id
    private fun SemanticsNode.inside(other: SemanticsNode) = generateSequence(this) { it.parent }.any { it.id == other.id }
    private fun Rect.hits(other: Rect) = left < other.right - 1 && other.left < right - 1 && top < other.bottom - 1 && other.top < bottom - 1

    private fun look(page: String) {
        val dp = ui.activity.resources.displayMetrics.density
        val at = here(); val name = focus().take(50)
        if (at == null) { wrong += "$page: kein Fokus"; return }
        val seen = at.boundsInRoot; val whole = at.place()
        if (seen.width < whole.width - 2 || seen.height < whole.height - 2 || seen.left < 0 || seen.top < 0 || seen.right > 960 * dp || seen.bottom > 540 * dp) wrong += "$page: „$name“ ist angeschnitten, $seen statt $whole"
        // Wird es eng, darf nichts zusammengedrückt werden: Der Knopf wäre dann zwar „ganz“ zu sehen, aber nur als Strich. Nur der Balken im Player ist niedriger.
        if (at.size.height < 36 * dp && "Position" !in name) wrong += "$page: „$name“ ist nur ${at.size.height / dp} dp hoch"
        // Zeilen einer Liste werden weiss, alles andere trägt den Ring. Auf Tasten ist er schmaler. Die offene Leiste liegt mit Absicht dunkel über der Seite.
        val others = targets().filter { it.id !in below && !(it.boundsInRoot.width > 900 * dp && it.boundsInRoot.height > 400 * dp) && it.top() == at.top() && !it.inside(at) && !at.inside(it) && it.boundsInRoot.width > 1 }
        val line = others.any { it.boundsInRoot.let { o -> whole.width > 150 * dp && o.left == seen.left && o.width == seen.width && (o.top - seen.bottom in 0f..8 * dp || seen.top - o.bottom in 0f..8 * dp) } }
        if (whole.width > 280 * dp || line || seen.left < 20 * dp && whole.width > 150 * dp) return
        val ring = seen.inflate((if (whole.width < 60 * dp) 3f else 5.5f) * dp)
        words().filter { it.id !in below && it.top() == at.top() && !it.inside(at) && it.boundsInRoot.let { b -> b.width > 1 && b.height > 1 } && it.config.getOrNull(SemanticsProperties.Text).orEmpty().any { t -> t.isNotBlank() } }
            .forEach { w -> if (ring.hits(w.boundsInRoot.deflate(1.5f * dp))) wrong += "$page: Ring von „$name“ trifft „${texts(w).trim().take(40)}“, $ring ${w.boundsInRoot}" }
        others.forEach { t -> if (ring.hits(t.boundsInRoot)) wrong += "$page: Ring von „$name“ trifft Nachbar „${texts(t).trim().take(40)}“" }
    }

    private fun walk(page: String, steps: Int = 70, keys: String = "RRDDLDRUDRLDDRUL") {
        until("Fokus auf $page") { focus().isNotEmpty() || here() != null }; pause(500); look(page)
        val dice = Random(7)
        repeat(steps) { n ->
            val key = if (n < keys.length) keys[n] else "RRLDDDU"[dice.nextInt(7)]
            val from = here(); val was = from?.place(); val name = focus().take(50)
            val old = targets().associate { it.id to it.boundsInRoot }; val seen = old[from?.id] ?: was
            when (key) { 'R' -> right(); 'L' -> left(); 'U' -> up(); else -> down() }
            if (here() == null) try { until("wieder Fokus") { here() != null } } catch (_: AssertionError) { wrong += "$page: nach $key von „$name“ ist der Fokus weg"; return }
            ui.mainClock.advanceTimeBy(700); ui.waitForIdle()
            val to = here() ?: return@repeat; look(page)
            val target = old[to.id]
            if (to.id == from?.id || target == null || seen == null || target.width < 2 || target.height < 2) return@repeat
            val ok = when (key) { 'R' -> target.center.x > seen.center.x; 'L' -> target.center.x < seen.center.x; 'U' -> target.center.y < seen.center.y; else -> target.center.y > seen.center.y }
            if (!ok) wrong += "$page: $key von „$name“ geht nach „${focus().take(50)}“, $seen nach $target"
        }
    }
    private fun done() = assertTrue(wrong.joinToString("\n"), wrong.isEmpty())
    private fun go(tab: Tab) { ui.runOnUiThread { nav.stack.clear(); nav.select(tab) }; pause(500) }
    private fun open(screen: Screen, steps: Int = 70) { ui.runOnUiThread { nav.stack.clear(); nav.open(screen) }; pause(700); walk(screen.toString(), steps) }
    private fun begin() { server.showCovers(ui.activity); login { history() }; until("Fokus") { focus().isNotEmpty() } }

    @Test @Config(fontScale = 1.3f) fun everyTabLarge() = everyTab()
    @Test fun everyTab() { begin(); for (tab in Tab.entries) { go(tab); walk(tab.name) }; done() }

    /** Langer Titel und grosse Schrift: Was danach kommt und was OK tut, steht trotzdem ganz da. */
    @Test @Config(fontScale = 1.3f) fun thePanelHasRoomForWhatFollows() {
        server.renames = listOf("Tatort: Borowski und das Meer" to "Die unglaubliche und reichlich verwickelte Geschichte vom Uhrmacher"); begin(); go(Tab.LIVE); see("OK halten"); see("Maischberger"); pause(500); shot("49-programm-gross")
        for (w in listOf("Tagesthemen", "Maischberger", "Sportschau", "OK halten")) words().last { w in texts(it) }.let { if (it.size.height < 30 || it.boundsInRoot.height < it.size.height - 1 || it.boundsInRoot.bottom > 1024) wrong += "„$w“ ist abgeschnitten, ${it.boundsInRoot} von ${it.size}" }
        done()
    }

    @Test @Config(fontScale = 1.3f) fun everyTitleLarge() = everyTitle()
    @Test fun everyTitle() {
        begin(); val lib = graph.repository.catalog.value!!
        open(Screen.MovieDetail(3)); ui.runOnUiThread { nav.open(Screen.SeriesDetail(lib.series.first().id)) }; see("1. "); pause(800)
        words().filter { texts(it).trim().matches(Regex("\\d\\. .+")) }.forEach { if (it.boundsInRoot.height < it.size.height - 1 || it.size.height < 30) wrong += "Folge „${texts(it).trim()}“ ist unten abgeschnitten" }
        open(Screen.SeriesDetail(lib.series.first().id)); open(Screen.Guide("zdf")); open(Screen.Guide("sat1")); done()
    }

    @Test @Config(fontScale = 1.3f) fun everySettingLarge() = everySetting()
    @Test fun everySetting() {
        begin(); runBlocking { graph.pin.set("2580") }; var kid = ""
        ui.runOnUiThread { kid = graph.user.addProfile("Mia", 3, child = true) }
        for (s in listOf(Screen.Settings, Screen.Family, Screen.EditProfile(kid), Screen.EditProfile(null), Screen.Access(kid), Screen.Devices, Screen.Logins, Screen.Categories(ContentType.LIVE))) open(s, 45)
        done()
    }

    @Test @Config(fontScale = 1.3f) fun everyWindowLarge() = everyWindow()
    @Test fun menuAndColours() {
        begin(); go(Tab.LIVE); right(); pause(500); hold(); focusOn("Favoriten"); pause(400); shot("49-menue"); walk("Sendermenü", 12); back(); pause(400)
        open(Screen.EditProfile(null), 0); until("Farbe") { if ("Farbe" in focus()) true else { down(); false } }; right(2); pause(400); shot("49-farbe"); look("Farbe"); done()
    }

    @Test fun everyWindow() {
        begin(); runBlocking { graph.pin.set("2580") }; ui.runOnUiThread { graph.user.addProfile("Mia", 3, child = true); graph.pin.lock() }
        fun move(code: Int, n: Int) { ui.runOnUiThread { nav.stack.clear(); nav.select(Tab.MOVIES) }; pause(600); press(code); pause(500); walk("Menü $code", n) }
        move(KeyEvent.KEYCODE_MENU, 20); back(); pause(500)
        ui.runOnUiThread { nav.stack.clear(); nav.select(Tab.HOME) }; pause(500); left(3); until("Profil") { if ("Ich" in focus()) true else { up(); false } }; ok(); see("Wer schaut?")
        until("Verwalten") { if ("verwalten" in focus() || "bearbeiten" in focus()) true else { down(); false } }; ok(); see("Eltern-PIN"); walk("PIN", 40); pause(300); shot("49-pin"); done()
    }

    private fun player(live: Boolean) {
        begin(); val lib = graph.repository.library.value!!; pause(1_500); below = (words() + targets()).map { it.id }.toSet()
        ui.runOnUiThread { playing(if (live) lib.channels.first().let { Playable.Live(it, it.variants.first(), lib.channels) } else Playable.Film(lib.movieById.getValue(2))) }
        // Erst wenn der Player die Tasten hat, zählt die Taste ihm und nicht der Seite darunter.
        pause(800); press(KeyEvent.KEYCODE_MENU); focusOn(if (live) "Senderliste" else "Abspielen"); pause(600)
    }
    @Suppress("UNCHECKED_CAST")
    private fun playing(item: Playable) {
        graph.player.expanded.value = true
        (PlaybackController::class.java.getDeclaredField("_state").apply { isAccessible = true }.get(graph.player) as MutableStateFlow<PlayState>).value = PlayState(item, Status.PAUSED, positionMs = 3_120_000, durationMs = 5_220_000)
    }
    @Test fun theFilmPlayer() { player(false); walk("Film", 40, "RRRLUDLRRRRRLL"); done() }
    @Test fun theLivePlayer() { player(true); walk("Sender", 30, "RRRRRRLLRLLRRRR"); done() }

    /** Steht auf [text], auch wenn es erst ein Stück weiter kommt. */
    private fun find(text: String, step: () -> Unit) = until(text) { if (text in focus()) true else { step(); false } }
    private fun withPlayer(live: Boolean, entry: String, name: String) { find(entry) { right() }; ok(); pause(500); look(name); shot("49-fenster-$name"); walk(name, 14, "DDDDUUDD"); back(); focusOn(entry) }

    @Test @Config(fontScale = 1.3f) fun playerWindowsLarge() = playerWindows()
    @Test fun playerWindows() {
        player(false); for ((e, n) in listOf("Ton & Text" to "Ton", "Bildformat" to "Format", "Timer" to "Timer")) withPlayer(false, e, n)
        back(); player2live(); focusOn("Senderliste"); withPlayer(true, "Qualität", "Qualitaet"); done()
    }
    private fun player2live() { val lib = graph.repository.library.value!!; ui.runOnUiThread { playing(lib.channels.first { it.variants.size > 1 }.let { Playable.Live(it, it.variants.first(), lib.channels) }) }; pause(800); press(KeyEvent.KEYCODE_MENU); pause(600) }

    @Test @Config(fontScale = 1.3f) fun typingAndChoosingLarge() = typingAndChoosing()
    @Test fun typingAndChoosing() {
        begin(); open(Screen.EditProfile(null), 0); focusOn("Name"); ok(); pause(400); shot("49-tastatur"); walk("Tastatur", 50); back(); pause(400)
        find("Avatar gestalten") { down() }; ok(); pause(400); shot("49-avatar"); walk("Avatar", 24, "DDDDDDDUUU"); back(); pause(400)
        runBlocking { graph.pin.set("2580") }; var kid = ""; ui.runOnUiThread { kid = graph.user.addProfile("Mia", 3, child = true) }
        open(Screen.EditProfile(kid), 0); find("Profil löschen") { down() }; ok(); focusOn("Abbrechen"); shot("49-loeschen"); walk("Löschen", 8, "RLRLUD"); back(); pause(400)
        open(Screen.Access(kid), 0); right(); pause(300); ok(); pause(300); back(); focusOn("Weiter auswählen"); shot("49-frage"); walk("Noch nicht freigegeben", 10, "RRRLLL"); back(); pause(300)
        if (graph.finds != null) { go(Tab.MOVIES); find("Filtern") { up() }; ok(); pause(600); shot("49-filter"); walk("Filter", 24); back(); pause(400); open(Screen.Person("Michael Herbig"), 20); shot("49-person") }
        done()
    }

    @Test fun welcome() { var turn = 0; see("Willkommen"); shot("49-willkommen"); walk("Anmelden", 20); until("von Hand") { if ("Fernbedienung tippen" in focus()) true else { press(if (turn++ % 6 < 3) KeyEvent.KEYCODE_DPAD_DOWN else KeyEvent.KEYCODE_DPAD_UP); false } }; ok(); pause(600); shot("49-anmelden"); walk("Von Hand", 30); done() }
    @Test @Config(fontScale = 1.3f) fun welcomeLarge() = welcome()

    /** Sechs Kacheln, auch mit grosser Schrift. */
    @Test fun whoWatches() {
        begin()
        ui.runOnUiThread { for ((i, n) in listOf("Mia", "Papa", "Mama", "Oma Gertrud", "Opa").withIndex()) graph.user.addProfile(n, i + 1, child = i == 0); ViewModelProvider(ui.activity)[TvHub::class.java].choosing = true }
        see("Wer schaut?"); walk("Wer schaut", 30); shot("49-sechs-profile")
        val six = ui.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.Focused), useUnmergedTree = true).fetchSemanticsNodes().filter { it.boundsInRoot.width in 200f..270f }.map { it.size.width }
        assertTrue("$six", six.size == 6 && six.toSet().size == 1); done()
    }

    @Test fun theChildsPages() {
        server.showCovers(ui.activity); login()
        ui.runOnUiThread { val kid = graph.user.addProfile("Mia", 3, child = true); graph.user.editProfile(kid) { it.copy(access = app.meinplayer.core.KidsPolicy.suggestion(graph.repository.catalog.value!!).copy(confirmed = true, daytimeOnly = false)) }; graph.switchProfile(kid) }
        pause(1_500); val names = mapOf(Tab.HOME to "Start", Tab.LIVE to "Live-TV", Tab.MOVIES to "Filme", Tab.SERIES to "Serien", Tab.SEARCH to "Suche")
        // Über die Leiste, wie ein Kind: Auf einer Seite, auf der noch nichts steht, bleibt man dort.
        for (tab in Tab.entries) {
            left(5); up(8); until("Leiste: ${names[tab]}") { if (names.getValue(tab) in focus()) true else { down(); false } }; ok(); until("$tab") { nav.tab == tab }; pause(600)
            walk("Kind $tab", 35)
        }
        done()
    }
}
