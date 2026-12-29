package app.meinplayer

import app.meinplayer.core.KidsAccess
import app.meinplayer.data.PinHash
import app.meinplayer.data.Sync
import app.meinplayer.data.UserStore
import app.meinplayer.data.shared
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException

/** Eine beschädigte Datei darf nicht alles kosten. */
class BackupTest {
    @get:Rule val dir = TemporaryFolder()
    private var now = 1_790_000_000_000
    private val file get() = File(dir.root, "family.json")
    private fun older(n: Int) = File(dir.root, "family.json.$n")
    private fun open(reader: (File) -> String = { it.readText() }) = UserStore(dir.root, CoroutineScope(Dispatchers.Unconfined), { now }, reader)
    private fun UserStore.like(key: String) { toggleFavorite(key); flush() }
    private fun favorites(f: File) = Regex("\"favorites\":\\[([^]]*)]").find(f.readText())?.groupValues?.get(1).orEmpty()

    @Test fun oneOlderStatePerStartAndDay() {
        open().like("a")
        assertFalse("Beim allerersten Start gibt es noch nichts Älteres", older(1).exists())
        open().run { like("b"); like("c") }
        assertEquals("nur der erste gesicherte Stand", "\"b\",\"a\"", favorites(older(1)))
        assertFalse(older(2).exists())
        open().run { like("d"); now += 86_400_000; like("e"); like("f") }
        assertEquals("\"e\",\"d\",\"c\",\"b\",\"a\"", favorites(older(1)))
        assertEquals("\"d\",\"c\",\"b\",\"a\"", favorites(older(2)))
        assertEquals("\"b\",\"a\"", favorites(older(3)))
        open().like("g")
        assertEquals("Mehr als drei werden es nicht", "\"d\",\"c\",\"b\",\"a\"", favorites(older(3)))
        assertFalse(older(4).exists())
        assertEquals(emptyList<String>(), dir.root.list()!!.filter { it.endsWith(".tmp") })
    }

    @Test fun damageBringsBackTheNewestReadableState() {
        open().like("a"); open().like("b"); open().like("c")
        file.writeText("{kaputt"); older(1).writeText("")
        val store = open()
        assertEquals(listOf("b", "a"), store.data.value.favorites)
        assertEquals("{kaputt", File(dir.root, "family.json.defekt").readText())
        assertEquals("Der gerettete Stand steht wieder am richtigen Platz", listOf("b", "a"), open().data.value.favorites)
        store.like("d")
        assertEquals("Der eben gerettete verdrängt die älteren nicht gleich", "\"b\",\"a\"", favorites(older(2)))
    }

    @Test fun missingOrEmptyFileCountsAsDamaged() {
        open().like("a"); open().like("b")
        file.delete()
        assertEquals(listOf("b", "a"), open().data.value.favorites)
        file.writeText("""{"activeId":"x","profiles":[]}""")
        assertEquals(listOf("b", "a"), open().data.value.favorites)
    }

    @Test fun aPassingReadErrorCostsNothing() {
        open().like("a"); open().like("b"); open().like("c")
        var failures = 1
        val store = open { if (it == file && failures-- > 0) throw IOException("gleich wieder da") else it.readText() }
        assertEquals(listOf("c", "b", "a"), store.data.value.favorites)
        assertFalse(File(dir.root, "family.json.defekt").exists())
    }

    @Test fun nothingIsCopiedWhenTheStateWasLost() {
        open().like("a"); open().like("b")
        val good = older(1).readText()
        file.writeText("kaputt")
        // Alles unlesbar: ein leeres Profil. Das darf die älteren Stände nicht überschreiben.
        val store = open { throw IOException("Speicher antwortet nicht") }
        assertTrue(store.data.value.favorites.isEmpty())
        store.like("x")
        assertEquals(good, older(1).readText())
    }

    @Test fun childStaysLockedInItsOwnProfile() {
        val store = open()
        store.addProfile("Mia", 1, child = true)
        val ben = store.addProfile("Ben", 2, child = true)
        store.setPin(PinHash("salz", "hash"))
        // Der ältere Stand kennt noch den Erwachsenen als aktiv
        store.activate(ben)
        assertNotEquals(ben, activeIn(older(1)))
        file.writeText("{kaputt")
        val again = open()
        assertEquals("Ben", again.active.name)
        assertEquals(PinHash("salz", "hash"), again.family.value.pin)
        assertEquals(3, again.family.value.profiles.size)
        assertTrue(open().active.child)
    }
    private fun activeIn(f: File) = Regex("\"activeId\":\"([^\"]*)").find(f.readText())!!.groupValues[1]

    @Test fun lostWithoutAnyOlderStateStillLocks() {
        val store = open()
        store.activate(store.addProfile("Mia", 1, child = true))
        file.writeText("{kaputt"); (1..3).forEach { older(it).delete() }
        assertTrue(open().active.child)
    }

    @Test fun whatWasRemovedOrLockedDoesNotComeBack() {
        val store = open()
        val mia = store.addProfile("Mia", 1, child = true)
        val ben = store.addProfile("Ben", 2, child = false)
        store.setPin(PinHash("alt", "alt")); store.lead("c2NobHVlc3NlbA==")
        repeat(3) { open().like("x$it") }
        val last = open()
        last.setPin(PinHash("neu", "neu"))
        last.editProfile(mia) { it.copy(access = KidsAccess(daytimeOnly = false)) }
        last.removeProfile(ben)
        last.unlink()
        fun damaged(): UserStore { file.writeText("{kaputt"); return open() }
        for (round in 1..2) {
            val f = damaged().family.value
            assertEquals("neu", f.pin?.hash)
            assertEquals(listOf("Ich", "Mia"), f.profiles.map { it.name })
            assertFalse(f.profiles.last().access.daytimeOnly)
            assertNull("Eine beendete Kopplung bleibt beendet", f.link)
        }
        assertFalse("Auch kein noch älterer Stand weiss davon", (2..3).any { older(it).exists() })
    }

    @Test fun anOldStateNeverBeatsNewerChanges() {
        val store = open()
        store.like("bleibt"); store.like("geht")
        store.lead("c2NobHVlc3NlbA==")
        val other = UserStore(dir.newFolder("anderes"), CoroutineScope(Dispatchers.Unconfined))
        other.join("c2NobHVlc3NlbA==", store.family.value.shared(), mapOf(other.active.id to store.active.id))
        // Danach entfernt und dazugekommen, abgeglichen, dann geht die Datei kaputt
        store.like("geht"); store.like("neu")
        other.merge(store.family.value.shared())
        file.writeText("{kaputt")
        val again = open()
        assertTrue("geht" in again.data.value.favorites)
        other.merge(again.family.value.shared()); again.merge(other.family.value.shared())
        for (s in listOf(again, other)) assertEquals(setOf("bleibt", "neu"), s.data.value.favorites.toSet())
    }

    // ---- Kennung für den Abgleich ----

    private fun sync() = UserStore(dir.newFolder(), CoroutineScope(Dispatchers.Unconfined)).let { Sync(dir.root, it, CoroutineScope(Dispatchers.Unconfined), "Test", canHost = false) }
    private fun id() = Regex("\"id\":\"([^\"]*)").find(File(dir.root, "geraete.json").readText())!!.groupValues[1]

    @Test fun deviceKeepsItsIdentity() {
        sync()
        val first = id()
        sync(); assertEquals(first, id())
        File(dir.root, "geraete.json").writeText("{kaputt")
        sync()
        val second = id()
        assertNotEquals(first, second)
        sync(); assertEquals("Nach einem Schaden gibt es eine neue Kennung, aber nur eine", second, id())
        assertEquals("{kaputt", File(dir.root, "geraete.json.defekt").readText())
        assertFalse(File(dir.root, "geraete.json.tmp").exists())
    }
}
