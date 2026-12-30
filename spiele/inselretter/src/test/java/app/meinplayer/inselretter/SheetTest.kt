package app.meinplayer.inselretter

import android.graphics.Bitmap
import android.graphics.Canvas
import app.meinplayer.spiel.PALETTE
import app.meinplayer.spiel.Sprite
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Bögen zum Anschauen: alle Tiere, alle Wagen, alles, was auf Inseln steht. */
@RunWith(RobolectricTestRunner::class) @Config(sdk = [34]) @GraphicsMode(GraphicsMode.Mode.NATIVE)
class SheetTest {
    private fun sheet(name: String, w: Int, h: Int, col: Int, draw: (Canvas) -> Unit) { val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888); val c = Canvas(b); c.drawColor(col); draw(c); File("build/bilder").mkdirs(); File("build/bilder/$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) } }
    private fun Canvas.put(s: Sprite, x: Float, y: Float) = drawBitmap(s.bitmap, x - s.x, y - s.y, null)

    @Test fun beasts() { val u = 260f; val a = CrewArt(u); sheet("tiere", 1560, 1000, 0xFF9BD46F.toInt()) { c -> Beast.entries.forEachIndexed { i, b -> c.put(a.beast(b, if (i % 3 == 0) Mood.HAPPY else Mood.WAIT), 130f + i % 6 * 260, 250f + i / 6 * 250); c.put(a.beast(b, Mood.SLEEP), 130f + i % 6 * 260, 730f + i / 6 * 250) } } }
    @Test fun crew() { val u = 330f; val a = CrewArt(u); sheet("wagen", 1700, 1400, 0xFF9BD46F.toInt()) { c -> for (h in Helper.entries) { val y = 330f + h.ordinal * 340; for (v in View.entries) { val x = 260f + v.ordinal * 420; c.put(a.car(h, v, PALETTE[(h.ordinal * 2 + 1) % 7], if (v == View.FRONT) Mood.HAPPY else Mood.WAIT), x, y); if (v == View.SIDE) for (k in intArrayOf(-1, 1)) c.put(a.wheel(h), x + k * a.axle(h) * u, y - a.radius(h) * u) }; c.put(a.head(h), 1440f, y - 100) } } }
    @Test fun things() { for (l in Land.entries) { val u = 200f; val a = IsleArt(u, l); sheet("dinge_${l.name.lowercase()}", 1700, 1000, tint(l).grass) { c ->
        val all = listOf(a.tree(0), a.tree(1), a.rock(0), a.mound(false), a.mound(true), a.fog(0), a.house(0), a.house(1), a.house(2), a.apples(), a.blankets(), a.toy(), a.lanterns(), a.harbour(false), a.harbour(true), a.bridge(true), a.bridge(false), a.raised(true), a.lowered(true), a.crank(), a.raft(), a.lamp()); all.forEachIndexed { i, s -> c.put(s, 120f + i % 7 * 240, 270f + i / 7 * 240) } } } }
    @Test fun isles() { for (n in listOf(0, 7, 13, 20, 28)) { val m = MISSIONS[n].isle; val u = 150f; sheet("insel_$n", 1300, 780, 0) { c -> val a = IsleArt(u, m.land); c.drawBitmap(a.sea(1300f, 780f, false), 0f, 0f, null); c.drawBitmap(a.card(m, 1300f, 780f, CrewArt(u)), 0f, 0f, null) } } }
}
