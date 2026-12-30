package app.meinplayer.heldenkino

/** Was die Heldenkraft an einem Ort entstehen lässt. */
enum class Wonder { PINWHEELS, LEAVES, SNOWMAN, BUBBLES, STARS, FLAGS, CRYSTALS, LANTERNS, MUSHROOMS, RAINBOW, FLOWERS, FOUNTAIN, BOAT, SLIDE, TREE }
class Reaction(val wonder: Wonder, val says: String)

private infix fun Wonder.with(says: String) = Reaction(this, says)
/** Jede Kraft wirkt an jedem Ort anders, aber am selben Ort immer gleich: Das Kind kann es herausfinden und sich darauf verlassen. Reihenfolge wie [Place]. */
private val REACTIONS = mapOf(
    Power.WIND to listOf(Wonder.PINWHEELS with "Auf dem Dach drehen sich bunte Windräder.", Wonder.LEAVES with "Die Blätter tanzen im Kreis.", Wonder.SNOWMAN with "Der Wind rollt den Schnee zu einem Schneemann.", Wonder.BUBBLES with "Viele Blasen steigen auf.",
        Wonder.STARS with "Der Sternenstaub wirbelt hoch und funkelt.", Wonder.PINWHEELS with "Die Mühle dreht sich, und alle Windräder drehen mit.", Wonder.FLAGS with "Alle Fahnen flattern.", Wonder.CRYSTALS with "Der Wind bringt die Kristalle zum Klingen."),
    Power.LIGHT to listOf(Wonder.LANTERNS with "Überall gehen kleine Laternen an.", Wonder.MUSHROOMS with "Die Pilze fangen an zu leuchten.", Wonder.LANTERNS with "Der ganze Berg leuchtet warm.", Wonder.STARS with "Im Wasser leuchten lauter kleine Lichter.",
        Wonder.RAINBOW with "Aus dem Licht wird ein Mondregenbogen.", Wonder.FLOWERS with "Alle Blumen wachen auf.", Wonder.LANTERNS with "Die alte Burg ist wieder hell und warm.", Wonder.CRYSTALS with "Alle Kristalle funkeln."),
    Power.WATER to listOf(Wonder.FOUNTAIN with "Auf dem Dach plätschert ein Brunnen.", Wonder.BOAT with "Ein Bach entsteht, und ein Papierschiff fährt darauf.", Wonder.SLIDE with "Daraus wird eine lange Eisrutsche.", Wonder.BUBBLES with "Ein Karussell aus Blasen dreht sich.",
        Wonder.BOAT with "Jetzt hat der Mond einen See.", Wonder.FLOWERS with "Überall wachsen Blumen.", Wonder.FOUNTAIN with "Der alte Brunnen sprudelt wieder.", Wonder.FOUNTAIN with "Ein kleiner Springbrunnen glitzert."),
    Power.PLANTS to listOf(Wonder.FLOWERS with "Das Dach wird zu einem Garten.", Wonder.TREE with "Ein Apfelbaum wächst in die Höhe.", Wonder.FLOWERS with "Mitten im Schnee blühen Blumen.", Wonder.FLOWERS with "Am Meeresgrund wächst ein Garten.",
        Wonder.TREE with "Auf dem Mond wächst der erste Baum.", Wonder.TREE with "Ein Baum voller Äpfel wächst.", Wonder.FLOWERS with "Im Burghof blüht es.", Wonder.MUSHROOMS with "Kleine Leuchtpilze wachsen."),
    Power.MUSIC to listOf(Wonder.LANTERNS with "Alle Laternen wippen im Takt.", Wonder.MUSHROOMS with "Die Pilze tanzen mit.", Wonder.SNOWMAN with "Der Schneemann wippt im Takt.", Wonder.BUBBLES with "Die Blasen machen Musik.",
        Wonder.STARS with "Die Sterne summen leise mit.", Wonder.FLOWERS with "Die Blumen wiegen sich im Takt.", Wonder.FLAGS with "Die Fahnen tanzen.", Wonder.CRYSTALS with "Die Kristalle singen mit."),
    Power.RAINBOW to listOf(Wonder.RAINBOW with "Eine bunte Brücke führt von Dach zu Dach.", Wonder.RAINBOW with "Der ganze Wald wird bunt.", Wonder.SLIDE with "Eine bunte Rutsche führt den Berg hinunter.", Wonder.RAINBOW with "Unter Wasser leuchten sieben Farben.",
        Wonder.RAINBOW with "Der Regenbogen reicht fast bis zur Erde.", Wonder.PINWHEELS with "Alles wird bunt, sogar die Windräder.", Wonder.FLAGS with "Alle Fahnen werden bunt.", Wonder.CRYSTALS with "Jeder Kristall bekommt eine andere Farbe."),
)
fun reaction(power: Power, place: Place) = REACTIONS.getValue(power)[place.ordinal]

/** Was das Wetter am jeweiligen Ort heisst: Im Schnee schneit es, und am Meeresgrund regnet es keine Tropfen. */
fun weather(place: Place, light: Light) = when (light) {
    Light.DAY -> if (place == Place.CAVE || place == Place.SEA) "Es ist hell und schön ${place.where}." else "Es ist ein schöner Tag ${place.where}."
    Light.EVENING -> "Es wird Abend ${place.where}."
    Light.NIGHT -> "Es ist Nacht ${place.where}."
    Light.RAIN -> when (place) { Place.SNOW -> "Es schneit auf dem Schneeberg."; Place.SEA -> "Kleine Blasen steigen am Meeresgrund auf."; Place.MOON -> "Sternschnuppen fallen auf den Mond."; Place.CAVE -> "In der Glitzerhöhle tropft es leise."; else -> "Es regnet ${place.where}." }
}

/** Was in einem Bild erzählt wird: zuerst wo wir sind und wie es dem Gast geht, danach was geschieht. */
class Told(val opening: String, val action: String)

/** Alle Sätze eines Films, gebaut aus dem, was das Kind ausgesucht hat. */
fun tell(film: Film): List<Told> {
    val told = film.told; val hero = film.lead.called; val power = film.lead.power
    // Ist noch jemand dabei, helfen beide.
    val team = if (film.cast.size > 1) "$hero und ${film.cast[1].called}" else hero
    fun both(one: String, many: String) = if (film.cast.size > 1) "$team $many" else "$team $one"
    return told.mapIndexed { i, p ->
        val g = p.guest.noun; val q = p.prop.noun; val before = told.getOrNull(i - 1)
        val moved = before == null || before.place != p.place || before.light != p.light
        val link = when { i == 0 -> ""; i == told.lastIndex -> "Zum Schluss: "; !moved -> "Dann: "; else -> "" }
        val scene = if (moved) weather(p.place, p.light) else ""
        val feels = when (p.deed) {
            Deed.SEARCH -> "${g.named} sucht ${q.whom}."; Deed.RESCUE -> "${g.named} sitzt ganz oben fest."; Deed.MEND -> "Oh, ${q.who} ist kaputt."; Deed.CARRY -> "Schau, ${q.who} ist riesengross."
            Deed.FLY -> "${g.named} möchte auch einmal fliegen."; Deed.MUDDLE -> if (p.guest == Guest.MUDDLE) "Hui, was wirbelt denn da?" else "${g.named} hat alles schön aufgeräumt. Hui, was wirbelt denn da?"
            Deed.PARTY -> "Heute wird gefeiert."; Deed.SLEEP -> "Alle sind müde."; else -> "${g.named} ${p.mood.says}."
        }
        val act = when (p.deed!!) {
            Deed.MEET -> "${both("kommt", "kommen")} geflogen. Hallo, ${g.call}!"
            Deed.SEARCH -> when (power) {
                Power.WIND -> "$hero pustet ganz sanft."; Power.LIGHT -> "$hero macht es hell."; Power.WATER -> "$hero lässt das Wasser suchen."; Power.PLANTS -> "$hero fragt die Blumen."; Power.MUSIC -> "$hero singt, und etwas klingelt zurück."; Power.RAINBOW -> "$hero malt einen Regenbogen. Er zeigt den Weg."
            } + " Da ist ${q.he} ja!"
            Deed.RESCUE -> when (power) {
                Power.WIND -> "$hero schickt einen weichen Wind. Er trägt ${g.him} hinunter."; Power.LIGHT -> "$hero baut eine Treppe aus Licht. Schritt für Schritt geht es hinunter."; Power.WATER -> "$hero macht ein Kissen aus Wasser. Es trägt ${g.him} hinunter."
                Power.PLANTS -> "$hero lässt eine Ranke wachsen. Hui, da rutscht ${g.he} hinunter."; Power.MUSIC -> "$hero singt eine Treppe aus Tönen. Pling, pling, geht es hinunter."; Power.RAINBOW -> "$hero macht einen Regenbogen. Hui, da rutscht ${g.he} hinunter."
            }
            Deed.COMFORT -> when (p.mood) {
                Mood.HAPPY -> "Alle hüpfen und lachen zusammen."; Mood.SAD -> "$hero nimmt ${g.whom} in den Arm. Das tut gut."; Mood.AFRAID -> "$hero gibt ${g.toWhom} die Hand. Zusammen ist es nicht mehr schlimm."
                Mood.ANGRY -> "$hero hört gut zu. Dann atmen alle zusammen ein, und wieder aus."; Mood.AMAZED -> "$hero staunt mit. So viele Sterne!"; Mood.TIRED -> "$hero deckt ${g.whom} zu. Ruh dich aus."
            }
            Deed.MEND -> "${both("flickt", "flicken")} ${q.him}. Schon ist ${q.he} wieder ganz."
            Deed.CARRY -> "${if (film.cast.size > 1) "$hero, ${film.cast[1].called}" else hero} und ${g.who} tragen ${q.him} zusammen. Hau ruck!"
            Deed.GIVE -> "${both("schenkt", "schenken")} ${g.toWhom} ${q.some}. Danke, sagt ${g.who}."
            Deed.POWER -> "$hero zeigt ${power.spoken.removeSuffix(".").replaceFirstChar(Char::lowercase)}. ${reaction(power, p.place).says}"
            Deed.FLY -> "$hero nimmt ${g.whom} an der Hand. Zusammen fliegen sie eine grosse Runde."
            Deed.MUDDLE -> "Der Kuddelmuddel bringt alles durcheinander. $hero lacht. Komm, wir räumen zusammen auf. Jetzt ist er ein Freund."
            Deed.PARTY -> "Alle tanzen und freuen sich."
            Deed.SLEEP -> "Sie kuscheln sich zusammen und machen die Augen zu. Gute Nacht."
        }
        Told(listOf(link + scene, feels).filter { it.isNotBlank() }.joinToString(" ").trim(), act)
    }
}

/** So viele Schritte braucht die Stimme ungefähr für einen Satz. Eher zu lang als zu kurz: Kein Satz soll abgeschnitten werden. */
fun spokenTicks(text: String) = (text.length * 5.2f).toInt() + 40

/** Wie lange die Handlung in einem Bild mindestens zu sehen ist. */
const val ACTION = 350
/** Wann im Bild die Handlung beginnt und wann das Bild zu Ende ist. */
class Beat(val told: Told) { val act = maxOf(130, 24 + spokenTicks(told.opening)); var end = act + maxOf(ACTION, spokenTicks(told.action)) + 50; private set
    private val most = end + 60 * 6
    /** Spricht die Stimme auf diesem Gerät langsamer, bleibt das Bild etwas länger stehen. false: Jetzt ist es genug. */
    fun wait(): Boolean { if (end >= most) return false; end += 10; return true }
}
