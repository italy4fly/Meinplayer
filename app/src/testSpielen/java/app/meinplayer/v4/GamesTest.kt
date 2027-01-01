package app.meinplayer.v4

import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import app.meinplayer.AppRobot
import app.meinplayer.Playroom
import app.meinplayer.klotzhafen.ASLEEP_WORDS
import app.meinplayer.klotzhafen.Phase
import app.meinplayer.klotzhafen.Tile
import app.meinplayer.heldenkino.Area
import app.meinplayer.heldenkino.Btn
import app.meinplayer.heldenkino.Deed
import app.meinplayer.heldenkino.Id
import app.meinplayer.heldenkino.Page
import app.meinplayer.spiel.Takes
import app.meinplayer.spielen.Allotment
import app.meinplayer.inselretter.Btn as IsleBtn
import app.meinplayer.inselretter.Go
import app.meinplayer.inselretter.Id as IsleId
import app.meinplayer.inselretter.Mode
import app.meinplayer.inselretter.Page as IslePage
import app.meinplayer.spielen.GameRoom
import app.meinplayer.spielen.HeldenkinoActivity
import app.meinplayer.spielen.InselretterActivity
import app.meinplayer.spielen.KidsRadio
import app.meinplayer.spielen.KlotzhafenActivity
import app.meinplayer.spielen.WuerfelweltActivity
import app.meinplayer.wuerfelwelt.Btn as CubeBtn
import app.meinplayer.wuerfelwelt.Id as CubeId
import app.meinplayer.wuerfelwelt.Land
import app.meinplayer.wuerfelwelt.Page as CubePage
import app.meinplayer.ui.NavViewModel
import app.meinplayer.ui.Play
import app.meinplayer.ui.Tab
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File

/** „Spielen“: nur für Kinder, nur wenn eingeschaltet, und nie mit zwei Tönen durcheinander. */
abstract class GameRobot(private val games: Boolean = true) : AppRobot() {
    @get:Rule(order = -1) val switch = object : ExternalResource() {
        private val real = KidsRadio.receiver
        // Schon bevor die App startet, denn sie baut das Radio gleich mit auf: Kein Test fragt je einen wirklichen Sender.
        override fun before() { Playroom.on = games; Takes.folder = File("gibt-es-nicht"); KidsRadio.receiver = { _, _, sign -> ear.also { it.sign = sign } } }
        override fun after() { Playroom.on = false; Takes.folder = null; KidsRadio.receiver = real }
    }
    protected val ear = FakeReceiver()
    protected val room get() = graph.playroom as GameRoom
    protected val nav get() = ViewModelProvider(ui.activity)[NavViewModel::class.java]
    protected lateinit var kid: String
    protected lateinit var parent: String

    /** Ein Kinderprofil, in dem ein Film freigegeben ist. */
    protected fun family(child: Boolean = true, allowed: Boolean = true) {
        login(); parent = graph.user.active.id
        val library = graph.repository.library.value!!
        ui.runOnUiThread { kid = graph.user.addProfile("Mia", 3, child = true); if (allowed) graph.user.editProfile(kid) { it.copy(access = it.access.withItem(app.meinplayer.data.Keys.movie(52), library.movies.first { m -> m.id == 52 }.name, true).copy(confirmed = true)) } }
        runBlocking { graph.pin.set("2580") }
        if (child) switchTo(kid)
    }
    protected fun switchTo(id: String) { ui.runOnUiThread { nav.reset(); graph.switchProfile(id) }; until { graph.user.active.id == id && graph.repository.library.value?.profileId == id } ; ui.waitForIdle() }
    protected fun play(minutes: Int) = repeat(minutes * 60) { room.time.spend(kid, 1000) }
    protected fun cinema(block: (HeldenkinoActivity) -> Unit) = ActivityScenario.launch(HeldenkinoActivity::class.java).use { it.onActivity(block) }
    protected fun isles(block: (InselretterActivity) -> Unit) = ActivityScenario.launch(InselretterActivity::class.java).use { it.onActivity(block) }
    protected fun cubes(block: (WuerfelweltActivity) -> Unit) = ActivityScenario.launch(WuerfelweltActivity::class.java).use { it.onActivity(block) }
    protected fun game(block: (KlotzhafenActivity) -> Unit) = ActivityScenario.launch(KlotzhafenActivity::class.java).use { it.onActivity(block) }
}

@Config(sdk = [35], qualifiers = OUTSIDE)
class GamesOffTest : GameRobot(games = false) {
    /** Ohne den Schalter ist alles wie vorher: kein Reiter, keine Einstellung, keine Datei. */
    @Test fun nothingIsThere() {
        family(); assertNull(graph.playroom); ui.onAllNodesWithText("Spielen").assertCountEquals(0)
        ui.runOnUiThread { nav.open(Play) }; ui.waitForIdle(); waitFor("Mia")
        switchTo(parent); ui.runOnUiThread { nav.open(app.meinplayer.ui.Screen.Settings) }; waitFor("Wiedergabe"); ui.onAllNodesWithText("Spielzeit", substring = true).assertCountEquals(0)
        assertFalse(File(ui.activity.filesDir, "spielen").exists())
        // Wer die Seite trotzdem öffnet, etwa das System nach einem Neustart, sieht nichts davon.
        ActivityScenario.launch(KlotzhafenActivity::class.java).use { assertEquals(androidx.lifecycle.Lifecycle.State.DESTROYED, it.state) }
    }
}

@Config(sdk = [35], qualifiers = OUTSIDE)
class GamesTest : GameRobot() {
    private fun toPlay() { tap("Spielen"); ui.waitUntil(5_000) { ui.onAllNodesWithText("Bau dir deinen eigenen Hafen.").fetchSemanticsNodes().isNotEmpty() } }

    @Test fun onlyChildrenSeeIt() {
        family(child = false); ui.onAllNodesWithText("Spielen").assertCountEquals(0)
        ui.runOnUiThread { nav.open(Play) }; ui.waitForIdle(); ui.onAllNodesWithText("Klotzhafen").assertCountEquals(0)
        switchTo(kid); toPlay(); assertEquals(Play, nav.stack.last())
        back(); assertTrue(nav.stack.isEmpty()); assertEquals(Tab.HOME, nav.tab)
        toPlay(); tap("Filme"); assertTrue(nav.stack.isEmpty()); assertEquals(Tab.MOVIES, nav.tab)
        ui.runOnUiThread { room.time.limit(kid, 0) }; switchTo(parent); switchTo(kid); ui.onAllNodesWithText("Spielen").assertCountEquals(0)
    }

    /** Auch wo noch kein Film freigegeben ist, darf gespielt werden. */
    @Test fun worksWithoutAnyFilm() { family(allowed = false); waitFor("noch nichts freigegeben"); toPlay(); ui.onNodeWithText("Klotzhafen").assertIsDisplayed() }

    @Test fun theGameStopsWhatIsPlayingHereAndKeepsThePlace() {
        family(); server.videoCode = 503
        val library = graph.repository.library.value!!
        ui.runOnUiThread { graph.player.playMovie(library.movieById.getValue(52)) }; until { graph.player.state.value.item != null }
        ui.runOnUiThread { graph.player.collapse() }; ui.waitForIdle(); toPlay()
        ui.onNodeWithText("Klotzhafen").performClick(); ui.waitForIdle()
        assertEquals(KlotzhafenActivity::class.java.name, shadowOf(ui.activity).nextStartedActivity.component!!.className)
        assertNull("Keine zwei Töne, kein belegter Zugang", graph.player.state.value.item); assertNull(graph.player.local.value)
        assertEquals("Danach steht das Kind wieder hier", Play, nav.stack.last())
    }

    /** Was am Fernseher läuft, schaut vielleicht jemand anderes. */
    @Test fun aFilmOnTheTelevisionGoesOn() {
        family(); val library = graph.repository.library.value!!
        ui.runOnUiThread { cast.connect(); graph.player.playMovie(library.movieById.getValue(52)) }; until { cast.loads.size == 1 }
        ui.runOnUiThread { room.open(ui.activity, room.games.first()) }; assertTrue(graph.player.state.value.casting); assertNotNull(graph.player.state.value.item)
    }

    @Test fun everyChildHasItsOwnHarbour() {
        family()
        game { a -> a.play.press(Tile.START); a.play.touch(4, 0); assertEquals(1, a.play.town.pieces.size) }
        lateinit var other: String
        ui.runOnUiThread { other = graph.user.addProfile("Ben", 4, child = true); graph.switchProfile(other) }
        game { a -> assertTrue(a.play.town.pieces.isEmpty()) }
        ui.runOnUiThread { graph.switchProfile(kid) }
        game { a -> assertEquals(1, a.play.town.pieces.size); assertEquals("Beim ersten Mal wird begrüsst", Phase.HELLO, a.play.phase) }
        // Beim Koppeln bekommt das Kind eine neue Kennung, sein Hafen geht mit.
        ui.runOnUiThread { graph.user.renamed(mapOf(kid to "neu", other to other)) }
        assertTrue(File(ui.activity.filesDir, "spielen/klotzhafen-neu.txt").exists()); assertFalse(File(ui.activity.filesDir, "spielen/klotzhafen-$kid.txt").exists())
        assertTrue(graph.reminders.notes.value.people.containsKey("neu"))
    }

    /** Das System beendet die App im Hintergrund, und der Tag geht weiter wie vorher. */
    @Test fun processDeathGoesOnWhereItWas() {
        family()
        ActivityScenario.launch(KlotzhafenActivity::class.java).use { s ->
            s.onActivity { it.play.press(Tile.START); it.play.touch(4, 0); it.play.touch(6, 0) }; s.recreate()
            s.onActivity { assertEquals(Phase.BUILD, it.play.phase); assertEquals(2, it.play.town.pieces.size) }
        }
        toPlay()
        // Der Stapel der Seiten überlebt das nicht, was die Seite sich gemerkt hat schon.
        ui.runOnUiThread { nav.reset(); ui.activity.recreate() }; ui.waitForIdle(); until { nav.stack.lastOrNull() == Play }; ui.onNodeWithText("Klotzhafen").assertIsDisplayed()
    }

    // --- Heldenkino ---

    private fun HeldenkinoActivity.make() { play.tap(Id(Btn.START)); play.tap(Id(Btn.OPTION, 2)); play.tap(Id(Btn.AREA, Area.CAPE.ordinal)); play.tap(Id(Btn.OPTION, 1)); play.tap(Id(Btn.DONE)) }

    @Test fun theCinemaOpensFromItsCard() {
        family(); toPlay(); ui.onNodeWithText("Heldenkino").performScrollTo().performClick(); ui.waitForIdle()
        assertEquals(HeldenkinoActivity::class.java.name, shadowOf(ui.activity).nextStartedActivity.component!!.className)
        assertFalse(ui.activity.packageManager.getActivityInfo(android.content.ComponentName(ui.activity, HeldenkinoActivity::class.java), 0).exported)
    }

    @Test fun everyChildHasItsOwnHeroes() {
        family(); cinema { a -> assertTrue(a.play.world.heroes.isEmpty()); a.make(); assertEquals(Page.CARD, a.play.page); assertEquals(1, a.play.world.heroes.size) }
        lateinit var other: String
        ui.runOnUiThread { other = graph.user.addProfile("Ben", 4, child = true); graph.switchProfile(other) }
        cinema { a -> assertTrue(a.play.world.heroes.isEmpty()) }
        // Der eigene Held ist im Hafen zu Besuch, und nur dort, wo er zu Hause ist.
        game { a -> assertNull(a.play.life.guest) }
        ui.runOnUiThread { graph.switchProfile(kid) }
        cinema { a -> assertEquals(1, a.play.world.heroes.size) }; game { a -> assertNotNull(a.play.life.guest) }
        ui.runOnUiThread { graph.user.renamed(mapOf(kid to "neu", other to other)) }
        assertTrue(File(ui.activity.filesDir, "spielen/heldenkino-neu.txt").exists())
    }

    @Test fun processDeathKeepsTheComicOnTheTable() {
        family(); ActivityScenario.launch(HeldenkinoActivity::class.java).use { s ->
            s.onActivity { a -> a.make(); a.play.tap(Id(Btn.STAR)); a.play.tap(Id(Btn.PANEL, 1)); a.play.tap(Id(Btn.TAB, app.meinplayer.heldenkino.Tab.DEED.ordinal)); a.play.tap(Id(Btn.OPTION, Deed.RESCUE.ordinal)) }; s.recreate()
            s.onActivity { a -> assertEquals(Page.COMIC, a.play.page); assertEquals(1, a.play.panel); assertEquals(Deed.RESCUE, a.play.shown.deed) }
        }
    }

    // --- Inselretter ---

    private fun InselretterActivity.plan(steps: Int) { play.tap(IsleId(IsleBtn.START)); play.tap(IsleId(IsleBtn.CHECK)); repeat(steps) { play.tap(IsleId(IsleBtn.ARROW, Go.RIGHT.ordinal)) } }

    /** Auf kleinen Bildschirmen gibt es die unteren Karten erst, wenn man zu ihnen wischt. */
    private fun wipeTo(text: String) = ui.onNode(androidx.compose.ui.test.hasScrollAction()).performScrollToNode(androidx.compose.ui.test.hasText(text))
    @Test fun theIslesOpenFromTheirCard() {
        family(); toPlay(); wipeTo("Inselretter"); ui.onNodeWithText("Inselretter").performScrollTo().performClick(); ui.waitForIdle()
        assertEquals(InselretterActivity::class.java.name, shadowOf(ui.activity).nextStartedActivity.component!!.className)
        assertFalse(ui.activity.packageManager.getActivityInfo(android.content.ComponentName(ui.activity, InselretterActivity::class.java), 0).exported)
    }
    @Test fun everyChildHasItsOwnIsles() {
        family(); isles { a -> assertNull(a.play.guest); a.plan(2); a.play.tap(IsleId(IsleBtn.GO)); var n = 0; while (a.play.mode == Mode.DRIVE && n++ < 3000) a.play.step(); assertEquals(Mode.JOY, a.play.mode); assertEquals(listOf(0), a.play.world.done) }
        lateinit var other: String
        ui.runOnUiThread { other = graph.user.addProfile("Ben", 4, child = true); graph.switchProfile(other) }
        isles { a -> assertTrue(a.play.world.done.isEmpty()) }
        // Der eigene Held steht am Steg, und nur dort, wo er zu Hause ist.
        cinema { a -> a.make() }; isles { a -> assertNotNull(a.play.guest) }; ui.runOnUiThread { graph.switchProfile(kid) }; isles { a -> assertNull(a.play.guest); assertEquals(listOf(0), a.play.world.done) }
        ui.runOnUiThread { graph.user.renamed(mapOf(kid to "neu", other to other)) }; assertTrue(File(ui.activity.filesDir, "spielen/inselretter-neu.txt").exists())
    }
    @Test fun processDeathKeepsThePlan() {
        family(); ActivityScenario.launch(InselretterActivity::class.java).use { s -> s.onActivity { it.plan(2) }; s.recreate(); s.onActivity { a -> assertEquals(IslePage.MAP, a.play.page); assertEquals(Mode.PLAN, a.play.mode); assertEquals(2, a.play.trip!!.plans[0].size) } }
    }
    /** Auch auf den Inseln zählt dieselbe Spielzeit. */
    @Test fun theIslesSleepToo() {
        family(); play(20); ui.runOnUiThread { nav.reset() }; tap("Spielen"); waitFor("Der Hafen schläft"); wipeTo("Die Inseln schlafen. Morgen geht es weiter.")
        ActivityScenario.launch(InselretterActivity::class.java).use { s ->
            s.onActivity { a -> assertEquals(IslePage.NIGHT, a.play.page); assertEquals(listOf(IsleBtn.CLOSE), a.play.spots().map { it.id.key }) }
            s.moveToState(androidx.lifecycle.Lifecycle.State.CREATED); room.time.tenMore(kid); s.moveToState(androidx.lifecycle.Lifecycle.State.RESUMED)
            s.onActivity { a -> assertFalse(a.play.over); a.play.tap(IsleId(IsleBtn.WAKE)); assertEquals(IslePage.HOME, a.play.page); val left = room.time.of(kid).left; repeat(5) { a.play.step() }; assertTrue(room.time.of(kid).left <= left) }
        }
    }

    // --- Würfelwelt ---

    /** Der erste Würfel der Treppe. Die erste Taste zeigt nur, wo der Rahmen steht. */
    private fun WuerfelweltActivity.build() { rest(); play.press(CubeId(CubeBtn.START)); rest(); repeat(2) { play.key(app.meinplayer.spiel.Key.OK); rest() } }
    private fun WuerfelweltActivity.rest() = repeat(20) { play.step() }

    @Test fun theCubesOpenFromTheirCard() {
        family(); assertEquals(listOf("klotzhafen", "heldenkino", "inselretter", "wuerfelwelt", "sternenreise"), room.games.map { it.id })
        toPlay(); wipeTo("Würfelwelt"); shot("spielen-wuerfelwelt"); ui.onNodeWithText("Würfelwelt").performScrollTo().performClick(); ui.waitForIdle()
        assertEquals(WuerfelweltActivity::class.java.name, shadowOf(ui.activity).nextStartedActivity.component!!.className)
        assertFalse(ui.activity.packageManager.getActivityInfo(android.content.ComponentName(ui.activity, WuerfelweltActivity::class.java), 0).exported)
    }
    @Test fun everyChildHasItsOwnCubes() {
        val dir = File(ui.activity.filesDir, "spielen"); family(); var built: app.meinplayer.wuerfelwelt.Cubes? = null; cubes { a -> assertEquals(Land.MEADOW.fresh, a.play.world); a.build(); built = a.play.world; assertTrue(built != Land.MEADOW.fresh) }
        lateinit var other: String
        ui.runOnUiThread { other = graph.user.addProfile("Ben", 4, child = true); graph.switchProfile(other) }
        cubes { a -> assertEquals(Land.MEADOW.fresh, a.play.world); a.build() }; assertTrue("In keiner Datei steht ein Name", dir.listFiles()!!.none { "Mia" in it.readText() || "Ben" in it.readText() })
        ui.runOnUiThread { graph.switchProfile(kid) }; cubes { a -> assertEquals(built, a.play.world) }
        // Wird ein Kind gelöscht, gehen seine Inseln mit, und nur seine.
        ui.runOnUiThread { graph.user.removeProfile(other) }; ui.waitForIdle(); until { dir.listFiles()!!.none { other in it.name } }; assertTrue(File(dir, "wuerfelwelt-$kid.txt").exists())
        ui.runOnUiThread { graph.user.renamed(mapOf(kid to "neu")) }; assertTrue(File(dir, "wuerfelwelt-neu.txt").exists()); assertFalse(File(dir, "wuerfelwelt-$kid.txt").exists())
    }
    @Test fun processDeathKeepsTheCubes() {
        family(); ActivityScenario.launch(WuerfelweltActivity::class.java).use { s -> var built: app.meinplayer.wuerfelwelt.Cubes? = null; s.onActivity { it.build(); built = it.play.world }; s.recreate(); s.onActivity { a -> assertEquals(CubePage.WORLD, a.play.page); assertEquals(built, a.play.world) } }
    }
    /** Auch beim freien Bauen zählt dieselbe Spielzeit, und danach schläft die Insel. */
    @Test fun theCubesSleepToo() {
        family(); play(20); ui.runOnUiThread { nav.reset() }; tap("Spielen"); waitFor("Der Hafen schläft"); wipeTo("Die Würfelwelt schläft. Morgen geht es weiter.")
        ActivityScenario.launch(WuerfelweltActivity::class.java).use { s ->
            s.onActivity { a -> assertEquals(CubePage.NIGHT, a.play.page); assertEquals(listOf(CubeBtn.CLOSE), a.play.spots().map { it.id.key }) }
            s.moveToState(androidx.lifecycle.Lifecycle.State.CREATED); room.time.tenMore(kid); s.moveToState(androidx.lifecycle.Lifecycle.State.RESUMED)
            s.onActivity { a -> assertFalse(a.play.over); a.play.tap(CubeId(CubeBtn.WAKE)); assertEquals(CubePage.WORLD, a.play.page); val left = room.time.of(kid).left; repeat(120) { a.play.step() }; assertTrue(room.time.of(kid).left < left) }
        }
    }

    /** Beide Spiele teilen sich dieselbe Zeit, und auch im Heldenkino wird es Abend. */
    @Test fun oneTimeForBothGames() {
        family(); play(20); ui.runOnUiThread { nav.reset() }; tap("Spielen"); waitFor("Die Helden schlafen. Morgen geht es weiter.")
        ActivityScenario.launch(HeldenkinoActivity::class.java).use { s ->
            s.onActivity { a -> assertEquals(Page.NIGHT, a.play.page); assertTrue(a.play.over); assertEquals(listOf(Btn.CLOSE), a.play.spots().map { it.id.key }) }
            s.moveToState(androidx.lifecycle.Lifecycle.State.CREATED); room.time.tenMore(kid); s.moveToState(androidx.lifecycle.Lifecycle.State.RESUMED)
            s.onActivity { a -> assertFalse(a.play.over); a.play.tap(Id(Btn.WAKE)); assertEquals(Page.FOYER, a.play.page) }
        }
    }

    /** Ein Erwachsenenprofil hat hier nichts verloren, auch wenn die Seite von selbst wieder aufgehen will. */
    @Test fun adultsNeverLandInTheGame() {
        family(child = false); ActivityScenario.launch(KlotzhafenActivity::class.java).use { assertEquals(androidx.lifecycle.Lifecycle.State.DESTROYED, it.state) }
        ActivityScenario.launch(HeldenkinoActivity::class.java).use { assertEquals(androidx.lifecycle.Lifecycle.State.DESTROYED, it.state) }
        ActivityScenario.launch(InselretterActivity::class.java).use { assertEquals(androidx.lifecycle.Lifecycle.State.DESTROYED, it.state) }
        ActivityScenario.launch(WuerfelweltActivity::class.java).use { assertEquals(androidx.lifecycle.Lifecycle.State.DESTROYED, it.state) }
        assertFalse("Und niemand sonst öffnet sie", ui.activity.packageManager.getActivityInfo(android.content.ComponentName(ui.activity, KlotzhafenActivity::class.java), 0).exported)
    }

    @Test fun enoughForTodayShowsTheSleepingTown() {
        family(); play(20); toPlaySleeping()
        ActivityScenario.launch(KlotzhafenActivity::class.java).use { s ->
            s.onActivity { a -> assertTrue(a.play.over); assertEquals(ASLEEP_WORDS, a.play.words); assertEquals(listOf(Tile.CLOSE), a.play.tiles); a.play.back(); assertFalse("Schnelles Drücken schliesst nicht", a.isFinishing) }
            // Inzwischen geben die Eltern noch etwas Zeit.
            s.moveToState(androidx.lifecycle.Lifecycle.State.CREATED); room.time.tenMore(kid); s.moveToState(androidx.lifecycle.Lifecycle.State.RESUMED)
            s.onActivity { a -> assertFalse(a.play.over); a.play.press(Tile.WAKE); assertEquals(Phase.BUILD, a.play.phase) }
        }
    }
    private fun toPlaySleeping() { tap("Spielen"); waitFor("Der Hafen schläft. Morgen geht es weiter.") }
    private fun back() { ui.runOnUiThread { ui.activity.onBackPressedDispatcher.onBackPressed() }; ui.waitForIdle() }

    @Test fun parentsSetTheTimeBehindThePin() {
        family(child = false); ui.runOnUiThread { graph.pin.lock(); nav.open(app.meinplayer.ui.Screen.Settings) }; waitFor("Wiedergabe")
        ui.onNodeWithText("Spielzeit für Mia").performScrollTo(); shot("spielen-einstellungen"); tap("Spielzeit für Mia"); waitFor("Eltern-PIN"); typePin("2580"); waitFor("Jeden Tag"); sheetShot("spielen-zeit")
        slide(30); sheetShot("spielen-zeit-30"); close(); until { room.time.of(kid).limit == 30 }; waitFor("30 Minuten am Tag")
        play(30); tap("Spielzeit für Mia"); waitFor("Jeden Tag"); tap("Heute noch 10 Minuten"); until { !room.time.of(kid).over }; waitFor("Heute noch 10 Minuten, sonst 30")
        tap("Spielzeit für Mia"); waitFor("Jeden Tag"); slide(Allotment.ALL); waitFor("Keine Grenze"); sheetShot("spielen-zeit-frei"); slide(240); until { room.time.of(kid).limit == 240 }; slide(0); close(); until { room.time.of(kid).limit == 0 }; waitFor("ist in diesem Profil nicht zu sehen")
        ui.onAllNodesWithText("Ohne Eltern-PIN", substring = true).assertCountEquals(0)
        // Ohne PIN schützt nichts davor, und das steht dann auch da.
        val f = graph.user; val set = f.javaClass.declaredMethods.first { it.name == "commit" && it.parameterCount == 2 }.apply { isAccessible = true }
        ui.runOnUiThread { set.invoke(f, true, { x: app.meinplayer.data.Family -> x.copy(pin = null) }) }; waitFor("Ohne Eltern-PIN kann jeder")
    }

    private fun slide(to: Int) { ui.onNodeWithContentDescription("Spielzeit am Tag").performScrollTo().performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.SetProgress) { it(Allotment.place(to) / Allotment.SPAN) }; until { room.time.of(kid).limit == to } }
    private fun close() { androidx.test.espresso.Espresso.pressBack(); ui.waitForIdle() }

    /** Alle Grössen, zum Hinschauen. */
    private fun pages(name: String, screen: String, letters: Float = 1f) {
        family(); RuntimeEnvironment.setFontScale(letters); RuntimeEnvironment.setQualifiers("+$screen"); ui.activityRule.scenario.recreate(); ui.waitForIdle(); waitFor("Filme")
        tap("Spielen"); waitFor("Bau dir"); shot("spielen-$name"); ui.onNodeWithText("Klotzhafen").assertIsDisplayed()
        // Bis zur letzten Karte lässt sich wischen, und die neue ist ganz zu sehen.
        wipeTo("Würfelwelt"); shot("spielen-$name-wuerfelwelt"); ui.onNodeWithText("Würfelwelt").performScrollTo().assertIsDisplayed(); wipeTo("Sternenreise"); shot("spielen-$name-ende"); wipeTo("Klotzhafen")
        play(20); waitFor("Morgen geht es weiter"); shot("spielen-$name-schlaeft")
    }
    @Test fun smallPhone() = pages("handy-klein", "w360dp-h640dp-320dpi")
    @Test fun smallPhoneBigLetters() = pages("handy-klein-gross", "w360dp-h640dp-320dpi", 1.5f)
    @Test fun phone() = pages("handy", "w411dp-h892dp-420dpi")
    @Test fun tablet() = pages("tablet", "w960dp-h600dp-land-213dpi")
    @Test fun tabletBigLetters() = pages("tablet-gross", "w960dp-h600dp-land-213dpi", 1.5f)
    @Test fun unfolded() = pages("fold", "w852dp-h883dp-390dpi")
}

/** Die Sternenreise: ein Lernspiel aus einer Seite, mit denselben Regeln wie die anderen und zwei Schaltern für die Eltern. */
@Config(sdk = [35], qualifiers = OUTSIDE)
class JourneyInAppTest : GameRobot() {
    private val journey get() = room.games.first { it.id == "sternenreise" }
    private fun launch(block: (app.meinplayer.spielen.SternenreiseActivity) -> Unit) = ActivityScenario.launch(app.meinplayer.spielen.SternenreiseActivity::class.java).use { it.onActivity(block) }
    private fun closed() = ActivityScenario.launch(app.meinplayer.spielen.SternenreiseActivity::class.java).use { it.state == androidx.lifecycle.Lifecycle.State.DESTROYED }

    @Test fun itOpensFromItsCard() {
        family(); tap("Spielen"); waitFor("Bau dir"); ui.onNode(androidx.compose.ui.test.hasScrollAction()).performScrollToNode(androidx.compose.ui.test.hasText("Sternenreise")); shot("spielen-sternenreise"); ui.onNodeWithText("Sternenreise").performClick(); ui.waitForIdle()
        assertEquals(app.meinplayer.spielen.SternenreiseActivity::class.java.name, shadowOf(ui.activity).nextStartedActivity.component!!.className)
        assertFalse(ui.activity.packageManager.getActivityInfo(android.content.ComponentName(ui.activity, app.meinplayer.spielen.SternenreiseActivity::class.java), 0).exported)
    }

    @Test fun everyChildHasItsOwnStarsAndTheyGoWithTheProfile() {
        family(); val dir = File(ui.activity.filesDir, "spielen")
        launch { a -> assertNull(a.store.load()); a.store.save("{\"stickers\":[1]}") }
        lateinit var other: String
        ui.runOnUiThread { other = graph.user.addProfile("Ben", 4, child = true); graph.switchProfile(other) }
        launch { a -> assertNull(a.store.load()); a.store.save("{\"stickers\":[2]}") }; game { a -> a.play.press(Tile.START); a.play.touch(4, 0) }
        assertTrue("In keiner Datei steht ein Name", dir.listFiles()!!.none { "Mia" in it.readText() || "Ben" in it.readText() })
        File(dir, "sternenreise-$other.txt.kaputt").writeText("x"); ui.runOnUiThread { room.radio.rules.change(other) { it.copy(on = false) }; assertTrue(other in room.radio.rules.kids.value); graph.switchProfile(kid); graph.user.removeProfile(other) }; ui.waitForIdle()
        until { dir.listFiles()!!.none { other in it.name } }; assertFalse(other in File(dir, "zeit.json").readText()); assertFalse(other in room.radio.rules.kids.value); launch { a -> assertEquals("{\"stickers\":[1]}", a.store.load()) }
    }

    @Test fun itSleepsWithTheOthersUnlessParentsSayOtherwise() {
        family(); play(20); launch { a -> assertTrue(a.play.night); assertNull("Wer schläft, braucht keine Webansicht", shownWeb(a)) }
        ui.runOnUiThread { room.time.count(kid, "sternenreise", false) }; launch { a -> assertFalse(a.play.night); assertNotNull(shownWeb(a)) }
        ui.runOnUiThread { nav.reset() }; tap("Spielen"); waitFor("Der Hafen schläft"); ui.onNode(androidx.compose.ui.test.hasScrollAction()).performScrollToNode(androidx.compose.ui.test.hasText("Sternenreise")); ui.onNodeWithText(journey.line).assertIsDisplayed()
        ui.runOnUiThread { room.time.show(kid, "sternenreise", false) }; ui.waitForIdle(); ui.onAllNodesWithText("Sternenreise").assertCountEquals(0); assertTrue(closed())
        ui.runOnUiThread { room.time.show(kid, "sternenreise", true); room.time.limit(kid, 0) }; assertTrue(closed())
        switchTo(parent); assertTrue("Erwachsene haben hier nichts verloren", closed())
    }
    private fun shownWeb(a: app.meinplayer.spielen.SternenreiseActivity): android.webkit.WebView? { shadowOf(android.os.Looper.getMainLooper()).idle(); return webIn(a.window.decorView) }
    private fun webIn(v: android.view.View): android.webkit.WebView? = if (v is android.webkit.WebView) v else if (v is android.view.ViewGroup) (0 until v.childCount).firstNotNullOfOrNull { webIn(v.getChildAt(it)) } else null

    @Test fun parentsDecideBehindThePin() {
        family(child = false); ui.runOnUiThread { graph.pin.lock(); nav.open(app.meinplayer.ui.Screen.Settings) }; waitFor("Wiedergabe")
        ui.onNodeWithText("Spielzeit für Mia").performScrollTo(); tap("Spielzeit für Mia"); waitFor("Eltern-PIN"); typePin("2580"); waitFor("Jeden Tag")
        ui.onNodeWithText("Sternenreise zählt zur Spielzeit").performScrollTo(); sheetShot("spielen-zeit-sternenreise"); ui.onNodeWithText("Sternenreise zählt zur Spielzeit").performClick(); until { "sternenreise" in room.time.of(kid).free }
        ui.onNodeWithText("Sternenreise anzeigen").performScrollTo().performClick(); until { "sternenreise" in room.time.of(kid).hidden }; ui.waitForIdle(); ui.onAllNodesWithText("Sternenreise zählt zur Spielzeit").assertCountEquals(0)
    }

    /** Der Elternbereich der Seite geht nur mit derselben PIN auf. */
    @Test fun thePagesParentsNeedTheSamePin() {
        family(); val s = ActivityScenario.launch(app.meinplayer.spielen.SternenreiseActivity::class.java)
        s.onActivity { it.play.askParents() }; ui.waitForIdle(); waitFor("Eltern-PIN"); typePin("2580"); ui.waitForIdle(); until { var open = true; s.onActivity { open = it.play.asking }; !open }; s.close()
    }
    /** „Alles zurücksetzen“ gleich nach dem Spielen, und der neue Name dazu: Was das Kind bis eben gesammelt hat, liegt bei den aufgehobenen Ständen. */
    @Test fun resettingKeepsTheStars() {
        family(); val s = ActivityScenario.launch(app.meinplayer.spielen.SternenreiseActivity::class.java); fun shelf() = graph.spielbuch.book.value.kids[kid]?.saves?.get("sternenreise")
        s.onActivity { it.store.save("{\"stickers\":[\"🚀\",\"🦊\"],\"stars\":45}"); it.store.flush(); it.play.askParents() }; ui.waitForIdle(); waitFor("Eltern-PIN"); typePin("2580"); until { shelf()?.heads?.singleOrNull()?.line == "45 Sterne, 2 Sticker" }
        s.onActivity { it.store.save("{\"name\":\"Kind\",\"stickers\":[],\"stars\":0}"); it.store.flush() }; s.close(); until { shelf()?.aside?.size == 1 }
        assertEquals("45 Sterne, 2 Sticker", shelf()!!.aside.single().line); assertEquals("Noch keine Sterne", shelf()!!.heads.single().line)
    }
}

/** Die Stimme, die in den Spielen spricht: Die Eltern hören sie sich an und suchen eine aus. */
@Config(sdk = [35], qualifiers = OUTSIDE)
class VoiceSettingsTest : GameRobot() {
    private val pm get() = shadowOf(ui.activity.packageManager)
    private val spoken get() = org.robolectric.shadows.ShadowTextToSpeech.getLastTextToSpeechInstance()
    private fun device(german: Boolean = true) {
        fun voice(name: String, where: java.util.Locale, quality: Int, online: Boolean = false) = org.robolectric.shadows.ShadowTextToSpeech.addVoice(android.speech.tts.Voice(name, where, quality, 200, online, emptySet()))
        if (german) { org.robolectric.shadows.ShadowTextToSpeech.addLanguageAvailability(java.util.Locale.GERMANY); voice("de-de-x-nfh-local", java.util.Locale.GERMANY, 300); voice("de-de-x-deb-local", java.util.Locale.GERMANY, 400); voice("de-de-x-deb-network", java.util.Locale.GERMANY, 500, true) }
        voice("en-gb-x-rjs-local", java.util.Locale.UK, 500)
    }
    private fun open() {
        family(child = false); ui.runOnUiThread { graph.pin.lock(); nav.open(app.meinplayer.ui.Screen.Settings) }; waitFor("Wiedergabe")
        ui.onNodeWithText("Stimme in den Spielen").performScrollTo(); shot("spielen-stimme-zeile"); tap("Stimme in den Spielen"); waitFor("Eltern-PIN"); typePin("2580"); ui.waitForIdle()
        until { org.robolectric.shadows.ShadowTextToSpeech.getLastTextToSpeechInstance() != null }; ui.runOnUiThread { shadowOf(spoken).onInitListener.onInit(android.speech.tts.TextToSpeech.SUCCESS) }; ui.waitForIdle()
    }

    @Test fun parentsListenAndChoose() {
        device()
        val load = android.content.ComponentName("stimmen", "Laden"); pm.addActivityIfNotPresent(load); pm.addIntentFilterForActivity(load, android.content.IntentFilter(android.speech.tts.TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA).apply { addCategory(android.content.Intent.CATEGORY_DEFAULT) })
        open(); waitFor("Stimme 2"); ui.onAllNodesWithText("Stimme 3").assertCountEquals(0); ui.onAllNodesWithText("local", substring = true).assertCountEquals(0); sheetShot("spielen-stimme")
        ui.onNodeWithText("Stimme 2").performClick(); ui.waitForIdle()
        assertEquals("de-de-x-nfh-local", spoken.voice.name); assertEquals(app.meinplayer.spiel.SAMPLE, shadowOf(spoken).lastSpokenText)
        ui.onNodeWithText("Weitere Stimmen laden").performClick(); ui.waitForIdle(); assertEquals(android.speech.tts.TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA, shadowOf(ui.activity).nextStartedActivity.action)
        // Die Spiele sprechen danach mit dieser Stimme.
        ui.runOnUiThread { graph.switchProfile(kid) }
        cinema { a -> val tts = spoken; shadowOf(tts).onInitListener.onInit(android.speech.tts.TextToSpeech.SUCCESS); shadowOf(android.os.Looper.getMainLooper()).idle(); assertEquals("de-de-x-nfh-local", tts.voice.name); assertEquals("Willkommen im Heldenkino.", shadowOf(tts).lastSpokenText); assertFalse(a.isFinishing) }
    }

    /** Mit Aufnahmen steht die Erzählerin zuoberst und spricht auch dort, wo das Gerät kein Deutsch kann. */
    @Test fun theNarratorComesFirst() {
        val folder = java.nio.file.Files.createTempDirectory("stimme").toFile(); File(folder, "index.txt").writeText((app.meinplayer.spiel.units(app.meinplayer.spiel.SAMPLE) + "Willkommen im Heldenkino.").joinToString("\n") { app.meinplayer.spiel.key(it) + " 500" })
        Takes.folder = folder; device(); open(); waitFor("Erzählerin"); waitFor("Stimme 2"); sheetShot("spielen-stimme-erzaehlerin")
        fun chosen(name: String) = ui.onNode(androidx.compose.ui.test.hasText(name) and androidx.compose.ui.test.isSelectable()).assertIsSelected()
        chosen("Erzählerin"); ui.onNodeWithText("Stimme 1").performClick(); ui.waitForIdle(); chosen("Stimme 1"); assertEquals(app.meinplayer.spiel.SAMPLE, shadowOf(spoken).lastSpokenText)
        ui.onNodeWithText("Erzählerin").performClick(); ui.waitForIdle(); chosen("Erzählerin"); assertTrue(shadowOf(spoken).isStopped)
        val before = spoken; ui.runOnUiThread { graph.switchProfile(kid) }
        cinema { a -> val end = System.currentTimeMillis() + 5000; while (!a.ears.speaking && System.currentTimeMillis() < end) { Thread.sleep(10); shadowOf(android.os.Looper.getMainLooper()).idle() }; assertTrue(a.ears.speaking); assertTrue("Dafür startet keine Stimme des Geräts", before === spoken) }
        folder.deleteRecursively()
    }
    @Test fun withoutAGermanVoiceItSaysSo() { device(german = false); open(); waitFor("keine deutsche Stimme"); ui.onAllNodesWithText("Stimme 1").assertCountEquals(0); ui.onAllNodesWithText("Weitere Stimmen laden").assertCountEquals(0) }
}
