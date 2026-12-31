package app.meinplayer.klotzhafen

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import app.meinplayer.spiel.Key
import com.github.takahirom.roborazzi.captureRoboImage
import androidx.compose.ui.test.isRoot
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Bilder aller Seiten in vier Grössen: klotzhafen/build/outputs/roborazzi */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PicturesTest {
    @get:Rule val ui = createComposeRule()
    private val shelf = FakeShelf()
    private lateinit var play: Play

    private fun shot(name: String) { ui.mainClock.advanceTimeBy(48); ui.onNode(isRoot()).captureRoboImage("${System.getProperty("bilder")}/$name.png") }
    private fun run(ticks: Int) = repeat(ticks) { play.step() }

    private fun pages(name: String, tv: Boolean) {
        ui.mainClock.autoAdvance = false
        shelf.states = listOf(Town.EMPTY, VILLAGE)
        play = Play(shelf, FakeEars(), calm = false, tv = tv)
        ui.setContent { Harbour(play, tv, hint = if (name == "handy") "Für die Eltern: Auf diesem Gerät ist keine deutsche Stimme eingerichtet.\nDas Spiel geht genauso gut ohne, alles ist mit Bildern erklärt." else null) }
        shot("$name-1-hallo")
        play.press(Tile.START); run(400); shot("$name-2-tag")
        play.choose(Kind.WINDOW.ordinal + 1)
        if (tv) { play.key(Key.UP); play.key(Key.LEFT); shot("$name-3-rahmen") } else { play.hover(10); shot("$name-3-ziehen"); play.leave() }
        play.choose(POT); if (tv) { while (play.zone != Zone.TRAY) play.key(Key.DOWN); while (play.trayAt != POT) play.key(Key.LEFT); play.key(Key.OK) }; shot("$name-4-farben"); play.paint(2)
        play.press(Top.IDEA); play.press(Top.IDEA); play.press(Top.KIRO); run(150); shot("$name-5-wunsch-kiro")
        run(180); shot("$name-6-kiro")
        play.choose(TAKE); if (tv) { play.key(Key.UP); play.key(Key.DOWN) }; shot("$name-7-wegnehmen")
        play.press(Top.MOON); shot("$name-8-pause"); play.press(Tile.GO_ON)
        // Neu angefangen: Die alte Stadt liegt in der Kiste, im Menü ist sie als kleines Bild zu sehen.
        play.press(Top.MOON); play.press(Tile.NEW); run(60); play.press(Top.MOON); if (tv) while (play.tileAt < play.tiles.lastIndex) play.key(Key.RIGHT); shot("$name-8-alte-stadt"); play.press(Tile.OLD); run(200)
        run(DAY + FADE / 2 - 900); shot("$name-9-abendrot")
        run(FADE); shot("$name-10-abend")
        play.press(Top.MOON); play.press(Tile.DONE); run(1300); shot("$name-11-nacht")
    }

    /** Der allererste Start: leeres Ufer, erstes Haus, erfüllter Wunsch, Kiro schwebt hinunter. */
    @Test @Config(sdk = [34], qualifiers = "w960dp-h600dp-land-213dpi") fun anfang() {
        ui.mainClock.autoAdvance = false
        play = Play(shelf, FakeEars(), calm = false)
        ui.setContent { Harbour(play, false) }
        shot("anfang-1"); play.press(Tile.START); shot("anfang-2")
        play.press(Top.IDEA); play.touch(5, 0); play.choose(Kind.WINDOW.ordinal + 1); play.paint(4); play.touch(5, 0)
        run(12); shot("anfang-3-faellt"); play.choose(Kind.ROOF.ordinal + 1); play.paint(0); play.touch(5, 0); run(90); shot("anfang-4-danke")
        play.choose(Kind.BRIDGE.ordinal + 1); play.touch(9, 0); play.choose(Kind.LONG.ordinal + 1); play.paint(1); play.touch(4, 0); play.touch(7, 3)
        play.choose(Kind.STONE.ordinal + 1); play.touch(8, 0); play.touch(8, 0); run(200); play.press(Top.KIRO)
        var n = 0; while (play.life.kiro.move != Move.CLIMB && n++ < 900) play.step(); run(12); shot("anfang-5-klettert")
        while (play.life.kiro.move != Move.GLIDE && n++ < 1800) play.step(); run(20); shot("anfang-6-schwebt")
        while (play.life.kiro.move != Move.RUN && n++ < 1800) play.step(); run(5); shot("anfang-7-rennt")
    }

    /** Das Bild für den Startbildschirm des Fernsehers; das mitgelieferte res/drawable-xhdpi/banner.png stammt von hier. */
    @Test @Config(sdk = [34], qualifiers = "w960dp-h540dp-land-television-xhdpi") fun banner() {
        ui.mainClock.autoAdvance = false; shelf.states = listOf(VILLAGE)
        play = Play(shelf, FakeEars(), calm = false); run(200); ui.setContent { Harbour(play, tv = false, buttons = false) }; shot("banner")
    }

    /** Die Karten auf der Seite „Spielen“ in MeinPlayer, ohne Knöpfe und Regal. app/src/spielen/res/drawable-nodpi stammt von hier, oben etwas Himmel abgeschnitten. */
    @Test @Config(sdk = [34], qualifiers = "w960dp-h540dp-land-hdpi") fun cardByDay() = card("karte-tag") { }
    @Test @Config(sdk = [34], qualifiers = "w960dp-h540dp-land-hdpi") fun cardByNight() = card("karte-nacht") { play.press(Top.MOON); play.press(Tile.DONE); run(700) }
    private fun card(name: String, then: () -> Unit) {
        ui.mainClock.autoAdvance = false; shelf.states = listOf(Town.of(VILLAGE.pieces.filter { it.kind != Kind.CRANE }))
        play = Play(shelf, FakeEars(), calm = false); run(700); play.press(Tile.START); then()
        ui.setContent { Canvas(Modifier.fillMaxSize()) { drawIntoCanvas { Stage(Layout(size.width, size.height, size.height * .02f, density, 0f)).draw(it.nativeCanvas, play.life, 0f) } } }; shot(name)
    }

    @Test @Config(sdk = [34], qualifiers = "w960dp-h600dp-land-213dpi") fun tablet() = pages("tablet", false)
    @Test @Config(sdk = [34], qualifiers = "w1280dp-h800dp-land-mdpi") fun gross() = pages("gross", false)
    @Test @Config(sdk = [34], qualifiers = "w960dp-h540dp-land-television-xhdpi") fun fernseher() = pages("tv", true)
    @Test @Config(sdk = [34], qualifiers = "w800dp-h360dp-land-xhdpi") fun handy() = pages("handy", false)
    /** Hochkant auf dem Tablet und sehr schmal in einem geteilten Bildschirm: Alle fünf Kacheln sind ganz da. */
    @Test @Config(sdk = [34], qualifiers = "w701dp-h841dp-port-hdpi") fun menuHoch() = menu("menu-hoch")
    @Test @Config(sdk = [34], qualifiers = "w411dp-h600dp-port-hdpi") fun menuSchmal() = menu("menu-schmal")
    @Test @Config(sdk = [34], qualifiers = "w800dp-h360dp-land-xhdpi") fun menuGrosseSchrift() { org.robolectric.RuntimeEnvironment.setFontScale(1.5f); menu("menu-grosse-schrift") }
    private fun menu(name: String) {
        ui.mainClock.autoAdvance = false; shelf.states = listOf(build(Kind.STONE at (0 to 5))); shelf.away = listOf(VILLAGE); play = Play(shelf, FakeEars(), calm = true); play.press(Tile.START); play.press(Top.MOON); ui.setContent { Harbour(play, false) }; shot(name)
        val wide = ui.onNode(isRoot()).fetchSemanticsNode().boundsInRoot; for (t in listOf("Weiterbauen", "Fertig für heute", "Wellen an", "Neu anfangen", "Alte Stadt")) { val b = ui.onNodeWithContentDescription(t).fetchSemanticsNode().let { it.positionInRoot.x to it.positionInRoot.x + it.size.width }; assertTrue("$t $b", b.first >= 0 && b.second <= wide.right) }
    }
    /** Aufgeklappt und aufrecht: fast quadratisch und eine Spur höher als breit. Daran ist die Anordnung schon einmal zerbrochen. */
    @Test @Config(sdk = [34], qualifiers = "w852dp-h883dp-port-hdpi") fun aufgeklapptAufrecht() = pages("foldhoch", false)
}
