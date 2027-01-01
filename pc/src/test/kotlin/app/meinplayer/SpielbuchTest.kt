package app.meinplayer

import app.meinplayer.data.Head
import app.meinplayer.data.KidBook
import app.meinplayer.data.Personal
import app.meinplayer.data.Pick
import app.meinplayer.data.Shared
import app.meinplayer.data.Shelf
import app.meinplayer.data.Spielbuch
import app.meinplayer.data.SpielbuchStore
import app.meinplayer.data.Ten
import app.meinplayer.data.Timed
import app.meinplayer.data.Used
import app.meinplayer.data.UserStore
import app.meinplayer.data.built
import app.meinplayer.data.bytes
import app.meinplayer.data.chosen
import app.meinplayer.data.digest
import app.meinplayer.data.dropped
import app.meinplayer.data.fetched
import app.meinplayer.data.followed
import app.meinplayer.data.joined
import app.meinplayer.data.kid
import app.meinplayer.data.merge
import app.meinplayer.data.missing
import app.meinplayer.data.shared
import app.meinplayer.data.shelf
import app.meinplayer.data.spielbuch
import app.meinplayer.data.texts
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import kotlin.random.Random

/** Die Regeln des Spielbuchs, ohne Netz. */
class SpielbuchTest {
    @get:Rule val folder = TemporaryFolder()
    private fun kids(k: KidBook) = Spielbuch(mapOf("m" to k))
    private fun both(a: KidBook, b: KidBook): KidBook { val x = merge(kids(a), kids(b)); assertEquals(x.digest(), merge(kids(b), kids(a)).digest()); return x.kid("m") }

    /** Ganz wild, auch was so nie entstünde: Marken doppelt, Stände mit gleicher Kennung und anderem Inhalt. */
    private fun random(r: Random): Spielbuch {
        fun <T> timed(v: T) = Timed(v, r.nextLong(4))
        fun <V> some(keys: String, v: () -> V) = keys.toList().shuffled(r).take(r.nextInt(keys.length + 1)).associate { "$it" to v() }
        fun head() = Head("h${r.nextInt(6)}", some("xyz") { r.nextLong(4) }, "s${r.nextInt(4)}", r.nextLong(3), "g${r.nextInt(2)}", 1, "z", "r${r.nextInt(2)}", Pick("r${r.nextInt(2)}", some("xyz") { r.nextLong(4) }, some("xyz") { r.nextLong(4) }).takeIf { r.nextBoolean() })
        return Spielbuch(
            some("ab") {
                KidBook(
                    timed(r.nextInt(3)).takeIf { r.nextBoolean() }, some("kw") { timed(r.nextBoolean()) }, some("kw") { timed(r.nextBoolean()) }, timed(r.nextBoolean()).takeIf { r.nextBoolean() }, some("pq") { timed(r.nextBoolean()) },
                    timed("s${r.nextInt(3)}").takeIf { r.nextBoolean() }, some("xyz") { Used(r.nextLong(3), r.nextLong(2), r.nextLong(3), r.nextLong(2), r.nextLong(2)) }, Ten(r.nextLong(3), r.nextLong(3)).takeIf { r.nextBoolean() },
                    some("kw") { Shelf(List(r.nextInt(5)) { head() }, List(r.nextInt(3)) { head() }, some("h") { r.nextLong(3) }.mapKeys { "h${r.nextInt(6)}" }) },
                )
            },
            some("cd") { Personal(timed(r.nextBoolean()).takeIf { r.nextBoolean() }, (0..r.nextInt(12)).associate { "w${r.nextInt(12)}" to r.nextLong(9) }, r.nextLong(4)) },
        )
    }

    @Test fun `egal in welcher Reihenfolge kommt dasselbe heraus`() {
        repeat(4_000) { seed ->
            val r = Random(seed); val (a, b, c) = List(3) { random(r) }
            assertEquals("Lauf $seed", merge(a, b).digest(), merge(b, a).digest())
            assertEquals("Lauf $seed", merge(merge(a, b), c).digest(), merge(a, merge(b, c)).digest())
            val once = merge(a, b)
            assertEquals("Lauf $seed", once, merge(once, b)); assertEquals("Lauf $seed", once, merge(once, once)); assertEquals("Lauf $seed", once, merge(once, a))
            assertEquals("Übertragen ändert nichts", String(once.bytes()), String(spielbuch(once.bytes()).bytes()))
        }
    }

    @Test fun `gleicher Inhalt, gleiche Pruefsumme`() {
        val x = kids(KidBook(shown = linkedMapOf("a" to Timed(true, 1), "b" to Timed(false, 2)), saves = mapOf("leer" to Shelf())))
        val y = Spielbuch(linkedMapOf("leer" to KidBook(), "m" to KidBook(shown = linkedMapOf("b" to Timed(false, 2), "a" to Timed(true, 1)))), mapOf("e" to Personal()))
        assertEquals(x.digest(), y.digest()); assertEquals("{}", String(Spielbuch(mapOf("q" to KidBook())).bytes()))
    }

    @Test fun `juenger gewinnt, bei Gleichstand das Strengere, Fehlendes nie`() {
        val loose = KidBook(Timed(60, 5), mapOf("k" to Timed(true, 5)), mapOf("k" to Timed(false, 5)), Timed(true, 5), mapOf("s" to Timed(true, 5)))
        val strict = KidBook(Timed(20, 5), mapOf("k" to Timed(false, 5)), mapOf("k" to Timed(true, 5)), Timed(false, 5), mapOf("s" to Timed(false, 5)))
        assertEquals(strict, both(loose, strict)); assertEquals(loose, both(loose, KidBook()))
        assertEquals(45, both(KidBook(Timed(45, 6)), strict).limit!!.value)
        // Spiele und Sender, die es hier nicht gibt, bleiben stehen.
        assertEquals(setOf("k", "neues-spiel"), both(strict, KidBook(shown = mapOf("neues-spiel" to Timed(false, 1)))).shown.keys)
        assertEquals(setOf("s", "neuer-sender"), both(strict, KidBook(stations = mapOf("neuer-sender" to Timed(true, 1)))).stations.keys)
        // Die höchste Zahl gilt, auch wenn ihr Tag früher liegt: So heilt ein falsches Datum.
        assertEquals(Used(3, 10, 5), both(KidBook(used = mapOf("x" to Used(2, 999, 60))), KidBook(used = mapOf("x" to Used(3, 10, 5)))).used["x"])
        assertEquals(Ten(7, 3), both(KidBook(ten = Ten(7, 3)), KidBook(ten = Ten(2, 9))).ten)
    }

    @Test fun `zuletzt Gesuchtes`() {
        fun p(cleared: Long, vararg s: Pair<String, Long>) = Spielbuch(people = mapOf("e" to Personal(searches = s.toMap(), cleared = cleared)))
        assertEquals(mapOf("neu" to 9L), merge(p(0, "alt" to 3, "neu" to 9), p(5, "alt" to 4)).people.getValue("e").searches)
        assertEquals((3L..8L).toSet(), merge(p(0, "a" to 1, "b" to 2, "c" to 3, "d" to 4), p(0, "e" to 5, "f" to 6, "g" to 7, "h" to 8)).people.getValue("e").searches.values.toSet())
    }

    // ---- Spielstände ----

    private fun Shelf.with(o: Shelf) = merge(kids(KidBook(saves = mapOf("k" to this))), kids(KidBook(saves = mapOf("k" to o)))).shelf("m", "k")
    private fun Shelf.build(from: Head?, me: String, sha: String, now: Long = 100) = built(from, me, now, sha, "Gerät $me", 1, sha)

    @Test fun `weitergebaut ersetzt, getrennt gebaut bleibt beides`() {
        val a1 = Shelf().build(null, "a", "s1"); val h1 = a1.heads.single()
        val b2 = a1.build(h1, "b", "s2")
        assertEquals("Drei Geräte nacheinander: ein Stand", listOf("s3"), a1.with(b2.build(b2.heads.single(), "c", "s3")).with(b2).heads.map { it.sha })
        // a baut auf seinem alten weiter, ohne b zu kennen
        val a3 = a1.build(h1, "a", "s4"); val open = a3.with(b2).with(a1)
        assertEquals(setOf("s2", "s4"), open.heads.map { it.sha }.toSet())
        // Selbe Millisekunde, falsche Uhr: Der neuere Stand zählt trotzdem weiter.
        assertEquals(listOf("s9"), a3.build(a3.heads.single(), "a", "s9", now = 1).with(a3).heads.map { it.sha })

        val pick = open.heads.first { it.sha == "s4" }; val done = open.chosen(pick.id, "c", 200)
        assertEquals(listOf("s4"), done.heads.map { it.sha }); assertEquals(listOf("s2"), done.aside.map { it.sha })
        assertEquals("Gilt auch dort, wo noch beide stehen", done, done.with(open)); assertEquals(done, done.with(b2).with(a3))
        // b baute inzwischen weiter: Das ist nicht entschieden und kommt wieder.
        val late = b2.build(b2.heads.single(), "b", "s5"); assertEquals(setOf("s4", "s5"), done.with(late).heads.map { it.sha }.toSet())

        val back = done.fetched(done.aside.single().id, "a", 300)
        assertEquals(listOf("s2"), back.heads.map { it.sha }); assertEquals(listOf("s4"), back.aside.map { it.sha }); assertEquals(back, back.with(done).with(open))
        // Hin und her: Ein zurückgeholter und wieder weggelegter Stand gilt nicht als gelöscht.
        val again = back.fetched(back.aside.single().id, "b", 400)
        assertEquals(listOf("s4"), again.heads.map { it.sha }); assertEquals(listOf("s2"), again.aside.map { it.sha }); assertEquals(again, again.with(back).with(done).with(open))
        val gone = again.dropped(again.aside.single().id, 500)
        assertTrue(gone.aside.isEmpty()); assertEquals(gone, gone.with(again).with(back).with(done)); assertEquals("Der laufende Stand lässt sich so nicht löschen", gone, gone.dropped(gone.heads.single().id, 600))
    }

    @Test fun `dasselbe gebaut heisst nichts zu fragen`() {
        val a = Shelf().build(null, "a", "s1"); val b = Shelf().build(null, "b", "s1-anders-geblättert"); val c = Shelf().build(null, "c", "s2")
        val open = a.with(b).with(c); assertEquals(3, open.heads.size)
        val same = { h: Head -> h.sha.take(2) }
        val x = open.joined(same); assertEquals(2, x.heads.size)
        assertEquals("Zwei Geräte für sich kommen auf denselben", x, a.with(c).with(b).joined(same)); assertEquals(x, x.with(open)); assertEquals(x, x.joined(same))
        assertEquals("Unlesbares bleibt für sich", open, open.joined { null })
        // Zwei Eltern wählen gleichzeitig denselben
        val two = a.with(c); val id = two.heads.first { it.sha == "s1" }.id
        val both = two.chosen(id, "a", 200).with(two.chosen(id, "c", 200))
        assertEquals(2, both.heads.size); assertEquals(1, both.joined { it.sha }.heads.size); assertEquals(listOf("s2"), both.aside.map { it.sha })
    }

    /** Profil gelöscht, neu angelegt und wieder verbunden: Das Gerät heisst noch gleich, sein neuer Stand hat mit dem alten aber nichts zu tun. */
    @Test fun `neu angefangen enthaelt nichts Aelteres`() {
        val old = Shelf().build(null, "a", "stadt", 100); val new = Shelf().build(null, "a", "stein", 200); val open = old.with(new)
        assertEquals(setOf("stadt", "stein"), open.heads.map { it.sha }.toSet())
        // Auch wer daran weiterbaut, verdrängt den anderen nicht.
        assertEquals(setOf("stadt", "haus"), open.with(new.build(new.heads.single(), "b", "haus", 300)).heads.map { it.sha }.toSet())
        assertEquals("Gewählt ist gewählt", 1, open.chosen(open.heads.first().id, "b", 400).with(open).heads.size)
    }

    @Test fun `waehrend der Rueckfrage weitergebaut`() {
        val a = Shelf().build(null, "a", "s1"); val b = Shelf().build(null, "b", "s2"); val open = a.with(b); fun Shelf.pick(h: Head) = chosen(h.id, "c", 900, h.vv)
        val on = open.with(a.build(a.heads.single(), "a", "s3")); val done = on.pick(a.heads.single()); assertEquals("Gilt für den weitergebauten", listOf("s3"), done.heads.map { it.sha }); assertEquals(listOf("s2"), done.aside.map { it.sha })
        // Gewählt haben inzwischen andere, und danach wurde noch einmal getrennt gebaut: Der neue enthält zwar den gezeigten, es ist aber der andere.
        val other = on.chosen(b.heads.single().id, "d", 500).with(b.build(b.heads.single(), "b", "s4", 600)); assertEquals(2, other.heads.size); assertEquals(other, other.pick(a.heads.single()))
        val two = on.with(a.build(a.heads.single(), "e", "s5")); assertEquals("Zwei Fortsetzungen: Da muss jemand hinschauen", two, two.pick(a.heads.single()))
        assertEquals("Nie gesehen", on, on.chosen("x", "c", 900, mapOf("z" to 1L)))
    }

    /** Das Gerät der Eltern kannte nur s1, das Kind hatte aber schon weitergebaut. */
    @Test fun `die Wahl gilt auch fuer das, was sie noch nicht kannte`() {
        val a1 = Shelf().build(null, "a", "s1"); val b1 = Shelf().build(null, "b", "x1"); val open = a1.with(b1); val h1 = a1.heads.single(); val done = open.chosen(h1.id, "c", 200); fun Shelf.shas() = heads.map { it.sha }.toSet()
        val a2 = open.build(h1, "a", "s2", 210); val x = done.with(a2).followed(); assertEquals(setOf("s2"), x.shas()); assertEquals(listOf("x1"), x.aside.map { it.sha }); assertEquals("Zwei Geräte für sich kommen auf denselben", x, a2.with(done).followed()); assertEquals(x, x.with(done).with(a2).with(open).followed())
        // Das Gerät des Kindes hat schon wieder gesichert, bevor es davon erfuhr.
        val a3 = a2.build(a2.heads.first { it.sha == "s2" }, "a", "s3", 220); assertEquals(setOf("s3"), x.with(a3).followed().shas())
        // Ein zweiter baute ebenfalls an s1 weiter: Keiner der beiden verschwindet.
        val d = open.build(h1, "d", "s4", 230); assertEquals(setOf("s2", "s4"), x.with(d).followed().shas())
        // Auf dem gewählten wurde schon weitergebaut, und dann kommt, was vorher entstand.
        assertEquals(setOf("s5", "s2"), done.build(done.heads.single(), "b", "s5", 240).with(a2).followed().shas())
        // Der nicht gewählte baute weiter, oder jemand begann von vorn: Da muss jemand hinschauen.
        assertEquals(setOf("s1", "x2"), done.with(open.build(b1.heads.single(), "b", "x2", 250)).followed().shas())
        assertEquals(setOf("s1", "leer"), done.with(open.built(h1, "a", 260, "leer", "Gerät a", 1, "", keep = true)).followed().shas())
        // Zwei Eltern wählen gleichzeitig denselben, und das Kind baut weiter.
        val twice = done.with(open.chosen(h1.id, "e", 205)).joined { it.sha }; assertEquals(1, twice.heads.size); assertEquals(setOf("s2"), twice.with(a2).followed().shas())
        // Gebaut und wieder weggenommen sieht es aus wie das gewählte. Auch danach baut es an derselben Stadt weiter.
        val undone = open.build(h1, "a", "s1", 210); val same = done.with(undone).joined { it.sha }; assertEquals(1, same.heads.size); assertEquals(setOf("s6"), same.with(undone.build(undone.heads.first { it.sha == "s1" }, "a", "s6", 220)).followed().shas())
        // Zwei Eltern wählen gleichzeitig Verschiedenes: Das bleibt offen, auch wenn das Kind weiterbaut.
        assertEquals(setOf("s2", "x1"), done.with(open.chosen(b1.heads.single().id, "e", 205)).with(a2).followed().shas())
    }

    /** Vier Geräte bauen, wählen, holen zurück und löschen durcheinander. Kein Text verschwindet, solange ihn niemand überbaut oder löscht. */
    @Test fun `kein Stand geht verloren`() {
        repeat(400) { seed ->
            val r = Random(seed); val names = "abcd".map { "$it" }; val at = names.associateWith { Shelf() }.toMutableMap(); val base = HashMap<String, Head>()
            /** Wovon weitergebaut wurde: Das steckt im nächsten Stand. */
            val over = HashSet<String>(); val deleted = HashSet<String>(); val made = HashSet<String>(); var now = 1_000L; var n = 0
            fun check(what: String) {
                val all = at.values.reduce { x, y -> x.with(y) }; val there = (all.heads + all.aside).mapTo(HashSet()) { it.sha }
                assertEquals("Lauf $seed: $what", emptySet<String>(), made - there - over - deleted)
            }
            repeat(60) {
                val g = names.random(r); val s = at.getValue(g); now += r.nextLong(-50, 100)
                when (r.nextInt(10)) {
                    0, 1, 2 -> { val sha = "t${n++}"; val from = base[g].takeIf { r.nextInt(6) > 0 }; from?.let { over += it.sha }; at[g] = if (from == null) s.with(Shelf().build(null, g, sha, now)) else s.build(from, g, sha, now); made += sha; base[g] = at.getValue(g).heads.first { it.sha == sha } }
                    3 -> if (s.heads.size > 1) { at[g] = s.chosen(s.heads.random(r).id, g, now); base[g] = at.getValue(g).heads.single() }
                    4 -> if (s.aside.isNotEmpty()) { at[g] = s.fetched(s.aside.random(r).id, g, now); base[g] = at.getValue(g).heads.single() }
                    5 -> if (s.aside.isNotEmpty()) { val h = s.aside.random(r); deleted += h.sha; at[g] = s.dropped(h.id, now) }
                    6 -> at[g] = s.joined { it.sha }.followed()
                    else -> { val o = names.random(r); val both = s.with(at.getValue(o)); at[g] = both; at[o] = both }
                }
                check("Schritt $it")
            }
            val end = at.values.reduce { x, y -> x.with(y) }
            assertEquals(1, names.map { g -> names.fold(at.getValue(g)) { x, o -> x.with(at.getValue(o)) } }.distinct().size); assertEquals(end, end.with(end))
        }
    }

    // ---- Datei ----

    private val lines = ArrayList<String>()
    private fun store(dir: File) = SpielbuchStore(dir) { lines += it }
    private fun SpielbuchStore.build(text: String, from: Head? = null): Head {
        val sha = put(text); change { it.shelf("m", "k") { s -> s.built(from, me, later(null), sha, "Tablet", 1, "") } }
        return book.value.shelf("m", "k").heads.first { it.sha == sha }.also { base("m", "k", it) }
    }

    @Test fun `ueberlebt den Neustart und raeumt auf`() {
        val dir = folder.newFolder(); val a = store(dir); a.flush(); val fresh = store(dir); assertEquals("Die Kennung steht sofort fest", a.me, fresh.me)
        val h = a.build("eins"); a.flush()
        val b = store(dir); assertEquals(a.book.value, b.book.value); assertEquals("eins", b.text(h.sha)); assertEquals(h, b.base("m", "k"))
        val h2 = b.build("zwei", h); b.flush()
        assertNull("Überbaut und nirgends mehr genannt", b.text(h.sha)); assertEquals(listOf("${h2.sha}.txt"), File(dir, "spielbuch").list()!!.toList())
        // Nur noch die Datei hier geht von diesem Stand aus: Der Text bleibt.
        b.change { it.shelf("m", "k") { Shelf() } }; b.flush(); assertEquals("zwei", b.text(h2.sha)); b.base("m", "k", null); b.flush(); assertNull(b.text(h2.sha))
        val unused = b.put("liegt noch"); b.flush(); assertEquals("liegt noch", b.text(unused)); assertTrue(File(dir, "spielbuch").list()!!.isEmpty())
        assertTrue(lines.isEmpty())
    }

    @Test fun `verlorenes Buch, danach neu gebaut`() {
        val dir = folder.newFolder(); val a = store(dir); val other = store(folder.newFolder())
        val h = a.build("alt"); a.build("alt und mehr", h); a.flush(); val before = a.book.value
        File(dir, "spielbuch.json").writeText("{kaputt")
        val b = store(dir); assertNotEquals("Ein neuer Name, sonst sähe Neues aus wie längst bekannt", a.me, b.me); assertEquals(Spielbuch(), b.book.value); assertTrue(File(dir, "spielbuch.json.defekt").exists())
        val new = b.build("neu"); other.change { merge(it, before) }; other.change { merge(it, b.book.value) }
        assertEquals("Beides ist noch da", 2, other.book.value.shelf("m", "k").heads.size); assertTrue(other.book.value.shelf("m", "k").heads.any { it.sha == new.sha })
        assertFalse("Im Protokoll steht kein Inhalt", lines.any { "alt" in it || "neu" in it })
    }

    @Test fun `ein fehlender oder kaputter Text steht nicht mehr im Buch`() {
        val dir = folder.newFolder(); val a = store(dir); val h = a.build("eins"); a.flush(); val text = File(dir, "spielbuch/${h.sha}.txt")
        text.writeText("angenagt"); assertNull(a.text(h.sha)); assertEquals(Shelf(), a.book.value.shelf("m", "k")); assertEquals("Der Ausgangspunkt bleibt", h, a.base("m", "k"))
        val b = store(folder.newFolder()); val i = b.build("zwei"); b.flush(); assertNotNull(b.text(i.sha))
        a.take(b.book.value, mapOf(i.sha to "zwei".toByteArray())); a.flush(); File(dir, "spielbuch/${i.sha}.txt").delete()
        assertEquals(Shelf(), store(dir).book.value.shelf("m", "k"))
        // Nie ein Stand ohne Text, und keine Datei ausserhalb des Ordners
        a.change { Spielbuch() }; a.take(b.book.value, emptyMap()); assertEquals(Shelf(), a.book.value.shelf("m", "k"))
        a.take(kids(KidBook(saves = mapOf("k" to Shelf(listOf(h.copy(sha = "../spielbuch")))))), emptyMap()); assertEquals(Shelf(), a.book.value.shelf("m", "k")); assertNull(a.text("../spielbuch"))
    }

    @Test fun `voller Speicher verliert nichts`() {
        val dir = folder.newFolder(); val a = store(dir); a.flush(); File(dir, "spielbuch").run { delete(); writeText("im Weg") }
        val h = a.build("eins"); a.flush(); assertEquals("eins", a.text(h.sha)); assertFalse("Das Buch nennt nie einen Text, der noch fehlt", h.sha in File(dir, "spielbuch.json").readText())
        File(dir, "spielbuch").delete(); a.flush(); assertEquals("eins", store(dir).text(h.sha))
    }

    @Test fun `zu gross geht nicht hinaus`() {
        val a = store(folder.newFolder()); val big = "ä".repeat(SpielbuchStore.MOST / 2 + 1); assertFalse(a.fits(big)); assertTrue(a.fits("ä".repeat(SpielbuchStore.MOST / 2)))
        val h = a.build(big); assertEquals(1, a.book.value.shelf("m", "k").heads.size); assertEquals("Hier bleibt er", big, a.text(h.sha)); assertEquals(Spielbuch(), a.shared())
    }

    @Test fun `nur was noch gebraucht wird, geht hinueber`() {
        val a = Shelf().build(null, "a", "s1"); val b = a.build(a.heads.single(), "b", "s2"); fun book(s: Shelf) = kids(KidBook(saves = mapOf("k" to s)))
        assertEquals(listOf("s2"), missing(book(a), book(b))); assertEquals("Überholtes nicht", emptyList<String>(), missing(book(b), book(a))); assertEquals(setOf("s2"), merge(book(a), book(b)).texts())
    }

    // ---- Profile ----

    @Test fun `geht mit den Profilen mit`() {
        val scope = CoroutineScope(Dispatchers.Unconfined); val user = UserStore(folder.newFolder(), scope); val adult = user.active.id; val mia = user.addProfile("Mia", 1, child = true); val ben = user.addProfile("Ben", 2, child = true)
        val dir = folder.newFolder(); val s = store(dir).also { it.follow(user, scope) }; val sha = s.put("x")
        for (k in listOf(mia, ben)) s.change { b -> b.shelf(k, "k") { it.built(null, s.me, 5, sha, "", 1, "") }.kid(k) { it.copy(limit = Timed(30, 9), used = mapOf(s.me to Used(1, 1, 1), "anderes" to Used(1, 1, 1))) } }
        s.base(mia, "k", s.book.value.shelf(mia, "k").heads.single())
        // Woanders gelöscht, hier noch offen: Bis zum Wechsel bleibt alles da, hinaus geht es nicht mehr.
        user.lead("k"); user.activate(mia); user.merge(user.family.value.shared().let { f -> f.copy(profiles = f.profiles.filter { it.id != mia }, removed = mapOf(mia to System.currentTimeMillis())) })
        assertEquals(1, s.book.value.shelf(mia, "k").heads.size); assertFalse(mia in s.shared().kids)
        // Und was ein anderes Gerät noch davon hat, kommt nicht zurück.
        s.take(Spielbuch(mapOf(mia to KidBook(limit = Timed(99, 99)))), emptyMap()); assertEquals(30, s.book.value.kid(mia).limit!!.value)
        // Beim Beenden bekommt das offene Profil eine neue Kennung. Die Stände gehen mit, die Spielzeit der anderen geht.
        user.unlink(); s.alone(); val new = user.active.id; assertNotEquals(mia, new)
        assertEquals(1, s.book.value.shelf(new, "k").heads.size); assertNotNull(s.base(new, "k")); assertNull(s.base(mia, "k")); assertEquals(setOf(s.me), s.book.value.kid(new).used.keys)
        user.activate(adult); user.removeProfile(ben); assertFalse(ben in s.book.value.kids); assertTrue(new in s.book.value.kids)
        user.removeProfile(new); assertEquals(Spielbuch(), s.book.value); s.flush(); assertTrue(File(dir, "spielbuch").list()!!.isEmpty())
    }

    @Test fun `ein neues Geraet aendert nicht, was die Eltern eingestellt haben`() {
        val s = store(folder.newFolder()); val scope = CoroutineScope(Dispatchers.Unconfined); val user = UserStore(folder.newFolder(), scope); s.follow(user, scope); val mia = user.addProfile("Mia", 1, child = true); val solo = user.addProfile("Leo", 1, child = true)
        for (k in listOf(mia, solo)) s.change { it.kid(k) { KidBook(Timed(120, 500), stations = mapOf("p" to Timed(true, 500)), ten = Ten(500, 1)) } }
        s.guest(setOf(mia)); user.join("k", Shared(emptyList()), mapOf(mia to "m"))
        val all = merge(s.book.value, kids(KidBook(Timed(30, 1))))
        assertEquals(30, all.kid("m").limit!!.value); assertEquals("Was dort niemand entschieden hat, bleibt", true, all.kid("m").stations.getValue("p").value); assertNull(all.kid("m").ten); assertEquals(120, all.kid(solo).limit!!.value)
    }
}
