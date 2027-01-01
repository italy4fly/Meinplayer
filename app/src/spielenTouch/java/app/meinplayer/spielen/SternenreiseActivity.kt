package app.meinplayer.spielen

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import app.meinplayer.graph
import app.meinplayer.sternenreise.JourneyActivity
import app.meinplayer.sternenreise.JourneySaves
import app.meinplayer.ui.MeinPlayerTheme
import app.meinplayer.ui.PinSheet

/** Nur mit dem Finger zu bedienen, darum gibt es sie nicht am Fernseher. */
internal val moreGames = listOf(
    Game("sternenreise", "Sternenreise", "Lies und rechne dich durchs All.", "Die Rakete schläft. Morgen geht es weiter.", app.meinplayer.sternenreise.R.drawable.reise_karte, app.meinplayer.sternenreise.R.drawable.reise_schlaf, SternenreiseActivity::class.java, choosable = true, kind = JourneySaves),
)

/** Die Sternenreise in MeinPlayer: mit den Sternen und der Spielzeit des Kindes, das gerade angemeldet ist. */
class SternenreiseActivity : JourneyActivity() {
    private val room get() = graph.playroom as? GameRoom
    override fun home() = room?.home("sternenreise")
    override fun onStop() { super.onStop(); room?.left(this) }

    /** Dieselbe PIN wie überall. Ohne PIN schützt schon in MeinPlayer nichts, dann genügt hier das lange Drücken. */
    @Composable override fun Gate(onClose: () -> Unit, onOpen: () -> Unit) {
        val pin = remember { graph.user.family.value.pin != null }
        // Dort lässt sich alles zurücksetzen. Was das Kind bis eben gesammelt hat, liegt dann schon im Spielbuch und wird aufgehoben.
        val open = { store.flush(); room?.file(this); onOpen() }
        if (!pin) LaunchedEffect(Unit) { open() } else MeinPlayerTheme { PinSheet("Eltern-PIN", onClose, open) }
    }
}
