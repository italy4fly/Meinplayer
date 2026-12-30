package app.meinplayer.spiel

import org.junit.Assert.assertEquals
import org.junit.Test

/** Welche Stimme die Spiele nehmen. */
class VoicesTest {
    private fun list(vararg s: Speaker, own: String? = null) = ranked(s.toList(), own).map { it.id }

    @Test fun onlyGermanOnesThatNeedNoInternet() = assertEquals(listOf("da"), list(Speaker("en", "en", "GB", 500), Speaker("netz", "de", "DE", 500, online = true), Speaker("fehlt", "de", "DE", 500, missing = true), Speaker("da", "de", "DE", 200)))
    @Test fun aSwissSubstituteComesLast() = assertEquals(listOf("de", "at", "ohne", "ch"), list(Speaker("ch", "de", "CH", 500), Speaker("ohne", "de", "", 500, 100), Speaker("at", "de", "AT", 300), Speaker("de", "de", "DE", 300)))
    @Test fun qualityThenSpeedThenTheDevicesOwn() {
        assertEquals(listOf("gut", "flink", "langsam"), list(Speaker("langsam", "de", "DE", 300, 400), Speaker("flink", "de", "DE", 300, 100), Speaker("gut", "de", "DE", 400, 500)))
        assertEquals(listOf("c", "a", "b"), list(Speaker("b", "de", "DE"), Speaker("a", "de", "DE"), Speaker("c", "de", "DE"), own = "c"))
    }
    @Test fun theOrderNeverDependsOnTheDevicesList() { val all = ('a'..'f').map { Speaker("$it", "de", "DE") }; for (n in 0..9) assertEquals(all, ranked(all.shuffled(java.util.Random(n.toLong())))) }
    @Test fun otherMakersWriteThreeLetters() = assertEquals(listOf("s", "ch"), list(Speaker("ch", "de", "CH", 400), Speaker("s", "deu", "DEU", 300)))

    @Test fun parentsComeFirstAsLongAsTheirVoiceIsThere() {
        val all = listOf(Speaker("a", "de", "DE", 500), Speaker("b", "de", "DE", 200), Speaker("c", "de", "DE", 100, missing = true))
        assertEquals(listOf("b", "a"), wanted(all, "b").map { it.id }); assertEquals(listOf("a", "b"), wanted(all, "c").map { it.id }); assertEquals(listOf("a", "b"), wanted(all, "gibt es nicht").map { it.id }); assertEquals(emptyList<Speaker>(), wanted(emptyList(), "b"))
    }

    @Test fun longVowelsStayLong() {
        assertEquals("Der Ballon ist riesengroß. Weiß. Süße Füße draußen, außer dreißig. Das heißt: Größer!", forEar("Der Ballon ist riesengross. Weiss. Süsse Füsse draussen, ausser dreissig. Das heisst: Grösser!"))
        val same = "Wie soll dein Held aussehen? Der Schlüssel, das Kissen, ein bisschen Wasser. Fluss, müssen, Preisschild, lass, Schloss, passt."; assertEquals(same, forEar(same))
    }
}
