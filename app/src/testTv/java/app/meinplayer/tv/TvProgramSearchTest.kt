package app.meinplayer.tv

import android.view.KeyEvent
import androidx.lifecycle.ViewModelProvider
import app.meinplayer.BuildConfig
import app.meinplayer.Graph
import app.meinplayer.core.ProgramGuide
import app.meinplayer.core.ProgramSearch
import app.meinplayer.playback.Playable
import app.meinplayer.ui.NavViewModel
import app.meinplayer.ui.Screen
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.robolectric.shadows.ShadowDialog
import java.util.concurrent.CountDownLatch

/** Die bisherige Suche am Fernseher findet auch, was läuft und was noch kommt. Die neue hat in [TvFindTest] ihre eigenen Tests. */
class TvProgramSearchTest : TvRobot() {
    override val guides get() = listOf(ProgramGuide.Feed(server.guide, "DE"))
    @get:Rule(order = -1) val old = object : ExternalResource() { override fun before() { Graph.withSearch = false }; override fun after() { Graph.withSearch = BuildConfig.SEARCH } }
    private val nav get() = ViewModelProvider(ui.activity)[NavViewModel::class.java]
    private val live get() = (graph.player.state.value.item as? Playable.Live)?.channel?.key
    private fun loaded() = until("Programm geladen") { graph.repository.programGuide.state.value.let { it.loadedAt > 0 && !it.loading } }
    private fun search(text: String) { until("Fokus") { focus().isNotEmpty() }; left(8); down(4); focusOn("Suche"); ok(); focusOn("A"); type(text) }
    /** So oft nach rechts, bis man die Tasten verlassen hat, und keinen Schritt weiter. */
    private fun across() = until("in den Treffern") { if (focus().substringBefore(" ").let { it.length > 1 && it !in setOf("Leerzeichen", "Löschen", "Alles") }) true else { right(); false } }
    private fun begin(text: String) { server.guideTitles = listOf("Tatort: Das Haus am See", "Tagesschau", "Der Bergdoktor", "Quiz am Abend"); login(); loaded(); search(text) }

    @Test fun searchFindsEverything() {
        login()
        until("Fokus") { focus().isNotEmpty() }
        left(8); down(4); focusOn("Suche"); ok()
        focusOn("A")
        shot("40-suche-leer")
        type("da")
        see("Das Boot")
        shot("41-suche")
        right(6)
        focusOn("Das Erste")
        down(); focusOn("Das ")
        ok()
        focusOn("Abspielen")
        back()
        focusOn("Das ")
    }

    @Test fun runningFirstThenWhatComes() {
        begin("tatort"); see("Im Fernsehen"); see("Tatort: Das Haus am See"); pause(); shot("96-suche-fernsehen")
        across(); until("auf der ersten Sendung") { "Jetzt" in focus() && "Das Erste" in focus() }
        // Von jeder Taste aus führt der Weg nach rechts an den Anfang der Treffer.
        left(); down(4); across(); until("wieder dort") { "Jetzt" in focus() && "Das Erste" in focus() }
        until("etwas, das erst kommt") { if ("Jetzt" !in focus()) true else { right(); false } }
        assertTrue(focus(), Regex("(Heute|Morgen) \\d\\d:\\d\\d").containsMatchIn(focus())); pause(); shot("97-suche-kommt")
        // OK zeigt den Sender mit genau dieser Sendung, Zurück führt wieder auf die Karte.
        val was = focus(); ok()
        until("Programmseite") { nav.stack.lastOrNull() is Screen.Guide }
        val at = (nav.stack.last() as Screen.Guide).at!!; assertTrue(at > System.currentTimeMillis() / 1000)
        // Der Anbieter nennt um diese Zeit etwas anderes: Es gilt, was man gewählt hat.
        until("steht auf der Sendung") { app.meinplayer.ui.clock(at) in focus() && "Tatort: Das Haus am See" in focus() }; pause(); shot("98-suche-programm")
        back(); focusOn(was.take(30)); assertEquals(was.substringBefore(","), focus().substringBefore(","))
        back(); focusOn("Suche")
        // Wer die Suche verlässt, gibt der Box den Speicher zurück.
        fun kept() = graph.repository.programSearch.let { p -> p.javaClass.getDeclaredField("index").apply { isAccessible = true }.get(p) }
        assertTrue(kept() != null); up(4); focusOn("Start"); ok(); until("Verzeichnis freigegeben") { kept() == null }
    }

    @Test fun whatRunsCanBeWatchedAtOnce() {
        begin("tatort"); see("Tatort: Das Haus am See"); across(); until("läuft") { "Jetzt" in focus() }; val was = focus().substringAfterLast(", "); ok()
        until("Player") { graph.player.expanded.value }; assertEquals("daserste", live)
        until("Player zu") { back(); !graph.player.expanded.value }
        until("wieder auf der Karte") { "Jetzt" in focus() && was in focus() }
        hold(); until("Menü") { ShadowDialog.getLatestDialog()?.isShowing == true }; focusOn("Favoriten"); down(); focusOn("Programm"); ok()
        see("Live ansehen"); until("Fokus im Programm") { focus().isNotEmpty() }
    }

    /** Beim Anbieter beginnt zur selben Zeit ein viel längerer Block. Zwei Zeilen mit derselben Uhrzeit liessen die Liste abstürzen. */
    @Test fun aLongerShowAtTheSameTimeGivesWay() {
        server.epgStep = 3 * 3600L; begin("bergdoktor"); see("Im Fernsehen"); across()
        val base = graph.repository.library.value!!.channels.first { it.key == "daserste" }
        val at = runBlocking { val theirs = graph.repository.guide(base).filter { it.serverStart != null }.map { it.start }.toSet(); graph.repository.programGuide.programs(base).first { it.start in theirs && it.start > System.currentTimeMillis() / 1000 } }
        ui.runOnUiThread { nav.open(Screen.Guide(base.key, at.start)) }
        until("steht auf der gewählten Sendung") { app.meinplayer.ui.clock(at.start) in focus() && at.title in focus() }
        down(); until("weiter") { focus().isNotEmpty() && app.meinplayer.ui.clock(at.start) !in focus() }
    }

    /** Während man schaut, geht die Sendung zu Ende: Danach steht keine Karte mehr da, die ins Leere führt, und man steht auf der nächsten statt wieder bei den Buchstaben. */
    @Suppress("UNCHECKED_CAST")
    @Test fun whatEndedMeanwhileIsGone() {
        server.mute = true; begin("tatort"); see("Tatort: Das Haus am See"); across(); until("läuft") { "Jetzt" in focus() }; ok()
        until("Player") { graph.player.expanded.value }
        val shown = nav.found!!.let { it.javaClass.getDeclaredField("tv").apply { isAccessible = true }.get(it) } as MutableList<ProgramSearch.Hit>
        val now = System.currentTimeMillis() / 1000
        assertTrue(shown.any { it.program.start <= now } && shown.any { it.program.start > now })
        ui.runOnUiThread { shown.replaceAll { if (it.program.start <= now) ProgramSearch.Hit(it.channel, it.program.copy(end = now - 1)) else it } }
        // Die Seite schaut alle 30 Sekunden auf die wirkliche Uhr, und die zählt ganze Sekunden: Ohne diese Pause sähe sie womöglich noch dieselbe.
        pause(1_100); ui.mainClock.advanceTimeBy(31_000); ui.waitForIdle()
        until("Player zu") { back(); !graph.player.expanded.value }
        until("auf der nächsten Sendung") { "Tatort" in focus() && "Jetzt" !in focus() }; assertFalse(sees("Jetzt"))
    }

    @Test fun nothingFoundKeepsTheKeys() {
        begin("xyxyxy"); see("Nichts gefunden für „xyxyxy“"); right(8); until("noch auf den Tasten") { focus().isNotEmpty() }; shot("99-suche-nichts")
        repeat(6) { press(KeyEvent.KEYCODE_DEL) }; see("Wonach ist dir heute?"); type("dasboot"); see("Nichts gefunden"); repeat(4) { press(KeyEvent.KEYCODE_DEL) }
        type(" boot"); see("Das Boot"); assertFalse("Nichts im Fernsehen, also keine leere Reihe", sees("Im Fernsehen"))
        across(); focusOn("Das Boot"); ok(); focusOn("Abspielen"); back(); focusOn("Das Boot")
    }

    /** Das Programm kommt erst, während man schon in den Filmen steht: Der Fokus bleibt, wo er ist. */
    @Test fun lateGuideMovesNobody() {
        val gate = CountDownLatch(1); server.guideHeld = gate; server.guideTitles = listOf("Das Boot: Die Doku", "Tagesschau")
        try {
            login(); search("boot"); see("Das Boot"); assertFalse(sees("Im Fernsehen")); across(); focusOn("Das Boot"); val was = focus()
            gate.countDown(); loaded(); pause(2_000)
            assertEquals(was, focus())
            up(); until("Sendungen darüber") { "Die Doku" in focus() }
            down(); focusOn(was)
        } finally { gate.countDown() }
    }

    @Test fun saysThatTheGuideIsStillLoading() {
        val gate = CountDownLatch(1); server.guideHeld = gate; server.guideTitles = listOf("Bergdoktor", "Tagesschau")
        try { login(); search("bergdok"); see("Noch nichts gefunden"); gate.countDown(); see("Im Fernsehen"); until("Fokus") { focus().isNotEmpty() }; across(); until("auf der Sendung") { "Bergdoktor" in focus() } } finally { gate.countDown() }
    }
}
