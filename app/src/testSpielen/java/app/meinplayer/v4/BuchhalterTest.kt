package app.meinplayer.v4

import app.meinplayer.data.SpielbuchStore
import app.meinplayer.data.merge
import app.meinplayer.data.shelf
import app.meinplayer.data.texts
import app.meinplayer.spiel.SaveKind
import app.meinplayer.spielen.Buchhalter
import app.meinplayer.spielen.choices
import app.meinplayer.spielen.kept
import app.meinplayer.spielen.newer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/** Spielstände auf mehreren Geräten: Was auch geschieht, nichts Gebautes geht verloren. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class BuchhalterTest {
    @get:Rule val folder = TemporaryFolder()

    /** Ein Stand ist „!Gebautes|Seite“. Alles andere ist unlesbar. */
    private class Blocks(override val form: Int = 1) : SaveKind {
        override fun core(text: String) = if (text.startsWith("!")) text.drop(1).substringBefore("|") else null
        override fun line(text: String) = "${core(text)!!.length} Teile"
    }
    private var clock = 1_800_000_000_000L

    /** @param form Fassung des Spiels auf diesem Gerät */
    private inner class Device(val name: String, form: Int = 1) {
        val dir = File(folder.root, name).apply { mkdirs() }; val saves = File(dir, "spielen"); var kids = setOf("a", "b")
        var store = SpielbuchStore(dir) { }; val open = HashSet<String>(); val closed = ArrayList<String>()
        val kinds = mapOf("hafen" to Blocks(form), "kino" to Blocks(form))
        private fun new() = Buchhalter(saves, store, kinds, "Tablet $name", { kids }, { it in open }, { closed += it }, { clock })
        var keeper = new()
        fun restart() { store.flush(); store = SpielbuchStore(dir) { }; keeper = new() }
        fun file(kid: String = "a", game: String = "hafen") = File(saves, "$game-$kid.txt")
        /** Das Kind baut, und das Spiel sichert. */
        fun build(text: String, kid: String = "a", game: String = "hafen") { saves.mkdirs(); clock += 60_000; file(kid, game).writeText(text); file(kid, game).setLastModified(clock) }
        val now get() = file().readText()
        val shelf get() = store.book.value.shelf("a", "hafen")
        fun lines() = shelf.heads.map { store.text(it.sha) }.toSet()
    }
    private fun sync(vararg all: Device) {
        all.forEach { it.keeper.tidy() }
        repeat(2) {
            val b = all.map { it.store.book.value }.reduce(::merge); val texts = b.texts().associateWith { sha -> all.firstNotNullOfOrNull { it.store.text(sha) }!! }
            all.forEach { d -> texts.values.forEach(d.store::put); d.store.change { merge(it, b) }; d.keeper.tidy() }
        }
    }

    @Test fun theTownGoesAlong() {
        val tv = Device("tv"); val tab = Device("tab"); tv.build("!haus|1"); sync(tv, tab); assertEquals("!haus|1", tab.now)
        tab.build("!haus,kran|2"); sync(tv, tab); assertEquals("!haus,kran|2", tv.now); assertEquals(1, tv.shelf.heads.size); assertEquals("Tablet tab", tv.shelf.heads[0].by); assertEquals("9 Teile", tv.shelf.heads[0].line)
        assertFalse("Das andere Kind hat nichts davon", tv.file("b").exists()); val b = tv.store.book.value; repeat(3) { sync(tv, tab) }; assertEquals("Dann ist Ruhe", b, tv.store.book.value)
    }

    @Test fun openingAloneIsNoChange() {
        val tv = Device("tv"); val tab = Device("tab"); tv.build("!|1"); sync(tv, tab); assertTrue(tv.shelf.heads.isEmpty()); assertFalse(tab.file().exists())
        tab.build("!haus|1"); sync(tv, tab); assertEquals("Wer noch nichts hat, bekommt den Stand", "!haus|1", tv.now)
        val b = tv.store.book.value; tv.build("!haus|7"); sync(tv, tab); assertEquals("Nur umgeschaut", b, tv.store.book.value); assertEquals("!haus|7", tv.now); assertEquals("!haus|1", tab.now)
        // Alles weggeräumt ist aber sehr wohl eine Änderung.
        tv.build("!|1"); sync(tv, tab); assertEquals("!|1", tab.now)
    }

    /** Ohne WLAN auf beiden gebaut: Jedes Gerät bleibt bei seinem Stand, bis die Eltern wählen. */
    @Test fun bothOfflineLeavesBothAndEachGoesOnWithItsOwn() {
        val tv = Device("tv"); val tab = Device("tab"); tv.build("!haus|1"); sync(tv, tab); tv.build("!haus,kran|1"); tab.build("!haus,boot|1"); sync(tv, tab)
        assertEquals(setOf("!haus,kran|1", "!haus,boot|1"), tv.lines()); assertEquals("!haus,kran|1", tv.now); assertEquals("!haus,boot|1", tab.now)
        tab.build("!haus,boot,see|1"); sync(tv, tab); assertEquals(2, tv.shelf.heads.size); assertEquals("!haus,kran|1", tv.now)
        val c = tv.store.book.value.choices(listOf("a", "b"), listOf("kino", "hafen"), tv.kinds).single(); assertEquals("a", c.kid); assertEquals("Der jüngste zuerst", "Tablet tab", c.cards[0].device)
        tv.keeper.choose("a", "hafen", c.cards[0].id); assertEquals("!haus,boot,see|1", tv.now); sync(tv, tab); assertEquals("!haus,boot,see|1", tab.now); assertEquals(1, tab.shelf.heads.size)
        val kept = tab.store.book.value.kept(listOf("a"), listOf("hafen"), tab.kinds).single().cards.single(); assertEquals("Tablet tv", kept.device)
        tab.keeper.fetchBack("a", "hafen", kept.id); sync(tv, tab); assertEquals("!haus,kran|1", tv.now); assertEquals("!haus,kran|1", tab.now); val other = tv.shelf.aside.single()
        tv.keeper.drop("a", "hafen", other.id); sync(tv, tab); assertTrue(tab.shelf.aside.isEmpty()); assertEquals("!haus,kran|1", tab.now)
    }

    @Test fun threeDevicesThreeTowns() {
        val all = listOf("tv", "tab", "fon").map(::Device).toTypedArray(); all.forEach { it.build("!${it.name}|1") }; sync(*all); assertEquals(3, all[0].shelf.heads.size); all.forEach { assertEquals("!${it.name}|1", it.now) }
        all[2].keeper.choose("a", "hafen", all[2].shelf.heads.first { it.by == "Tablet tab" }.id); sync(*all); all.forEach { assertEquals("!tab|1", it.now); assertEquals(2, it.shelf.aside.size) }
    }

    /** Zweimal dasselbe gebaut: Danach fragt niemand. */
    @Test fun theSameTwiceIsOne() {
        val tv = Device("tv"); val tab = Device("tab"); tv.build("!haus|1"); tab.build("!haus|9"); sync(tv, tab); assertEquals(1, tv.shelf.heads.size); assertEquals(tv.store.book.value, tab.store.book.value); assertEquals("Die Seite bleibt", "!haus|1", tv.now); assertEquals("!haus|9", tab.now)
        tv.build("!haus,kran|1"); sync(tv, tab); assertEquals("!haus,kran|1", tab.now); assertEquals(1, tab.shelf.heads.size)
    }

    /** Solange das Spiel offen ist, ersetzt niemand seine Datei. Was darin noch entsteht, wird ein eigener Stand. */
    @Test fun aTownArrivesDuringAGame() {
        val tv = Device("tv"); val tab = Device("tab"); tv.build("!haus|1"); sync(tv, tab); tv.open += "hafen"; tab.build("!haus,boot|1"); sync(tv, tab); assertEquals("!haus|1", tv.now); assertTrue("Im Hintergrund soll es schliessen", "hafen" in tv.closed)
        tv.build("!haus,kran|1"); tv.open.clear(); sync(tv, tab); assertEquals("!haus,kran|1", tv.now); assertEquals("!haus,boot|1", tab.now); assertEquals(2, tv.shelf.heads.size)
        // Ohne eigenes Bauen kommt der andere Stand, sobald es zu ist.
        val fon = Device("fon"); fon.build("!x|1", game = "kino"); sync(fon, tv); fon.open += "kino"; tv.build("!x,y|1", game = "kino"); sync(tv, fon); assertEquals("!x|1", fon.file(game = "kino").readText()); fon.open.clear(); fon.keeper.tidy("a", "kino"); assertEquals("!x,y|1", fon.file(game = "kino").readText())
    }

    /** Abgeschossen, bevor etwas abgelegt war: Beim nächsten Start kommt es ins Spielbuch. */
    @Test fun theAppIsKilledDuringAGame() {
        val tv = Device("tv"); val tab = Device("tab"); tv.build("!haus|1"); sync(tv, tab); tv.build("!haus,kran|1"); tv.restart(); assertFalse(tv.keeper.settled("a", "hafen")); sync(tv, tab); assertEquals("!haus,kran|1", tab.now); assertTrue(tv.keeper.settled("a", "hafen")); assertTrue(tv.keeper.settled("b", "kino"))
        // Abgeschossen genau zwischen Datei und Vermerk: zweimal derselbe Inhalt, und niemand muss wählen.
        tab.build("!haus,kran,see|1"); tab.keeper.tidy(); val head = tab.shelf.heads.single(); tv.store.put("!haus,kran,see|1"); tv.store.change { merge(it, tab.store.book.value) }; assertEquals(1, tv.shelf.heads.size)
        tv.build(tab.store.text(head.sha)!!); tv.restart(); sync(tv, tab); assertEquals(1, tv.shelf.heads.size); assertEquals("!haus,kran,see|1", tv.now)
    }

    @Test fun aBrokenFileComesBack() {
        val tv = Device("tv"); tv.build("!haus,kran|1"); tv.keeper.tidy(); tv.build("Unsinn"); tv.restart(); assertFalse(tv.keeper.settled("a", "hafen")); tv.keeper.tidy("a", "hafen"); assertEquals("!haus,kran|1", tv.now); assertEquals(1, tv.shelf.heads.size)
        assertEquals("Vielleicht lässt sie sich noch retten", "Unsinn", File(tv.saves, "hafen-a.txt.kaputt").readText())
        tv.file().delete(); tv.keeper.tidy(); assertEquals("Auch ganz weg", "!haus,kran|1", tv.now)
        tv.open += "hafen"; tv.build(""); tv.keeper.tidy(); assertEquals("Nie unter dem Spiel weg", "", tv.now); tv.open.clear(); tv.keeper.tidy(); assertEquals("!haus,kran|1", tv.now)
        // Ohne abgelegten Stand bleibt sie, wie sie ist.
        tv.build("kaputt", "b"); tv.keeper.tidy(); assertEquals("kaputt", tv.file("b").readText()); assertTrue(tv.store.book.value.shelf("b", "hafen").heads.isEmpty())
    }

    /** Ein Stand aus einer neueren Fassung wird weitergegeben, aber nie geöffnet. */
    @Test fun aNewerFormIsNeverOpened() {
        val old = Device("alt"); val new = Device("neu", form = 2); old.build("!haus|1"); sync(old, new); new.build("!haus,rakete|1"); sync(old, new)
        assertEquals("!haus|1", old.now); assertEquals(listOf("a" to "hafen"), old.store.book.value.newer(listOf("a", "b"), old.kinds)); assertTrue(new.store.book.value.newer(listOf("a"), new.kinds).isEmpty())
        old.build("!haus,kran|1"); sync(old, new); assertEquals("!haus,kran|1", old.now); assertEquals("!haus,rakete|1", new.now); val cards = old.store.book.value.choices(listOf("a"), listOf("hafen"), old.kinds).single().cards; assertEquals(listOf(false, true), cards.sortedBy { it.at }.reversed().map { it.tooNew })
        val fresh = Device("frisch"); sync(fresh, new); assertEquals("Der neuste, den es lesen kann", "!haus,kran|1", fresh.now)
    }

    @Test fun tooBigStaysHereAndIsNeverOverwritten() {
        val tv = Device("tv"); val tab = Device("tab"); tv.build("!haus|1"); sync(tv, tab); val big = "!" + "x".repeat(3_000_000); assertFalse(tv.store.fits(big)); tv.build(big); tab.build("!haus,boot|1"); sync(tv, tab)
        assertEquals(big, tv.now); assertEquals(setOf("a" to "hafen"), tv.keeper.big.value); tv.build("!haus,kran|1"); sync(tv, tab); assertTrue(tv.keeper.big.value.isEmpty()); assertEquals("!haus,kran|1", tv.now); assertEquals(2, tab.shelf.heads.size)
    }

    /** Beim Koppeln wird aus zwei Profilen dasselbe Kind. Vor 4.8 verschwand dabei der eine Stand. */
    @Test fun twoTownsMeetWhenRenaming() {
        val tv = Device("tv"); tv.build("!alt|1", "a"); tv.build("!neu|1", "b"); tv.build("!nur|1", "a", "kino"); File(tv.saves, "hafen-a.txt.kaputt").writeText("x")
        val user = { ids: Map<String, String> -> tv.store.change { b -> b.kids.entries.fold(app.meinplayer.data.Spielbuch()) { all, (id, k) -> merge(all, app.meinplayer.data.Spielbuch(mapOf((ids[id] ?: id) to k))) } } }
        val ids = mapOf("a" to "b"); tv.keeper.rename(ids) { user(ids) }; tv.kids = setOf("b"); tv.keeper.tidy()
        val heads = tv.store.book.value.shelf("b", "hafen").heads; assertEquals(setOf("!alt|1", "!neu|1"), heads.map { tv.store.text(it.sha) }.toSet()); assertEquals("Hier geht der eigene weiter", "!neu|1", tv.file("b").readText()); assertFalse(tv.file("a").exists())
        assertEquals("!nur|1", tv.file("b", "kino").readText()); assertEquals(1, tv.store.book.value.shelf("b", "kino").heads.size); assertTrue(File(tv.saves, "hafen-b.txt.kaputt").exists())
        tv.keeper.choose("b", "hafen", heads.first { tv.store.text(it.sha) == "!alt|1" }.id); assertEquals("!alt|1", tv.file("b").readText())
        tv.keeper.forget("b"); assertTrue(tv.saves.listFiles()!!.isEmpty())
    }
    /** Jeder der beiden Stände war schon für sich abgelegt, der eine lange nach dem anderen. */
    @Test fun twoFiledTownsMeetWhenRenaming() {
        val tv = Device("tv"); tv.build("!alt|1", "a"); tv.keeper.tidy(); tv.build("!neu|1", "b"); tv.keeper.tidy(); tv.move("a", "b"); tv.keeper.tidy()
        assertEquals(setOf("!alt|1", "!neu|1"), tv.store.book.value.shelf("b", "hafen").heads.map { tv.store.text(it.sha) }.toSet()); assertEquals("!neu|1", tv.file("b").readText())
    }
    /** Profil gelöscht, neu angelegt, ein Stein gebaut und wieder verbunden: Die alte Stadt auf dem Fernseher bleibt. */
    @Test fun aTownBuiltAnewDoesNotSwallowTheOldOne() {
        val tv = Device("tv"); val tab = Device("tab"); tab.build("!haus,kran,see|1"); sync(tv, tab); assertEquals("!haus,kran,see|1", tv.now)
        tab.keeper.forget("a"); tab.store.change { app.meinplayer.data.Spielbuch() }; tab.store.base("a", "hafen", null); tab.build("!stein|1", "b"); tab.keeper.tidy(); tab.move("b", "a"); sync(tv, tab)
        assertEquals("!haus,kran,see|1", tv.now); assertEquals("!stein|1", tab.now); for (d in listOf(tv, tab)) assertEquals(setOf("!haus,kran,see|1", "!stein|1"), d.lines())
    }
    private fun Device.move(old: String, new: String) { val ids = mapOf(old to new); keeper.rename(ids) { store.change { b -> b.kids.entries.fold(app.meinplayer.data.Spielbuch()) { all, (id, k) -> merge(all, app.meinplayer.data.Spielbuch(mapOf((ids[id] ?: id) to k))) } } } }

    /** Nach dem Update liegt auf jedem Gerät eine Datei, die noch nie im Spielbuch stand. Was zuletzt gespielt wurde, sagt sie selbst und nicht der Tag des Updates. */
    @Test fun anOldFileKeepsItsDay() {
        val day = 24 * 3_600_000L; val tab = Device("tab"); val tv = Device("tv"); tab.build("!stein|1"); val november = clock; clock += 60 * day; tv.build("!haus,kran|1"); val yesterday = clock; clock += day
        // Das Tablet mit dem alten Stand bekommt das Update zuletzt.
        tv.keeper.tidy(); clock += 3_600_000; tab.keeper.tidy(); val fresh = Device("neu"); sync(tv, tab, fresh)
        val cards = tv.store.book.value.choices(listOf("a"), listOf("hafen"), tv.kinds).single().cards; assertEquals(listOf("Tablet tv" to yesterday, "Tablet tab" to november), cards.map { it.device to it.at })
        assertEquals("Wer noch nichts hat, bekommt den wirklich jüngeren", "!haus,kran|1", fresh.now)
        // Eine Uhr, die einmal vorging, oder gar keine Zeit: dann gilt jetzt.
        for ((n, wrong) in listOf(clock + 99 * day, 0L).withIndex()) { val d = Device("falsch$n"); d.build("!x|1"); val now = clock; d.file().setLastModified(if (n == 0) wrong + now else 0); d.keeper.tidy(); assertEquals(now, d.shelf.heads.single().at) }
    }

    /** „Alles zurücksetzen“ gilt auf allen Geräten. Der bisherige Stand liegt danach bei den aufgehobenen. */
    @Test fun startingOverKeepsTheOldOne() {
        val tv = Device("tv"); val tab = Device("tab"); tv.build("!haus|1"); sync(tv, tab); tv.build("!haus,kran|1"); sync(tv, tab); tab.build("!|1"); sync(tv, tab); assertEquals("!|1", tv.now)
        for (d in listOf(tv, tab)) { assertEquals(1, d.shelf.heads.size); assertEquals(listOf("!haus,kran|1"), d.shelf.aside.map { d.store.text(it.sha) }) }; val b = tv.store.book.value; repeat(3) { sync(tv, tab) }; assertEquals(b, tv.store.book.value)
        tv.keeper.fetchBack("a", "hafen", tv.shelf.aside.single().id); sync(tv, tab); assertEquals("!haus,kran|1", tv.now); assertEquals("!haus,kran|1", tab.now)
        // Wer bloss weiterbaut, hebt nichts auf.
        val n = tab.shelf.aside.size; tab.build("!haus|1"); sync(tv, tab); assertEquals(n, tv.shelf.aside.size)
    }

    /** Die Eltern lesen noch die Rückfrage, da baut das Kind am selben Stand weiter: Die Wahl gilt trotzdem. */
    @Test fun choosingWhileTheChildBuildsOn() {
        val tv = Device("tv"); val tab = Device("tab"); val fon = Device("fon"); tv.build("!tv|1"); tab.build("!tab|1"); sync(tv, tab, fon); val cards = fon.store.book.value.choices(listOf("a"), listOf("hafen"), fon.kinds).single().cards; val card = cards.first { it.device == "Tablet tab" }
        tab.open += "hafen"; repeat(3) { tab.build("!tab,$it|1"); sync(tab, fon) }; assertTrue(fon.shelf.heads.none { it.id == card.id }); assertTrue(fon.keeper.choose("a", "hafen", card.id, card.vv)); tab.open.clear(); sync(tv, tab, fon)
        for (d in listOf(tv, tab, fon)) { assertEquals("!tab,2|1", d.now); assertEquals(1, d.shelf.heads.size) }; assertEquals(listOf("!tv|1"), tv.shelf.aside.map { tv.store.text(it.sha) })
        val b = fon.store.book.value; assertFalse("Hier gibt es nichts mehr zu wählen", fon.keeper.choose("a", "hafen", card.id, card.vv)); assertEquals(b, fon.store.book.value)
    }
    /** Was das Kind seit dem letzten Abgleich gebaut hat, kennt das Gerät der Eltern noch gar nicht. Die Wahl gilt trotzdem dafür, auch wenn es einfach weiterbaut. */
    @Test fun choosingWhatIsStillBeingBuilt() {
        val tv = Device("tv"); val tab = Device("tab"); val fon = Device("fon"); tv.build("!tv|1"); tab.build("!tab|1"); sync(tv, tab, fon); val card = fon.store.book.value.choices(listOf("a"), listOf("hafen"), fon.kinds).single().cards.first { it.device == "Tablet tab" }
        tab.open += "hafen"; tab.build("!tab,neu|1"); assertTrue(fon.keeper.choose("a", "hafen", card.id, card.vv)); sync(tv, tab, fon)
        fun one(what: String) { for (d in listOf(tv, tab, fon)) { assertEquals(setOf(what), d.lines()); assertEquals(what, d.now) }; assertEquals(listOf("!tv|1"), fon.shelf.aside.map { fon.store.text(it.sha) }) }
        one("!tab,neu|1"); assertTrue("Das Spiel bleibt offen", tab.closed.isEmpty())
        // Das Kind baut ohne Pause weiter.
        tab.build("!tab,neu,mehr|1"); sync(tv, fon); tab.build("!tab,neu,mehr,see|1"); sync(tab, tv); sync(tab, tv, fon); one("!tab,neu,mehr,see|1"); val b = fon.store.book.value; repeat(3) { sync(tv, tab, fon) }; assertEquals("Dann ist Ruhe", b, fon.store.book.value)
    }
    /** Wer nicht an dem gewählten weiterbaut, dessen Stand steht weiter zur Wahl. */
    @Test fun choosingDecidesOnlyForTheChosen() {
        val tv = Device("tv"); val tab = Device("tab"); val fon = Device("fon"); tv.build("!tv|1"); tab.build("!tab|1"); sync(tv, tab, fon); val card = fon.store.book.value.choices(listOf("a"), listOf("hafen"), fon.kinds).single().cards.first { it.device == "Tablet tab" }
        tv.build("!tv,neu|1"); tab.build("!tab,neu|1"); fon.keeper.choose("a", "hafen", card.id, card.vv); sync(tv, tab, fon); for (d in listOf(tv, tab, fon)) assertEquals(setOf("!tv,neu|1", "!tab,neu|1"), d.lines()); assertEquals("!tv,neu|1", tv.now); assertEquals("!tab,neu|1", tab.now)
        // Am gewählten wurde an zwei Orten getrennt weitergebaut: Beides bleibt.
        fon.keeper.choose("a", "hafen", fon.shelf.heads.first { it.by == "Tablet tab" }.id); sync(tv, fon); tv.build("!tab,neu,tv|1"); tab.build("!tab,neu,see|1"); sync(tv, fon); sync(tv, tab, fon); for (d in listOf(tv, tab, fon)) assertEquals(setOf("!tab,neu,tv|1", "!tab,neu,see|1"), d.lines())
    }
    /** Was nicht ins Spielbuch passt, bleibt wenigstens als Datei liegen. */
    @Test fun aSecondTownTooBigForTheBookIsKept() {
        val tv = Device("tv"); tv.build("!" + "x".repeat(3_000_000), "a"); tv.build("!neu|1", "b"); tv.keeper.rename(mapOf("a" to "b")) { }; assertEquals("!neu|1", tv.file("b").readText()); assertEquals(1, tv.saves.listFiles()!!.count { ".zweiter" in it.name })
    }

    /** Ein beschädigtes Spielbuch nimmt keinen Stand mit. */
    @Test fun aLostBookIsRebuiltFromTheFiles() {
        val tv = Device("tv"); val tab = Device("tab"); tv.build("!haus|1"); sync(tv, tab); tv.store.flush(); File(tv.dir, "spielbuch.json").writeText("Unsinn"); tv.restart(); sync(tv, tab)
        assertEquals("!haus|1", tv.now); assertEquals(1, tv.shelf.heads.size); tv.build("!haus,kran|1"); sync(tv, tab); assertEquals("!haus,kran|1", tab.now); assertNull(tab.store.book.value.kids["b"])
    }
}
