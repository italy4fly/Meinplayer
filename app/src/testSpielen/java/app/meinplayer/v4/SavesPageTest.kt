package app.meinplayer.v4

import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import app.meinplayer.data.Family
import app.meinplayer.data.Head
import app.meinplayer.data.Peer
import app.meinplayer.data.Ten
import app.meinplayer.data.Used
import app.meinplayer.data.built
import app.meinplayer.data.chosen
import app.meinplayer.data.kid
import app.meinplayer.data.shelf
import app.meinplayer.klotzhafen.Phase
import app.meinplayer.klotzhafen.Tile
import app.meinplayer.spielen.Allotment
import app.meinplayer.spielen.Book
import app.meinplayer.spielen.KlotzhafenActivity
import app.meinplayer.ui.Screen
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File
import java.time.Duration

/** Spielstände und Spielzeit auf mehreren Geräten, wie Eltern und Kind sie in der App sehen. */
@Config(sdk = [35], qualifiers = OUTSIDE)
class SavesPageTest : GameRobot() {
    private val book get() = graph.spielbuch.book.value
    private fun act(block: () -> Unit) { ui.runOnUiThread(block); ui.waitForIdle() }
    private fun link() = act { graph.user.lead(java.util.Base64.getEncoder().encodeToString(ByteArray(32).also(java.security.SecureRandom()::nextBytes))) }
    private fun hafen(kid: String = this.kid) = File(ui.activity.filesDir, "spielen/klotzhafen-$kid.txt")
    private fun town(vararg at: Int): String { lateinit var s: String; game { a -> if (a.play.phase != Phase.BUILD) a.play.press(Tile.START); at.forEach { a.play.touch(it, 0) } }; s = hafen().readText(); return s }
    private fun tidy() { until { room.desk; idle(); book.shelf(kid, "klotzhafen").heads.isNotEmpty() } }
    /** Solange ein Spiel offen ist, bewegt es sich immer: Hier läuft nur der Hauptfaden. */
    private fun quiet(ok: () -> Boolean) { repeat(200) { idle(); if (ok()) return; Thread.sleep(10) }; throw AssertionError("Nicht eingetreten") }
    private fun idle() = shadowOf(android.os.Looper.getMainLooper()).idleFor(Duration.ofMillis(50))
    /** Ein anderes Gerät hat ohne WLAN an einem eigenen Stand gebaut und meldet sich nun. */
    private fun from(device: String, text: String, line: String, game: String = "klotzhafen", at: Long = System.currentTimeMillis() - 26 * 3_600_000L, form: Int = 1) {
        val sha = graph.spielbuch.put(text); act { graph.spielbuch.change { b -> b.shelf(kid, game) { it.built(null, device, at, sha, device, form, line) } } }
    }
    private fun line(text: String) = ui.onAllNodesWithText(text).onFirst().performScrollTo().performClick()
    private fun settings() { switchTo(parent); act { graph.pin.lock(); nav.open(Screen.Settings) }; waitFor("Wiedergabe") }
    private fun peers(vararg all: Peer) { @Suppress("UNCHECKED_CAST") (graph.sync.javaClass.getDeclaredField("_peers").apply { isAccessible = true }.get(graph.sync) as MutableStateFlow<List<Peer>>).value = all.toList() }

    @Test fun parentsChooseBehindThePin() {
        family(); val two = other(); town(4); tidy(); from("Fernseher (Google TV)", two, "2 Teile im Hafen"); from("Tablet (Wohnzimmer)", "x$two", "9 Teile im Hafen", form = 9); settings(); val title = "Drei Spielstände von Mia"
        ui.onNodeWithText(title).performScrollTo(); shot("staende-einstellungen"); tap(title); waitFor("Eltern-PIN"); ui.onAllNodesWithText("Welcher Stand soll weitergehen?").assertCountEquals(0)
        typePin("2580"); waitFor("Welcher Stand soll weitergehen?"); sheetShot("staende-wahl")
        val before = book; ui.onNodeWithText("Später entscheiden").performScrollTo().performClick(); ui.waitForIdle(); assertEquals("Später heisst: Alles bleibt", before, book); waitFor(title)
    }

    /** Wählen, zurückholen und löschen, jeweils mit Rückfrage. */
    @Test fun choosingFetchingAndDropping() {
        family(); val one = town(4); tidy(); val two = other(); from("Fernseher (Google TV)", two, "2 Teile im Hafen"); settings(); line("Zwei Spielstände von Mia"); waitFor("Eltern-PIN"); typePin("2580"); waitFor("Vom Fernseher (Google TV)")
        fun pick() { ui.onAllNodesWithText("Mit diesem weiterspielen").onLast().performScrollTo().performClick(); waitFor("Mit dem Stand vom Fernseher") }
        pick(); sheetShot("staende-rueckfrage"); tap("Abbrechen"); ui.waitForIdle(); assertEquals(2, book.shelf(kid, "klotzhafen").heads.size)
        pick(); tap("Weiterspielen"); waitFor("Erledigt."); sheetShot("staende-erledigt"); until { idle(); hafen().readText() == two }; tap("Fertig"); ui.waitForIdle(); ui.onAllNodesWithText("Spielstände von Mia", substring = true).assertCountEquals(0)
        ui.onNodeWithText("Aufgehobene Spielstände").performScrollTo(); shot("staende-aufgehoben-zeile"); line("Aufgehobene Spielstände"); waitFor("Nichts davon verschwindet von selbst."); sheetShot("staende-aufgehoben"); legible(hasText("Löschen"), brightGlass)
        tap("Zurückholen"); waitFor("Der jetzige Stand wird dafür aufgehoben."); ui.onAllNodesWithText("Zurückholen").onLast().performClick(); until { idle(); hafen().readText() == one }
        waitFor("Vom Fernseher (Google TV)"); tap("Löschen"); waitFor("Diesen Stand endgültig löschen?"); sheetShot("staende-loeschen"); ui.onAllNodesWithText("Löschen").onLast().performClick(); waitFor("Gerade liegt hier nichts."); assertTrue(book.shelf(kid, "klotzhafen").aside.isEmpty()); assertEquals(one, hafen().readText())
    }
    /** Nie verbunden: Auch wer alles wegräumt, hat danach einen aufgehobenen Stand. Von anderen Geräten ist dabei keine Rede. */
    @Test fun aSingleDeviceHearsNothingOfOthers() {
        family(); val two = other(); town(4); tidy(); from("Tablet", two, "2 Teile im Hafen"); act { graph.spielbuch.change { b -> b.shelf(kid, "klotzhafen") { s -> s.copy(heads = s.heads.filter { it.by != "Tablet" }, aside = s.heads.filter { it.by == "Tablet" }) } } }
        settings(); line("Aufgehobene Spielstände"); waitFor("Eltern-PIN"); typePin("2580"); waitFor("Vom Tablet"); tap("Löschen"); waitFor("Diesen Stand endgültig löschen? Das lässt sich nicht rückgängig machen."); tap("Abbrechen"); ui.waitForIdle()
        tap("Zurückholen"); waitFor("Der jetzige Stand wird dafür aufgehoben."); ui.onAllNodesWithText("Zurückholen").onLast().performClick(); waitFor("Erledigt."); sheetShot("staende-allein"); ui.onAllNodesWithText("anderen Geräten", substring = true).assertCountEquals(0)
    }
    /** Die Rückfrage steht noch da, und auf dem Fernseher baut das Kind weiter. */
    @Test fun choosingWhileTheChildBuildsOn() {
        family(); val two = other(); town(4); tidy(); from("Fernseher (Google TV)", two, "2 Teile im Hafen"); settings(); line("Zwei Spielstände von Mia"); waitFor("Eltern-PIN"); typePin("2580"); waitFor("Vom Fernseher (Google TV)")
        fun on(text: String, line: String) = act { val sha = graph.spielbuch.put(text); graph.spielbuch.change { b -> b.shelf(kid, "klotzhafen") { s -> s.built(s.heads.first { it.by == "Fernseher (Google TV)" }, "Fernseher (Google TV)", System.currentTimeMillis(), sha, "Fernseher (Google TV)", 1, line) } } }
        ui.onAllNodesWithText("Mit diesem weiterspielen").onLast().performScrollTo().performClick(); waitFor("Mit dem Stand vom Fernseher"); on("x$two", "3 Teile im Hafen"); ui.waitForIdle(); waitFor("Mit dem Stand vom Fernseher"); tap("Weiterspielen"); waitFor("Erledigt.")
        assertTrue(room.desk.open.value.isEmpty()); assertEquals("3 Teile im Hafen", book.shelf(kid, "klotzhafen").heads.single().line)
    }
    /** Inzwischen hat jemand anders gewählt, und es gibt schon wieder zwei: Dann ist nichts erledigt, und die Auswahl kommt noch einmal. */
    @Test fun whatIsNotDecidedIsNotDone() {
        family(); val two = other(); town(4); tidy(); from("Fernseher (Google TV)", two, "2 Teile im Hafen"); settings(); line("Zwei Spielstände von Mia"); waitFor("Eltern-PIN"); typePin("2580"); waitFor("Vom Fernseher (Google TV)")
        ui.onAllNodesWithText("Mit diesem weiterspielen").onLast().performScrollTo().performClick(); waitFor("Mit dem Stand vom Fernseher")
        act { val sha = graph.spielbuch.put("y$two"); graph.spielbuch.change { b -> b.shelf(kid, "klotzhafen") { s -> s.chosen(s.heads.first { it.by != "Fernseher (Google TV)" }.id, "Handy", System.currentTimeMillis()).built(null, "Tablet (Wohnzimmer)", System.currentTimeMillis(), sha, "Tablet (Wohnzimmer)", 1, "5 Teile im Hafen") } } }; until { idle(); book.shelf(kid, "klotzhafen").heads.size == 2 }
        tap("Weiterspielen"); waitFor("Inzwischen hat sich etwas geändert"); sheetShot("staende-noch-einmal"); ui.onAllNodesWithText("Erledigt.", substring = true).assertCountEquals(0); ui.onNodeWithText("Welcher Stand soll weitergehen?").assertIsDisplayed(); assertEquals(2, book.shelf(kid, "klotzhafen").heads.size)
    }
    /** Ein zweiter Hafen, wie ihn ein anderes Gerät gebaut hätte. */
    private fun other(): String { lateinit var id: String; act { id = graph.user.addProfile("Ben", 4, child = true); graph.switchProfile(id) }; val keep = kid; kid = id; val s = town(4, 8); act { graph.switchProfile(keep); graph.user.removeProfile(id) }; kid = keep; return s }

    /** Das Spiel liegt noch im Hintergrund: Es wird gesichert und geschlossen, bevor der andere Stand kommt. */
    @Test fun anOpenGameIsClosedFirst() {
        family(); val two = other(); town(4); tidy(); from("Fernseher (Google TV)", two, "2 Teile im Hafen")
        ActivityScenario.launch(KlotzhafenActivity::class.java).use { s -> s.onActivity { it.play.press(Tile.START); it.play.touch(6, 0) }; s.moveToState(Lifecycle.State.CREATED); assertTrue(room.desk.busy("klotzhafen"))
            until { idle(); room.desk.open.value.isNotEmpty() }; val card = room.desk.open.value.single().cards.first { it.device == "Fernseher (Google TV)" }; lateinit var page: KlotzhafenActivity; s.onActivity { page = it }
            graph.scope.launch { room.desk.choose(kid, "klotzhafen", card) }; quiet { page.isFinishing }; assertTrue(hafen().readText() != two) }
        until { idle(); hafen().readText() == two }; assertFalse(room.desk.busy("klotzhafen"))
        assertEquals("Was hier zuletzt gebaut wurde, ist aufgehoben", 1, book.shelf(kid, "klotzhafen").aside.size); game { assertEquals(2, it.play.town.pieces.size) }
    }

    /** Ein Stand kommt an, während niemand spielt: Beim nächsten Öffnen ist er da. */
    @Test fun theGameOpensWithWhatArrived() {
        family(); val two = other(); from("Fernseher (Google TV)", two, "2 Teile im Hafen"); until { idle(); hafen().exists() }; game { assertEquals(2, it.play.town.pieces.size) }
    }

    @Test fun theChildHearsAboutTheSecondOne() {
        family(); val two = other(); town(4); tidy(); from("Fernseher (Google TV)", two, "2 Teile im Hafen"); act { nav.reset() }; tap("Spielen"); waitFor("Sag es deinen Eltern"); shot("staende-kind"); ui.onAllNodesWithText("Für Eltern").assertCountEquals(0)
        tap("Klotzhafen"); until { idle(); shadowOf(ui.activity).nextStartedActivity?.component?.className == KlotzhafenActivity::class.java.name }
    }

    /** „Für Eltern“ steht nur da, wenn die Zeit um ist, und führt nur zu zehn Minuten. Das Profil bleibt. */
    @Test fun tenMoreMinutesFromTheChildsPage() {
        family(); tap("Spielen"); waitFor("Bau dir"); ui.onAllNodesWithText("Für Eltern").assertCountEquals(0); play(20); waitFor("Der Hafen schläft"); act { graph.pin.lock() }
        fun button() { ui.onNode(hasScrollAction()).performScrollToNode(hasText("Für Eltern")); ui.onNodeWithText("Für Eltern").assertIsDisplayed() }
        button(); shot("zugabe-kind"); tap("Für Eltern"); waitFor("Eltern-PIN"); ui.onAllNodesWithText("Heute noch 10 Minuten").assertCountEquals(0); typePin("2580"); waitFor("Ab jetzt gerechnet"); sheetShot("zugabe"); tap("Heute noch 10 Minuten")
        until { !room.time.of(kid).over }; assertEquals(kid, graph.user.active.id); ui.waitForIdle(); ui.onNode(hasScrollAction()).performScrollToNode(hasText("Klotzhafen")); waitFor("Bau dir"); ui.onAllNodesWithText("Für Eltern").assertCountEquals(0)
        // Auch die Nächste geht nur wieder mit der PIN.
        play(10); waitFor("Der Hafen schläft"); act { graph.pin.lock() }; button(); tap("Für Eltern"); waitFor("Eltern-PIN")
    }
    @Test fun withoutAPinThereIsNoButton() {
        family(); val f = graph.user; val set = f.javaClass.declaredMethods.first { it.name == "commit" && it.parameterCount == 2 }.apply { isAccessible = true }; act { set.invoke(f, true, { x: Family -> x.copy(pin = null) }) }
        play(20); tap("Spielen"); waitFor("Der Hafen schläft"); ui.onNode(hasScrollAction()).performScrollToNode(hasText("Sternenreise")); ui.onAllNodesWithText("Für Eltern").assertCountEquals(0)
    }

    /** Geben die Eltern auf ihrem Handy noch etwas Zeit, wacht das offene Spiel auf dem Tablet auf. */
    @Test fun moreTimeWakesTheOpenGame() {
        family(); play(20); ui.mainClock.autoAdvance = false; ActivityScenario.launch(KlotzhafenActivity::class.java).use { s -> s.onActivity { assertTrue(it.play.over) }
            ui.runOnUiThread { graph.spielbuch.change { b -> b.kid(kid) { it.copy(ten = Ten(5, room.time.of(kid).day)) } } }; quiet { !room.time.of(kid).over }; s.onActivity { a -> assertFalse(a.play.over); a.play.press(Tile.WAKE); assertEquals(Phase.BUILD, a.play.phase) } }
    }
    @Test fun whatWasPlayedElsewhereCounts() {
        family(); act { graph.spielbuch.change { b -> b.kid(kid) { it.copy(used = mapOf("tv" to Used(1, room.time.of(kid).day, 20 * 60_000L))) } } }; tap("Spielen"); waitFor("Der Hafen schläft")
    }

    /** Nach dem Update: einmal fragen, und Geräte nennen, die noch für sich zählen. */
    @Test fun onceAfterTheUpdate() {
        family(child = false)
        // So, wie die App nach dem Update das erste Mal startet.
        act { @Suppress("UNCHECKED_CAST") (room.time.javaClass.getDeclaredField("_book").apply { isAccessible = true }.get(room.time) as MutableStateFlow<Book>).value = Book(mapOf(kid to Allotment(limit = 20))); room.time.enrol(setOf(kid)) }
        act { nav.open(Screen.Settings) }; waitFor("Wiedergabe"); ui.onAllNodesWithText("Neu gilt die Spielzeit", substring = true).assertCountEquals(0)
        link(); val now = System.currentTimeMillis(); act { peers(Peer("1", "Fernseher (Google TV)", "", 0, now, "4.7"), Peer("2", "PC", "", 0, now, "3.2"), Peer("3", "Tablet (neu)", "", 0, now, "4.8", book = 1), Peer("4", "Fernbedienung (Handy)", "", 0, now, "4.7"), Peer("5", "Handy (altes)", "", 0, now - 60 * 86_400_000L, "4.7")) }
        // Solange ein Gerät noch für sich zählt, kennt niemand alle Zeiten: Die Frage wartet.
        ui.onNodeWithText("Auf „Fernseher (Google TV)“ wird", substring = true).performScrollTo(); shot("zusammen-hinweis"); assertEquals(listOf("Fernseher (Google TV)"), room.desk.lagging.value); ui.onAllNodesWithText("Passt").assertCountEquals(0)
        act { graph.pin.lock() }; line("Kinderradio für Mia"); waitFor("Eltern-PIN"); typePin("2580"); waitFor("Auf „Fernseher (Google TV)“ gilt sie erst"); ui.onNodeWithText("Das Radio kommt aus dem Internet", substring = true).performScrollTo(); sheetShot("radio-hinweis"); androidx.test.espresso.Espresso.pressBack(); ui.waitForIdle()
        // Das alte Handy kommt nie wieder: Es hält die Frage nicht auf.
        act { peers(Peer("1", "Fernseher (Google TV)", "", 0, now, "4.8", book = 1), Peer("2", "PC", "", 0, now, "3.2"), Peer("5", "Handy (altes)", "", 0, now - 60 * 86_400_000L, "4.7")) }
        val text = "Neu gilt die Spielzeit für alle Geräte zusammen: 20 Minuten am Tag für Mia. Stimmt das so?"; waitFor(text); ui.onNodeWithText("Passt").performScrollTo(); shot("zusammen-einstellungen"); for (word in listOf("Passt", "Ändern")) legible(hasText(word), brightGlass)
        act { graph.pin.lock() }; ui.onNodeWithText("Passt").performScrollTo().performClick(); waitFor("Eltern-PIN"); typePin("2580"); until { ui.onAllNodesWithText(text).fetchSemanticsNodes().isEmpty() }; assertEquals(20, book.kid(kid).limit!!.value)
    }

    /** Nur hier aus: Die Karte verschwindet hier, die Grenze bleibt für alle. */
    @Test fun offOnlyOnThisDevice() {
        family(); switchTo(parent); act { nav.open(Screen.Settings) }; waitFor("Wiedergabe"); line("Spielzeit für Mia"); waitFor("Eltern-PIN"); typePin("2580"); waitFor("Jeden Tag"); ui.onAllNodesWithText("Spielen auf diesem Gerät").assertCountEquals(0)
        link(); waitFor("auf allen verbundenen Geräten zusammen"); sheetShot("zeit-verbunden"); ui.onNodeWithText("Spielen auf diesem Gerät").performScrollTo().performClick(); until { !room.time.here(kid) }; androidx.test.espresso.Espresso.pressBack(); waitFor("20 Minuten am Tag. Auf diesem Gerät ausgeschaltet"); assertEquals(null, book.kids[kid]?.limit)
        // Auf den anderen Geräten gilt beides weiter: Wer vom Handy aus nachsieht, will die Grenze und den Rest wissen.
        play(5); waitFor("20 Minuten am Tag, heute noch 15 Minuten. Auf diesem Gerät ausgeschaltet"); ui.onNodeWithText("Auf diesem Gerät ausgeschaltet").performScrollTo(); shot("zeit-nur-hier-aus"); ui.onAllNodesWithText("Aus, weil", substring = true).assertCountEquals(0)
        line("Spielzeit für Mia"); waitFor("danach ist für heute Schluss"); sheetShot("zeit-nur-hier-aus-blatt"); tap("Heute noch 10 Minuten"); waitFor("Heute noch 10 Minuten, sonst 20 Minuten am Tag. Auf diesem Gerät ausgeschaltet")
        act { graph.user.unlink() }; waitFor("Aus, weil „Spielen“ aus ist"); ui.onNodeWithText("Auf diesem Gerät ausgeschaltet").assertExists()
        switchTo(kid); ui.onAllNodesWithText("Spielen").assertCountEquals(0)
    }

    /** Alle Grössen, zum Hinschauen: drei Stände, einer davon zu neu, und alles, was es dazu zu sagen gibt. */
    private fun pages(name: String, screen: String, letters: Float = 1f) {
        family(); val two = other(); town(4); tidy(); from("Fernseher (Google TV)", two, "2 Teile im Hafen"); from("Tablet (Wohnzimmer)", "x$two", "14 Teile im Hafen, 2 Gäste", at = System.currentTimeMillis() - 9 * 24 * 3_600_000L, form = 9); link()
        from("Handy (Mama)", "a", "3 Sterne", "sternenreise"); act { graph.spielbuch.change { b -> b.shelf(kid, "sternenreise") { s -> s.copy(aside = listOf(Head("x", mapOf("q" to 1), graph.spielbuch.put("b"), 5_000_000_000, "Fernseher (Google TV)", 1, "5 Sterne, 1 Sticker"))) } } }
        RuntimeEnvironment.setFontScale(letters); RuntimeEnvironment.setQualifiers("+$screen"); ui.activityRule.scenario.recreate(); ui.waitForIdle(); waitFor("Filme")
        tap("Spielen"); waitFor("Sag es deinen Eltern"); shot("staende-$name-kind"); play(20); ui.onNode(hasScrollAction()).performScrollToNode(hasText("Für Eltern")); shot("staende-$name-kind-abend")
        settings(); ui.onNodeWithText("Drei Spielstände von Mia").performScrollTo(); shot("staende-$name-einstellungen"); tap("Drei Spielstände von Mia"); waitFor("Eltern-PIN"); typePin("2580"); waitFor("Welcher Stand soll weitergehen?"); sheetShot("staende-$name-wahl")
        ui.onNodeWithText("Später entscheiden").performScrollTo(); sheetShot("staende-$name-wahl-ende"); ui.onAllNodesWithText("Mit diesem weiterspielen").assertCountEquals(2); ui.onNodeWithText("Später entscheiden").performClick(); ui.waitForIdle()
        line("Aufgehobene Spielstände"); waitFor("5 Sterne"); sheetShot("staende-$name-aufgehoben"); androidx.test.espresso.Espresso.pressBack(); ui.waitForIdle(); ui.onAllNodesWithText("Spielzeit für Mia").onFirst().performScrollTo().performClick(); waitFor("Jeden Tag"); sheetShot("staende-$name-zeit")
    }
    @Test fun phone() = pages("handy", "w360dp-h800dp-480dpi")
    @Test fun phoneBigLetters() = pages("handy-gross", "w360dp-h640dp-320dpi", 1.5f)
    @Test fun tablet() = pages("tablet", "w960dp-h600dp-land-213dpi")
    @Test fun tabletBigLetters() = pages("tablet-gross", "w960dp-h600dp-land-213dpi", 1.5f)
    @Test fun unfolded() = pages("fold", "w852dp-h883dp-390dpi")
}
