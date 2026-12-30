package app.meinplayer.heldenkino

/** Was man in der Werkstatt aussuchen kann. [spoken] wird gesagt, sobald es gewählt ist. */
interface Choice { val spoken: String }

/** Der Rollstuhl ist ein Heldengefährt wie jedes andere: Er rollt, und mit Umhang fliegt er. */
enum class Shape(override val spoken: String) : Choice { NORMAL("Gerade richtig."), TALL("Gross und schlank."), ROUND("Rund und gemütlich."), STRONG("Breit und stark."), SMALL("Klein und flink."), WHEELS("Auf schnellen Rädern.") }
enum class Hair(override val spoken: String) : Choice { NONE("Keine Haare."), SHORT("Kurze Haare."), TOUSLED("Wuschelhaare."), BRAIDS("Zwei Zöpfe."), LONG("Lange Haare."), CURLS("Viele Locken."), TAIL("Ein Pferdeschwanz."), BUNS("Zwei Haarknoten."), CREST("Ein Hahnenkamm."), HOOD("Eine Kapuze."), HELMET("Ein Helm."), CAP("Eine Fliegermütze.") }
enum class Face(override val spoken: String) : Choice { PLAIN("Ein freundliches Gesicht."), FRECKLES("Sommersprossen."), GLASSES("Eine Brille."), LASHES("Lange Wimpern."), GAP("Eine Zahnlücke."), BEARD("Ein Bart.") }
enum class Mask(override val spoken: String) : Choice { NONE("Keine Maske."), BAND("Eine Augenmaske."), GOGGLES("Eine Schutzbrille."), PETAL("Eine Blütenmaske."), VISOR("Ein Leuchtvisier."), PAINT("Bemalte Backen.") }
enum class Suit(override val spoken: String) : Choice { PLAIN("Ein Anzug mit Gürtel."), STRIPES("Ein Ringelanzug."), YOKE("Ein Anzug mit Kragen."), DOTS("Ein Tupfenanzug."), OVERALL("Eine Latzhose."), COAT("Ein langer Mantel.") }
enum class Cape(override val spoken: String) : Choice { NONE("Kein Umhang."), LONG("Ein langer Umhang."), SHORT("Ein kurzer Umhang."), WINGS("Flügel."), SCARF("Ein langer Schal."), LEAF("Ein Blätterumhang.") }
enum class Emblem(override val spoken: String) : Choice { NONE("Kein Zeichen."), SUN("Eine Sonne."), MOON("Ein Mond."), CLOUD("Eine Wolke."), LEAF("Ein Blatt."), WAVE("Eine Welle."), HEART("Ein Herz."), FISH("Ein Fisch."), CROWN("Eine Krone."), SNAIL("Eine Schnecke."), MUSHROOM("Ein Pilz."), OWN("Dein eigenes Zeichen.") }
enum class Pet(override val spoken: String) : Choice { NONE("Kein Tier."), CAT("Eine Katze."), FROG("Ein Frosch."), TURTLE("Eine Schildkröte."), BIRD("Ein Vogel."), RABBIT("Ein Hase."), BEETLE("Ein Marienkäfer."), SQUIRREL("Ein Eichhörnchen."), MOUSE("Eine Maus.") }
/** Mit Kräften wird nie gekämpft: Sie helfen, tragen, leuchten und machen Freude. */
enum class Power(override val spoken: String) : Choice { WIND("Die Windkraft."), LIGHT("Die Lichtkraft."), WATER("Die Wasserkraft."), PLANTS("Die Blumenkraft."), MUSIC("Die Musikkraft."), RAINBOW("Die Regenbogenkraft.") }

const val SKINS = 8
const val HAIRS = 8
/** Die letzte Farbe ist das Grau der Puppe, bevor jemand sie anmalt; auswählen kann man sie nicht. */
const val COLORS = 8
const val BLANK = COLORS

private val FRONT = listOf("Sonnen", "Monden", "Wolken", "Wellen", "Sternen", "Blumen", "Funkel", "Wirbel")
private val BACK = listOf("flitz", "hupf", "herz", "tanz", "pfiff", "knopf")
val NAMES = FRONT.flatMap { f -> BACK.map { f + it } }
/** Sechs Namen je Blatt fangen gleich an; dazu gehört ein Bild, damit man sie ohne Lesen wiederfindet. */
const val NAME_ENDS = 6

/** Ein erfundener Held. Alles ausser [id] ist eine Nummer aus einer Liste, darum kann auch eine beschädigte Datei keinen unmöglichen Helden ergeben. [drawing]: das selbst gemalte Zeichen. */
data class Hero(
    val id: Int, val shape: Shape = Shape.NORMAL, val skin: Int = 0, val face: Face = Face.PLAIN, val hair: Hair = Hair.NONE, val hairColor: Int = 0, val mask: Mask = Mask.NONE,
    val suit: Suit = Suit.PLAIN, val color: Int = BLANK, val cape: Cape = Cape.NONE, val second: Int = BLANK, val emblem: Emblem = Emblem.NONE, val drawing: Long = 0, val pet: Pet = Pet.NONE, val power: Power = Power.WIND, val name: Int = 0,
) {
    val called get() = NAMES[name]
    fun write() = listOf(id, shape.ordinal, skin, face.ordinal, hair.ordinal, hairColor, mask.ordinal, suit.ordinal, color, cape.ordinal, second, emblem.ordinal, drawing, pet.ordinal, power.ordinal, name).joinToString(",")

    companion object {
        /** Die ungemalte Puppe, mit der jeder Held anfängt. */
        fun blank(id: Int) = Hero(id, name = (id * 7) % NAMES.size)

        fun read(text: String): Hero? {
            val f = text.split(','); val id = f[0].trim().toIntOrNull()?.takeIf { it in 1..MAX_ID } ?: return null
            // Fehlt hinten etwas, stammt die Zeile aus einer älteren Fassung: Dann gilt der Anfangswert.
            fun n(i: Int, size: Int, start: Int = 0) = f.getOrNull(i)?.trim()?.toIntOrNull()?.takeIf { it in 0 until size } ?: start
            return Hero(id, Shape.entries[n(1, Shape.entries.size)], n(2, SKINS), Face.entries[n(3, Face.entries.size)], Hair.entries[n(4, Hair.entries.size)], n(5, HAIRS), Mask.entries[n(6, Mask.entries.size)],
                Suit.entries[n(7, Suit.entries.size)], n(8, COLORS + 1, BLANK), Cape.entries[n(9, Cape.entries.size)], n(10, COLORS + 1, BLANK), Emblem.entries[n(11, Emblem.entries.size)],
                f.getOrNull(12)?.trim()?.toLongOrNull()?.and(ALL_CELLS) ?: 0, Pet.entries[n(13, Pet.entries.size)], Power.entries[n(14, Power.entries.size)], n(15, NAMES.size))
        }
    }
}

/** Beschädigte Dateien enthalten manchmal riesige Nummern; danach käme keine freie mehr. */
const val MAX_ID = 1_000_000

/** Das eigene Zeichen: Man malt die linke Hälfte, die rechte spiegelt sich von selbst. */
const val HALF = 5
const val LINES = 8
private const val ALL_CELLS = (1L shl HALF * LINES) - 1
fun cell(col: Int, line: Int) = 1L shl line * HALF + (if (col < HALF) col else 2 * HALF - 1 - col)
fun Long.painted(col: Int, line: Int) = this and cell(col, line) != 0L

/** Die Bereiche der Werkstatt, in der Reihenfolge, in der man einen Helden am liebsten macht. [colors]: So viele Farben gehören dazu. */
enum class Area(val spoken: String, val size: Int, val colors: Int) {
    BODY("Der Körper.", Shape.entries.size, SKINS), HAIR("Die Haare.", Hair.entries.size, HAIRS), FACE("Das Gesicht.", Face.entries.size, 0), SUIT("Der Anzug.", Suit.entries.size, COLORS), CAPE("Der Umhang.", Cape.entries.size, COLORS),
    MASK("Die Maske.", Mask.entries.size, 0), EMBLEM("Das Zeichen.", Emblem.entries.size, 0), PET("Der Tierfreund.", Pet.entries.size, 0), POWER("Die Heldenkraft.", Power.entries.size, 0), NAME("Der Name.", NAMES.size, 0);

    fun of(h: Hero) = when (this) {
        BODY -> h.shape.ordinal; HAIR -> h.hair.ordinal; FACE -> h.face.ordinal; SUIT -> h.suit.ordinal; CAPE -> h.cape.ordinal
        MASK -> h.mask.ordinal; EMBLEM -> h.emblem.ordinal; PET -> h.pet.ordinal; POWER -> h.power.ordinal; NAME -> h.name
    }
    fun put(h: Hero, i: Int) = when (this) {
        BODY -> h.copy(shape = Shape.entries[i]); HAIR -> h.copy(hair = Hair.entries[i]); FACE -> h.copy(face = Face.entries[i]); SUIT -> h.copy(suit = Suit.entries[i]); CAPE -> h.copy(cape = Cape.entries[i])
        MASK -> h.copy(mask = Mask.entries[i]); EMBLEM -> h.copy(emblem = Emblem.entries[i]); PET -> h.copy(pet = Pet.entries[i]); POWER -> h.copy(power = Power.entries[i]); NAME -> h.copy(name = i)
    }
    fun spoken(i: Int) = when (this) {
        BODY -> Shape.entries[i]; HAIR -> Hair.entries[i]; FACE -> Face.entries[i]; SUIT -> Suit.entries[i]; CAPE -> Cape.entries[i]
        MASK -> Mask.entries[i]; EMBLEM -> Emblem.entries[i]; PET -> Pet.entries[i]; POWER -> Power.entries[i]; NAME -> null
    }?.spoken ?: "${NAMES[i]}."
    fun color(h: Hero) = when (this) { BODY -> h.skin; HAIR -> h.hairColor; SUIT -> h.color; CAPE -> h.second; else -> -1 }
    /** Der Umhang gibt auch Handschuhen, Schuhen und Gürtel seine Farbe. */
    fun paint(h: Hero, i: Int) = when (this) { BODY -> h.copy(skin = i); HAIR -> h.copy(hairColor = i); SUIT -> h.copy(color = i); CAPE -> h.copy(second = i); else -> h }
}
