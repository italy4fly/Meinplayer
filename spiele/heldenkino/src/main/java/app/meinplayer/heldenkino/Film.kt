package app.meinplayer.heldenkino

import app.meinplayer.spiel.Noun
import app.meinplayer.spiel.das
import app.meinplayer.spiel.der
import app.meinplayer.spiel.die

/** [where] beendet Sätze wie „Es ist Nacht …“. */
enum class Place(val spoken: String, val where: String) {
    ROOFS("Die Dächerstadt.", "über den Dächern der Stadt"), WOOD("Der Pilzwald.", "im Pilzwald"), SNOW("Der Schneeberg.", "auf dem Schneeberg"), SEA("Der Meeresgrund.", "am Meeresgrund"),
    MOON("Der Mond.", "auf dem Mond"), MEADOW("Die Mühlenwiese.", "auf der Mühlenwiese"), CASTLE("Die alte Burg.", "in der alten Burg"), CAVE("Die Glitzerhöhle.", "in der Glitzerhöhle"),
}
enum class Light(val spoken: String) { DAY("Ein heller Tag."), EVENING("Abendlicht."), NIGHT("Nacht."), RAIN("Regen.") }
enum class Guest(val noun: Noun) {
    SNAIL(die("kleine Schnecke", "kleinen Schnecke")), ROBOT(der("Roboter")), CLOUD(die("kleine Wolke", "kleinen Wolke")), DRAGON(der("kleine Drache", "kleinen Drachen")), PENGUIN(der("Pinguin")), TROLL(der("Moosriese", "Moosriesen")),
    HEN(das("Huhn")), STAR(das("Sternchen")), OCTOPUS(der("kleine Krake", "kleinen Kraken")), SHEEP(das("Schaf")), HEDGEHOG(der("Igel")),
    /** Der einzige Gegenspieler: Er bringt alles durcheinander, meint es nie böse und wird immer ein Freund. */
    MUDDLE(der("Kuddelmuddel")),
}
enum class Mood(val spoken: String, val says: String) { HAPPY("Froh.", "ist froh"), SAD("Traurig.", "ist traurig"), AFRAID("Ängstlich.", "hat ein wenig Angst"), ANGRY("Wütend.", "ist wütend"), AMAZED("Erstaunt.", "staunt"), TIRED("Müde.", "ist müde") }
enum class Prop(val noun: Noun) {
    KEY(der("goldene Schlüssel", "goldenen Schlüssel")), BALLOON(der("rote Ballon", "roten Ballon")), PANCAKE(der("Pfannkuchen")), EGG(das("bunte Ei", "bunten Ei", "ein buntes Ei")), LANTERN(die("Laterne")), UMBRELLA(der("Regenschirm")),
    TEDDY(der("Teddy")), CAKE(die("Torte")), TRUMPET(die("Trompete")), FLOWER(die("Blume")), BOOK(das("Buch")), BALL(der("bunte Ball", "bunten Ball")),
}
/** Was in einem Bild passiert. Jede Tat ist Hilfe, Trost oder Freude; verlieren oder verletzen kann hier niemand jemanden. */
enum class Deed(val spoken: String) {
    MEET("Hallo sagen."), SEARCH("Etwas suchen und finden."), RESCUE("Jemanden von oben herunterholen."), COMFORT("Trösten."), MEND("Etwas flicken."), CARRY("Zusammen etwas Riesiges tragen."),
    GIVE("Etwas schenken."), POWER("Die Heldenkraft zeigen."), FLY("Zusammen fliegen."), MUDDLE("Der Kuddelmuddel kommt."), PARTY("Ein Fest."), SLEEP("Schlafen gehen."),
}

/** Ein Bild im Comic. Ohne [deed] ist es noch ein leeres Blatt und kommt im Film nicht vor. */
data class Panel(val place: Place = Place.ROOFS, val light: Light = Light.DAY, val guest: Guest = Guest.HEN, val mood: Mood = Mood.SAD, val prop: Prop = Prop.KEY, val deed: Deed? = null) {
    fun write() = listOf(place.ordinal, light.ordinal, guest.ordinal, mood.ordinal, prop.ordinal, deed?.ordinal ?: -1).joinToString(".")
    companion object {
        fun read(text: String): Panel? {
            val f = text.split('.').map { it.trim().toIntOrNull() ?: return null }
            if (f.size < 6) return null
            return Panel(Place.entries.getOrNull(f[0]) ?: return null, Light.entries.getOrNull(f[1]) ?: return null, Guest.entries.getOrNull(f[2]) ?: return null, Mood.entries.getOrNull(f[3]) ?: return null, Prop.entries.getOrNull(f[4]) ?: return null, Deed.entries.getOrNull(f[5]))
        }
    }
}

const val FEWEST = 3
const val MOST = 4

/** Ein Film ist sein Comic. Die Helden stehen darin so, wie sie beim Drehen aussahen: Auch wer einen Helden später ändert, behält seine alten Filme. [shown]: Die Premiere war schon. */
data class Film(val id: Int, val cast: List<Hero>, val panels: List<Panel>, val shown: Boolean = false) {
    /** Was im Film vorkommt. */
    val told get() = panels.filter { it.deed != null }
    val lead get() = cast[0]
    val title get() = "${lead.called} und ${(told.firstOrNull() ?: panels[0]).let { p -> if (p.guest == Guest.MUDDLE) "der Kuddelmuddel" else p.guest.noun.who }}"

    fun write() = "$id|${if (shown) 1 else 0}|${panels.joinToString("/") { it.write() }}|${cast.joinToString("/") { it.write() }}"
    companion object {
        fun read(text: String): Film? {
            val f = text.split('|'); if (f.size < 4) return null
            val id = f[0].trim().toIntOrNull()?.takeIf { it in 1..MAX_ID } ?: return null
            val cast = f[3].split('/').mapNotNull(Hero::read).distinctBy { it.id }.take(2).ifEmpty { return null }
            // Fehlt ein Bild, wartet dort wieder ein leeres Blatt.
            val panels = f[2].split('/').map { Panel.read(it) ?: Panel() }.take(MOST).let { it + List((FEWEST - it.size).coerceAtLeast(0)) { Panel() } }
            return Film(id, cast, panels, f[1].trim() == "1")
        }
    }
}

/** Anfänge, die auf eine Geschichte warten: Ein ganz leeres Blatt ist für den Anfang oft zu viel. Der Reihe nach, damit jeder neue Film anders beginnt. */
val OPENINGS = listOf(
    Panel(Place.ROOFS, Light.DAY, Guest.HEN, Mood.AFRAID, Prop.BALLOON, Deed.RESCUE), Panel(Place.WOOD, Light.NIGHT, Guest.HEDGEHOG, Mood.SAD, Prop.LANTERN, Deed.SEARCH),
    Panel(Place.SNOW, Light.DAY, Guest.PENGUIN, Mood.HAPPY, Prop.CAKE, Deed.POWER), Panel(Place.SEA, Light.DAY, Guest.OCTOPUS, Mood.SAD, Prop.TRUMPET, Deed.MEND),
    Panel(Place.MOON, Light.NIGHT, Guest.STAR, Mood.SAD, Prop.TEDDY, Deed.COMFORT), Panel(Place.MEADOW, Light.DAY, Guest.SHEEP, Mood.AMAZED, Prop.PANCAKE, Deed.CARRY),
    Panel(Place.CASTLE, Light.EVENING, Guest.DRAGON, Mood.TIRED, Prop.BOOK, Deed.MEET), Panel(Place.CAVE, Light.DAY, Guest.TROLL, Mood.ANGRY, Prop.KEY, Deed.SEARCH),
    Panel(Place.ROOFS, Light.EVENING, Guest.CLOUD, Mood.ANGRY, Prop.UMBRELLA, Deed.COMFORT), Panel(Place.MEADOW, Light.RAIN, Guest.SNAIL, Mood.SAD, Prop.UMBRELLA, Deed.GIVE),
    Panel(Place.WOOD, Light.DAY, Guest.MUDDLE, Mood.HAPPY, Prop.BALL, Deed.MUDDLE), Panel(Place.CASTLE, Light.DAY, Guest.ROBOT, Mood.AFRAID, Prop.EGG, Deed.FLY),
)

/** „Überrasch mich“ füllt nur das eine Bild. Passend zur Stelle: vorne eher ein Problem, hinten eher ein Fest oder das Bett. */
fun surprise(film: Film, at: Int, turn: Int): Panel {
    val before = film.panels.getOrNull(at - 1); val last = at == film.panels.lastIndex
    val n = turn * 5 + at * 3 + film.id * 7
    val deeds = if (last) listOf(Deed.PARTY, Deed.SLEEP, Deed.FLY, Deed.GIVE) else if (at == 0) listOf(Deed.MEET, Deed.SEARCH, Deed.RESCUE, Deed.COMFORT, Deed.MEND) else listOf(Deed.MUDDLE, Deed.CARRY, Deed.POWER, Deed.SEARCH, Deed.FLY, Deed.RESCUE, Deed.MEND, Deed.GIVE)
    val base = before ?: film.panels[at]
    return Panel(
        // Meistens bleibt die Geschichte, wo sie war, und beim selben Gast: Sonst hängt nichts zusammen.
        if (before != null && turn % 3 == 0) base.place else Place.entries[n % Place.entries.size], if (last && turn % 2 == 0) Light.EVENING else Light.entries[(n / 2) % Light.entries.size],
        if (before != null && turn % 2 == 0) base.guest else Guest.entries[(n * 3 + 1) % Guest.entries.size], Mood.entries[(n + turn) % Mood.entries.size], Prop.entries[(n * 2 + 5) % Prop.entries.size], deeds[(turn + at) % deeds.size],
    )
}

/** Die Seiten im Comic: was man an einem Bild aussuchen kann. */
enum class Tab(val spoken: String, val size: Int) {
    CAST("Wer ist der Held?", 0), PLACE("Wo sind wir?", Place.entries.size), GUEST("Wer ist noch da?", Guest.entries.size), DEED("Was passiert?", Deed.entries.size), MOOD("Wie geht es dem Gast?", Mood.entries.size), PROP("Was kommt vor?", Prop.entries.size), LIGHT("Wie ist das Wetter?", Light.entries.size);

    fun of(p: Panel) = when (this) { CAST -> -1; PLACE -> p.place.ordinal; GUEST -> p.guest.ordinal; DEED -> p.deed?.ordinal ?: -1; MOOD -> p.mood.ordinal; PROP -> p.prop.ordinal; LIGHT -> p.light.ordinal }
    fun put(p: Panel, i: Int) = when (this) {
        CAST -> p; PLACE -> p.copy(place = Place.entries[i]); GUEST -> p.copy(guest = Guest.entries[i]); DEED -> p.copy(deed = Deed.entries[i]); MOOD -> p.copy(mood = Mood.entries[i]); PROP -> p.copy(prop = Prop.entries[i]); LIGHT -> p.copy(light = Light.entries[i])
    }
    fun spoken(i: Int) = when (this) { CAST -> ""; PLACE -> Place.entries[i].spoken; GUEST -> Guest.entries[i].noun.named + "."; DEED -> Deed.entries[i].spoken; MOOD -> Mood.entries[i].spoken; PROP -> Prop.entries[i].noun.named + "."; LIGHT -> Light.entries[i].spoken }
}
