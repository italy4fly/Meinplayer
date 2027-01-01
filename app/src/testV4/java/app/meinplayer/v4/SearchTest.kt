package app.meinplayer.v4

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.lifecycle.ViewModelProvider
import androidx.window.layout.FoldingFeature
import androidx.window.layout.WindowLayoutInfo
import androidx.window.testing.layout.FoldingFeature
import androidx.window.testing.layout.WindowLayoutInfoPublisherRule
import app.meinplayer.GADGET
import app.meinplayer.AppRobot
import app.meinplayer.ReminderBell
import app.meinplayer.Reminders
import app.meinplayer.core.KidsPolicy
import app.meinplayer.core.Program
import app.meinplayer.core.ProgramGuide
import app.meinplayer.playback.Playable
import app.meinplayer.playback.Status
import app.meinplayer.ui.NavViewModel
import app.meinplayer.ui.Screen
import app.meinplayer.ui.Tab
import app.meinplayer.ui.moment
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.util.TimeZone


/** Suchen, was im Fernsehen kommt, und sich daran erinnern lassen. */
@Config(sdk = [35], qualifiers = INSIDE)
class SearchTest : AppRobot() {
    override val guides = listOf(ProgramGuide.Feed(server.guide, "DE"))
    @get:Rule(order = -1) val hinge = WindowLayoutInfoPublisherRule()
    private val nav get() = ViewModelProvider(ui.activity)[NavViewModel::class.java]
    private val library get() = graph.repository.library.value!!
    private val live get() = (graph.player.state.value.item as? Playable.Live)?.channel?.key
    private val now get() = System.currentTimeMillis() / 1000

    private fun fold(way: FoldingFeature.Orientation = FoldingFeature.Orientation.VERTICAL, state: FoldingFeature.State = FoldingFeature.State.FLAT) {
        hinge.overrideWindowLayoutInfo(WindowLayoutInfo(listOf(FoldingFeature(ui.activity, state = state, orientation = way)))); ui.waitForIdle()
    }
    private fun shows(text: String) = until { ui.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty() }
    private fun gone(text: String) = until { ui.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isEmpty() }
    private fun begin(flat: Boolean = true) {
        server.guideTitles = listOf("Tatort: Das Haus am See", "Tagesschau", "Der Bergdoktor", "Quiz am Abend")
        login(); if (flat) fold()
        until { graph.repository.programGuide.state.value.let { it.loadedAt > 0 && !it.loading } }
    }
    private fun search(text: String) { nav.takeIf { it.tab != Tab.SEARCH }?.let { tap("Suche") }; ui.waitForIdle(); ui.onNode(hasSetTextAction()).performTextReplacement(text) }
    /** In der neuen Suche stehen die Filme und Serien vor den Sendungen. */
    private fun down(does: String) { if (app.meinplayer.BuildConfig.SEARCH) until { runCatching { ui.onAllNodes(hasScrollToIndexAction() and SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange)).onFirst().performScrollToNode(hasContentDescription(does) or hasText(does, substring = true)) }.isSuccess }; ui.waitForIdle() }
    private fun bells() = ui.onAllNodes(SemanticsMatcher.expectValue(SemanticsProperties.Role, androidx.compose.ui.semantics.Role.Switch))
    private fun back() { ui.runOnUiThread { ui.activity.onBackPressedDispatcher.onBackPressed() }; ui.waitForIdle() }
    private fun child(): String {
        lateinit var id: String
        ui.runOnUiThread { id = graph.user.addProfile("Mia", 2, true); graph.user.editProfile(id) { it.copy(access = KidsPolicy.suggestion(graph.repository.catalog.value!!).copy(confirmed = true)) } }
        runBlocking { graph.pin.set("2580") }
        return id
    }

    @Test fun findsWhatIsOnTelevision() {
        begin(); tap("Suche"); shows("Kommt im Fernsehen"); shows("Erinnerungen"); shot("S1-leer")
        search("Tatort"); shows("Im Fernsehen"); shows("Jetzt, noch"); ui.waitForIdle(); shot("S2-tatort")
        // Was läuft, steht zuoberst und hat das Dreieck; was kommt, hat die Glocke.
        val rows = ui.onAllNodesWithText("Tatort: Das Haus am See").fetchSemanticsNodes().size; assertTrue("$rows", rows >= 5)
        val play = ui.onNodeWithContentDescription("Das Erste einschalten").getBoundsInRoot().top
        assertTrue(play < bells().onFirst().getBoundsInRoot().top)
        // Antippen zeigt rechts den Sender mit genau dieser Sendung.
        ui.onAllNodes(hasText("Tatort: Das Haus am See") and hasText("Das Erste", substring = true) and hasClickAction()).onLast().performClick(); ui.waitForIdle()
        val guide = nav.stack.single() as Screen.Guide
        assertEquals("daserste", guide.channelKey); assertTrue(guide.at!! > now)
        shows("Erinnern"); assertTrue("Rechts geht es um dieselbe Sendung, auch wenn der Anbieter etwas anderes nennt", ui.onAllNodesWithText("Tatort: Das Haus am See").fetchSemanticsNodes().any { it.positionInRoot.x > ui.onNodeWithText("Live ansehen").fetchSemanticsNode().positionInRoot.x - 400 && !it.config.contains(androidx.compose.ui.semantics.SemanticsActions.OnClick) })
        shot("S3-tatort-sender")
        assertEquals("Tatort", graph.reminders.notes.value.searches.values.single().single())
        ui.onNodeWithContentDescription("Das Erste einschalten").performClick(); ui.waitForIdle()
        assertEquals("daserste", live)
    }

    @Test fun moreOnDemandAndNothingFound() {
        begin(); search("Tagesschau"); shows("Alle"); ui.onNodeWithText("Alle", substring = true).performClick(); ui.waitForIdle()
        search("xyzxyz"); shows("Nichts gefunden für „xyzxyz“"); shows(if (app.meinplayer.BuildConfig.SEARCH) "Versuche es mit weniger Wörtern" else "Prüfe die Schreibweise"); shot("S4-nichts")
        search("Das Boot"); shows("Filme"); ui.onAllNodesWithText("Im Fernsehen").fetchSemanticsNodes().let { assertTrue(it.isEmpty()) }
    }

    @Test fun recentSearchesCanBeForgotten() {
        begin(); search("Tatort"); shows("Im Fernsehen"); down("Das Erste einschalten"); ui.onNodeWithContentDescription("Das Erste einschalten").performClick(); ui.runOnUiThread { graph.player.stop() }
        ui.onNodeWithContentDescription("Suche löschen").performClick(); shows("Zuletzt gesucht"); shot("S5-zuletzt")
        tap("Löschen"); gone("Zuletzt gesucht")
    }

    @Test fun missedOnesCanBeReplayed() {
        begin(); search("Tagesschau"); shows("Im Fernsehen")
        // Der Anbieter antwortet etwas später, ganz unten in der Liste.
        until { runCatching { ui.onAllNodes(hasScrollToIndexAction()).onFirst().performScrollToNode(hasContentDescription("nachschauen", substring = true)) }.isSuccess }; ui.waitForIdle(); shot("S6-nachschauen")
        ui.onAllNodes(hasContentDescription("nachschauen", substring = true)).onFirst().performClick(); ui.waitForIdle()
        assertTrue(graph.player.state.value.item is Playable.CatchUp)
    }

    @Test fun firstBellAsksAndListKnowsIt() {
        begin(); search("Tatort"); shows("Im Fernsehen"); until { bells().fetchSemanticsNodes().isNotEmpty() }
        val bell = bells().onFirst()
        assertEquals(ToggleableState.Off, bell.fetchSemanticsNode().config[SemanticsProperties.ToggleableState])
        assertEquals("Aus", bell.fetchSemanticsNode().config[SemanticsProperties.StateDescription])
        assertTrue(bell.getBoundsInRoot().height >= 48.dp)
        assertNull("Vorher fragt niemand", shadowOf(ui.activity).lastRequestedPermission)
        bell.performClick(); ui.waitForIdle()
        assertEquals("Ein", bell.fetchSemanticsNode().config[SemanticsProperties.StateDescription])
        val asked = shadowOf(ui.activity).lastRequestedPermission!!
        assertEquals(listOf(Manifest.permission.POST_NOTIFICATIONS), asked.requestedPermissions.toList())
        @Suppress("DEPRECATION") ui.runOnUiThread { ui.activity.onRequestPermissionsResult(asked.requestCode, asked.requestedPermissions, intArrayOf(PackageManager.PERMISSION_DENIED)) }
        shows("Gemerkt, aber leise"); sheetShot("S7-abgelehnt"); tap("Ist gut so"); gone("Gemerkt, aber leise")
        shot("S8-glocke")
        ui.onNodeWithContentDescription("Suche löschen").performClick(); shows("Eine Sendung vorgemerkt")
        tap("Erinnerungen"); shows("Dein $GADGET darf sich nicht melden"); shows("Tatort: Das Haus am See"); shot("S9-erinnerungen")
        ui.onNodeWithContentDescription("Erinnerung an Tatort: Das Haus am See entfernen").performClick(); shows("Noch keine Erinnerungen"); shot("S10-keine")
        assertTrue(graph.reminders.notes.value.reminders.isEmpty())
    }

    @Test fun bellsInTheEveningAndOnTheChannelPage() {
        // Um 20:15 läuft nur vor 20:15 noch nichts davon.
        begin(); tap("Live-TV"); shows("Danach"); ui.waitForIdle()
        val zdf = library.channels.first { it.key == "zdf" }
        ui.runOnUiThread { nav.open(Screen.Guide("zdf")) }; until { bells().fetchSemanticsNodes().size >= 3 }
        val soon = bells().fetchSemanticsNodes().first().config[SemanticsProperties.ContentDescription].single(); bells().onFirst().performClick(); ui.waitForIdle()
        assertEquals("zdf", graph.reminders.notes.value.reminders.single().channel); assertTrue(soon, soon.startsWith("An ") && soon.endsWith(" erinnern"))
        shot("S11-sender-glocken")
        assertEquals(1, graph.reminders.notes.value.coming(graph.user.active.id, now).size); assertTrue(graph.repository.hasGuide(zdf))
    }

    /** Am Nachmittag in der Ansicht von 20:15: Statt des Dreiecks steht dort die Glocke. */
    @Test fun tonightHasBells() {
        val zone = TimeZone.getDefault()
        TimeZone.setDefault(TimeZone.getTimeZone("GMT%+03d:00".format(Math.floorMod(15 - (System.currentTimeMillis() / 3_600_000 % 24).toInt() + 11, 24) - 11)))
        try {
            begin(); tap("Live-TV"); shows("Danach"); assertEquals("Jetzt schaltet das Dreieck ein", 1, ui.onAllNodesWithContentDescription("ZDF einschalten").fetchSemanticsNodes().size)
            ui.onNode(hasText("20:15", substring = true) and SemanticsMatcher.expectValue(SemanticsProperties.Role, androidx.compose.ui.semantics.Role.Tab)).performClick(); shows("Die Glocke erinnert dich")
            until { ui.onAllNodesWithContentDescription("ZDF einschalten").fetchSemanticsNodes().isEmpty() && bells().fetchSemanticsNodes().size >= 6 }
            bells().onFirst().performClick(); ui.waitForIdle(); shot("S18-abend")
            assertTrue(java.time.Instant.ofEpochSecond(graph.reminders.notes.value.reminders.single().start).atZone(java.time.ZoneId.systemDefault()).hour in 19..20)
        } finally { TimeZone.setDefault(zone) }
    }

    /** Eine Erinnerung, die gleich fällig wird. */
    private fun remind(key: String, title: String = "Tatort", start: Long = now + 100) {
        ui.runOnUiThread { graph.reminders.toggle(library.channels.first { it.key == key }, Program(title, "", start, start + 5400, null, false)) }
    }
    /** Ihre Zeit ist gekommen, wie wenn der Wecker klingelt. */
    private fun ring() { graph.reminders.now = { now + 61 }; graph.reminders.check() }

    @Test fun openAppShowsAQuietBanner() {
        begin(); remind("zdf", "Aktenzeichen XY"); ui.runOnUiThread { graph.player.playLive(library.channels[0], library.channels) }; ui.waitForIdle()
        ring(); shows("Aktenzeichen XY"); ui.waitForIdle(); shot("S12-hinweis-player")
        assertEquals("Von allein schaltet nichts um", "daserste", live)
        tap("Einschalten"); until { live == "zdf" }; gone("Aktenzeichen XY"); assertTrue(graph.reminders.notes.value.reminders.isEmpty())
    }
    @Test fun bannerCanBeClosed() {
        begin(); remind("zdf", "Aktenzeichen XY"); ring(); shows("Aktenzeichen XY"); shot("S13-hinweis")
        ui.onNodeWithContentDescription("Erinnerung schliessen").performClick(); gone("Aktenzeichen XY"); assertNull(live)
    }

    @Test fun aTapOnTheNotificationSwitchesOn() {
        begin(); remind("zdf"); val id = graph.reminders.notes.value.reminders.single().id
        ring(); ui.runOnUiThread { androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().callActivityOnNewIntent(ui.activity, Intent().putExtra(Reminders.EXTRA, id)) }
        until { live == "zdf" }
    }

    /** Mia schaut, Papas Erinnerung wird angetippt: Es läuft nichts, bis ein Elternteil die PIN eingibt. */
    @Test fun aChildNeedsThePin() {
        begin(); remind("zdf", "Der Exorzist"); val papa = graph.user.active.id; val id = graph.reminders.notes.value.reminders.single().id; val mia = child()
        ui.runOnUiThread { graph.switchProfile(mia) }; until { graph.repository.library.value?.profileId == mia }
        ring(); shows("Eine Sendung beginnt gleich"); assertTrue(ui.onAllNodesWithText("Exorzist", substring = true).fetchSemanticsNodes().isEmpty()); shot("S14-hinweis-kind")
        ui.runOnUiThread { graph.reminders.tapped(id) }; shows("Zum Wechseln braucht es die Eltern-PIN"); sheetShot("S15-wechseln")
        assertTrue(ui.onAllNodesWithText("Exorzist", substring = true).fetchSemanticsNodes().isEmpty())
        assertNull(live); tap("Abbrechen"); ui.waitForIdle(); assertNull(live); assertEquals("Papas Erinnerung bleibt", 1, graph.reminders.notes.value.reminders.size)
        ui.runOnUiThread { graph.reminders.tapped(id) }; shows("Zum Wechseln braucht"); tap("Wechseln"); shows("Eltern-PIN"); assertNull(live); assertEquals(mia, graph.user.active.id)
        typePin("2580"); until { live == "zdf" }; assertEquals(papa, graph.user.active.id)
    }

    /** Mias eigene Erinnerung: Inzwischen ist Schlafenszeit oder der Sender gesperrt, dann läuft trotzdem nichts. */
    @Test fun permissionCountsAtTheMomentOfTheTap() {
        begin(); val mia = child(); val all = library.channels
        ui.runOnUiThread { graph.switchProfile(mia) }; until { graph.repository.library.value?.profileId == mia }
        ui.runOnUiThread { graph.reminders.toggle(all.first { it.key == "zdf" }, Program("Krimi", "", now + 100, now + 5400, null, false)) }
        ring(); ui.runOnUiThread { graph.reminders.notes.value.reminders.singleOrNull()?.let { graph.reminders.tapped(it.id) } }; ui.waitForIdle()
        until { graph.reminders.wanted.value == null }; assertTrue(graph.player.state.value.let { it.item == null || it.status == Status.ERROR }); assertNull(graph.player.local.value)
    }

    @Test fun childrenFindOnlyTheirChannels() {
        begin(); val mia = child(); ui.runOnUiThread { graph.reminders.searched("Horror"); graph.switchProfile(mia) }; until { graph.repository.library.value?.profileId == mia }
        tap("Suche"); shows("Erinnerungen"); assertTrue(ui.onAllNodesWithText("Horror").fetchSemanticsNodes().isEmpty()); shot("S16-kind-leer")
        search("Tatort"); shows("Im Fernsehen"); ui.waitForIdle()
        assertTrue(ui.onAllNodes(hasText("Das Erste", substring = true)).fetchSemanticsNodes().isEmpty()); shows("KiKA"); shot("S17-kind")
        assertTrue(graph.reminders.notes.value.searches[mia] == null)
    }

    /** Aussen verdeckt der Sender die Liste. Danach steht sie da wie vorher: aufgeklappt, an derselben Stelle, ohne den Anbieter noch einmal zu fragen. */
    @Test @Config(qualifiers = OUTSIDE) fun theListIsStillThereAfterwards() {
        begin(false); search("Tagesschau"); shows("Alle"); ui.onNodeWithText("Alle", substring = true).performClick(); ui.waitForIdle()
        fun list() = ui.onAllNodes(hasScrollToIndexAction()).onFirst()
        until { runCatching { list().performScrollToNode(hasContentDescription("nachschauen", substring = true)) }.isSuccess }
        val asked = server.requests.count { "get_simple_data_table" in it }; assertTrue(asked > 0)
        ui.runOnUiThread { nav.open(Screen.Reminders) }; shows("Noch keine Erinnerungen"); ui.runOnUiThread { nav.back() }; ui.waitForIdle()
        assertTrue("Sofort, an derselben Stelle", ui.onAllNodes(hasContentDescription("nachschauen", substring = true)).fetchSemanticsNodes().isNotEmpty())
        repeat(15) { shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(100)); Thread.sleep(20) }; ui.waitForIdle()
        assertEquals(asked, server.requests.count { "get_simple_data_table" in it })
    }

    /** Dieselbe Glocke auf der Senderseite zeigt nacheinander verschiedene Sendungen. Sie muss immer den Stand der gezeigten kennen. */
    @Test fun theBellBelongsToItsProgramme() {
        begin(); val c = library.channels[0]; val a = Program("Krimi", "", now + 5000, now + 9000, null, false); val b = Program("Quiz", "", now + 9000, now + 12000, null, false)
        var shown by mutableStateOf(a)
        ui.runOnUiThread { graph.reminders.toggle(c, b); ui.activity.setContent { ReminderBell(c, shown) } }; ui.waitForIdle()
        assertEquals("Aus", bells().onFirst().fetchSemanticsNode().config[SemanticsProperties.StateDescription])
        shown = b; ui.waitForIdle(); assertEquals("Ein", bells().onFirst().fetchSemanticsNode().config[SemanticsProperties.StateDescription])
        bells().onFirst().performClick(); ui.waitForIdle(); assertEquals("Aus", bells().onFirst().fetchSemanticsNode().config[SemanticsProperties.StateDescription])
        assertTrue(graph.reminders.notes.value.reminders.isEmpty())
    }

    /** Mia schaut zufällig den Sender aus Papas Erinnerung: Auch das darf der Hinweis nicht verraten. */
    @Test fun theBannerDoesNotGiveAwayTheChannel() {
        begin(); val key = "kika"; remind(key, "Der Exorzist"); val mia = child(); ui.runOnUiThread { graph.switchProfile(mia) }; until { graph.repository.library.value?.profileId == mia }
        ui.runOnUiThread { graph.player.playLive(library.channels.first { it.key == key }, library.channels) }; ui.waitForIdle(); assertEquals(key, live)
        ring(); shows("Eine Sendung beginnt gleich"); assertTrue(ui.onAllNodesWithText("schon da", substring = true).fetchSemanticsNodes().isEmpty())
    }

    /** Kurz weg und wieder da, wie beim Wechsel des Bildschirms: Der Hinweis steht noch da. */
    @Test fun theBannerSurvivesABriefStop() {
        begin(); shadowOf(ui.activity.application).grantPermissions(Manifest.permission.POST_NOTIFICATIONS); remind("zdf", "Aktenzeichen XY"); ring(); shows("Aktenzeichen XY")
        ui.activityRule.scenario.moveToState(androidx.lifecycle.Lifecycle.State.CREATED); assertTrue(graph.reminders.banner.value.isEmpty())
        ui.activityRule.scenario.moveToState(androidx.lifecycle.Lifecycle.State.RESUMED); shows("Aktenzeichen XY"); assertNull(live)
    }

    /** Das Programm ist noch unterwegs: Das steht da, statt dass es scheinbar nichts gibt. Kommt es an, erscheinen die Sendungen von selbst. */
    @Test fun saysThatTheGuideIsStillLoading() {
        val gate = java.util.concurrent.CountDownLatch(1); server.guideHeld = gate; server.guideTitles = listOf("Zirkusnacht", "Quiz am Abend")
        try {
            login(); fold(); search("Zirkusnacht"); shows("Das Fernsehprogramm lädt noch"); shows("Noch nichts gefunden"); shot("S31-laedt")
        } finally { gate.countDown() }
        shows("Im Fernsehen"); gone("lädt noch")
    }

    /** Aufgeklappt aus der Liste der Erinnerungen zur Sendung und wieder zurück. */
    @Test fun fromTheListToTheProgramme() {
        begin(); remind("zdf", "Aktenzeichen XY", now + 5000); ui.runOnUiThread { nav.open(Screen.Reminders) }; shows("Aktenzeichen XY"); tap("Aktenzeichen XY"); shows("Live ansehen"); ui.waitForIdle(); shot("S30-erinnerung-sender")
        back(); shows("Dein $GADGET")
    }

    @Test @Config(qualifiers = OUTSIDE) fun outside() {
        begin(false); tap("Suche"); shows("Kommt im Fernsehen"); shot("S20-aussen-leer")
        search("Tatort"); shows("Jetzt, noch"); shows("Im Fernsehen"); ui.waitForIdle(); shot("S21-aussen"); down("Sendungen zeigen")
        ui.onAllNodes(hasText("Tatort: Das Haus am See") and hasClickAction()).onLast().performClick(); shows("Erinnern"); shot("S22-aussen-sender"); back()
        ui.onNode(hasSetTextAction()).assertIsDisplayed()
        remind("zdf", "Aktenzeichen XY"); ring(); shows("Aktenzeichen XY"); ui.waitForIdle(); shot("S23-aussen-hinweis")
        ui.onNodeWithContentDescription("Erinnerung schliessen").performClick(); ui.runOnUiThread { nav.open(Screen.Reminders) }; shows("Aktenzeichen XY"); shot("S24-aussen-erinnerungen")
    }
    @Test fun largeTypeInside() { RuntimeEnvironment.setFontScale(1.5f); ui.activityRule.scenario.recreate(); begin(); search("Tatort"); shows("Jetzt, noch"); ui.waitForIdle(); shot("S25-innen-gross") }
    @Test @Config(qualifiers = OUTSIDE) fun largeTypeOutside() {
        RuntimeEnvironment.setFontScale(1.5f); ui.activityRule.scenario.recreate(); begin(false); tap("Suche"); shows("Kommt im Fernsehen"); shot("S26-aussen-leer-gross")
        search("Tatort"); shows("Jetzt, noch"); ui.waitForIdle(); shot("S27-aussen-gross")
        remind("zdf", "Aktenzeichen XY"); ring(); shows("Aktenzeichen XY"); ui.waitForIdle(); shot("S28-aussen-hinweis-gross")
    }
    @Test fun laptop() { needsHinge(); begin(); fold(FoldingFeature.Orientation.HORIZONTAL, FoldingFeature.State.HALF_OPENED); search("Tatort"); shows("Jetzt, noch"); ui.waitForIdle(); shot("S29-aufgestellt") }

    @Test fun timesInHumanWords() {
        val zone = java.time.ZoneId.systemDefault(); val today = java.time.LocalDate.now()
        fun at(days: Long, h: Int, m: Int) = today.plusDays(days).atTime(h, m).atZone(zone).toEpochSecond()
        val noon = at(0, 12, 0)
        assertEquals("Jetzt", moment(noon - 60, noon + 60, noon))
        assertEquals("Heute 20:15", moment(at(0, 20, 15), at(0, 21, 45), noon)); assertEquals("Morgen 21:45", moment(at(1, 21, 45), at(1, 22, 45), noon))
        val day = java.time.format.DateTimeFormatter.ofPattern("EEEE", java.util.Locale.GERMANY).format(today.plusDays(3))
        assertEquals("$day 20:15", moment(at(3, 20, 15), at(3, 21, 0), noon)); assertTrue(moment(at(8, 20, 15), at(8, 21, 0), noon).contains(", "))
        assertTrue("Ein vergangener Wochentag braucht sein Datum", moment(at(-3, 20, 15), at(-3, 21, 0), noon).contains(", "))
    }
}

/** Ohne Programm sucht es weiter in allem anderen und sagt ruhig, was fehlt. */
@Config(sdk = [35], qualifiers = INSIDE)
class SearchWithoutGuideTest : AppRobot() {
    @Test fun saysWhatIsMissing() {
        login(); tap("Suche"); ui.waitForIdle()
        ui.onNode(hasSetTextAction()).performTextInput("xyzxyz"); until { ui.onAllNodesWithText("Das Fernsehprogramm ist gerade nicht erreichbar", substring = true).fetchSemanticsNodes().isNotEmpty() }
        ui.onNode(hasSetTextAction()).performTextReplacement("Das Boot"); until { ui.onAllNodesWithText("Filme").fetchSemanticsNodes().size > 1 }
    }
}
