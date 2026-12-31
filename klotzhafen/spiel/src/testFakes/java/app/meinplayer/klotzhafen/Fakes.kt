package app.meinplayer.klotzhafen

class FakeShelf(var states: List<Town>? = null, var away: List<Town> = emptyList()) : Shelf {
    val flags = HashMap<String, Boolean>()
    override fun load() = states?.let { State(it, away) }
    override fun save(state: State) { states = state.states; away = state.away }
    override fun flag(name: String, start: Boolean) = flags[name] ?: start
    override fun flag(name: String, start: Boolean, now: Boolean) { flags[name] = now }
}

class FakeEars : Ears {
    val tones = ArrayList<Tone>(); val said = ArrayList<String>(); var sea = false
    override fun play(tone: Tone) { tones += tone }
    override fun waves(on: Boolean) { sea = on }
    override fun say(text: String) { said += text }
    override fun quiet() = Unit
}

/** Baut wie von Hand: Art, Farbe, Spalte. */
fun build(vararg steps: Triple<Kind, Int, Int>): Town = steps.foldIndexed(Town.EMPTY) { i, t, (k, c, x) -> t.place(i + 1, k, c, x)!! }
infix fun Kind.at(where: Pair<Int, Int>) = Triple(this, where.first, where.second)

/** Eine kleine fertige Stadt für Bilder. */
val VILLAGE get() = build(
    Kind.TOWER at (0 to 0), Kind.TOWER at (0 to 0), Kind.TOWER at (0 to 0), Kind.LAMP at (4 to 2),
    Kind.STONE at (1 to 3), Kind.WINDOW at (1 to 3), Kind.ROOF at (0 to 3), Kind.WINDOW at (1 to 4), Kind.STONE at (1 to 4), Kind.ROOF at (0 to 4),
    Kind.TREE at (2 to 5),
    Kind.LONG at (4 to 6), Kind.WINDOW at (7 to 6), Kind.WINDOW at (7 to 7), Kind.WINDOW at (6 to 6), Kind.STONE at (6 to 7), Kind.ROOF at (5 to 6), Kind.ROOF at (5 to 7),
    Kind.BRIDGE at (7 to 9), Kind.LAMP at (1 to 8), Kind.STONE at (3 to 12), Kind.WINDOW at (3 to 12), Kind.ROOF at (1 to 12), Kind.CRANE at (1 to 13), Kind.TREE at (6 to 11),
    Kind.BOAT at (3 to 1), Kind.BOAT at (0 to 9),
)
