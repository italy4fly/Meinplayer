package app.meinplayer.klotzhafen

import app.meinplayer.spiel.Allowance
import app.meinplayer.spiel.Key
import app.meinplayer.spiel.Time
import app.meinplayer.spiel.unknown
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

/** Nichts wird gesagt, was nicht in der Liste für die Erzählerin steht. */
class TextsTest {
    @Test fun nothingIsSaidThatNobodyRecorded() {
        val ears = FakeEars()
        repeat(40) { seed -> val r = Random(seed); var time = Time.ENOUGH; val shelf = FakeShelf()
            fun fresh() = Play(shelf, ears, false, tv = seed % 2 == 0, allowance = Allowance { time }, over = r.nextInt(6) == 0, guest = "Sonnenflitz".takeIf { r.nextBoolean() }).also { it.greet() }
            var p = fresh()
            repeat(1500) {
                when (r.nextInt(12)) { 0 -> p.back(); in 1..3 -> if (p.phase == Phase.BUILD) p.touch(r.nextInt(COLS), r.nextInt(-1, ROWS)); 4 -> if (p.phase == Phase.BUILD) p.choose(r.nextInt(POT, TAKE + 1)); 5 -> if (p.phase == Phase.BUILD) p.paint(r.nextInt(COLORS)); else -> p.key(Key.entries.random(r)) }
                repeat(if (r.nextInt(12) == 0) 400 else r.nextInt(8)) { p.step() }; if (r.nextInt(500) == 0) time = Time.entries.random(r); if (p.closed) { time = Time.ENOUGH; p = fresh() }
            } }
        assertTrue("${ears.said.toSet().size}", ears.said.toSet().size > 35); assertEquals(emptySet<String>(), unknown(ears.said, harbourTexts(listOf("Sonnenflitz"))))
    }
}
