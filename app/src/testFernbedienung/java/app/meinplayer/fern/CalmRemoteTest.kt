package app.meinplayer.fern

import android.app.AlarmManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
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
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModelProvider
import app.meinplayer.AppRobot
import app.meinplayer.BuildConfig
import app.meinplayer.core.KidsAccess
import app.meinplayer.core.ProgramGuide
import app.meinplayer.data.Keys
import app.meinplayer.data.Tv
import app.meinplayer.playback.CastState
import app.meinplayer.playback.Playable
import app.meinplayer.playback.Status
import app.meinplayer.showCovers
import app.meinplayer.ui.Intro
import app.meinplayer.ui.IntroDay
import app.meinplayer.ui.NavViewModel
import app.meinplayer.ui.Posture
import app.meinplayer.ui.Screen
import app.meinplayer.ui.introFor
import app.meinplayer.ui.rememberPosture
import app.meinplayer.ui.seen
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.util.TimeZone

/** Die Fernbedienung ab Version 4.0: neue Seiten, dieselben Tasten. Alles läuft am Fernseher, und nur, wenn jemand darauf tippt. */
@Config(sdk = [33], qualifiers = "w393dp-h781dp-440dpi")
class CalmRemoteTest : AppRobot() {
    override val remote = true
    override val guides = listOf(ProgramGuide.Feed(server.guide, "DE"))
    private val tv = Tv("id-1", "Wohnzimmer TV", "Chromecast")
    private val nav get() = ViewModelProvider(ui.activity)[NavViewModel::class.java]
    private val library get() = graph.repository.library.value!!
    private val zone = TimeZone.getDefault()
    @After fun back() { TimeZone.setDefault(zone) }

    private fun begin() {
        server.guideTitles = listOf("Tatort: Das Haus am See", "Tagesschau", "Der Bergdoktor", "Quiz am Abend")
        enterCredentials(); waitFor("Welcher Fernseher?")
        ui.runOnUiThread { cast.found.value = listOf(tv) }; waitFor("Chromecast")
        tap("Wohnzimmer TV"); waitFor("Kein Samsung-Fernseher gefunden")
        ui.onNodeWithText("Später").performScrollTo().performClick(); waitFor("Immer gleich da")
        ui.onNodeWithText("Später").performScrollTo().performClick(); waitFor("schaltet Das Erste ein")
        until { graph.repository.programGuide.state.value.let { it.loadedAt > 0 && !it.loading } }
    }
    private fun exists(text: String) = ui.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty()
    private fun described(text: String) = ui.onAllNodes(hasContentDescription(text, substring = true)).fetchSemanticsNodes().isNotEmpty()
    private fun press(label: String) = ui.onAllNodesWithContentDescription(label).onFirst().performClick()
    private fun row(name: String) = ui.onAllNodes(hasText(name) and hasClickAction()).onFirst()
    private fun leave() { ui.runOnUiThread { ui.activity.onBackPressedDispatcher.onBackPressed() }; ui.waitForIdle() }
    private fun settle(ms: Long = 1_000) { val end = System.nanoTime() + ms * 1_000_000; until { System.nanoTime() > end } }
    private fun page() = ui.onAllNodes(hasScrollToNodeAction() and SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange)).onLast()
    private fun down(text: String) { until { runCatching { page().performScrollToNode(hasText(text)) }.isSuccess }; ui.waitForIdle() }
    private fun live(name: String) = (cast.loads.last().item as Playable.Live).channel.name.let { assertEquals(name, it) }
    /** Niemand hat etwas gestartet: Der Fernseher bleibt aus. */
    private fun untouched() { assertTrue(cast.selected.isEmpty() && cast.loads.isEmpty()); assertNull(graph.player.state.value.item) }
    private fun search(text: String) { ui.onNode(hasSetTextAction()).performTextReplacement(text) }
    private fun noBell() { assertFalse(described("rinner")); assertFalse(exists("rinner")); assertTrue(ui.onAllNodes(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Switch)).fetchSemanticsNodes().isEmpty()) }

    /** Gemessen an Version 3.2: Die Hand kennt die Plätze. */
    @Test fun keysStayWhereTheHandKnowsThem() {
        begin(); ui.waitForIdle()
        val places = listOf("Ausschalten einrichten", "Lauter", "Leiser", "Einschalten", "Nächster Sender", "Voriger Sender", "Stumm", "Letzter Sender", "1", "5", "9", "0", "Schlummer-Timer", "Ziffern", "Tasten", "Zuhause").joinToString("\n") { k ->
            val n = ui.onAllNodes((hasContentDescription(k) or hasText(k)) and hasClickAction()).onLast().getUnclippedBoundsInRoot()
            "$k ${listOf(n.left, n.top, n.right, n.bottom).joinToString(" ") { "%.0f".format(java.util.Locale.ROOT, it.value) }}"
        }
        assertEquals(PLACES, places)
    }

    @Test fun rowsShowTheNumberAndSwitchOnTheTv() {
        begin(); tap("Live-TV"); waitFor("Danach")
        ui.waitForIdle(); shot("f01-live")
        assertTrue("Die Nummer steht in der Zeile", row("ZDF").fetchSemanticsNode().config[SemanticsProperties.Text].any { it.text == "2" })
        assertEquals("Einschalten", row("ZDF").fetchSemanticsNode().config[SemanticsActions.OnClick].label)
        noBell(); untouched()
        row("ZDF").performClick(); waitFor("Verbinde mit Wohnzimmer TV")
        assertEquals(listOf(tv), cast.selected); assertNull("Nichts läuft auf dem Gerät selbst", graph.player.local.value); assertFalse(graph.player.docked.value)
        ui.runOnUiThread { cast.connect(); cast.state.value = CastState(Status.PLAYING, 60_000, 0) }
        until { cast.loads.isNotEmpty() }; live("ZDF")
        leave(); press("RTL einschalten"); until { cast.loads.size == 2 }; live("RTL")
    }

    @Test fun channelPageStartsOnTheTv() {
        begin(); tap("Live-TV"); waitFor("Danach"); press("Programm von ZDF")
        waitFor("Live ansehen"); waitFor("Nachrichten des Tages"); waitFor("Wetter"); assertTrue(exists("auf Wohnzimmer TV")); shot("f02-sender")
        noBell(); untouched()
        press("Zu Favoriten hinzufügen"); ui.waitForIdle()
        assertTrue(Keys.live("zdf") in graph.user.data.value.favorites)
        ui.onNodeWithText("Live ansehen").performClick(); waitFor("Verbinde mit Wohnzimmer TV")
        assertEquals(listOf(tv), cast.selected)
    }

    @Test fun eveningHasNoBell() {
        // Hier ist es immer zwischen 15 und 16 Uhr: Der Abend kommt erst noch.
        TimeZone.setDefault(TimeZone.getTimeZone("GMT%+03d:00".format(Math.floorMod(15 - (System.currentTimeMillis() / 3_600_000 % 24).toInt() + 11, 24) - 11)))
        begin(); tap("Live-TV"); waitFor("Danach")
        ui.onNode(hasText("20:15") and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab)).performClick()
        until { !described("ZDF einschalten") }; ui.waitForIdle(); shot("f03-abend")
        noBell()
        row("ZDF").performClick(); waitFor("Live ansehen"); untouched()
    }

    @Test fun filmPage() {
        server.showCovers(ui.activity); server.scenes = true
        begin(); ui.runOnUiThread { nav.open(Screen.MovieDetail(library.movies.first { it.name == "Das Boot" }.id)) }
        waitFor("Abspielen"); waitFor("Blutsbrüder"); assertTrue(exists("auf Wohnzimmer TV")); settle(); shot("f04-film")
        down("Mehr wie dieser"); ui.onRoot().performTouchInput { swipeUp(centerY) }; settle(); assertTrue(ui.onNodeWithText("Mehr wie dieser").getBoundsInRoot().bottom < 600.dp); shot("f04-film-unten"); untouched()
        page().performScrollToNode(hasText("Abspielen")); ui.onNodeWithText("Abspielen").performClick(); waitFor("Verbinde mit Wohnzimmer TV")
        assertEquals(listOf(tv), cast.selected); assertNull(graph.player.local.value)
    }

    @Test fun seriesPage() {
        server.showCovers(ui.activity); server.scenes = true
        begin(); ui.runOnUiThread { nav.open(Screen.SeriesDetail(1)) }
        waitFor("Folge 1 ansehen"); assertTrue(exists("auf Wohnzimmer TV")); settle(); shot("f05-serie")
        untouched()
        ui.onNodeWithText("Folge 1 ansehen").performClick(); waitFor("Verbinde mit Wohnzimmer TV")
    }

    @Test fun aTypoGetsASuggestion() {
        begin(); tap("Suche"); search("tatrot"); waitFor("Meintest du „Tatort“?"); ui.waitForIdle(); shot("f06-suche-tippfehler")
        ui.onNodeWithText("Meintest du „Tatort“?").performClick(); waitFor("Im Fernsehen"); assertEquals("Tatort", nav.query)
        search("das bot"); waitFor("Meintest du „Das Boot“?"); search("xyzxyz"); waitFor("Nichts gefunden für „xyzxyz“"); settle(); assertFalse(exists("Meintest du")); untouched()
    }

    @Test fun searchFindsWhatIsOnTelevision() {
        begin(); tap("Suche"); waitFor("Kommt im Fernsehen"); noBell(); shot("f06-suche-leer")
        search("Tatort"); waitFor("Im Fernsehen"); waitFor("Jetzt, noch"); ui.waitForIdle(); shot("f07-suche")
        noBell()
        // Was läuft, steht zuoberst und lässt sich einschalten; was kommt, sagt wann.
        val hits = ui.onAllNodes(hasText("Tatort: Das Haus am See") and hasClickAction())
        val texts = hits.fetchSemanticsNodes().map { n -> n.config[SemanticsProperties.Text].joinToString(" ") { it.text } }
        val first = texts.indexOfFirst { "Jetzt, noch" !in it }
        assertTrue("$texts", first > 0 && texts.drop(first).all { "Jetzt" !in it && Regex("\\d\\d:\\d\\d").containsMatchIn(it) })
        hits[first].performClick(); waitFor("Live ansehen"); noBell(); untouched()
        assertTrue((nav.stack.last() as Screen.Guide).at!! > System.currentTimeMillis() / 1000)
        shot("f08-suche-sender")
        leave(); assertTrue("Die Suche steht noch da", exists("Jetzt, noch"))
        press("Das Erste einschalten"); waitFor("Verbinde mit Wohnzimmer TV")
        assertEquals(listOf(tv), cast.selected); assertEquals("daserste", (graph.player.state.value.item as Playable.Live).channel.key)
        // Zuletzt Gesuchtes merkt sich auch die Fernbedienung, je Profil.
        assertEquals("Tatort", graph.reminders.notes.value.searches.values.single().single())
        leave(); press("Suche löschen"); waitFor("Zuletzt gesucht")
    }

    /** Selbst wenn ein Vormerken in der Datei stünde: Hier meldet sich nichts und nichts weckt das Gerät. */
    @Test fun neverReminds() {
        begin()
        val soon = System.currentTimeMillis() / 1000 + 3 * 3600
        val alarms = shadowOf(ui.activity.getSystemService(AlarmManager::class.java))
        ui.runOnUiThread { graph.reminders.toggle(library.channels.first(), app.meinplayer.core.Program("Tatort", "", soon, soon + 3600, null, false)) }
        settle(); assertTrue(alarms.scheduledAlarms.isEmpty())
        ui.runOnUiThread { nav.open(Screen.Settings) }; waitFor("Anbieterzugänge"); assertFalse(exists("rinnerung")); shot("f09-einstellungen")
        assertNull("Andere Geräte werden nicht gefragt, was dort läuft", graph.sync.watch)
    }

    /** Einmal am Tag der ganze Vorspann, sonst nur kurz das Logo, und beim blossen Aufwecken gar keiner. */
    @Test fun logoOnlyOnceADay() {
        IntroDay(ui.activity).seen(LocalDate.now().minusDays(1))
        fun start(saved: android.os.Bundle? = null) = introFor(graph.also { seen = false; Intro.enabled = true }, saved)
        start().let { assertFalse(it.short); it.started = true }
        assertTrue(start().short)
        assertEquals("Aus dem Hintergrund zurück", Intro.Phase.OVER, start(android.os.Bundle()).phase)
        assertEquals("Der Bildschirm ging nur aus und wieder an", Intro.Phase.OVER, introFor(graph, null).phase)
        seen = false; Intro.enabled = false
    }

    @Test fun versionAndLimits() {
        assertEquals("4.7", BuildConfig.VERSION_NAME); assertTrue(BuildConfig.VERSION_CODE > 32)
        assertTrue(BuildConfig.V4 && BuildConfig.REMOTE && !BuildConfig.HINGE && !BuildConfig.TV)
        var posture: Posture? = null
        ui.runOnUiThread { ui.activity.setContentView(androidx.compose.ui.platform.ComposeView(ui.activity).apply { setContent { posture = rememberPosture() } }) }
        ui.waitForIdle(); assertEquals(Posture.USUAL, posture)
    }

    /** Nach dem Weggehen darf auf der Fernbedienung nie ein kleines Bild übrig bleiben. */
    @Test fun homeButtonLeavesNoSmallPicture() {
        begin(); tap("2"); waitFor("Verbinde mit"); androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().let { i -> ui.runOnUiThread { i.callActivityOnUserLeaving(ui.activity) } }
        ui.waitForIdle(); assertFalse(ui.activity.isInPictureInPictureMode); assertFalse(graph.player.docked.value)
        assertFalse(ui.activity.packageManager.getPackageInfo(ui.activity.packageName, android.content.pm.PackageManager.GET_RECEIVERS).receivers.orEmpty().any { "emind" in it.name })
    }

    @Test fun emptyPads() = pads("normal")
    @Test @Config(fontScale = 1.5f) fun emptyPadsLargeType() = pads("gross")
    @Test @Config(qualifiers = "w360dp-h560dp-320dpi") fun emptyPadsSmallPhone() = pads("klein")
    @Test @Config(qualifiers = "w360dp-h560dp-320dpi", fontScale = 1.5f) fun emptyPadsSmallPhoneLargeType() = pads("klein-gross")

    /** Der Platz unter den Reitern steht fest: Ein längerer Hinweis schöbe seine Taste hinaus und unter die Leiste. */
    private fun pads(name: String) {
        begin()
        fun end(label: String) { runCatching { ui.onNodeWithText("Ziffern").performScrollTo(); ui.onNodeWithText(label).performScrollTo() }; ui.onRoot().performTouchInput { swipeUp(centerY, 0f) }; ui.waitForIdle() }
        // Gemessen ab den Reitern, denn auf kleinen Geräten lässt sich die Seite schieben.
        fun below(key: String) = ui.onNodeWithContentDescription(key).getUnclippedBoundsInRoot().bottom - ui.onNodeWithText("Ziffern").getUnclippedBoundsInRoot().bottom
        end("Ziffern"); val ground = below("0")
        for ((pad, action) in listOf("Favoriten" to "Sender ansehen", "Weiterschauen" to "Filme ansehen")) {
            runCatching { ui.onNodeWithText(pad).performScrollTo() }; ui.onNodeWithText(pad).performClick(); end(pad); shot("f30-$name-${pad.lowercase()}")
            assertTrue("$name, $pad: Taste bleibt über dem Rand der Ziffern, ${below(action)} $ground", below(action) <= ground)
            val lines = mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
            ui.onNodeWithText("Weiterschauen", useUnmergedTree = true).fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action!!(lines)
            lines.single().let { assertTrue("$name: Reiter ganz zu lesen, ${it.getLineRight(0)} ${it.size} ${it.multiParagraph.maxIntrinsicWidth}", it.multiParagraph.maxIntrinsicWidth <= it.size.width + 1) }
        }
    }

    /** Die Verbindung ist weg, der Sender steht noch in der Anzeige: Dann behauptet die Liste nicht, er laufe. */
    @Test fun lostConnectionIsNotLive() {
        begin(); tap("2"); waitFor("Verbinde mit")
        ui.runOnUiThread { cast.connect(); cast.state.value = CastState(Status.PLAYING, 60_000, 0) }
        tap("Live-TV"); waitFor("Danach"); until { described("Läuft gerade am Fernseher") }; assertTrue(exists("Auf Wohnzimmer TV")); shot("f31-laeuft")
        ui.runOnUiThread { cast.drop(0) }; waitFor("Nicht verbunden"); ui.waitForIdle(); shot("f32-getrennt")
        assertFalse(described("Läuft gerade"))
        // Ein Tipp holt den Sender zurück an den Fernseher.
        row("ZDF").performClick(); waitFor("Verbinde mit Wohnzimmer TV"); assertEquals(2, cast.selected.size)
    }

    @Test @Config(qualifiers = "w360dp-h560dp-320dpi", fontScale = 1.5f) fun longNameOfTheTv() {
        begin(); ui.runOnUiThread { graph.user.setTv(Tv("id-1", "Samsung Fernseher im grossen Wohnzimmer oben", "Chromecast")); nav.open(Screen.Guide("zdf")) }
        waitFor("Live ansehen"); ui.waitForIdle(); shot("f33-langer-name")
        ui.runOnUiThread { nav.open(Screen.MovieDetail(library.movies.first { it.name == "Das Boot" }.id)) }; down("Abspielen"); settle(500); shot("f33-langer-name-film"); untouched()
    }

    /** Ein Kind findet am Programm nur, was ihm erlaubt ist, unter den Nummern seiner eigenen Tasten. */
    @Test fun childSeesOnlyItsOwn() {
        begin()
        ui.runOnUiThread { graph.switchProfile(graph.user.addProfile("Mia", 0, child = true).also { id -> graph.user.editProfile(id) { it.copy(access = KidsAccess(daytimeOnly = false).withItem("live:zdf", "ZDF", true)) } }) }
        waitFor("schaltet ZDF ein"); tap("Live-TV"); waitFor("Danach"); ui.waitForIdle(); shot("f34-kind-live")
        assertTrue(row("ZDF").fetchSemanticsNode().config[SemanticsProperties.Text].any { it.text == "1" }); assertFalse(described("RTL einschalten")); noBell()
        ui.onAllNodesWithText("Suche").onLast().performClick(); ui.waitForIdle(); search("Tatort"); waitFor("Jetzt, noch"); ui.waitForIdle(); shot("f34-kind-suche")
        assertTrue(described("ZDF einschalten")); assertFalse(described("Das Erste einschalten")); noBell(); untouched()
        press("ZDF einschalten"); waitFor("Verbinde mit Wohnzimmer TV")
        assertTrue("Kinder hinterlassen keine Suchen", graph.reminders.notes.value.searches.isEmpty())
    }

    @Test @Config(qualifiers = "w360dp-h560dp-320dpi") fun smallPhone() = tour("klein")
    @Test @Config(fontScale = 1.5f) fun largeType() = tour("gross")
    @Test @Config(qualifiers = "w360dp-h560dp-320dpi", fontScale = 1.5f) fun smallPhoneLargeType() = tour("klein-gross")

    private fun tour(name: String) {
        server.showCovers(ui.activity)
        begin(); shot("f20-$name-tasten")
        tap("Live-TV"); waitFor("Danach"); ui.waitForIdle(); shot("f21-$name-live")
        for (n in 1..3) {
            val number = ui.onAllNodes(hasText("$n"), useUnmergedTree = true).onLast()
            assertEquals("Nichts abgeschnitten", number.getUnclippedBoundsInRoot(), number.getBoundsInRoot())
        }
        ui.onNodeWithContentDescription("ZDF einschalten").getBoundsInRoot().let { assertTrue("$it", it.right - it.left >= 48.dp && it.bottom - it.top >= 48.dp) }
        press("Programm von ZDF"); waitFor("Live ansehen"); waitFor("auf Wohnzimmer TV"); shot("f22-$name-sender"); leave()
        ui.runOnUiThread { nav.open(Screen.MovieDetail(library.movies.first { it.name == "Das Boot" }.id)) }
        down("Abspielen"); waitFor("auf Wohnzimmer TV"); settle(500); shot("f23-$name-film"); down("Mehr wie dieser"); leave()
        tap("Suche"); waitFor("Kommt im Fernsehen"); shot("f24-$name-ideen"); search("Tatort"); waitFor("Jetzt, noch"); ui.waitForIdle(); shot("f25-$name-suche")
        untouched()
    }

    /** Linker, oberer, rechter und unterer Rand in dp, so gemessen in Version 3.2. */
    private companion object {
        const val PLACES = """Ausschalten einrichten 16 8 68 60
Lauter 16 236 104 312
Leiser 16 336 104 412
Einschalten 138 236 255 353
Nächster Sender 289 236 377 312
Voriger Sender 289 336 377 412
Stumm 116 364 191 412
Letzter Sender 201 364 277 412
1 16 474 131 522
5 139 530 254 577
9 262 585 377 633
0 139 641 254 689
Schlummer-Timer 16 641 131 689
Ziffern 16 424 127 462
Tasten 17 709 77 773
Zuhause 316 709 376 773"""
    }
}
