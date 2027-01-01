package app.meinplayer.v4

import android.os.Looper
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelProvider
import app.meinplayer.AppRobot
import app.meinplayer.core.KidsPolicy
import app.meinplayer.data.LoadState
import app.meinplayer.data.Peer
import app.meinplayer.data.Profile
import app.meinplayer.data.Settings
import app.meinplayer.data.Timed
import app.meinplayer.playback.Guest
import app.meinplayer.playback.PlayState
import app.meinplayer.playback.Playable
import app.meinplayer.playback.Status
import app.meinplayer.ui.ago
import app.meinplayer.ui.ASK_TITLE
import app.meinplayer.ui.NavViewModel
import app.meinplayer.ui.Screen
import app.meinplayer.ui.WhoAsks
import app.meinplayer.ui.behind
import app.meinplayer.ui.lost
import app.meinplayer.ui.seen
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Duration

/** Seiten rund um die Familie seit 4.8. */
@Config(sdk = [35], qualifiers = OUTSIDE)
class FamilyPagesTest : AppRobot() {
    private val nav get() = ViewModelProvider(ui.activity)[NavViewModel::class.java]
    private val asks get() = ViewModelProvider(ui.activity)[WhoAsks::class.java]
    private val library get() = graph.repository.library.value!!
    private val papa get() = graph.user.family.value.profiles.first { !it.child }.id
    private lateinit var kid: String

    private fun act(block: () -> Unit) { ui.runOnUiThread(block); ui.waitForIdle() }
    private fun count(text: String) = ui.onAllNodesWithText(text, substring = true).fetchSemanticsNodes(false).size
    private fun family() { login(); runBlocking { graph.pin.set("2580") }; act { kid = graph.user.addProfile("Mia", 3, child = true); graph.user.addProfile("Alex", 2, child = false) }; act { graph.pin.lock() } }
    private fun turn(to: String, font: Float = 1f) {
        act { RuntimeEnvironment.setFontScale(font); RuntimeEnvironment.setQualifiers(to); ui.activity.onConfigurationChanged(ui.activity.resources.configuration); ui.activity.window.decorView.dispatchConfigurationChanged(ui.activity.resources.configuration) }
    }
    @Suppress("UNCHECKED_CAST")
    private fun <T> put(on: Any, field: String, value: T) = act { (on.javaClass.getDeclaredField(field).apply { isAccessible = true }.get(on) as MutableStateFlow<T>).value = value }
    private fun set(s: PlayState) = put(graph.player, "_state", s)
    private fun live() = library.channels.first().let { Playable.Live(it, it.variants.first(), library.channels) }
    private fun film() = Playable.Film(library.movies.first { it.name == "Das Boot" })

    /** Aus dem Blick und wieder zurück. */
    private fun away(minutes: Long) {
        ui.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMinutes(minutes))
        ui.activityRule.scenario.moveToState(Lifecycle.State.RESUMED); ui.waitForIdle()
    }

    // ---- Beim Öffnen fragen, wer schaut ----

    @Test fun nobodyIsAskedUnlessWished() { family(); away(60); assertFalse(asks.open); assertEquals(0, count("Wer schaut?")); act { WhoAsks().let { it.opened(graph); assertFalse(it.open) } } }

    @Test fun theSwitchNeedsSomeoneToChooseFrom() {
        login(); act { nav.open(Screen.Settings) }; assertEquals(0, count(ASK_TITLE))
        act { graph.user.addProfile("Mia", 3, child = true) }; ui.onNodeWithText(ASK_TITLE).performScrollTo().performClick(); ui.waitForIdle()
        assertTrue(graph.user.family.value.askWho); assertFalse("Erst beim nächsten Öffnen", asks.open); shot("G-schalter")
        ui.onNodeWithText("Filmgenres").performScrollTo(); assertEquals(1, count("Wikidata (CC0)")); shot("G-lizenz")
    }

    @Test fun theSwitchSaysWhatChildrenMay() {
        family(); act { nav.open(Screen.Settings) }; ui.onNodeWithText(ASK_TITLE).performScrollTo(); waitFor("Kinderprofile öffnen sich ohne, auch das eines Geschwisters"); shot("G-schalter-pin")
        turn(OUTSIDE, 2f); ui.onNodeWithText("Kinderprofile öffnen sich ohne", substring = true).performScrollTo(); shot("G-schalter-pin-gross"); turn(INSIDE); ui.onNodeWithText("Kinderprofile öffnen sich ohne", substring = true).performScrollTo(); shot("G-schalter-pin-innen")
    }

    /** Was die Eltern herausgenommen, aber noch nicht freigegeben haben, steht nach der Frage nicht still wieder drin. */
    @Test fun anUnreleasedSelectionSurvivesTheQuestion() {
        family(); val all = graph.repository.catalog.value!!; val channel = all.channels.first(KidsPolicy::suggests)
        fun on() = ui.onNode(hasText(channel.name) and SemanticsMatcher.keyIsDefined(SemanticsProperties.ToggleableState)).fetchSemanticsNode().config[SemanticsProperties.ToggleableState] == ToggleableState.On
        act { graph.user.askWho(true); nav.open(Screen.Access(kid)) }; waitFor("Ein Vorschlag ist schon angekreuzt"); waitFor(channel.name); assertTrue(on()); tap(channel.name); until { !on() }
        away(11); waitFor("Wer schaut?"); ui.onAllNodesWithText(graph.user.active.name).onLast().performClick(); ui.waitForIdle(); typePin("2580"); until { !asks.open }
        waitFor("Ein Vorschlag ist schon angekreuzt"); waitFor(channel.name); ui.waitForIdle(); assertFalse("Immer noch aus", on())
        // Auch der Weg über eine andere Seite und zurück verliert nichts.
        act { nav.open(Screen.Settings) }; act { nav.leave(graph) }; waitFor(channel.name); assertFalse(on())
        // Verworfen ist verworfen: Neu geöffnet beginnt es wieder mit dem Vorschlag.
        act { nav.guard!!() }; waitFor("Noch nicht freigegeben"); tap("Verwerfen"); ui.waitForIdle(); assertTrue(nav.stack.isEmpty())
        act { nav.open(Screen.Access(kid)) }; waitFor(channel.name); assertTrue(on()); tap(channel.name); ui.waitForIdle(); tap("Freigeben"); ui.waitForIdle()
        val access = graph.user.family.value.profiles.first { it.id == kid }.access; assertTrue(access.confirmed); assertFalse(KidsPolicy(access, all).allows(channel))
    }

    /** Zwei Finger oder ein träges Gerät: Alles, was noch vor dem nächsten Bild kommt, zählt auch beim Freigeben. */
    @Test fun twoSwitchesAndTheReleaseInOneMomentAllCount() {
        family(); val channel = graph.repository.catalog.value!!.channels.first(KidsPolicy::suggests); act { nav.open(Screen.Access(kid)) }; waitFor(channel.name); val time = "Sender nur von 6 bis 20 Uhr"
        fun press(text: String) = ui.onNode(hasText(text) and SemanticsMatcher.keyIsDefined(SemanticsActions.OnClick)).fetchSemanticsNode().config[SemanticsActions.OnClick].action!!
        val presses = listOf(press(channel.name), press(time), press("Freigeben")); act { presses.forEach { it() } }
        val access = graph.user.family.value.profiles.first { it.id == kid }.access; assertTrue(access.confirmed); assertFalse(access.daytimeOnly); assertFalse(access.copy(daytimeOnly = false).let { KidsPolicy(it, graph.repository.catalog.value!!).allows(channel) })
    }

    @Test fun afterAWhileItAsksAndAdultsNeedThePin() {
        family(); act { graph.user.askWho(true) }
        away(5); assertFalse("Kurz weg zählt nicht", asks.open)
        away(11); waitFor("Wer schaut?"); assertEquals("Vom Profil davor ist nichts zu sehen", 0, count("Live-TV")); shot("G-wer")
        turn(OUTSIDE, 2f); shot("G-wer-gross"); turn(INSIDE); shot("G-wer-innen"); turn(ACROSS); shot("G-wer-quer"); turn(OUTSIDE)
        tap("Alex"); waitFor("Eltern-PIN"); sheetShot("G-wer-pin"); assertTrue(asks.open); assertEquals(papa, graph.user.active.id)
        typePin("2580"); until { !asks.open }; assertEquals("Alex", graph.user.active.name); waitFor("Live-TV")
        act { graph.pin.lock() }; away(11); waitFor("Wer schaut?"); tap("Mia"); until { !asks.open }; assertEquals("Ein Kind braucht keine", kid, graph.user.active.id)
        away(60); assertFalse("Das Kind war es schon", asks.open)
        // Neu gestartet: Vielleicht ist jetzt das Geschwister dran.
        act { WhoAsks().let { it.opened(graph); assertTrue(it.open) } }
    }

    @Test fun whoStaysFindsThePageAgain() {
        family(); act { graph.user.askWho(true); nav.open(Screen.Settings) }; away(11); waitFor("Wer schaut?")
        ui.onAllNodesWithText(graph.user.active.name).onLast().performClick(); ui.waitForIdle(); typePin("2580"); until { !asks.open }; assertEquals(listOf<Screen>(Screen.Settings), nav.stack.toList())
    }

    @Test fun whatRunsIsNeverInterrupted() {
        family(); act { graph.user.askWho(true) }
        val fresh = { WhoAsks().also { a -> act { a.opened(graph) } }.open }
        assertTrue(fresh())
        set(PlayState(film(), Status.PLAYING)); assertFalse(fresh())
        set(PlayState(film(), Status.PAUSED, device = "Wohnzimmer TV")); assertFalse(fresh())
        set(PlayState(film(), Status.PAUSED)); assertTrue("Angehalten läuft nichts", fresh())
        set(PlayState()); act { graph.player.lend(Guest(film(), streaming = false) { }) }; assertFalse("Im Auto", fresh())
    }

    /** Ein Sender beginnt nach der Rückkehr von selbst wieder, aber erst, wenn feststeht, für wen. */
    @Test fun aChannelWaitsForTheAnswer() {
        family(); act { graph.user.askWho(true); graph.player.playLive(library.channels.first(), library.channels) }
        until { server.streams.isNotEmpty() }; set(PlayState(live(), Status.PLAYING))
        away(11); waitFor("Wer schaut?"); val before = server.streams.size
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(5)); ui.waitForIdle(); assertEquals(before, server.streams.size)
        ui.onAllNodesWithText(graph.user.active.name).onLast().performClick(); ui.waitForIdle(); typePin("2580"); until { !asks.open }
        until { server.streams.size > before }; assertEquals(live().key, graph.player.state.value.item?.key)
    }

    /** Die Verbindung zum Fernseher kommt erst zurück, während die Frage schon dasteht. */
    @Test fun changingWhileTheTvRunsIsConfirmed() {
        family(); act { graph.user.askWho(true) }; away(11); waitFor("Wer schaut?")
        set(PlayState(film(), Status.PLAYING, device = "Wohnzimmer TV"))
        tap("Mia"); waitFor("Beim Wechsel stoppt die Wiedergabe auf Wohnzimmer TV"); tap("Abbrechen"); ui.waitForIdle(); assertTrue(asks.open); assertEquals(papa, graph.user.active.id)
        tap("Mia"); waitFor("Zu Mia wechseln?"); tap("Wechseln"); until { !asks.open }; assertEquals(kid, graph.user.active.id)
    }

    // ---- Im Auto ----

    @Test fun theStartPageKnowsAboutTheCar() {
        family(); assertEquals(0, count("Im Auto")); act { graph.player.lend(Guest(film(), streaming = true) { }) }
        waitFor("Im Auto läuft gerade etwas"); scrollTo("Im Auto läuft gerade etwas"); shot("G-auto"); assertTrue(line().contains("Das Boot"))
        turn(OUTSIDE, 1.5f); scrollTo("Im Auto läuft gerade etwas"); shot("G-auto-gross"); turn(INSIDE); shot("G-auto-innen"); turn(OUTSIDE)
        // Ein Wechsel beendet es im Auto; hier zählt nur, was ein Kind davon läse.
        act { graph.user.editProfile(kid) { it.copy(access = it.access.withItem("live:zdf", "ZDF", true).withItem("live:rtl", "RTL", true).copy(confirmed = true)) }; graph.user.activate(kid) }
        until { graph.repository.library.value?.profileId == kid }; waitFor("Im Auto läuft gerade etwas"); scrollTo("Im Auto läuft gerade etwas"); shot("G-auto-kind"); assertEquals("Im Auto läuft gerade etwas", line())
    }
    private fun line() = ui.onNode(hasText("Im Auto läuft gerade etwas")).fetchSemanticsNode().config[SemanticsProperties.Text].joinToString(" ") { it.text }

    // ---- Texte ----

    @Test fun deletingAChildNamesItsGames() {
        val mia = Profile("k", "Mia", child = true)
        assertEquals("Verlauf, Merkliste, Freigaben, Spielstände und Spielzeit dieses Profils sind dann weg, auf allen verbundenen Geräten.", lost(mia, true))
        assertEquals("Verlauf, Merkliste, Freigaben, Spielstände und Spielzeit dieses Profils sind dann weg.", lost(mia, false))
        assertEquals("Verlauf, Merkliste und Freigaben dieses Profils sind dann weg, auch auf deinen anderen Geräten.", lost(mia.copy(child = false), true))
        family(); act { nav.open(Screen.EditProfile(kid)) }; ui.onNodeWithText("Profil löschen").performScrollTo().performClick(); waitFor("Spielstände und Spielzeit"); sheetShot("G-loeschen")
    }

    @Test fun olderDevicesNeedTheUpdate() {
        fun peer(version: String, book: Int = 0) = Peer("x", "Fernseher (Google TV)", "h", 1, 0, version, book = book)
        listOf("4.0", "4.2.1", "4.7").forEach { assertTrue(it, peer(it).behind) }
        // Der PC endet mit 3.2, ein unbekannter Text ist keine Fassung.
        listOf("", "3.2", "3.2 Final", "4.8", "4.10", "5.0", "?").forEach { assertFalse(it, peer(it).behind) }
        assertFalse(peer("4.7", 1).behind)
        assertTrue(peer("4.7").seen(0).endsWith("braucht das Update auf 4.8, damit Spielstände, Spielzeit und Kinderradio mitgehen")); assertTrue(peer("").seen(0).endsWith("Update auf 3.2")); assertFalse("Update" in peer("3.2 Final").seen(0))
        login(); act { graph.user.lead("AAAA"); nav.open(Screen.Devices) }
        put(graph.sync, "_peers", listOf(peer("4.7"), peer("4.8", 1).copy(id = "y", name = "Fernbedienung (Pixel)"))); waitFor("braucht das Update auf 4.8"); waitFor("Sonst von selbst, sobald MeinPlayer auf zwei Geräten gleichzeitig offen ist, im selben WLAN"); shot("G-geraete"); assertEquals(1, count("Update auf 4.8"))
        val dark = "Die Fernbedienung gibt auch weiter, wenn ihr Bildschirm dunkel ist."; assertEquals(0, count(dark)); put(graph.sync, "_peers", listOf(peer("4.9", 1).copy(stays = 1))); waitFor(dark)
        act { graph.user.unlink() }; waitFor("Freigaben, Spielstände und Spielzeit sind dann auf allen Geräten gleich"); shot("G-abgleich")
    }

    /** Ab einem Tag zählt der Kalender, wie bei den Spielständen. */
    @Test fun yesterdayIsYesterday() {
        val zone = java.time.ZoneId.of("Europe/Zurich"); fun at(month: Int, day: Int, hour: Int) = java.time.ZonedDateTime.of(2027, month, day, hour, 0, 0, 0, zone).toInstant().toEpochMilli()
        val now = at(1, 6, 22); fun said(hours: Int) = ago(now - hours * 3_600_000L, now, zone)
        assertEquals(listOf("gerade eben", "vor 23 Std.", "gestern", "gestern", "vor 2 Tagen", "vor 2 Tagen", "vor 3 Tagen"), listOf(0, 23, 24, 46, 47, 49, 71).map(::said))
        // Der Tag, an dem die Sommerzeit endet, hat 25 Stunden.
        assertEquals("vor 24 Std.", ago(at(10, 31, 0), at(10, 31, 23), zone)); assertEquals("gestern", ago(at(3, 27, 12), at(3, 28, 23), zone))
    }

    // ---- Vorlesen ----

    private fun spoken(text: String) = ui.onAllNodes(hasText(text, substring = true)).onLast().fetchSemanticsNode().config.also { assertTrue(text, it.getOrNull(SemanticsProperties.LiveRegion) != null) }

    @Test fun aWrongPinIsReadOut() {
        family(); act { graph.switchProfile(kid) }; waitFor("noch nichts freigegeben"); tap("Für Eltern"); waitFor("Vier Ziffern")
        typePin("1111"); waitFor("Das war nicht die richtige PIN."); spoken("Das war nicht die richtige PIN.")
        act { graph.user.setPinFails(4) }; typePin("1111"); waitFor("Bitte warte noch")
        // Die Anzeige zählt jede Sekunde, vorgelesen wird nur jede zehnte.
        val said = HashSet<String>()
        repeat(12) { shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1)); ui.mainClock.advanceTimeBy(1_000); ui.waitForIdle(); spoken("Bitte warte noch").let { c -> said += c[SemanticsProperties.Text].single().text } }
        assertTrue("$said", said.size in 1..3 && said.all { Regex("Bitte warte noch etwa \\d0 Sekunden\\.").matches(it) })
    }

    @Test fun aFailedLoginIsReadOut() {
        waitFor("Willkommen"); ui.onAllNodes(hasSetTextAction()).onFirst().performTextInput("Benutzername: anna\nPasswort: falsch\nServer: ${server.address}")
        ui.onNodeWithText("Anmelden").performScrollTo().performClick()
        until { ui.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.LiveRegion)).fetchSemanticsNodes().isNotEmpty() }
    }

    @Test fun aCastErrorIsReadOut() {
        login(); act { cast.connect() }; set(PlayState(film(), Status.ERROR, device = "Wohnzimmer TV", error = "Der Fernseher antwortet nicht.")); act { graph.player.expanded.value = true }
        waitFor("Der Fernseher antwortet nicht."); spoken("Der Fernseher antwortet nicht.")
    }

    // ---- Kleines Fenster ----

    @Test @Config(sdk = [35], qualifiers = "w360dp-h400dp-420dpi")
    fun theWayOutOfAStartErrorCanAlwaysBeReached() {
        login(); server.http.close(); put(graph.repository, "_catalog", null); put(graph.repository, "_load", LoadState(error = "Der Server deines Anbieters antwortet nicht. Vielleicht hat er gerade eine Störung."))
        turn("w360dp-h400dp-420dpi", 2f); waitFor("Laden hat nicht geklappt"); ui.onNodeWithText("Nochmal versuchen").performScrollTo().assertIsDisplayed(); shot("G-startfehler")
        assertTrue(ui.onNodeWithText("Nochmal versuchen").fetchSemanticsNode().config.contains(SemanticsActions.OnClick))
    }

    // ---- Was mit der Person geht ----

    private val book get() = graph.spielbuch.book.value.people
    private fun arrives(id: String, edit: (app.meinplayer.data.Personal) -> app.meinplayer.data.Personal) = act { graph.spielbuch.change { b -> b.copy(people = b.people + (id to edit(b.people[id] ?: app.meinplayer.data.Personal()))) } }
    private fun searches(id: String = papa) = graph.reminders.notes.value.searches[id].orEmpty()
    private fun haptics(id: String = papa) = graph.user.family.value.profiles.first { it.id == id }.data.settings.haptics

    @Test fun searchesOfTwoDevicesComeTogether() {
        family(); val t = System.currentTimeMillis()
        act { graph.reminders.searched("Tatort"); graph.reminders.searched("Heidi") }; assertEquals(listOf("Heidi", "Tatort"), searches()); assertEquals(setOf("Tatort", "Heidi"), book[papa]!!.searches.keys)
        arrives(papa) { it.copy(searches = it.searches + ("Lola" to t - 60_000) + ("tatort" to t - 90_000) + ("Krimi" to t + 60_000)) }
        assertEquals("Dasselbe steht nur einmal da", listOf("Krimi", "Heidi", "Tatort", "Lola"), searches())
        // Die Uhr des anderen Geräts geht vor: Was hier zuletzt gesucht wurde, steht trotzdem oben.
        act { graph.reminders.searched("Boot") }; assertEquals("Boot", searches().first())
        act { graph.reminders.forgetSearches() }; assertTrue(searches().isEmpty()); arrives(papa) { it.copy(searches = mapOf("Lola" to t - 60_000)) }; assertTrue("Vergessen gilt auch für Älteres von anderswo", searches().isEmpty())
        act { graph.reminders.searched("Pumuckl") }; assertEquals(listOf("Pumuckl"), searches())
        // Vergisst es ein anderes Gerät, ist es auch hier weg.
        arrives(papa) { app.meinplayer.data.Personal(cleared = t + 3_600_000) }; assertTrue(searches().isEmpty())
    }

    @Test fun onlySixAndNoHalfWords() {
        family(); act { listOf("Ta", "Tatort", "a1", "b2", "c3", "d4", "e5").forEach(graph.reminders::searched) }
        assertEquals(listOf("e5", "d4", "c3", "b2", "a1", "Tatort"), searches()); assertEquals(6, book[papa]!!.searches.size); assertFalse("Ta" in book[papa]!!.searches)
    }

    @Test fun childrenLeaveNothing() {
        family(); act { graph.switchProfile(kid) }; act { graph.reminders.searched("Maus"); graph.reminders.forgetSearches(); graph.user.settings { it.copy(haptics = false) } }
        assertNull(book[kid]); arrives(kid) { it.copy(searches = mapOf("Krimi" to 5L), haptics = Timed(true, System.currentTimeMillis() + 1)) }
        assertTrue(searches(kid).isEmpty()); assertFalse(haptics(kid))
    }

    @Test fun theFeelOfKeysGoesWithThePerson() {
        family(); assertNull("Die Vorgabe sagt nichts", book[papa]?.haptics); val alex = graph.user.family.value.profiles.first { it.name == "Alex" }.id
        act { graph.user.settings { it.copy(haptics = false) } }; val own = book[papa]!!.haptics!!; assertFalse(own.value); assertNull(book[alex]?.haptics)
        arrives(papa) { it.copy(haptics = Timed(true, own.mark + 1)) }; assertTrue(haptics()); assertEquals("Übernommen ist nicht geändert", own.mark + 1, book[papa]!!.haptics!!.mark)
        arrives(alex) { it.copy(haptics = Timed(false, 7)) }; assertFalse("Auch für jemanden, der hier gerade nicht schaut", haptics(alex)); assertTrue(haptics())
        val far = System.currentTimeMillis() + 3_600_000; arrives(papa) { it.copy(haptics = Timed(true, far)) }
        act { graph.user.settings { it.copy(haptics = false) } }; assertEquals("Der letzte Griff gilt, auch gegen eine Uhr, die vorgeht", Timed(false, far + 1), book[papa]!!.haptics)
    }

    /** Woher ein neues Profil auch kommt, vom PC oder von einem Gerät mit 4.7: Es beginnt überall mit der Vorgabe und nicht mit der Einstellung dessen, der hier gerade schaut. */
    @Test fun aNewProfileFeelsTheSameEverywhere() {
        family(); act { graph.user.settings { it.copy(haptics = false) } }
        fun comes(id: String) = act { graph.user.merge(app.meinplayer.data.Shared(listOf(Profile(id, id, 4, child = false)))) }
        comes("beat"); assertTrue(haptics("beat")); assertFalse(haptics()); assertNull("Die Vorgabe sagt nichts", book["beat"]?.haptics)
        arrives("beat") { it.copy(haptics = Timed(false, 7)) }; assertFalse("Was jemand eingestellt hat, geht vor", haptics("beat")); comes("beat"); assertFalse(haptics("beat"))
        arrives("carla") { it.copy(haptics = Timed(false, 7)) }; comes("carla"); assertFalse("Auch wenn das zuerst da ist", haptics("carla")); assertEquals(Timed(false, 7), book["carla"]!!.haptics)
    }

    /** Was vor 4.8 schon da war, geht mit, aber gegen jede spätere Änderung unterliegt es. */
    @Test fun theFirstTimeBringsWhatWasThere() {
        family(); val alex = graph.user.family.value.profiles.first { it.name == "Alex" }.id
        val dir = java.io.File(ui.activity.cacheDir, "neu").apply { mkdirs() }; val store = app.meinplayer.data.SpielbuchStore(dir) { }
        act { graph.user.editProfile(alex) { it.copy(data = it.data.copy(settings = Settings(haptics = false))) } }
        val shown = HashMap<String, List<String>>()
        act { app.meinplayer.PersonalSync(graph.user, store) { id, all -> shown[id] = all }.follow(graph.scope, mapOf(papa to listOf("neu", "alt"), kid to listOf("Maus"))) }
        val people = store.book.value.people
        assertEquals(mapOf("neu" to 2L, "alt" to 1L), people[papa]!!.searches); assertNull(people[papa]!!.haptics); assertEquals(Timed(false, 1), people[alex]!!.haptics); assertNull(people[kid]); assertEquals(listOf("neu", "alt"), shown[papa])
    }

    @Test fun joiningKeepsEveryoneWhoWantsToKnow() {
        family(); val ids = ArrayList<Map<String, String>>(); val before = graph.user.renamed; graph.user.renamed = { before(it); ids += it }
        act { graph.reminders.searched("Tatort"); graph.reminders.follow(graph); graph.user.renamed(mapOf(papa to "neu")) }
        assertEquals("Wer schon zuhörte, hört weiter", 1, ids.size)
    }
}
