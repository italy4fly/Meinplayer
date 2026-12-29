package app.meinplayer.fold

import android.Manifest
import android.app.AlarmManager
import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import app.meinplayer.App
import app.meinplayer.MainActivity
import app.meinplayer.ReminderReceiver
import app.meinplayer.Reminders
import app.meinplayer.core.Catalog
import app.meinplayer.core.Grant
import app.meinplayer.core.KidsAccess
import app.meinplayer.core.LiveChannel
import app.meinplayer.core.LiveVariant
import app.meinplayer.core.Program
import app.meinplayer.core.Quality
import app.meinplayer.data.Family
import app.meinplayer.data.Profile
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.TimeZone

/** Wecken, melden, mitgehen: alles, was ohne offene App stimmen muss. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class RemindersTest {
    private val app: Application = ApplicationProvider.getApplicationContext()
    private val zone = ZoneId.of("Europe/Zurich")
    private var time = at(29, 18, 0)
    private val file = File(app.filesDir, "test-erinnerungen.json")
    private fun open() = Reminders(app, CoroutineScope(Dispatchers.Unconfined), { time }, file)
    private lateinit var r: Reminders
    private val notes get() = r.notes.value

    private fun at(day: Int, hour: Int, minute: Int) = ZonedDateTime.of(2027, 1, day, hour, minute, 0, 0, zone).toEpochSecond()
    private fun channel(name: String, adult: Boolean = false) = LiveChannel(name.lowercase().filter { it != ' ' }, name, null, 1, emptyList(), listOf(LiveVariant(1, name, Quality.HD)), adult)
    private val first = channel("Das Erste"); private val zdf = channel("ZDF")
    private val start = at(29, 20, 15)
    private fun show(title: String = "Tatort", start: Long = this.start, minutes: Int = 90) = Program(title, "", start, start + minutes * 60, null, false)
    private val papa = Profile("papa", "Papa"); private val mia = Profile("mia", "Mia", child = true, access = KidsAccess(allowed = listOf(Grant("live:zdf", "zdf"))))
    private fun family(active: Profile, vararg profiles: Profile = arrayOf(papa, mia)) = Family(activeId = active.id, profiles = profiles.toList())

    private val alarms get() = shadowOf(app.getSystemService(AlarmManager::class.java)).scheduledAlarms
    private val window get() = alarms.firstOrNull { it.windowLengthMs > 0 }
    private val shown get() = shadowOf(app.getSystemService(NotificationManager::class.java)).allNotifications
    private fun text(n: Notification) = n.extras.getString(Notification.EXTRA_TITLE) to n.extras.getString(Notification.EXTRA_TEXT)

    @Before fun setUp() {
        TimeZone.setDefault(TimeZone.getTimeZone(zone))
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        r = open(); r.people(family(papa))
    }
    private val home = TimeZone.getDefault()
    @After fun tearDown() { file.delete(); TimeZone.setDefault(home) }

    @Test fun ringsShortlyBeforeTheStart() {
        assertEquals(Reminders.Answer.ON, r.toggle(first, show()))
        // Android sucht sich einen Moment in diesem Fenster: Es endet zwei Minuten vor Beginn.
        val w = window!!
        assertEquals(start - 120, (w.triggerAtMs + w.windowLengthMs) / 1000)
        assertTrue("Der zweite kommt auch im Tiefschlaf durch", alarms.any { it.isAllowWhileIdle })
        assertTrue(shown.isEmpty())
        time = start - 120; r.check()
        assertEquals("Tatort" to "Beginnt um 20:15 im Ersten", text(shown.single()))
        assertEquals(listOf("Einschalten"), shown.single().actions.map { it.title.toString() })
        // Einmal genügt, und danach ist nichts mehr gestellt.
        r.check(); assertEquals(1, shown.size); assertTrue(alarms.isEmpty())
    }

    /** Im Tiefschlaf darf sich ein Wecker verspäten: um drei Viertel der Wartezeit, höchstens eine Stunde. Auch dann kommt die Meldung vor Beginn. */
    @Test fun evenALateAlarmIsInTime() {
        r.toggle(first, show())
        var rings = 0
        while (shown.isEmpty()) {
            val idle = alarms.first { it.isAllowWhileIdle }.triggerAtMs / 1000
            time = idle + minOf(3600, (idle - time) * 3 / 4); r.check(); rings++
            assertTrue("$rings", rings < 12)
        }
        assertTrue("${start - time}", time <= start - 60)
    }

    @Test fun lateMessagesSaySo() {
        r.toggle(zdf, show("Krimi")); time = start + 300; r.check()
        assertEquals("Krimi" to "Läuft seit 20:15 im ZDF", text(shown.single()))
    }

    @Test fun secondTapForgets() {
        r.toggle(first, show()); assertNotNull(notes.find("papa", first, show()))
        assertEquals(Reminders.Answer.OFF, r.toggle(first, show()))
        assertTrue(notes.reminders.isEmpty()); assertTrue(alarms.isEmpty())
        time = start; r.check(); assertTrue(shown.isEmpty())
    }

    @Test fun expiredOnesVanishAndThereIsALimit() {
        repeat(Reminders.LIMIT) { assertEquals(Reminders.Answer.ON, r.toggle(first, show("Folge $it", start + it * 6000))) }
        assertEquals(Reminders.Answer.FULL, r.toggle(first, show("Zu viel", start + 9_000_000)))
        time = start + 90 * 60 + 1; r.check()
        assertEquals(Reminders.LIMIT - 1, notes.reminders.size)
        assertEquals(Reminders.Answer.ON, r.toggle(first, show("Geht wieder", start + 9_000_000)))
    }

    /** Nach dem Einschalten sind alle Wecker weg. Der Empfänger steht im Manifest und stellt sie aus der Datei neu. */
    @Test fun survivesRebootUpdateAndClockChanges() {
        val own = (app as App).reminders
        own.people(family(papa))
        val soon = System.currentTimeMillis() / 1000 + 7200
        own.toggle(first, show(start = soon)); own.save()
        for (action in listOf(Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED, Intent.ACTION_TIME_CHANGED, Intent.ACTION_TIMEZONE_CHANGED)) {
            val found = app.packageManager.queryBroadcastReceivers(Intent(action).setPackage(app.packageName), 0).map { it.activityInfo }
            assertTrue(action, found.any { it.name == ReminderReceiver::class.java.name && !it.exported })
            for (a in alarms.toList()) app.getSystemService(AlarmManager::class.java).cancel(a.operation!!)
            assertTrue(alarms.isEmpty())
            ReminderReceiver().onReceive(app, Intent(action))
            val end = System.currentTimeMillis() + 5000
            while (alarms.size < 2 && System.currentTimeMillis() < end) Thread.sleep(20)
            assertEquals(action, soon - 120, window!!.let { it.triggerAtMs + it.windowLengthMs } / 1000)
        }
        own.remove(own.notes.value.reminders.single().id)
    }
    @Test fun isStillThereInANewProcess() {
        r.toggle(first, show()); r.save(); r = open()
        assertEquals("Tatort", notes.coming("papa", time).single().title)
        time = start - 100; r.check(); assertEquals(1, shown.size)
    }
    @Test fun aBrokenFileStopsNothing() { file.writeText("{kaputt"); r = open(); r.check(); r.people(family(papa)); assertEquals(Reminders.Answer.ON, r.toggle(first, show())) }

    /** Eine Sendung ist ein Zeitpunkt, keine Uhrzeit: In der Nacht der Zeitumstellung wie auf Reisen klingelt es zum selben Moment, nur die Uhrzeit im Text ist die hiesige. */
    @Test fun clocksGoForward() {
        time = ZonedDateTime.of(2027, 3, 27, 22, 0, 0, 0, zone).toEpochSecond()
        val early = ZonedDateTime.of(2027, 3, 28, 6, 0, 0, 0, zone).toEpochSecond()
        assertEquals("Die Nacht ist eine Stunde kürzer", 7 * 3600L, early - time)
        r.toggle(zdf, show("Frühsendung", early))
        assertEquals(early - 120, window!!.let { it.triggerAtMs + it.windowLengthMs } / 1000)
        time = early - 120; r.check(); assertEquals("Beginnt um 06:00 im ZDF", text(shown.single()).second)
    }

    @Test fun goesAlongWhenTheProgramMoves(): Unit = runBlocking {
        r.toggle(first, show())
        // Ein Fussballspiel davor: zwanzig Minuten später. Die gleichnamige Wiederholung in der Nacht ist nicht gemeint.
        r.moved(listOf(first)) { listOf(show("Tagesschau", start - 900, 15), show("Tatort: Böse Stadt", start + 1200), show("Tatort", start + 5 * 3600)) }
        assertEquals(start + 1200, notes.reminders.single().start)
        assertEquals(start + 1200 - 120, window!!.let { it.triggerAtMs + it.windowLengthMs } / 1000)
        // Kennt das neue Programm sie nicht, bleibt sie, wo sie war.
        r.moved(listOf(first)) { emptyList() }; r.moved(emptyList()) { error("nie") }
        assertEquals(start + 1200, notes.reminders.single().start)
        // Schon gemeldet und dann noch einmal um eine Stunde verschoben: Die alte Meldung geht, und es klingelt wieder.
        time = start + 1200 - 120; r.check(); assertEquals(1, shown.size)
        r.moved(listOf(first)) { listOf(show("Tatort", start + 4800)) }
        assertTrue(shown.isEmpty()); time = start + 4800 - 120; r.check(); assertEquals("Beginnt um 21:35 im Ersten", text(shown.single()).second)
    }

    @Test fun withoutPermissionNothingFails() {
        shadowOf(app).denyPermissions(Manifest.permission.POST_NOTIFICATIONS)
        assertFalse(r.allowed()); r.toggle(first, show()); time = start - 60; r.check()
        assertTrue(shown.isEmpty()); assertTrue(notes.reminders.single().told)
        assertTrue("Gefragt wird nur einmal", r.permitNow()); assertFalse(r.permitNow())
    }

    @Test fun anOpenAppSaysItItself() {
        r.visible = { true }
        r.toggle(first, show()); time = start - 120; r.check()
        assertTrue(shown.isEmpty()); assertEquals("Tatort", r.banner.value.single().title)
        // Wer die App weglegt, ohne zu antworten, findet sie leise bei den Benachrichtigungen.
        r.leave(); assertTrue(r.banner.value.isEmpty()); assertEquals(1, shown.size)
    }

    /** Papas Erinnerung klingelt, während Mia schaut: Titel und Sender bleiben verborgen. Schaut wieder Papa, steht alles da. */
    @Test fun aChildLearnsNothing() {
        r.toggle(first, show("Der Exorzist")); r.people(family(mia)); time = start - 120; r.check()
        val n = shown.single()
        assertEquals("Eine Sendung beginnt gleich" to "Erinnerung für Papa", text(n))
        assertFalse(n.extras.toString().contains("Exorzist")); assertFalse(n.publicVersion.extras.toString().contains("Exorzist"))
        r.people(family(papa)); assertEquals("Der Exorzist", text(shown.single()).first)
        r.people(family(mia)); assertEquals("Auch was schon dasteht, wird verdeckt", "Eine Sendung beginnt gleich", text(shown.single()).first)
        val sent = shadowOf(n.contentIntent).savedIntent
        assertEquals(MainActivity::class.java.name, sent.component!!.className)
        assertEquals("Nur eine Kennung geht mit", setOf(Reminders.EXTRA), sent.extras!!.keySet())
        assertFalse("Nichts für Protokolle", notes.reminders.single().toString().contains("Exorzist"))
    }
    @Test fun whatIsForAdultsIsNeverSpelledOut() {
        r.toggle(channel("Blau", adult = true), show("Nachtfilm")); time = start - 60; r.check()
        assertEquals("Eine Sendung beginnt gleich" to "Du wolltest erinnert werden", text(shown.single()))
    }

    @Test fun belongsToOneProfileAndGoesWithIt() {
        r.toggle(first, show()); r.people(family(mia)); r.toggle(zdf, show("Löwenzahn", at(30, 10, 0)))
        assertEquals(listOf("Löwenzahn"), notes.coming("mia", time).map { it.title }); assertNull(notes.find("mia", first, show()))
        // Beim Koppeln heisst dasselbe Profil plötzlich anders.
        r.rename(mapOf("papa" to "neu")); assertEquals(1, notes.coming("neu", time).size)
        r.people(family(mia, mia)); assertEquals(listOf("mia"), notes.reminders.map { it.owner })
    }

    @Test fun whatIsNoLongerAllowedGoes() {
        val catalog = Catalog(channels = listOf(first, zdf))
        r.people(family(mia)); r.toggle(zdf, show("Löwenzahn", at(30, 10, 0))); r.toggle(zdf, show("Krimi")); r.toggle(first, show("Sandmännchen", at(30, 17, 0)))
        r.prune(family(mia), catalog)
        assertEquals("Nur erlaubte Sender, und nur tagsüber", listOf("Löwenzahn"), notes.reminders.map { it.title })
        r.prune(family(mia, papa, mia.copy(access = KidsAccess())), catalog); assertTrue(notes.reminders.isEmpty())
    }

    @Test fun childrenLeaveNoSearches() {
        r.searched("Tatort"); r.searched("Tagesschau"); assertEquals(listOf("Tagesschau", "Tatort"), notes.searches["papa"])
        r.people(family(mia)); r.searched("Maus"); assertNull(notes.searches["mia"])
        r.people(family(papa)); r.forgetSearches(); assertTrue(notes.searches.isEmpty())
    }

    @Test fun onlyARealNotificationSwitchesOn() {
        r.toggle(first, show()); val id = notes.reminders.single().id
        r.tapped(id); r.tapped("erfunden"); assertNull("Noch nicht gemeldet", r.wanted.value)
        time = start - 60; r.check(); r.tapped(id); assertEquals(id, r.wanted.value?.id); assertTrue(shown.isEmpty())
        r.leaveIt(); assertNull(r.wanted.value); assertEquals(1, notes.reminders.size)
    }

    /** Zwei Folgen hintereinander heissen gleich. Beginnen beide später, darf nicht eine die Zeit der anderen bekommen. */
    @Test fun twoEpisodesInARowStayTwo(): Unit = runBlocking {
        r.toggle(first, show("Rosenheim-Cops", start, 30)); r.toggle(first, show("Rosenheim-Cops", start + 1800, 30))
        r.moved(listOf(first)) { listOf(show("Rosenheim-Cops", start + 1000, 30), show("Rosenheim-Cops", start + 2800, 30)) }
        assertEquals(listOf(start + 1000, start + 2800), notes.coming("papa", time).map { it.start })
    }

    /** Beim Auf- und Zuklappen hält Android die App manchmal kurz an: Danach steht der Hinweis wieder da, statt zu den Benachrichtigungen zu verschwinden. */
    @Test fun theBannerComesBackWithTheApp() {
        r.visible = { true }; r.toggle(first, show()); time = start - 120; r.check()
        r.leave(); assertEquals(1, shown.size); r.back()
        assertEquals("Tatort", r.banner.value.single().title); assertTrue("Nicht beides", shown.isEmpty())
        // Eine Stunde später stört er nicht mehr; die Benachrichtigung bleibt.
        r.leave(); time = start + 3600; r.back(); assertTrue(r.banner.value.isEmpty()); assertEquals(1, shown.size)
    }
    @Test fun whatWasSwipedAwayStaysAway() {
        r.toggle(first, show()); time = start - 120; r.check()
        app.getSystemService(NotificationManager::class.java).cancelAll(); r.back(); assertTrue(r.banner.value.isEmpty())
    }
    /** Ohne Erlaubnis bleibt das Handy still. Wer die App dann während der Sendung öffnet, erfährt es wenigstens dort. */
    @Test fun withoutPermissionTheAppSaysItOnOpening() {
        shadowOf(app).denyPermissions(Manifest.permission.POST_NOTIFICATIONS)
        r.toggle(first, show()); time = start - 60; r.check(); time = start + 600; r.back()
        assertEquals("Tatort", r.banner.value.single().title); assertEquals("Läuft seit 20:15 im Ersten", r.words(r.banner.value.single()).second)
        r.hide(r.banner.value.single()); r.back(); assertTrue("Nur einmal", r.banner.value.isEmpty())
    }
    @Test fun aSilencedChannelCountsAsDenied() {
        r.toggle(first, show()); time = start - 60; r.check(); assertTrue(r.allowed())
        app.getSystemService(NotificationManager::class.java).run { val c = notificationChannels.single(); deleteNotificationChannel(c.id); createNotificationChannel(android.app.NotificationChannel(c.id, c.name, NotificationManager.IMPORTANCE_NONE)) }
        assertFalse(r.allowed())
    }

    /** Mia drückt Papas Hinweis weg: Für ihn steht er noch leise bei den Benachrichtigungen. Seinen eigenen darf jeder verschwinden lassen. */
    @Test fun aChildCannotLoseSomeoneElsesReminder() {
        r.visible = { true }; r.toggle(first, show()); r.people(family(mia)); time = start - 120; r.check()
        r.close(r.banner.value.single()); assertTrue(r.banner.value.isEmpty()); assertEquals("Eine Sendung beginnt gleich", text(shown.single()).first)
        r.tapped(notes.reminders.single().id); assertTrue(shown.isEmpty()); r.leaveIt(); assertEquals(1, shown.size)
        r.people(family(papa)); r.tapped(notes.reminders.single().id); r.leaveIt(); assertTrue(shown.isEmpty())
    }
}
