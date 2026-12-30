package app.meinplayer.sternenreise

import app.meinplayer.spiel.key
import app.meinplayer.spiel.units
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

/** Die Liste dessen, was die Erzählerin hier vorliest, passt genau zur Seite. */
class ReadingsTest {
    private val folder = File("src/main/assets/sternenreise")
    private val script = File(folder, "stimme.txt").readLines()

    @Test fun theListBelongsToThisPage() {
        val sha = MessageDigest.getInstance("SHA-1").apply { update(File(folder, "index.html").readText().substringAfter("<script>").substringBeforeLast("</script>").toByteArray()); update(File(folder, "rahmen.js").readBytes()) }.digest().joinToString("") { "%02x".format(it) }
        assertEquals("Die Seite hat sich geändert: node spiele/sternenreise/src/test/seite/texte.js neu, danach die Satzliste, siehe werkzeug/stimme/README.md", "# Seite $sha", script[1])
    }

    /** Geht jede Verzweigung der Seite durch und vergleicht. Wo es node nicht gibt, bleibt die Prüfsumme oben. */
    @Test fun thePageSaysNothingElse() {
        val run = try { ProcessBuilder("node", "src/test/seite/texte.js").redirectErrorStream(true).start() } catch (_: IOException) { return println("Ohne node nur die Prüfsumme geprüft") }
        val said = run.inputStream.bufferedReader().readText(); assertTrue(run.waitFor(2, TimeUnit.MINUTES)); assertEquals(said, 0, run.exitValue())
    }

    @Test fun lettersStayWithTheDevice() {
        val texts = journeyTexts(script); assertEquals(setOf(FRAME, "read", "count", "compare", "plus", "minus"), texts.keys)
        for ((group, all) in texts) for (u in all.flatMap(::units)) {
            assertTrue("$group: $u", u.none { it.isDigit() } && 'ß' !in u); assertFalse("Ein einzelner Buchstabe: $u", Regex("(^|[^\\p{L}])\\p{L}([^\\p{L}]|$)").containsMatchIn(u))
        }
        assertTrue(texts.values.all { SOON_WORDS in it }); assertTrue(NIGHT_WORDS in texts.getValue(FRAME) && ASLEEP_WORDS in texts.getValue(FRAME))
    }

    /** texte.js lässt weg, was sich nur neu zusammensetzt. Das stimmt nur, solange units() kurze Sätze gleich behandelt. */
    @Test fun shortSentencesAreTheSameHereAndThere() {
        assertEquals(listOf("Das ist lang genug. Elf Zeiche."), units("Das ist lang genug. Elf Zeiche.")); assertEquals(listOf("Das ist lang genug.", "Zwölf Zeich."), units("Das ist lang genug. Zwölf Zeich."))
        assertTrue("SHORT = 12;" in File("src/test/seite/texte.js").readText())
    }

    @Test fun everyExerciseKnowsAllItsRecordings() {
        val keys = journeyKeys(script)
        for (t in listOf("Plus rechnen. Zwei und drei. Wie viele sind das zusammen?", "Prima gemacht! Zwei plus drei ist fünf.", "Das war es noch nicht. Versuch es nochmal.")) for (u in units(t)) assertTrue(u, key(u) in keys.getValue("plus"))
        assertFalse(key("Zwei plus drei ist fünf.") in keys.getValue("minus"))
    }
}
