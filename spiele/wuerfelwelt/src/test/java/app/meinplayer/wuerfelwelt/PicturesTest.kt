package app.meinplayer.wuerfelwelt

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import app.meinplayer.spiel.Allowance
import app.meinplayer.spiel.Baker
import app.meinplayer.spiel.Key
import app.meinplayer.spiel.LocalRadio
import app.meinplayer.spiel.RadioCorner
import app.meinplayer.spiel.Time
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Bilder aller Seiten in jeder Bildschirmgrösse: spiele/wuerfelwelt/build/outputs/roborazzi */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PicturesTest {
    @get:Rule val ui = createComposeRule()
    private val shelf = FakeShelf()
    private lateinit var play: Play
    @Before fun sync() { Baker.direct = true }
    @After fun back() { Baker.direct = false }

    private fun shot(name: String, page: Page? = null) { if (page != null) org.junit.Assert.assertEquals(name, page, play.page); ui.mainClock.advanceTimeBy(64); frame(); ui.mainClock.advanceTimeBy(320); ui.onNode(isRoot()).captureRoboImage("${System.getProperty("bilder")}/$name.png") }
    /** Ein Bild, das niemand ansieht: Erst danach blendet die Bühne das alte aus. */
    private fun frame() = ui.runOnUiThread { val b = android.graphics.Bitmap.createBitmap(view.width, view.height, android.graphics.Bitmap.Config.ARGB_8888); view.draw(android.graphics.Canvas(b)) }
    private lateinit var view: android.view.View
    private fun run(ticks: Int) = repeat(ticks) { play.step() }
    private fun press(k: Btn, n: Int = 0) { org.junit.Assert.assertTrue("$k $n fehlt auf ${play.page}", Id(k, n) in play.layout.boxes(play)); if (play.keys) play.press(Id(k, n)) else play.tap(Id(k, n)); run(20) }
    private fun open(tv: Boolean, state: State?, over: Boolean = false, buttons: Boolean = true) { ui.mainClock.autoAdvance = false; shelf.state = state; play = Play(shelf, FakeEars(), false, tv = tv, over = over); ui.setContent { view = androidx.compose.ui.platform.LocalView.current; Blocks(play, tv, null, buttons) }; ui.mainClock.advanceTimeBy(64) }
    private fun next(tv: Boolean) { val c = play.scene(0f).next; if (c < 0) return run(30); if (tv) play.key(Key.OK) else { val x = play.port.screenX(play.view, c); val y = play.port.screenY(play.view, c); play.down(x, y); run(9); play.lift() }; run(20) }
    /** Schlägt das richtige Blatt auf und wählt den Plan. */
    private fun card(id: String) { val i = PLANS.indexOfFirst { it.id == id }; while (Id(Btn.CARD, i) !in play.layout.boxes(play)) press(Btn.NEXT); press(Btn.CARD, i); check("Plan $id", play.plan?.id == id) }
    private fun check(what: String, on: Boolean) = org.junit.Assert.assertTrue("$what: ${play.page}, Plan ${play.plan?.id}, Schicht ${play.layer}, Blatt ${play.sheet}", on)
    /** Baut im Plan weiter, bis etwas geschieht. */
    private fun until(tv: Boolean, what: () -> Boolean) { var n = 0; while (!what() && n++ < 300) { if (play.page == Page.SHOP) { play.hint?.let { press(it.key, it.n) }; run(60); continue }; val q = play.sheet; if (q != null) { if (q.full) run(170) else press(Btn.BUNDLE, q.offer.indexOf(q.left)); continue }; val c = play.scene(0f).next; if (c >= 0) { val e = (0 until play.scene(0f).wants).map { play.scene(0f).want[it] }.first { it and 4095 == c }; val b = Block.ALL[e shr 12 and 255]; if (play.hand != b && (play.plan == null || play.plan!!.help != Help.COLOR || !play.knows(b) || e and Scene.OPEN != 0)) press(Btn.MAT, play.mats.indexOf(b)); if (play.page == Page.SHOP) continue }; next(tv) }; check("Es kam nicht so weit", what()) }

    private fun pages(name: String, tv: Boolean) {
        open(tv, null); run(60); shot("$name-01-hallo"); press(Btn.START); run(40); shot("$name-02-treppe")
        while (play.s.lead == Lead.STAIR) next(tv); run(60); shot("$name-03-juhu"); run(260); shot("$name-04-mumpel"); if (!tv) press(Btn.SHOVEL); play.scene(0f).next.let { next(tv) }; run(20); shot("$name-05-funkelstein")
        press(Btn.PLANS); shot("$name-06-plaene", Page.PLANS); card("haus"); run(40); shot("$name-07-haus-ganz"); run(INTRO); shot("$name-08-haus", Page.WORLD); check("Bretter fehlen", play.hint?.key == Btn.MAT)
        play.hint!!.let { press(it.key, it.n) }; run(20); shot("$name-09-werkstatt", Page.SHOP); play.hint!!.let { press(it.key, it.n) }; run(35); shot("$name-10-saege", Page.SHOP); run(24); shot("$name-11-bretter", Page.SHOP); run(110); until(tv) { play.sheet != null }; shot("$name-12-rechnen", Page.WORLD)
        play.sheet!!.let { q -> press(Btn.BUNDLE, q.offer.indexOf(q.left)); check("gerechnet", play.sheet?.full == true); shot("$name-13-gerechnet"); run(170) }
        until(tv) { play.plan == null }; run(60); shot("$name-14-fertig", Page.WORLD); check("fertig", "haus" in play.s.done)
    }
    private fun town(name: String, tv: Boolean) {
        open(tv, FULL); run(60); shot("$name-20-willkommen"); press(Btn.START); run(30); if (tv) { play.key(Key.RIGHT); run(30) }; shot("$name-21-dorf"); press(Btn.ZOOM); shot("$name-22-fern"); press(Btn.TURN); shot("$name-23-gedreht"); press(Btn.ZOOM)
        if (tv) { play.back(); run(10); shot("$name-24-regal"); play.key(Key.UP) }; press(Btn.DRAWER); press(Btn.SHOVEL); shot("$name-25-schaufel"); press(Btn.SHOP); shot("$name-26-werkstatt"); press(Btn.DROP, 0); press(Btn.DROP, 2); run(20); shot("$name-27-farbe"); run(90); press(Btn.HOME)
        press(Btn.PLANS); shot("$name-28-plaene"); press(Btn.HOME); press(Btn.MOON); shot("$name-29-menue"); press(Btn.ISLES); shot("$name-30-inseln"); press(Btn.NEW); shot("$name-31-neu"); press(Btn.LAND, 1); shot("$name-32-bucht")
        press(Btn.PLANS); card("burg"); run(INTRO + 30); shot("$name-33-burg-rahmen", Page.WORLD); press(Btn.MODEL); check("Vorbild", play.large); shot("$name-34-vorbild"); press(Btn.MODEL); until(tv) { play.sheet != null }; shot("$name-35-blatt", Page.WORLD); press(Btn.MUMPEL); shot("$name-35-burg", Page.WORLD); press(Btn.LEAVE)
        press(Btn.MOON); press(Btn.ISLES); press(Btn.ISLE, 0); press(Btn.MOON); press(Btn.NIGHT); run(260); check("Nacht", play.dark == 1f); shot("$name-36-nacht", Page.WORLD); press(Btn.MOON); press(Btn.FINISH); run(300); shot("$name-37-gute-nacht", Page.NIGHT)
    }

    @Test @Config(sdk = [34], qualifiers = "w960dp-h600dp-land-213dpi") fun tablet() = pages("tablet", false)
    @Test @Config(sdk = [34], qualifiers = "w960dp-h600dp-land-213dpi") fun tabletDorf() = town("tablet", false)
    @Test @Config(sdk = [34], qualifiers = "w1280dp-h800dp-land-mdpi") fun gross() = pages("gross", false)
    @Test @Config(sdk = [34], qualifiers = "w1280dp-h800dp-land-mdpi") fun grossDorf() = town("gross", false)
    @Test @Config(sdk = [34], qualifiers = "w800dp-h360dp-land-xhdpi") fun handy() = pages("handy", false)
    @Test @Config(sdk = [34], qualifiers = "w800dp-h360dp-land-xhdpi") fun handyDorf() = town("handy", false)
    @Test @Config(sdk = [34], qualifiers = "w390dp-h844dp-port-xhdpi") fun handyHoch() = pages("handyhoch", false)
    @Test @Config(sdk = [34], qualifiers = "w390dp-h844dp-port-xhdpi") fun handyHochDorf() = town("handyhoch", false)
    @Test @Config(sdk = [34], qualifiers = "w841dp-h701dp-land-xhdpi") fun aufgeklappt() = pages("fold", false)
    @Test @Config(sdk = [34], qualifiers = "w841dp-h701dp-land-xhdpi") fun aufgeklapptDorf() = town("fold", false)
    @Test @Config(sdk = [34], qualifiers = "w960dp-h540dp-land-television-xhdpi") fun fernseher() = pages("tv", true)
    /** Aufgeklappt und aufrecht: fast quadratisch und eine Spur höher als breit. Daran ist die Anordnung schon einmal zerbrochen. */
    @Test @Config(sdk = [34], qualifiers = "w852dp-h883dp-port-hdpi") fun aufgeklapptAufrecht() = pages("foldhoch", false)
    @Test @Config(sdk = [34], qualifiers = "w960dp-h540dp-land-television-xhdpi") fun fernseherDorf() = town("tv", true)
    /** Ein Muster geht weiter, und ein Plan wird fertig. */
    @Test @Config(sdk = [34], qualifiers = "w960dp-h600dp-land-213dpi") fun muster() {
        open(false, State(lead = Lead.DONE)); press(Btn.START); press(Btn.PLANS); card("zaun"); run(INTRO + 30); until(false) { play.scene(0f).let { s -> s.next >= 0 && (0 until s.wants).none { s.want[it] and (Scene.OPEN or Scene.DONE) == 0 } } }; run(20); shot("szene-muster"); until(false) { play.plan == null }; run(30); shot("szene-einzug")
    }
    /** Die Burg mit ihrem Schatz: im Vorbild, als Platz auf der Insel und ganz fertig. */
    private fun castle(name: String) { open(false, FULL.copy(isles = listOf(Isle(1, Land.BAY)), done = FULL.done)); press(Btn.START); press(Btn.PLANS); card("burg"); run(INTRO + 30); until(false) { play.layer == 2 }; run(30); shot("$name-burg-mitte"); press(Btn.MODEL); shot("$name-burg-vorbild"); press(Btn.MODEL); shot("$name-burg-umrisse"); until(false) { play.plan == null }; run(40); shot("$name-burg-fertig", Page.WORLD) }
    @Test @Config(sdk = [34], qualifiers = "w960dp-h600dp-land-213dpi") fun burgTablet() = castle("tablet")
    @Test @Config(sdk = [34], qualifiers = "w800dp-h360dp-land-xhdpi") fun burgHandy() = castle("handy")
    /** Die Karten auf der Seite „Spielen“ in MeinPlayer. app/src/spielen/res/drawable-nodpi stammt von hier, enger geschnitten (1307 × 735 ab 333, 100) und auf 1280 × 720 verkleinert: Sonst wäre rundum fast nur Meer. */
    @Test @Config(sdk = [34], qualifiers = "w960dp-h540dp-land-xhdpi") fun cardByDay() = card("karte-tag") { run(330) }
    @Test @Config(sdk = [34], qualifiers = "w960dp-h540dp-land-xhdpi") fun cardByNight() = card("karte-nacht") { play.back(); run(400) }
    private fun card(name: String, then: () -> Unit) { open(false, FULL, buttons = false); then(); shot(name) }
    /** Auf dem niedrigsten Handy: Der Bauplatz der Burg liegt ganz über dem Regal. */
    @Test @Config(sdk = [34], qualifiers = "w640dp-h360dp-land-xhdpi") fun burgKlein() { open(false, FULL.copy(isles = listOf(Isle(1, Land.BAY)))); press(Btn.START); press(Btn.PLANS); card("burg"); run(INTRO + 30); shot("klein-burg-rahmen"); repeat(4) { next(false) }; shot("klein-burg") }
    /** Wird es dunkel, geht das Radio, und mit ihm der Schutz darunter: In der Ecke lässt sich wieder bauen. */
    @Test @Config(sdk = [34], qualifiers = "w960dp-h600dp-land-213dpi") fun theCornerAfterTheRadio() {
        ui.mainClock.autoAdvance = false; shelf.state = FULL; var time = Time.ENOUGH; play = Play(shelf, FakeEars(), false, allowance = Allowance { time }); val radio = RadioCorner(false, true)
        ui.setContent { view = androidx.compose.ui.platform.LocalView.current; CompositionLocalProvider(LocalRadio provides radio) { Blocks(play, false) } }; ui.mainClock.advanceTimeBy(64); press(Btn.START); ui.mainClock.advanceTimeBy(600)
        val r = radio.box(600f, true); val k = 213 / 160f; fun aims(): Boolean { ui.onNode(isRoot()).performTouchInput { down(Offset((r.x + r.w / 2) * k, (r.y + r.h / 2) * k)); moveBy(Offset(120 * k, 0f)) }; val v = play.view; ui.onNode(isRoot()).performTouchInput { moveBy(Offset(60 * k, 0f)); up() }; ui.mainClock.advanceTimeBy(64); return play.view != v }
        org.junit.Assert.assertTrue(play.quiet); org.junit.Assert.assertFalse("Neben dem Radio geschieht nichts", aims()); time = Time.OVER; run(300); check("Es wird dunkel", play.ending && play.page == Page.WORLD); ui.mainClock.advanceTimeBy(64); org.junit.Assert.assertTrue("Danach gehört die Ecke wieder dem Kind", aims())
    }
    @Test @Config(sdk = [34], qualifiers = "w960dp-h600dp-land-213dpi") fun evening() { open(false, FULL, over = true); play.greet(); run(400); shot("abend") }

    @Test @Config(sdk = [34], qualifiers = "w900dp-h420dp-land-xhdpi") fun zeichen() {
        val all = listOf<DrawScope.() -> Unit>({ shovel() }, { drawer(Drawer.NATURE) }, { drawer(Drawer.SHOP) }, { drawer(Drawer.COLORS) }, { spin() }, { lens(true) }, { lens(false) }, { roll() }, { shed() }, { lantern() }, { isles() }, { side(true) }, { drop(Block.RED) }, { drop(Block.YELLOW) }, { fresh() })
        ui.setContent { view = androidx.compose.ui.platform.LocalView.current; Column(Modifier.background(Color(0xFFFFF3DC))) { for (row in all.chunked(8)) Row { for (d in row) Canvas(Modifier.padding(8.dp).size(92.dp)) { d() } }; Row { for (d in all.take(12)) Canvas(Modifier.padding(8.dp).size(36.dp)) { d() } } } }; shot("zeichen")
    }
}
