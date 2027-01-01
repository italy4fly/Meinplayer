package app.meinplayer.v4

import app.meinplayer.spiel.Tune
import app.meinplayer.spielen.RadioRule
import app.meinplayer.spielen.RadioRules
import app.meinplayer.spielen.RadioSet
import app.meinplayer.spielen.Receiver
import app.meinplayer.spielen.STATIONS
import app.meinplayer.spielen.at
import app.meinplayer.spielen.Sign
import app.meinplayer.spielen.Station
import app.meinplayer.spielen.summary
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/** Das Radio für sich, mit einer Uhr von Hand: beginnen, enden, blenden, leiser werden, und was bei Störungen geschieht. */
class RadioSetTest {
    @get:Rule val folder = TemporaryFolder()
    private var clock = 1_000_000L
    /** Was der Empfänger gerade tut, wie oft er begonnen hat und jede Lautstärke, die er bekam. */
    private var now: Station? = null; private var starts = 0; private val loud = mutableListOf<Float>()
    private val receiver = object : Receiver {
        override fun play(station: Station) { now = station; starts++ }
        override fun stop() { now = null }
        override fun volume(to: Float) { loud += to }
    }
    private val radio = RadioSet(receiver, STATIONS[0]) { clock }
    private val tune get() = radio.stand.value.tune
    private fun pass(ms: Long) { val end = clock + ms; while (clock < end) { val w = radio.step() ?: Long.MAX_VALUE; clock = if (w > end - clock) end else clock + w }; radio.step() }
    private fun on(s: Station = STATIONS[0]) { radio.tap(s); pass(300); radio.sign(Sign.SOUND); pass(2_000) }

    @Test fun beginsSoftlyAndStopsOnTheSecondTap() {
        assertEquals(Tune.OFF, tune); assertNull("Aus kostet nichts", radio.step())
        radio.tap(STATIONS[0]); assertEquals(Tune.SEARCHING, tune); pass(500); assertEquals("Noch kein Ton", 0f, loud.last()); radio.sign(Sign.SOUND); assertEquals(Tune.PLAYING, tune)
        pass(500); assertTrue("Nicht plötzlich laut: ${loud.last()}", loud.last() in .3f..0.7f); pass(700); assertEquals(1f, loud.last())
        assertTrue("Und ohne Sprung", loud.zipWithNext().all { (a, b) -> b - a <= .11f })
        radio.tap(STATIONS[0]); assertEquals(Tune.OFF, tune); assertEquals("Es verklingt noch", STATIONS[0], now); pass(500); assertNull(now); assertNull(radio.step())
    }

    @Test fun changingTheStationFadesBetweenThem() {
        on(); radio.tap(STATIONS[1]); assertEquals(Tune.SEARCHING, tune); assertEquals(STATIONS[0], now); pass(500); assertEquals(STATIONS[1], now); assertEquals(0f, loud.last())
        radio.sign(Sign.SOUND); pass(1_200); assertEquals(Tune.PLAYING, tune); assertEquals(1f, loud.last()); assertEquals(2, starts)
        // Hin und gleich wieder zurück: Am Ende spielt genau der zuletzt gewählte.
        radio.tap(STATIONS[0]); pass(100); radio.tap(STATIONS[1]); pass(600); radio.sign(Sign.SOUND); pass(1_200); assertEquals(STATIONS[1], now); assertEquals(Tune.PLAYING, tune)
    }

    @Test fun stationGoneIsAskedLessAndLessAndThenNeverAgain() {
        radio.tap(STATIONS[0]); val at = mutableListOf(clock)
        while (now != null || radio.step() != null) { if (now != null) { radio.sign(Sign.BROKEN) } else { val n = starts; while (starts == n) { val w = radio.step(); if (starts != n || w == null) break; clock += w }; if (starts != n) at += clock } }
        assertEquals("Ein Anfang und fünf Versuche", 1 + RadioSet.PAUSES.size, starts); assertEquals("Mit wachsenden Pausen", RadioSet.PAUSES, at.zipWithNext { a, b -> b - a }); assertEquals(Tune.ASLEEP, tune)
        pass(3 * 3_600_000L); assertEquals("Danach ruht es", 6, starts); assertNull(radio.step())
        radio.tap(STATIONS[0]); assertEquals("Ein Tipp weckt es wieder", Tune.SEARCHING, tune); assertEquals(7, starts); radio.sign(Sign.SOUND); assertEquals(Tune.PLAYING, tune)
    }

    @Test fun silenceCountsAsGone() {
        radio.tap(STATIONS[0]); pass(RadioSet.START - 1_000); assertEquals(Tune.SEARCHING, tune); assertEquals(1, starts); pass(2_600); assertEquals("Ein stiller Anfang", 2, starts)
        radio.sign(Sign.SOUND); pass(5_000); radio.sign(Sign.WAITING); pass(RadioSet.STALL - 1_000); assertEquals("Ein kurzer Aussetzer", 2, starts); radio.sign(Sign.SOUND); pass(1_000); assertEquals(Tune.PLAYING, tune)
        radio.sign(Sign.WAITING); pass(RadioSet.STALL + 1_000); assertEquals(Tune.ASLEEP, tune); pass(5_000); assertEquals(3, starts); assertEquals("Kommt es wieder, dann wieder sanft", 0f, loud.last())
        radio.sign(Sign.SOUND); pass(RadioSet.STEADY + 6_000); assertEquals(Tune.PLAYING, tune); radio.sign(Sign.BROKEN); pass(1_100); assertEquals("Nach einer guten halben Minute zählt es von vorn", 4, starts); assertEquals("Ein einzelner Aussetzer zeigt noch nichts", Tune.PLAYING, tune)
    }

    @Test fun aCallEndsItForGood() {
        on(); radio.sign(Sign.TAKEN); assertEquals(Tune.OFF, tune); assertNull(now); assertNull(radio.step()); pass(600_000); assertEquals(1, starts)
        radio.sign(Sign.SOUND); assertEquals("Ein Nachzügler weckt nichts", Tune.OFF, tune)
        radio.tap(STATIONS[0]); radio.sign(Sign.BROKEN); radio.off(); pass(600_000); assertEquals("Ausgeschaltet, während es auf den nächsten Versuch wartet", 2, starts)
    }

    @Test fun stepsBackWhenTheGameSpeaks() {
        on(); radio.beside(talk = true, music = false); pass(100); assertTrue("Nicht auf einen Schlag", loud.last() > .7f); pass(400); assertEquals(RadioSet.TALK, loud.last(), .001f)
        radio.beside(talk = false, music = false); pass(400); assertEquals("Zwischen zwei Sätzen bleibt es leise", RadioSet.TALK, loud.last(), .001f)
        radio.beside(talk = true, music = false); pass(200); radio.beside(talk = false, music = true); pass(1_000); assertTrue(loud.last() < RadioSet.MUSIC); pass(1_500); assertEquals(RadioSet.MUSIC, loud.last(), .001f)
        radio.beside(talk = false, music = false); pass(2_000); assertEquals(1f, loud.last()); assertTrue(loud.zipWithNext().all { (a, b) -> b - a <= .11f })
        radio.off(); pass(1_000); radio.beside(talk = true, music = false); assertNull("Aus weckt auch das nichts", radio.step())
        radio.tap(STATIONS[0]); radio.sign(Sign.SOUND); pass(2_000); assertEquals("Spricht es schon, beginnt es leise", RadioSet.TALK, loud.last(), .001f)
    }

    @Test fun eveningFadesSlowly() {
        on(); radio.off(RadioSet.NIGHT); assertEquals(Tune.OFF, tune); pass(RadioSet.NIGHT / 2); assertEquals(.5f, loud.last(), .05f); assertEquals(STATIONS[0], now)
        // Wer dabei hinausgeht oder tippt, wartet nicht so lange.
        radio.off(RadioSet.NIGHT); assertEquals(STATIONS[0], now); pass(RadioSet.NIGHT / 2 + 100); assertNull(now)
        on(); radio.off(RadioSet.NIGHT); pass(1_000); radio.off(); pass(500); assertNull(now)
    }

    @Test fun leavingTheAppStopsItButFoldingDoesNot() {
        on(); radio.away(true); pass(600); assertTrue(loud.last() < .7f); radio.away(false); pass(1_000); assertEquals("Aufgeklappt spielt es weiter", 1f, loud.last()); assertEquals(1, starts); assertEquals(Tune.PLAYING, tune)
        radio.away(true); pass(2_000); assertNull(now); assertEquals(Tune.OFF, tune); radio.away(false); pass(60_000); assertEquals("Von selbst kommt es nicht zurück", 1, starts)
        radio.tap(STATIONS[0]); radio.sign(Sign.BROKEN); radio.away(true); pass(600_000); assertEquals("Und versucht auch nichts, solange niemand da ist", 2, starts)
    }

    /** Zwischen zwei Schritten vergehen im ruhigen Betrieb Sekunden. Die dürfen beim ersten Blenden nicht mitzählen. */
    @Test fun theFirstStepAfterAPauseIsNoJump() {
        on(); clock += 4_000; radio.beside(talk = true, music = false); radio.step(); assertTrue("${loud.last()}", loud.last() > .85f); pass(600); assertEquals(RadioSet.TALK, loud.last(), .001f)
        radio.off(); pass(1_000); radio.beside(talk = false, music = false); pass(2_000); radio.tap(STATIONS[0]); radio.step(); clock += 400; radio.sign(Sign.SOUND); radio.step(); assertTrue("Und beginnt bei null: ${loud.last()}", loud.last() < .06f)
    }

    @Test fun foldingWhileItStillSearchesLosesNothing() {
        radio.tap(STATIONS[0]); pass(300); radio.away(true); pass(700); assertEquals(Tune.SEARCHING, tune); assertEquals(STATIONS[0], now); radio.away(false); radio.sign(Sign.SOUND); pass(1_200); assertEquals(1f, loud.last()); assertEquals(1, starts)
        radio.sign(Sign.BROKEN); radio.away(true); pass(500); radio.away(false); pass(1_000); assertEquals("Auch der nächste Versuch kommt noch", 2, starts)
        radio.away(true); pass(RadioSet.LEAVE + 100); assertNull("Wer wirklich geht, hört nichts mehr", now); assertEquals(Tune.OFF, tune); assertNull(radio.step())
    }

    @Test fun aSilentBeginningIsSaidAfterTheFirstWait() {
        radio.tap(STATIONS[0]); pass(RadioSet.START + 600); assertEquals(Tune.ASLEEP, tune); pass(1_000); assertEquals(2, starts); radio.sign(Sign.SOUND); assertEquals(Tune.PLAYING, tune)
    }

    @Test fun nobodyThereForAnHour() { on(); pass(RadioSet.ALONE - 10_000); assertEquals(Tune.PLAYING, tune); pass(20_000); assertEquals(Tune.OFF, tune); pass(RadioSet.NIGHT); assertNull(now) }

    @Test fun rulesOfTheParents() {
        val file = File(folder.root, "spielen/radio.json"); fun open() = RadioRules(file) { it() }
        val r = open(); assertEquals("Ab Werk alles an", STATIONS, r.of("a").stations); assertFalse("Und keine Datei", file.exists())
        r.change("a") { it.allow(STATIONS[0], false) }; assertEquals(STATIONS.drop(1), open().of("a").stations); assertEquals(STATIONS, open().of("b").stations); assertEquals(STATIONS[1], open().of("a").first)
        r.change("a") { it.copy(on = false) }; assertTrue(open().of("a").stations.isEmpty()); assertNull(open().of("a").first)
        r.rename(mapOf("a" to "neu")); assertFalse(open().of("neu").on); assertTrue(open().of("a").on)
        file.writeText("kaputt"); assertEquals(RadioRule(), open().of("neu"))
    }

    /** Ein Sender, der mit einem Update dazukommt, schaltet sich bei niemandem ein, der schon ausgewählt hat. */
    @Test fun aNewStationAsksTheParentsFirst() {
        val file = File(folder.root, "radio.json"); fun open() = RadioRules(file) { it() }
        file.writeText("""{"alle":{"last":"miniflux"},"keiner":{"off":["miniflux","wolkenradio"]},"einer":{"off":["wolkenradio"]},"aus":{"on":false}}""")
        val r = open(); assertEquals(STATIONS, r.of("alle").stations); assertTrue(r.of("keiner").stations.isEmpty()); assertEquals(STATIONS.take(1), r.of("einer").stations); assertTrue(r.of("aus").stations.isEmpty())
        r.change("einer") { it.allow(STATIONS[2], true) }; assertEquals("Eingeschaltet bleibt er", listOf(STATIONS[0], STATIONS[2]), open().of("einer").stations); r.change("neu") { it.allow(STATIONS[0], false) }; assertEquals(STATIONS.drop(1), open().of("neu").stations)
    }

    /** Was die Eltern auf einem Gerät auswählen, gilt auf allen. */
    @Test fun theRulesTravel() {
        val kids = setOf("a"); class Device(n: String) { val dir = File(folder.root, n).apply { mkdirs() }; val store = app.meinplayer.data.SpielbuchStore(dir) { }; val rules = RadioRules(File(dir, "radio.json"), store) { it() } }
        val tv = Device("tv"); val tab = Device("tab"); fun sync() { val b = app.meinplayer.data.merge(tv.store.book.value, tab.store.book.value); for (d in listOf(tv, tab)) { d.store.change { b }; d.rules.hear(b, kids) } }
        tv.rules.change("a") { it.allow(STATIONS[0], false) }; sync(); assertEquals(STATIONS.drop(1), tab.rules.of("a").stations)
        tab.rules.change("a") { it.allow(STATIONS[0], true).allow(STATIONS[2], false).copy(last = STATIONS[1].id) }; sync(); assertEquals(STATIONS.take(2), tv.rules.of("a").stations); assertEquals(STATIONS[1], tv.rules.of("a").first)
        tv.rules.change("a") { it.copy(on = false) }; sync(); assertFalse(tab.rules.of("a").on); val b = tab.store.book.value; sync(); assertEquals("Dann ist Ruhe", b, tab.store.book.value)
        // Ein Sender, von dem das andere Gerät noch nichts wusste, bleibt aus, bis jemand ihn einschaltet.
        tv.store.change { x -> app.meinplayer.data.Spielbuch(mapOf("a" to x.kids.getValue("a").let { it.copy(stations = it.stations - STATIONS[1].id) })) }; tv.rules.hear(tv.store.book.value, kids); assertTrue(STATIONS[1].id in tv.rules.of("a").off)
    }
    /** Nach dem Update steht im Spielbuch, was hier schon eingestellt war, und eine wirkliche Entscheidung geht vor. */
    @Test fun theUpdateKeepsTheRules() {
        val file = File(folder.root, "radio.json"); file.writeText("""{"a":{"off":["miniflux"],"last":"wolkenradio"},"b":{"on":false}}"""); val store = app.meinplayer.data.SpielbuchStore(folder.root) { }
        val r = RadioRules(file, store) { it() }; r.enrol(setOf("a", "b")); r.hear(store.book.value, setOf("a", "b")); val was = r.of("a"); assertFalse(STATIONS[0].id in was.stations.map { it.id }); assertFalse(r.of("b").on)
        store.change { b -> b.copy(b.kids + ("b" to b.kids.getValue("b").copy(radio = app.meinplayer.data.Timed(true, 5)))) }; r.hear(store.book.value, setOf("a", "b")); assertTrue(r.of("b").on)
        // Werden zwei Profile eins, gilt das Strengere.
        r.change("b") { it.allow(STATIONS[2], false) }; r.rename(mapOf("a" to "x", "b" to "x")); assertEquals(setOf(STATIONS[0].id, STATIONS[2].id), r.of("x").off.intersect(STATIONS.map { it.id }.toSet()) - STATIONS[1].id)
    }

    @Test fun theSummaryReadsNaturally() {
        fun text(vararg off: Int) = RadioRule(off = off.map { STATIONS[it].id }.toSet()).summary(true)
        assertEquals("Mini Flux, Wolkenradio und Radio Pilatus", text()); assertEquals("Mini Flux und Radio Pilatus", text(1)); assertEquals("Radio Pilatus", text(0, 1)); assertEquals("Kein Sender gewählt", text(0, 1, 2))
    }

    /** Neue Sender sollen niemandem versehentlich etwas anderes unterschieben. */
    @Test fun aNameWithADotMeansAllItsComputers() {
        val hosts = setOf("a.de", ".b.io"); for ((h, ok) in listOf("a.de" to true, "x.b.io" to true, "x.y.b.io" to true, "b.io" to false, "xb.io" to false, "x.a.de" to false, "b.io.evil.com" to false)) assertEquals(h, ok, at(h, hosts))
    }
    @Test fun everyStationKeepsToItsHost() = STATIONS.forEach { s -> assertTrue(s.url, s.hosts.any { s.url.substringAfter("://").startsWith("$it/") }); assertFalse("Keine Zugangsdaten", '@' in s.url || '?' in s.url) }
}
