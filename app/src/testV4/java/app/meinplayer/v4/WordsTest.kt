package app.meinplayer.v4

import app.meinplayer.AppRobot
import app.meinplayer.BuildConfig
import app.meinplayer.GADGET
import app.meinplayer.THIS_DEVICE
import app.meinplayer.playback.episodeName
import app.meinplayer.playback.episodeShort
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.robolectric.annotation.Config

/** Eine Folge und das Gerät heissen überall gleich. */
@Config(sdk = [35], qualifiers = OUTSIDE)
class WordsTest : AppRobot() {
    @Test fun episodes() {
        assertEquals("Staffel 1, Folge 3", episodeName(1, 3)); assertEquals("Extra 2", episodeName(0, 2)); assertEquals("Folge 4", episodeName(null, 4))
        assertEquals("S1 F3", episodeShort(1, 3)); assertEquals("Extra 2", episodeShort(0, 2)); assertEquals("Folge 4", episodeShort(null, 4))
    }

    @Test fun aPhone() { assertEquals("Handy", GADGET); assertEquals("dein Handy", THIS_DEVICE); assertTrue(graph.device.startsWith("Handy (")) }

    /** Das Fold bleibt auch aufgeklappt ein Handy. */
    @Test @Config(sdk = [35], qualifiers = INSIDE)
    fun aTablet() { val name = if (BuildConfig.HINGE) "Handy" else "Tablet"; assertEquals(name, GADGET); assertTrue(graph.device.startsWith("$name (")) }
}
