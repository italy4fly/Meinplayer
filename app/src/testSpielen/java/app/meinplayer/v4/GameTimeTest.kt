package app.meinplayer.v4

import app.meinplayer.data.SpielbuchStore
import app.meinplayer.data.kid
import app.meinplayer.data.merge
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

    /** Die Ansage passte gerade nicht: Sie kommt eine Sekunde später wieder, und auch nach einem Neustart. */
    @Test fun anAnnouncementNobodySawComesAgain() {
        val t = open(); assertEquals(Time.SOON, t.play(17).last()); t.later("a"); assertEquals(Time.SOON, t.spend("a", 1000)); assertEquals("Einmal genügt", 0, t.play(1).count { it == Time.SOON })
        t.later("a"); t.flush(); assertEquals(Time.SOON, open().spend("a", 1000)); t.later("a"); t.play(5); t.later("a"); assertEquals("Nach dem Ende gibt es nichts mehr anzukündigen", Time.OVER, t.spend("a", 1000))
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

    // ---- Mehrere Geräte ----

    /** Ein Gerät mit eigener Uhr, eigener Datei und eigenem Spielbuch. [ahead] geht seine Uhr vor. */
    private inner class Device(name: String, var ahead: Long = 0) {
        val dir = File(folder.root, name).apply { mkdirs() }; val store = SpielbuchStore(dir) { }
        private fun new() = GameTime(File(dir, "zeit.json"), { clock + ahead }, { up }, boot, zone, { null }, store) { it() }
        var time = new()
        fun restart() { time.flush(); time = new(); time.enrol(KIDS); hear() }
        fun hear() = time.hear(store.book.value, KIDS)
        fun play(minutes: Int) = time.play(minutes)
        val left get() = time.of("a").left / 60_000
    }
    private val KIDS = setOf("a", "b")
    /** Abgleich, wie ihn die App macht: eintragen, tauschen, zuhören. */
    private fun sync(vararg all: Device) { all.forEach { it.time.report(KIDS) }; val b = all.map { it.store.book.value }.reduce(::merge); all.forEach { d -> d.store.change { merge(it, b) }; d.hear() } }

    @Test fun theTimeCountsOnAllDevicesTogether() {
        val tv = Device("tv"); val tab = Device("tab"); tv.play(12); sync(tv, tab); assertEquals(8, tab.left); assertEquals("20 Minuten am Tag, heute noch 8 Minuten", tab.time.of("a").summary())
        val said = tab.play(8); assertEquals(1, said.count { it == Time.SOON }); assertEquals(Time.OVER, said.last()); assertEquals("Der Fernseher weiss es noch nicht", 8, tv.left)
        sync(tv, tab); assertTrue(tv.time.of("a").over); assertFalse(tv.time.of("b").over)
        pass(24 * 60); assertEquals(20, tv.left); assertEquals("Der gestrige Bericht zählt heute nicht mehr", 20, tab.left)
    }

    /** Beide ohne WLAN: Jedes zählt für sich, danach zählt beides. Mehr als zweimal die Zeit gibt es nie, und niemand bekommt sie abgezogen. */
    @Test fun bothOfflineAndALateReport() {
        val tv = Device("tv"); val tab = Device("tab"); tv.play(15); tab.play(15); sync(tv, tab); assertTrue(tv.time.of("a").over); assertTrue(tab.time.of("a").over)
        set(5, 9); up += 18 * 3_600_000L; assertEquals(20, tv.left)
        // Das Tablet meldet erst heute, was es gestern noch gespielt hat. Das nimmt von heute nichts weg.
        val old = tab.store.book.value; sync(tv, tab); assertEquals(20, tv.left); tv.store.change { merge(it, old) }; tv.hear(); assertEquals(20, tv.left)
        tab.play(5); sync(tv, tab); assertEquals(15, tv.left); assertEquals(15, tab.left)
    }

    /** Eine alte Meldung zählt nicht doppelt und dreht nichts zurück. */
    @Test fun reportsOnlyGrow() {
        val tv = Device("tv"); val tab = Device("tab"); tv.play(5); sync(tv, tab); val old = tv.store.book.value; tv.play(5); sync(tv, tab); tab.store.change { merge(it, old) }; tab.hear(); assertEquals(10, tab.left)
        repeat(3) { sync(tv, tab) }; val b = tv.store.book.value; tv.time.report(KIDS); assertEquals("Wer nichts spielt, meldet nichts Neues", b, tv.store.book.value)
        tv.restart(); tv.play(1); sync(tv, tab); assertEquals("Auch nach einem Neustart geht es weiter", 9, tab.left)
    }

    /** Das Handy der Eltern hat noch nie von der heutigen Spielzeit gehört. Es gibt trotzdem genau zehn Minuten, zusammen auf allen Geräten. */
    @Test fun tenMinutesFromAPhoneThatKnowsNothingYet() {
        val tv = Device("tv"); val tab = Device("tab"); val phone = Device("handy"); tv.play(12); tab.play(9); sync(tv, tab); assertTrue(tv.time.of("a").over)
        phone.time.tenMore("a"); assertEquals(10, phone.left); sync(phone, tv); assertEquals(10, tv.left); assertEquals("Heute noch 10 Minuten, sonst 20 Minuten am Tag", tv.time.of("a").summary())
        sync(tv, tab); assertEquals(10, tab.left); tv.play(4); sync(tv, tab); assertEquals(6, tab.left); assertEquals(6, tv.left)
        val said = tab.play(6); assertEquals(1, said.count { it == Time.SOON }); assertEquals(Time.OVER, said.last()); sync(tv, tab, phone); assertEquals(listOf(0L, 0L, 0L), listOf(tv.left, tab.left, phone.left))
        // Dieselbe Zugabe gilt nur einmal, auch nach einem Neustart. Eine zweite gilt wieder.
        tv.restart(); sync(tv, tab); assertEquals(0, tv.left); tab.time.tenMore("a"); sync(tv, tab); assertEquals(10, tv.left); assertEquals(10, tab.left)
        // Eine neue Grenze beendet sie überall.
        phone.time.limit("a", 40); sync(tv, tab, phone); assertEquals(listOf(40L - 31, 40L - 31, 40L - 31), listOf(tv.left, tab.left, phone.left))
        phone.time.tenMore("a"); sync(tv, tab, phone); pass(24 * 60); sync(tv, tab, phone); assertEquals("Morgen gilt sie nicht mehr", listOf(40L, 40L, 40L), listOf(tv.left, tab.left, phone.left))
    }

    @Test fun aClockThatIsADayOrYearsAhead() {
        for ((n, days) in listOf(1L, 3 * 365L).withIndex()) {
            val tv = Device("tv$n", days * 24 * 3_600_000L); val tab = Device("tab$n"); tv.play(15); sync(tv, tab)
            if (days == 1L) assertEquals("Einen Tag vor: zählt mit", 5, tab.left) else assertEquals("Ein Unsinnsdatum sperrt niemanden", 20, tab.left)
            // Sobald die Uhr stimmt, zählt es wieder richtig, und das falsche Datum ist weg.
            tv.ahead = 0; boot++; up += 1000; tv.restart(); tv.play(1); sync(tv, tab); assertEquals(4, tab.left)
        }
    }

    @Test fun fourInTheMorningOnAllDevices() {
        set(4, 23, 30); val tv = Device("tv"); val tab = Device("tab"); tv.play(20); sync(tv, tab); pass(4 * 60 + 9); sync(tv, tab); assertTrue("3.59 Uhr", tab.time.of("a").over); pass(1); assertFalse(tab.time.of("a").over); tab.play(5); sync(tv, tab); assertEquals(15, tv.left)
    }

    /** 4.7 zählte je Gerät. Aus „Aus“ hier wird nicht „Aus“ überall, und bei verschiedenen Zeiten gilt die kleinere, bis die Eltern entscheiden. */
    @Test fun theUpdateKeepsWhatWasSet() {
        fun device(name: String, limit: Int) = File(folder.root, name).apply { mkdirs() }.let { File(it, "zeit.json").writeText("""{"kids":{"a":{"limit":$limit,"day":0,"used":0,"hidden":["wuerfelwelt"]}}}""") }.let { Device(name).also { d -> d.time.enrol(KIDS); d.hear() } }
        val off = device("aus", 0); assertEquals(20, off.time.of("a").limit); assertFalse(off.time.here("a")); assertTrue("Das andere Kind gab es noch nicht", off.time.here("b"))
        assertEquals("Die Voreinstellung sagt den anderen nichts", null, off.store.book.value.kid("a").limit)
        val twenty = device("zwanzig", 20); val more = device("mehr", 45); assertEquals(45, more.time.of("a").limit); sync(off, twenty, more)
        for (d in listOf(off, twenty, more)) { assertEquals(45, d.time.of("a").limit); assertTrue("wuerfelwelt" in d.time.of("a").hidden); assertTrue("Die Eltern sehen es noch", "a" in d.time.book.value.ask) }; assertFalse(off.time.here("a")); assertTrue(more.time.here("a"))
        val less = device("weniger", 30); sync(less, more); assertEquals(30, more.time.of("a").limit)
        // Einmal „Passt“ genügt für alle Geräte.
        sync(off, twenty, more, less); twenty.time.agree("a"); sync(off, twenty, more, less); for (d in listOf(off, twenty, more, less)) { assertTrue(d.time.book.value.ask.isEmpty()); assertEquals("Die kleinere", 30, d.time.of("a").limit) }; assertEquals(1, setOf(off, twenty, more, less).map { it.time.of("a").limit }.toSet().size)
        off.restart(); assertFalse("Und fragt nie wieder", "a" in off.time.book.value.ask); assertFalse(off.time.here("a"))
        // Jede wirkliche Entscheidung geht vor.
        val late = device("spaet", 10); less.time.limit("a", 60); sync(less, late); assertEquals(60, late.time.of("a").limit)
    }

    /** „Passt“ auf dem Handy, und erst Tage später bekommt der Fernseher das Update: Seine eigene Zeit gilt nicht mehr. Das sehen die Eltern dort noch einmal. */
    @Test fun aLimitFromALateDeviceIsNotReplacedInSilence() {
        fun device(name: String, limit: Int) = File(folder.root, name).apply { mkdirs() }.let { File(it, "zeit.json").writeText("""{"kids":{"a":{"limit":$limit,"day":0,"used":0}}}""") }.let { Device(name).also { d -> d.time.enrol(KIDS); d.hear() } }
        val phone = device("handy", 60); phone.time.agree("a"); val tv = device("fernseher", 30); assertEquals(30, tv.time.of("a").limit); sync(phone, tv); assertEquals(60, tv.time.of("a").limit); assertTrue("a" in tv.time.book.value.ask); assertTrue(phone.time.book.value.ask.isEmpty())
        repeat(2) { sync(phone, tv) }; tv.restart(); sync(phone, tv); assertTrue("Auch nach einem Neustart", "a" in tv.time.book.value.ask); tv.time.agree("a"); sync(phone, tv); tv.restart(); assertTrue(tv.time.book.value.ask.isEmpty()); assertEquals(60, tv.time.of("a").limit)
        // Dasselbe oder gar nichts eingestellt: nichts zu fragen. Und was jemand seither wirklich geändert hat, gilt ohne Frage.
        for ((n, d) in listOf(device("gleich", 60), device("nichts", 20)).withIndex()) { sync(phone, d); assertTrue("$n", d.time.book.value.ask.isEmpty()) }
        val late = device("spaet", 30); sync(phone, late); assertTrue("a" in late.time.book.value.ask); phone.time.limit("a", 45); sync(phone, late); assertTrue(late.time.book.value.ask.isEmpty()); assertEquals(45, late.time.of("a").limit)
        val last = device("zuletzt", 10); sync(phone, last); assertTrue(last.time.book.value.ask.isEmpty())
    }

    @Test fun whatParentsDecideReachesEveryDevice() {
        val tv = Device("tv"); val tab = Device("tab"); tv.time.limit("a", 60); tv.time.show("a", "heldenkino", false); tv.time.count("a", "sternenreise", false); sync(tv, tab)
        tab.time.of("a").let { assertEquals(60, it.limit); assertEquals(setOf("heldenkino"), it.hidden); assertEquals(setOf("sternenreise"), it.free) }
        tab.time.show("a", "heldenkino", true); tab.time.count("a", "sternenreise", true); sync(tv, tab); assertTrue(tv.time.of("a").run { hidden.isEmpty() && free.isEmpty() })
        tv.time.here("a", false); sync(tv, tab); assertTrue("Ein Schalter nur für dieses Gerät", tab.time.here("a"))
        // Geht das Spielbuch verloren, bleibt hier gültig, was zuletzt galt.
        assertEquals(60, GameTime(File(tab.dir, "zeit.json"), { clock }, { up }, boot, zone) { it() }.of("a").limit)
    }
}
