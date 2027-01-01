package app.meinplayer.inselretter

import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createComposeRule
import app.meinplayer.spiel.Baker
import app.meinplayer.spiel.Key
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Bilder aller Seiten in jeder Bildschirmgrösse: spiele/inselretter/build/outputs/roborazzi */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PicturesTest {
    @get:Rule val ui = createComposeRule()
    private val shelf = FakeShelf()
    private lateinit var play: Play
    @Before fun sync() { Baker.direct = true }
    @After fun back() { Baker.direct = false }

    private fun shot(name: String) { ui.mainClock.advanceTimeBy(64); ui.onNode(isRoot()).captureRoboImage("${System.getProperty("bilder")}/$name.png") }
    private fun run(ticks: Int) = repeat(ticks) { play.step() }
    private fun press(k: Btn, n: Int = 0) = if (play.keys) play.press(Id(k, n)) else play.tap(Id(k, n))
    private fun open(tv: Boolean, state: State?, calm: Boolean = false) { ui.mainClock.autoAdvance = false; shelf.state = state; play = Play(shelf, FakeEars(), calm, tv = tv); ui.setContent { Islands(play, tv, null) } }
    /** Legt den Weg, den der Löser findet, damit auf den Bildern wirklich gefahren wird. */
    private fun solve(leave: Int = 0) { val t = play.trip!!; for ((who, q) in play.isle!!.solve(t.crew, play.times)!!.dropLast(leave)) { if (play.trip!!.active != who) press(Btn.FACE, who); if (q.go == Go.TAKE) press(Btn.TAKE) else press(Btn.ARROW, q.go.ordinal); repeat(q.n - 1) { press(Btn.TIMES) } } }
    private fun until(what: () -> Boolean) { var n = 0; while (!what() && n++ < 9000) play.step() }
    private fun act(a: Act, part: Float) { until { play.mode != Mode.DRIVE || play.tour!!.beats[play.beat].let { it.act == a && play.beatTick >= it.ticks * part } } }

    private fun pages(name: String, tv: Boolean) {
        open(tv, FULL); run(40); shot("$name-01-hallo")
        press(Btn.START); run(60); shot("$name-02-heimat")
        press(Btn.SEA); shot("$name-03-seekarte"); press(Btn.PREV); shot("$name-04-seekarte")
        press(Btn.MISSION, 7); run(30); shot("$name-05-wahl"); press(Btn.HELPER, 0); press(Btn.CHECK); run(60); shot("$name-06-plan")
        solve(1); if (tv) play.key(Key.DOWN); run(20); shot("$name-07-weg"); press(Btn.GO); act(Act.MOVE, .5f); run(120); shot("$name-08-fahrt")
        until { play.mode == Mode.PLAN }; run(30); shot("$name-09-fast"); press(Btn.HINT); shot("$name-10-hinweis"); press(Btn.ARROW, play.isle!!.solve(play.trip!!.crew, false, play.scene!!)!![0].second.go.ordinal); press(Btn.GO); act(Act.HELP, .5f); shot("$name-11-hilfe"); until { play.mode == Mode.JOY }; run(90); shot("$name-12-freude")
        press(Btn.HOME); press(Btn.HOME); press(Btn.SHELF); shot("$name-13-regal"); press(Btn.ISLE, 1); run(30); shot("$name-14-karte"); press(Btn.EDIT); run(30); press(Btn.BRUSH, Paint.BRIDGE.ordinal); if (tv) { play.key(Key.LEFT); play.key(Key.LEFT); play.key(Key.LEFT) }; shot("$name-15-bauen")
        press(Btn.HOME); press(Btn.HOME); press(Btn.HOME); press(Btn.MOON); shot("$name-16-frage"); press(Btn.FINISH); run(400); shot("$name-17-nacht")
    }

    private fun go(mission: Int) { while (mission !in play.onChart) press(Btn.NEXT); press(Btn.MISSION, mission); if (play.mode == Mode.CREW) { for ((i, h) in MISSIONS[mission].best.withIndex()) if (play.trip!!.crew[i] != h) press(Btn.HELPER, h.ordinal); press(Btn.CHECK) } }
    private fun chart() { press(Btn.HOME) }
    /** Alles, was unterwegs geschehen kann, einmal im Bild. */
    @Test @Config(sdk = [34], qualifiers = "w960dp-h600dp-land-213dpi") fun szenen() {
        open(false, null); run(40); shot("szene-00"); press(Btn.START); shot("szene-01-erstes"); press(Btn.CHECK); run(30); shot("szene-02-erster-plan"); press(Btn.HOME); play.press(Id(Btn.SEA))
        go(5); solve(); press(Btn.GO); act(Act.BOARD, .4f); shot("szene-03-einsteigen"); act(Act.MOVE, .5f); shot("szene-04-mitfahren"); act(Act.HOME, .5f); shot("szene-05-daheim"); until { play.mode == Mode.JOY }; chart()
        go(8); solve(); press(Btn.GO); act(Act.SAIL, .5f); shot("szene-06-faehre"); until { play.mode == Mode.JOY }; chart()
        go(12); press(Btn.CREW); press(Btn.HELPER, 0); press(Btn.CHECK); repeat(3) { press(Btn.ARROW, Go.RIGHT.ordinal) }; press(Btn.GO); act(Act.WALL, .6f); shot("szene-07-fels"); until { play.mode == Mode.PLAN }; run(20); shot("szene-08-ueberlegen"); press(Btn.CREW); press(Btn.HELPER, 2); press(Btn.CHECK); press(Btn.ERASE); press(Btn.ERASE); press(Btn.ERASE); solve(); press(Btn.GO); run(110); shot("szene-09-klettern"); until { play.mode == Mode.JOY }; chart()
        go(13); solve(); press(Btn.GO); act(Act.DIG, .4f); shot("szene-10-graben"); until { play.mode == Mode.JOY }; chart(); go(14); shot("szene-11-zugbruecke"); solve(); press(Btn.GO); act(Act.CRANK, .75f); shot("szene-12-kurbel"); until { play.mode == Mode.JOY }; chart()
        go(20); solve(); shot("szene-13-mal"); press(Btn.GO); act(Act.TAKE, .5f); shot("szene-14-apfel"); act(Act.GIVE, .4f); shot("szene-15-geben"); until { play.mode == Mode.JOY }; chart()
        go(24); solve(); press(Btn.GO); act(Act.LIGHT, .5f); shot("szene-16-nebel"); until { play.mode == Mode.JOY }; shot("szene-17-licht"); chart()
        go(26); solve(1); shot("szene-18-zu-zweit"); press(Btn.GO); run(300); shot("szene-19-zu-zweit"); until { play.mode != Mode.DRIVE }; chart(); go(29); shot("szene-20-letzter"); chart(); press(Btn.HOME)
        press(Btn.SHELF); shot("szene-21-neu"); for (c in listOf(cell(7, 2), cell(7, 3), cell(7, 4))) { play.stroke(c, true); play.lift() }; press(Btn.PLAY); run(20); shot("szene-21-platz"); press(Btn.BRUSH, Paint.TREE.ordinal); press(Btn.BRUSH, Paint.BEAST.ordinal); repeat(4) { press(Btn.BRUSH, Paint.BEAST.ordinal) }; play.stroke(cell(7, 3), true); play.lift(); press(Btn.BRUSH, Paint.TREE.ordinal); for (c in listOf(cell(7, 2), cell(6, 3), cell(7, 4))) { play.stroke(c, true); play.lift() }; press(Btn.PLAY); run(20); shot("szene-22-bruecke"); press(Btn.MEND); run(20); shot("szene-23-gebaut"); press(Btn.DICE); run(20); shot("szene-24-ueberraschung")
    }

    @Test @Config(sdk = [34], qualifiers = "w960dp-h600dp-land-213dpi") fun tablet() = pages("tablet", false)
    @Test @Config(sdk = [34], qualifiers = "w960dp-h540dp-land-hdpi") fun cardByDay() = card("karte-tag") { run(330) }
    @Test @Config(sdk = [34], qualifiers = "w960dp-h540dp-land-hdpi") fun cardByNight() = card("karte-nacht") { play.back(); run(400) }
    private fun card(name: String, then: () -> Unit) { ui.mainClock.autoAdvance = false; shelf.state = FULL; play = Play(shelf, FakeEars(), false); then(); ui.setContent { Islands(play, tv = false, buttons = false) }; shot(name) }
    /** Zuletzt gewartet, dann der Abend. */
    @Test @Config(sdk = [34], qualifiers = "w960dp-h600dp-land-213dpi") fun evening() { ui.mainClock.autoAdvance = false; shelf.state = FULL; play = Play(shelf, FakeEars(), false, over = true); ui.setContent { Islands(play, false) }; play.greet(); run(400); shot("abend") }

    @Test @Config(sdk = [34], qualifiers = "w1280dp-h800dp-land-mdpi") fun gross() = pages("gross", false)
    @Test @Config(sdk = [34], qualifiers = "w800dp-h360dp-land-xhdpi") fun handy() = pages("handy", false)
    @Test @Config(sdk = [34], qualifiers = "w800dp-h1280dp-port-mdpi") fun hochkant() = pages("hochkant", false)
    @Test @Config(sdk = [34], qualifiers = "w841dp-h701dp-land-xhdpi") fun aufgeklappt() = pages("fold", false)
    @Test @Config(sdk = [34], qualifiers = "w960dp-h540dp-land-television-xhdpi") fun fernseher() = pages("tv", true)
    /** Aufgeklappt und aufrecht: fast quadratisch und eine Spur höher als breit. Daran ist die Anordnung schon einmal zerbrochen. */
    @Test @Config(sdk = [34], qualifiers = "w852dp-h883dp-port-hdpi") fun aufgeklapptAufrecht() = pages("foldhoch", false)
    @Test @Config(sdk = [34], qualifiers = "w768dp-h1024dp-port-mdpi") fun dreiZuVier() = pages("dreizuvier", false)
    @Test @Config(sdk = [34], qualifiers = "w412dp-h915dp-port-mdpi") fun handyHochkant() = pages("handyhoch", false)
    @Test @Config(sdk = [34], qualifiers = "w480dp-h640dp-port-mdpi") fun geteilt() = pages("geteilt", false)
    @Test @Config(sdk = [34], qualifiers = "w480dp-h600dp-port-mdpi") fun halbesTablet() = pages("halbestablet", false)
}
