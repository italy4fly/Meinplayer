package app.meinplayer.v4

import app.meinplayer.data.Peer
import app.meinplayer.spielen.Allotment
import app.meinplayer.spielen.GameTime
import app.meinplayer.spielen.RadioRule
import app.meinplayer.spielen.STATIONS
import app.meinplayer.spielen.TITLES
import app.meinplayer.spielen.built
import app.meinplayer.spielen.done
import app.meinplayer.spielen.dropText
import app.meinplayer.spielen.lagging
import app.meinplayer.spielen.nowTogether
import app.meinplayer.spielen.older
import app.meinplayer.spielen.openText
import app.meinplayer.spielen.openTitle
import app.meinplayer.spielen.radioRules
import app.meinplayer.spielen.rules
import app.meinplayer.spielen.summary
import app.meinplayer.spielen.sureText
import app.meinplayer.spielen.tenText
import app.meinplayer.spielen.whichText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.time.ZoneId
import java.time.ZonedDateTime

class SaveTextsTest {
    @get:Rule val folder = TemporaryFolder()
    private val zone = ZoneId.of("Europe/Zurich")
    private fun at(y: Int, m: Int, d: Int, h: Int, min: Int) = ZonedDateTime.of(y, m, d, h, min, 0, 0, zone).toInstant().toEpochMilli()

    @Test fun theTextsFit() {
        assertTrue("nur auf diesem Gerät" in rules(false) && "allen verbundenen Geräten" in rules(true)); assertTrue(radioRules(false).endsWith("nur auf diesem Gerät.") && radioRules(true).endsWith("allen verbundenen Geräten."))
        val now = at(2027, 1, 4, 9, 0)
        assertEquals("Zuletzt gespielt: heute, 00:05 Uhr", built(at(2027, 1, 4, 0, 5), now, zone)); assertEquals("Zuletzt gespielt: gestern, 17:20 Uhr", built(at(2027, 1, 3, 17, 20), now, zone))
        assertEquals("Zuletzt gespielt: 2. Januar, 17:20 Uhr", built(at(2027, 1, 2, 17, 20), now, zone)); assertEquals("Zuletzt gespielt: 30. Dezember 2026, 08:00 Uhr", built(at(2026, 12, 30, 8, 0), now, zone))
        assertEquals("Zwei Spielstände von Mia", openTitle("Mia", 2)); assertEquals("5 Spielstände von Mia", openTitle("Mia", 5))
        assertEquals("Er gilt dann auf allen Geräten. Der andere liegt unter „Aufgehobene Spielstände“.", sureText(2, true)); assertTrue("Die anderen liegen" in sureText(3, true))
        assertEquals("", lagging(emptyList())); assertTrue(lagging(listOf("Fernseher", "Tablet")).startsWith("Auf „Fernseher“ und „Tablet“ wird"))
        assertEquals("Neu gilt die Spielzeit für alle Geräte zusammen: 30 Minuten am Tag für Mia. Stimmt das so?", nowTogether("Mia", 30))
    }

    /** Abgeglichen wird nur, solange beide offen sind. Im selben WLAN zu sein, genügt nicht. */
    @Test fun nobodyPromisesMoreThanTheSyncCanDo() {
        assertTrue("wenn MeinPlayer auf zwei Geräten im selben WLAN gleichzeitig offen ist. Bis dahin zählt jedes für sich." in rules(true)); assertFalse("WLAN" in rules(false))
        // Nur mit einer Fernbedienung, die das auch kann, und nie ohne Kopplung.
        val dark = "Die Fernbedienung gibt auch weiter, wenn ihr Bildschirm dunkel ist."; assertTrue(dark in rules(true, stays = true)); assertFalse(dark in rules(true)); assertFalse(dark in rules(false, stays = true))
    }
    /** Ein Gerät für sich allein hört nichts von anderen Geräten, auch nicht nach „Abgleich beenden“. */
    @Test fun aSingleDeviceHearsNothingOfOthers() {
        assertEquals("Erledigt.", done(false)); assertEquals("Erledigt. Auf den anderen Geräten gilt es, sobald sie sich abgleichen.", done(true))
        assertEquals("Diesen Stand endgültig löschen? Das lässt sich nicht rückgängig machen.", dropText(false)); assertEquals("Diesen Stand endgültig löschen? Das gilt für alle Geräte und lässt sich nicht rückgängig machen.", dropText(true))
        assertEquals("Der andere liegt dann unter „Aufgehobene Spielstände“.", sureText(2, false)); assertEquals("Die anderen liegen dann unter „Aufgehobene Spielstände“.", sureText(3, false))
    }
    /** „Spielen“ ist nur hier aus: Auf den verbundenen Geräten spielt das Radio weiter. Ist es dort auch aus, steht das da. */
    @Test fun theRadioSaysWhereItIsOff() {
        val one = RadioRule(off = STATIONS.drop(1).mapTo(HashSet()) { it.id }); val silent = RadioRule(on = false)
        assertEquals("Auf diesem Gerät ausgeschaltet", one.summary(false, elsewhere = true)); assertEquals("Aus", silent.summary(false, elsewhere = true))
        for (r in listOf(one, silent)) assertEquals("Aus, weil „Spielen“ aus ist", r.summary(false)); assertEquals(STATIONS[0].name, one.summary(true))
    }
    /** Sind noch 45 Minuten übrig, nimmt „Heute noch 10 Minuten“ Zeit weg. Das steht dabei, ohne eine Zahl zu nennen. */
    @Test fun tenMinutesSayWhenTheyTakeTimeAway() {
        fun left(minutes: Int, limit: Int = 60) = Allotment(limit = limit, used = (limit - minutes) * Allotment.MINUTE).tenText
        for (n in listOf(0, 1, 10)) assertEquals("Ab jetzt gerechnet, auch wenn die Zeit schon um ist", left(n)); for (t in listOf(left(11), left(45), left(1400, Allotment.ALL))) assertEquals("Ab jetzt gerechnet, danach ist für heute Schluss", t)
    }
    /** Ferien gehen vorbei, ein ausgemustertes Handy kommt nie wieder: Nach dreissig Tagen wartet niemand mehr darauf. */
    @Test fun aRetiredDeviceHoldsNobodyUp() {
        val day = 86_400_000L; val now = at(2027, 3, 1, 9, 0); fun met(days: Int, version: String = "4.7") = older(listOf(Peer("1", "Handy", "", 0, now - days * day, version)), now)
        for (d in listOf(0, 14, 29)) assertEquals("$d", listOf("Handy"), met(d)); for (d in listOf(30, 60, 89)) assertEquals("$d", emptyList<String>(), met(d)); assertEquals(emptyList<String>(), met(0, "4.8"))
    }

    /** Solange ein Gerät noch 4.7 hat, gilt dort auch die Auswahl beim Radio nicht. */
    @Test fun theRadioNamesTheOldDevices() {
        for (d in listOf(listOf("Fernseher"), listOf("Fernseher", "Tablet"))) { assertTrue("Kinderradio" in lagging(d)); val t = radioRules(true, d); assertTrue(t, d.all { "„$it“" in t } && "4.8" in t); assertEquals("Ohne Verbindung geht das niemanden an", radioRules(false), radioRules(false, d)) }
        assertEquals(radioRules(true), radioRules(true, emptyList()))
    }
    /** In der Sternenreise liest und rechnet man, im Heldenkino gibt es Filme. */
    @Test fun nobodyBuildsInEveryGame() { for (g in TITLES.keys) for (n in 2..3) for (t in listOf(openText(g, n), whichText("Mia", g, n), built(5, 9))) assertFalse(t, "gebaut" in t) }

    /** „Spielen auf diesem Gerät“ hat mit der Spielzeit nichts zu tun und geht mit dem Profil mit. */
    @Test fun offOnThisDeviceOnly() {
        fun open() = GameTime(File(folder.root, "zeit.json"), { GameTime.SANE + 1 }, { 1_000 }, 1, zone, aside = { it() })
        val t = open(); assertTrue(t.here("a")); t.limit("a", 45); t.here("a", false); assertFalse(open().here("a")); assertEquals(45, open().of("a").limit)
        t.rename(mapOf("a" to "b")); assertTrue(t.here("a")); assertFalse(open().here("b")); t.forget("b"); assertTrue(open().here("b"))
    }
}
