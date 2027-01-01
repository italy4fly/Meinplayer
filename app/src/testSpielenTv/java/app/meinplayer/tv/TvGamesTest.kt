package app.meinplayer.tv

import android.view.KeyEvent
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import app.meinplayer.Playroom
import app.meinplayer.data.Keys
import app.meinplayer.klotzhafen.Phase
import app.meinplayer.klotzhafen.Tile
import app.meinplayer.heldenkino.Btn
import app.meinplayer.heldenkino.Page
import app.meinplayer.spiel.Takes
import app.meinplayer.spielen.Allotment
import app.meinplayer.spielen.GameRoom
import app.meinplayer.spielen.HeldenkinoActivity
import app.meinplayer.spielen.InselretterActivity
import app.meinplayer.spielen.KlotzhafenActivity
import app.meinplayer.spielen.WuerfelweltActivity
import app.meinplayer.ui.NavViewModel
import app.meinplayer.ui.Play
import app.meinplayer.ui.Screen
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.robolectric.Shadows.shadowOf

/** „Spielen“ am Fernseher, nur mit Tasten. */
class TvGamesTest : TvRobot() {
    @get:Rule(order = -1) val switch = object : ExternalResource() { override fun before() { Playroom.on = true; Takes.folder = java.io.File("gibt-es-nicht") }; override fun after() { Playroom.on = false; Takes.folder = null } }
    private val room get() = graph.playroom as GameRoom
    private val nav get() = ViewModelProvider(ui.activity)[NavViewModel::class.java]
    private lateinit var kid: String
    private lateinit var parent: String

    private fun family(child: Boolean = true) {
        login(); parent = graph.user.active.id
        val film = graph.repository.library.value!!.movies.first { it.id == 52 }.name
        ui.runOnUiThread { kid = graph.user.addProfile("Mia", 3, child = true); graph.user.editProfile(kid) { it.copy(access = it.access.withItem(Keys.movie(52), film, true).copy(confirmed = true)) } }
        runBlocking { graph.pin.set("2580") }
        if (child) switchTo(kid)
    }
    private fun switchTo(id: String) { ui.runOnUiThread { nav.reset(); graph.switchProfile(id) }; until("Profil") { graph.repository.library.value?.profileId == id && focus().isNotEmpty() } }
    private fun toRail(name: String) { until("in der Leiste") { left(); graph.user.active.name in focus() || focus().substringBefore(" ") in setOf("Start", "Live-TV", "Filme", "Serien", "Suche", "Spielen", "Einstellungen") }; repeat(8) { if (name !in focus()) down() }; focusOn(name) }
    private fun toPlay() { toRail("Spielen"); ok(); focusOn("Klotzhafen") }

    @Test fun theChildFindsItInTheRailAndComesBack() {
        family(); toRail("Spielen"); shot("spielen-leiste"); ok(); focusOn("Klotzhafen"); pause(400); shot("spielen")
        repeat(4) { up(); down() }; assertTrue("Der Fokus bleibt auf der Karte", "Klotzhafen" in focus())
        right(); focusOn("Heldenkino"); pause(300); shot("spielen-heldenkino"); right(); focusOn("Inselretter"); pause(300); shot("spielen-inselretter"); right(); focusOn("Würfelwelt"); repeat(3) { right() }; assertTrue("Und auf der letzten auch", "Würfelwelt" in focus()); pause(300); shot("spielen-wuerfelwelt"); left(); focusOn("Inselretter"); left(); focusOn("Heldenkino"); left(); focusOn("Klotzhafen")
        // Was läuft, endet: Der Zugang erlaubt nur eine Wiedergabe.
        server.videoCode = 503; ui.runOnUiThread { graph.player.playMovie(graph.repository.library.value!!.movieById.getValue(52)); graph.player.collapse() }
        until("Spiel offen") { if (shadowOf(ui.activity).peekNextStartedActivity() == null) { if ("Klotzhafen" in focus()) ok(); false } else true }
        assertEquals(KlotzhafenActivity::class.java.name, shadowOf(ui.activity).nextStartedActivity.component!!.className); assertNull(graph.player.state.value.item)
        ui.activityRule.scenario.moveToState(androidx.lifecycle.Lifecycle.State.CREATED); ui.activityRule.scenario.moveToState(androidx.lifecycle.Lifecycle.State.RESUMED)
        focusOn("Klotzhafen"); assertEquals(Play, nav.stack.last())
        // Zurück wie bei jedem Reiter: erst in die Leiste, dann an den Start.
        back(); focusOn("Spielen"); back(); until("am Start") { nav.stack.isEmpty() }
    }

    @Test fun adultsSeeOnlyTheSettings() {
        family(child = false); until("Fokus") { focus().isNotEmpty() }; toRail("Suche"); assertFalse(sees("Spielen"))
        ui.runOnUiThread { graph.pin.lock(); nav.open(Screen.Settings) }; see("Spielzeit für Mia")
        until("Spielzeit") { if ("Spielzeit" in focus()) true else { down(); false } }; pause(300); shot("spielen-einstellungen"); ok(); see("Eltern-PIN"); type("2580"); focusOn("20 Minuten"); shot("spielen-zeit")
        right(); focusOn("30 Minuten"); until("gesetzt") { room.time.of(kid).limit == 30 }; ok(); focusOn("30 Minuten am Tag")
        repeat(30 * 60) { room.time.spend(kid, 1000) }; focusOn("aufgebraucht"); ok(); focusOn("30 Minuten"); up(); focusOn("Heute noch 10 Minuten"); ok(); until("Zugabe") { !room.time.of(kid).over }
        ok(); focusOn("30 Minuten"); right(25); focusOn("Uneingeschränkt"); until("frei") { room.time.of(kid).limit == Allotment.ALL }; pause(300); shot("spielen-zeit-frei"); left(26); focusOn("Aus"); ok(); until("aus") { room.time.of(kid).limit == 0 }
        switchTo(kid); assertFalse(sees("Spielen"))
    }

    /** Die Auswahl bleibt offen, damit man die Stimmen nacheinander anhören kann. */
    @Test fun parentsChooseTheVoice() {
        org.robolectric.shadows.ShadowTextToSpeech.addLanguageAvailability(java.util.Locale.GERMANY)
        for ((name, quality) in listOf("eins" to 400, "zwei" to 300)) org.robolectric.shadows.ShadowTextToSpeech.addVoice(android.speech.tts.Voice(name, java.util.Locale.GERMANY, quality, 200, false, emptySet()))
        family(child = false); ui.runOnUiThread { graph.pin.lock(); nav.open(Screen.Settings) }; see("Spielzeit für Mia")
        until("Stimme") { if ("Stimme in den Spielen" in focus()) true else { down(); false } }; ok(); see("Eltern-PIN"); type("2580"); until("Auswahl") { org.robolectric.shadows.ShadowTextToSpeech.getLastTextToSpeechInstance() != null }
        val tts = org.robolectric.shadows.ShadowTextToSpeech.getLastTextToSpeechInstance(); ui.runOnUiThread { shadowOf(tts).onInitListener.onInit(android.speech.tts.TextToSpeech.SUCCESS) }
        focusOn("Stimme 1"); shot("spielen-stimme"); down(); focusOn("Stimme 2"); ok(); until("spricht") { shadowOf(tts).lastSpokenText != null }; assertEquals("zwei", tts.voice.name)
        focusOn("Stimme 2"); up(); focusOn("Stimme 1"); ok(); until("andere") { tts.voice.name == "eins" }; back(); focusOn("Stimme in den Spielen")
    }

    /** Mit Aufnahmen steht die Erzählerin zuoberst und ist gewählt, auch ohne eine Stimme des Geräts. */
    @Test fun theNarratorComesFirst() {
        val folder = java.nio.file.Files.createTempDirectory("stimme").toFile(); java.io.File(folder, "index.txt").writeText("s000000000000 500"); Takes.folder = folder
        family(child = false); ui.runOnUiThread { graph.pin.lock(); nav.open(Screen.Settings) }; see("Spielzeit für Mia")
        until("Stimme") { if ("Stimme in den Spielen" in focus()) true else { down(); false } }; ok(); see("Eltern-PIN"); type("2580"); pause(300)
        focusOn("Erzählerin"); val tts = org.robolectric.shadows.ShadowTextToSpeech.getLastTextToSpeechInstance(); ui.runOnUiThread { shadowOf(tts).onInitListener.onInit(android.speech.tts.TextToSpeech.ERROR) }; pause(300)
        focusOn("Erzählerin"); assertFalse(sees("keine deutsche Stimme")); shot("spielen-stimme-erzaehlerin"); ok(); pause(200); focusOn("Erzählerin"); back(); focusOn("Stimme in den Spielen"); folder.deleteRecursively()
    }

    @Test fun sleepingTownOnTheTelevision() {
        family(); repeat(20 * 60) { room.time.spend(kid, 1000) }; toPlay(); see("Der Hafen schläft"); pause(300); shot("spielen-schlaeft")
        // Die Tasten der Fernbedienung kommen im Spiel an, und hinaus geht es nur über die Nacht.
        ActivityScenario.launch(KlotzhafenActivity::class.java).use { s -> s.onActivity { a ->
            assertEquals(listOf(Tile.CLOSE), a.play.tiles); a.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_CENTER)); assertFalse(a.play.closed)
            repeat(120) { a.play.step() }; a.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_CENTER)); assertTrue(a.play.closed)
        } }
    }

    /** Was man nur mit dem Finger bedienen kann, ist in dieser App gar nicht enthalten. */
    @Test fun theLearningGameIsNotHere() {
        family(); assertEquals(listOf("klotzhafen", "heldenkino", "inselretter", "wuerfelwelt"), room.games.map { it.id })
        assertTrue(try { Class.forName("app.meinplayer.sternenreise.JourneyActivity"); false } catch (_: ClassNotFoundException) { true })
    }

    /** Vom leeren Kino bis zum ersten Helden, nur mit den Tasten der Fernbedienung. */
    @Test fun aHeroByRemoteOnly() {
        family(); ActivityScenario.launch(HeldenkinoActivity::class.java).use { s -> s.onActivity { a ->
            fun press(code: Int) { a.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, code)); a.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, code)) }
            assertTrue(a.play.keys); press(KeyEvent.KEYCODE_DPAD_CENTER); assertEquals(Page.WORKSHOP, a.play.page); assertEquals(Btn.OPTION, a.play.focus.key)
            press(KeyEvent.KEYCODE_DPAD_RIGHT); press(KeyEvent.KEYCODE_DPAD_CENTER); assertEquals(1, a.play.world.heroes.size); assertEquals(1, a.play.world.heroes[0].shape.ordinal)
            var n = 0; while (a.play.focus.key != Btn.DONE && n++ < 12) press(if (a.play.focus.key == Btn.COLOR || n > 4) KeyEvent.KEYCODE_DPAD_LEFT else KeyEvent.KEYCODE_DPAD_DOWN)
            assertEquals(Btn.DONE, a.play.focus.key); press(KeyEvent.KEYCODE_DPAD_CENTER); assertEquals(Page.CARD, a.play.page)
            // Zurück führt Schritt für Schritt hinauf und erst nach der ruhigen Frage in die Nacht.
            repeat(2) { a.onBackPressedDispatcher.onBackPressed() }; assertEquals(Page.FOYER, a.play.page); a.onBackPressedDispatcher.onBackPressed(); assertTrue(a.play.menu); assertFalse(a.isFinishing)
        } }
    }

    /** Vom ersten OK bis zum ersten geretteten Tier, nur mit den Tasten der Fernbedienung. */
    @Test fun aRescueByRemoteOnly() {
        family(); ActivityScenario.launch(InselretterActivity::class.java).use { s -> s.onActivity { a ->
            fun press(code: Int) { a.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, code)); a.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, code)); repeat(20) { a.play.step() } }
            val ok = KeyEvent.KEYCODE_DPAD_CENTER; assertTrue(a.play.keys); press(ok); var n = 0; while (a.play.focus.key != app.meinplayer.inselretter.Btn.CHECK && n++ < 6) press(if (n < 4) KeyEvent.KEYCODE_DPAD_DOWN else KeyEvent.KEYCODE_DPAD_RIGHT)
            press(ok); assertEquals(app.meinplayer.inselretter.Mode.PLAN, a.play.mode); press(ok); press(ok); press(KeyEvent.KEYCODE_DPAD_DOWN); press(KeyEvent.KEYCODE_DPAD_DOWN); assertEquals(app.meinplayer.inselretter.Btn.GO, a.play.focus.key); press(ok)
            n = 0; while (a.play.mode == app.meinplayer.inselretter.Mode.DRIVE && n++ < 3000) a.play.step(); assertEquals(listOf(0), a.play.world.done)
            repeat(2) { a.onBackPressedDispatcher.onBackPressed(); repeat(20) { a.play.step() } }; assertEquals(app.meinplayer.inselretter.Page.HOME, a.play.page); a.onBackPressedDispatcher.onBackPressed(); assertTrue(a.play.menu); assertFalse(a.isFinishing)
        } }
    }

    /** Die Treppe für den kleinen Wolli, der Funkelstein und der Weg ins Regal, nur mit den Tasten der Fernbedienung. */
    @Test fun cubesByRemoteOnly() {
        family(); ActivityScenario.launch(WuerfelweltActivity::class.java).use { s -> s.onActivity { a ->
            fun press(code: Int, wait: Int = 20) { a.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, code)); a.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, code)); repeat(wait) { a.play.step() } }
            val ok = KeyEvent.KEYCODE_DPAD_CENTER; repeat(20) { a.play.step() }; assertTrue(a.play.keys); press(ok); assertEquals(app.meinplayer.wuerfelwelt.Page.WORLD, a.play.page); repeat(3) { press(ok) }; assertEquals("Der Wolli ist unten", app.meinplayer.wuerfelwelt.Lead.SPARK, a.play.s.lead)
            repeat(300) { a.play.step() }; press(ok); assertTrue(a.play.knows(app.meinplayer.wuerfelwelt.Block.SPARK))
            a.onBackPressedDispatcher.onBackPressed(); assertEquals(app.meinplayer.wuerfelwelt.Btn.SHOVEL, a.play.focus.key); press(KeyEvent.KEYCODE_DPAD_RIGHT); press(KeyEvent.KEYCODE_DPAD_RIGHT); press(ok, 30); val w = a.play.world; press(ok); assertTrue("Und weiter geht das Bauen", w != a.play.world)
            repeat(2) { a.onBackPressedDispatcher.onBackPressed() }; assertTrue(a.play.menu); assertFalse(a.isFinishing)
        } }
    }

    @Test fun theGameKnowsItIsOnTelevision() {
        family(); ActivityScenario.launch(KlotzhafenActivity::class.java).use { s -> s.onActivity { a ->
            assertTrue(a.play.keys); a.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_CENTER)); assertEquals(Phase.BUILD, a.play.phase)
            a.onBackPressedDispatcher.onBackPressed(); assertEquals("Zuerst die ruhige Seite", Phase.MENU, a.play.phase); assertFalse(a.isFinishing)
        } }
    }
}
