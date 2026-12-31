package app.meinplayer.wuerfelwelt

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import app.meinplayer.spiel.Sprite
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Bögen zum Anschauen: alle Würfel, alle Figuren, alle Pläne, alle Inseln. spiele/wuerfelwelt/build/bilder */
@RunWith(RobolectricTestRunner::class) @Config(sdk = [34]) @GraphicsMode(GraphicsMode.Mode.NATIVE)
class SheetTest {
    private fun sheet(name: String, w: Int, h: Int, col: Int, draw: (Canvas) -> Unit) { val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888); val c = Canvas(b); c.drawColor(col); draw(c); File("build/bilder").mkdirs(); File("build/bilder/$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) } }
    private val mint = 0xFF9ADFE0.toInt()

    @Test fun blocks() { val m = Model(); val mine = Block.ALL.filter { it.mine }; for (dark in listOf(false, true)) sheet(if (dark) "wuerfel_nacht" else "wuerfel_tag", 1400, 600, if (dark) 0xFF3A5088.toInt() else mint) { c -> val q = Paint(); if (dark) q.colorFilter = Stage.NIGHTS[32]; val p = Painter(Faces(Sight(0, 120)))
        mine.forEachIndexed { i, b -> if (dark) p.single(c, b, 75f + i % 7 * 195, 130f + i / 7 * 195, if (b.glows) Paint() else q, b.glows) else c.drawBitmap(m.cube(b, 190), i % 7 * 200f, i / 7 * 195f, null) } } }
    @Test fun folk() { val a = FolkArt(200f); sheet("figuren", 1700, 1300, 0xFFB5DC95.toInt()) { c -> fun put(s: Sprite, x: Float, y: Float) = c.drawBitmap(s.bitmap, x - s.x, y - s.y, null)
        for (i in 0 until Folk.LOOKS) put(a.wolli(i, Pose.entries[(i + i / 6) % 4]), 110f + i % 8 * 210, 230f + i / 8 * 235)
        for (m in MumpelAct.entries.drop(1)) put(a.mumpel(m), 40f + m.ordinal * 210f + if (m.ordinal > 1) 40 else 0, 1000f); Pose.entries.forEachIndexed { i, p -> put(a.glimma(p), 1050f + (i % 2) * 330, 950f + i / 2 * 300) } } }
    @Test fun plans() { val m = Model(); sheet("plaene", 1750, 1080, mint) { c -> PLANS.forEachIndexed { i, p -> c.drawBitmap(m.plan(p.cells, 0, 340, 350, ground = p.ground), 5f + i % 5 * 350, 5f + i / 5 * 358, null) }; c.drawBitmap(m.plan(PLANS[4].cells, 0, 200, 350, 2), 1420f, 720f, null); c.drawBitmap(m.plan(PLANS[13].cells, 1, 180, 350, 0), 1570f, 720f, null) } }
    @Test fun isles() { val m = Model(); for (l in Land.entries) sheet("insel_${l.name.lowercase()}", 1300, 860, 0xFF62BBD8.toInt()) { c -> c.drawBitmap(m.isle(l.fresh, 1300, 860), 0f, 0f, null) }; sheet("insel_dorf", 1700, 1300, 0xFF62BBD8.toInt()) { c -> c.drawBitmap(m.isle(TOWN, 1700, 1300), 0f, 0f, null) } }
}
