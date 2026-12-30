package app.meinplayer.heldenkino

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
    private val texts = cinemaTexts()

    @Test fun nothingIsSaidThatNobodyRecorded() {
        val r = Random(5); val ears = FakeEars(); var time = Time.ENOUGH
        repeat(40) { round ->
            val world = World(List(8) { random(Hero.blank(it + 1), r.nextInt(999)) }, FILMS); val shelf = FakeShelf(if (round % 3 == 0) null else State(world, Desk(Page.entries.random(r), 1 + r.nextInt(8), 1 + r.nextInt(2))))
            var p = Play(shelf, ears, false, null, round % 2 == 0, Allowance { time }); p.greet(); time = Time.ENOUGH
            repeat(700) {
                if (r.nextInt(8) == 0) p.key(Key.entries.random(r)) else if (r.nextInt(25) == 0) p.back() else p.spots().randomOrNull(r)?.let { p.tap(it.id) }
                repeat(if (r.nextInt(12) == 0) 1500 else r.nextInt(40)) { p.step() }; if (r.nextInt(400) == 0) time = Time.entries.random(r)
                if (p.closed) { time = Time.ENOUGH; p = Play(shelf, ears, false, null, false, Allowance { time }, over = r.nextBoolean()); p.greet() }
            }
        }
        assertTrue("${ears.said.toSet().size}", ears.said.toSet().size > 400); assertEquals(emptySet<String>(), unknown(ears.said, texts))
    }
    /** Auch jeder Film, den sich ein Kind ausdenken kann, quer durch alle Möglichkeiten. */
    @Test fun everyFilmIsRecorded() {
        val r = Random(7); val said = HashSet<String>()
        repeat(30_000) {
            val cast = List(1 + r.nextInt(2)) { Hero(it + 1, power = Power.entries.random(r), name = r.nextInt(NAMES.size)) }
            val f = Film(1, cast, List(FEWEST + r.nextInt(2)) { Panel(Place.entries.random(r), Light.entries.random(r), Guest.entries.random(r), Mood.entries.random(r), Prop.entries.random(r), Deed.entries.random(r)) })
            said += f.intro; for (t in tell(f)) { said += t.opening; said += t.action }
        }
        assertEquals(emptySet<String>(), unknown(said, texts))
    }
    /** Stünden Name und Gast im selben Satz, würden aus wenigen Aufnahmen Tausende. */
    @Test fun nameAndGuestNeverShareASentence() {
        val things = Guest.entries.map { it.noun.call } + Prop.entries.map { it.noun.who.substringAfter(' ') }
        for (u in texts.flatMap(::units).toSet()) if (NAMES.any { it in u }) assertTrue(u, things.none { Regex("\\b$it\\b").containsMatchIn(u) })
    }
}
