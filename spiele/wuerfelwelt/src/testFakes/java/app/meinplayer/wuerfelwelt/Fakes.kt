package app.meinplayer.wuerfelwelt

class FakeShelf(var state: State? = null) : Shelf {
    val flags = HashMap<String, Boolean>()
    override fun load() = state
    override fun save(state: State) { this.state = read(write(state)) }
    override fun flag(name: String, start: Boolean) = flags[name] ?: start
    override fun flag(name: String, start: Boolean, now: Boolean) { flags[name] = now }
}

class FakeEars : Ears {
    val tones = ArrayList<Tone>(); val said = ArrayList<String>()
    /** Nur was die Erzählerin wirklich zu Ende sprechen kann, solange niemand sie unterbricht: Ein Satz ohne „danach“ schneidet alles davor ab. */
    var cuts = 0
    override fun play(tone: Tone) { tones += tone }
    override fun say(text: String, after: Boolean) { said += text; if (!after) cuts++ }
    override fun quiet() = Unit
}

/** Alles entdeckt, ein ganzes Dorf gebaut und noch zwei andere Inseln: für Bilder und Tests. */
val FULL get() = State(listOf(Isle(1, Land.MEADOW, TOWN), Isle(2, Land.BAY, Land.BAY.fresh.finish("schiff", Land.BAY, 0, at(7, 7, 3))), Isle(3, Land.PEAKS)), open = 1, lead = Lead.DONE, stock = LinkedHashMap(Block.entries.filter { it.mine || it in Drawer.SHOP.blocks || it in Drawer.COLORS.blocks }.associateWith { 6 + it.ordinal * 5 % 14 }), done = linkedSetOf("haus", "leuchtturm", "brunnen", "zaun", "baumhaus"), hand = Block.RED)
