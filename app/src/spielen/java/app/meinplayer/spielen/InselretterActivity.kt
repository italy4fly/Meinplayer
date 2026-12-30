package app.meinplayer.spielen

import app.meinplayer.graph
import app.meinplayer.inselretter.Guest
import app.meinplayer.inselretter.RescueActivity

/** Inselretter in MeinPlayer: mit den Inseln und der Spielzeit des Kindes, das gerade angemeldet ist. */
class InselretterActivity : RescueActivity() {
    private val room get() = graph.playroom as? GameRoom
    override fun home() = room?.home("inselretter")
    /** Wer im Heldenkino einen Helden hat, bekommt ihn auch hier zu Besuch. */
    override fun guest(): Guest? = room?.save("heldenkino", graph.user.active.id)?.let { visitor(this, it) }
    override fun onStop() { super.onStop(); room?.time?.flush() }
}
