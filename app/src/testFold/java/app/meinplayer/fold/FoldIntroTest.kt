package app.meinplayer.fold

import android.view.KeyEvent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.click
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import app.meinplayer.AppRobot
import app.meinplayer.ui.Intro
import app.meinplayer.ui.IntroDay
import app.meinplayer.ui.IntroFilm
import app.meinplayer.ui.LocalBehindFilm
import app.meinplayer.ui.WithIntro
import app.meinplayer.ui.introFor
import app.meinplayer.ui.seen
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/** Einmal am Tag der ganze Vorspann, sonst nur kurz das Logo. Darunter steht die App schon bereit. */
class FoldIntroTest : AppRobot() {
    private var touched = 0; private var back = 0; private var composed = 0; private var focused = false; private var behind = false

    /** @param real mit dem echten Film, der hier kein Bild zeigt; sonst bestimmt der Test, wann es da ist */
    private fun show(intro: Intro, real: Boolean = false) {
        ui.mainClock.autoAdvance = false
        ui.runOnUiThread {
            ui.activity.setContentView(androidx.compose.ui.platform.ComposeView(ui.activity).apply { setContent {
                WithIntro(intro, { if (real) IntroFilm(intro, it) else Box(it) }) {
                    BackHandler { back++ }
                    behind = LocalBehindFilm.current
                    val focus = remember { FocusRequester() }
                    LaunchedEffect(Unit) { composed++; focus.requestFocus() }
                    Column(Modifier.fillMaxSize().clickable { touched++ }) { Text("Darunter", Modifier.focusRequester(focus).onFocusChanged { if (it.isFocused) focused = true }.clickable { touched++ }) }
                }
            } })
        }
        frames(3)
    }
    private fun frames(n: Int) = repeat(n) { ui.waitForIdle(); ui.mainClock.advanceTimeByFrame() }
    private fun picture(intro: Intro) { ui.runOnUiThread { intro.started = true; intro.pictured = true }; frames(3) }
    private fun key(code: Int) = ui.runOnUiThread { ui.activity.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, code)); ui.activity.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, code)) }

    @Test fun appWaitsReadyUnderTheFilm() {
        val intro = Intro(true, beneath = true)
        show(intro)
        assertEquals("Erst kommt das Bild", 0, composed)
        picture(intro)
        assertEquals(1, composed); assertTrue(behind); assertFalse("Der Film behält die Tasten", focused)
        ui.onAllNodesWithText("Darunter").assertCountEquals(0)
        ui.onRoot().performTouchInput { click() }
        frames(3)
        assertEquals(0, touched); assertEquals(Intro.Phase.LEAVING, intro.phase)
        frames(40)
        assertEquals(Intro.Phase.OVER, intro.phase)
        assertEquals("Nicht nochmals von vorn aufgebaut", 1, composed); assertFalse(behind)
        ui.onNodeWithText("Darunter").performClick(); frames(3)
        assertEquals(1, touched)
    }

    @Test fun keysOnlySkip() {
        val intro = Intro(true, beneath = true)
        show(intro); picture(intro)
        key(KeyEvent.KEYCODE_ENTER); frames(3)
        assertEquals(Intro.Phase.LEAVING, intro.phase); assertEquals(0, touched)
    }

    @Test fun backOnlySkips() {
        val intro = Intro(true, beneath = true)
        show(intro, real = true)
        assertEquals(Intro.Phase.PLAYING, intro.phase)
        picture(intro)
        ui.runOnUiThread { ui.activity.onBackPressedDispatcher.onBackPressed() }; frames(3)
        assertEquals(0, back); assertEquals(Intro.Phase.LEAVING, intro.phase)
        frames(40)
        ui.runOnUiThread { ui.activity.onBackPressedDispatcher.onBackPressed() }
        assertEquals("Danach gehört Zurück wieder der App", 1, back)
    }

    @Test fun shortOneIsGoneAfterASecond() {
        val intro = Intro(true, short = true, beneath = true)
        show(intro); picture(intro)
        ui.mainClock.advanceTimeBy(600); assertEquals(Intro.Phase.PLAYING, intro.phase)
        ui.mainClock.advanceTimeBy(700); frames(2); assertEquals(Intro.Phase.OVER, intro.phase)
    }

    @Test fun fullOneKeepsItsLength() {
        val intro = Intro(true, beneath = true)
        show(intro); picture(intro)
        ui.mainClock.advanceTimeBy(4_000); assertEquals(Intro.Phase.PLAYING, intro.phase)
        ui.mainClock.advanceTimeBy(700); frames(2); assertEquals(Intro.Phase.OVER, intro.phase)
    }

    /** Ohne [Intro.beneath], also in allen anderen Apps, bleibt es wie bisher. */
    @Test fun othersBuildAfterwards() {
        val intro = Intro(true)
        show(intro); picture(intro)
        assertEquals(0, composed)
        ui.runOnUiThread { intro.skip() }; frames(3)
        assertEquals(1, composed)
    }

    @Test fun oncePerDayInFull() {
        val day = IntroDay(ui.activity)
        val monday = LocalDate.of(2027, 1, 4)
        assertTrue(day.full(monday)); day.seen(monday)
        assertFalse(IntroDay(ui.activity).full(monday)); assertTrue(day.full(monday.plusDays(1)))

        fun start() = introFor(graph.also { seen = false; Intro.enabled = true }, null)
        start().let { assertFalse("Der erste heute", it.short); assertTrue(it.beneath); it.skip() }
        // Ging er nur kaputt, hat ihn niemand gesehen.
        start().let { assertFalse(it.short); it.skip(); it.started = true }
        start().let { assertFalse("Zu spät gekommen, nie gesehen", it.short); it.wave() }
        start().let { assertTrue("Weggetippt gilt als gesehen", it.short); assertEquals(Intro.Phase.PLAYING, it.phase) }
        day.seen(LocalDate.now().minusDays(1))
        start().let { assertFalse(it.short); it.started = true }
        assertTrue(start().short)
        ui.runOnUiThread { graph.user.settings { it.copy(intro = false) } }
        assertEquals("Abgeschaltet bleibt abgeschaltet", Intro.Phase.OVER, start().phase)
        seen = false; Intro.enabled = false
    }
}
