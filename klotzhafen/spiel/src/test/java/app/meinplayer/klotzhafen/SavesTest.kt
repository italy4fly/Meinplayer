package app.meinplayer.klotzhafen

import app.meinplayer.spiel.Key
import app.meinplayer.spiel.NOTHING_YET
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Die Kiste mit den weggeräumten Städten und was für MeinPlayer als „gebaut“ zählt. */
class SavesTest {
    private val shelf = FakeShelf(); private val ears = FakeEars()
    private fun play(tv: Boolean = false) = Play(shelf, ears, false, tv = tv).also { it.press(Tile.START) }
    private fun text() = write(shelf.load()!!)
    private fun core() = HarbourSaves.core(text())
    /** Ausschalten und wieder einschalten, mit allem, was dabei durch die Datei geht. */
    private fun again(): Play { val s = read(text())!!; shelf.states = s.states; shelf.away = s.away; return play() }
    private fun Play.fresh() { press(Top.MOON); press(Tile.NEW) }
    private fun Play.old() { press(Top.MOON); press(Tile.OLD) }
    /** Eine Stadt mit genau so vielen Steinen. */
    private fun Play.stones(n: Int) = repeat(n) { touch(3 + it % 6, 0) }
    private val Play.size get() = town.pieces.size

    @Test fun theOldTownComesBackAfterFortyNewBricksAndARestart() {
        shelf.states = listOf(VILLAGE); val p = play(); p.press(Top.MOON); assertFalse("Ohne alte Stadt gibt es auch keine Kachel", Tile.OLD in p.tiles); p.press(Tile.GO_ON)
        p.fresh(); repeat(40) { p.touch(it % COLS, 0) }; assertEquals(40, p.size); val new = p.town.pieces
        val q = again(); assertEquals(new, q.town.pieces); assertEquals(VILLAGE.pieces, q.old!!.pieces); val said = ears.said.size
        q.old(); assertEquals(Phase.BUILD, q.phase); assertEquals(VILLAGE.pieces, q.town.pieces); assertEquals("Ein Ton genügt", said + 1, ears.said.size); assertEquals("Weiterbauen, oder fertig für heute?", ears.said.last())
        assertFalse(q.undoable); q.old(); assertEquals("Noch einmal, und die neue ist wieder da", new, q.town.pieces); assertEquals(VILLAGE.pieces, again().old!!.pieces)
    }

    @Test fun theArrowStillTakesItBackAndNothingIsThereTwice() {
        shelf.states = listOf(VILLAGE); val p = play(); p.fresh(); assertEquals(1, shelf.away.size); p.undo(); assertEquals(VILLAGE.pieces, p.town.pieces); assertTrue(shelf.away.isEmpty())
        p.fresh(); p.fresh(); assertEquals("Eine leere Stadt kommt nicht in die Kiste", 1, shelf.away.size); p.old(); assertTrue(shelf.away.isEmpty()); assertNull(p.old)
    }

    /** Immer weiter tippen zeigt eine nach der anderen; wer dazwischen baut, fängt wieder bei der letzten an. */
    @Test fun everyTownInTheCrateCanBeReached() {
        val p = play(); for (n in 1..4) { p.stones(n); if (n < 4) p.fresh() }
        assertEquals(listOf(3, 2, 1, 4, 3), List(5) { p.old(); p.size }); assertEquals(listOf(1, 2, 4), shelf.away.map { it.pieces.size })
        p.touch(9, 0); assertEquals(4, p.size); p.old(); assertEquals("die zuletzt weggelegte", 4, p.size); assertEquals(4, (shelf.away + p.town).size)
    }

    @Test fun aFewBricksNeverPushOutABigTown() {
        shelf.states = listOf(VILLAGE); val p = play(); p.fresh(); repeat(9) { p.stones(1 + it % 3); p.fresh() }
        assertEquals(CRATE, shelf.away.size); assertTrue(shelf.away.any { it.pieces == VILLAGE.pieces }); assertEquals("Die eben weggeräumte ist immer dabei", 3, shelf.away.last().pieces.size)
    }

    @Test fun theRemoteFindsTheOldTown() {
        shelf.states = listOf(VILLAGE); val p = play(tv = true); p.fresh(); p.back(); assertEquals(Phase.MENU, p.phase); repeat(9) { p.key(Key.RIGHT) }; assertEquals(Tile.OLD, p.tiles[p.tileAt]); p.key(Key.OK); assertEquals(VILLAGE.pieces, p.town.pieces); assertEquals(Zone.FIELD, p.zone)
    }

    /** Eine ältere Fassung liest nur Zeilen und nimmt die letzte: Auch dort steht die richtige Stadt da. */
    @Test fun theLastLineIsAlwaysTheTownOfNow() {
        shelf.states = listOf(VILLAGE); val p = play(); p.fresh(); p.stones(2); val lines = text().split('\n'); assertTrue(lines[1].startsWith("weg:")); assertEquals(p.town.pieces, read(lines[0] + "\n" + lines.last())!!.town.pieces)
        assertEquals(1, read("klotzhafen 1\nweg:1,s,0,4\nweg:\nweg:kaputt")!!.away.size); assertTrue(read("klotzhafen 1\nweg:1,s,0,4")!!.town.pieces.isEmpty())
    }

    // --- Was zählt ---

    @Test fun onlyBuildingCounts() {
        val p = play(); assertEquals("", HarbourSaves.core(write(State(listOf(Town.EMPTY))))); assertNull(HarbourSaves.core("Unsinn")); assertNull(HarbourSaves.core(""))
        p.touch(4, 0); p.undo(); assertEquals("", core()); p.touch(4, 0); val one = core()!!; assertNotEquals("", one)
        // Hinschauen, Nacht, Farben, Wünsche, Kiro und ein neuer Start ändern nichts.
        p.press(Top.IDEA); p.press(Top.KIRO); p.choose(POT); p.paint(3); p.choose(TAKE); p.back(); p.press(Tile.DONE); p.press(Tile.WAKE); again().run { back(); press(Tile.GO_ON) }; assertEquals(one, core())
        val q = again(); q.touch(5, 0); assertNotEquals(one, core()); q.undo(); assertEquals("Zurückgenommen ist wieder dasselbe", one, core()); q.touch(5, 0); val two = core(); q.undo(); q.touch(5, 0); assertEquals("auch mit einer anderen Nummer", two, core())
        q.fresh(); assertNotEquals("Wegräumen zählt, sonst käme die alte Stadt von einem anderen Gerät zurück", "", core()); assertEquals("2 Teile im Hafen", HarbourSaves.line(write(State(listOf(q.old!!)))))
    }

    @Test fun parentsReadWhatIsInside() {
        assertEquals("${VILLAGE.pieces.size} Teile im Hafen, 1 alte Stadt", HarbourSaves.line(write(State(listOf(VILLAGE), listOf(VILLAGE.remove(1)))))); assertEquals("1 Teil im Hafen", HarbourSaves.line("klotzhafen 1\n1,s,0,4")); assertEquals(NOTHING_YET, HarbourSaves.line("klotzhafen 1\n")); assertEquals(NOTHING_YET, HarbourSaves.line("Unsinn"))
    }

    /** Zeichen für Zeichen wie von 4.7 gespeichert, mit drei Schritten für den Pfeil. */
    @Test fun aSaveOf47IsStillWhole() {
        val old = "klotzhafen 1\n\n1,s,0,4\n1,s,0,4;2,r,2,4\n1,s,0,4;3,w,1,4;2,r,2,4"; val s = read(old)!!; assertEquals(4, s.states.size); assertTrue(s.away.isEmpty()); assertEquals(old, write(s))
        assertEquals("s,0,4;w,1,4;r,2,4", HarbourSaves.core(old)); assertEquals("3 Teile im Hafen", HarbourSaves.line(old))
    }
}
