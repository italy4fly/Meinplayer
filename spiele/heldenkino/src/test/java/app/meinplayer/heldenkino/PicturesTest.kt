package app.meinplayer.heldenkino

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

/** Bilder aller Seiten in jeder Bildschirmgrösse: spiele/heldenkino/build/outputs/roborazzi */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PicturesTest {
    @get:Rule val ui = createComposeRule()
    private val shelf = FakeShelf()
    private lateinit var play: Play
    @Before fun sync() { Baker.direct = true }
    @After fun back() { Baker.direct = false }

    private fun shot(name: String) { ui.mainClock.advanceTimeBy(48); ui.onNode(isRoot()).captureRoboImage("${System.getProperty("bilder")}/$name.png") }
    private fun run(ticks: Int) = repeat(ticks) { play.step() }
    private fun press(k: Btn, n: Int = 0) = if (play.keys) { play.press(Id(k, n)) } else play.tap(Id(k, n))
    private fun open(tv: Boolean, state: State?, calm: Boolean = false) { ui.mainClock.autoAdvance = false; shelf.state = state; play = Play(shelf, FakeEars(), calm, tv = tv); ui.setContent { Cinema(play, tv, null) } }

    private fun pages(name: String, tv: Boolean) {
        open(tv, FULL); run(40); shot("$name-01-hallo")
        press(Btn.START); shot("$name-02-foyer")
        press(Btn.WORKSHOP); shot("$name-03-helden"); press(Btn.HERO, 3); run(150); shot("$name-04-held")
        press(Btn.EDIT); shot("$name-05-werkstatt"); press(Btn.AREA, Area.HAIR.ordinal); press(Btn.MORE); if (tv) play.key(Key.RIGHT); run(30); shot("$name-06-haare")
        press(Btn.AREA, Area.EMBLEM.ordinal); press(Btn.MORE); run(90); shot("$name-07-zeichen"); press(Btn.OPTION, Emblem.OWN.ordinal); for (i in listOf(4 to 0, 3 to 1, 4 to 1, 2 to 2, 3 to 2, 1 to 3, 2 to 3, 3 to 4, 4 to 5, 4 to 6)) { play.stroke(i.first, i.second, true); play.lift() }; if (tv) { play.key(Key.DOWN); play.key(Key.LEFT) }; shot("$name-08-malen"); press(Btn.DONE)
        press(Btn.AREA, Area.NAME.ordinal); shot("$name-09-name"); press(Btn.DONE); press(Btn.STAR); run(200); shot("$name-10-comic")
        press(Btn.TAB, Tab.DEED.ordinal); press(Btn.PANEL, 1); shot("$name-11-leer"); press(Btn.OPTION, Deed.COMFORT.ordinal); press(Btn.TAB, Tab.GUEST.ordinal); press(Btn.OPTION, Guest.OCTOPUS.ordinal); run(330); if (tv) play.key(Key.RIGHT); shot("$name-12-gast")
        press(Btn.TAB, Tab.CAST.ordinal); press(Btn.OPTION, 2); press(Btn.PANEL, 2); press(Btn.DICE); press(Btn.NEW); press(Btn.OPTION, Deed.PARTY.ordinal); run(600); shot("$name-13-vier")
        press(Btn.HOME); press(Btn.SHELF); shot("$name-14-regal"); press(Btn.REEL, play.reels.indexOfFirst { it.id == 1 }); shot("$name-15-plakat")
        press(Btn.WATCH); play.pause(); shot("$name-16-pause"); play.back(); play.back(); play.back(); press(Btn.MOON); shot("$name-17-frage"); press(Btn.FINISH); run(500); shot("$name-18-nacht")
    }

    /** Der allererste Start: leeres Kino, graue Puppe, der erste Held, der erste Film. */
    @Test @Config(sdk = [34], qualifiers = "w960dp-h600dp-land-213dpi") fun anfang() {
        open(false, null); run(60); shot("anfang-1"); press(Btn.START); shot("anfang-2"); press(Btn.OPTION, 1); run(20); shot("anfang-3")
    }

    /** Die Karten auf der Seite „Spielen“ in MeinPlayer; app/src/spielen/res/drawable-nodpi stammt von hier. */
    @Test @Config(sdk = [34], qualifiers = "w960dp-h540dp-land-hdpi") fun cardByDay() = card("karte-tag") { run(330) }
    @Test @Config(sdk = [34], qualifiers = "w960dp-h540dp-land-hdpi") fun cardByNight() = card("karte-nacht") { play.back(); run(400) }
    private fun card(name: String, then: () -> Unit) { ui.mainClock.autoAdvance = false; shelf.state = FULL; play = Play(shelf, FakeEars(), false); then(); ui.setContent { Cinema(play, tv = false, buttons = false) }; shot(name) }

    /** Ein ganzer Film als Bilderfolge. */
    @Test @Config(sdk = [34], qualifiers = "w960dp-h600dp-land-213dpi") fun film() {
        open(false, FULL); press(Btn.START); press(Btn.SHELF); press(Btn.REEL); press(Btn.WATCH); var n = 0
        shot("film-00"); fun to(a: Act, at: Int, tick: Int) { while (play.show!!.let { it.act != a || it.at != at || it.tick < tick } && n++ < 9000) { play.step(); if (n % 60 == 0) ui.mainClock.advanceTimeBy(16) } }
        to(Act.OPEN, 0, 70); shot("film-01"); to(Act.OPEN, 0, 180); shot("film-02"); to(Act.NEAR, 0, 40); shot("film-03")
        for (i in 0..3) { to(Act.PLAY, i, 60); shot("film-1$i-a"); to(Act.PLAY, i, play.show!!.beat.act + 130); shot("film-1$i-b"); to(Act.PLAY, i, play.show!!.beat.act + 260); shot("film-1$i-c") }
        to(Act.FAR, 3, 40); shot("film-20"); to(Act.BOW, 3, 118); shot("film-21"); to(Act.BOW, 3, 300); shot("film-22"); to(Act.CLOSE, 3, 60); shot("film-23")
    }

    @Test @Config(sdk = [34], qualifiers = "w960dp-h600dp-land-213dpi") fun tablet() = pages("tablet", false)
    @Test @Config(sdk = [34], qualifiers = "w1280dp-h800dp-land-mdpi") fun gross() = pages("gross", false)
    @Test @Config(sdk = [34], qualifiers = "w960dp-h540dp-land-television-xhdpi") fun fernseher() = pages("tv", true)
    @Test @Config(sdk = [34], qualifiers = "w800dp-h360dp-land-xhdpi") fun handy() = pages("handy", false)
    @Test @Config(sdk = [34], qualifiers = "w800dp-h1280dp-port-mdpi") fun hochkant() = pages("hochkant", false)
    @Test @Config(sdk = [34], qualifiers = "w841dp-h701dp-land-xhdpi") fun aufgeklappt() = pages("fold", false)
    /** Aufgeklappt und aufrecht: fast quadratisch und eine Spur höher als breit. Daran ist die Anordnung schon einmal zerbrochen. */
    @Test @Config(sdk = [34], qualifiers = "w852dp-h883dp-port-hdpi") fun aufgeklapptAufrecht() = pages("foldhoch", false)
}
