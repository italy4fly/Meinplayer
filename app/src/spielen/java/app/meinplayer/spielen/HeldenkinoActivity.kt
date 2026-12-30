package app.meinplayer.spielen

import app.meinplayer.graph
import app.meinplayer.heldenkino.CinemaActivity

/** Das Heldenkino in MeinPlayer: mit den Helden, den Filmen und der Spielzeit des Kindes, das gerade angemeldet ist. */
class HeldenkinoActivity : CinemaActivity() {
    private val room get() = graph.playroom as? GameRoom
    override fun home() = room?.home("heldenkino")
    override fun onStop() { super.onStop(); room?.time?.flush() }
}
