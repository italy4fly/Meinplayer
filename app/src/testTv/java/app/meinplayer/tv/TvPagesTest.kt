package app.meinplayer.tv

import android.os.Looper
import android.view.KeyEvent
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.SemanticsMatcher
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelProvider
import app.meinplayer.core.ProgramGuide
import app.meinplayer.data.Peer
import app.meinplayer.playback.Playable
import app.meinplayer.playback.Status
import app.meinplayer.ui.NavViewModel
import app.meinplayer.ui.Screen
import app.meinplayer.ui.Tab
import app.meinplayer.ui.seen
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowDialog
import java.time.Duration

/** Freigaben gehen nicht still verloren, und jede Seite sagt, was OK tut und was nicht geht. */
class TvPagesTest : TvRobot() {
    private val nav get() = ViewModelProvider(ui.activity)[NavViewModel::class.java]
    private val item get() = graph.player.state.value.item
    private fun access(id: String) = graph.user.family.value.profiles.first { it.id == id }.access
    private fun dialog() = ShadowDialog.getLatestDialog()?.isShowing == true
    private fun gone() = until("Fenster zu") { !dialog() }
    /** Wird [text] vorgelesen, sobald er erscheint? */
    private fun announced(text: String) = until("„$text“ wird vorgelesen") {
        ui.onAllNodes(SemanticsMatcher("vorgelesen") { n -> n.config.getOrNull(SemanticsProperties.LiveRegion) != null && text in texts(n) }, useUnmergedTree = true).fetchSemanticsNodes(false).isNotEmpty()
    }

    /** Freigaben für ein neues Kind sind offen, und Eltern haben schon etwas umgestellt. */
    private fun choosing(): String {
        login(); runBlocking { graph.pin.set("2580") }; var kid = ""
        until("Fokus") { focus().isNotEmpty() }
        ui.runOnUiThread { kid = graph.user.addProfile("Mia", 3, child = true); nav.open(Screen.Access(kid)) }
        focusOn("Freigeben"); up(); focusOn("Suchen"); right(); until("in der Liste") { "Sender nur von" in focus() }
        ok(); until("umgestellt") { sees("Sender nur von") }
        assertFalse(access(kid).confirmed); return kid
    }
    private fun rail(entry: String) { left(3); up(8); until("Leiste: $entry") { if (entry in focus()) true else { down(); false } } }

    // ---- Freigaben ----

    /** Ein träges Gerät sammelt Tasten: Alles, was noch vor dem nächsten Bild kommt, zählt auch beim Freigeben. */
    @Test fun severalPressesInOneMomentAllCount() {
        val kid = choosing(); val channel = graph.repository.catalog.value!!.channels.first(app.meinplayer.core.KidsPolicy::suggests); see(channel.name)
        fun press(text: String) = ui.onAllNodes(SemanticsMatcher("antippbar") { n -> n.config.getOrNull(SemanticsActions.OnClick) != null && text in texts(n) }).fetchSemanticsNodes().first().config[SemanticsActions.OnClick].action!!
        val presses = listOf(press("Sender nur von"), press(channel.name), press("Freigeben")); ui.runOnUiThread { presses.forEach { it() } }
        assertTrue(access(kid).confirmed); assertTrue("zurückgestellt", access(kid).daytimeOnly); assertFalse(app.meinplayer.core.KidsPolicy(access(kid).copy(daytimeOnly = false), graph.repository.catalog.value!!).allows(channel))
    }

    @Test fun backAsksBeforeTheSelectionIsLost() {
        val kid = choosing(); back()
        see("Noch nicht freigegeben"); see("Ohne Freigabe sieht Mia nichts"); focusOn("Weiter auswählen"); pause(300); shot("70-noch-nicht-freigegeben")
        // Ein zweites Zurück im ersten Schreck verwirft nichts.
        back(); gone(); assertEquals(Screen.Access(kid), nav.stack.last()); until("wieder auf der Zeile") { "Sender nur von" in focus() }
        back(); focusOn("Weiter auswählen"); right(); focusOn("Freigeben"); ok()
        until("freigegeben") { access(kid).confirmed }; assertFalse("Die Umstellung gilt mit", access(kid).daytimeOnly)
        until("Seite verlassen") { nav.stack.isEmpty() }; gone(); assertNull(nav.guard)
        // Danach gilt jeder Schalter sofort, und niemand wird mehr gefragt.
        ui.runOnUiThread { nav.open(Screen.Access(kid)) }; see("Mia sieht nur, was hier eingeschaltet ist."); until("Fokus") { focus().isNotEmpty() }; back(); until("ohne Frage zurück") { nav.stack.isEmpty() }; assertFalse(dialog())
    }

    @Test fun everyWayThroughTheRailAsks() {
        val kid = choosing()
        for (entry in listOf("Filme", "Einstellungen", "Ich")) {
            rail(entry); ok(); see("Noch nicht freigegeben"); focusOn("Weiter auswählen"); ok(); gone()
            assertEquals(entry, listOf<Screen>(Screen.Access(kid)), nav.stack.toList()); assertFalse(sees("Wer schaut?")); assertFalse(access(kid).confirmed)
        }
        ok(); focusOn("Weiter auswählen"); right(2); focusOn("Verwerfen"); ok()
        until("Seite verlassen") { nav.stack.isEmpty() }; gone(); assertFalse(access(kid).confirmed); assertNull(nav.guard)
        rail("Filme"); ok(); until("Filme") { nav.tab == Tab.MOVIES }; assertFalse(dialog())
    }

    /** Die Frage stand noch da, als die Eltern weggingen: Ein Kind gibt sich danach nicht selbst alles frei. */
    @Test fun afterABreakTheQuestionNeedsThePinToo() {
        val kid = choosing(); back(); see("Noch nicht freigegeben")
        ui.runOnUiThread { graph.pin.lock() }
        ui.activityRule.scenario.moveToState(Lifecycle.State.CREATED); ui.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        see("Eltern-PIN"); until("Frage weg") { !sees("Noch nicht freigegeben") }
        repeat(140) { shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(60)); ui.mainClock.advanceTimeBy(60) }
        type("1111"); announced("nicht die richtige PIN"); type("2580"); focusOn("Weiter auswählen"); assertFalse(access(kid).confirmed)
    }

    @Test fun deletingAChildNamesWhatGoesWithIt() {
        login(); runBlocking { graph.pin.set("2580") }; var kid = ""; var adult = ""
        until("Fokus") { focus().isNotEmpty() }
        ui.runOnUiThread { kid = graph.user.addProfile("Mia", 3, child = true); adult = graph.user.addProfile("Anna", 2, child = false); nav.open(Screen.EditProfile(kid)) }
        fun ask() { until("Löschen") { if ("Profil löschen" in focus()) true else { down(); false } }; ok(); focusOn("Abbrechen") }
        ask(); see("Verlauf, Merkliste, Freigaben, Spielstände und Spielzeit dieses Profils sind dann weg."); back(); gone()
        ui.runOnUiThread { graph.user.lead(java.util.Base64.getEncoder().encodeToString(ByteArray(32) { 7 })) }
        ask(); see("Spielstände und Spielzeit dieses Profils sind dann weg, auf allen verbundenen Geräten."); pause(300); shot("71-kind-loeschen"); back(); gone()
        ui.runOnUiThread { nav.back(); nav.open(Screen.EditProfile(adult)) }
        ask(); see("Verlauf, Merkliste und Freigaben dieses Profils sind dann weg, auch auf deinen anderen Geräten."); back(); gone()
    }

    // ---- Programm ----

    private fun guide(key: String) = ui.runOnUiThread { nav.open(Screen.Guide(key)) }

    @Test fun theGuideSaysWhatOkDoes() {
        login(); until("Fokus") { focus().isNotEmpty() }
        // Ohne Archiv: Was läuft, geht live, was kommt, erst zu seiner Zeit.
        guide("sat1"); until("auf der laufenden Sendung") { "Tatort" in focus() }; see("OK: live ansehen"); pause(300); shot("72-programm-laeuft")
        down(); until("nächste") { "Tagesthemen" in focus() }; val at = focus().substringBefore(" ")
        see("Kommt erst noch. Ansehen geht ab $at Uhr."); announced("Kommt erst noch"); ok(); pause(300); shot("73-programm-kommt")
        assertNull(item); assertTrue(nav.stack.last() is Screen.Guide)
        up(); see("OK: live ansehen"); ok(); until("läuft live") { (item as? Playable.Live)?.channel?.key == "sat1" }
        until("Player zu") { back(); !graph.player.expanded.value }; ui.runOnUiThread { graph.player.stop(); nav.back() }
        // Mit Archiv: von Anfang an, und auch das Vergangene.
        guide("daserste"); until("auf der laufenden Sendung") { "Tatort" in focus() }; see("OK: von Anfang an ansehen"); pause(300); shot("74-programm-archiv")
        up(); until("vorbei") { "Tagesschau" in focus() }; see("OK: ansehen"); ok(); until("Rückblick") { item is Playable.CatchUp }
    }

    // ---- Sendernummer ----

    @Test fun anUnknownNumberSaysSo() {
        server.mute = true; login()
        ui.runOnUiThread { graph.repository.library.value!!.let { graph.player.playLive(it.channels[0], it.channels) } }
        until("Player") { graph.player.expanded.value }; until("Fokus im Player") { focus().isNotEmpty() }
        press(KeyEvent.KEYCODE_8, KeyEvent.KEYCODE_1, KeyEvent.KEYCODE_2); see("Kein Sender")
        see("Sender 812 gibt es nicht"); announced("Sender 812 gibt es nicht"); shot("76-nummer-unbekannt"); assertFalse(sees("Kein Sender"))
        assertEquals("Das Erste", item?.title); val since = ui.mainClock.currentTime
        until("Hinweis weg") { !sees("gibt es nicht") }; assertTrue("${ui.mainClock.currentTime - since}", ui.mainClock.currentTime - since in 1_000..3_000)
        // Wer gleich weitertippt, sieht nur noch die neue Nummer.
        press(KeyEvent.KEYCODE_9, KeyEvent.KEYCODE_9); see("Sender 99 gibt es nicht"); press(KeyEvent.KEYCODE_2); assertFalse(sees("gibt es nicht"))
        until("ZDF") { item?.title == "ZDF" }; assertFalse(sees("gibt es nicht"))
    }

    @Test fun aDeadChannelIsReadOut() {
        login(); ui.runOnUiThread { graph.repository.library.value!!.let { graph.player.playLive(it.channels[0], it.channels) } }
        until("Fehler") { graph.player.state.value.status == Status.ERROR }; announced(graph.player.state.value.error!!)
    }

    // ---- Anmelden und Geräte ----

    @Test fun thePasswordStaysHidden() {
        see("Willkommen"); focusOn("Fernbedienung tippen"); ok(); focusOn("Server"); down(2); focusOn("Passwort"); ok()
        type("hallo7"); see("hallo7"); down(5); focusOn("Fertig"); ok(); gone()
        focusOn("Passwort"); see("••••••••"); assertFalse(sees("hallo7")); pause(300); shot("77-passwort")
        // Zum Verbessern steht es wieder lesbar da.
        ok(); see("hallo7"); back(); gone(); assertFalse(sees("hallo7"))
    }

    /** Was ein verbundenes Gerät noch braucht, steht hier mit denselben Worten wie am Handy. */
    @Suppress("UNCHECKED_CAST")
    @Test fun theDeviceListSaysWhatAnOldDeviceNeeds() {
        login(); until("Fokus") { focus().isNotEmpty() }
        val old = Peer("alt", "Tablet", "127.0.0.1", 0, System.currentTimeMillis() - 5 * 60_000 - 1_000, version = "4.7")
        ui.runOnUiThread {
            graph.user.lead(java.util.Base64.getEncoder().encodeToString(ByteArray(32) { 7 }))
            (graph.sync.javaClass.getDeclaredField("_peers").apply { isAccessible = true }.get(graph.sync) as MutableStateFlow<List<Peer>>).value = listOf(old) + (1..5).map { old.copy(id = "g$it", name = "Gerät $it") }
            nav.open(Screen.Devices)
        }
        see("Tablet"); see(old.seen(System.currentTimeMillis())); focusOn("Jetzt abgleichen"); see("Sonst von selbst, sobald MeinPlayer auf zwei Geräten gleichzeitig offen ist, im selben WLAN"); pause(300); shot("78-geraete"); assertTrue("Ein Pfeil sagt, dass unten noch etwas kommt", arrow("78-geraete", 1003..1012)); down(9); focusOn("Gerät 5"); pause(300); shot("78-geraet-alt"); assertTrue("und hier oben", arrow("78-geraet-alt", 183..192)); assertFalse("Unten kommt nichts mehr", arrow("78-geraet-alt", 1003..1012))
        @Suppress("UNCHECKED_CAST") ui.runOnUiThread { (graph.sync.javaClass.getDeclaredField("_peers").apply { isAccessible = true }.get(graph.sync) as MutableStateFlow<List<Peer>>).value = listOf(old.copy(stays = 1)) }
        see("Sonst von selbst, sobald MeinPlayer auf zwei Geräten gleichzeitig offen ist, im selben WLAN. Die Fernbedienung gibt auch weiter, wenn ihr Bildschirm dunkel ist.")
    }

    /** Am Rand der Liste steht der Pfeil, und er steht frei: keine halbe Schrift daneben. */
    private fun arrow(name: String, rows: IntRange): Boolean {
        val image = android.graphics.BitmapFactory.decodeFile("build/outputs/roborazzi/tv-$name.png")
        return rows.all { y -> (260..1250).filter { x -> androidx.core.graphics.ColorUtils.calculateLuminance(image.getPixel(x, y)) > 0.3 }.let { it.isNotEmpty() && it.first() > 785 && it.last() < 838 } }
    }

    /** Steht [text] ganz da, auch nicht unter dem Auslauf am unteren Rand? */
    private fun whole(text: String) = ui.onAllNodesWithText(text, substring = true, useUnmergedTree = true).fetchSemanticsNodes().first().let { it.boundsInRoot.height >= it.size.height - 1 && it.boundsInRoot.bottom < 1_000f }

    /** Unter dem letzten Eintrag steht noch ein Hinweis, den man nicht anwählen kann. Ein Druck weiter nach unten rollt ihn ins Bild, und der Fokus bleibt, wo er ist. */
    @Test fun theNoteBelowTheLastEntryCanBeRead() {
        login(); runBlocking { graph.pin.set("2580") }; until("Fokus") { focus().isNotEmpty() }
        ui.runOnUiThread { listOf("Mia", "Papa", "Mama", "Opa", "Oma").forEachIndexed { i, n -> graph.user.addProfile(n, i, child = i == 0) }; nav.open(Screen.Family) }
        until("letzter Eintrag") { if ("Eltern-PIN ändern" in focus()) true else { down(); false } }; pause(300)
        down(); pause(500); shot("79-familie-hinweis"); focusOn("Eltern-PIN ändern"); assertTrue(whole("Diese Profile gelten nur")); assertFalse("Unten kommt nichts mehr", arrow("79-familie-hinweis", 1003..1012))
        // Und wieder zurück nach oben, ohne Umweg.
        up(); focusOn("PIN vor Erwachsenen-Profilen")
    }

    @Test @org.robolectric.annotation.Config(fontScale = 1.3f) fun theNotesAboutTheCodeCanBeReadInLargeType() {
        login(); until("Fokus") { focus().isNotEmpty() }; ui.runOnUiThread { nav.open(Screen.Devices) }
        focusOn("Code auf dem Fernseher"); down(); focusOn("Code eingeben"); down(); pause(500); shot("79-geraete-gross"); focusOn("Code eingeben"); assertTrue(whole("Anbieterzugänge werden nur"))
        up(); focusOn("Code auf dem Fernseher"); up(); pause(500); focusOn("Code auf dem Fernseher"); assertTrue(whole("Favoriten, "))
    }

    /** Ist schon alles zu sehen, verspricht kein Pfeil noch mehr. */
    @Test fun noArrowWhenEverythingIsVisible() {
        login(); until("Fokus") { focus().isNotEmpty() }; ui.runOnUiThread { nav.open(Screen.EditProfile(null)) }
        see("Weiter"); pause(500); shot("79-neues-profil"); assertTrue(whole("Weiter")); assertFalse(arrow("79-neues-profil", 1003..1012))
    }

    @Test fun aWrongCodeIsReadOut() {
        see("Willkommen"); focusOn("Fernbedienung tippen"); down(); focusOn("Von einem anderen Gerät"); ok()
        see("Sechs Ziffern"); type("123"); until("Verbinden") { if ("Verbinden" in focus()) true else { down(); false } }; ok(); announced("Der Code hat sechs Ziffern.")
    }
}

/** Der Anbieter nennt keine Sendezeiten, nur das eigene Programm: Vergangenes lässt sich dann nicht abspielen, auch wenn der Sender sonst speichert. */
class TvGuideWithoutTimesTest : TvRobot() {
    override val guides get() = listOf(ProgramGuide.Feed(server.guide, "DE"))

    @Test fun whatIsOverAndNotStoredSaysSo() {
        server.epgEmpty = true; login(); until("Fokus") { focus().isNotEmpty() }
        until("Programm geladen") { graph.repository.programGuide.state.value.let { it.loadedAt > 0 && !it.loading } }
        ui.runOnUiThread { ViewModelProvider(ui.activity)[NavViewModel::class.java].open(Screen.Guide("daserste")) }
        see("OK: live ansehen"); until("auf der laufenden Sendung") { "Der Bergdoktor" in focus() }
        up(); see("Schon vorbei und nicht zum Nachschauen gespeichert."); ok(); pause(300); shot("75-programm-vorbei")
        assertNull(graph.player.state.value.item)
    }
}
