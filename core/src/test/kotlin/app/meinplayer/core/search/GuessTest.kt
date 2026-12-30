package app.meinplayer.core.search

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GuessTest {
    private val names = listOf("Tatort", "Tatort Berlin", "Tagesschau", "Das Boot", "Bergdoktor", "Zwerg Nase", "RTL", "ProSieben", "Löwenzahn", "Der Schuh des Manitu", "Up")
    private fun guess(q: String) = Guess.nearest(q, names.asSequence())
    @Test fun typosFindTheirName() {
        for ((q, want) in listOf("tatrot" to "Tatort", "tagesshcau" to "Tagesschau", "dasboot" to "Das Boot", "bergdokter" to "Bergdoktor", "löwenzan" to "Löwenzahn", "loewenzahn" to "Löwenzahn", "schuh manito" to "Der Schuh des Manitu", "prosiben" to "ProSieben")) assertEquals(q, want, guess(q))
    }
    @Test fun nothingNearGivesNothing() { for (q in listOf("xyzxyz", "", "  ", "?", "qq", "a b c d e f g")) assertNull(q, guess(q)) }
    @Test fun whatIsAlreadyRightIsNotSuggested() = assertNull(guess("Tatort"))
    @Test fun aLongListIsQuick() {
        val many = List(30_000) { "Titel ${it * 7919 % 30_011} Nummer ${it % 97}" } + "Das Wunder von Bern"; Guess.nearest("wundre bern", many.asSequence())
        val t = System.nanoTime(); assertEquals("Das Wunder von Bern", Guess.nearest("wundre bern", many.asSequence())); assertTrue("${(System.nanoTime() - t) / 1_000_000} ms", System.nanoTime() - t < 2_000_000_000)
    }
}
