package app.meinplayer.wuerfelwelt

/** Was in der Werkstatt aus was wird. Null heisst: Es bleibt, was es ist. */
object Mix {
    fun saw(b: Block): Block? = when (b) { Block.TRUNK -> Block.PLANK; Block.PLANK -> Block.FENCE; Block.BRICK -> Block.ROOF; else -> null }
    fun oven(b: Block): Block? = when (b) { Block.SAND -> Block.GLASS; Block.EARTH -> Block.BRICK; Block.GLASS -> Block.LAMP; Block.WATER -> Block.CLOUD; else -> null }
    fun pot(a: Block, b: Block): Block? = when (setOf(a, b)) { setOf(Block.RED, Block.YELLOW) -> Block.ORANGE; setOf(Block.YELLOW, Block.BLUE) -> Block.GREEN; setOf(Block.RED, Block.BLUE) -> Block.LILAC; else -> null }
    /** Das kennt jedes Kind von Anfang an. */
    val START = listOf(Block.EARTH, Block.SAND, Block.STONE, Block.TRUNK, Block.LEAF, Block.WATER, Block.RED, Block.YELLOW, Block.BLUE, Block.WHITE)
}
