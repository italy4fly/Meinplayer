package app.meinplayer.car

import app.meinplayer.core.Program
import app.meinplayer.data.Keys
import app.meinplayer.draht.Area
import app.meinplayer.draht.Draht
import app.meinplayer.draht.Phase
import app.meinplayer.draht.Why
import app.meinplayer.draht.Wish
import app.meinplayer.playback.KidsGate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Die Kinderregeln gelten auch im Auto, und was erst ab 18 ist, gibt es dort für niemanden. */
internal class CarKidsTest : CarRobot() {
    private fun everything() = (listOf(Draht.encode(ask { home() }), Draht.encode(ask { channels() }), Draht.encode(ask { channels(Stock.ALL) })) + Area.entries.map { a -> Draht.encode(ask { rows(a) }) }).joinToString("\n")

    @Test fun onlyWhatIsAllowed() {
        hour(15); arrive(); val dark = library.series.first(); switch(kid())
        for (k in listOf("movie:2", "series:${dark.id}", "live:zdf")) refused(k).let { assertEquals(k, Why.NOT_ALLOWED, it.why); assertEquals("Das ist hier nicht freigegeben. Frag Mama oder Papa.", it.text) }
        // Unbekanntes klingt genauso.
        assertEquals(refused("movie:2"), refused("movie:424242"))
        everything().let { t -> assertTrue(t, "KiKA" in t && "Das Sams" in t); for (n in listOf("ZDF", "Dark", "Das Boot")) assertFalse(n, "\"$n\"" in t) }
        assertNull(ask { episodes(dark.id) }.episodes.firstOrNull()); assertNotNull(ask { movie(2) }.text)
        play("movie:52"); play("live:kika")
        assertTrue(ask { home() }.children.isEmpty())
    }

    /** „Die Biene Maja“ steht bei den Kinderfilmen; erst die Details verraten einen Psychothriller. */
    @Test fun theGenreIsLookedUpFirst() {
        hour(15); arrive(); switch(kid()); assertEquals(Why.NOT_ALLOWED, refused("movie:51").why); assertEquals(Words.NOT_ALLOWED, ask { movie(51) }.text)
        server.detailsDown = true; assertEquals(Why.SERVER, refused("movie:50").why); server.detailsDown = false; play("movie:50"); assertTrue(streamed.isEmpty())
    }

    @Test fun parentsTakeItBackMeanwhile() {
        hour(15); arrive(); val id = kid(); switch(id); answer = { long(it) }; val p = play("movie:52"); watch(p); says(p, 60_000, 5_000_000)
        main { graph.user.editProfile(id) { it.copy(access = it.access.withItem(Keys.movie(52), "Das Sams", false)) } }
        assertEquals(Why.NOT_ALLOWED, over(p).why); alone(); assertEquals(Why.NOT_ALLOWED, says(p).no!!.why)
    }

    @Test fun channelsEndAtEight() {
        hour(15); arrive(); switch(kid()); val p = play("live:kika"); watch(p); says(p); assertEquals(listOf("live:kika"), ask { channels(Stock.ALL) }.channels.map { it.key })
        hour(21); over(p).let { assertEquals(Why.BEDTIME, it.why); assertEquals(KidsGate.BEDTIME, it.text) }; alone()
        assertEquals(Why.BEDTIME, refused("live:kika").why); ask { channels() }.let { assertEquals(KidsGate.BEDTIME, it.text); assertTrue(it.channels.isEmpty()) }
        // Filme gehen weiter.
        play("movie:52")
    }

    @Test fun titlesOfProgrammes() {
        hour(15); arrive(); val secs = System.currentTimeMillis() / 1000; val stock = Stock(graph) { true }
        fun p(title: String, start: Long, end: Long) = Program(title, "", secs + start, secs + end, null, false)
        val evening = listOf(p("Sandmann", -600, 600), p("Tagesschau", 600, 1_200))
        stock.air(evening).let { assertEquals("Sandmann", it.now!!.title); assertEquals("Tagesschau", it.next!!.title); assertFalse(it.barred) }
        // Was erst ab 18 ist, steht auch bei Erwachsenen nicht da; laufen darf ihr Sender.
        stock.air(listOf(p("XXX Night", -600, 600), p("Krimiabend", 600, 900))).let { assertNull(it.now); assertEquals("Krimiabend", it.next!!.title); assertFalse(it.barred) }
        switch(kid())
        stock.air(listOf(p("Krimiabend", -600, 600), p("Horrornacht", 600, 900))).let { assertNull(it.now); assertNull(it.next); assertTrue(it.barred) }
        hour(19); assertEquals("Sandmann", stock.air(evening).now!!.title); assertNull("Beginnt nach 20 Uhr", stock.air(listOf(p("Sandmann", -600, 600), p("Tatort", 2 * 3600, 3 * 3600))).next)
    }

    /** Auf dem erlaubten Sender läuft jetzt etwas Unpassendes. */
    @Test fun anUnsuitableProgrammeEndsIt() {
        hour(15); arrive(); val id = kid { a -> a.withItem("live:zdf", "ZDF", true) }; switch(id); val p = play("live:zdf"); watch(p); until("Programm") { says(p).now != null }
        val field = CarHost::class.java.getDeclaredField("ride").apply { isAccessible = true }; val secs = System.currentTimeMillis() / 1000
        main { (field.get(host) as Ride).programs = listOf(Program("Horrornacht", "", secs - 5, secs + 600, null, false)) }
        // Frisch gefragt würde sonst gleich wieder der alte Titel dastehen.
        assertEquals(Why.NOT_ALLOWED, over(p).why); alone()
    }

    @Test fun downloadsWithoutNet() {
        hour(15); arrive(); add("Das Boot", "Das Sams"); done("Das Boot"); done("Das Sams"); switch(kid()); until("Liste") { d.list.value.size == 1 }; online.value = false
        val home = ask { home() }; assertTrue(home.phone); assertFalse(home.series || home.movies || home.live || home.online); assertEquals("Kein Internet. Das hier liegt auf dem Handy.", home.text)
        assertEquals(listOf("Das Sams"), ask { rows(Area.PHONE) }.rows.single().items.map { it.title })
        assertTrue(play("movie:52").phone); assertEquals(Why.NOT_ALLOWED, refused("movie:2").why)
    }

    // ---- Profile ----

    @Test fun onlyIntoAChildProfile() {
        hour(15); arrive(); val adult = graph.user.active.id; val other = main { graph.user.addProfile("Beat", 2, child = false) }; val id = kid()
        assertEquals(listOf("Mia"), ask { home() }.children.map { it.name })
        for (to in listOf(other, "gibtsnicht")) assertEquals(adult, ask { child(to) }.who.id)
        val p = play("movie:2"); val home = ask { child(id) }; assertEquals(id, home.who.id); assertTrue(home.who.child); assertEquals(Phase.READY, home.phase); assertEquals(Why.STOPPED, at(p).why)
        assertEquals(id, ask { child(adult) }.who.id); assertEquals(id, graph.user.active.id)
    }

    @Test fun theOldLibraryIsNotShown() {
        hour(15); arrive(); val id = kid(); main { graph.switchProfile(id) }
        // Sofort nach dem Wechsel, ohne dass die Listen schon neu gerechnet sind.
        val h = host.home(); assertTrue(h.phase == Phase.LOADING || h.resume.isEmpty() && !h.series)
        until("Inhalte") { ask { home() }.phase == Phase.READY }; until("gemeldet") { changes.get() > 0 }
    }

    // ---- Ab 18 ----

    @Test fun adultsDoNotSeeItEither() {
        arrive(); main { graph.user.settings { it.copy(hideAdult = false) } }; until("alles da") { library.channels.any { it.adult } }
        val c = library.channels.first { it.adult }; assertFalse(everything().contains(c.name)); assertTrue(ask { channels(Stock.ALL) }.groups.none { "XXX" in it.title })
        val no = refused("live:${c.key}"); assertEquals(Why.NOT_ALLOWED, no.why); assertEquals(refused("live:gibtsnicht"), no); assertNull(ask { picture("live:${c.key}", 200) })
        assertTrue(streamed.isEmpty()); assertNull(ask { start(Wish("live:zdf")) }.no)
    }
}
