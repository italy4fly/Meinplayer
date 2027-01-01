package app.meinplayer.tv

import android.view.KeyEvent
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.text.TextLayoutResult
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import app.meinplayer.Playroom
import app.meinplayer.spiel.Baker
import app.meinplayer.spiel.GameActivity
import app.meinplayer.spiel.Takes
import app.meinplayer.spiel.atRadio
import app.meinplayer.spielen.Allotment
import app.meinplayer.spielen.GameRoom
import app.meinplayer.spielen.HeldenkinoActivity
import app.meinplayer.spielen.InselretterActivity
import app.meinplayer.spielen.KidsRadio
import app.meinplayer.spielen.KlotzhafenActivity
import app.meinplayer.spielen.Receiver
import app.meinplayer.spielen.STATIONS
import app.meinplayer.spielen.Sign
import app.meinplayer.spielen.Station
import app.meinplayer.spielen.WuerfelweltActivity
import app.meinplayer.ui.NavViewModel
import app.meinplayer.ui.Screen
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf

/** Was die Fernbedienung sonst noch kann: fremde Tasten, gehaltene Tasten, grosse Schrift und eine Seite, auf der etwas fehlt. */
class TvGameKeysTest : TvRobot() {
    private var now: Station? = null
    private val before = KidsRadio.receiver
    @get:Rule(order = -1) val switch = object : ExternalResource() {
        override fun before() { Playroom.on = true; Baker.direct = true; Takes.folder = java.io.File("gibt-es-nicht"); KidsRadio.receiver = { _, _, s -> object : Receiver { override fun play(station: Station) { now = station; s(Sign.SOUND) }; override fun stop() { now = null }; override fun volume(to: Float) = Unit } } }
        override fun after() { Playroom.on = false; Baker.direct = false; Takes.folder = null; KidsRadio.receiver = before; RuntimeEnvironment.setFontScale(1f) }
    }
    private val room get() = graph.playroom as GameRoom
    private val nav get() = ViewModelProvider(ui.activity)[NavViewModel::class.java]
    private lateinit var kid: String

    private fun family(child: Boolean = true) {
        login(); ui.runOnUiThread { kid = graph.user.addProfile("Mia", 3, child = true); graph.user.editProfile(kid) { it.copy(access = it.access.copy(confirmed = true)) } }; runBlocking { graph.pin.set("2580") }
        if (child) { ui.runOnUiThread { nav.reset(); graph.switchProfile(kid) }; until("Profil") { graph.repository.library.value?.profileId == kid && focus().isNotEmpty() } }
    }
    private fun toPlay() { until("in der Leiste") { left(); "Mia" in focus() || focus().substringBefore(" ") in setOf("Start", "Suche", "Spielen", "Einstellungen") }; repeat(8) { if ("Spielen" !in focus()) down() }; ok(); until("Fokus auf der Seite") { "Klotzhafen" in focus() || "Radio an" in focus() }; if ("Radio" in focus()) down(); focusOn("Klotzhafen") }
    private fun settings(entry: String) { ui.runOnUiThread { nav.open(Screen.Settings) }; see("Spielzeit für Mia"); to(entry); ok(); pause(300); if (sees("Eltern-PIN")) type("2580") }
    private fun to(entry: String) = until("Eintrag $entry") { if (entry in focus()) true else { down(); false } }
    private fun allowed(change: () -> Unit) { ui.runOnUiThread(change); ui.waitForIdle() }

    /** Kein Wort ist abgeschnitten, und die Karte mit dem Rahmen ist ganz zu sehen. */
    private fun whole(where: String) {
        fun every(n: androidx.compose.ui.semantics.SemanticsNode): List<androidx.compose.ui.semantics.SemanticsNode> = listOf(n) + n.children.flatMap(::every)
        for (n in ui.onAllNodes(isRoot(), useUnmergedTree = true).fetchSemanticsNodes().flatMap(::every)) { val lay = mutableListOf<TextLayoutResult>(); if (SemanticsActions.GetTextLayoutResult in n.config) n.config[SemanticsActions.GetTextLayoutResult].action?.invoke(lay)
            for (l in lay) if (l.layoutInput.text.length > 1) assertFalse("$where: „${l.layoutInput.text}“ ist abgeschnitten", l.multiParagraph.height > l.size.height + 1 || (0 until l.lineCount).any { l.isLineEllipsized(it) || l.getLineRight(it) > l.size.width + 1 }) }
    }
    @Test fun bigLetters() {
        family(); for (letters in listOf(1.3f, 1.5f)) {
            RuntimeEnvironment.setFontScale(letters); ui.activityRule.scenario.recreate(); ui.waitForIdle(); ui.runOnUiThread { nav.reset() }; until("Fokus") { focus().isNotEmpty() }; toPlay(); pause(300)
            for (name in listOf("Klotzhafen", "Heldenkino", "Inselretter", "Würfelwelt")) { focusOn(name); pause(200); shot("spielen-gross-$letters-$name"); whole("$name $letters"); right() }; up(); pause(200); shot("spielen-gross-$letters-radio"); whole("Radio $letters")
        }
        room.time.let { allowed { repeat(20 * 60) { _ -> it.spend(kid, 1000) } } }; see("Der Hafen schläft"); pause(300); shot("spielen-gross-nacht"); whole("Nacht")
    }

    /** Fehlt das Radio oder gibt es nur einen Sender, sitzt der Rahmen trotzdem immer irgendwo. */
    @Test fun withoutRadioAndWithOneStation() {
        family(); allowed { room.radio.rules.change(kid) { it.copy(on = false) } }; toPlay(); assertFalse(sees("Kinderradio")); repeat(3) { up() }; assertTrue(focus().isNotEmpty()); down(3); focusOn("Klotzhafen"); pause(200); shot("spielen-ohne-radio")
        allowed { room.radio.rules.change(kid) { it.copy(on = true, off = setOf(STATIONS[1].id, STATIONS[2].id)) } }; see("Kinderradio"); up(); focusOn("Radio an"); right(3); assertTrue("„${focus()}“", focus().isNotEmpty()); assertFalse(sees(STATIONS[1].name)); pause(200); shot("spielen-ein-sender")
        ok(); until("spielt") { now == STATIONS[0] }; ok(); until("aus") { now == null }; down(); focusOn("Klotzhafen")
    }

    private fun <A : GameActivity<*, *, *>> ActivityScenario<A>.key(code: Int) = onActivity { a -> a.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, code)); a.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, code)) }
    private val foreign = (KeyEvent.KEYCODE_0..KeyEvent.KEYCODE_9).toList() + listOf(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, KeyEvent.KEYCODE_MEDIA_PLAY, KeyEvent.KEYCODE_MEDIA_PAUSE, KeyEvent.KEYCODE_MEDIA_STOP, KeyEvent.KEYCODE_MEDIA_NEXT, KeyEvent.KEYCODE_MEDIA_FAST_FORWARD, KeyEvent.KEYCODE_CHANNEL_UP, KeyEvent.KEYCODE_CHANNEL_DOWN, KeyEvent.KEYCODE_INFO, KeyEvent.KEYCODE_MENU, KeyEvent.KEYCODE_GUIDE, KeyEvent.KEYCODE_PROG_RED, KeyEvent.KEYCODE_TV_INPUT, KeyEvent.KEYCODE_CAPTIONS)
    /** Zahlen, Programmtasten und die Tasten für Filme tun im Spiel nichts, weder am Anfang noch mitten darin noch auf dem Radio. Danach wirkt OK wie immer. */
    private fun <A : GameActivity<*, *, *>> strange(page: Class<A>, look: (A) -> Any?) = ActivityScenario.launch(page).use { s ->
        fun same(where: String) { var a: Any? = null; s.onActivity { a = look(it) }; for (k in foreign) { s.key(k); s.onActivity { assertEquals("${page.simpleName} $where: ${KeyEvent.keyCodeToString(k)}", a, look(it)); assertFalse(it.isFinishing); assertFalse(it.play.closed) } } }
        fun frames() = repeat(30) { ui.mainClock.advanceTimeByFrame() }
        frames(); same("am Anfang"); var first: Any? = null; s.onActivity { first = look(it) }; s.key(KeyEvent.KEYCODE_DPAD_CENTER); frames(); s.onActivity { assertFalse("${page.simpleName}: OK", first == look(it)) }; same("mitten darin"); assertNull(now)
        s.onActivity { it.onBackPressedDispatcher.onBackPressed() }; frames(); same("nach Zurück"); assertEquals("Kein Spiel rührt das Radio an", null, now)
    }
    @Test fun foreignKeysDoNothing() {
        family(); ui.mainClock.autoAdvance = false
        strange(KlotzhafenActivity::class.java) { listOf(it.play.phase, it.play.zone, it.play.tileAt, it.play.topAt, it.play.town, atRadio) }; strange(HeldenkinoActivity::class.java) { listOf(it.play.page, it.play.focus, it.play.world, it.play.menu, atRadio) }
        strange(InselretterActivity::class.java) { listOf(it.play.page, it.play.focus, it.play.world, it.play.menu, atRadio) }; strange(WuerfelweltActivity::class.java) { listOf(it.play.page, it.play.focus, it.play.world, it.play.menu, atRadio) }
    }

    /** Wer die Pfeiltaste hält und dabei schon Zurück drückt, bekommt, was zuletzt dastand. */
    @Test fun theHeldKeyIsNotLost() {
        family(child = false); ui.runOnUiThread { graph.pin.lock() }; settings("Spielzeit für Mia"); focusOn("20 Minuten")
        send(KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.ACTION_DOWN); repeat(6) { send(KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.ACTION_DOWN, it + 1) }; ui.waitForIdle(); focusOn("90 Minuten"); assertEquals("Gespeichert wird erst am Schluss", 20, room.time.of(kid).limit)
        back(); until("gespeichert") { room.time.of(kid).limit == 90 }; send(KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.ACTION_UP); focusOn("Spielzeit für Mia"); focusOn("90 Minuten am Tag")
        ok(); focusOn("90 Minuten"); send(KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.ACTION_DOWN); repeat(60) { send(KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.ACTION_DOWN, it + 1) }; send(KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.ACTION_UP); until("Am Ende ist Schluss") { room.time.of(kid).limit == Allotment.ALL }
        send(KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.ACTION_DOWN); repeat(80) { send(KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.ACTION_DOWN, it + 1) }; send(KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.ACTION_UP); until("und unten auch") { room.time.of(kid).limit == 0 }; back(); focusOn("Spielzeit für Mia")
    }

    /** Viele Fernseher haben keine eigene Seite für Stimmen. Dann fehlt der Eintrag, und mit einer, die sich nicht öffnen lässt, geschieht nichts. */
    @Test fun aTelevisionWithoutAPageForVoices() {
        family(child = false); ui.runOnUiThread { graph.pin.lock() }; settings("Stimme in den Spielen"); until("Sprachausgabe") { org.robolectric.shadows.ShadowTextToSpeech.getLastTextToSpeechInstance() != null }
        ui.runOnUiThread { shadowOf(org.robolectric.shadows.ShadowTextToSpeech.getLastTextToSpeechInstance()).onInitListener.onInit(android.speech.tts.TextToSpeech.SUCCESS) }; focusOn("Schliessen"); assertFalse(sees("Weitere Stimmen laden")); pause(200); shot("spielen-stimme-keine"); ok(); focusOn("Stimme in den Spielen"); assertNull(shadowOf(ui.activity).nextStartedActivity)
        val pm = shadowOf(ui.activity.packageManager); val page = android.content.ComponentName("stimmen", "Laden"); pm.addActivityIfNotPresent(page); pm.addIntentFilterForActivity(page, android.content.IntentFilter(android.speech.tts.TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA).apply { addCategory(android.content.Intent.CATEGORY_DEFAULT) })
        ok(); pause(200); ui.runOnUiThread { shadowOf(org.robolectric.shadows.ShadowTextToSpeech.getLastTextToSpeechInstance()).onInitListener.onInit(android.speech.tts.TextToSpeech.SUCCESS) }; focusOn("Weitere Stimmen laden")
        shadowOf(RuntimeEnvironment.getApplication()).checkActivities(true); pm.removeActivity(page); ok(); pause(200); assertFalse(ui.activity.isFinishing); back(); focusOn("Stimme in den Spielen")
    }
}
