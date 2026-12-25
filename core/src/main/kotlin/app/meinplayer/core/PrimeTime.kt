package app.meinplayer.core

import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId

/** Das Abendprogramm um 20:15. */
object PrimeTime {
    /** Der Abend, um den es gerade geht: heute, ab 22 Uhr schon der morgige. */
    fun evening(nowSecs: Long, zone: ZoneId = ZoneId.systemDefault()): Long {
        val now = Instant.ofEpochSecond(nowSecs).atZone(zone)
        val day = if (now.hour >= 22) now.toLocalDate().plusDays(1) else now.toLocalDate()
        return day.atTime(LocalTime.of(20, 15)).atZone(zone).toEpochSecond()
    }

    /**
     * Die Sendung am Abend und die danach; leer, wenn die Liste nicht so weit reicht.
     * Anbieter runden: Eine Tagesschau bis 20:16 ist nicht das Abendprogramm, darum zählt, was um 20:20 läuft.
     */
    fun pick(programs: List<Program>, evening: Long): List<Program> {
        val at = programs.indexOfFirst { evening + 300 in it.start until it.end }
        return if (at < 0) emptyList() else programs.subList(at, minOf(at + 2, programs.size))
    }
}
