package app.meinplayer.v4

import app.meinplayer.heldenkino.NAMES
import app.meinplayer.heldenkino.cinemaTexts
import app.meinplayer.inselretter.isleTexts
import app.meinplayer.klotzhafen.harbourTexts
import app.meinplayer.spiel.ROOT
import app.meinplayer.spiel.SAMPLE
import app.meinplayer.spiel.key
import app.meinplayer.spiel.units
import app.meinplayer.sternenreise.journeyTexts
import app.meinplayer.wuerfelwelt.cubeTexts
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Die Satzliste für die Erzählerin: alles, was die vier Spiele sagen können, und was in der Sternenreise nicht von Buchstaben handelt. Mit -Psaetze schreibt dieser Test sie neu. */
class SentencesTest {
    @Test fun theListIsUpToDate() {
        val journey = journeyTexts(File(ROOT, "spiele/sternenreise/src/main/assets/sternenreise/stimme.txt").readLines())
        val games = (mapOf("Heldenkino" to cinemaTexts(), "Inselretter" to isleTexts(NAMES), "Klotzhafen" to harbourTexts(NAMES), "Würfelwelt" to cubeTexts(), "Hörprobe" to setOf(SAMPLE)) + journey.mapKeys { "Sternenreise ${it.key}" }).mapValues { (_, t) -> t.flatMap(::units).toSet() }
        val all = games.values.flatten().toSortedSet().toList(); val file = File(ROOT, "werkzeug/stimme/saetze.txt")
        println(games.map { (g, u) -> "$g ${u.size} Sätze, ${u.sumOf { it.length }} Zeichen" }.joinToString("; ") + "; zusammen ${all.size} Sätze, ${all.sumOf { it.length }} Zeichen")
        if (System.getProperty("saetze") != null) file.writeText(all.joinToString("\n", postfix = "\n"))
        assertEquals("Die Spiele sagen etwas Neues. Bitte die Liste erneuern, siehe werkzeug/stimme/README.md", all.joinToString("\n"), file.takeIf { it.exists() }?.readText().orEmpty().trimEnd())
        assertTrue("Sonst wird die App zu gross", all.size <= 3200 && all.sumOf { it.length } / 13 * 4 < 26_000)
        assertEquals("Jeder Satz hat seine eigene Aufnahme", all.size, all.map(::key).toSet().size)
        // Länger als zehn Sekunden kann der Abspieler eine Aufnahme nicht halten.
        for (u in all) assertTrue(u, u.length in 3..100 && u.last() in ".!?" && u == u.trim() && "  " !in u && 'ß' !in u && u[0].isUpperCase() && u.none { it in "{}$\"" })
    }
}
