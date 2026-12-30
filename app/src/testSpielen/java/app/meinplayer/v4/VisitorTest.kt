package app.meinplayer.v4

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.test.core.app.ApplicationProvider
import app.meinplayer.heldenkino.random
import app.meinplayer.heldenkino.Hero
import app.meinplayer.klotzhafen.Kind
import app.meinplayer.klotzhafen.Layout
import app.meinplayer.klotzhafen.Life
import app.meinplayer.klotzhafen.Move
import app.meinplayer.klotzhafen.Stage
import app.meinplayer.klotzhafen.Town
import app.meinplayer.spielen.visitor
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Ein Held aus dem Heldenkino zu Besuch im Klotzhafen. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35])
class VisitorTest {
    private val context get() = ApplicationProvider.getApplicationContext<android.content.Context>()
    private fun save(text: String) { File(context.filesDir, "spielen").mkdirs(); File(context.filesDir, "spielen/heldenkino-a.txt").writeText(text) }

    @Test fun nobodyComesFromAnEmptyOrBrokenCinema() {
        assertNull(visitor(context, "spielen/heldenkino-a.txt")); save(""); assertNull(visitor(context, "spielen/heldenkino-a.txt")); save("kaputt"); assertNull(visitor(context, "spielen/heldenkino-a.txt")); save("heldenkino 1\nseite:FOYER,1"); assertNull(visitor(context, "spielen/heldenkino-a.txt"))
    }

    @Test fun theHeroMovesLikeKiro() {
        val hero = random(Hero.blank(7), 4); save("heldenkino 1\nheld:${hero.write()}"); val g = visitor(context, "spielen/heldenkino-a.txt")!!; assertEquals(hero.called, g.name)
        val b = Bitmap.createBitmap(1500, 320, Bitmap.Config.ARGB_8888); val c = Canvas(b); c.drawColor(0xFF9FD3EA.toInt())
        val moves = listOf(Move.RUN, Move.RUN, Move.CLIMB, Move.HOP, Move.GLIDE, null, null)
        moves.forEachIndexed { i, m -> c.save(); c.translate(120f + i * 205, 290f); g.draw(c, 150f, m, .5f, 40f + i * 5, i != 1, i == 6, false, if (i == 6) 1f else 0f); c.restore() }
        b.captureRoboImage("${System.getProperty("bilder") ?: "build/outputs/roborazzi"}/besuch.png")
        // Und so sieht es im Hafen aus.
        var n = 0; val town = listOf(Kind.STONE to 3, Kind.WINDOW to 3, Kind.ROOF to 3, Kind.STONE to 5, Kind.WINDOW to 5, Kind.WINDOW to 5, Kind.ROOF to 5, Kind.TREE to 9).fold(Town.EMPTY) { t, (k, x) -> t.place(++n, k, x % 7, x)!! }
        val life = Life(town, false) { }.also { it.welcome() }; val w = Bitmap.createBitmap(1280, 800, Bitmap.Config.ARGB_8888); val stage = Stage(Layout(1280f, 800f, 20f, 1.33f, 0f), g)
        repeat(200) { life.step() }; stage.draw(Canvas(w), life, 0f); w.captureRoboImage("${System.getProperty("bilder") ?: "build/outputs/roborazzi"}/besuch-hafen.png")
        life.tour(); repeat(170) { life.step() }; w.eraseColor(0); stage.draw(Canvas(w), life, 0f); w.captureRoboImage("${System.getProperty("bilder") ?: "build/outputs/roborazzi"}/besuch-unterwegs.png")
    }

    /** Auf der Heimatinsel winkt er am Steg, und nachts schläft er dort. */
    @Test fun theHeroWavesOnTheIsle() {
        val hero = random(Hero.blank(7), 4); save("heldenkino 1\nheld:${hero.write()}"); val g = visitor(context, "spielen/heldenkino-a.txt")!!; val u = 100f
        val kit = app.meinplayer.inselretter.Kit(u, app.meinplayer.inselretter.Land.MEADOW); val cars = app.meinplayer.inselretter.Helper.entries.map { kit.car(it, it.ordinal) }
        val stage = app.meinplayer.inselretter.HomeStage(kit, 1000f, 600f, 100f, 140f, false, app.meinplayer.inselretter.Beast.entries.toList(), cars, kit.art.sea(1000f, 600f, true))
        for (night in listOf(false, true)) { val b = Bitmap.createBitmap(1000, 600, Bitmap.Config.ARGB_8888); val c = Canvas(b); c.drawColor(0xFF6CC3DA.toInt()); stage.draw(c, 60f, if (night) 1f else 0f, night, g); b.captureRoboImage("${System.getProperty("bilder") ?: "build/outputs/roborazzi"}/besuch-insel${if (night) "-nacht" else ""}.png") }
    }
}
