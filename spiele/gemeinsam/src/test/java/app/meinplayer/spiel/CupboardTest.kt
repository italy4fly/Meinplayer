package app.meinplayer.spiel

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File

/** Was gebaut ist, geht nicht verloren, auch wenn der Speicher einmal nicht mitmacht. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CupboardTest {
    private fun cupboard() = Cupboard(RuntimeEnvironment.getApplication(), "spielen/probe.txt", "probe", { t -> t.removePrefix("probe ").takeIf { it != t } }, { "probe $it" })
    private val file = cupboard().file; private val aside = File(file.path + ".kaputt")

    @Test fun nobodyWasHereYet() { val c = cupboard(); assertNull(c.load()); assertFalse(c.unreadable); c.save("eins"); c.flush(); assertEquals("probe eins", file.readText()); assertFalse(aside.exists()); assertEquals("eins", cupboard().load()) }

    @Test fun aStrangeTextIsKeptAside() { file.writeText("Unsinn"); val c = cupboard(); assertNull(c.load()); assertTrue(c.unreadable); assertEquals("Unsinn", file.readText()); c.save("neu"); c.flush(); assertEquals("probe neu", file.readText()); assertEquals("Unsinn", aside.readText()) }

    /** Als Ordner lässt sich die Datei nicht öffnen, und da ist sie trotzdem. */
    @Test fun whatCannotBeReadIsNotOverwritten() { file.mkdirs(); File(file, "inhalt").writeText("x"); val c = cupboard(); assertNull(c.load()); assertTrue(c.unreadable); c.save("neu"); c.flush(); assertEquals("probe neu", file.readText()); assertEquals("x", File(aside, "inhalt").readText()) }

    @Test fun aFailedWriteIsTriedAgain() {
        val c = cupboard(); c.save("eins"); c.flush()
        // Solange hier ein Ordner im Weg steht, kann Android nicht schreiben.
        val block = File(file.path + ".new").apply { mkdirs() }; File(block, "x").writeText("x"); c.save("zwei"); c.flush(); c.flush(); assertEquals("probe eins", file.readText())
        block.deleteRecursively(); c.flush(); assertEquals("probe zwei", file.readText())
        File(block, "x").apply { parentFile!!.mkdirs(); writeText("x") }; c.save("drei"); c.flush(); c.save("vier"); block.deleteRecursively(); c.flush(); assertEquals("Der neuere gewinnt", "probe vier", file.readText())
    }
}
