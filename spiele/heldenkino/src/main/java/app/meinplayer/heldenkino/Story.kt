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
    Light.RAIN -> when (place) { Place.SNOW -> "Es schneit auf dem Schneeberg."; Place.SEA -> "Kleine Blasen steigen am Meeresgrund auf."; Place.MOON -> "Sternschnuppen fallen auf den Mond."; Place.CAVE -> "In der Glitzerhöhle tropft es leise."; Place.CASTLE -> "Es regnet über der alten Burg."; else -> "Es regnet ${place.where}." }
}

/** Was in einem Bild erzählt wird: zuerst wo wir sind und wie es dem Gast geht, danach was geschieht. */
class Told(val opening: String, val action: String)

/**
 * Wer etwas tut: einer mit Namen oder „die beiden Helden“. [name] und Gast stehen nie im selben Satz.
 * Jeder Satz ist einzeln aufgenommen, und 48 Namen mal 12 Gäste mal 12 Dinge wären Zehntausende.
 */
private fun act(name: String?, one: String, many: String) = if (name != null) "$name $one" else "Die beiden Helden $many"

/** Alle Sätze eines Films, gebaut aus dem, was das Kind ausgesucht hat. */
fun tell(film: Film): List<Told> {
    val told = film.told; val power = film.lead.power; val name = film.lead.called.takeIf { film.cast.size == 1 }
    fun both(one: String, many: String) = act(name, one, many)
    return told.mapIndexed { i, p ->
        val g = p.guest.noun; val q = p.prop.noun; val before = told.getOrNull(i - 1)
        val moved = before == null || before.place != p.place || before.light != p.light
        val link = when { i == 0 -> ""; i == told.lastIndex -> "Jetzt kommt das letzte Bild."; !moved -> "Und was passiert dann?"; else -> "" }
        val scene = if (moved) weather(p.place, p.light) else ""
        val feels = when (p.deed) {
            Deed.SEARCH -> "${g.named} sucht etwas. Wo ist nur ${q.who}?"; Deed.RESCUE -> "${g.named} sitzt ganz oben fest."; Deed.MEND -> "Oh, ${q.who} ist kaputt."; Deed.CARRY -> "Schau, ${q.who} ist riesengross."
            Deed.FLY -> "${g.named} möchte auch einmal fliegen."; Deed.MUDDLE -> if (p.guest == Guest.MUDDLE) "Hui, was wirbelt denn da?" else "${g.named} hat alles schön aufgeräumt. Hui, was wirbelt denn da?"
            Deed.PARTY -> "Heute wird gefeiert."; Deed.SLEEP -> "Alle sind müde."; else -> "${g.named} ${p.mood.says}."
        }
        val act = when (p.deed!!) {
            Deed.MEET -> both("kommt geflogen.", "kommen geflogen.") + " Hallo, ${g.call}!"
            Deed.SEARCH -> when (power) {
                Power.WIND -> both("pustet ganz sanft.", "pusten ganz sanft."); Power.LIGHT -> both("macht es hell.", "machen es hell."); Power.WATER -> both("lässt das Wasser suchen.", "lassen das Wasser suchen."); Power.PLANTS -> both("fragt die Blumen.", "fragen die Blumen.")
                Power.MUSIC -> both("singt ein Lied.", "singen ein Lied.") + " Da klingelt etwas zurück."; Power.RAINBOW -> both("malt einen Regenbogen.", "malen einen Regenbogen.") + " Er zeigt den Weg."
            } + " Da ist ${q.he} ja!"
            Deed.RESCUE -> when (power) {
                Power.WIND -> both("schickt einen weichen Wind.", "schicken einen weichen Wind.") + " Er trägt ${g.him} hinunter."; Power.LIGHT -> both("baut eine Treppe aus Licht.", "bauen eine Treppe aus Licht.") + " Schritt für Schritt geht es hinunter."
                Power.WATER -> both("macht ein Kissen aus Wasser.", "machen ein Kissen aus Wasser.") + " Darauf schwebt ${g.he} sanft hinunter."; Power.PLANTS -> both("lässt eine Ranke wachsen.", "lassen eine Ranke wachsen.") + " Hui, da rutscht ${g.he} hinunter."
                Power.MUSIC -> both("singt ein Lied.", "singen ein Lied.") + " Jeder Ton wird zu einer Stufe. Pling, pling, geht es hinunter."; Power.RAINBOW -> both("malt einen Regenbogen.", "malen einen Regenbogen.") + " Hui, da rutscht ${g.he} hinunter."
            }
            Deed.COMFORT -> when (p.mood) {
                Mood.HAPPY -> "Alle hüpfen und lachen zusammen."; Mood.SAD -> both("kommt ganz nah.", "kommen ganz nah.") + " Dann gibt es eine lange Umarmung. Das tut gut."
                Mood.AFRAID -> both("streckt die Hand aus.", "kommen ganz nah.") + " Zusammen ist es nicht mehr schlimm."; Mood.ANGRY -> both("hört gut zu.", "hören gut zu.") + " Dann atmen alle zusammen ein, und wieder aus."
                Mood.AMAZED -> both("staunt mit.", "staunen mit.") + " So viele Sterne!"; Mood.TIRED -> both("bringt eine warme Decke.", "bringen eine warme Decke.") + " Jetzt ist es kuschelig warm. Ruh dich aus."
            }
            Deed.MEND -> both("flickt ganz sorgfältig.", "flicken ganz sorgfältig.") + " Schon ist ${q.he} wieder ganz."
            Deed.CARRY -> both("packt mit an.", "packen mit an.") + " Zusammen geht es. Hau ruck!"
            Deed.GIVE -> both("hat ein Geschenk dabei.", "haben ein Geschenk dabei.") + " Schau, ${q.who} ist für dich! Danke, sagt ${g.who}."
            Deed.POWER -> both("zeigt die Heldenkraft.", "zeigen die Heldenkraft.") + " Das ist ${power.spoken.replaceFirstChar(Char::lowercase)} ${reaction(power, p.place).says}"
            Deed.FLY -> both("streckt die Hand aus.", "strecken die Hand aus.") + " Zusammen fliegen sie eine grosse Runde."
            Deed.MUDDLE -> "Der Kuddelmuddel bringt alles durcheinander. " + both("lacht nur.", "lachen nur.") + " Komm, wir räumen zusammen auf. Jetzt ist er ein Freund."
            Deed.PARTY -> "Alle tanzen und freuen sich."
            Deed.SLEEP -> "Sie kuscheln sich zusammen und machen die Augen zu. Gute Nacht."
        }
        Told(listOf(link, scene, feels).filter { it.isNotBlank() }.joinToString(" "), act)
    }
}

/** Wer mitspielt, angesagt vor dem Film und beim Plakat: jeder Name in seinem eigenen Satz. */
val Film.intro: String get() {
    val second = cast.getOrNull(1)?.let { if (it.called == lead.called) " Auch ein zweiter Held ist dabei." else " Auch ${it.called} ist dabei." }.orEmpty()
    return "Hier spielt ${lead.called} mit.$second Und ${(told.firstOrNull() ?: panels[0]).guest.noun.who} macht auch mit."
}

/** So viele Schritte braucht die Stimme des Geräts ungefähr für einen Satz. Eher zu lang als zu kurz: Kein Satz soll abgeschnitten werden. */
fun spokenTicks(text: String) = (text.length * 5.2f).toInt() + 40

/** Wie lange die Handlung in einem Bild mindestens zu sehen ist. */
const val ACTION = 350
/** Wann im Bild die Handlung beginnt und wann das Bild zu Ende ist. [length]: wie viele Schritte ein Text dauert, bei Aufnahmen auf den Punkt genau. */
class Beat(val told: Told, length: (String) -> Int = ::spokenTicks) { val act = maxOf(130, 24 + length(told.opening)); var end = act + maxOf(ACTION, length(told.action)) + 50; private set
    private val most = end + 60 * 6
    /** Spricht die Stimme auf diesem Gerät langsamer, bleibt das Bild etwas länger stehen. false: Jetzt ist es genug. */
    fun wait(): Boolean { if (end >= most) return false; end += 10; return true }
}
