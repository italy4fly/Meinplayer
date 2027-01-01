package app.meinplayer.auto

import android.app.ActivityOptions
import android.view.MotionEvent
import androidx.test.core.app.ApplicationProvider
import app.meinplayer.draht.Area
import app.meinplayer.draht.FakeHost
import app.meinplayer.draht.Hitch
import app.meinplayer.draht.Host
import app.meinplayer.draht.Item
import app.meinplayer.draht.No
import app.meinplayer.draht.Phase
import app.meinplayer.draht.Start
import app.meinplayer.draht.State
import app.meinplayer.draht.Why
import app.meinplayer.draht.Wish
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowChoreographer
import org.robolectric.shadows.ShadowDisplayManager
import java.util.concurrent.CountDownLatch

/** Die echte Auto-Seite mit erfundener Haupt-App, erfundenem Film, erfundenem Tempo und eigener Uhr. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w1548dp-h583dp-mdpi")
class SessionTest {
    private val app = ApplicationProvider.getApplicationContext<CarApp>()
    private val film = FakeFilm()
    private val gps = FakeSpeed()
    private val host = FakeHost()
    private var link = FakeLink(host)
    private var now = 1_000_000L
    private val log get() = app.store.events.map { it.text }
    private val starts get() = host.calls.count { it.startsWith("start ") }

    /** Bilder nur im Takt der erfundenen Uhr: Sonst dreht der Ladekreis Robolectrics Zeit minutenlang in kleinsten Schritten weiter. */
    @Before fun frames() { ShadowChoreographer.setPaused(true); ShadowChoreographer.setFrameDelay(java.time.Duration.ofMillis(16)) }
    @Before fun fakes() { app.film = { _, _ -> film }; app.speed = { gps }; app.clock = { now }; app.io = Dispatchers.Unconfined; app.wire = { link } }
    /** Wie Android Auto: Die Seite wird auf einer zweiten Anzeige geöffnet. */
    private val display by lazy { ShadowDisplayManager.addDisplay("w1548dp-h583dp-mdpi") }
    private fun car(on: Int = display) = Robolectric.buildActivity(CarActivity::class.java, null, ActivityOptions.makeBasic().setLaunchDisplayId(on).toBundle()).setup().also { idle() }
    private fun drive(kmh: Float, seconds: Int) = repeat(seconds) { now += 1_000; gps.heard!!(kmh) }
    private val movie = Item("movie:55", "Der lange Weg nach Hause"); private val series = Item("series:7", "Dunkle Wasser")
    private fun Session.live(i: Int = 0) { openLive(); start(lists.channels.value!!.channels[i]) }

    @Test fun nothingStartsWithoutATap() { val s = car().get().session; idle(60_000); assertEquals(Page.START, s.page); assertEquals(0, film.starts); assertEquals(0, starts); assertEquals("Dunkle Wasser", s.lists.home.value!!.resume.first().title) }

    @Test fun pausingStopsAtOnceAndNeverResumes() {
        val c = car(); val s = c.get().session
        s.start(movie); film.positionMs = 42_300; assertTrue(film.playing)
        c.pause(); assertFalse("Schon onPause hält an", film.playing); assertFalse(film.open)
        assertEquals("und gibt die Verbindung ab", 42_300L, host.stopped.single().at); assertNull(host.ticket); assertEquals("Die Bindung bleibt bis onStop", 0, link.disconnected)
        c.stop(); assertNull("GPS ruht ohne sichtbare Seite", gps.heard); assertEquals(1, link.disconnected)
        c.restart().start().resume(); idle(60_000)
        assertEquals(1, film.starts); assertEquals(1, starts); assertEquals(Page.START, s.page)
        s.start(movie); assertTrue(film.playing)
        assertTrue(log.any { "Angehalten bei 0:42: Seite nicht mehr im Vordergrund" in it })
    }

    /** Ein Tipp kann noch ankommen, wenn die Seite schon am Verschwinden ist. */
    @Test fun `ein später Tipp startet nichts mehr`() {
        val c = car(); val s = c.get().session; c.pause(); s.start(movie); s.start(series); s.live(); s.toggle(); idle(5_000); assertEquals(0, starts); assertFalse(film.open); assertFalse(s.running)
        c.resume(); s.start(movie); assertTrue(film.playing)
    }

    /** Hier hält die Handy-Seite den Draht, darum löst ihn niemand; und onPause hat etwas übersehen. */
    @Test fun `onStop beendet, was trotzdem noch läuft`() {
        val phone = object : LinkUser { override fun tied() = Unit; override fun changed() = Unit }; link.hold(phone)
        val c = car(); val s = c.get().session; c.pause(); s.front = true; s.start(movie); assertTrue(film.open); c.stop(); idle(5_000)
        assertFalse(film.open); assertFalse(film.playing); assertNull(host.ticket); assertEquals(Page.START, s.page); assertEquals(0, link.disconnected); assertNull(gps.heard)
    }

    /** Die Stelle merkt sich die Haupt-App; hier zählt, dass sie auch beim Schliessen noch ankommt. */
    @Test fun positionSurvivesAFreshStart() {
        val c = car(); c.get().session.start(movie); idle(6_000); film.positionMs = 61_000; c.pause().stop().destroy()
        assertEquals(FakeHost.Stop("%032x".format(1), 61_000, 90_000, false), host.stopped.single()); assertEquals(log, Store(app).events.map { it.text })
        val s = car().get().session; s.openMovie(); s.start(s.lists.movie.value!!, fromBeginning = true); assertEquals(0, film.positionMs)
    }
    private fun Session.openMovie() { open(movie); idle() }

    @Test fun rollingClosesTheFilmUntilStillAndTapped() {
        val s = car().get().session
        s.start(movie); film.positionMs = 30_000; drive(0f, 3); assertTrue(film.playing)
        drive(12f, 1); assertEquals(Page.LOCKED, s.page); assertFalse(film.open); assertEquals(30_000, host.stopped.single().at); assertNull(host.ticket)
        s.start(movie); s.toggle(); s.next(); s.zap(1); s.repeat(); s.open(Area.SERIES); s.openLive(); s.back(); s.home(); s.unlock(); assertEquals(Page.LOCKED, s.page); assertEquals(1, film.starts)
        drive(0f, 6); idle(); assertEquals("Stehen allein genügt nicht", Page.LOCKED, s.page)
        s.unlock(); assertEquals(Page.START, s.page); assertEquals("Auch danach läuft nichts von selbst", 1, film.starts); assertEquals(1, starts)
    }

    @Test fun closingAndOpeningDoesNotLiftTheLock() {
        val c = car(); drive(20f, 1); c.pause().stop().destroy()
        val s = car().get().session; assertEquals(Page.LOCKED, s.page)
        now += 20 * 60_000; assertEquals(Page.START, car().get().session.page)
    }


    @Test fun withoutPermissionItSaysSoAndNoticesALaterYes() {
        gps.allowed = false; val a = car().get(); assertTrue("GPS nicht erlaubt" in a.info.lock)
        a.session.start(movie); assertTrue("Ohne GPS gilt die Sperre von Android Auto", film.playing)
        gps.allowed = true; idle(); assertTrue("kein GPS-Signal" in a.info.lock)
        drive(0f, 1); idle(); assertEquals("Android Auto und GPS", a.info.lock)
    }


    @Test fun removedDisplayStopsTheFilm() {
        val a = car().get(); a.session.start(movie); assertTrue(film.playing)
        ShadowDisplayManager.removeDisplay(display); idle()
        assertFalse(film.playing); assertEquals(Page.START, a.session.page); assertTrue(log.any { "Die Anzeige ist weg" in it })
    }


    /** Nach dem Trennen kann Android die Seite aufs Handy schieben, und dort sperrt Android Auto beim Fahren nichts. */
    @Test fun neverPlaysOnThePhoneItself() {
        val s = car(android.view.Display.DEFAULT_DISPLAY).get().session
        assertFalse(s.inCar); assertNull("Kein GPS am Handy", gps.heard); s.start(movie); s.live(); s.home(); assertEquals(Page.START, s.page); assertEquals(0, film.starts)
        s.placed(true); s.start(movie); assertTrue(film.playing)
    }


    @Test fun movingToThePhoneStopsTheFilm() {
        val a = car().get(); assertTrue(a.session.inCar); a.session.start(movie)
        // Als hätte Android die Seite verschoben: Die gemerkte Anzeige stimmt nicht mehr, der Takt bemerkt es.
        CarActivity::class.java.getDeclaredField("shownOn").apply { isAccessible = true }.setInt(a, 99); idle()
        assertFalse(film.playing); assertEquals(Page.START, a.session.page); assertTrue(log.any { "andere Anzeige" in it })
    }


    @Test fun foldingTurningAndDarkModeKeepTheSamePage() {
        val c = car(); val a = c.get(); a.session.start(movie)
        for (q in listOf("+land", "+night", "+w1200dp-h500dp", "+hdpi")) { org.robolectric.RuntimeEnvironment.setQualifiers(q); c.configurationChange(app.resources.configuration); idle() }
        assertTrue("Nicht neu aufgebaut", a === c.get()); assertTrue(film.playing); assertEquals(1, film.starts)
        assertTrue(log.any { "Anzeige geändert" in it })
    }


    @Test fun phonePagePlaysAndMeasuresNothing() {
        val c = Robolectric.buildActivity(PhoneActivity::class.java).setup(); idle()
        c.configurationChange(app.resources.configuration).pause().stop().destroy(); idle()
        assertEquals(0, film.starts); assertNull(gps.heard); assertTrue(log.isEmpty())
    }


    @Test fun touchIsNoticedOnce() {
        val a = car().get(); assertFalse("Berührung angekommen" in log)
        repeat(3) { a.dispatchTouchEvent(MotionEvent.obtain(0, 0, MotionEvent.ACTION_DOWN, 5f, 5f, 0)) }
        assertEquals(1, log.count { it == "Berührung angekommen" })
    }


    @Test fun reportHasNoPlaceNoSpeedNoSerial() {
        val s = car().get().session; s.start(movie); film.ear!!.hitch(Hitch.LOST); s.quit(); s.start(series); film.finish(); s.next(); s.quit(); s.live(2); s.zap(1); idle(); host.end(No(Why.PHONE, "Am Handy läuft jetzt etwas anderes.")); drive(47f, 1)
        val text = app.store.report().replace(Regex("(?m)^\\d\\d\\.\\d\\d\\. [\\d:]{8}"), "") /* in der Uhrzeit darf 47 stehen */; assertTrue("GPS-Sperre" in text)
        for (bad in listOf("47", "km/h", android.os.Build.MODEL, android.os.Build.FINGERPRINT, "Wasser", "Weg nach", "Folge 2", "Folge 3", "Eins Plus", "Doku", "Reportage", "movie:", "live:", "Nia", "%032x".format(1))) assertFalse("$bad im Bericht", bad in text)
    }

    // ---- Folgen und Filme ----

    @Test fun `Folge zu Ende startet nichts, weiter erst nach einem Tipp`() {
        val s = car().get().session; s.start(series); assertEquals("Dunkle Wasser", s.title); film.finish()
        assertEquals(Page.DONE, s.page); assertFalse(film.open); assertTrue(host.stopped.single().finished); idle(120_000); assertEquals(1, starts); assertEquals(1, film.starts)
        s.next(); assertEquals("episode:7103", film.opened.last().key); assertEquals(Page.FILM, s.page); s.quit(); assertEquals(Page.START, s.page)
    }

    @Test fun `die letzte Folge und Filme haben kein Nächstes`() { host.perSeason = 2; val s = car().get().session; s.start(series); film.finish(); assertNull(s.done!!.after); s.next(); assertEquals(1, starts); s.back(); assertEquals(Page.START, s.page) }

    @Test fun `mehrere Tipps ergeben einen Sprung`() {
        val s = car().get().session; s.start(movie); idle(); film.positionMs = 30_000; idle(); repeat(3) { s.skip(10_000); idle(200) }; assertEquals(0, film.seeks); assertEquals(60_000, s.at)
        idle(500); assertEquals(1, film.seeks); assertEquals(60_000, film.positionMs); s.seek(999_999); idle(500); assertEquals("Der Schluss zählt erst, wenn er wirklich kommt", 80_000, film.positionMs)
        film.positionMs = 85_000; idle(5_000); s.skip(10_000); idle(500); assertEquals("Nie zurück, wenn man vorwärts will", 85_000, film.positionMs); s.skip(-10_000); idle(500); assertEquals(75_000, film.positionMs)
        s.seek(5_000); s.quit(); assertEquals("Auch ein Sprung, der noch wartet, zählt", 5_000, host.stopped.last().at)
    }

    @Test fun `nach einer Minute Pause ist die Verbindung weg und die Stelle bleibt`() {
        val s = car().get().session; s.start(series); film.positionMs = 25_000; s.toggle(); assertFalse(film.playing); idle(50_000); assertTrue(film.open); assertFalse(s.parked); assertEquals(State.PAUSED, host.reports.last().third)
        idle(12_000); assertTrue(s.parked); assertFalse(film.open); assertNull(host.ticket); assertEquals(25_000, host.stopped.single().at); idle(300_000); assertEquals(1, starts)
        s.toggle(); assertTrue(film.playing); assertEquals("episode:7102", film.opened.last().key); assertEquals(25_000, film.opened.last().at)
    }

    @Test fun `Meldungen kommen alle fünf Sekunden, auch beim Laden`() {
        val s = car().get().session; s.start(movie); film.loading = true; idle(15_500); assertEquals(listOf(State.LOADING, State.LOADING, State.LOADING), host.reports.map { it.third }); film.loading = false; film.positionMs = 33_000; idle(5_000)
        assertEquals(Triple(33_000L, 90_000L, State.PLAYING), host.reports.last())
    }

    // ---- Sender ----

    @Test fun `Pause bei Sendern gibt die Verbindung sofort ab`() {
        val s = car().get().session; s.live(); assertTrue(film.opened.last().live); s.toggle(); assertTrue(s.parked); assertFalse(film.open); assertNull(host.ticket); idle(120_000); assertEquals(1, starts)
        s.toggle(); assertEquals(2, starts); assertTrue(film.open)
        film.pause(); film.ear!!.paused(); assertTrue("Auch wenn ein Anruf anhielt", s.parked); assertNull(host.ticket)
        s.quit(); assertEquals("Zurück in die Liste", Page.LIVE, s.page)
    }

    @Test fun `schnelles Umschalten ergibt einen Start`() {
        val s = car().get().session; s.live(); assertEquals(1, starts)
        s.zap(1); assertFalse("Der alte endet sofort", film.open); assertNull(host.ticket); assertEquals("Kanal Nord 1", s.title); idle(150); repeat(4) { s.zap(1); idle(150) }; assertEquals(1, starts); idle(400)
        assertEquals(2, starts); assertEquals("start live:s5", host.calls.last { it.startsWith("start") }); assertEquals("Kanal Nord 5", s.title); assertTrue(film.playing)
        s.zap(1); idle(200); assertEquals("Ein einzelner Tipp geht rasch", 3, starts); s.zap(1); idle(500); assertEquals("Nach dem letzten kommt der erste", "live:s0", film.opened.last().key)
        s.zap(1); s.quit(); idle(2_000); assertEquals("Beenden bricht auch das Warten ab", 4, starts); assertFalse(film.open)
    }

    @Test fun `Umschalten holt die nächsten Sender dazu`() {
        val s = car().get().session; s.openLive(); s.lists.channels("all"); assertEquals(60, s.lists.channels.value!!.channels.size); s.start(s.lists.channels.value!!.channels[59])
        host.calls.clear(); s.quit(); s.start(s.lists.channels.value!!.channels[55]); s.zap(1); idle(500); assertEquals(90, s.lists.channels.value!!.channels.size); s.quit(); assertEquals("Danach steht noch alles da", 90, s.lists.channels.value!!.channels.size)
    }

    @Test fun `ein Sender, der aufhört, geht auf dem nächsten Weg weiter`() {
        val s = car().get().session; s.live(); film.ear!!.ended(); assertTrue("again ENDED" in host.calls); assertEquals(100, film.opened.last().part); assertTrue(film.playing); assertEquals(Page.FILM, s.page); assertEquals(1, starts)
    }

    // ---- Wenn es hängt ----

    @Test fun `solange Hoffnung ist, wird weiter versucht`() {
        val s = car().get().session; s.start(movie); film.positionMs = 40_000; repeat(3) { host.refuseAgain += No(Why.NO_NET, "Keine Verbindung. Es geht gleich weiter …", soon = true) }
        film.ear!!.hitch(Hitch.LOST); assertTrue(s.mending); assertTrue(s.waiting); assertEquals("Keine Verbindung. Es geht gleich weiter …", s.notice); assertFalse(film.open)
        idle(5_000); assertFalse(s.mending); assertEquals(4, host.calls.count { it == "again LOST" }); assertEquals(40_000, film.positionMs); assertTrue(film.playing)
    }

    @Test fun `reisst es in der Pause ab, läuft nichts von selbst weiter`() {
        val s = car().get().session; s.start(movie); film.positionMs = 40_000; s.toggle(); film.ear!!.hitch(Hitch.LOST); idle(60_000); assertTrue(s.parked); assertFalse(film.open); assertEquals(1, film.starts); assertEquals(0, host.calls.count { it.startsWith("again") })
        s.toggle(); assertEquals(40_000, film.opened.last().at); s.toggle(); idle(1_000); assertFalse(film.playing)
    }

    @Test fun `gibt die Haupt-App auf, steht es da`() {
        val s = car().get().session; s.start(movie); film.positionMs = 40_000; host.refuseAgain += No(Why.NO_NET, "Kein Internet. Die Stelle ist gemerkt.", phone = true); film.ear!!.hitch(Hitch.LOST)
        assertEquals(Page.TROUBLE, s.page); assertFalse(film.open); idle(60_000); assertEquals(1, starts); s.repeat(); assertEquals(40_000, film.opened.last().at); assertEquals(Page.FILM, s.page)
    }

    @Test fun `lädt es zwanzig Sekunden, ist die Haupt-App dran`() { val s = car().get().session; s.start(movie); film.loading = true; idle(19_000); assertFalse("again STUCK" in host.calls); idle(2_000); assertTrue("again STUCK" in host.calls); assertTrue(film.playing); assertEquals(Page.FILM, s.page) }

    @Test fun `belegt heisst fragen, trotzdem nur nach einem Tipp`() {
        val wishes = mutableListOf<Wish>(); link = FakeLink(object : Host by host { override fun start(wish: Wish): Start { wishes += wish; return host.start(wish) } })
        val s = car().get().session; host.refuse += No(Why.BUSY, "Dein Zugang wird gerade benutzt.", anyway = true); s.start(movie); assertEquals(Page.TROUBLE, s.page); idle(60_000); assertEquals(1, starts)
        s.repeat(anyway = true); assertTrue(wishes.last().anyway); assertTrue(film.playing); film.ear!!.paused(); s.quit(); s.start(movie); assertFalse("Gilt nur einmal", wishes.last().anyway)
    }

    @Test fun `die Haupt-App beendet, alte Tickets zählen nicht`() {
        val s = car().get().session; s.start(movie); val old = host.ticket!!; s.start(series); link.ended(old, No(Why.PROFILE, "Alt")); assertTrue(film.playing); assertEquals(Page.FILM, s.page)
        film.positionMs = 50_000; host.end(No(Why.PHONE, "Am Handy läuft jetzt etwas anderes.")); assertFalse(film.open); assertEquals(Page.TROUBLE, s.page); idle(60_000); assertEquals(2, starts)
        s.repeat(); assertEquals("episode:7102", film.opened.last().key); assertEquals(50_000, film.opened.last().at)
    }

    @Test fun `ging der Ruf verloren, sagt es die Antwort auf die Meldung`() { val s = car().get().session; s.start(movie); host.stop(null, 0, 0); idle(6_000); assertFalse(film.open); assertEquals("Ohne Grund zum Anzeigen zurück", Page.START, s.page) }

    @Test fun `von der Fehlerseite führt der Weg über eine Liste zur Startseite zurück`() {
        val s = car().get().session; host.refuse += No(Why.GONE, "Dieser Sender läuft gerade nicht."); s.live(); assertEquals(Page.TROUBLE, s.page)
        s.openLive(); s.start(s.lists.channels.value!!.channels[2]); s.quit(); assertEquals(Page.LIVE, s.page); s.back(); assertEquals(Page.START, s.page)
        host.refuse += No(Why.BUSY, "Belegt.", phone = true); s.start(movie); s.open(Area.PHONE); s.back(); assertEquals("Auch ohne etwas zu starten", Page.START, s.page)
    }

    @Test fun `der Bericht spricht Deutsch`() {
        val s = car().get().session; for (w in Why.entries - Why.STOPPED) { host.refuse += No(w, "Nein."); s.start(movie) }; s.repeat(); for (h in Hitch.entries) film.ear!!.hitch(h)
        assertEquals(Why.entries.size - 1, log.count { it.startsWith("Geht nicht: ") }); assertEquals(Hitch.entries.size, log.count { it.startsWith("Neuer Versuch") }); assertTrue("Geht nicht: der Zugang ist belegt" in log)
        for (l in log) assertFalse(l, Regex("[A-Z]{3,}|_").containsMatchIn(l.replace("GPS", "").replace("NICHT", "")))
    }

    // ---- Folgen aussuchen ----

    @Test fun `unter Auf dem Handy stehen nur die Folgen, die dort liegen`() {
        val s = car().get().session; s.open(Area.PHONE); s.open(series); assertTrue(s.lists.series.value!!.phone); assertTrue(s.lists.series.value!!.episodes.all { it.phone }); assertEquals(3, s.lists.series.value!!.episodes.size)
        s.start(s.lists.series.value!!.item, s.lists.series.value!!.episodes[0]); s.quit(); assertTrue("Auch danach", s.lists.series.value!!.phone)
        s.home(); s.open(Area.SERIES); s.open(series); assertEquals(12, s.lists.series.value!!.episodes.size)
    }

    @Test fun `ohne Netz bleiben nur die Folgen vom Handy`() {
        val s = car().get().session; s.open(Area.SERIES); s.open(series); assertEquals(12, s.lists.series.value!!.episodes.size)
        host.home = host.home.copy(online = false); host.changed(); assertEquals(3, s.lists.series.value!!.episodes.size); host.home = host.home.copy(online = true); host.changed(); assertEquals(12, s.lists.series.value!!.episodes.size)
    }

    @Test fun `rasche Tipps auf die Staffel zählen von der gewünschten weiter`() {
        val gate = CountDownLatch(1); app.io = Dispatchers.IO; var broken = false
        link = FakeLink(object : Host by host { override fun episodes(series: Int, season: Int, from: Int, phone: Boolean) : app.meinplayer.draht.Episodes {
            if (season > 0) gate.await(); if (broken) throw android.os.RemoteException(); return host.episodes(series, season, from, phone)
        } })
        val s = car().get().session; until { s.lists.home.value != null }; s.open(Area.SERIES); s.open(series); until { s.lists.series.value != null }; assertNull(s.lists.season)
        s.lists.series(7, 2); assertEquals("Sofort im Kopf", 2, s.lists.season); s.lists.series(7, 3); assertEquals(1, s.lists.series.value!!.season); gate.countDown(); until { s.lists.series.value!!.season == 3 }; assertNull(s.lists.season)
        broken = true; s.lists.series(7, 2); until { s.lists.series.failed }; assertEquals("Die alte bleibt stehen", 3, s.lists.series.value!!.season); assertEquals("und man sieht, dass etwas fehlt", 2, s.lists.season)
    }

    // ---- Der Draht ----

    @Test fun `stirbt die Haupt-App, ist Schluss, und danach startet nichts`() {
        val s = car().get().session; s.open(Area.MOVIES); s.start(movie); link.lose(); assertFalse(film.open); assertEquals(Page.START, s.page); assertNull(s.lists.home.value); s.start(movie); s.open(Area.MOVIES); assertEquals(Page.START, s.page)
        link.back(); idle(60_000); assertEquals(1, film.starts); assertEquals(1, starts); assertEquals("Ich", s.lists.home.value!!.who.name)
    }

    /** Die Antwort lässt auf sich warten, und inzwischen ist die Seite weg: Dann darf nichts mehr anlaufen. */
    @Test fun `ein später Start läuft nicht mehr an`() {
        val gate = CountDownLatch(1); val asked = CountDownLatch(1); app.io = Dispatchers.IO
        link = FakeLink(object : Host by host { override fun start(wish: Wish): Start { asked.countDown(); gate.await(); return host.start(wish) } })
        val c = car(); val s = c.get().session; until { s.lists.home.value != null }; s.start(movie); until { asked.count == 0L }; assertTrue(s.waiting)
        c.pause().stop(); until { host.stopped.any { it.ticket == null } }; gate.countDown(); until { host.stopped.any { it.ticket != null } }; idle()
        assertEquals(0, film.starts); assertFalse(film.open); assertNull(host.ticket); assertEquals(Page.START, s.page)
    }

    /** Dasselbe beim Losfahren. */
    @Test fun `die Sperre gilt auch während des Ladens`() {
        val gate = CountDownLatch(1); val asked = CountDownLatch(1); app.io = Dispatchers.IO
        link = FakeLink(object : Host by host { override fun start(wish: Wish): Start { asked.countDown(); gate.await(); return host.start(wish) } })
        val s = car().get().session; until { s.lists.home.value != null }; s.start(movie); until { asked.count == 0L }; drive(20f, 1); assertEquals(Page.LOCKED, s.page); gate.countDown(); until { host.stopped.any { it.ticket != null } }; idle()
        assertEquals(0, film.starts); assertEquals(Page.LOCKED, s.page); assertNull(host.ticket)
    }

    // ---- Profile ----

    @Test fun `nur hinein ins Kinderprofil, und die alten Listen sind weg`() {
        val s = car().get().session; s.open(Area.SERIES); assertTrue(s.lists.rows.value != null); s.home(); s.openWho(); s.child("p2"); assertEquals(Page.START, s.page); assertTrue(s.lists.home.value!!.who.child); assertNull(s.lists.rows.value); assertTrue(s.lists.home.value!!.children.isEmpty())
    }

    @Test fun `wechselt das Profil am Handy, bleibt keine Liste stehen`() { val s = car().get().session; s.openLive(); host.child("p2"); host.changed(); assertEquals(Page.START, s.page); assertNull(s.lists.channels.value) }

    @Test fun `Zurück führt den Weg zurück`() {
        val s = car().get().session; s.open(Area.SERIES); s.open(series); s.start(s.lists.series.value!!.item, s.lists.series.value!!.episodes[4]); assertEquals("episode:7105", film.opened.single().key); assertEquals(7, film.opened.single().series)
        s.back(); assertEquals(Page.SERIES, s.page); s.back(); assertEquals(Page.ROWS, s.page); s.back(); assertEquals(Page.START, s.page)
    }

    @Test fun `die Startseite sieht wieder nach, solange etwas fehlt`() { host.home = host.home.copy(phase = Phase.LOADING); car(); val before = host.calls.count { it == "home" }; idle(11_000); assertTrue(host.calls.count { it == "home" } >= before + 2) }
}
