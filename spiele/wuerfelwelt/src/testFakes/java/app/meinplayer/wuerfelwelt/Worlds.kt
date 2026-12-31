package app.meinplayer.wuerfelwelt

/** Baut einen Plan fertig auf diese Welt, wie es das Kind täte. */
fun Cubes.finish(id: String, land: Land, rot: Int, near: Int): Cubes { val p = plan(id)!!; val s = site(p, land, rot, near) ?: error("kein Platz für $id"); var w = this; for (e in p.cells) { val c = s.world(p, e and 4095); w = w.with(Edit(c, w[c], Block.ALL[e shr 12 and 255])) }; return w }

/** Eine Insel, auf der schon viel gebaut ist. */
val TOWN: Cubes by lazy { Land.MEADOW.fresh.finish("haus", Land.MEADOW, 0, at(4, 9, 3)).finish("leuchtturm", Land.MEADOW, 0, at(12, 10, 3)).finish("brunnen", Land.MEADOW, 0, at(7, 12, 3)).finish("zaun", Land.MEADOW, 0, at(9, 7, 3)).finish("baumhaus", Land.MEADOW, 0, at(9, 10, 3)) }
