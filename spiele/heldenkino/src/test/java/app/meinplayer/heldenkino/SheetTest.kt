package app.meinplayer.heldenkino

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.core.graphics.createBitmap
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Musterbogen aller gemalten Teile zum Hinschauen: spiele/heldenkino/build/outputs/roborazzi/bogen-*.png */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34])
class SheetTest {
    private fun sheet(name: String, cols: Int, count: Int, w: Int, h: Int, paint: (Canvas, Int) -> Unit) {
        val b = createBitmap(cols * w, (count + cols - 1) / cols * h); val c = Canvas(b); c.drawColor(0xFFF3E6D8.toInt())
        for (i in 0 until count) { c.save(); c.translate((i % cols) * w.toFloat(), (i / cols) * h.toFloat()); paint(c, i); c.restore() }
        val f = File(System.getProperty("bilder")!!, "bogen-$name.png"); f.parentFile!!.mkdirs(); f.outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
    /** Die Bögen brauchen lange und prüfen nichts; darum entstehen sie nur auf Wunsch: BOEGEN=1 gradle ... */
    @org.junit.Before fun wanted() = org.junit.Assume.assumeTrue(System.getenv("BOEGEN") != null)
    private fun hero(c: Canvas, h: Hero, w: Int, high: Int, o: Actor.() -> Unit = { }) { c.save(); c.translate(w / 2f, high * .94f); Puppet(h, high * .84f).draw(c, Actor().apply { reset(0f, true); o() }, 40f, false); c.restore() }

    private fun critter(c: Canvas, who: Enum<*>, u: Float, w: Int, high: Int, o: Actor.() -> Unit = { }) { c.save(); c.translate(w / 2f, high * .94f); Critter(who, u).draw(c, Actor().apply { reset(0f, true); o() }, 40f, false); c.restore() }

    @Test fun guests() {
        sheet("gaeste", 6, 12, 220, 260) { c, i -> critter(c, Guest.entries[i], 68f, 220, 260) { if (i % 2 == 1) armL = 120f } }
        sheet("gastgefuehle", 6, 18, 220, 260) { c, i -> critter(c, listOf(Guest.PENGUIN, Guest.MUDDLE, Guest.HEN)[i / 6], 80f, 220, 260) { mood = Mood.entries[i % 6] } }
        sheet("tiere", 4, 8, 220, 200) { c, i -> critter(c, Pet.entries[i + 1], 110f, 220, 200) }
    }

    private fun put(c: Canvas, q: app.meinplayer.spiel.Sprite, x: Float, y: Float) = c.drawBitmap(q.bitmap, x - q.x, y - q.y, null)

    private fun film(i: Int, two: Boolean = false) = Film(1, List(if (two) 2 else 1) { random(Hero.blank(it + i * 2 + 1), i).copy(power = Power.entries[i % 6]) }, listOf(Panel()))

    @Test fun deeds() {
        sheet("taten", 3, 12, 640, 360) { c, i -> c.drawBitmap(still(film(i, i % 3 == 1), Panel(Place.entries[i % 8], Light.entries[(i / 2) % 4], Guest.entries[(i * 5 + 2) % 12], Mood.entries[i % 6], Prop.entries[(i * 7) % 12], Deed.entries[i]), 632), 4f, 2f, null) }
        sheet("troesten", 3, 6, 640, 360) { c, i -> c.drawBitmap(still(film(i + 3), Panel(Place.entries[(i + 3) % 8], Light.DAY, Guest.entries[i * 2], Mood.entries[i], Prop.TEDDY, Deed.COMFORT), 632), 4f, 2f, null) }
        sheet("kraefte", 4, 24, 480, 270) { c, i -> c.drawBitmap(still(film(i / 4), Panel(Place.entries[(i * 3) % 8], if (i % 5 == 4) Light.NIGHT else Light.DAY, Guest.entries[i % 12], Mood.HAPPY, Prop.BALL, listOf(Deed.POWER, Deed.RESCUE, Deed.SEARCH, Deed.POWER)[i % 4]).let { it.copy(place = Place.entries[(i / 4 * 3 + i % 4 * 2) % 8]) }, 474), 3f, 2f, null) }
    }

    @Test fun wonders() = sheet("wunder", 4, 48, 480, 270) { c, i -> c.drawBitmap(still(film(i / 8), Panel(Place.entries[i % 8], Light.DAY, Guest.HEN, Mood.HAPPY, Prop.BALL, Deed.POWER), 474), 3f, 2f, null) }

    @Test fun props() = sheet("dinge", 6, 18, 180, 180) { c, i -> put(c, PropArt(100f).prop(Prop.entries[i % 12], if (i < 12) Wear.WHOLE else if (i % 2 == 0) Wear.TORN else Wear.MENDED), 90f, 165f) }

    @Test fun places() {
        for (l in Light.entries) sheet("orte-${l.name.lowercase()}", 2, 8, 640, 360) { c, i -> val art = PlaceArt(40f, l); put(c, art.scene(Place.entries[i]), 0f, 0f); put(c, art.perch(Place.entries[i]), 11.2f * 40, (HIGH - GROUND) * 40); put(c, art.cover(Place.entries[i]), 14.1f * 40, (HIGH - GROUND) * 40) }
    }

    @Test fun heroes() {
        sheet("helden", 6, 18, 220, 260) { c, i -> hero(c, random(Hero.blank(i + 1), i), 220, 260) }
        sheet("gestalten", 6, 6, 220, 260) { c, i -> hero(c, Hero(1, Shape.entries[i], 1, hair = Hair.SHORT, color = 4, cape = Cape.LONG, second = 1, emblem = Emblem.SUN), 220, 260) }
        sheet("haare", 6, 12, 220, 260) { c, i -> hero(c, Hero(1, skin = i % 6, hair = Hair.entries[i], hairColor = i % 8, color = 3, second = 0, emblem = Emblem.LEAF), 220, 260) }
        sheet("gesichter", 6, 12, 220, 260) { c, i -> hero(c, Hero(1, skin = 1, face = if (i < 6) Face.entries[i] else Face.PLAIN, mask = if (i < 6) Mask.NONE else Mask.entries[i - 6], hair = Hair.TOUSLED, hairColor = 1, color = 2, second = 5), 220, 260) }
        sheet("gefuehle", 6, 12, 220, 260) { c, i -> hero(c, Hero(1, skin = 2, hair = Hair.BRAIDS, color = 6, second = 3, cape = Cape.SHORT), 220, 260) { mood = Mood.entries[i % 6]; lids = i > 5 } }
        sheet("anzuege", 6, 12, 220, 260) { c, i -> hero(c, Hero(1, skin = 3, suit = if (i < 6) Suit.entries[i] else Suit.PLAIN, cape = if (i < 6) Cape.NONE else Cape.entries[i - 6], hair = Hair.CURLS, color = 4, second = 1, emblem = Emblem.entries[i]), 220, 260) { if (i > 5) { armR = 120f; armL = 60f } } }
    }
}
