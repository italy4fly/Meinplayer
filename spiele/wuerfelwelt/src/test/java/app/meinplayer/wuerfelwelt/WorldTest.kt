package app.meinplayer.wuerfelwelt

import app.meinplayer.spiel.Rect4
import android.graphics.Bitmap
import android.graphics.Canvas
import app.meinplayer.spiel.Baker
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Die Insel, wie die Bühne sie zeigt: alle Richtungen, Tag und Nacht, jeder fertige Plan. spiele/wuerfelwelt/build/outputs/roborazzi */
@RunWith(RobolectricTestRunner::class) @Config(sdk = [34]) @GraphicsMode(GraphicsMode.Mode.NATIVE)
class WorldTest {
    @Before fun sync() { Baker.direct = true }
    @After fun back() { Baker.direct = false }
    private val folk = Folk(Land.MEADOW, 9, 5, false)
    private fun shot(name: String, p: Port, w: Cubes, v: View, dark: Float = 0f, folk: Folk = this.folk, fill: Scene.() -> Unit = {}) {
        val s = Stage(Baker(), false); s.size(p); s.show(w, v); val b = Bitmap.createBitmap(p.w, p.h, Bitmap.Config.ARGB_8888); val e = Scene().apply { t = 40f; this.dark = dark; fill() }; s.draw(Canvas(b), folk, e); b.captureRoboImage("${System.getProperty("bilder")}/welt-$name.png")
    }
    private val tablet = Port(1280, 800, 1.33f, Rect4(96f, 14f, 768f, 480f), false)
    private val phone = Port(2400, 1080, 3f, Rect4(80f, 8f, 640f, 270f), false)

    @Test fun rotations() { repeat(900) { folk.step(TOWN, false) }; for (r in 0..3) for (dark in 0..1) shot("${if (dark == 0) "tag" else "nacht"}-$r", tablet, TOWN, View(r, Zoom.FAR), dark.toFloat()) }
    @Test fun near() { repeat(900) { folk.step(TOWN, false) }; for (dark in 0..1) { shot("nah-tablet-$dark", tablet, TOWN, View(0, Zoom.NEAR, 6f, 8f), dark.toFloat()); shot("nah-handy-$dark", phone, TOWN, View(1, Zoom.NEAR, 7f, 9f), dark.toFloat()) } }
    @Test fun lands() { for (l in Land.entries) { val f = Folk(l, 3, 2, false); shot("land-${l.name.lowercase()}", tablet, l.fresh, View(0, Zoom.FAR), folk = f) } }
    @Test fun finished() { for (p in PLANS) { val w = Land.MEADOW.fresh.finish(p.id, Land.MEADOW, 0, at(8, 9, 3)); val s = Land.MEADOW.fresh.site(p, Land.MEADOW, 0, at(8, 9, 3))!!; shot("plan-${p.id}", tablet, w, View(s.rot, Zoom.NEAR, 7f, 6f), folk = Folk(Land.MEADOW, 4, 3, false).also { f -> repeat(60) { f.step(w, false) } }) } }
    @Test fun hints() {
        val m = Land.MEADOW.fresh; val c = at(8, 9, 3); fun at(id: String) = m.site(plan(id)!!, Land.MEADOW, 0, c)!!
        shot("geist-farbe", tablet, m, View(x = 8f, y = 9f)) { m.wants(plan("haus")!!, at("haus"), 0, this, all = true) }
        shot("geist-umriss", tablet, m, View(x = 8f, y = 9f)) { m.wants(plan("brunnen")!!, at("brunnen"), 0, this); next = want[2] and 4095; cursor = next }
        shot("geist-rahmen", tablet, m, View(x = 8f, y = 9f)) { m.wants(plan("burg")!!, at("burg"), 0, this) }
        shot("geist-muster", tablet, m, View(x = 8f, y = 9f)) { m.wants(plan("zaun")!!, at("zaun"), 0, this); next = want[5] and 4095 }
        shot("setzen", tablet, m, View(x = 8f, y = 9f)) { ghost = at(8, 9, 6); hand = Block.RED }
        shot("schaufel", tablet, m, View(x = 7f, y = 6f), .5f) { lift = at(4, 5, 3) }
        shot("verdeckt", tablet, TOWN, View(x = 8f, y = 9f), folk = Folk(Land.MEADOW, 9, 5, false).also { f -> repeat(900) { f.step(TOWN, false) } }) { ghost = at(12, 7, 3).let { k -> if (TOWN[k] == Block.AIR) k else at(3, 7, 3) }; hand = Block.BLUE }
        val f = Folk(Land.MEADOW, 3, 1, false); f.mumpel(MumpelAct.BRING, at(9, 10, 3)); repeat(30) { f.step(m, false) }; shot("mumpel", tablet, m, View(x = 8f, y = 9f), folk = f)
        f.sleep(m, 0); repeat(40) { f.step(m, true) }; shot("schlaf", tablet, m, View(x = 8f, y = 9f), 1f, f) { sleep = true }
    }
}
