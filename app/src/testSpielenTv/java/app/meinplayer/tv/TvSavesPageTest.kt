package app.meinplayer.tv

import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import app.meinplayer.Playroom
import app.meinplayer.data.Family
import app.meinplayer.data.Peer
import app.meinplayer.data.built
import app.meinplayer.data.chosen
import app.meinplayer.data.kid
import app.meinplayer.data.shelf
import app.meinplayer.klotzhafen.Phase
import app.meinplayer.klotzhafen.Tile
import app.meinplayer.spiel.Takes
import app.meinplayer.spielen.Allotment
import app.meinplayer.spielen.Book
import app.meinplayer.spielen.GameRoom
import app.meinplayer.spielen.KlotzhafenActivity
import app.meinplayer.ui.NavViewModel
import app.meinplayer.ui.Screen
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.robolectric.RuntimeEnvironment
import java.io.File

/** Spielstände und Spielzeit auf mehreren Geräten am Fernseher, nur mit Tasten. */
class TvSavesPageTest : TvRobot() {
    @get:Rule(order = -1) val switch = object : ExternalResource() { override fun before() { Playroom.on = true; Takes.folder = File("gibt-es-nicht") }; override fun after() { Playroom.on = false; Takes.folder = null } }
    private val room get() = graph.playroom as GameRoom
    private val nav get() = ViewModelProvider(ui.activity)[NavViewModel::class.java]
    private val book get() = graph.spielbuch.book.value
    private lateinit var kid: String
    private lateinit var parent: String

    private fun family() {
        login(); parent = graph.user.active.id; val film = graph.repository.library.value!!.movies.first { it.id == 52 }.name
        ui.runOnUiThread { kid = graph.user.addProfile("Mia", 3, child = true); graph.user.editProfile(kid) { it.copy(access = it.access.withItem(app.meinplayer.data.Keys.movie(52), film, true).copy(confirmed = true)) } }; runBlocking { graph.pin.set("2580") }
    }
    private fun switchTo(id: String) { ui.runOnUiThread { nav.reset(); graph.switchProfile(id) }; until("Profil") { graph.repository.library.value?.profileId == id && focus().isNotEmpty() } }
    private fun toPlay() { until("in der Leiste") { left(); graph.user.active.name in focus() || focus().substringBefore(" ") in setOf("Start", "Live-TV", "Filme", "Serien", "Suche", "Spielen", "Einstellungen") }; repeat(8) { if ("Spielen" !in focus()) down() }; focusOn("Spielen"); ok(); focusOn("Klotzhafen") }
    private fun settings() { ui.runOnUiThread { graph.pin.lock(); nav.open(Screen.Settings) }; see("Spielzeit für Mia") }
    private fun goTo(text: String) = until("Zeile $text") { if (text in focus()) true else { down(); false } }
    /** Kein Stück davon liegt ausserhalb des Ausschnitts. */
    private fun whole(text: String) = ui.onNode(androidx.compose.ui.test.hasText(text, substring = true)).fetchSemanticsNode().let { n -> n.boundsInRoot.height >= n.size.height - 1 }
    private fun link() = ui.runOnUiThread { graph.user.lead(java.util.Base64.getEncoder().encodeToString(ByteArray(32).also(java.security.SecureRandom()::nextBytes))) }
    private fun hafen(id: String = kid) = File(ui.activity.filesDir, "spielen/klotzhafen-$id.txt")
    private fun town(vararg at: Int) = ActivityScenario.launch(KlotzhafenActivity::class.java).use { s -> s.onActivity { a -> if (a.play.phase != Phase.BUILD) a.play.press(Tile.START); at.forEach { a.play.touch(it, 0) } } }
    private fun from(device: String, text: String, line: String, game: String = "klotzhafen", hours: Int = 26, form: Int = 1) {
        val sha = graph.spielbuch.put(text); val at = System.currentTimeMillis() - hours * 3_600_000L; ui.runOnUiThread { graph.spielbuch.change { b -> b.shelf(kid, game) { it.built(null, device, at, sha, device, form, line) } } }
    }
    /** Hier steht ein Teil, auf dem Tablet stehen zwei. @return der Stand vom Tablet */
    private fun two(): String {
        family(); lateinit var other: String; ui.runOnUiThread { other = graph.user.addProfile("Ben", 4, child = true); graph.switchProfile(other) }; town(4, 8); val s = hafen(other).readText()
        switchTo(kid); town(4); until("abgelegt") { book.shelf(kid, "klotzhafen").heads.size == 1 }; from("Tablet (Wohnzimmer)", s, "2 Teile im Hafen"); return s
    }

    @Test fun parentsChooseWithTheRemote() {
        val theirs = two(); val mine = hafen().readText(); toPlay(); see("Vom Klotzhafen gibt es noch einen zweiten Stand"); pause(300); shot("staende-kind"); switchTo(parent); settings(); goTo("Zwei Spielstände von Mia"); pause(300); shot("staende-einstellungen")
        ok(); see("Eltern-PIN"); assertFalse(sees("Welcher Stand soll")); type("2580"); focusOn("1 Teil im Hafen"); pause(300); shot("staende-wahl"); down(2); focusOn("Später entscheiden"); val before = book; ok(); focusOn("Zwei Spielstände von Mia"); assertEquals("Alles bleibt", before, book)
        ok(); focusOn("1 Teil im Hafen"); down(); focusOn("2 Teile im Hafen"); ok(); see("Mit dem Stand vom Tablet (Wohnzimmer)"); pause(300); shot("staende-rueckfrage"); back(); focusOn("Teil"); assertEquals(before, book)
        until("Tablet") { if ("2 Teile" in focus()) true else { down(); false } }; ok(); see("Mit dem Stand vom"); focusOn("Abbrechen"); right(); focusOn("Weiterspielen"); ok(); see("Erledigt."); assertFalse("Dieser Fernseher ist für sich allein", sees("anderen Geräten")); pause(300); shot("staende-erledigt"); until("getauscht") { hafen().readText() == theirs }; ok()
        // Zurückholen, und dann endgültig löschen.
        until("wieder unten") { focus().isNotEmpty() && !sees("Erledigt.") }; goTo("Aufgehobene Spielstände"); ok(); focusOn("1 Teil im Hafen"); pause(300); shot("staende-aufgehoben"); ok(); focusOn("Zurückholen"); ok(); see("Erledigt."); until("zurück") { hafen().readText() == mine }; ok()
        goTo("Aufgehobene Spielstände"); ok(); focusOn("2 Teile im Hafen"); ok(); focusOn("Zurückholen"); down(); focusOn("Löschen"); ok(); see("Diesen Stand endgültig löschen? Das lässt sich nicht rückgängig machen."); pause(300); shot("staende-loeschen")
        focusOn("Abbrechen"); right(); focusOn("Löschen"); ok(); until("gelöscht") { book.shelf(kid, "klotzhafen").aside.isEmpty() }; assertEquals(mine, hafen().readText()); see("Gerade liegt hier nichts."); focusOn("Fertig"); ok(); until("zu") { !sees("Gerade liegt") }
    }

    /** Die Rückfrage steht noch da: Erst baut das Kind am selben Stand weiter, beim nächsten Mal hat inzwischen jemand anders gewählt. */
    @Test fun somethingHappensWhileParentsChoose() {
        val theirs = two(); switchTo(parent); settings(); goTo("Zwei Spielstände von Mia"); ok(); see("Eltern-PIN"); type("2580"); focusOn("1 Teil im Hafen"); down(); focusOn("2 Teile im Hafen"); ok(); see("Mit dem Stand vom Tablet (Wohnzimmer)")
        fun shelf(edit: (app.meinplayer.data.Shelf) -> app.meinplayer.data.Shelf) { ui.runOnUiThread { graph.spielbuch.change { b -> b.shelf(kid, "klotzhafen", edit) } }; pause(300) }
        val sha = graph.spielbuch.put("x$theirs"); shelf { s -> s.built(s.heads.first { it.by == "Tablet (Wohnzimmer)" }, "Tablet (Wohnzimmer)", System.currentTimeMillis(), sha, "Tablet (Wohnzimmer)", 1, "3 Teile im Hafen") }
        focusOn("Abbrechen"); right(); focusOn("Weiterspielen"); ok(); see("Erledigt."); assertEquals("3 Teile im Hafen", book.shelf(kid, "klotzhafen").heads.single().line); ok(); until("zu") { focus().isNotEmpty() && !sees("Erledigt.") }

        from("Handy (Mama)", "y$theirs", "4 Teile im Hafen", hours = 1); goTo("Zwei Spielstände von Mia"); ok(); until("offen") { "Teile" in focus() }; until("Handy") { if ("4 Teile" in focus()) true else { down(); false } }; ok(); see("Mit dem Stand vom Handy (Mama)")
        val five = graph.spielbuch.put("z$theirs"); shelf { s -> s.chosen(s.heads.first { it.by != "Handy (Mama)" }.id, "Fold", System.currentTimeMillis()).built(null, "Fold", System.currentTimeMillis(), five, "Fold", 1, "5 Teile im Hafen") }
        focusOn("Abbrechen"); right(); focusOn("Weiterspielen"); ok(); see("Inzwischen hat sich etwas geändert"); until("Auswahl") { "Teile" in focus() }; pause(300); shot("staende-noch-einmal"); assertFalse(sees("Erledigt.")); assertEquals(2, book.shelf(kid, "klotzhafen").heads.size); back(); goTo("Zwei Spielstände von Mia")
    }

    /** Drei Stände, einer davon zu neu, und auch über ein Spiel, das es am Fernseher nicht gibt. */
    private fun three(name: String, letters: Float = 1f) {
        val s = two(); from("Handy (Mama)", "x$s", "14 Teile im Hafen, 2 Gäste", hours = 300, form = 9); from("Tablet (Wohnzimmer)", "a", "3 Sterne", "sternenreise"); from("Handy (Mama)", "b", "5 Sterne, 1 Sticker", "sternenreise", 3); link()
        if (letters != 1f) { RuntimeEnvironment.setFontScale(letters); ui.activityRule.scenario.recreate(); until("wieder da") { focus().isNotEmpty() } }
        repeat(20 * 60) { room.time.spend(kid, 1000) }; toPlay(); see("Der Hafen schläft"); pause(300); shot("staende-$name-kind"); down(); focusOn("Für Eltern"); pause(300); shot("staende-$name-kind-eltern")
        switchTo(parent); settings(); goTo("Drei Spielstände von Mia"); pause(300); shot("staende-$name-einstellungen"); ok(); see("Eltern-PIN"); type("2580"); focusOn("1 Teil im Hafen"); pause(300); shot("staende-$name-wahl"); down(5); focusOn("Später entscheiden"); pause(300); shot("staende-$name-wahl-ende"); assertTrue(sees("braucht dieses Gerät das Update")); back()
        goTo("Zwei Spielstände von Mia"); ok(); focusOn("5 Sterne"); assertTrue(sees("in der Sternenreise")); down(); focusOn("3 Sterne"); back(); goTo("Spielzeit für Mia"); ok(); focusOn("20 Minuten"); pause(300); shot("staende-$name-zeit"); goTo("Spielen auf diesem Gerät"); pause(300); shot("staende-$name-zeit-hier"); ok(); until("hier aus") { !room.time.here(kid) }; back(); see("20 Minuten am Tag, für heute aufgebraucht. Auf diesem Gerät ausgeschaltet"); assertFalse(sees("Aus, weil")); goTo("Kinderradio für Mia"); pause(300); shot("staende-$name-zeit-aus"); goTo("Stimme in den Spielen"); assertTrue("Die Regeln darüber sind ganz zu sehen", whole("Gilt für alle Spiele zusammen")); pause(300); shot("staende-$name-regeln")
        ui.runOnUiThread { room.time.limit(kid, 60); graph.pin.lock() }; until("zurück zur Zeit") { if ("Spielzeit für Mia" in focus()) true else { up(); false } }; ok(); see("Eltern-PIN"); type("2580"); see("danach ist für heute Schluss"); pause(300); shot("staende-$name-zeit-zugabe")
    }
    @Test fun threeSaves() = three("drei")
    @Test fun threeSavesInBigLetters() = three("gross", 1.3f)

    /** „Für Eltern“: PIN, zehn Minuten, und das Kind ist gleich wieder dort, wo es war. */
    @Test fun tenMoreMinutesFromTheChildsPage() {
        family(); switchTo(kid); repeat(20 * 60) { room.time.spend(kid, 1000) }; toPlay(); ui.runOnUiThread { graph.pin.lock() }; down(); focusOn("Für Eltern"); right(2); up(); focusOn("Klotzhafen"); down(); focusOn("Für Eltern"); ok(); see("Eltern-PIN"); assertFalse(sees("Heute noch 10 Minuten")); back(); focusOn("Für Eltern")
        ok(); see("Eltern-PIN"); type("2580"); focusOn("Heute noch 10 Minuten"); pause(300); shot("zugabe"); ok(); until("Zugabe") { !room.time.of(kid).over }; assertEquals(kid, graph.user.active.id); until("Fokus nicht verloren") { "Klotzhafen" in focus() || "Kinderradio" in focus() || "Spielen" in focus() }; assertFalse(sees("Für Eltern"))
    }
    @Test fun withoutAPinThereIsNoButton() {
        family(); val f = graph.user; val set = f.javaClass.declaredMethods.first { it.name == "commit" && it.parameterCount == 2 }.apply { isAccessible = true }; ui.runOnUiThread { set.invoke(f, true, { x: Family -> x.copy(pin = null) }) }
        switchTo(kid); repeat(20 * 60) { room.time.spend(kid, 1000) }; toPlay(); see("Der Hafen schläft"); assertFalse(sees("Für Eltern")); down(2); assertTrue(focus().isNotEmpty())
    }

    @Test fun onceAfterTheUpdate() {
        family(); @Suppress("UNCHECKED_CAST") ui.runOnUiThread {
            (room.time.javaClass.getDeclaredField("_book").apply { isAccessible = true }.get(room.time) as MutableStateFlow<Book>).value = Book(mapOf(kid to Allotment(limit = 45))); room.time.enrol(setOf(kid))
            (graph.sync.javaClass.getDeclaredField("_peers").apply { isAccessible = true }.get(graph.sync) as MutableStateFlow<List<Peer>>).value = listOf(Peer("1", "Tablet (Wohnzimmer)", "", 0, System.currentTimeMillis(), "4.7"), Peer("2", "PC", "", 0, System.currentTimeMillis(), "3.2"))
        }
        settings(); assertFalse(sees("Gilt neu für alle")); link(); see("Auf „Tablet (Wohnzimmer)“ wird"); assertFalse(sees("„PC“")); pause(300); assertFalse("Die Frage wartet auf das letzte Gerät", sees("Gilt neu für alle"))
        goTo("Kinderradio für Mia"); ok(); see("Eltern-PIN"); type("2580"); see("Auf „Tablet (Wohnzimmer)“ gilt sie erst"); pause(300); shot("radio-hinweis"); back(); ui.runOnUiThread { graph.pin.lock() }
        @Suppress("UNCHECKED_CAST") ui.runOnUiThread { (graph.sync.javaClass.getDeclaredField("_peers").apply { isAccessible = true }.get(graph.sync) as MutableStateFlow<List<Peer>>).value = listOf(Peer("1", "Tablet (Wohnzimmer)", "", 0, System.currentTimeMillis(), "4.8", book = 1)) }
        see("Gilt neu für alle Geräte zusammen."); up(12); goTo("Gilt neu"); pause(300); shot("zusammen-einstellungen")
        ok(); see("Eltern-PIN"); type("2580"); focusOn("Passt"); see("Neu gilt die Spielzeit für alle Geräte zusammen: 45 Minuten am Tag für Mia."); pause(300); shot("zusammen"); down(); focusOn("Ändern"); ok(); focusOn("45 Minuten"); back(); goTo("Gilt neu"); ok(); focusOn("Passt"); ok(); until("gesehen") { !sees("Gilt neu") }; assertEquals(45, book.kid(kid).limit!!.value); until("Fokus") { focus().isNotEmpty() }
    }
}
