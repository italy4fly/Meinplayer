package app.abyssal

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Rect
import androidx.activity.ComponentActivity
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.test.core.app.ApplicationProvider
import androidx.window.layout.FoldingFeature
import androidx.window.layout.WindowLayoutInfo
import androidx.window.testing.layout.FoldingFeature
import androidx.window.testing.layout.TestWindowLayoutInfo
import app.abyssal.game.GameEngine
import app.abyssal.game.Helm
import app.abyssal.game.Phase
import app.abyssal.fold.resolveDeckLayout
import app.abyssal.ui.AbyssalApp
import app.abyssal.ui.currentFold
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.IntSize
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Prüft die drei Layouts in den Massen des Pixel Fold und legt Bilder unter build/screenshots ab. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36])
class LayoutTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private val feedback = FakeFeedback()
    private val vm by lazy { GameViewModel(ApplicationProvider.getApplicationContext<Application>(), feedback) }
    private val info = MutableStateFlow(WindowLayoutInfo(emptyList()))

    private lateinit var inputMode: androidx.compose.ui.input.InputModeManager

    private fun show() {
        rule.mainClock.autoAdvance = false
        rule.setContent {
            inputMode = androidx.compose.ui.platform.LocalInputModeManager.current
            AbyssalApp(vm, info)
        }
        frames(3)
    }

    private fun frames(n: Int) = repeat(n) { rule.mainClock.advanceTimeByFrame(); rule.waitForIdle() }

    private fun fold(state: FoldingFeature.State, orientation: FoldingFeature.Orientation, bounds: Rect) {
        info.value = TestWindowLayoutInfo(listOf(FoldingFeature(rule.activity, center = if (orientation == FoldingFeature.Orientation.HORIZONTAL) bounds.top else bounds.left, size = 0, state = state, orientation = orientation)))
    }

    private fun shot(name: String) {
        val dir = File("build/screenshots").apply { mkdirs() }
        File(dir, "$name.png").outputStream().use { rule.onRoot().captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    /** Fährt ein Stück und pingt, damit die Bilder echte Spielszenen zeigen. */
    private fun play() {
        vm.start()
        repeat(60) { vm.onFrame(0.05f) }
        vm.ping()
        repeat(30) { vm.onFrame(0.05f) }
        vm.ping()
        frames(2)
    }

    @Test @Config(qualifiers = INNER_LANDSCAPE)
    fun tabletopTrenntAnDerFalz() {
        show()
        val size = rule.activity.window.decorView.let { it.width to it.height }
        val y = size.second / 2
        fold(FoldingFeature.State.HALF_OPENED, FoldingFeature.Orientation.HORIZONTAL, Rect(0, y, size.first, y))
        frames(3)
        shot("tabletop-briefing")
        play()
        shot("tabletop")
        val viewport = rule.onNodeWithTag("viewport").fetchSemanticsNode().boundsInRoot
        val console = rule.onNodeWithTag("console").fetchSemanticsNode().boundsInRoot
        val hinge = rule.onNodeWithTag("hinge").fetchSemanticsNode().boundsInRoot
        assertEquals(y.toFloat(), viewport.bottom, 1.5f)
        assertEquals(y.toFloat(), hinge.center.y, 1.5f)
        assertTrue(console.top >= hinge.bottom - 1f)
        for (label in listOf("Aktiv-Ping", "Scan-Strahl", "Pause")) {
            val node = rule.onNodeWithText(label).assertIsDisplayed().assertHasClickAction()
            assertTrue(node.fetchSemanticsNode().boundsInRoot.top >= hinge.bottom)
        }
        rule.onNodeWithText("Pause").performClick()
        frames(2)
        assertEquals(Phase.PAUSED, vm.state.value.phase)
        shot("tabletop-pause")
    }

    @Test @Config(qualifiers = INNER_PORTRAIT)
    fun aufgeklapptZeigtKarteLogbuchUndAusbau() {
        show()
        shot("aufgeklappt-briefing")
        play()
        for (label in listOf("Sektorkarte", "Logbuch", "Ausbau", "Aktiv-Ping", "Energie")) rule.onNodeWithText(label).assertIsDisplayed()
        assertEquals(Helm.MANUAL, vm.state.value.helm)
        shot("aufgeklappt")
        rule.onNodeWithText("Aktiv-Ping").assertIsDisplayed()
    }

    /** Wie auf dem Gerät: Eine Meldung mitten in der Drehung geht verloren, erst eine neue Anmeldung liefert die Falz. */
    @Test @Config(qualifiers = INNER_PORTRAIT)
    fun falzWirdNachDemDrehenNeuAbgefragt() {
        var registered = 0
        val source = kotlinx.coroutines.flow.channelFlow {
            check(registered++ == 0) { "Alte Anmeldung bestand noch" }
            send(info.value)
            try { kotlinx.coroutines.awaitCancellation() } finally { registered-- }
        }
        val window = object : androidx.compose.ui.platform.WindowInfo {
            override val isWindowFocused = true
            override var containerSize by androidx.compose.runtime.mutableStateOf(IntSize(2076, 2152))
        }
        var fold: WindowLayoutInfo? = null
        rule.setContent {
            androidx.compose.runtime.CompositionLocalProvider(androidx.compose.ui.platform.LocalWindowInfo provides window) { fold = currentFold(source) }
        }
        rule.waitForIdle()
        assertEquals(0, fold!!.displayFeatures.size)
        fold(FoldingFeature.State.HALF_OPENED, FoldingFeature.Orientation.HORIZONTAL, Rect(0, 1038, 2152, 1038))
        window.containerSize = IntSize(2152, 2076)
        rule.waitForIdle()
        assertEquals(1, fold!!.displayFeatures.size)
    }

    /** Eine Falz, die noch zur alten Fenstergrösse gehört, darf das Pult nicht aus dem Bild schieben. */
    @Test
    fun falzAusserhalbDesFenstersZaehltNicht() {
        fold(FoldingFeature.State.HALF_OPENED, FoldingFeature.Orientation.HORIZONTAL, Rect(0, 1038, 100, 1038))
        val layout = resolveDeckLayout(IntSize(2152, 900), false, info.value, app.abyssal.fold.LayoutOverride.AUTO)
        assertEquals(app.abyssal.fold.DeckLayout.Expanded(), layout)
    }

    @Test @Config(qualifiers = INNER_PORTRAIT)
    fun buchhaltungTeiltAnSenkrechterFalz() {
        show()
        val x = rule.activity.window.decorView.width / 2
        fold(FoldingFeature.State.HALF_OPENED, FoldingFeature.Orientation.VERTICAL, Rect(x, 0, x, 100))
        play()
        assertEquals(x.toFloat(), rule.onNodeWithTag("viewport").fetchSemanticsNode().boundsInRoot.right, 1.5f)
        shot("buchhaltung")
        vm.setPaused(true)
        frames(2)
        assertTrue(rule.onNodeWithText("Weiter").fetchSemanticsNode().boundsInRoot.left >= x)
    }

    @Test @Config(qualifiers = COVER)
    fun zugeklapptUebernimmtDerAutopilot() {
        show()
        shot("cover-briefing")
        play()
        assertEquals(Helm.AUTOPILOT, vm.state.value.helm)
        for (label in listOf("Drohne aussenden", "Not-Reparatur", "Energie sparen")) rule.onNodeWithText(label).assertIsDisplayed()
        shot("cover")
        rule.onNodeWithText("Drohne aussenden").performClick()
        frames(2)
        assertTrue(vm.state.value.droneTime != null)
        vm.changeSettings { it.copy(coverAutopilot = false) }
        val before = vm.state.value.distance
        repeat(100) { vm.onFrame(0.05f) }
        assertEquals(Helm.HOLD, vm.state.value.helm)
        assertTrue(vm.state.value.distance - before < 5f)
    }

    @Test @Config(qualifiers = COVER_LANDSCAPE)
    fun aussendisplayQuer() {
        show()
        play()
        rule.onNodeWithText("Drohne aussenden").assertIsDisplayed()
        shot("cover-quer")
    }

    @Test @Config(qualifiers = INNER_PORTRAIT)
    fun faltenErhaeltDasLaufendeSpiel() {
        show()
        play()
        val before = vm.state.value
        RuntimeEnvironment.setQualifiers(COVER)
        rule.activityRule.scenario.onActivity { it.onConfigurationChanged(it.resources.configuration) }
        frames(3)
        vm.onLayout(cover = true)
        assertEquals(Helm.AUTOPILOT, vm.state.value.helm)
        vm.onLayout(cover = false)
        val after = vm.state.value
        assertEquals(Phase.RUNNING, after.phase)
        assertEquals(before.sector.canyon, after.sector.canyon)
        assertTrue(after.distance >= before.distance)
        assertEquals(before.battery, after.battery, 1f)
        assertEquals(before.throttle, after.throttle, 0f)
    }

    @Test @Config(qualifiers = INNER_PORTRAIT)
    fun auswertungUndNaechsterSektor() {
        show()
        play()
        while (vm.state.value.phase == Phase.RUNNING) {
            vm.onLayout(cover = true) // Autopilot fährt ins Ziel.
            vm.onFrame(0.05f)
        }
        assertEquals(Phase.SECTOR_CLEARED, vm.state.value.phase)
        frames(2)
        shot("auswertung")
        rule.onNodeWithText("Weiter in Sektor 2").performClick()
        frames(2)
        assertEquals(2, vm.state.value.sector.number)
        assertEquals(Phase.RUNNING, vm.state.value.phase)
    }

    @Test @Config(qualifiers = INNER_LANDSCAPE)
    fun tiefenflaecheStelltBeimLoslassenZurueck() {
        show()
        play()
        val pad = rule.onNodeWithContentDescription("Tiefensteuerung")
        pad.performTouchInput { down(0, percentOffset(0.5f, 0.85f)) }
        frames(2)
        assertTrue(vm.state.value.dive > 0.5f)
        // Umgreifen: zweiter Finger dazu, erster weg.
        pad.performTouchInput { down(1, percentOffset(0.6f, 0.9f)); up(0) }
        frames(2)
        assertTrue(vm.state.value.dive > 0.5f)
        pad.performTouchInput { up(1) }
        frames(2)
        assertEquals(0f, vm.state.value.dive, 0f)
    }

    @Test @Config(qualifiers = COVER)
    fun spielstandUeberlebtProzessende() {
        vm.start()
        repeat(40) { vm.onFrame(0.05f) }
        vm.onStop(0)
        val restored = GameViewModel(ApplicationProvider.getApplicationContext<Application>(), FakeFeedback())
        assertEquals(GameEngine.setPaused(vm.state.value, true), restored.state.value)
    }

    @Test @Config(qualifiers = INNER_LANDSCAPE)
    fun debugSchalterErzwingtLayouts() {
        show()
        vm.start()
        for ((option, tag) in listOf(app.abyssal.fold.LayoutOverride.TABLETOP to true, app.abyssal.fold.LayoutOverride.COVER to false)) {
            vm.changeSettings { it.copy(layoutOverride = option) }
            frames(2)
            assertEquals(if (tag) 1 else 0, rule.onAllNodesWithContentDescription("Schub").fetchSemanticsNodes().size)
        }
    }

    @Test @Config(qualifiers = INNER_PORTRAIT)
    fun schubhebelSpringtBeimAnfassenNicht() {
        show()
        play()
        val pad = rule.onNodeWithContentDescription("Schub")
        for (level in listOf(0f, 0.5f, 1f)) {
            vm.setThrottle(level)
            frames(2)
            pad.performTouchInput {
                // Titelzeile über der Fläche, dann Rand, dann Weg des Griffs.
                val inset = 40f * 390 / 160
                val top = height - 164f * 390 / 160
                down(androidx.compose.ui.geometry.Offset(centerX, top + inset + (height - top - 2 * inset) * (1 - level)))
                up()
            }
            frames(2)
            assertEquals(level, vm.state.value.throttle, 0.101f)
        }
    }

    @Test @Config(qualifiers = INNER_PORTRAIT)
    fun sparmodusIstAufgeklapptAbschaltbar() {
        show()
        play()
        vm.toggleEconomy()
        frames(2)
        rule.onNodeWithText("Sparmodus aktiv").performClick()
        frames(2)
        assertFalse(vm.state.value.economy)
    }

    @Test @Config(qualifiers = INNER_PORTRAIT)
    fun menueVerdecktInstrumenteFuerBedienungshilfen() {
        show()
        play()
        vm.setPaused(true)
        frames(2)
        rule.onNodeWithText("Aktiv-Ping").assertDoesNotExist()
        rule.onNodeWithText("Weiter").performClick()
        frames(2)
        assertEquals(Phase.RUNNING, vm.state.value.phase)
    }

    @Test @Config(qualifiers = INNER_PORTRAIT)
    fun menueIstMitTastaturBedienbar() {
        show()
        rule.runOnIdle { assertTrue(inputMode.requestInputMode(androidx.compose.ui.input.InputMode.Keyboard)) }
        play()
        vm.setPaused(true)
        frames(3)
        rule.onNodeWithText("Weiter").assertIsFocused()
        rule.onNodeWithText("Weiter").performKeyInput { pressKey(androidx.compose.ui.input.key.Key.DirectionDown) }
        frames(2)
        rule.onNodeWithText("Einsatz neu beginnen").assertIsFocused()
    }

    @Test @Config(qualifiers = INNER_PORTRAIT)
    fun pausiertNachAbwesenheitUndFokusverlust() {
        show()
        play()
        vm.onStop(1_000)
        vm.onStart(2_000)
        assertEquals("Kurzer Displaywechsel läuft durch", Phase.RUNNING, vm.state.value.phase)
        vm.onLayout(cover = true)
        vm.onStop(10_000)
        vm.onStart(3_600_000)
        vm.onFrame(3_590f) // Erstes Bild nach der Rückkehr
        assertEquals(Phase.RUNNING, vm.state.value.phase)
        vm.onLayout(cover = false)
        assertEquals(Phase.PAUSED, vm.state.value.phase)
        vm.setPaused(false)
        vm.onFocus(false)
        repeat(10) { vm.onFrame(0.05f) }
        assertEquals(Phase.RUNNING, vm.state.value.phase)
        repeat(10) { vm.onFrame(0.05f) }
        assertEquals(Phase.PAUSED, vm.state.value.phase)
    }

    @Test @Config(qualifiers = COVER, fontScale = 2f)
    fun aussendisplayMitGrosserSchrift() {
        show()
        play()
        shot("cover-schrift-200")
    }

    @Test @Config(qualifiers = "w411dp-h430dp-420dpi")
    fun aussendisplayGeteilt() {
        show()
        play()
        rule.onNodeWithText("Not-Reparatur").assertIsDisplayed()
        shot("cover-geteilt")
    }

    @Test @Config(qualifiers = COVER)
    fun testLayoutsPassenAufEinTelefon() {
        show()
        play()
        for (option in listOf(app.abyssal.fold.LayoutOverride.TABLETOP, app.abyssal.fold.LayoutOverride.EXPANDED)) {
            vm.changeSettings { it.copy(layoutOverride = option) }
            frames(3)
            rule.onNodeWithText("Pause").assertIsDisplayed()
            shot("telefon-${option.name.lowercase()}")
        }
    }

    private companion object {
        // 2076 × 2152 px bei 390 dpi und 1080 × 2342 px bei 420 dpi
        const val INNER_PORTRAIT = "w851dp-h882dp-port-390dpi"
        const val INNER_LANDSCAPE = "w882dp-h851dp-land-390dpi"
        const val COVER = "w411dp-h892dp-port-420dpi"
        const val COVER_LANDSCAPE = "w892dp-h411dp-land-420dpi"
    }
}
