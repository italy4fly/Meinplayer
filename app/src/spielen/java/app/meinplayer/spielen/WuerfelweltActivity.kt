package app.meinplayer.spielen

import app.meinplayer.graph
import app.meinplayer.wuerfelwelt.CubeActivity

/** Die Würfelwelt in MeinPlayer: mit den Inseln und der Spielzeit des Kindes, das gerade angemeldet ist. */
class WuerfelweltActivity : CubeActivity() {
    private val room get() = graph.playroom as? GameRoom
    override fun home() = room?.home("wuerfelwelt")
    override fun onStop() { super.onStop(); room?.time?.flush() }
}
