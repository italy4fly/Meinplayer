package app.meinplayer

import app.meinplayer.core.CategoryRule
import app.meinplayer.data.CastMode
import app.meinplayer.data.PinLock
import app.meinplayer.data.UserStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class UserStoreTest {
    @get:Rule val dir = TemporaryFolder()
    private fun open() = UserStore(dir.root, CoroutineScope(Dispatchers.Unconfined))

    @Test fun oldDataBecomesTheFirstProfile() {
        val old = """{"favorites":["live:zdf","movie:3"],"recentChannels":["rtl"],"progress":{"movie:3":{"positionMs":60000,"durationMs":90000,"updatedAt":5}},
            "rules":{"LIVE:5":"SHOW"},"variants":{"zdf":12},"settings":{"castMode":"PHONE","autoNext":false}}"""
        File(dir.root, "user.json").writeText(old)
        val store = open()
        store.flush()
        val again = open()
        for (d in listOf(store.data.value, again.data.value)) {
            assertEquals(listOf("live:zdf", "movie:3"), d.favorites)
            assertEquals(60_000L, d.progress.getValue("movie:3").positionMs)
            assertEquals(CategoryRule.SHOW, d.rules["LIVE:5"])
            assertEquals(12, d.variants["zdf"])
            assertEquals(CastMode.PHONE, d.settings.castMode)
            assertFalse(d.settings.autoNext)
        }
        assertEquals(old, File(dir.root, "user.json").readText())
    }

    @Test fun profilesAreSeparateButShareTheHousehold() {
        val store = open()
        val me = store.active.id
        store.toggleFavorite("live:zdf")
        store.settings { it.copy(intro = false) }
        store.update { it.copy(rules = mapOf("LIVE:5" to CategoryRule.SHOW)) }
        val alex = store.addProfile("Alex", 1, child = false)
        store.activate(alex)
        assertTrue(store.data.value.favorites.isEmpty())
        assertFalse("Das Logo kommt, bevor jemand sein Profil wählt", store.data.value.settings.intro)
        assertEquals(CategoryRule.SHOW, store.data.value.rules["LIVE:5"])
        store.activate(me)
        assertEquals(listOf("live:zdf"), store.data.value.favorites)
    }

    @Test fun childModeSurvivesRestartAndDamage() {
        val store = open()
        store.activate(store.addProfile("Mia", 1, child = true))
        assertTrue(store.data.value.settings.hideAdult)
        store.settings { it.copy(hideAdult = false) }
        assertTrue("Lässt sich im Kinderprofil nicht abschalten", store.data.value.settings.hideAdult)
        assertEquals("Mia", open().active.name)

        File(dir.root, "family.json").writeText("{kaputt")
        val damaged = open()
        assertTrue("Kaputte Datei darf nichts öffnen", damaged.active.child)
        assertTrue(damaged.active.access.categories.isEmpty())
        damaged.flush()
        assertTrue(open().active.child)
    }

    @Test fun fullStorageCannotOpenTheParentsProfile() {
        val store = open()
        store.addProfile("Mia", 1, child = true)
        // Der Wechsel selbst ließ sich nicht mehr sichern, nur die leere Markierung
        File(dir.root, "child-active").createNewFile()
        assertEquals("Mia", open().active.name)
    }

    /** „Für Eltern“ im leeren Kinderprofil: Endet die App mittendrin, steht danach nicht das Profil der Eltern offen. */
    @Test fun parentsOnlyVisitFromTheChildsProfile() {
        val store = open(); val parent = store.active.id; val mia = store.addProfile("Mia", 1, child = true)
        store.activate(mia); store.visiting(); store.activate(parent)
        assertEquals(parent, store.active.id); assertEquals("Mia", open().active.name)
        store.editProfile(mia) { it.copy(access = it.access.withItem("movie:1", "x", true)) }; store.flush()
        assertEquals("Auch nach dem Freigeben", mia, open().active.id); assertEquals(1, open().active.access.allowed.size)
        // Zurück beim Kind ist der Besuch vorbei: Ein gewöhnlicher Wechsel gilt wieder.
        store.activate(mia); assertEquals(mia, open().active.id); store.activate(parent); assertEquals(parent, open().active.id)
        // Gibt es das Kind nicht mehr, wartet niemand auf ein Kinderprofil.
        store.activate(mia); store.visiting(); store.activate(parent); store.removeProfile(mia); assertEquals(parent, open().active.id); assertEquals(1, open().family.value.profiles.size)
    }

    @Test fun everyPhoneHasItsOwnFirstProfile() {
        val id = open().active.id
        assertEquals("übersteht den Neustart", id, open().active.id)
        val other = dir.newFolder()
        assertTrue(UserStore(other, CoroutineScope(Dispatchers.Unconfined)).active.id != id)
    }

    @Test fun damageWithoutChildFallsBackToTheOldData() {
        File(dir.root, "user.json").writeText("""{"favorites":["live:zdf"]}""")
        File(dir.root, "family.json").writeText("")
        assertEquals(listOf("live:zdf"), open().data.value.favorites)
        assertFalse(open().active.child)
    }

    @Test fun pinSlowsGuessing() = runBlocking {
        var now = 1_000L
        val store = open()
        val pin = PinLock(store) { now }
        store.addProfile("Mia", 1, child = true)
        pin.set("2580")
        assertFalse(store.family.value.pin.toString().contains("2580"))
        assertTrue(pin.check("2580"))
        repeat(5) { assertFalse(pin.check("0000")) }
        assertEquals(30_000L, pin.waitMs)
        assertFalse("Während der Wartezeit zählt auch die richtige nicht", pin.check("2580"))
        // Neustart verkürzt nichts
        assertEquals(30_000L, PinLock(store) { now }.waitMs)
        now += 30_000
        assertFalse(pin.check("0000"))
        assertEquals(60_000L, pin.waitMs)
        now += 60_000
        assertTrue(pin.check("2580"))
        assertEquals(0, store.family.value.pinFails)
        assertTrue(pin.managing)
        now += 5 * 60_000
        assertFalse(pin.managing)
        assertEquals(15 * 60_000L, PinLock.pause(40))
    }

    @Test fun lastChildTakesThePinAlong() = runBlocking {
        val store = open()
        val mia = store.addProfile("Mia", 1, child = true)
        PinLock(store) { 0 }.set("2580")
        store.removeProfile(store.active.id)
        assertEquals("Das aktive Profil bleibt", 2, store.family.value.profiles.size)
        store.removeProfile(mia)
        assertEquals(null, store.family.value.pin)
    }
}
