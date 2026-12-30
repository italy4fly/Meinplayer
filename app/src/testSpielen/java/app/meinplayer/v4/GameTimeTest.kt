package app.meinplayer.v4

import app.meinplayer.spiel.Time
import app.meinplayer.spielen.Allotment
import app.meinplayer.spielen.GameTime
import app.meinplayer.spielen.summary
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.time.LocalDateTime
import java.time.ZoneId

/** Die Spielzeit für sich: zählen, ankündigen, ein neuer Tag, und eine Uhr, an der jemand gedreht hat. */
class GameTimeTest {
    @get:Rule val folder = TemporaryFolder()
    private val zone = ZoneId.of("Europe/Zurich")
    private val file by lazy { File(folder.root, "spielen/zeit.json") }
    /** Was die Uhr zeigt und wie lange das Gerät schon läuft, in Millisekunden. */
    private var clock = 0L; private var up = 1_000_000L; private var boot = 7
    /** Die Zeit aus dem Netz, falls das Gerät sie kennt. */
    private var net: Long? = null
    private fun set(day: Int, hour: Int, minute: Int = 0) { clock = LocalDateTime.of(2027, 1, day, hour, minute).atZone(zone).toInstant().toEpochMilli() }
    private fun pass(minutes: Int) { clock += minutes * 60_000L; up += minutes * 60_000L }
    private fun open(zone: ZoneId = this.zone) = GameTime(file, { clock }, { up }, boot, zone, { net }) { it() }
    private fun GameTime.play(minutes: Int, kid: String = "a") = (1..minutes * 60).map { spend(kid, 1000).also { clock += 1000; up += 1000 } }
    init { set(4, 15) }

    @Test fun twentyMinutesAndOneAnnouncement() {
        val t = open(); assertEquals(20, t.of("a").limit); assertFalse(t.of("a").over)
        val said = t.play(20); assertEquals("Genau eine Ankündigung", 1, said.count { it == Time.SOON }); assertEquals("Drei Minuten vorher", 17 * 60 - 1, said.indexOf(Time.SOON))
        assertEquals("Erst ganz am Schluss", 20 * 60 - 1, said.indexOf(Time.OVER)); assertTrue(t.of("a").over)
        assertFalse("Jedes Kind für sich", t.of("b").over)
    }

    @Test fun aRestartForgetsNothing() {
        val t = open(); t.play(12); t.flush(); val again = open(); assertEquals(t.of("a").used, again.of("a").used)
        boot++; up = 5_000; assertEquals("Auch das Gerät neu gestartet", t.of("a").used, open().of("a").used)
        // Mitten im Spiel abgeschossen, ohne Abschied: höchstens zehn Sekunden sind vergessen.
        again.play(5); assertTrue(open().of("a").used >= again.of("a").used - 10_000)
    }

    @Test fun aNewDayBeginsAtFour() {
        set(4, 23, 30); val t = open(); t.play(20); assertTrue(t.of("a").over)
        pass(4 * 60 + 9); assertTrue("3.59 Uhr", t.of("a").over); pass(1); assertFalse("4 Uhr", t.of("a").over); assertEquals(0, t.of("a").used)
        assertEquals("Und es wird wieder angekündigt", 1, t.play(20).count { it == Time.SOON })
    }

    @Test fun aChangedClockGivesNoNewTime() {
        val t = open(); t.play(20); clock += 24 * 3_600_000L; assertTrue("Einen Tag vorgestellt", t.of("a").over); assertTrue("Und die App neu gestartet", open().of("a").over)
        clock -= 9 * 24 * 3_600_000L; assertTrue("Zurückgestellt", t.of("a").over); assertTrue(open().of("a").over)
        assertTrue("Andere Zeitzone", open(ZoneId.of("Pacific/Auckland")).of("a").over)
        up += 14 * 3_600_000L; assertFalse("Der echte nächste Morgen kommt trotzdem", open().of("a").over)
    }

    /** Neu gestartet und die Uhr verstellt: Der erste Blick darauf gilt, danach hilft auch kein Neustart der App mehr. */
    @Test fun theClockIsReadOncePerBootEvenIfNobodyPlays() {
        open().play(20); boot++; up = 5_000; assertTrue(open().of("a").over)
        clock += 24 * 3_600_000L; assertTrue("App geschlossen, Uhr vorgestellt, App geöffnet", open().of("a").over)
    }

    /** Die Uhr ging einmal ein Jahr vor: Wer den schlafenden Hafen danach öffnet, darf am nächsten Tag wieder spielen und nicht erst in einem Jahr. */
    @Test fun aDayInTheFutureDoesNotLockForever() {
        clock += 365 * 24 * 3_600_000L; open().apply { play(20); flush() }; clock -= 365 * 24 * 3_600_000L; boot++; up = 5_000
        val t = open(); assertTrue(t.enter("a").over); t.flush(); pass(24 * 60); assertFalse(open().of("a").over)
    }

    @Test fun theTimeFromTheNetBeatsTheClock() {
        net = clock; val t = open(); t.play(20)
        boot++; up = 5_000; clock += 24 * 3_600_000L; assertTrue("Neustart und Uhr vorgestellt", open().of("a").over)
        // Ohne Netz neu gestartet und mit falschem Tag gespielt: Kommt das Netz zurück, gibt es dafür nichts obendrauf, und morgen wieder Zeit.
        val right = net!!; net = null; boot++; up = 5_000; val u = open(); assertFalse(u.of("a").over); u.play(20); net = right; assertTrue(u.enter("a").over)
        net = right + 24 * 3_600_000L; assertFalse(u.of("a").over)
        // Der Fernseher ging mit falscher Uhr an: Sobald er die richtige kennt, stimmt auch der Tag.
        net = null; set(8, 23); boot++; up = 5_000; val v = open(); v.play(20); set(9, 5); net = clock; assertFalse(v.of("a").over)
    }

    /** Die Batterie war leer, die Uhr steht auf einem alten Datum: keine Extrazeit, aber auch keine ewige Sperre. */
    @Test fun aClockThatWentWrongHealsItself() {
        set(9, 15); val t = open(); t.play(20); boot++; up = 1_000; set(5, 9); val u = open(); assertTrue(u.of("a").over)
        u.limit("a", 20); pass(24 * 60); assertFalse("Am nächsten Tag gibt es wieder Zeit", u.of("a").over)
        // Ein Datum von vor Jahren glaubt die App gar nicht erst.
        clock = 1_000; boot++; up = 1_000; val v = open(); set(11, 9); v.play(1); assertEquals(LocalDateTime.of(2027, 1, 11, 9, 0).toLocalDate().toEpochDay(), v.of("a").day)
    }

    @Test fun parentsDecide() {
        val t = open(); t.play(20); t.tenMore("a"); assertFalse(t.of("a").over); assertEquals("Heute noch 10 Minuten, sonst 20 Minuten am Tag", t.of("a").summary())
        val more = t.play(10); assertEquals("Auch die Zugabe endet mit Ankündigung", 1, more.count { it == Time.SOON }); assertEquals(Time.OVER, more.last()); assertEquals("20 Minuten am Tag, für heute aufgebraucht", t.of("a").summary())
        pass(24 * 60); assertEquals("Die Zugabe galt nur heute", 20 * 60_000L, t.of("a").left)
        t.limit("a", 45); t.play(30); assertEquals("45 Minuten am Tag, heute noch 15 Minuten", t.of("a").summary()); t.limit("a", 30); assertEquals("30 Minuten am Tag, für heute aufgebraucht", t.of("a").summary())
        t.limit("a", 0); assertEquals(0, open().of("a").limit); assertTrue(t.of("a").over); assertEquals(Time.OVER, t.spend("a", 1000))
        // Uneingeschränkt: Auch nach einem langen Tag wird nie etwas angekündigt.
        t.limit("a", Allotment.ALL); assertEquals("Uneingeschränkt", t.of("a").summary()); assertTrue(t.play(300).all { it == Time.ENOUGH }); assertEquals("Uneingeschränkt", open().of("a").summary())
    }

    @Test fun theSliderGoesInTens() {
        val up = generateSequence(0) { Allotment.next(it, true).takeIf { n -> n != it } }.toList()
        assertEquals((0..240 step 10).toList() + Allotment.ALL, up); assertEquals(up.reversed(), generateSequence(Allotment.ALL) { Allotment.next(it, false).takeIf { n -> n != it } }.toList())
        up.forEach { assertEquals(it, Allotment.at(Allotment.place(it))) }
        assertEquals("Knapp daneben bleibt es bei 240", 240, Allotment.at(Allotment.place(240) + 1f))
        assertEquals("Frühere Werte liegen dazwischen", listOf(40, 50), listOf(Allotment.next(45, false), Allotment.next(45, true)))
    }

    @Test fun pairingTakesTheTimeAlong() {
        val t = open(); t.play(8, "alt"); t.limit("alt", 30); t.play(3, "neu"); t.rename(mapOf("alt" to "neu", "x" to "x")); assertEquals(30, t.of("neu").limit); assertEquals(8 * 60_000L, open().of("neu").used); assertEquals(0, t.of("alt").used)
    }

    @Test fun rubbishInTheFileIsNoReasonToCrash() { file.parentFile!!.mkdirs(); file.writeText("Unsinn"); assertEquals(20, open().of("a").limit) }
}
