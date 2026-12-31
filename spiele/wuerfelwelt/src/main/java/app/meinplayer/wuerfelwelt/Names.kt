package app.meinplayer.wuerfelwelt

enum class Tone { STONE, WOOD, SOFT, GLASS, SPLASH, DIG, POP, PAGE, TURN, SAW, OVEN, DROP, WHISTLE, SQUEAK, JOY, HMM, N1, N2, N3, N4, N5 }

/** Die drei Schubladen im Regal. */
enum class Drawer(vararg val blocks: Block) {
    NATURE(Block.EARTH, Block.SAND, Block.STONE, Block.TRUNK, Block.LEAF, Block.WATER, Block.SPARK),
    SHOP(Block.PLANK, Block.FENCE, Block.ROOF, Block.GLASS, Block.BRICK, Block.LAMP, Block.CLOUD),
    COLORS(Block.RED, Block.YELLOW, Block.BLUE, Block.WHITE, Block.ORANGE, Block.GREEN, Block.LILAC);
    val list = blocks.asList()
}
val Block.drawer get() = Drawer.entries.firstOrNull { this in it.blocks } ?: Drawer.NATURE

/** Wie das Material heisst, wenn es in die Hand kommt. */
val Block.spoken get() = when (this) {
    Block.EARTH -> "Weiche Erde."; Block.SAND -> "Feiner Sand."; Block.STONE -> "Harter Stein."; Block.TRUNK -> "Ein Stück Baumstamm."; Block.LEAF -> "Grünes Laub."; Block.WATER -> "Klares Wasser."; Block.SPARK -> "Ein Funkelstein."
    Block.PLANK -> "Glatte Bretter."; Block.FENCE -> "Ein Zaun aus Holz."; Block.ROOF -> "Ein spitzes Dach."; Block.GLASS -> "Ein Fenster aus Glas."; Block.BRICK -> "Gebrannte Ziegel."; Block.LAMP -> "Eine helle Laterne."; Block.CLOUD -> "Eine weiche Wolke."
    Block.RED -> "Ein roter Würfel."; Block.YELLOW -> "Ein gelber Würfel."; Block.BLUE -> "Ein blauer Würfel."; Block.WHITE -> "Ein weisser Würfel."; Block.ORANGE -> "Ein oranger Würfel."; Block.GREEN -> "Ein grüner Würfel."; Block.LILAC -> "Ein lila Würfel."
    Block.AIR, Block.SEA, Block.BED -> ""
}
/** Wie es klingt, wenn man es hinlegt. */
val Block.tone get() = when (this) {
    Block.STONE, Block.BRICK -> Tone.STONE; Block.TRUNK, Block.PLANK, Block.FENCE, Block.ROOF -> Tone.WOOD; Block.GLASS, Block.LAMP, Block.SPARK -> Tone.GLASS; Block.WATER, Block.SEA -> Tone.SPLASH; else -> Tone.SOFT
}
/** Was in der Werkstatt gerade geschieht. */
val Block.born get() = when (this) {
    Block.PLANK -> "Aus dem Baumstamm werden Bretter."; Block.FENCE -> "Aus den Brettern wird ein Zaun."; Block.ROOF -> "Aus den Ziegeln wird ein Dach."
    Block.GLASS -> "Aus Sand wird im heissen Ofen Glas."; Block.BRICK -> "Aus Erde werden im heissen Ofen Ziegel."; Block.LAMP -> "Aus Glas und Feuer wird eine Laterne."; Block.CLOUD -> "Aus Wasser wird Dampf, und aus Dampf eine Wolke."
    Block.ORANGE -> "Rot und Gelb werden zusammen Orange."; Block.GREEN -> "Gelb und Blau werden zusammen Grün."; Block.LILAC -> "Rot und Blau werden zusammen Lila."
    else -> ""
}
val Land.spoken get() = when (this) { Land.MEADOW -> "Die Wieseninsel mit dem kleinen Berg."; Land.BAY -> "Die stille Bucht mit dem hellen Strand."; Land.PEAKS -> "Die Berginsel mit den zwei Gipfeln." }
