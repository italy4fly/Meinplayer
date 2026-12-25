package app.meinplayer.core

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

class PrimeTimeTest {
    private val zone = ZoneId.of("Europe/Zurich")
    private fun at(s: String) = LocalDateTime.parse(s).atZone(zone).toEpochSecond()
    private fun p(title: String, from: String, to: String) = Program(title, "", at(from), at(to), null, false)

    @Test fun whichEvening() {
        assertEquals(at("2026-03-28T20:15"), PrimeTime.evening(at("2026-03-28T00:05"), zone))
        assertEquals(at("2026-03-28T20:15"), PrimeTime.evening(at("2026-03-28T21:59"), zone))
        // In dieser Nacht wird die Uhr umgestellt.
        assertEquals(at("2026-03-29T20:15"), PrimeTime.evening(at("2026-03-28T22:00"), zone))
    }

    @Test fun whatIsOn() {
        val evening = at("2026-01-31T20:15")
        val news = p("Tagesschau", "2026-01-31T20:00", "2026-01-31T20:16")
        val film = p("Film", "2026-01-31T20:16", "2026-01-31T21:45")
        val late = p("Spät", "2026-01-31T21:45", "2026-01-31T23:00")
        assertEquals(listOf(film, late), PrimeTime.pick(listOf(news, film, late), evening))
        assertEquals(listOf(film), PrimeTime.pick(listOf(news, film), evening))
        assertEquals(emptyList<Program>(), PrimeTime.pick(listOf(news), evening))
        // Ein langer Abend, der schon vorher begonnen hat
        val show = p("Show", "2026-01-31T19:00", "2026-01-31T23:30")
        assertEquals(listOf(show), PrimeTime.pick(listOf(show), evening))
    }
}
