package app.meinplayer.inselretter

/**
 * Ein Einsatz.
 * @param say was am Anfang gesagt wird
 * @param best wer hier gut passt; gewählt wird frei, und der Hinweis hilft nur, wenn er gebraucht wird
 * @param times ob es die Mal-Kachel schon gibt
 */
class Mission(val isle: Isle, val say: String, val best: List<Helper>, val times: Boolean)

/** So viele Einsätze stehen auf einer Seekarte. */
const val PER_CHART = 6

private class Want(val beast: Beast, val wish: Wish, val n: Int)
private infix fun Beast.wants(w: Wish) = Want(this, w, 1)
private infix fun Want.times(n: Int) = Want(beast, wish, n)

/** a, b, c sind Tiere an Land, x, y, z dieselben im Wasser, 1, 2, 3 ihre Häuser. */
private fun Land.mission(say: String, best: List<Helper>, vararg wants: Want, picture: String): Mission {
    val flat = Isle.draw(this, picture).cells
    fun find(vararg keys: Char) = keys.map { flat.indexOf(it) }.firstOrNull { it >= 0 }
    val friends = wants.mapIndexed { i, w -> Friend(w.beast, find('a' + i, 'x' + i)!!, w.wish, w.n, find('1' + i) ?: -1) }
    return Mission(Isle(flat.map { if (it in 'a'..'c') '#' else if (it in 'x'..'z') '.' else if (it in '1'..'3') 'H' else it }.joinToString(""), friends, this), say, best, this == Land.ORCHARD || this == Land.MIST)
}

private val TAMO = listOf(Helper.OTTER); private val RUNA = listOf(Helper.BADGER); private val JORIN = listOf(Helper.IBEX); private val NELJA = listOf(Helper.OWL)

/** Alle Einsätze, je Gegend sechs. Auf jeder Karte kommt höchstens eine neue Sache dazu, und keiner ist verschlossen. */
val MISSIONS: List<Mission> = listOf(
    // --- Wieseninseln: Pfeile legen. Hier kommt jeder ans Ziel, egal wer fährt. ---
    Land.MEADOW.mission("Das Lamm möchte Besuch. Leg den Weg zu ihm.", RUNA, Beast.LAMB wants Wish.VISIT, picture = """
        ........
        ..####..
        ..S#a#..
        ..####..
        ........"""),
    Land.MEADOW.mission("Der Hase sitzt oben beim Baum. Fahr zu ihm.", JORIN, Beast.RABBIT wants Wish.VISIT, picture = """
        ....#T..
        ..T##a#.
        .S####..
        ..##T#..
        ........"""),
    Land.MEADOW.mission("Da steht ein Baum im Weg. Fahr aussen herum zum Ferkel.", RUNA, Beast.PIG wants Wish.VISIT, picture = """
        ...##...
        ..###T..
        .S#T#a#.
        ..####..
        ...##..."""),
    Land.MEADOW.mission("Der Igel wartet hinter der Brücke.", NELJA, Beast.HEDGEHOG wants Wish.VISIT, picture = """
        .##...#.
        .##..#a.
        .S#==##.
        .#T..##.
        ........"""),
    Land.MEADOW.mission("Fahr um den Teich zur Ente. Beide Wege sind gut.", JORIN, Beast.DUCK wants Wish.VISIT, picture = """
        ..T##...
        ..####..
        .S#..#a.
        ..####..
        ...##T.."""),
    Land.MEADOW.mission("Das Kätzchen möchte nach Hause. Hol es ab und bring es zu seinem Haus.", RUNA, Beast.KITTEN wants Wish.HOME, picture = """
        ..##T...
        .##a##..
        .S##T#..
        .####1#.
        ...##..."""),
    // --- Blaue Bucht: schwimmen, Fähre, etwas aufladen. ---
    Land.LAGOON.mission("Die Robbe ist auf der anderen Insel. Wer kann schwimmen?", TAMO, Beast.SEAL wants Wish.VISIT, picture = """
        ........
        .##..T#.
        .S#..#a.
        .#T..##.
        ........"""),
    Land.LAGOON.mission("Die Schildkröte schwimmt hinter den Steinen.", TAMO, Beast.TURTLE wants Wish.VISIT, picture = """
        .#...R..
        .##..R..
        .S#R...x
        .##.....
        .T....R."""),
    Land.LAGOON.mission("Hier fährt eine Fähre. Ein Pfeil genügt, und sie bringt dich hinüber.", NELJA, Beast.CALF wants Wish.VISIT, picture = """
        .T#...##
        .##...##
        .S#fff##
        .##...#a
        ......T."""),
    Land.LAGOON.mission("Der Ball vom Ferkel ist weggerollt. Lad ihn auf und bring ihn hin.", RUNA, Beast.PIG wants Wish.BALL, picture = """
        .T#.....
        .#O#.##.
        .S##==a.
        .###.#T.
        ........"""),
    Land.LAGOON.mission("Die Maus möchte nach Hause, auf die andere Seite. Die Fähre hilft.", JORIN, Beast.MOUSE wants Wish.HOME, picture = """
        .....#1.
        .a#T..#.
        .S##ff#.
        .###..T.
        ..#....."""),
    Land.LAGOON.mission("Zwei warten auf dich: die Ente im Wasser und der Frosch auf der kleinen Insel.", TAMO, Beast.DUCK wants Wish.VISIT, Beast.FROG wants Wish.VISIT, picture = """
        .#...R..
        .##.x...
        .S#.....
        .##..b#.
        .....#T."""),
    // --- Felseninseln: klettern, graben, kurbeln. ---
    Land.CLIFFS.mission("Zwischen euch sind Felsen. Wer kann klettern?", JORIN, Beast.LAMB wants Wish.VISIT, picture = """
        ..##RR..
        .##RR##.
        .S#R##a.
        .##RR##.
        ...RR..."""),
    Land.CLIFFS.mission("Hier sind Erdhügel. Wer kann graben?", RUNA, Beast.RABBIT wants Wish.VISIT, picture = """
        .##EE#..
        .##E##a.
        .S#E####
        .T#EE##.
        ...EE..."""),
    Land.CLIFFS.mission("Zuerst an der Kurbel drehen, dann kommt die Brücke herunter.", RUNA, Beast.FOX wants Wish.VISIT, picture = """
        .##.....
        .#K..##.
        .S#DD#a.
        .R##..R.
        ........"""),
    Land.CLIFFS.mission("Dem Kalb ist kalt. Bring ihm eine Decke.", JORIN, Beast.CALF wants Wish.BLANKET, picture = """
        .###....
        .B#R##..
        .S#RR#a.
        .##RR##.
        ...##..."""),
    Land.CLIFFS.mission("Die Maus möchte nach Hause. Über die Felsen oder durch die Erde, beides geht.", RUNA, Beast.MOUSE wants Wish.HOME, picture = """
        ..#RR#..
        .##EE#a.
        .S#RR##.
        .##RR#1.
        ...TT..."""),
    Land.CLIFFS.mission("Der Ball vom kleinen Fuchs liegt hinter den Hügeln.", RUNA, Beast.FOX wants Wish.BALL, picture = """
        .#EO....
        .S#E.##.
        .###==a.
        .##T.#R.
        ..R....."""),
    // --- Apfelinseln: zählen und die Mal-Kachel. ---
    Land.ORCHARD.mission("Das ist weit! Leg einen Pfeil und drück auf die drei Punkte. Dann gilt er mehrmals.", RUNA, Beast.HEDGEHOG wants Wish.VISIT, picture = """
        .##.T##.
        ###T####
        S######a
        ##T#####
        .##..T#."""),
    Land.ORCHARD.mission("Das Ferkel möchte einen Apfel.", NELJA, Beast.PIG wants Wish.APPLE, picture = """
        .##A#T..
        .######.
        .S##T#a.
        .######.
        ..##...."""),
    Land.ORCHARD.mission("Das Lamm möchte drei Äpfel.", JORIN, Beast.LAMB wants Wish.APPLE times 3, picture = """
        .##.T##.
        .#A=###.
        .S#.##a.
        .##.##T.
        .T#....."""),
    Land.ORCHARD.mission("Ein langer Weg über die Treppe. Der Hase möchte zwei Äpfel.", RUNA, Beast.RABBIT wants Wish.APPLE times 2, picture = """
        ......#a
        ....####
        ..###A#.
        .S##T#..
        .T#....."""),
    Land.ORCHARD.mission("Zwei Freunde haben Hunger. Jeder möchte zwei Äpfel.", RUNA, Beast.RABBIT wants Wish.APPLE times 2, Beast.HEDGEHOG wants Wish.APPLE times 2, picture = """
        .###A##.
        .#T####.
        .S###T#.
        .a####b.
        ..##...."""),
    Land.ORCHARD.mission("Zwei Äpfel für das Kalb. Und das Kätzchen möchte nach Hause.", JORIN, Beast.KITTEN wants Wish.HOME, Beast.CALF wants Wish.APPLE times 2, picture = """
        .A##.#1.
        .##T.##.
        .S##==a.
        .#b#.#T.
        ..#....."""),
    // --- Nebelinseln: Licht machen und zu zweit fahren. ---
    Land.MIST.mission("Hier ist es neblig. Wer hat eine Laterne?", NELJA, Beast.KITTEN wants Wish.VISIT, picture = """
        .##FF#T.
        .##FF#a.
        .S#FFT#.
        .T#FF##.
        ...FF..."""),
    Land.MIST.mission("Bald wird es Abend. Die Maus möchte drei Laternen.", JORIN, Beast.MOUSE wants Wish.LANTERN times 3, picture = """
        .L#..##.
        .##..#a.
        .S#ff##.
        .T#..##.
        ......T."""),
    Land.MIST.mission("Heute fahren zwei. Zuerst gräbt Runa, dann klettert Jorin.", listOf(Helper.BADGER, Helper.IBEX), Beast.LAMB wants Wish.VISIT, picture = """
        .#TE##R#
        .S#E##Ra
        .Z#E##R#
        .##E#TR#
        ...E...."""),
    Land.MIST.mission("Tamo dreht drüben an der Kurbel. Dann fährt Runa über die Brücke.", listOf(Helper.OTTER, Helper.BADGER), Beast.FOX wants Wish.VISIT, picture = """
        .#..K...
        .S#..#EE
        .Z#DD#Ea
        .##..#EE
        .T......"""),
    Land.MIST.mission("Jeder hilft einem Tier. Nelja fährt durch den Nebel, Tamo durchs Wasser.", listOf(Helper.OWL, Helper.OTTER), Beast.RABBIT wants Wish.VISIT, Beast.SEAL wants Wish.VISIT, picture = """
        .##FFF..
        .S#FaF..
        .Z#.R...
        .##....y
        ........"""),
    Land.MIST.mission("Alle feiern das Laternenfest. Nelja macht den Weg frei, dann bringt Jorin drei Laternen.", listOf(Helper.OWL, Helper.IBEX), Beast.HEDGEHOG wants Wish.LANTERN times 3, Beast.FOX wants Wish.VISIT, picture = """
        .T#FR#T.
        .SLFR##.
        .Z#FR#a.
        .##FR#b.
        ...F...."""),
)
