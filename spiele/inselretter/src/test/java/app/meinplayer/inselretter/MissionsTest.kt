package app.meinplayer.inselretter

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Jeder Einsatz ist lösbar, ausgerechnet und danach wirklich gefahren. */
class MissionsTest {
    private fun plans(m: Mission, way: List<Pair<Int, Tile>>) = m.best.indices.map { who -> way.filter { it.first == who }.map { it.second } }
    private fun List<Pair<Int, Tile>>.text() = joinToString(" ") { (w, t) -> "$w${t.go}${if (t.n > 1) "x${t.n}" else ""}" }

    @Test fun everyMissionCanBeSolved() {
        assertTrue(MISSIONS.size >= 24); assertEquals(0, MISSIONS.size % PER_CHART)
        val steps = MISSIONS.mapIndexed { i, m ->
            assertEquals("Einsatz ${i + 1}", CELLS, m.isle.cells.length); assertEquals(m.best.size, m.isle.starts.size); assertEquals("Einsatz ${i + 1} bleibt beim Aufräumen, wie er ist", m.isle, m.isle.tidy()); assertEquals(m.isle, Isle.read(m.isle.write()))
            val t = System.nanoTime(); val way = m.isle.solve(m.best, m.times); println("${i + 1}: ${way?.text()}  ${(System.nanoTime() - t) / 1_000_000} ms"); assertNotNull("Einsatz ${i + 1}", way)
            val plan = plans(m, way!!); assertTrue("Passt aufs Band", plan.all { it.size <= if (m.best.size == 1) SLOTS else SLOTS_TWO })
            val tour = m.isle.drive(m.best, plan); assertEquals(End.DONE, tour.end); assertTrue(tour.last.done)
            way.sumOf { it.second.n }
        }
        val charts = steps.chunked(PER_CHART).map { it.average() }; println("$steps $charts")
        assertTrue("Es beginnt ganz leicht", steps[0] <= 2); assertTrue("Und wird langsam länger", charts[0] < charts[2] && charts[2] < charts[3])
    }

    /** Wo zwei fahren, braucht es wirklich beide. */
    @Test fun twoHelpersNeedEachOther() = MISSIONS.filter { it.best.size == 2 }.also { assertTrue(it.size >= 3) }.forEach { m ->
        val s = m.isle.scene(); for (h in m.best) { val solo = m.isle.copy(cells = m.isle.cells.replace(if (h == m.best[0]) 'Z' else 'S', '#').replace('Z', 'S')); assertNull("${m.say} $h", solo.solve(listOf(h), true)) }; assertEquals(2, s.at.size)
    }

    /** Auf den ersten Inseln führt jede Wahl ans Ziel. */
    @Test fun onTheFirstChartEveryHelperIsRight() = MISSIONS.take(PER_CHART).forEach { m -> for (h in Helper.entries) assertNotNull("${m.say} $h", m.isle.solve(listOf(h), m.times)?.takeIf { it.size <= SLOTS }) }
}
