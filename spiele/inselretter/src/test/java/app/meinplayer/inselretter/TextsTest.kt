package app.meinplayer.inselretter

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
    private val texts = isleTexts(listOf("Sonnenflitz"))

    @Test fun nothingIsSaidThatNobodyRecorded() {
        val ears = FakeEars(); var time = Time.ENOUGH
        for (seed in 1..40) { val r = Random(seed); time = Time.ENOUGH; val shelf = FakeShelf(if (seed % 2 == 0) FULL else null)
            fun fresh() = Play(shelf, ears, false, null, seed % 3 == 0, Allowance { time }, over = r.nextInt(6) == 0, guest = "Sonnenflitz").also { it.greet() }
            var p = fresh()
            repeat(1200) {
                when (r.nextInt(14)) { 0 -> p.back(); in 1..3 -> p.key(Key.entries.random(r)); 4 -> { p.stroke(r.nextInt(CELLS), true); p.lift() }; 5, 6 -> if (p.mode == Mode.PLAN) p.spots().firstOrNull { it.id.key == Btn.HINT }?.let { h -> p.tap(h.id); p.hint?.let(p::tap) }; else -> p.tap(p.spots().random(r).id) }
                repeat(if (r.nextInt(10) == 0) 700 else r.nextInt(30)) { p.step() }; if (r.nextInt(500) == 0) time = Time.entries.random(r); if (p.closed) { time = Time.ENOUGH; p = fresh() }
            } }
        assertTrue("${ears.said.toSet().size}", ears.said.toSet().size > 120); assertEquals(emptySet<String>(), unknown(ears.said, texts))
    }
    /** Auch gewürfelte und selbst gebaute Inseln: jeder Wunsch, jede Fahrt, die irgendwo stehen bleibt, und jeder Dank. */
    @Test fun everyIsleIsRecorded() {
        val said = HashSet<String>(); val r = Random(3)
        for (isle in MISSIONS.map { it.isle } + (1..400).map(::surprise)) {
            said += isle.story(); for (h in Helper.entries) { said += isle.thanks(listOf(h)); said += isle.thanks(listOf(h, Helper.entries.first { it != h })) }
            for (h in Helper.entries) repeat(12) { val run = isle.drive(listOf(h), listOf(List(r.nextInt(12)) { Tile(Go.entries.random(r)) })); if (run.end != End.DONE) said += if (run.end == End.WALL) wall(run.wall, h) else isle.waits(run.last, run.who) }
        }
        assertTrue(said.size > 150); assertEquals(emptySet<String>(), unknown(said, texts))
    }
}
