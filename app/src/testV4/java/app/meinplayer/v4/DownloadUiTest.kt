package app.meinplayer.v4

import android.Manifest
import android.content.Intent
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasStateDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModelProvider
import androidx.test.platform.app.InstrumentationRegistry
import app.meinplayer.core.ContentType
import app.meinplayer.core.KidsAccess
import app.meinplayer.data.Keys
import app.meinplayer.data.Progress
import app.meinplayer.downloads.DownloadKeeper
import app.meinplayer.downloads.Downloads.State
import app.meinplayer.downloads.Net
import app.meinplayer.ui.NavViewModel
import app.meinplayer.ui.Screen
import app.meinplayer.ui.Tab
import app.meinplayer.ui.firstOrder
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowToast
import java.io.File

/** Was man von den Downloads sieht und antippt. */
@Config(qualifiers = OUTSIDE)
class DownloadUiTest : DownloadRobot() {
    private val nav get() = ViewModelProvider(ui.activity)[NavViewModel::class.java]
    private fun open(s: Screen) { main { nav.open(s) }; ui.waitForIdle() }
    private fun openFilm(name: String) { open(Screen.MovieDetail(film(name).id)); waitFor("Blutsbrüder") }
    private fun openSeries() { open(Screen.SeriesDetail(dark.id)); waitFor("Winden"); settle() }
    private fun shows(text: String) = ui.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty()
    private fun appears(text: String) = until("„$text“ erscheint") { shows(text) }
    private fun gone(text: String) = until("„$text“ verschwindet") { !shows(text) }
    private fun sign(what: String) = ui.onNodeWithContentDescription(what)
    private fun state(what: String, state: String) = until("$what: $state") { ui.onAllNodes(hasContentDescription(what) and hasStateDescription(state)).fetchSemanticsNodes().isNotEmpty() }
    private fun toast() = ShadowToast.getTextOfLatestToast().orEmpty()
    private fun click(text: String) { ui.onAllNodes(hasText(text) and hasClickAction()).onLast().performClick(); ui.waitForIdle() }
    private fun gb(n: Double) = (n * 1e9).toLong()

    // ---- Film ----

    @Test fun filmFromTapToUndo() {
        begin(); slow = true; openFilm("Das Boot")
        // Klein genug, um ohne Rückfrage zu beginnen.
        sign("Film herunterladen").performClick(); until("bestellt") { d.all.value.size == 1 }
        assertTrue(toast(), toast().startsWith("Wird geladen"))
        flowing("Das Boot"); until("Ring") { ui.onAllNodes(hasContentDescription("Download") and SemanticsMatcher("lädt") { it.config.getOrElseNullable(SemanticsProperties.StateDescription) { null }?.startsWith("Lädt, ") == true }).fetchSemanticsNodes().isNotEmpty() }
        sign("Download").performClick(); appears("Anhalten"); click("Anhalten"); state("Download", "Angehalten")
        slow = false; sign("Download").performClick(); appears("Weiterladen"); click("Weiterladen"); done("Das Boot"); state("Download", "Geladen")
        sign("Download").performClick(); appears("Du kannst es auch ohne Internet schauen"); click("Löschen")
        appears("„Das Boot“ gelöscht"); assertTrue(d.list.value.isEmpty()); sign("Film herunterladen").assertIsDisplayed()
        click("Rückgängig"); until("wieder da") { state("Das Boot") == State.DONE }; pass(10_000); assertTrue(File(dir, "${entry("Das Boot").item.id}.mkv").exists())
        sign("Download").performClick(); appears("Löschen"); click("Löschen"); appears("gelöscht"); gone("gelöscht"); until("Datei weg") { dir.listFiles()!!.isEmpty() }
    }

    /** Wer gleich nach dem Löschen nochmals auf den Pfeil tippt, will es zurück und nicht alles neu laden. */
    @Test fun orderingAgainBringsItBack() {
        begin(); add("Das Boot"); done("Das Boot"); val before = asked.size; openFilm("Das Boot")
        sign("Download").performClick(); appears("Löschen"); click("Löschen"); appears("gelöscht"); sign("Film herunterladen").performClick()
        until("wieder da") { d.list.value.singleOrNull()?.state == State.DONE }; gone("gelöscht"); pass(10_000); assertEquals(State.DONE, state("Das Boot")); assertEquals(before, asked.size)
    }

    @Test fun largeFilmShowsSizeAndSpaceFirst() {
        server.rate = 6500; login(); net.value = Net(false); main { d.space = { gb(38.0) } }; openFilm("Das Boot")
        sign("Film herunterladen").performClick(); appears("Etwa 4,2\u00A0GB  ·  38,0\u00A0GB frei"); assertFalse("Nur wenn es eine Wahl gibt", shows("Normale Qualität"))
        assertTrue("Erst nach dem Knopf", d.all.value.isEmpty())
        click("Herunterladen"); until("bestellt") { d.all.value.size == 1 }; assertEquals("Gemerkt. Das lädt, sobald du wieder Internet hast.", toast()); state("Download", "Wartet")
        sign("Download").performClick(); appears("Wartet auf Internet")
    }

    @Test fun unknownSizeIsSaidPlainly() {
        login(); net.value = Net(true, wifi = false, metered = true); main { d.space = { gb(38.0) } }; openFilm("Das Boot"); sign("Film herunterladen").performClick()
        appears("Wie gross es ist, zeigt sich beim Laden  ·  38,0\u00A0GB frei"); click("Herunterladen"); until("bestellt") { d.all.value.size == 1 }; assertEquals("Gemerkt. Das lädt, sobald du im WLAN bist.", toast())
    }

    @Test fun tooLittleSpace() {
        begin(); add("Lola rennt"); done("Lola rennt"); server.rate = 6500; server.filmSecs = 5220; main { d.space = { gb(3.0) } }; openFilm("Das Boot"); sign("Film herunterladen").performClick()
        appears("Dafür ist zu wenig Platz"); click("Platz schaffen"); until("bei den Downloads") { nav.stack.last() == Screen.Downloads }; appears("Lola rennt"); assertEquals(1, d.all.value.size)
        // Ohne Downloads gäbe es dort nichts zu löschen.
        main { d.remove(entry("Lola rennt").item.id); nav.back() }; until("leer") { d.list.value.isEmpty() }; sign("Film herunterladen").performClick(); appears("Zu wenig Platz"); ui.onNode(hasText("Zu wenig Platz") and hasClickAction()).assertIsNotEnabled()
    }

    @Test fun mobileDataIsNamed() {
        begin(); main { d.wifiOnly(false) }; net.value = Net(true, wifi = false, metered = true); openFilm("Das Boot"); sign("Film herunterladen").performClick(); appears("Das braucht dein Datenvolumen"); assertTrue(d.all.value.isEmpty())
    }

    @Test fun qualityOnlyWhereThereIsAChoice() {
        server.extraMovie = "Das Boot 4K (1981)"; server.rate = 6500; login(); net.value = Net(false); main { d.space = { gb(38.0) } }
        open(Screen.MovieDetail(2)); waitFor("Blutsbrüder"); sign("Film herunterladen").performClick(); appears("Normale Qualität"); appears("etwa 12,7\u00A0GB")
        appears("Etwa 4,2\u00A0GB  ·  38,0\u00A0GB frei"); shot2("wahl"); click("4K"); appears("Etwa 12,7\u00A0GB  ·  38,0\u00A0GB frei"); click("Herunterladen"); until("bestellt") { d.all.value.singleOrNull()?.item?.movie?.id == 60 }
        // Derselbe Film: Auch auf der Seite der anderen Fassung ist er schon da.
        state("Download", "Wartet")
    }
    private fun shot2(name: String) { settle(); sheetShot("D-$name") }

    // ---- Serie ----

    @Test fun nextThreeEpisodes() {
        begin(); main { graph.user.saveProgress(Keys.episode(101), Progress(3_050_000, 3_060_000, 5, 1, 1, 1, "Geheimnisse", "mkv")) }; openSeries()
        click("Nächste 3 Folgen laden"); until("bestellt") { d.all.value.map { it.item.episode?.number } == listOf(2, 3, 4) }; assertTrue(toast(), toast().startsWith("3 Folgen werden geladen"))
        appears("Weitere 3 Folgen laden"); until("fertig") { d.all.value.all { it.state == State.DONE } }
        click("Weitere 3 Folgen laden"); until("Staffel 2") { d.all.value.size == 6 }; appears("Eine weitere Folge laden"); click("Eine weitere Folge laden"); gone("weitere")
    }

    @Test fun oneEpisodeOnItsCard() {
        begin(); slow = true; openSeries(); ui.onNode(hasScrollToNodeAction() and SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange)).performTouchInput { swipeUp(bottom * 0.7f, bottom * 0.4f, 600) }; settle()
        val mark = ui.onAllNodesWithContentDescription("Folge 1 herunterladen").onFirst(); mark.assertIsDisplayed(); mark.getUnclippedBoundsInRoot().let { assertTrue("$it", it.right - it.left >= 48.dp && it.bottom - it.top >= 48.dp) }
        mark.performClick(); until("bestellt") { d.all.value.singleOrNull()?.item?.episode?.id == 101 }; assertNull("Der Pfeil spielt nicht ab", play.item)
        until("Ring") { ui.onAllNodesWithContentDescription("Download von Folge 1").fetchSemanticsNodes().isNotEmpty() }
    }

    // ---- Die Seite ----

    @Test fun emptyPageExplainsTheFirstStep() {
        begin(); until("Startseite steht") { ui.onAllNodes(hasScrollToNodeAction()).fetchSemanticsNodes().isNotEmpty() }; settle()
        scrollTo("Downloads"); assertTrue(shows("Filme und Folgen auch ohne Internet"))
        // Die Zeile selbst auslösen: Kommt auf der Startseite noch etwas nach, rutscht sie unter die Leiste, und ein Tipp auf ihre Stelle träfe „Suche“.
        until("Zeile da") { runCatching { scrollTo("Downloads"); ui.onNode(hasText("Downloads") and hasClickAction()).performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick) }.isSuccess }
        until("Downloads offen") { nav.stack.lastOrNull() == Screen.Downloads }
        appears("Noch nichts geladen"); appears("Pfeil nach unten"); click("Film aussuchen"); assertEquals(Tab.MOVIES, nav.tab); assertTrue(nav.stack.isEmpty())
    }

    @Test fun pageListsWhatRunsThenFilmsThenSeries() {
        begin(); add("Das Boot"); main { d.add(dark, folgen.take(2), folgen) }; until("fertig") { d.all.value.size == 3 && d.all.value.all { it.state == State.DONE } }
        slow = true; add("Lola rennt", "Nosferatu"); flowing("Lola rennt"); open(Screen.Downloads)
        fun top(text: String) = ui.onAllNodesWithText(text).onFirst().getBoundsInRoot().top
        assertTrue(listOf("Lädt", "Lola rennt", "Nosferatu", "Filme", "Das Boot", "Serien", "Dark").map(::top).let { it == it.sorted() })
        appears("Wartet, bis es an der Reihe ist"); click("Alle anhalten"); until("angehalten") { d.all.value.count { it.state == State.PAUSED } == 2 }; appears("Noch nicht geladen")
        sign("Nosferatu weiterladen").performClick(); until("läuft") { state("Nosferatu") == State.RUNNING }
        ui.onAllNodes(hasText("Lola rennt") and hasClickAction()).onFirst().performClick(); appears("Nicht mehr laden"); click("Nicht mehr laden"); appears("„Lola rennt“ gelöscht"); assertEquals(1, ui.onAllNodesWithText("Lola rennt", substring = true).fetchSemanticsNodes().size)
        // Eine ganze Serie auf einmal, und wieder zurück.
        ui.onAllNodes(hasScrollToNodeAction()).onLast().performScrollToNode(hasContentDescription("Alle Folgen von Dark löschen")); sign("Alle Folgen von Dark löschen").performClick(); until("weg") { d.list.value.none { it.item.episode != null } }; appears("„Dark, 2 Folgen“ gelöscht"); click("Rückgängig"); until("wieder da") { d.list.value.count { it.item.episode != null } == 2 }
        // „Lola rennt“ blieb gelöscht: Rückgängig gilt nur für das Letzte.
        assertTrue(d.list.value.none { it.item.title == "Lola rennt" })
        unlabelled()
    }

    /** Warten alle auf dasselbe, steht der Grund einmal da und nicht auf jeder Zeile. */
    @Test fun sameReasonIsSaidOnce() { begin(); net.value = Net(true, wifi = false, metered = true); add("Das Boot", "Lola rennt", "Nosferatu"); open(Screen.Downloads); appears("Wartet auf WLAN"); assertEquals(1, ui.onAllNodesWithText("Wartet auf WLAN").fetchSemanticsNodes().size) }

    /** Vorgelesen hat alles einen Namen, und nichts ist zu klein für den Finger. */
    private fun unlabelled() = ui.onAllNodes(hasClickAction()).fetchSemanticsNodes().forEach { n ->
        val name = n.config.getOrElseNullable(SemanticsProperties.ContentDescription) { null }.orEmpty() + n.config.getOrElseNullable(SemanticsProperties.Text) { null }.orEmpty().map { it.text }
        assertTrue("Ohne Namen: ${n.config}", name.any { it.isNotBlank() })
        with(ui.density) { assertTrue("$name ${n.touchBoundsInRoot}", n.touchBoundsInRoot.height.toDp() >= 47.dp) }
    }

    // ---- Ohne Internet ----

    @Test fun offlineOffersWhatIsHere() {
        begin(); add("Das Boot"); done("Das Boot"); assertFalse(shows("Kein Internet")); net.value = Net(false); appears("Kein Internet"); click("Downloads"); until("Seite") { nav.stack.lastOrNull() == Screen.Downloads }; gone("Kein Internet")
        server.cut = true; click("Das Boot"); until("spielt") { play.item?.title == "Das Boot" }; assertEquals("file", main { graph.player.local.value?.currentMediaItem?.localConfiguration?.uri?.scheme })
    }

    /** Beim Wechsel vom WLAN ins Mobilnetz fehlt das Netz kurz. */
    @Test fun shortGapsStayQuiet() { begin(); add("Das Boot"); done("Das Boot"); net.value = Net(false); pass(1_000); ui.waitForIdle(); assertFalse(shows("Kein Internet")); net.value = WIFI; pass(5_000); ui.waitForIdle(); assertFalse(shows("Kein Internet")) }

    @Test fun startsWithoutInternet() {
        begin(); add("Das Boot"); done("Das Boot"); until("gemerkt") { book.holds("DONE") }
        restart { net.value = Net(false); server.http.close() }
        appears("Kein Internet"); until("Startseite") { graph.repository.library.value?.movies?.isNotEmpty() == true }; settle(); shot("D-start-ohne-netz"); click("Downloads"); appears("belegt"); click("Das Boot"); until("spielt") { play.item?.title == "Das Boot" }
    }

    /** Auch ganz ohne gemerkte Inhalte gibt es keine Fehlerseite. */
    @Test fun startsWithoutInternetAndWithoutCatalog() {
        begin(); add("Das Boot"); done("Das Boot"); until("gemerkt") { book.holds("DONE") }
        restart { net.value = Net(false); server.http.close(); app.filesDir.listFiles()!!.filter { it.isFile && it.name.contains("katalog") || it.name.contains("catalog") }.also { assertTrue("${app.filesDir.list()!!.toList()}", it.isNotEmpty()) }.forEach { it.deleteRecursively() } }
        appears("Downloads öffnen"); assertFalse(shows("Laden hat nicht geklappt")); assertTrue(shows("Nochmal versuchen")); settle(); shot("D-start-ohne-alles"); click("Downloads öffnen"); appears("Das Boot")
        click("Das Boot"); until("spielt") { play.item?.title == "Das Boot" }
    }

    /** Mit Netz, aber der Anbieter antwortet nicht: etwa im WLAN eines Hotels. */
    @Test fun silentProviderOffersThemToo() {
        begin(); add("Das Boot"); done("Das Boot"); server.http.close(); main { graph.repository.refresh() }; appears("Laden hat nicht geklappt"); sign("Nochmal versuchen").assertIsDisplayed(); click("Downloads"); until("Seite") { nav.stack.lastOrNull() == Screen.Downloads }
    }

    @Test fun nothingToOfferNothingSaid() { begin(); net.value = Net(false); pass(5_000); ui.waitForIdle(); assertFalse(shows("Kein Internet")) }

    // ---- Kinder und Einstellungen ----

    private fun kid(access: (KidsAccess) -> KidsAccess = { it }) = runBlocking { graph.pin.set("2580") }.let { main {
        val c = graph.repository.catalog.value!!
        graph.user.addProfile("Mia", 1, child = true).also { id -> graph.user.editProfile(id) { p -> p.copy(access = access(c.movieCategories.fold(KidsAccess()) { a, x -> a.withCategory(ContentType.MOVIE, x, true) })) }; graph.switchProfile(id) }
    } }.also { until("Profil") { graph.repository.library.value?.let { it.profileId == graph.user.active.id && it.movies.isNotEmpty() } == true } }

    @Test fun childrenNeedThePin() {
        begin(); kid(); openFilm("Das Boot"); sign("Film herunterladen").performClick(); appears("Eltern-PIN"); assertTrue(d.all.value.isEmpty()); typePin("2580"); until("bestellt") { d.all.value.size == 1 }; done("Das Boot")
        state("Download", "Geladen"); sign("Download").performClick(); appears("Löschen"); click("Löschen"); appears("Eltern-PIN"); assertEquals(1, d.list.value.size); typePin("2580"); until("weg") { d.list.value.isEmpty() }; appears("gelöscht")
    }

    @Test fun parentsMayLetThemLoad() {
        begin(); main { d.kids(true) }; kid(); slow = true; openFilm("Das Boot"); sign("Film herunterladen").performClick(); until("bestellt") { d.all.value.size == 1 }; flowing("Das Boot"); assertFalse(shows("Eltern-PIN"))
        // Anhalten und Reihenfolge bleiben bei den Eltern, Löschen auch.
        ui.onAllNodesWithContentDescription("Download").onFirst().performClick(); appears("Nicht mehr laden"); assertFalse(shows("Anhalten")); click("Nicht mehr laden"); appears("Eltern-PIN"); assertEquals(1, d.all.value.size)
    }

    @Test fun settingsSteerIt() {
        begin(); runBlocking { graph.pin.set("2580") }; add("Das Boot"); done("Das Boot"); open(Screen.Settings)
        fun row(text: String) = ui.onNodeWithText(text).performScrollTo()
        assertFalse("Ohne Kinder kein Schalter für Kinder", shows("Kinder dürfen")); row("Nur im WLAN laden").assertIsOn(); row("Nur im WLAN laden").performClick(); assertFalse(d.book.value.wifiOnly)
        row("Gesehene Folgen löschen").assertIsOff(); row("Gesehene Folgen löschen").performClick(); assertTrue(d.book.value.tidy)
        main { graph.user.addProfile("Mia", 1, child = true) }; appears("Kinder dürfen selbst laden"); main { graph.pin.lock() }; row("Kinder dürfen selbst laden").performClick(); assertFalse(d.book.value.kids); typePin("2580"); until("erlaubt") { d.book.value.kids }
        until("gemerkt") { book.holds("\"kids\":true") }; row("Belegter Speicher").performClick(); until("Seite") { nav.stack.last() == Screen.Downloads }
    }

    // ---- Meldungen ----

    @Test fun notificationLeadsThere() {
        begin(); fun tapped() { main { InstrumentationRegistry.getInstrumentation().callActivityOnNewIntent(ui.activity, Intent().putExtra(DownloadKeeper.OPEN, true)) }; ui.waitForIdle() }
        tapped(); assertEquals(Screen.Downloads, nav.stack.single()); tapped(); assertEquals(1, nav.stack.size)
    }

    @Test fun asksOnceToNotify() {
        shadowOf(app).denyPermissions(Manifest.permission.POST_NOTIFICATIONS); begin(); openFilm("Das Boot"); val before = shadowOf(ui.activity).lastRequestedPermission; assertNull(before)
        sign("Film herunterladen").performClick(); until("gefragt") { shadowOf(ui.activity).lastRequestedPermission?.requestedPermissions?.toList() == listOf(Manifest.permission.POST_NOTIFICATIONS) }
        assertFalse("Nur einmal", firstOrder(ui.activity))
    }
}
