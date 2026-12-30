package app.meinplayer.spielen

import app.meinplayer.graph
import app.meinplayer.klotzhafen.Guest
import app.meinplayer.klotzhafen.HarbourActivity

/** Der Klotzhafen in MeinPlayer: mit dem Hafen und der Spielzeit des Kindes, das gerade angemeldet ist. */
class KlotzhafenActivity : HarbourActivity() {
    private val room get() = graph.playroom as? GameRoom
    override fun home() = room?.home("klotzhafen")
    /** Wer im Heldenkino einen Helden hat, bekommt ihn hier zu Besuch. */
    override fun guest(): Guest? = room?.save("heldenkino", graph.user.active.id)?.let { visitor(this, it) }
    override fun onStop() { super.onStop(); room?.time?.flush() }
}
