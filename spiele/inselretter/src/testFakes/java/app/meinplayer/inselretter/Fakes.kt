package app.meinplayer.inselretter

class FakeShelf(var state: State? = null) : Shelf {
    val flags = HashMap<String, Boolean>()
    override fun load() = state
    override fun save(state: State) { this.state = read(write(state)) }
    override fun flag(name: String, start: Boolean) = flags[name] ?: start
    override fun flag(name: String, start: Boolean, now: Boolean) { flags[name] = now }
}

class FakeEars : Ears {
    val tones = ArrayList<Tone>(); val said = ArrayList<String>(); var motor = -1
    override fun play(tone: Tone) { tones += tone }
    override fun loop(which: Int) { motor = which }
    override fun say(text: String) { said += text }
    override fun quiet() = Unit
}

/** Einige eigene Inseln und schon viele geholfene Tiere, für Bilder und Tests. */
val OWN = listOf(
    Own(1, Isle.draw(Land.MEADOW, """
        .##..T#.
        .S#==##.
        .##..#H.
        .T#..##.
        ........""", Friend(Beast.KITTEN, cell(5, 3), Wish.HOME, 1, cell(6, 2)))),
    Own(2, Isle.draw(Land.LAGOON, """
        ..R.....
        .S##..##
        .#A#==##
        .###..T#
        ....R...""", Friend(Beast.PIG, cell(7, 1), Wish.APPLE, 3), Friend(Beast.DUCK, cell(0, 0)))),
    Own(3, Isle.draw(Land.MIST, """
        .##FF##.
        .S#FF##.
        .#T##T#.
        .##EE##.
        ...EE...""", Friend(Beast.FOX, cell(6, 1)))),
)
val FULL get() = State(World(OWN, emptyList(), (0..13).toList(), START_PAINTS), Desk(Page.HOME, 0, 2), null)
