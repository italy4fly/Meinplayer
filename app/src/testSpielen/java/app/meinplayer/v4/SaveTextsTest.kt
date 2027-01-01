package app.meinplayer.v4

import app.meinplayer.spielen.GameTime
import app.meinplayer.spielen.TITLES
import app.meinplayer.spielen.built
import app.meinplayer.spielen.lagging
import app.meinplayer.spielen.nowTogether
import app.meinplayer.spielen.openText
import app.meinplayer.spielen.openTitle
import app.meinplayer.spielen.radioRules
import app.meinplayer.spielen.rules
import app.meinplayer.spielen.sureText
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
        assertEquals("Er gilt dann auf allen Geräten. Der andere liegt unter „Aufgehobene Spielstände“.", sureText(2)); assertTrue("Die anderen liegen" in sureText(3))
        assertEquals("", lagging(emptyList())); assertTrue(lagging(listOf("Fernseher", "Tablet")).startsWith("Auf „Fernseher“ und „Tablet“ wird"))
        assertEquals("Neu gilt die Spielzeit für alle Geräte zusammen: 30 Minuten am Tag für Mia. Stimmt das so?", nowTogether("Mia", 30))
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
