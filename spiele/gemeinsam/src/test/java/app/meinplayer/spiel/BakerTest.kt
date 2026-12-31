package app.meinplayer.spiel

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Der Vorrat an gemalten Bildern: Er wächst nicht endlos, und was zu sehen ist, bleibt da. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class BakerTest {
    private val baker = Baker(); private val painted = mutableListOf<Any>()
    private fun ask(key: Any) = baker.get(key) { painted += key; "Bild $key" }
    @Before fun atOnce() { Baker.direct = true }
    @After fun asBefore() { Baker.direct = false; baker.close() }

    /** Im Heldenkino verschwand der Raum für einen Augenblick, wenn das Kind viele Kacheln durchsah. */
    @Test fun whatIsOnTheScreenIsNeverThrownAway() {
        val room = ask("Raum")
        for (i in 1..200) { ask(i); assertSame("nach $i Kacheln", room, ask("Raum")) }
        assertEquals(1, painted.count { it == "Raum" })
    }

    /** Neunzig Bilder bleiben, und das am längsten nicht gefragte geht zuerst. */
    @Test fun itKeepsNinetyAndForgetsTheOldest() {
        for (i in 1..90) ask(i); ask(1); painted.clear()
        ask(91); assertEquals(listOf<Any>(91), painted.toList()); ask(1); (3..91).forEach(::ask); assertEquals("Es ist noch alles da", listOf<Any>(91), painted.toList())
        ask(2); assertEquals("Nur das zweite musste gehen", listOf<Any>(91, 2), painted.toList())
        painted.clear(); (201..400).forEach(::ask); painted.clear(); (311..400).forEach(::ask); assertEquals(0, painted.size); ask(310); assertEquals(listOf<Any>(310), painted.toList())
    }
}
