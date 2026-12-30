package app.meinplayer.heldenkino

class FakeShelf(var state: State? = null) : Shelf {
    val flags = HashMap<String, Boolean>()
    override fun load() = state
    override fun save(state: State) { this.state = read(write(state)) }
    override fun flag(name: String, start: Boolean) = flags[name] ?: start
    override fun flag(name: String, start: Boolean, now: Boolean) { flags[name] = now }
}

class FakeEars : Ears {
    val tones = ArrayList<Tone>(); val said = ArrayList<String>(); var music = -1
    override fun play(tone: Tone) { tones += tone }
    override fun loop(which: Int) { music = which }
    override fun say(text: String) { said += text }
    override fun quiet() = Unit
}

/** Vier fertige Helden und zwei Filme für Bilder und Tests. */
val HEROES = listOf(
    Hero(1, Shape.NORMAL, 2, Face.FRECKLES, Hair.BRAIDS, 2, Mask.NONE, Suit.YOKE, 3, Cape.LONG, 0, Emblem.SUN, 0, Pet.SQUIRREL, Power.WIND, 0),
    Hero(2, Shape.WHEELS, 4, Face.GLASSES, Hair.CURLS, 0, Mask.NONE, Suit.OVERALL, 1, Cape.WINGS, 5, Emblem.HEART, 0, Pet.FROG, Power.PLANTS, 13),
    Hero(3, Shape.STRONG, 6, Face.PLAIN, Hair.HELMET, 0, Mask.NONE, Suit.STRIPES, 5, Cape.SHORT, 1, Emblem.MOON, 0, Pet.CAT, Power.RAINBOW, 21),
    Hero(4, Shape.TALL, 0, Face.GAP, Hair.TOUSLED, 4, Mask.PETAL, Suit.COAT, 2, Cape.SCARF, 6, Emblem.OWN, cell(4, 1) or cell(3, 2) or cell(4, 3) or cell(2, 4) or cell(4, 5) or cell(1, 6), Pet.BIRD, Power.MUSIC, 40),
)
val FILMS = listOf(
    Film(1, listOf(HEROES[0]), listOf(Panel(Place.ROOFS, Light.DAY, Guest.HEN, Mood.AFRAID, Prop.BALLOON, Deed.RESCUE), Panel(Place.WOOD, Light.DAY, Guest.HEN, Mood.HAPPY, Prop.KEY, Deed.POWER), Panel(Place.SNOW, Light.EVENING, Guest.PENGUIN, Mood.HAPPY, Prop.CAKE, Deed.PARTY)), true),
    Film(2, listOf(HEROES[2], HEROES[1]), listOf(Panel(Place.CASTLE, Light.EVENING, Guest.DRAGON, Mood.SAD, Prop.TEDDY, Deed.COMFORT), Panel(Place.CAVE, Light.DAY, Guest.TROLL, Mood.HAPPY, Prop.EGG, Deed.CARRY), Panel(Place.MEADOW, Light.DAY, Guest.SHEEP, Mood.AMAZED, Prop.BALL, Deed.MUDDLE), Panel(Place.MOON, Light.NIGHT, Guest.STAR, Mood.TIRED, Prop.LANTERN, Deed.SLEEP)), true),
)
val FULL get() = State(World(HEROES, FILMS), Desk(Page.FOYER, 1, 1))
