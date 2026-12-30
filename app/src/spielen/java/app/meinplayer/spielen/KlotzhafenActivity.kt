package app.meinplayer.spielen

import app.meinplayer.graph
import app.meinplayer.klotzhafen.HarbourActivity
import app.meinplayer.klotzhafen.Home

/** Der Klotzhafen in MeinPlayer: mit dem Hafen und der Spielzeit des Kindes, das gerade angemeldet ist. */
class KlotzhafenActivity : HarbourActivity() {
    private val room get() = graph.playroom as? GameRoom

    override fun home(): Home? {
        // Auch wenn das System die Seite von sich aus wieder öffnet: Gespielt wird nur in einem Kinderprofil, das es darf.
        val room = room ?: return null
        val kid = graph.user.active.takeIf { it.child && room.shows(it.id) }?.id ?: return null
        room.time.enter(kid)
        return Home(room.save("klotzhafen", kid), "klotzhafen", { room.time.spend(kid, it) }) { room.time.of(kid).over }
    }

    override fun onStop() { super.onStop(); room?.time?.flush() }
}
