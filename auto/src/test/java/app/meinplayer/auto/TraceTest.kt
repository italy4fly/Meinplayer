package app.meinplayer.auto

import org.junit.Assert.assertEquals
import org.junit.Test

/** Aus Zählerständen wird ein Satz, der sagt, woran es lag. */
class TraceTest {
    private val trace = Trace()
    private var now = 1_000_000L; private var lost = 0; private var shown = 0

    /** So viele Sekunden mit je so vielen verlorenen von 50 Bildern. */
    private fun play(seconds: Int, bad: Int = 0) { trace.run(now); repeat(seconds) { now += 1_000; lost += bad; shown += 50 - bad; trace.count(now, lost, shown) }; trace.rest(now) }
    private fun says(text: String) = assertEquals(text, trace.words(now))

    @Test fun `sauber gelaufen`() { play(41); says("Gespielt 0:41, etwa 50 Bilder/s: kein Bild verloren, 2050 gezeigt; kein Unterbruch") }
    @Test fun `nur am Anfang`() { play(4, 20); play(37); says("Gespielt 0:41, etwa 50 Bilder/s: 80 Bilder verloren, 1970 gezeigt, alle in den ersten 5 s; kein Unterbruch") }
    @Test fun `auf einmal mittendrin`() { play(1, 1); play(22); play(3, 30); play(15); says("Gespielt 0:41, etwa 50 Bilder/s: 91 Bilder verloren, 1959 gezeigt, fast alle auf einmal nach 0:23; kein Unterbruch") }
    @Test fun `über die ganze Zeit`() { play(20, 19); play(1); play(5, 21); play(15, 20); says("Gespielt 0:41, etwa 50 Bilder/s: 785 Bilder verloren, 1265 gezeigt, verteilt auf 40 von 41 s, am Anfang 95, am meisten nach 0:21 (105); kein Unterbruch") }
    @Test fun `ganz kurz und nur eines`() { play(1, 1); says("Gespielt 0:01: 1 Bild verloren, 49 gezeigt, alle in den ersten 5 s; kein Unterbruch") }

    @Test fun `Unterbrüche zählen mit ihrer Dauer, Sprünge und Pausen nicht`() {
        play(5); trace.dry(now); now += 2_500; trace.flows(now)
        trace.jump(now); trace.dry(now); now += 9_000; trace.flows(now)
        play(5); now += 60_000
        says("Gespielt 0:10, etwa 50 Bilder/s: kein Bild verloren, 500 gezeigt; 1 Unterbruch, zusammen 2,5 s")
        trace.dry(now); trace.dry(now); now += 20_000
        says("Gespielt 0:10, etwa 50 Bilder/s: kein Bild verloren, 500 gezeigt; 2 Unterbrüche, zusammen 22,5 s")
    }

    @Test fun `beginnt der Player neu zu zählen, geht nichts verloren`() { play(10, 1); trace.renew(); lost = 0; shown = 0; play(10, 1); says("Gespielt 0:20, etwa 50 Bilder/s: 20 Bilder verloren, 980 gezeigt, verteilt auf 20 von 20 s, am Anfang 5, am meisten nach 0:00 (5); kein Unterbruch") }
}
