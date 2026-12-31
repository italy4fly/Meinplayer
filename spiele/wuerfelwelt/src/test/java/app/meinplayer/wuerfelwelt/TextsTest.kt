package app.meinplayer.wuerfelwelt

import app.meinplayer.spiel.Allowance
import app.meinplayer.spiel.Key
import app.meinplayer.spiel.Time
import app.meinplayer.spiel.units
import app.meinplayer.spiel.unknown
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

/** Nichts wird gesagt, was nicht in der Liste für die Erzählerin steht. */
class TextsTest {
    private val texts = cubeTexts()

    @Test fun fewEnoughToRecord() { val all = texts.flatMapTo(LinkedHashSet(), ::units); println("${all.size} Aufnahmen, ${all.sumOf { it.length }} Zeichen"); assertTrue("${all.size}", all.size <= 210); assertTrue(all.sumOf { it.length } <= 5400); assertEquals(emptyList<String>(), all.filter { it.length > 100 || 'ß' in it }) }
    @Test fun nothingIsSaidThatNobodyRecorded() {
        val said = HashSet<String>(); var time = Time.ENOUGH
        for (seed in 1..40) { val r = Random(seed); time = Time.ENOUGH; val ears = FakeEars(); val shelf = FakeShelf(if (seed % 2 == 0) FULL else null)
            fun fresh() = Play(shelf, ears, false, null, seed % 3 == 0, Allowance { time }, r.nextInt(6) == 0).also { it.greet() }
            var p = fresh()
            repeat(1200) {
                when (r.nextInt(14)) { 0 -> p.back(); in 1..4 -> p.key(Key.entries.random(r)); 5, 6 -> { p.down(r.nextFloat() * 960, r.nextFloat() * 600); repeat(8) { p.step() }; p.lift() }; 7 -> p.hint?.let(p::tap); else -> p.tap(p.spots().random(r).id) }
                repeat(if (r.nextInt(10) == 0) 700 else r.nextInt(30)) { p.step() }; if (r.nextInt(500) == 0) time = Time.entries.random(r); if (p.closed) { time = Time.ENOUGH; p = fresh() }
            }; said += ears.said }
        for (tv in listOf(false, true)) { val c = Child(tv = tv); c.p.greet(); c.wait(30); c.press(Btn.START); c.wait(300); for (q in PLANS.take(9)) { if (c.p.world.site(q, c.p.isle.land, c.p.view.rot, MID) == null) { c.press(Btn.MOON); c.press(Btn.ISLES); c.press(Btn.NEW); c.press(Btn.LAND, 0) }; c.plan(q.id) }; said += c.ears.said }
        assertTrue("${said.size}", said.size > 90); assertEquals(emptySet<String>(), unknown(said, texts))
    }
    @Test fun everySheetIsRecorded() { val said = PLANS.flatMap { it.asks }.flatMap { listOf(it.wants(), it.sum(), it.count()) }; assertTrue(said.isNotEmpty()); assertEquals(emptySet<String>(), unknown(said, texts)); for (n in 1..6) { val b = bundles(n); assertTrue(n in b && b.size == 3 && b.all { it in 1..6 }) } }
}
