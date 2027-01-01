package app.meinplayer.v4

import android.app.PictureInPictureParams
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.view.SurfaceView
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelProvider
import androidx.media3.ui.PlayerView
import androidx.window.layout.FoldingFeature
import androidx.window.layout.WindowLayoutInfo
import androidx.window.testing.layout.FoldingFeature
import androidx.window.testing.layout.WindowLayoutInfoPublisherRule
import app.meinplayer.GADGET
import app.meinplayer.AppRobot
import app.meinplayer.data.Keys
import app.meinplayer.playback.PlayState
import app.meinplayer.playback.Playable
import app.meinplayer.playback.PlaybackController
import app.meinplayer.playback.Status
import app.meinplayer.ui.Corner
import app.meinplayer.ui.DockSpot
import app.meinplayer.ui.NavViewModel
import app.meinplayer.ui.Rebuilds
import app.meinplayer.ui.Screen
import app.meinplayer.ui.Tab
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config


/** Zurück beendet nichts mehr: Das Bild wird klein und läuft weiter, während man in der App stöbert. */
@Config(sdk = [35], qualifiers = INSIDE)
class DockTest : AppRobot() {
    @get:Rule(order = -1) val hinge = WindowLayoutInfoPublisherRule()
    private val library get() = graph.repository.library.value!!
    private val nav get() = ViewModelProvider(ui.activity)[NavViewModel::class.java]
    private val player get() = graph.player

    /** Hier gibt es kein echtes Video. Darum schreibt der Test selbst, was sonst der Player meldet. */
    @Suppress("UNCHECKED_CAST")
    private val state get() = PlaybackController::class.java.getDeclaredField("_state").apply { isAccessible = true }.get(player) as MutableStateFlow<PlayState>

    private fun bend(state: FoldingFeature.State, way: FoldingFeature.Orientation) {
        hinge.overrideWindowLayoutInfo(WindowLayoutInfo(listOf(FoldingFeature(ui.activity, state = state, orientation = way)))); ui.waitForIdle()
    }
    private fun flat() = bend(FoldingFeature.State.FLAT, FoldingFeature.Orientation.VERTICAL)
    private fun table() { needsHinge(); bend(FoldingFeature.State.HALF_OPENED, FoldingFeature.Orientation.HORIZONTAL) }
    private fun turn(to: String) {
        if (to == OUTSIDE) hinge.overrideWindowLayoutInfo(WindowLayoutInfo(emptyList()))
        ui.runOnUiThread { RuntimeEnvironment.setQualifiers(to); ui.activity.onConfigurationChanged(ui.activity.resources.configuration); ui.activity.window.decorView.dispatchConfigurationChanged(ui.activity.resources.configuration) }
        ui.waitForIdle()
    }

    private fun show(s: PlayState) { ui.runOnUiThread { player.expanded.value = true; state.value = s }; ui.waitForIdle() }
    private fun change(to: (PlayState) -> PlayState) { ui.runOnUiThread { state.value = to(state.value) }; ui.waitForIdle() }
    private fun live(n: Int = 0, status: Status = Status.PLAYING) = show(library.channels[n].let { PlayState(Playable.Live(it, it.variants[0], library.channels), status) })
    private fun film(status: Status = Status.PLAYING) = show(PlayState(Playable.Film(library.movieById.getValue(1)), status, positionMs = 1_260_000, durationMs = 5_220_000))
    private fun back() { ui.runOnUiThread { ui.activity.onBackPressedDispatcher.onBackPressed() }; ui.waitForIdle() }

    /** Der echte Player findet hier kein Video und meldet das irgendwann. Damit das nicht genau vor „Zurück“ geschieht, kommt beides in einem Zug. */
    private fun backWhilePlaying() {
        // Der Stream wird oft schon geholt, bevor der Player überhaupt gezeichnet ist. Erst dann hört er auf „Zurück“.
        ui.waitForIdle()
        ui.runOnUiThread { state.value = state.value.copy(status = Status.PLAYING, notice = null, error = null); ui.activity.onBackPressedDispatcher.onBackPressed() }; ui.waitForIdle()
    }

    private fun shown(description: String) = ui.onAllNodesWithContentDescription(description, substring = true).fetchSemanticsNodes().any { it.layoutInfo.isPlaced && it.boundsInRoot.height > 0 }
    private fun picture() = ui.onNodeWithContentDescription("Kleines Bild", substring = true)
    private fun picturePlace() = picture().getBoundsInRoot()
    private fun button(name: String) = ui.onAllNodesWithContentDescription(name).onLast()
    /** So weit reicht ein Knopf für den Finger. */
    private fun reach(name: String) = button(name).fetchSemanticsNode().let { n -> with(n.layoutInfo.density) { n.touchBoundsInRoot.let { DpRect(it.left.toDp(), it.top.toDp(), it.right.toDp(), it.bottom.toDp()) } } }
    /** Das ganze kleine Fenster: das Bild und die Zeile mit den Knöpfen. */
    private fun window(): DpRect { val p = picturePlace(); val x = button("Beenden").getBoundsInRoot(); return DpRect(minOf(p.left, x.left), minOf(p.top, x.top), maxOf(p.right, x.right), maxOf(p.bottom, x.bottom)) }
    private fun DpRect.meets(o: DpRect) = left < o.right && o.left < right && top < o.bottom && o.top < bottom

    private fun views(v: View = ui.activity.window.decorView): List<View> = listOf(v) + ((v as? ViewGroup)?.let { g -> (0 until g.childCount).flatMap { views(g.getChildAt(it)) } } ?: emptyList())
    private fun screens() = views().filterIsInstance<PlayerView>()
    private fun lives() = server.requests.count { it.startsWith("/live/") }

    /** Das Wichtigste: ein Player, eine Fläche, ein Stream. */
    @Test fun onePictureThroughout() {
        login(); flat(); server.videoCode = 503
        ui.runOnUiThread { player.playLive(library.channels[0], library.channels) }
        until { lives() > 0 }
        ui.runOnUiThread { state.value = state.value.copy(status = Status.PLAYING, notice = null) }; ui.waitForIdle()
        val engine = player.local.value; val view = screens().single(); val surface = view.videoSurfaceView; val home = view.parent
        val changes = mutableListOf<String>()
        (surface as SurfaceView).addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) { changes += "an" }
            override fun onViewDetachedFromWindow(v: View) { changes += "ab" }
        })
        fun same(where: String) {
            assertNotNull(engine); assertSame(where, engine, player.local.value); assertSame(where, view, screens().single())
            assertSame(where, surface, view.videoSurfaceView); assertSame(where, home, view.parent); assertSame(where, engine, view.player)
            assertEquals(where, emptyList<String>(), changes); assertEquals(where, 1, engine!!.mediaItemCount)
        }
        backWhilePlaying(); assertTrue(player.docked.value && !player.expanded.value); same("klein")
        assertEquals("Es bleibt dieselbe Sendung", "daserste", (state.value.item as Playable.Live).channel.key)
        turn(OUTSIDE); same("zugeklappt"); turn(INSIDE); flat(); same("wieder offen"); onHinge { table(); same("aufgestellt"); flat() }
        picture().performClick(); ui.waitForIdle(); assertTrue(player.expanded.value); same("gross")
        backWhilePlaying(); same("nochmals klein")
        // Genau dieser Sender noch einmal gewählt: Er wird gross, ohne neu zu laden.
        val served = lives()
        ui.runOnUiThread { state.value = state.value.copy(status = Status.PLAYING, notice = null, error = null); player.playLive(library.channels[0], library.channels); assertEquals(Status.PLAYING, state.value.status) }; ui.waitForIdle()
        assertTrue(player.expanded.value); same("dasselbe gewählt"); assertTrue(lives() <= served + 1)
        backWhilePlaying(); button("Beenden").performClick(); ui.waitForIdle()
        assertNull(player.local.value); assertNull(state.value.item); assertTrue(!player.docked.value); assertTrue(screens().isEmpty())
        val before = lives()
        repeat(50) { shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(100)) }
        assertEquals("Beendet ist beendet", before, lives())
    }

    @Test fun smallPictureLeavesEverythingReachable() {
        login(); flat(); tap("Live-TV"); waitFor("Live ansehen"); live(2); back(); shot("150-klein-live")
        assertEquals(300f, picturePlace().width.value, 1f); assertEquals(169f, picturePlace().height.value, 1.5f)
        assertTrue(window().right > (WIDTH - 52).dp && window().bottom > (HEIGHT - 83).dp)
        for (name in listOf("Pause", "Beenden")) reach(name).let { assertTrue("$name $it", it.width >= 47.5.dp && it.height >= 47.5.dp) }
        for (corner in Corner.entries) {
            ui.runOnUiThread { graph.dockSpot.move(corner) }; ui.waitForIdle(); shot("151-klein-${corner.name.lowercase()}")
            val at = window()
            assertEquals("$corner", corner.left, at.left < SEAM.dp); assertEquals("$corner", corner.top, at.top < (HEIGHT / 2 - 41).dp)
            assertTrue("$corner lässt die Leiste frei: $at", at.left >= 96.dp)
            assertTrue("$corner über dem Knopf", !at.meets(ui.onNodeWithText("Live ansehen").getBoundsInRoot()))
            assertTrue("$corner über dem Umschalter", !at.meets(ui.onNodeWithText("Jetzt").getBoundsInRoot()))
            // Die letzte Zeile lässt sich immer hervorholen.
            val list = ui.onAllNodes(hasScrollToNodeAction()).let { all -> all[all.fetchSemanticsNodes().let { n -> n.indices.maxBy { i -> if (n[i].layoutInfo.isPlaced && n[i].boundsInRoot.left < 400) n[i].boundsInRoot.height else 0f } }] }
            repeat(8) { list.performTouchInput { swipe(center, center - Offset(0f, height * 0.4f), 200) }; ui.waitForIdle() }
            val last = ui.onAllNodesWithText(library.channels.last().name).onLast().getBoundsInRoot()
            assertTrue("$corner über der letzten Zeile: $last", !at.meets(last) && last.bottom < HEIGHT.dp)
        }
        ui.runOnUiThread { graph.dockSpot.move(Corner.TOP_RIGHT) }
        tap("Filme"); tap("Lola rennt"); waitFor("Abspielen"); shot("152-klein-film-oben")
        assertTrue(!window().meets(ui.onNodeWithText("Abspielen").getBoundsInRoot()))
        ui.runOnUiThread { graph.dockSpot.move(Corner.BOTTOM_RIGHT) }; ui.waitForIdle(); shot("153-klein-film")
        assertTrue(!window().meets(ui.onNodeWithText("Abspielen").getBoundsInRoot()))
        tap("Start"); ui.waitForIdle(); shot("154-klein-start")
        ui.onNodeWithContentDescription("Profil wechseln").performClick(); waitFor("Wer schaut?"); tap("Einstellungen"); waitFor("Aktiv"); shot("155-klein-einstellungen")
    }

    @Test fun draggedIntoACornerItStaysThere() {
        login(); flat(); live(); back()
        fun drag(by: Offset) { picture().performTouchInput { down(center); repeat(10) { moveBy(by / 10f) }; advanceEventTime(400); up() }; ui.waitForIdle() }
        val step = with(ui.density) { Offset(-300.dp.toPx(), 0f) }
        drag(step); assertEquals(Corner.BOTTOM_LEFT, graph.dockSpot.corner); assertTrue(picturePlace().left < 120.dp)
        assertTrue("Ziehen macht nicht gross", !player.expanded.value)
        drag(with(ui.density) { Offset(40.dp.toPx(), -20.dp.toPx()) }); assertEquals("Ein kleiner Ruck federt zurück", Corner.BOTTOM_LEFT, graph.dockSpot.corner)
        assertEquals(108f, picturePlace().left.value, 1f)
        drag(with(ui.density) { Offset(0f, -(HEIGHT * 0.57f).dp.toPx()) }); assertEquals(Corner.TOP_LEFT, graph.dockSpot.corner)
        assertEquals("Auch nach einem Neustart", Corner.TOP_LEFT, DockSpot(ui.activity).corner)
        // Ohne Ziehen geht es auch.
        val actions = picture().fetchSemanticsNode().config[SemanticsActions.CustomActions]
        assertEquals(listOf("Nach oben rechts schieben", "Nach unten links schieben", "Nach unten rechts schieben"), actions.map { it.label })
        ui.runOnUiThread { actions.last().action() }; ui.waitForIdle()
        assertEquals(Corner.BOTTOM_RIGHT, graph.dockSpot.corner); assertTrue(picturePlace().left > (SEAM + 60).dp)
    }

    @Test fun backGoesFromBigToSmallToHome() {
        login(); flat(); tap("Filme"); tap("Lola rennt"); waitFor("Abspielen"); film()
        assertEquals("Gross gehört der Bildschirm dem Bild", true, ui.onAllNodesWithText("Lola rennt").fetchSemanticsNodes().none { it.layoutInfo.isPlaced && it.boundsInWindow.height > 0 })
        back(); assertTrue(player.docked.value && !player.expanded.value); assertEquals(1, nav.stack.size)
        ui.onNodeWithText("Abspielen").assertIsDisplayed()
        back(); assertTrue(nav.stack.isEmpty()); assertEquals(Tab.MOVIES, nav.tab)
        back(); assertEquals(Tab.HOME, nav.tab); assertTrue(player.docked.value); assertEquals(Status.PLAYING, state.value.status)
        // Wieder gross kommt zuerst der Player dran, auch wenn inzwischen eine Seite offen ist.
        ui.runOnUiThread { nav.open(Screen.Settings) }; ui.waitForIdle()
        picture().performClick(); ui.waitForIdle(); assertTrue(player.expanded.value)
        ui.onNodeWithContentDescription("Bildschirm sperren").performClick(); ui.waitForIdle()
        back(); assertTrue("Gesperrt bleibt gesperrt", player.expanded.value); ui.onNodeWithText("Entsperren").performClick(); ui.waitForIdle()
        back(); assertTrue(player.docked.value); assertEquals(1, nav.stack.size)
    }

    private fun setPip() = shadowOf(ui.activity.packageManager).setSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE, true)
    private fun params() = (ui.activity.javaClass.getDeclaredMethod("pipParams").apply { isAccessible = true }.invoke(ui.activity) as PictureInPictureParams.Builder).build()

    @Test fun leavingTheAppTakesThePictureAlong() {
        login(); flat(); setPip(); live()
        val big = params().sourceRectHint!!
        assertEquals("So breit wie der Bildschirm", ui.activity.resources.displayMetrics.widthPixels.toFloat(), big.width().toFloat(), 2f); assertEquals("Ohne schwarze Balken", 16f / 9, big.width().toFloat() / big.height(), 0.02f)
        assertEquals(listOf("Voriger Sender", "Pause", "Nächster Sender"), params().let { p -> actions(p) })
        back()
        val small = params().sourceRectHint!!; val seen = picturePlace()
        with(ui.density) { assertEquals(seen.left.toPx(), small.left.toFloat(), 2f); assertEquals(seen.top.toPx(), small.top.toFloat(), 2f); assertEquals(seen.width.toPx(), small.width().toFloat(), 3f) }
        assertTrue(!ui.activity.isInPictureInPictureMode)
        back(); assertTrue("Auf der Startseite wird daraus das Bild im Bild von Android", ui.activity.isInPictureInPictureMode)
        assertEquals(Status.PLAYING, state.value.status)
        // Die Knöpfe darin
        fun press(what: String) { ui.activity.sendBroadcast(Intent("app.meinplayer.BILD_IM_BILD").setPackage(ui.activity.packageName).putExtra("was", what)); ui.waitForIdle() }
        press("vor"); assertEquals(library.channels[1].key, (state.value.item as Playable.Live).channel.key)
        press("zurueck"); assertEquals(library.channels[0].key, (state.value.item as Playable.Live).channel.key)
        press("pause"); assertEquals(Status.PAUSED, state.value.status)
        film(); assertEquals(listOf("10 Sekunden zurück", "Pause", "10 Sekunden vor"), actions(params()))
    }
    @Suppress("UNCHECKED_CAST")
    private fun actions(p: PictureInPictureParams) = (PictureInPictureParams::class.java.getMethod("getActions").invoke(p) as List<android.app.RemoteAction>).map { it.title.toString() }

    /** Im Fenster von Android steht nur das Bild, egal ob es vorher gross oder klein war. */
    @Test fun insideAndroidsWindowOnlyThePictureShows() {
        login(); flat(); live(); back()
        val view = screens().single()
        fun pip(on: Boolean) { ui.runOnUiThread { ui.activity.onPictureInPictureModeChanged(on, ui.activity.resources.configuration) }; ui.waitForIdle() }
        pip(true); assertTrue(!shown("Beenden") && !shown("Kleines Bild")); assertSame(view, screens().single()); assertTrue(view.width > ui.activity.resources.displayMetrics.widthPixels * 0.95f)
        pip(false); assertTrue(shown("Kleines Bild")); assertSame(view, screens().single())
    }

    @Test fun pagesWorkAsUsualBesideIt() {
        login(); flat(); live()
        assertEquals(ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED, ui.activity.requestedOrientation)
        back()
        val on = WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
        assertTrue("Der Bildschirm bleibt an", ui.activity.window.attributes.flags and on != 0)
        change { it.copy(status = Status.PAUSED) }; assertTrue(ui.activity.window.attributes.flags and on == 0)
        ui.onNodeWithText("Angehalten").assertIsDisplayed()
        // Ein anderer Sender geht gross auf.
        tap("Live-TV"); waitFor("Live ansehen"); tap("ZDF"); ui.waitForIdle(); ui.onNodeWithText("Live ansehen").performClick(); ui.waitForIdle()
        assertTrue(player.expanded.value); assertEquals("zdf", (state.value.item as Playable.Live).channel.key)
        backWhilePlaying()
        assertTrue(player.docked.value); ui.onNodeWithText("Live ansehen").assertIsDisplayed()
    }

    /** Neben dem kleinen Bild steht alles still, nur der Strich mit der Zeit geht. */
    @Test fun onlyTheTimeMoves() {
        login(); flat()
        fun measure(): Map<String, Int> {
            // Nach der Rückkehr rechnet die Startseite ihre Vorschläge einmal neu, und die Senderzeilen holen ihr Programm.
            val built = mutableMapOf<String, Int>()
            until { built.clear(); Rebuilds.heard = { built.merge(it, 1, Int::plus) }; android.os.SystemClock.sleep(300); ui.waitForIdle(); built.isEmpty() }
            ui.mainClock.autoAdvance = false; repeat(3) { ui.mainClock.advanceTimeByFrame() }
            built.clear()
            repeat(6) {
                val before = built.values.sum()
                ui.runOnUiThread { state.value = state.value.let { it.copy(positionMs = it.positionMs + 500) } }; repeat(2) { ui.mainClock.advanceTimeByFrame() }
                var more = 0; while (built.values.sum() == before && more++ < 10) { Thread.sleep(20); ui.mainClock.advanceTimeByFrame() }
            }
            Rebuilds.heard = null; ui.mainClock.autoAdvance = true
            return built
        }
        // Alle 30 Sekunden schauen die Seiten auf die Uhr, das darf einmal dazwischenkommen. Was an der laufenden Zeit hängt, käme bei jeder Messung.
        fun quiet(where: String, expected: Map<String, Int>) = generateSequence { measure() }.take(4).toList().let { all -> assertTrue("$where: $all", all.count { it == expected } >= 2) }
        film(); back(); quiet("Film", mapOf("Zeit" to 6))
        tap("Live-TV"); waitFor("Live ansehen"); quiet("Film neben der Senderliste", mapOf("Zeit" to 6))
        live(); back(); quiet("Sender", emptyMap())
    }

    @Test fun troubleIsReadableAndCanBeRetried() {
        login(); flat(); live(); back()
        change { it.copy(status = Status.LOADING, notice = PlaybackController.OFFLINE) }; shot("156-klein-warten"); ui.onNodeWithText(PlaybackController.OFFLINE).assertIsDisplayed()
        change { it.copy(status = Status.ERROR, notice = null, error = "Kein Internet. Prüfe die Verbindung und versuche es erneut.") }; shot("157-klein-fehler")
        ui.onNodeWithText("Kein Internet", substring = true).assertIsDisplayed()
        button("Nochmal versuchen").performClick(); ui.waitForIdle()
        assertTrue("${state.value}", state.value.status == Status.LOADING && !player.expanded.value && player.docked.value)
        // Gross mit einem Fehler gibt es nichts weiterzuschauen: Zurück räumt auf.
        ui.runOnUiThread { player.expanded.value = true }; change { it.copy(status = Status.ERROR, error = "Weg") }; back()
        assertNull(state.value.item)
    }

    @Test fun nextEpisodeStaysSmallAndTheEndSaysSo() {
        login(); flat()
        val all = kotlinx.coroutines.runBlocking { graph.repository.seriesDetails(1)!!.episodes }
        show(PlayState(Playable.Show(library.seriesById.getValue(1), all[0], all), Status.PLAYING, positionMs = 3_000_000, durationMs = 3_060_000)); back(); shot("158-klein-folge")
        fun ended() { ui.runOnUiThread { PlaybackController::class.java.getDeclaredMethod("ended").apply { isAccessible = true }.invoke(player) }; ui.waitForIdle() }
        ended(); assertEquals(all[1].id, (state.value.item as Playable.Show).episode.id); assertTrue(player.docked.value && !player.expanded.value)
        ui.runOnUiThread { player.stop() }
        film(); back(); ended(); shot("159-klein-ende")
        ui.onNodeWithText("Zu Ende").assertIsDisplayed(); assertTrue(shown("Nochmal ansehen"))
        button("Nochmal ansehen").performClick(); ui.waitForIdle(); assertEquals(0L, state.value.positionMs); assertTrue(!player.expanded.value)
    }

    @Test fun everythingThatEndsPlaybackEndsItSmallToo() {
        login(); flat()
        val all = library.channels
        fun gone(why: String) { ui.waitForIdle(); assertNull(why, state.value.item); assertTrue(why, !player.docked.value && !shown("Kleines Bild")) }
        live(); back(); ui.runOnUiThread { player.setSleepTimer(15) }
        shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofMinutes(16)); gone("Schlummer-Timer")
        live(); back()
        ui.runOnUiThread { val id = graph.user.addProfile("Mia", 1, true); graph.switchProfile(id) }; gone("Anderes Profil")
        // Was hier nicht freigegeben ist, läuft auch klein nicht.
        ui.runOnUiThread { player.playLive(all[2], all) }; ui.waitForIdle()
        assertEquals(Status.ERROR, state.value.status); back(); gone("Nicht freigegeben")
    }

    @Test fun castingKeepsItsOwnBar() {
        login(); flat(); live(); back()
        ui.runOnUiThread { cast.connect() }; ui.waitForIdle()
        until { cast.loads.isNotEmpty() }
        waitFor("Wohnzimmer TV"); assertTrue(!shown("Kleines Bild")); assertTrue(!player.docked.value); assertTrue(screens().isEmpty())
        ui.runOnUiThread { cast.drop(0) }; ui.waitForIdle()
        assertTrue("Danach wartet die Leiste, kein schwarzes Bild", !shown("Kleines Bild")); waitFor("Auf dem $GADGET weiterschauen")
    }

    @Test fun backgroundAndReturnKeepItSmall() {
        login(); flat(); server.videoCode = 503
        ui.runOnUiThread { player.playLive(library.channels[0], library.channels) }; until { lives() > 0 }; backWhilePlaying()
        ui.activityRule.scenario.moveToState(Lifecycle.State.CREATED); assertNull("Der Stream ist zu", player.local.value)
        val before = lives()
        ui.activityRule.scenario.moveToState(Lifecycle.State.RESUMED); until { lives() > before }
        assertTrue("${player.docked.value} ${player.expanded.value}", player.docked.value && !player.expanded.value)
        // Der Stream kommt schneller zurück, als die Seite wieder angeordnet ist.
        until { shown("Kleines Bild") }
    }

    @Test fun likeALaptop() {
        login(); table(); tap("Live-TV"); waitFor("Live ansehen"); live(); back(); shot("160-klein-aufgestellt")
        assertTrue("Nichts liegt auf dem Knick", window().top > 441.dp)
        ui.runOnUiThread { graph.dockSpot.move(Corner.TOP_LEFT) }; ui.waitForIdle(); assertTrue(window().bottom < 441.dp)
    }

    @Test @Config(qualifiers = OUTSIDE) fun outsideItIsABar() {
        login(); tap("Live-TV"); waitFor("ZDF"); live(2); back(); shot("161-aussen-live")
        val tabs = ui.onAllNodesWithText("Filme").onLast().getBoundsInRoot()
        assertTrue("${window()} über $tabs", window().bottom < tabs.top && window().bottom > tabs.top - 60.dp)
        assertTrue(picturePlace().left < 30.dp && picturePlace().width in 90.dp..110.dp)
        for (name in listOf("Pause", "Beenden")) reach(name).let { assertTrue("$name $it", it.width >= 47.5.dp && it.height >= 47.5.dp && it.left > (NARROW - 131).dp) }
        ui.onAllNodes(hasScrollToNodeAction()).onLast().let { list -> repeat(8) { list.performTouchInput { swipe(center, center - Offset(0f, height * 0.45f), 200) }; ui.waitForIdle() } }
        assertTrue(ui.onAllNodesWithText(library.channels.last().name).onLast().getBoundsInRoot().bottom < window().top); shot("162-aussen-ende")
        change { it.copy(status = Status.ERROR, error = "Kein Internet. Prüfe die Verbindung und versuche es erneut.") }; shot("163-aussen-fehler"); assertTrue(shown("Nochmal versuchen"))
        film(); back(); tap("Start"); ui.waitForIdle(); shot("164-aussen-film")
        turn(INSIDE); flat(); assertEquals(300f, picturePlace().width.value, 1f); turn(OUTSIDE); assertTrue(picturePlace().width < 110.dp)
        assertEquals("Klein bleibt das Handy hochkant", ActivityInfo.SCREEN_ORIENTATION_PORTRAIT, ui.activity.requestedOrientation)
    }

    @Test fun bigLetters() {
        RuntimeEnvironment.setFontScale(1.5f); ui.activityRule.scenario.recreate()
        login(); flat(); tap("Live-TV"); waitFor("Live ansehen"); live(); back(); shot("165-klein-gross")
        change { it.copy(status = Status.ERROR, error = "Kein Internet. Prüfe die Verbindung und versuche es erneut.") }; shot("166-klein-gross-fehler")
        assertTrue(!window().meets(ui.onNodeWithText("Live ansehen").getBoundsInRoot()))
    }
    @Test @Config(qualifiers = OUTSIDE) fun bigLettersOutside() {
        RuntimeEnvironment.setFontScale(1.5f); ui.activityRule.scenario.recreate()
        login(); tap("Live-TV"); live(); back(); shot("167-aussen-gross")
        assertTrue(window().bottom < ui.onAllNodesWithText("Filme").onLast().getBoundsInRoot().top)
        change { it.copy(status = Status.ERROR, error = "Kein Internet. Prüfe die Verbindung und versuche es erneut.") }; shot("168-aussen-gross-fehler")
    }

    /** Unterwegs zwischen gross und klein: Der Weg beginnt genau beim grossen Bild und springt nie. */
    @Test fun theWayIsSmooth() {
        val flight = app.meinplayer.ui.Flight(androidx.compose.ui.geometry.Rect(0f, 0f, 2000f, 2000f))
        val to = androidx.compose.ui.geometry.Rect(1200f, 1500f, 1920f, 1905f)
        val (scale, by) = flight.at(to, 16f / 9)
        assertEquals(2000f, 720f * scale, 1f); assertEquals(0f, to.left + by.x, 1f); assertEquals((2000 - 1125) / 2f, to.top + by.y, 1f)
        login(); flat(); tap("Filme"); film(); ui.mainClock.autoAdvance = false
        ui.runOnUiThread { player.collapse() }; ui.waitForIdle(); ui.mainClock.advanceTimeByFrame(); shot("169-unterwegs-0")
        ui.mainClock.advanceTimeBy(110); shot("170-unterwegs-1"); ui.mainClock.advanceTimeBy(400); shot("171-unterwegs-2"); ui.mainClock.autoAdvance = true
    }

    /** @param height so hoch steht die Tastatur, 0 = zu */
    private fun keyboard(height: androidx.compose.ui.unit.Dp) {
        val px = with(ui.density) { height.roundToPx() }; val ime = WindowInsetsCompat.Type.ime()
        ui.runOnUiThread { ViewCompat.dispatchApplyWindowInsets(ui.activity.window.decorView, WindowInsetsCompat.Builder().setInsets(ime, Insets.of(0, 0, 0, px)).setVisible(ime, px > 0).build()) }; ui.waitForIdle()
    }

    /** Beim Schauen etwas suchen ist der Hauptzweck: Das Bild darf nicht hinter der Tastatur verschwinden. */
    @Test fun itStepsAsideForTheKeyboard() {
        login(); flat(); setPip(); live(); back(); tap("Suche"); waitFor(if (app.meinplayer.BuildConfig.SEARCH) "Titel, Person, Genre" else "Sendung, Film, Serie, Sender")
        ui.onAllNodes(hasSetTextAction()).onLast().performTextInput("das"); waitFor("Das Erste")
        val before = window(); keyboard(320.dp); shot("172-klein-tastatur")
        assertTrue("${window()}", window().bottom <= (HEIGHT - 320).dp && window().top > 68.dp); assertEquals(before.left.value, window().left.value, 1f)
        with(ui.density) { assertEquals("Auch das Bild im Bild von Android beginnt dort", picturePlace().top.toPx(), params().sourceRectHint!!.top.toFloat(), 2f) }
        ui.runOnUiThread { graph.dockSpot.move(Corner.TOP_RIGHT) }; ui.waitForIdle(); val top = window(); keyboard(0.dp); assertEquals(top.top.value, window().top.value, 1f)
        ui.runOnUiThread { graph.dockSpot.move(Corner.BOTTOM_RIGHT) }; ui.waitForIdle(); assertEquals(before.top.value, window().top.value, 1f)
        onHinge { table(); keyboard(320.dp); assertTrue("Nicht auf dem Knick: ${window()}", window().bottom < 441.dp) }
    }
    @Test @Config(qualifiers = OUTSIDE) fun outsideItStepsAsideToo() {
        login(); live(); back(); tap("Suche"); waitFor(if (app.meinplayer.BuildConfig.SEARCH) "Titel, Person, Genre" else "Sendung, Film, Serie, Sender"); ui.onAllNodes(hasSetTextAction()).onLast().performTextInput("das"); waitFor("Das Erste")
        keyboard(300.dp); shot("173-aussen-tastatur"); assertTrue("${window()}", window().bottom <= (TALL - 300).dp && window().top > 300.dp)
    }

    /** Ohne Zugang zeigt die App nur noch die Anmeldung: Dann darf nichts unsichtbar weiterlaufen. */
    @Test fun withoutALoginNothingKeepsPlaying() {
        login(); flat(); live(); back()
        ui.runOnUiThread { graph.repository.logout() }; waitFor("Willkommen")
        assertNull(state.value.item); assertTrue(!player.docked.value)
    }

    /** Eltern ändern neben dem kleinen Bild die Freigaben: Was nicht mehr erlaubt ist, hört auf. */
    @Test fun parentsCanTakeAFilmAway() {
        login(); flat(); film(); back()
        ui.runOnUiThread { graph.user.editProfile(graph.user.active.id) { it.copy(child = true) } }
        until { state.value.status == Status.ERROR }
        ui.onNodeWithText("nicht freigegeben", substring = true).assertIsDisplayed()
    }

    /** Mehrere Bewegungen zwischen zwei Bildern dürfen nicht verloren gehen, sonst bliebe das Fenster hinter dem Finger zurück. */
    @Test fun itFollowsAFastFinger() {
        login(); flat(); live(); back()
        val start = picturePlace()
        ui.runOnUiThread {
            val scope = kotlinx.coroutines.CoroutineScope(androidx.compose.ui.platform.AndroidUiDispatcher.Main)
            val room = app.meinplayer.ui.DockRoom(app.meinplayer.ui.Posture(androidx.compose.ui.unit.DpSize(852.dp, HEIGHT.dp), wide = true), 0.dp, 0.dp, 0.dp, 1f)
            val hand = app.meinplayer.ui.DockHand(graph.dockSpot, { room }, scope, { ui.density }) { }
            hand.start(); repeat(10) { hand.drag(100L * it, with(ui.density) { Offset(-30.dp.toPx(), 0f) }) }; hand.drop()
        }
        ui.waitForIdle(); assertEquals(Corner.BOTTOM_LEFT, graph.dockSpot.corner); assertTrue(picturePlace().left < start.left)
    }

    @Suppress("UNCHECKED_CAST")
    @Test fun aWarningStaysReadableBesideIt() {
        login(); flat(); live(); back()
        val load = app.meinplayer.data.Repository::class.java.getDeclaredField("_load").apply { isAccessible = true }.get(graph.repository) as MutableStateFlow<app.meinplayer.data.LoadState>
        ui.runOnUiThread { load.value = app.meinplayer.data.LoadState(error = "Keine Verbindung zum Anbieter.") }
        for (corner in listOf(Corner.TOP_RIGHT, Corner.TOP_LEFT)) {
            ui.runOnUiThread { graph.dockSpot.move(corner) }; ui.waitForIdle(); shot("174-klein-meldung-${corner.name.lowercase()}")
            assertTrue(!window().meets(ui.onNodeWithText("Erneut").getBoundsInRoot()) && !window().meets(ui.onNodeWithText("Keine Verbindung zum Anbieter.").getBoundsInRoot()))
            assertTrue("Die Meldung beginnt neben der Leiste", ui.onNodeWithText("Keine Verbindung zum Anbieter.").getBoundsInRoot().left > 96.dp)
        }
    }
}
