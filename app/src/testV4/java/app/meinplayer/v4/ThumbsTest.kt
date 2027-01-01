package app.meinplayer.v4

import android.content.Intent
import android.media.AudioManager
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasStateDescription
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.width
import androidx.compose.ui.unit.height
import androidx.window.layout.FoldingFeature
import androidx.window.layout.WindowLayoutInfo
import androidx.window.testing.layout.FoldingFeature
import androidx.window.testing.layout.WindowLayoutInfoPublisherRule
import app.meinplayer.AppRobot
import app.meinplayer.core.Episode
import app.meinplayer.playback.PlayState
import app.meinplayer.playback.Playable
import app.meinplayer.playback.PlaybackController
import app.meinplayer.playback.Status
import app.meinplayer.ui.Rebuilds
import app.meinplayer.ui.withSeasons
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config


/** Der Player für zwei Daumen: links umschalten und springen, rechts abspielen, über dem Scharnier nichts. */
@Config(sdk = [35], qualifiers = INSIDE)
class ThumbsTest : AppRobot() {
    @get:Rule(order = -1) val hinge = WindowLayoutInfoPublisherRule()
    private val library get() = graph.repository.library.value!!

    @Suppress("UNCHECKED_CAST")
    private val state get() = PlaybackController::class.java.getDeclaredField("_state").apply { isAccessible = true }.get(graph.player) as MutableStateFlow<PlayState>

    private fun bend(state: FoldingFeature.State, way: FoldingFeature.Orientation) {
        hinge.overrideWindowLayoutInfo(WindowLayoutInfo(listOf(FoldingFeature(ui.activity, state = state, orientation = way)))); ui.waitForIdle()
    }
    private fun flat() = bend(FoldingFeature.State.FLAT, FoldingFeature.Orientation.VERTICAL)
    private fun table() { needsHinge(); bend(FoldingFeature.State.HALF_OPENED, FoldingFeature.Orientation.HORIZONTAL) }

    private fun show(s: PlayState) { ui.runOnUiThread { graph.player.expanded.value = true; state.value = s }; ui.waitForIdle() }
    private fun live(status: Status = Status.PAUSED, notice: String? = null) = show(library.channels[0].let { PlayState(Playable.Live(it, it.variants[0], library.channels), status, notice = notice) })
    private fun film(status: Status = Status.PAUSED, notice: String? = null) = show(PlayState(Playable.Film(library.movieById.getValue(1)), status, positionMs = 1_260_000, durationMs = 5_220_000, notice = notice))
    private fun episode(series: Int = 1, at: Int = 1): Playable.Show {
        val all = kotlinx.coroutines.runBlocking { graph.repository.seriesDetails(series)!!.episodes }
        return Playable.Show(library.seriesById.getValue(series), all[at], all)
    }
    /** Unter dem Player liegt noch die kleine Leiste mit gleichen Knöpfen. Sie ist nicht zu sehen. */
    private fun node(description: String) = ui.onAllNodesWithContentDescription(description).let { all -> all[all.fetchSemanticsNodes().indexOfFirst { it.layoutInfo.isPlaced }.coerceAtLeast(0)] }
    private fun bounds(description: String) = node(description).getBoundsInRoot()
    private fun shown(description: String) = ui.onAllNodesWithContentDescription(description).fetchSemanticsNodes().isNotEmpty()

    /** Kein Knopf liegt auf dem Scharnier, und alle sind gross genug. */
    private fun checkBar(left: List<String>, right: List<String>, seam: Boolean = true) {
        for ((names, side) in listOf(left to true, right to false)) names.zipWithNext().forEach { (a, b) -> assertTrue("$a vor $b", bounds(a).left < bounds(b).left) }
        for (name in left + right) bounds(name).let {
            assertTrue("$name ist zu klein: $it", it.width >= 48.dp && it.height >= 48.dp)
            if (seam) assertTrue("$name liegt auf dem Scharnier: $it", if (name in left) it.right < SEAM.dp else it.left > SEAM.dp)
        }
        (left + right).map(::bounds).zipWithNext { a, b -> assertTrue("$a überlappt $b", a.right <= b.left) }
        assertTrue(bounds(left.first()).left < 40.dp); assertTrue(bounds(right.last()).right > (WIDTH - 40).dp)
    }

    @Test fun eachThumbHasItsSide() {
        login(); flat()
        live()
        waitFor("Danach"); shot("90-daumen-live")
        val rest = listOf("Ton und Untertitel", "Qualität", "Bildformat", "Schlummer-Timer", "Bildschirm sperren", "Abspielen")
        checkBar(listOf("Voriger Sender", "Nächster Sender", "Ganzer Bildschirm", "Zu Favoriten hinzufügen"), rest)
        for (word in listOf("Voriger", "Nächster", "Vollbild", "Merken", "Ton", "Qualität", "Format", "Timer", "Sperren")) ui.onNodeWithText(word).assertIsDisplayed()
        ui.onAllNodesWithText("Drehen").assertCountEquals(0)
        node("Zu Favoriten hinzufügen").performClick(); ui.waitForIdle()
        ui.onNodeWithText("Gemerkt").assertIsDisplayed()
        ui.onNodeWithContentDescription("Ganzer Bildschirm").performClick(); ui.waitForIdle(); shot("91-daumen-live-ganz")
        // Das Bild liegt in der Mitte und bleibt frei.
        assertTrue(bounds("Senderliste").top >= 681.dp)
        ui.onNodeWithContentDescription("Senderliste").performClick(); ui.waitForIdle()
        assertTrue(shown("Ganzer Bildschirm"))

        film(); shot("92-daumen-film")
        checkBar(listOf("10 Sekunden zurück", "10 Sekunden vor", "Mehr darunter zeigen"), rest - "Qualität")
        // Die Zeit steht gleich über der Leiste und ist gut zu treffen.
        val seek = ui.onNodeWithContentDescription("Position")
        assertTrue(seek.fetchSemanticsNode().let { with(it.layoutInfo.density) { it.touchBoundsInRoot.height.toDp() } } >= 47.5.dp)
        assertTrue(seek.getBoundsInRoot().bottom <= bounds("Abspielen").top)
        seek.assert(hasStateDescription("21:00 von 1:27:00"))

        val show = episode()
        show(PlayState(show, Status.PAUSED, positionMs = 600_000, durationMs = 3_060_000)); shot("93-daumen-folge")
        checkBar(listOf("Vorige Folge", "10 Sekunden zurück", "10 Sekunden vor", "Nächste Folge", "Folgen darunter zeigen"), rest - "Qualität")
        ui.onNodeWithContentDescription("Folgen darunter zeigen").performClick(); ui.waitForIdle(); shot("94-daumen-folge-liste")
    }

    @Test fun draggingShowsTheTime() {
        login(); flat(); film()
        ui.onAllNodesWithTag("Vorschau").assertCountEquals(0)
        val seek = ui.onNodeWithContentDescription("Position")
        seek.performTouchInput { down(centerLeft + androidx.compose.ui.geometry.Offset(width * 0.24f, 0f)); moveTo(center); moveTo(center + androidx.compose.ui.geometry.Offset(width * 0.2f, 0f)) }
        ui.waitForIdle(); shot("95-daumen-ziehen")
        ui.onNodeWithTag("Vorschau").getBoundsInRoot().let { assertTrue("$it", it.bottom <= seek.getBoundsInRoot().bottom) }
        assertEquals("Erst beim Loslassen wird gesprungen", 1_260_000, state.value.positionMs)
        seek.performTouchInput { up() }; ui.waitForIdle()
        ui.onAllNodesWithTag("Vorschau").assertCountEquals(0)
    }

    @Test fun bigLettersKeepTheIcons() {
        RuntimeEnvironment.setFontScale(1.5f)
        ui.activityRule.scenario.recreate()
        login(); flat(); live(); shot("96-gross-live")
        // Neben dem Scharnier fehlt der Platz für die Wörter, ein Tablet hat ihn auch bei grosser Schrift.
        onHinge { ui.onAllNodesWithText("Sperren").assertCountEquals(0) }
        if (!app.meinplayer.BuildConfig.HINGE) for (word in listOf("Ton", "Qualität", "Format", "Timer", "Sperren")) ui.onNodeWithText(word).assertIsDisplayed()
        checkBar(listOf("Voriger Sender", "Nächster Sender", "Ganzer Bildschirm"), listOf("Ton und Untertitel", "Qualität", "Bildformat", "Schlummer-Timer", "Bildschirm sperren", "Abspielen"), seam = app.meinplayer.BuildConfig.HINGE)
        film(); ui.onNodeWithContentDescription("Mehr darunter zeigen").performClick(); waitFor("Blutsbrüder"); shot("97-gross-film")
        onHinge { table(); shot("98-gross-tisch-film"); live(); shot("99-gross-tisch-live") }
    }

    @Test fun filmFillsTheSpaceBelow() {
        login(); flat(); film()
        ui.onNodeWithContentDescription("Mehr darunter zeigen").performClick(); waitFor("Blutsbrüder"); shot("100-film-mehr")
        for (text in listOf("Komödie, Western", "Michael Herbig, Christian Tramitz, Sky du Mont", "Mit", "Regie")) ui.onNodeWithText(text).assertIsDisplayed()
        val left = ui.onNodeWithText("Von vorn").getBoundsInRoot(); val right = ui.onNodeWithText("Merken").getBoundsInRoot()
        assertTrue(left.right < SEAM.dp && right.left > SEAM.dp && left.top > 780.dp)
        ui.onNodeWithText("Merken").performClick(); ui.waitForIdle()
        ui.onNodeWithText("Gemerkt").assertIsDisplayed()
        assertTrue(app.meinplayer.data.Keys.movie(1) in graph.user.data.value.favorites)
        val c = library.channels[0]
        show(PlayState(Playable.CatchUp(c, app.meinplayer.core.Program("Tatort: Borowski und das Meer", "Ein Toter am Strand.", System.currentTimeMillis() / 1000 - 90_000, System.currentTimeMillis() / 1000 - 86_400, "2026-01-30 20:00:00", true)), Status.PAUSED, positionMs = 60_000, durationMs = 3_600_000))
        if (!shown("Ganzer Bildschirm")) { ui.onNodeWithContentDescription("Mehr darunter zeigen").performClick(); ui.waitForIdle() }
        shot("101-rueckblick")
        ui.onNodeWithText("Jetzt live").performClick()
        until { (state.value.item as? Playable.Live)?.channel?.key == c.key }
    }

    /** Während der Film läuft, geht nur die Zeile mit der Zeit mit: über dem Bild, mit offener Fläche darunter und auf dem Tisch. */
    @Test fun onlyTheTimeMoves() {
        login(); flat()
        fun quiet(where: String) {
            ui.mainClock.autoAdvance = false; repeat(3) { ui.mainClock.advanceTimeByFrame() }
            val built = mutableMapOf<String, Int>(); Rebuilds.heard = { built.merge(it, 1, Int::plus) }
            repeat(6) { n ->
                ui.runOnUiThread { state.value = state.value.let { it.copy(positionMs = it.positionMs + 500) } }; repeat(2) { ui.mainClock.advanceTimeByFrame() }
                // Auf einem vollen Rechner kommt ein Schritt später an und fiele sonst mit dem nächsten zusammen.
                var more = 0; while ((built["Zeit"] ?: 0) <= n && more++ < 50) { Thread.sleep(20); ui.mainClock.advanceTimeByFrame() }
            }
            Rebuilds.heard = null; ui.mainClock.autoAdvance = true
            assertEquals(where, mapOf("Zeit" to 6), built)
        }
        // Die Leiste geht von selbst weg; auf einem vollen Rechner schon, bevor hier gemessen wird.
        fun bar() { if (!shown("Position")) ui.onNodeWithContentDescription("Video").performClick() }
        film(Status.PLAYING); bar(); quiet("Bild"); bar()
        ui.onNodeWithContentDescription("Mehr darunter zeigen").performClick(); waitFor("Blutsbrüder"); quiet("Fläche")
        onHinge { table(); quiet("Tisch") }
    }

    @Test fun everySeasonHasItsHeading() {
        fun e(s: Int, n: Int) = Episode(s * 100 + n, s, n, "F$n", null, null, null, "mkv")
        assertEquals(listOf(1, e(1, 1), e(1, 2), 2, e(2, 1), 0, e(0, 1)), withSeasons(listOf(e(1, 1), e(1, 2), e(2, 1), e(0, 1))))
        login(); flat()
        // Mitten in der neunten von vierzehn Staffeln
        val show = episode(6, 33)
        show(PlayState(show, Status.PAUSED, positionMs = 600_000, durationMs = 3_060_000))
        ui.onNodeWithContentDescription("Folgen darunter zeigen").performClick(); ui.waitForIdle(); shot("102-staffeln")
        ui.onNodeWithText("Staffel 9").assertIsDisplayed()
        ui.onAllNodesWithText("2. ${show.episode.title}").onFirst().assertIsDisplayed()
        // Sie steht gleich darunter, und davor schaut keine halbe Folge hervor.
        assertTrue(ui.onAllNodesWithText("2. ${show.episode.title}").onFirst().getBoundsInRoot().top - ui.onNodeWithText("Staffel 9").getBoundsInRoot().bottom < 40.dp)
        // Die erste Folge einer Staffel steht gleich unter ihrer Überschrift.
        show(PlayState(show.copy(episode = show.episodes[52]), Status.PAUSED, durationMs = 3_060_000)); ui.waitForIdle()
        val heading = ui.onNodeWithText("Staffel 14").getBoundsInRoot()
        assertTrue("$heading", heading.top >= (WIDTH * 9 / 16 - 9).dp)
        ui.onAllNodesWithText("Staffel 9").assertCountEquals(0)
    }

    @Test fun deskHasHeartAndVolume() {
        login(); table(); live(); waitFor("Danach"); shot("103-tisch-live")
        val audio = ui.activity.getSystemService(AudioManager::class.java)
        val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        val slider = ui.onNodeWithContentDescription("Lautstärke")
        slider.assertIsDisplayed()
        slider.performSemanticsAction(SemanticsActions.SetProgress) { it(1f) }; ui.waitForIdle()
        assertEquals(max, audio.getStreamVolume(AudioManager.STREAM_MUSIC))
        // Die Tasten am Rand
        ui.runOnUiThread { audio.setStreamVolume(AudioManager.STREAM_MUSIC, 0, 0); ui.activity.sendBroadcast(Intent("android.media.VOLUME_CHANGED_ACTION")) }
        ui.waitForIdle()
        slider.assert(hasStateDescription("0 %"))
        node("Zu Favoriten hinzufügen").performClick(); ui.waitForIdle()
        assertTrue(app.meinplayer.data.Keys.live(library.channels[0].key) in graph.user.data.value.favorites)
        val small = bounds("Pause".takeIf(::shown) ?: "Abspielen").width
        film(); shot("104-tisch-film")
        val big = bounds("Pause".takeIf(::shown) ?: "Abspielen").width
        assertTrue("$small -> $big", big > small)
        ui.onNodeWithContentDescription("Schlummer-Timer").assertIsDisplayed()
    }

    private fun announced(): SemanticsNodeInteraction = ui.onNodeWithText(PlaybackController.OFFLINE).assertIsDisplayed().assert(SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, LiveRegionMode.Polite))

    @Test fun waitingStaysCalmAndIsRead() {
        login(); flat(); live(Status.LOADING, PlaybackController.OFFLINE); waitFor("Danach"); shot("105-warten-live")
        announced()
        film(Status.LOADING, PlaybackController.OFFLINE); shot("106-warten-film"); announced()
        // Auch ohne Knöpfe bleibt stehen, worauf man wartet.
        ui.onNodeWithContentDescription("Video").performClick(); ui.mainClock.advanceTimeBy(6_000); ui.waitForIdle(); shot("107-warten-ohne-knoepfe")
        assertTrue(!shown("Schließen")); announced(); assertTrue(ui.onAllNodesWithText("Der Schuh des Manitu").let { all -> all.fetchSemanticsNodes().any { it.layoutInfo.isPlaced && it.boundsInRoot.height > 0 } })
        onHinge { table(); shot("108-warten-tisch"); announced() }
    }

    @Test @Config(qualifiers = OUTSIDE) fun outsideKeepsTheMiddle() {
        login(); live(); waitFor("ZDF"); shot("110-aussen-live")
        fun middle(name: String, at: Dp = (NARROW / 2f).dp) = bounds(name).let { assertEquals(at.value, (it.left + it.right).value / 2, 2f) }
        middle("Abspielen"); ui.onNodeWithText("Sperren").assertIsDisplayed(); ui.onNodeWithText("Drehen").assertIsDisplayed()
        // Nichts liegt übereinander: Die Werkzeuge stehen unter dem Bild.
        assertTrue(bounds("Bildformat").top >= bounds("Video").bottom)
        film(); shot("111-aussen-film"); middle("Abspielen")
        ui.onNodeWithContentDescription("Mehr darunter zeigen").performClick(); waitFor("Blutsbrüder"); shot("112-aussen-film-mehr")
        assertTrue("Der grosse Knopf berührt das Bedienfeld", bounds("Position").top >= bounds("Abspielen").bottom + 8.dp)
        val show = episode()
        show(PlayState(show, Status.PAUSED, positionMs = 600_000, durationMs = 3_060_000)); shot("113-aussen-folge")
        ui.onNodeWithText("Staffel 1").assertIsDisplayed()
        live(Status.LOADING, PlaybackController.OFFLINE); shot("114-aussen-warten"); announced()
        assertTrue(ui.onNodeWithText(PlaybackController.OFFLINE).getBoundsInRoot().top >= bounds("Video").bottom)
        ui.onNodeWithContentDescription("Ganzer Bildschirm").performClick(); ui.waitForIdle(); shot("115-aussen-warten-ganz"); announced()
        show(state.value.copy(status = Status.ERROR, notice = null, error = "Kein Internet. Prüfe die Verbindung und versuche es erneut.")); shot("116-aussen-fehler")
    }

    @Test @Config(qualifiers = OUTSIDE) fun outsideWithBigLetters() {
        RuntimeEnvironment.setFontScale(1.5f)
        ui.activityRule.scenario.recreate()
        login(); live(Status.LOADING, PlaybackController.OFFLINE); shot("117-aussen-gross-live"); announced()
        film(); shot("118-aussen-gross-film")
    }

    @Test @Config(qualifiers = ACROSS) fun outsideAcross() {
        login(); live(); shot("119-aussen-quer-live"); ui.onNodeWithText("Sender").assertIsDisplayed()
        film(); shot("120-aussen-quer-film")
        assertTrue(bounds("Position").top >= bounds("Abspielen").bottom)
    }

    /** Bilder für das Auge: was selten vorkommt, aber auch stimmen muss. */
    @Test fun rareMoments() {
        login(); onHinge { table() }
        val show = episode(6, 33)
        show(PlayState(show, Status.PAUSED, positionMs = 600_000, durationMs = 3_060_000)); shot("121-tisch-folge")
        show(PlayState(show, Status.ERROR, error = "Dieser Titel lässt sich gerade nicht abspielen. Vielleicht geht es später wieder.")); shot("122-tisch-fehler")
        flat(); shot("123-fehler-innen")
        show(PlayState(show.copy(episode = show.episodes.last()), Status.ENDED, positionMs = 3_060_000, durationMs = 3_060_000)); shot("124-zu-ende")
        live(); ui.runOnUiThread { graph.player.setSleepTimer(30) }; ui.waitForIdle(); shot("125-timer-an")
        node("Schlummer-Timer").assert(hasStateDescription("Eingeschaltet"))
        ui.runOnUiThread { graph.player.setSleepTimer(null) }; ui.waitForIdle()
        assertTrue(!node("Schlummer-Timer").fetchSemanticsNode().config.contains(SemanticsProperties.StateDescription))
        val long = library.channels[0].copy(name = "Norddeutscher Rundfunk Mecklenburg-Vorpommern Regionalfernsehen International")
        show(PlayState(Playable.Live(long, long.variants[0], listOf(long)), Status.PAUSED)); waitFor("Danach"); shot("126-ein-sender-langer-name")
        // Ohne Liste bleibt keine Hälfte leer.
        assertTrue(ui.onAllNodesWithText("Nachrichten des Tages", substring = true).onLast().getBoundsInRoot().right < SEAM.dp && ui.onAllNodesWithText("Danach").onLast().getBoundsInRoot().left > SEAM.dp)
    }

    @Test @Config(qualifiers = OUTSIDE) fun outsideErrorFits() {
        login(); live()
        show(state.value.copy(status = Status.ERROR, error = "Kein Internet. Prüfe die Verbindung und versuche es erneut.")); shot("127-aussen-fehler-liste")
        val back = bounds("Schließen"); val retry = ui.onNodeWithText("Nochmal versuchen").getBoundsInRoot()
        assertTrue("$retry", retry.top >= back.bottom && retry.bottom <= bounds("Video").bottom && retry.height >= 40.dp)
    }

    @Test @Config(qualifiers = OUTSIDE) fun outsideErrorFitsWithBigLetters() {
        RuntimeEnvironment.setFontScale(1.5f); ui.activityRule.scenario.recreate()
        login(); live()
        show(state.value.copy(status = Status.ERROR, error = "Kein Internet. Prüfe die Verbindung und versuche es erneut.")); shot("128-aussen-gross-fehler")
        assertTrue(ui.onNodeWithText("Kein Internet", substring = true).getBoundsInRoot().top >= bounds("Schließen").bottom - 8.dp)
        ui.onNodeWithText("Nochmal versuchen").getBoundsInRoot().let { assertTrue("$it", it.height >= 40.dp && it.bottom <= bounds("Video").bottom) }
        film(); ui.onNodeWithContentDescription("Mehr darunter zeigen").performClick(); waitFor("Blutsbrüder"); shot("129-aussen-gross-film-mehr")
    }

    /** Kommt ein Hinweis, während man tippt, darf kein Knopf wegrutschen. */
    @Test @Config(qualifiers = OUTSIDE) fun noticeMovesNothing() {
        login(); live(); val before = bounds("Bildformat")
        live(Status.LOADING, PlaybackController.OFFLINE); announced()
        assertEquals(before, bounds("Bildformat"))
        film(Status.LOADING, PlaybackController.OFFLINE)
        ui.onNodeWithContentDescription("Mehr darunter zeigen").performClick(); waitFor("Blutsbrüder"); shot("130-aussen-film-warten"); announced()
        assertTrue(ui.onNodeWithText(PlaybackController.OFFLINE).getBoundsInRoot().bottom <= ui.onNodeWithText("Von vorn").getBoundsInRoot().top)
        // Angehalten wartet niemand mehr.
        film(Status.PAUSED, PlaybackController.OFFLINE); ui.onAllNodesWithText(PlaybackController.OFFLINE).assertCountEquals(0)
    }

    /** „Von vorn“ heisst: Er läuft, auch wenn er gerade steht oder noch gar nicht geladen ist. */
    @Test fun fromTheStartAlwaysPlays() {
        login(); flat(); film()
        ui.onNodeWithContentDescription("Mehr darunter zeigen").performClick(); waitFor("Von vorn")
        ui.onNodeWithText("Von vorn").performClick(); ui.waitForIdle()
        assertTrue("${state.value}", state.value.status != Status.PAUSED && state.value.positionMs == 0L)
        show(PlayState(Playable.Film(library.movieById.getValue(1)), Status.ERROR, positionMs = 1_260_000, error = "Weg"))
        ui.onNodeWithText("Von vorn").performClick(); ui.waitForIdle()
        assertTrue("${state.value}", state.value.error != "Weg" && state.value.positionMs == 0L)
    }

    @Test @Config(qualifiers = "w740dp-h883dp-390dpi") fun narrowerWindow() {
        login(); live(); waitFor("Danach"); shot("131-schmaler-live")
        val show = episode(); show(PlayState(show, Status.PAUSED, positionMs = 600_000, durationMs = 3_060_000)); shot("132-schmaler-folge")
        for (name in listOf("Vorige Folge", "10 Sekunden zurück", "Nächste Folge", "Folgen darunter zeigen", "Ton und Untertitel", "Bildschirm sperren")) assertTrue(name, bounds(name).width >= 48.dp)
    }

    @Test fun castingNoticeIsRead() {
        login(); flat()
        val all = library.channels
        ui.runOnUiThread { graph.player.expanded.value = true; cast.connect(); graph.player.playLive(all[0], all); cast.state.value = app.meinplayer.playback.CastState(Status.LOADING, 0, 0, notice = PlaybackController.OFFLINE) }
        waitFor("Läuft auf"); shot("133-uebertragen-warten"); announced()
    }

    /** Zuklappen und wieder auf: Was offen war, bleibt offen, und gesperrt bleibt gesperrt. */
    @Test fun foldingForgetsNothing() {
        login(); flat(); film()
        ui.onNodeWithContentDescription("Mehr darunter zeigen").performClick(); waitFor("Blutsbrüder")
        fun turn(to: String) { ui.runOnUiThread { RuntimeEnvironment.setQualifiers(to); ui.activity.onConfigurationChanged(ui.activity.resources.configuration) }; ui.waitForIdle() }
        turn(OUTSIDE); assertTrue(shown("Ganzer Bildschirm")); waitFor("Blutsbrüder")
        turn(INSIDE); flat(); assertTrue(shown("Ganzer Bildschirm")); waitFor("Blutsbrüder")
        node("Bildschirm sperren").performClick(); ui.waitForIdle()
        turn(OUTSIDE); ui.onNodeWithText("Entsperren").assertIsDisplayed(); assertTrue(!shown("Bildformat"))
        turn(INSIDE); flat(); ui.onNodeWithText("Entsperren").performClick(); ui.waitForIdle()
        assertTrue(shown("Bildschirm sperren") && shown("Ganzer Bildschirm"))
    }
}
